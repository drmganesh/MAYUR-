package data.movies

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import data.preferences.AmbientMoviesPreferences
import data.preferences.AmbientMoviesSettings
import domain.movies.AmbientMoviesSyncState
import domain.movies.CachedIndiaMovie
import domain.movies.MovieAmbientEventResolver
import domain.movies.MovieAmbientProfile
import domain.movies.MovieAmbientProfileCatalog
import domain.movies.MovieDateOverride
import domain.movies.TmdbConnectionStatus
import domain.movies.TmdbCredentialKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.util.concurrent.TimeUnit

data class CredentialSaveResult(
    val saved: Boolean,
    val message: String,
    val kind: TmdbCredentialKind
)

data class CredentialTestResult(
    val connected: Boolean,
    val status: TmdbConnectionStatus,
    val message: String
)

/**
 * Single source of truth for MAYUR's Ambient Movies feature:
 * - Secure Keystore-backed TMDB API credential management
 * - Room-backed India theatrical movie cache, manual date corrections, and custom movie profiles
 * - Rate-limit-aware TMDB sync (manual, stale app-open, and daily WorkManager background refresh)
 * - Graceful offline fallback using cached verified India theatrical release dates
 */
class AmbientMoviesRepository(
    private val dao: MovieAmbientDao,
    val preferences: AmbientMoviesPreferences,
    val credentialVault: TmdbCredentialVault,
    private val apiClient: TmdbApiClient = TmdbApiClient(),
    private val isNetworkAvailable: () -> Boolean = { true },
    private val clockNowMs: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        private const val TAG = "AmbientMoviesRepo"
        const val WORK_NAME_DAILY_SYNC = "mayur_ambient_movies_daily_sync_v1"

        /** Cache staleness threshold before auto-sync on app open (12 hours). */
        const val STALE_CACHE_THRESHOLD_MS = 12L * 60L * 60L * 1000L

        /** Minimum spacing between non-forced sync attempts to respect TMDB rate limits (15 min). */
        private const val MIN_AUTO_SYNC_COOLDOWN_MS = 15L * 60L * 1000L

        fun scheduleDailyBackgroundSync(context: Context) {
            if (!data.network.InternetActivityProtectionController.canScheduleBackgroundNetworkWork(context)) {
                return
            }
            runCatching {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(true)
                    .build()
                val request = PeriodicWorkRequestBuilder<AmbientMoviesRefreshWorker>(1, TimeUnit.DAYS)
                    .setConstraints(constraints)
                    .build()
                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    WORK_NAME_DAILY_SYNC,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            }.onFailure { err ->
                Log.w(TAG, "Background Ambient Movies sync scheduling skipped: ${err.javaClass.simpleName}")
            }
        }
    }

    private val syncMutex = Mutex()

    private val _syncState = MutableStateFlow<AmbientMoviesSyncState>(AmbientMoviesSyncState.Idle)
    val syncState: StateFlow<AmbientMoviesSyncState> = _syncState.asStateFlow()

    private val _credentialSnapshot = MutableStateFlow(readCredentialSnapshot())
    val credentialSnapshot: StateFlow<CredentialUiSnapshot> = _credentialSnapshot.asStateFlow()

    val settingsFlow: Flow<AmbientMoviesSettings> = preferences.settingsFlow

    val cachedMoviesFlow: Flow<List<CachedIndiaMovie>> =
        dao.observeCachedMovies().map { entities -> entities.map { it.toDomain() } }

    val dateOverridesFlow: Flow<Map<Int, MovieDateOverride>> =
        dao.observeDateOverrides().map { entities ->
            entities.associate { it.tmdbMovieId to it.toDomain() }
        }

    val customProfilesFlow: Flow<Map<Int, MovieAmbientProfile>> =
        dao.observeCustomProfiles().map { entities ->
            entities.mapNotNull { it.toDomain() }.associateBy { it.tmdbMovieId }
        }

    data class CredentialUiSnapshot(
        val hasCredential: Boolean,
        val kind: TmdbCredentialKind,
        val maskedPreview: String
    )

    private fun readCredentialSnapshot(): CredentialUiSnapshot = CredentialUiSnapshot(
        hasCredential = credentialVault.hasCredential(),
        kind = credentialVault.getCredentialKind(),
        maskedPreview = credentialVault.getMaskedPreview()
    )

    fun refreshCredentialSnapshot() {
        _credentialSnapshot.value = readCredentialSnapshot()
    }

    suspend fun saveApiCredential(rawInput: String): CredentialSaveResult {
        val validationError = TmdbCredentialVault.validateFormat(rawInput)
        if (validationError != null) {
            return CredentialSaveResult(
                saved = false,
                message = validationError,
                kind = TmdbCredentialKind.NONE
            )
        }
        val normalized = TmdbCredentialVault.normalizeRawCredential(rawInput)
        val kind = TmdbCredentialVault.detectCredentialKind(normalized)
        credentialVault.saveCredential(normalized)
        refreshCredentialSnapshot()
        preferences.updateConnectionStatus(
            status = TmdbConnectionStatus.SAVED_UNVERIFIED,
            errorMessage = null,
            autoEnableIfEligible = false
        )
        return CredentialSaveResult(
            saved = true,
            message = "${kind.displayLabel} saved securely in Android Keystore.",
            kind = kind
        )
    }

    suspend fun testApiCredential(overrideRawInput: String? = null): CredentialTestResult {
        val candidate = overrideRawInput?.takeIf { it.isNotBlank() }
            ?.let { TmdbCredentialVault.normalizeRawCredential(it) }
            ?: credentialVault.readCredential()

        if (candidate.isNullOrBlank()) {
            preferences.updateConnectionStatus(TmdbConnectionStatus.NOT_CONFIGURED)
            return CredentialTestResult(
                connected = false,
                status = TmdbConnectionStatus.NOT_CONFIGURED,
                message = "Enter and save your TMDB API key or Read Access Token first."
            )
        }

        if (!isNetworkAvailable()) {
            preferences.updateConnectionStatus(
                status = TmdbConnectionStatus.NETWORK_ERROR,
                errorMessage = "Device is offline. Connect to the internet to test your TMDB key."
            )
            return CredentialTestResult(
                connected = false,
                status = TmdbConnectionStatus.NETWORK_ERROR,
                message = "Device is offline. Connect to the internet to test your TMDB key."
            )
        }

        preferences.updateConnectionStatus(TmdbConnectionStatus.TESTING)
        return when (val outcome = apiClient.testCredential(candidate)) {
            is TmdbApiOutcome.Success -> {
                val hasConfiguredEffects = MovieAmbientProfileCatalog.builtInProfiles.isNotEmpty() ||
                    dao.getAllCustomProfilesOnce().isNotEmpty()
                preferences.updateConnectionStatus(
                    status = TmdbConnectionStatus.CONNECTED,
                    errorMessage = null,
                    autoEnableIfEligible = hasConfiguredEffects
                )
                CredentialTestResult(
                    connected = true,
                    status = TmdbConnectionStatus.CONNECTED,
                    message = "TMDB API key verified successfully."
                )
            }
            is TmdbApiOutcome.Unauthorized -> {
                preferences.updateConnectionStatus(
                    status = TmdbConnectionStatus.INVALID_KEY,
                    errorMessage = outcome.message
                )
                CredentialTestResult(
                    connected = false,
                    status = TmdbConnectionStatus.INVALID_KEY,
                    message = outcome.message
                )
            }
            is TmdbApiOutcome.RateLimited -> {
                preferences.updateConnectionStatus(
                    status = TmdbConnectionStatus.NETWORK_ERROR,
                    errorMessage = outcome.message
                )
                CredentialTestResult(
                    connected = false,
                    status = TmdbConnectionStatus.NETWORK_ERROR,
                    message = outcome.message
                )
            }
            is TmdbApiOutcome.NetworkError -> {
                preferences.updateConnectionStatus(
                    status = TmdbConnectionStatus.NETWORK_ERROR,
                    errorMessage = outcome.message
                )
                CredentialTestResult(
                    connected = false,
                    status = TmdbConnectionStatus.NETWORK_ERROR,
                    message = outcome.message
                )
            }
            is TmdbApiOutcome.HttpError -> {
                preferences.updateConnectionStatus(
                    status = TmdbConnectionStatus.NETWORK_ERROR,
                    errorMessage = outcome.message
                )
                CredentialTestResult(
                    connected = false,
                    status = TmdbConnectionStatus.NETWORK_ERROR,
                    message = outcome.message
                )
            }
        }
    }

    suspend fun clearApiCredential() {
        credentialVault.clearCredential()
        refreshCredentialSnapshot()
        preferences.onCredentialCleared()
        _syncState.value = AmbientMoviesSyncState.Idle
    }

    suspend fun setEnabled(enabled: Boolean) {
        if (enabled && !credentialVault.hasCredential() && dao.getCachedMovieCount() == 0) {
            // Allow enabling only when a credential or cached movie schedule exists
            preferences.setEnabled(false, userInitiated = true)
            _syncState.value = AmbientMoviesSyncState.MissingCredential()
            return
        }
        preferences.setEnabled(enabled, userInitiated = true)
    }

    suspend fun setSoundReactiveEnabled(enabled: Boolean) {
        preferences.setSoundReactiveEnabled(enabled)
    }

    suspend fun selectActiveMovieForToday(tmdbMovieId: Int?) {
        preferences.setSelectedActiveMovieId(tmdbMovieId)
    }

    /**
     * Persists a manual Indian theatrical release-date correction (`YYYY-MM-DD`) when TMDB's
     * date is missing, delayed, or inaccurate.
     */
    suspend fun saveManualDateOverride(
        tmdbMovieId: Int,
        correctedIndiaDateIso: String,
        note: String = ""
    ): Boolean {
        val parsed = MovieAmbientEventResolver.parseIsoLocalDate(correctedIndiaDateIso) ?: return false
        dao.upsertDateOverride(
            MovieDateOverrideEntity(
                tmdbMovieId = tmdbMovieId,
                correctedIndiaDateIso = parsed.toString(),
                note = note.trim().take(120),
                updatedAtEpochMs = clockNowMs()
            )
        )
        return true
    }

    suspend fun removeManualDateOverride(tmdbMovieId: Int) {
        dao.deleteDateOverride(tmdbMovieId)
    }

    suspend fun saveCustomProfile(profile: MovieAmbientProfile) {
        dao.upsertCustomProfile(CustomMovieAmbientProfileEntity.fromDomain(profile, clockNowMs()))
    }

    suspend fun clearCachedMovieData() {
        dao.clearCachedMovies()
        preferences.onCacheCleared()
        _syncState.value = AmbientMoviesSyncState.Idle
    }

    /**
     * Synchronizes India theatrical releases from TMDB.
     * - When [force] is false, skips if cached data is fresh (< 12 hours old) or within cooldown.
     * - When offline, preserves valid cached Room records and reports [AmbientMoviesSyncState.OfflineUsingCache].
     */
    suspend fun syncMovies(
        force: Boolean = false,
        todayIst: LocalDate = MovieAmbientEventResolver.currentIndiaDate()
    ): AmbientMoviesSyncState = syncMutex.withLock {
        val credential = credentialVault.readCredential()
        if (credential.isNullOrBlank()) {
            val cachedCount = dao.getCachedMovieCount()
            val state = AmbientMoviesSyncState.MissingCredential()
            _syncState.value = state
            if (cachedCount == 0) {
                preferences.updateConnectionStatus(TmdbConnectionStatus.NOT_CONFIGURED)
            }
            return@withLock state
        }

        val currentSettings = preferences.settingsFlow.first()
        val nowMs = clockNowMs()
        val cachedCount = dao.getCachedMovieCount()

        if (!force) {
            val cacheFresh = currentSettings.lastSuccessfulSyncEpochMs > 0L &&
                cachedCount > 0 &&
                (nowMs - currentSettings.lastSuccessfulSyncEpochMs) < STALE_CACHE_THRESHOLD_MS
            val withinAttemptCooldown = currentSettings.lastSyncAttemptEpochMs > 0L &&
                (nowMs - currentSettings.lastSyncAttemptEpochMs) < MIN_AUTO_SYNC_COOLDOWN_MS
            if (cacheFresh || withinAttemptCooldown) {
                return@withLock _syncState.value
            }
        }

        if (!isNetworkAvailable()) {
            val offlineState = AmbientMoviesSyncState.OfflineUsingCache(cachedCount)
            _syncState.value = offlineState
            preferences.recordSyncFailure(
                timestampMs = nowMs,
                status = TmdbConnectionStatus.NETWORK_ERROR,
                sanitizedErrorMessage = if (cachedCount > 0) {
                    "Offline — using $cachedCount cached India movie records."
                } else {
                    "Offline — connect to the internet to sync TMDB India releases."
                }
            )
            return@withLock offlineState
        }

        _syncState.value = AmbientMoviesSyncState.Syncing

        val customIds = dao.getAllCustomProfilesOnce().map { it.tmdbMovieId }
        val trackedIds = (MovieAmbientProfileCatalog.trackedTmdbMovieIds + customIds).distinct()

        when (val outcome = apiClient.fetchIndiaTheatricalMovies(credential, todayIst, trackedIds, nowMs)) {
            is TmdbApiOutcome.Success -> {
                val entities = outcome.data.map { CachedIndiaMovieEntity.fromDomain(it) }
                if (entities.isNotEmpty()) {
                    dao.replaceCachedMovies(entities)
                }
                val verifiedCount = outcome.data.count { it.isVerifiedIndiaTheatrical }
                val hasMappedProfiles = MovieAmbientProfileCatalog.builtInProfiles.isNotEmpty() || customIds.isNotEmpty()
                preferences.recordSyncSuccess(
                    timestampMs = nowMs,
                    autoEnableIfEligible = hasMappedProfiles
                )
                val successState = AmbientMoviesSyncState.Success(
                    syncedCount = outcome.data.size,
                    verifiedIndiaCount = verifiedCount,
                    timestampMs = nowMs
                )
                _syncState.value = successState
                successState
            }
            is TmdbApiOutcome.Unauthorized -> {
                preferences.recordSyncFailure(nowMs, TmdbConnectionStatus.INVALID_KEY, outcome.message)
                val err = AmbientMoviesSyncState.Error(outcome.message)
                _syncState.value = err
                err
            }
            is TmdbApiOutcome.RateLimited -> {
                preferences.recordSyncFailure(nowMs, TmdbConnectionStatus.NETWORK_ERROR, outcome.message)
                val err = AmbientMoviesSyncState.Error(outcome.message)
                _syncState.value = err
                err
            }
            is TmdbApiOutcome.NetworkError -> {
                preferences.recordSyncFailure(nowMs, TmdbConnectionStatus.NETWORK_ERROR, outcome.message)
                val state = if (cachedCount > 0) {
                    AmbientMoviesSyncState.OfflineUsingCache(cachedCount)
                } else {
                    AmbientMoviesSyncState.Error(outcome.message)
                }
                _syncState.value = state
                state
            }
            is TmdbApiOutcome.HttpError -> {
                preferences.recordSyncFailure(nowMs, TmdbConnectionStatus.NETWORK_ERROR, outcome.message)
                val err = AmbientMoviesSyncState.Error(outcome.message)
                _syncState.value = err
                err
            }
        }
    }
}
