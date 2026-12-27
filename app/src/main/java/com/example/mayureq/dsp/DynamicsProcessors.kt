package com.example.mayureq.dsp

import com.example.mayureq.model.dbToLinear
import com.example.mayureq.model.linearToDb
import com.example.mayureq.model.timeConstantCoeff
import kotlin.math.abs
import kotlin.math.max

/**
 * Stereo-linked feed-forward soft-knee dynamic range compressor.
 * Processes in-place with zero heap allocations, cached coefficients/thresholds,
 * and a transcendental-free fast path for signals below the soft-knee threshold.
 */
class CompressorProcessor {
    private var env = 0.0
    private var lastGainReductionDb = 0f

    // Cached parameters to avoid recomputing exp()/pow() every audio block
    private var cachedSampleRateHz = -1
    private var cachedThresholdDb = Float.NaN
    private var cachedRatio = Float.NaN
    private var cachedAttackMs = Float.NaN
    private var cachedReleaseMs = Float.NaN
    private var cachedMakeupGainDb = Float.NaN
    private var cachedKneeDb = Float.NaN

    private var attackCoeff = 0.0
    private var oneMinusAttack = 1.0
    private var releaseCoeff = 0.0
    private var oneMinusRelease = 1.0
    private var safeThresh = -18.0
    private var safeKnee = 6.0
    private var halfKnee = 3.0
    private var invTwoKnee = 1.0 / 12.0
    private var slope = 0.0
    private var makeupLinear = 1.0
    private var kneeStartLinear = 0.0

    val gainReductionDb: Float
        get() = lastGainReductionDb

    private fun ensureParams(
        thresholdDb: Float,
        ratio: Float,
        attackMs: Float,
        releaseMs: Float,
        makeupGainDb: Float,
        kneeDb: Float,
        sampleRateHz: Int
    ) {
        if (sampleRateHz == cachedSampleRateHz &&
            thresholdDb == cachedThresholdDb &&
            ratio == cachedRatio &&
            attackMs == cachedAttackMs &&
            releaseMs == cachedReleaseMs &&
            makeupGainDb == cachedMakeupGainDb &&
            kneeDb == cachedKneeDb
        ) {
            return
        }

        cachedSampleRateHz = sampleRateHz
        cachedThresholdDb = thresholdDb
        cachedRatio = ratio
        cachedAttackMs = attackMs
        cachedReleaseMs = releaseMs
        cachedMakeupGainDb = makeupGainDb
        cachedKneeDb = kneeDb

        attackCoeff = timeConstantCoeff(attackMs.coerceIn(0.5f, 200f), sampleRateHz)
        oneMinusAttack = 1.0 - attackCoeff
        releaseCoeff = timeConstantCoeff(releaseMs.coerceIn(10f, 1000f), sampleRateHz)
        oneMinusRelease = 1.0 - releaseCoeff

        val safeRatio = ratio.coerceIn(1f, 20f).toDouble()
        safeThresh = thresholdDb.coerceIn(-40f, 0f).toDouble()
        safeKnee = kneeDb.coerceIn(0f, 12f).toDouble()
        halfKnee = safeKnee * 0.5
        invTwoKnee = if (safeKnee > 0.0) 1.0 / (2.0 * safeKnee) else 0.0
        slope = 1.0 - 1.0 / safeRatio
        makeupLinear = dbToLinear(makeupGainDb)
        kneeStartLinear = dbToLinear((safeThresh - halfKnee).toFloat())
    }

    fun processInPlace(
        stereo: FloatArray,
        frameCount: Int,
        enabled: Boolean,
        thresholdDb: Float,
        ratio: Float,
        attackMs: Float,
        releaseMs: Float,
        makeupGainDb: Float,
        kneeDb: Float,
        sampleRateHz: Int
    ): Float {
        if (!enabled) {
            env = 0.0
            lastGainReductionDb = 0f
            return 0f
        }

        ensureParams(thresholdDb, ratio, attackMs, releaseMs, makeupGainDb, kneeDb, sampleRateHz)

        val lAttackCoeff = attackCoeff
        val lOneMinusAttack = oneMinusAttack
        val lReleaseCoeff = releaseCoeff
        val lOneMinusRelease = oneMinusRelease
        val lThresh = safeThresh
        val lKnee = safeKnee
        val lHalfKnee = halfKnee
        val lInvTwoKnee = invTwoKnee
        val lSlope = slope
        val lMakeup = makeupLinear
        val lMakeupF = lMakeup.toFloat()
        val applyMakeupOnly = lMakeup != 1.0
        val lKneeStartLinear = kneeStartLinear

        var maxGrDb = 0f
        var e = env
        var idx = 0
        for (f in 0 until frameCount) {
            val l = stereo[idx]
            val r = stereo[idx + 1]
            val safeL = if (l.isFinite()) l else 0f
            val safeR = if (r.isFinite()) r else 0f
            val absL = abs(safeL.toDouble())
            val absR = abs(safeR.toDouble())
            val detector = max(absL, absR)

            if (detector > e) {
                e = e * lAttackCoeff + detector * lOneMinusAttack
            } else {
                e = e * lReleaseCoeff + detector * lOneMinusRelease
            }

            if (e <= lKneeStartLinear) {
                // Fast path below soft-knee: skip both ln() and pow() transcendentals
                if (applyMakeupOnly) {
                    stereo[idx] = safeL * lMakeupF
                    stereo[idx + 1] = safeR * lMakeupF
                } else {
                    stereo[idx] = safeL
                    stereo[idx + 1] = safeR
                }
            } else {
                val inputDb = linearToDb(e).toDouble()
                val over = inputDb - lThresh
                val grDb = when {
                    lKnee > 0.0 && over < lHalfKnee -> {
                        val x = over + lHalfKnee
                        lSlope * (x * x) * lInvTwoKnee
                    }
                    over >= lHalfKnee -> lSlope * over
                    else -> 0.0
                }

                if (grDb > maxGrDb) maxGrDb = grDb.toFloat()
                val g = (dbToLinear((-grDb).toFloat()) * lMakeup).toFloat()
                stereo[idx] = safeL * g
                stereo[idx + 1] = safeR * g
            }
            idx += 2
        }

        env = if (e < 1e-12 || !e.isFinite()) 0.0 else e
        lastGainReductionDb = maxGrDb
        return maxGrDb
    }

    fun reset() {
        env = 0.0
        lastGainReductionDb = 0f
    }
}

/**
 * Stereo-linked peak limiter preventing unintended digital clipping.
 * Remains transparent below the ceiling threshold and guarantees bounded output peaks.
 * Caches time-constant and ceiling calculations across blocks to keep audio callbacks lean.
 */
class LimiterProcessor {
    private var currentGain = 1.0
    private var lastGainReductionDb = 0f
    private var lastClippedPrevented = 0L

    private var cachedSampleRateHz = -1
    private var cachedThresholdDb = Float.NaN
    private var cachedAttackMs = Float.NaN
    private var cachedReleaseMs = Float.NaN

    private var ceiling = 1.0
    private var attackCoeff = 0.0
    private var oneMinusAttack = 1.0
    private var releaseCoeff = 0.0
    private var oneMinusRelease = 1.0

    val gainReductionDb: Float
        get() = lastGainReductionDb

    val clippedSamplesPreventedInLastBlock: Long
        get() = lastClippedPrevented

    private fun ensureParams(
        thresholdDb: Float,
        attackMs: Float,
        releaseMs: Float,
        sampleRateHz: Int
    ) {
        if (sampleRateHz == cachedSampleRateHz &&
            thresholdDb == cachedThresholdDb &&
            attackMs == cachedAttackMs &&
            releaseMs == cachedReleaseMs
        ) {
            return
        }
        cachedSampleRateHz = sampleRateHz
        cachedThresholdDb = thresholdDb
        cachedAttackMs = attackMs
        cachedReleaseMs = releaseMs

        ceiling = dbToLinear(thresholdDb.coerceIn(-12f, 0f)).coerceIn(0.1, 1.0)
        attackCoeff = timeConstantCoeff(attackMs.coerceIn(0.05f, 20f), sampleRateHz)
        oneMinusAttack = 1.0 - attackCoeff
        releaseCoeff = timeConstantCoeff(releaseMs.coerceIn(5f, 500f), sampleRateHz)
        oneMinusRelease = 1.0 - releaseCoeff
    }

    fun processInPlace(
        stereo: FloatArray,
        frameCount: Int,
        enabled: Boolean,
        thresholdDb: Float,
        attackMs: Float,
        releaseMs: Float,
        sampleRateHz: Int
    ): Float {
        var clippedPrevented = 0L
        var idx = 0

        if (!enabled) {
            for (f in 0 until frameCount) {
                val rawL = stereo[idx]
                val rawR = stereo[idx + 1]
                val xL = if (rawL.isFinite()) rawL else 0f
                val xR = if (rawR.isFinite()) rawR else 0f
                if (abs(xL) > 1f || abs(xR) > 1f) clippedPrevented++
                stereo[idx] = xL.coerceIn(-1f, 1f)
                stereo[idx + 1] = xR.coerceIn(-1f, 1f)
                idx += 2
            }
            currentGain = 1.0
            lastGainReductionDb = 0f
            lastClippedPrevented = clippedPrevented
            return 0f
        }

        ensureParams(thresholdDb, attackMs, releaseMs, sampleRateHz)
        val lCeiling = ceiling
        val lAttackCoeff = attackCoeff
        val lOneMinusAttack = oneMinusAttack
        val lReleaseCoeff = releaseCoeff
        val lOneMinusRelease = oneMinusRelease

        var g = currentGain
        var minGain = 1.0

        for (f in 0 until frameCount) {
            val rawL = stereo[idx]
            val rawR = stereo[idx + 1]
            val xL = if (rawL.isFinite()) rawL.toDouble() else 0.0
            val xR = if (rawR.isFinite()) rawR.toDouble() else 0.0
            val peak = max(abs(xL), abs(xR))

            val targetGain = if (peak > lCeiling && peak > 1e-9) lCeiling / peak else 1.0
            if (targetGain < g) {
                g = g * lAttackCoeff + targetGain * lOneMinusAttack
            } else {
                g = g * lReleaseCoeff + targetGain * lOneMinusRelease
            }
            // Hard safety clamp on overshoot during rapid transients
            if (peak * g > lCeiling && peak > 1e-9) {
                g = lCeiling / peak
                clippedPrevented++
            }
            if (g < minGain) minGain = g

            stereo[idx] = (xL * g).coerceIn(-lCeiling, lCeiling).toFloat()
            stereo[idx + 1] = (xR * g).coerceIn(-lCeiling, lCeiling).toFloat()
            idx += 2
        }

        currentGain = g.coerceIn(0.001, 1.0)
        val grDb = if (minGain < 0.9999) -linearToDb(minGain) else 0f
        lastGainReductionDb = grDb.coerceAtLeast(0f)
        lastClippedPrevented = clippedPrevented
        return lastGainReductionDb
    }

    fun reset() {
        currentGain = 1.0
        lastGainReductionDb = 0f
        lastClippedPrevented = 0L
    }
}
