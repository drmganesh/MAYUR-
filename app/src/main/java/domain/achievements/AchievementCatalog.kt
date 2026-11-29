package domain.achievements

/**
 * Declarative configuration registry for all MAYUR achievements, profile badges,
 * 3D virtual pet cosmetics, rank tiers, and regional Indian music detection.
 *
 * Adding or tuning achievements and rewards only requires editing this catalog;
 * the tracking engine, Room persistence, and UI screens adapt automatically.
 */
object AchievementCatalog {

    // -------------------------------------------------------------------------
    // 1. 3D VIRTUAL PET COSMETICS (Outfits, Headphones, Sunglasses)
    // -------------------------------------------------------------------------

    val cosmetics: List<PetCosmeticDefinition> = listOf(
        // --- OUTFITS ---
        PetCosmeticDefinition(
            id = PetWardrobeLoadout.DEFAULT_OUTFIT_ID,
            name = "Classic Peacock Outfit",
            slot = PetCosmeticSlot.OUTFIT,
            description = "MAYUR's signature matte-black & metallic gold music jacket with glowing chest waveform.",
            rarity = PetCosmeticRarity.STARTER,
            isDefaultUnlocked = true,
            primaryColorArgb = 0xFF141824,
            accentColorArgb = 0xFFFFCA3A,
            secondaryColorArgb = 0xFF0E4FB5
        ),
        PetCosmeticDefinition(
            id = "outfit_cute_hoodie",
            name = "Cute Hoodie",
            slot = PetCosmeticSlot.OUTFIT,
            description = "Plush peacock-teal streetwear hoodie with cozy drawstrings and golden trim.",
            rarity = PetCosmeticRarity.CLASSIC,
            primaryColorArgb = 0xFF00897B,
            accentColorArgb = 0xFF80CBC4,
            secondaryColorArgb = 0xFFFFD54F,
            unlockAchievementId = "music_lover"
        ),
        PetCosmeticDefinition(
            id = "outfit_night_pajama",
            name = "Night Pajama Outfit",
            slot = PetCosmeticSlot.OUTFIT,
            description = "Starry midnight-indigo lounge pajamas stitched with tiny crescent moons.",
            rarity = PetCosmeticRarity.RARE,
            primaryColorArgb = 0xFF1A237E,
            accentColorArgb = 0xFFFFE082,
            secondaryColorArgb = 0xFF5C6BC0,
            unlockAchievementId = "streak_7_day"
        ),
        PetCosmeticDefinition(
            id = "outfit_traditional_indian",
            name = "Traditional Indian Outfit",
            slot = PetCosmeticSlot.OUTFIT,
            description = "Regal saffron-crimson silk kurta adorned with golden zari collar embroidery.",
            rarity = PetCosmeticRarity.RARE,
            primaryColorArgb = 0xFFAD1457,
            accentColorArgb = 0xFFFFCA28,
            secondaryColorArgb = 0xFFFF7043,
            unlockAchievementId = "regional_music_lover"
        ),
        PetCosmeticDefinition(
            id = "outfit_festival",
            name = "Festival Outfit",
            slot = PetCosmeticSlot.OUTFIT,
            description = "Vibrant celebratory festive sherwani with marigold-gold brocade and jewel buttons.",
            rarity = PetCosmeticRarity.EPIC,
            primaryColorArgb = 0xFFE65100,
            accentColorArgb = 0xFFFFD54F,
            secondaryColorArgb = 0xFFEC407A,
            unlockAchievementId = "loyal_listener"
        ),
        PetCosmeticDefinition(
            id = "outfit_music_performer",
            name = "Music Performer Outfit",
            slot = PetCosmeticSlot.OUTFIT,
            description = "Electric stage tuxedo with luminous violet lapels and acoustic equalizer sheen.",
            rarity = PetCosmeticRarity.EPIC,
            primaryColorArgb = 0xFF311B92,
            accentColorArgb = 0xFF00E5FF,
            secondaryColorArgb = 0xFFE040FB,
            unlockAchievementId = "sound_explorer"
        ),
        PetCosmeticDefinition(
            id = "outfit_peacock_aura",
            name = "Emerald Feather Mantle",
            slot = PetCosmeticSlot.OUTFIT,
            description = "Iridescent peacock-emerald designer cloak fastened with a golden feather clasp.",
            rarity = PetCosmeticRarity.RARE,
            primaryColorArgb = 0xFF00695C,
            accentColorArgb = 0xFF00E5C3,
            secondaryColorArgb = 0xFFFFD54F,
            unlockAchievementId = "fashion_lover"
        ),
        PetCosmeticDefinition(
            id = "outfit_special_achievement",
            name = "Special Achievement Outfit",
            slot = PetCosmeticSlot.OUTFIT,
            description = "Obsidian & diamond-gold Maestro coat reserved for legendary MAYUR listeners.",
            rarity = PetCosmeticRarity.ROYAL,
            primaryColorArgb = 0xFF0D111A,
            accentColorArgb = 0xFFFFE082,
            secondaryColorArgb = 0xFF00E5FF,
            unlockAchievementId = "music_legend"
        ),
        PetCosmeticDefinition(
            id = "outfit_royal_golden",
            name = "Royal Golden Outfit",
            slot = PetCosmeticSlot.OUTFIT,
            description = "Imperial 24K gold & sapphire royal peacock regalia with jeweled shoulder crests.",
            rarity = PetCosmeticRarity.ROYAL,
            primaryColorArgb = 0xFFB27A00,
            accentColorArgb = 0xFFFFEE93,
            secondaryColorArgb = 0xFF0D47A1,
            unlockAchievementId = "royal_peacock"
        ),

        // --- HEADPHONES ---
        PetCosmeticDefinition(
            id = PetWardrobeLoadout.DEFAULT_HEADPHONES_ID,
            name = "Studio Band",
            slot = PetCosmeticSlot.HEADPHONES,
            description = "Lightweight everyday matte-slate studio headphones included with Mayur.",
            rarity = PetCosmeticRarity.STARTER,
            isDefaultUnlocked = true,
            primaryColorArgb = 0xFF263238,
            accentColorArgb = 0xFF4DD0E1,
            secondaryColorArgb = 0xFF37474F
        ),
        PetCosmeticDefinition(
            id = "hp_classic",
            name = "Classic Headphones",
            slot = PetCosmeticSlot.HEADPHONES,
            description = "Iconic black & metallic gold MAYUR audiophile cans with golden logo crest.",
            rarity = PetCosmeticRarity.CLASSIC,
            primaryColorArgb = 0xFF141824,
            accentColorArgb = 0xFFFFCA3A,
            secondaryColorArgb = 0xFFFFE57F,
            unlockAchievementId = "first_melody"
        ),
        PetCosmeticDefinition(
            id = "hp_retro",
            name = "Retro Headphones",
            slot = PetCosmeticSlot.HEADPHONES,
            description = "Vintage brushed-silver headband with warm cognac leather cushions.",
            rarity = PetCosmeticRarity.CLASSIC,
            primaryColorArgb = 0xFF8D5524,
            accentColorArgb = 0xFFE0E0E0,
            secondaryColorArgb = 0xFFD7A86E,
            unlockAchievementId = "playlist_creator"
        ),
        PetCosmeticDefinition(
            id = "hp_neon",
            name = "Neon Headphones",
            slot = PetCosmeticSlot.HEADPHONES,
            description = "Cyber-glow obsidian cans ringed with pulsing electric cyan & magenta LEDs.",
            rarity = PetCosmeticRarity.RARE,
            primaryColorArgb = 0xFF111322,
            accentColorArgb = 0xFF00F0FF,
            secondaryColorArgb = 0xFFFF2A85,
            unlockAchievementId = "explorer"
        ),
        PetCosmeticDefinition(
            id = "hp_dj",
            name = "DJ Headphones",
            slot = PetCosmeticSlot.HEADPHONES,
            description = "Club-grade chrome swivel monitor headphones with crimson cue accents.",
            rarity = PetCosmeticRarity.RARE,
            primaryColorArgb = 0xFF1E222D,
            accentColorArgb = 0xFFFF3D57,
            secondaryColorArgb = 0xFFB0BEC5,
            unlockAchievementId = "long_journey"
        ),
        PetCosmeticDefinition(
            id = "hp_aurora",
            name = "Aurora Pulse Headphones",
            slot = PetCosmeticSlot.HEADPHONES,
            description = "Translucent crystal-teal headphones that shimmer in sync with Mayur's dance beat.",
            rarity = PetCosmeticRarity.EPIC,
            primaryColorArgb = 0xFF004D40,
            accentColorArgb = 0xFF64FFDA,
            secondaryColorArgb = 0xFFB388FF,
            unlockAchievementId = "dancing_companion"
        ),
        PetCosmeticDefinition(
            id = "hp_royal_peacock",
            name = "Royal Peacock Headphones",
            slot = PetCosmeticSlot.HEADPHONES,
            description = "Emerald & royal sapphire headphones inlaid with golden peacock-eye jewels.",
            rarity = PetCosmeticRarity.EPIC,
            primaryColorArgb = 0xFF00695C,
            accentColorArgb = 0xFFFFD54F,
            secondaryColorArgb = 0xFF00D8FF,
            unlockAchievementId = "style_collector"
        ),
        PetCosmeticDefinition(
            id = "hp_golden",
            name = "Golden Headphones",
            slot = PetCosmeticSlot.HEADPHONES,
            description = "Pure 24K brushed gold crown-edition studio headphones with luminous diamond ring.",
            rarity = PetCosmeticRarity.ROYAL,
            primaryColorArgb = 0xFFD49B00,
            accentColorArgb = 0xFFFFF59D,
            secondaryColorArgb = 0xFFFFB300,
            unlockAchievementId = "royal_peacock"
        ),

        // --- SUNGLASSES ---
        PetCosmeticDefinition(
            id = "sg_classic_black",
            name = "Classic Black Sunglasses",
            slot = PetCosmeticSlot.SUNGLASSES,
            description = "Timeless jet-black wayfarer shades with subtle silver hinge pins.",
            rarity = PetCosmeticRarity.CLASSIC,
            primaryColorArgb = 0xFF0D1017,
            accentColorArgb = 0xFFE0E6ED,
            secondaryColorArgb = 0xFF263238,
            unlockAchievementId = "pet_lover"
        ),
        PetCosmeticDefinition(
            id = "sg_night_shades",
            name = "Night Sunglasses",
            slot = PetCosmeticSlot.SUNGLASSES,
            description = "Moonlit obsidian lenses framed in cool twilight-indigo steel.",
            rarity = PetCosmeticRarity.CLASSIC,
            primaryColorArgb = 0xFF1A1F3C,
            accentColorArgb = 0xFF7986CB,
            secondaryColorArgb = 0xFF0D1021,
            unlockAchievementId = "night_listener"
        ),
        PetCosmeticDefinition(
            id = "sg_round_retro",
            name = "Round Retro Glasses",
            slot = PetCosmeticSlot.SUNGLASSES,
            description = "Circular vintage amber-tinted lenses in thin antique brass rims.",
            rarity = PetCosmeticRarity.RARE,
            primaryColorArgb = 0xFF795548,
            accentColorArgb = 0xFFFFCA28,
            secondaryColorArgb = 0xFFFF8F00,
            unlockAchievementId = "artist_collector"
        ),
        PetCosmeticDefinition(
            id = "sg_neon",
            name = "Neon Glasses",
            slot = PetCosmeticSlot.SUNGLASSES,
            description = "Futuristic wrap-visor shades glowing with electric cyan and synthwave pink.",
            rarity = PetCosmeticRarity.RARE,
            primaryColorArgb = 0xFF0D1B2A,
            accentColorArgb = 0xFF00F0FF,
            secondaryColorArgb = 0xFFFF2A85,
            unlockAchievementId = "genre_explorer"
        ),
        PetCosmeticDefinition(
            id = "sg_star",
            name = "Star-Shaped Sunglasses",
            slot = PetCosmeticSlot.SUNGLASSES,
            description = "Playful star-cut golden amber lenses for joyful streak celebrations.",
            rarity = PetCosmeticRarity.EPIC,
            primaryColorArgb = 0xFFFFB300,
            accentColorArgb = 0xFFFFF59D,
            secondaryColorArgb = 0xFFFF6F00,
            unlockAchievementId = "streak_3_day"
        ),
        PetCosmeticDefinition(
            id = "sg_golden",
            name = "Golden Sunglasses",
            slot = PetCosmeticSlot.SUNGLASSES,
            description = "Mirror-polished gold aviator shades for master playlist curators.",
            rarity = PetCosmeticRarity.EPIC,
            primaryColorArgb = 0xFF3E2723,
            accentColorArgb = 0xFFFFD54F,
            secondaryColorArgb = 0xFFFFB300,
            unlockAchievementId = "curator"
        ),
        PetCosmeticDefinition(
            id = "sg_royal",
            name = "Royal Sunglasses",
            slot = PetCosmeticSlot.SUNGLASSES,
            description = "Deep sapphire lenses crowned with ornate filigree gold and turquoise accents.",
            rarity = PetCosmeticRarity.ROYAL,
            primaryColorArgb = 0xFF0B2569,
            accentColorArgb = 0xFFFFD54F,
            secondaryColorArgb = 0xFF00E5FF,
            unlockAchievementId = "streak_30_day"
        )
    )

    val cosmeticsById: Map<String, PetCosmeticDefinition> = cosmetics.associateBy { it.id }

    val defaultUnlockedCosmeticIds: Set<String> = cosmetics
        .filter { it.isDefaultUnlocked }
        .map { it.id }
        .toSet()

    // -------------------------------------------------------------------------
    // 2. PROFILE BADGES (13 unique emblems with distinct shapes & color identities)
    // -------------------------------------------------------------------------

    val badges: List<ProfileBadgeDefinition> = listOf(
        ProfileBadgeDefinition(
            id = "badge_bronze_listener",
            name = "Bronze Listener",
            subtitle = "Played your first melody on MAYUR",
            achievementId = "first_melody",
            shape = BadgeShape.CIRCLE,
            iconKey = "music_note",
            primaryColorArgb = 0xFFCD8B4F,
            secondaryColorArgb = 0xFF6E3B16,
            glowColorArgb = 0xFFE6A96E
        ),
        ProfileBadgeDefinition(
            id = "badge_silver_listener",
            name = "Silver Listener",
            subtitle = "Listened to 100 tracks",
            achievementId = "music_lover",
            shape = BadgeShape.CIRCLE,
            iconKey = "headphones",
            primaryColorArgb = 0xFFDCE7F2,
            secondaryColorArgb = 0xFF546E7A,
            glowColorArgb = 0xFFB0BEC5
        ),
        ProfileBadgeDefinition(
            id = "badge_golden_listener",
            name = "Golden Listener",
            subtitle = "Listened to 500 tracks",
            achievementId = "sound_explorer",
            shape = BadgeShape.SHIELD,
            iconKey = "equalizer",
            primaryColorArgb = 0xFFFFD54F,
            secondaryColorArgb = 0xFFB26A00,
            glowColorArgb = 0xFFFFE082
        ),
        ProfileBadgeDefinition(
            id = "badge_music_legend",
            name = "Music Legend",
            subtitle = "Listened to 1,000 tracks",
            achievementId = "music_legend",
            shape = BadgeShape.CREST,
            iconKey = "trophy",
            primaryColorArgb = 0xFFFFCA28,
            secondaryColorArgb = 0xFF1A237E,
            glowColorArgb = 0xFF00E5FF
        ),
        ProfileBadgeDefinition(
            id = "badge_music_explorer",
            name = "Music Explorer",
            subtitle = "Discovered 50 unique tracks",
            achievementId = "explorer",
            shape = BadgeShape.HEXAGON,
            iconKey = "compass",
            primaryColorArgb = 0xFF00E5C3,
            secondaryColorArgb = 0xFF005B4F,
            glowColorArgb = 0xFF64FFDA
        ),
        ProfileBadgeDefinition(
            id = "badge_artist_collector",
            name = "Artist Collector",
            subtitle = "Explored 20 distinct artists",
            achievementId = "artist_collector",
            shape = BadgeShape.CIRCLE,
            iconKey = "mic",
            primaryColorArgb = 0xFF7C4DFF,
            secondaryColorArgb = 0xFF311B92,
            glowColorArgb = 0xFFB388FF
        ),
        ProfileBadgeDefinition(
            id = "badge_regional_lover",
            name = "Regional Music Lover",
            subtitle = "Discovered regional Indian melodies",
            achievementId = "regional_music_lover",
            shape = BadgeShape.SHIELD,
            iconKey = "lotus",
            primaryColorArgb = 0xFFFF7043,
            secondaryColorArgb = 0xFFAD1457,
            glowColorArgb = 0xFFFFCA28
        ),
        ProfileBadgeDefinition(
            id = "badge_playlist_master",
            name = "Playlist Master",
            subtitle = "Created 5 custom playlists",
            achievementId = "collector_playlists",
            shape = BadgeShape.HEXAGON,
            iconKey = "playlist",
            primaryColorArgb = 0xFF29B6F6,
            secondaryColorArgb = 0xFF01579B,
            glowColorArgb = 0xFF81D4FA
        ),
        ProfileBadgeDefinition(
            id = "badge_night_owl",
            name = "Night Owl",
            subtitle = "Listened to music during nighttime",
            achievementId = "night_listener",
            shape = BadgeShape.CIRCLE,
            iconKey = "moon",
            primaryColorArgb = 0xFF5C6BC0,
            secondaryColorArgb = 0xFF1A237E,
            glowColorArgb = 0xFFFFE082
        ),
        ProfileBadgeDefinition(
            id = "badge_streak_champion",
            name = "Streak Champion",
            subtitle = "Kept a 7-day listening streak alive",
            achievementId = "streak_7_day",
            shape = BadgeShape.SHIELD,
            iconKey = "flame",
            primaryColorArgb = 0xFFFF8F00,
            secondaryColorArgb = 0xFFBF360C,
            glowColorArgb = 0xFFFFD54F
        ),
        ProfileBadgeDefinition(
            id = "badge_pet_friend",
            name = "MAYUR Pet Friend",
            subtitle = "Interacted with Mayur 50 times",
            achievementId = "pet_lover",
            shape = BadgeShape.CIRCLE,
            iconKey = "heart",
            primaryColorArgb = 0xFF00BCD4,
            secondaryColorArgb = 0xFF0D47A1,
            glowColorArgb = 0xFF64FFDA
        ),
        ProfileBadgeDefinition(
            id = "badge_fashion_collector",
            name = "Fashion Collector",
            subtitle = "Unlocked 5 pet cosmetics",
            achievementId = "style_collector",
            shape = BadgeShape.HEXAGON,
            iconKey = "diamond",
            primaryColorArgb = 0xFFEC407A,
            secondaryColorArgb = 0xFF6A1B9A,
            glowColorArgb = 0xFFFFD54F
        ),
        ProfileBadgeDefinition(
            id = "badge_royal_peacock",
            name = "Royal Peacock",
            subtitle = "Completed a full royal cosmetic set",
            achievementId = "royal_peacock",
            shape = BadgeShape.CREST,
            iconKey = "crown",
            primaryColorArgb = 0xFFFFD54F,
            secondaryColorArgb = 0xFF00695C,
            glowColorArgb = 0xFFFFEE58
        )
    )

    val badgesById: Map<String, ProfileBadgeDefinition> = badges.associateBy { it.id }

    // -------------------------------------------------------------------------
    // 3. ACHIEVEMENTS CATALOG (28 Achievements across all 7 categories)
    // -------------------------------------------------------------------------

    val achievements: List<AchievementDefinition> = listOf(
        // === 1. LISTENING ===
        AchievementDefinition(
            id = "first_melody",
            title = "First Melody",
            description = "Begin your musical journey by playing your first complete track in MAYUR.",
            requirementText = "Play 1 track",
            category = AchievementCategory.LISTENING,
            difficulty = AchievementDifficulty.BRONZE,
            targetValue = 1L,
            metricType = AchievementMetricType.QUALIFIED_TRACKS_PLAYED,
            xpPoints = 50,
            iconKey = "music_note",
            rewardCosmeticIds = listOf("hp_classic"),
            rewardBadgeId = "badge_bronze_listener"
        ),
        AchievementDefinition(
            id = "music_lover",
            title = "Music Lover",
            description = "Build a steady listening habit across 100 played tracks.",
            requirementText = "Listen to 100 tracks",
            category = AchievementCategory.LISTENING,
            difficulty = AchievementDifficulty.SILVER,
            targetValue = 100L,
            metricType = AchievementMetricType.QUALIFIED_TRACKS_PLAYED,
            xpPoints = 150,
            iconKey = "headphones",
            rewardCosmeticIds = listOf("outfit_cute_hoodie"),
            rewardBadgeId = "badge_silver_listener"
        ),
        AchievementDefinition(
            id = "sound_explorer",
            title = "Sound Explorer",
            description = "Immerse yourself in 500 tracks of rich, uninterrupted audio.",
            requirementText = "Listen to 500 tracks",
            category = AchievementCategory.LISTENING,
            difficulty = AchievementDifficulty.GOLD,
            targetValue = 500L,
            metricType = AchievementMetricType.QUALIFIED_TRACKS_PLAYED,
            xpPoints = 300,
            iconKey = "equalizer",
            rewardCosmeticIds = listOf("outfit_music_performer"),
            rewardBadgeId = "badge_golden_listener"
        ),
        AchievementDefinition(
            id = "music_legend",
            title = "Music Legend",
            description = "Reach legendary status with 1,000 tracks played in MAYUR.",
            requirementText = "Listen to 1,000 tracks",
            category = AchievementCategory.LISTENING,
            difficulty = AchievementDifficulty.ROYAL,
            targetValue = 1_000L,
            metricType = AchievementMetricType.QUALIFIED_TRACKS_PLAYED,
            xpPoints = 500,
            iconKey = "trophy",
            rewardCosmeticIds = listOf("outfit_special_achievement"),
            rewardBadgeId = "badge_music_legend"
        ),
        AchievementDefinition(
            id = "night_listener",
            title = "Night Listener",
            description = "Unwind with late-night tunes between 10:00 PM and 5:00 AM.",
            requirementText = "Listen during nighttime (10 PM – 5 AM)",
            category = AchievementCategory.LISTENING,
            difficulty = AchievementDifficulty.BRONZE,
            targetValue = 1L,
            metricType = AchievementMetricType.NIGHT_LISTENING_SESSIONS,
            xpPoints = 75,
            iconKey = "moon",
            rewardCosmeticIds = listOf("sg_night_shades"),
            rewardBadgeId = "badge_night_owl"
        ),
        AchievementDefinition(
            id = "long_journey",
            title = "Long Journey",
            description = "Accumulate 10 full hours (600 minutes) of active listening time.",
            requirementText = "Complete 600 minutes (10 hrs) of listening",
            category = AchievementCategory.LISTENING,
            difficulty = AchievementDifficulty.GOLD,
            targetValue = 600L,
            metricType = AchievementMetricType.TOTAL_LISTENING_MINUTES,
            xpPoints = 250,
            iconKey = "timer",
            rewardCosmeticIds = listOf("hp_dj")
        ),
        AchievementDefinition(
            id = "loyal_listener",
            title = "Loyal Listener",
            description = "Return to your music across 7 different calendar days.",
            requirementText = "Listen on 7 different days",
            category = AchievementCategory.LISTENING,
            difficulty = AchievementDifficulty.SILVER,
            targetValue = 7L,
            metricType = AchievementMetricType.DISTINCT_LISTENING_DAYS,
            xpPoints = 150,
            iconKey = "calendar",
            rewardCosmeticIds = listOf("outfit_festival")
        ),
        AchievementDefinition(
            id = "music_marathon",
            title = "Music Marathon",
            description = "Make MAYUR part of your rhythm on 30 different days.",
            requirementText = "Listen on 30 different days",
            category = AchievementCategory.LISTENING,
            difficulty = AchievementDifficulty.PLATINUM,
            targetValue = 30L,
            metricType = AchievementMetricType.DISTINCT_LISTENING_DAYS,
            xpPoints = 350,
            iconKey = "bolt"
        ),

        // === 2. MUSIC DISCOVERY ===
        AchievementDefinition(
            id = "new_discovery",
            title = "New Discovery",
            description = "Play a track you have never listened to before.",
            requirementText = "Discover 1 unique track",
            category = AchievementCategory.DISCOVERY,
            difficulty = AchievementDifficulty.BRONZE,
            targetValue = 1L,
            metricType = AchievementMetricType.UNIQUE_TRACKS_DISCOVERED,
            xpPoints = 40,
            iconKey = "sparkles"
        ),
        AchievementDefinition(
            id = "explorer",
            title = "Explorer",
            description = "Branch out and discover 50 unique tracks across your library or online.",
            requirementText = "Discover 50 unique tracks",
            category = AchievementCategory.DISCOVERY,
            difficulty = AchievementDifficulty.SILVER,
            targetValue = 50L,
            metricType = AchievementMetricType.UNIQUE_TRACKS_DISCOVERED,
            xpPoints = 180,
            iconKey = "compass",
            rewardCosmeticIds = listOf("hp_neon"),
            rewardBadgeId = "badge_music_explorer"
        ),
        AchievementDefinition(
            id = "artist_collector",
            title = "Artist Collector",
            description = "Experience voices and styles from 20 different artists.",
            requirementText = "Listen to 20 different artists",
            category = AchievementCategory.DISCOVERY,
            difficulty = AchievementDifficulty.SILVER,
            targetValue = 20L,
            metricType = AchievementMetricType.UNIQUE_ARTISTS_DISCOVERED,
            xpPoints = 160,
            iconKey = "mic",
            rewardCosmeticIds = listOf("sg_round_retro"),
            rewardBadgeId = "badge_artist_collector"
        ),
        AchievementDefinition(
            id = "genre_explorer",
            title = "Genre Explorer",
            description = "Explore 5 distinct musical genres across your sessions.",
            requirementText = "Explore 5 different genres",
            category = AchievementCategory.DISCOVERY,
            difficulty = AchievementDifficulty.SILVER,
            targetValue = 5L,
            metricType = AchievementMetricType.UNIQUE_GENRES_DISCOVERED,
            xpPoints = 150,
            iconKey = "category",
            rewardCosmeticIds = listOf("sg_neon")
        ),
        AchievementDefinition(
            id = "regional_music_lover",
            title = "Regional Music Lover",
            description = "Celebrate India's musical heritage by discovering 5 regional Indian tracks.",
            requirementText = "Discover 5 regional Indian tracks",
            category = AchievementCategory.DISCOVERY,
            difficulty = AchievementDifficulty.GOLD,
            targetValue = 5L,
            metricType = AchievementMetricType.REGIONAL_INDIAN_TRACKS_DISCOVERED,
            xpPoints = 200,
            iconKey = "lotus",
            rewardCosmeticIds = listOf("outfit_traditional_indian"),
            rewardBadgeId = "badge_regional_lover"
        ),

        // === 3. PLAYLIST COLLECTION ===
        AchievementDefinition(
            id = "playlist_creator",
            title = "Playlist Creator",
            description = "Craft your very first custom playlist.",
            requirementText = "Create 1 playlist",
            category = AchievementCategory.PLAYLISTS,
            difficulty = AchievementDifficulty.BRONZE,
            targetValue = 1L,
            metricType = AchievementMetricType.PLAYLISTS_CREATED,
            xpPoints = 60,
            iconKey = "playlist",
            rewardCosmeticIds = listOf("hp_retro")
        ),
        AchievementDefinition(
            id = "collector_playlists",
            title = "Collector",
            description = "Organize your moods by creating 5 separate playlists.",
            requirementText = "Create 5 playlists",
            category = AchievementCategory.PLAYLISTS,
            difficulty = AchievementDifficulty.SILVER,
            targetValue = 5L,
            metricType = AchievementMetricType.PLAYLISTS_CREATED,
            xpPoints = 160,
            iconKey = "library",
            rewardBadgeId = "badge_playlist_master"
        ),
        AchievementDefinition(
            id = "curator",
            title = "Curator",
            description = "Curate a rich collection with 100 tracks added to playlists.",
            requirementText = "Add 100 tracks to playlists",
            category = AchievementCategory.PLAYLISTS,
            difficulty = AchievementDifficulty.GOLD,
            targetValue = 100L,
            metricType = AchievementMetricType.PLAYLIST_TRACK_ENTRIES,
            xpPoints = 240,
            iconKey = "star",
            rewardCosmeticIds = listOf("sg_golden")
        ),
        AchievementDefinition(
            id = "personal_library",
            title = "Personal Library",
            description = "Build your personal vault by saving or liking 50 tracks.",
            requirementText = "Save or favorite 50 tracks",
            category = AchievementCategory.PLAYLISTS,
            difficulty = AchievementDifficulty.SILVER,
            targetValue = 50L,
            metricType = AchievementMetricType.SAVED_LIBRARY_TRACKS,
            xpPoints = 175,
            iconKey = "favorite"
        ),

        // === 4. MUSIC EXPLORATION ===
        AchievementDefinition(
            id = "dual_world_explorer",
            title = "Hybrid Audiophile",
            description = "Enjoy both local offline audio and online streaming music in MAYUR.",
            requirementText = "Play both Offline and Online music",
            category = AchievementCategory.EXPLORATION,
            difficulty = AchievementDifficulty.BRONZE,
            targetValue = 2L,
            metricType = AchievementMetricType.DUAL_MODE_OFFLINE_ONLINE,
            xpPoints = 90,
            iconKey = "public"
        ),
        AchievementDefinition(
            id = "album_wanderer",
            title = "Album Wanderer",
            description = "Listen to tracks from 10 distinct albums.",
            requirementText = "Explore 10 different albums",
            category = AchievementCategory.EXPLORATION,
            difficulty = AchievementDifficulty.SILVER,
            targetValue = 10L,
            metricType = AchievementMetricType.UNIQUE_ALBUMS_DISCOVERED,
            xpPoints = 140,
            iconKey = "album"
        ),
        AchievementDefinition(
            id = "deep_session",
            title = "Deep Listening",
            description = "Spend 30 minutes or more enjoying music in a single day.",
            requirementText = "Listen for 30 minutes in one day",
            category = AchievementCategory.EXPLORATION,
            difficulty = AchievementDifficulty.SILVER,
            targetValue = 30L,
            metricType = AchievementMetricType.BEST_SINGLE_DAY_MINUTES,
            xpPoints = 120,
            iconKey = "waves"
        ),

        // === 5. DAILY LISTENING ===
        AchievementDefinition(
            id = "daily_melody",
            title = "Daily Melody",
            description = "Start your daily rhythm by listening to music today.",
            requirementText = "Listen on 1 active day",
            category = AchievementCategory.DAILY,
            difficulty = AchievementDifficulty.BRONZE,
            targetValue = 1L,
            metricType = AchievementMetricType.DISTINCT_LISTENING_DAYS,
            xpPoints = 45,
            iconKey = "sun"
        ),
        AchievementDefinition(
            id = "streak_3_day",
            title = "3-Day Streak",
            description = "Keep your music flowing for 3 consecutive days.",
            requirementText = "Listen 3 days in a row",
            category = AchievementCategory.DAILY,
            difficulty = AchievementDifficulty.BRONZE,
            targetValue = 3L,
            metricType = AchievementMetricType.CURRENT_OR_LONGEST_STREAK_DAYS,
            xpPoints = 100,
            iconKey = "flame",
            rewardCosmeticIds = listOf("sg_star")
        ),
        AchievementDefinition(
            id = "streak_7_day",
            title = "7-Day Streak",
            description = "A full week of unbroken daily melodies.",
            requirementText = "Listen 7 days in a row",
            category = AchievementCategory.DAILY,
            difficulty = AchievementDifficulty.GOLD,
            targetValue = 7L,
            metricType = AchievementMetricType.CURRENT_OR_LONGEST_STREAK_DAYS,
            xpPoints = 220,
            iconKey = "flame",
            rewardCosmeticIds = listOf("outfit_night_pajama"),
            rewardBadgeId = "badge_streak_champion"
        ),
        AchievementDefinition(
            id = "streak_30_day",
            title = "30-Day Streak",
            description = "Dedicate a whole month of uninterrupted daily listening.",
            requirementText = "Listen 30 days in a row",
            category = AchievementCategory.DAILY,
            difficulty = AchievementDifficulty.ROYAL,
            targetValue = 30L,
            metricType = AchievementMetricType.CURRENT_OR_LONGEST_STREAK_DAYS,
            xpPoints = 500,
            iconKey = "crown",
            rewardCosmeticIds = listOf("sg_royal")
        ),

        // === 6. MAYUR PET INTERACTION ===
        AchievementDefinition(
            id = "first_hello",
            title = "First Hello",
            description = "Tap, pat, or play with your 3D companion Mayur for the first time.",
            requirementText = "Interact with Mayur 1 time",
            category = AchievementCategory.PET,
            difficulty = AchievementDifficulty.BRONZE,
            targetValue = 1L,
            metricType = AchievementMetricType.PET_INTERACTIONS,
            xpPoints = 50,
            iconKey = "pets"
        ),
        AchievementDefinition(
            id = "pet_lover",
            title = "Pet Lover",
            description = "Bond with Mayur through 50 playful taps, pats, and flourishes.",
            requirementText = "Interact with Mayur 50 times",
            category = AchievementCategory.PET,
            difficulty = AchievementDifficulty.SILVER,
            targetValue = 50L,
            metricType = AchievementMetricType.PET_INTERACTIONS,
            xpPoints = 180,
            iconKey = "heart",
            rewardCosmeticIds = listOf("sg_classic_black"),
            rewardBadgeId = "badge_pet_friend"
        ),
        AchievementDefinition(
            id = "dancing_companion",
            title = "Dancing Companion",
            description = "Let Mayur groove and dance along to 100 music sessions with you.",
            requirementText = "Let Mayur dance 100 times",
            category = AchievementCategory.PET,
            difficulty = AchievementDifficulty.GOLD,
            targetValue = 100L,
            metricType = AchievementMetricType.PET_DANCE_SESSIONS,
            xpPoints = 260,
            iconKey = "music_note",
            rewardCosmeticIds = listOf("hp_aurora")
        ),
        AchievementDefinition(
            id = "fashion_lover",
            title = "Fashion Lover",
            description = "Earn your very first unlockable cosmetic item for Mayur's wardrobe.",
            requirementText = "Unlock 1 pet cosmetic",
            category = AchievementCategory.PET,
            difficulty = AchievementDifficulty.BRONZE,
            targetValue = 1L,
            metricType = AchievementMetricType.EARNED_COSMETICS_UNLOCKED,
            xpPoints = 80,
            iconKey = "sparkles",
            rewardCosmeticIds = listOf("outfit_peacock_aura")
        ),
        AchievementDefinition(
            id = "style_collector",
            title = "Style Collector",
            description = "Expand Mayur's closet by unlocking 5 earnable pet cosmetics.",
            requirementText = "Unlock 5 pet cosmetics",
            category = AchievementCategory.PET,
            difficulty = AchievementDifficulty.GOLD,
            targetValue = 5L,
            metricType = AchievementMetricType.EARNED_COSMETICS_UNLOCKED,
            xpPoints = 240,
            iconKey = "diamond",
            rewardCosmeticIds = listOf("hp_royal_peacock"),
            rewardBadgeId = "badge_fashion_collector"
        ),
        AchievementDefinition(
            id = "royal_peacock",
            title = "Royal Peacock",
            description = "Unlock a complete earned look across Outfit, Headphones, and Sunglasses to claim the Royal Set.",
            requirementText = "Unlock at least 1 earned Outfit, Headphones & Sunglasses",
            category = AchievementCategory.PET,
            difficulty = AchievementDifficulty.ROYAL,
            targetValue = 3L,
            metricType = AchievementMetricType.COMPLETE_EARNED_COSMETIC_SET,
            xpPoints = 450,
            iconKey = "crown",
            rewardCosmeticIds = listOf("outfit_royal_golden", "hp_golden"),
            rewardBadgeId = "badge_royal_peacock"
        ),

        // === 7. SPECIAL ACHIEVEMENTS ===
        AchievementDefinition(
            id = "early_bird",
            title = "Dawn Raga",
            description = "Greet the sunrise with music between 5:00 AM and 8:00 AM.",
            requirementText = "Listen during early morning (5 AM – 8 AM)",
            category = AchievementCategory.SPECIAL,
            difficulty = AchievementDifficulty.BRONZE,
            targetValue = 1L,
            metricType = AchievementMetricType.EARLY_BIRD_SESSIONS,
            xpPoints = 85,
            iconKey = "sun"
        ),
        AchievementDefinition(
            id = "weekend_vibes",
            title = "Weekend Harmony",
            description = "Celebrate the weekend by listening on both Saturday and Sunday.",
            requirementText = "Listen on both Saturday & Sunday",
            category = AchievementCategory.SPECIAL,
            difficulty = AchievementDifficulty.SILVER,
            targetValue = 2L,
            metricType = AchievementMetricType.WEEKEND_BOTH_DAYS,
            xpPoints = 120,
            iconKey = "star"
        ),
        AchievementDefinition(
            id = "completionist_spark",
            title = "Maestro in the Making",
            description = "Unlock 10 achievements across MAYUR's categories.",
            requirementText = "Unlock 10 achievements",
            category = AchievementCategory.SPECIAL,
            difficulty = AchievementDifficulty.GOLD,
            targetValue = 10L,
            metricType = AchievementMetricType.TOTAL_ACHIEVEMENTS_UNLOCKED,
            xpPoints = 300,
            iconKey = "trophy"
        )
    )

    val achievementsById: Map<String, AchievementDefinition> = achievements.associateBy { it.id }

    // -------------------------------------------------------------------------
    // 4. ACHIEVEMENT RANK / LEVEL TIERS
    // -------------------------------------------------------------------------

    private val rankTiers: List<Pair<Int, String>> = listOf(
        0 to "New Listener",
        100 to "Melody Seeker",
        300 to "Rhythm Explorer",
        650 to "Harmony Weaver",
        1_100 to "Sound Curator",
        1_700 to "Sonic Virtuoso",
        2_500 to "Peacock Sovereign",
        3_500 to "MAYUR Legend"
    )

    fun resolveRank(totalXp: Int): AchievementRank {
        val safeXp = totalXp.coerceAtLeast(0)
        var tierIndex = 0
        for (i in rankTiers.indices) {
            if (safeXp >= rankTiers[i].first) {
                tierIndex = i
            }
        }
        val currentMin = rankTiers[tierIndex].first
        val nextXp = if (tierIndex < rankTiers.lastIndex) {
            rankTiers[tierIndex + 1].first
        } else {
            currentMin + 1000
        }
        return AchievementRank(
            level = tierIndex + 1,
            title = rankTiers[tierIndex].second,
            currentXp = safeXp,
            currentLevelMinXp = currentMin,
            nextLevelXp = nextXp
        )
    }

    // -------------------------------------------------------------------------
    // 5. REGIONAL INDIAN MUSIC DETECTION (for Regional Music Lover achievement)
    // -------------------------------------------------------------------------

    private val regionalIndianKeywords: List<String> = listOf(
        "hindi", "bollywood", "odia", "oriya", "sambalpuri", "bengali", "bangla", "rabindra",
        "tamil", "kollywood", "telugu", "tollywood", "punjabi", "bhangra", "marathi", "lavani",
        "malayalam", "kannada", "sandalwood", "gujarati", "garba", "bhojpuri", "rajasthani",
        "assamese", "bihu", "kashmiri", "hindustani", "carnatic", "bhajan", "kirtan", "qawwali",
        "sufi", "ghazal", "indian classical", "devotional", "desh", "raga", "arijit", "shreya ghoshal",
        "a.r. rahman", "ar rahman", "lata mangeshkar", "kishore kumar", "sonu nigam", "humane sagar",
        "aseema panda", "sid sriram", "anirudh", "diljit", "ap dhillon", "pritam", "vishal-shekhar"
    )

    fun isRegionalIndianTrack(title: String, artist: String, album: String, genre: String): Boolean {
        val combined = "$title $artist $album $genre".lowercase()
        // Check Devanagari / Odia / Bengali / Tamil / Telugu / Gurmukhi / Kannada / Malayalam / Gujarati Unicode scripts
        for (ch in combined) {
            if (ch in '\u0900'..'\u0D7F') return true
        }
        return regionalIndianKeywords.any { keyword -> combined.contains(keyword) }
    }
}
