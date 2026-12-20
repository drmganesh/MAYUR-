package data.lyrics

import domain.lyrics.KpoeLyricsParser
import domain.lyrics.LyricsSearchCandidate
import domain.lyrics.LyricsSyncType
import domain.lyrics.TtmlLyricsParser
import domain.lyrics.WordJsonLyricsParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Primary online word/syllable-level lyrics provider powered by **lrc.red**
 * (adapted from binimum/am-lyrics, MPL-2.0: https://github.com/binimum/am-lyrics).
 *
 * Retrieval order:
 * 1. Direct lookup by ISRC: `GET https://lrc.red/s/{isrc}.song.json`
 * 2. Metadata match: `GET https://lrc.red/match.json?track=...&artist=...&album=...&duration=...`
 * 3. Search fallback: `GET https://lrc.red/search.json?q=...` with strict match/version scoring
 *
 * Only sets [LyricsSearchCandidate.ttmlLyrics] / [LyricsSearchCandidate.wordJsonLyrics] when the
 * returned payload **genuinely parses as [LyricsSyncType.WORD_SYNCED]**. Never fabricates timings.
 */
class LrcRedLyricsClient(
    private val httpClient: OkHttpClient = defaultClient(),
    private val baseUrl: String = "https://lrc.red"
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
        val cleanTitle = LrcLibOnlineLyricsClient.cleanTrackMetadata(title)
        val cleanArtist = LrcLibOnlineLyricsClient.cleanArtistMetadata(artist)
        val cleanAlbum = LrcLibOnlineLyricsClient.cleanAlbumMetadata(album)
        val durationSec = if (durationMs > 0L) (durationMs / 1000L).toInt() else 0

        // 1. Direct ISRC fetch (authoritative)
        val trimmedIsrc = isrc?.trim().orEmpty()
        if (trimmedIsrc.isNotEmpty()) {
            fetchSongByIsrc(trimmedIsrc)?.let { return@withContext it }
        }

        if (cleanTitle.isBlank()) return@withContext null

        // 2. Match endpoint (preferred in am-lyrics)
        if (cleanArtist.isNotBlank()) {
            val matchUrl = "$baseUrl/match.json".toHttpUrl().newBuilder()
                .addQueryParameter("track", cleanTitle)
                .addQueryParameter("artist", cleanArtist)
                .apply {
                    if (cleanAlbum.isNotBlank()) addQueryParameter("album", cleanAlbum)
                    if (durationSec > 0) addQueryParameter("duration", durationSec.toString())
                }
                .build()
                .toString()

            val matchBody = executeGet(httpClient, matchUrl)
            if (matchBody != null) {
                val hitIsrc = pickBestHitIsrc(matchBody, cleanTitle, cleanArtist, cleanAlbum, durationSec, isrc)
                if (!hitIsrc.isNullOrBlank()) {
                    fetchSongByIsrc(hitIsrc)?.let { return@withContext it }
                }
            }
        }

        // 3. Search endpoint fallback
        val q = if (cleanArtist.isNotBlank()) "$cleanTitle $cleanArtist" else cleanTitle
        val searchUrl = "$baseUrl/search.json".toHttpUrl().newBuilder()
            .addQueryParameter("q", q)
            .build()
            .toString()
        val searchBody = executeGet(httpClient, searchUrl) ?: return@withContext null
        val bestHitIsrc = pickBestHitIsrc(searchBody, cleanTitle, cleanArtist, cleanAlbum, durationSec, isrc)
            ?: return@withContext null
        fetchSongByIsrc(bestHitIsrc)
    }

    override suspend fun searchLyrics(
        query: String,
        trackName: String?,
        artistName: String?
    ): List<LyricsSearchCandidate> = withContext(Dispatchers.IO) {
        val q = when {
            query.isNotBlank() -> query.trim()
            !trackName.isNullOrBlank() && !artistName.isNullOrBlank() -> "${trackName.trim()} ${artistName.trim()}"
            !trackName.isNullOrBlank() -> trackName.trim()
            else -> return@withContext emptyList()
        }
        val searchUrl = "$baseUrl/search.json".toHttpUrl().newBuilder()
            .addQueryParameter("q", q)
            .build()
            .toString()
        val body = executeGet(httpClient, searchUrl) ?: return@withContext emptyList()
        val hits = runCatching { JSONObject(body).optJSONArray("hits") }.getOrNull() ?: return@withContext emptyList()

        val results = mutableListOf<LyricsSearchCandidate>()
        for (i in 0 until hits.length().coerceAtMost(5)) {
            val hit = hits.optJSONObject(i) ?: continue
            val hitIsrc = hit.optString("isrc", "").trim()
            if (hitIsrc.isEmpty()) continue
            fetchSongByIsrc(hitIsrc)?.let { results.add(it) }
        }
        results
    }

    internal fun fetchSongByIsrc(isrc: String): LyricsSearchCandidate? {
        val safeIsrc = isrc.trim().filter { it.isLetterOrDigit() || it == '-' }
        if (safeIsrc.isEmpty()) return null
        val songUrl = "$baseUrl/s/$safeIsrc.song.json"
        val body = executeGet(httpClient, songUrl) ?: return null
        return parseSongJsonToCandidate(body, fallbackIsrc = safeIsrc)
    }

    companion object {
        internal const val MAX_LYRICS_RESPONSE_BYTES = 1536L * 1024L

        fun pickBestHitIsrc(
            json: String,
            expectedTitle: String,
            expectedArtist: String,
            expectedAlbum: String,
            expectedDurationSec: Int,
            expectedIsrc: String?
        ): String? {
            val hits = runCatching { JSONObject(json).optJSONArray("hits") }.getOrNull() ?: return null
            if (hits.length() == 0) return null

            val candidates = mutableListOf<LyricsSearchCandidate>()
            for (i in 0 until hits.length().coerceAtMost(12)) {
                val hit = hits.optJSONObject(i) ?: continue
                val hitIsrc = hit.optString("isrc", "").trim().takeIf { it.isNotEmpty() } ?: continue
                val hitTitle = hit.optString("title", "").trim()
                val hitArtist = hit.optString("artist", "").trim()
                val hitAlbum = hit.optString("album", "").trim()
                val hitDuration = hit.optDouble("duration", 0.0).toInt().coerceAtLeast(0)
                candidates.add(
                    LyricsSearchCandidate(
                        id = hitIsrc,
                        title = hitTitle,
                        artist = hitArtist,
                        album = hitAlbum,
                        durationSec = hitDuration,
                        syncedLyrics = null,
                        plainLyrics = null,
                        sourceLabel = "lrc.red",
                        isrc = hitIsrc
                    )
                )
            }
            val best = LrcLibOnlineLyricsClient.selectBestCandidate(
                candidates = candidates,
                expectedTitle = expectedTitle,
                expectedArtist = expectedArtist,
                expectedAlbum = expectedAlbum,
                expectedDurationSec = expectedDurationSec,
                expectedIsrc = expectedIsrc
            )
            return best?.isrc
        }

        fun parseSongJsonToCandidate(body: String, fallbackIsrc: String = ""): LyricsSearchCandidate? {
            return try {
                val root = JSONObject(body)
                val id = root.optString("id", fallbackIsrc).trim().ifEmpty { fallbackIsrc }
                val title = root.optString("title", "").trim()
                val artist = root.optString("artist", "").trim()
                val album = root.optString("album", "").trim()
                val durationSec = root.optDouble("duration", 0.0).toInt().coerceAtLeast(0)
                val rawSourceTtml = root.optString("source", "").takeIf { TtmlLyricsParser.looksLikeTtml(it) }

                val ttmlResult = rawSourceTtml?.let { TtmlLyricsParser.parse(it) }
                val ttmlIsWordSynced = ttmlResult?.syncType == LyricsSyncType.WORD_SYNCED
                val ttmlHasLines = ttmlResult != null && ttmlResult.lines.isNotEmpty()

                val jsonResult = if (!ttmlIsWordSynced) {
                    val lyricsObj = root.optJSONObject("lyrics")
                    if (lyricsObj != null) WordJsonLyricsParser.parseLrcRedSongObject(root, lyricsObj) else null
                } else null
                val jsonIsWordSynced = jsonResult?.syncType == LyricsSyncType.WORD_SYNCED
                val jsonHasLines = jsonResult != null && jsonResult.lines.isNotEmpty()

                if (!ttmlHasLines && !jsonHasLines) return null

                val hasGenuineWordSync = ttmlIsWordSynced || jsonIsWordSynced
                LyricsSearchCandidate(
                    id = id,
                    title = title,
                    artist = artist,
                    album = album,
                    durationSec = durationSec,
                    syncedLyrics = if (!hasGenuineWordSync) rawSourceTtml ?: body else null,
                    plainLyrics = null,
                    sourceLabel = if (ttmlHasLines) "lrc.red TTML" else "lrc.red",
                    isrc = id.takeIf { it.isNotBlank() },
                    ttmlLyrics = if (ttmlIsWordSynced) rawSourceTtml else null,
                    wordJsonLyrics = if (!ttmlIsWordSynced && jsonIsWordSynced) body else null,
                    attribution = "Word-synced lyrics from lrc.red (adapted via am-lyrics, MPL-2.0)"
                )
            } catch (_: Exception) {
                null
            }
        }

        internal fun executeGet(client: OkHttpClient, url: String): String? {
            val safeUrl = util.SecureUrlValidator.parseSafeHttpUrl(
                rawUrl = url,
                allowHttp = false,
                allowPrivateHosts = false
            ) ?: return null
            return try {
                val request = Request.Builder()
                    .url(safeUrl)
                    .header("User-Agent", "MAYUR/1.5.5 (Android Music Player)")
                    .header("Accept", "application/json, application/ttml+xml, text/plain")
                    .get()
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return null
                    val contentType = response.header("Content-Type").orEmpty().lowercase()
                    if (contentType.contains("text/html")) return null // Reject challenge/error HTML pages
                    util.SecureUrlValidator.readBoundedString(
                        body = response.body,
                        maxBytes = MAX_LYRICS_RESPONSE_BYTES
                    ).takeIf { it.isNotBlank() }
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (e: Exception) {
                android.util.Log.w("MultiSourceLyrics", "Fetch failed: ${e.javaClass.simpleName}")
                null
            }
        }

        fun defaultClient(): OkHttpClient = LrcLibOnlineLyricsClient.defaultClient()
    }
}

/**
 * Secondary online word/syllable-level lyrics provider powered by **YouLyPlus / KPoe v2 API**
 * (`lyricsplus.binimum.org` and official mirrors from binimum/am-lyrics, MPL-2.0).
 *
 * Note: Does NOT query Cloudflare-challenged `lyrics-api.binimum.org` and never attempts
 * to bypass bot challenges, DRM, or authentication.
 */
class LyricsPlusOnlineLyricsClient(
    private val httpClient: OkHttpClient = LrcLibOnlineLyricsClient.defaultClient(),
    private val servers: List<String> = DEFAULT_KPOE_SERVERS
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
        val cleanTitle = LrcLibOnlineLyricsClient.cleanTrackMetadata(title)
        val cleanArtist = LrcLibOnlineLyricsClient.cleanArtistMetadata(artist)
        val cleanAlbum = LrcLibOnlineLyricsClient.cleanAlbumMetadata(album)
        val trimmedIsrc = isrc?.trim().orEmpty()
        if ((cleanTitle.isBlank() || cleanArtist.isBlank()) && trimmedIsrc.isEmpty()) return@withContext null

        val durationSec = if (durationMs > 0L) (durationMs / 1000L).toInt() else 0
        var bestLineOnlyFallback: LyricsSearchCandidate? = null

        for (base in servers) {
            val normalizedBase = base.trimEnd('/')
            val urlBuilder = "$normalizedBase/v2/lyrics/get".toHttpUrl().newBuilder()
            if (cleanTitle.isNotBlank()) urlBuilder.addQueryParameter("title", cleanTitle)
            if (cleanArtist.isNotBlank()) urlBuilder.addQueryParameter("artist", cleanArtist)
            if (trimmedIsrc.isNotEmpty()) urlBuilder.addQueryParameter("isrc", trimmedIsrc)
            if (cleanAlbum.isNotBlank()) urlBuilder.addQueryParameter("album", cleanAlbum)
            if (durationSec > 0) urlBuilder.addQueryParameter("duration", durationSec.toString())

            val body = LrcRedLyricsClient.executeGet(httpClient, urlBuilder.build().toString()) ?: continue
            val candidate = parseKpoePayloadToCandidate(body, cleanTitle, cleanArtist, cleanAlbum, durationSec)
                ?: continue

            if (candidate.hasWordLevelLyrics) {
                return@withContext candidate
            }
            if (bestLineOnlyFallback == null && candidate.hasSyncedLyrics) {
                bestLineOnlyFallback = candidate
            }
        }
        bestLineOnlyFallback
    }

    override suspend fun searchLyrics(
        query: String,
        trackName: String?,
        artistName: String?
    ): List<LyricsSearchCandidate> = emptyList()

    companion object {
        val DEFAULT_KPOE_SERVERS = listOf(
            "https://lyricsplus.binimum.org",
            "https://lyricsplus-seven.vercel.app",
            "https://lyricsplus.prjktla.workers.dev",
            "https://lyrics-plus-backend.vercel.app"
        )

        fun parseKpoePayloadToCandidate(
            body: String,
            fallbackTitle: String = "",
            fallbackArtist: String = "",
            fallbackAlbum: String = "",
            fallbackDurationSec: Int = 0
        ): LyricsSearchCandidate? {
            if (!KpoeLyricsParser.looksLikeKpoeJson(body)) return null
            val parsed = KpoeLyricsParser.parse(body)
            if (parsed.lines.isEmpty()) return null

            val isWordSynced = parsed.syncType == LyricsSyncType.WORD_SYNCED
            val meta = parsed.metadata
            val upstreamSource = meta["source"]?.takeIf { it.isNotBlank() } ?: "KPoe"
            val label = "LyricsPlus ($upstreamSource)"

            return LyricsSearchCandidate(
                id = meta["sourceUrl"] ?: "kpoe_${fallbackTitle}_${fallbackArtist}",
                title = meta["title"]?.takeIf { it.isNotBlank() } ?: fallbackTitle,
                artist = meta["artist"]?.takeIf { it.isNotBlank() } ?: fallbackArtist,
                album = meta["album"]?.takeIf { it.isNotBlank() } ?: fallbackAlbum,
                durationSec = fallbackDurationSec,
                syncedLyrics = if (!isWordSynced) body else null,
                plainLyrics = null,
                sourceLabel = label,
                wordJsonLyrics = if (isWordSynced) body else null,
                attribution = "Lyrics from $label (adapted via am-lyrics, MPL-2.0)"
            )
        }
    }
}

/**
 * Unified multi-source online lyrics provider enforcing the exact word-sync-first priority order:
 * 1. **lrc.red** (lossless Apple-style TTML & syllable JSON)
 * 2. **LyricsPlus / YouLyPlus** (KPoe v2 word/syllable JSON + mirrors)
 * 3. **LRCLIB** (line-level LRC / plain text fallback)
 *
 * Guarantees MAYUR never fabricates word timings: if a track only has line-level LRC,
 * it returns that honestly as line-synced.
 */
class CompositeOnlineLyricsProvider(
    private val lrcRedClient: OnlineLyricsProvider = LrcRedLyricsClient(),
    private val lyricsPlusClient: OnlineLyricsProvider = LyricsPlusOnlineLyricsClient(),
    private val lrcLibClient: OnlineLyricsProvider = LrcLibOnlineLyricsClient()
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
    ): LyricsSearchCandidate? {
        var lineOnlyFallback: LyricsSearchCandidate? = null

        // 1. lrc.red (TTML / Word JSON)
        val lrcRedResult = lrcRedClient.fetchExactLyricsWithIsrc(title, artist, album, durationMs, isrc)
        if (lrcRedResult != null) {
            if (lrcRedResult.hasWordLevelLyrics) return lrcRedResult
            lineOnlyFallback = lrcRedResult
        }

        // 2. LyricsPlus / YouLyPlus (KPoe v2 Word / Syllable JSON)
        val lyricsPlusResult = lyricsPlusClient.fetchExactLyricsWithIsrc(title, artist, album, durationMs, isrc)
        if (lyricsPlusResult != null) {
            if (lyricsPlusResult.hasWordLevelLyrics) return lyricsPlusResult
            if (lineOnlyFallback == null && lyricsPlusResult.hasSyncedLyrics) {
                lineOnlyFallback = lyricsPlusResult
            }
        }

        // 3. LRCLIB (genuine line-synced LRC or plain text fallback)
        val lrcLibResult = lrcLibClient.fetchExactLyricsWithIsrc(title, artist, album, durationMs, isrc)
        if (lrcLibResult != null) {
            if (lrcLibResult.hasWordLevelLyrics) return lrcLibResult
            if (lrcLibResult.hasSyncedLyrics) return lrcLibResult
            if (lineOnlyFallback != null) return lineOnlyFallback
            return lrcLibResult
        }

        return lineOnlyFallback
    }

    override suspend fun searchLyrics(
        query: String,
        trackName: String?,
        artistName: String?
    ): List<LyricsSearchCandidate> {
        val wordResults = runCatching { lrcRedClient.searchLyrics(query, trackName, artistName) }
            .getOrDefault(emptyList())
        val lrcLibResults = runCatching { lrcLibClient.searchLyrics(query, trackName, artistName) }
            .getOrDefault(emptyList())

        return (wordResults + lrcLibResults)
            .distinctBy { "${it.sourceLabel}:${it.id}:${it.title.lowercase()}" }
            .sortedByDescending { candidate ->
                when {
                    candidate.hasWordLevelLyrics -> 2
                    candidate.hasSyncedLyrics -> 1
                    else -> 0
                }
            }
    }
}
