package com.example.mayureq.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mayureq.dsp.FilterCoefficientCalculator
import com.example.mayureq.model.AudioPerformanceSnapshot
import com.example.mayureq.model.MayurEqConfig
import com.example.mayureq.model.MayurEqMode
import com.example.mayureq.model.formatFrequencyHz
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import ui.theme.EditorialColors
import java.util.Locale
import kotlin.math.ln

private val GRAPH_FREQS_GRID = doubleArrayOf(31.5, 63.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)
private const val GRAPH_MIN_HZ = 20.0
private const val GRAPH_MAX_HZ = 20_000.0
private const val GRAPH_DB_RANGE = 18f

/**
 * Exact mathematical composite transfer-function visualizer plotting |H(e^{jω})|
 * directly from [FilterCoefficientCalculator] at the active stream sample rate.
 */
@Composable
fun FrequencyResponseGraph(
    config: MayurEqConfig,
    sampleRateHz: Int,
    telemetry: AudioPerformanceSnapshot,
    colors: EditorialColors,
    modifier: Modifier = Modifier
) {
    val freqGrid = remember { FilterCoefficientCalculator.logFrequencyGrid(128, GRAPH_MIN_HZ, GRAPH_MAX_HZ) }
    val responseDb = remember(config, sampleRateHz) {
        FilterCoefficientCalculator.computeCompositeResponseDb(
            config = config,
            sampleRateHz = sampleRateHz,
            frequenciesHz = freqGrid,
            includePreamp = false
        )
    }

    val curveColor = if (config.enabled) colors.accentStrong else colors.textSecondary.copy(alpha = 0.55f)
    val zeroLineColor = colors.textSecondary.copy(alpha = 0.35f)
    val gridColor = colors.cardBorder.copy(alpha = 0.5f)
    val logRange = remember { ln(GRAPH_MAX_HZ / GRAPH_MIN_HZ) }

    val markerCoords = remember(config, sampleRateHz, responseDb) {
        if (!config.enabled) emptyList()
        else if (config.mode == MayurEqMode.GRAPHIC) {
            val g = config.graphic.normalized()
            val freqs = g.bandFrequencies(sampleRateHz)
            freqs.mapIndexed { idx, f ->
                val xFrac = (ln(f.toDouble().coerceIn(GRAPH_MIN_HZ, GRAPH_MAX_HZ) / GRAPH_MIN_HZ) / logRange).toFloat()
                val yDb = g.gainsDb.getOrElse(idx) { 0f }
                xFrac to yDb
            }
        } else {
            config.parametricBands.filter { it.enabled }.map { b ->
                val xFrac = (ln(b.frequencyHz.toDouble().coerceIn(GRAPH_MIN_HZ, GRAPH_MAX_HZ) / GRAPH_MIN_HZ) / logRange).toFloat()
                val yDb = if (b.filterType.usesGain) b.gainDb else 0f
                xFrac to yDb
            }
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("mayur_eq_response_graph"),
        shape = RoundedCornerShape(22.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.cardBorder)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (!config.enabled) "BYPASSED • FLAT RESPONSE" else "${config.mode.label.uppercase(Locale.US)} RESPONSE",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 0.8.sp,
                    color = if (config.enabled) colors.accentStrong else colors.textSecondary
                )
                Text(
                    text = "${sampleRateHz / 1000.0} kHz • Float32",
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = colors.textSecondary
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val padTop = 8f
                    val padBottom = 18f
                    val plotH = (h - padTop - padBottom).coerceAtLeast(10f)
                    val zeroY = padTop + plotH * 0.5f

                    // Horizontal dB lines (-18, -9, 0, +9, +18)
                    val dbMarks = floatArrayOf(-18f, -9f, 0f, 9f, 18f)
                    for (db in dbMarks) {
                        val y = zeroY - (db / GRAPH_DB_RANGE) * (plotH * 0.48f)
                        drawLine(
                            color = if (db == 0f) zeroLineColor else gridColor,
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = if (db == 0f) 2f else 1f
                        )
                    }

                    // Vertical log frequency lines
                    for (f in GRAPH_FREQS_GRID) {
                        val x = ((ln(f / GRAPH_MIN_HZ) / logRange) * w).toFloat()
                        drawLine(
                            color = gridColor,
                            start = Offset(x, padTop),
                            end = Offset(x, padTop + plotH),
                            strokeWidth = 1f
                        )
                    }

                    // Build composite applied response path & fill
                    val linePath = Path()
                    val fillPath = Path()
                    for (i in responseDb.indices) {
                        val f = freqGrid[i]
                        val x = ((ln(f / GRAPH_MIN_HZ) / logRange) * w).toFloat()
                        val clampedDb = responseDb[i].coerceIn(-GRAPH_DB_RANGE, GRAPH_DB_RANGE)
                        val y = zeroY - (clampedDb / GRAPH_DB_RANGE) * (plotH * 0.48f)
                        if (i == 0) {
                            linePath.moveTo(x, y)
                            fillPath.moveTo(x, zeroY)
                            fillPath.lineTo(x, y)
                        } else {
                            linePath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                    }
                    fillPath.lineTo(w, zeroY)
                    fillPath.close()

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                curveColor.copy(alpha = if (config.enabled) 0.28f else 0.08f),
                                Color.Transparent
                            ),
                            startY = padTop,
                            endY = padTop + plotH
                        )
                    )
                    drawPath(
                        path = linePath,
                        color = curveColor,
                        style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )

                    // Band markers
                    for ((xFrac, yDb) in markerCoords) {
                        val x = (xFrac * w).coerceIn(4f, w - 4f)
                        val y = (zeroY - (yDb.coerceIn(-GRAPH_DB_RANGE, GRAPH_DB_RANGE) / GRAPH_DB_RANGE) * (plotH * 0.48f))
                            .coerceIn(padTop, padTop + plotH)
                        drawCircle(color = colors.surface, radius = 6.5f, center = Offset(x, y))
                        drawCircle(color = curveColor, radius = 4.5f, center = Offset(x, y))
                    }
                }

                // Bottom frequency labels
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf("31", "125", "500", "2k", "8k", "16k").forEach { lbl ->
                        Text(
                            text = lbl,
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 9.5.sp,
                            color = colors.textSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Compact live Peak & Gain Reduction meter strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MeterChip(
                    label = "IN",
                    valueText = formatDbMeter(telemetry.inputPeakDb),
                    fraction = dbToMeterFraction(telemetry.inputPeakDb),
                    accent = colors.textPrimary,
                    colors = colors,
                    modifier = Modifier.weight(1f)
                )
                MeterChip(
                    label = "OUT",
                    valueText = formatDbMeter(telemetry.outputPeakDb),
                    fraction = dbToMeterFraction(telemetry.outputPeakDb),
                    accent = if (telemetry.outputPeakDb > -0.6f) Color(0xFFE5534B) else colors.accentStrong,
                    colors = colors,
                    modifier = Modifier.weight(1f)
                )
                MeterChip(
                    label = "GR",
                    valueText = "-${String.format(Locale.US, "%.1f", maxOf(telemetry.compressorGainReductionDb, telemetry.limiterGainReductionDb))} dB",
                    fraction = (maxOf(telemetry.compressorGainReductionDb, telemetry.limiterGainReductionDb) / 18f).coerceIn(0f, 1f),
                    accent = Color(0xFFD99B26),
                    colors = colors,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun MeterChip(
    label: String,
    valueText: String,
    fraction: Float,
    accent: Color,
    colors: EditorialColors,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 9.5.sp,
                color = colors.textSecondary
            )
            Text(
                text = valueText,
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 9.5.sp,
                color = colors.textPrimary,
                maxLines = 1
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(colors.cardBorder.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(4.dp)
                    .background(accent, RoundedCornerShape(4.dp))
            )
        }
    }
}

private fun dbToMeterFraction(db: Float): Float {
    return ((db + 60f) / 60f).coerceIn(0f, 1f)
}

private fun formatDbMeter(db: Float): String {
    if (db <= -90f) return "-∞"
    return "${String.format(Locale.US, "%.1f", db)} dB"
}

@Suppress("unused")
private fun formatHzLabel(hz: Float): String = formatFrequencyHz(hz)
