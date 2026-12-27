package com.example.mayureq.dsp

import kotlin.math.abs

/**
 * Stereo Transposed Direct Form II (TDF-II) biquad filter with 64-bit internal state.
 *
 * - Smooth linear coefficient ramping on parameter updates prevents audible clicks/zipper noise.
 * - Subnormal (denormal) numbers are flushed to zero to prevent CPU spikes on ARM processors.
 * - NaN/Inf inputs are safely guarded so filter state can never poison downstream stages.
 * - Zero heap allocations in the audio-processing hot path.
 */
class BiquadStage {

    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0

    private var targetB0 = 1.0
    private var targetB1 = 0.0
    private var targetB2 = 0.0
    private var targetA1 = 0.0
    private var targetA2 = 0.0

    private var db0 = 0.0
    private var db1 = 0.0
    private var db2 = 0.0
    private var da1 = 0.0
    private var da2 = 0.0
    private var rampStepsRemaining = 0

    // Left and right TDF-II delay registers (64-bit double for precision at low frequencies)
    private var z1L = 0.0
    private var z2L = 0.0
    private var z1R = 0.0
    private var z2R = 0.0

    fun setCoefficients(target: BiquadCoefficients, rampSamples: Int = 64) {
        if (target.b0 == targetB0 &&
            target.b1 == targetB1 &&
            target.b2 == targetB2 &&
            target.a1 == targetA1 &&
            target.a2 == targetA2
        ) {
            return
        }
        targetB0 = target.b0
        targetB1 = target.b1
        targetB2 = target.b2
        targetA1 = target.a1
        targetA2 = target.a2

        if (rampSamples <= 1) {
            b0 = targetB0
            b1 = targetB1
            b2 = targetB2
            a1 = targetA1
            a2 = targetA2
            rampStepsRemaining = 0
        } else {
            val inv = 1.0 / rampSamples.toDouble()
            db0 = (targetB0 - b0) * inv
            db1 = (targetB1 - b1) * inv
            db2 = (targetB2 - b2) * inv
            da1 = (targetA1 - a1) * inv
            da2 = (targetA2 - a2) * inv
            rampStepsRemaining = rampSamples
        }
    }

    /** Exact pass-through check when settled at unity. */
    fun isUnitySettled(): Boolean {
        return rampStepsRemaining == 0 &&
            b0 == 1.0 && b1 == 0.0 && b2 == 0.0 && a1 == 0.0 && a2 == 0.0
    }

    fun processBlockStereoInPlace(stereo: FloatArray, frameCount: Int) {
        if (isUnitySettled()) return

        var lb0 = b0
        var lb1 = b1
        var lb2 = b2
        var la1 = a1
        var la2 = a2
        var lz1L = z1L
        var lz2L = z2L
        var lz1R = z1R
        var lz2R = z2R
        var remaining = rampStepsRemaining

        var idx = 0
        if (remaining > 0) {
            for (f in 0 until frameCount) {
                if (remaining > 0) {
                    remaining--
                    if (remaining == 0) {
                        lb0 = targetB0
                        lb1 = targetB1
                        lb2 = targetB2
                        la1 = targetA1
                        la2 = targetA2
                    } else {
                        lb0 += db0
                        lb1 += db1
                        lb2 += db2
                        la1 += da1
                        la2 += da2
                    }
                }

                val rawL = stereo[idx].toDouble()
                val rawR = stereo[idx + 1].toDouble()
                val xL = if (rawL.isFinite()) rawL else 0.0
                val xR = if (rawR.isFinite()) rawR else 0.0

                val yL = lb0 * xL + lz1L
                lz1L = lb1 * xL - la1 * yL + lz2L
                lz2L = lb2 * xL - la2 * yL

                val yR = lb0 * xR + lz1R
                lz1R = lb1 * xR - la1 * yR + lz2R
                lz2R = lb2 * xR - la2 * yR

                stereo[idx] = if (yL.isFinite()) yL.toFloat() else 0f
                stereo[idx + 1] = if (yR.isFinite()) yR.toFloat() else 0f
                idx += 2
            }
        } else {
            // Branchless steady-state path (covers >99% of continuous playback blocks)
            for (f in 0 until frameCount) {
                val xL = stereo[idx].toDouble()
                val xR = stereo[idx + 1].toDouble()

                val yL = lb0 * xL + lz1L
                lz1L = lb1 * xL - la1 * yL + lz2L
                lz2L = lb2 * xL - la2 * yL

                val yR = lb0 * xR + lz1R
                lz1R = lb1 * xR - la1 * yR + lz2R
                lz2R = lb2 * xR - la2 * yR

                stereo[idx] = yL.toFloat()
                stereo[idx + 1] = yR.toFloat()
                idx += 2
            }
            if (!lz1L.isFinite() || !lz2L.isFinite() || !lz1R.isFinite() || !lz2R.isFinite()) {
                lz1L = 0.0
                lz2L = 0.0
                lz1R = 0.0
                lz2R = 0.0
                for (i in 0 until frameCount * 2) {
                    if (!stereo[i].isFinite()) stereo[i] = 0f
                }
            }
        }

        // Flush tiny subnormals to prevent ARM denormal stalls
        z1L = if (abs(lz1L) < 1e-18 || !lz1L.isFinite()) 0.0 else lz1L
        z2L = if (abs(lz2L) < 1e-18 || !lz2L.isFinite()) 0.0 else lz2L
        z1R = if (abs(lz1R) < 1e-18 || !lz1R.isFinite()) 0.0 else lz1R
        z2R = if (abs(lz2R) < 1e-18 || !lz2R.isFinite()) 0.0 else lz2R

        b0 = lb0
        b1 = lb1
        b2 = lb2
        a1 = la1
        a2 = la2
        rampStepsRemaining = remaining
    }

    fun resetState() {
        z1L = 0.0
        z2L = 0.0
        z1R = 0.0
        z2R = 0.0
    }
}
