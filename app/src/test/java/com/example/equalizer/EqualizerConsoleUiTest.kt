package com.example.equalizer

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.ui.equalizer.EqualizerConsoleScaffold
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Isolated Jetpack Compose Robolectric UI test for the redesigned AMOLED Equalizer Console:
 * verifies 10-band faders, Preamp, Dynamic/Manual, Graph toggle, AutoEq searchable bottom sheet
 * over all 8,850 profiles, Bass/Treble knobs, Effects tab toggles, and Presets tab selection.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
class EqualizerConsoleUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `redesigned AMOLED EQ console supports 10-band faders AutoEq sheet Effects console and Presets tab`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("sonora_adaptive_equalizer_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()

        val engine = AdaptiveEqualizerEngine.getInstance(context)
        engine.reloadFromPreferences()
        engine.setMasterEnabled(true)
        engine.resetAllEffects()
        engine.resetAutoEq()

        val catalog = engine.getAutoEqCatalog()

        composeRule.setContent {
            val settings by engine.settings.collectAsState()
            val responseCurve by engine.frequencyResponseCurve.collectAsState()
            val autoEqCurve by engine.autoEqResponseCurve.collectAsState()
            val autoEqState by engine.autoEqState.collectAsState()
            val autoHeadroom by engine.autoHeadroomDb.collectAsState()
            val dynamicOffsets by engine.dynamicBandOffsets.collectAsState()
            val compGr by engine.compressorGainReductionDb.collectAsState()
            val limGr by engine.limiterGainReductionDb.collectAsState()

            EqualizerConsoleScaffold(
                settings = settings,
                responseCurve = responseCurve,
                autoEqResponseCurve = autoEqCurve,
                autoEqState = autoEqState,
                autoEqCatalog = catalog,
                autoHeadroomDb = autoHeadroom,
                dynamicOffsets = dynamicOffsets,
                compressorGrDb = compGr,
                limiterGrDb = limGr,
                customPresets = emptyList(),
                playbackSpeed = 1.0f,
                connectedDevice = "Sony IER-Z1R",
                globalBypass = false,
                onBack = {},
                onMasterEnabledChange = { engine.setMasterEnabled(it) },
                onModeChange = { engine.setMode(it) },
                onBandChange = { idx, gain -> engine.setManualBandGain(idx, gain) },
                onPreampChange = { engine.setPreampDb(it) },
                onBassChange = { engine.setBassDb(it) },
                onTrebleChange = { engine.setTrebleDb(it) },
                onDynamicPadChange = { t, c -> engine.setDynamicPad(t, c) },
                onMacroProfileChange = { engine.setMacroProfile(it) },
                onSelectPreset = { engine.selectSoundProfile(it) },
                onSelectCustom = { engine.restoreCustomPreset() },
                onSaveCustomPreset = {},
                onApplyCustomPreset = {},
                onDeleteCustomPreset = {},
                onResetFlat = { engine.resetToFlat() },
                onResetAllEffects = { engine.resetAllEffects() },
                onPlaybackSpeedChange = {},
                onAutoEqEnabledChange = { engine.setAutoEqEnabled(it) },
                onSelectAutoEqProfile = { engine.selectAutoEqProfile(it) },
                onSelectAutoEqTarget = { engine.setAutoEqTargetCurve(it) },
                onResetAutoEq = { engine.resetAutoEq() },
                onSearchAutoEqProfiles = { q, m -> engine.searchAutoEqProfiles(q, m) },
                onCompressorEnabledChange = { engine.setCompressorEnabled(it) },
                onCompressorAttackChange = { engine.setCompressorAttackMs(it) },
                onCompressorReleaseChange = { engine.setCompressorReleaseMs(it) },
                onCompressorRatioChange = { engine.setCompressorRatio(it) },
                onCompressorSidechainFreqChange = { engine.setCompressorSidechainFreqHz(it) },
                onCompressorThresholdChange = { engine.setCompressorThresholdDb(it) },
                onCompressorGainChange = { engine.setCompressorMakeupGainDb(it) },
                onResetCompressor = { engine.resetCompressor() },
                onBalanceChange = { engine.setBalance(it) },
                onOutputVolumeChange = { engine.setOutputVolumePercent(it) },
                onResetBalanceAndVolume = { engine.resetBalanceAndVolume() },
                onFilterEnabledChange = { engine.setFilterEnabled(it) },
                onFilterTypeChange = { engine.setFilterType(it) },
                onFilterCutoffChange = { engine.setFilterCutoffHz(it) },
                onFilterQChange = { engine.setFilterResonanceQ(it) },
                onFilterDampingChange = { engine.setFilterDamping(it) },
                onResetFilter = { engine.resetFilter() },
                onReverbEnabledChange = { engine.setReverbEnabled(it) },
                onReverbRoomSizeChange = { engine.setReverbRoomSize(it) },
                onReverbPreDelayMsChange = { engine.setReverbPreDelayMs(it) },
                onReverbPreDelayMixChange = { engine.setReverbPreDelayMix(it) },
                onReverbMixChange = { engine.setReverbMix(it) },
                onReverbDampingChange = { engine.setReverbDamping(it) },
                onStereoExpansionChange = { engine.setStereoExpansionPercent(it) },
                onResetReverbSpatial = { engine.resetReverbSpatial() },
                onEffectFadeMsChange = { engine.setEffectFadeMs(it) },
                onLimiterEnabledChange = { engine.setLimiterEnabled(it) },
                onLimiterThresholdChange = { engine.setLimiterThresholdDb(it) },
                onLimiterAttackChange = { engine.setLimiterAttackMs(it) },
                onLimiterReleaseChange = { engine.setLimiterReleaseMs(it) },
                onResetLimiter = { engine.resetLimiter() }
            )
        }
        composeRule.waitForIdle()

        // 1. Verify exactly 10 EQ band sliders (0..9) + Preamp + Bass/Treble knobs
        composeRule.onNodeWithTag("eq_preamp_slider").assertExists()
        for (i in 0 until 10) {
            composeRule.onNodeWithTag("eq_band_slider_$i").assertExists()
        }
        composeRule.onNodeWithTag("eq_band_slider_10").assertDoesNotExist()
        composeRule.onNodeWithTag("eq_bass_knob").assertExists()
        composeRule.onNodeWithTag("eq_treble_knob").assertExists()

        // 2. Toggle Dynamic Mode & Graph overlay
        composeRule.onNodeWithTag("eq_mode_dynamic").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(EqualizerMode.DYNAMIC, engine.settings.value.mode)

        composeRule.onNodeWithTag("eq_graph_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("eq_frequency_response_graph").assertExists()

        // 3. Open AutoEq Bottom Sheet, search "IER-Z1R", select profile, and close sheet cleanly
        composeRule.onNodeWithTag("autoeq_selector_pill").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("autoeq_picker_sheet").assertIsDisplayed()

        composeRule.onNodeWithTag("autoeq_sheet_search_input").performTextInput("IER-Z1R")
        composeRule.waitForIdle()

        val firstZ1r = engine.searchAutoEqProfiles("IER-Z1R").first()
        composeRule.onNodeWithTag("autoeq_profile_${firstZ1r.id}").performClick()
        composeRule.waitForIdle()
        assertTrue(engine.autoEqState.value.isActive)
        assertEquals(firstZ1r.id, engine.autoEqState.value.selectedProfileId)

        composeRule.onNodeWithTag("autoeq_sheet_close_button").performClick()
        composeRule.waitForIdle()

        // 4. Switch to Effects tab and toggle Compressor, Filter, and Reverb
        composeRule.onNodeWithTag("eq_tab_effects").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("eq_effects_console").assertExists()
        composeRule.onNodeWithTag("fx_compressor_toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("fx_filter_toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("fx_reverb_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertTrue(engine.settings.value.compressorEnabled)
        assertTrue(engine.settings.value.filterEnabled)
        assertTrue(engine.settings.value.reverbEnabled)
        composeRule.onNodeWithTag("fx_balance_knob").assertExists()
        composeRule.onNodeWithTag("fx_volume_knob").assertExists()

        // 5. Switch to Presets tab, scroll LazyRow to "rock", and apply Rock preset
        composeRule.onNodeWithTag("eq_tab_presets").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("eq_audio_presets_row").performScrollToKey("rock")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("eq_preset_rock").performClick()
        composeRule.waitForIdle()
        assertEquals("rock", engine.settings.value.selectedProfileId)
    }
}
