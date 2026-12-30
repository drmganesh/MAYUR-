package data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import domain.movies.RecentlyViewedItem
import domain.movies.TmdbMediaType
import domain.movies.WatchedEpisodeKeys
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

private val Context.moviesEntertainmentDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mayur_movies_entertainment_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

data class MoviesEntertainmentLocalState(
    val watchedEpisodeKeys: Set<String> = emptySet(),
    val watchedMovieIds: Set<Int> = emptySet(),
    val recentlyViewed: List<RecentlyViewedItem> = emptyList(),
    val recentSearches: List<String> = emptyList()
)

/**
 * Local-only DataStore persistence for:
 * - Watched TV episodes (`tvId:season:episode`)
 * - Watched movies (movie IDs)
 * - Recently viewed titles (movies, TV series, actors — newest first, deduplicated, clearable)
 * - Recent TMDB search queries (clearable)
 *
 * All data stays strictly on-device and is never uploaded.
 */
class MoviesEntertainmentPreferences(
    private val dataStore: DataStore<Preferences>
) {
    constructor(context: Context) : this(context.applicationContext.moviesEntertainmentDataStore)

    companion object {
        private const val MAX_RECENTLY_VIEWED = 30
        private const val MAX_RECENT_SEARCHES = 15

        private val KEY_WATCHED_EPISODES = stringSetPreferencesKey("watched_tv_episodes_v1")
        private val KEY_WATCHED_MOVIES = stringSetPreferencesKey("watched_movie_ids_v1")
        private val KEY_RECENTLY_VIEWED = stringPreferencesKey("recently_viewed_json_v1")
        private val KEY_RECENT_SEARCHES = stringPreferencesKey("recent_searches_json_v1")
    }

    val stateFlow: Flow<MoviesEntertainmentLocalState> = dataStore.data
        .catch { err ->
            if (err is IOException) emit(emptyPreferences()) else throw err
        }
        .map { prefs ->
            MoviesEntertainmentLocalState(
                watchedEpisodeKeys = prefs[KEY_WATCHED_EPISODES] ?: emptySet(),
                watchedMovieIds = prefs[KEY_WATCHED_MOVIES]
                    ?.mapNotNull { it.toIntOrNull() }
                    ?.toSet()
                    ?: emptySet(),
                recentlyViewed = deserializeRecentlyViewed(prefs[KEY_RECENTLY_VIEWED]),
                recentSearches = deserializeRecentSearches(prefs[KEY_RECENT_SEARCHES])
            )
        }

    suspend fun toggleEpisodeWatched(tvId: Int, seasonNumber: Int, episodeNumber: Int) {
        val key = WatchedEpisodeKeys.build(tvId, seasonNumber, episodeNumber)
        dataStore.edit { prefs ->
            val current = prefs[KEY_WATCHED_EPISODES].orEmpty().toMutableSet()
            if (!current.add(key)) current.remove(key)
            prefs[KEY_WATCHED_EPISODES] = current
        }
    }

    suspend fun setSeasonWatched(
        tvId: Int,
        seasonNumber: Int,
        episodeNumbers: List<Int>,
        watched: Boolean
    ) {
        if (episodeNumbers.isEmpty()) return
        dataStore.edit { prefs ->
            val current = prefs[KEY_WATCHED_EPISODES].orEmpty().toMutableSet()
            episodeNumbers.forEach { ep ->
                val key = WatchedEpisodeKeys.build(tvId, seasonNumber, ep)
                if (watched) current.add(key) else current.remove(key)
            }
            prefs[KEY_WATCHED_EPISODES] = current
        }
    }

    suspend fun toggleMovieWatched(movieId: Int) {
        if (movieId <= 0) return
        val key = movieId.toString()
        dataStore.edit { prefs ->
            val current = prefs[KEY_WATCHED_MOVIES].orEmpty().toMutableSet()
            if (!current.add(key)) current.remove(key)
            prefs[KEY_WATCHED_MOVIES] = current
        }
    }

    suspend fun recordRecentlyViewed(item: RecentlyViewedItem) {
        if (item.id <= 0 || item.title.isBlank()) return
        dataStore.edit { prefs ->
            val existing = deserializeRecentlyViewed(prefs[KEY_RECENTLY_VIEWED])
            val updated = (listOf(item) + existing.filterNot { it.uniqueKey == item.uniqueKey })
                .take(MAX_RECENTLY_VIEWED)
            prefs[KEY_RECENTLY_VIEWED] = serializeRecentlyViewed(updated)
        }
    }

    suspend fun clearRecentlyViewed() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_RECENTLY_VIEWED)
        }
    }

    suspend fun recordSearchQuery(rawQuery: String) {
        val clean = rawQuery.trim()
        if (clean.length < 2) return
        dataStore.edit { prefs ->
            val existing = deserializeRecentSearches(prefs[KEY_RECENT_SEARCHES])
            val updated = (listOf(clean) + existing.filterNot { it.equals(clean, ignoreCase = true) })
                .take(MAX_RECENT_SEARCHES)
            prefs[KEY_RECENT_SEARCHES] = JSONArray(updated).toString()
        }
    }

    suspend fun removeSearchQuery(query: String) {
        dataStore.edit { prefs ->
            val existing = deserializeRecentSearches(prefs[KEY_RECENT_SEARCHES])
            val updated = existing.filterNot { it.equals(query, ignoreCase = true) }
            prefs[KEY_RECENT_SEARCHES] = JSONArray(updated).toString()
        }
    }

    suspend fun clearSearchHistory() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_RECENT_SEARCHES)
        }
    }

    private fun serializeRecentlyViewed(items: List<RecentlyViewedItem>): String = JSONArray().apply {
        items.forEach { item ->
            put(
                JSONObject().apply {
                    put("id", item.id)
                    put("mediaType", item.mediaType.wireValue)
                    put("title", item.title)
                    put("subtitle", item.subtitle)
                    put("imagePath", item.imagePath ?: JSONObject.NULL)
                    put("viewedAtEpochMs", item.viewedAtEpochMs)
                }
            )
        }
    }.toString()

    private fun deserializeRecentlyViewed(raw: String?): List<RecentlyViewedItem> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val type = TmdbMediaType.fromWire(o.optString("mediaType")) ?: continue
                    val id = o.optInt("id", -1)
                    val title = o.optString("title", "").trim()
                    if (id <= 0 || title.isBlank()) continue
                    add(
                        RecentlyViewedItem(
                            id = id,
                            mediaType = type,
                            title = title,
                            subtitle = o.optString("subtitle", ""),
                            imagePath = o.optString("imagePath").takeIf { it.isNotBlank() && it != "null" },
                            viewedAtEpochMs = o.optLong("viewedAtEpochMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun deserializeRecentSearches(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { arr.optString(it, "").trim() }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }
}
