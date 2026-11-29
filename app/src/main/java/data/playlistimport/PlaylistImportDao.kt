package data.playlistimport

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistImportDao {

    @Query("SELECT * FROM imported_playlist_jobs ORDER BY updatedAt DESC LIMIT :limit")
    fun getAllJobsFlow(limit: Int = 30): Flow<List<ImportedPlaylistJobEntity>>

    @Query("SELECT * FROM imported_playlist_jobs WHERE jobId = :jobId LIMIT 1")
    fun getJobFlow(jobId: String): Flow<ImportedPlaylistJobEntity?>

    @Query("SELECT * FROM imported_playlist_jobs WHERE jobId = :jobId LIMIT 1")
    suspend fun getJobById(jobId: String): ImportedPlaylistJobEntity?

    @Query(
        "SELECT * FROM imported_playlist_jobs " +
            "WHERE provider = :provider AND providerPlaylistId = :providerPlaylistId AND mayurPlaylistId IS NOT NULL " +
            "ORDER BY importedAt DESC LIMIT 1"
    )
    suspend fun findCompletedJobForProviderPlaylist(
        provider: String,
        providerPlaylistId: String
    ): ImportedPlaylistJobEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertJob(job: ImportedPlaylistJobEntity)

    @Query(
        "UPDATE imported_playlist_jobs SET " +
            "selectedTracks = :selectedTracks, " +
            "processedTracks = :processedTracks, " +
            "matchedTracks = :matchedTracks, " +
            "uncertainTracks = :uncertainTracks, " +
            "unavailableTracks = :unavailableTracks, " +
            "failedTracks = :failedTracks, " +
            "status = :status, " +
            "errorMessage = :errorMessage, " +
            "mayurPlaylistId = :mayurPlaylistId, " +
            "updatedAt = :updatedAt, " +
            "importedAt = :importedAt " +
            "WHERE jobId = :jobId"
    )
    suspend fun updateJobProgress(
        jobId: String,
        selectedTracks: Int,
        processedTracks: Int,
        matchedTracks: Int,
        uncertainTracks: Int,
        unavailableTracks: Int,
        failedTracks: Int,
        status: String,
        errorMessage: String?,
        mayurPlaylistId: Long?,
        updatedAt: Long = System.currentTimeMillis(),
        importedAt: Long? = null
    )

    @Query(
        "UPDATE imported_playlist_jobs SET status = :status, errorMessage = :errorMessage, updatedAt = :updatedAt " +
            "WHERE jobId = :jobId"
    )
    suspend fun updateJobStatus(
        jobId: String,
        status: String,
        errorMessage: String? = null,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM imported_playlist_jobs WHERE jobId = :jobId")
    suspend fun deleteJob(jobId: String)

    // --- Tracks ---

    @Query("SELECT * FROM imported_playlist_tracks WHERE jobId = :jobId ORDER BY trackOrder ASC")
    fun getTracksForJobFlow(jobId: String): Flow<List<ImportedPlaylistTrackEntity>>

    @Query("SELECT * FROM imported_playlist_tracks WHERE jobId = :jobId ORDER BY trackOrder ASC")
    suspend fun getTracksForJobOnce(jobId: String): List<ImportedPlaylistTrackEntity>

    @Query("SELECT * FROM imported_playlist_tracks WHERE id = :rowId LIMIT 1")
    suspend fun getTrackByRowId(rowId: Long): ImportedPlaylistTrackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTracks(tracks: List<ImportedPlaylistTrackEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrack(track: ImportedPlaylistTrackEntity)

    @Query("UPDATE imported_playlist_tracks SET isSelected = :isSelected, updatedAt = :updatedAt WHERE id = :rowId")
    suspend fun updateTrackSelection(rowId: Long, isSelected: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE imported_playlist_tracks SET isSelected = :isSelected, updatedAt = :updatedAt WHERE jobId = :jobId")
    suspend fun setAllTracksSelected(jobId: String, isSelected: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query(
        "UPDATE imported_playlist_tracks SET " +
            "matchStatus = :matchStatus, " +
            "matchConfidence = :matchConfidence, " +
            "matchedTrackStableId = :matchedTrackStableId, " +
            "matchedServiceId = :matchedServiceId, " +
            "matchedProviderKey = :matchedProviderKey, " +
            "matchedProviderName = :matchedProviderName, " +
            "matchedContentUrl = :matchedContentUrl, " +
            "matchedTitle = :matchedTitle, " +
            "matchedArtist = :matchedArtist, " +
            "matchedAlbum = :matchedAlbum, " +
            "matchedDurationMs = :matchedDurationMs, " +
            "matchedArtworkUrl = :matchedArtworkUrl, " +
            "alternateCandidatesJson = :alternateCandidatesJson, " +
            "errorReason = :errorReason, " +
            "updatedAt = :updatedAt " +
            "WHERE id = :rowId"
    )
    suspend fun updateTrackMatchResult(
        rowId: Long,
        matchStatus: String,
        matchConfidence: Float,
        matchedTrackStableId: Long?,
        matchedServiceId: Int,
        matchedProviderKey: String?,
        matchedProviderName: String?,
        matchedContentUrl: String?,
        matchedTitle: String?,
        matchedArtist: String?,
        matchedAlbum: String?,
        matchedDurationMs: Long,
        matchedArtworkUrl: String?,
        alternateCandidatesJson: String,
        errorReason: String?,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM imported_playlist_tracks WHERE jobId = :jobId")
    suspend fun deleteTracksForJob(jobId: String)

    @Transaction
    suspend fun savePreviewJobAndTracks(
        job: ImportedPlaylistJobEntity,
        tracks: List<ImportedPlaylistTrackEntity>
    ) {
        upsertJob(job)
        deleteTracksForJob(job.jobId)
        tracks.chunked(200).forEach { batch ->
            upsertTracks(batch)
        }
    }

    @Transaction
    suspend fun deleteJobWithTracks(jobId: String) {
        deleteTracksForJob(jobId)
        deleteJob(jobId)
    }
}
