package ui.home.animations

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Provides subtle touch-responsive depth parallax without registering hardware sensors
 * or interfering with LazyColumn / LazyRow scrolling or clickable modifiers.
 *
 * Uses a single on-demand [Animatable] read strictly in `graphicsLayer` so untouched cards
 * incur zero idle animation coroutines or recompositions during fast scrolling.
 */
@Composable
fun ParallaxArtwork(
    enabled: Boolean,
    amplitudeScale: Float = 1f,
    maxOffsetDp: Dp = 7.dp,
    maxTiltDegrees: Float = 2.4f,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    if (!enabled || amplitudeScale <= 0.01f || maxOffsetDp <= 0.dp) {
        Box(modifier = modifier, content = content)
        return
    }

    val density = LocalDensity.current
    val maxOffsetPx = remember(density, maxOffsetDp, amplitudeScale) {
        with(density) { (maxOffsetDp * amplitudeScale.coerceIn(0f, 1.6f)).toPx() }
    }
    val tiltRange = maxTiltDegrees * amplitudeScale.coerceIn(0f, 1.6f)
    if (maxOffsetPx <= 0.25f) {
        Box(modifier = modifier, content = content)
        return
    }

    val scope = rememberCoroutineScope()
    val parallaxOffset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val springSpec = remember {
        spring<Offset>(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        )
    }

    val pointerModifier = Modifier.pointerInput(Unit) {
        val slopPx = viewConfiguration.touchSlop
        var animJob: Job? = null
        var lastTarget = Offset.Zero

        fun animateToTarget(target: Offset) {
            if (abs(lastTarget.x - target.x) <= 0.03f && abs(lastTarget.y - target.y) <= 0.03f) return
            lastTarget = target
            animJob?.cancel()
            animJob = scope.launch {
                parallaxOffset.animateTo(target, springSpec)
            }
        }

        awaitPointerEventScope {
            var downX = 0f
            var downY = 0f
            var trackingPress = false
            var cancelledByScroll = false

            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val active = event.changes.firstOrNull { it.pressed }
                if (active != null) {
                    if (!trackingPress) {
                        trackingPress = true
                        cancelledByScroll = false
                        downX = active.position.x
                        downY = active.position.y
                    }
                    // Immediately abort parallax on scroll/drag intent so scrolling across cards
                    // never triggers spring animations or recompositions.
                    val moved = abs(active.position.x - downX) > slopPx ||
                        abs(active.position.y - downY) > slopPx
                    if (moved || active.isConsumed) {
                        cancelledByScroll = true
                        animateToTarget(Offset.Zero)
                    } else if (!cancelledByScroll) {
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val height = size.height.toFloat().coerceAtLeast(1f)
                        val nx = (((active.position.x / width) - 0.5f) * 2f).coerceIn(-1f, 1f)
                        val ny = (((active.position.y / height) - 0.5f) * 2f).coerceIn(-1f, 1f)
                        animateToTarget(Offset(nx, ny))
                    }
                } else {
                    if (trackingPress) {
                        trackingPress = false
                        cancelledByScroll = false
                        animateToTarget(Offset.Zero)
                    }
                }
            }
        }
    }

    Box(
        modifier = modifier
            .then(pointerModifier)
            .graphicsLayer {
                val value = parallaxOffset.value
                val ax = value.x
                val ay = value.y
                if (ax != 0f || ay != 0f) {
                    translationX = ax * maxOffsetPx
                    translationY = ay * maxOffsetPx
                    rotationY = ax * tiltRange
                    rotationX = -ay * tiltRange
                    cameraDistance = 16f * density.density
                }
            },
        content = content
    )
}
