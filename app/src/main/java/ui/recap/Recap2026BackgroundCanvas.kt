package ui.recap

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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import domain.recap.RecapPatternStyle
import domain.recap.RecapVisualIdentity
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Deterministic, music-inspired atmospheric background for MAYUR 2026 Music Recap.
 * Adapts palette, motif geometry, and particle cadence directly from [identity].
 */
@Composable
fun Recap2026BackgroundCanvas(
    identity: RecapVisualIdentity,
    artworkUrl: String?,
    slideIndex: Int,
    reduceAnimations: Boolean,
    modifier: Modifier = Modifier
) {
    val deepColor = Color(identity.surfaceDeepArgb)
    val primaryColor = Color(identity.primaryColorArgb)
    val secondaryColor = Color(identity.secondaryColorArgb)
    val accentColor = Color(identity.accentColorArgb)

    val phase = if (reduceAnimations) {
        0.4f
    } else {
        val transition = rememberInfiniteTransition(label = "recap_bg_motion")
        val animated by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 14_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "recap_bg_phase"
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
                2.5f + ((i % 4) * 1.6f)
            )
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Multi-stop base gradient shifting subtly per slide
        val brush = remember(deepColor, primaryColor, secondaryColor, slideIndex) {
            when (slideIndex % 3) {
                0 -> Brush.verticalGradient(listOf(deepColor, primaryColor, secondaryColor.copy(alpha = 0.72f), deepColor))
                1 -> Brush.linearGradient(listOf(primaryColor, deepColor, secondaryColor.copy(alpha = 0.8f)))
                else -> Brush.verticalGradient(listOf(secondaryColor.copy(alpha = 0.65f), deepColor, primaryColor))
            }
        }
        Box(modifier = Modifier.fillMaxSize().background(brush))

        // Subtle real album artwork texture underneath contrast scrim
        if (!artworkUrl.isNullOrBlank()) {
            AsyncImage(
                model = artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.22f,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                deepColor.copy(alpha = 0.72f),
                                deepColor.copy(alpha = 0.52f),
                                deepColor.copy(alpha = 0.86f)
                            )
                        )
                    )
            )
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w * (0.5f + 0.06f * cos(phase + slideIndex))
            val cy = h * (0.34f + 0.03f * sin(phase + slideIndex * 0.6f))

            // Radial accent halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accentColor.copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = w * 0.78f
                ),
                center = Offset(cx, cy),
                radius = w * 0.78f
            )

            // Pattern motif
            when (identity.patternStyle) {
                RecapPatternStyle.ORBITAL_WAVES, RecapPatternStyle.VINYL_RINGS -> {
                    for (i in 1..6) {
                        val radius = w * (0.18f + i * 0.13f) + sin(phase + i * 0.9f) * 14f
                        drawCircle(
                            color = accentColor.copy(alpha = (0.18f - i * 0.02f).coerceAtLeast(0.05f)),
                            radius = radius,
                            center = Offset(cx, cy),
                            style = Stroke(width = 2.2f)
                        )
                    }
                }
                RecapPatternStyle.PRISM_RIBBONS, RecapPatternStyle.AURORA_VEIL -> {
                    for (r in 0..2) {
                        val path = Path()
                        val baseY = h * (0.24f + r * 0.25f)
                        path.moveTo(0f, baseY)
                        val steps = 16
                        for (s in 0..steps) {
                            val t = s.toFloat() / steps
                            val x = w * t
                            val y = baseY + sin(t * PI.toFloat() * 2f + phase + r * 1.4f) * (h * 0.055f)
                            path.lineTo(x, y)
                        }
                        path.lineTo(w, baseY + h * 0.14f)
                        path.lineTo(0f, baseY + h * 0.14f)
                        path.close()
                        drawPath(
                            path = path,
                            color = if (r % 2 == 0) accentColor.copy(alpha = 0.09f) else secondaryColor.copy(alpha = 0.22f)
                        )
                    }
                }
                RecapPatternStyle.SONIC_GRID, RecapPatternStyle.STARFIELD_PULSE -> {
                    val cols = 6
                    val rows = 10
                    val stepX = w / cols
                    val stepY = h / rows
                    for (c in 0..cols) {
                        val x = c * stepX
                        drawLine(
                            color = accentColor.copy(alpha = 0.05f),
                            start = Offset(x, 0f),
                            end = Offset(x, h),
                            strokeWidth = 1f
                        )
                    }
                    for (r in 0..rows) {
                        val y = r * stepY
                        drawLine(
                            color = secondaryColor.copy(alpha = 0.08f),
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = 1f
                        )
                    }
                }
            }

            // Ambient drifting particles
            particleSeeds.forEachIndexed { idx, (px, py, rad) ->
                val dx = sin(phase + idx * 0.7f) * 18f
                val dy = cos(phase * 0.8f + idx * 1.1f) * 26f
                val twinkle = 0.25f + 0.55f * ((sin(phase * 1.3f + idx) + 1f) * 0.5f)
                drawCircle(
                    color = accentColor.copy(alpha = twinkle * 0.55f),
                    radius = rad,
                    center = Offset((px * w + dx).coerceIn(0f, w), (py * h + dy).coerceIn(0f, h))
                )
            }
        }
    }
}
