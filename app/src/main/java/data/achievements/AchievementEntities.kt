package data.achievements

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Persists progress and unlock state for each achievement in [domain.achievements.AchievementCatalog].
 */
@Entity(
    tableName = "achievement_progress",
    indices = [
        Index(value = ["isUnlocked", "unlockedAtMs"])
    ]
)
data class AchievementProgressEntity(
    @PrimaryKey
    val achievementId: String,
    val currentValue: Long = 0L,
    val targetValue: Long = 1L,
    val isUnlocked: Boolean = false,
    val unlockedAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
)

/**
 * Persists every unlocked 3D virtual pet cosmetic item and when/how it was earned.
 */
@Entity(
    tableName = "unlocked_cosmetics",
    indices = [
        Index(value = ["unlockedAtMs"])
    ]
)
data class UnlockedCosmeticEntity(
    @PrimaryKey
    val cosmeticId: String,
    val unlockedAtMs: Long = 0L,
    val unlockedByAchievementId: String? = null
)

/**
 * Single-row persistent activity aggregate backing achievements and streaks.
 * Stored independently from `listening_events` so achievements and streaks remain
 * durable even if the user clears listening history or restarts the app.
 */
@Entity(tableName = "achievement_activity_stats")
data class AchievementActivityStatsEntity(
    @PrimaryKey
    val id: Int = 1,
    val qualifiedTracksPlayed: Long = 0L,
    val totalListeningMs: Long = 0L,
    val nightListeningSessions: Long = 0L,
    val earlyBirdSessions: Long = 0L,
    /** Bit 0 = Saturday, Bit 1 = Sunday. Value 3 means both weekend days listened. */
    val weekendDaysMask: Int = 0,
    val petInteractionsCount: Long = 0L,
    val petDanceSessionsCount: Long = 0L,
    val currentStreakDays: Int = 0,
    val longestStreakDays: Int = 0,
    val lastActiveEpochDay: Long = -1L,
    val distinctDaysCount: Int = 0,
    val bestSingleDayListeningMs: Long = 0L,
    val currentDayEpochForDailyMs: Long = -1L,
    val currentDayListeningMs: Long = 0L,
    val playedOffline: Boolean = false,
    val playedOnline: Boolean = false,
    val maxPlaylistsCreated: Int = 0,
    val maxPlaylistTrackEntries: Int = 0,
    val maxSavedLibraryTracks: Int = 0,
    /** Bounded CSV of recently counted playback session tokens to prevent duplicate play/pause counting. */
    val recentCountedPlayTokensCsv: String = "",
    /** Bounded CSV of recently counted pet dance session tokens. */
    val recentCountedDanceTokensCsv: String = "",
    val updatedAtMs: Long = 0L
)

/**
 * Deduplicated set of discovered tracks, artists, genres, albums, regional Indian tracks,
 * and active listening days for exact SQLite-backed achievement progress.
 */
@Entity(
    tableName = "discovered_music_keys",
    primaryKeys = ["keyType", "normalizedKey"],
    indices = [
        Index(value = ["keyType"])
    ]
)
data class DiscoveredMusicKeyEntity(
    val keyType: String,
    val normalizedKey: String,
    val firstSeenAtMs: Long = 0L
) {
    companion object {
        const val TYPE_TRACK = "TRACK"
        const val TYPE_ARTIST = "ARTIST"
        const val TYPE_GENRE = "GENRE"
        const val TYPE_ALBUM = "ALBUM"
        const val TYPE_REGIONAL_TRACK = "REGIONAL_TRACK"
        const val TYPE_ACTIVE_DAY = "ACTIVE_DAY"
    }
}
