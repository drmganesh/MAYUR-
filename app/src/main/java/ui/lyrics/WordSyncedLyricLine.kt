package ui.lyrics

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.lyrics.IndicTransliterator
import domain.lyrics.LyricWord
import domain.lyrics.LyricsAnimationMath
import domain.lyrics.LyricsAnimationStyle
import domain.lyrics.LyricsAppearanceConfig
import android.os.Build
import androidx.compose.ui.draw.blur
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.withStyle
import domain.lyrics.LyricsFontFamilyOption
import domain.lyrics.LyricsFontWeightOption
import domain.lyrics.LyricsGradientDirection
import domain.lyrics.LyricsGradientMode
import domain.lyrics.LyricsParticleMarker
import domain.lyrics.LyricsPreset
import domain.lyrics.LyricsRevealEffects
import domain.lyrics.applyWordCapitalization
import domain.lyrics.LyricsSyncEngine
import domain.lyrics.LyricsTextAlignMode
import domain.lyrics.LyricsVisualConfig
import domain.lyrics.ParticleKind
import domain.lyrics.SyncedLyricLine
import domain.lyrics.TransliterationDisplayMode
import kotlin.math.roundToInt

internal fun LyricsFontWeightOption.toComposeFontWeight(): FontWeight = when (this) {
    LyricsFontWeightOption.MEDIUM -> FontWeight.Medium
    LyricsFontWeightOption.SEMIBOLD -> FontWeight.SemiBold
    LyricsFontWeightOption.BOLD -> FontWeight.Bold
    LyricsFontWeightOption.EXTRABOLD -> FontWeight.ExtraBold
}

/**
 * Builds the active-word Brush honoring gradient mode, direction, intensity, and word sweep progress.
 */
internal fun buildWordBrush(
    visual: LyricsVisualConfig,
    wordProgress: Float,
    completedColor: Color,
    upcomingColor: Color
): Brush {
    val softEdge = (0.10f + 0.16f * visual.highlightTransitionSmoothness).coerceIn(0.06f, 0.30f)
    val leadStop = (wordProgress * (1f + softEdge) - softEdge).coerceIn(0f, 0.99f)
    val trailStop = (wordProgress * (1f + softEdge)).coerceIn(leadStop + 0.01f, 1f)

    val style = visual.animationStyle
    if (visual.animationEnabled && LyricsRevealEffects.isLightBrushStyle(style)) {
        val k = visual.animationIntensity.coerceIn(0.15f, 1f)
        val p = wordProgress.coerceIn(0f, 1f)
        val accentEnd = lerp(completedColor, Color(visual.gradientEndArgb), 0.72f * k)
        val highlightBeam = lerp(completedColor, Color.White, 0.78f * k)
        when (style) {
            LyricsAnimationStyle.LIGHT_SWEEP -> {
                val center = (p * 1.3f - 0.15f).coerceIn(0.05f, 0.95f)
                val band = 0.18f
                return Brush.horizontalGradient(
                    0f to completedColor.copy(alpha = 0.85f),
                    (center - band).coerceAtLeast(0.01f) to completedColor,
                    center to highlightBeam,
                    (center + band).coerceAtMost(0.99f) to accentEnd,
                    1f to upcomingColor.copy(alpha = upcomingColor.alpha.coerceAtLeast(0.55f))
                )
            }
            LyricsAnimationStyle.SHIMMER_REVEAL -> {
                val center = ((p * 1.6f) % 1.2f - 0.1f).coerceIn(0.04f, 0.96f)
                return Brush.horizontalGradient(
                    0f to completedColor,
                    (center - 0.14f).coerceAtLeast(0.01f) to completedColor,
                    center to Color.White,
                    (center + 0.14f).coerceAtMost(0.99f) to accentEnd,
                    1f to completedColor
                )
            }
            LyricsAnimationStyle.GRADIENT_FLOW -> {
                val g1 = lerp(completedColor, Color(visual.gradientStartArgb), k)
                val g2 = lerp(completedColor, Color(visual.gradientMiddleArgb), k)
                val g3 = lerp(completedColor, Color(visual.gradientEndArgb), k)
                val shift = (p * 220f)
                return Brush.linearGradient(
                    colors = listOf(g1, g2, g3, g1),
                    start = Offset(-shift, 0f),
                    end = Offset(340f - shift, 60f)
                )
            }
            LyricsAnimationStyle.NEON_PULSE -> {
                val pulse = (0.5f + 0.5f * kotlin.math.abs(kotlin.math.sin(p * Math.PI.toFloat() * 3f))) * k
                return Brush.horizontalGradient(
                    0f to lerp(completedColor, highlightBeam, pulse),
                    0.5f to lerp(accentEnd, Color.White, pulse * 0.65f),
                    1f to lerp(completedColor, accentEnd, 0.5f + 0.5f * pulse)
                )
            }
            LyricsAnimationStyle.PROGRESSIVE_REVEAL -> {
                val softStart = (p - 0.18f).coerceIn(0f, 0.95f)
                val softEnd = (p + 0.08f).coerceIn(softStart + 0.02f, 1f)
                return Brush.horizontalGradient(
                    0f to completedColor,
                    softStart to completedColor,
                    softEnd to upcomingColor.copy(alpha = upcomingColor.alpha * 0.45f),
                    1f to upcomingColor.copy(alpha = upcomingColor.alpha * 0.35f)
                )
            }
            LyricsAnimationStyle.SPLIT_REVEAL -> {
                val half = (0.04f + p * 0.48f).coerceIn(0.04f, 0.5f)
                return Brush.horizontalGradient(
                    0f to upcomingColor.copy(alpha = 0.35f),
                    (0.5f - half).coerceAtLeast(0.01f) to completedColor,
                    0.5f to highlightBeam,
                    (0.5f + half).coerceAtMost(0.99f) to completedColor,
                    1f to upcomingColor.copy(alpha = 0.35f)
                )
            }
            LyricsAnimationStyle.RIPPLE_REVEAL -> {
                return Brush.radialGradient(
                    colors = listOf(highlightBeam, completedColor, accentEnd.copy(alpha = 0.72f)),
                    center = Offset(120f, 32f),
                    radius = (40f + p * 260f).coerceAtLeast(40f)
                )
            }
            else -> Unit
        }
    }

    if (visual.gradientMode == LyricsGradientMode.SOLID || visual.gradientIntensity <= 0.02f) {
        return Brush.horizontalGradient(
            0f to completedColor,
            leadStop to completedColor,
            trailStop to upcomingColor,
            1f to upcomingColor
        )
    }

    val intensity = visual.gradientIntensity.coerceIn(0f, 1f)
    val gStart = lerp(completedColor, Color(visual.gradientStartArgb), intensity)
    val gMid = lerp(completedColor, Color(visual.gradientMiddleArgb), intensity)
    val gEnd = lerp(completedColor, Color(visual.gradientEndArgb), intensity)

    return when (visual.gradientMode) {
        LyricsGradientMode.SOLID -> Brush.horizontalGradient(0f to completedColor, 1f to completedColor)
        LyricsGradientMode.LINEAR -> when (visual.gradientDirection) {
            LyricsGradientDirection.HORIZONTAL -> Brush.horizontalGradient(
                0f to gStart,
                leadStop to gEnd,
                trailStop to upcomingColor,
                1f to upcomingColor
            )
            LyricsGradientDirection.VERTICAL -> Brush.verticalGradient(
                0f to gStart,
                0.5f to gMid,
                1f to gEnd
            )
            LyricsGradientDirection.DIAGONAL_DOWN -> Brush.linearGradient(
                colors = listOf(gStart, gEnd),
                start = Offset(0f, 0f),
                end = Offset(220f, 80f)
            )
            LyricsGradientDirection.DIAGONAL_UP -> Brush.linearGradient(
                colors = listOf(gStart, gEnd),
                start = Offset(0f, 80f),
                end = Offset(220f, 0f)
            )
        }
        LyricsGradientMode.RADIAL -> Brush.radialGradient(
            colors = listOf(gStart, gMid, upcomingColor.copy(alpha = upcomingColor.alpha.coerceAtLeast(0.55f))),
            center = Offset((wordProgress * 180f).coerceIn(10f, 180f), 28f),
            radius = 160f + intensity * 80f
        )
        LyricsGradientMode.MULTI_COLOR -> Brush.horizontalGradient(
            0f to gStart,
            (leadStop * 0.5f).coerceAtLeast(0.01f) to gMid,
            leadStop.coerceAtLeast(0.02f) to gEnd,
            trailStop.coerceAtLeast(0.03f) to upcomingColor,
            1f to upcomingColor
        )
    }
}

internal fun buildWordShadow(
    visual: LyricsVisualConfig,
    isActive: Boolean,
    effectiveGlowIntensity: Float,
    fallbackGlowColor: Color? = null
): Shadow? {
    val styleGlowActive = isActive && visual.animationEnabled &&
        LyricsRevealEffects.isGlowEffectStyle(visual.animationStyle)
    val useGlow = (visual.glowEnabled || styleGlowActive) &&
        (!visual.glowActiveWordOnly || isActive) &&
        effectiveGlowIntensity > 0.02f
    if (useGlow) {
        val glowAlpha = (0.45f + 0.50f * effectiveGlowIntensity).coerceIn(0f, 0.95f)
        val glowColor = if (visual.glowEnabled || fallbackGlowColor == null) {
            Color(visual.glowColorArgb)
        } else {
            fallbackGlowColor
        }
        val baseRadius = if (visual.glowEnabled) visual.glowRadiusPx else 18f
        return Shadow(
            color = glowColor.copy(alpha = glowAlpha),
            offset = Offset.Zero,
            blurRadius = (baseRadius * (0.6f + 0.65f * effectiveGlowIntensity)).coerceAtLeast(2f)
        )
    }
    if (visual.shadowEnabled && visual.shadowOpacity > 0.02f) {
        return Shadow(
            color = Color(visual.shadowColorArgb).copy(alpha = visual.shadowOpacity.coerceIn(0f, 1f)),
            offset = Offset(visual.shadowOffsetX, visual.shadowOffsetY),
            blurRadius = visual.shadowBlurPx.coerceAtLeast(0f)
        )
    }
    return null
}

/**
 * Applies blur only on Android 12+ (API 31+) where GPU RenderEffect blur is fast and native;
 * Android 8–11 stay silky smooth using the paired alpha/scale transform fallback.
 */
internal fun Modifier.lyricsBlurIfSupported(blurRadiusDp: Float): Modifier =
    if (blurRadiusDp > 0.25f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        this.blur(blurRadiusDp.dp)
    } else {
        this
    }

/**
 * Builds a single-node [AnnotatedString] for [LETTER_STAGGER] / [WORD_STAGGER] styles
 * with grapheme-safe splitting so Indic scripts render without broken matras.
 */
internal fun buildStaggeredAnnotatedText(
    text: String,
    style: LyricsAnimationStyle,
    progress: Float,
    speed: Float,
    baseColor: Color
): AnnotatedString = buildAnnotatedString {
    if (style == LyricsAnimationStyle.LETTER_STAGGER) {
        val graphemes = LyricsRevealEffects.splitGraphemes(text)
        graphemes.forEachIndexed { idx, cluster ->
            val alpha = LyricsRevealEffects.computeStaggerAlpha(idx, graphemes.size, progress, speed)
            withStyle(SpanStyle(color = baseColor.copy(alpha = baseColor.alpha * alpha))) {
                append(cluster)
            }
        }
    } else {
        val tokens = text.split(Regex("(\\s+)"))
        val wordCount = tokens.count { it.isNotBlank() }.coerceAtLeast(1)
        var wordIdx = 0
        val regex = Regex("\\s+|\\S+")
        regex.findAll(text).forEach { match ->
            val part = match.value
            if (part.isBlank()) {
                append(part)
            } else {
                val alpha = LyricsRevealEffects.computeStaggerAlpha(wordIdx, wordCount, progress, speed)
                withStyle(SpanStyle(color = baseColor.copy(alpha = baseColor.alpha * alpha))) {
                    append(part)
                }
                wordIdx++
            }
        }
    }
}

/**
 * High-performance Apple Music-style lyric line renderer supporting all 27 word-by-word
 * animations, all 32 font pairs, independent active/completed/upcoming word styling,
 * gradients, shadows, glow, alignment, and optional decorative particles/emojis.
 *
 * Performance guarantees:
 * - Only active word-synced lines run transform math, FlowRow layout, and particle Canvas.
 * - Inactive, past, line-only, and plain text lines render as a single lightweight [Text] node.
 * - Single timing authority: `LyricsSyncEngine.findWordHighlightState` driven by Media3/ExoPlayer.
 */
internal fun LyricsFontFamilyOption.resolveFontFamily(): FontFamily = when (this) {
    LyricsFontFamilyOption.OUTFIT -> OutfitFontFamily
    LyricsFontFamilyOption.PLUS_JAKARTA -> PlusJakartaFontFamily
    LyricsFontFamilyOption.SERIF -> FontFamily.Serif
    LyricsFontFamilyOption.SANS_SERIF -> FontFamily.SansSerif
    LyricsFontFamilyOption.MONOSPACE -> FontFamily.Monospace
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun SyncedLyricLineRow(
    line: SyncedLyricLine,
    isCurrent: Boolean,
    isPast: Boolean,
    isSynchronizedDoc: Boolean,
    isSelected: Boolean,
    showSongPartLabel: Boolean,
    currentPositionMs: Long,
    userOffsetMs: Long,
    embeddedOffsetMs: Long,
    appearance: LyricsAppearanceConfig,
    fontFamily: FontFamily,
    highlightColor: Color,
    primaryTextColor: Color,
    mutedTextColor: Color,
    reduceAnimations: Boolean,
    onTap: () -> Unit,
    onTapWord: (LyricWord) -> Unit,
    onDoubleTap: () -> Unit,
    onLongPress: () -> Unit
) {
    val visual = appearance.visualConfig
    val effectiveReduceMotion = reduceAnimations || appearance.reduceMotion
    val resolvedPair = remember(visual.fontPair, visual.useFontPair) {
        if (visual.useFontPair) visual.fontPair.resolve() else null
    }

    val animSpec = if (effectiveReduceMotion) snap<Float>() else spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    val baseWeight = remember(appearance.fontWeight, resolvedPair) {
        resolvedPair?.inactiveWeight ?: appearance.fontWeight.toComposeFontWeight()
    }
    val activeWeight = remember(visual.activeWordWeight, appearance.fontWeight, resolvedPair) {
        visual.activeWordWeight.toComposeFontWeight()
    }

    val customFontFamily = rememberCustomLyricsFontFamily(visual.customFontId)
    val baseFontFamily = customFontFamily ?: resolvedPair?.upcomingFamily ?: fontFamily
    val completedFontFamily = customFontFamily ?: resolvedPair?.completedFamily ?: fontFamily
    val activeFontFamily = customFontFamily ?: resolvedPair?.activeFamily ?: fontFamily
    val supportingFontFamily = customFontFamily ?: resolvedPair?.supportingFamily ?: fontFamily

    val isSecondaryAgent = line.agent != null &&
        (line.agent.equals("v2", ignoreCase = true) || line.agent.equals("v3", ignoreCase = true))
    val baseFontSizeSp = if (line.isBackgroundVocal) (appearance.fontSizeSp * 0.78f).coerceAtLeast(13f) else appearance.fontSizeSp
    val lineHeightSp = baseFontSizeSp * appearance.lineSpacingMultiplier

    val targetScale = when {
        !isSynchronizedDoc || effectiveReduceMotion -> 1f
        isCurrent && line.isBackgroundVocal -> (1f + (appearance.currentLineScale - 1f) * 0.45f)
        isCurrent -> appearance.currentLineScale
        else -> 0.965f
    }
    val animatedScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = animSpec,
        label = "lyricLineScale"
    )

    val inactiveAlpha = appearance.inactiveLineOpacity.coerceIn(
        LyricsAppearanceConfig.MIN_INACTIVE_OPACITY,
        LyricsAppearanceConfig.MAX_INACTIVE_OPACITY
    )
    val targetAlpha = when {
        isSelected -> 1f
        !isSynchronizedDoc -> 0.92f
        isCurrent -> 1f
        isPast -> (inactiveAlpha * 0.85f).coerceIn(0.18f, 0.72f)
        else -> (inactiveAlpha + 0.14f).coerceIn(0.28f, 0.84f)
    }
    val animatedAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = if (effectiveReduceMotion) snap() else tween(220),
        label = "lyricLineAlpha"
    )

    val resolvedCompletedColor = if (visual.useCustomWordColors) {
        Color(visual.completedWordColorArgb).copy(alpha = visual.highlightOpacity.coerceIn(0.25f, 1f))
    } else {
        highlightColor.copy(alpha = visual.highlightOpacity.coerceIn(0.25f, 1f))
    }
    val resolvedActiveBaseColor = if (visual.useCustomWordColors) {
        Color(visual.activeWordColorArgb).copy(alpha = visual.highlightOpacity.coerceIn(0.25f, 1f))
    } else {
        highlightColor.copy(alpha = visual.highlightOpacity.coerceIn(0.25f, 1f))
    }
    val resolvedUpcomingColor = if (visual.useCustomWordColors) {
        Color(visual.upcomingWordColorArgb)
    } else {
        primaryTextColor.copy(alpha = inactiveAlpha.coerceIn(0.28f, 0.65f))
    }

    val animatedLineColor by animateColorAsState(
        targetValue = when {
            !isSynchronizedDoc -> primaryTextColor
            isCurrent -> resolvedActiveBaseColor
            isPast -> if (visual.useCustomWordColors) resolvedCompletedColor.copy(alpha = 0.68f) else mutedTextColor
            else -> if (visual.useCustomWordColors) resolvedUpcomingColor else primaryTextColor
        },
        animationSpec = if (effectiveReduceMotion) snap() else tween(200),
        label = "lyricLineColor"
    )

    val useWordKaraoke = isCurrent && line.hasWordTiming && appearance.wordHighlightEnabled
    val effectiveHorizontalAlign = when {
        isSecondaryAgent && !line.isBackgroundVocal -> Alignment.End
        visual.textAlignment == LyricsTextAlignMode.CENTER -> Alignment.CenterHorizontally
        visual.textAlignment == LyricsTextAlignMode.END -> Alignment.End
        else -> Alignment.Start
    }
    val effectiveTextAlign = when (effectiveHorizontalAlign) {
        Alignment.CenterHorizontally -> TextAlign.Center
        Alignment.End -> TextAlign.End
        else -> TextAlign.Start
    }
    val transformOriginX = when (effectiveHorizontalAlign) {
        Alignment.CenterHorizontally -> 0.5f
        Alignment.End -> 1f
        else -> 0f
    }

    val lineShadow = remember(visual.shadowEnabled, visual.shadowColorArgb, visual.shadowBlurPx, visual.shadowOffsetX, visual.shadowOffsetY, visual.shadowOpacity, visual.glowEnabled, visual.glowActiveWordOnly, visual.glowColorArgb, visual.glowRadiusPx, visual.glowIntensity, isCurrent) {
        buildWordShadow(visual, isActive = isCurrent, effectiveGlowIntensity = visual.glowIntensity)
    }

    val containerModifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .background(
            when {
                isSelected -> highlightColor.copy(alpha = 0.22f)
                isCurrent && appearance.preset == LyricsPreset.KARAOKE -> highlightColor.copy(alpha = 0.10f)
                else -> Color.Transparent
            }
        )
        .combinedClickable(
            onClick = onTap,
            onDoubleClick = onDoubleTap,
            onLongClick = onLongPress
        )
        .padding(
            start = if (line.isBackgroundVocal) 18.dp else 10.dp,
            end = 10.dp,
            top = if (line.isBackgroundVocal) 2.dp else 6.dp,
            bottom = 6.dp
        )
        .graphicsLayer {
            scaleX = animatedScale
            scaleY = animatedScale
            alpha = animatedAlpha
            transformOrigin = TransformOrigin(transformOriginX, 0.5f)
        }
        .testTag(if (isCurrent) "lyrics_active_line_${line.index}" else "lyrics_line_${line.index}")

    Column(
        modifier = containerModifier,
        horizontalAlignment = effectiveHorizontalAlign
    ) {
        if (showSongPartLabel && !line.songPart.isNullOrBlank()) {
            Text(
                text = line.songPart.uppercase(),
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                letterSpacing = 1.1.sp,
                color = highlightColor.copy(alpha = 0.78f),
                modifier = Modifier.padding(bottom = 3.dp)
            )
        }

        val hasIndicContent = remember(line.text) {
            IndicTransliterator.containsIndicScript(line.text)
        }
        val effectiveTranslitMode = if (visual.transliterationEnabled && hasIndicContent) {
            visual.transliterationDisplayMode
        } else {
            TransliterationDisplayMode.ORIGINAL
        }
        val shouldCapitalizeTranslitNaturally = visual.wordCapitalization == domain.lyrics.LyricsWordCapitalization.ORIGINAL
        val transliteratedLineText = remember(
            effectiveTranslitMode,
            line.text,
            visual.transliterationLanguage,
            shouldCapitalizeTranslitNaturally
        ) {
            if (effectiveTranslitMode == TransliterationDisplayMode.ORIGINAL) null
            else IndicTransliterator.transliterate(
                text = line.text,
                language = visual.transliterationLanguage,
                capitalizeEachWord = shouldCapitalizeTranslitNaturally
            )
        }
        val transliteratedWordTexts = remember(
            effectiveTranslitMode,
            line.words,
            line.text,
            visual.transliterationLanguage,
            shouldCapitalizeTranslitNaturally
        ) {
            if (effectiveTranslitMode == TransliterationDisplayMode.ORIGINAL || !line.hasWordTiming) null
            else IndicTransliterator.transliterateWordsAligned(
                words = line.words,
                lineText = line.text,
                language = visual.transliterationLanguage,
                capitalizeEachWord = shouldCapitalizeTranslitNaturally
            )
        }

        val activeFontStyle = if (line.isBackgroundVocal) {
            if (visual.italicSupporting) FontStyle.Italic else FontStyle.Normal
        } else if (visual.italicActiveWord || (resolvedPair?.italicActiveDefault == true)) {
            FontStyle.Italic
        } else {
            FontStyle.Normal
        }
        val supportingStyle = if (line.isBackgroundVocal && visual.italicSupporting) FontStyle.Italic else FontStyle.Normal
        val animEnabledForLine = visual.animationEnabled && !effectiveReduceMotion &&
            visual.animationStyle != LyricsAnimationStyle.CLASSIC

        val activeShadow = remember(visual.shadowEnabled, visual.shadowColorArgb, visual.shadowBlurPx, visual.shadowOffsetX, visual.shadowOffsetY, visual.shadowOpacity, visual.glowEnabled, visual.glowActiveWordOnly, visual.glowColorArgb, visual.glowRadiusPx, visual.glowIntensity) {
            buildWordShadow(visual, isActive = true, effectiveGlowIntensity = visual.glowIntensity)
        }
        val inactiveShadow = remember(visual.shadowEnabled, visual.shadowColorArgb, visual.shadowBlurPx, visual.shadowOffsetX, visual.shadowOffsetY, visual.shadowOpacity, visual.glowEnabled, visual.glowActiveWordOnly, visual.glowColorArgb, visual.glowRadiusPx, visual.glowIntensity) {
            buildWordShadow(visual, isActive = false, effectiveGlowIntensity = visual.glowIntensity)
        }

        // Primary displayed text/words: either Original Script or English Transliteration
        val primaryLineText = if (effectiveTranslitMode == TransliterationDisplayMode.ENGLISH_TRANSLITERATION && transliteratedLineText != null) {
            transliteratedLineText
        } else {
            line.text
        }
        val primaryWordTexts = if (effectiveTranslitMode == TransliterationDisplayMode.ENGLISH_TRANSLITERATION && transliteratedWordTexts != null) {
            transliteratedWordTexts
        } else {
            null
        }

        if (useWordKaraoke) {
            val wordState = LyricsSyncEngine.findWordHighlightState(
                line = line,
                playbackPositionMs = currentPositionMs,
                userOffsetMs = userOffsetMs,
                embeddedOffsetMs = embeddedOffsetMs
            )

            if (effectiveReduceMotion || (!visual.animationEnabled && visual.gradientMode == LyricsGradientMode.SOLID)) {
                val staticAnnotated = buildAnnotatedString {
                    var nextWordStartsNew = true
                    line.words.forEachIndexed { idx, word ->
                        val isDone = idx < wordState.activeWordIndex
                        val isActiveWord = idx == wordState.activeWordIndex
                        val color = when {
                            isDone -> resolvedCompletedColor
                            isActiveWord -> lerp(
                                resolvedUpcomingColor,
                                resolvedActiveBaseColor,
                                wordState.activeWordProgress.coerceIn(0.35f, 1f)
                            )
                            else -> resolvedUpcomingColor
                        }
                        val sizeMult = when {
                            isActiveWord -> visual.activeWordSizeMultiplier
                            isDone -> visual.completedWordSizeMultiplier
                            else -> visual.upcomingWordSizeMultiplier
                        }
                        val rawDisplay = primaryWordTexts?.getOrNull(idx) ?: word.displayText
                        val start = length
                        append(
                            applyWordCapitalization(
                                text = rawDisplay,
                                mode = visual.wordCapitalization,
                                capitalizeFirstLetter = nextWordStartsNew
                            )
                        )
                        nextWordStartsNew = word.trailingWhitespace.isNotEmpty()
                        addStyle(
                            SpanStyle(
                                color = color,
                                fontSize = (baseFontSizeSp * sizeMult).sp,
                                fontFamily = when {
                                    isActiveWord -> activeFontFamily
                                    isDone -> completedFontFamily
                                    else -> baseFontFamily
                                },
                                fontWeight = if (isDone || isActiveWord) activeWeight else baseWeight,
                                fontStyle = if (isActiveWord) activeFontStyle else supportingStyle,
                                letterSpacing = (visual.letterSpacingSp + (resolvedPair?.activeLetterSpacingSp ?: 0f)).sp,
                                shadow = if (isActiveWord) activeShadow else inactiveShadow
                            ),
                            start,
                            length
                        )
                    }
                }
                Text(
                    text = staticAnnotated,
                    lineHeight = lineHeightSp.sp,
                    textAlign = effectiveTextAlign,
                    modifier = Modifier.testTag(
                        if (effectiveTranslitMode == TransliterationDisplayMode.ENGLISH_TRANSLITERATION) {
                            "lyrics_translit_line_${line.index}"
                        } else {
                            "lyrics_word_synced_line_${line.index}"
                        }
                    )
                )
            } else {
                // Group adjacent syllables belonging to the same word (no trailing whitespace)
                val wordGroups = remember(line.words) {
                    val groups = mutableListOf<List<Pair<Int, LyricWord>>>()
                    var current = mutableListOf<Pair<Int, LyricWord>>()
                    line.words.forEachIndexed { idx, w ->
                        current.add(idx to w)
                        if (w.trailingWhitespace.isNotEmpty() || idx == line.words.lastIndex) {
                            groups.add(current)
                            current = mutableListOf()
                        }
                    }
                    groups
                }

                val particles = if (animEnabledForLine) {
                    LyricsAnimationMath.computeEffectParticles(
                        style = visual.animationStyle,
                        activeWordIndex = wordState.activeWordIndex,
                        wordCount = line.words.size,
                        wordProgress = wordState.activeWordProgress,
                        config = visual,
                        lineText = primaryLineText,
                        reduceMotion = effectiveReduceMotion
                    )
                } else emptyList()

                Box(modifier = Modifier.fillMaxWidth()) {
                    if (particles.isNotEmpty()) {
                        LyricsWordParticleOverlay(
                            particles = particles,
                            accentColor = resolvedActiveBaseColor,
                            secondaryColor = Color(visual.gradientEndArgb),
                            modifier = Modifier.matchParentSize()
                        )
                    }

                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(
                                if (effectiveTranslitMode == TransliterationDisplayMode.ENGLISH_TRANSLITERATION) {
                                    "lyrics_translit_line_${line.index}"
                                } else {
                                    "lyrics_word_synced_line_${line.index}"
                                }
                            ),
                        horizontalArrangement = Arrangement.spacedBy(
                            space = visual.activeWordSpacingDp.dp,
                            alignment = when (effectiveHorizontalAlign) {
                                Alignment.CenterHorizontally -> Alignment.CenterHorizontally
                                Alignment.End -> Alignment.End
                                else -> Alignment.Start
                            }
                        )
                    ) {
                        wordGroups.forEach { syllableGroup ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                syllableGroup.forEachIndexed { syllableIdx, (wordIdx, word) ->
                                    val isDone = wordIdx < wordState.activeWordIndex ||
                                        (wordIdx == wordState.activeWordIndex && wordState.activeWordProgress >= 0.995f)
                                    val isActiveWord = wordIdx == wordState.activeWordIndex && !isDone
                                    val wordProgress = if (isActiveWord) wordState.activeWordProgress.coerceIn(0f, 1f) else if (isDone) 1f else 0f

                                    val transform = if (animEnabledForLine) {
                                        LyricsAnimationMath.computeWordTransform(
                                            style = visual.animationStyle,
                                            wordIndex = wordIdx,
                                            wordCount = line.words.size,
                                            activeWordIndex = wordState.activeWordIndex,
                                            wordProgress = wordState.activeWordProgress,
                                            config = visual,
                                            reduceMotion = effectiveReduceMotion
                                        )
                                    } else {
                                        domain.lyrics.WordAnimationTransform.IDENTITY
                                    }

                                    val wordFontSizeSp = baseFontSizeSp * when {
                                        isActiveWord -> visual.activeWordSizeMultiplier + visual.activeWordEmphasis * 0.04f
                                        isDone -> visual.completedWordSizeMultiplier
                                        else -> visual.upcomingWordSizeMultiplier
                                    }
                                    val wordLetterSpacing = (
                                        visual.letterSpacingSp + (
                                            if (isActiveWord) resolvedPair?.activeLetterSpacingSp ?: 0f
                                            else resolvedPair?.inactiveLetterSpacingSp ?: 0f
                                            )
                                        ).sp
                                    val wordFontFamily = when {
                                        line.isBackgroundVocal -> supportingFontFamily
                                        isActiveWord -> activeFontFamily
                                        isDone -> completedFontFamily
                                        else -> baseFontFamily
                                    }

                                    val effectiveWordGlow = if (isActiveWord) {
                                        LyricsRevealEffects.computeEffectiveGlowIntensity(
                                            style = visual.animationStyle,
                                            progress = wordProgress,
                                            intensity = visual.animationIntensity,
                                            baseGlow = visual.glowIntensity,
                                            reduceMotion = effectiveReduceMotion
                                        )
                                    } else visual.glowIntensity
                                    val wordBlurDp = if (isActiveWord && animEnabledForLine) {
                                        LyricsRevealEffects.computeBlurRadiusDp(
                                            style = visual.animationStyle,
                                            progress = wordProgress,
                                            intensity = visual.animationIntensity,
                                            reduceMotion = effectiveReduceMotion
                                        )
                                    } else 0f
                                    val resolvedActiveWordShadow = if (isActiveWord) {
                                        buildWordShadow(
                                            visual = visual,
                                            isActive = true,
                                            effectiveGlowIntensity = effectiveWordGlow,
                                            fallbackGlowColor = resolvedActiveBaseColor
                                        )
                                    } else inactiveShadow

                                    val textStyle = if (isActiveWord) {
                                        TextStyle(
                                            fontFamily = wordFontFamily,
                                            fontSize = wordFontSizeSp.sp,
                                            lineHeight = lineHeightSp.sp,
                                            fontWeight = activeWeight,
                                            fontStyle = activeFontStyle,
                                            letterSpacing = wordLetterSpacing,
                                            shadow = resolvedActiveWordShadow,
                                            brush = buildWordBrush(
                                                visual = visual,
                                                wordProgress = wordProgress,
                                                completedColor = resolvedActiveBaseColor,
                                                upcomingColor = resolvedUpcomingColor
                                            )
                                        )
                                    } else {
                                        TextStyle(
                                            fontFamily = wordFontFamily,
                                            fontSize = wordFontSizeSp.sp,
                                            lineHeight = lineHeightSp.sp,
                                            fontWeight = if (isDone) activeWeight else baseWeight,
                                            fontStyle = supportingStyle,
                                            letterSpacing = wordLetterSpacing,
                                            shadow = inactiveShadow,
                                            color = if (isDone) resolvedCompletedColor else resolvedUpcomingColor
                                        )
                                    }

                                    val rawDisplay = primaryWordTexts?.getOrNull(wordIdx) ?: word.displayText
                                    val capitalizedDisplay = applyWordCapitalization(
                                        text = rawDisplay,
                                        mode = visual.wordCapitalization,
                                        capitalizeFirstLetter = syllableIdx == 0
                                    )
                                    val finalDisplay = if (isActiveWord && animEnabledForLine &&
                                        LyricsRevealEffects.isTypingStyle(visual.animationStyle)
                                    ) {
                                        LyricsRevealEffects.computeRevealedText(
                                            text = capitalizedDisplay,
                                            style = visual.animationStyle,
                                            progress = wordProgress,
                                            speed = visual.animationSpeed,
                                            reduceMotion = effectiveReduceMotion
                                        )
                                    } else capitalizedDisplay

                                    Box(
                                        modifier = Modifier
                                            .graphicsLayer {
                                                translationX = transform.translationX
                                                translationY = transform.translationY
                                                scaleX = transform.scaleX
                                                scaleY = transform.scaleY
                                                rotationX = transform.rotationX
                                                rotationY = transform.rotationY
                                                rotationZ = transform.rotationZ
                                                alpha = transform.alphaMultiplier
                                                cameraDistance = transform.cameraDistanceFactor * density
                                                transformOrigin = TransformOrigin(0.5f, 0.7f)
                                            }
                                            .lyricsBlurIfSupported(wordBlurDp)
                                            .combinedClickable(
                                                onClick = { onTapWord(word) },
                                                onDoubleClick = onDoubleTap,
                                                onLongClick = onLongPress
                                            )
                                            .testTag("lyrics_word_${line.index}_${wordIdx}")
                                    ) {
                                        if (isActiveWord && animEnabledForLine &&
                                            visual.animationStyle == LyricsAnimationStyle.LETTER_STAGGER
                                        ) {
                                            Text(
                                                text = buildStaggeredAnnotatedText(
                                                    text = finalDisplay,
                                                    style = visual.animationStyle,
                                                    progress = wordProgress,
                                                    speed = visual.animationSpeed,
                                                    baseColor = resolvedActiveBaseColor
                                                ),
                                                style = textStyle.copy(brush = null)
                                            )
                                        } else {
                                            Text(
                                                text = finalDisplay,
                                                style = textStyle
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else if (isCurrent && isSynchronizedDoc && animEnabledForLine) {
            val lineProgress = if (line.isTimed) {
                val effectivePos = LyricsSyncEngine.effectivePositionMs(currentPositionMs, userOffsetMs, embeddedOffsetMs)
                val lineDuration = (line.endTimeMs - line.startTimeMs).coerceAtLeast(1L)
                when {
                    effectivePos <= line.startTimeMs -> 0f
                    effectivePos >= line.endTimeMs -> 1f
                    else -> ((effectivePos - line.startTimeMs).toFloat() / lineDuration.toFloat()).coerceIn(0f, 1f)
                }
            } else 0f

            val lineTransform = LyricsAnimationMath.computeWordTransform(
                style = visual.animationStyle,
                wordIndex = 0,
                wordCount = 1,
                activeWordIndex = 0,
                wordProgress = lineProgress,
                config = visual,
                reduceMotion = effectiveReduceMotion
            )
            val lineParticles = LyricsAnimationMath.computeEffectParticles(
                style = visual.animationStyle,
                activeWordIndex = 0,
                wordCount = 1,
                wordProgress = lineProgress,
                config = visual,
                lineText = primaryLineText,
                reduceMotion = effectiveReduceMotion
            )
            val resolvedLineFamily = if (line.isBackgroundVocal) supportingFontFamily else activeFontFamily
            val resolvedLetterSpacing = (visual.letterSpacingSp + (resolvedPair?.activeLetterSpacingSp ?: 0f)).sp
            val effectiveLineGlow = LyricsRevealEffects.computeEffectiveGlowIntensity(
                style = visual.animationStyle,
                progress = lineProgress,
                intensity = visual.animationIntensity,
                baseGlow = visual.glowIntensity,
                reduceMotion = effectiveReduceMotion
            )
            val lineBlurDp = LyricsRevealEffects.computeBlurRadiusDp(
                style = visual.animationStyle,
                progress = lineProgress,
                intensity = visual.animationIntensity,
                reduceMotion = effectiveReduceMotion
            )
            val resolvedLineShadow = buildWordShadow(
                visual = visual,
                isActive = true,
                effectiveGlowIntensity = effectiveLineGlow,
                fallbackGlowColor = resolvedActiveBaseColor
            )
            val usesLineBrush = (visual.gradientMode != LyricsGradientMode.SOLID && visual.gradientIntensity > 0.02f) ||
                LyricsRevealEffects.isLightBrushStyle(visual.animationStyle)
            val lineTextStyle = if (usesLineBrush) {
                TextStyle(
                    fontFamily = resolvedLineFamily,
                    fontSize = baseFontSizeSp.sp,
                    lineHeight = lineHeightSp.sp,
                    fontWeight = activeWeight,
                    fontStyle = activeFontStyle,
                    letterSpacing = resolvedLetterSpacing,
                    shadow = resolvedLineShadow,
                    brush = buildWordBrush(
                        visual = visual,
                        wordProgress = lineProgress,
                        completedColor = resolvedActiveBaseColor,
                        upcomingColor = resolvedUpcomingColor
                    )
                )
            } else {
                TextStyle(
                    fontFamily = resolvedLineFamily,
                    fontSize = baseFontSizeSp.sp,
                    lineHeight = lineHeightSp.sp,
                    fontWeight = activeWeight,
                    fontStyle = activeFontStyle,
                    letterSpacing = resolvedLetterSpacing,
                    shadow = resolvedLineShadow,
                    color = animatedLineColor
                )
            }

            val capitalizedLineText = applyWordCapitalization(primaryLineText, visual.wordCapitalization)
            val projectedLineText = if (LyricsRevealEffects.isTypingStyle(visual.animationStyle)) {
                LyricsRevealEffects.computeRevealedText(
                    text = capitalizedLineText,
                    style = visual.animationStyle,
                    progress = lineProgress,
                    speed = visual.animationSpeed,
                    reduceMotion = effectiveReduceMotion
                )
            } else capitalizedLineText

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("lyrics_animated_line_${line.index}"),
                contentAlignment = when (effectiveHorizontalAlign) {
                    Alignment.CenterHorizontally -> Alignment.Center
                    Alignment.End -> Alignment.CenterEnd
                    else -> Alignment.CenterStart
                }
            ) {
                if (lineParticles.isNotEmpty()) {
                    LyricsWordParticleOverlay(
                        particles = lineParticles,
                        accentColor = resolvedActiveBaseColor,
                        secondaryColor = Color(visual.gradientEndArgb),
                        modifier = Modifier.matchParentSize()
                    )
                }
                val textModifier = Modifier
                    .graphicsLayer {
                        translationX = lineTransform.translationX
                        translationY = lineTransform.translationY
                        scaleX = lineTransform.scaleX
                        scaleY = lineTransform.scaleY
                        rotationX = lineTransform.rotationX
                        rotationY = lineTransform.rotationY
                        rotationZ = lineTransform.rotationZ
                        alpha = lineTransform.alphaMultiplier
                        cameraDistance = lineTransform.cameraDistanceFactor * density
                        transformOrigin = TransformOrigin(transformOriginX, 0.5f)
                    }
                    .lyricsBlurIfSupported(lineBlurDp)
                    .testTag(
                        if (effectiveTranslitMode == TransliterationDisplayMode.ENGLISH_TRANSLITERATION) {
                            "lyrics_translit_line_${line.index}"
                        } else {
                            "lyrics_animated_line_text_${line.index}"
                        }
                    )

                if (LyricsRevealEffects.isStaggerStyle(visual.animationStyle) && !effectiveReduceMotion) {
                    Text(
                        text = buildStaggeredAnnotatedText(
                            text = projectedLineText,
                            style = visual.animationStyle,
                            progress = lineProgress,
                            speed = visual.animationSpeed,
                            baseColor = animatedLineColor
                        ),
                        style = lineTextStyle.copy(brush = null),
                        textAlign = effectiveTextAlign,
                        modifier = textModifier
                    )
                } else {
                    Text(
                        text = projectedLineText,
                        style = lineTextStyle,
                        textAlign = effectiveTextAlign,
                        modifier = textModifier
                    )
                }
            }
        } else {
            Text(
                text = applyWordCapitalization(primaryLineText, visual.wordCapitalization),
                fontFamily = if (line.isBackgroundVocal) supportingFontFamily else baseFontFamily,
                fontSize = baseFontSizeSp.sp,
                lineHeight = lineHeightSp.sp,
                fontWeight = if (isCurrent) activeWeight else baseWeight,
                fontStyle = if (line.isBackgroundVocal && visual.italicSupporting) FontStyle.Italic else FontStyle.Normal,
                letterSpacing = (visual.letterSpacingSp + (resolvedPair?.inactiveLetterSpacingSp ?: 0f)).sp,
                style = TextStyle(shadow = lineShadow),
                color = animatedLineColor,
                textAlign = effectiveTextAlign,
                modifier = if (effectiveTranslitMode == TransliterationDisplayMode.ENGLISH_TRANSLITERATION) {
                    Modifier.testTag("lyrics_translit_line_${line.index}")
                } else {
                    Modifier
                }
            )
        }

        // Secondary English Transliteration line in BOTH mode with independent font, size, spacing, and alignment
        if (effectiveTranslitMode == TransliterationDisplayMode.BOTH && transliteratedLineText != null) {
            val translitFontFamily = remember(visual.transliterationFontFamily) {
                visual.transliterationFontFamily.resolveFontFamily()
            }
            val translitFontSizeSp = (baseFontSizeSp * visual.transliterationFontSizeMultiplier.coerceIn(0.60f, 1.40f))
                .coerceIn(11f, 34f)
            val translitLineHeightSp = translitFontSizeSp * appearance.lineSpacingMultiplier
            val translitAlignMode = if (visual.useSeparateTransliterationAlignment) {
                visual.transliterationTextAlignment
            } else {
                visual.textAlignment
            }
            val translitTextAlign = when {
                isSecondaryAgent && !line.isBackgroundVocal && !visual.useSeparateTransliterationAlignment -> TextAlign.End
                translitAlignMode == LyricsTextAlignMode.CENTER -> TextAlign.Center
                translitAlignMode == LyricsTextAlignMode.END -> TextAlign.End
                else -> TextAlign.Start
            }
            val translitHorizontalAlign = when (translitTextAlign) {
                TextAlign.Center -> Alignment.CenterHorizontally
                TextAlign.End -> Alignment.End
                else -> Alignment.Start
            }

            Spacer(modifier = Modifier.height(visual.transliterationLineSpacingDp.coerceIn(0f, 20f).dp))

            if (useWordKaraoke && transliteratedWordTexts != null && transliteratedWordTexts.size == line.words.size) {
                val wordState = LyricsSyncEngine.findWordHighlightState(
                    line = line,
                    playbackPositionMs = currentPositionMs,
                    userOffsetMs = userOffsetMs,
                    embeddedOffsetMs = embeddedOffsetMs
                )
                val translitAnnotated = buildAnnotatedString {
                    var nextWordStartsNew = true
                    transliteratedWordTexts.forEachIndexed { idx, wText ->
                        val isDone = idx < wordState.activeWordIndex
                        val isActiveWord = idx == wordState.activeWordIndex
                        val color = when {
                            isDone -> resolvedCompletedColor.copy(alpha = (resolvedCompletedColor.alpha * 0.88f).coerceIn(0.3f, 1f))
                            isActiveWord -> lerp(
                                resolvedUpcomingColor,
                                resolvedActiveBaseColor,
                                wordState.activeWordProgress.coerceIn(0.45f, 1f)
                            )
                            else -> resolvedUpcomingColor.copy(alpha = (resolvedUpcomingColor.alpha * 0.9f).coerceIn(0.25f, 0.82f))
                        }
                        val start = length
                        append(
                            applyWordCapitalization(
                                text = wText,
                                mode = visual.wordCapitalization,
                                capitalizeFirstLetter = nextWordStartsNew
                            )
                        )
                        nextWordStartsNew = line.words[idx].trailingWhitespace.isNotEmpty()
                        addStyle(
                            SpanStyle(
                                color = color,
                                fontSize = translitFontSizeSp.sp,
                                fontFamily = translitFontFamily,
                                fontWeight = if (isActiveWord || isDone) FontWeight.SemiBold else FontWeight.Normal,
                                letterSpacing = 0.2.sp
                            ),
                            start,
                            length
                        )
                    }
                }
                Text(
                    text = translitAnnotated,
                    lineHeight = translitLineHeightSp.sp,
                    textAlign = translitTextAlign,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(translitHorizontalAlign)
                        .testTag("lyrics_translit_line_${line.index}")
                )
            } else {
                Text(
                    text = applyWordCapitalization(transliteratedLineText, visual.wordCapitalization),
                    fontFamily = translitFontFamily,
                    fontSize = translitFontSizeSp.sp,
                    lineHeight = translitLineHeightSp.sp,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                    color = animatedLineColor.copy(alpha = if (isCurrent) 0.88f else 0.76f),
                    textAlign = translitTextAlign,
                    letterSpacing = 0.2.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(translitHorizontalAlign)
                        .testTag("lyrics_translit_line_${line.index}")
                )
            }
        }
    }
}

/**
 * Lightweight behind-line particle / DNA rung / shard / emoji decoration renderer.
 * Draws strictly as a separate decorative layer so original lyric text is never modified.
 */
@Composable
internal fun LyricsWordParticleOverlay(
    particles: List<LyricsParticleMarker>,
    accentColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier) {
        val widthPx = constraints.maxWidth.coerceAtLeast(1).toFloat()
        val heightPx = constraints.maxHeight.coerceAtLeast(1).toFloat()
        val hasCanvasMarkers = remember(particles) { particles.any { it.kind != ParticleKind.EMOJI } }
        if (hasCanvasMarkers) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                val baseR = minOf(w, h).coerceAtLeast(16f)
                particles.forEachIndexed { idx, p ->
                    if (p.kind == ParticleKind.EMOJI) return@forEachIndexed
                    val c = if (idx % 2 == 0) accentColor else secondaryColor
                    val x = p.nx * w
                    val y = p.ny * h
                    when (p.kind) {
                        ParticleKind.DOT -> {
                            drawCircle(
                                color = c.copy(alpha = p.alpha.coerceIn(0f, 0.9f)),
                                radius = (p.radiusFraction * baseR).coerceIn(2f, 9f),
                                center = Offset(x, y)
                            )
                        }
                        ParticleKind.RING_LINE -> {
                            val tx = p.targetNx * w
                            val ty = p.targetNy * h
                            drawLine(
                                color = accentColor.copy(alpha = p.alpha.coerceIn(0f, 0.7f)),
                                start = Offset(x, y),
                                end = Offset(tx, ty),
                                strokeWidth = 2.2f
                            )
                            drawCircle(
                                color = accentColor.copy(alpha = (p.alpha + 0.15f).coerceIn(0f, 0.85f)),
                                radius = 3.2f,
                                center = Offset(x, y)
                            )
                            drawCircle(
                                color = secondaryColor.copy(alpha = (p.alpha + 0.15f).coerceIn(0f, 0.85f)),
                                radius = 3.2f,
                                center = Offset(tx, ty)
                            )
                        }
                        ParticleKind.SHARD -> {
                            val r = (p.radiusFraction * baseR).coerceIn(3f, 12f)
                            drawRoundRect(
                                color = c.copy(alpha = p.alpha.coerceIn(0f, 0.8f)),
                                topLeft = Offset(x - r * 0.5f, y - r * 0.25f),
                                size = Size(r, r * 0.5f),
                                cornerRadius = CornerRadius(2f, 2f)
                            )
                        }
                        ParticleKind.EMOJI -> Unit
                    }
                }
            }
        }

        // Restrained decorative emoji overlay (never injected into lyric text)
        particles.forEach { p ->
            if (p.kind == ParticleKind.EMOJI && p.emoji.isNotEmpty()) {
                val fontSp = (13f * (p.radiusFraction / 0.20f).coerceIn(0.6f, 1.6f)).sp
                Text(
                    text = p.emoji,
                    fontSize = fontSp,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset {
                            IntOffset(
                                x = (p.nx * widthPx - 14f).roundToInt().coerceIn(0, (widthPx - 24f).roundToInt().coerceAtLeast(0)),
                                y = (p.ny * heightPx - 12f).roundToInt().coerceIn(-8, (heightPx).roundToInt().coerceAtLeast(0))
                            )
                        }
                        .graphicsLayer { alpha = p.alpha.coerceIn(0f, 0.92f) }
                )
            }
        }
    }
}
