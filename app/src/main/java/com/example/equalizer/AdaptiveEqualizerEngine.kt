package com.example.equalizer

import android.content.Context
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.util.Log
import com.example.equalizer.autoeq.AutoEqCatalog
import com.example.equalizer.autoeq.AutoEqCatalogRepository
import com.example.equalizer.autoeq.AutoEqFilter
import com.example.equalizer.autoeq.AutoEqProfile
import com.example.equalizer.autoeq.AutoEqState
import com.example.equalizer.autoeq.AutoEqTargetCurve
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
            val appContext = context.applicationContext
            val existing = instance
            if (existing != null && existing.context === appContext) {
                return existing
            }
            return synchronized(this) {
                val current = instance
                if (current != null && current.context === appContext) {
                    current
                } else {
                    AdaptiveEqualizerEngine(appContext).also { instance = it }
                }
            }
        }
    }

    private val tag = "AdaptiveEqualizerEngine"
    private val prefs = EqualizerPreferences(context)
    val autoEqRepository: AutoEqCatalogRepository = AutoEqCatalogRepository(context)

    private val _settings = MutableStateFlow(prefs.loadSettings())
    val settings: StateFlow<AdaptiveEqualizerSettings> = _settings.asStateFlow()

    private val _autoEqState = MutableStateFlow(AutoEqState())
    val autoEqState: StateFlow<AutoEqState> = _autoEqState.asStateFlow()

    // Live DSP telemetry pushed from SonoraDspProcessor via SonoraAudioEngine
    private val _dynamicBandOffsets = MutableStateFlow(FloatArray(EqualizerCalibration.BAND_COUNT) { 0f })
    val dynamicBandOffsets: StateFlow<FloatArray> = _dynamicBandOffsets.asStateFlow()

    private val _compressorGainReductionDb = MutableStateFlow(0f)
    val compressorGainReductionDb: StateFlow<Float> = _compressorGainReductionDb.asStateFlow()

    private val _limiterGainReductionDb = MutableStateFlow(0f)
    val limiterGainReductionDb: StateFlow<Float> = _limiterGainReductionDb.asStateFlow()

    @Volatile
    private var autoEqRevisionCounter: Long = 0L

    @Volatile
    var preparedAutoEqSampleRate: Int = 0
        private set

    @Volatile
    var preparedAutoEqCoeffs: DoubleArray? = null
        private set

    @Volatile
    var preparedAutoEqActive: BooleanArray? = null
        private set

    @Volatile
    private var activeSampleRate: Int = 48000

    // 10 calibrated ISO octave Biquad filters (31 Hz .. 16 kHz)
    private val filters: Array<BiquadFilter> = Array(EqualizerCalibration.BAND_COUNT) { i ->
        val freq = DynamicSoundMapper.ISO_10_FREQUENCIES[i].toFloat()
        val q = EqualizerCalibration.bandQ(i, _settings.value.macroProfile.qFactor)
        BiquadFilter(centerFrequency = freq, gainDb = 0f, qFactor = q, sampleRate = activeSampleRate.toFloat())
    }

    // Reusable scratch buffers for calibrated band, tone shelves, master filter, & AutoEq computation
    private val calibratedGainsScratch = FloatArray(EqualizerCalibration.BAND_COUNT)
    private val calibratedQScratch = FloatArray(EqualizerCalibration.BAND_COUNT)
    private val coeffScratch = DoubleArray(5)
    private val toneBassCoeffs = DoubleArray(5)
    private val toneTrebleCoeffs = DoubleArray(5)
    private val masterFilterCoeffs = DoubleArray(5)
    private val couplingScratch = FloatArray(EqualizerCalibration.BAND_COUNT * 7)
    private val autoPreampCoeffScratch = DoubleArray(EqualizerCalibration.BAND_COUNT * 5)
    private val autoPreampActiveScratch = BooleanArray(EqualizerCalibration.BAND_COUNT)
    private val autoEqCoeffScratch = DoubleArray(AutoEqFilter.MAX_ACTIVE_FILTERS * 5)
    private val autoEqActiveScratch = BooleanArray(AutoEqFilter.MAX_ACTIVE_FILTERS)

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

    // Live combined frequency response curve in dB across graphFrequencies (AutoEq + 10-band + Tone Shelves + Filter)
    private val _frequencyResponseCurve = MutableStateFlow(FloatArray(graphFrequencies.size) { 0f })
    val frequencyResponseCurve: StateFlow<FloatArray> = _frequencyResponseCurve.asStateFlow()

    // Dedicated AutoEq-only frequency response curve for graph overlay
    private val _autoEqResponseCurve = MutableStateFlow(FloatArray(graphFrequencies.size) { 0f })
    val autoEqResponseCurve: StateFlow<FloatArray> = _autoEqResponseCurve.asStateFlow()

    // Live automatic anti-clipping headroom attenuation (<= 0 dB, strictly 0 dB when flat/off)
    private val _autoHeadroomDb = MutableStateFlow(0f)
    val autoHeadroomDb: StateFlow<Float> = _autoHeadroomDb.asStateFlow()

    // Hardware Audio Effects attached to current audioSessionId (fallback MediaPlayer path only)
    private var hardwareEqualizer: Equalizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var hardwareDynamicsProcessing: Any? = null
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

    private fun round1(value: Float): Float = (Math.round(value * 10f) / 10f)
    private fun round2(value: Float): Float = (Math.round(value * 100f) / 100f)

    fun updateLiveDspTelemetry(
        dynamicOffsets: FloatArray,
        compressorGrDb: Float,
        limiterGrDb: Float
    ) {
        val safeOffsets = FloatArray(EqualizerCalibration.BAND_COUNT) { i ->
            val v = dynamicOffsets.getOrElse(i) { 0f }
            if (v.isFinite()) v.coerceIn(-4f, 4f) else 0f
        }
        _dynamicBandOffsets.value = safeOffsets
        _compressorGainReductionDb.value = if (compressorGrDb.isFinite()) compressorGrDb.coerceIn(0f, 48f) else 0f
        _limiterGainReductionDb.value = if (limiterGrDb.isFinite()) limiterGrDb.coerceIn(0f, 36f) else 0f
    }

    fun getCurrentAudioSessionId(): Int = synchronized(effectLock) { currentSessionId }

    fun isUsingSoftwareDsp(): Boolean = synchronized(effectLock) { useSoftwareDsp }

    fun reloadFromPreferences() {
        applySettings(prefs.loadSettings(), persist = false)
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

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                attachHardwareNightModeDynamicsLocked(sessionId)
            }

            syncToHardware()
        } catch (e: Throwable) {
            releaseHardwareEffectsLocked()
            _isHardwareEqSupported.value = false
            Log.w(tag, "Failed to initialize hardware equalizer: ${e.message}")
        }
    }

    private fun attachHardwareNightModeDynamicsLocked(sessionId: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        try {
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2,
                false, 0,
                true, 1,
                false, 0,
                true
            ).build()
            val dp = DynamicsProcessing(0, sessionId, config)
            val mbcBand = DynamicsProcessing.MbcBand(
                true, 20000f, 10f, 160f, 3.0f, -18f, 6f, -80f, 1.0f, 0f, 0f
            )
            dp.setMbcBandAllChannelsTo(0, mbcBand)
            dp.setLimiterAllChannelsTo(
                DynamicsProcessing.Limiter(true, true, 0, 2f, 65f, 4.0f, -1.5f, 0f)
            )
            dp.enabled = _settings.value.isEnabled && !externalBypass && _settings.value.nightModeCompression
            hardwareDynamicsProcessing = dp
        } catch (e: Throwable) {
            hardwareDynamicsProcessing = null
            Log.w(tag, "DynamicsProcessing unavailable on session $sessionId: ${e.message}")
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                (hardwareDynamicsProcessing as? DynamicsProcessing)?.release()
            } catch (e: Throwable) {
                Log.w(tag, "Error releasing hardware DynamicsProcessing: ${e.message}")
            } finally {
                hardwareDynamicsProcessing = null
            }
        } else {
            hardwareDynamicsProcessing = null
        }
    }

    // --- Master & 10-Band EQ Controls ---

    fun setMasterEnabled(enabled: Boolean) {
        val current = _settings.value
        if (current.isEnabled == enabled) return
        applySettings(current.copy(isEnabled = enabled))
    }

    fun setMode(mode: EqualizerMode) {
        val current = _settings.value
        if (current.mode == mode) return
        if (mode == EqualizerMode.MANUAL) {
            _dynamicBandOffsets.value = FloatArray(EqualizerCalibration.BAND_COUNT) { 0f }
        }
        applySettings(current.copy(mode = mode))
    }

    fun setDynamicPad(tilt: Float, contour: Float) {
        val current = _settings.value
        val safeTilt = sanitizeFinite(tilt, current.tilt).coerceIn(-1.0f, 1.0f)
        val safeContour = sanitizeFinite(contour, current.contour).coerceIn(-1.0f, 1.0f)
        val clampedTilt = round2(safeTilt)
        val clampedContour = round2(safeContour)
        val mappedBands = DynamicSoundMapper.calculateGains(clampedTilt, clampedContour, current.macroProfile)
        applySettings(
            current.copy(
                tilt = clampedTilt,
                contour = clampedContour,
                selectedProfileId = EqualizerPresets.CUSTOM_PRESET_ID,
                manualBands = mappedBands,
                customBands = mappedBands.copyOf(),
                customPreampDb = current.preampDb,
                nightModeCompression = false
            )
        )
    }

    fun setMacroProfile(macroProfile: MacroProfile) {
        val current = _settings.value
        if (current.macroProfile == macroProfile) return
        applySettings(current.copy(macroProfile = macroProfile))
    }

    fun setManualBandGain(index: Int, gainDb: Float) {
        if (index !in 0 until EqualizerCalibration.BAND_COUNT) return
        val current = _settings.value
        val safeGain = sanitizeFinite(gainDb, current.manualBands.getOrElse(index) { 0f })
            .coerceIn(EqualizerCalibration.MIN_GAIN_DB, EqualizerCalibration.MAX_GAIN_DB)
        val clampedGain = round1(safeGain)
        val updatedBands = EqualizerCalibration.normalizeTo10Bands(current.manualBands)
        updatedBands[index] = clampedGain
        applySettings(
            current.copy(
                manualBands = updatedBands,
                customBands = updatedBands.copyOf(),
                customPreampDb = current.preampDb,
                selectedProfileId = EqualizerPresets.CUSTOM_PRESET_ID,
                nightModeCompression = false
            )
        )
    }

    fun setPreampDb(preampDb: Float) {
        val current = _settings.value
        val safePreamp = sanitizeFinite(preampDb, current.preampDb)
            .coerceIn(EqualizerCalibration.MIN_PREAMP_DB, EqualizerCalibration.MAX_PREAMP_DB)
        val clampedPreamp = round1(safePreamp)
        if (current.preampDb == clampedPreamp) return
        val updatedCustomPreamp = if (current.selectedProfileId == EqualizerPresets.CUSTOM_PRESET_ID) {
            clampedPreamp
        } else {
            current.customPreampDb
        }
        applySettings(
            current.copy(
                preampDb = clampedPreamp,
                customPreampDb = updatedCustomPreamp
            )
        )
    }

    fun applyCustomPresetGains(gains: FloatArray, profileId: String, volumeBoostDb: Float? = null) {
        val current = _settings.value
        val sized = EqualizerCalibration.normalizeTo10Bands(gains)
        val safeBoost = volumeBoostDb?.takeIf { it.isFinite() }?.coerceIn(0f, 10f) ?: current.volumeBoostDb
        applySettings(
            current.copy(
                mode = EqualizerMode.MANUAL,
                manualBands = sized,
                customBands = sized.copyOf(),
                customPreampDb = current.preampDb,
                selectedProfileId = profileId,
                volumeBoostDb = safeBoost,
                nightModeCompression = false
            )
        )
    }

    // --- Dedicated Bass & Treble Rotary Tone Controls ---

    fun setBassDb(bassDb: Float) {
        val current = _settings.value
        val clamped = round1(sanitizeFinite(bassDb, current.bassDb).coerceIn(-12f, 12f))
        if (current.bassDb == clamped) return
        applySettings(current.copy(bassDb = clamped))
    }

    fun setTrebleDb(trebleDb: Float) {
        val current = _settings.value
        val clamped = round1(sanitizeFinite(trebleDb, current.trebleDb).coerceIn(-12f, 12f))
        if (current.trebleDb == clamped) return
        applySettings(current.copy(trebleDb = clamped))
    }

    fun applyStudioShelf(isBass: Boolean, levelDb: Float) {
        if (isBass) setBassDb(levelDb) else setTrebleDb(levelDb)
    }

    fun setVolumeBoost(boostDb: Float) {
        val current = _settings.value
        val clampedBoost = round1(sanitizeFinite(boostDb, current.volumeBoostDb).coerceIn(0f, 10f))
        if (current.volumeBoostDb == clampedBoost) return
        applySettings(current.copy(volumeBoostDb = clampedBoost))
    }

    // --- Integrated Compressor Controls ---

    fun setCompressorEnabled(enabled: Boolean) {
        val current = _settings.value
        if (current.compressorEnabled == enabled) return
        applySettings(current.copy(compressorEnabled = enabled))
    }

    fun setCompressorAttackMs(attackMs: Float) {
        val current = _settings.value
        val clamped = round1(sanitizeFinite(attackMs, current.compressorAttackMs).coerceIn(0.5f, 200f))
        if (current.compressorAttackMs == clamped) return
        applySettings(current.copy(compressorAttackMs = clamped))
    }

    fun setCompressorReleaseMs(releaseMs: Float) {
        val current = _settings.value
        val clamped = round1(sanitizeFinite(releaseMs, current.compressorReleaseMs).coerceIn(20f, 1000f))
        if (current.compressorReleaseMs == clamped) return
        applySettings(current.copy(compressorReleaseMs = clamped))
    }

    fun setCompressorRatio(ratio: Float) {
        val current = _settings.value
        val clamped = round1(sanitizeFinite(ratio, current.compressorRatio).coerceIn(1.0f, 20.0f))
        if (current.compressorRatio == clamped) return
        applySettings(current.copy(compressorRatio = clamped))
    }

    fun setCompressorThresholdDb(thresholdDb: Float) {
        val current = _settings.value
        val clamped = round1(sanitizeFinite(thresholdDb, current.compressorThresholdDb).coerceIn(-48f, 0f))
        if (current.compressorThresholdDb == clamped) return
        applySettings(current.copy(compressorThresholdDb = clamped))
    }

    fun setCompressorMakeupGainDb(gainDb: Float) {
        val current = _settings.value
        val clamped = round1(sanitizeFinite(gainDb, current.compressorMakeupGainDb).coerceIn(0f, 24f))
        if (current.compressorMakeupGainDb == clamped) return
        applySettings(current.copy(compressorMakeupGainDb = clamped))
    }

    fun setCompressorSidechainFreqHz(freqHz: Float) {
        val current = _settings.value
        val clamped = round1(sanitizeFinite(freqHz, current.compressorSidechainFreqHz).coerceIn(20f, 5000f))
        if (current.compressorSidechainFreqHz == clamped) return
        applySettings(current.copy(compressorSidechainFreqHz = clamped))
    }

    fun resetCompressor() {
        val current = _settings.value
        applySettings(
            current.copy(
                compressorEnabled = false,
                compressorAttackMs = 15.0f,
                compressorReleaseMs = 150.0f,
                compressorRatio = 4.0f,
                compressorThresholdDb = -18.0f,
                compressorMakeupGainDb = 0.0f,
                compressorSidechainFreqHz = 120.0f
            )
        )
    }

    // --- Master Filter & Damping Controls ---

    fun setFilterEnabled(enabled: Boolean) {
        val current = _settings.value
        if (current.filterEnabled == enabled) return
        applySettings(current.copy(filterEnabled = enabled))
    }

    fun setFilterType(type: EqFilterType) {
        val current = _settings.value
        if (current.filterType == type) return
        applySettings(current.copy(filterType = type))
    }

    fun setFilterCutoffHz(cutoffHz: Float) {
        val current = _settings.value
        val clamped = round1(sanitizeFinite(cutoffHz, current.filterCutoffHz).coerceIn(20f, 20000f))
        if (current.filterCutoffHz == clamped) return
        applySettings(current.copy(filterCutoffHz = clamped))
    }

    fun setFilterResonanceQ(q: Float) {
        val current = _settings.value
        val clamped = round2(sanitizeFinite(q, current.filterResonanceQ).coerceIn(0.5f, 8.0f))
        if (current.filterResonanceQ == clamped) return
        applySettings(current.copy(filterResonanceQ = clamped))
    }

    fun setFilterDamping(damping: Float) {
        val current = _settings.value
        val clamped = round2(sanitizeFinite(damping, current.filterDamping).coerceIn(0f, 1f))
        if (current.filterDamping == clamped) return
        applySettings(current.copy(filterDamping = clamped))
    }

    fun resetFilter() {
        val current = _settings.value
        applySettings(
            current.copy(
                filterEnabled = false,
                filterType = EqFilterType.LOW_PASS,
                filterCutoffHz = 12000.0f,
                filterResonanceQ = 0.71f,
                filterDamping = 0.25f
            )
        )
    }

    // --- Acoustic Reverb & Phase-Safe Stereo Expansion Controls ---

    fun setReverbEnabled(enabled: Boolean) {
        val current = _settings.value
        if (current.reverbEnabled == enabled) return
        applySettings(current.copy(reverbEnabled = enabled))
    }

    fun setReverbRoomSize(roomSize: Float) {
        val current = _settings.value
        val clamped = round2(sanitizeFinite(roomSize, current.reverbRoomSize).coerceIn(0f, 1f))
        if (current.reverbRoomSize == clamped) return
        applySettings(current.copy(reverbRoomSize = clamped))
    }

    fun setReverbPreDelayMs(preDelayMs: Float) {
        val current = _settings.value
        val clamped = round1(sanitizeFinite(preDelayMs, current.reverbPreDelayMs).coerceIn(0f, 120f))
        if (current.reverbPreDelayMs == clamped) return
        applySettings(current.copy(reverbPreDelayMs = clamped))
    }

    fun setReverbPreDelayMix(mixPct: Float) {
        val current = _settings.value
        val clamped = round1(sanitizeFinite(mixPct, current.reverbPreDelayMix).coerceIn(0f, 100f))
        if (current.reverbPreDelayMix == clamped) return
        applySettings(current.copy(reverbPreDelayMix = clamped))
    }

    fun setReverbMix(mixPct: Float) {
        val current = _settings.value
        val clamped = round1(sanitizeFinite(mixPct, current.reverbMix).coerceIn(0f, 100f))
        if (current.reverbMix == clamped) return
        applySettings(current.copy(reverbMix = clamped))
    }

    fun setReverbDamping(damping: Float) {
        val current = _settings.value
        val clamped = round2(sanitizeFinite(damping, current.reverbDamping).coerceIn(0f, 1f))
        if (current.reverbDamping == clamped) return
        applySettings(current.copy(reverbDamping = clamped))
    }

    fun setStereoExpansionPercent(expansionPct: Float) {
        val current = _settings.value
        val clamped = round1(sanitizeFinite(expansionPct, current.stereoExpansionPercent).coerceIn(0f, 100f))
        if (current.stereoExpansionPercent == clamped) return
        applySettings(current.copy(stereoExpansionPercent = clamped))
    }

    fun resetReverbSpatial() {
        val current = _settings.value
        applySettings(
            current.copy(
                reverbEnabled = false,
                reverbRoomSize = 0.45f,
                reverbPreDelayMs = 18.0f,
                reverbPreDelayMix = 25.0f,
                reverbMix = 22.0f,
                reverbDamping = 0.42f,
                stereoExpansionPercent = 0.0f
            )
        )
    }

    // --- Effect Fade, Balance, Output Volume & Peak Limiter Controls ---

    fun setEffectFadeMs(fadeMs: Float) {
        val current = _settings.value
        val clamped = round1(sanitizeFinite(fadeMs, current.effectFadeMs).coerceIn(10f, 1000f))
        if (current.effectFadeMs == clamped) return
        applySettings(current.copy(effectFadeMs = clamped))
    }

    fun setBalance(balance: Float) {
        val current = _settings.value
        val raw = sanitizeFinite(balance, current.balance).coerceIn(-1.0f, 1.0f)
        val clamped = if (abs(raw) < 0.02f) 0f else round2(raw)
        if (current.balance == clamped) return
        applySettings(current.copy(balance = clamped))
    }

    fun setOutputVolumePercent(volumePct: Float) {
        val current = _settings.value
        val raw = sanitizeFinite(volumePct, current.outputVolumePercent).coerceIn(0f, 150f)
        val clamped = round1(raw)
        if (current.outputVolumePercent == clamped) return
        applySettings(current.copy(outputVolumePercent = clamped))
    }

    fun resetBalanceAndVolume() {
        val current = _settings.value
        applySettings(current.copy(balance = 0.0f, outputVolumePercent = 100.0f))
    }

    fun setLimiterEnabled(enabled: Boolean) {
        val current = _settings.value
        if (current.limiterEnabled == enabled) return
        applySettings(current.copy(limiterEnabled = enabled))
    }

    fun setLimiterThresholdDb(thresholdDb: Float) {
        val current = _settings.value
        val clamped = round1(sanitizeFinite(thresholdDb, current.limiterThresholdDb).coerceIn(-12f, -0.1f))
        if (current.limiterThresholdDb == clamped) return
        applySettings(current.copy(limiterThresholdDb = clamped))
    }

    fun setLimiterAttackMs(attackMs: Float) {
        val current = _settings.value
        val clamped = round2(sanitizeFinite(attackMs, current.limiterAttackMs).coerceIn(0.1f, 10f))
        if (current.limiterAttackMs == clamped) return
        applySettings(current.copy(limiterAttackMs = clamped))
    }

    fun setLimiterReleaseMs(releaseMs: Float) {
        val current = _settings.value
        val clamped = round1(sanitizeFinite(releaseMs, current.limiterReleaseMs).coerceIn(15f, 400f))
        if (current.limiterReleaseMs == clamped) return
        applySettings(current.copy(limiterReleaseMs = clamped))
    }

    fun resetLimiter() {
        val current = _settings.value
        applySettings(
            current.copy(
                limiterEnabled = true,
                limiterThresholdDb = -0.8f,
                limiterAttackMs = 0.4f,
                limiterReleaseMs = 65.0f
            )
        )
    }

    // --- Presets & Reset ---

    fun selectSoundProfile(profileId: String) {
        if (profileId == EqualizerPresets.CUSTOM_PRESET_ID) {
            restoreCustomPreset()
            return
        }
        val profile = EqualizerPresets.findAnyById(profileId) ?: EqualizerPresets.getById(profileId)
        val current = _settings.value
        val effectiveGains = profile.manualGains?.copyOf()
            ?: DynamicSoundMapper.calculateGains(profile.tilt, profile.contour, profile.macroProfile)

        applySettings(
            current.copy(
                tilt = profile.tilt,
                contour = profile.contour,
                macroProfile = profile.macroProfile,
                selectedProfileId = profile.id,
                manualBands = EqualizerCalibration.normalizeTo10Bands(effectiveGains),
                nightModeCompression = profile.nightModeCompression
            )
        )
    }

    fun restoreCustomPreset() {
        val current = _settings.value
        applySettings(
            current.copy(
                mode = EqualizerMode.MANUAL,
                selectedProfileId = EqualizerPresets.CUSTOM_PRESET_ID,
                manualBands = EqualizerCalibration.normalizeTo10Bands(current.customBands),
                preampDb = current.customPreampDb,
                nightModeCompression = false
            )
        )
    }

    fun resetToFlat() {
        val current = _settings.value
        applySettings(
            current.copy(
                tilt = 0f,
                contour = 0f,
                macroProfile = MacroProfile.BROAD,
                selectedProfileId = EqualizerPresets.FLAT_PRESET_ID,
                manualBands = FloatArray(EqualizerCalibration.BAND_COUNT) { 0f },
                volumeBoostDb = 0f,
                preampDb = 0f,
                bassDb = 0f,
                trebleDb = 0f,
                nightModeCompression = false
            )
        )
    }

    fun resetToNeutral() = resetToFlat()

    fun resetAllEffects() {
        val current = _settings.value
        applySettings(
            AdaptiveEqualizerSettings(
                isEnabled = current.isEnabled,
                mode = current.mode,
                customBands = current.customBands.copyOf(),
                customPreampDb = current.customPreampDb,
                autoEqEnabled = current.autoEqEnabled,
                autoEqProfileId = current.autoEqProfileId,
                autoEqTargetId = current.autoEqTargetId
            )
        )
    }

    // --- AutoEq Headphone Calibration API ---

    fun getAutoEqCatalog(): AutoEqCatalog = autoEqRepository.getCatalog()

    fun getAutoEqManufacturers(): List<String> = autoEqRepository.getManufacturers()

    fun searchAutoEqProfiles(
        query: String,
        manufacturer: String? = null,
        limit: Int = 60
    ): List<AutoEqProfile> = autoEqRepository.searchProfiles(query, manufacturer, limit)

    fun setAutoEqEnabled(enabled: Boolean) {
        val current = _settings.value
        if (current.autoEqEnabled == enabled) return
        applySettings(current.copy(autoEqEnabled = enabled))
    }

    fun selectAutoEqProfile(profileId: String) {
        val profile = autoEqRepository.getProfileById(profileId) ?: return
        val current = _settings.value
        val compatibleTarget = AutoEqTargetCurve.resolveForFormFactor(current.autoEqTargetId, profile.formFactor)
        applySettings(
            current.copy(
                autoEqEnabled = true,
                autoEqProfileId = profile.id,
                autoEqTargetId = compatibleTarget.id
            )
        )
    }

    fun setAutoEqTargetCurve(targetId: String) {
        val current = _settings.value
        val profile = autoEqRepository.getProfileById(current.autoEqProfileId)
        val resolvedTarget = if (profile != null) {
            AutoEqTargetCurve.resolveForFormFactor(targetId, profile.formFactor)
        } else {
            AutoEqTargetCurve.entries.firstOrNull { it.id == targetId } ?: return
        }
        if (current.autoEqTargetId == resolvedTarget.id) return
        applySettings(current.copy(autoEqTargetId = resolvedTarget.id))
    }

    fun resetAutoEq() {
        val current = _settings.value
        if (!current.autoEqEnabled && current.autoEqProfileId == null && current.autoEqTargetId == null) return
        applySettings(
            current.copy(
                autoEqEnabled = false,
                autoEqProfileId = null,
                autoEqTargetId = null
            )
        )
    }

    private fun applySettings(newSettings: AdaptiveEqualizerSettings, persist: Boolean = true) {
        val active = newSettings.isEnabled && !externalBypass
        val effectiveGains = newSettings.getEffectiveGains()
        val sr = activeSampleRate.coerceIn(8000, 192000)

        val selectedProfile = if (!newSettings.autoEqProfileId.isNullOrBlank()) {
            autoEqRepository.getProfileById(newSettings.autoEqProfileId)
        } else {
            null
        }
        val activeTarget = selectedProfile?.let { profile ->
            AutoEqTargetCurve.resolveForFormFactor(newSettings.autoEqTargetId, profile.formFactor)
        }
        val resolvedAutoEqFilters = if (selectedProfile != null && activeTarget != null) {
            selectedProfile.resolveFiltersForTarget(activeTarget)
        } else {
            emptyList()
        }
        val autoEqActiveNow = active && newSettings.autoEqEnabled && resolvedAutoEqFilters.isNotEmpty()
        val isBaseTargetUnmodified = selectedProfile != null &&
            activeTarget != null &&
            activeTarget.id == selectedProfile.baseTargetId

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
                for (i in 0 until EqualizerCalibration.BAND_COUNT) {
                    calibratedQScratch[i] = EqualizerCalibration.bandQ(i, newSettings.macroProfile.qFactor)
                }
            }

            for (i in 0 until EqualizerCalibration.BAND_COUNT) {
                filters[i].update(
                    gainDb = calibratedGainsScratch[i],
                    qFactor = calibratedQScratch[i],
                    sampleRate = sr.toFloat()
                )
            }

            // Anti-double-boost Bass & Treble tone shelf response
            val (effBassDb, effTrebleDb) = if (active) {
                EqualizerCalibration.computeEffectiveToneShelvesDb(
                    requestedBassDb = newSettings.bassDb,
                    requestedTrebleDb = newSettings.trebleDb,
                    eq10GainsDb = effectiveGains
                )
            } else {
                0f to 0f
            }
            val hasToneBass = BiquadFilter.computeLowShelfCoefficients(
                centerFrequencyHz = EqualizerCalibration.BASS_SHELF_FREQ_HZ,
                gainDb = effBassDb.toDouble(),
                qFactor = EqualizerCalibration.TONE_SHELF_Q,
                sampleRateHz = sr.toDouble(),
                outCoeffs = toneBassCoeffs,
                offset = 0
            )
            val hasToneTreble = BiquadFilter.computeHighShelfCoefficients(
                centerFrequencyHz = EqualizerCalibration.TREBLE_SHELF_FREQ_HZ,
                gainDb = effTrebleDb.toDouble(),
                qFactor = EqualizerCalibration.TONE_SHELF_Q,
                sampleRateHz = sr.toDouble(),
                outCoeffs = toneTrebleCoeffs,
                offset = 0
            )

            // Master Filter response (when enabled)
            val hasMasterFilter = if (active && newSettings.filterEnabled) {
                val excessQ = (newSettings.filterResonanceQ - 0.707f).coerceAtLeast(0f)
                val dampedQ = (0.707f + excessQ * (1f - newSettings.filterDamping * 0.82f)).coerceIn(0.45f, 8.0f).toDouble()
                val fc = newSettings.filterCutoffHz.toDouble().coerceIn(20.0, sr * 0.45)
                when (newSettings.filterType) {
                    EqFilterType.LOW_PASS -> BiquadFilter.computeLowPassCoefficients(fc, dampedQ, sr.toDouble(), masterFilterCoeffs, 0)
                    EqFilterType.HIGH_PASS -> BiquadFilter.computeHighPassCoefficients(fc, dampedQ, sr.toDouble(), masterFilterCoeffs, 0)
                    EqFilterType.BAND_PASS -> BiquadFilter.computeBandPassCoefficients(fc, dampedQ, sr.toDouble(), masterFilterCoeffs, 0)
                }
            } else {
                false
            }

            // Precompute AutoEq biquad coefficients off the audio thread
            val maxAuto = AutoEqFilter.MAX_ACTIVE_FILTERS
            val prepCoeffs = DoubleArray(maxAuto * 5)
            val prepActive = BooleanArray(maxAuto)
            var anyAutoActive = false
            if (autoEqActiveNow) {
                val count = minOf(resolvedAutoEqFilters.size, maxAuto)
                for (i in 0 until maxAuto) {
                    if (i < count) {
                        val isAct = BiquadFilter.computeAutoEqFilterCoefficients(
                            filter = resolvedAutoEqFilters[i],
                            sampleRateHz = sr.toDouble(),
                            outCoeffs = prepCoeffs,
                            offset = i * 5
                        )
                        prepActive[i] = isAct
                        if (isAct) anyAutoActive = true
                    } else {
                        prepCoeffs[i * 5] = 1.0
                        prepActive[i] = false
                    }
                }
            } else {
                for (i in 0 until maxAuto) {
                    prepCoeffs[i * 5] = 1.0
                    prepActive[i] = false
                }
            }
            preparedAutoEqSampleRate = sr
            preparedAutoEqCoeffs = prepCoeffs
            preparedAutoEqActive = prepActive

            val autoEqOnlyPreampDb = if (selectedProfile != null && resolvedAutoEqFilters.isNotEmpty()) {
                EqualizerCalibration.computeAutoEqPreampDb(
                    autoEqFilters = resolvedAutoEqFilters,
                    sampleRate = sr,
                    profileRecommendedPreampDb = selectedProfile.preampDb,
                    isBaseTargetUnmodified = isBaseTargetUnmodified,
                    autoEqCoeffScratch = autoEqCoeffScratch,
                    autoEqActiveScratch = autoEqActiveScratch
                )
            } else {
                0f
            }

            val computedAutoHeadroom = if (active) {
                EqualizerCalibration.computeCombinedAutoHeadroomDb(
                    calibratedGainsDb = calibratedGainsScratch,
                    bandQs = calibratedQScratch,
                    eqEnabled = true,
                    autoEqFilters = resolvedAutoEqFilters,
                    autoEqEnabled = autoEqActiveNow,
                    profileRecommendedPreampDb = selectedProfile?.preampDb ?: 0f,
                    isBaseTargetUnmodified = isBaseTargetUnmodified,
                    sampleRate = sr,
                    bassShelfDb = effBassDb,
                    trebleShelfDb = effTrebleDb,
                    eqCoeffScratch = autoPreampCoeffScratch,
                    eqActiveScratch = autoPreampActiveScratch,
                    autoEqCoeffScratch = autoEqCoeffScratch,
                    autoEqActiveScratch = autoEqActiveScratch
                )
            } else {
                0f
            }
            _autoHeadroomDb.value = computedAutoHeadroom

            // Recalculate AutoEq-only and combined frequency response curves for live graph rendering
            val autoEqResponse = FloatArray(graphFrequencies.size)
            val combinedResponse = FloatArray(graphFrequencies.size)
            val has10Band = active && calibratedGainsScratch.any { abs(it) >= 0.015f }
            if (has10Band || anyAutoActive || hasToneBass || hasToneTreble || hasMasterFilter) {
                for (pt in graphFrequencies.indices) {
                    val f = graphFrequencies[pt]
                    var aeDb = 0f
                    if (anyAutoActive) {
                        for (i in 0 until maxAuto) {
                            if (!prepActive[i]) continue
                            val off = i * 5
                            aeDb += BiquadFilter.evaluateMagnitudeDb(
                                b0 = prepCoeffs[off], b1 = prepCoeffs[off + 1], b2 = prepCoeffs[off + 2],
                                a1 = prepCoeffs[off + 3], a2 = prepCoeffs[off + 4],
                                freqHz = f.toDouble(), sampleRateHz = sr.toDouble()
                            )
                        }
                    }
                    autoEqResponse[pt] = aeDb.coerceIn(-18f, 18f)

                    var totalDb = aeDb
                    if (has10Band) {
                        for (b in 0 until EqualizerCalibration.BAND_COUNT) {
                            totalDb += filters[b].magnitudeResponseDbAt(f)
                        }
                    }
                    if (hasToneBass) {
                        totalDb += BiquadFilter.evaluateMagnitudeDb(
                            toneBassCoeffs[0], toneBassCoeffs[1], toneBassCoeffs[2],
                            toneBassCoeffs[3], toneBassCoeffs[4], f.toDouble(), sr.toDouble()
                        )
                    }
                    if (hasToneTreble) {
                        totalDb += BiquadFilter.evaluateMagnitudeDb(
                            toneTrebleCoeffs[0], toneTrebleCoeffs[1], toneTrebleCoeffs[2],
                            toneTrebleCoeffs[3], toneTrebleCoeffs[4], f.toDouble(), sr.toDouble()
                        )
                    }
                    if (hasMasterFilter) {
                        totalDb += BiquadFilter.evaluateMagnitudeDb(
                            masterFilterCoeffs[0], masterFilterCoeffs[1], masterFilterCoeffs[2],
                            masterFilterCoeffs[3], masterFilterCoeffs[4], f.toDouble(), sr.toDouble()
                        )
                    }
                    combinedResponse[pt] = totalDb.coerceIn(-18f, 18f)
                }
            }
            _autoEqResponseCurve.value = autoEqResponse
            _frequencyResponseCurve.value = combinedResponse

            val prevAutoEq = _autoEqState.value
            val filtersChanged = prevAutoEq.selectedProfileId != selectedProfile?.id ||
                prevAutoEq.selectedTargetId != activeTarget?.id ||
                prevAutoEq.enabled != newSettings.autoEqEnabled ||
                prevAutoEq.resolvedFilters != resolvedAutoEqFilters
            if (filtersChanged) {
                autoEqRevisionCounter++
            }
            _autoEqState.value = AutoEqState(
                enabled = newSettings.autoEqEnabled,
                selectedProfileId = selectedProfile?.id,
                selectedTargetId = activeTarget?.id,
                activeProfile = selectedProfile,
                activeTarget = activeTarget,
                resolvedFilters = resolvedAutoEqFilters,
                effectiveAutoEqPreampDb = autoEqOnlyPreampDb,
                revision = autoEqRevisionCounter
            )
        }

        _settings.value = newSettings
        syncToHardware()

        if (persist) {
            try {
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

        hardwareEqualizer?.let { eq ->
            try {
                eq.enabled = active
                if (active) {
                    val numBands = eq.numberOfBands.toInt()
                    if (numBands <= 0) return@let
                    val bandRange = eq.bandLevelRange
                    val minMb = bandRange?.getOrNull(0)?.toFloat() ?: -1500f
                    val maxMb = bandRange?.getOrNull(1)?.toFloat() ?: 1500f
                    val safeMinMb = minOf(minMb, maxMb)
                    val safeMaxMb = maxOf(minMb, maxMb)

                    val rawTargets = FloatArray(numBands)
                    var maxPositiveDb = 0f
                    val sr = activeSampleRate.coerceIn(8000, 192000).toDouble()
                    val prepCoeffs = preparedAutoEqCoeffs
                    val prepActive = preparedAutoEqActive
                    val includeAutoEq = settings.autoEqEnabled && prepCoeffs != null && prepActive != null

                    synchronized(filters) {
                        for (bandIdx in 0 until numBands) {
                            val centerFreqHz = (eq.getCenterFreq(bandIdx.toShort()) / 1000f).coerceAtLeast(20f)
                            var totalDb = 0f
                            for (b in 0 until EqualizerCalibration.BAND_COUNT) {
                                totalDb += filters[b].magnitudeResponseDbAt(centerFreqHz)
                            }
                            if (settings.autoEqEnabled && prepCoeffs != null && prepActive != null) {
                                for (i in prepActive.indices) {
                                    if (!prepActive[i]) continue
                                    val off = i * 5
                                    totalDb += BiquadFilter.evaluateMagnitudeDb(
                                        prepCoeffs[off], prepCoeffs[off + 1], prepCoeffs[off + 2],
                                        prepCoeffs[off + 3], prepCoeffs[off + 4],
                                        centerFreqHz.toDouble(), sr
                                    )
                                }
                            }
                            rawTargets[bandIdx] = totalDb
                            if (totalDb > maxPositiveDb) maxPositiveDb = totalDb
                        }
                    }

                    val hwAutoHeadroomDb = if (maxPositiveDb > 0.05f) -(maxPositiveDb * 0.65f) else 0f
                    val effectiveShiftDb = EqualizerCalibration.computeEffectivePreampDb(
                        userPreampDb = settings.preampDb,
                        autoHeadroomDb = hwAutoHeadroomDb
                    )
                    for (bandIdx in 0 until numBands) {
                        val targetGainDb = (rawTargets[bandIdx] + effectiveShiftDb)
                            .coerceIn(EqualizerCalibration.MIN_GAIN_DB, EqualizerCalibration.MAX_GAIN_DB)
                        val targetGainMb = (targetGainDb * 100f)
                            .coerceIn(safeMinMb, safeMaxMb)
                            .toInt()
                            .toShort()
                        eq.setBandLevel(bandIdx.toShort(), targetGainMb)
                    }
                }
            } catch (e: Throwable) {
                Log.w(tag, "Error setting hardware EQ levels: ${e.message}")
            }
        }

        loudnessEnhancer?.let { le ->
            try {
                val boostMb = (settings.volumeBoostDb * 100f).toInt()
                le.setTargetGain(boostMb)
                le.enabled = active && boostMb > 0
            } catch (e: Throwable) {
                Log.w(tag, "Error setting loudness enhancer boost: ${e.message}")
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            (hardwareDynamicsProcessing as? DynamicsProcessing)?.let { dp ->
                try {
                    dp.enabled = active && settings.nightModeCompression
                } catch (e: Throwable) {
                    Log.w(tag, "Error updating DynamicsProcessing Night Mode: ${e.message}")
                }
            }
        }
    }
}
