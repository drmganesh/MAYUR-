package data.movies

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface MovieAmbientDao {

    @Query("SELECT * FROM cached_india_movies ORDER BY indiaTheatricalDateIso ASC, popularity DESC")
    fun observeCachedMovies(): Flow<List<CachedIndiaMovieEntity>>

    @Query("SELECT * FROM cached_india_movies")
    suspend fun getAllCachedMoviesOnce(): List<CachedIndiaMovieEntity>

    @Query("SELECT COUNT(*) FROM cached_india_movies")
    suspend fun getCachedMovieCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMovies(movies: List<CachedIndiaMovieEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMovie(movie: CachedIndiaMovieEntity)

    @Query("DELETE FROM cached_india_movies")
    suspend fun clearCachedMovies()

    @Transaction
    suspend fun replaceCachedMovies(movies: List<CachedIndiaMovieEntity>) {
        clearCachedMovies()
        if (movies.isNotEmpty()) {
            upsertMovies(movies)
        }
    }

    @Query("SELECT * FROM movie_date_overrides ORDER BY updatedAtEpochMs DESC")
    fun observeDateOverrides(): Flow<List<MovieDateOverrideEntity>>

    @Query("SELECT * FROM movie_date_overrides")
    suspend fun getAllDateOverridesOnce(): List<MovieDateOverrideEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDateOverride(override: MovieDateOverrideEntity)

    @Query("DELETE FROM movie_date_overrides WHERE tmdbMovieId = :tmdbMovieId")
    suspend fun deleteDateOverride(tmdbMovieId: Int)

    @Query("DELETE FROM movie_date_overrides")
    suspend fun clearDateOverrides()

    @Query("SELECT * FROM custom_movie_ambient_profiles ORDER BY priority DESC")
    fun observeCustomProfiles(): Flow<List<CustomMovieAmbientProfileEntity>>

    @Query("SELECT * FROM custom_movie_ambient_profiles")
    suspend fun getAllCustomProfilesOnce(): List<CustomMovieAmbientProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomProfile(profile: CustomMovieAmbientProfileEntity)

    @Query("DELETE FROM custom_movie_ambient_profiles WHERE tmdbMovieId = :tmdbMovieId")
    suspend fun deleteCustomProfile(tmdbMovieId: Int)
}
