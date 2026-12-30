package data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import domain.lyrics.LyricsAnimationStyle
import domain.lyrics.LyricsAppearanceConfig
import domain.lyrics.LyricsBackgroundMode
import domain.lyrics.LyricsCustomPreset
import domain.lyrics.LyricsFontFamilyOption
import domain.lyrics.LyricsFontPairId
import domain.lyrics.LyricsFontWeightOption
import domain.lyrics.LyricsGradientDirection
import domain.lyrics.LyricsGradientMode
import domain.lyrics.LyricsPreset
import domain.lyrics.LyricsScrollSpeed
import domain.lyrics.LyricsTextAlignMode
import domain.lyrics.LyricsTimingState
import domain.lyrics.LyricsTransliterationLanguage
import domain.lyrics.LyricsVisualConfig
import domain.lyrics.LyricsWordCapitalization
import domain.lyrics.TransliterationDisplayMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.lyricsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "sonora_lyrics_preferences",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

/**
 * DataStore-backed persistence for Full-Screen Lyrics appearance customization,
 * all 66 animation settings, 2 retained built-in fonts, effects, layout, emojis, custom presets,
 * and global timing offset.
 *
 * Preserves 100% of legacy preference keys so updates never reset user settings.
 */
class LyricsPreferences(private val context: Context) {

    private object Keys {
        // Legacy keys (preserved untouched)
        val PRESET = stringPreferencesKey("lyrics_preset")
        val FONT_SIZE_SP = floatPreferencesKey("lyrics_font_size_sp")
        val FONT_FAMILY = stringPreferencesKey("lyrics_font_family")
        val FONT_WEIGHT = stringPreferencesKey("lyrics_font_weight")
        val LINE_SPACING = floatPreferencesKey("lyrics_line_spacing")
        val USE_DYNAMIC_HIGHLIGHT = booleanPreferencesKey("lyrics_use_dynamic_highlight")
        val CUSTOM_HIGHLIGHT_ARGB = longPreferencesKey("lyrics_custom_highlight_argb")
        val BACKGROUND_BLUR_DP = floatPreferencesKey("lyrics_bg_blur_dp")
        val BACKGROUND_OPACITY = floatPreferencesKey("lyrics_bg_opacity")
        val CURRENT_LINE_SCALE = floatPreferencesKey("lyrics_current_line_scale")
        val INACTIVE_LINE_OPACITY = floatPreferencesKey("lyrics_inactive_line_opacity")
        val WORD_ANIM_INTENSITY = floatPreferencesKey("lyrics_word_anim_intensity")
        val SCROLL_SPEED = stringPreferencesKey("lyrics_scroll_speed")
        val WORD_HIGHLIGHT_ENABLED = booleanPreferencesKey("lyrics_word_highlight_enabled")
        val AUTO_SCROLL_ENABLED = booleanPreferencesKey("lyrics_auto_scroll_enabled")
        val REDUCE_MOTION = booleanPreferencesKey("lyrics_reduce_motion")
        val AMOLED_DARK = booleanPreferencesKey("lyrics_amoled_dark")
        val GLOBAL_TIMING_OFFSET_MS = longPreferencesKey("lyrics_global_timing_offset_ms")

        // Display Mode
        val FOCUSED_WORD_ANIM = booleanPreferencesKey("lyrics_focused_word_anim")
        val SINGLE_LINE_ANIMATED_LYRICS = booleanPreferencesKey("lyrics_single_line_animated_lyrics")
        val FOCUS_WORD_SINGLE_LINE = booleanPreferencesKey("lyrics_focus_word_single_line")

        // English Transliteration
        val TRANSLITERATION_ENABLED = booleanPreferencesKey("lyrics_transliteration_enabled")
        val TRANSLITERATION_DISPLAY_MODE = stringPreferencesKey("lyrics_transliteration_display_mode")
        val TRANSLITERATION_LANGUAGE = stringPreferencesKey("lyrics_transliteration_language")
        val TRANSLITERATION_FONT_SIZE_MULT = floatPreferencesKey("lyrics_transliteration_font_size_mult")
        val TRANSLITERATION_FONT_FAMILY = stringPreferencesKey("lyrics_transliteration_font_family")
        val TRANSLITERATION_LINE_SPACING_DP = floatPreferencesKey("lyrics_transliteration_line_spacing_dp")
        val TRANSLITERATION_TEXT_ALIGN = stringPreferencesKey("lyrics_transliteration_text_align")
        val TRANSLITERATION_SEPARATE_ALIGN = booleanPreferencesKey("lyrics_transliteration_separate_align")

        // Extended visual & animation keys
        val ANIM_ENABLED = booleanPreferencesKey("lyrics_anim_enabled")
        val ANIM_STYLE = stringPreferencesKey("lyrics_anim_style")
        val ANIM_SPEED = floatPreferencesKey("lyrics_anim_speed")
        val ANIM_INTENSITY = floatPreferencesKey("lyrics_anim_intensity")
        val ANIM_MOVEMENT_DIST = floatPreferencesKey("lyrics_anim_movement_dist")
        val ANIM_PERSPECTIVE = floatPreferencesKey("lyrics_anim_perspective")
        val ANIM_SCALE_INTENSITY = floatPreferencesKey("lyrics_anim_scale_intensity")
        val ANIM_SMOOTHNESS = floatPreferencesKey("lyrics_anim_smoothness")
        val ANIM_PARTICLE_DENSITY = floatPreferencesKey("lyrics_anim_particle_density")
        val ANIM_GLOW_INTENSITY = floatPreferencesKey("lyrics_anim_glow_intensity")
        val ANIM_BG_VISUAL_INTENSITY = floatPreferencesKey("lyrics_anim_bg_visual_intensity")

        val FONT_PAIR = stringPreferencesKey("lyrics_font_pair")
        val USE_FONT_PAIR = booleanPreferencesKey("lyrics_use_font_pair")
        val CUSTOM_FONT_ID = stringPreferencesKey("lyrics_custom_font_id")
        val WORD_CAPITALIZATION = stringPreferencesKey("lyrics_word_capitalization")
        val ACTIVE_WORD_SIZE_MULT = floatPreferencesKey("lyrics_active_word_size_mult")
        val COMPLETED_WORD_SIZE_MULT = floatPreferencesKey("lyrics_completed_word_size_mult")
        val UPCOMING_WORD_SIZE_MULT = floatPreferencesKey("lyrics_upcoming_word_size_mult")
        val ACTIVE_WORD_WEIGHT = stringPreferencesKey("lyrics_active_word_weight")
        val LETTER_SPACING_SP = floatPreferencesKey("lyrics_letter_spacing_sp")
        val ITALIC_ACTIVE = booleanPreferencesKey("lyrics_italic_active")
        val ITALIC_SUPPORTING = booleanPreferencesKey("lyrics_italic_supporting")
        val TEXT_ALIGNMENT = stringPreferencesKey("lyrics_text_alignment")

        val USE_CUSTOM_WORD_COLORS = booleanPreferencesKey("lyrics_use_custom_word_colors")
        val ACTIVE_WORD_COLOR = longPreferencesKey("lyrics_active_word_color")
        val COMPLETED_WORD_COLOR = longPreferencesKey("lyrics_completed_word_color")
        val UPCOMING_WORD_COLOR = longPreferencesKey("lyrics_upcoming_word_color")
        val HIGHLIGHT_OPACITY = floatPreferencesKey("lyrics_highlight_opacity")
        val HIGHLIGHT_SMOOTHNESS = floatPreferencesKey("lyrics_highlight_smoothness")
        val ACTIVE_WORD_EMPHASIS = floatPreferencesKey("lyrics_active_word_emphasis")

        val GRADIENT_MODE = stringPreferencesKey("lyrics_gradient_mode")
        val GRADIENT_DIRECTION = stringPreferencesKey("lyrics_gradient_direction")
        val GRADIENT_START = longPreferencesKey("lyrics_gradient_start")
        val GRADIENT_MIDDLE = longPreferencesKey("lyrics_gradient_middle")
        val GRADIENT_END = longPreferencesKey("lyrics_gradient_end")
        val GRADIENT_INTENSITY = floatPreferencesKey("lyrics_gradient_intensity")

        val SHADOW_ENABLED = booleanPreferencesKey("lyrics_shadow_enabled")
        val SHADOW_COLOR = longPreferencesKey("lyrics_shadow_color")
        val SHADOW_BLUR_PX = floatPreferencesKey("lyrics_shadow_blur_px")
        val SHADOW_OFFSET_X = floatPreferencesKey("lyrics_shadow_offset_x")
        val SHADOW_OFFSET_Y = floatPreferencesKey("lyrics_shadow_offset_y")
        val SHADOW_OPACITY = floatPreferencesKey("lyrics_shadow_opacity")

        val GLOW_ENABLED = booleanPreferencesKey("lyrics_glow_enabled")
        val GLOW_COLOR = longPreferencesKey("lyrics_glow_color")
        val GLOW_RADIUS_PX = floatPreferencesKey("lyrics_glow_radius_px")
        val GLOW_ACTIVE_ONLY = booleanPreferencesKey("lyrics_glow_active_only")

        val BG_MODE = stringPreferencesKey("lyrics_bg_mode")
        val BG_COLOR = longPreferencesKey("lyrics_bg_color")
        val BG_SECONDARY_COLOR = longPreferencesKey("lyrics_bg_secondary_color")
        val BG_TRANSPARENCY = floatPreferencesKey("lyrics_bg_transparency")

        val POS_HORIZONTAL_FRAC = floatPreferencesKey("lyrics_pos_horizontal_frac")
        val POS_VERTICAL_FRAC = floatPreferencesKey("lyrics_pos_vertical_frac")
        val ACTIVE_LINE_POS_FRAC = floatPreferencesKey("lyrics_active_line_pos_frac")
        val CONTENT_WIDTH_FRAC = floatPreferencesKey("lyrics_content_width_frac")
        val LINE_GAP_DP = floatPreferencesKey("lyrics_line_gap_dp")
        val ACTIVE_WORD_SPACING_DP = floatPreferencesKey("lyrics_active_word_spacing_dp")

        val EMOJI_ENABLED = booleanPreferencesKey("lyrics_emoji_enabled")
        val EMOJI_DENSITY = floatPreferencesKey("lyrics_emoji_density")
        val EMOJI_SIZE_MULT = floatPreferencesKey("lyrics_emoji_size_mult")

        val CUSTOM_PRESETS_JSON = stringPreferencesKey("lyrics_custom_presets_json")
        val ACTIVE_CUSTOM_PRESET_ID = stringPreferencesKey("lyrics_active_custom_preset_id")
    }

    val appearanceFlow: Flow<LyricsAppearanceConfig> = context.lyricsDataStore.data
        .catch { e ->
            if (e is IOException) emit(emptyPreferences())
            else throw e
        }
        .map { prefs ->
            val vDef = LyricsVisualConfig.DEFAULT
            val visual = LyricsVisualConfig(
                focusedWordAnimationEnabled = prefs[Keys.FOCUSED_WORD_ANIM] ?: false,
                singleLineAnimatedLyricsEnabled = prefs[Keys.SINGLE_LINE_ANIMATED_LYRICS] ?: false,
                focusWordSingleLineEnabled = prefs[Keys.FOCUS_WORD_SINGLE_LINE] ?: false,
                transliterationEnabled = prefs[Keys.TRANSLITERATION_ENABLED] ?: false,
                transliterationDisplayMode = prefs[Keys.TRANSLITERATION_DISPLAY_MODE]
                    ?.let { runCatching { TransliterationDisplayMode.valueOf(it) }.getOrNull() }
                    ?: vDef.transliterationDisplayMode,
                transliterationLanguage = prefs[Keys.TRANSLITERATION_LANGUAGE]
                    ?.let { runCatching { LyricsTransliterationLanguage.valueOf(it) }.getOrNull() }
                    ?: vDef.transliterationLanguage,
                transliterationFontSizeMultiplier = prefs[Keys.TRANSLITERATION_FONT_SIZE_MULT]
                    ?: vDef.transliterationFontSizeMultiplier,
                transliterationFontFamily = prefs[Keys.TRANSLITERATION_FONT_FAMILY]
                    ?.let { runCatching { LyricsFontFamilyOption.valueOf(it) }.getOrNull() }
                    ?: vDef.transliterationFontFamily,
                transliterationLineSpacingDp = prefs[Keys.TRANSLITERATION_LINE_SPACING_DP]
                    ?: vDef.transliterationLineSpacingDp,
                transliterationTextAlignment = prefs[Keys.TRANSLITERATION_TEXT_ALIGN]
                    ?.let { runCatching { LyricsTextAlignMode.valueOf(it) }.getOrNull() }
                    ?: vDef.transliterationTextAlignment,
                useSeparateTransliterationAlignment = prefs[Keys.TRANSLITERATION_SEPARATE_ALIGN]
                    ?: vDef.useSeparateTransliterationAlignment,
                animationEnabled = prefs[Keys.ANIM_ENABLED] ?: vDef.animationEnabled,
                animationStyle = prefs[Keys.ANIM_STYLE]
                    ?.let { runCatching { LyricsAnimationStyle.valueOf(it) }.getOrNull() }
                    ?: vDef.animationStyle,
                animationSpeed = prefs[Keys.ANIM_SPEED] ?: vDef.animationSpeed,
                animationIntensity = prefs[Keys.ANIM_INTENSITY] ?: vDef.animationIntensity,
                movementDistance = prefs[Keys.ANIM_MOVEMENT_DIST] ?: vDef.movementDistance,
                perspectiveDepth = prefs[Keys.ANIM_PERSPECTIVE] ?: vDef.perspectiveDepth,
                scaleIntensity = prefs[Keys.ANIM_SCALE_INTENSITY] ?: vDef.scaleIntensity,
                transitionSmoothness = prefs[Keys.ANIM_SMOOTHNESS] ?: vDef.transitionSmoothness,
                particleDensity = prefs[Keys.ANIM_PARTICLE_DENSITY] ?: vDef.particleDensity,
                glowIntensity = prefs[Keys.ANIM_GLOW_INTENSITY] ?: vDef.glowIntensity,
                backgroundVisualIntensity = prefs[Keys.ANIM_BG_VISUAL_INTENSITY] ?: vDef.backgroundVisualIntensity,

                fontPair = prefs[Keys.FONT_PAIR]
                    ?.let { runCatching { LyricsFontPairId.valueOf(it) }.getOrNull() }
                    ?: vDef.fontPair,
                useFontPair = prefs[Keys.USE_FONT_PAIR] ?: vDef.useFontPair,
                customFontId = prefs[Keys.CUSTOM_FONT_ID]?.takeIf { it.isNotBlank() },
                wordCapitalization = prefs[Keys.WORD_CAPITALIZATION]
                    ?.let { runCatching { LyricsWordCapitalization.valueOf(it) }.getOrNull() }
                    ?: vDef.wordCapitalization,
                activeWordSizeMultiplier = prefs[Keys.ACTIVE_WORD_SIZE_MULT] ?: vDef.activeWordSizeMultiplier,
                completedWordSizeMultiplier = prefs[Keys.COMPLETED_WORD_SIZE_MULT] ?: vDef.completedWordSizeMultiplier,
                upcomingWordSizeMultiplier = prefs[Keys.UPCOMING_WORD_SIZE_MULT] ?: vDef.upcomingWordSizeMultiplier,
                activeWordWeight = prefs[Keys.ACTIVE_WORD_WEIGHT]
                    ?.let { runCatching { LyricsFontWeightOption.valueOf(it) }.getOrNull() }
                    ?: vDef.activeWordWeight,
                letterSpacingSp = prefs[Keys.LETTER_SPACING_SP] ?: vDef.letterSpacingSp,
                italicActiveWord = prefs[Keys.ITALIC_ACTIVE] ?: vDef.italicActiveWord,
                italicSupporting = prefs[Keys.ITALIC_SUPPORTING] ?: vDef.italicSupporting,
                textAlignment = prefs[Keys.TEXT_ALIGNMENT]
                    ?.let { runCatching { LyricsTextAlignMode.valueOf(it) }.getOrNull() }
                    ?: vDef.textAlignment,

                useCustomWordColors = prefs[Keys.USE_CUSTOM_WORD_COLORS] ?: vDef.useCustomWordColors,
                activeWordColorArgb = prefs[Keys.ACTIVE_WORD_COLOR] ?: vDef.activeWordColorArgb,
                completedWordColorArgb = prefs[Keys.COMPLETED_WORD_COLOR] ?: vDef.completedWordColorArgb,
                upcomingWordColorArgb = prefs[Keys.UPCOMING_WORD_COLOR] ?: vDef.upcomingWordColorArgb,
                highlightOpacity = prefs[Keys.HIGHLIGHT_OPACITY] ?: vDef.highlightOpacity,
                highlightTransitionSmoothness = prefs[Keys.HIGHLIGHT_SMOOTHNESS] ?: vDef.highlightTransitionSmoothness,
                activeWordEmphasis = prefs[Keys.ACTIVE_WORD_EMPHASIS] ?: vDef.activeWordEmphasis,

                gradientMode = prefs[Keys.GRADIENT_MODE]
                    ?.let { runCatching { LyricsGradientMode.valueOf(it) }.getOrNull() }
                    ?: vDef.gradientMode,
                gradientDirection = prefs[Keys.GRADIENT_DIRECTION]
                    ?.let { runCatching { LyricsGradientDirection.valueOf(it) }.getOrNull() }
                    ?: vDef.gradientDirection,
                gradientStartArgb = prefs[Keys.GRADIENT_START] ?: vDef.gradientStartArgb,
                gradientMiddleArgb = prefs[Keys.GRADIENT_MIDDLE] ?: vDef.gradientMiddleArgb,
                gradientEndArgb = prefs[Keys.GRADIENT_END] ?: vDef.gradientEndArgb,
                gradientIntensity = prefs[Keys.GRADIENT_INTENSITY] ?: vDef.gradientIntensity,

                shadowEnabled = prefs[Keys.SHADOW_ENABLED] ?: vDef.shadowEnabled,
                shadowColorArgb = prefs[Keys.SHADOW_COLOR] ?: vDef.shadowColorArgb,
                shadowBlurPx = prefs[Keys.SHADOW_BLUR_PX] ?: vDef.shadowBlurPx,
                shadowOffsetX = prefs[Keys.SHADOW_OFFSET_X] ?: vDef.shadowOffsetX,
                shadowOffsetY = prefs[Keys.SHADOW_OFFSET_Y] ?: vDef.shadowOffsetY,
                shadowOpacity = prefs[Keys.SHADOW_OPACITY] ?: vDef.shadowOpacity,

                glowEnabled = prefs[Keys.GLOW_ENABLED] ?: vDef.glowEnabled,
                glowColorArgb = prefs[Keys.GLOW_COLOR] ?: vDef.glowColorArgb,
                glowRadiusPx = prefs[Keys.GLOW_RADIUS_PX] ?: vDef.glowRadiusPx,
                glowActiveWordOnly = prefs[Keys.GLOW_ACTIVE_ONLY] ?: vDef.glowActiveWordOnly,

                backgroundMode = prefs[Keys.BG_MODE]
                    ?.let { runCatching { LyricsBackgroundMode.valueOf(it) }.getOrNull() }
                    ?: vDef.backgroundMode,
                backgroundColorArgb = prefs[Keys.BG_COLOR] ?: vDef.backgroundColorArgb,
                backgroundSecondaryColorArgb = prefs[Keys.BG_SECONDARY_COLOR] ?: vDef.backgroundSecondaryColorArgb,
                backgroundTransparency = prefs[Keys.BG_TRANSPARENCY] ?: vDef.backgroundTransparency,

                horizontalOffsetFraction = prefs[Keys.POS_HORIZONTAL_FRAC] ?: vDef.horizontalOffsetFraction,
                verticalPositionFraction = prefs[Keys.POS_VERTICAL_FRAC] ?: vDef.verticalPositionFraction,
                activeLinePositionFraction = prefs[Keys.ACTIVE_LINE_POS_FRAC] ?: vDef.activeLinePositionFraction,
                contentWidthFraction = prefs[Keys.CONTENT_WIDTH_FRAC] ?: vDef.contentWidthFraction,
                lineGapDp = prefs[Keys.LINE_GAP_DP] ?: vDef.lineGapDp,
                activeWordSpacingDp = prefs[Keys.ACTIVE_WORD_SPACING_DP] ?: vDef.activeWordSpacingDp,

                emojiEnabled = prefs[Keys.EMOJI_ENABLED] ?: vDef.emojiEnabled,
                emojiDensity = prefs[Keys.EMOJI_DENSITY] ?: vDef.emojiDensity,
                emojiSizeMultiplier = prefs[Keys.EMOJI_SIZE_MULT] ?: vDef.emojiSizeMultiplier,

                customPresets = LyricsCustomPreset.listFromJson(prefs[Keys.CUSTOM_PRESETS_JSON]),
                activeCustomPresetId = prefs[Keys.ACTIVE_CUSTOM_PRESET_ID]?.takeIf { it.isNotBlank() }
            ).clamped()

            LyricsAppearanceConfig(
                preset = prefs[Keys.PRESET]
                    ?.let { runCatching { LyricsPreset.valueOf(it) }.getOrNull() }
                    ?: LyricsAppearanceConfig.DEFAULT.preset,
                fontSizeSp = (prefs[Keys.FONT_SIZE_SP] ?: LyricsAppearanceConfig.DEFAULT.fontSizeSp)
                    .coerceIn(LyricsAppearanceConfig.MIN_FONT_SP, LyricsAppearanceConfig.MAX_FONT_SP),
                fontFamily = prefs[Keys.FONT_FAMILY]
                    ?.let { runCatching { LyricsFontFamilyOption.valueOf(it) }.getOrNull() }
                    ?: LyricsAppearanceConfig.DEFAULT.fontFamily,
                fontWeight = prefs[Keys.FONT_WEIGHT]
                    ?.let { runCatching { LyricsFontWeightOption.valueOf(it) }.getOrNull() }
                    ?: LyricsAppearanceConfig.DEFAULT.fontWeight,
                lineSpacingMultiplier = (prefs[Keys.LINE_SPACING] ?: LyricsAppearanceConfig.DEFAULT.lineSpacingMultiplier)
                    .coerceIn(LyricsAppearanceConfig.MIN_LINE_SPACING, LyricsAppearanceConfig.MAX_LINE_SPACING),
                useDynamicHighlightColor = prefs[Keys.USE_DYNAMIC_HIGHLIGHT]
                    ?: LyricsAppearanceConfig.DEFAULT.useDynamicHighlightColor,
                customHighlightColorArgb = prefs[Keys.CUSTOM_HIGHLIGHT_ARGB]
                    ?: LyricsAppearanceConfig.DEFAULT.customHighlightColorArgb,
                backgroundBlurDp = (prefs[Keys.BACKGROUND_BLUR_DP] ?: LyricsAppearanceConfig.DEFAULT.backgroundBlurDp)
                    .coerceIn(LyricsAppearanceConfig.MIN_BLUR_DP, LyricsAppearanceConfig.MAX_BLUR_DP),
                backgroundOverlayOpacity = (prefs[Keys.BACKGROUND_OPACITY] ?: LyricsAppearanceConfig.DEFAULT.backgroundOverlayOpacity)
                    .coerceIn(LyricsAppearanceConfig.MIN_OPACITY, LyricsAppearanceConfig.MAX_OPACITY),
                currentLineScale = (prefs[Keys.CURRENT_LINE_SCALE] ?: LyricsAppearanceConfig.DEFAULT.currentLineScale)
                    .coerceIn(LyricsAppearanceConfig.MIN_SCALE, LyricsAppearanceConfig.MAX_SCALE),
                inactiveLineOpacity = (prefs[Keys.INACTIVE_LINE_OPACITY] ?: LyricsAppearanceConfig.DEFAULT.inactiveLineOpacity)
                    .coerceIn(LyricsAppearanceConfig.MIN_INACTIVE_OPACITY, LyricsAppearanceConfig.MAX_INACTIVE_OPACITY),
                wordAnimationIntensity = (prefs[Keys.WORD_ANIM_INTENSITY] ?: LyricsAppearanceConfig.DEFAULT.wordAnimationIntensity)
                    .coerceIn(LyricsAppearanceConfig.MIN_WORD_ANIM_INTENSITY, LyricsAppearanceConfig.MAX_WORD_ANIM_INTENSITY),
                scrollSpeed = prefs[Keys.SCROLL_SPEED]
                    ?.let { runCatching { LyricsScrollSpeed.valueOf(it) }.getOrNull() }
                    ?: LyricsAppearanceConfig.DEFAULT.scrollSpeed,
                wordHighlightEnabled = prefs[Keys.WORD_HIGHLIGHT_ENABLED]
                    ?: LyricsAppearanceConfig.DEFAULT.wordHighlightEnabled,
                autoScrollEnabled = prefs[Keys.AUTO_SCROLL_ENABLED]
                    ?: LyricsAppearanceConfig.DEFAULT.autoScrollEnabled,
                reduceMotion = prefs[Keys.REDUCE_MOTION]
                    ?: LyricsAppearanceConfig.DEFAULT.reduceMotion,
                amoledDarkBackground = prefs[Keys.AMOLED_DARK]
                    ?: LyricsAppearanceConfig.DEFAULT.amoledDarkBackground,
                globalTimingOffsetMs = (prefs[Keys.GLOBAL_TIMING_OFFSET_MS] ?: 0L)
                    .coerceIn(LyricsTimingState.MIN_OFFSET_MS, LyricsTimingState.MAX_OFFSET_MS),
                visualConfig = visual
            )
        }

    suspend fun saveAppearance(config: LyricsAppearanceConfig) {
        val v = config.visualConfig.clamped()
        context.lyricsDataStore.edit { prefs ->
            // Legacy fields
            prefs[Keys.PRESET] = config.preset.name
            prefs[Keys.FONT_SIZE_SP] = config.fontSizeSp.coerceIn(
                LyricsAppearanceConfig.MIN_FONT_SP,
                LyricsAppearanceConfig.MAX_FONT_SP
            )
            prefs[Keys.FONT_FAMILY] = config.fontFamily.name
            prefs[Keys.FONT_WEIGHT] = config.fontWeight.name
            prefs[Keys.LINE_SPACING] = config.lineSpacingMultiplier.coerceIn(
                LyricsAppearanceConfig.MIN_LINE_SPACING,
                LyricsAppearanceConfig.MAX_LINE_SPACING
            )
            prefs[Keys.USE_DYNAMIC_HIGHLIGHT] = config.useDynamicHighlightColor
            prefs[Keys.CUSTOM_HIGHLIGHT_ARGB] = config.customHighlightColorArgb
            prefs[Keys.BACKGROUND_BLUR_DP] = config.backgroundBlurDp.coerceIn(
                LyricsAppearanceConfig.MIN_BLUR_DP,
                LyricsAppearanceConfig.MAX_BLUR_DP
            )
            prefs[Keys.BACKGROUND_OPACITY] = config.backgroundOverlayOpacity.coerceIn(
                LyricsAppearanceConfig.MIN_OPACITY,
                LyricsAppearanceConfig.MAX_OPACITY
            )
            prefs[Keys.CURRENT_LINE_SCALE] = config.currentLineScale.coerceIn(
                LyricsAppearanceConfig.MIN_SCALE,
                LyricsAppearanceConfig.MAX_SCALE
            )
            prefs[Keys.INACTIVE_LINE_OPACITY] = config.inactiveLineOpacity.coerceIn(
                LyricsAppearanceConfig.MIN_INACTIVE_OPACITY,
                LyricsAppearanceConfig.MAX_INACTIVE_OPACITY
            )
            prefs[Keys.WORD_ANIM_INTENSITY] = config.wordAnimationIntensity.coerceIn(
                LyricsAppearanceConfig.MIN_WORD_ANIM_INTENSITY,
                LyricsAppearanceConfig.MAX_WORD_ANIM_INTENSITY
            )
            prefs[Keys.SCROLL_SPEED] = config.scrollSpeed.name
            prefs[Keys.WORD_HIGHLIGHT_ENABLED] = config.wordHighlightEnabled
            prefs[Keys.AUTO_SCROLL_ENABLED] = config.autoScrollEnabled
            prefs[Keys.REDUCE_MOTION] = config.reduceMotion
            prefs[Keys.AMOLED_DARK] = config.amoledDarkBackground
            prefs[Keys.GLOBAL_TIMING_OFFSET_MS] = config.globalTimingOffsetMs.coerceIn(
                LyricsTimingState.MIN_OFFSET_MS,
                LyricsTimingState.MAX_OFFSET_MS
            )

            // Display Mode
            prefs[Keys.FOCUSED_WORD_ANIM] = v.focusedWordAnimationEnabled
            prefs[Keys.SINGLE_LINE_ANIMATED_LYRICS] = v.singleLineAnimatedLyricsEnabled
            prefs[Keys.FOCUS_WORD_SINGLE_LINE] = v.focusWordSingleLineEnabled

            // English Transliteration
            prefs[Keys.TRANSLITERATION_ENABLED] = v.transliterationEnabled
            prefs[Keys.TRANSLITERATION_DISPLAY_MODE] = v.transliterationDisplayMode.name
            prefs[Keys.TRANSLITERATION_LANGUAGE] = v.transliterationLanguage.name
            prefs[Keys.TRANSLITERATION_FONT_SIZE_MULT] = v.transliterationFontSizeMultiplier
            prefs[Keys.TRANSLITERATION_FONT_FAMILY] = v.transliterationFontFamily.name
            prefs[Keys.TRANSLITERATION_LINE_SPACING_DP] = v.transliterationLineSpacingDp
            prefs[Keys.TRANSLITERATION_TEXT_ALIGN] = v.transliterationTextAlignment.name
            prefs[Keys.TRANSLITERATION_SEPARATE_ALIGN] = v.useSeparateTransliterationAlignment

            // Extended visual fields
            prefs[Keys.ANIM_ENABLED] = v.animationEnabled
            prefs[Keys.ANIM_STYLE] = v.animationStyle.name
            prefs[Keys.ANIM_SPEED] = v.animationSpeed
            prefs[Keys.ANIM_INTENSITY] = v.animationIntensity
            prefs[Keys.ANIM_MOVEMENT_DIST] = v.movementDistance
            prefs[Keys.ANIM_PERSPECTIVE] = v.perspectiveDepth
            prefs[Keys.ANIM_SCALE_INTENSITY] = v.scaleIntensity
            prefs[Keys.ANIM_SMOOTHNESS] = v.transitionSmoothness
            prefs[Keys.ANIM_PARTICLE_DENSITY] = v.particleDensity
            prefs[Keys.ANIM_GLOW_INTENSITY] = v.glowIntensity
            prefs[Keys.ANIM_BG_VISUAL_INTENSITY] = v.backgroundVisualIntensity

            prefs[Keys.FONT_PAIR] = v.fontPair.name
            prefs[Keys.USE_FONT_PAIR] = v.useFontPair
            prefs[Keys.CUSTOM_FONT_ID] = v.customFontId.orEmpty()
            prefs[Keys.WORD_CAPITALIZATION] = v.wordCapitalization.name
            prefs[Keys.ACTIVE_WORD_SIZE_MULT] = v.activeWordSizeMultiplier
            prefs[Keys.COMPLETED_WORD_SIZE_MULT] = v.completedWordSizeMultiplier
            prefs[Keys.UPCOMING_WORD_SIZE_MULT] = v.upcomingWordSizeMultiplier
            prefs[Keys.ACTIVE_WORD_WEIGHT] = v.activeWordWeight.name
            prefs[Keys.LETTER_SPACING_SP] = v.letterSpacingSp
            prefs[Keys.ITALIC_ACTIVE] = v.italicActiveWord
            prefs[Keys.ITALIC_SUPPORTING] = v.italicSupporting
            prefs[Keys.TEXT_ALIGNMENT] = v.textAlignment.name

            prefs[Keys.USE_CUSTOM_WORD_COLORS] = v.useCustomWordColors
            prefs[Keys.ACTIVE_WORD_COLOR] = v.activeWordColorArgb
            prefs[Keys.COMPLETED_WORD_COLOR] = v.completedWordColorArgb
            prefs[Keys.UPCOMING_WORD_COLOR] = v.upcomingWordColorArgb
            prefs[Keys.HIGHLIGHT_OPACITY] = v.highlightOpacity
            prefs[Keys.HIGHLIGHT_SMOOTHNESS] = v.highlightTransitionSmoothness
            prefs[Keys.ACTIVE_WORD_EMPHASIS] = v.activeWordEmphasis

            prefs[Keys.GRADIENT_MODE] = v.gradientMode.name
            prefs[Keys.GRADIENT_DIRECTION] = v.gradientDirection.name
            prefs[Keys.GRADIENT_START] = v.gradientStartArgb
            prefs[Keys.GRADIENT_MIDDLE] = v.gradientMiddleArgb
            prefs[Keys.GRADIENT_END] = v.gradientEndArgb
            prefs[Keys.GRADIENT_INTENSITY] = v.gradientIntensity

            prefs[Keys.SHADOW_ENABLED] = v.shadowEnabled
            prefs[Keys.SHADOW_COLOR] = v.shadowColorArgb
            prefs[Keys.SHADOW_BLUR_PX] = v.shadowBlurPx
            prefs[Keys.SHADOW_OFFSET_X] = v.shadowOffsetX
            prefs[Keys.SHADOW_OFFSET_Y] = v.shadowOffsetY
            prefs[Keys.SHADOW_OPACITY] = v.shadowOpacity

            prefs[Keys.GLOW_ENABLED] = v.glowEnabled
            prefs[Keys.GLOW_COLOR] = v.glowColorArgb
            prefs[Keys.GLOW_RADIUS_PX] = v.glowRadiusPx
            prefs[Keys.GLOW_ACTIVE_ONLY] = v.glowActiveWordOnly

            prefs[Keys.BG_MODE] = v.backgroundMode.name
            prefs[Keys.BG_COLOR] = v.backgroundColorArgb
            prefs[Keys.BG_SECONDARY_COLOR] = v.backgroundSecondaryColorArgb
            prefs[Keys.BG_TRANSPARENCY] = v.backgroundTransparency

            prefs[Keys.POS_HORIZONTAL_FRAC] = v.horizontalOffsetFraction
            prefs[Keys.POS_VERTICAL_FRAC] = v.verticalPositionFraction
            prefs[Keys.ACTIVE_LINE_POS_FRAC] = v.activeLinePositionFraction
            prefs[Keys.CONTENT_WIDTH_FRAC] = v.contentWidthFraction
            prefs[Keys.LINE_GAP_DP] = v.lineGapDp
            prefs[Keys.ACTIVE_WORD_SPACING_DP] = v.activeWordSpacingDp

            prefs[Keys.EMOJI_ENABLED] = v.emojiEnabled
            prefs[Keys.EMOJI_DENSITY] = v.emojiDensity
            prefs[Keys.EMOJI_SIZE_MULT] = v.emojiSizeMultiplier

            prefs[Keys.CUSTOM_PRESETS_JSON] = LyricsCustomPreset.listToJson(v.customPresets)
            prefs[Keys.ACTIVE_CUSTOM_PRESET_ID] = v.activeCustomPresetId.orEmpty()
        }
    }

    suspend fun setGlobalTimingOffset(offsetMs: Long) {
        val clamped = offsetMs.coerceIn(LyricsTimingState.MIN_OFFSET_MS, LyricsTimingState.MAX_OFFSET_MS)
        context.lyricsDataStore.edit { prefs ->
            prefs[Keys.GLOBAL_TIMING_OFFSET_MS] = clamped
        }
    }
}
