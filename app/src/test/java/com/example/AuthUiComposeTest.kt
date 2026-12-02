package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import domain.auth.AuthScreenMode
import domain.auth.AuthSessionState
import domain.auth.FeatureSignInPromptState
import domain.auth.RestrictedFeature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.auth.FeatureSignInPromptDialog
import ui.auth.MayurAuthScreen

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36])
class AuthUiComposeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun composeAuthScreen_rendersAllRequiredControlsAndHandlesInput() {
        var signInEmailCaptured = ""
        var guestClicked = false

        composeRule.setContent {
            MayurAuthScreen(
                authState = AuthSessionState(isSignedIn = false),
                initialMode = AuthScreenMode.SIGN_IN,
                onClose = {},
                onSignInWithEmail = { email, _ -> signInEmailCaptured = email },
                onCreateAccountWithEmail = { _, _, _, _ -> },
                onSignInWithGoogle = {},
                onSendPasswordReset = {},
                onResendEmailVerification = {},
                onContinueAsGuest = { guestClicked = true },
                onSignOut = {},
                onDeleteEmailAccount = {},
                onDeleteGoogleAccount = {},
                onClearFeedback = {}
            )
        }

        composeRule.onNodeWithTag("auth_email_input").performScrollTo().performTextInput("maya@example.com")
        composeRule.onNodeWithTag("auth_password_input").performScrollTo().performTextInput("Mayur2026")
        composeRule.onNodeWithTag("auth_password_visibility_toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("auth_email_signin_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("maya@example.com", signInEmailCaptured)

        composeRule.onNodeWithTag("auth_google_signin_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_continue_guest_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(guestClicked)
    }

    @Test
    fun composeFeatureSignInPromptDialog_rendersFeatureMessageAndAllFourActions() {
        var clickedAction = ""

        composeRule.setContent {
            FeatureSignInPromptDialog(
                prompt = FeatureSignInPromptState(feature = RestrictedFeature.VIRTUAL_PET),
                onContinueWithGoogle = { clickedAction = "google" },
                onSignInWithEmail = { clickedAction = "email" },
                onCreateAccount = { clickedAction = "create_account" },
                onDismiss = { clickedAction = "not_now" }
            )
        }

        composeRule.onNodeWithText(RestrictedFeature.VIRTUAL_PET.promptTitle).assertIsDisplayed()
        composeRule.onNodeWithText(RestrictedFeature.VIRTUAL_PET.promptMessage).assertIsDisplayed()
        composeRule.onNodeWithTag("feature_signin_google_button").assertIsDisplayed()
        composeRule.onNodeWithTag("feature_signin_email_button").assertIsDisplayed()
        composeRule.onNodeWithTag("feature_signin_create_account_button").assertIsDisplayed()
        composeRule.onNodeWithTag("feature_signin_not_now_button").assertIsDisplayed()

        composeRule.onNodeWithTag("feature_signin_google_button").performClick()
        composeRule.waitForIdle()
        assertEquals("google", clickedAction)

        composeRule.onNodeWithTag("feature_signin_email_button").performClick()
        composeRule.waitForIdle()
        assertEquals("email", clickedAction)

        composeRule.onNodeWithTag("feature_signin_create_account_button").performClick()
        composeRule.waitForIdle()
        assertEquals("create_account", clickedAction)

        composeRule.onNodeWithTag("feature_signin_not_now_button").performClick()
        composeRule.waitForIdle()
        assertEquals("not_now", clickedAction)
    }
}
