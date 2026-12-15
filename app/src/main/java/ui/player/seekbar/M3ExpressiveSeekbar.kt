package ui.player.seekbar

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import ui.theme.LocalEditorialColors
import ui.theme.LocalReduceAnimations

/**
 * Style 9: M3 Expressive Seekbar
 * Modern expressive Material 3-inspired squiggly seekbar with dynamic wavy motion
 * and an expressive capsule thumb.
 */
@Composable
fun M3ExpressiveSeekbar(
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
    val reduceAnimations = LocalReduceAnimations.current
    val shouldAnimate = isPlaying && !reduceAnimations

    val phaseState: State<Float>? = if (shouldAnimate) {
        val infiniteTransition = rememberInfiniteTransition(label = "expressiveSquiggle")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(2400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "phase"
        )
    } else null

    val waveAmplitudeState = animateFloatAsState(
        targetValue = if (shouldAnimate) 4f else 0.5f,
        label = "amplitude"
    )
    val wavePath = remember { Path() }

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
            val height = size.height
            if (width <= 0f || height <= 0f) return@Canvas

            val phase = phaseState?.value ?: 0f
            val centerY = height / 2f
            val activeX = width * safeProgress
            val wavelength = 28.dp.toPx()
            val amp = waveAmplitudeState.value.dp.toPx()

            if (activeX < width) {
                drawLine(
                    color = inactiveColor,
                    start = Offset(activeX, centerY),
                    end = Offset(width, centerY),
                    strokeWidth = 4.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            if (activeX > 0f) {
                wavePath.reset()
                val omega = (2f * PI.toFloat()) / wavelength
                wavePath.moveTo(0f, centerY + amp * sin(-phase))
                val step = 2.dp.toPx().coerceAtLeast(2f)
                var x = step

                while (x < activeX) {
                    val y = centerY + amp * sin(x * omega - phase)
                    wavePath.lineTo(x, y)
                    x += step
                }
                wavePath.lineTo(activeX, centerY + amp * sin(activeX * omega - phase))

                drawPath(
                    path = wavePath,
                    color = accentColor,
                    style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            val thumbWidth = 5.dp.toPx()
            val thumbHeight = 16.dp.toPx()
            val maxThumbLeft = (width - thumbWidth).coerceAtLeast(0f)
            val thumbLeft = (activeX - (thumbWidth / 2f)).coerceIn(0f, maxThumbLeft)
            val thumbTop = centerY - (thumbHeight / 2f)

            drawRoundRect(
                color = accentColor,
                topLeft = Offset(thumbLeft, thumbTop),
                size = Size(thumbWidth, thumbHeight),
                cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
            )
        }
    }
}
