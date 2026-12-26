package com.example.mayureq.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mayureq.model.AudioPerformanceSnapshot
import com.example.mayureq.model.MayurEqBounds
import com.example.mayureq.model.MayurEqConfig
import com.example.mayureq.model.formatFrequencyHz
import com.example.mayureq.model.snapToStep
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import ui.theme.EditorialColors
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun DynamicsTabContent(
    config: MayurEqConfig,
    telemetry: AudioPerformanceSnapshot,
    colors: EditorialColors,
    onUpdate: ((MayurEqConfig) -> MayurEqConfig) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Bass & Treble Shelf Tone Controls
        val tone = config.tone
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("BASS & TREBLE", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = colors.textPrimary)
                        Text("Independent Low-Shelf & High-Shelf filters", fontFamily = PlusJakartaFontFamily, fontSize = 11.5.sp, color = colors.textSecondary)
                    }
                    Switch(
                        checked = tone.enabled,
                        onCheckedChange = { enabled ->
                            onUpdate { it.copy(enabled = if (enabled) true else it.enabled, tone = it.tone.copy(enabled = enabled)) }
                        },
                        modifier = Modifier.testTag("mayur_eq_tone_switch")
                    )
                }
                LabeledPrecisionSlider(
                    label = "Bass Shelf Gain",
                    valueText = formatSignedDb(tone.bassGainDb),
                    value = tone.bassGainDb,
                    valueRange = -15f..15f,
                    colors = colors,
                    onValueChange = { v -> onUpdate { it.copy(enabled = true, tone = it.tone.copy(enabled = true, bassGainDb = snapToStep(v, 0.5f))) } }
                )
                LabeledPrecisionSlider(
                    label = "Bass Corner Frequency",
                    valueText = "${formatFrequencyHz(tone.bassFreqHz)} Hz",
                    value = tone.bassFreqHz,
                    valueRange = 35f..350f,
                    colors = colors,
                    onValueChange = { v -> onUpdate { it.copy(tone = it.tone.copy(bassFreqHz = snapToStep(v, 5f))) } }
                )
                LabeledPrecisionSlider(
                    label = "Treble Shelf Gain",
                    valueText = formatSignedDb(tone.trebleGainDb),
                    value = tone.trebleGainDb,
                    valueRange = -15f..15f,
                    colors = colors,
                    onValueChange = { v -> onUpdate { it.copy(enabled = true, tone = it.tone.copy(enabled = true, trebleGainDb = snapToStep(v, 0.5f))) } }
                )
                LabeledPrecisionSlider(
                    label = "Treble Corner Frequency",
                    valueText = "${formatFrequencyHz(tone.trebleFreqHz)} Hz",
                    value = tone.trebleFreqHz,
                    valueRange = 2_000f..16_000f,
                    colors = colors,
                    onValueChange = { v -> onUpdate { it.copy(tone = it.tone.copy(trebleFreqHz = snapToStep(v, 100f))) } }
                )
            }
        }

        // Compressor
        val comp = config.compressor
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("COMPRESSOR", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = colors.textPrimary)
                        Text(
                            "GR: -${String.format(Locale.US, "%.1f", telemetry.compressorGainReductionDb)} dB • Soft-Knee Stereo Linked",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 11.5.sp,
                            color = colors.textSecondary
                        )
                    }
                    Switch(
                        checked = comp.enabled,
                        onCheckedChange = { enabled ->
                            onUpdate { it.copy(enabled = if (enabled) true else it.enabled, compressor = it.compressor.copy(enabled = enabled)) }
                        },
                        modifier = Modifier.testTag("mayur_eq_compressor_switch")
                    )
                }
                LabeledPrecisionSlider(
                    label = "Threshold",
                    valueText = "${String.format(Locale.US, "%.1f", comp.thresholdDb)} dB",
                    value = comp.thresholdDb,
                    valueRange = -40f..0f,
                    colors = colors,
                    onValueChange = { v -> onUpdate { it.copy(enabled = true, compressor = it.compressor.copy(enabled = true, thresholdDb = snapToStep(v, 0.5f))) } }
                )
                LabeledPrecisionSlider(
                    label = "Ratio",
                    valueText = "${String.format(Locale.US, "%.1f", comp.ratio)} : 1",
                    value = comp.ratio,
                    valueRange = 1f..20f,
                    colors = colors,
                    onValueChange = { v -> onUpdate { it.copy(compressor = it.compressor.copy(ratio = snapToStep(v, 0.5f))) } }
                )
                LabeledPrecisionSlider(
                    label = "Attack",
                    valueText = "${String.format(Locale.US, "%.1f", comp.attackMs)} ms",
                    value = comp.attackMs,
                    valueRange = 0.5f..200f,
                    colors = colors,
                    onValueChange = { v -> onUpdate { it.copy(compressor = it.compressor.copy(attackMs = snapToStep(v, 0.5f))) } }
                )
                LabeledPrecisionSlider(
                    label = "Release",
                    valueText = "${comp.releaseMs.roundToInt()} ms",
                    value = comp.releaseMs,
                    valueRange = 10f..1000f,
                    colors = colors,
                    onValueChange = { v -> onUpdate { it.copy(compressor = it.compressor.copy(releaseMs = snapToStep(v, 5f))) } }
                )
                LabeledPrecisionSlider(
                    label = "Makeup Gain",
                    valueText = "+${String.format(Locale.US, "%.1f", comp.makeupGainDb)} dB",
                    value = comp.makeupGainDb,
                    valueRange = 0f..24f,
                    colors = colors,
                    onValueChange = { v -> onUpdate { it.copy(compressor = it.compressor.copy(makeupGainDb = snapToStep(v, 0.5f))) } }
                )
            }
        }

        // Limiter
        val lim = config.limiter
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("PEAK LIMITER", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = colors.textPrimary)
                        Text(
                            "GR: -${String.format(Locale.US, "%.1f", telemetry.limiterGainReductionDb)} dB • Clips prevented: ${telemetry.clippedSamplesPrevented}",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 11.5.sp,
                            color = colors.textSecondary
                        )
                    }
                    Switch(
                        checked = lim.enabled,
                        onCheckedChange = { enabled ->
                            onUpdate { it.copy(limiter = it.limiter.copy(enabled = enabled)) }
                        },
                        modifier = Modifier.testTag("mayur_eq_limiter_switch")
                    )
                }
                LabeledPrecisionSlider(
                    label = "Ceiling Threshold",
                    valueText = "${String.format(Locale.US, "%.1f", lim.thresholdDb)} dBFS",
                    value = lim.thresholdDb,
                    valueRange = -12f..0f,
                    colors = colors,
                    onValueChange = { v -> onUpdate { it.copy(limiter = it.limiter.copy(enabled = true, thresholdDb = snapToStep(v, 0.1f))) } }
                )
                LabeledPrecisionSlider(
                    label = "Attack",
                    valueText = "${String.format(Locale.US, "%.2f", lim.attackMs)} ms",
                    value = lim.attackMs,
                    valueRange = 0.05f..20f,
                    colors = colors,
                    onValueChange = { v -> onUpdate { it.copy(limiter = it.limiter.copy(attackMs = snapToStep(v, 0.05f))) } }
                )
                LabeledPrecisionSlider(
                    label = "Release",
                    valueText = "${lim.releaseMs.roundToInt()} ms",
                    value = lim.releaseMs,
                    valueRange = 5f..500f,
                    colors = colors,
                    onValueChange = { v -> onUpdate { it.copy(limiter = it.limiter.copy(releaseMs = snapToStep(v, 5f))) } }
                )
            }
        }
    }
}

@Composable
internal fun PreampTabContent(
    config: MayurEqConfig,
    telemetry: AudioPerformanceSnapshot,
    colors: EditorialColors,
    onUpdate: ((MayurEqConfig) -> MayurEqConfig) -> Unit
) {
    val autoOffset = config.recommendedAutoHeadroomDb()
    val effectiveDb = config.effectivePreampDb()

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("INPUT PREAMP", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = colors.textPrimary)
                    Text("Applied before EQ & Dynamics", fontFamily = PlusJakartaFontFamily, fontSize = 11.5.sp, color = colors.textSecondary)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "Effective",
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 10.5.sp,
                        color = colors.textSecondary
                    )
                    Text(
                        text = formatSignedDb(effectiveDb),
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 20.sp,
                        color = colors.accentStrong,
                        modifier = Modifier.testTag("mayur_eq_preamp_effective_value")
                    )
                }
            }

            LabeledPrecisionSlider(
                label = "Manual Preamp Gain",
                valueText = formatSignedDb(config.preamp.gainDb),
                value = config.preamp.gainDb,
                valueRange = MayurEqBounds.MIN_PREAMP_DB..MayurEqBounds.MAX_PREAMP_DB,
                colors = colors,
                onValueChange = { v ->
                    val snapped = snapToStep(v, 0.1f)
                        .coerceIn(MayurEqBounds.MIN_PREAMP_DB, MayurEqBounds.MAX_PREAMP_DB)
                    onUpdate { it.copy(enabled = true, preamp = it.preamp.copy(gainDb = snapped)) }
                },
                modifier = Modifier.testTag("mayur_eq_preamp_slider")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto-Headroom Protection", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = colors.textPrimary)
                    Text(
                        text = if (config.preamp.autoHeadroomCompensation) {
                            if (autoOffset < -0.04f) {
                                "Offsetting positive gain by ${formatSignedDb(autoOffset)}"
                            } else {
                                "No attenuation needed (headroom preserved)"
                            }
                        } else {
                            "Manual headroom control (rely on Peak Limiter)"
                        },
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.5.sp,
                        color = colors.textSecondary
                    )
                }
                Switch(
                    checked = config.preamp.autoHeadroomCompensation,
                    onCheckedChange = { enabled ->
                        onUpdate { it.copy(preamp = it.preamp.copy(autoHeadroomCompensation = enabled)) }
                    },
                    modifier = Modifier.testTag("mayur_eq_auto_headroom_switch")
                )
            }

            OutlinedButton(
                onClick = { onUpdate { it.copy(preamp = it.preamp.copy(gainDb = 0f)) } },
                modifier = Modifier
                    .align(Alignment.End)
                    .testTag("mayur_eq_preamp_reset_btn")
            ) {
                Text("Reset Preamp to 0.0 dB")
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "DSP Runtime • Avg ${String.format(Locale.US, "%.1f", telemetry.avgBlockProcessUs)} µs/block • Max ${String.format(Locale.US, "%.1f", telemetry.maxBlockProcessUs)} µs • Updates: ${telemetry.parameterUpdateCount}",
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.sp,
                color = colors.textSecondary
            )
        }
    }
}

@Composable
internal fun BalanceTabContent(
    config: MayurEqConfig,
    colors: EditorialColors,
    onUpdate: ((MayurEqConfig) -> MayurEqConfig) -> Unit
) {
    val bal = config.balance.balance.coerceIn(-1f, 1f)
    val leftGain = if (bal > 0f) (1f - bal) else 1f
    val rightGain = if (bal < 0f) (1f + bal) else 1f

    val label = when {
        abs(bal) < 0.02f -> "Center (0%)"
        bal < 0f -> "Left ${((abs(bal)) * 100f).roundToInt()}%"
        else -> "Right ${((abs(bal)) * 100f).roundToInt()}%"
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("STEREO BALANCE", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = colors.textPrimary)
                Text(label, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = colors.accentStrong)
            }

            LabeledPrecisionSlider(
                label = "Left ↔ Right",
                valueText = label,
                value = bal,
                valueRange = -1f..1f,
                colors = colors,
                onValueChange = { raw ->
                    val snapped = if (abs(raw) < 0.04f) 0f else snapToStep(raw, 0.02f)
                    onUpdate { it.copy(enabled = true, balance = it.balance.copy(balance = snapped.coerceIn(-1f, 1f))) }
                }
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ChannelBar("L", leftGain, colors, Modifier.weight(1f))
                ChannelBar("R", rightGain, colors, Modifier.weight(1f))
            }

            OutlinedButton(
                onClick = { onUpdate { it.copy(balance = it.balance.copy(balance = 0f)) } },
                modifier = Modifier
                    .align(Alignment.End)
                    .testTag("mayur_eq_balance_center_btn")
            ) {
                Text("Center Balance")
            }
        }
    }
}

@Composable
private fun ChannelBar(
    channel: String,
    gain: Float,
    colors: EditorialColors,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(channel, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = colors.textPrimary)
            Text("${(gain * 100f).roundToInt()}%", fontFamily = PlusJakartaFontFamily, fontSize = 11.sp, color = colors.textSecondary)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .background(colors.cardBorder.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(gain.coerceIn(0f, 1f))
                    .height(8.dp)
                    .background(colors.accentStrong, RoundedCornerShape(6.dp))
            )
        }
    }
}
