package data.hq

import domain.hq.JioSaavnTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import util.SecureUrlValidator
import java.io.IOException

/**
 * Metadata & fresh stream-URL lookup repository using documented `GET /api/songs/{id}`.
 */
class JioSaavnMetadataRepository(
    private val okHttpClient: OkHttpClient = JioSaavnSearchRepository.defaultClient(),
    private val baseUrls: List<String> = JioSaavnSearchRepository.DEFAULT_BASE_URLS,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val allowPrivateHostsForTests: Boolean = false
) {

    sealed class MetadataResponse {
        data class Success(
            val track: JioSaavnTrack,
            val endpointHost: String,
            val latencyMs: Long,
            val fromCache: Boolean = false
        ) : MetadataResponse()

        data class Failure(
            val message: String,
            val httpStatusCode: Int? = null,
            val isRateLimited: Boolean = false
        ) : MetadataResponse()
    }

    private data class CachedMetadataEntry(
        val track: JioSaavnTrack,
        val endpointHost: String,
        val cachedAtMs: Long
    )

    private val metadataCache = object : LinkedHashMap<String, CachedMetadataEntry>(MAX_CACHE_ENTRIES + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedMetadataEntry>?): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }

    fun clearCache() {
        synchronized(metadataCache) { metadataCache.clear() }
    }

    fun invalidateTrack(songId: String) {
        synchronized(metadataCache) { metadataCache.remove(songId) }
    }

    suspend fun fetchTrackById(
        songId: String,
        forceFreshStream: Boolean = false
    ): MetadataResponse = withContext(Dispatchers.IO) {
        val cleanId = songId.trim()
        if (cleanId.isBlank()) {
            return@withContext MetadataResponse.Failure("Invalid JioSaavn song ID.")
        }

        val now = clockMs()
        if (!forceFreshStream) {
            val cached = synchronized(metadataCache) { metadataCache[cleanId] }
            if (cached != null && (now - cached.cachedAtMs) < STREAM_URL_CACHE_TTL_MS && cached.track.downloadUrls.isNotEmpty()) {
                return@withContext MetadataResponse.Success(
                    track = cached.track,
                    endpointHost = cached.endpointHost,
                    latencyMs = 0L,
                    fromCache = true
                )
            }
        }

        var lastFailure: MetadataResponse.Failure? = null

        for (rawBase in baseUrls) {
            val baseParsed = SecureUrlValidator.parseSafeHttpUrl(
                rawUrl = rawBase,
                allowHttp = allowPrivateHostsForTests,
                allowPrivateHosts = allowPrivateHostsForTests
            ) ?: continue

            val requestUrl = baseParsed.newBuilder()
                .addPathSegments("api/songs")
                .addPathSegment(cleanId)
                .build()

            val start = clockMs()
            try {
                val request = Request.Builder()
                    .url(requestUrl)
                    .header("Accept", "application/json")
                    .header("User-Agent", USER_AGENT)
                    .get()
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    val latency = (clockMs() - start).coerceAtLeast(0L)
                    val code = response.code
                    when {
                        code == 429 -> {
                            return@withContext MetadataResponse.Failure(
                                message = "Provider rate limit reached (HTTP 429).",
                                httpStatusCode = 429,
                                isRateLimited = true
                            )
                        }
                        !response.isSuccessful -> {
                            lastFailure = MetadataResponse.Failure(
                                message = "Provider returned HTTP $code for song lookup.",
                                httpStatusCode = code
                            )
                        }
                        else -> {
                            val body = SecureUrlValidator.readBoundedString(
                                body = response.body,
                                maxBytes = MAX_RESPONSE_BYTES
                            )
                            val track = parseSongLookupJson(
                                jsonText = body,
                                fetchedAtMs = clockMs(),
                                allowPrivateHostsForTests = allowPrivateHostsForTests
                            )
                            if (track != null) {
                                synchronized(metadataCache) {
                                    metadataCache[cleanId] = CachedMetadataEntry(
                                        track = track,
                                        endpointHost = baseParsed.host,
                                        cachedAtMs = clockMs()
                                    )
                                }
                                return@withContext MetadataResponse.Success(
                                    track = track,
                                    endpointHost = baseParsed.host,
                                    latencyMs = latency,
                                    fromCache = false
                                )
                            } else {
                                lastFailure = MetadataResponse.Failure(
                                    message = "Song metadata missing or malformed in provider response.",
                                    httpStatusCode = code
                                )
                            }
                        }
                    }
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (ioe: IOException) {
                lastFailure = MetadataResponse.Failure(
                    message = "Network error fetching JioSaavn song metadata."
                )
            } catch (t: Throwable) {
                lastFailure = MetadataResponse.Failure(
                    message = t.message ?: "Unexpected metadata parsing error."
                )
            }
        }

        lastFailure ?: MetadataResponse.Failure("Unable to fetch JioSaavn song metadata.")
    }

    companion object {
        private const val USER_AGENT = "MAYUR-Android/1.4 (HQAudioOptional)"
        private const val MAX_CACHE_ENTRIES = 64
        private const val STREAM_URL_CACHE_TTL_MS = 8L * 60_000L
        private const val MAX_RESPONSE_BYTES = 750_000L

        internal fun parseSongLookupJson(
            jsonText: String,
            fetchedAtMs: Long,
            allowPrivateHostsForTests: Boolean = false
        ): JioSaavnTrack? {
            if (jsonText.isBlank()) return null
            val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
            if (root.has("success") && !root.optBoolean("success", true)) return null

            val dataArray = root.optJSONArray("data")
            if (dataArray != null && dataArray.length() > 0) {
                val first = dataArray.optJSONObject(0) ?: return null
                return JioSaavnSearchRepository.parseSongJsonObject(
                    obj = first,
                    fetchedAtMs = fetchedAtMs,
                    allowPrivateHostsForTests = allowPrivateHostsForTests
                )
            }
            val dataObj = root.optJSONObject("data") ?: return null
            return JioSaavnSearchRepository.parseSongJsonObject(
                obj = dataObj,
                fetchedAtMs = fetchedAtMs,
                allowPrivateHostsForTests = allowPrivateHostsForTests
            )
        }
    }
}
