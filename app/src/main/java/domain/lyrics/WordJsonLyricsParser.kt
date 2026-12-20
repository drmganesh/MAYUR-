package domain.lyrics

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToLong

/**
 * Native Kotlin parser for word-level Karaoke JSON inspired by SingAlongSync & WhisperX output schemas.
 *
 * Supported schemas:
 * 1. `{ "lines": [ { "start": 1.2, "end": 4.5, "text": "...", "words": [ { "word": "...", "start": 1.2, "end": 1.5, "confidence": 0.94 } ] } ] }`
 * 2. `{ "segments": [ ... ] }` (WhisperX forced-alignment JSON)
 * 3. `{ "words": [ { "word": "...", "start": ..., "end": ... } ] }` (flat aligned word stream)
 * 4. Top-level array `[ { "start": ..., "end": ..., "text": "...", "words": [...] } ]`
 *
 * Automatically distinguishes seconds vs milliseconds, validates monotone ordering, preserves punctuation,
 * and gracefully falls back to [LyricsSyncType.LINE_SYNCED] if word confidence is below [MIN_WORD_CONFIDENCE].
 */
object WordJsonLyricsParser {

    const val MIN_WORD_CONFIDENCE: Float = 0.45f
    private const val MAX_INPUT_CHARS = 1024 * 1024
    private const val DEFAULT_FINAL_LINE_MS = 4_000L
    private const val DEFAULT_WORD_MS = 350L
    private const val FLAT_WORD_LINE_GAP_MS = 950L
    private const val FLAT_WORD_MAX_PER_LINE = 10

    data class ParseResult(
        val lines: List<SyncedLyricLine>,
        val syncType: LyricsSyncType,
        val timingQuality: LyricTimingQuality,
        val alignmentStatus: LyricsAlignmentStatus,
        val metadata: Map<String, String>
    )

    fun looksLikeWordJson(rawInput: String?): Boolean {
        if (rawInput.isNullOrBlank()) return false
        val trimmed = rawInput.trimStart().removePrefix("\uFEFF")
        if (!(trimmed.startsWith("{") || trimmed.startsWith("["))) return false
        val head = trimmed.take(8192)
        return head.contains("\"words\"", ignoreCase = true) ||
            head.contains("\"lines\"", ignoreCase = true) ||
            head.contains("\"segments\"", ignoreCase = true) ||
            head.contains("\"syllabus\"", ignoreCase = true) ||
            head.contains("\"startTimeMs\"", ignoreCase = true) ||
            (head.contains("\"line\"", ignoreCase = true) && head.contains("\"start\"", ignoreCase = true))
    }

    fun parse(rawInput: String?, trackDurationMs: Long = 0L): ParseResult {
        if (rawInput.isNullOrBlank()) {
            return ParseResult(emptyList(), LyricsSyncType.NONE, LyricTimingQuality.NONE, LyricsAlignmentStatus.NONE, emptyMap())
        }
        val bounded = if (rawInput.length > MAX_INPUT_CHARS) rawInput.substring(0, MAX_INPUT_CHARS) else rawInput
        val trimmed = bounded.trim().removePrefix("\uFEFF")

        return try {
            val metadata = mutableMapOf<String, String>()
            var explicitUnit: String? = null
            val lineArray: JSONArray?
            val flatWordsArray: JSONArray?

            if (trimmed.startsWith("[")) {
                lineArray = JSONArray(trimmed)
                flatWordsArray = null
            } else {
                val root = JSONObject(trimmed)
                // Handle lrc.red song JSON: { "level": "word", "lyrics": { "sync": "word", "lines": [...] }, "source": "<tt>..." }
                val nestedLyricsObj = root.optJSONObject("lyrics")
                if (nestedLyricsObj != null && nestedLyricsObj.optJSONArray("lines") != null) {
                    return parseLrcRedSongObject(root, nestedLyricsObj, trackDurationMs)
                }
                listOf("title", "artist", "album", "source", "model", "provider", "unit", "timeUnit").forEach { key ->
                    val v = root.optString(key, "").takeIf { it.isNotBlank() && it != "null" }
                    if (v != null) metadata[key] = v
                }
                explicitUnit = metadata["unit"] ?: metadata["timeUnit"]
                lineArray = root.optJSONArray("lines") ?: root.optJSONArray("segments")
                flatWordsArray = if (lineArray == null) root.optJSONArray("words") else null
            }

            if (lineArray != null) {
                parseLineArray(lineArray, explicitUnit, trackDurationMs, metadata)
            } else if (flatWordsArray != null) {
                parseFlatWordsArray(flatWordsArray, explicitUnit, trackDurationMs, metadata)
            } else {
                ParseResult(emptyList(), LyricsSyncType.NONE, LyricTimingQuality.NONE, LyricsAlignmentStatus.NONE, metadata)
            }
        } catch (_: Exception) {
            ParseResult(emptyList(), LyricsSyncType.NONE, LyricTimingQuality.NONE, LyricsAlignmentStatus.NONE, emptyMap())
        }
    }

    /**
     * Parses lrc.red `/s/{isrc}.song.json` structured format (adapted from binimum/am-lyrics MPL-2.0):
     * `lyrics.lines[].words` is an array of words, where each word is an array of timed syllables.
     */
    fun parseLrcRedSongObject(
        root: JSONObject,
        lyricsObj: JSONObject,
        trackDurationMs: Long = 0L
    ): ParseResult {
        val entries = lyricsObj.optJSONArray("lines")
            ?: return ParseResult(emptyList(), LyricsSyncType.NONE, LyricTimingQuality.NONE, LyricsAlignmentStatus.NONE, emptyMap())

        val metadata = mutableMapOf<String, String>()
        listOf("id", "title", "artist", "album", "language", "level").forEach { key ->
            val v = root.optString(key, "").takeIf { it.isNotBlank() && it != "null" }
            if (v != null) metadata[key] = v
        }
        val isWordSync = lyricsObj.optString("sync", "").equals("word", ignoreCase = true) ||
            root.optString("level", "").equals("word", ignoreCase = true)

        val parsedLines = mutableListOf<SyncedLyricLine>()
        var anyWordTimed = false
        var anySyllableSplit = false

        val safeCount = entries.length().coerceAtMost(2_000)
        for (i in 0 until safeCount) {
            val obj = entries.optJSONObject(i) ?: continue
            val text = obj.optString("text", "").trim()
            if (text.isEmpty()) continue

            val startSec = obj.optDouble("begin", Double.NaN)
            if (startSec.isNaN() || startSec < 0.0) continue
            val lineStart = (startSec * 1000.0).roundToLong()
            val endSec = obj.optDouble("end", Double.NaN)
            val lineEnd = if (!endSec.isNaN() && endSec >= startSec) {
                (endSec * 1000.0).roundToLong()
            } else {
                lineStart + DEFAULT_FINAL_LINE_MS
            }
            val voice = obj.optString("voice", "").takeIf { it.isNotBlank() && it != "null" }
            val songPart = obj.optString("part", "").takeIf { it.isNotBlank() && it != "null" }

            val wordsArr = obj.optJSONArray("words")
            val mainWords = if (isWordSync && wordsArr != null && wordsArr.length() > 0) {
                val (parsed, hadSplit) = parseLrcRedNestedWords(wordsArr, lineStart, lineEnd, isBg = false)
                if (hadSplit) anySyllableSplit = true
                parsed
            } else {
                emptyList()
            }
            if (mainWords.isNotEmpty()) anyWordTimed = true

            parsedLines.add(
                SyncedLyricLine(
                    index = parsedLines.size,
                    startTimeMs = lineStart,
                    endTimeMs = lineEnd,
                    text = text,
                    words = mainWords,
                    agent = voice,
                    isBackgroundVocal = false,
                    timingQuality = when {
                        mainWords.isNotEmpty() && anySyllableSplit -> LyricTimingQuality.SYLLABLE
                        mainWords.isNotEmpty() -> LyricTimingQuality.EXACT_WORD
                        else -> LyricTimingQuality.LINE_ONLY
                    },
                    songPart = songPart
                )
            )

            // Parse optional overlapping background vocal object (`bg`)
            val bgObj = obj.optJSONObject("bg")
            if (bgObj != null) {
                val bgText = bgObj.optString("text", "").trim()
                val bgStartSec = bgObj.optDouble("begin", Double.NaN)
                if (bgText.isNotEmpty() && !bgStartSec.isNaN() && bgStartSec >= 0.0) {
                    val bgStart = (bgStartSec * 1000.0).roundToLong()
                    val bgEndSec = bgObj.optDouble("end", Double.NaN)
                    val bgEnd = if (!bgEndSec.isNaN() && bgEndSec >= bgStartSec) {
                        (bgEndSec * 1000.0).roundToLong()
                    } else {
                        lineEnd.coerceAtLeast(bgStart)
                    }
                    val bgWordsArr = bgObj.optJSONArray("words")
                    val bgWords = if (isWordSync && bgWordsArr != null && bgWordsArr.length() > 0) {
                        val (parsed, hadSplit) = parseLrcRedNestedWords(bgWordsArr, bgStart, bgEnd, isBg = true)
                        if (hadSplit) anySyllableSplit = true
                        parsed
                    } else {
                        emptyList()
                    }
                    if (bgWords.isNotEmpty()) anyWordTimed = true
                    parsedLines.add(
                        SyncedLyricLine(
                            index = parsedLines.size,
                            startTimeMs = bgStart,
                            endTimeMs = bgEnd,
                            text = bgText,
                            words = bgWords,
                            agent = voice,
                            isBackgroundVocal = true,
                            timingQuality = when {
                                bgWords.isNotEmpty() && anySyllableSplit -> LyricTimingQuality.SYLLABLE
                                bgWords.isNotEmpty() -> LyricTimingQuality.EXACT_WORD
                                else -> LyricTimingQuality.LINE_ONLY
                            },
                            songPart = songPart
                        )
                    )
                }
            }
        }

        if (parsedLines.isEmpty()) {
            return ParseResult(emptyList(), LyricsSyncType.NONE, LyricTimingQuality.NONE, LyricsAlignmentStatus.NONE, metadata)
        }

        val sorted = parsedLines.sortedWith(
            compareBy<SyncedLyricLine> { it.startTimeMs }.thenBy { if (it.isBackgroundVocal) 1 else 0 }
        ).mapIndexed { idx, line ->
            line.copy(
                index = idx,
                words = line.words.map { w -> w.copy(lineIndex = idx) }
            )
        }

        val syncType = if (anyWordTimed) LyricsSyncType.WORD_SYNCED else LyricsSyncType.LINE_SYNCED
        val quality = when {
            anyWordTimed && anySyllableSplit -> LyricTimingQuality.SYLLABLE
            anyWordTimed -> LyricTimingQuality.EXACT_WORD
            else -> LyricTimingQuality.LINE_ONLY
        }
        return ParseResult(sorted, syncType, quality, LyricsAlignmentStatus.NONE, metadata)
    }

    private fun parseLrcRedNestedWords(
        wordsArr: JSONArray,
        lineStartMs: Long,
        lineEndMs: Long,
        isBg: Boolean
    ): Pair<List<LyricWord>, Boolean> {
        val result = mutableListOf<LyricWord>()
        var hadSyllableSplit = false
        val safeWordCount = wordsArr.length().coerceAtMost(200)
        for (wIdx in 0 until safeWordCount) {
            val syllableArr = wordsArr.optJSONArray(wIdx) ?: continue
            val sylCount = syllableArr.length().coerceAtMost(30)
            if (sylCount > 1) hadSyllableSplit = true
            for (sIdx in 0 until sylCount) {
                val sylObj = syllableArr.optJSONObject(sIdx) ?: continue
                val text = sylObj.optString("text", "")
                if (text.isEmpty()) continue
                val beginSec = sylObj.optDouble("begin", Double.NaN)
                if (beginSec.isNaN() || beginSec < 0.0) continue
                val startMs = (beginSec * 1000.0).roundToLong()
                val endSec = sylObj.optDouble("end", Double.NaN)
                val endMs = if (!endSec.isNaN() && endSec >= beginSec) {
                    (endSec * 1000.0).roundToLong()
                } else {
                    startMs
                }
                val isLastSyllableInWord = sIdx == sylCount - 1
                val isLastWordInLine = wIdx == safeWordCount - 1
                val trailing = if (isLastSyllableInWord && !isLastWordInLine) " " else ""
                result.add(
                    LyricWord(
                        startTimeMs = startMs,
                        endTimeMs = endMs.coerceAtLeast(startMs),
                        text = text,
                        isBackgroundVocal = isBg,
                        trailingWhitespace = trailing
                    )
                )
            }
        }
        if (result.isEmpty()) return emptyList<LyricWord>() to false
        val sorted = result.sortedBy { it.startTimeMs }
        val sanitized = sorted.mapIndexed { idx, w ->
            val nextStart = sorted.getOrNull(idx + 1)?.startTimeMs
            val safeEnd = when {
                w.endTimeMs > w.startTimeMs -> w.endTimeMs
                nextStart != null && nextStart > w.startTimeMs -> nextStart
                lineEndMs > w.startTimeMs -> lineEndMs
                else -> w.startTimeMs + 100L
            }
            val trailing = if (idx == sorted.lastIndex) "" else w.trailingWhitespace
            w.copy(startTimeMs = w.startTimeMs.coerceAtLeast(0L), endTimeMs = safeEnd, trailingWhitespace = trailing)
        }
        return sanitized to hadSyllableSplit
    }

    private fun parseLineArray(
        arr: JSONArray,
        explicitUnit: String?,
        trackDurationMs: Long,
        metadata: Map<String, String>
    ): ParseResult {
        if (arr.length() == 0) {
            return ParseResult(emptyList(), LyricsSyncType.NONE, LyricTimingQuality.NONE, LyricsAlignmentStatus.NONE, metadata)
        }

        val unitMultiplier = detectUnitMultiplier(arr, explicitUnit, trackDurationMs)
        val parsedLines = mutableListOf<SyncedLyricLine>()
        var anyWordTiming = false
        var hadLowConfidenceFallback = false
        val allConfidences = mutableListOf<Float>()

        val safeCount = arr.length().coerceAtMost(2_000)
        for (i in 0 until safeCount) {
            val obj = arr.optJSONObject(i) ?: continue
            val lineStart = readTimestampMs(obj, MS_START_KEYS, GENERIC_START_KEYS, unitMultiplier)
            val lineEnd = readTimestampMs(obj, MS_END_KEYS, GENERIC_END_KEYS, unitMultiplier)
            val isBg = obj.optBoolean("isBackground", obj.optBoolean("isBackgroundVocal", false))
            val agent = obj.optString("agent", obj.optString("speaker", "")).takeIf { it.isNotBlank() && it != "null" }
            val songPart = obj.optString("songPart", obj.optString("section", "")).takeIf { it.isNotBlank() && it != "null" }
            val rawWordsArr = obj.optJSONArray("words")
            val rawText = obj.optString("text", obj.optString("line", "")).trim()

            val words = if (rawWordsArr != null && rawWordsArr.length() > 0) {
                parseWords(rawWordsArr, unitMultiplier, lineIndex = i, isBg = isBg)
            } else {
                emptyList()
            }

            val finalText = rawText.ifBlank {
                words.joinToString(separator = "") { it.displayText }.trim()
            }
            if (finalText.isBlank()) continue

            val startMs = lineStart ?: words.firstOrNull()?.startTimeMs ?: continue
            if (startMs < 0L) continue
            val endMs = (lineEnd ?: words.lastOrNull()?.endTimeMs ?: (startMs + DEFAULT_FINAL_LINE_MS))
                .coerceAtLeast(startMs)

            // Confidence check: downgrade line cleanly if average alignment confidence is too low
            val lineConfidences = words.mapNotNull { it.confidence }
            allConfidences.addAll(lineConfidences)
            val avgLineConf = if (lineConfidences.isNotEmpty()) lineConfidences.average().toFloat() else null
            val useWords = words.isNotEmpty() && (avgLineConf == null || avgLineConf >= MIN_WORD_CONFIDENCE)
            if (words.isNotEmpty() && !useWords) {
                hadLowConfidenceFallback = true
            }
            if (useWords) anyWordTiming = true

            val sanitizedWords = if (useWords) sanitizeWordList(words, startMs, endMs, isBg) else emptyList()
            parsedLines.add(
                SyncedLyricLine(
                    index = i,
                    startTimeMs = startMs,
                    endTimeMs = endMs,
                    text = finalText,
                    words = sanitizedWords,
                    agent = agent,
                    isBackgroundVocal = isBg,
                    timingQuality = when {
                        sanitizedWords.isNotEmpty() && avgLineConf != null -> LyricTimingQuality.ESTIMATED_ALIGNMENT
                        sanitizedWords.isNotEmpty() -> LyricTimingQuality.EXACT_WORD
                        else -> LyricTimingQuality.LINE_ONLY
                    },
                    songPart = songPart
                )
            )
        }

        if (parsedLines.isEmpty()) {
            return ParseResult(emptyList(), LyricsSyncType.NONE, LyricTimingQuality.NONE, LyricsAlignmentStatus.NONE, metadata)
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
            anyWordTiming && allConfidences.isNotEmpty() -> LyricTimingQuality.ESTIMATED_ALIGNMENT
            anyWordTiming -> LyricTimingQuality.EXACT_WORD
            else -> LyricTimingQuality.LINE_ONLY
        }
        val alignmentStatus = when {
            hadLowConfidenceFallback && !anyWordTiming -> LyricsAlignmentStatus.LOW_CONFIDENCE_FALLBACK
            anyWordTiming -> LyricsAlignmentStatus.USER_IMPORTED
            else -> LyricsAlignmentStatus.NOT_AVAILABLE
        }

        return ParseResult(sorted, syncType, quality, alignmentStatus, metadata)
    }

    private fun parseFlatWordsArray(
        arr: JSONArray,
        explicitUnit: String?,
        trackDurationMs: Long,
        metadata: Map<String, String>
    ): ParseResult {
        if (arr.length() == 0) {
            return ParseResult(emptyList(), LyricsSyncType.NONE, LyricTimingQuality.NONE, LyricsAlignmentStatus.NONE, metadata)
        }
        val unitMultiplier = detectUnitMultiplier(arr, explicitUnit, trackDurationMs)
        val rawWords = parseWords(arr, unitMultiplier, lineIndex = 0, isBg = false)
        if (rawWords.isEmpty()) {
            return ParseResult(emptyList(), LyricsSyncType.NONE, LyricTimingQuality.NONE, LyricsAlignmentStatus.NONE, metadata)
        }

        val grouped = mutableListOf<MutableList<LyricWord>>()
        var currentGroup = mutableListOf<LyricWord>()
        for (word in rawWords.sortedBy { it.startTimeMs }) {
            val prev = currentGroup.lastOrNull()
            val shouldBreak = prev != null && (
                (word.startTimeMs - prev.endTimeMs) > FLAT_WORD_LINE_GAP_MS ||
                    currentGroup.size >= FLAT_WORD_MAX_PER_LINE ||
                    prev.text.endsWith(".") || prev.text.endsWith("?") || prev.text.endsWith("!")
                )
            if (shouldBreak) {
                grouped.add(currentGroup)
                currentGroup = mutableListOf()
            }
            currentGroup.add(word)
        }
        if (currentGroup.isNotEmpty()) grouped.add(currentGroup)

        val confidences = rawWords.mapNotNull { it.confidence }
        val avgConf = if (confidences.isNotEmpty()) confidences.average().toFloat() else null
        val keepWords = avgConf == null || avgConf >= MIN_WORD_CONFIDENCE

        val lines = grouped.mapIndexed { idx, group ->
            val startMs = group.first().startTimeMs
            val endMs = group.last().endTimeMs.coerceAtLeast(startMs)
            val sanitized = if (keepWords) {
                sanitizeWordList(group, startMs, endMs, isBg = false).map { it.copy(lineIndex = idx) }
            } else {
                emptyList()
            }
            val text = group.joinToString(separator = " ") { it.text }.trim()
            SyncedLyricLine(
                index = idx,
                startTimeMs = startMs,
                endTimeMs = endMs,
                text = text,
                words = sanitized,
                timingQuality = when {
                    sanitized.isNotEmpty() && confidences.isNotEmpty() -> LyricTimingQuality.ESTIMATED_ALIGNMENT
                    sanitized.isNotEmpty() -> LyricTimingQuality.EXACT_WORD
                    else -> LyricTimingQuality.LINE_ONLY
                }
            )
        }

        return ParseResult(
            lines = lines,
            syncType = if (keepWords) LyricsSyncType.WORD_SYNCED else LyricsSyncType.LINE_SYNCED,
            timingQuality = if (keepWords) LyricTimingQuality.ESTIMATED_ALIGNMENT else LyricTimingQuality.LINE_ONLY,
            alignmentStatus = if (keepWords) LyricsAlignmentStatus.USER_IMPORTED else LyricsAlignmentStatus.LOW_CONFIDENCE_FALLBACK,
            metadata = metadata
        )
    }

    private fun parseWords(
        arr: JSONArray,
        unitMultiplier: Double,
        lineIndex: Int,
        isBg: Boolean
    ): List<LyricWord> {
        val result = mutableListOf<LyricWord>()
        val safeCount = arr.length().coerceAtMost(200)
        for (j in 0 until safeCount) {
            val wObj = arr.optJSONObject(j) ?: continue
            val rawWord = wObj.optString("word", wObj.optString("text", "")).trim()
            if (rawWord.isEmpty()) continue
            val startMs = readTimestampMs(wObj, MS_START_KEYS, GENERIC_START_KEYS, unitMultiplier) ?: continue
            if (startMs < 0L) continue
            val endMs = (readTimestampMs(wObj, MS_END_KEYS, GENERIC_END_KEYS, unitMultiplier)
                ?: (startMs + DEFAULT_WORD_MS)).coerceAtLeast(startMs)
            val confidence = readConfidence(wObj)
            val wordBg = isBg || wObj.optBoolean("isBackground", wObj.optBoolean("isBackgroundVocal", false))
            result.add(
                LyricWord(
                    startTimeMs = startMs,
                    endTimeMs = endMs,
                    text = rawWord,
                    lineIndex = lineIndex,
                    confidence = confidence,
                    isBackgroundVocal = wordBg,
                    trailingWhitespace = if (j < safeCount - 1) " " else ""
                )
            )
        }
        return result
    }

    private fun sanitizeWordList(
        words: List<LyricWord>,
        lineStartMs: Long,
        lineEndMs: Long,
        isBg: Boolean
    ): List<LyricWord> {
        if (words.isEmpty()) return emptyList()
        val sorted = words.sortedBy { it.startTimeMs }
        return sorted.mapIndexed { idx, word ->
            val safeStart = word.startTimeMs.coerceAtLeast(0L).coerceAtMost(maxOf(lineStartMs, lineEndMs))
            val nextStart = sorted.getOrNull(idx + 1)?.startTimeMs
            val safeEnd = when {
                word.endTimeMs > safeStart -> word.endTimeMs
                nextStart != null && nextStart > safeStart -> nextStart
                lineEndMs > safeStart -> lineEndMs
                else -> safeStart + DEFAULT_WORD_MS
            }
            val trailing = if (idx == sorted.lastIndex) "" else " "
            word.copy(
                startTimeMs = safeStart,
                endTimeMs = safeEnd,
                isBackgroundVocal = word.isBackgroundVocal || isBg,
                trailingWhitespace = trailing
            )
        }
    }

    private fun detectUnitMultiplier(
        arr: JSONArray,
        explicitUnit: String?,
        trackDurationMs: Long
    ): Double {
        when (explicitUnit?.lowercase()) {
            "ms", "millis", "milliseconds" -> return 1.0
            "s", "sec", "secs", "seconds" -> return 1000.0
        }

        // Inspect sample values: if any timestamp uses fractional decimals or stays below ~1200, treat as seconds
        var maxVal = 0.0
        var sawDecimal = false
        val inspectCount = arr.length().coerceAtMost(50)
        for (i in 0 until inspectCount) {
            val obj = arr.optJSONObject(i) ?: continue
            // If explicit ms keys are present, return 1.0 immediately
            if (MS_START_KEYS.any { obj.has(it) } || MS_END_KEYS.any { obj.has(it) }) {
                return 1.0
            }
            for (k in GENERIC_END_KEYS + GENERIC_START_KEYS) {
                if (obj.has(k) && !obj.isNull(k)) {
                    val v = obj.optDouble(k, Double.NaN)
                    if (!v.isNaN() && v >= 0.0) {
                        if (v % 1.0 != 0.0) sawDecimal = true
                        if (v > maxVal) maxVal = v
                    }
                }
            }
        }

        return when {
            sawDecimal -> 1000.0
            trackDurationMs > 0L && maxVal > (trackDurationMs / 1000.0) * 2.5 -> 1.0
            maxVal > 1_200.0 -> 1.0
            else -> 1000.0
        }
    }

    private fun readTimestampMs(
        obj: JSONObject,
        msKeys: List<String>,
        genericKeys: List<String>,
        multiplier: Double
    ): Long? {
        for (key in msKeys) {
            if (obj.has(key) && !obj.isNull(key)) {
                val value = obj.optDouble(key, Double.NaN)
                if (!value.isNaN() && value >= 0.0) return value.roundToLong()
            }
        }
        for (key in genericKeys) {
            if (obj.has(key) && !obj.isNull(key)) {
                val value = obj.optDouble(key, Double.NaN)
                if (!value.isNaN() && value >= 0.0) return (value * multiplier).roundToLong()
            }
        }
        return null
    }

    private fun readConfidence(obj: JSONObject): Float? {
        for (key in CONFIDENCE_KEYS) {
            if (obj.has(key) && !obj.isNull(key)) {
                val v = obj.optDouble(key, Double.NaN)
                if (!v.isNaN()) return v.toFloat().coerceIn(0f, 1f)
            }
        }
        return null
    }

    private val MS_START_KEYS = listOf("startTimeMs", "startMs", "beginMs", "start_ms")
    private val MS_END_KEYS = listOf("endTimeMs", "endMs", "stopMs", "end_ms")
    private val GENERIC_START_KEYS = listOf("start", "begin", "time", "startTime")
    private val GENERIC_END_KEYS = listOf("end", "stop", "endTime")
    private val CONFIDENCE_KEYS = listOf("confidence", "probability", "score", "prob")
}
