package data.achievements

import data.analytics.ListeningEventEntity
import data.preferences.AchievementPreferences
import data.preferences.AchievementUserCustomization
import domain.achievements.AchievementCatalog
import domain.achievements.AchievementMetricType
import domain.achievements.AchievementWithProgress
import domain.achievements.AchievementsDashboardState
import domain.achievements.BadgeWithStatus
import domain.achievements.CosmeticWithStatus
import domain.achievements.PetCosmeticSlot
import domain.achievements.PetWardrobeLoadout
import domain.achievements.RewardUnlockNotification
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicLong

/**
 * Event-driven Achievements, Profile Badges & Virtual Pet Rewards repository.
 *
 * - Runs all SQLite and DataStore mutations off the main thread under a single-writer mutex.
 * - Deduplicates track plays per [ListeningEventEntity.sessionToken] so repeated play/pause taps
 *   never inflate track counts.
 * - Strictly blocks equipping locked cosmetics and enforces the 3-badge showcase limit.
 */
class AchievementRepository(
    private val dao: AchievementDao,
    private val preferences: AchievementPreferences,
    private val onAchievementFirstUnlocked: ((achievementId: String, category: String) -> Unit)? = null
) {
    private val evaluationMutex = Mutex()
    private val notificationIdGen = AtomicLong(1L)

    // Accumulates measured active ms per active playback session token so checkpoints work cleanly.
    private val sessionAccumulatedMs = LinkedHashMap<String, Long>(64, 0.75f, true)
    private var lastPetInteractionAtMs: Long = 0L

    private val _pendingUnlockNotifications = MutableStateFlow<List<RewardUnlockNotification>>(emptyList())
    val pendingUnlockNotifications: StateFlow<List<RewardUnlockNotification>> =
        _pendingUnlockNotifications.asStateFlow()

    val customizationFlow: Flow<AchievementUserCustomization> = preferences.customizationFlow

    val dashboardStateFlow: Flow<AchievementsDashboardState> = combine(
        dao.getAllAchievementProgressFlow(),
        dao.getAllUnlockedCosmeticsFlow(),
        dao.getActivityStatsFlow(),
        preferences.customizationFlow
    ) { progressRows, unlockedCosmeticRows, statsRow, customization ->
        buildDashboardState(
            progressRows = progressRows,
            unlockedCosmeticRows = unlockedCosmeticRows,
            stats = statsRow ?: AchievementActivityStatsEntity(),
            customization = customization
        )
    }

    /**
     * Ensures starter cosmetics are persisted and synchronizes any pre-existing historical
     * Room data (listening events, playlists, saved tracks) on first upgrade without fabricating progress.
     */
    suspend fun ensureInitializedAndBackfillFromExisting(
        existingEvents: List<ListeningEventEntity> = emptyList(),
        playlistCount: Int = 0,
        playlistTrackEntries: Int = 0,
        savedTracksCount: Int = 0
    ) = withContext(Dispatchers.IO) {
        evaluationMutex.withLock {
            val now = System.currentTimeMillis()
            val starterRows = AchievementCatalog.defaultUnlockedCosmeticIds.map { id ->
                UnlockedCosmeticEntity(
                    cosmeticId = id,
                    unlockedAtMs = now,
                    unlockedByAchievementId = null
                )
            }
            dao.insertUnlockedCosmeticsIgnore(starterRows)

            val existingStats = dao.getActivityStatsOnce()
            if (existingStats == null) {
                var seeded = AchievementActivityStatsEntity(
                    maxPlaylistsCreated = playlistCount.coerceAtLeast(0),
                    maxPlaylistTrackEntries = playlistTrackEntries.coerceAtLeast(0),
                    maxSavedLibraryTracks = savedTracksCount.coerceAtLeast(0),
                    updatedAtMs = now
                )
                if (existingEvents.isNotEmpty()) {
                    seeded = foldHistoricalEventsLocked(seeded, existingEvents, now)
                }
                dao.upsertActivityStats(seeded)
                // Silent backfill evaluation so existing users receive deserved credit without flooding popups.
                evaluateAndPersistLocked(seeded, now, emitNotifications = false)
            } else {
                // Ensure progress rows exist for all catalog items (e.g., after future catalog additions).
                val mergedStats = existingStats.copy(
                    maxPlaylistsCreated = maxOf(existingStats.maxPlaylistsCreated, playlistCount),
                    maxPlaylistTrackEntries = maxOf(existingStats.maxPlaylistTrackEntries, playlistTrackEntries),
                    maxSavedLibraryTracks = maxOf(existingStats.maxSavedLibraryTracks, savedTracksCount)
                )
                if (mergedStats != existingStats) {
                    dao.upsertActivityStats(mergedStats)
                }
                evaluateAndPersistLocked(mergedStats, now, emitNotifications = false)
            }
        }
    }

    /**
     * Processes a real measured listening interval from [data.analytics.ListeningAnalyticsRepository].
     * Enforces meaningful active listening thresholds so rapid play/pause taps do not count as plays.
     */
    suspend fun onListeningEventRecorded(
        event: ListeningEventEntity,
        trackDurationMs: Long = 0L,
        zoneId: ZoneId = ZoneId.systemDefault()
    ) = withContext(Dispatchers.IO) {
        if (event.listenedMs < 1_000L) return@withContext
        evaluationMutex.withLock {
            val now = event.endedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
            var stats = dao.getActivityStatsOnce() ?: AchievementActivityStatsEntity()

            // 1. Always accumulate genuine measured active listening duration
            val nextTotalMs = stats.totalListeningMs + event.listenedMs
            val dayEpoch = event.dayEpoch
            val currentDayMs = if (stats.currentDayEpochForDailyMs == dayEpoch) {
                stats.currentDayListeningMs + event.listenedMs
            } else {
                event.listenedMs
            }
            val bestDayMs = maxOf(stats.bestSingleDayListeningMs, currentDayMs)

            // 2. Determine whether this playback session has reached the qualified track play threshold.
            // Short tracks (<30s) qualify at 50% duration (min 3s); normal tracks qualify at >=15s.
            val qualifyThresholdMs = if (trackDurationMs in 1L..29_999L) {
                (trackDurationMs / 2L).coerceAtLeast(3_000L)
            } else {
                QUALIFIED_TRACK_LISTEN_MS
            }

            val token = event.sessionToken.ifBlank { "${event.songId}:${event.startedAtMs}" }
            val priorSessionMs = sessionAccumulatedMs[token] ?: 0L
            val updatedSessionMs = priorSessionMs + event.listenedMs
            sessionAccumulatedMs[token] = updatedSessionMs
            if (sessionAccumulatedMs.size > 128) {
                val oldestKey = sessionAccumulatedMs.keys.firstOrNull()
                if (oldestKey != null) sessionAccumulatedMs.remove(oldestKey)
            }

            val countedTokens = parseTokenSet(stats.recentCountedPlayTokensCsv)
            val newlyQualifiedPlay = updatedSessionMs >= qualifyThresholdMs && !countedTokens.contains(token)

            var qualifiedTracksPlayed = stats.qualifiedTracksPlayed
            var nightSessions = stats.nightListeningSessions
            var earlyBirdSessions = stats.earlyBirdSessions
            var weekendMask = stats.weekendDaysMask
            var currentStreak = stats.currentStreakDays
            var longestStreak = stats.longestStreakDays
            var lastActiveDay = stats.lastActiveEpochDay
            var playedOffline = stats.playedOffline
            var playedOnline = stats.playedOnline

            val discoveredKeys = mutableListOf<DiscoveredMusicKeyEntity>()

            if (newlyQualifiedPlay) {
                countedTokens.add(token)
                qualifiedTracksPlayed += 1L

                if (event.isOnline) playedOnline = true else playedOffline = true

                // Time-of-day & calendar day analysis
                val zoned = Instant.ofEpochMilli(event.startedAtMs.takeIf { it > 0L } ?: now).atZone(zoneId)
                val hour = zoned.hour
                if (hour >= 22 || hour < 5) {
                    nightSessions += 1L
                }
                if (hour in 5..7) {
                    earlyBirdSessions += 1L
                }
                when (zoned.dayOfWeek) {
                    DayOfWeek.SATURDAY -> weekendMask = weekendMask or 1
                    DayOfWeek.SUNDAY -> weekendMask = weekendMask or 2
                    else -> Unit
                }

                // Active day & consecutive streak update
                discoveredKeys += DiscoveredMusicKeyEntity(
                    keyType = DiscoveredMusicKeyEntity.TYPE_ACTIVE_DAY,
                    normalizedKey = dayEpoch.toString(),
                    firstSeenAtMs = now
                )
                if (lastActiveDay < 0L) {
                    currentStreak = 1
                    lastActiveDay = dayEpoch
                } else if (dayEpoch == lastActiveDay + 1L) {
                    currentStreak += 1
                    lastActiveDay = dayEpoch
                } else if (dayEpoch > lastActiveDay + 1L) {
                    currentStreak = 1
                    lastActiveDay = dayEpoch
                }
                if (currentStreak > longestStreak) {
                    longestStreak = currentStreak
                }

                // Unique track, artist, genre, album, and regional Indian music keys
                val trackKey = buildTrackDiscoveryKey(event.songId, event.title, event.artist)
                if (trackKey.isNotEmpty()) {
                    discoveredKeys += DiscoveredMusicKeyEntity(
                        keyType = DiscoveredMusicKeyEntity.TYPE_TRACK,
                        normalizedKey = trackKey,
                        firstSeenAtMs = now
                    )
                }
                val artistKey = normalizeDiscoveryKey(event.artist)
                if (artistKey.isNotEmpty() && artistKey != "unknown artist" && artistKey != "unknown") {
                    discoveredKeys += DiscoveredMusicKeyEntity(
                        keyType = DiscoveredMusicKeyEntity.TYPE_ARTIST,
                        normalizedKey = artistKey,
                        firstSeenAtMs = now
                    )
                }
                val genreKey = normalizeDiscoveryKey(event.genre)
                if (genreKey.isNotEmpty() && genreKey != "unknown" && genreKey != "other") {
                    discoveredKeys += DiscoveredMusicKeyEntity(
                        keyType = DiscoveredMusicKeyEntity.TYPE_GENRE,
                        normalizedKey = genreKey,
                        firstSeenAtMs = now
                    )
                }
                val albumKey = normalizeDiscoveryKey(event.album)
                if (albumKey.isNotEmpty() && albumKey != "unknown album" && albumKey != "unknown") {
                    discoveredKeys += DiscoveredMusicKeyEntity(
                        keyType = DiscoveredMusicKeyEntity.TYPE_ALBUM,
                        normalizedKey = albumKey,
                        firstSeenAtMs = now
                    )
                }
                if (AchievementCatalog.isRegionalIndianTrack(event.title, event.artist, event.album, event.genre)) {
                    discoveredKeys += DiscoveredMusicKeyEntity(
                        keyType = DiscoveredMusicKeyEntity.TYPE_REGIONAL_TRACK,
                        normalizedKey = trackKey.ifEmpty { "${event.songId}" },
                        firstSeenAtMs = now
                    )
                }
            }

            if (discoveredKeys.isNotEmpty()) {
                dao.insertDiscoveredKeysIgnore(discoveredKeys)
            }
            val distinctDaysCount = dao.countDiscoveredKeys(DiscoveredMusicKeyEntity.TYPE_ACTIVE_DAY)

            stats = stats.copy(
                qualifiedTracksPlayed = qualifiedTracksPlayed,
                totalListeningMs = nextTotalMs,
                nightListeningSessions = nightSessions,
                earlyBirdSessions = earlyBirdSessions,
                weekendDaysMask = weekendMask,
                currentStreakDays = currentStreak,
                longestStreakDays = longestStreak,
                lastActiveEpochDay = lastActiveDay,
                distinctDaysCount = distinctDaysCount,
                bestSingleDayListeningMs = bestDayMs,
                currentDayEpochForDailyMs = dayEpoch,
                currentDayListeningMs = currentDayMs,
                playedOffline = playedOffline,
                playedOnline = playedOnline,
                recentCountedPlayTokensCsv = serializeTokenSet(countedTokens),
                updatedAtMs = now
            )

            dao.upsertActivityStats(stats)
            evaluateAndPersistLocked(stats, now, emitNotifications = true)
        }
    }

    /**
     * Evaluates Playlist Collection and Personal Library achievements whenever playlists or saved tracks change.
     */
    suspend fun onPlaylistAndLibraryUpdated(
        playlistCount: Int,
        playlistTrackEntries: Int,
        savedTracksCount: Int
    ) = withContext(Dispatchers.IO) {
        evaluationMutex.withLock {
            val now = System.currentTimeMillis()
            val current = dao.getActivityStatsOnce() ?: AchievementActivityStatsEntity()
            val updated = current.copy(
                maxPlaylistsCreated = maxOf(current.maxPlaylistsCreated, playlistCount.coerceAtLeast(0)),
                maxPlaylistTrackEntries = maxOf(current.maxPlaylistTrackEntries, playlistTrackEntries.coerceAtLeast(0)),
                maxSavedLibraryTracks = maxOf(current.maxSavedLibraryTracks, savedTracksCount.coerceAtLeast(0)),
                updatedAtMs = now
            )
            if (updated.maxPlaylistsCreated == current.maxPlaylistsCreated &&
                updated.maxPlaylistTrackEntries == current.maxPlaylistTrackEntries &&
                updated.maxSavedLibraryTracks == current.maxSavedLibraryTracks
            ) {
                return@withLock
            }
            dao.upsertActivityStats(updated)
            evaluateAndPersistLocked(updated, now, emitNotifications = true)
        }
    }

    /**
     * Records a genuine user interaction with the 3D virtual pet Mayur (debounced slightly to avoid spam).
     */
    suspend fun onPetInteracted(nowMs: Long = System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        evaluationMutex.withLock {
            if (nowMs - lastPetInteractionAtMs < 400L) return@withLock
            lastPetInteractionAtMs = nowMs
            val current = dao.getActivityStatsOnce() ?: AchievementActivityStatsEntity()
            val updated = current.copy(
                petInteractionsCount = current.petInteractionsCount + 1L,
                updatedAtMs = nowMs
            )
            dao.upsertActivityStats(updated)
            evaluateAndPersistLocked(updated, nowMs, emitNotifications = true)
        }
    }

    /**
     * Records a music dance session with Mayur, deduplicated by [sessionKey] so pausing/resuming
     * the same track does not double-count.
     */
    suspend fun onPetDanceSessionQualified(
        sessionKey: String,
        nowMs: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        if (sessionKey.isBlank()) return@withContext
        evaluationMutex.withLock {
            val current = dao.getActivityStatsOnce() ?: AchievementActivityStatsEntity()
            val counted = parseTokenSet(current.recentCountedDanceTokensCsv)
            if (counted.contains(sessionKey)) return@withLock
            counted.add(sessionKey)
            val updated = current.copy(
                petDanceSessionsCount = current.petDanceSessionsCount + 1L,
                recentCountedDanceTokensCsv = serializeTokenSet(counted),
                updatedAtMs = nowMs
            )
            dao.upsertActivityStats(updated)
            evaluateAndPersistLocked(updated, nowMs, emitNotifications = true)
        }
    }

    /**
     * Equips a cosmetic item strictly if it is unlocked (starter or earned).
     * Returns `true` if equipped, `false` if locked or invalid.
     */
    suspend fun equipCosmetic(cosmeticId: String): Boolean = withContext(Dispatchers.IO) {
        val definition = AchievementCatalog.cosmeticsById[cosmeticId] ?: return@withContext false
        val unlockedIds = getUnlockedCosmeticIdsOnce()
        if (!unlockedIds.contains(cosmeticId)) {
            return@withContext false
        }
        val current = preferences.getInitialCustomization().loadout
        val updated = when (definition.slot) {
            PetCosmeticSlot.OUTFIT -> current.copy(outfitId = cosmeticId)
            PetCosmeticSlot.HEADPHONES -> current.copy(headphonesId = cosmeticId)
            PetCosmeticSlot.SUNGLASSES -> current.copy(sunglassesId = cosmeticId)
        }
        preferences.saveLoadout(updated)
        true
    }

    /**
     * Unequips the specified cosmetic slot.
     */
    suspend fun unequipSlot(slot: PetCosmeticSlot) = withContext(Dispatchers.IO) {
        val current = preferences.getInitialCustomization().loadout
        val updated = when (slot) {
            PetCosmeticSlot.OUTFIT -> current.copy(outfitId = null)
            PetCosmeticSlot.HEADPHONES -> current.copy(headphonesId = null)
            PetCosmeticSlot.SUNGLASSES -> current.copy(sunglassesId = null)
        }
        preferences.saveLoadout(updated)
    }

    /**
     * Resets Mayur's wardrobe back to the default classic appearance.
     */
    suspend fun resetWardrobeToDefault(): PetWardrobeLoadout = withContext(Dispatchers.IO) {
        preferences.resetLoadoutToDefault()
    }

    /**
     * Toggles a badge in the user's Profile Header featured badges (strictly unlocked badges only, max 3).
     * Returns `true` if the operation succeeded, `false` if locked or already at the 3-badge limit.
     */
    suspend fun toggleFeaturedBadge(badgeId: String): Boolean = withContext(Dispatchers.IO) {
        val badgeDef = AchievementCatalog.badgesById[badgeId] ?: return@withContext false
        val progressMap = dao.getAllAchievementProgressOnce().associateBy { it.achievementId }
        val isUnlocked = progressMap[badgeDef.achievementId]?.isUnlocked == true
        if (!isUnlocked) return@withContext false

        val current = preferences.getInitialCustomization().featuredBadgeIds.toMutableList()
        if (current.contains(badgeId)) {
            current.remove(badgeId)
            preferences.saveFeaturedBadgeIds(current)
            return@withContext true
        }
        if (current.size >= AchievementsDashboardState.MAX_FEATURED_BADGES) {
            return@withContext false
        }
        current.add(badgeId)
        preferences.saveFeaturedBadgeIds(current)
        true
    }

    fun dismissUnlockNotification(eventId: Long) {
        _pendingUnlockNotifications.update { queue -> queue.filterNot { it.eventId == eventId } }
    }

    suspend fun getUnlockedCosmeticIdsOnce(): Set<String> {
        val persisted = dao.getAllUnlockedCosmeticsOnce().map { it.cosmeticId }.toSet()
        return persisted + AchievementCatalog.defaultUnlockedCosmeticIds
    }

    // -------------------------------------------------------------------------
    // INTERNAL EVALUATION ENGINE
    // -------------------------------------------------------------------------

    private suspend fun evaluateAndPersistLocked(
        stats: AchievementActivityStatsEntity,
        nowMs: Long,
        emitNotifications: Boolean
    ) {
        val uniqueTracks = dao.countDiscoveredKeys(DiscoveredMusicKeyEntity.TYPE_TRACK).toLong()
        val uniqueArtists = dao.countDiscoveredKeys(DiscoveredMusicKeyEntity.TYPE_ARTIST).toLong()
        val uniqueGenres = dao.countDiscoveredKeys(DiscoveredMusicKeyEntity.TYPE_GENRE).toLong()
        val uniqueAlbums = dao.countDiscoveredKeys(DiscoveredMusicKeyEntity.TYPE_ALBUM).toLong()
        val regionalTracks = dao.countDiscoveredKeys(DiscoveredMusicKeyEntity.TYPE_REGIONAL_TRACK).toLong()
        val distinctDays = maxOf(
            stats.distinctDaysCount.toLong(),
            dao.countDiscoveredKeys(DiscoveredMusicKeyEntity.TYPE_ACTIVE_DAY).toLong()
        )

        val progressMap = dao.getAllAchievementProgressOnce()
            .associateBy { it.achievementId }
            .toMutableMap()

        val unlockedCosmetics = dao.getAllUnlockedCosmeticsOnce()
            .map { it.cosmeticId }
            .toMutableSet()
        unlockedCosmetics.addAll(AchievementCatalog.defaultUnlockedCosmeticIds)

        val newlyUnlockedNotifications = mutableListOf<RewardUnlockNotification>()
        val newCosmeticEntities = mutableListOf<UnlockedCosmeticEntity>()

        // Up to 3 passes so cascading meta-achievements (Fashion Lover -> Style Collector -> Royal Peacock -> Completionist)
        // evaluate cleanly in one transaction.
        for (pass in 0 until 3) {
            var unlockedAnyInPass = false
            val earnedCosmetics = unlockedCosmetics.filterNot { it in AchievementCatalog.defaultUnlockedCosmeticIds }
            val earnedOutfits = earnedCosmetics.count {
                AchievementCatalog.cosmeticsById[it]?.slot == PetCosmeticSlot.OUTFIT
            }
            val earnedHeadphones = earnedCosmetics.count {
                AchievementCatalog.cosmeticsById[it]?.slot == PetCosmeticSlot.HEADPHONES
            }
            val earnedSunglasses = earnedCosmetics.count {
                AchievementCatalog.cosmeticsById[it]?.slot == PetCosmeticSlot.SUNGLASSES
            }
            val completeSetProgress = (if (earnedOutfits > 0) 1L else 0L) +
                (if (earnedHeadphones > 0) 1L else 0L) +
                (if (earnedSunglasses > 0) 1L else 0L)
            val totalUnlockedCount = progressMap.values.count { it.isUnlocked }.toLong()

            for (def in AchievementCatalog.achievements) {
                val metricValue = when (def.metricType) {
                    AchievementMetricType.QUALIFIED_TRACKS_PLAYED -> stats.qualifiedTracksPlayed
                    AchievementMetricType.TOTAL_LISTENING_MINUTES -> stats.totalListeningMs / 60_000L
                    AchievementMetricType.NIGHT_LISTENING_SESSIONS -> stats.nightListeningSessions
                    AchievementMetricType.EARLY_BIRD_SESSIONS -> stats.earlyBirdSessions
                    AchievementMetricType.WEEKEND_BOTH_DAYS -> Integer.bitCount(stats.weekendDaysMask and 0b11).toLong()
                    AchievementMetricType.DISTINCT_LISTENING_DAYS -> distinctDays
                    AchievementMetricType.CURRENT_OR_LONGEST_STREAK_DAYS ->
                        maxOf(stats.currentStreakDays, stats.longestStreakDays).toLong()
                    AchievementMetricType.UNIQUE_TRACKS_DISCOVERED -> uniqueTracks
                    AchievementMetricType.UNIQUE_ARTISTS_DISCOVERED -> uniqueArtists
                    AchievementMetricType.UNIQUE_GENRES_DISCOVERED -> uniqueGenres
                    AchievementMetricType.UNIQUE_ALBUMS_DISCOVERED -> uniqueAlbums
                    AchievementMetricType.REGIONAL_INDIAN_TRACKS_DISCOVERED -> regionalTracks
                    AchievementMetricType.DUAL_MODE_OFFLINE_ONLINE ->
                        (if (stats.playedOffline) 1L else 0L) + (if (stats.playedOnline) 1L else 0L)
                    AchievementMetricType.BEST_SINGLE_DAY_MINUTES -> stats.bestSingleDayListeningMs / 60_000L
                    AchievementMetricType.PLAYLISTS_CREATED -> stats.maxPlaylistsCreated.toLong()
                    AchievementMetricType.PLAYLIST_TRACK_ENTRIES -> stats.maxPlaylistTrackEntries.toLong()
                    AchievementMetricType.SAVED_LIBRARY_TRACKS -> stats.maxSavedLibraryTracks.toLong()
                    AchievementMetricType.PET_INTERACTIONS -> stats.petInteractionsCount
                    AchievementMetricType.PET_DANCE_SESSIONS -> stats.petDanceSessionsCount
                    AchievementMetricType.EARNED_COSMETICS_UNLOCKED -> earnedCosmetics.size.toLong()
                    AchievementMetricType.COMPLETE_EARNED_COSMETIC_SET -> completeSetProgress
                    AchievementMetricType.TOTAL_ACHIEVEMENTS_UNLOCKED -> totalUnlockedCount
                }

                val existing = progressMap[def.id]
                val wasUnlocked = existing?.isUnlocked == true
                val effectiveValue = maxOf(existing?.currentValue ?: 0L, metricValue)
                val nowUnlocked = wasUnlocked || effectiveValue >= def.targetValue
                val unlockedAt = when {
                    wasUnlocked -> existing?.unlockedAtMs ?: nowMs
                    nowUnlocked -> nowMs
                    else -> 0L
                }

                progressMap[def.id] = AchievementProgressEntity(
                    achievementId = def.id,
                    currentValue = effectiveValue,
                    targetValue = def.targetValue,
                    isUnlocked = nowUnlocked,
                    unlockedAtMs = unlockedAt,
                    updatedAtMs = nowMs
                )

                if (nowUnlocked && !wasUnlocked) {
                    unlockedAnyInPass = true
                    val rewardCosmeticDefs = def.rewardCosmeticIds.mapNotNull { cosmeticId ->
                        AchievementCatalog.cosmeticsById[cosmeticId]
                    }
                    rewardCosmeticDefs.forEach { cosmetic ->
                        if (unlockedCosmetics.add(cosmetic.id)) {
                            newCosmeticEntities += UnlockedCosmeticEntity(
                                cosmeticId = cosmetic.id,
                                unlockedAtMs = nowMs,
                                unlockedByAchievementId = def.id
                            )
                        }
                    }
                    if (emitNotifications) {
                        onAchievementFirstUnlocked?.invoke(def.id, def.category.name.lowercase())
                        newlyUnlockedNotifications += RewardUnlockNotification(
                            eventId = notificationIdGen.getAndIncrement(),
                            achievement = def,
                            badge = def.rewardBadgeId?.let { AchievementCatalog.badgesById[it] },
                            cosmetics = rewardCosmeticDefs
                        )
                    }
                }
            }

            if (!unlockedAnyInPass) break
        }

        dao.upsertAchievementProgress(progressMap.values.toList())
        if (newCosmeticEntities.isNotEmpty()) {
            dao.insertUnlockedCosmeticsIgnore(newCosmeticEntities)
        }
        if (newlyUnlockedNotifications.isNotEmpty()) {
            _pendingUnlockNotifications.update { current ->
                (current + newlyUnlockedNotifications).takeLast(6)
            }
        }
    }

    private suspend fun foldHistoricalEventsLocked(
        base: AchievementActivityStatsEntity,
        events: List<ListeningEventEntity>,
        nowMs: Long
    ): AchievementActivityStatsEntity {
        val zone = ZoneId.systemDefault()
        val sessionTotals = mutableMapOf<String, Long>()
        val dayTotals = mutableMapOf<Long, Long>()
        val keys = mutableListOf<DiscoveredMusicKeyEntity>()

        var totalMs = 0L
        var playedOffline = base.playedOffline
        var playedOnline = base.playedOnline
        var nightSessions = 0L
        var earlyBirdSessions = 0L
        var weekendMask = 0
        val countedSessions = LinkedHashSet<String>()
        val activeDays = sortedSetOf<Long>()

        for (e in events.sortedBy { it.startedAtMs }) {
            if (e.listenedMs < 1_000L) continue
            totalMs += e.listenedMs
            dayTotals[e.dayEpoch] = (dayTotals[e.dayEpoch] ?: 0L) + e.listenedMs

            val token = e.sessionToken.ifBlank { "${e.songId}:${e.startedAtMs}" }
            val nextSessionMs = (sessionTotals[token] ?: 0L) + e.listenedMs
            sessionTotals[token] = nextSessionMs

            if (nextSessionMs >= QUALIFIED_TRACK_LISTEN_MS && countedSessions.add(token)) {
                if (e.isOnline) playedOnline = true else playedOffline = true
                activeDays.add(e.dayEpoch)
                keys += DiscoveredMusicKeyEntity(DiscoveredMusicKeyEntity.TYPE_ACTIVE_DAY, e.dayEpoch.toString(), e.endedAtMs)

                val zoned = Instant.ofEpochMilli(e.startedAtMs.takeIf { it > 0L } ?: nowMs).atZone(zone)
                if (zoned.hour >= 22 || zoned.hour < 5) nightSessions++
                if (zoned.hour in 5..7) earlyBirdSessions++
                when (zoned.dayOfWeek) {
                    DayOfWeek.SATURDAY -> weekendMask = weekendMask or 1
                    DayOfWeek.SUNDAY -> weekendMask = weekendMask or 2
                    else -> Unit
                }

                val trackKey = buildTrackDiscoveryKey(e.songId, e.title, e.artist)
                if (trackKey.isNotEmpty()) {
                    keys += DiscoveredMusicKeyEntity(DiscoveredMusicKeyEntity.TYPE_TRACK, trackKey, e.endedAtMs)
                }
                val artistKey = normalizeDiscoveryKey(e.artist)
                if (artistKey.isNotEmpty() && artistKey != "unknown artist" && artistKey != "unknown") {
                    keys += DiscoveredMusicKeyEntity(DiscoveredMusicKeyEntity.TYPE_ARTIST, artistKey, e.endedAtMs)
                }
                val genreKey = normalizeDiscoveryKey(e.genre)
                if (genreKey.isNotEmpty() && genreKey != "unknown" && genreKey != "other") {
                    keys += DiscoveredMusicKeyEntity(DiscoveredMusicKeyEntity.TYPE_GENRE, genreKey, e.endedAtMs)
                }
                val albumKey = normalizeDiscoveryKey(e.album)
                if (albumKey.isNotEmpty() && albumKey != "unknown album" && albumKey != "unknown") {
                    keys += DiscoveredMusicKeyEntity(DiscoveredMusicKeyEntity.TYPE_ALBUM, albumKey, e.endedAtMs)
                }
                if (AchievementCatalog.isRegionalIndianTrack(e.title, e.artist, e.album, e.genre)) {
                    keys += DiscoveredMusicKeyEntity(
                        DiscoveredMusicKeyEntity.TYPE_REGIONAL_TRACK,
                        trackKey.ifEmpty { "${e.songId}" },
                        e.endedAtMs
                    )
                }
            }
        }

        if (keys.isNotEmpty()) {
            dao.insertDiscoveredKeysIgnore(keys)
        }

        // Compute longest & trailing streak from sorted active days
        var currentStreak = 0
        var longestStreak = 0
        var prevDay = Long.MIN_VALUE
        for (d in activeDays) {
            currentStreak = if (prevDay != Long.MIN_VALUE && d == prevDay + 1L) currentStreak + 1 else 1
            if (currentStreak > longestStreak) longestStreak = currentStreak
            prevDay = d
        }

        return base.copy(
            qualifiedTracksPlayed = countedSessions.size.toLong(),
            totalListeningMs = totalMs,
            nightListeningSessions = nightSessions,
            earlyBirdSessions = earlyBirdSessions,
            weekendDaysMask = weekendMask,
            currentStreakDays = currentStreak,
            longestStreakDays = longestStreak,
            lastActiveEpochDay = activeDays.lastOrNull() ?: -1L,
            distinctDaysCount = activeDays.size,
            bestSingleDayListeningMs = dayTotals.values.maxOrNull() ?: 0L,
            playedOffline = playedOffline,
            playedOnline = playedOnline,
            recentCountedPlayTokensCsv = serializeTokenSet(countedSessions),
            updatedAtMs = nowMs
        )
    }

    private fun buildDashboardState(
        progressRows: List<AchievementProgressEntity>,
        unlockedCosmeticRows: List<UnlockedCosmeticEntity>,
        stats: AchievementActivityStatsEntity,
        customization: AchievementUserCustomization
    ): AchievementsDashboardState {
        val progressById = progressRows.associateBy { it.achievementId }
        val unlockedCosmeticMap = unlockedCosmeticRows.associateBy { it.cosmeticId }
        val unlockedCosmeticIds = unlockedCosmeticMap.keys + AchievementCatalog.defaultUnlockedCosmeticIds

        val achievementsList = AchievementCatalog.achievements.map { def ->
            val row = progressById[def.id]
            AchievementWithProgress(
                definition = def,
                currentValue = row?.currentValue ?: 0L,
                isUnlocked = row?.isUnlocked == true,
                unlockedAtMs = row?.unlockedAtMs ?: 0L,
                rewardCosmetics = def.rewardCosmeticIds.mapNotNull { AchievementCatalog.cosmeticsById[it] },
                rewardBadge = def.rewardBadgeId?.let { AchievementCatalog.badgesById[it] }
            )
        }

        val unlockedCount = achievementsList.count { it.isUnlocked }
        val totalCount = achievementsList.size
        val completionPercent = if (totalCount > 0) {
            ((unlockedCount * 100f) / totalCount.toFloat()).toInt().coerceIn(0, 100)
        } else {
            0
        }

        val totalXp = achievementsList.filter { it.isUnlocked }.sumOf { it.definition.xpPoints }
        val rank = AchievementCatalog.resolveRank(totalXp)

        val recentlyUnlocked = achievementsList
            .filter { it.isUnlocked && it.unlockedAtMs > 0L }
            .maxByOrNull { it.unlockedAtMs }

        val nextAchievement = achievementsList
            .filterNot { it.isUnlocked }
            .sortedWith(
                compareByDescending<AchievementWithProgress> { it.progressFraction }
                    .thenBy { it.definition.targetValue }
            )
            .firstOrNull()

        val featuredSet = customization.featuredBadgeIds.toSet()
        val badgesList = AchievementCatalog.badges.map { badgeDef ->
            val achDef = AchievementCatalog.achievementsById[badgeDef.achievementId]
            val achRow = progressById[badgeDef.achievementId]
            val isUnlocked = achRow?.isUnlocked == true
            BadgeWithStatus(
                definition = badgeDef,
                achievementTitle = achDef?.title ?: badgeDef.name,
                achievementDescription = achDef?.description ?: badgeDef.subtitle,
                isUnlocked = isUnlocked,
                unlockedAtMs = achRow?.unlockedAtMs ?: 0L,
                isFeatured = isUnlocked && featuredSet.contains(badgeDef.id)
            )
        }
        val featuredBadgesOrdered = customization.featuredBadgeIds.mapNotNull { id ->
            badgesList.firstOrNull { it.definition.id == id && it.isUnlocked }
        }.take(AchievementsDashboardState.MAX_FEATURED_BADGES)

        // Ensure loadout only equips unlocked cosmetics
        val safeLoadout = PetWardrobeLoadout(
            outfitId = customization.loadout.outfitId?.takeIf { unlockedCosmeticIds.contains(it) },
            headphonesId = customization.loadout.headphonesId?.takeIf { unlockedCosmeticIds.contains(it) },
            sunglassesId = customization.loadout.sunglassesId?.takeIf { unlockedCosmeticIds.contains(it) }
        )

        val cosmeticsList = AchievementCatalog.cosmetics.map { cosmeticDef ->
            val isUnlocked = unlockedCosmeticIds.contains(cosmeticDef.id)
            val isEquipped = when (cosmeticDef.slot) {
                PetCosmeticSlot.OUTFIT -> safeLoadout.outfitId == cosmeticDef.id
                PetCosmeticSlot.HEADPHONES -> safeLoadout.headphonesId == cosmeticDef.id
                PetCosmeticSlot.SUNGLASSES -> safeLoadout.sunglassesId == cosmeticDef.id
            }
            val unlockReqLabel = if (cosmeticDef.isDefaultUnlocked) {
                "Included with Mayur"
            } else {
                val ach = cosmeticDef.unlockAchievementId?.let { AchievementCatalog.achievementsById[it] }
                if (ach != null) "Unlock \"${ach.title}\" (${ach.requirementText})" else "Complete achievement"
            }
            CosmeticWithStatus(
                definition = cosmeticDef,
                isUnlocked = isUnlocked,
                isEquipped = isEquipped,
                unlockedAtMs = unlockedCosmeticMap[cosmeticDef.id]?.unlockedAtMs ?: 0L,
                unlockRequirementLabel = unlockReqLabel
            )
        }

        return AchievementsDashboardState(
            achievements = achievementsList,
            badges = badgesList,
            cosmetics = cosmeticsList,
            loadout = safeLoadout,
            featuredBadges = featuredBadgesOrdered,
            unlockedCount = unlockedCount,
            totalCount = totalCount,
            completionPercent = completionPercent,
            rank = rank,
            recentlyUnlocked = recentlyUnlocked,
            nextAchievement = nextAchievement,
            currentStreakDays = stats.currentStreakDays,
            longestStreakDays = stats.longestStreakDays,
            totalListeningMinutes = stats.totalListeningMs / 60_000L,
            petInteractionsCount = stats.petInteractionsCount,
            petDanceSessionsCount = stats.petDanceSessionsCount,
            unlockedCosmeticsCount = cosmeticsList.count { it.isUnlocked },
            totalCosmeticsCount = cosmeticsList.size
        )
    }

    private fun parseTokenSet(csv: String): LinkedHashSet<String> {
        val set = LinkedHashSet<String>()
        if (csv.isNotBlank()) {
            csv.split('|').forEach { part ->
                val trimmed = part.trim()
                if (trimmed.isNotEmpty()) set.add(trimmed)
            }
        }
        return set
    }

    private fun serializeTokenSet(set: LinkedHashSet<String>): String {
        val bounded = if (set.size > MAX_RECENT_TOKENS) {
            set.toList().takeLast(MAX_RECENT_TOKENS)
        } else {
            set.toList()
        }
        return bounded.joinToString("|")
    }

    private fun normalizeDiscoveryKey(raw: String): String =
        raw.trim().lowercase().replace(Regex("\\s+"), " ")

    private fun buildTrackDiscoveryKey(songId: Long, title: String, artist: String): String {
        val normTitle = normalizeDiscoveryKey(title)
        val normArtist = normalizeDiscoveryKey(artist)
        return when {
            normTitle.isNotEmpty() && normArtist.isNotEmpty() -> "$normTitle::$normArtist"
            normTitle.isNotEmpty() -> normTitle
            songId != 0L -> "id:$songId"
            else -> ""
        }
    }

    companion object {
        /** Minimum active listening duration in ms for a normal track play to count toward achievements. */
        const val QUALIFIED_TRACK_LISTEN_MS = 15_000L
        private const val MAX_RECENT_TOKENS = 64
    }
}
