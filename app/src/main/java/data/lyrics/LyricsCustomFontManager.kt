package data.lyrics

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.compose.ui.text.font.FontFamily
import domain.lyrics.ImportedLyricsFont
import domain.lyrics.SfntFontValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Result of validating a user-selected .ttf/.otf font before committing it to app-private storage.
 */
data class StagedFontPreview(
    val previewFile: File,
    val familyName: String,
    val fileName: String,
    val format: String,
    val extension: String,
    val sizeBytes: Long,
    val sha256: String,
    val previewFontFamily: FontFamily,
    val duplicateOf: ImportedLyricsFont? = null
)

/**
 * Manages user-imported custom lyrics fonts (.ttf / .otf) stored strictly in app-private storage.
 *
 * Security & privacy guarantees:
 * - Zero storage permissions required (uses Android's system document picker URI stream).
 * - Strict bounded reads (max 12 MB) to avoid excessive memory usage.
 * - Full SFNT binary header, table-bounds, and required-table validation before persistence.
 * - Atomic temp-file write + Typeface verification before committing.
 * - Duplicate detection via SHA-256 hash.
 * - 100% offline: fonts are never uploaded or transmitted externally.
 */
class LyricsCustomFontManager private constructor(context: Context) {

    private val appContext: Context = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val fontsDir: File = File(appContext.filesDir, FONTS_DIR_NAME).apply { mkdirs() }
    private val previewDir: File = File(appContext.cacheDir, PREVIEW_DIR_NAME).apply { mkdirs() }

    private val typefaceCache = ConcurrentHashMap<String, Typeface>()
    private val composeFamilyCache = ConcurrentHashMap<String, FontFamily>()

    private val _fontsFlow = MutableStateFlow<List<ImportedLyricsFont>>(emptyList())
    val fontsFlow: StateFlow<List<ImportedLyricsFont>> = _fontsFlow.asStateFlow()

    init {
        refreshFonts()
    }

    /**
     * Reloads imported font metadata from local storage and safely prunes any entries
     * whose underlying file is missing or unreadable.
     */
    fun refreshFonts() {
        val loaded = readMetadata()
        val valid = loaded.filter { font ->
            val file = resolveFontFile(font)
            file.exists() && file.isFile && file.length() >= SfntFontValidator.MIN_FONT_FILE_BYTES
        }
        if (valid.size != loaded.size) {
            writeMetadata(valid)
            val validIds = valid.mapTo(HashSet()) { it.id }
            typefaceCache.keys.removeAll { it !in validIds }
            composeFamilyCache.keys.removeAll { it !in validIds }
        }
        _fontsFlow.value = valid.sortedByDescending { it.importedAtMs }
    }

    /**
     * Reads, validates, and builds a live preview for a font selected via the system file picker
     * before the user decides to apply/import it.
     */
    suspend fun stagePreviewFromUri(
        uri: Uri,
        replaceFontId: String? = null
    ): Result<StagedFontPreview> = withContext(Dispatchers.IO) {
        var tempFile: File? = null
        try {
            val fileName = resolveDisplayName(uri) ?: "custom_font"
            if (!SfntFontValidator.isSupportedExtension(fileName)) {
                return@withContext Result.failure(
                    IllegalArgumentException("Unsupported font format. Select a .ttf or .otf file.")
                )
            }

            val bytes = appContext.contentResolver.openInputStream(uri)?.use { stream ->
                readBoundedBytes(stream, SfntFontValidator.MAX_FONT_FILE_BYTES)
            } ?: return@withContext Result.failure(
                IOException("Could not open the selected font file.")
            )

            val validation = SfntFontValidator.validate(bytes, fileName)
            if (validation is SfntFontValidator.Result.Invalid) {
                return@withContext Result.failure(IllegalArgumentException(validation.message))
            }
            val valid = validation as SfntFontValidator.Result.Valid

            clearOldPreviews()
            previewDir.mkdirs()
            val stagedFile = File(previewDir, "preview_${UUID.randomUUID()}.${valid.extension}")
            tempFile = stagedFile
            stagedFile.writeBytes(bytes)

            val typeface = loadTypefaceSafely(stagedFile)
                ?: return@withContext Result.failure(
                    IllegalArgumentException("Android could not load this font. The file may be damaged or unsupported.")
                )

            val duplicate = _fontsFlow.value.firstOrNull {
                it.sha256.equals(valid.sha256, ignoreCase = true) && it.id != replaceFontId
            }

            Result.success(
                StagedFontPreview(
                    previewFile = stagedFile,
                    familyName = valid.familyName,
                    fileName = fileName,
                    format = valid.format,
                    extension = valid.extension,
                    sizeBytes = valid.sizeBytes,
                    sha256 = valid.sha256,
                    previewFontFamily = FontFamily(typeface),
                    duplicateOf = duplicate
                )
            )
        } catch (t: Throwable) {
            tempFile?.delete()
            Log.w(TAG, "Failed staging custom font preview", t)
            Result.failure(
                if (t is OutOfMemoryError) {
                    IllegalStateException("Font file is too large to load safely.")
                } else {
                    t
                }
            )
        }
    }

    /**
     * Commits a previously validated [StagedFontPreview] into app-private storage.
     * If [replaceFontId] is provided, replaces that font entry while keeping the same ID.
     */
    suspend fun commitStagedPreview(
        preview: StagedFontPreview,
        replaceFontId: String? = null
    ): Result<ImportedLyricsFont> = withContext(Dispatchers.IO) {
        try {
            if (!preview.previewFile.exists()) {
                return@withContext Result.failure(IOException("Preview font file is no longer available."))
            }

            val current = _fontsFlow.value.toMutableList()
            val duplicate = preview.duplicateOf ?: current.firstOrNull {
                it.sha256.equals(preview.sha256, ignoreCase = true) && it.id != replaceFontId
            }
            if (duplicate != null && replaceFontId == null) {
                discardStagedPreview(preview)
                return@withContext Result.success(duplicate)
            }

            fontsDir.mkdirs()
            val targetId = replaceFontId?.takeIf { id -> current.any { it.id == id } }
                ?: UUID.randomUUID().toString()
            val existing = current.firstOrNull { it.id == targetId }
            val tempDest = File(fontsDir, ".tmp_${targetId}.${preview.extension}")
            val finalDest = File(fontsDir, "${targetId}.${preview.extension}")

            preview.previewFile.copyTo(tempDest, overwrite = true)
            val verifiedTypeface = loadTypefaceSafely(tempDest)
            if (verifiedTypeface == null) {
                tempDest.delete()
                return@withContext Result.failure(
                    IllegalArgumentException("Font verification failed during import.")
                )
            }

            if (existing != null && existing.fileExtension != preview.extension) {
                resolveFontFile(existing).delete()
            }
            if (finalDest.exists()) finalDest.delete()
            if (!tempDest.renameTo(finalDest)) {
                tempDest.copyTo(finalDest, overwrite = true)
                tempDest.delete()
            }

            val record = ImportedLyricsFont(
                id = targetId,
                familyName = preview.familyName,
                fileName = preview.fileName,
                format = preview.format,
                sizeBytes = preview.sizeBytes,
                sha256 = preview.sha256,
                importedAtMs = System.currentTimeMillis()
            )

            current.removeAll { it.id == targetId }
            current.add(0, record)
            writeMetadata(current)

            typefaceCache[targetId] = verifiedTypeface
            composeFamilyCache[targetId] = FontFamily(verifiedTypeface)
            _fontsFlow.value = current.sortedByDescending { it.importedAtMs }

            discardStagedPreview(preview)
            Result.success(record)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed committing custom font", t)
            Result.failure(t)
        }
    }

    fun discardStagedPreview(preview: StagedFontPreview?) {
        runCatching { preview?.previewFile?.delete() }
    }

    /**
     * Deletes an imported font from app-private storage and clears its cached Typeface.
     */
    suspend fun deleteFont(fontId: String): Boolean = withContext(Dispatchers.IO) {
        val current = _fontsFlow.value.toMutableList()
        val target = current.firstOrNull { it.id == fontId } ?: return@withContext false
        runCatching { resolveFontFile(target).delete() }
        // Clean up any stale alternate extension file just in case
        runCatching { File(fontsDir, "$fontId.ttf").delete() }
        runCatching { File(fontsDir, "$fontId.otf").delete() }
        typefaceCache.remove(fontId)
        composeFamilyCache.remove(fontId)
        current.removeAll { it.id == fontId }
        writeMetadata(current)
        _fontsFlow.value = current.sortedByDescending { it.importedAtMs }
        true
    }

    /**
     * Returns the cached Android [Typeface] for [fontId], or null if missing/deleted/invalid
     * so callers can safely fall back to the default font.
     */
    fun getAndroidTypeface(fontId: String?): Typeface? {
        if (fontId.isNullOrBlank()) return null
        typefaceCache[fontId]?.let { return it }
        val meta = _fontsFlow.value.firstOrNull { it.id == fontId } ?: return null
        val file = resolveFontFile(meta)
        if (!file.exists() || !file.isFile) return null
        val loaded = loadTypefaceSafely(file) ?: return null
        typefaceCache[fontId] = loaded
        composeFamilyCache[fontId] = FontFamily(loaded)
        return loaded
    }

    /**
     * Returns the cached Jetpack Compose [FontFamily] for [fontId], or null if unavailable.
     */
    fun getComposeFontFamily(fontId: String?): FontFamily? {
        if (fontId.isNullOrBlank()) return null
        composeFamilyCache[fontId]?.let { return it }
        val typeface = getAndroidTypeface(fontId) ?: return null
        return FontFamily(typeface).also { composeFamilyCache[fontId] = it }
    }

    private fun resolveFontFile(font: ImportedLyricsFont): File {
        return File(fontsDir, "${font.id}.${font.fileExtension}")
    }

    private fun loadTypefaceSafely(file: File): Typeface? {
        return try {
            val tf = Typeface.createFromFile(file)
            tf
        } catch (t: Throwable) {
            Log.w(TAG, "Typeface.createFromFile rejected ${file.name}", t)
            null
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream(minOf(64 * 1024, maxBytes))
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("Font file is too large (max 12 MB).")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun clearOldPreviews() {
        runCatching {
            previewDir.listFiles()?.forEach { file ->
                if (file.isFile) file.delete()
            }
        }
    }

    private fun readMetadata(): List<ImportedLyricsFont> {
        val raw = prefs.getString(KEY_METADATA_JSON, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    add(
                        ImportedLyricsFont(
                            id = id,
                            familyName = obj.optString("familyName", "Custom Font"),
                            fileName = obj.optString("fileName", "$id.ttf"),
                            format = obj.optString("format", "TTF"),
                            sizeBytes = obj.optLong("sizeBytes", 0L),
                            sha256 = obj.optString("sha256", ""),
                            importedAtMs = obj.optLong("importedAtMs", 0L)
                        )
                    )
                }
            }
        }.getOrElse {
            Log.w(TAG, "Failed parsing custom font metadata JSON", it)
            emptyList()
        }
    }

    private fun writeMetadata(fonts: List<ImportedLyricsFont>) {
        val arr = JSONArray()
        for (font in fonts) {
            arr.put(
                JSONObject().apply {
                    put("id", font.id)
                    put("familyName", font.familyName)
                    put("fileName", font.fileName)
                    put("format", font.format)
                    put("sizeBytes", font.sizeBytes)
                    put("sha256", font.sha256)
                    put("importedAtMs", font.importedAtMs)
                }
            )
        }
        prefs.edit().putString(KEY_METADATA_JSON, arr.toString()).apply()
    }

    companion object {
        private const val TAG = "LyricsCustomFontMgr"
        private const val PREFS_NAME = "mayur_lyrics_custom_fonts"
        private const val KEY_METADATA_JSON = "imported_fonts_v1"
        private const val FONTS_DIR_NAME = "lyrics_custom_fonts"
        private const val PREVIEW_DIR_NAME = "lyrics_font_previews"

        @Volatile
        private var instance: LyricsCustomFontManager? = null

        fun getInstance(context: Context): LyricsCustomFontManager {
            return instance ?: synchronized(this) {
                instance ?: LyricsCustomFontManager(context).also { instance = it }
            }
        }
    }
}
