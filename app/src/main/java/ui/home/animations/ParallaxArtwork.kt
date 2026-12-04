package ui.home.animations

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Provides subtle touch-responsive depth parallax without registering hardware sensors
 * or interfering with LazyColumn / LazyRow scrolling or clickable modifiers.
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

    var targetNormX by remember { mutableFloatStateOf(0f) }
    var targetNormY by remember { mutableFloatStateOf(0f) }

    // Keep as State<Float> and read strictly inside graphicsLayer so child music cards
    // never recompose during touch or scroll gestures.
    val animXState = animateFloatAsState(
        targetValue = targetNormX,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "parallax_x"
    )
    val animYState = animateFloatAsState(
        targetValue = targetNormY,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "parallax_y"
    )

    val pointerModifier = Modifier.pointerInput(Unit) {
        val slopPx = viewConfiguration.touchSlop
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
                        if (targetNormX != 0f) targetNormX = 0f
                        if (targetNormY != 0f) targetNormY = 0f
                    } else if (!cancelledByScroll) {
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val height = size.height.toFloat().coerceAtLeast(1f)
                        val nx = (((active.position.x / width) - 0.5f) * 2f).coerceIn(-1f, 1f)
                        val ny = (((active.position.y / height) - 0.5f) * 2f).coerceIn(-1f, 1f)
                        if (abs(targetNormX - nx) > 0.03f) targetNormX = nx
                        if (abs(targetNormY - ny) > 0.03f) targetNormY = ny
                    }
                } else {
                    trackingPress = false
                    cancelledByScroll = false
                    if (targetNormX != 0f) targetNormX = 0f
                    if (targetNormY != 0f) targetNormY = 0f
                }
            }
        }
    }

    Box(
        modifier = modifier
            .then(pointerModifier)
            .graphicsLayer {
                val ax = animXState.value
                val ay = animYState.value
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
