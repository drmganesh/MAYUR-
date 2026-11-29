package domain.achievements

import androidx.compose.runtime.Immutable

/**
 * Seven structured categories for MAYUR's Achievements & Rewards dashboard.
 */
enum class AchievementCategory(
    val id: String,
    val displayName: String,
    val shortLabel: String
) {
    LISTENING("listening", "Listening", "Listening"),
    DISCOVERY("discovery", "Music Discovery", "Discovery"),
    PLAYLISTS("playlists", "Playlist Collection", "Playlists"),
    EXPLORATION("exploration", "Music Exploration", "Exploration"),
    DAILY("daily", "Daily Listening", "Daily"),
    PET("pet", "MAYUR Pet Interaction", "Mayur Pet"),
    SPECIAL("special", "Special Achievements", "Special")
}

enum class AchievementDifficulty(
    val label: String,
    val accentColorArgb: Long
) {
    BRONZE("Bronze", 0xFFCD8B4F),
    SILVER("Silver", 0xFFC5D2E0),
    GOLD("Gold", 0xFFFFD54F),
    PLATINUM("Platinum", 0xFF00E5C3),
    ROYAL("Royal", 0xFFFFB300)
}

/**
 * Event-driven metric types evaluated from real user activity.
 * Adding new achievements only requires adding a catalog entry referencing one of these metrics.
 */
enum class AchievementMetricType {
    QUALIFIED_TRACKS_PLAYED,
    TOTAL_LISTENING_MINUTES,
    NIGHT_LISTENING_SESSIONS,
    EARLY_BIRD_SESSIONS,
    WEEKEND_BOTH_DAYS,
    DISTINCT_LISTENING_DAYS,
    CURRENT_OR_LONGEST_STREAK_DAYS,
    UNIQUE_TRACKS_DISCOVERED,
    UNIQUE_ARTISTS_DISCOVERED,
    UNIQUE_GENRES_DISCOVERED,
    UNIQUE_ALBUMS_DISCOVERED,
    REGIONAL_INDIAN_TRACKS_DISCOVERED,
    DUAL_MODE_OFFLINE_ONLINE,
    BEST_SINGLE_DAY_MINUTES,
    PLAYLISTS_CREATED,
    PLAYLIST_TRACK_ENTRIES,
    SAVED_LIBRARY_TRACKS,
    PET_INTERACTIONS,
    PET_DANCE_SESSIONS,
    EARNED_COSMETICS_UNLOCKED,
    COMPLETE_EARNED_COSMETIC_SET,
    TOTAL_ACHIEVEMENTS_UNLOCKED
}

enum class PetCosmeticSlot(
    val id: String,
    val displayName: String
) {
    OUTFIT("outfit", "Outfits"),
    HEADPHONES("headphones", "Headphones"),
    SUNGLASSES("sunglasses", "Sunglasses")
}

enum class PetCosmeticRarity(
    val label: String,
    val colorArgb: Long
) {
    STARTER("Starter", 0xFF78909C),
    CLASSIC("Classic", 0xFF26C6DA),
    RARE("Rare", 0xFF7C4DFF),
    EPIC("Epic", 0xFFFF8F00),
    ROYAL("Royal", 0xFFFFD54F)
}

@Immutable
data class PetCosmeticDefinition(
    val id: String,
    val name: String,
    val slot: PetCosmeticSlot,
    val description: String,
    val rarity: PetCosmeticRarity,
    val isDefaultUnlocked: Boolean = false,
    val primaryColorArgb: Long,
    val accentColorArgb: Long,
    val secondaryColorArgb: Long,
    val unlockAchievementId: String? = null
)

enum class BadgeShape {
    CIRCLE,
    SHIELD,
    HEXAGON,
    CREST
}

@Immutable
data class ProfileBadgeDefinition(
    val id: String,
    val name: String,
    val subtitle: String,
    val achievementId: String,
    val shape: BadgeShape,
    val iconKey: String,
    val primaryColorArgb: Long,
    val secondaryColorArgb: Long,
    val glowColorArgb: Long
)

@Immutable
data class AchievementDefinition(
    val id: String,
    val title: String,
    val description: String,
    val requirementText: String,
    val category: AchievementCategory,
    val difficulty: AchievementDifficulty,
    val targetValue: Long,
    val metricType: AchievementMetricType,
    val xpPoints: Int,
    val iconKey: String,
    val rewardCosmeticIds: List<String> = emptyList(),
    val rewardBadgeId: String? = null
)

/**
 * Active wearable cosmetic loadout rendered directly onto the 3D Mayur skeletal rig.
 */
@Immutable
data class PetWardrobeLoadout(
    val outfitId: String? = DEFAULT_OUTFIT_ID,
    val headphonesId: String? = DEFAULT_HEADPHONES_ID,
    val sunglassesId: String? = DEFAULT_SUNGLASSES_ID
) {
    companion object {
        const val DEFAULT_OUTFIT_ID = "outfit_classic_peacock"
        const val DEFAULT_HEADPHONES_ID = "hp_starter_basic"
        val DEFAULT_SUNGLASSES_ID: String? = null

        val DEFAULT = PetWardrobeLoadout()
    }
}

@Immutable
data class AchievementRank(
    val level: Int,
    val title: String,
    val currentXp: Int,
    val currentLevelMinXp: Int,
    val nextLevelXp: Int
) {
    val progressToNextLevel: Float
        get() {
            val span = (nextLevelXp - currentLevelMinXp).coerceAtLeast(1)
            return ((currentXp - currentLevelMinXp).toFloat() / span.toFloat()).coerceIn(0f, 1f)
        }
}

@Immutable
data class AchievementWithProgress(
    val definition: AchievementDefinition,
    val currentValue: Long,
    val isUnlocked: Boolean,
    val unlockedAtMs: Long,
    val rewardCosmetics: List<PetCosmeticDefinition>,
    val rewardBadge: ProfileBadgeDefinition?
) {
    val progressFraction: Float
        get() = if (isUnlocked) {
            1f
        } else if (definition.targetValue <= 0L) {
            0f
        } else {
            (currentValue.toFloat() / definition.targetValue.toFloat()).coerceIn(0f, 1f)
        }

    val clampedCurrentValue: Long
        get() = currentValue.coerceIn(0L, definition.targetValue)
}

@Immutable
data class BadgeWithStatus(
    val definition: ProfileBadgeDefinition,
    val achievementTitle: String,
    val achievementDescription: String,
    val isUnlocked: Boolean,
    val unlockedAtMs: Long,
    val isFeatured: Boolean
)

@Immutable
data class CosmeticWithStatus(
    val definition: PetCosmeticDefinition,
    val isUnlocked: Boolean,
    val isEquipped: Boolean,
    val unlockedAtMs: Long,
    val unlockRequirementLabel: String
)

@Immutable
data class RewardUnlockNotification(
    val eventId: Long,
    val achievement: AchievementDefinition,
    val badge: ProfileBadgeDefinition?,
    val cosmetics: List<PetCosmeticDefinition>
)

@Immutable
data class AchievementsDashboardState(
    val achievements: List<AchievementWithProgress> = emptyList(),
    val badges: List<BadgeWithStatus> = emptyList(),
    val cosmetics: List<CosmeticWithStatus> = emptyList(),
    val loadout: PetWardrobeLoadout = PetWardrobeLoadout.DEFAULT,
    val featuredBadges: List<BadgeWithStatus> = emptyList(),
    val unlockedCount: Int = 0,
    val totalCount: Int = 0,
    val completionPercent: Int = 0,
    val rank: AchievementRank = AchievementRank(1, "New Listener", 0, 0, 100),
    val recentlyUnlocked: AchievementWithProgress? = null,
    val nextAchievement: AchievementWithProgress? = null,
    val currentStreakDays: Int = 0,
    val longestStreakDays: Int = 0,
    val totalListeningMinutes: Long = 0L,
    val petInteractionsCount: Long = 0L,
    val petDanceSessionsCount: Long = 0L,
    val unlockedCosmeticsCount: Int = 0,
    val totalCosmeticsCount: Int = 0
) {
    companion object {
        const val MAX_FEATURED_BADGES = 3
        val EMPTY = AchievementsDashboardState()
    }
}
