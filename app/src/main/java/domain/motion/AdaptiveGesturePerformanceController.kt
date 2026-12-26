package domain.motion

import androidx.compose.runtime.Immutable
import kotlin.math.abs

/**
 * Three-level adaptive visual complexity hierarchy ensuring 100% real-time finger tracking
 * on every supported device (Android 8.0 / API 26 through Android 16+), while scaling visual
 * rendering cost smoothly to observed GPU/frame performance.
 */
enum class GestureEffectTier(val rank: Int, val label: String) {
    /**
     * Level 1: Universal lightweight effects (translate, fade, scale, elastic, parallax, zoom, spring, magnetic snap).
     * Guaranteed smooth on Android 8.0+ and low-RAM devices.
     */
    LEVEL_1_UNIVERSAL(rank = 1, label = "Level 1 • Universal"),

    /**
     * Level 2: Enhanced effects (3D card rotation, cube, perspective tilt, card stack, depth, circular reveal, morph, reveal).
     * Enabled when rendering performance supports smooth frame pacing.
     */
    LEVEL_2_ENHANCED(rank = 2, label = "Level 2 • Enhanced"),

    /**
     * Level 3: Advanced effects (liquid swipe, ribbon deformation, glass morph, blur).
     * Enabled only when hardware and live frame pacing sustain smooth rendering.
     */
    LEVEL_3_ADVANCED(rank = 3, label = "Level 3 • Advanced");

    fun atMost(ceiling: GestureEffectTier): GestureEffectTier =
        if (this.rank <= ceiling.rank) this else ceiling

    companion object {
        fun fromRank(rank: Int): GestureEffectTier = when {
            rank >= 3 -> LEVEL_3_ADVANCED
            rank == 2 -> LEVEL_2_ENHANCED
            else -> LEVEL_1_UNIVERSAL
        }
    }
}

/**
 * Immutable snapshot published by [AdaptiveGesturePerformanceController] to rendering layers.
 * Finger tracking responsiveness is NEVER throttled — only optional visual cost adapts.
 */
@Immutable
data class AdaptiveGesturePerformanceState(
    val maxAllowedTier: GestureEffectTier = GestureEffectTier.LEVEL_3_ADVANCED,
    val recentAverageFrameMs: Float = 16.6f,
    val recentJankRatio: Float = 0f,
    val blurBudgetScale: Float = 1f,
    val shouldSimplifyPerspective: Boolean = false,
    val shouldReduceLayers: Boolean = false,
    val targetFrameBudgetMs: Float = 16.67f,
    val isDegraded: Boolean = false
) {
    companion object {
        val DEFAULT = AdaptiveGesturePerformanceState()

        fun baselineForDevice(
            sdkInt: Int,
            isLowRamDevice: Boolean,
            isPowerSaveMode: Boolean,
            thermalTier: ThermalThrottleTier,
            allowRealTimeBlur: Boolean,
            displayRefreshRateHz: Float
        ): AdaptiveGesturePerformanceState {
            val budgetMs = (1000f / displayRefreshRateHz.takeIf { it.isFinite() }?.coerceIn(30f, 240f)!!).coerceIn(4f, 34f)
            val ceiling = when {
                isLowRamDevice || isPowerSaveMode || thermalTier == ThermalThrottleTier.SEVERE ->
                    GestureEffectTier.LEVEL_1_UNIVERSAL
                thermalTier == ThermalThrottleTier.MODERATE ->
                    GestureEffectTier.LEVEL_2_ENHANCED
                sdkInt < 28 -> // Android 8.0 / 8.1: start safely at Enhanced (no blur), adapt down immediately if frames slip
                    GestureEffectTier.LEVEL_2_ENHANCED
                sdkInt < 31 -> // Android 9–11: full 3D/liquid/ribbon capable when frames stay smooth, zero API-31 RenderEffect blur
                    GestureEffectTier.LEVEL_3_ADVANCED
                else ->
                    GestureEffectTier.LEVEL_3_ADVANCED
            }
            val blurScale = when {
                !allowRealTimeBlur || sdkInt < 31 -> 0f
                ceiling == GestureEffectTier.LEVEL_1_UNIVERSAL -> 0f
                ceiling == GestureEffectTier.LEVEL_2_ENHANCED -> 0.35f
                else -> 1f
            }
            return AdaptiveGesturePerformanceState(
                maxAllowedTier = ceiling,
                recentAverageFrameMs = budgetMs,
                recentJankRatio = 0f,
                blurBudgetScale = blurScale,
                shouldSimplifyPerspective = ceiling == GestureEffectTier.LEVEL_1_UNIVERSAL || isLowRamDevice,
                shouldReduceLayers = ceiling == GestureEffectTier.LEVEL_1_UNIVERSAL || isPowerSaveMode,
                targetFrameBudgetMs = budgetMs,
                isDegraded = false
            )
        }
    }
}

/**
 * Lightweight, allocation-free adaptive frame-pacing controller.
 *
 * Observes actual frame intervals (via [recordFrameDeltaMs]) ONLY during active gestures and
 * transitions, using a fixed primitive ring buffer of 24 samples — zero per-frame allocations,
 * zero background threads, and zero device-model blacklists.
 *
 * Guarantees:
 * - Downgrades visual tier (`LEVEL_3 -> LEVEL_2 -> LEVEL_1`) quickly under sustained jank
 * - Recovers upward cautiously with hysteresis to avoid tier oscillation
 * - Always preserves 1:1 finger tracking responsiveness and spring settling
 */
class AdaptiveGesturePerformanceController(
    private val windowSize: Int = 24
) {
    private val frameSamplesMs = FloatArray(windowSize.coerceIn(8, 60))
    private var sampleCount = 0
    private var writeIndex = 0
    private var consecutiveJankFrames = 0
    private var consecutiveSmoothFrames = 0
    private var severeStallCount = 0

    private var baseline: AdaptiveGesturePerformanceState = AdaptiveGesturePerformanceState.DEFAULT
    private var currentTier: GestureEffectTier = GestureEffectTier.LEVEL_3_ADVANCED

    @Volatile
    var currentState: AdaptiveGesturePerformanceState = AdaptiveGesturePerformanceState.DEFAULT
        private set

    fun updateBaseline(nextBaseline: AdaptiveGesturePerformanceState) {
        val baselineChanged = nextBaseline.maxAllowedTier != baseline.maxAllowedTier ||
            abs(nextBaseline.targetFrameBudgetMs - baseline.targetFrameBudgetMs) > 0.5f ||
            nextBaseline.blurBudgetScale != baseline.blurBudgetScale ||
            nextBaseline.shouldSimplifyPerspective != baseline.shouldSimplifyPerspective ||
            nextBaseline.shouldReduceLayers != baseline.shouldReduceLayers

        baseline = nextBaseline
        if (currentTier.rank > baseline.maxAllowedTier.rank) {
            currentTier = baseline.maxAllowedTier
            consecutiveSmoothFrames = 0
        } else if (baselineChanged && !currentState.isDegraded) {
            currentTier = baseline.maxAllowedTier
        }
        publishState()
    }

    /**
     * Records a single measured Choreographer / drag frame interval in milliseconds.
     * Outliers above 250ms (e.g., app backgrounded or debugger pause) are ignored so a single
     * lifecycle pause never permanently degrades visual quality.
     */
    fun recordFrameDeltaMs(frameDeltaMs: Float): AdaptiveGesturePerformanceState {
        if (!frameDeltaMs.isFinite() || frameDeltaMs <= 0f || frameDeltaMs > 250f) {
            return currentState
        }
        val budget = baseline.targetFrameBudgetMs.coerceIn(4f, 34f)
        // Small grace factor accounts for normal scheduler jitter (e.g. 19ms on a 60Hz 16.67ms display)
        val jankThreshold = budget * 1.32f
        val severeThreshold = budget * 2.55f

        frameSamplesMs[writeIndex] = frameDeltaMs
        writeIndex = (writeIndex + 1) % frameSamplesMs.size
        if (sampleCount < frameSamplesMs.size) sampleCount++

        when {
            frameDeltaMs >= severeThreshold -> {
                severeStallCount++
                consecutiveJankFrames++
                consecutiveSmoothFrames = 0
            }
            frameDeltaMs >= jankThreshold -> {
                consecutiveJankFrames++
                consecutiveSmoothFrames = 0
            }
            else -> {
                consecutiveSmoothFrames++
                if (consecutiveJankFrames > 0) consecutiveJankFrames--
                if (severeStallCount > 0 && consecutiveSmoothFrames >= 4) severeStallCount--
            }
        }

        val jankRatio = computeJankRatio(jankThreshold)

        // Downgrade quickly if live frames slip
        val shouldDowngrade = currentTier != GestureEffectTier.LEVEL_1_UNIVERSAL && (
            severeStallCount >= 2 ||
                consecutiveJankFrames >= 4 ||
                (sampleCount >= 8 && jankRatio >= 0.38f)
            )
        if (shouldDowngrade) {
            currentTier = GestureEffectTier.fromRank(currentTier.rank - 1)
            consecutiveJankFrames = 0
            severeStallCount = 0
            consecutiveSmoothFrames = 0
            publishState()
            return currentState
        }

        // Recover gradually after sustained smooth frames (hysteresis)
        val canUpgrade = currentTier.rank < baseline.maxAllowedTier.rank &&
            consecutiveSmoothFrames >= 18 &&
            sampleCount >= 12 &&
            jankRatio <= 0.08f
        if (canUpgrade) {
            currentTier = GestureEffectTier.fromRank(currentTier.rank + 1)
            consecutiveSmoothFrames = 0
            publishState()
            return currentState
        }

        // Periodically refresh telemetry metrics without churning state every smooth frame
        if (writeIndex % 6 == 0) {
            publishState()
        }
        return currentState
    }

    /**
     * Resets transient jank counters (e.g., on `ON_RESUME` after long idle or user settings reset).
     */
    fun resetMeasurements() {
        sampleCount = 0
        writeIndex = 0
        consecutiveJankFrames = 0
        consecutiveSmoothFrames = 0
        severeStallCount = 0
        currentTier = baseline.maxAllowedTier
        publishState()
    }

    private fun computeJankRatio(jankThresholdMs: Float): Float {
        if (sampleCount == 0) return 0f
        var janky = 0
        for (i in 0 until sampleCount) {
            if (frameSamplesMs[i] >= jankThresholdMs) janky++
        }
        return janky.toFloat() / sampleCount.toFloat()
    }

    private fun computeAverageFrameMs(): Float {
        if (sampleCount == 0) return baseline.targetFrameBudgetMs
        var sum = 0f
        for (i in 0 until sampleCount) {
            sum += frameSamplesMs[i]
        }
        return sum / sampleCount.toFloat()
    }

    private fun publishState() {
        val effectiveTier = currentTier.atMost(baseline.maxAllowedTier)
        val degraded = effectiveTier.rank < baseline.maxAllowedTier.rank
        val jankThreshold = baseline.targetFrameBudgetMs.coerceIn(4f, 34f) * 1.32f
        val blurScale = when (effectiveTier) {
            GestureEffectTier.LEVEL_1_UNIVERSAL -> 0f
            GestureEffectTier.LEVEL_2_ENHANCED -> (baseline.blurBudgetScale * 0.4f).coerceIn(0f, 0.45f)
            GestureEffectTier.LEVEL_3_ADVANCED -> baseline.blurBudgetScale
        }
        currentState = AdaptiveGesturePerformanceState(
            maxAllowedTier = effectiveTier,
            recentAverageFrameMs = computeAverageFrameMs(),
            recentJankRatio = computeJankRatio(jankThreshold),
            blurBudgetScale = blurScale,
            shouldSimplifyPerspective = baseline.shouldSimplifyPerspective || effectiveTier == GestureEffectTier.LEVEL_1_UNIVERSAL,
            shouldReduceLayers = baseline.shouldReduceLayers || effectiveTier == GestureEffectTier.LEVEL_1_UNIVERSAL,
            targetFrameBudgetMs = baseline.targetFrameBudgetMs,
            isDegraded = degraded
        )
    }
}
