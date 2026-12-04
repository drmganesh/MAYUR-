package domain.movies

/**
 * Official TMDB poster image sizes documented at:
 * https://developer.themoviedb.org/docs/image-basics
 */
enum class TmdbPosterImageSize(val pathSegment: String) {
    W500("w500"),
    W780("w780"),
    ORIGINAL("original")
}

/**
 * Immutable UI state describing the active original movie poster backdrop for the Home header.
 *
 * Strict invariants:
 * - Active ONLY when an India theatrical movie release event is active today (`Asia/Kolkata`).
 * - Always references the movie's authentic original poster from the metadata provider (TMDB).
 * - Never fabricates or substitutes a generic, generated, or unrelated movie poster.
 * - Exposes a deterministic [cacheKey] so Coil caches the original poster locally and avoids
 *   repeated downloads across Home visits or configuration changes.
 */
data class MoviePosterBackdropState(
    val isActive: Boolean,
    val tmdbMovieId: Int?,
    val movieTitle: String?,
    val posterUrl: String?,
    val cacheKey: String?,
    val palette: MovieAmbientPalette?
) {
    val hasValidPoster: Boolean
        get() = isActive && !posterUrl.isNullOrBlank() && tmdbMovieId != null

    companion object {
        val INACTIVE = MoviePosterBackdropState(
            isActive = false,
            tmdbMovieId = null,
            movieTitle = null,
            posterUrl = null,
            cacheKey = null,
            palette = null
        )
    }
}

/**
 * Resolves the authentic original theatrical movie poster backdrop for MAYUR's Home header
 * strictly from the active [ActiveMovieAmbientResolution].
 */
object MoviePosterBackdropResolver {

    const val TMDB_IMAGE_SECURE_BASE_URL = "https://image.tmdb.org/t/p/"

    /**
     * Resolves a TMDB `poster_path` (e.g. `"/xYz123.jpg"`) or direct HTTPS poster URL into the
     * canonical HTTPS URL for the original theatrical movie poster.
     *
     * Returns `null` when [posterPath] is missing, blank, `"null"`, or invalid — never returning
     * a placeholder or unrelated movie poster URL.
     */
    fun resolveOriginalPosterUrl(
        posterPath: String?,
        size: TmdbPosterImageSize = TmdbPosterImageSize.W780
    ): String? {
        val clean = posterPath?.trim().orEmpty()
        if (clean.isEmpty() || clean.equals("null", ignoreCase = true)) return null
        if (clean.contains("..") || clean.any { it.isWhitespace() }) return null

        if (clean.startsWith("https://", ignoreCase = true)) {
            return clean.takeIf { it.length > "https://".length }
        }
        // Reject insecure HTTP or non-URL schemes
        if (clean.contains("://")) return null

        val normalizedSegment = clean.trimStart('/')
        if (normalizedSegment.isEmpty() || normalizedSegment.contains('/')) {
            return null
        }
        return "$TMDB_IMAGE_SECURE_BASE_URL${size.pathSegment}/$normalizedSegment"
    }

    /**
     * Computes a stable local cache key for Coil memory & disk caching tied to the movie ID,
     * poster path, and requested TMDB image size.
     */
    fun buildCacheKey(
        tmdbMovieId: Int,
        posterPath: String,
        size: TmdbPosterImageSize = TmdbPosterImageSize.W780
    ): String {
        val normalized = posterPath.trim().trimStart('/')
        return "mayur_movie_poster_${tmdbMovieId}_${size.pathSegment}_$normalized"
    }

    /**
     * Derives the Home header [MoviePosterBackdropState] strictly from the existing
     * [ActiveMovieAmbientResolution] (which enforces India `Asia/Kolkata` theatrical release-day
     * activation, automatic post-release removal, and same-day active movie selection).
     */
    fun resolveForHome(
        resolution: ActiveMovieAmbientResolution,
        size: TmdbPosterImageSize = TmdbPosterImageSize.W780
    ): MoviePosterBackdropState {
        if (!resolution.isEffectActive) return MoviePosterBackdropState.INACTIVE
        val activeEvent = resolution.activeEvent ?: return MoviePosterBackdropState.INACTIVE
        if (!activeEvent.isEligibleForActivationToday) return MoviePosterBackdropState.INACTIVE

        val rawPosterPath = activeEvent.movie.posterPath
        val resolvedUrl = resolveOriginalPosterUrl(rawPosterPath, size)
            ?: return MoviePosterBackdropState.INACTIVE

        return MoviePosterBackdropState(
            isActive = true,
            tmdbMovieId = activeEvent.movie.tmdbMovieId,
            movieTitle = activeEvent.movie.title.ifBlank { activeEvent.profile?.movieTitle },
            posterUrl = resolvedUrl,
            cacheKey = buildCacheKey(
                tmdbMovieId = activeEvent.movie.tmdbMovieId,
                posterPath = rawPosterPath.orEmpty(),
                size = size
            ),
            palette = activeEvent.profile?.ambientPalette
        )
    }
}
