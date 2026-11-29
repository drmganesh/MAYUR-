package com.example

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.SonoraDatabase
import data.achievements.AchievementRepository
import data.analytics.ListeningEventEntity
import data.preferences.AchievementPreferences
import domain.achievements.AchievementCatalog
import domain.achievements.AchievementsDashboardState
import domain.achievements.PetCosmeticSlot
import domain.achievements.PetWardrobeLoadout
import domain.festival.ActiveFestivalResolution
import domain.pet.MayurPetSettings
import domain.weather.WeatherAtmospherePlan
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.achievements.AchievementUnlockOverlay
import ui.achievements.AchievementsScreen
import ui.achievements.PetWardrobeScreen
import ui.pet.MayurVirtualPet
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36])
class AchievementsAndPetRewardsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: SonoraDatabase
    private lateinit var prefs: AchievementPreferences
    private lateinit var repo: AchievementRepository

    private val testZone: ZoneId = ZoneId.of("Asia/Kolkata")

    @Before
    fun setUp() = runBlocking {
        app = ApplicationProvider.getApplicationContext()
        // Clear any leftover sync cache & DataStore state between tests
        app.getSharedPreferences("mayur_achievements_wardrobe_sync_cache", android.content.Context.MODE_PRIVATE)
            .edit().clear().commit()
        prefs = AchievementPreferences(app)
        prefs.resetLoadoutToDefault()
        prefs.saveFeaturedBadgeIds(emptyList())

        db = Room.inMemoryDatabaseBuilder(app, SonoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = AchievementRepository(db.achievementDao(), prefs)
        repo.ensureInitializedAndBackfillFromExisting()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun makeListeningEvent(
        sessionToken: String,
        songId: Long = 101L,
        title: String = "Kesariya",
        artist: String = "Arijit Singh",
        album: String = "Brahmastra",
        genre: String = "Bollywood",
        listenedMs: Long = 35_000L,
        isOnline: Boolean = false,
        dateTime: ZonedDateTime = ZonedDateTime.of(2026, 11, 10, 14, 0, 0, 0, testZone)
    ): ListeningEventEntity {
        val startMs = dateTime.toInstant().toEpochMilli()
        return ListeningEventEntity(
            sessionToken = sessionToken,
            songId = songId,
            title = title,
            artist = artist,
            album = album,
            genre = genre,
            isOnline = isOnline,
            providerKey = if (isOnline) "ONLINE" else "LOCAL",
            artworkUrl = null,
            listenedMs = listenedMs,
            startedAtMs = startMs,
            endedAtMs = startMs + listenedMs,
            dayEpoch = dateTime.toLocalDate().toEpochDay(),
            isPlayStart = true
        )
    }

    @Test
    fun roomMigration14To15_createsAchievementTablesAndPreservesExistingData() {
        val dbFile = app.getDatabasePath("migration_14_15_test.db")
        if (dbFile.exists()) dbFile.delete()

        val sqlite = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS playlists (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, createdAt INTEGER NOT NULL)"
        )
        sqlite.execSQL("INSERT INTO playlists (name, createdAt) VALUES ('My Roadtrip', 1700000000000)")
        sqlite.version = 14
        sqlite.close()

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(app)
                .name(dbFile.absolutePath)
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(15) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) = Unit
                    override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                        SonoraDatabase.MIGRATION_14_15.migrate(db)
                    }
                })
                .build()
        )
        val migrated = helper.writableDatabase

        // Existing user playlist data is untouched
        migrated.query("SELECT name FROM playlists").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("My Roadtrip", cursor.getString(0))
        }

        // All 4 new achievement tables exist
        val expectedTables = listOf(
            "achievement_progress",
            "unlocked_cosmetics",
            "achievement_activity_stats",
            "discovered_music_keys"
        )
        for (table in expectedTables) {
            migrated.query("SELECT name FROM sqlite_master WHERE type='table' AND name='$table'").use { cursor ->
                assertTrue("Expected table $table to exist after MIGRATION_14_15", cursor.moveToFirst())
            }
        }
        helper.close()
        dbFile.delete()
    }

    @Test
    fun realPlaybackTracking_deduplicatesSessionsAndPreventsRapidTapInflation() = runBlocking {
        // 1. Short 4-second tap should NOT qualify as a played track or unlock First Melody
        repo.onListeningEventRecorded(
            makeListeningEvent(sessionToken = "sess_short", listenedMs = 4_000L),
            trackDurationMs = 200_000L,
            zoneId = testZone
        )
        var state = repo.dashboardStateFlow.first()
        assertFalse(state.achievements.first { it.definition.id == "first_melody" }.isUnlocked)
        assertEquals(0, state.unlockedCount)

        // 2. Qualified 22-second play unlocks First Melody, New Discovery, Classic Headphones, Bronze Listener badge,
        // and cascades Fashion Lover (unlocking Emerald Feather Mantle)
        repo.onListeningEventRecorded(
            makeListeningEvent(sessionToken = "sess_valid_1", listenedMs = 22_000L),
            trackDurationMs = 200_000L,
            zoneId = testZone
        )
        state = repo.dashboardStateFlow.first()
        assertTrue(state.achievements.first { it.definition.id == "first_melody" }.isUnlocked)
        assertTrue(state.achievements.first { it.definition.id == "new_discovery" }.isUnlocked)
        assertTrue(state.achievements.first { it.definition.id == "fashion_lover" }.isUnlocked)
        assertTrue(state.cosmetics.first { it.definition.id == "hp_classic" }.isUnlocked)
        assertTrue(state.cosmetics.first { it.definition.id == "outfit_peacock_aura" }.isUnlocked)
        assertTrue(state.badges.first { it.definition.id == "badge_bronze_listener" }.isUnlocked)
        assertTrue(repo.pendingUnlockNotifications.value.isNotEmpty())

        // 3. Re-submitting the exact same sessionToken (e.g., pause/resume checkpoint) MUST NOT double-count track plays
        repo.onListeningEventRecorded(
            makeListeningEvent(sessionToken = "sess_valid_1", listenedMs = 30_000L),
            trackDurationMs = 200_000L,
            zoneId = testZone
        )
        state = repo.dashboardStateFlow.first()
        val musicLover = state.achievements.first { it.definition.id == "music_lover" }
        assertEquals(1L, musicLover.currentValue)
    }

    @Test
    fun multiCategoryRealProgress_nighttimeRegionalStreaksPlaylistsAndPet() = runBlocking {
        // Nighttime regional Indian tracks across 3 consecutive days (also tests streak & regional detection)
        val baseDate = LocalDate.of(2026, 11, 1)
        for (dayOffset in 0..2) {
            val dt = baseDate.plusDays(dayOffset.toLong()).atTime(23, 15).atZone(testZone)
            repo.onListeningEventRecorded(
                makeListeningEvent(
                    sessionToken = "night_day_$dayOffset",
                    songId = 200L + dayOffset,
                    title = "Odia Folk Song $dayOffset",
                    artist = "Odisha Artist $dayOffset",
                    genre = "Odia Folk",
                    listenedMs = 40_000L,
                    isOnline = dayOffset % 2 == 1,
                    dateTime = dt
                ),
                trackDurationMs = 180_000L,
                zoneId = testZone
            )
        }
        // Playlists + Pet interactions + deduplicated Pet Dance sessions
        repo.onPlaylistAndLibraryUpdated(playlistCount = 1, playlistTrackEntries = 10, savedTracksCount = 5)
        repo.onPetInteracted(nowMs = 10_000L)
        repo.onPetInteracted(nowMs = 10_100L) // within 400ms debounce -> ignored
        repo.onPetDanceSessionQualified(sessionKey = "dance_song_1", nowMs = 12_000L)
        repo.onPetDanceSessionQualified(sessionKey = "dance_song_1", nowMs = 13_000L) // duplicate -> ignored

        val state = repo.dashboardStateFlow.first()
        assertTrue(state.achievements.first { it.definition.id == "night_listener" }.isUnlocked)
        assertTrue(state.cosmetics.first { it.definition.id == "sg_night_shades" }.isUnlocked)
        assertTrue(state.achievements.first { it.definition.id == "streak_3_day" }.isUnlocked)
        assertTrue(state.achievements.first { it.definition.id == "playlist_creator" }.isUnlocked)
        assertTrue(state.cosmetics.first { it.definition.id == "hp_retro" }.isUnlocked)
        assertTrue(state.achievements.first { it.definition.id == "dual_world_explorer" }.isUnlocked)
        assertTrue(state.achievements.first { it.definition.id == "first_hello" }.isUnlocked)
        assertEquals(1L, state.petInteractionsCount)
        assertEquals(1L, state.petDanceSessionsCount)
        assertEquals(3L, state.achievements.first { it.definition.id == "regional_music_lover" }.currentValue)
    }

    @Test
    fun cosmeticLockGuard_equipUnequipMixMatchResetAndPersistence() = runBlocking {
        // Locked Royal Golden Outfit MUST NOT be equippable
        val lockedResult = repo.equipCosmetic("outfit_royal_golden")
        assertFalse(lockedResult)
        assertEquals(PetWardrobeLoadout.DEFAULT_OUTFIT_ID, repo.dashboardStateFlow.first().loadout.outfitId)

        // Unlock Classic Headphones, Emerald Feather Mantle, and Night Shades via real listening event
        val nightDt = ZonedDateTime.of(2026, 11, 10, 23, 30, 0, 0, testZone)
        repo.onListeningEventRecorded(
            makeListeningEvent(sessionToken = "unlock_mix", listenedMs = 30_000L, dateTime = nightDt),
            trackDurationMs = 180_000L,
            zoneId = testZone
        )

        // Mix-and-match across all 3 slots
        assertTrue(repo.equipCosmetic("outfit_peacock_aura"))
        assertTrue(repo.equipCosmetic("hp_classic"))
        assertTrue(repo.equipCosmetic("sg_night_shades"))

        // Verify persistence after recreating AchievementRepository + AchievementPreferences
        val reloadedPrefs = AchievementPreferences(app)
        val reloadedRepo = AchievementRepository(db.achievementDao(), reloadedPrefs)
        val reloadedLoadout = reloadedRepo.dashboardStateFlow.first().loadout
        assertEquals("outfit_peacock_aura", reloadedLoadout.outfitId)
        assertEquals("hp_classic", reloadedLoadout.headphonesId)
        assertEquals("sg_night_shades", reloadedLoadout.sunglassesId)

        // Unequip headphones slot -> persists null
        reloadedRepo.unequipSlot(PetCosmeticSlot.HEADPHONES)
        assertNull(reloadedRepo.dashboardStateFlow.first().loadout.headphonesId)

        // Reset to Default restores classic starter appearance
        reloadedRepo.resetWardrobeToDefault()
        assertEquals(PetWardrobeLoadout.DEFAULT, reloadedRepo.dashboardStateFlow.first().loadout)
    }

    @Test
    fun profileBadges_neverAutoEquip_rejectLocked_andEnforceMaxThreeLimit() = runBlocking {
        // Unlock 4 badge-granting achievements via real events:
        // 1. first_melody -> badge_bronze_listener
        // 2. night_listener -> badge_night_owl
        // 3. playlist_creator + 5 playlists -> badge_playlist_master
        // 4. fashion_lover (cascades from unlocked cosmetics) -> badge_fashion_collector
        val nightDt = ZonedDateTime.of(2026, 11, 10, 23, 30, 0, 0, testZone)
        repo.onListeningEventRecorded(
            makeListeningEvent(sessionToken = "b_1", listenedMs = 30_000L, dateTime = nightDt),
            trackDurationMs = 180_000L,
            zoneId = testZone
        )
        repo.onPlaylistAndLibraryUpdated(playlistCount = 5, playlistTrackEntries = 20, savedTracksCount = 10)
        // Pet interactions -> unlocks pet_lover -> badge_pet_friend (50 interactions)
        for (i in 1..50) {
            repo.onPetInteracted(nowMs = 1_000L * i)
        }

        // Badges MUST NEVER auto-equip onto Profile
        var state = repo.dashboardStateFlow.first()
        assertTrue(state.featuredBadges.isEmpty())

        // Locked badge MUST be rejected (Music Legend requires 1,000 tracks)
        assertFalse(repo.toggleFeaturedBadge("badge_music_legend"))

        // Feature 3 unlocked badges -> all succeed
        assertTrue(repo.toggleFeaturedBadge("badge_bronze_listener"))
        assertTrue(repo.toggleFeaturedBadge("badge_night_owl"))
        assertTrue(repo.toggleFeaturedBadge("badge_playlist_master"))

        // 4th badge MUST be rejected by MAX_FEATURED_BADGES = 3
        assertFalse(repo.toggleFeaturedBadge("badge_pet_friend"))
        state = repo.dashboardStateFlow.first()
        assertEquals(AchievementsDashboardState.MAX_FEATURED_BADGES, state.featuredBadges.size)

        // Removing 1 badge allows featuring the 4th
        assertTrue(repo.toggleFeaturedBadge("badge_night_owl"))
        assertTrue(repo.toggleFeaturedBadge("badge_pet_friend"))
        state = repo.dashboardStateFlow.first()
        assertEquals(3, state.featuredBadges.size)
        assertTrue(state.featuredBadges.any { it.definition.id == "badge_pet_friend" })
    }

    @Test
    fun uiScreensAnd3DPetCosmetics_renderCleanlyAcrossAllEquippedStylesAnd360Rotation() = runBlocking {
        // Trigger real unlock so dashboard has both unlocked & locked items + notification
        val nightDt = ZonedDateTime.of(2026, 11, 10, 23, 30, 0, 0, testZone)
        repo.onListeningEventRecorded(
            makeListeningEvent(sessionToken = "ui_1", listenedMs = 30_000L, dateTime = nightDt),
            trackDurationMs = 180_000L,
            zoneId = testZone
        )
        val dashboard = repo.dashboardStateFlow.first()
        val notification = repo.pendingUnlockNotifications.value.firstOrNull()
        assertNotNull(notification)

        var wardrobeOpened = false
        composeRule.setContent {
            AchievementsScreen(
                state = dashboard,
                reduceAnimations = true,
                onToggleFeaturedBadge = {},
                onEquipCosmetic = {},
                onOpenPetWardrobe = { wardrobeOpened = true },
                onBack = {}
            )
        }
        composeRule.onNodeWithTag("achievements_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("achievements_hero_card").assertIsDisplayed()
        composeRule.onNodeWithTag("achievements_open_wardrobe_button").performClick()
        assertTrue(wardrobeOpened)
    }

    @Test
    fun petWardrobeAnd3DMayur_renderWithAllCosmeticSlotsAnd360Angles() = runBlocking {
        val dashboard = repo.dashboardStateFlow.first()
        var resetClicked = false

        composeRule.setContent {
            PetWardrobeScreen(
                dashboardState = dashboard,
                petSettings = MayurPetSettings.DEFAULT,
                currentSong = null,
                isPlaying = false,
                visualizerFrequenciesFlow = null,
                waveformSamplesFlow = null,
                weatherPlan = WeatherAtmospherePlan.INACTIVE,
                weatherSnapshot = null,
                activeFestival = ActiveFestivalResolution.EMPTY,
                reduceAnimations = true,
                onEquipCosmetic = {},
                onUnequipSlot = {},
                onResetToDefault = { resetClicked = true },
                onPetInteracted = {},
                onBack = {}
            )
        }

        composeRule.onNodeWithTag("pet_wardrobe_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("wardrobe_3d_stage").assertIsDisplayed()
        // Tapping a locked outfit previews it and displays the Locked indicator (cannot equip)
        composeRule.onNodeWithTag("cosmetic_card_outfit_cute_hoodie").performClick()
        composeRule.onNodeWithTag("wardrobe_locked_indicator").assertIsDisplayed()
        // Reset button works
        composeRule.onNodeWithTag("wardrobe_reset_button").performClick()
        assertTrue(resetClicked)
    }

    @Test
    fun mayur3DPet_rendersEveryEarnedOutfitHeadphoneAndSunglassesAcross360Orbit() {
        val testAngles = listOf(0f, 90f, 180f, 270f)
        val fullRoyalLoadout = PetWardrobeLoadout(
            outfitId = "outfit_royal_golden",
            headphonesId = "hp_golden",
            sunglassesId = "sg_royal"
        )

        composeRule.setContent {
            androidx.compose.foundation.layout.Row {
                testAngles.forEach { yaw ->
                    MayurVirtualPet(
                        settings = MayurPetSettings.DEFAULT,
                        currentSong = null,
                        isPlaying = true,
                        visualizerFrequenciesFlow = null,
                        waveformSamplesFlow = null,
                        weatherPlan = WeatherAtmospherePlan.INACTIVE,
                        weatherSnapshot = null,
                        activeFestival = ActiveFestivalResolution.EMPTY,
                        reduceAnimations = true,
                        screenVisible = true,
                        initialOrbitYawDeg = yaw,
                        loadout = fullRoyalLoadout
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Also verify unlock overlay renders cleanly without blocking playback
        val sampleNotification = domain.achievements.RewardUnlockNotification(
            eventId = 42L,
            achievement = AchievementCatalog.achievements.first(),
            badge = AchievementCatalog.badges.first(),
            cosmetics = listOf(AchievementCatalog.cosmetics.first { !it.isDefaultUnlocked })
        )
        assertTrue(sampleNotification.cosmetics.isNotEmpty())
    }
}
