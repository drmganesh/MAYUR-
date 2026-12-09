package data.playlistimport

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class SpotifyOAuthToken(
    val accessToken: String,
    val refreshToken: String?,
    val expiresAtEpochMs: Long,
    val scope: String
) {
    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean {
        return nowMs >= (expiresAtEpochMs - 60_000L)
    }
}

data class SpotifyPkcePendingSession(
    val state: String,
    val codeVerifier: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

/**
 * Stores Spotify OAuth PKCE tokens encrypted at rest via Android Keystore (AES/GCM/NoPadding).
 * Never persists passwords or plain-text access/refresh tokens to disk.
 */
class SpotifyTokenVault(context: Context) {

    companion object {
        private const val PREFS_NAME = "mayur_spotify_oauth_vault"
        private const val KEY_ENCRYPTED_TOKEN = "enc_token_v1"
        private const val KEY_PENDING_STATE = "pkce_state_v1"
        private const val KEY_PENDING_VERIFIER = "pkce_verifier_v1"
        private const val KEY_PENDING_CREATED = "pkce_created_v1"
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "mayur_spotify_token_aes_gcm_key_v1"
        private const val GCM_TAG_BITS = 128
        private const val PKCE_TIMEOUT_MS = 15 * 60 * 1000L

        const val REDIRECT_URI = "mayur://spotify-callback"
        const val REQUIRED_SCOPES = "playlist-read-private playlist-read-collaborative"
        private const val AUTHORIZE_ENDPOINT = "https://accounts.spotify.com/authorize"

        fun generateCodeVerifier(): String {
            val bytes = ByteArray(48)
            SecureRandom().nextBytes(bytes)
            return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        }

        fun generateState(): String {
            val bytes = ByteArray(24)
            SecureRandom().nextBytes(bytes)
            return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        }

        fun computeCodeChallengeS256(codeVerifier: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(codeVerifier.toByteArray(Charsets.US_ASCII))
            return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        }

        fun buildAuthorizationUri(
            clientId: String,
            state: String,
            codeChallenge: String,
            redirectUri: String = REDIRECT_URI,
            scopes: String = REQUIRED_SCOPES
        ): Uri {
            return Uri.parse(AUTHORIZE_ENDPOINT).buildUpon()
                .appendQueryParameter("client_id", clientId.trim())
                .appendQueryParameter("response_type", "code")
                .appendQueryParameter("redirect_uri", redirectUri)
                .appendQueryParameter("scope", scopes)
                .appendQueryParameter("state", state)
                .appendQueryParameter("code_challenge_method", "S256")
                .appendQueryParameter("code_challenge", codeChallenge)
                .appendQueryParameter("show_dialog", "false")
                .build()
        }
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var inMemoryFallbackToken: SpotifyOAuthToken? = null

    fun savePendingPkceSession(session: SpotifyPkcePendingSession) {
        prefs.edit()
            .putString(KEY_PENDING_STATE, session.state)
            .putString(KEY_PENDING_VERIFIER, session.codeVerifier)
            .putLong(KEY_PENDING_CREATED, session.createdAtMs)
            .apply()
    }

    fun consumePendingPkceSession(expectedState: String?): SpotifyPkcePendingSession? {
        val storedState = prefs.getString(KEY_PENDING_STATE, null)
        val storedVerifier = prefs.getString(KEY_PENDING_VERIFIER, null)
        val createdAt = prefs.getLong(KEY_PENDING_CREATED, 0L)
        clearPendingPkceSession()

        if (storedState.isNullOrBlank() || storedVerifier.isNullOrBlank() || expectedState.isNullOrBlank()) {
            return null
        }
        if (System.currentTimeMillis() - createdAt > PKCE_TIMEOUT_MS) {
            return null
        }
        if (!MessageDigest.isEqual(storedState.toByteArray(Charsets.UTF_8), expectedState.toByteArray(Charsets.UTF_8))) {
            return null
        }
        return SpotifyPkcePendingSession(
            state = storedState,
            codeVerifier = storedVerifier,
            createdAtMs = createdAt
        )
    }

    fun clearPendingPkceSession() {
        prefs.edit()
            .remove(KEY_PENDING_STATE)
            .remove(KEY_PENDING_VERIFIER)
            .remove(KEY_PENDING_CREATED)
            .apply()
    }

    fun saveToken(token: SpotifyOAuthToken): Boolean {
        val json = JSONObject().apply {
            put("accessToken", token.accessToken)
            put("refreshToken", token.refreshToken ?: "")
            put("expiresAtEpochMs", token.expiresAtEpochMs)
            put("scope", token.scope)
        }.toString()

        val encrypted = encryptWithKeystore(json)
        return if (encrypted != null) {
            inMemoryFallbackToken = null
            prefs.edit().putString(KEY_ENCRYPTED_TOKEN, encrypted).apply()
            true
        } else {
            // Never fall back to plain-text disk storage; keep session-only in memory if Keystore is unavailable.
            inMemoryFallbackToken = token
            prefs.edit().remove(KEY_ENCRYPTED_TOKEN).apply()
            false
        }
    }

    fun readToken(): SpotifyOAuthToken? {
        inMemoryFallbackToken?.let { return it }
        val encoded = prefs.getString(KEY_ENCRYPTED_TOKEN, null) ?: return null
        val plain = decryptWithKeystore(encoded) ?: return null
        return runCatching {
            val obj = JSONObject(plain)
            val access = obj.optString("accessToken", "")
            if (access.isBlank()) return null
            SpotifyOAuthToken(
                accessToken = access,
                refreshToken = obj.optString("refreshToken", "").takeIf { it.isNotBlank() },
                expiresAtEpochMs = obj.optLong("expiresAtEpochMs", 0L),
                scope = obj.optString("scope", "")
            )
        }.getOrNull()
    }

    fun hasConnectedToken(): Boolean = readToken() != null

    fun clearToken() {
        inMemoryFallbackToken = null
        prefs.edit().remove(KEY_ENCRYPTED_TOKEN).apply()
        clearPendingPkceSession()
    }

    private fun getOrCreateKeystoreSecretKey(): SecretKey? {
        return runCatching {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val existing = runCatching { keyStore.getKey(KEY_ALIAS, null) as? SecretKey }
                .onFailure {
                    runCatching { keyStore.deleteEntry(KEY_ALIAS) }
                }
                .getOrNull()
            if (existing != null) {
                val usable = runCatching {
                    Cipher.getInstance("AES/GCM/NoPadding").init(Cipher.ENCRYPT_MODE, existing)
                    true
                }.getOrDefault(false)
                if (usable) return existing
                runCatching { keyStore.deleteEntry(KEY_ALIAS) }
            }

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGen.init(spec)
            keyGen.generateKey()
        }.getOrNull()
    }

    private fun encryptWithKeystore(plainText: String): String? {
        return runCatching {
            val key = getOrCreateKeystoreSecretKey() ?: return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(1 + iv.size + cipherBytes.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(cipherBytes, 0, combined, 1 + iv.size, cipherBytes.size)
            Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrNull()
    }

    private fun decryptWithKeystore(encoded: String): String? {
        return runCatching {
            val key = getOrCreateKeystoreSecretKey() ?: return null
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size < 14) return null
            val ivLen = combined[0].toInt() and 0xFF
            if (ivLen <= 0 || 1 + ivLen >= combined.size) return null
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val cipherBytes = combined.copyOfRange(1 + ivLen, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        }.getOrNull()
    }
}
