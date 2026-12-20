package data.lyrics

import domain.lyrics.LyricsSearchCandidate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Online lyrics client powered by the open, public LRCLIB API (https://lrclib.net).
 *
 * Strictly validates returned track metadata (title/artist/album/duration/version/ISRC) before
 * auto-matching so MAYUR never silently attaches lyrics belonging to a different remix, cover,
 * live recording, or unrelated track.
 */
interface OnlineLyricsProvider {
    suspend fun fetchExactLyrics(
        title: String,
        artist: String,
        album: String = "",
        durationMs: Long = 0L
    ): LyricsSearchCandidate?

    suspend fun fetchExactLyricsWithIsrc(
        title: String,
        artist: String,
        album: String = "",
        durationMs: Long = 0L,
        isrc: String? = null
    ): LyricsSearchCandidate? = fetchExactLyrics(title, artist, album, durationMs)

    suspend fun searchLyrics(
        query: String,
        trackName: String? = null,
        artistName: String? = null
    ): List<LyricsSearchCandidate>
}

class LrcLibOnlineLyricsClient(
    private val httpClient: OkHttpClient = defaultClient(),
    private val baseUrl: String = "https://lrclib.net/api"
) : OnlineLyricsProvider {

    override suspend fun fetchExactLyrics(
        title: String,
        artist: String,
        album: String,
        durationMs: Long
    ): LyricsSearchCandidate? = fetchExactLyricsWithIsrc(title, artist, album, durationMs, isrc = null)

    override suspend fun fetchExactLyricsWithIsrc(
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        isrc: String?
    ): LyricsSearchCandidate? = withContext(Dispatchers.IO) {
        val cleanTitle = cleanTrackMetadata(title)
        val cleanArtist = cleanArtistMetadata(artist)
        val cleanAlbum = cleanAlbumMetadata(album)
        if (cleanTitle.isBlank()) return@withContext null

        val durationSec = if (durationMs > 0L) (durationMs / 1000L).toInt() else 0

        // 1. Try exact endpoint first when artist & duration are known
        if (cleanArtist.isNotBlank() && durationSec > 0) {
            val exactUrlBuilder = "$baseUrl/get".toHttpUrl().newBuilder()
                .addQueryParameter("track_name", cleanTitle)
                .addQueryParameter("artist_name", cleanArtist)
                .addQueryParameter("duration", durationSec.toString())
            if (cleanAlbum.isNotBlank()) {
                exactUrlBuilder.addQueryParameter("album_name", cleanAlbum)
            }

            val exactBody = executeGet(exactUrlBuilder.build().toString())
            if (exactBody != null) {
                val parsed = parseCandidateObject(exactBody)
                if (parsed != null && isConfidentMatch(parsed, cleanTitle, cleanArtist, durationSec, isrc)) {
                    return@withContext parsed
                }
            }
        }

        // 2. Fall back to search endpoint with strict version, duration & metadata scoring
        val searchCandidates = searchLyrics(
            query = if (cleanArtist.isNotBlank()) "$cleanTitle $cleanArtist" else cleanTitle,
            trackName = cleanTitle,
            artistName = cleanArtist.takeIf { it.isNotBlank() }
        )

        selectBestCandidate(searchCandidates, cleanTitle, cleanArtist, cleanAlbum, durationSec, isrc)
    }

    override suspend fun searchLyrics(
        query: String,
        trackName: String?,
        artistName: String?
    ): List<LyricsSearchCandidate> = withContext(Dispatchers.IO) {
        val trimmedQuery = query.trim()
        val trimmedTrack = trackName?.trim().orEmpty()
        val trimmedArtist = artistName?.trim().orEmpty()
        if (trimmedQuery.isBlank() && trimmedTrack.isBlank()) return@withContext emptyList()

        val urlBuilder = "$baseUrl/search".toHttpUrl().newBuilder()
        if (trimmedTrack.isNotBlank()) {
            urlBuilder.addQueryParameter("track_name", trimmedTrack)
            if (trimmedArtist.isNotBlank()) {
                urlBuilder.addQueryParameter("artist_name", trimmedArtist)
            }
        } else {
            urlBuilder.addQueryParameter("q", trimmedQuery)
        }

        val body = executeGet(urlBuilder.build().toString()) ?: return@withContext emptyList()
        parseCandidateArray(body)
    }

    private fun executeGet(url: String): String? {
        val safeUrl = util.SecureUrlValidator.parseSafeHttpUrl(
            rawUrl = url,
            allowHttp = false,
            allowPrivateHosts = false
        ) ?: return null
        return try {
            val request = Request.Builder()
                .url(safeUrl)
                .header("User-Agent", "MAYUR/1.5.4 (Android Music Player)")
                .header("Accept", "application/json")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                util.SecureUrlValidator.readBoundedString(
                    body = response.body,
                    maxBytes = 1024L * 1024L
                ).takeIf { it.isNotBlank() }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            android.util.Log.w("OnlineLyricsClient", "Lyrics fetch failed: ${e.javaClass.simpleName}")
            null
        }
    }

    private fun parseCandidateObject(json: String): LyricsSearchCandidate? {
        return try {
            val obj = JSONObject(json)
            fromJsonObject(obj)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseCandidateArray(json: String): List<LyricsSearchCandidate> {
        return try {
            val arr = JSONArray(json)
            val result = mutableListOf<LyricsSearchCandidate>()
            for (i in 0 until arr.length().coerceAtMost(25)) {
                val obj = arr.optJSONObject(i) ?: continue
                fromJsonObject(obj)?.let { result.add(it) }
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fromJsonObject(obj: JSONObject): LyricsSearchCandidate? {
        val synced = obj.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
        val plain = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" }
        val instrumental = obj.optBoolean("instrumental", false)
        if (synced == null && plain == null && !instrumental) return null

        val isrc = obj.optString("isrc", "").takeIf { it.isNotBlank() && it != "null" }
        val id = obj.opt("id")?.toString() ?: "${obj.optString("trackName")}_${obj.optString("artistName")}"
        return LyricsSearchCandidate(
            id = id,
            title = obj.optString("trackName", obj.optString("name", "")).trim(),
            artist = obj.optString("artistName", "").trim(),
            album = obj.optString("albumName", "").trim(),
            durationSec = obj.optDouble("duration", 0.0).toInt().coerceAtLeast(0),
            syncedLyrics = synced,
            plainLyrics = plain,
            instrumental = instrumental,
            sourceLabel = "LRCLIB",
            isrc = isrc,
            attribution = "Lyrics provided by LRCLIB (lrclib.net)"
        )
    }

    companion object {
        private val noiseSuffixRegex = Regex(
            """\s*[\(\[](?:official\s*(?:music\s*)?video|official\s*audio|lyrics?|audio|hd|4k|hq|visualizer|mv|remastered(?:\s*\d{4})?|explicit|clean)[\)\]]""",
            RegexOption.IGNORE_CASE
        )

        private val versionMarkers = listOf(
            "remix",
            "live",
            "acoustic",
            "cover",
            "karaoke",
            "instrumental",
            "sped up",
            "slowed",
            "reverb",
            "nightcore",
            "piano version",
            "unplugged",
            "demo",
            "8d"
        )

        fun cleanTrackMetadata(raw: String): String {
            return raw.replace(noiseSuffixRegex, "")
                .replace(Regex("""\s+"""), " ")
                .trim()
        }

        fun cleanArtistMetadata(raw: String): String {
            if (raw.equals("Unknown Artist", ignoreCase = true) || raw.equals("<unknown>", ignoreCase = true)) {
                return ""
            }
            return raw.replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s*(?:ft\.|feat\.|featuring).*""", RegexOption.IGNORE_CASE), "")
                .trim()
        }

        fun cleanAlbumMetadata(raw: String): String {
            val trimmed = raw.trim()
            return if (trimmed.equals("Unknown Album", ignoreCase = true) ||
                trimmed.equals("Online Stream", ignoreCase = true) ||
                trimmed.equals("<unknown>", ignoreCase = true)
            ) "" else trimmed
        }

        fun selectBestCandidate(
            candidates: List<LyricsSearchCandidate>,
            expectedTitle: String,
            expectedArtist: String,
            expectedAlbum: String = "",
            expectedDurationSec: Int = 0,
            expectedIsrc: String? = null
        ): LyricsSearchCandidate? {
            return candidates
                .filter { isConfidentMatch(it, expectedTitle, expectedArtist, expectedDurationSec, expectedIsrc) }
                .maxByOrNull { candidateScore(it, expectedTitle, expectedArtist, expectedAlbum, expectedDurationSec, expectedIsrc) }
        }

        fun isConfidentMatch(
            candidate: LyricsSearchCandidate,
            expectedTitle: String,
            expectedArtist: String,
            expectedDurationSec: Int,
            expectedIsrc: String? = null
        ): Boolean {
            // Exact ISRC match is globally authoritative when available
            if (!expectedIsrc.isNullOrBlank() && !candidate.isrc.isNullOrBlank() &&
                expectedIsrc.equals(candidate.isrc, ignoreCase = true)
            ) {
                return true
            }

            val candTitle = normalizeForMatch(candidate.title)
            val expTitle = normalizeForMatch(expectedTitle)
            if (candTitle.isBlank() || expTitle.isBlank()) return false

            val titleMatches = candTitle == expTitle ||
                candTitle.contains(expTitle) ||
                expTitle.contains(candTitle)
            if (!titleMatches) return false

            // Guard against matching a remix/live/acoustic/cover/karaoke/sped-up version unless requested
            if (hasVersionMismatch(expTitle, candTitle)) {
                return false
            }

            if (expectedArtist.isNotBlank() && !expectedArtist.equals("Unknown Artist", ignoreCase = true)) {
                val candArtist = normalizeForMatch(candidate.artist)
                val expArtist = normalizeForMatch(expectedArtist)
                val artistWords = expArtist.split(" ").filter { it.length >= 2 }
                val artistMatches = candArtist == expArtist ||
                    candArtist.contains(expArtist) ||
                    expArtist.contains(candArtist) ||
                    (artistWords.isNotEmpty() && artistWords.any { candArtist.contains(it) })
                if (!artistMatches) return false
            }

            // Tighter duration tolerance prevents matching edits, radio cuts, or extended mixes
            if (expectedDurationSec > 20 && candidate.durationSec > 20) {
                if (abs(candidate.durationSec - expectedDurationSec) > 10) {
                    return false
                }
            }
            return true
        }

        fun candidateScore(
            candidate: LyricsSearchCandidate,
            expectedTitle: String,
            expectedArtist: String,
            expectedAlbum: String = "",
            expectedDurationSec: Int = 0,
            expectedIsrc: String? = null
        ): Int {
            var score = 0
            if (candidate.hasWordLevelLyrics) score += 150
            if (candidate.hasSyncedLyrics) score += 100
            if (!expectedIsrc.isNullOrBlank() && !candidate.isrc.isNullOrBlank() &&
                expectedIsrc.equals(candidate.isrc, ignoreCase = true)
            ) {
                score += 80
            }
            if (normalizeForMatch(candidate.title) == normalizeForMatch(expectedTitle)) score += 30
            if (expectedArtist.isNotBlank() && normalizeForMatch(candidate.artist) == normalizeForMatch(expectedArtist)) score += 25
            if (expectedAlbum.isNotBlank() && candidate.album.isNotBlank()) {
                val expAlb = normalizeForMatch(expectedAlbum)
                val candAlb = normalizeForMatch(candidate.album)
                if (candAlb == expAlb) score += 20
                else if (candAlb.contains(expAlb) || expAlb.contains(candAlb)) score += 10
            }
            if (expectedDurationSec > 0 && candidate.durationSec > 0) {
                val diff = abs(candidate.durationSec - expectedDurationSec)
                score += (20 - diff * 2).coerceAtLeast(0)
            }
            return score
        }

        internal fun hasVersionMismatch(normalizedExpectedTitle: String, normalizedCandidateTitle: String): Boolean {
            for (marker in versionMarkers) {
                val expectedHas = containsWordOrPhrase(normalizedExpectedTitle, marker)
                val candidateHas = containsWordOrPhrase(normalizedCandidateTitle, marker)
                if (expectedHas != candidateHas) return true
            }
            return false
        }

        private fun containsWordOrPhrase(text: String, phrase: String): Boolean {
            return " $text ".contains(" $phrase ")
        }

        private fun normalizeForMatch(text: String): String {
            return text.lowercase()
                .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
        }

        fun defaultClient(): OkHttpClient {
            val builder = OkHttpClient.Builder()
                .connectTimeout(7, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(7, TimeUnit.SECONDS)
                .callTimeout(12, TimeUnit.SECONDS)
            util.SecureUrlValidator.applyMayurNetworkSecurity(
                builder = builder,
                allowHttp = false,
                allowPrivateHosts = false,
                allowedHosts = ALLOWED_LYRICS_HOSTS
            )
            return builder.build().also {
                data.network.InternetActivityProtectionController.registerBackgroundHttpClient(it)
            }
        }

        val ALLOWED_LYRICS_HOSTS: Set<String> = setOf(
            "lrclib.net",
            "lrc.red",
            "lyricsplus.binimum.org",
            "lyricsplus-seven.vercel.app",
            "lyricsplus.prjktla.workers.dev",
            "lyrics-plus-backend.vercel.app"
        )
    }
}
