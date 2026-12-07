package data.hq

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import domain.hq.HqAudioSettings
import domain.hq.HqProviderConnectionStatus
import domain.hq.HqProviderStatusState
import domain.hq.JioSaavnLegalNotice
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.settings.HqAudioSettingsContent
import ui.theme.EditorialColors
import ui.theme.LocalEditorialColors

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class JioSaavnSettingsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun hqAudioSettingsUi_guestLockedStateTriggersSignInAndShowsMitNotice() {
        var signInRequested = 0
        var toggleCalls = 0

        composeRule.setContent {
            CompositionLocalProvider(LocalEditorialColors provides EditorialColors.default()) {
                HqAudioSettingsContent(
                    isSignedIn = false,
                    settings = HqAudioSettings.DEFAULT,
                    statusState = HqProviderStatusState(
                        status = HqProviderConnectionStatus.LOCKED_GUEST,
                        statusDetail = "Sign in to enable optional HQ Audio (JioSaavn)."
                    ),
                    testResult = null,
                    onToggleEnabled = { toggleCalls++ },
                    onRequestSignIn = { signInRequested++ },
                    onTestConnection = {},
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithTag("hq_audio_guest_lock_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("hq_audio_enable_switch").performClick()
        assertEquals("Guest tapping HQ toggle must request sign-in", 1, signInRequested)
        assertEquals("Guest must never toggle HQ directly", 0, toggleCalls)

        composeRule.onNodeWithTag("hq_audio_settings_list").performScrollToIndex(4)
        composeRule.onNodeWithTag("hq_audio_license_card").assertIsDisplayed()
        composeRule.onNodeWithText(
            "${JioSaavnLegalNotice.REPOSITORY_NAME} • ${JioSaavnLegalNotice.COPYRIGHT_NOTICE}"
        ).assertIsDisplayed()
    }

    @Test
    fun hqAudioSettingsUi_signedInControlsAndConnectionTestWork() {
        var lastToggled: Boolean? = null
        var testClicks = 0

        composeRule.setContent {
            CompositionLocalProvider(LocalEditorialColors provides EditorialColors.default()) {
                HqAudioSettingsContent(
                    isSignedIn = true,
                    settings = HqAudioSettings(enabled = false),
                    statusState = HqProviderStatusState(
                        status = HqProviderConnectionStatus.DISABLED,
                        statusDetail = "HQ Audio is off. Using your default music source."
                    ),
                    testResult = null,
                    onToggleEnabled = { lastToggled = it },
                    onRequestSignIn = {},
                    onTestConnection = { testClicks++ },
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithTag("hq_audio_enable_switch").performClick()
        assertEquals(true, lastToggled)

        composeRule.onNodeWithTag("hq_audio_settings_list").performScrollToIndex(1)
        composeRule.onNodeWithTag("hq_audio_test_connection_button").performClick()
        assertEquals(1, testClicks)
    }
}
