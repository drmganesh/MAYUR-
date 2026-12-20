package data.lyrics

import android.content.Context
import android.net.Uri
import android.util.LruCache
import com.example.data.SonoraDao
import com.example.model.Song
import com.example.util.LyricsExtractor
import domain.lyrics.LyricsAlignmentStatus
import domain.lyrics.LyricsDocument
import domain.lyrics.LyricsDocumentParser
import domain.lyrics.LyricsSearchCandidate
import domain.lyrics.LyricsSourceOption
import domain.lyrics.LyricsSourceType
import domain.lyrics.LyricsSyncType
import domain.lyrics.LyricsTimingState
import domain.lyrics.TtmlLyricsParser
import domain.lyrics.WordAlignmentResult
import domain.lyrics.WordJsonLyricsParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Coordinates local/sidecar TTML, Word JSON, ELRC, LRC & embedded lyrics extraction,
 * online LRCLIB lookup, SAF import, manual editing, Room persistence, per-track timing offsets,
 * optional cached alignment results, and in-memory LRU caching.
 */
class LyricsRepository(
    private val context: Context,
    private val dao: SonoraDao,
    private val onlineProvider: OnlineLyricsProvider = CompositeOnlineLyricsProvider()
) {
    private val memoryCache = LruCache<String, LyricsDocument>(32)
    private val wordUpgradeAttemptedKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    fun trackKeyFor(song: Song): String {
        return when {
            song.isOnline && song.contentUrl.isNotBlank() -> "online:${song.id}:${song.contentUrl.hashCode()}"
            song.isOnline -> "online:${song.id}"
            song.dataPath.isNotBlank() -> "local:${song.id}:${song.dataPath.hashCode()}"
            else -> "local:${song.id}"
        }
    }

    /**
     * Loads the per-track timing offset from Room (returns 0L to false if no custom track offset saved).
     */
    suspend fun getSavedTrackOffset(song: Song): Pair<Long, Boolean> = withContext(Dispatchers.IO) {
        val key = trackKeyFor(song)
        val entity = dao.getTrackLyrics(key)
        if (entity != null && entity.hasCustomOffset) {
            entity.timingOffsetMs.coerceIn(LyricsTimingState.MIN_OFFSET_MS, LyricsTimingState.MAX_OFFSET_MS) to true
        } else {
            0L to false
        }
    }

    /**
     * Loads parsed lyrics for [song] asynchronously on Dispatchers.IO.
     *
     * Resolution priority when [preferredSource] == null:
     * 1. User-edited, imported (.ttml/.json/.elrc/.lrc), or cached aligned lyrics stored in Room
     * 2. Local sidecar .ttml / .lyrics.json / .karaoke.json / .elrc / .lrc file
     * 3. Embedded local metadata (ID3v2 SYLT/USLT, Vorbis, M4A ©lyr)
     * 4. Cached Room online lyrics
     * 5. Live LRCLIB online provider (when [allowNetwork] is true)
     * 6. Local plain .txt sidecar fallback
     */
    suspend fun loadLyricsForSong(
        song: Song,
        preferredSource: LyricsSourceType? = null,
        forceRefresh: Boolean = false,
        allowNetwork: Boolean = true
    ): LyricsDocument? = withContext(Dispatchers.IO) {
        val trackKey = trackKeyFor(song)

        if (!forceRefresh && preferredSource == null) {
            memoryCache.get(trackKey)?.let { cached ->
                val canTryUpgrade = allowNetwork &&
                    !cached.hasAuthenticWordTiming &&
                    cached.sourceType == LyricsSourceType.ONLINE_LRCLIB &&
                    wordUpgradeAttemptedKeys.add(trackKey)
                if (!canTryUpgrade) {
                    return@withContext cached
                }
            }
        }
        if (forceRefresh) {
            wordUpgradeAttemptedKeys.remove(trackKey)
        }

        val savedEntity = dao.getTrackLyrics(trackKey)

        // Explicit source selection mode
        if (preferredSource != null) {
            val explicit = resolveSpecificSource(song, trackKey, savedEntity, preferredSource, allowNetwork)
            if (explicit != null) {
                memoryCache.put(trackKey, explicit)
            }
            return@withContext explicit
        }

        // 1. User-edited, imported, or cached word-aligned lyrics always take precedence
        if (!forceRefresh && savedEntity != null && savedEntity.rawLyrics.isNotBlank() &&
            isUserManagedSource(savedEntity)
        ) {
            val resolvedType = runCatching { LyricsSourceType.valueOf(savedEntity.sourceType) }
                .getOrDefault(LyricsSourceType.LOCAL_EDITED)
            val doc = buildDocument(
                trackKey = trackKey,
                song = song,
                rawText = savedEntity.rawLyrics,
                sourceType = resolvedType,
                sourceLabel = savedEntity.sourceLabel,
                isInstrumental = savedEntity.isInstrumental
            )
            memoryCache.put(trackKey, doc)
            return@withContext doc
        }

        // 2. Local sidecar (.ttml / .lyrics.json / .karaoke.json / .elrc / .lrc)
        if (!song.isOnline) {
            LyricsExtractor.extractSidecarLrc(song)?.let { extracted ->
                val doc = buildDocument(
                    trackKey = trackKey,
                    song = song,
                    rawText = extracted.rawText,
                    sourceType = extracted.sourceType,
                    sourceLabel = extracted.sourceLabel,
                    fileNameHint = extracted.sourceLabel.substringAfterLast('(', "").substringBeforeLast(')', "")
                )
                if (doc.hasLyrics) {
                    memoryCache.put(trackKey, doc)
                    return@withContext doc
                }
            }

            // 3. Embedded audio tags (prefer synced embedded lyrics over online)
            val embedded = LyricsExtractor.extractEmbeddedLyrics(context, song)
            if (embedded != null) {
                val embeddedDoc = buildDocument(trackKey, song, embedded.rawText, embedded.sourceType, embedded.sourceLabel)
                if (embeddedDoc.isSynchronized) {
                    memoryCache.put(trackKey, embeddedDoc)
                    return@withContext embeddedDoc
                }
                // If embedded is unsynced and we have cached synced lyrics, prefer synced
                if (!forceRefresh && savedEntity != null && savedEntity.rawLyrics.isNotBlank()) {
                    val cachedDoc = buildDocument(
                        trackKey = trackKey,
                        song = song,
                        rawText = savedEntity.rawLyrics,
                        sourceType = runCatching { LyricsSourceType.valueOf(savedEntity.sourceType) }.getOrDefault(LyricsSourceType.ONLINE_LRCLIB),
                        sourceLabel = savedEntity.sourceLabel,
                        isInstrumental = savedEntity.isInstrumental
                    )
                    if (cachedDoc.isSynchronized) {
                        memoryCache.put(trackKey, cachedDoc)
                        return@withContext cachedDoc
                    }
                }
                if (embeddedDoc.hasLyrics) {
                    memoryCache.put(trackKey, embeddedDoc)
                    return@withContext embeddedDoc
                }
            }
        }

        // 4. Cached Room lyrics (from previous online lookup).
        // If cached online lyrics are only LINE_SYNCED / UNSYNCED (e.g. old LRCLIB cache),
        // attempt a one-shot upgrade to WORD_SYNCED TTML/KPoe when network is available.
        if (!forceRefresh && savedEntity != null && (savedEntity.rawLyrics.isNotBlank() || savedEntity.isInstrumental)) {
            val cachedDoc = buildDocument(
                trackKey = trackKey,
                song = song,
                rawText = savedEntity.rawLyrics,
                sourceType = runCatching { LyricsSourceType.valueOf(savedEntity.sourceType) }.getOrDefault(LyricsSourceType.ONLINE_LRCLIB),
                sourceLabel = savedEntity.sourceLabel,
                isInstrumental = savedEntity.isInstrumental
            )
            if (allowNetwork &&
                !cachedDoc.hasAuthenticWordTiming &&
                !savedEntity.isInstrumental &&
                cachedDoc.sourceType == LyricsSourceType.ONLINE_LRCLIB &&
                wordUpgradeAttemptedKeys.add(trackKey)
            ) {
                val upgradedCandidate = runCatching {
                    onlineProvider.fetchExactLyricsWithIsrc(
                        title = song.title,
                        artist = song.artist,
                        album = song.album,
                        durationMs = song.durationMs,
                        isrc = null
                    )
                }.getOrNull()
                if (upgradedCandidate != null && upgradedCandidate.hasWordLevelLyrics) {
                    val upgradedDoc = buildOnlineDocument(trackKey, song, upgradedCandidate)
                    if (upgradedDoc.hasAuthenticWordTiming) {
                        persistEntityPreservingOffset(trackKey, song, upgradedDoc, isUserEdited = false)
                        memoryCache.put(trackKey, upgradedDoc)
                        return@withContext upgradedDoc
                    }
                }
            }
            memoryCache.put(trackKey, cachedDoc)
            return@withContext cachedDoc
        }

        // 5. Live Multi-Source Online fetch (lrc.red TTML -> LyricsPlus KPoe -> LRCLIB LRC)
        if (allowNetwork) {
            wordUpgradeAttemptedKeys.add(trackKey)
            val onlineCandidate = onlineProvider.fetchExactLyricsWithIsrc(
                title = song.title,
                artist = song.artist,
                album = song.album,
                durationMs = song.durationMs,
                isrc = null
            )
            if (onlineCandidate != null) {
                val doc = buildOnlineDocument(trackKey, song, onlineCandidate)
                persistEntityPreservingOffset(trackKey, song, doc, isUserEdited = false)
                memoryCache.put(trackKey, doc)
                return@withContext doc
            }
        }

        // 6. Local plain text sidecar fallback
        if (!song.isOnline) {
            LyricsExtractor.extractSidecarPlainText(song)?.let { plain ->
                val doc = buildDocument(trackKey, song, plain.rawText, plain.sourceType, plain.sourceLabel)
                if (doc.hasLyrics) {
                    memoryCache.put(trackKey, doc)
                    return@withContext doc
                }
            }
        }

        null
    }

    private suspend fun resolveSpecificSource(
        song: Song,
        trackKey: String,
        savedEntity: TrackLyricsEntity?,
        source: LyricsSourceType,
        allowNetwork: Boolean
    ): LyricsDocument? {
        return when (source) {
            LyricsSourceType.LOCAL_SIDECAR_LRC,
            LyricsSourceType.LOCAL_SIDECAR_TTML,
            LyricsSourceType.LOCAL_SIDECAR_JSON -> {
                LyricsExtractor.extractSidecarLrc(song)?.let {
                    buildDocument(trackKey, song, it.rawText, it.sourceType, it.sourceLabel)
                }
            }
            LyricsSourceType.EMBEDDED_TAG -> {
                LyricsExtractor.extractEmbeddedLyrics(context, song)?.let {
                    buildDocument(trackKey, song, it.rawText, it.sourceType, it.sourceLabel)
                }
            }
            LyricsSourceType.PLAIN_TEXT -> {
                LyricsExtractor.extractSidecarPlainText(song)?.let {
                    buildDocument(trackKey, song, it.rawText, it.sourceType, it.sourceLabel)
                }
            }
            LyricsSourceType.LOCAL_EDITED,
            LyricsSourceType.IMPORTED_LRC,
            LyricsSourceType.IMPORTED_TTML,
            LyricsSourceType.IMPORTED_WORD_JSON,
            LyricsSourceType.ALIGNED_LOCAL_CACHE -> {
                savedEntity?.takeIf { it.rawLyrics.isNotBlank() }?.let {
                    buildDocument(
                        trackKey = trackKey,
                        song = song,
                        rawText = it.rawLyrics,
                        sourceType = runCatching { LyricsSourceType.valueOf(it.sourceType) }.getOrDefault(source),
                        sourceLabel = it.sourceLabel,
                        isInstrumental = it.isInstrumental
                    )
                }
            }
            LyricsSourceType.ONLINE_LRCLIB -> {
                if (!allowNetwork) return null
                val candidate = onlineProvider.fetchExactLyricsWithIsrc(
                    title = song.title,
                    artist = song.artist,
                    album = song.album,
                    durationMs = song.durationMs,
                    isrc = null
                ) ?: return null
                val doc = buildOnlineDocument(trackKey, song, candidate)
                persistEntityPreservingOffset(trackKey, song, doc, isUserEdited = false)
                doc
            }
            LyricsSourceType.NONE -> null
        }
    }

    suspend fun searchOnlineLyrics(
        query: String,
        trackName: String? = null,
        artistName: String? = null
    ): List<LyricsSearchCandidate> = withContext(Dispatchers.IO) {
        onlineProvider.searchLyrics(query = query, trackName = trackName, artistName = artistName)
    }

    suspend fun applySearchCandidate(song: Song, candidate: LyricsSearchCandidate): LyricsDocument =
        withContext(Dispatchers.IO) {
            val trackKey = trackKeyFor(song)
            val doc = buildOnlineDocument(trackKey, song, candidate)
            persistEntityPreservingOffset(trackKey, song, doc, isUserEdited = false)
            memoryCache.put(trackKey, doc)
            doc
        }

    /**
     * Imports a user-selected .ttml, .xml, .json (SingAlongSync/WhisperX word JSON),
     * .elrc, .lrc, or .txt document via Storage Access Framework (SAF) URI.
     */
    suspend fun importLrcFromUri(song: Song, uri: Uri, displayName: String? = null): Result<LyricsDocument> =
        withContext(Dispatchers.IO) {
            runCatching {
                val rawBytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                    val maxBytes = 768 * 1024
                    val buffer = ByteArray(maxBytes + 1)
                    var total = 0
                    while (total < buffer.size) {
                        val read = stream.read(buffer, total, buffer.size - total)
                        if (read <= 0) break
                        total += read
                    }
                    if (total > maxBytes) {
                        throw IllegalArgumentException("Lyrics file is too large (max 768 KB).")
                    }
                    buffer.copyOf(total)
                } ?: throw IllegalStateException("Unable to read the selected lyrics file.")

                val rawText = decodeUtfBytes(rawBytes).trim()
                if (rawText.isBlank()) {
                    throw IllegalArgumentException("Selected lyrics file is empty.")
                }

                val ext = displayName?.substringAfterLast('.', "")?.lowercase().orEmpty()
                val detectedSourceType = when {
                    ext == "ttml" || ext == "xml" || TtmlLyricsParser.looksLikeTtml(rawText) ->
                        LyricsSourceType.IMPORTED_TTML
                    ext == "json" || WordJsonLyricsParser.looksLikeWordJson(rawText) ->
                        LyricsSourceType.IMPORTED_WORD_JSON
                    else -> LyricsSourceType.IMPORTED_LRC
                }

                val trackKey = trackKeyFor(song)
                val label = when {
                    !displayName.isNullOrBlank() && detectedSourceType == LyricsSourceType.IMPORTED_TTML ->
                        "Imported TTML ($displayName)"
                    !displayName.isNullOrBlank() && detectedSourceType == LyricsSourceType.IMPORTED_WORD_JSON ->
                        "Imported Word JSON ($displayName)"
                    !displayName.isNullOrBlank() ->
                        "Imported LRC ($displayName)"
                    else -> detectedSourceType.displayLabel
                }

                val doc = buildDocument(
                    trackKey = trackKey,
                    song = song,
                    rawText = rawText,
                    sourceType = detectedSourceType,
                    sourceLabel = label,
                    fileNameHint = displayName
                )
                persistEntityPreservingOffset(trackKey, song, doc, isUserEdited = true)
                memoryCache.put(trackKey, doc)
                doc
            }
        }

    /**
     * Caches a validated external word-alignment result locally so the track never needs re-alignment.
     */
    suspend fun applyWordAlignmentResult(
        song: Song,
        result: WordAlignmentResult.Success
    ): LyricsDocument = withContext(Dispatchers.IO) {
        val trackKey = trackKeyFor(song)
        val doc = LyricsDocument(
            trackKey = trackKey,
            title = song.title,
            artist = song.artist,
            rawText = result.rawJsonOrTtml,
            lines = result.alignedLines,
            syncType = LyricsSyncType.WORD_SYNCED,
            sourceType = LyricsSourceType.ALIGNED_LOCAL_CACHE,
            sourceLabel = "Aligned (${result.engineLabel})",
            formatLabel = "Word JSON",
            attributionNote = "Locally cached alignment • confidence ${(result.averageConfidence * 100).toInt()}%",
            alignmentStatus = LyricsAlignmentStatus.ALIGNED_CACHED,
            durationValidatedMs = song.durationMs,
            hasBackgroundVocals = result.alignedLines.any { it.isBackgroundVocal }
        )
        persistEntityPreservingOffset(trackKey, song, doc, isUserEdited = true)
        memoryCache.put(trackKey, doc)
        doc
    }

    suspend fun saveEditedLyrics(song: Song, rawText: String): LyricsDocument = withContext(Dispatchers.IO) {
        val trackKey = trackKeyFor(song)
        val cleaned = rawText.trim()
        val doc = buildDocument(
            trackKey = trackKey,
            song = song,
            rawText = cleaned,
            sourceType = LyricsSourceType.LOCAL_EDITED,
            sourceLabel = LyricsSourceType.LOCAL_EDITED.displayLabel
        )
        persistEntityPreservingOffset(trackKey, song, doc, isUserEdited = true)
        memoryCache.put(trackKey, doc)
        doc
    }

    suspend fun saveCurrentLyricsLocally(song: Song, document: LyricsDocument): LyricsDocument =
        withContext(Dispatchers.IO) {
            val trackKey = trackKeyFor(song)
            val savedDoc = document.copy(
                sourceLabel = if (document.sourceLabel.contains("Saved", ignoreCase = true)) {
                    document.sourceLabel
                } else {
                    "${document.sourceLabel} • Saved Locally"
                }
            )
            persistEntityPreservingOffset(trackKey, song, savedDoc, isUserEdited = true)
            memoryCache.put(trackKey, savedDoc)
            savedDoc
        }

    suspend fun saveTrackTimingOffset(song: Song, offsetMs: Long, hasCustomOffset: Boolean = true) =
        withContext(Dispatchers.IO) {
            val trackKey = trackKeyFor(song)
            val clamped = offsetMs.coerceIn(LyricsTimingState.MIN_OFFSET_MS, LyricsTimingState.MAX_OFFSET_MS)
            val existing = dao.getTrackLyrics(trackKey)
            if (existing != null) {
                dao.updateTrackLyricsOffset(
                    trackKey = trackKey,
                    offsetMs = clamped,
                    hasCustomOffset = hasCustomOffset,
                    updatedAt = System.currentTimeMillis()
                )
            } else {
                dao.upsertTrackLyrics(
                    TrackLyricsEntity(
                        trackKey = trackKey,
                        songId = song.id,
                        title = song.title,
                        artist = song.artist,
                        rawLyrics = "",
                        sourceType = LyricsSourceType.NONE.name,
                        sourceLabel = LyricsSourceType.NONE.displayLabel,
                        syncType = LyricsSyncType.NONE.name,
                        timingOffsetMs = clamped,
                        hasCustomOffset = hasCustomOffset,
                        isUserEdited = false,
                        isInstrumental = false,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
        }

    suspend fun inspectAvailableSources(song: Song, activeSource: LyricsSourceType): List<LyricsSourceOption> =
        withContext(Dispatchers.IO) {
            val trackKey = trackKeyFor(song)
            val saved = dao.getTrackLyrics(trackKey)
            val hasEmbedded = !song.isOnline && LyricsExtractor.extractEmbeddedLyrics(context, song) != null
            val sidecar = if (!song.isOnline) LyricsExtractor.extractSidecarLrc(song) else null
            val hasSidecar = sidecar != null
            val hasSidecarTxt = !song.isOnline && LyricsExtractor.extractSidecarPlainText(song) != null
            val hasSavedLocal = saved != null && saved.rawLyrics.isNotBlank() && isUserManagedSource(saved)

            listOf(
                LyricsSourceOption(
                    sourceType = sidecar?.sourceType ?: LyricsSourceType.LOCAL_SIDECAR_LRC,
                    title = "Local Sidecar File",
                    subtitle = if (hasSidecar) sidecar!!.sourceLabel else "No .ttml / .json / .elrc / .lrc next to audio",
                    isAvailable = hasSidecar,
                    isActive = activeSource == LyricsSourceType.LOCAL_SIDECAR_LRC ||
                        activeSource == LyricsSourceType.LOCAL_SIDECAR_TTML ||
                        activeSource == LyricsSourceType.LOCAL_SIDECAR_JSON
                ),
                LyricsSourceOption(
                    sourceType = LyricsSourceType.EMBEDDED_TAG,
                    title = "Embedded Audio Metadata",
                    subtitle = if (hasEmbedded) "Found ID3 / Vorbis / M4A lyrics" else "Not embedded in this audio file",
                    isAvailable = hasEmbedded,
                    isActive = activeSource == LyricsSourceType.EMBEDDED_TAG
                ),
                LyricsSourceOption(
                    sourceType = LyricsSourceType.ONLINE_LRCLIB,
                    title = "Online Lyrics (Word + Line)",
                    subtitle = "Priority: lrc.red TTML • LyricsPlus KPoe • LRCLIB",
                    isAvailable = true,
                    isActive = activeSource == LyricsSourceType.ONLINE_LRCLIB
                ),
                LyricsSourceOption(
                    sourceType = LyricsSourceType.IMPORTED_LRC,
                    title = "Imported / Word-Aligned Local",
                    subtitle = if (hasSavedLocal) "Locally saved lyrics available" else "Import .ttml, .json, .elrc, .lrc or edit",
                    isAvailable = hasSavedLocal,
                    isActive = activeSource == LyricsSourceType.IMPORTED_LRC ||
                        activeSource == LyricsSourceType.IMPORTED_TTML ||
                        activeSource == LyricsSourceType.IMPORTED_WORD_JSON ||
                        activeSource == LyricsSourceType.ALIGNED_LOCAL_CACHE ||
                        activeSource == LyricsSourceType.LOCAL_EDITED
                ),
                LyricsSourceOption(
                    sourceType = LyricsSourceType.PLAIN_TEXT,
                    title = "Local Plain Text (.txt)",
                    subtitle = if (hasSidecarTxt) "Matching .txt lyrics file found" else "No sidecar .txt file found",
                    isAvailable = hasSidecarTxt,
                    isActive = activeSource == LyricsSourceType.PLAIN_TEXT
                )
            )
        }

    fun invalidateMemoryCache(song: Song? = null) {
        if (song == null) {
            memoryCache.evictAll()
            wordUpgradeAttemptedKeys.clear()
        } else {
            val key = trackKeyFor(song)
            memoryCache.remove(key)
            wordUpgradeAttemptedKeys.remove(key)
        }
    }

    private fun buildOnlineDocument(
        trackKey: String,
        song: Song,
        candidate: LyricsSearchCandidate
    ): LyricsDocument {
        val raw = candidate.preferredRawText
        val initialDoc = buildDocument(
            trackKey = trackKey,
            song = song,
            rawText = raw,
            sourceType = LyricsSourceType.ONLINE_LRCLIB,
            sourceLabel = candidate.sourceLabel,
            isInstrumental = candidate.instrumental,
            attributionNote = candidate.attribution ?: "Lyrics from ${candidate.sourceLabel}"
        )
        // Honest label derived strictly from the parsed document's authentic sync level
        val accurateLabel = when (initialDoc.syncType) {
            LyricsSyncType.WORD_SYNCED -> candidate.sourceLabel
            LyricsSyncType.LINE_SYNCED -> "${candidate.sourceLabel} (Line Synced)"
            LyricsSyncType.UNSYNCED -> "${candidate.sourceLabel} (Plain)"
            LyricsSyncType.NONE -> candidate.sourceLabel
        }
        return initialDoc.copy(sourceLabel = accurateLabel)
    }

    private fun isUserManagedSource(entity: TrackLyricsEntity): Boolean {
        return entity.isUserEdited ||
            entity.sourceType == LyricsSourceType.IMPORTED_LRC.name ||
            entity.sourceType == LyricsSourceType.IMPORTED_TTML.name ||
            entity.sourceType == LyricsSourceType.IMPORTED_WORD_JSON.name ||
            entity.sourceType == LyricsSourceType.ALIGNED_LOCAL_CACHE.name ||
            entity.sourceType == LyricsSourceType.LOCAL_EDITED.name
    }

    private fun buildDocument(
        trackKey: String,
        song: Song,
        rawText: String,
        sourceType: LyricsSourceType,
        sourceLabel: String,
        isInstrumental: Boolean = false,
        fileNameHint: String? = null,
        attributionNote: String? = null
    ): LyricsDocument {
        val parsed = LyricsDocumentParser.parse(
            rawInput = rawText,
            trackDurationMs = song.durationMs,
            fileNameHint = fileNameHint
        )
        val defaultAttribution = when (sourceType) {
            LyricsSourceType.ONLINE_LRCLIB -> "Lyrics provided by LRCLIB (lrclib.net)"
            LyricsSourceType.IMPORTED_TTML, LyricsSourceType.LOCAL_SIDECAR_TTML -> "Local TTML file"
            LyricsSourceType.IMPORTED_WORD_JSON, LyricsSourceType.LOCAL_SIDECAR_JSON -> "Local Word-Timing JSON"
            LyricsSourceType.ALIGNED_LOCAL_CACHE -> "Locally cached word alignment"
            else -> null
        }
        return LyricsDocument(
            trackKey = trackKey,
            title = song.title,
            artist = song.artist,
            rawText = rawText,
            lines = parsed.lines,
            syncType = parsed.syncType,
            sourceType = sourceType,
            sourceLabel = sourceLabel,
            embeddedOffsetMs = parsed.embeddedOffsetMs,
            isInstrumental = isInstrumental,
            formatLabel = parsed.formatLabel,
            attributionNote = attributionNote ?: defaultAttribution,
            alignmentStatus = parsed.alignmentStatus,
            durationValidatedMs = song.durationMs,
            hasBackgroundVocals = parsed.hasBackgroundVocals
        )
    }

    private suspend fun persistEntityPreservingOffset(
        trackKey: String,
        song: Song,
        doc: LyricsDocument,
        isUserEdited: Boolean
    ) {
        val existing = dao.getTrackLyrics(trackKey)
        dao.upsertTrackLyrics(
            TrackLyricsEntity(
                trackKey = trackKey,
                songId = song.id,
                title = song.title,
                artist = song.artist,
                rawLyrics = doc.rawText,
                sourceType = doc.sourceType.name,
                sourceLabel = doc.sourceLabel,
                syncType = doc.syncType.name,
                timingOffsetMs = existing?.timingOffsetMs ?: 0L,
                hasCustomOffset = existing?.hasCustomOffset ?: false,
                isUserEdited = isUserEdited,
                isInstrumental = doc.isInstrumental,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    private fun decodeUtfBytes(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        return when {
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
                String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            else -> String(bytes, Charsets.UTF_8)
        }
    }
}
