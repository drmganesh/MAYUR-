package com.example.mayureq.data

import com.example.mayureq.model.CompressorConfig
import com.example.mayureq.model.GraphicEqConfig
import com.example.mayureq.model.LimiterConfig
import com.example.mayureq.model.MayurEqBounds
import com.example.mayureq.model.MayurEqConfig
import com.example.mayureq.model.MayurEqMode
import com.example.mayureq.model.MayurEqPreset
import com.example.mayureq.model.MayurEqPresetSource
import com.example.mayureq.model.MayurFilterType
import com.example.mayureq.model.ParametricBand
import com.example.mayureq.model.PreampConfig
import com.example.mayureq.model.StereoBalanceConfig
import com.example.mayureq.model.ToneControlConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow

enum class PresetExportFormat(val label: String, val extension: String, val mimeType: String) {
    MAYUR_JSON("MAYUR JSON (Full)", "json", "application/json"),
    POWERAMP_JSON("Poweramp JSON (Compatible)", "json", "application/json"),
    ZIP_MAYUR("ZIP Archive (MAYUR)", "zip", "application/zip"),
    ZIP_POWERAMP("ZIP Archive (Poweramp)", "zip", "application/zip")
}

enum class DuplicateImportPolicy(val label: String) {
    RENAME_COPY("Keep Both (Rename)"),
    SKIP("Skip Duplicates"),
    REPLACE("Replace Existing")
}

data class PresetFileFailure(
    val sourceName: String,
    val reason: String
)

data class PresetParseBatchResult(
    val presets: List<MayurEqPreset>,
    val failures: List<PresetFileFailure>
)

data class PresetImportSummary(
    val totalFilesScanned: Int,
    val importedCount: Int,
    val renamedCount: Int,
    val replacedCount: Int,
    val skippedDuplicatesCount: Int,
    val failedCount: Int,
    val warnings: List<String>,
    val failures: List<PresetFileFailure>
)

data class PresetExportResult(
    val content: String,
    val exportedCount: Int,
    val warnings: List<String>
)

/**
 * Safe, validated preset parser and exporter supporting:
 * - Versioned MAYUR Equalizer JSON ("mayur_eq_bundle" / "mayur_eq_preset" v1)
 * - Publicly documented Poweramp Equalizer JSON (single object, array, or wrapped presets list)
 * - Equalizer APO parametric and GraphicEq text files (.txt)
 * - ZIP archives containing collections of supported preset files (with zip-slip & size guards)
 *
 * Never executes imported content and never claims undocumented proprietary compatibility.
 */
object MayurPresetCodec {

    const val FORMAT_BUNDLE = "mayur_eq_bundle"
    const val FORMAT_SINGLE = "mayur_eq_preset"
    const val FORMAT_VERSION = 1

    const val MAX_SINGLE_FILE_BYTES = 1 * 1024 * 1024       // 1 MB
    const val MAX_ZIP_FILE_BYTES = 10 * 1024 * 1024         // 10 MB
    const val MAX_ZIP_TOTAL_UNCOMPRESSED = 20 * 1024 * 1024 // 20 MB
    const val MAX_ZIP_ENTRIES = 500
    const val MAX_PRESET_NAME_LENGTH = 48

    private val ALLOWED_EXTENSIONS = setOf("json", "txt", "zip")

    private val APO_FILTER_REGEX = Regex(
        pattern = """^\s*Filter\s+\d*\s*:?\s*(ON|OFF)\s+(PK|PEQ|LS|LSC|LSQ|HS|HSC|HSQ|LP|LPQ|HP|HPQ|BP|NO|NOTCH)\s+Fc\s+([0-9]+(?:\.[0-9]+)?)\s*Hz(?:\s+Gain\s+([+-]?[0-9]+(?:\.[0-9]+)?)\s*dB)?(?:\s+Q\s+([0-9]+(?:\.[0-9]+)?))?""",
        option = RegexOption.IGNORE_CASE
    )
    private val APO_PREAMP_REGEX = Regex(
        pattern = """^\s*Preamp\s*:\s*([+-]?[0-9]+(?:\.[0-9]+)?)\s*dB""",
        option = RegexOption.IGNORE_CASE
    )
    private val GRAPHIC_EQ_LINE_REGEX = Regex(
        pattern = """^\s*GraphicEq\s*:\s*(.+)$""",
        option = RegexOption.IGNORE_CASE
    )

    fun sanitizePresetName(raw: String?, fallback: String = "Imported Preset"): String {
        val cleaned = raw.orEmpty()
            .replace(Regex("""[\r\n\t\u0000-\u001F]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(MAX_PRESET_NAME_LENGTH)
        return cleaned.ifBlank { fallback.take(MAX_PRESET_NAME_LENGTH) }
    }

    fun sanitizeFileName(name: String, extension: String): String {
        val stem = name.trim()
            .replace(Regex("""[^a-zA-Z0-9._\- ]"""), "_")
            .replace(Regex("""\s+"""), "_")
            .replace(Regex("""_+"""), "_")
            .trim('_', '.', '-')
            .take(40)
            .ifBlank { "mayur_preset" }
        return "$stem.$extension"
    }

    fun isSafeZipEntryName(entryName: String): Boolean {
        if (entryName.isBlank() || entryName.contains('\u0000')) return false
        if (entryName.startsWith("/") || entryName.startsWith("\\")) return false
        if (entryName.contains("\\")) return false
        if (Regex("""^[a-zA-Z]:""").containsMatchIn(entryName)) return false
        val segments = entryName.split("/")
        return segments.none { it == ".." }
    }

    private fun extensionOf(fileName: String): String {
        return fileName.substringAfterLast('.', "").lowercase(Locale.US)
    }

    private fun stemOf(fileName: String): String {
        val base = fileName.substringAfterLast('/').substringAfterLast('\\')
        return base.substringBeforeLast('.').ifBlank { base }
    }

    // ---------------------------------------------------------------------------------------------
    // IMPORT / PARSING
    // ---------------------------------------------------------------------------------------------

    fun parseFileBytes(fileName: String, bytes: ByteArray): PresetParseBatchResult {
        val ext = extensionOf(fileName)
        if (ext == "poweramp-settings") {
            return PresetParseBatchResult(
                presets = emptyList(),
                failures = listOf(
                    PresetFileFailure(
                        fileName,
                        "Binary .poweramp-settings backups are not supported. Export individual presets as .json from Poweramp Equalizer."
                    )
                )
            )
        }
        if (ext.isNotEmpty() && ext !in ALLOWED_EXTENSIONS) {
            return PresetParseBatchResult(
                presets = emptyList(),
                failures = listOf(PresetFileFailure(fileName, "Unsupported file type '.$ext'. Use .json, .txt, or .zip."))
            )
        }
        if (ext == "zip") {
            if (bytes.size > MAX_ZIP_FILE_BYTES) {
                return PresetParseBatchResult(
                    presets = emptyList(),
                    failures = listOf(PresetFileFailure(fileName, "ZIP archive exceeds 10 MB limit."))
                )
            }
            return parseZipStream(fileName, bytes.inputStream())
        }
        if (bytes.size > MAX_SINGLE_FILE_BYTES) {
            return PresetParseBatchResult(
                presets = emptyList(),
                failures = listOf(PresetFileFailure(fileName, "File exceeds 1 MB safety limit."))
            )
        }
        if (bytes.isEmpty()) {
            return PresetParseBatchResult(
                presets = emptyList(),
                failures = listOf(PresetFileFailure(fileName, "File is empty."))
            )
        }
        val text = bytes.toString(StandardCharsets.UTF_8)
        if (text.contains('\u0000')) {
            return PresetParseBatchResult(
                presets = emptyList(),
                failures = listOf(PresetFileFailure(fileName, "File appears to be binary or corrupted."))
            )
        }
        return parseText(fileName, text)
    }

    fun parseZipStream(archiveName: String, inputStream: InputStream): PresetParseBatchResult {
        val presets = mutableListOf<MayurEqPreset>()
        val failures = mutableListOf<PresetFileFailure>()
        var entryCount = 0
        var totalBytesRead = 0L

        return runCatching {
            ZipInputStream(inputStream).use { zis ->
                while (true) {
                    val entry: ZipEntry = zis.nextEntry ?: break
                    val entryName = entry.name.orEmpty()
                    if (!isSafeZipEntryName(entryName)) {
                        failures.add(PresetFileFailure("$archiveName/$entryName", "Blocked unsafe path traversal entry."))
                        zis.closeEntry()
                        continue
                    }
                    if (entry.isDirectory || entryName.startsWith("__MACOSX/") || entryName.substringAfterLast('/').startsWith(".")) {
                        zis.closeEntry()
                        continue
                    }
                    entryCount++
                    if (entryCount > MAX_ZIP_ENTRIES) {
                        failures.add(PresetFileFailure(archiveName, "ZIP archive exceeds $MAX_ZIP_ENTRIES entries limit."))
                        break
                    }
                    val ext = extensionOf(entryName)
                    if (ext == "zip") {
                        failures.add(PresetFileFailure("$archiveName/$entryName", "Nested ZIP archives are skipped for safety."))
                        zis.closeEntry()
                        continue
                    }
                    if (ext !in setOf("json", "txt")) {
                        // Skip non-preset files quietly if manifest? Report unexpected files except manifest.json (which is valid json anyway)
                        failures.add(PresetFileFailure("$archiveName/$entryName", "Skipped unsupported file type '.$ext'."))
                        zis.closeEntry()
                        continue
                    }
                    val buffer = ByteArray(8192)
                    val out = ByteArrayOutputStream()
                    var entryBytes = 0L
                    var tooLarge = false
                    while (true) {
                        val read = zis.read(buffer)
                        if (read <= 0) break
                        entryBytes += read
                        totalBytesRead += read
                        if (entryBytes > MAX_SINGLE_FILE_BYTES || totalBytesRead > MAX_ZIP_TOTAL_UNCOMPRESSED) {
                            tooLarge = true
                            break
                        }
                        out.write(buffer, 0, read)
                    }
                    zis.closeEntry()
                    if (tooLarge) {
                        failures.add(PresetFileFailure("$archiveName/$entryName", "Entry exceeded uncompressed safety limit."))
                        continue
                    }
                    val shortName = entryName.substringAfterLast('/')
                    if (shortName.equals("manifest.json", ignoreCase = true)) {
                        continue
                    }
                    val sub = parseFileBytes(shortName, out.toByteArray())
                    presets.addAll(sub.presets)
                    sub.failures.forEach { f ->
                        failures.add(PresetFileFailure("$archiveName/$entryName", f.reason))
                    }
                }
            }
            if (presets.isEmpty() && failures.isEmpty()) {
                failures.add(PresetFileFailure(archiveName, "No preset files (.json or .txt) found in archive."))
            }
            PresetParseBatchResult(presets, failures)
        }.getOrElse { err ->
            PresetParseBatchResult(
                presets = presets,
                failures = failures + PresetFileFailure(archiveName, "Corrupted ZIP archive: ${err.message ?: "invalid format"}")
            )
        }
    }

    fun parseText(fileName: String, rawText: String): PresetParseBatchResult {
        val text = rawText.removePrefix("\uFEFF").trim()
        if (text.isEmpty()) {
            return PresetParseBatchResult(emptyList(), listOf(PresetFileFailure(fileName, "File contains no preset data.")))
        }
        val ext = extensionOf(fileName)
        return when {
            text.startsWith("{") || text.startsWith("[") || ext == "json" -> parseJson(fileName, text)
            else -> parseApoText(fileName, text)
        }
    }

    private fun parseJson(fileName: String, text: String): PresetParseBatchResult {
        val fallbackName = sanitizePresetName(stemOf(fileName), "Imported Preset")
        val presets = mutableListOf<MayurEqPreset>()
        val failures = mutableListOf<PresetFileFailure>()

        return runCatching {
            val trimmed = text.trim()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                if (arr.length() == 0) {
                    return PresetParseBatchResult(emptyList(), listOf(PresetFileFailure(fileName, "Preset array is empty.")))
                }
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i)
                    if (obj == null) {
                        failures.add(PresetFileFailure("$fileName[$i]", "Expected a preset JSON object."))
                        continue
                    }
                    parseSingleJsonObject("$fileName[$i]", obj, "$fallbackName ${i + 1}", presets, failures)
                }
            } else {
                val obj = JSONObject(trimmed)
                val format = obj.optString("format", "")
                when {
                    format == FORMAT_BUNDLE && obj.has("presets") -> {
                        val arr = obj.optJSONArray("presets")
                            ?: return PresetParseBatchResult(emptyList(), listOf(PresetFileFailure(fileName, "Missing 'presets' array in bundle.")))
                        for (i in 0 until arr.length()) {
                            val item = arr.optJSONObject(i)
                            if (item == null) {
                                failures.add(PresetFileFailure("$fileName[$i]", "Invalid preset entry in MAYUR bundle."))
                                continue
                            }
                            parseMayurPresetObject("$fileName[$i]", item, "$fallbackName ${i + 1}", presets, failures)
                        }
                    }
                    format == FORMAT_SINGLE -> {
                        parseMayurPresetObject(fileName, obj, fallbackName, presets, failures)
                    }
                    obj.has("presets") && obj.optJSONArray("presets") != null -> {
                        val arr = obj.getJSONArray("presets")
                        for (i in 0 until arr.length()) {
                            val item = arr.optJSONObject(i)
                            if (item == null) {
                                failures.add(PresetFileFailure("$fileName[$i]", "Invalid preset entry in 'presets' array."))
                                continue
                            }
                            parseSingleJsonObject("$fileName[$i]", item, "$fallbackName ${i + 1}", presets, failures)
                        }
                    }
                    else -> {
                        parseSingleJsonObject(fileName, obj, fallbackName, presets, failures)
                    }
                }
            }
            if (presets.isEmpty() && failures.isEmpty()) {
                failures.add(PresetFileFailure(fileName, "No valid presets found in JSON file."))
            }
            PresetParseBatchResult(presets, failures)
        }.getOrElse { err ->
            PresetParseBatchResult(
                presets = emptyList(),
                failures = listOf(PresetFileFailure(fileName, "Malformed JSON: ${err.message ?: "parse error"}"))
            )
        }
    }

    private fun parseSingleJsonObject(
        sourceName: String,
        obj: JSONObject,
        fallbackName: String,
        outPresets: MutableList<MayurEqPreset>,
        outFailures: MutableList<PresetFileFailure>
    ) {
        if (obj.optString("format") == FORMAT_SINGLE || (obj.has("config") && obj.optJSONObject("config")?.has("graphic") == true)) {
            parseMayurPresetObject(sourceName, obj, fallbackName, outPresets, outFailures)
        } else {
            parsePowerampPresetObject(sourceName, obj, fallbackName, outPresets, outFailures)
        }
    }

    private fun parseMayurPresetObject(
        sourceName: String,
        obj: JSONObject,
        fallbackName: String,
        outPresets: MutableList<MayurEqPreset>,
        outFailures: MutableList<PresetFileFailure>
    ) {
        val version = obj.optInt("version", FORMAT_VERSION)
        val warnings = mutableListOf<String>()
        if (version > FORMAT_VERSION) {
            warnings.add("Preset was exported from newer format version $version; unsupported fields may be ignored.")
        }
        val cfgObj = obj.optJSONObject("config") ?: obj.optJSONObject("preset")
        if (cfgObj == null) {
            outFailures.add(PresetFileFailure(sourceName, "Missing 'config' object in MAYUR preset."))
            return
        }
        val rawName = if (obj.has("name") && !obj.isNull("name")) obj.optString("name") else ""
        val name = sanitizePresetName(rawName, fallbackName)
        val now = System.currentTimeMillis()
        val decoded = decodeMayurConfig(cfgObj).copy(activePresetName = name).normalized()
        outPresets.add(
            MayurEqPreset(
                id = "imp_mayur_${UUID.randomUUID()}",
                name = name,
                isBuiltIn = false,
                config = decoded,
                source = MayurEqPresetSource.IMPORTED_MAYUR,
                createdAtMs = obj.optLong("createdAtMs", now).takeIf { it > 0L } ?: now,
                updatedAtMs = now,
                warnings = warnings
            )
        )
    }

    private fun parsePowerampPresetObject(
        sourceName: String,
        obj: JSONObject,
        fallbackName: String,
        outPresets: MutableList<MayurEqPreset>,
        outFailures: MutableList<PresetFileFailure>
    ) {
        // Handle both top-level { name, preamp, parametric, bands } and nested { name, peq: { preamp, bands } }
        val peqObj = obj.optJSONObject("peq")
        val dataObj = peqObj ?: obj
        val bandsArr = dataObj.optJSONArray("bands") ?: obj.optJSONArray("bands")
        if (bandsArr == null || bandsArr.length() == 0) {
            outFailures.add(PresetFileFailure(sourceName, "Missing 'bands' array in Poweramp preset JSON."))
            return
        }

        val objName = if (obj.has("name") && !obj.isNull("name")) obj.optString("name") else ""
        val dataName = if (dataObj.has("name") && !dataObj.isNull("name")) dataObj.optString("name") else ""
        val name = sanitizePresetName(objName.ifBlank { dataName }, fallbackName)
        val warnings = mutableListOf<String>()

        // Detect unsupported Poweramp metadata / global fields honestly
        val unsupportedKeys = listOf("dvc", "reverb", "tempo", "stereo_expand", "stereoExpand", "mono", "limiter", "tone", "balance")
        val presentUnsupported = unsupportedKeys.filter { obj.has(it) || dataObj.has(it) }
        if (presentUnsupported.isNotEmpty()) {
            warnings.add("Poweramp settings not mapped to MAYUR: ${presentUnsupported.joinToString(", ")}.")
        }

        val rawPreamp = when {
            dataObj.has("preamp") -> dataObj.optDouble("preamp", 0.0)
            obj.has("preamp") -> obj.optDouble("preamp", 0.0)
            else -> 0.0
        }
        if (!rawPreamp.isFinite()) {
            outFailures.add(PresetFileFailure(sourceName, "Invalid non-finite preamp value."))
            return
        }
        val clampedPreamp = rawPreamp.toFloat().coerceIn(MayurEqBounds.MIN_PREAMP_DB, MayurEqBounds.MAX_PREAMP_DB)
        if (abs(rawPreamp - clampedPreamp) > 0.05) {
            warnings.add(String.format(Locale.US, "Preamp %.1f dB clamped to MAYUR range %.1f dB.", rawPreamp, clampedPreamp))
        }

        val hasParametricHint = peqObj != null ||
            obj.optBoolean("parametric", false) ||
            (0 until bandsArr.length()).any { i ->
                val b = bandsArr.optJSONObject(i) ?: return@any false
                b.has("q") || b.has("Q") || b.has("type")
            }

        val now = System.currentTimeMillis()
        if (hasParametricHint) {
            val parsedBands = mutableListOf<ParametricBand>()
            var sawSplitChannel = false
            var sawNumericType = false
            var sawColor = false
            var clampedAny = false
            var skippedInvalid = 0

            for (i in 0 until bandsArr.length()) {
                val b = bandsArr.optJSONObject(i) ?: continue
                if (parsedBands.size >= MayurEqBounds.MAX_BANDS) {
                    warnings.add("More than ${MayurEqBounds.MAX_BANDS} bands found; extra bands truncated.")
                    break
                }
                val rawFreq = when {
                    b.has("frequency") -> b.optDouble("frequency", Double.NaN)
                    b.has("freq") -> b.optDouble("freq", Double.NaN)
                    b.has("fc") -> b.optDouble("fc", Double.NaN)
                    else -> Double.NaN
                }
                if (!rawFreq.isFinite() || rawFreq <= 0.0) {
                    skippedInvalid++
                    continue
                }
                val rawGain = when {
                    b.has("gain") -> b.optDouble("gain", 0.0)
                    b.has("gainDb") -> b.optDouble("gainDb", 0.0)
                    b.has("dB") -> b.optDouble("dB", 0.0)
                    else -> 0.0
                }
                val rawQ = when {
                    b.has("q") -> b.optDouble("q", 1.41)
                    b.has("Q") -> b.optDouble("Q", 1.41)
                    b.has("bandwidth") -> b.optDouble("bandwidth", 1.41)
                    else -> 1.41
                }
                if (!rawGain.isFinite() || !rawQ.isFinite()) {
                    skippedInvalid++
                    continue
                }

                val freq = rawFreq.toFloat().coerceIn(MayurEqBounds.MIN_FREQ_HZ, MayurEqBounds.MAX_FREQ_HZ)
                val gain = rawGain.toFloat().coerceIn(MayurEqBounds.MIN_BAND_GAIN_DB, MayurEqBounds.MAX_BAND_GAIN_DB)
                val q = rawQ.toFloat().coerceIn(MayurEqBounds.MIN_Q, MayurEqBounds.MAX_Q)
                if (abs(rawFreq - freq) > 1.0 || abs(rawGain - gain) > 0.05 || abs(rawQ - q) > 0.02) {
                    clampedAny = true
                }

                val (filterType, usedNumeric) = mapPowerampFilterType(b.opt("type"), rawGain)
                if (usedNumeric) sawNumericType = true

                val channels = b.optInt("channels", 0)
                if (channels != 0) sawSplitChannel = true
                if (b.has("color") && b.optInt("color", 0) != 0) sawColor = true

                val enabled = when {
                    b.has("enabled") -> b.optBoolean("enabled", true)
                    b.has("on") -> b.optBoolean("on", true)
                    else -> true
                }

                parsedBands.add(
                    ParametricBand(
                        id = (i + 1).toLong(),
                        frequencyHz = freq,
                        gainDb = gain,
                        q = q,
                        filterType = filterType,
                        enabled = enabled
                    )
                )
            }

            if (parsedBands.isEmpty()) {
                outFailures.add(PresetFileFailure(sourceName, "No valid frequency bands found in Poweramp preset."))
                return
            }
            if (skippedInvalid > 0) warnings.add("Skipped $skippedInvalid band(s) with invalid frequency, gain, or Q values.")
            if (clampedAny) warnings.add("Some frequency, gain, or Q values were clamped to MAYUR safe DSP ranges.")
            if (sawNumericType) warnings.add("Numeric Poweramp filter type codes vary by export version; verify Low/High Shelf & Peak assignments.")
            if (sawSplitChannel) warnings.add("Per-channel (L/R) bands are processed stereo-linked in MAYUR.")
            if (sawColor) warnings.add("Poweramp band colors are ignored.")

            val config = MayurEqConfig(
                enabled = true,
                mode = MayurEqMode.PARAMETRIC,
                parametricBands = parsedBands,
                preamp = PreampConfig(gainDb = clampedPreamp, autoHeadroomCompensation = false),
                activePresetName = name
            ).normalized()

            outPresets.add(
                MayurEqPreset(
                    id = "imp_pa_${UUID.randomUUID()}",
                    name = name,
                    isBuiltIn = false,
                    config = config,
                    source = MayurEqPresetSource.IMPORTED_POWERAMP,
                    createdAtMs = now,
                    updatedAtMs = now,
                    warnings = warnings
                )
            )
        } else {
            // Graphic Poweramp JSON
            val points = mutableListOf<Pair<Float, Float>>()
            for (i in 0 until bandsArr.length()) {
                val b = bandsArr.optJSONObject(i) ?: continue
                val rawFreq = when {
                    b.has("frequency") -> b.optDouble("frequency", Double.NaN)
                    b.has("freq") -> b.optDouble("freq", Double.NaN)
                    else -> Double.NaN
                }
                val rawGain = when {
                    b.has("gain") -> b.optDouble("gain", 0.0)
                    b.has("gainDb") -> b.optDouble("gainDb", 0.0)
                    else -> 0.0
                }
                if (!rawFreq.isFinite() || rawFreq <= 0.0 || !rawGain.isFinite()) continue
                points.add(
                    rawFreq.toFloat().coerceIn(MayurEqBounds.MIN_FREQ_HZ, MayurEqBounds.MAX_FREQ_HZ) to
                        rawGain.toFloat().coerceIn(MayurEqBounds.MIN_BAND_GAIN_DB, MayurEqBounds.MAX_BAND_GAIN_DB)
                )
            }
            if (points.isEmpty()) {
                outFailures.add(PresetFileFailure(sourceName, "No valid graphic EQ bands found."))
                return
            }
            val sorted = points.sortedBy { it.first }
            val targetCount = sorted.size.coerceIn(MayurEqBounds.MIN_BANDS, MayurEqBounds.MAX_BANDS)
            if (sorted.size != targetCount) {
                warnings.add("Graphic band count (${sorted.size}) resampled to $targetCount bands.")
            }
            val minHz = sorted.first().first.coerceIn(20f, 4_000f)
            val maxHz = sorted.last().first.coerceIn((minHz * 2f).coerceAtMost(20_000f), 20_000f)
            val graphicGains = resampleFrequencyGainPairs(sorted, targetCount, minHz, maxHz)

            val config = MayurEqConfig(
                enabled = true,
                mode = MayurEqMode.GRAPHIC,
                graphic = GraphicEqConfig(
                    bandCount = targetCount,
                    minFreqHz = minHz,
                    maxFreqHz = maxHz,
                    gainsDb = graphicGains,
                    autoHeadroom = false
                ),
                preamp = PreampConfig(gainDb = clampedPreamp, autoHeadroomCompensation = false),
                activePresetName = name
            ).normalized()

            outPresets.add(
                MayurEqPreset(
                    id = "imp_pa_${UUID.randomUUID()}",
                    name = name,
                    isBuiltIn = false,
                    config = config,
                    source = MayurEqPresetSource.IMPORTED_POWERAMP,
                    createdAtMs = now,
                    updatedAtMs = now,
                    warnings = warnings
                )
            )
        }
    }

    private fun mapPowerampFilterType(rawType: Any?, gainDb: Double): Pair<MayurFilterType, Boolean> {
        if (rawType is String) {
            return when (rawType.trim().uppercase(Locale.US)) {
                "PK", "PEQ", "PEAKING", "BELL" -> MayurFilterType.PEAKING to false
                "LS", "LSC", "LSQ", "LOWSHELF", "LOW_SHELF" -> MayurFilterType.LOW_SHELF to false
                "HS", "HSC", "HSQ", "HIGHSHELF", "HIGH_SHELF" -> MayurFilterType.HIGH_SHELF to false
                "LP", "LPQ", "LOWPASS", "LOW_PASS", "LPF" -> MayurFilterType.LOW_PASS to false
                "HP", "HPQ", "HIGHPASS", "HIGH_PASS", "HPF" -> MayurFilterType.HIGH_PASS to false
                "BP", "BANDPASS", "BAND_PASS", "BPF" -> MayurFilterType.BAND_PASS to false
                "NO", "NOTCH" -> MayurFilterType.NOTCH to false
                else -> (rawType.toIntOrNull()?.let { mapNumericPowerampType(it, gainDb) } ?: MayurFilterType.PEAKING) to true
            }
        }
        val num = (rawType as? Number)?.toInt() ?: return MayurFilterType.PEAKING to false
        return mapNumericPowerampType(num, gainDb) to true
    }

    private fun mapNumericPowerampType(code: Int, gainDb: Double): MayurFilterType {
        // Community Poweramp JSON exports vary between {0=LSC,1=HSC,2=PK} and {0=LPF,1=HPF,2=BPF,3=PK,4=LS,5=HS}.
        // When gain is non-zero, 0/1/2 unambiguously represent gain-bearing shelf/peak shapes.
        val hasGain = abs(gainDb) > 0.01
        return when (code) {
            0 -> if (hasGain) MayurFilterType.LOW_SHELF else MayurFilterType.LOW_PASS
            1 -> if (hasGain) MayurFilterType.HIGH_SHELF else MayurFilterType.HIGH_PASS
            2 -> if (hasGain) MayurFilterType.PEAKING else MayurFilterType.BAND_PASS
            3 -> MayurFilterType.PEAKING
            4 -> MayurFilterType.LOW_SHELF
            5 -> MayurFilterType.HIGH_SHELF
            6 -> MayurFilterType.NOTCH
            else -> MayurFilterType.PEAKING
        }
    }

    private fun parseApoText(fileName: String, text: String): PresetParseBatchResult {
        val name = sanitizePresetName(stemOf(fileName), "Imported Preset")
        val warnings = mutableListOf<String>()
        var preampDb = 0f
        val parametricBands = mutableListOf<ParametricBand>()
        val graphicPairs = mutableListOf<Pair<Float, Float>>()

        text.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach

            APO_PREAMP_REGEX.find(trimmed)?.let { m ->
                m.groupValues[1].toFloatOrNull()?.let { raw ->
                    preampDb = raw.coerceIn(MayurEqBounds.MIN_PREAMP_DB, MayurEqBounds.MAX_PREAMP_DB)
                    if (abs(raw - preampDb) > 0.05f) {
                        warnings.add("Preamp value clamped to MAYUR range.")
                    }
                }
                return@forEach
            }

            APO_FILTER_REGEX.find(trimmed)?.let { m ->
                if (parametricBands.size >= MayurEqBounds.MAX_BANDS) {
                    warnings.add("More than ${MayurEqBounds.MAX_BANDS} filters found; extra bands truncated.")
                    return@forEach
                }
                val enabled = m.groupValues[1].equals("ON", ignoreCase = true)
                val typeCode = m.groupValues[2].uppercase(Locale.US)
                val freq = m.groupValues[3].toFloatOrNull() ?: return@forEach
                val gain = m.groupValues[4].toFloatOrNull() ?: 0f
                val q = m.groupValues[5].toFloatOrNull() ?: if (typeCode.startsWith("LS") || typeCode.startsWith("HS")) 0.71f else 1.41f
                val filterType = when (typeCode) {
                    "LS", "LSC", "LSQ" -> MayurFilterType.LOW_SHELF
                    "HS", "HSC", "HSQ" -> MayurFilterType.HIGH_SHELF
                    "LP", "LPQ" -> MayurFilterType.LOW_PASS
                    "HP", "HPQ" -> MayurFilterType.HIGH_PASS
                    "BP" -> MayurFilterType.BAND_PASS
                    "NO", "NOTCH" -> MayurFilterType.NOTCH
                    else -> MayurFilterType.PEAKING
                }
                parametricBands.add(
                    ParametricBand(
                        id = (parametricBands.size + 1).toLong(),
                        frequencyHz = freq.coerceIn(MayurEqBounds.MIN_FREQ_HZ, MayurEqBounds.MAX_FREQ_HZ),
                        gainDb = gain.coerceIn(MayurEqBounds.MIN_BAND_GAIN_DB, MayurEqBounds.MAX_BAND_GAIN_DB),
                        q = q.coerceIn(MayurEqBounds.MIN_Q, MayurEqBounds.MAX_Q),
                        filterType = filterType,
                        enabled = enabled
                    )
                )
                return@forEach
            }

            GRAPHIC_EQ_LINE_REGEX.find(trimmed)?.let { m ->
                m.groupValues[1].split(";").forEach { token ->
                    val parts = token.trim().split(Regex("""\s+"""))
                    if (parts.size >= 2) {
                        val f = parts[0].toFloatOrNull()
                        val g = parts[1].toFloatOrNull()
                        if (f != null && g != null && f.isFinite() && g.isFinite() && f > 0f) {
                            graphicPairs.add(
                                f.coerceIn(MayurEqBounds.MIN_FREQ_HZ, MayurEqBounds.MAX_FREQ_HZ) to
                                    g.coerceIn(MayurEqBounds.MIN_BAND_GAIN_DB, MayurEqBounds.MAX_BAND_GAIN_DB)
                            )
                        }
                    }
                }
            }
        }

        val now = System.currentTimeMillis()
        if (parametricBands.isNotEmpty()) {
            val config = MayurEqConfig(
                enabled = true,
                mode = MayurEqMode.PARAMETRIC,
                parametricBands = parametricBands,
                preamp = PreampConfig(gainDb = preampDb, autoHeadroomCompensation = false),
                activePresetName = name
            ).normalized()
            return PresetParseBatchResult(
                presets = listOf(
                    MayurEqPreset(
                        id = "imp_apo_${UUID.randomUUID()}",
                        name = name,
                        isBuiltIn = false,
                        config = config,
                        source = MayurEqPresetSource.IMPORTED_APO,
                        createdAtMs = now,
                        updatedAtMs = now,
                        warnings = warnings
                    )
                ),
                failures = emptyList()
            )
        }

        if (graphicPairs.isNotEmpty()) {
            val sorted = graphicPairs.sortedBy { it.first }
            val targetCount = sorted.size.coerceIn(MayurEqBounds.MIN_BANDS, 31)
            if (sorted.size > 31) {
                warnings.add("GraphicEq curve (${sorted.size} points) log-interpolated to 31 MAYUR bands.")
            }
            val minHz = sorted.first().first.coerceIn(20f, 4_000f)
            val maxHz = sorted.last().first.coerceIn((minHz * 2f).coerceAtMost(20_000f), 20_000f)
            val gains = resampleFrequencyGainPairs(sorted, targetCount, minHz, maxHz)
            val config = MayurEqConfig(
                enabled = true,
                mode = MayurEqMode.GRAPHIC,
                graphic = GraphicEqConfig(targetCount, minHz, maxHz, gains, autoHeadroom = false),
                preamp = PreampConfig(gainDb = preampDb, autoHeadroomCompensation = false),
                activePresetName = name
            ).normalized()
            return PresetParseBatchResult(
                presets = listOf(
                    MayurEqPreset(
                        id = "imp_apo_${UUID.randomUUID()}",
                        name = name,
                        isBuiltIn = false,
                        config = config,
                        source = MayurEqPresetSource.IMPORTED_APO,
                        createdAtMs = now,
                        updatedAtMs = now,
                        warnings = warnings
                    )
                ),
                failures = emptyList()
            )
        }

        return PresetParseBatchResult(
            presets = emptyList(),
            failures = listOf(PresetFileFailure(fileName, "Unrecognized preset format. Expected MAYUR JSON, Poweramp JSON, or Equalizer APO text."))
        )
    }

    private fun resampleFrequencyGainPairs(
        sortedPairs: List<Pair<Float, Float>>,
        targetCount: Int,
        minHz: Float,
        maxHz: Float
    ): List<Float> {
        if (sortedPairs.isEmpty()) return List(targetCount) { 0f }
        if (sortedPairs.size == 1) return List(targetCount) { sortedPairs[0].second }
        val logMin = ln(minHz.toDouble().coerceAtLeast(10.0))
        val logMax = ln(maxHz.toDouble().coerceAtLeast(minHz * 1.5))
        return List(targetCount) { idx ->
            val targetHz = kotlin.math.exp(logMin + (logMax - logMin) * (idx.toDouble() / (targetCount - 1).coerceAtLeast(1))).toFloat()
            when {
                targetHz <= sortedPairs.first().first -> sortedPairs.first().second
                targetHz >= sortedPairs.last().first -> sortedPairs.last().second
                else -> {
                    var lo = 0
                    while (lo < sortedPairs.lastIndex - 1 && sortedPairs[lo + 1].first < targetHz) {
                        lo++
                    }
                    val (f0, g0) = sortedPairs[lo]
                    val (f1, g1) = sortedPairs[lo + 1]
                    val lf0 = ln(f0.toDouble().coerceAtLeast(1.0))
                    val lf1 = ln(f1.toDouble().coerceAtLeast(1.0))
                    val lft = ln(targetHz.toDouble().coerceAtLeast(1.0))
                    val frac = if (lf1 > lf0) ((lft - lf0) / (lf1 - lf0)).toFloat().coerceIn(0f, 1f) else 0f
                    g0 * (1f - frac) + g1 * frac
                }
            }.coerceIn(MayurEqBounds.MIN_BAND_GAIN_DB, MayurEqBounds.MAX_BAND_GAIN_DB)
        }
    }

    // ---------------------------------------------------------------------------------------------
    // EXPORT / ENCODING
    // ---------------------------------------------------------------------------------------------

    fun encodeMayurJson(presets: List<MayurEqPreset>): PresetExportResult {
        val now = System.currentTimeMillis()
        val root = if (presets.size == 1) {
            val p = presets[0]
            JSONObject().apply {
                put("format", FORMAT_SINGLE)
                put("version", FORMAT_VERSION)
                put("exportedAtMs", now)
                put("id", p.id)
                put("name", p.name)
                put("source", p.source.name)
                put("createdAtMs", p.createdAtMs)
                put("updatedAtMs", p.updatedAtMs)
                put("config", encodeMayurConfig(p.config.normalized()))
            }
        } else {
            JSONObject().apply {
                put("format", FORMAT_BUNDLE)
                put("version", FORMAT_VERSION)
                put("exportedAtMs", now)
                val arr = JSONArray()
                presets.forEach { p ->
                    arr.put(
                        JSONObject().apply {
                            put("id", p.id)
                            put("name", p.name)
                            put("source", p.source.name)
                            put("createdAtMs", p.createdAtMs)
                            put("updatedAtMs", p.updatedAtMs)
                            put("config", encodeMayurConfig(p.config.normalized()))
                        }
                    )
                }
                put("presets", arr)
            }
        }
        return PresetExportResult(
            content = root.toString(2),
            exportedCount = presets.size,
            warnings = emptyList()
        )
    }

    /**
     * Best-effort export using publicly documented Poweramp Equalizer JSON fields.
     * Explicitly reports MAYUR-only DSP parameters that cannot be represented in Poweramp format.
     */
    fun encodePowerampJson(presets: List<MayurEqPreset>): PresetExportResult {
        val warnings = mutableSetOf<String>()
        val arr = JSONArray()
        presets.forEach { preset ->
            val cfg = preset.config.normalized()
            val unsupported = mutableListOf<String>()
            if (cfg.tone.enabled) unsupported.add("Bass/Treble Tone")
            if (cfg.compressor.enabled) unsupported.add("Compressor")
            if (cfg.limiter.enabled) unsupported.add("Limiter")
            if (abs(cfg.balance.balance) > 0.01f) unsupported.add("Stereo Balance")
            if (cfg.preamp.autoHeadroomCompensation) unsupported.add("Auto-Headroom")
            if (unsupported.isNotEmpty()) {
                warnings.add("'${preset.name}': MAYUR-only settings omitted (${unsupported.joinToString(", ")}).")
            }

            val obj = JSONObject().apply {
                put("name", preset.name)
                put("preamp", cfg.preamp.gainDb.toDouble())
                val bandsArr = JSONArray()
                if (cfg.mode == MayurEqMode.PARAMETRIC) {
                    put("parametric", true)
                    cfg.parametricBands.forEach { b ->
                        val typeCode = when (b.filterType) {
                            MayurFilterType.LOW_PASS -> 0
                            MayurFilterType.HIGH_PASS -> 1
                            MayurFilterType.BAND_PASS -> 2
                            MayurFilterType.PEAKING -> 3
                            MayurFilterType.LOW_SHELF -> 4
                            MayurFilterType.HIGH_SHELF -> 5
                            MayurFilterType.NOTCH -> 6
                        }
                        bandsArr.put(
                            JSONObject().apply {
                                put("type", typeCode)
                                put("channels", 0)
                                put("frequency", b.frequencyHz.toDouble())
                                put("q", b.q.toDouble())
                                put("gain", if (b.enabled) b.gainDb.toDouble() else 0.0)
                                put("color", 0)
                            }
                        )
                    }
                } else {
                    put("parametric", false)
                    val g = cfg.graphic.normalized()
                    val freqs = g.bandFrequencies(48_000)
                    for (i in freqs.indices) {
                        bandsArr.put(
                            JSONObject().apply {
                                put("frequency", freqs[i].toDouble())
                                put("gain", g.gainsDb[i].toDouble())
                                put("channels", 0)
                            }
                        )
                    }
                }
                put("bands", bandsArr)
            }
            arr.put(obj)
        }
        warnings.add("Poweramp JSON uses publicly documented fields; direct import in Poweramp app has not been verified on device.")
        return PresetExportResult(
            content = arr.toString(2),
            exportedCount = presets.size,
            warnings = warnings.toList()
        )
    }

    fun writeZipArchive(
        presets: List<MayurEqPreset>,
        asPowerampFormat: Boolean,
        outputStream: OutputStream
    ): PresetExportResult {
        val warnings = mutableListOf<String>()
        val usedNames = mutableSetOf<String>()
        ZipOutputStream(outputStream).use { zos ->
            val manifestPresets = JSONArray()
            presets.forEach { preset ->
                var fileName = sanitizeFileName(preset.name, "json")
                var counter = 2
                while (!usedNames.add(fileName.lowercase(Locale.US))) {
                    fileName = sanitizeFileName("${preset.name}_$counter", "json")
                    counter++
                }
                val encoded = if (asPowerampFormat) {
                    encodePowerampJson(listOf(preset))
                } else {
                    encodeMayurJson(listOf(preset))
                }
                warnings.addAll(encoded.warnings)
                zos.putNextEntry(ZipEntry(fileName))
                zos.write(encoded.content.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
                manifestPresets.put(
                    JSONObject().apply {
                        put("file", fileName)
                        put("name", preset.name)
                        put("source", preset.source.name)
                    }
                )
            }
            val manifest = JSONObject().apply {
                put("format", if (asPowerampFormat) "poweramp_collection" else FORMAT_BUNDLE)
                put("version", FORMAT_VERSION)
                put("exportedAtMs", System.currentTimeMillis())
                put("count", presets.size)
                put("files", manifestPresets)
            }
            zos.putNextEntry(ZipEntry("manifest.json"))
            zos.write(manifest.toString(2).toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
        }
        return PresetExportResult(
            content = "",
            exportedCount = presets.size,
            warnings = warnings.distinct()
        )
    }

    // ---------------------------------------------------------------------------------------------
    // SHARED CONFIG SERIALIZATION (used by both MayurEqPreferences and Preset Codec)
    // ---------------------------------------------------------------------------------------------

    fun encodeMayurConfig(cfg: MayurEqConfig): JSONObject = JSONObject().apply {
        put("enabled", cfg.enabled)
        put("mode", cfg.mode.name)
        put("activePresetName", cfg.activePresetName)

        put("graphic", JSONObject().apply {
            put("bandCount", cfg.graphic.bandCount)
            put("minFreqHz", cfg.graphic.minFreqHz.toDouble())
            put("maxFreqHz", cfg.graphic.maxFreqHz.toDouble())
            put("autoHeadroom", cfg.graphic.autoHeadroom)
            val gains = JSONArray()
            cfg.graphic.gainsDb.forEach { gains.put(it.toDouble()) }
            put("gainsDb", gains)
        })

        val paramArr = JSONArray()
        cfg.parametricBands.forEach { b ->
            paramArr.put(
                JSONObject().apply {
                    put("id", b.id)
                    put("frequencyHz", b.frequencyHz.toDouble())
                    put("gainDb", b.gainDb.toDouble())
                    put("q", b.q.toDouble())
                    put("filterType", b.filterType.name)
                    put("enabled", b.enabled)
                }
            )
        }
        put("parametricBands", paramArr)

        put("tone", JSONObject().apply {
            put("enabled", cfg.tone.enabled)
            put("bassGainDb", cfg.tone.bassGainDb.toDouble())
            put("bassFreqHz", cfg.tone.bassFreqHz.toDouble())
            put("trebleGainDb", cfg.tone.trebleGainDb.toDouble())
            put("trebleFreqHz", cfg.tone.trebleFreqHz.toDouble())
        })

        put("preamp", JSONObject().apply {
            put("gainDb", cfg.preamp.gainDb.toDouble())
            put("autoHeadroomCompensation", cfg.preamp.autoHeadroomCompensation)
        })

        put("compressor", JSONObject().apply {
            put("enabled", cfg.compressor.enabled)
            put("thresholdDb", cfg.compressor.thresholdDb.toDouble())
            put("ratio", cfg.compressor.ratio.toDouble())
            put("attackMs", cfg.compressor.attackMs.toDouble())
            put("releaseMs", cfg.compressor.releaseMs.toDouble())
            put("makeupGainDb", cfg.compressor.makeupGainDb.toDouble())
            put("kneeDb", cfg.compressor.kneeDb.toDouble())
        })

        put("limiter", JSONObject().apply {
            put("enabled", cfg.limiter.enabled)
            put("thresholdDb", cfg.limiter.thresholdDb.toDouble())
            put("attackMs", cfg.limiter.attackMs.toDouble())
            put("releaseMs", cfg.limiter.releaseMs.toDouble())
        })

        put("balance", JSONObject().apply {
            put("balance", cfg.balance.balance.toDouble())
        })
    }

    fun decodeMayurConfig(obj: JSONObject): MayurEqConfig {
        val mode = runCatching { MayurEqMode.valueOf(obj.optString("mode", MayurEqMode.GRAPHIC.name)) }
            .getOrDefault(MayurEqMode.GRAPHIC)

        val gObj = obj.optJSONObject("graphic")
        val graphic = if (gObj != null) {
            val arr = gObj.optJSONArray("gainsDb")
            val gains = if (arr != null) {
                List(arr.length()) { i -> arr.optDouble(i, 0.0).toFloat() }
            } else {
                List(gObj.optInt("bandCount", 10)) { 0f }
            }
            GraphicEqConfig(
                bandCount = gObj.optInt("bandCount", 10),
                minFreqHz = gObj.optDouble("minFreqHz", 31.5).toFloat(),
                maxFreqHz = gObj.optDouble("maxFreqHz", 16_000.0).toFloat(),
                gainsDb = gains,
                autoHeadroom = gObj.optBoolean("autoHeadroom", true)
            )
        } else {
            GraphicEqConfig()
        }

        val pArr = obj.optJSONArray("parametricBands")
        val parametric = if (pArr != null && pArr.length() > 0) {
            buildList {
                for (i in 0 until pArr.length()) {
                    val b = pArr.optJSONObject(i) ?: continue
                    val type = runCatching {
                        MayurFilterType.valueOf(b.optString("filterType", MayurFilterType.PEAKING.name))
                    }.getOrDefault(MayurFilterType.PEAKING)
                    add(
                        ParametricBand(
                            id = b.optLong("id", (i + 1).toLong()),
                            frequencyHz = b.optDouble("frequencyHz", 1_000.0).toFloat(),
                            gainDb = b.optDouble("gainDb", 0.0).toFloat(),
                            q = b.optDouble("q", 1.0).toFloat(),
                            filterType = type,
                            enabled = b.optBoolean("enabled", true)
                        )
                    )
                }
            }
        } else {
            MayurEqConfig.defaultNeutralParametricBands()
        }

        val tObj = obj.optJSONObject("tone")
        val tone = if (tObj != null) {
            ToneControlConfig(
                enabled = tObj.optBoolean("enabled", false),
                bassGainDb = tObj.optDouble("bassGainDb", 0.0).toFloat(),
                bassFreqHz = tObj.optDouble("bassFreqHz", 100.0).toFloat(),
                trebleGainDb = tObj.optDouble("trebleGainDb", 0.0).toFloat(),
                trebleFreqHz = tObj.optDouble("trebleFreqHz", 10_000.0).toFloat()
            )
        } else {
            ToneControlConfig()
        }

        val prObj = obj.optJSONObject("preamp")
        val preamp = if (prObj != null) {
            PreampConfig(
                gainDb = prObj.optDouble("gainDb", 0.0).toFloat(),
                autoHeadroomCompensation = prObj.optBoolean("autoHeadroomCompensation", true)
            )
        } else {
            PreampConfig()
        }

        val cObj = obj.optJSONObject("compressor")
        val compressor = if (cObj != null) {
            CompressorConfig(
                enabled = cObj.optBoolean("enabled", false),
                thresholdDb = cObj.optDouble("thresholdDb", -18.0).toFloat(),
                ratio = cObj.optDouble("ratio", 3.0).toFloat(),
                attackMs = cObj.optDouble("attackMs", 10.0).toFloat(),
                releaseMs = cObj.optDouble("releaseMs", 120.0).toFloat(),
                makeupGainDb = cObj.optDouble("makeupGainDb", 0.0).toFloat(),
                kneeDb = cObj.optDouble("kneeDb", 6.0).toFloat()
            )
        } else {
            CompressorConfig()
        }

        val lObj = obj.optJSONObject("limiter")
        val limiter = if (lObj != null) {
            LimiterConfig(
                enabled = lObj.optBoolean("enabled", true),
                thresholdDb = lObj.optDouble("thresholdDb", -0.3).toFloat(),
                attackMs = lObj.optDouble("attackMs", 0.5).toFloat(),
                releaseMs = lObj.optDouble("releaseMs", 60.0).toFloat()
            )
        } else {
            LimiterConfig()
        }

        val bObj = obj.optJSONObject("balance")
        val balance = StereoBalanceConfig(
            balance = bObj?.optDouble("balance", 0.0)?.toFloat() ?: 0f
        )

        return MayurEqConfig(
            enabled = obj.optBoolean("enabled", false),
            mode = mode,
            graphic = graphic,
            parametricBands = parametric,
            tone = tone,
            preamp = preamp,
            compressor = compressor,
            limiter = limiter,
            balance = balance,
            activePresetName = obj.optString("activePresetName", "Flat")
        )
    }
}
