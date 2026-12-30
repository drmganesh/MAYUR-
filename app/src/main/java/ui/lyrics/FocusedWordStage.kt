package ui.lyrics

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FormatAlignLeft
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.lyrics.FocusedWordState
import domain.lyrics.LyricsAnimationMath
import domain.lyrics.LyricsAnimationStyle
import domain.lyrics.LyricsAppearanceConfig
import domain.lyrics.LyricsTextAlignMode
import domain.lyrics.LyricsVisualConfig
import domain.lyrics.WordAnimationTransform
import domain.lyrics.applyWordCapitalization

/**
 * Builds a crisp word-swap transition keyed strictly by the selected animation style and speed.
 * Uses brief non-overlapping timing so two complete words do not stack awkwardly.
 */
internal fun focusedWordContentTransform(
    style: LyricsAnimationStyle,
    visual: LyricsVisualConfig,
    reduceMotion: Boolean,
    isPlaying: Boolean
): ContentTransform {
    if (reduceMotion || !visual.animationEnabled || !isPlaying || style == LyricsAnimationStyle.CLASSIC) {
        return fadeIn(animationSpec = if (reduceMotion || !isPlaying) snap() else tween(90)) togetherWith
            fadeOut(animationSpec = if (reduceMotion || !isPlaying) snap() else tween(60))
    }
    val speed = visual.animationSpeed.coerceIn(LyricsVisualConfig.MIN_ANIM_SPEED, LyricsVisualConfig.MAX_ANIM_SPEED)
    val inMs = (150f / speed).toInt().coerceIn(75, 220)
    val outMs = (85f / speed).toInt().coerceIn(45, 130)

    val enter = when (style) {
        LyricsAnimationStyle.TOWER,
        LyricsAnimationStyle.TORNADO,
        LyricsAnimationStyle.HELIX,
        LyricsAnimationStyle.DNA -> fadeIn(tween(inMs)) + slideInVertically(tween(inMs)) { it / 3 }
        LyricsAnimationStyle.POP,
        LyricsAnimationStyle.LENS,
        LyricsAnimationStyle.FISHEYE,
        LyricsAnimationStyle.FISHEYE_EMOJI,
        LyricsAnimationStyle.TUNNEL,
        LyricsAnimationStyle.FIREWORKS -> fadeIn(tween(inMs)) + scaleIn(tween(inMs), initialScale = 0.78f)
        LyricsAnimationStyle.SHATTER,
        LyricsAnimationStyle.CUBE,
        LyricsAnimationStyle.WALL -> fadeIn(tween(inMs)) + scaleIn(tween(inMs), initialScale = 1.16f)
        else -> fadeIn(tween(inMs)) + scaleIn(tween(inMs), initialScale = 0.90f)
    }

    val exit = when (style) {
        LyricsAnimationStyle.TOWER,
        LyricsAnimationStyle.TORNADO -> fadeOut(tween(outMs)) + slideOutVertically(tween(outMs)) { -it / 4 }
        LyricsAnimationStyle.TUNNEL,
        LyricsAnimationStyle.BLACK_HOLE -> fadeOut(tween(outMs)) + scaleOut(tween(outMs), targetScale = 0.72f)
        else -> fadeOut(tween(outMs))
    }

    return ContentTransform(
        targetContentEnter = enter,
        initialContentExit = exit,
        sizeTransform = SizeTransform(clip = false)
    )
}

/**
 * Focused Word Animation stage displaying ONLY the single currently active word
 * strictly synchronized to Media3/ExoPlayer playback position.
 *
 * Reuses MAYUR's existing [LyricsAnimationMath], [LyricsWordParticleOverlay],
 * [buildWordBrush], [buildWordShadow], and [LyricsFontPairId.resolve] — zero duplicate renderer.
 */
@Composable
fun FocusedWordStage(
    focusedWord: FocusedWordState?,
    appearance: LyricsAppearanceConfig,
    fontFamily: FontFamily,
    highlightColor: Color,
    primaryTextColor: Color,
    secondaryTextColor: Color,
    isPlaying: Boolean,
    reduceAnimations: Boolean,
    onExitFocusedMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visual = appearance.visualConfig
    val effectiveReduceMotion = reduceAnimations || appearance.reduceMotion
    val resolvedPair = remember(visual.fontPair, visual.useFontPair) {
        if (visual.useFontPair) visual.fontPair.resolve() else null
    }

    val boxAlignment = when (visual.textAlignment) {
        LyricsTextAlignMode.START -> Alignment.CenterStart
        LyricsTextAlignMode.CENTER -> Alignment.Center
        LyricsTextAlignMode.END -> Alignment.CenterEnd
    }
    val textAlign = when (visual.textAlignment) {
        LyricsTextAlignMode.START -> TextAlign.Start
        LyricsTextAlignMode.CENTER -> TextAlign.Center
        LyricsTextAlignMode.END -> TextAlign.End
    }
    val transformOriginX = when (visual.textAlignment) {
        LyricsTextAlignMode.START -> 0f
        LyricsTextAlignMode.CENTER -> 0.5f
        LyricsTextAlignMode.END -> 1f
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("focused_word_stage")
    ) {
        val viewportWidthPx = constraints.maxWidth.coerceAtLeast(1).toFloat()
        val viewportHeightPx = constraints.maxHeight.coerceAtLeast(1).toFloat()

        val activeBaseColor = if (visual.useCustomWordColors) {
            Color(visual.activeWordColorArgb).copy(alpha = visual.highlightOpacity.coerceIn(0.25f, 1f))
        } else {
            highlightColor.copy(alpha = visual.highlightOpacity.coerceIn(0.25f, 1f))
        }
        val sweepTrailColor = if (visual.useCustomWordColors) {
            Color(visual.upcomingWordColorArgb).copy(alpha = 0.72f)
        } else {
            primaryTextColor.copy(alpha = 0.42f)
        }

        // Single prominent word display honoring user positioning & alignment
        Box(
            modifier = Modifier
                .fillMaxWidth(visual.contentWidthFraction.coerceIn(0.65f, 1f))
                .widthIn(max = 680.dp)
                .align(boxAlignment)
                .padding(horizontal = 24.dp)
                .graphicsLayer {
                    translationX = viewportWidthPx * visual.horizontalOffsetFraction
                    translationY = viewportHeightPx * visual.verticalPositionFraction
                },
            contentAlignment = boxAlignment
        ) {
            // contentKey = wordKey ensures transitions fire ONLY when the active word changes
            // — never restarting repeatedly during frequent Media3 position ticks.
            AnimatedContent(
                targetState = focusedWord,
                contentKey = { it?.wordKey ?: "focused_empty" },
                transitionSpec = {
                    focusedWordContentTransform(
                        style = visual.animationStyle,
                        visual = visual,
                        reduceMotion = effectiveReduceMotion,
                        isPlaying = isPlaying
                    )
                },
                label = "focusedWordTransition"
            ) { wordState ->
                if (wordState == null) {
                    // Calm empty stage between verses / instrumental breaks (no stale word, no full line)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(84.dp)
                            .testTag("focused_word_idle"),
                        contentAlignment = boxAlignment
                    ) {
                        Text(
                            text = "•••",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp,
                            letterSpacing = 6.sp,
                            color = secondaryTextColor.copy(alpha = 0.35f)
                        )
                    }
                } else {
                    val animEnabled = visual.animationEnabled && !effectiveReduceMotion &&
                        visual.animationStyle != LyricsAnimationStyle.CLASSIC
                    val transform = if (animEnabled) {
                        LyricsAnimationMath.computeWordTransform(
                            style = visual.animationStyle,
                            wordIndex = wordState.wordIndexInLine,
                            wordCount = wordState.wordCountInLine.coerceAtLeast(1),
                            activeWordIndex = wordState.wordIndexInLine,
                            wordProgress = wordState.progress,
                            config = visual,
                            reduceMotion = effectiveReduceMotion
                        )
                    } else {
                        WordAnimationTransform.IDENTITY
                    }

                    val particles = if (animEnabled) {
                        LyricsAnimationMath.computeEffectParticles(
                            style = visual.animationStyle,
                            activeWordIndex = wordState.wordIndexInLine,
                            wordCount = wordState.wordCountInLine.coerceAtLeast(1),
                            wordProgress = wordState.progress,
                            config = visual,
                            lineText = wordState.lineText,
                            reduceMotion = effectiveReduceMotion
                        )
                    } else emptyList()

                    val customFontFamily = rememberCustomLyricsFontFamily(visual.customFontId)
                    val wordFontFamily = customFontFamily ?: resolvedPair?.activeFamily ?: fontFamily
                    val wordFontSizeSp = (appearance.fontSizeSp * 1.85f * visual.activeWordSizeMultiplier +
                        visual.activeWordEmphasis * 4f).coerceIn(30f, 76f)
                    val activeShadow = remember(
                        visual.shadowEnabled, visual.shadowColorArgb, visual.shadowBlurPx,
                        visual.shadowOffsetX, visual.shadowOffsetY, visual.shadowOpacity,
                        visual.glowEnabled, visual.glowActiveWordOnly, visual.glowColorArgb,
                        visual.glowRadiusPx, visual.glowIntensity
                    ) {
                        buildWordShadow(visual, isActive = true, effectiveGlowIntensity = visual.glowIntensity)
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 112.dp),
                        contentAlignment = boxAlignment
                    ) {
                        if (particles.isNotEmpty()) {
                            LyricsWordParticleOverlay(
                                particles = particles,
                                accentColor = activeBaseColor,
                                secondaryColor = Color(visual.gradientEndArgb),
                                modifier = Modifier.matchParentSize()
                            )
                        }

                        val wordHasIndic = remember(wordState.text) {
                            domain.lyrics.IndicTransliterator.containsIndicScript(wordState.text)
                        }
                        val effectiveMode = if (visual.transliterationEnabled && wordHasIndic) {
                            visual.transliterationDisplayMode
                        } else {
                            domain.lyrics.TransliterationDisplayMode.ORIGINAL
                        }
                        val transliteratedWord = remember(
                            effectiveMode,
                            wordState.text,
                            visual.transliterationLanguage,
                            visual.wordCapitalization
                        ) {
                            if (effectiveMode == domain.lyrics.TransliterationDisplayMode.ORIGINAL) null
                            else domain.lyrics.IndicTransliterator.transliterateWord(
                                word = wordState.text,
                                language = visual.transliterationLanguage,
                                capitalizeFirstLetter = visual.wordCapitalization == domain.lyrics.LyricsWordCapitalization.ORIGINAL
                            )
                        }
                        val heroWordText = applyWordCapitalization(
                            transliteratedWord ?: wordState.text,
                            visual.wordCapitalization
                        )

                        Column(
                            horizontalAlignment = when (visual.textAlignment) {
                                LyricsTextAlignMode.START -> Alignment.Start
                                LyricsTextAlignMode.CENTER -> Alignment.CenterHorizontally
                                LyricsTextAlignMode.END -> Alignment.End
                            },
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = heroWordText,
                                textAlign = textAlign,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    fontFamily = wordFontFamily,
                                    fontSize = wordFontSizeSp.sp,
                                    lineHeight = (wordFontSizeSp * 1.12f).sp,
                                    fontWeight = visual.activeWordWeight.toComposeFontWeight(),
                                    fontStyle = if (visual.italicActiveWord || (resolvedPair?.italicActiveDefault == true)) {
                                        FontStyle.Italic
                                    } else FontStyle.Normal,
                                    letterSpacing = (visual.letterSpacingSp + (resolvedPair?.activeLetterSpacingSp ?: 0f)).sp,
                                    shadow = activeShadow,
                                    brush = buildWordBrush(
                                        visual = visual,
                                        wordProgress = wordState.progress,
                                        completedColor = activeBaseColor,
                                        upcomingColor = sweepTrailColor
                                    )
                                ),
                                modifier = Modifier
                                    .graphicsLayer {
                                        translationX = transform.translationX * 1.35f
                                        translationY = transform.translationY * 1.35f
                                        scaleX = transform.scaleX
                                        scaleY = transform.scaleY
                                        rotationX = transform.rotationX
                                        rotationY = transform.rotationY
                                        rotationZ = transform.rotationZ
                                        alpha = transform.alphaMultiplier
                                        cameraDistance = transform.cameraDistanceFactor * density
                                        transformOrigin = TransformOrigin(transformOriginX, 0.55f)
                                    }
                                    .testTag("focused_word_active_text")
                            )

                            if (effectiveMode == domain.lyrics.TransliterationDisplayMode.BOTH) {
                                Text(
                                    text = wordState.text,
                                    textAlign = textAlign,
                                    fontFamily = fontFamily,
                                    fontSize = (wordFontSizeSp * 0.42f).coerceIn(14f, 26f).sp,
                                    color = secondaryTextColor.copy(alpha = 0.78f),
                                    modifier = Modifier.testTag("focused_word_original_caption")
                                )
                            }
                        }
                    }
                }
            }
        }

        // Subtle status caption + 1-tap exit back to normal full-lyrics view
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = buildString {
                    append("Focused Word")
                    if (visual.animationEnabled && visual.animationStyle != LyricsAnimationStyle.CLASSIC) {
                        append(" • ${visual.animationStyle.displayName}")
                    }
                    if (!isPlaying) append(" • Paused")
                },
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                color = secondaryTextColor.copy(alpha = 0.72f)
            )

            Surface(
                onClick = onExitFocusedMode,
                shape = RoundedCornerShape(50),
                color = highlightColor.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, highlightColor.copy(alpha = 0.38f)),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("focused_word_exit_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FormatAlignLeft,
                        contentDescription = null,
                        tint = highlightColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Full Lyrics",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = primaryTextColor
                    )
                }
            }
        }
    }
}
