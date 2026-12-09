package com.example.audio

import android.media.audiofx.PresetReverb
import com.example.equalizer.BiquadFilter
import com.example.equalizer.DynamicEqAnalyzer
import com.example.equalizer.DynamicSoundMapper
import com.example.equalizer.EqFilterType
import com.example.equalizer.EqualizerCalibration
import com.example.equalizer.MacroProfile
import com.example.equalizer.MasterFilterDsp
import com.example.equalizer.SchroederReverbSpatialDsp
import com.example.equalizer.StereoCompressorDsp
import com.example.equalizer.autoeq.AutoEqFilter
import com.example.model.Cinematic8DConfig
import com.example.model.HeadphoneSpatialStudioConfig
import com.example.model.Spatial360Config
import com.example.model.SpatialAudioConfig
import com.example.model.SpatialEngineMode
import com.example.model.SpatialTelemetry
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Thread-safe immutable snapshot of all real-time DSP parameters for [SonoraDspProcessor].
 * Swapped atomically via @Volatile so UI slider/toggle updates never lock or interrupt audio output.
 */
data class SonoraDspSnapshot(
    val globalBypass: Boolean = false,
    val eqEnabled: Boolean = true,
    val eqGainsDb: FloatArray = FloatArray(EqualizerCalibration.BAND_COUNT) { 0f },
    val eqQFactor: Float = MacroProfile.BROAD.qFactor,
    val eqPreampDb: Float = 0f,
    val nightModeCompression: Boolean = false,
    val volumeBoostDb: Float = 0f,
    val bassBoostStrength: Int = 0, // 0..1000
    val virtualizerStrength: Int = 0, // 0..1000
    val reverbPreset: Short = PresetReverb.PRESET_NONE,
    val spatialConfig: SpatialAudioConfig = SpatialAudioConfig(isEnabled = false),
    val isTwsConnected: Boolean = false,
    val orbit8dEnabled: Boolean = false,
    val orbit8dSpeed: Float = 0.35f,
    val orbit8dDepth: Float = 0.75f,
    val volumeScale: Float = 1.0f,
    val autoEqEnabled: Boolean = false,
    val autoEqFilters: List<AutoEqFilter> = emptyList(),
    val autoEqProfilePreampDb: Float = 0f,
    val autoEqIsBaseTarget: Boolean = true,
    val autoEqRevision: Long = 0L,
    val autoEqPreparedSampleRate: Int = 0,
    val autoEqPreparedCoeffs: DoubleArray? = null,
    val autoEqPreparedActive: BooleanArray? = null,
    // Redesigned Equalizer Console & Audio Effects fields
    val dynamicModeEnabled: Boolean = false,
    val bassShelfDb: Float = 0f,
    val trebleShelfDb: Float = 0f,
    val compressorEnabled: Boolean = false,
    val compressorAttackMs: Float = 15.0f,
    val compressorReleaseMs: Float = 150.0f,
    val compressorRatio: Float = 4.0f,
    val compressorThresholdDb: Float = -18.0f,
    val compressorMakeupGainDb: Float = 0.0f,
    val compressorSidechainFreqHz: Float = 120.0f,
    val filterEnabled: Boolean = false,
    val filterType: EqFilterType = EqFilterType.LOW_PASS,
    val filterCutoffHz: Float = 12000.0f,
    val filterResonanceQ: Float = 0.71f,
    val filterDamping: Float = 0.25f,
    val reverbEnabled: Boolean = false,
    val reverbRoomSize: Float = 0.45f,
    val reverbPreDelayMs: Float = 18.0f,
    val reverbPreDelayMix: Float = 25.0f,
    val reverbMix: Float = 22.0f,
    val reverbDamping: Float = 0.42f,
    val stereoExpansionPercent: Float = 0.0f,
    val effectFadeMs: Float = 20.0f,
    val eqBalance: Float = 0.0f,
    val eqOutputGainLinear: Float = 1.0f,
    val limiterEnabled: Boolean = true,
    val limiterThresholdDb: Float = -0.8f,
    val limiterAttackMs: Float = 0.4f,
    val limiterReleaseMs: Float = 65.0f,
    // Unified 4-mode Headphone Immersive Spatial Audio (Orbit, Around, Wide, Hall) + headphone routing
    val headphoneSpatialConfig: HeadphoneSpatialStudioConfig = HeadphoneSpatialStudioConfig(),
    val headphoneOutputActive: Boolean = true,
    // Legacy compatibility fields (mapped seamlessly when unified mode is OFF)
    val cinematic8dConfig: Cinematic8DConfig = Cinematic8DConfig(),
    val spatial360Config: Spatial360Config = Spatial360Config()
)

/**
 * Allocation-free, click-free real-time stereo floating-point PCM DSP pipeline for MAYUR.
 *
 * Processing order:
 * 1. Input sanitization & Dynamic Mode spectral/loudness analysis
 * 2. Preamp + unified anti-clipping headroom (AutoEq + 10-band EQ + Bass/Treble shelves)
 * 3. AutoEq parametric biquad calibration (PK/LSC/HSC, dual-bank raised-cosine crossfade)
 * 4. 10-band calibrated ISO octave EQ (31 Hz .. 16 kHz) + Dynamic offsets + Night Mode DRC
 * 5. Dedicated Bass Low-Shelf (105 Hz) & Treble High-Shelf (8 kHz) with anti-double-boost + legacy Bass Boost
 * 6. Master Filter & Damping (LPF / HPF / BPF, Cutoff, Resonance Q, Damping)
 * 7. Feed-Forward Stereo Compressor (with 2nd-order HPF sidechain detector)
 * 8. Acoustic Reverb & Phase-Safe Stereo Expansion (<120 Hz bass-mono) + legacy Audio Studio spatial/reverb
 * 9. Stereo Balance + EQ Output Volume Gain Stage + Configurable Peak Limiter + Effect Fade Ramp
 */
class SonoraDspProcessor {

    companion object {
        private const val EQ_BAND_COUNT = EqualizerCalibration.BAND_COUNT // 10 ISO octave bands
    }

    @Volatile
    var snapshot: SonoraDspSnapshot = SonoraDspSnapshot()
        private set

    @Volatile
    var sampleRate: Int = 44100
        private set

    @Volatile
    var currentAzimuthRad: Float = 0f
        private set

    @Volatile
    var lastDspError: String? = null
        private set

    @Volatile
    var isSafetyBypassed: Boolean = false
        private set

    @Volatile
    var lastCompressorGainReductionDb: Float = 0f
        private set

    @Volatile
    var lastLimiterGainReductionDb: Float = 0f
        private set

    @Volatile
    var onSampleRateConfigured: ((Int) -> Unit)? = null

    // Integrated real-time DSP effect engines
    private val dynamicAnalyzer = DynamicEqAnalyzer()
    private val punchyBass = PunchyBassDsp()
    private val masterFilter = MasterFilterDsp()
    private val stereoCompressor = StereoCompressorDsp()
    private val spatialEngine = SpatialAudioDspEngine()
    private val reverbSpatial = SchroederReverbSpatialDsp()
    private val dynamicOffsetsScratch = FloatArray(EQ_BAND_COUNT)
    private val dynamicAppliedGains = FloatArray(EQ_BAND_COUNT)

    fun getSpatialTelemetry(): SpatialTelemetry = spatialEngine.getTelemetrySnapshot()

    val lastBassDynamicControl: Float
        get() = punchyBass.lastDynamicControlFactor

    val lastBassEffectiveDrive: Float
        get() = punchyBass.lastEffectiveDrive

    // Stereo Direct Form II Transposed state for 10 ISO EQ bands
    private val eqZ1L = DoubleArray(EQ_BAND_COUNT)
    private val eqZ2L = DoubleArray(EQ_BAND_COUNT)
    private val eqZ1R = DoubleArray(EQ_BAND_COUNT)
    private val eqZ2R = DoubleArray(EQ_BAND_COUNT)

    private val b0 = DoubleArray(EQ_BAND_COUNT) { 1.0 }
    private val b1 = DoubleArray(EQ_BAND_COUNT)
    private val b2 = DoubleArray(EQ_BAND_COUNT)
    private val a1 = DoubleArray(EQ_BAND_COUNT)
    private val a2 = DoubleArray(EQ_BAND_COUNT)
    private val bandActive = BooleanArray(EQ_BAND_COUNT)

    // Dedicated Tone Shelving Filters: Bass Low-Shelf (105 Hz) & Treble High-Shelf (8 kHz)
    private var toneBassB0 = 1.0; private var toneBassB1 = 0.0; private var toneBassB2 = 0.0
    private var toneBassA1 = 0.0; private var toneBassA2 = 0.0
    private var toneBassZ1L = 0.0; private var toneBassZ2L = 0.0
    private var toneBassZ1R = 0.0; private var toneBassZ2R = 0.0
    private var toneBassActive = false
    private var targetToneBassDb = 0f
    private var smoothedToneBassDb = 0f

    private var toneTrebleB0 = 1.0; private var toneTrebleB1 = 0.0; private var toneTrebleB2 = 0.0
    private var toneTrebleA1 = 0.0; private var toneTrebleA2 = 0.0
    private var toneTrebleZ1L = 0.0; private var toneTrebleZ2L = 0.0
    private var toneTrebleZ1R = 0.0; private var toneTrebleZ2R = 0.0
    private var toneTrebleActive = false
    private var targetToneTrebleDb = 0f
    private var smoothedToneTrebleDb = 0f

    // Dual-bank AutoEq parametric biquad state (Bank 0 & Bank 1, up to 16 filters each)
    private val maxAutoEqFilters = AutoEqFilter.MAX_ACTIVE_FILTERS
    private val ae0B0 = DoubleArray(maxAutoEqFilters) { 1.0 }
    private val ae0B1 = DoubleArray(maxAutoEqFilters)
    private val ae0B2 = DoubleArray(maxAutoEqFilters)
    private val ae0A1 = DoubleArray(maxAutoEqFilters)
    private val ae0A2 = DoubleArray(maxAutoEqFilters)
    private val ae0Active = BooleanArray(maxAutoEqFilters)
    private val ae0Z1L = DoubleArray(maxAutoEqFilters)
    private val ae0Z2L = DoubleArray(maxAutoEqFilters)
    private val ae0Z1R = DoubleArray(maxAutoEqFilters)
    private val ae0Z2R = DoubleArray(maxAutoEqFilters)
    private var ae0AnyActive = false

    private val ae1B0 = DoubleArray(maxAutoEqFilters) { 1.0 }
    private val ae1B1 = DoubleArray(maxAutoEqFilters)
    private val ae1B2 = DoubleArray(maxAutoEqFilters)
    private val ae1A1 = DoubleArray(maxAutoEqFilters)
    private val ae1A2 = DoubleArray(maxAutoEqFilters)
    private val ae1Active = BooleanArray(maxAutoEqFilters)
    private val ae1Z1L = DoubleArray(maxAutoEqFilters)
    private val ae1Z2L = DoubleArray(maxAutoEqFilters)
    private val ae1Z1R = DoubleArray(maxAutoEqFilters)
    private val ae1Z2R = DoubleArray(maxAutoEqFilters)
    private var ae1AnyActive = false

    private var aeActiveBank = 0
    private var aeXfadeTotal = 0
    private var aeXfadeRemaining = 0

    // Multi-band Punchy Bass effective drive target (anti-double-boost coordinated)
    private var targetBassDrive = 0f

    // DEDICATED Legacy Audio Studio Reverb ring buffers (32768 samples)
    private val revMask = 32767
    private val revBufL = FloatArray(32768)
    private val revBufR = FloatArray(32768)
    private var revWriteIdx = 0
    private var revLpL = 0f
    private var revLpR = 0f
    private var smoothedRevTap1L = 800f
    private var smoothedRevTap2L = 1150f
    private var smoothedRevTap1R = 850f
    private var smoothedRevTap2R = 1220f

    // Cached parameters to detect coefficient recalculation without allocations
    private var cachedGains = FloatArray(EQ_BAND_COUNT) { Float.NaN }
    private var cachedQ = -1f
    private var cachedPreampDb = Float.NaN
    private var cachedBassShelfDb = Float.NaN
    private var cachedTrebleShelfDb = Float.NaN
    private var cachedEqEnabled = true
    private var cachedBassStrength = -1
    private var cachedSampleRate = -1
    private var cachedAutoEqRevision = -1L
    private var cachedAutoEqSignature = Int.MIN_VALUE
    private var cachedAutoEqEnabled = false
    private var cachedAutoEqProfilePreamp = Float.NaN
    private var cachedAutoEqIsBase = true

    // Calibrated 10-band EQ smooth targets & reusable zero-allocation scratch arrays
    private val normalizedGainsScratch = FloatArray(EQ_BAND_COUNT)
    private val targetCalibratedGains = FloatArray(EQ_BAND_COUNT)
    private val smoothedCalibratedGains = FloatArray(EQ_BAND_COUNT)
    private val targetBandQ = FloatArray(EQ_BAND_COUNT) { MacroProfile.BROAD.qFactor }
    private val smoothedBandQ = FloatArray(EQ_BAND_COUNT) { MacroProfile.BROAD.qFactor }
    private var targetEqPreampLinear = 1.0f
    private var smoothedEqPreampLinear = 1.0f
    private val eqCoeffScratch = DoubleArray(EQ_BAND_COUNT * 5)
    private val eqActiveScratch = BooleanArray(EQ_BAND_COUNT)
    private val autoEqCoeffScratch = DoubleArray(maxAutoEqFilters * 5)
    private val autoEqActiveScratch = BooleanArray(maxAutoEqFilters)
    private val eqCouplingScratch = FloatArray(EQ_BAND_COUNT * 7)
    private val singleBandCoeffScratch = DoubleArray(5)

    // Stereo-linked envelope peak limiter & Night Mode DRC state
    private var limiterEnv = 0f
    private var nightCompEnv = 0f
    private var smoothedNightCompMix = 0f

    // Sample-level smoothed DSP state
    private var smootherInitialized = false
    private var smoothedBypassWet = 1f
    private var smoothedReverbWet = 0f
    private var smoothedReverbFeedback = 0.25f
    private var smoothedReverbDamping = 0.38f
    private var smoothedGainL = 1f
    private var smoothedGainR = 1f
    private var smoothedEqWet = 1f
    private var smoothedAutoEqWet = 0f

    // Smooth micro fade-in ramp after seek / track switch / discontinuity
    private var fadeInTotalSamples = 0
    private var fadeInRemainingSamples = 0

    // Reusable pre-sized dry reference scratch buffers (prevents audio-thread reallocations)
    private var dryScratch = FloatArray(32768)
    private var bypassScratch = FloatArray(32768)

    fun copyDynamicBandOffsets(out: FloatArray) {
        dynamicAnalyzer.copyOffsets(out)
    }

    fun updateSnapshot(newSnapshot: SonoraDspSnapshot) {
        snapshot = newSnapshot
    }

    fun configureSampleRate(newSampleRate: Int) {
        val clamped = newSampleRate.coerceIn(8000, 192000)
        if (clamped != sampleRate) {
            val hadAudio = smootherInitialized
            sampleRate = clamped
            spatialEngine.configureSampleRate(clamped)
            reverbSpatial.configureSampleRate(clamped)
            resetTransientState(resetSmoothers = false, armFadeIn = hadAudio)
            onSampleRateConfigured?.invoke(clamped)
        }
    }

    fun notifyStreamDiscontinuity() {
        resetTransientState(resetSmoothers = false, armFadeIn = true)
    }

    fun resetTransientState(resetSmoothers: Boolean = true, armFadeIn: Boolean = false) {
        eqZ1L.fill(0.0); eqZ2L.fill(0.0); eqZ1R.fill(0.0); eqZ2R.fill(0.0)
        toneBassZ1L = 0.0; toneBassZ2L = 0.0; toneBassZ1R = 0.0; toneBassZ2R = 0.0
        toneTrebleZ1L = 0.0; toneTrebleZ2L = 0.0; toneTrebleZ1R = 0.0; toneTrebleZ2R = 0.0
        ae0Z1L.fill(0.0); ae0Z2L.fill(0.0); ae0Z1R.fill(0.0); ae0Z2R.fill(0.0)
        ae1Z1L.fill(0.0); ae1Z2L.fill(0.0); ae1Z1R.fill(0.0); ae1Z2R.fill(0.0)
        aeXfadeRemaining = 0
        aeXfadeTotal = 0
        punchyBass.reset(resetSmoothers = resetSmoothers)

        dynamicAnalyzer.reset()
        dynamicOffsetsScratch.fill(0f)
        masterFilter.reset()
        stereoCompressor.reset()
        spatialEngine.reset(preserveAngle = !resetSmoothers)
        reverbSpatial.reset()

        revBufL.fill(0f); revBufR.fill(0f); revWriteIdx = 0
        revLpL = 0f; revLpR = 0f

        cachedSampleRate = -1
        cachedGains.fill(Float.NaN)
        cachedPreampDb = Float.NaN
        cachedBassShelfDb = Float.NaN
        cachedTrebleShelfDb = Float.NaN
        cachedAutoEqRevision = -1L
        cachedAutoEqSignature = Int.MIN_VALUE
        cachedAutoEqProfilePreamp = Float.NaN
        limiterEnv = 0f
        nightCompEnv = 0f
        lastCompressorGainReductionDb = 0f
        lastLimiterGainReductionDb = 0f

        if (armFadeIn) {
            val rampSamples = (0.008f * sampleRate.coerceIn(8000, 192000)).toInt().coerceIn(64, 1536)
            fadeInTotalSamples = rampSamples
            fadeInRemainingSamples = rampSamples
        } else {
            fadeInTotalSamples = 0
            fadeInRemainingSamples = 0
        }

        if (resetSmoothers) {
            smootherInitialized = false
        }
    }

    fun processStereoBuffer(buffer: FloatArray, frameCount: Int) {
        if (frameCount <= 0 || buffer.size < frameCount * 2) return

        val cfg = snapshot
        val sr = sampleRate.coerceIn(8000, 192000)
        val volScale = cfg.volumeScale.coerceIn(0f, 1f)
        val sampleLimit = frameCount * 2

        // 0. Sanitize incoming samples and compute input peak
        var inputPeak = 0f
        for (idx in 0 until sampleLimit) {
            val s = buffer[idx]
            val clean = if (s.isFinite()) s.coerceIn(-4f, 4f) else 0f
            buffer[idx] = clean
            val absS = abs(clean)
            if (absS > inputPeak) inputPeak = absS
        }

        if (!smootherInitialized) {
            initializeSmoothers(cfg, volScale)
        }

        val targetBypassWet = if (cfg.globalBypass) 0f else 1f
        if (cfg.globalBypass && smoothedBypassWet < 0.0005f) {
            smoothedBypassWet = 0f
            isSafetyBypassed = false
            lastCompressorGainReductionDb = 0f
            lastLimiterGainReductionDb = 0f
            applyBypassGainAndRamp(buffer, frameCount, sr, volScale)
            return
        }

        ensureScratchBuffers(sampleLimit)
        System.arraycopy(buffer, 0, dryScratch, 0, sampleLimit)
        System.arraycopy(buffer, 0, bypassScratch, 0, sampleLimit)

        val fadeMs = if (cfg.effectFadeMs.isFinite()) cfg.effectFadeMs.coerceIn(10f, 1000f) else 20f
        val fadeSec = (fadeMs / 1000.0).coerceIn(0.010, 1.0)
        val alphaEffectFade = (1.0 - exp(-1.0 / (fadeSec * sr.toDouble()))).toFloat().coerceIn(0.00005f, 0.25f)
        val alpha15ms = (1.0 - exp(-1.0 / (0.015 * sr.toDouble()))).toFloat().coerceIn(0.0002f, 0.2f)
        val alpha10ms = (1.0 - exp(-1.0 / (0.010 * sr.toDouble()))).toFloat().coerceIn(0.0003f, 0.25f)

        try {
            recomputeCoefficientsIfNeeded(cfg, sr)

            // 1. Dynamic Mode real-time spectral & loudness analyzer (computes smooth bounded 10-band offsets)
            dynamicAnalyzer.analyzeBlock(
                buffer = buffer,
                frameCount = frameCount,
                sampleRate = sr,
                active = cfg.eqEnabled && cfg.dynamicModeEnabled,
                outOffsets = dynamicOffsetsScratch
            )

            // 2. Preamp + AutoEq Parametric Calibration + 10-Band EQ (+ Dynamic offsets) + Bass/Treble Shelves + Night DRC
            applyEqAndToneShelves(buffer, frameCount, cfg, sr, alphaEffectFade)

            // 2B. Multi-Band Punchy Bass & Sub-Bass Control (24 Hz HPF + 50 Hz Sub-Shelf + 78 Hz Kick Punch + 220 Hz Mud Sculpt + Dynamic <120 Hz Control + Band-Limited Sub-Harmonics)
            punchyBass.processBlock(
                buffer = buffer,
                frameCount = frameCount,
                sampleRate = sr,
                targetDrive = targetBassDrive,
                fadeMs = fadeMs
            )

            // 3. Master Filter & Damping (LPF / HPF / BPF + Resonance Q + HF Damping)
            masterFilter.processBlock(
                buffer = buffer,
                frameCount = frameCount,
                sampleRate = sr,
                enabled = cfg.eqEnabled && cfg.filterEnabled,
                type = cfg.filterType,
                cutoffHz = cfg.filterCutoffHz,
                resonanceQ = cfg.filterResonanceQ,
                damping = cfg.filterDamping,
                fadeMs = fadeMs
            )

            // 4. Feed-Forward Stereo Compressor (with 2nd-order HPF sidechain detector)
            stereoCompressor.processBlock(
                buffer = buffer,
                frameCount = frameCount,
                sampleRate = sr,
                enabled = cfg.eqEnabled && cfg.compressorEnabled,
                attackMs = cfg.compressorAttackMs,
                releaseMs = cfg.compressorReleaseMs,
                ratio = cfg.compressorRatio,
                thresholdDb = cfg.compressorThresholdDb,
                makeupGainDb = cfg.compressorMakeupGainDb,
                sidechainFreqHz = cfg.compressorSidechainFreqHz,
                fadeMs = fadeMs
            )
            lastCompressorGainReductionDb = stereoCompressor.currentGainReductionDb

            // 5. Unified 4-Mode Headphone Immersive Spatial Audio Engine (Orbit, Around, Wide, Hall)
            spatialEngine.processBlock(
                buffer = buffer,
                frameCount = frameCount,
                sampleRate = sr,
                studioConfig = cfg.headphoneSpatialConfig,
                headphoneOutputActive = cfg.headphoneOutputActive,
                c8d = cfg.cinematic8dConfig,
                s360 = cfg.spatial360Config,
                legacyOrbitEnabled = cfg.orbit8dEnabled,
                legacyOrbitSpeed = cfg.orbit8dSpeed,
                legacyOrbitDepth = cfg.orbit8dDepth,
                legacySpatialConfig = cfg.spatialConfig,
                legacyVirtualizerStrength = cfg.virtualizerStrength,
                isTwsConnected = cfg.isTwsConnected,
                fadeMs = fadeMs
            )
            currentAzimuthRad = spatialEngine.currentAzimuthRad

            // 6. Integrated EQ Acoustic Reverb & Phase-Safe Stereo Expansion
            // Anti-stacking ownership:
            // - Suppress EQ Stereo Expansion whenever any Spatial Audio mode is active
            // - Suppress EQ Reverb & Room Preset Reverb whenever Concert Hall owns acoustics
            val spatialActive = spatialEngine.activeMode != SpatialEngineMode.OFF
            val hallOwnsReverb = spatialEngine.lastHallOwnsReverb
            val effectiveEqStereoExpansion = if (spatialActive) 0f else cfg.stereoExpansionPercent
            val effectiveEqReverbEnabled = cfg.eqEnabled && cfg.reverbEnabled && !hallOwnsReverb

            reverbSpatial.processBlock(
                buffer = buffer,
                frameCount = frameCount,
                sampleRate = sr,
                enabled = effectiveEqReverbEnabled,
                roomSize = cfg.reverbRoomSize,
                preDelayMs = cfg.reverbPreDelayMs,
                preDelayMixPct = cfg.reverbPreDelayMix,
                reverbMixPct = cfg.reverbMix,
                damping = cfg.reverbDamping,
                stereoExpansionPct = effectiveEqStereoExpansion,
                fadeMs = fadeMs
            )

            // 7. Legacy Audio Studio Acoustic Room Reverb (automatically deferred when Hall owns reverb)
            applyRoomReverb(buffer, frameCount, cfg, sr, alpha15ms, suppressByHall = hallOwnsReverb)

            // 8. Stereo Balance + EQ Output Volume + Configurable Peak Limiter + Global Bypass + Stream Ramp
            applyFinalMixAndLimiter(buffer, frameCount, cfg, sr, volScale, targetBypassWet, alpha10ms)

            // Integrity check: always catch NaN/Inf; exempt intentional 0% EQ Output Volume or Filter stopband attenuation
            var outputPeak = 0f
            var hasInvalid = false
            for (idx in 0 until sampleLimit) {
                val out = buffer[idx]
                if (!out.isFinite()) {
                    hasInvalid = true
                    break
                }
                val absOut = abs(out)
                if (absOut > outputPeak) outputPeak = absOut
            }

            val intentionalAttenuation = (cfg.eqEnabled && cfg.eqOutputGainLinear < 0.05f) ||
                (cfg.eqEnabled && cfg.filterEnabled)
            if (hasInvalid || (!intentionalAttenuation && inputPeak > 1e-3f && volScale > 0.1f && outputPeak < 1e-5f)) {
                restoreDry(buffer, sampleLimit, volScale)
                resetTransientState(resetSmoothers = true)
                isSafetyBypassed = true
                lastDspError = "Safety bypass triggered: invalid or silent DSP frame detected"
            } else {
                isSafetyBypassed = false
                if (spatialEngine.spatialSafetyBypassed) {
                    lastDspError = spatialEngine.lastSpatialDiagnostic
                } else {
                    lastDspError = null
                }
            }
        } catch (t: Throwable) {
            restoreDry(buffer, sampleLimit, volScale)
            resetTransientState(resetSmoothers = true)
            isSafetyBypassed = true
            lastDspError = "DSP stage bypassed: ${t.message}"
        }
    }

    private fun initializeSmoothers(cfg: SonoraDspSnapshot, volScale: Float) {
        val sc = cfg.spatialConfig
        val sr = sampleRate.coerceIn(8000, 192000)

        smoothedBypassWet = if (cfg.globalBypass) 0f else 1f
        smoothedEqWet = if (cfg.eqEnabled) 1f else 0f
        val autoEqActiveOnInit = cfg.autoEqEnabled && cfg.autoEqFilters.isNotEmpty()
        smoothedAutoEqWet = if (autoEqActiveOnInit) 1f else 0f

        masterFilter.initialize(
            enabled = cfg.eqEnabled && cfg.filterEnabled,
            type = cfg.filterType,
            cutoffHz = cfg.filterCutoffHz,
            q = cfg.filterResonanceQ,
            damping = cfg.filterDamping,
            sampleRate = sr
        )
        stereoCompressor.initialize(
            enabled = cfg.eqEnabled && cfg.compressorEnabled,
            makeupDb = cfg.compressorMakeupGainDb
        )
        spatialEngine.configureSampleRate(sr)
        reverbSpatial.configureSampleRate(sr)
        val requestedInitMode = spatialEngine.resolveEffectiveMode(
            studioConfig = cfg.headphoneSpatialConfig,
            c8d = cfg.cinematic8dConfig,
            s360 = cfg.spatial360Config,
            legacyOrbitEnabled = cfg.orbit8dEnabled,
            legacySpatialConfig = sc,
            legacyVirtualizerStrength = cfg.virtualizerStrength
        )
        val binauralPermittedOnInit = cfg.headphoneOutputActive || cfg.headphoneSpatialConfig.allowSpeakerPreview
        val effectiveInitMode = if (binauralPermittedOnInit) requestedInitMode else SpatialEngineMode.OFF
        val spatialActiveOnInit = effectiveInitMode != SpatialEngineMode.OFF
        val hallOwnsReverbOnInit = effectiveInitMode == SpatialEngineMode.HALL

        reverbSpatial.initialize(
            enabled = cfg.eqEnabled && cfg.reverbEnabled && !hallOwnsReverbOnInit,
            roomSize = cfg.reverbRoomSize,
            preDelayMixPct = cfg.reverbPreDelayMix,
            reverbMixPct = cfg.reverbMix,
            damping = cfg.reverbDamping,
            stereoExpansionPct = if (spatialActiveOnInit) 0f else cfg.stereoExpansionPercent
        )

        val initPreset = if (hallOwnsReverbOnInit) PresetReverb.PRESET_NONE else cfg.reverbPreset
        val (revWet, revFb, revDamp) = resolveReverbParams(initPreset)
        smoothedReverbWet = revWet
        smoothedReverbFeedback = revFb
        smoothedReverbDamping = revDamp
        val initScale = resolveReverbScale(initPreset)
        smoothedRevTap1L = ((0.0297f * initScale) * sr).coerceIn(64f, 30000f)
        smoothedRevTap2L = ((0.0419f * initScale) * sr).coerceIn(96f, 31000f)
        smoothedRevTap1R = ((0.0313f * initScale) * sr).coerceIn(64f, 30000f)
        smoothedRevTap2R = ((0.0443f * initScale) * sr).coerceIn(96f, 31000f)

        val (targetL, targetR) = computeTargetOutputGains(cfg, volScale)
        smoothedGainL = targetL
        smoothedGainR = targetR

        recomputeCoefficientsIfNeeded(cfg, sr)
        for (i in 0 until EQ_BAND_COUNT) {
            smoothedCalibratedGains[i] = targetCalibratedGains[i]
            smoothedBandQ[i] = targetBandQ[i]
            updateSingleEqBandCoefficients(i, smoothedCalibratedGains[i], smoothedBandQ[i], sr)
        }
        smoothedToneBassDb = targetToneBassDb
        smoothedToneTrebleDb = targetToneTrebleDb
        updateToneShelfCoefficients(smoothedToneBassDb, smoothedToneTrebleDb, sr)
        punchyBass.initialize(targetBassDrive, sr)

        smoothedEqPreampLinear = if (cfg.eqEnabled || autoEqActiveOnInit || targetBassDrive > 0.001f) {
            targetEqPreampLinear
        } else {
            1.0f
        }
        smoothedNightCompMix = if (cfg.eqEnabled && cfg.nightModeCompression) 1.0f else 0.0f
        limiterEnv = 0f
        nightCompEnv = 0f
        smootherInitialized = true
    }

    private fun applyBypassGainAndRamp(buffer: FloatArray, frameCount: Int, sr: Int, volScale: Float) {
        val alpha = (1.0 - exp(-1.0 / (0.010 * sr.toDouble()))).toFloat().coerceIn(0.0003f, 0.25f)
        for (f in 0 until frameCount) {
            smoothedGainL += alpha * (volScale - smoothedGainL)
            smoothedGainR += alpha * (volScale - smoothedGainR)
            val ramp = nextFadeInMultiplier()
            val lIdx = f * 2
            val rIdx = lIdx + 1
            buffer[lIdx] = (buffer[lIdx] * smoothedGainL * ramp).coerceIn(-1f, 1f)
            buffer[rIdx] = (buffer[rIdx] * smoothedGainR * ramp).coerceIn(-1f, 1f)
        }
    }

    private fun nextFadeInMultiplier(): Float {
        if (fadeInRemainingSamples <= 0 || fadeInTotalSamples <= 0) return 1f
        val progress = 1f - (fadeInRemainingSamples.toFloat() / fadeInTotalSamples.toFloat())
        fadeInRemainingSamples--
        return (0.5f - 0.5f * cos(PI * progress).toFloat()).coerceIn(0f, 1f)
    }

    private fun ensureScratchBuffers(requiredSize: Int) {
        if (dryScratch.size < requiredSize) dryScratch = FloatArray(requiredSize)
        if (bypassScratch.size < requiredSize) bypassScratch = FloatArray(requiredSize)
    }

    private fun restoreDry(buffer: FloatArray, sampleLimit: Int, volScale: Float) {
        for (idx in 0 until sampleLimit) {
            buffer[idx] = (dryScratch[idx] * volScale).coerceIn(-1f, 1f)
        }
    }

    private fun updateSingleEqBandCoefficients(bandIndex: Int, gainDb: Float, qFactor: Float, sr: Int) {
        val f0 = DynamicSoundMapper.ISO_10_FREQUENCIES[bandIndex].toDouble()
        val active = BiquadFilter.computePeakingCoefficients(
            centerFrequencyHz = f0,
            gainDb = gainDb.toDouble(),
            qFactor = qFactor.toDouble(),
            sampleRateHz = sr.toDouble(),
            outCoeffs = singleBandCoeffScratch,
            offset = 0
        )
        b0[bandIndex] = singleBandCoeffScratch[0]
        b1[bandIndex] = singleBandCoeffScratch[1]
        b2[bandIndex] = singleBandCoeffScratch[2]
        a1[bandIndex] = singleBandCoeffScratch[3]
        a2[bandIndex] = singleBandCoeffScratch[4]
        bandActive[bandIndex] = active
        if (!active) {
            eqZ1L[bandIndex] = 0.0; eqZ2L[bandIndex] = 0.0
            eqZ1R[bandIndex] = 0.0; eqZ2R[bandIndex] = 0.0
        }
    }

    private fun updateToneShelfCoefficients(bassDb: Float, trebleDb: Float, sr: Int) {
        toneBassActive = BiquadFilter.computeLowShelfCoefficients(
            centerFrequencyHz = EqualizerCalibration.BASS_SHELF_FREQ_HZ,
            gainDb = bassDb.toDouble(),
            qFactor = EqualizerCalibration.TONE_SHELF_Q,
            sampleRateHz = sr.toDouble(),
            outCoeffs = singleBandCoeffScratch,
            offset = 0
        )
        toneBassB0 = singleBandCoeffScratch[0]; toneBassB1 = singleBandCoeffScratch[1]
        toneBassB2 = singleBandCoeffScratch[2]; toneBassA1 = singleBandCoeffScratch[3]
        toneBassA2 = singleBandCoeffScratch[4]
        if (!toneBassActive) {
            toneBassZ1L = 0.0; toneBassZ2L = 0.0; toneBassZ1R = 0.0; toneBassZ2R = 0.0
        }

        toneTrebleActive = BiquadFilter.computeHighShelfCoefficients(
            centerFrequencyHz = EqualizerCalibration.TREBLE_SHELF_FREQ_HZ,
            gainDb = trebleDb.toDouble(),
            qFactor = EqualizerCalibration.TONE_SHELF_Q,
            sampleRateHz = sr.toDouble(),
            outCoeffs = singleBandCoeffScratch,
            offset = 0
        )
        toneTrebleB0 = singleBandCoeffScratch[0]; toneTrebleB1 = singleBandCoeffScratch[1]
        toneTrebleB2 = singleBandCoeffScratch[2]; toneTrebleA1 = singleBandCoeffScratch[3]
        toneTrebleA2 = singleBandCoeffScratch[4]
        if (!toneTrebleActive) {
            toneTrebleZ1L = 0.0; toneTrebleZ2L = 0.0; toneTrebleZ1R = 0.0; toneTrebleZ2R = 0.0
        }
    }

    private fun computeAutoEqFilterSignature(filters: List<AutoEqFilter>): Int {
        val count = minOf(filters.size, maxAutoEqFilters)
        var h = count
        for (i in 0 until count) {
            val f = filters[i]
            h = 31 * h + f.type.ordinal
            h = 31 * h + f.fcHz.toRawBits()
            h = 31 * h + f.gainDb.toRawBits()
            h = 31 * h + f.qFactor.toRawBits()
            h = 31 * h + if (f.enabled) 1 else 0
        }
        return h
    }

    private fun loadAutoEqCoefficientsIntoBank(bank: Int, coeffs: DoubleArray, active: BooleanArray) {
        var any = false
        if (bank == 0) {
            for (i in 0 until maxAutoEqFilters) {
                val off = i * 5
                val isAct = active[i]
                ae0Active[i] = isAct
                if (isAct) {
                    ae0B0[i] = coeffs[off]; ae0B1[i] = coeffs[off + 1]; ae0B2[i] = coeffs[off + 2]
                    ae0A1[i] = coeffs[off + 3]; ae0A2[i] = coeffs[off + 4]
                    any = true
                } else {
                    ae0B0[i] = 1.0; ae0B1[i] = 0.0; ae0B2[i] = 0.0; ae0A1[i] = 0.0; ae0A2[i] = 0.0
                }
                ae0Z1L[i] = 0.0; ae0Z2L[i] = 0.0; ae0Z1R[i] = 0.0; ae0Z2R[i] = 0.0
            }
            ae0AnyActive = any
        } else {
            for (i in 0 until maxAutoEqFilters) {
                val off = i * 5
                val isAct = active[i]
                ae1Active[i] = isAct
                if (isAct) {
                    ae1B0[i] = coeffs[off]; ae1B1[i] = coeffs[off + 1]; ae1B2[i] = coeffs[off + 2]
                    ae1A1[i] = coeffs[off + 3]; ae1A2[i] = coeffs[off + 4]
                    any = true
                } else {
                    ae1B0[i] = 1.0; ae1B1[i] = 0.0; ae1B2[i] = 0.0; ae1A1[i] = 0.0; ae1A2[i] = 0.0
                }
                ae1Z1L[i] = 0.0; ae1Z2L[i] = 0.0; ae1Z1R[i] = 0.0; ae1Z2R[i] = 0.0
            }
            ae1AnyActive = any
        }
    }

    private fun processAutoEqBankL(bank: Int, input: Double): Double {
        if (bank == 0) {
            if (!ae0AnyActive) return input
            var x = input
            for (i in 0 until maxAutoEqFilters) {
                if (!ae0Active[i]) continue
                val y = ae0B0[i] * x + ae0Z1L[i]
                var n1 = ae0B1[i] * x - ae0A1[i] * y + ae0Z2L[i]
                var n2 = ae0B2[i] * x - ae0A2[i] * y
                if (abs(n1) < 1e-20) n1 = 0.0
                if (abs(n2) < 1e-20) n2 = 0.0
                if (y.isFinite() && n1.isFinite() && n2.isFinite()) {
                    ae0Z1L[i] = n1; ae0Z2L[i] = n2; x = y
                } else {
                    ae0Z1L[i] = 0.0; ae0Z2L[i] = 0.0
                }
            }
            return x
        } else {
            if (!ae1AnyActive) return input
            var x = input
            for (i in 0 until maxAutoEqFilters) {
                if (!ae1Active[i]) continue
                val y = ae1B0[i] * x + ae1Z1L[i]
                var n1 = ae1B1[i] * x - ae1A1[i] * y + ae1Z2L[i]
                var n2 = ae1B2[i] * x - ae1A2[i] * y
                if (abs(n1) < 1e-20) n1 = 0.0
                if (abs(n2) < 1e-20) n2 = 0.0
                if (y.isFinite() && n1.isFinite() && n2.isFinite()) {
                    ae1Z1L[i] = n1; ae1Z2L[i] = n2; x = y
                } else {
                    ae1Z1L[i] = 0.0; ae1Z2L[i] = 0.0
                }
            }
            return x
        }
    }

    private fun processAutoEqBankR(bank: Int, input: Double): Double {
        if (bank == 0) {
            if (!ae0AnyActive) return input
            var x = input
            for (i in 0 until maxAutoEqFilters) {
                if (!ae0Active[i]) continue
                val y = ae0B0[i] * x + ae0Z1R[i]
                var n1 = ae0B1[i] * x - ae0A1[i] * y + ae0Z2R[i]
                var n2 = ae0B2[i] * x - ae0A2[i] * y
                if (abs(n1) < 1e-20) n1 = 0.0
                if (abs(n2) < 1e-20) n2 = 0.0
                if (y.isFinite() && n1.isFinite() && n2.isFinite()) {
                    ae0Z1R[i] = n1; ae0Z2R[i] = n2; x = y
                } else {
                    ae0Z1R[i] = 0.0; ae0Z2R[i] = 0.0
                }
            }
            return x
        } else {
            if (!ae1AnyActive) return input
            var x = input
            for (i in 0 until maxAutoEqFilters) {
                if (!ae1Active[i]) continue
                val y = ae1B0[i] * x + ae1Z1R[i]
                var n1 = ae1B1[i] * x - ae1A1[i] * y + ae1Z2R[i]
                var n2 = ae1B2[i] * x - ae1A2[i] * y
                if (abs(n1) < 1e-20) n1 = 0.0
                if (abs(n2) < 1e-20) n2 = 0.0
                if (y.isFinite() && n1.isFinite() && n2.isFinite()) {
                    ae1Z1R[i] = n1; ae1Z2R[i] = n2; x = y
                } else {
                    ae1Z1R[i] = 0.0; ae1Z2R[i] = 0.0
                }
            }
            return x
        }
    }

    private fun extractNormalized10Bands(rawGains: FloatArray) {
        if (rawGains.size == EQ_BAND_COUNT) {
            for (i in 0 until EQ_BAND_COUNT) {
                val v = rawGains[i]
                normalizedGainsScratch[i] = if (v.isFinite()) {
                    v.coerceIn(EqualizerCalibration.MIN_GAIN_DB, EqualizerCalibration.MAX_GAIN_DB)
                } else {
                    0f
                }
            }
        } else {
            val resampled = EqualizerCalibration.normalizeTo10Bands(rawGains)
            for (i in 0 until EQ_BAND_COUNT) {
                normalizedGainsScratch[i] = resampled[i]
            }
        }
    }

    private fun recomputeCoefficientsIfNeeded(cfg: SonoraDspSnapshot, sr: Int) {
        val srChanged = cachedSampleRate != sr
        val qClamped = cfg.eqQFactor.coerceIn(0.6f, 4.5f)
        val qChanged = abs(cachedQ - qClamped) > 0.001f
        val eqEnabledChanged = cachedEqEnabled != cfg.eqEnabled
        val userPreampClamped = if (cfg.eqPreampDb.isFinite()) {
            cfg.eqPreampDb.coerceIn(EqualizerCalibration.MIN_PREAMP_DB, EqualizerCalibration.MAX_PREAMP_DB)
        } else {
            0f
        }
        val preampChanged = !cachedPreampDb.isFinite() || abs(cachedPreampDb - userPreampClamped) > 0.01f

        val rawBass = if (cfg.bassShelfDb.isFinite()) cfg.bassShelfDb.coerceIn(-12f, 12f) else 0f
        val rawTreble = if (cfg.trebleShelfDb.isFinite()) cfg.trebleShelfDb.coerceIn(-12f, 12f) else 0f
        val toneChanged = !cachedBassShelfDb.isFinite() || abs(cachedBassShelfDb - rawBass) > 0.01f ||
            !cachedTrebleShelfDb.isFinite() || abs(cachedTrebleShelfDb - rawTreble) > 0.01f

        extractNormalized10Bands(cfg.eqGainsDb)
        val gainsChanged = srChanged || qChanged || (0 until EQ_BAND_COUNT).any { i ->
            abs(cachedGains[i] - normalizedGainsScratch[i]) > 0.01f
        }

        val autoEqEffectivelyOn = cfg.autoEqEnabled && cfg.autoEqFilters.isNotEmpty()
        val safeAutoEqProfilePreamp = if (cfg.autoEqProfilePreampDb.isFinite()) {
            cfg.autoEqProfilePreampDb.coerceIn(-24f, 0f)
        } else {
            0f
        }
        val autoEqSig = computeAutoEqFilterSignature(cfg.autoEqFilters)
        val autoEqFiltersChanged = srChanged ||
            cachedAutoEqRevision != cfg.autoEqRevision ||
            cachedAutoEqSignature != autoEqSig
        val autoEqStateChanged = autoEqFiltersChanged ||
            cachedAutoEqEnabled != autoEqEffectivelyOn ||
            !cachedAutoEqProfilePreamp.isFinite() ||
            abs(cachedAutoEqProfilePreamp - safeAutoEqProfilePreamp) > 0.01f ||
            cachedAutoEqIsBase != cfg.autoEqIsBaseTarget

        if (autoEqStateChanged) {
            if (autoEqEffectivelyOn) {
                val preparedCoeffs = cfg.autoEqPreparedCoeffs
                val preparedActive = cfg.autoEqPreparedActive
                if (cfg.autoEqPreparedSampleRate == sr &&
                    preparedCoeffs != null &&
                    preparedActive != null &&
                    preparedCoeffs.size >= maxAutoEqFilters * 5 &&
                    preparedActive.size >= maxAutoEqFilters
                ) {
                    System.arraycopy(preparedCoeffs, 0, autoEqCoeffScratch, 0, maxAutoEqFilters * 5)
                    System.arraycopy(preparedActive, 0, autoEqActiveScratch, 0, maxAutoEqFilters)
                } else {
                    val count = minOf(cfg.autoEqFilters.size, maxAutoEqFilters)
                    for (i in 0 until maxAutoEqFilters) {
                        if (i < count) {
                            autoEqActiveScratch[i] = BiquadFilter.computeAutoEqFilterCoefficients(
                                filter = cfg.autoEqFilters[i],
                                sampleRateHz = sr.toDouble(),
                                outCoeffs = autoEqCoeffScratch,
                                offset = i * 5
                            )
                        } else {
                            autoEqActiveScratch[i] = false
                            val off = i * 5
                            autoEqCoeffScratch[off] = 1.0
                            autoEqCoeffScratch[off + 1] = 0.0
                            autoEqCoeffScratch[off + 2] = 0.0
                            autoEqCoeffScratch[off + 3] = 0.0
                            autoEqCoeffScratch[off + 4] = 0.0
                        }
                    }
                }

                val currentBankHasActive = if (aeActiveBank == 0) ae0AnyActive else ae1AnyActive
                if (!smootherInitialized || srChanged || !cachedAutoEqEnabled || !currentBankHasActive) {
                    loadAutoEqCoefficientsIntoBank(aeActiveBank, autoEqCoeffScratch, autoEqActiveScratch)
                    aeXfadeTotal = 0; aeXfadeRemaining = 0
                } else if (autoEqFiltersChanged) {
                    val nextBank = 1 - aeActiveBank
                    loadAutoEqCoefficientsIntoBank(nextBank, autoEqCoeffScratch, autoEqActiveScratch)
                    aeActiveBank = nextBank
                    val xfadeSamples = (0.018f * sr).toInt().coerceIn(128, 3456)
                    aeXfadeTotal = xfadeSamples; aeXfadeRemaining = xfadeSamples
                }
            } else if (!smootherInitialized || srChanged) {
                autoEqActiveScratch.fill(false)
                loadAutoEqCoefficientsIntoBank(aeActiveBank, autoEqCoeffScratch, autoEqActiveScratch)
                aeXfadeTotal = 0; aeXfadeRemaining = 0
            }

            cachedAutoEqRevision = cfg.autoEqRevision
            cachedAutoEqSignature = autoEqSig
            cachedAutoEqEnabled = autoEqEffectivelyOn
            cachedAutoEqProfilePreamp = safeAutoEqProfilePreamp
            cachedAutoEqIsBase = cfg.autoEqIsBaseTarget
        }

        val clampedBass = cfg.bassBoostStrength.coerceIn(0, 1000)
        val bassChanged = srChanged || cachedBassStrength != clampedBass

        if (gainsChanged || preampChanged || toneChanged || eqEnabledChanged || autoEqStateChanged || bassChanged) {
            if (gainsChanged) {
                for (i in 0 until EQ_BAND_COUNT) {
                    cachedGains[i] = normalizedGainsScratch[i]
                }

                EqualizerCalibration.calibrateBands(
                    targetGainsDb = cachedGains,
                    baseQ = qClamped,
                    sampleRate = sr,
                    outCalibrated = targetCalibratedGains,
                    outBandQ = targetBandQ,
                    coeffScratch = singleBandCoeffScratch,
                    couplingScratch = eqCouplingScratch
                )
            }

            // Compute anti-double-boost effective Bass/Treble shelving gains
            val (effBassDb, effTrebleDb) = EqualizerCalibration.computeEffectiveToneShelvesDb(
                requestedBassDb = if (cfg.eqEnabled) rawBass else 0f,
                requestedTrebleDb = if (cfg.eqEnabled) rawTreble else 0f,
                eq10GainsDb = cachedGains
            )
            targetToneBassDb = effBassDb
            targetToneTrebleDb = effTrebleDb

            // Compute anti-double-boost coordinated Punchy Bass drive & automatic headroom compensation
            targetBassDrive = PunchyBassDsp.computeEffectiveDrive(
                bassBoostStrength = clampedBass,
                eqEnabled = cfg.eqEnabled,
                eqGainsDb = cachedGains,
                effectiveBassShelfDb = effBassDb
            )
            val bassHeadroomDb = PunchyBassDsp.computeBassHeadroomDb(targetBassDrive)

            val autoPreampDb = EqualizerCalibration.computeCombinedAutoHeadroomDb(
                calibratedGainsDb = targetCalibratedGains,
                bandQs = targetBandQ,
                eqEnabled = cfg.eqEnabled,
                autoEqFilters = cfg.autoEqFilters,
                autoEqEnabled = autoEqEffectivelyOn,
                profileRecommendedPreampDb = safeAutoEqProfilePreamp,
                isBaseTargetUnmodified = cfg.autoEqIsBaseTarget,
                sampleRate = sr,
                bassShelfDb = effBassDb,
                trebleShelfDb = effTrebleDb,
                eqCoeffScratch = eqCoeffScratch,
                eqActiveScratch = eqActiveScratch,
                autoEqCoeffScratch = autoEqCoeffScratch,
                autoEqActiveScratch = autoEqActiveScratch
            )
            val combinedAutoHeadroomDb = when {
                bassHeadroomDb >= -0.005f -> autoPreampDb
                autoPreampDb < -0.01f -> (autoPreampDb + bassHeadroomDb * 0.65f).coerceIn(-24f, 0f)
                else -> bassHeadroomDb
            }
            val activeUserPreampDb = if (cfg.eqEnabled) userPreampClamped else 0f
            val combinedPreampDb = EqualizerCalibration.computeEffectivePreampDb(
                userPreampDb = activeUserPreampDb,
                autoHeadroomDb = combinedAutoHeadroomDb
            )
            targetEqPreampLinear = if (abs(combinedPreampDb) < 0.01f) {
                1.0f
            } else {
                10.0.pow(combinedPreampDb.toDouble() / 20.0).toFloat().coerceIn(0.03f, 4.0f)
            }

            if (srChanged) {
                for (i in 0 until EQ_BAND_COUNT) {
                    updateSingleEqBandCoefficients(i, smoothedCalibratedGains[i], smoothedBandQ[i], sr)
                }
                updateToneShelfCoefficients(smoothedToneBassDb, smoothedToneTrebleDb, sr)
            }
            cachedQ = qClamped
            cachedPreampDb = userPreampClamped
            cachedBassShelfDb = rawBass
            cachedTrebleShelfDb = rawTreble
            cachedEqEnabled = cfg.eqEnabled
            cachedBassStrength = clampedBass
        }

        cachedSampleRate = sr
    }

    private fun applyEqAndToneShelves(
        buffer: FloatArray,
        frameCount: Int,
        cfg: SonoraDspSnapshot,
        sr: Int,
        alpha: Float
    ) {
        val targetEqWet = if (cfg.eqEnabled) 1f else 0f
        val targetAutoEqWet = if (cfg.autoEqEnabled && cfg.autoEqFilters.isNotEmpty()) 1f else 0f
        val targetPreamp = if (cfg.eqEnabled || targetAutoEqWet > 0f || targetBassDrive > 0.001f) {
            targetEqPreampLinear
        } else {
            1.0f
        }
        val targetNightMix = if (cfg.eqEnabled && cfg.nightModeCompression) 1f else 0f

        var anyBandActiveOrMoving = false
        for (b in 0 until EQ_BAND_COUNT) {
            val dynOff = if (cfg.eqEnabled) dynamicOffsetsScratch[b] else 0f
            val effectiveTarget = (targetCalibratedGains[b] + dynOff)
                .coerceIn(EqualizerCalibration.MIN_GAIN_DB, EqualizerCalibration.MAX_GAIN_DB)
            dynamicAppliedGains[b] = effectiveTarget
            if (bandActive[b] ||
                abs(effectiveTarget - smoothedCalibratedGains[b]) > 0.002f ||
                abs(targetBandQ[b] - smoothedBandQ[b]) > 0.002f
            ) {
                anyBandActiveOrMoving = true
            }
        }

        val toneShelfActiveOrMoving = toneBassActive || toneTrebleActive ||
            abs(targetToneBassDb - smoothedToneBassDb) > 0.005f ||
            abs(targetToneTrebleDb - smoothedToneTrebleDb) > 0.005f
        val autoEqInactive = targetAutoEqWet < 0.0002f && smoothedAutoEqWet < 0.0002f && aeXfadeRemaining <= 0
        val preampNeutral = abs(targetPreamp - 1.0f) < 0.0002f && abs(smoothedEqPreampLinear - 1.0f) < 0.0002f
        val nightCompInactive = targetNightMix < 0.0002f && smoothedNightCompMix < 0.0002f

        // Bit-exact fast path when all EQ/Tone/AutoEq/Preamp stages are flat/off
        if (!anyBandActiveOrMoving && !toneShelfActiveOrMoving && autoEqInactive && preampNeutral && nightCompInactive) {
            smoothedEqWet = targetEqWet
            smoothedAutoEqWet = 0f
            smoothedEqPreampLinear = 1.0f
            smoothedNightCompMix = 0f
            nightCompEnv = 0f
            return
        }

        val nightAttack = (1.0 - exp(-1.0 / (0.010 * sr.toDouble()))).toFloat().coerceIn(0.001f, 0.25f)
        val nightRelease = (1.0 - exp(-1.0 / (0.160 * sr.toDouble()))).toFloat().coerceIn(0.00005f, 0.03f)
        val nightThreshold = 0.125f

        val subBlockSize = 32
        var blockStart = 0
        while (blockStart < frameCount) {
            val blockLen = (frameCount - blockStart).coerceAtMost(subBlockSize)
            val blockAlpha = (1.0 - exp(-blockLen.toDouble() / (0.018 * sr.toDouble())))
                .toFloat()
                .coerceIn(0.002f, 0.5f)

            var anyEqActive = false
            for (b in 0 until EQ_BAND_COUNT) {
                val targetG = dynamicAppliedGains[b]
                val targetQ = targetBandQ[b]
                val diffG = targetG - smoothedCalibratedGains[b]
                val diffQ = targetQ - smoothedBandQ[b]
                if (abs(diffG) > 0.002f || abs(diffQ) > 0.002f) {
                    val nextG = smoothedCalibratedGains[b] + blockAlpha * diffG
                    val nextQ = smoothedBandQ[b] + blockAlpha * diffQ
                    if (abs(nextG) < 0.01f && abs(targetG) < 0.01f) {
                        smoothedCalibratedGains[b] = 0f
                        smoothedBandQ[b] = targetQ
                    } else {
                        smoothedCalibratedGains[b] = nextG
                        smoothedBandQ[b] = nextQ
                    }
                    updateSingleEqBandCoefficients(b, smoothedCalibratedGains[b], smoothedBandQ[b], sr)
                }
                if (bandActive[b]) anyEqActive = true
            }

            // Smoothly update dedicated Bass & Treble shelving coefficients
            val diffBass = targetToneBassDb - smoothedToneBassDb
            val diffTreble = targetToneTrebleDb - smoothedToneTrebleDb
            if (abs(diffBass) > 0.005f || abs(diffTreble) > 0.005f) {
                smoothedToneBassDb += blockAlpha * diffBass
                smoothedToneTrebleDb += blockAlpha * diffTreble
                if (abs(smoothedToneBassDb) < 0.01f && abs(targetToneBassDb) < 0.01f) smoothedToneBassDb = 0f
                if (abs(smoothedToneTrebleDb) < 0.01f && abs(targetToneTrebleDb) < 0.01f) smoothedToneTrebleDb = 0f
                updateToneShelfCoefficients(smoothedToneBassDb, smoothedToneTrebleDb, sr)
            }

            val blockEnd = blockStart + blockLen
            for (f in blockStart until blockEnd) {
                smoothedEqWet += alpha * (targetEqWet - smoothedEqWet)
                smoothedAutoEqWet += alpha * (targetAutoEqWet - smoothedAutoEqWet)
                smoothedEqPreampLinear += alpha * (targetPreamp - smoothedEqPreampLinear)
                smoothedNightCompMix += alpha * (targetNightMix - smoothedNightCompMix)

                val lIdx = f * 2
                val rIdx = lIdx + 1
                val dryL = buffer[lIdx]
                val dryR = buffer[rIdx]
                val preampD = smoothedEqPreampLinear.toDouble()
                var sL = dryL.toDouble() * preampD
                var sR = dryR.toDouble() * preampD

                // Stage 1A: AutoEq Parametric Headphone Calibration (PK / LSC / HSC, dual-bank crossfade)
                val autoWet = smoothedAutoEqWet
                if (autoWet > 0.0002f || aeXfadeRemaining > 0) {
                    val inAutoL = sL
                    val inAutoR = sR
                    val aeOutL: Double
                    val aeOutR: Double
                    if (aeXfadeRemaining > 0 && aeXfadeTotal > 0) {
                        val outBank = 1 - aeActiveBank
                        val oldL = processAutoEqBankL(outBank, inAutoL)
                        val oldR = processAutoEqBankR(outBank, inAutoR)
                        val newL = processAutoEqBankL(aeActiveBank, inAutoL)
                        val newR = processAutoEqBankR(aeActiveBank, inAutoR)
                        val progress = 1.0 - (aeXfadeRemaining.toDouble() / aeXfadeTotal.toDouble())
                        aeXfadeRemaining--
                        val fade = (0.5 - 0.5 * cos(PI * progress)).coerceIn(0.0, 1.0)
                        aeOutL = oldL + fade * (newL - oldL)
                        aeOutR = oldR + fade * (newR - oldR)
                    } else {
                        aeOutL = processAutoEqBankL(aeActiveBank, inAutoL)
                        aeOutR = processAutoEqBankR(aeActiveBank, inAutoR)
                    }
                    val w = autoWet.toDouble()
                    sL = inAutoL + w * (aeOutL - inAutoL)
                    sR = inAutoR + w * (aeOutR - inAutoR)
                }

                // Stage 1B: 10-Band Calibrated EQ + Dedicated Bass/Treble Tone Shelves + Night Mode DRC
                val eqOnlyWet = smoothedEqWet
                var mixedL = sL
                var mixedR = sR
                if (eqOnlyWet > 0.0002f) {
                    var l = sL
                    var r = sR

                    if (anyEqActive) {
                        for (b in 0 until EQ_BAND_COUNT) {
                            if (!bandActive[b]) continue
                            val outL = b0[b] * l + eqZ1L[b]
                            var nextZ1L = b1[b] * l - a1[b] * outL + eqZ2L[b]
                            var nextZ2L = b2[b] * l - a2[b] * outL
                            if (abs(nextZ1L) < 1e-20) nextZ1L = 0.0
                            if (abs(nextZ2L) < 1e-20) nextZ2L = 0.0
                            if (outL.isFinite() && nextZ1L.isFinite() && nextZ2L.isFinite()) {
                                eqZ1L[b] = nextZ1L; eqZ2L[b] = nextZ2L; l = outL
                            } else {
                                eqZ1L[b] = 0.0; eqZ2L[b] = 0.0
                            }

                            val outR = b0[b] * r + eqZ1R[b]
                            var nextZ1R = b1[b] * r - a1[b] * outR + eqZ2R[b]
                            var nextZ2R = b2[b] * r - a2[b] * outR
                            if (abs(nextZ1R) < 1e-20) nextZ1R = 0.0
                            if (abs(nextZ2R) < 1e-20) nextZ2R = 0.0
                            if (outR.isFinite() && nextZ1R.isFinite() && nextZ2R.isFinite()) {
                                eqZ1R[b] = nextZ1R; eqZ2R[b] = nextZ2R; r = outR
                            } else {
                                eqZ1R[b] = 0.0; eqZ2R[b] = 0.0
                            }
                        }
                    }

                    // Dedicated Bass Low-Shelf (105 Hz)
                    if (toneBassActive) {
                        val outL = toneBassB0 * l + toneBassZ1L
                        val n1L = toneBassB1 * l - toneBassA1 * outL + toneBassZ2L
                        val n2L = toneBassB2 * l - toneBassA2 * outL
                        if (outL.isFinite() && n1L.isFinite() && n2L.isFinite()) {
                            toneBassZ1L = if (abs(n1L) < 1e-20) 0.0 else n1L
                            toneBassZ2L = if (abs(n2L) < 1e-20) 0.0 else n2L
                            l = outL
                        } else {
                            toneBassZ1L = 0.0; toneBassZ2L = 0.0
                        }

                        val outR = toneBassB0 * r + toneBassZ1R
                        val n1R = toneBassB1 * r - toneBassA1 * outR + toneBassZ2R
                        val n2R = toneBassB2 * r - toneBassA2 * outR
                        if (outR.isFinite() && n1R.isFinite() && n2R.isFinite()) {
                            toneBassZ1R = if (abs(n1R) < 1e-20) 0.0 else n1R
                            toneBassZ2R = if (abs(n2R) < 1e-20) 0.0 else n2R
                            r = outR
                        } else {
                            toneBassZ1R = 0.0; toneBassZ2R = 0.0
                        }
                    }

                    // Dedicated Treble High-Shelf (8 kHz)
                    if (toneTrebleActive) {
                        val outL = toneTrebleB0 * l + toneTrebleZ1L
                        val n1L = toneTrebleB1 * l - toneTrebleA1 * outL + toneTrebleZ2L
                        val n2L = toneTrebleB2 * l - toneTrebleA2 * outL
                        if (outL.isFinite() && n1L.isFinite() && n2L.isFinite()) {
                            toneTrebleZ1L = if (abs(n1L) < 1e-20) 0.0 else n1L
                            toneTrebleZ2L = if (abs(n2L) < 1e-20) 0.0 else n2L
                            l = outL
                        } else {
                            toneTrebleZ1L = 0.0; toneTrebleZ2L = 0.0
                        }

                        val outR = toneTrebleB0 * r + toneTrebleZ1R
                        val n1R = toneTrebleB1 * r - toneTrebleA1 * outR + toneTrebleZ2R
                        val n2R = toneTrebleB2 * r - toneTrebleA2 * outR
                        if (outR.isFinite() && n1R.isFinite() && n2R.isFinite()) {
                            toneTrebleZ1R = if (abs(n1R) < 1e-20) 0.0 else n1R
                            toneTrebleZ2R = if (abs(n2R) < 1e-20) 0.0 else n2R
                            r = outR
                        } else {
                            toneTrebleZ1R = 0.0; toneTrebleZ2R = 0.0
                        }
                    }

                    // Smooth Night Mode Dynamic Range Compression
                    if (smoothedNightCompMix > 0.0005f) {
                        val peak = maxOf(abs(l.toFloat()), abs(r.toFloat()))
                        val coeff = if (peak > nightCompEnv) nightAttack else nightRelease
                        nightCompEnv += coeff * (peak - nightCompEnv)
                        if (nightCompEnv < 1e-6f) nightCompEnv = 0f

                        val compGain = if (nightCompEnv > nightThreshold) {
                            val ratioPow = (nightCompEnv / nightThreshold).toDouble().pow(-0.6875).toFloat()
                            ratioPow.coerceIn(0.28f, 1.0f)
                        } else {
                            1.0f
                        }
                        val nightScale = (1.0f + smoothedNightCompMix * (compGain * 1.18f - 1.0f)).toDouble()
                        l *= nightScale
                        r *= nightScale
                    }

                    val w = eqOnlyWet.toDouble()
                    mixedL = sL + w * (l - sL)
                    mixedR = sR + w * (r - sR)
                }

                buffer[lIdx] = mixedL.toFloat()
                buffer[rIdx] = mixedR.toFloat()
            }
            blockStart = blockEnd
        }
    }

    private fun resolveReverbParams(preset: Short): Triple<Float, Float, Float> {
        return when (preset) {
            PresetReverb.PRESET_NONE -> Triple(0f, 0.22f, 0.38f)
            PresetReverb.PRESET_SMALLROOM -> Triple(0.13f, 0.24f, 0.42f)
            PresetReverb.PRESET_MEDIUMROOM -> Triple(0.17f, 0.28f, 0.36f)
            PresetReverb.PRESET_LARGEROOM -> Triple(0.21f, 0.33f, 0.32f)
            PresetReverb.PRESET_MEDIUMHALL -> Triple(0.24f, 0.37f, 0.28f)
            PresetReverb.PRESET_LARGEHALL -> Triple(0.27f, 0.42f, 0.24f)
            PresetReverb.PRESET_PLATE -> Triple(0.21f, 0.32f, 0.50f)
            else -> Triple(0.15f, 0.26f, 0.36f)
        }
    }

    private fun resolveReverbScale(preset: Short): Float = when (preset) {
        PresetReverb.PRESET_SMALLROOM -> 0.45f
        PresetReverb.PRESET_MEDIUMROOM -> 0.65f
        PresetReverb.PRESET_LARGEROOM -> 0.85f
        PresetReverb.PRESET_MEDIUMHALL -> 1.05f
        PresetReverb.PRESET_LARGEHALL -> 1.30f
        PresetReverb.PRESET_PLATE -> 0.75f
        else -> 0.60f
    }

    private fun readLinearReverbTap(buf: FloatArray, writeIdx: Int, delaySamples: Float): Float {
        val intPart = delaySamples.toInt()
        val frac = delaySamples - intPart
        val s0 = buf[(writeIdx - intPart) and revMask]
        val s1 = buf[(writeIdx - intPart - 1) and revMask]
        return s0 + frac * (s1 - s0)
    }

    private fun applyRoomReverb(
        buffer: FloatArray,
        frameCount: Int,
        cfg: SonoraDspSnapshot,
        sr: Int,
        alpha: Float,
        suppressByHall: Boolean = false
    ) {
        val effectivePreset = if (suppressByHall) PresetReverb.PRESET_NONE else cfg.reverbPreset
        val (targetWet, targetFb, targetDamp) = resolveReverbParams(effectivePreset)
        if (effectivePreset == PresetReverb.PRESET_NONE && smoothedReverbWet < 0.0002f) {
            smoothedReverbWet = 0f
            return
        }

        val roomScale = resolveReverbScale(effectivePreset)
        val targetTap1L = ((0.0297f * roomScale) * sr).coerceIn(64f, 30000f)
        val targetTap2L = ((0.0419f * roomScale) * sr).coerceIn(96f, 31000f)
        val targetTap1R = ((0.0313f * roomScale) * sr).coerceIn(64f, 30000f)
        val targetTap2R = ((0.0443f * roomScale) * sr).coerceIn(96f, 31000f)

        for (f in 0 until frameCount) {
            smoothedReverbWet += alpha * (targetWet - smoothedReverbWet)
            smoothedReverbFeedback += alpha * (targetFb - smoothedReverbFeedback)
            smoothedReverbDamping += alpha * (targetDamp - smoothedReverbDamping)

            // Smooth slew-limited tap transitions prevent loud clicks when switching reverb presets
            smoothedRevTap1L += ((targetTap1L - smoothedRevTap1L) * alpha).coerceIn(-0.4f, 0.4f)
            smoothedRevTap2L += ((targetTap2L - smoothedRevTap2L) * alpha).coerceIn(-0.4f, 0.4f)
            smoothedRevTap1R += ((targetTap1R - smoothedRevTap1R) * alpha).coerceIn(-0.4f, 0.4f)
            smoothedRevTap2R += ((targetTap2R - smoothedRevTap2R) * alpha).coerceIn(-0.4f, 0.4f)

            val lIdx = f * 2
            val rIdx = lIdx + 1
            val dryL = buffer[lIdx]
            val dryR = buffer[rIdx]

            val rL = 0.55f * readLinearReverbTap(revBufL, revWriteIdx, smoothedRevTap1L) +
                0.45f * readLinearReverbTap(revBufR, revWriteIdx, smoothedRevTap2L)
            val rR = 0.55f * readLinearReverbTap(revBufR, revWriteIdx, smoothedRevTap1R) +
                0.45f * readLinearReverbTap(revBufL, revWriteIdx, smoothedRevTap2R)

            revLpL += smoothedReverbDamping * (rL - revLpL)
            revLpR += smoothedReverbDamping * (rR - revLpR)
            if (abs(revLpL) < 1e-20f) revLpL = 0f
            if (abs(revLpR) < 1e-20f) revLpR = 0f

            revBufL[revWriteIdx] = (dryL + revLpL * smoothedReverbFeedback).coerceIn(-2f, 2f)
            revBufR[revWriteIdx] = (dryR + revLpR * smoothedReverbFeedback).coerceIn(-2f, 2f)
            revWriteIdx = (revWriteIdx + 1) and revMask

            val wet = smoothedReverbWet
            val dryGain = 1.0f - wet * 0.25f
            buffer[lIdx] = dryL * dryGain + revLpL * wet
            buffer[rIdx] = dryR * dryGain + revLpR * wet
        }
    }

    private fun computeTargetOutputGains(cfg: SonoraDspSnapshot, volScale: Float): Pair<Float, Float> {
        val sc = cfg.spatialConfig
        val eqBal = if (cfg.eqEnabled && cfg.eqBalance.isFinite()) cfg.eqBalance.coerceIn(-1.0f, 1.0f) else 0f
        val spatialBal = sc.channelBalance.coerceIn(-1.0f, 1.0f)
        val combinedBalance = (eqBal + spatialBal).coerceIn(-1.0f, 1.0f)

        var balL = if (combinedBalance > 0f) (1.0f - combinedBalance) else 1.0f
        var balR = if (combinedBalance < 0f) (1.0f + combinedBalance) else 1.0f

        val dedicatedSpatialActive = cfg.cinematic8dConfig.enabled || cfg.spatial360Config.enabled
        if (!dedicatedSpatialActive && sc.isEnabled) {
            val posX = sc.listenerX.coerceIn(-1f, 1f)
            if (posX > 0f) balL *= (1.0f - posX * 0.35f)
            else if (posX < 0f) balR *= (1.0f - abs(posX) * 0.35f)
        }

        if (abs(combinedBalance) < 0.01f && (dedicatedSpatialActive || abs(sc.listenerX) < 0.05f)) {
            balL = balL.coerceAtLeast(0.99f)
            balR = balR.coerceAtLeast(0.99f)
        }

        val boostDb = cfg.volumeBoostDb.coerceIn(0f, 10f)
        val boostLinear = 10.0.pow(boostDb.toDouble() / 20.0).toFloat()
        val eqOutGain = if (cfg.eqEnabled && cfg.eqOutputGainLinear.isFinite()) {
            cfg.eqOutputGainLinear.coerceIn(0f, 3.2f)
        } else {
            1.0f
        }

        val totalGain = boostLinear * eqOutGain * volScale
        return (balL * totalGain) to (balR * totalGain)
    }

    private fun applyFinalMixAndLimiter(
        buffer: FloatArray,
        frameCount: Int,
        cfg: SonoraDspSnapshot,
        sr: Int,
        volScale: Float,
        targetBypassWet: Float,
        alpha: Float
    ) {
        val (targetGainL, targetGainR) = computeTargetOutputGains(cfg, volScale)

        val limActive = cfg.limiterEnabled
        val limThreshDb = if (cfg.limiterThresholdDb.isFinite()) cfg.limiterThresholdDb.coerceIn(-12f, -0.1f) else -0.8f
        val limThreshold = 10.0.pow(limThreshDb.toDouble() / 20.0).toFloat().coerceIn(0.25f, 0.985f)
        val limAttackSec = (if (cfg.limiterAttackMs.isFinite()) cfg.limiterAttackMs.coerceIn(0.1f, 10f) else 0.4f) / 1000.0
        val limReleaseSec = (if (cfg.limiterReleaseMs.isFinite()) cfg.limiterReleaseMs.coerceIn(15f, 400f) else 65f) / 1000.0
        val limAttack = (1.0 - exp(-1.0 / (limAttackSec * sr.toDouble()))).toFloat().coerceIn(0.005f, 0.95f)
        val limRelease = (1.0 - exp(-1.0 / (limReleaseSec * sr.toDouble()))).toFloat().coerceIn(0.00002f, 0.08f)

        var minLimGain = 1.0f

        for (f in 0 until frameCount) {
            smoothedBypassWet += alpha * (targetBypassWet - smoothedBypassWet)
            smoothedGainL += alpha * (targetGainL - smoothedGainL)
            smoothedGainR += alpha * (targetGainR - smoothedGainR)
            val ramp = nextFadeInMultiplier()

            val lIdx = f * 2
            val rIdx = lIdx + 1
            val dryL = bypassScratch[lIdx] * volScale
            val dryR = bypassScratch[rIdx] * volScale

            val preL = buffer[lIdx] * smoothedGainL
            val preR = buffer[rIdx] * smoothedGainR

            val stereoPeak = maxOf(abs(preL), abs(preR))
            val envCoeff = if (stereoPeak > limiterEnv) limAttack else limRelease
            limiterEnv += envCoeff * (stereoPeak - limiterEnv)
            if (limiterEnv < 1e-6f) limiterEnv = 0f

            val limGain = if (limActive && limiterEnv > limThreshold) {
                // Tight soft-knee ceiling so configured threshold (e.g. -6 dB = 0.501) is strictly honored
                val kneeMargin = minOf(0.025f, (0.985f - limThreshold).coerceAtLeast(0.005f))
                val excess = (limiterEnv - limThreshold) / (kneeMargin * 3.0f)
                val targetLevel = limThreshold + kneeMargin * tanh(excess.toDouble()).toFloat()
                (targetLevel / limiterEnv).coerceIn(0.05f, 1.0f)
            } else {
                1.0f
            }
            if (limGain < minLimGain) minLimGain = limGain

            val processedL = safetyCeiling(preL * limGain)
            val processedR = safetyCeiling(preR * limGain)

            val wet = smoothedBypassWet
            val outL = (dryL + wet * (processedL - dryL)) * ramp
            val outR = (dryR + wet * (processedR - dryR)) * ramp

            buffer[lIdx] = if (outL.isFinite()) outL.coerceIn(-0.995f, 0.995f) else 0f
            buffer[rIdx] = if (outR.isFinite()) outR.coerceIn(-0.995f, 0.995f) else 0f
        }

        lastLimiterGainReductionDb = if (limActive && minLimGain < 0.999f) {
            (-20.0 * log10(minLimGain.toDouble())).toFloat().coerceIn(0f, 36f)
        } else {
            0f
        }
    }

    private fun safetyCeiling(x: Float): Float {
        if (!x.isFinite()) return 0f
        val absX = abs(x)
        if (absX <= 0.96f) return x
        val excess = (absX - 0.96f) / 0.04f
        val limited = 0.96f + 0.032f * tanh(excess.toDouble()).toFloat()
        return if (x >= 0f) limited else -limited
    }
}
