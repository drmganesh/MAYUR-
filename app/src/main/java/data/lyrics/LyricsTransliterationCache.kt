package data.lyrics

import android.content.Context
import domain.lyrics.IndicTransliterator
import domain.lyrics.LyricsTransliterationLanguage
import org.json.JSONArray
import java.io.File
import java.security.MessageDigest

/**
 * Bounded app-private disk cache for transliterated lyric lines so unchanged tracks
 * do not need to be transliterated repeatedly across restarts.
 * Never uploads lyrics or sends data externally.
 */
object LyricsTransliterationCache {

    private const val CACHE_DIR_NAME = "lyrics_transliteration_cache"
    private const val MAX_CACHE_FILES = 60

    fun getOrComputeLines(
        context: Context,
        trackKey: String,
        originalLines: List<String>,
        language: LyricsTransliterationLanguage
    ): List<String> {
        if (originalLines.isEmpty()) return emptyList()
        val keyHash = sha256("${trackKey}|${language.isoCode}|${originalLines.joinToString("\n")}")
        val dir = File(context.cacheDir, CACHE_DIR_NAME)
        val file = File(dir, "$keyHash.json")

        if (file.exists()) {
            val cached = runCatching {
                val arr = JSONArray(file.readText())
                if (arr.length() == originalLines.size) {
                    List(arr.length()) { idx -> arr.getString(idx) }
                } else null
            }.getOrNull()
            if (cached != null) return cached
        }

        val computed = originalLines.map { line ->
            IndicTransliterator.transliterate(line, language)
        }

        runCatching {
            if (!dir.exists()) dir.mkdirs()
            val arr = JSONArray()
            computed.forEach { arr.put(it) }
            file.writeText(arr.toString())
            pruneIfNeeded(dir)
        }
        return computed
    }

    private fun pruneIfNeeded(dir: File) {
        val files = dir.listFiles()?.filter { it.isFile && it.extension == "json" } ?: return
        if (files.size <= MAX_CACHE_FILES) return
        files.sortedBy { it.lastModified() }
            .take(files.size - MAX_CACHE_FILES)
            .forEach { runCatching { it.delete() } }
    }

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }
}
