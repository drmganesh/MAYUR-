package domain.lyrics

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToLong

/**
 * Native pure-Kotlin parser for YouLyPlus / KPoe v2 JSON lyrics payloads
 * (e.g., https://lyricsplus.binimum.org/v2/lyrics/get).
 *
 * Adapted from `convertKPoeLyrics` in binimum/am-lyrics (MPL-2.0):
 * https://github.com/binimum/am-lyrics
 *
 * Key behaviors:
 * - Strictly distinguishes `type: "Word"` / `"Syllable"` from `type: "Line"`.
 *   Never fabricates word timings when `type == "Line"` or `syllabus` is absent.
 * - Preserves syllable joining: a syllable whose `text` ends with whitespace marks a word boundary;
 *   a syllable without trailing whitespace (e.g., `"e"` followed by `"nough"`) joins smoothly into
 *   one word while retaining independent syllable timing.
 * - Extracts overlapping background vocals (`isBackground == true`) into separate
 *   `SyncedLyricLine(isBackgroundVocal = true)` entries sorted alongside primary lines.
 * - Maps `element.songPartIndex` via `metadata.songParts` (or direct `element.songPart`).
 */
object KpoeLyricsParser {

    private const val MAX_INPUT_CHARS = 1024 * 1024
    private const val DEFAULT_FINAL_LINE_MS = 4_000L

    data class ParseResult(
        val lines: List<SyncedLyricLine>,
        val syncType: LyricsSyncType,
        val timingQuality: LyricTimingQuality,
        val metadata: Map<String, String>,
        val hasBackgroundVocals: Boolean
    )

    fun looksLikeKpoeJson(rawInput: String?): Boolean {
        if (rawInput.isNullOrBlank()) return false
        val trimmed = rawInput.trimStart().removePrefix("\uFEFF")
        if (!trimmed.startsWith("{")) return false
        val head = trimmed.take(4096)
        return head.contains("\"syllabus\"", ignoreCase = true) ||
            head.contains("\"KpoeTools\"", ignoreCase = true) ||
            (head.contains("\"lyrics\"", ignoreCase = true) &&
                head.contains("\"type\"", ignoreCase = true) &&
                (head.contains("\"Word\"", ignoreCase = true) ||
                    head.contains("\"Syllable\"", ignoreCase = true) ||
                    head.contains("\"Line\"", ignoreCase = true)))
    }

    fun parse(rawInput: String?): ParseResult {
        if (rawInput.isNullOrBlank()) {
            return ParseResult(emptyList(), LyricsSyncType.NONE, LyricTimingQuality.NONE, emptyMap(), false)
        }
        val bounded = if (rawInput.length > MAX_INPUT_CHARS) rawInput.substring(0, MAX_INPUT_CHARS) else rawInput
        val trimmed = bounded.trim().removePrefix("\uFEFF")
        return try {
            val root = JSONObject(trimmed)
            parseObject(root)
        } catch (_: Exception) {
            ParseResult(emptyList(), LyricsSyncType.NONE, LyricTimingQuality.NONE, emptyMap(), false)
        }
    }

    fun parseObject(root: JSONObject): ParseResult {
        val rawLyrics: JSONArray = root.optJSONArray("lyrics")
            ?: root.optJSONObject("data")?.optJSONArray("lyrics")
            ?: root.optJSONArray("data")
            ?: return ParseResult(emptyList(), LyricsSyncType.NONE, LyricTimingQuality.NONE, emptyMap(), false)

        if (rawLyrics.length() == 0) {
            return ParseResult(emptyList(), LyricsSyncType.NONE, LyricTimingQuality.NONE, emptyMap(), false)
        }

        val typeRaw = root.optString("type", "").trim()
        val isExplicitLineType = typeRaw.equals("line", ignoreCase = true)
        val isSyllableType = typeRaw.equals("syllable", ignoreCase = true)

        val metadata = mutableMapOf<String, String>()
        val metaObj = root.optJSONObject("metadata")
        val songPartNames = mutableListOf<String>()
        if (metaObj != null) {
            listOf("source", "sourceUrl", "title", "artist", "album", "language", "totalDuration").forEach { key ->
                val v = metaObj.optString(key, "").takeIf { it.isNotBlank() && it != "null" }
                if (v != null) metadata[key] = v
            }
            val songPartsArr = metaObj.optJSONArray("songParts")
            if (songPartsArr != null) {
                for (pIdx in 0 until songPartsArr.length()) {
                    val name = songPartsArr.optJSONObject(pIdx)?.optString("name", "").orEmpty().trim()
                    songPartNames.add(name)
                }
            }
        }
        if (typeRaw.isNotEmpty()) metadata["type"] = typeRaw

        val parsedLines = mutableListOf<SyncedLyricLine>()
        var anyWordTiming = false
        var anySyllableSplit = false
        var anyBgVocals = false

        val safeCount = rawLyrics.length().coerceAtMost(2_000)
        for (i in 0 until safeCount) {
            val entry = rawLyrics.optJSONObject(i) ?: continue
            val lineText = entry.optString("text", "").trim()
            val lineStart = toMilliseconds(entry.opt("time"), fallback = -1L)
            if (lineStart < 0L) continue
            val lineDuration = toMilliseconds(entry.opt("duration"), fallback = 0L)
            val explicitEnd = toMilliseconds(entry.opt("endTime"), fallback = -1L)
            val lineEnd = when {
                explicitEnd >= lineStart -> explicitEnd
                lineDuration > 0L -> lineStart + lineDuration
                else -> lineStart + DEFAULT_FINAL_LINE_MS
            }

            val elementObj = entry.optJSONObject("element")
            val singer = elementObj?.optString("singer", "")?.takeIf { it.isNotBlank() && it != "null" }
            val songPart = elementObj?.optString("songPart", "")?.takeIf { it.isNotBlank() && it != "null" }
                ?: elementObj?.let { el ->
                    if (el.has("songPartIndex") && !el.isNull("songPartIndex")) {
                        val idx = el.optInt("songPartIndex", -1)
                        songPartNames.getOrNull(idx)?.takeIf { it.isNotBlank() }
                    } else null
                }

            val syllabusArr = entry.optJSONArray("syllabus") ?: entry.optJSONArray("words")
            val mainWords = mutableListOf<LyricWord>()
            val bgWords = mutableListOf<LyricWord>()

            if (!isExplicitLineType && syllabusArr != null && syllabusArr.length() > 0) {
                val safeSylCount = syllabusArr.length().coerceAtMost(250)
                for (sIdx in 0 until safeSylCount) {
                    val syl = syllabusArr.optJSONObject(sIdx) ?: continue
                    val rawSylText = syl.optString("text", "")
                    val trimmedSylText = rawSylText.trim()
                    if (trimmedSylText.isEmpty()) {
                        // Attach standalone whitespace onto the previous word in the matching bucket
                        val target = if (syl.optBoolean("isBackground", false)) bgWords else mainWords
                        if (rawSylText.any { it.isWhitespace() } && target.isNotEmpty()) {
                            val last = target.lastIndex
                            target[last] = target[last].copy(trailingWhitespace = " ")
                        }
                        continue
                    }

                    val sylStart = toMilliseconds(syl.opt("time"), fallback = lineStart).coerceAtLeast(0L)
                    val sylDuration = toMilliseconds(syl.opt("duration"), fallback = 0L)
                    val sylExplicitEnd = toMilliseconds(syl.opt("endTime"), fallback = -1L)
                    val sylEnd = when {
                        sylExplicitEnd > sylStart -> sylExplicitEnd
                        sylDuration > 0L -> sylStart + sylDuration
                        safeSylCount == 1 -> lineEnd.coerceAtLeast(sylStart)
                        else -> sylStart
                    }
                    val isBg = syl.optBoolean("isBackground", false)
                    val hasTrailingSpace = rawSylText.lastOrNull()?.isWhitespace() == true
                    val hasLeadingSpace = rawSylText.firstOrNull()?.isWhitespace() == true
                    val isPartFlag = syl.optBoolean("part", false)

                    val target = if (isBg) bgWords else mainWords
                    if (hasLeadingSpace && target.isNotEmpty()) {
                        val last = target.lastIndex
                        target[last] = target[last].copy(trailingWhitespace = " ")
                    }
                    val trailing = if (hasTrailingSpace) " " else ""
                    if (!hasTrailingSpace && sIdx < safeSylCount - 1) {
                        // Joined syllable inside a single word (e.g. "e" + "nough")
                        anySyllableSplit = true
                    } else if (isPartFlag) {
                        anySyllableSplit = true
                    }

                    target.add(
                        LyricWord(
                            startTimeMs = sylStart,
                            endTimeMs = sylEnd,
                            text = trimmedSylText,
                            isBackgroundVocal = isBg,
                            trailingWhitespace = trailing
                        )
                    )
                }
            }

            // Determine whether we have genuine word-level timing (more than 1 token or non-trivial duration)
            val mainHasWords = !isExplicitLineType && mainWords.isNotEmpty()
            val bgHasWords = !isExplicitLineType && bgWords.isNotEmpty()
            val effectiveMainText = lineText.ifBlank {
                mainWords.joinToString(separator = "") { it.displayText }.trim()
            }

            if (effectiveMainText.isNotEmpty()) {
                val sanitizedMain = if (mainHasWords) {
                    sanitizeSyllables(mainWords, lineStart, lineEnd, isBg = false)
                } else {
                    emptyList()
                }
                if (sanitizedMain.isNotEmpty()) anyWordTiming = true
                parsedLines.add(
                    SyncedLyricLine(
                        index = parsedLines.size,
                        startTimeMs = lineStart,
                        endTimeMs = lineEnd,
                        text = effectiveMainText,
                        words = sanitizedMain,
                        agent = singer,
                        isBackgroundVocal = false,
                        timingQuality = when {
                            sanitizedMain.isNotEmpty() && (isSyllableType || anySyllableSplit) -> LyricTimingQuality.SYLLABLE
                            sanitizedMain.isNotEmpty() -> LyricTimingQuality.EXACT_WORD
                            else -> LyricTimingQuality.LINE_ONLY
                        },
                        songPart = songPart
                    )
                )
            }

            if (bgWords.isNotEmpty()) {
                anyBgVocals = true
                val bgText = bgWords.joinToString(separator = "") { it.displayText }.trim()
                val bgStart = bgWords.minOf { it.startTimeMs }.coerceAtLeast(0L)
                val bgEnd = bgWords.maxOf { it.endTimeMs }.coerceAtLeast(bgStart)
                val sanitizedBg = if (bgHasWords) {
                    sanitizeSyllables(bgWords, bgStart, bgEnd, isBg = true)
                } else {
                    emptyList()
                }
                if (sanitizedBg.isNotEmpty()) anyWordTiming = true
                if (bgText.isNotEmpty()) {
                    parsedLines.add(
                        SyncedLyricLine(
                            index = parsedLines.size,
                            startTimeMs = bgStart,
                            endTimeMs = bgEnd,
                            text = bgText,
                            words = sanitizedBg,
                            agent = singer,
                            isBackgroundVocal = true,
                            timingQuality = if (sanitizedBg.isNotEmpty()) {
                                if (isSyllableType || anySyllableSplit) LyricTimingQuality.SYLLABLE else LyricTimingQuality.EXACT_WORD
                            } else {
                                LyricTimingQuality.LINE_ONLY
                            },
                            songPart = songPart
                        )
                    )
                }
            }
        }

        if (parsedLines.isEmpty()) {
            return ParseResult(emptyList(), LyricsSyncType.NONE, LyricTimingQuality.NONE, metadata, false)
        }

        val sorted = parsedLines.sortedWith(
            compareBy<SyncedLyricLine> { it.startTimeMs }.thenBy { if (it.isBackgroundVocal) 1 else 0 }
        ).mapIndexed { idx, line ->
            line.copy(
                index = idx,
                words = line.words.map { w -> w.copy(lineIndex = idx) }
            )
        }

        val syncType = if (anyWordTiming) LyricsSyncType.WORD_SYNCED else LyricsSyncType.LINE_SYNCED
        val quality = when {
            anyWordTiming && (isSyllableType || anySyllableSplit) -> LyricTimingQuality.SYLLABLE
            anyWordTiming -> LyricTimingQuality.EXACT_WORD
            else -> LyricTimingQuality.LINE_ONLY
        }
        return ParseResult(sorted, syncType, quality, metadata, anyBgVocals)
    }

    private fun sanitizeSyllables(
        words: List<LyricWord>,
        lineStartMs: Long,
        lineEndMs: Long,
        isBg: Boolean
    ): List<LyricWord> {
        if (words.isEmpty()) return emptyList()
        val sorted = words.sortedBy { it.startTimeMs }
        return sorted.mapIndexed { idx, word ->
            val safeStart = word.startTimeMs.coerceAtLeast(0L)
            val nextStart = sorted.getOrNull(idx + 1)?.startTimeMs
            val safeEnd = when {
                word.endTimeMs > safeStart -> word.endTimeMs
                nextStart != null && nextStart > safeStart -> nextStart
                lineEndMs > safeStart -> lineEndMs
                else -> safeStart + 120L
            }
            val trailing = if (idx == sorted.lastIndex) "" else word.trailingWhitespace.take(1)
            word.copy(
                startTimeMs = safeStart,
                endTimeMs = safeEnd.coerceAtLeast(safeStart),
                isBackgroundVocal = isBg,
                trailingWhitespace = trailing
            )
        }
    }

    private fun toMilliseconds(raw: Any?, fallback: Long): Long {
        if (raw == null || raw === JSONObject.NULL) return fallback
        val num = when (raw) {
            is Number -> raw.toDouble()
            is String -> raw.trim().toDoubleOrNull() ?: return fallback
            else -> return fallback
        }
        if (num.isNaN() || num.isInfinite() || num < 0.0) return fallback
        // Match am-lyrics KPoe logic: fractional numbers are seconds, whole integers are milliseconds
        return if (num % 1.0 != 0.0) {
            (num * 1000.0).roundToLong()
        } else {
            num.roundToLong()
        }
    }
}
