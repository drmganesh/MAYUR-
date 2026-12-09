package data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import domain.movies.TmdbConnectionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.ambientMoviesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mayur_ambient_movies_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

data class AmbientMoviesSettings(
    val enabled: Boolean = false,
    val userExplicitlyConfiguredToggle: Boolean = false,
    val soundReactiveEnabled: Boolean = true,
    val selectedActiveMovieId: Int? = null,
    val connectionStatus: TmdbConnectionStatus = TmdbConnectionStatus.NOT_CONFIGURED,
    val lastSuccessfulSyncEpochMs: Long = 0L,
    val lastSyncAttemptEpochMs: Long = 0L,
    val lastSyncError: String? = null
) {
    companion object {
        val DEFAULT = AmbientMoviesSettings()
    }
}

/**
 * Persistent DataStore settings for MAYUR's Ambient Movies feature.
 * Never stores raw API keys or tokens — credentials live exclusively in [data.movies.TmdbCredentialVault].
 */
class AmbientMoviesPreferences(context: Context) {

    private val dataStore: DataStore<Preferences> = context.applicationContext.ambientMoviesDataStore

    companion object {
        private val KEY_ENABLED = booleanPreferencesKey("ambient_movies_enabled")
        private val KEY_USER_EXPLICIT_TOGGLE = booleanPreferencesKey("ambient_movies_user_explicit_toggle")
        private val KEY_SOUND_REACTIVE = booleanPreferencesKey("ambient_movies_sound_reactive")
        private val KEY_SELECTED_ACTIVE_MOVIE_ID = intPreferencesKey("ambient_movies_selected_active_id")
        private val KEY_CONNECTION_STATUS = stringPreferencesKey("ambient_movies_connection_status")
        private val KEY_LAST_SUCCESSFUL_SYNC_MS = longPreferencesKey("ambient_movies_last_success_sync_ms")
        private val KEY_LAST_SYNC_ATTEMPT_MS = longPreferencesKey("ambient_movies_last_attempt_sync_ms")
        private val KEY_LAST_SYNC_ERROR = stringPreferencesKey("ambient_movies_last_sync_error")
    }

    val settingsFlow: Flow<AmbientMoviesSettings> = dataStore.data
        .catch { err ->
            if (err is IOException) emit(emptyPreferences()) else throw err
        }
        .map { prefs ->
            val statusName = prefs[KEY_CONNECTION_STATUS]
            val parsedStatus = runCatching {
                TmdbConnectionStatus.valueOf(statusName.orEmpty())
            }.getOrDefault(TmdbConnectionStatus.NOT_CONFIGURED)

            AmbientMoviesSettings(
                enabled = prefs[KEY_ENABLED] ?: false,
                userExplicitlyConfiguredToggle = prefs[KEY_USER_EXPLICIT_TOGGLE] ?: false,
                soundReactiveEnabled = prefs[KEY_SOUND_REACTIVE] ?: true,
                selectedActiveMovieId = prefs[KEY_SELECTED_ACTIVE_MOVIE_ID]?.takeIf { it > 0 },
                connectionStatus = parsedStatus,
                lastSuccessfulSyncEpochMs = prefs[KEY_LAST_SUCCESSFUL_SYNC_MS] ?: 0L,
                lastSyncAttemptEpochMs = prefs[KEY_LAST_SYNC_ATTEMPT_MS] ?: 0L,
                lastSyncError = prefs[KEY_LAST_SYNC_ERROR]?.takeIf { it.isNotBlank() }
            )
        }

    suspend fun setEnabled(enabled: Boolean, userInitiated: Boolean = true) {
        dataStore.edit { prefs ->
            prefs[KEY_ENABLED] = enabled
            if (userInitiated) {
                prefs[KEY_USER_EXPLICIT_TOGGLE] = true
            }
        }
    }

    suspend fun setSoundReactiveEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_SOUND_REACTIVE] = enabled
        }
    }

    suspend fun setSelectedActiveMovieId(tmdbMovieId: Int?) {
        dataStore.edit { prefs ->
            if (tmdbMovieId == null || tmdbMovieId <= 0) {
                prefs.remove(KEY_SELECTED_ACTIVE_MOVIE_ID)
            } else {
                prefs[KEY_SELECTED_ACTIVE_MOVIE_ID] = tmdbMovieId
            }
        }
    }

    suspend fun updateConnectionStatus(
        status: TmdbConnectionStatus,
        errorMessage: String? = null,
        autoEnableIfEligible: Boolean = false
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_CONNECTION_STATUS] = status.name
            if (errorMessage.isNullOrBlank()) {
                prefs.remove(KEY_LAST_SYNC_ERROR)
            } else {
                prefs[KEY_LAST_SYNC_ERROR] = errorMessage.take(260)
            }
            if (autoEnableIfEligible && prefs[KEY_USER_EXPLICIT_TOGGLE] != true) {
                prefs[KEY_ENABLED] = true
            }
        }
    }

    suspend fun recordSyncSuccess(timestampMs: Long, autoEnableIfEligible: Boolean = false) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_SUCCESSFUL_SYNC_MS] = timestampMs
            prefs[KEY_LAST_SYNC_ATTEMPT_MS] = timestampMs
            prefs[KEY_CONNECTION_STATUS] = TmdbConnectionStatus.CONNECTED.name
            prefs.remove(KEY_LAST_SYNC_ERROR)
            if (autoEnableIfEligible && prefs[KEY_USER_EXPLICIT_TOGGLE] != true) {
                prefs[KEY_ENABLED] = true
            }
        }
    }

    suspend fun recordSyncFailure(
        timestampMs: Long,
        status: TmdbConnectionStatus,
        sanitizedErrorMessage: String
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_SYNC_ATTEMPT_MS] = timestampMs
            prefs[KEY_CONNECTION_STATUS] = status.name
            prefs[KEY_LAST_SYNC_ERROR] = sanitizedErrorMessage.take(260)
        }
    }

    suspend fun onCredentialCleared() {
        dataStore.edit { prefs ->
            prefs[KEY_ENABLED] = false
            prefs[KEY_USER_EXPLICIT_TOGGLE] = false
            prefs[KEY_CONNECTION_STATUS] = TmdbConnectionStatus.NOT_CONFIGURED.name
            prefs.remove(KEY_LAST_SYNC_ERROR)
            prefs.remove(KEY_SELECTED_ACTIVE_MOVIE_ID)
        }
    }

    suspend fun onCacheCleared() {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_SUCCESSFUL_SYNC_MS] = 0L
            prefs.remove(KEY_SELECTED_ACTIVE_MOVIE_ID)
            prefs.remove(KEY_LAST_SYNC_ERROR)
        }
    }
}
