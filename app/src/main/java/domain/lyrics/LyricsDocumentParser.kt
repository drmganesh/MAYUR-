package domain.lyrics

/**
 * Unified auto-detecting lyrics document parser router.
 *
 * Dispatch priority:
 * 1. TTML word/syllable synchronized XML (`<tt ...>`)
 * 2. Word-level Karaoke JSON (SingAlongSync / WhisperX schema)
 * 3. Enhanced LRC (`<mm:ss.xx>word`), Standard LRC (`[mm:ss.xx]`), or plain text via [LrcParser]
 *
 * Guarantees:
 * - Strictly distinguishes [LyricsSyncType.WORD_SYNCED], [LyricsSyncType.LINE_SYNCED], and [LyricsSyncType.UNSYNCED]
 * - Never fabricates word timings when only line-level timestamps exist
 * - Optionally validates timestamps against known [trackDurationMs]
 */
object LyricsDocumentParser {

    data class UnifiedParseResult(
        val lines: List<SyncedLyricLine>,
        val syncType: LyricsSyncType,
        val timingQuality: LyricTimingQuality,
        val alignmentStatus: LyricsAlignmentStatus,
        val formatLabel: String,
        val embeddedOffsetMs: Long = 0L,
        val metadata: Map<String, String> = emptyMap(),
        val hasBackgroundVocals: Boolean = false
    )

    fun parse(
        rawInput: String?,
        trackDurationMs: Long = 0L,
        fileNameHint: String? = null
    ): UnifiedParseResult {
        if (rawInput.isNullOrBlank()) {
            return UnifiedParseResult(
                lines = emptyList(),
                syncType = LyricsSyncType.NONE,
                timingQuality = LyricTimingQuality.NONE,
                alignmentStatus = LyricsAlignmentStatus.NONE,
                formatLabel = ""
            )
        }

        val ext = fileNameHint?.substringAfterLast('.', "")?.lowercase().orEmpty()

        val rawResult = when {
            ext == "ttml" || ext == "xml" || TtmlLyricsParser.looksLikeTtml(rawInput) -> {
                val ttml = TtmlLyricsParser.parse(rawInput)
                if (ttml.lines.isNotEmpty()) {
                    UnifiedParseResult(
                        lines = ttml.lines,
                        syncType = ttml.syncType,
                        timingQuality = ttml.timingQuality,
                        alignmentStatus = if (ttml.syncType == LyricsSyncType.WORD_SYNCED) {
                            LyricsAlignmentStatus.USER_IMPORTED
                        } else {
                            LyricsAlignmentStatus.NOT_AVAILABLE
                        },
                        formatLabel = if (ttml.syncType == LyricsSyncType.WORD_SYNCED) "TTML (Word)" else "TTML (Line)",
                        metadata = ttml.metadata,
                        hasBackgroundVocals = ttml.hasBackgroundVocals
                    )
                } else {
                    fallbackToLrc(rawInput)
                }
            }

            ext == "json" || KpoeLyricsParser.looksLikeKpoeJson(rawInput) || WordJsonLyricsParser.looksLikeWordJson(rawInput) -> {
                // 1. Try lossless TTML embedded inside lrc.red song JSON first
                val trimmedJson = rawInput.trimStart().removePrefix("\uFEFF")
                val lrcRedTtml = if (trimmedJson.startsWith("{") && trimmedJson.contains("\"source\"")) {
                    runCatching {
                        val obj = org.json.JSONObject(trimmedJson)
                        val src = obj.optString("source", "")
                        if (TtmlLyricsParser.looksLikeTtml(src)) src else null
                    }.getOrNull()
                } else null

                if (lrcRedTtml != null) {
                    val ttml = TtmlLyricsParser.parse(lrcRedTtml)
                    if (ttml.lines.isNotEmpty()) {
                        return@parse finalizeUnifiedResult(
                            UnifiedParseResult(
                                lines = ttml.lines,
                                syncType = ttml.syncType,
                                timingQuality = ttml.timingQuality,
                                alignmentStatus = if (ttml.syncType == LyricsSyncType.WORD_SYNCED) {
                                    LyricsAlignmentStatus.NONE
                                } else {
                                    LyricsAlignmentStatus.NOT_AVAILABLE
                                },
                                formatLabel = if (ttml.syncType == LyricsSyncType.WORD_SYNCED) "TTML (Word)" else "TTML (Line)",
                                metadata = ttml.metadata,
                                hasBackgroundVocals = ttml.hasBackgroundVocals
                            ),
                            trackDurationMs
                        )
                    }
                }

                // 2. Try YouLyPlus / KPoe v2 JSON (lyricsplus.binimum.org)
                if (KpoeLyricsParser.looksLikeKpoeJson(rawInput)) {
                    val kpoe = KpoeLyricsParser.parse(rawInput)
                    if (kpoe.lines.isNotEmpty()) {
                        return@parse finalizeUnifiedResult(
                            UnifiedParseResult(
                                lines = kpoe.lines,
                                syncType = kpoe.syncType,
                                timingQuality = kpoe.timingQuality,
                                alignmentStatus = if (kpoe.syncType == LyricsSyncType.WORD_SYNCED) {
                                    LyricsAlignmentStatus.NONE
                                } else {
                                    LyricsAlignmentStatus.NOT_AVAILABLE
                                },
                                formatLabel = if (kpoe.syncType == LyricsSyncType.WORD_SYNCED) "KPoe (Word)" else "KPoe (Line)",
                                metadata = kpoe.metadata,
                                hasBackgroundVocals = kpoe.hasBackgroundVocals
                            ),
                            trackDurationMs
                        )
                    }
                }

                // 3. SingAlongSync karaoke.json / WhisperX / lrc.red nested JSON
                val json = WordJsonLyricsParser.parse(rawInput, trackDurationMs)
                if (json.lines.isNotEmpty()) {
                    UnifiedParseResult(
                        lines = json.lines,
                        syncType = json.syncType,
                        timingQuality = json.timingQuality,
                        alignmentStatus = json.alignmentStatus,
                        formatLabel = if (json.syncType == LyricsSyncType.WORD_SYNCED) "Word JSON" else "JSON (Line)",
                        metadata = json.metadata,
                        hasBackgroundVocals = json.lines.any { it.isBackgroundVocal }
                    )
                } else {
                    fallbackToLrc(rawInput)
                }
            }

            else -> fallbackToLrc(rawInput)
        }

        return finalizeUnifiedResult(rawResult, trackDurationMs)
    }

    private fun finalizeUnifiedResult(
        rawResult: UnifiedParseResult,
        trackDurationMs: Long
    ): UnifiedParseResult {
        val validatedLines = validateTimestampsAgainstDuration(rawResult.lines, trackDurationMs)
        val authenticWordSync = validatedLines.any { it.hasWordTiming }
        val finalSyncType = when {
            validatedLines.isEmpty() -> LyricsSyncType.NONE
            authenticWordSync -> LyricsSyncType.WORD_SYNCED
            validatedLines.any { it.isTimed } -> LyricsSyncType.LINE_SYNCED
            else -> LyricsSyncType.UNSYNCED
        }

        return rawResult.copy(
            lines = validatedLines,
            syncType = finalSyncType,
            hasBackgroundVocals = validatedLines.any { it.isBackgroundVocal }
        )
    }

    private fun fallbackToLrc(rawInput: String): UnifiedParseResult {
        val lrc = LrcParser.parse(rawInput)
        val quality = when (lrc.syncType) {
            LyricsSyncType.WORD_SYNCED -> LyricTimingQuality.EXACT_WORD
            LyricsSyncType.LINE_SYNCED -> LyricTimingQuality.LINE_ONLY
            else -> LyricTimingQuality.NONE
        }
        val format = when (lrc.syncType) {
            LyricsSyncType.WORD_SYNCED -> "Enhanced LRC"
            LyricsSyncType.LINE_SYNCED -> "LRC"
            LyricsSyncType.UNSYNCED -> "Plain Text"
            LyricsSyncType.NONE -> ""
        }
        return UnifiedParseResult(
            lines = lrc.lines,
            syncType = lrc.syncType,
            timingQuality = quality,
            alignmentStatus = if (lrc.syncType == LyricsSyncType.WORD_SYNCED) {
                LyricsAlignmentStatus.NONE
            } else {
                LyricsAlignmentStatus.NOT_AVAILABLE
            },
            formatLabel = format,
            embeddedOffsetMs = lrc.embeddedOffsetMs,
            metadata = lrc.metadata,
            hasBackgroundVocals = false
        )
    }

    /**
     * Validates line and word timestamps against track duration (when known > 0):
     * - Drops absurdly out-of-range timed lines only when enough valid lines exist
     * - Clamps end timestamps to track duration
     * - Guarantees each [LyricWord] references its final parent [lineIndex]
     */
    fun validateTimestampsAgainstDuration(
        lines: List<SyncedLyricLine>,
        trackDurationMs: Long
    ): List<SyncedLyricLine> {
        if (lines.isEmpty()) return emptyList()

        val maxAllowedStartMs = if (trackDurationMs > 0L) trackDurationMs + 10_000L else Long.MAX_VALUE
        val filtered = if (trackDurationMs > 0L && lines.first().isTimed) {
            val inRange = lines.filter { it.startTimeMs <= maxAllowedStartMs }
            if (inRange.isNotEmpty()) inRange else lines
        } else {
            lines
        }

        return filtered.mapIndexed { idx, line ->
            val clampedEnd = if (line.isTimed && trackDurationMs > 0L) {
                line.endTimeMs.coerceAtMost(trackDurationMs).coerceAtLeast(line.startTimeMs)
            } else {
                line.endTimeMs
            }

            val updatedWords = if (line.words.isNotEmpty()) {
                line.words.map { w ->
                    val safeStart = w.startTimeMs.coerceAtLeast(0L).let {
                        if (trackDurationMs > 0L) it.coerceAtMost(trackDurationMs) else it
                    }
                    val safeEnd = w.endTimeMs.coerceAtLeast(safeStart).let {
                        if (trackDurationMs > 0L) it.coerceAtMost(trackDurationMs).coerceAtLeast(safeStart) else it
                    }
                    w.copy(startTimeMs = safeStart, endTimeMs = safeEnd, lineIndex = idx)
                }
            } else {
                emptyList()
            }

            line.copy(
                index = idx,
                endTimeMs = clampedEnd,
                words = updatedWords
            )
        }
    }
}
