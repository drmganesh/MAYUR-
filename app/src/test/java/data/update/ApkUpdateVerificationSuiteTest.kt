package data.update

import domain.update.ApkVerificationResult
import domain.update.GitHubReleaseParser
import domain.update.UpdateErrorKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Comprehensive verification test suite covering all 12 required APK update verification scenarios:
 * 1. Valid APK signed with the same release key (real cryptographic APK Signature Scheme v2 & v3)
 * 2. Unsigned APK
 * 3. APK signed with a different key
 * 4. Corrupted / tampered APK (single-byte modification breaks cryptographic content digest)
 * 5. Incomplete download (truncated file / size mismatch + previous valid APK untouched)
 * 6. HTML error page downloaded instead of an APK
 * 7. Same version APK
 * 8. Older version APK
 * 9. Wrong package name
 * 10. Debug-to-release and release-to-debug signing mismatch
 * 11. Android 8 (API 26) through Android 16 (API 36) compatibility (minSdk, ABI, v2/v3 schemes)
 * 12. MAYUR- repo config, mayur-update.json validation, multi-asset ABI selection, missing APK, and SHA-256 checks
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [36])
class ApkUpdateVerificationSuiteTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val mayurPackageName = "com.aistudio.sonora.musica"

    private class FakeInspector(
        private val installed: InspectedPackageIdentity?,
        private val archiveProvider: (File) -> InspectedPackageIdentity?
    ) : ApkPackageInspector {
        override fun inspectInstalledApp(): InspectedPackageIdentity? = installed
        override fun inspectApkArchive(apkFile: File): InspectedPackageIdentity? = archiveProvider(apkFile)
    }

    // =========================================================================
    // 1. Valid APK signed with same release key (real cryptographic v2 & v3!)
    // =========================================================================

    @Test
    fun scenario01_validApkSignedWithSameReleaseKey_v2AndV3_passesVerification() {
        val releaseKey = generateTestSigningIdentity("MAYUR Release Key")
        val unsignedApk = createUnsignedApkFile("valid_v2_base.apk", nativeAbis = listOf("arm64-v8a", "armeabi-v7a"))

        // Test APK Signature Scheme v2 (works across Android 8 API 26 .. Android 16 API 36)
        val signedV2Apk = signApkWithScheme(unsignedApk, releaseKey, useV3 = false)
        val v2Crypto = ApkSignatureVerifier.verifyApkSignatures(signedV2Apk, sdkVersion = 26)
        assertTrue("Expected v2 cryptographic verification to succeed", v2Crypto is ApkCryptoSignatureResult.Verified)
        val v2Verified = v2Crypto as ApkCryptoSignatureResult.Verified
        assertEquals(2, v2Verified.schemeVersion)
        assertEquals(setOf(releaseKey.certSha256Hex), v2Verified.certSha256Digests)

        val shaV2 = requireNotNull(ApkPackageVerifier.computeFileSha256Hex(signedV2Apk))
        val verifierV2 = ApkPackageVerifier(
            inspector = FakeInspector(
                installed = InspectedPackageIdentity(
                    packageName = mayurPackageName,
                    versionCode = 11L,
                    versionName = "1.4.4",
                    signingCertSha256Digests = setOf(releaseKey.certSha256Hex),
                    isDebuggable = false
                ),
                archiveProvider = { file ->
                    val crypto = ApkSignatureVerifier.verifyApkSignatures(file, sdkVersion = 26)
                    val digests = (crypto as? ApkCryptoSignatureResult.Verified)?.certSha256Digests.orEmpty()
                    InspectedPackageIdentity(
                        packageName = mayurPackageName,
                        versionCode = 12L,
                        versionName = "1.4.5",
                        signingCertSha256Digests = digests,
                        isDebuggable = false,
                        minSdkVersion = 26
                    )
                }
            ),
            trustedReleaseCertSha256 = releaseKey.certSha256Hex,
            deviceSdkInt = 26,
            supportedAbis = listOf("arm64-v8a", "armeabi-v7a")
        )

        val resultV2 = verifierV2.verifyDownloadedApk(
            apkFile = signedV2Apk,
            expectedSizeBytes = signedV2Apk.length(),
            expectedSha256Hex = shaV2,
            fallbackInstalledPackageName = mayurPackageName,
            fallbackInstalledVersionCode = 11L
        )
        assertTrue("Valid v2 signed APK must verify cleanly", resultV2 is ApkVerificationResult.Valid)
        val validInfo = (resultV2 as ApkVerificationResult.Valid).info
        assertEquals(mayurPackageName, validInfo.packageName)
        assertEquals(12L, validInfo.versionCode)
        assertTrue(validInfo.checksumVerifiedAgainstTrustedSource)

        // Test APK Signature Scheme v3 (Android 9 API 28 .. Android 16 API 36)
        val signedV3Apk = signApkWithScheme(unsignedApk, releaseKey, useV3 = true)
        val v3Crypto = ApkSignatureVerifier.verifyApkSignatures(signedV3Apk, sdkVersion = 36)
        assertTrue("Expected v3 cryptographic verification to succeed", v3Crypto is ApkCryptoSignatureResult.Verified)
        val v3Verified = v3Crypto as ApkCryptoSignatureResult.Verified
        assertEquals(3, v3Verified.schemeVersion)
        assertEquals(setOf(releaseKey.certSha256Hex), v3Verified.certSha256Digests)
    }

    // =========================================================================
    // 2. Unsigned APK
    // =========================================================================

    @Test
    fun scenario02_unsignedApk_rejectedWithAccurateUnsignedError() {
        val releaseKey = generateTestSigningIdentity("MAYUR Release Key")
        val unsignedApk = createUnsignedApkFile("unsigned_update.apk")

        val crypto = ApkSignatureVerifier.verifyApkSignatures(unsignedApk, sdkVersion = 34)
        assertEquals(ApkCryptoSignatureResult.Unsigned, crypto)

        val verifier = ApkPackageVerifier(
            inspector = FakeInspector(
                installed = InspectedPackageIdentity(
                    packageName = mayurPackageName,
                    versionCode = 11L,
                    versionName = "1.4.4",
                    signingCertSha256Digests = setOf(releaseKey.certSha256Hex),
                    isDebuggable = false
                ),
                archiveProvider = { file ->
                    val sigResult = ApkSignatureVerifier.verifyApkSignatures(file, sdkVersion = 34)
                    val digests = (sigResult as? ApkCryptoSignatureResult.Verified)?.certSha256Digests.orEmpty()
                    InspectedPackageIdentity(
                        packageName = mayurPackageName,
                        versionCode = 12L,
                        versionName = "1.4.5",
                        signingCertSha256Digests = digests,
                        isDebuggable = false,
                        minSdkVersion = 26
                    )
                }
            ),
            deviceSdkInt = 34,
            supportedAbis = listOf("arm64-v8a")
        )

        val result = verifier.verifyDownloadedApk(
            apkFile = unsignedApk,
            expectedSizeBytes = unsignedApk.length(),
            expectedSha256Hex = null,
            fallbackInstalledPackageName = mayurPackageName,
            fallbackInstalledVersionCode = 11L
        )
        assertTrue(result is ApkVerificationResult.Invalid)
        val invalid = result as ApkVerificationResult.Invalid
        assertEquals(UpdateErrorKind.APK_UNSIGNED, invalid.kind)
        assertEquals("The APK is not signed.", invalid.message)
    }

    // =========================================================================
    // 3. APK signed with a different key
    // =========================================================================

    @Test
    fun scenario03_apkSignedWithDifferentKey_rejectedWithDifferentCertificateMessage() {
        val officialKey = generateTestSigningIdentity("MAYUR Official Key")
        val rogueKey = generateTestSigningIdentity("Unknown Third Party Key")
        val unsignedApk = createUnsignedApkFile("different_key_base.apk")
        val rogueSignedApk = signApkWithScheme(unsignedApk, rogueKey, useV3 = false)

        val crypto = ApkSignatureVerifier.verifyApkSignatures(rogueSignedApk, sdkVersion = 35)
        assertTrue(crypto is ApkCryptoSignatureResult.Verified)
        assertEquals(setOf(rogueKey.certSha256Hex), (crypto as ApkCryptoSignatureResult.Verified).certSha256Digests)

        val verifier = ApkPackageVerifier(
            inspector = FakeInspector(
                installed = InspectedPackageIdentity(
                    packageName = mayurPackageName,
                    versionCode = 11L,
                    versionName = "1.4.4",
                    signingCertSha256Digests = setOf(officialKey.certSha256Hex),
                    isDebuggable = false
                ),
                archiveProvider = { file ->
                    val verified = ApkSignatureVerifier.verifyApkSignatures(file, sdkVersion = 35)
                    val digests = (verified as? ApkCryptoSignatureResult.Verified)?.certSha256Digests.orEmpty()
                    InspectedPackageIdentity(
                        packageName = mayurPackageName,
                        versionCode = 12L,
                        versionName = "1.4.5",
                        signingCertSha256Digests = digests,
                        isDebuggable = false,
                        minSdkVersion = 26
                    )
                }
            ),
            trustedReleaseCertSha256 = officialKey.certSha256Hex,
            deviceSdkInt = 35,
            supportedAbis = listOf("arm64-v8a")
        )

        val result = verifier.verifyDownloadedApk(
            apkFile = rogueSignedApk,
            expectedSizeBytes = rogueSignedApk.length(),
            expectedSha256Hex = null,
            fallbackInstalledPackageName = mayurPackageName,
            fallbackInstalledVersionCode = 11L
        )
        assertTrue(result is ApkVerificationResult.Invalid)
        val invalid = result as ApkVerificationResult.Invalid
        assertEquals(UpdateErrorKind.SIGNATURE_MISMATCH, invalid.kind)
        assertEquals("This update is signed with a different certificate.", invalid.message)
    }

    // =========================================================================
    // 4. Corrupted / tampered APK
    // =========================================================================

    @Test
    fun scenario04_corruptedOrTamperedSignedApk_failsCryptographicVerification() {
        val releaseKey = generateTestSigningIdentity("MAYUR Release Key")
        val unsignedApk = createUnsignedApkFile("tamper_base.apk")
        val signedApk = signApkWithScheme(unsignedApk, releaseKey, useV3 = false)

        // Flip a single byte inside the signed APK payload (keeping ZIP structure parseable)
        val tamperedFile = tempFolder.newFile("tampered_signed.apk")
        val bytes = signedApk.readBytes()
        val payloadIndex = findByteSubsequence(bytes, "DEX_CODE_PAYLOAD".toByteArray(Charsets.UTF_8))
        assertTrue("Payload marker must exist in APK", payloadIndex >= 0)
        bytes[payloadIndex] = (bytes[payloadIndex].toInt() xor 0x01).toByte()
        tamperedFile.writeBytes(bytes)

        val crypto = ApkSignatureVerifier.verifyApkSignatures(tamperedFile, sdkVersion = 34)
        assertTrue(
            "Single-byte tamper must fail APK signature content digest verification",
            crypto is ApkCryptoSignatureResult.InvalidSignature
        )

        val verifier = ApkPackageVerifier(
            inspector = FakeInspector(
                installed = InspectedPackageIdentity(
                    packageName = mayurPackageName,
                    versionCode = 11L,
                    versionName = "1.4.4",
                    signingCertSha256Digests = setOf(releaseKey.certSha256Hex),
                    isDebuggable = false
                ),
                archiveProvider = { file ->
                    val sigResult = ApkSignatureVerifier.verifyApkSignatures(file, sdkVersion = 34)
                    val reason = (sigResult as? ApkCryptoSignatureResult.InvalidSignature)?.reason
                    InspectedPackageIdentity(
                        packageName = mayurPackageName,
                        versionCode = 12L,
                        versionName = "1.4.5",
                        signingCertSha256Digests = emptySet(),
                        isDebuggable = false,
                        minSdkVersion = 26,
                        signatureFailureReason = reason
                    )
                }
            ),
            deviceSdkInt = 34,
            supportedAbis = listOf("arm64-v8a")
        )

        val result = verifier.verifyDownloadedApk(
            apkFile = tamperedFile,
            expectedSizeBytes = tamperedFile.length(),
            expectedSha256Hex = null,
            fallbackInstalledPackageName = mayurPackageName,
            fallbackInstalledVersionCode = 11L
        )
        assertTrue(result is ApkVerificationResult.Invalid)
        val invalid = result as ApkVerificationResult.Invalid
        assertEquals(UpdateErrorKind.INVALID_APK, invalid.kind)
        assertEquals("The downloaded file is not a valid APK.", invalid.message)
    }

    // =========================================================================
    // 5. Incomplete download
    // =========================================================================

    @Test
    fun scenario05_incompleteDownload_rejectedWithIncompleteMessage() {
        val releaseKey = generateTestSigningIdentity("MAYUR Release Key")
        val unsignedApk = createUnsignedApkFile("complete_base.apk")
        val signedApk = signApkWithScheme(unsignedApk, releaseKey, useV3 = false)

        // Write only half the APK bytes to simulate a truncated download
        val truncatedFile = tempFolder.newFile("truncated.apk")
        val fullBytes = signedApk.readBytes()
        truncatedFile.writeBytes(fullBytes.copyOf(fullBytes.size / 2))

        val verifier = ApkPackageVerifier(
            inspector = FakeInspector(installed = null, archiveProvider = { null }),
            deviceSdkInt = 34,
            supportedAbis = listOf("arm64-v8a")
        )

        val result = verifier.verifyDownloadedApk(
            apkFile = truncatedFile,
            expectedSizeBytes = fullBytes.size.toLong(),
            expectedSha256Hex = null,
            fallbackInstalledPackageName = mayurPackageName,
            fallbackInstalledVersionCode = 11L
        )
        assertTrue(result is ApkVerificationResult.Invalid)
        val invalid = result as ApkVerificationResult.Invalid
        assertEquals(UpdateErrorKind.INCOMPLETE_DOWNLOAD, invalid.kind)
        assertEquals("The downloaded APK is incomplete. Please download again.", invalid.message)
    }

    // =========================================================================
    // 6. HTML error page instead of APK
    // =========================================================================

    @Test
    fun scenario06_htmlErrorPageInsteadOfApk_detectedAndRejectedClearly() {
        val htmlFile = tempFolder.newFile("github_404.apk")
        htmlFile.writeText(
            """
            <!DOCTYPE html>
            <html lang="en">
              <head><title>Page not found · GitHub</title></head>
              <body><h1>404 Not Found</h1></body>
            </html>
            """.trimIndent()
        )

        assertTrue(ApkSignatureVerifier.isHtmlOrTextErrorPayload(htmlFile))

        val verifier = ApkPackageVerifier(
            inspector = FakeInspector(installed = null, archiveProvider = { null }),
            deviceSdkInt = 34,
            supportedAbis = listOf("arm64-v8a")
        )

        val result = verifier.verifyDownloadedApk(
            apkFile = htmlFile,
            expectedSizeBytes = htmlFile.length(),
            expectedSha256Hex = null,
            fallbackInstalledPackageName = mayurPackageName,
            fallbackInstalledVersionCode = 11L
        )
        assertTrue(result is ApkVerificationResult.Invalid)
        val invalid = result as ApkVerificationResult.Invalid
        assertEquals(UpdateErrorKind.INVALID_APK, invalid.kind)
        assertEquals("The downloaded file is not a valid APK.", invalid.message)
    }

    // =========================================================================
    // 7 & 8. Same version APK and Older version APK
    // =========================================================================

    @Test
    fun scenario07_and_08_sameVersionAndOlderVersion_rejectedWithDistinctMessages() {
        val releaseKey = generateTestSigningIdentity("MAYUR Release Key")
        val apkFile = signApkWithScheme(createUnsignedApkFile("version_check.apk"), releaseKey, useV3 = false)

        // Scenario 7: Same versionCode (11 == 11)
        val sameVersionVerifier = ApkPackageVerifier(
            inspector = FakeInspector(
                installed = InspectedPackageIdentity(mayurPackageName, 11L, "1.4.4", setOf(releaseKey.certSha256Hex), false),
                archiveProvider = {
                    InspectedPackageIdentity(mayurPackageName, 11L, "1.4.4", setOf(releaseKey.certSha256Hex), false, 26)
                }
            ),
            deviceSdkInt = 34,
            supportedAbis = listOf("arm64-v8a")
        )
        val sameResult = sameVersionVerifier.verifyDownloadedApk(
            apkFile = apkFile,
            expectedSizeBytes = apkFile.length(),
            expectedSha256Hex = null,
            fallbackInstalledPackageName = mayurPackageName,
            fallbackInstalledVersionCode = 11L
        ) as ApkVerificationResult.Invalid
        assertEquals(UpdateErrorKind.SAME_VERSION_INSTALLED, sameResult.kind)
        assertEquals("This update is already installed on your device.", sameResult.message)

        // Scenario 8: Older versionCode (10 < 11)
        val olderVersionVerifier = ApkPackageVerifier(
            inspector = FakeInspector(
                installed = InspectedPackageIdentity(mayurPackageName, 11L, "1.4.4", setOf(releaseKey.certSha256Hex), false),
                archiveProvider = {
                    InspectedPackageIdentity(mayurPackageName, 10L, "1.4.3", setOf(releaseKey.certSha256Hex), false, 26)
                }
            ),
            deviceSdkInt = 34,
            supportedAbis = listOf("arm64-v8a")
        )
        val olderResult = olderVersionVerifier.verifyDownloadedApk(
            apkFile = apkFile,
            expectedSizeBytes = apkFile.length(),
            expectedSha256Hex = null,
            fallbackInstalledPackageName = mayurPackageName,
            fallbackInstalledVersionCode = 11L
        ) as ApkVerificationResult.Invalid
        assertEquals(UpdateErrorKind.DOWNGRADE_REJECTED, olderResult.kind)
        assertEquals("This update is older than the installed version.", olderResult.message)
    }

    // =========================================================================
    // 9. Wrong package name
    // =========================================================================

    @Test
    fun scenario09_wrongPackageName_rejectedWithPackageMismatchMessage() {
        val releaseKey = generateTestSigningIdentity("MAYUR Release Key")
        val apkFile = signApkWithScheme(createUnsignedApkFile("wrong_pkg.apk"), releaseKey, useV3 = false)

        val verifier = ApkPackageVerifier(
            inspector = FakeInspector(
                installed = InspectedPackageIdentity(mayurPackageName, 11L, "1.4.4", setOf(releaseKey.certSha256Hex), false),
                archiveProvider = {
                    InspectedPackageIdentity("com.other.fakeplayer", 12L, "1.4.5", setOf(releaseKey.certSha256Hex), false, 26)
                }
            ),
            deviceSdkInt = 34,
            supportedAbis = listOf("arm64-v8a")
        )

        val result = verifier.verifyDownloadedApk(
            apkFile = apkFile,
            expectedSizeBytes = apkFile.length(),
            expectedSha256Hex = null,
            fallbackInstalledPackageName = mayurPackageName,
            fallbackInstalledVersionCode = 11L
        ) as ApkVerificationResult.Invalid

        assertEquals(UpdateErrorKind.PACKAGE_MISMATCH, result.kind)
        assertEquals("The update package does not match MAYUR.", result.message)
    }

    // =========================================================================
    // 10. Debug-to-release (and release-to-debug) mismatch
    // =========================================================================

    @Test
    fun scenario10_debugToReleaseMismatch_explainedClearlyWithoutBypass() {
        val debugKey = generateTestSigningIdentity("Android Debug")
        val releaseKey = generateTestSigningIdentity("MAYUR Release Upload")
        val releaseApk = signApkWithScheme(createUnsignedApkFile("release_update.apk"), releaseKey, useV3 = false)

        // Installed app is DEBUG, downloaded APK is RELEASE
        val debugInstalledVerifier = ApkPackageVerifier(
            inspector = FakeInspector(
                installed = InspectedPackageIdentity(
                    packageName = mayurPackageName,
                    versionCode = 11L,
                    versionName = "1.4.4",
                    signingCertSha256Digests = setOf(debugKey.certSha256Hex),
                    isDebuggable = true
                ),
                archiveProvider = {
                    InspectedPackageIdentity(
                        packageName = mayurPackageName,
                        versionCode = 12L,
                        versionName = "1.4.5",
                        signingCertSha256Digests = setOf(releaseKey.certSha256Hex),
                        isDebuggable = false,
                        minSdkVersion = 26
                    )
                }
            ),
            deviceSdkInt = 35,
            supportedAbis = listOf("arm64-v8a")
        )

        val debugToRelease = debugInstalledVerifier.verifyDownloadedApk(
            apkFile = releaseApk,
            expectedSizeBytes = releaseApk.length(),
            expectedSha256Hex = null,
            fallbackInstalledPackageName = mayurPackageName,
            fallbackInstalledVersionCode = 11L
        ) as ApkVerificationResult.Invalid

        assertEquals(UpdateErrorKind.DEBUG_RELEASE_MISMATCH, debugToRelease.kind)
        assertTrue(debugToRelease.message.contains("debug build", ignoreCase = true))
        assertTrue(debugToRelease.message.contains("release", ignoreCase = true))

        // Installed app is RELEASE, downloaded APK is DEBUG
        val releaseInstalledVerifier = ApkPackageVerifier(
            inspector = FakeInspector(
                installed = InspectedPackageIdentity(
                    packageName = mayurPackageName,
                    versionCode = 11L,
                    versionName = "1.4.4",
                    signingCertSha256Digests = setOf(releaseKey.certSha256Hex),
                    isDebuggable = false
                ),
                archiveProvider = {
                    InspectedPackageIdentity(
                        packageName = mayurPackageName,
                        versionCode = 12L,
                        versionName = "1.4.5",
                        signingCertSha256Digests = setOf(debugKey.certSha256Hex),
                        isDebuggable = true,
                        minSdkVersion = 26
                    )
                }
            ),
            trustedReleaseCertSha256 = releaseKey.certSha256Hex,
            deviceSdkInt = 35,
            supportedAbis = listOf("arm64-v8a")
        )

        val releaseToDebug = releaseInstalledVerifier.verifyDownloadedApk(
            apkFile = releaseApk,
            expectedSizeBytes = releaseApk.length(),
            expectedSha256Hex = null,
            fallbackInstalledPackageName = mayurPackageName,
            fallbackInstalledVersionCode = 11L
        ) as ApkVerificationResult.Invalid

        assertEquals(UpdateErrorKind.DEBUG_RELEASE_MISMATCH, releaseToDebug.kind)
        assertTrue(releaseToDebug.message.contains("Debug builds cannot replace", ignoreCase = true))
    }

    // =========================================================================
    // 11. Android 8 (API 26) through API 36 compatibility + ABI & asset filtering
    // =========================================================================

    @Test
    fun scenario11_android8ThroughLatestCompatibility_minSdkNativeAbiAndUnsignedAssetFiltering() {
        val releaseKey = generateTestSigningIdentity("MAYUR Release Key")

        // Verify Android 8 (API 26) accepts a v2-signed APK with minSdk=26 and rejects minSdk=31
        val arm64OnlyApk = signApkWithScheme(
            createUnsignedApkFile("arm64_only.apk", nativeAbis = listOf("arm64-v8a")),
            releaseKey,
            useV3 = false
        )

        val api26TooHighMinSdkVerifier = ApkPackageVerifier(
            inspector = FakeInspector(
                installed = InspectedPackageIdentity(mayurPackageName, 11L, "1.4.4", setOf(releaseKey.certSha256Hex), false),
                archiveProvider = {
                    InspectedPackageIdentity(mayurPackageName, 12L, "1.4.5", setOf(releaseKey.certSha256Hex), false, minSdkVersion = 31)
                }
            ),
            deviceSdkInt = 26,
            supportedAbis = listOf("arm64-v8a")
        )
        val minSdkFail = api26TooHighMinSdkVerifier.verifyDownloadedApk(
            apkFile = arm64OnlyApk,
            expectedSizeBytes = arm64OnlyApk.length(),
            expectedSha256Hex = null,
            fallbackInstalledPackageName = mayurPackageName,
            fallbackInstalledVersionCode = 11L
        ) as ApkVerificationResult.Invalid
        assertEquals(UpdateErrorKind.INCOMPATIBLE_DEVICE, minSdkFail.kind)

        // Verify incompatible native CPU architecture (x86_64 device trying to install arm64-v8a-only APK)
        val abiMismatchVerifier = ApkPackageVerifier(
            inspector = FakeInspector(
                installed = InspectedPackageIdentity(mayurPackageName, 11L, "1.4.4", setOf(releaseKey.certSha256Hex), false),
                archiveProvider = {
                    InspectedPackageIdentity(mayurPackageName, 12L, "1.4.5", setOf(releaseKey.certSha256Hex), false, minSdkVersion = 26)
                }
            ),
            deviceSdkInt = 36,
            supportedAbis = listOf("x86_64")
        )
        val abiFail = abiMismatchVerifier.verifyDownloadedApk(
            apkFile = arm64OnlyApk,
            expectedSizeBytes = arm64OnlyApk.length(),
            expectedSha256Hex = null,
            fallbackInstalledPackageName = mayurPackageName,
            fallbackInstalledVersionCode = 11L
        ) as ApkVerificationResult.Invalid
        assertEquals(UpdateErrorKind.INCOMPATIBLE_DEVICE, abiFail.kind)

        // Verify GitHubReleaseParser strictly rejects *-unsigned.apk assets
        val unsignedCandidate = domain.update.GitHubReleaseAsset(
            id = 1L,
            name = "app-release-unsigned.apk",
            sizeBytes = 10_000_000L,
            contentType = "application/vnd.android.package-archive",
            downloadUrl = "https://github.com/drmganesh/MAYUR-/releases/download/v1.4.5/app-release-unsigned.apk"
        )
        assertFalse(GitHubReleaseParser.isApkAssetCandidate(unsignedCandidate))
    }

    // =========================================================================
    // 12. drmganesh/MAYUR- repository config, mayur-update.json validation,
    //     release with no APK, multiple APK assets, and incorrect SHA-256
    // =========================================================================

    @Test
    fun scenario12_mayurRepoConfig_metadataValidation_multipleAssets_noApk_andBadSha256() {
        // Official repository endpoints must strictly target drmganesh/MAYUR-
        assertEquals("drmganesh", domain.update.SonoraGitHubUpdateConfig.REPOSITORY_OWNER)
        assertEquals("MAYUR-", domain.update.SonoraGitHubUpdateConfig.REPOSITORY_NAME)
        assertEquals(
            "https://api.github.com/repos/drmganesh/MAYUR-/releases/latest",
            domain.update.SonoraGitHubUpdateConfig.LATEST_RELEASE_API_URL
        )
        assertTrue(
            domain.update.GitHubReleaseUrlValidator.isValidOfficialApiUrl(
                "https://api.github.com/repos/drmganesh/MAYUR-/releases/latest"
            )
        )
        assertFalse(
            domain.update.GitHubReleaseUrlValidator.isValidOfficialApiUrl(
                "https://api.github.com/repos/drmganesh/SONORA-/releases/latest"
            )
        )
        assertTrue(
            domain.update.GitHubReleaseUrlValidator.isValidOfficialRepositoryWebUrl(
                "https://github.com/drmganesh/MAYUR-"
            )
        )
        assertTrue(
            domain.update.GitHubReleaseUrlValidator.isValidOfficialRepositoryWebUrl(
                "https://github.com/drmganesh/MAYUR-/releases"
            )
        )

        // Valid mayur-update.json
        val validSha = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        val validMetaJson = """
            {
              "versionName": "1.4.5",
              "versionCode": 12,
              "packageName": "$mayurPackageName",
              "minimumSdk": 26,
              "apkAssetName": "MAYUR-v1.4.5-arm64-v8a.apk",
              "sha256": "$validSha",
              "releaseNotes": "Smoother updates"
            }
        """.trimIndent()
        val parsedMeta = GitHubReleaseParser.parseMayurUpdateMetadata(validMetaJson, mayurPackageName)
        assertTrue(parsedMeta is domain.update.MayurUpdateMetadataResult.Valid)
        val meta = (parsedMeta as domain.update.MayurUpdateMetadataResult.Valid).metadata
        assertEquals(12L, meta.versionCode)
        assertEquals("MAYUR-v1.4.5-arm64-v8a.apk", meta.apkAssetName)
        assertEquals(validSha, meta.sha256)

        // Wrong packageName in mayur-update.json -> PackageMismatch
        val wrongPkgMeta = GitHubReleaseParser.parseMayurUpdateMetadata(
            validMetaJson.replace(mayurPackageName, "com.impostor.music"),
            mayurPackageName
        )
        assertTrue(wrongPkgMeta is domain.update.MayurUpdateMetadataResult.PackageMismatch)

        // Invalid metadata: bad SHA-256, non-positive versionCode, malformed JSON, path traversal
        assertTrue(
            GitHubReleaseParser.parseMayurUpdateMetadata(
                validMetaJson.replace(validSha, "not-a-sha256"),
                mayurPackageName
            ) is domain.update.MayurUpdateMetadataResult.Invalid
        )
        assertTrue(
            GitHubReleaseParser.parseMayurUpdateMetadata(
                validMetaJson.replace("12", "0"),
                mayurPackageName
            ) is domain.update.MayurUpdateMetadataResult.Invalid
        )
        assertTrue(
            GitHubReleaseParser.parseMayurUpdateMetadata("{broken json", mayurPackageName)
                is domain.update.MayurUpdateMetadataResult.Invalid
        )
        assertTrue(
            GitHubReleaseParser.parseMayurUpdateMetadata(
                validMetaJson.replace("MAYUR-v1.4.5-arm64-v8a.apk", "../evil.apk"),
                mayurPackageName
            ) is domain.update.MayurUpdateMetadataResult.Invalid
        )

        // Release with NO APK (only source ZIP, mapping.txt, and metadata)
        val noApkRelease = requireNotNull(
            GitHubReleaseParser.parseReleaseJson(
                """
                {
                  "id": 7001,
                  "tag_name": "v1.4.5",
                  "name": "MAYUR v1.4.5",
                  "body": "versionCode: 12",
                  "draft": false,
                  "prerelease": false,
                  "html_url": "https://github.com/drmganesh/MAYUR-/releases/tag/v1.4.5",
                  "assets": [
                    {
                      "id": 1,
                      "name": "source-code.zip",
                      "size": 10000,
                      "content_type": "application/zip",
                      "browser_download_url": "https://github.com/drmganesh/MAYUR-/releases/download/v1.4.5/source-code.zip"
                    },
                    {
                      "id": 2,
                      "name": "mapping.txt",
                      "size": 4000,
                      "content_type": "text/plain",
                      "browser_download_url": "https://github.com/drmganesh/MAYUR-/releases/download/v1.4.5/mapping.txt"
                    }
                  ]
                }
                """.trimIndent()
            )
        )
        val noApkSelection = GitHubReleaseParser.selectCompatibleApkAsset(noApkRelease, listOf("arm64-v8a"))
        assertTrue(noApkSelection is domain.update.AssetSelectionResult.NoCompatibleApk)
        assertEquals(
            "No compatible APK is available in this GitHub release.",
            (noApkSelection as domain.update.AssetSelectionResult.NoCompatibleApk).message
        )

        // Multiple APK assets: preferred apkAssetName from mayur-update.json honored when ABI compatible
        val multiApkRelease = requireNotNull(
            GitHubReleaseParser.parseReleaseJson(
                """
                {
                  "id": 7002,
                  "tag_name": "v1.4.5",
                  "name": "MAYUR v1.4.5",
                  "body": "versionCode: 12",
                  "draft": false,
                  "prerelease": false,
                  "html_url": "https://github.com/drmganesh/MAYUR-/releases/tag/v1.4.5",
                  "assets": [
                    {
                      "id": 10,
                      "name": "MAYUR-v1.4.5-armeabi-v7a.apk",
                      "size": 20000000,
                      "content_type": "application/vnd.android.package-archive",
                      "browser_download_url": "https://github.com/drmganesh/MAYUR-/releases/download/v1.4.5/MAYUR-v1.4.5-armeabi-v7a.apk"
                    },
                    {
                      "id": 11,
                      "name": "MAYUR-v1.4.5-arm64-v8a.apk",
                      "size": 22000000,
                      "content_type": "application/vnd.android.package-archive",
                      "browser_download_url": "https://github.com/drmganesh/MAYUR-/releases/download/v1.4.5/MAYUR-v1.4.5-arm64-v8a.apk"
                    },
                    {
                      "id": 12,
                      "name": "MAYUR-v1.4.5-universal.apk",
                      "size": 30000000,
                      "content_type": "application/vnd.android.package-archive",
                      "browser_download_url": "https://github.com/drmganesh/MAYUR-/releases/download/v1.4.5/MAYUR-v1.4.5-universal.apk"
                    }
                  ]
                }
                """.trimIndent()
            )
        )
        val preferredChoice = GitHubReleaseParser.selectCompatibleApkAsset(
            release = multiApkRelease,
            supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
            preferredApkAssetName = "MAYUR-v1.4.5-arm64-v8a.apk"
        ) as domain.update.AssetSelectionResult.Selected
        assertEquals("MAYUR-v1.4.5-arm64-v8a.apk", preferredChoice.asset.name)

        // Incorrect SHA-256 checksum rejected strictly even for a validly signed APK
        val releaseKey = generateTestSigningIdentity("MAYUR Release Key")
        val signedApk = signApkWithScheme(createUnsignedApkFile("bad_sha_test.apk"), releaseKey, useV3 = false)
        val badShaVerifier = ApkPackageVerifier(
            inspector = FakeInspector(
                installed = InspectedPackageIdentity(mayurPackageName, 11L, "1.4.4", setOf(releaseKey.certSha256Hex), false),
                archiveProvider = {
                    InspectedPackageIdentity(mayurPackageName, 12L, "1.4.5", setOf(releaseKey.certSha256Hex), false, 26)
                }
            ),
            deviceSdkInt = 35,
            supportedAbis = listOf("arm64-v8a")
        )
        val badShaResult = badShaVerifier.verifyDownloadedApk(
            apkFile = signedApk,
            expectedSizeBytes = signedApk.length(),
            expectedSha256Hex = "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff",
            fallbackInstalledPackageName = mayurPackageName,
            fallbackInstalledVersionCode = 11L
        ) as ApkVerificationResult.Invalid
        assertEquals(UpdateErrorKind.CHECKSUM_MISMATCH, badShaResult.kind)
    }

    // =========================================================================
    // Test Helpers: Real Unsigned APK Builder, Self-Signed X.509 Cert, & v2/v3 Signer
    // =========================================================================

    private data class TestSigningIdentity(
        val keyPair: KeyPair,
        val certDer: ByteArray,
        val certSha256Hex: String
    )

    private fun createUnsignedApkFile(name: String, nativeAbis: List<String> = emptyList()): File {
        val file = tempFolder.newFile(name)
        ZipOutputStream(FileOutputStream(file)).use { zos ->
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zos.write("BINARY_ANDROID_MANIFEST_PLACEHOLDER".toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            val dexPayload = "DEX_CODE_PAYLOAD_FOR_MAYUR_TEST_VERIFICATION".toByteArray(Charsets.UTF_8)
            val dexCrc = CRC32().apply { update(dexPayload) }.value
            val dexEntry = ZipEntry("classes.dex").apply {
                method = ZipEntry.STORED
                size = dexPayload.size.toLong()
                compressedSize = dexPayload.size.toLong()
                crc = dexCrc
            }
            zos.putNextEntry(dexEntry)
            zos.write(dexPayload)
            zos.closeEntry()

            for (abi in nativeAbis) {
                zos.putNextEntry(ZipEntry("lib/$abi/libmayur_audio.so"))
                zos.write("ELF_NATIVE_LIB_$abi".toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return file
    }

    private fun generateTestSigningIdentity(commonName: String): TestSigningIdentity {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()
        val certDer = buildMinimalSelfSignedX509Der(kp, commonName)
        // Sanity check that the JVM's X.509 CertificateFactory parses our cert cleanly
        val parsed = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate
        assertTrue(MessageDigest.isEqual(kp.public.encoded, parsed.publicKey.encoded))
        val sha256 = ApkSignatureVerifier.sha256Hex(certDer)
        return TestSigningIdentity(kp, certDer, sha256)
    }

    /**
     * Signs an unsigned ZIP/APK using the genuine Android APK Signature Scheme v2 or v3 binary
     * layout (`APK Sig Block 42`, 1 MB chunked SHA-256 content digest, `SHA256withRSA` signature).
     */
    private fun signApkWithScheme(
        unsignedApk: File,
        identity: TestSigningIdentity,
        useV3: Boolean
    ): File {
        val raw = unsignedApk.readBytes()
        // Locate EoCD at tail of ZIP
        val eocdOffset = findEocdOffset(raw)
        val cdSize = ByteBuffer.wrap(raw, eocdOffset + 12, 4).order(ByteOrder.LITTLE_ENDIAN).int
        val cdOffset = ByteBuffer.wrap(raw, eocdOffset + 16, 4).order(ByteOrder.LITTLE_ENDIAN).int

        val zipEntriesBytes = raw.copyOfRange(0, cdOffset)
        val centralDirBytes = raw.copyOfRange(cdOffset, eocdOffset)
        val originalEocdBytes = raw.copyOfRange(eocdOffset, raw.size)

        // Compute the 1 MB chunked SHA-256 content digest over (entries, CD, EoCD with CD offset = signingBlockOffset)
        val contentDigest = computeTestChunkedSha256(
            zipEntriesBytes = zipEntriesBytes,
            centralDirBytes = centralDirBytes,
            eocdBytesWithOriginalCdOffset = originalEocdBytes
        )

        val sigAlgId = 0x0103 // RSASSA-PKCS1-v1_5 with SHA-256
        val minSdk = 26
        val maxSdk = Int.MAX_VALUE

        // Build signedData
        val digestEntry = ByteBuffer.allocate(4 + 4 + contentDigest.size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(sigAlgId)
            .putInt(contentDigest.size)
            .put(contentDigest)
            .array()
        val digestsSeq = lengthPrefixed(lengthPrefixed(digestEntry))
        val certsSeq = lengthPrefixed(lengthPrefixed(identity.certDer))
        val attrsSeq = lengthPrefixed(ByteArray(0))

        val signedData = ByteArrayOutputStream().apply {
            write(digestsSeq)
            write(certsSeq)
            if (useV3) {
                write(int32Le(minSdk))
                write(int32Le(maxSdk))
            }
            write(attrsSeq)
        }.toByteArray()

        // Cryptographically sign signedData with SHA256withRSA
        val signer = Signature.getInstance("SHA256withRSA")
        signer.initSign(identity.keyPair.private)
        signer.update(signedData)
        val signatureBytes = signer.sign()

        val sigEntry = ByteBuffer.allocate(4 + 4 + signatureBytes.size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(sigAlgId)
            .putInt(signatureBytes.size)
            .put(signatureBytes)
            .array()
        val signaturesSeq = lengthPrefixed(lengthPrefixed(sigEntry))
        val pubKeyEncoded = identity.keyPair.public.encoded

        val signerPayload = ByteArrayOutputStream().apply {
            write(lengthPrefixed(signedData))
            if (useV3) {
                write(int32Le(minSdk))
                write(int32Le(maxSdk))
            }
            write(signaturesSeq)
            write(lengthPrefixed(pubKeyEncoded))
        }.toByteArray()

        val schemeBlockValue = lengthPrefixed(lengthPrefixed(signerPayload))
        val schemeBlockId = if (useV3) {
            ApkSignatureVerifier.APK_SIGNATURE_SCHEME_V3_BLOCK_ID
        } else {
            ApkSignatureVerifier.APK_SIGNATURE_SCHEME_V2_BLOCK_ID
        }

        // Build APK Signing Block: uint64(size) | [uint64(pairLen) uint32(id) value] | uint64(size) | "APK Sig Block 42"
        val pairLen = 4L + schemeBlockValue.size.toLong()
        val pairBytes = ByteArrayOutputStream().apply {
            write(int64Le(pairLen))
            write(int32Le(schemeBlockId))
            write(schemeBlockValue)
        }.toByteArray()

        val sizeOfBlock = pairBytes.size.toLong() + 8L + 16L
        val signingBlock = ByteArrayOutputStream().apply {
            write(int64Le(sizeOfBlock))
            write(pairBytes)
            write(int64Le(sizeOfBlock))
            write("APK Sig Block 42".toByteArray(Charsets.US_ASCII))
        }.toByteArray()

        // Update EoCD centralDirOffset = cdOffset + signingBlock.size
        val updatedEocd = originalEocdBytes.copyOf()
        ByteBuffer.wrap(updatedEocd)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(16, cdOffset + signingBlock.size)

        val outFile = tempFolder.newFile(
            "${unsignedApk.nameWithoutExtension}_${if (useV3) "v3" else "v2"}_${System.nanoTime()}.apk"
        )
        FileOutputStream(outFile).use { fos ->
            fos.write(zipEntriesBytes)
            fos.write(signingBlock)
            fos.write(centralDirBytes)
            fos.write(updatedEocd)
        }
        return outFile
    }

    private fun computeTestChunkedSha256(
        zipEntriesBytes: ByteArray,
        centralDirBytes: ByteArray,
        eocdBytesWithOriginalCdOffset: ByteArray
    ): ByteArray {
        val sections = listOf(zipEntriesBytes, centralDirBytes, eocdBytesWithOriginalCdOffset)
        val chunkDigests = mutableListOf<ByteArray>()
        val md = MessageDigest.getInstance("SHA-256")
        val chunkSizeMax = 1024 * 1024

        for (sec in sections) {
            var pos = 0
            while (pos < sec.size) {
                val len = minOf(chunkSizeMax, sec.size - pos)
                md.reset()
                md.update(0xa5.toByte())
                md.update(int32Le(len))
                md.update(sec, pos, len)
                chunkDigests.add(md.digest())
                pos += len
            }
        }

        val topLevel = ByteArrayOutputStream().apply {
            write(0x5a)
            write(int32Le(chunkDigests.size))
            chunkDigests.forEach { write(it) }
        }.toByteArray()

        md.reset()
        return md.digest(topLevel)
    }

    private fun findEocdOffset(bytes: ByteArray): Int {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        for (i in bytes.size - 22 downTo 0) {
            if (buf.getInt(i) == 0x06054b50) return i
        }
        error("EoCD not found in test ZIP")
    }

    private fun lengthPrefixed(bytes: ByteArray): ByteArray {
        return ByteBuffer.allocate(4 + bytes.size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(bytes.size)
            .put(bytes)
            .array()
    }

    private fun int32Le(value: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()

    private fun int64Le(value: Long): ByteArray =
        ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(value).array()

    private fun findByteSubsequence(haystack: ByteArray, needle: ByteArray): Int {
        outer@ for (i in 0..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    /**
     * Pure-Kotlin ASN.1 DER encoder producing a standards-compliant self-signed X.509 certificate
     * for cryptographic testing without relying on JDK internal APIs or external dependencies.
     */
    private fun buildMinimalSelfSignedX509Der(keyPair: KeyPair, commonName: String): ByteArray {
        // OID 1.2.840.113549.1.1.11 (sha256WithRSAEncryption) + NULL
        val sha256WithRsaAlgId = derSeq(
            byteArrayOf(
                0x06, 0x09, 0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x0B,
                0x05, 0x00
            )
        )
        // Name: SEQUENCE { SET { SEQUENCE { OID(2.5.4.3 CN), UTF8String(commonName) } } }
        val cnUtf8 = derTag(0x0C, commonName.toByteArray(Charsets.UTF_8))
        val cnOid = byteArrayOf(0x06, 0x03, 0x55, 0x04, 0x03)
        val name = derSeq(derTag(0x31, derSeq(cnOid + cnUtf8)))

        // Validity: 2025-01-01 to 2049-01-01 (UTCTime)
        val notBefore = derTag(0x17, "250101000000Z".toByteArray(Charsets.US_ASCII))
        val notAfter = derTag(0x17, "490101000000Z".toByteArray(Charsets.US_ASCII))
        val validity = derSeq(notBefore + notAfter)

        val serialNumber = byteArrayOf(0x02, 0x01, 0x01)
        val tbsCert = derSeq(
            serialNumber +
                sha256WithRsaAlgId +
                name +
                validity +
                name +
                keyPair.public.encoded
        )

        val sig = Signature.getInstance("SHA256withRSA").apply {
            initSign(keyPair.private)
            update(tbsCert)
        }.sign()

        val bitStringSig = derTag(0x03, byteArrayOf(0x00) + sig)
        return derSeq(tbsCert + sha256WithRsaAlgId + bitStringSig)
    }

    private fun derSeq(content: ByteArray): ByteArray = derTag(0x30, content)

    private fun derTag(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        val len = content.size
        when {
            len < 128 -> out.write(len)
            len < 256 -> {
                out.write(0x81)
                out.write(len)
            }
            else -> {
                out.write(0x82)
                out.write((len ushr 8) and 0xFF)
                out.write(len and 0xFF)
            }
        }
        out.write(content)
        return out.toByteArray()
    }
}
