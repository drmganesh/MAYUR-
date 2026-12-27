package com.example.mayureq.dsp

import kotlin.math.abs

/**
 * Zipper-free linear gain processor with per-sample exponential smoothing.
 */
class GainProcessor {
    private var currentGain = 1.0
    private var smoothCoeff = 0.995

    fun configureSampleRate(sampleRateHz: Int, smoothMs: Float = 8f) {
        smoothCoeff = com.example.mayureq.model.timeConstantCoeff(smoothMs, sampleRateHz)
    }

    fun processInPlace(stereo: FloatArray, frameCount: Int, targetGain: Double) {
        val safeTarget = if (targetGain.isFinite()) targetGain.coerceIn(0.0, 16.0) else 1.0
        if (abs(currentGain - safeTarget) < 1e-6 && abs(safeTarget - 1.0) < 1e-6) {
            currentGain = 1.0
            return
        }
        val coeff = smoothCoeff
        val oneMinus = 1.0 - coeff
        var g = currentGain
        var idx = 0
        for (f in 0 until frameCount) {
            g = g * coeff + safeTarget * oneMinus
            val gf = g.toFloat()
            stereo[idx] *= gf
            stereo[idx + 1] *= gf
            idx += 2
        }
        currentGain = if (abs(g - safeTarget) < 1e-5) safeTarget else g
    }

    fun isUnitySettled(): Boolean = abs(currentGain - 1.0) < 1e-4

    fun reset(gain: Double = 1.0) {
        currentGain = if (gain.isFinite()) gain.coerceIn(0.0, 16.0) else 1.0
    }
}

/**
 * Dedicated input Preamp stage managing safe headroom before downstream EQ/dynamics.
 */
class PreampProcessor {
    private val gainProcessor = GainProcessor()

    fun configureSampleRate(sampleRateHz: Int) {
        gainProcessor.configureSampleRate(sampleRateHz, smoothMs = 6f)
    }

    fun processInPlace(stereo: FloatArray, frameCount: Int, targetLinearGain: Double) {
        gainProcessor.processInPlace(stereo, frameCount, targetLinearGain)
    }

    fun isUnitySettled(): Boolean = gainProcessor.isUnitySettled()

    fun reset() {
        gainProcessor.reset(1.0)
    }
}

/**
 * Stereo L/R balance processor using smooth linear attenuation on the opposite channel
 * (no phase/channel inversion, unity gain at center 0.0).
 */
class StereoBalanceProcessor {
    private var currentL = 1.0
    private var currentR = 1.0
    private var smoothCoeff = 0.995

    fun configureSampleRate(sampleRateHz: Int) {
        smoothCoeff = com.example.mayureq.model.timeConstantCoeff(8f, sampleRateHz)
    }

    fun processInPlace(stereo: FloatArray, frameCount: Int, balance: Float) {
        val safeBal = (if (balance.isFinite()) balance else 0f).coerceIn(-1f, 1f).toDouble()
        // At center (0): L=1, R=1. Pan left (-1): L=1, R=0. Pan right (+1): L=0, R=1.
        val targetL = if (safeBal > 0.0) (1.0 - safeBal) else 1.0
        val targetR = if (safeBal < 0.0) (1.0 + safeBal) else 1.0

        if (abs(currentL - targetL) < 1e-6 &&
            abs(currentR - targetR) < 1e-6 &&
            abs(targetL - 1.0) < 1e-6 &&
            abs(targetR - 1.0) < 1e-6
        ) {
            currentL = 1.0
            currentR = 1.0
            return
        }

        val coeff = smoothCoeff
        val oneMinus = 1.0 - coeff
        var l = currentL
        var r = currentR
        var idx = 0
        for (f in 0 until frameCount) {
            l = l * coeff + targetL * oneMinus
            r = r * coeff + targetR * oneMinus
            stereo[idx] *= l.toFloat()
            stereo[idx + 1] *= r.toFloat()
            idx += 2
        }
        currentL = if (abs(l - targetL) < 1e-5) targetL else l
        currentR = if (abs(r - targetR) < 1e-5) targetR else r
    }

    fun isUnitySettled(): Boolean = abs(currentL - 1.0) < 1e-4 && abs(currentR - 1.0) < 1e-4

    fun reset() {
        currentL = 1.0
        currentR = 1.0
    }
}
