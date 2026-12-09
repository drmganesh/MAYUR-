package com.example.equalizer

import kotlin.math.pow

/**
 * Complete immutable state for MAYUR's redesigned 10-band Equalizer, AutoEq headphone
 * calibration, Tone Shelving (Bass/Treble), Dynamics (Compressor), Master Filter & Damping,
 * Acoustic Reverb & Stereo Expansion, Effect Fade, Balance, EQ Output Gain, and Peak Limiter.
 */
data class AdaptiveEqualizerSettings(
    val isEnabled: Boolean = true,
    val mode: EqualizerMode = EqualizerMode.MANUAL,
    val tilt: Float = 0f,
    val contour: Float = 0f,
    val macroProfile: MacroProfile = MacroProfile.BROAD,
    val selectedProfileId: String = EqualizerPresets.FLAT_PRESET_ID,
    val manualBands: FloatArray = FloatArray(EqualizerCalibration.BAND_COUNT) { 0f },
    val volumeBoostDb: Float = 0f,
    val preampDb: Float = 0f,
    val customBands: FloatArray = FloatArray(EqualizerCalibration.BAND_COUNT) { 0f },
    val customPreampDb: Float = 0f,
    val nightModeCompression: Boolean = false,
    // AutoEq Headphone Calibration
    val autoEqEnabled: Boolean = false,
    val autoEqProfileId: String? = null,
    val autoEqTargetId: String? = null,
    // Dedicated Bass & Treble Rotary Shelving Controls (-12 dB .. +12 dB)
    val bassDb: Float = 0f,
    val trebleDb: Float = 0f,
    // Integrated Feed-Forward Stereo Compressor (6 rotary knobs + toggle)
    val compressorEnabled: Boolean = false,
    val compressorAttackMs: Float = 15.0f,
    val compressorReleaseMs: Float = 150.0f,
    val compressorRatio: Float = 4.0f,
    val compressorThresholdDb: Float = -18.0f,
    val compressorMakeupGainDb: Float = 0.0f,
    val compressorSidechainFreqHz: Float = 120.0f,
    // Master Filter & Damping
    val filterEnabled: Boolean = false,
    val filterType: EqFilterType = EqFilterType.LOW_PASS,
    val filterCutoffHz: Float = 12000.0f,
    val filterResonanceQ: Float = 0.71f,
    val filterDamping: Float = 0.25f,
    // Acoustic Reverb & Phase-Safe Stereo Expansion
    val reverbEnabled: Boolean = false,
    val reverbRoomSize: Float = 0.45f,
    val reverbPreDelayMs: Float = 18.0f,
    val reverbPreDelayMix: Float = 25.0f,
    val reverbMix: Float = 22.0f,
    val reverbDamping: Float = 0.42f,
    val stereoExpansionPercent: Float = 0.0f,
    // Effect Envelope Fade (ms, 10..1000 ms)
    val effectFadeMs: Float = 20.0f,
    // Stereo Balance (-1.0 Left .. 0.0 Center .. +1.0 Right)
    val balance: Float = 0.0f,
    // EQ Output Volume Gain Stage (0% .. 150%; 100% = 0 dB unity, never modifies system media volume)
    val outputVolumePercent: Float = 100.0f,
    // Configurable Output Peak Limiter
    val limiterEnabled: Boolean = true,
    val limiterThresholdDb: Float = -0.8f,
    val limiterAttackMs: Float = 0.4f,
    val limiterReleaseMs: Float = 65.0f
) {
    /**
     * Resolves the effective 10-band static gains (before real-time Dynamic Mode offsets).
     * Never overwrites user manual sliders when toggling Dynamic Mode.
     */
    fun getEffectiveGains(): FloatArray {
        val normalizedManual = EqualizerCalibration.normalizeTo10Bands(manualBands)
        if (mode == EqualizerMode.MANUAL) {
            return normalizedManual
        }
        val explicitPreset = EqualizerPresets.getAudioPresetById(selectedProfileId)
        if (selectedProfileId == EqualizerPresets.CUSTOM_PRESET_ID ||
            explicitPreset?.manualGains != null ||
            selectedProfileId.startsWith("user_")
        ) {
            return normalizedManual
        }
        return DynamicSoundMapper.calculateGains(tilt, contour, macroProfile)
    }

    /**
     * Converts EQ Output Volume (0..150%) into a clean linear gain multiplier:
     * - 0%   -> 0.0 (mute)
     * - 100% -> 1.0 (0.0 dB unity)
     * - 150% -> ~3.16 (+10 dB max, protected by Peak Limiter)
     */
    fun computeOutputGainLinear(): Float {
        val pct = if (outputVolumePercent.isFinite()) outputVolumePercent.coerceIn(0f, 150f) else 100f
        return when {
            pct <= 0.01f -> 0f
            pct <= 100f -> (pct / 100f).coerceIn(0f, 1f)
            else -> {
                val boostDb = ((pct - 100f) / 50f) * 10.0f
                10.0.pow(boostDb.toDouble() / 20.0).toFloat()
            }
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as AdaptiveEqualizerSettings
        return isEnabled == other.isEnabled &&
            mode == other.mode &&
            tilt == other.tilt &&
            contour == other.contour &&
            macroProfile == other.macroProfile &&
            selectedProfileId == other.selectedProfileId &&
            manualBands.contentEquals(other.manualBands) &&
            volumeBoostDb == other.volumeBoostDb &&
            preampDb == other.preampDb &&
            customBands.contentEquals(other.customBands) &&
            customPreampDb == other.customPreampDb &&
            nightModeCompression == other.nightModeCompression &&
            autoEqEnabled == other.autoEqEnabled &&
            autoEqProfileId == other.autoEqProfileId &&
            autoEqTargetId == other.autoEqTargetId &&
            bassDb == other.bassDb &&
            trebleDb == other.trebleDb &&
            compressorEnabled == other.compressorEnabled &&
            compressorAttackMs == other.compressorAttackMs &&
            compressorReleaseMs == other.compressorReleaseMs &&
            compressorRatio == other.compressorRatio &&
            compressorThresholdDb == other.compressorThresholdDb &&
            compressorMakeupGainDb == other.compressorMakeupGainDb &&
            compressorSidechainFreqHz == other.compressorSidechainFreqHz &&
            filterEnabled == other.filterEnabled &&
            filterType == other.filterType &&
            filterCutoffHz == other.filterCutoffHz &&
            filterResonanceQ == other.filterResonanceQ &&
            filterDamping == other.filterDamping &&
            reverbEnabled == other.reverbEnabled &&
            reverbRoomSize == other.reverbRoomSize &&
            reverbPreDelayMs == other.reverbPreDelayMs &&
            reverbPreDelayMix == other.reverbPreDelayMix &&
            reverbMix == other.reverbMix &&
            reverbDamping == other.reverbDamping &&
            stereoExpansionPercent == other.stereoExpansionPercent &&
            effectFadeMs == other.effectFadeMs &&
            balance == other.balance &&
            outputVolumePercent == other.outputVolumePercent &&
            limiterEnabled == other.limiterEnabled &&
            limiterThresholdDb == other.limiterThresholdDb &&
            limiterAttackMs == other.limiterAttackMs &&
            limiterReleaseMs == other.limiterReleaseMs
    }

    override fun hashCode(): Int {
        var result = isEnabled.hashCode()
        result = 31 * result + mode.hashCode()
        result = 31 * result + tilt.hashCode()
        result = 31 * result + contour.hashCode()
        result = 31 * result + macroProfile.hashCode()
        result = 31 * result + selectedProfileId.hashCode()
        result = 31 * result + manualBands.contentHashCode()
        result = 31 * result + volumeBoostDb.hashCode()
        result = 31 * result + preampDb.hashCode()
        result = 31 * result + customBands.contentHashCode()
        result = 31 * result + customPreampDb.hashCode()
        result = 31 * result + nightModeCompression.hashCode()
        result = 31 * result + autoEqEnabled.hashCode()
        result = 31 * result + (autoEqProfileId?.hashCode() ?: 0)
        result = 31 * result + (autoEqTargetId?.hashCode() ?: 0)
        result = 31 * result + bassDb.hashCode()
        result = 31 * result + trebleDb.hashCode()
        result = 31 * result + compressorEnabled.hashCode()
        result = 31 * result + compressorAttackMs.hashCode()
        result = 31 * result + compressorReleaseMs.hashCode()
        result = 31 * result + compressorRatio.hashCode()
        result = 31 * result + compressorThresholdDb.hashCode()
        result = 31 * result + compressorMakeupGainDb.hashCode()
        result = 31 * result + compressorSidechainFreqHz.hashCode()
        result = 31 * result + filterEnabled.hashCode()
        result = 31 * result + filterType.hashCode()
        result = 31 * result + filterCutoffHz.hashCode()
        result = 31 * result + filterResonanceQ.hashCode()
        result = 31 * result + filterDamping.hashCode()
        result = 31 * result + reverbEnabled.hashCode()
        result = 31 * result + reverbRoomSize.hashCode()
        result = 31 * result + reverbPreDelayMs.hashCode()
        result = 31 * result + reverbPreDelayMix.hashCode()
        result = 31 * result + reverbMix.hashCode()
        result = 31 * result + reverbDamping.hashCode()
        result = 31 * result + stereoExpansionPercent.hashCode()
        result = 31 * result + effectFadeMs.hashCode()
        result = 31 * result + balance.hashCode()
        result = 31 * result + outputVolumePercent.hashCode()
        result = 31 * result + limiterEnabled.hashCode()
        result = 31 * result + limiterThresholdDb.hashCode()
        result = 31 * result + limiterAttackMs.hashCode()
        result = 31 * result + limiterReleaseMs.hashCode()
        return result
    }
}
