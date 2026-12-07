package data.network

import android.content.Context
import android.util.Log
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.data.SonoraDatabase
import data.download.DownloadManagerCoordinator
import data.download.DownloadStorageHelper
import data.download.DownloadTaskEntity
import data.festival.FestivalCalendarRepository
import data.movies.AmbientMoviesRepository
import data.online.NetworkConnectivityMonitor
import data.online.OnlineMusicRepository
import data.preferences.DownloadPreferences
import data.preferences.InternetActivityProtectionPreferences
import data.video.ChannelUploadNotificationScheduler
import data.video.ChannelUploadNotificationWorker
import domain.auth.AuthProviderType
import domain.auth.AuthSessionState
import domain.auth.FeatureAccessDecision
import domain.auth.FeatureAccessManager
import domain.download.DownloadQualityOption
import domain.download.DownloadState
import domain.download.DownloadTask
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import util.InternetActivityBlockedException
import util.SecureUrlValidator

/**
 * Verifies all Automatic Internet Activity Protection ("Stop Internet Activity When App Is Closed")
 * requirements across Android 8 (API 26) and Android 16 (API 36).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [26, 36])
class InternetActivityProtectionTest {

    private lateinit var context: Context
    private lateinit var prefs: InternetActivityProtectionPreferences
    private var db: SonoraDatabase? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val wmConfig = Configuration.Builder()
            .setMinimumLoggingLevel(Log.DEBUG)
            .setExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, wmConfig)
        prefs = InternetActivityProtectionPreferences(context)
        runBlocking { prefs.clearAllForTesting() }
        InternetActivityProtectionController.resetForTesting(context)
    }

    @After
    fun tearDown() {
        db?.close()
        db = null
        runBlocking { prefs.clearAllForTesting() }
        InternetActivityProtectionController.resetForTesting(context)
    }

    @Test
    fun defaultState_isEnabled_andRestoresSafelyWhenMissingOrPersisted() = runBlocking {
        // Fresh/missing preference must default to enabled (true)
        assertTrue(prefs.getPersistedStopInternetWhenClosed())
        assertTrue(InternetActivityProtectionPreferences.readEffectiveStopSync(context))
        assertTrue(InternetActivityProtectionController.isProtectionEffectivelyEnabled(context))

        // Signed-in user disables it -> persisted and restored
        prefs.setPersistedStopInternetWhenClosed(enabled = false, isSignedIn = true)
        assertFalse(prefs.getPersistedStopInternetWhenClosed())
        assertFalse(InternetActivityProtectionPreferences.readEffectiveStopSync(context))

        // Signed-in user re-enables it -> persisted and restored
        prefs.setPersistedStopInternetWhenClosed(enabled = true, isSignedIn = true)
        assertTrue(prefs.getPersistedStopInternetWhenClosed())
        assertTrue(InternetActivityProtectionPreferences.readEffectiveStopSync(context))

        // Clearing / missing store falls back safely to enabled (true)
        prefs.clearAllForTesting()
        assertTrue(prefs.getPersistedStopInternetWhenClosed())
        assertTrue(InternetActivityProtectionPreferences.readEffectiveStopSync(context))
    }

    @Test
    fun guestMode_cannotDisableProtection_andTriggersSignInPrompt() {
        val guestSession = MutableStateFlow(
            AuthSessionState(
                isSignedIn = false,
                provider = AuthProviderType.GUEST
            )
        )
        val accessManager = FeatureAccessManager(guestSession)

        assertFalse(accessManager.canModifyInternetActivityProtection())
        val decision = accessManager.evaluateDisableInternetActivityProtection()
        assertTrue("Guest must be prompted to sign in to disable protection", decision is FeatureAccessDecision.RequiresSignIn)
        val prompt = (decision as FeatureAccessDecision.RequiresSignIn).prompt
        assertTrue(prompt.customTitle.orEmpty().contains("Internet Activity Protection", ignoreCase = true))

        // Guest mode must still allow unlimited online music and video playback
        assertTrue(accessManager.canPlayOnlineMusic())
        assertTrue(accessManager.canPlayOnlineVideo())

        // Even if a prior signed-in preference was false, guest effective state stays true without mutating persisted preference
        InternetActivityProtectionController.updateAuthAndPersistedPreference(
            context = context,
            persistedEnabled = false,
            isSignedIn = false
        )
        assertTrue("Effective protection must remain ON in Guest Mode", InternetActivityProtectionController.isProtectionEffectivelyEnabled(context))
        assertFalse("Saved signed-in preference must never be silently overwritten", InternetActivityProtectionController.getPersistedPreference())
    }

    @Test
    fun signedInUser_canDisableAndReenableProtection() {
        val signedInSession = MutableStateFlow(
            AuthSessionState(
                isSignedIn = true,
                uid = "uid_123",
                email = "listener@mayur.app",
                provider = AuthProviderType.EMAIL_PASSWORD
            )
        )
        val accessManager = FeatureAccessManager(signedInSession)
        assertTrue(accessManager.canModifyInternetActivityProtection())
        assertEquals(FeatureAccessDecision.Allowed, accessManager.evaluateDisableInternetActivityProtection())

        InternetActivityProtectionController.updateAuthAndPersistedPreference(
            context = context,
            persistedEnabled = false,
            isSignedIn = true
        )
        assertFalse(InternetActivityProtectionController.isProtectionEffectivelyEnabled(context))

        // Task removal while disabled must NOT block background network activity
        InternetActivityProtectionController.onAppTaskRemoved(context)
        assertFalse(InternetActivityProtectionController.shouldBlockBackgroundNetwork(context))
        assertTrue(InternetActivityProtectionController.canScheduleBackgroundNetworkWork(context))

        // Re-enabling restores protection
        InternetActivityProtectionController.updateAuthAndPersistedPreference(
            context = context,
            persistedEnabled = true,
            isSignedIn = true
        )
        assertTrue(InternetActivityProtectionController.isProtectionEffectivelyEnabled(context))
    }

    @Test
    fun enabledAndTaskRemoved_blocksHttpCancelsWorkersPausesActiveDownloads_andResumesOnForeground() = runBlocking {
        // 1. Schedule periodic network workers while app is open
        InternetActivityProtectionController.onAppForegrounded(context)
        AmbientMoviesRepository.scheduleDailyBackgroundSync(context)
        ChannelUploadNotificationScheduler.schedulePeriodicChecks(context)

        val wm = WorkManager.getInstance(context)
        val moviesBefore = wm.getWorkInfosForUniqueWork(AmbientMoviesRepository.WORK_NAME_DAILY_SYNC).get()
        val uploadsBefore = wm.getWorkInfosForUniqueWork(ChannelUploadNotificationWorker.UNIQUE_WORK_NAME).get()
        assertTrue("Ambient movies sync should be scheduled while app is active", moviesBefore.any { !it.state.isFinished })
        assertTrue("Channel uploads sync should be scheduled while app is active", uploadsBefore.any { !it.state.isFinished })

        // 2. Seed Room with one active DOWNLOADING task and one COMPLETED task
        val localDb = Room.inMemoryDatabaseBuilder(context, SonoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        db = localDb
        val dao = localDb.dao()
        val coordinator = DownloadManagerCoordinator(
            appContext = context,
            dao = dao,
            preferences = DownloadPreferences(context),
            storageHelper = DownloadStorageHelper(context),
            onlineRepository = OnlineMusicRepository(dao, NetworkConnectivityMonitor(context)),
            connectivityMonitor = NetworkConnectivityMonitor(context)
        )

        val activeTask = sampleTask("dl_active", DownloadState.DOWNLOADING)
        val completedTask = sampleTask("dl_done", DownloadState.COMPLETED).copy(
            outputFileUri = "content://downloads/done.m4a",
            downloadedBytes = 500_000L,
            totalBytes = 500_000L
        )
        dao.upsertDownloadTask(DownloadTaskEntity.fromDomain(activeTask))
        dao.upsertDownloadTask(DownloadTaskEntity.fromDomain(completedTask))

        var viewModelJobsCancelled = false
        InternetActivityProtectionController.registerViewModelHooks(
            onCancelBackgroundNetworkJobs = { viewModelJobsCancelled = true },
            onPauseActiveDownloads = { coordinator.pauseAllActiveDownloadsForAppClose() }
        )

        val guardedClient = OkHttpClient.Builder()
            .addInterceptor(SecureUrlValidator.createClosedAppGuardInterceptor())
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("ok".toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()

        // Normal minimizing (no onTaskRemoved call) MUST NOT block requests
        guardedClient.newCall(Request.Builder().url("https://api.open-meteo.com/v1/forecast").build()).execute().use { resp ->
            assertEquals(200, resp.code)
        }
        assertFalse(InternetActivityProtectionController.shouldBlockBackgroundNetwork(context))

        // 3. Complete app closure (remove from Recents -> onTaskRemoved)
        InternetActivityProtectionController.onAppTaskRemoved(context)
        val pausedCount = coordinator.pauseAllActiveDownloadsForAppClose()

        assertTrue("ViewModel background network hook must fire", viewModelJobsCancelled)
        assertTrue("Background network gate must activate on task removal", InternetActivityProtectionController.shouldBlockBackgroundNetwork(context))
        assertFalse("Scheduling new background network work must be blocked while closed", InternetActivityProtectionController.canScheduleBackgroundNetworkWork(context))
        assertTrue("Persisted closed flag must survive process death", InternetActivityProtectionPreferences.readClosedShutdownActiveSync(context))

        // Active download paused cleanly; completed download row untouched
        assertEquals(1, pausedCount)
        assertEquals(DownloadState.PAUSED.name, dao.getDownloadTaskById("dl_active")?.state)
        assertEquals(DownloadState.COMPLETED.name, dao.getDownloadTaskById("dl_done")?.state)
        assertEquals("content://downloads/done.m4a", dao.getDownloadTaskById("dl_done")?.outputFileUri)

        // WorkManager network jobs cancelled
        val moviesAfter = wm.getWorkInfosForUniqueWork(AmbientMoviesRepository.WORK_NAME_DAILY_SYNC).get()
        val uploadsAfter = wm.getWorkInfosForUniqueWork(ChannelUploadNotificationWorker.UNIQUE_WORK_NAME).get()
        assertTrue("Ambient movies worker must be cancelled", moviesAfter.all { it.state == WorkInfo.State.CANCELLED })
        assertTrue("Channel upload worker must be cancelled", uploadsAfter.all { it.state == WorkInfo.State.CANCELLED })

        // Outgoing guarded HTTP request must be blocked with InternetActivityBlockedException
        try {
            guardedClient.newCall(Request.Builder().url("https://api.open-meteo.com/v1/forecast").build()).execute()
            fail("Expected InternetActivityBlockedException while MAYUR is closed")
        } catch (_: InternetActivityBlockedException) {
            // Expected
        }

        // 4. Reopening MAYUR (onAppForegrounded) resumes normal internet functionality
        InternetActivityProtectionController.onAppForegrounded(context)
        assertFalse(InternetActivityProtectionController.shouldBlockBackgroundNetwork(context))
        assertTrue(InternetActivityProtectionController.canScheduleBackgroundNetworkWork(context))
        assertFalse(InternetActivityProtectionPreferences.readClosedShutdownActiveSync(context))

        guardedClient.newCall(Request.Builder().url("https://api.open-meteo.com/v1/forecast").build()).execute().use { resp ->
            assertEquals("Internet must resume cleanly when MAYUR is reopened", 200, resp.code)
        }
    }

    private fun sampleTask(id: String, state: DownloadState): DownloadTask = DownloadTask(
        taskId = id,
        sourceKey = "ytm:$id",
        serviceId = 0,
        providerKey = "youtube_music",
        providerName = "YT Music",
        contentUrl = "https://music.youtube.com/watch?v=$id",
        title = "Track $id",
        artist = "Artist",
        album = "Downloads",
        durationMs = 200_000L,
        artworkUrl = null,
        qualityOption = DownloadQualityOption.BEST_AVAILABLE,
        selectedStreamId = "s1",
        formatLabel = "M4A",
        mimeType = "audio/mp4",
        fileExtension = "m4a",
        bitrateKbps = 128,
        state = state,
        downloadedBytes = 10_000L,
        totalBytes = 500_000L,
        speedBytesPerSec = 0L,
        etaSeconds = 0L,
        targetFolderUri = "content://tree/test",
        stagingFilePath = null,
        outputFileUri = null,
        failureReason = null,
        retryCount = 0,
        createdAt = 1L,
        updatedAt = 1L
    )
}
