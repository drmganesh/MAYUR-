package com.example.equalizer

data class AdaptiveEqualizerSettings(
    val isEnabled: Boolean = true,
    val mode: EqualizerMode = EqualizerMode.DYNAMIC,
    val tilt: Float = 0f,
    val contour: Float = 0f,
    val macroProfile: MacroProfile = MacroProfile.BROAD,
    val selectedProfileId: String = "balanced",
    val manualBands: FloatArray = FloatArray(15) { 0f },
    val volumeBoostDb: Float = 0f,
    val preampDb: Float = 0f,
    val customBands: FloatArray = FloatArray(15) { 0f },
    val customPreampDb: Float = 0f,
    val nightModeCompression: Boolean = false
) {
    /**
     * Resolves the actual effective 15-band gains based on the active mode and selected preset.
     * Ensures explicit 15-band audio presets apply their exact 15-band curve even while Dynamic view is active.
     */
    fun getEffectiveGains(): FloatArray {
        if (mode == EqualizerMode.MANUAL) {
            return manualBands.copyOf()
        }
        val explicitPreset = EqualizerPresets.getAudioPresetById(selectedProfileId)
        if (explicitPreset?.manualGains != null || selectedProfileId.startsWith("user_")) {
            return manualBands.copyOf()
        }
        return DynamicSoundMapper.calculateGains(tilt, contour, macroProfile)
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
            nightModeCompression == other.nightModeCompression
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
        return result
    }
}
