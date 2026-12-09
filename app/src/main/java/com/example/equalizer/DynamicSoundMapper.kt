package com.example.equalizer

import kotlin.math.abs

enum class EqualizerMode {
    DYNAMIC,
    MANUAL
}

enum class MacroProfile(val label: String, val qFactor: Float) {
    BROAD("Broad", 1.41f),
    FOCUSED("Focused", 2.05f)
}

enum class EqFilterType(val label: String, val shortLabel: String) {
    LOW_PASS("Low-Pass", "LPF"),
    HIGH_PASS("High-Pass", "HPF"),
    BAND_PASS("Band-Pass", "BPF")
}

object DynamicSoundMapper {

    /**
     * Standard ISO 10-band octave center frequencies:
     * 31 Hz, 62 Hz, 125 Hz, 250 Hz, 500 Hz, 1 kHz, 2 kHz, 4 kHz, 8 kHz, 16 kHz.
     */
    val ISO_10_FREQUENCIES = intArrayOf(
        31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000
    )

    val ISO_10_SHORT_LABELS = listOf(
        "31", "62", "125", "250", "500", "1K", "2K", "4K", "8K", "16K"
    )

    val ISO_10_LABELS = listOf(
        "31 Hz", "62 Hz", "125 Hz", "250 Hz", "500 Hz",
        "1 kHz", "2 kHz", "4 kHz", "8 kHz", "16 kHz"
    )

    /** Legacy 15-band ISO frequencies kept strictly for lossless v1 -> v2 user preset migration. */
    val LEGACY_ISO_15_FREQUENCIES = intArrayOf(
        25, 40, 63, 100, 160, 250, 400, 630, 1000, 1600, 2500, 4000, 6300, 10000, 16000
    )

    // Calibrated mastering tilt weights for the 10 ISO octave bands (-1.0 Warm to +1.0 Bright).
    private val TILT_WEIGHTS = floatArrayOf(
        3.0f, 3.8f, 2.6f, 0.7f, -0.1f, -0.6f, -1.2f, -2.0f, -2.9f, -3.5f
    )

    // Calibrated contour weights (+1.0 Focused): trims low-mid mud and elevates vocal clarity.
    private val CONTOUR_FOCUSED_WEIGHTS = floatArrayOf(
        -1.1f, -0.9f, -0.9f, -1.0f, 0.6f, 2.4f, 2.8f, 1.4f, 0.1f, -0.6f
    )

    // Calibrated contour weights (-1.0 Broad): smooth Fletcher-Munson bass warmth & open air.
    private val CONTOUR_BROAD_WEIGHTS = floatArrayOf(
        2.3f, 2.8f, 1.8f, -0.2f, -0.6f, -0.7f, -0.1f, 1.0f, 2.2f, 2.5f
    )

    /**
     * Maps the 2D dot-matrix touch coordinates to calibrated 10-band gain adjustments.
     * @param tilt Horizontal axis: -1.0 (Warm) to +1.0 (Bright), 0.0 is Neutral.
     * @param contour Vertical axis: -1.0 (Broad) to +1.0 (Focused), 0.0 is Balanced.
     * @param macroProfile BROAD or FOCUSED macro profile.
     * @return FloatArray of size 10 with gains in dB (-12 dB to +12 dB).
     */
    fun calculateGains(tilt: Float, contour: Float, macroProfile: MacroProfile = MacroProfile.BROAD): FloatArray {
        val safeTilt = if (tilt.isFinite()) tilt.coerceIn(-1.0f, 1.0f) else 0f
        val safeContour = if (contour.isFinite()) contour.coerceIn(-1.0f, 1.0f) else 0f

        if (abs(safeTilt) < 0.001f && abs(safeContour) < 0.001f) {
            return FloatArray(10) { 0f }
        }

        val result = FloatArray(10)
        val macroScale = if (macroProfile == MacroProfile.FOCUSED) 1.02f else 1.00f

        for (i in 0 until 10) {
            val tiltComponent = -safeTilt * TILT_WEIGHTS[i]
            val contourComponent = if (safeContour >= 0f) {
                safeContour * CONTOUR_FOCUSED_WEIGHTS[i]
            } else {
                -safeContour * CONTOUR_BROAD_WEIGHTS[i]
            }

            val totalGain = (tiltComponent + contourComponent) * macroScale
            result[i] = (Math.round(totalGain.coerceIn(-12f, 12f) * 10f) / 10f)
        }

        return result
    }
}
