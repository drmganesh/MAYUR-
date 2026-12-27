package data.hq

import domain.hq.JioSaavnAlbum
import domain.hq.JioSaavnArtist
import domain.hq.JioSaavnLyrics
import domain.hq.JioSaavnPlaylist
import domain.hq.JioSaavnTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import util.SecureUrlValidator
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Extended catalog repository covering the `anirudhanishal/jiosaavn` REST API endpoints:
 * - `GET /api/search?query=...&page=...&limit=...`
 * - `GET /api/albums?id=...` or `?link=...`
 * - `GET /api/artists/{id}` or `/api/artists?id=...` or `?link=...`
 * - `GET /api/playlists?id=...&page=...&limit=...` or `?link=...`
 * - `GET /api/lyrics?id=...` or `?link=...`
 *
 * Only non-expiring metadata is cached in memory (short LRU TTL). Expiring stream URLs are
 * never persisted to disk, and all remote URLs pass [SecureUrlValidator] HTTPS/SSRF checks.
 */
class JioSaavnCatalogRepository(
    private val okHttpClient: OkHttpClient = JioSaavnSearchRepository.defaultClient(),
    private val baseUrls: List<String> = JioSaavnSearchRepository.DEFAULT_BASE_URLS,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val allowPrivateHostsForTests: Boolean = false
) {

    data class GlobalSearchResult(
        val songs: List<JioSaavnTrack>,
        val albums: List<JioSaavnAlbum>,
        val artists: List<JioSaavnArtist>,
        val playlists: List<JioSaavnPlaylist>
    )

    sealed class CatalogResult<out T> {
        data class Success<T>(val data: T, val endpointHost: String, val fromCache: Boolean = false) : CatalogResult<T>()
        data class Failure(val message: String, val httpStatusCode: Int? = null) : CatalogResult<Nothing>()
    }

    private data class CacheEntry<T>(val value: T, val host: String, val cachedAtMs: Long)

    private val metadataCache = object : LinkedHashMap<String, CacheEntry<Any>>(MAX_CACHE_ENTRIES + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry<Any>>?): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<CatalogResult<Any>>>()

    fun clearCache() {
        synchronized(metadataCache) { metadataCache.clear() }
    }

    suspend fun searchAll(query: String, page: Int = 1, limit: Int = 10): CatalogResult<GlobalSearchResult> {
        val clean = query.trim()
        if (clean.isBlank()) return CatalogResult.Failure("Search query is empty.")
        val key = "all:${clean.lowercase(Locale.ROOT)}:$page:$limit"
        return executeCached(
            cacheKey = key,
            ttlMs = METADATA_TTL_MS,
            pathBuilder = { base ->
                listOf(
                    base.newBuilder()
                        .addPathSegments("api/search")
                        .addQueryParameter("query", clean)
                        .addQueryParameter("page", page.coerceAtLeast(1).toString())
                        .addQueryParameter("limit", limit.coerceIn(1, 20).toString())
                        .build()
                )
            },
            parser = { body -> parseGlobalSearchJson(body, clockMs(), allowPrivateHostsForTests) }
        )
    }

    suspend fun fetchAlbum(id: String? = null, link: String? = null): CatalogResult<JioSaavnAlbum> {
        val cleanId = id?.trim()?.takeIf { it.isNotBlank() }
        val cleanLink = validateLinkParam(link)
        if (cleanId == null && cleanLink == null) return CatalogResult.Failure("Valid album ID or link is required.")
        val key = "album:${cleanId ?: cleanLink}"
        return executeCached(
            cacheKey = key,
            ttlMs = METADATA_TTL_MS,
            pathBuilder = { base ->
                val b = base.newBuilder().addPathSegments("api/albums")
                if (cleanId != null) b.addQueryParameter("id", cleanId) else b.addQueryParameter("link", cleanLink)
                listOf(b.build())
            },
            parser = { body -> parseAlbumResponseJson(body, clockMs(), allowPrivateHostsForTests) }
        )
    }

    suspend fun fetchArtist(id: String? = null, link: String? = null): CatalogResult<JioSaavnArtist> {
        val cleanId = id?.trim()?.takeIf { it.isNotBlank() }
        val cleanLink = validateLinkParam(link)
        if (cleanId == null && cleanLink == null) return CatalogResult.Failure("Valid artist ID or link is required.")
        val key = "artist:${cleanId ?: cleanLink}"
        return executeCached(
            cacheKey = key,
            ttlMs = METADATA_TTL_MS,
            pathBuilder = { base ->
                if (cleanId != null) {
                    listOf(
                        base.newBuilder().addPathSegments("api/artists").addPathSegment(cleanId).build(),
                        base.newBuilder().addPathSegments("api/artists").addQueryParameter("id", cleanId).build()
                    )
                } else {
                    listOf(base.newBuilder().addPathSegments("api/artists").addQueryParameter("link", cleanLink).build())
                }
            },
            parser = { body -> parseArtistResponseJson(body, clockMs(), allowPrivateHostsForTests) }
        )
    }

    suspend fun fetchPlaylist(
        id: String? = null,
        link: String? = null,
        page: Int = 1,
        limit: Int = 25
    ): CatalogResult<JioSaavnPlaylist> {
        val cleanId = id?.trim()?.takeIf { it.isNotBlank() }
        val cleanLink = validateLinkParam(link)
        if (cleanId == null && cleanLink == null) return CatalogResult.Failure("Valid playlist ID or link is required.")
        val key = "playlist:${cleanId ?: cleanLink}:$page:$limit"
        return executeCached(
            cacheKey = key,
            ttlMs = METADATA_TTL_MS,
            pathBuilder = { base ->
                val b = base.newBuilder()
                    .addPathSegments("api/playlists")
                    .addQueryParameter("page", page.coerceAtLeast(1).toString())
                    .addQueryParameter("limit", limit.coerceIn(1, 50).toString())
                if (cleanId != null) b.addQueryParameter("id", cleanId) else b.addQueryParameter("link", cleanLink)
                listOf(b.build())
            },
            parser = { body -> parsePlaylistResponseJson(body, clockMs(), allowPrivateHostsForTests) }
        )
    }

    suspend fun fetchLyrics(songId: String): CatalogResult<JioSaavnLyrics> {
        val cleanId = songId.trim()
        if (cleanId.isBlank()) return CatalogResult.Failure("Valid song ID is required.")
        val key = "lyrics:$cleanId"
        return executeCached(
            cacheKey = key,
            ttlMs = LYRICS_TTL_MS,
            pathBuilder = { base ->
                listOf(
                    base.newBuilder()
                        .addPathSegments("api/lyrics")
                        .addQueryParameter("id", cleanId)
                        .build()
                )
            },
            parser = { body -> parseLyricsResponseJson(cleanId, body) }
        )
    }

    private fun validateLinkParam(link: String?): String? {
        val trimmed = link?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return SecureUrlValidator.parseSafeHttpUrl(
            rawUrl = trimmed,
            allowHttp = allowPrivateHostsForTests,
            allowPrivateHosts = allowPrivateHostsForTests
        )?.toString()
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : Any> executeCached(
        cacheKey: String,
        ttlMs: Long,
        pathBuilder: (okhttp3.HttpUrl) -> List<okhttp3.HttpUrl>,
        parser: (String) -> T?
    ): CatalogResult<T> = withContext(Dispatchers.IO) {
        val now = clockMs()
        val cached = synchronized(metadataCache) { metadataCache[cacheKey] }
        if (cached != null && (now - cached.cachedAtMs) < ttlMs) {
            return@withContext CatalogResult.Success(cached.value as T, cached.host, fromCache = true)
        }

        inFlight[cacheKey]?.let { existing ->
            return@withContext existing.await() as CatalogResult<T>
        }

        val deferred = CompletableDeferred<CatalogResult<Any>>()
        val prev = inFlight.putIfAbsent(cacheKey, deferred)
        if (prev != null) {
            return@withContext prev.await() as CatalogResult<T>
        }

        try {
            var lastFailure: CatalogResult.Failure? = null
            for (rawBase in baseUrls) {
                val base = SecureUrlValidator.parseSafeHttpUrl(
                    rawUrl = rawBase,
                    allowHttp = allowPrivateHostsForTests,
                    allowPrivateHosts = allowPrivateHostsForTests
                ) ?: continue

                val urls = pathBuilder(base)
                for (url in urls) {
                    try {
                        val req = Request.Builder()
                            .url(url)
                            .header("Accept", "application/json")
                            .header("User-Agent", USER_AGENT)
                            .get()
                            .build()

                        var retryAltPath = false
                        okHttpClient.newCall(req).execute().use { resp ->
                            val code = resp.code
                            when {
                                code == 429 -> {
                                    val f = CatalogResult.Failure("JioSaavn rate limit reached (HTTP 429).", 429)
                                    deferred.complete(f)
                                    return@withContext f
                                }
                                code == 404 && url != urls.last() -> {
                                    retryAltPath = true
                                }
                                !resp.isSuccessful -> {
                                    lastFailure = CatalogResult.Failure("JioSaavn returned HTTP $code.", code)
                                }
                                else -> {
                                    val body = SecureUrlValidator.readBoundedString(resp.body, MAX_RESPONSE_BYTES)
                                    val parsed = parser(body)
                                    if (parsed != null) {
                                        synchronized(metadataCache) {
                                            metadataCache[cacheKey] = CacheEntry(parsed, base.host, clockMs())
                                        }
                                        val ok = CatalogResult.Success(parsed, base.host, fromCache = false)
                                        deferred.complete(ok)
                                        return@withContext ok
                                    } else {
                                        lastFailure = CatalogResult.Failure("Catalog data unavailable or malformed.", code)
                                    }
                                }
                            }
                        }
                        if (!retryAltPath) break
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (ioe: IOException) {
                        lastFailure = CatalogResult.Failure("Network error reaching JioSaavn catalog.")
                        break
                    } catch (t: Throwable) {
                        lastFailure = CatalogResult.Failure(t.message ?: "Failed parsing JioSaavn catalog data.")
                        break
                    }
                }
            }
            val failure = lastFailure ?: CatalogResult.Failure("Unable to reach JioSaavn catalog endpoint.")
            deferred.complete(failure)
            failure
        } catch (t: Throwable) {
            deferred.completeExceptionally(t)
            throw t
        } finally {
            inFlight.remove(cacheKey, deferred)
        }
    }

    companion object {
        private const val USER_AGENT = "MAYUR-Android/1.5.9 (OptionalSecondaryProvider)"
        private const val MAX_CACHE_ENTRIES = 64
        private const val METADATA_TTL_MS = 15L * 60_000L
        private const val LYRICS_TTL_MS = 60L * 60_000L
        private const val MAX_RESPONSE_BYTES = 1_500_000L

        internal fun parseGlobalSearchJson(
            jsonText: String,
            fetchedAtMs: Long,
            allowPrivateHostsForTests: Boolean = false
        ): GlobalSearchResult? {
            val data = extractDataObject(jsonText) ?: return null
            val songs = parseSongsArray(data.optJSONObject("songs")?.optJSONArray("results"), fetchedAtMs, allowPrivateHostsForTests)
            val albums = parseAlbumsArray(data.optJSONObject("albums")?.optJSONArray("results"), fetchedAtMs, allowPrivateHostsForTests)
            val artists = parseArtistsArray(data.optJSONObject("artists")?.optJSONArray("results"), allowPrivateHostsForTests)
            val playlists = parsePlaylistsArray(data.optJSONObject("playlists")?.optJSONArray("results"), fetchedAtMs, allowPrivateHostsForTests)
            return GlobalSearchResult(songs = songs, albums = albums, artists = artists, playlists = playlists)
        }

        internal fun parseAlbumResponseJson(
            jsonText: String,
            fetchedAtMs: Long,
            allowPrivateHostsForTests: Boolean = false
        ): JioSaavnAlbum? {
            val data = extractDataObject(jsonText) ?: return null
            return parseAlbumObject(data, fetchedAtMs, allowPrivateHostsForTests)
        }

        internal fun parseArtistResponseJson(
            jsonText: String,
            fetchedAtMs: Long,
            allowPrivateHostsForTests: Boolean = false
        ): JioSaavnArtist? {
            val data = extractDataObject(jsonText) ?: return null
            val id = data.optString("id").trim()
            val name = JioSaavnSongMatcher.decodeHtmlEntities(data.optString("name").ifBlank { data.optString("title") }.trim())
            if (id.isBlank() || name.isBlank()) return null
            val topSongs = parseSongsArray(data.optJSONArray("topSongs"), fetchedAtMs, allowPrivateHostsForTests)
            val topAlbums = parseAlbumsArray(data.optJSONArray("topAlbums"), fetchedAtMs, allowPrivateHostsForTests)
            return JioSaavnArtist(
                id = id,
                name = name,
                imageUrl = extractBestImageUrl(data.optJSONArray("image"), allowPrivateHostsForTests),
                followerCount = data.optLong("followerCount", 0L).coerceAtLeast(0L),
                bio = data.optString("bio").trim(),
                pageUrl = data.optString("url").trim().takeIf { it.isNotBlank() },
                topSongs = topSongs,
                topAlbums = topAlbums
            )
        }

        internal fun parsePlaylistResponseJson(
            jsonText: String,
            fetchedAtMs: Long,
            allowPrivateHostsForTests: Boolean = false
        ): JioSaavnPlaylist? {
            val data = extractDataObject(jsonText) ?: return null
            val id = data.optString("id").trim()
            val name = JioSaavnSongMatcher.decodeHtmlEntities(data.optString("name").ifBlank { data.optString("title") }.trim())
            if (id.isBlank() || name.isBlank()) return null
            val songs = parseSongsArray(data.optJSONArray("songs"), fetchedAtMs, allowPrivateHostsForTests)
            return JioSaavnPlaylist(
                id = id,
                name = name,
                description = JioSaavnSongMatcher.decodeHtmlEntities(data.optString("description").trim()),
                language = data.optString("language").trim(),
                songCount = data.optInt("songCount", songs.size).coerceAtLeast(songs.size),
                artworkUrl = extractBestImageUrl(data.optJSONArray("image"), allowPrivateHostsForTests),
                pageUrl = data.optString("url").trim().takeIf { it.isNotBlank() },
                songs = songs
            )
        }

        internal fun parseLyricsResponseJson(songId: String, jsonText: String): JioSaavnLyrics? {
            val data = extractDataObject(jsonText) ?: return null
            val plain = data.optString("lyrics").trim()
            val synced = data.optString("syncedLyrics").ifBlank { data.optString("lrc") }.trim().takeIf { it.isNotBlank() }
            if (plain.isBlank() && synced == null) return null
            return JioSaavnLyrics(
                songId = songId,
                lyrics = plain,
                syncedLyrics = synced,
                copyright = data.optString("copyright").trim().takeIf { it.isNotBlank() },
                snippet = data.optString("snippet").trim().takeIf { it.isNotBlank() }
            )
        }

        private fun extractDataObject(jsonText: String): JSONObject? {
            if (jsonText.isBlank()) return null
            val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
            if (root.has("success") && !root.optBoolean("success", true)) return null
            return root.optJSONObject("data")
        }

        private fun parseSongsArray(
            array: JSONArray?,
            fetchedAtMs: Long,
            allowPrivateHostsForTests: Boolean
        ): List<JioSaavnTrack> {
            if (array == null || array.length() == 0) return emptyList()
            val out = ArrayList<JioSaavnTrack>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                JioSaavnSearchRepository.parseSongJsonObject(obj, fetchedAtMs, allowPrivateHostsForTests)?.let { out.add(it) }
            }
            return out
        }

        private fun parseAlbumsArray(
            array: JSONArray?,
            fetchedAtMs: Long,
            allowPrivateHostsForTests: Boolean
        ): List<JioSaavnAlbum> {
            if (array == null || array.length() == 0) return emptyList()
            val out = ArrayList<JioSaavnAlbum>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                parseAlbumObject(obj, fetchedAtMs, allowPrivateHostsForTests)?.let { out.add(it) }
            }
            return out
        }

        private fun parseAlbumObject(
            obj: JSONObject,
            fetchedAtMs: Long,
            allowPrivateHostsForTests: Boolean
        ): JioSaavnAlbum? {
            val id = obj.optString("id").trim()
            val name = JioSaavnSongMatcher.decodeHtmlEntities(obj.optString("name").ifBlank { obj.optString("title") }.trim())
            if (id.isBlank() || name.isBlank()) return null
            val songs = parseSongsArray(obj.optJSONArray("songs"), fetchedAtMs, allowPrivateHostsForTests)
            val artists = mutableListOf<String>()
            obj.optJSONObject("artists")?.optJSONArray("primary")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.optString("name")?.trim()?.takeIf { it.isNotBlank() }?.let {
                        artists.add(JioSaavnSongMatcher.decodeHtmlEntities(it))
                    }
                }
            }
            if (artists.isEmpty()) {
                obj.optString("artist").ifBlank { obj.optString("primaryArtists") }
                    .split(',')
                    .map { JioSaavnSongMatcher.decodeHtmlEntities(it.trim()) }
                    .filter { it.isNotBlank() }
                    .forEach { artists.add(it) }
            }
            return JioSaavnAlbum(
                id = id,
                name = name,
                year = obj.optString("year").trim(),
                language = obj.optString("language").trim(),
                primaryArtists = artists.distinct(),
                songCount = obj.optInt("songCount", songs.size).coerceAtLeast(songs.size),
                artworkUrl = extractBestImageUrl(obj.optJSONArray("image"), allowPrivateHostsForTests),
                pageUrl = obj.optString("url").trim().takeIf { it.isNotBlank() },
                songs = songs
            )
        }

        private fun parseArtistsArray(
            array: JSONArray?,
            allowPrivateHostsForTests: Boolean
        ): List<JioSaavnArtist> {
            if (array == null || array.length() == 0) return emptyList()
            val out = ArrayList<JioSaavnArtist>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val name = JioSaavnSongMatcher.decodeHtmlEntities(obj.optString("name").ifBlank { obj.optString("title") }.trim())
                if (id.isBlank() || name.isBlank()) continue
                out.add(
                    JioSaavnArtist(
                        id = id,
                        name = name,
                        imageUrl = extractBestImageUrl(obj.optJSONArray("image"), allowPrivateHostsForTests),
                        pageUrl = obj.optString("url").trim().takeIf { it.isNotBlank() }
                    )
                )
            }
            return out
        }

        private fun parsePlaylistsArray(
            array: JSONArray?,
            fetchedAtMs: Long,
            allowPrivateHostsForTests: Boolean
        ): List<JioSaavnPlaylist> {
            if (array == null || array.length() == 0) return emptyList()
            val out = ArrayList<JioSaavnPlaylist>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val name = JioSaavnSongMatcher.decodeHtmlEntities(obj.optString("name").ifBlank { obj.optString("title") }.trim())
                if (id.isBlank() || name.isBlank()) continue
                val songs = parseSongsArray(obj.optJSONArray("songs"), fetchedAtMs, allowPrivateHostsForTests)
                out.add(
                    JioSaavnPlaylist(
                        id = id,
                        name = name,
                        description = JioSaavnSongMatcher.decodeHtmlEntities(obj.optString("description").trim()),
                        language = obj.optString("language").trim(),
                        songCount = obj.optInt("songCount", songs.size).coerceAtLeast(songs.size),
                        artworkUrl = extractBestImageUrl(obj.optJSONArray("image"), allowPrivateHostsForTests),
                        pageUrl = obj.optString("url").trim().takeIf { it.isNotBlank() },
                        songs = songs
                    )
                )
            }
            return out
        }

        private fun extractBestImageUrl(images: JSONArray?, allowPrivateHostsForTests: Boolean): String? {
            if (images == null || images.length() == 0) return null
            var bestUrl: String? = null
            var bestDim = -1
            for (i in 0 until images.length()) {
                val obj = images.optJSONObject(i) ?: continue
                val raw = obj.optString("url").ifBlank { obj.optString("link") }.trim()
                val safe = SecureUrlValidator.parseSafeHttpUrl(
                    rawUrl = raw,
                    allowHttp = allowPrivateHostsForTests,
                    allowPrivateHosts = allowPrivateHostsForTests
                ) ?: continue
                val dim = obj.optString("quality").substringBefore('x').toIntOrNull() ?: 0
                if (dim >= bestDim) {
                    bestDim = dim
                    bestUrl = safe.toString()
                }
            }
            return bestUrl
        }
    }
}
