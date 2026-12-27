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
    val isVerified320Kbps: Boolean = bitrateKbps >= 320 && qualityLabelRaw.contains("320"),
    val sampleRateHz: Int = 0
) {
    val truthfulQualityLabel: String
        get() = buildString {
            append(codec.uppercase().ifBlank { "AAC" })
            if (bitrateKbps > 0) {
                append(" • ")
                append(bitrateKbps)
                append(" kbps")
            }
            if (sampleRateHz > 0) {
                append(" • ")
                append(String.format(java.util.Locale.US, "%.1f kHz", sampleRateHz / 1000.0))
            }
        }
}

/**
 * Song metadata parsed from JioSaavn API (`anirudhanishal/jiosaavn`, `/api/search/songs` or `/api/songs`).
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
    val hasLyrics: Boolean = false,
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
 * Album metadata parsed from `GET /api/albums`.
 */
data class JioSaavnAlbum(
    val id: String,
    val name: String,
    val year: String = "",
    val language: String = "",
    val primaryArtists: List<String> = emptyList(),
    val songCount: Int = 0,
    val artworkUrl: String? = null,
    val pageUrl: String? = null,
    val songs: List<JioSaavnTrack> = emptyList()
)

/**
 * Artist metadata parsed from `GET /api/artists`.
 */
data class JioSaavnArtist(
    val id: String,
    val name: String,
    val imageUrl: String? = null,
    val followerCount: Long = 0L,
    val bio: String = "",
    val pageUrl: String? = null,
    val topSongs: List<JioSaavnTrack> = emptyList(),
    val topAlbums: List<JioSaavnAlbum> = emptyList()
)

/**
 * Playlist metadata parsed from `GET /api/playlists`.
 */
data class JioSaavnPlaylist(
    val id: String,
    val name: String,
    val description: String = "",
    val language: String = "",
    val songCount: Int = 0,
    val artworkUrl: String? = null,
    val pageUrl: String? = null,
    val songs: List<JioSaavnTrack> = emptyList()
)

/**
 * Lyrics payload parsed from `GET /api/lyrics`.
 */
data class JioSaavnLyrics(
    val songId: String,
    val lyrics: String,
    val syncedLyrics: String? = null,
    val copyright: String? = null,
    val snippet: String? = null
)

/**
 * Result of verifying a stream URL before handing it to Media3.
 */
data class StreamUrlVerificationResult(
    val isValid: Boolean,
    val httpStatusCode: Int? = null,
    val contentType: String? = null,
    val contentLengthBytes: Long = -1L,
    val reason: String = ""
)

/**
 * Live snapshot of MAYUR's primary/secondary provider routing and the currently playing stream.
 */
data class ActiveStreamProviderInfo(
    val primaryProviderName: String = "NewPipe",
    val secondaryProviderName: String = "JioSaavn",
    val currentProviderKey: String = "",
    val currentProviderName: String = "",
    val isSecondaryActive: Boolean = false,
    val isOfflineLocal: Boolean = false,
    val verifiedCodec: String = "",
    val verifiedBitrateKbps: Int = 0,
    val verifiedSampleRateHz: Int = 0,
    val verifiedChannelCount: Int = 0,
    val availableQualityLabels: List<String> = emptyList(),
    val isLossless: Boolean = false,
    val statusNote: String = "Automatic (NewPipe primary)"
) {
    val verifiedQualitySummary: String
        get() = buildString {
            if (verifiedCodec.isNotBlank()) {
                append(verifiedCodec.uppercase())
            }
            if (verifiedBitrateKbps > 0) {
                if (isNotEmpty()) append(" • ")
                append("$verifiedBitrateKbps kbps")
            }
            if (verifiedSampleRateHz > 0) {
                if (isNotEmpty()) append(" • ")
                append(String.format(java.util.Locale.US, "%.1f kHz", verifiedSampleRateHz / 1000.0))
            }
            if (verifiedChannelCount > 0) {
                if (isNotEmpty()) append(" • ")
                append(if (verifiedChannelCount == 1) "Mono" else if (verifiedChannelCount == 2) "Stereo" else "${verifiedChannelCount}ch")
            }
        }.ifBlank { "Unavailable until playback starts" }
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
 * Legal attribution and rights notice required for the optional `anirudhanishal/jiosaavn` integration
 * (and compatible upstream MIT-licensed JioSaavn API wrappers).
 */
object JioSaavnLegalNotice {
    const val REPOSITORY_NAME = "anirudhanishal/jiosaavn"
    const val REPOSITORY_URL = "https://github.com/anirudhanishal/jiosaavn"
    const val UPSTREAM_REPOSITORY_URL = "https://github.com/sumitkolhe/jiosaavn-api"
    const val DOCS_URL = "https://github.com/anirudhanishal/jiosaavn#readme"
    const val COPYRIGHT_NOTICE = "MIT License (unofficial API wrapper)"
    const val DISCLAIMER =
        "NewPipe Extractor remains MAYUR's primary online music provider. Optional secondary HQ Audio uses the unofficial open-source " +
            "JioSaavn API wrapper (anirudhanishal/jiosaavn, compatible with shnwazdev-jiosaavn-api & sumitkolhe/jiosaavn-api — MIT License). " +
            "The MIT license covers the wrapper software only and does not grant rights to underlying music recordings or downloads. " +
            "Uptime, endpoints, and stream bitrates are not guaranteed. Streams are never upsampled or labeled lossless when AAC/MP3, " +
            "and MAYUR falls back to NewPipe whenever JioSaavn is unavailable or fails verification."
    const val DOWNLOAD_RIGHTS_NOTICE =
        "HQ downloads are disabled unless permitted download rights are expressly established for the track. Streaming remains available when HQ Audio is enabled."
    const val PROVIDER_KEY = "jiosaavn_hq"
    const val PROVIDER_DISPLAY_NAME = "JioSaavn HQ"
    const val SERVICE_ID_JIOSAAVN_HQ = 9001
}
