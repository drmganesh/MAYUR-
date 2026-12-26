package com.example.mayureq.dsp

import android.os.Build
import com.example.mayureq.model.AudioSessionSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Tracks active audio sessions, sample rate, channel count, output route, and API-level
 * processing capabilities cleanly across Android 8.0 (API 26) and newer.
 *
 * Core EQ/Dynamics run inside MAYUR's own float pipeline so Android 9's DynamicsProcessing
 * is reported strictly for informational diagnostics and is never a hard requirement.
 */
class AudioSessionManager {
    private val platformDynamicsAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

    private val _session = MutableStateFlow(
        AudioSessionSnapshot(
            apiLevel = Build.VERSION.SDK_INT,
            platformDynamicsProcessingAvailable = platformDynamicsAvailable
        )
    )
    val session: StateFlow<AudioSessionSnapshot> = _session.asStateFlow()

    fun updateSession(
        sessionId: Int,
        backend: String,
        sampleRateHz: Int? = null,
        channelCount: Int? = null,
        isFloatPipeline: Boolean = true
    ) {
        _session.update { prev ->
            prev.copy(
                activeSessionId = sessionId,
                activeBackend = backend,
                sampleRateHz = sampleRateHz?.coerceIn(8_000, 384_000) ?: prev.sampleRateHz,
                channelCount = channelCount?.coerceIn(1, 8) ?: prev.channelCount,
                isFloatPipelineActive = isFloatPipeline
            )
        }
    }

    fun updateSampleRate(sampleRateHz: Int, channelCount: Int = 2) {
        val safeFs = sampleRateHz.coerceIn(8_000, 384_000)
        val safeCh = channelCount.coerceIn(1, 8)
        _session.update { prev ->
            if (prev.sampleRateHz == safeFs && prev.channelCount == safeCh) prev
            else prev.copy(sampleRateHz = safeFs, channelCount = safeCh)
        }
    }

    fun updateOutputRoute(routeName: String) {
        _session.update { prev ->
            if (prev.outputRouteName == routeName) prev else prev.copy(outputRouteName = routeName)
        }
    }

    fun onSessionCleared() {
        _session.update { prev ->
            prev.copy(activeSessionId = 0, activeBackend = "Idle")
        }
    }
}
