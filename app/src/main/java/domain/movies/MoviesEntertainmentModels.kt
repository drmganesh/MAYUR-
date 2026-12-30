package domain.movies

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * Official TMDB CDN image sizes for movies, TV series, episodes, and people.
 * Documentation: https://developer.themoviedb.org/docs/image-basics
 */
enum class TmdbImageSize(val pathSegment: String) {
    POSTER_W342("w342"),
    POSTER_W500("w500"),
    POSTER_W780("w780"),
    BACKDROP_W780("w780"),
    BACKDROP_W1280("w1280"),
    PROFILE_W185("w185"),
    PROFILE_H632("h632"),
    STILL_W300("w300"),
    STILL_W500("w500"),
    LOGO_W185("w185")
}

/**
 * Strict HTTPS URL builder for TMDB image assets.
 * Rejects blank paths, `"null"`, path traversal (`..`), whitespace, or non-TMDB schemes.
 */
object TmdbImageUrls {
    const val SECURE_BASE = "https://image.tmdb.org/t/p/"

    fun build(path: String?, size: TmdbImageSize): String? {
        val clean = path?.trim().orEmpty()
        if (clean.isEmpty() || clean.equals("null", ignoreCase = true)) return null
        if (clean.contains("..") || clean.any { it.isWhitespace() } || clean.contains("://")) return null
        val segment = clean.trimStart('/')
        if (segment.isEmpty() || segment.contains('/') || segment.contains('?') || segment.contains('#')) {
            return null
        }
        return "$SECURE_BASE${size.pathSegment}/$segment"
    }

    fun poster(path: String?, large: Boolean = false): String? =
        build(path, if (large) TmdbImageSize.POSTER_W500 else TmdbImageSize.POSTER_W342)

    fun backdrop(path: String?, highRes: Boolean = true): String? =
        build(path, if (highRes) TmdbImageSize.BACKDROP_W1280 else TmdbImageSize.BACKDROP_W780)

    fun profile(path: String?, highRes: Boolean = false): String? =
        build(path, if (highRes) TmdbImageSize.PROFILE_H632 else TmdbImageSize.PROFILE_W185)

    fun still(path: String?): String? = build(path, TmdbImageSize.STILL_W300)

    fun logo(path: String?): String? = build(path, TmdbImageSize.LOGO_W185)
}

enum class TmdbMediaType(val wireValue: String, val label: String) {
    MOVIE("movie", "Movie"),
    TV("tv", "TV Series"),
    PERSON("person", "Person");

    companion object {
        fun fromWire(raw: String?): TmdbMediaType? = when (raw?.trim()?.lowercase(Locale.ROOT)) {
            "movie" -> MOVIE
            "tv" -> TV
            "person" -> PERSON
            else -> null
        }
    }
}

enum class SouthIndianLanguage(val code: String?, val label: String) {
    ALL(null, "All"),
    TELUGU("te", "Telugu"),
    TAMIL("ta", "Tamil"),
    MALAYALAM("ml", "Malayalam"),
    KANNADA("kn", "Kannada");

    companion object {
        val supportedCodes: Set<String> = setOf("te", "ta", "ml", "kn")
        val discoveryParam: String = "te|ta|ml|kn"
    }
}

enum class CollectionOrderMode(val label: String) {
    RELEASE_ORDER("Release Order"),
    CHRONOLOGICAL_STORY("Story Order")
}

enum class MoviesSearchCategory(val label: String) {
    MULTI("All"),
    MOVIES("Movies"),
    TV("TV Series"),
    PEOPLE("People")
}

enum class MoviesSortOption(
    val label: String,
    val movieDiscoverSort: String,
    val tvDiscoverSort: String,
    val clientSortOnly: Boolean = false
) {
    POPULARITY_DESC("Popularity ↓", "popularity.desc", "popularity.desc"),
    POPULARITY_ASC("Popularity ↑", "popularity.asc", "popularity.asc"),
    RATING_DESC("Rating ↓", "vote_average.desc", "vote_average.desc"),
    RATING_ASC("Rating ↑", "vote_average.asc", "vote_average.asc"),
    RELEASE_DATE_DESC("Release Date ↓", "primary_release_date.desc", "first_air_date.desc"),
    RELEASE_DATE_ASC("Release Date ↑", "primary_release_date.asc", "first_air_date.asc"),
    TITLE_ASC("Title A–Z", "title.asc", "popularity.desc", clientSortOnly = true),
    TITLE_DESC("Title Z–A", "title.desc", "popularity.desc", clientSortOnly = true)
}

enum class MoviesReleaseStatusFilter(val label: String, val movieReleaseTypeParam: String?, val tvStatusParam: String?) {
    ANY("Any Status", null, null),
    UPCOMING("Upcoming", "2|3", "2|3"),
    RELEASED("Released / Returning", "3|4|5", "0"),
    ENDED("Ended (TV)", null, "3")
}

data class MoviesSearchFilter(
    val category: MoviesSearchCategory = MoviesSearchCategory.MULTI,
    val query: String = "",
    val genreId: Int? = null,
    val year: Int? = null,
    val minRating: Float? = null,
    val originalLanguage: String? = null,
    val originCountry: String? = null,
    val releaseStatus: MoviesReleaseStatusFilter = MoviesReleaseStatusFilter.ANY,
    val sortOption: MoviesSortOption = MoviesSortOption.POPULARITY_DESC
) {
    val hasActiveFilters: Boolean
        get() = genreId != null ||
            year != null ||
            (minRating != null && minRating > 0f) ||
            !originalLanguage.isNullOrBlank() ||
            !originCountry.isNullOrBlank() ||
            releaseStatus != MoviesReleaseStatusFilter.ANY ||
            sortOption != MoviesSortOption.POPULARITY_DESC

    fun clearFiltersKeepingCategoryAndQuery(): MoviesSearchFilter = copy(
        genreId = null,
        year = null,
        minRating = null,
        originalLanguage = null,
        originCountry = null,
        releaseStatus = MoviesReleaseStatusFilter.ANY,
        sortOption = MoviesSortOption.POPULARITY_DESC
    )
}

data class TmdbGenre(
    val id: Int,
    val name: String
)

data class TmdbProductionCompany(
    val id: Int,
    val name: String,
    val logoPath: String? = null,
    val originCountry: String = ""
)

enum class TmdbWatchProviderCategory(val label: String) {
    FLATRATE("Stream"),
    FREE("Free"),
    ADS("Free w/ Ads"),
    RENT("Rent"),
    BUY("Buy")
}

data class TmdbWatchProvider(
    val providerId: Int,
    val providerName: String,
    val logoPath: String? = null,
    val category: TmdbWatchProviderCategory
)

data class TmdbWatchProvidersSummary(
    val region: String,
    val link: String? = null,
    val providers: List<TmdbWatchProvider> = emptyList()
)

data class TmdbMediaSummary(
    val id: Int,
    val mediaType: TmdbMediaType,
    val title: String,
    val originalTitle: String = "",
    val overview: String = "",
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val releaseDate: String? = null,
    val voteAverage: Double = 0.0,
    val voteCount: Int = 0,
    val popularity: Double = 0.0,
    val genreIds: List<Int> = emptyList(),
    val originalLanguage: String = "",
    val originCountries: List<String> = emptyList(),
    val adult: Boolean = false,
    val verifiedDigitalDateIso: String? = null
) {
    val displayYear: String
        get() = releaseDate?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()

    val uniqueKey: String
        get() = "${mediaType.wireValue}:$id"
}

data class TmdbCastMember(
    val id: Int,
    val name: String,
    val character: String = "",
    val profilePath: String? = null,
    val order: Int = Int.MAX_VALUE,
    val knownForDepartment: String = ""
)

data class TmdbCrewMember(
    val id: Int,
    val name: String,
    val job: String = "",
    val department: String = "",
    val profilePath: String? = null
)

data class TmdbCollectionSummary(
    val id: Int,
    val name: String,
    val posterPath: String? = null,
    val backdropPath: String? = null
)

data class TmdbMovieDetails(
    val id: Int,
    val title: String,
    val originalTitle: String,
    val tagline: String = "",
    val overview: String = "",
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val releaseDate: String? = null,
    val theatricalReleaseDateIso: String? = null,
    val digitalReleaseDateIso: String? = null,
    val runtimeMinutes: Int? = null,
    val status: String = "",
    val originalLanguage: String = "",
    val productionCountries: List<String> = emptyList(),
    val productionCompanies: List<TmdbProductionCompany> = emptyList(),
    val genres: List<TmdbGenre> = emptyList(),
    val voteAverage: Double = 0.0,
    val voteCount: Int = 0,
    val popularity: Double = 0.0,
    val budgetUsd: Long = 0L,
    val revenueUsd: Long = 0L,
    val belongsToCollection: TmdbCollectionSummary? = null,
    val cast: List<TmdbCastMember> = emptyList(),
    val crew: List<TmdbCrewMember> = emptyList(),
    val similarMovies: List<TmdbMediaSummary> = emptyList(),
    val recommendedMovies: List<TmdbMediaSummary> = emptyList(),
    val watchProviders: TmdbWatchProvidersSummary? = null,
    val fetchedAtEpochMs: Long = System.currentTimeMillis()
) {
    val directors: List<TmdbCrewMember>
        get() = crew.filter { it.job.equals("Director", ignoreCase = true) }

    val writers: List<TmdbCrewMember>
        get() = crew.filter {
            val j = it.job.lowercase(Locale.ROOT)
            j in setOf("writer", "screenplay", "story", "co-writer", "adaptation", "dialogue")
        }.distinctBy { it.id to it.job }

    val producers: List<TmdbCrewMember>
        get() = crew.filter {
            val j = it.job.lowercase(Locale.ROOT)
            j in setOf("producer", "executive producer", "co-producer")
        }.distinctBy { it.id to it.job }

    val cinematographers: List<TmdbCrewMember>
        get() = crew.filter {
            val j = it.job.lowercase(Locale.ROOT)
            j.contains("director of photography") || j.contains("cinematograph")
        }.distinctBy { it.id to it.job }

    val otherNotableCrew: List<TmdbCrewMember>
        get() {
            val excluded = (directors + writers + producers + cinematographers).map { it.id to it.job }.toSet()
            return crew.filterNot { (it.id to it.job) in excluded }.distinctBy { it.id to it.job }.take(20)
        }
}

data class TmdbSeasonSummary(
    val id: Int,
    val seasonNumber: Int,
    val name: String,
    val overview: String = "",
    val posterPath: String? = null,
    val airDate: String? = null,
    val episodeCount: Int = 0
)

data class TmdbEpisode(
    val id: Int,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val name: String,
    val overview: String = "",
    val stillPath: String? = null,
    val airDate: String? = null,
    val runtimeMinutes: Int? = null,
    val voteAverage: Double = 0.0
)

data class TmdbSeasonDetails(
    val id: Int,
    val seasonNumber: Int,
    val name: String,
    val overview: String = "",
    val posterPath: String? = null,
    val airDate: String? = null,
    val episodes: List<TmdbEpisode> = emptyList()
)

data class TmdbTvDetails(
    val id: Int,
    val title: String,
    val originalTitle: String,
    val tagline: String = "",
    val overview: String = "",
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val firstAirDate: String? = null,
    val lastAirDate: String? = null,
    val numberOfSeasons: Int = 0,
    val numberOfEpisodes: Int = 0,
    val status: String = "",
    val originalLanguage: String = "",
    val originCountries: List<String> = emptyList(),
    val productionCompanies: List<TmdbProductionCompany> = emptyList(),
    val genres: List<TmdbGenre> = emptyList(),
    val voteAverage: Double = 0.0,
    val voteCount: Int = 0,
    val popularity: Double = 0.0,
    val seasons: List<TmdbSeasonSummary> = emptyList(),
    val cast: List<TmdbCastMember> = emptyList(),
    val crew: List<TmdbCrewMember> = emptyList(),
    val similarSeries: List<TmdbMediaSummary> = emptyList(),
    val recommendedSeries: List<TmdbMediaSummary> = emptyList(),
    val watchProviders: TmdbWatchProvidersSummary? = null,
    val fetchedAtEpochMs: Long = System.currentTimeMillis()
)

data class TmdbPersonSummary(
    val id: Int,
    val name: String,
    val profilePath: String? = null,
    val knownForDepartment: String = "",
    val popularity: Double = 0.0,
    val knownForTitles: List<String> = emptyList()
)

data class TmdbPersonCredit(
    val id: Int,
    val mediaType: TmdbMediaType,
    val title: String,
    val originalTitle: String = "",
    val posterPath: String? = null,
    val releaseDate: String? = null,
    val roleLabel: String = "",
    val voteAverage: Double = 0.0,
    val voteCount: Int = 0,
    val popularity: Double = 0.0
) {
    val uniqueKey: String
        get() = "${mediaType.wireValue}:$id:$roleLabel"
}

data class TmdbPersonDetails(
    val id: Int,
    val name: String,
    val profilePath: String? = null,
    val knownForDepartment: String = "",
    val biography: String = "",
    val birthday: String? = null,
    val deathday: String? = null,
    val placeOfBirth: String = "",
    val popularity: Double = 0.0,
    val castCredits: List<TmdbPersonCredit> = emptyList(),
    val crewCredits: List<TmdbPersonCredit> = emptyList(),
    val fetchedAtEpochMs: Long = System.currentTimeMillis()
)

data class TmdbCollectionDetails(
    val id: Int,
    val name: String,
    val overview: String = "",
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val parts: List<TmdbMediaSummary> = emptyList(),
    /** True ONLY when an explicitly verified story chronology exists (never fabricated). */
    val hasVerifiedStoryChronology: Boolean = false,
    val storyOrderPartIds: List<Int> = emptyList(),
    val fetchedAtEpochMs: Long = System.currentTimeMillis()
) {
    fun orderedParts(mode: CollectionOrderMode): List<TmdbMediaSummary> {
        val deduped = parts.distinctBy { it.id }
        if (mode == CollectionOrderMode.CHRONOLOGICAL_STORY && hasVerifiedStoryChronology && storyOrderPartIds.isNotEmpty()) {
            val rank = storyOrderPartIds.withIndex().associate { it.value to it.index }
            return deduped.sortedWith(compareBy<TmdbMediaSummary> { rank[it.id] ?: Int.MAX_VALUE }.thenBy { it.releaseDate ?: "9999-99-99" })
        }
        return deduped.sortedWith(compareBy<TmdbMediaSummary> { it.releaseDate?.ifBlank { null } ?: "9999-99-99" }.thenBy { it.id })
    }
}

data class TmdbPagedResult<T>(
    val page: Int,
    val totalPages: Int,
    val totalResults: Int,
    val items: List<T>
) {
    val hasMore: Boolean get() = page < totalPages
}

data class RecentlyViewedItem(
    val id: Int,
    val mediaType: TmdbMediaType,
    val title: String,
    val subtitle: String = "",
    val imagePath: String? = null,
    val viewedAtEpochMs: Long = System.currentTimeMillis()
) {
    val uniqueKey: String get() = "${mediaType.wireValue}:$id"
}

data class MoviesHomeFeed(
    val heroItems: List<TmdbMediaSummary> = emptyList(),
    val upcomingTheatricalMovies: List<TmdbMediaSummary> = emptyList(),
    val upcomingOttMovies: List<TmdbMediaSummary> = emptyList(),
    val ottDataNote: String = "TMDB provides digital release type (4) listings where submitted, not guaranteed OTT premiere dates.",
    val upcomingTvSeries: List<TmdbMediaSummary> = emptyList(),
    val trendingMovies: List<TmdbMediaSummary> = emptyList(),
    val popularMovies: List<TmdbMediaSummary> = emptyList(),
    val topRatedMovies: List<TmdbMediaSummary> = emptyList(),
    val southIndianMovies: List<TmdbMediaSummary> = emptyList(),
    val popularTvSeries: List<TmdbMediaSummary> = emptyList(),
    val airingTodayTv: List<TmdbMediaSummary> = emptyList(),
    val currentlyAiringTv: List<TmdbMediaSummary> = emptyList(),
    val popularActors: List<TmdbPersonSummary> = emptyList(),
    val featuredCollections: List<TmdbCollectionSummary> = emptyList(),
    val movieGenres: Map<Int, String> = emptyMap(),
    val tvGenres: Map<Int, String> = emptyMap(),
    val fetchedAtEpochMs: Long = 0L,
    val isFromCache: Boolean = false
) {
    val hasAnyContent: Boolean
        get() = heroItems.isNotEmpty() ||
            upcomingTheatricalMovies.isNotEmpty() ||
            trendingMovies.isNotEmpty() ||
            popularMovies.isNotEmpty() ||
            topRatedMovies.isNotEmpty() ||
            southIndianMovies.isNotEmpty() ||
            popularTvSeries.isNotEmpty() ||
            popularActors.isNotEmpty()
}

object WatchedEpisodeKeys {
    fun build(tvId: Int, seasonNumber: Int, episodeNumber: Int): String =
        "$tvId:$seasonNumber:$episodeNumber"

    fun countWatchedInSeason(watchedKeys: Set<String>, tvId: Int, seasonNumber: Int): Int {
        val prefix = "$tvId:$seasonNumber:"
        return watchedKeys.count { it.startsWith(prefix) }
    }

    fun countWatchedInSeries(watchedKeys: Set<String>, tvId: Int): Int {
        val prefix = "$tvId:"
        return watchedKeys.count { it.startsWith(prefix) }
    }
}

object TmdbDisplayFormatters {
    private val displayDateFormatter: DateTimeFormatter =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault())

    fun formatDate(isoDate: String?): String {
        val clean = isoDate?.trim()?.take(10).orEmpty()
        if (clean.length != 10) return clean
        return runCatching { LocalDate.parse(clean).format(displayDateFormatter) }.getOrDefault(clean)
    }

    fun formatRuntime(minutes: Int?): String {
        if (minutes == null || minutes <= 0) return ""
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h > 0 && m > 0 -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            else -> "${m}m"
        }
    }

    fun formatRating(voteAverage: Double): String {
        if (voteAverage <= 0.0 || voteAverage.isNaN()) return "NR"
        return String.format(Locale.US, "%.1f", voteAverage)
    }

    fun formatCurrencyUsd(amount: Long): String {
        if (amount <= 0L) return ""
        return when {
            amount >= 1_000_000_000L -> String.format(Locale.US, "$%.2fB", amount / 1_000_000_000.0)
            amount >= 1_000_000L -> String.format(Locale.US, "$%.1fM", amount / 1_000_000.0)
            amount >= 1_000L -> String.format(Locale.US, "$%,d", amount)
            else -> "$$amount"
        }
    }

    fun languageDisplayName(isoCode: String?): String {
        val clean = isoCode?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (clean.isEmpty()) return ""
        return runCatching {
            Locale.forLanguageTag(clean).getDisplayLanguage(Locale.ENGLISH)
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ENGLISH) else it.toString() }
        }.getOrDefault(clean.uppercase(Locale.ROOT))
    }

    fun countryDisplayName(isoCode: String?): String {
        val clean = isoCode?.trim()?.uppercase(Locale.ROOT).orEmpty()
        if (clean.length != 2) return clean
        return runCatching {
            Locale("", clean).getDisplayCountry(Locale.ENGLISH).ifBlank { clean }
        }.getOrDefault(clean)
    }
}
