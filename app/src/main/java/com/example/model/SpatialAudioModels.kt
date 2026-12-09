package com.example.model

import androidx.compose.runtime.Immutable

/**
 * Active headphone spatial audio mode under strict mutual-exclusion policy.
 * Orbit, Around, Wide, and Hall share a unified binaural spatial audio engine
 * and never stack conflicting spatializers or duplicate reverbs.
 */
enum class SpatialEngineMode(val id: String, val displayName: String) {
    OFF(id = "off", displayName = "Off"),
    ORBIT(id = "orbit", displayName = "Orbit"),
    AROUND(id = "around", displayName = "Around"),
    WIDE(id = "wide", displayName = "Wide"),
    HALL(id = "hall", displayName = "Hall");

    companion object {
        fun fromId(id: String?): SpatialEngineMode {
            if (id.isNullOrBlank()) return OFF
            val normalized = id.trim().lowercase()
            return when (normalized) {
                "cinematic_8d", "8d", "orbit" -> ORBIT
                "spatial_360", "360", "around" -> AROUND
                "wide" -> WIDE
                "hall", "concert_hall" -> HALL
                "off" -> OFF
                else -> entries.firstOrNull {
                    it.id.equals(normalized, ignoreCase = true) || it.name.equals(normalized, ignoreCase = true)
                } ?: OFF
            }
        }
    }
}

/**
 * Angular direction for Orbit 360° circular headphone motion.
 */
enum class RotationDirection(val id: String, val displayName: String, val sign: Float) {
    CLOCKWISE(id = "cw", displayName = "Clockwise", sign = 1.0f),
    ANTICLOCKWISE(id = "ccw", displayName = "Counter-CW", sign = -1.0f);

    companion object {
        fun fromId(id: String?): RotationDirection {
            if (id.isNullOrBlank()) return CLOCKWISE
            return entries.firstOrNull {
                it.id.equals(id, ignoreCase = true) || it.name.equals(id, ignoreCase = true)
            } ?: CLOCKWISE
        }
    }
}

/**
 * Mode 1 — Orbit (Moving Spatial Mode).
 * Smoothly rotates the soundstage 360° around the listener's head on the audio sample clock.
 * Default speed 1.0x completes one exact full 360° rotation every 10.0 seconds.
 */
@Immutable
data class OrbitSpatialConfig(
    val rotationSpeed: Float = DEFAULT_SPEED,          // 0.25x..2.50x (1.0x = exact 10.0s full revolution)
    val direction: RotationDirection = RotationDirection.CLOCKWISE,
    val spatialIntensity: Float = 0.72f,               // 0.0..1.0 orbital excursion & directional depth
    val depth: Float = 0.45f,                          // 0.0..1.0 distance & externalization cue
    val rotationEnabled: Boolean = true,               // true = continuous orbit, false = manual hold angle
    val rotationPaused: Boolean = false,               // smoothly pauses angular motion while preserving binaural cue
    val manualAzimuthDeg: Float = 0f                   // 0..359 deg angle when rotationEnabled is false
) {
    val rotationPeriodSeconds: Float
        get() = DEFAULT_ROTATION_PERIOD_SEC / rotationSpeed.coerceIn(MIN_SPEED, MAX_SPEED)

    fun sanitized(): OrbitSpatialConfig = copy(
        rotationSpeed = (if (rotationSpeed.isFinite()) rotationSpeed else DEFAULT_SPEED).coerceIn(MIN_SPEED, MAX_SPEED),
        spatialIntensity = (if (spatialIntensity.isFinite()) spatialIntensity else 0.72f).coerceIn(0f, 1f),
        depth = (if (depth.isFinite()) depth else 0.45f).coerceIn(0f, 1f),
        manualAzimuthDeg = Cinematic8DConfig.normalizeDegrees(if (manualAzimuthDeg.isFinite()) manualAzimuthDeg else 0f)
    )

    companion object {
        const val DEFAULT_ROTATION_PERIOD_SEC = 10.0f
        const val DEFAULT_SPEED = 1.0f
        const val MIN_SPEED = 0.25f
        const val MAX_SPEED = 2.50f
    }
}

/**
 * Mode 2 — Around (Stationary Surrounding Soundstage).
 * Keeps center vocals anchored naturally in front, preserves natural panned instrument placement
 * while extending side elements outward, wraps stationary lateral/rear early reflections and
 * warm diffused ambience around the listener, and leaves sub-bass (<140 Hz) untouched.
 */
@Immutable
data class AroundSpatialConfig(
    val surroundIntensity: Float = 0.68f,              // 0.0..1.0 overall stationary wrap intensity
    val frontToSideBalance: Float = 0.50f,             // 0.0 (Front focused) .. 0.5 (Balanced) .. 1.0 (Side expansive)
    val roomAmbience: Float = 0.36f,                   // 0.0..1.0 diffused Schroeder surrounding ambience
    val depth: Float = 0.50f,                          // 0.0..1.0 externalization distance & reflection depth
    val reflectionLevel: Float = 0.45f                 // 0.0..1.0 stationary lateral & rear early reflections
) {
    fun sanitized(): AroundSpatialConfig = copy(
        surroundIntensity = (if (surroundIntensity.isFinite()) surroundIntensity else 0.68f).coerceIn(0f, 1f),
        frontToSideBalance = (if (frontToSideBalance.isFinite()) frontToSideBalance else 0.50f).coerceIn(0f, 1f),
        roomAmbience = (if (roomAmbience.isFinite()) roomAmbience else 0.36f).coerceIn(0f, 1f),
        depth = (if (depth.isFinite()) depth else 0.50f).coerceIn(0f, 1f),
        reflectionLevel = (if (reflectionLevel.isFinite()) reflectionLevel else 0.45f).coerceIn(0f, 1f)
    )
}

/**
 * Mode 3 — Wide (Expanded Spacious Soundstage).
 * Clean, expansive stereo width above the 140 Hz bass crossover with mono-compatible side-band
 * micro-separation, real-time phase-correlation safety guard, gentle externalization crossfeed,
 * and minimal artificial reverb.
 */
@Immutable
data class WideSpatialConfig(
    val width: Float = 0.65f,                          // 0.0..1.0 upper-band stereo width expansion
    val separation: Float = 0.55f,                     // 0.0..1.0 mono-compatible side-band micro-separation
    val spatialDepth: Float = 0.40f,                   // 0.0..1.0 subtle externalization crossfeed & air depth
    val intensity: Float = 0.70f                       // 0.0..1.0 overall wet blend of Wide processing
) {
    fun sanitized(): WideSpatialConfig = copy(
        width = (if (width.isFinite()) width else 0.65f).coerceIn(0f, 1f),
        separation = (if (separation.isFinite()) separation else 0.55f).coerceIn(0f, 1f),
        spatialDepth = (if (spatialDepth.isFinite()) spatialDepth else 0.40f).coerceIn(0f, 1f),
        intensity = (if (intensity.isFinite()) intensity else 0.70f).coerceIn(0f, 1f)
    )
}

/**
 * Mode 4 — Hall (Concert Hall Acoustic Environment).
 * Realistic concert hall acoustic space using a 2nd-order 185 Hz bass HPF (no muddy low-end tail),
 * adjustable pre-delay (keeps lead vocals upfront), 8-tap early reflections, and a 4-channel
 * normalized Hadamard FDN with physics-based RT60 decay and per-line HF air damping.
 */
@Immutable
data class HallSpatialConfig(
    val hallSize: Float = 0.62f,                       // 0.0..1.0 scales early reflections & FDN room dimensions
    val decayTimeSec: Float = 1.85f,                   // 0.6..4.5s RT60 reverberation tail
    val preDelayMs: Float = 24f,                       // 0..80 ms onset delay separating vocals from reverb
    val damping: Float = 0.48f,                        // 0.0..1.0 high-frequency wall/air absorption
    val reverbMix: Float = 0.34f                       // 0.0..0.65 musical wet concert hall return level
) {
    fun sanitized(): HallSpatialConfig = copy(
        hallSize = (if (hallSize.isFinite()) hallSize else 0.62f).coerceIn(0f, 1f),
        decayTimeSec = (if (decayTimeSec.isFinite()) decayTimeSec else 1.85f).coerceIn(MIN_DECAY_SEC, MAX_DECAY_SEC),
        preDelayMs = (if (preDelayMs.isFinite()) preDelayMs else 24f).coerceIn(MIN_PREDELAY_MS, MAX_PREDELAY_MS),
        damping = (if (damping.isFinite()) damping else 0.48f).coerceIn(0f, 1f),
        reverbMix = (if (reverbMix.isFinite()) reverbMix else 0.34f).coerceIn(0f, MAX_REVERB_MIX)
    )

    companion object {
        const val MIN_DECAY_SEC = 0.6f
        const val MAX_DECAY_SEC = 4.5f
        const val MIN_PREDELAY_MS = 0f
        const val MAX_PREDELAY_MS = 80f
        const val MAX_REVERB_MIX = 0.65f
    }
}

/**
 * Unified, mutually exclusive Headphone Immersive Spatial Audio configuration
 * covering all four modes (Orbit, Around, Wide, Hall) plus headphone-first safety routing.
 */
@Immutable
data class HeadphoneSpatialStudioConfig(
    val activeMode: SpatialEngineMode = SpatialEngineMode.OFF,
    val orbit: OrbitSpatialConfig = OrbitSpatialConfig(),
    val around: AroundSpatialConfig = AroundSpatialConfig(),
    val wide: WideSpatialConfig = WideSpatialConfig(),
    val hall: HallSpatialConfig = HallSpatialConfig(),
    val allowSpeakerPreview: Boolean = false
) {
    fun sanitized(): HeadphoneSpatialStudioConfig = copy(
        orbit = orbit.sanitized(),
        around = around.sanitized(),
        wide = wide.sanitized(),
        hall = hall.sanitized()
    )
}

/**
 * Legacy configuration preserved for smooth preference migration and test compatibility.
 */
@Immutable
data class Cinematic8DConfig(
    val enabled: Boolean = false,
    val rotationSpeed: Float = 1.0f,
    val direction: RotationDirection = RotationDirection.CLOCKWISE,
    val spatialDepth: Float = 0.45f,
    val movementIntensity: Float = 0.72f,
    val stereoWidth: Float = 0.70f,
    val autoRotation: Boolean = true,
    val rotationPaused: Boolean = false,
    val manualAzimuthDeg: Float = 0f
) {
    fun sanitized(): Cinematic8DConfig = copy(
        rotationSpeed = (if (rotationSpeed.isFinite()) rotationSpeed else 1.0f).coerceIn(0.25f, 2.50f),
        spatialDepth = (if (spatialDepth.isFinite()) spatialDepth else 0.45f).coerceIn(0.0f, 1.0f),
        movementIntensity = (if (movementIntensity.isFinite()) movementIntensity else 0.72f).coerceIn(0.0f, 1.0f),
        stereoWidth = (if (stereoWidth.isFinite()) stereoWidth else 0.70f).coerceIn(0.0f, 1.0f),
        manualAzimuthDeg = normalizeDegrees(if (manualAzimuthDeg.isFinite()) manualAzimuthDeg else 0f)
    )

    fun toOrbitConfig(): OrbitSpatialConfig = OrbitSpatialConfig(
        rotationSpeed = rotationSpeed.coerceIn(OrbitSpatialConfig.MIN_SPEED, OrbitSpatialConfig.MAX_SPEED),
        direction = direction,
        spatialIntensity = movementIntensity.coerceIn(0f, 1f),
        depth = spatialDepth.coerceIn(0f, 1f),
        rotationEnabled = autoRotation,
        rotationPaused = rotationPaused,
        manualAzimuthDeg = manualAzimuthDeg
    ).sanitized()

    companion object {
        fun normalizeDegrees(deg: Float): Float {
            var d = deg % 360f
            if (d < 0f) d += 360f
            return d
        }

        fun fromOrbit(enabled: Boolean, orbit: OrbitSpatialConfig): Cinematic8DConfig = Cinematic8DConfig(
            enabled = enabled,
            rotationSpeed = orbit.rotationSpeed,
            direction = orbit.direction,
            spatialDepth = orbit.depth,
            movementIntensity = orbit.spatialIntensity,
            autoRotation = orbit.rotationEnabled,
            rotationPaused = orbit.rotationPaused,
            manualAzimuthDeg = orbit.manualAzimuthDeg
        ).sanitized()
    }
}

/**
 * Legacy 360 Audio configuration preserved for backward compatibility and preference migration.
 */
@Immutable
data class Spatial360Config(
    val enabled: Boolean = false,
    val spatialIntensity: Float = 0.68f,
    val stereoWidth: Float = 0.72f,
    val depth: Float = 0.50f,
    val ambience: Float = 0.36f,
    val surroundIntensity: Float = 0.68f,
    val frontBackBalance: Float = 0.0f,
    val azimuthOffsetDeg: Float = 0.0f,
    val movementEnabled: Boolean = false,
    val hrtfEnabled: Boolean = true,
    val outputMode: SpatialMode = SpatialMode.HEADPHONES
) {
    fun sanitized(): Spatial360Config = copy(
        spatialIntensity = (if (spatialIntensity.isFinite()) spatialIntensity else 0.68f).coerceIn(0.0f, 1.0f),
        stereoWidth = (if (stereoWidth.isFinite()) stereoWidth else 0.72f).coerceIn(0.0f, 1.0f),
        depth = (if (depth.isFinite()) depth else 0.50f).coerceIn(0.0f, 1.0f),
        ambience = (if (ambience.isFinite()) ambience else 0.36f).coerceIn(0.0f, 1.0f),
        surroundIntensity = (if (surroundIntensity.isFinite()) surroundIntensity else 0.68f).coerceIn(0.0f, 1.0f),
        frontBackBalance = (if (frontBackBalance.isFinite()) frontBackBalance else 0.0f).coerceIn(-1.0f, 1.0f),
        azimuthOffsetDeg = (if (azimuthOffsetDeg.isFinite()) azimuthOffsetDeg else 0.0f).coerceIn(-180.0f, 180.0f)
    )

    fun toAroundConfig(): AroundSpatialConfig = AroundSpatialConfig(
        surroundIntensity = surroundIntensity.coerceIn(0f, 1f),
        frontToSideBalance = ((1f - frontBackBalance) * 0.5f).coerceIn(0f, 1f),
        roomAmbience = ambience.coerceIn(0f, 1f),
        depth = depth.coerceIn(0f, 1f),
        reflectionLevel = (0.35f + 0.35f * depth).coerceIn(0f, 1f)
    ).sanitized()

    companion object {
        fun fromAround(enabled: Boolean, around: AroundSpatialConfig): Spatial360Config = Spatial360Config(
            enabled = enabled,
            spatialIntensity = around.surroundIntensity,
            depth = around.depth,
            ambience = around.roomAmbience,
            surroundIntensity = around.surroundIntensity,
            frontBackBalance = (1f - 2f * around.frontToSideBalance).coerceIn(-1f, 1f)
        ).sanitized()
    }
}

/**
 * Live telemetry emitted directly from the real-time spatial DSP engine to drive Audio Studio
 * visualizers accurately from actual DSP state rather than detached UI timers.
 */
@Immutable
data class SpatialTelemetry(
    val activeMode: SpatialEngineMode = SpatialEngineMode.OFF,
    val azimuthRad: Float = 0f,
    val orbitPeriodSec: Float = OrbitSpatialConfig.DEFAULT_ROTATION_PERIOD_SEC,
    val effectiveIntensity: Float = 0f,
    val leftGain: Float = 1f,
    val rightGain: Float = 1f,
    val frontBackFactor: Float = 0f,
    val hrtfActive: Boolean = false,
    val headphoneOutputActive: Boolean = true,
    val speakerBypassed: Boolean = false,
    val hallOwnsReverb: Boolean = false,
    val phaseCorrelation: Float = 1f,
    val rotationPaused: Boolean = false,
    val spatialSafetyBypassed: Boolean = false,
    val diagnosticMessage: String? = null
)
