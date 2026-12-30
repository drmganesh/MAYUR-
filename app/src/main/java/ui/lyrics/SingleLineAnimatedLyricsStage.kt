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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.MayurM3Motion
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.lyrics.LyricWord
import domain.lyrics.LyricsAnimationStyle
import domain.lyrics.LyricsAppearanceConfig
import domain.lyrics.LyricsTextAlignMode
import domain.lyrics.LyricsVisualConfig
import domain.lyrics.SyncedLyricLine

/**
 * Snapshot representing the single currently active synchronized lyric line.
 * Keyed by [lineKey] so transition animations run strictly when the active line changes.
 */
data class SingleLineLyricState(
    val lineKey: String,
    val lineIndex: Int,
    val line: SyncedLyricLine
)

/**
 * Resolves the single active synchronized lyric line for [activeLineIndex].
 * Returns `null` before the first lyric starts, when the index is invalid, or for blank/untimed lines.
 */
fun resolveSingleLineLyricState(
    trackKey: String,
    lines: List<SyncedLyricLine>,
    activeLineIndex: Int
): SingleLineLyricState? {
    if (activeLineIndex !in lines.indices) return null
    val line = lines[activeLineIndex]
    if (!line.isTimed || line.text.isBlank()) return null
    return SingleLineLyricState(
        lineKey = "${trackKey}_${activeLineIndex}_${line.startTimeMs}",
        lineIndex = activeLineIndex,
        line = line
    )
}

/**
 * Smooth fade + subtle scale + gentle vertical motion transform for Single-Line Animated Lyrics.
 * Honors reduced motion, disabled animation preferences, playback speed, and paused seeking.
 */
internal fun singleLineContentTransform(
    visual: LyricsVisualConfig,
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
    if (!visual.animationEnabled || !isPlaying) {
        val quickMs = if (!isPlaying) 80 else 110
        return fadeIn(tween(quickMs)) togetherWith fadeOut(tween((quickMs * 0.75f).toInt().coerceAtLeast(50)))
    }

    val speed = visual.animationSpeed.coerceIn(
        LyricsVisualConfig.MIN_ANIM_SPEED,
        LyricsVisualConfig.MAX_ANIM_SPEED
    )
    val inMs = (240f / speed).toInt().coerceIn(130, 340)
    val outMs = (160f / speed).toInt().coerceIn(90, 220)

    val enter = fadeIn(tween(inMs, easing = MayurM3Motion.EmphasizedDecelerate)) +
        scaleIn(
            animationSpec = tween(inMs, easing = MayurM3Motion.EmphasizedDecelerate),
            initialScale = 0.93f
        ) +
        slideInVertically(
            animationSpec = tween(inMs, easing = MayurM3Motion.EmphasizedDecelerate)
        ) { fullHeight -> fullHeight / 5 }

    val exit = fadeOut(tween(outMs, easing = MayurM3Motion.EmphasizedAccelerate)) +
        scaleOut(
            animationSpec = tween(outMs, easing = MayurM3Motion.EmphasizedAccelerate),
            targetScale = 0.96f
        ) +
        slideOutVertically(
            animationSpec = tween(outMs, easing = MayurM3Motion.EmphasizedAccelerate)
        ) { fullHeight -> -fullHeight / 6 }

    return ContentTransform(
        targetContentEnter = enter,
        initialContentExit = exit,
        sizeTransform = SizeTransform(clip = false)
    )
}

/**
 * Single-Line Animated Lyrics stage that mounts ONLY the currently active synchronized lyric line
 * (never rendering or hiding the full lyrics list), centered in the viewport with smooth transitions.
 *
 * Reuses [SyncedLyricLineRow] directly so imported custom fonts, font pairs, size, weight, colors,
 * highlight color, gradients, shadow, glow, alignment, word capitalization, and word-by-word
 * animations all work automatically.
 */
@Composable
fun SingleLineAnimatedLyricsStage(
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
    onExitSingleLineMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visual = appearance.visualConfig
    val effectiveReduceMotion = reduceAnimations || appearance.reduceMotion
    val idleAlignment = when (visual.textAlignment) {
        LyricsTextAlignMode.START -> Alignment.CenterStart
        LyricsTextAlignMode.CENTER -> Alignment.Center
        LyricsTextAlignMode.END -> Alignment.CenterEnd
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("single_line_lyrics_stage")
    ) {
        val viewportWidthPx = constraints.maxWidth.coerceAtLeast(1).toFloat()
        val viewportHeightPx = constraints.maxHeight.coerceAtLeast(1).toFloat()

        Box(
            modifier = Modifier
                .fillMaxWidth(visual.contentWidthFraction.coerceIn(0.65f, 1f))
                .widthIn(max = 680.dp)
                .align(Alignment.Center)
                .padding(horizontal = 24.dp)
                .graphicsLayer {
                    translationX = viewportWidthPx * visual.horizontalOffsetFraction
                    translationY = viewportHeightPx * visual.verticalPositionFraction
                },
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = singleLineState,
                contentKey = { it?.lineKey ?: "single_line_idle" },
                transitionSpec = {
                    singleLineContentTransform(
                        visual = visual,
                        reduceMotion = effectiveReduceMotion,
                        isPlaying = isPlaying
                    )
                },
                label = "singleLineLyricsTransition"
            ) { state ->
                if (state == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(84.dp)
                            .testTag("single_line_lyrics_idle"),
                        contentAlignment = idleAlignment
                    ) {
                        Text(
                            text = "•••",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp,
                            letterSpacing = 6.sp,
                            color = secondaryTextColor.copy(alpha = 0.42f)
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("single_line_lyrics_active_line"),
                        contentAlignment = Alignment.Center
                    ) {
                        SyncedLyricLineRow(
                            line = state.line,
                            isCurrent = true,
                            isPast = false,
                            isSynchronizedDoc = true,
                            isSelected = false,
                            showSongPartLabel = false,
                            currentPositionMs = currentPositionMs,
                            userOffsetMs = userOffsetMs,
                            embeddedOffsetMs = embeddedOffsetMs,
                            appearance = appearance,
                            fontFamily = fontFamily,
                            highlightColor = highlightColor,
                            primaryTextColor = primaryTextColor,
                            mutedTextColor = mutedTextColor,
                            reduceAnimations = effectiveReduceMotion,
                            onTap = { onTapLine(state.line) },
                            onTapWord = { word -> onTapWord(state.line, word) },
                            onDoubleTap = onDoubleTap,
                            onLongPress = { onLongPressLine(state.lineIndex, state.line) }
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = buildString {
                    append("Single-Line")
                    if (visual.transliterationEnabled) {
                        when (visual.transliterationDisplayMode) {
                            domain.lyrics.TransliterationDisplayMode.ENGLISH_TRANSLITERATION -> append(" • English")
                            domain.lyrics.TransliterationDisplayMode.BOTH -> append(" • Both")
                            domain.lyrics.TransliterationDisplayMode.ORIGINAL -> Unit
                        }
                    }
                    if (visual.animationEnabled && visual.animationStyle != LyricsAnimationStyle.CLASSIC) {
                        append(" • ${visual.animationStyle.displayName}")
                    }
                    if (!isPlaying) append(" • Paused")
                },
                style = MaterialTheme.typography.labelSmall,
                fontFamily = PlusJakartaFontFamily,
                color = secondaryTextColor.copy(alpha = 0.72f)
            )

            Surface(
                onClick = onExitSingleLineMode,
                shape = RoundedCornerShape(50),
                color = highlightColor.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, highlightColor.copy(alpha = 0.38f)),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("single_line_lyrics_exit_button")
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
