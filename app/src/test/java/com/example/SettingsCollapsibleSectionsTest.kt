package com.example

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.ui.screens.SettingsScreen
import com.example.viewmodel.SonoraViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.theme.EditorialColors
import ui.theme.LocalEditorialColors

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class SettingsCollapsibleSectionsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    private val collapsibleSectionKeys = listOf(
        "account_privacy",
        "appearance",
        "virtual_pet",
        "playback",
        "audio",
        "library",
        "online_music",
        "online_video",
        "storage_cache",
        "downloads",
        "notifications"
    )

    @Test
    fun collapsibleSections_startCollapsed_whileAboutRemainsPermanentlyExpanded() {
        val vm = SonoraViewModel(app)

        composeRule.setContent {
            CompositionLocalProvider(LocalEditorialColors provides EditorialColors.default()) {
                SettingsScreen(viewModel = vm)
            }
        }
        composeRule.waitForIdle()

        // All collapsible sections start collapsed by default
        assertTrue(vm.expandedSettingsSections.value.isEmpty())
        collapsibleSectionKeys.forEach { key ->
            composeRule.onNodeWithTag("settings_lazy_column")
                .performScrollToNode(hasTestTag("settings_section_header_$key"))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("settings_section_header_$key").assertIsDisplayed()
            composeRule.onAllNodesWithTag("settings_section_content_$key").assertCountEquals(0)
        }

        // Scroll to About at the bottom: permanently expanded, no expand/collapse arrow
        composeRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(hasTestTag("settings_section_about_static"))
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_section_about_static").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_section_content_about").assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription("Collapse ABOUT").assertCountEquals(0)
        composeRule.onAllNodesWithContentDescription("Expand ABOUT").assertCountEquals(0)

        // Tapping the About header must never collapse About
        composeRule.onNodeWithTag("settings_section_header_about").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_section_content_about").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_clear_listening_history_row").performScrollTo()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_clear_listening_history_row").assertIsDisplayed()
    }

    @Test
    fun expandingMultipleSections_togglingSetting_andReopeningSettings_preservesSessionState() {
        val vm = SonoraViewModel(app)
        var showSettings by mutableStateOf(true)

        composeRule.setContent {
            CompositionLocalProvider(LocalEditorialColors provides EditorialColors.default()) {
                if (showSettings) {
                    SettingsScreen(viewModel = vm)
                }
            }
        }
        composeRule.waitForIdle()

        // Expand ACCOUNT & PRIVACY
        composeRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(hasTestTag("settings_section_header_account_privacy"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_section_header_account_privacy").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_section_content_account_privacy").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_account_access_row").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Collapse ACCOUNT & PRIVACY").assertIsDisplayed()

        // Expand PLAYBACK simultaneously — ACCOUNT & PRIVACY must remain expanded
        composeRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(hasTestTag("settings_section_header_playback"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_section_header_playback").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_section_content_playback").performScrollTo()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_section_content_playback").assertIsDisplayed()
        assertEquals(setOf("account_privacy", "playback"), vm.expandedSettingsSections.value)

        // Toggle a setting inside PLAYBACK — expanded sections must NOT reset
        val initialHarmonic = vm.matchNextSongEnabled.value
        composeRule.onNodeWithTag("settings_harmonic_matching_switch").performScrollTo()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_harmonic_matching_switch").performClick()
        composeRule.waitForIdle()
        assertEquals(!initialHarmonic, vm.matchNextSongEnabled.value)
        assertEquals(setOf("account_privacy", "playback"), vm.expandedSettingsSections.value)

        // Leave and re-enter Settings during the same session — expanded sections are remembered
        composeRule.runOnUiThread { showSettings = false }
        composeRule.waitForIdle()
        composeRule.runOnUiThread { showSettings = true }
        composeRule.waitForIdle()

        assertEquals(setOf("account_privacy", "playback"), vm.expandedSettingsSections.value)
        composeRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(hasTestTag("settings_section_content_account_privacy"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_section_content_account_privacy").assertIsDisplayed()

        // Collapse ACCOUNT & PRIVACY while keeping PLAYBACK open
        composeRule.onNodeWithTag("settings_section_header_account_privacy").performClick()
        composeRule.waitForIdle()
        assertEquals(setOf("playback"), vm.expandedSettingsSections.value)
        composeRule.onAllNodesWithTag("settings_section_content_account_privacy").assertCountEquals(0)
        composeRule.onNodeWithText("PLAYBACK").assertIsDisplayed()
    }
}
