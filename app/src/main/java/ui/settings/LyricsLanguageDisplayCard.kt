package ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.lyrics.IndicTransliterator
import domain.lyrics.LyricsAppearanceConfig
import domain.lyrics.LyricsFontFamilyOption
import domain.lyrics.LyricsTextAlignMode
import domain.lyrics.LyricsTransliterationLanguage
import domain.lyrics.TransliterationDisplayMode
import domain.lyrics.applyWordCapitalization
import ui.lyrics.LyricsCompactSlider
import ui.lyrics.resolveFontFamily
import ui.theme.EditorialColors
import kotlin.math.roundToInt

/**
 * Settings → Lyrics → Language & Display card controlling offline Indic-to-Roman
 * transliteration (default OFF), display mode (Original / English / Both),
 * source language selection, and independent Both-mode line styling.
 */
@Composable
fun LyricsLanguageDisplayCard(
    appearance: LyricsAppearanceConfig,
    accentColor: Color,
    colors: EditorialColors,
    onUpdateAppearance: ((LyricsAppearanceConfig) -> LyricsAppearanceConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    val visual = appearance.visualConfig

    Box(modifier = modifier.testTag("lyrics_language_display_card")) {
        ExperienceCard(
            title = "LANGUAGE & DISPLAY",
            colors = colors
        ) {
        ExperienceSwitchRow(
            title = "English Transliteration",
            subtitle = "Display lyrics in English letters while preserving the original language and pronunciation.",
            checked = visual.transliterationEnabled,
            onCheckedChange = { enabled ->
                onUpdateAppearance { current ->
                    current.copy(
                        visualConfig = current.visualConfig.copy(
                            transliterationEnabled = enabled
                        )
                    )
                }
            },
            colors = colors,
            tag = "settings_transliteration_switch"
        )

        AnimatedVisibility(visible = visual.transliterationEnabled) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HorizontalDivider(color = colors.cardBorder)

                // Live transliteration preview (strictly transliteration, never translation)
                val sampleLang = visual.transliterationLanguage
                val sampleOutput = remember(sampleLang, visual.wordCapitalization) {
                    val raw = IndicTransliterator.transliterate(
                        text = sampleLang.sampleOriginal,
                        language = if (sampleLang == LyricsTransliterationLanguage.AUTO) {
                            LyricsTransliterationLanguage.HINDI
                        } else sampleLang,
                        capitalizeEachWord = visual.wordCapitalization == domain.lyrics.LyricsWordCapitalization.ORIGINAL
                    )
                    applyWordCapitalization(raw, visual.wordCapitalization)
                }
                val translitPreviewFont = remember(visual.transliterationFontFamily) {
                    visual.transliterationFontFamily.resolveFontFamily()
                }
                val previewAlign = if (visual.useSeparateTransliterationAlignment) {
                    when (visual.transliterationTextAlignment) {
                        LyricsTextAlignMode.START -> TextAlign.Start
                        LyricsTextAlignMode.CENTER -> TextAlign.Center
                        LyricsTextAlignMode.END -> TextAlign.End
                    }
                } else {
                    when (visual.textAlignment) {
                        LyricsTextAlignMode.START -> TextAlign.Start
                        LyricsTextAlignMode.CENTER -> TextAlign.Center
                        LyricsTextAlignMode.END -> TextAlign.End
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surfaceElevated,
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_translit_preview")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(visual.transliterationLineSpacingDp.coerceIn(0f, 16f).dp)
                    ) {
                        if (visual.transliterationDisplayMode != TransliterationDisplayMode.ENGLISH_TRANSLITERATION) {
                            Text(
                                text = sampleLang.sampleOriginal,
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = colors.textPrimary,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = when (visual.textAlignment) {
                                    LyricsTextAlignMode.START -> TextAlign.Start
                                    LyricsTextAlignMode.CENTER -> TextAlign.Center
                                    LyricsTextAlignMode.END -> TextAlign.End
                                }
                            )
                        }
                        if (visual.transliterationDisplayMode != TransliterationDisplayMode.ORIGINAL) {
                            Text(
                                text = sampleOutput,
                                fontFamily = translitPreviewFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = (15f * visual.transliterationFontSizeMultiplier).coerceIn(11f, 22f).sp,
                                color = accentColor,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = previewAlign
                            )
                        }
                    }
                }

                // Display Mode selector: Original Script / English Transliteration / Both
                Text(
                    text = "DISPLAY MODE",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    letterSpacing = 1.0.sp,
                    color = colors.textMuted
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 6.dp),
                    modifier = Modifier.testTag("settings_translit_modes_row")
                ) {
                    items(TransliterationDisplayMode.entries, key = { it.name }) { mode ->
                        val selected = visual.transliterationDisplayMode == mode
                        Surface(
                            onClick = {
                                onUpdateAppearance { current ->
                                    current.copy(
                                        visualConfig = current.visualConfig.copy(
                                            transliterationDisplayMode = mode
                                        )
                                    )
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) accentColor.copy(alpha = 0.2f) else colors.surfaceElevated,
                            border = BorderStroke(1.dp, if (selected) accentColor else colors.cardBorder),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("settings_translit_mode_${mode.name.lowercase()}")
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.shortLabel,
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

                // Source Language selector (Auto-Detect + all supported Indic languages)
                Text(
                    text = "SOURCE LANGUAGE (OFFLINE)",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    letterSpacing = 1.0.sp,
                    color = colors.textMuted
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 6.dp),
                    modifier = Modifier.testTag("settings_translit_languages_row")
                ) {
                    items(LyricsTransliterationLanguage.entries, key = { it.name }) { lang ->
                        val selected = visual.transliterationLanguage == lang
                        Surface(
                            onClick = {
                                onUpdateAppearance { current ->
                                    current.copy(
                                        visualConfig = current.visualConfig.copy(
                                            transliterationLanguage = lang
                                        )
                                    )
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) accentColor.copy(alpha = 0.2f) else colors.surfaceElevated,
                            border = BorderStroke(1.dp, if (selected) accentColor else colors.cardBorder),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("settings_translit_lang_${lang.name.lowercase()}")
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = lang.displayName,
                                    fontFamily = PlusJakartaFontFamily,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 12.sp,
                                    color = if (selected) accentColor else colors.textPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Independent typography, spacing & alignment controls for Both mode
                if (visual.transliterationDisplayMode == TransliterationDisplayMode.BOTH) {
                    HorizontalDivider(color = colors.cardBorder)
                    Text(
                        text = "BOTH MODE STYLING (TRANSLITERATION LINE)",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        letterSpacing = 1.0.sp,
                        color = colors.textMuted
                    )

                    LyricsCompactSlider(
                        label = "Transliteration Font Size",
                        valueLabel = "${(visual.transliterationFontSizeMultiplier * 100f).roundToInt()}%",
                        value = visual.transliterationFontSizeMultiplier,
                        valueRange = 0.60f..1.40f,
                        accentColor = accentColor,
                        colors = colors,
                        testTag = "settings_translit_font_size_slider",
                        onValueChange = { mult ->
                            onUpdateAppearance { current ->
                                current.copy(
                                    visualConfig = current.visualConfig.copy(
                                        transliterationFontSizeMultiplier = mult
                                    )
                                )
                            }
                        }
                    )

                    LyricsCompactSlider(
                        label = "Spacing Between Lines",
                        valueLabel = "${visual.transliterationLineSpacingDp.roundToInt()} dp",
                        value = visual.transliterationLineSpacingDp,
                        valueRange = 0f..20f,
                        accentColor = accentColor,
                        colors = colors,
                        testTag = "settings_translit_spacing_slider",
                        onValueChange = { dpVal ->
                            onUpdateAppearance { current ->
                                current.copy(
                                    visualConfig = current.visualConfig.copy(
                                        transliterationLineSpacingDp = dpVal
                                    )
                                )
                            }
                        }
                    )

                    Text(
                        text = "Transliteration Font Family",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = colors.textPrimary
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(end = 6.dp)
                    ) {
                        items(LyricsFontFamilyOption.entries, key = { it.name }) { family ->
                            val selected = visual.transliterationFontFamily == family
                            Surface(
                                onClick = {
                                    onUpdateAppearance { current ->
                                        current.copy(
                                            visualConfig = current.visualConfig.copy(
                                                transliterationFontFamily = family
                                            )
                                        )
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) accentColor.copy(alpha = 0.2f) else colors.surfaceElevated,
                                border = BorderStroke(1.dp, if (selected) accentColor else colors.cardBorder),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_translit_font_${family.name.lowercase()}")
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = family.displayName,
                                        fontFamily = family.resolveFontFamily(),
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 12.sp,
                                        color = if (selected) accentColor else colors.textPrimary
                                    )
                                }
                            }
                        }
                    }

                    ExperienceSwitchRow(
                        title = "Separate Transliteration Alignment",
                        subtitle = "Align the transliteration line independently from the original script line.",
                        checked = visual.useSeparateTransliterationAlignment,
                        onCheckedChange = { separate ->
                            onUpdateAppearance { current ->
                                current.copy(
                                    visualConfig = current.visualConfig.copy(
                                        useSeparateTransliterationAlignment = separate
                                    )
                                )
                            }
                        },
                        colors = colors,
                        tag = "settings_translit_separate_align_switch"
                    )

                    if (visual.useSeparateTransliterationAlignment) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LyricsTextAlignMode.entries.forEach { align ->
                                val selected = visual.transliterationTextAlignment == align
                                Surface(
                                    onClick = {
                                        onUpdateAppearance { current ->
                                            current.copy(
                                                visualConfig = current.visualConfig.copy(
                                                    transliterationTextAlignment = align
                                                )
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) accentColor.copy(alpha = 0.2f) else colors.surfaceElevated,
                                    border = BorderStroke(1.dp, if (selected) accentColor else colors.cardBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_translit_align_${align.name.lowercase()}")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = align.displayName,
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                            color = if (selected) accentColor else colors.textPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "Transliteration runs 100% offline on-device. Original lyrics and word timestamps are never modified or uploaded.",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 11.sp,
                    color = colors.textMuted
                )
            }
        }
    }
    }
}
