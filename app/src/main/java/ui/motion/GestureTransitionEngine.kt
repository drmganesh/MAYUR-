package ui.motion

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import android.view.Choreographer
import domain.motion.AdaptiveGesturePerformanceController
import domain.motion.AdaptiveGesturePerformanceState
import domain.motion.EffectiveMotionState
import domain.motion.GestureEffectTier
import domain.motion.GestureLayerTransform
import domain.motion.GestureTransitionAxis
import domain.motion.GestureTransitionCategory
import domain.motion.GestureTransitionConfig
import domain.motion.GestureTransitionMath
import domain.motion.GestureTransitionPhase
import domain.motion.GestureTransitionRuntimeState
import domain.motion.GestureTransitionStateMachine
import domain.motion.GestureTransitionStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

val LocalGestureTransitionConfig = compositionLocalOf { GestureTransitionConfig.DEFAULT }

val LocalAdaptiveGestureController = compositionLocalOf<AdaptiveGesturePerformanceController?> { null }

val LocalAdaptiveGestureState = compositionLocalOf { AdaptiveGesturePerformanceState.DEFAULT }

/**
 * Remembers and keeps synchronized the app-wide [AdaptiveGesturePerformanceController]
 * and its immutable snapshot, adapting visual complexity to real hardware & frame pacing
 * across Android 8.0 (API 26) through Android 16+.
 */
@Composable
fun rememberAdaptiveGesturePerformanceController(
    motionState: EffectiveMotionState
): Pair<AdaptiveGesturePerformanceController, AdaptiveGesturePerformanceState> {
    val controller = remember { AdaptiveGesturePerformanceController() }
    var state by remember { mutableStateOf(controller.currentState) }
    val lifecycleOwner = LocalLifecycleOwner.current

    val baseline = remember(
        motionState.isLowRamDevice,
        motionState.isPowerSaveMode,
        motionState.thermalTier,
        motionState.allowRealTimeBlur,
        motionState.displayRefreshRateHz
    ) {
        AdaptiveGesturePerformanceState.baselineForDevice(
            sdkInt = Build.VERSION.SDK_INT,
            isLowRamDevice = motionState.isLowRamDevice,
            isPowerSaveMode = motionState.isPowerSaveMode,
            thermalTier = motionState.thermalTier,
            allowRealTimeBlur = motionState.allowRealTimeBlur,
            displayRefreshRateHz = motionState.displayRefreshRateHz
        )
    }

    LaunchedEffect(baseline) {
        controller.updateBaseline(baseline)
        state = controller.currentState
    }

    DisposableEffect(lifecycleOwner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                state = controller.currentState
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    return controller to state
}

/**
 * Attaches a zero-overhead [Choreographer.FrameCallback] ONLY while [isActive] is true so
 * idle screens burn 0% CPU and zero wakeups. Feeds actual frame deltas directly into
 * [controller] for adaptive tier pacing on Android 8–16.
 */
@Composable
fun MonitorGestureFramePacing(
    isActive: Boolean,
    controller: AdaptiveGesturePerformanceController?,
    onStateUpdated: ((AdaptiveGesturePerformanceState) -> Unit)? = null
) {
    val latestOnUpdated by rememberUpdatedState(onStateUpdated)
    DisposableEffect(isActive, controller) {
        if (!isActive || controller == null) {
            return@DisposableEffect onDispose {}
        }
        val choreographer = runCatching { Choreographer.getInstance() }.getOrNull()
            ?: return@DisposableEffect onDispose {}
        var lastFrameNanos = 0L
        var lastTier = controller.currentState.maxAllowedTier
        val callback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (lastFrameNanos > 0L) {
                    val deltaMs = (frameTimeNanos - lastFrameNanos) / 1_000_000f
                    val next = controller.recordFrameDeltaMs(deltaMs)
                    if (next.maxAllowedTier != lastTier) {
                        lastTier = next.maxAllowedTier
                        latestOnUpdated?.invoke(next)
                    }
                }
                lastFrameNanos = frameTimeNanos
                choreographer.postFrameCallback(this)
            }
        }
        choreographer.postFrameCallback(callback)
        onDispose {
            choreographer.removeFrameCallback(callback)
        }
    }
}

/**
 * Lightweight, lambda-free [Shape] for directional wipe reveals.
 * Emits [Outline.Rectangle] directly with zero [Path] allocations per frame.
 */
@Immutable
private data class DirectionalRevealShape(
    val fraction: Float,
    val fromEnd: Boolean,
    val axis: GestureTransitionAxis
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val frac = fraction.coerceIn(0f, 1f)
        return if (axis == GestureTransitionAxis.HORIZONTAL) {
            val left = if (fromEnd) size.width * (1f - frac) else 0f
            val right = if (fromEnd) size.width else size.width * frac
            Outline.Rectangle(Rect(left, 0f, right.coerceAtLeast(left), size.height))
        } else {
            val top = if (fromEnd) size.height * (1f - frac) else 0f
            val bottom = if (fromEnd) size.height else size.height * frac
            Outline.Rectangle(Rect(0f, top, size.width, bottom.coerceAtLeast(top)))
        }
    }
}

/**
 * Lightweight [Shape] for morph & card-stack corner rounding.
 * Emits [Outline.Rounded] directly without allocating `RoundedCornerShape` + `CornerSize` objects.
 */
@Immutable
private data class FractionRoundedRectShape(
    val radiusFraction: Float
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val minSide = min(size.width, size.height).coerceAtLeast(1f)
        val r = (minSide * radiusFraction.coerceIn(0f, 0.25f)).coerceAtLeast(0f)
        return Outline.Rounded(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r, r)))
    }
}

/**
 * Lightweight [Shape] for touch-origin radial circular reveals.
 */
@Immutable
private data class CircularRevealShape(
    val originX: Float,
    val originY: Float,
    val fraction: Float,
    val reusablePath: Path? = null
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val ox = originX.coerceIn(0f, 1f)
        val oy = originY.coerceIn(0f, 1f)
        val frac = fraction.coerceIn(0f, 1f)
        val cx = size.width * ox
        val cy = size.height * oy
        val maxDx = max(cx, size.width - cx)
        val maxDy = max(cy, size.height - cy)
        val maxRadius = hypot(maxDx, maxDy).coerceAtLeast(1f)
        val radius = maxRadius * frac
        val path = (reusablePath ?: Path()).apply {
            rewind()
            addOval(Rect(cx - radius, cy - radius, cx + radius, cy + radius))
        }
        return Outline.Generic(path)
    }
}

/**
 * Smooth organic curved liquid-swipe clip [Shape] with zero external dependencies.
 * The leading edge tracks drag [fraction] directly and bows around the finger's [originY]/[originX].
 * Reuses [reusablePath] when supplied to eliminate per-frame Skia path allocations on Android 8–11.
 */
@Immutable
private data class LiquidSwipeShape(
    val fraction: Float,
    val fromEnd: Boolean,
    val waveAmplitude: Float,
    val originX: Float,
    val originY: Float,
    val axis: GestureTransitionAxis,
    val reusablePath: Path? = null
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val frac = fraction.coerceIn(0f, 1f)
        val w = size.width
        val h = size.height
        val path = reusablePath ?: Path()
        path.rewind()
        if (axis == GestureTransitionAxis.HORIZONTAL) {
            val edgeX = if (fromEnd) w * (1f - frac) else w * frac
            val waveSign = if (fromEnd) -1f else 1f
            val bulge = w * waveAmplitude.coerceIn(0f, 0.24f) * waveSign
            val crestY = (originY.coerceIn(0.18f, 0.82f)) * h
            val startX = if (fromEnd) w else 0f
            path.moveTo(startX, 0f)
            path.lineTo(edgeX, 0f)
            path.cubicTo(
                edgeX + bulge * 0.15f, crestY * 0.45f,
                edgeX + bulge, crestY * 0.72f,
                edgeX + bulge, crestY
            )
            path.cubicTo(
                edgeX + bulge, crestY + (h - crestY) * 0.28f,
                edgeX + bulge * 0.15f, crestY + (h - crestY) * 0.55f,
                edgeX, h
            )
            path.lineTo(startX, h)
            path.close()
        } else {
            val edgeY = if (fromEnd) h * (1f - frac) else h * frac
            val waveSign = if (fromEnd) -1f else 1f
            val bulge = h * waveAmplitude.coerceIn(0f, 0.24f) * waveSign
            val crestX = (originX.coerceIn(0.18f, 0.82f)) * w
            val startY = if (fromEnd) h else 0f
            path.moveTo(0f, startY)
            path.lineTo(0f, edgeY)
            path.cubicTo(
                crestX * 0.45f, edgeY + bulge * 0.15f,
                crestX * 0.72f, edgeY + bulge,
                crestX, edgeY + bulge
            )
            path.cubicTo(
                crestX + (w - crestX) * 0.28f, edgeY + bulge,
                crestX + (w - crestX) * 0.55f, edgeY + bulge * 0.15f,
                w, edgeY
            )
            path.lineTo(w, startY)
            path.close()
        }
        return Outline.Generic(path)
    }
}

/**
 * Quantizes a pixel blur radius to 0.5px increments within [0.5, maxRadiusPx] to maximize
 * [GestureRenderEffectCache] hits while keeping transitions visually smooth.
 */
internal fun quantizeBlurRadiusPx(rawRadiusPx: Float, maxRadiusPx: Float = 48f): Float {
    if (!rawRadiusPx.isFinite() || rawRadiusPx <= 0.35f) return 0f
    val clamped = rawRadiusPx.coerceIn(0.5f, maxRadiusPx.coerceAtLeast(0.5f))
    return (clamped * 2f).roundToInt() * 0.5f
}

/**
 * Bounded LRU cache of API 31+ Compose blur [androidx.compose.ui.graphics.RenderEffect] instances
 * keyed by 0.5px quantized radius steps so interactive swipes and transitions avoid rebuilding
 * native GPU blur shader graphs every frame.
 */
internal object GestureRenderEffectCache {
    private const val MAX_ENTRIES = 48
    private val cache = object : LinkedHashMap<Int, androidx.compose.ui.graphics.RenderEffect>(
        MAX_ENTRIES,
        0.75f,
        true
    ) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<Int, androidx.compose.ui.graphics.RenderEffect>?
        ): Boolean = size > MAX_ENTRIES
    }

    @RequiresApi(Build.VERSION_CODES.S)
    fun blur(
        rawRadiusPx: Float,
        maxRadiusPx: Float = 48f
    ): androidx.compose.ui.graphics.RenderEffect? {
        val quantizedPx = quantizeBlurRadiusPx(rawRadiusPx, maxRadiusPx)
        if (quantizedPx <= 0f) return null
        val key = (quantizedPx * 2f).roundToInt()
        synchronized(this) {
            cache[key]?.let { return it }
            val created = RenderEffect.createBlurEffect(
                quantizedPx,
                quantizedPx,
                Shader.TileMode.CLAMP
            ).asComposeRenderEffect()
            cache[key] = created
            return created
        }
    }

    fun clear() {
        synchronized(this) { cache.clear() }
    }

    internal fun size(): Int = synchronized(this) { cache.size }
}

private fun GraphicsLayerScope.applyTransformToGraphicsLayer(
    transform: GestureLayerTransform,
    axis: GestureTransitionAxis,
    supportsBlur: Boolean,
    simplifyPerspective: Boolean,
    blurBudgetScale: Float,
    reusablePath: Path?
) {
    translationX = if (transform.translationX.isFinite()) transform.translationX else 0f
    translationY = if (transform.translationY.isFinite()) transform.translationY else 0f
    scaleX = if (transform.scaleX.isFinite()) transform.scaleX.coerceIn(0.05f, 3.0f) else 1f
    scaleY = if (transform.scaleY.isFinite()) transform.scaleY.coerceIn(0.05f, 3.0f) else 1f
    alpha = if (transform.alpha.isFinite()) transform.alpha.coerceIn(0f, 1f) else 1f
    val rotScale = if (simplifyPerspective) 0f else 1f
    rotationX = if (transform.rotationX.isFinite()) (transform.rotationX * rotScale).coerceIn(-90f, 90f) else 0f
    rotationY = if (transform.rotationY.isFinite()) (transform.rotationY * rotScale).coerceIn(-90f, 90f) else 0f
    transformOrigin = TransformOrigin(
        pivotFractionX = transform.pivotX.coerceIn(0f, 1f),
        pivotFractionY = transform.pivotY.coerceIn(0f, 1f)
    )
    val safeCam = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
        transform.cameraDistanceMultiplier.coerceAtLeast(12f)
    } else {
        transform.cameraDistanceMultiplier
    }
    cameraDistance = (safeCam * density).coerceAtLeast(8f)
    // Shadow elevation flicker guard on older Android 8–9 layers
    shadowElevation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && !simplifyPerspective) {
        transform.shadowElevationDp.dp.toPx().coerceAtLeast(0f)
    } else {
        0f
    }

    val effectiveBlurDp = transform.blurRadiusDp * blurBudgetScale.coerceIn(0f, 1f)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        renderEffect = if (supportsBlur && effectiveBlurDp > 0.35f) {
            GestureRenderEffectCache.blur(effectiveBlurDp.dp.toPx(), maxRadiusPx = 48f)
        } else {
            null
        }
    }

    when {
        transform.liquidRevealFraction < 0.999f -> {
            clip = true
            shape = LiquidSwipeShape(
                fraction = transform.liquidRevealFraction,
                fromEnd = transform.liquidFromEnd,
                waveAmplitude = transform.liquidWaveAmplitude,
                originX = transform.originX,
                originY = transform.originY,
                axis = axis,
                reusablePath = reusablePath
            )
        }
        transform.circularRevealFraction < 0.999f -> {
            clip = true
            shape = CircularRevealShape(
                originX = transform.originX,
                originY = transform.originY,
                fraction = transform.circularRevealFraction,
                reusablePath = reusablePath
            )
        }
        transform.clipRevealFraction < 0.999f -> {
            clip = true
            shape = DirectionalRevealShape(
                fraction = transform.clipRevealFraction,
                fromEnd = transform.clipRevealFromEnd,
                axis = axis
            )
        }
        transform.cornerRadiusFraction > 0.002f -> {
            clip = true
            shape = FractionRoundedRectShape(transform.cornerRadiusFraction)
        }
        else -> {
            clip = false
        }
    }
}

/**
 * Applies a [GestureLayerTransform] strictly on the GPU draw layer (`graphicsLayer`)
 * with zero layout passes and API 26–36 compatibility.
 *
 * - Supports 3D `rotationX` / `rotationY` with tuned `cameraDistance` & perspective fallback
 * - Supports cached API 31+ `RenderEffect.createBlurEffect` gated by [blurBudgetScale]
 * - Supports zero-`Path` directional wipe clip (`REVEAL`) and corner rounding (`MORPH`/`CARD_STACK`)
 * - Supports reusable [Path] radial (`CIRCULAR_REVEAL`) and organic (`LIQUID_SWIPE`) clips
 */
fun Modifier.applyGestureTransitionTransform(
    transform: GestureLayerTransform,
    axis: GestureTransitionAxis = GestureTransitionAxis.HORIZONTAL,
    supportsBlur: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
    simplifyPerspective: Boolean = false,
    blurBudgetScale: Float = 1f,
    reusablePath: Path? = null
): Modifier = this.graphicsLayer {
    applyTransformToGraphicsLayer(
        transform = transform,
        axis = axis,
        supportsBlur = supportsBlur,
        simplifyPerspective = simplifyPerspective,
        blurBudgetScale = blurBudgetScale,
        reusablePath = reusablePath
    )
}

/**
 * Draw-phase overload that invokes [transformProvider] inside `graphicsLayer {}`, preventing
 * enclosing Composable scopes from recomposing on every drag pixel.
 */
fun Modifier.applyGestureTransitionTransform(
    axis: GestureTransitionAxis = GestureTransitionAxis.HORIZONTAL,
    supportsBlur: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
    simplifyPerspective: Boolean = false,
    blurBudgetScale: Float = 1f,
    reusablePath: Path? = null,
    transformProvider: () -> GestureLayerTransform
): Modifier = this.graphicsLayer {
    applyTransformToGraphicsLayer(
        transform = transformProvider(),
        axis = axis,
        supportsBlur = supportsBlur,
        simplifyPerspective = simplifyPerspective,
        blurBudgetScale = blurBudgetScale,
        reusablePath = reusablePath
    )
}

/**
 * Interactive finger-tracking gesture transition container that renders BOTH outgoing and
 * incoming layers simultaneously using [GestureTransitionStateMachine], [GestureTransitionMath],
 * and [Modifier.applyGestureTransitionTransform].
 *
 * Guarantees:
 * - Single gesture owner & explicit state machine (`IDLE -> DRAGGING -> SETTLING -> COMPLETED` / `CANCELLED -> IDLE`)
 * - Zero jump on touch-slop lock (subtracts lock origin)
 * - Yields to consumed child drags (`LazyRow`, `Slider`, `HorizontalPager`) and orthogonal scrolling
 * - Density-scaled velocity threshold and real release velocity passed into settling springs
 * - Double-commit protection per gesture token
 * - Automatic cancellation and state reset on `ON_STOP`, disposal, multi-touch, or `CancellationException`
 */
@Composable
fun InteractiveGestureTransitionBox(
    style: GestureTransitionStyle,
    config: GestureTransitionConfig,
    motionState: EffectiveMotionState,
    axis: GestureTransitionAxis = GestureTransitionAxis.HORIZONTAL,
    progressOverride: Float? = null,
    originOverride: Offset? = null,
    enabled: Boolean = true,
    onProgressChanged: ((Float) -> Unit)? = null,
    onPhaseChanged: ((GestureTransitionPhase) -> Unit)? = null,
    onCommitForward: () -> Unit = {},
    onCommitBackward: () -> Unit = {},
    outgoingContent: @Composable () -> Unit,
    incomingContent: @Composable (direction: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val responsiveMetrics = ui.layout.LocalResponsiveWindowMetrics.current
    val adaptiveController = LocalAdaptiveGestureController.current
    val adaptiveState = LocalAdaptiveGestureState.current
    val incomingPath = remember { Path() }
    val outgoingPath = remember { Path() }

    var boxSize by remember { mutableStateOf(IntSize(1, 1)) }
    var runtimeState by remember { mutableStateOf(GestureTransitionRuntimeState()) }
    var settleJob by remember { mutableStateOf<Job?>(null) }

    MonitorGestureFramePacing(
        isActive = runtimeState.phase == GestureTransitionPhase.DRAGGING ||
            runtimeState.phase == GestureTransitionPhase.SETTLING ||
            (progressOverride != null && abs(progressOverride) > 0.002f),
        controller = adaptiveController
    )

    val velocityThresholdPx = remember(density, motionState.velocityThresholdDpPerSec) {
        with(density) { motionState.velocityThresholdDpPerSec.dp.toPx().coerceAtLeast(180f) }
    }

    val latestStyle by rememberUpdatedState(style)
    val latestConfig by rememberUpdatedState(config)
    val latestMotion by rememberUpdatedState(motionState)
    val latestAdaptive by rememberUpdatedState(adaptiveState)
    val latestAxis by rememberUpdatedState(axis)
    val latestEnabled by rememberUpdatedState(enabled)
    val latestVelocityThresholdPx by rememberUpdatedState(velocityThresholdPx)
    val latestOnProgress by rememberUpdatedState(onProgressChanged)
    val latestOnPhase by rememberUpdatedState(onPhaseChanged)
    val latestOnForward by rememberUpdatedState(onCommitForward)
    val latestOnBackward by rememberUpdatedState(onCommitBackward)

    fun emitState(next: GestureTransitionRuntimeState) {
        val prevPhase = runtimeState.phase
        runtimeState = next
        latestOnProgress?.invoke(next.progress)
        if (prevPhase != next.phase) {
            latestOnPhase?.invoke(next.phase)
        }
    }

    fun resetToIdleCleanly() {
        settleJob?.cancel()
        settleJob = null
        if (runtimeState.phase != GestureTransitionPhase.IDLE || runtimeState.progress != 0f) {
            emitState(GestureTransitionStateMachine.onResetToIdle(runtimeState))
        }
    }

    // Cancel orphaned jobs and reset stuck drag states on background (ON_STOP) or disposal.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                resetToIdleCleanly()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            settleJob?.cancel()
            settleJob = null
        }
    }

    // If an external preview/animation overrides progress, cancel any competing settle job cleanly.
    LaunchedEffect(progressOverride != null) {
        if (progressOverride != null && settleJob != null) {
            resetToIdleCleanly()
        }
    }

    val activeProgress = (progressOverride ?: runtimeState.progress).coerceIn(-1f, 1f)
    val activeOrigin = originOverride ?: Offset(runtimeState.originX, runtimeState.originY)
    val widthPx = boxSize.width.toFloat().coerceAtLeast(1f)
    val heightPx = boxSize.height.toFloat().coerceAtLeast(1f)
    val effectiveStyle = remember(style, config, motionState, adaptiveState.maxAllowedTier) {
        config.resolveEffectiveStyle(
            requested = style,
            motion = motionState,
            supportsApi31Blur = motionState.allowRealTimeBlur && adaptiveState.blurBudgetScale > 0.1f,
            maxAllowedTier = adaptiveState.maxAllowedTier
        )
    }

    // Bug fix: multiply first, then coerceAtLeast(1f) so responsiveMetrics.transitionMaxTravelFraction is actually respected.
    val maxTravelRatio = responsiveMetrics.transitionMaxTravelFraction.coerceIn(0.45f, 1.0f)
    val rawOutgoingTransform = GestureTransitionMath.computeTransform(
        style = effectiveStyle,
        progress = activeProgress,
        isIncoming = false,
        widthPx = widthPx,
        heightPx = heightPx,
        axis = axis,
        config = config,
        originX = activeOrigin.x,
        originY = activeOrigin.y
    )
    val rawIncomingTransform = GestureTransitionMath.computeTransform(
        style = effectiveStyle,
        progress = activeProgress,
        isIncoming = true,
        widthPx = widthPx,
        heightPx = heightPx,
        axis = axis,
        config = config,
        originX = activeOrigin.x,
        originY = activeOrigin.y
    )
    val maxTx = (widthPx * maxTravelRatio).coerceAtLeast(1f)
    val maxTy = (heightPx * maxTravelRatio).coerceAtLeast(1f)
    val outgoingTransform = rawOutgoingTransform.copy(
        translationX = rawOutgoingTransform.translationX.coerceIn(-maxTx, maxTx),
        translationY = rawOutgoingTransform.translationY.coerceIn(-maxTy, maxTy)
    )
    val incomingTransform = rawIncomingTransform.copy(
        translationX = rawIncomingTransform.translationX.coerceIn(-maxTx, maxTx),
        translationY = rawIncomingTransform.translationY.coerceIn(-maxTy, maxTy)
    )
    val direction = if (activeProgress >= 0f) 1 else -1
    val showIncoming = abs(activeProgress) > 0.001f

    Box(
        modifier = modifier
            .onSizeChanged { boxSize = it }
            .pointerInput(axis) {
                val touchSlop = viewConfiguration.touchSlop
                val yieldSlop = touchSlop * 0.5f
                val velocityTracker = VelocityTracker()

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!latestEnabled) return@awaitEachGesture

                    // Interrupt any active settle animation cleanly without jumping
                    settleJob?.cancel()
                    settleJob = null

                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val startState = GestureTransitionStateMachine.onDragStart(
                        state = runtimeState,
                        originX = down.position.x / w,
                        originY = down.position.y / h
                    )
                    emitState(startState)

                    var totalDx = 0f
                    var totalDy = 0f
                    var lockOriginDx = 0f
                    var lockOriginDy = 0f
                    var locked = false
                    var cancelled = false
                    velocityTracker.resetTracking()
                    velocityTracker.addPosition(down.uptimeMillis, Offset.Zero)

                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            if (!latestEnabled) {
                                cancelled = true
                                break
                            }
                            if (event.changes.count { it.pressed } >= 2) {
                                cancelled = true
                                break
                            }
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            if (!locked && change.isConsumed) {
                                cancelled = true
                                break
                            }

                            val delta = change.positionChange()
                            totalDx += delta.x
                            totalDy += delta.y

                            if (!locked) {
                                val primary = if (latestAxis == GestureTransitionAxis.HORIZONTAL) abs(totalDx) else abs(totalDy)
                                val secondary = if (latestAxis == GestureTransitionAxis.HORIZONTAL) abs(totalDy) else abs(totalDx)
                                if (secondary > yieldSlop && secondary >= primary) {
                                    // Yield immediately to orthogonal scrolling
                                    cancelled = true
                                    break
                                }
                                if (primary > touchSlop && primary > secondary * 1.15f) {
                                    locked = true
                                    // Subtract only touchSlop so slow drags have zero jump AND fast single-frame flicks keep full distance
                                    lockOriginDx = totalDx.coerceIn(-touchSlop, touchSlop)
                                    lockOriginDy = totalDy.coerceIn(-touchSlop, touchSlop)
                                }
                            }

                            if (locked) {
                                change.consume()
                                val span = (if (latestAxis == GestureTransitionAxis.HORIZONTAL) w else h) * 0.85f
                                // Subtract only touchSlop so slow drags have zero jump AND fast single-frame flicks keep full distance
                                val adjustedDelta = if (latestAxis == GestureTransitionAxis.HORIZONTAL) {
                                    -(totalDx - lockOriginDx)
                                } else {
                                    -(totalDy - lockOriginDy)
                                }
                                val mag = GestureTransitionMath.normalizedProgress(adjustedDelta, span)
                                val progress = if (adjustedDelta >= 0f) mag else -mag
                                val liveOx = (change.position.x / w).coerceIn(0f, 1f)
                                val liveOy = (change.position.y / h).coerceIn(0f, 1f)
                                velocityTracker.addPosition(change.uptimeMillis, Offset(totalDx, totalDy))
                                val updated = GestureTransitionStateMachine.onDragUpdate(
                                    state = runtimeState,
                                    progress = progress
                                ).let { st ->
                                    if (latestStyle == GestureTransitionStyle.PERSPECTIVE_TILT ||
                                        latestStyle == GestureTransitionStyle.LIQUID_SWIPE ||
                                        latestStyle == GestureTransitionStyle.RIBBON
                                    ) {
                                        st.copy(originX = liveOx, originY = liveOy)
                                    } else {
                                        st
                                    }
                                }
                                emitState(updated)
                            }
                        }
                    } catch (e: CancellationException) {
                        resetToIdleCleanly()
                        throw e
                    }

                    val velocity = velocityTracker.calculateVelocity()
                    val velPrimaryPx = if (latestAxis == GestureTransitionAxis.HORIZONTAL) -velocity.x else -velocity.y
                    val spanPx = ((if (latestAxis == GestureTransitionAxis.HORIZONTAL) w else h) * 0.85f).coerceAtLeast(1f)
                    val endState = GestureTransitionStateMachine.onDragEnd(
                        state = runtimeState,
                        locked = locked,
                        cancelled = cancelled,
                        velocityPxPerSec = velPrimaryPx,
                        velocityThresholdPxPerSec = latestVelocityThresholdPx
                    )
                    emitState(endState)

                    val startVal = endState.progress
                    val target = endState.settleTarget
                    val currentStyle = latestConfig.resolveEffectiveStyle(
                        requested = latestStyle,
                        motion = latestMotion,
                        supportsApi31Blur = latestMotion.allowRealTimeBlur && latestAdaptive.blurBudgetScale > 0.1f,
                        maxAllowedTier = latestAdaptive.maxAllowedTier
                    )

                    fun completeOnce(snapshot: GestureTransitionRuntimeState) {
                        val (completedState, commitDir) = GestureTransitionStateMachine.onSettled(snapshot)
                        if (commitDir > 0) latestOnForward()
                        else if (commitDir < 0) latestOnBackward()
                        val idleState = GestureTransitionStateMachine.onResetToIdle(completedState)
                        emitState(idleState)
                    }

                    if (!locked && abs(startVal) < 0.005f) {
                        resetToIdleCleanly()
                    } else if (!latestMotion.animationsEnabled || abs(target - startVal) < 0.005f) {
                        completeOnce(endState)
                    } else {
                        val normalizedInitialVel = (velPrimaryPx / spanPx).coerceIn(-6f, 6f)
                        val spec = SonoraGestureTransitions.settleSpring(currentStyle, latestConfig)
                        val settlingGestureId = endState.gestureId
                        settleJob = scope.launch {
                            try {
                                animate(
                                    initialValue = startVal,
                                    targetValue = target,
                                    initialVelocity = normalizedInitialVel,
                                    animationSpec = spec
                                ) { value, _ ->
                                    if (runtimeState.gestureId == settlingGestureId) {
                                        emitState(runtimeState.copy(progress = value.coerceIn(-1f, 1f)))
                                    }
                                }
                                if (runtimeState.gestureId == settlingGestureId) {
                                    completeOnce(runtimeState)
                                }
                            } catch (e: CancellationException) {
                                throw e
                            }
                        }
                    }
                }
            }
    ) {
        val incomingOnTop = effectiveStyle != GestureTransitionStyle.DEPTH
        val useBlur = motionState.allowRealTimeBlur && adaptiveState.blurBudgetScale > 0.1f
        if (!incomingOnTop && showIncoming) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .applyGestureTransitionTransform(
                        transform = incomingTransform,
                        axis = axis,
                        supportsBlur = useBlur,
                        simplifyPerspective = adaptiveState.shouldSimplifyPerspective,
                        blurBudgetScale = adaptiveState.blurBudgetScale,
                        reusablePath = incomingPath
                    )
            ) {
                incomingContent(direction)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .applyGestureTransitionTransform(
                    transform = outgoingTransform,
                    axis = axis,
                    supportsBlur = useBlur,
                    simplifyPerspective = adaptiveState.shouldSimplifyPerspective,
                    blurBudgetScale = adaptiveState.blurBudgetScale,
                    reusablePath = outgoingPath
                )
        ) {
            outgoingContent()
        }
        if (incomingOnTop && showIncoming) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .applyGestureTransitionTransform(
                        transform = incomingTransform,
                        axis = axis,
                        supportsBlur = useBlur,
                        simplifyPerspective = adaptiveState.shouldSimplifyPerspective,
                        blurBudgetScale = adaptiveState.blurBudgetScale,
                        reusablePath = incomingPath
                    )
            ) {
                incomingContent(direction)
            }
        }
        val frostAlpha = max(outgoingTransform.glassFrostAlpha, incomingTransform.glassFrostAlpha).coerceIn(0f, 0.24f)
        if (frostAlpha > 0.005f && !adaptiveState.shouldReduceLayers) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(androidx.compose.material3.MaterialTheme.colorScheme.surface.copy(alpha = frostAlpha))
            )
        }
    }
}

/**
 * Full-fidelity overlay transition host powered directly by [GestureTransitionMath] and
 * [Modifier.applyGestureTransitionTransform] so ALL 15 styles — including 3D Flip, Cube,
 * Blur (API 31+ with clean fallback), Reveal, Circular Reveal, and Morph — render with their
 * genuine GPU transforms during real screen open/close navigation.
 *
 * Also cancels any active animation cleanly on `ON_STOP` or disposal.
 */
@Composable
fun GestureTransitionOverlayHost(
    visible: Boolean,
    category: GestureTransitionCategory,
    config: GestureTransitionConfig,
    motionState: EffectiveMotionState,
    axis: GestureTransitionAxis = GestureTransitionAxis.HORIZONTAL,
    origin: Offset = Offset(0.5f, 0.5f),
    onSwipeBackDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val adaptiveController = LocalAdaptiveGestureController.current
    val adaptiveState = LocalAdaptiveGestureState.current
    val overlayPath = remember { Path() }

    val effectiveStyle = remember(category, config, motionState, adaptiveState.maxAllowedTier) {
        config.effectiveStyleFor(
            category = category,
            motion = motionState,
            supportsApi31Blur = motionState.allowRealTimeBlur && adaptiveState.blurBudgetScale > 0.1f,
            maxAllowedTier = adaptiveState.maxAllowedTier
        )
    }
    var boxSize by remember { mutableStateOf(IntSize(1, 1)) }
    val progressAnim = remember { Animatable(if (visible) 1f else 0f) }
    var keepMounted by remember { mutableStateOf(visible) }
    var isEdgeDragging by remember { mutableStateOf(false) }
    var edgeOriginY by remember { mutableStateOf(0.5f) }
    val scope = rememberCoroutineScope()

    val latestVisible by rememberUpdatedState(visible)
    val latestOnSwipeBack by rememberUpdatedState(onSwipeBackDismiss)
    val latestEffectiveStyle by rememberUpdatedState(effectiveStyle)
    val latestConfig by rememberUpdatedState(config)
    val latestMotion by rememberUpdatedState(motionState)
    val edgeStartZonePx = remember(density) { with(density) { 28.dp.toPx() } }
    val edgeVelThresholdPx = remember(density, motionState.velocityThresholdDpPerSec) {
        with(density) { motionState.velocityThresholdDpPerSec.dp.toPx().coerceAtLeast(220f) }
    }
    val latestEdgeStartZonePx by rememberUpdatedState(edgeStartZonePx)
    val latestEdgeVelThresholdPx by rememberUpdatedState(edgeVelThresholdPx)

    MonitorGestureFramePacing(
        isActive = isEdgeDragging || progressAnim.isRunning,
        controller = adaptiveController
    )

    LaunchedEffect(visible, effectiveStyle, config.animationSpeed, motionState.animationsEnabled) {
        if (visible) {
            keepMounted = true
            if (isEdgeDragging) return@LaunchedEffect
            if (!motionState.animationsEnabled) {
                progressAnim.snapTo(1f)
            } else {
                val baseMs = if (axis == GestureTransitionAxis.VERTICAL) {
                    SonoraMotionSpecs.PLAYER_EXPAND_MS
                } else {
                    SonoraMotionSpecs.SCREEN_ENTER_MS
                }
                val spec = when (effectiveStyle) {
                    GestureTransitionStyle.ELASTIC,
                    GestureTransitionStyle.SPRING,
                    GestureTransitionStyle.LIQUID_SWIPE,
                    GestureTransitionStyle.RIBBON,
                    GestureTransitionStyle.MAGNETIC_SNAP -> SonoraGestureTransitions.settleSpring(effectiveStyle, config)
                    else -> tween<Float>(
                        durationMillis = config.resolvedDurationMs(baseMs, motionState).coerceAtLeast(1),
                        easing = SonoraMotionSpecs.EmphasizedDecelerate
                    )
                }
                progressAnim.animateTo(targetValue = 1f, animationSpec = spec)
            }
        } else if (keepMounted) {
            isEdgeDragging = false
            if (!motionState.animationsEnabled) {
                progressAnim.snapTo(0f)
            } else {
                val baseMs = if (axis == GestureTransitionAxis.VERTICAL) {
                    SonoraMotionSpecs.PLAYER_DISMISS_MS
                } else {
                    SonoraMotionSpecs.SCREEN_EXIT_MS
                }
                progressAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = config.resolvedDurationMs(baseMs, motionState).coerceAtLeast(1),
                        easing = SonoraMotionSpecs.EmphasizedAccelerate
                    )
                )
            }
            keepMounted = false
        }
    }

    // Ensure backgrounding mid-transition snaps cleanly to destination state instead of freezing mid-air.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                isEdgeDragging = false
                scope.launch {
                    val target = if (latestVisible) 1f else 0f
                    progressAnim.snapTo(target)
                    keepMounted = latestVisible
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            isEdgeDragging = false
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    if (!keepMounted && !visible) return

    val p = progressAnim.value.coerceIn(0f, 1f)
    val widthPx = boxSize.width.toFloat().coerceAtLeast(1f)
    val heightPx = boxSize.height.toFloat().coerceAtLeast(1f)
    val transform = if (p >= 0.999f) {
        GestureLayerTransform.IDENTITY
    } else {
        GestureTransitionMath.computeTransform(
            style = effectiveStyle,
            progress = p,
            isIncoming = true,
            widthPx = widthPx,
            heightPx = heightPx,
            axis = axis,
            config = config,
            originX = if (isEdgeDragging) 0.08f else origin.x,
            originY = if (isEdgeDragging) edgeOriginY else origin.y
        )
    }

    val edgeSwipeModifier = if (onSwipeBackDismiss != null && axis == GestureTransitionAxis.HORIZONTAL) {
        Modifier.pointerInput(Unit) {
            val touchSlop = viewConfiguration.touchSlop
            val yieldSlop = touchSlop * 0.5f
            val tracker = VelocityTracker()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (!latestVisible || latestOnSwipeBack == null) return@awaitEachGesture
                if (down.position.x > latestEdgeStartZonePx) return@awaitEachGesture

                val w = size.width.toFloat().coerceAtLeast(1f)
                val h = size.height.toFloat().coerceAtLeast(1f)
                var totalDx = 0f
                var totalDy = 0f
                var lockOriginDx = 0f
                var locked = false
                var cancelled = false
                tracker.resetTracking()
                tracker.addPosition(down.uptimeMillis, Offset.Zero)

                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        if (event.changes.count { it.pressed } >= 2 || !latestVisible) {
                            cancelled = true
                            break
                        }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        if (!locked && change.isConsumed) {
                            cancelled = true
                            break
                        }
                        val delta = change.positionChange()
                        totalDx += delta.x
                        totalDy += delta.y
                        if (!locked) {
                            val absX = abs(totalDx)
                            val absY = abs(totalDy)
                            if (absY > yieldSlop && absY >= absX) {
                                cancelled = true
                                break
                            }
                            if (totalDx < -touchSlop) {
                                cancelled = true
                                break
                            }
                            if (totalDx > touchSlop && absX > absY * 1.25f) {
                                locked = true
                                lockOriginDx = totalDx.coerceIn(0f, touchSlop)
                                isEdgeDragging = true
                                edgeOriginY = (down.position.y / h).coerceIn(0.15f, 0.85f)
                            }
                        }
                        if (locked) {
                            change.consume()
                            val adjustedDx = (totalDx - lockOriginDx).coerceAtLeast(0f)
                            val dragFrac = GestureTransitionMath.normalizedProgress(adjustedDx, w * 0.78f)
                            edgeOriginY = (change.position.y / h).coerceIn(0.15f, 0.85f)
                            tracker.addPosition(change.uptimeMillis, Offset(totalDx, totalDy))
                            scope.launch {
                                progressAnim.snapTo((1f - dragFrac).coerceIn(0f, 1f))
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    isEdgeDragging = false
                    throw e
                }

                if (locked) {
                    val velX = tracker.calculateVelocity().x
                    val draggedFrac = 1f - progressAnim.value.coerceIn(0f, 1f)
                    val shouldDismiss = !cancelled && (
                        draggedFrac >= 0.34f || (velX >= latestEdgeVelThresholdPx && draggedFrac >= 0.14f)
                        )
                    isEdgeDragging = false
                    if (shouldDismiss) {
                        latestOnSwipeBack?.invoke()
                    } else if (latestVisible) {
                        val spec = SonoraGestureTransitions.settleSpring(latestEffectiveStyle, latestConfig)
                        scope.launch {
                            if (!latestMotion.animationsEnabled) {
                                progressAnim.snapTo(1f)
                            } else {
                                progressAnim.animateTo(1f, animationSpec = spec)
                            }
                        }
                    }
                }
            }
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { boxSize = it }
            .then(edgeSwipeModifier)
            .applyGestureTransitionTransform(
                transform = transform,
                axis = axis,
                supportsBlur = motionState.allowRealTimeBlur && adaptiveState.blurBudgetScale > 0.1f,
                simplifyPerspective = adaptiveState.shouldSimplifyPerspective,
                blurBudgetScale = adaptiveState.blurBudgetScale,
                reusablePath = overlayPath
            )
    ) {
        content()
        if (transform.glassFrostAlpha > 0.005f && !adaptiveState.shouldReduceLayers) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        androidx.compose.material3.MaterialTheme.colorScheme.surface.copy(
                            alpha = transform.glassFrostAlpha.coerceIn(0f, 0.22f)
                        )
                    )
            )
        }
    }
}

/**
 * Navigation transition builders wired directly to [GestureTransitionConfig] and
 * [GestureTransitionCategory], complementing [SonoraTransitions] while preserving
 * full accessibility, Battery Saver, thermal, and API 26+ compatibility.
 */
object SonoraGestureTransitions {

    private fun intOffsetSpec(
        style: GestureTransitionStyle,
        config: GestureTransitionConfig,
        motion: EffectiveMotionState,
        baseMs: Int
    ) = when (style) {
        GestureTransitionStyle.ELASTIC,
        GestureTransitionStyle.SPRING -> spring<IntOffset>(
            dampingRatio = config.springDampingRatio(style),
            stiffness = config.springStiffness(style)
        )
        else -> tween<IntOffset>(
            durationMillis = config.resolvedDurationMs(baseMs, motion).coerceAtLeast(1),
            easing = SonoraMotionSpecs.EmphasizedDecelerate
        )
    }

    fun contentTransform(
        category: GestureTransitionCategory,
        forward: Boolean,
        config: GestureTransitionConfig,
        motion: EffectiveMotionState
    ): ContentTransform {
        if (!motion.animationsEnabled) {
            val ms = motion.durationMillis(95, essential = true)
            return if (ms > 0) fadeIn(tween(ms)) togetherWith fadeOut(tween(ms))
            else EnterTransition.None togetherWith ExitTransition.None
        }
        val style = config.effectiveStyleFor(category, motion)
        val enterDur = config.resolvedDurationMs(260, motion).coerceAtLeast(1)
        val exitDur = config.resolvedDurationMs(190, motion).coerceAtLeast(1)
        val intensity = config.transitionIntensity.coerceIn(0.2f, 1.5f)
        val depth = config.depthIntensity.coerceIn(0f, 1.5f)
        val parallax = config.parallaxIntensity.coerceIn(0f, 1.5f)
        val dir = if (forward) 1 else -1

        if (!motion.allowLargeScaleMovement) {
            return if (style == GestureTransitionStyle.FADE) {
                fadeIn(tween(enterDur, easing = SonoraMotionSpecs.EmphasizedDecelerate)) togetherWith
                    fadeOut(tween(exitDur, easing = SonoraMotionSpecs.EmphasizedAccelerate))
            } else {
                (slideInHorizontally(tween(enterDur, easing = SonoraMotionSpecs.EmphasizedDecelerate)) { w -> (w * 0.10f * dir).toInt() } +
                    fadeIn(tween(enterDur))) togetherWith
                    (slideOutHorizontally(tween(exitDur, easing = SonoraMotionSpecs.EmphasizedAccelerate)) { w -> (-w * 0.08f * dir).toInt() } +
                        fadeOut(tween(exitDur)))
            }
        }

        return when (style) {
            GestureTransitionStyle.FADE,
            GestureTransitionStyle.BLUR,
            GestureTransitionStyle.GLASS_MORPH -> {
                val shift = if (style == GestureTransitionStyle.BLUR || style == GestureTransitionStyle.GLASS_MORPH) 0.09f * intensity else 0.02f
                (fadeIn(tween(enterDur)) + slideInHorizontally(tween(enterDur)) { w -> (w * shift * dir).toInt() }) togetherWith
                    (fadeOut(tween(exitDur)) + slideOutHorizontally(tween(exitDur)) { w -> (-w * shift * dir).toInt() })
            }
            GestureTransitionStyle.SCALE -> {
                val drop = (0.14f * intensity).coerceIn(0.05f, 0.25f)
                (scaleIn(tween(enterDur, easing = SonoraMotionSpecs.EmphasizedDecelerate), initialScale = 1f - drop) + fadeIn(tween(enterDur))) togetherWith
                    (scaleOut(tween(exitDur, easing = SonoraMotionSpecs.EmphasizedAccelerate), targetScale = 1f - drop) + fadeOut(tween(exitDur)))
            }
            GestureTransitionStyle.ZOOM,
            GestureTransitionStyle.CIRCULAR_REVEAL -> {
                val delta = (0.20f * intensity).coerceIn(0.08f, 0.30f)
                (scaleIn(tween(enterDur, easing = SonoraMotionSpecs.EmphasizedDecelerate), initialScale = 1f - delta) + fadeIn(tween(enterDur))) togetherWith
                    (scaleOut(tween(exitDur, easing = SonoraMotionSpecs.EmphasizedAccelerate), targetScale = 1f + delta * 0.6f) + fadeOut(tween(exitDur)))
            }
            GestureTransitionStyle.PARALLAX -> {
                val pOut = (0.22f * parallax.coerceAtLeast(0.4f)).coerceIn(0.10f, 0.45f)
                (slideInHorizontally(tween(enterDur, easing = SonoraMotionSpecs.EmphasizedDecelerate)) { w -> (w * 0.55f * dir).toInt() } + fadeIn(tween(enterDur))) togetherWith
                    (slideOutHorizontally(tween(exitDur, easing = SonoraMotionSpecs.EmphasizedAccelerate)) { w -> (-w * pOut * dir).toInt() } + fadeOut(tween(exitDur)))
            }
            GestureTransitionStyle.DEPTH,
            GestureTransitionStyle.CARD_STACK -> {
                val s = (1f - 0.10f * depth.coerceAtLeast(0.3f)).coerceIn(0.84f, 0.96f)
                (slideInHorizontally(tween(enterDur, easing = SonoraMotionSpecs.EmphasizedDecelerate)) { w -> (w * 0.35f * dir).toInt() } + fadeIn(tween(enterDur))) togetherWith
                    (scaleOut(tween(exitDur), targetScale = s) + fadeOut(tween(exitDur)))
            }
            GestureTransitionStyle.ELASTIC,
            GestureTransitionStyle.SPRING,
            GestureTransitionStyle.MAGNETIC_SNAP -> {
                val spec = intOffsetSpec(style, config, motion, 280)
                (slideInHorizontally(spec) { w -> (w * 0.24f * intensity * dir).toInt() } + fadeIn(tween(enterDur))) togetherWith
                    (slideOutHorizontally(tween(exitDur, easing = SonoraMotionSpecs.EmphasizedAccelerate)) { w -> (-w * 0.16f * intensity * dir).toInt() } + fadeOut(tween(exitDur)))
            }
            GestureTransitionStyle.FLIP_3D,
            GestureTransitionStyle.CUBE,
            GestureTransitionStyle.PERSPECTIVE_TILT,
            GestureTransitionStyle.RIBBON -> {
                (slideInHorizontally(tween(enterDur, easing = SonoraMotionSpecs.EmphasizedDecelerate)) { w -> (w * 0.28f * dir).toInt() } +
                    scaleIn(tween(enterDur), initialScale = 0.88f) + fadeIn(tween(enterDur))) togetherWith
                    (slideOutHorizontally(tween(exitDur, easing = SonoraMotionSpecs.EmphasizedAccelerate)) { w -> (-w * 0.28f * dir).toInt() } +
                        scaleOut(tween(exitDur), targetScale = 0.88f) + fadeOut(tween(exitDur)))
            }
            GestureTransitionStyle.REVEAL,
            GestureTransitionStyle.LIQUID_SWIPE -> {
                (slideInHorizontally(tween(enterDur, easing = SonoraMotionSpecs.EmphasizedDecelerate)) { w -> (w * 0.18f * dir).toInt() } + fadeIn(tween(enterDur))) togetherWith
                    fadeOut(tween(exitDur))
            }
            GestureTransitionStyle.MORPH -> {
                (scaleIn(tween(enterDur, easing = SonoraMotionSpecs.EmphasizedDecelerate), initialScale = 0.90f) +
                    fadeIn(tween(enterDur))) togetherWith
                    (scaleOut(tween(exitDur, easing = SonoraMotionSpecs.EmphasizedAccelerate), targetScale = 0.92f) +
                        fadeOut(tween(exitDur)))
            }
            GestureTransitionStyle.SMOOTH_SLIDE -> {
                val f = (0.18f * intensity).coerceIn(0.08f, 0.34f)
                (slideInHorizontally(tween(enterDur, easing = SonoraMotionSpecs.EmphasizedDecelerate)) { w -> (w * f * dir).toInt() } + fadeIn(tween(enterDur))) togetherWith
                    (slideOutHorizontally(tween(exitDur, easing = SonoraMotionSpecs.EmphasizedAccelerate)) { w -> (-w * f * 0.72f * dir).toInt() } + fadeOut(tween(exitDur)))
            }
        }
    }

    fun enterTransition(
        category: GestureTransitionCategory,
        config: GestureTransitionConfig,
        motion: EffectiveMotionState,
        vertical: Boolean = false
    ): EnterTransition {
        if (!motion.animationsEnabled) {
            val ms = motion.durationMillis(95, essential = true)
            return if (ms > 0) fadeIn(tween(ms)) else EnterTransition.None
        }
        val style = config.effectiveStyleFor(category, motion)
        val dur = config.resolvedDurationMs(if (vertical) SonoraMotionSpecs.PLAYER_EXPAND_MS else SonoraMotionSpecs.SCREEN_ENTER_MS, motion).coerceAtLeast(1)
        val intensity = config.transitionIntensity.coerceIn(0.2f, 1.5f)
        if (!motion.allowLargeScaleMovement) {
            return fadeIn(tween(dur, easing = SonoraMotionSpecs.EmphasizedDecelerate))
        }
        val slideFrac = when (style) {
            GestureTransitionStyle.FADE -> 0f
            GestureTransitionStyle.SCALE,
            GestureTransitionStyle.ZOOM,
            GestureTransitionStyle.CIRCULAR_REVEAL,
            GestureTransitionStyle.MORPH -> if (vertical) 0.14f else 0.08f
            GestureTransitionStyle.PARALLAX,
            GestureTransitionStyle.CARD_STACK -> if (vertical) 0.65f else 0.40f
            else -> if (vertical) 0.42f * intensity.coerceAtMost(1.25f) else 0.24f * intensity.coerceAtMost(1.25f)
        }
        val slideSpec = intOffsetSpec(style, config, motion, if (vertical) 320 else 280)
        val baseFade = fadeIn(tween(dur, easing = SonoraMotionSpecs.EmphasizedDecelerate))
        val slide = if (slideFrac > 0.005f) {
            if (vertical) slideInVertically(slideSpec) { h -> (h * slideFrac).toInt().coerceAtLeast(1) }
            else slideInHorizontally(slideSpec) { w -> (w * slideFrac).toInt().coerceAtLeast(1) }
        } else null
        val scale = when (style) {
            GestureTransitionStyle.SCALE,
            GestureTransitionStyle.ZOOM,
            GestureTransitionStyle.CIRCULAR_REVEAL -> scaleIn(tween(dur, easing = SonoraMotionSpecs.EmphasizedDecelerate), initialScale = (1f - 0.18f * intensity).coerceIn(0.75f, 0.96f))
            GestureTransitionStyle.MORPH,
            GestureTransitionStyle.FLIP_3D,
            GestureTransitionStyle.CUBE -> scaleIn(tween(dur, easing = SonoraMotionSpecs.EmphasizedDecelerate), initialScale = 0.91f)
            GestureTransitionStyle.DEPTH,
            GestureTransitionStyle.CARD_STACK -> scaleIn(tween(dur, easing = SonoraMotionSpecs.EmphasizedDecelerate), initialScale = 0.95f)
            else -> null
        }
        return listOfNotNull(baseFade, slide, scale).reduce { acc, next -> acc + next }
    }

    fun exitTransition(
        category: GestureTransitionCategory,
        config: GestureTransitionConfig,
        motion: EffectiveMotionState,
        vertical: Boolean = false
    ): ExitTransition {
        if (!motion.animationsEnabled) {
            val ms = motion.durationMillis(85, essential = true)
            return if (ms > 0) fadeOut(tween(ms)) else ExitTransition.None
        }
        val style = config.effectiveStyleFor(category, motion)
        val dur = config.resolvedDurationMs(if (vertical) SonoraMotionSpecs.PLAYER_DISMISS_MS else SonoraMotionSpecs.SCREEN_EXIT_MS, motion).coerceAtLeast(1)
        val intensity = config.transitionIntensity.coerceIn(0.2f, 1.5f)
        if (!motion.allowLargeScaleMovement) {
            return fadeOut(tween(dur, easing = SonoraMotionSpecs.EmphasizedAccelerate))
        }
        val slideFrac = when (style) {
            GestureTransitionStyle.FADE -> 0f
            GestureTransitionStyle.SCALE,
            GestureTransitionStyle.ZOOM,
            GestureTransitionStyle.CIRCULAR_REVEAL,
            GestureTransitionStyle.MORPH -> if (vertical) 0.12f else 0.06f
            GestureTransitionStyle.PARALLAX,
            GestureTransitionStyle.CARD_STACK -> if (vertical) 0.58f else 0.34f
            else -> if (vertical) 0.36f * intensity.coerceAtMost(1.25f) else 0.20f * intensity.coerceAtMost(1.25f)
        }
        val baseFade = fadeOut(tween(dur, easing = SonoraMotionSpecs.EmphasizedAccelerate))
        val slide = if (slideFrac > 0.005f) {
            if (vertical) slideOutVertically(tween(dur, easing = SonoraMotionSpecs.EmphasizedAccelerate)) { h -> (h * slideFrac).toInt().coerceAtLeast(1) }
            else slideOutHorizontally(tween(dur, easing = SonoraMotionSpecs.EmphasizedAccelerate)) { w -> (w * slideFrac).toInt().coerceAtLeast(1) }
        } else null
        val scale = when (style) {
            GestureTransitionStyle.SCALE,
            GestureTransitionStyle.DEPTH,
            GestureTransitionStyle.MORPH -> scaleOut(tween(dur, easing = SonoraMotionSpecs.EmphasizedAccelerate), targetScale = 0.92f)
            GestureTransitionStyle.ZOOM -> scaleOut(tween(dur, easing = SonoraMotionSpecs.EmphasizedAccelerate), targetScale = 1.08f)
            GestureTransitionStyle.FLIP_3D,
            GestureTransitionStyle.CUBE -> scaleOut(tween(dur, easing = SonoraMotionSpecs.EmphasizedAccelerate), targetScale = 0.89f)
            else -> null
        }
        return listOfNotNull(baseFade, slide, scale).reduce { acc, next -> acc + next }
    }

    /**
     * Convenience snap spec used when resetting interrupted interactive transitions.
     */
    fun instantSnap(): androidx.compose.animation.core.SnapSpec<Float> = snap()

    fun settleSpring(
        style: GestureTransitionStyle,
        config: GestureTransitionConfig
    ): androidx.compose.animation.core.SpringSpec<Float> = spring(
        dampingRatio = config.springDampingRatio(style).coerceIn(0.42f, Spring.DampingRatioNoBouncy),
        stiffness = config.springStiffness(style)
    )
}
