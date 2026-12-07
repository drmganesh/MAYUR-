package data.movies

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.SonoraDatabase
import data.preferences.AmbientMoviesPreferences
import domain.movies.AmbientMoviesSyncState

/**
 * Battery-respecting WorkManager daily sync worker for MAYUR's Ambient Movies.
 * Runs only when connected and battery is not low, respects staleness thresholds,
 * and skips silently if the user has not configured a TMDB API credential.
 */
class AmbientMoviesRefreshWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        if (data.network.InternetActivityProtectionController.shouldBlockBackgroundNetwork(applicationContext)) {
            return Result.success()
        }
        val vault = TmdbCredentialVault(applicationContext)
        if (!vault.hasCredential()) {
            return Result.success()
        }
        val db = SonoraDatabase.getDatabase(applicationContext)
        val repository = AmbientMoviesRepository(
            dao = db.movieAmbientDao(),
            preferences = AmbientMoviesPreferences(applicationContext),
            credentialVault = vault,
            isNetworkAvailable = { hasActiveInternet(applicationContext) }
        )
        return when (repository.syncMovies(force = false)) {
            is AmbientMoviesSyncState.Error -> if (runAttemptCount < 2) Result.retry() else Result.success()
            else -> Result.success()
        }
    }

    private fun hasActiveInternet(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
