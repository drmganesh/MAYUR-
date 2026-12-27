package com.example.mayureq.dsp

import com.example.mayureq.model.MayurEqBounds

/**
 * Independent Bass & Treble shelf tone processor using two pre-allocated biquad stages.
 */
class BassTrebleToneProcessor {
    private val lowShelf = BiquadStage()
    private val highShelf = BiquadStage()

    fun processInPlace(
        stereo: FloatArray,
        frameCount: Int,
        lowCoeffs: BiquadCoefficients,
        highCoeffs: BiquadCoefficients,
        rampSamples: Int
    ) {
        lowShelf.setCoefficients(lowCoeffs, rampSamples)
        highShelf.setCoefficients(highCoeffs, rampSamples)
        lowShelf.processBlockStereoInPlace(stereo, frameCount)
        highShelf.processBlockStereoInPlace(stereo, frameCount)
    }

    fun isUnitySettled(): Boolean = lowShelf.isUnitySettled() && highShelf.isUnitySettled()

    fun reset() {
        lowShelf.resetState()
        highShelf.resetState()
    }
}

/**
 * Pre-allocated Graphic EQ biquad bank supporting 3..32 bands without runtime allocation
 * or pipeline reconstruction when band counts or frequencies change.
 */
class GraphicEQProcessor {
    private val stages = Array(MayurEqBounds.MAX_BANDS) { BiquadStage() }

    fun processInPlace(
        stereo: FloatArray,
        frameCount: Int,
        coeffs: Array<BiquadCoefficients>,
        activeCount: Int,
        rampSamples: Int
    ) {
        val count = activeCount.coerceIn(0, MayurEqBounds.MAX_BANDS)
        for (i in 0 until count) {
            val stage = stages[i]
            stage.setCoefficients(coeffs[i], rampSamples)
            stage.processBlockStereoInPlace(stereo, frameCount)
        }
        // Smoothly return any deactivated slots to unity without leaving stale energy
        for (i in count until MayurEqBounds.MAX_BANDS) {
            val stage = stages[i]
            if (!stage.isUnitySettled()) {
                stage.setCoefficients(BiquadCoefficients.UNITY, rampSamples)
                stage.processBlockStereoInPlace(stereo, frameCount)
            }
        }
    }

    fun isUnitySettled(): Boolean {
        for (i in stages.indices) {
            if (!stages[i].isUnitySettled()) return false
        }
        return true
    }

    fun reset() {
        for (i in stages.indices) stages[i].resetState()
    }
}

/**
 * Pre-allocated Parametric EQ biquad bank supporting up to 32 independent filter bands
 * (Peaking/Bell, Low Shelf, High Shelf, Low Pass, High Pass, Notch, Band Pass).
 */
class ParametricEQProcessor {
    private val stages = Array(MayurEqBounds.MAX_BANDS) { BiquadStage() }

    fun processInPlace(
        stereo: FloatArray,
        frameCount: Int,
        coeffs: Array<BiquadCoefficients>,
        activeCount: Int,
        rampSamples: Int
    ) {
        val count = activeCount.coerceIn(0, MayurEqBounds.MAX_BANDS)
        for (i in 0 until count) {
            val stage = stages[i]
            stage.setCoefficients(coeffs[i], rampSamples)
            stage.processBlockStereoInPlace(stereo, frameCount)
        }
        for (i in count until MayurEqBounds.MAX_BANDS) {
            val stage = stages[i]
            if (!stage.isUnitySettled()) {
                stage.setCoefficients(BiquadCoefficients.UNITY, rampSamples)
                stage.processBlockStereoInPlace(stereo, frameCount)
            }
        }
    }

    fun isUnitySettled(): Boolean {
        for (i in stages.indices) {
            if (!stages[i].isUnitySettled()) return false
        }
        return true
    }

    fun reset() {
        for (i in stages.indices) stages[i].resetState()
    }
}
