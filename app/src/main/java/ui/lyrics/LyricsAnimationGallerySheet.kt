package ui.lyrics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.lyrics.LyricsAnimationCategory
import domain.lyrics.LyricsAnimationMath
import domain.lyrics.LyricsAnimationStyle
import domain.lyrics.LyricsAppearanceConfig
import domain.lyrics.LyricsBackgroundMode
import domain.lyrics.LyricsFontPairId
import domain.lyrics.LyricsRevealEffects
import domain.lyrics.LyricsTextAlignMode
import domain.lyrics.LyricsVisualConfig
import domain.lyrics.WordAnimationTransform
import ui.theme.EditorialColors
import java.util.Locale

private val SamplePreviewWords = listOf("Feel", "the", "rhythm", "rise", "tonight")
private const val SamplePreviewLineText = "Feel the rhythm rise tonight"

/**
 * Dedicated "Lyrics Animation" gallery & adaptive controls section embedded inside Lyrics Settings.
 *
 * Features:
 * - Live sample preview decoupled completely from Media3/ExoPlayer playback; frame clock stops on dispose.
 * - All 27 genuinely functional animation styles with category filters.
 * - Preview-before-apply workflow, Disable/Enable toggle, and one-tap Reset to Classic.
 * - Adaptive sliders showing only controls relevant to the selected animation.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LyricsAnimationSection(
    config: LyricsAppearanceConfig,
    dynamicAccentColor: Color,
    colors: EditorialColors,
    onUpdateVisual: ((LyricsVisualConfig) -> LyricsVisualConfig) -> Unit,
    enableLivePreviewLoop: Boolean = true
) {
    val visual = config.visualConfig
    var selectedCategory by remember { mutableStateOf<LyricsAnimationCategory?>(null) }
    var previewStyle by remember(visual.animationStyle) { mutableStateOf(visual.animationStyle) }
    var previewPair by remember(visual.fontPair) { mutableStateOf(visual.fontPair) }
    val effectiveAccent = if (visual.useCustomWordColors) {
        Color(visual.activeWordColorArgb)
    } else if (config.useDynamicHighlightColor) {
        dynamicAccentColor
    } else {
        Color(config.customHighlightColorArgb)
    }

    val filteredStyles = remember(selectedCategory) {
        if (selectedCategory == null) LyricsAnimationStyle.entries
        else LyricsAnimationStyle.entries.filter { it.category == selectedCategory }
    }

    val effectiveReduceMotion = config.reduceMotion
    var sampleTimeline by remember { mutableFloatStateOf(0.5f) }
    var previewReplayNonce by remember { mutableStateOf(0) }

    // Decoupled live preview clock; stops immediately when sheet closes or motion is disabled
    LaunchedEffect(
        enableLivePreviewLoop,
        visual.animationEnabled,
        previewStyle,
        visual.animationSpeed,
        effectiveReduceMotion,
        previewReplayNonce
    ) {
        if (!enableLivePreviewLoop || !visual.animationEnabled || effectiveReduceMotion) {
            sampleTimeline = 1.45f
            return@LaunchedEffect
        }
        sampleTimeline = if (previewReplayNonce > 0) 0f else sampleTimeline
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dtSec = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    val rate = 1.35f * visual.animationSpeed.coerceIn(
                        LyricsVisualConfig.MIN_ANIM_SPEED,
                        LyricsVisualConfig.MAX_ANIM_SPEED
                    )
                    sampleTimeline = (sampleTimeline + dtSec * rate) % SamplePreviewWords.size.toFloat()
                }
                lastNanos = frameNanos
            }
        }
    }

    val activeWordIdx = sampleTimeline.toInt().coerceIn(0, SamplePreviewWords.lastIndex)
    val wordProgress = (sampleTimeline - activeWordIdx).coerceIn(0f, 1f)
    val hasPendingApply = previewStyle != visual.animationStyle || !visual.animationEnabled

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lyrics_animation_section")
    ) {
        // Section header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = effectiveAccent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "LYRICS ANIMATION",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                    letterSpacing = 1.15.sp,
                    color = effectiveAccent
                )
            }
            Text(
                text = "${LyricsAnimationStyle.entries.size} Styles · Live Preview",
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.sp,
                color = colors.textMuted
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Live preview stage (decoupled from actual music playback)
        AnimatedLyricsSamplePreview(
            style = previewStyle,
            fontPair = if (visual.useFontPair) previewPair else null,
            activeWordIndex = activeWordIdx,
            wordProgress = wordProgress,
            visual = visual,
            reduceMotion = effectiveReduceMotion,
            accentColor = effectiveAccent,
            dynamicAccentColor = dynamicAccentColor,
            colors = colors
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Display Style: optional combined Focus Word + Single-Line, Single-Line, & Focused Word toggles (all default OFF)
        val hasSingleModeActive = visual.focusWordSingleLineEnabled ||
            visual.singleLineAnimatedLyricsEnabled ||
            visual.focusedWordAnimationEnabled
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (hasSingleModeActive) effectiveAccent.copy(alpha = 0.12f) else colors.surfaceElevated,
            border = BorderStroke(1.dp, if (hasSingleModeActive) effectiveAccent.copy(alpha = 0.5f) else colors.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("lyrics_display_mode_card")
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                Text(
                    text = "DISPLAY STYLE",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    letterSpacing = 1.0.sp,
                    color = colors.textMuted
                )
                LyricsCompactToggle(
                    title = "Focus Word + Single-Line Animation",
                    subtitle = "Display and animate only the currently active word. Automatically fall back to single-line lyrics when word synchronization is unavailable.",
                    checked = visual.focusWordSingleLineEnabled,
                    accentColor = effectiveAccent,
                    colors = colors,
                    testTag = "lyrics_focus_word_single_line_switch",
                    onCheckedChange = { enabled ->
                        onUpdateVisual {
                            it.copy(
                                focusWordSingleLineEnabled = enabled,
                                singleLineAnimatedLyricsEnabled = if (enabled) false else it.singleLineAnimatedLyricsEnabled,
                                focusedWordAnimationEnabled = if (enabled) false else it.focusedWordAnimationEnabled
                            )
                        }
                    }
                )
                LyricsCompactToggle(
                    title = "Single-Line Animated Lyrics",
                    subtitle = "Display only the currently active lyric line with smooth transitions.",
                    checked = visual.singleLineAnimatedLyricsEnabled,
                    accentColor = effectiveAccent,
                    colors = colors,
                    testTag = "lyrics_single_line_switch",
                    onCheckedChange = { enabled ->
                        onUpdateVisual {
                            it.copy(
                                singleLineAnimatedLyricsEnabled = enabled,
                                focusedWordAnimationEnabled = if (enabled) false else it.focusedWordAnimationEnabled,
                                focusWordSingleLineEnabled = if (enabled) false else it.focusWordSingleLineEnabled
                            )
                        }
                    }
                )
                LyricsCompactToggle(
                    title = "Focused Word Animation",
                    subtitle = "Show only the currently sung word with animation instead of displaying the complete lyrics.",
                    checked = visual.focusedWordAnimationEnabled,
                    accentColor = effectiveAccent,
                    colors = colors,
                    testTag = "lyrics_focused_word_switch",
                    onCheckedChange = { enabled ->
                        onUpdateVisual {
                            it.copy(
                                focusedWordAnimationEnabled = enabled,
                                singleLineAnimatedLyricsEnabled = if (enabled) false else it.singleLineAnimatedLyricsEnabled,
                                focusWordSingleLineEnabled = if (enabled) false else it.focusWordSingleLineEnabled
                            )
                        }
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Balanced 2-row action bar so Preview, Apply, Disable, and Classic never crowd on narrow phones
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { previewReplayNonce++ },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, effectiveAccent.copy(alpha = 0.45f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("lyrics_anim_preview_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = effectiveAccent
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Preview",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp,
                        color = effectiveAccent,
                        maxLines = 1
                    )
                }

                Button(
                    onClick = {
                        onUpdateVisual {
                            it.copy(
                                animationEnabled = true,
                                animationStyle = previewStyle
                            )
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (hasPendingApply) effectiveAccent else colors.surfaceElevated,
                        contentColor = if (hasPendingApply) Color(0xFF101014) else colors.textPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1.2f)
                        .heightIn(min = 48.dp)
                        .testTag("lyrics_anim_apply_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (previewStyle == visual.animationStyle && visual.animationEnabled) "Applied" else "Apply",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        maxLines = 1
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        onUpdateVisual { it.copy(animationEnabled = !it.animationEnabled) }
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, colors.cardBorder),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("lyrics_anim_toggle_enabled")
                ) {
                    Icon(
                        imageVector = if (visual.animationEnabled) Icons.Rounded.VisibilityOff else Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = colors.textPrimary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (visual.animationEnabled) "Disable" else "Enable",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = colors.textPrimary,
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = {
                        previewStyle = LyricsAnimationStyle.CLASSIC
                        onUpdateVisual {
                            it.copy(
                                animationEnabled = true,
                                animationStyle = LyricsAnimationStyle.CLASSIC
                            )
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, colors.cardBorder),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("lyrics_anim_reset_classic")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = colors.textPrimary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Classic",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = colors.textPrimary,
                        maxLines = 1
                    )
                }
            }
        }

        if (previewStyle != visual.animationStyle) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Previewing ${previewStyle.displayName} — tap Apply to use with live lyrics",
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.5.sp,
                color = effectiveAccent,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Category filter chips
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(end = 8.dp)
        ) {
            item {
                FilterPillChip(
                    label = "All (${LyricsAnimationStyle.entries.size})",
                    selected = selectedCategory == null,
                    accentColor = effectiveAccent,
                    colors = colors,
                    testTag = "lyrics_anim_filter_all",
                    onClick = { selectedCategory = null }
                )
            }
            items(
                items = LyricsAnimationCategory.entries,
                key = { it.name }
            ) { category ->
                FilterPillChip(
                    label = category.displayName,
                    selected = selectedCategory == category,
                    accentColor = effectiveAccent,
                    colors = colors,
                    testTag = "lyrics_anim_filter_${category.name.lowercase()}",
                    onClick = { selectedCategory = category }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Complete gallery of all animations (3-column Row grid — zero FlowRow multi-pass overhead)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("lyrics_anim_gallery"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            filteredStyles.chunked(3).forEach { rowStyles ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowStyles.forEach { style ->
                        val isPreviewed = previewStyle == style
                        val isApplied = visual.animationStyle == style && visual.animationEnabled
                        AnimationGalleryCard(
                            style = style,
                            isPreviewed = isPreviewed,
                            isApplied = isApplied,
                            // Only the currently previewed card animates continuously; others display their static signature
                            phase = if (isPreviewed) sampleTimeline else 1.45f,
                            visual = visual,
                            reduceMotion = effectiveReduceMotion || !visual.animationEnabled,
                            accentColor = effectiveAccent,
                            colors = colors,
                            modifier = Modifier.weight(1f),
                            onClick = { previewStyle = style }
                        )
                    }
                    repeat(3 - rowStyles.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Adaptive animation controls: show ONLY sliders relevant to the selected style
        if (visual.animationEnabled && previewStyle != LyricsAnimationStyle.CLASSIC) {
            Text(
                text = "ANIMATION CONTROLS · ${previewStyle.displayName.uppercase(Locale.US)}",
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 10.5.sp,
                letterSpacing = 1.0.sp,
                color = colors.textMuted
            )
            Spacer(modifier = Modifier.height(6.dp))

            LyricsCompactSlider(
                label = "Animation Speed",
                valueLabel = String.format(Locale.US, "%.1fx", visual.animationSpeed),
                value = visual.animationSpeed,
                valueRange = LyricsVisualConfig.MIN_ANIM_SPEED..LyricsVisualConfig.MAX_ANIM_SPEED,
                accentColor = effectiveAccent,
                colors = colors,
                testTag = "lyrics_anim_speed_slider",
                onValueChange = { v -> onUpdateVisual { it.copy(animationSpeed = v) } }
            )

            LyricsCompactSlider(
                label = "Animation Intensity",
                valueLabel = "${(visual.animationIntensity * 100).toInt()}%",
                value = visual.animationIntensity,
                valueRange = 0f..1f,
                accentColor = effectiveAccent,
                colors = colors,
                testTag = "lyrics_anim_intensity_slider",
                onValueChange = { v -> onUpdateVisual { it.copy(animationIntensity = v) } }
            )

            LyricsCompactSlider(
                label = "Transition Smoothness",
                valueLabel = "${(visual.transitionSmoothness * 100).toInt()}%",
                value = visual.transitionSmoothness,
                valueRange = 0f..1f,
                accentColor = effectiveAccent,
                colors = colors,
                testTag = "lyrics_anim_smoothness_slider",
                onValueChange = { v -> onUpdateVisual { it.copy(transitionSmoothness = v) } }
            )

            if (previewStyle.usesMovementDistance) {
                LyricsCompactSlider(
                    label = "Movement Distance",
                    valueLabel = "${(visual.movementDistance * 100).toInt()}%",
                    value = visual.movementDistance,
                    valueRange = 0f..1f,
                    accentColor = effectiveAccent,
                    colors = colors,
                    testTag = "lyrics_anim_movement_slider",
                    onValueChange = { v -> onUpdateVisual { it.copy(movementDistance = v) } }
                )
            }

            if (previewStyle.usesPerspectiveDepth) {
                LyricsCompactSlider(
                    label = "Perspective Depth",
                    valueLabel = "${(visual.perspectiveDepth * 100).toInt()}%",
                    value = visual.perspectiveDepth,
                    valueRange = 0f..1f,
                    accentColor = effectiveAccent,
                    colors = colors,
                    testTag = "lyrics_anim_depth_slider",
                    onValueChange = { v -> onUpdateVisual { it.copy(perspectiveDepth = v) } }
                )
            }

            if (previewStyle.usesScaleIntensity) {
                LyricsCompactSlider(
                    label = "Scale Intensity",
                    valueLabel = "${(visual.scaleIntensity * 100).toInt()}%",
                    value = visual.scaleIntensity,
                    valueRange = 0f..1f,
                    accentColor = effectiveAccent,
                    colors = colors,
                    testTag = "lyrics_anim_scale_slider",
                    onValueChange = { v -> onUpdateVisual { it.copy(scaleIntensity = v) } }
                )
            }

            if (previewStyle.usesParticleDensity) {
                LyricsCompactSlider(
                    label = "Particle Density",
                    valueLabel = "${(visual.particleDensity * 100).toInt()}%",
                    value = visual.particleDensity,
                    valueRange = 0f..1f,
                    accentColor = effectiveAccent,
                    colors = colors,
                    testTag = "lyrics_anim_particle_slider",
                    onValueChange = { v -> onUpdateVisual { it.copy(particleDensity = v) } }
                )
            }

            if (previewStyle.usesGlowIntensity || visual.glowEnabled) {
                LyricsCompactSlider(
                    label = "Glow Intensity",
                    valueLabel = "${(visual.glowIntensity * 100).toInt()}%",
                    value = visual.glowIntensity,
                    valueRange = 0f..1f,
                    accentColor = effectiveAccent,
                    colors = colors,
                    testTag = "lyrics_anim_glow_slider",
                    onValueChange = { v -> onUpdateVisual { it.copy(glowIntensity = v) } }
                )
            }

            LyricsCompactSlider(
                label = "Background Visual Intensity",
                valueLabel = "${(visual.backgroundVisualIntensity * 100).toInt()}%",
                value = visual.backgroundVisualIntensity,
                valueRange = 0f..1f,
                accentColor = effectiveAccent,
                colors = colors,
                testTag = "lyrics_anim_bg_intensity_slider",
                onValueChange = { v -> onUpdateVisual { it.copy(backgroundVisualIntensity = v) } }
            )

            if (previewStyle.supportsEmoji) {
                Spacer(modifier = Modifier.height(6.dp))
                LyricsCompactToggle(
                    title = "Emoji Decorations",
                    subtitle = "Subtle mood emojis floating beside active words (never edits lyric text)",
                    checked = visual.emojiEnabled,
                    accentColor = effectiveAccent,
                    colors = colors,
                    testTag = "lyrics_emoji_enabled_switch",
                    onCheckedChange = { enabled -> onUpdateVisual { it.copy(emojiEnabled = enabled) } }
                )
                if (visual.emojiEnabled) {
                    LyricsCompactSlider(
                        label = "Emoji Density",
                        valueLabel = "${(visual.emojiDensity * 100).toInt()}%",
                        value = visual.emojiDensity,
                        valueRange = 0.1f..1f,
                        accentColor = effectiveAccent,
                        colors = colors,
                        testTag = "lyrics_emoji_density_slider",
                        onValueChange = { v -> onUpdateVisual { it.copy(emojiDensity = v) } }
                    )
                    LyricsCompactSlider(
                        label = "Emoji Size",
                        valueLabel = String.format(Locale.US, "%.1fx", visual.emojiSizeMultiplier),
                        value = visual.emojiSizeMultiplier,
                        valueRange = 0.6f..1.6f,
                        accentColor = effectiveAccent,
                        colors = colors,
                        testTag = "lyrics_emoji_size_slider",
                        onValueChange = { v -> onUpdateVisual { it.copy(emojiSizeMultiplier = v) } }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnimatedLyricsSamplePreview(
    style: LyricsAnimationStyle,
    fontPair: LyricsFontPairId?,
    activeWordIndex: Int,
    wordProgress: Float,
    visual: LyricsVisualConfig,
    reduceMotion: Boolean,
    accentColor: Color,
    dynamicAccentColor: Color,
    colors: EditorialColors
) {
    val resolvedPair = remember(fontPair) { fontPair?.resolve() }
    val bgBrush = remember(visual.backgroundMode, visual.backgroundColorArgb, visual.backgroundSecondaryColorArgb, dynamicAccentColor, visual.backgroundVisualIntensity, visual.backgroundTransparency) {
        val alphaScale = (1f - visual.backgroundTransparency * 0.6f).coerceIn(0.35f, 1f)
        when (visual.backgroundMode) {
            LyricsBackgroundMode.ALBUM_ART -> Brush.linearGradient(
                listOf(
                    dynamicAccentColor.copy(alpha = (0.34f * visual.backgroundVisualIntensity + 0.18f) * alphaScale),
                    Color(0xFF0E121B).copy(alpha = alphaScale)
                )
            )
            LyricsBackgroundMode.SOLID_COLOR -> Brush.verticalGradient(
                listOf(
                    Color(visual.backgroundColorArgb).copy(alpha = alphaScale),
                    Color(visual.backgroundColorArgb).copy(alpha = alphaScale)
                )
            )
            LyricsBackgroundMode.GRADIENT -> Brush.linearGradient(
                listOf(
                    Color(visual.backgroundColorArgb).copy(alpha = alphaScale),
                    Color(visual.backgroundSecondaryColorArgb).copy(alpha = alphaScale)
                )
            )
        }
    }

    val particles = if (visual.animationEnabled && !reduceMotion && style != LyricsAnimationStyle.CLASSIC) {
        LyricsAnimationMath.computeEffectParticles(
            style = style,
            activeWordIndex = activeWordIndex,
            wordCount = SamplePreviewWords.size,
            wordProgress = wordProgress,
            config = visual,
            lineText = SamplePreviewLineText,
            reduceMotion = reduceMotion
        )
    } else emptyList()

    val completedColor = if (visual.useCustomWordColors) Color(visual.completedWordColorArgb) else accentColor
    val upcomingColor = if (visual.useCustomWordColors) Color(visual.upcomingWordColorArgb) else Color.White.copy(alpha = 0.50f)
    val activeBase = if (visual.useCustomWordColors) Color(visual.activeWordColorArgb) else accentColor
    val activeShadow = buildWordShadow(visual, isActive = true, effectiveGlowIntensity = visual.glowIntensity)
    val inactiveShadow = buildWordShadow(visual, isActive = false, effectiveGlowIntensity = visual.glowIntensity)

    val alignment = when (visual.textAlignment) {
        LyricsTextAlignMode.START -> Alignment.Start
        LyricsTextAlignMode.CENTER -> Alignment.CenterHorizontally
        LyricsTextAlignMode.END -> Alignment.End
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lyrics_anim_live_preview")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(bgBrush)
                .padding(horizontal = 16.dp, vertical = 18.dp)
        ) {
            if (particles.isNotEmpty()) {
                LyricsWordParticleOverlay(
                    particles = particles,
                    accentColor = activeBase,
                    secondaryColor = Color(visual.gradientEndArgb),
                    modifier = Modifier.matchParentSize()
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = alignment
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = style.displayName.uppercase(Locale.US),
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        letterSpacing = 1.1.sp,
                        color = accentColor
                    )
                    val badge = when {
                        reduceMotion -> "REDUCE MOTION"
                        !visual.animationEnabled -> "DISABLED"
                        style == LyricsAnimationStyle.CLASSIC -> "CLASSIC"
                        else -> "LIVE PREVIEW"
                    }
                    Text(
                        text = badge,
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 9.5.sp,
                        color = Color.White.copy(alpha = 0.65f)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                val lineProgress = ((activeWordIndex + wordProgress) / SamplePreviewWords.size.toFloat()).coerceIn(0f, 1f)
                val previewVisual = remember(visual, style) { visual.copy(animationStyle = style) }
                val previewGlow = LyricsRevealEffects.computeEffectiveGlowIntensity(
                    style = style,
                    progress = lineProgress,
                    intensity = visual.animationIntensity,
                    baseGlow = visual.glowIntensity,
                    reduceMotion = reduceMotion
                )
                val previewBlurDp = if (visual.animationEnabled && !reduceMotion) {
                    LyricsRevealEffects.computeBlurRadiusDp(
                        style = style,
                        progress = wordProgress,
                        intensity = visual.animationIntensity,
                        reduceMotion = reduceMotion
                    )
                } else 0f
                val previewActiveShadow = buildWordShadow(
                    visual = previewVisual,
                    isActive = true,
                    effectiveGlowIntensity = previewGlow,
                    fallbackGlowColor = activeBase
                )

                if (visual.focusedWordAnimationEnabled || visual.focusWordSingleLineEnabled) {
                    val focusedIdx = activeWordIndex.coerceIn(0, SamplePreviewWords.lastIndex)
                    val rawFocusedWord = SamplePreviewWords[focusedIdx]
                    val focusedWordText = if (visual.animationEnabled && !reduceMotion && LyricsRevealEffects.isTypingStyle(style)) {
                        LyricsRevealEffects.computeRevealedText(
                            text = rawFocusedWord,
                            style = style,
                            progress = wordProgress,
                            speed = visual.animationSpeed,
                            reduceMotion = reduceMotion
                        )
                    } else rawFocusedWord
                    val transform = if (visual.animationEnabled && !reduceMotion && style != LyricsAnimationStyle.CLASSIC) {
                        LyricsAnimationMath.computeWordTransform(
                            style = style,
                            wordIndex = focusedIdx,
                            wordCount = SamplePreviewWords.size,
                            activeWordIndex = focusedIdx,
                            wordProgress = wordProgress,
                            config = previewVisual,
                            reduceMotion = reduceMotion
                        )
                    } else WordAnimationTransform.IDENTITY

                    val focusedSizeSp = (30f * visual.activeWordSizeMultiplier.coerceIn(0.9f, 1.3f)).coerceIn(26f, 44f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp),
                        contentAlignment = when (visual.textAlignment) {
                            LyricsTextAlignMode.START -> Alignment.CenterStart
                            LyricsTextAlignMode.CENTER -> Alignment.Center
                            LyricsTextAlignMode.END -> Alignment.CenterEnd
                        }
                    ) {
                        Text(
                            text = focusedWordText,
                            style = TextStyle(
                                fontFamily = resolvedPair?.activeFamily ?: OutfitFontFamily,
                                fontSize = focusedSizeSp.sp,
                                fontWeight = visual.activeWordWeight.toComposeFontWeight(),
                                fontStyle = if (visual.italicActiveWord || resolvedPair?.italicActiveDefault == true) FontStyle.Italic else FontStyle.Normal,
                                letterSpacing = (visual.letterSpacingSp * 0.5f).sp,
                                shadow = previewActiveShadow,
                                brush = buildWordBrush(previewVisual, wordProgress, activeBase, upcomingColor)
                            ),
                            modifier = Modifier
                                .graphicsLayer {
                                    translationX = transform.translationX * 0.75f
                                    translationY = transform.translationY * 0.75f
                                    scaleX = transform.scaleX
                                    scaleY = transform.scaleY
                                    rotationX = transform.rotationX
                                    rotationY = transform.rotationY
                                    rotationZ = transform.rotationZ
                                    alpha = transform.alphaMultiplier
                                    cameraDistance = transform.cameraDistanceFactor * density
                                    transformOrigin = TransformOrigin(0.5f, 0.55f)
                                }
                                .lyricsBlurIfSupported(previewBlurDp)
                                .testTag("lyrics_preview_focused_word")
                        )
                    }
                } else if (visual.animationEnabled && !reduceMotion &&
                    (LyricsRevealEffects.isTypingStyle(style) || LyricsRevealEffects.isStaggerStyle(style))
                ) {
                    val sampleLine = if (LyricsRevealEffects.isTypingStyle(style)) {
                        LyricsRevealEffects.computeRevealedText(
                            text = SamplePreviewLineText,
                            style = style,
                            progress = lineProgress,
                            speed = visual.animationSpeed,
                            reduceMotion = reduceMotion
                        )
                    } else SamplePreviewLineText
                    val lineTransform = LyricsAnimationMath.computeWordTransform(
                        style = style,
                        wordIndex = 0,
                        wordCount = 1,
                        activeWordIndex = 0,
                        wordProgress = lineProgress,
                        config = previewVisual,
                        reduceMotion = reduceMotion
                    )
                    val lineStyle = if (LyricsRevealEffects.isLightBrushStyle(style)) {
                        TextStyle(
                            fontFamily = resolvedPair?.activeFamily ?: OutfitFontFamily,
                            fontSize = 19.sp,
                            fontWeight = visual.activeWordWeight.toComposeFontWeight(),
                            fontStyle = if (visual.italicActiveWord || resolvedPair?.italicActiveDefault == true) FontStyle.Italic else FontStyle.Normal,
                            letterSpacing = (visual.letterSpacingSp * 0.5f).sp,
                            shadow = previewActiveShadow,
                            brush = buildWordBrush(previewVisual, lineProgress, activeBase, upcomingColor)
                        )
                    } else {
                        TextStyle(
                            fontFamily = resolvedPair?.activeFamily ?: OutfitFontFamily,
                            fontSize = 19.sp,
                            fontWeight = visual.activeWordWeight.toComposeFontWeight(),
                            fontStyle = if (visual.italicActiveWord || resolvedPair?.italicActiveDefault == true) FontStyle.Italic else FontStyle.Normal,
                            letterSpacing = (visual.letterSpacingSp * 0.5f).sp,
                            shadow = previewActiveShadow,
                            color = activeBase
                        )
                    }
                    if (LyricsRevealEffects.isStaggerStyle(style)) {
                        Text(
                            text = buildStaggeredAnnotatedText(sampleLine, style, lineProgress, visual.animationSpeed, activeBase),
                            style = lineStyle.copy(brush = null),
                            modifier = Modifier.graphicsLayer {
                                translationX = lineTransform.translationX * 0.55f
                                translationY = lineTransform.translationY * 0.55f
                                scaleX = lineTransform.scaleX
                                scaleY = lineTransform.scaleY
                                alpha = lineTransform.alphaMultiplier
                            }
                        )
                    } else {
                        Text(
                            text = sampleLine,
                            style = lineStyle,
                            modifier = Modifier.graphicsLayer {
                                translationX = lineTransform.translationX * 0.55f
                                translationY = lineTransform.translationY * 0.55f
                                scaleX = lineTransform.scaleX
                                scaleY = lineTransform.scaleY
                                alpha = lineTransform.alphaMultiplier
                            }
                        )
                    }
                } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(
                        space = (4f + visual.activeWordSpacingDp * 0.5f).dp,
                        alignment = alignment
                    ),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    SamplePreviewWords.forEachIndexed { idx, word ->
                        val isDone = idx < activeWordIndex
                        val isActive = idx == activeWordIndex
                        val transform = if (visual.animationEnabled && !reduceMotion && style != LyricsAnimationStyle.CLASSIC) {
                            LyricsAnimationMath.computeWordTransform(
                                style = style,
                                wordIndex = idx,
                                wordCount = SamplePreviewWords.size,
                                activeWordIndex = activeWordIndex,
                                wordProgress = wordProgress,
                                config = previewVisual,
                                reduceMotion = reduceMotion
                            )
                        } else WordAnimationTransform.IDENTITY

                        val wordSizeSp = 19f * when {
                            isActive -> visual.activeWordSizeMultiplier.coerceIn(0.9f, 1.25f)
                            isDone -> visual.completedWordSizeMultiplier.coerceIn(0.85f, 1.15f)
                            else -> visual.upcomingWordSizeMultiplier.coerceIn(0.8f, 1.1f)
                        }
                        val wordStyle = if (isActive) {
                            TextStyle(
                                fontFamily = resolvedPair?.activeFamily ?: OutfitFontFamily,
                                fontSize = wordSizeSp.sp,
                                fontWeight = visual.activeWordWeight.toComposeFontWeight(),
                                fontStyle = if (visual.italicActiveWord || resolvedPair?.italicActiveDefault == true) FontStyle.Italic else FontStyle.Normal,
                                letterSpacing = (visual.letterSpacingSp * 0.5f).sp,
                                shadow = previewActiveShadow,
                                brush = buildWordBrush(previewVisual, wordProgress, activeBase, upcomingColor)
                            )
                        } else {
                            TextStyle(
                                fontFamily = if (isDone) resolvedPair?.completedFamily ?: PlusJakartaFontFamily else resolvedPair?.upcomingFamily ?: PlusJakartaFontFamily,
                                fontSize = wordSizeSp.sp,
                                fontWeight = if (isDone) FontWeight.Bold else FontWeight.Medium,
                                letterSpacing = (visual.letterSpacingSp * 0.5f).sp,
                                shadow = inactiveShadow,
                                color = if (isDone) completedColor else upcomingColor
                            )
                        }

                        Text(
                            text = word,
                            style = wordStyle,
                            modifier = Modifier
                                .graphicsLayer {
                                    translationX = transform.translationX * 0.55f
                                    translationY = transform.translationY * 0.55f
                                    scaleX = transform.scaleX
                                    scaleY = transform.scaleY
                                    rotationX = transform.rotationX
                                    rotationY = transform.rotationY
                                    rotationZ = transform.rotationZ
                                    alpha = transform.alphaMultiplier
                                    cameraDistance = transform.cameraDistanceFactor * density
                                    transformOrigin = TransformOrigin(0.5f, 0.65f)
                                }
                                .then(if (isActive) Modifier.lyricsBlurIfSupported(previewBlurDp) else Modifier)
                        )
                    }
                }
                }
            }
        }
    }
}

@Composable
private fun AnimationGalleryCard(
    style: LyricsAnimationStyle,
    isPreviewed: Boolean,
    isApplied: Boolean,
    phase: Float,
    visual: LyricsVisualConfig,
    reduceMotion: Boolean,
    accentColor: Color,
    colors: EditorialColors,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val activeIdx = phase.toInt().coerceIn(0, 2)
    val wordProg = (phase - activeIdx).coerceIn(0f, 1f)
    val previewDots = remember(style, isPreviewed, activeIdx, wordProg, reduceMotion) {
        List(3) { i ->
            LyricsAnimationMath.computeWordTransform(
                style = style,
                wordIndex = i,
                wordCount = 3,
                activeWordIndex = activeIdx,
                wordProgress = wordProg,
                config = visual,
                reduceMotion = reduceMotion
            )
        }
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = when {
            isPreviewed -> accentColor.copy(alpha = 0.18f)
            else -> colors.surfaceElevated
        },
        border = BorderStroke(
            width = if (isPreviewed) 1.5.dp else 1.dp,
            color = when {
                isPreviewed -> accentColor
                isApplied -> accentColor.copy(alpha = 0.55f)
                else -> colors.cardBorder
            }
        ),
        modifier = modifier
            .heightIn(min = 66.dp)
            .testTag("lyrics_anim_${style.name.lowercase()}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // Miniature live-animated word-beat dots reflecting this exact style's motion signature
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.height(18.dp)
            ) {
                previewDots.forEachIndexed { i, t ->
                    val dotColor = if (i == activeIdx) accentColor else colors.textMuted.copy(alpha = 0.55f)
                    Box(
                        modifier = Modifier
                            .size(if (i == activeIdx) 7.dp else 5.dp)
                            .graphicsLayer {
                                translationX = t.translationX * 0.18f
                                translationY = t.translationY * 0.22f
                                scaleX = t.scaleX.coerceIn(0.75f, 1.35f)
                                scaleY = t.scaleY.coerceIn(0.75f, 1.35f)
                                rotationZ = t.rotationZ
                                alpha = t.alphaMultiplier
                            }
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                }
            }

            Text(
                text = style.displayName,
                fontFamily = OutfitFontFamily,
                fontWeight = if (isPreviewed || isApplied) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = 11.sp,
                color = if (isPreviewed) accentColor else colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (isApplied) {
                Text(
                    text = "Active",
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.sp,
                    color = accentColor,
                    maxLines = 1
                )
            } else {
                Text(
                    text = style.category.displayName,
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 9.sp,
                    color = colors.textMuted,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
internal fun FilterPillChip(
    label: String,
    selected: Boolean,
    accentColor: Color,
    colors: EditorialColors,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) accentColor else colors.surfaceElevated,
        border = BorderStroke(1.dp, if (selected) accentColor else colors.cardBorder),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(testTag)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = if (selected) Color(0xFF101014) else colors.textPrimary,
                maxLines = 1
            )
        }
    }
}

@Composable
fun LyricsCompactSlider(
    label: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    accentColor: Color,
    colors: EditorialColors,
    testTag: String,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
                color = colors.textPrimary
            )
            Text(
                text = valueLabel,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = accentColor
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = colors.cardBorder
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
        )
    }
}

@Composable
internal fun LyricsCompactToggle(
    title: String,
    subtitle: String,
    checked: Boolean,
    accentColor: Color,
    colors: EditorialColors,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = colors.textPrimary
            )
            Text(
                text = subtitle,
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.sp,
                color = colors.textSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF101014),
                checkedTrackColor = accentColor
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}
