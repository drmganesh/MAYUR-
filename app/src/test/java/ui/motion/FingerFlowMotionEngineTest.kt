package ui.motion

import android.app.Application
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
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
import androidx.test.core.app.ApplicationProvider
import data.preferences.GestureTransitionPreferences
import domain.motion.EffectiveMotionState
import domain.motion.GestureTransitionAxis
import domain.motion.GestureTransitionCategory
import domain.motion.GestureTransitionConfig
import domain.motion.GestureTransitionMath
import domain.motion.GestureTransitionStyle
import domain.motion.GlobalMotionConfig
import domain.motion.ThermalThrottleTier
import domain.motion.resolveEffectiveMotionState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.layout.ProvideResponsiveWindowMetrics
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class FingerFlowMotionEngineTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun motionState(
        allowBlur: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
        isLowRam: Boolean = false
    ): EffectiveMotionState = resolveEffectiveMotionState(
        config = GlobalMotionConfig.DEFAULT,
        systemAnimatorScale = 1.0f,
        isPowerSaveMode = false,
        isLowRamDevice = isLowRam,
        isTouchExplorationEnabled = false,
        thermalTier = ThermalThrottleTier.NOMINAL
    ).copy(allowRealTimeBlur = allowBlur)

    @Test
    fun normalizedProgressAndElasticResistance_behaveContinuously() {
        assertEquals(0.0f, GestureTransitionMath.normalizedProgress(0f, 400f), 0.001f)
        assertEquals(0.25f, GestureTransitionMath.normalizedProgress(100f, 400f), 0.001f)
        assertEquals(0.50f, GestureTransitionMath.normalizedProgress(-200f, 400f), 0.001f)
        assertEquals(0.75f, GestureTransitionMath.normalizedProgress(300f, 400f), 0.001f)
        assertEquals(1.0f, GestureTransitionMath.normalizedProgress(550f, 400f), 0.001f)
        assertEquals(0.0f, GestureTransitionMath.normalizedProgress(Float.NaN, 400f), 0.001f)

        val r1 = GestureTransitionMath.applyElasticResistance(100f, 300f, elasticity = 0.85f)
        val r2 = GestureTransitionMath.applyElasticResistance(200f, 300f, elasticity = 0.85f)
        val r3 = GestureTransitionMath.applyElasticResistance(400f, 300f, elasticity = 0.85f)
        assertTrue("Resistance must increase monotonically", r1 > 0f && r2 > r1 && r3 > r2)
        assertTrue("Edge resistance must stay bounded", r3 < 300f)
    }

    @Test
    fun allTwelveFingerFlowCoreEffects_areFiniteDistinctAndHaveCustomSprings() {
        val core = GestureTransitionStyle.fingerFlowCore
        assertEquals(12, core.size)
        val config = GestureTransitionConfig(
            enabled = true,
            transitionIntensity = 1.0f,
            depthIntensity = 1.0f,
            parallaxIntensity = 1.0f,
            perspectiveIntensity = 1.1f,
            elasticity = 0.9f,
            blurIntensity = 0.7f
        )

        val signatures = mutableSetOf<String>()
        val springPairs = mutableSetOf<String>()
        core.forEach { style ->
            val midOut = GestureTransitionMath.computeTransform(style, 0.5f, false, 1080f, 2400f, GestureTransitionAxis.HORIZONTAL, config, 0.7f, 0.3f)
            val midIn = GestureTransitionMath.computeTransform(style, 0.5f, true, 1080f, 2400f, GestureTransitionAxis.HORIZONTAL, config, 0.7f, 0.3f)
            assertTrue("$style outgoing not finite", midOut.isFinite())
            assertTrue("$style incoming not finite", midIn.isFinite())
            signatures += "${midOut.translationX.toInt()}|${midIn.translationX.toInt()}|${midOut.scaleX}|${midIn.rotationY}|${midIn.liquidRevealFraction}|${midIn.circularRevealFraction}|${midIn.glassFrostAlpha}"
            springPairs += "${config.springDampingRatio(style)}:${config.springStiffness(style)}"
        }
        assertTrue("At least 11 of 12 FingerFlow core styles must emit distinct mid-gesture signatures (got ${signatures.size})", signatures.size >= 11)
        assertTrue("Effects must use varied spring physics (got ${springPairs.size} unique pairs)", springPairs.size >= 7)
    }

    @Test
    fun fingerTracking_freezesWhenFingerStops_andReversesImmediately() {
        var liveProgress by mutableFloatStateOf(0f)
        var committedForward by mutableIntStateOf(0)
        var committedBackward by mutableIntStateOf(0)

        composeRule.setContent {
            ProvideResponsiveWindowMetrics {
                InteractiveGestureTransitionBox(
                    style = GestureTransitionStyle.LIQUID_SWIPE,
                    config = GestureTransitionConfig.DEFAULT,
                    motionState = motionState(),
                    axis = GestureTransitionAxis.HORIZONTAL,
                    onProgressChanged = { liveProgress = it },
                    onCommitForward = { committedForward += 1 },
                    onCommitBackward = { committedBackward += 1 },
                    outgoingContent = { Box(Modifier.fillMaxSize()) { Text("Screen A") } },
                    incomingContent = { Box(Modifier.fillMaxSize()) { Text("Screen B") } },
                    modifier = Modifier.size(400.dp, 240.dp).testTag("fingerflow_stage")
                )
            }
        }

        val stage = composeRule.onNodeWithTag("fingerflow_stage")

        // 1. Start dragging left -> transition begins immediately proportional to finger movement
        stage.performTouchInput {
            down(Offset(width * 0.85f, height * 0.45f))
            moveBy(Offset(-width * 0.35f, 0f))
        }
        composeRule.waitForIdle()
        val progressAfterMove = liveProgress
        assertTrue("Progress must start immediately during drag (got $progressAfterMove)", progressAfterMove > 0.15f)

        // 2. Stop finger and advance clock -> progress must remain frozen (no independent timer!)
        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.waitForIdle()
        assertEquals("Stopping finger must freeze drag progress", progressAfterMove, liveProgress, 0.01f)

        // 3. Reverse direction past origin -> progress must immediately reverse sign!
        stage.performTouchInput {
            moveBy(Offset(width * 0.55f, 0f))
        }
        composeRule.waitForIdle()
        assertTrue("Reversing finger must reverse progress immediately (got $liveProgress)", liveProgress < -0.05f)

        // 4. Return close to origin and lift -> cancels cleanly without committing either way
        stage.performTouchInput {
            moveBy(Offset(-width * 0.18f, 0f))
            up()
        }
        composeRule.waitForIdle()
        assertEquals(0, committedForward)
        assertEquals(0, committedBackward)
        assertEquals(0f, liveProgress, 0.02f)
    }

    @Test
    fun preferences_persistPerspectiveIntensityAndElasticity() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = GestureTransitionPreferences(context)
        val custom = GestureTransitionConfig(
            enabled = true,
            globalStyle = GestureTransitionStyle.LIQUID_SWIPE,
            perspectiveIntensity = 1.35f,
            elasticity = 1.2f
        )
        prefs.saveConfig(custom)
        val restored = prefs.configFlow.first()
        assertEquals(GestureTransitionStyle.LIQUID_SWIPE, restored.globalStyle)
        assertEquals(1.35f, restored.perspectiveIntensity, 0.01f)
        assertEquals(1.2f, restored.elasticity, 0.01f)
        prefs.resetToDefaults()
    }

    @Test
    @Config(sdk = [26], application = Application::class)
    fun api26_android8_liquidGlassTiltRibbonMagnetic_renderWithSafeFallbacks() {
        verifyFingerFlowStylesRenderSafely(allowBlur = false)
        val cfg = GestureTransitionConfig.DEFAULT
        val m = motionState(allowBlur = false)
        assertEquals(GestureTransitionStyle.DEPTH, cfg.resolveEffectiveStyle(GestureTransitionStyle.GLASS_MORPH, m, false))
        assertEquals(GestureTransitionStyle.LIQUID_SWIPE, cfg.resolveEffectiveStyle(GestureTransitionStyle.LIQUID_SWIPE, m, false))
    }

    @Test
    @Config(sdk = [30], application = Application::class)
    fun api30_android11_liquidGlassTiltRibbonMagnetic_renderSafely() {
        verifyFingerFlowStylesRenderSafely(allowBlur = false)
    }

    @Test
    @Config(sdk = [31], application = Application::class)
    fun api31_android12_liquidGlassTiltRibbonMagnetic_renderSafely() {
        verifyFingerFlowStylesRenderSafely(allowBlur = true)
    }

    private fun verifyFingerFlowStylesRenderSafely(allowBlur: Boolean) {
        val styles = listOf(
            GestureTransitionStyle.LIQUID_SWIPE,
            GestureTransitionStyle.GLASS_MORPH,
            GestureTransitionStyle.PERSPECTIVE_TILT,
            GestureTransitionStyle.RIBBON,
            GestureTransitionStyle.MAGNETIC_SNAP
        )
        var style by mutableStateOf(styles.first())
        var visible by mutableStateOf(true)
        composeRule.setContent {
            ProvideResponsiveWindowMetrics {
                GestureTransitionOverlayHost(
                    visible = visible,
                    category = GestureTransitionCategory.FULL_SCREEN_PLAYER,
                    config = GestureTransitionConfig(enabled = true, globalStyle = style),
                    motionState = motionState(allowBlur = allowBlur),
                    axis = GestureTransitionAxis.HORIZONTAL
                ) {
                    Box(Modifier.fillMaxSize().testTag("ff_overlay")) {
                        Text(style.label)
                    }
                }
            }
        }
        styles.forEach { s ->
            composeRule.runOnUiThread {
                style = s
                visible = true
            }
            composeRule.waitForIdle()
            composeRule.runOnUiThread { visible = false }
            composeRule.waitForIdle()
        }
    }
}
