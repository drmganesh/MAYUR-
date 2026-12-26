package com.example.mayureq.dsp

import com.example.mayureq.model.MayurEqConfig
import com.example.mayureq.model.MayurEqMode
import com.example.mayureq.model.MayurFilterType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Normalized double-precision second-order IIR (biquad) transfer function coefficients:
 *
 *   H(z) = (b0 + b1*z^-1 + b2*z^-2) / (1 + a1*z^-1 + a2*z^-2)
 */
data class BiquadCoefficients(
    val b0: Double = 1.0,
    val b1: Double = 0.0,
    val b2: Double = 0.0,
    val a1: Double = 0.0,
    val a2: Double = 0.0
) {
    /**
     * Evaluates stability using the Jury / Schur-Cohn criterion for a normalized second-order
     * denominator (1 + a1*z^-1 + a2*z^-2). All poles lie strictly inside the unit circle iff:
     *   |a2| < 1  and  |a1| < 1 + a2
     */
    fun isStable(): Boolean {
        if (!b0.isFinite() || !b1.isFinite() || !b2.isFinite() || !a1.isFinite() || !a2.isFinite()) {
            return false
        }
        return abs(a2) < 0.999999 && abs(a1) < (1.0 + a2 - 1e-9)
    }

    /** Exact magnitude response |H(e^{jω})| at normalized angular frequency ω = 2πf / fs. */
    fun magnitudeAt(omega: Double): Double {
        val cosW = cos(omega)
        val sinW = sin(omega)
        val cos2W = cos(2.0 * omega)
        val sin2W = sin(2.0 * omega)

        val numRe = b0 + b1 * cosW + b2 * cos2W
        val numIm = -(b1 * sinW + b2 * sin2W)
        val denRe = 1.0 + a1 * cosW + a2 * cos2W
        val denIm = -(a1 * sinW + a2 * sin2W)

        val numMagSq = numRe * numRe + numIm * numIm
        val denMagSq = denRe * denRe + denIm * denIm
        if (denMagSq <= 1e-24) return 1.0
        return sqrt(numMagSq / denMagSq)
    }

    fun magnitudeDbAt(freqHz: Double, sampleRateHz: Int): Double {
        val safeFs = sampleRateHz.coerceAtLeast(8_000).toDouble()
        val omega = (2.0 * PI * freqHz.coerceIn(1.0, safeFs * 0.499)) / safeFs
        val mag = magnitudeAt(omega).coerceAtLeast(1e-6)
        return 20.0 * (ln(mag) / ln(10.0))
    }

    companion object {
        val UNITY = BiquadCoefficients()
    }
}

/**
 * Industry-standard RBJ Audio EQ Cookbook double-precision biquad coefficient calculator.
 * Enforces Nyquist clamping, pole stability verification, and graceful unity fallback on invalid inputs.
 */
object FilterCoefficientCalculator {

    private const val MIN_FS = 8_000
    private const val MAX_FS = 384_000

    fun calculate(
        type: MayurFilterType,
        frequencyHz: Float,
        gainDb: Float,
        q: Float,
        sampleRateHz: Int
    ): BiquadCoefficients {
        val fs = sampleRateHz.coerceIn(MIN_FS, MAX_FS).toDouble()
        val maxSafeFreq = fs * 0.45 // Strict Nyquist safety guard
        val f0 = (if (frequencyHz.isFinite()) frequencyHz.toDouble() else 1000.0)
            .coerceIn(10.0, maxSafeFreq)
        val safeQ = (if (q.isFinite()) q.toDouble() else 0.7071067811865476)
            .coerceIn(0.1, 16.0)
        val safeGainDb = (if (gainDb.isFinite()) gainDb.toDouble() else 0.0)
            .coerceIn(-30.0, 30.0)

        // Short-circuit gain-based filters at near-0 dB to exact unity pass-through
        if (type.usesGain && abs(safeGainDb) < 0.005) {
            return BiquadCoefficients.UNITY
        }

        val w0 = 2.0 * PI * f0 / fs
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / (2.0 * safeQ)
        val A = 10.0.pow(safeGainDb / 40.0) // sqrt(10^(dBgain/20))

        val b0: Double
        val b1: Double
        val b2: Double
        val a0: Double
        val a1: Double
        val a2: Double

        when (type) {
            MayurFilterType.PEAKING -> {
                b0 = 1.0 + alpha * A
                b1 = -2.0 * cosW0
                b2 = 1.0 - alpha * A
                a0 = 1.0 + alpha / A
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha / A
            }

            MayurFilterType.LOW_SHELF -> {
                val twoSqrtAAlpha = 2.0 * sqrt(A) * alpha
                b0 = A * ((A + 1.0) - (A - 1.0) * cosW0 + twoSqrtAAlpha)
                b1 = 2.0 * A * ((A - 1.0) - (A + 1.0) * cosW0)
                b2 = A * ((A + 1.0) - (A - 1.0) * cosW0 - twoSqrtAAlpha)
                a0 = (A + 1.0) + (A - 1.0) * cosW0 + twoSqrtAAlpha
                a1 = -2.0 * ((A - 1.0) + (A + 1.0) * cosW0)
                a2 = (A + 1.0) + (A - 1.0) * cosW0 - twoSqrtAAlpha
            }

            MayurFilterType.HIGH_SHELF -> {
                val twoSqrtAAlpha = 2.0 * sqrt(A) * alpha
                b0 = A * ((A + 1.0) + (A - 1.0) * cosW0 + twoSqrtAAlpha)
                b1 = -2.0 * A * ((A - 1.0) + (A + 1.0) * cosW0)
                b2 = A * ((A + 1.0) + (A - 1.0) * cosW0 - twoSqrtAAlpha)
                a0 = (A + 1.0) - (A - 1.0) * cosW0 + twoSqrtAAlpha
                a1 = 2.0 * ((A - 1.0) - (A + 1.0) * cosW0)
                a2 = (A + 1.0) - (A - 1.0) * cosW0 - twoSqrtAAlpha
            }

            MayurFilterType.LOW_PASS -> {
                b0 = (1.0 - cosW0) * 0.5
                b1 = 1.0 - cosW0
                b2 = (1.0 - cosW0) * 0.5
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }

            MayurFilterType.HIGH_PASS -> {
                b0 = (1.0 + cosW0) * 0.5
                b1 = -(1.0 + cosW0)
                b2 = (1.0 + cosW0) * 0.5
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }

            MayurFilterType.NOTCH -> {
                b0 = 1.0
                b1 = -2.0 * cosW0
                b2 = 1.0
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }

            MayurFilterType.BAND_PASS -> {
                // Constant 0 dB peak gain band-pass filter
                b0 = alpha
                b1 = 0.0
                b2 = -alpha
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }
        }

        if (!a0.isFinite() || abs(a0) < 1e-12) {
            return BiquadCoefficients.UNITY
        }

        val norm = BiquadCoefficients(
            b0 = b0 / a0,
            b1 = b1 / a0,
            b2 = b2 / a0,
            a1 = a1 / a0,
            a2 = a2 / a0
        )
        return if (norm.isStable()) norm else BiquadCoefficients.UNITY
    }

    /**
     * Logarithmically spaced frequency grid between [minHz] and [maxHz] for accurate UI plotting.
     */
    fun logFrequencyGrid(points: Int, minHz: Double = 20.0, maxHz: Double = 20_000.0): DoubleArray {
        val count = max(2, points)
        val lo = minHz.coerceAtLeast(10.0)
        val hi = maxHz.coerceAtLeast(lo * 2.0)
        val ratio = hi / lo
        return DoubleArray(count) { i ->
            lo * ratio.pow(i.toDouble() / (count - 1).toDouble())
        }
    }

    /**
     * Computes exact composite frequency response (dB) matching the DSP pipeline for the given
     * [config] and [sampleRateHz] — used directly by the FrequencyResponseGraph and automated tests.
     */
    fun computeCompositeResponseDb(
        config: MayurEqConfig,
        sampleRateHz: Int,
        frequenciesHz: DoubleArray,
        includePreamp: Boolean = false
    ): FloatArray {
        val out = FloatArray(frequenciesHz.size)
        if (!config.enabled) return out

        val stages = ArrayList<BiquadCoefficients>(
            config.graphic.bandCount + config.parametricBands.size + 2
        )

        if (config.tone.enabled) {
            stages.add(calculate(MayurFilterType.LOW_SHELF, config.tone.bassFreqHz, config.tone.bassGainDb, 0.7071f, sampleRateHz))
            stages.add(calculate(MayurFilterType.HIGH_SHELF, config.tone.trebleFreqHz, config.tone.trebleGainDb, 0.7071f, sampleRateHz))
        }

        if (config.mode == MayurEqMode.GRAPHIC) {
            val g = config.graphic.normalized()
            val freqs = g.bandFrequencies(sampleRateHz)
            val q = g.computedBandQ()
            for (i in freqs.indices) {
                stages.add(calculate(MayurFilterType.PEAKING, freqs[i], g.gainsDb[i], q, sampleRateHz))
            }
        } else {
            for (band in config.parametricBands) {
                if (!band.enabled) continue
                stages.add(calculate(band.filterType, band.frequencyHz, band.gainDb, band.q, sampleRateHz))
            }
        }

        val preampOffset = if (includePreamp) config.effectivePreampDb().toDouble() else 0.0
        val safeFs = sampleRateHz.coerceIn(MIN_FS, MAX_FS).toDouble()

        for (i in frequenciesHz.indices) {
            val f = frequenciesHz[i].coerceIn(10.0, safeFs * 0.49)
            val omega = 2.0 * PI * f / safeFs
            var totalDb = preampOffset
            for (s in stages.indices) {
                val mag = stages[s].magnitudeAt(omega).coerceAtLeast(1e-6)
                totalDb += 20.0 * (ln(mag) / ln(10.0))
            }
            out[i] = totalDb.toFloat().coerceIn(-36f, 36f)
        }
        return out
    }
}
