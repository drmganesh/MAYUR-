package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.net.Uri
import android.support.v4.media.MediaMetadataCompat
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import com.example.data.SonoraDatabase
import com.example.model.RepeatMode
import com.example.model.Song
import com.example.service.SonoraMusicService
import com.example.service.SonoraNotificationManager
import data.cache.CacheManagementPreferences
import data.network.InternetActivityProtectionController
import data.online.NetworkConnectivityMonitor
import data.playlistimport.PlaylistImportWorker
import data.preferences.AmbientMoviesPreferences
import data.preferences.AppUpdatePreferences
import data.preferences.DownloadPreferences
import data.preferences.FestivalAtmospherePreferences
import data.preferences.HqAudioPreferences
import data.preferences.InternetActivityProtectionPreferences
import data.preferences.LyricsPreferences
import data.preferences.PlaybackLifecyclePreferences
import data.preferences.VideoAccountPreferences
import domain.video.OnlineVideoItem
import domain.video.ProviderAuthState
import domain.video.VideoSearchFilter
import domain.video.VideoSearchUiState
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import ui.theme.DynamicColorPalette
import ui.theme.HomeThemeMode
import ui.theme.editorialColorsFor
import ui.video.onlineVideoSearchLazyContent
import util.LocalTokenCipher

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MayurCrashAuditRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        InternetActivityProtectionController.initialize(context)
        InternetActivityProtectionController.onAppForegrounded(context)
    }

    @Test
    fun allNinePreviouslyUnprotectedDataStores_recoverGracefullyFromCorruptProtoFiles() = runBlocking {
        val datastoreDir = File(context.filesDir, "datastore").apply { mkdirs() }
        val corruptBytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x7F, 0x00, 0xAB.toByte(), 0xCD.toByte())
        val names = listOf(
            "sonora_cache_management_prefs",
            "mayur_ambient_movies_prefs",
            "sonora_app_update_prefs",
            "sonora_download_prefs",
            "sonora_festival_atmosphere_prefs",
            "mayur_hq_audio_prefs",
            "mayur_internet_protection_prefs",
            "sonora_lyrics_preferences",
            "sonora_playback_lifecycle_prefs"
        )
        names.forEach { name ->
            File(datastoreDir, "$name.preferences_pb").writeBytes(corruptBytes)
        }

        assertNotNull(CacheManagementPreferences(context).settingsFlow.first())
        assertNotNull(AmbientMoviesPreferences(context).settingsFlow.first())
        assertNotNull(AppUpdatePreferences(context).stateFlow.first())
        assertNotNull(DownloadPreferences(context).locationConfigFlow.first())
        assertNotNull(FestivalAtmospherePreferences(context).settingsFlow.first())
        assertNotNull(HqAudioPreferences(context).settingsFlow.first())
        assertTrue(InternetActivityProtectionPreferences(context).persistedStopInternetWhenClosedFlow.first())
        assertNotNull(LyricsPreferences(context).appearanceFlow.first())
        assertNotNull(PlaybackLifecyclePreferences(context).backgroundSettingsFlow.first())
    }

    @Test
    fun mediaSessionMetadata_usesCompactSingleBitmapBelowBinderLimit() {
        val controller = Robolectric.buildService(SonoraMusicService::class.java).create()
        val service = controller.get()
        try {
            val testSong = Song(
                id = 9001L,
                title = "Spatial Test Track",
                artist = "Mayur Artist",
                album = "Stability Album",
                albumId = 100L,
                durationMs = 215_000L,
                uri = Uri.parse("content://media/external/audio/media/9001"),
                dataPath = "/storage/emulated/0/Music/spatial_test.flac",
                mimeType = "audio/flac",
                sizeBytes = 12_345_678L
            )
            service.notificationManager.updateNotification(
                song = testSong,
                isPlaying = true,
                isShuffle = false,
                repeatMode = RepeatMode.OFF,
                deviceName = "Headphones"
            )
            ShadowLooper.idleMainLooper()
            Thread.sleep(100L)
            ShadowLooper.idleMainLooper()

            val metadata = service.mediaSession?.controller?.metadata
                ?: service.notificationManager.lastPublishedMetadata
            assertNotNull("Expected MediaMetadataCompat to be published", metadata)

            val albumArt: Bitmap? = metadata?.getBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART)
            val duplicatedArt: Bitmap? = metadata?.getBitmap(MediaMetadataCompat.METADATA_KEY_ART)
            val duplicatedDisplayIcon: Bitmap? = metadata?.getBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON)

            assertNull("METADATA_KEY_ART must not duplicate bitmap over Binder IPC", duplicatedArt)
            assertNull("METADATA_KEY_DISPLAY_ICON must not duplicate bitmap over Binder IPC", duplicatedDisplayIcon)
            if (albumArt != null) {
                assertTrue("Album art width must be <= 256px", albumArt.width <= 256)
                assertTrue("Album art height must be <= 256px", albumArt.height <= 256)
                assertTrue("Bitmap allocation must remain well below 1MB Binder ceiling", albumArt.allocationByteCount <= 300_000)
            }
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun notificationManager_handlesUninitializedAudioEngineAndUnattachedServiceWithoutCrash() {
        val bareService = SonoraMusicService()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        try {
            val manager = SonoraNotificationManager(bareService, scope)
            assertFalse("AudioEngine should not be initialized on bare service", bareService.isAudioEngineInitialized)
            manager.updatePlaybackState(
                isPlaying = true,
                positionMs = 10_000L,
                durationMs = 180_000L,
                isShuffle = false,
                repeatMode = RepeatMode.OFF
            )
            manager.clearNotification(deactivateSession = true)
            manager.release()
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun musicService_serviceScopeUsesSupervisorJobSoChildFailureDoesNotKillSiblings() = runBlocking {
        val controller = Robolectric.buildService(SonoraMusicService::class.java).create()
        val service = controller.get()
        try {
            val field = SonoraMusicService::class.java.getDeclaredField("serviceScope")
            field.isAccessible = true
            val scope = field.get(service) as CoroutineScope

            var siblingCompleted = false
            val failingJob = scope.launch(Dispatchers.Default) {
                throw IllegalStateException("Simulated non-fatal service task failure")
            }
            failingJob.join()

            val siblingJob = scope.launch(Dispatchers.Default) {
                siblingCompleted = true
            }
            siblingJob.join()

            assertTrue("Sibling coroutine must still run after child failure", siblingCompleted)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun playlistImportWorker_enqueueAndCancelHandleUninitializedWorkManagerSafely() {
        // In Robolectric tests WorkManager is not auto-initialized; enqueue/cancel must not throw.
        PlaylistImportWorker.enqueue(context, "job_missing_wm")
        PlaylistImportWorker.cancel(context, "job_missing_wm")
    }

    @Test
    fun networkConnectivityMonitor_refreshAndUnregisterAreIdempotent() {
        val monitor = NetworkConnectivityMonitor(context)
        monitor.refreshState()
        assertNotNull(monitor.isOnline.value)
        assertNotNull(monitor.getCurrentQualityTier())
        monitor.unregister()
        monitor.unregister()
    }

    @Test
    fun internetActivityProtection_foregroundClearRestoresNetworkAfterTaskRemoved() {
        InternetActivityProtectionController.updateAuthAndPersistedPreference(
            context = context,
            persistedEnabled = true,
            isSignedIn = false
        )
        InternetActivityProtectionController.onAppTaskRemoved(context)
        assertTrue(
            "Background network must remain blocked after task removal while protection is ON",
            InternetActivityProtectionController.shouldBlockBackgroundNetwork()
        )

        // Simulates MainActivity.onCreate() calling onAppForegrounded before lazy ViewModel init
        InternetActivityProtectionController.onAppForegrounded(context)
        assertFalse(
            "Foreground relaunch must unblock active network requests immediately",
            InternetActivityProtectionController.shouldBlockBackgroundNetwork()
        )
    }

    @Test
    fun roomMigrations13To16_createExpectedTablesWithoutSchemaErrors() {
        val dbName = "sonora_migration_audit_test_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        try {
            val config = SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(13) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS `_meta_v13` (`id` INTEGER PRIMARY KEY NOT NULL)")
                    }

                    override fun onUpgrade(
                        db: androidx.sqlite.db.SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int
                    ) = Unit
                })
                .build()
            val helper = FrameworkSQLiteOpenHelperFactory().create(config)
            val db = helper.writableDatabase
            try {
                SonoraDatabase.MIGRATION_13_14.migrate(db)
                SonoraDatabase.MIGRATION_14_15.migrate(db)
                SonoraDatabase.MIGRATION_15_16.migrate(db)

                val expectedTables = listOf(
                    "imported_playlist_jobs",
                    "imported_playlist_tracks",
                    "unlocked_cosmetics",
                    "achievement_activity_stats",
                    "discovered_music_keys",
                    "cached_india_movies",
                    "movie_date_overrides",
                    "custom_movie_ambient_profiles"
                )
                expectedTables.forEach { table ->
                    db.query(
                        "SELECT name FROM sqlite_master WHERE type='table' AND name=?",
                        arrayOf(table)
                    ).use { cursor ->
                        assertTrue("Expected migrated table '$table' to exist", cursor.moveToFirst())
                    }
                }
            } finally {
                db.close()
                helper.close()
            }
        } finally {
            SQLiteDatabase.deleteDatabase(dbFile)
        }
    }

    @Test
    fun sonoraPreferences_cleansUpLegacyLiquidGlassKeyWithoutResettingOtherPreferences() {
        val rawPrefs = context.getSharedPreferences("sonora_app_settings", Context.MODE_PRIVATE)
        val nonDefaultHomeTheme = HomeThemeMode.entries.last()
        rawPrefs.edit()
            .putBoolean("appearance_liquid_glass_enabled", true)
            .putBoolean("reduce_animations", true)
            .putString("home_theme_mode", nonDefaultHomeTheme.id)
            .commit()

        val prefs = com.example.data.SonoraPreferences(context)
        assertFalse(
            "Legacy appearance_liquid_glass_enabled key should be removed cleanly",
            rawPrefs.contains("appearance_liquid_glass_enabled")
        )
        assertTrue("Unrelated reduceAnimations preference must be preserved", prefs.reduceAnimations)
        assertEquals(nonDefaultHomeTheme, prefs.homeThemeMode)
    }

    @Test
    fun onlineVideoSearchLazyContent_handlesDuplicateUpstreamVideoIdsWithoutComposeCrash() {
        val duplicateVideoA = OnlineVideoItem(
            videoId = "dup_vid_42",
            contentUrl = "https://www.youtube.com/watch?v=dup_vid_42",
            title = "First Copy of Video",
            channelName = "Mayur Channel"
        )
        val duplicateVideoB = OnlineVideoItem(
            videoId = "dup_vid_42",
            contentUrl = "https://www.youtube.com/watch?v=dup_vid_42",
            title = "Duplicate Upstream Entry",
            channelName = "Mayur Channel"
        )
        val searchState = VideoSearchUiState.Success(
            query = "acoustic",
            filter = VideoSearchFilter.entries.first(),
            videos = listOf(duplicateVideoA, duplicateVideoB)
        )
        val colors = editorialColorsFor(HomeThemeMode.entries.first(), null, DynamicColorPalette.default())

        composeRule.setContent {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("dup_video_search_list")
            ) {
                onlineVideoSearchLazyContent(
                    searchState = searchState,
                    searchHistory = emptyList(),
                    query = "acoustic",
                    activeVideoId = null,
                    colors = colors,
                    onExecuteSearch = {},
                    onRemoveHistory = {},
                    onClearHistory = {},
                    onPlayVideo = { _, _ -> },
                    onOpenChannel = {},
                    onOpenPlaylist = {},
                    onVideoMoreClick = {},
                    onLoadMore = {}
                )
            }
        }
        composeRule.onNodeWithTag("dup_video_search_list").assertIsDisplayed()
    }

    @Test
    fun localTokenCipherAndVideoAccountPreferences_roundTripAndNeverStorePlaintext() = runBlocking {
        val secretToken = "ya29.test-encrypted-oauth-token-value"
        val encrypted = LocalTokenCipher.encrypt(secretToken)
        assertNotNull("Token encryption should succeed", encrypted)
        assertTrue("Payload must carry enc:v1: prefix", LocalTokenCipher.isEncryptedPayload(encrypted))
        assertFalse("Ciphertext must never contain plaintext", encrypted!!.contains(secretToken))
        assertEquals(secretToken, LocalTokenCipher.decrypt(encrypted))
        assertNull("Tampered or plaintext input must fail closed", LocalTokenCipher.decrypt(secretToken))

        val prefs = VideoAccountPreferences(context)
        prefs.saveOAuthSession(
            accountLabel = "tester@example.com",
            accessToken = secretToken,
            expiresAtMs = System.currentTimeMillis() + 3_600_000L,
            scopes = setOf("https://www.googleapis.com/auth/youtube.readonly")
        )
        val restored = prefs.authStateFlow.first() as? ProviderAuthState.Connected
        assertNotNull("Saved OAuth session should be readable", restored)
        assertEquals(secretToken, restored?.accessToken)
        prefs.clearOAuthSession()
    }
}
