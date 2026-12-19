package data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import domain.hq.HqAudioSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.hqAudioDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mayur_hq_audio_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

/**
 * Local persistence for optional HQ Audio (JioSaavn) mode.
 * Always defaults to OFF ([HqAudioSettings.DEFAULT]) until an authenticated user explicitly enables it.
 * Any obsolete preference keys from removed experimental providers are safely ignored by DataStore
 * without resetting existing user preferences.
 */
class HqAudioPreferences(context: Context) {

    private val dataStore = context.applicationContext.hqAudioDataStore

    private object Keys {
        val HQ_JIOSAAVN_ENABLED = booleanPreferencesKey("hq_jiosaavn_enabled")
    }

    val settingsFlow: Flow<HqAudioSettings> = dataStore.data
        .catch { e ->
            if (e is IOException) emit(emptyPreferences()) else throw e
        }
        .map { prefs ->
            HqAudioSettings(
                enabled = prefs[Keys.HQ_JIOSAAVN_ENABLED] ?: false
            )
        }

    suspend fun getSettings(): HqAudioSettings = settingsFlow.first()

    suspend fun setEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.HQ_JIOSAAVN_ENABLED] = enabled
        }
    }

    suspend fun disableForGuest() {
        setEnabled(false)
    }
}
