package com.example.audio

import com.example.equalizer.BiquadFilter
import com.example.model.AroundSpatialConfig
import com.example.model.Cinematic8DConfig
import com.example.model.HallSpatialConfig
import com.example.model.HeadphoneSpatialStudioConfig
import com.example.model.OrbitSpatialConfig
import com.example.model.Spatial360Config
import com.example.model.SpatialAudioConfig
import com.example.model.SpatialEngineMode
import com.example.model.SpatialTelemetry
import com.example.model.WideSpatialConfig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Shared Headphone-First Binaural Spatial Audio DSP Engine for MAYUR Audio Studio.
 *
 * Implements four mutually exclusive, genuinely distinct spatial listening modes:
 * 1. **Orbit** (Moving Spatial Mode): Smooth 360° circular motion around the listener's head on the
 *    sample clock (exact 10.0s default full revolution at speed = 1.0x), using analytical
 *    Woodworth-Schlosberg ITD (cubic Hermite fractional delay), Brown-Duda spherical-head shadow
 *    ILD, front/back pinna spectral cue, equal-power loudness normalization, and anchored bass.
 * 2. **Around** (Stationary Surrounding Soundstage): Anchors lead vocals naturally in front,
 *    preserves natural L/R panned instrument direction while projecting side elements outward,
 *    wraps symmetric-time cross-wall lateral & rear-pinna early reflections plus 2-stage Schroeder
 *    all-pass diffused ambience around/behind the listener, and leaves sub-bass (<140 Hz) untouched.
 * 3. **Wide** (Expanded Spacious Soundstage): Frequency-selective upper-band (>140 Hz) stereo
 *    width expansion with 100% mono-compatible side-only all-pass micro-separation (`+dS`/`-dS`),
 *    real-time stereo phase-correlation safety guard, subtle externalization crossfeed, minimal
 *    artificial reverb, rock-solid center vocals, and untouched sub-bass punch.
 * 4. **Hall** (Concert Hall Acoustic Environment): Delegates to [ConcertHallReverbDsp] (2nd-order
 *    185 Hz bass HPF, 0..80 ms pre-delay, 8-tap early reflections, 4-channel normalized Hadamard
 *    FDN with physics-based RT60 & per-line HF damping) and signals reverb ownership so duplicate
 *    EQ/Room reverb is automatically bypassed.
 *
 * Acoustic integrity notes:
 * - Binaural directional cues use an **analytical spherical-head HRTF approximation** (Woodworth
 *   1938 ITD + Brown & Duda 1998 head-shadow ILD + first-order pinna front-back spectral cue),
 *   NOT measured personalized SOFA/KEMAR HRIR datasets.
 * - All 4 modes share a 2nd-order Linkwitz-Riley 140 Hz stereo crossover (`LP - HP` exact all-pass
 *   unity sum) so sub-bass weight and kick impact remain phase-coherent and intact.
 * - Strictly zero heap allocations inside [processBlock]. Isolated fail-safe boundary preserves
 *   dry audio and Equalizer output on any numerical anomaly.
 */
class SpatialAudioDspEngine {

    companion object {
        private const val TWO_PI = 2.0 * PI
        private const val HEAD_RADIUS_M = 0.0875
        private const val SPEED_OF_SOUND_MS = 343.0
        private const val MAX_ITD_SEC = 0.00058 // ~0.58 ms natural wide spherical-head ITD cap
        private const val BASS_CROSSOVER_HZ = 140.0

        private const val ITD_BUF_SIZE = 4096
        private const val ITD_BUF_MASK = ITD_BUF_SIZE - 1

        // 16384 samples = >85 ms even at 192 kHz (supports Around 42 ms rear reflections cleanly)
        private const val REFL_BUF_SIZE = 16384
        private const val REFL_BUF_MASK = REFL_BUF_SIZE - 1

        // Lateral & rear reflection arrival times for Around mode (seconds).
        // Symmetric lateral tap times preserve exact center-vocal L/R balance while cross-wall
        // channel coupling + coprime Schroeder all-pass ambience decorrelate the surrounding field.
        private val AROUND_ER_SEC_L = doubleArrayOf(0.0113, 0.0203, 0.0317)
        private val AROUND_ER_SEC_R = doubleArrayOf(0.0113, 0.0203, 0.0317)
        private val AROUND_REAR_SEC_L = doubleArrayOf(0.0251, 0.0397)
        private val AROUND_REAR_SEC_R = doubleArrayOf(0.0259, 0.0409)
    }

    // Dedicated Mode 4 Concert Hall reverb engine
    private val concertHallDsp = ConcertHallReverbDsp()

    // Shared 2nd-order Linkwitz-Riley 140 Hz stereo crossover (exact all-pass sum: LP - HP)
    private val lrLpCoeffs = DoubleArray(5)
    private val lrHpCoeffs = DoubleArray(5)
    private var lrLpZ1L = 0.0; private var lrLpZ2L = 0.0
    private var lrLpZ1R = 0.0; private var lrLpZ2R = 0.0
    private var lrHpZ1L = 0.0; private var lrHpZ2L = 0.0
    private var lrHpZ1R = 0.0; private var lrHpZ2R = 0.0

    // Orbit ITD causal ring buffers (mid/high band)
    private val orbitItdBufL = FloatArray(ITD_BUF_SIZE)
    private val orbitItdBufR = FloatArray(ITD_BUF_SIZE)
    private var orbitItdWriteIdx = 0

    // Orbit head-shadow, front presence, rear pinna (LPF + 7.2 kHz notch), HF harshness split,
    // phase-safe stage pre-widening all-pass, and dynamic out-of-head early reflection states
    private var orbitShadowLpL = 0.0; private var orbitShadowLpR = 0.0
    private var orbitPresenceLpL = 0.0; private var orbitPresenceLpR = 0.0
    private var orbitRearPinnaLpL = 0.0; private var orbitRearPinnaLpR = 0.0
    private val orbitRearNotchCoeffs = DoubleArray(5)
    private var orbitRearNotchActive = false
    private var orbitRearNotchZ1L = 0.0; private var orbitRearNotchZ2L = 0.0
    private var orbitRearNotchZ1R = 0.0; private var orbitRearNotchZ2R = 0.0
    private var orbitHfSplitLpL = 0.0; private var orbitHfSplitLpR = 0.0
    private var orbitSideAp1Z = 0.0; private var orbitSideAp2Z = 0.0
    private var orbitCfLpL = 0.0; private var orbitCfLpR = 0.0
    private var orbitLatReflLpL = 0.0; private var orbitLatReflLpR = 0.0
    private var orbitRearReflLpL = 0.0; private var orbitRearReflLpR = 0.0

    // Around & Wide shared reflection / crossfeed ring buffers
    private val stageBufL = FloatArray(REFL_BUF_SIZE)
    private val stageBufR = FloatArray(REFL_BUF_SIZE)
    private var stageWriteIdx = 0

    // Around mode: outward side-band HPF + micro-ITD + lateral/rear reflection filters + 2-stage all-pass ambience
    private var aroundSideHpState = 0.0
    private val aroundSideItdBuf = FloatArray(256)
    private var aroundSideItdIdx = 0
    private var aroundCfLpL = 0.0; private var aroundCfLpR = 0.0
    private var aroundLatLpL = 0.0; private var aroundLatLpR = 0.0
    private var aroundRearLpL = 0.0; private var aroundRearLpR = 0.0
    private var aroundApBufL = arrayOf(FloatArray(353), FloatArray(619))
    private var aroundApBufR = arrayOf(FloatArray(379), FloatArray(653))
    private val aroundApIdxL = IntArray(2)
    private val aroundApIdxR = IntArray(2)
    private var aroundAmbFbL = 0.0; private var aroundAmbFbR = 0.0

    // Wide mode: mono-compatible side-only all-pass micro-separation + externalization crossfeed + phase correlation guard
    private var wideSideAp1Z = 0.0
    private var wideSideAp2Z = 0.0
    private var wideCfLpL = 0.0; private var wideCfLpR = 0.0
    private var wideAirLpL = 0.0; private var wideAirLpR = 0.0
    private var corrNumEma = 1.0
    private var corrPowLEma = 1.0
    private var corrPowREma = 1.0
    private var smoothedCorrGuard = 1.0

    // Sample-accurate Orbit angular phase integrator
    private var azimuthDouble = 0.0
    private var smoothedOmegaRadPerSample = 0.0
    private var wasOrbitRunning = false

    // Click-free per-mode crossfade envelopes
    private var mixOrbit = 0f
    private var mixAround = 0f
    private var mixWide = 0f
    private var mixHall = 0f

    // Smoothed live DSP parameters (zero clicks while adjusting knobs)
    private var smoothedOrbitDelayL = 1.0
    private var smoothedOrbitDelayR = 1.0
    private var smoothedOrbitGainL = 1.0
    private var smoothedOrbitGainR = 1.0
    private var smoothedOrbitShadowL = 0.0
    private var smoothedOrbitShadowR = 0.0
    private var smoothedOrbitRear = 0.0
    private var smoothedOrbitFrontCue = 0.0
    private var smoothedOrbitDepth = 0.45
    private var smoothedOrbitWidth = 1.0
    private var smoothedOrbitCorrGuard = 1.0

    private var smoothedAroundSurround = 0.68
    private var smoothedAroundFrontSide = 0.50
    private var smoothedAroundAmbience = 0.36
    private var smoothedAroundDepth = 0.50
    private var smoothedAroundRefl = 0.45

    private var smoothedWideWidth = 0.65
    private var smoothedWideSep = 0.55
    private var smoothedWideDepth = 0.40
    private var smoothedWideIntensity = 0.70

    private var configuredSr = 44100
    private var initialized = false

    // Reusable dry backup buffer for isolated spatial fail-safe
    private var stageDryBackup = FloatArray(8192)

    // Live atomic telemetry snapshot read by UI & AudioEngine
    @Volatile var currentAzimuthRad: Float = 0f
        private set
    @Volatile var activeMode: SpatialEngineMode = SpatialEngineMode.OFF
        private set
    @Volatile var lastOrbitPeriodSec: Float = OrbitSpatialConfig.DEFAULT_ROTATION_PERIOD_SEC
        private set
    @Volatile var lastEffectiveIntensity: Float = 0f
        private set
    @Volatile var lastLeftGain: Float = 1f
        private set
    @Volatile var lastRightGain: Float = 1f
        private set
    @Volatile var lastFrontBackFactor: Float = 0f
        private set
    @Volatile var lastHrtfActive: Boolean = false
        private set
    @Volatile var lastHeadphoneOutputActive: Boolean = true
        private set
    @Volatile var lastSpeakerBypassed: Boolean = false
        private set
    @Volatile var lastHallOwnsReverb: Boolean = false
        private set
    @Volatile var lastPhaseCorrelation: Float = 1f
        private set
    @Volatile var lastRotationPaused: Boolean = false
        private set
    @Volatile var spatialSafetyBypassed: Boolean = false
        private set
    @Volatile var lastSpatialDiagnostic: String? = null
        private set

    init {
        configureSampleRate(44100)
    }

    fun configureSampleRate(sampleRate: Int) {
        val sr = sampleRate.coerceIn(8000, 192000)
        configuredSr = sr
        computeLinkwitzRiley2ndOrder(sr, BASS_CROSSOVER_HZ, lrLpCoeffs, isHighPass = false)
        computeLinkwitzRiley2ndOrder(sr, BASS_CROSSOVER_HZ, lrHpCoeffs, isHighPass = true)
        orbitRearNotchActive = BiquadFilter.computePeakingCoefficients(
            centerFrequencyHz = 7200.0,
            gainDb = -3.6,
            qFactor = 1.55,
            sampleRateHz = sr.toDouble(),
            outCoeffs = orbitRearNotchCoeffs,
            offset = 0
        )

        val scale = sr / 44100.0
        aroundApBufL = arrayOf(
            FloatArray((353 * scale).toInt().coerceIn(64, 4096)),
            FloatArray((619 * scale).toInt().coerceIn(96, 6144))
        )
        aroundApBufR = arrayOf(
            FloatArray((379 * scale).toInt().coerceIn(64, 4096)),
            FloatArray((653 * scale).toInt().coerceIn(96, 6144))
        )
        aroundApIdxL.fill(0)
        aroundApIdxR.fill(0)
        concertHallDsp.configureSampleRate(sr)
    }

    private fun computeLinkwitzRiley2ndOrder(
        sr: Int,
        freqHz: Double,
        out: DoubleArray,
        isHighPass: Boolean
    ) {
        val f = freqHz.coerceIn(40.0, sr * 0.42)
        val w0 = TWO_PI * f / sr.toDouble()
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        // Q = 0.5 yields 2nd-order Linkwitz-Riley (-6 dB at fc; LP - HP = exact 0 dB all-pass sum)
        val alpha = sinW0 / (2.0 * 0.5)
        val a0 = 1.0 + alpha
        if (!isHighPass) {
            out[0] = ((1.0 - cosW0) * 0.5) / a0
            out[1] = (1.0 - cosW0) / a0
            out[2] = ((1.0 - cosW0) * 0.5) / a0
        } else {
            out[0] = ((1.0 + cosW0) * 0.5) / a0
            out[1] = -(1.0 + cosW0) / a0
            out[2] = ((1.0 + cosW0) * 0.5) / a0
        }
        out[3] = (-2.0 * cosW0) / a0
        out[4] = (1.0 - alpha) / a0
    }

    fun reset(preserveAngle: Boolean = false) {
        resetDelayAndFilterStates(preserveAngle = preserveAngle)
        concertHallDsp.reset()
        mixOrbit = 0f
        mixAround = 0f
        mixWide = 0f
        mixHall = 0f
        initialized = false
        spatialSafetyBypassed = false
        lastSpatialDiagnostic = null
    }

    private fun resetDelayAndFilterStates(preserveAngle: Boolean) {
        lrLpZ1L = 0.0; lrLpZ2L = 0.0; lrLpZ1R = 0.0; lrLpZ2R = 0.0
        lrHpZ1L = 0.0; lrHpZ2L = 0.0; lrHpZ1R = 0.0; lrHpZ2R = 0.0
        orbitItdBufL.fill(0f); orbitItdBufR.fill(0f); orbitItdWriteIdx = 0
        orbitShadowLpL = 0.0; orbitShadowLpR = 0.0
        orbitPresenceLpL = 0.0; orbitPresenceLpR = 0.0
        orbitRearPinnaLpL = 0.0; orbitRearPinnaLpR = 0.0
        orbitRearNotchZ1L = 0.0; orbitRearNotchZ2L = 0.0
        orbitRearNotchZ1R = 0.0; orbitRearNotchZ2R = 0.0
        orbitHfSplitLpL = 0.0; orbitHfSplitLpR = 0.0
        orbitSideAp1Z = 0.0; orbitSideAp2Z = 0.0
        orbitCfLpL = 0.0; orbitCfLpR = 0.0
        orbitLatReflLpL = 0.0; orbitLatReflLpR = 0.0
        orbitRearReflLpL = 0.0; orbitRearReflLpR = 0.0
        smoothedOrbitWidth = 1.0
        smoothedOrbitCorrGuard = 1.0
        smoothedOrbitFrontCue = 0.0

        stageBufL.fill(0f); stageBufR.fill(0f); stageWriteIdx = 0
        aroundSideHpState = 0.0
        aroundSideItdBuf.fill(0f); aroundSideItdIdx = 0
        aroundCfLpL = 0.0; aroundCfLpR = 0.0
        aroundLatLpL = 0.0; aroundLatLpR = 0.0
        aroundRearLpL = 0.0; aroundRearLpR = 0.0
        aroundApBufL.forEach { it.fill(0f) }
        aroundApBufR.forEach { it.fill(0f) }
        aroundApIdxL.fill(0); aroundApIdxR.fill(0)
        aroundAmbFbL = 0.0; aroundAmbFbR = 0.0

        wideSideAp1Z = 0.0; wideSideAp2Z = 0.0
        wideCfLpL = 0.0; wideCfLpR = 0.0
        wideAirLpL = 0.0; wideAirLpR = 0.0
        corrNumEma = 1.0; corrPowLEma = 1.0; corrPowREma = 1.0; smoothedCorrGuard = 1.0

        if (!preserveAngle) {
            azimuthDouble = 0.0
            currentAzimuthRad = 0f
            smoothedOmegaRadPerSample = 0.0
            wasOrbitRunning = false
        }
    }

    fun getTelemetrySnapshot(): SpatialTelemetry = SpatialTelemetry(
        activeMode = activeMode,
        azimuthRad = currentAzimuthRad,
        orbitPeriodSec = lastOrbitPeriodSec,
        effectiveIntensity = lastEffectiveIntensity,
        leftGain = lastLeftGain,
        rightGain = lastRightGain,
        frontBackFactor = lastFrontBackFactor,
        hrtfActive = lastHrtfActive,
        headphoneOutputActive = lastHeadphoneOutputActive,
        speakerBypassed = lastSpeakerBypassed,
        hallOwnsReverb = lastHallOwnsReverb,
        phaseCorrelation = lastPhaseCorrelation,
        rotationPaused = lastRotationPaused,
        spatialSafetyBypassed = spatialSafetyBypassed,
        diagnosticMessage = lastSpatialDiagnostic
    )

    /**
     * Resolves the mutually exclusive active mode from the unified 4-mode config with
     * transparent backward compatibility for legacy Cinematic 8D / 360 Audio fields.
     */
    fun resolveEffectiveMode(
        studioConfig: HeadphoneSpatialStudioConfig,
        c8d: Cinematic8DConfig,
        s360: Spatial360Config,
        legacyOrbitEnabled: Boolean,
        legacySpatialConfig: SpatialAudioConfig,
        legacyVirtualizerStrength: Int
    ): SpatialEngineMode {
        if (studioConfig.activeMode != SpatialEngineMode.OFF) {
            return studioConfig.activeMode
        }
        return when {
            c8d.enabled || legacyOrbitEnabled -> SpatialEngineMode.ORBIT
            s360.enabled || legacySpatialConfig.isEnabled || legacyVirtualizerStrength > 10 -> SpatialEngineMode.AROUND
            else -> SpatialEngineMode.OFF
        }
    }

    /**
     * Processes an interleaved stereo floating-point PCM buffer in-place.
     * Strictly zero heap allocations and protected by an isolated fail-safe bypass.
     */
    fun processBlock(
        buffer: FloatArray,
        frameCount: Int,
        sampleRate: Int,
        studioConfig: HeadphoneSpatialStudioConfig,
        headphoneOutputActive: Boolean,
        c8d: Cinematic8DConfig,
        s360: Spatial360Config,
        legacyOrbitEnabled: Boolean,
        legacyOrbitSpeed: Float,
        legacyOrbitDepth: Float,
        legacySpatialConfig: SpatialAudioConfig,
        legacyVirtualizerStrength: Int,
        isTwsConnected: Boolean,
        fadeMs: Float
    ) {
        if (frameCount <= 0 || buffer.size < frameCount * 2) return
        val sr = sampleRate.coerceIn(8000, 192000)
        if (sr != configuredSr) configureSampleRate(sr)

        val requestedMode = resolveEffectiveMode(
            studioConfig = studioConfig,
            c8d = c8d,
            s360 = s360,
            legacyOrbitEnabled = legacyOrbitEnabled,
            legacySpatialConfig = legacySpatialConfig,
            legacyVirtualizerStrength = legacyVirtualizerStrength
        )

        val binauralPermitted = headphoneOutputActive || studioConfig.allowSpeakerPreview
        val speakerBypass = requestedMode != SpatialEngineMode.OFF && !binauralPermitted
        val effectiveMode = if (binauralPermitted) requestedMode else SpatialEngineMode.OFF

        activeMode = effectiveMode
        lastHeadphoneOutputActive = headphoneOutputActive
        lastSpeakerBypassed = speakerBypass
        lastHallOwnsReverb = effectiveMode == SpatialEngineMode.HALL

        val targetOrbitMix = if (effectiveMode == SpatialEngineMode.ORBIT) 1f else 0f
        val targetAroundMix = if (effectiveMode == SpatialEngineMode.AROUND) 1f else 0f
        val targetWideMix = if (effectiveMode == SpatialEngineMode.WIDE) 1f else 0f
        val targetHallMix = if (effectiveMode == SpatialEngineMode.HALL) 1f else 0f

        // Resolve effective per-mode configs (unified 4-mode config takes precedence, legacy fallback supported)
        val effOrbit = if (studioConfig.activeMode == SpatialEngineMode.ORBIT) {
            studioConfig.orbit
        } else if (c8d.enabled) {
            c8d.toOrbitConfig()
        } else if (legacyOrbitEnabled) {
            OrbitSpatialConfig(
                rotationSpeed = legacyOrbitSpeed.coerceIn(OrbitSpatialConfig.MIN_SPEED, OrbitSpatialConfig.MAX_SPEED),
                depth = legacyOrbitDepth.coerceIn(0f, 1f)
            )
        } else {
            studioConfig.orbit
        }

        val effAround = if (studioConfig.activeMode == SpatialEngineMode.AROUND) {
            studioConfig.around
        } else if (s360.enabled) {
            s360.toAroundConfig()
        } else {
            studioConfig.around
        }
        val effWide = studioConfig.wide
        val effHall = studioConfig.hall

        if (!initialized) {
            mixOrbit = targetOrbitMix
            mixAround = targetAroundMix
            mixWide = targetWideMix
            mixHall = targetHallMix
            smoothedOrbitDelayL = 1.0
            smoothedOrbitDelayR = 1.0
            smoothedOrbitGainL = 1.0
            smoothedOrbitGainR = 1.0
            smoothedOrbitShadowL = 0.0
            smoothedOrbitShadowR = 0.0
            smoothedOrbitRear = 0.0
            smoothedOrbitDepth = effOrbit.depth.toDouble()
            smoothedAroundSurround = effAround.surroundIntensity.toDouble()
            smoothedAroundFrontSide = effAround.frontToSideBalance.toDouble()
            smoothedAroundAmbience = effAround.roomAmbience.toDouble()
            smoothedAroundDepth = effAround.depth.toDouble()
            smoothedAroundRefl = effAround.reflectionLevel.toDouble()
            smoothedWideWidth = effWide.width.toDouble()
            smoothedWideSep = effWide.separation.toDouble()
            smoothedWideDepth = effWide.spatialDepth.toDouble()
            smoothedWideIntensity = effWide.intensity.toDouble()
            concertHallDsp.snapParameters(effHall)
            initialized = true
        }

        val totalTargetMix = targetOrbitMix + targetAroundMix + targetWideMix + targetHallMix
        val totalCurrentMix = mixOrbit + mixAround + mixWide + mixHall

        // Fast zero-overhead bypass when OFF and fully settled (keep crossover & Orbit ITD warm)
        if (totalTargetMix < 0.0005f && totalCurrentMix < 0.0005f) {
            mixOrbit = 0f; mixAround = 0f; mixWide = 0f; mixHall = 0f
            smoothedOmegaRadPerSample = 0.0
            wasOrbitRunning = false
            lastEffectiveIntensity = 0f
            lastLeftGain = 1f
            lastRightGain = 1f
            lastFrontBackFactor = 0f
            lastHrtfActive = false
            lastRotationPaused = false
            lastOrbitPeriodSec = effOrbit.rotationPeriodSeconds
            spatialSafetyBypassed = false
            // Keep delay lines silently updated for instant click-free future enable
            for (f in 0 until frameCount) {
                val idx = f * 2
                val l = buffer[idx]
                val r = buffer[idx + 1]
                orbitItdBufL[orbitItdWriteIdx] = l
                orbitItdBufR[orbitItdWriteIdx] = r
                orbitItdWriteIdx = (orbitItdWriteIdx + 1) and ITD_BUF_MASK
                stageBufL[stageWriteIdx] = l
                stageBufR[stageWriteIdx] = r
                stageWriteIdx = (stageWriteIdx + 1) and REFL_BUF_MASK
            }
            return
        }

        val sampleLimit = frameCount * 2
        if (stageDryBackup.size < sampleLimit) {
            stageDryBackup = FloatArray(sampleLimit)
        }
        System.arraycopy(buffer, 0, stageDryBackup, 0, sampleLimit)

        try {
            processModesInternal(
                buffer = buffer,
                frameCount = frameCount,
                sr = sr,
                effectiveMode = effectiveMode,
                targetOrbitMix = targetOrbitMix,
                targetAroundMix = targetAroundMix,
                targetWideMix = targetWideMix,
                targetHallMix = targetHallMix,
                orbit = effOrbit,
                around = effAround,
                wide = effWide,
                hall = effHall,
                isTwsConnected = isTwsConnected,
                fadeMs = fadeMs
            )

            // Isolated numerical integrity verification for Spatial stage only
            var invalidDetected = false
            for (i in 0 until sampleLimit) {
                val v = buffer[i]
                if (!v.isFinite() || abs(v) > 8.0f) {
                    invalidDetected = true
                    break
                }
            }
            if (invalidDetected) {
                System.arraycopy(stageDryBackup, 0, buffer, 0, sampleLimit)
                resetDelayAndFilterStates(preserveAngle = true)
                concertHallDsp.reset()
                spatialSafetyBypassed = true
                lastSpatialDiagnostic = "Spatial processor auto-bypassed due to numerical anomaly; dry audio preserved."
            } else {
                spatialSafetyBypassed = false
                lastSpatialDiagnostic = null
            }
        } catch (t: Throwable) {
            System.arraycopy(stageDryBackup, 0, buffer, 0, sampleLimit)
            resetDelayAndFilterStates(preserveAngle = true)
            concertHallDsp.reset()
            spatialSafetyBypassed = true
            lastSpatialDiagnostic = "Spatial processor safely bypassed: ${t.message ?: "runtime error"}"
        }
    }

    private fun processModesInternal(
        buffer: FloatArray,
        frameCount: Int,
        sr: Int,
        effectiveMode: SpatialEngineMode,
        targetOrbitMix: Float,
        targetAroundMix: Float,
        targetWideMix: Float,
        targetHallMix: Float,
        orbit: OrbitSpatialConfig,
        around: AroundSpatialConfig,
        wide: WideSpatialConfig,
        hall: HallSpatialConfig,
        isTwsConnected: Boolean,
        fadeMs: Float
    ) {
        val srD = sr.toDouble()
        val safeFadeSec = (if (fadeMs.isFinite()) fadeMs.coerceIn(20f, 1000f) else 35f) / 1000.0
        val mixAlpha = (1.0 - exp(-1.0 / (safeFadeSec * srD))).toFloat().coerceIn(0.00004f, 0.06f)
        val paramAlpha = (1.0 - exp(-1.0 / (0.022 * srD))).coerceIn(0.0001, 0.05)
        val delayAlpha = (1.0 - exp(-1.0 / (0.018 * srD))).coerceIn(0.0002, 0.05)
        val omegaAlpha = (1.0 - exp(-1.0 / (0.035 * srD))).coerceIn(0.0001, 0.04)

        // Filter constants (guaranteed stable across 8 kHz .. 192 kHz)
        val shadowAlpha = (1.0 - exp(-TWO_PI * 1380.0 / srD)).coerceIn(0.01, 0.85)
        val orbitPresenceAlpha = (1.0 - exp(-TWO_PI * 2400.0 / srD)).coerceIn(0.02, 0.88)
        val rearPinnaAlpha = (1.0 - exp(-TWO_PI * 2900.0 / srD)).coerceIn(0.02, 0.90)
        val orbitHfSplitAlpha = (1.0 - exp(-TWO_PI * 5800.0 / srD)).coerceIn(0.04, 0.94)
        val orbitLatReflAlpha = (1.0 - exp(-TWO_PI * 4200.0 / srD)).coerceIn(0.03, 0.92)
        val orbitRearReflAlpha = (1.0 - exp(-TWO_PI * 2600.0 / srD)).coerceIn(0.02, 0.88)
        val cfAlpha = (1.0 - exp(-TWO_PI * 880.0 / srD)).coerceIn(0.005, 0.55)
        val sideHpAlpha = (1.0 - exp(-TWO_PI * 350.0 / srD)).coerceIn(0.004, 0.50)
        val aroundLatLpAlpha = (1.0 - exp(-TWO_PI * 4800.0 / srD)).coerceIn(0.04, 0.92)
        val aroundRearLpAlpha = (1.0 - exp(-TWO_PI * 2900.0 / srD)).coerceIn(0.02, 0.88)
        val corrAlpha = (1.0 - exp(-1.0 / (0.080 * srD))).coerceIn(0.00005, 0.02)

        // Delay constants scaled accurately to sample rate
        val cfDelaySamples = (0.00023 * srD).toInt().coerceIn(2, 64)
        val orbitLatTap1 = (0.0097 * srD).toInt().coerceIn(32, REFL_BUF_MASK - 8)
        val orbitLatTap2 = (0.0153 * srD).toInt().coerceIn(48, REFL_BUF_MASK - 8)
        val orbitRearTap1 = (0.0219 * srD).toInt().coerceIn(64, REFL_BUF_MASK - 8)
        val orbitRearTap2 = (0.0313 * srD).toInt().coerceIn(80, REFL_BUF_MASK - 8)
        val aroundSideItdSamples = (0.00016 * srD).toInt().coerceIn(1, 48)
        val aroundErL0 = (AROUND_ER_SEC_L[0] * srD).toInt().coerceIn(32, REFL_BUF_MASK - 8)
        val aroundErL1 = (AROUND_ER_SEC_L[1] * srD).toInt().coerceIn(48, REFL_BUF_MASK - 8)
        val aroundErL2 = (AROUND_ER_SEC_L[2] * srD).toInt().coerceIn(64, REFL_BUF_MASK - 8)
        val aroundErR0 = (AROUND_ER_SEC_R[0] * srD).toInt().coerceIn(32, REFL_BUF_MASK - 8)
        val aroundErR1 = (AROUND_ER_SEC_R[1] * srD).toInt().coerceIn(48, REFL_BUF_MASK - 8)
        val aroundErR2 = (AROUND_ER_SEC_R[2] * srD).toInt().coerceIn(64, REFL_BUF_MASK - 8)
        val aroundRearL0 = (AROUND_REAR_SEC_L[0] * srD).toInt().coerceIn(64, REFL_BUF_MASK - 8)
        val aroundRearL1 = (AROUND_REAR_SEC_L[1] * srD).toInt().coerceIn(80, REFL_BUF_MASK - 8)
        val aroundRearR0 = (AROUND_REAR_SEC_R[0] * srD).toInt().coerceIn(64, REFL_BUF_MASK - 8)
        val aroundRearR1 = (AROUND_REAR_SEC_R[1] * srD).toInt().coerceIn(80, REFL_BUF_MASK - 8)
        val wideAirTapL = (0.0073 * srD).toInt().coerceIn(24, REFL_BUF_MASK - 8)
        val wideAirTapR = (0.0091 * srD).toInt().coerceIn(24, REFL_BUF_MASK - 8)

        // Exact Orbit angular velocity: speed=1.0 -> exact 10.0 seconds per 2π full revolution
        val orbitRunning = (effectiveMode == SpatialEngineMode.ORBIT) && orbit.rotationEnabled && !orbit.rotationPaused
        val orbitPeriodSec = OrbitSpatialConfig.DEFAULT_ROTATION_PERIOD_SEC.toDouble() /
            orbit.rotationSpeed.toDouble().coerceIn(OrbitSpatialConfig.MIN_SPEED.toDouble(), OrbitSpatialConfig.MAX_SPEED.toDouble())
        val targetOmega = if (orbitRunning) {
            orbit.direction.sign.toDouble() * (TWO_PI / (orbitPeriodSec * srD))
        } else {
            0.0
        }
        // Lock angular velocity immediately on fresh Orbit start for sub-degree 10.0s timing precision;
        // smooth smoothly on live speed/direction/pause changes so transitions stay click-free.
        if (orbitRunning && !wasOrbitRunning && abs(smoothedOmegaRadPerSample) < 1e-12) {
            smoothedOmegaRadPerSample = targetOmega
        }
        wasOrbitRunning = orbitRunning

        val orbitManualRad = Math.toRadians(orbit.manualAzimuthDeg.toDouble())
        val orbitIntensityTarget = orbit.spatialIntensity.toDouble().coerceIn(0.0, 1.0)
        val orbitDepthTarget = orbit.depth.toDouble().coerceIn(0.0, 1.0)
        val twsBonus = if (isTwsConnected) 1.08 else 1.0

        val aroundSurroundTarget = around.surroundIntensity.toDouble().coerceIn(0.0, 1.0)
        val aroundFrontSideTarget = around.frontToSideBalance.toDouble().coerceIn(0.0, 1.0)
        val aroundAmbienceTarget = around.roomAmbience.toDouble().coerceIn(0.0, 1.0)
        val aroundDepthTarget = around.depth.toDouble().coerceIn(0.0, 1.0)
        val aroundReflTarget = around.reflectionLevel.toDouble().coerceIn(0.0, 1.0)

        val wideWidthTarget = wide.width.toDouble().coerceIn(0.0, 1.0)
        val wideSepTarget = wide.separation.toDouble().coerceIn(0.0, 1.0)
        val wideDepthTarget = wide.spatialDepth.toDouble().coerceIn(0.0, 1.0)
        val wideIntensityTarget = wide.intensity.toDouble().coerceIn(0.0, 1.0)

        // All-pass coefficients for Wide mono-compatible side-band micro-separation
        val ap1Freq = 680.0
        val ap2Freq = 2650.0
        val ap1Coeff = ((tanHalf(ap1Freq, srD) - 1.0) / (tanHalf(ap1Freq, srD) + 1.0)).coerceIn(-0.92, 0.92)
        val ap2Coeff = ((tanHalf(ap2Freq, srD) - 1.0) / (tanHalf(ap2Freq, srD) + 1.0)).coerceIn(-0.92, 0.92)

        val lpB0 = lrLpCoeffs[0]; val lpB1 = lrLpCoeffs[1]; val lpB2 = lrLpCoeffs[2]
        val lpA1 = lrLpCoeffs[3]; val lpA2 = lrLpCoeffs[4]
        val hpB0 = lrHpCoeffs[0]; val hpB1 = lrHpCoeffs[1]; val hpB2 = lrHpCoeffs[2]
        val hpA1 = lrHpCoeffs[3]; val hpA2 = lrHpCoeffs[4]
        val rnB0 = orbitRearNotchCoeffs[0]; val rnB1 = orbitRearNotchCoeffs[1]; val rnB2 = orbitRearNotchCoeffs[2]
        val rnA1 = orbitRearNotchCoeffs[3]; val rnA2 = orbitRearNotchCoeffs[4]

        val computeOrbit = targetOrbitMix > 0.0005f || mixOrbit > 0.0005f
        val computeAround = targetAroundMix > 0.0005f || mixAround > 0.0005f
        val computeWide = targetWideMix > 0.0005f || mixWide > 0.0005f
        val computeHall = targetHallMix > 0.0005f || mixHall > 0.0005f

        var frameLastGainL = 1f
        var frameLastGainR = 1f
        var frameLastFrontBack = 0f

        for (f in 0 until frameCount) {
            mixOrbit += mixAlpha * (targetOrbitMix - mixOrbit)
            mixAround += mixAlpha * (targetAroundMix - mixAround)
            mixWide += mixAlpha * (targetWideMix - mixWide)
            mixHall += mixAlpha * (targetHallMix - mixHall)

            val mOrbit = mixOrbit.coerceIn(0f, 1f).toDouble()
            val mAround = mixAround.coerceIn(0f, 1f).toDouble()
            val mWide = mixWide.coerceIn(0f, 1f).toDouble()
            val mHall = mixHall.coerceIn(0f, 1f).toDouble()
            val totalWet = (mOrbit + mAround + mWide + mHall).coerceIn(0.0, 1.0)

            val lIdx = f * 2
            val rIdx = lIdx + 1
            val inL = buffer[lIdx].toDouble()
            val inR = buffer[rIdx].toDouble()

            // 1. Shared 140 Hz 2nd-order Linkwitz-Riley Bass Crossover (exact unity all-pass sum: low + hi)
            val lowL = lpB0 * inL + lrLpZ1L
            val lpN1L = lpB1 * inL - lpA1 * lowL + lrLpZ2L
            val lpN2L = lpB2 * inL - lpA2 * lowL
            lrLpZ1L = if (lpN1L.isFinite() && abs(lpN1L) >= 1e-20) lpN1L else 0.0
            lrLpZ2L = if (lpN2L.isFinite() && abs(lpN2L) >= 1e-20) lpN2L else 0.0

            val lowR = lpB0 * inR + lrLpZ1R
            val lpN1R = lpB1 * inR - lpA1 * lowR + lrLpZ2R
            val lpN2R = lpB2 * inR - lpA2 * lowR
            lrLpZ1R = if (lpN1R.isFinite() && abs(lpN1R) >= 1e-20) lpN1R else 0.0
            lrLpZ2R = if (lpN2R.isFinite() && abs(lpN2R) >= 1e-20) lpN2R else 0.0

            // Invert 2nd-order LR HPF polarity so low + hi has exact 0.00 dB flat magnitude across 140 Hz
            val hpRawL = hpB0 * inL + lrHpZ1L
            val hpN1L = hpB1 * inL - hpA1 * hpRawL + lrHpZ2L
            val hpN2L = hpB2 * inL - hpA2 * hpRawL
            lrHpZ1L = if (hpN1L.isFinite() && abs(hpN1L) >= 1e-20) hpN1L else 0.0
            lrHpZ2L = if (hpN2L.isFinite() && abs(hpN2L) >= 1e-20) hpN2L else 0.0
            val hiL = -hpRawL

            val hpRawR = hpB0 * inR + lrHpZ1R
            val hpN1R = hpB1 * inR - hpA1 * hpRawR + lrHpZ2R
            val hpN2R = hpB2 * inR - hpA2 * hpRawR
            lrHpZ1R = if (hpN1R.isFinite() && abs(hpN1R) >= 1e-20) hpN1R else 0.0
            lrHpZ2R = if (hpN2R.isFinite() && abs(hpN2R) >= 1e-20) hpN2R else 0.0
            val hiR = -hpRawR

            // Keep shared stage reflection buffers warm every sample
            stageBufL[stageWriteIdx] = hiL.toFloat()
            stageBufR[stageWriteIdx] = hiR.toFloat()

            // Measure live phase correlation on mid/high band (used by Orbit/Wide mono-safety guard & telemetry)
            corrNumEma += corrAlpha * (hiL * hiR - corrNumEma)
            corrPowLEma += corrAlpha * (hiL * hiL - corrPowLEma)
            corrPowREma += corrAlpha * (hiR * hiR - corrPowREma)
            val denom = sqrt(corrPowLEma.coerceAtLeast(1e-12) * corrPowREma.coerceAtLeast(1e-12))
            val instCorr = (corrNumEma / denom).coerceIn(-1.0, 1.0)

            // =========================================================================
            // MODE 1: ORBIT (Wider, Smoother Immersive 360° Headphone Rotation — 10.0s default)
            // =========================================================================
            var orbitOutL = inL
            var orbitOutR = inR
            if (computeOrbit) {
                // 1A. Phase-safe upper-band (>140 Hz) stage pre-widening before binaural ITD
                // Preserves pure mono vocals intact while opening stereo tracks into a spacious orbit field.
                val orbMidHi = 0.5 * (hiL + hiR)
                val orbSideHi = 0.5 * (hiL - hiR)
                val targetOrbCorrGuard = if (instCorr < 0.05) {
                    (0.22 + 0.78 * ((instCorr + 1.0) / 1.05).coerceIn(0.0, 1.0))
                } else {
                    1.0
                }
                smoothedOrbitCorrGuard += paramAlpha * (targetOrbCorrGuard - smoothedOrbitCorrGuard)
                smoothedOrbitDepth += paramAlpha * (orbitDepthTarget - smoothedOrbitDepth)

                val targetOrbWidth = 1.0 + (
                    0.44 * (0.45 + 0.55 * smoothedOrbitDepth) * orbitIntensityTarget * twsBonus * smoothedOrbitCorrGuard
                    ).coerceIn(0.0, 0.48)
                smoothedOrbitWidth += paramAlpha * (targetOrbWidth - smoothedOrbitWidth)

                val oAp1 = ap1Coeff * orbSideHi + orbitSideAp1Z
                orbitSideAp1Z = orbSideHi - ap1Coeff * oAp1
                if (abs(orbitSideAp1Z) < 1e-20) orbitSideAp1Z = 0.0
                val oAp2 = ap2Coeff * oAp1 + orbitSideAp2Z
                orbitSideAp2Z = oAp1 - ap2Coeff * oAp2
                if (abs(orbitSideAp2Z) < 1e-20) orbitSideAp2Z = 0.0

                val orbSepBlend = ((smoothedOrbitWidth - 1.0) * 0.58).coerceIn(0.0, 0.25)
                val orbSideExpanded = orbSideHi * smoothedOrbitWidth + oAp2 * orbSepBlend
                val preOrbitL = orbMidHi + orbSideExpanded
                val preOrbitR = orbMidHi - orbSideExpanded
                orbitItdBufL[orbitItdWriteIdx] = preOrbitL.toFloat()
                orbitItdBufR[orbitItdWriteIdx] = preOrbitR.toFloat()

                // 1B. Exact sample-clock 360° angular phase integrator (C∞ wrap across 0°/360°)
                smoothedOmegaRadPerSample += omegaAlpha * (targetOmega - smoothedOmegaRadPerSample)
                if (effectiveMode == SpatialEngineMode.ORBIT && !orbit.rotationEnabled) {
                    var diff = orbitManualRad - azimuthDouble
                    while (diff > PI) diff -= TWO_PI
                    while (diff < -PI) diff += TWO_PI
                    azimuthDouble += diff * paramAlpha
                } else {
                    azimuthDouble += smoothedOmegaRadPerSample
                }
                while (azimuthDouble >= TWO_PI) azimuthDouble -= TWO_PI
                while (azimuthDouble < 0.0) azimuthDouble += TWO_PI

                val sinAz = sin(azimuthDouble)
                val cosAz = cos(azimuthDouble)
                val sPos = sinAz.coerceAtLeast(0.0)
                val sNeg = (-sinAz).coerceAtLeast(0.0)
                val thetaLateral = abs(sinAz)

                // 1C. Analytical Woodworth-Schlosberg spherical-head ITD (up to 0.58 ms, cubic Hermite)
                val effOrbitCue = (orbitIntensityTarget * (0.48 + 0.52 * smoothedOrbitDepth)).coerceIn(0.0, 1.0)
                val woodworthSec = ((HEAD_RADIUS_M / SPEED_OF_SOUND_MS) * (thetaLateral + thetaLateral * 0.60))
                    .coerceAtMost(MAX_ITD_SEC) * effOrbitCue
                val itdSamples = (woodworthSec * srD).coerceIn(0.0, (ITD_BUF_SIZE / 4).toDouble())

                val targetDelayL = 1.0 + if (sinAz > 0.0) itdSamples else 0.0
                val targetDelayR = 1.0 + if (sinAz < 0.0) itdSamples else 0.0
                smoothedOrbitDelayL += delayAlpha * (targetDelayL - smoothedOrbitDelayL)
                smoothedOrbitDelayR += delayAlpha * (targetDelayR - smoothedOrbitDelayR)

                val itdL = readCubicHermite(orbitItdBufL, orbitItdWriteIdx, smoothedOrbitDelayL).toDouble()
                val itdR = readCubicHermite(orbitItdBufR, orbitItdWriteIdx, smoothedOrbitDelayR).toDouble()

                // 1D. Smooth coherent cross-hemisphere field projection (zero-derivative at sinAz=0)
                val crossToR = sPos * sPos * 0.20 * effOrbitCue
                val crossToL = sNeg * sNeg * 0.20 * effOrbitCue
                val rotL = itdL * (1.0 - crossToR * 0.35) + itdR * crossToL
                val rotR = itdR * (1.0 - crossToL * 0.35) + itdL * crossToR

                // 1E. Brown-Duda spherical-head shadow filter on far ear (~1380 Hz 1-pole LPF blend)
                val targetShadowL = (sPos * 0.54 * effOrbitCue).coerceIn(0.0, 0.56)
                val targetShadowR = (sNeg * 0.54 * effOrbitCue).coerceIn(0.0, 0.56)
                smoothedOrbitShadowL += paramAlpha * (targetShadowL - smoothedOrbitShadowL)
                smoothedOrbitShadowR += paramAlpha * (targetShadowR - smoothedOrbitShadowR)

                orbitShadowLpL += shadowAlpha * (rotL - orbitShadowLpL)
                orbitShadowLpR += shadowAlpha * (rotR - orbitShadowLpR)
                if (abs(orbitShadowLpL) < 1e-20) orbitShadowLpL = 0.0
                if (abs(orbitShadowLpR) < 1e-20) orbitShadowLpR = 0.0

                val shadL = rotL * (1.0 - smoothedOrbitShadowL) + orbitShadowLpL * smoothedOrbitShadowL
                val shadR = rotR * (1.0 - smoothedOrbitShadowR) + orbitShadowLpR * smoothedOrbitShadowR

                // 1F. Front presence contour (cosAz > 0) vs rear-hemisphere pinna cue (cosAz < 0)
                val targetFrontCue = (cosAz.coerceAtLeast(0.0) * 0.11 * effOrbitCue).coerceIn(0.0, 0.12)
                smoothedOrbitFrontCue += paramAlpha * (targetFrontCue - smoothedOrbitFrontCue)
                orbitPresenceLpL += orbitPresenceAlpha * (shadL - orbitPresenceLpL)
                orbitPresenceLpR += orbitPresenceAlpha * (shadR - orbitPresenceLpR)
                if (abs(orbitPresenceLpL) < 1e-20) orbitPresenceLpL = 0.0
                if (abs(orbitPresenceLpR) < 1e-20) orbitPresenceLpR = 0.0
                val frontL = shadL + (shadL - orbitPresenceLpL) * smoothedOrbitFrontCue
                val frontR = shadR + (shadR - orbitPresenceLpR) * smoothedOrbitFrontCue

                val targetRear = (
                    (-cosAz).coerceAtLeast(0.0) * 0.42 * (0.40 + 0.60 * smoothedOrbitDepth) * orbitIntensityTarget.coerceAtLeast(0.35)
                    ).coerceIn(0.0, 0.44)
                smoothedOrbitRear += paramAlpha * (targetRear - smoothedOrbitRear)
                orbitRearPinnaLpL += rearPinnaAlpha * (frontL - orbitRearPinnaLpL)
                orbitRearPinnaLpR += rearPinnaAlpha * (frontR - orbitRearPinnaLpR)
                if (abs(orbitRearPinnaLpL) < 1e-20) orbitRearPinnaLpL = 0.0
                if (abs(orbitRearPinnaLpR) < 1e-20) orbitRearPinnaLpR = 0.0

                val warmRearL = frontL * (1.0 - smoothedOrbitRear) + orbitRearPinnaLpL * smoothedOrbitRear
                val warmRearR = frontR * (1.0 - smoothedOrbitRear) + orbitRearPinnaLpR * smoothedOrbitRear

                val pinnaL: Double
                val pinnaR: Double
                if (orbitRearNotchActive) {
                    val nOutL = rnB0 * warmRearL + orbitRearNotchZ1L
                    val nZ1L = rnB1 * warmRearL - rnA1 * nOutL + orbitRearNotchZ2L
                    val nZ2L = rnB2 * warmRearL - rnA2 * nOutL
                    if (nOutL.isFinite() && nZ1L.isFinite() && nZ2L.isFinite()) {
                        orbitRearNotchZ1L = if (abs(nZ1L) < 1e-20) 0.0 else nZ1L
                        orbitRearNotchZ2L = if (abs(nZ2L) < 1e-20) 0.0 else nZ2L
                        val notchMix = (smoothedOrbitRear * 1.85).coerceIn(0.0, 0.85)
                        pinnaL = warmRearL + notchMix * (nOutL - warmRearL)
                    } else {
                        orbitRearNotchZ1L = 0.0; orbitRearNotchZ2L = 0.0
                        pinnaL = warmRearL
                    }

                    val nOutR = rnB0 * warmRearR + orbitRearNotchZ1R
                    val nZ1R = rnB1 * warmRearR - rnA1 * nOutR + orbitRearNotchZ2R
                    val nZ2R = rnB2 * warmRearR - rnA2 * nOutR
                    if (nOutR.isFinite() && nZ1R.isFinite() && nZ2R.isFinite()) {
                        orbitRearNotchZ1R = if (abs(nZ1R) < 1e-20) 0.0 else nZ1R
                        orbitRearNotchZ2R = if (abs(nZ2R) < 1e-20) 0.0 else nZ2R
                        val notchMix = (smoothedOrbitRear * 1.85).coerceIn(0.0, 0.85)
                        pinnaR = warmRearR + notchMix * (nOutR - warmRearR)
                    } else {
                        orbitRearNotchZ1R = 0.0; orbitRearNotchZ2R = 0.0
                        pinnaR = warmRearR
                    }
                } else {
                    pinnaL = warmRearL
                    pinnaR = warmRearR
                }

                // 1G. High-frequency harshness guard (>5.8 kHz tracks 65% of lateral excursion)
                // + loudness-normalized equal-power circular panning (contralateral floor >= 0.43)
                orbitHfSplitLpL += orbitHfSplitAlpha * (pinnaL - orbitHfSplitLpL)
                orbitHfSplitLpR += orbitHfSplitAlpha * (pinnaR - orbitHfSplitLpR)
                if (abs(orbitHfSplitLpL) < 1e-20) orbitHfSplitLpL = 0.0
                if (abs(orbitHfSplitLpR) < 1e-20) orbitHfSplitLpR = 0.0
                val orbMidBandL = orbitHfSplitLpL
                val orbMidBandR = orbitHfSplitLpR
                val orbHfBandL = pinnaL - orbMidBandL
                val orbHfBandR = pinnaR - orbMidBandR

                val panExc = (sinAz * 0.58 * orbitIntensityTarget).coerceIn(-0.60, 0.60)
                val panAngle = (panExc + 1.0) * 0.25 * PI
                val rawGainL = cos(panAngle).coerceAtLeast(0.43)
                val rawGainR = sin(panAngle).coerceAtLeast(0.43)
                val rearAtten = 1.0 - ((-cosAz).coerceAtLeast(0.0) * 0.06 * smoothedOrbitDepth)
                val energyNorm = 1.0 / sqrt(0.5 * (rawGainL * rawGainL + rawGainR * rawGainR)).coerceAtLeast(0.5)
                val targetGainL = (rawGainL * energyNorm * rearAtten).coerceIn(0.43, 1.32)
                val targetGainR = (rawGainR * energyNorm * rearAtten).coerceIn(0.43, 1.32)
                smoothedOrbitGainL += paramAlpha * (targetGainL - smoothedOrbitGainL)
                smoothedOrbitGainR += paramAlpha * (targetGainR - smoothedOrbitGainR)

                val hfGainL = 1.0 + (smoothedOrbitGainL - 1.0) * 0.65
                val hfGainR = 1.0 + (smoothedOrbitGainR - 1.0) * 0.65
                var orbMidHiL = orbMidBandL * smoothedOrbitGainL + orbHfBandL * hfGainL
                var orbMidHiR = orbMidBandR * smoothedOrbitGainR + orbHfBandR * hfGainR

                // 1H. Subtle headphone externalization crossfeed + dynamic out-of-head early reflections
                val cfIdx = (stageWriteIdx - cfDelaySamples) and REFL_BUF_MASK
                orbitCfLpL += cfAlpha * (stageBufR[cfIdx].toDouble() - orbitCfLpL)
                orbitCfLpR += cfAlpha * (stageBufL[cfIdx].toDouble() - orbitCfLpR)
                if (abs(orbitCfLpL) < 1e-20) orbitCfLpL = 0.0
                if (abs(orbitCfLpR) < 1e-20) orbitCfLpR = 0.0
                val orbitCfAmt = (0.09 * smoothedOrbitDepth).coerceIn(0.0, 0.10)
                orbMidHiL = orbMidHiL * (1.0 - orbitCfAmt * 0.25) + orbitCfLpL * orbitCfAmt
                orbMidHiR = orbMidHiR * (1.0 - orbitCfAmt * 0.25) + orbitCfLpR * orbitCfAmt

                // Dynamic lateral & rear out-of-head early reflections from existing ring buffers
                val latRawL = 0.56 * stageBufR[(stageWriteIdx - orbitLatTap1) and REFL_BUF_MASK].toDouble() +
                    0.44 * stageBufL[(stageWriteIdx - orbitLatTap2) and REFL_BUF_MASK].toDouble()
                val latRawR = 0.56 * stageBufL[(stageWriteIdx - orbitLatTap1) and REFL_BUF_MASK].toDouble() +
                    0.44 * stageBufR[(stageWriteIdx - orbitLatTap2) and REFL_BUF_MASK].toDouble()
                orbitLatReflLpL += orbitLatReflAlpha * (latRawL - orbitLatReflLpL)
                orbitLatReflLpR += orbitLatReflAlpha * (latRawR - orbitLatReflLpR)
                if (abs(orbitLatReflLpL) < 1e-20) orbitLatReflLpL = 0.0
                if (abs(orbitLatReflLpR) < 1e-20) orbitLatReflLpR = 0.0

                val rearRawL = 0.55 * stageBufL[(stageWriteIdx - orbitRearTap1) and REFL_BUF_MASK].toDouble() +
                    0.45 * stageBufR[(stageWriteIdx - orbitRearTap2) and REFL_BUF_MASK].toDouble()
                val rearRawR = 0.55 * stageBufR[(stageWriteIdx - orbitRearTap1) and REFL_BUF_MASK].toDouble() +
                    0.45 * stageBufL[(stageWriteIdx - orbitRearTap2) and REFL_BUF_MASK].toDouble()
                orbitRearReflLpL += orbitRearReflAlpha * (rearRawL - orbitRearReflLpL)
                orbitRearReflLpR += orbitRearReflAlpha * (rearRawR - orbitRearReflLpR)
                if (abs(orbitRearReflLpL) < 1e-20) orbitRearReflLpL = 0.0
                if (abs(orbitRearReflLpR) < 1e-20) orbitRearReflLpR = 0.0

                val reflScale = (smoothedOrbitDepth * orbitIntensityTarget).coerceIn(0.0, 1.0)
                val latReflWeightL = (0.045 + 0.055 * sPos) * reflScale
                val latReflWeightR = (0.045 + 0.055 * sNeg) * reflScale
                val rearReflWeight = (0.030 + 0.085 * (0.5 - 0.5 * cosAz)) * reflScale

                orbMidHiL += orbitLatReflLpL * latReflWeightL + orbitRearReflLpL * rearReflWeight
                orbMidHiR += orbitLatReflLpR * latReflWeightR + orbitRearReflLpR * rearReflWeight

                // 1I. Anchored bass preservation (<140 Hz): 90% phase-coherent center weight + 10% subtle follow
                val bassFollowL = 0.90 + 0.10 * smoothedOrbitGainL
                val bassFollowR = 0.90 + 0.10 * smoothedOrbitGainR
                orbitOutL = lowL * bassFollowL + orbMidHiL
                orbitOutR = lowR * bassFollowR + orbMidHiR

                if (effectiveMode == SpatialEngineMode.ORBIT) {
                    frameLastGainL = smoothedOrbitGainL.toFloat()
                    frameLastGainR = smoothedOrbitGainR.toFloat()
                    frameLastFrontBack = cosAz.toFloat()
                }
            } else {
                orbitItdBufL[orbitItdWriteIdx] = hiL.toFloat()
                orbitItdBufR[orbitItdWriteIdx] = hiR.toFloat()
                smoothedOrbitWidth = 1.0
            }
            orbitItdWriteIdx = (orbitItdWriteIdx + 1) and ITD_BUF_MASK

            // =========================================================================
            // MODE 2: AROUND (Stationary Surrounding Soundstage — Front Vocals Anchor)
            // =========================================================================
            var aroundOutL = inL
            var aroundOutR = inR
            if (computeAround) {
                smoothedAroundSurround += paramAlpha * (aroundSurroundTarget - smoothedAroundSurround)
                smoothedAroundFrontSide += paramAlpha * (aroundFrontSideTarget - smoothedAroundFrontSide)
                smoothedAroundAmbience += paramAlpha * (aroundAmbienceTarget - smoothedAroundAmbience)
                smoothedAroundDepth += paramAlpha * (aroundDepthTarget - smoothedAroundDepth)
                smoothedAroundRefl += paramAlpha * (aroundReflTarget - smoothedAroundRefl)

                val mid = 0.5 * (hiL + hiR)
                val side = 0.5 * (hiL - hiR)

                // Keep upper-side instruments (>350 Hz) spaciously projected outward while preserving L/R panning
                aroundSideHpState += sideHpAlpha * (side - aroundSideHpState)
                if (abs(aroundSideHpState) < 1e-20) aroundSideHpState = 0.0
                val sideHi = side - aroundSideHpState
                aroundSideItdBuf[aroundSideItdIdx] = sideHi.toFloat()
                val delayedSide = aroundSideItdBuf[(aroundSideItdIdx - aroundSideItdSamples) and 255].toDouble()
                aroundSideItdIdx = (aroundSideItdIdx + 1) and 255

                // Front-to-side balance shapes side prominence while preserving crisp front vocals
                val frontAnchorGain = (1.03 - 0.10 * smoothedAroundFrontSide * smoothedAroundSurround).coerceIn(0.90, 1.04)
                val sideScale = (1.0 + (0.18 + 0.50 * smoothedAroundFrontSide) * smoothedAroundSurround * twsBonus)
                    .coerceIn(1.0, 1.62)
                val sideOutwardCue = 0.16 * smoothedAroundSurround * smoothedAroundDepth
                val shapedSide = side * sideScale + delayedSide * sideOutwardCue

                val stageNorm = 1.0 / sqrt(1.0 + 0.15 * (sideScale - 1.0))
                var aL = (mid * frontAnchorGain + shapedSide) * stageNorm
                var aR = (mid * frontAnchorGain - shapedSide) * stageNorm

                // Subtle front externalization crossfeed (keeps vocals outside the head, naturally centered)
                val cfIdx = (stageWriteIdx - cfDelaySamples) and REFL_BUF_MASK
                aroundCfLpL += cfAlpha * (stageBufR[cfIdx].toDouble() - aroundCfLpL)
                aroundCfLpR += cfAlpha * (stageBufL[cfIdx].toDouble() - aroundCfLpR)
                if (abs(aroundCfLpL) < 1e-20) aroundCfLpL = 0.0
                if (abs(aroundCfLpR) < 1e-20) aroundCfLpR = 0.0
                val aroundCf = (0.12 * smoothedAroundDepth * (0.45 + 0.55 * smoothedAroundSurround)).coerceIn(0.0, 0.14)
                aL = aL * (1.0 - aroundCf * 0.28) + aroundCfLpL * aroundCf
                aR = aR * (1.0 - aroundCf * 0.28) + aroundCfLpR * aroundCf

                // Stationary surrounding early reflections:
                // Lateral wall reflections (symmetric timing + cross-wall L/R coupling = zero center-vocal comb imbalance)
                val latRawL = 0.48 * stageBufR[(stageWriteIdx - aroundErL0) and REFL_BUF_MASK] +
                    0.32 * stageBufL[(stageWriteIdx - aroundErL1) and REFL_BUF_MASK] +
                    0.20 * stageBufR[(stageWriteIdx - aroundErL2) and REFL_BUF_MASK]
                val latRawR = 0.48 * stageBufL[(stageWriteIdx - aroundErR0) and REFL_BUF_MASK] +
                    0.32 * stageBufR[(stageWriteIdx - aroundErR1) and REFL_BUF_MASK] +
                    0.20 * stageBufL[(stageWriteIdx - aroundErR2) and REFL_BUF_MASK]
                aroundLatLpL += aroundLatLpAlpha * (latRawL - aroundLatLpL)
                aroundLatLpR += aroundLatLpAlpha * (latRawR - aroundLatLpR)
                if (abs(aroundLatLpL) < 1e-20) aroundLatLpL = 0.0
                if (abs(aroundLatLpR) < 1e-20) aroundLatLpR = 0.0

                // Rear-wall reflections (stronger high-frequency pinna rolloff @ 2.9 kHz for behind-head sensation)
                val rearRawL = 0.56 * stageBufR[(stageWriteIdx - aroundRearL0) and REFL_BUF_MASK] -
                    0.44 * stageBufL[(stageWriteIdx - aroundRearL1) and REFL_BUF_MASK]
                val rearRawR = 0.56 * stageBufL[(stageWriteIdx - aroundRearR0) and REFL_BUF_MASK] -
                    0.44 * stageBufR[(stageWriteIdx - aroundRearR1) and REFL_BUF_MASK]
                aroundRearLpL += aroundRearLpAlpha * (rearRawL - aroundRearLpL)
                aroundRearLpR += aroundRearLpAlpha * (rearRawR - aroundRearLpR)
                if (abs(aroundRearLpL) < 1e-20) aroundRearLpL = 0.0
                if (abs(aroundRearLpR) < 1e-20) aroundRearLpR = 0.0

                // Diffused surrounding room ambience via 2-stage coprime stereo Schroeder all-pass decorrelators
                var apL = (0.65 * aroundRearLpL + 0.35 * aroundLatLpL + 0.28 * aroundAmbFbR).toFloat()
                var apR = (0.65 * aroundRearLpR + 0.35 * aroundLatLpR - 0.28 * aroundAmbFbL).toFloat()
                for (st in 0 until 2) {
                    val bL = aroundApBufL[st]
                    val iL = aroundApIdxL[st]
                    val dL = bL[iL]
                    val oApL = -0.46f * apL + dL
                    bL[iL] = (apL + 0.46f * oApL).coerceIn(-2f, 2f)
                    aroundApIdxL[st] = if (iL + 1 >= bL.size) 0 else iL + 1
                    apL = oApL

                    val bR = aroundApBufR[st]
                    val iR = aroundApIdxR[st]
                    val dR = bR[iR]
                    val oApR = -0.46f * apR + dR
                    bR[iR] = (apR + 0.46f * oApR).coerceIn(-2f, 2f)
                    aroundApIdxR[st] = if (iR + 1 >= bR.size) 0 else iR + 1
                    apR = oApR
                }
                aroundAmbFbL = apL.toDouble() * 0.55
                aroundAmbFbR = apR.toDouble() * 0.55

                val reflAmt = (0.24 * smoothedAroundRefl * (0.35 + 0.65 * smoothedAroundDepth)).coerceIn(0.0, 0.26)
                val ambAmt = (0.26 * smoothedAroundAmbience * (0.35 + 0.65 * smoothedAroundSurround)).coerceIn(0.0, 0.28)
                val surroundMixL = aL + reflAmt * (0.62 * aroundLatLpL + 0.48 * aroundRearLpL) + ambAmt * apL.toDouble()
                val surroundMixR = aR + reflAmt * (0.62 * aroundLatLpR + 0.48 * aroundRearLpR) + ambAmt * apR.toDouble()

                // Recombine with 100% untouched phase-coherent bass (<140 Hz)
                aroundOutL = lowL + surroundMixL
                aroundOutR = lowR + surroundMixR

                if (effectiveMode == SpatialEngineMode.AROUND) {
                    frameLastGainL = 1f
                    frameLastGainR = 1f
                    frameLastFrontBack = (1.0 - 2.0 * smoothedAroundFrontSide).toFloat().coerceIn(-1f, 1f)
                }
            }

            // =========================================================================
            // MODE 3: WIDE (Expanded Spacious Soundstage — Phase-Safe, Minimal Reverb)
            // =========================================================================
            var wideOutL = inL
            var wideOutR = inR
            if (computeWide) {
                smoothedWideWidth += paramAlpha * (wideWidthTarget - smoothedWideWidth)
                smoothedWideSep += paramAlpha * (wideSepTarget - smoothedWideSep)
                smoothedWideDepth += paramAlpha * (wideDepthTarget - smoothedWideDepth)
                smoothedWideIntensity += paramAlpha * (wideIntensityTarget - smoothedWideIntensity)

                // Adaptive phase-coherence guard: smoothly reins in widening when input correlation turns negative (out-of-phase)
                val targetGuard = when {
                    instCorr >= 0.0 -> 1.0
                    instCorr <= -0.35 -> 0.18
                    else -> 0.18 + 0.82 * ((instCorr + 0.35) / 0.35)
                }
                smoothedCorrGuard += corrAlpha * (targetGuard - smoothedCorrGuard)

                val mid = 0.5 * (hiL + hiR)
                val side = 0.5 * (hiL - hiR)

                // Frequency-selective side expansion (>140 Hz) keeping center vocals rock-solid
                val effWidth = smoothedWideWidth * smoothedWideIntensity * smoothedCorrGuard * twsBonus
                val sideGain = (1.0 + 0.88 * effWidth).coerceIn(1.0, 1.92)

                // 100% mathematically mono-compatible side-band micro-separation via 2-stage all-pass
                // (+dS on L, -dS on R cancels identically in mono sum L+R -> zero vocal coloration)
                val ap1Out = ap1Coeff * side + wideSideAp1Z
                wideSideAp1Z = side - ap1Coeff * ap1Out
                if (abs(wideSideAp1Z) < 1e-20) wideSideAp1Z = 0.0
                val ap2Out = ap2Coeff * ap1Out + wideSideAp2Z
                wideSideAp2Z = ap1Out - ap2Coeff * ap2Out
                if (abs(wideSideAp2Z) < 1e-20) wideSideAp2Z = 0.0

                val sepAmt = (0.34 * smoothedWideSep * smoothedWideIntensity * smoothedCorrGuard).coerceIn(0.0, 0.36)
                val wideSide = side * sideGain + (ap2Out - side) * sepAmt

                // Loudness compensation keeps center vocal level steady as side expands
                val wideNorm = 1.0 / sqrt(1.0 + 0.14 * (sideGain - 1.0))
                var wL = (mid + wideSide) * wideNorm
                var wR = (mid - wideSide) * wideNorm

                // Subtle headphone externalization crossfeed + minimal dry-air reflection (no reverb tail)
                val cfIdx = (stageWriteIdx - cfDelaySamples) and REFL_BUF_MASK
                wideCfLpL += cfAlpha * (stageBufR[cfIdx].toDouble() - wideCfLpL)
                wideCfLpR += cfAlpha * (stageBufL[cfIdx].toDouble() - wideCfLpR)
                if (abs(wideCfLpL) < 1e-20) wideCfLpL = 0.0
                if (abs(wideCfLpR) < 1e-20) wideCfLpR = 0.0

                val airRawL = stageBufR[(stageWriteIdx - wideAirTapL) and REFL_BUF_MASK].toDouble()
                val airRawR = stageBufL[(stageWriteIdx - wideAirTapR) and REFL_BUF_MASK].toDouble()
                wideAirLpL += aroundLatLpAlpha * (airRawL - wideAirLpL)
                wideAirLpR += aroundLatLpAlpha * (airRawR - wideAirLpR)
                if (abs(wideAirLpL) < 1e-20) wideAirLpL = 0.0
                if (abs(wideAirLpR) < 1e-20) wideAirLpR = 0.0

                val cfAmt = (0.10 * smoothedWideDepth * smoothedWideIntensity).coerceIn(0.0, 0.11)
                val airAmt = (0.045 * smoothedWideDepth * smoothedWideIntensity).coerceIn(0.0, 0.05)
                wL = wL * (1.0 - cfAmt * 0.25) + wideCfLpL * cfAmt + wideAirLpL * airAmt
                wR = wR * (1.0 - cfAmt * 0.25) + wideCfLpR * cfAmt + wideAirLpR * airAmt

                // Recombine with 100% untouched phase-coherent bass (<140 Hz)
                wideOutL = lowL + wL
                wideOutR = lowR + wR

                if (effectiveMode == SpatialEngineMode.WIDE) {
                    frameLastGainL = 1f
                    frameLastGainR = 1f
                    frameLastFrontBack = (0.35 + 0.35 * smoothedWideDepth).toFloat()
                }
            }

            stageWriteIdx = (stageWriteIdx + 1) and REFL_BUF_MASK

            // =========================================================================
            // MODE 4: HALL (Concert Hall Acoustic Environment via Hadamard FDN)
            // =========================================================================
            var hallOutL = inL
            var hallOutR = inR
            if (computeHall) {
                concertHallDsp.processSample(inL, inR, hall)
                hallOutL = concertHallDsp.outWetL
                hallOutR = concertHallDsp.outWetR
                if (effectiveMode == SpatialEngineMode.HALL) {
                    frameLastGainL = 1f
                    frameLastGainR = 1f
                    frameLastFrontBack = (0.45f * hall.hallSize - 0.15f).coerceIn(-1f, 1f)
                }
            }

            // Smooth zero-click crossfade combining dry stereo and active mode(s)
            val dryWeight = (1.0 - totalWet).coerceIn(0.0, 1.0)
            val finalL = dryWeight * inL +
                mOrbit * orbitOutL +
                mAround * aroundOutL +
                mWide * wideOutL +
                mHall * hallOutL
            val finalR = dryWeight * inR +
                mOrbit * orbitOutR +
                mAround * aroundOutR +
                mWide * wideOutR +
                mHall * hallOutR

            buffer[lIdx] = finalL.toFloat()
            buffer[rIdx] = finalR.toFloat()
        }

        // Update atomic telemetry snapshot at block boundary
        currentAzimuthRad = azimuthDouble.toFloat()
        lastOrbitPeriodSec = orbitPeriodSec.toFloat()
        lastEffectiveIntensity = when (effectiveMode) {
            SpatialEngineMode.ORBIT -> (orbit.spatialIntensity * (0.45f + 0.55f * orbit.depth)).coerceIn(0f, 1f)
            SpatialEngineMode.AROUND -> around.surroundIntensity
            SpatialEngineMode.WIDE -> (wide.intensity * (0.5f + 0.5f * wide.width)).coerceIn(0f, 1f)
            SpatialEngineMode.HALL -> (hall.reverbMix / HallSpatialConfig.MAX_REVERB_MIX).coerceIn(0f, 1f)
            SpatialEngineMode.OFF -> 0f
        }
        lastLeftGain = frameLastGainL
        lastRightGain = frameLastGainR
        lastFrontBackFactor = frameLastFrontBack.coerceIn(-1f, 1f)
        lastHrtfActive = effectiveMode != SpatialEngineMode.OFF
        lastRotationPaused = (effectiveMode == SpatialEngineMode.ORBIT) && (orbit.rotationPaused || !orbit.rotationEnabled)
        val denomFinal = sqrt(corrPowLEma.coerceAtLeast(1e-12) * corrPowREma.coerceAtLeast(1e-12))
        lastPhaseCorrelation = (corrNumEma / denomFinal).toFloat().coerceIn(-1f, 1f)
    }

    private fun tanHalf(freqHz: Double, sr: Double): Double {
        val w = (PI * freqHz / sr).coerceIn(0.001, PI * 0.45)
        return sin(w) / cos(w)
    }

    private fun readCubicHermite(
        delayBuf: FloatArray,
        writeIdx: Int,
        delaySamples: Double
    ): Float {
        val intPart = delaySamples.toInt()
        val frac = (delaySamples - intPart).toFloat()

        val ym1 = delayBuf[(writeIdx - intPart + 1) and ITD_BUF_MASK]
        val y0 = delayBuf[(writeIdx - intPart) and ITD_BUF_MASK]
        val y1 = delayBuf[(writeIdx - intPart - 1) and ITD_BUF_MASK]
        val y2 = delayBuf[(writeIdx - intPart - 2) and ITD_BUF_MASK]

        val c0 = y0
        val c1 = 0.5f * (y1 - ym1)
        val c2 = ym1 - 2.5f * y0 + 2.0f * y1 - 0.5f * y2
        val c3 = 0.5f * (y2 - ym1) + 1.5f * (y0 - y1)

        val out = ((c3 * frac + c2) * frac + c1) * frac + c0
        return if (out.isFinite()) out else y0
    }
}
