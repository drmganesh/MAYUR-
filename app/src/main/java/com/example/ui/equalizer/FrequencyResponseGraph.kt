package com.example.ui.equalizer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.PlusJakartaFontFamily
import ui.theme.LocalStudioDynamicColors
import kotlin.math.abs

private val EQ_GRID_LEVELS_DB = floatArrayOf(12f, 6f, 0f, -6f, -12f)
private val EQ_DECADE_FRACS = floatArrayOf(0.233f, 0.566f, 0.90f)
private val EQ_BAND_LABELS = listOf("31", "62", "125", "250", "500", "1K", "2K", "4K", "8K", "16K")

/**
 * Real-Time Combined Frequency Response Graph (20 Hz – 20 kHz, ±15 dB) in AMOLED studio console style.
 * Displays the combined 10-band EQ + Bass/Treble shelves + Master Filter + AutoEq curve in glowing
 * neon green, plus an optional dashed AutoEq reference overlay.
 */
@Composable
fun FrequencyResponseGraph(
    curveDb: FloatArray,
    isEnabled: Boolean,
    modifier: Modifier = Modifier,
    autoEqCurveDb: FloatArray? = null,
    autoEqActive: Boolean = false
) {
    val dynColors = LocalStudioDynamicColors.current
    val activeColor = if (isEnabled) dynColors.primaryAccent else EqConsolePalette.TextMuted
    val autoEqColor = dynColors.supportingAccent

    val aePath = remember { Path() }
    val linePath = remember { Path() }
    val fillPath = remember { Path() }
    val gridDashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(4f, 6f)) }
    val autoEqDashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) }
    val fillBrush = remember(activeColor) {
        Brush.verticalGradient(
            colors = listOf(
                activeColor.copy(alpha = 0.24f),
                activeColor.copy(alpha = 0.02f),
                activeColor.copy(alpha = 0.22f)
            )
        )
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (isEnabled) dynColors.darkSurfaceTint else EqConsolePalette.SurfaceCard,
        border = BorderStroke(
            1.dp,
            if (isEnabled) dynColors.cardHighlightBorder else EqConsolePalette.BorderSubtle
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("eq_frequency_response_graph")
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "FREQUENCY RESPONSE (20 Hz – 20 kHz)",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    color = EqConsolePalette.TextMuted
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (autoEqActive) {
                        Text(
                            text = "— AutoEq",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = autoEqColor
                        )
                    }
                    Text(
                        text = if (isEnabled) "LIVE" else "BYPASS",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = activeColor
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
            ) {
                val w = size.width
                val h = size.height
                val midY = h / 2f
                val maxDb = 16.5f

                // Horizontal dB reference lines (+12, +6, 0, -6, -12 dB)
                for (db in EQ_GRID_LEVELS_DB) {
                    val y = midY - (db / maxDb) * (h * 0.46f)
                    val isZero = abs(db) < 0.1f
                    drawLine(
                        color = if (isZero) EqConsolePalette.BorderActive else EqConsolePalette.BorderSubtle.copy(alpha = 0.55f),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = if (isZero) 1.2.dp.toPx() else 0.7.dp.toPx()
                    )
                }

                // Vertical decade markers (~100 Hz, 1 kHz, 10 kHz)
                for (frac in EQ_DECADE_FRACS) {
                    val x = w * frac
                    drawLine(
                        color = EqConsolePalette.BorderSubtle.copy(alpha = 0.45f),
                        start = Offset(x, 0f),
                        end = Offset(x, h),
                        strokeWidth = 0.7.dp.toPx(),
                        pathEffect = gridDashEffect
                    )
                }

                // Optional AutoEq-only dashed curve overlay
                if (autoEqActive && autoEqCurveDb != null && autoEqCurveDb.size >= 2) {
                    aePath.reset()
                    val count = autoEqCurveDb.size
                    for (i in 0 until count) {
                        val x = (i.toFloat() / (count - 1)) * w
                        val db = autoEqCurveDb[i].coerceIn(-maxDb, maxDb)
                        val y = midY - (db / maxDb) * (h * 0.46f)
                        if (i == 0) aePath.moveTo(x, y) else aePath.lineTo(x, y)
                    }
                    drawPath(
                        path = aePath,
                        color = autoEqColor.copy(alpha = 0.85f),
                        style = Stroke(
                            width = 1.6.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = autoEqDashEffect
                        )
                    )
                }

                // Main combined response curve + soft neon fill
                if (curveDb.size >= 2) {
                    linePath.reset()
                    fillPath.reset()
                    val count = curveDb.size
                    for (i in 0 until count) {
                        val x = (i.toFloat() / (count - 1)) * w
                        val db = if (isEnabled) curveDb[i].coerceIn(-maxDb, maxDb) else 0f
                        val y = midY - (db / maxDb) * (h * 0.46f)
                        if (i == 0) {
                            linePath.moveTo(x, y)
                            fillPath.moveTo(x, midY)
                            fillPath.lineTo(x, y)
                        } else {
                            linePath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                    }
                    fillPath.lineTo(w, midY)
                    fillPath.close()

                    drawPath(
                        path = fillPath,
                        brush = fillBrush
                    )
                    if (isEnabled) {
                        drawPath(
                            path = linePath,
                            color = dynColors.highlightColor.copy(alpha = 0.34f),
                            style = Stroke(width = 5.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                    drawPath(
                        path = linePath,
                        color = activeColor,
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                EQ_BAND_LABELS.forEach { label ->
                    Text(
                        text = label,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        color = EqConsolePalette.TextMuted
                    )
                }
            }
        }
    }
}
