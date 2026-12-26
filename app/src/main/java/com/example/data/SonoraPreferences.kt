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
        cleanupRemovedLegacyAudioKeys()
    }

    private fun cleanupRemovedLegacyAudioKeys() {
        val legacyKeys = listOf(
            "equalizer_enabled", "current_eq_preset_index", "saved_band_gains", "global_effects_bypass",
            "bass_boost", "virtualizer", "reverb_preset", "loudness_gain_mb",
            "selected_spatial_preset_index", "spatial_enabled", "spatial_mode",
            "spatial_intensity", "spatial_intensity_preset", "spatial_soundstage_width",
            "spatial_listener_x", "spatial_listener_y", "spatial_virtual_surround",
            "spatial_stereo_widening", "spatial_channel_balance", "spatial_tws_wide_stereo",
            "spatial_tws_stereo_boost", "spatial_profile",
            "orbit_8d_enabled", "orbit_8d_speed", "orbit_8d_depth",
            "c8d_enabled", "c8d_rotation_speed", "c8d_direction", "c8d_spatial_depth",
            "c8d_movement_intensity", "c8d_stereo_width", "c8d_auto_rotation",
            "c8d_rotation_paused", "c8d_manual_azimuth_deg",
            "s360_enabled", "s360_spatial_intensity", "s360_stereo_width", "s360_depth",
            "s360_ambience", "s360_surround_intensity", "s360_front_back", "s360_azimuth_deg",
            "s360_movement_enabled", "s360_hrtf_enabled", "s360_output_mode",
            "hsa_active_mode", "hsa_allow_speaker_preview",
            "hsa_orbit_speed", "hsa_orbit_direction", "hsa_orbit_intensity", "hsa_orbit_depth",
            "hsa_orbit_rotation_enabled", "hsa_orbit_paused", "hsa_orbit_manual_deg",
            "hsa_around_surround", "hsa_around_front_side", "hsa_around_ambience",
            "hsa_around_depth", "hsa_around_reflections",
            "hsa_wide_width", "hsa_wide_separation", "hsa_wide_depth", "hsa_wide_intensity",
            "hsa_hall_size", "hsa_hall_decay_sec", "hsa_hall_predelay_ms",
            "hsa_hall_damping", "hsa_hall_mix"
        )
        val present = legacyKeys.filter { prefs.contains(it) }
        if (present.isNotEmpty()) {
            val editor = prefs.edit()
            present.forEach { editor.remove(it) }
            editor.apply()
        }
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

    // Equalizer, Audio FX, and 360°/8D Spatial Audio preferences have been completely removed.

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
