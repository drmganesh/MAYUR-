package com.example

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import data.preferences.AmbientEffectsPreferences
import data.preferences.WeatherAmbientSettings
import data.weather.OpenMeteoGeocodingService
import data.weather.OpenMeteoWeatherService
import data.weather.WeatherHttpTransport
import data.weather.WeatherRepository
import domain.auth.FeatureAccessManager
import domain.auth.RestrictedFeature
import domain.weather.IndianStateOrUt
import domain.weather.LocationSearchState
import domain.weather.OdishaWeatherLocation
import domain.weather.PrimaryAtmosphereType
import domain.weather.RainIntensity
import domain.weather.SolarPositionCalculator
import domain.weather.WeatherAtmosphereEngine
import domain.weather.WeatherEffectMode
import domain.weather.WeatherFetchState
import domain.weather.WeatherLocation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.settings.IndiaWeatherLocationSelectorContent
import ui.settings.WeatherAmbientSettingsContent
import ui.theme.EditorialColors
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class AllIndiaWeatherLocationsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun appContext(): Context = ApplicationProvider.getApplicationContext()

    private fun sampleWeatherJson(
        lat: Double,
        lon: Double,
        timezone: String = "Asia/Kolkata",
        tempC: Double = 28.0,
        apparentTempC: Double = 28.5,
        humidity: Int = 65,
        isDay: Int = 1,
        precipitationMm: Double = 0.0,
        rainMm: Double = 0.0,
        showersMm: Double = 0.0,
        snowfallCm: Double = 0.0,
        weatherCode: Int = 0,
        cloudCover: Int = 15,
        windSpeedKmh: Double = 10.0,
        windDirDeg: Double = 140.0,
        windGustsKmh: Double = 16.0
    ): String = """
        {
          "latitude": $lat,
          "longitude": $lon,
          "timezone": "$timezone",
          "current": {
            "time": "2026-12-03T12:00",
            "temperature_2m": $tempC,
            "relative_humidity_2m": $humidity,
            "apparent_temperature": $apparentTempC,
            "is_day": $isDay,
            "precipitation": $precipitationMm,
            "rain": $rainMm,
            "showers": $showersMm,
            "snowfall": $snowfallCm,
            "weather_code": $weatherCode,
            "cloud_cover": $cloudCover,
            "wind_speed_10m": $windSpeedKmh,
            "wind_direction_10m": $windDirDeg,
            "wind_gusts_10m": $windGustsKmh
          },
          "daily": {
            "time": ["2026-12-03"],
            "sunrise": ["2026-12-03T06:20"],
            "sunset": ["2026-12-03T17:35"]
          },
          "hourly": {
            "time": ["2026-12-03T12:00"],
            "temperature_2m": [$tempC],
            "precipitation": [$precipitationMm],
            "weather_code": [$weatherCode],
            "wind_speed_10m": [$windSpeedKmh]
          }
        }
    """.trimIndent()

    private fun lehLocation() = WeatherLocation(
        id = "openmeteo_1264976",
        name = "Leh",
        district = "Leh",
        state = "Ladakh",
        country = "India",
        countryCode = "IN",
        latitude = 34.1526,
        longitude = 77.5771,
        timezone = "Asia/Kolkata",
        elevationMeters = 3524.0
    )

    private fun mumbaiLocation() = WeatherLocation(
        id = "openmeteo_1275339",
        name = "Mumbai",
        district = "Mumbai Suburban",
        state = "Maharashtra",
        country = "India",
        countryCode = "IN",
        latitude = 19.0760,
        longitude = 72.8777,
        timezone = "Asia/Kolkata",
        elevationMeters = 14.0
    )

    private fun portBlairLocation() = WeatherLocation(
        id = "openmeteo_1259385",
        name = "Port Blair",
        district = "South Andaman",
        state = "Andaman and Nicobar Islands",
        country = "India",
        countryCode = "IN",
        latitude = 11.6234,
        longitude = 92.7265,
        timezone = "Asia/Kolkata",
        elevationMeters = 16.0
    )

    private fun baripadaLocation() = WeatherLocation(
        id = "openmeteo_1277153",
        name = "Baripada",
        district = "Mayurbhanj",
        state = "Odisha",
        country = "India",
        countryCode = "IN",
        latitude = 21.9347,
        longitude = 86.7247,
        timezone = "Asia/Kolkata",
        elevationMeters = 45.0
    )

    @Test
    fun `01 - Catalog covers all 28 Indian states and all 8 Union Territories with GeoNames alias normalization`() {
        val expectedStates = listOf(
            "Andhra Pradesh", "Arunachal Pradesh", "Assam", "Bihar", "Chhattisgarh",
            "Goa", "Gujarat", "Haryana", "Himachal Pradesh", "Jharkhand", "Karnataka",
            "Kerala", "Madhya Pradesh", "Maharashtra", "Manipur", "Meghalaya", "Mizoram",
            "Nagaland", "Odisha", "Punjab", "Rajasthan", "Sikkim", "Tamil Nadu",
            "Telangana", "Tripura", "Uttar Pradesh", "Uttarakhand", "West Bengal"
        )
        val expectedUts = listOf(
            "Andaman and Nicobar Islands", "Chandigarh",
            "Dadra and Nagar Haveli and Daman and Diu", "Delhi",
            "Jammu and Kashmir", "Ladakh", "Lakshadweep", "Puducherry"
        )

        assertEquals(28, IndianStateOrUt.STATES.size)
        assertEquals(8, IndianStateOrUt.UNION_TERRITORIES.size)
        assertEquals(36, IndianStateOrUt.entries.size)

        val actualStateNames = IndianStateOrUt.STATES.map { it.displayName }
        val actualUtNames = IndianStateOrUt.UNION_TERRITORIES.map { it.displayName }
        expectedStates.forEach { state -> assertTrue("Missing state: $state", state in actualStateNames) }
        expectedUts.forEach { ut -> assertTrue("Missing UT: $ut", ut in actualUtNames) }

        assertEquals(IndianStateOrUt.ODISHA, IndianStateOrUt.fromAdminName("Orissa"))
        assertEquals(IndianStateOrUt.ODISHA, IndianStateOrUt.fromAdminName("State of Odisha"))
        assertEquals(IndianStateOrUt.DELHI, IndianStateOrUt.fromAdminName("National Capital Territory of Delhi"))
        assertEquals(IndianStateOrUt.DELHI, IndianStateOrUt.fromAdminName("NCT of Delhi"))
        assertEquals(IndianStateOrUt.MAHARASHTRA, IndianStateOrUt.fromAdminName("State of Mahārāshtra"))
        assertEquals(IndianStateOrUt.PUDUCHERRY, IndianStateOrUt.fromAdminName("Pondicherry"))
        assertEquals(IndianStateOrUt.ANDAMAN_AND_NICOBAR_ISLANDS, IndianStateOrUt.fromAdminName("Andaman and Nicobar"))
        assertEquals(IndianStateOrUt.DADRA_AND_NAGAR_HAVELI_AND_DAMAN_AND_DIU, IndianStateOrUt.fromAdminName("Daman and Diu"))
        assertEquals(IndianStateOrUt.UTTARAKHAND, IndianStateOrUt.fromAdminName("Uttaranchal"))
        assertEquals(IndianStateOrUt.LADAKH, IndianStateOrUt.fromAdminName("Union Territory of Ladakh"))
    }

    @Test
    fun `02 - Open-Meteo Geocoding URL enforces countryCode IN, rejects non-India places, and caches queries`() = runBlocking {
        val capturedUrls = mutableListOf<String>()
        val geocodingPayload = """
            {
              "results": [
                {
                  "id": 1275817,
                  "name": "Bhubaneswar",
                  "latitude": 20.27241,
                  "longitude": 85.83385,
                  "elevation": 45.0,
                  "country_code": "IN",
                  "country": "India",
                  "admin1": "Orissa",
                  "admin2": "Khordha",
                  "timezone": "Asia/Kolkata"
                },
                {
                  "id": 9999999,
                  "name": "Bhubaneswar Foreign",
                  "latitude": 40.7128,
                  "longitude": -74.0060,
                  "country_code": "US",
                  "country": "United States",
                  "admin1": "New York",
                  "timezone": "America/New_York"
                }
              ]
            }
        """.trimIndent()

        val service = OpenMeteoGeocodingService(
            transport = WeatherHttpTransport { url ->
                capturedUrls += url
                geocodingPayload
            }
        )

        val result = service.searchLocations("Bhubaneswar, Odisha")
        assertTrue(result.isSuccess)
        val locations = result.getOrThrow()
        assertEquals(1, locations.size)
        assertEquals("Bhubaneswar", locations.first().name)
        assertEquals("Khordha", locations.first().district)
        assertEquals("Odisha", locations.first().state)
        assertEquals("India", locations.first().country)
        assertEquals("IN", locations.first().countryCode)
        assertEquals(45.0, locations.first().elevationMeters!!, 0.01)

        val sentUrl = capturedUrls.single()
        assertTrue(sentUrl.startsWith("https://geocoding-api.open-meteo.com/v1/search?"))
        assertTrue(sentUrl.contains("countryCode=IN"))
        assertTrue(sentUrl.contains("language=en"))
        assertTrue(sentUrl.contains("format=json"))
        assertTrue(sentUrl.contains("name=Bhubaneswar"))

        // Second identical query uses bounded in-memory cache
        val cachedResult = service.searchLocations("Bhubaneswar, Odisha")
        assertTrue(cachedResult.isSuccess)
        assertEquals(1, capturedUrls.size)
    }

    @Test
    fun `03 - Disambiguates similarly named places across states and tolerates missing administrative metadata`() = runBlocking {
        val aurangabadPayload = """
            {
              "results": [
                {
                  "id": 1278149,
                  "name": "Aurangabad",
                  "latitude": 19.87757,
                  "longitude": 75.34226,
                  "elevation": 568.0,
                  "country_code": "IN",
                  "country": "India",
                  "admin1": "Maharashtra",
                  "admin2": "Chhatrapati Sambhajinagar",
                  "timezone": "Asia/Kolkata"
                },
                {
                  "id": 1278150,
                  "name": "Aurangabad",
                  "latitude": 24.75204,
                  "longitude": 84.3742,
                  "elevation": 108.0,
                  "country_code": "IN",
                  "country": "India",
                  "admin1": "Bihar",
                  "admin2": "Aurangabad",
                  "timezone": "Asia/Kolkata"
                },
                {
                  "id": 8888001,
                  "name": "Remote Hamlet",
                  "latitude": 27.1234,
                  "longitude": 88.5678,
                  "country_code": "IN"
                }
              ]
            }
        """.trimIndent()

        val service = OpenMeteoGeocodingService(
            transport = WeatherHttpTransport { aurangabadPayload }
        )

        val allMatches = service.searchLocations("Aurangabad").getOrThrow()
        assertEquals(3, allMatches.size)
        val states = allMatches.map { it.state }.toSet()
        assertTrue("Maharashtra" in states)
        assertTrue("Bihar" in states)

        val minimalPlace = allMatches.first { it.name == "Remote Hamlet" }
        assertNull(minimalPlace.district)
        assertEquals("", minimalPlace.state)
        assertEquals("India", minimalPlace.country)
        assertEquals("Asia/Kolkata", minimalPlace.timezone)
        assertNull(minimalPlace.elevationMeters)
        assertEquals("Remote Hamlet, India", minimalPlace.fullDisplayName)

        val biharOnly = service.searchLocations("Aurangabad", stateFilter = IndianStateOrUt.BIHAR).getOrThrow()
        assertEquals(1, biharOnly.size)
        assertEquals("Bihar", biharOnly.first().state)
        assertEquals(24.75204, biharOnly.first().latitude, 0.001)

        val maharashtraQualified = service.searchLocations("Aurangabad, Maharashtra").getOrThrow()
        assertEquals(1, maharashtraQualified.size)
        assertEquals("Maharashtra", maharashtraQualified.first().state)
    }

    @Test
    fun `04 - Weather effects strictly match the selected India location and never render another city's weather`() {
        val leh = lehLocation()
        val mumbai = mumbaiLocation()
        val nightTime = ZonedDateTime.of(LocalDate.of(2026, 1, 15), LocalTime.of(22, 0), SolarPositionCalculator.INDIA_ZONE)

        val lehSnowSnap = OpenMeteoWeatherService.parseForecastJson(
            location = leh,
            rawJson = sampleWeatherJson(
                lat = leh.latitude,
                lon = leh.longitude,
                tempC = -4.2,
                apparentTempC = -7.8,
                isDay = 0,
                precipitationMm = 2.4,
                snowfallCm = 2.1,
                weatherCode = 73,
                cloudCover = 96,
                windSpeedKmh = 18.0
            ),
            fetchedAtEpochMs = 1_760_000_000_000L
        )
        val mumbaiRainSnap = OpenMeteoWeatherService.parseForecastJson(
            location = mumbai,
            rawJson = sampleWeatherJson(
                lat = mumbai.latitude,
                lon = mumbai.longitude,
                tempC = 27.5,
                apparentTempC = 30.1,
                isDay = 1,
                precipitationMm = 12.8,
                rainMm = 12.8,
                weatherCode = 65,
                cloudCover = 100,
                windSpeedKmh = 26.0
            ),
            fetchedAtEpochMs = 1_760_000_000_000L
        )

        val lehSettings = WeatherAmbientSettings.DEFAULT.copy(
            mode = WeatherEffectMode.AUTOMATIC,
            selectedLocation = leh
        )
        val mumbaiSettings = WeatherAmbientSettings.DEFAULT.copy(
            mode = WeatherEffectMode.AUTOMATIC,
            selectedLocation = mumbai
        )

        val lehPlan = WeatherAtmosphereEngine.resolvePlan(lehSettings, lehSnowSnap, now = nightTime)
        assertTrue(lehPlan.isActive)
        assertEquals(PrimaryAtmosphereType.SNOWFALL, lehPlan.primary)
        assertTrue(lehPlan.snowDensityFactor > 0.3f)

        val mumbaiPlan = WeatherAtmosphereEngine.resolvePlan(mumbaiSettings, mumbaiRainSnap, now = nightTime)
        assertTrue(mumbaiPlan.isActive)
        assertEquals(PrimaryAtmosphereType.HEAVY_RAIN, mumbaiPlan.primary)
        assertEquals(RainIntensity.HEAVY, mumbaiPlan.rainIntensity)
        assertEquals(0f, mumbaiPlan.snowDensityFactor, 0.001f)

        val mismatchedPlan = WeatherAtmosphereEngine.resolvePlan(mumbaiSettings, lehSnowSnap, now = nightTime)
        assertFalse("Weather effects must NEVER render for a different city than selected", mismatchedPlan.isActive)
    }

    @Test
    fun `05 - Saved locations support adding across India, switching, removing, and surviving app restart`() = runBlocking {
        val prefs = AmbientEffectsPreferences(appContext())
        prefs.resetWeatherSettingsToDefaults()

        val initial = prefs.weatherAmbientSettingsFlow.first()
        assertEquals(5, initial.savedLocations.size)
        assertEquals(OdishaWeatherLocation.PAIKAMAL.id, initial.selectedLocation.id)

        val mumbai = mumbaiLocation()
        val leh = lehLocation()
        val portBlair = portBlairLocation()
        val baripada = baripadaLocation()

        prefs.saveAndSelectLocation(mumbai)
        prefs.saveAndSelectLocation(leh)
        prefs.saveAndSelectLocation(portBlair)
        prefs.saveAndSelectLocation(baripada)

        val afterAdds = prefs.weatherAmbientSettingsFlow.first()
        assertEquals(baripada.id, afterAdds.selectedLocation.id)
        assertTrue(afterAdds.savedLocations.any { it.id == mumbai.id && it.state == "Maharashtra" })
        assertTrue(afterAdds.savedLocations.any { it.id == leh.id && it.state == "Ladakh" })
        assertTrue(afterAdds.savedLocations.any { it.id == portBlair.id && it.state == "Andaman and Nicobar Islands" })

        val restartedPrefs = AmbientEffectsPreferences(appContext())
        val afterRestart = restartedPrefs.weatherAmbientSettingsFlow.first()
        assertEquals("Last selected location must survive app restart", baripada.id, afterRestart.selectedLocation.id)
        assertEquals("Baripada", afterRestart.selectedLocation.name)
        assertEquals(afterAdds.savedLocations.size, afterRestart.savedLocations.size)

        restartedPrefs.updateWeatherSettings { it.copy(selectedLocation = leh) }
        assertEquals(leh.id, restartedPrefs.weatherAmbientSettingsFlow.first().selectedLocation.id)

        val updatedAfterRemove = restartedPrefs.removeSavedLocation(leh.id)
        assertFalse(updatedAfterRemove.selectedLocation.id == leh.id)
        val afterRemoval = restartedPrefs.weatherAmbientSettingsFlow.first()
        assertFalse(afterRemoval.savedLocations.any { it.id == leh.id })
        assertEquals(updatedAfterRemove.selectedLocation.id, afterRemoval.selectedLocation.id)

        val idsToRemove = afterRemoval.savedLocations.drop(1).map { it.id }
        idsToRemove.forEach { restartedPrefs.removeSavedLocation(it) }
        val lastRemaining = restartedPrefs.weatherAmbientSettingsFlow.first()
        assertEquals(1, lastRemaining.savedLocations.size)
        val singleId = lastRemaining.savedLocations.single().id
        val blockedRemove = restartedPrefs.removeSavedLocation(singleId)
        assertEquals("Must not remove the final remaining location", 1, blockedRemove.savedLocations.size)
        assertEquals(singleId, blockedRemove.selectedLocation.id)

        prefs.resetWeatherSettingsToDefaults()
    }

    @Test
    fun `06 - Weather caching, stale refresh on app active, offline fallback, and switching protection work cleanly`() = runBlocking {
        val prefs = AmbientEffectsPreferences(appContext())
        prefs.resetWeatherSettingsToDefaults()

        var nowMs = 1_760_000_000_000L
        var networkOnline = true
        var fetchCalls = 0
        val mumbai = mumbaiLocation()
        val portBlair = portBlairLocation()

        val transport = WeatherHttpTransport { url ->
            fetchCalls += 1
            if (!networkOnline) throw IOException("Offline")
            if (url.contains("latitude=${mumbai.latitude}")) {
                sampleWeatherJson(lat = mumbai.latitude, lon = mumbai.longitude, tempC = 30.4, weatherCode = 61, rainMm = 2.0, precipitationMm = 2.0)
            } else {
                sampleWeatherJson(lat = portBlair.latitude, lon = portBlair.longitude, tempC = 29.1, weatherCode = 2, cloudCover = 55)
            }
        }

        val repo = WeatherRepository(
            preferences = prefs,
            service = OpenMeteoWeatherService(transport),
            clockEpochMs = { nowMs },
            isNetworkAvailable = { networkOnline }
        )

        val firstState = repo.refreshWeather(mumbai, force = true)
        assertTrue(firstState is WeatherFetchState.Success && !firstState.isOfflineCache)
        assertEquals(30.4, firstState.latestSnapshot!!.temperatureC, 0.01)
        assertEquals(1, fetchCalls)

        nowMs += 3L * 60L * 1000L
        val freshAppActive = repo.refreshIfStaleOnAppActive(mumbai)
        assertTrue(freshAppActive is WeatherFetchState.Success)
        assertEquals(1, fetchCalls)

        nowMs += 25L * 60L * 1000L
        val staleAppActive = repo.refreshIfStaleOnAppActive(mumbai)
        assertTrue(staleAppActive is WeatherFetchState.Success)
        assertEquals(2, fetchCalls)

        repo.showCachedOrLoadingForLocation(portBlair)
        assertTrue(repo.selectedWeatherState.value is WeatherFetchState.Loading)
        assertNull(repo.selectedWeatherState.value.latestSnapshot)

        networkOnline = false
        val uncachedOffline = repo.refreshWeather(portBlair, force = true)
        assertTrue(uncachedOffline is WeatherFetchState.Error)
        assertNull(uncachedOffline.latestSnapshot)

        val restartedRepo = WeatherRepository(
            preferences = prefs,
            service = OpenMeteoWeatherService(transport),
            clockEpochMs = { nowMs },
            isNetworkAvailable = { false }
        )
        restartedRepo.hydrateCacheFromDisk(mumbai)
        val offlineMumbai = restartedRepo.refreshWeather(mumbai, force = true)
        assertTrue(offlineMumbai is WeatherFetchState.Success && offlineMumbai.isOfflineCache)
        assertEquals(30.4, offlineMumbai.latestSnapshot!!.temperatureC, 0.01)

        prefs.resetWeatherSettingsToDefaults()
    }

    @Test
    fun `07 - Auth rules enforce OFF default, guest preview only, no auto-enable on sign-in, and zero location permissions`() {
        val ctx = appContext()
        val requested = ctx.packageManager.getPackageInfo(
            ctx.packageName,
            PackageManager.GET_PERMISSIONS
        ).requestedPermissions?.toList().orEmpty()
        assertFalse(requested.contains("android.permission.ACCESS_FINE_LOCATION"))
        assertFalse(requested.contains("android.permission.ACCESS_COARSE_LOCATION"))
        assertFalse(requested.contains("android.permission.ACCESS_BACKGROUND_LOCATION"))

        assertEquals(WeatherEffectMode.OFF, WeatherAmbientSettings.DEFAULT.mode)
        assertFalse(FeatureAccessManager.canAccess(RestrictedFeature.AMBIENT_WEATHER, isSignedIn = false))
        assertTrue(FeatureAccessManager.canAccess(RestrictedFeature.AMBIENT_WEATHER, isSignedIn = true))

        val restrictedNames = RestrictedFeature.entries.map { it.name }
        assertFalse(restrictedNames.any { it.contains("ONLINE_MUSIC") || it.contains("ONLINE_VIDEO") })

        composeRule.mainClock.autoAdvance = false
        var signInPromptCount = 0
        var uiSettings by mutableStateOf(WeatherAmbientSettings.DEFAULT)
        var searchState by mutableStateOf<LocationSearchState>(LocationSearchState.Idle)

        composeRule.setContent {
            WeatherAmbientSettingsContent(
                settings = uiSettings,
                fetchState = WeatherFetchState.Idle,
                locationSummaries = emptyMap(),
                colors = EditorialColors.default(),
                onSelectLocation = { loc -> uiSettings = uiSettings.copy(selectedLocation = loc) },
                onSaveLocation = { loc -> uiSettings = uiSettings.copy(selectedLocation = loc) },
                onUpdateSettings = { transform -> uiSettings = transform(uiSettings) },
                onRefreshWeather = {},
                onResetSettings = {},
                onBack = {},
                locationSearchState = searchState,
                onSearchLocations = { q, _ ->
                    searchState = LocationSearchState.Results(q, null, listOf(lehLocation()))
                },
                isSignedIn = false,
                onRequestSignIn = { signInPromptCount += 1 }
            )
        }

        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag("weather_guest_signin_banner").assertIsDisplayed()

        composeRule.onNodeWithTag("weather_settings_lazy_column").performScrollToKey("weather_mode_card")
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag("weather_mode_automatic").performClick()
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals(1, signInPromptCount)
        assertEquals(WeatherEffectMode.OFF, uiSettings.mode)

        composeRule.onNodeWithTag("weather_settings_lazy_column").performScrollToKey("weather_locations_header")
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag("open_india_location_selector_button").performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag("india_location_selector_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("india_location_save_button").performClick()
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals(2, signInPromptCount)
    }

    @Test
    fun `08 - Signed-in India location selector UI flow searches, filters by State or UT, previews, and saves`() {
        composeRule.mainClock.autoAdvance = false
        val mumbai = mumbaiLocation()
        val leh = lehLocation()
        val portBlair = portBlairLocation()

        var lastQuery = ""
        var lastStateFilter: IndianStateOrUt? = null
        var searchState by mutableStateOf<LocationSearchState>(LocationSearchState.Idle)
        var savedResult: WeatherLocation? = null
        var cancelled = false

        composeRule.setContent {
            IndiaWeatherLocationSelectorContent(
                initialSelectedLocation = WeatherLocation.DEFAULT,
                searchState = searchState,
                isSignedIn = true,
                colors = EditorialColors.default(),
                onSearch = { q, filter ->
                    lastQuery = q
                    lastStateFilter = filter
                    val catalog = listOf(mumbai, leh, portBlair)
                    val filtered = catalog.filter { loc ->
                        val matchesFilter = filter == null || filter.matchesAdmin(loc.state)
                        val matchesQuery = q.isBlank() ||
                            loc.name.contains(q, ignoreCase = true) ||
                            loc.state.contains(q, ignoreCase = true)
                        matchesFilter && matchesQuery
                    }
                    searchState = if (filtered.isEmpty()) {
                        LocationSearchState.Empty(q, filter)
                    } else {
                        LocationSearchState.Results(q, filter, filtered)
                    }
                },
                onClearSearch = { searchState = LocationSearchState.Idle },
                onSaveLocation = { savedResult = it },
                onRequestSignIn = {},
                onCancel = { cancelled = true }
            )
        }

        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag("india_location_selector_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("india_state_filter_button").performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag("india_state_picker_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("india_state_picker_search").performTextInput("Ladakh")
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag("state_filter_${IndianStateOrUt.LADAKH.id}").performClick()
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals(IndianStateOrUt.LADAKH, lastStateFilter)

        composeRule.onNodeWithTag("india_location_search_field").performTextInput("Leh")
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals("Leh", lastQuery)

        composeRule.onNodeWithTag("india_search_result_${leh.id}").assertIsDisplayed()
        composeRule.onNodeWithTag("india_search_result_${leh.id}").performClick()
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNodeWithTag("india_selected_location_preview").assertIsDisplayed()
        composeRule.onNodeWithText("Leh, Ladakh").assertIsDisplayed()

        composeRule.onNodeWithTag("india_location_save_button").performClick()
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals(leh, savedResult)
        assertFalse(cancelled)
    }
}
