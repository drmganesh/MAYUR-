package com.example.audio

import android.media.audiofx.PresetReverb
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import com.example.model.HeadphoneSpatialStudioConfig
import com.example.model.RotationDirection
import com.example.model.SpatialAudioConfig
import com.example.model.SpatialEngineMode
import com.example.model.SpatialTelemetry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.audiostudio.HeadphoneSpatialStudioScaffold

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SpatialAudioConsoleUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `four spatial mode tabs switch cleanly, enforce mutual exclusion, and toggle speaker preview and bypass`() {
        var studioConfig by mutableStateOf(HeadphoneSpatialStudioConfig())
        var globalBypass by mutableStateOf(false)
        var headphoneConnected by mutableStateOf(false)

        composeRule.setContent {
            val activeTelemetry = SpatialTelemetry(
                activeMode = if (!globalBypass && (headphoneConnected || studioConfig.allowSpeakerPreview)) {
                    studioConfig.activeMode
                } else {
                    SpatialEngineMode.OFF
                },
                headphoneOutputActive = headphoneConnected,
                speakerBypassed = studioConfig.activeMode != SpatialEngineMode.OFF &&
                    !headphoneConnected && !studioConfig.allowSpeakerPreview,
                hallOwnsReverb = !globalBypass &&
                    studioConfig.activeMode == SpatialEngineMode.HALL &&
                    (headphoneConnected || studioConfig.allowSpeakerPreview),
                phaseCorrelation = 0.85f
            )

            HeadphoneSpatialStudioScaffold(
                globalBypass = globalBypass,
                studioConfig = studioConfig,
                spatialTelemetry = activeTelemetry,
                legacySpatialConfig = SpatialAudioConfig(isEnabled = false),
                bassBoost = 350,
                reverbPreset = PresetReverb.PRESET_NONE,
                connectedDevice = if (headphoneConnected) "Sony WH-1000XM5" else "Phone Speaker",
                isHeadphoneConnected = headphoneConnected,
                isTws = headphoneConnected,
                dspDiagnostic = null,
                onToggleGlobalBypass = { globalBypass = it },
                onSetModeEnabled = { mode, enabled ->
                    studioConfig = studioConfig.copy(
                        activeMode = when {
                            enabled -> mode
                            studioConfig.activeMode == mode -> SpatialEngineMode.OFF
                            else -> studioConfig.activeMode
                        }
                    )
                },
                onUpdateOrbit = { studioConfig = studioConfig.copy(orbit = it) },
                onToggleOrbitPause = {
                    studioConfig = studioConfig.copy(
                        orbit = studioConfig.orbit.copy(rotationPaused = !studioConfig.orbit.rotationPaused)
                    )
                },
                onResetOrbit = { studioConfig = studioConfig.copy(orbit = com.example.model.OrbitSpatialConfig()) },
                onUpdateAround = { studioConfig = studioConfig.copy(around = it) },
                onResetAround = { studioConfig = studioConfig.copy(around = com.example.model.AroundSpatialConfig()) },
                onUpdateWide = { studioConfig = studioConfig.copy(wide = it) },
                onResetWide = { studioConfig = studioConfig.copy(wide = com.example.model.WideSpatialConfig()) },
                onUpdateHall = { studioConfig = studioConfig.copy(hall = it) },
                onResetHall = { studioConfig = studioConfig.copy(hall = com.example.model.HallSpatialConfig()) },
                onSetAllowSpeakerPreview = { studioConfig = studioConfig.copy(allowSpeakerPreview = it) },
                onUpdateLegacyBalance = {},
                onResetDualEarbudBalance = {},
                onSetBassBoost = {},
                onSetReverbPreset = {},
                onOpenEqualizer = {},
                onBack = {}
            )
        }

        // 1. All 4 tabs visible in pinned selector bar + speaker advisory visible when no headphones connected
        composeRule.onNodeWithTag("spatial_tab_orbit").assertIsDisplayed()
        composeRule.onNodeWithTag("spatial_tab_around").assertIsDisplayed()
        composeRule.onNodeWithTag("spatial_tab_wide").assertIsDisplayed()
        composeRule.onNodeWithTag("spatial_tab_hall").assertIsDisplayed()
        composeRule.onNodeWithTag("studio_speaker_advisory_banner").assertIsDisplayed()

        // Toggle Speaker Preview ON and verify state updates
        composeRule.onNodeWithTag("studio_speaker_preview_switch").performClick()
        composeRule.waitForIdle()
        assertTrue("Speaker preview switch must enable allowSpeakerPreview", studioConfig.allowSpeakerPreview)

        // Connect headphones -> speaker advisory hides cleanly
        headphoneConnected = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("studio_speaker_advisory_banner").assertDoesNotExist()

        // 2. Enable Orbit mode + toggle CCW direction & Pause
        composeRule.onNodeWithTag("audio_studio_scroll_list").performScrollToIndex(2)
        composeRule.onNodeWithTag("orbit_enable_switch").performClick()
        composeRule.waitForIdle()
        assertEquals(SpatialEngineMode.ORBIT, studioConfig.activeMode)
        composeRule.onNodeWithTag("orbit_direction_ccw").performClick()
        composeRule.onNodeWithTag("orbit_pause_resume_button").performClick()
        composeRule.waitForIdle()
        assertEquals(RotationDirection.ANTICLOCKWISE, studioConfig.orbit.direction)
        assertTrue(studioConfig.orbit.rotationPaused)

        // 3. Switch to Around tab & enable Around -> strictly disables Orbit (mutual exclusion)
        composeRule.onNodeWithTag("spatial_tab_around").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("audio_studio_scroll_list").performScrollToIndex(2)
        composeRule.onNodeWithTag("around_enable_switch").performClick()
        composeRule.waitForIdle()
        assertEquals(SpatialEngineMode.AROUND, studioConfig.activeMode)

        // 4. Switch to Wide tab & enable Wide -> strictly disables Around
        composeRule.onNodeWithTag("spatial_tab_wide").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("audio_studio_scroll_list").performScrollToIndex(2)
        composeRule.onNodeWithTag("wide_enable_switch").performClick()
        composeRule.waitForIdle()
        assertEquals(SpatialEngineMode.WIDE, studioConfig.activeMode)

        // 5. Switch to Hall tab & enable Hall -> shows Hall reverb ownership banner
        composeRule.onNodeWithTag("spatial_tab_hall").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("audio_studio_scroll_list").performScrollToIndex(2)
        composeRule.onNodeWithTag("hall_enable_switch").performClick()
        composeRule.waitForIdle()
        assertEquals(SpatialEngineMode.HALL, studioConfig.activeMode)
        composeRule.onNodeWithTag("hall_reverb_ownership_banner").performScrollTo().assertIsDisplayed()

        // 6. Toggle Global Master Bypass OFF/ON
        composeRule.onNodeWithTag("audio_studio_scroll_list").performScrollToIndex(0)
        composeRule.onNodeWithTag("studio_master_bypass_switch").assertIsOn()
        composeRule.onNodeWithTag("studio_master_bypass_switch").performClick()
        composeRule.waitForIdle()
        assertTrue(globalBypass)
        composeRule.onNodeWithTag("studio_master_bypass_switch").assertIsOff()
        composeRule.onNodeWithTag("studio_master_bypass_switch").performClick()
        composeRule.waitForIdle()
        assertFalse(globalBypass)
    }
}
