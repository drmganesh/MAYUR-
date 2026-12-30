package data.movies

import data.preferences.AmbientMoviesPreferences
import data.preferences.MoviesEntertainmentLocalState
import data.preferences.MoviesEntertainmentPreferences
import domain.movies.MoviesHomeFeed
import domain.movies.MoviesSearchFilter
import domain.movies.RecentlyViewedItem
import domain.movies.SouthIndianLanguage
import domain.movies.TmdbCollectionDetails
import domain.movies.TmdbConnectionStatus
import domain.movies.TmdbMediaSummary
import domain.movies.TmdbMediaType
import domain.movies.TmdbMovieDetails
import domain.movies.TmdbPersonDetails
import domain.movies.TmdbSeasonDetails
import domain.movies.TmdbTvDetails
import kotlinx.coroutines.flow.Flow

/**
 * Single repository for MAYUR's TMDB-powered Movies & TV entertainment section.
 *
 * Key guarantees:
 * - Reuses the existing [TmdbCredentialVault] and [AmbientMoviesPreferences] (zero duplicate key UI).
 * - Zero background sync or WorkManager tasks: fetches strictly on demand when a screen opens,
 *   the user searches, the user pulls to refresh, or a detail/season page needs data.
 * - Preserves cached content on network/rate-limit errors while reporting sanitized status messages.
 * - Marks TMDB status as [TmdbConnectionStatus.INVALID_KEY] when TMDB returns 401/403 so revoked
 *   keys are handled gracefully.
 * - Clears all cached TMDB entertainment responses on [clearApiCache] (called on key removal).
 */
class MoviesEntertainmentRepository(
    private val credentialVault: TmdbCredentialVault,
    private val ambientMoviesPreferences: AmbientMoviesPreferences,
    private val entertainmentPreferences: MoviesEntertainmentPreferences,
    private val cache: MoviesEntertainmentCache,
    private val api: TmdbEntertainmentApi = TmdbEntertainmentApi(),
    private val isNetworkAvailable: () -> Boolean = { true }
) {
    val localStateFlow: Flow<MoviesEntertainmentLocalState> = entertainmentPreferences.stateFlow

    fun hasCredential(): Boolean = credentialVault.hasCredential()

    fun loadCachedHomeFeed(southLanguage: SouthIndianLanguage = SouthIndianLanguage.ALL): Pair<MoviesHomeFeed, Boolean>? =
        cache.loadHomeFeed(southLanguage.name)

    suspend fun fetchHomeFeed(
        forceRefresh: Boolean = false,
        southLanguage: SouthIndianLanguage = SouthIndianLanguage.ALL
    ): TmdbApiOutcome<MoviesHomeFeed> {
        val cached = cache.loadHomeFeed(southLanguage.name)
        if (!forceRefresh && cached != null && !cached.second) {
            return TmdbApiOutcome.Success(cached.first)
        }

        val credential = credentialVault.readCredential()
            ?: return TmdbApiOutcome.Unauthorized("Add and verify a TMDB API key in Settings → Ambient Movies.")

        if (!isNetworkAvailable()) {
            return if (cached != null) {
                TmdbApiOutcome.Success(cached.first.copy(isFromCache = true))
            } else {
                TmdbApiOutcome.NetworkError("Device is offline. Connect to load Movies & TV from TMDB.")
            }
        }

        return when (val outcome = api.fetchHomeFeed(credential, southLanguage = southLanguage)) {
            is TmdbApiOutcome.Success -> {
                cache.saveHomeFeed(southLanguage.name, outcome.data)
                outcome
            }
            is TmdbApiOutcome.Unauthorized -> {
                handleUnauthorized(outcome.message)
                outcome
            }
            else -> {
                // Preserve valid cached data gracefully when offline/rate-limited/transient error
                if (cached != null) TmdbApiOutcome.Success(cached.first.copy(isFromCache = true))
                else outcome
            }
        }
    }

    suspend fun fetchSouthIndianMovies(
        language: SouthIndianLanguage
    ): TmdbApiOutcome<List<TmdbMediaSummary>> {
        val credential = credentialVault.readCredential()
            ?: return TmdbApiOutcome.Unauthorized("TMDB API key missing.")
        if (!isNetworkAvailable()) {
            return TmdbApiOutcome.NetworkError("Device is offline.")
        }
        return when (val outcome = api.fetchSouthIndianMovies(credential, language, page = 1)) {
            is TmdbApiOutcome.Success -> TmdbApiOutcome.Success(outcome.data.items)
            is TmdbApiOutcome.Unauthorized -> {
                handleUnauthorized(outcome.message)
                outcome
            }
            is TmdbApiOutcome.RateLimited -> outcome
            is TmdbApiOutcome.NetworkError -> outcome
            is TmdbApiOutcome.HttpError -> outcome
        }
    }

    suspend fun fetchMovieDetails(movieId: Int, forceRefresh: Boolean = false): TmdbApiOutcome<TmdbMovieDetails> {
        val cached = cache.loadMovieDetails(movieId)
        if (!forceRefresh && cached != null && !cached.second) {
            recordMovieView(cached.first)
            return TmdbApiOutcome.Success(cached.first)
        }
        val credential = credentialVault.readCredential()
            ?: return TmdbApiOutcome.Unauthorized("TMDB API key missing.")
        if (!isNetworkAvailable()) {
            return if (cached != null) TmdbApiOutcome.Success(cached.first)
            else TmdbApiOutcome.NetworkError("Offline — movie details unavailable.")
        }
        return when (val raw = api.fetchMovieDetailsRaw(credential, movieId)) {
            is TmdbApiOutcome.Success -> {
                val parsed = TmdbEntertainmentParsers.parseMovieDetails(raw.data)
                    ?: return TmdbApiOutcome.HttpError(500, "Could not parse TMDB movie details.")
                cache.saveMovieDetails(movieId, raw.data)
                recordMovieView(parsed)
                TmdbApiOutcome.Success(parsed)
            }
            is TmdbApiOutcome.Unauthorized -> {
                handleUnauthorized(raw.message)
                raw
            }
            is TmdbApiOutcome.RateLimited -> if (cached != null) TmdbApiOutcome.Success(cached.first) else raw
            is TmdbApiOutcome.NetworkError -> if (cached != null) TmdbApiOutcome.Success(cached.first) else raw
            is TmdbApiOutcome.HttpError -> if (cached != null) TmdbApiOutcome.Success(cached.first) else raw
        }
    }

    suspend fun fetchRelatedMoviesByPerson(personId: Int, isDirector: Boolean): List<TmdbMediaSummary> {
        val credential = credentialVault.readCredential() ?: return emptyList()
        if (!isNetworkAvailable()) return emptyList()
        return when (val res = api.fetchMoviesWithCastOrCrew(credential, personId, isDirector)) {
            is TmdbApiOutcome.Success -> res.data
            is TmdbApiOutcome.Unauthorized -> {
                handleUnauthorized(res.message)
                emptyList()
            }
            else -> emptyList()
        }
    }

    suspend fun fetchTvDetails(tvId: Int, forceRefresh: Boolean = false): TmdbApiOutcome<TmdbTvDetails> {
        val cached = cache.loadTvDetails(tvId)
        if (!forceRefresh && cached != null && !cached.second) {
            recordTvView(cached.first)
            return TmdbApiOutcome.Success(cached.first)
        }
        val credential = credentialVault.readCredential()
            ?: return TmdbApiOutcome.Unauthorized("TMDB API key missing.")
        if (!isNetworkAvailable()) {
            return if (cached != null) TmdbApiOutcome.Success(cached.first)
            else TmdbApiOutcome.NetworkError("Offline — TV series details unavailable.")
        }
        return when (val raw = api.fetchTvDetailsRaw(credential, tvId)) {
            is TmdbApiOutcome.Success -> {
                val parsed = TmdbEntertainmentParsers.parseTvDetails(raw.data)
                    ?: return TmdbApiOutcome.HttpError(500, "Could not parse TMDB TV details.")
                cache.saveTvDetails(tvId, raw.data)
                recordTvView(parsed)
                TmdbApiOutcome.Success(parsed)
            }
            is TmdbApiOutcome.Unauthorized -> {
                handleUnauthorized(raw.message)
                raw
            }
            is TmdbApiOutcome.RateLimited -> if (cached != null) TmdbApiOutcome.Success(cached.first) else raw
            is TmdbApiOutcome.NetworkError -> if (cached != null) TmdbApiOutcome.Success(cached.first) else raw
            is TmdbApiOutcome.HttpError -> if (cached != null) TmdbApiOutcome.Success(cached.first) else raw
        }
    }

    suspend fun fetchSeasonDetails(
        tvId: Int,
        seasonNumber: Int,
        forceRefresh: Boolean = false
    ): TmdbApiOutcome<TmdbSeasonDetails> {
        val cached = cache.loadSeasonDetails(tvId, seasonNumber)
        if (!forceRefresh && cached != null && !cached.second) {
            return TmdbApiOutcome.Success(cached.first)
        }
        val credential = credentialVault.readCredential()
            ?: return TmdbApiOutcome.Unauthorized("TMDB API key missing.")
        if (!isNetworkAvailable()) {
            return if (cached != null) TmdbApiOutcome.Success(cached.first)
            else TmdbApiOutcome.NetworkError("Offline — episodes unavailable.")
        }
        return when (val raw = api.fetchSeasonDetailsRaw(credential, tvId, seasonNumber)) {
            is TmdbApiOutcome.Success -> {
                val parsed = TmdbEntertainmentParsers.parseSeasonDetails(raw.data)
                    ?: return TmdbApiOutcome.HttpError(500, "Could not parse TMDB season details.")
                cache.saveSeasonDetails(tvId, seasonNumber, raw.data)
                TmdbApiOutcome.Success(parsed)
            }
            is TmdbApiOutcome.Unauthorized -> {
                handleUnauthorized(raw.message)
                raw
            }
            is TmdbApiOutcome.RateLimited -> if (cached != null) TmdbApiOutcome.Success(cached.first) else raw
            is TmdbApiOutcome.NetworkError -> if (cached != null) TmdbApiOutcome.Success(cached.first) else raw
            is TmdbApiOutcome.HttpError -> if (cached != null) TmdbApiOutcome.Success(cached.first) else raw
        }
    }

    suspend fun fetchPersonDetails(personId: Int, forceRefresh: Boolean = false): TmdbApiOutcome<TmdbPersonDetails> {
        val cached = cache.loadPersonDetails(personId)
        if (!forceRefresh && cached != null && !cached.second) {
            recordPersonView(cached.first)
            return TmdbApiOutcome.Success(cached.first)
        }
        val credential = credentialVault.readCredential()
            ?: return TmdbApiOutcome.Unauthorized("TMDB API key missing.")
        if (!isNetworkAvailable()) {
            return if (cached != null) TmdbApiOutcome.Success(cached.first)
            else TmdbApiOutcome.NetworkError("Offline — actor profile unavailable.")
        }
        return when (val raw = api.fetchPersonDetailsRaw(credential, personId)) {
            is TmdbApiOutcome.Success -> {
                val parsed = TmdbEntertainmentParsers.parsePersonDetails(raw.data)
                    ?: return TmdbApiOutcome.HttpError(500, "Could not parse TMDB actor profile.")
                cache.savePersonDetails(personId, raw.data)
                recordPersonView(parsed)
                TmdbApiOutcome.Success(parsed)
            }
            is TmdbApiOutcome.Unauthorized -> {
                handleUnauthorized(raw.message)
                raw
            }
            is TmdbApiOutcome.RateLimited -> if (cached != null) TmdbApiOutcome.Success(cached.first) else raw
            is TmdbApiOutcome.NetworkError -> if (cached != null) TmdbApiOutcome.Success(cached.first) else raw
            is TmdbApiOutcome.HttpError -> if (cached != null) TmdbApiOutcome.Success(cached.first) else raw
        }
    }

    suspend fun fetchCollectionDetails(
        collectionId: Int,
        forceRefresh: Boolean = false
    ): TmdbApiOutcome<TmdbCollectionDetails> {
        val cached = cache.loadCollectionDetails(collectionId)
        if (!forceRefresh && cached != null && !cached.second) {
            return TmdbApiOutcome.Success(cached.first)
        }
        val credential = credentialVault.readCredential()
            ?: return TmdbApiOutcome.Unauthorized("TMDB API key missing.")
        if (!isNetworkAvailable()) {
            return if (cached != null) TmdbApiOutcome.Success(cached.first)
            else TmdbApiOutcome.NetworkError("Offline — collection unavailable.")
        }
        return when (val raw = api.fetchCollectionDetailsRaw(credential, collectionId)) {
            is TmdbApiOutcome.Success -> {
                val parsed = TmdbEntertainmentParsers.parseCollectionDetails(raw.data)
                    ?: return TmdbApiOutcome.HttpError(500, "Could not parse TMDB collection details.")
                cache.saveCollectionDetails(collectionId, raw.data)
                TmdbApiOutcome.Success(parsed)
            }
            is TmdbApiOutcome.Unauthorized -> {
                handleUnauthorized(raw.message)
                raw
            }
            is TmdbApiOutcome.RateLimited -> if (cached != null) TmdbApiOutcome.Success(cached.first) else raw
            is TmdbApiOutcome.NetworkError -> if (cached != null) TmdbApiOutcome.Success(cached.first) else raw
            is TmdbApiOutcome.HttpError -> if (cached != null) TmdbApiOutcome.Success(cached.first) else raw
        }
    }

    suspend fun searchOrDiscover(
        filter: MoviesSearchFilter,
        page: Int = 1
    ): TmdbApiOutcome<TmdbEntertainmentApi.SearchResultBundle> {
        val credential = credentialVault.readCredential()
            ?: return TmdbApiOutcome.Unauthorized("TMDB API key missing.")
        if (!isNetworkAvailable()) {
            return TmdbApiOutcome.NetworkError("Device is offline. Connect to search TMDB.")
        }
        return when (val res = api.searchOrDiscover(credential, filter, page)) {
            is TmdbApiOutcome.Success -> {
                if (page == 1 && filter.query.trim().length >= 2) {
                    entertainmentPreferences.recordSearchQuery(filter.query)
                }
                res
            }
            is TmdbApiOutcome.Unauthorized -> {
                handleUnauthorized(res.message)
                res
            }
            else -> res
        }
    }

    suspend fun toggleEpisodeWatched(tvId: Int, seasonNumber: Int, episodeNumber: Int) =
        entertainmentPreferences.toggleEpisodeWatched(tvId, seasonNumber, episodeNumber)

    suspend fun setSeasonWatched(tvId: Int, seasonNumber: Int, episodeNumbers: List<Int>, watched: Boolean) =
        entertainmentPreferences.setSeasonWatched(tvId, seasonNumber, episodeNumbers, watched)

    suspend fun toggleMovieWatched(movieId: Int) =
        entertainmentPreferences.toggleMovieWatched(movieId)

    suspend fun clearRecentlyViewed() =
        entertainmentPreferences.clearRecentlyViewed()

    suspend fun removeSearchQuery(query: String) =
        entertainmentPreferences.removeSearchQuery(query)

    suspend fun clearSearchHistory() =
        entertainmentPreferences.clearSearchHistory()

    fun clearApiCache() {
        cache.clearAll()
    }

    private suspend fun handleUnauthorized(message: String) {
        ambientMoviesPreferences.updateConnectionStatus(
            status = TmdbConnectionStatus.INVALID_KEY,
            errorMessage = message
        )
    }

    private suspend fun recordMovieView(movie: TmdbMovieDetails) {
        entertainmentPreferences.recordRecentlyViewed(
            RecentlyViewedItem(
                id = movie.id,
                mediaType = TmdbMediaType.MOVIE,
                title = movie.title,
                subtitle = movie.releaseDate?.take(4).orEmpty(),
                imagePath = movie.posterPath,
                viewedAtEpochMs = System.currentTimeMillis()
            )
        )
    }

    private suspend fun recordTvView(tv: TmdbTvDetails) {
        entertainmentPreferences.recordRecentlyViewed(
            RecentlyViewedItem(
                id = tv.id,
                mediaType = TmdbMediaType.TV,
                title = tv.title,
                subtitle = tv.firstAirDate?.take(4).orEmpty(),
                imagePath = tv.posterPath,
                viewedAtEpochMs = System.currentTimeMillis()
            )
        )
    }

    private suspend fun recordPersonView(person: TmdbPersonDetails) {
        entertainmentPreferences.recordRecentlyViewed(
            RecentlyViewedItem(
                id = person.id,
                mediaType = TmdbMediaType.PERSON,
                title = person.name,
                subtitle = person.knownForDepartment,
                imagePath = person.profilePath,
                viewedAtEpochMs = System.currentTimeMillis()
            )
        )
    }
}
