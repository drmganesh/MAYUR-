package playback

import com.example.model.Song
import data.hq.HQAudioFallbackManager
import data.hq.JioSaavnStreamResolver
import data.online.OnlineMusicRepository
import domain.hq.ActiveStreamProviderInfo
import domain.hq.HqResolutionDecision
import domain.online.AudioQualityPreference
import domain.online.OnlineErrorKind
import domain.online.OnlineResult
import domain.online.ResolvedOnlineStreamResult

/**
 * Coordinates MAYUR's dual-provider online music resolution with strict priority:
 *
 * 1. **PRIMARY**: NewPipe Extractor ([OnlineMusicRepository]).
 * 2. **SECONDARY**: JioSaavn ([HQAudioFallbackManager]) — used ONLY when:
 *    - NewPipe fails to resolve the requested track, OR
 *    - NewPipe resolves a stream below the quality threshold for the user's preference
 *      (e.g., < 256 kbps under [AudioQualityPreference.HIGHEST] or < 128 kbps under [AudioQualityPreference.AUTO]),
 *      AND JioSaavn is enabled/signed-in AND returns a high-confidence identity match with a strictly higher bitrate.
 *
 * Guarantees:
 * - Never replaces NewPipe as default or primary provider.
 * - Never downgrades a higher-bitrate NewPipe stream.
 * - Never silently swaps an already playing track mid-stream.
 * - Produces truthful [ActiveStreamProviderInfo] (never labels AAC/MP3 as lossless).
 */
class OnlineProviderManager(
    private val onlineRepository: OnlineMusicRepository,
    private val hqFallbackManager: HQAudioFallbackManager? = null
) {

    data class ResolutionOutcome(
        val result: OnlineResult<ResolvedOnlineStreamResult>,
        val usedSecondaryFallback: Boolean,
        val primaryExtractionDurationMs: Long,
        val fallbackNote: String? = null
    )

    suspend fun resolveTrack(
        song: Song,
        qualityPreference: AudioQualityPreference,
        manualStreamId: String? = null,
        forceRefresh: Boolean = false,
        excludedStreamIds: Set<String> = emptySet(),
        allowSecondary: Boolean = true,
        primaryResolverOverride: (suspend () -> OnlineResult<ResolvedOnlineStreamResult>)? = null
    ): ResolutionOutcome {
        val startNs = System.nanoTime()
        val primaryResult = if (primaryResolverOverride != null) {
            primaryResolverOverride()
        } else {
            onlineRepository.resolvePlayableStream(
                song = song,
                qualityPreference = qualityPreference,
                manualStreamId = manualStreamId,
                forceRefresh = forceRefresh,
                excludedStreamIds = excludedStreamIds
            )
        }
        val primaryExtractMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)

        val secondaryEligible = allowSecondary &&
            manualStreamId == null &&
            hqFallbackManager?.isHqActiveForPlayback() == true

        return when (primaryResult) {
            is OnlineResult.Success -> {
                val primaryStream = primaryResult.value
                val satisfiesPref = doesPrimarySatisfyPreference(primaryStream, qualityPreference)
                if (satisfiesPref || !secondaryEligible) {
                    return ResolutionOutcome(
                        result = primaryResult,
                        usedSecondaryFallback = false,
                        primaryExtractionDurationMs = primaryExtractMs,
                        fallbackNote = null
                    )
                }

                // NewPipe succeeded but below preferred quality threshold: check JioSaavn for a strictly better verified stream.
                val secondaryDecision = hqFallbackManager?.resolveOptionalHqStream(
                    song = song,
                    qualityPreference = qualityPreference,
                    excludedStreamIds = excludedStreamIds,
                    forceRefresh = forceRefresh
                )
                val upgraded = (secondaryDecision as? HqResolutionDecision.UseJioSaavnHq)?.resolvedStream
                val primaryBitrate = primaryStream.selectedStream.averageBitrateKbps
                val secondaryBitrate = upgraded?.selectedStream?.averageBitrateKbps ?: 0
                if (upgraded != null && secondaryBitrate > primaryBitrate) {
                    ResolutionOutcome(
                        result = OnlineResult.Success(upgraded),
                        usedSecondaryFallback = true,
                        primaryExtractionDurationMs = primaryExtractMs,
                        fallbackNote = "Upgraded via JioSaavn (${primaryBitrate} → ${secondaryBitrate} kbps)"
                    )
                } else {
                    ResolutionOutcome(
                        result = primaryResult,
                        usedSecondaryFallback = false,
                        primaryExtractionDurationMs = primaryExtractMs,
                        fallbackNote = "Kept NewPipe primary stream (${primaryBitrate} kbps)"
                    )
                }
            }

            is OnlineResult.Error -> {
                if (!secondaryEligible) {
                    return ResolutionOutcome(
                        result = primaryResult,
                        usedSecondaryFallback = false,
                        primaryExtractionDurationMs = primaryExtractMs,
                        fallbackNote = null
                    )
                }

                // NewPipe could not resolve the track: attempt JioSaavn secondary fallback.
                val secondaryDecision = hqFallbackManager?.resolveOptionalHqStream(
                    song = song,
                    qualityPreference = qualityPreference,
                    excludedStreamIds = excludedStreamIds,
                    forceRefresh = forceRefresh
                )
                when (secondaryDecision) {
                    is HqResolutionDecision.UseJioSaavnHq -> ResolutionOutcome(
                        result = OnlineResult.Success(secondaryDecision.resolvedStream),
                        usedSecondaryFallback = true,
                        primaryExtractionDurationMs = primaryExtractMs,
                        fallbackNote = "Fallback to JioSaavn (${secondaryDecision.verifiedBitrateKbps} kbps)"
                    )
                    is HqResolutionDecision.FallbackToPrimary -> ResolutionOutcome(
                        result = OnlineResult.Error(
                            kind = primaryResult.kind,
                            message = "${primaryResult.message} (Secondary JioSaavn fallback: ${secondaryDecision.reason})",
                            cause = primaryResult.cause,
                            isRetryable = primaryResult.isRetryable
                        ),
                        usedSecondaryFallback = false,
                        primaryExtractionDurationMs = primaryExtractMs,
                        fallbackNote = secondaryDecision.reason
                    )
                    else -> ResolutionOutcome(
                        result = primaryResult,
                        usedSecondaryFallback = false,
                        primaryExtractionDurationMs = primaryExtractMs,
                        fallbackNote = null
                    )
                }
            }
        }
    }

    suspend fun preloadTrack(
        song: Song,
        qualityPreference: AudioQualityPreference
    ): OnlineResult<ResolvedOnlineStreamResult> {
        return resolveTrack(
            song = song,
            qualityPreference = qualityPreference,
            manualStreamId = null,
            forceRefresh = false,
            allowSecondary = true,
            primaryResolverOverride = {
                onlineRepository.preloadNextTrackStream(
                    song = song,
                    qualityPreference = qualityPreference
                )
            }
        ).result
    }

    companion object {
        const val HIGHEST_PRIMARY_SATISFACTION_KBPS = 256
        const val AUTO_PRIMARY_SATISFACTION_KBPS = 128

        fun doesPrimarySatisfyPreference(
            resolved: ResolvedOnlineStreamResult,
            preference: AudioQualityPreference
        ): Boolean {
            val stream = resolved.selectedStream
            if (stream.isLossless) return true
            val kbps = stream.averageBitrateKbps
            return when (preference) {
                AudioQualityPreference.HIGHEST -> kbps >= HIGHEST_PRIMARY_SATISFACTION_KBPS
                AudioQualityPreference.AUTO -> kbps >= AUTO_PRIMARY_SATISFACTION_KBPS
                AudioQualityPreference.DATA_SAVER -> true
            }
        }

        fun buildActiveProviderInfo(
            resolved: ResolvedOnlineStreamResult?,
            isOfflineLocal: Boolean = false,
            secondaryEnabled: Boolean = false,
            secondaryStatusLabel: String = "Off",
            decodedSampleRateHz: Int = 0,
            decodedChannelCount: Int = 0,
            decodedBitrateKbps: Int = 0,
            decodedCodec: String = ""
        ): ActiveStreamProviderInfo {
            if (isOfflineLocal) {
                return ActiveStreamProviderInfo(
                    primaryProviderName = "NewPipe",
                    secondaryProviderName = "JioSaavn",
                    currentProviderKey = "local",
                    currentProviderName = "Offline Local File",
                    isSecondaryActive = false,
                    isOfflineLocal = true,
                    verifiedCodec = decodedCodec,
                    verifiedBitrateKbps = decodedBitrateKbps,
                    verifiedSampleRateHz = decodedSampleRateHz,
                    verifiedChannelCount = decodedChannelCount,
                    isLossless = decodedCodec.lowercase() in setOf("flac", "wav", "alac", "pcm", "aiff"),
                    statusNote = "Playing local device audio"
                )
            }
            if (resolved == null) {
                return ActiveStreamProviderInfo(
                    primaryProviderName = "NewPipe",
                    secondaryProviderName = "JioSaavn",
                    currentProviderKey = "",
                    currentProviderName = "Idle",
                    isSecondaryActive = false,
                    isOfflineLocal = false,
                    statusNote = if (secondaryEnabled) {
                        "Automatic (NewPipe primary • JioSaavn $secondaryStatusLabel)"
                    } else {
                        "Automatic (NewPipe primary • JioSaavn off)"
                    }
                )
            }
            val isSecondary = JioSaavnStreamResolver.isJioSaavnResolvedStream(resolved)
            val stream = resolved.selectedStream
            val sampleRate = decodedSampleRateHz.takeIf { it > 0 } ?: stream.sampleRateHz.coerceAtLeast(0)
            val channels = decodedChannelCount.takeIf { it > 0 } ?: stream.audioChannels.coerceAtLeast(0)
            val bitrate = stream.averageBitrateKbps.takeIf { it > 0 } ?: decodedBitrateKbps.coerceAtLeast(0)
            val codec = stream.codec.ifBlank { decodedCodec }
            val neverLosslessForLossy = stream.isLossless && codec.lowercase() !in setOf("aac", "mp3", "opus", "vorbis", "m4a")
            val availableLabels = resolved.availableStreams
                .filter { it.averageBitrateKbps > 0 }
                .sortedByDescending { it.averageBitrateKbps }
                .map { it.qualityLabel }
                .distinct()

            return ActiveStreamProviderInfo(
                primaryProviderName = "NewPipe",
                secondaryProviderName = "JioSaavn",
                currentProviderKey = resolved.providerKey,
                currentProviderName = if (isSecondary) "JioSaavn (Secondary)" else "NewPipe • ${resolved.providerName}",
                isSecondaryActive = isSecondary,
                isOfflineLocal = false,
                verifiedCodec = codec,
                verifiedBitrateKbps = bitrate,
                verifiedSampleRateHz = sampleRate,
                verifiedChannelCount = channels,
                availableQualityLabels = availableLabels,
                isLossless = neverLosslessForLossy,
                statusNote = if (isSecondary) {
                    "Supplied by secondary JioSaavn provider"
                } else {
                    "Supplied by primary NewPipe provider"
                }
            )
        }
    }
}
