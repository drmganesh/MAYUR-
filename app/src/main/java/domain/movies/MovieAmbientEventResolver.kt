package domain.movies

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * Pure, deterministic Indian theatrical release lifecycle & priority resolver.
 *
 * Strict invariants:
 * 1. All date comparisons run strictly in [INDIA_MOVIE_TIME_ZONE] (`Asia/Kolkata`).
 * 2. Effects activate ONLY on the exact Indian theatrical release date (`effectiveReleaseDate == todayIst`).
 * 3. Upcoming releases (`> todayIst`) NEVER activate early.
 * 4. Past releases (`< todayIst`) are immediately marked [MovieEventLifecycle.EXPIRED] and removed at midnight IST.
 * 5. Unmapped movies (no exact TMDB movie ID profile match) NEVER get a generic movie effect.
 * 6. Multiple mapped releases on the same date never stack simultaneously — deterministic priority order
 *    (or explicit user override for that day) selects exactly one profile.
 */
object MovieAmbientEventResolver {

    fun currentIndiaDate(nowInstant: Instant = Instant.now()): LocalDate =
        nowInstant.atZone(INDIA_MOVIE_TIME_ZONE).toLocalDate()

    fun parseIsoLocalDate(raw: String?): LocalDate? {
        val clean = raw?.trim().orEmpty()
        if (clean.length < 10) return null
        return runCatching { LocalDate.parse(clean.substring(0, 10)) }.getOrNull()
    }

    /**
     * Calculates exact milliseconds until the next 00:00:00 in `Asia/Kolkata`, plus a tiny safety buffer,
     * so an app left open overnight automatically expires release-day effects at midnight IST.
     */
    fun millisUntilNextIndiaMidnight(nowInstant: Instant = Instant.now()): Long {
        val istNow: ZonedDateTime = nowInstant.atZone(INDIA_MOVIE_TIME_ZONE)
        val nextMidnight: ZonedDateTime = istNow.toLocalDate()
            .plusDays(1)
            .atStartOfDay(INDIA_MOVIE_TIME_ZONE)
        return Duration.between(istNow, nextMidnight).toMillis().coerceAtLeast(1_000L)
    }

    fun computeLifecycle(releaseDate: LocalDate?, todayIst: LocalDate): MovieEventLifecycle? {
        if (releaseDate == null) return null
        return when {
            releaseDate.isAfter(todayIst) -> MovieEventLifecycle.UPCOMING
            releaseDate.isEqual(todayIst) -> MovieEventLifecycle.RELEASE_DAY_ACTIVE
            else -> MovieEventLifecycle.EXPIRED
        }
    }

    fun resolve(
        cachedMovies: List<CachedIndiaMovie>,
        overrides: Map<Int, MovieDateOverride>,
        customProfiles: Map<Int, MovieAmbientProfile> = emptyMap(),
        todayIst: LocalDate = currentIndiaDate(),
        isEnabled: Boolean,
        selectedActiveMovieId: Int?,
        isUsingOfflineCache: Boolean = false
    ): ActiveMovieAmbientResolution {
        val resolvedList = cachedMovies.map { movie ->
            val override = overrides[movie.tmdbMovieId]
            val overrideDate = parseIsoLocalDate(override?.correctedIndiaDateIso)
            val apiDate = if (movie.isVerifiedIndiaTheatrical) {
                parseIsoLocalDate(movie.indiaTheatricalDateIso)
            } else {
                null
            }
            val effectiveDate = overrideDate ?: apiDate
            val isManual = overrideDate != null
            val lifecycle = computeLifecycle(effectiveDate, todayIst)
            val daysUntil = effectiveDate?.let { ChronoUnit.DAYS.between(todayIst, it) }
            val matchedProfile = MovieAmbientProfileCatalog
                .findExactProfile(movie.tmdbMovieId, customProfiles)
                ?.copy(
                    movieTitle = movie.title.ifBlank {
                        MovieAmbientProfileCatalog.findExactProfile(movie.tmdbMovieId, customProfiles)?.movieTitle ?: ""
                    },
                    indiaTheatricalReleaseDateIso = effectiveDate?.toString()
                )

            ResolvedIndiaMovieEvent(
                movie = movie,
                effectiveReleaseDate = effectiveDate,
                isManualDateOverride = isManual,
                manualOverrideNote = override?.note?.takeIf { it.isNotBlank() },
                lifecycle = lifecycle,
                profile = matchedProfile,
                daysUntilRelease = daysUntil
            )
        }

        val activeMappedCandidates = resolvedList
            .filter { it.isEligibleForActivationToday }
            .sortedWith(
                compareByDescending<ResolvedIndiaMovieEvent> { it.profile?.priority ?: Int.MIN_VALUE }
                    .thenByDescending { it.movie.popularity }
                    .thenBy { it.movie.tmdbMovieId }
            )

        val manuallyChosen = if (selectedActiveMovieId != null) {
            activeMappedCandidates.firstOrNull { it.movie.tmdbMovieId == selectedActiveMovieId }
        } else {
            null
        }

        val winningEvent = if (isEnabled) {
            manuallyChosen ?: activeMappedCandidates.firstOrNull()
        } else {
            null
        }

        val upcomingVerified = resolvedList
            .filter {
                it.lifecycle == MovieEventLifecycle.UPCOMING &&
                    (it.movie.isVerifiedIndiaTheatrical || it.isManualDateOverride)
            }
            .sortedWith(
                compareBy<ResolvedIndiaMovieEvent> { it.effectiveReleaseDate }
                    .thenByDescending { it.profile?.priority ?: -1 }
                    .thenByDescending { it.movie.popularity }
            )

        val nextScheduledMapped = upcomingVerified.firstOrNull { it.hasMappedProfile }

        val sortedAll = resolvedList.sortedWith(
            compareBy<ResolvedIndiaMovieEvent>(
                {
                    when (it.lifecycle) {
                        MovieEventLifecycle.RELEASE_DAY_ACTIVE -> 0
                        MovieEventLifecycle.UPCOMING -> 1
                        MovieEventLifecycle.EXPIRED -> 2
                        null -> 3
                    }
                },
                { it.effectiveReleaseDate ?: LocalDate.MAX }
            ).thenByDescending { it.profile?.priority ?: -1 }
                .thenByDescending { it.movie.popularity }
        )

        return ActiveMovieAmbientResolution(
            referenceDateIst = todayIst,
            isEnabled = isEnabled,
            activeEvent = winningEvent,
            activeMappedReleasesToday = activeMappedCandidates,
            nextScheduledMappedRelease = nextScheduledMapped,
            upcomingIndiaReleases = upcomingVerified,
            allResolvedMovies = sortedAll,
            isSelectedManually = winningEvent != null && manuallyChosen != null,
            isUsingOfflineCache = isUsingOfflineCache
        )
    }
}
