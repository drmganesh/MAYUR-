package com.example.mayureq.dsp

import com.example.mayureq.model.CompressorConfig
import com.example.mayureq.model.LimiterConfig
import com.example.mayureq.model.MayurEqBounds
import com.example.mayureq.model.MayurEqConfig
import com.example.mayureq.model.MayurEqMode
import com.example.mayureq.model.MayurFilterType
import com.example.mayureq.model.dbToLinear
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Immutable snapshot compiled off the real-time audio thread and handed off lock-free
 * via [AtomicReference] to [AudioProcessingPipeline].
 */
class CompiledDspState(
    val version: Long,
    val enabled: Boolean,
    val mode: MayurEqMode,
    val sampleRateHz: Int,
    val preampLinearGain: Double,
    val toneLowCoeffs: BiquadCoefficients,
    val toneHighCoeffs: BiquadCoefficients,
    val graphicCoeffs: Array<BiquadCoefficients>,
    val graphicActiveCount: Int,
    val parametricCoeffs: Array<BiquadCoefficients>,
    val parametricActiveCount: Int,
    val compressor: CompressorConfig,
    val limiter: LimiterConfig,
    val balance: Float,
    val rampSamples: Int
) {
    companion object {
        fun neutral(sampleRateHz: Int = 48_000): CompiledDspState {
            val unityArray = Array(MayurEqBounds.MAX_BANDS) { BiquadCoefficients.UNITY }
            return CompiledDspState(
                version = 0L,
                enabled = false,
                mode = MayurEqMode.GRAPHIC,
                sampleRateHz = sampleRateHz,
                preampLinearGain = 1.0,
                toneLowCoeffs = BiquadCoefficients.UNITY,
                toneHighCoeffs = BiquadCoefficients.UNITY,
                graphicCoeffs = unityArray,
                graphicActiveCount = 0,
                parametricCoeffs = unityArray,
                parametricActiveCount = 0,
                compressor = CompressorConfig(),
                limiter = LimiterConfig(),
                balance = 0f,
                rampSamples = 64
            )
        }
    }
}

/**
 * Compiles immutable [MayurEqConfig] into [CompiledDspState] strictly outside the audio thread.
 * Uses incremental dirty-stage checks so adjusting a single band or knob never recalculates
 * unrelated filter banks.
 */
class AudioParameterController(
    initialConfig: MayurEqConfig = MayurEqConfig.neutral(),
    initialSampleRateHz: Int = 48_000
) {
    private val compileLock = Any()
    private val versionGen = AtomicLong(0L)

    private var lastConfig: MayurEqConfig = initialConfig.normalized()
    private var lastSampleRateHz: Int = initialSampleRateHz.coerceIn(8_000, 384_000)

    private var cachedToneLow = BiquadCoefficients.UNITY
    private var cachedToneHigh = BiquadCoefficients.UNITY
    private var cachedGraphic = Array(MayurEqBounds.MAX_BANDS) { BiquadCoefficients.UNITY }
    private var cachedGraphicCount = 0
    private var cachedParametric = Array(MayurEqBounds.MAX_BANDS) { BiquadCoefficients.UNITY }
    private var cachedParametricCount = 0

    val activeState = AtomicReference<CompiledDspState>()

    init {
        activeState.set(compileInternal(lastConfig, lastSampleRateHz, forceAll = true))
    }

    fun currentConfig(): MayurEqConfig = synchronized(compileLock) { lastConfig }

    fun currentSampleRateHz(): Int = synchronized(compileLock) { lastSampleRateHz }

    fun updateConfig(config: MayurEqConfig): CompiledDspState = synchronized(compileLock) {
        val safe = config.normalized()
        val compiled = compileInternal(safe, lastSampleRateHz, forceAll = false)
        lastConfig = safe
        activeState.set(compiled)
        compiled
    }

    fun updateSampleRate(sampleRateHz: Int): CompiledDspState = synchronized(compileLock) {
        val safeFs = sampleRateHz.coerceIn(8_000, 384_000)
        if (safeFs == lastSampleRateHz) {
            return activeState.get()
        }
        val compiled = compileInternal(lastConfig, safeFs, forceAll = true)
        lastSampleRateHz = safeFs
        activeState.set(compiled)
        compiled
    }

    private fun compileInternal(
        config: MayurEqConfig,
        fs: Int,
        forceAll: Boolean
    ): CompiledDspState {
        val prev = lastConfig
        val rampSamples = (fs * 0.0025f).toInt().coerceIn(32, 256) // ~2.5 ms click-free ramp

        val toneChanged = forceAll || prev.tone != config.tone || prev.enabled != config.enabled
        if (toneChanged) {
            if (config.enabled && config.tone.enabled) {
                cachedToneLow = FilterCoefficientCalculator.calculate(
                    MayurFilterType.LOW_SHELF, config.tone.bassFreqHz, config.tone.bassGainDb, 0.7071f, fs
                )
                cachedToneHigh = FilterCoefficientCalculator.calculate(
                    MayurFilterType.HIGH_SHELF, config.tone.trebleFreqHz, config.tone.trebleGainDb, 0.7071f, fs
                )
            } else {
                cachedToneLow = BiquadCoefficients.UNITY
                cachedToneHigh = BiquadCoefficients.UNITY
            }
        }

        val graphicChanged = forceAll || prev.graphic != config.graphic || prev.mode != config.mode || prev.enabled != config.enabled
        if (graphicChanged) {
            val next = Array(MayurEqBounds.MAX_BANDS) { BiquadCoefficients.UNITY }
            if (config.enabled && config.mode == MayurEqMode.GRAPHIC) {
                val g = config.graphic
                val freqs = g.bandFrequencies(fs)
                val q = g.computedBandQ()
                val n = freqs.size.coerceAtMost(MayurEqBounds.MAX_BANDS)
                for (i in 0 until n) {
                    next[i] = FilterCoefficientCalculator.calculate(
                        MayurFilterType.PEAKING, freqs[i], g.gainsDb[i], q, fs
                    )
                }
                cachedGraphicCount = n
            } else {
                cachedGraphicCount = 0
            }
            cachedGraphic = next
        }

        val paramChanged = forceAll || prev.parametricBands != config.parametricBands || prev.mode != config.mode || prev.enabled != config.enabled
        if (paramChanged) {
            val next = Array(MayurEqBounds.MAX_BANDS) { BiquadCoefficients.UNITY }
            if (config.enabled && config.mode == MayurEqMode.PARAMETRIC) {
                var activeIdx = 0
                for (band in config.parametricBands) {
                    if (activeIdx >= MayurEqBounds.MAX_BANDS) break
                    if (!band.enabled) continue
                    next[activeIdx++] = FilterCoefficientCalculator.calculate(
                        band.filterType, band.frequencyHz, band.gainDb, band.q, fs
                    )
                }
                cachedParametricCount = activeIdx
            } else {
                cachedParametricCount = 0
            }
            cachedParametric = next
        }

        val preampLinear = if (config.enabled) dbToLinear(config.effectivePreampDb()) else 1.0

        return CompiledDspState(
            version = versionGen.incrementAndGet(),
            enabled = config.enabled,
            mode = config.mode,
            sampleRateHz = fs,
            preampLinearGain = preampLinear,
            toneLowCoeffs = cachedToneLow,
            toneHighCoeffs = cachedToneHigh,
            graphicCoeffs = cachedGraphic,
            graphicActiveCount = cachedGraphicCount,
            parametricCoeffs = cachedParametric,
            parametricActiveCount = cachedParametricCount,
            compressor = config.compressor,
            limiter = config.limiter,
            balance = if (config.enabled) config.balance.balance else 0f,
            rampSamples = rampSamples
        )
    }
}
