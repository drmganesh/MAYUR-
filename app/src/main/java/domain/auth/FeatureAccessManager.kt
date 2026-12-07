package domain.auth

import kotlinx.coroutines.flow.StateFlow

/**
 * The exact set of MAYUR features that require a signed-in account.
 * Online music playback, online video playback, offline music playback,
 * search, browsing, queue controls, background playback, and default seek bar
 * seeking are always unlimited in Guest Mode and must never be added here.
 */
enum class RestrictedFeature(
    val featureId: String,
    val displayName: String,
    val promptTitle: String,
    val promptMessage: String
) {
    VIRTUAL_PET(
        featureId = "virtual_pet",
        displayName = "Virtual Pet Mayur",
        promptTitle = "Sign in to unlock Virtual Pet Mayur",
        promptMessage = "Sign in to unlock Virtual Pet Mayur and interact with your Home companion. Online music, online videos, and offline playback remain unlimited in Guest Mode."
    ),
    ONLINE_AUDIO_DOWNLOAD(
        featureId = "online_audio_download",
        displayName = "Online Audio Downloads",
        promptTitle = "Sign in to download online audio",
        promptMessage = "Sign in to unlock Online Audio Downloads for offline listening. Streaming online music and playing songs already on your device are always unlimited in Guest Mode."
    ),
    AMBIENT_WEATHER(
        featureId = "ambient_weather",
        displayName = "Ambient Weather Mode",
        promptTitle = "Sign in to unlock Ambient Weather Mode",
        promptMessage = "Sign in to unlock weather-reactive ambient effects across MAYUR. No location permission is required, and your local library stays private on this device."
    ),
    FESTIVAL_ATMOSPHERE(
        featureId = "festival_atmosphere",
        displayName = "Festival Atmosphere",
        promptTitle = "Sign in to unlock Festival Atmosphere",
        promptMessage = "Sign in to unlock Festival Atmosphere themes and Indian festival ambient effects. Your local playlists and settings remain private on this device."
    ),
    SEEKBAR_CUSTOMIZATION(
        featureId = "seekbar_customization",
        displayName = "Seek Bar Style",
        promptTitle = "Sign in to unlock Seek Bar Styles",
        promptMessage = "Sign in to customize Seek Bar Styles. The default seek bar and full playback seeking controls are always available in Guest Mode."
    );

    companion object {
        val RESTRICTED_IDS: Set<String> = entries.map { it.featureId }.toSet()

        fun fromId(featureId: String): RestrictedFeature? =
            entries.firstOrNull { it.featureId == featureId }
    }
}

/**
 * UI state for the polished MAYUR feature sign-in prompt.
 */
data class FeatureSignInPromptState(
    val feature: RestrictedFeature,
    val detailNote: String? = null,
    val promptNonce: Long = System.nanoTime(),
    val customTitle: String? = null,
    val customMessage: String? = null,
    val customDisplayName: String? = null
)

/**
 * Result of evaluating whether the current session may access a feature.
 */
sealed interface FeatureAccessDecision {
    data object Allowed : FeatureAccessDecision
    data class RequiresSignIn(val prompt: FeatureSignInPromptState) : FeatureAccessDecision
}

/**
 * Centralized authentication gatekeeper for MAYUR.
 *
 * Enforces:
 * - Unlimited online music playback for guests.
 * - Unlimited online video playback for guests.
 * - Unlimited offline music playback and default seek bar controls for guests.
 * - Strict sign-in requirement ONLY for the 5 [RestrictedFeature] entries:
 *   `virtual_pet`, `online_audio_download`, `ambient_weather`,
 *   `festival_atmosphere`, and `seekbar_customization`.
 */
class FeatureAccessManager(
    private val authSessionState: StateFlow<AuthSessionState>
) {
    val isSignedIn: Boolean
        get() = authSessionState.value.isSignedIn

    val isGuest: Boolean
        get() = authSessionState.value.isGuest

    fun canPlayOnlineMusic(): Boolean = true

    fun canPlayOnlineVideo(): Boolean = true

    fun canPlayOfflineMusic(): Boolean = true

    fun canUseDefaultSeekbar(): Boolean = true

    fun canUseHqAudio(): Boolean = authSessionState.value.isSignedIn

    fun evaluateHqAudio(detailNote: String? = null): FeatureAccessDecision {
        return if (authSessionState.value.isSignedIn) {
            FeatureAccessDecision.Allowed
        } else {
            FeatureAccessDecision.RequiresSignIn(
                FeatureSignInPromptState(
                    feature = RestrictedFeature.ONLINE_AUDIO_DOWNLOAD,
                    detailNote = detailNote?.trim()?.ifBlank { null },
                    customTitle = "Sign in to unlock HQ Audio (JioSaavn)",
                    customMessage = "Sign in to enable optional high-quality audio streaming (up to 320 kbps when available). Your default online music and video playback stay unlimited in Guest Mode.",
                    customDisplayName = "HQ Audio (JioSaavn)"
                )
            )
        }
    }

    fun canModifyInternetActivityProtection(): Boolean = authSessionState.value.isSignedIn

    fun evaluateDisableInternetActivityProtection(detailNote: String? = null): FeatureAccessDecision {
        return if (authSessionState.value.isSignedIn) {
            FeatureAccessDecision.Allowed
        } else {
            FeatureAccessDecision.RequiresSignIn(
                FeatureSignInPromptState(
                    feature = RestrictedFeature.ONLINE_AUDIO_DOWNLOAD,
                    detailNote = detailNote?.trim()?.ifBlank { null },
                    customTitle = "Sign in to change Internet Activity Protection",
                    customMessage = "Automatic Internet Activity Protection stays enabled in Guest Mode to protect your privacy when MAYUR is closed. Sign in to disable or customize this setting. Online music and video playback remain unlimited in Guest Mode.",
                    customDisplayName = "Internet Activity Protection"
                )
            )
        }
    }

    fun canAccess(feature: RestrictedFeature): Boolean =
        Companion.canAccess(feature = feature, isSignedIn = authSessionState.value.isSignedIn)

    fun canAccess(featureId: String): Boolean =
        Companion.canAccess(featureId = featureId, isSignedIn = authSessionState.value.isSignedIn)

    fun evaluate(
        feature: RestrictedFeature,
        detailNote: String? = null
    ): FeatureAccessDecision = Companion.evaluate(
        feature = feature,
        isSignedIn = authSessionState.value.isSignedIn,
        detailNote = detailNote
    )

    fun evaluate(
        featureId: String,
        detailNote: String? = null
    ): FeatureAccessDecision = Companion.evaluate(
        featureId = featureId,
        isSignedIn = authSessionState.value.isSignedIn,
        detailNote = detailNote
    )

    companion object {
        const val FEATURE_VIRTUAL_PET = "virtual_pet"
        const val FEATURE_ONLINE_AUDIO_DOWNLOAD = "online_audio_download"
        const val FEATURE_AMBIENT_WEATHER = "ambient_weather"
        const val FEATURE_FESTIVAL_ATMOSPHERE = "festival_atmosphere"
        const val FEATURE_SEEKBAR_CUSTOMIZATION = "seekbar_customization"

        val RESTRICTED_FEATURE_IDS: Set<String> = RestrictedFeature.RESTRICTED_IDS

        fun isRestrictedFeatureId(featureId: String): Boolean =
            featureId in RESTRICTED_FEATURE_IDS

        fun canAccess(feature: RestrictedFeature, isSignedIn: Boolean): Boolean = isSignedIn

        fun canAccess(featureId: String, isSignedIn: Boolean): Boolean {
            if (!isRestrictedFeatureId(featureId)) return true
            return isSignedIn
        }

        fun evaluate(
            feature: RestrictedFeature,
            isSignedIn: Boolean,
            detailNote: String? = null
        ): FeatureAccessDecision {
            return if (isSignedIn) {
                FeatureAccessDecision.Allowed
            } else {
                FeatureAccessDecision.RequiresSignIn(
                    FeatureSignInPromptState(
                        feature = feature,
                        detailNote = detailNote?.trim()?.ifBlank { null }
                    )
                )
            }
        }

        fun evaluate(
            featureId: String,
            isSignedIn: Boolean,
            detailNote: String? = null
        ): FeatureAccessDecision {
            val restricted = RestrictedFeature.fromId(featureId) ?: return FeatureAccessDecision.Allowed
            return evaluate(restricted, isSignedIn, detailNote)
        }
    }
}
