package domain.lyrics

import kotlin.math.abs

/**
 * Word-level highlight progress derived strictly from authentic TTML, Word JSON, or Enhanced LRC timestamps.
 */
data class WordHighlightState(
    val activeWordIndex: Int = -1,
    val activeWordProgress: Float = 0f,
    val isWordSynced: Boolean = false
) {
    companion object {
        val NONE = WordHighlightState()
    }
}

/**
 * Single whole word (with adjacent syllables grouped) resolved strictly from authentic
 * word-level timestamps for Focused Word Animation mode.
 */
data class FocusedWordState(
    val wordKey: String,
    val text: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val progress: Float,
    val wordIndexInLine: Int,
    val wordCountInLine: Int,
    val lineIndex: Int,
    val lineText: String,
    val isInInterWordGrace: Boolean = false
)

/**
 * Active primary lyric line plus any overlapping background vocal line indices.
 */
data class ActiveLinesState(
    val primaryLineIndex: Int = -1,
    val activeBackgroundIndices: List<Int> = emptyList()
) {
    fun isLineActive(index: Int): Boolean =
        index == primaryLineIndex || activeBackgroundIndices.contains(index)

    companion object {
        val NONE = ActiveLinesState()
    }
}

/**
 * Lightweight, non-drifting playback position interpolator inspired by binimum/am-lyrics (MPL-2.0).
 *
 * Uses Media3/ExoPlayer's reported position strictly as the authoritative source of truth.
 * Between consecutive advancing position samples, it smoothly interpolates forward scaled by
 * [playbackSpeed] up to [maxExtrapolationMs], and halts IMMEDIATELY when paused, buffering,
 * or when the sample stalls. Any seek jump or track change snaps instantaneously.
 */
class LyricsPlaybackInterpolator(
    private val maxExtrapolationMs: Long = 350L,
    private val seekSnapThresholdMs: Long = 280L
) {
    private var lastTrackKey: String? = null
    private var lastSamplePositionMs: Long = 0L
    private var lastSampleNanos: Long = 0L
    private var isAdvancing: Boolean = false
    private var lastSpeed: Float = 1.0f

    fun onSample(
        trackKey: String?,
        reportedPositionMs: Long,
        isPlaying: Boolean,
        isBuffering: Boolean,
        playbackSpeed: Float,
        frameTimeNanos: Long
    ) {
        val safePos = reportedPositionMs.coerceAtLeast(0L)
        val safeSpeed = playbackSpeed.coerceIn(0.25f, 3.0f)

        if (trackKey != lastTrackKey) {
            lastTrackKey = trackKey
            lastSamplePositionMs = safePos
            lastSampleNanos = frameTimeNanos
            isAdvancing = isPlaying && !isBuffering
            lastSpeed = safeSpeed
            return
        }

        if (!isPlaying || isBuffering) {
            lastSamplePositionMs = safePos
            lastSampleNanos = frameTimeNanos
            isAdvancing = false
            lastSpeed = safeSpeed
            return
        }

        val delta = safePos - lastSamplePositionMs
        if (delta == 0L && lastSampleNanos != 0L) {
            // Position sample stalled — freeze extrapolation until Media3 advances again
            val elapsedMs = ((frameTimeNanos - lastSampleNanos) / 1_000_000L).coerceAtLeast(0L)
            if (elapsedMs > maxExtrapolationMs) {
                isAdvancing = false
            }
            return
        }

        if (abs(delta) > seekSnapThresholdMs) {
            // Seek jump — snap cleanly to authoritative position
            lastSamplePositionMs = safePos
            lastSampleNanos = frameTimeNanos
            isAdvancing = true
            lastSpeed = safeSpeed
            return
        }

        lastSamplePositionMs = safePos
        lastSampleNanos = frameTimeNanos
        isAdvancing = delta >= 0L
        lastSpeed = safeSpeed
    }

    fun interpolatePositionMs(
        frameTimeNanos: Long,
        durationMs: Long = Long.MAX_VALUE
    ): Long {
        if (!isAdvancing || lastSampleNanos == 0L) {
            return lastSamplePositionMs.coerceAtLeast(0L)
        }
        val elapsedMs = ((frameTimeNanos - lastSampleNanos) / 1_000_000L).coerceAtLeast(0L)
        val boundedLead = elapsedMs.coerceAtMost(maxExtrapolationMs)
        val advanced = (boundedLead * lastSpeed).toLong()
        val target = lastSamplePositionMs + advanced
        return if (durationMs > 0L) target.coerceIn(0L, durationMs) else target.coerceAtLeast(0L)
    }

    fun canExtrapolateMore(frameTimeNanos: Long): Boolean {
        if (!isAdvancing || lastSampleNanos == 0L) return false
        val elapsedMs = ((frameTimeNanos - lastSampleNanos) / 1_000_000L).coerceAtLeast(0L)
        return elapsedMs < maxExtrapolationMs
    }

    fun reset() {
        lastTrackKey = null
        lastSamplePositionMs = 0L
        lastSampleNanos = 0L
        isAdvancing = false
        lastSpeed = 1.0f
    }
}

/**
 * Stateless, O(log N) synchronization engine driven directly by Media3 / AudioEngine playback position.
 * Never relies on independent drift timers.
 */
object LyricsSyncEngine {

    /**
     * Applies user timing offset + embedded LRC offset to the real playback position.
     * Positive offset advances lyrics (lyrics ahead of audio).
     * Negative offset delays lyrics (lyrics behind audio).
     */
    fun effectivePositionMs(
        playbackPositionMs: Long,
        userOffsetMs: Long,
        embeddedOffsetMs: Long = 0L
    ): Long {
        val totalOffset = (userOffsetMs + embeddedOffsetMs)
            .coerceIn(LyricsTimingState.MIN_OFFSET_MS, LyricsTimingState.MAX_OFFSET_MS)
        return (playbackPositionMs.coerceAtLeast(0L) + totalOffset).coerceAtLeast(0L)
    }

    /**
     * Binary search for the active lyric line index at [playbackPositionMs] with [userOffsetMs].
     * Returns -1 if lines are empty, unsynchronized, or playback is before the first lyric line.
     */
    fun findActiveLineIndex(
        lines: List<SyncedLyricLine>,
        playbackPositionMs: Long,
        userOffsetMs: Long = 0L,
        embeddedOffsetMs: Long = 0L
    ): Int {
        if (lines.isEmpty()) return -1
        if (!lines.first().isTimed) return -1

        val effectivePos = effectivePositionMs(playbackPositionMs, userOffsetMs, embeddedOffsetMs)
        if (effectivePos < lines.first().startTimeMs) return -1

        var low = 0
        var high = lines.lastIndex
        var result = -1

        while (low <= high) {
            val mid = (low + high) ushr 1
            val lineStart = lines[mid].startTimeMs
            if (lineStart <= effectivePos) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result
    }

    /**
     * Finds both the primary active lyric line AND any overlapping background vocal lines
     * whose [startTimeMs, endTimeMs] interval spans the current effective playback position.
     */
    fun findActiveLineIndices(
        lines: List<SyncedLyricLine>,
        playbackPositionMs: Long,
        userOffsetMs: Long = 0L,
        embeddedOffsetMs: Long = 0L
    ): ActiveLinesState {
        if (lines.isEmpty() || !lines.first().isTimed) return ActiveLinesState.NONE
        val effectivePos = effectivePositionMs(playbackPositionMs, userOffsetMs, embeddedOffsetMs)
        if (effectivePos < lines.first().startTimeMs) return ActiveLinesState.NONE

        val candidateIdx = findActiveLineIndex(lines, playbackPositionMs, userOffsetMs, embeddedOffsetMs)
        if (candidateIdx < 0) return ActiveLinesState.NONE

        val primaryIdx = if (!lines[candidateIdx].isBackgroundVocal) {
            candidateIdx
        } else {
            // Walk backward slightly to find the most recent active primary line overlapping this bg vocal
            var foundPrimary = candidateIdx
            var i = candidateIdx - 1
            while (i >= 0 && candidateIdx - i <= 4) {
                if (!lines[i].isBackgroundVocal) {
                    foundPrimary = i
                    break
                }
                i--
            }
            foundPrimary
        }

        // Collect nearby overlapping background vocal lines active right now
        val bgIndices = mutableListOf<Int>()
        val scanStart = (candidateIdx - 4).coerceAtLeast(0)
        val scanEnd = (candidateIdx + 4).coerceAtMost(lines.lastIndex)
        for (i in scanStart..scanEnd) {
            val line = lines[i]
            if (line.isBackgroundVocal && effectivePos >= line.startTimeMs && effectivePos <= line.endTimeMs) {
                bgIndices.add(i)
            }
        }

        return ActiveLinesState(
            primaryLineIndex = primaryIdx,
            activeBackgroundIndices = bgIndices
        )
    }

    /**
     * Computes progressive word highlight state for a word-synced line.
     * Strictly returns [WordHighlightState.NONE] if the line has no authentic word timestamps.
     */
    fun findWordHighlightState(
        line: SyncedLyricLine,
        playbackPositionMs: Long,
        userOffsetMs: Long = 0L,
        embeddedOffsetMs: Long = 0L
    ): WordHighlightState {
        if (!line.hasWordTiming) return WordHighlightState.NONE
        val words = line.words
        val effectivePos = effectivePositionMs(playbackPositionMs, userOffsetMs, embeddedOffsetMs)

        if (effectivePos < words.first().startTimeMs) {
            return WordHighlightState(activeWordIndex = -1, activeWordProgress = 0f, isWordSynced = true)
        }

        var low = 0
        var high = words.lastIndex
        var matchedIdx = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (words[mid].startTimeMs <= effectivePos) {
                matchedIdx = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }

        if (matchedIdx < 0) {
            return WordHighlightState(activeWordIndex = -1, activeWordProgress = 0f, isWordSynced = true)
        }

        val word = words[matchedIdx]
        val duration = (word.endTimeMs - word.startTimeMs).coerceAtLeast(1L)
        val progress = if (effectivePos >= word.endTimeMs) {
            1f
        } else {
            ((effectivePos - word.startTimeMs).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        }
        return WordHighlightState(
            activeWordIndex = matchedIdx,
            activeWordProgress = progress,
            isWordSynced = true
        )
    }

    /**
     * Resolves the single currently active complete word strictly from authentic word-level
     * timestamps driven by Media3/ExoPlayer. Adjacent syllables with no trailing whitespace
     * are merged into one word while preserving exact spelling, punctuation, and capitalization.
     *
     * Returns `null` when no line has genuine word timing, before the first word starts,
     * or during an instrumental gap longer than [interWordGraceMs].
     */
    fun findFocusedWordState(
        trackKey: String,
        lines: List<SyncedLyricLine>,
        playbackPositionMs: Long,
        userOffsetMs: Long = 0L,
        embeddedOffsetMs: Long = 0L,
        interWordGraceMs: Long = 220L
    ): FocusedWordState? {
        if (lines.isEmpty()) return null
        val activeState = findActiveLineIndices(
            lines = lines,
            playbackPositionMs = playbackPositionMs,
            userOffsetMs = userOffsetMs,
            embeddedOffsetMs = embeddedOffsetMs
        )
        val primaryIdx = activeState.primaryLineIndex
        if (primaryIdx !in lines.indices) return null

        val line = lines[primaryIdx]
        if (!line.hasWordTiming || line.words.isEmpty()) return null

        val effectivePos = effectivePositionMs(playbackPositionMs, userOffsetMs, embeddedOffsetMs)

        // Group adjacent syllable tokens into complete display words without altering spelling/case/punctuation
        val groups = ArrayList<FocusedWordGroup>(line.words.size)
        var startIdx = 0
        while (startIdx < line.words.size) {
            val sb = StringBuilder()
            val groupStartMs = line.words[startIdx].startTimeMs
            var groupEndMs = line.words[startIdx].endTimeMs
            var cursor = startIdx
            while (cursor < line.words.size) {
                val token = line.words[cursor]
                sb.append(token.text)
                if (token.endTimeMs > groupEndMs) groupEndMs = token.endTimeMs
                cursor++
                if (token.trailingWhitespace.isNotEmpty() || token.text.lastOrNull()?.isWhitespace() == true) break
            }
            val wordText = sb.toString().trim()
            if (wordText.isNotEmpty()) {
                groups.add(
                    FocusedWordGroup(
                        tokenStartIndex = startIdx,
                        text = wordText,
                        startTimeMs = groupStartMs,
                        endTimeMs = groupEndMs.coerceAtLeast(groupStartMs + 1L)
                    )
                )
            }
            startIdx = cursor
        }
        if (groups.isEmpty()) return null
        if (effectivePos < groups.first().startTimeMs) return null

        // Binary search for the latest group whose startTimeMs <= effectivePos
        var low = 0
        var high = groups.lastIndex
        var matched = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (groups[mid].startTimeMs <= effectivePos) {
                matched = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        if (matched < 0) return null

        val g = groups[matched]
        val isPastEnd = effectivePos > g.endTimeMs
        if (isPastEnd && (effectivePos - g.endTimeMs) > interWordGraceMs) {
            return null
        }

        val duration = (g.endTimeMs - g.startTimeMs).coerceAtLeast(1L)
        val progress = if (isPastEnd) 1f else {
            ((effectivePos - g.startTimeMs).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        }
        return FocusedWordState(
            wordKey = "${trackKey}_${primaryIdx}_${g.tokenStartIndex}",
            text = g.text,
            startTimeMs = g.startTimeMs,
            endTimeMs = g.endTimeMs,
            progress = progress,
            wordIndexInLine = matched,
            wordCountInLine = groups.size,
            lineIndex = primaryIdx,
            lineText = line.text,
            isInInterWordGrace = isPastEnd
        )
    }

    private data class FocusedWordGroup(
        val tokenStartIndex: Int,
        val text: String,
        val startTimeMs: Long,
        val endTimeMs: Long
    )

    /**
     * Calculates the ExoPlayer seek target in milliseconds when the user taps [line],
     * accounting for active timing offsets so playback lands cleanly on that line.
     */
    fun calculateSeekPositionForLine(
        line: SyncedLyricLine,
        userOffsetMs: Long = 0L,
        embeddedOffsetMs: Long = 0L
    ): Long {
        if (!line.isTimed) return 0L
        val totalOffset = (userOffsetMs + embeddedOffsetMs)
            .coerceIn(LyricsTimingState.MIN_OFFSET_MS, LyricsTimingState.MAX_OFFSET_MS)
        return (line.startTimeMs - totalOffset).coerceAtLeast(0L)
    }

    /**
     * Calculates the ExoPlayer seek target in milliseconds when the user taps an individual [word].
     * Strictly intended only for lines where [SyncedLyricLine.hasWordTiming] is true.
     */
    fun calculateSeekPositionForWord(
        word: LyricWord,
        userOffsetMs: Long = 0L,
        embeddedOffsetMs: Long = 0L
    ): Long {
        if (word.startTimeMs < 0L) return 0L
        val totalOffset = (userOffsetMs + embeddedOffsetMs)
            .coerceIn(LyricsTimingState.MIN_OFFSET_MS, LyricsTimingState.MAX_OFFSET_MS)
        return (word.startTimeMs - totalOffset).coerceAtLeast(0L)
    }
}
