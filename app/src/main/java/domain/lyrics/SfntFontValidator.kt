package domain.lyrics

import java.nio.charset.Charset
import java.security.MessageDigest

/**
 * Pure-JVM SFNT (.ttf / .otf) binary validator and family-name parser.
 * Performs strict header, table-directory bounds, required-table, and size checks
 * before any user-selected file is persisted or handed to Android's Typeface loader.
 */
object SfntFontValidator {
    const val MIN_FONT_FILE_BYTES: Int = 128
    const val MAX_FONT_FILE_BYTES: Int = 12 * 1024 * 1024 // 12 MB safety cap

    private const val MAGIC_TRUETYPE_1 = 0x00010000
    private const val MAGIC_TRUETYPE_TRUE = 0x74727565 // "true"
    private const val MAGIC_OPENTYPE_OTTO = 0x4F54544F // "OTTO"

    private const val NAME_ID_FONT_FAMILY = 1
    private const val NAME_ID_TYPOGRAPHIC_FAMILY = 16

    sealed class Result {
        data class Valid(
            val familyName: String,
            val format: String,
            val extension: String,
            val sizeBytes: Long,
            val sha256: String
        ) : Result()

        data class Invalid(val message: String) : Result()
    }

    fun isSupportedExtension(fileNameOrHint: String?): Boolean {
        if (fileNameOrHint.isNullOrBlank()) return true
        val ext = fileNameOrHint.substringAfterLast('.', "").lowercase()
        if (ext.isEmpty() || ext == fileNameOrHint.lowercase()) return true
        return ext == "ttf" || ext == "otf"
    }

    fun validate(bytes: ByteArray, fileNameHint: String? = null): Result {
        if (!isSupportedExtension(fileNameHint)) {
            return Result.Invalid("Unsupported font format. Only .ttf and .otf files are supported.")
        }
        if (bytes.size < MIN_FONT_FILE_BYTES) {
            return Result.Invalid("This font file is empty or corrupted.")
        }
        if (bytes.size > MAX_FONT_FILE_BYTES) {
            return Result.Invalid("Font file is too large (max 12 MB).")
        }

        val magic = readUInt32(bytes, 0)
        val isTrueType = magic == MAGIC_TRUETYPE_1 || magic == MAGIC_TRUETYPE_TRUE
        val isOpenType = magic == MAGIC_OPENTYPE_OTTO
        if (!isTrueType && !isOpenType) {
            return Result.Invalid("Unsupported or corrupted font file. Select a valid .ttf or .otf font.")
        }

        val numTables = readUInt16(bytes, 4)
        if (numTables !in 4..256) {
            return Result.Invalid("Invalid font table directory.")
        }

        val directoryEnd = 12L + numTables.toLong() * 16L
        if (directoryEnd > bytes.size.toLong()) {
            return Result.Invalid("Truncated or corrupted font file.")
        }

        val tables = HashMap<String, TableEntry>(numTables)
        for (i in 0 until numTables) {
            val entryOffset = 12 + i * 16
            val tag = String(bytes, entryOffset, 4, Charsets.US_ASCII)
            val tableOffset = readUInt32(bytes, entryOffset + 8).toLong() and 0xFFFFFFFFL
            val tableLength = readUInt32(bytes, entryOffset + 12).toLong() and 0xFFFFFFFFL
            if (tableOffset < 12L || tableOffset + tableLength > bytes.size.toLong()) {
                return Result.Invalid("Corrupted font table bounds detected.")
            }
            tables[tag] = TableEntry(tableOffset.toInt(), tableLength.toInt())
        }

        val hasRequiredCommon = tables.containsKey("head") && tables.containsKey("name") && tables.containsKey("cmap")
        if (!hasRequiredCommon) {
            return Result.Invalid("Font is missing required metadata or character-map tables.")
        }

        val hasGlyphs = if (isOpenType) {
            tables.containsKey("CFF ") || tables.containsKey("CFF2")
        } else {
            tables.containsKey("glyf") && tables.containsKey("loca")
        }
        if (!hasGlyphs) {
            return Result.Invalid("Font is missing glyph outline data.")
        }

        val detectedName = tables["name"]?.let { parseFamilyName(bytes, it) }
        val fallbackName = sanitizeFamilyName(
            fileNameHint
                ?.substringAfterLast('/')
                ?.substringAfterLast('\\')
                ?.substringBeforeLast('.')
        )
        val familyName = detectedName?.takeIf { it.isNotBlank() }
            ?: fallbackName.takeIf { it.isNotBlank() }
            ?: if (isOpenType) "Imported OpenType Font" else "Imported TrueType Font"

        val format = if (isOpenType) "OTF" else "TTF"
        val extension = if (isOpenType) "otf" else "ttf"
        return Result.Valid(
            familyName = familyName,
            format = format,
            extension = extension,
            sizeBytes = bytes.size.toLong(),
            sha256 = sha256Hex(bytes)
        )
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val hex = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            hex.append(HEX_CHARS[v ushr 4])
            hex.append(HEX_CHARS[v and 0x0F])
        }
        return hex.toString()
    }

    private fun parseFamilyName(bytes: ByteArray, entry: TableEntry): String? {
        val start = entry.offset
        val end = start + entry.length
        if (entry.length < 6 || end > bytes.size) return null

        val format = readUInt16(bytes, start)
        if (format != 0 && format != 1) return null

        val count = readUInt16(bytes, start + 2)
        val stringOffset = readUInt16(bytes, start + 4)
        val recordsStart = start + 6
        val recordsEnd = recordsStart + count * 12
        val storageStart = start + stringOffset
        if (recordsEnd > end || storageStart > end) return null

        var bestName: String? = null
        var bestScore = -1

        for (i in 0 until count) {
            val rec = recordsStart + i * 12
            val platformId = readUInt16(bytes, rec)
            val encodingId = readUInt16(bytes, rec + 2)
            val languageId = readUInt16(bytes, rec + 4)
            val nameId = readUInt16(bytes, rec + 6)
            val length = readUInt16(bytes, rec + 8)
            val offset = readUInt16(bytes, rec + 10)

            if (nameId != NAME_ID_TYPOGRAPHIC_FAMILY && nameId != NAME_ID_FONT_FAMILY) continue
            if (length <= 0) continue
            val strStart = storageStart + offset
            val strEnd = strStart + length
            if (strStart < storageStart || strEnd > end) continue

            val decoded = when (platformId) {
                3 -> decodeCharset(bytes, strStart, length, Charsets.UTF_16BE)
                0 -> decodeCharset(bytes, strStart, length, Charsets.UTF_16BE)
                1 -> if (encodingId == 0) decodeCharset(bytes, strStart, length, Charsets.ISO_8859_1) else null
                else -> null
            }
            val cleaned = sanitizeFamilyName(decoded)
            if (cleaned.isEmpty()) continue

            val score = (if (nameId == NAME_ID_TYPOGRAPHIC_FAMILY) 100 else 50) +
                (if (platformId == 3) 30 else if (platformId == 0) 20 else 10) +
                (if (platformId == 3 && languageId == 0x0409) 10 else if (platformId == 1 && languageId == 0) 5 else 0)

            if (score > bestScore) {
                bestScore = score
                bestName = cleaned
            }
        }
        return bestName
    }

    private fun decodeCharset(bytes: ByteArray, offset: Int, length: Int, charset: Charset): String? {
        return runCatching { String(bytes, offset, length, charset) }.getOrNull()
    }

    private fun sanitizeFamilyName(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val filtered = buildString(raw.length) {
            for (ch in raw) {
                if (ch >= ' ' && ch != '\u007F') append(ch)
            }
        }.replace(Regex("\\s+"), " ").trim()
        return filtered.take(64)
    }

    private fun readUInt16(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0xFF) shl 8) or
            (bytes[offset + 1].toInt() and 0xFF)
    }

    private fun readUInt32(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)
    }

    private data class TableEntry(val offset: Int, val length: Int)

    private val HEX_CHARS = "0123456789abcdef".toCharArray()
}
