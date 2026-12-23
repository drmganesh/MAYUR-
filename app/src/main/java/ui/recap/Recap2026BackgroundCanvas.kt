package ui.recap

import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import domain.recap.RecapPatternStyle
import domain.recap.RecapVisualIdentity
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Upgraded atmospheric gradient mesh & layered artwork backdrop for MAYUR 2026 Recap.
 *
 * - Crossfades real user artwork smoothly between stories with subtle parallax zoom.
 * - Uses native hardware blur on API 31+ with graceful tinted scrim fallback on older APIs.
 * - Stops continuous rendering immediately when [reduceAnimations] or [isPaused] is true.
 * - Renders a tasteful MAYUR geometric background whenever artwork is unavailable.
 */
@Composable
fun Recap2026BackgroundCanvas(
    identity: RecapVisualIdentity,
    artworkUrl: String?,
    slideIndex: Int,
    reduceAnimations: Boolean,
    isPaused: Boolean = false,
    modifier: Modifier = Modifier
) {
    val deepColor = Color(identity.surfaceDeepArgb)
    val primaryColor = Color(identity.primaryColorArgb)
    val secondaryColor = Color(identity.secondaryColorArgb)
    val accentColor = Color(identity.accentColorArgb)

    val phase = if (reduceAnimations || isPaused) {
        0.55f + (slideIndex * 0.35f)
    } else {
        val transition = rememberInfiniteTransition(label = "recap_mesh_motion")
        val animated by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 16_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "recap_mesh_phase"
        )
        animated
    }

    val particleSeeds = remember(identity.seedHex, identity.particleCount) {
        val base = identity.seedHex.toLongOrNull(16) ?: 0x2026ABCL
        List(identity.particleCount.coerceIn(8, 28)) { i ->
            val h = ((base * 31L) + (i * 7919L)) and 0xFFFFL
            Triple(
                (h % 1000L) / 1000f,
                ((h * 13L) % 1000L) / 1000f,
                2.2f + ((i % 4) * 1.5f)
            )
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Multi-stop dynamic base shifting direction per chapter
        val brush = remember(deepColor, primaryColor, secondaryColor, slideIndex) {
            when (slideIndex % 4) {
                0 -> Brush.verticalGradient(listOf(deepColor, primaryColor, secondaryColor.copy(alpha = 0.78f), deepColor))
                1 -> Brush.linearGradient(listOf(primaryColor, deepColor, secondaryColor.copy(alpha = 0.85f)))
                2 -> Brush.verticalGradient(listOf(secondaryColor.copy(alpha = 0.68f), deepColor, primaryColor))
                else -> Brush.linearGradient(listOf(deepColor, secondaryColor.copy(alpha = 0.62f), primaryColor, deepColor))
            }
        }
        Box(modifier = Modifier.fillMaxSize().background(brush))

        // Layered blurred genuine artwork with smooth crossfade and subtle parallax zoom
        Crossfade(
            targetState = artworkUrl,
            animationSpec = tween(durationMillis = if (reduceAnimations) 0 else 550),
            label = "recap_bg_artwork_crossfade"
        ) { targetArt ->
            if (!targetArt.isNullOrBlank()) {
                val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Modifier.blur(26.dp)
                } else {
                    Modifier
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    AsyncImage(
                        model = targetArt,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alpha = 0.28f,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val zoom = if (reduceAnimations) 1.06f else 1.08f + 0.03f * sin(phase * 0.5f)
                                scaleX = zoom
                                scaleY = zoom
                                translationX = if (reduceAnimations) 0f else cos(phase * 0.4f + slideIndex) * 12f
                            }
                            .then(blurModifier)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        deepColor.copy(alpha = 0.74f),
                                        deepColor.copy(alpha = 0.48f),
                                        deepColor.copy(alpha = 0.88f)
                                    )
                                )
                            )
                    )
                }
            }
        }

        // Animated gradient mesh blooms + music-wave motif + particles
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Mesh bloom 1 (accent halo drifting gently)
            val cx1 = w * (0.28f + 0.16f * cos(phase + slideIndex * 0.9f))
            val cy1 = h * (0.24f + 0.08f * sin(phase + slideIndex * 0.5f))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accentColor.copy(alpha = 0.24f), Color.Transparent),
                    center = Offset(cx1, cy1),
                    radius = w * 0.76f
                ),
                center = Offset(cx1, cy1),
                radius = w * 0.76f
            )

            // Mesh bloom 2 (secondary depth bloom)
            val cx2 = w * (0.76f - 0.14f * sin(phase * 0.8f + slideIndex))
            val cy2 = h * (0.70f + 0.07f * cos(phase * 0.6f + slideIndex))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(secondaryColor.copy(alpha = 0.34f), Color.Transparent),
                    center = Offset(cx2, cy2),
                    radius = w * 0.82f
                ),
                center = Offset(cx2, cy2),
                radius = w * 0.82f
            )

            // Signature deterministic motif
            val cx = w * (0.5f + 0.04f * cos(phase + slideIndex))
            val cy = h * (0.36f + 0.03f * sin(phase + slideIndex * 0.7f))
            when (identity.patternStyle) {
                RecapPatternStyle.ORBITAL_WAVES, RecapPatternStyle.VINYL_RINGS -> {
                    for (i in 1..6) {
                        val radius = w * (0.17f + i * 0.135f) + sin(phase + i * 0.85f) * 14f
                        drawCircle(
                            color = accentColor.copy(alpha = (0.17f - i * 0.02f).coerceAtLeast(0.04f)),
                            radius = radius,
                            center = Offset(cx, cy),
                            style = Stroke(width = if (i == 2) 2.8f else 1.8f)
                        )
                    }
                }
                RecapPatternStyle.PRISM_RIBBONS, RecapPatternStyle.AURORA_VEIL -> {
                    for (r in 0..2) {
                        val path = Path()
                        val baseY = h * (0.22f + r * 0.25f)
                        path.moveTo(0f, baseY)
                        val steps = 16
                        for (s in 0..steps) {
                            val t = s.toFloat() / steps
                            val x = w * t
                            val y = baseY + sin(t * PI.toFloat() * 2f + phase + r * 1.3f) * (h * 0.055f)
                            path.lineTo(x, y)
                        }
                        path.lineTo(w, baseY + h * 0.13f)
                        path.lineTo(0f, baseY + h * 0.13f)
                        path.close()
                        drawPath(
                            path = path,
                            color = if (r % 2 == 0) accentColor.copy(alpha = 0.085f) else secondaryColor.copy(alpha = 0.20f)
                        )
                    }
                }
                RecapPatternStyle.SONIC_GRID, RecapPatternStyle.STARFIELD_PULSE -> {
                    // Harmonic sine wave lines + light nodes
                    for (line in 0..3) {
                        val path = Path()
                        val baseY = h * (0.20f + line * 0.20f)
                        val steps = 20
                        for (s in 0..steps) {
                            val t = s.toFloat() / steps
                            val x = w * t
                            val y = baseY + sin(t * PI.toFloat() * 3f + phase + line * 1.1f) * (20f + line * 8f)
                            if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(
                            path = path,
                            color = accentColor.copy(alpha = 0.10f - line * 0.015f),
                            style = Stroke(width = 2f)
                        )
                    }
                }
            }

            // Ambient drifting particles
            particleSeeds.forEachIndexed { idx, (px, py, rad) ->
                val dx = sin(phase + idx * 0.7f) * 16f
                val dy = cos(phase * 0.8f + idx * 1.1f) * 24f
                val twinkle = 0.24f + 0.54f * ((sin(phase * 1.3f + idx) + 1f) * 0.5f)
                drawCircle(
                    color = accentColor.copy(alpha = twinkle * 0.52f),
                    radius = rad,
                    center = Offset((px * w + dx).coerceIn(0f, w), (py * h + dy).coerceIn(0f, h))
                )
            }
        }
    }
}
