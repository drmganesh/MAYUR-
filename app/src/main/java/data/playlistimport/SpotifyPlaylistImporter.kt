package data.playlistimport

import android.util.Base64
import domain.playlistimport.ImportedPlaylistPreview
import domain.playlistimport.ImportedTrackCandidate
import domain.playlistimport.ParsedPlaylistUrl
import domain.playlistimport.PlaylistImportError
import domain.playlistimport.PlaylistImportProvider
import domain.playlistimport.PlaylistImportResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

interface SpotifyHttpClient {
    data class HttpResponseData(
        val code: Int,
        val body: String,
        val retryAfterSeconds: Int? = null
    )

    suspend fun get(url: String, headers: Map<String, String>): HttpResponseData
    suspend fun postForm(
        url: String,
        formParams: Map<String, String>,
        headers: Map<String, String> = emptyMap()
    ): HttpResponseData
}

class OkHttpSpotifyHttpClient(
    private val client: OkHttpClient = defaultClient()
) : SpotifyHttpClient {

    companion object {
        private const val MAX_SPOTIFY_RESPONSE_BYTES = 4L * 1024L * 1024L
        internal val ALLOWED_SPOTIFY_HOSTS = setOf("accounts.spotify.com", "api.spotify.com")

        fun defaultClient(): OkHttpClient {
            val builder = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
            util.SecureUrlValidator.applyMayurNetworkSecurity(
                builder = builder,
                allowHttp = false,
                allowPrivateHosts = false,
                allowedHosts = ALLOWED_SPOTIFY_HOSTS
            )
            return builder.build().also {
                data.network.InternetActivityProtectionController.registerBackgroundHttpClient(it)
            }
        }

        internal fun validateSpotifyEndpointUrl(rawUrl: String): okhttp3.HttpUrl {
            val parsed = util.SecureUrlValidator.parseSafeHttpUrl(
                rawUrl = rawUrl,
                allowHttp = false,
                allowPrivateHosts = false
            ) ?: throw IOException("Blocked unsafe Spotify API URL")
            if (parsed.host.lowercase() !in ALLOWED_SPOTIFY_HOSTS) {
                throw IOException("Blocked untrusted Spotify host: ${parsed.host}")
            }
            return parsed
        }
    }

    override suspend fun get(url: String, headers: Map<String, String>): SpotifyHttpClient.HttpResponseData =
        withContext(Dispatchers.IO) {
            val safeUrl = validateSpotifyEndpointUrl(url)
            val builder = Request.Builder().url(safeUrl).get()
            headers.forEach { (k, v) -> builder.header(k, v) }
            client.newCall(builder.build()).execute().use { response ->
                SpotifyHttpClient.HttpResponseData(
                    code = response.code,
                    body = util.SecureUrlValidator.readBoundedString(
                        body = response.body,
                        maxBytes = MAX_SPOTIFY_RESPONSE_BYTES
                    ),
                    retryAfterSeconds = response.header("Retry-After")?.trim()?.toIntOrNull()
                )
            }
        }

    override suspend fun postForm(
        url: String,
        formParams: Map<String, String>,
        headers: Map<String, String>
    ): SpotifyHttpClient.HttpResponseData = withContext(Dispatchers.IO) {
        val safeUrl = validateSpotifyEndpointUrl(url)
        val formBuilder = FormBody.Builder()
        formParams.forEach { (k, v) -> formBuilder.add(k, v) }
        val builder = Request.Builder()
            .url(safeUrl)
            .post(formBuilder.build())
        headers.forEach { (k, v) -> builder.header(k, v) }
        client.newCall(builder.build()).execute().use { response ->
            SpotifyHttpClient.HttpResponseData(
                code = response.code,
                body = util.SecureUrlValidator.readBoundedString(
                    body = response.body,
                    maxBytes = MAX_SPOTIFY_RESPONSE_BYTES
                ),
                retryAfterSeconds = response.header("Retry-After")?.trim()?.toIntOrNull()
            )
        }
    }
}

/**
 * Official Spotify Web API playlist importer.
 * - Uses official Spotify API endpoints exclusively (never scrapes HTML or bypasses authentication).
 * - Supports public playlists via Client Credentials or user OAuth PKCE token.
 * - Supports private/collaborative playlists via OAuth 2.0 PKCE user consent.
 * - Respects Spotify 429 Retry-After headers and handles expired tokens gracefully.
 */
class SpotifyPlaylistImporter(
    private val tokenVault: SpotifyTokenVault,
    private val clientIdProvider: () -> String,
    private val clientSecretProvider: () -> String,
    private val httpClient: SpotifyHttpClient = OkHttpSpotifyHttpClient()
) {

    companion object {
        private const val TOKEN_ENDPOINT = "https://accounts.spotify.com/api/token"
        private const val PLAYLIST_API_BASE = "https://api.spotify.com/v1/playlists"
        private const val MAX_TRACKS_CAP = 2000
        private const val MAX_RATE_LIMIT_RETRIES = 2
    }

    @Volatile
    private var cachedAppToken: SpotifyOAuthToken? = null

    private fun cleanCredential(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val upper = trimmed.uppercase()
        if (upper.startsWith("YOUR_") || upper.startsWith("MY_") || upper == "NULL" || upper == "PLACEHOLDER") {
            return ""
        }
        return trimmed
    }

    fun hasClientIdConfigured(): Boolean = cleanCredential(clientIdProvider()).isNotEmpty()

    fun hasClientCredentialsConfigured(): Boolean =
        cleanCredential(clientIdProvider()).isNotEmpty() && cleanCredential(clientSecretProvider()).isNotEmpty()

    fun isUserOAuthConnected(): Boolean = tokenVault.hasConnectedToken()

    fun disconnectUserOAuth() {
        tokenVault.clearToken()
    }

    /**
     * Prepares a PKCE authorization URI for user-consented Spotify OAuth sign-in.
     * Returns null if [SPOTIFY_CLIENT_ID] is not configured in BuildConfig.
     */
    fun createAuthorizationUri(): android.net.Uri? {
        val clientId = cleanCredential(clientIdProvider())
        if (clientId.isEmpty()) return null
        val verifier = SpotifyTokenVault.generateCodeVerifier()
        val state = SpotifyTokenVault.generateState()
        val challenge = SpotifyTokenVault.computeCodeChallengeS256(verifier)
        tokenVault.savePendingPkceSession(
            SpotifyPkcePendingSession(
                state = state,
                codeVerifier = verifier
            )
        )
        return SpotifyTokenVault.buildAuthorizationUri(
            clientId = clientId,
            state = state,
            codeChallenge = challenge
        )
    }

    /**
     * Exchanges the authorization code returned to `mayur://spotify-callback` for encrypted OAuth tokens.
     */
    suspend fun completeAuthorizationCodeExchange(
        code: String,
        state: String?
    ): PlaylistImportResult<Unit> {
        val clientId = cleanCredential(clientIdProvider())
        if (clientId.isEmpty()) {
            return PlaylistImportResult.Failure(PlaylistImportError.SpotifyCredentialsUnavailable())
        }
        val session = tokenVault.consumePendingPkceSession(state)
            ?: return PlaylistImportResult.Failure(
                PlaylistImportError.SpotifyAuthRequired("Spotify sign-in verification failed or expired. Please try connecting again.")
            )
        return try {
            val response = httpClient.postForm(
                url = TOKEN_ENDPOINT,
                formParams = mapOf(
                    "grant_type" to "authorization_code",
                    "code" to code,
                    "redirect_uri" to SpotifyTokenVault.REDIRECT_URI,
                    "client_id" to clientId,
                    "code_verifier" to session.codeVerifier
                )
            )
            if (response.code !in 200..299) {
                return PlaylistImportResult.Failure(
                    PlaylistImportError.SpotifyAuthRequired("Spotify rejected the authorization exchange (HTTP ${response.code}).")
                )
            }
            val parsed = parseTokenResponse(response.body, existingRefreshToken = null)
                ?: return PlaylistImportResult.Failure(
                    PlaylistImportError.SpotifyAuthRequired("Spotify returned an incomplete token response.")
                )
            tokenVault.saveToken(parsed)
            PlaylistImportResult.Success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (io: IOException) {
            PlaylistImportResult.Failure(PlaylistImportError.NetworkError("Network error while completing Spotify sign-in."))
        } catch (_: Throwable) {
            PlaylistImportResult.Failure(PlaylistImportError.SpotifyAuthRequired("Could not complete Spotify sign-in."))
        }
    }

    suspend fun fetchPlaylistPreview(
        parsedUrl: ParsedPlaylistUrl,
        onPageLoaded: ((loadedCount: Int, totalCount: Int) -> Unit)? = null
    ): PlaylistImportResult<ImportedPlaylistPreview> {
        if (parsedUrl.provider != PlaylistImportProvider.SPOTIFY) {
            return PlaylistImportResult.Failure(PlaylistImportError.UnsupportedProvider())
        }

        val tokenResult = resolveAccessToken(forceRefresh = false)
        val initialToken = when (tokenResult) {
            is PlaylistImportResult.Success -> tokenResult.data
            is PlaylistImportResult.Failure -> return tokenResult
        }

        val fieldsQuery = "id,name,owner(display_name),images(url,width,height),tracks(total,next,items(is_local,track(id,name,duration_ms,is_playable,artists(name),album(name,images(url,width,height)))))"
        val firstUrl = "$PLAYLIST_API_BASE/${parsedUrl.playlistId}?fields=$fieldsQuery"

        return fetchWithTokenAndRetry(
            parsedUrl = parsedUrl,
            firstUrl = firstUrl,
            accessToken = initialToken.token,
            isUserToken = initialToken.isUserToken,
            hasRetriedAuth = false,
            onPageLoaded = onPageLoaded
        )
    }

    private suspend fun fetchWithTokenAndRetry(
        parsedUrl: ParsedPlaylistUrl,
        firstUrl: String,
        accessToken: String,
        isUserToken: Boolean,
        hasRetriedAuth: Boolean,
        onPageLoaded: ((loadedCount: Int, totalCount: Int) -> Unit)?
    ): PlaylistImportResult<ImportedPlaylistPreview> {
        val firstResponse = executeAuthorizedGet(firstUrl, accessToken)
        if (firstResponse is PlaylistImportResult.Failure) return firstResponse
        val resp = (firstResponse as PlaylistImportResult.Success).data

        when (resp.code) {
            401 -> {
                if (!hasRetriedAuth) {
                    val refreshed = resolveAccessToken(forceRefresh = true)
                    if (refreshed is PlaylistImportResult.Success) {
                        return fetchWithTokenAndRetry(
                            parsedUrl = parsedUrl,
                            firstUrl = firstUrl,
                            accessToken = refreshed.data.token,
                            isUserToken = refreshed.data.isUserToken,
                            hasRetriedAuth = true,
                            onPageLoaded = onPageLoaded
                        )
                    }
                }
                return PlaylistImportResult.Failure(
                    if (isUserToken) PlaylistImportError.SpotifyTokenExpired()
                    else PlaylistImportError.SpotifyCredentialsUnavailable()
                )
            }
            403 -> {
                return PlaylistImportResult.Failure(
                    if (!isUserToken) {
                        PlaylistImportError.SpotifyAuthRequired()
                    } else {
                        PlaylistImportError.PlaylistPrivateOrUnavailable(
                            "Your connected Spotify account does not have permission to view this playlist."
                        )
                    }
                )
            }
            404 -> {
                return PlaylistImportResult.Failure(
                    if (!isUserToken) {
                        PlaylistImportError.SpotifyAuthRequired(
                            "This Spotify playlist was not found publicly. If it is private, connect Spotify or import an exported playlist file."
                        )
                    } else {
                        PlaylistImportError.PlaylistPrivateOrUnavailable(
                            "This Spotify playlist could not be found, or may have been deleted."
                        )
                    }
                )
            }
            429 -> {
                val retryAfter = resp.retryAfterSeconds ?: 5
                return PlaylistImportResult.Failure(
                    PlaylistImportError.RateLimited(
                        retryAfterSeconds = retryAfter,
                        detail = "Spotify API rate limit reached. Please retry in ${retryAfter}s."
                    )
                )
            }
            !in 200..299 -> {
                return PlaylistImportResult.Failure(
                    PlaylistImportError.NetworkError("Spotify API returned HTTP ${resp.code}. Please try again.")
                )
            }
        }

        val root = runCatching { JSONObject(resp.body) }.getOrNull()
            ?: return PlaylistImportResult.Failure(
                PlaylistImportError.NetworkError("Spotify returned an unreadable playlist response.")
            )

        val title = root.optString("name", "").trim().ifBlank { "Spotify Playlist" }
        val creator = root.optJSONObject("owner")?.optString("display_name", "")?.trim().orEmpty()
        val artworkUrl = selectBestSpotifyImage(root.optJSONArray("images"))

        val tracksObj = root.optJSONObject("tracks")
        val reportedTotal = tracksObj?.optInt("total", 0)?.coerceAtLeast(0) ?: 0
        val collected = mutableListOf<ImportedTrackCandidate>()
        var unavailableCount = 0
        var isPartial = false
        var warningMessage: String? = null

        fun parseTrackItems(itemsArray: JSONArray?) {
            if (itemsArray == null) return
            for (i in 0 until itemsArray.length()) {
                if (collected.size >= MAX_TRACKS_CAP) {
                    isPartial = true
                    warningMessage = "Loaded the first $MAX_TRACKS_CAP tracks of this large playlist."
                    break
                }
                val entry = itemsArray.optJSONObject(i) ?: continue
                val order = collected.size
                val isLocal = entry.optBoolean("is_local", false)
                val trackObj = entry.optJSONObject("track")
                if (trackObj == null) {
                    unavailableCount++
                    collected.add(
                        ImportedTrackCandidate(
                            orderIndex = order,
                            sourceTrackId = "spotify_unavailable_$order",
                            title = "Unavailable track",
                            artist = "Unknown Artist",
                            isAvailable = false,
                            unavailableReason = "Track is unavailable or removed on Spotify."
                        )
                    )
                    continue
                }
                val trackName = trackObj.optString("name", "").trim()
                val artistsArr = trackObj.optJSONArray("artists")
                val artistNames = buildList {
                    if (artistsArr != null) {
                        for (a in 0 until artistsArr.length()) {
                            val n = artistsArr.optJSONObject(a)?.optString("name", "")?.trim().orEmpty()
                            if (n.isNotBlank()) add(n)
                        }
                    }
                }.joinToString(", ")

                val albumObj = trackObj.optJSONObject("album")
                val albumName = albumObj?.optString("name", "")?.trim().orEmpty()
                val trackArt = selectBestSpotifyImage(albumObj?.optJSONArray("images")) ?: artworkUrl
                val durationMs = trackObj.optLong("duration_ms", 0L).coerceAtLeast(0L)
                val sourceId = trackObj.optString("id", "").ifBlank { "spotify_row_$order" }
                val explicitlyUnplayable = trackObj.has("is_playable") && !trackObj.optBoolean("is_playable", true)

                if (trackName.isBlank()) {
                    unavailableCount++
                    collected.add(
                        ImportedTrackCandidate(
                            orderIndex = order,
                            sourceTrackId = sourceId,
                            title = "Unavailable track",
                            artist = artistNames.ifBlank { "Unknown Artist" },
                            album = albumName,
                            durationMs = durationMs,
                            artworkUrl = trackArt,
                            isAvailable = false,
                            unavailableReason = "Missing track metadata on Spotify."
                        )
                    )
                } else {
                    val reason = when {
                        isLocal -> "Local Spotify file — will attempt title/artist matching."
                        explicitlyUnplayable -> "Region-restricted on Spotify — will attempt matching."
                        else -> null
                    }
                    collected.add(
                        ImportedTrackCandidate(
                            orderIndex = order,
                            sourceTrackId = sourceId,
                            title = trackName,
                            artist = artistNames.ifBlank { "Unknown Artist" },
                            album = albumName,
                            durationMs = durationMs,
                            artworkUrl = trackArt,
                            isAvailable = true,
                            unavailableReason = reason
                        )
                    )
                }
            }
        }

        parseTrackItems(tracksObj?.optJSONArray("items"))
        onPageLoaded?.invoke(collected.size, maxOf(reportedTotal, collected.size))

        // Follow official Spotify pagination `next` URLs for large playlists (> 100 tracks)
        var nextUrl = sanitizeSpotifyPaginationUrl(tracksObj?.optString("next", ""))
        val visitedUrls = HashSet<String>().apply { add(firstUrl) }
        var pageCounter = 0

        while (nextUrl != null && collected.size < MAX_TRACKS_CAP && pageCounter < 25) {
            if (!visitedUrls.add(nextUrl)) break
            pageCounter++
            val pageRes = executeAuthorizedGet(nextUrl, accessToken)
            if (pageRes is PlaylistImportResult.Failure) {
                isPartial = true
                warningMessage = "Loaded ${collected.size} of $reportedTotal tracks before a network/rate-limit error occurred."
                break
            }
            val pageResp = (pageRes as PlaylistImportResult.Success).data
            if (pageResp.code !in 200..299) {
                isPartial = true
                warningMessage = "Loaded ${collected.size} of $reportedTotal tracks (HTTP ${pageResp.code} on continuation page)."
                break
            }
            val pageObj = runCatching { JSONObject(pageResp.body) }.getOrNull() ?: break
            parseTrackItems(pageObj.optJSONArray("items"))
            onPageLoaded?.invoke(collected.size, maxOf(reportedTotal, collected.size))
            nextUrl = sanitizeSpotifyPaginationUrl(pageObj.optString("next", ""))
        }

        if (collected.isEmpty()) {
            return PlaylistImportResult.Failure(PlaylistImportError.EmptyPlaylist())
        }

        return PlaylistImportResult.Success(
            ImportedPlaylistPreview(
                provider = PlaylistImportProvider.SPOTIFY,
                playlistId = parsedUrl.playlistId,
                sourceUrl = parsedUrl.canonicalUrl,
                title = title,
                creatorName = creator,
                artworkUrl = artworkUrl,
                reportedTrackCount = maxOf(reportedTotal, collected.size),
                tracks = collected,
                unavailableCount = unavailableCount,
                isPartial = isPartial,
                warningMessage = warningMessage
            )
        )
    }

    private data class ResolvedAccessToken(
        val token: String,
        val isUserToken: Boolean
    )

    private suspend fun resolveAccessToken(forceRefresh: Boolean): PlaylistImportResult<ResolvedAccessToken> {
        val storedUserToken = tokenVault.readToken()
        if (storedUserToken != null) {
            if (!forceRefresh && !storedUserToken.isExpired()) {
                return PlaylistImportResult.Success(ResolvedAccessToken(storedUserToken.accessToken, isUserToken = true))
            }
            val refreshToken = storedUserToken.refreshToken
            val clientId = cleanCredential(clientIdProvider())
            if (!refreshToken.isNullOrBlank() && clientId.isNotEmpty()) {
                val refreshed = refreshUserToken(clientId, refreshToken)
                if (refreshed != null) {
                    tokenVault.saveToken(refreshed)
                    return PlaylistImportResult.Success(ResolvedAccessToken(refreshed.accessToken, isUserToken = true))
                }
            }
            // If user token expired and cannot be refreshed, fall through to client credentials if available
            if (!hasClientCredentialsConfigured()) {
                return PlaylistImportResult.Failure(PlaylistImportError.SpotifyTokenExpired())
            }
        }

        val clientId = cleanCredential(clientIdProvider())
        val clientSecret = cleanCredential(clientSecretProvider())
        if (clientId.isEmpty() || clientSecret.isEmpty()) {
            return PlaylistImportResult.Failure(PlaylistImportError.SpotifyCredentialsUnavailable())
        }

        val cached = cachedAppToken
        if (!forceRefresh && cached != null && !cached.isExpired()) {
            return PlaylistImportResult.Success(ResolvedAccessToken(cached.accessToken, isUserToken = false))
        }

        return try {
            val basicAuth = Base64.encodeToString(
                "$clientId:$clientSecret".toByteArray(Charsets.UTF_8),
                Base64.NO_WRAP
            )
            val response = httpClient.postForm(
                url = TOKEN_ENDPOINT,
                formParams = mapOf("grant_type" to "client_credentials"),
                headers = mapOf("Authorization" to "Basic $basicAuth")
            )
            if (response.code == 429) {
                return PlaylistImportResult.Failure(
                    PlaylistImportError.RateLimited(response.retryAfterSeconds ?: 5)
                )
            }
            if (response.code !in 200..299) {
                return PlaylistImportResult.Failure(
                    PlaylistImportError.SpotifyCredentialsUnavailable(
                        "Spotify Web API credentials were rejected (HTTP ${response.code}). Verify your Spotify API configuration or import an exported CSV/JSON/M3U file."
                    )
                )
            }
            val parsed = parseTokenResponse(response.body, existingRefreshToken = null)
                ?: return PlaylistImportResult.Failure(PlaylistImportError.SpotifyCredentialsUnavailable())
            cachedAppToken = parsed
            PlaylistImportResult.Success(ResolvedAccessToken(parsed.accessToken, isUserToken = false))
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            PlaylistImportResult.Failure(PlaylistImportError.NetworkError("Network error while contacting Spotify authentication service."))
        } catch (_: Throwable) {
            PlaylistImportResult.Failure(PlaylistImportError.SpotifyCredentialsUnavailable())
        }
    }

    private suspend fun refreshUserToken(clientId: String, refreshToken: String): SpotifyOAuthToken? {
        return try {
            val response = httpClient.postForm(
                url = TOKEN_ENDPOINT,
                formParams = mapOf(
                    "grant_type" to "refresh_token",
                    "refresh_token" to refreshToken,
                    "client_id" to clientId
                )
            )
            if (response.code !in 200..299) return null
            parseTokenResponse(response.body, existingRefreshToken = refreshToken)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun executeAuthorizedGet(
        url: String,
        accessToken: String
    ): PlaylistImportResult<SpotifyHttpClient.HttpResponseData> {
        var attempt = 0
        while (attempt <= MAX_RATE_LIMIT_RETRIES) {
            try {
                val resp = httpClient.get(
                    url = url,
                    headers = mapOf(
                        "Authorization" to "Bearer $accessToken",
                        "Accept" to "application/json"
                    )
                )
                if (resp.code == 429 && attempt < MAX_RATE_LIMIT_RETRIES) {
                    val waitSec = (resp.retryAfterSeconds ?: 2).coerceIn(1, 5)
                    delay(waitSec * 1000L)
                    attempt++
                    continue
                }
                return PlaylistImportResult.Success(resp)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: IOException) {
                return PlaylistImportResult.Failure(
                    PlaylistImportError.NetworkError("Network error while fetching Spotify playlist.")
                )
            } catch (_: Throwable) {
                return PlaylistImportResult.Failure(
                    PlaylistImportError.NetworkError("Unexpected error while fetching Spotify playlist.")
                )
            }
        }
        return PlaylistImportResult.Failure(PlaylistImportError.RateLimited())
    }

    private fun parseTokenResponse(body: String, existingRefreshToken: String?): SpotifyOAuthToken? {
        return runCatching {
            val obj = JSONObject(body)
            val access = obj.optString("access_token", "").trim()
            if (access.isBlank()) return null
            val expiresIn = obj.optLong("expires_in", 3600L).coerceAtLeast(60L)
            val refresh = obj.optString("refresh_token", "").trim().takeIf { it.isNotBlank() } ?: existingRefreshToken
            val scope = obj.optString("scope", "")
            SpotifyOAuthToken(
                accessToken = access,
                refreshToken = refresh,
                expiresAtEpochMs = System.currentTimeMillis() + expiresIn * 1000L,
                scope = scope
            )
        }.getOrNull()
    }

    private fun sanitizeSpotifyPaginationUrl(rawUrl: String?): String? {
        val parsed = util.SecureUrlValidator.parseSafeHttpUrl(
            rawUrl = rawUrl,
            allowHttp = false,
            allowPrivateHosts = false
        ) ?: return null
        if (!parsed.host.equals("api.spotify.com", ignoreCase = true)) return null
        if (!parsed.encodedPath.startsWith("/v1/")) return null
        return parsed.toString()
    }

    private fun selectBestSpotifyImage(images: JSONArray?): String? {
        if (images == null || images.length() == 0) return null
        var bestUrl: String? = null
        var bestArea = -1
        for (i in 0 until images.length()) {
            val obj = images.optJSONObject(i) ?: continue
            val url = obj.optString("url", "").trim()
            if (url.isBlank()) continue
            val area = obj.optInt("width", 0) * obj.optInt("height", 0)
            if (bestUrl == null || area > bestArea) {
                bestUrl = url
                bestArea = area
            }
        }
        return bestUrl
    }
}
