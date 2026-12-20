package domain.lyrics

/**
 * Clean, modular contract for optional user-controlled word-level lyrics alignment.
 *
 * Design principles (inspired by 0xaadesh/SingAlongSync):
 * - No Python, WhisperX, Demucs, or CUDA runtime is bundled inside the Android APK.
 * - No user audio, listening history, or taste data is uploaded automatically.
 * - Users may import externally generated word-level JSON / TTML alignments locally.
 * - Alignment results are validated against track duration and confidence thresholds,
 *   falling back cleanly to line-level sync when unreliable.
 */
data class WordAlignmentRequest(
    val trackKey: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val baselineLines: List<SyncedLyricLine>
)

sealed class WordAlignmentResult {
    data class Success(
        val alignedLines: List<SyncedLyricLine>,
        val averageConfidence: Float,
        val rawJsonOrTtml: String,
        val engineLabel: String
    ) : WordAlignmentResult()

    data class LowConfidenceFallback(
        val lineSyncedFallback: List<SyncedLyricLine>,
        val averageConfidence: Float,
        val reason: String
    ) : WordAlignmentResult()

    data class Unavailable(val reason: String) : WordAlignmentResult()
}

interface WordAlignmentEngine {
    val engineName: String
    val requiresUserAction: Boolean
    val supportsLocalOfflineProcessing: Boolean

    suspend fun alignLyrics(request: WordAlignmentRequest): WordAlignmentResult
}

/**
 * Default built-in alignment engine indicating on-device WhisperX/Demucs is intentionally not bundled.
 * Users can import word-level JSON or TTML files generated externally (e.g., via SingAlongSync).
 */
class ExternalAlignmentImportNoticeEngine : WordAlignmentEngine {
    override val engineName: String = "External Local Alignment Import"
    override val requiresUserAction: Boolean = true
    override val supportsLocalOfflineProcessing: Boolean = true

    override suspend fun alignLyrics(request: WordAlignmentRequest): WordAlignmentResult {
        return WordAlignmentResult.Unavailable(
            "Heavy ML alignment models (WhisperX/Demucs) are not bundled to keep MAYUR fast and private. " +
                "Import a .ttml or SingAlongSync-compatible word-level .json file locally to enable word-by-word sync."
        )
    }
}

/**
 * Validates externally supplied word alignment data against track duration, monotone ordering,
 * repeated words, overlapping vocals, and minimum confidence thresholds.
 */
object WordAlignmentValidator {

    const val MIN_AVERAGE_CONFIDENCE: Float = 0.45f

    fun validate(
        candidateLines: List<SyncedLyricLine>,
        durationMs: Long,
        rawPayload: String,
        engineLabel: String = "Word Alignment Import",
        minAverageConfidence: Float = MIN_AVERAGE_CONFIDENCE
    ): WordAlignmentResult {
        if (candidateLines.isEmpty()) {
            return WordAlignmentResult.Unavailable("No lyric lines found in alignment payload.")
        }

        val validated = LyricsDocumentParser.validateTimestampsAgainstDuration(candidateLines, durationMs)
        val allWords = validated.flatMap { it.words }
        if (allWords.isEmpty()) {
            return WordAlignmentResult.LowConfidenceFallback(
                lineSyncedFallback = validated,
                averageConfidence = 0f,
                reason = "Alignment file contains line timings only (no word-level timestamps)."
            )
        }

        // Verify at least 75% of words have valid non-negative monotone durations
        var validWordCount = 0
        for (line in validated) {
            var prevStart = -1L
            for (word in line.words) {
                if (word.startTimeMs >= 0L && word.endTimeMs >= word.startTimeMs && word.startTimeMs >= prevStart) {
                    validWordCount++
                    prevStart = word.startTimeMs
                }
            }
        }
        val validityRatio = validWordCount.toFloat() / allWords.size.toFloat()
        if (validityRatio < 0.75f) {
            val stripped = validated.map {
                it.copy(words = emptyList(), timingQuality = if (it.isTimed) LyricTimingQuality.LINE_ONLY else LyricTimingQuality.NONE)
            }
            return WordAlignmentResult.LowConfidenceFallback(
                lineSyncedFallback = stripped,
                averageConfidence = validityRatio,
                reason = "Word timestamps failed ordering validation; using line-level sync."
            )
        }

        val confidences = allWords.mapNotNull { it.confidence }
        val avgConf = if (confidences.isNotEmpty()) confidences.average().toFloat() else 1.0f
        if (avgConf < minAverageConfidence) {
            val stripped = validated.map {
                it.copy(words = emptyList(), timingQuality = if (it.isTimed) LyricTimingQuality.LINE_ONLY else LyricTimingQuality.NONE)
            }
            return WordAlignmentResult.LowConfidenceFallback(
                lineSyncedFallback = stripped,
                averageConfidence = avgConf,
                reason = "Average alignment confidence (${(avgConf * 100).toInt()}%) is below threshold; using line-level sync."
            )
        }

        return WordAlignmentResult.Success(
            alignedLines = validated,
            averageConfidence = avgConf,
            rawJsonOrTtml = rawPayload,
            engineLabel = engineLabel
        )
    }
}
