package data.movies

import domain.movies.MoviesHomeFeed
import domain.movies.MoviesSearchCategory
import domain.movies.MoviesSearchFilter
import domain.movies.MoviesSortOption
import domain.movies.SouthIndianLanguage
import domain.movies.TmdbCollectionDetails
import domain.movies.TmdbCollectionSummary
import domain.movies.TmdbMediaSummary
import domain.movies.TmdbMediaType
import domain.movies.TmdbMovieDetails
import domain.movies.TmdbPagedResult
import domain.movies.TmdbPersonDetails
import domain.movies.TmdbPersonSummary
import domain.movies.TmdbSeasonDetails
import domain.movies.TmdbTvDetails
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * Official TMDB v3 entertainment API facade built strictly on top of MAYUR's single
 * hardened [TmdbApiClient] (shared OkHttpClient pinned to `api.themoviedb.org`, Keystore
 * credential auth supporting v3 API keys & v4 Read Access Tokens, bounded 2MB reads,
 * and automatic credential redaction).
 */
class TmdbEntertainmentApi(
    private val apiClient: TmdbApiClient = TmdbApiClient()
) {
    companion object {
        const val DEFAULT_REGION = "IN"
        private const val MAX_FEATURED_COLLECTIONS = 8
    }

    suspend fun fetchHomeFeed(
        rawCredential: String,
        today: LocalDate = LocalDate.now(),
        southLanguage: SouthIndianLanguage = SouthIndianLanguage.ALL
    ): TmdbApiOutcome<MoviesHomeFeed> = withContext(Dispatchers.IO) {
        val clean = TmdbCredentialVault.normalizeRawCredential(rawCredential)
        val validationError = TmdbCredentialVault.validateFormat(clean)
        if (validationError != null) return@withContext TmdbApiOutcome.Unauthorized(validationError)

        val todayIso = today.toString()
        val futureEndIso = today.plusDays(180).toString()

        coroutineScope {
            val trendingDeferred = async {
                get(clean, listOf("trending", "movie", "week"), mapOf("page" to "1"))
            }
            val upcomingTheatricalDeferred = async {
                get(
                    clean,
                    listOf("discover", "movie"),
                    mapOf(
                        "region" to DEFAULT_REGION,
                        "with_release_type" to "2|3",
                        "release_date.gte" to todayIso,
                        "release_date.lte" to futureEndIso,
                        "sort_by" to "popularity.desc",
                        "include_adult" to "false",
                        "page" to "1"
                    )
                )
            }
            val upcomingOttDeferred = async {
                // TMDB release type 4 = Digital; strictly labeled as TMDB digital listings, not guaranteed OTT dates.
                get(
                    clean,
                    listOf("discover", "movie"),
                    mapOf(
                        "region" to DEFAULT_REGION,
                        "watch_region" to DEFAULT_REGION,
                        "with_release_type" to "4",
                        "release_date.gte" to today.minusDays(14).toString(),
                        "release_date.lte" to futureEndIso,
                        "sort_by" to "popularity.desc",
                        "include_adult" to "false",
                        "page" to "1"
                    )
                )
            }
            val popularMoviesDeferred = async {
                get(clean, listOf("movie", "popular"), mapOf("region" to DEFAULT_REGION, "page" to "1"))
            }
            val topRatedMoviesDeferred = async {
                get(clean, listOf("movie", "top_rated"), mapOf("region" to DEFAULT_REGION, "page" to "1"))
            }
            val southIndianDeferred = async {
                val langParam = southLanguage.code ?: SouthIndianLanguage.discoveryParam
                get(
                    clean,
                    listOf("discover", "movie"),
                    mapOf(
                        "with_origin_country" to DEFAULT_REGION,
                        "with_original_language" to langParam,
                        "sort_by" to "popularity.desc",
                        "vote_count.gte" to "25",
                        "include_adult" to "false",
                        "page" to "1"
                    )
                )
            }
            val upcomingTvDeferred = async {
                get(
                    clean,
                    listOf("discover", "tv"),
                    mapOf(
                        "first_air_date.gte" to todayIso,
                        "first_air_date.lte" to futureEndIso,
                        "sort_by" to "popularity.desc",
                        "include_adult" to "false",
                        "page" to "1"
                    )
                )
            }
            val popularTvDeferred = async {
                get(clean, listOf("tv", "popular"), mapOf("page" to "1"))
            }
            val airingTodayDeferred = async {
                get(clean, listOf("tv", "airing_today"), mapOf("page" to "1"))
            }
            val currentlyAiringDeferred = async {
                get(clean, listOf("tv", "on_the_air"), mapOf("page" to "1"))
            }
            val popularActorsDeferred = async {
                get(clean, listOf("person", "popular"), mapOf("page" to "1"))
            }
            val movieGenresDeferred = async { get(clean, listOf("genre", "movie", "list"), emptyMap()) }
            val tvGenresDeferred = async { get(clean, listOf("genre", "tv", "list"), emptyMap()) }

            val trending = trendingDeferred.await()
            val upcomingTheatrical = upcomingTheatricalDeferred.await()
            val upcomingOtt = upcomingOttDeferred.await()
            val popularMovies = popularMoviesDeferred.await()
            val topRated = topRatedMoviesDeferred.await()
            val southIndian = southIndianDeferred.await()
            val upcomingTv = upcomingTvDeferred.await()
            val popularTv = popularTvDeferred.await()
            val airingToday = airingTodayDeferred.await()
            val currentlyAiring = currentlyAiringDeferred.await()
            val popularActors = popularActorsDeferred.await()
            val movieGenres = movieGenresDeferred.await()
            val tvGenres = tvGenresDeferred.await()

            val allOutcomes = listOf(
                trending, upcomingTheatrical, upcomingOtt, popularMovies, topRated,
                southIndian, upcomingTv, popularTv, airingToday, currentlyAiring,
                popularActors, movieGenres, tvGenres
            )

            // Propagate auth failure immediately if key was revoked or rejected
            val unauthorized = allOutcomes.filterIsInstance<TmdbApiOutcome.Unauthorized>().firstOrNull()
            if (unauthorized != null) return@coroutineScope unauthorized

            val trendingList = (trending as? TmdbApiOutcome.Success)?.let {
                TmdbEntertainmentParsers.parseMediaSummaryList(it.data, TmdbMediaType.MOVIE).items
            }.orEmpty()
            val theatricalList = (upcomingTheatrical as? TmdbApiOutcome.Success)?.let {
                TmdbEntertainmentParsers.parseMediaSummaryList(it.data, TmdbMediaType.MOVIE).items
            }.orEmpty()
            val ottList = (upcomingOtt as? TmdbApiOutcome.Success)?.let {
                TmdbEntertainmentParsers.parseMediaSummaryList(it.data, TmdbMediaType.MOVIE).items
            }.orEmpty()
            val popularMoviesList = (popularMovies as? TmdbApiOutcome.Success)?.let {
                TmdbEntertainmentParsers.parseMediaSummaryList(it.data, TmdbMediaType.MOVIE).items
            }.orEmpty()
            val topRatedList = (topRated as? TmdbApiOutcome.Success)?.let {
                TmdbEntertainmentParsers.parseMediaSummaryList(it.data, TmdbMediaType.MOVIE).items
            }.orEmpty()
            val southIndianList = (southIndian as? TmdbApiOutcome.Success)?.let {
                val parsed = TmdbEntertainmentParsers.parseMediaSummaryList(it.data, TmdbMediaType.MOVIE).items
                TmdbEntertainmentParsers.filterVerifiedSouthIndianMovies(parsed, southLanguage)
            }.orEmpty()
            val upcomingTvList = (upcomingTv as? TmdbApiOutcome.Success)?.let {
                TmdbEntertainmentParsers.parseMediaSummaryList(it.data, TmdbMediaType.TV).items
            }.orEmpty()
            val popularTvList = (popularTv as? TmdbApiOutcome.Success)?.let {
                TmdbEntertainmentParsers.parseMediaSummaryList(it.data, TmdbMediaType.TV).items
            }.orEmpty()
            val airingTodayList = (airingToday as? TmdbApiOutcome.Success)?.let {
                TmdbEntertainmentParsers.parseMediaSummaryList(it.data, TmdbMediaType.TV).items
            }.orEmpty()
            val onTheAirList = (currentlyAiring as? TmdbApiOutcome.Success)?.let {
                TmdbEntertainmentParsers.parseMediaSummaryList(it.data, TmdbMediaType.TV).items
            }.orEmpty()
            val actorsList = (popularActors as? TmdbApiOutcome.Success)?.let {
                TmdbEntertainmentParsers.parsePersonPagedResult(it.data).items
            }.orEmpty()
            val movieGenresMap = (movieGenres as? TmdbApiOutcome.Success)?.let {
                TmdbEntertainmentParsers.parseGenreList(it.data)
            }.orEmpty()
            val tvGenresMap = (tvGenres as? TmdbApiOutcome.Success)?.let {
                TmdbEntertainmentParsers.parseGenreList(it.data)
            }.orEmpty()

            val anySuccess = allOutcomes.any { it is TmdbApiOutcome.Success }
            if (!anySuccess) {
                val err = allOutcomes.filterIsInstance<TmdbApiOutcome.RateLimited>().firstOrNull()
                    ?: allOutcomes.filterIsInstance<TmdbApiOutcome.NetworkError>().firstOrNull()
                    ?: allOutcomes.filterIsInstance<TmdbApiOutcome.HttpError>().firstOrNull()
                    ?: TmdbApiOutcome.NetworkError("Unable to load Movies & TV data from TMDB.")
                return@coroutineScope err
            }

            // Discover authentic TMDB collections from top trending/popular/top-rated movie IDs only
            val collectionSeedIds = (trendingList + popularMoviesList + topRatedList)
                .map { it.id }
                .distinct()
                .take(12)
            val featuredCollections = discoverCollectionsFromMovieIds(clean, collectionSeedIds)

            val heroCandidates = buildList {
                addAll(trendingList.filter { !it.backdropPath.isNullOrBlank() }.take(4))
                addAll(popularTvList.filter { !it.backdropPath.isNullOrBlank() }.take(2))
            }.distinctBy { it.uniqueKey }.take(6)

            val ottNote = if (ottList.isEmpty()) {
                "No verified TMDB digital release listings found in this window. TMDB does not publish guaranteed OTT premiere dates."
            } else {
                "Showing TMDB digital release type (4) listings for India where available. Exact streaming-platform premiere dates may vary."
            }

            TmdbApiOutcome.Success(
                MoviesHomeFeed(
                    heroItems = heroCandidates,
                    upcomingTheatricalMovies = theatricalList,
                    upcomingOttMovies = ottList,
                    ottDataNote = ottNote,
                    upcomingTvSeries = upcomingTvList,
                    trendingMovies = trendingList,
                    popularMovies = popularMoviesList,
                    topRatedMovies = topRatedList,
                    southIndianMovies = southIndianList,
                    popularTvSeries = popularTvList,
                    airingTodayTv = airingTodayList,
                    currentlyAiringTv = onTheAirList,
                    popularActors = actorsList,
                    featuredCollections = featuredCollections,
                    movieGenres = movieGenresMap,
                    tvGenres = tvGenresMap,
                    fetchedAtEpochMs = System.currentTimeMillis(),
                    isFromCache = false
                )
            )
        }
    }

    suspend fun fetchSouthIndianMovies(
        rawCredential: String,
        language: SouthIndianLanguage,
        page: Int = 1
    ): TmdbApiOutcome<TmdbPagedResult<TmdbMediaSummary>> = withContext(Dispatchers.IO) {
        val clean = TmdbCredentialVault.normalizeRawCredential(rawCredential)
        val validationError = TmdbCredentialVault.validateFormat(clean)
        if (validationError != null) return@withContext TmdbApiOutcome.Unauthorized(validationError)
        val langParam = language.code ?: SouthIndianLanguage.discoveryParam
        val outcome = get(
            clean,
            listOf("discover", "movie"),
            mapOf(
                "with_origin_country" to DEFAULT_REGION,
                "with_original_language" to langParam,
                "sort_by" to "popularity.desc",
                "vote_count.gte" to "25",
                "include_adult" to "false",
                "page" to page.coerceAtLeast(1).toString()
            )
        )
        when (outcome) {
            is TmdbApiOutcome.Success -> {
                val parsed = TmdbEntertainmentParsers.parseMediaSummaryList(outcome.data, TmdbMediaType.MOVIE)
                TmdbApiOutcome.Success(
                    parsed.copy(
                        items = TmdbEntertainmentParsers.filterVerifiedSouthIndianMovies(parsed.items, language)
                    )
                )
            }
            is TmdbApiOutcome.Unauthorized -> outcome
            is TmdbApiOutcome.RateLimited -> outcome
            is TmdbApiOutcome.NetworkError -> outcome
            is TmdbApiOutcome.HttpError -> outcome
        }
    }

    internal suspend fun fetchMovieDetailsRaw(rawCredential: String, movieId: Int): TmdbApiOutcome<String> =
        withContext(Dispatchers.IO) {
            val clean = TmdbCredentialVault.normalizeRawCredential(rawCredential)
            TmdbCredentialVault.validateFormat(clean)?.let { return@withContext TmdbApiOutcome.Unauthorized(it) }
            get(
                clean,
                listOf("movie", movieId.toString()),
                mapOf("append_to_response" to "credits,recommendations,similar,release_dates,watch/providers")
            )
        }

    suspend fun fetchMovieDetails(
        rawCredential: String,
        movieId: Int
    ): TmdbApiOutcome<TmdbMovieDetails> = when (val res = fetchMovieDetailsRaw(rawCredential, movieId)) {
        is TmdbApiOutcome.Success -> TmdbEntertainmentParsers.parseMovieDetails(res.data)
            ?.let { TmdbApiOutcome.Success(it) }
            ?: TmdbApiOutcome.HttpError(500, "Could not parse TMDB movie details.")
        is TmdbApiOutcome.Unauthorized -> res
        is TmdbApiOutcome.RateLimited -> res
        is TmdbApiOutcome.NetworkError -> res
        is TmdbApiOutcome.HttpError -> res
    }

    internal suspend fun fetchTvDetailsRaw(rawCredential: String, tvId: Int): TmdbApiOutcome<String> =
        withContext(Dispatchers.IO) {
            val clean = TmdbCredentialVault.normalizeRawCredential(rawCredential)
            TmdbCredentialVault.validateFormat(clean)?.let { return@withContext TmdbApiOutcome.Unauthorized(it) }
            get(
                clean,
                listOf("tv", tvId.toString()),
                mapOf("append_to_response" to "credits,recommendations,similar,watch/providers")
            )
        }

    suspend fun fetchTvDetails(
        rawCredential: String,
        tvId: Int
    ): TmdbApiOutcome<TmdbTvDetails> = when (val res = fetchTvDetailsRaw(rawCredential, tvId)) {
        is TmdbApiOutcome.Success -> TmdbEntertainmentParsers.parseTvDetails(res.data)
            ?.let { TmdbApiOutcome.Success(it) }
            ?: TmdbApiOutcome.HttpError(500, "Could not parse TMDB TV details.")
        is TmdbApiOutcome.Unauthorized -> res
        is TmdbApiOutcome.RateLimited -> res
        is TmdbApiOutcome.NetworkError -> res
        is TmdbApiOutcome.HttpError -> res
    }

    internal suspend fun fetchSeasonDetailsRaw(rawCredential: String, tvId: Int, seasonNumber: Int): TmdbApiOutcome<String> =
        withContext(Dispatchers.IO) {
            val clean = TmdbCredentialVault.normalizeRawCredential(rawCredential)
            TmdbCredentialVault.validateFormat(clean)?.let { return@withContext TmdbApiOutcome.Unauthorized(it) }
            get(clean, listOf("tv", tvId.toString(), "season", seasonNumber.toString()), emptyMap())
        }

    suspend fun fetchSeasonDetails(
        rawCredential: String,
        tvId: Int,
        seasonNumber: Int
    ): TmdbApiOutcome<TmdbSeasonDetails> = when (val res = fetchSeasonDetailsRaw(rawCredential, tvId, seasonNumber)) {
        is TmdbApiOutcome.Success -> TmdbEntertainmentParsers.parseSeasonDetails(res.data)
            ?.let { TmdbApiOutcome.Success(it) }
            ?: TmdbApiOutcome.HttpError(500, "Could not parse TMDB season details.")
        is TmdbApiOutcome.Unauthorized -> res
        is TmdbApiOutcome.RateLimited -> res
        is TmdbApiOutcome.NetworkError -> res
        is TmdbApiOutcome.HttpError -> res
    }

    internal suspend fun fetchPersonDetailsRaw(rawCredential: String, personId: Int): TmdbApiOutcome<String> =
        withContext(Dispatchers.IO) {
            val clean = TmdbCredentialVault.normalizeRawCredential(rawCredential)
            TmdbCredentialVault.validateFormat(clean)?.let { return@withContext TmdbApiOutcome.Unauthorized(it) }
            get(
                clean,
                listOf("person", personId.toString()),
                mapOf("append_to_response" to "combined_credits")
            )
        }

    suspend fun fetchPersonDetails(
        rawCredential: String,
        personId: Int
    ): TmdbApiOutcome<TmdbPersonDetails> = when (val res = fetchPersonDetailsRaw(rawCredential, personId)) {
        is TmdbApiOutcome.Success -> TmdbEntertainmentParsers.parsePersonDetails(res.data)
            ?.let { TmdbApiOutcome.Success(it) }
            ?: TmdbApiOutcome.HttpError(500, "Could not parse TMDB actor details.")
        is TmdbApiOutcome.Unauthorized -> res
        is TmdbApiOutcome.RateLimited -> res
        is TmdbApiOutcome.NetworkError -> res
        is TmdbApiOutcome.HttpError -> res
    }

    internal suspend fun fetchCollectionDetailsRaw(rawCredential: String, collectionId: Int): TmdbApiOutcome<String> =
        withContext(Dispatchers.IO) {
            val clean = TmdbCredentialVault.normalizeRawCredential(rawCredential)
            TmdbCredentialVault.validateFormat(clean)?.let { return@withContext TmdbApiOutcome.Unauthorized(it) }
            get(clean, listOf("collection", collectionId.toString()), emptyMap())
        }

    suspend fun fetchCollectionDetails(
        rawCredential: String,
        collectionId: Int
    ): TmdbApiOutcome<TmdbCollectionDetails> = when (val res = fetchCollectionDetailsRaw(rawCredential, collectionId)) {
        is TmdbApiOutcome.Success -> TmdbEntertainmentParsers.parseCollectionDetails(res.data)
            ?.let { TmdbApiOutcome.Success(it) }
            ?: TmdbApiOutcome.HttpError(500, "Could not parse TMDB collection details.")
        is TmdbApiOutcome.Unauthorized -> res
        is TmdbApiOutcome.RateLimited -> res
        is TmdbApiOutcome.NetworkError -> res
        is TmdbApiOutcome.HttpError -> res
    }

    suspend fun fetchMoviesWithCastOrCrew(
        rawCredential: String,
        personId: Int,
        isDirector: Boolean
    ): TmdbApiOutcome<List<TmdbMediaSummary>> = withContext(Dispatchers.IO) {
        val clean = TmdbCredentialVault.normalizeRawCredential(rawCredential)
        val validationError = TmdbCredentialVault.validateFormat(clean)
        if (validationError != null) return@withContext TmdbApiOutcome.Unauthorized(validationError)

        val params = buildMap {
            put(if (isDirector) "with_crew" else "with_cast", personId.toString())
            put("sort_by", "popularity.desc")
            put("include_adult", "false")
            put("page", "1")
        }
        when (val res = get(clean, listOf("discover", "movie"), params)) {
            is TmdbApiOutcome.Success -> TmdbApiOutcome.Success(
                TmdbEntertainmentParsers.parseMediaSummaryList(res.data, TmdbMediaType.MOVIE).items
            )
            is TmdbApiOutcome.Unauthorized -> res
            is TmdbApiOutcome.RateLimited -> res
            is TmdbApiOutcome.NetworkError -> res
            is TmdbApiOutcome.HttpError -> res
        }
    }

    data class SearchResultBundle(
        val media: List<TmdbMediaSummary> = emptyList(),
        val people: List<TmdbPersonSummary> = emptyList(),
        val page: Int = 1,
        val totalPages: Int = 1,
        val totalResults: Int = 0
    )

    suspend fun searchOrDiscover(
        rawCredential: String,
        filter: MoviesSearchFilter,
        page: Int = 1
    ): TmdbApiOutcome<SearchResultBundle> = withContext(Dispatchers.IO) {
        val clean = TmdbCredentialVault.normalizeRawCredential(rawCredential)
        val validationError = TmdbCredentialVault.validateFormat(clean)
        if (validationError != null) return@withContext TmdbApiOutcome.Unauthorized(validationError)

        val query = filter.query.trim()
        val safePage = page.coerceAtLeast(1).toString()

        if (query.isNotEmpty()) {
            val res = when (filter.category) {
                MoviesSearchCategory.MULTI -> get(
                    clean,
                    listOf("search", "multi"),
                    buildMap {
                        put("query", query)
                        put("include_adult", "false")
                        put("page", safePage)
                    }
                )
                MoviesSearchCategory.MOVIES -> get(
                    clean,
                    listOf("search", "movie"),
                    buildMap {
                        put("query", query)
                        put("include_adult", "false")
                        put("page", safePage)
                        filter.year?.let { put("primary_release_year", it.toString()) }
                    }
                )
                MoviesSearchCategory.TV -> get(
                    clean,
                    listOf("search", "tv"),
                    buildMap {
                        put("query", query)
                        put("include_adult", "false")
                        put("page", safePage)
                        filter.year?.let { put("first_air_date_year", it.toString()) }
                    }
                )
                MoviesSearchCategory.PEOPLE -> get(
                    clean,
                    listOf("search", "person"),
                    buildMap {
                        put("query", query)
                        put("include_adult", "false")
                        put("page", safePage)
                    }
                )
            }
            return@withContext when (res) {
                is TmdbApiOutcome.Success -> {
                    val bundle = when (filter.category) {
                        MoviesSearchCategory.MULTI -> {
                            val parsed = TmdbEntertainmentParsers.parseMultiSearch(res.data)
                            SearchResultBundle(
                                media = applyClientFiltersAndSort(parsed.media, filter),
                                people = parsed.people,
                                page = parsed.page,
                                totalPages = parsed.totalPages,
                                totalResults = parsed.totalResults
                            )
                        }
                        MoviesSearchCategory.MOVIES -> {
                            val parsed = TmdbEntertainmentParsers.parseMediaSummaryList(res.data, TmdbMediaType.MOVIE)
                            SearchResultBundle(
                                media = applyClientFiltersAndSort(parsed.items, filter),
                                page = parsed.page,
                                totalPages = parsed.totalPages,
                                totalResults = parsed.totalResults
                            )
                        }
                        MoviesSearchCategory.TV -> {
                            val parsed = TmdbEntertainmentParsers.parseMediaSummaryList(res.data, TmdbMediaType.TV)
                            SearchResultBundle(
                                media = applyClientFiltersAndSort(parsed.items, filter),
                                page = parsed.page,
                                totalPages = parsed.totalPages,
                                totalResults = parsed.totalResults
                            )
                        }
                        MoviesSearchCategory.PEOPLE -> {
                            val parsed = TmdbEntertainmentParsers.parsePersonPagedResult(res.data)
                            SearchResultBundle(
                                people = parsed.items,
                                page = parsed.page,
                                totalPages = parsed.totalPages,
                                totalResults = parsed.totalResults
                            )
                        }
                    }
                    TmdbApiOutcome.Success(bundle)
                }
                is TmdbApiOutcome.Unauthorized -> res
                is TmdbApiOutcome.RateLimited -> res
                is TmdbApiOutcome.NetworkError -> res
                is TmdbApiOutcome.HttpError -> res
            }
        }

        // Empty query -> official TMDB discover endpoints so filters & sorting work directly server-side
        when (filter.category) {
            MoviesSearchCategory.PEOPLE -> {
                when (val res = get(clean, listOf("person", "popular"), mapOf("page" to safePage))) {
                    is TmdbApiOutcome.Success -> {
                        val parsed = TmdbEntertainmentParsers.parsePersonPagedResult(res.data)
                        TmdbApiOutcome.Success(
                            SearchResultBundle(
                                people = parsed.items,
                                page = parsed.page,
                                totalPages = parsed.totalPages,
                                totalResults = parsed.totalResults
                            )
                        )
                    }
                    is TmdbApiOutcome.Unauthorized -> res
                    is TmdbApiOutcome.RateLimited -> res
                    is TmdbApiOutcome.NetworkError -> res
                    is TmdbApiOutcome.HttpError -> res
                }
            }
            MoviesSearchCategory.TV -> {
                val params = buildTvDiscoverParams(filter, safePage)
                when (val res = get(clean, listOf("discover", "tv"), params)) {
                    is TmdbApiOutcome.Success -> {
                        val parsed = TmdbEntertainmentParsers.parseMediaSummaryList(res.data, TmdbMediaType.TV)
                        val items = if (filter.sortOption.clientSortOnly) {
                            applyClientSort(parsed.items, filter.sortOption)
                        } else parsed.items
                        TmdbApiOutcome.Success(
                            SearchResultBundle(
                                media = items,
                                page = parsed.page,
                                totalPages = parsed.totalPages,
                                totalResults = parsed.totalResults
                            )
                        )
                    }
                    is TmdbApiOutcome.Unauthorized -> res
                    is TmdbApiOutcome.RateLimited -> res
                    is TmdbApiOutcome.NetworkError -> res
                    is TmdbApiOutcome.HttpError -> res
                }
            }
            MoviesSearchCategory.MOVIES, MoviesSearchCategory.MULTI -> {
                val params = buildMovieDiscoverParams(filter, safePage)
                when (val res = get(clean, listOf("discover", "movie"), params)) {
                    is TmdbApiOutcome.Success -> {
                        val parsed = TmdbEntertainmentParsers.parseMediaSummaryList(res.data, TmdbMediaType.MOVIE)
                        val items = if (filter.sortOption.clientSortOnly) {
                            applyClientSort(parsed.items, filter.sortOption)
                        } else parsed.items
                        TmdbApiOutcome.Success(
                            SearchResultBundle(
                                media = items,
                                page = parsed.page,
                                totalPages = parsed.totalPages,
                                totalResults = parsed.totalResults
                            )
                        )
                    }
                    is TmdbApiOutcome.Unauthorized -> res
                    is TmdbApiOutcome.RateLimited -> res
                    is TmdbApiOutcome.NetworkError -> res
                    is TmdbApiOutcome.HttpError -> res
                }
            }
        }
    }

    internal fun buildMovieDiscoverParams(filter: MoviesSearchFilter, page: String): Map<String, String> = buildMap {
        put("include_adult", "false")
        put("page", page)
        put("sort_by", filter.sortOption.movieDiscoverSort)
        filter.genreId?.let { put("with_genres", it.toString()) }
        filter.year?.let { put("primary_release_year", it.toString()) }
        filter.minRating?.takeIf { it > 0f }?.let {
            put("vote_average.gte", it.toString())
            put("vote_count.gte", "20")
        }
        filter.originalLanguage?.takeIf { it.isNotBlank() }?.let { put("with_original_language", it) }
        filter.originCountry?.takeIf { it.isNotBlank() }?.let { put("with_origin_country", it) }
        filter.releaseStatus.movieReleaseTypeParam?.let { put("with_release_type", it) }
        if (filter.releaseStatus == domain.movies.MoviesReleaseStatusFilter.UPCOMING) {
            put("release_date.gte", LocalDate.now().toString())
        }
    }

    internal fun buildTvDiscoverParams(filter: MoviesSearchFilter, page: String): Map<String, String> = buildMap {
        put("include_adult", "false")
        put("page", page)
        put("sort_by", filter.sortOption.tvDiscoverSort)
        filter.genreId?.let { put("with_genres", it.toString()) }
        filter.year?.let { put("first_air_date_year", it.toString()) }
        filter.minRating?.takeIf { it > 0f }?.let {
            put("vote_average.gte", it.toString())
            put("vote_count.gte", "15")
        }
        filter.originalLanguage?.takeIf { it.isNotBlank() }?.let { put("with_original_language", it) }
        filter.originCountry?.takeIf { it.isNotBlank() }?.let { put("with_origin_country", it) }
        filter.releaseStatus.tvStatusParam?.let { put("with_status", it) }
    }

    private suspend fun discoverCollectionsFromMovieIds(
        cleanCredential: String,
        movieIds: List<Int>
    ): List<TmdbCollectionSummary> = coroutineScope {
        val deferreds = movieIds.map { movieId ->
            async {
                val res = get(cleanCredential, listOf("movie", movieId.toString()), emptyMap())
                if (res is TmdbApiOutcome.Success) {
                    TmdbEntertainmentParsers.parseMovieDetails(res.data)?.belongsToCollection
                } else null
            }
        }
        deferreds.awaitAll()
            .filterNotNull()
            .distinctBy { it.id }
            .take(MAX_FEATURED_COLLECTIONS)
    }

    private fun applyClientFiltersAndSort(
        items: List<TmdbMediaSummary>,
        filter: MoviesSearchFilter
    ): List<TmdbMediaSummary> {
        val filtered = items.filter { item ->
            val genreOk = filter.genreId == null || filter.genreId in item.genreIds
            val yearOk = filter.year == null || item.displayYear == filter.year.toString()
            val ratingOk = filter.minRating == null || filter.minRating <= 0f || item.voteAverage >= filter.minRating
            val langOk = filter.originalLanguage.isNullOrBlank() ||
                item.originalLanguage.equals(filter.originalLanguage, ignoreCase = true)
            val countryOk = filter.originCountry.isNullOrBlank() ||
                item.originCountries.any { it.equals(filter.originCountry, ignoreCase = true) }
            genreOk && yearOk && ratingOk && langOk && countryOk
        }
        return applyClientSort(filtered, filter.sortOption)
    }

    private fun applyClientSort(
        items: List<TmdbMediaSummary>,
        sort: MoviesSortOption
    ): List<TmdbMediaSummary> = when (sort) {
        MoviesSortOption.POPULARITY_DESC -> items.sortedByDescending { it.popularity }
        MoviesSortOption.POPULARITY_ASC -> items.sortedBy { it.popularity }
        MoviesSortOption.RATING_DESC -> items.sortedByDescending { it.voteAverage }
        MoviesSortOption.RATING_ASC -> items.sortedBy { it.voteAverage }
        MoviesSortOption.RELEASE_DATE_DESC -> items.sortedByDescending { it.releaseDate.orEmpty() }
        MoviesSortOption.RELEASE_DATE_ASC -> items.sortedBy { it.releaseDate?.ifBlank { "9999-99-99" } ?: "9999-99-99" }
        MoviesSortOption.TITLE_ASC -> items.sortedBy { it.title.lowercase() }
        MoviesSortOption.TITLE_DESC -> items.sortedByDescending { it.title.lowercase() }
    }

    private fun get(
        cleanCredential: String,
        pathSegments: List<String>,
        queryParams: Map<String, String>
    ): TmdbApiOutcome<String> {
        val req = apiClient.buildAuthenticatedRequest(pathSegments, queryParams, cleanCredential)
        return apiClient.executeRequest(req, cleanCredential)
    }
}
