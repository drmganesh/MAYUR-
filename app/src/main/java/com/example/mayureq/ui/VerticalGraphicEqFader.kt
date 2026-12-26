package com.example.mayureq.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.mayureq.model.formatFrequencyHz
import com.example.mayureq.model.snapToStep
import ui.theme.EditorialColors
import kotlin.math.abs

/**
 * Native vertical Graphic EQ fader built with Compose Canvas + single-finger pointer handling.
 *
 * Replaces the rotated horizontal Material 3 Slider (which was constrained to the column width and
 * clipped vertically). Supports:
 * - Direct tap on track to jump gain immediately
 * - Smooth single-finger vertical drag locked cleanly against parent vertical/horizontal scrolls
 * - Horizontal swipes passing cleanly through to the parent horizontalScroll row
 * - Thick rounded bipolar track with 0 dB detent line and subtle scale ticks
 * - Large, high-contrast thumb with animated press halo
 * - Full TalkBack progress semantics
 */
@Composable
internal fun VerticalGraphicEqFader(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    frequencyHz: Float,
    colors: EditorialColors,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    touchWidth: Dp = 60.dp,
    height: Dp = 252.dp,
    trackThickness: Dp = 10.dp,
    thumbDiameter: Dp = 28.dp,
    stepDb: Float = 0.5f
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val viewConfig = LocalViewConfiguration.current

    val currentValue by rememberUpdatedState(value.coerceIn(valueRange.start, valueRange.endInclusive))
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentHaptic by rememberUpdatedState(haptic)

    var isPressed by remember { mutableStateOf(false) }

    val thumbScale by animateFloatAsState(
        targetValue = if (isPressed) 1.18f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "eq_fader_thumb_scale"
    )
    val haloAlpha by animateFloatAsState(
        targetValue = if (isPressed) 0.24f else 0.0f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "eq_fader_halo_alpha"
    )

    val minVal = valueRange.start
    val maxVal = valueRange.endInclusive
    val span = (maxVal - minVal).coerceAtLeast(0.001f)
    val verticalPaddingPx = with(density) { (thumbDiameter * 0.65f).toPx() }
    val touchSlop = viewConfig.touchSlop

    fun yToGain(y: Float, heightPx: Float): Float {
        val usable = (heightPx - verticalPaddingPx * 2f).coerceAtLeast(1f)
        val fractionFromTop = ((y - verticalPaddingPx) / usable).coerceIn(0f, 1f)
        val raw = maxVal - fractionFromTop * span
        val snapped = snapToStep(raw, stepDb).coerceIn(minVal, maxVal)
        return if (abs(snapped) < stepDb * 0.55f) 0f else snapped
    }

    val freqLabel = remember(frequencyHz) { "${formatFrequencyHz(frequencyHz)} Hz" }
    val stateLabel = remember(currentValue) { formatSignedDb(currentValue) }

    androidx.compose.foundation.layout.Box(
        modifier = modifier
            .width(touchWidth)
            .height(height)
            .semantics(mergeDescendants = true) {
                contentDescription = "$freqLabel equalizer band"
                stateDescription = stateLabel
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = currentValue,
                    range = valueRange,
                    steps = ((span / stepDb).toInt() - 1).coerceAtLeast(0)
                )
                setProgress { target ->
                    val clamped = snapToStep(target.coerceIn(minVal, maxVal), stepDb)
                    currentOnValueChange(clamped)
                    true
                }
            }
            .pointerInput(minVal, maxVal, stepDb, verticalPaddingPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val pointerId = down.id
                    val totalHeightPx = size.height.toFloat()
                    var lastEmitted = currentValue
                    var dragMode = 0 // 0 = undecided, 1 = vertical fader drag, -1 = yielded to horizontal scroll
                    var totalDx = 0f
                    var totalDy = 0f
                    var lastY = down.position.y
                    var lastX = down.position.x

                    // Handle both quick tap-on-track and smooth single-finger vertical dragging
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break

                        if (!change.pressed) {
                            if (dragMode == 0 && !change.isConsumed) {
                                // Direct tap on track jumps gain immediately
                                val tappedGain = yToGain(down.position.y, totalHeightPx)
                                if (tappedGain != lastEmitted) {
                                    currentOnValueChange(tappedGain)
                                    currentHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                } else if (tappedGain == 0f) {
                                    currentHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                            isPressed = false
                            break
                        }

                        if (change.positionChanged()) {
                            totalDx += change.position.x - lastX
                            totalDy += change.position.y - lastY
                            lastX = change.position.x
                            lastY = change.position.y

                            if (dragMode == 0) {
                                val adx = abs(totalDx)
                                val ady = abs(totalDy)
                                if (adx > touchSlop || ady > touchSlop) {
                                    if (ady >= adx * 0.85f) {
                                        dragMode = 1
                                        isPressed = true
                                    } else {
                                        dragMode = -1
                                        isPressed = false
                                    }
                                }
                            }

                            if (dragMode == 1) {
                                change.consume()
                                val next = yToGain(change.position.y, totalHeightPx)
                                if (next != lastEmitted) {
                                    val crossedZero = (lastEmitted < 0f && next >= 0f) ||
                                        (lastEmitted > 0f && next <= 0f) ||
                                        (next == 0f && lastEmitted != 0f)
                                    lastEmitted = next
                                    currentOnValueChange(next)
                                    if (crossedZero) {
                                        currentHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                            }
                        }
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f

            val trackW = trackThickness.toPx()
            val trackTop = verticalPaddingPx
            val trackBottom = (h - verticalPaddingPx).coerceAtLeast(trackTop + 1f)
            val trackLen = trackBottom - trackTop
            val corner = CornerRadius(trackW * 0.5f, trackW * 0.5f)

            val zeroFraction = ((maxVal - 0f) / span).coerceIn(0f, 1f)
            val zeroY = trackTop + zeroFraction * trackLen

            val valueFraction = ((maxVal - currentValue) / span).coerceIn(0f, 1f)
            val thumbY = trackTop + valueFraction * trackLen

            // Subtle side scale ticks (+18, +9, 0, -9, -18) for accurate visual alignment
            val tickFractions = floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f)
            val tickGap = trackW * 0.5f + 4.dp.toPx()
            for (tf in tickFractions) {
                val ty = trackTop + tf * trackLen
                val isCenter = abs(tf - zeroFraction) < 0.01f
                val tickLen = if (isCenter) 9.dp.toPx() else 5.dp.toPx()
                val tickColor = if (isCenter) {
                    colors.textSecondary.copy(alpha = 0.65f)
                } else {
                    colors.cardBorder.copy(alpha = 0.75f)
                }
                val tickStroke = if (isCenter) 2.dp.toPx() else 1.25.dp.toPx()

                drawLine(
                    color = tickColor,
                    start = Offset(cx - tickGap - tickLen, ty),
                    end = Offset(cx - tickGap, ty),
                    strokeWidth = tickStroke,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = tickColor,
                    start = Offset(cx + tickGap, ty),
                    end = Offset(cx + tickGap + tickLen, ty),
                    strokeWidth = tickStroke,
                    cap = StrokeCap.Round
                )
            }

            // Inactive track capsule
            drawRoundRect(
                color = colors.cardBorder.copy(alpha = 0.55f),
                topLeft = Offset(cx - trackW * 0.5f, trackTop),
                size = Size(trackW, trackLen),
                cornerRadius = corner
            )
            drawRoundRect(
                color = colors.surfaceTinted.copy(alpha = 0.5f),
                topLeft = Offset(cx - trackW * 0.5f + 1.dp.toPx(), trackTop + 1.dp.toPx()),
                size = Size(
                    (trackW - 2.dp.toPx()).coerceAtLeast(1f),
                    (trackLen - 2.dp.toPx()).coerceAtLeast(1f)
                ),
                cornerRadius = corner
            )

            // Active bipolar fill from 0 dB center to thumb
            val activeTop = minOf(zeroY, thumbY)
            val activeHeight = abs(thumbY - zeroY)
            if (activeHeight > 0.5f) {
                drawRoundRect(
                    color = colors.accentStrong,
                    topLeft = Offset(cx - trackW * 0.5f, activeTop),
                    size = Size(trackW, activeHeight),
                    cornerRadius = corner
                )
            }

            // Animated touch feedback halo when dragging
            val baseRadius = thumbDiameter.toPx() * 0.5f
            if (haloAlpha > 0.01f) {
                drawCircle(
                    color = colors.accentStrong.copy(alpha = haloAlpha),
                    radius = baseRadius * 1.55f,
                    center = Offset(cx, thumbY)
                )
            }

            // Large high-contrast thumb with crisp surface border and center dot
            val thumbRadius = baseRadius * thumbScale
            drawCircle(
                color = colors.surface.copy(alpha = 0.4f),
                radius = thumbRadius + 2.dp.toPx(),
                center = Offset(cx, thumbY + 1.5.dp.toPx())
            )
            drawCircle(
                color = colors.accentStrong,
                radius = thumbRadius,
                center = Offset(cx, thumbY)
            )
            drawCircle(
                color = colors.surface,
                radius = thumbRadius,
                center = Offset(cx, thumbY),
                style = Stroke(width = 2.5.dp.toPx())
            )
            drawCircle(
                color = colors.surface,
                radius = (4.dp.toPx() * thumbScale).coerceAtLeast(3.dp.toPx()),
                center = Offset(cx, thumbY)
            )
        }
    }
}
