package data.playlistimport

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import domain.playlistimport.ImportedTrackReviewItem
import domain.playlistimport.PlaylistImportJobStatus
import domain.playlistimport.PlaylistImportJobSummary
import domain.playlistimport.PlaylistImportProvider
import domain.playlistimport.TrackMatchCandidate
import domain.playlistimport.TrackMatchStatus
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persists playlist import job metadata, source identity, progress counters, and linked MAYUR
 * playlist ID so imports survive app closure/interruption and prevent duplicate playlists.
 */
@Entity(
    tableName = "imported_playlist_jobs",
    indices = [
        Index(value = ["provider", "providerPlaylistId"]),
        Index(value = ["updatedAt"]),
        Index(value = ["mayurPlaylistId"])
    ]
)
data class ImportedPlaylistJobEntity(
    @PrimaryKey val jobId: String,
    val provider: String,
    val sourceUrl: String,
    val providerPlaylistId: String,
    val mayurPlaylistId: Long? = null,
    val title: String,
    val creatorName: String = "",
    val artworkUrl: String? = null,
    val totalTracks: Int = 0,
    val selectedTracks: Int = 0,
    val processedTracks: Int = 0,
    val matchedTracks: Int = 0,
    val uncertainTracks: Int = 0,
    val unavailableTracks: Int = 0,
    val failedTracks: Int = 0,
    val status: String = PlaylistImportJobStatus.PREVIEWING.name,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val importedAt: Long? = null
) {
    fun toSummary(): PlaylistImportJobSummary = PlaylistImportJobSummary(
        jobId = jobId,
        provider = PlaylistImportProvider.fromKey(provider),
        sourceUrl = sourceUrl,
        providerPlaylistId = providerPlaylistId,
        mayurPlaylistId = mayurPlaylistId,
        title = title,
        creatorName = creatorName,
        artworkUrl = artworkUrl,
        totalTracks = totalTracks,
        selectedTracks = selectedTracks,
        processedTracks = processedTracks,
        matchedTracks = matchedTracks,
        uncertainTracks = uncertainTracks,
        unavailableTracks = unavailableTracks,
        failedTracks = failedTracks,
        status = PlaylistImportJobStatus.fromName(status),
        errorMessage = errorMessage,
        createdAt = createdAt,
        updatedAt = updatedAt,
        importedAt = importedAt
    )
}

/**
 * Persists every track inside an import job, preserving original metadata, order, selection state,
 * match status, confidence, matched canonical content URL, and alternate candidates for review.
 */
@Entity(
    tableName = "imported_playlist_tracks",
    indices = [
        Index(value = ["jobId", "trackOrder"], unique = true),
        Index(value = ["jobId", "matchStatus"])
    ]
)
data class ImportedPlaylistTrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val jobId: String,
    val trackOrder: Int,
    val sourceTrackId: String,
    val originalTitle: String,
    val originalArtist: String,
    val originalAlbum: String = "",
    val originalDurationMs: Long = 0L,
    val originalArtworkUrl: String? = null,
    val isSelected: Boolean = true,
    val matchStatus: String = TrackMatchStatus.PENDING.name,
    val matchConfidence: Float = 0f,
    val matchedTrackStableId: Long? = null,
    val matchedServiceId: Int = 0,
    val matchedProviderKey: String? = null,
    val matchedProviderName: String? = null,
    val matchedContentUrl: String? = null,
    val matchedTitle: String? = null,
    val matchedArtist: String? = null,
    val matchedAlbum: String? = null,
    val matchedDurationMs: Long = 0L,
    val matchedArtworkUrl: String? = null,
    val alternateCandidatesJson: String = "[]",
    val errorReason: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toReviewItem(): ImportedTrackReviewItem {
        val matched = if (
            matchedTrackStableId != null &&
            !matchedContentUrl.isNullOrBlank() &&
            !matchedProviderKey.isNullOrBlank()
        ) {
            TrackMatchCandidate(
                stableId = matchedTrackStableId,
                serviceId = matchedServiceId,
                providerKey = matchedProviderKey,
                providerName = matchedProviderName.orEmpty().ifBlank { "Online" },
                contentUrl = matchedContentUrl,
                title = matchedTitle.orEmpty().ifBlank { originalTitle },
                artist = matchedArtist.orEmpty().ifBlank { originalArtist },
                album = matchedAlbum.orEmpty(),
                durationMs = matchedDurationMs,
                artworkUrl = matchedArtworkUrl ?: originalArtworkUrl,
                confidence = matchConfidence
            )
        } else {
            null
        }
        return ImportedTrackReviewItem(
            rowId = id,
            jobId = jobId,
            trackOrder = trackOrder,
            sourceTrackId = sourceTrackId,
            originalTitle = originalTitle,
            originalArtist = originalArtist,
            originalAlbum = originalAlbum,
            originalDurationMs = originalDurationMs,
            originalArtworkUrl = originalArtworkUrl,
            isSelected = isSelected,
            matchStatus = TrackMatchStatus.fromName(matchStatus),
            matchConfidence = matchConfidence,
            matchedCandidate = matched,
            alternates = PlaylistImportJsonCodec.decodeCandidates(alternateCandidatesJson),
            errorReason = errorReason
        )
    }
}

internal object PlaylistImportJsonCodec {

    fun encodeCandidates(candidates: List<TrackMatchCandidate>): String {
        val array = JSONArray()
        candidates.take(6).forEach { c ->
            val obj = JSONObject()
            obj.put("stableId", c.stableId)
            obj.put("serviceId", c.serviceId)
            obj.put("providerKey", c.providerKey)
            obj.put("providerName", c.providerName)
            obj.put("contentUrl", c.contentUrl)
            obj.put("title", c.title)
            obj.put("artist", c.artist)
            obj.put("album", c.album)
            obj.put("durationMs", c.durationMs)
            if (c.artworkUrl != null) obj.put("artworkUrl", c.artworkUrl)
            obj.put("confidence", c.confidence.toDouble())
            array.put(obj)
        }
        return array.toString()
    }

    fun decodeCandidates(json: String?): List<TrackMatchCandidate> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            val result = ArrayList<TrackMatchCandidate>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("contentUrl", "")
                if (url.isBlank()) continue
                result.add(
                    TrackMatchCandidate(
                        stableId = obj.optLong("stableId", 0L),
                        serviceId = obj.optInt("serviceId", 0),
                        providerKey = obj.optString("providerKey", ""),
                        providerName = obj.optString("providerName", "Online"),
                        contentUrl = url,
                        title = obj.optString("title", ""),
                        artist = obj.optString("artist", ""),
                        album = obj.optString("album", ""),
                        durationMs = obj.optLong("durationMs", 0L),
                        artworkUrl = obj.optString("artworkUrl", "").takeIf { it.isNotBlank() },
                        confidence = obj.optDouble("confidence", 0.0).toFloat()
                    )
                )
            }
            result
        }.getOrElse { emptyList() }
    }
}
