package data.lyrics

import domain.lyrics.WordAlignmentResult
import domain.lyrics.WordAlignmentValidator
import domain.lyrics.WordJsonLyricsParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Isolated, strictly opt-in client for a user-hosted **SingAlongSync** companion server
 * (https://github.com/0xaadesh/SingAlongSync).
 *
 * Design & privacy guarantees:
 * - Heavy Python ML dependencies (`demucs`, `whisperx`, `torch`, CUDA) are NOT bundled inside MAYUR.
 * - Zero automatic background requests and zero automatic audio uploads.
 * - Only connects when the user explicitly provides a server URL (e.g., localhost/LAN) and triggers lookup.
 * - Expects SingAlongSync's exact `karaoke.json` schema:
 *   `[{"line": "...", "start": 3.721, "end": 7.119, "words": [{"word": "La", "start": 3.721, "end": 3.983}]}]`
 * - Matches SingAlongSync's FastAPI routes in `server/src/api.py`:
 *   - `GET /api/health`
 *   - `GET /api/songs/{video_id}`
 */
class SingAlongSyncClient(
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    /**
     * Checks whether a user-hosted SingAlongSync server is reachable at [serverBaseUrl].
     */
    suspend fun checkHealth(serverBaseUrl: String): Boolean = withContext(Dispatchers.IO) {
        val base = normalizeBaseUrl(serverBaseUrl) ?: return@withContext false
        val isLocal = isLoopbackOrLan(base)
        val safeUrl = util.SecureUrlValidator.parseSafeHttpUrl(
            rawUrl = "$base/api/health",
            allowHttp = isLocal,
            allowPrivateHosts = isLocal
        ) ?: return@withContext false
        runCatching {
            val req = Request.Builder().url(safeUrl).get().build()
            httpClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    /**
     * Fetches aligned `karaoke.json` data for [videoId] from a user-hosted SingAlongSync server
     * and validates word timings strictly via [WordAlignmentValidator].
     */
    suspend fun fetchKaraokeAlignment(
        serverBaseUrl: String,
        videoId: String,
        durationMs: Long = 0L
    ): WordAlignmentResult = withContext(Dispatchers.IO) {
        val base = normalizeBaseUrl(serverBaseUrl)
            ?: return@withContext WordAlignmentResult.Unavailable("No SingAlongSync server URL configured.")
        val safeVideoId = videoId.trim().filter { it.isLetterOrDigit() || it == '_' || it == '-' }
        if (safeVideoId.isEmpty()) {
            return@withContext WordAlignmentResult.Unavailable("Invalid song identifier.")
        }
        val isLocal = isLoopbackOrLan(base)
        val safeUrl = util.SecureUrlValidator.parseSafeHttpUrl(
            rawUrl = "$base/api/songs/$safeVideoId",
            allowHttp = isLocal,
            allowPrivateHosts = isLocal
        ) ?: return@withContext WordAlignmentResult.Unavailable("Server URL blocked by security policy.")

        val body = try {
            val req = Request.Builder()
                .url(safeUrl)
                .header("Accept", "application/json")
                .get()
                .build()
            httpClient.newCall(req).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext WordAlignmentResult.Unavailable("SingAlongSync returned HTTP ${response.code}.")
                }
                util.SecureUrlValidator.readBoundedString(response.body, 1024L * 1024L)
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            return@withContext WordAlignmentResult.Unavailable("Could not reach SingAlongSync server: ${e.javaClass.simpleName}")
        }

        parseKaraokeResponse(body, durationMs)
    }

    companion object {
        private val IPV4_LITERAL_REGEX = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")

        fun defaultHttpClient(): OkHttpClient {
            val urlGuard = okhttp3.Interceptor { chain ->
                val url = chain.request().url.toString()
                val isLocal = isLoopbackOrLan(url)
                util.SecureUrlValidator.parseSafeHttpUrl(
                    rawUrl = url,
                    allowHttp = isLocal,
                    allowPrivateHosts = isLocal
                ) ?: throw IOException("Blocked unsafe SingAlongSync request")
                chain.proceed(chain.request())
            }
            return OkHttpClient.Builder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .addInterceptor(util.SecureUrlValidator.createClosedAppGuardInterceptor())
                .addInterceptor(urlGuard)
                .addNetworkInterceptor(urlGuard)
                .build()
        }

        /**
         * Parses either:
         * - Raw SingAlongSync `karaoke.json` top-level array: `[{"line": ..., "start": ..., "end": ..., "words": [...]}]`
         * - Or `/api/songs/{video_id}` wrapper object containing `"karaoke": [...]` or `"lines": [...]`.
         */
        fun parseKaraokeResponse(rawJson: String, durationMs: Long = 0L): WordAlignmentResult {
            val trimmed = rawJson.trim().removePrefix("\uFEFF")
            if (trimmed.isEmpty()) {
                return WordAlignmentResult.Unavailable("Empty SingAlongSync response.")
            }

            val karaokeArrayJson = try {
                if (trimmed.startsWith("[")) {
                    trimmed
                } else {
                    val obj = JSONObject(trimmed)
                    val arr: JSONArray? = obj.optJSONArray("karaoke") ?: obj.optJSONArray("lines")
                    arr?.toString()
                        ?: return WordAlignmentResult.Unavailable("SingAlongSync response does not contain karaoke.json lines.")
                }
            } catch (_: Exception) {
                return WordAlignmentResult.Unavailable("Invalid JSON returned by SingAlongSync.")
            }

            val parsed = WordJsonLyricsParser.parse(karaokeArrayJson, durationMs)
            return WordAlignmentValidator.validate(
                candidateLines = parsed.lines,
                durationMs = durationMs,
                rawPayload = karaokeArrayJson,
                engineLabel = "SingAlongSync (WhisperX)"
            )
        }

        private fun normalizeBaseUrl(raw: String): String? {
            val trimmed = raw.trim().trimEnd('/')
            val parsed = trimmed.toHttpUrlOrNull() ?: return null
            val scheme = parsed.scheme.lowercase(Locale.ROOT)
            if (scheme != "https" && scheme != "http") return null
            if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return null
            return trimmed
        }

        internal fun isLoopbackOrLan(url: String): Boolean {
            val parsed = url.trim().toHttpUrlOrNull() ?: return false
            val host = parsed.host.lowercase(Locale.ROOT).removePrefix("[").removeSuffix("]").trimEnd('.')
            if (host == "localhost" || host == "::1" || host == "0:0:0:0:0:0:0:1") {
                return true
            }
            val match = IPV4_LITERAL_REGEX.matchEntire(host) ?: return false
            val octets = (1..4).mapNotNull { match.groupValues[it].toIntOrNull() }
            if (octets.size != 4 || octets.any { it !in 0..255 }) return false
            val (a, b) = octets
            return a == 127 ||
                a == 10 ||
                (a == 192 && b == 168) ||
                (a == 172 && b in 16..31)
        }
    }
}
