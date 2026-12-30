package ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import com.example.viewmodel.SonoraViewModel
import domain.lyrics.LyricsAnimationStyle
import domain.lyrics.LyricsAppearanceConfig
import domain.lyrics.LyricsTextAlignMode
import domain.lyrics.LyricsVisualConfig
import ui.lyrics.AnimatedLyricsSamplePreview
import ui.lyrics.LyricsCompactSlider
import ui.theme.EditorialColors
import ui.theme.LocalDynamicColorPalette
import ui.theme.LocalEditorialColors

/**
 * Dedicated Settings → Lyrics screen housing Lyrics Display Mode (including Focused Word Animation),
 * live preview, animation style selection, and positioning controls.
 * All preferences persist locally in `LyricsPreferences` DataStore.
 */
@Composable
fun LyricsSettingsScreen(
    viewModel: SonoraViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    enableLivePreviewLoop: Boolean = true
) {
    val appearance by viewModel.lyricsAppearance.collectAsState()
    val palette = LocalDynamicColorPalette.current
    val colors = LocalEditorialColors.current

    LyricsSettingsContent(
        appearance = appearance,
        dynamicAccentColor = palette.accent,
        colors = colors,
        onUpdateAppearance = { transform -> viewModel.updateLyricsAppearance(transform) },
        onBack = onBack,
        enableLivePreviewLoop = enableLivePreviewLoop,
        modifier = modifier
    )
}

@Composable
internal fun LyricsSettingsContent(
    appearance: LyricsAppearanceConfig,
    dynamicAccentColor: Color,
    colors: EditorialColors,
    onUpdateAppearance: ((LyricsAppearanceConfig) -> LyricsAppearanceConfig) -> Unit,
    onBack: () -> Unit,
    enableLivePreviewLoop: Boolean = true,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }
    val visual = appearance.visualConfig
    val effectiveAccent = if (visual.useCustomWordColors) {
        Color(visual.activeWordColorArgb)
    } else if (appearance.useDynamicHighlightColor) {
        dynamicAccentColor
    } else {
        Color(appearance.customHighlightColorArgb)
    }

    var sampleTimeline by remember { mutableFloatStateOf(0.45f) }
    LaunchedEffect(
        enableLivePreviewLoop,
        visual.animationEnabled,
        visual.animationStyle,
        visual.animationSpeed,
        appearance.reduceMotion
    ) {
        if (!enableLivePreviewLoop || !visual.animationEnabled || appearance.reduceMotion) {
            sampleTimeline = 1.45f
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dtSec = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    val rate = 1.35f * visual.animationSpeed.coerceIn(
                        LyricsVisualConfig.MIN_ANIM_SPEED,
                        LyricsVisualConfig.MAX_ANIM_SPEED
                    )
                    sampleTimeline = (sampleTimeline + dtSec * rate) % 5f
                }
                lastNanos = frameNanos
            }
        }
    }

    val activeIdx = sampleTimeline.toInt().coerceIn(0, 4)
    val wordProgress = (sampleTimeline - activeIdx).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.backgroundBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("lyrics_settings_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
        ) {
            ExperienceHeader(
                title = "Lyrics",
                subtitle = "Lyrics Display Mode, Focused Word Animation & preview",
                onBack = onBack,
                colors = colors,
                backTag = "lyrics_settings_back_button"
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("lyrics_settings_lazy_column"),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "lyrics_live_preview_card") {
                    ExperienceCard(
                        title = when {
                            visual.focusWordSingleLineEnabled -> "FOCUS WORD + SINGLE-LINE PREVIEW"
                            visual.singleLineAnimatedLyricsEnabled -> "SINGLE-LINE PREVIEW"
                            visual.focusedWordAnimationEnabled -> "FOCUSED WORD PREVIEW"
                            else -> "FULL LYRICS PREVIEW"
                        },
                        colors = colors
                    ) {
                        AnimatedLyricsSamplePreview(
                            style = visual.animationStyle,
                            fontPair = if (visual.useFontPair) visual.fontPair else null,
                            activeWordIndex = activeIdx,
                            wordProgress = wordProgress,
                            visual = visual,
                            reduceMotion = appearance.reduceMotion,
                            accentColor = effectiveAccent,
                            dynamicAccentColor = dynamicAccentColor,
                            colors = colors
                        )
                    }
                }

                item(key = "lyrics_display_mode_card") {
                    ExperienceCard(
                        title = "DISPLAY STYLE",
                        colors = colors
                    ) {
                        ExperienceSwitchRow(
                            title = "Single-Line Animated Lyrics",
                            subtitle = "Display only the currently active lyric line with smooth transitions.",
                            checked = visual.singleLineAnimatedLyricsEnabled,
                            onCheckedChange = { enabled ->
                                onUpdateAppearance { current ->
                                    current.copy(
                                        visualConfig = current.visualConfig.copy(
                                            singleLineAnimatedLyricsEnabled = enabled,
                                            focusedWordAnimationEnabled = if (enabled) false else current.visualConfig.focusedWordAnimationEnabled,
                                            focusWordSingleLineEnabled = if (enabled) false else current.visualConfig.focusWordSingleLineEnabled
                                        )
                                    )
                                }
                            },
                            colors = colors,
                            tag = "settings_single_line_lyrics_switch"
                        )
                        HorizontalDivider(color = colors.cardBorder, modifier = Modifier.padding(vertical = 8.dp))
                        ExperienceSwitchRow(
                            title = "Focused Word Animation",
                            subtitle = "Show only the currently sung word with animation instead of displaying the complete lyrics.",
                            checked = visual.focusedWordAnimationEnabled,
                            onCheckedChange = { enabled ->
                                onUpdateAppearance { current ->
                                    current.copy(
                                        visualConfig = current.visualConfig.copy(
                                            focusedWordAnimationEnabled = enabled,
                                            singleLineAnimatedLyricsEnabled = if (enabled) false else current.visualConfig.singleLineAnimatedLyricsEnabled,
                                            focusWordSingleLineEnabled = if (enabled) false else current.visualConfig.focusWordSingleLineEnabled
                                        )
                                    )
                                }
                            },
                            colors = colors,
                            tag = "settings_focused_word_switch"
                        )
                        HorizontalDivider(color = colors.cardBorder, modifier = Modifier.padding(vertical = 8.dp))
                        Text(
                            text = when {
                                visual.focusWordSingleLineEnabled ->
                                    "Active on synchronized tracks. Displays one animated word when genuine word timestamps exist, and automatically falls back to single-line lyrics otherwise."
                                visual.singleLineAnimatedLyricsEnabled ->
                                    "Active on synchronized tracks. Only the current lyric line renders with smooth transitions while keeping your fonts, colors, capitalization, and word highlighting."
                                visual.focusedWordAnimationEnabled ->
                                    "Active on songs with genuine word-level timestamps. Tracks without word timestamps automatically fall back to standard lyrics."
                                else ->
                                    "Default full-lyrics view is active with synchronized line and word highlighting."
                            },
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 11.5.sp,
                            color = colors.textSecondary
                        )
                    }
                }

                item(key = "lyrics_language_display_card") {
                    LyricsLanguageDisplayCard(
                        appearance = appearance,
                        accentColor = effectiveAccent,
                        colors = colors,
                        onUpdateAppearance = onUpdateAppearance
                    )
                }

                item(key = "lyrics_animation_style_card") {
                    ExperienceCard(
                        title = "ANIMATION STYLE (${LyricsAnimationStyle.entries.size})",
                        colors = colors
                    ) {
                        ExperienceSwitchRow(
                            title = "Focus Word + Single-Line Animation",
                            subtitle = "Display and animate only the currently active word. Automatically fall back to single-line lyrics when word synchronization is unavailable.",
                            checked = visual.focusWordSingleLineEnabled,
                            onCheckedChange = { enabled ->
                                onUpdateAppearance { current ->
                                    current.copy(
                                        visualConfig = current.visualConfig.copy(
                                            focusWordSingleLineEnabled = enabled,
                                            focusedWordAnimationEnabled = if (enabled) false else current.visualConfig.focusedWordAnimationEnabled,
                                            singleLineAnimatedLyricsEnabled = if (enabled) false else current.visualConfig.singleLineAnimatedLyricsEnabled
                                        )
                                    )
                                }
                            },
                            colors = colors,
                            tag = "settings_focus_word_single_line_switch"
                        )
                        HorizontalDivider(color = colors.cardBorder, modifier = Modifier.padding(vertical = 10.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(end = 6.dp),
                            modifier = Modifier.testTag("settings_lyrics_anim_styles")
                        ) {
                            items(
                                items = LyricsAnimationStyle.entries,
                                key = { it.name }
                            ) { style ->
                                val selected = visual.animationStyle == style
                                Surface(
                                    onClick = {
                                        onUpdateAppearance { current ->
                                            current.copy(
                                                visualConfig = current.visualConfig.copy(
                                                    animationEnabled = true,
                                                    animationStyle = style
                                                )
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) effectiveAccent.copy(alpha = 0.2f) else colors.surfaceElevated,
                                    border = BorderStroke(1.dp, if (selected) effectiveAccent else colors.cardBorder),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_lyrics_anim_${style.name.lowercase()}")
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = style.displayName,
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                            color = if (selected) effectiveAccent else colors.textPrimary,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        LyricsCompactSlider(
                            label = "Animation Speed",
                            valueLabel = String.format(java.util.Locale.US, "%.1fx", visual.animationSpeed),
                            value = visual.animationSpeed,
                            valueRange = LyricsVisualConfig.MIN_ANIM_SPEED..LyricsVisualConfig.MAX_ANIM_SPEED,
                            accentColor = effectiveAccent,
                            colors = colors,
                            testTag = "settings_lyrics_speed_slider",
                            onValueChange = { v ->
                                onUpdateAppearance { cur ->
                                    cur.copy(visualConfig = cur.visualConfig.copy(animationSpeed = v).clamped())
                                }
                            }
                        )
                        LyricsCompactSlider(
                            label = "Animation Intensity",
                            valueLabel = "${(visual.animationIntensity * 100).toInt()}%",
                            value = visual.animationIntensity,
                            valueRange = 0f..1f,
                            accentColor = effectiveAccent,
                            colors = colors,
                            testTag = "settings_lyrics_intensity_slider",
                            onValueChange = { v ->
                                onUpdateAppearance { cur ->
                                    cur.copy(visualConfig = cur.visualConfig.copy(animationIntensity = v).clamped())
                                }
                            }
                        )
                    }
                }

                item(key = "lyrics_position_card") {
                    ExperienceCard(
                        title = "ALIGNMENT & POSITIONING",
                        colors = colors
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LyricsTextAlignMode.entries.forEach { mode ->
                                val selected = visual.textAlignment == mode
                                Surface(
                                    onClick = {
                                        onUpdateAppearance { cur ->
                                            cur.copy(visualConfig = cur.visualConfig.copy(textAlignment = mode))
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) effectiveAccent.copy(alpha = 0.2f) else colors.surfaceElevated,
                                    border = BorderStroke(1.dp, if (selected) effectiveAccent else colors.cardBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_lyrics_align_${mode.name.lowercase()}")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = mode.displayName,
                                            fontFamily = PlusJakartaFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                            color = if (selected) effectiveAccent else colors.textPrimary
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        LyricsCompactSlider(
                            label = "Horizontal Position",
                            valueLabel = "${(visual.horizontalOffsetFraction * 100).toInt()}%",
                            value = visual.horizontalOffsetFraction,
                            valueRange = -0.20f..0.20f,
                            accentColor = effectiveAccent,
                            colors = colors,
                            testTag = "settings_lyrics_pos_x_slider",
                            onValueChange = { v ->
                                onUpdateAppearance { cur ->
                                    cur.copy(visualConfig = cur.visualConfig.copy(horizontalOffsetFraction = v).clamped())
                                }
                            }
                        )
                        LyricsCompactSlider(
                            label = "Vertical Position",
                            valueLabel = "${(visual.verticalPositionFraction * 100).toInt()}%",
                            value = visual.verticalPositionFraction,
                            valueRange = -0.15f..0.15f,
                            accentColor = effectiveAccent,
                            colors = colors,
                            testTag = "settings_lyrics_pos_y_slider",
                            onValueChange = { v ->
                                onUpdateAppearance { cur ->
                                    cur.copy(visualConfig = cur.visualConfig.copy(verticalPositionFraction = v).clamped())
                                }
                            }
                        )
                    }
                }

                item { Spacer(modifier = Modifier.height(20.dp)) }
            }
        }
    }
}
