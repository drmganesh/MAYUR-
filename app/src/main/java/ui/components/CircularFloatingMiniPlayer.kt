package ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.PlaybackInfo
import com.example.model.Song
import com.example.ui.theme.PlusJakartaFontFamily
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import ui.motion.GestureAxisLock
import ui.motion.LocalEffectiveMotionState
import ui.motion.MiniPlayerGestureMath
import ui.motion.rememberMotionAwareHaptic
import ui.theme.EditorialColors
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Stage 1 collapsed circular floating music mini-player.
 *
 * Interaction model:
 * - Tap: opens the full music player (or restores controls) without interrupting playback.
 * - Swipe up: restores the full horizontal mini-player bar.
 * - Swipe down (Stage 2): smoothly dismisses the mini-player UI completely while keeping
 *   audio playback, MediaSession, foreground service, and queue active.
 * - Drag sideways/freely: repositions inside safe screen bounds and springs cleanly to the
 *   nearest safe horizontal edge so it never covers bottom navigation or screen chrome.
 */
@Composable
fun CircularFloatingMiniPlayer(
    song: Song?,
    playbackInfo: PlaybackInfo,
    colors: EditorialColors,
    onTapExpand: () -> Unit,
    onRestoreBar: () -> Unit,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    bottomInsetClearance: Dp = 92.dp,
    playbackInfoFlow: StateFlow<PlaybackInfo>? = null,
    modifier: Modifier = Modifier
) {
    if (song == null) return

    val density = LocalDensity.current
    val motionState = LocalEffectiveMotionState.current
    val performHaptic = rememberMotionAwareHaptic()
    val scope = rememberCoroutineScope()

    val latestOnTapExpand by rememberUpdatedState(onTapExpand)
    val latestOnRestoreBar by rememberUpdatedState(onRestoreBar)
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    val latestOnTogglePlayPause by rememberUpdatedState(onTogglePlayPause)
    val latestMotionState by rememberUpdatedState(motionState)

    val fallbackProgress = if (playbackInfo.durationMs > 0L) {
        (playbackInfo.currentPositionMs.toFloat() / playbackInfo.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val medallionSizeDp = 62.dp
    val medallionSizePx = with(density) { medallionSizeDp.toPx() }
    val edgeMarginPx = with(density) { 14.dp.toPx() }
    val topMarginPx = with(density) { 14.dp.toPx() }
    val bottomMarginPx = with(density) { bottomInsetClearance.toPx() }

    val dismissThresholdPx = with(density) { 44.dp.toPx() }
    val restoreThresholdPx = with(density) { 44.dp.toPx() }
    val velocityThresholdPx = with(density) { 520.dp.toPx() }

    // Persist normalized anchor across orientation/tab changes (1f, 1f = bottom-end default)
    var normalizedX by rememberSaveable { mutableFloatStateOf(1f) }
    var normalizedY by rememberSaveable { mutableFloatStateOf(1f) }

    var offsetXPx by remember { mutableFloatStateOf(0f) }
    var offsetYPx by remember { mutableFloatStateOf(0f) }
    var dismissDragYPx by remember { mutableFloatStateOf(0f) }
    var settleJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var isInitialized by remember { mutableStateOf(false) }
    var isDraggingDownToDismiss by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val viewportW = constraints.maxWidth.toFloat().coerceAtLeast(medallionSizePx + edgeMarginPx * 2f)
        val viewportH = constraints.maxHeight.toFloat().coerceAtLeast(medallionSizePx + topMarginPx + bottomMarginPx)
        val minX = edgeMarginPx
        val maxX = (viewportW - edgeMarginPx - medallionSizePx).coerceAtLeast(minX)
        val minY = topMarginPx
        val maxY = (viewportH - bottomMarginPx - medallionSizePx).coerceAtLeast(minY)

        LaunchedEffect(minX, maxX, minY, maxY) {
            val targetX = minX + (maxX - minX) * normalizedX.coerceIn(0f, 1f)
            val targetY = minY + (maxY - minY) * normalizedY.coerceIn(0f, 1f)
            if (!isInitialized) {
                offsetXPx = targetX
                offsetYPx = targetY
                isInitialized = true
            } else {
                offsetXPx = targetX.coerceIn(minX, maxX)
                offsetYPx = targetY.coerceIn(minY, maxY)
            }
        }

        val latestMinX by rememberUpdatedState(minX)
        val latestMaxX by rememberUpdatedState(maxX)
        val latestMinY by rememberUpdatedState(minY)
        val latestMaxY by rememberUpdatedState(maxY)
        val latestDismissThresholdPx by rememberUpdatedState(dismissThresholdPx)
        val latestRestoreThresholdPx by rememberUpdatedState(restoreThresholdPx)
        val latestVelocityThresholdPx by rememberUpdatedState(velocityThresholdPx)

        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        x = offsetXPx.roundToInt(),
                        y = (offsetYPx + dismissDragYPx).roundToInt()
                    )
                }
                .size(medallionSizeDp)
                .graphicsLayer {
                    val dismissFraction = (dismissDragYPx / (dismissThresholdPx * 1.45f)).coerceIn(0f, 1f)
                    val scale = 1f - (dismissFraction * 0.16f)
                    scaleX = scale
                    scaleY = scale
                    alpha = (1f - dismissFraction * 0.55f).coerceIn(0.35f, 1f)
                }
                .testTag("circular_mini_player")
                .semantics {
                    contentDescription =
                        "Circular mini-player: ${song.title} by ${song.artist}. Tap to expand, swipe up to restore bar, swipe down to dismiss."
                    customActions = listOf(
                        CustomAccessibilityAction("Expand full player") {
                            latestOnTapExpand()
                            true
                        },
                        CustomAccessibilityAction("Restore mini-player bar") {
                            latestOnRestoreBar()
                            true
                        },
                        CustomAccessibilityAction("Dismiss mini-player") {
                            latestOnDismiss()
                            true
                        },
                        CustomAccessibilityAction(if (playbackInfo.isPlaying) "Pause" else "Play") {
                            latestOnTogglePlayPause()
                            true
                        }
                    )
                }
                .pointerInput(Unit) {
                    val touchSlop = viewConfiguration.touchSlop
                    val velocityTracker = VelocityTracker()
                    var lastActionUptimeMs = Long.MIN_VALUE

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = true)
                        settleJob?.cancel()
                        settleJob = null
                        var totalDx = 0f
                        var totalDy = 0f
                        var lockOriginDy = 0f
                        var gestureMode = 0 // 0=undecided/tap, 1=dismissDown, 2=restoreUp, 3=reposition
                        var cancelled = false
                        var lastUptimeMs = down.uptimeMillis
                        velocityTracker.resetTracking()
                        velocityTracker.addPosition(down.uptimeMillis, Offset.Zero)

                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            if (event.changes.count { it.pressed } >= 2) {
                                cancelled = true
                                break
                            }
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            lastUptimeMs = change.uptimeMillis
                            if (!change.pressed) break

                            val delta = change.positionChange()
                            totalDx += delta.x
                            totalDy += delta.y
                            velocityTracker.addPosition(change.uptimeMillis, Offset(totalDx, totalDy))

                            if (gestureMode == 0) {
                                val dist = kotlin.math.hypot(totalDx.toDouble(), totalDy.toDouble()).toFloat()
                                if (dist > touchSlop) {
                                    val absX = abs(totalDx)
                                    val absY = abs(totalDy)
                                    gestureMode = when {
                                        totalDy > 0f && absY >= absX * 1.20f -> {
                                            isDraggingDownToDismiss = true
                                            lockOriginDy = totalDy
                                            1
                                        }
                                        totalDy < 0f && absY >= absX * 1.45f -> {
                                            lockOriginDy = totalDy
                                            2
                                        }
                                        else -> 3
                                    }
                                }
                            }

                            // Synchronous state writes read only in offset/graphicsLayer -> 0ms lag, 0 recompositions
                            when (gestureMode) {
                                1 -> {
                                    change.consume()
                                    dismissDragYPx = MiniPlayerGestureMath.dampedOffset(
                                        rawPx = (totalDy - lockOriginDy).coerceAtLeast(0f),
                                        maxTravelPx = latestDismissThresholdPx * 2.2f
                                    )
                                }
                                2 -> {
                                    change.consume()
                                    dismissDragYPx = MiniPlayerGestureMath.dampedOffset(
                                        rawPx = (totalDy - lockOriginDy).coerceAtMost(0f),
                                        maxTravelPx = latestRestoreThresholdPx * 1.4f
                                    )
                                }
                                3 -> {
                                    change.consume()
                                    offsetXPx = (offsetXPx + delta.x).coerceIn(latestMinX, latestMaxX)
                                    offsetYPx = (offsetYPx + delta.y).coerceIn(latestMinY, latestMaxY)
                                }
                            }
                        }

                        if (isDraggingDownToDismiss) isDraggingDownToDismiss = false
                        val velocity = velocityTracker.calculateVelocity()
                        val cooldownReady = lastActionUptimeMs == Long.MIN_VALUE ||
                            (lastUptimeMs - lastActionUptimeMs) >= 180L
                        val curDismissThreshold = latestDismissThresholdPx
                        val curRestoreThreshold = latestRestoreThresholdPx
                        val curVelocityThreshold = latestVelocityThresholdPx

                        fun springDismissDragToZero(initialVelY: Float = 0f) {
                            val startY = dismissDragYPx
                            if (startY == 0f) return
                            if (!latestMotionState.animationsEnabled) {
                                dismissDragYPx = 0f
                                return
                            }
                            val settleSpec = ui.motion.SonoraMotionSpecs.miniPlayerSettleSpring(latestMotionState)
                            settleJob?.cancel()
                            settleJob = scope.launch {
                                androidx.compose.animation.core.animate(
                                    initialValue = startY,
                                    targetValue = 0f,
                                    initialVelocity = initialVelY.coerceIn(-900f, 900f),
                                    animationSpec = settleSpec
                                ) { value, _ ->
                                    dismissDragYPx = value
                                }
                            }
                        }

                        when {
                            cancelled -> {
                                springDismissDragToZero()
                            }
                            gestureMode == 0 -> {
                                if (cooldownReady) {
                                    lastActionUptimeMs = lastUptimeMs
                                    performHaptic(HapticFeedbackType.TextHandleMove)
                                    latestOnTapExpand()
                                }
                            }
                            gestureMode == 1 -> {
                                val shouldDismiss = totalDy >= curDismissThreshold ||
                                    (velocity.y >= curVelocityThreshold && totalDy >= curDismissThreshold * 0.35f)
                                if (shouldDismiss && cooldownReady) {
                                    lastActionUptimeMs = lastUptimeMs
                                    performHaptic(HapticFeedbackType.LongPress)
                                    val startY = dismissDragYPx
                                    settleJob?.cancel()
                                    settleJob = scope.launch {
                                        if (latestMotionState.animationsEnabled) {
                                            androidx.compose.animation.core.animate(
                                                initialValue = startY,
                                                targetValue = curDismissThreshold * 1.8f,
                                                animationSpec = tween(115)
                                            ) { value, _ ->
                                                dismissDragYPx = value
                                            }
                                        }
                                        dismissDragYPx = 0f
                                        latestOnDismiss()
                                    }
                                } else {
                                    springDismissDragToZero(velocity.y * 0.25f)
                                }
                            }
                            gestureMode == 2 -> {
                                val shouldRestore = -totalDy >= curRestoreThreshold ||
                                    (-velocity.y >= curVelocityThreshold && -totalDy >= curRestoreThreshold * 0.35f)
                                if (shouldRestore && cooldownReady) {
                                    lastActionUptimeMs = lastUptimeMs
                                    performHaptic(HapticFeedbackType.TextHandleMove)
                                    dismissDragYPx = 0f
                                    latestOnRestoreBar()
                                } else {
                                    springDismissDragToZero(velocity.y * 0.25f)
                                }
                            }
                            gestureMode == 3 -> {
                                // Project fling velocity naturally to snap to the intended left or right safe edge
                                val curMinX = latestMinX
                                val curMaxX = latestMaxX
                                val curMinY = latestMinY
                                val curMaxY = latestMaxY
                                val midX = (curMinX + curMaxX) / 2f
                                val projectedX = offsetXPx + velocity.x * 0.14f
                                val targetEdgeX = if (projectedX >= midX) curMaxX else curMinX
                                val projectedY = (offsetYPx + velocity.y * 0.08f).coerceIn(curMinY, curMaxY)
                                val spanX = (curMaxX - curMinX).coerceAtLeast(1f)
                                val spanY = (curMaxY - curMinY).coerceAtLeast(1f)
                                normalizedX = ((targetEdgeX - curMinX) / spanX).coerceIn(0f, 1f)
                                normalizedY = ((projectedY - curMinY) / spanY).coerceIn(0f, 1f)
                                val startX = offsetXPx
                                val startY = offsetYPx
                                val settleSpec = ui.motion.SonoraMotionSpecs.floatingPipSettleSpring(latestMotionState)
                                settleJob?.cancel()
                                settleJob = scope.launch {
                                    if (latestMotionState.animationsEnabled) {
                                        launch {
                                            androidx.compose.animation.core.animate(
                                                initialValue = startX,
                                                targetValue = targetEdgeX,
                                                initialVelocity = velocity.x.coerceIn(-1600f, 1600f),
                                                animationSpec = settleSpec
                                            ) { value, _ ->
                                                offsetXPx = value
                                            }
                                        }
                                        if (abs(projectedY - startY) > 1f) {
                                            launch {
                                                androidx.compose.animation.core.animate(
                                                    initialValue = startY,
                                                    targetValue = projectedY,
                                                    initialVelocity = velocity.y.coerceIn(-1200f, 1200f),
                                                    animationSpec = settleSpec
                                                ) { value, _ ->
                                                    offsetYPx = value
                                                }
                                            }
                                        }
                                    } else {
                                        offsetXPx = targetEdgeX
                                        offsetYPx = projectedY
                                    }
                                }
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val ny2027Circular = ui.celebration.LocalNewYear2027State.current
            Surface(
                shape = CircleShape,
                color = colors.miniPlayerBackground,
                shadowElevation = 10.dp,
                border = BorderStroke(
                    width = if (ny2027Circular.isSeasonalVisualActive) 1.3.dp else 1.dp,
                    color = if (ny2027Circular.isSeasonalVisualActive) {
                        ui.celebration.NewYear2027Palette.ChampagneGold.copy(alpha = 0.72f)
                    } else {
                        colors.accentStrong.copy(alpha = 0.55f)
                    }
                ),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    // Radial playback progress ring (isolated scope so 4Hz position ticks never
                    // recompose the draggable medallion container or artwork)
                    CircularMiniPlayerProgressRing(
                        fallbackProgress = fallbackProgress,
                        playbackInfoFlow = playbackInfoFlow,
                        trackColor = colors.cardBorder.copy(alpha = 0.45f),
                        accentColor = if (ny2027Circular.isSeasonalVisualActive) {
                            ui.celebration.NewYear2027Palette.BrightGold
                        } else {
                            colors.accentStrong
                        },
                        modifier = Modifier.fillMaxSize().padding(2.dp)
                    )

                    CircularArtwork(
                        song = song,
                        isPlaying = playbackInfo.isPlaying,
                        accentColor = colors.accentStrong,
                        shadowElevation = 2.dp,
                        modifier = Modifier.size(48.dp)
                    )

                    // Subtle play/pause status or swipe-down dismiss indicator badge
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(2.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(
                                if (isDraggingDownToDismiss) Color(0xFFD94A4A) else colors.accentStrong
                            )
                            .border(1.dp, colors.miniPlayerBackground, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when {
                                isDraggingDownToDismiss -> Icons.Rounded.KeyboardArrowDown
                                playbackInfo.isPlaying -> Icons.Rounded.Pause
                                else -> Icons.Rounded.PlayArrow
                            },
                            contentDescription = null,
                            tint = colors.onAccentStrong,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CircularMiniPlayerProgressRing(
    fallbackProgress: Float,
    playbackInfoFlow: StateFlow<PlaybackInfo>?,
    trackColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val liveProgress = if (playbackInfoFlow != null) {
        val liveInfo by playbackInfoFlow.collectAsStateWithLifecycle()
        if (liveInfo.durationMs > 0L) {
            (liveInfo.currentPositionMs.toFloat() / liveInfo.durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            fallbackProgress
        }
    } else {
        fallbackProgress
    }
    Canvas(modifier = modifier) {
        val strokePx = 3.dp.toPx()
        val inset = strokePx / 2f
        val arcSize = Size(size.width - strokePx, size.height - strokePx)
        drawArc(
            color = trackColor,
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )
        drawArc(
            color = accentColor,
            startAngle = -90f,
            sweepAngle = 360f * liveProgress,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )
    }
}

/**
 * Compact, non-intrusive persistent restore pill displayed when the user dismisses the
 * mini-player UI (Stage 2) while audio playback continues in the background/service.
 * Tap restores the standard mini-player bar; swipe up opens the full player directly.
 */
@Composable
fun MiniPlayerRestorePill(
    song: Song?,
    isPlaying: Boolean,
    colors: EditorialColors,
    onRestoreMiniPlayer: () -> Unit,
    onOpenFullPlayer: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (song == null) return

    val density = LocalDensity.current
    val performHaptic = rememberMotionAwareHaptic()
    val latestRestore by rememberUpdatedState(onRestoreMiniPlayer)
    val latestOpenFull by rememberUpdatedState(onOpenFullPlayer)
    val swipeUpThresholdPx = with(density) { 36.dp.toPx() }

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics {
                contentDescription = "Restore mini-player for ${song.title}. Tap to restore, swipe up to open full player."
                customActions = listOf(
                    CustomAccessibilityAction("Restore mini-player") {
                        latestRestore()
                        true
                    },
                    CustomAccessibilityAction("Open full music player") {
                        latestOpenFull()
                        true
                    }
                )
            }
            .pointerInput(swipeUpThresholdPx) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    var totalDx = 0f
                    var totalDy = 0f
                    var lockedUp = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val delta = change.positionChange()
                        totalDx += delta.x
                        totalDy += delta.y
                        if (!lockedUp && -totalDy > touchSlop && abs(totalDy) > abs(totalDx) * 1.25f) {
                            lockedUp = true
                        }
                        if (lockedUp) {
                            change.consume()
                        }
                    }
                    if (lockedUp && -totalDy >= swipeUpThresholdPx) {
                        performHaptic(HapticFeedbackType.TextHandleMove)
                        latestOpenFull()
                    }
                }
            }
            .testTag("mini_player_restore_pill"),
        contentAlignment = Alignment.CenterEnd
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = colors.miniPlayerBackground.copy(alpha = 0.94f),
            border = BorderStroke(0.9.dp, colors.accentStrong.copy(alpha = 0.55f)),
            shadowElevation = 6.dp,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable {
                    performHaptic(HapticFeedbackType.TextHandleMove)
                    onRestoreMiniPlayer()
                }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = colors.accentStrong,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isPlaying) "Playing" else "Paused",
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                    color = colors.textPrimary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
