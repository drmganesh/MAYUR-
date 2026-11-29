package data.achievements

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AchievementDao {

    @Query("SELECT * FROM achievement_progress")
    fun getAllAchievementProgressFlow(): Flow<List<AchievementProgressEntity>>

    @Query("SELECT * FROM achievement_progress")
    suspend fun getAllAchievementProgressOnce(): List<AchievementProgressEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAchievementProgress(items: List<AchievementProgressEntity>)

    @Query("SELECT * FROM unlocked_cosmetics")
    fun getAllUnlockedCosmeticsFlow(): Flow<List<UnlockedCosmeticEntity>>

    @Query("SELECT * FROM unlocked_cosmetics")
    suspend fun getAllUnlockedCosmeticsOnce(): List<UnlockedCosmeticEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertUnlockedCosmeticsIgnore(items: List<UnlockedCosmeticEntity>)

    @Query("SELECT * FROM achievement_activity_stats WHERE id = 1 LIMIT 1")
    fun getActivityStatsFlow(): Flow<AchievementActivityStatsEntity?>

    @Query("SELECT * FROM achievement_activity_stats WHERE id = 1 LIMIT 1")
    suspend fun getActivityStatsOnce(): AchievementActivityStatsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertActivityStats(stats: AchievementActivityStatsEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDiscoveredKeysIgnore(keys: List<DiscoveredMusicKeyEntity>)

    @Query("SELECT COUNT(*) FROM discovered_music_keys WHERE keyType = :keyType")
    suspend fun countDiscoveredKeys(keyType: String): Int

    @Query("SELECT normalizedKey FROM discovered_music_keys WHERE keyType = :keyType")
    suspend fun getDiscoveredKeys(keyType: String): List<String>
}
