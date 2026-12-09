package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.AnimationIntensity
import com.example.model.ArtworkAnimationOption
import com.example.model.ArtworkSizeOption
import com.example.model.ButtonShapeOption
import com.example.model.ControlArrangement
import com.example.model.CornerRadiusOption
import com.example.model.DoubleTapAction
import com.example.model.LockScreenStyle
import com.example.model.MiniPlayerStyle
import com.example.model.PlayerAppearanceConfig
import com.example.model.PlayerBackgroundStyle
import com.example.model.PlayerGestureConfig
import com.example.model.PlayerStyle
import com.example.model.RepeatMode
import com.example.model.ShuffleMode
import com.example.model.SingleTapAction
import com.example.model.SortOption
import com.example.model.AroundSpatialConfig
import com.example.model.Cinematic8DConfig
import com.example.model.HallSpatialConfig
import com.example.model.HeadphoneSpatialStudioConfig
import com.example.model.OrbitSpatialConfig
import com.example.model.RotationDirection
import com.example.model.Spatial360Config
import com.example.model.SpatialAudioConfig
import com.example.model.SpatialEngineMode
import com.example.model.WideSpatialConfig
import com.example.model.SpatialIntensity
import com.example.model.SpatialMode
import com.example.model.SpatialProfile
import com.example.model.SwipeAction
import com.example.model.ThemeMode
import domain.online.AudioQualityPreference
import domain.online.OnlineMusicProvider
import org.json.JSONArray
import org.json.JSONObject
import ui.player.seekbar.SeekbarStyle

class SonoraPreferences(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("sonora_app_settings", Context.MODE_PRIVATE)

    init {
        // Safely remove obsolete Equalizer and 8D preferences without altering other user settings
        if (prefs.contains("equalizer_enabled") || prefs.contains("saved_band_gains") || prefs.contains("current_eq_preset_index")) {
            prefs.edit()
                .remove("equalizer_enabled")
                .remove("current_eq_preset_index")
                .remove("saved_band_gains")
                .apply()
        }
        val savedQuality = prefs.getString("online_quality_preference", null)
        if (savedQuality != null && AudioQualityPreference.entries.none { it.id == savedQuality }) {
            prefs.edit().putString("online_quality_preference", AudioQualityPreference.AUTO.id).apply()
        }
        if (prefs.contains("appearance_liquid_glass_enabled")) {
            prefs.edit().remove("appearance_liquid_glass_enabled").apply()
        }
        migrateLegacySpatialIntensityIfNeeded()
    }

    private fun migrateLegacySpatialIntensityIfNeeded() {
        val raw = prefs.all[KEY_SPATIAL_INTENSITY_FLOAT]
        if (raw is String) {
            val editor = prefs.edit()
            if (!prefs.contains(KEY_SPATIAL_INTENSITY_PRESET)) {
                editor.putString(KEY_SPATIAL_INTENSITY_PRESET, raw)
            }
            editor.putFloat(KEY_SPATIAL_INTENSITY_FLOAT, 0.75f)
            editor.apply()
        }
    }

    private fun readFloatSafe(allPrefs: Map<String, *>, key: String, default: Float): Float {
        val v = allPrefs[key]
        return (v as? Number)?.toFloat()?.takeIf { it.isFinite() } ?: default
    }

    private fun readStringSafe(allPrefs: Map<String, *>, key: String, default: String): String {
        return (allPrefs[key] as? String) ?: default
    }

    private fun readBooleanSafe(allPrefs: Map<String, *>, key: String, default: Boolean): Boolean {
        return (allPrefs[key] as? Boolean) ?: default
    }

    // Theme Mode
    var themeMode: ThemeMode
        get() {
            val name = prefs.getString("theme_mode", ThemeMode.AMOLED_BLACK.name) ?: ThemeMode.AMOLED_BLACK.name
            return try {
                ThemeMode.valueOf(name)
            } catch (e: Exception) {
                ThemeMode.AMOLED_BLACK
            }
        }
        set(value) = prefs.edit().putString("theme_mode", value.name).apply()

    // Player Style System (18+ Styles)
    var playerStyle: PlayerStyle
        get() {
            val id = prefs.getString("player_style", PlayerStyle.DEFAULT.id)
            return PlayerStyle.fromId(id)
        }
        set(value) = prefs.edit().putString("player_style", value.id).apply()

    var miniPlayerStyle: MiniPlayerStyle
        get() = MiniPlayerStyle.fromId(prefs.getString("mini_player_style", MiniPlayerStyle.DEFAULT.id))
        set(value) = prefs.edit().putString("mini_player_style", value.id).apply()

    var landscapePlayerStyle: PlayerStyle
        get() = PlayerStyle.fromId(prefs.getString("landscape_player_style", PlayerStyle.DEFAULT_LANDSCAPE.id))
        set(value) = prefs.edit().putString("landscape_player_style", value.id).apply()

    var favoritePlayerStyleIds: Set<String>
        get() = prefs.getStringSet("favorite_player_style_ids", emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet("favorite_player_style_ids", value.toSet()).apply()

    var favoriteMiniPlayerStyleIds: Set<String>
        get() = prefs.getStringSet("favorite_mini_player_style_ids", emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet("favorite_mini_player_style_ids", value.toSet()).apply()

    var lockScreenStyle: LockScreenStyle
        get() = LockScreenStyle.fromId(prefs.getString("lock_screen_style", LockScreenStyle.DEFAULT.id))
        set(value) = prefs.edit().putString("lock_screen_style", value.id).apply()

    // Seekbar Style System (10 Styles, default = BLOCKS)
    var seekbarStyle: SeekbarStyle
        get() {
            val id = prefs.getString("seekbar_style", SeekbarStyle.DEFAULT.id)
            return SeekbarStyle.fromId(id)
        }
        set(value) = prefs.edit().putString("seekbar_style", value.id).apply()

    // Dynamic Album Colors Theme Engine
    var dynamicColorsEnabled: Boolean
        get() = prefs.getBoolean("dynamic_colors_enabled", true)
        set(value) = prefs.edit().putBoolean("dynamic_colors_enabled", value).apply()

    var dynamicThemeMode: com.example.model.DynamicThemeMode
        get() {
            val id = prefs.getString("dynamic_theme_mode", com.example.model.DynamicThemeMode.DEFAULT.id)
            return com.example.model.DynamicThemeMode.fromId(id)
        }
        set(value) = prefs.edit().putString("dynamic_theme_mode", value.id).apply()

    var dynamicAppearanceMode: com.example.model.DynamicAppearanceMode
        get() {
            val id = prefs.getString("dynamic_appearance_mode", com.example.model.DynamicAppearanceMode.DEFAULT.id)
            return com.example.model.DynamicAppearanceMode.fromId(id)
        }
        set(value) = prefs.edit().putString("dynamic_appearance_mode", value.id).apply()

    var dynamicColorIntensity: com.example.model.DynamicColorIntensity
        get() {
            val id = prefs.getString("dynamic_color_intensity", com.example.model.DynamicColorIntensity.DEFAULT.id)
            return com.example.model.DynamicColorIntensity.fromId(id)
        }
        set(value) = prefs.edit().putString("dynamic_color_intensity", value.id).apply()

    var dynamicGradientEnabled: Boolean
        get() = prefs.getBoolean("dynamic_gradient_enabled", true)
        set(value) = prefs.edit().putBoolean("dynamic_gradient_enabled", value).apply()

    // Editorial Home Theme & Custom Accent
    var homeThemeMode: ui.theme.HomeThemeMode
        get() {
            val id = prefs.getString("home_theme_mode", ui.theme.HomeThemeMode.DEFAULT.id)
            return ui.theme.HomeThemeMode.fromId(id)
        }
        set(value) = prefs.edit().putString("home_theme_mode", value.id).apply()

    var homeCustomAccentArgb: Long
        get() = prefs.getLong("home_custom_accent_argb", -1L)
        set(value) = prefs.edit().putLong("home_custom_accent_argb", value).apply()

    // Playback Settings
    var crossfadeSeconds: Int
        get() = prefs.getInt("crossfade_seconds", 0)
        set(value) = prefs.edit().putInt("crossfade_seconds", value).apply()

    var gaplessEnabled: Boolean
        get() = prefs.getBoolean("gapless_enabled", true)
        set(value) = prefs.edit().putBoolean("gapless_enabled", value).apply()

    var repeatMode: RepeatMode
        get() {
            val name = prefs.getString("repeat_mode", RepeatMode.OFF.name) ?: RepeatMode.OFF.name
            return try {
                RepeatMode.valueOf(name)
            } catch (e: Exception) {
                RepeatMode.OFF
            }
        }
        set(value) = prefs.edit().putString("repeat_mode", value.name).apply()

    var shuffleMode: ShuffleMode
        get() {
            val name = prefs.getString("shuffle_mode", ShuffleMode.OFF.name) ?: ShuffleMode.OFF.name
            return try {
                ShuffleMode.valueOf(name)
            } catch (e: Exception) {
                ShuffleMode.OFF
            }
        }
        set(value) = prefs.edit().putString("shuffle_mode", value.name).apply()

    var playbackSpeed: Float
        get() = prefs.getFloat("playback_speed", 1.0f)
        set(value) = prefs.edit().putFloat("playback_speed", value).apply()

    // Audio FX
    var bassBoost: Int
        get() = prefs.getInt("bass_boost", 600)
        set(value) = prefs.edit().putInt("bass_boost", value).apply()

    var virtualizer: Int
        get() = prefs.getInt("virtualizer", 750)
        set(value) = prefs.edit().putInt("virtualizer", value).apply()

    var reverbPreset: Short
        get() = prefs.getInt("reverb_preset", 0).toShort()
        set(value) = prefs.edit().putInt("reverb_preset", value.toInt()).apply()

    var loudnessGainMb: Int
        get() = prefs.getInt("loudness_gain_mb", 300)
        set(value) = prefs.edit().putInt("loudness_gain_mb", value).apply()

    // 360 Spatial Audio
    var selectedSpatialPresetIndex: Int
        get() = prefs.getInt("selected_spatial_preset_index", 0)
        set(value) = prefs.edit().putInt("selected_spatial_preset_index", value).apply()

    var spatialConfig: SpatialAudioConfig
        get() {
            migrateLegacySpatialIntensityIfNeeded()
            val allPrefs = prefs.all
            val isEnabled = readBooleanSafe(allPrefs, "spatial_enabled", true)
            val modeName = readStringSafe(allPrefs, "spatial_mode", SpatialMode.HEADPHONES.name)
            val mode = try {
                SpatialMode.valueOf(modeName)
            } catch (e: Exception) {
                SpatialMode.HEADPHONES
            }
            val intensity = readFloatSafe(allPrefs, KEY_SPATIAL_INTENSITY_FLOAT, 0.75f).coerceIn(0f, 1f)
            val soundstageWidth = readFloatSafe(allPrefs, "spatial_soundstage_width", 0.85f).coerceIn(0f, 1f)
            val listenerX = readFloatSafe(allPrefs, "spatial_listener_x", 0f).coerceIn(-1f, 1f)
            val listenerY = readFloatSafe(allPrefs, "spatial_listener_y", 0f).coerceIn(-1f, 1f)
            val virtualSurround = readBooleanSafe(allPrefs, "spatial_virtual_surround", true)
            val stereoWidening = readFloatSafe(allPrefs, "spatial_stereo_widening", 0.80f).coerceIn(0f, 1f)
            val channelBalance = readFloatSafe(allPrefs, "spatial_channel_balance", 0.0f).coerceIn(-1f, 1f)
            val twsWideStereo = readBooleanSafe(allPrefs, "spatial_tws_wide_stereo", true)
            val twsStereoBoost = readFloatSafe(allPrefs, "spatial_tws_stereo_boost", 0.90f).coerceIn(0.5f, 1.5f)
            val spatialProfile = SpatialProfile.fromId(readStringSafe(allPrefs, "spatial_profile", SpatialProfile.DYNAMIC_360.id))
            val rawPresetId = (allPrefs[KEY_SPATIAL_INTENSITY_PRESET] as? String)
                ?: (allPrefs[KEY_SPATIAL_INTENSITY_FLOAT] as? String)
                ?: SpatialIntensity.BALANCED.id
            val spatialIntensity = SpatialIntensity.fromId(rawPresetId)

            return SpatialAudioConfig(
                isEnabled = isEnabled,
                mode = mode,
                intensity = intensity,
                soundstageWidth = soundstageWidth,
                listenerX = listenerX,
                listenerY = listenerY,
                virtualSurround = virtualSurround,
                stereoWidening = stereoWidening,
                channelBalance = channelBalance,
                twsWideStereoEnabled = twsWideStereo,
                twsStereoBoost = twsStereoBoost,
                spatialProfile = spatialProfile,
                spatialIntensity = spatialIntensity
            )
        }
        set(value) {
            prefs.edit()
                .putBoolean("spatial_enabled", value.isEnabled)
                .putString("spatial_mode", value.mode.name)
                .putFloat(KEY_SPATIAL_INTENSITY_FLOAT, value.intensity)
                .putFloat("spatial_soundstage_width", value.soundstageWidth)
                .putFloat("spatial_listener_x", value.listenerX)
                .putFloat("spatial_listener_y", value.listenerY)
                .putBoolean("spatial_virtual_surround", value.virtualSurround)
                .putFloat("spatial_stereo_widening", value.stereoWidening)
                .putFloat("spatial_channel_balance", value.channelBalance)
                .putBoolean("spatial_tws_wide_stereo", value.twsWideStereoEnabled)
                .putFloat("spatial_tws_stereo_boost", value.twsStereoBoost)
                .putString("spatial_profile", value.spatialProfile.id)
                .putString(KEY_SPATIAL_INTENSITY_PRESET, value.spatialIntensity.id)
                .apply()
        }

    // Library Sort Option
    var sortOption: SortOption
        get() {
            val name = prefs.getString("sort_option", SortOption.TITLE_ASC.name) ?: SortOption.TITLE_ASC.name
            return try {
                SortOption.valueOf(name)
            } catch (e: Exception) {
                SortOption.TITLE_ASC
            }
        }
        set(value) = prefs.edit().putString("sort_option", value.name).apply()

    // Gesture Controls Settings
    var gesturesEnabled: Boolean
        get() = prefs.getBoolean("gestures_enabled", true)
        set(value) = prefs.edit().putBoolean("gestures_enabled", value).apply()

    var swipeArtworkToSkip: Boolean
        get() = prefs.getBoolean("gesture_swipe_artwork_skip", true)
        set(value) = prefs.edit().putBoolean("gesture_swipe_artwork_skip", value).apply()

    var doubleTapToSeek: Boolean
        get() = prefs.getBoolean("gesture_double_tap_seek", true)
        set(value) = prefs.edit().putBoolean("gesture_double_tap_seek", value).apply()

    var swipeDownToCollapse: Boolean
        get() = prefs.getBoolean("gesture_swipe_down_collapse", true)
        set(value) = prefs.edit().putBoolean("gesture_swipe_down_collapse", value).apply()

    var volumeSlideGesture: Boolean
        get() = prefs.getBoolean("gesture_volume_slide", true)
        set(value) = prefs.edit().putBoolean("gesture_volume_slide", value).apply()

    // Last played track ID and queue persistence
    var lastPlayedSongId: Long
        get() = prefs.getLong("last_played_song_id", -1L)
        set(value) = prefs.edit().putLong("last_played_song_id", value).apply()

    var lastQueueSongIds: List<Long>
        get() {
            val raw = prefs.getString("last_queue_song_ids", null) ?: return emptyList()
            return try {
                val arr = JSONArray(raw)
                val list = mutableListOf<Long>()
                for (i in 0 until arr.length()) list.add(arr.getLong(i))
                list
            } catch (e: Exception) {
                emptyList()
            }
        }
        set(value) {
            val arr = JSONArray()
            value.forEach { arr.put(it) }
            prefs.edit().putString("last_queue_song_ids", arr.toString()).apply()
        }

    var lastQueueIndex: Int
        get() = prefs.getInt("last_queue_index", 0)
        set(value) = prefs.edit().putInt("last_queue_index", value).apply()

    // Automix & Harmonic Crossfade Match
    var automixEnabled: Boolean
        get() = prefs.getBoolean("automix_enabled", true)
        set(value) = prefs.edit().putBoolean("automix_enabled", value).apply()

    var matchNextSongEnabled: Boolean
        get() = prefs.getBoolean("match_next_song_enabled", false)
        set(value) = prefs.edit().putBoolean("match_next_song_enabled", value).apply()

    /**
     * Returns the explicitly persisted Harmonic Track Matching preference if the user
     * previously toggled it in SharedPreferences, or null when never configured.
     */
    fun getExplicitMatchNextSongPreference(): Boolean? {
        return if (prefs.contains("match_next_song_enabled")) {
            prefs.getBoolean("match_next_song_enabled", false)
        } else {
            null
        }
    }

    // Daily Listening Analytics (Stores seconds listened per day: key format "analytics_day_YYYY-MM-DD")
    fun addListeningTime(seconds: Int, dateKey: String) {
        val cur = prefs.getInt("analytics_day_$dateKey", 0)
        prefs.edit().putInt("analytics_day_$dateKey", cur + seconds).apply()
    }

    fun getListeningTime(dateKey: String): Int {
        return prefs.getInt("analytics_day_$dateKey", 0)
    }

    fun getWeeklyListeningStats(): Map<String, Int> {
        val map = mutableMapOf<String, Int>()
        val cal = java.util.Calendar.getInstance()
        val format = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        for (i in 6 downTo 0) {
            val c = cal.clone() as java.util.Calendar
            c.add(java.util.Calendar.DAY_OF_YEAR, -i)
            val key = format.format(c.time)
            map[key] = getListeningTime(key)
        }
        return map
    }

    // Motion & Accessibility
    var reduceAnimations: Boolean
        get() = prefs.getBoolean("reduce_animations", false)
        set(value) = prefs.edit().putBoolean("reduce_animations", value).apply()

    var homeAnimationLevel: ui.home.animations.HomeAnimationLevel
        get() = ui.home.animations.HomeAnimationLevel.fromId(
            prefs.getString("home_animation_level", ui.home.animations.HomeAnimationLevel.DEFAULT.id)
        )
        set(value) = prefs.edit().putString("home_animation_level", value.id).apply()

    var dailyMixAnimationStyle: ui.home.animations.DailyMixAnimationStyle
        get() = ui.home.animations.DailyMixAnimationStyle.fromId(
            prefs.getString("daily_mix_animation_style", ui.home.animations.DailyMixAnimationStyle.DEFAULT.id)
        )
        set(value) = prefs.edit().putString("daily_mix_animation_style", value.id).apply()

    // Persisted Recent Search History (max 10 queries)
    var recentSearches: List<String>
        get() {
            val raw = prefs.getString("recent_searches_json", null) ?: return emptyList()
            return try {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
            } catch (_: Exception) {
                emptyList()
            }
        }
        set(value) {
            val arr = JSONArray()
            value.distinct().take(10).forEach { arr.put(it) }
            prefs.edit().putString("recent_searches_json", arr.toString()).apply()
        }

    // Audio Effects Studio: Global Bypass & 8D Slow-Orbit Spatializer
    var globalEffectsBypass: Boolean
        get() = prefs.getBoolean("global_effects_bypass", false)
        set(value) = prefs.edit().putBoolean("global_effects_bypass", value).apply()

    var orbit8dEnabled: Boolean
        get() = prefs.getBoolean("orbit_8d_enabled", false)
        set(value) = prefs.edit().putBoolean("orbit_8d_enabled", value).apply()

    var orbit8dSpeed: Float
        get() = prefs.getFloat("orbit_8d_speed", 0.35f)
        set(value) = prefs.edit().putFloat("orbit_8d_speed", value).apply()

    var orbit8dDepth: Float
        get() = prefs.getFloat("orbit_8d_depth", 0.75f)
        set(value) = prefs.edit().putFloat("orbit_8d_depth", value).apply()

    // Dedicated Cinematic 8D & 360 Audio Configurations (mutual-exclusion aware)
    var cinematic8dConfig: Cinematic8DConfig
        get() {
            val allPrefs = prefs.all
            val enabled = readBooleanSafe(allPrefs, "c8d_enabled", orbit8dEnabled)
            val speed = readFloatSafe(allPrefs, "c8d_rotation_speed", orbit8dSpeed)
            val dir = RotationDirection.fromId(readStringSafe(allPrefs, "c8d_direction", RotationDirection.CLOCKWISE.id))
            val depth = readFloatSafe(allPrefs, "c8d_spatial_depth", orbit8dDepth)
            val intensity = readFloatSafe(allPrefs, "c8d_movement_intensity", 0.75f)
            val width = readFloatSafe(allPrefs, "c8d_stereo_width", 0.70f)
            val autoRot = readBooleanSafe(allPrefs, "c8d_auto_rotation", true)
            val paused = readBooleanSafe(allPrefs, "c8d_rotation_paused", false)
            val manualDeg = readFloatSafe(allPrefs, "c8d_manual_azimuth_deg", 0f)
            return Cinematic8DConfig(
                enabled = enabled,
                rotationSpeed = speed,
                direction = dir,
                spatialDepth = depth,
                movementIntensity = intensity,
                stereoWidth = width,
                autoRotation = autoRot,
                rotationPaused = paused,
                manualAzimuthDeg = manualDeg
            ).sanitized()
        }
        set(value) {
            val safe = value.sanitized()
            prefs.edit()
                .putBoolean("c8d_enabled", safe.enabled)
                .putFloat("c8d_rotation_speed", safe.rotationSpeed)
                .putString("c8d_direction", safe.direction.id)
                .putFloat("c8d_spatial_depth", safe.spatialDepth)
                .putFloat("c8d_movement_intensity", safe.movementIntensity)
                .putFloat("c8d_stereo_width", safe.stereoWidth)
                .putBoolean("c8d_auto_rotation", safe.autoRotation)
                .putBoolean("c8d_rotation_paused", safe.rotationPaused)
                .putFloat("c8d_manual_azimuth_deg", safe.manualAzimuthDeg)
                // Keep legacy keys in sync for backward compatibility
                .putBoolean("orbit_8d_enabled", safe.enabled)
                .putFloat("orbit_8d_speed", safe.rotationSpeed)
                .putFloat("orbit_8d_depth", safe.spatialDepth)
                .apply()
        }

    var spatial360Config: Spatial360Config
        get() {
            val allPrefs = prefs.all
            val legacy = spatialConfig
            // Default 360 Audio OFF if Cinematic 8D was enabled, otherwise honor persisted preference
            val defaultEnabled = if (allPrefs.containsKey("s360_enabled")) {
                readBooleanSafe(allPrefs, "s360_enabled", false)
            } else {
                !orbit8dEnabled && readBooleanSafe(allPrefs, "spatial_enabled", false)
            }
            val modeName = readStringSafe(allPrefs, "s360_output_mode", legacy.mode.name)
            val outputMode = try {
                SpatialMode.valueOf(modeName)
            } catch (_: Exception) {
                SpatialMode.HEADPHONES
            }
            return Spatial360Config(
                enabled = defaultEnabled,
                spatialIntensity = readFloatSafe(allPrefs, "s360_spatial_intensity", legacy.intensity),
                stereoWidth = readFloatSafe(allPrefs, "s360_stereo_width", legacy.stereoWidening),
                depth = readFloatSafe(allPrefs, "s360_depth", legacy.soundstageWidth),
                ambience = readFloatSafe(allPrefs, "s360_ambience", 0.32f),
                surroundIntensity = readFloatSafe(allPrefs, "s360_surround_intensity", 0.68f),
                frontBackBalance = readFloatSafe(allPrefs, "s360_front_back", legacy.listenerY),
                azimuthOffsetDeg = readFloatSafe(allPrefs, "s360_azimuth_deg", legacy.listenerX * 90f),
                movementEnabled = readBooleanSafe(allPrefs, "s360_movement_enabled", false),
                hrtfEnabled = readBooleanSafe(allPrefs, "s360_hrtf_enabled", true),
                outputMode = outputMode
            ).sanitized()
        }
        set(value) {
            val safe = value.sanitized()
            prefs.edit()
                .putBoolean("s360_enabled", safe.enabled)
                .putFloat("s360_spatial_intensity", safe.spatialIntensity)
                .putFloat("s360_stereo_width", safe.stereoWidth)
                .putFloat("s360_depth", safe.depth)
                .putFloat("s360_ambience", safe.ambience)
                .putFloat("s360_surround_intensity", safe.surroundIntensity)
                .putFloat("s360_front_back", safe.frontBackBalance)
                .putFloat("s360_azimuth_deg", safe.azimuthOffsetDeg)
                .putBoolean("s360_movement_enabled", safe.movementEnabled)
                .putBoolean("s360_hrtf_enabled", safe.hrtfEnabled)
                .putString("s360_output_mode", safe.outputMode.name)
                .apply()
        }

    /**
     * Unified persistence for the 4-mode Headphone Immersive Spatial Audio system
     * (Orbit, Around, Wide, Hall). Seamlessly migrates legacy Cinematic 8D / 360 Audio
     * settings on first read while keeping legacy keys synchronized on write.
     */
    var headphoneSpatialStudioConfig: HeadphoneSpatialStudioConfig
        get() {
            val allPrefs = prefs.all
            val hasV2 = allPrefs.containsKey("hsa_active_mode")
            val activeMode = if (hasV2) {
                SpatialEngineMode.fromId(readStringSafe(allPrefs, "hsa_active_mode", SpatialEngineMode.OFF.id))
            } else {
                val legacy8d = cinematic8dConfig
                val legacy360 = spatial360Config
                when {
                    legacy8d.enabled -> SpatialEngineMode.ORBIT
                    legacy360.enabled -> SpatialEngineMode.AROUND
                    else -> SpatialEngineMode.OFF
                }
            }

            val orbit = if (allPrefs.containsKey("hsa_orbit_speed")) {
                OrbitSpatialConfig(
                    rotationSpeed = readFloatSafe(allPrefs, "hsa_orbit_speed", OrbitSpatialConfig.DEFAULT_SPEED),
                    direction = RotationDirection.fromId(readStringSafe(allPrefs, "hsa_orbit_direction", RotationDirection.CLOCKWISE.id)),
                    spatialIntensity = readFloatSafe(allPrefs, "hsa_orbit_intensity", 0.72f),
                    depth = readFloatSafe(allPrefs, "hsa_orbit_depth", 0.45f),
                    rotationEnabled = readBooleanSafe(allPrefs, "hsa_orbit_rotation_enabled", true),
                    rotationPaused = readBooleanSafe(allPrefs, "hsa_orbit_paused", false),
                    manualAzimuthDeg = readFloatSafe(allPrefs, "hsa_orbit_manual_deg", 0f)
                ).sanitized()
            } else {
                val legacy8d = cinematic8dConfig
                OrbitSpatialConfig(
                    rotationSpeed = OrbitSpatialConfig.DEFAULT_SPEED, // Ensure exact 10.0s default rotation
                    direction = legacy8d.direction,
                    spatialIntensity = legacy8d.movementIntensity,
                    depth = legacy8d.spatialDepth,
                    rotationEnabled = legacy8d.autoRotation,
                    rotationPaused = legacy8d.rotationPaused,
                    manualAzimuthDeg = legacy8d.manualAzimuthDeg
                ).sanitized()
            }

            val around = if (allPrefs.containsKey("hsa_around_surround")) {
                AroundSpatialConfig(
                    surroundIntensity = readFloatSafe(allPrefs, "hsa_around_surround", 0.68f),
                    frontToSideBalance = readFloatSafe(allPrefs, "hsa_around_front_side", 0.50f),
                    roomAmbience = readFloatSafe(allPrefs, "hsa_around_ambience", 0.36f),
                    depth = readFloatSafe(allPrefs, "hsa_around_depth", 0.50f),
                    reflectionLevel = readFloatSafe(allPrefs, "hsa_around_reflections", 0.45f)
                ).sanitized()
            } else {
                spatial360Config.toAroundConfig()
            }

            val wide = WideSpatialConfig(
                width = readFloatSafe(allPrefs, "hsa_wide_width", 0.65f),
                separation = readFloatSafe(allPrefs, "hsa_wide_separation", 0.55f),
                spatialDepth = readFloatSafe(allPrefs, "hsa_wide_depth", 0.40f),
                intensity = readFloatSafe(allPrefs, "hsa_wide_intensity", 0.70f)
            ).sanitized()

            val hall = HallSpatialConfig(
                hallSize = readFloatSafe(allPrefs, "hsa_hall_size", 0.62f),
                decayTimeSec = readFloatSafe(allPrefs, "hsa_hall_decay_sec", 1.85f),
                preDelayMs = readFloatSafe(allPrefs, "hsa_hall_predelay_ms", 24f),
                damping = readFloatSafe(allPrefs, "hsa_hall_damping", 0.48f),
                reverbMix = readFloatSafe(allPrefs, "hsa_hall_mix", 0.34f)
            ).sanitized()

            val allowSpeakerPreview = readBooleanSafe(allPrefs, "hsa_allow_speaker_preview", false)

            return HeadphoneSpatialStudioConfig(
                activeMode = activeMode,
                orbit = orbit,
                around = around,
                wide = wide,
                hall = hall,
                allowSpeakerPreview = allowSpeakerPreview
            ).sanitized()
        }
        set(value) {
            val safe = value.sanitized()
            prefs.edit()
                .putString("hsa_active_mode", safe.activeMode.id)
                .putBoolean("hsa_allow_speaker_preview", safe.allowSpeakerPreview)
                // Orbit
                .putFloat("hsa_orbit_speed", safe.orbit.rotationSpeed)
                .putString("hsa_orbit_direction", safe.orbit.direction.id)
                .putFloat("hsa_orbit_intensity", safe.orbit.spatialIntensity)
                .putFloat("hsa_orbit_depth", safe.orbit.depth)
                .putBoolean("hsa_orbit_rotation_enabled", safe.orbit.rotationEnabled)
                .putBoolean("hsa_orbit_paused", safe.orbit.rotationPaused)
                .putFloat("hsa_orbit_manual_deg", safe.orbit.manualAzimuthDeg)
                // Around
                .putFloat("hsa_around_surround", safe.around.surroundIntensity)
                .putFloat("hsa_around_front_side", safe.around.frontToSideBalance)
                .putFloat("hsa_around_ambience", safe.around.roomAmbience)
                .putFloat("hsa_around_depth", safe.around.depth)
                .putFloat("hsa_around_reflections", safe.around.reflectionLevel)
                // Wide
                .putFloat("hsa_wide_width", safe.wide.width)
                .putFloat("hsa_wide_separation", safe.wide.separation)
                .putFloat("hsa_wide_depth", safe.wide.spatialDepth)
                .putFloat("hsa_wide_intensity", safe.wide.intensity)
                // Hall
                .putFloat("hsa_hall_size", safe.hall.hallSize)
                .putFloat("hsa_hall_decay_sec", safe.hall.decayTimeSec)
                .putFloat("hsa_hall_predelay_ms", safe.hall.preDelayMs)
                .putFloat("hsa_hall_damping", safe.hall.damping)
                .putFloat("hsa_hall_mix", safe.hall.reverbMix)
                // Keep legacy keys mirrored for backward compatibility
                .putBoolean("c8d_enabled", safe.activeMode == SpatialEngineMode.ORBIT)
                .putBoolean("orbit_8d_enabled", safe.activeMode == SpatialEngineMode.ORBIT)
                .putFloat("c8d_rotation_speed", safe.orbit.rotationSpeed)
                .putFloat("orbit_8d_speed", safe.orbit.rotationSpeed)
                .putBoolean("s360_enabled", safe.activeMode == SpatialEngineMode.AROUND)
                .apply()
        }

    // Extended Playback & Notification Preferences
    var audioFocusEnabled: Boolean
        get() = prefs.getBoolean("audio_focus_enabled", true)
        set(value) = prefs.edit().putBoolean("audio_focus_enabled", value).apply()

    var resumeOnLaunch: Boolean
        get() = prefs.getBoolean("resume_on_launch", true)
        set(value) = prefs.edit().putBoolean("resume_on_launch", value).apply()

    var headsetAutoPlayPause: Boolean
        get() = prefs.getBoolean("headset_auto_play_pause", true)
        set(value) = prefs.edit().putBoolean("headset_auto_play_pause", value).apply()

    var showLockScreenControls: Boolean
        get() = prefs.getBoolean("show_lock_screen_controls", true)
        set(value) = prefs.edit().putBoolean("show_lock_screen_controls", value).apply()

    var showNotificationFormatBadge: Boolean
        get() = prefs.getBoolean("show_notification_format_badge", true)
        set(value) = prefs.edit().putBoolean("show_notification_format_badge", value).apply()

    // Online Music Streaming Preferences (NewPipe Extractor)
    var onlineQualityPreference: AudioQualityPreference
        get() = AudioQualityPreference.fromId(
            prefs.getString("online_quality_preference", AudioQualityPreference.AUTO.id)
        )
        set(value) = prefs.edit().putString("online_quality_preference", value.id).apply()

    var selectedOnlineProviderKey: String
        get() = prefs.getString("selected_online_provider_key", OnlineMusicProvider.KEY_YOUTUBE_MUSIC)
            ?: OnlineMusicProvider.KEY_YOUTUBE_MUSIC
        set(value) = prefs.edit().putString("selected_online_provider_key", value).apply()

    var onlineContentCountry: String
        get() = prefs.getString("online_content_country", domain.online.OnlineRegionCatalog.DEFAULT_COUNTRY_CODE)
            ?.takeIf { it.isNotBlank() } ?: domain.online.OnlineRegionCatalog.DEFAULT_COUNTRY_CODE
        set(value) = prefs.edit().putString("online_content_country", value).apply()

    var onlineContentLanguage: String
        get() = prefs.getString("online_content_language", domain.online.OnlineRegionCatalog.DEFAULT_LANGUAGE_CODE)
            ?.takeIf { it.isNotBlank() } ?: domain.online.OnlineRegionCatalog.DEFAULT_LANGUAGE_CODE
        set(value) = prefs.edit().putString("online_content_language", value).apply()

    var discoverMusicLanguageId: String
        get() = prefs.getString("online_discover_music_language", domain.online.DiscoverMusicLanguage.DEFAULT.id)
            ?: domain.online.DiscoverMusicLanguage.DEFAULT.id
        set(value) = prefs.edit().putString("online_discover_music_language", value).apply()

    var homeMusicMode: domain.home.HomeMusicMode
        get() = domain.home.HomeMusicMode.fromId(
            prefs.getString("home_music_mode", domain.home.HomeMusicMode.DEFAULT.id)
        )
        set(value) = prefs.edit().putString("home_music_mode", value.id).apply()

    var playerAppearanceConfig: PlayerAppearanceConfig
        get() = decodeAppearanceJson(prefs.getString("player_appearance_json", null))
        set(value) = prefs.edit().putString("player_appearance_json", encodeAppearanceJson(value)).apply()

    var playerGestureConfig: PlayerGestureConfig
        get() {
            val raw = prefs.getString("player_gesture_json", null)
            val base = decodeGestureJson(raw)
            return if (raw == null) {
                base.copy(
                    gesturesEnabled = gesturesEnabled,
                    swipeArtworkEnabled = swipeArtworkToSkip,
                    doubleTapEnabled = doubleTapToSeek,
                    swipeDownToMinimizeEnabled = swipeDownToCollapse,
                    rightEdgeVolumeEnabled = volumeSlideGesture
                )
            } else {
                base
            }
        }
        set(value) {
            prefs.edit()
                .putString("player_gesture_json", encodeGestureJson(value))
                .putBoolean("gestures_enabled", value.gesturesEnabled)
                .putBoolean("gesture_swipe_artwork_skip", value.swipeArtworkEnabled)
                .putBoolean("gesture_double_tap_seek", value.doubleTapEnabled)
                .putBoolean("gesture_swipe_down_collapse", value.swipeDownToMinimizeEnabled)
                .putBoolean("gesture_volume_slide", value.rightEdgeVolumeEnabled)
                .apply()
        }

    var librarySectionMode: domain.library.LibrarySectionMode
        get() = domain.library.LibrarySectionMode.fromId(
            prefs.getString("library_section_mode", domain.library.LibrarySectionMode.DEFAULT.id)
        )
        set(value) = prefs.edit().putString("library_section_mode", value.id).apply()

    companion object {
        private const val KEY_SPATIAL_INTENSITY_FLOAT = "spatial_intensity"
        private const val KEY_SPATIAL_INTENSITY_PRESET = "spatial_intensity_preset"

        fun encodeAppearanceJson(config: PlayerAppearanceConfig): String {
            return JSONObject().apply {
                put("artworkSize", config.artworkSize.id)
                put("cornerRadius", config.cornerRadius.id)
                put("backgroundStyle", config.backgroundStyle.id)
                put("blurIntensity", config.blurIntensity.toDouble())
                put("gradientIntensity", config.gradientIntensity.toDouble())
                put("dynamicColorIntensity", config.dynamicColorIntensity.toDouble())
                put("controlArrangement", config.controlArrangement.id)
                put("buttonShape", config.buttonShape.id)
                put("buttonSize", config.buttonSize.id)
                put("typographyOption", config.typographyOption.id)
                put("typographyScale", config.typographyScale.toDouble())
                put("seekbarThicknessScale", config.seekbarThicknessScale.toDouble())
                put("useDynamicAlbumAccent", config.useDynamicAlbumAccent)
                put("animationIntensity", config.animationIntensity.id)
                put("artworkAnimation", config.artworkAnimation.id)
                put("layoutOption", config.layoutOption.id)
                put("showAudioFormatMetadata", config.showAudioFormatMetadata)
                put("showAlbumMetadata", config.showAlbumMetadata)
                put("showLyricsShortcut", config.showLyricsShortcut)
                put("showQueueShortcut", config.showQueueShortcut)
            }.toString()
        }

        fun decodeAppearanceJson(raw: String?): PlayerAppearanceConfig {
            if (raw.isNullOrBlank()) return PlayerAppearanceConfig.DEFAULT
            return try {
                val obj = JSONObject(raw)
                PlayerAppearanceConfig(
                    artworkSize = ArtworkSizeOption.fromId(obj.optString("artworkSize")),
                    cornerRadius = CornerRadiusOption.fromId(obj.optString("cornerRadius")),
                    backgroundStyle = PlayerBackgroundStyle.fromId(obj.optString("backgroundStyle")),
                    blurIntensity = obj.optDouble("blurIntensity", 0.55).toFloat().coerceIn(0f, 1f),
                    gradientIntensity = obj.optDouble("gradientIntensity", 0.65).toFloat().coerceIn(0f, 1f),
                    dynamicColorIntensity = obj.optDouble("dynamicColorIntensity", 0.80).toFloat().coerceIn(0f, 1f),
                    controlArrangement = ControlArrangement.fromId(obj.optString("controlArrangement")),
                    buttonShape = ButtonShapeOption.fromId(obj.optString("buttonShape")),
                    buttonSize = com.example.model.ControlButtonSizeOption.fromId(obj.optString("buttonSize")),
                    typographyOption = com.example.model.PlayerTypographyOption.fromId(obj.optString("typographyOption")),
                    typographyScale = obj.optDouble("typographyScale", 1.0).toFloat().coerceIn(0.85f, 1.25f),
                    seekbarThicknessScale = obj.optDouble("seekbarThicknessScale", 1.0).toFloat().coerceIn(0.7f, 1.5f),
                    useDynamicAlbumAccent = obj.optBoolean("useDynamicAlbumAccent", true),
                    animationIntensity = AnimationIntensity.fromId(obj.optString("animationIntensity")),
                    artworkAnimation = ArtworkAnimationOption.fromId(obj.optString("artworkAnimation")),
                    layoutOption = com.example.model.PlayerLayoutOption.fromId(obj.optString("layoutOption")),
                    showAudioFormatMetadata = obj.optBoolean("showAudioFormatMetadata", true),
                    showAlbumMetadata = obj.optBoolean("showAlbumMetadata", true),
                    showLyricsShortcut = obj.optBoolean("showLyricsShortcut", true),
                    showQueueShortcut = obj.optBoolean("showQueueShortcut", true)
                )
            } catch (_: Exception) {
                PlayerAppearanceConfig.DEFAULT
            }
        }

        fun encodeGestureJson(config: PlayerGestureConfig): String {
            return JSONObject().apply {
                put("gesturesEnabled", config.gesturesEnabled)
                put("swipeArtworkEnabled", config.swipeArtworkEnabled)
                put("swipeLeftAction", config.swipeLeftAction.id)
                put("swipeRightAction", config.swipeRightAction.id)
                put("doubleTapEnabled", config.doubleTapEnabled)
                put("doubleTapAction", config.doubleTapAction.id)
                put("singleTapAction", config.singleTapAction.id)
                put("longPressStyleWheelEnabled", config.longPressStyleWheelEnabled)
                put("pinchZoomArtworkEnabled", config.pinchZoomArtworkEnabled)
                put("swipeDownToMinimizeEnabled", config.swipeDownToMinimizeEnabled)
                put("swipeUpToOpenQueueEnabled", config.swipeUpToOpenQueueEnabled)
                put("rightEdgeVolumeEnabled", config.rightEdgeVolumeEnabled)
                put("leftEdgeBrightnessEnabled", config.leftEdgeBrightnessEnabled)
                put("swipeSensitivity", config.swipeSensitivity.toDouble())
                put("swipeThresholdDp", config.swipeThresholdDp)
                put("hapticFeedbackEnabled", config.hapticFeedbackEnabled)
            }.toString()
        }

        fun decodeGestureJson(raw: String?): PlayerGestureConfig {
            if (raw.isNullOrBlank()) return PlayerGestureConfig.DEFAULT
            return try {
                val obj = JSONObject(raw)
                PlayerGestureConfig(
                    gesturesEnabled = obj.optBoolean("gesturesEnabled", true),
                    swipeArtworkEnabled = obj.optBoolean("swipeArtworkEnabled", true),
                    swipeLeftAction = SwipeAction.fromId(obj.optString("swipeLeftAction")),
                    swipeRightAction = SwipeAction.fromId(obj.optString("swipeRightAction")),
                    doubleTapEnabled = obj.optBoolean("doubleTapEnabled", true),
                    doubleTapAction = DoubleTapAction.fromId(obj.optString("doubleTapAction")),
                    singleTapAction = SingleTapAction.fromId(obj.optString("singleTapAction")),
                    longPressStyleWheelEnabled = obj.optBoolean("longPressStyleWheelEnabled", true),
                    pinchZoomArtworkEnabled = obj.optBoolean("pinchZoomArtworkEnabled", true),
                    swipeDownToMinimizeEnabled = obj.optBoolean("swipeDownToMinimizeEnabled", true),
                    swipeUpToOpenQueueEnabled = obj.optBoolean("swipeUpToOpenQueueEnabled", true),
                    rightEdgeVolumeEnabled = obj.optBoolean("rightEdgeVolumeEnabled", true),
                    leftEdgeBrightnessEnabled = obj.optBoolean("leftEdgeBrightnessEnabled", true),
                    swipeSensitivity = obj.optDouble("swipeSensitivity", 1.0).toFloat().coerceIn(0.5f, 1.8f),
                    swipeThresholdDp = obj.optInt("swipeThresholdDp", 64).coerceIn(36, 120),
                    hapticFeedbackEnabled = obj.optBoolean("hapticFeedbackEnabled", true)
                )
            } catch (_: Exception) {
                PlayerGestureConfig.DEFAULT
            }
        }
    }
}
