package data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.internetProtectionDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mayur_internet_protection_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

/**
 * Persistent local preferences for MAYUR's Automatic Internet Activity Protection feature.
 *
 * Security & privacy invariants:
 * - Default state is ALWAYS enabled (`true`).
 * - If the preference file is missing, unreadable, or corrupt, it falls back safely to `true`.
 * - Never silently mutates the user's persisted preference on restart.
 * - Keeps a synchronous, backup-excluded SharedPreferences mirror so `onTaskRemoved()` and cold-start
 *   WorkManager workers can evaluate the shutdown gate immediately without waiting on async I/O.
 */
class InternetActivityProtectionPreferences(context: Context) {

    private val appContext = context.applicationContext

    companion object {
        const val DEFAULT_STOP_INTERNET_WHEN_CLOSED: Boolean = true
        const val SYNC_MIRROR_PREFS_NAME: String = "mayur_internet_guard_state"
        private const val KEY_SYNC_PERSISTED_STOP = "persisted_stop_internet_when_closed"
        private const val KEY_SYNC_EFFECTIVE_STOP = "effective_stop_internet_when_closed"
        private const val KEY_SYNC_CLOSED_SHUTDOWN_ACTIVE = "app_closed_shutdown_active"
        private const val KEY_SYNC_LAST_SIGNED_IN = "last_known_signed_in"

        private val KEY_STOP_INTERNET_WHEN_CLOSED = booleanPreferencesKey("stop_internet_when_closed")

        fun readEffectiveStopSync(context: Context): Boolean {
            return runCatching {
                val prefs = context.applicationContext.getSharedPreferences(
                    SYNC_MIRROR_PREFS_NAME,
                    Context.MODE_PRIVATE
                )
                val isSignedIn = prefs.getBoolean(KEY_SYNC_LAST_SIGNED_IN, false)
                if (!isSignedIn) {
                    true
                } else {
                    prefs.getBoolean(KEY_SYNC_EFFECTIVE_STOP, DEFAULT_STOP_INTERNET_WHEN_CLOSED)
                }
            }.getOrDefault(DEFAULT_STOP_INTERNET_WHEN_CLOSED)
        }

        fun readPersistedStopSync(context: Context): Boolean {
            return runCatching {
                val prefs = context.applicationContext.getSharedPreferences(
                    SYNC_MIRROR_PREFS_NAME,
                    Context.MODE_PRIVATE
                )
                prefs.getBoolean(KEY_SYNC_PERSISTED_STOP, DEFAULT_STOP_INTERNET_WHEN_CLOSED)
            }.getOrDefault(DEFAULT_STOP_INTERNET_WHEN_CLOSED)
        }

        fun readClosedShutdownActiveSync(context: Context): Boolean {
            return runCatching {
                val prefs = context.applicationContext.getSharedPreferences(
                    SYNC_MIRROR_PREFS_NAME,
                    Context.MODE_PRIVATE
                )
                prefs.getBoolean(KEY_SYNC_CLOSED_SHUTDOWN_ACTIVE, false)
            }.getOrDefault(false)
        }

        fun writeClosedShutdownActiveSync(context: Context, active: Boolean) {
            runCatching {
                val prefs = context.applicationContext.getSharedPreferences(
                    SYNC_MIRROR_PREFS_NAME,
                    Context.MODE_PRIVATE
                )
                prefs.edit().putBoolean(KEY_SYNC_CLOSED_SHUTDOWN_ACTIVE, active).commit()
            }
        }

        fun writeAuthAndPreferenceMirrorSync(
            context: Context,
            persistedStop: Boolean,
            isSignedIn: Boolean
        ) {
            val effective = if (isSignedIn) persistedStop else true
            runCatching {
                val prefs = context.applicationContext.getSharedPreferences(
                    SYNC_MIRROR_PREFS_NAME,
                    Context.MODE_PRIVATE
                )
                prefs.edit()
                    .putBoolean(KEY_SYNC_PERSISTED_STOP, persistedStop)
                    .putBoolean(KEY_SYNC_EFFECTIVE_STOP, effective)
                    .putBoolean(KEY_SYNC_LAST_SIGNED_IN, isSignedIn)
                    .commit()
            }
        }
    }

    /**
     * Persisted user choice stored in DataStore. Defaults to `true` when missing or corrupt.
     */
    val persistedStopInternetWhenClosedFlow: Flow<Boolean> = appContext.internetProtectionDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            prefs[KEY_STOP_INTERNET_WHEN_CLOSED] ?: DEFAULT_STOP_INTERNET_WHEN_CLOSED
        }

    suspend fun getPersistedStopInternetWhenClosed(): Boolean {
        return runCatching {
            persistedStopInternetWhenClosedFlow.first()
        }.getOrDefault(DEFAULT_STOP_INTERNET_WHEN_CLOSED)
    }

    suspend fun setPersistedStopInternetWhenClosed(enabled: Boolean, isSignedIn: Boolean) {
        appContext.internetProtectionDataStore.edit { prefs ->
            prefs[KEY_STOP_INTERNET_WHEN_CLOSED] = enabled
        }
        writeAuthAndPreferenceMirrorSync(
            context = appContext,
            persistedStop = enabled,
            isSignedIn = isSignedIn
        )
    }

    suspend fun clearAllForTesting() {
        appContext.internetProtectionDataStore.edit { it.clear() }
        runCatching {
            appContext.getSharedPreferences(SYNC_MIRROR_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
        }
    }
}
