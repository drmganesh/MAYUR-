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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.MayurM3Motion
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.lyrics.CombinedLyricsDisplayMode
import domain.lyrics.CombinedLyricsStageState
import domain.lyrics.LyricWord
import domain.lyrics.LyricsAnimationStyle
import domain.lyrics.LyricsAppearanceConfig
import domain.lyrics.SyncedLyricLine
import domain.lyrics.TransliterationDisplayMode

/**
 * Smooth, non-jarring transition between Focus Word mode and Single-Line fallback mode.
 * Avoids layout jumps, flickering, or restarting playback.
 */
internal fun combinedLyricsModeTransition(
    reduceMotion: Boolean,
    isPlaying: Boolean
): ContentTransform {
    if (reduceMotion) {
        return ContentTransform(
            targetContentEnter = fadeIn(snap()),
            initialContentExit = fadeOut(snap()),
            sizeTransform = SizeTransform(clip = false)
        )
    }
    val inMs = if (isPlaying) 220 else 100
    val outMs = if (isPlaying) 140 else 70
    return ContentTransform(
        targetContentEnter = fadeIn(tween(inMs, easing = MayurM3Motion.EmphasizedDecelerate)) +
            scaleIn(
                animationSpec = tween(inMs, easing = MayurM3Motion.EmphasizedDecelerate),
                initialScale = 0.95f
            ),
        initialContentExit = fadeOut(tween(outMs, easing = MayurM3Motion.EmphasizedAccelerate)) +
            scaleOut(
                animationSpec = tween(outMs, easing = MayurM3Motion.EmphasizedAccelerate),
                targetScale = 0.97f
            ),
        sizeTransform = SizeTransform(clip = false)
    )
}

/**
 * Unified stage for Focus Word + Single-Line Animation:
 * - Renders ONLY the single currently active word via [FocusedWordStage] when reliable
 *   word-level timestamps are available.
 * - Automatically and smoothly falls back to [SingleLineAnimatedLyricsStage] when word-level
 *   synchronization is missing, invalid, overlapping, or line-only.
 * - Never renders the complete lyrics list in either mode.
 * - Preserves 100% of fonts, colors, capitalization, transliteration, animation style,
 *   background customization, and original lyric timestamps.
 */
@Composable
fun FocusWordSingleLineStage(
    stageState: CombinedLyricsStageState,
    singleLineState: SingleLineLyricState?,
    currentPositionMs: Long,
    userOffsetMs: Long,
    embeddedOffsetMs: Long,
    appearance: LyricsAppearanceConfig,
    fontFamily: FontFamily,
    highlightColor: Color,
    primaryTextColor: Color,
    secondaryTextColor: Color,
    mutedTextColor: Color,
    isPlaying: Boolean,
    reduceAnimations: Boolean,
    onTapLine: (SyncedLyricLine) -> Unit,
    onTapWord: (SyncedLyricLine, LyricWord) -> Unit,
    onDoubleTap: () -> Unit,
    onLongPressLine: (Int, SyncedLyricLine) -> Unit,
    onExitCombinedMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visual = appearance.visualConfig
    val effectiveReduceMotion = reduceAnimations || appearance.reduceMotion

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("focus_word_single_line_stage")
    ) {
        AnimatedContent(
            targetState = stageState.mode,
            contentKey = { it },
            transitionSpec = {
                combinedLyricsModeTransition(
                    reduceMotion = effectiveReduceMotion,
                    isPlaying = isPlaying
                )
            },
            label = "combinedLyricsModeTransition",
            modifier = Modifier.fillMaxSize()
        ) { activeMode ->
            when (activeMode) {
                CombinedLyricsDisplayMode.FOCUS_WORD -> {
                    FocusedWordStage(
                        focusedWord = stageState.focusedWord,
                        appearance = appearance,
                        fontFamily = fontFamily,
                        highlightColor = highlightColor,
                        primaryTextColor = primaryTextColor,
                        secondaryTextColor = secondaryTextColor,
                        isPlaying = isPlaying,
                        reduceAnimations = effectiveReduceMotion,
                        onExitFocusedMode = onExitCombinedMode,
                        showFooter = false
                    )
                }

                CombinedLyricsDisplayMode.SINGLE_LINE_FALLBACK -> {
                    SingleLineAnimatedLyricsStage(
                        singleLineState = singleLineState,
                        currentPositionMs = currentPositionMs,
                        userOffsetMs = userOffsetMs,
                        embeddedOffsetMs = embeddedOffsetMs,
                        appearance = appearance,
                        fontFamily = fontFamily,
                        highlightColor = highlightColor,
                        primaryTextColor = primaryTextColor,
                        secondaryTextColor = secondaryTextColor,
                        mutedTextColor = mutedTextColor,
                        isPlaying = isPlaying,
                        reduceAnimations = effectiveReduceMotion,
                        onTapLine = onTapLine,
                        onTapWord = onTapWord,
                        onDoubleTap = onDoubleTap,
                        onLongPressLine = onLongPressLine,
                        onExitSingleLineMode = onExitCombinedMode,
                        showFooter = false
                    )
                }
            }
        }

        // Single steady footer so switching between Focus Word and Single-Line never jumps
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = buildString {
                    when (stageState.mode) {
                        CombinedLyricsDisplayMode.FOCUS_WORD -> append("Focus Word")
                        CombinedLyricsDisplayMode.SINGLE_LINE_FALLBACK -> {
                            append("Single-Line")
                            val reason = stageState.fallbackReason
                            if (!reason.isNullOrBlank()) {
                                append(" • Line Sync")
                            }
                        }
                    }
                    if (visual.transliterationEnabled) {
                        when (visual.transliterationDisplayMode) {
                            TransliterationDisplayMode.ENGLISH_TRANSLITERATION -> append(" • English")
                            TransliterationDisplayMode.BOTH -> append(" • Both")
                            TransliterationDisplayMode.ORIGINAL -> Unit
                        }
                    }
                    if (visual.animationEnabled && visual.animationStyle != LyricsAnimationStyle.CLASSIC) {
                        append(" • ${visual.animationStyle.displayName}")
                    }
                    if (!isPlaying) append(" • Paused")
                },
                style = MaterialTheme.typography.labelSmall,
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.sp,
                color = secondaryTextColor.copy(alpha = 0.72f),
                modifier = Modifier.testTag("focus_word_single_line_status")
            )

            Surface(
                onClick = onExitCombinedMode,
                shape = RoundedCornerShape(50),
                color = highlightColor.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, highlightColor.copy(alpha = 0.38f)),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("focus_word_single_line_exit_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.FormatAlignLeft,
                        contentDescription = null,
                        tint = highlightColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Full Lyrics",
                        style = MaterialTheme.typography.labelLarge,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = primaryTextColor
                    )
                }
            }
        }
    }
}
