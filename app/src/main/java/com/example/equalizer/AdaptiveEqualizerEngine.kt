package com.example.equalizer

import android.content.Context
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow

class AdaptiveEqualizerEngine private constructor(
    private val context: Context
) {
    companion object {
        @Volatile
        private var instance: AdaptiveEqualizerEngine? = null

        fun getInstance(context: Context): AdaptiveEqualizerEngine {
            return instance ?: synchronized(this) {
                instance ?: AdaptiveEqualizerEngine(context.applicationContext).also { instance = it }
            }
        }
    }

    private val tag = "AdaptiveEqualizerEngine"
    private val prefs = EqualizerPreferences(context)

    private val _settings = MutableStateFlow(prefs.loadSettings())
    val settings: StateFlow<AdaptiveEqualizerSettings> = _settings.asStateFlow()

    @Volatile
    private var activeSampleRate: Int = 48000

    // 15 calibrated Biquad filters for high-precision parametric response modeling
    private val filters: Array<BiquadFilter> = Array(15) { i ->
        val freq = DynamicSoundMapper.ISO_15_FREQUENCIES[i].toFloat()
        val q = EqualizerCalibration.bandQ(i, _settings.value.macroProfile.qFactor)
        BiquadFilter(centerFrequency = freq, gainDb = 0f, qFactor = q, sampleRate = activeSampleRate.toFloat())
    }

    // Reusable scratch buffers for calibrated band computation
    private val calibratedGainsScratch = FloatArray(15)
    private val calibratedQScratch = FloatArray(15)
    private val coeffScratch = DoubleArray(5)
    private val couplingScratch = FloatArray(15 * 7)

    // Pre-calculated logarithmic evaluation frequencies for the response graph (20 Hz to 20,000 Hz)
    val graphFrequencies: FloatArray = run {
        val points = 80
        val minLog = log10(20.0)
        val maxLog = log10(20000.0)
        FloatArray(points) { i ->
            val fraction = i.toDouble() / (points - 1)
            10.0.pow(minLog + fraction * (maxLog - minLog)).toFloat()
        }
    }

    // Live frequency response curve in dB across the graph frequencies
    private val _frequencyResponseCurve = MutableStateFlow(FloatArray(graphFrequencies.size) { 0f })
    val frequencyResponseCurve: StateFlow<FloatArray> = _frequencyResponseCurve.asStateFlow()

    // Hardware Audio Effects attached to current audioSessionId (fallback MediaPlayer path only)
    private var hardwareEqualizer: Equalizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var currentSessionId: Int = 0
    private var externalBypass: Boolean = false
    private val effectLock = Any()
    private var useSoftwareDsp: Boolean = true

    private val _isHardwareEqSupported = MutableStateFlow(true)
    val isHardwareEqSupported: StateFlow<Boolean> = _isHardwareEqSupported.asStateFlow()

    init {
        applySettings(_settings.value, persist = false)
    }

    private fun sanitizeFinite(value: Float, fallback: Float = 0f): Float {
        return if (value.isFinite()) value else fallback
    }

    fun updateSampleRate(sampleRateHz: Int) {
        val clamped = sampleRateHz.coerceIn(8000, 192000)
        if (clamped != activeSampleRate) {
            activeSampleRate = clamped
            applySettings(_settings.value, persist = false)
        }
    }

    fun attachToAudioSession(sessionId: Int, softwareDspHandled: Boolean = false) = synchronized(effectLock) {
        useSoftwareDsp = softwareDspHandled
        if (softwareDspHandled) {
            releaseHardwareEffectsLocked()
            this.currentSessionId = sessionId
            _isHardwareEqSupported.value = true
            return@synchronized
        }
        if (sessionId == 0) return@synchronized
        this.currentSessionId = sessionId
        try {
            releaseHardwareEffectsLocked()

            hardwareEqualizer = Equalizer(0, sessionId).apply {
                enabled = _settings.value.isEnabled && !externalBypass
            }
            _isHardwareEqSupported.value = true

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                try {
                    loudnessEnhancer = LoudnessEnhancer(sessionId).apply {
                        val boostMb = (sanitizeFinite(_settings.value.volumeBoostDb).coerceIn(0f, 10f) * 100f).toInt()
                        setTargetGain(boostMb)
                        enabled = _settings.value.isEnabled && !externalBypass && boostMb > 0
                    }
                } catch (le: Throwable) {
                    loudnessEnhancer = null
                    Log.w(tag, "LoudnessEnhancer unsupported on session $sessionId; keeping Equalizer active: ${le.message}")
                }
            }

            syncToHardware()
        } catch (e: Throwable) {
            releaseHardwareEffectsLocked()
            _isHardwareEqSupported.value = false
            Log.w(tag, "Failed to initialize hardware equalizer: ${e.message}")
        }
    }

    fun setExternalBypass(bypass: Boolean) {
        if (externalBypass == bypass) return
        externalBypass = bypass
        applySettings(_settings.value, persist = false)
    }

    fun releaseHardwareEffects() = synchronized(effectLock) {
        releaseHardwareEffectsLocked()
    }

    private fun releaseHardwareEffectsLocked() {
        try {
            hardwareEqualizer?.release()
        } catch (e: Throwable) {
            Log.w(tag, "Error releasing hardware Equalizer: ${e.message}")
        } finally {
            hardwareEqualizer = null
        }
        try {
            loudnessEnhancer?.release()
        } catch (e: Throwable) {
            Log.w(tag, "Error releasing hardware LoudnessEnhancer: ${e.message}")
        } finally {
            loudnessEnhancer = null
        }
    }

    fun setMasterEnabled(enabled: Boolean) {
        val current = _settings.value
        if (current.isEnabled == enabled) return
        val updated = current.copy(isEnabled = enabled)
        applySettings(updated)
    }

    fun setMode(mode: EqualizerMode) {
        val current = _settings.value
        if (current.mode == mode) return
        val updated = current.copy(mode = mode)
        applySettings(updated)
    }

    fun setDynamicPad(tilt: Float, contour: Float) {
        val current = _settings.value
        val safeTilt = sanitizeFinite(tilt, current.tilt).coerceIn(-1.0f, 1.0f)
        val safeContour = sanitizeFinite(contour, current.contour).coerceIn(-1.0f, 1.0f)
        val clampedTilt = (Math.round(safeTilt * 100f) / 100f)
        val clampedContour = (Math.round(safeContour * 100f) / 100f)
        val updated = current.copy(
            tilt = clampedTilt,
            contour = clampedContour,
            selectedProfileId = "custom"
        )
        applySettings(updated)
    }

    fun setMacroProfile(macroProfile: MacroProfile) {
        val current = _settings.value
        if (current.macroProfile == macroProfile) return
        val updated = current.copy(macroProfile = macroProfile)
        applySettings(updated)
    }

    fun setManualBandGain(index: Int, gainDb: Float) {
        if (index !in 0 until 15) return
        val current = _settings.value
        val safeGain = sanitizeFinite(gainDb, current.manualBands[index]).coerceIn(-12f, 12f)
        val clampedGain = (Math.round(safeGain * 10f) / 10f)
        val updatedBands = current.manualBands.copyOf()
        updatedBands[index] = clampedGain
        val updated = current.copy(
            manualBands = updatedBands,
            selectedProfileId = "custom"
        )
        applySettings(updated)
    }

    fun applyCustomPresetGains(gains: FloatArray, profileId: String, volumeBoostDb: Float? = null) {
        val current = _settings.value
        val sized = FloatArray(15) { i ->
            val raw = gains.getOrNull(i)
            val clean = if (raw != null && raw.isFinite()) raw.coerceIn(-12f, 12f) else 0f
            (Math.round(clean * 10f) / 10f)
        }
        val safeBoost = volumeBoostDb?.takeIf { it.isFinite() }?.coerceIn(0f, 10f) ?: current.volumeBoostDb
        val updated = current.copy(
            mode = EqualizerMode.MANUAL,
            manualBands = sized,
            selectedProfileId = profileId,
            volumeBoostDb = safeBoost
        )
        applySettings(updated)
    }

    /**
     * Studio Bass/Treble shelf macro adjusting sub/bass (25-100Hz) or presence/air (4k-16kHz)
     * with a smooth cosine-like taper that avoids 160-250 Hz mud and 4 kHz sibilance spikes.
     */
    fun applyStudioShelf(isBass: Boolean, levelDb: Float) {
        val current = _settings.value
        val base = current.getEffectiveGains().copyOf()
        val clamped = sanitizeFinite(levelDb, 0f).coerceIn(-12f, 12f)
        fun roundTenth(v: Float): Float = (Math.round(v.coerceIn(-12f, 12f) * 10f) / 10f)

        if (isBass) {
            base[0] = roundTenth(clamped)
            base[1] = roundTenth(clamped * 0.92f)
            base[2] = roundTenth(clamped * 0.68f)
            base[3] = roundTenth(clamped * 0.36f)
        } else {
            base[11] = roundTenth(clamped * 0.32f)
            base[12] = roundTenth(clamped * 0.64f)
            base[13] = roundTenth(clamped * 0.90f)
            base[14] = roundTenth(clamped)
        }
        val updated = current.copy(
            mode = EqualizerMode.MANUAL,
            manualBands = base,
            selectedProfileId = "custom"
        )
        applySettings(updated)
    }

    fun setVolumeBoost(boostDb: Float) {
        val current = _settings.value
        val safeBoost = sanitizeFinite(boostDb, current.volumeBoostDb).coerceIn(0f, 10f)
        val clampedBoost = (Math.round(safeBoost * 10f) / 10f)
        if (current.volumeBoostDb == clampedBoost) return
        val updated = current.copy(volumeBoostDb = clampedBoost)
        applySettings(updated)
    }

    fun selectSoundProfile(profileId: String) {
        val profile = EqualizerPresets.getById(profileId)
        val current = _settings.value
        val effectiveGains = profile.manualGains?.copyOf()
            ?: DynamicSoundMapper.calculateGains(profile.tilt, profile.contour, profile.macroProfile)

        val updated = current.copy(
            tilt = profile.tilt,
            contour = profile.contour,
            macroProfile = profile.macroProfile,
            selectedProfileId = profile.id,
            manualBands = effectiveGains
        )
        applySettings(updated)
    }

    fun resetToNeutral() {
        val updated = AdaptiveEqualizerSettings(
            isEnabled = _settings.value.isEnabled,
            mode = _settings.value.mode,
            tilt = 0f,
            contour = 0f,
            macroProfile = MacroProfile.BROAD,
            selectedProfileId = "balanced",
            manualBands = FloatArray(15) { 0f },
            volumeBoostDb = 0f
        )
        applySettings(updated)
    }

    private fun applySettings(newSettings: AdaptiveEqualizerSettings, persist: Boolean = true) {
        _settings.value = newSettings

        val active = newSettings.isEnabled && !externalBypass
        val effectiveGains = newSettings.getEffectiveGains()
        val sr = activeSampleRate.coerceIn(8000, 192000)

        synchronized(filters) {
            if (active) {
                EqualizerCalibration.calibrateBands(
                    targetGainsDb = effectiveGains,
                    baseQ = newSettings.macroProfile.qFactor,
                    sampleRate = sr,
                    outCalibrated = calibratedGainsScratch,
                    outBandQ = calibratedQScratch,
                    coeffScratch = coeffScratch,
                    couplingScratch = couplingScratch
                )
            } else {
                calibratedGainsScratch.fill(0f)
                for (i in 0 until 15) {
                    calibratedQScratch[i] = EqualizerCalibration.bandQ(i, newSettings.macroProfile.qFactor)
                }
            }

            // Update 15 calibrated biquad filters
            for (i in 0 until 15) {
                filters[i].update(
                    gainDb = calibratedGainsScratch[i],
                    qFactor = calibratedQScratch[i],
                    sampleRate = sr.toFloat()
                )
            }

            // Recalculate combined frequency response curve for live graph rendering
            val response = FloatArray(graphFrequencies.size)
            if (active && calibratedGainsScratch.any { abs(it) >= 0.015f }) {
                for (pt in graphFrequencies.indices) {
                    val f = graphFrequencies[pt]
                    var totalDb = 0f
                    for (b in 0 until 15) {
                        totalDb += filters[b].magnitudeResponseDbAt(f)
                    }
                    response[pt] = totalDb.coerceIn(-18f, 18f)
                }
            }
            _frequencyResponseCurve.value = response
        }

        // Synchronize to platform hardware audio effects (only when fallback MediaPlayer is active)
        syncToHardware()

        if (persist) {
            try {
                // SharedPreferences.Editor.apply() updates memory atomically in exact call order
                // and flushes to disk asynchronously, preventing out-of-order slider races.
                prefs.saveSettings(newSettings)
            } catch (e: Throwable) {
                Log.e(tag, "Failed saving equalizer settings", e)
            }
        }
    }

    private fun syncToHardware() = synchronized(effectLock) {
        if (useSoftwareDsp) return@synchronized
        val settings = _settings.value
        val active = settings.isEnabled && !externalBypass

        // 1. Hardware Equalizer (fallback path): sample the calibrated curve with headroom shifting
        hardwareEqualizer?.let { eq ->
            try {
                eq.enabled = active
                if (active) {
                    val numBands = eq.numberOfBands.toInt()
                    val bandRange = eq.bandLevelRange // e.g. [-1500, 1500] in millibels
                    val minMb = bandRange.getOrNull(0)?.toFloat() ?: -1200f
                    val maxMb = bandRange.getOrNull(1)?.toFloat() ?: 1200f

                    val rawTargets = FloatArray(numBands)
                    var maxPositiveDb = 0f
                    synchronized(filters) {
                        for (bandIdx in 0 until numBands) {
                            val centerFreqHz = eq.getCenterFreq(bandIdx.toShort()) / 1000f
                            var totalDb = 0f
                            for (b in 0 until 15) {
                                totalDb += filters[b].magnitudeResponseDbAt(centerFreqHz)
                            }
                            rawTargets[bandIdx] = totalDb
                            if (totalDb > maxPositiveDb) maxPositiveDb = totalDb
                        }
                    }

                    // Apply gentle headroom shift on hardware EQ when peak boosts exceed safe range
                    val hwPreampShiftDb = if (maxPositiveDb > 0.05f) -(maxPositiveDb * 0.50f) else 0f
                    for (bandIdx in 0 until numBands) {
                        val targetGainDb = (rawTargets[bandIdx] + hwPreampShiftDb).coerceIn(-12f, 12f)
                        val targetGainMb = (targetGainDb * 100f).coerceIn(minMb, maxMb).toInt().toShort()
                        eq.setBandLevel(bandIdx.toShort(), targetGainMb)
                    }
                }
            } catch (e: Throwable) {
                Log.w(tag, "Error setting hardware EQ levels: ${e.message}")
            }
        }

        // 2. Hardware LoudnessEnhancer for Volume Boost (0 dB to +10 dB)
        loudnessEnhancer?.let { le ->
            try {
                val boostMb = (settings.volumeBoostDb * 100f).toInt()
                le.setTargetGain(boostMb)
                le.enabled = active && boostMb > 0
            } catch (e: Throwable) {
                Log.w(tag, "Error setting loudness enhancer boost: ${e.message}")
            }
        }
    }
}
