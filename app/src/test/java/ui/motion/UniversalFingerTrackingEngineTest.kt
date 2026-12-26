package ui.motion

import android.app.Application
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import domain.motion.AdaptiveGesturePerformanceController
import domain.motion.AdaptiveGesturePerformanceState
import domain.motion.EffectiveMotionState
import domain.motion.GestureEffectTier
import domain.motion.GestureTransitionAxis
import domain.motion.GestureTransitionCategory
import domain.motion.GestureTransitionConfig
import domain.motion.GestureTransitionMath
import domain.motion.GestureTransitionStyle
import domain.motion.GlobalMotionConfig
import domain.motion.ThermalThrottleTier
import domain.motion.resolveEffectiveMotionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.layout.ProvideResponsiveWindowMetrics

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26], application = Application::class)
class UniversalFingerTrackingEngineTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun motion(
        refreshHz: Float = 60f,
        isLowRam: Boolean = false,
        isPowerSave: Boolean = false,
        allowBlur: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    ): EffectiveMotionState = resolveEffectiveMotionState(
        config = GlobalMotionConfig.DEFAULT,
        systemAnimatorScale = 1f,
        isPowerSaveMode = isPowerSave,
        isLowRamDevice = isLowRam,
        isTouchExplorationEnabled = false,
        thermalTier = ThermalThrottleTier.NOMINAL,
        displayRefreshRateHz = refreshHz,
        supportsRenderEffectBlur = allowBlur
    )

    @Test
    fun allTwentyStyles_areClassifiedIntoThreeTiers_andResolveDownSafely() {
        assertTrue(GestureTransitionStyle.SMOOTH_SLIDE in GestureTransitionStyle.level1Universal)
        assertTrue(GestureTransitionStyle.FADE in GestureTransitionStyle.level1Universal)
        assertTrue(GestureTransitionStyle.SCALE in GestureTransitionStyle.level1Universal)
        assertTrue(GestureTransitionStyle.ELASTIC in GestureTransitionStyle.level1Universal)
        assertTrue(GestureTransitionStyle.PARALLAX in GestureTransitionStyle.level1Universal)
        assertTrue(GestureTransitionStyle.ZOOM in GestureTransitionStyle.level1Universal)

        assertTrue(GestureTransitionStyle.FLIP_3D in GestureTransitionStyle.level2Enhanced)
        assertTrue(GestureTransitionStyle.CUBE in GestureTransitionStyle.level2Enhanced)
        assertTrue(GestureTransitionStyle.PERSPECTIVE_TILT in GestureTransitionStyle.level2Enhanced)
        assertTrue(GestureTransitionStyle.CARD_STACK in GestureTransitionStyle.level2Enhanced)
        assertTrue(GestureTransitionStyle.DEPTH in GestureTransitionStyle.level2Enhanced)
        assertTrue(GestureTransitionStyle.CIRCULAR_REVEAL in GestureTransitionStyle.level2Enhanced)

        assertTrue(GestureTransitionStyle.LIQUID_SWIPE in GestureTransitionStyle.level3Advanced)
        assertTrue(GestureTransitionStyle.RIBBON in GestureTransitionStyle.level3Advanced)
        assertTrue(GestureTransitionStyle.GLASS_MORPH in GestureTransitionStyle.level3Advanced)
        assertTrue(GestureTransitionStyle.BLUR in GestureTransitionStyle.level3Advanced)

        val total = GestureTransitionStyle.level1Universal.size +
            GestureTransitionStyle.level2Enhanced.size +
            GestureTransitionStyle.level3Advanced.size
        assertEquals(GestureTransitionStyle.entries.size, total)

        val cfg = GestureTransitionConfig.DEFAULT
        val fullMotion = motion(allowBlur = true)
        GestureTransitionStyle.entries.forEach { style ->
            val l1 = cfg.resolveEffectiveStyle(style, fullMotion, supportsApi31Blur = true, maxAllowedTier = GestureEffectTier.LEVEL_1_UNIVERSAL)
            assertEquals("$style must step down to Level 1 under Level 1 ceiling", GestureEffectTier.LEVEL_1_UNIVERSAL, l1.effectTier)
            val mid = GestureTransitionMath.computeTransform(l1, 0.5f, true, 1080f, 2400f, GestureTransitionAxis.HORIZONTAL, cfg)
            assertTrue("$l1 transform must remain finite", mid.isFinite())
        }
    }

    @Test
    fun adaptivePerformanceController_downgradesOnJank_ignoresOutliers_andRecovers() {
        val controller = AdaptiveGesturePerformanceController(windowSize = 24)
        controller.updateBaseline(
            AdaptiveGesturePerformanceState.baselineForDevice(
                sdkInt = 35,
                isLowRamDevice = false,
                isPowerSaveMode = false,
                thermalTier = ThermalThrottleTier.NOMINAL,
                allowRealTimeBlur = true,
                displayRefreshRateHz = 60f
            )
        )
        assertEquals(GestureEffectTier.LEVEL_3_ADVANCED, controller.currentState.maxAllowedTier)

        // Single huge pause (e.g. app backgrounded) must be ignored
        controller.recordFrameDeltaMs(1200f)
        assertEquals(GestureEffectTier.LEVEL_3_ADVANCED, controller.currentState.maxAllowedTier)

        // Sustained jank on 60Hz (30ms frames) downgrades LEVEL_3 -> LEVEL_2
        repeat(5) { controller.recordFrameDeltaMs(30f) }
        assertEquals(GestureEffectTier.LEVEL_2_ENHANCED, controller.currentState.maxAllowedTier)
        assertTrue(controller.currentState.isDegraded)

        // Sustained jank again downgrades LEVEL_2 -> LEVEL_1 (perspective simplified, finger tracking stays 1:1)
        repeat(5) { controller.recordFrameDeltaMs(32f) }
        assertEquals(GestureEffectTier.LEVEL_1_UNIVERSAL, controller.currentState.maxAllowedTier)
        assertTrue(controller.currentState.shouldSimplifyPerspective)
        assertEquals(0f, controller.currentState.blurBudgetScale, 0.001f)

        // Sustained smooth frames recover upward gradually (hysteresis)
        repeat(24) { controller.recordFrameDeltaMs(16.0f) }
        assertTrue(controller.currentState.maxAllowedTier.rank >= GestureEffectTier.LEVEL_2_ENHANCED.rank)
        repeat(24) { controller.recordFrameDeltaMs(16.0f) }
        assertEquals(GestureEffectTier.LEVEL_3_ADVANCED, controller.currentState.maxAllowedTier)
        assertFalse(controller.currentState.isDegraded)
    }

    @Test
    fun adaptiveBaseline_respectsLowRamAndHighRefreshRate() {
        val lowRam = AdaptiveGesturePerformanceState.baselineForDevice(
            sdkInt = 26,
            isLowRamDevice = true,
            isPowerSaveMode = false,
            thermalTier = ThermalThrottleTier.NOMINAL,
            allowRealTimeBlur = false,
            displayRefreshRateHz = 60f
        )
        assertEquals(GestureEffectTier.LEVEL_1_UNIVERSAL, lowRam.maxAllowedTier)
        assertTrue(lowRam.shouldSimplifyPerspective)
        assertEquals(0f, lowRam.blurBudgetScale, 0.001f)

        val hz120 = AdaptiveGesturePerformanceState.baselineForDevice(
            sdkInt = 35,
            isLowRamDevice = false,
            isPowerSaveMode = false,
            thermalTier = ThermalThrottleTier.NOMINAL,
            allowRealTimeBlur = true,
            displayRefreshRateHz = 120f
        )
        assertEquals(GestureEffectTier.LEVEL_3_ADVANCED, hz120.maxAllowedTier)
        assertEquals(8.33f, hz120.targetFrameBudgetMs, 0.1f)
    }

    @Test
    @Config(sdk = [26], application = Application::class)
    fun api26_android8_fullInteractiveTrackingAndUniversalEdgeSwipeBack() {
        verifyEdgeSwipeBackAndTracking(allowBlur = false, tier = GestureEffectTier.LEVEL_1_UNIVERSAL)
    }

    @Test
    @Config(sdk = [28], application = Application::class)
    fun api28_android9_trackingAndEdgeSwipeBack() {
        verifyEdgeSwipeBackAndTracking(allowBlur = false, tier = GestureEffectTier.LEVEL_2_ENHANCED)
    }

    @Test
    @Config(sdk = [29], application = Application::class)
    fun api29_android10_reversalAndCancellation() {
        verifyStopFreezeAndReversal(allowBlur = false)
    }

    @Test
    @Config(sdk = [30], application = Application::class)
    fun api30_android11_smoothnessAndStability() {
        verifyEdgeSwipeBackAndTracking(allowBlur = false, tier = GestureEffectTier.LEVEL_2_ENHANCED)
    }

    @Test
    @Config(sdk = [31], application = Application::class)
    fun api31_android12_navigationAndGestureIntegration() {
        verifyEdgeSwipeBackAndTracking(allowBlur = true, tier = GestureEffectTier.LEVEL_3_ADVANCED)
    }

    @Test
    @Config(sdk = [33], application = Application::class)
    fun api33_android13_trackingAndLifecycle() {
        verifyStopFreezeAndReversal(allowBlur = true)
    }

    @Test
    @Config(sdk = [34], application = Application::class)
    fun api34_android14_responsiveGestureBehaviour() {
        verifyEdgeSwipeBackAndTracking(allowBlur = true, tier = GestureEffectTier.LEVEL_3_ADVANCED)
    }

    @Test
    @Config(sdk = [35], application = Application::class)
    fun api35_android15_fullSupportedTransitionExperience() {
        verifyEdgeSwipeBackAndTracking(allowBlur = true, tier = GestureEffectTier.LEVEL_3_ADVANCED)
    }

    @Test
    @Config(sdk = [36], application = Application::class)
    fun api36_android16_fullSupportedTransitionExperience() {
        verifyEdgeSwipeBackAndTracking(allowBlur = true, tier = GestureEffectTier.LEVEL_3_ADVANCED)
    }

    private fun verifyEdgeSwipeBackAndTracking(allowBlur: Boolean, tier: GestureEffectTier) {
        var dismissed by mutableIntStateOf(0)
        var visible by mutableStateOf(true)
        val adaptive = AdaptiveGesturePerformanceState(
            maxAllowedTier = tier,
            blurBudgetScale = if (allowBlur) 1f else 0f,
            shouldSimplifyPerspective = tier == GestureEffectTier.LEVEL_1_UNIVERSAL
        )

        composeRule.setContent {
            ProvideResponsiveWindowMetrics {
                CompositionLocalProvider(LocalAdaptiveGestureState provides adaptive) {
                    GestureTransitionOverlayHost(
                        visible = visible,
                        category = GestureTransitionCategory.SETTINGS,
                        config = GestureTransitionConfig(enabled = true, globalStyle = GestureTransitionStyle.LIQUID_SWIPE),
                        motionState = motion(allowBlur = allowBlur),
                        axis = GestureTransitionAxis.HORIZONTAL,
                        onSwipeBackDismiss = {
                            dismissed += 1
                            visible = false
                        },
                        modifier = Modifier.size(360.dp, 640.dp).testTag("universal_overlay")
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            Text("Settings Overlay")
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Short edge swipe (< 34%) snaps back without dismissing
        composeRule.onNodeWithTag("universal_overlay").performTouchInput {
            down(Offset(8f, height * 0.5f))
            moveBy(Offset(width * 0.16f, 0f))
            up()
        }
        composeRule.waitForIdle()
        assertEquals("Short edge swipe must not dismiss", 0, dismissed)
        assertTrue(visible)

        // 2. Full edge swipe (>= 34%) dismisses smoothly on ALL Android versions 8–16
        composeRule.onNodeWithTag("universal_overlay").performTouchInput {
            down(Offset(8f, height * 0.5f))
            moveBy(Offset(width * 0.28f, 0f))
            moveBy(Offset(width * 0.28f, 0f))
            up()
        }
        composeRule.waitForIdle()
        assertEquals("Full left-edge swipe must dismiss overlay", 1, dismissed)
        assertFalse(visible)
    }

    private fun verifyStopFreezeAndReversal(allowBlur: Boolean) {
        var liveProgress by mutableFloatStateOf(0f)
        var committedForward by mutableIntStateOf(0)
        var committedBackward by mutableIntStateOf(0)
        val adaptive = AdaptiveGesturePerformanceState(
            maxAllowedTier = if (allowBlur) GestureEffectTier.LEVEL_3_ADVANCED else GestureEffectTier.LEVEL_1_UNIVERSAL,
            blurBudgetScale = if (allowBlur) 1f else 0f
        )

        composeRule.setContent {
            ProvideResponsiveWindowMetrics {
                CompositionLocalProvider(LocalAdaptiveGestureState provides adaptive) {
                    InteractiveGestureTransitionBox(
                        style = GestureTransitionStyle.RIBBON,
                        config = GestureTransitionConfig.DEFAULT,
                        motionState = motion(allowBlur = allowBlur),
                        axis = GestureTransitionAxis.HORIZONTAL,
                        onProgressChanged = { liveProgress = it },
                        onCommitForward = { committedForward += 1 },
                        onCommitBackward = { committedBackward += 1 },
                        outgoingContent = { Box(Modifier.fillMaxSize()) { Text("A") } },
                        incomingContent = { Box(Modifier.fillMaxSize()) { Text("B") } },
                        modifier = Modifier.size(360.dp, 240.dp).testTag("universal_stage")
                    )
                }
            }
        }

        val stage = composeRule.onNodeWithTag("universal_stage")
        stage.performTouchInput {
            down(Offset(width * 0.85f, height * 0.5f))
            moveBy(Offset(-width * 0.30f, 0f))
        }
        composeRule.waitForIdle()
        val paused = liveProgress
        assertTrue("Drag must track finger immediately (got $paused)", paused > 0.12f)

        composeRule.mainClock.advanceTimeBy(450L)
        composeRule.waitForIdle()
        assertEquals("Drag progress must freeze when finger stops", paused, liveProgress, 0.01f)

        stage.performTouchInput {
            moveBy(Offset(width * 0.52f, 0f))
        }
        composeRule.waitForIdle()
        assertTrue("Reversing finger must immediately reverse progress (got $liveProgress)", liveProgress < -0.05f)

        stage.performTouchInput {
            moveBy(Offset(-width * 0.18f, 0f))
            up()
        }
        composeRule.waitForIdle()
        assertEquals(0, committedForward)
        assertEquals(0, committedBackward)
    }
}
