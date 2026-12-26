package data.preferences

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import domain.motion.GestureTransitionCategory
import domain.motion.GestureTransitionConfig
import domain.motion.GestureTransitionStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

private const val GESTURE_PREFS_TAG = "GestureTransitionPrefs"
private const val GESTURE_CACHE_PREFS = "sonora_gesture_transitions_sync_cache"

private val Context.gestureTransitionsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "sonora_gesture_transitions",
    corruptionHandler = ReplaceFileCorruptionHandler { ex ->
        Log.e(GESTURE_PREFS_TAG, "Corrupted gesture transitions DataStore recovered with defaults", ex)
        emptyPreferences()
    }
)

/**
 * DataStore-backed persistence for MAYUR's 15-style Gesture Transition System.
 * Mirrors lightweight SharedPreferences cache for flicker-free initial composition.
 */
class GestureTransitionPreferences(private val context: Context) {
    private val cachePrefs = context.getSharedPreferences(GESTURE_CACHE_PREFS, Context.MODE_PRIVATE)
    private val writeMutex = Mutex()

    companion object {
        val KEY_ENABLED = booleanPreferencesKey("gt_enabled")
        val KEY_GLOBAL_STYLE = stringPreferencesKey("gt_global_style")
        val KEY_USE_PER_CATEGORY = booleanPreferencesKey("gt_use_per_category")
        val KEY_CATEGORY_STYLES = stringPreferencesKey("gt_category_styles")
        val KEY_SPEED = floatPreferencesKey("gt_speed")
        val KEY_INTENSITY = floatPreferencesKey("gt_intensity")
        val KEY_DEPTH = floatPreferencesKey("gt_depth")
        val KEY_PARALLAX = floatPreferencesKey("gt_parallax")
        val KEY_SPRING = floatPreferencesKey("gt_spring")
        val KEY_BLUR = floatPreferencesKey("gt_blur")
        val KEY_PERSPECTIVE = floatPreferencesKey("gt_perspective")
        val KEY_ELASTICITY = floatPreferencesKey("gt_elasticity")

        private const val CACHE_INITIALIZED = "initialized"
        private const val CACHE_ENABLED = "enabled"
        private const val CACHE_GLOBAL_STYLE = "global_style"
        private const val CACHE_USE_PER_CATEGORY = "use_per_category"
        private const val CACHE_CATEGORY_STYLES = "category_styles"
        private const val CACHE_SPEED = "speed"
        private const val CACHE_INTENSITY = "intensity"
        private const val CACHE_DEPTH = "depth"
        private const val CACHE_PARALLAX = "parallax"
        private const val CACHE_SPRING = "spring"
        private const val CACHE_BLUR = "blur"
        private const val CACHE_PERSPECTIVE = "perspective"
        private const val CACHE_ELASTICITY = "elasticity"

        fun encodeCategoryStyles(map: Map<GestureTransitionCategory, GestureTransitionStyle>): String =
            GestureTransitionCategory.entries.joinToString(separator = ";") { cat ->
                val style = map[cat] ?: cat.defaultStyle
                "${cat.name}=${style.name}"
            }

        fun decodeCategoryStyles(raw: String?): Map<GestureTransitionCategory, GestureTransitionStyle> {
            val result = GestureTransitionConfig.defaultCategoryStyles().toMutableMap()
            if (raw.isNullOrBlank()) return result
            raw.split(';').forEach { pair ->
                val sep = pair.indexOf('=')
                if (sep > 0 && sep < pair.length - 1) {
                    val cat = GestureTransitionCategory.fromName(pair.substring(0, sep).trim())
                    val style = GestureTransitionStyle.fromName(pair.substring(sep + 1).trim())
                    if (cat != null) {
                        result[cat] = style
                    }
                }
            }
            return result
        }
    }

    private val safeData: Flow<Preferences> = context.gestureTransitionsDataStore.data.catch { ex ->
        if (ex is IOException) {
            Log.e(GESTURE_PREFS_TAG, "IO error reading gesture transitions DataStore", ex)
            emit(emptyPreferences())
        } else {
            throw ex
        }
    }

    val configFlow: Flow<GestureTransitionConfig> = safeData.map { prefs ->
        val fallback = getInitialConfig()
        GestureTransitionConfig(
            enabled = prefs[KEY_ENABLED] ?: fallback.enabled,
            globalStyle = prefs[KEY_GLOBAL_STYLE]?.let { GestureTransitionStyle.fromName(it) } ?: fallback.globalStyle,
            usePerCategoryStyles = prefs[KEY_USE_PER_CATEGORY] ?: fallback.usePerCategoryStyles,
            categoryStyles = prefs[KEY_CATEGORY_STYLES]?.let { decodeCategoryStyles(it) } ?: fallback.categoryStyles,
            animationSpeed = prefs[KEY_SPEED] ?: fallback.animationSpeed,
            transitionIntensity = prefs[KEY_INTENSITY] ?: fallback.transitionIntensity,
            depthIntensity = prefs[KEY_DEPTH] ?: fallback.depthIntensity,
            parallaxIntensity = prefs[KEY_PARALLAX] ?: fallback.parallaxIntensity,
            springResponsiveness = prefs[KEY_SPRING] ?: fallback.springResponsiveness,
            blurIntensity = prefs[KEY_BLUR] ?: fallback.blurIntensity,
            perspectiveIntensity = prefs[KEY_PERSPECTIVE] ?: fallback.perspectiveIntensity,
            elasticity = prefs[KEY_ELASTICITY] ?: fallback.elasticity
        ).sanitized()
    }

    fun getInitialConfig(): GestureTransitionConfig {
        if (!cachePrefs.getBoolean(CACHE_INITIALIZED, false)) {
            return GestureTransitionConfig.DEFAULT
        }
        return GestureTransitionConfig(
            enabled = cachePrefs.getBoolean(CACHE_ENABLED, true),
            globalStyle = GestureTransitionStyle.fromName(cachePrefs.getString(CACHE_GLOBAL_STYLE, null)),
            usePerCategoryStyles = cachePrefs.getBoolean(CACHE_USE_PER_CATEGORY, false),
            categoryStyles = decodeCategoryStyles(cachePrefs.getString(CACHE_CATEGORY_STYLES, null)),
            animationSpeed = cachePrefs.getFloat(CACHE_SPEED, 1.0f),
            transitionIntensity = cachePrefs.getFloat(CACHE_INTENSITY, 1.0f),
            depthIntensity = cachePrefs.getFloat(CACHE_DEPTH, 0.8f),
            parallaxIntensity = cachePrefs.getFloat(CACHE_PARALLAX, 0.8f),
            springResponsiveness = cachePrefs.getFloat(CACHE_SPRING, 1.0f),
            blurIntensity = cachePrefs.getFloat(CACHE_BLUR, 0.6f),
            perspectiveIntensity = cachePrefs.getFloat(CACHE_PERSPECTIVE, 1.0f),
            elasticity = cachePrefs.getFloat(CACHE_ELASTICITY, 0.85f)
        ).sanitized()
    }

    suspend fun saveConfig(config: GestureTransitionConfig) {
        val clean = config.sanitized()
        val encodedCategories = encodeCategoryStyles(clean.categoryStyles)
        writeMutex.withLock {
            cachePrefs.edit()
                .putBoolean(CACHE_INITIALIZED, true)
                .putBoolean(CACHE_ENABLED, clean.enabled)
                .putString(CACHE_GLOBAL_STYLE, clean.globalStyle.name)
                .putBoolean(CACHE_USE_PER_CATEGORY, clean.usePerCategoryStyles)
                .putString(CACHE_CATEGORY_STYLES, encodedCategories)
                .putFloat(CACHE_SPEED, clean.animationSpeed)
                .putFloat(CACHE_INTENSITY, clean.transitionIntensity)
                .putFloat(CACHE_DEPTH, clean.depthIntensity)
                .putFloat(CACHE_PARALLAX, clean.parallaxIntensity)
                .putFloat(CACHE_SPRING, clean.springResponsiveness)
                .putFloat(CACHE_BLUR, clean.blurIntensity)
                .putFloat(CACHE_PERSPECTIVE, clean.perspectiveIntensity)
                .putFloat(CACHE_ELASTICITY, clean.elasticity)
                .apply()
            try {
                context.gestureTransitionsDataStore.edit { prefs ->
                    prefs[KEY_ENABLED] = clean.enabled
                    prefs[KEY_GLOBAL_STYLE] = clean.globalStyle.name
                    prefs[KEY_USE_PER_CATEGORY] = clean.usePerCategoryStyles
                    prefs[KEY_CATEGORY_STYLES] = encodedCategories
                    prefs[KEY_SPEED] = clean.animationSpeed
                    prefs[KEY_INTENSITY] = clean.transitionIntensity
                    prefs[KEY_DEPTH] = clean.depthIntensity
                    prefs[KEY_PARALLAX] = clean.parallaxIntensity
                    prefs[KEY_SPRING] = clean.springResponsiveness
                    prefs[KEY_BLUR] = clean.blurIntensity
                    prefs[KEY_PERSPECTIVE] = clean.perspectiveIntensity
                    prefs[KEY_ELASTICITY] = clean.elasticity
                }
            } catch (e: Exception) {
                Log.e(GESTURE_PREFS_TAG, "Failed persisting gesture transition config", e)
            }
        }
    }

    suspend fun resetToDefaults(): GestureTransitionConfig {
        val defaults = GestureTransitionConfig.DEFAULT
        saveConfig(defaults)
        return defaults
    }
}
