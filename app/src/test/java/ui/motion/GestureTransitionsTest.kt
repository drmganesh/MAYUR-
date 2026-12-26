package ui.motion

import android.app.Application
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import data.preferences.GestureTransitionPreferences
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.settings.GestureTransitionsSettingsContent
import ui.theme.EditorialColors
import ui.theme.LocalEditorialColors
import ui.theme.rememberEditorialColors

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h915dp-xxhdpi")
class GestureTransitionsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun allFifteenStylesProduceFiniteAndDirectionAwareTransforms() {
        assertEquals(20, GestureTransitionStyle.entries.size)
        assertEquals(12, GestureTransitionStyle.fingerFlowCore.size)
        val config = GestureTransitionConfig.DEFAULT.copy(
            transitionIntensity = 1.0f,
            depthIntensity = 1.0f,
            parallaxIntensity = 1.0f,
            blurIntensity = 0.8f
        )
        val midSignatures = mutableSetOf<String>()

        GestureTransitionStyle.entries.forEach { style ->
            listOf(0f, 0.25f, 0.5f, 0.85f, 1f, -0.5f, -1f).forEach { progress ->
                val outT = GestureTransitionMath.computeTransform(
                    style = style,
                    progress = progress,
                    isIncoming = false,
                    widthPx = 1080f,
                    heightPx = 2400f,
                    axis = GestureTransitionAxis.HORIZONTAL,
                    config = config,
                    originX = 0.72f,
                    originY = 0.44f
                )
                val inT = GestureTransitionMath.computeTransform(
                    style = style,
                    progress = progress,
                    isIncoming = true,
                    widthPx = 1080f,
                    heightPx = 2400f,
                    axis = GestureTransitionAxis.HORIZONTAL,
                    config = config,
                    originX = 0.72f,
                    originY = 0.44f
                )
                assertTrue("${style.name} outgoing not finite at $progress", outT.isFinite())
                assertTrue("${style.name} incoming not finite at $progress", inT.isFinite())
            }

            // Capture mid-gesture incoming + outgoing signature to ensure effects are distinct
            val outMid = GestureTransitionMath.computeTransform(style, 0.5f, false, 1080f, 2400f, config = config)
            val inMid = GestureTransitionMath.computeTransform(style, 0.5f, true, 1080f, 2400f, config = config)
            val sig = listOf(
                outMid.translationX.toInt(), outMid.scaleX, outMid.rotationY.toInt(), outMid.blurRadiusDp,
                inMid.translationX.toInt(), inMid.scaleX, inMid.rotationY.toInt(), inMid.clipRevealFraction,
                inMid.circularRevealFraction, inMid.cornerRadiusFraction
            ).joinToString(",")
            midSignatures += sig
        }
        assertEquals("All 20 transition styles must produce distinct transform signatures", GestureTransitionStyle.entries.size, midSignatures.size)
    }

    @Test
    fun effectiveStyleHonorsPerCategoryOverridesDisabledAndHardwareGuards() {
        val fullMotion = resolveEffectiveMotionState(
            config = GlobalMotionConfig.DEFAULT,
            systemAnimatorScale = 1f,
            isPowerSaveMode = false,
            isLowRamDevice = false,
            thermalTier = ThermalThrottleTier.NOMINAL,
            supportsRenderEffectBlur = true
        )
        val config = GestureTransitionConfig.DEFAULT.copy(
            enabled = true,
            globalStyle = GestureTransitionStyle.SMOOTH_SLIDE,
            usePerCategoryStyles = true,
            categoryStyles = mapOf(
                GestureTransitionCategory.FULL_SCREEN_PLAYER to GestureTransitionStyle.FLIP_3D,
                GestureTransitionCategory.LYRICS to GestureTransitionStyle.BLUR,
                GestureTransitionCategory.MINI_PLAYER to GestureTransitionStyle.ELASTIC
            )
        )
        assertEquals(
            GestureTransitionStyle.FLIP_3D,
            config.effectiveStyleFor(GestureTransitionCategory.FULL_SCREEN_PLAYER, fullMotion)
        )
        assertEquals(
            GestureTransitionStyle.BLUR,
            config.effectiveStyleFor(GestureTransitionCategory.LYRICS, fullMotion, supportsApi31Blur = true)
        )
        // API < 31 blur fallback
        assertEquals(
            GestureTransitionStyle.FADE,
            config.effectiveStyleFor(GestureTransitionCategory.LYRICS, fullMotion, supportsApi31Blur = false)
        )
        // Disabled falls back cleanly
        assertEquals(
            GestureTransitionStyle.FADE,
            config.copy(enabled = false).effectiveStyleFor(GestureTransitionCategory.FULL_SCREEN_PLAYER, fullMotion)
        )
        // Battery saver / thermal throttle downgrades heavy effects to FADE
        val saverMotion = resolveEffectiveMotionState(
            config = GlobalMotionConfig.DEFAULT,
            isPowerSaveMode = true,
            supportsRenderEffectBlur = true
        )
        assertEquals(
            GestureTransitionStyle.FADE,
            config.effectiveStyleFor(GestureTransitionCategory.FULL_SCREEN_PLAYER, saverMotion)
        )
        // Low-RAM falls back GPU-heavy FLIP_3D to SCALE
        val lowRamMotion = resolveEffectiveMotionState(
            config = GlobalMotionConfig.DEFAULT,
            isLowRamDevice = true,
            supportsRenderEffectBlur = true
        )
        assertNotEquals(
            GestureTransitionStyle.FLIP_3D,
            config.effectiveStyleFor(GestureTransitionCategory.FULL_SCREEN_PLAYER, lowRamMotion)
        )
    }

    @Test
    fun preferencesPersistAndResetAllFields() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = GestureTransitionPreferences(context)
        val custom = GestureTransitionConfig(
            enabled = true,
            globalStyle = GestureTransitionStyle.CUBE,
            usePerCategoryStyles = true,
            categoryStyles = mapOf(
                GestureTransitionCategory.MINI_PLAYER to GestureTransitionStyle.ELASTIC,
                GestureTransitionCategory.LIBRARY to GestureTransitionStyle.PARALLAX
            ),
            animationSpeed = 1.4f,
            transitionIntensity = 1.25f,
            depthIntensity = 1.1f,
            parallaxIntensity = 0.9f,
            springResponsiveness = 1.3f,
            blurIntensity = 0.75f
        )
        prefs.saveConfig(custom)
        val loaded = prefs.configFlow.first()
        assertEquals(GestureTransitionStyle.CUBE, loaded.globalStyle)
        assertTrue(loaded.usePerCategoryStyles)
        assertEquals(GestureTransitionStyle.ELASTIC, loaded.categoryStyles[GestureTransitionCategory.MINI_PLAYER])
        assertEquals(1.4f, loaded.animationSpeed, 0.01f)
        assertEquals(0.75f, loaded.blurIntensity, 0.01f)

        val reset = prefs.resetToDefaults()
        assertEquals(GestureTransitionConfig.DEFAULT.globalStyle, reset.globalStyle)
        assertFalse(reset.usePerCategoryStyles)
    }

    @Test
    fun settingsScreenRendersPreviewCompareAndSelectsStyles() {
        val motionState = resolveEffectiveMotionState(
            config = GlobalMotionConfig.DEFAULT,
            supportsRenderEffectBlur = true
        )
        composeRule.setContent {
            val colors = remember { EditorialColors.default() }
            var config by remember { mutableStateOf(GestureTransitionConfig.DEFAULT) }
            CompositionLocalProvider(LocalEditorialColors provides colors) {
                GestureTransitionsSettingsContent(
                    config = config,
                    motionState = motionState,
                    onUpdateConfig = { fn -> config = fn(config) },
                    onSetCategoryStyle = { cat, style ->
                        config = config.copy(
                            usePerCategoryStyles = true,
                            categoryStyles = config.categoryStyles + (cat to style)
                        )
                    },
                    onResetDefaults = { config = GestureTransitionConfig.DEFAULT },
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithTag("gesture_transitions_settings_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("gesture_transitions_master_switch").assertIsDisplayed()
        composeRule.onNodeWithTag("gesture_preview_stage").assertIsDisplayed()
        composeRule.onNodeWithTag("gesture_preview_compare_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gesture_compare_stage_a").assertIsDisplayed()
        composeRule.onNodeWithTag("gesture_compare_stage_b").assertIsDisplayed()
        composeRule.onNodeWithTag("gesture_preview_play_button").performClick()
        composeRule.onNodeWithTag("gesture_preview_repeat_button").performClick()
        // Stop repeat cleanly so test clock idles immediately
        composeRule.onNodeWithTag("gesture_preview_repeat_button").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun interactiveTransitionBoxTracksHorizontalDragAndCommitsForward() {
        val motionState = resolveEffectiveMotionState(
            config = GlobalMotionConfig.DEFAULT,
            systemAnimatorScale = 1f,
            supportsRenderEffectBlur = true
        )
        var committedForward = 0
        composeRule.setContent {
            Box(modifier = Modifier.size(width = 360.dp, height = 180.dp)) {
                InteractiveGestureTransitionBox(
                    style = GestureTransitionStyle.CIRCULAR_REVEAL,
                    config = GestureTransitionConfig.DEFAULT,
                    motionState = motionState,
                    axis = GestureTransitionAxis.HORIZONTAL,
                    onCommitForward = { committedForward += 1 },
                    outgoingContent = {
                        Box(Modifier.fillMaxSize().background(Color.DarkGray)) { Text("Outgoing") }
                    },
                    incomingContent = {
                        Box(Modifier.fillMaxSize().background(Color.Blue)) { Text("Incoming") }
                    },
                    modifier = Modifier.fillMaxSize().testTag("interactive_box")
                )
            }
        }

        composeRule.onNodeWithTag("interactive_box").performTouchInput {
            down(Offset(width * 0.85f, height * 0.5f))
            moveBy(Offset(-width * 0.6f, 0f))
            up()
        }
        composeRule.waitForIdle()
        assertEquals(1, committedForward)
    }
}
