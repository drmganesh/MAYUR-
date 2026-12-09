package data.playlistimport

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.SonoraDatabase
import data.online.NetworkConnectivityMonitor
import data.online.OnlineMusicRepository
import domain.playlistimport.DuplicatePlaylistResolution
import domain.playlistimport.PlaylistImportError
import domain.playlistimport.PlaylistImportResult
import kotlinx.coroutines.CancellationException

/**
 * WorkManager background worker that executes playlist track matching and native MAYUR playlist
 * creation reliably across app closures, process restarts, and large playlists.
 * Every track's progress is committed incrementally to Room via [PlaylistImportRepository].
 */
class PlaylistImportWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_JOB_ID = "playlist_import_job_id"
        const val KEY_RETRY_ONLY_FAILED = "playlist_import_retry_failed"
        const val KEY_DUPLICATE_RESOLUTION = "playlist_import_duplicate_resolution"
        const val KEY_AUTO_FINALIZE = "playlist_import_auto_finalize"

        const val PROGRESS_PROCESSED = "progress_processed"
        const val PROGRESS_TOTAL = "progress_total"
        const val PROGRESS_MATCHED = "progress_matched"
        const val PROGRESS_UNCERTAIN = "progress_uncertain"
        const val PROGRESS_UNAVAILABLE = "progress_unavailable"
        const val OUTPUT_MAYUR_PLAYLIST_ID = "output_mayur_playlist_id"
        const val OUTPUT_ERROR = "output_error"

        fun uniqueWorkName(jobId: String): String = "mayur_playlist_import_$jobId"

        fun enqueue(
            context: Context,
            jobId: String,
            retryOnlyFailed: Boolean = false,
            duplicateResolution: DuplicatePlaylistResolution = DuplicatePlaylistResolution.MERGE_MISSING_TRACKS,
            autoFinalizeIfNoUncertain: Boolean = true
        ) {
            if (!data.network.InternetActivityProtectionController.canScheduleBackgroundNetworkWork(context)) {
                return
            }
            val input = workDataOf(
                KEY_JOB_ID to jobId,
                KEY_RETRY_ONLY_FAILED to retryOnlyFailed,
                KEY_DUPLICATE_RESOLUTION to duplicateResolution.name,
                KEY_AUTO_FINALIZE to autoFinalizeIfNoUncertain
            )
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<PlaylistImportWorker>()
                .setInputData(input)
                .setConstraints(constraints)
                .addTag("mayur_playlist_import")
                .addTag(uniqueWorkName(jobId))
                .build()

            runCatching {
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniqueWork(
                        uniqueWorkName(jobId),
                        ExistingWorkPolicy.REPLACE,
                        request
                    )
            }
        }

        fun cancel(context: Context, jobId: String) {
            runCatching {
                WorkManager.getInstance(context.applicationContext)
                    .cancelUniqueWork(uniqueWorkName(jobId))
            }
        }
    }

    override suspend fun doWork(): Result {
        if (data.network.InternetActivityProtectionController.shouldBlockBackgroundNetwork(applicationContext)) {
            return Result.success()
        }
        val jobId = inputData.getString(KEY_JOB_ID)?.takeIf { it.isNotBlank() }
            ?: return Result.failure(workDataOf(OUTPUT_ERROR to "Missing import job ID."))

        val retryFailed = inputData.getBoolean(KEY_RETRY_ONLY_FAILED, false)
        val duplicateResolution = inputData.getString(KEY_DUPLICATE_RESOLUTION)
            ?.let { raw -> DuplicatePlaylistResolution.entries.firstOrNull { it.name == raw } }
            ?: DuplicatePlaylistResolution.MERGE_MISSING_TRACKS
        val autoFinalize = inputData.getBoolean(KEY_AUTO_FINALIZE, true)

        val database = SonoraDatabase.getDatabase(applicationContext)
        val connectivityMonitor = NetworkConnectivityMonitor(applicationContext)
        val onlineMusicRepo = OnlineMusicRepository(
            dao = database.dao(),
            connectivityMonitor = connectivityMonitor
        )
        val repository = PlaylistImportRepository.createDefault(
            context = applicationContext,
            database = database,
            onlineMusicRepository = onlineMusicRepo
        )

        return try {
            val outcome = repository.executeMatchingAndImport(
                jobId = jobId,
                retryOnlyFailedOrUnavailable = retryFailed,
                duplicateResolution = duplicateResolution,
                autoFinalizeIfNoUncertain = autoFinalize,
                onProgress = { summary ->
                    setProgressAsync(
                        Data.Builder()
                            .putInt(PROGRESS_PROCESSED, summary.processedTracks)
                            .putInt(PROGRESS_TOTAL, summary.selectedTracks)
                            .putInt(PROGRESS_MATCHED, summary.matchedTracks)
                            .putInt(PROGRESS_UNCERTAIN, summary.uncertainTracks)
                            .putInt(PROGRESS_UNAVAILABLE, summary.unavailableTracks)
                            .build()
                    )
                }
            )

            when (outcome) {
                is PlaylistImportResult.Success -> {
                    val out = Data.Builder()
                        .putString(KEY_JOB_ID, jobId)
                        .putLong(OUTPUT_MAYUR_PLAYLIST_ID, outcome.data.mayurPlaylistId ?: -1L)
                        .build()
                    Result.success(out)
                }
                is PlaylistImportResult.Failure -> {
                    when (outcome.error) {
                        is PlaylistImportError.Cancelled -> Result.failure(workDataOf(OUTPUT_ERROR to "Cancelled"))
                        is PlaylistImportError.RateLimited,
                        is PlaylistImportError.NetworkError -> {
                            if (runAttemptCount < 2) Result.retry()
                            else Result.failure(workDataOf(OUTPUT_ERROR to outcome.error.userMessage))
                        }
                        else -> Result.failure(workDataOf(OUTPUT_ERROR to outcome.error.userMessage))
                    }
                }
            }
        } catch (ce: CancellationException) {
            repository.cancelImportJob(jobId)
            throw ce
        } catch (t: Throwable) {
            if (runAttemptCount < 2) {
                Result.retry()
            } else {
                Result.failure(workDataOf(OUTPUT_ERROR to (t.message ?: "Import failed.")))
            }
        } finally {
            connectivityMonitor.unregister()
        }
    }
}
