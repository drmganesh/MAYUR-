package domain.playlistimport

import domain.online.OnlineItemKind
import domain.online.OnlineTrack
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure, deterministic track matching engine that scores candidate MAYUR online tracks against
 * imported track metadata using normalized title, artist, and duration signals.
 *
 * Design guarantees:
 * - Prefers exact title + artist match.
 * - Uses duration proximity as an additional confidence signal.
 * - Avoids low-confidence false matches: anything below [UNCERTAIN_THRESHOLD] is marked
 *   [TrackMatchStatus.UNAVAILABLE] instead of silently replacing with a wrong track.
 * - Flags borderline matches ([UNCERTAIN_THRESHOLD]..<[EXACT_THRESHOLD]) as
 *   [TrackMatchStatus.MATCHED_UNCERTAIN] with top alternates for user review.
 */
object PlaylistTrackMatcher {

    const val EXACT_THRESHOLD = 0.78f
    const val UNCERTAIN_THRESHOLD = 0.54f

    private val BRACKET_NOISE_REGEX = Regex(
        pattern = "[(\\[{]\\s*(official\\s*(music\\s*)?(video|audio|lyric\\s*video|visualizer)|lyrics?|audio|hd|4k|hq|mv|video\\s*oficial|remastered(\\s*\\d{4})?|explicit|clean|album\\s*version|single\\s*version|radio\\s*edit|topic)\\s*[)\\]}]",
        option = RegexOption.IGNORE_CASE
    )
    private val FEAT_REGEX = Regex(
        pattern = "\\b(feat\\.?|ft\\.?|featuring)\\b.*$",
        option = RegexOption.IGNORE_CASE
    )
    private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{N}\\s]+")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val DIACRITICS_REGEX = Regex("\\p{Mn}+")
    private val TOPIC_SUFFIX_REGEX = Regex("\\s*-\\s*topic$", RegexOption.IGNORE_CASE)
    private val VEVO_SUFFIX_REGEX = Regex("vevo$", RegexOption.IGNORE_CASE)

    /**
     * Builds a clean search query suitable for MAYUR's online music providers.
     */
    fun buildSearchQuery(title: String, artist: String): String {
        val cleanTitle = cleanTitleForSearch(title)
        val cleanArtist = cleanPrimaryArtist(artist)
        return when {
            cleanArtist.isBlank() -> cleanTitle
            cleanTitle.contains(cleanArtist, ignoreCase = true) -> cleanTitle
            else -> "$cleanArtist $cleanTitle".trim()
        }
    }

    /**
     * Evaluates a list of online search results against the original imported track metadata.
     */
    fun evaluateCandidates(
        originalTitle: String,
        originalArtist: String,
        originalDurationMs: Long,
        searchResults: List<OnlineTrack>,
        maxAlternates: Int = 5
    ): TrackMatchEvaluation {
        val playableResults = searchResults
            .filter { it.kind == OnlineItemKind.TRACK && !it.isLive && it.contentUrl.isNotBlank() }

        if (playableResults.isEmpty()) {
            return TrackMatchEvaluation(
                status = TrackMatchStatus.UNAVAILABLE,
                confidence = 0f,
                primaryMatch = null,
                alternates = emptyList(),
                errorReason = "No matching track found on available online sources."
            )
        }

        val scored = playableResults.map { candidate ->
            val score = scoreCandidate(
                originalTitle = originalTitle,
                originalArtist = originalArtist,
                originalDurationMs = originalDurationMs,
                candidate = candidate
            )
            TrackMatchCandidate(
                stableId = candidate.stableId,
                serviceId = candidate.serviceId,
                providerKey = candidate.providerKey,
                providerName = candidate.providerName,
                contentUrl = candidate.contentUrl,
                title = candidate.title,
                artist = candidate.artist,
                album = candidate.album,
                durationMs = candidate.durationMs,
                artworkUrl = candidate.artworkUrl,
                confidence = score
            )
        }.sortedByDescending { it.confidence }

        val best = scored.first()
        val alternates = scored.take(maxAlternates)

        return when {
            best.confidence >= EXACT_THRESHOLD -> TrackMatchEvaluation(
                status = TrackMatchStatus.MATCHED_EXACT,
                confidence = best.confidence,
                primaryMatch = best,
                alternates = alternates,
                errorReason = null
            )
            best.confidence >= UNCERTAIN_THRESHOLD -> TrackMatchEvaluation(
                status = TrackMatchStatus.MATCHED_UNCERTAIN,
                confidence = best.confidence,
                primaryMatch = best,
                alternates = alternates,
                errorReason = "Uncertain match (${(best.confidence * 100).toInt()}%) — please review."
            )
            else -> TrackMatchEvaluation(
                status = TrackMatchStatus.UNAVAILABLE,
                confidence = best.confidence,
                primaryMatch = null,
                alternates = alternates.filter { it.confidence >= 0.30f },
                errorReason = "No high-confidence match found (best ${(best.confidence * 100).toInt()}%)."
            )
        }
    }

    internal fun scoreCandidate(
        originalTitle: String,
        originalArtist: String,
        originalDurationMs: Long,
        candidate: OnlineTrack
    ): Float {
        val origTitleNorm = normalizeTitle(originalTitle)
        val candTitleNorm = normalizeTitle(candidate.title)

        val origArtistNorm = normalizeArtist(originalArtist)
        val candArtistNorm = normalizeArtist(candidate.artist)
        val candCombinedNorm = normalizeGeneral("${candidate.artist} ${candidate.title}")

        if (origTitleNorm.isBlank() || candTitleNorm.isBlank()) return 0f

        // 1. Title similarity (0..1)
        val titleSim = computeTitleSimilarity(origTitleNorm, candTitleNorm, origArtistNorm)

        // Penalize live / cover / karaoke / slowed / reverb / remix mismatches when the original doesn't ask for them
        val versionPenalty = computeVersionMismatchPenalty(originalTitle, candidate.title)

        // 2. Artist similarity (0..1)
        val artistSim = if (origArtistNorm.isBlank()) {
            0.70f // Neutral when source playlist omitted artist (e.g. basic M3U)
        } else {
            computeArtistSimilarity(origArtistNorm, candArtistNorm, candCombinedNorm)
        }

        // Guardrail: reject candidates where BOTH title is weak OR artist completely mismatches on a known artist
        if (titleSim < 0.35f) {
            return (titleSim * 0.5f).coerceIn(0f, 0.35f)
        }

        // 3. Duration signal (-0.22..+0.12)
        val durationAdjustment = computeDurationAdjustment(originalDurationMs, candidate.durationMs)

        // Weighted blend: Title 58%, Artist 34%, Exact/Provider bonus + Duration signal
        var score = (titleSim * 0.58f) + (artistSim * 0.34f) + 0.08f * min(titleSim, artistSim)
        score += durationAdjustment
        score -= versionPenalty

        // Strong boost for exact normalized title + exact/strong artist match
        if (origTitleNorm == candTitleNorm && artistSim >= 0.85f && versionPenalty == 0f) {
            score = max(score, 0.92f)
        }

        // Hard cap if artist is known and completely absent from both candidate artist and title
        if (origArtistNorm.isNotBlank() && artistSim < 0.20f) {
            score = min(score, 0.48f)
        }

        return score.coerceIn(0f, 1f)
    }

    private fun computeTitleSimilarity(
        origTitleNorm: String,
        candTitleNorm: String,
        origArtistNorm: String
    ): Float {
        if (origTitleNorm == candTitleNorm) return 1f

        // Some YouTube titles are formatted "Artist - Song Title"; strip leading artist prefix if present
        val strippedCand = if (origArtistNorm.isNotBlank() && candTitleNorm.startsWith("$origArtistNorm ")) {
            candTitleNorm.removePrefix("$origArtistNorm ").trim()
        } else {
            candTitleNorm
        }
        if (origTitleNorm == strippedCand) return 0.96f

        val tokenScore = tokenOverlapScore(origTitleNorm, strippedCand)
        val levenshteinScore = normalizedLevenshtein(origTitleNorm, strippedCand)
        val containmentBonus = if (
            origTitleNorm.length >= 4 &&
            (strippedCand.contains(origTitleNorm) || origTitleNorm.contains(strippedCand))
        ) {
            val lenRatio = min(origTitleNorm.length, strippedCand.length).toFloat() /
                max(origTitleNorm.length, strippedCand.length).toFloat()
            0.55f + 0.40f * lenRatio
        } else {
            0f
        }

        return max(max(tokenScore, levenshteinScore), containmentBonus).coerceIn(0f, 1f)
    }

    private fun computeArtistSimilarity(
        origArtistNorm: String,
        candArtistNorm: String,
        candCombinedNorm: String
    ): Float {
        if (origArtistNorm.isBlank()) return 0.70f
        if (origArtistNorm == candArtistNorm) return 1f

        val origPrimary = origArtistNorm.split(" ", ",", "&").filter { it.length >= 2 }
        if (origPrimary.isEmpty()) return 0.5f

        val directToken = tokenOverlapScore(origArtistNorm, candArtistNorm)
        val directLev = normalizedLevenshtein(origArtistNorm, candArtistNorm)

        // Check if artist name appears cleanly inside candidate title/uploader combined (common on YT: "Arijit Singh - Tum Hi Ho")
        val combinedContainsFull = candCombinedNorm.contains(origArtistNorm)
        val primaryTokensInCombined = origPrimary.count { candCombinedNorm.contains(it) }.toFloat() / origPrimary.size.toFloat()

        var best = max(directToken, directLev)
        if (combinedContainsFull) {
            best = max(best, 0.92f)
        } else if (primaryTokensInCombined >= 0.80f) {
            best = max(best, 0.82f)
        } else if (primaryTokensInCombined >= 0.50f) {
            best = max(best, 0.58f)
        }
        return best.coerceIn(0f, 1f)
    }

    private fun computeDurationAdjustment(originalMs: Long, candidateMs: Long): Float {
        if (originalMs <= 0L || candidateMs <= 0L) return 0f
        val diffSec = abs(originalMs - candidateMs) / 1000L
        return when {
            diffSec <= 4L -> +0.10f
            diffSec <= 10L -> +0.06f
            diffSec <= 18L -> +0.02f
            diffSec <= 35L -> -0.05f
            diffSec <= 75L -> -0.14f
            else -> -0.24f
        }
    }

    private fun computeVersionMismatchPenalty(originalTitle: String, candidateTitle: String): Float {
        val origLow = originalTitle.lowercase(Locale.ROOT)
        val candLow = candidateTitle.lowercase(Locale.ROOT)
        val qualifiers = listOf(
            "karaoke" to 0.35f,
            "instrumental" to 0.25f,
            "8d audio" to 0.25f,
            "slowed" to 0.25f,
            "reverb" to 0.20f,
            "sped up" to 0.25f,
            "nightcore" to 0.30f,
            "cover" to 0.24f,
            "remix" to 0.20f,
            "live" to 0.16f,
            "acoustic" to 0.16f,
            "lofi" to 0.20f,
            "lo-fi" to 0.20f,
            "mashup" to 0.30f,
            "reaction" to 0.45f,
            "tutorial" to 0.45f,
            "piano version" to 0.28f
        )
        var penalty = 0f
        for ((keyword, weight) in qualifiers) {
            val inCand = candLow.contains(keyword)
            val inOrig = origLow.contains(keyword)
            if (inCand && !inOrig) {
                penalty += weight
            }
        }
        return penalty.coerceAtMost(0.55f)
    }

    fun normalizeTitle(raw: String): String {
        val withoutBrackets = BRACKET_NOISE_REGEX.replace(raw, " ")
        val withoutFeat = FEAT_REGEX.replace(withoutBrackets, " ")
        return normalizeGeneral(withoutFeat)
    }

    fun normalizeArtist(raw: String): String {
        val withoutTopic = TOPIC_SUFFIX_REGEX.replace(raw.trim(), "")
        val primary = withoutTopic
            .substringBefore(',')
            .substringBefore(" & ")
            .substringBefore(" feat.")
            .substringBefore(" ft.")
            .substringBefore(" x ")
            .trim()
        val withoutVevo = VEVO_SUFFIX_REGEX.replace(primary, "")
        return normalizeGeneral(withoutVevo)
    }

    private fun cleanTitleForSearch(raw: String): String {
        val cleaned = BRACKET_NOISE_REGEX.replace(raw, " ")
        return WHITESPACE_REGEX.replace(cleaned, " ").trim()
    }

    private fun cleanPrimaryArtist(raw: String): String {
        val cleaned = TOPIC_SUFFIX_REGEX.replace(raw.trim(), "")
            .substringBefore(',')
            .trim()
        return WHITESPACE_REGEX.replace(cleaned, " ").trim()
    }

    private fun normalizeGeneral(raw: String): String {
        if (raw.isBlank()) return ""
        val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFKD)
        val ascii = DIACRITICS_REGEX.replace(decomposed, "")
            .lowercase(Locale.ROOT)
        val alnum = NON_ALNUM_REGEX.replace(ascii, " ")
        return WHITESPACE_REGEX.replace(alnum, " ").trim()
    }

    private fun tokenOverlapScore(a: String, b: String): Float {
        val tokensA = a.split(' ').filter { it.isNotBlank() }.toSet()
        val tokensB = b.split(' ').filter { it.isNotBlank() }.toSet()
        if (tokensA.isEmpty() || tokensB.isEmpty()) return 0f
        val intersection = tokensA.intersect(tokensB).size.toFloat()
        val union = tokensA.union(tokensB).size.toFloat()
        val jaccard = intersection / union
        val recall = intersection / tokensA.size.toFloat()
        return (jaccard * 0.55f + recall * 0.45f).coerceIn(0f, 1f)
    }

    private fun normalizedLevenshtein(a: String, b: String): Float {
        if (a == b) return 1f
        if (a.isEmpty() || b.isEmpty()) return 0f
        val maxLen = max(a.length, b.length)
        if (maxLen > 140) {
            return tokenOverlapScore(a, b)
        }
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            val ca = a[i - 1]
            for (j in 1..b.length) {
                val cost = if (ca == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            System.arraycopy(curr, 0, prev, 0, b.length + 1)
        }
        return (1f - (prev[b.length].toFloat() / maxLen.toFloat())).coerceIn(0f, 1f)
    }
}
