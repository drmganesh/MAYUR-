package domain.motion

import androidx.compose.runtime.Immutable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * All 15 interactive gesture-driven transition styles supported across MAYUR.
 * Every style maps real finger displacement, velocity, and direction onto both outgoing
 * and incoming surfaces via [GestureTransitionMath].
 */
enum class GestureTransitionStyle(
    val label: String,
    val shortLabel: String,
    val description: String,
    val requiresApi31Blur: Boolean = false,
    val isGpuHeavy: Boolean = false,
    val lowEndFallback: String = "SMOOTH_SLIDE",
    val effectTier: GestureEffectTier = GestureEffectTier.LEVEL_1_UNIVERSAL
) {
    SMOOTH_SLIDE(
        label = "Smooth Slide",
        shortLabel = "Slide",
        description = "Content glides smoothly in the gesture direction",
        effectTier = GestureEffectTier.LEVEL_1_UNIVERSAL
    ),
    FADE(
        label = "Fade Transition",
        shortLabel = "Fade",
        description = "Previous content dissolves softly as new content emerges",
        effectTier = GestureEffectTier.LEVEL_1_UNIVERSAL
    ),
    SCALE(
        label = "Scale Transition",
        shortLabel = "Scale",
        description = "Content scales smoothly up and down during the gesture",
        effectTier = GestureEffectTier.LEVEL_1_UNIVERSAL
    ),
    FLIP_3D(
        label = "3D Card Rotation",
        shortLabel = "3D Card",
        description = "Current screen rotates in 3D perspective following your finger",
        isGpuHeavy = true,
        lowEndFallback = "SCALE",
        effectTier = GestureEffectTier.LEVEL_2_ENHANCED
    ),
    PARALLAX(
        label = "Parallax Depth",
        shortLabel = "Parallax",
        description = "Foreground tracks finger while background glides with depth",
        effectTier = GestureEffectTier.LEVEL_1_UNIVERSAL
    ),
    DEPTH(
        label = "Depth Zoom",
        shortLabel = "Depth",
        description = "Outgoing screen recedes backward as next screen zooms forward",
        lowEndFallback = "SCALE",
        effectTier = GestureEffectTier.LEVEL_2_ENHANCED
    ),
    ELASTIC(
        label = "Elastic Stretch",
        shortLabel = "Elastic",
        description = "Subtle rubber-band stretch with edge resistance and spring rebound",
        effectTier = GestureEffectTier.LEVEL_1_UNIVERSAL
    ),
    SPRING(
        label = "Spring Transition",
        shortLabel = "Spring",
        description = "Natural spring physics with damped settling momentum",
        effectTier = GestureEffectTier.LEVEL_1_UNIVERSAL
    ),
    CUBE(
        label = "Cube Rotation",
        shortLabel = "Cube",
        description = "Adjacent screens hinge and rotate like faces of a 3D cube",
        isGpuHeavy = true,
        lowEndFallback = "PARALLAX",
        effectTier = GestureEffectTier.LEVEL_2_ENHANCED
    ),
    ZOOM(
        label = "Zoom Transition",
        shortLabel = "Zoom",
        description = "Outgoing screen zooms past while next screen zooms into place",
        effectTier = GestureEffectTier.LEVEL_1_UNIVERSAL
    ),
    REVEAL(
        label = "Reveal Transition",
        shortLabel = "Reveal",
        description = "Incoming content wipes open progressively along the gesture",
        lowEndFallback = "SMOOTH_SLIDE",
        effectTier = GestureEffectTier.LEVEL_2_ENHANCED
    ),
    MORPH(
        label = "Morph Transition",
        shortLabel = "Morph",
        description = "Surfaces compress, round, and expand continuously between states",
        lowEndFallback = "SCALE",
        effectTier = GestureEffectTier.LEVEL_2_ENHANCED
    ),
    CARD_STACK(
        label = "Layered Card Swipe",
        shortLabel = "Cards",
        description = "Active card tracks finger over layered cards beneath",
        lowEndFallback = "PARALLAX",
        effectTier = GestureEffectTier.LEVEL_2_ENHANCED
    ),
    BLUR(
        label = "Blur Transition",
        shortLabel = "Blur",
        description = "Controlled motion blur blended with movement and fade",
        requiresApi31Blur = true,
        isGpuHeavy = true,
        lowEndFallback = "FADE",
        effectTier = GestureEffectTier.LEVEL_3_ADVANCED
    ),
    CIRCULAR_REVEAL(
        label = "Circular Reveal",
        shortLabel = "Circle",
        description = "New content expands radially from the gesture touch origin",
        isGpuHeavy = true,
        lowEndFallback = "ZOOM",
        effectTier = GestureEffectTier.LEVEL_2_ENHANCED
    ),
    LIQUID_SWIPE(
        label = "Liquid Swipe",
        shortLabel = "Liquid",
        description = "Organic curved liquid edge flows across following your finger",
        isGpuHeavy = true,
        lowEndFallback = "REVEAL",
        effectTier = GestureEffectTier.LEVEL_3_ADVANCED
    ),
    GLASS_MORPH(
        label = "Glass Morph",
        shortLabel = "Glass",
        description = "Translucent frosted depth shift with zero external libraries",
        requiresApi31Blur = true,
        isGpuHeavy = true,
        lowEndFallback = "DEPTH",
        effectTier = GestureEffectTier.LEVEL_3_ADVANCED
    ),
    PERSPECTIVE_TILT(
        label = "Perspective Tilt",
        shortLabel = "Tilt",
        description = "Continuous 2-axis tilt and depth following finger origin",
        isGpuHeavy = true,
        lowEndFallback = "PARALLAX",
        effectTier = GestureEffectTier.LEVEL_2_ENHANCED
    ),
    RIBBON(
        label = "Ribbon Transition",
        shortLabel = "Ribbon",
        description = "Lightweight curved ribbon bend in the direction of movement",
        lowEndFallback = "PARALLAX",
        effectTier = GestureEffectTier.LEVEL_3_ADVANCED
    ),
    MAGNETIC_SNAP(
        label = "Magnetic Snap",
        shortLabel = "Magnetic",
        description = "Subtle magnetic resistance pulling toward the nearest detent",
        effectTier = GestureEffectTier.LEVEL_1_UNIVERSAL
    );

    fun fallbackStyle(): GestureTransitionStyle =
        entries.firstOrNull { it.name == lowEndFallback } ?: SMOOTH_SLIDE

    companion object {
        val DEFAULT = SMOOTH_SLIDE

        /** The 12 flagship FingerFlow interactive effects in showcase order. */
        val fingerFlowCore: List<GestureTransitionStyle> = listOf(
            FLIP_3D,
            LIQUID_SWIPE,
            GLASS_MORPH,
            PARALLAX,
            CUBE,
            ELASTIC,
            PERSPECTIVE_TILT,
            CIRCULAR_REVEAL,
            DEPTH,
            CARD_STACK,
            RIBBON,
            MAGNETIC_SNAP
        )

        val level1Universal: List<GestureTransitionStyle> =
            entries.filter { it.effectTier == GestureEffectTier.LEVEL_1_UNIVERSAL }

        val level2Enhanced: List<GestureTransitionStyle> =
            entries.filter { it.effectTier == GestureEffectTier.LEVEL_2_ENHANCED }

        val level3Advanced: List<GestureTransitionStyle> =
            entries.filter { it.effectTier == GestureEffectTier.LEVEL_3_ADVANCED }

        fun fromName(raw: String?): GestureTransitionStyle =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DEFAULT
    }
}

/**
 * Interaction categories across MAYUR that can each use an independent transition style.
 */
enum class GestureTransitionCategory(
    val label: String,
    val description: String,
    val defaultStyle: GestureTransitionStyle
) {
    BOTTOM_NAVIGATION(
        label = "Bottom Navigation",
        description = "Home, Search, Library & Online tab switches",
        defaultStyle = GestureTransitionStyle.SMOOTH_SLIDE
    ),
    FULL_SCREEN_PLAYER(
        label = "Full-Screen Player",
        description = "Opening, closing & swiping in Now Playing",
        defaultStyle = GestureTransitionStyle.CARD_STACK
    ),
    MINI_PLAYER(
        label = "Mini-Player",
        description = "Track skip, expand & collapse drags",
        defaultStyle = GestureTransitionStyle.ELASTIC
    ),
    QUEUE(
        label = "Queue Navigation",
        description = "Opening & dismissing the playing queue",
        defaultStyle = GestureTransitionStyle.DEPTH
    ),
    LIBRARY(
        label = "Library Navigation",
        description = "Folders, playlists & library sections",
        defaultStyle = GestureTransitionStyle.PARALLAX
    ),
    ONLINE_VIDEO(
        label = "Online Video",
        description = "Video player, channels & mode switches",
        defaultStyle = GestureTransitionStyle.ZOOM
    ),
    LYRICS(
        label = "Lyrics Navigation",
        description = "Opening & closing synchronized lyrics",
        defaultStyle = GestureTransitionStyle.BLUR
    ),
    SETTINGS(
        label = "Settings Navigation",
        description = "Navigating settings & customization screens",
        defaultStyle = GestureTransitionStyle.SPRING
    ),
    BACK_NAVIGATION(
        label = "Back Navigation",
        description = "Back stack dismissal & swipe-back gestures",
        defaultStyle = GestureTransitionStyle.DEPTH
    );

    companion object {
        fun fromName(raw: String?): GestureTransitionCategory? =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
    }
}

enum class GestureTransitionAxis {
    HORIZONTAL,
    VERTICAL
}

/**
 * Explicit lifecycle state machine for every interactive gesture-driven transition.
 *
 * Valid flows:
 * - Forward/backward commit: `IDLE -> DRAGGING -> SETTLING -> COMPLETED -> IDLE`
 * - Cancel / short swipe / multi-touch / diagonal yield: `DRAGGING -> CANCELLED -> IDLE`
 * - Interruption (rapid re-touch, background `ON_STOP`, disposal): any active phase -> `IDLE` (or `DRAGGING` on re-touch).
 */
enum class GestureTransitionPhase {
    IDLE,
    DRAGGING,
    SETTLING,
    COMPLETED,
    CANCELLED
}

/**
 * Immutable snapshot of an in-flight interactive gesture transition.
 */
@Immutable
data class GestureTransitionRuntimeState(
    val phase: GestureTransitionPhase = GestureTransitionPhase.IDLE,
    val activeDirection: Int = 0,
    val progress: Float = 0f,
    val velocityPxPerSec: Float = 0f,
    val originX: Float = 0.5f,
    val originY: Float = 0.5f,
    val gestureId: Long = 0L,
    val committedGestureId: Long = -1L,
    val settleTarget: Float = 0f
) {
    val isActive: Boolean get() = phase != GestureTransitionPhase.IDLE
    val hasCommittedCurrentGesture: Boolean get() = gestureId > 0L && committedGestureId == gestureId
}

/**
 * Pure, deterministic state-machine reducer guaranteeing:
 * - Single valid phase at all times (never stuck in DRAGGING or SETTLING)
 * - Zero double-commits (gated by [GestureTransitionRuntimeState.gestureId])
 * - NaN / Infinity safety on progress, velocity, and touch origins
 */
object GestureTransitionStateMachine {

    fun onDragStart(
        state: GestureTransitionRuntimeState,
        originX: Float,
        originY: Float
    ): GestureTransitionRuntimeState {
        val nextId = state.gestureId + 1L
        return GestureTransitionRuntimeState(
            phase = GestureTransitionPhase.DRAGGING,
            activeDirection = 0,
            progress = 0f,
            velocityPxPerSec = 0f,
            originX = originX.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f,
            originY = originY.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f,
            gestureId = nextId,
            committedGestureId = state.committedGestureId,
            settleTarget = 0f
        )
    }

    fun onDragUpdate(
        state: GestureTransitionRuntimeState,
        progress: Float,
        velocityPxPerSec: Float = 0f
    ): GestureTransitionRuntimeState {
        if (state.phase != GestureTransitionPhase.DRAGGING) return state
        val safeP = progress.takeIf { it.isFinite() }?.coerceIn(-1f, 1f) ?: 0f
        val safeVel = velocityPxPerSec.takeIf { it.isFinite() } ?: 0f
        val dir = when {
            safeP > 0.002f -> 1
            safeP < -0.002f -> -1
            else -> state.activeDirection
        }
        return state.copy(
            progress = safeP,
            activeDirection = dir,
            velocityPxPerSec = safeVel
        )
    }

    fun onDragEnd(
        state: GestureTransitionRuntimeState,
        locked: Boolean,
        cancelled: Boolean,
        velocityPxPerSec: Float,
        velocityThresholdPxPerSec: Float,
        distanceThresholdFraction: Float = 0.34f
    ): GestureTransitionRuntimeState {
        if (state.phase != GestureTransitionPhase.DRAGGING) return state
        val safeVel = velocityPxPerSec.takeIf { it.isFinite() } ?: 0f
        val safeVelThreshold = velocityThresholdPxPerSec.takeIf { it.isFinite() && it > 0f } ?: 900f
        val safeDistThreshold = distanceThresholdFraction.takeIf { it.isFinite() }?.coerceIn(0.15f, 0.75f) ?: 0.34f

        if (cancelled || !locked) {
            return state.copy(
                phase = GestureTransitionPhase.CANCELLED,
                velocityPxPerSec = 0f,
                settleTarget = 0f
            )
        }

        val shouldCommit = abs(state.progress) >= safeDistThreshold || abs(safeVel) >= safeVelThreshold
        val target = when {
            !shouldCommit -> 0f
            abs(state.progress) > 0.10f -> if (state.progress > 0f) 1f else -1f
            else -> if (safeVel > 0f) 1f else -1f
        }
        val targetDir = when {
            target > 0.5f -> 1
            target < -0.5f -> -1
            else -> 0
        }
        return state.copy(
            phase = if (target == 0f) GestureTransitionPhase.CANCELLED else GestureTransitionPhase.SETTLING,
            activeDirection = if (targetDir != 0) targetDir else state.activeDirection,
            velocityPxPerSec = safeVel,
            settleTarget = target
        )
    }

    fun onCancel(state: GestureTransitionRuntimeState): GestureTransitionRuntimeState =
        if (state.phase == GestureTransitionPhase.IDLE) state
        else state.copy(
            phase = GestureTransitionPhase.CANCELLED,
            velocityPxPerSec = 0f,
            settleTarget = 0f
        )

    /**
     * Marks a settling gesture as finished. Returns the updated state along with the committed
     * direction (`+1` forward, `-1` backward, `0` none) guaranteed to fire at most ONCE per gesture.
     */
    fun onSettled(state: GestureTransitionRuntimeState): Pair<GestureTransitionRuntimeState, Int> {
        if (state.phase != GestureTransitionPhase.SETTLING && state.phase != GestureTransitionPhase.CANCELLED) {
            return state to 0
        }
        val commitDir = if (
            state.phase == GestureTransitionPhase.SETTLING &&
            !state.hasCommittedCurrentGesture &&
            abs(state.settleTarget) > 0.5f
        ) {
            if (state.settleTarget > 0f) 1 else -1
        } else {
            0
        }
        val next = state.copy(
            phase = if (commitDir != 0) GestureTransitionPhase.COMPLETED else GestureTransitionPhase.IDLE,
            progress = 0f,
            velocityPxPerSec = 0f,
            activeDirection = if (commitDir != 0) commitDir else 0,
            settleTarget = 0f,
            committedGestureId = if (commitDir != 0) state.gestureId else state.committedGestureId
        )
        return next to commitDir
    }

    fun onResetToIdle(state: GestureTransitionRuntimeState): GestureTransitionRuntimeState =
        GestureTransitionRuntimeState(
            phase = GestureTransitionPhase.IDLE,
            gestureId = state.gestureId,
            committedGestureId = state.committedGestureId
        )
}

/**
 * Persisted configuration for MAYUR's 15-style Gesture Transition System.
 */
@Immutable
data class GestureTransitionConfig(
    val enabled: Boolean = true,
    val globalStyle: GestureTransitionStyle = GestureTransitionStyle.SMOOTH_SLIDE,
    val usePerCategoryStyles: Boolean = false,
    val categoryStyles: Map<GestureTransitionCategory, GestureTransitionStyle> = defaultCategoryStyles(),
    val animationSpeed: Float = 1.0f,
    val transitionIntensity: Float = 1.0f,
    val depthIntensity: Float = 0.8f,
    val parallaxIntensity: Float = 0.8f,
    val springResponsiveness: Float = 1.0f,
    val blurIntensity: Float = 0.6f,
    val perspectiveIntensity: Float = 1.0f,
    val elasticity: Float = 0.85f
) {
    /**
     * Resolves the raw user-chosen style for [category] before hardware/accessibility guards.
     */
    fun configuredStyleFor(category: GestureTransitionCategory): GestureTransitionStyle =
        if (usePerCategoryStyles) {
            categoryStyles[category] ?: category.defaultStyle
        } else {
            globalStyle
        }

    /**
     * Resolves the safe, device-appropriate transition style for [category] using a strict
     * 4-tier compatibility fallback hierarchy:
     * 1. Requested style (when supported and device resources are nominal)
     * 2. Reduced-complexity equivalent (`fallbackStyle()`) for API 26–30 blur or low-RAM GPU-heavy styles
     * 3. Lightweight smooth equivalent (`SMOOTH_SLIDE` or `FADE`) under Battery Saver / thermal throttling / reduced movement
     * 4. Instant/Fade minimal fallback when transitions are disabled or `ANIMATOR_DURATION_SCALE == 0`
     */
    fun effectiveStyleFor(
        category: GestureTransitionCategory,
        motion: EffectiveMotionState,
        supportsApi31Blur: Boolean = motion.allowRealTimeBlur,
        maxAllowedTier: GestureEffectTier = GestureEffectTier.LEVEL_3_ADVANCED
    ): GestureTransitionStyle = resolveEffectiveStyle(
        requested = configuredStyleFor(category),
        motion = motion,
        supportsApi31Blur = supportsApi31Blur,
        maxAllowedTier = maxAllowedTier
    )

    fun resolveEffectiveStyle(
        requested: GestureTransitionStyle,
        motion: EffectiveMotionState,
        supportsApi31Blur: Boolean = motion.allowRealTimeBlur,
        maxAllowedTier: GestureEffectTier = GestureEffectTier.LEVEL_3_ADVANCED
    ): GestureTransitionStyle {
        // Tier 4: disabled or system animator scale 0 -> minimal Fade fallback (still safe & instant)
        if (!enabled || !motion.animationsEnabled) {
            return GestureTransitionStyle.FADE
        }
        // Tier 3: reduced large-scale movement, Battery Saver, or thermal pressure -> lightweight smooth equivalent
        if (!motion.allowLargeScaleMovement || motion.isPowerSaveMode || motion.thermalTier != ThermalThrottleTier.NOMINAL) {
            return if (requested.requiresApi31Blur || requested.isGpuHeavy || requested == GestureTransitionStyle.FADE) {
                GestureTransitionStyle.FADE
            } else {
                GestureTransitionStyle.SMOOTH_SLIDE
            }
        }
        // Tier 2: API < 31 blur fallback & low-RAM GPU-heavy fallback
        var resolved = requested
        if (resolved.requiresApi31Blur && (!supportsApi31Blur || motion.isLowRamDevice)) {
            resolved = resolved.fallbackStyle()
        }
        if (resolved.isGpuHeavy && motion.isLowRamDevice) {
            resolved = resolved.fallbackStyle()
        }
        // Adaptive live frame-pacing ceiling (steps down LEVEL_3 -> LEVEL_2 -> LEVEL_1 cleanly, keeping finger tracking 1:1)
        var guard = 0
        while (resolved.effectTier.rank > maxAllowedTier.rank && guard < 4) {
            val next = resolved.fallbackStyle()
            if (next == resolved) {
                resolved = GestureTransitionStyle.SMOOTH_SLIDE
                break
            }
            resolved = next
            guard++
        }
        return resolved
    }

    /**
     * Computes duration in ms adjusted by [animationSpeed] (higher speed = shorter duration)
     * and the active [EffectiveMotionState].
     */
    fun resolvedDurationMs(baseMs: Int, motion: EffectiveMotionState): Int {
        val clampedSpeed = animationSpeed.takeIf { it.isFinite() }?.coerceIn(0.5f, 2.0f) ?: 1.0f
        val adjustedBase = (baseMs / clampedSpeed).toInt().coerceIn(80, 680)
        return motion.durationMillis(adjustedBase, essential = false)
    }

    /**
     * Spring damping ratio derived from [springResponsiveness] and style.
     */
    fun springDampingRatio(style: GestureTransitionStyle): Float {
        val resp = springResponsiveness.takeIf { it.isFinite() }?.coerceIn(0.5f, 1.8f) ?: 1.0f
        val elas = elasticity.takeIf { it.isFinite() }?.coerceIn(0f, 1.5f) ?: 0.85f
        return when (style) {
            GestureTransitionStyle.ELASTIC -> (0.60f / (resp.pow(0.24f) * (0.80f + elas * 0.24f))).coerceIn(0.38f, 0.78f)
            GestureTransitionStyle.MAGNETIC_SNAP -> (0.74f - elas * 0.08f).coerceIn(0.54f, 0.86f)
            GestureTransitionStyle.SPRING -> (0.76f / resp.pow(0.20f)).coerceIn(0.54f, 0.88f)
            GestureTransitionStyle.LIQUID_SWIPE -> (0.82f - elas * 0.07f).coerceIn(0.62f, 0.92f)
            GestureTransitionStyle.RIBBON -> (0.78f - elas * 0.06f).coerceIn(0.58f, 0.90f)
            GestureTransitionStyle.PERSPECTIVE_TILT,
            GestureTransitionStyle.GLASS_MORPH -> (0.88f - (resp - 1f) * 0.05f).coerceIn(0.72f, 0.96f)
            GestureTransitionStyle.FLIP_3D,
            GestureTransitionStyle.CUBE -> (0.84f - (resp - 1f) * 0.06f).coerceIn(0.68f, 0.94f)
            GestureTransitionStyle.MORPH,
            GestureTransitionStyle.CARD_STACK -> (0.86f - (resp - 1f) * 0.08f).coerceIn(0.70f, 0.94f)
            else -> (0.90f - (resp - 1f) * 0.05f).coerceIn(0.78f, 0.96f)
        }
    }

    /**
     * Spring stiffness derived from [springResponsiveness], [elasticity], and [animationSpeed].
     * Each FingerFlow effect receives distinct tactile physics rather than sharing one spring.
     */
    fun springStiffness(style: GestureTransitionStyle): Float {
        val resp = springResponsiveness.takeIf { it.isFinite() }?.coerceIn(0.5f, 1.8f) ?: 1.0f
        val speed = animationSpeed.takeIf { it.isFinite() }?.coerceIn(0.5f, 2.0f) ?: 1.0f
        val base = when (style) {
            GestureTransitionStyle.ELASTIC -> 260f
            GestureTransitionStyle.LIQUID_SWIPE -> 310f
            GestureTransitionStyle.RIBBON -> 340f
            GestureTransitionStyle.MAGNETIC_SNAP -> 520f
            GestureTransitionStyle.SPRING -> 380f
            GestureTransitionStyle.GLASS_MORPH -> 400f
            GestureTransitionStyle.PERSPECTIVE_TILT -> 420f
            GestureTransitionStyle.FLIP_3D,
            GestureTransitionStyle.CUBE -> 360f
            GestureTransitionStyle.CIRCULAR_REVEAL -> 460f
            else -> 440f
        }
        return (base * resp * speed).coerceIn(140f, 1300f)
    }

    fun sanitized(): GestureTransitionConfig = copy(
        animationSpeed = animationSpeed.takeIf { it.isFinite() }?.coerceIn(0.5f, 2.0f) ?: 1.0f,
        transitionIntensity = transitionIntensity.takeIf { it.isFinite() }?.coerceIn(0.2f, 1.5f) ?: 1.0f,
        depthIntensity = depthIntensity.takeIf { it.isFinite() }?.coerceIn(0f, 1.5f) ?: 0.8f,
        parallaxIntensity = parallaxIntensity.takeIf { it.isFinite() }?.coerceIn(0f, 1.5f) ?: 0.8f,
        springResponsiveness = springResponsiveness.takeIf { it.isFinite() }?.coerceIn(0.5f, 1.8f) ?: 1.0f,
        blurIntensity = blurIntensity.takeIf { it.isFinite() }?.coerceIn(0f, 1.0f) ?: 0.6f,
        perspectiveIntensity = perspectiveIntensity.takeIf { it.isFinite() }?.coerceIn(0.2f, 1.6f) ?: 1.0f,
        elasticity = elasticity.takeIf { it.isFinite() }?.coerceIn(0f, 1.5f) ?: 0.85f
    )

    companion object {
        val DEFAULT = GestureTransitionConfig()

        fun defaultCategoryStyles(): Map<GestureTransitionCategory, GestureTransitionStyle> =
            GestureTransitionCategory.entries.associateWith { it.defaultStyle }
    }
}

/**
 * Pure GPU-friendly transform parameters emitted for a single layer (incoming or outgoing)
 * during a gesture or transition frame. Zero Compose/Android allocations.
 */
@Immutable
data class GestureLayerTransform(
    val translationX: Float = 0f,
    val translationY: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val alpha: Float = 1f,
    val rotationX: Float = 0f,
    val rotationY: Float = 0f,
    val pivotX: Float = 0.5f,
    val pivotY: Float = 0.5f,
    val cameraDistanceMultiplier: Float = 12f,
    val blurRadiusDp: Float = 0f,
    val clipRevealFraction: Float = 1f,
    val clipRevealFromEnd: Boolean = true,
    val circularRevealFraction: Float = 1f,
    val originX: Float = 0.5f,
    val originY: Float = 0.5f,
    val cornerRadiusFraction: Float = 0f,
    val shadowElevationDp: Float = 0f,
    val liquidRevealFraction: Float = 1f,
    val liquidFromEnd: Boolean = true,
    val liquidWaveAmplitude: Float = 0f,
    val glassFrostAlpha: Float = 0f
) {
    fun isFinite(): Boolean =
        translationX.isFinite() && translationY.isFinite() &&
            scaleX.isFinite() && scaleY.isFinite() &&
            alpha.isFinite() && rotationX.isFinite() &&
            rotationY.isFinite() && blurRadiusDp.isFinite() &&
            clipRevealFraction.isFinite() && circularRevealFraction.isFinite() &&
            liquidRevealFraction.isFinite() && liquidWaveAmplitude.isFinite() &&
            glassFrostAlpha.isFinite()

    companion object {
        val IDENTITY = GestureLayerTransform()
    }
}

/**
 * Deterministic, pure transform calculator powering FingerFlow real-time finger-tracked
 * gestures, overlays, mini-player drags, and the interactive Preview / Compare stage.
 */
object GestureTransitionMath {

    /**
     * Normalized FingerFlow transition progress:
     * `progress = clamp(abs(dragDistance) / availableTransitionDistance, 0f, 1f)`
     */
    fun normalizedProgress(
        dragDistancePx: Float,
        availableTransitionDistancePx: Float
    ): Float {
        if (!dragDistancePx.isFinite() || !availableTransitionDistancePx.isFinite()) return 0f
        return (abs(dragDistancePx) / availableTransitionDistancePx.coerceAtLeast(1f)).coerceIn(0f, 1f)
    }

    /**
     * Non-linear elastic drag resistance near boundaries so screens feel physically tethered.
     */
    fun applyElasticResistance(
        signedDistancePx: Float,
        maxSpanPx: Float,
        elasticity: Float = 0.85f
    ): Float {
        val span = maxSpanPx.coerceAtLeast(1f)
        val norm = signedDistancePx / span
        val absNorm = abs(norm)
        val resistance = (1.15f + (1f - elasticity.coerceIn(0f, 1.5f) * 0.35f)).coerceIn(0.65f, 1.85f)
        val curved = absNorm / (1f + absNorm * 0.52f * resistance)
        val sign = if (signedDistancePx >= 0f) 1f else -1f
        return sign * span * curved.coerceIn(0f, 1.0f)
    }

    /**
     * Computes the transform for either the outgoing (`isIncoming = false`) or incoming
     * (`isIncoming = true`) surface at normalized gesture [progress].
     *
     * @param progress `0f` = resting on outgoing surface.
     *                 `+1f` = fully transitioned forward (swiping left / up).
     *                 `-1f` = fully transitioned backward (swiping right / down).
     */
    fun computeTransform(
        style: GestureTransitionStyle,
        progress: Float,
        isIncoming: Boolean,
        widthPx: Float,
        heightPx: Float,
        axis: GestureTransitionAxis = GestureTransitionAxis.HORIZONTAL,
        config: GestureTransitionConfig = GestureTransitionConfig.DEFAULT,
        originX: Float = 0.5f,
        originY: Float = 0.5f
    ): GestureLayerTransform {
        val safeP = progress.takeIf { it.isFinite() }?.coerceIn(-1f, 1f) ?: 0f
        val mag = abs(safeP)
        val dir = if (safeP >= 0f) 1f else -1f // +1 forward (swipe left/up), -1 backward
        val intensity = config.transitionIntensity.coerceIn(0.2f, 1.5f)
        val depth = config.depthIntensity.coerceIn(0f, 1.5f)
        val parallax = config.parallaxIntensity.coerceIn(0f, 1.5f)
        val blurAmt = config.blurIntensity.coerceIn(0f, 1.0f)
        val perspective = config.perspectiveIntensity.coerceIn(0.2f, 1.6f)
        val elas = config.elasticity.coerceIn(0f, 1.5f)
        val span = if (axis == GestureTransitionAxis.HORIZONTAL) widthPx.coerceAtLeast(1f) else heightPx.coerceAtLeast(1f)
        val safeOx = originX.coerceIn(0f, 1f)
        val safeOy = originY.coerceIn(0f, 1f)

        fun translate(amount: Float): Pair<Float, Float> =
            if (axis == GestureTransitionAxis.HORIZONTAL) amount to 0f else 0f to amount

        return when (style) {
            GestureTransitionStyle.SMOOTH_SLIDE -> {
                val offset = if (isIncoming) (1f - mag) * dir * span * intensity.coerceAtMost(1.15f)
                else -safeP * span * 0.88f * intensity.coerceAtMost(1.15f)
                val (tx, ty) = translate(offset)
                val alpha = if (isIncoming) (0.35f + 0.65f * mag).coerceIn(0f, 1f)
                else (1f - 0.35f * mag).coerceIn(0f, 1f)
                GestureLayerTransform(translationX = tx, translationY = ty, alpha = alpha)
            }

            GestureTransitionStyle.FADE -> {
                val alpha = if (isIncoming) smoothStep(mag) else (1f - smoothStep(mag))
                val drift = if (isIncoming) (1f - mag) * dir * span * 0.04f * intensity
                else -safeP * span * 0.04f * intensity
                val (tx, ty) = translate(drift)
                GestureLayerTransform(translationX = tx, translationY = ty, alpha = alpha)
            }

            GestureTransitionStyle.SCALE -> {
                val maxDrop = (0.16f * intensity).coerceIn(0.05f, 0.28f)
                val scale = if (isIncoming) (1f - maxDrop + maxDrop * mag) else (1f - maxDrop * mag)
                val alpha = if (isIncoming) mag.coerceIn(0f, 1f) else (1f - mag).coerceIn(0f, 1f)
                val drift = if (isIncoming) (1f - mag) * dir * span * 0.08f * intensity
                else -safeP * span * 0.08f * intensity
                val (tx, ty) = translate(drift)
                GestureLayerTransform(
                    translationX = tx,
                    translationY = ty,
                    scaleX = scale,
                    scaleY = scale,
                    alpha = alpha
                )
            }

            GestureTransitionStyle.FLIP_3D -> {
                val maxAngle = (90f * intensity.coerceIn(0.6f, 1.05f) * perspective.coerceIn(0.5f, 1.25f)).coerceAtMost(90f)
                val angle = if (isIncoming) (1f - mag) * dir * maxAngle else -safeP * maxAngle
                val alpha = if (isIncoming) {
                    smoothStep(((mag - 0.44f) / 0.14f).coerceIn(0f, 1f))
                } else {
                    1f - smoothStep(((mag - 0.42f) / 0.14f).coerceIn(0f, 1f))
                }
                val scale = (1f - (sin(mag * PI).toFloat() * 0.085f * depth.coerceAtMost(1.1f))).coerceIn(0.86f, 1f)
                GestureLayerTransform(
                    scaleX = scale,
                    scaleY = scale,
                    alpha = alpha,
                    rotationY = if (axis == GestureTransitionAxis.HORIZONTAL) angle else 0f,
                    rotationX = if (axis == GestureTransitionAxis.VERTICAL) -angle else 0f,
                    cameraDistanceMultiplier = (19f - perspective * 4f).coerceIn(10f, 26f)
                )
            }

            GestureTransitionStyle.PARALLAX -> {
                val pFactor = (0.30f + 0.35f * parallax).coerceIn(0.20f, 0.80f)
                val offset = if (isIncoming) {
                    (1f - mag) * dir * span
                } else {
                    -safeP * span * pFactor
                }
                val (tx, ty) = translate(offset)
                val alpha = if (isIncoming) 1f else (1f - 0.28f * mag).coerceIn(0.45f, 1f)
                val shadow = if (isIncoming) (12f * intensity * sin(mag * PI).toFloat()).coerceAtLeast(0f) else 0f
                GestureLayerTransform(
                    translationX = tx,
                    translationY = ty,
                    alpha = alpha,
                    shadowElevationDp = shadow
                )
            }

            GestureTransitionStyle.DEPTH -> {
                val scaleDrop = (0.14f * depth).coerceIn(0.04f, 0.24f)
                if (isIncoming) {
                    val (tx, ty) = translate((1f - mag) * dir * span * (0.92f))
                    GestureLayerTransform(
                        translationX = tx,
                        translationY = ty,
                        scaleX = 0.96f + 0.04f * mag,
                        scaleY = 0.96f + 0.04f * mag,
                        alpha = (0.65f + 0.35f * mag).coerceIn(0f, 1f),
                        shadowElevationDp = (10f * sin(mag * PI).toFloat()).coerceAtLeast(0f)
                    )
                } else {
                    val (tx, ty) = translate(-safeP * span * 0.16f * depth.coerceAtLeast(0.3f))
                    val s = 1f - scaleDrop * mag
                    GestureLayerTransform(
                        translationX = tx,
                        translationY = ty,
                        scaleX = s,
                        scaleY = s,
                        alpha = (1f - 0.50f * mag).coerceIn(0.25f, 1f)
                    )
                }
            }

            GestureTransitionStyle.ELASTIC -> {
                val stretch = sin(mag * PI).toFloat() * 0.052f * intensity.coerceAtMost(1.25f) * (0.65f + elas * 0.40f)
                val offset = if (isIncoming) {
                    val eased = 1f - (1f - mag).pow(1.45f)
                    (1f - eased) * dir * span
                } else {
                    -safeP * span * 0.85f
                }
                val (tx, ty) = translate(offset)
                val sx = (if (axis == GestureTransitionAxis.HORIZONTAL) 1f + stretch else 1f - stretch * 0.45f).coerceIn(0.90f, 1.08f)
                val sy = (if (axis == GestureTransitionAxis.HORIZONTAL) 1f - stretch * 0.45f else 1f + stretch).coerceIn(0.90f, 1.08f)
                val alpha = if (isIncoming) (0.45f + 0.55f * mag).coerceIn(0f, 1f) else (1f - 0.35f * mag).coerceIn(0f, 1f)
                GestureLayerTransform(
                    translationX = tx,
                    translationY = ty,
                    scaleX = sx,
                    scaleY = sy,
                    alpha = alpha
                )
            }

            GestureTransitionStyle.SPRING -> {
                val curve = easeOutOvershoot(mag, 0.20f * config.springResponsiveness.coerceIn(0.5f, 1.5f))
                val offset = if (isIncoming) (1f - curve) * dir * span else -safeP * span * 0.90f
                val (tx, ty) = translate(offset)
                val subtleLift = sin(mag * PI).toFloat() * 0.03f * intensity
                GestureLayerTransform(
                    translationX = tx,
                    translationY = ty,
                    scaleX = if (isIncoming) 0.97f + 0.03f * mag else 1f - subtleLift,
                    scaleY = if (isIncoming) 0.97f + 0.03f * mag else 1f - subtleLift,
                    alpha = if (isIncoming) (0.5f + 0.5f * mag).coerceIn(0f, 1f) else (1f - 0.4f * mag).coerceIn(0f, 1f)
                )
            }

            GestureTransitionStyle.CUBE -> {
                val maxRot = (64f * intensity.coerceIn(0.6f, 1.15f) * perspective.coerceIn(0.5f, 1.25f)).coerceAtMost(80f)
                val camDist = (20f - perspective * 4f).coerceIn(11f, 26f)
                if (isIncoming) {
                    val (tx, ty) = translate((1f - mag) * dir * span)
                    val rot = (1f - mag) * dir * maxRot
                    val pivot = if (dir > 0f) 0f else 1f
                    GestureLayerTransform(
                        translationX = tx,
                        translationY = ty,
                        rotationY = if (axis == GestureTransitionAxis.HORIZONTAL) rot else 0f,
                        rotationX = if (axis == GestureTransitionAxis.VERTICAL) -rot else 0f,
                        pivotX = if (axis == GestureTransitionAxis.HORIZONTAL) pivot else 0.5f,
                        pivotY = if (axis == GestureTransitionAxis.VERTICAL) pivot else 0.5f,
                        cameraDistanceMultiplier = camDist,
                        alpha = (0.45f + 0.55f * mag).coerceIn(0f, 1f)
                    )
                } else {
                    val (tx, ty) = translate(-safeP * span)
                    val rot = -safeP * maxRot
                    val pivot = if (dir > 0f) 1f else 0f
                    GestureLayerTransform(
                        translationX = tx,
                        translationY = ty,
                        rotationY = if (axis == GestureTransitionAxis.HORIZONTAL) rot else 0f,
                        rotationX = if (axis == GestureTransitionAxis.VERTICAL) -rot else 0f,
                        pivotX = if (axis == GestureTransitionAxis.HORIZONTAL) pivot else 0.5f,
                        pivotY = if (axis == GestureTransitionAxis.VERTICAL) pivot else 0.5f,
                        cameraDistanceMultiplier = camDist,
                        alpha = (1f - 0.45f * mag).coerceIn(0.25f, 1f)
                    )
                }
            }

            GestureTransitionStyle.ZOOM -> {
                val zoomDelta = (0.22f * intensity).coerceIn(0.08f, 0.36f)
                val scale = if (isIncoming) (1f - zoomDelta) + zoomDelta * mag else 1f + zoomDelta * mag
                val alpha = if (isIncoming) smoothStep(mag) else (1f - smoothStep(mag))
                GestureLayerTransform(
                    scaleX = scale,
                    scaleY = scale,
                    alpha = alpha
                )
            }

            GestureTransitionStyle.REVEAL -> {
                if (isIncoming) {
                    val drift = (1f - mag) * dir * span * 0.14f * parallax.coerceAtMost(1.2f)
                    val (tx, ty) = translate(drift)
                    GestureLayerTransform(
                        translationX = tx,
                        translationY = ty,
                        clipRevealFraction = mag.coerceIn(0f, 1f),
                        clipRevealFromEnd = dir > 0f,
                        alpha = (0.85f + 0.15f * mag).coerceIn(0f, 1f)
                    )
                } else {
                    val drift = -safeP * span * 0.12f * parallax.coerceAtMost(1.2f)
                    val (tx, ty) = translate(drift)
                    GestureLayerTransform(
                        translationX = tx,
                        translationY = ty,
                        alpha = (1f - 0.35f * mag).coerceIn(0.4f, 1f)
                    )
                }
            }

            GestureTransitionStyle.MORPH -> {
                val bell = sin(mag * PI).toFloat()
                val scale = if (isIncoming) (0.84f + 0.16f * mag) else (1f - 0.16f * mag)
                val (tx, ty) = translate(
                    if (isIncoming) (1f - mag) * dir * span * 0.22f * intensity
                    else -safeP * span * 0.22f * intensity
                )
                GestureLayerTransform(
                    translationX = tx,
                    translationY = ty,
                    scaleX = scale,
                    scaleY = scale + bell * 0.02f * intensity,
                    alpha = if (isIncoming) smoothStep(mag) else (1f - smoothStep(mag)),
                    cornerRadiusFraction = bell * 0.12f * intensity.coerceAtMost(1.25f)
                )
            }

            GestureTransitionStyle.CARD_STACK -> {
                if (isIncoming) {
                    val (tx, ty) = translate((1f - mag) * dir * span)
                    val liftY = if (axis == GestureTransitionAxis.HORIZONTAL) -sin(mag * PI).toFloat() * 12f * depth.coerceAtMost(1.2f) else ty
                    GestureLayerTransform(
                        translationX = if (axis == GestureTransitionAxis.HORIZONTAL) tx else 0f,
                        translationY = liftY,
                        scaleX = 0.985f + 0.015f * mag,
                        scaleY = 0.985f + 0.015f * mag,
                        shadowElevationDp = (12f * sin(mag * PI).toFloat()).coerceAtLeast(0f),
                        cornerRadiusFraction = (1f - mag) * 0.055f
                    )
                } else {
                    val scale = (1f - 0.075f * mag * depth.coerceAtLeast(0.4f)).coerceIn(0.86f, 1f)
                    val (tx, ty) = translate(-safeP * span * 0.09f)
                    GestureLayerTransform(
                        translationX = tx,
                        translationY = ty,
                        scaleX = scale,
                        scaleY = scale,
                        alpha = (1f - 0.42f * mag).coerceIn(0.35f, 1f),
                        cornerRadiusFraction = mag * 0.055f
                    )
                }
            }

            GestureTransitionStyle.BLUR -> {
                val maxBlur = (14f * blurAmt * intensity).coerceIn(0f, 20f)
                val blur = if (isIncoming) (1f - mag) * maxBlur else mag * maxBlur
                val (tx, ty) = translate(
                    if (isIncoming) (1f - mag) * dir * span * 0.22f * intensity
                    else -safeP * span * 0.22f * intensity
                )
                val scale = if (isIncoming) 0.96f + 0.04f * mag else 1f - 0.04f * mag
                GestureLayerTransform(
                    translationX = tx,
                    translationY = ty,
                    scaleX = scale,
                    scaleY = scale,
                    alpha = if (isIncoming) smoothStep(mag) else (1f - smoothStep(mag)),
                    blurRadiusDp = blur
                )
            }

            GestureTransitionStyle.CIRCULAR_REVEAL -> {
                if (isIncoming) {
                    GestureLayerTransform(
                        circularRevealFraction = mag.coerceIn(0f, 1f),
                        originX = safeOx,
                        originY = safeOy,
                        scaleX = 0.94f + 0.06f * mag,
                        scaleY = 0.94f + 0.06f * mag,
                        alpha = (0.85f + 0.15f * mag).coerceIn(0f, 1f)
                    )
                } else {
                    GestureLayerTransform(
                        scaleX = 1f - 0.04f * mag * depth.coerceAtLeast(0.3f),
                        scaleY = 1f - 0.04f * mag * depth.coerceAtLeast(0.3f),
                        alpha = (1f - 0.25f * mag).coerceIn(0.5f, 1f)
                    )
                }
            }

            GestureTransitionStyle.LIQUID_SWIPE -> {
                val bell = sin(mag * PI).toFloat()
                if (isIncoming) {
                    val drift = (1f - mag) * dir * span * 0.08f * intensity
                    val (tx, ty) = translate(drift)
                    GestureLayerTransform(
                        translationX = tx,
                        translationY = ty,
                        liquidRevealFraction = mag.coerceIn(0f, 1f),
                        liquidFromEnd = dir > 0f,
                        liquidWaveAmplitude = bell * (0.14f + 0.06f * elas) * intensity.coerceAtMost(1.25f),
                        originX = safeOx,
                        originY = safeOy,
                        scaleX = 0.97f + 0.03f * mag,
                        scaleY = 0.97f + 0.03f * mag,
                        alpha = (0.90f + 0.10f * mag).coerceIn(0f, 1f)
                    )
                } else {
                    val (tx, ty) = translate(-safeP * span * 0.12f * parallax.coerceAtLeast(0.3f))
                    val s = (1f - 0.05f * mag * depth).coerceIn(0.88f, 1f)
                    GestureLayerTransform(
                        translationX = tx,
                        translationY = ty,
                        scaleX = s,
                        scaleY = s,
                        alpha = (1f - 0.28f * mag).coerceIn(0.45f, 1f)
                    )
                }
            }

            GestureTransitionStyle.GLASS_MORPH -> {
                val bell = sin(mag * PI).toFloat()
                val maxBlur = (10f * blurAmt * intensity).coerceIn(0f, 14f)
                if (isIncoming) {
                    val (tx, ty) = translate((1f - mag) * dir * span * 0.18f * intensity)
                    val s = (0.92f + 0.08f * mag).coerceIn(0.85f, 1f)
                    GestureLayerTransform(
                        translationX = tx,
                        translationY = ty,
                        scaleX = s,
                        scaleY = s,
                        alpha = smoothStep(mag),
                        blurRadiusDp = (1f - mag) * maxBlur,
                        cornerRadiusFraction = bell * 0.06f,
                        glassFrostAlpha = bell * 0.22f * intensity.coerceAtMost(1.2f)
                    )
                } else {
                    val (tx, ty) = translate(-safeP * span * 0.10f * depth.coerceAtLeast(0.3f))
                    val s = (1f - 0.09f * mag * depth).coerceIn(0.86f, 1f)
                    GestureLayerTransform(
                        translationX = tx,
                        translationY = ty,
                        scaleX = s,
                        scaleY = s,
                        alpha = (1f - 0.45f * mag).coerceIn(0.35f, 1f),
                        blurRadiusDp = mag * maxBlur * 0.7f,
                        cornerRadiusFraction = mag * 0.045f,
                        glassFrostAlpha = mag * 0.18f
                    )
                }
            }

            GestureTransitionStyle.PERSPECTIVE_TILT -> {
                val bell = sin(mag * PI).toFloat()
                val maxTilt = (18f * perspective * intensity).coerceIn(6f, 28f)
                val originTiltX = ((safeOy - 0.5f) * 2f) * maxTilt * 0.45f * bell
                val originTiltY = ((safeOx - 0.5f) * 2f) * maxTilt * 0.45f * bell
                if (isIncoming) {
                    val (tx, ty) = translate((1f - mag) * dir * span * 0.92f)
                    val rotY = if (axis == GestureTransitionAxis.HORIZONTAL) (1f - mag) * dir * maxTilt + originTiltY else originTiltY
                    val rotX = if (axis == GestureTransitionAxis.VERTICAL) -(1f - mag) * dir * maxTilt + originTiltX else originTiltX
                    GestureLayerTransform(
                        translationX = tx,
                        translationY = ty,
                        scaleX = 0.95f + 0.05f * mag,
                        scaleY = 0.95f + 0.05f * mag,
                        rotationX = rotX.coerceIn(-32f, 32f),
                        rotationY = rotY.coerceIn(-32f, 32f),
                        cameraDistanceMultiplier = (18f - perspective * 4f).coerceIn(10f, 24f),
                        alpha = (0.55f + 0.45f * mag).coerceIn(0f, 1f),
                        shadowElevationDp = bell * 10f
                    )
                } else {
                    val (tx, ty) = translate(-safeP * span * 0.45f)
                    val rotY = if (axis == GestureTransitionAxis.HORIZONTAL) -safeP * maxTilt * 0.85f + originTiltY else originTiltY
                    val rotX = if (axis == GestureTransitionAxis.VERTICAL) safeP * maxTilt * 0.85f + originTiltX else originTiltX
                    GestureLayerTransform(
                        translationX = tx,
                        translationY = ty,
                        scaleX = (1f - 0.07f * mag * depth).coerceIn(0.86f, 1f),
                        scaleY = (1f - 0.07f * mag * depth).coerceIn(0.86f, 1f),
                        rotationX = rotX.coerceIn(-32f, 32f),
                        rotationY = rotY.coerceIn(-32f, 32f),
                        cameraDistanceMultiplier = (18f - perspective * 4f).coerceIn(10f, 24f),
                        alpha = (1f - 0.42f * mag).coerceIn(0.35f, 1f)
                    )
                }
            }

            GestureTransitionStyle.RIBBON -> {
                val bell = sin(mag * PI).toFloat()
                val bendAngle = (16f * perspective * intensity).coerceIn(5f, 26f)
                val bowShift = bell * 0.055f * span * dir * (0.6f + elas * 0.4f)
                if (isIncoming) {
                    val (tx, ty) = translate((1f - mag) * dir * span * 0.88f)
                    GestureLayerTransform(
                        translationX = tx,
                        translationY = if (axis == GestureTransitionAxis.HORIZONTAL) bowShift * 0.14f else ty,
                        scaleX = (1f - bell * 0.06f * intensity).coerceIn(0.88f, 1.02f),
                        scaleY = (0.94f + 0.06f * mag + bell * 0.03f * elas).coerceIn(0.88f, 1.05f),
                        rotationY = if (axis == GestureTransitionAxis.HORIZONTAL) (1f - mag) * dir * bendAngle else 0f,
                        rotationX = if (axis == GestureTransitionAxis.VERTICAL) -(1f - mag) * dir * bendAngle else ((safeOy - 0.5f) * 8f * bell),
                        pivotX = if (dir > 0f) 0f else 1f,
                        cameraDistanceMultiplier = 14f,
                        alpha = (0.50f + 0.50f * mag).coerceIn(0f, 1f),
                        cornerRadiusFraction = bell * 0.075f
                    )
                } else {
                    val (tx, ty) = translate(-safeP * span * 0.72f)
                    GestureLayerTransform(
                        translationX = tx,
                        translationY = if (axis == GestureTransitionAxis.HORIZONTAL) -bowShift * 0.12f else ty,
                        scaleX = (1f - bell * 0.07f).coerceIn(0.86f, 1f),
                        scaleY = (1f - mag * 0.05f).coerceIn(0.88f, 1f),
                        rotationY = if (axis == GestureTransitionAxis.HORIZONTAL) -safeP * bendAngle else 0f,
                        rotationX = if (axis == GestureTransitionAxis.VERTICAL) safeP * bendAngle else ((0.5f - safeOy) * 8f * bell),
                        pivotX = if (dir > 0f) 1f else 0f,
                        cameraDistanceMultiplier = 14f,
                        alpha = (1f - 0.45f * mag).coerceIn(0.30f, 1f),
                        cornerRadiusFraction = bell * 0.075f
                    )
                }
            }

            GestureTransitionStyle.MAGNETIC_SNAP -> {
                // Subtle magnetic pull toward 0.0 / 0.5 / 1.0 detents while staying continuously coupled to finger
                val pull = 0.06f * elas.coerceIn(0.2f, 1.4f)
                val shapedMag = (mag - sin(mag * 2f * PI).toFloat() * pull).coerceIn(0f, 1f)
                val shapedSigned = shapedMag * dir
                if (isIncoming) {
                    val (tx, ty) = translate((1f - shapedMag) * dir * span * 0.96f)
                    val s = (0.95f + 0.05f * shapedMag).coerceIn(0.90f, 1.02f)
                    GestureLayerTransform(
                        translationX = tx,
                        translationY = ty,
                        scaleX = s,
                        scaleY = s,
                        alpha = (0.50f + 0.50f * shapedMag).coerceIn(0f, 1f),
                        shadowElevationDp = sin(shapedMag * PI).toFloat() * 8f
                    )
                } else {
                    val (tx, ty) = translate(-shapedSigned * span * 0.80f)
                    val s = (1f - 0.06f * shapedMag * depth.coerceAtLeast(0.3f)).coerceIn(0.88f, 1f)
                    GestureLayerTransform(
                        translationX = tx,
                        translationY = ty,
                        scaleX = s,
                        scaleY = s,
                        alpha = (1f - 0.38f * shapedMag).coerceIn(0.40f, 1f)
                    )
                }
            }
        }
    }

    /**
     * Soft damped response for mini-player real-time drag visual polish.
     */
    fun computeMiniPlayerTransform(
        style: GestureTransitionStyle,
        liveDragX: Float,
        liveDragY: Float,
        maxHorizontalPx: Float,
        maxVerticalPx: Float,
        config: GestureTransitionConfig
    ): GestureLayerTransform {
        val normX = (liveDragX / maxHorizontalPx.coerceAtLeast(1f)).coerceIn(-1f, 1f)
        val normY = (liveDragY / maxVerticalPx.coerceAtLeast(1f)).coerceIn(-1f, 1f)
        val mag = maxOf(abs(normX), abs(normY))
        val intensity = config.transitionIntensity.coerceIn(0.2f, 1.5f)
        val depth = config.depthIntensity.coerceIn(0f, 1.5f)
        val blurAmt = config.blurIntensity.coerceIn(0f, 1.0f)

        val baseDownFrac = normY.coerceIn(0f, 1f)
        val baseUpFrac = (-normY).coerceIn(0f, 1f)
        val baseScale = (1f + baseUpFrac * 0.025f - baseDownFrac * 0.05f).coerceIn(0.90f, 1.05f)
        val baseAlpha = (1f - baseDownFrac * 0.30f).coerceIn(0.65f, 1f)

        return when (style) {
            GestureTransitionStyle.FLIP_3D,
            GestureTransitionStyle.CUBE -> GestureLayerTransform(
                translationX = liveDragX * 0.65f,
                translationY = liveDragY,
                rotationY = normX * 14f * intensity,
                rotationX = -normY * 10f * intensity,
                scaleX = baseScale,
                scaleY = baseScale,
                alpha = baseAlpha,
                cameraDistanceMultiplier = 14f
            )
            GestureTransitionStyle.ELASTIC,
            GestureTransitionStyle.SPRING -> GestureLayerTransform(
                translationX = liveDragX,
                translationY = liveDragY,
                scaleX = baseScale + abs(normX) * 0.04f * intensity,
                scaleY = baseScale - abs(normX) * 0.025f * intensity,
                alpha = baseAlpha
            )
            GestureTransitionStyle.ZOOM,
            GestureTransitionStyle.SCALE -> GestureLayerTransform(
                translationX = liveDragX * 0.72f,
                translationY = liveDragY,
                scaleX = (baseScale - abs(normX) * 0.06f * intensity).coerceIn(0.86f, 1.06f),
                scaleY = (baseScale - abs(normX) * 0.06f * intensity).coerceIn(0.86f, 1.06f),
                alpha = (baseAlpha - abs(normX) * 0.14f).coerceIn(0.6f, 1f)
            )
            GestureTransitionStyle.BLUR -> GestureLayerTransform(
                translationX = liveDragX,
                translationY = liveDragY,
                scaleX = baseScale,
                scaleY = baseScale,
                alpha = (baseAlpha - mag * 0.16f).coerceIn(0.6f, 1f),
                blurRadiusDp = (mag * 8f * blurAmt).coerceIn(0f, 10f)
            )
            GestureTransitionStyle.DEPTH,
            GestureTransitionStyle.CARD_STACK -> GestureLayerTransform(
                translationX = liveDragX,
                translationY = liveDragY - abs(normX) * 8f * depth,
                scaleX = (baseScale - mag * 0.045f * depth).coerceIn(0.88f, 1.05f),
                scaleY = (baseScale - mag * 0.045f * depth).coerceIn(0.88f, 1.05f),
                alpha = (baseAlpha - abs(normX) * 0.10f).coerceIn(0.65f, 1f),
                shadowElevationDp = mag * 8f * depth
            )
            GestureTransitionStyle.FADE -> GestureLayerTransform(
                translationX = liveDragX * 0.45f,
                translationY = liveDragY * 0.7f,
                scaleX = baseScale,
                scaleY = baseScale,
                alpha = (baseAlpha - abs(normX) * 0.34f).coerceIn(0.45f, 1f)
            )
            GestureTransitionStyle.MORPH,
            GestureTransitionStyle.LIQUID_SWIPE -> GestureLayerTransform(
                translationX = liveDragX,
                translationY = liveDragY,
                scaleX = (baseScale - mag * 0.05f * intensity).coerceIn(0.88f, 1.05f),
                scaleY = (baseScale + abs(normX) * 0.03f * intensity).coerceIn(0.88f, 1.06f),
                alpha = baseAlpha,
                cornerRadiusFraction = mag * 0.08f * intensity
            )
            GestureTransitionStyle.GLASS_MORPH -> GestureLayerTransform(
                translationX = liveDragX,
                translationY = liveDragY,
                scaleX = (baseScale - mag * 0.035f).coerceIn(0.90f, 1.04f),
                scaleY = (baseScale - mag * 0.035f).coerceIn(0.90f, 1.04f),
                alpha = (baseAlpha - mag * 0.14f).coerceIn(0.60f, 1f),
                blurRadiusDp = (mag * 6f * blurAmt).coerceIn(0f, 8f),
                glassFrostAlpha = mag * 0.18f
            )
            GestureTransitionStyle.PERSPECTIVE_TILT,
            GestureTransitionStyle.RIBBON -> GestureLayerTransform(
                translationX = liveDragX * 0.82f,
                translationY = liveDragY,
                rotationY = normX * 12f * config.perspectiveIntensity.coerceIn(0.4f, 1.4f),
                rotationX = -normY * 9f * config.perspectiveIntensity.coerceIn(0.4f, 1.4f),
                scaleX = (baseScale - mag * 0.03f).coerceIn(0.90f, 1.04f),
                scaleY = baseScale,
                alpha = baseAlpha,
                cameraDistanceMultiplier = 15f
            )
            GestureTransitionStyle.MAGNETIC_SNAP -> {
                val pulledX = applyElasticResistance(liveDragX, maxHorizontalPx * 1.15f, config.elasticity)
                val pulledY = applyElasticResistance(liveDragY, maxVerticalPx * 1.15f, config.elasticity)
                GestureLayerTransform(
                    translationX = pulledX,
                    translationY = pulledY,
                    scaleX = (baseScale - mag * 0.025f).coerceIn(0.92f, 1.04f),
                    scaleY = (baseScale - mag * 0.025f).coerceIn(0.92f, 1.04f),
                    alpha = baseAlpha
                )
            }
            else -> GestureLayerTransform(
                translationX = liveDragX,
                translationY = liveDragY,
                scaleX = baseScale,
                scaleY = baseScale,
                alpha = baseAlpha
            )
        }
    }

    private fun smoothStep(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    private fun easeOutOvershoot(t: Float, tension: Float): Float {
        val x = t.coerceIn(0f, 1f) - 1f
        return (x * x * ((tension + 1f) * x + tension) + 1f).coerceIn(0f, 1.08f)
    }

    /**
     * Convenience helper for checking whether two styles produce visibly distinct transforms
     * at mid-gesture (used by tests & diagnostics).
     */
    fun progressAngleDegrees(progress: Float): Float =
        (progress.coerceIn(-1f, 1f) * 90f)

    fun smoothWave(progress: Float): Float =
        abs(cos((1f - abs(progress).coerceIn(0f, 1f)) * (PI / 2.0)).toFloat())
}
