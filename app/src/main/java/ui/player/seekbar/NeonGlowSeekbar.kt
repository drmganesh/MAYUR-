package ui.player.seekbar

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import ui.theme.LocalEditorialColors
import ui.theme.LocalReduceAnimations

/**
 * Style 6: Neon Glow Seekbar
 * Minimal horizontal track with soft luminous glow around the played section and thumb.
 */
@Composable
fun NeonGlowSeekbar(
    progress: Float,
    onSeekProgress: (Float) -> Unit,
    onSeekConfirmed: (Float) -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    enabled: Boolean = true,
    accentColor: Color = LocalEditorialColors.current.accentStrong,
    inactiveColor: Color = LocalEditorialColors.current.cardBorder,
    onSeekCancelled: () -> Unit = {}
) {
    val colors = LocalEditorialColors.current
    val reduceAnimations = LocalReduceAnimations.current
    val pulsedAlphaState: State<Float>? = if (isPlaying && !reduceAnimations) {
        val infiniteTransition = rememberInfiniteTransition(label = "neonPulse")
        infiniteTransition.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.70f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "neonAlpha"
        )
    } else null

    val safeProgress = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .scrubSeekGestures(
                enabled = enabled,
                progress = safeProgress,
                onScrubStart = onSeekProgress,
                onScrubUpdate = onSeekProgress,
                onScrubEnd = onSeekConfirmed,
                onScrubCancel = onSeekCancelled
            )
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val width = size.width
            val centerY = size.height / 2f
            val thumbR = 6.dp.toPx()
            val activeX = (width * safeProgress).coerceIn(thumbR, (width - thumbR).coerceAtLeast(thumbR))
            val neonAlpha = pulsedAlphaState?.value ?: 0.5f

            drawLine(
                color = inactiveColor,
                start = Offset(0f, centerY),
                end = Offset(width, centerY),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )

            if (safeProgress > 0f) {
                drawLine(
                    color = accentColor.copy(alpha = if (isPlaying) neonAlpha * 0.35f else 0.22f),
                    start = Offset(0f, centerY),
                    end = Offset(activeX, centerY),
                    strokeWidth = 10.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = accentColor,
                    start = Offset(0f, centerY),
                    end = Offset(activeX, centerY),
                    strokeWidth = 3.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            drawCircle(
                color = accentColor.copy(alpha = if (isPlaying) neonAlpha * 0.55f else 0.32f),
                radius = 10.dp.toPx(),
                center = Offset(activeX, centerY)
            )
            drawCircle(
                color = accentColor,
                radius = thumbR,
                center = Offset(activeX, centerY)
            )
            drawCircle(
                color = colors.surface,
                radius = 2.8.dp.toPx(),
                center = Offset(activeX, centerY)
            )
        }
    }
}
