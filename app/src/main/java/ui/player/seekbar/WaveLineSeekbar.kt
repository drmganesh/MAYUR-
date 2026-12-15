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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.ui.theme.SonoraCharcoalBorder
import com.example.ui.theme.SonoraDustyRose
import kotlin.math.PI
import kotlin.math.sin
import ui.theme.LocalReduceAnimations

/**
 * Style 2: Wave Line Seekbar
 * Smooth sinusoidal wave that undulates during playback.
 * Played segment uses primary accent with glowing thumb; remaining uses muted color.
 */
@Composable
fun WaveLineSeekbar(
    progress: Float,
    onSeekProgress: (Float) -> Unit,
    onSeekConfirmed: (Float) -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    enabled: Boolean = true,
    accentColor: Color = SonoraDustyRose,
    inactiveColor: Color = SonoraCharcoalBorder,
    onSeekCancelled: () -> Unit = {}
) {
    val reduceAnimations = LocalReduceAnimations.current
    val wavePhaseState: State<Float>? = if (isPlaying && !reduceAnimations) {
        val infiniteTransition = rememberInfiniteTransition(label = "waveLineTransition")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wavePhase"
        )
    } else null

    val playedPath = remember { Path() }
    val remainingPath = remember { Path() }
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

            val wavePhase = wavePhaseState?.value ?: 0f
            val midY = height / 2f
            val amplitude = 5.dp.toPx()
            val wavelength = 40.dp.toPx()
            val omega = (2f * PI.toFloat()) / wavelength
            val splitX = width * safeProgress

            playedPath.reset()
            remainingPath.reset()

            val step = 2.dp.toPx().coerceAtLeast(3f)
            var x = 0f

            var isFirstPlayed = true
            var isFirstRemaining = true

            while (x <= width) {
                val y = midY + amplitude * sin(x * omega + wavePhase)
                if (x <= splitX) {
                    if (isFirstPlayed) {
                        playedPath.moveTo(x, y)
                        isFirstPlayed = false
                    } else {
                        playedPath.lineTo(x, y)
                    }
                } else {
                    if (isFirstRemaining) {
                        remainingPath.moveTo(x, y)
                        isFirstRemaining = false
                    } else {
                        remainingPath.lineTo(x, y)
                    }
                }
                x += step
            }

            // Draw remaining unplayed wave
            drawPath(
                path = remainingPath,
                color = inactiveColor,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            )

            // Draw played active wave
            drawPath(
                path = playedPath,
                color = accentColor,
                style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
            )

            // Draw luminous wave crest thumb at current progress point
            val thumbY = midY + amplitude * sin(splitX * omega + wavePhase)
            drawCircle(
                color = accentColor.copy(alpha = 0.35f),
                radius = 8.dp.toPx(),
                center = Offset(splitX, thumbY)
            )
            drawCircle(
                color = accentColor,
                radius = 4.5.dp.toPx(),
                center = Offset(splitX, thumbY)
            )
        }
    }
}
