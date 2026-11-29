package com.example.equalizer

import kotlin.math.abs

enum class EqualizerMode {
    DYNAMIC,
    MANUAL
}

enum class MacroProfile(val label: String, val qFactor: Float) {
    BROAD("Broad", 1.55f),
    FOCUSED("Focused", 2.35f)
}

object DynamicSoundMapper {

    val ISO_15_FREQUENCIES = intArrayOf(
        25, 40, 63, 100, 160, 250, 400, 630, 1000, 1600, 2500, 4000, 6300, 10000, 16000
    )

    val ISO_15_LABELS = listOf(
        "25 Hz", "40 Hz", "63 Hz", "100 Hz", "160 Hz", "250 Hz", "400 Hz", "630 Hz",
        "1 kHz", "1.6 kHz", "2.5 kHz", "4 kHz", "6.3 kHz", "10 kHz", "16 kHz"
    )

    // Calibrated mastering tilt weights for the 15 ISO bands (-1.0 Warm to +1.0 Bright).
    // Rolls off cleanly before the 160-250 Hz mud zone and keeps 4-6.3 kHz sibilance controlled
    // while placing crisp brilliance in the 10-16 kHz air bands.
    private val TILT_WEIGHTS = floatArrayOf(
        2.6f,  3.4f,  3.8f,  3.0f,  1.6f,  0.5f,  0.0f, -0.2f,
        -0.5f, -0.9f, -1.4f, -1.9f, -2.5f, -3.2f, -3.5f
    )

    // Calibrated contour weights for the 15 ISO bands:
    // Upper (+1.0 Focused): trims low-mid mud (160-250 Hz) and brings vocal intelligibility
    // (1 kHz - 2.5 kHz) forward cleanly without nasal honk or 4 kHz shout.
    private val CONTOUR_FOCUSED_WEIGHTS = floatArrayOf(
        -1.2f, -1.0f, -0.8f, -0.8f, -1.0f, -1.0f, -0.2f,  1.0f,
         2.2f,  3.0f,  2.5f,  1.4f,  0.4f, -0.3f, -0.6f
    )

    // Lower (-1.0 Broad): smooth Fletcher-Munson loudness contour with tight bass punch
    // and open top-end air while keeping vocals present and fatigue-free.
    private val CONTOUR_BROAD_WEIGHTS = floatArrayOf(
        2.0f,  2.6f,  2.8f,  2.0f,  0.8f, -0.2f, -0.5f, -0.7f,
        -0.7f, -0.5f,  0.1f,  0.9f,  1.8f,  2.5f,  2.4f
    )

    /**
     * Maps the 2D dot-matrix touch coordinates to real 15-band gain adjustments.
     * @param tilt Horizontal axis: -1.0 (Warm) to +1.0 (Bright), 0.0 is Neutral.
     * @param contour Vertical axis: -1.0 (Broad) to +1.0 (Focused), 0.0 is Balanced.
     * @param macroProfile BROAD or FOCUSED macro profile.
     * @return FloatArray of size 15 with gains in dB (-12 dB to +12 dB).
     */
    fun calculateGains(tilt: Float, contour: Float, macroProfile: MacroProfile = MacroProfile.BROAD): FloatArray {
        val safeTilt = if (tilt.isFinite()) tilt.coerceIn(-1.0f, 1.0f) else 0f
        val safeContour = if (contour.isFinite()) contour.coerceIn(-1.0f, 1.0f) else 0f

        // Exact zero condition produces genuinely neutral 0 dB across all 15 bands
        if (abs(safeTilt) < 0.001f && abs(safeContour) < 0.001f) {
            return FloatArray(15) { 0f }
        }

        val result = FloatArray(15)
        val macroScale = if (macroProfile == MacroProfile.FOCUSED) 1.02f else 1.00f

        for (i in 0 until 15) {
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
