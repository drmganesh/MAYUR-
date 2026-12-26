package com.example.mayureq.dsp

import com.example.mayureq.model.dbToLinear
import com.example.mayureq.model.linearToDb
import com.example.mayureq.model.timeConstantCoeff
import kotlin.math.abs
import kotlin.math.max

/**
 * Stereo-linked feed-forward soft-knee dynamic range compressor.
 * Processes in-place with zero heap allocations and smooth attack/release envelopes.
 */
class CompressorProcessor {
    private var env = 0.0
    private var lastGainReductionDb = 0f

    val gainReductionDb: Float
        get() = lastGainReductionDb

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

        val attackCoeff = timeConstantCoeff(attackMs.coerceIn(0.5f, 200f), sampleRateHz)
        val releaseCoeff = timeConstantCoeff(releaseMs.coerceIn(10f, 1000f), sampleRateHz)
        val safeRatio = ratio.coerceIn(1f, 20f).toDouble()
        val safeThresh = thresholdDb.coerceIn(-40f, 0f).toDouble()
        val safeKnee = kneeDb.coerceIn(0f, 12f).toDouble()
        val halfKnee = safeKnee * 0.5
        val makeupLinear = dbToLinear(makeupGainDb)
        val slope = 1.0 - 1.0 / safeRatio

        var maxGrDb = 0f
        var e = env
        var idx = 0
        for (f in 0 until frameCount) {
            val l = stereo[idx]
            val r = stereo[idx + 1]
            val absL = if (l.isFinite()) abs(l.toDouble()) else 0.0
            val absR = if (r.isFinite()) abs(r.toDouble()) else 0.0
            val detector = max(absL, absR)

            val coeff = if (detector > e) attackCoeff else releaseCoeff
            e = e * coeff + detector * (1.0 - coeff)

            val inputDb = linearToDb(e).toDouble()
            val over = inputDb - safeThresh
            val grDb = when {
                safeKnee > 0.0 && over > -halfKnee && over < halfKnee -> {
                    val x = over + halfKnee
                    slope * (x * x) / (2.0 * safeKnee)
                }
                over >= halfKnee -> slope * over
                else -> 0.0
            }

            if (grDb > maxGrDb) maxGrDb = grDb.toFloat()
            val gainLinear = dbToLinear((-grDb).toFloat()) * makeupLinear
            val g = gainLinear.toFloat()
            stereo[idx] = if (l.isFinite()) l * g else 0f
            stereo[idx + 1] = if (r.isFinite()) r * g else 0f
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
 */
class LimiterProcessor {
    private var currentGain = 1.0
    private var lastGainReductionDb = 0f
    private var lastClippedPrevented = 0L

    val gainReductionDb: Float
        get() = lastGainReductionDb

    val clippedSamplesPreventedInLastBlock: Long
        get() = lastClippedPrevented

    fun processInPlace(
        stereo: FloatArray,
        frameCount: Int,
        enabled: Boolean,
        thresholdDb: Float,
        attackMs: Float,
        releaseMs: Float,
        sampleRateHz: Int
    ): Float {
        val ceiling = if (enabled) dbToLinear(thresholdDb.coerceIn(-12f, 0f)).coerceIn(0.1, 1.0) else 1.0
        val attackCoeff = timeConstantCoeff(attackMs.coerceIn(0.05f, 20f), sampleRateHz)
        val releaseCoeff = timeConstantCoeff(releaseMs.coerceIn(5f, 500f), sampleRateHz)

        var g = currentGain
        var minGain = 1.0
        var clippedPrevented = 0L
        var idx = 0

        for (f in 0 until frameCount) {
            val rawL = stereo[idx]
            val rawR = stereo[idx + 1]
            val xL = if (rawL.isFinite()) rawL.toDouble() else 0.0
            val xR = if (rawR.isFinite()) rawR.toDouble() else 0.0
            val peak = max(abs(xL), abs(xR))

            if (enabled) {
                val targetGain = if (peak > ceiling && peak > 1e-9) ceiling / peak else 1.0
                val coeff = if (targetGain < g) attackCoeff else releaseCoeff
                g = g * coeff + targetGain * (1.0 - coeff)
                // Hard safety clamp on overshoot during rapid transients
                if (peak * g > ceiling && peak > 1e-9) {
                    g = ceiling / peak
                    clippedPrevented++
                }
                if (g < minGain) minGain = g

                val outL = (xL * g).coerceIn(-ceiling, ceiling)
                val outR = (xR * g).coerceIn(-ceiling, ceiling)
                stereo[idx] = outL.toFloat()
                stereo[idx + 1] = outR.toFloat()
            } else {
                // Even when limiter is bypassed, sanitize non-finite values and track digital overs
                if (abs(xL) > 1.0 || abs(xR) > 1.0) clippedPrevented++
                stereo[idx] = xL.coerceIn(-1.0, 1.0).toFloat()
                stereo[idx + 1] = xR.coerceIn(-1.0, 1.0).toFloat()
            }
            idx += 2
        }

        currentGain = if (enabled) g.coerceIn(0.001, 1.0) else 1.0
        val grDb = if (enabled && minGain < 0.9999) -linearToDb(minGain) else 0f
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
