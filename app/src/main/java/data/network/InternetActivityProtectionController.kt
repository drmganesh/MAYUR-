package data.network

import android.content.Context
import android.util.Log
import androidx.work.WorkManager
import data.download.DownloadManagerCoordinator
import data.festival.FestivalCalendarRepository
import data.movies.AmbientMoviesRepository
import data.preferences.InternetActivityProtectionPreferences
import data.video.ChannelUploadNotificationWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Coordinates MAYUR's Automatic Internet Activity Protection ("Stop Internet Activity When App Is Closed").
 *
 * Lifecycle semantics:
 * - Enabled by default (`true`) for all users.
 * - Guest users always have protection enabled and cannot disable it.
 * - Signed-in users may disable or re-enable it; their persisted choice is never silently altered.
 * - Triggered ONLY when MAYUR is completely closed / removed from Recent Apps (`onTaskRemoved`),
 *   NEVER when simply minimizing the app (Home, app switcher, or screen lock), so background
 *   music playback and MediaSession controls continue uninterrupted.
 * - On reopening MAYUR (`onAppForegrounded`), the closed-state network gate clears immediately
 *   and normal online features resume seamlessly.
 *
 * Platform limitation note:
 * - Cancels MAYUR-owned OkHttp requests, WorkManager jobs, coroutine refresh loops, and pauses
 *   in-flight downloads cleanly. If Android forcibly terminates the process immediately, OS-level
 *   socket teardown is handled by the Android kernel.
 */
object InternetActivityProtectionController {

    private const val TAG = "InternetProtection"
    private const val PLAYLIST_IMPORT_WORK_TAG = "mayur_playlist_import"

    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    private var initialized: Boolean = false

    @Volatile
    private var persistedPreferenceEnabled: Boolean =
        InternetActivityProtectionPreferences.DEFAULT_STOP_INTERNET_WHEN_CLOSED

    @Volatile
    private var isSignedInUser: Boolean = false

    @Volatile
    private var appClosedShutdownActive: Boolean = false

    private val _effectiveEnabledFlow = MutableStateFlow(
        InternetActivityProtectionPreferences.DEFAULT_STOP_INTERNET_WHEN_CLOSED
    )
    val effectiveEnabledFlow: StateFlow<Boolean> = _effectiveEnabledFlow.asStateFlow()

    private val _persistedEnabledFlow = MutableStateFlow(
        InternetActivityProtectionPreferences.DEFAULT_STOP_INTERNET_WHEN_CLOSED
    )
    val persistedEnabledFlow: StateFlow<Boolean> = _persistedEnabledFlow.asStateFlow()

    private val _isBackgroundNetworkBlockedFlow = MutableStateFlow(false)
    val isBackgroundNetworkBlockedFlow: StateFlow<Boolean> = _isBackgroundNetworkBlockedFlow.asStateFlow()

    private val registeredClients = CopyOnWriteArrayList<WeakReference<OkHttpClient>>()

    @Volatile
    private var viewModelCancelHook: (() -> Unit)? = null

    @Volatile
    private var pauseDownloadsHook: (suspend () -> Unit)? = null

    private val controllerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun initialize(context: Context) {
        val appCtx = context.applicationContext
        appContextRef = appCtx
        if (!initialized) {
            persistedPreferenceEnabled = InternetActivityProtectionPreferences.readPersistedStopSync(appCtx)
            appClosedShutdownActive = InternetActivityProtectionPreferences.readClosedShutdownActiveSync(appCtx)
            initialized = true
        }
        syncStateFlows()
    }

    fun registerBackgroundHttpClient(client: OkHttpClient) {
        // Prune dead references and avoid duplicates
        registeredClients.removeAll { ref ->
            val existing = ref.get()
            existing == null || existing === client
        }
        registeredClients.add(WeakReference(client))
    }

    fun registerViewModelHooks(
        onCancelBackgroundNetworkJobs: (() -> Unit)?,
        onPauseActiveDownloads: (suspend () -> Unit)?
    ) {
        viewModelCancelHook = onCancelBackgroundNetworkJobs
        pauseDownloadsHook = onPauseActiveDownloads
    }

    fun updateAuthAndPersistedPreference(
        context: Context,
        persistedEnabled: Boolean,
        isSignedIn: Boolean
    ) {
        val appCtx = context.applicationContext
        appContextRef = appCtx
        persistedPreferenceEnabled = persistedEnabled
        isSignedInUser = isSignedIn
        initialized = true
        InternetActivityProtectionPreferences.writeAuthAndPreferenceMirrorSync(
            context = appCtx,
            persistedStop = persistedEnabled,
            isSignedIn = isSignedIn
        )
        // If a signed-in user disables protection, ensure no stale closed-gate remains active
        if (!isProtectionEffectivelyEnabled(appCtx) && appClosedShutdownActive) {
            appClosedShutdownActive = false
            InternetActivityProtectionPreferences.writeClosedShutdownActiveSync(appCtx, false)
        }
        syncStateFlows()
    }

    fun isProtectionEffectivelyEnabled(context: Context? = null): Boolean {
        val ctx = context?.applicationContext ?: appContextRef
        if (!initialized && ctx != null) {
            return InternetActivityProtectionPreferences.readEffectiveStopSync(ctx)
        }
        return if (isSignedInUser) persistedPreferenceEnabled else true
    }

    fun getPersistedPreference(): Boolean = persistedPreferenceEnabled

    /**
     * Returns true ONLY when protection is enabled AND MAYUR was explicitly closed/swiped from Recents
     * and has not yet been reopened in the foreground.
     */
    fun shouldBlockBackgroundNetwork(context: Context? = null): Boolean {
        val ctx = context?.applicationContext ?: appContextRef
        val enabled = isProtectionEffectivelyEnabled(ctx)
        if (!enabled) return false
        if (appClosedShutdownActive) return true
        if (!initialized && ctx != null) {
            val storedClosed = InternetActivityProtectionPreferences.readClosedShutdownActiveSync(ctx)
            if (storedClosed) {
                appClosedShutdownActive = true
                syncStateFlows()
                return true
            }
        }
        return false
    }

    fun canScheduleBackgroundNetworkWork(context: Context? = null): Boolean {
        return !shouldBlockBackgroundNetwork(context)
    }

    /**
     * Called when MAYUR enters the foreground (e.g. `MainActivity.onStart()`).
     * Clears the closed-state shutdown gate so all internet features work normally again.
     */
    fun onAppForegrounded(context: Context) {
        val appCtx = context.applicationContext
        appContextRef = appCtx
        if (!initialized) {
            persistedPreferenceEnabled = InternetActivityProtectionPreferences.readPersistedStopSync(appCtx)
            initialized = true
        }
        if (appClosedShutdownActive || InternetActivityProtectionPreferences.readClosedShutdownActiveSync(appCtx)) {
            appClosedShutdownActive = false
            InternetActivityProtectionPreferences.writeClosedShutdownActiveSync(appCtx, false)
            Log.i(TAG, "App reopened in foreground; internet activity protection shutdown gate cleared.")
        }
        syncStateFlows()
    }

    /**
     * Called ONLY when the user explicitly closes MAYUR / removes it from Recent Apps (`onTaskRemoved`).
     * Never called when simply minimizing MAYUR (Home button, switching apps, or locking the screen).
     *
     * @param cancelPrimaryMediaClient true when playback is also stopped (default), false if the user
     *   explicitly configured playback to keep running after task removal so active audio playback is not broken.
     */
    fun onAppTaskRemoved(
        context: Context,
        cancelPrimaryMediaClient: Boolean = true
    ) {
        val appCtx = context.applicationContext
        appContextRef = appCtx
        if (!isProtectionEffectivelyEnabled(appCtx)) {
            Log.d(TAG, "Task removed with internet activity protection disabled; background network left active.")
            return
        }

        // 1. Immediately engage persisted shutdown gate synchronously before process teardown
        appClosedShutdownActive = true
        InternetActivityProtectionPreferences.writeClosedShutdownActiveSync(appCtx, true)
        syncStateFlows()

        // 2. Cancel ViewModel-scoped periodic network refresh coroutines (weather, festival, movies, recommendations, updates)
        runCatching { viewModelCancelHook?.invoke() }

        // 3. Cancel in-flight OkHttp calls on all registered MAYUR background clients
        cancelInFlightBackgroundHttpCalls(cancelPrimaryMediaClient = cancelPrimaryMediaClient)

        // 4. Cancel MAYUR's network-backed WorkManager jobs (leaving local-only disk cache cleanup intact)
        cancelNetworkWorkManagerJobs(appCtx)

        // 5. Cleanly pause active downloads without corrupting completed files or Room records
        val pauseHook = pauseDownloadsHook
        controllerScope.launch {
            if (pauseHook != null) {
                runCatching { pauseHook.invoke() }
            } else {
                runCatching { DownloadManagerCoordinator.pauseAllActiveDownloadsSafely(appCtx) }
            }
        }

        Log.i(TAG, "Task removed: MAYUR background internet activity stopped cleanly.")
    }

    fun cancelInFlightBackgroundHttpCalls(cancelPrimaryMediaClient: Boolean = true) {
        registeredClients.forEach { ref ->
            val client = ref.get() ?: return@forEach
            runCatching { client.dispatcher.cancelAll() }
        }
        if (cancelPrimaryMediaClient) {
            runCatching {
                data.online.NewPipeInitializer.getDownloaderOrNull()?.okHttpClient?.dispatcher?.cancelAll()
            }
        }
    }

    fun cancelNetworkWorkManagerJobs(context: Context) {
        runCatching {
            val wm = WorkManager.getInstance(context.applicationContext)
            wm.cancelUniqueWork(AmbientMoviesRepository.WORK_NAME_DAILY_SYNC)
            wm.cancelUniqueWork(FestivalCalendarRepository.PERIODIC_SYNC_WORK_NAME)
            wm.cancelUniqueWork(ChannelUploadNotificationWorker.UNIQUE_WORK_NAME)
            wm.cancelAllWorkByTag(PLAYLIST_IMPORT_WORK_TAG)
            wm.cancelAllWorkByTag(DownloadManagerCoordinator.WORK_TAG_DOWNLOAD)
        }.onFailure { err ->
            Log.w(TAG, "Unable to cancel WorkManager network jobs cleanly: ${err.javaClass.simpleName}")
        }
    }

    private fun syncStateFlows() {
        val effective = if (isSignedInUser) persistedPreferenceEnabled else true
        _persistedEnabledFlow.value = persistedPreferenceEnabled
        _effectiveEnabledFlow.value = effective
        _isBackgroundNetworkBlockedFlow.value = effective && appClosedShutdownActive
    }

    internal fun resetForTesting(context: Context? = null) {
        initialized = false
        persistedPreferenceEnabled = InternetActivityProtectionPreferences.DEFAULT_STOP_INTERNET_WHEN_CLOSED
        isSignedInUser = false
        appClosedShutdownActive = false
        viewModelCancelHook = null
        pauseDownloadsHook = null
        registeredClients.clear()
        context?.applicationContext?.let { appCtx ->
            appContextRef = appCtx
            runCatching {
                appCtx.getSharedPreferences(
                    InternetActivityProtectionPreferences.SYNC_MIRROR_PREFS_NAME,
                    Context.MODE_PRIVATE
                ).edit().clear().commit()
            }
        }
        syncStateFlows()
    }
}
