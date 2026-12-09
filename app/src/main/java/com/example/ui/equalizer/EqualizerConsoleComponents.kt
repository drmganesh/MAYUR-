package com.example.ui.equalizer

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import ui.theme.LocalStudioDynamicColors
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin

/**
 * Pure AMOLED dark studio console palette modeled on high-contrast hardware audio consoles.
 */
object EqConsolePalette {
    val Background = Color(0xFF000000)
    val SurfaceCard = Color(0xFF111214)
    val SurfaceElevated = Color(0xFF191B1F)
    val SurfacePill = Color(0xFF1E2025)
    val SurfaceKnob = Color(0xFF14161A)
    val SurfaceKnobInner = Color(0xFF22252C)
    val GrooveTrack = Color(0xFF25282E)
    val BorderSubtle = Color(0xFF2B2E36)
    val BorderActive = Color(0xFF3F4550)

    val NeonGreen = Color(0xFF7CFF50)
    val NeonGreenDim = Color(0xFF2B5E1E)
    val DynamicCyan = Color(0xFF38E8FF)
    val AmberMeter = Color(0xFFFFB547)
    val VolumeCrimson = Color(0xFFFF4D5A)
    val AutoEqMint = Color(0xFF5CE1E6)

    val TextPrimary = Color(0xFFF4F6F9)
    val TextSecondary = Color(0xFF9EA5B2)
    val TextMuted = Color(0xFF676F7D)
    val DisabledTrack = Color(0xFF2E3138)
}

enum class EqualizerConsoleTab(val title: String, val testTag: String) {
    EQUALIZER("EQ", "eq_tab_equalizer"),
    EFFECTS("Effects", "eq_tab_effects"),
    PRESETS("Presets", "eq_tab_presets")
}

fun formatSignedDb(db: Float): String {
    val safe = if (db.isFinite()) db else 0f
    return if (abs(safe) < 0.05f) "0.0" else String.format(Locale.US, "%+.1f", safe)
}

fun formatFrequencyHz(hz: Float): String {
    val safe = if (hz.isFinite()) hz else 0f
    return when {
        safe >= 10000f -> String.format(Locale.US, "%.0fk", safe / 1000f)
        safe >= 1000f -> String.format(Locale.US, "%.1fk", safe / 1000f)
        else -> String.format(Locale.US, "%.0f", safe)
    }
}

/**
 * Hardware-grade vertical console fader with rounded track, glowing neon green active bar
 * expanding from 0 dB center, sculpted pill thumb with white center notch, live Dynamic Mode
 * offset indicator, vertical drag control, and double-tap reset to neutral.
 */
@Composable
fun ProVerticalFader(
    label: String,
    value: Float,
    minValue: Float,
    maxValue: Float,
    isEnabled: Boolean,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    defaultValue: Float = 0f,
    dynamicOffsetDb: Float = 0f,
    accentColor: Color = LocalStudioDynamicColors.current.primaryAccent,
    glowColor: Color = LocalStudioDynamicColors.current.highlightColor,
    trackHeight: Dp = 186.dp,
    valueText: String = formatSignedDb(value),
    testTagName: String = ""
) {
    val dynColors = LocalStudioDynamicColors.current
    val view = LocalView.current
    val latestValue by rememberUpdatedState(value)
    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestEnabled by rememberUpdatedState(isEnabled)
    val range = (maxValue - minValue).coerceAtLeast(0.001f)
    val normalized = ((value - minValue) / range).coerceIn(0f, 1f)
    val zeroNorm = ((defaultValue - minValue) / range).coerceIn(0f, 1f)
    val dynEndNorm = (((value + dynamicOffsetDb) - minValue) / range).coerceIn(0f, 1f)

    var lastDetentZero by remember { mutableFloatStateOf(value) }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .width(34.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "$label fader"
                stateDescription = "$valueText dB"
            }
            .then(if (testTagName.isNotBlank()) Modifier.testTag(testTagName) else Modifier)
    ) {
        Text(
            text = valueText,
            fontFamily = FontFamily.Monospace,
            fontSize = 8.sp,
            fontWeight = FontWeight.SemiBold,
            color = when {
                !isEnabled -> EqConsolePalette.TextMuted
                abs(value - defaultValue) > 0.05f -> accentColor
                else -> EqConsolePalette.TextSecondary
            },
            maxLines = 1,
            softWrap = false
        )

        Spacer(modifier = Modifier.height(4.dp))

        Box(
            modifier = Modifier
                .width(34.dp)
                .height(trackHeight)
                .pointerInput(minValue, maxValue, defaultValue) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (latestEnabled) {
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                latestOnChange(defaultValue)
                            }
                        },
                        onTap = { offset ->
                            if (latestEnabled) {
                                val padY = 14.dp.toPx()
                                val usable = (size.height - padY * 2f).coerceAtLeast(1f)
                                val frac = (1f - ((offset.y - padY) / usable)).coerceIn(0f, 1f)
                                val target = (minValue + frac * range).coerceIn(minValue, maxValue)
                                val snapped = if (abs(target - defaultValue) < range * 0.015f) defaultValue else target
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                latestOnChange(snapped)
                            }
                        }
                    )
                }
                .pointerInput(minValue, maxValue, defaultValue) {
                    detectDragGestures(
                        onDrag = { change, dragAmount ->
                            if (!latestEnabled) return@detectDragGestures
                            change.consume()
                            val padY = 14.dp.toPx()
                            val usable = (size.height - padY * 2f).coerceAtLeast(1f)
                            val deltaVal = (-dragAmount.y / usable) * range
                            var next = (latestValue + deltaVal).coerceIn(minValue, maxValue)
                            if (abs(next - defaultValue) < range * 0.012f && abs(deltaVal) < range * 0.04f) {
                                next = defaultValue
                            }
                            if ((lastDetentZero < defaultValue && next >= defaultValue) ||
                                (lastDetentZero > defaultValue && next <= defaultValue)
                            ) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                            lastDetentZero = next
                            latestOnChange(next)
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val padY = 14.dp.toPx()
                val trackTop = padY
                val trackBottom = size.height - padY
                val trackH = (trackBottom - trackTop).coerceAtLeast(1f)
                val trackW = 6.dp.toPx()
                val zeroY = trackBottom - zeroNorm * trackH
                val thumbY = trackBottom - normalized * trackH
                val activeClr = if (isEnabled) accentColor else EqConsolePalette.DisabledTrack

                // Subtle 0 dB tick notch
                drawLine(
                    color = EqConsolePalette.BorderActive,
                    start = Offset(cx - 10.dp.toPx(), zeroY),
                    end = Offset(cx + 10.dp.toPx(), zeroY),
                    strokeWidth = 1.dp.toPx()
                )

                // Recessed dark track groove
                drawRoundRect(
                    color = EqConsolePalette.GrooveTrack,
                    topLeft = Offset(cx - trackW / 2f, trackTop),
                    size = Size(trackW, trackH),
                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                )

                // Dynamic mode real-time offset overlay bar
                if (isEnabled && abs(dynamicOffsetDb) > 0.08f) {
                    val dynY = trackBottom - dynEndNorm * trackH
                    val dTop = minOf(thumbY, dynY)
                    val dHeight = abs(dynY - thumbY).coerceAtLeast(2.dp.toPx())
                    drawRoundRect(
                        color = dynColors.secondaryAccent.copy(alpha = 0.68f),
                        topLeft = Offset(cx - trackW / 2f, dTop),
                        size = Size(trackW, dHeight),
                        cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                    )
                }

                // Glowing active bar from 0 dB center to thumb
                val fillTop = minOf(zeroY, thumbY)
                val fillH = abs(thumbY - zeroY)
                if (fillH > 1f) {
                    if (isEnabled) {
                        drawRoundRect(
                            color = glowColor.copy(alpha = 0.24f),
                            topLeft = Offset(cx - (trackW + 7.dp.toPx()) / 2f, fillTop),
                            size = Size(trackW + 7.dp.toPx(), fillH),
                            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                        )
                        drawRoundRect(
                            color = activeClr.copy(alpha = 0.30f),
                            topLeft = Offset(cx - (trackW + 4.dp.toPx()) / 2f, fillTop),
                            size = Size(trackW + 4.dp.toPx(), fillH),
                            cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                        )
                    }
                    drawRoundRect(
                        color = activeClr,
                        topLeft = Offset(cx - trackW / 2f, fillTop),
                        size = Size(trackW, fillH),
                        cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                    )
                }

                // Hardware pill thumb cap with crisp white center indicator dash
                val thumbW = 19.dp.toPx()
                val thumbH = 11.dp.toPx()
                drawRoundRect(
                    color = Color(0xFF0A0B0D),
                    topLeft = Offset(cx - thumbW / 2f - 1.dp.toPx(), thumbY - thumbH / 2f - 1.dp.toPx()),
                    size = Size(thumbW + 2.dp.toPx(), thumbH + 2.dp.toPx()),
                    cornerRadius = CornerRadius(thumbH / 2f, thumbH / 2f)
                )
                drawRoundRect(
                    color = if (isEnabled) Color(0xFF2C3038) else Color(0xFF1F2126),
                    topLeft = Offset(cx - thumbW / 2f, thumbY - thumbH / 2f),
                    size = Size(thumbW, thumbH),
                    cornerRadius = CornerRadius(thumbH / 2f, thumbH / 2f)
                )
                drawRoundRect(
                    color = if (isEnabled && abs(value - defaultValue) > 0.05f) activeClr else EqConsolePalette.BorderActive,
                    topLeft = Offset(cx - thumbW / 2f, thumbY - thumbH / 2f),
                    size = Size(thumbW, thumbH),
                    cornerRadius = CornerRadius(thumbH / 2f, thumbH / 2f),
                    style = Stroke(width = 1.dp.toPx())
                )
                drawLine(
                    color = if (isEnabled) Color.White else EqConsolePalette.TextMuted,
                    start = Offset(cx - 5.dp.toPx(), thumbY),
                    end = Offset(cx + 5.dp.toPx(), thumbY),
                    strokeWidth = 1.6.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = label,
            fontFamily = PlusJakartaFontFamily,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = if (isEnabled) EqConsolePalette.TextSecondary else EqConsolePalette.TextMuted,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Hardware-style rotary studio knob with glowing arc track, calibration ticks, metallic dial face,
 * glowing pointer notch, smooth vertical/horizontal drag, and double-tap reset.
 */
@Composable
fun ProRotaryKnob(
    label: String,
    value: Float,
    minValue: Float,
    maxValue: Float,
    defaultValue: Float,
    valueText: String,
    isEnabled: Boolean,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    knobSize: Dp = 92.dp,
    accentColor: Color = LocalStudioDynamicColors.current.primaryAccent,
    bipolar: Boolean = false,
    logarithmic: Boolean = false,
    unitSubtitle: String? = null,
    testTagName: String = ""
) {
    val view = LocalView.current
    val latestValue by rememberUpdatedState(value)
    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestEnabled by rememberUpdatedState(isEnabled)

    fun valueToNorm(v: Float): Float {
        val clamped = v.coerceIn(minValue, maxValue)
        return if (logarithmic && minValue > 0f && maxValue > minValue) {
            (ln(clamped / minValue) / ln(maxValue / minValue)).coerceIn(0f, 1f)
        } else {
            ((clamped - minValue) / (maxValue - minValue).coerceAtLeast(1e-5f)).coerceIn(0f, 1f)
        }
    }

    fun normToValue(n: Float): Float {
        val clamped = n.coerceIn(0f, 1f)
        return if (logarithmic && minValue > 0f && maxValue > minValue) {
            (minValue * (maxValue / minValue).toDouble().pow(clamped.toDouble())).toFloat()
        } else {
            minValue + clamped * (maxValue - minValue)
        }
    }

    val norm = valueToNorm(value)
    val centerNorm = valueToNorm(defaultValue)
    var dragNorm by remember { mutableFloatStateOf(norm) }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .defaultMinSize(minWidth = 64.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "$label rotary knob"
                stateDescription = valueText
            }
            .then(if (testTagName.isNotBlank()) Modifier.testTag(testTagName) else Modifier)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(knobSize)
                .pointerInput(minValue, maxValue, defaultValue, logarithmic) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (latestEnabled) {
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                latestOnChange(defaultValue)
                            }
                        }
                    )
                }
                .pointerInput(minValue, maxValue, defaultValue, logarithmic) {
                    detectDragGestures(
                        onDragStart = {
                            dragNorm = valueToNorm(latestValue)
                        },
                        onDrag = { change, dragAmount ->
                            if (!latestEnabled) return@detectDragGestures
                            change.consume()
                            val sensitivity = 1f / (knobSize.toPx() * 2.4f).coerceAtLeast(140f)
                            val deltaNorm = (-dragAmount.y + dragAmount.x * 0.45f) * sensitivity
                            dragNorm = (dragNorm + deltaNorm).coerceIn(0f, 1f)
                            var next = normToValue(dragNorm)
                            if (bipolar && abs(dragNorm - centerNorm) < 0.018f && abs(deltaNorm) < 0.04f) {
                                next = defaultValue
                            }
                            latestOnChange(next)
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val startAngle = 135f
                val totalSweep = 270f
                val strokeWidth = (size.minDimension * 0.055f).coerceIn(3.dp.toPx(), 5.5.dp.toPx())
                val arcInset = strokeWidth * 1.4f
                val arcSize = Size(size.width - arcInset * 2f, size.height - arcInset * 2f)
                val arcTopLeft = Offset(arcInset, arcInset)
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = size.minDimension / 2f
                val activeClr = if (isEnabled) accentColor else EqConsolePalette.DisabledTrack

                // Outer precision tick marks
                val tickCount = 21
                val tickOuterR = radius - 1.dp.toPx()
                val tickInnerR = radius - 4.dp.toPx()
                for (i in 0 until tickCount) {
                    val frac = i.toFloat() / (tickCount - 1)
                    val angleDeg = startAngle + frac * totalSweep
                    val rad = angleDeg * (PI / 180.0)
                    val isLit = if (bipolar) {
                        val lo = minOf(centerNorm, norm)
                        val hi = maxOf(centerNorm, norm)
                        frac in (lo - 0.01f)..(hi + 0.01f) && abs(norm - centerNorm) > 0.01f
                    } else {
                        frac <= norm + 0.01f && norm > 0.01f
                    }
                    val tickColor = if (isEnabled && isLit) activeClr.copy(alpha = 0.85f) else EqConsolePalette.BorderSubtle
                    drawLine(
                        color = tickColor,
                        start = Offset(center.x + (tickInnerR * cos(rad)).toFloat(), center.y + (tickInnerR * sin(rad)).toFloat()),
                        end = Offset(center.x + (tickOuterR * cos(rad)).toFloat(), center.y + (tickOuterR * sin(rad)).toFloat()),
                        strokeWidth = if (i == 0 || i == tickCount - 1 || i == tickCount / 2) 1.5.dp.toPx() else 1.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // Background arc groove
                drawArc(
                    color = EqConsolePalette.GrooveTrack,
                    startAngle = startAngle,
                    sweepAngle = totalSweep,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )

                // Active glowing arc
                val activeStart = if (bipolar) startAngle + minOf(centerNorm, norm) * totalSweep else startAngle
                val activeSweep = if (bipolar) abs(norm - centerNorm) * totalSweep else norm * totalSweep
                if (activeSweep > 0.5f) {
                    if (isEnabled) {
                        drawArc(
                            color = activeClr.copy(alpha = 0.28f),
                            startAngle = activeStart,
                            sweepAngle = activeSweep,
                            useCenter = false,
                            topLeft = arcTopLeft,
                            size = arcSize,
                            style = Stroke(width = strokeWidth * 2.2f, cap = StrokeCap.Round)
                        )
                    }
                    drawArc(
                        color = activeClr,
                        startAngle = activeStart,
                        sweepAngle = activeSweep,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }

                // Sculpted metallic knob dial
                val dialRadius = radius * 0.68f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(EqConsolePalette.SurfaceKnobInner, EqConsolePalette.SurfaceKnob),
                        center = Offset(center.x - dialRadius * 0.25f, center.y - dialRadius * 0.25f),
                        radius = dialRadius * 1.45f
                    ),
                    radius = dialRadius,
                    center = center
                )
                drawCircle(
                    color = EqConsolePalette.BorderSubtle,
                    radius = dialRadius,
                    center = center,
                    style = Stroke(width = 1.dp.toPx())
                )

                // Indicator notch
                val pointerAngleRad = (startAngle + norm * totalSweep) * (PI / 180.0)
                val notchInner = dialRadius * 0.44f
                val notchOuter = dialRadius * 0.86f
                drawLine(
                    color = if (isEnabled) activeClr else EqConsolePalette.TextMuted,
                    start = Offset(
                        center.x + (notchInner * cos(pointerAngleRad)).toFloat(),
                        center.y + (notchInner * sin(pointerAngleRad)).toFloat()
                    ),
                    end = Offset(
                        center.x + (notchOuter * cos(pointerAngleRad)).toFloat(),
                        center.y + (notchOuter * sin(pointerAngleRad)).toFloat()
                    ),
                    strokeWidth = 2.6.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Center value readout inside dial
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = valueText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = if (knobSize >= 96.dp) 12.sp else 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isEnabled) EqConsolePalette.TextPrimary else EqConsolePalette.TextMuted,
                    maxLines = 1
                )
                if (!unitSubtitle.isNullOrBlank()) {
                    Text(
                        text = unitSubtitle,
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 8.sp,
                        color = EqConsolePalette.TextMuted,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = label,
            fontFamily = OutfitFontFamily,
            fontSize = if (knobSize >= 96.dp) 13.sp else 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (isEnabled) EqConsolePalette.TextPrimary else EqConsolePalette.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Tactile dark charcoal pill button with neon green active ring (Equ, Limit, Compressor, Reset).
 */
@Composable
fun ConsolePillButton(
    text: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    activeColor: Color = LocalStudioDynamicColors.current.primaryAccent,
    icon: ImageVector? = null,
    testTagName: String = ""
) {
    val view = LocalView.current
    val bgColor = if (active && enabled) activeColor.copy(alpha = 0.16f) else EqConsolePalette.SurfacePill
    val borderColor = if (active && enabled) activeColor else EqConsolePalette.BorderSubtle
    val contentColor = when {
        !enabled -> EqConsolePalette.TextMuted
        active -> activeColor
        else -> EqConsolePalette.TextPrimary
    }

    Surface(
        onClick = {
            if (enabled) {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onClick()
            }
        },
        shape = RoundedCornerShape(24.dp),
        color = bgColor,
        border = BorderStroke(if (active && enabled) 1.2.dp else 0.85.dp, borderColor),
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
            .then(if (testTagName.isNotBlank()) Modifier.testTag(testTagName) else Modifier)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(16.dp)
                )
                if (text.isNotBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                }
            }
            if (text.isNotBlank()) {
                Text(
                    text = text,
                    fontFamily = OutfitFontFamily,
                    fontSize = 12.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                    color = contentColor,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Floating rounded AMOLED bottom console bar switching between EQ, Effects, and Presets.
 */
@Composable
fun ConsoleBottomNavBar(
    selectedTab: EqualizerConsoleTab,
    onSelectTab: (EqualizerConsoleTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val dynColors = LocalStudioDynamicColors.current
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = dynColors.darkSurfaceTint,
        border = BorderStroke(1.dp, dynColors.cardHighlightBorder),
        shadowElevation = 8.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .testTag("eq_bottom_console_nav")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            EqualizerConsoleTab.entries.forEach { tab ->
                val selected = tab == selectedTab
                val icon = when (tab) {
                    EqualizerConsoleTab.EQUALIZER -> Icons.Rounded.Equalizer
                    EqualizerConsoleTab.EFFECTS -> Icons.Rounded.GraphicEq
                    EqualizerConsoleTab.PRESETS -> Icons.Rounded.AutoAwesome
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            if (selected) dynColors.primaryAccent.copy(alpha = 0.16f) else Color.Transparent
                        )
                        .border(
                            width = if (selected) 1.dp else 0.dp,
                            color = if (selected) dynColors.primaryAccent.copy(alpha = 0.70f) else Color.Transparent,
                            shape = RoundedCornerShape(22.dp)
                        )
                        .clickable(role = Role.Tab) {
                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            onSelectTab(tab)
                        }
                        .testTag(tab.testTag),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = tab.title,
                        tint = if (selected) dynColors.primaryAccent else EqConsolePalette.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tab.title,
                        fontFamily = OutfitFontFamily,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) dynColors.primaryAccent else EqConsolePalette.TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
