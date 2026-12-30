package domain.lyrics

/**
 * Active rendering mode for the combined Focus Word + Single-Line Animation experience.
 */
enum class CombinedLyricsDisplayMode {
    FOCUS_WORD,
    SINGLE_LINE_FALLBACK
}

/**
 * Document-level validation summary determining whether a track qualifies for
 * strict single-word focus animation or should fall back to single-line lyrics.
 *
 * Strictly validates real word-level timestamps — never fabricates or estimates timings.
 */
sealed interface CombinedLyricsValidationResult {
    data class WordSynced(val validLineIndices: Set<Int>) : CombinedLyricsValidationResult
    data class LineSyncedFallback(val reason: String) : CombinedLyricsValidationResult
    data class Unsynchronized(val reason: String) : CombinedLyricsValidationResult
}

/**
 * Immutable frame snapshot driving the unified Focus Word + Single-Line stage.
 */
data class CombinedLyricsStageState(
    val mode: CombinedLyricsDisplayMode,
    val focusedWord: FocusedWordState?,
    val activeLineIndex: Int,
    val fallbackReason: String? = null
)

/**
 * Deterministic, stateless validator & mode resolver for Focus Word + Single-Line Animation.
 *
 * Guarantees:
 * - Zero fabricated word timestamps.
 * - Rejects missing, negative, zero-duration, inverted, duplicate, overlapping, or incomplete
 *   word boundaries.
 * - Prevents mode flapping by stabilizing word-sync eligibility per document and keeping calm
 *   Focus Word idle states across brief inter-word / instrumental gaps.
 * - Never mutates original [LyricsDocument], [SyncedLyricLine], or [LyricWord] data.
 */
object FocusWordSingleLineResolver {

    private const val MIN_WORD_LINE_RATIO = 0.50f
    private const val MIN_WORD_BOUNDARY_COVERAGE = 0.80f
    private val whitespaceRegex = Regex("""\s+""")

    /**
     * Validates whether a single [SyncedLyricLine] contains authentic, complete, sequential,
     * non-overlapping word-level timestamps safe for Focus Word Animation.
     */
    fun hasReliableWordTiming(line: SyncedLyricLine): Boolean {
        if (!line.isTimed || !line.hasWordTiming || line.words.isEmpty()) return false
        val trimmedLine = line.text.trim()
        if (trimmedLine.isEmpty()) return false

        val words = line.words
        var prevStartMs = -1L
        var prevEndMs = -1L
        var nonBlankTokenCount = 0

        for (word in words) {
            if (word.startTimeMs < 0L || word.endTimeMs <= word.startTimeMs) {
                return false
            }
            // Reject duplicate or out-of-order start times
            if (prevStartMs >= 0L && word.startTimeMs <= prevStartMs) {
                return false
            }
            // Reject overlapping word spans
            if (prevEndMs >= 0L && word.startTimeMs < prevEndMs) {
                return false
            }
            if (word.text.isNotBlank()) {
                nonBlankTokenCount++
            }
            prevStartMs = word.startTimeMs
            prevEndMs = word.endTimeMs
        }

        if (nonBlankTokenCount == 0) return false

        // Merge adjacent syllables (no trailing whitespace) to verify word-boundary coverage
        val groupedWords = countGroupedWords(words)
        if (groupedWords == 0) return false

        val expectedWords = trimmedLine.split(whitespaceRegex).count { it.isNotBlank() }
        if (expectedWords >= 2) {
            val coverage = groupedWords.toFloat() / expectedWords.toFloat()
            if (coverage < MIN_WORD_BOUNDARY_COVERAGE) {
                return false
            }
        }

        return true
    }

    private fun countGroupedWords(words: List<LyricWord>): Int {
        var count = 0
        var idx = 0
        while (idx < words.size) {
            val sb = StringBuilder()
            var cursor = idx
            while (cursor < words.size) {
                val token = words[cursor]
                sb.append(token.text)
                cursor++
                if (token.trailingWhitespace.isNotEmpty() || token.text.lastOrNull()?.isWhitespace() == true) {
                    break
                }
            }
            if (sb.toString().isNotBlank()) {
                count++
            }
            idx = cursor
        }
        return count
    }

    /**
     * Evaluates a [LyricsDocument] once per track load to produce a stable validation decision
     * that will not flap from minor playback timing fluctuations.
     */
    fun validateDocument(document: LyricsDocument): CombinedLyricsValidationResult {
        if (!document.isSynchronized || document.lines.none { it.isTimed }) {
            return CombinedLyricsValidationResult.Unsynchronized(
                reason = "Timestamps unavailable for this track — showing standard lyrics."
            )
        }

        val timedNonBlankIndices = document.lines.mapIndexedNotNull { idx, line ->
            if (line.isTimed && line.text.isNotBlank()) idx else null
        }
        if (timedNonBlankIndices.isEmpty()) {
            return CombinedLyricsValidationResult.Unsynchronized(
                reason = "Timestamps unavailable for this track — showing standard lyrics."
            )
        }

        if (document.syncType != LyricsSyncType.WORD_SYNCED) {
            return CombinedLyricsValidationResult.LineSyncedFallback(
                reason = "Word timing unavailable — using single-line lyrics"
            )
        }

        val validIndices = LinkedHashSet<Int>()
        for (idx in timedNonBlankIndices) {
            if (hasReliableWordTiming(document.lines[idx])) {
                validIndices.add(idx)
            }
        }

        if (validIndices.isEmpty()) {
            return CombinedLyricsValidationResult.LineSyncedFallback(
                reason = "Word timing invalid or incomplete — using single-line lyrics"
            )
        }

        val validRatio = validIndices.size.toFloat() / timedNonBlankIndices.size.toFloat()
        if (validRatio < MIN_WORD_LINE_RATIO) {
            return CombinedLyricsValidationResult.LineSyncedFallback(
                reason = "Word timing incomplete — using single-line lyrics"
            )
        }

        return CombinedLyricsValidationResult.WordSynced(validLineIndices = validIndices)
    }

    /**
     * Resolves the current [CombinedLyricsStageState] for playback position [playbackPositionMs].
     *
     * Key stability guarantee:
     * - On a [CombinedLyricsValidationResult.WordSynced] track, gaps before the first word,
     *   between words, or between valid word-synced lines remain in [CombinedLyricsDisplayMode.FOCUS_WORD]
     *   with `focusedWord = null` instead of flashing into single-line fallback.
     * - Only when the currently active timed line explicitly lacks valid word timestamps does
     *   that line smoothly fall back to [CombinedLyricsDisplayMode.SINGLE_LINE_FALLBACK].
     */
    fun resolveStageState(
        document: LyricsDocument,
        validation: CombinedLyricsValidationResult,
        activeLineIndex: Int,
        playbackPositionMs: Long,
        userOffsetMs: Long = 0L,
        embeddedOffsetMs: Long = 0L,
        interWordGraceMs: Long = 220L
    ): CombinedLyricsStageState {
        return when (validation) {
            is CombinedLyricsValidationResult.WordSynced -> {
                if (activeLineIndex !in document.lines.indices) {
                    // Before first lyric or unmapped intro gap — stay calmly in Focus Word mode
                    CombinedLyricsStageState(
                        mode = CombinedLyricsDisplayMode.FOCUS_WORD,
                        focusedWord = null,
                        activeLineIndex = activeLineIndex
                    )
                } else if (activeLineIndex in validation.validLineIndices) {
                    val focusedWord = LyricsSyncEngine.findFocusedWordState(
                        trackKey = document.trackKey,
                        lines = document.lines,
                        playbackPositionMs = playbackPositionMs,
                        userOffsetMs = userOffsetMs,
                        embeddedOffsetMs = embeddedOffsetMs,
                        interWordGraceMs = interWordGraceMs
                    )
                    CombinedLyricsStageState(
                        mode = CombinedLyricsDisplayMode.FOCUS_WORD,
                        focusedWord = focusedWord,
                        activeLineIndex = activeLineIndex
                    )
                } else {
                    CombinedLyricsStageState(
                        mode = CombinedLyricsDisplayMode.SINGLE_LINE_FALLBACK,
                        focusedWord = null,
                        activeLineIndex = activeLineIndex,
                        fallbackReason = "Line sync"
                    )
                }
            }

            is CombinedLyricsValidationResult.LineSyncedFallback -> {
                CombinedLyricsStageState(
                    mode = CombinedLyricsDisplayMode.SINGLE_LINE_FALLBACK,
                    focusedWord = null,
                    activeLineIndex = activeLineIndex,
                    fallbackReason = validation.reason
                )
            }

            is CombinedLyricsValidationResult.Unsynchronized -> {
                CombinedLyricsStageState(
                    mode = CombinedLyricsDisplayMode.SINGLE_LINE_FALLBACK,
                    focusedWord = null,
                    activeLineIndex = -1,
                    fallbackReason = validation.reason
                )
            }
        }
    }
}
