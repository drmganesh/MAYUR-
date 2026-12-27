package data.preferences

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import domain.celebration.NewYear2027Intensity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.newYear2027DataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mayur_new_year_2027_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

/**
 * Local, account-free user settings for the temporary New Year 2027 Special Edition.
 * Automatically becomes dormant after 01 January 2027 (user local time) without modifying
 * the user's permanent theme selection or playback preferences.
 */
@Immutable
data class NewYear2027Settings(
    val seasonalThemeEnabled: Boolean = true,
    val ambientEffectsEnabled: Boolean = true,
    val decorativeAnimationsEnabled: Boolean = true,
    val showCountdown: Boolean = true,
    val visualIntensity: NewYear2027Intensity = NewYear2027Intensity.BALANCED,
    val greetingDismissedFor2027: Boolean = false
) {
    companion object {
        val DEFAULT = NewYear2027Settings()
    }
}

class NewYear2027Preferences(private val context: Context) {

    companion object {
        val KEY_SEASONAL_THEME_ENABLED = booleanPreferencesKey("ny2027_seasonal_theme_enabled")
        val KEY_AMBIENT_EFFECTS_ENABLED = booleanPreferencesKey("ny2027_ambient_effects_enabled")
        val KEY_DECORATIVE_ANIMATIONS_ENABLED = booleanPreferencesKey("ny2027_decorative_animations_enabled")
        val KEY_SHOW_COUNTDOWN = booleanPreferencesKey("ny2027_show_countdown")
        val KEY_VISUAL_INTENSITY = stringPreferencesKey("ny2027_visual_intensity")
        val KEY_GREETING_DISMISSED = booleanPreferencesKey("ny2027_greeting_dismissed")
    }

    private val safeData: Flow<Preferences> = context.newYear2027DataStore.data.catch { e ->
        if (e is IOException) emit(emptyPreferences()) else throw e
    }

    val settingsFlow: Flow<NewYear2027Settings> = safeData.map { prefs ->
        NewYear2027Settings(
            seasonalThemeEnabled = prefs[KEY_SEASONAL_THEME_ENABLED]
                ?: NewYear2027Settings.DEFAULT.seasonalThemeEnabled,
            ambientEffectsEnabled = prefs[KEY_AMBIENT_EFFECTS_ENABLED]
                ?: NewYear2027Settings.DEFAULT.ambientEffectsEnabled,
            decorativeAnimationsEnabled = prefs[KEY_DECORATIVE_ANIMATIONS_ENABLED]
                ?: NewYear2027Settings.DEFAULT.decorativeAnimationsEnabled,
            showCountdown = prefs[KEY_SHOW_COUNTDOWN]
                ?: NewYear2027Settings.DEFAULT.showCountdown,
            visualIntensity = NewYear2027Intensity.fromId(prefs[KEY_VISUAL_INTENSITY]),
            greetingDismissedFor2027 = prefs[KEY_GREETING_DISMISSED] ?: false
        )
    }

    suspend fun updateSettings(transform: (NewYear2027Settings) -> NewYear2027Settings) {
        context.newYear2027DataStore.edit { prefs ->
            val current = NewYear2027Settings(
                seasonalThemeEnabled = prefs[KEY_SEASONAL_THEME_ENABLED]
                    ?: NewYear2027Settings.DEFAULT.seasonalThemeEnabled,
                ambientEffectsEnabled = prefs[KEY_AMBIENT_EFFECTS_ENABLED]
                    ?: NewYear2027Settings.DEFAULT.ambientEffectsEnabled,
                decorativeAnimationsEnabled = prefs[KEY_DECORATIVE_ANIMATIONS_ENABLED]
                    ?: NewYear2027Settings.DEFAULT.decorativeAnimationsEnabled,
                showCountdown = prefs[KEY_SHOW_COUNTDOWN]
                    ?: NewYear2027Settings.DEFAULT.showCountdown,
                visualIntensity = NewYear2027Intensity.fromId(prefs[KEY_VISUAL_INTENSITY]),
                greetingDismissedFor2027 = prefs[KEY_GREETING_DISMISSED] ?: false
            )
            val updated = transform(current)
            prefs[KEY_SEASONAL_THEME_ENABLED] = updated.seasonalThemeEnabled
            prefs[KEY_AMBIENT_EFFECTS_ENABLED] = updated.ambientEffectsEnabled
            prefs[KEY_DECORATIVE_ANIMATIONS_ENABLED] = updated.decorativeAnimationsEnabled
            prefs[KEY_SHOW_COUNTDOWN] = updated.showCountdown
            prefs[KEY_VISUAL_INTENSITY] = updated.visualIntensity.id
            prefs[KEY_GREETING_DISMISSED] = updated.greetingDismissedFor2027
        }
    }

    suspend fun markGreetingDismissed() {
        updateSettings { it.copy(greetingDismissedFor2027 = true) }
    }
}
