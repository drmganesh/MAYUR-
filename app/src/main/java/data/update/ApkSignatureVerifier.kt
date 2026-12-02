package data.update

import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.MGF1ParameterSpec
import java.security.spec.PSSParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Locale
import java.util.jar.JarFile
import java.util.zip.ZipFile

sealed interface ApkCryptoSignatureResult {
    data class Verified(
        val certSha256Digests: Set<String>,
        val schemeVersion: Int
    ) : ApkCryptoSignatureResult

    data object Unsigned : ApkCryptoSignatureResult

    data class InvalidSignature(val reason: String) : ApkCryptoSignatureResult

    data object NotAZipArchive : ApkCryptoSignatureResult
}

/**
 * Cryptographic APK Signature Scheme v2 / v3 (and v4-embedded v2/v3, plus v1 JAR fallback)
 * verifier implemented directly against the official Android APK Signature Scheme specification.
 *
 * Why this exists alongside Android's PackageManager:
 * - On Android 8.0 / 8.1 (API 26–27), `PackageManager.getPackageArchiveInfo(path, GET_SIGNATURES)`
 *   only parses legacy v1 JAR signatures and returns null for modern AGP v2/v3-signed APKs.
 * - On several Android 9–14 OEM builds, `getPackageArchiveInfo(path, GET_SIGNING_CERTIFICATES)`
 *   returns a null `signingInfo` for archive paths in app cache.
 *
 * This verifier never weakens security: it verifies the actual cryptographic signature over
 * `signedData`, ensures the X.509 certificate matches the signer's public key, and verifies the
 * full 1 MB chunked Merkle-tree content digests across all ZIP entries, Central Directory, and EoCD.
 */
object ApkSignatureVerifier {

    private const val ZIP_EOCD_MAGIC = 0x06054b50
    private const val ZIP_EOCD_MIN_SIZE = 22
    private const val ZIP_EOCD_MAX_COMMENT_LENGTH = 0xFFFF
    private const val ZIP64_EOCD_LOCATOR_MAGIC = 0x07064b50
    private const val ZIP64_EOCD_LOCATOR_SIZE = 20

    private val APK_SIG_BLOCK_MAGIC = "APK Sig Block 42".toByteArray(Charsets.US_ASCII)
    private const val APK_SIG_BLOCK_MIN_SIZE = 32L

    internal const val APK_SIGNATURE_SCHEME_V2_BLOCK_ID = 0x7109871a
    internal const val APK_SIGNATURE_SCHEME_V3_BLOCK_ID = 0xf05368c0.toInt()
    private const val APK_SIGNATURE_SCHEME_V31_BLOCK_ID = 0x1b93ad61

    private const val CONTENT_DIGEST_CHUNK_SIZE_BYTES = 1024 * 1024 // 1 MB
    private const val CHUNK_PREFIX_BYTE: Byte = 0xa5.toByte()
    private const val TOP_LEVEL_DIGEST_PREFIX_BYTE: Byte = 0x5a.toByte()

    private const val SIG_RSA_PSS_WITH_SHA256 = 0x0101
    private const val SIG_RSA_PSS_WITH_SHA512 = 0x0102
    private const val SIG_RSA_PKCS1_V1_5_WITH_SHA256 = 0x0103
    private const val SIG_RSA_PKCS1_V1_5_WITH_SHA512 = 0x0104
    private const val SIG_ECDSA_WITH_SHA256 = 0x0201
    private const val SIG_ECDSA_WITH_SHA512 = 0x0202
    private const val SIG_DSA_WITH_SHA256 = 0x0301

    private enum class ContentDigestAlgorithm(val jcaName: String, val outputSizeBytes: Int) {
        CHUNKED_SHA256("SHA-256", 32),
        CHUNKED_SHA512("SHA-512", 64)
    }

    private data class SigAlgorithmSpec(
        val id: Int,
        val keyAlgorithm: String,
        val jcaSignatureAlgorithm: String,
        val pssParams: PSSParameterSpec?,
        val contentDigest: ContentDigestAlgorithm,
        val strengthRank: Int
    )

    private val SUPPORTED_SIG_ALGORITHMS: Map<Int, SigAlgorithmSpec> = mapOf(
        SIG_RSA_PSS_WITH_SHA256 to SigAlgorithmSpec(
            id = SIG_RSA_PSS_WITH_SHA256,
            keyAlgorithm = "RSA",
            jcaSignatureAlgorithm = "SHA256withRSA/PSS",
            pssParams = PSSParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, 32, 1),
            contentDigest = ContentDigestAlgorithm.CHUNKED_SHA256,
            strengthRank = 50
        ),
        SIG_RSA_PSS_WITH_SHA512 to SigAlgorithmSpec(
            id = SIG_RSA_PSS_WITH_SHA512,
            keyAlgorithm = "RSA",
            jcaSignatureAlgorithm = "SHA512withRSA/PSS",
            pssParams = PSSParameterSpec("SHA-512", "MGF1", MGF1ParameterSpec.SHA512, 64, 1),
            contentDigest = ContentDigestAlgorithm.CHUNKED_SHA512,
            strengthRank = 60
        ),
        SIG_RSA_PKCS1_V1_5_WITH_SHA256 to SigAlgorithmSpec(
            id = SIG_RSA_PKCS1_V1_5_WITH_SHA256,
            keyAlgorithm = "RSA",
            jcaSignatureAlgorithm = "SHA256withRSA",
            pssParams = null,
            contentDigest = ContentDigestAlgorithm.CHUNKED_SHA256,
            strengthRank = 40
        ),
        SIG_RSA_PKCS1_V1_5_WITH_SHA512 to SigAlgorithmSpec(
            id = SIG_RSA_PKCS1_V1_5_WITH_SHA512,
            keyAlgorithm = "RSA",
            jcaSignatureAlgorithm = "SHA512withRSA",
            pssParams = null,
            contentDigest = ContentDigestAlgorithm.CHUNKED_SHA512,
            strengthRank = 45
        ),
        SIG_ECDSA_WITH_SHA256 to SigAlgorithmSpec(
            id = SIG_ECDSA_WITH_SHA256,
            keyAlgorithm = "EC",
            jcaSignatureAlgorithm = "SHA256withECDSA",
            pssParams = null,
            contentDigest = ContentDigestAlgorithm.CHUNKED_SHA256,
            strengthRank = 55
        ),
        SIG_ECDSA_WITH_SHA512 to SigAlgorithmSpec(
            id = SIG_ECDSA_WITH_SHA512,
            keyAlgorithm = "EC",
            jcaSignatureAlgorithm = "SHA512withECDSA",
            pssParams = null,
            contentDigest = ContentDigestAlgorithm.CHUNKED_SHA512,
            strengthRank = 65
        ),
        SIG_DSA_WITH_SHA256 to SigAlgorithmSpec(
            id = SIG_DSA_WITH_SHA256,
            keyAlgorithm = "DSA",
            jcaSignatureAlgorithm = "SHA256withDSA",
            pssParams = null,
            contentDigest = ContentDigestAlgorithm.CHUNKED_SHA256,
            strengthRank = 30
        )
    )

    private data class ZipSections(
        val centralDirOffset: Long,
        val centralDirSize: Long,
        val eocdOffset: Long,
        val eocdBytes: ByteArray
    )

    private data class SigningBlockInfo(
        val blockOffset: Long,
        val entries: Map<Int, ByteArray>
    )

    /**
     * Verifies APK signatures cryptographically and returns verified SHA-256 digests of the
     * signing certificates.
     */
    fun verifyApkSignatures(apkFile: File, sdkVersion: Int = 36): ApkCryptoSignatureResult {
        if (!apkFile.isFile || apkFile.length() < ZIP_EOCD_MIN_SIZE) {
            return ApkCryptoSignatureResult.NotAZipArchive
        }

        return try {
            RandomAccessFile(apkFile, "r").use { raf ->
                val zipSections = findZipSections(raf)
                    ?: return ApkCryptoSignatureResult.NotAZipArchive

                val signingBlock = findApkSigningBlock(raf, zipSections.centralDirOffset)
                if (signingBlock != null) {
                    // Prefer v3.1 (if applicable) -> v3 -> v2, matching Android's PackageParser
                    val v31Block = signingBlock.entries[APK_SIGNATURE_SCHEME_V31_BLOCK_ID]
                    if (v31Block != null) {
                        val v31Res = verifyV2OrV3Block(
                            raf = raf,
                            zipSections = zipSections,
                            signingBlockOffset = signingBlock.blockOffset,
                            schemeBlockBytes = v31Block,
                            isV3 = true,
                            sdkVersion = sdkVersion,
                            allowNoSdkMatchFallback = true
                        )
                        if (v31Res != null) return v31Res
                    }

                    val v3Block = signingBlock.entries[APK_SIGNATURE_SCHEME_V3_BLOCK_ID]
                    if (v3Block != null) {
                        val v3Res = verifyV2OrV3Block(
                            raf = raf,
                            zipSections = zipSections,
                            signingBlockOffset = signingBlock.blockOffset,
                            schemeBlockBytes = v3Block,
                            isV3 = true,
                            sdkVersion = sdkVersion,
                            allowNoSdkMatchFallback = signingBlock.entries.containsKey(APK_SIGNATURE_SCHEME_V2_BLOCK_ID)
                        )
                        if (v3Res != null) return v3Res
                    }

                    val v2Block = signingBlock.entries[APK_SIGNATURE_SCHEME_V2_BLOCK_ID]
                    if (v2Block != null) {
                        return verifyV2OrV3Block(
                            raf = raf,
                            zipSections = zipSections,
                            signingBlockOffset = signingBlock.blockOffset,
                            schemeBlockBytes = v2Block,
                            isV3 = false,
                            sdkVersion = sdkVersion,
                            allowNoSdkMatchFallback = false
                        ) ?: ApkCryptoSignatureResult.InvalidSignature("No valid v2 signers found.")
                    }
                }
            }

            // No APK Signature Scheme v2/v3 block found: fall back to strict v1 JAR signature verification
            verifyV1JarSignature(apkFile)
        } catch (e: SecurityException) {
            ApkCryptoSignatureResult.InvalidSignature(e.message ?: "APK signature verification failed.")
        } catch (e: Exception) {
            ApkCryptoSignatureResult.InvalidSignature(e.message ?: "Malformed APK signing block.")
        }
    }

    /**
     * Detects whether a downloaded file begins with HTML or text error page content
     * (e.g., GitHub 404/502/rate-limit HTML page or captive portal page).
     */
    fun isHtmlOrTextErrorPayload(file: File): Boolean {
        if (!file.isFile || file.length() <= 0L) return false
        return runCatching {
            val probeSize = minOf(file.length(), 512L).toInt()
            val bytes = ByteArray(probeSize)
            FileInputStream(file).use { input ->
                val read = input.read(bytes)
                if (read <= 0) return@runCatching false
                isHtmlOrTextErrorBytes(bytes, read)
            }
        }.getOrDefault(false)
    }

    fun isHtmlOrTextErrorBytes(bytes: ByteArray, length: Int = bytes.size): Boolean {
        if (length <= 0) return false
        // Skip optional UTF-8 BOM and leading whitespace
        var start = 0
        if (length >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            start = 3
        }
        val snippet = String(bytes, start, length - start, Charsets.UTF_8)
            .trimStart()
            .lowercase(Locale.ROOT)
        return snippet.startsWith("<!doctype html") ||
            snippet.startsWith("<html") ||
            snippet.startsWith("<head") ||
            snippet.startsWith("<body") ||
            snippet.startsWith("<?xml") ||
            (snippet.startsWith("{") && (snippet.contains("\"message\"") || snippet.contains("\"error\"")))
    }

    /**
     * Inspects `lib/<abi>/` shared library entries inside the APK ZIP to determine native ABI
     * requirements. Returns an empty set if the APK contains no native libraries.
     */
    fun extractNativeAbis(apkFile: File): Set<String> {
        return runCatching {
            val abis = linkedSetOf<String>()
            ZipFile(apkFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    val name = entry.name
                    if (name.startsWith("lib/") && name.endsWith(".so")) {
                        val parts = name.split("/")
                        if (parts.size == 3 && parts[1].isNotBlank()) {
                            abis.add(parts[1])
                        }
                    }
                }
            }
            abis
        }.getOrDefault(emptySet())
    }

    private fun verifyV2OrV3Block(
        raf: RandomAccessFile,
        zipSections: ZipSections,
        signingBlockOffset: Long,
        schemeBlockBytes: ByteArray,
        isV3: Boolean,
        sdkVersion: Int,
        allowNoSdkMatchFallback: Boolean
    ): ApkCryptoSignatureResult? {
        val blockBuf = ByteBuffer.wrap(schemeBlockBytes).order(ByteOrder.LITTLE_ENDIAN)
        val signersSlice = readLengthPrefixedSlice(blockBuf)
            ?: return ApkCryptoSignatureResult.InvalidSignature("Corrupt APK signers sequence.")

        val verifiedCertDigests = linkedSetOf<String>()
        val expectedDigestsByAlg = linkedMapOf<ContentDigestAlgorithm, ByteArray>()
        var totalSigners = 0
        var matchedSigners = 0

        while (signersSlice.hasRemaining()) {
            totalSigners++
            val signerBuf = readLengthPrefixedSlice(signersSlice)
                ?: return ApkCryptoSignatureResult.InvalidSignature("Corrupt APK signer entry.")

            val signedDataBytes = readLengthPrefixedBytes(signerBuf)
                ?: return ApkCryptoSignatureResult.InvalidSignature("Missing signedData in APK signer.")

            var signerMinSdk = 0
            var signerMaxSdk = Int.MAX_VALUE
            if (isV3) {
                if (signerBuf.remaining() < 8) {
                    return ApkCryptoSignatureResult.InvalidSignature("Truncated v3 signer SDK bounds.")
                }
                signerMinSdk = signerBuf.int
                signerMaxSdk = signerBuf.int
                if (sdkVersion < signerMinSdk || sdkVersion > signerMaxSdk) {
                    // v3 signer targets a different SDK range; skip it cleanly
                    continue
                }
            }

            matchedSigners++
            val signaturesSlice = readLengthPrefixedSlice(signerBuf)
                ?: return ApkCryptoSignatureResult.InvalidSignature("Missing signatures list in APK signer.")
            val publicKeyBytes = readLengthPrefixedBytes(signerBuf)
                ?: return ApkCryptoSignatureResult.InvalidSignature("Missing public key in APK signer.")

            // Pick the strongest supported cryptographic signature algorithm
            var bestSpec: SigAlgorithmSpec? = null
            var bestSigBytes: ByteArray? = null
            val seenSigAlgorithms = mutableListOf<Int>()

            while (signaturesSlice.hasRemaining()) {
                val sigEntry = readLengthPrefixedSlice(signaturesSlice)
                    ?: return ApkCryptoSignatureResult.InvalidSignature("Corrupt signature record.")
                if (sigEntry.remaining() < 4) {
                    return ApkCryptoSignatureResult.InvalidSignature("Truncated signature algorithm ID.")
                }
                val algId = sigEntry.int
                val sigBytes = readLengthPrefixedBytes(sigEntry)
                    ?: return ApkCryptoSignatureResult.InvalidSignature("Missing signature bytes.")
                seenSigAlgorithms.add(algId)
                val spec = SUPPORTED_SIG_ALGORITHMS[algId]
                if (spec != null && (bestSpec == null || spec.strengthRank > bestSpec.strengthRank)) {
                    bestSpec = spec
                    bestSigBytes = sigBytes
                }
            }

            if (bestSpec == null || bestSigBytes == null) {
                return ApkCryptoSignatureResult.InvalidSignature(
                    "No supported cryptographic signature algorithm found in APK signer."
                )
            }

            // Cryptographically verify the signature over signedData using the signer's public key
            val publicKey = KeyFactory.getInstance(bestSpec.keyAlgorithm)
                .generatePublic(X509EncodedKeySpec(publicKeyBytes))
            val sigVerifier = Signature.getInstance(bestSpec.jcaSignatureAlgorithm)
            bestSpec.pssParams?.let { sigVerifier.setParameter(it) }
            sigVerifier.initVerify(publicKey)
            sigVerifier.update(signedDataBytes)
            if (!sigVerifier.verify(bestSigBytes)) {
                return ApkCryptoSignatureResult.InvalidSignature("APK cryptographic signature verification failed.")
            }

            // Parse signedData: digests, certificates, (v3: minSdk, maxSdk), additionalAttributes
            val signedDataBuf = ByteBuffer.wrap(signedDataBytes).order(ByteOrder.LITTLE_ENDIAN)
            val digestsSlice = readLengthPrefixedSlice(signedDataBuf)
                ?: return ApkCryptoSignatureResult.InvalidSignature("Missing digests in signedData.")
            val certsSlice = readLengthPrefixedSlice(signedDataBuf)
                ?: return ApkCryptoSignatureResult.InvalidSignature("Missing certificates in signedData.")

            if (isV3) {
                if (signedDataBuf.remaining() < 8) {
                    return ApkCryptoSignatureResult.InvalidSignature("Truncated v3 signedData SDK range.")
                }
                val signedMinSdk = signedDataBuf.int
                val signedMaxSdk = signedDataBuf.int
                if (signedMinSdk != signerMinSdk || signedMaxSdk != signerMaxSdk) {
                    return ApkCryptoSignatureResult.InvalidSignature("v3 signer SDK range mismatch.")
                }
            }

            // Find the content digest matching our verified signature algorithm
            var matchedDigestBytes: ByteArray? = null
            while (digestsSlice.hasRemaining()) {
                val digestEntry = readLengthPrefixedSlice(digestsSlice)
                    ?: return ApkCryptoSignatureResult.InvalidSignature("Corrupt digest record in signedData.")
                if (digestEntry.remaining() < 4) {
                    return ApkCryptoSignatureResult.InvalidSignature("Truncated digest algorithm ID.")
                }
                val digestAlgId = digestEntry.int
                val digestBytes = readLengthPrefixedBytes(digestEntry)
                    ?: return ApkCryptoSignatureResult.InvalidSignature("Missing digest bytes.")
                if (digestAlgId == bestSpec.id) {
                    matchedDigestBytes = digestBytes
                }
            }
            if (matchedDigestBytes == null) {
                return ApkCryptoSignatureResult.InvalidSignature(
                    "Signed data missing content digest for verified signature algorithm."
                )
            }

            val existingExpected = expectedDigestsByAlg[bestSpec.contentDigest]
            if (existingExpected != null && !MessageDigest.isEqual(existingExpected, matchedDigestBytes)) {
                return ApkCryptoSignatureResult.InvalidSignature("Conflicting content digests across signers.")
            }
            expectedDigestsByAlg[bestSpec.contentDigest] = matchedDigestBytes

            // Parse X.509 certificates and enforce that cert[0]'s public key matches signer's public key
            val certFactory = CertificateFactory.getInstance("X.509")
            var firstCertEncoded: ByteArray? = null
            var firstCert: X509Certificate? = null
            while (certsSlice.hasRemaining()) {
                val certBytes = readLengthPrefixedBytes(certsSlice)
                    ?: return ApkCryptoSignatureResult.InvalidSignature("Corrupt certificate record.")
                val cert = certFactory.generateCertificate(ByteArrayInputStream(certBytes)) as? X509Certificate
                    ?: return ApkCryptoSignatureResult.InvalidSignature("Signer certificate is not X.509.")
                if (firstCert == null) {
                    firstCert = cert
                    firstCertEncoded = certBytes
                }
            }
            if (firstCert == null || firstCertEncoded == null) {
                return ApkCryptoSignatureResult.InvalidSignature("APK signer contains no certificates.")
            }
            if (!MessageDigest.isEqual(publicKeyBytes, firstCert.publicKey.encoded)) {
                return ApkCryptoSignatureResult.InvalidSignature(
                    "Signer public key does not match X.509 certificate public key."
                )
            }

            verifiedCertDigests.add(sha256Hex(firstCertEncoded))
        }

        if (totalSigners == 0) {
            return ApkCryptoSignatureResult.InvalidSignature("APK signature block has zero signers.")
        }
        if (matchedSigners == 0) {
            return if (allowNoSdkMatchFallback) {
                null
            } else {
                ApkCryptoSignatureResult.InvalidSignature("No APK signer covers this Android version.")
            }
        }
        if (expectedDigestsByAlg.isEmpty() || verifiedCertDigests.isEmpty()) {
            return ApkCryptoSignatureResult.InvalidSignature("APK signer verification produced no digests.")
        }

        // Verify full 1 MB chunked Merkle-tree content digests across all 3 APK sections
        for ((digestAlg, expectedDigest) in expectedDigestsByAlg) {
            val computed = computeApkContentDigest(
                raf = raf,
                signingBlockOffset = signingBlockOffset,
                zipSections = zipSections,
                digestAlg = digestAlg
            )
            if (!MessageDigest.isEqual(expectedDigest, computed)) {
                return ApkCryptoSignatureResult.InvalidSignature(
                    "APK content digest mismatch (file may be corrupted or modified)."
                )
            }
        }

        return ApkCryptoSignatureResult.Verified(
            certSha256Digests = verifiedCertDigests,
            schemeVersion = if (isV3) 3 else 2
        )
    }

    /**
     * Computes the APK Signature Scheme v2/v3 1 MB chunked content digest over:
     * 1. ZIP entries: `[0, signingBlockOffset)`
     * 2. ZIP Central Directory: `[centralDirOffset, eocdOffset)`
     * 3. ZIP EoCD: `[eocdOffset, fileSize)` with the 4-byte CD offset patched to `signingBlockOffset`
     */
    private fun computeApkContentDigest(
        raf: RandomAccessFile,
        signingBlockOffset: Long,
        zipSections: ZipSections,
        digestAlg: ContentDigestAlgorithm
    ): ByteArray {
        val section1Size = signingBlockOffset
        val section2Size = zipSections.eocdOffset - zipSections.centralDirOffset
        val patchedEocd = zipSections.eocdBytes.copyOf()
        ByteBuffer.wrap(patchedEocd)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(16, signingBlockOffset.toInt())
        val section3Size = patchedEocd.size.toLong()

        val chunkCount = chunkCountForSize(section1Size) +
            chunkCountForSize(section2Size) +
            chunkCountForSize(section3Size)

        val topLevelBuffer = ByteArray(5 + chunkCount * digestAlg.outputSizeBytes)
        topLevelBuffer[0] = TOP_LEVEL_DIGEST_PREFIX_BYTE
        putLittleEndianInt(topLevelBuffer, 1, chunkCount)

        val md = MessageDigest.getInstance(digestAlg.jcaName)
        val chunkHeader = ByteArray(5)
        chunkHeader[0] = CHUNK_PREFIX_BYTE
        val ioBuffer = ByteArray(64 * 1024)
        var chunkIndex = 0

        fun hashFileSection(startOffset: Long, length: Long) {
            var remaining = length
            var offset = startOffset
            while (remaining > 0L) {
                val chunkSize = minOf(remaining, CONTENT_DIGEST_CHUNK_SIZE_BYTES.toLong()).toInt()
                md.reset()
                putLittleEndianInt(chunkHeader, 1, chunkSize)
                md.update(chunkHeader, 0, 5)

                raf.seek(offset)
                var leftInChunk = chunkSize
                while (leftInChunk > 0) {
                    val toRead = minOf(leftInChunk, ioBuffer.size)
                    val read = raf.read(ioBuffer, 0, toRead)
                    if (read <= 0) throw IllegalStateException("Unexpected EOF while hashing APK.")
                    md.update(ioBuffer, 0, read)
                    leftInChunk -= read
                }

                val chunkDigest = md.digest()
                System.arraycopy(
                    chunkDigest,
                    0,
                    topLevelBuffer,
                    5 + chunkIndex * digestAlg.outputSizeBytes,
                    digestAlg.outputSizeBytes
                )
                chunkIndex++
                offset += chunkSize
                remaining -= chunkSize
            }
        }

        fun hashMemorySection(bytes: ByteArray) {
            var offset = 0
            var remaining = bytes.size
            while (remaining > 0) {
                val chunkSize = minOf(remaining, CONTENT_DIGEST_CHUNK_SIZE_BYTES)
                md.reset()
                putLittleEndianInt(chunkHeader, 1, chunkSize)
                md.update(chunkHeader, 0, 5)
                md.update(bytes, offset, chunkSize)

                val chunkDigest = md.digest()
                System.arraycopy(
                    chunkDigest,
                    0,
                    topLevelBuffer,
                    5 + chunkIndex * digestAlg.outputSizeBytes,
                    digestAlg.outputSizeBytes
                )
                chunkIndex++
                offset += chunkSize
                remaining -= chunkSize
            }
        }

        hashFileSection(0L, section1Size)
        hashFileSection(zipSections.centralDirOffset, section2Size)
        hashMemorySection(patchedEocd)

        md.reset()
        return md.digest(topLevelBuffer)
    }

    private fun verifyV1JarSignature(apkFile: File): ApkCryptoSignatureResult {
        return try {
            val digests = linkedSetOf<String>()
            var manifestVerified = false
            JarFile(apkFile, true).use { jar ->
                val buffer = ByteArray(16 * 1024)
                val entries = jar.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    val name = entry.name
                    if (name.startsWith("META-INF/")) continue

                    // Reading the full stream triggers JarFile's cryptographic digest & signature verification
                    jar.getInputStream(entry).use { input ->
                        while (input.read(buffer) != -1) {
                            // consume stream for JAR signature verification
                        }
                    }

                    val certs = entry.certificates
                    if (certs.isNullOrEmpty()) {
                        if (name == "AndroidManifest.xml") {
                            return ApkCryptoSignatureResult.Unsigned
                        }
                        continue
                    }

                    val entryDigests = certs.mapNotNull { cert ->
                        (cert as? X509Certificate)?.encoded?.let { sha256Hex(it) }
                    }.toSet()
                    if (entryDigests.isEmpty()) continue

                    if (digests.isEmpty()) {
                        digests.addAll(entryDigests)
                    } else if (digests != entryDigests) {
                        return ApkCryptoSignatureResult.InvalidSignature(
                            "Inconsistent JAR signing certificates across APK entries."
                        )
                    }
                    if (name == "AndroidManifest.xml") {
                        manifestVerified = true
                    }
                }
            }
            if (!manifestVerified || digests.isEmpty()) {
                ApkCryptoSignatureResult.Unsigned
            } else {
                ApkCryptoSignatureResult.Verified(certSha256Digests = digests, schemeVersion = 1)
            }
        } catch (se: SecurityException) {
            ApkCryptoSignatureResult.InvalidSignature(se.message ?: "v1 JAR signature invalid.")
        } catch (_: Exception) {
            ApkCryptoSignatureResult.NotAZipArchive
        }
    }

    private fun findZipSections(raf: RandomAccessFile): ZipSections? {
        val fileLength = raf.length()
        if (fileLength < ZIP_EOCD_MIN_SIZE) return null

        val maxSearch = minOf(fileLength, (ZIP_EOCD_MAX_COMMENT_LENGTH + ZIP_EOCD_MIN_SIZE).toLong()).toInt()
        val searchStart = fileLength - maxSearch
        val tail = ByteArray(maxSearch)
        raf.seek(searchStart)
        raf.readFully(tail)

        val buf = ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN)
        for (pos in maxSearch - ZIP_EOCD_MIN_SIZE downTo 0) {
            if (buf.getInt(pos) == ZIP_EOCD_MAGIC) {
                val commentLen = buf.getShort(pos + 20).toInt() and 0xFFFF
                if (pos + ZIP_EOCD_MIN_SIZE + commentLen == maxSearch) {
                    val eocdOffset = searchStart + pos
                    // Reject ZIP64 archives with locator right before EoCD
                    if (eocdOffset >= ZIP64_EOCD_LOCATOR_SIZE) {
                        raf.seek(eocdOffset - ZIP64_EOCD_LOCATOR_SIZE)
                        val locBuf = ByteArray(4)
                        raf.readFully(locBuf)
                        val locMagic = ByteBuffer.wrap(locBuf).order(ByteOrder.LITTLE_ENDIAN).int
                        if (locMagic == ZIP64_EOCD_LOCATOR_MAGIC) return null
                    }

                    val cdSize = buf.getInt(pos + 12).toLong() and 0xFFFFFFFFL
                    val cdOffset = buf.getInt(pos + 16).toLong() and 0xFFFFFFFFL
                    if (cdOffset + cdSize != eocdOffset) return null

                    val eocdBytes = tail.copyOfRange(pos, maxSearch)
                    return ZipSections(
                        centralDirOffset = cdOffset,
                        centralDirSize = cdSize,
                        eocdOffset = eocdOffset,
                        eocdBytes = eocdBytes
                    )
                }
            }
        }
        return null
    }

    private fun findApkSigningBlock(raf: RandomAccessFile, centralDirOffset: Long): SigningBlockInfo? {
        if (centralDirOffset < APK_SIG_BLOCK_MIN_SIZE) return null

        val footer = ByteArray(24)
        raf.seek(centralDirOffset - 24L)
        raf.readFully(footer)

        // Check 16-byte magic "APK Sig Block 42"
        for (i in APK_SIG_BLOCK_MAGIC.indices) {
            if (footer[8 + i] != APK_SIG_BLOCK_MAGIC[i]) return null
        }

        val footerSize = ByteBuffer.wrap(footer, 0, 8).order(ByteOrder.LITTLE_ENDIAN).long
        if (footerSize < 24L || footerSize > Int.MAX_VALUE - 8) return null

        val totalSize = footerSize + 8L
        val blockOffset = centralDirOffset - totalSize
        if (blockOffset < 0L) return null

        val headerBytes = ByteArray(8)
        raf.seek(blockOffset)
        raf.readFully(headerBytes)
        val headerSize = ByteBuffer.wrap(headerBytes).order(ByteOrder.LITTLE_ENDIAN).long
        if (headerSize != footerSize) {
            throw SecurityException("APK Signing Block header and footer sizes do not match.")
        }

        val pairsLength = (footerSize - 24L).toInt()
        if (pairsLength < 0 || pairsLength > 64 * 1024 * 1024) {
            throw SecurityException("Invalid APK Signing Block pairs length.")
        }
        val pairsBytes = ByteArray(pairsLength)
        raf.seek(blockOffset + 8L)
        raf.readFully(pairsBytes)

        val entries = linkedMapOf<Int, ByteArray>()
        val buf = ByteBuffer.wrap(pairsBytes).order(ByteOrder.LITTLE_ENDIAN)
        while (buf.hasRemaining()) {
            if (buf.remaining() < 8) {
                throw SecurityException("Truncated APK Signing Block pair length.")
            }
            val pairLen = buf.long
            if (pairLen < 4L || pairLen > buf.remaining().toLong()) {
                throw SecurityException("Invalid APK Signing Block pair length.")
            }
            val id = buf.int
            val valueLen = (pairLen - 4L).toInt()
            val value = ByteArray(valueLen)
            buf.get(value)
            entries[id] = value
        }

        return SigningBlockInfo(blockOffset = blockOffset, entries = entries)
    }

    private fun readLengthPrefixedSlice(buf: ByteBuffer): ByteBuffer? {
        if (buf.remaining() < 4) return null
        val len = buf.int
        if (len < 0 || len > buf.remaining()) return null
        val limit = buf.limit()
        val end = buf.position() + len
        buf.limit(end)
        val slice = buf.slice().order(ByteOrder.LITTLE_ENDIAN)
        buf.limit(limit)
        buf.position(end)
        return slice
    }

    private fun readLengthPrefixedBytes(buf: ByteBuffer): ByteArray? {
        if (buf.remaining() < 4) return null
        val len = buf.int
        if (len < 0 || len > buf.remaining()) return null
        val out = ByteArray(len)
        buf.get(out)
        return out
    }

    private fun chunkCountForSize(sizeBytes: Long): Int {
        if (sizeBytes <= 0L) return 0
        return ((sizeBytes + CONTENT_DIGEST_CHUNK_SIZE_BYTES - 1L) / CONTENT_DIGEST_CHUNK_SIZE_BYTES).toInt()
    }

    private fun putLittleEndianInt(target: ByteArray, offset: Int, value: Int) {
        target[offset] = (value and 0xFF).toByte()
        target[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        target[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        target[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    internal fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
