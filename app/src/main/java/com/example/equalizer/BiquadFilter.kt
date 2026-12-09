package com.example.equalizer

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * High-precision Second-Order IIR Biquad Filter based on the Audio EQ Cookbook by Robert Bristow-Johnson,
 * enhanced with Nyquist-safe high-frequency bandwidth compensation and Jury pole-stability validation.
 */
class BiquadFilter(
    val centerFrequency: Float,
    var gainDb: Float = 0f,
    var qFactor: Float = 1.55f,
    var sampleRate: Float = 48000f
) {
    // Normalized Direct Form I / II coefficients:
    // H(z) = (b0 + b1*z^-1 + b2*z^-2) / (1 + a1*z^-1 + a2*z^-2)
    var b0: Double = 1.0
        private set
    var b1: Double = 0.0
        private set
    var b2: Double = 0.0
        private set
    var a0: Double = 1.0
        private set
    var a1: Double = 0.0
        private set
    var a2: Double = 0.0
        private set

    init {
        recalculateCoefficients()
    }

    fun update(gainDb: Float, qFactor: Float = this.qFactor, sampleRate: Float = this.sampleRate) {
        this.gainDb = if (gainDb.isFinite()) gainDb.coerceIn(-15f, 15f) else 0f
        this.qFactor = if (qFactor.isFinite()) qFactor.coerceIn(0.35f, 10.0f) else 1.55f
        this.sampleRate = if (sampleRate.isFinite()) sampleRate.coerceIn(8000f, 192000f) else 48000f
        recalculateCoefficients()
    }

    private fun recalculateCoefficients() {
        val coeffs = DoubleArray(5)
        val active = computePeakingCoefficients(
            centerFrequencyHz = centerFrequency.toDouble(),
            gainDb = gainDb.toDouble(),
            qFactor = qFactor.toDouble(),
            sampleRateHz = sampleRate.toDouble(),
            outCoeffs = coeffs,
            offset = 0
        )
        if (active) {
            b0 = coeffs[0]
            b1 = coeffs[1]
            b2 = coeffs[2]
            a0 = 1.0
            a1 = coeffs[3]
            a2 = coeffs[4]
        } else {
            b0 = 1.0
            b1 = 0.0
            b2 = 0.0
            a0 = 1.0
            a1 = 0.0
            a2 = 0.0
        }
    }

    /**
     * Calculates the magnitude response in decibels |H(e^jω)| at an arbitrary frequency [f].
     */
    fun magnitudeResponseDbAt(f: Float): Float {
        if (!f.isFinite() || f <= 0f || abs(gainDb) < GAIN_EPSILON_DB) return 0f
        return evaluateMagnitudeDb(
            b0 = b0,
            b1 = b1,
            b2 = b2,
            a1 = a1,
            a2 = a2,
            freqHz = f.toDouble(),
            sampleRateHz = sampleRate.toDouble()
        )
    }

    companion object {
        const val GAIN_EPSILON_DB: Double = 0.015

        /**
         * Allocation-free peaking EQ biquad calculation writing `[b0, b1, b2, a1, a2]` into [outCoeffs]
         * starting at [offset]. Returns `true` if the band is active and pole-stable, or `false` if
         * unity pass-through was written.
         *
         * Includes gentle bilinear-transform high-frequency Q compensation (`sin(w0)/w0` bounded)
         * so upper treble bands (10 kHz, 16 kHz) preserve smooth acoustic bandwidth across 44.1 kHz,
         * 48 kHz, and hi-res sample rates without harsh cramping near Nyquist.
         */
        fun computePeakingCoefficients(
            centerFrequencyHz: Double,
            gainDb: Double,
            qFactor: Double,
            sampleRateHz: Double,
            outCoeffs: DoubleArray,
            offset: Int = 0
        ): Boolean {
            if (!centerFrequencyHz.isFinite() ||
                !gainDb.isFinite() ||
                !qFactor.isFinite() ||
                !sampleRateHz.isFinite() ||
                sampleRateHz < 8000.0 ||
                centerFrequencyHz <= 1.0 ||
                centerFrequencyHz >= sampleRateHz * 0.465 ||
                abs(gainDb) < GAIN_EPSILON_DB
            ) {
                writeUnity(outCoeffs, offset)
                return false
            }

            val clampedGain = gainDb.coerceIn(-15.0, 15.0)
            val clampedQ = qFactor.coerceIn(0.35, 10.0)
            val a = 10.0.pow(clampedGain / 40.0)
            val w0 = 2.0 * PI * (centerFrequencyHz / sampleRateHz)
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)

            // Compensate bilinear frequency cramping near Nyquist while preserving exact gain at w0
            val sincFactor = if (w0 > 1e-6) (sinW0 / w0).coerceIn(0.55, 1.0) else 1.0
            val effectiveQ = (clampedQ * sincFactor).coerceIn(0.45, 10.0)
            val alpha = sinW0 / (2.0 * effectiveQ)

            val unnormA0 = 1.0 + alpha / a
            if (!unnormA0.isFinite() || abs(unnormA0) < 1e-9) {
                writeUnity(outCoeffs, offset)
                return false
            }

            val nb0 = (1.0 + alpha * a) / unnormA0
            val nb1 = (-2.0 * cosW0) / unnormA0
            val nb2 = (1.0 - alpha * a) / unnormA0
            val na1 = (-2.0 * cosW0) / unnormA0
            val na2 = (1.0 - alpha / a) / unnormA0

            if (!isPoleStable(nb0, nb1, nb2, na1, na2)) {
                writeUnity(outCoeffs, offset)
                return false
            }

            outCoeffs[offset] = nb0
            outCoeffs[offset + 1] = nb1
            outCoeffs[offset + 2] = nb2
            outCoeffs[offset + 3] = na1
            outCoeffs[offset + 4] = na2
            return true
        }

        /**
         * Exact Audio EQ Cookbook peaking biquad matching AutoEq (`autoeq/peq.py::Peaking`).
         * Uses exact Q without graphic-EQ Nyquist broadening so AutoEq parametric profiles
         * match their measured frequency-response correction accurately across sample rates.
         */
        fun computeAutoEqPeakingCoefficients(
            centerFrequencyHz: Double,
            gainDb: Double,
            qFactor: Double,
            sampleRateHz: Double,
            outCoeffs: DoubleArray,
            offset: Int = 0
        ): Boolean {
            if (!centerFrequencyHz.isFinite() ||
                !gainDb.isFinite() ||
                !qFactor.isFinite() ||
                !sampleRateHz.isFinite() ||
                sampleRateHz < 8000.0 ||
                centerFrequencyHz <= 1.0 ||
                centerFrequencyHz >= sampleRateHz * 0.485 ||
                abs(gainDb) < GAIN_EPSILON_DB
            ) {
                writeUnity(outCoeffs, offset)
                return false
            }

            val clampedGain = gainDb.coerceIn(-24.0, 24.0)
            val clampedQ = qFactor.coerceIn(0.1, 20.0)
            val a = 10.0.pow(clampedGain / 40.0)
            val w0 = 2.0 * PI * (centerFrequencyHz / sampleRateHz)
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0 * clampedQ)

            val unnormA0 = 1.0 + alpha / a
            if (!unnormA0.isFinite() || abs(unnormA0) < 1e-9) {
                writeUnity(outCoeffs, offset)
                return false
            }

            val nb0 = (1.0 + alpha * a) / unnormA0
            val nb1 = (-2.0 * cosW0) / unnormA0
            val nb2 = (1.0 - alpha * a) / unnormA0
            val na1 = (-2.0 * cosW0) / unnormA0
            val na2 = (1.0 - alpha / a) / unnormA0

            if (!isPoleStable(nb0, nb1, nb2, na1, na2)) {
                writeUnity(outCoeffs, offset)
                return false
            }

            outCoeffs[offset] = nb0
            outCoeffs[offset + 1] = nb1
            outCoeffs[offset + 2] = nb2
            outCoeffs[offset + 3] = na1
            outCoeffs[offset + 4] = na2
            return true
        }

        /**
         * Audio EQ Cookbook Q-parameterized Low-Shelf biquad matching `autoeq/peq.py::LowShelf` (`LSC`).
         */
        fun computeLowShelfCoefficients(
            centerFrequencyHz: Double,
            gainDb: Double,
            qFactor: Double,
            sampleRateHz: Double,
            outCoeffs: DoubleArray,
            offset: Int = 0
        ): Boolean {
            if (!centerFrequencyHz.isFinite() ||
                !gainDb.isFinite() ||
                !qFactor.isFinite() ||
                !sampleRateHz.isFinite() ||
                sampleRateHz < 8000.0 ||
                centerFrequencyHz <= 1.0 ||
                centerFrequencyHz >= sampleRateHz * 0.485 ||
                abs(gainDb) < GAIN_EPSILON_DB
            ) {
                writeUnity(outCoeffs, offset)
                return false
            }

            val clampedGain = gainDb.coerceIn(-24.0, 24.0)
            val clampedQ = qFactor.coerceIn(0.1, 20.0)
            val a = 10.0.pow(clampedGain / 40.0)
            val sqrtA = sqrt(a)
            val w0 = 2.0 * PI * (centerFrequencyHz / sampleRateHz)
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0 * clampedQ)

            val twoSqrtAAlpha = 2.0 * sqrtA * alpha
            val aPlus1 = a + 1.0
            val aMinus1 = a - 1.0

            val unnormA0 = aPlus1 + aMinus1 * cosW0 + twoSqrtAAlpha
            if (!unnormA0.isFinite() || abs(unnormA0) < 1e-9) {
                writeUnity(outCoeffs, offset)
                return false
            }

            val nb0 = (a * (aPlus1 - aMinus1 * cosW0 + twoSqrtAAlpha)) / unnormA0
            val nb1 = (2.0 * a * (aMinus1 - aPlus1 * cosW0)) / unnormA0
            val nb2 = (a * (aPlus1 - aMinus1 * cosW0 - twoSqrtAAlpha)) / unnormA0
            val na1 = (-2.0 * (aMinus1 + aPlus1 * cosW0)) / unnormA0
            val na2 = (aPlus1 + aMinus1 * cosW0 - twoSqrtAAlpha) / unnormA0

            if (!isPoleStable(nb0, nb1, nb2, na1, na2)) {
                writeUnity(outCoeffs, offset)
                return false
            }

            outCoeffs[offset] = nb0
            outCoeffs[offset + 1] = nb1
            outCoeffs[offset + 2] = nb2
            outCoeffs[offset + 3] = na1
            outCoeffs[offset + 4] = na2
            return true
        }

        /**
         * Audio EQ Cookbook Q-parameterized High-Shelf biquad matching `autoeq/peq.py::HighShelf` (`HSC`).
         */
        fun computeHighShelfCoefficients(
            centerFrequencyHz: Double,
            gainDb: Double,
            qFactor: Double,
            sampleRateHz: Double,
            outCoeffs: DoubleArray,
            offset: Int = 0
        ): Boolean {
            if (!centerFrequencyHz.isFinite() ||
                !gainDb.isFinite() ||
                !qFactor.isFinite() ||
                !sampleRateHz.isFinite() ||
                sampleRateHz < 8000.0 ||
                centerFrequencyHz <= 1.0 ||
                centerFrequencyHz >= sampleRateHz * 0.485 ||
                abs(gainDb) < GAIN_EPSILON_DB
            ) {
                writeUnity(outCoeffs, offset)
                return false
            }

            val clampedGain = gainDb.coerceIn(-24.0, 24.0)
            val clampedQ = qFactor.coerceIn(0.1, 20.0)
            val a = 10.0.pow(clampedGain / 40.0)
            val sqrtA = sqrt(a)
            val w0 = 2.0 * PI * (centerFrequencyHz / sampleRateHz)
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0 * clampedQ)

            val twoSqrtAAlpha = 2.0 * sqrtA * alpha
            val aPlus1 = a + 1.0
            val aMinus1 = a - 1.0

            val unnormA0 = aPlus1 - aMinus1 * cosW0 + twoSqrtAAlpha
            if (!unnormA0.isFinite() || abs(unnormA0) < 1e-9) {
                writeUnity(outCoeffs, offset)
                return false
            }

            val nb0 = (a * (aPlus1 + aMinus1 * cosW0 + twoSqrtAAlpha)) / unnormA0
            val nb1 = (-2.0 * a * (aMinus1 + aPlus1 * cosW0)) / unnormA0
            val nb2 = (a * (aPlus1 + aMinus1 * cosW0 - twoSqrtAAlpha)) / unnormA0
            val na1 = (2.0 * (aMinus1 - aPlus1 * cosW0)) / unnormA0
            val na2 = (aPlus1 - aMinus1 * cosW0 - twoSqrtAAlpha) / unnormA0

            if (!isPoleStable(nb0, nb1, nb2, na1, na2)) {
                writeUnity(outCoeffs, offset)
                return false
            }

            outCoeffs[offset] = nb0
            outCoeffs[offset + 1] = nb1
            outCoeffs[offset + 2] = nb2
            outCoeffs[offset + 3] = na1
            outCoeffs[offset + 4] = na2
            return true
        }

        /**
         * Unified allocation-free dispatcher for AutoEq parametric filters (`PK`, `LSC`, `HSC`).
         */
        fun computeAutoEqFilterCoefficients(
            filter: com.example.equalizer.autoeq.AutoEqFilter,
            sampleRateHz: Double,
            outCoeffs: DoubleArray,
            offset: Int = 0
        ): Boolean {
            if (!filter.enabled || !filter.isValid()) {
                writeUnity(outCoeffs, offset)
                return false
            }
            return when (filter.type) {
                com.example.equalizer.autoeq.AutoEqFilterType.PEAKING -> computeAutoEqPeakingCoefficients(
                    centerFrequencyHz = filter.fcHz.toDouble(),
                    gainDb = filter.gainDb.toDouble(),
                    qFactor = filter.qFactor.toDouble(),
                    sampleRateHz = sampleRateHz,
                    outCoeffs = outCoeffs,
                    offset = offset
                )
                com.example.equalizer.autoeq.AutoEqFilterType.LOW_SHELF -> computeLowShelfCoefficients(
                    centerFrequencyHz = filter.fcHz.toDouble(),
                    gainDb = filter.gainDb.toDouble(),
                    qFactor = filter.qFactor.toDouble(),
                    sampleRateHz = sampleRateHz,
                    outCoeffs = outCoeffs,
                    offset = offset
                )
                com.example.equalizer.autoeq.AutoEqFilterType.HIGH_SHELF -> computeHighShelfCoefficients(
                    centerFrequencyHz = filter.fcHz.toDouble(),
                    gainDb = filter.gainDb.toDouble(),
                    qFactor = filter.qFactor.toDouble(),
                    sampleRateHz = sampleRateHz,
                    outCoeffs = outCoeffs,
                    offset = offset
                )
            }
        }

        /**
         * Audio EQ Cookbook 2nd-order Low-Pass Filter (LPF) with Jury pole-stability validation.
         */
        fun computeLowPassCoefficients(
            cutoffFrequencyHz: Double,
            qFactor: Double,
            sampleRateHz: Double,
            outCoeffs: DoubleArray,
            offset: Int = 0
        ): Boolean {
            if (!cutoffFrequencyHz.isFinite() || !qFactor.isFinite() || !sampleRateHz.isFinite() || sampleRateHz < 8000.0) {
                writeUnity(outCoeffs, offset)
                return false
            }
            val fc = cutoffFrequencyHz.coerceIn(20.0, sampleRateHz * 0.46)
            val q = qFactor.coerceIn(0.35, 10.0)
            val w0 = 2.0 * PI * (fc / sampleRateHz)
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0 * q)
            val unnormA0 = 1.0 + alpha
            if (!unnormA0.isFinite() || abs(unnormA0) < 1e-9) {
                writeUnity(outCoeffs, offset)
                return false
            }
            val nb0 = ((1.0 - cosW0) * 0.5) / unnormA0
            val nb1 = (1.0 - cosW0) / unnormA0
            val nb2 = ((1.0 - cosW0) * 0.5) / unnormA0
            val na1 = (-2.0 * cosW0) / unnormA0
            val na2 = (1.0 - alpha) / unnormA0
            if (!isPoleStable(nb0, nb1, nb2, na1, na2)) {
                writeUnity(outCoeffs, offset)
                return false
            }
            outCoeffs[offset] = nb0
            outCoeffs[offset + 1] = nb1
            outCoeffs[offset + 2] = nb2
            outCoeffs[offset + 3] = na1
            outCoeffs[offset + 4] = na2
            return true
        }

        /**
         * Audio EQ Cookbook 2nd-order High-Pass Filter (HPF) with Jury pole-stability validation.
         */
        fun computeHighPassCoefficients(
            cutoffFrequencyHz: Double,
            qFactor: Double,
            sampleRateHz: Double,
            outCoeffs: DoubleArray,
            offset: Int = 0
        ): Boolean {
            if (!cutoffFrequencyHz.isFinite() || !qFactor.isFinite() || !sampleRateHz.isFinite() || sampleRateHz < 8000.0) {
                writeUnity(outCoeffs, offset)
                return false
            }
            val fc = cutoffFrequencyHz.coerceIn(15.0, sampleRateHz * 0.46)
            val q = qFactor.coerceIn(0.35, 10.0)
            val w0 = 2.0 * PI * (fc / sampleRateHz)
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0 * q)
            val unnormA0 = 1.0 + alpha
            if (!unnormA0.isFinite() || abs(unnormA0) < 1e-9) {
                writeUnity(outCoeffs, offset)
                return false
            }
            val nb0 = ((1.0 + cosW0) * 0.5) / unnormA0
            val nb1 = (-(1.0 + cosW0)) / unnormA0
            val nb2 = ((1.0 + cosW0) * 0.5) / unnormA0
            val na1 = (-2.0 * cosW0) / unnormA0
            val na2 = (1.0 - alpha) / unnormA0
            if (!isPoleStable(nb0, nb1, nb2, na1, na2)) {
                writeUnity(outCoeffs, offset)
                return false
            }
            outCoeffs[offset] = nb0
            outCoeffs[offset + 1] = nb1
            outCoeffs[offset + 2] = nb2
            outCoeffs[offset + 3] = na1
            outCoeffs[offset + 4] = na2
            return true
        }

        /**
         * Audio EQ Cookbook constant-0-dB-peak Band-Pass Filter (BPF) with Jury pole-stability validation.
         */
        fun computeBandPassCoefficients(
            centerFrequencyHz: Double,
            qFactor: Double,
            sampleRateHz: Double,
            outCoeffs: DoubleArray,
            offset: Int = 0
        ): Boolean {
            if (!centerFrequencyHz.isFinite() || !qFactor.isFinite() || !sampleRateHz.isFinite() || sampleRateHz < 8000.0) {
                writeUnity(outCoeffs, offset)
                return false
            }
            val fc = centerFrequencyHz.coerceIn(20.0, sampleRateHz * 0.46)
            val q = qFactor.coerceIn(0.35, 10.0)
            val w0 = 2.0 * PI * (fc / sampleRateHz)
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0 * q)
            val unnormA0 = 1.0 + alpha
            if (!unnormA0.isFinite() || abs(unnormA0) < 1e-9) {
                writeUnity(outCoeffs, offset)
                return false
            }
            val nb0 = alpha / unnormA0
            val nb1 = 0.0
            val nb2 = -alpha / unnormA0
            val na1 = (-2.0 * cosW0) / unnormA0
            val na2 = (1.0 - alpha) / unnormA0
            if (!isPoleStable(nb0, nb1, nb2, na1, na2)) {
                writeUnity(outCoeffs, offset)
                return false
            }
            outCoeffs[offset] = nb0
            outCoeffs[offset + 1] = nb1
            outCoeffs[offset + 2] = nb2
            outCoeffs[offset + 3] = na1
            outCoeffs[offset + 4] = na2
            return true
        }

        /**
         * Jury stability criterion for normalized second-order IIR denominator `1 + a1*z^-1 + a2*z^-2`:
         * all poles lie strictly inside the unit circle iff `|a2| < 1` and `|a1| < 1 + a2`.
         */
        fun isPoleStable(b0: Double, b1: Double, b2: Double, a1: Double, a2: Double): Boolean {
            if (!b0.isFinite() || !b1.isFinite() || !b2.isFinite() || !a1.isFinite() || !a2.isFinite()) {
                return false
            }
            return abs(a2) < 0.9999 && abs(a1) < (1.0 + a2 - 1e-6)
        }

        fun evaluateMagnitudeDb(
            b0: Double,
            b1: Double,
            b2: Double,
            a1: Double,
            a2: Double,
            freqHz: Double,
            sampleRateHz: Double
        ): Float {
            if (freqHz <= 0.0 || sampleRateHz <= 0.0 || freqHz >= sampleRateHz * 0.5) return 0f
            val w = 2.0 * PI * (freqHz / sampleRateHz)
            val cosW = cos(w)
            val cos2W = cos(2.0 * w)
            val sinW = sin(w)
            val sin2W = sin(2.0 * w)

            val numReal = b0 + b1 * cosW + b2 * cos2W
            val numImag = -b1 * sinW - b2 * sin2W
            val numMagSq = numReal * numReal + numImag * numImag

            val denReal = 1.0 + a1 * cosW + a2 * cos2W
            val denImag = -a1 * sinW - a2 * sin2W
            val denMagSq = denReal * denReal + denImag * denImag

            if (denMagSq <= 1e-12 || numMagSq <= 1e-18) return 0f
            val magLinear = sqrt(numMagSq / denMagSq)
            val magDb = (20.0 * log10(magLinear)).toFloat()
            return if (magDb.isFinite()) magDb.coerceIn(-36f, 36f) else 0f
        }

        private fun writeUnity(outCoeffs: DoubleArray, offset: Int) {
            outCoeffs[offset] = 1.0
            outCoeffs[offset + 1] = 0.0
            outCoeffs[offset + 2] = 0.0
            outCoeffs[offset + 3] = 0.0
            outCoeffs[offset + 4] = 0.0
        }
    }
}
