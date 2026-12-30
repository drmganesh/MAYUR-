package data.hq

import data.online.NewPipeInitializer
import domain.hq.JioSaavnAudioFormat
import domain.hq.JioSaavnTrack
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import util.SecureUrlValidator
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Search repository backed by the documented open-source `sumitkolhe/jiosaavn-api` endpoints:
 * - `GET /api/search/songs?query={query}&page={page}&limit={limit}`
 */
class JioSaavnSearchRepository(
    private val okHttpClient: OkHttpClient = defaultClient(),
    private val baseUrls: List<String> = DEFAULT_BASE_URLS,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val allowPrivateHostsForTests: Boolean = false
) {

    sealed class SearchResponse {
        data class Success(
            val tracks: List<JioSaavnTrack>,
            val endpointHost: String,
            val latencyMs: Long,
            val fromCache: Boolean = false
        ) : SearchResponse()

        data class Failure(
            val message: String,
            val httpStatusCode: Int? = null,
            val isRateLimited: Boolean = false,
            val isTransientOutage: Boolean = false
        ) : SearchResponse()
    }

    private data class CachedSearchEntry(
        val tracks: List<JioSaavnTrack>,
        val endpointHost: String,
        val cachedAtMs: Long
    )

    private val searchCache = object : LinkedHashMap<String, CachedSearchEntry>(MAX_CACHE_ENTRIES + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedSearchEntry>?): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }

    private val inFlightSearches = ConcurrentHashMap<String, CompletableDeferred<SearchResponse>>()
    private val rateLimitCooldownUntilMs = AtomicLong(0L)
    private val outageCooldownUntilMs = AtomicLong(0L)

    fun isInRateLimitCooldown(): Boolean = clockMs() < rateLimitCooldownUntilMs.get()
    fun isInOutageCooldown(): Boolean = clockMs() < outageCooldownUntilMs.get()

    fun clearCooldowns() {
        rateLimitCooldownUntilMs.set(0L)
        outageCooldownUntilMs.set(0L)
    }

    fun clearCache() {
        synchronized(searchCache) { searchCache.clear() }
    }

    suspend fun searchSongs(
        query: String,
        page: Int = 1,
        limit: Int = DEFAULT_SEARCH_LIMIT,
        bypassCache: Boolean = false
    ): SearchResponse = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            return@withContext SearchResponse.Failure("Search query is empty.")
        }

        val now = clockMs()
        if (!bypassCache && now < rateLimitCooldownUntilMs.get()) {
            return@withContext SearchResponse.Failure(
                message = "JioSaavn provider is temporarily rate-limited.",
                httpStatusCode = 429,
                isRateLimited = true
            )
        }
        if (!bypassCache && now < outageCooldownUntilMs.get()) {
            return@withContext SearchResponse.Failure(
                message = "JioSaavn provider is temporarily unavailable.",
                isTransientOutage = true
            )
        }

        val cacheKey = "${cleanQuery.lowercase(Locale.ROOT)}|$page|$limit"
        if (!bypassCache) {
            val cached = synchronized(searchCache) { searchCache[cacheKey] }
            if (cached != null && (now - cached.cachedAtMs) < SEARCH_CACHE_TTL_MS) {
                return@withContext SearchResponse.Success(
                    tracks = cached.tracks,
                    endpointHost = cached.endpointHost,
                    latencyMs = 0L,
                    fromCache = true
                )
            }
        }

        if (!bypassCache) {
            inFlightSearches[cacheKey]?.let { existing ->
                return@withContext existing.await()
            }
        }

        val deferred = CompletableDeferred<SearchResponse>()
        val winner = if (!bypassCache) {
            val prev = inFlightSearches.putIfAbsent(cacheKey, deferred)
            if (prev != null) {
                return@withContext prev.await()
            }
            true
        } else {
            false
        }

        try {
            var lastFailure: SearchResponse.Failure? = null

            for (rawBase in baseUrls) {
                val baseParsed = SecureUrlValidator.parseSafeHttpUrl(
                    rawUrl = rawBase,
                    allowHttp = allowPrivateHostsForTests,
                    allowPrivateHosts = allowPrivateHostsForTests
                ) ?: continue

                val requestUrl = baseParsed.newBuilder()
                    .addPathSegments("api/search/songs")
                    .addQueryParameter("query", cleanQuery)
                    .addQueryParameter("page", page.coerceAtLeast(1).toString())
                    .addQueryParameter("limit", limit.coerceIn(1, 20).toString())
                    .build()

                val attemptResult = executeSearchWithBoundedRetry(requestUrl.toString(), baseParsed.host)
                when (attemptResult) {
                    is SearchResponse.Success -> {
                        synchronized(searchCache) {
                            searchCache[cacheKey] = CachedSearchEntry(
                                tracks = attemptResult.tracks,
                                endpointHost = attemptResult.endpointHost,
                                cachedAtMs = clockMs()
                            )
                        }
                        if (winner) deferred.complete(attemptResult)
                        return@withContext attemptResult
                    }
                    is SearchResponse.Failure -> {
                        lastFailure = attemptResult
                        if (attemptResult.isRateLimited) {
                            rateLimitCooldownUntilMs.set(clockMs() + RATE_LIMIT_COOLDOWN_MS)
                            if (winner) deferred.complete(attemptResult)
                            return@withContext attemptResult
                        }
                    }
                }
            }

            val failure = lastFailure ?: SearchResponse.Failure(
                message = "Unable to reach JioSaavn HQ provider.",
                isTransientOutage = true
            )
            if (failure.isTransientOutage) {
                outageCooldownUntilMs.set(clockMs() + OUTAGE_COOLDOWN_MS)
            }
            if (winner) deferred.complete(failure)
            failure
        } catch (t: Throwable) {
            if (winner) deferred.completeExceptionally(t)
            throw t
        } finally {
            if (winner) inFlightSearches.remove(cacheKey, deferred)
        }
    }

    private suspend fun executeSearchWithBoundedRetry(
        url: String,
        endpointHost: String
    ): SearchResponse {
        var attempt = 0
        while (attempt <= MAX_RETRIES) {
            val start = clockMs()
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .header("User-Agent", USER_AGENT)
                    .get()
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    val latency = (clockMs() - start).coerceAtLeast(0L)
                    val code = response.code
                    when {
                        code == 429 -> {
                            return SearchResponse.Failure(
                                message = "Provider rate limit reached (HTTP 429).",
                                httpStatusCode = 429,
                                isRateLimited = true
                            )
                        }
                        code == 403 -> {
                            return SearchResponse.Failure(
                                message = "Provider denied request (HTTP 403).",
                                httpStatusCode = 403,
                                isTransientOutage = false
                            )
                        }
                        code == 404 -> {
                            return SearchResponse.Failure(
                                message = "Endpoint or song not found (HTTP 404).",
                                httpStatusCode = 404,
                                isTransientOutage = false
                            )
                        }
                        code in 500..599 -> {
                            if (attempt < MAX_RETRIES) {
                                attempt++
                                delay(RETRY_DELAY_MS)
                                return@use
                            }
                            return SearchResponse.Failure(
                                message = "Provider server error (HTTP $code).",
                                httpStatusCode = code,
                                isTransientOutage = true
                            )
                        }
                        !response.isSuccessful -> {
                            return SearchResponse.Failure(
                                message = "Unexpected HTTP status $code.",
                                httpStatusCode = code,
                                isTransientOutage = false
                            )
                        }
                        else -> {
                            val body = SecureUrlValidator.readBoundedString(
                                body = response.body,
                                maxBytes = MAX_RESPONSE_BYTES
                            )
                            val parsed = parseSearchResponseJson(
                                jsonText = body,
                                fetchedAtMs = clockMs(),
                                allowPrivateHostsForTests = allowPrivateHostsForTests
                            )
                            return SearchResponse.Success(
                                tracks = parsed,
                                endpointHost = endpointHost,
                                latencyMs = latency,
                                fromCache = false
                            )
                        }
                    }
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (ioe: IOException) {
                if (attempt < MAX_RETRIES) {
                    attempt++
                    delay(RETRY_DELAY_MS)
                } else {
                    return SearchResponse.Failure(
                        message = "Network error contacting HQ provider.",
                        isTransientOutage = true
                    )
                }
            } catch (t: Throwable) {
                return SearchResponse.Failure(
                    message = t.message ?: "Failed parsing JioSaavn search response.",
                    isTransientOutage = false
                )
            }
        }
        return SearchResponse.Failure("JioSaavn search failed.", isTransientOutage = true)
    }

    companion object {
        val DEFAULT_BASE_URLS: List<String> = listOf(
            "https://saavn.sumit.co",
            "https://saavn.dev"
        )
        private const val USER_AGENT = "MAYUR-Android/1.6.1 (OptionalSecondaryProvider)"
        private const val DEFAULT_SEARCH_LIMIT = 10
        private const val MAX_CACHE_ENTRIES = 64
        private const val SEARCH_CACHE_TTL_MS = 10L * 60_000L
        private const val RATE_LIMIT_COOLDOWN_MS = 60_000L
        private const val OUTAGE_COOLDOWN_MS = 30_000L
        private const val MAX_RETRIES = 1
        private const val RETRY_DELAY_MS = 220L
        private const val MAX_RESPONSE_BYTES = 1_500_000L

        fun defaultClient(): OkHttpClient {
            val builder = NewPipeInitializer.getDownloader().okHttpClient.newBuilder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                .writeTimeout(5, TimeUnit.SECONDS)
                .callTimeout(7, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
            SecureUrlValidator.applyMayurNetworkSecurity(
                builder = builder,
                allowHttp = false,
                allowPrivateHosts = false
            )
            return builder.build().also {
                data.network.InternetActivityProtectionController.registerBackgroundHttpClient(it)
            }
        }

        internal fun parseSearchResponseJson(
            jsonText: String,
            fetchedAtMs: Long,
            allowPrivateHostsForTests: Boolean = false
        ): List<JioSaavnTrack> {
            if (jsonText.isBlank()) return emptyList()
            val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
            if (root.has("success") && !root.optBoolean("success", true)) {
                return emptyList()
            }
            val dataObj = root.optJSONObject("data") ?: return emptyList()
            val results = dataObj.optJSONArray("results") ?: return emptyList()
            val tracks = ArrayList<JioSaavnTrack>(results.length())
            for (i in 0 until results.length()) {
                val item = results.optJSONObject(i) ?: continue
                parseSongJsonObject(item, fetchedAtMs, allowPrivateHostsForTests)?.let { tracks.add(it) }
            }
            return tracks
        }

        internal fun parseSongJsonObject(
            obj: JSONObject,
            fetchedAtMs: Long,
            allowPrivateHostsForTests: Boolean = false
        ): JioSaavnTrack? {
            val id = obj.optString("id").trim()
            val rawName = obj.optString("name").ifBlank { obj.optString("title") }.trim()
            if (id.isBlank() || rawName.isBlank()) return null

            val title = JioSaavnSongMatcher.decodeHtmlEntities(rawName)
            val albumName = obj.optJSONObject("album")?.optString("name")
                ?.let { JioSaavnSongMatcher.decodeHtmlEntities(it.trim()) }
                .orEmpty()

            val durationSec = parseDurationSeconds(obj.opt("duration"))
            val language = obj.optString("language").trim()
            val year = obj.optString("year").trim()
            val label = obj.optString("label").trim()
            val explicit = obj.optBoolean("explicitContent", false)
            val pageUrl = obj.optString("url").trim().takeIf { it.isNotBlank() }

            val primaryArtists = mutableListOf<String>()
            val featuredArtists = mutableListOf<String>()
            val artistsObj = obj.optJSONObject("artists")
            if (artistsObj != null) {
                extractArtistNames(artistsObj.optJSONArray("primary"), primaryArtists)
                extractArtistNames(artistsObj.optJSONArray("featured"), featuredArtists)
                if (primaryArtists.isEmpty()) {
                    extractArtistNames(artistsObj.optJSONArray("all"), primaryArtists)
                }
            } else {
                val fallbackPrimary = obj.optString("primaryArtists").trim()
                if (fallbackPrimary.isNotBlank()) {
                    fallbackPrimary.split(',')
                        .map { JioSaavnSongMatcher.decodeHtmlEntities(it.trim()) }
                        .filter { it.isNotBlank() }
                        .forEach { primaryArtists.add(it) }
                }
            }

            val artworkUrl = selectBestArtworkUrl(
                obj.optJSONArray("image"),
                allowPrivateHostsForTests = allowPrivateHostsForTests
            )
            val formats = parseDownloadUrls(
                obj.optJSONArray("downloadUrl"),
                allowPrivateHostsForTests = allowPrivateHostsForTests
            )

            val hasLyrics = obj.optBoolean("hasLyrics", false) ||
                obj.optString("hasLyrics").equals("true", ignoreCase = true)
            return JioSaavnTrack(
                id = id,
                title = title,
                primaryArtists = primaryArtists.distinct(),
                featuredArtists = featuredArtists.distinct(),
                albumName = albumName,
                durationSec = durationSec,
                language = language,
                year = year,
                label = label,
                explicitContent = explicit,
                hasLyrics = hasLyrics,
                artworkUrl = artworkUrl,
                pageUrl = pageUrl,
                downloadUrls = formats,
                fetchedAtMs = fetchedAtMs
            )
        }

        private fun extractArtistNames(array: JSONArray?, target: MutableList<String>) {
            if (array == null) return
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val name = item.optString("name").trim()
                if (name.isNotBlank()) {
                    target.add(JioSaavnSongMatcher.decodeHtmlEntities(name))
                }
            }
        }

        private fun parseDurationSeconds(raw: Any?): Int {
            return when (raw) {
                is Number -> raw.toInt().coerceAtLeast(0)
                is String -> raw.trim().toDoubleOrNull()?.toInt()?.coerceAtLeast(0) ?: 0
                else -> 0
            }
        }

        private fun selectBestArtworkUrl(
            images: JSONArray?,
            allowPrivateHostsForTests: Boolean
        ): String? {
            if (images == null || images.length() == 0) return null
            var bestUrl: String? = null
            var bestDim = -1
            for (i in 0 until images.length()) {
                val obj = images.optJSONObject(i) ?: continue
                val rawUrl = obj.optString("url").ifBlank { obj.optString("link") }.trim()
                val safe = SecureUrlValidator.parseSafeHttpUrl(
                    rawUrl = rawUrl,
                    allowHttp = allowPrivateHostsForTests,
                    allowPrivateHosts = allowPrivateHostsForTests
                ) ?: continue
                val quality = obj.optString("quality")
                val dim = quality.substringBefore('x').toIntOrNull() ?: 0
                if (dim >= bestDim) {
                    bestDim = dim
                    bestUrl = safe.toString()
                }
            }
            return bestUrl
        }

        internal fun parseDownloadUrls(
            downloadUrls: JSONArray?,
            allowPrivateHostsForTests: Boolean
        ): List<JioSaavnAudioFormat> {
            if (downloadUrls == null || downloadUrls.length() == 0) return emptyList()
            val parsed = mutableListOf<JioSaavnAudioFormat>()
            for (i in 0 until downloadUrls.length()) {
                val obj = downloadUrls.optJSONObject(i) ?: continue
                val rawUrl = obj.optString("url").ifBlank { obj.optString("link") }.trim()
                val safeUrl = SecureUrlValidator.parseSafeHttpUrl(
                    rawUrl = rawUrl,
                    allowHttp = allowPrivateHostsForTests,
                    allowPrivateHosts = allowPrivateHostsForTests
                )?.toString() ?: continue

                val qualityRaw = obj.optString("quality").trim()
                val bitrateKbps = Regex("(\\d+)").find(qualityRaw)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                if (bitrateKbps <= 0) continue

                val pathLower = (safeUrl.toHttpUrlOrNull()?.encodedPath ?: safeUrl).lowercase(Locale.ROOT)
                val (container, codec, mimeType) = when {
                    pathLower.endsWith(".mp4") || pathLower.endsWith(".m4a") ->
                        Triple("m4a", "aac", "audio/mp4")
                    pathLower.endsWith(".mp3") ->
                        Triple("mp3", "mp3", "audio/mpeg")
                    pathLower.endsWith(".aac") ->
                        Triple("aac", "aac", "audio/aac")
                    else ->
                        Triple("m4a", "aac", "audio/mp4")
                }

                val rawSampleRate = obj.optInt("sampleRate", obj.optInt("sampleRateHz", 0)).coerceAtLeast(0)
                parsed.add(
                    JioSaavnAudioFormat(
                        qualityLabelRaw = qualityRaw,
                        bitrateKbps = bitrateKbps,
                        url = safeUrl,
                        container = container,
                        codec = codec,
                        mimeType = mimeType,
                        isVerified320Kbps = bitrateKbps == 320,
                        sampleRateHz = rawSampleRate
                    )
                )
            }
            return parsed
                .distinctBy { "${it.bitrateKbps}|${it.url}" }
                .sortedByDescending { it.bitrateKbps }
        }
    }
}
