package playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import data.online.NetworkConnectivityMonitor
import java.io.FileNotFoundException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Classifies Media3 online audio playback failures so upper layers can take the fastest,
 * cleanest recovery path (immediate URL refresh vs network-reconnection resume vs format fallback).
 */
enum class OnlinePlaybackErrorKind {
    EXPIRED_OR_FORBIDDEN,
    TRANSIENT_NETWORK,
    UNSUPPORTED_FORMAT,
    OTHER
}

/**
 * Music-specific Media3 buffering profile tuned for low startup latency, resilient
 * streaming on slow/unstable networks, and modest RAM usage (avoiding video-sized buffers).
 */
data class OnlineAudioBufferProfile(
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val bufferForPlaybackMs: Int,
    val bufferForPlaybackAfterRebufferMs: Int,
    val targetBufferBytes: Int,
    val backBufferMs: Int,
    val tierLabel: String
) {
    @OptIn(UnstableApi::class)
    fun toLoadControl(): DefaultLoadControl {
        return DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                minBufferMs,
                maxBufferMs,
                bufferForPlaybackMs,
                bufferForPlaybackAfterRebufferMs
            )
            .setTargetBufferBytes(targetBufferBytes)
            .setBackBuffer(backBufferMs, false)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
    }

    companion object {
        private const val MB = 1024 * 1024

        fun compute(
            isLowRam: Boolean,
            maxHeapMb: Long,
            networkTier: NetworkConnectivityMonitor.NetworkQualityTier
        ): OnlineAudioBufferProfile {
            if (isLowRam || maxHeapMb <= 192L) {
                return OnlineAudioBufferProfile(
                    minBufferMs = 12_000,
                    maxBufferMs = 28_000,
                    bufferForPlaybackMs = 350,
                    bufferForPlaybackAfterRebufferMs = 1_300,
                    targetBufferBytes = 4 * MB,
                    backBufferMs = 3_000,
                    tierLabel = "low_ram"
                )
            }
            return when (networkTier) {
                NetworkConnectivityMonitor.NetworkQualityTier.FAST -> OnlineAudioBufferProfile(
                    minBufferMs = 18_000,
                    maxBufferMs = 50_000,
                    bufferForPlaybackMs = 250,
                    bufferForPlaybackAfterRebufferMs = 1_000,
                    targetBufferBytes = 6 * MB,
                    backBufferMs = 5_000,
                    tierLabel = "fast_network"
                )

                NetworkConnectivityMonitor.NetworkQualityTier.CONSTRAINED,
                NetworkConnectivityMonitor.NetworkQualityTier.OFFLINE -> OnlineAudioBufferProfile(
                    minBufferMs = 24_000,
                    maxBufferMs = 60_000,
                    bufferForPlaybackMs = 450,
                    bufferForPlaybackAfterRebufferMs = 1_500,
                    targetBufferBytes = 8 * MB,
                    backBufferMs = 5_000,
                    tierLabel = "constrained_network"
                )

                NetworkConnectivityMonitor.NetworkQualityTier.STANDARD -> OnlineAudioBufferProfile(
                    minBufferMs = 20_000,
                    maxBufferMs = 55_000,
                    bufferForPlaybackMs = 320,
                    bufferForPlaybackAfterRebufferMs = 1_200,
                    targetBufferBytes = 6 * MB,
                    backBufferMs = 5_000,
                    tierLabel = "standard_network"
                )
            }
        }
    }
}

/**
 * Custom Media3 [LoadErrorHandlingPolicy] tailored for online audio streams:
 * - Fails immediately (`C.TIME_UNSET`) on expired/forbidden/missing HTTP responses (401/403/404/410/416)
 *   and unrecoverable parser errors so MAYUR refreshes expired signed URLs without wasting 6+ seconds retrying dead URLs.
 * - Applies controlled bounded exponential backoff (max 3 attempts) on transient 5xx, 429 (honoring Retry-After),
 *   and socket/network IO blips so temporary hiccups recover smoothly without infinite buffering loops.
 */
@OptIn(UnstableApi::class)
class OnlineAudioLoadErrorHandlingPolicy(
    private val maxTransientRetries: Int = DEFAULT_MAX_TRANSIENT_RETRIES
) : DefaultLoadErrorHandlingPolicy(maxTransientRetries) {

    override fun getMinimumLoadableRetryCount(dataType: Int): Int {
        return maxTransientRetries
    }

    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val errorCount = loadErrorInfo.errorCount
        if (errorCount > maxTransientRetries) {
            return C.TIME_UNSET
        }
        return computeRetryDelayMs(loadErrorInfo.exception, errorCount)
    }

    fun computeRetryDelayMs(exception: IOException, errorCount: Int): Long {
        if (errorCount <= 0 || errorCount > maxTransientRetries) {
            return C.TIME_UNSET
        }
        val httpError = findCause<HttpDataSource.InvalidResponseCodeException>(exception)
        if (httpError != null) {
            return when (val code = httpError.responseCode) {
                // Expired signed stream URLs, forbidden, missing, or invalid byte range:
                // NEVER waste seconds retrying; fail fast so resolver fetches a fresh stream URL immediately.
                401, 403, 404, 410, 416 -> C.TIME_UNSET

                // Rate-limited: bounded backoff respecting Retry-After header when present
                429 -> {
                    if (errorCount > 2) return C.TIME_UNSET
                    parseRetryAfterMs(httpError.headerFields)
                        ?: (1_000L * errorCount).coerceAtMost(MAX_BACKOFF_MS)
                }

                // Transient server-side error: short bounded exponential backoff
                in 500..599 -> {
                    parseRetryAfterMs(httpError.headerFields)
                        ?: transientBackoffMs(errorCount)
                }

                // Other 4xx client errors are non-retryable
                in 400..499 -> C.TIME_UNSET

                else -> transientBackoffMs(errorCount)
            }
        }

        // Unrecoverable format/container/position errors must fail immediately
        if (findCause<ParserException>(exception) != null ||
            findCause<FileNotFoundException>(exception) != null
        ) {
            return C.TIME_UNSET
        }
        val dataSourceErr = findCause<DataSourceException>(exception)
        if (dataSourceErr != null && dataSourceErr.reason == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE) {
            return C.TIME_UNSET
        }

        // Transient IO / socket / timeout errors: bounded exponential backoff
        return transientBackoffMs(errorCount)
    }

    private fun transientBackoffMs(errorCount: Int): Long {
        return when (errorCount) {
            1 -> 350L
            2 -> 900L
            3 -> 2_000L
            else -> C.TIME_UNSET
        }
    }

    private fun parseRetryAfterMs(headers: Map<String, List<String>>?): Long? {
        if (headers.isNullOrEmpty()) return null
        val raw = headers.entries
            .firstOrNull { it.key.equals("Retry-After", ignoreCase = true) }
            ?.value
            ?.firstOrNull()
            ?.trim()
            ?: return null
        val seconds = raw.toLongOrNull() ?: return null
        if (seconds <= 0L) return 350L
        return (seconds * 1_000L).coerceIn(350L, MAX_BACKOFF_MS)
    }

    companion object {
        const val DEFAULT_MAX_TRANSIENT_RETRIES = 3
        private const val MAX_BACKOFF_MS = 5_000L

        fun classifyPlaybackError(error: PlaybackException): OnlinePlaybackErrorKind {
            val httpError = findCause<HttpDataSource.InvalidResponseCodeException>(error)
            if (httpError != null) {
                return when (httpError.responseCode) {
                    401, 403, 404, 410, 416 -> OnlinePlaybackErrorKind.EXPIRED_OR_FORBIDDEN
                    429, in 500..599 -> OnlinePlaybackErrorKind.TRANSIENT_NETWORK
                    else -> OnlinePlaybackErrorKind.OTHER
                }
            }

            if (findCause<SocketTimeoutException>(error) != null ||
                findCause<UnknownHostException>(error) != null ||
                findCause<ConnectException>(error) != null ||
                findCause<SocketException>(error) != null
            ) {
                return OnlinePlaybackErrorKind.TRANSIENT_NETWORK
            }

            return when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> OnlinePlaybackErrorKind.EXPIRED_OR_FORBIDDEN

                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                PlaybackException.ERROR_CODE_TIMEOUT -> OnlinePlaybackErrorKind.TRANSIENT_NETWORK

                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                PlaybackException.ERROR_CODE_DECODING_FAILED,
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
                PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED -> OnlinePlaybackErrorKind.UNSUPPORTED_FORMAT

                else -> OnlinePlaybackErrorKind.OTHER
            }
        }

        private inline fun <reified T : Throwable> findCause(root: Throwable?): T? {
            var cursor = root
            var depth = 0
            while (cursor != null && depth < 12) {
                if (cursor is T) return cursor
                cursor = cursor.cause
                depth++
            }
            return null
        }
    }
}
