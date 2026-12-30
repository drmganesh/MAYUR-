package ui.lyrics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.lyrics.LyricsBackgroundMode
import domain.lyrics.LyricsCustomPreset
import domain.lyrics.LyricsFontPairId
import domain.lyrics.LyricsFontWeightOption
import domain.lyrics.LyricsGradientDirection
import domain.lyrics.LyricsGradientMode
import domain.lyrics.LyricsTextAlignMode
import domain.lyrics.LyricsVisualConfig
import ui.theme.EditorialColors
import java.util.Locale

private val EffectColorSwatches = listOf(
    0xFFFFD54FL, // Warm Gold
    0xFFFF6B9DL, // Rose Neon
    0xFF4DD0E1L, // Cyan Glow
    0xFFA5D6A7L, // Mint Pastel
    0xFFCE93D8L, // Lavender
    0xFFFFAB91L, // Coral Amber
    0xFF64B5F6L, // Electric Blue
    0xFFFFFFFFL, // Pure White
    0x80FFFFFFL, // Muted White
    0xFF0A0D14L, // Midnight
    0xFF1D1330L, // Deep Plum
    0xCC000000L  // Shadow Black
)

private val BgColorSwatches = listOf(
    0xFF0A0D14L, // Midnight
    0xFF000000L, // Pure Black
    0xFF1D1330L, // Deep Plum
    0xFF0D2124L, // Deep Teal
    0xFF28121CL, // Velvet Wine
    0xFF131D2CL, // Slate Navy
    0xFF1E1A12L  // Warm Espresso
)

/**
 * 2 retained built-in fonts with live preview-before-apply + granular word typography controls.
 */
@Composable
fun LyricsFontPairsSection(
    visual: LyricsVisualConfig,
    accentColor: Color,
    colors: EditorialColors,
    onUpdateVisual: ((LyricsVisualConfig) -> LyricsVisualConfig) -> Unit
) {
    var previewPair by remember(visual.fontPair) { mutableStateOf(visual.fontPair) }
    val resolvedPreview = remember(previewPair) { previewPair.resolve() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lyrics_font_pairs_section")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "BUILT-IN FONTS (${LyricsFontPairId.entries.size})",
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                letterSpacing = 1.1.sp,
                color = accentColor
            )
            Text(
                text = "Indic & Unicode safe",
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.sp,
                color = colors.textMuted
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
        LyricsCompactToggle(
            title = "Use Coordinated Font Pair",
            subtitle = "Applies distinct active, completed, upcoming, and backing vocal fonts",
            checked = visual.useFontPair,
            accentColor = accentColor,
            colors = colors,
            testTag = "lyrics_use_font_pair_switch",
            onCheckedChange = { enabled -> onUpdateVisual { it.copy(useFontPair = enabled) } }
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Live preview card for the currently selected font pair before applying
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.surfaceElevated,
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = "${previewPair.displayName} · ${previewPair.styleTag}",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = accentColor
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = buildAnnotatedString {
                            withStyle(
                                SpanStyle(
                                    fontFamily = resolvedPreview.completedFamily,
                                    fontWeight = resolvedPreview.inactiveWeight,
                                    color = colors.textSecondary
                                )
                            ) { append("Glow ") }
                            withStyle(
                                SpanStyle(
                                    fontFamily = resolvedPreview.activeFamily,
                                    fontWeight = resolvedPreview.activeWeight,
                                    fontStyle = if (resolvedPreview.italicActiveDefault) FontStyle.Italic else FontStyle.Normal,
                                    letterSpacing = resolvedPreview.activeLetterSpacingSp.sp,
                                    color = accentColor
                                )
                            ) { append("Tonight ") }
                            withStyle(
                                SpanStyle(
                                    fontFamily = resolvedPreview.upcomingFamily,
                                    fontWeight = resolvedPreview.inactiveWeight,
                                    color = colors.textMuted
                                )
                            ) { append("Softly") }
                        },
                        fontSize = 18.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    onClick = {
                        onUpdateVisual {
                            it.copy(
                                useFontPair = true,
                                fontPair = previewPair,
                                customFontId = null,
                                activeWordWeight = when {
                                    previewPair.activeWeightValue >= 800 -> LyricsFontWeightOption.EXTRABOLD
                                    previewPair.activeWeightValue >= 700 -> LyricsFontWeightOption.BOLD
                                    previewPair.activeWeightValue >= 600 -> LyricsFontWeightOption.SEMIBOLD
                                    else -> LyricsFontWeightOption.MEDIUM
                                },
                                italicActiveWord = previewPair.italicActiveDefault,
                                italicSupporting = previewPair.italicSupportingDefault
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = Color(0xFF101014)
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("lyrics_font_pair_apply_button")
                ) {
                    Text(
                        text = if (visual.customFontId == null && visual.useFontPair && visual.fontPair == previewPair) "Applied" else "Apply",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Scrollable gallery of the retained built-in fonts
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(end = 8.dp),
            modifier = Modifier.testTag("lyrics_font_pair_gallery")
        ) {
            items(
                items = LyricsFontPairId.entries,
                key = { it.name }
            ) { pair ->
                val resolved = remember(pair) { pair.resolve() }
                val selected = previewPair == pair
                Surface(
                    onClick = { previewPair = pair },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) accentColor.copy(alpha = 0.18f) else colors.surfaceElevated,
                    border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) accentColor else colors.cardBorder),
                    modifier = Modifier
                        .width(142.dp)
                        .heightIn(min = 70.dp)
                        .testTag("lyrics_font_pair_${pair.name.lowercase()}")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "Aa · स्वर",
                            fontFamily = resolved.activeFamily,
                            fontWeight = resolved.activeWeight,
                            fontStyle = if (resolved.italicActiveDefault) FontStyle.Italic else FontStyle.Normal,
                            fontSize = 15.sp,
                            color = if (selected) accentColor else colors.textPrimary,
                            maxLines = 1
                        )
                        Text(
                            text = pair.displayName,
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = pair.styleTag,
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 9.5.sp,
                            color = colors.textMuted,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.5f))
        Spacer(modifier = Modifier.height(14.dp))

        // User-imported custom fonts (.ttf / .otf) stored offline in app-private storage
        LyricsCustomFontsSection(
            visual = visual,
            accentColor = accentColor,
            colors = colors,
            onUpdateVisual = onUpdateVisual
        )

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.5f))
        Spacer(modifier = Modifier.height(14.dp))

        // Word-by-word capitalization style with live preview
        LyricsWordCapitalizationSection(
            visual = visual,
            accentColor = accentColor,
            colors = colors,
            onUpdateVisual = onUpdateVisual
        )

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.5f))
        Spacer(modifier = Modifier.height(12.dp))

        // Granular word typography sliders
        LyricsCompactSlider(
            label = "Active Word Size",
            valueLabel = "${(visual.activeWordSizeMultiplier * 100).toInt()}%",
            value = visual.activeWordSizeMultiplier,
            valueRange = 0.85f..1.40f,
            accentColor = accentColor,
            colors = colors,
            testTag = "lyrics_active_word_size_slider",
            onValueChange = { v -> onUpdateVisual { it.copy(activeWordSizeMultiplier = v) } }
        )
        LyricsCompactSlider(
            label = "Completed Word Size",
            valueLabel = "${(visual.completedWordSizeMultiplier * 100).toInt()}%",
            value = visual.completedWordSizeMultiplier,
            valueRange = 0.80f..1.25f,
            accentColor = accentColor,
            colors = colors,
            testTag = "lyrics_completed_word_size_slider",
            onValueChange = { v -> onUpdateVisual { it.copy(completedWordSizeMultiplier = v) } }
        )
        LyricsCompactSlider(
            label = "Upcoming Word Size",
            valueLabel = "${(visual.upcomingWordSizeMultiplier * 100).toInt()}%",
            value = visual.upcomingWordSizeMultiplier,
            valueRange = 0.75f..1.15f,
            accentColor = accentColor,
            colors = colors,
            testTag = "lyrics_upcoming_word_size_slider",
            onValueChange = { v -> onUpdateVisual { it.copy(upcomingWordSizeMultiplier = v) } }
        )
        LyricsCompactSlider(
            label = "Letter Spacing",
            valueLabel = String.format(Locale.US, "%.1f sp", visual.letterSpacingSp),
            value = visual.letterSpacingSp,
            valueRange = -1.5f..4.0f,
            accentColor = accentColor,
            colors = colors,
            testTag = "lyrics_letter_spacing_slider",
            onValueChange = { v -> onUpdateVisual { it.copy(letterSpacingSp = v) } }
        )

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "ACTIVE WORD WEIGHT",
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 10.5.sp,
            letterSpacing = 1.0.sp,
            color = colors.textMuted
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LyricsFontWeightOption.entries.forEach { w ->
                val selected = visual.activeWordWeight == w
                Surface(
                    onClick = { onUpdateVisual { it.copy(activeWordWeight = w) } },
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) accentColor.copy(alpha = 0.2f) else colors.surfaceElevated,
                    border = BorderStroke(1.dp, if (selected) accentColor else colors.cardBorder),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("lyrics_active_weight_${w.name.lowercase()}")
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                        Text(
                            text = w.displayName,
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = w.toComposeFontWeight(),
                            fontSize = 11.sp,
                            color = if (selected) accentColor else colors.textPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        LyricsCompactToggle(
            title = "Italic Active Word",
            subtitle = "Emphasize the currently sung word with italic slant",
            checked = visual.italicActiveWord,
            accentColor = accentColor,
            colors = colors,
            testTag = "lyrics_italic_active_switch",
            onCheckedChange = { enabled -> onUpdateVisual { it.copy(italicActiveWord = enabled) } }
        )
        LyricsCompactToggle(
            title = "Italic Background Vocals",
            subtitle = "Distinguish harmony & backing vocals cleanly",
            checked = visual.italicSupporting,
            accentColor = accentColor,
            colors = colors,
            testTag = "lyrics_italic_supporting_switch",
            onCheckedChange = { enabled -> onUpdateVisual { it.copy(italicSupporting = enabled) } }
        )

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "TEXT ALIGNMENT",
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 10.5.sp,
            letterSpacing = 1.0.sp,
            color = colors.textMuted
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LyricsTextAlignMode.entries.forEach { align ->
                val selected = visual.textAlignment == align
                Surface(
                    onClick = { onUpdateVisual { it.copy(textAlignment = align) } },
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) accentColor.copy(alpha = 0.2f) else colors.surfaceElevated,
                    border = BorderStroke(1.dp, if (selected) accentColor else colors.cardBorder),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("lyrics_align_${align.name.lowercase()}")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = align.displayName,
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = if (selected) accentColor else colors.textPrimary
                        )
                    }
                }
            }
        }
    }
}

/**
 * Word Highlight Editor (custom colors + HSL picker), Gradient Effects, Text Shadow, and Glow.
 */
@Composable
fun LyricsHighlightAndEffectsSection(
    visual: LyricsVisualConfig,
    accentColor: Color,
    colors: EditorialColors,
    onUpdateVisual: ((LyricsVisualConfig) -> LyricsVisualConfig) -> Unit
) {
    var activePickerTarget by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lyrics_effects_section")
    ) {
        Text(
            text = "WORD HIGHLIGHT & EFFECTS",
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 11.5.sp,
            letterSpacing = 1.1.sp,
            color = accentColor
        )
        Spacer(modifier = Modifier.height(6.dp))

        LyricsCompactToggle(
            title = "Custom Active / Done / Upcoming Colors",
            subtitle = "Independently tune each word state instead of using album art tint",
            checked = visual.useCustomWordColors,
            accentColor = accentColor,
            colors = colors,
            testTag = "lyrics_custom_word_colors_switch",
            onCheckedChange = { enabled -> onUpdateVisual { it.copy(useCustomWordColors = enabled) } }
        )

        if (visual.useCustomWordColors) {
            ColorSwatchEditorRow(
                label = "Active Word Color",
                selectedArgb = visual.activeWordColorArgb,
                swatches = EffectColorSwatches,
                accentColor = accentColor,
                colors = colors,
                testTagPrefix = "lyrics_active_color",
                onPickCustom = { activePickerTarget = if (activePickerTarget == "active") null else "active" },
                onSelect = { argb -> onUpdateVisual { it.copy(activeWordColorArgb = argb) } }
            )
            if (activePickerTarget == "active") {
                InlineHslColorPicker(
                    initialArgb = visual.activeWordColorArgb,
                    accentColor = accentColor,
                    colors = colors,
                    onColorChange = { argb -> onUpdateVisual { it.copy(activeWordColorArgb = argb) } }
                )
            }

            ColorSwatchEditorRow(
                label = "Completed Word Color",
                selectedArgb = visual.completedWordColorArgb,
                swatches = EffectColorSwatches,
                accentColor = accentColor,
                colors = colors,
                testTagPrefix = "lyrics_completed_color",
                onPickCustom = { activePickerTarget = if (activePickerTarget == "completed") null else "completed" },
                onSelect = { argb -> onUpdateVisual { it.copy(completedWordColorArgb = argb) } }
            )
            if (activePickerTarget == "completed") {
                InlineHslColorPicker(
                    initialArgb = visual.completedWordColorArgb,
                    accentColor = accentColor,
                    colors = colors,
                    onColorChange = { argb -> onUpdateVisual { it.copy(completedWordColorArgb = argb) } }
                )
            }

            ColorSwatchEditorRow(
                label = "Upcoming Word Color",
                selectedArgb = visual.upcomingWordColorArgb,
                swatches = EffectColorSwatches,
                accentColor = accentColor,
                colors = colors,
                testTagPrefix = "lyrics_upcoming_color",
                onPickCustom = { activePickerTarget = if (activePickerTarget == "upcoming") null else "upcoming" },
                onSelect = { argb -> onUpdateVisual { it.copy(upcomingWordColorArgb = argb) } }
            )
            if (activePickerTarget == "upcoming") {
                InlineHslColorPicker(
                    initialArgb = visual.upcomingWordColorArgb,
                    accentColor = accentColor,
                    colors = colors,
                    onColorChange = { argb -> onUpdateVisual { it.copy(upcomingWordColorArgb = argb) } }
                )
            }
        }

        LyricsCompactSlider(
            label = "Highlight Opacity",
            valueLabel = "${(visual.highlightOpacity * 100).toInt()}%",
            value = visual.highlightOpacity,
            valueRange = 0.25f..1f,
            accentColor = accentColor,
            colors = colors,
            testTag = "lyrics_highlight_opacity_slider",
            onValueChange = { v -> onUpdateVisual { it.copy(highlightOpacity = v) } }
        )
        LyricsCompactSlider(
            label = "Highlight Sweep Smoothness",
            valueLabel = "${(visual.highlightTransitionSmoothness * 100).toInt()}%",
            value = visual.highlightTransitionSmoothness,
            valueRange = 0f..1f,
            accentColor = accentColor,
            colors = colors,
            testTag = "lyrics_highlight_smoothness_slider",
            onValueChange = { v -> onUpdateVisual { it.copy(highlightTransitionSmoothness = v) } }
        )
        LyricsCompactSlider(
            label = "Active Word Emphasis",
            valueLabel = "${(visual.activeWordEmphasis * 100).toInt()}%",
            value = visual.activeWordEmphasis,
            valueRange = 0f..1f,
            accentColor = accentColor,
            colors = colors,
            testTag = "lyrics_active_emphasis_slider",
            onValueChange = { v -> onUpdateVisual { it.copy(activeWordEmphasis = v) } }
        )

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.45f))
        Spacer(modifier = Modifier.height(10.dp))

        // Gradient effects
        Text(
            text = "GRADIENT HIGHLIGHT",
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 10.5.sp,
            letterSpacing = 1.0.sp,
            color = colors.textMuted
        )
        Spacer(modifier = Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(
                items = LyricsGradientMode.entries,
                key = { it.name }
            ) { mode ->
                FilterPillChip(
                    label = mode.displayName,
                    selected = visual.gradientMode == mode,
                    accentColor = accentColor,
                    colors = colors,
                    testTag = "lyrics_gradient_mode_${mode.name.lowercase()}",
                    onClick = { onUpdateVisual { it.copy(gradientMode = mode) } }
                )
            }
        }

        if (visual.gradientMode != LyricsGradientMode.SOLID) {
            Spacer(modifier = Modifier.height(8.dp))
            if (visual.gradientMode == LyricsGradientMode.LINEAR) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        items = LyricsGradientDirection.entries,
                        key = { it.name }
                    ) { dir ->
                        FilterPillChip(
                            label = dir.displayName,
                            selected = visual.gradientDirection == dir,
                            accentColor = accentColor,
                            colors = colors,
                            testTag = "lyrics_gradient_dir_${dir.name.lowercase()}",
                            onClick = { onUpdateVisual { it.copy(gradientDirection = dir) } }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
            ColorSwatchEditorRow(
                label = "Gradient Start",
                selectedArgb = visual.gradientStartArgb,
                swatches = EffectColorSwatches,
                accentColor = accentColor,
                colors = colors,
                testTagPrefix = "lyrics_grad_start",
                onPickCustom = null,
                onSelect = { argb -> onUpdateVisual { it.copy(gradientStartArgb = argb) } }
            )
            if (visual.gradientMode == LyricsGradientMode.MULTI_COLOR || visual.gradientMode == LyricsGradientMode.RADIAL) {
                ColorSwatchEditorRow(
                    label = "Gradient Middle",
                    selectedArgb = visual.gradientMiddleArgb,
                    swatches = EffectColorSwatches,
                    accentColor = accentColor,
                    colors = colors,
                    testTagPrefix = "lyrics_grad_mid",
                    onPickCustom = null,
                    onSelect = { argb -> onUpdateVisual { it.copy(gradientMiddleArgb = argb) } }
                )
            }
            ColorSwatchEditorRow(
                label = "Gradient End",
                selectedArgb = visual.gradientEndArgb,
                swatches = EffectColorSwatches,
                accentColor = accentColor,
                colors = colors,
                testTagPrefix = "lyrics_grad_end",
                onPickCustom = null,
                onSelect = { argb -> onUpdateVisual { it.copy(gradientEndArgb = argb) } }
            )
            LyricsCompactSlider(
                label = "Gradient Intensity",
                valueLabel = "${(visual.gradientIntensity * 100).toInt()}%",
                value = visual.gradientIntensity,
                valueRange = 0f..1f,
                accentColor = accentColor,
                colors = colors,
                testTag = "lyrics_gradient_intensity_slider",
                onValueChange = { v -> onUpdateVisual { it.copy(gradientIntensity = v) } }
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.45f))
        Spacer(modifier = Modifier.height(10.dp))

        // Text Shadow
        LyricsCompactToggle(
            title = "Text Shadow",
            subtitle = "Crisp depth shadow behind lyric text",
            checked = visual.shadowEnabled,
            accentColor = accentColor,
            colors = colors,
            testTag = "lyrics_shadow_switch",
            onCheckedChange = { enabled -> onUpdateVisual { it.copy(shadowEnabled = enabled) } }
        )
        if (visual.shadowEnabled) {
            ColorSwatchEditorRow(
                label = "Shadow Color",
                selectedArgb = visual.shadowColorArgb,
                swatches = EffectColorSwatches,
                accentColor = accentColor,
                colors = colors,
                testTagPrefix = "lyrics_shadow_color",
                onPickCustom = null,
                onSelect = { argb -> onUpdateVisual { it.copy(shadowColorArgb = argb) } }
            )
            LyricsCompactSlider(
                label = "Shadow Blur",
                valueLabel = "${visual.shadowBlurPx.toInt()} px",
                value = visual.shadowBlurPx,
                valueRange = 0f..28f,
                accentColor = accentColor,
                colors = colors,
                testTag = "lyrics_shadow_blur_slider",
                onValueChange = { v -> onUpdateVisual { it.copy(shadowBlurPx = v) } }
            )
            LyricsCompactSlider(
                label = "Shadow Offset X",
                valueLabel = String.format(Locale.US, "%.0f px", visual.shadowOffsetX),
                value = visual.shadowOffsetX,
                valueRange = -12f..12f,
                accentColor = accentColor,
                colors = colors,
                testTag = "lyrics_shadow_x_slider",
                onValueChange = { v -> onUpdateVisual { it.copy(shadowOffsetX = v) } }
            )
            LyricsCompactSlider(
                label = "Shadow Offset Y",
                valueLabel = String.format(Locale.US, "%.0f px", visual.shadowOffsetY),
                value = visual.shadowOffsetY,
                valueRange = -12f..12f,
                accentColor = accentColor,
                colors = colors,
                testTag = "lyrics_shadow_y_slider",
                onValueChange = { v -> onUpdateVisual { it.copy(shadowOffsetY = v) } }
            )
            LyricsCompactSlider(
                label = "Shadow Opacity",
                valueLabel = "${(visual.shadowOpacity * 100).toInt()}%",
                value = visual.shadowOpacity,
                valueRange = 0f..1f,
                accentColor = accentColor,
                colors = colors,
                testTag = "lyrics_shadow_opacity_slider",
                onValueChange = { v -> onUpdateVisual { it.copy(shadowOpacity = v) } }
            )
        }

        // Glow
        LyricsCompactToggle(
            title = "Text Glow",
            subtitle = "Soft luminous halo around active lyric words",
            checked = visual.glowEnabled,
            accentColor = accentColor,
            colors = colors,
            testTag = "lyrics_glow_switch",
            onCheckedChange = { enabled -> onUpdateVisual { it.copy(glowEnabled = enabled) } }
        )
        if (visual.glowEnabled) {
            ColorSwatchEditorRow(
                label = "Glow Color",
                selectedArgb = visual.glowColorArgb,
                swatches = EffectColorSwatches,
                accentColor = accentColor,
                colors = colors,
                testTagPrefix = "lyrics_glow_color",
                onPickCustom = null,
                onSelect = { argb -> onUpdateVisual { it.copy(glowColorArgb = argb) } }
            )
            LyricsCompactSlider(
                label = "Glow Radius",
                valueLabel = "${visual.glowRadiusPx.toInt()} px",
                value = visual.glowRadiusPx,
                valueRange = 2f..36f,
                accentColor = accentColor,
                colors = colors,
                testTag = "lyrics_glow_radius_slider",
                onValueChange = { v -> onUpdateVisual { it.copy(glowRadiusPx = v) } }
            )
            LyricsCompactToggle(
                title = "Active Word Only Glow",
                subtitle = "Keep completed and upcoming words razor sharp",
                checked = visual.glowActiveWordOnly,
                accentColor = accentColor,
                colors = colors,
                testTag = "lyrics_glow_active_only_switch",
                onCheckedChange = { enabled -> onUpdateVisual { it.copy(glowActiveWordOnly = enabled) } }
            )
        }
    }
}

/**
 * Background customization + alignment, positioning & spacing + emoji toggle.
 */
@Composable
fun LyricsBackgroundAndLayoutSection(
    visual: LyricsVisualConfig,
    accentColor: Color,
    colors: EditorialColors,
    onUpdateVisual: ((LyricsVisualConfig) -> LyricsVisualConfig) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lyrics_layout_section")
    ) {
        Text(
            text = "BACKGROUND & POSITIONING",
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 11.5.sp,
            letterSpacing = 1.1.sp,
            color = accentColor
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LyricsBackgroundMode.entries.forEach { mode ->
                val selected = visual.backgroundMode == mode
                Surface(
                    onClick = { onUpdateVisual { it.copy(backgroundMode = mode) } },
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) accentColor.copy(alpha = 0.2f) else colors.surfaceElevated,
                    border = BorderStroke(1.dp, if (selected) accentColor else colors.cardBorder),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("lyrics_bg_mode_${mode.name.lowercase()}")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = mode.displayName,
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = if (selected) accentColor else colors.textPrimary
                        )
                    }
                }
            }
        }

        if (visual.backgroundMode != LyricsBackgroundMode.ALBUM_ART) {
            Spacer(modifier = Modifier.height(8.dp))
            ColorSwatchEditorRow(
                label = if (visual.backgroundMode == LyricsBackgroundMode.GRADIENT) "Primary Background" else "Background Color",
                selectedArgb = visual.backgroundColorArgb,
                swatches = BgColorSwatches,
                accentColor = accentColor,
                colors = colors,
                testTagPrefix = "lyrics_bg_color",
                onPickCustom = null,
                onSelect = { argb -> onUpdateVisual { it.copy(backgroundColorArgb = argb) } }
            )
            if (visual.backgroundMode == LyricsBackgroundMode.GRADIENT) {
                ColorSwatchEditorRow(
                    label = "Secondary Background",
                    selectedArgb = visual.backgroundSecondaryColorArgb,
                    swatches = BgColorSwatches,
                    accentColor = accentColor,
                    colors = colors,
                    testTagPrefix = "lyrics_bg_color2",
                    onPickCustom = null,
                    onSelect = { argb -> onUpdateVisual { it.copy(backgroundSecondaryColorArgb = argb) } }
                )
            }
        }

        LyricsCompactSlider(
            label = "Background Transparency",
            valueLabel = "${(visual.backgroundTransparency * 100).toInt()}%",
            value = visual.backgroundTransparency,
            valueRange = 0f..0.85f,
            accentColor = accentColor,
            colors = colors,
            testTag = "lyrics_bg_transparency_slider",
            onValueChange = { v -> onUpdateVisual { it.copy(backgroundTransparency = v) } }
        )
        LyricsCompactSlider(
            label = "Horizontal Offset",
            valueLabel = "${(visual.horizontalOffsetFraction * 100).toInt()}%",
            value = visual.horizontalOffsetFraction,
            valueRange = -0.20f..0.20f,
            accentColor = accentColor,
            colors = colors,
            testTag = "lyrics_offset_x_slider",
            onValueChange = { v -> onUpdateVisual { it.copy(horizontalOffsetFraction = v) } }
        )
        LyricsCompactSlider(
            label = "Vertical Position",
            valueLabel = "${(visual.verticalPositionFraction * 100).toInt()}%",
            value = visual.verticalPositionFraction,
            valueRange = -0.15f..0.15f,
            accentColor = accentColor,
            colors = colors,
            testTag = "lyrics_offset_y_slider",
            onValueChange = { v -> onUpdateVisual { it.copy(verticalPositionFraction = v) } }
        )
        LyricsCompactSlider(
            label = "Active Line Position",
            valueLabel = "${(visual.activeLinePositionFraction * 100).toInt()}%",
            value = visual.activeLinePositionFraction,
            valueRange = 0.05f..0.55f,
            accentColor = accentColor,
            colors = colors,
            testTag = "lyrics_active_line_pos_slider",
            onValueChange = { v -> onUpdateVisual { it.copy(activeLinePositionFraction = v) } }
        )
        LyricsCompactSlider(
            label = "Content Width",
            valueLabel = "${(visual.contentWidthFraction * 100).toInt()}%",
            value = visual.contentWidthFraction,
            valueRange = 0.65f..1.0f,
            accentColor = accentColor,
            colors = colors,
            testTag = "lyrics_content_width_slider",
            onValueChange = { v -> onUpdateVisual { it.copy(contentWidthFraction = v) } }
        )
        LyricsCompactSlider(
            label = "Line Gap",
            valueLabel = "${visual.lineGapDp.toInt()} dp",
            value = visual.lineGapDp,
            valueRange = 4f..40f,
            accentColor = accentColor,
            colors = colors,
            testTag = "lyrics_line_gap_slider",
            onValueChange = { v -> onUpdateVisual { it.copy(lineGapDp = v) } }
        )
        LyricsCompactSlider(
            label = "Active Word Spacing",
            valueLabel = "${visual.activeWordSpacingDp.toInt()} dp",
            value = visual.activeWordSpacingDp,
            valueRange = 0f..12f,
            accentColor = accentColor,
            colors = colors,
            testTag = "lyrics_word_spacing_slider",
            onValueChange = { v -> onUpdateVisual { it.copy(activeWordSpacingDp = v) } }
        )
    }
}

/**
 * Local mixed visual preset saver, applier, and manager (persisted in DataStore).
 */
@Composable
fun LyricsCustomPresetsSection(
    visual: LyricsVisualConfig,
    accentColor: Color,
    colors: EditorialColors,
    onUpdateVisual: ((LyricsVisualConfig) -> LyricsVisualConfig) -> Unit
) {
    var presetName by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lyrics_custom_presets_section")
    ) {
        Text(
            text = "MIXED STYLE PRESETS",
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 11.5.sp,
            letterSpacing = 1.1.sp,
            color = accentColor
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Save your current combination of animation, font pair, colors, gradient, shadow, glow & emoji.",
            fontFamily = PlusJakartaFontFamily,
            fontSize = 11.5.sp,
            color = colors.textSecondary
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = presetName,
                onValueChange = { presetName = it.take(28) },
                placeholder = { Text("e.g. Neon Stage", fontSize = 13.sp, color = colors.textMuted) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accentColor,
                    unfocusedBorderColor = colors.cardBorder,
                    focusedTextColor = colors.textPrimary,
                    unfocusedTextColor = colors.textPrimary
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("lyrics_custom_preset_name_input")
            )
            Button(
                onClick = {
                    val clean = presetName.trim().ifEmpty { "${visual.animationStyle.displayName} Mix" }
                    val newPreset = LyricsCustomPreset(
                        id = "preset_${System.currentTimeMillis()}",
                        name = clean,
                        animationStyle = visual.animationStyle,
                        fontPair = visual.fontPair,
                        useCustomWordColors = visual.useCustomWordColors,
                        activeWordColorArgb = visual.activeWordColorArgb,
                        completedWordColorArgb = visual.completedWordColorArgb,
                        upcomingWordColorArgb = visual.upcomingWordColorArgb,
                        gradientMode = visual.gradientMode,
                        shadowEnabled = visual.shadowEnabled,
                        glowEnabled = visual.glowEnabled,
                        emojiEnabled = visual.emojiEnabled
                    )
                    presetName = ""
                    onUpdateVisual { current ->
                        current.copy(
                            customPresets = (listOf(newPreset) + current.customPresets).take(20),
                            activeCustomPresetId = newPreset.id
                        )
                    }
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentColor,
                    contentColor = Color(0xFF101014)
                ),
                modifier = Modifier
                    .heightIn(min = 52.dp)
                    .testTag("lyrics_save_custom_preset_button")
            ) {
                Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Save custom preset", modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Save", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
            }
        }

        if (visual.customPresets.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                visual.customPresets.forEach { preset ->
                    val isSelected = visual.activeCustomPresetId == preset.id
                    Surface(
                        onClick = {
                            onUpdateVisual {
                                it.copy(
                                    animationEnabled = true,
                                    animationStyle = preset.animationStyle,
                                    useFontPair = true,
                                    fontPair = preset.fontPair,
                                    useCustomWordColors = preset.useCustomWordColors,
                                    activeWordColorArgb = preset.activeWordColorArgb,
                                    completedWordColorArgb = preset.completedWordColorArgb,
                                    upcomingWordColorArgb = preset.upcomingWordColorArgb,
                                    gradientMode = preset.gradientMode,
                                    shadowEnabled = preset.shadowEnabled,
                                    glowEnabled = preset.glowEnabled,
                                    emojiEnabled = preset.emojiEnabled,
                                    activeCustomPresetId = preset.id
                                )
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) accentColor.copy(alpha = 0.16f) else colors.surfaceElevated,
                        border = BorderStroke(1.dp, if (isSelected) accentColor else colors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .testTag("lyrics_saved_preset_${preset.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = preset.name,
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = if (isSelected) accentColor else colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${preset.animationStyle.displayName} · ${preset.fontPair.displayName}",
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 11.sp,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = {
                                    onUpdateVisual { current ->
                                        current.copy(
                                            customPresets = current.customPresets.filterNot { it.id == preset.id },
                                            activeCustomPresetId = if (current.activeCustomPresetId == preset.id) null else current.activeCustomPresetId
                                        )
                                    }
                                },
                                modifier = Modifier.testTag("lyrics_delete_preset_${preset.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete preset ${preset.name}",
                                    tint = colors.textMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColorSwatchEditorRow(
    label: String,
    selectedArgb: Long,
    swatches: List<Long>,
    accentColor: Color,
    colors: EditorialColors,
    testTagPrefix: String,
    onPickCustom: (() -> Unit)?,
    onSelect: (Long) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(
            text = label,
            fontFamily = PlusJakartaFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = colors.textPrimary
        )
        Spacer(modifier = Modifier.height(6.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onPickCustom != null) {
                item {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceElevated)
                            .border(1.dp, accentColor, CircleShape)
                            .clickable(onClick = onPickCustom)
                            .testTag("${testTagPrefix}_picker_toggle"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Colorize,
                            contentDescription = "Custom color picker for $label",
                            tint = accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            items(
                items = swatches,
                key = { it }
            ) { argb ->
                val isSelected = selectedArgb == argb
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) accentColor else colors.cardBorder,
                            shape = CircleShape
                        )
                        .clickable { onSelect(argb) }
                        .testTag("${testTagPrefix}_$argb"),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected color",
                            tint = if ((argb and 0x00FFFFFFL) > 0x00888888L) Color(0xFF101014) else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineHslColorPicker(
    initialArgb: Long,
    accentColor: Color,
    colors: EditorialColors,
    onColorChange: (Long) -> Unit
) {
    val initialHsv = remember(initialArgb) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initialArgb.toInt(), it) }
    }
    var hue by remember { mutableFloatStateOf(initialHsv[0]) }
    var sat by remember { mutableFloatStateOf(initialHsv[1]) }
    var value by remember { mutableFloatStateOf(initialHsv[2]) }
    val previewColor = Color.hsv(hue.coerceIn(0f, 360f), sat.coerceIn(0f, 1f), value.coerceIn(0f, 1f))

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceElevated,
        border = BorderStroke(1.dp, colors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(previewColor)
                        .border(1.dp, colors.cardBorder, CircleShape)
                )
                Text(
                    text = String.format(Locale.US, "#%06X", previewColor.toArgb() and 0xFFFFFF),
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    color = colors.textPrimary
                )
            }
            LyricsCompactSlider(
                label = "Hue",
                valueLabel = "${hue.toInt()}°",
                value = hue,
                valueRange = 0f..360f,
                accentColor = previewColor,
                colors = colors,
                testTag = "lyrics_picker_hue",
                onValueChange = {
                    hue = it
                    onColorChange(Color.hsv(hue.coerceIn(0f, 360f), sat, value).toArgb().toLong() and 0xFFFFFFFFL)
                }
            )
            LyricsCompactSlider(
                label = "Saturation",
                valueLabel = "${(sat * 100).toInt()}%",
                value = sat,
                valueRange = 0f..1f,
                accentColor = accentColor,
                colors = colors,
                testTag = "lyrics_picker_sat",
                onValueChange = {
                    sat = it
                    onColorChange(Color.hsv(hue.coerceIn(0f, 360f), sat, value).toArgb().toLong() and 0xFFFFFFFFL)
                }
            )
            LyricsCompactSlider(
                label = "Brightness",
                valueLabel = "${(value * 100).toInt()}%",
                value = value,
                valueRange = 0.2f..1f,
                accentColor = accentColor,
                colors = colors,
                testTag = "lyrics_picker_val",
                onValueChange = {
                    value = it
                    onColorChange(Color.hsv(hue.coerceIn(0f, 360f), sat, value).toArgb().toLong() and 0xFFFFFFFFL)
                }
            )
        }
    }
}
