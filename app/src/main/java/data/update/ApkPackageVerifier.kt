package data.update

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import domain.branding.AppBranding
import domain.update.ApkVerificationResult
import domain.update.GitHubReleaseParser
import domain.update.UpdateErrorKind
import domain.update.VerifiedApkInfo
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipFile

data class InspectedPackageIdentity(
    val packageName: String,
    val versionCode: Long,
    val versionName: String,
    val signingCertSha256Digests: Set<String>,
    val isDebuggable: Boolean? = null,
    val minSdkVersion: Int? = null,
    val signatureFailureReason: String? = null
)

/**
 * Abstraction over Android PackageManager archive & installed package inspection so every
 * security check (corrupt APK, wrong package, downgrade, mismatched signing cert, debug vs release)
 * can be verified deterministically in JVM/Robolectric tests as well as on real devices.
 */
interface ApkPackageInspector {
    fun inspectInstalledApp(): InspectedPackageIdentity?
    fun inspectApkArchive(apkFile: File): InspectedPackageIdentity?
}

class AndroidApkPackageInspector(private val context: Context) : ApkPackageInspector {

    private val appContext = context.applicationContext

    override fun inspectInstalledApp(): InspectedPackageIdentity? {
        return runCatching {
            val pm = appContext.packageManager
            val pkgInfo = getPackageInfoWithSignatures(pm, appContext.packageName) ?: return null
            var digests = extractSigningCertificateSha256Digests(pkgInfo)
            // Fallback for Android 8 (API 26-27) or OEM quirks where PackageManager omits v2/v3 certs
            if (digests.isEmpty()) {
                val sourceApk = pkgInfo.applicationInfo?.sourceDir?.let { File(it) }
                if (sourceApk != null && sourceApk.isFile && sourceApk.canRead()) {
                    val verified = ApkSignatureVerifier.verifyApkSignatures(sourceApk, Build.VERSION.SDK_INT)
                    if (verified is ApkCryptoSignatureResult.Verified) {
                        digests = verified.certSha256Digests
                    }
                }
            }
            toIdentity(pkgInfo, digests, signatureFailureReason = null)
        }.getOrNull()
    }

    override fun inspectApkArchive(apkFile: File): InspectedPackageIdentity? {
        if (!apkFile.isFile || !apkFile.canRead()) return null
        return runCatching {
            val pm = appContext.packageManager
            val pkgInfo = getArchiveInfoWithSignatures(pm, apkFile.absolutePath) ?: return null
            val pmDigests = extractSigningCertificateSha256Digests(pkgInfo)

            // Always cryptographically verify APK Signature Scheme v2/v3 (and v1 fallback)
            // so Android 8 (API 26-27) v2-only APKs and Android 9-14 OEM PackageManager bugs
            // verify cleanly without ever accepting unsigned or tampered APKs.
            val cryptoResult = ApkSignatureVerifier.verifyApkSignatures(apkFile, Build.VERSION.SDK_INT)
            val (resolvedDigests, failureReason) = when (cryptoResult) {
                is ApkCryptoSignatureResult.Verified -> {
                    if (pmDigests.isEmpty()) {
                        cryptoResult.certSha256Digests to null
                    } else if (pmDigests.intersect(cryptoResult.certSha256Digests).isNotEmpty()) {
                        (pmDigests + cryptoResult.certSha256Digests) to null
                    } else {
                        emptySet<String>() to "APK signature block does not match PackageManager certificates."
                    }
                }
                ApkCryptoSignatureResult.Unsigned -> emptySet<String>() to null
                is ApkCryptoSignatureResult.InvalidSignature -> emptySet<String>() to cryptoResult.reason
                ApkCryptoSignatureResult.NotAZipArchive -> emptySet<String>() to "Downloaded file is not a valid ZIP/APK archive."
            }

            toIdentity(pkgInfo, resolvedDigests, signatureFailureReason = failureReason)
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun getPackageInfoWithSignatures(pm: PackageManager, packageName: String): PackageInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val flags = PackageManager.GET_SIGNING_CERTIFICATES.toLong() or
                PackageManager.GET_SIGNATURES.toLong()
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags))
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageInfo(
                packageName,
                PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
            )
        } else {
            pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
        }
    }

    @Suppress("DEPRECATION")
    private fun getArchiveInfoWithSignatures(pm: PackageManager, archivePath: String): PackageInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val flags = PackageManager.GET_SIGNING_CERTIFICATES.toLong() or
                PackageManager.GET_SIGNATURES.toLong()
            pm.getPackageArchiveInfo(archivePath, PackageManager.PackageInfoFlags.of(flags))
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageArchiveInfo(
                archivePath,
                PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
            )
        } else {
            pm.getPackageArchiveInfo(archivePath, PackageManager.GET_SIGNATURES)
        }
    }

    private fun toIdentity(
        pkgInfo: PackageInfo,
        digests: Set<String>,
        signatureFailureReason: String?
    ): InspectedPackageIdentity {
        val appInfo = pkgInfo.applicationInfo
        val isDebuggable = appInfo?.let { (it.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0 }
        val minSdkVersion = appInfo?.minSdkVersion?.takeIf { it > 0 }
        return InspectedPackageIdentity(
            packageName = pkgInfo.packageName.orEmpty(),
            versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo),
            versionName = pkgInfo.versionName.orEmpty(),
            signingCertSha256Digests = digests.map { it.lowercase(Locale.ROOT) }.toSet(),
            isDebuggable = isDebuggable,
            minSdkVersion = minSdkVersion,
            signatureFailureReason = signatureFailureReason
        )
    }

    @Suppress("DEPRECATION")
    private fun extractSigningCertificateSha256Digests(pkgInfo: PackageInfo): Set<String> {
        val result = linkedSetOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo
            if (signingInfo != null) {
                signingInfo.apkContentsSigners?.forEach { sig ->
                    result.add(sha256Hex(sig.toByteArray()))
                }
                signingInfo.signingCertificateHistory?.forEach { sig ->
                    result.add(sha256Hex(sig.toByteArray()))
                }
            }
        }
        if (result.isEmpty()) {
            pkgInfo.signatures?.forEach { sig ->
                result.add(sha256Hex(sig.toByteArray()))
            }
        }
        return result
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}

/**
 * Verifies every downloaded APK before MAYUR hands it to Android's PackageInstaller:
 * 1. Complete, non-empty file matching expected size (when provided)
 * 2. Not an HTML or text error page
 * 3. Valid ZIP/APK container containing AndroidManifest.xml
 * 4. Constant-time SHA-256 checksum verification when a trusted checksum is available
 * 5. Valid package metadata and cryptographic APK signature integrity
 * 6. Package name strictly matches installed MAYUR applicationId
 * 7. Compatible with device Android API level (minSdkVersion) and CPU architecture (ABI)
 * 8. Archive versionCode strictly exceeds installed versionCode (distinguishes older vs same)
 * 9. Signed APK whose certificate matches the installed MAYUR signing certificate (and optional
 *    configured trusted release certificate pin), with clear diagnostics for debug/release mismatch
 */
class ApkPackageVerifier(
    private val inspector: ApkPackageInspector,
    private val trustedReleaseCertSha256: String? = null,
    private val deviceSdkInt: Int = Build.VERSION.SDK_INT,
    private val supportedAbis: List<String> = Build.SUPPORTED_ABIS?.toList().orEmpty()
) {

    fun verifyDownloadedApk(
        apkFile: File,
        expectedSizeBytes: Long,
        expectedSha256Hex: String?,
        fallbackInstalledPackageName: String,
        fallbackInstalledVersionCode: Long
    ): ApkVerificationResult {
        if (!apkFile.isFile || apkFile.length() <= 0L) {
            return ApkVerificationResult.Invalid(
                UpdateErrorKind.INCOMPLETE_DOWNLOAD,
                "The downloaded APK is incomplete. Please download again."
            )
        }

        // Detect accidentally downloaded HTML/JSON/XML error pages before size or ZIP checks
        if (ApkSignatureVerifier.isHtmlOrTextErrorPayload(apkFile)) {
            return ApkVerificationResult.Invalid(
                UpdateErrorKind.INVALID_APK,
                "The downloaded file is not a valid APK."
            )
        }

        val actualSize = apkFile.length()
        if (expectedSizeBytes > 0L && actualSize != expectedSizeBytes) {
            return ApkVerificationResult.Invalid(
                UpdateErrorKind.INCOMPLETE_DOWNLOAD,
                "The downloaded APK is incomplete. Please download again."
            )
        }

        // Verify valid APK ZIP structure containing AndroidManifest.xml
        if (!hasValidApkZipStructure(apkFile)) {
            return ApkVerificationResult.Invalid(
                UpdateErrorKind.INVALID_APK,
                "The downloaded file is not a valid APK."
            )
        }

        // Compute SHA-256 digest and compare constant-time when trusted checksum is available
        val actualSha256 = computeFileSha256Hex(apkFile)
            ?: return ApkVerificationResult.Invalid(
                UpdateErrorKind.INVALID_APK,
                "The downloaded file is not a valid APK."
            )

        val normalizedExpectedSha256 = expectedSha256Hex?.trim()?.lowercase(Locale.ROOT)
            ?.takeIf { GitHubReleaseParser.isValidSha256Hex(it) }

        if (normalizedExpectedSha256 != null) {
            val expectedBytes = normalizedExpectedSha256.toByteArray(Charsets.UTF_8)
            val actualBytes = actualSha256.toByteArray(Charsets.UTF_8)
            if (!MessageDigest.isEqual(expectedBytes, actualBytes)) {
                return ApkVerificationResult.Invalid(
                    UpdateErrorKind.CHECKSUM_MISMATCH,
                    "APK checksum verification failed. The downloaded file may be corrupted."
                )
            }
        }

        // Inspect Android package metadata & cryptographic signing certificates
        val archiveIdentity = inspector.inspectApkArchive(apkFile)
            ?: return ApkVerificationResult.Invalid(
                UpdateErrorKind.INVALID_APK,
                "The downloaded file is not a valid APK."
            )

        if (!archiveIdentity.signatureFailureReason.isNullOrBlank()) {
            return ApkVerificationResult.Invalid(
                UpdateErrorKind.INVALID_APK,
                "The downloaded file is not a valid APK."
            )
        }

        val installedIdentity = inspector.inspectInstalledApp()
        val expectedPackageName = installedIdentity?.packageName?.takeIf { it.isNotBlank() }
            ?: fallbackInstalledPackageName
        val installedVersionCode = installedIdentity?.versionCode?.takeIf { it > 0L }
            ?: fallbackInstalledVersionCode

        if (archiveIdentity.packageName != expectedPackageName) {
            return ApkVerificationResult.Invalid(
                UpdateErrorKind.PACKAGE_MISMATCH,
                "The update package does not match ${AppBranding.APP_NAME}."
            )
        }

        if (archiveIdentity.versionName.isBlank()) {
            return ApkVerificationResult.Invalid(
                UpdateErrorKind.INVALID_APK,
                "The downloaded APK is missing version metadata."
            )
        }

        // Verify device Android version compatibility
        val archiveMinSdk = archiveIdentity.minSdkVersion
        if (archiveMinSdk != null && archiveMinSdk > deviceSdkInt) {
            return ApkVerificationResult.Invalid(
                UpdateErrorKind.INCOMPATIBLE_DEVICE,
                "This update requires Android API $archiveMinSdk or newer and is not compatible with this device."
            )
        }

        // Verify native CPU architecture compatibility when the APK includes native libraries
        val apkNativeAbis = ApkSignatureVerifier.extractNativeAbis(apkFile)
        if (apkNativeAbis.isNotEmpty() && supportedAbis.isNotEmpty()) {
            val normalizedDeviceAbis = supportedAbis.map { it.trim().lowercase(Locale.ROOT) }.toSet()
            val hasCompatibleAbi = apkNativeAbis.any { it.trim().lowercase(Locale.ROOT) in normalizedDeviceAbis }
            if (!hasCompatibleAbi) {
                return ApkVerificationResult.Invalid(
                    UpdateErrorKind.INCOMPATIBLE_DEVICE,
                    "This update is built for a different CPU architecture and is not compatible with this device."
                )
            }
        }

        // Verify strictly newer versionCode (distinguishing older vs same version)
        if (archiveIdentity.versionCode < installedVersionCode) {
            return ApkVerificationResult.Invalid(
                UpdateErrorKind.DOWNGRADE_REJECTED,
                "This update is older than the installed version."
            )
        }
        if (archiveIdentity.versionCode == installedVersionCode) {
            return ApkVerificationResult.Invalid(
                UpdateErrorKind.SAME_VERSION_INSTALLED,
                "This update is already installed on your device."
            )
        }

        // Verify APK signing certificate against the installed app and any configured release pin
        val archiveCerts = archiveIdentity.signingCertSha256Digests
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .toSet()

        if (archiveCerts.isEmpty()) {
            return ApkVerificationResult.Invalid(
                UpdateErrorKind.APK_UNSIGNED,
                "The APK is not signed."
            )
        }

        val installedCerts = installedIdentity?.signingCertSha256Digests
            .orEmpty()
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .toSet()

        val installedIsDebuggable = installedIdentity?.isDebuggable
        val archiveIsDebuggable = archiveIdentity.isDebuggable

        // Optional build-time trusted release certificate fingerprint pin (never supplied by the APK)
        val normalizedTrustedPin = normalizeCertFingerprint(trustedReleaseCertSha256)
        val pinEnforced = normalizedTrustedPin != null && installedIsDebuggable != true
        if (pinEnforced) {
            if (normalizedTrustedPin !in archiveCerts) {
                if (installedIsDebuggable == false && archiveIsDebuggable == true) {
                    return ApkVerificationResult.Invalid(
                        UpdateErrorKind.DEBUG_RELEASE_MISMATCH,
                        "This device is running a release build of ${AppBranding.APP_NAME}, while the downloaded APK is a debug build signed with a different certificate. Debug builds cannot replace an official release build."
                    )
                }
                return ApkVerificationResult.Invalid(
                    UpdateErrorKind.SIGNATURE_MISMATCH,
                    "This update is signed with a different certificate."
                )
            }
        }

        // Fail closed: if neither a trusted release cert pin nor installed signing certs could be verified,
        // refuse to trust the update rather than skipping certificate comparison.
        if (!pinEnforced && installedCerts.isEmpty()) {
            return ApkVerificationResult.Invalid(
                UpdateErrorKind.SIGNATURE_MISMATCH,
                "Unable to verify the update signing certificate against the installed app."
            )
        }

        if (installedCerts.isNotEmpty() && installedCerts.intersect(archiveCerts).isEmpty()) {
            if (installedIsDebuggable == true && archiveIsDebuggable == false) {
                return ApkVerificationResult.Invalid(
                    UpdateErrorKind.DEBUG_RELEASE_MISMATCH,
                    "This device is running a debug build of ${AppBranding.APP_NAME}, while the downloaded update is a release build signed with a different certificate. Android cannot update a debug build directly with a release APK. Your data has not been modified."
                )
            }
            if (installedIsDebuggable == false && archiveIsDebuggable == true) {
                return ApkVerificationResult.Invalid(
                    UpdateErrorKind.DEBUG_RELEASE_MISMATCH,
                    "This device is running a release build of ${AppBranding.APP_NAME}, while the downloaded APK is a debug build signed with a different certificate. Debug builds cannot replace an official release build."
                )
            }
            return ApkVerificationResult.Invalid(
                UpdateErrorKind.SIGNATURE_MISMATCH,
                "This update is signed with a different certificate."
            )
        }

        return ApkVerificationResult.Valid(
            VerifiedApkInfo(
                apkFile = apkFile,
                packageName = archiveIdentity.packageName,
                versionCode = archiveIdentity.versionCode,
                versionName = archiveIdentity.versionName,
                fileSizeBytes = actualSize,
                sha256Hex = actualSha256,
                checksumVerifiedAgainstTrustedSource = normalizedExpectedSha256 != null
            )
        )
    }

    private fun hasValidApkZipStructure(file: File): Boolean {
        return runCatching {
            // Check ZIP local file header magic (PK\x03\x04)
            FileInputStream(file).use { input ->
                val header = ByteArray(4)
                if (input.read(header) != 4) return false
                if (header[0] != 0x50.toByte() ||
                    header[1] != 0x4B.toByte() ||
                    header[2] != 0x03.toByte() ||
                    header[3] != 0x04.toByte()
                ) {
                    return false
                }
            }
            ZipFile(file).use { zip ->
                zip.getEntry("AndroidManifest.xml") != null
            }
        }.getOrDefault(false)
    }

    companion object {
        fun normalizeCertFingerprint(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            val cleaned = raw.trim().replace(":", "").replace(" ", "").lowercase(Locale.ROOT)
            return cleaned.takeIf { GitHubReleaseParser.isValidSha256Hex(it) }
        }

        fun computeFileSha256Hex(file: File): String? {
            return runCatching {
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(16 * 1024)
                FileInputStream(file).use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        digest.update(buffer, 0, read)
                    }
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            }.getOrNull()
        }
    }
}
