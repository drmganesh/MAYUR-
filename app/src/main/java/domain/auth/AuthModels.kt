package domain.auth

import com.example.model.Song

enum class AuthProviderType(val analyticsValue: String, val displayLabel: String) {
    GUEST("guest", "Guest Mode"),
    EMAIL_PASSWORD("email", "Email & Password"),
    GOOGLE("google", "Google")
}

enum class AuthScreenMode {
    SIGN_IN,
    CREATE_ACCOUNT,
    FORGOT_PASSWORD,
    ACCOUNT_MANAGEMENT
}

/**
 * Immutable snapshot of MAYUR's current authentication and guest access state.
 * Never holds passwords or raw Firebase ID tokens.
 */
data class AuthSessionState(
    val isSignedIn: Boolean = false,
    val uid: String? = null,
    val email: String? = null,
    val displayName: String? = null,
    val isEmailVerified: Boolean = false,
    val provider: AuthProviderType = AuthProviderType.GUEST,
    val isFirebaseAvailable: Boolean = true,
    val isBusy: Boolean = false,
    val lastErrorMessage: String? = null,
    val statusNotice: String? = null,
    val sessionExpiredNotice: String? = null
) {
    val isGuest: Boolean
        get() = !isSignedIn
}

sealed class AuthActionResult {
    data class Success(val message: String? = null) : AuthActionResult()
    data object Cancelled : AuthActionResult()
    data class Error(val message: String) : AuthActionResult()
}

data class PasswordValidationResult(
    val isValid: Boolean,
    val hasMinLength: Boolean,
    val hasUppercase: Boolean,
    val hasLowercase: Boolean,
    val hasDigit: Boolean,
    val errorMessage: String? = null
)

/**
 * Pure validation utilities for email and password authentication inputs.
 */
object AuthInputValidator {
    const val MIN_PASSWORD_LENGTH = 8

    private val EMAIL_REGEX = Regex(
        pattern = "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$"
    )

    fun validateEmail(rawEmail: String): String? {
        val trimmed = rawEmail.trim()
        if (trimmed.isEmpty()) return "Please enter your email address."
        if (trimmed.length > 254 || !EMAIL_REGEX.matches(trimmed)) {
            return "Please enter a valid email address."
        }
        return null
    }

    fun validatePassword(password: String): PasswordValidationResult {
        val hasMinLength = password.length >= MIN_PASSWORD_LENGTH
        val hasUppercase = password.any { it.isUpperCase() }
        val hasLowercase = password.any { it.isLowerCase() }
        val hasDigit = password.any { it.isDigit() }
        val error = when {
            password.isEmpty() -> "Please enter a password."
            !hasMinLength -> "Password must be at least $MIN_PASSWORD_LENGTH characters."
            !hasUppercase || !hasLowercase -> "Include both uppercase and lowercase letters."
            !hasDigit -> "Include at least one number."
            else -> null
        }
        return PasswordValidationResult(
            isValid = error == null,
            hasMinLength = hasMinLength,
            hasUppercase = hasUppercase,
            hasLowercase = hasLowercase,
            hasDigit = hasDigit,
            errorMessage = error
        )
    }

    fun validateSignInPassword(password: String): String? {
        return if (password.isEmpty()) "Please enter your password." else null
    }

    fun validateConfirmPassword(password: String, confirmPassword: String): String? {
        return when {
            confirmPassword.isEmpty() -> "Please confirm your password."
            password != confirmPassword -> "Passwords do not match."
            else -> null
        }
    }
}

/**
 * Guest playback policy for MAYUR:
 * Online music, online video, and offline music playback are completely unlimited
 * in Guest Mode with zero track counting, quotas, or playback login prompts.
 */
object GuestOnlinePlaybackPolicy {
    enum class GateDecision {
        ALLOW
    }

    fun trackKey(song: Song): String {
        val url = song.contentUrl.trim()
        if (url.isNotEmpty()) return "url:$url"
        val uriText = runCatching { song.uri.toString().trim() }.getOrDefault("")
        if (uriText.isNotEmpty()) return "uri:$uriText"
        return "id:${song.id}"
    }

    fun evaluateStartRequest(
        isOnlineTrack: Boolean,
        requestedTrackKey: String,
        isSignedIn: Boolean,
        activeOnlineTrackKey: String? = null,
        isBackgroundResumption: Boolean = false
    ): GateDecision = GateDecision.ALLOW

    fun shouldCountPlaybackStart(
        isOnlineTrack: Boolean,
        startedTrackKey: String,
        isSignedIn: Boolean,
        activeOnlineTrackKey: String? = null,
        isBackgroundResumption: Boolean = false
    ): Boolean = false
}
