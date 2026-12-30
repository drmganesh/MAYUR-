package data.hq

import com.example.model.Song
import domain.hq.JioSaavnAudioFormat
import domain.hq.JioSaavnLegalNotice
import domain.hq.JioSaavnTrack
import domain.hq.StreamUrlVerificationResult
import domain.online.AudioQualityPreference
import domain.online.OnlineAudioStreamOption
import domain.online.ResolvedOnlineStreamResult
import domain.online.StreamDeliveryType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import util.SecureUrlValidator
import java.io.IOException

/**
 * Resolves a verified [JioSaavnTrack] into a [ResolvedOnlineStreamResult] compatible with
 * MAYUR's single Media3 ExoPlayer pipeline (`OnlinePlaybackHandler` / `UnifiedPlaybackController`).
 */
class JioSaavnStreamResolver(
    private val metadataRepository: JioSaavnMetadataRepository,
    private val okHttpClient: OkHttpClient = JioSaavnSearchRepository.defaultClient(),
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val allowPrivateHostsForTests: Boolean = false
) {

    data class StreamBuildResult(
        val resolved: ResolvedOnlineStreamResult,
        val selectedFormat: JioSaavnAudioFormat,
        val isVerified320Kbps: Boolean
    )

    fun buildResolvedStream(
        originalSong: Song,
        matchedTrack: JioSaavnTrack,
        qualityPreference: AudioQualityPreference,
        excludedStreamIds: Set<String> = emptySet(),
        requireMinimumHqBitrateKbps: Int = DEFAULT_MIN_HQ_BITRATE_KBPS
    ): StreamBuildResult? {
        val validFormats = matchedTrack.downloadUrls
            .filter { format ->
                SecureUrlValidator.parseSafeHttpUrl(
                    rawUrl = format.url,
                    allowHttp = allowPrivateHostsForTests,
                    allowPrivateHosts = allowPrivateHostsForTests
                ) != null && format.bitrateKbps > 0
            }
            .sortedByDescending { it.bitrateKbps }

        if (validFormats.isEmpty()) return null

        val now = clockMs()
        val options = validFormats.map { fmt ->
            OnlineAudioStreamOption(
                id = buildStreamOptionId(matchedTrack.id, fmt.bitrateKbps),
                url = fmt.url,
                mimeType = fmt.mimeType,
                codec = fmt.codec.uppercase(),
                formatName = fmt.container.uppercase(),
                averageBitrateKbps = fmt.bitrateKbps,
                deliveryType = StreamDeliveryType.PROGRESSIVE_HTTP,
                isAudioOnly = true,
                isLossless = false,
                headers = mapOf(
                    "User-Agent" to "MAYUR-Android/1.6.0 (Media3)",
                    "Accept" to "*/*"
                ),
                extractedAtMs = now,
                sampleRateHz = fmt.sampleRateHz.coerceAtLeast(0),
                audioChannels = 2
            )
        }

        val selectable = options.filter { it.id !in excludedStreamIds }
        if (selectable.isEmpty()) return null

        val chosenOption = selectBestOptionForPreference(selectable, qualityPreference) ?: return null
        val chosenFormat = validFormats.firstOrNull {
            buildStreamOptionId(matchedTrack.id, it.bitrateKbps) == chosenOption.id
        } ?: return null

        val effectiveFloor = if (qualityPreference == AudioQualityPreference.DATA_SAVER) {
            DATA_SAVER_MIN_BITRATE_KBPS
        } else {
            requireMinimumHqBitrateKbps
        }
        if (chosenFormat.bitrateKbps < effectiveFloor) {
            return null
        }

        val originalContentUrl = originalSong.contentUrl.ifBlank { originalSong.uri.toString() }
        val durationMs = when {
            originalSong.durationMs > 0L -> originalSong.durationMs
            matchedTrack.durationSec > 0 -> matchedTrack.durationSec * 1000L
            else -> 0L
        }

        val resolved = ResolvedOnlineStreamResult(
            serviceId = JioSaavnLegalNotice.SERVICE_ID_JIOSAAVN_HQ,
            providerKey = JioSaavnLegalNotice.PROVIDER_KEY,
            providerName = buildTruthfulProviderLabel(chosenFormat),
            contentUrl = originalContentUrl,
            title = originalSong.title,
            artist = originalSong.artist,
            artistUrl = originalSong.uploaderUrl,
            durationMs = durationMs,
            artworkUrl = originalSong.artworkUrl ?: matchedTrack.artworkUrl,
            selectedStream = chosenOption,
            availableStreams = options,
            isLive = false,
            viewCount = -1L,
            relatedTracks = emptyList(),
            extractedAtMs = now,
            expiresAtMs = now + STREAM_TTL_MS,
            fromCache = false
        )

        return StreamBuildResult(
            resolved = resolved,
            selectedFormat = chosenFormat,
            isVerified320Kbps = chosenFormat.isVerified320Kbps
        )
    }

    suspend fun refreshExpiredStream(
        originalSong: Song,
        jioSaavnSongId: String,
        qualityPreference: AudioQualityPreference,
        excludedStreamIds: Set<String> = emptySet()
    ): StreamBuildResult? {
        metadataRepository.invalidateTrack(jioSaavnSongId)
        return when (val lookup = metadataRepository.fetchTrackById(jioSaavnSongId, forceFreshStream = true)) {
            is JioSaavnMetadataRepository.MetadataResponse.Success -> {
                buildResolvedStream(
                    originalSong = originalSong,
                    matchedTrack = lookup.track,
                    qualityPreference = qualityPreference,
                    excludedStreamIds = excludedStreamIds
                )
            }
            is JioSaavnMetadataRepository.MetadataResponse.Failure -> null
        }
    }

    /**
     * Verifies a candidate remote stream URL before playback using strict HTTPS/SSRF validation
     * and a lightweight HTTP HEAD request (falling back to a 1-byte Range GET only on HTTP 405).
     */
    suspend fun verifyStreamUrl(rawUrl: String): StreamUrlVerificationResult = withContext(Dispatchers.IO) {
        val safeUrl = SecureUrlValidator.parseSafeHttpUrl(
            rawUrl = rawUrl,
            allowHttp = allowPrivateHostsForTests,
            allowPrivateHosts = allowPrivateHostsForTests
        ) ?: return@withContext StreamUrlVerificationResult(
            isValid = false,
            reason = "Stream URL rejected by security validator."
        )

        try {
            val headReq = Request.Builder()
                .url(safeUrl)
                .head()
                .header("User-Agent", "MAYUR-Android/1.6.0 (Media3)")
                .build()

            okHttpClient.newCall(headReq).execute().use { resp ->
                if (resp.code == 405 || resp.code == 501) {
                    val rangeReq = Request.Builder()
                        .url(safeUrl)
                        .get()
                        .header("Range", "bytes=0-0")
                        .header("User-Agent", "MAYUR-Android/1.6.0 (Media3)")
                        .build()
                    okHttpClient.newCall(rangeReq).execute().use { rangeResp ->
                        val ok = rangeResp.isSuccessful || rangeResp.code == 206
                        val contentType = rangeResp.header("Content-Type")
                        return@withContext StreamUrlVerificationResult(
                            isValid = ok && isAcceptableAudioContentType(contentType),
                            httpStatusCode = rangeResp.code,
                            contentType = contentType,
                            contentLengthBytes = rangeResp.body?.contentLength() ?: -1L,
                            reason = if (ok) "Verified via byte-range probe" else "HTTP ${rangeResp.code}"
                        )
                    }
                }
                val contentType = resp.header("Content-Type")
                val ok = resp.isSuccessful && isAcceptableAudioContentType(contentType)
                StreamUrlVerificationResult(
                    isValid = ok,
                    httpStatusCode = resp.code,
                    contentType = contentType,
                    contentLengthBytes = resp.header("Content-Length")?.toLongOrNull() ?: -1L,
                    reason = if (ok) "Verified" else "HTTP ${resp.code} (${contentType ?: "unknown content type"})"
                )
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (ioe: IOException) {
            StreamUrlVerificationResult(isValid = false, reason = ioe.message ?: "Network error verifying stream URL.")
        }
    }

    private fun isAcceptableAudioContentType(rawType: String?): Boolean {
        if (rawType.isNullOrBlank()) return true // CDN may omit Content-Type on HEAD
        val lower = rawType.lowercase(java.util.Locale.ROOT)
        return lower.startsWith("audio/") ||
            lower.startsWith("video/mp4") ||
            lower.contains("octet-stream") ||
            lower.contains("mp4")
    }

    private fun selectBestOptionForPreference(
        options: List<OnlineAudioStreamOption>,
        preference: AudioQualityPreference
    ): OnlineAudioStreamOption? {
        return when (preference) {
            AudioQualityPreference.HIGHEST, AudioQualityPreference.AUTO -> {
                options.maxByOrNull { it.averageBitrateKbps }
            }
            AudioQualityPreference.DATA_SAVER -> {
                options.filter { it.averageBitrateKbps in 96..160 }
                    .maxByOrNull { it.averageBitrateKbps }
                    ?: options.minByOrNull { it.averageBitrateKbps }
            }
        }
    }

    companion object {
        const val DEFAULT_MIN_HQ_BITRATE_KBPS = 160
        private const val DATA_SAVER_MIN_BITRATE_KBPS = 96
        private const val STREAM_TTL_MS = 12L * 60_000L

        fun buildStreamOptionId(jioSaavnSongId: String, bitrateKbps: Int): String {
            return "jiosaavn:${jioSaavnSongId}:${bitrateKbps}kbps"
        }

        fun extractJioSaavnSongId(resolved: ResolvedOnlineStreamResult): String? {
            if (resolved.providerKey != JioSaavnLegalNotice.PROVIDER_KEY) return null
            val parts = resolved.selectedStream.id.split(':')
            return if (parts.size >= 3 && parts[0] == "jiosaavn") parts[1].takeIf { it.isNotBlank() } else null
        }

        fun isJioSaavnResolvedStream(resolved: ResolvedOnlineStreamResult?): Boolean {
            return resolved?.providerKey == JioSaavnLegalNotice.PROVIDER_KEY
        }

        fun buildTruthfulProviderLabel(format: JioSaavnAudioFormat): String {
            return if (format.isVerified320Kbps) {
                "${JioSaavnLegalNotice.PROVIDER_DISPLAY_NAME} (320 kbps)"
            } else {
                "${JioSaavnLegalNotice.PROVIDER_DISPLAY_NAME} (${format.bitrateKbps} kbps)"
            }
        }
    }
}
