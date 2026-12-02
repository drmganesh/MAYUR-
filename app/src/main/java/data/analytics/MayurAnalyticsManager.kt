package data.analytics

import android.content.Context
import android.os.Bundle
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.analytics.analytics
import data.preferences.AnalyticsConsentState
import data.preferences.MayurAuthPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Abstraction over the analytics transport so Firebase Analytics failures never crash
 * or block music playback, and unit/Robolectric tests can verify exact event dispatch.
 */
interface MayurAnalyticsSink {
    fun setCollectionEnabled(enabled: Boolean)
    fun logEvent(eventName: String, params: Map<String, String>)
}

/**
 * Production Firebase Analytics transport.
 * Strictly disables ad personalization and gracefully absorbs SDK unavailability.
 */
class FirebaseMayurAnalyticsSink(private val context: Context) : MayurAnalyticsSink {
    private val analyticsInstance: FirebaseAnalytics? by lazy {
        runCatching {
            val instance = Firebase.analytics
            instance.setConsent(
                mapOf(
                    FirebaseAnalytics.ConsentType.AD_STORAGE to FirebaseAnalytics.ConsentStatus.DENIED,
                    FirebaseAnalytics.ConsentType.AD_USER_DATA to FirebaseAnalytics.ConsentStatus.DENIED,
                    FirebaseAnalytics.ConsentType.AD_PERSONALIZATION to FirebaseAnalytics.ConsentStatus.DENIED
                )
            )
            instance
        }.getOrElse { err ->
            Log.w(TAG, "Firebase Analytics unavailable; continuing without analytics: ${err.javaClass.simpleName}")
            null
        }
    }

    override fun setCollectionEnabled(enabled: Boolean) {
        runCatching {
            val instance = analyticsInstance ?: return
            instance.setConsent(
                mapOf(
                    FirebaseAnalytics.ConsentType.ANALYTICS_STORAGE to if (enabled) {
                        FirebaseAnalytics.ConsentStatus.GRANTED
                    } else {
                        FirebaseAnalytics.ConsentStatus.DENIED
                    },
                    FirebaseAnalytics.ConsentType.AD_STORAGE to FirebaseAnalytics.ConsentStatus.DENIED,
                    FirebaseAnalytics.ConsentType.AD_USER_DATA to FirebaseAnalytics.ConsentStatus.DENIED,
                    FirebaseAnalytics.ConsentType.AD_PERSONALIZATION to FirebaseAnalytics.ConsentStatus.DENIED
                )
            )
            instance.setAnalyticsCollectionEnabled(enabled)
        }.onFailure { err ->
            Log.w(TAG, "Unable to update analytics collection state: ${err.javaClass.simpleName}")
        }
    }

    override fun logEvent(eventName: String, params: Map<String, String>) {
        runCatching {
            val instance = analyticsInstance ?: return
            val bundle = Bundle().apply {
                params.forEach { (key, value) ->
                    putString(key, value)
                }
            }
            instance.logEvent(eventName, bundle)
        }.onFailure { err ->
            Log.w(TAG, "Analytics event '$eventName' skipped: ${err.javaClass.simpleName}")
        }
    }

    private companion object {
        const val TAG = "MayurAnalyticsSink"
    }
}

/**
 * Privacy-first MAYUR application analytics coordinator.
 *
 * Implements the exact 8 custom lowercase events with strict deduplication, consent gating,
 * and non-identifying parameter allowlisting:
 * - "app_open" (distinct custom foreground session event, deduplicated per session)
 * - "home_view" (deduplicated per Home visibility transition, never per recomposition)
 * - "login_success" (only after auth succeeds)
 * - "signup_success" (only after account creation succeeds)
 * - "playlist_created" (only after playlist save succeeds, without private playlist names)
 * - "pet_interaction" (debounced meaningful interactions only, never animation frames)
 * - "achievement_unlocked" (first-time unlock only, deduplicated per achievement)
 * - "cosmetic_equipped" (only when a cosmetic is successfully equipped)
 */
class MayurAnalyticsManager(
    private val authPreferences: MayurAuthPreferences,
    private val sink: MayurAnalyticsSink,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    companion object {
        const val EVENT_APP_OPEN = "app_open"
        const val EVENT_HOME_VIEW = "home_view"
        const val EVENT_LOGIN_SUCCESS = "login_success"
        const val EVENT_SIGNUP_SUCCESS = "signup_success"
        const val EVENT_PLAYLIST_CREATED = "playlist_created"
        const val EVENT_PET_INTERACTION = "pet_interaction"
        const val EVENT_ACHIEVEMENT_UNLOCKED = "achievement_unlocked"
        const val EVENT_COSMETIC_EQUIPPED = "cosmetic_equipped"

        val ALLOWED_EVENTS: Set<String> = setOf(
            EVENT_APP_OPEN,
            EVENT_HOME_VIEW,
            EVENT_LOGIN_SUCCESS,
            EVENT_SIGNUP_SUCCESS,
            EVENT_PLAYLIST_CREATED,
            EVENT_PET_INTERACTION,
            EVENT_ACHIEVEMENT_UNLOCKED,
            EVENT_COSMETIC_EQUIPPED
        )

        private val ALLOWED_PARAM_KEYS: Set<String> = setOf(
            "auth_method",
            "playlist_scope",
            "interaction_type",
            "achievement_id",
            "category",
            "cosmetic_slot",
            "cosmetic_id",
            "launch_mode"
        )

        private const val PET_INTERACTION_DEBOUNCE_MS = 3_000L
        private const val NEW_SESSION_GAP_MS = 30_000L
    }

    private val lock = Any()
    private val _consentState = MutableStateFlow(AnalyticsConsentState.UNDECIDED)
    val consentState: StateFlow<AnalyticsConsentState> = _consentState.asStateFlow()

    val isCollectionEnabled: Boolean
        get() = _consentState.value == AnalyticsConsentState.GRANTED

    private var hasLoggedAppOpenForActiveSession = false
    private var lastBackgroundedAtMs: Long = 0L
    private var isHomeCurrentlyVisible = false
    private var lastPetInteractionLoggedAtMs: Long = 0L
    private val loggedAchievementIds = HashSet<String>()

    init {
        sink.setCollectionEnabled(false)
        scope.launch {
            authPreferences.localStateFlow.collect { localState ->
                applyConsentInternal(localState.analyticsConsent)
            }
        }
    }

    /**
     * Updates the user's optional analytics privacy preference and persists it locally.
     */
    suspend fun setAnalyticsConsent(state: AnalyticsConsentState) {
        applyConsentInternal(state)
        authPreferences.setAnalyticsConsent(state)
    }

    /**
     * Synchronous consent application helper for immediate UI toggles and deterministic tests.
     */
    fun applyConsentImmediate(state: AnalyticsConsentState) {
        applyConsentInternal(state)
        scope.launch {
            authPreferences.setAnalyticsConsent(state)
        }
    }

    private fun applyConsentInternal(state: AnalyticsConsentState) {
        _consentState.value = state
        sink.setCollectionEnabled(state == AnalyticsConsentState.GRANTED)
    }

    /**
     * Marks the app as backgrounded (excluding configuration changes like rotation) so returning
     * after a real background interval starts a fresh session for [logAppOpenIfNewSession].
     */
    fun onAppBackgrounded(isChangingConfigurations: Boolean) {
        if (isChangingConfigurations) return
        synchronized(lock) {
            lastBackgroundedAtMs = clockMs()
            isHomeCurrentlyVisible = false
        }
    }

    /**
     * Logs custom `"app_open"` once per genuine app session.
     * Distinct from Firebase's automatic `first_open`/session events so MAYUR tracks
     * guest vs signed-in session starts cleanly without recomposition duplicates.
     */
    fun logAppOpenIfNewSession(isSignedIn: Boolean) {
        val shouldEmit = synchronized(lock) {
            val now = clockMs()
            val isFreshSession = !hasLoggedAppOpenForActiveSession ||
                (lastBackgroundedAtMs > 0L && (now - lastBackgroundedAtMs) >= NEW_SESSION_GAP_MS)
            if (isFreshSession) {
                hasLoggedAppOpenForActiveSession = true
                lastBackgroundedAtMs = 0L
                true
            } else {
                false
            }
        }
        if (shouldEmit) {
            dispatchEvent(
                EVENT_APP_OPEN,
                mapOf("launch_mode" to if (isSignedIn) "signed_in" else "guest")
            )
        }
    }

    /**
     * Logs `"home_view"` only on a genuine `false -> true` visibility transition for the Home screen.
     */
    fun onHomeVisibilityChanged(visible: Boolean) {
        val shouldEmit = synchronized(lock) {
            if (visible && !isHomeCurrentlyVisible) {
                isHomeCurrentlyVisible = true
                true
            } else {
                if (!visible) {
                    isHomeCurrentlyVisible = false
                }
                false
            }
        }
        if (shouldEmit) {
            dispatchEvent(EVENT_HOME_VIEW, emptyMap())
        }
    }

    fun logLoginSuccess(authMethod: String) {
        dispatchEvent(
            EVENT_LOGIN_SUCCESS,
            mapOf("auth_method" to sanitizeToken(authMethod, fallback = "unknown"))
        )
    }

    fun logSignupSuccess(authMethod: String) {
        dispatchEvent(
            EVENT_SIGNUP_SUCCESS,
            mapOf("auth_method" to sanitizeToken(authMethod, fallback = "email"))
        )
    }

    fun logPlaylistCreated(isOnlinePlaylist: Boolean) {
        dispatchEvent(
            EVENT_PLAYLIST_CREATED,
            mapOf("playlist_scope" to if (isOnlinePlaylist) "online" else "offline")
        )
    }

    /**
     * Debounced meaningful virtual pet interaction event (ignores rapid frame/touch bursts).
     */
    fun logPetInteraction(interactionType: String = "tap") {
        val shouldEmit = synchronized(lock) {
            val now = clockMs()
            if (lastPetInteractionLoggedAtMs == 0L || (now - lastPetInteractionLoggedAtMs) >= PET_INTERACTION_DEBOUNCE_MS) {
                lastPetInteractionLoggedAtMs = now
                true
            } else {
                false
            }
        }
        if (shouldEmit) {
            dispatchEvent(
                EVENT_PET_INTERACTION,
                mapOf("interaction_type" to sanitizeToken(interactionType, fallback = "tap"))
            )
        }
    }

    /**
     * Logs `"achievement_unlocked"` strictly once when an achievement is unlocked for the first time.
     */
    fun logAchievementUnlocked(achievementId: String, category: String) {
        val cleanId = sanitizeToken(achievementId, fallback = "")
        if (cleanId.isEmpty()) return
        val shouldEmit = synchronized(lock) {
            loggedAchievementIds.add(cleanId)
        }
        if (shouldEmit) {
            dispatchEvent(
                EVENT_ACHIEVEMENT_UNLOCKED,
                mapOf(
                    "achievement_id" to cleanId,
                    "category" to sanitizeToken(category, fallback = "general")
                )
            )
        }
    }

    fun logCosmeticEquipped(slot: String, cosmeticId: String) {
        val cleanId = sanitizeToken(cosmeticId, fallback = "")
        if (cleanId.isEmpty()) return
        dispatchEvent(
            EVENT_COSMETIC_EQUIPPED,
            mapOf(
                "cosmetic_slot" to sanitizeToken(slot, fallback = "outfit"),
                "cosmetic_id" to cleanId
            )
        )
    }

    private fun dispatchEvent(eventName: String, rawParams: Map<String, String>) {
        if (!isCollectionEnabled) return
        if (eventName !in ALLOWED_EVENTS) return
        val safeParams = sanitizeParams(rawParams)
        sink.logEvent(eventName, safeParams)
    }

    internal fun sanitizeParams(rawParams: Map<String, String>): Map<String, String> {
        val sanitized = LinkedHashMap<String, String>()
        for ((key, value) in rawParams) {
            if (key !in ALLOWED_PARAM_KEYS) continue
            val cleanVal = value.trim()
            if (cleanVal.isEmpty()) continue
            // Reject anything resembling an email address, URL, or credential token
            if (cleanVal.contains("@") ||
                cleanVal.contains("://", ignoreCase = true) ||
                cleanVal.startsWith("Bearer ", ignoreCase = true) ||
                cleanVal.length > 64
            ) {
                continue
            }
            sanitized[key] = cleanVal.lowercase()
        }
        return sanitized
    }

    private fun sanitizeToken(raw: String, fallback: String): String {
        val clean = raw.trim().lowercase().replace(Regex("[^a-z0-9_\\-]"), "_").take(48)
        return clean.ifEmpty { fallback }
    }
}
