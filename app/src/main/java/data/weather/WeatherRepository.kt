package data.weather

import android.util.Log
import data.preferences.AmbientEffectsPreferences
import domain.weather.OdishaWeatherLocation
import domain.weather.WeatherFetchState
import domain.weather.WeatherLocation
import domain.weather.WeatherSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val WEATHER_REPO_TAG = "WeatherRepository"

/**
 * Coordinates Open-Meteo public weather fetching, DataStore caching, offline fallback,
 * rate-limited periodic refreshes (every 20 minutes while active), stale-on-resume refreshes,
 * and per-location summaries across all saved India locations.
 *
 * Guarantees:
 * - Never fabricates weather data when offline without a prior valid cache.
 * - Never overwrites the currently selected location's UI/effects with an out-of-order response
 *   for a different city.
 * - Preserves the last valid cached weather data if a refresh fails.
 */
class WeatherRepository(
    private val preferences: AmbientEffectsPreferences,
    private val service: OpenMeteoWeatherService = OpenMeteoWeatherService(),
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
    private val isNetworkAvailable: () -> Boolean = { true }
) {
    companion object {
        /** Standard periodic & app-active stale refresh interval (20 minutes). */
        const val PERIODIC_REFRESH_INTERVAL_MS = 20L * 60L * 1000L

        /** Minimum freshness window before a non-forced location switch re-fetches from network. */
        const val MIN_FRESH_CACHE_MS = 5L * 60L * 1000L

        /** Maximum number of background summary refreshes per settings open to respect free API limits. */
        private const val MAX_SUMMARY_REFRESH_BATCH = 5
    }

    private val fetchMutex = Mutex()

    @Volatile
    private var activeLocationId: String? = null

    private val _selectedWeatherState = MutableStateFlow<WeatherFetchState>(WeatherFetchState.Idle)
    val selectedWeatherState: StateFlow<WeatherFetchState> = _selectedWeatherState.asStateFlow()

    private val _cachedSnapshotsByLocation = MutableStateFlow<Map<String, WeatherSnapshot>>(emptyMap())
    val cachedSnapshotsByLocation: StateFlow<Map<String, WeatherSnapshot>> = _cachedSnapshotsByLocation.asStateFlow()

    suspend fun hydrateCacheFromDisk(selectedLocation: WeatherLocation) {
        activeLocationId = selectedLocation.id
        val rawMap = runCatching { preferences.cachedWeatherJsonByLocationFlow.first() }.getOrDefault(emptyMap())
        val parsed = buildMap {
            for ((locId, json) in rawMap) {
                OpenMeteoWeatherService.deserializeCachedSnapshot(json)?.let { snap ->
                    put(locId, snap)
                }
            }
        }
        _cachedSnapshotsByLocation.value = parsed
        val selectedCached = parsed[selectedLocation.id]
        if (selectedCached != null) {
            val current = _selectedWeatherState.value
            if (current is WeatherFetchState.Idle || current.latestSnapshot?.locationId != selectedLocation.id) {
                _selectedWeatherState.value = WeatherFetchState.Success(
                    snapshot = selectedCached,
                    isOfflineCache = true
                )
            }
        }
    }

    suspend fun hydrateCacheFromDisk(selectedLocation: OdishaWeatherLocation) =
        hydrateCacheFromDisk(selectedLocation.toWeatherLocation())

    suspend fun refreshWeather(
        location: WeatherLocation,
        force: Boolean = false
    ): WeatherFetchState = fetchMutex.withLock {
        activeLocationId = location.id
        val now = clockEpochMs()
        val cached = _cachedSnapshotsByLocation.value[location.id]

        if (!force && cached != null && (now - cached.fetchedAtEpochMs) in 0L until MIN_FRESH_CACHE_MS) {
            val freshState = WeatherFetchState.Success(snapshot = cached, isOfflineCache = false)
            if (activeLocationId == location.id) {
                _selectedWeatherState.value = freshState
            }
            return@withLock freshState
        }

        if (!isNetworkAvailable()) {
            val offlineState = buildFallbackState(cached, "Offline — showing cached weather when available")
            if (activeLocationId == location.id) {
                _selectedWeatherState.value = offlineState
            }
            return@withLock offlineState
        }

        if (activeLocationId == location.id) {
            _selectedWeatherState.value = WeatherFetchState.Loading(previousSnapshot = cached)
        }

        val result = service.fetchCurrentWeather(location = location, nowEpochMs = now)
        result.fold(
            onSuccess = { snapshot ->
                _cachedSnapshotsByLocation.update { it + (location.id to snapshot) }
                val serialized = OpenMeteoWeatherService.serializeSnapshotToCacheJson(snapshot)
                preferences.saveCachedWeatherJson(location.id, serialized)
                val success = WeatherFetchState.Success(snapshot = snapshot, isOfflineCache = false)
                if (activeLocationId == location.id) {
                    _selectedWeatherState.value = success
                }
                success
            },
            onFailure = { error ->
                Log.w(WEATHER_REPO_TAG, "Weather fetch failed for ${location.name}: ${error.message}")
                val fallbackState = buildFallbackState(
                    cached = cached,
                    errorMessage = "Weather temporarily unavailable (offline or network error)"
                )
                if (activeLocationId == location.id) {
                    _selectedWeatherState.value = fallbackState
                }
                fallbackState
            }
        )
    }

    suspend fun refreshWeather(
        location: OdishaWeatherLocation,
        force: Boolean = false
    ): WeatherFetchState = refreshWeather(location.toWeatherLocation(), force = force)

    suspend fun refreshIfStaleOnAppActive(location: WeatherLocation): WeatherFetchState {
        val now = clockEpochMs()
        val cached = _cachedSnapshotsByLocation.value[location.id]
        if (cached != null && (now - cached.fetchedAtEpochMs) in 0L until PERIODIC_REFRESH_INTERVAL_MS) {
            val currentState = _selectedWeatherState.value
            if (currentState.latestSnapshot?.locationId != location.id) {
                activeLocationId = location.id
                _selectedWeatherState.value = WeatherFetchState.Success(
                    snapshot = cached,
                    isOfflineCache = cached.isFromCache
                )
            }
            return WeatherFetchState.Success(snapshot = cached, isOfflineCache = cached.isFromCache)
        }
        return refreshWeather(location = location, force = false)
    }

    fun showCachedOrLoadingForLocation(location: WeatherLocation) {
        activeLocationId = location.id
        val cached = _cachedSnapshotsByLocation.value[location.id]
        _selectedWeatherState.value = if (cached != null) {
            WeatherFetchState.Success(snapshot = cached, isOfflineCache = cached.isFromCache)
        } else {
            WeatherFetchState.Loading(previousSnapshot = null)
        }
    }

    suspend fun selectAndRefreshLocation(
        location: WeatherLocation,
        force: Boolean = false
    ): WeatherFetchState {
        showCachedOrLoadingForLocation(location)
        return refreshWeather(location = location, force = force)
    }

    suspend fun selectAndRefreshLocation(
        location: OdishaWeatherLocation,
        force: Boolean = false
    ): WeatherFetchState = selectAndRefreshLocation(location.toWeatherLocation(), force = force)

    suspend fun refreshSavedLocationSummariesIfStale(
        savedLocations: List<WeatherLocation>,
        activeLocation: WeatherLocation
    ) {
        if (!isNetworkAvailable()) return
        val now = clockEpochMs()
        var fetchedCount = 0
        for (loc in savedLocations) {
            if (loc.id.equals(activeLocation.id, ignoreCase = true)) continue
            if (fetchedCount >= MAX_SUMMARY_REFRESH_BATCH) break
            val existing = _cachedSnapshotsByLocation.value[loc.id]
            if (existing != null && (now - existing.fetchedAtEpochMs) in 0L until PERIODIC_REFRESH_INTERVAL_MS) {
                continue
            }
            val res = service.fetchCurrentWeather(location = loc, nowEpochMs = now)
            res.onSuccess { snapshot ->
                fetchedCount += 1
                _cachedSnapshotsByLocation.update { it + (loc.id to snapshot) }
                val serialized = OpenMeteoWeatherService.serializeSnapshotToCacheJson(snapshot)
                preferences.saveCachedWeatherJson(loc.id, serialized)
            }
        }
    }

    suspend fun refreshLocationSummariesIfStale(activeLocation: OdishaWeatherLocation) {
        refreshSavedLocationSummariesIfStale(
            savedLocations = WeatherLocation.DEFAULT_SAVED_PRESETS,
            activeLocation = activeLocation.toWeatherLocation()
        )
    }

    fun removeCachedSnapshot(locationId: String) {
        _cachedSnapshotsByLocation.update { it - locationId }
    }

    private fun buildFallbackState(
        cached: WeatherSnapshot?,
        errorMessage: String
    ): WeatherFetchState {
        return if (cached != null) {
            WeatherFetchState.Success(
                snapshot = cached.copy(isFromCache = true),
                isOfflineCache = true
            )
        } else {
            WeatherFetchState.Error(
                message = errorMessage,
                cachedSnapshot = null
            )
        }
    }
}
