package ui.recap

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.model.DynamicAppearanceMode
import com.example.model.DynamicColorIntensity
import com.example.model.PlayerStyle
import com.example.model.UserProfile
import data.analytics.ListeningEventEntity
import data.recap.Recap2026Exporter
import data.recap.Recap2026Preferences
import data.recap.Recap2026Repository
import data.recap.RecapExportEngine
import domain.recap.Recap2026Availability
import domain.recap.Recap2026CardType
import domain.recap.Recap2026DesignGenerator
import domain.recap.Recap2026Engine
import domain.recap.Recap2026ExportState
import domain.recap.Recap2026Snapshot
import domain.recap.Recap2026UiState
import domain.recap.RecapAvailabilityWindow
import domain.recap.RecapCardAspectRatio
import domain.recap.RecapListeningPeriod
import domain.recap.RecapSongStat
import domain.recap.RecapVideoAspectRatio
import domain.recap.RecapVideoExportConfig
import domain.recap.RecapVideoFps
import domain.recap.RecapVideoResolution
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ui.profile.UserProfileSheet
import ui.theme.DynamicColorPalette
import ui.theme.HomeThemeMode
import ui.theme.editorialColorsFor
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Recap2026Test {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private val testZone: ZoneId = ZoneId.of("Asia/Kolkata")

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("mayur_recap_2026_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    private fun epochAt(
        year: Int,
        month: Int,
        day: Int,
        hour: Int = 12,
        minute: Int = 0,
        zoneId: ZoneId = testZone
    ): Long = LocalDateTime.of(year, month, day, hour, minute)
        .atZone(zoneId)
        .toInstant()
        .toEpochMilli()

    private fun makeEvent(
        sessionToken: String,
        songId: Long,
        title: String,
        artist: String,
        album: String = "",
        genre: String = "",
        isOnline: Boolean = false,
        providerKey: String = if (isOnline) "jiosaavn" else "local",
        artworkUrl: String? = null,
        listenedMs: Long = 180_000L,
        startedAtMs: Long,
        endedAtMs: Long = startedAtMs + listenedMs,
        isPlayStart: Boolean = true
    ): ListeningEventEntity {
        val dayEpoch = java.time.Instant.ofEpochMilli(endedAtMs).atZone(testZone).toLocalDate().toEpochDay()
        return ListeningEventEntity(
            sessionToken = sessionToken,
            songId = songId,
            title = title,
            artist = artist,
            album = album,
            genre = genre,
            isOnline = isOnline,
            providerKey = providerKey,
            artworkUrl = artworkUrl,
            listenedMs = listenedMs,
            startedAtMs = startedAtMs,
            endedAtMs = endedAtMs,
            dayEpoch = dayEpoch,
            isPlayStart = isPlayStart
        )
    }

    private fun sampleRichHistory(): List<ListeningEventEntity> = listOf(
        // Pre-2026 baseline artist ("Old Artist")
        makeEvent(
            sessionToken = "pre_1", songId = 900L, title = "Old Track", artist = "Old Artist",
            album = "Archive", genre = "Pop", listenedMs = 120_000L,
            startedAtMs = epochAt(2025, 11, 10, 18, 0)
        ),
        // Repeat song #1 (offline + online metadata variation merged!)
        makeEvent(
            sessionToken = "s1", songId = 1L, title = "Midnight Echo", artist = "Nova Vega",
            album = "Starlight", genre = "Electronic", isOnline = false, listenedMs = 200_000L,
            startedAtMs = epochAt(2026, 2, 14, 23, 0)
        ),
        makeEvent(
            sessionToken = "s2", songId = 1001L, title = "Midnight Echo (feat. Sol)", artist = "Nova Vega feat. Sol",
            album = "Starlight", genre = "Electronic", isOnline = true, listenedMs = 210_000L,
            startedAtMs = epochAt(2026, 2, 14, 23, 4)
        ),
        makeEvent(
            sessionToken = "s3", songId = 1L, title = "midnight echo", artist = "Nova Vega",
            album = "Starlight", genre = "Electronic", isOnline = false, listenedMs = 190_000L,
            startedAtMs = epochAt(2026, 6, 20, 22, 30)
        ),
        makeEvent(
            sessionToken = "s4", songId = 1L, title = "Midnight Echo", artist = "Nova Vega",
            album = "Starlight", genre = "Electronic", isOnline = false, listenedMs = 180_000L,
            startedAtMs = epochAt(2026, 10, 5, 23, 10)
        ),
        makeEvent(
            sessionToken = "s5", songId = 1L, title = "Midnight Echo", artist = "Nova Vega",
            album = "Starlight", genre = "Electronic", isOnline = false, listenedMs = 180_000L,
            startedAtMs = epochAt(2026, 10, 5, 23, 15)
        ),
        // Returning artist from 2025 + second album
        makeEvent(
            sessionToken = "s6", songId = 2L, title = "Golden Hour", artist = "Old Artist",
            album = "Warm Horizon", genre = "Indie", isOnline = true, listenedMs = 180_000L,
            startedAtMs = epochAt(2026, 10, 5, 23, 20)
        ),
        makeEvent(
            sessionToken = "s7", songId = 3L, title = "Paper Planes", artist = "Aria Lin",
            album = "Skyward", genre = "Pop", isOnline = true, listenedMs = 150_000L,
            startedAtMs = epochAt(2026, 10, 5, 23, 26)
        ),
        makeEvent(
            sessionToken = "s8", songId = 4L, title = "Velvet Rain", artist = "Echoes of Rain",
            album = "Monsoon", genre = "Ambient", isOnline = false, listenedMs = 160_000L,
            startedAtMs = epochAt(2026, 11, 2, 23, 40)
        )
    )

    // --- 1. Date & Availability Window Tests ---

    @Test
    fun availabilityWindow_respectsExactDec23ToDec31Boundaries() {
        assertEquals(RecapAvailabilityWindow.BEFORE_WINDOW, Recap2026Availability.windowFor(LocalDate.of(2026, 12, 22)))
        assertEquals(RecapAvailabilityWindow.ACTIVE_WINDOW, Recap2026Availability.windowFor(LocalDate.of(2026, 12, 23)))
        assertEquals(RecapAvailabilityWindow.ACTIVE_WINDOW, Recap2026Availability.windowFor(LocalDate.of(2026, 12, 27)))
        assertEquals(RecapAvailabilityWindow.ACTIVE_WINDOW, Recap2026Availability.windowFor(LocalDate.of(2026, 12, 31)))
        assertEquals(RecapAvailabilityWindow.AFTER_WINDOW, Recap2026Availability.windowFor(LocalDate.of(2027, 1, 1)))
    }

    @Test
    fun availabilityPopupAndLibraryEntry_enforceDismissCompleteIntroAndPreservation() {
        val activeDay = LocalDate.of(2026, 12, 23)
        val afterDay = LocalDate.of(2027, 1, 2)
        val beforeDay = LocalDate.of(2026, 12, 22)

        assertTrue(Recap2026Availability.shouldShowAutoPopup(activeDay, true, false, false, false))
        assertFalse(Recap2026Availability.shouldShowAutoPopup(activeDay, false, false, false, false))
        assertFalse(Recap2026Availability.shouldShowAutoPopup(activeDay, true, true, false, false))
        assertFalse(Recap2026Availability.shouldShowAutoPopup(activeDay, true, false, true, false))
        assertFalse(Recap2026Availability.shouldShowAutoPopup(activeDay, true, false, false, true))
        assertFalse(Recap2026Availability.shouldShowAutoPopup(afterDay, true, false, false, false))
        assertFalse(Recap2026Availability.shouldShowAutoPopup(beforeDay, true, false, false, false))

        assertTrue(Recap2026Availability.shouldShowLibraryEntry(activeDay, false))
        assertTrue(Recap2026Availability.shouldShowLibraryEntry(afterDay, true))
        assertFalse(Recap2026Availability.shouldShowLibraryEntry(afterDay, false))
        assertFalse(Recap2026Availability.shouldShowLibraryEntry(beforeDay, true))
    }

    @Test
    fun availabilityWindow_respectsLocalDeviceTimezone() {
        // 2026-12-22 20:00 UTC is 2026-12-23 01:30 in Asia/Kolkata (+05:30)
        val utcEpoch = LocalDateTime.of(2026, 12, 22, 20, 0)
            .atZone(ZoneId.of("UTC")).toInstant().toEpochMilli()
        assertEquals(RecapAvailabilityWindow.BEFORE_WINDOW, Recap2026Availability.windowFor(utcEpoch, ZoneId.of("UTC")))
        assertEquals(RecapAvailabilityWindow.ACTIVE_WINDOW, Recap2026Availability.windowFor(utcEpoch, ZoneId.of("Asia/Kolkata")))
    }

    // --- 2. Engine Accuracy, Deduplication, Normalization & Edge Cases ---

    @Test
    fun engine_deduplicatesRowsMergesCheckpointsAndExcludesShortSessions() {
        val base = epochAt(2026, 5, 10, 14, 0)
        val dup = makeEvent("sess_a", 10L, "Song A", "Artist A", album = "Al", genre = "Rock", listenedMs = 40_000L, startedAtMs = base)
        val events = listOf(
            dup,
            dup.copy(id = 999L),
            makeEvent("sess_a", 10L, "Song A", "Artist A", album = "Al", genre = "Rock", listenedMs = 60_000L, startedAtMs = base + 40_000L, isPlayStart = false),
            makeEvent("sess_short", 11L, "Accidental Skip", "Skipper", listenedMs = 7_000L, startedAtMs = base + 120_000L),
            makeEvent("sess_zero", 12L, "Zero", "Zero", listenedMs = 0L, startedAtMs = base + 130_000L),
            makeEvent("sess_2025", 13L, "Last Year", "Oldie", listenedMs = 200_000L, startedAtMs = epochAt(2025, 12, 31, 23, 0))
        )

        val snapshot = Recap2026Engine.generate(events, zoneId = testZone)
        assertTrue(snapshot.isEligible)
        assertEquals(100_000L, snapshot.totalListeningMs)
        assertEquals(1, snapshot.totalTracksPlayed)
        assertEquals(1, snapshot.uniqueTracksPlayed)
        assertEquals("Song A", snapshot.mostPlayedSong?.title)
        assertNull(snapshot.mostReplayedSong)
    }

    @Test
    fun engine_mergesOfflineAndOnlineMetadataAndCalculatesAllMetrics() {
        val snapshot = Recap2026Engine.generate(sampleRichHistory(), zoneId = testZone)
        assertTrue(snapshot.isEligible)
        assertEquals(8, snapshot.totalTracksPlayed)
        assertEquals(4, snapshot.uniqueTracksPlayed)
        assertEquals(4, snapshot.uniqueArtistsCount)
        assertEquals(3, snapshot.newArtistsDiscoveredCount)
        assertTrue(snapshot.hasPre2026Baseline)
        assertEquals(1_450_000L, snapshot.totalListeningMs)
        assertEquals(910_000L, snapshot.offlineListeningMs)
        assertEquals(540_000L, snapshot.onlineListeningMs)

        assertEquals("Midnight Echo", snapshot.mostPlayedSong?.title)
        assertEquals(5, snapshot.mostPlayedSong?.playCount)
        assertEquals(960_000L, snapshot.mostPlayedSong?.listenedMs)
        assertEquals("Midnight Echo", snapshot.mostReplayedSong?.title)

        assertEquals("Nova Vega", snapshot.mostListenedArtist?.name)
        assertEquals("Starlight", snapshot.favouriteAlbum?.title)
        assertEquals("Electronic", snapshot.topGenres.firstOrNull()?.label)
        assertNotNull(snapshot.favouriteMood)
        assertEquals(RecapListeningPeriod.LATE_NIGHT, snapshot.favouritePeriod)
        assertEquals("2026-10-05", snapshot.mostActiveDay?.isoDate)
        assertEquals(10, snapshot.peakMonth?.monthNumber)
        assertEquals(690_000L, snapshot.longestSessionMs)
        assertEquals("replay_architect", snapshot.personality.id)
        assertEquals("The Repeat Master", snapshot.personality.title)
        assertEquals(10, snapshot.availableSlides.size)
        assertFalse(snapshot.isHistoryIncomplete)
    }

    @Test
    fun engine_emptyAndIneligibleHistory_returnsNoFabricatedData() {
        val empty = Recap2026Engine.generate(emptyList(), zoneId = testZone)
        assertFalse(empty.isEligible)
        assertEquals(0L, empty.totalListeningMs)
        assertTrue(empty.topSongs.isEmpty())
        assertTrue(empty.topArtists.isEmpty())
        assertTrue(empty.topAlbums.isEmpty())
        assertTrue(empty.topGenres.isEmpty())
        assertNull(empty.favouriteMood)
        assertNull(empty.mostReplayedSong)

        val tooShort = Recap2026Engine.generate(
            listOf(makeEvent("t1", 1L, "Brief", "Artist", listenedMs = 15_000L, startedAtMs = epochAt(2026, 8, 1, 10, 0))),
            zoneId = testZone
        )
        assertFalse(tooShort.isEligible)
        assertEquals(15_000L, tooShort.totalListeningMs)
    }

    @Test
    fun engine_missingGenreAndShortCoverage_hidesGenresMoodAndFlagsIncomplete() {
        val events = listOf(
            makeEvent("u1", 1L, "No Tag 1", "Indie Act", album = "Unknown", genre = "Unknown Genre", listenedMs = 120_000L, startedAtMs = epochAt(2026, 12, 1, 9, 0)),
            makeEvent("u2", 2L, "No Tag 2", "Indie Act", album = "", genre = "", listenedMs = 120_000L, startedAtMs = epochAt(2026, 12, 2, 9, 0))
        )
        val snapshot = Recap2026Engine.generate(events, zoneId = testZone)
        assertTrue(snapshot.isEligible)
        assertTrue(snapshot.topGenres.isEmpty())
        assertNull(snapshot.favouriteMood)
        assertTrue(snapshot.topAlbums.isEmpty())
        assertTrue(snapshot.isHistoryIncomplete)
        assertTrue(snapshot.historyCoverageNote.contains("lack genre", ignoreCase = true))
    }

    // --- 3. Personalization, Determinism, Contrast & JSON Round-Trip ---

    @Test
    fun engine_differentUsersGetDistinctRecaps_sameHistoryIsDeterministicAndRoundTripsJson() {
        val nightHistory = sampleRichHistory()
        val morningHistory = listOf(
            makeEvent("m1", 21L, "Sunrise Hymn", "Dawn Trio", album = "First Light", genre = "Classical", listenedMs = 240_000L, startedAtMs = epochAt(2026, 3, 2, 7, 15)),
            makeEvent("m2", 22L, "Morning Tea", "Acoustic Soul", album = "Quiet Room", genre = "Acoustic", listenedMs = 240_000L, startedAtMs = epochAt(2026, 4, 8, 8, 0))
        )

        val nightA = Recap2026Engine.generate(nightHistory, nowMs = 1000L, zoneId = testZone)
        val nightB = Recap2026Engine.generate(nightHistory, nowMs = 1000L, zoneId = testZone)
        val morning = Recap2026Engine.generate(morningHistory, nowMs = 1000L, zoneId = testZone)

        assertEquals(nightA.signature, nightB.signature)
        assertEquals(nightA.visualIdentity, nightB.visualIdentity)
        assertNotEquals(nightA.signature, morning.signature)
        assertNotEquals(nightA.personality.id, morning.personality.id)
        assertNotEquals(nightA.mostPlayedSong?.title, morning.mostPlayedSong?.title)

        val id = nightA.visualIdentity
        assertTrue(Recap2026DesignGenerator.contrastRatio(id.accentColorArgb, id.surfaceDeepArgb) >= 4.5)
        assertTrue(Recap2026DesignGenerator.contrastRatio(id.textSecondaryArgb, id.surfaceDeepArgb) >= 5.0)

        val decoded = Recap2026Snapshot.fromJsonString(nightA.toJsonString())
        assertNotNull(decoded)
        assertEquals(nightA.signature, decoded?.signature)
        assertEquals(nightA.totalListeningMs, decoded?.totalListeningMs)
        assertEquals(nightA.topSongs, decoded?.topSongs)
        assertEquals(nightA.personality, decoded?.personality)
        assertEquals(nightA.visualIdentity, decoded?.visualIdentity)
    }

    // --- 4. Preferences & Repository Caching / Post-Window Preservation ---

    @Test
    fun repository_cachesBySignature_persistsDismissal_preservesAfterDec31_andClearsOnReset() = runBlocking {
        val prefs = Recap2026Preferences(context)
        var currentNow = epochAt(2026, 12, 23, 10, 0)
        val repo = Recap2026Repository(
            context,
            prefs,
            clockMs = { currentNow },
            zoneIdProvider = { testZone },
            artworkColorExtractor = { null }
        )
        val history = sampleRichHistory()

        val first = repo.computeUiState(history) as Recap2026UiState.Ready
        assertTrue(first.showPopup)
        assertTrue(first.showLibraryEntry)
        assertEquals(RecapAvailabilityWindow.ACTIVE_WINDOW, first.window)

        repo.dismissPopup()
        val afterDismiss = repo.computeUiState(history) as Recap2026UiState.Ready
        assertFalse(afterDismiss.showPopup)
        assertTrue(afterDismiss.showLibraryEntry)

        currentNow = epochAt(2027, 1, 5, 10, 0)
        val afterYear = repo.computeUiState(emptyList()) as Recap2026UiState.Ready
        assertEquals(RecapAvailabilityWindow.AFTER_WINDOW, afterYear.window)
        assertFalse(afterYear.showPopup)
        assertTrue(afterYear.showLibraryEntry)
        assertEquals(first.snapshot.signature, afterYear.snapshot.signature)

        repo.clearForHistoryReset()
        val resetState = repo.computeUiState(emptyList())
        assertTrue(resetState is Recap2026UiState.NotEligible)
    }

    // --- 5. Responsive Card Rendering (Templates A-F x 3 Aspect Ratios) & Video Config ---

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun exporter_rendersAllSixTemplatesAcrossAllThreeAspectRatios_andBuildsNativeShareChooser() {
        val exporter = Recap2026Exporter(context)
        val snapshot = Recap2026Engine.generate(sampleRichHistory(), zoneId = testZone)

        val previewDimensions = mapOf(
            RecapCardAspectRatio.VERTICAL_9_16 to (270 to 480),
            RecapCardAspectRatio.SQUARE_1_1 to (320 to 320),
            RecapCardAspectRatio.LANDSCAPE_16_9 to (480 to 270)
        )

        Recap2026CardType.entries.forEach { cardType ->
            RecapCardAspectRatio.entries.forEach { ratio ->
                val (w, h) = previewDimensions.getValue(ratio)
                val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                exporter.drawRecapCard(canvas, w, h, snapshot, cardType, artwork = null, phase = 0.5f)
                val cornerPixel = bitmap.getPixel(8, 8)
                val centerPixel = bitmap.getPixel(w / 2, h / 2)
                assertNotEquals("Card $cardType ($ratio) should not be blank transparent", 0, cornerPixel)
                assertTrue("Card $cardType ($ratio) should render visible content", cornerPixel != centerPixel || centerPixel != 0)
                bitmap.recycle()
            }
        }

        // Video config resolution & aspect ratio mapping
        val v480 = RecapVideoExportConfig(RecapVideoAspectRatio.VERTICAL_9_16, RecapVideoResolution.P480, RecapVideoFps.FPS_30)
        assertEquals(480, v480.widthPx)
        assertEquals(854, v480.heightPx)

        val h1080 = RecapVideoExportConfig(RecapVideoAspectRatio.LANDSCAPE_16_9, RecapVideoResolution.P1080, RecapVideoFps.FPS_60)
        assertEquals(1920, h1080.widthPx)
        assertEquals(1080, h1080.heightPx)
        assertTrue(h1080.bitrateBps > RecapVideoResolution.P1080.bitrateBps)

        // Safe FPS fallback never throws even without hardware H.264 encoder
        val resolvedFps = exporter.resolveSupportedFps(1080, 1920, RecapVideoFps.FPS_60)
        assertTrue(resolvedFps == RecapVideoFps.FPS_30 || resolvedFps == RecapVideoFps.FPS_60)

        val sampleUri = Uri.parse("content://media/external/images/media/42")
        val chooser = exporter.buildShareIntent(sampleUri, "image/png", "My 2026 Recap")
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertTrue((chooser.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        @Suppress("DEPRECATION")
        val target = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertNotNull(target)
        assertEquals(Intent.ACTION_SEND, target?.action)
        assertEquals("image/png", target?.type)
        assertEquals("My 2026 Recap", target?.getStringExtra(Intent.EXTRA_TEXT))
        @Suppress("DEPRECATION")
        assertEquals(sampleUri, target?.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
    }

    // --- 6. Compose UI Flows ---

    @Test
    fun popupDialog_displaysRealStats_andTriggersDiscoverAndLater() {
        val snapshot = Recap2026Engine.generate(sampleRichHistory(), zoneId = testZone)
        var discovered = false
        var dismissed = false

        composeRule.setContent {
            Recap2026PopupDialog(
                snapshot = snapshot,
                reduceAnimations = true,
                onDiscover = { discovered = true },
                onDismiss = { dismissed = true }
            )
        }

        composeRule.onNodeWithTag("recap_2026_popup").assertIsDisplayed()
        composeRule.onNodeWithText("Your 2026\nMusic Recap Is Ready").assertIsDisplayed()
        composeRule.onNodeWithTag("recap_popup_discover_button").performClick()
        assertTrue(discovered)
        composeRule.onNodeWithTag("recap_popup_later_button").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun openingScene_displaysIdentityAndSkipsImmediately() {
        val snapshot = Recap2026Engine.generate(sampleRichHistory(), zoneId = testZone)
        var began = false
        var skipped = false

        composeRule.setContent {
            Recap2026OpeningScene(
                snapshot = snapshot,
                reduceAnimations = true,
                onBeginStory = { began = true },
                onSkip = { skipped = true }
            )
        }

        composeRule.onNodeWithTag("recap_opening_scene").assertIsDisplayed()
        composeRule.onNodeWithText("Built for ${snapshot.personality.title}").assertIsDisplayed()
        composeRule.onNodeWithTag("recap_skip_intro_button").performClick()
        assertTrue(skipped)
        composeRule.onNodeWithTag("recap_begin_story_button").performClick()
        assertTrue(began)
    }

    @Test
    fun storyScreen_runsFullTenChapterJourney_finalSharing_andConfigurableExports() {
        val snapshot = Recap2026Engine.generate(sampleRichHistory(), zoneId = testZone)
        var playedSong: RecapSongStat? = null
        var savedPlaylist = false
        var completed = false
        var exportedCardType: Recap2026CardType? = null
        var exportedCardRatio: RecapCardAspectRatio? = null
        var exportedVideoConfig: RecapVideoExportConfig? = null

        val fakeExporter = object : RecapExportEngine {
            override suspend fun exportCardImage(
                snapshot: Recap2026Snapshot,
                cardType: Recap2026CardType,
                aspectRatio: RecapCardAspectRatio,
                isCancelled: AtomicBoolean,
                onState: (Recap2026ExportState) -> Unit
            ): Recap2026ExportState {
                exportedCardType = cardType
                exportedCardRatio = aspectRatio
                val done = Recap2026ExportState.Success(
                    contentUriString = "content://media/external/images/media/101",
                    displayName = "MAYUR_2026_${cardType.fileSlug}_${aspectRatio.fileSlug}.png",
                    mimeType = "image/png",
                    isVideo = false,
                    fileSizeBytes = 2048L
                )
                onState(done)
                return done
            }

            override suspend fun exportRecapVideo(
                snapshot: Recap2026Snapshot,
                config: RecapVideoExportConfig,
                isCancelled: AtomicBoolean,
                onState: (Recap2026ExportState) -> Unit
            ): Recap2026ExportState {
                exportedVideoConfig = config
                val done = Recap2026ExportState.Success(
                    contentUriString = "content://media/external/video/media/202",
                    displayName = "MAYUR_2026_Recap_${config.resolution.label}.mp4",
                    mimeType = "video/mp4",
                    isVideo = true,
                    fileSizeBytes = 4096L
                )
                onState(done)
                return done
            }

            override fun buildShareIntent(contentUri: Uri, mimeType: String, shareCaption: String): Intent =
                Intent(Intent.ACTION_CHOOSER)
        }

        composeRule.setContent {
            Recap2026StoryScreen(
                uiState = Recap2026UiState.Ready(
                    snapshot = snapshot,
                    window = RecapAvailabilityWindow.ACTIVE_WINDOW,
                    showPopup = false,
                    showLibraryEntry = true
                ),
                reduceAnimations = true,
                isAudioPlaying = false,
                activeSongTitle = null,
                activeSongArtist = null,
                playlistSaved = false,
                statusMessage = null,
                onPlaySong = { playedSong = it },
                onTogglePlayPause = {},
                onSavePlaylist = { savedPlaylist = true },
                onClearStatusMessage = {},
                onMarkCompleted = { completed = true },
                onBack = {},
                exportEngineOverride = fakeExporter
            )
        }

        // Starts at Opening Scene -> Skip Intro into Story 01
        composeRule.onNodeWithTag("recap_opening_scene").assertIsDisplayed()
        composeRule.onNodeWithTag("recap_skip_intro_button").performClick()

        // Story 01: Year in Music + Pause toggle
        composeRule.onNodeWithTag("recap_slide_year_in_music").assertIsDisplayed()
        composeRule.onNodeWithTag("recap_pause_resume_button").performClick()
        composeRule.onNodeWithText("Paused").assertIsDisplayed()
        composeRule.onNodeWithTag("recap_pause_resume_button").performClick()

        // Story 02: Musical Identity
        composeRule.onNodeWithTag("recap_next_slide_button").performClick()
        composeRule.onNodeWithTag("recap_slide_musical_identity").assertIsDisplayed()

        // Story 03: Top Songs -> tap #1 song triggers playback callback (no auto-play!)
        composeRule.onNodeWithTag("recap_next_slide_button").performClick()
        composeRule.onNodeWithTag("recap_slide_top_songs").assertIsDisplayed()
        composeRule.onNodeWithTag("recap_top_song_0").performScrollTo().performClick()
        assertEquals("Midnight Echo", playedSong?.title)

        // Advance through Stories 04..10
        composeRule.onNodeWithTag("recap_next_slide_button").performClick()
        composeRule.onNodeWithTag("recap_slide_number_one_song").assertIsDisplayed()
        composeRule.onNodeWithTag("recap_next_slide_button").performClick()
        composeRule.onNodeWithTag("recap_slide_favourite_artist").assertIsDisplayed()
        composeRule.onNodeWithTag("recap_next_slide_button").performClick()
        composeRule.onNodeWithTag("recap_slide_music_universe").assertIsDisplayed()
        composeRule.onNodeWithTag("recap_next_slide_button").performClick()
        composeRule.onNodeWithTag("recap_slide_listening_timeline").assertIsDisplayed()
        composeRule.onNodeWithTag("recap_next_slide_button").performClick()
        composeRule.onNodeWithTag("recap_slide_listening_personality").assertIsDisplayed()
        composeRule.onNodeWithTag("recap_next_slide_button").performClick()
        composeRule.onNodeWithTag("recap_slide_musical_moments").assertIsDisplayed()
        composeRule.onNodeWithTag("recap_next_slide_button").performClick()

        // Story 10: Finale
        composeRule.onNodeWithTag("recap_slide_finale").assertIsDisplayed()
        assertTrue(completed)
        composeRule.onNodeWithTag("recap_save_playlist_button").performScrollTo().performClick()
        assertTrue(savedPlaylist)

        // Open dedicated Final Sharing Screen
        composeRule.onNodeWithTag("recap_summary_share_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("recap_final_sharing_screen").assertIsDisplayed()

        // Share complete recap -> opens Share Sheet -> select Template A + 16:9 -> export card
        composeRule.onNodeWithTag("recap_final_share_complete_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("recap_share_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("recap_card_chip_music_identity").performScrollTo().performClick()
        composeRule.onNodeWithTag("recap_card_ratio_16x9").performScrollTo().performClick()
        composeRule.onNodeWithTag("recap_export_card_button").performScrollTo().performClick()
        assertEquals(Recap2026CardType.IDENTITY, exportedCardType)
        assertEquals(RecapCardAspectRatio.LANDSCAPE_16_9, exportedCardRatio)
        composeRule.onNodeWithTag("recap_export_success_card").performScrollTo().assertIsDisplayed()

        // Reset -> configure 16:9 / 1080p / 60 FPS video -> export
        composeRule.onNodeWithTag("recap_export_another_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("recap_video_ratio_16x9").performScrollTo().performClick()
        composeRule.onNodeWithTag("recap_video_res_1080p").performScrollTo().performClick()
        composeRule.onNodeWithTag("recap_video_fps_60").performScrollTo().performClick()
        composeRule.onNodeWithTag("recap_export_video_button").performScrollTo().performClick()
        assertEquals(RecapVideoAspectRatio.LANDSCAPE_16_9, exportedVideoConfig?.aspectRatio)
        assertEquals(RecapVideoResolution.P1080, exportedVideoConfig?.resolution)
        assertEquals(RecapVideoFps.FPS_60, exportedVideoConfig?.fps)
        composeRule.onNodeWithTag("recap_native_share_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun userProfileSheet_showsRecapEntryOnlyWhenEnabled() {
        var opened = false
        val colors = editorialColorsFor(
            mode = HomeThemeMode.FIXED_LAVENDER,
            customAccentArgb = null,
            dynamicPalette = DynamicColorPalette.default()
        )
        val showEntry = androidx.compose.runtime.mutableStateOf(true)

        composeRule.setContent {
            UserProfileSheet(
                userProfile = UserProfile(displayName = "Listener"),
                colors = colors,
                appearanceMode = DynamicAppearanceMode.FOLLOW_ALBUM_ART,
                colorIntensity = DynamicColorIntensity.BALANCED,
                playerStyle = PlayerStyle.DEFAULT,
                reduceAnimations = true,
                onDismiss = {},
                onPickPhotoUri = {},
                onRemovePhoto = {},
                onSaveProfileDetails = { _, _ -> },
                onToggleReduceAnimations = {},
                onOpenDynamicColors = {},
                onOpenPlayerStyles = {},
                onOpenSettings = {},
                showRecap2026Entry = showEntry.value,
                onOpenRecap2026 = { opened = true }
            )
        }

        composeRule.onNodeWithTag("profile_recap_2026_row").performScrollTo().performClick()
        assertTrue(opened)

        composeRule.runOnUiThread { showEntry.value = false }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("profile_recap_2026_row").fetchSemanticsNodes().size)
    }
}
