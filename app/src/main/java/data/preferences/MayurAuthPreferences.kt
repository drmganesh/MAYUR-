package data.preferences

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import util.LocalTokenCipher
import java.io.IOException

private const val AUTH_PREFS_TAG = "MayurAuthPreferences"

private val Context.mayurAuthDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mayur_auth_secure_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler { ex ->
        Log.e(AUTH_PREFS_TAG, "Recovered corrupted auth preferences store", ex)
        emptyPreferences()
    }
)

enum class AnalyticsConsentState {
    UNDECIDED,
    GRANTED,
    DENIED
}

data class StoredAuthLocalState(
    val guestOnlinePlayCount: Int = 0,
    val analyticsConsent: AnalyticsConsentState = AnalyticsConsentState.UNDECIDED,
    val explicitGuestMode: Boolean = false
)

/**
 * Local Android Keystore-encrypted preferences for MAYUR authentication metadata,
 * persisted guest online-playback counter, and optional analytics privacy consent.
 *
 * Security invariants:
 * - Never stores passwords or Firebase ID tokens.
 * - Sensitive counters/flags are encrypted with AES-256-GCM via [LocalTokenCipher].
 * - Never logs sensitive user identifiers or auth metadata.
 */
class MayurAuthPreferences(private val context: Context) {

    companion object {
        private val KEY_GUEST_ONLINE_PLAY_COUNT_ENC = stringPreferencesKey("guest_online_play_count_enc")
        private val KEY_ANALYTICS_CONSENT = stringPreferencesKey("analytics_consent_state")
        private val KEY_EXPLICIT_GUEST_MODE = booleanPreferencesKey("explicit_guest_mode")
        private val KEY_ACCOUNT_PROVIDER_HINT_ENC = stringPreferencesKey("account_provider_hint_enc")
    }

    private val safeData: Flow<Preferences> = context.mayurAuthDataStore.data.catch { exception ->
        if (exception is IOException) {
            Log.e(AUTH_PREFS_TAG, "IO error reading auth preferences", exception)
            emit(emptyPreferences())
        } else {
            throw exception
        }
    }

    val localStateFlow: Flow<StoredAuthLocalState> = safeData.map { prefs ->
        val decryptedCount = LocalTokenCipher.decrypt(prefs[KEY_GUEST_ONLINE_PLAY_COUNT_ENC])
            ?.toIntOrNull()
            ?.coerceAtLeast(0)
            ?: 0
        val consent = prefs[KEY_ANALYTICS_CONSENT]?.let { raw ->
            AnalyticsConsentState.entries.firstOrNull { it.name == raw }
        } ?: AnalyticsConsentState.UNDECIDED
        val explicitGuest = prefs[KEY_EXPLICIT_GUEST_MODE] ?: false
        StoredAuthLocalState(
            guestOnlinePlayCount = decryptedCount,
            analyticsConsent = consent,
            explicitGuestMode = explicitGuest
        )
    }

    suspend fun getLocalStateOnce(): StoredAuthLocalState = localStateFlow.first()

    suspend fun setGuestOnlinePlayCount(count: Int) {
        val safeCount = count.coerceAtLeast(0)
        val encrypted = LocalTokenCipher.encrypt(safeCount.toString())
        try {
            context.mayurAuthDataStore.edit { prefs ->
                if (encrypted != null) {
                    prefs[KEY_GUEST_ONLINE_PLAY_COUNT_ENC] = encrypted
                }
            }
        } catch (e: Exception) {
            Log.w(AUTH_PREFS_TAG, "Failed persisting encrypted guest play count: ${e.javaClass.simpleName}")
        }
    }

    suspend fun incrementGuestOnlinePlayCount(): Int {
        val current = getLocalStateOnce().guestOnlinePlayCount
        val next = (current + 1).coerceAtLeast(0)
        setGuestOnlinePlayCount(next)
        return next
    }

    suspend fun setAnalyticsConsent(state: AnalyticsConsentState) {
        try {
            context.mayurAuthDataStore.edit { prefs ->
                prefs[KEY_ANALYTICS_CONSENT] = state.name
            }
        } catch (e: Exception) {
            Log.w(AUTH_PREFS_TAG, "Failed persisting analytics consent: ${e.javaClass.simpleName}")
        }
    }

    suspend fun setExplicitGuestMode(explicitGuest: Boolean) {
        try {
            context.mayurAuthDataStore.edit { prefs ->
                prefs[KEY_EXPLICIT_GUEST_MODE] = explicitGuest
            }
        } catch (e: Exception) {
            Log.w(AUTH_PREFS_TAG, "Failed persisting guest mode flag: ${e.javaClass.simpleName}")
        }
    }

    suspend fun setEncryptedAccountProviderHint(providerName: String?) {
        try {
            context.mayurAuthDataStore.edit { prefs ->
                val clean = providerName?.trim()?.takeIf { it.isNotEmpty() }
                val encrypted = clean?.let { LocalTokenCipher.encrypt(it) }
                if (encrypted != null) {
                    prefs[KEY_ACCOUNT_PROVIDER_HINT_ENC] = encrypted
                } else {
                    prefs.remove(KEY_ACCOUNT_PROVIDER_HINT_ENC)
                }
            }
        } catch (e: Exception) {
            Log.w(AUTH_PREFS_TAG, "Failed persisting encrypted provider hint: ${e.javaClass.simpleName}")
        }
    }

    suspend fun readEncryptedAccountProviderHint(): String? {
        val prefs = safeData.first()
        return LocalTokenCipher.decrypt(prefs[KEY_ACCOUNT_PROVIDER_HINT_ENC])
    }
}
