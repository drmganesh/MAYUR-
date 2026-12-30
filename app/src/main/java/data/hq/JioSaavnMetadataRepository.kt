package data.hq

import domain.hq.JioSaavnTrack
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import util.SecureUrlValidator
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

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

    private val inFlightLookups = ConcurrentHashMap<String, CompletableDeferred<MetadataResponse>>()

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

        if (!forceFreshStream) {
            inFlightLookups[cleanId]?.let { existing ->
                return@withContext existing.await()
            }
        }

        val deferred = CompletableDeferred<MetadataResponse>()
        val winner = if (!forceFreshStream) {
            val prev = inFlightLookups.putIfAbsent(cleanId, deferred)
            if (prev != null) {
                return@withContext prev.await()
            }
            true
        } else {
            false
        }

        try {
            var lastFailure: MetadataResponse.Failure? = null

            for (rawBase in baseUrls) {
                val baseParsed = SecureUrlValidator.parseSafeHttpUrl(
                    rawUrl = rawBase,
                    allowHttp = allowPrivateHostsForTests,
                    allowPrivateHosts = allowPrivateHostsForTests
                ) ?: continue

                // Support both `/api/songs/{id}` and OpenAPI query style `/api/songs?id={id}` (anirudhanishal/jiosaavn).
                val candidateUrls = listOf(
                    baseParsed.newBuilder()
                        .addPathSegments("api/songs")
                        .addPathSegment(cleanId)
                        .build(),
                    baseParsed.newBuilder()
                        .addPathSegments("api/songs")
                        .addQueryParameter("id", cleanId)
                        .build()
                )

                for (requestUrl in candidateUrls) {
                    val start = clockMs()
                    try {
                        val request = Request.Builder()
                            .url(requestUrl)
                            .header("Accept", "application/json")
                            .header("User-Agent", USER_AGENT)
                            .get()
                            .build()

                        var shouldTryQueryFallback = false
                        okHttpClient.newCall(request).execute().use { response ->
                            val latency = (clockMs() - start).coerceAtLeast(0L)
                            val code = response.code
                            when {
                                code == 429 -> {
                                    val rl = MetadataResponse.Failure(
                                        message = "Provider rate limit reached (HTTP 429).",
                                        httpStatusCode = 429,
                                        isRateLimited = true
                                    )
                                    if (winner) deferred.complete(rl)
                                    return@withContext rl
                                }
                                code == 404 && requestUrl == candidateUrls.first() -> {
                                    shouldTryQueryFallback = true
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
                                        val ok = MetadataResponse.Success(
                                            track = track,
                                            endpointHost = baseParsed.host,
                                            latencyMs = latency,
                                            fromCache = false
                                        )
                                        if (winner) deferred.complete(ok)
                                        return@withContext ok
                                    } else {
                                        lastFailure = MetadataResponse.Failure(
                                            message = "Song metadata missing or malformed in provider response.",
                                            httpStatusCode = code
                                        )
                                    }
                                }
                            }
                        }
                        if (!shouldTryQueryFallback) break
                    } catch (ce: kotlinx.coroutines.CancellationException) {
                        throw ce
                    } catch (ioe: IOException) {
                        lastFailure = MetadataResponse.Failure(
                            message = "Network error fetching JioSaavn song metadata."
                        )
                        break
                    } catch (t: Throwable) {
                        lastFailure = MetadataResponse.Failure(
                            message = t.message ?: "Unexpected metadata parsing error."
                        )
                        break
                    }
                }
            }

            val failure = lastFailure ?: MetadataResponse.Failure("Unable to fetch JioSaavn song metadata.")
            if (winner) deferred.complete(failure)
            failure
        } catch (t: Throwable) {
            if (winner) deferred.completeExceptionally(t)
            throw t
        } finally {
            if (winner) inFlightLookups.remove(cleanId, deferred)
        }
    }

    companion object {
        private const val USER_AGENT = "MAYUR-Android/1.6.1 (OptionalSecondaryProvider)"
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
