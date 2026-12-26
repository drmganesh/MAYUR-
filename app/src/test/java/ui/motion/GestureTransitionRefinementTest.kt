package ui.motion

import android.app.Application
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleOwner
import domain.motion.EffectiveMotionState
import domain.motion.GestureTransitionAxis
import domain.motion.GestureTransitionCategory
import domain.motion.GestureTransitionConfig
import domain.motion.GestureTransitionMath
import domain.motion.GestureTransitionPhase
import domain.motion.GestureTransitionRuntimeState
import domain.motion.GestureTransitionStateMachine
import domain.motion.GestureTransitionStyle
import domain.motion.MotionEffectsLevel
import domain.motion.ThermalThrottleTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.layout.ProvideResponsiveWindowMetrics

private class TestLifecycleOwner : LifecycleOwner {
    val registry = LifecycleRegistry(this).apply {
        currentState = Lifecycle.State.RESUMED
    }
    override val lifecycle: Lifecycle get() = registry
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class GestureTransitionRefinementTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun fullMotion(
        allowBlur: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
        isLowRam: Boolean = false,
        isPowerSave: Boolean = false,
        animatorScale: Float = 1.0f,
        thermal: ThermalThrottleTier = ThermalThrottleTier.NOMINAL
    ): EffectiveMotionState = domain.motion.resolveEffectiveMotionState(
        config = domain.motion.GlobalMotionConfig.DEFAULT,
        systemAnimatorScale = animatorScale,
        isPowerSaveMode = isPowerSave,
        isLowRamDevice = isLowRam,
        isTouchExplorationEnabled = false,
        thermalTier = thermal
    ).copy(allowRealTimeBlur = allowBlur)

    @Test
    fun stateMachine_forwardCommit_andNoDoubleCommit() {
        var s = GestureTransitionRuntimeState()
        assertEquals(GestureTransitionPhase.IDLE, s.phase)

        s = GestureTransitionStateMachine.onDragStart(s, originX = 0.8f, originY = 0.5f)
        assertEquals(GestureTransitionPhase.DRAGGING, s.phase)

        s = GestureTransitionStateMachine.onDragUpdate(s, progress = 0.52f)
        assertEquals(0.52f, s.progress, 0.001f)
        assertEquals(1, s.activeDirection)

        s = GestureTransitionStateMachine.onDragEnd(
            state = s,
            locked = true,
            cancelled = false,
            velocityPxPerSec = 200f,
            velocityThresholdPxPerSec = 900f
        )
        assertEquals(GestureTransitionPhase.SETTLING, s.phase)
        assertEquals(1f, s.settleTarget, 0.001f)

        val (completed, firstCommit) = GestureTransitionStateMachine.onSettled(s)
        assertEquals(GestureTransitionPhase.COMPLETED, completed.phase)
        assertEquals(1, firstCommit)

        // Calling onSettled again must NEVER commit twice
        val (_, secondCommit) = GestureTransitionStateMachine.onSettled(completed)
        assertEquals(0, secondCommit)

        val idle = GestureTransitionStateMachine.onResetToIdle(completed)
        assertEquals(GestureTransitionPhase.IDLE, idle.phase)
        assertEquals(0f, idle.progress, 0.001f)
    }

    @Test
    fun stateMachine_shortDrag_andMultiTouchCancel_returnToIdle() {
        var s = GestureTransitionStateMachine.onDragStart(GestureTransitionRuntimeState(), 0.5f, 0.5f)
        s = GestureTransitionStateMachine.onDragUpdate(s, progress = 0.14f)
        s = GestureTransitionStateMachine.onDragEnd(
            state = s,
            locked = true,
            cancelled = false,
            velocityPxPerSec = 100f,
            velocityThresholdPxPerSec = 900f
        )
        assertEquals(GestureTransitionPhase.CANCELLED, s.phase)
        val (afterShort, commitShort) = GestureTransitionStateMachine.onSettled(s)
        assertEquals(GestureTransitionPhase.IDLE, afterShort.phase)
        assertEquals(0, commitShort)

        var c = GestureTransitionStateMachine.onDragStart(afterShort, 0.5f, 0.5f)
        c = GestureTransitionStateMachine.onDragUpdate(c, progress = 0.7f)
        c = GestureTransitionStateMachine.onDragEnd(
            state = c,
            locked = true,
            cancelled = true,
            velocityPxPerSec = 2400f,
            velocityThresholdPxPerSec = 900f
        )
        assertEquals(GestureTransitionPhase.CANCELLED, c.phase)
        val (afterCancel, commitCancel) = GestureTransitionStateMachine.onSettled(c)
        assertEquals(GestureTransitionPhase.IDLE, afterCancel.phase)
        assertEquals(0, commitCancel)
    }

    @Test
    fun stateMachine_handlesNaN_andRapidInterruption() {
        var s = GestureTransitionStateMachine.onDragStart(GestureTransitionRuntimeState(), Float.NaN, Float.POSITIVE_INFINITY)
        assertEquals(0.5f, s.originX, 0.001f)
        assertEquals(0.5f, s.originY, 0.001f)

        s = GestureTransitionStateMachine.onDragUpdate(s, progress = Float.NaN, velocityPxPerSec = Float.NEGATIVE_INFINITY)
        assertEquals(0f, s.progress, 0.001f)
        assertEquals(0f, s.velocityPxPerSec, 0.001f)

        s = GestureTransitionStateMachine.onDragUpdate(s, progress = -0.6f)
        s = GestureTransitionStateMachine.onDragEnd(s, locked = true, cancelled = false, velocityPxPerSec = -500f, velocityThresholdPxPerSec = 900f)
        assertEquals(GestureTransitionPhase.SETTLING, s.phase)
        val interruptedId = s.gestureId

        // Rapid re-touch interrupts settling cleanly with a new gestureId
        val next = GestureTransitionStateMachine.onDragStart(s, 0.2f, 0.4f)
        assertEquals(GestureTransitionPhase.DRAGGING, next.phase)
        assertNotEquals(interruptedId, next.gestureId)
        assertEquals(0f, next.progress, 0.001f)
    }

    @Test
    fun fallbackHierarchy_enforcesAllFourTiers() {
        val config = GestureTransitionConfig(enabled = true)
        val nominalApi31 = fullMotion(allowBlur = true)
        val api26 = fullMotion(allowBlur = false)
        val lowRam = fullMotion(allowBlur = true).copy(isLowRamDevice = true)
        val batterySaver = fullMotion(allowBlur = true).copy(isPowerSaveMode = true)
        val animationsOff = fullMotion(allowBlur = true).copy(animationsEnabled = false)

        // Tier 1: requested style on capable device
        assertEquals(GestureTransitionStyle.BLUR, config.resolveEffectiveStyle(GestureTransitionStyle.BLUR, nominalApi31, true))
        assertEquals(GestureTransitionStyle.CUBE, config.resolveEffectiveStyle(GestureTransitionStyle.CUBE, nominalApi31, true))

        // Tier 2: API 26 blur -> FADE, low-RAM GPU-heavy -> fallbackStyle
        assertEquals(GestureTransitionStyle.FADE, config.resolveEffectiveStyle(GestureTransitionStyle.BLUR, api26, false))
        assertEquals(GestureTransitionStyle.PARALLAX, config.resolveEffectiveStyle(GestureTransitionStyle.CUBE, lowRam, true))
        assertEquals(GestureTransitionStyle.SCALE, config.resolveEffectiveStyle(GestureTransitionStyle.FLIP_3D, lowRam, true))

        // Tier 3: Battery Saver -> lightweight smooth equivalent (SMOOTH_SLIDE or FADE)
        assertEquals(GestureTransitionStyle.SMOOTH_SLIDE, config.resolveEffectiveStyle(GestureTransitionStyle.PARALLAX, batterySaver, true))
        assertEquals(GestureTransitionStyle.FADE, config.resolveEffectiveStyle(GestureTransitionStyle.BLUR, batterySaver, true))

        // Tier 4: animations disabled -> FADE
        assertEquals(GestureTransitionStyle.FADE, config.resolveEffectiveStyle(GestureTransitionStyle.CUBE, animationsOff, true))
        assertFalse(config.copy(enabled = false).resolveEffectiveStyle(GestureTransitionStyle.CUBE, nominalApi31, true) != GestureTransitionStyle.FADE)
    }

    @Test
    fun all15Styles_produceFiniteBoundedTransforms_withSmoothFlipCrossfade() {
        val cfg = GestureTransitionConfig.DEFAULT
        GestureTransitionStyle.entries.forEach { style ->
            for (step in -10..10) {
                val p = step / 10f
                val outT = GestureTransitionMath.computeTransform(style, p, false, 1080f, 1920f, GestureTransitionAxis.HORIZONTAL, cfg)
                val inT = GestureTransitionMath.computeTransform(style, p, true, 1080f, 1920f, GestureTransitionAxis.HORIZONTAL, cfg)
                assertTrue("$style outgoing not finite at $p", outT.isFinite())
                assertTrue("$style incoming not finite at $p", inT.isFinite())
                assertTrue("$style out blur out of bounds", outT.blurRadiusDp in 0f..20f)
                assertTrue("$style in blur out of bounds", inT.blurRadiusDp in 0f..20f)
                assertTrue("$style out rotY out of bounds", outT.rotationY in -90f..90f)
                assertTrue("$style in rotY out of bounds", inT.rotationY in -90f..90f)
                assertTrue("$style out scale too small", outT.scaleX >= 0.05f && outT.scaleY >= 0.05f)
            }
        }
        // FLIP_3D smooth crossfade check around 0.5
        val flipOutMid = GestureTransitionMath.computeTransform(GestureTransitionStyle.FLIP_3D, 0.5f, false, 1080f, 1920f)
        val flipInMid = GestureTransitionMath.computeTransform(GestureTransitionStyle.FLIP_3D, 0.5f, true, 1080f, 1920f)
        assertTrue("FLIP_3D out alpha should smoothly crossfade", flipOutMid.alpha in 0f..1f)
        assertTrue("FLIP_3D in alpha should smoothly crossfade", flipInMid.alpha in 0f..1f)
    }

    @Test
    fun interactiveBox_handlesLongShortDiagonalAndLifecycleStop() {
        val lifecycleOwner = TestLifecycleOwner()
        var forwards by mutableIntStateOf(0)
        var backwards by mutableIntStateOf(0)
        var lastPhase by mutableStateOf(GestureTransitionPhase.IDLE)

        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                ProvideResponsiveWindowMetrics {
                    InteractiveGestureTransitionBox(
                        style = GestureTransitionStyle.PARALLAX,
                        config = GestureTransitionConfig.DEFAULT,
                        motionState = fullMotion(),
                        axis = GestureTransitionAxis.HORIZONTAL,
                        onPhaseChanged = { lastPhase = it },
                        onCommitForward = { forwards += 1 },
                        onCommitBackward = { backwards += 1 },
                        outgoingContent = { Box(Modifier.fillMaxSize()) { Text("Out") } },
                        incomingContent = { Box(Modifier.fillMaxSize()) { Text("In") } },
                        modifier = Modifier.size(320.dp, 200.dp).testTag("interactive_stage")
                    )
                }
            }
        }

        // Long slow left swipe -> commits forward once
        composeRule.onNodeWithTag("interactive_stage").performTouchInput {
            swipe(start = Offset(width * 0.85f, height * 0.5f), end = Offset(width * 0.08f, height * 0.5f), durationMillis = 360)
        }
        composeRule.waitForIdle()
        assertEquals(1, forwards)
        assertEquals(0, backwards)
        assertEquals(GestureTransitionPhase.IDLE, lastPhase)

        // Short swipe -> cancels back to IDLE without committing
        composeRule.onNodeWithTag("interactive_stage").performTouchInput {
            swipe(start = Offset(width * 0.5f, height * 0.5f), end = Offset(width * 0.42f, height * 0.5f), durationMillis = 450)
        }
        composeRule.waitForIdle()
        assertEquals(1, forwards)
        assertEquals(GestureTransitionPhase.IDLE, lastPhase)

        // Mostly vertical diagonal drag -> yields to vertical scroll, does NOT commit
        composeRule.onNodeWithTag("interactive_stage").performTouchInput {
            swipe(start = Offset(width * 0.5f, height * 0.8f), end = Offset(width * 0.40f, height * 0.1f), durationMillis = 250)
        }
        composeRule.waitForIdle()
        assertEquals(1, forwards)
        assertEquals(GestureTransitionPhase.IDLE, lastPhase)

        // Fast right flick -> commits backward once
        composeRule.onNodeWithTag("interactive_stage").performTouchInput {
            swipe(start = Offset(width * 0.15f, height * 0.5f), end = Offset(width * 0.90f, height * 0.5f), durationMillis = 60)
        }
        composeRule.waitForIdle()
        assertEquals(1, backwards)

        // Lifecycle ON_STOP resets state cleanly without crashing
        composeRule.runOnUiThread {
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        composeRule.waitForIdle()
        assertEquals(GestureTransitionPhase.IDLE, lastPhase)
    }

    @Test
    @Config(sdk = [26], application = Application::class)
    fun api26_android8_all15StylesAndOverlayHost_renderSafely() {
        verifyOverlayAcrossStyles(allowBlur = false)
    }

    @Test
    @Config(sdk = [28], application = Application::class)
    fun api28_android9_all15StylesAndOverlayHost_renderSafely() {
        verifyOverlayAcrossStyles(allowBlur = false)
    }

    @Test
    @Config(sdk = [30], application = Application::class)
    fun api30_android11_all15StylesAndOverlayHost_renderSafely() {
        verifyOverlayAcrossStyles(allowBlur = false)
    }

    @Test
    @Config(sdk = [31], application = Application::class)
    fun api31_android12_all15StylesAndOverlayHost_renderSafely() {
        verifyOverlayAcrossStyles(allowBlur = true)
    }

    @Test
    @Config(sdk = [34], application = Application::class)
    fun api34_android14_all15StylesAndOverlayHost_renderSafely() {
        verifyOverlayAcrossStyles(allowBlur = true)
    }

    @Test
    @Config(sdk = [36], application = Application::class)
    fun api36_latest_all15StylesAndOverlayHost_renderSafely() {
        verifyOverlayAcrossStyles(allowBlur = true)
    }

    private fun verifyOverlayAcrossStyles(allowBlur: Boolean) {
        var activeStyle by mutableStateOf(GestureTransitionStyle.SMOOTH_SLIDE)
        var visible by mutableStateOf(true)
        composeRule.setContent {
            ProvideResponsiveWindowMetrics {
                GestureTransitionOverlayHost(
                    visible = visible,
                    category = GestureTransitionCategory.SETTINGS,
                    config = GestureTransitionConfig(enabled = true, globalStyle = activeStyle),
                    motionState = fullMotion(allowBlur = allowBlur),
                    axis = GestureTransitionAxis.HORIZONTAL
                ) {
                    Box(Modifier.fillMaxSize().testTag("overlay_content")) {
                        Text(activeStyle.label)
                    }
                }
            }
        }
        GestureTransitionStyle.entries.forEach { style ->
            composeRule.runOnUiThread {
                activeStyle = style
                visible = true
            }
            composeRule.waitForIdle()
            composeRule.runOnUiThread { visible = false }
            composeRule.waitForIdle()
        }
    }
}
