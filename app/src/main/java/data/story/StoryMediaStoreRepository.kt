package data.story

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import domain.story.ExportedVideoReport
import domain.story.StoryVisualPreset
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Handles saving validated story videos to Android MediaStore (`Movies/MAYUR`),
 * generating native Sharesheet intents, cleaning up incomplete exports,
 * inspecting exported file metadata, and persisting custom Story visual presets locally.
 *
 * Strictly zero network uploads and zero broad storage permissions required on API 29+.
 */
open class StoryMediaStoreRepository(private val context: Context) {

    private val presetsPrefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    open fun createTempExportFile(extension: String = "mp4"): File {
        val dir = File(context.cacheDir, "story_exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File(dir, "MAYUR_Story_${stamp}_${System.nanoTime() % 10_000}.$extension")
    }

    open fun cleanupTempFile(file: File?) {
        if (file == null) return
        runCatching {
            if (file.exists()) file.delete()
        }
    }

    open fun sanitizeFileName(songTitle: String, extension: String = "mp4"): String {
        val clean = songTitle
            .replace(Regex("[^a-zA-Z0-9._\\- ]"), "")
            .trim()
            .replace(Regex("\\s+"), "_")
            .take(36)
            .ifBlank { "Lyrics_Story" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "MAYUR_${clean}_$stamp.$extension"
    }

    open fun validateVideoFile(
        file: File,
        expectedMimeType: String = MediaFormat.MIMETYPE_VIDEO_AVC,
        fallbackFps: Int = 30
    ): ExportedVideoReport {
        if (!file.exists() || file.length() <= 0L) {
            return ExportedVideoReport(
                width = 0, height = 0, durationMs = 0L, actualFps = 0,
                hasAudio = false, mimeType = expectedMimeType, fileSizeBytes = 0L,
                isValid = false, validationNote = "Exported file is empty or missing."
            )
        }

        var width = 0
        var height = 0
        var durationMs = 0L
        var hasAudio = false
        var detectedFps = 0
        var detectedMime = "video/mp4"

        val retriever = MediaMetadataRetriever()
        runCatching {
            retriever.setDataSource(file.absolutePath)
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            detectedMime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE) ?: "video/mp4"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val frameCount = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toIntOrNull()
                if (frameCount != null && frameCount > 0 && durationMs > 0L) {
                    detectedFps = kotlin.math.round((frameCount * 1000.0) / durationMs).toInt()
                }
            }
        }
        runCatching { retriever.release() }

        // Read actual track frame rate directly from MediaExtractor when available
        val extractor = MediaExtractor()
        runCatching {
            extractor.setDataSource(file.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/")) {
                    if (width == 0 && format.containsKey(MediaFormat.KEY_WIDTH)) {
                        width = format.getInteger(MediaFormat.KEY_WIDTH)
                    }
                    if (height == 0 && format.containsKey(MediaFormat.KEY_HEIGHT)) {
                        height = format.getInteger(MediaFormat.KEY_HEIGHT)
                    }
                    if (detectedFps == 0 && format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                        detectedFps = runCatching { format.getInteger(MediaFormat.KEY_FRAME_RATE) }
                            .getOrElse { format.getFloat(MediaFormat.KEY_FRAME_RATE).toInt() }
                    }
                    if (durationMs == 0L && format.containsKey(MediaFormat.KEY_DURATION)) {
                        durationMs = format.getLong(MediaFormat.KEY_DURATION) / 1000L
                    }
                } else if (mime.startsWith("audio/")) {
                    hasAudio = true
                }
            }
        }
        runCatching { extractor.release() }

        val valid = width > 0 && height > 0 && durationMs > 0L && file.length() > 0L
        return ExportedVideoReport(
            width = width,
            height = height,
            durationMs = durationMs,
            actualFps = if (detectedFps > 0) detectedFps else fallbackFps,
            hasAudio = hasAudio,
            mimeType = detectedMime,
            fileSizeBytes = file.length(),
            isValid = valid,
            validationNote = if (valid) "Validated successfully" else "Output video metadata could not be verified."
        )
    }

    open fun saveToMediaStore(
        sourceFile: File,
        displayName: String,
        mimeType: String = "video/mp4"
    ): Uri? {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) return null
        val resolver = context.contentResolver
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, mimeType)
            put(MediaStore.Video.Media.DATE_ADDED, System.currentTimeMillis() / 1000L)
            put(MediaStore.Video.Media.DATE_MODIFIED, System.currentTimeMillis() / 1000L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/MAYUR")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            } else {
                @Suppress("DEPRECATION")
                val moviesDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    "MAYUR"
                ).apply { mkdirs() }
                @Suppress("DEPRECATION")
                put(MediaStore.Video.Media.DATA, File(moviesDir, displayName).absolutePath)
            }
        }

        val uri = runCatching { resolver.insert(collection, values) }.getOrNull() ?: return null
        val writeOk = runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out, bufferSize = 64 * 1024)
                }
                true
            } ?: false
        }.getOrDefault(false)

        if (!writeOk) {
            deleteExportedUri(uri)
            return null
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val finishValues = ContentValues().apply {
                put(MediaStore.Video.Media.IS_PENDING, 0)
            }
            runCatching { resolver.update(uri, finishValues, null, null) }
        }
        return uri
    }

    open fun deleteExportedUri(uri: Uri?) {
        if (uri == null) return
        runCatching {
            context.contentResolver.delete(uri, null, null)
        }
    }

    open fun buildShareIntent(contentUri: Uri, mimeType: String = "video/mp4", title: String = "Share Lyrics Story"): Intent {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, title).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    open fun loadCustomPresets(): List<StoryVisualPreset> =
        StoryVisualPreset.listFromJson(presetsPrefs.getString(KEY_PRESETS_JSON, null))

    open fun saveCustomPreset(preset: StoryVisualPreset): List<StoryVisualPreset> {
        val existing = loadCustomPresets().filterNot { it.id == preset.id }
        val updated = (listOf(preset) + existing).take(20)
        presetsPrefs.edit().putString(KEY_PRESETS_JSON, StoryVisualPreset.listToJson(updated)).apply()
        return updated
    }

    open fun deleteCustomPreset(presetId: String): List<StoryVisualPreset> {
        val updated = loadCustomPresets().filterNot { it.id == presetId }
        presetsPrefs.edit().putString(KEY_PRESETS_JSON, StoryVisualPreset.listToJson(updated)).apply()
        return updated
    }

    companion object {
        private const val PREFS_NAME = "mayur_lyrics_story_presets"
        private const val KEY_PRESETS_JSON = "story_presets_json"
    }
}
