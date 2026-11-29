package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.example.model.VisualizerStyle
import ui.motion.LocalEffectiveMotionState
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun AudioVisualizerView(
    frequencies: FloatArray,
    waveform: FloatArray,
    style: VisualizerStyle,
    modifier: Modifier = Modifier,
    primaryColor: Color = MaterialTheme.colorScheme.primary,
    secondaryColor: Color = MaterialTheme.colorScheme.secondary,
    isPlaying: Boolean = true
) {
    val motionState = LocalEffectiveMotionState.current
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val rotationAnim = remember { Animatable(0f) }
    val reusableWavePath = remember { Path() }

    val styleUsesRotation = style == VisualizerStyle.CIRCULAR_SPECTRUM ||
        style == VisualizerStyle.AUDIO_RADAR ||
        style == VisualizerStyle.NEBULA_PARTICLES
    val shouldRunRotation = styleUsesRotation &&
        isPlaying &&
        motionState.decorativeMotionEnabled &&
        lifecycleState.isAtLeast(Lifecycle.State.STARTED)

    LaunchedEffect(shouldRunRotation) {
        if (!shouldRunRotation) return@LaunchedEffect
        val startAngle = rotationAnim.value % 360f
        rotationAnim.snapTo(startAngle)
        rotationAnim.animateTo(
            targetValue = startAngle + 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(20000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            )
        )
    }

    Spacer(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val center = Offset(w * 0.5f, h * 0.5f)
            val maxRadius = (minOf(w, h) * 0.5f).coerceAtLeast(1f)
            val baseRadius = (minOf(w, h) * 0.25f).coerceAtLeast(10f)

            // Pre-build reusable GPU gradient shaders once per size/color change (0 allocations/frame)
            val spectrumBrush = Brush.verticalGradient(
                colors = listOf(secondaryColor, primaryColor),
                startY = 0f,
                endY = h.coerceAtLeast(1f)
            )
            val waveformBrush = Brush.horizontalGradient(
                colors = listOf(primaryColor, secondaryColor, primaryColor),
                startX = 0f,
                endX = w.coerceAtLeast(1f)
            )
            val circularBrush = Brush.radialGradient(
                colors = listOf(primaryColor, secondaryColor),
                center = center,
                radius = maxRadius
            )
            val barSpacingPx = 4.dp.toPx()
            val minBarWidthPx = 2.dp.toPx()
            val maxCapRadiusPx = 3.dp.toPx()
            val stroke3Px = 3.dp.toPx()
            val stroke2Px = 2.dp.toPx()
            val waveStroke = Stroke(width = stroke3Px, cap = StrokeCap.Round)
            val ringStroke = Stroke(width = stroke2Px)

            onDrawBehind {
                if (w <= 0f || h <= 0f || frequencies.isEmpty()) return@onDrawBehind

                when (style) {
                    VisualizerStyle.SPECTRUM_BARS -> {
                        val numBars = frequencies.size.coerceAtMost(32)
                        val totalSpacing = (numBars - 1) * barSpacingPx
                        val barWidth = ((w - totalSpacing) / numBars).coerceAtLeast(minBarWidthPx)
                        val corner = CornerRadius(barWidth * 0.5f, barWidth * 0.5f)
                        val capRadius = (barWidth * 0.5f).coerceAtMost(maxCapRadiusPx)

                        for (i in 0 until numBars) {
                            val mag = frequencies[i].coerceIn(0.04f, 1f)
                            val barHeight = h * mag * 0.95f
                            val x = i * (barWidth + barSpacingPx)
                            val y = h - barHeight

                            drawRoundRect(
                                brush = spectrumBrush,
                                topLeft = Offset(x, y),
                                size = Size(barWidth, barHeight),
                                cornerRadius = corner
                            )

                            drawCircle(
                                color = secondaryColor,
                                radius = capRadius,
                                center = Offset(x + barWidth * 0.5f, (y - maxCapRadiusPx).coerceAtLeast(0f))
                            )
                        }
                    }

                    VisualizerStyle.WAVEFORM -> {
                        val numSamples = waveform.size
                        if (numSamples > 1) {
                            reusableWavePath.reset()
                            val stepX = w / (numSamples - 1)
                            val centerY = h * 0.5f
                            val ampScale = centerY * 0.85f

                            for (i in 0 until numSamples) {
                                val s = waveform[i].coerceIn(-1f, 1f)
                                val x = i * stepX
                                val y = centerY + (s * ampScale)
                                if (i == 0) reusableWavePath.moveTo(x, y) else reusableWavePath.lineTo(x, y)
                            }

                            drawPath(
                                path = reusableWavePath,
                                brush = waveformBrush,
                                style = waveStroke
                            )
                        }
                    }

                    VisualizerStyle.CIRCULAR_SPECTRUM -> {
                        val numBars = frequencies.size.coerceAtMost(32)
                        val angleStep = (2.0 * Math.PI / numBars).toFloat()
                        val rotRad = Math.toRadians(rotationAnim.value.toDouble()).toFloat()

                        for (i in 0 until numBars) {
                            val angle = i * angleStep + rotRad
                            val mag = frequencies[i].coerceIn(0.05f, 1f)
                            val barLength = baseRadius * 0.9f * mag
                            val cosA = cos(angle)
                            val sinA = sin(angle)

                            drawLine(
                                brush = circularBrush,
                                start = Offset(center.x + baseRadius * cosA, center.y + baseRadius * sinA),
                                end = Offset(center.x + (baseRadius + barLength) * cosA, center.y + (baseRadius + barLength) * sinA),
                                strokeWidth = stroke3Px,
                                cap = StrokeCap.Round
                            )
                        }

                        drawCircle(
                            color = primaryColor.copy(alpha = 0.3f),
                            radius = baseRadius,
                            center = center,
                            style = ringStroke
                        )
                    }

                    VisualizerStyle.AUDIO_RADAR -> {
                        val sampleCount = frequencies.size.coerceAtMost(8)
                        var sum = 0f
                        for (i in 0 until sampleCount) {
                            sum += frequencies[i]
                        }
                        val avgMag = if (sampleCount > 0) (sum / sampleCount).coerceIn(0.05f, 1f) else 0.05f

                        for (ring in 1..4) {
                            val ringRadius = (maxRadius * 0.25f * ring) * (0.8f + avgMag * 0.2f)
                            drawCircle(
                                color = if (ring % 2 == 0) primaryColor.copy(alpha = 0.25f * avgMag) else secondaryColor.copy(alpha = 0.35f * avgMag),
                                radius = ringRadius,
                                center = center,
                                style = ringStroke
                            )
                        }

                        val sweepAngle = Math.toRadians(rotationAnim.value.toDouble()).toFloat()
                        drawLine(
                            color = secondaryColor.copy(alpha = 0.7f),
                            start = center,
                            end = Offset(center.x + maxRadius * cos(sweepAngle), center.y + maxRadius * sin(sweepAngle)),
                            strokeWidth = stroke2Px,
                            cap = StrokeCap.Round
                        )
                    }

                    VisualizerStyle.NEBULA_PARTICLES -> {
                        val numParticles = if (motionState.isLowRamDevice || motionState.isPowerSaveMode) 14 else 24
                        val angleStep = (2.0 * Math.PI / numParticles).toFloat()
                        val rotOffset = rotationAnim.value * 0.02f
                        val distScale = minOf(w, h) * 0.38f

                        for (i in 0 until numParticles) {
                            val mag = frequencies[i % frequencies.size].coerceIn(0.1f, 1f)
                            val angle = i * angleStep + rotOffset
                            val dist = distScale * mag
                            val particleColor = if (i % 2 == 0) primaryColor else secondaryColor
                            drawCircle(
                                color = particleColor.copy(alpha = (mag * 0.8f).coerceIn(0.2f, 1f)),
                                radius = stroke3Px * (1f + mag * 1.5f),
                                center = Offset(center.x + dist * cos(angle), center.y + dist * sin(angle))
                            )
                        }
                    }
                }
            }
        }
    )
}
