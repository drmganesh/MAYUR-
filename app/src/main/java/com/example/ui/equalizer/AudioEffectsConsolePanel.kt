package com.example.ui.equalizer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import com.example.equalizer.AdaptiveEqualizerSettings
import com.example.equalizer.EqFilterType
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import ui.theme.LocalStudioDynamicColors
import java.util.Locale
import kotlin.math.abs

/**
 * Pure AMOLED dark Effects Console (Screen 2):
 * 1. Stereo Compressor (2x3 glowing rotary knobs + live GR meter + Compressor toggle + Reset)
 * 2. Balance & EQ Output Volume Stage (large centered Balance & Volume rotary knobs + Reset)
 * 3. Master Filter & Damping (LPF / HPF / BPF + Cutoff, Resonance Q, Damping + toggle)
 * 4. Acoustic Reverb & Phase-Safe Stereo Expansion (6 rotary knobs + toggle)
 * 5. Effect Fade & Peak Limiter (Fade ms, Ceiling dB, Attack ms, Release ms + live GR + toggle)
 */
@Composable
fun AudioEffectsConsolePanel(
    settings: AdaptiveEqualizerSettings,
    masterEnabled: Boolean,
    compressorGrDb: Float,
    limiterGrDb: Float,
    onCompressorEnabledChange: (Boolean) -> Unit,
    onCompressorAttackChange: (Float) -> Unit,
    onCompressorReleaseChange: (Float) -> Unit,
    onCompressorRatioChange: (Float) -> Unit,
    onCompressorSidechainFreqChange: (Float) -> Unit,
    onCompressorThresholdChange: (Float) -> Unit,
    onCompressorGainChange: (Float) -> Unit,
    onResetCompressor: () -> Unit,
    onBalanceChange: (Float) -> Unit,
    onOutputVolumeChange: (Float) -> Unit,
    onResetBalanceAndVolume: () -> Unit,
    onFilterEnabledChange: (Boolean) -> Unit,
    onFilterTypeChange: (EqFilterType) -> Unit,
    onFilterCutoffChange: (Float) -> Unit,
    onFilterQChange: (Float) -> Unit,
    onFilterDampingChange: (Float) -> Unit,
    onResetFilter: () -> Unit,
    onReverbEnabledChange: (Boolean) -> Unit,
    onReverbRoomSizeChange: (Float) -> Unit,
    onReverbPreDelayMsChange: (Float) -> Unit,
    onReverbPreDelayMixChange: (Float) -> Unit,
    onReverbMixChange: (Float) -> Unit,
    onReverbDampingChange: (Float) -> Unit,
    onStereoExpansionChange: (Float) -> Unit,
    onResetReverbSpatial: () -> Unit,
    onEffectFadeMsChange: (Float) -> Unit,
    onLimiterEnabledChange: (Boolean) -> Unit,
    onLimiterThresholdChange: (Float) -> Unit,
    onLimiterAttackChange: (Float) -> Unit,
    onLimiterReleaseChange: (Float) -> Unit,
    onResetLimiter: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dynColors = LocalStudioDynamicColors.current
    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("eq_effects_console")
    ) {
        // 1. Stereo Compressor Console (2x3 glowing rotary knobs matching reference Screen 2)
        val compActive = masterEnabled && settings.compressorEnabled
        EffectsModuleCard(
            title = "COMPRESSOR",
            subtitle = if (compActive && compressorGrDb > 0.1f) {
                String.format(Locale.US, "GR -%.1f dB", compressorGrDb)
            } else if (compActive) {
                "Stereo feed-forward • HPF sidechain"
            } else {
                "Bypassed"
            },
            active = compActive,
            accentColor = dynColors.primaryAccent,
            toggleText = "Compressor",
            toggleTag = "fx_compressor_toggle",
            resetTag = "fx_compressor_reset",
            onToggle = { onCompressorEnabledChange(!settings.compressorEnabled) },
            onReset = onResetCompressor,
            enabled = masterEnabled
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ProRotaryKnob(
                    label = "Attack",
                    value = settings.compressorAttackMs,
                    minValue = 0.5f,
                    maxValue = 200f,
                    defaultValue = 15f,
                    valueText = String.format(Locale.US, "%.1f", settings.compressorAttackMs),
                    unitSubtitle = "ms",
                    logarithmic = true,
                    isEnabled = compActive,
                    knobSize = 86.dp,
                    onValueChange = onCompressorAttackChange,
                    testTagName = "fx_comp_attack_knob"
                )
                ProRotaryKnob(
                    label = "Release",
                    value = settings.compressorReleaseMs,
                    minValue = 20f,
                    maxValue = 1000f,
                    defaultValue = 150f,
                    valueText = String.format(Locale.US, "%.0f", settings.compressorReleaseMs),
                    unitSubtitle = "ms",
                    logarithmic = true,
                    isEnabled = compActive,
                    knobSize = 86.dp,
                    onValueChange = onCompressorReleaseChange,
                    testTagName = "fx_comp_release_knob"
                )
                ProRotaryKnob(
                    label = "Ratio",
                    value = settings.compressorRatio,
                    minValue = 1f,
                    maxValue = 20f,
                    defaultValue = 4f,
                    valueText = String.format(Locale.US, "%.1f:1", settings.compressorRatio),
                    isEnabled = compActive,
                    knobSize = 86.dp,
                    onValueChange = onCompressorRatioChange,
                    testTagName = "fx_comp_ratio_knob"
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ProRotaryKnob(
                    label = "Frequency",
                    value = settings.compressorSidechainFreqHz,
                    minValue = 20f,
                    maxValue = 5000f,
                    defaultValue = 120f,
                    valueText = formatFrequencyHz(settings.compressorSidechainFreqHz),
                    unitSubtitle = "Hz",
                    logarithmic = true,
                    isEnabled = compActive,
                    knobSize = 86.dp,
                    onValueChange = onCompressorSidechainFreqChange,
                    testTagName = "fx_comp_freq_knob"
                )
                ProRotaryKnob(
                    label = "Threshold",
                    value = settings.compressorThresholdDb,
                    minValue = -48f,
                    maxValue = 0f,
                    defaultValue = -18f,
                    valueText = String.format(Locale.US, "%.1f", settings.compressorThresholdDb),
                    unitSubtitle = "dB",
                    isEnabled = compActive,
                    knobSize = 86.dp,
                    onValueChange = onCompressorThresholdChange,
                    testTagName = "fx_comp_threshold_knob"
                )
                ProRotaryKnob(
                    label = "Gain",
                    value = settings.compressorMakeupGainDb,
                    minValue = 0f,
                    maxValue = 24f,
                    defaultValue = 0f,
                    valueText = String.format(Locale.US, "+%.1f", settings.compressorMakeupGainDb),
                    unitSubtitle = "dB",
                    isEnabled = compActive,
                    knobSize = 86.dp,
                    onValueChange = onCompressorGainChange,
                    testTagName = "fx_comp_gain_knob"
                )
            }
        }

        // 2. Balance & EQ Output Volume Gain Stage (Large centered knobs matching reference Screen 2)
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = if (masterEnabled) dynColors.darkSurfaceTint else EqConsolePalette.SurfaceCard,
            border = BorderStroke(
                1.dp,
                if (masterEnabled) dynColors.cardHighlightBorder else EqConsolePalette.BorderSubtle
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("fx_balance_volume_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "OUTPUT STAGE",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.9.sp,
                            color = EqConsolePalette.TextMuted
                        )
                        Text(
                            text = "Stereo Balance & EQ Output Gain (independent of system volume)",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 10.sp,
                            color = EqConsolePalette.TextSecondary
                        )
                    }
                    ConsolePillButton(
                        text = "Reset",
                        active = false,
                        enabled = masterEnabled,
                        onClick = onResetBalanceAndVolume,
                        testTagName = "fx_balance_volume_reset"
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val balText = when {
                        abs(settings.balance) < 0.01f -> "0.00"
                        settings.balance < 0f -> String.format(Locale.US, "L %.2f", abs(settings.balance))
                        else -> String.format(Locale.US, "R %.2f", settings.balance)
                    }
                    ProRotaryKnob(
                        label = "Balance",
                        value = settings.balance,
                        minValue = -1f,
                        maxValue = 1f,
                        defaultValue = 0f,
                        valueText = balText,
                        bipolar = true,
                        isEnabled = masterEnabled,
                        knobSize = 112.dp,
                        accentColor = dynColors.primaryAccent,
                        onValueChange = onBalanceChange,
                        testTagName = "fx_balance_knob"
                    )

                    ProRotaryKnob(
                        label = "Volume",
                        value = settings.outputVolumePercent,
                        minValue = 0f,
                        maxValue = 150f,
                        defaultValue = 100f,
                        valueText = String.format(Locale.US, "%.0f%%", settings.outputVolumePercent),
                        unitSubtitle = "EQ Gain",
                        isEnabled = masterEnabled,
                        knobSize = 112.dp,
                        accentColor = dynColors.volumeAccent,
                        onValueChange = onOutputVolumeChange,
                        testTagName = "fx_volume_knob"
                    )
                }
            }
        }

        // 3. Master Filter & Damping
        val filterActive = masterEnabled && settings.filterEnabled
        EffectsModuleCard(
            title = "FILTER & DAMPING",
            subtitle = if (filterActive) {
                "${settings.filterType.shortLabel} @ ${formatFrequencyHz(settings.filterCutoffHz)} Hz • Q ${String.format(Locale.US, "%.2f", settings.filterResonanceQ)}"
            } else {
                "2nd-order LPF / HPF / BPF"
            },
            active = filterActive,
            accentColor = dynColors.secondaryAccent,
            toggleText = "Filter",
            toggleTag = "fx_filter_toggle",
            resetTag = "fx_filter_reset",
            onToggle = { onFilterEnabledChange(!settings.filterEnabled) },
            onReset = onResetFilter,
            enabled = masterEnabled
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EqFilterType.entries.forEach { fType ->
                    ConsolePillButton(
                        text = fType.shortLabel,
                        active = settings.filterType == fType,
                        enabled = masterEnabled,
                        activeColor = dynColors.secondaryAccent,
                        onClick = { onFilterTypeChange(fType) },
                        modifier = Modifier.weight(1f),
                        testTagName = "fx_filter_type_${fType.name.lowercase(Locale.ROOT)}"
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ProRotaryKnob(
                    label = "Cutoff",
                    value = settings.filterCutoffHz,
                    minValue = 20f,
                    maxValue = 20000f,
                    defaultValue = 12000f,
                    valueText = formatFrequencyHz(settings.filterCutoffHz),
                    unitSubtitle = "Hz",
                    logarithmic = true,
                    isEnabled = filterActive,
                    accentColor = dynColors.secondaryAccent,
                    knobSize = 86.dp,
                    onValueChange = onFilterCutoffChange,
                    testTagName = "fx_filter_cutoff_knob"
                )
                ProRotaryKnob(
                    label = "Resonance",
                    value = settings.filterResonanceQ,
                    minValue = 0.5f,
                    maxValue = 8.0f,
                    defaultValue = 0.71f,
                    valueText = String.format(Locale.US, "%.2f", settings.filterResonanceQ),
                    unitSubtitle = "Q",
                    logarithmic = true,
                    isEnabled = filterActive,
                    accentColor = dynColors.secondaryAccent,
                    knobSize = 86.dp,
                    onValueChange = onFilterQChange,
                    testTagName = "fx_filter_q_knob"
                )
                ProRotaryKnob(
                    label = "Damping",
                    value = settings.filterDamping,
                    minValue = 0f,
                    maxValue = 1f,
                    defaultValue = 0.25f,
                    valueText = String.format(Locale.US, "%.0f%%", settings.filterDamping * 100f),
                    isEnabled = filterActive,
                    accentColor = dynColors.secondaryAccent,
                    knobSize = 86.dp,
                    onValueChange = onFilterDampingChange,
                    testTagName = "fx_filter_damping_knob"
                )
            }
        }

        // 4. Reverb & Phase-Safe Spatial Expansion
        val revActive = masterEnabled && settings.reverbEnabled
        EffectsModuleCard(
            title = "REVERB & SPATIAL",
            subtitle = if (revActive) {
                "Room ${(settings.reverbRoomSize * 100).toInt()}% • Mix ${settings.reverbMix.toInt()}% • Width ${settings.stereoExpansionPercent.toInt()}%"
            } else {
                "Schroeder Tank + Mono-Bass M/S Width"
            },
            active = revActive,
            accentColor = dynColors.supportingAccent,
            toggleText = "Reverb",
            toggleTag = "fx_reverb_toggle",
            resetTag = "fx_reverb_reset",
            onToggle = { onReverbEnabledChange(!settings.reverbEnabled) },
            onReset = onResetReverbSpatial,
            enabled = masterEnabled
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ProRotaryKnob(
                    label = "Room Size",
                    value = settings.reverbRoomSize,
                    minValue = 0f,
                    maxValue = 1f,
                    defaultValue = 0.45f,
                    valueText = String.format(Locale.US, "%.0f%%", settings.reverbRoomSize * 100f),
                    isEnabled = revActive,
                    accentColor = dynColors.supportingAccent,
                    knobSize = 84.dp,
                    onValueChange = onReverbRoomSizeChange,
                    testTagName = "fx_reverb_room_knob"
                )
                ProRotaryKnob(
                    label = "Pre-Delay",
                    value = settings.reverbPreDelayMs,
                    minValue = 0f,
                    maxValue = 120f,
                    defaultValue = 18f,
                    valueText = String.format(Locale.US, "%.0f", settings.reverbPreDelayMs),
                    unitSubtitle = "ms",
                    isEnabled = revActive,
                    accentColor = dynColors.supportingAccent,
                    knobSize = 84.dp,
                    onValueChange = onReverbPreDelayMsChange,
                    testTagName = "fx_reverb_predelay_knob"
                )
                ProRotaryKnob(
                    label = "Pre Mix",
                    value = settings.reverbPreDelayMix,
                    minValue = 0f,
                    maxValue = 100f,
                    defaultValue = 25f,
                    valueText = String.format(Locale.US, "%.0f%%", settings.reverbPreDelayMix),
                    isEnabled = revActive,
                    accentColor = dynColors.supportingAccent,
                    knobSize = 84.dp,
                    onValueChange = onReverbPreDelayMixChange,
                    testTagName = "fx_reverb_premix_knob"
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ProRotaryKnob(
                    label = "Reverb Mix",
                    value = settings.reverbMix,
                    minValue = 0f,
                    maxValue = 100f,
                    defaultValue = 22f,
                    valueText = String.format(Locale.US, "%.0f%%", settings.reverbMix),
                    isEnabled = revActive,
                    accentColor = dynColors.supportingAccent,
                    knobSize = 84.dp,
                    onValueChange = onReverbMixChange,
                    testTagName = "fx_reverb_mix_knob"
                )
                ProRotaryKnob(
                    label = "Damping",
                    value = settings.reverbDamping,
                    minValue = 0f,
                    maxValue = 1f,
                    defaultValue = 0.42f,
                    valueText = String.format(Locale.US, "%.0f%%", settings.reverbDamping * 100f),
                    isEnabled = revActive,
                    accentColor = dynColors.supportingAccent,
                    knobSize = 84.dp,
                    onValueChange = onReverbDampingChange,
                    testTagName = "fx_reverb_damping_knob"
                )
                ProRotaryKnob(
                    label = "Stereo",
                    value = settings.stereoExpansionPercent,
                    minValue = 0f,
                    maxValue = 100f,
                    defaultValue = 0f,
                    valueText = String.format(Locale.US, "%.0f%%", settings.stereoExpansionPercent),
                    isEnabled = revActive,
                    accentColor = dynColors.supportingAccent,
                    knobSize = 84.dp,
                    onValueChange = onStereoExpansionChange,
                    testTagName = "fx_stereo_expansion_knob"
                )
            }
        }

        // 5. Effect Fade & Output Peak Limiter
        val limActive = settings.limiterEnabled
        EffectsModuleCard(
            title = "EFFECT FADE & PEAK LIMITER",
            subtitle = if (limActive && limiterGrDb > 0.1f) {
                String.format(Locale.US, "Limiting -%.1f dB • Ceiling %.1f dB", limiterGrDb, settings.limiterThresholdDb)
            } else if (limActive) {
                String.format(Locale.US, "Ceiling %.1f dB • Fade %.0f ms", settings.limiterThresholdDb, settings.effectFadeMs)
            } else {
                "Limiter Off (Safety ceiling active)"
            },
            active = limActive,
            accentColor = dynColors.limiterAccent,
            toggleText = "Limiter",
            toggleTag = "fx_limiter_toggle",
            resetTag = "fx_limiter_reset",
            onToggle = { onLimiterEnabledChange(!settings.limiterEnabled) },
            onReset = onResetLimiter,
            enabled = true
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ProRotaryKnob(
                    label = "Fade",
                    value = settings.effectFadeMs,
                    minValue = 10f,
                    maxValue = 1000f,
                    defaultValue = 20f,
                    valueText = String.format(Locale.US, "%.0f", settings.effectFadeMs),
                    unitSubtitle = "ms",
                    logarithmic = true,
                    isEnabled = masterEnabled,
                    accentColor = dynColors.limiterAccent,
                    knobSize = 76.dp,
                    onValueChange = onEffectFadeMsChange,
                    testTagName = "fx_fade_knob"
                )
                ProRotaryKnob(
                    label = "Ceiling",
                    value = settings.limiterThresholdDb,
                    minValue = -12f,
                    maxValue = -0.1f,
                    defaultValue = -0.8f,
                    valueText = String.format(Locale.US, "%.1f", settings.limiterThresholdDb),
                    unitSubtitle = "dB",
                    isEnabled = limActive,
                    accentColor = dynColors.limiterAccent,
                    knobSize = 76.dp,
                    onValueChange = onLimiterThresholdChange,
                    testTagName = "fx_limiter_ceiling_knob"
                )
                ProRotaryKnob(
                    label = "Attack",
                    value = settings.limiterAttackMs,
                    minValue = 0.1f,
                    maxValue = 10f,
                    defaultValue = 0.4f,
                    valueText = String.format(Locale.US, "%.1f", settings.limiterAttackMs),
                    unitSubtitle = "ms",
                    logarithmic = true,
                    isEnabled = limActive,
                    accentColor = dynColors.limiterAccent,
                    knobSize = 76.dp,
                    onValueChange = onLimiterAttackChange,
                    testTagName = "fx_limiter_attack_knob"
                )
                ProRotaryKnob(
                    label = "Release",
                    value = settings.limiterReleaseMs,
                    minValue = 15f,
                    maxValue = 400f,
                    defaultValue = 65f,
                    valueText = String.format(Locale.US, "%.0f", settings.limiterReleaseMs),
                    unitSubtitle = "ms",
                    logarithmic = true,
                    isEnabled = limActive,
                    accentColor = dynColors.limiterAccent,
                    knobSize = 76.dp,
                    onValueChange = onLimiterReleaseChange,
                    testTagName = "fx_limiter_release_knob"
                )
            }
        }
    }
}

@Composable
private fun EffectsModuleCard(
    title: String,
    subtitle: String,
    active: Boolean,
    accentColor: Color,
    toggleText: String,
    toggleTag: String,
    resetTag: String,
    onToggle: () -> Unit,
    onReset: () -> Unit,
    enabled: Boolean,
    content: @Composable () -> Unit
) {
    val dynColors = LocalStudioDynamicColors.current
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = if (active) dynColors.darkSurfaceTint else EqConsolePalette.SurfaceCard,
        border = BorderStroke(
            width = if (active) 1.dp else 0.85.dp,
            color = if (active) accentColor.copy(alpha = 0.48f) else EqConsolePalette.BorderSubtle
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontFamily = OutfitFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.9.sp,
                        color = if (active) accentColor else EqConsolePalette.TextMuted
                    )
                    Text(
                        text = subtitle,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = EqConsolePalette.TextSecondary,
                        maxLines = 1
                    )
                }

                IconButton(
                    onClick = onReset,
                    enabled = enabled,
                    modifier = Modifier
                        .size(44.dp)
                        .testTag(resetTag)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Reset $title",
                        tint = EqConsolePalette.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                ConsolePillButton(
                    text = toggleText,
                    active = active,
                    enabled = enabled,
                    activeColor = accentColor,
                    onClick = onToggle,
                    testTagName = toggleTag
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}
