package ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.model.Song
import data.artwork.ArtworkDisplayRole
import ui.home.animations.AlbumArtworkAnimator
import ui.home.animations.HomeAnimationLevel
import ui.home.animations.LocalHomeAmbientClock
import ui.home.animations.rememberShouldAnimateHomeMotion

/**
 * Circular artwork container loading real embedded or MediaStore album art asynchronously
 * with crisp editorial fallback styling, smooth crossfade transitions, optional staggered
 * floating drift, and optional gentle decorative rotation for selected playing items.
 */
@Composable
fun CircularArtwork(
    song: Song?,
    modifier: Modifier = Modifier,
    fallbackLabel: String? = null,
    isPlaying: Boolean = false,
    accentColor: Color = Color(0xFFDCE6FF),
    shadowElevation: Dp = 4.dp,
    borderWidth: Dp = 0.dp,
    borderColor: Color = Color.Transparent,
    animationLevel: HomeAnimationLevel = HomeAnimationLevel.OFF,
    screenVisible: Boolean = true,
    enableFloating: Boolean = false,
    floatingAmplitudeDp: Dp = 2.5.dp,
    floatingDurationMs: Int = 4400,
    floatingPhaseMs: Int = 0,
    enableSlowZoom: Boolean = false,
    decorativeRotation: Boolean = false
) {
    val motionEnabled = rememberShouldAnimateHomeMotion(
        level = animationLevel,
        screenVisible = screenVisible
    )
    val shouldPulseRing = isPlaying && borderColor == Color.Transparent
    val sharedClock = LocalHomeAmbientClock.current

    // Read animated ring alpha strictly in drawWithContent (draw phase) so CircularArtwork
    // never recomposes AlbumArtworkAnimator at 60-120Hz while playing.
    val fallbackRingAlphaState: State<Float>? = if (shouldPulseRing && motionEnabled && sharedClock == null) {
        val transition = rememberInfiniteTransition(label = "circ_pulse")
        transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(
                animation = tween(1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "circ_ring_alpha"
        )
    } else null

    val effectiveBorderWidth = if (shouldPulseRing) 0.dp else borderWidth
    val effectiveBorderColor = if (shouldPulseRing) Color.Transparent else borderColor
    val ringStrokeDp = if (borderWidth == 0.dp) 2.5.dp else borderWidth

    val ringModifier = if (shouldPulseRing) {
        modifier.drawWithContent {
            drawContent()
            val alpha = when {
                !motionEnabled -> 0.82f
                sharedClock != null -> {
                    val pulse = sharedClock.computePulseScale(pulseDelta = 0.50f, durationMillis = 1200) - 1f
                    (0.45f + pulse).coerceIn(0.45f, 0.95f)
                }
                else -> fallbackRingAlphaState?.value ?: 0.82f
            }
            val strokePx = ringStrokeDp.toPx()
            drawCircle(
                color = accentColor.copy(alpha = alpha),
                radius = (size.minDimension - strokePx) * 0.5f,
                style = Stroke(width = strokePx)
            )
        }
    } else {
        modifier
    }

    val effectiveLevel = if (animationLevel == HomeAnimationLevel.OFF) {
        HomeAnimationLevel.OFF
    } else {
        animationLevel
    }

    AlbumArtworkAnimator(
        song = song,
        contentDescription = "${song?.album ?: song?.title ?: "Track"} artwork",
        level = effectiveLevel,
        screenVisible = screenVisible,
        shape = CircleShape,
        fallbackTint = accentColor.copy(alpha = 0.85f),
        iconTint = Color(0xFF1A1B24),
        enableFloating = enableFloating,
        floatingAmplitudeDp = floatingAmplitudeDp,
        floatingDurationMs = floatingDurationMs,
        floatingPhaseMs = floatingPhaseMs,
        enableSlowZoom = enableSlowZoom,
        zoomRange = 0.036f,
        enableParallax = false,
        decorativeRotation = decorativeRotation,
        isPlaying = isPlaying,
        shadowColor = accentColor.copy(alpha = 0.30f),
        shadowElevation = shadowElevation.coerceAtMost(4.dp),
        borderWidth = effectiveBorderWidth,
        borderColor = effectiveBorderColor,
        fallbackLabel = fallbackLabel ?: song?.title ?: song?.artist,
        fallbackIconSize = 24.dp,
        artworkRole = ArtworkDisplayRole.THUMBNAIL,
        enableSongCrossfade = false,
        modifier = ringModifier
    )
}
