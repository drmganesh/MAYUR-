package domain.lyrics

/**
 * Native pure-Kotlin TTML (Timed Text Markup Language) word/syllable synchronized lyrics parser.
 *
 * Inspired by Apple Music TTML conventions studied in binimum/am-lyrics (MPL-2.0):
 * - Supports `<tt>`, `<div itunes:songPart="...">`, `<p begin="..." end="..." ttm:agent="...">`
 * - Supports word/syllable `<span begin="..." end="...">word</span>` elements
 * - Supports background vocals `<span ttm:role="x-bg">...</span>` as overlapping lyric lines
 * - Supports time formats: `hh:mm:ss.mmm`, `mm:ss.mmm`, `ss.mmm`, `12.34s`, `500ms`, `1.2m`
 * - XXE-safe by design: pure bounded tokenizer that never resolves external entities or DTDs
 * - Never fabricates word timings when a `<p>` line only contains line-level timestamps
 */
object TtmlLyricsParser {

    private const val MAX_INPUT_CHARS = 768 * 1024
    private const val DEFAULT_FINAL_LINE_DURATION_MS = 4_000L
    private const val DEFAULT_WORD_DURATION_MS = 350L

    private val attributeRegex = Regex("""([a-zA-Z0-9_:\-]+)\s*=\s*(?:"([^"]*)"|'([^']*)')""")
    private val clockTimeRegex = Regex("""^(?:(\d{1,2}):)?(\d{1,2}):(\d{1,2})(?:[.,:](\d{1,4}))?$""")
    private val shortClockRegex = Regex("""^(\d{1,3}):(\d{1,2})(?:[.,](\d{1,4}))?$""")
    private val offsetTimeRegex = Regex("""^(\d+(?:[.,]\d+)?)(ms|s|m|h)$""", RegexOption.IGNORE_CASE)
    private val bareSecondsRegex = Regex("""^(\d+(?:[.,]\d+)?)$""")
    private val numericEntityRegex = Regex("""&#(x?[0-9a-fA-F]+);""")
    private val commentRegex = Regex("""<!--[\s\S]*?-->""")
    private val doctypeRegex = Regex("""<!DOCTYPE[^>]*>""", RegexOption.IGNORE_CASE)
    private val piRegex = Regex("""<\?[\s\S]*?\?>""")

    data class ParseResult(
        val lines: List<SyncedLyricLine>,
        val syncType: LyricsSyncType,
        val timingQuality: LyricTimingQuality,
        val metadata: Map<String, String>,
        val hasBackgroundVocals: Boolean
    )

    fun looksLikeTtml(rawInput: String?): Boolean {
        if (rawInput.isNullOrBlank()) return false
        val head = rawInput.trimStart().removePrefix("\uFEFF").take(1024)
        return head.contains("<tt", ignoreCase = true) &&
            (head.contains("ttml", ignoreCase = true) ||
                head.contains("<body", ignoreCase = true) ||
                head.contains("<p ", ignoreCase = true))
    }

    fun parse(rawInput: String?): ParseResult {
        if (rawInput.isNullOrBlank()) {
            return ParseResult(emptyList(), LyricsSyncType.NONE, LyricTimingQuality.NONE, emptyMap(), false)
        }

        val bounded = if (rawInput.length > MAX_INPUT_CHARS) rawInput.substring(0, MAX_INPUT_CHARS) else rawInput
        // Strip comments, XML declarations, and any DOCTYPE safely (zero external entity expansion)
        val sanitized = bounded
            .removePrefix("\uFEFF")
            .replace(commentRegex, "")
            .replace(doctypeRegex, "")
            .replace(piRegex, "")

        val metadata = mutableMapOf<String, String>()
        val rawLines = mutableListOf<RawTtmlLine>()
        var currentSongPart: String? = null
        var anyWordTimed = false
        var anyBgVocals = false

        var cursor = 0
        val len = sanitized.length

        // Stack for tracking active <div>, <p>, and <span> contexts
        data class ElementCtx(
            val tag: String,
            val attrs: Map<String, String>,
            val isBg: Boolean,
            val beginMs: Long?,
            val endMs: Long?
        )

        var activeP: ElementCtx? = null
        val spanStack = ArrayDeque<ElementCtx>()
        val mainWords = mutableListOf<LyricWord>()
        val bgWords = mutableListOf<LyricWord>()
        val mainText = StringBuilder()
        val bgText = StringBuilder()
        var bgStartMs: Long? = null
        var bgEndMs: Long? = null

        fun flushPendingSpace(target: MutableList<LyricWord>, trailing: String) {
            if (target.isNotEmpty() && trailing.isNotEmpty()) {
                val lastIdx = target.lastIndex
                target[lastIdx] = target[lastIdx].copy(
                    trailingWhitespace = target[lastIdx].trailingWhitespace + trailing
                )
            }
        }

        fun finalizeActiveP() {
            val p = activeP ?: return
            val pText = normalizeInlineText(mainText.toString())
            val pStart = p.beginMs ?: mainWords.firstOrNull()?.startTimeMs
            val pEnd = p.endMs ?: mainWords.lastOrNull()?.endTimeMs ?: pStart?.plus(DEFAULT_FINAL_LINE_DURATION_MS)
            val agent = p.attrs["ttm:agent"] ?: p.attrs["agent"]

            if (pText.isNotEmpty() && pStart != null && pStart >= 0L) {
                val safeEnd = (pEnd ?: (pStart + DEFAULT_FINAL_LINE_DURATION_MS)).coerceAtLeast(pStart)
                val validWords = sanitizeWords(mainWords, pStart, safeEnd, isBg = false)
                if (validWords.isNotEmpty()) anyWordTimed = true
                rawLines.add(
                    RawTtmlLine(
                        startTimeMs = pStart,
                        endTimeMs = safeEnd,
                        text = pText,
                        words = validWords,
                        agent = agent,
                        isBackgroundVocal = false,
                        songPart = currentSongPart
                    )
                )
            }

            val bText = normalizeInlineText(bgText.toString())
            val bStart = bgStartMs ?: bgWords.firstOrNull()?.startTimeMs ?: pStart
            val bEnd = bgEndMs ?: bgWords.lastOrNull()?.endTimeMs ?: pEnd
            if (bText.isNotEmpty() && bStart != null && bStart >= 0L) {
                anyBgVocals = true
                val safeEnd = (bEnd ?: (bStart + DEFAULT_FINAL_LINE_DURATION_MS)).coerceAtLeast(bStart)
                val validBgWords = sanitizeWords(bgWords, bStart, safeEnd, isBg = true)
                if (validBgWords.isNotEmpty()) anyWordTimed = true
                rawLines.add(
                    RawTtmlLine(
                        startTimeMs = bStart,
                        endTimeMs = safeEnd,
                        text = bText,
                        words = validBgWords,
                        agent = agent,
                        isBackgroundVocal = true,
                        songPart = currentSongPart
                    )
                )
            }

            activeP = null
            spanStack.clear()
            mainWords.clear()
            bgWords.clear()
            mainText.clear()
            bgText.clear()
            bgStartMs = null
            bgEndMs = null
        }

        // Capture top-level metadata title/timing hint
        val ttIdx = sanitized.indexOf("<tt", ignoreCase = true)
        if (ttIdx >= 0) {
            val ttEnd = sanitized.indexOf('>', ttIdx)
            if (ttEnd > ttIdx) {
                val ttAttrs = parseAttributes(sanitized.substring(ttIdx + 3, ttEnd))
                ttAttrs["itunes:timing"]?.let { metadata["itunes:timing"] = it }
                ttAttrs["xml:lang"]?.let { metadata["lang"] = it }
            }
        }

        while (cursor < len) {
            val tagStart = sanitized.indexOf('<', cursor)
            val textEnd = if (tagStart == -1) len else tagStart
            if (textEnd > cursor && activeP != null) {
                val rawChunk = sanitized.substring(cursor, textEnd)
                val decoded = decodeEntities(rawChunk)
                if (decoded.isNotEmpty()) {
                    val inBg = spanStack.any { it.isBg }
                    val timedSpan = spanStack.lastOrNull { it.beginMs != null }

                    val targetText = if (inBg) bgText else mainText
                    val targetWords = if (inBg) bgWords else mainWords
                    targetText.append(decoded)

                    if (timedSpan != null && timedSpan.beginMs != null) {
                        val trimmedWord = decoded.trim()
                        if (trimmedWord.isNotEmpty()) {
                            val trailing = if (decoded.last().isWhitespace()) " " else ""
                            val startMs = timedSpan.beginMs
                            val endMs = (timedSpan.endMs ?: (startMs + DEFAULT_WORD_DURATION_MS)).coerceAtLeast(startMs)
                            // If leading whitespace appears after previous word, attach to previous word
                            if (decoded.first().isWhitespace()) {
                                flushPendingSpace(targetWords, " ")
                            }
                            targetWords.add(
                                LyricWord(
                                    startTimeMs = startMs,
                                    endTimeMs = endMs,
                                    text = trimmedWord,
                                    isBackgroundVocal = inBg,
                                    trailingWhitespace = trailing
                                )
                            )
                        } else if (decoded.any { it.isWhitespace() }) {
                            flushPendingSpace(targetWords, " ")
                        }
                    } else if (decoded.any { it.isWhitespace() }) {
                        // Preserve inter-span whitespace on previous word token (e.g. </span> <span>)
                        flushPendingSpace(targetWords, " ")
                    }
                }
            }

            if (tagStart == -1) break
            val tagClose = sanitized.indexOf('>', tagStart + 1)
            if (tagClose == -1) break

            val rawTagBody = sanitized.substring(tagStart + 1, tagClose).trim()
            cursor = tagClose + 1
            if (rawTagBody.isEmpty()) continue

            val isClosing = rawTagBody.startsWith("/")
            val isSelfClosing = !isClosing && rawTagBody.endsWith("/")
            val cleanedBody = rawTagBody.removePrefix("/").removeSuffix("/").trim()
            val spaceIdx = cleanedBody.indexOfFirst { it.isWhitespace() }
            val tagName = (if (spaceIdx == -1) cleanedBody else cleanedBody.substring(0, spaceIdx)).lowercase()
            val localTagName = tagName.substringAfter(':')
            val attrs = if (!isClosing && spaceIdx != -1) {
                parseAttributes(cleanedBody.substring(spaceIdx + 1))
            } else {
                emptyMap()
            }

            when (localTagName) {
                "div" -> {
                    if (isClosing) {
                        currentSongPart = null
                    } else if (!isSelfClosing) {
                        currentSongPart = attrs["itunes:songPart"]
                            ?: attrs["lrc:songPart"]
                            ?: attrs["songPart"]
                            ?: attrs["role"]
                    }
                }
                "p" -> {
                    if (isClosing) {
                        finalizeActiveP()
                    } else {
                        finalizeActiveP()
                        val beginMs = parseTimeExpression(attrs["begin"])
                        val endMs = parseTimeExpression(attrs["end"])
                            ?: attrs["dur"]?.let { durStr ->
                                val durMs = parseTimeExpression(durStr)
                                if (beginMs != null && durMs != null) beginMs + durMs else null
                            }
                        activeP = ElementCtx(
                            tag = "p",
                            attrs = attrs,
                            isBg = attrs["ttm:role"].equals("x-bg", ignoreCase = true),
                            beginMs = beginMs,
                            endMs = endMs
                        )
                    }
                }
                "span" -> {
                    if (activeP != null) {
                        if (isClosing) {
                            if (spanStack.isNotEmpty()) spanStack.removeLast()
                        } else if (!isSelfClosing) {
                            val isBg = attrs["ttm:role"].equals("x-bg", ignoreCase = true) ||
                                attrs["role"].equals("x-bg", ignoreCase = true)
                            val beginMs = parseTimeExpression(attrs["begin"])
                            val endMs = parseTimeExpression(attrs["end"])
                                ?: attrs["dur"]?.let { durStr ->
                                    val durMs = parseTimeExpression(durStr)
                                    if (beginMs != null && durMs != null) beginMs + durMs else null
                                }
                            if (isBg) {
                                if (beginMs != null && (bgStartMs == null || beginMs < bgStartMs!!)) {
                                    bgStartMs = beginMs
                                }
                                if (endMs != null && (bgEndMs == null || endMs > bgEndMs!!)) {
                                    bgEndMs = endMs
                                }
                            }
                            spanStack.addLast(
                                ElementCtx(
                                    tag = "span",
                                    attrs = attrs,
                                    isBg = isBg,
                                    beginMs = beginMs,
                                    endMs = endMs
                                )
                            )
                        }
                    }
                }
                "br" -> {
                    if (activeP != null) {
                        val inBg = spanStack.any { it.isBg }
                        if (inBg) {
                            bgText.append(' ')
                            flushPendingSpace(bgWords, " ")
                        } else {
                            mainText.append(' ')
                            flushPendingSpace(mainWords, " ")
                        }
                    }
                }
            }
        }

        finalizeActiveP()

        if (rawLines.isEmpty()) {
            return ParseResult(emptyList(), LyricsSyncType.NONE, LyricTimingQuality.NONE, metadata, false)
        }

        val sorted = rawLines.sortedWith(
            compareBy<RawTtmlLine> { it.startTimeMs }.thenBy { if (it.isBackgroundVocal) 1 else 0 }
        )

        val finalLines = sorted.mapIndexed { idx, line ->
            val indexedWords = line.words.map { w -> w.copy(lineIndex = idx) }
            val quality = when {
                indexedWords.isNotEmpty() -> {
                    val timingAttr = metadata["itunes:timing"].orEmpty()
                    if (timingAttr.equals("Syllable", ignoreCase = true)) {
                        LyricTimingQuality.SYLLABLE
                    } else {
                        LyricTimingQuality.EXACT_WORD
                    }
                }
                else -> LyricTimingQuality.LINE_ONLY
            }
            SyncedLyricLine(
                index = idx,
                startTimeMs = line.startTimeMs,
                endTimeMs = line.endTimeMs,
                text = line.text,
                words = indexedWords,
                agent = line.agent,
                isBackgroundVocal = line.isBackgroundVocal,
                timingQuality = quality,
                songPart = line.songPart
            )
        }

        val syncType = if (anyWordTimed) LyricsSyncType.WORD_SYNCED else LyricsSyncType.LINE_SYNCED
        val docQuality = if (anyWordTimed) {
            if (metadata["itunes:timing"].equals("Syllable", ignoreCase = true)) {
                LyricTimingQuality.SYLLABLE
            } else {
                LyricTimingQuality.EXACT_WORD
            }
        } else {
            LyricTimingQuality.LINE_ONLY
        }

        return ParseResult(
            lines = finalLines,
            syncType = syncType,
            timingQuality = docQuality,
            metadata = metadata,
            hasBackgroundVocals = anyBgVocals
        )
    }

    private fun sanitizeWords(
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
                else -> safeStart + DEFAULT_WORD_DURATION_MS
            }
            // Strip trailing whitespace from the final word of the line
            val trailing = if (idx == sorted.lastIndex) "" else word.trailingWhitespace.take(1)
            word.copy(
                startTimeMs = safeStart,
                endTimeMs = safeEnd,
                isBackgroundVocal = isBg,
                trailingWhitespace = trailing
            )
        }
    }

    fun parseTimeExpression(raw: String?): Long? {
        val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null

        offsetTimeRegex.matchEntire(value)?.let { m ->
            val number = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
            if (number < 0.0) return null
            val unit = m.groupValues[2].lowercase()
            return when (unit) {
                "ms" -> number.toLong()
                "s" -> (number * 1000.0).toLong()
                "m" -> (number * 60_000.0).toLong()
                "h" -> (number * 3_600_000.0).toLong()
                else -> null
            }
        }

        clockTimeRegex.matchEntire(value)?.let { m ->
            val hours = m.groupValues[1].toLongOrNull() ?: 0L
            val minutes = m.groupValues[2].toLongOrNull() ?: return null
            val seconds = m.groupValues[3].toLongOrNull() ?: return null
            if (minutes !in 0L..59L || seconds !in 0L..59L) return null
            val frac = m.groupValues[4]
            val ms = parseFractionToMs(frac) ?: return null
            return ((hours * 3600L) + (minutes * 60L) + seconds) * 1000L + ms
        }

        shortClockRegex.matchEntire(value)?.let { m ->
            val minutes = m.groupValues[1].toLongOrNull() ?: return null
            val seconds = m.groupValues[2].toLongOrNull() ?: return null
            if (seconds !in 0L..59L) return null
            val ms = parseFractionToMs(m.groupValues[3]) ?: return null
            return ((minutes * 60L) + seconds) * 1000L + ms
        }

        bareSecondsRegex.matchEntire(value)?.let { m ->
            val sec = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
            if (sec < 0.0) return null
            return (sec * 1000.0).toLong()
        }

        return null
    }

    private fun parseFractionToMs(frac: String): Long? {
        if (frac.isEmpty()) return 0L
        return when (frac.length) {
            1 -> (frac.toLongOrNull() ?: return null) * 100L
            2 -> (frac.toLongOrNull() ?: return null) * 10L
            3 -> frac.toLongOrNull()
            else -> frac.take(3).toLongOrNull()
        }
    }

    private fun parseAttributes(attrString: String): Map<String, String> {
        if (attrString.isBlank()) return emptyMap()
        val map = mutableMapOf<String, String>()
        for (match in attributeRegex.findAll(attrString)) {
            val key = match.groupValues[1]
            val value = match.groupValues[2].ifEmpty { match.groupValues[3] }
            map[key] = decodeEntities(value)
        }
        return map
    }

    private fun normalizeInlineText(input: String): String {
        return input.replace(Regex("""\s+"""), " ").trim()
    }

    internal fun decodeEntities(input: String): String {
        if (!input.contains('&')) return input
        var result = input
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
        if (result.contains("&#")) {
            result = numericEntityRegex.replace(result) { match ->
                val token = match.groupValues[1]
                val codePoint = runCatching {
                    if (token.startsWith("x", ignoreCase = true)) {
                        token.substring(1).toInt(16)
                    } else {
                        token.toInt(10)
                    }
                }.getOrNull()
                if (codePoint != null && codePoint in 0x09..0x10FFFF) {
                    String(Character.toChars(codePoint))
                } else {
                    match.value
                }
            }
        }
        return result
    }

    private data class RawTtmlLine(
        val startTimeMs: Long,
        val endTimeMs: Long,
        val text: String,
        val words: List<LyricWord>,
        val agent: String?,
        val isBackgroundVocal: Boolean,
        val songPart: String?
    )
}
