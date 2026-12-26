package com.example.mayureq.data

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.example.mayureq.model.MayurEqPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Android SAF (zero-permission) file I/O and isolated FileProvider sharing helpers for
 * MAYUR Equalizer preset import, batch folder import, export, and Sharesheet sharing.
 */
object MayurPresetIoHelper {

    private const val EXPORT_CACHE_DIR = "eq_exports"

    fun resolveDisplayName(context: Context, uri: Uri): String {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = c.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "preset" } ?: "preset"
    }

    suspend fun readPresetUris(
        context: Context,
        uris: List<Uri>,
        onProgress: (done: Int, total: Int, currentName: String) -> Unit
    ): Pair<PresetParseBatchResult, Int> = withContext(Dispatchers.IO) {
        val allPresets = mutableListOf<MayurEqPreset>()
        val allFailures = mutableListOf<PresetFileFailure>()
        val total = uris.size
        uris.forEachIndexed { idx, uri ->
            val name = resolveDisplayName(context, uri)
            onProgress(idx, total, name)
            val bytes = readBoundedBytes(context, uri, name)
            if (bytes == null) {
                allFailures.add(PresetFileFailure(name, "Could not read file or file exceeded safety size limit."))
            } else {
                val parsed = MayurPresetCodec.parseFileBytes(name, bytes)
                allPresets.addAll(parsed.presets)
                allFailures.addAll(parsed.failures)
            }
        }
        onProgress(total, total, "")
        PresetParseBatchResult(allPresets, allFailures) to total
    }

    suspend fun collectFolderPresetUris(context: Context, treeUri: Uri): List<Uri> = withContext(Dispatchers.IO) {
        val root = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull()
            ?: return@withContext emptyList()
        val result = mutableListOf<Uri>()
        fun walk(dir: DocumentFile, depth: Int) {
            if (depth > 3 || result.size >= MayurPresetCodec.MAX_ZIP_ENTRIES) return
            val children = runCatching { dir.listFiles() }.getOrNull() ?: return
            children.forEach { child ->
                if (result.size >= MayurPresetCodec.MAX_ZIP_ENTRIES) return@forEach
                if (runCatching { child.isDirectory }.getOrDefault(false)) {
                    walk(child, depth + 1)
                } else {
                    val name = runCatching { child.name.orEmpty() }.getOrDefault("").lowercase()
                    if (name.endsWith(".json") || name.endsWith(".txt") || name.endsWith(".zip")) {
                        result.add(child.uri)
                    }
                }
            }
        }
        walk(root, 0)
        result
    }

    private fun readBoundedBytes(context: Context, uri: Uri, fileName: String): ByteArray? {
        val limit = if (fileName.lowercase().endsWith(".zip")) {
            MayurPresetCodec.MAX_ZIP_FILE_BYTES
        } else {
            MayurPresetCodec.MAX_SINGLE_FILE_BYTES
        }
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(8192)
                val out = ByteArrayOutputStream()
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > limit) return null
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
        }.getOrNull()
    }

    suspend fun writeExportToUri(
        context: Context,
        destUri: Uri,
        presets: List<MayurEqPreset>,
        format: PresetExportFormat
    ): Result<PresetExportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val outStream = context.contentResolver.openOutputStream(destUri, "wt")
                ?: error("Could not open destination file for writing.")
            outStream.use { stream ->
                when (format) {
                    PresetExportFormat.MAYUR_JSON -> {
                        val res = MayurPresetCodec.encodeMayurJson(presets)
                        stream.write(res.content.toByteArray(StandardCharsets.UTF_8))
                        res
                    }
                    PresetExportFormat.POWERAMP_JSON -> {
                        val res = MayurPresetCodec.encodePowerampJson(presets)
                        stream.write(res.content.toByteArray(StandardCharsets.UTF_8))
                        res
                    }
                    PresetExportFormat.ZIP_MAYUR -> {
                        MayurPresetCodec.writeZipArchive(presets, asPowerampFormat = false, stream)
                    }
                    PresetExportFormat.ZIP_POWERAMP -> {
                        MayurPresetCodec.writeZipArchive(presets, asPowerampFormat = true, stream)
                    }
                }
            }
        }
    }

    suspend fun createShareIntent(
        context: Context,
        presets: List<MayurEqPreset>,
        format: PresetExportFormat
    ): Result<Pair<Intent, PresetExportResult>> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, EXPORT_CACHE_DIR).apply { mkdirs() }
            // Keep export cache tidy
            dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 24 * 60 * 60 * 1000L }?.forEach { it.delete() }

            val baseName = if (presets.size == 1) presets[0].name else "mayur_eq_presets_${presets.size}"
            val fileName = MayurPresetCodec.sanitizeFileName(baseName, format.extension)
            val file = File(dir, fileName)

            val exportResult = file.outputStream().use { stream ->
                when (format) {
                    PresetExportFormat.MAYUR_JSON -> {
                        val res = MayurPresetCodec.encodeMayurJson(presets)
                        stream.write(res.content.toByteArray(StandardCharsets.UTF_8))
                        res
                    }
                    PresetExportFormat.POWERAMP_JSON -> {
                        val res = MayurPresetCodec.encodePowerampJson(presets)
                        stream.write(res.content.toByteArray(StandardCharsets.UTF_8))
                        res
                    }
                    PresetExportFormat.ZIP_MAYUR -> {
                        MayurPresetCodec.writeZipArchive(presets, asPowerampFormat = false, stream)
                    }
                    PresetExportFormat.ZIP_POWERAMP -> {
                        MayurPresetCodec.writeZipArchive(presets, asPowerampFormat = true, stream)
                    }
                }
            }

            val authority = "${context.packageName}.eq.fileprovider"
            val contentUri = FileProvider.getUriForFile(context, authority, file)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = format.mimeType
                putExtra(Intent.EXTRA_STREAM, contentUri)
                putExtra(Intent.EXTRA_SUBJECT, "MAYUR Equalizer Presets")
                clipData = ClipData.newRawUri("MAYUR Equalizer Presets", contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, "Share Equalizer Presets").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (context !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            chooser to exportResult
        }
    }
}
