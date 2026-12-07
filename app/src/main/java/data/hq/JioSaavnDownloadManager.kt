package data.hq

import com.example.model.Song
import data.download.DownloadManagerCoordinator
import data.online.OnlineTrackMapper
import domain.download.DownloadFormatCandidate
import domain.download.DownloadQualityOption
import domain.download.DownloadTask
import domain.hq.HqDownloadEligibility
import domain.hq.HqResolutionDecision
import domain.hq.JioSaavnAudioFormat
import domain.hq.JioSaavnLegalNotice
import domain.hq.JioSaavnTrack
import domain.online.AudioQualityPreference
import domain.online.OnlineTrack
import domain.online.StreamDeliveryType

fun interface HqDownloadRightsPolicy {
    fun isDownloadExpresslyPermitted(track: JioSaavnTrack, format: JioSaavnAudioFormat): Boolean

    companion object {
        val DEFAULT_STRICT_POLICY = HqDownloadRightsPolicy { _, _ -> false }
    }
}

class JioSaavnDownloadManager(
    private val availabilityChecker: HQAudioAvailabilityChecker,
    private val fallbackManager: HQAudioFallbackManager,
    private val isSignedInProvider: () -> Boolean,
    private val rightsPolicy: HqDownloadRightsPolicy = HqDownloadRightsPolicy.DEFAULT_STRICT_POLICY
) {

    suspend fun evaluateDownloadEligibility(song: Song): HqDownloadEligibility {
        if (!isSignedInProvider()) {
            return HqDownloadEligibility.SignInRequired(
                "Sign in to MAYUR to access optional HQ Audio features."
            )
        }
        val check = availabilityChecker.checkCurrentEligibility()
        if (!check.allowed) {
            return HqDownloadEligibility.Unavailable(check.reason)
        }

        return when (val decision = fallbackManager.resolveOptionalHqStream(
            song = song,
            qualityPreference = AudioQualityPreference.HIGHEST
        )) {
            is HqResolutionDecision.BypassToPrimary -> {
                HqDownloadEligibility.Unavailable(decision.reason)
            }
            is HqResolutionDecision.FallbackToPrimary -> {
                HqDownloadEligibility.Unavailable(decision.reason)
            }
            is HqResolutionDecision.UseJioSaavnHq -> {
                val format = decision.matchedTrack.downloadUrls
                    .firstOrNull { it.bitrateKbps == decision.verifiedBitrateKbps }
                    ?: decision.matchedTrack.highestBitrateFormat
                    ?: return HqDownloadEligibility.Unavailable("No verified HQ stream format found.")

                if (!rightsPolicy.isDownloadExpresslyPermitted(decision.matchedTrack, format)) {
                    return HqDownloadEligibility.DisabledByRightsPolicy(
                        JioSaavnLegalNotice.DOWNLOAD_RIGHTS_NOTICE
                    )
                }

                HqDownloadEligibility.Permitted(
                    matchedTrack = decision.matchedTrack,
                    format = format,
                    matchConfidence = decision.matchConfidence
                )
            }
        }
    }

    suspend fun enqueuePermittedHqDownload(
        track: OnlineTrack,
        coordinator: DownloadManagerCoordinator,
        targetFolderUri: String,
        scheduleWork: Boolean = true
    ): Result<DownloadTask> {
        val song = OnlineTrackMapper.toUnifiedSong(track)
        return when (val eligibility = evaluateDownloadEligibility(song)) {
            is HqDownloadEligibility.SignInRequired -> {
                Result.failure(SecurityException(eligibility.reason))
            }
            is HqDownloadEligibility.DisabledByRightsPolicy -> {
                Result.failure(IllegalStateException(eligibility.reason))
            }
            is HqDownloadEligibility.Unavailable -> {
                Result.failure(IllegalStateException(eligibility.reason))
            }
            is HqDownloadEligibility.Permitted -> {
                val candidate = toDownloadFormatCandidate(eligibility.matchedTrack, eligibility.format)
                coordinator.enqueueDownload(
                    track = track,
                    qualityOption = DownloadQualityOption.BEST_AVAILABLE,
                    selectedCandidate = candidate,
                    targetFolderUri = targetFolderUri,
                    scheduleWork = scheduleWork
                )
            }
        }
    }

    fun toDownloadFormatCandidate(
        track: JioSaavnTrack,
        format: JioSaavnAudioFormat
    ): DownloadFormatCandidate {
        val codecName = format.codec.uppercase().ifBlank { "AAC" }
        val codecLabel = "$codecName (JioSaavn HQ)"
        return DownloadFormatCandidate(
            streamId = JioSaavnStreamResolver.buildStreamOptionId(track.id, format.bitrateKbps),
            codecLabel = codecLabel,
            containerExtension = format.container.lowercase().ifBlank { "m4a" },
            mimeType = format.mimeType,
            bitrateKbps = format.bitrateKbps,
            contentLengthBytes = -1L,
            streamUrl = format.url,
            isLossless = false,
            isAudioOnly = true,
            deliveryType = StreamDeliveryType.PROGRESSIVE_HTTP
        )
    }
}
