package com.example.equalizer

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.equalizer.autoeq.AutoEqTargetCurve
import com.example.ui.equalizer.AutoEqHeadphoneCorrectionSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AutoEqUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `AutoEq UI supports search manufacturer filter unavailable message selection target switch reset and attribution`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("sonora_adaptive_equalizer_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()

        val engine = AdaptiveEqualizerEngine.getInstance(context)
        engine.reloadFromPreferences()
        engine.setMasterEnabled(true)
        engine.resetToFlat()
        engine.resetAutoEq()
        engine.setManualBandGain(8, 4.5f) // Keep a manual 15-band tweak to verify independence

        val catalog = engine.getAutoEqCatalog()

        composeRule.setContent {
            val eqSettings by engine.settings.collectAsState()
            val autoEqState by engine.autoEqState.collectAsState()
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                AutoEqHeadphoneCorrectionSection(
                    autoEqState = autoEqState,
                    catalog = catalog,
                    masterEqEnabled = eqSettings.isEnabled,
                    globalBypass = false,
                    onToggleEnabled = { engine.setAutoEqEnabled(it) },
                    onSelectProfile = { engine.selectAutoEqProfile(it) },
                    onSelectTargetCurve = { engine.setAutoEqTargetCurve(it) },
                    onResetAutoEq = { engine.resetAutoEq() },
                    onSearchProfiles = { q, m -> engine.searchAutoEqProfiles(q, m) }
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Section visible, initially disabled
        composeRule.onNodeWithText("AutoEq Headphone Correction").assertIsDisplayed()
        composeRule.onNodeWithTag("autoeq_enable_switch").assertIsOff()

        // 2. Search unavailable model -> honest unavailable message shown
        composeRule.onNodeWithTag("autoeq_search_input").performScrollTo().performTextInput("Unicorn Phantom X99")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("autoeq_unavailable_message").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("No verified AutoEq measurement available").assertIsDisplayed()

        // 3. Search real model WH-1000XM4 and select first result
        composeRule.onNodeWithTag("autoeq_search_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("autoeq_search_input").performTextInput("WH-1000XM4")
        composeRule.waitForIdle()

        val firstXm4 = engine.searchAutoEqProfiles("WH-1000XM4").first()
        composeRule.onNodeWithTag("autoeq_profile_${firstXm4.id}").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Verify enabled, summary shown, Over-Ear targets shown, In-Ear targets NOT shown
        composeRule.onNodeWithTag("autoeq_enable_switch").assertIsOn()
        composeRule.onNodeWithTag("autoeq_selected_summary").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("autoeq_target_${AutoEqTargetCurve.HARMAN_OVER_EAR_2018.id}").assertExists()
        composeRule.onNodeWithTag("autoeq_target_${AutoEqTargetCurve.HARMAN_OVER_EAR_2018_NO_BASS.id}").assertExists()
        composeRule.onNodeWithTag("autoeq_target_${AutoEqTargetCurve.HARMAN_IN_EAR_2019.id}").assertDoesNotExist()

        // 4. Switch target curve to No Bass Boost and verify plain-language description updates
        composeRule.onNodeWithTag("autoeq_target_${AutoEqTargetCurve.HARMAN_OVER_EAR_2018_NO_BASS.id}")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(AutoEqTargetCurve.HARMAN_OVER_EAR_2018_NO_BASS, engine.autoEqState.value.activeTarget)
        composeRule.onNodeWithTag("autoeq_target_description").assertIsDisplayed()

        // 5. Disable AutoEq switch without touching manual 15-band EQ
        composeRule.onNodeWithTag("autoeq_enable_switch").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertFalse(engine.settings.value.autoEqEnabled)
        assertEquals(4.5f, engine.settings.value.manualBands[8], 0.01f)

        // 6. Reset AutoEq clears selected profile without touching manual 15-band EQ
        composeRule.onNodeWithTag("autoeq_reset_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertNull(engine.settings.value.autoEqProfileId)
        assertEquals(4.5f, engine.settings.value.manualBands[8], 0.01f)

        // 7. Expand MIT License & Measurement Sources attribution
        composeRule.onNodeWithTag("autoeq_attribution_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("autoeq_attribution_text").performScrollTo().assertIsDisplayed()
        assertTrue(catalog.profiles.isNotEmpty())
    }
}
