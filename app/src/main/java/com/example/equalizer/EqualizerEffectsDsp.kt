package com.example.equalizer

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Allocation-free real-time 3-band spectral & loudness analyzer powering MAYUR's Dynamic EQ mode.
 *
 * Measures incoming PCM energy across Low (< 200 Hz), Mid (200 Hz – 3 kHz), and High (> 3 kHz)
 * plus broadband RMS loudness, computing smooth, strictly bounded 10-band adaptive offsets
 * (±3.5 dB max) with slow attack/release ballistics so playback remains natural and pump-free.
 */
class DynamicEqAnalyzer {
    private var lp200State = 0.0
    private var lp3000State = 0.0
    private var envLowSq = 0.0
    private var envMidSq = 0.0
    private var envHighSq = 0.0
    private var envBroadSq = 0.0

    private val smoothedOffsets = FloatArray(EqualizerCalibration.BAND_COUNT)
    private val publishedOffsets = FloatArray(EqualizerCalibration.BAND_COUNT)

    private val lowWeights = floatArrayOf(1.00f, 0.90f, 0.55f, 0.15f, 0f, 0f, 0f, 0f, 0f, 0f)
    private val midWeights = floatArrayOf(0f, 0f, 0.15f, 0.55f, 0.90f, 1.00f, 0.75f, 0.25f, 0f, 0f)
    private val highWeights = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0.25f, 0.70f, 0.95f, 1.00f)

    fun reset() {
        lp200State = 0.0
        lp3000State = 0.0
        envLowSq = 0.0
        envMidSq = 0.0
        envHighSq = 0.0
        envBroadSq = 0.0
        smoothedOffsets.fill(0f)
        publishedOffsets.fill(0f)
    }

    fun copyOffsets(out: FloatArray) {
        val n = minOf(out.size, EqualizerCalibration.BAND_COUNT)
        for (i in 0 until n) out[i] = publishedOffsets[i]
    }

    fun analyzeBlock(
        buffer: FloatArray,
        frameCount: Int,
        sampleRate: Int,
        active: Boolean,
        outOffsets: FloatArray
    ) {
        val sr = sampleRate.coerceIn(8000, 192000).toDouble()
        val releaseBlockAlpha = (1.0 - exp(-frameCount.toDouble() / (0.35 * sr))).toFloat().coerceIn(0.01f, 0.35f)

        if (!active || frameCount <= 0) {
            val disableAlpha = (1.0 - exp(-frameCount.toDouble() / (0.08 * sr))).toFloat().coerceIn(0.10f, 0.70f)
            for (i in 0 until EqualizerCalibration.BAND_COUNT) {
                smoothedOffsets[i] *= (1f - disableAlpha)
                if (abs(smoothedOffsets[i]) < 0.01f) smoothedOffsets[i] = 0f
                publishedOffsets[i] = smoothedOffsets[i]
                outOffsets[i] = smoothedOffsets[i]
            }
            return
        }

        val a200 = 1.0 - exp(-2.0 * PI * 200.0 / sr)
        val a3000 = 1.0 - exp(-2.0 * PI * 3000.0 / sr)
        val envAttack = 1.0 - exp(-1.0 / (0.12 * sr))
        val envRelease = 1.0 - exp(-1.0 / (0.45 * sr))

        for (f in 0 until frameCount) {
            val mono = 0.5 * (buffer[f * 2].toDouble() + buffer[f * 2 + 1].toDouble())
            lp200State += a200 * (mono - lp200State)
            lp3000State += a3000 * (mono - lp3000State)
            if (abs(lp200State) < 1e-20) lp200State = 0.0
            if (abs(lp3000State) < 1e-20) lp3000State = 0.0

            val low = lp200State
            val mid = lp3000State - lp200State
            val high = mono - lp3000State

            val lSq = low * low
            val mSq = mid * mid
            val hSq = high * high
            val bSq = mono * mono

            envLowSq += (if (lSq > envLowSq) envAttack else envRelease) * (lSq - envLowSq)
            envMidSq += (if (mSq > envMidSq) envAttack else envRelease) * (mSq - envMidSq)
            envHighSq += (if (hSq > envHighSq) envAttack else envRelease) * (hSq - envHighSq)
            envBroadSq += (if (bSq > envBroadSq) envAttack else envRelease) * (bSq - envBroadSq)
        }

        val broadRms = sqrt(envBroadSq).coerceAtLeast(1e-6)
        val broadDb = (20.0 * log10(broadRms)).toFloat().coerceIn(-96f, 0f)

        if (broadDb < -60f) {
            for (i in 0 until EqualizerCalibration.BAND_COUNT) {
                smoothedOffsets[i] *= (1f - releaseBlockAlpha)
                if (abs(smoothedOffsets[i]) < 0.01f) smoothedOffsets[i] = 0f
                publishedOffsets[i] = smoothedOffsets[i]
                outOffsets[i] = smoothedOffsets[i]
            }
            return
        }

        val lowDb = (10.0 * log10(envLowSq.coerceAtLeast(1e-12))).toFloat()
        val midDb = (10.0 * log10(envMidSq.coerceAtLeast(1e-12))).toFloat()
        val highDb = (10.0 * log10(envHighSq.coerceAtLeast(1e-12))).toFloat()
        val avgBandDb = (lowDb + midDb + highDb) / 3f

        // 1. Loudness-aware Fletcher-Munson contour: gentle low & air lift at low levels
        val quietFactor = ((-14f - broadDb) / 26f).coerceIn(0f, 1f)
        val loudnessLow = quietFactor * 2.2f
        val loudnessMid = -quietFactor * 0.4f
        val loudnessHigh = quietFactor * 1.4f

        // 2. Bounded spectral balance stabilizer
        val specLow = ((avgBandDb - lowDb) * 0.14f).coerceIn(-1.8f, 2.0f)
        val specMid = ((avgBandDb - midDb) * 0.08f).coerceIn(-1.2f, 1.2f)
        val specHigh = ((avgBandDb - highDb) * 0.14f).coerceIn(-1.8f, 1.8f)

        val lowDelta = (loudnessLow + specLow).coerceIn(-2.5f, 3.5f)
        val midDelta = (loudnessMid + specMid).coerceIn(-1.8f, 1.8f)
        val highDelta = (loudnessHigh + specHigh).coerceIn(-2.5f, 3.0f)

        val smoothAlpha = (1.0 - exp(-frameCount.toDouble() / (0.28 * sr))).toFloat().coerceIn(0.02f, 0.35f)
        for (i in 0 until EqualizerCalibration.BAND_COUNT) {
            val target = (lowDelta * lowWeights[i] + midDelta * midWeights[i] + highDelta * highWeights[i])
                .coerceIn(-3.5f, 3.5f)
            smoothedOffsets[i] += smoothAlpha * (target - smoothedOffsets[i])
            if (!smoothedOffsets[i].isFinite()) smoothedOffsets[i] = 0f
            publishedOffsets[i] = smoothedOffsets[i]
            outOffsets[i] = smoothedOffsets[i]
        }
    }
}

/**
 * Allocation-free Feed-Forward Stereo Compressor with 2nd-order High-Pass Sidechain Detector.
 *
 * - Attack (`0.5 .. 200 ms`), Release (`20 .. 1000 ms`), Ratio (`1:1 .. 20:1`),
 *   Sidechain HPF Detection Frequency (`20 Hz .. 5000 Hz`), Threshold (`-48 .. 0 dB`),
 *   Makeup Gain (`0 .. +24 dB`), soft 3 dB knee, stereo-linked gain reduction, and live GR readout.
 */
class StereoCompressorDsp {
    private var scB0 = 1.0; private var scB1 = 0.0; private var scB2 = 0.0
    private var scA1 = 0.0; private var scA2 = 0.0
    private var scZ1L = 0.0; private var scZ2L = 0.0
    private var scZ1R = 0.0; private var scZ2R = 0.0
    private var scActive = false
    private var cachedScFreqHz = -1f
    private var cachedSr = -1
    private val coeffScratch = DoubleArray(5)

    private var envDb = -96.0
    private var smoothedWet = 0f
    private var smoothedMakeupLinear = 1f

    @Volatile
    var currentGainReductionDb: Float = 0f
        private set

    fun reset() {
        scZ1L = 0.0; scZ2L = 0.0; scZ1R = 0.0; scZ2R = 0.0
        envDb = -96.0
        currentGainReductionDb = 0f
    }

    fun initialize(enabled: Boolean, makeupDb: Float) {
        smoothedWet = if (enabled) 1f else 0f
        val safeMakeup = if (makeupDb.isFinite()) makeupDb.coerceIn(0f, 24f) else 0f
        smoothedMakeupLinear = 10.0.pow(safeMakeup.toDouble() / 20.0).toFloat()
        envDb = -96.0
        currentGainReductionDb = 0f
    }

    fun processBlock(
        buffer: FloatArray,
        frameCount: Int,
        sampleRate: Int,
        enabled: Boolean,
        attackMs: Float,
        releaseMs: Float,
        ratio: Float,
        thresholdDb: Float,
        makeupGainDb: Float,
        sidechainFreqHz: Float,
        fadeMs: Float
    ) {
        val sr = sampleRate.coerceIn(8000, 192000)
        val targetWet = if (enabled) 1f else 0f
        if (!enabled && smoothedWet < 0.0005f) {
            smoothedWet = 0f
            currentGainReductionDb = 0f
            return
        }

        val safeScHz = if (sidechainFreqHz.isFinite()) sidechainFreqHz.coerceIn(20f, 5000f) else 120f
        if (cachedSr != sr || abs(cachedScFreqHz - safeScHz) > 0.5f) {
            cachedSr = sr
            cachedScFreqHz = safeScHz
            if (safeScHz <= 21f) {
                scActive = false
            } else {
                scActive = BiquadFilter.computeHighPassCoefficients(
                    cutoffFrequencyHz = safeScHz.toDouble(),
                    qFactor = 0.707,
                    sampleRateHz = sr.toDouble(),
                    outCoeffs = coeffScratch,
                    offset = 0
                )
                scB0 = coeffScratch[0]; scB1 = coeffScratch[1]; scB2 = coeffScratch[2]
                scA1 = coeffScratch[3]; scA2 = coeffScratch[4]
            }
        }

        val safeAttackSec = (if (attackMs.isFinite()) attackMs.coerceIn(0.5f, 200f) else 15f) / 1000.0
        val safeReleaseSec = (if (releaseMs.isFinite()) releaseMs.coerceIn(20f, 1000f) else 150f) / 1000.0
        val safeRatio = if (ratio.isFinite()) ratio.coerceIn(1.0f, 20.0f).toDouble() else 4.0
        val safeThresh = if (thresholdDb.isFinite()) thresholdDb.coerceIn(-48f, 0f).toDouble() else -18.0
        val safeMakeupDb = if (makeupGainDb.isFinite()) makeupGainDb.coerceIn(0f, 24f).toDouble() else 0.0
        val targetMakeupLin = 10.0.pow(safeMakeupDb / 20.0).toFloat()

        val attackCoeff = (1.0 - exp(-1.0 / (safeAttackSec * sr.toDouble()))).coerceIn(0.0001, 0.99)
        val releaseCoeff = (1.0 - exp(-1.0 / (safeReleaseSec * sr.toDouble()))).coerceIn(0.00001, 0.5)
        val wetAlpha = (1.0 - exp(-1.0 / ((fadeMs.coerceIn(10f, 1000f) / 1000.0) * sr.toDouble()))).toFloat().coerceIn(0.00005f, 0.25f)
        val makeupAlpha = (1.0 - exp(-1.0 / (0.015 * sr.toDouble()))).toFloat().coerceIn(0.0002f, 0.25f)

        val kneeHalf = 1.5
        val invRatioSlope = 1.0 - (1.0 / safeRatio)
        var peakGrDb = 0.0

        for (f in 0 until frameCount) {
            smoothedWet += wetAlpha * (targetWet - smoothedWet)
            smoothedMakeupLinear += makeupAlpha * (targetMakeupLin - smoothedMakeupLinear)
            val lIdx = f * 2
            val rIdx = lIdx + 1
            val inL = buffer[lIdx].toDouble()
            val inR = buffer[rIdx].toDouble()

            val detL: Double
            val detR: Double
            if (scActive) {
                val yL = scB0 * inL + scZ1L
                val n1L = scB1 * inL - scA1 * yL + scZ2L
                val n2L = scB2 * inL - scA2 * yL
                scZ1L = if (n1L.isFinite() && abs(n1L) >= 1e-20) n1L else 0.0
                scZ2L = if (n2L.isFinite() && abs(n2L) >= 1e-20) n2L else 0.0
                detL = if (yL.isFinite()) yL else inL

                val yR = scB0 * inR + scZ1R
                val n1R = scB1 * inR - scA1 * yR + scZ2R
                val n2R = scB2 * inR - scA2 * yR
                scZ1R = if (n1R.isFinite() && abs(n1R) >= 1e-20) n1R else 0.0
                scZ2R = if (n2R.isFinite() && abs(n2R) >= 1e-20) n2R else 0.0
                detR = if (yR.isFinite()) yR else inR
            } else {
                detL = inL
                detR = inR
            }

            val detPeak = max(abs(detL), abs(detR)).coerceAtLeast(1e-5)
            val detDb = 20.0 * log10(detPeak)
            val coeff = if (detDb > envDb) attackCoeff else releaseCoeff
            envDb += coeff * (detDb - envDb)

            val overDb = envDb - safeThresh
            val grDb = when {
                safeRatio <= 1.001 -> 0.0
                overDb <= -kneeHalf -> 0.0
                overDb < kneeHalf -> {
                    val x = overDb + kneeHalf
                    invRatioSlope * (x * x) / (4.0 * kneeHalf)
                }
                else -> invRatioSlope * overDb
            }.coerceIn(0.0, 48.0)

            if (grDb > peakGrDb) peakGrDb = grDb

            val compLinear = exp(-grDb * (ln(10.0) / 20.0)) * smoothedMakeupLinear.toDouble()
            val wet = smoothedWet.toDouble()
            val finalGain = 1.0 + wet * (compLinear - 1.0)
            buffer[lIdx] = (inL * finalGain).toFloat()
            buffer[rIdx] = (inR * finalGain).toFloat()
        }

        currentGainReductionDb = if (enabled) peakGrDb.toFloat() else 0f
    }
}

/**
 * Allocation-free Master Filter & Damping stage supporting LPF, HPF, and BPF with Q resonance,
 * resonance/HF damping, and smooth click-free wet crossfading.
 */
class MasterFilterDsp {
    private var b0 = 1.0; private var b1 = 0.0; private var b2 = 0.0
    private var a1 = 0.0; private var a2 = 0.0
    private var z1L = 0.0; private var z2L = 0.0
    private var z1R = 0.0; private var z2R = 0.0

    // Gentle HF damping 1-pole LPF stage coupled to damping parameter
    private var dampStateL = 0.0
    private var dampStateR = 0.0

    private var smoothedWet = 0f
    private var smoothedCutoff = 12000f
    private var smoothedQ = 0.71f
    private var smoothedDamping = 0.25f
    private var activeType = EqFilterType.LOW_PASS
    private var filterActive = false
    private val coeffScratch = DoubleArray(5)

    fun reset() {
        z1L = 0.0; z2L = 0.0; z1R = 0.0; z2R = 0.0
        dampStateL = 0.0; dampStateR = 0.0
    }

    fun initialize(
        enabled: Boolean,
        type: EqFilterType,
        cutoffHz: Float,
        q: Float,
        damping: Float,
        sampleRate: Int
    ) {
        smoothedWet = if (enabled) 1f else 0f
        activeType = type
        smoothedCutoff = if (cutoffHz.isFinite()) cutoffHz.coerceIn(20f, 20000f) else 12000f
        smoothedQ = if (q.isFinite()) q.coerceIn(0.5f, 8.0f) else 0.71f
        smoothedDamping = if (damping.isFinite()) damping.coerceIn(0f, 1f) else 0.25f
        recomputeCoeffs(sampleRate)
    }

    private fun recomputeCoeffs(sampleRate: Int) {
        val sr = sampleRate.coerceIn(8000, 192000).toDouble()
        // Damping smoothly tames excessive resonant overshoot at high Q without collapsing low Q
        val excessQ = (smoothedQ - 0.707f).coerceAtLeast(0f)
        val dampedQ = (0.707f + excessQ * (1f - smoothedDamping * 0.82f)).coerceIn(0.45f, 8.0f).toDouble()
        val fc = smoothedCutoff.toDouble().coerceIn(20.0, sr * 0.45)

        filterActive = when (activeType) {
            EqFilterType.LOW_PASS -> BiquadFilter.computeLowPassCoefficients(fc, dampedQ, sr, coeffScratch, 0)
            EqFilterType.HIGH_PASS -> BiquadFilter.computeHighPassCoefficients(fc, dampedQ, sr, coeffScratch, 0)
            EqFilterType.BAND_PASS -> BiquadFilter.computeBandPassCoefficients(fc, dampedQ, sr, coeffScratch, 0)
        }
        b0 = coeffScratch[0]; b1 = coeffScratch[1]; b2 = coeffScratch[2]
        a1 = coeffScratch[3]; a2 = coeffScratch[4]
    }

    fun processBlock(
        buffer: FloatArray,
        frameCount: Int,
        sampleRate: Int,
        enabled: Boolean,
        type: EqFilterType,
        cutoffHz: Float,
        resonanceQ: Float,
        damping: Float,
        fadeMs: Float
    ) {
        val targetWet = if (enabled) 1f else 0f
        if (!enabled && smoothedWet < 0.0005f) {
            smoothedWet = 0f
            return
        }

        val sr = sampleRate.coerceIn(8000, 192000)
        val safeCutoff = if (cutoffHz.isFinite()) cutoffHz.coerceIn(20f, 20000f) else 12000f
        val safeQ = if (resonanceQ.isFinite()) resonanceQ.coerceIn(0.5f, 8.0f) else 0.71f
        val safeDamp = if (damping.isFinite()) damping.coerceIn(0f, 1f) else 0.25f

        if (activeType != type) {
            activeType = type
            z1L = 0.0; z2L = 0.0; z1R = 0.0; z2R = 0.0
            recomputeCoeffs(sr)
        }

        val wetAlpha = (1.0 - exp(-1.0 / ((fadeMs.coerceIn(10f, 1000f) / 1000.0) * sr.toDouble()))).toFloat().coerceIn(0.00005f, 0.25f)
        val paramStep = 32
        var blockStart = 0
        while (blockStart < frameCount) {
            val blockEnd = minOf(frameCount, blockStart + paramStep)
            val subFrames = blockEnd - blockStart
            val pAlpha = (1.0 - exp(-subFrames.toDouble() / (0.018 * sr.toDouble()))).toFloat().coerceIn(0.02f, 0.65f)

            val prevFc = smoothedCutoff
            val prevQ = smoothedQ
            val prevDamp = smoothedDamping
            smoothedCutoff += pAlpha * (safeCutoff - smoothedCutoff)
            smoothedQ += pAlpha * (safeQ - smoothedQ)
            smoothedDamping += pAlpha * (safeDamp - smoothedDamping)

            if (abs(smoothedCutoff - prevFc) > 0.5f ||
                abs(smoothedQ - prevQ) > 0.005f ||
                abs(smoothedDamping - prevDamp) > 0.005f ||
                !filterActive
            ) {
                recomputeCoeffs(sr)
            }

            // Gentle HF damping shelf cutoff: 18 kHz (damping=0) down to 4.5 kHz (damping=1)
            val hfDampCutoff = 18000.0 * exp(-smoothedDamping.toDouble() * 1.38)
            val hfAlpha = (1.0 - exp(-2.0 * PI * hfDampCutoff / sr.toDouble())).coerceIn(0.05, 1.0)
            val applyHfDamp = smoothedDamping > 0.03f && activeType != EqFilterType.HIGH_PASS

            for (f in blockStart until blockEnd) {
                smoothedWet += wetAlpha * (targetWet - smoothedWet)
                val lIdx = f * 2
                val rIdx = lIdx + 1
                val dryL = buffer[lIdx].toDouble()
                val dryR = buffer[rIdx].toDouble()

                var wetL = dryL
                var wetR = dryR
                if (filterActive) {
                    val yL = b0 * dryL + z1L
                    val n1L = b1 * dryL - a1 * yL + z2L
                    val n2L = b2 * dryL - a2 * yL
                    if (yL.isFinite() && n1L.isFinite() && n2L.isFinite()) {
                        z1L = if (abs(n1L) < 1e-20) 0.0 else n1L
                        z2L = if (abs(n2L) < 1e-20) 0.0 else n2L
                        wetL = yL
                    } else {
                        z1L = 0.0; z2L = 0.0
                    }

                    val yR = b0 * dryR + z1R
                    val n1R = b1 * dryR - a1 * yR + z2R
                    val n2R = b2 * dryR - a2 * yR
                    if (yR.isFinite() && n1R.isFinite() && n2R.isFinite()) {
                        z1R = if (abs(n1R) < 1e-20) 0.0 else n1R
                        z2R = if (abs(n2R) < 1e-20) 0.0 else n2R
                        wetR = yR
                    } else {
                        z1R = 0.0; z2R = 0.0
                    }
                }

                if (applyHfDamp) {
                    dampStateL += hfAlpha * (wetL - dampStateL)
                    dampStateR += hfAlpha * (wetR - dampStateR)
                    if (abs(dampStateL) < 1e-20) dampStateL = 0.0
                    if (abs(dampStateR) < 1e-20) dampStateR = 0.0
                    val blend = (smoothedDamping * 0.55).coerceIn(0.0, 0.55)
                    wetL = wetL + blend * (dampStateL - wetL)
                    wetR = wetR + blend * (dampStateR - wetR)
                }

                val w = smoothedWet.toDouble()
                buffer[lIdx] = (dryL + w * (wetL - dryL)).toFloat()
                buffer[rIdx] = (dryR + w * (wetR - dryR)).toFloat()
            }
            blockStart = blockEnd
        }
    }
}

/**
 * Allocation-free Schroeder/Freeverb-inspired Acoustic Reverb & Phase-Safe Stereo Expansion DSP.
 *
 * Features:
 * - Pre-Delay ring buffer (`0..120 ms`) with Pre-Delay Mix (`0..100%`)
 * - 4 parallel damped comb filters + 2 series allpass diffusers per channel (decorrelated stereo lengths)
 * - Room Size (`0..1`), Damping (`0..1`), Reverb Mix (`0..100%`)
 * - Phase-safe Mid/Side Stereo Expansion (`0..100%`) with 120 Hz bass-mono preservation so sub-bass stays tight
 */
class SchroederReverbSpatialDsp {

    private val preDelayMaxSamples = 24000 // > 120 ms even at 192 kHz
    private val preDelayBufL = FloatArray(preDelayMaxSamples)
    private val preDelayBufR = FloatArray(preDelayMaxSamples)
    private var preDelayWrite = 0

    // Base comb & allpass delay lengths at 44.1 kHz (prime/coprime ratios, stereo-spread by +23 samples on R)
    private val combBaseL = intArrayOf(1116, 1188, 1277, 1356)
    private val combBaseR = intArrayOf(1139, 1211, 1300, 1379)
    private val apBaseL = intArrayOf(556, 441)
    private val apBaseR = intArrayOf(579, 464)

    private var configuredSr = 44100
    private var combL = Array(4) { i -> FloatArray(combBaseL[i]) }
    private var combR = Array(4) { i -> FloatArray(combBaseR[i]) }
    private val combIdxL = IntArray(4)
    private val combIdxR = IntArray(4)
    private val combLpL = FloatArray(4)
    private val combLpR = FloatArray(4)

    private var apL = Array(2) { i -> FloatArray(apBaseL[i]) }
    private var apR = Array(2) { i -> FloatArray(apBaseR[i]) }
    private val apIdxL = IntArray(2)
    private val apIdxR = IntArray(2)

    // 120 Hz 2nd-order Linkwitz-Riley (Q=0.5) crossover for phase-coherent bass-mono M/S stereo expansion
    // LR2 property: LP(s) - HP(s) has exact unity magnitude across all frequencies with zero phase notch.
    private val lrLpCoeffs = DoubleArray(5)
    private val lrHpCoeffs = DoubleArray(5)
    private var lrLpZ1 = 0.0
    private var lrLpZ2 = 0.0
    private var lrHpZ1 = 0.0
    private var lrHpZ2 = 0.0

    private var smoothedWet = 0f
    private var smoothedRoomSize = 0.45f
    private var smoothedPreDelayMix = 0.25f
    private var smoothedReverbMix = 0.22f
    private var smoothedDamping = 0.42f
    private var smoothedExpansion = 0f

    init {
        recomputeCrossover(44100)
    }

    private fun recomputeCrossover(sampleRate: Int) {
        val sr = sampleRate.coerceIn(8000, 192000).toDouble()
        BiquadFilter.computeLowPassCoefficients(120.0, 0.5, sr, lrLpCoeffs, 0)
        BiquadFilter.computeHighPassCoefficients(120.0, 0.5, sr, lrHpCoeffs, 0)
    }

    fun configureSampleRate(sampleRate: Int) {
        val sr = sampleRate.coerceIn(8000, 192000)
        if (sr == configuredSr) return
        configuredSr = sr
        val scale = sr.toDouble() / 44100.0
        combL = Array(4) { i -> FloatArray((combBaseL[i] * scale).toInt().coerceAtLeast(32)) }
        combR = Array(4) { i -> FloatArray((combBaseR[i] * scale).toInt().coerceAtLeast(32)) }
        apL = Array(2) { i -> FloatArray((apBaseL[i] * scale).toInt().coerceAtLeast(16)) }
        apR = Array(2) { i -> FloatArray((apBaseR[i] * scale).toInt().coerceAtLeast(16)) }
        recomputeCrossover(sr)
        reset()
    }

    fun reset() {
        preDelayBufL.fill(0f)
        preDelayBufR.fill(0f)
        preDelayWrite = 0
        for (i in 0 until 4) {
            combL[i].fill(0f)
            combR[i].fill(0f)
            combIdxL[i] = 0
            combIdxR[i] = 0
            combLpL[i] = 0f
            combLpR[i] = 0f
        }
        for (i in 0 until 2) {
            apL[i].fill(0f)
            apR[i].fill(0f)
            apIdxL[i] = 0
            apIdxR[i] = 0
        }
        lrLpZ1 = 0.0
        lrLpZ2 = 0.0
        lrHpZ1 = 0.0
        lrHpZ2 = 0.0
    }

    fun initialize(
        enabled: Boolean,
        roomSize: Float,
        preDelayMixPct: Float,
        reverbMixPct: Float,
        damping: Float,
        stereoExpansionPct: Float
    ) {
        smoothedWet = if (enabled) 1f else 0f
        smoothedRoomSize = roomSize.coerceIn(0f, 1f)
        smoothedPreDelayMix = (preDelayMixPct / 100f).coerceIn(0f, 1f)
        smoothedReverbMix = (reverbMixPct / 100f).coerceIn(0f, 1f)
        smoothedDamping = damping.coerceIn(0f, 1f)
        smoothedExpansion = (stereoExpansionPct / 100f).coerceIn(0f, 1f)
    }

    fun processBlock(
        buffer: FloatArray,
        frameCount: Int,
        sampleRate: Int,
        enabled: Boolean,
        roomSize: Float,
        preDelayMs: Float,
        preDelayMixPct: Float,
        reverbMixPct: Float,
        damping: Float,
        stereoExpansionPct: Float,
        fadeMs: Float
    ) {
        val targetWet = if (enabled) 1f else 0f
        if (!enabled && smoothedWet < 0.0005f) {
            smoothedWet = 0f
            return
        }

        val sr = sampleRate.coerceIn(8000, 192000)
        if (sr != configuredSr) configureSampleRate(sr)

        val targetRoom = if (roomSize.isFinite()) roomSize.coerceIn(0f, 1f) else 0.45f
        val safePreDelayMs = if (preDelayMs.isFinite()) preDelayMs.coerceIn(0f, 120f) else 18f
        val preDelaySamples = ((safePreDelayMs / 1000.0) * sr.toDouble()).toInt().coerceIn(0, preDelayMaxSamples - 2)
        val targetPreMix = if (preDelayMixPct.isFinite()) (preDelayMixPct / 100f).coerceIn(0f, 1f) else 0.25f
        val targetRevMix = if (reverbMixPct.isFinite()) (reverbMixPct / 100f).coerceIn(0f, 1f) else 0.22f
        val targetDamp = if (damping.isFinite()) damping.coerceIn(0f, 1f) else 0.42f
        val targetExp = if (stereoExpansionPct.isFinite()) (stereoExpansionPct / 100f).coerceIn(0f, 1f) else 0f

        val wetAlpha = (1.0 - exp(-1.0 / ((fadeMs.coerceIn(10f, 1000f) / 1000.0) * sr.toDouble()))).toFloat().coerceIn(0.00005f, 0.25f)
        val paramAlpha = (1.0 - exp(-1.0 / (0.020 * sr.toDouble()))).toFloat().coerceIn(0.0002f, 0.25f)
        val lpB0 = lrLpCoeffs[0]; val lpB1 = lrLpCoeffs[1]; val lpB2 = lrLpCoeffs[2]
        val lpA1 = lrLpCoeffs[3]; val lpA2 = lrLpCoeffs[4]
        val hpB0 = lrHpCoeffs[0]; val hpB1 = lrHpCoeffs[1]; val hpB2 = lrHpCoeffs[2]
        val hpA1 = lrHpCoeffs[3]; val hpA2 = lrHpCoeffs[4]

        for (f in 0 until frameCount) {
            smoothedWet += wetAlpha * (targetWet - smoothedWet)
            smoothedRoomSize += paramAlpha * (targetRoom - smoothedRoomSize)
            smoothedPreDelayMix += paramAlpha * (targetPreMix - smoothedPreDelayMix)
            smoothedReverbMix += paramAlpha * (targetRevMix - smoothedReverbMix)
            smoothedDamping += paramAlpha * (targetDamp - smoothedDamping)
            smoothedExpansion += paramAlpha * (targetExp - smoothedExpansion)

            val lIdx = f * 2
            val rIdx = lIdx + 1
            val inL = buffer[lIdx]
            val inR = buffer[rIdx]

            // 1. Pre-delay ring buffer
            preDelayBufL[preDelayWrite] = inL
            preDelayBufR[preDelayWrite] = inR
            var readIdx = preDelayWrite - preDelaySamples
            if (readIdx < 0) readIdx += preDelayMaxSamples
            val delayedL = preDelayBufL[readIdx]
            val delayedR = preDelayBufR[readIdx]
            preDelayWrite++
            if (preDelayWrite >= preDelayMaxSamples) preDelayWrite = 0

            // 2. Reverb tank (4 parallel damped combs + 2 series allpasses per channel)
            val feedback = (0.58f + smoothedRoomSize * 0.30f).coerceIn(0.55f, 0.89f)
            val damp1 = (smoothedDamping * 0.72f).coerceIn(0.02f, 0.76f)
            val damp2 = 1f - damp1

            val tankInL = delayedL * 0.22f
            val tankInR = delayedR * 0.22f

            var sumL = 0f
            var sumR = 0f
            for (c in 0 until 4) {
                val cBufL = combL[c]
                val idxL = combIdxL[c]
                val outL = cBufL[idxL]
                var lpL = outL * damp2 + combLpL[c] * damp1
                if (abs(lpL) < 1e-18f) lpL = 0f
                combLpL[c] = lpL
                cBufL[idxL] = tankInL + lpL * feedback
                combIdxL[c] = if (idxL + 1 >= cBufL.size) 0 else idxL + 1
                sumL += outL

                val cBufR = combR[c]
                val idxR = combIdxR[c]
                val outR = cBufR[idxR]
                var lpR = outR * damp2 + combLpR[c] * damp1
                if (abs(lpR) < 1e-18f) lpR = 0f
                combLpR[c] = lpR
                cBufR[idxR] = tankInR + lpR * feedback
                combIdxR[c] = if (idxR + 1 >= cBufR.size) 0 else idxR + 1
                sumR += outR
            }

            var diffL = sumL
            var diffR = sumR
            for (a in 0 until 2) {
                val aBufL = apL[a]
                val idxL = apIdxL[a]
                val bufOutL = aBufL[idxL]
                val apOutL = -diffL + bufOutL
                aBufL[idxL] = diffL + bufOutL * 0.5f
                apIdxL[a] = if (idxL + 1 >= aBufL.size) 0 else idxL + 1
                diffL = apOutL

                val aBufR = apR[a]
                val idxR = apIdxR[a]
                val bufOutR = aBufR[idxR]
                val apOutR = -diffR + bufOutR
                aBufR[idxR] = diffR + bufOutR * 0.5f
                apIdxR[a] = if (idxR + 1 >= aBufR.size) 0 else idxR + 1
                diffR = apOutR
            }

            // Combine dry, early pre-delay reflection, and diffused reverb tail
            val revMix = smoothedReverbMix
            val earlyGain = smoothedPreDelayMix * 0.25f * if (preDelaySamples > 0) 1f else 0f
            val dryGain = 1f - revMix * 0.35f
            var outL = inL * dryGain + delayedL * earlyGain + diffL * revMix * 0.65f
            var outR = inR * dryGain + delayedR * earlyGain + diffR * revMix * 0.65f

            // 3. Phase-safe Mid/Side Stereo Expansion with 2nd-order Linkwitz-Riley <120 Hz bass-mono preservation
            if (smoothedExpansion > 0.005f) {
                val mid = 0.5 * (outL.toDouble() + outR.toDouble())
                val side = 0.5 * (outL.toDouble() - outR.toDouble())

                // 2nd-order Linkwitz-Riley LP(side)
                val lowSideRaw = lpB0 * side + lrLpZ1
                val lpN1 = lpB1 * side - lpA1 * lowSideRaw + lrLpZ2
                val lpN2 = lpB2 * side - lpA2 * lowSideRaw
                lrLpZ1 = if (lpN1.isFinite() && abs(lpN1) >= 1e-20) lpN1 else 0.0
                lrLpZ2 = if (lpN2.isFinite() && abs(lpN2) >= 1e-20) lpN2 else 0.0

                // 2nd-order Linkwitz-Riley HP(side), inverted polarity so LP - HP sums in-phase (allpass)
                val highSideRaw = -(hpB0 * side + lrHpZ1)
                val hpN1 = hpB1 * side - hpA1 * (-highSideRaw) + lrHpZ2
                val hpN2 = hpB2 * side - hpA2 * (-highSideRaw)
                lrHpZ1 = if (hpN1.isFinite() && abs(hpN1) >= 1e-20) hpN1 else 0.0
                lrHpZ2 = if (hpN2.isFinite() && abs(hpN2) >= 1e-20) hpN2 else 0.0

                val expAmt = smoothedExpansion.toDouble()
                val lowSide = lowSideRaw * (1.0 - expAmt * 0.80)
                val highSide = highSideRaw * (1.0 + expAmt * 0.95)
                val newSide = lowSide + highSide

                outL = (mid + newSide).toFloat()
                outR = (mid - newSide).toFloat()
            }

            val w = smoothedWet
            buffer[lIdx] = inL + w * (outL - inL)
            buffer[rIdx] = inR + w * (outR - inR)
        }
    }
}
