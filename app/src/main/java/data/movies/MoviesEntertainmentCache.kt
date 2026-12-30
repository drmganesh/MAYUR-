package data.movies

import android.content.Context
import domain.movies.MoviesHomeFeed
import domain.movies.TmdbCollectionDetails
import domain.movies.TmdbCollectionSummary
import domain.movies.TmdbMediaSummary
import domain.movies.TmdbMediaType
import domain.movies.TmdbMovieDetails
import domain.movies.TmdbPersonDetails
import domain.movies.TmdbPersonSummary
import domain.movies.TmdbSeasonDetails
import domain.movies.TmdbTvDetails
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * App-private, TTL-based, size-bounded JSON disk cache for TMDB entertainment responses.
 *
 * Security & privacy guarantees:
 * - Stored strictly in app-private `cacheDir/tmdb_entertainment_cache`.
 * - Filenames are SHA-256 hashes (no path traversal possible, canonical path verified).
 * - Never stores API keys or credentials.
 * - Cleared completely via [clearAll] when the user removes their TMDB API key.
 * - Zero background sync or polling.
 */
class MoviesEntertainmentCache(
    cacheRootDir: File,
    private val clockNowMs: () -> Long = { System.currentTimeMillis() }
) {
    constructor(context: Context) : this(File(context.applicationContext.cacheDir, CACHE_DIR_NAME))

    companion object {
        const val CACHE_DIR_NAME = "tmdb_entertainment_cache"
        const val HOME_FEED_TTL_MS = 6L * 60L * 60L * 1000L       // 6 hours
        const val DETAILS_TTL_MS = 12L * 60L * 60L * 1000L        // 12 hours
        const val SEASON_TTL_MS = 12L * 60L * 60L * 1000L         // 12 hours
        const val COLLECTION_TTL_MS = 24L * 60L * 60L * 1000L     // 24 hours
        private const val MAX_CACHE_FILES = 160
        private const val MAX_ENTRY_BYTES = 1_500_000L
    }

    private val dir: File = cacheRootDir.apply { mkdirs() }
    private val lock = Any()

    data class CacheEntry(val json: String, val storedAtEpochMs: Long, val isExpired: Boolean)

    fun putRaw(key: String, json: String) {
        if (json.length.toLong() > MAX_ENTRY_BYTES) return
        synchronized(lock) {
            runCatching {
                val target = resolveConfinedFile(key) ?: return
                val envelope = JSONObject()
                    .put("storedAt", clockNowMs())
                    .put("payload", json)
                val tmp = File(dir, "${target.name}.tmp")
                tmp.writeText(envelope.toString(), Charsets.UTF_8)
                if (!tmp.renameTo(target)) {
                    target.writeText(envelope.toString(), Charsets.UTF_8)
                    tmp.delete()
                }
                pruneIfOversized()
            }
        }
    }

    fun getRaw(key: String, ttlMs: Long): CacheEntry? = synchronized(lock) {
        runCatching {
            val target = resolveConfinedFile(key) ?: return null
            if (!target.exists() || !target.isFile || target.length() > MAX_ENTRY_BYTES + 1024L) {
                return null
            }
            val envelope = JSONObject(target.readText(Charsets.UTF_8))
            val storedAt = envelope.optLong("storedAt", 0L)
            val payload = envelope.optString("payload", "")
            if (payload.isBlank()) return null
            val age = (clockNowMs() - storedAt).coerceAtLeast(0L)
            CacheEntry(json = payload, storedAtEpochMs = storedAt, isExpired = age > ttlMs)
        }.getOrNull()
    }

    fun clearAll() = synchronized(lock) {
        runCatching {
            dir.listFiles()?.forEach { file ->
                if (file.isFile) file.delete()
            }
        }
    }

    fun saveHomeFeed(southLanguageKey: String, feed: MoviesHomeFeed) {
        putRaw("home_feed_$southLanguageKey", serializeHomeFeed(feed))
    }

    fun loadHomeFeed(southLanguageKey: String): Pair<MoviesHomeFeed, Boolean>? {
        val entry = getRaw("home_feed_$southLanguageKey", HOME_FEED_TTL_MS) ?: return null
        val feed = deserializeHomeFeed(entry.json)?.copy(isFromCache = true) ?: return null
        return feed to entry.isExpired
    }

    fun saveMovieDetails(movieId: Int, rawJson: String) = putRaw("movie_detail_$movieId", rawJson)
    fun loadMovieDetails(movieId: Int): Pair<TmdbMovieDetails, Boolean>? {
        val entry = getRaw("movie_detail_$movieId", DETAILS_TTL_MS) ?: return null
        val parsed = TmdbEntertainmentParsers.parseMovieDetails(entry.json, entry.storedAtEpochMs) ?: return null
        return parsed to entry.isExpired
    }

    fun saveTvDetails(tvId: Int, rawJson: String) = putRaw("tv_detail_$tvId", rawJson)
    fun loadTvDetails(tvId: Int): Pair<TmdbTvDetails, Boolean>? {
        val entry = getRaw("tv_detail_$tvId", DETAILS_TTL_MS) ?: return null
        val parsed = TmdbEntertainmentParsers.parseTvDetails(entry.json, entry.storedAtEpochMs) ?: return null
        return parsed to entry.isExpired
    }

    fun saveSeasonDetails(tvId: Int, seasonNumber: Int, rawJson: String) =
        putRaw("tv_${tvId}_season_$seasonNumber", rawJson)

    fun loadSeasonDetails(tvId: Int, seasonNumber: Int): Pair<TmdbSeasonDetails, Boolean>? {
        val entry = getRaw("tv_${tvId}_season_$seasonNumber", SEASON_TTL_MS) ?: return null
        val parsed = TmdbEntertainmentParsers.parseSeasonDetails(entry.json) ?: return null
        return parsed to entry.isExpired
    }

    fun savePersonDetails(personId: Int, rawJson: String) = putRaw("person_detail_$personId", rawJson)
    fun loadPersonDetails(personId: Int): Pair<TmdbPersonDetails, Boolean>? {
        val entry = getRaw("person_detail_$personId", DETAILS_TTL_MS) ?: return null
        val parsed = TmdbEntertainmentParsers.parsePersonDetails(entry.json, entry.storedAtEpochMs) ?: return null
        return parsed to entry.isExpired
    }

    fun saveCollectionDetails(collectionId: Int, rawJson: String) = putRaw("collection_detail_$collectionId", rawJson)
    fun loadCollectionDetails(collectionId: Int): Pair<TmdbCollectionDetails, Boolean>? {
        val entry = getRaw("collection_detail_$collectionId", COLLECTION_TTL_MS) ?: return null
        val parsed = TmdbEntertainmentParsers.parseCollectionDetails(entry.json, entry.storedAtEpochMs) ?: return null
        return parsed to entry.isExpired
    }

    private fun resolveConfinedFile(key: String): File? {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val file = File(dir, "$digest.json")
        return if (file.canonicalFile.parentFile == dir.canonicalFile) file else null
    }

    private fun pruneIfOversized() {
        val files = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".json") } ?: return
        if (files.size <= MAX_CACHE_FILES) return
        files.sortedBy { it.lastModified() }
            .take(files.size - MAX_CACHE_FILES)
            .forEach { it.delete() }
    }

    internal fun serializeHomeFeed(feed: MoviesHomeFeed): String = JSONObject().apply {
        put("fetchedAtEpochMs", feed.fetchedAtEpochMs)
        put("ottDataNote", feed.ottDataNote)
        put("heroItems", serializeMediaList(feed.heroItems))
        put("upcomingTheatricalMovies", serializeMediaList(feed.upcomingTheatricalMovies))
        put("upcomingOttMovies", serializeMediaList(feed.upcomingOttMovies))
        put("upcomingTvSeries", serializeMediaList(feed.upcomingTvSeries))
        put("trendingMovies", serializeMediaList(feed.trendingMovies))
        put("popularMovies", serializeMediaList(feed.popularMovies))
        put("topRatedMovies", serializeMediaList(feed.topRatedMovies))
        put("southIndianMovies", serializeMediaList(feed.southIndianMovies))
        put("popularTvSeries", serializeMediaList(feed.popularTvSeries))
        put("airingTodayTv", serializeMediaList(feed.airingTodayTv))
        put("currentlyAiringTv", serializeMediaList(feed.currentlyAiringTv))
        put("popularActors", serializePersonList(feed.popularActors))
        put("featuredCollections", serializeCollectionList(feed.featuredCollections))
        put("movieGenres", serializeGenreMap(feed.movieGenres))
        put("tvGenres", serializeGenreMap(feed.tvGenres))
    }.toString()

    internal fun deserializeHomeFeed(raw: String): MoviesHomeFeed? = runCatching {
        val o = JSONObject(raw)
        MoviesHomeFeed(
            heroItems = deserializeMediaList(o.optJSONArray("heroItems")),
            upcomingTheatricalMovies = deserializeMediaList(o.optJSONArray("upcomingTheatricalMovies")),
            upcomingOttMovies = deserializeMediaList(o.optJSONArray("upcomingOttMovies")),
            ottDataNote = o.optString("ottDataNote", ""),
            upcomingTvSeries = deserializeMediaList(o.optJSONArray("upcomingTvSeries")),
            trendingMovies = deserializeMediaList(o.optJSONArray("trendingMovies")),
            popularMovies = deserializeMediaList(o.optJSONArray("popularMovies")),
            topRatedMovies = deserializeMediaList(o.optJSONArray("topRatedMovies")),
            southIndianMovies = deserializeMediaList(o.optJSONArray("southIndianMovies")),
            popularTvSeries = deserializeMediaList(o.optJSONArray("popularTvSeries")),
            airingTodayTv = deserializeMediaList(o.optJSONArray("airingTodayTv")),
            currentlyAiringTv = deserializeMediaList(o.optJSONArray("currentlyAiringTv")),
            popularActors = deserializePersonList(o.optJSONArray("popularActors")),
            featuredCollections = deserializeCollectionList(o.optJSONArray("featuredCollections")),
            movieGenres = deserializeGenreMap(o.optJSONObject("movieGenres")),
            tvGenres = deserializeGenreMap(o.optJSONObject("tvGenres")),
            fetchedAtEpochMs = o.optLong("fetchedAtEpochMs", 0L),
            isFromCache = true
        )
    }.getOrNull()

    private fun serializeMediaList(list: List<TmdbMediaSummary>): JSONArray = JSONArray().apply {
        list.forEach { m ->
            put(
                JSONObject().apply {
                    put("id", m.id)
                    put("mediaType", m.mediaType.wireValue)
                    put("title", m.title)
                    put("originalTitle", m.originalTitle)
                    put("overview", m.overview)
                    put("posterPath", m.posterPath ?: JSONObject.NULL)
                    put("backdropPath", m.backdropPath ?: JSONObject.NULL)
                    put("releaseDate", m.releaseDate ?: JSONObject.NULL)
                    put("voteAverage", m.voteAverage)
                    put("voteCount", m.voteCount)
                    put("popularity", m.popularity)
                    put("genreIds", JSONArray(m.genreIds))
                    put("originalLanguage", m.originalLanguage)
                    put("originCountries", JSONArray(m.originCountries))
                    put("adult", m.adult)
                }
            )
        }
    }

    private fun deserializeMediaList(arr: JSONArray?): List<TmdbMediaSummary> {
        if (arr == null) return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val type = TmdbMediaType.fromWire(o.optString("mediaType")) ?: continue
                val id = o.optInt("id", -1)
                if (id <= 0) continue
                val gIds = o.optJSONArray("genreIds")?.let { g ->
                    List(g.length()) { g.optInt(it, -1) }.filter { it > 0 }
                }.orEmpty()
                val countries = o.optJSONArray("originCountries")?.let { c ->
                    List(c.length()) { c.optString(it, "") }.filter { it.isNotBlank() }
                }.orEmpty()
                add(
                    TmdbMediaSummary(
                        id = id,
                        mediaType = type,
                        title = o.optString("title"),
                        originalTitle = o.optString("originalTitle"),
                        overview = o.optString("overview"),
                        posterPath = o.optString("posterPath").takeIf { it.isNotBlank() && it != "null" },
                        backdropPath = o.optString("backdropPath").takeIf { it.isNotBlank() && it != "null" },
                        releaseDate = o.optString("releaseDate").takeIf { it.isNotBlank() && it != "null" },
                        voteAverage = o.optDouble("voteAverage", 0.0),
                        voteCount = o.optInt("voteCount", 0),
                        popularity = o.optDouble("popularity", 0.0),
                        genreIds = gIds,
                        originalLanguage = o.optString("originalLanguage"),
                        originCountries = countries,
                        adult = o.optBoolean("adult", false)
                    )
                )
            }
        }
    }

    private fun serializePersonList(list: List<TmdbPersonSummary>): JSONArray = JSONArray().apply {
        list.forEach { p ->
            put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("profilePath", p.profilePath ?: JSONObject.NULL)
                    put("knownForDepartment", p.knownForDepartment)
                    put("popularity", p.popularity)
                    put("knownForTitles", JSONArray(p.knownForTitles))
                }
            )
        }
    }

    private fun deserializePersonList(arr: JSONArray?): List<TmdbPersonSummary> {
        if (arr == null) return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optInt("id", -1)
                if (id <= 0) continue
                val kf = o.optJSONArray("knownForTitles")?.let { a ->
                    List(a.length()) { a.optString(it, "") }.filter { it.isNotBlank() }
                }.orEmpty()
                add(
                    TmdbPersonSummary(
                        id = id,
                        name = o.optString("name"),
                        profilePath = o.optString("profilePath").takeIf { it.isNotBlank() && it != "null" },
                        knownForDepartment = o.optString("knownForDepartment"),
                        popularity = o.optDouble("popularity", 0.0),
                        knownForTitles = kf
                    )
                )
            }
        }
    }

    private fun serializeCollectionList(list: List<TmdbCollectionSummary>): JSONArray = JSONArray().apply {
        list.forEach { c ->
            put(
                JSONObject().apply {
                    put("id", c.id)
                    put("name", c.name)
                    put("posterPath", c.posterPath ?: JSONObject.NULL)
                    put("backdropPath", c.backdropPath ?: JSONObject.NULL)
                }
            )
        }
    }

    private fun deserializeCollectionList(arr: JSONArray?): List<TmdbCollectionSummary> {
        if (arr == null) return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optInt("id", -1)
                if (id <= 0) continue
                add(
                    TmdbCollectionSummary(
                        id = id,
                        name = o.optString("name"),
                        posterPath = o.optString("posterPath").takeIf { it.isNotBlank() && it != "null" },
                        backdropPath = o.optString("backdropPath").takeIf { it.isNotBlank() && it != "null" }
                    )
                )
            }
        }
    }

    private fun serializeGenreMap(map: Map<Int, String>): JSONObject = JSONObject().apply {
        map.forEach { (k, v) -> put(k.toString(), v) }
    }

    private fun deserializeGenreMap(obj: JSONObject?): Map<Int, String> {
        if (obj == null) return emptyMap()
        val map = LinkedHashMap<Int, String>()
        obj.keys().forEach { key ->
            val id = key.toIntOrNull() ?: return@forEach
            val name = obj.optString(key, "")
            if (name.isNotBlank()) map[id] = name
        }
        return map
    }
}
