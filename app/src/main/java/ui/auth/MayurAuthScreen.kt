package ui.auth

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import domain.auth.AuthInputValidator
import domain.auth.AuthProviderType
import domain.auth.AuthScreenMode
import domain.auth.AuthSessionState
import domain.branding.AppBranding

private val AmoledBg = Color(0xFF06080D)
private val CardSurface = Color(0xFF10141E)
private val ElevatedCardSurface = Color(0xFF171D2B)
private val PeacockTeal = Color(0xFF14B8A6)
private val RoyalGold = Color(0xFFF5B74C)
private val MutedText = Color(0xFFA2AEC4)
private val DangerRed = Color(0xFFEF5350)

/**
 * Full-screen MAYUR Authentication & Account Management overlay.
 * Kept strictly separate from the music playback engine so signing in, registering,
 * resetting a password, or signing out never interrupts active offline or online playback.
 */
@Composable
fun MayurAuthScreen(
    authState: AuthSessionState,
    initialMode: AuthScreenMode = AuthScreenMode.SIGN_IN,
    onClose: () -> Unit,
    onSignInWithEmail: (email: String, password: String) -> Unit,
    onCreateAccountWithEmail: (email: String, password: String, confirmPassword: String, displayName: String) -> Unit,
    onSignInWithGoogle: () -> Unit,
    onSendPasswordReset: (email: String) -> Unit,
    onResendEmailVerification: () -> Unit,
    onContinueAsGuest: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteEmailAccount: (currentPassword: String) -> Unit,
    onDeleteGoogleAccount: () -> Unit,
    onClearFeedback: () -> Unit,
    modifier: Modifier = Modifier
) {
    var mode by rememberSaveable(initialMode, authState.isSignedIn) {
        mutableStateOf(
            if (authState.isSignedIn) AuthScreenMode.ACCOUNT_MANAGEMENT else initialMode
        )
    }

    var email by rememberSaveable { mutableStateOf(authState.email.orEmpty()) }
    var password by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var displayName by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var confirmPasswordVisible by rememberSaveable { mutableStateOf(false) }
    var showDeleteAccountDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(authState.isSignedIn) {
        if (authState.isSignedIn) {
            mode = AuthScreenMode.ACCOUNT_MANAGEMENT
            password = ""
            confirmPassword = ""
        } else if (mode == AuthScreenMode.ACCOUNT_MANAGEMENT) {
            mode = AuthScreenMode.SIGN_IN
        }
    }

    BackHandler(onBack = onClose)

    val scrollState = rememberScrollState()
    val passwordCheck = remember(password) { AuthInputValidator.validatePassword(password) }
    val emailError = remember(email) {
        if (email.isBlank()) null else AuthInputValidator.validateEmail(email)
    }
    val confirmError = remember(password, confirmPassword) {
        if (confirmPassword.isEmpty()) null else AuthInputValidator.validateConfirmPassword(password, confirmPassword)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0A101B), AmoledBg, Color(0xFF05070B))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .testTag("mayur_auth_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = {
                        onClearFeedback()
                        onClose()
                    },
                    modifier = Modifier.testTag("auth_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Close authentication screen",
                        tint = Color.White
                    )
                }

                Text(
                    text = when (mode) {
                        AuthScreenMode.SIGN_IN -> "Sign In"
                        AuthScreenMode.CREATE_ACCOUNT -> "Create Account"
                        AuthScreenMode.FORGOT_PASSWORD -> "Reset Password"
                        AuthScreenMode.ACCOUNT_MANAGEMENT -> "Your Account"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold
                )

                Spacer(modifier = Modifier.size(48.dp))
            }

            Spacer(modifier = Modifier.height(12.dp))

            // MAYUR brand header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(PeacockTeal.copy(alpha = 0.25f), RoyalGold.copy(alpha = 0.2f))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = AppBranding.LOGO_DRAWABLE_RES),
                        contentDescription = "MAYUR logo",
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = AppBranding.APP_NAME,
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = when (mode) {
                        AuthScreenMode.SIGN_IN -> "Sign in to unlock Virtual Pet Mayur, Online Audio Downloads, Ambient Weather, Festival Atmosphere, and Seek Bar Styles."
                        AuthScreenMode.CREATE_ACCOUNT -> "Create a free account. Your local playlists, profile, and library always stay private on this device."
                        AuthScreenMode.FORGOT_PASSWORD -> "We'll send a secure reset link to your email address."
                        AuthScreenMode.ACCOUNT_MANAGEMENT -> "Manage your MAYUR sign-in. Your music, videos, and local data always remain on your device."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Banners (Firebase unavailable, session expired, error, success notice)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AnimatedVisibility(visible = !authState.isFirebaseAvailable) {
                    AuthBannerCard(
                        text = "Online sign-in is currently unavailable. Offline music and Guest Mode continue working normally.",
                        accent = RoyalGold,
                        icon = Icons.Rounded.ErrorOutline,
                        tag = "auth_unavailable_banner"
                    )
                }

                AnimatedVisibility(visible = !authState.sessionExpiredNotice.isNullOrBlank()) {
                    AuthBannerCard(
                        text = authState.sessionExpiredNotice.orEmpty(),
                        accent = RoyalGold,
                        icon = Icons.Rounded.ErrorOutline,
                        tag = "auth_expired_banner"
                    )
                }

                AnimatedVisibility(visible = !authState.lastErrorMessage.isNullOrBlank()) {
                    AuthBannerCard(
                        text = authState.lastErrorMessage.orEmpty(),
                        accent = DangerRed,
                        icon = Icons.Rounded.ErrorOutline,
                        tag = "auth_error_banner"
                    )
                }

                AnimatedVisibility(visible = !authState.statusNotice.isNullOrBlank()) {
                    AuthBannerCard(
                        text = authState.statusNotice.orEmpty(),
                        accent = PeacockTeal,
                        icon = Icons.Rounded.CheckCircle,
                        tag = "auth_status_banner"
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Main content card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp),
                shape = RoundedCornerShape(24.dp),
                color = CardSurface,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    when (mode) {
                        AuthScreenMode.SIGN_IN -> {
                            AuthEmailField(
                                value = email,
                                onValueChange = {
                                    email = it
                                    onClearFeedback()
                                },
                                isError = emailError != null,
                                supportingText = emailError,
                                enabled = !authState.isBusy
                            )

                            AuthPasswordField(
                                value = password,
                                onValueChange = {
                                    password = it
                                    onClearFeedback()
                                },
                                label = "Password",
                                visible = passwordVisible,
                                onToggleVisibility = { passwordVisible = !passwordVisible },
                                imeAction = ImeAction.Done,
                                onDone = { onSignInWithEmail(email, password) },
                                enabled = !authState.isBusy,
                                fieldTag = "auth_password_input",
                                toggleTag = "auth_password_visibility_toggle"
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(
                                    onClick = {
                                        onClearFeedback()
                                        mode = AuthScreenMode.FORGOT_PASSWORD
                                    },
                                    enabled = !authState.isBusy,
                                    modifier = Modifier.testTag("auth_forgot_password_button")
                                ) {
                                    Text(
                                        text = "Forgot password?",
                                        color = RoyalGold,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }

                            Button(
                                onClick = { onSignInWithEmail(email, password) },
                                enabled = !authState.isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("auth_email_signin_button"),
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PeacockTeal,
                                    contentColor = Color(0xFF041413)
                                )
                            ) {
                                if (authState.isBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = Color(0xFF041413)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                }
                                Text(
                                    text = "Sign In with Email",
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            AuthOrDivider()

                            GoogleSignInButton(
                                enabled = !authState.isBusy,
                                onClick = onSignInWithGoogle
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "New to MAYUR?",
                                    color = MutedText,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                TextButton(
                                    onClick = {
                                        onClearFeedback()
                                        password = ""
                                        confirmPassword = ""
                                        mode = AuthScreenMode.CREATE_ACCOUNT
                                    },
                                    enabled = !authState.isBusy,
                                    modifier = Modifier.testTag("auth_switch_to_signup_button")
                                ) {
                                    Text(
                                        text = "Create account",
                                        color = RoyalGold,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        AuthScreenMode.CREATE_ACCOUNT -> {
                            OutlinedTextField(
                                value = displayName,
                                onValueChange = { displayName = it.take(40) },
                                label = { Text("Display name (optional)") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Person,
                                        contentDescription = null,
                                        tint = MutedText
                                    )
                                },
                                singleLine = true,
                                enabled = !authState.isBusy,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                colors = authFieldColors(),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("auth_display_name_input")
                            )

                            AuthEmailField(
                                value = email,
                                onValueChange = {
                                    email = it
                                    onClearFeedback()
                                },
                                isError = emailError != null,
                                supportingText = emailError,
                                enabled = !authState.isBusy
                            )

                            AuthPasswordField(
                                value = password,
                                onValueChange = {
                                    password = it
                                    onClearFeedback()
                                },
                                label = "Password",
                                visible = passwordVisible,
                                onToggleVisibility = { passwordVisible = !passwordVisible },
                                imeAction = ImeAction.Next,
                                onDone = {},
                                enabled = !authState.isBusy,
                                fieldTag = "auth_password_input",
                                toggleTag = "auth_password_visibility_toggle"
                            )

                            // Live password strength checklist
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ElevatedCardSurface)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                PasswordRuleRow("At least 8 characters", passwordCheck.hasMinLength)
                                PasswordRuleRow("Uppercase & lowercase letters", passwordCheck.hasUppercase && passwordCheck.hasLowercase)
                                PasswordRuleRow("At least one number", passwordCheck.hasDigit)
                            }

                            AuthPasswordField(
                                value = confirmPassword,
                                onValueChange = {
                                    confirmPassword = it
                                    onClearFeedback()
                                },
                                label = "Confirm password",
                                visible = confirmPasswordVisible,
                                onToggleVisibility = { confirmPasswordVisible = !confirmPasswordVisible },
                                isError = confirmError != null,
                                supportingText = confirmError,
                                imeAction = ImeAction.Done,
                                onDone = {
                                    onCreateAccountWithEmail(email, password, confirmPassword, displayName)
                                },
                                enabled = !authState.isBusy,
                                fieldTag = "auth_confirm_password_input",
                                toggleTag = "auth_confirm_password_visibility_toggle"
                            )

                            Button(
                                onClick = {
                                    onCreateAccountWithEmail(email, password, confirmPassword, displayName)
                                },
                                enabled = !authState.isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("auth_create_account_submit_button"),
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = RoyalGold,
                                    contentColor = Color(0xFF1A1202)
                                )
                            ) {
                                if (authState.isBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = Color(0xFF1A1202)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                }
                                Text(
                                    text = "Create Free Account",
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            AuthOrDivider()

                            GoogleSignInButton(
                                enabled = !authState.isBusy,
                                onClick = onSignInWithGoogle
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Already have an account?",
                                    color = MutedText,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                TextButton(
                                    onClick = {
                                        onClearFeedback()
                                        password = ""
                                        confirmPassword = ""
                                        mode = AuthScreenMode.SIGN_IN
                                    },
                                    enabled = !authState.isBusy,
                                    modifier = Modifier.testTag("auth_switch_to_signin_button")
                                ) {
                                    Text(
                                        text = "Sign in",
                                        color = PeacockTeal,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        AuthScreenMode.FORGOT_PASSWORD -> {
                            AuthEmailField(
                                value = email,
                                onValueChange = {
                                    email = it
                                    onClearFeedback()
                                },
                                isError = emailError != null,
                                supportingText = emailError,
                                enabled = !authState.isBusy,
                                imeAction = ImeAction.Done,
                                onDone = { onSendPasswordReset(email) }
                            )

                            Button(
                                onClick = { onSendPasswordReset(email) },
                                enabled = !authState.isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("auth_send_reset_button"),
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PeacockTeal,
                                    contentColor = Color(0xFF041413)
                                )
                            ) {
                                if (authState.isBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = Color(0xFF041413)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                }
                                Text(
                                    text = "Send Password Reset Email",
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            TextButton(
                                onClick = {
                                    onClearFeedback()
                                    mode = AuthScreenMode.SIGN_IN
                                },
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .testTag("auth_back_to_signin_button")
                            ) {
                                Text("Back to Sign In", color = MutedText)
                            }
                        }

                        AuthScreenMode.ACCOUNT_MANAGEMENT -> {
                            AccountManagementSection(
                                authState = authState,
                                onResendVerification = onResendEmailVerification,
                                onSignOut = onSignOut,
                                onRequestDeleteAccount = { showDeleteAccountDialog = true }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Continue as Guest action (when not signed in)
            if (!authState.isSignedIn) {
                OutlinedButton(
                    onClick = {
                        onContinueAsGuest()
                        onClose()
                    },
                    enabled = !authState.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp)
                        .heightIn(min = 50.dp)
                        .testTag("auth_continue_guest_button"),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = null,
                        tint = RoyalGold,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Continue as Guest (Unlimited Music & Video)",
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Guest Mode includes unlimited online music, online videos, and offline playback. Sign in to unlock Virtual Pet Mayur, audio downloads, weather & festival atmosphere, and custom seek bar styles.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .widthIn(max = 480.dp)
                        .padding(horizontal = 8.dp)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Privacy reassurance footer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.04f))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = PeacockTeal,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Your offline songs, local playlists, profile photo, and MAYUR pet progress remain privately stored on your device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedText
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showDeleteAccountDialog && authState.isSignedIn) {
        DeleteAccountReauthDialog(
            authState = authState,
            onDismiss = { showDeleteAccountDialog = false },
            onConfirmEmailDelete = { currentPassword ->
                showDeleteAccountDialog = false
                onDeleteEmailAccount(currentPassword)
            },
            onConfirmGoogleDelete = {
                showDeleteAccountDialog = false
                onDeleteGoogleAccount()
            }
        )
    }
}

@Composable
private fun AccountManagementSection(
    authState: AuthSessionState,
    onResendVerification: () -> Unit,
    onSignOut: () -> Unit,
    onRequestDeleteAccount: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ElevatedCardSurface)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(PeacockTeal.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountCircle,
                    contentDescription = "Account icon",
                    tint = PeacockTeal,
                    modifier = Modifier.size(28.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = authState.displayName?.takeIf { it.isNotBlank() } ?: "MAYUR Listener",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold
                )
                if (!authState.email.isNullOrBlank()) {
                    Text(
                        text = authState.email,
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedText
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = if (authState.isEmailVerified || authState.provider == AuthProviderType.GOOGLE) PeacockTeal else RoyalGold,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = buildString {
                            append(authState.provider.displayLabel)
                            if (authState.provider == AuthProviderType.EMAIL_PASSWORD) {
                                append(if (authState.isEmailVerified) " • Verified" else " • Email not verified")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (authState.isEmailVerified || authState.provider == AuthProviderType.GOOGLE) PeacockTeal else RoyalGold
                    )
                }
            }
        }

        if (authState.provider == AuthProviderType.EMAIL_PASSWORD && !authState.isEmailVerified) {
            OutlinedButton(
                onClick = onResendVerification,
                enabled = !authState.isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("auth_resend_verification_button"),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.6f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = RoyalGold)
            ) {
                Icon(
                    imageVector = Icons.Rounded.MarkEmailRead,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Resend Verification Email")
            }
        }

        OutlinedButton(
            onClick = onSignOut,
            enabled = !authState.isBusy,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .testTag("auth_sign_out_button"),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Logout,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Sign Out to Guest Mode")
        }

        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

        TextButton(
            onClick = onRequestDeleteAccount,
            enabled = !authState.isBusy,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("auth_delete_account_button"),
            colors = ButtonDefaults.textButtonColors(contentColor = DangerRed)
        ) {
            Icon(
                imageVector = Icons.Rounded.DeleteForever,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Delete Account",
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun DeleteAccountReauthDialog(
    authState: AuthSessionState,
    onDismiss: () -> Unit,
    onConfirmEmailDelete: (currentPassword: String) -> Unit,
    onConfirmGoogleDelete: () -> Unit
) {
    var currentPassword by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        titleContentColor = Color.White,
        textContentColor = MutedText,
        title = {
            Text(
                text = "Delete Account?",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "This permanently deletes your MAYUR sign-in account. Your offline music, local playlists, and profile photo on this device will not be erased."
                )
                if (authState.provider == AuthProviderType.EMAIL_PASSWORD) {
                    Text(
                        text = "For security, please re-enter your current password to confirm:",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                    AuthPasswordField(
                        value = currentPassword,
                        onValueChange = { currentPassword = it },
                        label = "Current password",
                        visible = passwordVisible,
                        onToggleVisibility = { passwordVisible = !passwordVisible },
                        imeAction = ImeAction.Done,
                        onDone = {
                            if (currentPassword.isNotEmpty()) {
                                onConfirmEmailDelete(currentPassword)
                            }
                        },
                        enabled = true,
                        fieldTag = "auth_delete_reauth_password_input",
                        toggleTag = "auth_delete_reauth_password_toggle"
                    )
                } else {
                    Text(
                        text = "You will be asked to confirm your Google account before deletion completes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = RoyalGold
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (authState.provider == AuthProviderType.GOOGLE) {
                        onConfirmGoogleDelete()
                    } else {
                        onConfirmEmailDelete(currentPassword)
                    }
                },
                enabled = authState.provider == AuthProviderType.GOOGLE || currentPassword.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = DangerRed,
                    contentColor = Color.White
                ),
                modifier = Modifier.testTag("auth_confirm_delete_button")
            ) {
                Text("Confirm Delete")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("auth_cancel_delete_button")
            ) {
                Text("Cancel", color = Color.White)
            }
        }
    )
}

@Composable
private fun AuthEmailField(
    value: String,
    onValueChange: (String) -> Unit,
    isError: Boolean,
    supportingText: String?,
    enabled: Boolean,
    imeAction: ImeAction = ImeAction.Next,
    onDone: () -> Unit = {}
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text("Email address") },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Email,
                contentDescription = null,
                tint = MutedText
            )
        },
        isError = isError,
        supportingText = supportingText?.let { msg ->
            { Text(text = msg, color = DangerRed) }
        },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Email,
            imeAction = imeAction
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        colors = authFieldColors(),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("auth_email_input")
    )
}

@Composable
private fun AuthPasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    visible: Boolean,
    onToggleVisibility: () -> Unit,
    imeAction: ImeAction,
    onDone: () -> Unit,
    enabled: Boolean,
    fieldTag: String,
    toggleTag: String,
    isError: Boolean = false,
    supportingText: String? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = MutedText
            )
        },
        trailingIcon = {
            IconButton(
                onClick = onToggleVisibility,
                modifier = Modifier.testTag(toggleTag)
            ) {
                Icon(
                    imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (visible) "Hide password" else "Show password",
                    tint = MutedText
                )
            }
        },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        isError = isError,
        supportingText = supportingText?.let { msg ->
            { Text(text = msg, color = DangerRed) }
        },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = imeAction
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        colors = authFieldColors(),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(fieldTag)
    )
}

@Composable
private fun GoogleSignInButton(
    enabled: Boolean,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag("auth_google_signin_button"),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Color.White.copy(alpha = 0.06f),
            contentColor = Color.White
        )
    ) {
        Text(
            text = "G",
            fontWeight = FontWeight.ExtraBold,
            color = RoyalGold,
            fontSize = 18.sp
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = "Continue with Google",
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun AuthOrDivider() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f), color = Color.White.copy(alpha = 0.1f))
        Text(
            text = "OR",
            style = MaterialTheme.typography.labelSmall,
            color = MutedText
        )
        HorizontalDivider(modifier = Modifier.weight(1f), color = Color.White.copy(alpha = 0.1f))
    }
}

@Composable
private fun PasswordRuleRow(label: String, satisfied: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = if (satisfied) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (satisfied) PeacockTeal else MutedText.copy(alpha = 0.65f),
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = if (satisfied) Color.White else MutedText
        )
    }
}

@Composable
private fun AuthBannerCard(
    text: String,
    accent: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.14f))
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White
        )
    }
}

@Composable
private fun authFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    focusedBorderColor = PeacockTeal,
    unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
    focusedLabelColor = PeacockTeal,
    unfocusedLabelColor = MutedText,
    cursorColor = PeacockTeal,
    errorBorderColor = DangerRed,
    errorLabelColor = DangerRed,
    focusedContainerColor = ElevatedCardSurface,
    unfocusedContainerColor = ElevatedCardSurface
)
