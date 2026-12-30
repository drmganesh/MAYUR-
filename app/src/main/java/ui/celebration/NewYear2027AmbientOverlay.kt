package ui.celebration

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.PlusJakartaFontFamily
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class AmbientParticleSeed(
    val xFraction: Float,
    val yFraction: Float,
    val radiusDp: Float,
    val driftSpeed: Float,
    val twinkleOffset: Float,
    val isSilver: Boolean,
    val isStarCross: Boolean
)

private val PrecomputedSeeds: List<AmbientParticleSeed> = List(28) { idx ->
    AmbientParticleSeed(
        xFraction = ((idx * 173 + 29) % 97) / 97f,
        yFraction = ((idx * 227 + 41) % 99) / 99f,
        radiusDp = 1.15f + (idx % 3) * 0.65f,
        driftSpeed = 0.25f + (idx % 4) * 0.08f,
        twinkleOffset = idx * 0.87f,
        isSilver = idx % 4 == 0,
        isStarCross = idx % 7 == 0
    )
}

/**
 * Lightweight, battery-friendly ambient celebration overlay for MAYUR's New Year 2027 edition.
 *
 * - Zero per-frame memory allocations (reuses precomputed seeds).
 * - Automatically pauses when app moves to background (`ON_STOP`).
 * - Respects ambient effects toggle, decorative animations toggle, and reduced motion.
 * - Softens automatically when [isCalmMode] is true (e.g., full-screen playback/lyrics/video)
 *   so listening stays calm and uninterrupted.
 */
@Composable
fun NewYear2027AmbientOverlay(
    state: NewYear2027RuntimeState,
    isCalmMode: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (!state.isAmbientEffectsActive) return

    val lifecycleOwner = LocalLifecycleOwner.current
    var isLifecycleStarted by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isLifecycleStarted = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val animateNow = state.isDecorativeMotionEnabled && isLifecycleStarted && !isCalmMode
    val phaseState: androidx.compose.runtime.State<Float> = if (animateNow) {
        val infinite = rememberInfiniteTransition(label = "ny2027_app_ambient")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 16_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ny2027_app_ambient_phase"
        )
    } else {
        remember { androidx.compose.runtime.mutableFloatStateOf(0.24f) }
    }

    val particleLimit = state.effectiveParticleCount.let { if (isCalmMode) (it / 2).coerceAtLeast(5) else it }
    val alphaScale = state.effectiveEffectAlpha * (if (isCalmMode) 0.42f else 1f)
    val showSoftFirework = state.isFullCelebration && !isCalmMode

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width
                val h = size.height
                val minDim = size.minDimension
                val goldGlowCenter = Offset(w * 0.85f, h * 0.06f)
                val goldGlowRadius = minDim * 0.65f
                val goldGlowBrush = Brush.radialGradient(
                    colors = listOf(
                        NewYear2027Palette.ChampagneGold.copy(alpha = 0.08f * alphaScale),
                        Color.Transparent
                    ),
                    center = goldGlowCenter,
                    radius = goldGlowRadius
                )
                val silverGlowCenter = Offset(w * 0.12f, h * 0.16f)
                val silverGlowRadius = minDim * 0.52f
                val silverGlowBrush = Brush.radialGradient(
                    colors = listOf(
                        NewYear2027Palette.SilverAccent.copy(alpha = 0.06f * alphaScale),
                        Color.Transparent
                    ),
                    center = silverGlowCenter,
                    radius = silverGlowRadius
                )
                val lineStrokePx = 1.2.dp.toPx()
                val tipRadiusPx = 1.4.dp.toPx()
                val crossStrokePx = 0.8.dp.toPx()
                val maxCount = particleLimit.coerceAtMost(PrecomputedSeeds.size)
                val twoPi = 2f * PI.toFloat()

                onDrawBehind {
                    val phase = phaseState.value

                    // Cached upper champagne & cool silver glows (zero allocations per frame)
                    drawCircle(
                        brush = goldGlowBrush,
                        center = goldGlowCenter,
                        radius = goldGlowRadius
                    )
                    drawCircle(
                        brush = silverGlowBrush,
                        center = silverGlowCenter,
                        radius = silverGlowRadius
                    )

                    // Occasional gentle distant firework bloom (upper sky only, zero clutter)
                    if (showSoftFirework) {
                        val burstCycle = (phase * 2f) % 1f
                        if (burstCycle > 0.25f && burstCycle < 0.88f) {
                            val localT = (burstCycle - 0.25f) / 0.63f
                            val fade = (1f - localT).coerceIn(0f, 1f) * 0.28f * alphaScale
                            val cx = if ((phase * 2f).toInt() % 2 == 0) w * 0.82f else w * 0.18f
                            val cy = h * 0.13f
                            val r = minDim * (0.04f + 0.10f * localT)
                            val inner = r * 0.35f
                            for (i in 0 until 10) {
                                val angle = (2.0 * PI * i) / 10.0
                                val cosA = cos(angle).toFloat()
                                val sinA = sin(angle).toFloat()
                                val x1 = cx + cosA * inner
                                val y1 = cy + sinA * inner
                                val x2 = cx + cosA * r
                                val y2 = cy + sinA * r
                                drawLine(
                                    color = NewYear2027Palette.ChampagneGold.copy(alpha = fade),
                                    start = Offset(x1, y1),
                                    end = Offset(x2, y2),
                                    strokeWidth = lineStrokePx
                                )
                                drawCircle(
                                    color = NewYear2027Palette.WarmIvory.copy(alpha = fade * 1.1f),
                                    radius = tipRadiusPx,
                                    center = Offset(x2, y2)
                                )
                            }
                        }
                    }

                    // Slow drifting golden particles & twinkling floating stars
                    for (i in 0 until maxCount) {
                        val seed = PrecomputedSeeds[i]
                        val py = ((seed.yFraction - phase * seed.driftSpeed + 2f) % 1f) * h
                        val px = ((seed.xFraction + sin(phase * twoPi + seed.twinkleOffset) * 0.015f)
                            .coerceIn(0.01f, 0.99f)) * w
                        val twinkle = if (animateNow) {
                            0.30f + 0.70f * ((sin(phase * twoPi * 2f + seed.twinkleOffset) + 1f) * 0.5f)
                        } else {
                            0.65f
                        }
                        val color = if (seed.isSilver) NewYear2027Palette.SilverAccent else NewYear2027Palette.ChampagneGold
                        val a = (twinkle * 0.58f * alphaScale).coerceIn(0.05f, 0.65f)
                        val rad = seed.radiusDp.dp.toPx()

                        drawCircle(
                            color = color.copy(alpha = a),
                            radius = rad,
                            center = Offset(px, py)
                        )
                        if (seed.isStarCross) {
                            val arm = rad * 2.4f
                            drawLine(
                                color = NewYear2027Palette.WarmIvory.copy(alpha = a * 0.75f),
                                start = Offset(px - arm, py),
                                end = Offset(px + arm, py),
                                strokeWidth = crossStrokePx
                            )
                            drawLine(
                                color = NewYear2027Palette.WarmIvory.copy(alpha = a * 0.75f),
                                start = Offset(px, py - arm),
                                end = Offset(px, py + arm),
                                strokeWidth = crossStrokePx
                            )
                        }
                    }
                }
            }
            .testTag("ny2027_ambient_overlay")
    )
}

/**
 * Refined 1dp celebratory top accent divider shown across secondary screens during New Year 2027.
 */
@Composable
fun NewYear2027TopAccentLine(
    modifier: Modifier = Modifier
) {
    val state = LocalNewYear2027State.current
    if (!state.isSeasonalVisualActive) return
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(
                Brush.horizontalGradient(
                    listOf(
                        Color.Transparent,
                        NewYear2027Palette.SilverAccent.copy(alpha = 0.35f),
                        NewYear2027Palette.ChampagneGold.copy(alpha = 0.75f),
                        NewYear2027Palette.SilverAccent.copy(alpha = 0.35f),
                        Color.Transparent
                    )
                )
            )
    )
}

/**
 * Compact seasonal pill badge (`2027`) for screen headers, player, and dialogs.
 */
@Composable
fun NewYear2027SeasonalChip(
    label: String = "2027",
    modifier: Modifier = Modifier
) {
    val state = LocalNewYear2027State.current
    if (!state.isSeasonalVisualActive) return
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = NewYear2027Palette.DeepGoldContainer.copy(alpha = 0.82f),
        border = BorderStroke(0.75.dp, NewYear2027Palette.ChampagneGold.copy(alpha = 0.55f)),
        modifier = modifier.testTag("ny2027_seasonal_chip")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = NewYear2027Palette.BrightGold,
                modifier = Modifier.size(11.dp)
            )
            Text(
                text = label,
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 9.5.sp,
                letterSpacing = 0.8.sp,
                color = NewYear2027Palette.SoftChampagne,
                maxLines = 1
            )
        }
    }
}
