package domain.hq

import domain.online.ResolvedOnlineStreamResult

/**
 * Persisted local settings for the optional HQ Audio (JioSaavn) provider.
 * Always defaults to OFF ([enabled] = false) so zero JioSaavn network calls occur unless
 * an authenticated user explicitly opts in.
 */
data class HqAudioSettings(
    val enabled: Boolean = false
) {
    companion object {
        val DEFAULT = HqAudioSettings(enabled = false)
    }
}

/**
 * Operational state of the optional JioSaavn HQ provider surfaced in Settings.
 */
enum class HqProviderConnectionStatus(val label: String) {
    LOCKED_GUEST("Sign in required"),
    DISABLED("Off (Default provider active)"),
    READY("Ready"),
    TESTING("Testing connection…"),
    CONNECTED("Connected"),
    RATE_LIMITED("Temporarily rate-limited"),
    UNAVAILABLE("Temporarily unavailable"),
    OFFLINE("Offline")
}

/**
 * Live diagnostic snapshot for the Settings screen.
 */
data class HqProviderStatusState(
    val status: HqProviderConnectionStatus = HqProviderConnectionStatus.DISABLED,
    val statusDetail: String = "HQ Audio is off. Using your default music source.",
    val lastCheckedAtMs: Long = 0L,
    val lastLatencyMs: Long? = null,
    val verifiedMaxBitrateKbps: Int? = null,
    val activeEndpointHost: String? = null,
    val lastActiveSourceLabel: String? = null,
    val lastVerifiedQualityLabel: String? = null,
    val isTestingConnection: Boolean = false
)

/**
 * Result of an explicit "Test provider connection" check in Settings.
 */
data class HqConnectionTestResult(
    val reachable: Boolean,
    val endpointHost: String,
    val latencyMs: Long,
    val httpStatusCode: Int? = null,
    val verifiedMaxBitrateKbps: Int? = null,
    val message: String
)

/**
 * Verified downloadable/streamable audio format parsed from JioSaavn API `downloadUrl` entries.
 */
data class JioSaavnAudioFormat(
    val qualityLabelRaw: String,
    val bitrateKbps: Int,
    val url: String,
    val container: String,
    val codec: String,
    val mimeType: String,
    val isVerified320Kbps: Boolean = bitrateKbps >= 320 && qualityLabelRaw.contains("320")
) {
    val truthfulQualityLabel: String
        get() = buildString {
            append(codec.uppercase().ifBlank { "AAC" })
            if (bitrateKbps > 0) {
                append(" • ")
                append(bitrateKbps)
                append(" kbps")
            }
        }
}

/**
 * Song metadata parsed from `sumitkolhe/jiosaavn-api` `/api/search/songs` or `/api/songs/{id}`.
 */
data class JioSaavnTrack(
    val id: String,
    val title: String,
    val primaryArtists: List<String>,
    val featuredArtists: List<String> = emptyList(),
    val albumName: String = "",
    val durationSec: Int = 0,
    val language: String = "",
    val year: String = "",
    val label: String = "",
    val explicitContent: Boolean = false,
    val artworkUrl: String? = null,
    val pageUrl: String? = null,
    val downloadUrls: List<JioSaavnAudioFormat> = emptyList(),
    val fetchedAtMs: Long = System.currentTimeMillis()
) {
    val combinedArtistText: String
        get() = (primaryArtists + featuredArtists)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(", ")

    val highestBitrateFormat: JioSaavnAudioFormat?
        get() = downloadUrls.maxByOrNull { it.bitrateKbps }
}

/**
 * Detailed outcome of strict multi-signal song matching between an original MAYUR online track
 * and candidate tracks returned by JioSaavn.
 */
data class SongMatchResult(
    val matchedTrack: JioSaavnTrack?,
    val confidenceScore: Double,
    val isConfidentMatch: Boolean,
    val titleScore: Double = 0.0,
    val artistScore: Double = 0.0,
    val durationScore: Double = 0.0,
    val albumScore: Double = 0.0,
    val languageScore: Double = 0.0,
    val rejectionReason: String? = null
) {
    companion object {
        fun rejected(reason: String, score: Double = 0.0): SongMatchResult = SongMatchResult(
            matchedTrack = null,
            confidenceScore = score,
            isConfidentMatch = false,
            rejectionReason = reason
        )
    }
}

/**
 * Decision produced by [data.hq.HQAudioFallbackManager] when resolving an online track.
 */
sealed class HqResolutionDecision {
    data class BypassToPrimary(val reason: String) : HqResolutionDecision()

    data class UseJioSaavnHq(
        val resolvedStream: ResolvedOnlineStreamResult,
        val matchedTrack: JioSaavnTrack,
        val matchConfidence: Double,
        val verifiedBitrateKbps: Int,
        val isVerified320Kbps: Boolean
    ) : HqResolutionDecision()

    data class FallbackToPrimary(
        val reason: String,
        val httpStatusCode: Int? = null
    ) : HqResolutionDecision()
}

/**
 * Rights & authentication eligibility for optional HQ Audio downloads.
 */
sealed class HqDownloadEligibility {
    data class Permitted(
        val matchedTrack: JioSaavnTrack,
        val format: JioSaavnAudioFormat,
        val matchConfidence: Double
    ) : HqDownloadEligibility()

    data class SignInRequired(val reason: String) : HqDownloadEligibility()

    data class DisabledByRightsPolicy(val reason: String) : HqDownloadEligibility()

    data class Unavailable(val reason: String) : HqDownloadEligibility()
}

/**
 * Legal attribution and rights notice required for the optional `sumitkolhe/jiosaavn-api` integration.
 */
object JioSaavnLegalNotice {
    const val REPOSITORY_NAME = "sumitkolhe/jiosaavn-api"
    const val REPOSITORY_URL = "https://github.com/sumitkolhe/jiosaavn-api"
    const val DOCS_URL = "https://sumitkolhe.gitbook.io/jiosaavn"
    const val COPYRIGHT_NOTICE = "Copyright (c) Sumit Kolhe — MIT License"
    const val DISCLAIMER =
        "HQ Audio uses the open-source unofficial JioSaavn API wrapper (MIT License, Copyright (c) Sumit Kolhe). " +
            "The MIT license covers the API wrapper software only and does not grant rights to underlying music recordings or downloads. " +
            "Streams are played at their actual verified bitrate without upsampling, and MAYUR automatically falls back to your default music source when HQ audio is unavailable."
    const val DOWNLOAD_RIGHTS_NOTICE =
        "HQ downloads are disabled unless permitted download rights are expressly established for the track. Streaming remains available when HQ Audio is enabled."
    const val PROVIDER_KEY = "jiosaavn_hq"
    const val PROVIDER_DISPLAY_NAME = "JioSaavn HQ"
    const val SERVICE_ID_JIOSAAVN_HQ = 9001
}
