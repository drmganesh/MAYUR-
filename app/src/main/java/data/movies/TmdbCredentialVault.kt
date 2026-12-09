package data.movies

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import domain.movies.TmdbCredentialKind
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores the user-provided TMDB API key (v3) or API Read Access Token (v4) encrypted at rest
 * using Android Keystore-backed AES-256-GCM (`AES/GCM/NoPadding`).
 *
 * Security invariants:
 * - Never writes plaintext credentials to SharedPreferences, DataStore, or files.
 * - Never logs the raw credential or includes it in exception messages.
 * - Uses randomized 96-bit IVs per encryption call.
 * - Falls back to an ephemeral in-memory AES-256-GCM key ONLY in non-Android JVM test environments
 *   where the `AndroidKeyStore` provider is unavailable.
 * - Honest disclosure: client-side encryption protects credentials at rest from casual inspection,
 *   but any key stored and used directly inside a client app cannot be completely immune to
 *   reverse engineering or extraction on a compromised/rooted device.
 */
class TmdbCredentialVault(context: Context) {

    companion object {
        private const val PREFS_NAME = "mayur_tmdb_credential_vault"
        private const val KEY_ENCRYPTED_CREDENTIAL = "enc_tmdb_cred_v1"
        private const val KEY_CREDENTIAL_KIND = "tmdb_cred_kind_v1"
        private const val KEY_MASKED_PREVIEW = "tmdb_cred_masked_v1"

        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "mayur_tmdb_api_credential_aes_gcm_v1"
        private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val GCM_IV_BYTES = 12
        private const val PAYLOAD_PREFIX = "tmdb:enc:v1:"

        private val lock = Any()
        private val secureRandom = SecureRandom()

        @Volatile
        private var jvmTestFallbackKey: SecretKey? = null

        /**
         * Classifies whether the user entered a TMDB v3 API Key (32-char hex)
         * or a TMDB v4 API Read Access Token (JWT Bearer token).
         */
        fun detectCredentialKind(rawCredential: String?): TmdbCredentialKind {
            val clean = normalizeRawCredential(rawCredential)
            if (clean.isEmpty()) return TmdbCredentialKind.NONE
            if (clean.count { it == '.' } >= 2 || clean.length >= 60) {
                return TmdbCredentialKind.V4_READ_ACCESS_TOKEN
            }
            return TmdbCredentialKind.V3_API_KEY
        }

        fun normalizeRawCredential(rawCredential: String?): String {
            val trimmed = rawCredential?.trim().orEmpty()
            return if (trimmed.startsWith("Bearer ", ignoreCase = true)) {
                trimmed.substring(7).trim()
            } else {
                trimmed
            }
        }

        fun validateFormat(rawCredential: String?): String? {
            val clean = normalizeRawCredential(rawCredential)
            if (clean.isEmpty()) return "Please enter a TMDB API key or Read Access Token."
            if (clean.any { it.isWhitespace() }) {
                return "TMDB credential must not contain spaces or line breaks."
            }
            if (clean.length < 16) {
                return "Credential looks too short. Enter a TMDB v3 API key or v4 Read Access Token."
            }
            if (clean.length > 2048) {
                return "Credential is unexpectedly long."
            }
            return null
        }

        fun maskCredential(rawCredential: String?): String {
            val clean = normalizeRawCredential(rawCredential)
            if (clean.isEmpty()) return ""
            val tail = clean.takeLast(4)
            return "••••••••••••$tail"
        }

        /**
         * Strips any TMDB API key query parameter or Bearer token from strings before logging
         * or storing error descriptions.
         */
        fun redactCredentialFromText(text: String?, credential: String? = null): String {
            if (text.isNullOrBlank()) return ""
            var sanitized = text
                .replace(Regex("api_key=[^&\\s\"']+"), "api_key=[REDACTED]")
                .replace(Regex("Bearer\\s+[A-Za-z0-9._\\-]+", RegexOption.IGNORE_CASE), "Bearer [REDACTED]")
            val cleanCred = normalizeRawCredential(credential)
            if (cleanCred.length >= 8) {
                sanitized = sanitized.replace(cleanCred, "[REDACTED]")
            }
            return sanitized
        }
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var inMemoryFallbackCredential: String? = null

    /**
     * Encrypts and stores [rawCredential]. Returns true if persisted encrypted to disk,
     * or false if input was invalid or encryption could not persist.
     */
    fun saveCredential(rawCredential: String): Boolean {
        val clean = normalizeRawCredential(rawCredential)
        if (validateFormat(clean) != null) return false

        val kind = detectCredentialKind(clean)
        val masked = maskCredential(clean)
        val encrypted = encrypt(clean)

        return if (encrypted != null) {
            inMemoryFallbackCredential = null
            prefs.edit()
                .putString(KEY_ENCRYPTED_CREDENTIAL, encrypted)
                .putString(KEY_CREDENTIAL_KIND, kind.name)
                .putString(KEY_MASKED_PREVIEW, masked)
                .commit()
        } else {
            // Never write plaintext to disk; retain only in volatile memory if encryption fails.
            inMemoryFallbackCredential = clean
            prefs.edit()
                .remove(KEY_ENCRYPTED_CREDENTIAL)
                .putString(KEY_CREDENTIAL_KIND, kind.name)
                .putString(KEY_MASKED_PREVIEW, masked)
                .commit()
            false
        }
    }

    fun readCredential(): String? {
        inMemoryFallbackCredential?.let { return it }
        val encoded = prefs.getString(KEY_ENCRYPTED_CREDENTIAL, null) ?: return null
        return decrypt(encoded)
    }

    fun hasCredential(): Boolean = !readCredential().isNullOrBlank()

    fun getCredentialKind(): TmdbCredentialKind {
        if (!hasCredential()) return TmdbCredentialKind.NONE
        val stored = prefs.getString(KEY_CREDENTIAL_KIND, null)
        return runCatching { TmdbCredentialKind.valueOf(stored.orEmpty()) }
            .getOrElse { detectCredentialKind(readCredential()) }
    }

    fun getMaskedPreview(): String {
        if (!hasCredential()) return ""
        return prefs.getString(KEY_MASKED_PREVIEW, null).orEmpty()
            .ifBlank { maskCredential(readCredential()) }
    }

    fun clearCredential() {
        inMemoryFallbackCredential = null
        prefs.edit()
            .remove(KEY_ENCRYPTED_CREDENTIAL)
            .remove(KEY_CREDENTIAL_KIND)
            .remove(KEY_MASKED_PREVIEW)
            .commit()
    }

    /** Exposed internally for security verification tests (verifies disk never holds plaintext). */
    internal fun rawStoredCiphertextForTest(): String? =
        prefs.getString(KEY_ENCRYPTED_CREDENTIAL, null)

    private fun encrypt(plaintext: String): String? {
        return runCatching {
            val key = getOrCreateSecretKey() ?: return null
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            if (isAndroidKeystoreKey(key)) {
                cipher.init(Cipher.ENCRYPT_MODE, key)
            } else {
                val iv = ByteArray(GCM_IV_BYTES)
                secureRandom.nextBytes(iv)
                cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            }
            val actualIv = cipher.iv ?: return null
            if (actualIv.size != GCM_IV_BYTES) return null
            val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(actualIv.size + ciphertext.size)
            System.arraycopy(actualIv, 0, combined, 0, actualIv.size)
            System.arraycopy(ciphertext, 0, combined, actualIv.size, ciphertext.size)
            PAYLOAD_PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrNull()
    }

    private fun decrypt(encoded: String): String? {
        if (!encoded.startsWith(PAYLOAD_PREFIX)) return null
        return runCatching {
            val key = getOrCreateSecretKey() ?: return null
            val combined = Base64.decode(encoded.removePrefix(PAYLOAD_PREFIX), Base64.NO_WRAP)
            if (combined.size <= GCM_IV_BYTES + 16) return null
            val iv = combined.copyOfRange(0, GCM_IV_BYTES)
            val ciphertext = combined.copyOfRange(GCM_IV_BYTES, combined.size)
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8).takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun isAndroidKeystoreKey(key: SecretKey): Boolean = key.encoded == null

    private fun getOrCreateSecretKey(): SecretKey? = synchronized(lock) {
        try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER)
            keyStore.load(null)
            val existing = runCatching { keyStore.getKey(KEY_ALIAS, null) as? SecretKey }
                .onFailure {
                    runCatching { keyStore.deleteEntry(KEY_ALIAS) }
                }
                .getOrNull()
            if (existing != null) {
                val usable = runCatching {
                    Cipher.getInstance(CIPHER_TRANSFORMATION).init(Cipher.ENCRYPT_MODE, existing)
                    true
                }.getOrDefault(false)
                if (usable) return@synchronized existing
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
                .setRandomizedEncryptionRequired(true)
                .build()
            keyGen.init(spec)
            keyGen.generateKey()
        } catch (_: Throwable) {
            // Non-Android JVM test fallback (e.g. Robolectric where AndroidKeyStore daemon is absent)
            jvmTestFallbackKey ?: runCatching {
                val keyGen = KeyGenerator.getInstance("AES")
                keyGen.init(256, secureRandom)
                keyGen.generateKey().also { jvmTestFallbackKey = it }
            }.getOrNull()
        }
    }
}
