package data.movies

import domain.movies.CachedIndiaMovie
import domain.movies.MovieAmbientEventResolver
import domain.movies.TmdbCredentialKind
import domain.movies.TmdbReleaseType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit

sealed interface TmdbApiOutcome<out T> {
    data class Success<T>(val data: T) : TmdbApiOutcome<T>
    data class Unauthorized(val message: String) : TmdbApiOutcome<Nothing>
    data class RateLimited(val retryAfterSeconds: Int, val message: String) : TmdbApiOutcome<Nothing>
    data class NetworkError(val message: String) : TmdbApiOutcome<Nothing>
    data class HttpError(val code: Int, val message: String) : TmdbApiOutcome<Nothing>
}

data class IndiaTheatricalReleaseMatch(
    val dateIso: String,
    val releaseType: Int
)

/**
 * Official TMDB v3 REST API client for Indian theatrical movie release discovery and validation.
 *
 * Documentation: https://developer.themoviedb.org/docs/getting-started
 *
 * Strict guarantees:
 * - Communicates exclusively over HTTPS with official `api.themoviedb.org`.
 * - Supports both official TMDB v3 API Keys and v4 API Read Access Tokens.
 * - Uses `region=IN` and `with_release_type=2|3` (Limited Theatrical & Theatrical) for discovery.
 * - Validates every movie via `/3/movie/{id}?append_to_response=release_dates,keywords` and accepts
 *   ONLY `iso_3166_1 == "IN"` entries with `type == 2` or `type == 3`.
 * - Rejects Digital (4), Physical (5), TV (6), Premiere (1), and non-India (`US`, etc.) dates.
 * - Never logs raw API keys or tokens and sanitizes all returned error strings.
 */
class TmdbApiClient(
    private val httpClient: OkHttpClient = defaultOkHttpClient(),
    private val baseUrl: HttpUrl = OFFICIAL_BASE_URL.toHttpUrl()
) {

    companion object {
        const val OFFICIAL_BASE_URL = "https://api.themoviedb.org/3/"
        const val INDIA_REGION = "IN"
        const val THEATRICAL_RELEASE_TYPES_PARAM = "2|3"
        private const val MAX_DISCOVERED_DETAIL_FETCHES = 18
        private const val POLITE_DELAY_MS = 90L

        private const val MAX_TMDB_RESPONSE_BYTES = 2L * 1024L * 1024L

        fun defaultOkHttpClient(): OkHttpClient {
            val builder = OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(12, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .retryOnConnectionFailure(true)
            util.SecureUrlValidator.applyMayurNetworkSecurity(
                builder = builder,
                allowHttp = false,
                allowPrivateHosts = false,
                allowedHosts = setOf("api.themoviedb.org")
            )
            return builder.build().also {
                data.network.InternetActivityProtectionController.registerBackgroundHttpClient(it)
            }
        }

        /**
         * Parses official TMDB `/3/discover/movie` JSON response into candidate TMDB movie IDs.
         */
        internal fun parseDiscoverMovieIds(jsonBody: String): List<Int> {
            val root = runCatching { JSONObject(jsonBody) }.getOrNull() ?: return emptyList()
            val results = root.optJSONArray("results") ?: return emptyList()
            val ids = ArrayList<Int>(results.length())
            for (i in 0 until results.length()) {
                val item = results.optJSONObject(i) ?: continue
                val id = item.optInt("id", -1)
                if (id > 0) ids.add(id)
            }
            return ids.distinct()
        }

        /**
         * Extracts the authoritative Indian theatrical release date (`iso_3166_1 == "IN"` and
         * `type in {2, 3}`) from an official TMDB `/3/movie/{id}?append_to_response=release_dates,keywords`
         * payload.
         *
         * Strictly ignores:
         * - Non-India country entries (`US`, `GB`, etc.)
         * - Digital (4), Physical (5), TV (6), Premiere (1) release entries
         * - Top-level global `release_date` field (not India-theatrical verified)
         */
        internal fun extractVerifiedIndiaTheatricalRelease(movieJson: JSONObject): IndiaTheatricalReleaseMatch? {
            val releaseDatesObj = movieJson.optJSONObject("release_dates") ?: return null
            val countryResults = releaseDatesObj.optJSONArray("results") ?: return null

            var bestTheatrical: Pair<LocalDate, Int>? = null
            var bestLimitedTheatrical: Pair<LocalDate, Int>? = null

            for (i in 0 until countryResults.length()) {
                val countryObj = countryResults.optJSONObject(i) ?: continue
                val countryCode = countryObj.optString("iso_3166_1", "").trim().uppercase()
                if (countryCode != INDIA_REGION) continue

                val entries = countryObj.optJSONArray("release_dates") ?: continue
                for (j in 0 until entries.length()) {
                    val entry = entries.optJSONObject(j) ?: continue
                    val type = entry.optInt("type", -1)
                    if (!TmdbReleaseType.isIndianTheatrical(type)) continue

                    val parsedDate = MovieAmbientEventResolver.parseIsoLocalDate(
                        entry.optString("release_date", "")
                    ) ?: continue

                    when (type) {
                        TmdbReleaseType.THEATRICAL -> {
                            val current = bestTheatrical
                            if (current == null || parsedDate.isBefore(current.first)) {
                                bestTheatrical = parsedDate to type
                            }
                        }
                        TmdbReleaseType.THEATRICAL_LIMITED -> {
                            val current = bestLimitedTheatrical
                            if (current == null || parsedDate.isBefore(current.first)) {
                                bestLimitedTheatrical = parsedDate to type
                            }
                        }
                    }
                }
            }

            val chosen = bestTheatrical ?: bestLimitedTheatrical ?: return null
            return IndiaTheatricalReleaseMatch(
                dateIso = chosen.first.toString(),
                releaseType = chosen.second
            )
        }

        /**
         * Parses a full TMDB `/3/movie/{id}?append_to_response=release_dates,keywords` JSON payload
         * into a [CachedIndiaMovie], preserving exact verification status.
         */
        internal fun parseMovieDetailJson(
            jsonBody: String,
            syncedAtEpochMs: Long = System.currentTimeMillis()
        ): CachedIndiaMovie? {
            val obj = runCatching { JSONObject(jsonBody) }.getOrNull() ?: return null
            val id = obj.optInt("id", -1)
            if (id <= 0) return null

            val title = obj.optString("title", "").trim()
            val originalTitle = obj.optString("original_title", "").trim().ifBlank { title }
            if (title.isBlank() && originalTitle.isBlank()) return null

            val verifiedIndia = extractVerifiedIndiaTheatricalRelease(obj)

            val genres = buildList {
                val arr = obj.optJSONArray("genres")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val name = arr.optJSONObject(i)?.optString("name", "")?.trim().orEmpty()
                        if (name.isNotEmpty()) add(name)
                    }
                }
            }

            val keywords = buildList {
                val kwRoot = obj.optJSONObject("keywords")
                val arr = kwRoot?.optJSONArray("keywords")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val name = arr.optJSONObject(i)?.optString("name", "")?.trim().orEmpty()
                        if (name.isNotEmpty()) add(name)
                    }
                }
            }

            return CachedIndiaMovie(
                tmdbMovieId = id,
                title = title.ifBlank { originalTitle },
                originalTitle = originalTitle,
                indiaTheatricalDateIso = verifiedIndia?.dateIso,
                releaseType = verifiedIndia?.releaseType ?: 0,
                isVerifiedIndiaTheatrical = verifiedIndia != null,
                genres = genres,
                keywords = keywords,
                posterPath = obj.optString("poster_path", "").takeIf { it.isNotBlank() && it != "null" },
                overview = obj.optString("overview", "").trim(),
                popularity = obj.optDouble("popularity", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                syncedAtEpochMs = syncedAtEpochMs,
                sourceRegion = INDIA_REGION
            )
        }
    }

    /**
     * Validates the user-supplied TMDB API Key or Read Access Token using official `/3/authentication`.
     */
    suspend fun testCredential(rawCredential: String): TmdbApiOutcome<Boolean> = withContext(Dispatchers.IO) {
        val clean = TmdbCredentialVault.normalizeRawCredential(rawCredential)
        val validationError = TmdbCredentialVault.validateFormat(clean)
        if (validationError != null) {
            return@withContext TmdbApiOutcome.Unauthorized(validationError)
        }

        val request = buildAuthenticatedRequest(
            pathSegments = listOf("authentication"),
            queryParams = emptyMap(),
            credential = clean
        )
        when (val response = executeRequest(request, clean)) {
            is TmdbApiOutcome.Success -> {
                val ok = runCatching { JSONObject(response.data).optBoolean("success", false) }
                    .getOrDefault(false)
                if (ok) {
                    TmdbApiOutcome.Success(true)
                } else {
                    TmdbApiOutcome.Unauthorized("TMDB rejected the provided credential.")
                }
            }
            is TmdbApiOutcome.Unauthorized -> response
            is TmdbApiOutcome.RateLimited -> response
            is TmdbApiOutcome.NetworkError -> response
            is TmdbApiOutcome.HttpError -> response
        }
    }

    /**
     * Discovers movies releasing theatrically in India around [todayIst] and verifies each movie's
     * India-specific theatrical release date via `/3/movie/{id}?append_to_response=release_dates,keywords`.
     * Also refreshes metadata for all configured [mappedMovieIds] so schedule changes from TMDB
     * are picked up automatically.
     */
    suspend fun fetchIndiaTheatricalMovies(
        rawCredential: String,
        todayIst: LocalDate,
        mappedMovieIds: List<Int>,
        nowMs: Long = System.currentTimeMillis()
    ): TmdbApiOutcome<List<CachedIndiaMovie>> = withContext(Dispatchers.IO) {
        val clean = TmdbCredentialVault.normalizeRawCredential(rawCredential)
        val validationError = TmdbCredentialVault.validateFormat(clean)
        if (validationError != null) {
            return@withContext TmdbApiOutcome.Unauthorized(validationError)
        }

        val fromDate = todayIst.minusDays(2).toString()
        val toDate = todayIst.plusDays(120).toString()

        val discoverRequest = buildAuthenticatedRequest(
            pathSegments = listOf("discover", "movie"),
            queryParams = mapOf(
                "region" to INDIA_REGION,
                "with_release_type" to THEATRICAL_RELEASE_TYPES_PARAM,
                "release_date.gte" to fromDate,
                "release_date.lte" to toDate,
                "sort_by" to "popularity.desc",
                "include_adult" to "false",
                "page" to "1"
            ),
            credential = clean
        )

        val discoveredIds = when (val discoverRes = executeRequest(discoverRequest, clean)) {
            is TmdbApiOutcome.Success -> parseDiscoverMovieIds(discoverRes.data)
            is TmdbApiOutcome.Unauthorized -> return@withContext discoverRes
            is TmdbApiOutcome.RateLimited -> return@withContext discoverRes
            is TmdbApiOutcome.NetworkError -> return@withContext discoverRes
            is TmdbApiOutcome.HttpError -> return@withContext discoverRes
        }

        // Prioritize all mapped movie IDs plus top discovered India theatrical releases (bounded for rate-limit safety)
        val targetIds = LinkedHashSet<Int>()
        mappedMovieIds.forEach { if (it > 0) targetIds.add(it) }
        discoveredIds.take(MAX_DISCOVERED_DETAIL_FETCHES).forEach { targetIds.add(it) }

        val syncedMovies = ArrayList<CachedIndiaMovie>(targetIds.size)
        var fetchedCount = 0

        for (movieId in targetIds) {
            if (fetchedCount > 0) {
                delay(POLITE_DELAY_MS)
            }
            val detailReq = buildAuthenticatedRequest(
                pathSegments = listOf("movie", movieId.toString()),
                queryParams = mapOf("append_to_response" to "release_dates,keywords"),
                credential = clean
            )
            when (val detailRes = executeRequest(detailReq, clean)) {
                is TmdbApiOutcome.Success -> {
                    parseMovieDetailJson(detailRes.data, syncedAtEpochMs = nowMs)?.let { parsed ->
                        syncedMovies.add(parsed)
                    }
                    fetchedCount++
                }
                is TmdbApiOutcome.Unauthorized -> return@withContext detailRes
                is TmdbApiOutcome.RateLimited -> {
                    // Return whatever valid movies were already gathered if rate-limited mid-batch, or bubble up
                    if (syncedMovies.isNotEmpty()) {
                        return@withContext TmdbApiOutcome.Success(syncedMovies)
                    }
                    return@withContext detailRes
                }
                is TmdbApiOutcome.NetworkError -> {
                    if (syncedMovies.isEmpty()) return@withContext detailRes
                    break
                }
                is TmdbApiOutcome.HttpError -> {
                    // Skip individual 404 movies without aborting the entire sync
                    if (detailRes.code != 404 && syncedMovies.isEmpty()) {
                        return@withContext detailRes
                    }
                }
            }
        }

        TmdbApiOutcome.Success(syncedMovies)
    }

    internal fun buildAuthenticatedRequest(
        pathSegments: List<String>,
        queryParams: Map<String, String>,
        credential: String
    ): Request {
        val kind = TmdbCredentialVault.detectCredentialKind(credential)
        val urlBuilder = baseUrl.newBuilder()
        pathSegments.forEach { urlBuilder.addPathSegment(it) }
        queryParams.forEach { (key, value) -> urlBuilder.addQueryParameter(key, value) }

        val requestBuilder = Request.Builder()
            .header("Accept", "application/json")
            .header("User-Agent", "MAYUR-Android/${com.example.BuildConfig.VERSION_NAME}")

        if (kind == TmdbCredentialKind.V4_READ_ACCESS_TOKEN) {
            requestBuilder.header("Authorization", "Bearer $credential")
        } else {
            urlBuilder.addQueryParameter("api_key", credential)
        }

        return requestBuilder
            .url(urlBuilder.build())
            .get()
            .build()
    }

    internal fun executeRequest(request: Request, credential: String): TmdbApiOutcome<String> {
        return try {
            httpClient.newCall(request).execute().use { response ->
                val body = util.SecureUrlValidator.readBoundedString(
                    body = response.body,
                    maxBytes = MAX_TMDB_RESPONSE_BYTES
                )
                when (response.code) {
                    in 200..299 -> TmdbApiOutcome.Success(body)
                    401, 403 -> TmdbApiOutcome.Unauthorized(
                        "TMDB authentication failed (HTTP ${response.code}). Check your API key or Read Access Token."
                    )
                    429 -> {
                        val retryAfter = response.header("Retry-After")?.toIntOrNull()?.coerceIn(1, 120) ?: 10
                        TmdbApiOutcome.RateLimited(
                            retryAfterSeconds = retryAfter,
                            message = "TMDB rate limit reached. Please wait ${retryAfter}s and try again."
                        )
                    }
                    else -> {
                        val statusMsg = runCatching {
                            JSONObject(body).optString("status_message", "")
                        }.getOrDefault("")
                        val cleanMsg = TmdbCredentialVault.redactCredentialFromText(
                            statusMsg.ifBlank { "TMDB request failed (HTTP ${response.code})." },
                            credential
                        )
                        TmdbApiOutcome.HttpError(response.code, cleanMsg)
                    }
                }
            }
        } catch (io: IOException) {
            val safeDetail = TmdbCredentialVault.redactCredentialFromText(
                io.javaClass.simpleName,
                credential
            )
            TmdbApiOutcome.NetworkError("Unable to reach TMDB ($safeDetail). Using cached data if available.")
        } catch (t: Throwable) {
            val safeDetail = TmdbCredentialVault.redactCredentialFromText(
                t.javaClass.simpleName,
                credential
            )
            TmdbApiOutcome.NetworkError("Unexpected error contacting TMDB ($safeDetail).")
        }
    }
}
