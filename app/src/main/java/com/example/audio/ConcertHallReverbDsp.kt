package com.example.audio

import com.example.model.HallSpatialConfig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow

/**
 * Dedicated Concert Hall acoustic reverberation DSP engine for MAYUR Audio Studio ("Hall" mode).
 *
 * Architecture (zero heap allocations on the audio thread):
 * 1. Input conditioning: 2nd-order cascaded 185 Hz high-pass filter (-12 dB/oct) excludes sub-bass
 *    from entering the reverb tank (preserving crisp kick & bass weight without low-end mud),
 *    followed by a gentle 9.5 kHz air smoother.
 * 2. Adjustable Pre-Delay (0..80 ms, default 24 ms): cleanly separates upfront dry lead vocals and
 *    transients from the concert hall onset.
 * 3. Concert Hall Early Reflections Network: 8 lateral & ceiling acoustic taps scaled smoothly by
 *    [HallSpatialConfig.hallSize] with warm plaster/wood wall low-pass filtering (5.2 kHz).
 * 4. 4-Channel Orthogonal Hadamard Feedback Delay Network (FDN):
 *    - Coprime delay lengths (~35.2, 44.9, 54.8, 65.8 ms at default hallSize, scaled 0.65x..1.35x)
 *    - Energy-preserving 4x4 normalized Hadamard mixing matrix (`0.5 * H4`)
 *    - Exact physics-based RT60 loop gains: `g_i = 10^(-3 * T_i / RT60)` clamped `<= 0.962`
 *    - Per-line 1-pole high-frequency air/wall absorption filter controlled by [HallSpatialConfig.damping]
 * 5. Headphone binaural return crossfeed: subtle damped stereo crossfeed blends the hall tail
 *    naturally outside the listener's head on headphones.
 */
internal class ConcertHallReverbDsp {

    companion object {
        private const val TWO_PI = 2.0 * PI

        // 32768 samples = >170 ms even at 192 kHz (supports 80 ms pre-delay + 48 ms ER cleanly)
        private const val PRE_ER_BUF_SIZE = 32768
        private const val PRE_ER_BUF_MASK = PRE_ER_BUF_SIZE - 1

        // 32768 per FDN line = >170 ms at 192 kHz (supports ~90 ms scaled hall lines at 192 kHz)
        private const val FDN_BUF_SIZE = 32768
        private const val FDN_BUF_MASK = FDN_BUF_SIZE - 1

        // Base prime delay times in seconds (coprime ratios at 44.1 kHz: ~35.2, 44.9, 54.8, 65.8 ms)
        private val FDN_BASE_SEC = doubleArrayOf(0.035215, 0.044875, 0.054807, 0.065828)

        // Concert hall lateral & ceiling early reflection times in seconds (after pre-delay)
        private val ER_TAP_SEC_L = doubleArrayOf(0.0112, 0.0178, 0.0234, 0.0311)
        private val ER_TAP_SEC_R = doubleArrayOf(0.0137, 0.0199, 0.0268, 0.0356)
        private val ER_GAINS = doubleArrayOf(0.42, 0.31, 0.23, 0.17)
    }

    // Input conditioning states (2nd-order cascaded 185 Hz HPF + 9.5 kHz gentle air LPF)
    private var inHpStateL = 0.0
    private var inHpStateR = 0.0
    private var inHpState2L = 0.0
    private var inHpState2R = 0.0
    private var inLpStateL = 0.0
    private var inLpStateR = 0.0

    // Pre-delay + Early Reflections ring buffers
    private val preErBufL = FloatArray(PRE_ER_BUF_SIZE)
    private val preErBufR = FloatArray(PRE_ER_BUF_SIZE)
    private var preErWriteIdx = 0

    // 4-channel Hadamard FDN delay buffers & per-line damping filter states
    private val fdnBuf = Array(4) { FloatArray(FDN_BUF_SIZE) }
    private val fdnWriteIdx = IntArray(4)
    private val fdnDampLp = DoubleArray(4)
    private val fdnReadDelays = DoubleArray(4)
    private val fdnTempOut = DoubleArray(4)

    // Early-reflection damping filter states
    private var erLpL = 0.0
    private var erLpR = 0.0

    // Headphone hall return crossfeed filter states
    private var returnCfLpL = 0.0
    private var returnCfLpR = 0.0

    // Smoothed live parameters (zero clicks when dragging Hall knobs)
    private var smoothedPreDelaySamples = 1058.0
    private var smoothedHallSize = 0.62
    private var smoothedDecaySec = 1.85
    private var smoothedDamping = 0.48
    private var smoothedMix = 0.34
    private var configuredSr = 44100
    private var initialized = false

    // Sample-rate dependent constants cached on configureSampleRate
    private var inHpAlpha = 0.026
    private var inLpAlpha = 0.72
    private var erLpAlpha = 0.55
    private var returnCfAlpha = 0.14
    private var paramAlpha = 0.001

    // Output registers (avoids Pair/FloatArray allocation per sample)
    var outWetL: Double = 0.0
        private set
    var outWetR: Double = 0.0
        private set

    init {
        configureSampleRate(44100)
    }

    fun configureSampleRate(sampleRate: Int) {
        val sr = sampleRate.coerceIn(8000, 192000)
        configuredSr = sr
        val srD = sr.toDouble()
        inHpAlpha = (1.0 - exp(-TWO_PI * 185.0 / srD)).coerceIn(0.002, 0.45)
        inLpAlpha = (1.0 - exp(-TWO_PI * 9500.0 / srD)).coerceIn(0.15, 0.96)
        erLpAlpha = (1.0 - exp(-TWO_PI * 5200.0 / srD)).coerceIn(0.08, 0.92)
        returnCfAlpha = (1.0 - exp(-TWO_PI * 1100.0 / srD)).coerceIn(0.01, 0.55)
        paramAlpha = (1.0 - exp(-1.0 / (0.025 * srD))).coerceIn(0.0001, 0.05)

        val sizeScale = 0.65 + 0.70 * smoothedHallSize
        for (i in 0 until 4) {
            fdnReadDelays[i] = (FDN_BASE_SEC[i] * sizeScale * srD).coerceIn(64.0, (FDN_BUF_MASK - 16).toDouble())
        }
        smoothedPreDelaySamples = (0.024 * srD).coerceIn(1.0, (PRE_ER_BUF_MASK - 4096).toDouble())
    }

    fun reset() {
        inHpStateL = 0.0; inHpStateR = 0.0
        inHpState2L = 0.0; inHpState2R = 0.0
        inLpStateL = 0.0; inLpStateR = 0.0
        preErBufL.fill(0f)
        preErBufR.fill(0f)
        preErWriteIdx = 0
        for (i in 0 until 4) {
            fdnBuf[i].fill(0f)
            fdnWriteIdx[i] = 0
            fdnDampLp[i] = 0.0
        }
        erLpL = 0.0; erLpR = 0.0
        returnCfLpL = 0.0; returnCfLpR = 0.0
        initialized = false
    }

    fun snapParameters(config: HallSpatialConfig) {
        val safe = config.sanitized()
        val srD = configuredSr.toDouble()
        smoothedHallSize = safe.hallSize.toDouble()
        smoothedDecaySec = safe.decayTimeSec.toDouble()
        smoothedDamping = safe.damping.toDouble()
        smoothedMix = safe.reverbMix.toDouble()
        smoothedPreDelaySamples = (safe.preDelayMs.toDouble() * 0.001 * srD)
            .coerceIn(1.0, (PRE_ER_BUF_MASK - 8192).toDouble())
        val sizeScale = 0.65 + 0.70 * smoothedHallSize
        for (i in 0 until 4) {
            fdnReadDelays[i] = (FDN_BASE_SEC[i] * sizeScale * srD).coerceIn(64.0, (FDN_BUF_MASK - 16).toDouble())
        }
        initialized = true
    }

    /**
     * Processes one stereo sample pair through the concert hall model.
     * Dry + hall wet blend is written into [outWetL] and [outWetR].
     */
    fun processSample(
        inL: Double,
        inR: Double,
        config: HallSpatialConfig
    ) {
        if (!initialized) snapParameters(config)

        val srD = configuredSr.toDouble()
        val targetHallSize = config.hallSize.toDouble().coerceIn(0.0, 1.0)
        val targetDecaySec = config.decayTimeSec.toDouble()
            .coerceIn(HallSpatialConfig.MIN_DECAY_SEC.toDouble(), HallSpatialConfig.MAX_DECAY_SEC.toDouble())
        val targetDamping = config.damping.toDouble().coerceIn(0.0, 1.0)
        val targetMix = config.reverbMix.toDouble().coerceIn(0.0, HallSpatialConfig.MAX_REVERB_MIX.toDouble())
        val maxPreDelaySamples = (PRE_ER_BUF_MASK - (0.065 * srD).toInt().coerceAtLeast(1024)).coerceAtLeast(64).toDouble()
        val targetPreDelaySamples = (config.preDelayMs.toDouble().coerceIn(0.0, 80.0) * 0.001 * srD)
            .coerceIn(1.0, maxPreDelaySamples)

        // Smooth per-sample parameter updates (slew-limited pre-delay & FDN line scaling)
        smoothedHallSize += paramAlpha * (targetHallSize - smoothedHallSize)
        smoothedDecaySec += paramAlpha * (targetDecaySec - smoothedDecaySec)
        smoothedDamping += paramAlpha * (targetDamping - smoothedDamping)
        smoothedMix += paramAlpha * (targetMix - smoothedMix)
        val preStep = ((targetPreDelaySamples - smoothedPreDelaySamples) * paramAlpha).coerceIn(-0.45, 0.45)
        smoothedPreDelaySamples = (smoothedPreDelaySamples + preStep).coerceIn(1.0, maxPreDelaySamples)

        // 1. Input conditioning for reverb send: 2nd-order cascaded 185 Hz HPF (-12 dB/oct) + 9.5 kHz air smoothing
        inHpStateL += inHpAlpha * (inL - inHpStateL)
        inHpStateR += inHpAlpha * (inR - inHpStateR)
        if (abs(inHpStateL) < 1e-20) inHpStateL = 0.0
        if (abs(inHpStateR) < 1e-20) inHpStateR = 0.0
        val hp1L = inL - inHpStateL
        val hp1R = inR - inHpStateR

        inHpState2L += inHpAlpha * (hp1L - inHpState2L)
        inHpState2R += inHpAlpha * (hp1R - inHpState2R)
        if (abs(inHpState2L) < 1e-20) inHpState2L = 0.0
        if (abs(inHpState2R) < 1e-20) inHpState2R = 0.0
        val hpL = hp1L - inHpState2L
        val hpR = hp1R - inHpState2R

        inLpStateL += inLpAlpha * (hpL - inLpStateL)
        inLpStateR += inLpAlpha * (hpR - inLpStateR)
        if (abs(inLpStateL) < 1e-20) inLpStateL = 0.0
        if (abs(inLpStateR) < 1e-20) inLpStateR = 0.0

        // Write conditioned stereo audio into pre-delay / early-reflection ring buffer
        preErBufL[preErWriteIdx] = inLpStateL.toFloat()
        preErBufR[preErWriteIdx] = inLpStateR.toFloat()

        // 2. Read pre-delayed stereo onset (cleanly separates dry vocals from hall onset)
        val preL = readLinear(preErBufL, preErWriteIdx, smoothedPreDelaySamples, PRE_ER_BUF_MASK)
        val preR = readLinear(preErBufR, preErWriteIdx, smoothedPreDelaySamples, PRE_ER_BUF_MASK)

        // 3. Concert Hall Early Reflections Network (8 lateral + ceiling taps scaled by hallSize)
        val erScale = 0.65 + 0.60 * smoothedHallSize
        var erSumL = 0.0
        var erSumR = 0.0
        for (t in 0 until 4) {
            val tapDelayL = (smoothedPreDelaySamples + ER_TAP_SEC_L[t] * erScale * srD)
                .coerceIn(2.0, (PRE_ER_BUF_MASK - 4).toDouble())
            val tapDelayR = (smoothedPreDelaySamples + ER_TAP_SEC_R[t] * erScale * srD)
                .coerceIn(2.0, (PRE_ER_BUF_MASK - 4).toDouble())
            val g = ER_GAINS[t]
            // Alternate same-side and cross-wall lateral reflections for realistic hall envelopment
            if (t % 2 == 0) {
                erSumL += g * readLinear(preErBufL, preErWriteIdx, tapDelayL, PRE_ER_BUF_MASK)
                erSumR += g * readLinear(preErBufR, preErWriteIdx, tapDelayR, PRE_ER_BUF_MASK)
            } else {
                erSumL += g * readLinear(preErBufR, preErWriteIdx, tapDelayL, PRE_ER_BUF_MASK)
                erSumR += g * readLinear(preErBufL, preErWriteIdx, tapDelayR, PRE_ER_BUF_MASK)
            }
        }
        preErWriteIdx = (preErWriteIdx + 1) and PRE_ER_BUF_MASK

        // Warm low-pass on early reflections (natural wooden/plaster concert hall walls)
        erLpL += erLpAlpha * (erSumL - erLpL)
        erLpR += erLpAlpha * (erSumR - erLpR)
        if (abs(erLpL) < 1e-20) erLpL = 0.0
        if (abs(erLpR) < 1e-20) erLpR = 0.0

        // 4. 4-Channel Orthogonal Hadamard FDN with physics-based RT60 & per-line HF damping
        val sizeScale = 0.65 + 0.70 * smoothedHallSize
        // High-frequency damping cutoff: 8500 Hz (bright, damping=0) -> 1350 Hz (warm damped hall, damping=1)
        val dampCutoffHz = 8500.0 * (1350.0 / 8500.0).pow(smoothedDamping)
        val fdnDampAlpha = (1.0 - exp(-TWO_PI * dampCutoffHz / srD)).coerceIn(0.02, 0.94)
        val safeRt60 = smoothedDecaySec.coerceIn(0.5, 5.0)
        val maxFdnDelay = (FDN_BUF_MASK - 16).toDouble()

        for (i in 0 until 4) {
            val targetDelay = (FDN_BASE_SEC[i] * sizeScale * srD).coerceIn(64.0, maxFdnDelay)
            val dStep = ((targetDelay - fdnReadDelays[i]) * paramAlpha).coerceIn(-0.35, 0.35)
            val curDelay = (fdnReadDelays[i] + dStep).coerceIn(64.0, maxFdnDelay)
            fdnReadDelays[i] = curDelay

            val delayed = readLinear(fdnBuf[i], fdnWriteIdx[i], curDelay, FDN_BUF_MASK)
            // Per-line 1-pole low-pass air/wall absorption filter
            var lp = fdnDampLp[i] + fdnDampAlpha * (delayed - fdnDampLp[i])
            if (abs(lp) < 1e-20 || !lp.isFinite()) lp = 0.0
            fdnDampLp[i] = lp

            // Exact RT60 loop gain: g_i = 10^(-3 * T_i / RT60), strictly clamped < 0.965 for stability
            val lineSec = curDelay / srD
            val gLine = 10.0.pow(-3.0 * lineSec / safeRt60).coerceIn(0.15, 0.962)
            fdnTempOut[i] = lp * gLine
        }

        // Normalized 4x4 Hadamard orthogonal mixing matrix (energy-preserving: ||H*x|| == ||x||)
        val y0 = fdnTempOut[0]
        val y1 = fdnTempOut[1]
        val y2 = fdnTempOut[2]
        val y3 = fdnTempOut[3]

        val m0 = 0.5 * (y0 + y1 + y2 + y3)
        val m1 = 0.5 * (y0 - y1 + y2 - y3)
        val m2 = 0.5 * (y0 + y1 - y2 - y3)
        val m3 = 0.5 * (y0 - y1 - y2 + y3)

        // Stereo injection from pre-delayed signal + early-reflection scatter into orthogonal FDN
        val injL = 0.55 * preL + 0.25 * erLpL
        val injR = 0.55 * preR + 0.25 * erLpR
        val injMid = 0.5 * (injL + injR)
        val injSide = 0.5 * (injL - injR)

        writeFdn(0, m0 + 0.52 * injL + 0.18 * injMid)
        writeFdn(1, m1 + 0.52 * injR + 0.18 * injMid)
        writeFdn(2, m2 + 0.48 * injL - 0.22 * injSide)
        writeFdn(3, m3 + 0.48 * injR + 0.22 * injSide)

        // Decorrelated stereo FDN taps
        val lateL = 0.44 * (y0 + 0.72 * y2 - 0.34 * y1)
        val lateR = 0.44 * (y1 + 0.72 * y3 - 0.34 * y0)

        // Combine early reflections + late hall tail
        val hallRawL = 0.52 * erLpL + 0.68 * lateL
        val hallRawR = 0.52 * erLpR + 0.68 * lateR

        // 5. Subtle headphone binaural return crossfeed (externalizes hall outside head)
        returnCfLpL += returnCfAlpha * (hallRawR - returnCfLpL)
        returnCfLpR += returnCfAlpha * (hallRawL - returnCfLpR)
        if (abs(returnCfLpL) < 1e-20) returnCfLpL = 0.0
        if (abs(returnCfLpR) < 1e-20) returnCfLpR = 0.0

        val wetL = 0.88 * hallRawL + 0.14 * returnCfLpL
        val wetR = 0.88 * hallRawR + 0.14 * returnCfLpR

        // Preserve dry presence & center vocal clarity with balanced wet return
        val dryGain = (1.0 - 0.22 * smoothedMix).coerceIn(0.80, 1.0)
        val wetGain = (smoothedMix * 1.15).coerceIn(0.0, 0.82)

        outWetL = inL * dryGain + wetL * wetGain
        outWetR = inR * dryGain + wetR * wetGain
    }

    private fun writeFdn(lineIndex: Int, value: Double) {
        val idx = fdnWriteIdx[lineIndex]
        val clamped = if (value.isFinite()) value.coerceIn(-4.0, 4.0).toFloat() else 0f
        fdnBuf[lineIndex][idx] = clamped
        fdnWriteIdx[lineIndex] = (idx + 1) and FDN_BUF_MASK
    }

    private fun readLinear(
        buf: FloatArray,
        writeIdx: Int,
        delaySamples: Double,
        mask: Int
    ): Double {
        val intPart = delaySamples.toInt()
        val frac = delaySamples - intPart
        val s0 = buf[(writeIdx - intPart) and mask].toDouble()
        val s1 = buf[(writeIdx - intPart - 1) and mask].toDouble()
        val out = s0 + frac * (s1 - s0)
        return if (out.isFinite()) out else 0.0
    }
}
