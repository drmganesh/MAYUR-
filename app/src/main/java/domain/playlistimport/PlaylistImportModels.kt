package domain.playlistimport

import domain.online.OnlineMusicProvider

enum class PlaylistImportProvider(
    val key: String,
    val displayName: String,
    val shortLabel: String
) {
    SPOTIFY(
        key = "spotify",
        displayName = "Spotify",
        shortLabel = "Spotify"
    ),
    YOUTUBE_MUSIC(
        key = OnlineMusicProvider.KEY_YOUTUBE_MUSIC,
        displayName = "YouTube Music",
        shortLabel = "YT Music"
    ),
    YOUTUBE(
        key = OnlineMusicProvider.KEY_YOUTUBE,
        displayName = "YouTube",
        shortLabel = "YouTube"
    ),
    EXPORTED_FILE(
        key = "exported_file",
        displayName = "Exported File",
        shortLabel = "File"
    );

    companion object {
        fun fromKey(raw: String?): PlaylistImportProvider {
            return entries.firstOrNull {
                it.key.equals(raw?.trim(), ignoreCase = true) ||
                    it.name.equals(raw?.trim(), ignoreCase = true)
            } ?: EXPORTED_FILE
        }
    }
}

enum class TrackMatchStatus {
    PENDING,
    MATCHED_EXACT,
    MATCHED_UNCERTAIN,
    MANUAL_OVERRIDE,
    UNAVAILABLE,
    FAILED;

    val isPlayableMatch: Boolean
        get() = this == MATCHED_EXACT || this == MATCHED_UNCERTAIN || this == MANUAL_OVERRIDE

    companion object {
        fun fromName(raw: String?): TrackMatchStatus {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: PENDING
        }
    }
}

enum class PlaylistImportJobStatus {
    PREVIEWING,
    READY_FOR_REVIEW,
    IMPORTING,
    COMPLETED,
    COMPLETED_WITH_WARNINGS,
    CANCELLED,
    FAILED;

    val isTerminal: Boolean
        get() = this == COMPLETED || this == COMPLETED_WITH_WARNINGS || this == CANCELLED || this == FAILED

    companion object {
        fun fromName(raw: String?): PlaylistImportJobStatus {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: PREVIEWING
        }
    }
}

enum class DuplicatePlaylistResolution {
    OPEN_EXISTING,
    MERGE_MISSING_TRACKS,
    CREATE_COPY
}

data class ParsedPlaylistUrl(
    val provider: PlaylistImportProvider,
    val playlistId: String,
    val canonicalUrl: String,
    val rawInput: String
)

data class ImportedTrackCandidate(
    val orderIndex: Int,
    val sourceTrackId: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val isAvailable: Boolean = true,
    val unavailableReason: String? = null,
    val directPlayableUrl: String? = null,
    val directProviderKey: String? = null,
    val directProviderName: String? = null,
    val directServiceId: Int = 0
)

data class ImportedPlaylistPreview(
    val provider: PlaylistImportProvider,
    val playlistId: String,
    val sourceUrl: String,
    val title: String,
    val creatorName: String = "",
    val artworkUrl: String? = null,
    val reportedTrackCount: Int = 0,
    val tracks: List<ImportedTrackCandidate> = emptyList(),
    val unavailableCount: Int = 0,
    val isPartial: Boolean = false,
    val warningMessage: String? = null
) {
    val totalExtractedCount: Int get() = tracks.size
}

data class TrackMatchCandidate(
    val stableId: Long,
    val serviceId: Int,
    val providerKey: String,
    val providerName: String,
    val contentUrl: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val confidence: Float = 0f
)

data class TrackMatchEvaluation(
    val status: TrackMatchStatus,
    val confidence: Float,
    val primaryMatch: TrackMatchCandidate? = null,
    val alternates: List<TrackMatchCandidate> = emptyList(),
    val errorReason: String? = null
)

data class PlaylistImportJobSummary(
    val jobId: String,
    val provider: PlaylistImportProvider,
    val sourceUrl: String,
    val providerPlaylistId: String,
    val mayurPlaylistId: Long?,
    val title: String,
    val creatorName: String,
    val artworkUrl: String?,
    val totalTracks: Int,
    val selectedTracks: Int,
    val processedTracks: Int,
    val matchedTracks: Int,
    val uncertainTracks: Int,
    val unavailableTracks: Int,
    val failedTracks: Int,
    val status: PlaylistImportJobStatus,
    val errorMessage: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val importedAt: Long?
) {
    val progressFraction: Float
        get() = if (selectedTracks <= 0) 0f else (processedTracks.toFloat() / selectedTracks.toFloat()).coerceIn(0f, 1f)
}

data class ImportedTrackReviewItem(
    val rowId: Long,
    val jobId: String,
    val trackOrder: Int,
    val sourceTrackId: String,
    val originalTitle: String,
    val originalArtist: String,
    val originalAlbum: String,
    val originalDurationMs: Long,
    val originalArtworkUrl: String?,
    val isSelected: Boolean,
    val matchStatus: TrackMatchStatus,
    val matchConfidence: Float,
    val matchedCandidate: TrackMatchCandidate?,
    val alternates: List<TrackMatchCandidate>,
    val errorReason: String?
)

sealed class PlaylistImportError(val userMessage: String, val isRetryable: Boolean = false) {
    data class InvalidUrl(val detail: String = "Enter a valid Spotify, YouTube Music, or YouTube playlist link.") :
        PlaylistImportError(detail, isRetryable = false)

    data class UnsupportedProvider(val detail: String = "This link is not a supported Spotify, YouTube Music, or YouTube playlist.") :
        PlaylistImportError(detail, isRetryable = false)

    data class NetworkError(val detail: String = "Network error while reading playlist. Check your connection and retry.") :
        PlaylistImportError(detail, isRetryable = true)

    data class RateLimited(
        val retryAfterSeconds: Int = 5,
        val detail: String = "The provider rate-limited this request. Wait a moment and retry."
    ) : PlaylistImportError(detail, isRetryable = true)

    data class SpotifyCredentialsUnavailable(
        val detail: String = "Spotify Web API access is not configured in this build. Connect Spotify or import an exported CSV, JSON, or M3U playlist file instead."
    ) : PlaylistImportError(detail, isRetryable = false)

    data class SpotifyAuthRequired(
        val detail: String = "This Spotify playlist is private or restricted. Sign in with Spotify to grant read access, or import an exported playlist file."
    ) : PlaylistImportError(detail, isRetryable = false)

    data class SpotifyTokenExpired(
        val detail: String = "Your Spotify session expired. Reconnect Spotify and retry."
    ) : PlaylistImportError(detail, isRetryable = true)

    data class PlaylistPrivateOrUnavailable(
        val detail: String = "This playlist is private, deleted, region-restricted, or unavailable."
    ) : PlaylistImportError(detail, isRetryable = false)

    data class EmptyPlaylist(
        val detail: String = "This playlist does not contain any importable tracks."
    ) : PlaylistImportError(detail, isRetryable = false)

    data class FileParseError(
        val detail: String = "Could not read tracks from the selected file. Supported formats: CSV, JSON, M3U/M3U8."
    ) : PlaylistImportError(detail, isRetryable = false)

    data object Cancelled : PlaylistImportError("Import cancelled.", isRetryable = true)
}

sealed class PlaylistImportResult<out T> {
    data class Success<T>(val data: T) : PlaylistImportResult<T>()
    data class Failure(val error: PlaylistImportError) : PlaylistImportResult<Nothing>()
}
