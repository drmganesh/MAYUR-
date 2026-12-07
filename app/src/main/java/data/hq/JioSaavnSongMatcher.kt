package data.hq

import com.example.model.Song
import domain.hq.JioSaavnTrack
import domain.hq.SongMatchResult
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Strict multi-signal track matcher preventing wrong-song playback when resolving an optional
 * JioSaavn HQ stream for a track from MAYUR's primary online music provider.
 */
object JioSaavnSongMatcher {

    const val MIN_CONFIDENCE_THRESHOLD = 0.78
    private const val MIN_TITLE_SIMILARITY = 0.72
    private const val MIN_ARTIST_SIMILARITY = 0.45
    private const val MAX_DURATION_DELTA_SEC = 18

    private val EDITION_TAGS = listOf(
        "remix", "live", "instrumental", "karaoke", "acoustic", "unplugged",
        "slowed", "reverb", "lofi", "lo-fi", "cover", "mashup", "8d",
        "sped up", "speed up", "nightcore", "ringtone", "dj mix", "club mix",
        "extended", "reprise", "female version", "male version", "sad version", "duet"
    )

    private val LANGUAGE_KEYWORDS = mapOf(
        "hindi" to setOf("hindi"),
        "tamil" to setOf("tamil"),
        "telugu" to setOf("telugu"),
        "malayalam" to setOf("malayalam"),
        "kannada" to setOf("kannada"),
        "punjabi" to setOf("punjabi"),
        "bengali" to setOf("bengali", "bangla"),
        "marathi" to setOf("marathi"),
        "gujarati" to setOf("gujarati"),
        "odia" to setOf("odia", "oriya"),
        "bhojpuri" to setOf("bhojpuri"),
        "english" to setOf("english")
    )

    private val NOISE_BRACKET_PATTERNS = listOf(
        Regex("\\((?:official\\s*(?:music\\s*)?(?:video|audio|lyric(?:s)?\\s*video|visualizer)|full\\s*(?:song|video|audio)|hd|4k|hq|audio|video\\s*song|lyrical|lyrics|from\\s+[^)]+)\\)", RegexOption.IGNORE_CASE),
        Regex("\\[(?:official\\s*(?:music\\s*)?(?:video|audio|lyric(?:s)?\\s*video|visualizer)|full\\s*(?:song|video|audio)|hd|4k|hq|audio|video\\s*song|lyrical|lyrics|from\\s+[^\\]]+)\\]", RegexOption.IGNORE_CASE)
    )

    private val ARTIST_NOISE_SUFFIX = Regex("\\s*-\\s*topic$", RegexOption.IGNORE_CASE)
    private val FEAT_PATTERN = Regex("\\s*(?:\\(|\\[)?(?:feat\\.?|ft\\.?|featuring)\\s+[^)\\]]*(?:\\)|\\])?", RegexOption.IGNORE_CASE)
    private val NON_ALNUM = Regex("[^\\p{L}\\p{N}\\s]+")
    private val MULTI_SPACE = Regex("\\s+")

    fun buildSearchQuery(song: Song): String {
        val cleanTitle = cleanTitleForMatching(decodeHtmlEntities(song.title))
        val cleanArtist = cleanPrimaryArtist(decodeHtmlEntities(song.artist))
        val parts = buildList {
            if (cleanTitle.isNotBlank()) add(cleanTitle)
            if (cleanArtist.isNotBlank() && !cleanTitle.contains(cleanArtist, ignoreCase = true)) {
                add(cleanArtist)
            }
        }
        return parts.joinToString(" ").trim().take(120)
    }

    fun findBestMatch(
        sourceSong: Song,
        candidates: List<JioSaavnTrack>
    ): SongMatchResult {
        if (candidates.isEmpty()) {
            return SongMatchResult.rejected("No candidate tracks returned by JioSaavn.")
        }
        var bestResult: SongMatchResult? = null
        var bestRejected: SongMatchResult? = null

        for (candidate in candidates) {
            val evaluated = evaluateCandidate(sourceSong, candidate)
            if (evaluated.isConfidentMatch) {
                if (bestResult == null || evaluated.confidenceScore > bestResult.confidenceScore) {
                    bestResult = evaluated
                }
            } else {
                if (bestRejected == null || evaluated.confidenceScore > bestRejected.confidenceScore) {
                    bestRejected = evaluated
                }
            }
        }

        return bestResult
            ?: bestRejected
            ?: SongMatchResult.rejected("No candidate met strict confidence threshold.")
    }

    fun evaluateCandidate(
        sourceSong: Song,
        candidate: JioSaavnTrack
    ): SongMatchResult {
        val rawSourceTitle = decodeHtmlEntities(sourceSong.title)
        val rawSourceArtist = decodeHtmlEntities(sourceSong.artist)
        val rawSourceAlbum = decodeHtmlEntities(sourceSong.album)

        val rawCandTitle = decodeHtmlEntities(candidate.title)
        val rawCandArtists = (candidate.primaryArtists + candidate.featuredArtists)
            .map { decodeHtmlEntities(it) }
            .filter { it.isNotBlank() }
        val rawCandAlbum = decodeHtmlEntities(candidate.albumName)

        val sourceTitleClean = normalizeText(cleanTitleForMatching(rawSourceTitle))
        val candTitleClean = normalizeText(cleanTitleForMatching(rawCandTitle))
        if (sourceTitleClean.isBlank() || candTitleClean.isBlank()) {
            return SongMatchResult.rejected("Empty normalized title.")
        }

        val sourceEditions = extractEditionTags("$rawSourceTitle $rawSourceAlbum")
        val candEditions = extractEditionTags("$rawCandTitle $rawCandAlbum")
        if (sourceEditions != candEditions) {
            return SongMatchResult.rejected(
                reason = "Version/edition mismatch (source=$sourceEditions, candidate=$candEditions).",
                score = 0.15
            )
        }

        val sourceLang = detectLanguageHint("$rawSourceTitle $rawSourceAlbum")
        val candLang = candidate.language.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() }
            ?: detectLanguageHint("$rawCandTitle $rawCandAlbum")
        if (sourceLang != null && candLang != null && !languagesCompatible(sourceLang, candLang)) {
            return SongMatchResult.rejected(
                reason = "Language mismatch (source=$sourceLang, candidate=$candLang).",
                score = 0.20
            )
        }
        val languageScore = when {
            sourceLang != null && candLang != null && languagesCompatible(sourceLang, candLang) -> 1.0
            else -> 0.85
        }

        val titleScore = computeTextSimilarity(sourceTitleClean, candTitleClean)
        if (titleScore < MIN_TITLE_SIMILARITY) {
            return SongMatchResult(
                matchedTrack = null,
                confidenceScore = titleScore * 0.45,
                isConfidentMatch = false,
                titleScore = titleScore,
                rejectionReason = "Title similarity too low (${"%.2f".format(Locale.US, titleScore)})."
            )
        }

        val sourceArtistTokens = splitArtists(rawSourceArtist)
        val candPrimaryTokens = candidate.primaryArtists.flatMap { splitArtists(decodeHtmlEntities(it)) }
        val candAllTokens = rawCandArtists.flatMap { splitArtists(it) }
        val artistScore = computeArtistSimilarity(sourceArtistTokens, candPrimaryTokens, candAllTokens, rawSourceTitle)

        if (sourceArtistTokens.isEmpty() || artistScore < MIN_ARTIST_SIMILARITY) {
            return SongMatchResult(
                matchedTrack = null,
                confidenceScore = (titleScore * 0.40 + artistScore * 0.30),
                isConfidentMatch = false,
                titleScore = titleScore,
                artistScore = artistScore,
                rejectionReason = "Artist verification failed (${"%.2f".format(Locale.US, artistScore)})."
            )
        }

        val sourceDurSec = (sourceSong.durationMs / 1000L).toInt()
        val candDurSec = candidate.durationSec
        val durationScore: Double
        if (sourceDurSec > 0 && candDurSec > 0) {
            val delta = abs(sourceDurSec - candDurSec)
            if (delta > MAX_DURATION_DELTA_SEC) {
                return SongMatchResult(
                    matchedTrack = null,
                    confidenceScore = 0.35,
                    isConfidentMatch = false,
                    titleScore = titleScore,
                    artistScore = artistScore,
                    durationScore = 0.0,
                    rejectionReason = "Duration mismatch (delta=${delta}s, max=${MAX_DURATION_DELTA_SEC}s)."
                )
            }
            durationScore = when {
                delta <= 3 -> 1.0
                delta <= 7 -> 0.92
                delta <= 12 -> 0.80
                else -> 0.65
            }
        } else {
            durationScore = 0.72
        }

        val cleanSourceAlbum = normalizeText(rawSourceAlbum)
            .takeUnless { it.isBlank() || it == "unknown" || it == "unknown album" || it == "online" || it == "yt music" || it == "youtube" }
        val cleanCandAlbum = normalizeText(rawCandAlbum)
        val albumScore = when {
            cleanSourceAlbum != null && cleanCandAlbum.isNotBlank() -> {
                computeTextSimilarity(cleanSourceAlbum, cleanCandAlbum)
            }
            else -> 0.80
        }

        if (candidate.downloadUrls.isEmpty()) {
            return SongMatchResult.rejected("Matched candidate has no stream URLs.", score = 0.0)
        }

        val confidence = (
            titleScore * 0.40 +
                artistScore * 0.32 +
                durationScore * 0.16 +
                albumScore * 0.07 +
                languageScore * 0.05
            ).coerceIn(0.0, 1.0)

        val accepted = confidence >= MIN_CONFIDENCE_THRESHOLD
        return SongMatchResult(
            matchedTrack = if (accepted) candidate else null,
            confidenceScore = confidence,
            isConfidentMatch = accepted,
            titleScore = titleScore,
            artistScore = artistScore,
            durationScore = durationScore,
            albumScore = albumScore,
            languageScore = languageScore,
            rejectionReason = if (accepted) null else "Confidence ${"%.2f".format(Locale.US, confidence)} below threshold $MIN_CONFIDENCE_THRESHOLD."
        )
    }

    fun decodeHtmlEntities(input: String): String {
        if (!input.contains('&')) return input
        return input
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("&apos;", "'")
            .replace("&#039;", "'")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
    }

    internal fun extractEditionTags(text: String): Set<String> {
        val lower = text.lowercase(Locale.ROOT)
        val found = linkedSetOf<String>()
        for (tag in EDITION_TAGS) {
            val pattern = Regex("(^|[^a-z0-9])${Regex.escape(tag)}([^a-z0-9]|$)")
            if (pattern.containsMatchIn(lower)) {
                val canonical = when (tag) {
                    "lo-fi" -> "lofi"
                    "speed up" -> "sped up"
                    "unplugged" -> "acoustic"
                    else -> tag
                }
                found.add(canonical)
            }
        }
        return found
    }

    internal fun cleanTitleForMatching(rawTitle: String): String {
        var cleaned = rawTitle
        for (pattern in NOISE_BRACKET_PATTERNS) {
            cleaned = pattern.replace(cleaned, " ")
        }
        cleaned = FEAT_PATTERN.replace(cleaned, " ")
        if (cleaned.contains('|')) {
            val firstSegment = cleaned.substringBefore('|').trim()
            if (firstSegment.length >= 2) {
                cleaned = firstSegment
            }
        }
        return cleaned.trim()
    }

    private fun cleanPrimaryArtist(rawArtist: String): String {
        val stripped = ARTIST_NOISE_SUFFIX.replace(rawArtist.trim(), "")
        return splitArtists(stripped).firstOrNull().orEmpty()
    }

    private fun splitArtists(raw: String): List<String> {
        val cleaned = ARTIST_NOISE_SUFFIX.replace(raw.trim(), "")
            .replace(Regex("\\b(vevo|official|music|records|t-series|sony music(?: india)?|zee music(?: company)?|saregama|tips official|yrf)\\b", RegexOption.IGNORE_CASE), "")
        return cleaned
            .split(Regex("[,&/•]|\\b(?:feat\\.?|ft\\.?|featuring|with|and|x)\\b", RegexOption.IGNORE_CASE))
            .map { normalizeText(it) }
            .filter { it.length >= 2 }
            .distinct()
    }

    private fun computeArtistSimilarity(
        sourceArtists: List<String>,
        candPrimary: List<String>,
        candAll: List<String>,
        rawSourceTitle: String
    ): Double {
        if (sourceArtists.isEmpty() || candAll.isEmpty()) return 0.0
        var bestPrimary = 0.0
        for (src in sourceArtists) {
            for (cand in candPrimary) {
                bestPrimary = max(bestPrimary, computeTextSimilarity(src, cand))
            }
        }
        if (bestPrimary >= 0.85) return bestPrimary

        var bestAny = bestPrimary
        for (src in sourceArtists) {
            for (cand in candAll) {
                bestAny = max(bestAny, computeTextSimilarity(src, cand) * 0.94)
            }
        }
        if (bestAny < MIN_ARTIST_SIMILARITY) {
            val normalizedFullTitle = normalizeText(rawSourceTitle)
            val mentionedInTitle = candPrimary.any { it.length >= 4 && normalizedFullTitle.contains(it) }
            if (mentionedInTitle) {
                bestAny = max(bestAny, 0.75)
            }
        }
        return bestAny.coerceIn(0.0, 1.0)
    }

    private fun detectLanguageHint(text: String): String? {
        val lower = text.lowercase(Locale.ROOT)
        for ((canonical, keywords) in LANGUAGE_KEYWORDS) {
            if (keywords.any { kw -> Regex("(^|[^a-z])$kw([^a-z]|$)").containsMatchIn(lower) }) {
                return canonical
            }
        }
        return null
    }

    private fun languagesCompatible(a: String, b: String): Boolean {
        val na = a.lowercase(Locale.ROOT).trim()
        val nb = b.lowercase(Locale.ROOT).trim()
        if (na == nb) return true
        if ((na == "bengali" && nb == "bangla") || (na == "bangla" && nb == "bengali")) return true
        if ((na == "odia" && nb == "oriya") || (na == "oriya" && nb == "odia")) return true
        return false
    }

    internal fun normalizeText(input: String): String {
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFKD)
        val withoutDiacritics = decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        return NON_ALNUM.replace(withoutDiacritics.lowercase(Locale.ROOT), " ")
            .let { MULTI_SPACE.replace(it, " ") }
            .trim()
    }

    internal fun computeTextSimilarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isBlank() || b.isBlank()) return 0.0

        val tokensA = a.split(' ').filter { it.isNotBlank() }.toSet()
        val tokensB = b.split(' ').filter { it.isNotBlank() }.toSet()
        val intersection = tokensA.intersect(tokensB).size
        val union = tokensA.union(tokensB).size
        val jaccard = if (union == 0) 0.0 else intersection.toDouble() / union.toDouble()

        val maxLen = max(a.length, b.length)
        val editSim = 1.0 - (levenshteinDistance(a, b).toDouble() / maxLen.toDouble())

        val containmentBonus = if (a.length >= 4 && b.length >= 4 && (a.contains(b) || b.contains(a))) {
            val ratio = min(a.length, b.length).toDouble() / maxLen.toDouble()
            if (ratio >= 0.65) 0.90 else ratio
        } else {
            0.0
        }

        return max(containmentBonus, jaccard * 0.55 + editSim * 0.45).coerceIn(0.0, 1.0)
    }

    private fun levenshteinDistance(s: String, t: String): Int {
        val m = s.length
        val n = t.length
        if (m == 0) return n
        if (n == 0) return m
        var prev = IntArray(n + 1) { it }
        var curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            for (j in 1..n) {
                val cost = if (s[i - 1] == t[j - 1]) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[n]
    }
}
