package com.example.mayureq.dsp

import kotlin.math.abs
import kotlin.math.max

/**
 * Modular, lock-free, zero-allocation real-time stereo DSP processing pipeline.
 *
 * Processing order:
 *   Input -> Preamp (manual + auto-headroom)
 *         -> Bass/Treble Shelves -> Graphic EQ -> Parametric EQ
 *         -> Compressor -> Stereo Balance -> Limiter -> Output
 *
 * Safe to invoke directly inside high-priority audio callbacks (zero locks, zero heap
 * allocations, zero file/database/network access).
 */
class AudioProcessingPipeline(
    private val parameterController: AudioParameterController,
    private val performanceMonitor: AudioPerformanceMonitor
) {
    private val preampProcessor = PreampProcessor()
    private val toneProcessor = BassTrebleToneProcessor()
    private val graphicEqProcessor = GraphicEQProcessor()
    private val parametricEqProcessor = ParametricEQProcessor()
    private val compressorProcessor = CompressorProcessor()
    private val balanceProcessor = StereoBalanceProcessor()
    private val limiterProcessor = LimiterProcessor()

    private var lastConfiguredSampleRate = -1

    @Volatile
    var lastProcessedDspVersion: Long = -1L
        private set

    /**
     * Processes interleaved stereo Float32 frames in-place:
     * `[L0, R0, L1, R1, ...]` with length >= `frameCount * 2`.
     */
    fun processStereoFloatInPlace(stereo: FloatArray, frameCount: Int, sampleRateHz: Int) {
        if (frameCount <= 0 || stereo.size < frameCount * 2) return
        val startNs = System.nanoTime()

        val state = parameterController.activeState.get()
        val fs = sampleRateHz.coerceIn(8_000, 384_000)

        if (fs != lastConfiguredSampleRate) {
            lastConfiguredSampleRate = fs
            preampProcessor.configureSampleRate(fs)
            balanceProcessor.configureSampleRate(fs)
        }

        // Compute input peak cleanly (zero allocations)
        var inPeak = 0f
        val sampleCount = frameCount * 2
        for (i in 0 until sampleCount) {
            val v = stereo[i]
            if (v.isFinite()) {
                val a = abs(v)
                if (a > inPeak) inPeak = a
            }
        }

        var compGrDb = 0f
        var limGrDb = 0f
        var clippedPrevented = 0L

        if (state.enabled) {
            // 1. Preamp (manual + auto-headroom)
            preampProcessor.processInPlace(stereo, frameCount, state.preampLinearGain)

            // 2. Bass & Treble Shelf Tone Controls
            toneProcessor.processInPlace(
                stereo = stereo,
                frameCount = frameCount,
                lowCoeffs = state.toneLowCoeffs,
                highCoeffs = state.toneHighCoeffs,
                rampSamples = state.rampSamples
            )

            // 3. Graphic EQ Bank (active in GRAPHIC mode; smoothly returns to unity otherwise)
            graphicEqProcessor.processInPlace(
                stereo = stereo,
                frameCount = frameCount,
                coeffs = state.graphicCoeffs,
                activeCount = state.graphicActiveCount,
                rampSamples = state.rampSamples
            )

            // 4. Parametric EQ Bank (active in PARAMETRIC mode; smoothly returns to unity otherwise)
            parametricEqProcessor.processInPlace(
                stereo = stereo,
                frameCount = frameCount,
                coeffs = state.parametricCoeffs,
                activeCount = state.parametricActiveCount,
                rampSamples = state.rampSamples
            )

            // 5. Dynamic Range Compressor
            val comp = state.compressor
            compGrDb = compressorProcessor.processInPlace(
                stereo = stereo,
                frameCount = frameCount,
                enabled = comp.enabled,
                thresholdDb = comp.thresholdDb,
                ratio = comp.ratio,
                attackMs = comp.attackMs,
                releaseMs = comp.releaseMs,
                makeupGainDb = comp.makeupGainDb,
                kneeDb = comp.kneeDb,
                sampleRateHz = fs
            )

            // 6. Stereo Balance
            balanceProcessor.processInPlace(stereo, frameCount, state.balance)

            // 7. Peak Limiter & Output Sanitizer
            val lim = state.limiter
            limGrDb = limiterProcessor.processInPlace(
                stereo = stereo,
                frameCount = frameCount,
                enabled = lim.enabled,
                thresholdDb = lim.thresholdDb,
                attackMs = lim.attackMs,
                releaseMs = lim.releaseMs,
                sampleRateHz = fs
            )
            clippedPrevented = limiterProcessor.clippedSamplesPreventedInLastBlock
        } else {
            // Clean unity bypass: ensure filters settle smoothly to avoid clicks on disable/enable
            preampProcessor.processInPlace(stereo, frameCount, 1.0)
            toneProcessor.processInPlace(
                stereo, frameCount, BiquadCoefficients.UNITY, BiquadCoefficients.UNITY, state.rampSamples
            )
            graphicEqProcessor.processInPlace(
                stereo, frameCount, state.graphicCoeffs, 0, state.rampSamples
            )
            parametricEqProcessor.processInPlace(
                stereo, frameCount, state.parametricCoeffs, 0, state.rampSamples
            )
            balanceProcessor.processInPlace(stereo, frameCount, 0f)
            compressorProcessor.reset()

            // Still guard against non-finite samples during bypass
            for (i in 0 until sampleCount) {
                val s = stereo[i]
                if (!s.isFinite()) {
                    stereo[i] = 0f
                } else if (s > 1f) {
                    stereo[i] = 1f
                    clippedPrevented++
                } else if (s < -1f) {
                    stereo[i] = -1f
                    clippedPrevented++
                }
            }
        }

        lastProcessedDspVersion = state.version

        // Compute output peak
        var outPeak = 0f
        for (i in 0 until sampleCount) {
            val a = abs(stereo[i])
            if (a > outPeak) outPeak = a
        }

        performanceMonitor.recordBlock(
            frameCount = frameCount,
            inputPeakLinear = inPeak,
            outputPeakLinear = outPeak,
            compressorGrDb = compGrDb,
            limiterGrDb = limGrDb,
            clippedPrevented = clippedPrevented,
            elapsedNs = max(0L, System.nanoTime() - startNs)
        )
    }

    /** Clears filter and envelope histories on track discontinuity/seek without dropping config. */
    fun flushState() {
        toneProcessor.reset()
        graphicEqProcessor.reset()
        parametricEqProcessor.reset()
        compressorProcessor.reset()
        limiterProcessor.reset()
    }
}
