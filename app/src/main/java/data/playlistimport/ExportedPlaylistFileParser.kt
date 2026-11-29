package data.playlistimport

import domain.playlistimport.ImportedPlaylistPreview
import domain.playlistimport.ImportedTrackCandidate
import domain.playlistimport.PlaylistImportError
import domain.playlistimport.PlaylistImportProvider
import domain.playlistimport.PlaylistImportResult
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale

/**
 * Supported fallback importer for exported playlist files (Exportify/Spotify CSV, generic CSV,
 * JSON playlist exports, and M3U/M3U8 playlists). Preserves track order and original metadata.
 */
object ExportedPlaylistFileParser {

    private const val MAX_FILE_BYTES = 5 * 1024 * 1024 // 5 MB safety guard
    private const val MAX_TRACKS = 2000

    fun parse(
        rawContent: String,
        displayFileName: String = "Imported Playlist"
    ): PlaylistImportResult<ImportedPlaylistPreview> {
        val cleanedContent = rawContent.removePrefix("\uFEFF").trim()
        if (cleanedContent.isEmpty()) {
            return PlaylistImportResult.Failure(
                PlaylistImportError.FileParseError("The selected file is empty.")
            )
        }
        if (cleanedContent.toByteArray(Charsets.UTF_8).size > MAX_FILE_BYTES) {
            return PlaylistImportResult.Failure(
                PlaylistImportError.FileParseError("The selected playlist file exceeds the 5 MB limit.")
            )
        }

        val cleanName = displayFileName
            .substringAfterLast('/')
            .substringBeforeLast('.')
            .replace('_', ' ')
            .trim()
            .ifBlank { "Imported Playlist" }

        val ext = displayFileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val previewResult = when {
            ext == "json" || cleanedContent.startsWith("{") || cleanedContent.startsWith("[") ->
                parseJson(cleanedContent, cleanName)
            ext == "m3u" || ext == "m3u8" || cleanedContent.startsWith("#EXTM3U", ignoreCase = true) ->
                parseM3u(cleanedContent, cleanName)
            else ->
                parseCsv(cleanedContent, cleanName)
        }

        return when (previewResult) {
            is PlaylistImportResult.Success -> {
                if (previewResult.data.tracks.isEmpty()) {
                    PlaylistImportResult.Failure(PlaylistImportError.EmptyPlaylist())
                } else {
                    previewResult
                }
            }
            is PlaylistImportResult.Failure -> previewResult
        }
    }

    private fun parseCsv(content: String, fallbackTitle: String): PlaylistImportResult<ImportedPlaylistPreview> {
        val rows = parseCsvRows(content)
        if (rows.size < 2) {
            return PlaylistImportResult.Failure(
                PlaylistImportError.FileParseError("CSV playlist must contain a header row and at least one track.")
            )
        }

        val headers = rows.first().map { it.trim().lowercase(Locale.ROOT) }
        val titleIdx = findColumnIndex(headers, listOf("track name", "title", "song", "song name", "name", "track"))
        val artistIdx = findColumnIndex(headers, listOf("artist name(s)", "artist", "artists", "artist name", "creator", "author"))
        val albumIdx = findColumnIndex(headers, listOf("album name", "album"))
        val durationMsIdx = findColumnIndex(headers, listOf("duration (ms)", "track duration (ms)", "duration_ms", "durationms"))
        val durationSecIdx = findColumnIndex(headers, listOf("duration", "length", "duration_sec"))
        val trackIdIdx = findColumnIndex(headers, listOf("track uri", "spotify id", "track id", "id", "isrc"))

        if (titleIdx < 0) {
            return PlaylistImportResult.Failure(
                PlaylistImportError.FileParseError("Could not find a Track Name or Title column in this CSV file.")
            )
        }

        val tracks = mutableListOf<ImportedTrackCandidate>()
        for (rowIdx in 1 until rows.size) {
            if (tracks.size >= MAX_TRACKS) break
            val row = rows[rowIdx]
            val title = row.getOrNull(titleIdx)?.trim().orEmpty()
            if (title.isBlank()) continue
            val artist = row.getOrNull(artistIdx)?.trim()
                ?.replace(';', ',')
                .orEmpty()
                .ifBlank { "Unknown Artist" }
            val album = row.getOrNull(albumIdx)?.trim().orEmpty()
            val durationMs = parseDurationMs(
                msRaw = row.getOrNull(durationMsIdx),
                secOrClockRaw = row.getOrNull(durationSecIdx)
            )
            val sourceId = row.getOrNull(trackIdIdx)?.trim()?.takeIf { it.isNotBlank() }
                ?: "csv_${tracks.size}_${title.hashCode()}"

            tracks.add(
                ImportedTrackCandidate(
                    orderIndex = tracks.size,
                    sourceTrackId = sourceId,
                    title = title,
                    artist = artist,
                    album = album,
                    durationMs = durationMs,
                    isAvailable = true
                )
            )
        }

        val fileId = computeFilePlaylistId(fallbackTitle, tracks)
        return PlaylistImportResult.Success(
            ImportedPlaylistPreview(
                provider = PlaylistImportProvider.EXPORTED_FILE,
                playlistId = fileId,
                sourceUrl = "file://exported/$fileId",
                title = fallbackTitle,
                creatorName = "CSV Export",
                reportedTrackCount = tracks.size,
                tracks = tracks
            )
        )
    }

    private fun parseJson(content: String, fallbackTitle: String): PlaylistImportResult<ImportedPlaylistPreview> {
        return runCatching {
            var playlistTitle = fallbackTitle
            var creator = "JSON Export"
            var artwork: String? = null

            val array: JSONArray = if (content.startsWith("[")) {
                JSONArray(content)
            } else {
                val root = JSONObject(content)
                playlistTitle = root.optString("name", root.optString("title", fallbackTitle))
                    .trim().ifBlank { fallbackTitle }
                creator = root.optString("creator", root.optString("author", "JSON Export"))
                    .trim().ifBlank { "JSON Export" }
                artwork = root.optString("artworkUrl", root.optString("image", "")).takeIf { it.isNotBlank() }
                root.optJSONArray("tracks")
                    ?: root.optJSONArray("items")
                    ?: root.optJSONObject("tracks")?.optJSONArray("items")
                    ?: JSONArray()
            }

            val tracks = mutableListOf<ImportedTrackCandidate>()
            for (i in 0 until array.length()) {
                if (tracks.size >= MAX_TRACKS) break
                val rawObj = array.optJSONObject(i) ?: continue
                val obj = rawObj.optJSONObject("track") ?: rawObj
                val title = obj.optString("title", obj.optString("name", obj.optString("trackName", ""))).trim()
                if (title.isBlank()) continue
                val artist = extractJsonArtist(obj).ifBlank { "Unknown Artist" }
                val album = obj.optString("album", obj.optString("albumName", "")).trim()
                val durationMs = obj.optLong("durationMs", obj.optLong("duration_ms", 0L)).coerceAtLeast(0L)
                val sourceId = obj.optString("id", obj.optString("uri", "json_${tracks.size}"))
                tracks.add(
                    ImportedTrackCandidate(
                        orderIndex = tracks.size,
                        sourceTrackId = sourceId,
                        title = title,
                        artist = artist,
                        album = album,
                        durationMs = durationMs,
                        artworkUrl = obj.optString("artworkUrl", "").takeIf { it.isNotBlank() } ?: artwork,
                        isAvailable = true
                    )
                )
            }

            val fileId = computeFilePlaylistId(playlistTitle, tracks)
            PlaylistImportResult.Success(
                ImportedPlaylistPreview(
                    provider = PlaylistImportProvider.EXPORTED_FILE,
                    playlistId = fileId,
                    sourceUrl = "file://exported/$fileId",
                    title = playlistTitle,
                    creatorName = creator,
                    artworkUrl = artwork,
                    reportedTrackCount = tracks.size,
                    tracks = tracks
                )
            )
        }.getOrElse {
            PlaylistImportResult.Failure(
                PlaylistImportError.FileParseError("Could not parse JSON playlist structure.")
            )
        }
    }

    private fun parseM3u(content: String, fallbackTitle: String): PlaylistImportResult<ImportedPlaylistPreview> {
        val lines = content.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        var playlistTitle = fallbackTitle
        val tracks = mutableListOf<ImportedTrackCandidate>()

        for (line in lines) {
            if (tracks.size >= MAX_TRACKS) break
            if (line.startsWith("#PLAYLIST:", ignoreCase = true)) {
                val parsedName = line.substringAfter(':').trim()
                if (parsedName.isNotBlank()) playlistTitle = parsedName
                continue
            }
            if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                val payload = line.substringAfter(':')
                val durationPart = payload.substringBefore(',').trim().toLongOrNull() ?: -1L
                val displayPart = payload.substringAfter(',', "").trim()
                if (displayPart.isBlank()) continue
                val (artist, title) = if (displayPart.contains(" - ")) {
                    displayPart.substringBefore(" - ").trim() to displayPart.substringAfter(" - ").trim()
                } else {
                    "Unknown Artist" to displayPart
                }
                tracks.add(
                    ImportedTrackCandidate(
                        orderIndex = tracks.size,
                        sourceTrackId = "m3u_${tracks.size}",
                        title = title.ifBlank { displayPart },
                        artist = artist.ifBlank { "Unknown Artist" },
                        durationMs = if (durationPart > 0L) durationPart * 1000L else 0L,
                        isAvailable = true
                    )
                )
            }
        }

        val fileId = computeFilePlaylistId(playlistTitle, tracks)
        return PlaylistImportResult.Success(
            ImportedPlaylistPreview(
                provider = PlaylistImportProvider.EXPORTED_FILE,
                playlistId = fileId,
                sourceUrl = "file://exported/$fileId",
                title = playlistTitle,
                creatorName = "M3U Playlist",
                reportedTrackCount = tracks.size,
                tracks = tracks
            )
        )
    }

    private fun extractJsonArtist(obj: JSONObject): String {
        val direct = obj.optString("artist", obj.optString("artistName", "")).trim()
        if (direct.isNotBlank()) return direct
        val arr = obj.optJSONArray("artists") ?: return ""
        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.opt(i)
                when (item) {
                    is String -> if (item.isNotBlank()) add(item.trim())
                    is JSONObject -> {
                        val n = item.optString("name", "").trim()
                        if (n.isNotBlank()) add(n)
                    }
                }
            }
        }.joinToString(", ")
    }

    private fun findColumnIndex(headers: List<String>, candidates: List<String>): Int {
        for (candidate in candidates) {
            val exact = headers.indexOfFirst { it == candidate }
            if (exact >= 0) return exact
        }
        for (candidate in candidates) {
            val partial = headers.indexOfFirst { it.contains(candidate) }
            if (partial >= 0) return partial
        }
        return -1
    }

    private fun parseDurationMs(msRaw: String?, secOrClockRaw: String?): Long {
        msRaw?.trim()?.toLongOrNull()?.let { if (it > 0L) return it }
        val text = secOrClockRaw?.trim().orEmpty()
        if (text.isEmpty()) return 0L
        text.toLongOrNull()?.let { num ->
            return if (num > 10_000L) num else num * 1000L
        }
        val parts = text.split(':').mapNotNull { it.trim().toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60L + parts[1]) * 1000L
            3 -> (parts[0] * 3600L + parts[1] * 60L + parts[2]) * 1000L
            else -> 0L
        }
    }

    internal fun parseCsvRows(input: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < input.length) {
            val c = input[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < input.length && input[i + 1] == '"') {
                            field.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        field.append(c)
                    }
                }
                c == '"' -> inQuotes = true
                c == ',' -> {
                    currentRow.add(field.toString())
                    field.setLength(0)
                }
                c == '\r' -> {
                    if (i + 1 < input.length && input[i + 1] == '\n') i++
                    currentRow.add(field.toString())
                    field.setLength(0)
                    if (currentRow.any { it.isNotBlank() }) rows.add(currentRow.toList())
                    currentRow.clear()
                }
                c == '\n' -> {
                    currentRow.add(field.toString())
                    field.setLength(0)
                    if (currentRow.any { it.isNotBlank() }) rows.add(currentRow.toList())
                    currentRow.clear()
                }
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            if (currentRow.any { it.isNotBlank() }) rows.add(currentRow.toList())
        }
        return rows
    }

    private fun computeFilePlaylistId(title: String, tracks: List<ImportedTrackCandidate>): String {
        val sig = buildString {
            append(title.lowercase(Locale.ROOT))
            append('|')
            append(tracks.size)
            tracks.take(5).forEach {
                append('|').append(it.title.lowercase(Locale.ROOT)).append('-').append(it.artist.lowercase(Locale.ROOT))
            }
        }
        val hash = MessageDigest.getInstance("SHA-256").digest(sig.toByteArray(Charsets.UTF_8))
        return hash.take(8).joinToString("") { "%02x".format(it) }
    }
}
