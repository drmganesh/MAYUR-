package data.movies

import domain.movies.MoviesHomeFeed
import domain.movies.SouthIndianLanguage
import domain.movies.TmdbCastMember
import domain.movies.TmdbCollectionDetails
import domain.movies.TmdbCollectionSummary
import domain.movies.TmdbCrewMember
import domain.movies.TmdbEpisode
import domain.movies.TmdbGenre
import domain.movies.TmdbMediaSummary
import domain.movies.TmdbMediaType
import domain.movies.TmdbMovieDetails
import domain.movies.TmdbPagedResult
import domain.movies.TmdbPersonCredit
import domain.movies.TmdbPersonDetails
import domain.movies.TmdbPersonSummary
import domain.movies.TmdbProductionCompany
import domain.movies.TmdbReleaseType
import domain.movies.TmdbSeasonDetails
import domain.movies.TmdbSeasonSummary
import domain.movies.TmdbTvDetails
import domain.movies.TmdbWatchProvider
import domain.movies.TmdbWatchProviderCategory
import domain.movies.TmdbWatchProvidersSummary
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * Strict parsers for official TMDB v3 REST API JSON payloads.
 * Never fabricates missing titles, dates, ratings, overviews, or collections.
 */
object TmdbEntertainmentParsers {

    internal fun JSONObject.optCleanString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = optString(key, "").trim()
        return value.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }

    internal fun JSONObject.optCleanDouble(key: String): Double {
        val v = optDouble(key, 0.0)
        return if (v.isNaN() || v.isInfinite()) 0.0 else v
    }

    internal fun JSONObject.optIntList(key: String): List<Int> {
        val arr = optJSONArray(key) ?: return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val id = arr.optInt(i, -1)
                if (id > 0) add(id)
            }
        }
    }

    internal fun JSONObject.optStringList(key: String): List<String> {
        val arr = optJSONArray(key) ?: return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val s = arr.optString(i, "").trim()
                if (s.isNotEmpty() && !s.equals("null", ignoreCase = true)) add(s)
            }
        }
    }

    fun parseGenreList(jsonBody: String): Map<Int, String> {
        val root = runCatching { JSONObject(jsonBody) }.getOrNull() ?: return emptyMap()
        val arr = root.optJSONArray("genres") ?: return emptyMap()
        val map = LinkedHashMap<Int, String>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optInt("id", -1)
            val name = obj.optCleanString("name") ?: continue
            if (id > 0) map[id] = name
        }
        return map
    }

    fun parseMediaSummaryList(jsonBody: String, defaultType: TmdbMediaType): TmdbPagedResult<TmdbMediaSummary> {
        val root = runCatching { JSONObject(jsonBody) }.getOrNull()
            ?: return TmdbPagedResult(1, 1, 0, emptyList())
        val page = root.optInt("page", 1).coerceAtLeast(1)
        val totalPages = root.optInt("total_pages", 1).coerceAtLeast(1)
        val totalResults = root.optInt("total_results", 0).coerceAtLeast(0)
        val results = root.optJSONArray("results") ?: JSONArray()
        val items = ArrayList<TmdbMediaSummary>(results.length())
        for (i in 0 until results.length()) {
            val item = results.optJSONObject(i) ?: continue
            parseMediaSummaryObject(item, defaultType)?.let(items::add)
        }
        return TmdbPagedResult(page, totalPages, totalResults, items.distinctBy { it.uniqueKey })
    }

    fun parseMediaSummaryObject(obj: JSONObject, defaultType: TmdbMediaType): TmdbMediaSummary? {
        val wireType = obj.optCleanString("media_type")
        val type = TmdbMediaType.fromWire(wireType) ?: defaultType
        if (type == TmdbMediaType.PERSON) return null
        val id = obj.optInt("id", -1)
        if (id <= 0) return null

        val title = when (type) {
            TmdbMediaType.MOVIE -> obj.optCleanString("title") ?: obj.optCleanString("original_title")
            TmdbMediaType.TV -> obj.optCleanString("name") ?: obj.optCleanString("original_name")
            TmdbMediaType.PERSON -> null
        } ?: return null

        val originalTitle = when (type) {
            TmdbMediaType.MOVIE -> obj.optCleanString("original_title") ?: title
            TmdbMediaType.TV -> obj.optCleanString("original_name") ?: title
            TmdbMediaType.PERSON -> title
        }

        val date = when (type) {
            TmdbMediaType.MOVIE -> obj.optCleanString("release_date")
            TmdbMediaType.TV -> obj.optCleanString("first_air_date")
            TmdbMediaType.PERSON -> null
        }

        return TmdbMediaSummary(
            id = id,
            mediaType = type,
            title = title,
            originalTitle = originalTitle,
            overview = obj.optCleanString("overview").orEmpty(),
            posterPath = obj.optCleanString("poster_path"),
            backdropPath = obj.optCleanString("backdrop_path"),
            releaseDate = date,
            voteAverage = obj.optCleanDouble("vote_average"),
            voteCount = obj.optInt("vote_count", 0).coerceAtLeast(0),
            popularity = obj.optCleanDouble("popularity"),
            genreIds = obj.optIntList("genre_ids"),
            originalLanguage = obj.optCleanString("original_language").orEmpty(),
            originCountries = obj.optStringList("origin_country"),
            adult = obj.optBoolean("adult", false)
        )
    }

    fun parsePersonPagedResult(jsonBody: String): TmdbPagedResult<TmdbPersonSummary> {
        val root = runCatching { JSONObject(jsonBody) }.getOrNull()
            ?: return TmdbPagedResult(1, 1, 0, emptyList())
        val page = root.optInt("page", 1).coerceAtLeast(1)
        val totalPages = root.optInt("total_pages", 1).coerceAtLeast(1)
        val totalResults = root.optInt("total_results", 0).coerceAtLeast(0)
        val results = root.optJSONArray("results") ?: JSONArray()
        val items = ArrayList<TmdbPersonSummary>(results.length())
        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            parsePersonSummaryObject(obj)?.let(items::add)
        }
        return TmdbPagedResult(page, totalPages, totalResults, items.distinctBy { it.id })
    }

    fun parsePersonSummaryObject(obj: JSONObject): TmdbPersonSummary? {
        val id = obj.optInt("id", -1)
        val name = obj.optCleanString("name") ?: return null
        if (id <= 0) return null
        val knownForArr = obj.optJSONArray("known_for")
        val knownForTitles = buildList {
            if (knownForArr != null) {
                for (i in 0 until knownForArr.length()) {
                    val entry = knownForArr.optJSONObject(i) ?: continue
                    val t = entry.optCleanString("title") ?: entry.optCleanString("name")
                    if (!t.isNullOrBlank()) add(t)
                }
            }
        }
        return TmdbPersonSummary(
            id = id,
            name = name,
            profilePath = obj.optCleanString("profile_path"),
            knownForDepartment = obj.optCleanString("known_for_department").orEmpty(),
            popularity = obj.optCleanDouble("popularity"),
            knownForTitles = knownForTitles.distinct().take(4)
        )
    }

    data class MultiSearchParsed(
        val media: List<TmdbMediaSummary>,
        val people: List<TmdbPersonSummary>,
        val page: Int,
        val totalPages: Int,
        val totalResults: Int
    )

    fun parseMultiSearch(jsonBody: String): MultiSearchParsed {
        val root = runCatching { JSONObject(jsonBody) }.getOrNull()
            ?: return MultiSearchParsed(emptyList(), emptyList(), 1, 1, 0)
        val page = root.optInt("page", 1).coerceAtLeast(1)
        val totalPages = root.optInt("total_pages", 1).coerceAtLeast(1)
        val totalResults = root.optInt("total_results", 0).coerceAtLeast(0)
        val results = root.optJSONArray("results") ?: JSONArray()
        val media = ArrayList<TmdbMediaSummary>()
        val people = ArrayList<TmdbPersonSummary>()
        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            when (TmdbMediaType.fromWire(obj.optCleanString("media_type"))) {
                TmdbMediaType.PERSON -> parsePersonSummaryObject(obj)?.let(people::add)
                TmdbMediaType.MOVIE -> parseMediaSummaryObject(obj, TmdbMediaType.MOVIE)?.let(media::add)
                TmdbMediaType.TV -> parseMediaSummaryObject(obj, TmdbMediaType.TV)?.let(media::add)
                null -> Unit
            }
        }
        return MultiSearchParsed(
            media = media.distinctBy { it.uniqueKey },
            people = people.distinctBy { it.id },
            page = page,
            totalPages = totalPages,
            totalResults = totalResults
        )
    }

    fun parseMovieDetails(jsonBody: String, fetchedAtEpochMs: Long = System.currentTimeMillis()): TmdbMovieDetails? {
        val obj = runCatching { JSONObject(jsonBody) }.getOrNull() ?: return null
        val id = obj.optInt("id", -1)
        val title = obj.optCleanString("title") ?: obj.optCleanString("original_title") ?: return null
        if (id <= 0) return null

        val originalTitle = obj.optCleanString("original_title") ?: title
        val genres = parseGenresArray(obj.optJSONArray("genres"))
        val productionCompanies = parseProductionCompanies(obj.optJSONArray("production_companies"))
        val productionCountries = parseProductionCountryCodes(obj.optJSONArray("production_countries"))
        val creditsObj = obj.optJSONObject("credits")
        val cast = parseCast(creditsObj?.optJSONArray("cast"))
        val crew = parseCrew(creditsObj?.optJSONArray("crew"))

        // Keep similar and recommendations STRICTLY separate
        val similarMovies = obj.optJSONObject("similar")?.optJSONArray("results")
            ?.let { parseSummaryArray(it, TmdbMediaType.MOVIE) }.orEmpty()
        val recommendedMovies = obj.optJSONObject("recommendations")?.optJSONArray("results")
            ?.let { parseSummaryArray(it, TmdbMediaType.MOVIE) }.orEmpty()

        val collectionObj = obj.optJSONObject("belongs_to_collection")
        val collection = if (collectionObj != null && collectionObj.optInt("id", -1) > 0) {
            collectionObj.optCleanString("name")?.let { name ->
                TmdbCollectionSummary(
                    id = collectionObj.optInt("id"),
                    name = name,
                    posterPath = collectionObj.optCleanString("poster_path"),
                    backdropPath = collectionObj.optCleanString("backdrop_path")
                )
            }
        } else null

        val watchProviders = parseWatchProviders(obj.optJSONObject("watch/providers"), preferredRegion = "IN")
        val releaseDates = obj.optJSONObject("release_dates")
        val digitalDateIso = extractReleaseDateByType(releaseDates, TmdbReleaseType.DIGITAL, preferredRegion = "IN")
        val theatricalDateIso = extractTheatricalDate(releaseDates, preferredRegion = "IN")

        return TmdbMovieDetails(
            id = id,
            title = title,
            originalTitle = originalTitle,
            tagline = obj.optCleanString("tagline").orEmpty(),
            overview = obj.optCleanString("overview").orEmpty(),
            posterPath = obj.optCleanString("poster_path"),
            backdropPath = obj.optCleanString("backdrop_path"),
            releaseDate = obj.optCleanString("release_date"),
            theatricalReleaseDateIso = theatricalDateIso,
            digitalReleaseDateIso = digitalDateIso,
            runtimeMinutes = obj.optInt("runtime", 0).takeIf { it > 0 },
            status = obj.optCleanString("status").orEmpty(),
            originalLanguage = obj.optCleanString("original_language").orEmpty(),
            productionCountries = productionCountries,
            productionCompanies = productionCompanies,
            genres = genres,
            voteAverage = obj.optCleanDouble("vote_average"),
            voteCount = obj.optInt("vote_count", 0).coerceAtLeast(0),
            popularity = obj.optCleanDouble("popularity"),
            budgetUsd = obj.optLong("budget", 0L).coerceAtLeast(0L),
            revenueUsd = obj.optLong("revenue", 0L).coerceAtLeast(0L),
            belongsToCollection = collection,
            cast = cast,
            crew = crew,
            similarMovies = similarMovies.distinctBy { it.id },
            recommendedMovies = recommendedMovies.distinctBy { it.id },
            watchProviders = watchProviders,
            fetchedAtEpochMs = fetchedAtEpochMs
        )
    }

    fun parseTvDetails(jsonBody: String, fetchedAtEpochMs: Long = System.currentTimeMillis()): TmdbTvDetails? {
        val obj = runCatching { JSONObject(jsonBody) }.getOrNull() ?: return null
        val id = obj.optInt("id", -1)
        val title = obj.optCleanString("name") ?: obj.optCleanString("original_name") ?: return null
        if (id <= 0) return null

        val originalTitle = obj.optCleanString("original_name") ?: title
        val genres = parseGenresArray(obj.optJSONArray("genres"))
        val productionCompanies = parseProductionCompanies(obj.optJSONArray("production_companies"))
        val creditsObj = obj.optJSONObject("credits")
        val cast = parseCast(creditsObj?.optJSONArray("cast"))
        val crew = parseCrew(creditsObj?.optJSONArray("crew"))

        // Keep similar and recommendations STRICTLY separate
        val similarSeries = obj.optJSONObject("similar")?.optJSONArray("results")
            ?.let { parseSummaryArray(it, TmdbMediaType.TV) }.orEmpty()
        val recommendedSeries = obj.optJSONObject("recommendations")?.optJSONArray("results")
            ?.let { parseSummaryArray(it, TmdbMediaType.TV) }.orEmpty()

        val seasonsArr = obj.optJSONArray("seasons") ?: JSONArray()
        val seasons = buildList {
            for (i in 0 until seasonsArr.length()) {
                val s = seasonsArr.optJSONObject(i) ?: continue
                val sid = s.optInt("id", -1)
                val sNum = s.optInt("season_number", -1)
                if (sNum < 0) continue
                add(
                    TmdbSeasonSummary(
                        id = if (sid > 0) sid else sNum,
                        seasonNumber = sNum,
                        name = s.optCleanString("name") ?: "Season $sNum",
                        overview = s.optCleanString("overview").orEmpty(),
                        posterPath = s.optCleanString("poster_path"),
                        airDate = s.optCleanString("air_date"),
                        episodeCount = s.optInt("episode_count", 0).coerceAtLeast(0)
                    )
                )
            }
        }.sortedWith(compareBy<TmdbSeasonSummary> { it.seasonNumber == 0 }.thenBy { it.seasonNumber })

        return TmdbTvDetails(
            id = id,
            title = title,
            originalTitle = originalTitle,
            tagline = obj.optCleanString("tagline").orEmpty(),
            overview = obj.optCleanString("overview").orEmpty(),
            posterPath = obj.optCleanString("poster_path"),
            backdropPath = obj.optCleanString("backdrop_path"),
            firstAirDate = obj.optCleanString("first_air_date"),
            lastAirDate = obj.optCleanString("last_air_date"),
            numberOfSeasons = obj.optInt("number_of_seasons", seasons.count { it.seasonNumber > 0 }).coerceAtLeast(0),
            numberOfEpisodes = obj.optInt("number_of_episodes", 0).coerceAtLeast(0),
            status = obj.optCleanString("status").orEmpty(),
            originalLanguage = obj.optCleanString("original_language").orEmpty(),
            originCountries = obj.optStringList("origin_country"),
            productionCompanies = productionCompanies,
            genres = genres,
            voteAverage = obj.optCleanDouble("vote_average"),
            voteCount = obj.optInt("vote_count", 0).coerceAtLeast(0),
            popularity = obj.optCleanDouble("popularity"),
            seasons = seasons,
            cast = cast,
            crew = crew,
            similarSeries = similarSeries.distinctBy { it.id },
            recommendedSeries = recommendedSeries.distinctBy { it.id },
            watchProviders = parseWatchProviders(obj.optJSONObject("watch/providers"), preferredRegion = "IN"),
            fetchedAtEpochMs = fetchedAtEpochMs
        )
    }

    fun parseSeasonDetails(jsonBody: String): TmdbSeasonDetails? {
        val obj = runCatching { JSONObject(jsonBody) }.getOrNull() ?: return null
        val sNum = obj.optInt("season_number", -1)
        if (sNum < 0) return null
        val episodesArr = obj.optJSONArray("episodes") ?: JSONArray()
        val episodes = buildList {
            for (i in 0 until episodesArr.length()) {
                val ep = episodesArr.optJSONObject(i) ?: continue
                val epNum = ep.optInt("episode_number", -1)
                if (epNum <= 0) continue
                add(
                    TmdbEpisode(
                        id = ep.optInt("id", epNum),
                        seasonNumber = ep.optInt("season_number", sNum),
                        episodeNumber = epNum,
                        name = ep.optCleanString("name") ?: "Episode $epNum",
                        overview = ep.optCleanString("overview").orEmpty(),
                        stillPath = ep.optCleanString("still_path"),
                        airDate = ep.optCleanString("air_date"),
                        runtimeMinutes = ep.optInt("runtime", 0).takeIf { it > 0 },
                        voteAverage = ep.optCleanDouble("vote_average")
                    )
                )
            }
        }.sortedBy { it.episodeNumber }

        return TmdbSeasonDetails(
            id = obj.optInt("id", sNum),
            seasonNumber = sNum,
            name = obj.optCleanString("name") ?: "Season $sNum",
            overview = obj.optCleanString("overview").orEmpty(),
            posterPath = obj.optCleanString("poster_path"),
            airDate = obj.optCleanString("air_date"),
            episodes = episodes
        )
    }

    fun parsePersonDetails(jsonBody: String, fetchedAtEpochMs: Long = System.currentTimeMillis()): TmdbPersonDetails? {
        val obj = runCatching { JSONObject(jsonBody) }.getOrNull() ?: return null
        val id = obj.optInt("id", -1)
        val name = obj.optCleanString("name") ?: return null
        if (id <= 0) return null

        val credits = obj.optJSONObject("combined_credits")
        val castCredits = parsePersonCredits(credits?.optJSONArray("cast"), isCrew = false)
            .sortedByDescending { it.popularity }
        val crewCredits = parsePersonCredits(credits?.optJSONArray("crew"), isCrew = true)
            .sortedByDescending { it.popularity }

        return TmdbPersonDetails(
            id = id,
            name = name,
            profilePath = obj.optCleanString("profile_path"),
            knownForDepartment = obj.optCleanString("known_for_department").orEmpty(),
            biography = obj.optCleanString("biography").orEmpty(),
            birthday = obj.optCleanString("birthday"),
            deathday = obj.optCleanString("deathday"),
            placeOfBirth = obj.optCleanString("place_of_birth").orEmpty(),
            popularity = obj.optCleanDouble("popularity"),
            castCredits = castCredits,
            crewCredits = crewCredits,
            fetchedAtEpochMs = fetchedAtEpochMs
        )
    }

    fun parseCollectionDetails(jsonBody: String, fetchedAtEpochMs: Long = System.currentTimeMillis()): TmdbCollectionDetails? {
        val obj = runCatching { JSONObject(jsonBody) }.getOrNull() ?: return null
        val id = obj.optInt("id", -1)
        val name = obj.optCleanString("name") ?: return null
        if (id <= 0) return null
        val partsArr = obj.optJSONArray("parts") ?: JSONArray()
        val parts = parseSummaryArray(partsArr, TmdbMediaType.MOVIE).distinctBy { it.id }
            .sortedWith(compareBy<TmdbMediaSummary> { it.releaseDate?.ifBlank { null } ?: "9999-99-99" }.thenBy { it.id })

        return TmdbCollectionDetails(
            id = id,
            name = name,
            overview = obj.optCleanString("overview").orEmpty(),
            posterPath = obj.optCleanString("poster_path"),
            backdropPath = obj.optCleanString("backdrop_path"),
            parts = parts,
            hasVerifiedStoryChronology = false,
            storyOrderPartIds = emptyList(),
            fetchedAtEpochMs = fetchedAtEpochMs
        )
    }

    /**
     * Filters movies strictly to verified South Indian original languages (`te`, `ta`, `ml`, `kn`)
     * so dubbed versions of non-South-Indian films are not misclassified.
     */
    fun filterVerifiedSouthIndianMovies(
        movies: List<TmdbMediaSummary>,
        language: SouthIndianLanguage = SouthIndianLanguage.ALL
    ): List<TmdbMediaSummary> {
        val targetLangs = if (language.code != null) setOf(language.code) else SouthIndianLanguage.supportedCodes
        return movies.filter { movie ->
            movie.mediaType == TmdbMediaType.MOVIE &&
                movie.originalLanguage.lowercase() in targetLangs
        }.distinctBy { it.id }
    }

    private fun parseSummaryArray(arr: JSONArray, defaultType: TmdbMediaType): List<TmdbMediaSummary> =
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                parseMediaSummaryObject(item, defaultType)?.let(this::add)
            }
        }

    private fun parseGenresArray(arr: JSONArray?): List<TmdbGenre> {
        if (arr == null) return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val g = arr.optJSONObject(i) ?: continue
                val id = g.optInt("id", -1)
                val name = g.optCleanString("name") ?: continue
                if (id > 0) add(TmdbGenre(id, name))
            }
        }
    }

    private fun parseProductionCompanies(arr: JSONArray?): List<TmdbProductionCompany> {
        if (arr == null) return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                val id = c.optInt("id", -1)
                val name = c.optCleanString("name") ?: continue
                if (id > 0) {
                    add(
                        TmdbProductionCompany(
                            id = id,
                            name = name,
                            logoPath = c.optCleanString("logo_path"),
                            originCountry = c.optCleanString("origin_country").orEmpty()
                        )
                    )
                }
            }
        }
    }

    private fun parseProductionCountryCodes(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                val code = c.optCleanString("iso_3166_1") ?: c.optCleanString("name") ?: continue
                add(code)
            }
        }
    }

    private fun parseCast(arr: JSONArray?): List<TmdbCastMember> {
        if (arr == null) return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                val id = c.optInt("id", -1)
                val name = c.optCleanString("name") ?: continue
                if (id > 0) {
                    add(
                        TmdbCastMember(
                            id = id,
                            name = name,
                            character = c.optCleanString("character").orEmpty(),
                            profilePath = c.optCleanString("profile_path"),
                            order = c.optInt("order", Int.MAX_VALUE),
                            knownForDepartment = c.optCleanString("known_for_department").orEmpty()
                        )
                    )
                }
            }
        }.sortedBy { it.order }.distinctBy { it.id }
    }

    private fun parseCrew(arr: JSONArray?): List<TmdbCrewMember> {
        if (arr == null) return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                val id = c.optInt("id", -1)
                val name = c.optCleanString("name") ?: continue
                if (id > 0) {
                    add(
                        TmdbCrewMember(
                            id = id,
                            name = name,
                            job = c.optCleanString("job").orEmpty(),
                            department = c.optCleanString("department").orEmpty(),
                            profilePath = c.optCleanString("profile_path")
                        )
                    )
                }
            }
        }.distinctBy { Triple(it.id, it.job, it.department) }
    }

    private fun parsePersonCredits(arr: JSONArray?, isCrew: Boolean): List<TmdbPersonCredit> {
        if (arr == null) return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val type = TmdbMediaType.fromWire(item.optCleanString("media_type"))
                    ?: if (item.has("first_air_date") || item.has("name")) TmdbMediaType.TV else TmdbMediaType.MOVIE
                if (type == TmdbMediaType.PERSON) continue
                val id = item.optInt("id", -1)
                if (id <= 0) continue
                val title = (if (type == TmdbMediaType.MOVIE) item.optCleanString("title") else item.optCleanString("name"))
                    ?: item.optCleanString("original_title") ?: item.optCleanString("original_name") ?: continue
                val originalTitle = (if (type == TmdbMediaType.MOVIE) item.optCleanString("original_title") else item.optCleanString("original_name"))
                    ?: title
                val date = if (type == TmdbMediaType.MOVIE) item.optCleanString("release_date") else item.optCleanString("first_air_date")
                val role = if (isCrew) item.optCleanString("job").orEmpty() else item.optCleanString("character").orEmpty()
                add(
                    TmdbPersonCredit(
                        id = id,
                        mediaType = type,
                        title = title,
                        originalTitle = originalTitle,
                        posterPath = item.optCleanString("poster_path"),
                        releaseDate = date,
                        roleLabel = role,
                        voteAverage = item.optCleanDouble("vote_average"),
                        voteCount = item.optInt("vote_count", 0).coerceAtLeast(0),
                        popularity = item.optCleanDouble("popularity")
                    )
                )
            }
        }.distinctBy { it.uniqueKey }
    }

    private fun parseWatchProviders(
        watchProvidersObj: JSONObject?,
        preferredRegion: String
    ): TmdbWatchProvidersSummary? {
        val results = watchProvidersObj?.optJSONObject("results") ?: return null
        val chosenRegion = when {
            results.has(preferredRegion) -> preferredRegion
            results.has("US") -> "US"
            else -> results.keys().asSequence().firstOrNull() ?: return null
        }
        val regionObj = results.optJSONObject(chosenRegion) ?: return null
        val providers = ArrayList<TmdbWatchProvider>()

        fun appendCategory(key: String, category: TmdbWatchProviderCategory) {
            val arr = regionObj.optJSONArray(key) ?: return
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                val pid = p.optInt("provider_id", -1)
                val name = p.optCleanString("provider_name") ?: continue
                if (pid > 0) {
                    providers.add(
                        TmdbWatchProvider(
                            providerId = pid,
                            providerName = name,
                            logoPath = p.optCleanString("logo_path"),
                            category = category
                        )
                    )
                }
            }
        }

        appendCategory("flatrate", TmdbWatchProviderCategory.FLATRATE)
        appendCategory("free", TmdbWatchProviderCategory.FREE)
        appendCategory("ads", TmdbWatchProviderCategory.ADS)
        appendCategory("rent", TmdbWatchProviderCategory.RENT)
        appendCategory("buy", TmdbWatchProviderCategory.BUY)

        if (providers.isEmpty()) return null
        val rawLink = regionObj.optCleanString("link")?.takeIf { it.startsWith("https://") }
        return TmdbWatchProvidersSummary(
            region = chosenRegion,
            link = rawLink,
            providers = providers.distinctBy { it.providerId to it.category }
        )
    }

    private fun extractReleaseDateByType(
        releaseDatesObj: JSONObject?,
        targetType: Int,
        preferredRegion: String
    ): String? {
        val results = releaseDatesObj?.optJSONArray("results") ?: return null
        var fallbackDate: LocalDate? = null
        for (i in 0 until results.length()) {
            val countryObj = results.optJSONObject(i) ?: continue
            val code = countryObj.optCleanString("iso_3166_1")?.uppercase().orEmpty()
            val entries = countryObj.optJSONArray("release_dates") ?: continue
            for (j in 0 until entries.length()) {
                val entry = entries.optJSONObject(j) ?: continue
                if (entry.optInt("type", -1) != targetType) continue
                val rawDate = entry.optCleanString("release_date")?.take(10) ?: continue
                val parsed = runCatching { LocalDate.parse(rawDate) }.getOrNull() ?: continue
                if (code == preferredRegion) {
                    return parsed.toString()
                }
                if (fallbackDate == null || parsed.isBefore(fallbackDate)) {
                    fallbackDate = parsed
                }
            }
        }
        return fallbackDate?.toString()
    }

    private fun extractTheatricalDate(releaseDatesObj: JSONObject?, preferredRegion: String): String? =
        extractReleaseDateByType(releaseDatesObj, TmdbReleaseType.THEATRICAL, preferredRegion)
            ?: extractReleaseDateByType(releaseDatesObj, TmdbReleaseType.THEATRICAL_LIMITED, preferredRegion)
}
