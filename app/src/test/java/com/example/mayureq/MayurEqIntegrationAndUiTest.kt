package com.example.mayureq

import android.app.Application
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import com.example.mayureq.data.MayurEqPreferences
import com.example.mayureq.dsp.MayurAudioEngine
import com.example.mayureq.model.CompressorConfig
import com.example.mayureq.model.GraphicEqConfig
import com.example.mayureq.model.LimiterConfig
import com.example.mayureq.model.MayurEqConfig
import com.example.mayureq.model.MayurEqMode
import com.example.mayureq.model.MayurEqPreset
import com.example.mayureq.model.MayurFilterType
import com.example.mayureq.model.ParametricBand
import com.example.mayureq.model.PreampConfig
import com.example.mayureq.model.StereoBalanceConfig
import com.example.mayureq.model.ToneControlConfig
import com.example.mayureq.playback.MayurMedia3AudioProcessor
import com.example.mayureq.ui.MayurEqualizerScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.theme.EditorialColors
import ui.theme.LocalEditorialColors
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Robolectric integration & Compose UI tests for MAYUR Equalizer:
 * - Isolated persistence ("mayur_eq_prefs_v1") with clean neutral default
 * - Media3 Float32 & PCM16 zero-resampling bridge across sample rates
 * - Single-instance MayurEqHost identity
 * - Full 5-section Compose UI interactions
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MayurEqIntegrationAndUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun appContext(): Context = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun preferencesStartNeutralIsolateLegacyKeysAndRoundTripAllSections() {
        val ctx = appContext()
        // Populate unrelated/legacy prefs to verify complete isolation
        ctx.getSharedPreferences("sonora_prefs", Context.MODE_PRIVATE)
            .edit().putBoolean("eq_enabled", true).putString("tunex_profile", "Bass").commit()

        val freshPrefs = ctx.getSharedPreferences(MayurEqPreferences.PREFS_NAME, Context.MODE_PRIVATE)
        freshPrefs.edit().clear().commit()

        val store = MayurEqPreferences(ctx)
        val initial = store.loadConfig()
        assertFalse("Fresh install must default to neutral/bypassed", initial.enabled)
        assertEquals("Flat", initial.activePresetName)
        assertTrue(initial.graphic.gainsDb.all { it == 0f })

        val custom = MayurEqConfig(
            enabled = true,
            mode = MayurEqMode.PARAMETRIC,
            graphic = GraphicEqConfig(
                bandCount = 15,
                minFreqHz = 25f,
                maxFreqHz = 18_000f,
                gainsDb = List(15) { i -> (i - 7) * 0.5f }
            ),
            parametricBands = listOf(
                ParametricBand(101L, 80f, 4.5f, 0.71f, MayurFilterType.LOW_SHELF, true),
                ParametricBand(102L, 3_200f, -2.5f, 2.2f, MayurFilterType.PEAKING, true),
                ParametricBand(103L, 14_000f, 0f, 1.0f, MayurFilterType.LOW_PASS, false)
            ),
            tone = ToneControlConfig(true, 3.0f, 110f, 2.0f, 9_000f),
            preamp = PreampConfig(-2.5f, false),
            compressor = CompressorConfig(true, -16f, 4f, 8f, 150f, 2f, 4f),
            limiter = LimiterConfig(true, -0.5f, 0.3f, 50f),
            balance = StereoBalanceConfig(-0.2f),
            activePresetName = "Studio Ref"
        )
        store.saveConfig(custom)
        val customPreset = MayurEqPreset("usr_1", "My Headphone", false, custom)
        store.saveCustomPresets(listOf(customPreset))

        val reloaded = store.loadConfig()
        assertTrue(reloaded.enabled)
        assertEquals(MayurEqMode.PARAMETRIC, reloaded.mode)
        assertEquals(15, reloaded.graphic.bandCount)
        assertEquals(3, reloaded.parametricBands.size)
        assertEquals(MayurFilterType.LOW_PASS, reloaded.parametricBands[2].filterType)
        assertFalse(reloaded.parametricBands[2].enabled)
        assertEquals(-2.5f, reloaded.preamp.gainDb, 0.01f)
        assertEquals(-0.2f, reloaded.balance.balance, 0.01f)
        assertEquals("Studio Ref", reloaded.activePresetName)

        val loadedPresets = store.loadCustomPresets()
        assertEquals(1, loadedPresets.size)
        assertEquals("My Headphone", loadedPresets[0].name)
    }

    @Test
    fun media3ProcessorPreservesFormatForFloat32AndPcm16MonoAndStereo() {
        val rates = intArrayOf(22_050, 44_100, 48_000, 96_000)
        val encodings = intArrayOf(C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_16BIT)
        val channels = intArrayOf(1, 2)

        for (fs in rates) {
            for (enc in encodings) {
                for (ch in channels) {
                    val engine = MayurAudioEngine(
                        MayurEqConfig(
                            enabled = true,
                            preamp = PreampConfig(gainDb = -6f, autoHeadroomCompensation = false),
                            limiter = LimiterConfig(enabled = true)
                        ),
                        initialSampleRateHz = fs
                    )
                    val processor = MayurMedia3AudioProcessor(engine)
                    val inFmt = AudioProcessor.AudioFormat(fs, ch, enc)
                    val outFmt = processor.configure(inFmt)
                    assertEquals("Sample rate must be preserved", fs, outFmt.sampleRate)
                    assertEquals("Channel count must be preserved", ch, outFmt.channelCount)
                    assertEquals("Encoding must be preserved", enc, outFmt.encoding)
                    processor.flush()

                    val frames = 128
                    val bytesPerSample = if (enc == C.ENCODING_PCM_FLOAT) 4 else 2
                    val buf = ByteBuffer.allocateDirect(frames * ch * bytesPerSample).order(ByteOrder.LITTLE_ENDIAN)
                    repeat(frames * ch) {
                        if (enc == C.ENCODING_PCM_FLOAT) buf.putFloat(0.5f) else buf.putShort(16_384)
                    }
                    buf.flip()
                    processor.queueInput(buf)
                    val out = processor.output
                    assertEquals(frames * ch * bytesPerSample, out.remaining())
                    out.order(ByteOrder.LITTLE_ENDIAN)
                    val firstSample = if (enc == C.ENCODING_PCM_FLOAT) {
                        out.float
                    } else {
                        out.short / 32768f
                    }
                    assertTrue("Processed output must be finite", firstSample.isFinite())
                    assertTrue("Attenuated sample must remain bounded", abs(firstSample) <= 0.6f)
                }
            }
        }
    }

    @Test
    fun mayurEqHostReturnsSingleProcessWideInstance() {
        val ctx = appContext()
        val a = MayurEqHost.getInstance(ctx)
        val b = MayurEqHost.getInstance(ctx)
        assertSame("MayurEqHost must return a single shared instance", a, b)
    }

    @Test
    fun equalizerScreenRendersAllFiveSectionsAndSupportsCoreInteractions() {
        val ctx = appContext()
        ctx.getSharedPreferences(MayurEqPreferences.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        val controller = MayurEqController(ctx)
        controller.resetToNeutral()

        composeRule.setContent {
            CompositionLocalProvider(LocalEditorialColors provides EditorialColors.default()) {
                MayurEqualizerScreen(
                    controller = controller,
                    onBack = {}
                )
            }
        }

        // Core header & response graph visible
        composeRule.onNodeWithTag("mayur_equalizer_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("mayur_eq_response_graph").assertIsDisplayed()
        composeRule.onNodeWithTag("mayur_eq_master_switch").assertIsDisplayed()

        // Toggle master EQ on
        composeRule.onNodeWithTag("mayur_eq_master_switch").performClick()
        assertTrue("Master switch should enable DSP", controller.engine.config.value.enabled)

        // Scroll LazyColumn down to compose active tab body in compact Robolectric viewport
        composeRule.onNodeWithTag("mayur_eq_lazy_column")
            .performScrollToNode(hasTestTag("mayur_eq_band_count_5"))

        // Switch graphic band count 10 -> 5 -> 31
        composeRule.onNodeWithTag("mayur_eq_band_count_5").performScrollTo().performClick()
        assertEquals(5, controller.engine.config.value.graphic.bandCount)
        composeRule.onNodeWithTag("mayur_eq_band_count_31").performScrollTo().performClick()
        assertEquals(31, controller.engine.config.value.graphic.bandCount)

        // Parametric tab + add band
        composeRule.onNodeWithTag("mayur_eq_lazy_column")
            .performScrollToNode(hasTestTag("mayur_eq_tab_parametric"))
        composeRule.onNodeWithTag("mayur_eq_tab_parametric").performScrollTo().performClick()
        composeRule.onNodeWithTag("mayur_eq_lazy_column")
            .performScrollToNode(hasTestTag("mayur_eq_add_parametric_band"))
        val beforeCount = controller.engine.config.value.parametricBands.size
        composeRule.onNodeWithTag("mayur_eq_add_parametric_band").performClick()
        assertEquals(beforeCount + 1, controller.engine.config.value.parametricBands.size)

        // Dynamics tab
        composeRule.onNodeWithTag("mayur_eq_lazy_column")
            .performScrollToNode(hasTestTag("mayur_eq_tab_dynamics"))
        composeRule.onNodeWithTag("mayur_eq_tab_dynamics").performScrollTo().performClick()
        composeRule.onNodeWithTag("mayur_eq_lazy_column")
            .performScrollToNode(hasText("COMPRESSOR"))
        composeRule.onNodeWithText("COMPRESSOR").assertIsDisplayed()
        composeRule.onNodeWithTag("mayur_eq_lazy_column")
            .performScrollToNode(hasText("PEAK LIMITER"))
        composeRule.onNodeWithText("PEAK LIMITER").assertIsDisplayed()

        // Preamp tab
        controller.updateConfig {
            it.copy(
                enabled = true,
                preamp = PreampConfig(gainDb = 24f, autoHeadroomCompensation = false)
            )
        }
        composeRule.onNodeWithTag("mayur_eq_lazy_column")
            .performScrollToNode(hasTestTag("mayur_eq_tab_preamp"))
        composeRule.onNodeWithTag("mayur_eq_tab_preamp").performScrollTo().performClick()
        composeRule.onNodeWithTag("mayur_eq_lazy_column")
            .performScrollToNode(hasText("INPUT PREAMP"))
        composeRule.onNodeWithText("INPUT PREAMP").assertIsDisplayed()
        composeRule.onNodeWithText("Effective").assertIsDisplayed()
        composeRule.onNodeWithTag("mayur_eq_preamp_effective_value")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("mayur_eq_preamp_reset_btn")
            .performScrollTo()
            .performClick()
        assertEquals(0f, controller.engine.config.value.preamp.gainDb, 0.001f)

        // Balance tab
        composeRule.onNodeWithTag("mayur_eq_lazy_column")
            .performScrollToNode(hasTestTag("mayur_eq_tab_balance"))
        composeRule.onNodeWithTag("mayur_eq_tab_balance").performScrollTo().performClick()
        composeRule.onNodeWithTag("mayur_eq_lazy_column")
            .performScrollToNode(hasText("STEREO BALANCE"))
        composeRule.onNodeWithText("STEREO BALANCE").assertIsDisplayed()

        // Reset Flat
        composeRule.onNodeWithTag("mayur_eq_reset_btn").performClick()
        assertFalse("Reset should restore neutral bypassed state", controller.engine.config.value.enabled)
        assertEquals(10, controller.engine.config.value.graphic.bandCount)
    }

    @Test
    fun graphicEqFadersKeepFullTallSizeAcrossBandCountsAndRespondToDirectTapAndDrag() {
        val ctx = appContext()
        ctx.getSharedPreferences(MayurEqPreferences.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        val controller = MayurEqController(ctx)
        controller.resetToNeutral()

        composeRule.setContent {
            CompositionLocalProvider(LocalEditorialColors provides EditorialColors.default()) {
                MayurEqualizerScreen(
                    controller = controller,
                    onBack = {}
                )
            }
        }

        // Verify tall consistent dimensions across 10, 5, and 31 bands
        for (bandCount in listOf(10, 5, 31)) {
            if (bandCount != 10) {
                composeRule.onNodeWithTag("mayur_eq_lazy_column")
                    .performScrollToNode(hasTestTag("mayur_eq_band_count_$bandCount"))
                composeRule.onNodeWithTag("mayur_eq_band_count_$bandCount")
                    .performScrollTo()
                    .performClick()
            }
            composeRule.onNodeWithTag("mayur_eq_lazy_column")
                .performScrollToNode(hasTestTag("mayur_eq_graphic_band_0"))
            val faderNode = composeRule.onNodeWithTag("mayur_eq_graphic_band_0")
            faderNode.assertHeightIsAtLeast(220.dp)
            faderNode.assertWidthIsAtLeast(60.dp)
        }

        // Direct tap near top of track boosts band 0 positively
        composeRule.onNodeWithTag("mayur_eq_graphic_band_0").performTouchInput {
            click(Offset(centerX, top + height * 0.12f))
        }
        val afterTopTap = controller.engine.config.value.graphic.gainsDb[0]
        assertTrue("Direct tap near top must boost gain positively (got $afterTopTap)", afterTopTap > 6f)

        // Direct tap near bottom cuts band 0 negatively
        composeRule.onNodeWithTag("mayur_eq_graphic_band_0").performTouchInput {
            click(Offset(centerX, top + height * 0.88f))
        }
        val afterBottomTap = controller.engine.config.value.graphic.gainsDb[0]
        assertTrue("Direct tap near bottom must cut gain negatively (got $afterBottomTap)", afterBottomTap < -6f)

        // Single-finger vertical drag from bottom toward top increases gain smoothly
        composeRule.onNodeWithTag("mayur_eq_graphic_band_0").performTouchInput {
            swipeDown(
                startY = top + height * 0.15f,
                endY = top + height * 0.85f,
                durationMillis = 180
            )
        }
        val afterDragDown = controller.engine.config.value.graphic.gainsDb[0]
        assertTrue("Dragging downward must keep gain negative (got $afterDragDown)", afterDragDown < -5f)
    }

    @Test
    fun equalizerHeaderShowsActiveSongAndOutputDevice() {
        val ctx = appContext()
        val controller = MayurEqController(ctx)

        composeRule.setContent {
            CompositionLocalProvider(LocalEditorialColors provides EditorialColors.default()) {
                MayurEqualizerScreen(
                    controller = controller,
                    onBack = {},
                    activeSongTitle = "Midnight Drive",
                    activeSongArtist = "MAYUR Studio",
                    outputDeviceName = "realme Buds T200"
                )
            }
        }

        composeRule.onNodeWithTag("mayur_eq_header_song").assertIsDisplayed()
        composeRule.onNodeWithText("Midnight Drive • MAYUR Studio").assertIsDisplayed()
        composeRule.onNodeWithTag("mayur_eq_header_device").assertIsDisplayed()
        composeRule.onNodeWithText("realme Buds T200", substring = true).assertIsDisplayed()
    }
}
