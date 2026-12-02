package data.auth

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.auth.auth
import data.analytics.MayurAnalyticsManager
import data.preferences.MayurAuthPreferences
import domain.auth.AuthActionResult
import domain.auth.AuthInputValidator
import domain.auth.AuthProviderType
import domain.auth.AuthSessionState
import domain.auth.GuestOnlinePlaybackPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Lightweight user snapshot decoupled from Firebase SDK types for deterministic testing.
 */
data class AuthUserSnapshot(
    val uid: String,
    val email: String?,
    val displayName: String?,
    val isEmailVerified: Boolean,
    val provider: AuthProviderType
)

/**
 * Gateway wrapping Firebase Authentication & Jetpack Credential Manager operations.
 * Allows clean production execution AND full Robolectric unit testing without network calls.
 */
interface MayurAuthGateway {
    val isAvailable: Boolean
    fun currentUser(): AuthUserSnapshot?
    fun observeAuthState(onChanged: (AuthUserSnapshot?) -> Unit): () -> Unit
    suspend fun signUpWithEmail(email: String, password: String, displayName: String?): AuthUserSnapshot
    suspend fun signInWithEmail(email: String, password: String): AuthUserSnapshot
    suspend fun signInWithGoogleIdToken(idToken: String): AuthUserSnapshot
    suspend fun sendPasswordResetEmail(email: String)
    suspend fun sendEmailVerification()
    suspend fun reloadCurrentUser(): AuthUserSnapshot?
    suspend fun signOut()
    suspend fun deleteAccountWithPassword(email: String, password: String)
    suspend fun deleteAccountWithGoogleIdToken(idToken: String)
}

class FirebaseMayurAuthGateway(private val appContext: Context) : MayurAuthGateway {

    private val firebaseAuth: FirebaseAuth? by lazy {
        runCatching {
            if (FirebaseApp.getApps(appContext).isEmpty()) {
                FirebaseApp.initializeApp(appContext)
            }
            Firebase.auth
        }.getOrElse { err ->
            Log.w(TAG, "Firebase Auth unavailable on this device: ${err.javaClass.simpleName}")
            null
        }
    }

    override val isAvailable: Boolean
        get() = firebaseAuth != null

    override fun currentUser(): AuthUserSnapshot? = firebaseAuth?.currentUser?.toSnapshot()

    override fun observeAuthState(onChanged: (AuthUserSnapshot?) -> Unit): () -> Unit {
        val auth = firebaseAuth ?: run {
            onChanged(null)
            return {}
        }
        val listener = FirebaseAuth.AuthStateListener { state ->
            onChanged(state.currentUser?.toSnapshot())
        }
        auth.addAuthStateListener(listener)
        return { auth.removeAuthStateListener(listener) }
    }

    override suspend fun signUpWithEmail(
        email: String,
        password: String,
        displayName: String?
    ): AuthUserSnapshot {
        val auth = requireAuth()
        val result = auth.createUserWithEmailAndPassword(email, password).await()
        val user = result.user ?: throw IllegalStateException("Account created but user session was empty.")
        val cleanName = displayName?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanName != null) {
            runCatching {
                user.updateProfile(
                    UserProfileChangeRequest.Builder().setDisplayName(cleanName).build()
                ).await()
            }
        }
        // Best-effort verification email; never fails registration if email delivery is throttled
        runCatching { user.sendEmailVerification().await() }
        return user.toSnapshot()
    }

    override suspend fun signInWithEmail(email: String, password: String): AuthUserSnapshot {
        val auth = requireAuth()
        val result = auth.signInWithEmailAndPassword(email, password).await()
        val user = result.user ?: throw IllegalStateException("Sign in succeeded but session was empty.")
        return user.toSnapshot()
    }

    override suspend fun signInWithGoogleIdToken(idToken: String): AuthUserSnapshot {
        val auth = requireAuth()
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        val result = auth.signInWithCredential(credential).await()
        val user = result.user ?: throw IllegalStateException("Google sign-in succeeded but session was empty.")
        return user.toSnapshot()
    }

    override suspend fun sendPasswordResetEmail(email: String) {
        requireAuth().sendPasswordResetEmail(email).await()
    }

    override suspend fun sendEmailVerification() {
        val user = requireAuth().currentUser
            ?: throw IllegalStateException("Please sign in first to verify your email.")
        user.sendEmailVerification().await()
    }

    override suspend fun reloadCurrentUser(): AuthUserSnapshot? {
        val auth = firebaseAuth ?: return null
        val user = auth.currentUser ?: return null
        user.reload().await()
        return auth.currentUser?.toSnapshot()
    }

    override suspend fun signOut() {
        firebaseAuth?.signOut()
    }

    override suspend fun deleteAccountWithPassword(email: String, password: String) {
        val user = requireAuth().currentUser
            ?: throw IllegalStateException("You are not currently signed in.")
        val credential = EmailAuthProvider.getCredential(email, password)
        user.reauthenticate(credential).await()
        user.delete().await()
    }

    override suspend fun deleteAccountWithGoogleIdToken(idToken: String) {
        val user = requireAuth().currentUser
            ?: throw IllegalStateException("You are not currently signed in.")
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        user.reauthenticate(credential).await()
        user.delete().await()
    }

    private fun requireAuth(): FirebaseAuth {
        return firebaseAuth ?: throw FirebaseUnavailableException()
    }

    private fun FirebaseUser.toSnapshot(): AuthUserSnapshot {
        val hasGoogle = providerData.any { it.providerId == GoogleAuthProvider.PROVIDER_ID }
        val providerType = when {
            hasGoogle -> AuthProviderType.GOOGLE
            else -> AuthProviderType.EMAIL_PASSWORD
        }
        return AuthUserSnapshot(
            uid = uid,
            email = email,
            displayName = displayName,
            isEmailVerified = isEmailVerified,
            provider = providerType
        )
    }

    private companion object {
        const val TAG = "MayurAuthGateway"
    }
}

class FirebaseUnavailableException : IllegalStateException(
    "Authentication service is currently unavailable. You can continue using Guest Mode and offline music."
)

/**
 * Coordinates MAYUR's free Email/Password login, Credential Manager Google Sign-In,
 * Guest Mode, encrypted guest online-play count, account deletion with reauthentication,
 * and expired-session handling — strictly preserving all local music data on-device.
 */
class MayurAuthRepository(
    private val appContext: Context,
    private val authPreferences: MayurAuthPreferences,
    private val analyticsManager: MayurAnalyticsManager,
    private val gateway: MayurAuthGateway = FirebaseMayurAuthGateway(appContext),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val _authState = MutableStateFlow(
        AuthSessionState(isFirebaseAvailable = gateway.isAvailable)
    )
    val authState: StateFlow<AuthSessionState> = _authState.asStateFlow()

    @Volatile
    private var activeOnlineTrackKey: String? = null

    private var removeAuthListener: (() -> Unit)? = null

    init {
        val initialUser = runCatching { gateway.currentUser() }.getOrNull()
        applyUserSnapshot(initialUser)
        removeAuthListener = runCatching {
            gateway.observeAuthState { snapshot ->
                applyUserSnapshot(snapshot)
            }
        }.getOrNull()
    }

    private fun applyUserSnapshot(snapshot: AuthUserSnapshot?) {
        _authState.update { current ->
            if (snapshot != null) {
                current.copy(
                    isSignedIn = true,
                    uid = snapshot.uid,
                    email = snapshot.email,
                    displayName = snapshot.displayName,
                    isEmailVerified = snapshot.isEmailVerified,
                    provider = snapshot.provider,
                    isFirebaseAvailable = gateway.isAvailable
                )
            } else {
                current.copy(
                    isSignedIn = false,
                    uid = null,
                    email = null,
                    displayName = null,
                    isEmailVerified = false,
                    provider = AuthProviderType.GUEST,
                    isFirebaseAvailable = gateway.isAvailable
                )
            }
        }
        scope.launch {
            authPreferences.setEncryptedAccountProviderHint(snapshot?.provider?.name)
        }
    }

    // -------------------------------------------------------------------------
    // UNLIMITED GUEST ONLINE & OFFLINE PLAYBACK
    // -------------------------------------------------------------------------

    fun evaluateOnlineTrackStart(
        isOnlineTrack: Boolean,
        trackKey: String,
        isBackgroundResumption: Boolean = false
    ): GuestOnlinePlaybackPolicy.GateDecision = GuestOnlinePlaybackPolicy.GateDecision.ALLOW

    /**
     * Online music and video playback are unlimited in Guest Mode and are never counted.
     */
    suspend fun recordOnlineTrackPlaybackStarted(
        isOnlineTrack: Boolean,
        trackKey: String,
        isBackgroundResumption: Boolean = false
    ): Boolean {
        activeOnlineTrackKey = if (isOnlineTrack) trackKey else null
        return false
    }

    fun clearActiveOnlineTrackKey() {
        activeOnlineTrackKey = null
    }

    // -------------------------------------------------------------------------
    // EMAIL & PASSWORD AUTHENTICATION
    // -------------------------------------------------------------------------

    suspend fun createAccountWithEmail(
        rawEmail: String,
        password: String,
        confirmPassword: String,
        localDisplayName: String? = null
    ): AuthActionResult {
        val email = rawEmail.trim()
        AuthInputValidator.validateEmail(email)?.let { return setError(it) }
        val passCheck = AuthInputValidator.validatePassword(password)
        if (!passCheck.isValid) return setError(passCheck.errorMessage ?: "Please choose a stronger password.")
        AuthInputValidator.validateConfirmPassword(password, confirmPassword)?.let { return setError(it) }

        setBusy(true)
        return try {
            val user = gateway.signUpWithEmail(email, password, localDisplayName)
            authPreferences.setExplicitGuestMode(false)
            applyUserSnapshot(user)
            analyticsManager.logSignupSuccess(AuthProviderType.EMAIL_PASSWORD.analyticsValue)
            val notice = "Account created! A verification email has been sent to your inbox."
            _authState.update {
                it.copy(isBusy = false, lastErrorMessage = null, statusNotice = notice, sessionExpiredNotice = null)
            }
            AuthActionResult.Success(notice)
        } catch (e: CancellationException) {
            setBusy(false)
            throw e
        } catch (e: Exception) {
            setError(mapAuthError(e, isSignUp = true))
        }
    }

    suspend fun signInWithEmail(rawEmail: String, password: String): AuthActionResult {
        val email = rawEmail.trim()
        AuthInputValidator.validateEmail(email)?.let { return setError(it) }
        AuthInputValidator.validateSignInPassword(password)?.let { return setError(it) }

        setBusy(true)
        return try {
            val user = gateway.signInWithEmail(email, password)
            authPreferences.setExplicitGuestMode(false)
            applyUserSnapshot(user)
            analyticsManager.logLoginSuccess(AuthProviderType.EMAIL_PASSWORD.analyticsValue)
            val notice = "Welcome back! Your local music and playlists are right here."
            _authState.update {
                it.copy(isBusy = false, lastErrorMessage = null, statusNotice = notice, sessionExpiredNotice = null)
            }
            AuthActionResult.Success(notice)
        } catch (e: CancellationException) {
            setBusy(false)
            throw e
        } catch (e: Exception) {
            setError(mapAuthError(e, isSignUp = false))
        }
    }

    suspend fun sendPasswordResetEmail(rawEmail: String): AuthActionResult {
        val email = rawEmail.trim()
        AuthInputValidator.validateEmail(email)?.let { return setError(it) }

        setBusy(true)
        return try {
            gateway.sendPasswordResetEmail(email)
            val notice = "If an account exists for that email, a password reset link has been sent."
            _authState.update {
                it.copy(isBusy = false, lastErrorMessage = null, statusNotice = notice)
            }
            AuthActionResult.Success(notice)
        } catch (e: CancellationException) {
            setBusy(false)
            throw e
        } catch (e: Exception) {
            setError(mapAuthError(e, isPasswordReset = true))
        }
    }

    suspend fun resendEmailVerification(): AuthActionResult {
        setBusy(true)
        return try {
            gateway.sendEmailVerification()
            val notice = "Verification email sent. Please check your inbox."
            _authState.update {
                it.copy(isBusy = false, lastErrorMessage = null, statusNotice = notice)
            }
            AuthActionResult.Success(notice)
        } catch (e: CancellationException) {
            setBusy(false)
            throw e
        } catch (e: Exception) {
            setError(mapAuthError(e))
        }
    }

    // -------------------------------------------------------------------------
    // GOOGLE SIGN-IN VIA JETPACK CREDENTIAL MANAGER
    // -------------------------------------------------------------------------

    /**
     * Interactive Google Sign-In using strictly [GetSignInWithGoogleOption] (one option per request
     * for Android API 36 bottom-sheet responsiveness) and `R.string.default_web_client_id`.
     * Requests only identity authentication — never Contacts, Gmail, or Drive scopes.
     */
    suspend fun signInWithGoogle(activity: Activity): AuthActionResult {
        val webClientId = resolveDefaultWebClientId(appContext)
            ?: return setError("Google Sign-In is not configured yet in this build.")

        setBusy(true)
        return try {
            val credentialManager = CredentialManager.create(activity)
            val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = webClientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(signInOption)
                .build()
            val response = credentialManager.getCredential(activity, request)
            val cred = response.credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val idToken = GoogleIdTokenCredential.createFrom(cred.data).idToken
                signInWithGoogleIdTokenInternal(idToken)
            } else {
                setError("Google Sign-In returned an unexpected credential format.")
            }
        } catch (e: GetCredentialCancellationException) {
            // Keep diagnostic warning without logging tokens or emails
            Log.w(TAG, "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            _authState.update {
                it.copy(isBusy = false, lastErrorMessage = "Google sign-in was cancelled.")
            }
            AuthActionResult.Cancelled
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No Google account credential available: ${e.javaClass.simpleName}")
            setError("No Google account is available on this device. You can sign in with email or continue as Guest.")
        } catch (e: CancellationException) {
            setBusy(false)
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Google Sign-In failed: ${e.javaClass.simpleName}")
            setError(mapAuthError(e, isGoogleSignIn = true))
        }
    }

    /**
     * Non-blocking silent startup sign-in check using strictly [GetGoogleIdOption] in its own
     * single-option request. Skipped if the user explicitly chose Guest Mode or signed out.
     */
    suspend fun attemptSilentGoogleSignIn(context: Context) {
        if (_authState.value.isSignedIn || !gateway.isAvailable) return
        val stored = authPreferences.getLocalStateOnce()
        if (stored.explicitGuestMode) return
        val webClientId = resolveDefaultWebClientId(appContext) ?: return

        try {
            val credentialManager = CredentialManager.create(context)
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(true)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()
            val cred = credentialManager.getCredential(context, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val idToken = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val user = gateway.signInWithGoogleIdToken(idToken)
                applyUserSnapshot(user)
                analyticsManager.logLoginSuccess(AuthProviderType.GOOGLE.analyticsValue)
            }
        } catch (_: Exception) {
            // Silent check failure simply leaves the user smoothly in Guest Mode
        }
    }

    /**
     * Internal/testable entry point once a Google ID token has been retrieved from Credential Manager.
     */
    internal suspend fun signInWithGoogleIdTokenInternal(idToken: String): AuthActionResult {
        setBusy(true)
        return try {
            val user = gateway.signInWithGoogleIdToken(idToken)
            authPreferences.setExplicitGuestMode(false)
            applyUserSnapshot(user)
            analyticsManager.logLoginSuccess(AuthProviderType.GOOGLE.analyticsValue)
            val notice = "Signed in with Google. Your local playlists and profile are preserved."
            _authState.update {
                it.copy(isBusy = false, lastErrorMessage = null, statusNotice = notice, sessionExpiredNotice = null)
            }
            AuthActionResult.Success(notice)
        } catch (e: CancellationException) {
            setBusy(false)
            throw e
        } catch (e: Exception) {
            setError(mapAuthError(e, isGoogleSignIn = true))
        }
    }

    // -------------------------------------------------------------------------
    // ACCOUNT MANAGEMENT: SIGN OUT, DELETE ACCOUNT, EXPIRED SESSIONS
    // -------------------------------------------------------------------------

    /**
     * Signs out cleanly inside [NonCancellable], clears Credential Manager state,
     * and transitions to Guest Mode while keeping ALL local Room/DataStore user data intact.
     */
    suspend fun signOutToGuestMode(): AuthActionResult {
        setBusy(true)
        return withContext(NonCancellable) {
            try {
                runCatching {
                    CredentialManager.create(appContext)
                        .clearCredentialState(ClearCredentialStateRequest())
                }.onFailure { err ->
                    Log.w(TAG, "Credential state clear skipped: ${err.javaClass.simpleName}")
                }
                gateway.signOut()
                authPreferences.setExplicitGuestMode(true)
                applyUserSnapshot(null)
                val notice = "Signed out. Continuing in Guest Mode with all your local music intact."
                _authState.update {
                    it.copy(isBusy = false, lastErrorMessage = null, statusNotice = notice, sessionExpiredNotice = null)
                }
                AuthActionResult.Success(notice)
            } catch (e: Exception) {
                setError("Could not complete sign out. Please try again.")
            }
        }
    }

    suspend fun continueAsGuest() {
        authPreferences.setExplicitGuestMode(true)
        _authState.update { it.copy(lastErrorMessage = null, statusNotice = null) }
    }

    /**
     * Deletes an email/password account after mandatory password reauthentication.
     * Local music library, playlists, profile photo, and achievements remain safely on-device.
     */
    suspend fun deleteEmailAccount(currentPassword: String): AuthActionResult {
        val currentEmail = _authState.value.email?.trim().orEmpty()
        if (currentEmail.isEmpty()) {
            return setError("No email account is currently signed in.")
        }
        AuthInputValidator.validateSignInPassword(currentPassword)?.let { return setError(it) }

        setBusy(true)
        return try {
            gateway.deleteAccountWithPassword(currentEmail, currentPassword)
            authPreferences.setExplicitGuestMode(true)
            applyUserSnapshot(null)
            val notice = "Your account has been deleted. Local offline music and playlists remain on this device."
            _authState.update {
                it.copy(isBusy = false, lastErrorMessage = null, statusNotice = notice)
            }
            AuthActionResult.Success(notice)
        } catch (e: CancellationException) {
            setBusy(false)
            throw e
        } catch (e: Exception) {
            setError(mapAuthError(e, isAccountDeletion = true))
        }
    }

    /**
     * Deletes a Google-linked account after fresh Credential Manager reauthentication.
     */
    suspend fun deleteGoogleAccount(activity: Activity): AuthActionResult {
        val webClientId = resolveDefaultWebClientId(appContext)
            ?: return setError("Google reauthentication is not configured in this build.")

        setBusy(true)
        return try {
            val credentialManager = CredentialManager.create(activity)
            val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = webClientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(signInOption)
                .build()
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val idToken = GoogleIdTokenCredential.createFrom(cred.data).idToken
                deleteGoogleAccountWithIdTokenInternal(idToken)
            } else {
                setError("Reauthentication failed: unexpected credential response.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google reauthentication cancelled for account deletion: ${e.message}", e)
            _authState.update {
                it.copy(isBusy = false, lastErrorMessage = "Account deletion cancelled.")
            }
            AuthActionResult.Cancelled
        } catch (e: CancellationException) {
            setBusy(false)
            throw e
        } catch (e: Exception) {
            setError(mapAuthError(e, isAccountDeletion = true))
        }
    }

    internal suspend fun deleteGoogleAccountWithIdTokenInternal(idToken: String): AuthActionResult {
        setBusy(true)
        return try {
            gateway.deleteAccountWithGoogleIdToken(idToken)
            runCatching {
                CredentialManager.create(appContext)
                    .clearCredentialState(ClearCredentialStateRequest())
            }
            authPreferences.setExplicitGuestMode(true)
            applyUserSnapshot(null)
            val notice = "Your account has been deleted. Local offline music and playlists remain on this device."
            _authState.update {
                it.copy(isBusy = false, lastErrorMessage = null, statusNotice = notice)
            }
            AuthActionResult.Success(notice)
        } catch (e: CancellationException) {
            setBusy(false)
            throw e
        } catch (e: Exception) {
            setError(mapAuthError(e, isAccountDeletion = true))
        }
    }

    /**
     * Validates an existing session when returning to foreground.
     * If the account was disabled, deleted, or the session expired, signs out safely to Guest Mode
     * without crashing or interrupting offline playback.
     */
    suspend fun refreshSessionIfSignedIn() {
        if (!_authState.value.isSignedIn || !gateway.isAvailable) return
        try {
            val refreshed = gateway.reloadCurrentUser()
            applyUserSnapshot(refreshed)
        } catch (e: FirebaseAuthInvalidUserException) {
            Log.w(TAG, "Firebase session expired or account revoked: ${e.errorCode}")
            runCatching { gateway.signOut() }
            applyUserSnapshot(null)
            _authState.update {
                it.copy(
                    sessionExpiredNotice = "Your session expired. Sign in again to re-enable account features, or continue enjoying unlimited music and video in Guest Mode."
                )
            }
        } catch (_: FirebaseNetworkException) {
            // Offline: keep existing signed-in state smoothly without disrupting playback
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Non-fatal refresh failure: keep app stable
        }
    }

    fun clearFeedbackMessages() {
        _authState.update {
            it.copy(lastErrorMessage = null, statusNotice = null, sessionExpiredNotice = null)
        }
    }

    fun dispose() {
        removeAuthListener?.invoke()
        removeAuthListener = null
    }

    private fun setBusy(busy: Boolean) {
        _authState.update {
            it.copy(
                isBusy = busy,
                lastErrorMessage = if (busy) null else it.lastErrorMessage
            )
        }
    }

    private fun setError(message: String): AuthActionResult.Error {
        _authState.update {
            it.copy(isBusy = false, lastErrorMessage = message, statusNotice = null)
        }
        return AuthActionResult.Error(message)
    }

    private fun resolveDefaultWebClientId(context: Context): String? {
        return runCatching {
            context.getString(R.string.default_web_client_id).trim().takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    internal fun mapAuthError(
        error: Exception,
        isSignUp: Boolean = false,
        isGoogleSignIn: Boolean = false,
        isPasswordReset: Boolean = false,
        isAccountDeletion: Boolean = false
    ): String {
        if (error is FirebaseUnavailableException) {
            return error.message ?: "Authentication service is unavailable right now."
        }
        if (error is FirebaseNetworkException) {
            return "No internet connection. Please check your network or continue offline in Guest Mode."
        }
        if (error is FirebaseAuthWeakPasswordException) {
            return "Password is too weak. Use at least 8 characters with uppercase, lowercase, and a number."
        }
        if (error is FirebaseAuthUserCollisionException) {
            return "An account with this email already exists. Try signing in instead."
        }
        if (error is FirebaseAuthRecentLoginRequiredException) {
            return "For security, please confirm your credentials again before deleting your account."
        }
        if (error is FirebaseAuthInvalidCredentialsException) {
            return when (error.errorCode) {
                "ERROR_INVALID_EMAIL" -> "Please enter a valid email address."
                "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL" ->
                    if (isAccountDeletion) "Incorrect password. Please re-enter your current password to confirm deletion."
                    else "Incorrect email or password. Please check your credentials and try again."
                else -> "Invalid credentials. Please verify your details and try again."
            }
        }
        if (error is FirebaseAuthInvalidUserException) {
            return when (error.errorCode) {
                "ERROR_USER_DISABLED" -> "This account has been disabled."
                "ERROR_USER_NOT_FOUND" -> "No account was found with this email address."
                else -> "Your session is no longer valid. Please sign in again."
            }
        }
        if (error is FirebaseAuthException) {
            return when (error.errorCode) {
                "ERROR_OPERATION_NOT_ALLOWED" ->
                    "Email/Password sign-in is not enabled yet in Firebase Console. You can sign in with Google or enable Email/Password under Firebase Console → Authentication → Sign-in method."
                "ERROR_TOO_MANY_REQUESTS" ->
                    "Too many attempts. Please wait a moment and try again."
                "ERROR_EMAIL_ALREADY_IN_USE" ->
                    "An account with this email already exists. Try signing in instead."
                "ERROR_NETWORK_REQUEST_FAILED" ->
                    "No internet connection. Please try again when online or continue offline."
                else -> when {
                    isPasswordReset -> "Could not send password reset email. Please verify the address and try again."
                    isAccountDeletion -> "Could not delete your account right now. Please try again."
                    isGoogleSignIn -> "Google sign-in could not be completed. Please try again or continue as Guest."
                    isSignUp -> "Could not create your account right now. Please try again."
                    else -> "Sign in failed. Please check your connection and try again."
                }
            }
        }
        val msg = error.message.orEmpty()
        if (msg.contains("network", ignoreCase = true) || msg.contains("Unable to resolve host", ignoreCase = true)) {
            return "No internet connection. Please check your network or continue offline in Guest Mode."
        }
        return when {
            isPasswordReset -> "Could not send password reset email. Please try again later."
            isAccountDeletion -> "Account deletion could not be completed. Please verify your credentials and try again."
            isGoogleSignIn -> "Google sign-in failed. Please try again or continue as Guest."
            isSignUp -> "Could not create your account right now. Please try again."
            else -> "Authentication failed. Please try again or continue in Guest Mode."
        }
    }

    private companion object {
        const val TAG = "MayurAuth"
    }
}
