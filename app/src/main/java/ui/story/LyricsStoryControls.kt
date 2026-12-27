package ui.story

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.lyrics.LyricsAnimationCategory
import domain.lyrics.LyricsAnimationStyle
import domain.lyrics.LyricsFontPairId
import domain.lyrics.LyricsFontWeightOption
import domain.lyrics.LyricsGradientDirection
import domain.lyrics.LyricsGradientMode
import domain.lyrics.LyricsTextAlignMode
import domain.lyrics.LyricsWordCapitalization
import data.lyrics.LyricsCustomFontManager
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import domain.story.StoryAspectRatio
import domain.story.StoryBackgroundMode
import domain.story.StoryEncoderCapabilities
import domain.story.StoryProject
import domain.story.StoryResolution
import domain.story.StoryTrimRange
import domain.story.StoryVisualPreset
import domain.story.formatStoryClock
import domain.story.formatStoryFileSize
import ui.lyrics.LyricsCompactSlider
import ui.theme.EditorialColors
import java.util.Locale

enum class StoryStudioTab(val label: String) {
    FORMAT("Format"),
    BACKGROUND("Backdrop"),
    ANIMATION("Animate"),
    STYLE("Style")
}

private val StoryColorSwatches = listOf(
    0xFFFFD54FL, 0xFFFFFFFFL, 0xFFFF6B9DL, 0xFF4DD0E1L,
    0xFFA78BFAL, 0xFF69F0AEL, 0xFFFFAB40L, 0xFF90CAF9L
)

@Composable
fun StoryFormatControls(
    project: StoryProject,
    capabilities: StoryEncoderCapabilities,
    accentColor: Color,
    colors: EditorialColors,
    onUpdateProject: ((StoryProject) -> StoryProject) -> Unit,
    onSeekPreview: (Long) -> Unit
) {
    val actualFps = capabilities.resolveOutputFps(project.resolution, project.prefer60Fps)
    val estSize = project.estimatedFileSizeBytes(actualFps)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionLabel("FORMAT & ASPECT RATIO", accentColor)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StoryAspectRatio.entries.forEach { ratio ->
                val selected = project.aspectRatio == ratio
                ChoiceChipButton(
                    title = ratio.displayName,
                    subtitle = "${ratio.label} • ${ratio.platformHint}",
                    selected = selected,
                    accentColor = accentColor,
                    colors = colors,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("story_ratio_${ratio.name.lowercase()}"),
                    onClick = { onUpdateProject { it.copy(aspectRatio = ratio) } }
                )
            }
        }

        SectionLabel("RESOLUTION & FRAME RATE", accentColor)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StoryResolution.entries.forEach { res ->
                val selected = project.resolution == res
                ChoiceChipButton(
                    title = res.displayName,
                    subtitle = res.dimensionsLabel(project.aspectRatio),
                    selected = selected,
                    accentColor = accentColor,
                    colors = colors,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("story_res_${res.name.lowercase()}"),
                    onClick = { onUpdateProject { it.copy(resolution = res) } }
                )
            }
        }
        CompactSwitchRow(
            title = "Target 60 FPS Export",
            subtitle = if (capabilities.supports60Fps(project.resolution)) {
                "Hardware encoder supports ${project.resolution.displayName} @ 60 FPS."
            } else {
                "60 FPS unavailable for ${project.resolution.displayName} on this device — will honestly export at 30 FPS."
            },
            checked = project.prefer60Fps,
            accentColor = accentColor,
            colors = colors,
            testTag = "story_prefer_60fps_switch",
            onCheckedChange = { enabled -> onUpdateProject { it.copy(prefer60Fps = enabled) } }
        )

        if (capabilities.isLowMemoryDevice) {
            Text(
                text = "Low-memory device detected: 720p is recommended for smoothest export.",
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.sp,
                color = colors.textSecondary
            )
        }

        SectionLabel("TRIM SEGMENT (MAX 60S)", accentColor)
        val trackMax = project.trackDurationMs.coerceAtLeast(StoryTrimRange.MIN_DURATION_MS).toFloat()
        RangeSlider(
            value = project.trimRange.startMs.toFloat()..project.trimRange.endMs.toFloat(),
            valueRange = 0f..trackMax,
            onValueChange = { range ->
                val rawStart = range.start.toLong()
                val rawEnd = range.endInclusive.toLong()
                val clampedEnd = rawEnd.coerceAtMost(rawStart + StoryTrimRange.MAX_DURATION_MS)
                val next = StoryTrimRange(rawStart, clampedEnd, project.trackDurationMs).normalized()
                onUpdateProject { it.copy(trimRange = next) }
                onSeekPreview(0L)
            },
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = colors.cardBorder
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("story_trim_range_slider")
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = "Start: ${formatStoryClock(project.trimRange.startMs)}",
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.5.sp,
                color = colors.textPrimary
            )
            Text(
                text = "Clip: ${project.trimRange.durationMs / 1000L}s / 60s",
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                color = accentColor,
                modifier = Modifier.testTag("story_trim_duration_label")
            )
            Text(
                text = "End: ${formatStoryClock(project.trimRange.endMs)}",
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.5.sp,
                color = colors.textPrimary
            )
        }

        SectionLabel("AUDIO & OUTPUT ESTIMATE", accentColor)
        CompactSwitchRow(
            title = "Include Song Audio",
            subtitle = project.audioAvailability.detail,
            checked = project.effectiveIncludeAudio,
            enabled = project.audioAvailability.canExportAudio,
            accentColor = accentColor,
            colors = colors,
            testTag = "story_include_audio_switch",
            onCheckedChange = { enabled -> onUpdateProject { it.copy(includeAudio = enabled) } }
        )
        Text(
            text = "Estimated size: ${formatStoryFileSize(estSize)} • Output: $actualFps FPS MP4",
            fontFamily = PlusJakartaFontFamily,
            fontSize = 11.5.sp,
            color = colors.textSecondary,
            modifier = Modifier.testTag("story_estimated_size_label")
        )
    }
}

@Composable
fun StoryBackgroundControls(
    project: StoryProject,
    capabilities: StoryEncoderCapabilities,
    accentColor: Color,
    colors: EditorialColors,
    onPickCustomImage: () -> Unit,
    onUpdateProject: ((StoryProject) -> StoryProject) -> Unit
) {
    val bg = project.background
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("BACKGROUND MODE", accentColor)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StoryBackgroundMode.entries.forEach { mode ->
                ChoiceChipButton(
                    title = mode.displayName,
                    subtitle = if (mode == StoryBackgroundMode.TRANSPARENT && !capabilities.supportsVp9AlphaMuxing) "Limited" else "",
                    selected = bg.mode == mode,
                    accentColor = accentColor,
                    colors = colors,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("story_bg_${mode.name.lowercase()}"),
                    onClick = { onUpdateProject { it.copy(background = it.background.copy(mode = mode)) } }
                )
            }
        }

        if (bg.mode == StoryBackgroundMode.CUSTOM_IMAGE) {
            OutlinedButton(
                onClick = onPickCustomImage,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.6f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("story_pick_custom_image_button")
            ) {
                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, tint = accentColor, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (bg.customImageUriString.isNullOrBlank()) "Choose Photo (System Picker)" else "Change Custom Photo",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
            }
            Text(
                text = "Selected image stays locally on your device and is never uploaded.",
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.sp,
                color = colors.textSecondary
            )
        }

        if (bg.mode == StoryBackgroundMode.TRANSPARENT) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0x28FF7043),
                border = BorderStroke(1.dp, Color(0x88FF7043)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("story_alpha_limitation_notice")
            ) {
                Text(
                    text = capabilities.vp9AlphaLimitationReason,
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 11.5.sp,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(12.dp)
                )
            }
        } else {
            LyricsCompactSlider("Blur Intensity", "${(bg.blurIntensity * 100).toInt()}%", bg.blurIntensity, 0f..1f, accentColor, colors, "story_bg_blur_slider") { v ->
                onUpdateProject { it.copy(background = it.background.copy(blurIntensity = v).clamped()) }
            }
            LyricsCompactSlider("Image Opacity", "${(bg.imageOpacity * 100).toInt()}%", bg.imageOpacity, 0f..1f, accentColor, colors, "story_bg_opacity_slider") { v ->
                onUpdateProject { it.copy(background = it.background.copy(imageOpacity = v).clamped()) }
            }
            LyricsCompactSlider("Brightness", "${(bg.brightness * 100).toInt()}%", bg.brightness, -0.5f..0.5f, accentColor, colors, "story_bg_brightness_slider") { v ->
                onUpdateProject { it.copy(background = it.background.copy(brightness = v).clamped()) }
            }
            LyricsCompactSlider("Saturation", "${(bg.saturation * 100).toInt()}%", bg.saturation, 0f..2f, accentColor, colors, "story_bg_saturation_slider") { v ->
                onUpdateProject { it.copy(background = it.background.copy(saturation = v).clamped()) }
            }
            LyricsCompactSlider("Crop Zoom", String.format(Locale.US, "%.2fx", bg.zoom), bg.zoom, 1f..2.5f, accentColor, colors, "story_bg_zoom_slider") { v ->
                onUpdateProject { it.copy(background = it.background.copy(zoom = v).clamped()) }
            }
            LyricsCompactSlider("Dark Overlay", "${(bg.darkOverlayOpacity * 100).toInt()}%", bg.darkOverlayOpacity, 0f..0.9f, accentColor, colors, "story_bg_dark_overlay_slider") { v ->
                onUpdateProject { it.copy(background = it.background.copy(darkOverlayOpacity = v).clamped()) }
            }
            LyricsCompactSlider("Gradient Overlay", "${(bg.gradientOverlayOpacity * 100).toInt()}%", bg.gradientOverlayOpacity, 0f..0.9f, accentColor, colors, "story_bg_gradient_overlay_slider") { v ->
                onUpdateProject { it.copy(background = it.background.copy(gradientOverlayOpacity = v).clamped()) }
            }
            LyricsCompactSlider("Album-Art Glow", "${(bg.albumArtGlowIntensity * 100).toInt()}%", bg.albumArtGlowIntensity, 0f..1f, accentColor, colors, "story_bg_glow_slider") { v ->
                onUpdateProject { it.copy(background = it.background.copy(albumArtGlowIntensity = v).clamped()) }
            }
        }
    }
}

@Composable
fun StoryAnimationControls(
    project: StoryProject,
    accentColor: Color,
    colors: EditorialColors,
    onUpdateProject: ((StoryProject) -> StoryProject) -> Unit
) {
    var selectedCategory by remember { mutableStateOf<LyricsAnimationCategory?>(null) }
    val styles = remember(selectedCategory) {
        if (selectedCategory == null) LyricsAnimationStyle.entries
        else LyricsAnimationStyle.entries.filter { it.category == selectedCategory }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CompactSwitchRow(
            title = "Focused Word Mode",
            subtitle = "Show only the single currently sung word in the video.",
            checked = project.focusedWordMode,
            accentColor = accentColor,
            colors = colors,
            testTag = "story_focused_word_switch",
            onCheckedChange = { enabled -> onUpdateProject { it.copy(focusedWordMode = enabled) } }
        )

        SectionLabel("ANIMATION STYLE (${LyricsAnimationStyle.entries.size})", accentColor)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                PillFilter("All", selectedCategory == null, accentColor, colors) { selectedCategory = null }
            }
            items(
                items = LyricsAnimationCategory.entries,
                key = { it.name }
            ) { cat ->
                PillFilter(cat.displayName, selectedCategory == cat, accentColor, colors) { selectedCategory = cat }
            }
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(end = 4.dp),
            modifier = Modifier.testTag("story_animation_styles_row")
        ) {
            items(
                items = styles,
                key = { it.name }
            ) { style ->
                val selected = project.animationStyle == style
                Surface(
                    onClick = { onUpdateProject { it.copy(animationStyle = style) } },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) accentColor.copy(alpha = 0.2f) else colors.surfaceElevated,
                    border = BorderStroke(1.dp, if (selected) accentColor else colors.cardBorder),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("story_anim_${style.name.lowercase()}")
                ) {
                    Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = style.displayName,
                            fontFamily = OutfitFontFamily,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = if (selected) accentColor else colors.textPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        LyricsCompactSlider("Animation Speed", String.format(Locale.US, "%.1fx", project.animationSpeed), project.animationSpeed, 0.4f..2.0f, accentColor, colors, "story_anim_speed_slider") { v ->
            onUpdateProject { it.copy(animationSpeed = v) }
        }
        LyricsCompactSlider("Animation Intensity", "${(project.animationIntensity * 100).toInt()}%", project.animationIntensity, 0f..1f, accentColor, colors, "story_anim_intensity_slider") { v ->
            onUpdateProject { it.copy(animationIntensity = v) }
        }
        CompactSwitchRow(
            title = "Emoji Decorations",
            subtitle = "Adds decorative emojis for emoji-capable animation styles.",
            checked = project.emojiEnabled,
            accentColor = accentColor,
            colors = colors,
            testTag = "story_emoji_switch",
            onCheckedChange = { enabled -> onUpdateProject { it.copy(emojiEnabled = enabled) } }
        )
    }
}

@Composable
fun StoryStyleControls(
    project: StoryProject,
    savedPresets: List<StoryVisualPreset>,
    accentColor: Color,
    colors: EditorialColors,
    onUpdateProject: ((StoryProject) -> StoryProject) -> Unit,
    onSavePreset: (String) -> Unit,
    onApplyPreset: (StoryVisualPreset) -> Unit,
    onDeletePreset: (String) -> Unit
) {
    val typo = project.typography
    var presetNameInput by remember { mutableStateOf("") }
    val context = LocalContext.current
    val customFonts by remember(context) {
        LyricsCustomFontManager.getInstance(context).fontsFlow
    }.collectAsStateWithLifecycle()

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (customFonts.isNotEmpty()) {
            SectionLabel("CUSTOM FONTS", accentColor)
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag("story_custom_fonts_row")
            ) {
                item(key = "default_built_in") {
                    val selected = typo.customFontId == null
                    Surface(
                        onClick = { onUpdateProject { it.copy(typography = it.typography.copy(customFontId = null)) } },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) accentColor.copy(alpha = 0.2f) else colors.surfaceElevated,
                        border = BorderStroke(1.dp, if (selected) accentColor else colors.cardBorder),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("story_custom_font_default")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Default",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                color = if (selected) accentColor else colors.textPrimary
                            )
                        }
                    }
                }
                items(
                    items = customFonts,
                    key = { it.id }
                ) { font ->
                    val selected = typo.customFontId == font.id
                    Surface(
                        onClick = { onUpdateProject { it.copy(typography = it.typography.copy(customFontId = font.id)) } },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) accentColor.copy(alpha = 0.2f) else colors.surfaceElevated,
                        border = BorderStroke(1.dp, if (selected) accentColor else colors.cardBorder),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("story_custom_font_${font.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                font.familyName,
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                color = if (selected) accentColor else colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                font.format,
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 9.5.sp,
                                color = colors.textSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        SectionLabel("WORD CAPITALIZATION", accentColor)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LyricsWordCapitalization.entries.forEach { mode ->
                val shortLabel = when (mode) {
                    LyricsWordCapitalization.ORIGINAL -> "Orig"
                    LyricsWordCapitalization.UPPERCASE -> "ABC"
                    LyricsWordCapitalization.TITLE_CASE -> "Abc"
                    LyricsWordCapitalization.LOWERCASE -> "abc"
                }
                PillFilter(shortLabel, typo.wordCapitalization == mode, accentColor, colors, Modifier.weight(1f)) {
                    onUpdateProject { it.copy(typography = it.typography.copy(wordCapitalization = mode)) }
                }
            }
        }

        SectionLabel("FONT PAIR (${LyricsFontPairId.entries.size})", accentColor)
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.testTag("story_font_pairs_row")
        ) {
            items(
                items = LyricsFontPairId.entries,
                key = { it.name }
            ) { pair ->
                val selected = typo.customFontId == null && typo.fontPair == pair
                Surface(
                    onClick = { onUpdateProject { it.copy(typography = it.typography.copy(fontPair = pair, useFontPair = true, customFontId = null)) } },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) accentColor.copy(alpha = 0.2f) else colors.surfaceElevated,
                    border = BorderStroke(1.dp, if (selected) accentColor else colors.cardBorder),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("story_font_${pair.name.lowercase()}")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(pair.displayName, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 11.5.sp, color = if (selected) accentColor else colors.textPrimary, maxLines = 1)
                        Text(pair.styleTag, fontFamily = PlusJakartaFontFamily, fontSize = 9.5.sp, color = colors.textSecondary, maxLines = 1)
                    }
                }
            }
        }

        LyricsCompactSlider("Font Size", "${(typo.fontSizeScale * 100).toInt()}%", typo.fontSizeScale, 0.65f..1.55f, accentColor, colors, "story_font_size_slider") { v ->
            onUpdateProject { it.copy(typography = it.typography.copy(fontSizeScale = v).clamped()) }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LyricsTextAlignMode.entries.forEach { align ->
                PillFilter(align.displayName, typo.textAlignment == align, accentColor, colors, Modifier.weight(1f)) {
                    onUpdateProject { it.copy(typography = it.typography.copy(textAlignment = align)) }
                }
            }
        }

        SectionLabel("WORD COLORS & GRADIENT", accentColor)
        ColorSwatchRow("Active", typo.activeWordColorArgb, accentColor, colors) { c ->
            onUpdateProject { it.copy(typography = it.typography.copy(activeWordColorArgb = c, glowColorArgb = c)) }
        }
        ColorSwatchRow("Completed", typo.completedWordColorArgb, accentColor, colors) { c ->
            onUpdateProject { it.copy(typography = it.typography.copy(completedWordColorArgb = c)) }
        }
        ColorSwatchRow("Upcoming", typo.upcomingWordColorArgb, accentColor, colors) { c ->
            onUpdateProject { it.copy(typography = it.typography.copy(upcomingWordColorArgb = c)) }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LyricsGradientMode.entries.forEach { gm ->
                PillFilter(gm.displayName, typo.gradientMode == gm, accentColor, colors, Modifier.weight(1f)) {
                    onUpdateProject { it.copy(typography = it.typography.copy(gradientMode = gm)) }
                }
            }
        }
        if (typo.gradientMode == LyricsGradientMode.LINEAR) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(
                    items = LyricsGradientDirection.entries,
                    key = { it.name }
                ) { dir ->
                    PillFilter(dir.displayName, typo.gradientDirection == dir, accentColor, colors) {
                        onUpdateProject { it.copy(typography = it.typography.copy(gradientDirection = dir)) }
                    }
                }
            }
        }

        SectionLabel("EFFECTS, SPACING & LAYOUT", accentColor)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillFilter("Shadow", typo.shadowEnabled, accentColor, colors, Modifier.weight(1f)) {
                onUpdateProject { it.copy(typography = it.typography.copy(shadowEnabled = !typo.shadowEnabled)) }
            }
            PillFilter("Glow", typo.glowEnabled, accentColor, colors, Modifier.weight(1f)) {
                onUpdateProject { it.copy(typography = it.typography.copy(glowEnabled = !typo.glowEnabled)) }
            }
            PillFilter("Safe Guide", typo.showSafeAreaGuide, accentColor, colors, Modifier.weight(1f)) {
                onUpdateProject { it.copy(typography = it.typography.copy(showSafeAreaGuide = !typo.showSafeAreaGuide)) }
            }
            PillFilter("Track Info", typo.showTrackMetadata, accentColor, colors, Modifier.weight(1f)) {
                onUpdateProject { it.copy(typography = it.typography.copy(showTrackMetadata = !typo.showTrackMetadata)) }
            }
        }
        LyricsCompactSlider("Text Opacity", "${(typo.textOpacity * 100).toInt()}%", typo.textOpacity, 0.3f..1f, accentColor, colors, "story_text_opacity_slider") { v ->
            onUpdateProject { it.copy(typography = it.typography.copy(textOpacity = v).clamped()) }
        }
        LyricsCompactSlider("Letter Spacing", String.format(Locale.US, "%.1f sp", typo.letterSpacingSp), typo.letterSpacingSp, -1.5f..4f, accentColor, colors, "story_letter_spacing_slider") { v ->
            onUpdateProject { it.copy(typography = it.typography.copy(letterSpacingSp = v).clamped()) }
        }
        LyricsCompactSlider("Line Spacing", String.format(Locale.US, "%.2fx", typo.lineSpacingMultiplier), typo.lineSpacingMultiplier, 1.05f..1.85f, accentColor, colors, "story_line_spacing_slider") { v ->
            onUpdateProject { it.copy(typography = it.typography.copy(lineSpacingMultiplier = v).clamped()) }
        }
        LyricsCompactSlider("Lyric Width", "${(typo.lyricWidthFraction * 100).toInt()}%", typo.lyricWidthFraction, 0.55f..0.96f, accentColor, colors, "story_lyric_width_slider") { v ->
            onUpdateProject { it.copy(typography = it.typography.copy(lyricWidthFraction = v).clamped()) }
        }
        LyricsCompactSlider("Margin", "${(typo.marginFraction * 100).toInt()}%", typo.marginFraction, 0.04f..0.22f, accentColor, colors, "story_margin_slider") { v ->
            onUpdateProject { it.copy(typography = it.typography.copy(marginFraction = v).clamped()) }
        }

        SectionLabel("CUSTOM STORY PRESETS", accentColor)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = presetNameInput,
                onValueChange = { presetNameInput = it.take(28) },
                placeholder = { Text("Preset name", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("story_preset_name_input")
            )
            Button(
                onClick = {
                    val trimmed = presetNameInput.trim()
                    if (trimmed.isNotEmpty()) {
                        onSavePreset(trimmed)
                        presetNameInput = ""
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("story_save_preset_button")
            ) {
                Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Save preset", tint = Color(0xFF101014), modifier = Modifier.size(18.dp))
            }
        }
        if (savedPresets.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(savedPresets, key = { it.id }) { preset ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.surfaceElevated,
                        border = BorderStroke(1.dp, colors.cardBorder),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clickable { onApplyPreset(preset) }
                                .padding(start = 12.dp, end = 2.dp)
                        ) {
                            Text(
                                text = preset.name,
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = colors.textPrimary,
                                maxLines = 1
                            )
                            IconButton(
                                onClick = { onDeletePreset(preset.id) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete preset", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String, accentColor: Color) {
    Text(
        text = text,
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 10.5.sp,
        letterSpacing = 1.0.sp,
        color = accentColor
    )
}

@Composable
private fun ChoiceChipButton(
    title: String,
    subtitle: String,
    selected: Boolean,
    accentColor: Color,
    colors: EditorialColors,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) accentColor.copy(alpha = 0.18f) else colors.surfaceElevated,
        border = BorderStroke(1.dp, if (selected) accentColor else colors.cardBorder),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = title,
                fontFamily = OutfitFontFamily,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = 12.sp,
                color = if (selected) accentColor else colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 9.5.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PillFilter(
    label: String,
    selected: Boolean,
    accentColor: Color,
    colors: EditorialColors,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) accentColor.copy(alpha = 0.2f) else colors.surfaceElevated,
        border = BorderStroke(1.dp, if (selected) accentColor else colors.cardBorder),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Box(modifier = Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontFamily = PlusJakartaFontFamily,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 11.sp,
                color = if (selected) accentColor else colors.textPrimary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CompactSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    accentColor: Color,
    colors: EditorialColors,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, fontFamily = OutfitFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = colors.textPrimary)
            Text(subtitle, fontFamily = PlusJakartaFontFamily, fontSize = 11.sp, color = colors.textSecondary)
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedTrackColor = accentColor, checkedThumbColor = Color(0xFF101014)),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun ColorSwatchRow(
    label: String,
    selectedArgb: Long,
    accentColor: Color,
    colors: EditorialColors,
    onSelect: (Long) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(label, fontFamily = PlusJakartaFontFamily, fontSize = 11.5.sp, color = colors.textSecondary, modifier = Modifier.width(68.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(
                items = StoryColorSwatches,
                key = { it }
            ) { argb ->
                val selected = selectedArgb == argb
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { onSelect(argb) },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (selected) 28.dp else 22.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                    )
                    if (selected) {
                        Surface(
                            shape = CircleShape,
                            color = Color.Transparent,
                            border = BorderStroke(2.dp, accentColor),
                            modifier = Modifier.size(34.dp)
                        ) {}
                    }
                }
            }
        }
    }
}
