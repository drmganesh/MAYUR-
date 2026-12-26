package com.example.mayureq.dsp

import com.example.mayureq.model.AudioPerformanceSnapshot
import com.example.mayureq.model.AudioSessionSnapshot
import com.example.mayureq.model.MayurEqConfig
import com.example.mayureq.model.MayurEqPreset
import com.example.mayureq.model.MayurEqPresets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Top-level independent MAYUR audio-processing facade uniting:
 * - [AudioParameterController] (off-thread dirty-stage coefficient compilation)
 * - [AudioProcessingPipeline] (zero-allocation lock-free real-time stereo DSP)
 * - [AudioSessionManager] (session ID, sample rate, channel count, output route)
 * - [AudioPerformanceMonitor] (lock-free peak/GR/latency/clip telemetry)
 *
 * Completely independent of UI, MediaPlayer, legacy Equalizer, and removed Tunex code.
 */
class MayurAudioEngine(
    initialConfig: MayurEqConfig = MayurEqConfig.neutral(),
    initialSampleRateHz: Int = 48_000
) {
    val parameterController = AudioParameterController(initialConfig.normalized(), initialSampleRateHz)
    val performanceMonitor = AudioPerformanceMonitor()
    val pipeline = AudioProcessingPipeline(parameterController, performanceMonitor)
    val sessionManager = AudioSessionManager()

    private val _config = MutableStateFlow(initialConfig.normalized())
    val config: StateFlow<MayurEqConfig> = _config.asStateFlow()

    val session: StateFlow<AudioSessionSnapshot> = sessionManager.session

    private val _customPresets = MutableStateFlow<List<MayurEqPreset>>(emptyList())
    val customPresets: StateFlow<List<MayurEqPreset>> = _customPresets.asStateFlow()

    fun allPresets(): List<MayurEqPreset> = MayurEqPresets.builtInPresets() + _customPresets.value

    fun updateConfig(newConfig: MayurEqConfig) {
        val safe = newConfig.normalized()
        _config.value = safe
        parameterController.updateConfig(safe)
        performanceMonitor.recordParameterUpdate()
    }

    fun updateConfig(transform: (MayurEqConfig) -> MayurEqConfig) {
        updateConfig(transform(_config.value))
    }

    fun setCustomPresets(presets: List<MayurEqPreset>) {
        _customPresets.value = presets.filter { !it.isBuiltIn }
    }

    fun resetToNeutral() {
        updateConfig(MayurEqConfig.neutral())
    }

    fun onStreamFormatChanged(sampleRateHz: Int, channelCount: Int = 2) {
        val safeFs = sampleRateHz.coerceIn(8_000, 384_000)
        parameterController.updateSampleRate(safeFs)
        sessionManager.updateSampleRate(safeFs, channelCount)
    }

    fun onSessionChanged(sessionId: Int, backend: String, sampleRateHz: Int? = null, channelCount: Int? = null) {
        if (sampleRateHz != null) {
            parameterController.updateSampleRate(sampleRateHz)
        }
        sessionManager.updateSession(sessionId, backend, sampleRateHz, channelCount)
    }

    fun onOutputRouteChanged(routeName: String) {
        sessionManager.updateOutputRoute(routeName)
    }

    fun onTrackDiscontinuity() {
        pipeline.flushState()
    }

    fun performanceSnapshot(): AudioPerformanceSnapshot = performanceMonitor.snapshot()

    /** Computes exact mathematical frequency-response curve matching the active DSP coefficients. */
    fun computeResponseCurveDb(
        frequenciesHz: DoubleArray,
        includePreamp: Boolean = false
    ): FloatArray {
        val fs = sessionManager.session.value.sampleRateHz
        return FilterCoefficientCalculator.computeCompositeResponseDb(
            config = _config.value,
            sampleRateHz = fs,
            frequenciesHz = frequenciesHz,
            includePreamp = includePreamp
        )
    }
}
