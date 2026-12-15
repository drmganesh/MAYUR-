package ui.home.animations

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Single shared VSync-aligned ambient motion clock for Home screen artwork cards.
 *
 * Replaces 20-36 per-card `rememberInfiniteTransition` coroutines with ONE shared
 * `withInfiniteAnimationFrameNanos` loop. Cards read [elapsedSeconds] strictly inside
 * `Modifier.graphicsLayer { ... }` (draw phase) so zero composables recompose on animation frames.
 *
 * Automatically pauses while the screen is hidden, backgrounded, actively scrolling,
 * or when Reduce Motion / low-motion mode disables ambient motion, preserving [elapsedSeconds]
 * seamlessly so cards never snap or jump when motion resumes.
 */
@Stable
class HomeAmbientMotionClock {
    var elapsedSeconds: Float by mutableFloatStateOf(0f)
        private set

    fun advanceBySeconds(deltaSeconds: Float) {
        if (deltaSeconds > 0f && deltaSeconds.isFinite()) {
            // Wrap cleanly every 3600 seconds to preserve float precision over long sessions
            elapsedSeconds = (elapsedSeconds + deltaSeconds) % 3600f
        }
    }

    /**
     * Smooth sinusoidal floating offset in [-maxPx, +maxPx] for the given card period & phase.
     */
    fun computeFloatOffsetPx(
        maxPx: Float,
        durationMillis: Int,
        phaseOffsetMillis: Int
    ): Float {
        if (maxPx <= 0f) return 0f
        val periodSec = (durationMillis.coerceIn(2200, 9000) * 2f) / 1000f
        val phaseSec = phaseOffsetMillis.coerceAtLeast(0) / 1000f
        val angle = ((elapsedSeconds + phaseSec) / periodSec) * (2.0 * PI)
        return (-cos(angle).toFloat()) * maxPx
    }

    /**
     * Smooth slow-zoom scale in [1f, 1f + zoomDelta] for the given period & phase.
     */
    fun computeSlowZoomScale(
        zoomDelta: Float,
        durationMillis: Int,
        phaseOffsetMillis: Int = 0
    ): Float {
        if (zoomDelta <= 0f) return 1f
        val periodSec = (durationMillis.coerceIn(3000, 14000) * 2f) / 1000f
        val phaseSec = phaseOffsetMillis.coerceAtLeast(0) / 1000f
        val angle = ((elapsedSeconds + phaseSec) / periodSec) * (2.0 * PI)
        val factor = (1f - cos(angle).toFloat()) * 0.5f
        return 1f + factor * zoomDelta
    }

    /**
     * Smooth pulse scale in [1f, 1f + pulseDelta] for an actively playing card badge.
     */
    fun computePulseScale(
        pulseDelta: Float = 0.08f,
        durationMillis: Int = 950
    ): Float {
        val periodSec = (durationMillis.coerceIn(400, 3000) * 2f) / 1000f
        val angle = (elapsedSeconds / periodSec) * (2.0 * PI)
        val factor = (1f - cos(angle).toFloat()) * 0.5f
        return 1f + factor * pulseDelta
    }

    /**
     * Smooth continuous decorative rotation in [0f, 360f).
     */
    fun computeRotationDegrees(durationMillis: Int = 22000): Float {
        val periodSec = durationMillis.coerceAtLeast(4000) / 1000f
        return ((elapsedSeconds % periodSec) / periodSec) * 360f
    }
}

val LocalHomeAmbientClock = compositionLocalOf<HomeAmbientMotionClock?> { null }

/**
 * Drives a single [HomeAmbientMotionClock] aligned to hardware VSync while [active] is true
 * and the host lifecycle is STARTED. Freezes effortlessly while [isScrollingProvider] returns
 * true so scrolling frame budgets remain 100% free of ambient work.
 */
@Composable
fun rememberHomeAmbientMotionClock(
    active: Boolean,
    isScrollingProvider: () -> Boolean = { false }
): HomeAmbientMotionClock {
    val clock = remember { HomeAmbientMotionClock() }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(active, lifecycleOwner) {
        if (!active) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastFrameNanos = 0L
            while (true) {
                withInfiniteAnimationFrameNanos { frameNanos ->
                    if (isScrollingProvider()) {
                        // Freeze phase cleanly during active fling/scroll without advancing
                        lastFrameNanos = frameNanos
                    } else {
                        if (lastFrameNanos != 0L) {
                            val dtSec = ((frameNanos - lastFrameNanos) / 1_000_000_000f)
                                .coerceIn(0f, 0.05f)
                            clock.advanceBySeconds(dtSec)
                        }
                        lastFrameNanos = frameNanos
                    }
                }
            }
        }
    }

    return clock
}
