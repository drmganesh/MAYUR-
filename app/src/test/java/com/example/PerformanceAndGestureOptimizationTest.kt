package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import domain.motion.GlobalMotionConfig
import domain.motion.MotionEffectsLevel
import domain.motion.resolveEffectiveMotionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.motion.FloatingPipLayoutMath
import ui.motion.FloatingPipRectPx
import ui.motion.GestureAxisLock
import ui.motion.MiniPlayerGestureAction
import ui.motion.MiniPlayerGestureMath
import ui.motion.QueueDismissMath
import ui.player.PlayerGestureController
import ui.splash.SplashLogoPreloader

/**
 * Multi-SDK Robolectric verification (Android 8 / API 26 and API 36) covering:
 * - Non-blocking reactive SplashLogoPreloader flow & cache reuse
 * - Full-screen player gesture controller drag settle, pinch cancellation, and zoom clamping
 * - Mini-player axis locking, rubber-band damping, velocity/distance thresholds, and cancellation
 * - Floating video PiP safe clamping and aspect-ratio-preserving pinch zoom
 * - Queue swipe-down dismissal math
 * - Effective motion throttling under Battery Saver, Low-RAM, and Reduced Motion
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36])
class PerformanceAndGestureOptimizationTest {

    private lateinit var app: Application
    private lateinit var testScope: CoroutineScope

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        SplashLogoPreloader.clearCacheForTesting()
    }

    @After
    fun tearDown() {
        testScope.cancel()
        SplashLogoPreloader.clearCacheForTesting()
    }

    @Test
    fun splashLogoPreloader_exposesNonBlockingReactiveFlowAndReusesDecodedBitmap() {
        assertNull("Cold startup must expose null without blocking frame 1", SplashLogoPreloader.peekCached())
        assertNull("logoFlow must start empty before IO decode finishes", SplashLogoPreloader.logoFlow.value)

        val decoded = SplashLogoPreloader.getCachedOrDecode(app)
        assertNotNull("Official MAYUR logo bitmap should decode cleanly", decoded)
        assertSame("logoFlow must emit the exact cached ImageBitmap", decoded, SplashLogoPreloader.logoFlow.value)
        assertSame("Subsequent decode must return cached instance", decoded, SplashLogoPreloader.getCachedOrDecode(app))

        SplashLogoPreloader.clearCacheForTesting()
        assertNull("Clearing cache must also clear logoFlow", SplashLogoPreloader.logoFlow.value)
    }

    @Test
    fun playerGestureController_handlesDragOffsetSettlePinchCancelAndZoomBounds() {
        val controller = PlayerGestureController(app, testScope)

        controller.updateArtworkDragOffset(64f)
        assertEquals(64f, controller.artworkDragOffsetX, 0.001f)

        // Non-animated settle (e.g. Reduced Motion / Battery Saver) snaps cleanly to rest
        controller.settleArtworkDragOffset(animated = false, initialVelocity = 400f)
        assertEquals(0f, controller.artworkDragOffsetX, 0.001f)

        // Multi-touch pinch immediately cancels any active horizontal swipe drag
        controller.updateArtworkDragOffset(-48f)
        controller.setMultiTouchPinchActive(true)
        assertTrue(controller.isMultiTouchPinchActive)
        assertEquals(0f, controller.artworkDragOffsetX, 0.001f)
        controller.setMultiTouchPinchActive(false)
        assertFalse(controller.isMultiTouchPinchActive)

        // Zoom scale clamps strictly to [1.0, 2.2]
        controller.updateZoomScale(5.0f)
        assertEquals(2.2f, controller.artworkZoomScale, 0.001f)
        controller.resetZoom()
        assertEquals(1.0f, controller.artworkZoomScale, 0.001f)
    }

    @Test
    fun miniPlayerGestureMath_locksAxesCleanly_andRespectsThresholdsAndCancellation() {
        val touchSlop = 12f
        assertEquals(
            GestureAxisLock.NONE,
            MiniPlayerGestureMath.resolveAxisLock(totalDx = 8f, totalDy = 6f, touchSlop = touchSlop)
        )
        assertEquals(
            GestureAxisLock.HORIZONTAL,
            MiniPlayerGestureMath.resolveAxisLock(totalDx = -40f, totalDy = 10f, touchSlop = touchSlop)
        )
        assertEquals(
            GestureAxisLock.VERTICAL,
            MiniPlayerGestureMath.resolveAxisLock(totalDx = 8f, totalDy = -32f, touchSlop = touchSlop)
        )

        // Rubber-band damping stays strictly bounded below maxTravelPx
        val damped = MiniPlayerGestureMath.dampedOffset(rawPx = 500f, maxTravelPx = 78f)
        assertTrue("Damped drag offset should stay positive and below max travel", damped > 0f && damped < 78f)

        // Incomplete swipe cancels cleanly
        assertEquals(
            MiniPlayerGestureAction.NONE,
            MiniPlayerGestureMath.resolveDecision(
                axisLock = GestureAxisLock.HORIZONTAL,
                totalDx = -22f,
                totalDy = 0f,
                velocityX = -120f,
                velocityY = 0f,
                horizontalThresholdPx = 52f,
                verticalUpThresholdPx = 32f,
                verticalDownThresholdPx = 36f,
                velocityThresholdPx = 480f
            )
        )

        // High-velocity flick triggers skip even before full distance threshold
        assertEquals(
            MiniPlayerGestureAction.SKIP_NEXT,
            MiniPlayerGestureMath.resolveDecision(
                axisLock = GestureAxisLock.HORIZONTAL,
                totalDx = -24f,
                totalDy = 0f,
                velocityX = -720f,
                velocityY = 0f,
                horizontalThresholdPx = 52f,
                verticalUpThresholdPx = 32f,
                verticalDownThresholdPx = 36f,
                velocityThresholdPx = 480f
            )
        )

        // Vertical swipe up expands; vertical swipe down collapses/dismisses
        assertEquals(
            MiniPlayerGestureAction.EXPAND_FULL_PLAYER,
            MiniPlayerGestureMath.resolveDecision(
                axisLock = GestureAxisLock.VERTICAL,
                totalDx = 0f,
                totalDy = -40f,
                velocityX = 0f,
                velocityY = -200f,
                horizontalThresholdPx = 52f,
                verticalUpThresholdPx = 32f,
                verticalDownThresholdPx = 36f,
                velocityThresholdPx = 480f
            )
        )
        assertEquals(
            MiniPlayerGestureAction.COLLAPSE_OR_DISMISS,
            MiniPlayerGestureMath.resolveDecision(
                axisLock = GestureAxisLock.VERTICAL,
                totalDx = 0f,
                totalDy = 44f,
                velocityX = 0f,
                velocityY = 180f,
                horizontalThresholdPx = 52f,
                verticalUpThresholdPx = 32f,
                verticalDownThresholdPx = 36f,
                velocityThresholdPx = 480f
            )
        )
    }

    @Test
    fun floatingPipLayoutMath_preservesAspectRatioAndClampsWithinSafeArea() {
        val ratio = 16f / 9f
        val baseSize = FloatingPipLayoutMath.resolveSizePx(
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            edgeMarginPx = 36f,
            topMarginPx = 96f,
            bottomMarginPx = 220f,
            videoAspectRatio = ratio,
            requestedWidthFraction = FloatingPipLayoutMath.DEFAULT_WIDTH_FRACTION
        )
        assertEquals(ratio, baseSize.widthPx / baseSize.heightPx, 0.02f)

        val currentRect = FloatingPipRectPx(
            x = 500f,
            y = 1400f,
            width = baseSize.widthPx,
            height = baseSize.heightPx,
            widthFraction = baseSize.effectiveWidthFraction
        )
        val zoomed = FloatingPipLayoutMath.applyPinchZoom(
            currentRect = currentRect,
            zoomFactor = 1.6f,
            panDx = 800f,
            panDy = 1200f,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            edgeMarginPx = 36f,
            topMarginPx = 96f,
            bottomMarginPx = 220f,
            videoAspectRatio = ratio
        )
        assertEquals(ratio, zoomed.width / zoomed.height, 0.02f)
        assertTrue("PiP right edge must stay within safe margin", zoomed.x + zoomed.width <= 1080f - 36f + 0.5f)
        assertTrue("PiP bottom edge must stay within safe margin", zoomed.y + zoomed.height <= 2400f - 220f + 0.5f)
    }

    @Test
    fun queueDismissMath_handlesDistanceAndFlingVelocityCorrectly() {
        assertFalse(
            QueueDismissMath.shouldDismissToPlayer(
                dragDownPx = 0f,
                velocityYPxPerSec = 900f,
                distanceThresholdPx = 140f,
                velocityThresholdPxPerSec = 650f
            )
        )
        assertFalse(
            QueueDismissMath.shouldDismissToPlayer(
                dragDownPx = 60f,
                velocityYPxPerSec = 180f,
                distanceThresholdPx = 140f,
                velocityThresholdPxPerSec = 650f
            )
        )
        assertTrue(
            QueueDismissMath.shouldDismissToPlayer(
                dragDownPx = 50f,
                velocityYPxPerSec = 820f,
                distanceThresholdPx = 140f,
                velocityThresholdPxPerSec = 650f
            )
        )
        assertTrue(
            QueueDismissMath.shouldDismissToPlayer(
                dragDownPx = 150f,
                velocityYPxPerSec = 0f,
                distanceThresholdPx = 140f,
                velocityThresholdPxPerSec = 650f
            )
        )
    }

    @Test
    fun effectiveMotionState_throttlesHeavyEffectsOnLowRamBatterySaverAndReducedMotion() {
        val powerSaveState = resolveEffectiveMotionState(
            config = GlobalMotionConfig.DEFAULT,
            systemAnimatorScale = 1f,
            isPowerSaveMode = true,
            isLowRamDevice = false
        )
        assertTrue(powerSaveState.isPowerSaveMode)
        assertEquals(MotionEffectsLevel.REDUCED_MOTION, powerSaveState.effectiveEffectsLevel)
        assertFalse("Battery Saver must disable decorative motion", powerSaveState.decorativeMotionEnabled)
        assertFalse("Battery Saver must disable large-scale motion", powerSaveState.allowLargeScaleMovement)
        assertFalse("Battery Saver must disable parallax/scale effects", powerSaveState.parallaxAndScaleEnabled)

        val lowRamState = resolveEffectiveMotionState(
            config = GlobalMotionConfig.DEFAULT,
            systemAnimatorScale = 1f,
            isPowerSaveMode = false,
            isLowRamDevice = true
        )
        assertTrue(lowRamState.isLowRamDevice)
        assertEquals(MotionEffectsLevel.REDUCED_MOTION, lowRamState.effectiveEffectsLevel)
        assertFalse("Low-RAM device must disable decorative motion", lowRamState.decorativeMotionEnabled)
        assertFalse("Low-RAM device must disable parallax/scale effects", lowRamState.parallaxAndScaleEnabled)

        val systemOffState = resolveEffectiveMotionState(
            config = GlobalMotionConfig.DEFAULT,
            systemAnimatorScale = 0f,
            isPowerSaveMode = false,
            isLowRamDevice = false
        )
        assertEquals(MotionEffectsLevel.MINIMAL_MOTION, systemOffState.effectiveEffectsLevel)
        assertFalse(systemOffState.decorativeMotionEnabled)
        assertFalse(systemOffState.ambientEffectsEnabled)
    }
}
