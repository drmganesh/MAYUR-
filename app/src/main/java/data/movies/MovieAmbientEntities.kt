package data.movies

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import domain.movies.CachedIndiaMovie
import domain.movies.MovieAmbientProfile
import domain.movies.MovieAmbientProfileCatalog
import domain.movies.MovieDateOverride

@Entity(
    tableName = "cached_india_movies",
    indices = [
        Index(value = ["indiaTheatricalDateIso"]),
        Index(value = ["isVerifiedIndiaTheatrical"])
    ]
)
data class CachedIndiaMovieEntity(
    @PrimaryKey val tmdbMovieId: Int,
    val title: String,
    val originalTitle: String,
    val indiaTheatricalDateIso: String?,
    val releaseType: Int,
    val isVerifiedIndiaTheatrical: Boolean,
    val genresCsv: String,
    val keywordsCsv: String,
    val posterPath: String?,
    val overview: String,
    val popularity: Double,
    val syncedAtEpochMs: Long,
    val sourceRegion: String = "IN"
) {
    fun toDomain(): CachedIndiaMovie = CachedIndiaMovie(
        tmdbMovieId = tmdbMovieId,
        title = title,
        originalTitle = originalTitle,
        indiaTheatricalDateIso = indiaTheatricalDateIso,
        releaseType = releaseType,
        isVerifiedIndiaTheatrical = isVerifiedIndiaTheatrical,
        genres = genresCsv.split("|").map { it.trim() }.filter { it.isNotEmpty() },
        keywords = keywordsCsv.split("|").map { it.trim() }.filter { it.isNotEmpty() },
        posterPath = posterPath,
        overview = overview,
        popularity = popularity,
        syncedAtEpochMs = syncedAtEpochMs,
        sourceRegion = sourceRegion
    )

    companion object {
        fun fromDomain(movie: CachedIndiaMovie): CachedIndiaMovieEntity = CachedIndiaMovieEntity(
            tmdbMovieId = movie.tmdbMovieId,
            title = movie.title,
            originalTitle = movie.originalTitle,
            indiaTheatricalDateIso = movie.indiaTheatricalDateIso,
            releaseType = movie.releaseType,
            isVerifiedIndiaTheatrical = movie.isVerifiedIndiaTheatrical,
            genresCsv = movie.genres.joinToString("|"),
            keywordsCsv = movie.keywords.joinToString("|"),
            posterPath = movie.posterPath,
            overview = movie.overview,
            popularity = movie.popularity,
            syncedAtEpochMs = movie.syncedAtEpochMs,
            sourceRegion = movie.sourceRegion
        )
    }
}

@Entity(tableName = "movie_date_overrides")
data class MovieDateOverrideEntity(
    @PrimaryKey val tmdbMovieId: Int,
    val correctedIndiaDateIso: String,
    val note: String,
    val updatedAtEpochMs: Long
) {
    fun toDomain(): MovieDateOverride = MovieDateOverride(
        tmdbMovieId = tmdbMovieId,
        correctedIndiaDateIso = correctedIndiaDateIso,
        note = note,
        updatedAtEpochMs = updatedAtEpochMs
    )

    companion object {
        fun fromDomain(override: MovieDateOverride): MovieDateOverrideEntity = MovieDateOverrideEntity(
            tmdbMovieId = override.tmdbMovieId,
            correctedIndiaDateIso = override.correctedIndiaDateIso,
            note = override.note,
            updatedAtEpochMs = override.updatedAtEpochMs
        )
    }
}

@Entity(
    tableName = "custom_movie_ambient_profiles",
    indices = [Index(value = ["priority"])]
)
data class CustomMovieAmbientProfileEntity(
    @PrimaryKey val tmdbMovieId: Int,
    val movieTitle: String,
    val effectProfileId: String,
    val profileJson: String,
    val priority: Int,
    val updatedAtEpochMs: Long
) {
    fun toDomain(): MovieAmbientProfile? = MovieAmbientProfileCatalog.fromJson(profileJson)

    companion object {
        fun fromDomain(profile: MovieAmbientProfile, nowMs: Long = System.currentTimeMillis()): CustomMovieAmbientProfileEntity =
            CustomMovieAmbientProfileEntity(
                tmdbMovieId = profile.tmdbMovieId,
                movieTitle = profile.movieTitle,
                effectProfileId = profile.effectProfileId,
                profileJson = MovieAmbientProfileCatalog.toJson(profile),
                priority = profile.priority,
                updatedAtEpochMs = nowMs
            )
    }
}
