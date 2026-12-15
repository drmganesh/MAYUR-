package com.example.model

import android.net.Uri
import androidx.compose.runtime.Immutable

@Immutable
data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val uri: Uri,
    val dataPath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val trackNumber: Int = 0,
    val year: Int = 0,
    val genre: String = "Unknown Genre",
    val composer: String = "Unknown",
    val bitrateKbps: Int = 320,
    val sampleRateHz: Int = 44100,
    val bitDepth: Int = 16,
    val dateAdded: Long = 0L,
    val isFavorite: Boolean = false,
    val playCount: Int = 0,
    val lastPlayedTimestamp: Long = 0L,
    val lyrics: String? = null,
    val isDemoTrack: Boolean = false,
    val isOnline: Boolean = false,
    val sourceType: String = "LOCAL",
    val serviceId: Int = -1,
    val providerKey: String = "",
    val providerName: String = "",
    val contentUrl: String = "",
    val artworkUrl: String? = null,
    val uploaderUrl: String? = null,
    val streamCodec: String = "",
    val streamQualityLabel: String = "",
    val isBitrateKnown: Boolean = true,
    val isSampleRateKnown: Boolean = true
) {
    val durationFormatted: String
        get() {
            val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
            val minutes = totalSeconds / 60L
            val seconds = totalSeconds % 60L
            return if (seconds < 10L) "$minutes:0$seconds" else "$minutes:$seconds"
        }

    val audioFormatInfo: String
        get() {
            if (isOnline) {
                val sourceLabel = providerName.ifBlank { "Online" }
                if (streamQualityLabel.isNotBlank()) {
                    return "$sourceLabel • $streamQualityLabel"
                }
                val codecOrMime = when {
                    streamCodec.isNotBlank() -> streamCodec.uppercase()
                    mimeType.isNotBlank() -> mimeType.substringAfter('/').uppercase()
                    else -> ""
                }
                return buildString {
                    append(sourceLabel)
                    if (codecOrMime.isNotBlank()) {
                        append(" • ")
                        append(codecOrMime)
                    }
                    if (isBitrateKnown && bitrateKbps > 0) {
                        append(" • ")
                        append(bitrateKbps)
                        append(" kbps")
                    }
                    if (codecOrMime.isBlank() && (!isBitrateKnown || bitrateKbps <= 0)) {
                        append(" • Stream")
                    }
                }
            }
            val ext = when {
                mimeType.contains("flac", ignoreCase = true) || dataPath.endsWith(".flac", ignoreCase = true) -> "FLAC"
                mimeType.contains("wav", ignoreCase = true) || dataPath.endsWith(".wav", ignoreCase = true) -> "WAV"
                mimeType.contains("ogg", ignoreCase = true) || dataPath.endsWith(".ogg", ignoreCase = true) -> "OGG"
                mimeType.contains("opus", ignoreCase = true) || dataPath.endsWith(".opus", ignoreCase = true) -> "OPUS"
                mimeType.contains("aac", ignoreCase = true) || dataPath.endsWith(".aac", ignoreCase = true) -> "AAC"
                mimeType.contains("m4a", ignoreCase = true) || dataPath.endsWith(".m4a", ignoreCase = true) -> "M4A"
                else -> "MP3"
            }
            val sampleKhz = if (sampleRateHz >= 1000) "${sampleRateHz / 1000}kHz" else "${sampleRateHz}Hz"
            return "$ext • $bitrateKbps kbps • $sampleKhz • ${bitDepth}-bit"
        }
}

@Immutable
data class Album(
    val id: Long,
    val title: String,
    val artist: String,
    val songCount: Int,
    val year: Int,
    val artworkUri: Uri?
)

@Immutable
data class Artist(
    val id: Long,
    val name: String,
    val songCount: Int,
    val albumCount: Int
)

@Immutable
data class Genre(
    val name: String,
    val songCount: Int
)

@Immutable
data class MusicFolder(
    val path: String,
    val name: String,
    val songCount: Int
)

@Immutable
data class Playlist(
    val id: Long,
    val name: String,
    val songCount: Int,
    val createdAt: Long,
    val coverArtUri: String? = null,
    val isSmart: Boolean = false
)

enum class SortOption {
    TITLE_ASC,
    TITLE_DESC,
    ARTIST_ASC,
    ALBUM_ASC,
    DURATION_DESC,
    DATE_ADDED_DESC
}
