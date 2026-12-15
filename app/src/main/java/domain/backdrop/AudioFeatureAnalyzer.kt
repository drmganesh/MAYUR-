package domain.backdrop

import androidx.compose.runtime.Immutable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Snapshot of real-time audio characteristics extracted off the audio thread from MAYUR's
 * existing playback FFT spectrum and PCM waveform streams.
 *
 * Note on onset estimation: [onsetStrength] and [transientIntensity] measure real spectral-flux
 * and amplitude energy rises rather than beat-grid BPM tracking, keeping processing lightweight,
 * responsive, and free of microphone permissions or playback latency.
 */
@Immutable
data class AudioFeatureSnapshot(
    val lowEnergy: Float = 0f,
    val midEnergy: Float = 0f,
    val highEnergy: Float = 0f,
    val overallAmplitude: Float = 0f,
    val transientIntensity: Float = 0f,
    val onsetStrength: Float = 0f,
    val energyDelta: Float = 0f,
    val averageEnergy: Float = 0f,
    val isQuietSection: Boolean = true,
    val isEnergeticSection: Boolean = false,
    val hasLiveSignal: Boolean = false,
    val isPlaying: Boolean = false
) {
    companion object {
        val SILENT = AudioFeatureSnapshot()
    }
}

/**
 * Lightweight, allocation-minimal audio feature extractor for music-synchronized visual backdrops.
 *
 * Consumes MAYUR's existing 32-band FFT spectrum and 64-sample waveform snapshots produced by
 * [com.example.audio.SonoraAudioEngine] on a background dispatcher. Never touches audio callbacks,
 * ExoPlayer/Media3 internals, or device microphone APIs.
 */
class AudioFeatureAnalyzer {

    private var smoothedLow = 0f
    private var smoothedMid = 0f
    private var smoothedHigh = 0f
    private var smoothedOverall = 0f
    private var rollingAverage = 0f
    private var rollingLowBaseline = 0f
    private var previousOverall = 0f
    private var previousLow = 0f
    private var smoothedOnset = 0f
    private var smoothedTransient = 0f

    fun reset() {
        smoothedLow = 0f
        smoothedMid = 0f
        smoothedHigh = 0f
        smoothedOverall = 0f
        rollingAverage = 0f
        rollingLowBaseline = 0f
        previousOverall = 0f
        previousLow = 0f
        smoothedOnset = 0f
        smoothedTransient = 0f
    }

    /**
     * Analyzes one FFT + waveform frame and returns smoothed, bounded feature metrics in `[0f, 1f]`.
     */
    fun analyze(
        fftBands: FloatArray,
        waveform: FloatArray,
        isPlaying: Boolean
    ): AudioFeatureSnapshot {
        if (!isPlaying) {
            // Smooth decay toward calm idle state when paused or stopped
            smoothedLow *= 0.72f
            smoothedMid *= 0.72f
            smoothedHigh *= 0.72f
            smoothedOverall *= 0.72f
            smoothedOnset *= 0.65f
            smoothedTransient *= 0.65f
            if (smoothedOverall < 0.004f) {
                reset()
                return AudioFeatureSnapshot.SILENT
            }
            return AudioFeatureSnapshot(
                lowEnergy = smoothedLow,
                midEnergy = smoothedMid,
                highEnergy = smoothedHigh,
                overallAmplitude = smoothedOverall,
                transientIntensity = smoothedTransient,
                onsetStrength = smoothedOnset,
                energyDelta = 0f,
                averageEnergy = rollingAverage * 0.85f,
                isQuietSection = true,
                isEnergeticSection = false,
                hasLiveSignal = false,
                isPlaying = false
            )
        }

        // 1. Compute band averages from FFT (typically 32 normalized bands in 0..1)
        val bandCount = fftBands.size
        var rawLow = 0f
        var rawMid = 0f
        var rawHigh = 0f

        if (bandCount > 0) {
            val lowEnd = max(1, (bandCount * 0.22f).toInt()).coerceAtMost(bandCount)
            val midEnd = max(lowEnd + 1, (bandCount * 0.62f).toInt()).coerceAtMost(bandCount)

            var lowSum = 0f
            var lowPeak = 0f
            for (i in 0 until lowEnd) {
                val v = fftBands[i].coerceIn(0f, 1.5f)
                lowSum += v
                if (v > lowPeak) lowPeak = v
            }
            rawLow = ((lowSum / lowEnd) * 0.65f + lowPeak * 0.35f).coerceIn(0f, 1f)

            var midSum = 0f
            val midSpan = (midEnd - lowEnd).coerceAtLeast(1)
            for (i in lowEnd until midEnd) {
                midSum += fftBands[i].coerceIn(0f, 1.5f)
            }
            rawMid = (midSum / midSpan).coerceIn(0f, 1f)

            var highSum = 0f
            val highSpan = (bandCount - midEnd).coerceAtLeast(1)
            if (midEnd < bandCount) {
                for (i in midEnd until bandCount) {
                    highSum += fftBands[i].coerceIn(0f, 1.5f)
                }
            }
            rawHigh = (highSum / highSpan).coerceIn(0f, 1f)
        }

        // 2. Compute waveform RMS amplitude (normalized 0..1)
        var waveformRms = 0f
        if (waveform.isNotEmpty()) {
            var sumSq = 0f
            for (i in waveform.indices) {
                val s = waveform[i].coerceIn(-1f, 1f)
                sumSq += s * s
            }
            waveformRms = (sqrt(sumSq / waveform.size) * 1.65f).coerceIn(0f, 1f)
        }

        // Blend spectral energy and waveform RMS for dependable loudness sensing
        val spectralEnergy = (rawLow * 0.44f + rawMid * 0.36f + rawHigh * 0.20f).coerceIn(0f, 1f)
        val rawOverall = max(spectralEnergy, waveformRms * 0.85f).coerceIn(0f, 1f)

        // 3. Asymmetric envelope smoothing (faster attack, smooth musical release)
        smoothedLow = smoothEnvelope(smoothedLow, rawLow, attack = 0.46f, release = 0.18f)
        smoothedMid = smoothEnvelope(smoothedMid, rawMid, attack = 0.38f, release = 0.16f)
        smoothedHigh = smoothEnvelope(smoothedHigh, rawHigh, attack = 0.44f, release = 0.20f)
        smoothedOverall = smoothEnvelope(smoothedOverall, rawOverall, attack = 0.40f, release = 0.16f)

        // 4. Rolling baselines & approximate spectral-flux onset detection
        rollingAverage = rollingAverage * 0.94f + smoothedOverall * 0.06f
        rollingLowBaseline = rollingLowBaseline * 0.90f + smoothedLow * 0.10f

        val energyDelta = (rawOverall - previousOverall).coerceIn(-1f, 1f)
        val lowRise = (rawLow - previousLow).coerceAtLeast(0f)
        val aboveBaseline = (rawLow - rollingLowBaseline * 1.12f).coerceAtLeast(0f)

        val rawTransient = (abs(energyDelta) * 1.4f + (rawHigh - smoothedHigh).coerceAtLeast(0f) * 1.2f)
            .coerceIn(0f, 1f)
        val rawOnset = (lowRise * 2.2f + aboveBaseline * 1.9f + energyDelta.coerceAtLeast(0f) * 1.1f)
            .coerceIn(0f, 1f)

        smoothedTransient = smoothEnvelope(smoothedTransient, rawTransient, attack = 0.58f, release = 0.22f)
        smoothedOnset = smoothEnvelope(smoothedOnset, rawOnset, attack = 0.65f, release = 0.20f)

        previousOverall = rawOverall
        previousLow = rawLow

        val hasLive = smoothedOverall > 0.015f || smoothedLow > 0.015f || smoothedMid > 0.015f
        val isQuiet = smoothedOverall < 0.16f && smoothedOnset < 0.18f
        val isEnergetic = smoothedOverall > 0.46f || smoothedOnset > 0.40f || smoothedLow > 0.55f

        return AudioFeatureSnapshot(
            lowEnergy = smoothedLow.coerceIn(0f, 1f),
            midEnergy = smoothedMid.coerceIn(0f, 1f),
            highEnergy = smoothedHigh.coerceIn(0f, 1f),
            overallAmplitude = smoothedOverall.coerceIn(0f, 1f),
            transientIntensity = smoothedTransient.coerceIn(0f, 1f),
            onsetStrength = smoothedOnset.coerceIn(0f, 1f),
            energyDelta = energyDelta,
            averageEnergy = rollingAverage.coerceIn(0f, 1f),
            isQuietSection = isQuiet,
            isEnergeticSection = isEnergetic,
            hasLiveSignal = hasLive,
            isPlaying = true
        )
    }

    private fun smoothEnvelope(current: Float, target: Float, attack: Float, release: Float): Float {
        val alpha = if (target > current) attack else release
        return current + (target - current) * alpha
    }
}
