package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.SonoraDatabase
import data.movies.AmbientMoviesRepository
import data.movies.CachedIndiaMovieEntity
import data.movies.TmdbApiClient
import data.movies.TmdbCredentialVault
import data.preferences.AmbientMoviesPreferences
import data.preferences.AmbientMoviesSettings
import domain.movies.ActiveMovieAmbientResolution
import domain.movies.AmbientMoviesSyncState
import domain.movies.CachedIndiaMovie
import domain.movies.INDIA_MOVIE_TIME_ZONE
import domain.movies.MovieAmbientEventResolver
import domain.movies.MovieAmbientPalette
import domain.movies.MovieAmbientProfile
import domain.movies.MovieAmbientProfileCatalog
import domain.movies.MovieAtmosphereStyle
import domain.movies.MovieDateOverride
import domain.movies.MovieEventLifecycle
import domain.movies.MovieLightingStyle
import domain.movies.MovieParticleMovement
import domain.movies.MovieParticleType
import domain.movies.TmdbConnectionStatus
import domain.movies.TmdbCredentialKind
import domain.movies.TmdbReleaseType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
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
import ui.components.MovieAmbientOverlay
import ui.components.MovieParticlePool
import ui.settings.AmbientMoviesSettingsContent
import ui.settings.InstalledAppVersionInfo
import ui.settings.SettingsAboutContent
import ui.theme.EditorialColors
import java.time.Instant
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36])
class AmbientMoviesSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: SonoraDatabase
    private lateinit var vault: TmdbCredentialVault
    private lateinit var prefs: AmbientMoviesPreferences

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, SonoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        vault = TmdbCredentialVault(context)
        vault.clearCredential()
        prefs = AmbientMoviesPreferences(context)
    }

    @After
    fun tearDown() {
        vault.clearCredential()
        db.close()
    }

    @Test
    fun apiKeyVault_savesEncrypted_validatesTypes_redactsSecrets_andClearsCleanly() = runBlocking {
        // Invalid short key rejected
        assertNotNull(TmdbCredentialVault.validateFormat("short"))
        assertFalse(vault.saveCredential("short"))
        assertFalse(vault.hasCredential())

        // TMDB v3 API key (32-char hex)
        val v3Key = "a1b2c3d4e5f60718293a4b5c6d7e8f90"
        assertEquals(TmdbCredentialKind.V3_API_KEY, TmdbCredentialVault.detectCredentialKind(v3Key))
        assertTrue(vault.saveCredential(v3Key))
        assertTrue(vault.hasCredential())
        assertEquals(v3Key, vault.readCredential())
        assertEquals(TmdbCredentialKind.V3_API_KEY, vault.getCredentialKind())
        assertTrue(vault.getMaskedPreview().endsWith("8f90"))

        // Verify disk never holds plaintext key
        val rawStored = vault.rawStoredCiphertextForTest()
        assertNotNull(rawStored)
        assertFalse(rawStored!!.contains(v3Key))
        assertTrue(rawStored.startsWith("tmdb:enc:v1:"))

        // TMDB v4 Read Access Token (JWT)
        val v4Token = "eyJhbGciOiJIUzI1NiJ9.eyJhdWQiOiIxMjM0NTY3ODkwIn0.signature_payload_token_value_12345"
        assertEquals(TmdbCredentialKind.V4_READ_ACCESS_TOKEN, TmdbCredentialVault.detectCredentialKind("Bearer $v4Token"))
        assertTrue(vault.saveCredential("Bearer $v4Token"))
        assertEquals(v4Token, vault.readCredential())
        assertEquals(TmdbCredentialKind.V4_READ_ACCESS_TOKEN, vault.getCredentialKind())

        // Log/error redaction guarantees no credential leak
        val leaked = "Failed GET https://api.themoviedb.org/3/movie/1?api_key=$v3Key Authorization: Bearer $v4Token"
        val redacted = TmdbCredentialVault.redactCredentialFromText(leaked, v3Key)
        assertFalse(redacted.contains(v3Key))
        assertFalse(redacted.contains(v4Token))
        assertTrue(redacted.contains("api_key=[REDACTED]"))
        assertTrue(redacted.contains("Bearer [REDACTED]"))

        // Clear removes credential completely
        vault.clearCredential()
        assertFalse(vault.hasCredential())
        assertNull(vault.readCredential())
        assertEquals(TmdbCredentialKind.NONE, vault.getCredentialKind())
    }

    @Test
    fun tmdbParser_acceptsOnlyIndiaTheatricalTypes2And3_andRejectsDigitalTvAndForeignDates() {
        // 1. Valid India theatrical (type 3) alongside US theatrical and IN Digital (type 4)
        val mixedJson = """
            {
              "id": 1184776,
              "title": "Ramayana: Part 1",
              "original_title": "रामायण",
              "popularity": 240.5,
              "overview": "Epic theatrical saga",
              "genres": [{"id": 14, "name": "Fantasy"}, {"id": 12, "name": "Adventure"}],
              "keywords": {"keywords": [{"id": 1, "name": "mythology"}]},
              "release_date": "2026-10-30",
              "release_dates": {
                "results": [
                  {
                    "iso_3166_1": "US",
                    "release_dates": [
                      {"release_date": "2026-10-30T00:00:00.000Z", "type": 3}
                    ]
                  },
                  {
                    "iso_3166_1": "IN",
                    "release_dates": [
                      {"release_date": "2026-11-05T00:00:00.000Z", "type": 1},
                      {"release_date": "2026-11-06T00:00:00.000Z", "type": 3},
                      {"release_date": "2027-01-10T00:00:00.000Z", "type": 4}
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val parsed = TmdbApiClient.parseMovieDetailJson(mixedJson, syncedAtEpochMs = 1000L)
        assertNotNull(parsed)
        assertTrue(parsed!!.isVerifiedIndiaTheatrical)
        assertEquals("2026-11-06", parsed.indiaTheatricalDateIso)
        assertEquals(TmdbReleaseType.THEATRICAL, parsed.releaseType)
        assertEquals(listOf("Fantasy", "Adventure"), parsed.genres)
        assertEquals(listOf("mythology"), parsed.keywords)

        // 2. Rejects US theatrical + IN Digital/TV only (no IN type 2 or 3)
        val nonIndianTheatricalJson = """
            {
              "id": 801688,
              "title": "Streaming Only Release",
              "original_title": "Streaming Only Release",
              "release_date": "2026-11-06",
              "release_dates": {
                "results": [
                  {
                    "iso_3166_1": "US",
                    "release_dates": [{"release_date": "2026-11-06T00:00:00.000Z", "type": 3}]
                  },
                  {
                    "iso_3166_1": "IN",
                    "release_dates": [
                      {"release_date": "2026-11-06T00:00:00.000Z", "type": 4},
                      {"release_date": "2026-11-07T00:00:00.000Z", "type": 6}
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val rejected = TmdbApiClient.parseMovieDetailJson(nonIndianTheatricalJson, syncedAtEpochMs = 1000L)
        assertNotNull(rejected)
        assertFalse(rejected!!.isVerifiedIndiaTheatrical)
        assertNull(rejected.indiaTheatricalDateIso)
        assertEquals(0, rejected.releaseType)

        // 3. Accepts IN Limited Theatrical (type 2)
        val limitedJson = """
            {
              "id": 1217494,
              "title": "Toxic: A Fairy Tale for Grown-Ups",
              "original_title": "Toxic",
              "release_dates": {
                "results": [
                  {
                    "iso_3166_1": "IN",
                    "release_dates": [{"release_date": "2026-03-19T00:00:00.000Z", "type": 2}]
                  }
                ]
              }
            }
        """.trimIndent()
        val limited = TmdbApiClient.parseMovieDetailJson(limitedJson)
        assertTrue(limited!!.isVerifiedIndiaTheatrical)
        assertEquals("2026-03-19", limited.indiaTheatricalDateIso)
        assertEquals(TmdbReleaseType.THEATRICAL_LIMITED, limited.releaseType)
    }

    @Test
    fun asiaKolkataTimezone_activatesAtIstStartOfDay_andExpiresAutomaticallyAtIstMidnight() {
        val ramayana = sampleVerifiedMovie(tmdbId = 1184776, title = "Ramayana: Part 1", indiaDate = "2026-11-06")

        // 1 second before midnight IST on Nov 5 (2026-11-05 23:59:59 IST == 2026-11-05T18:29:59Z) -> UPCOMING (never early!)
        val beforeIstMidnight = MovieAmbientEventResolver.currentIndiaDate(Instant.parse("2026-11-05T18:29:59Z"))
        assertEquals(LocalDate.of(2026, 11, 5), beforeIstMidnight)
        val beforeRes = MovieAmbientEventResolver.resolve(
            cachedMovies = listOf(ramayana),
            overrides = emptyMap(),
            todayIst = beforeIstMidnight,
            isEnabled = true,
            selectedActiveMovieId = null
        )
        assertFalse(beforeRes.isEffectActive)
        assertNull(beforeRes.activeProfile)
        assertEquals(MovieEventLifecycle.UPCOMING, beforeRes.allResolvedMovies.first().lifecycle)

        // Exact start of Indian release date (2026-11-06 00:00:00 IST == 2026-11-05T18:30:00Z) -> ACTIVE
        val startOfReleaseDay = MovieAmbientEventResolver.currentIndiaDate(Instant.parse("2026-11-05T18:30:00Z"))
        assertEquals(LocalDate.of(2026, 11, 6), startOfReleaseDay)
        val activeRes = MovieAmbientEventResolver.resolve(
            cachedMovies = listOf(ramayana),
            overrides = emptyMap(),
            todayIst = startOfReleaseDay,
            isEnabled = true,
            selectedActiveMovieId = null
        )
        assertTrue(activeRes.isEffectActive)
        assertEquals("ramayana_celestial_rays", activeRes.activeProfile?.effectProfileId)
        assertEquals(MovieEventLifecycle.RELEASE_DAY_ACTIVE, activeRes.activeEvent?.lifecycle)

        // Last second of Indian release date (2026-11-06 23:59:59 IST == 2026-11-06T18:29:59Z) -> STILL ACTIVE
        val endOfReleaseDay = MovieAmbientEventResolver.currentIndiaDate(Instant.parse("2026-11-06T18:29:59Z"))
        assertEquals(LocalDate.of(2026, 11, 6), endOfReleaseDay)
        assertTrue(
            MovieAmbientEventResolver.resolve(
                cachedMovies = listOf(ramayana),
                overrides = emptyMap(),
                todayIst = endOfReleaseDay,
                isEnabled = true,
                selectedActiveMovieId = null
            ).isEffectActive
        )

        // Exact IST midnight rollover (2026-11-07 00:00:00 IST == 2026-11-06T18:30:00Z) -> EXPIRED & REMOVED
        val afterIstMidnight = MovieAmbientEventResolver.currentIndiaDate(Instant.parse("2026-11-06T18:30:00Z"))
        assertEquals(LocalDate.of(2026, 11, 7), afterIstMidnight)
        val expiredRes = MovieAmbientEventResolver.resolve(
            cachedMovies = listOf(ramayana),
            overrides = emptyMap(),
            todayIst = afterIstMidnight,
            isEnabled = true,
            selectedActiveMovieId = null
        )
        assertFalse(expiredRes.isEffectActive)
        assertNull(expiredRes.activeProfile)
        assertEquals(MovieEventLifecycle.EXPIRED, expiredRes.allResolvedMovies.first().lifecycle)

        // Verify midnight countdown math in IST
        val millisLeft = MovieAmbientEventResolver.millisUntilNextIndiaMidnight(Instant.parse("2026-11-06T18:29:00Z"))
        assertEquals(60_000L, millisLeft)
    }

    @Test
    fun exactMovieMapping_skipsUnmappedMovies_andSupportsMultipleSameDayPriorityAndManualSelection() {
        val today = LocalDate.of(2026, 8, 14)

        // Unmapped movie releasing today MUST NOT trigger any generic movie effect
        val unmappedToday = sampleVerifiedMovie(tmdbId = 9999991, title = "Unmapped Indian Drama", indiaDate = "2026-08-14")
        val unmappedRes = MovieAmbientEventResolver.resolve(
            cachedMovies = listOf(unmappedToday),
            overrides = emptyMap(),
            todayIst = today,
            isEnabled = true,
            selectedActiveMovieId = null
        )
        assertFalse(unmappedRes.isEffectActive)
        assertNull(unmappedRes.activeProfile)
        assertTrue(unmappedRes.activeMappedReleasesToday.isEmpty())

        // Multiple mapped movies on same day: War 2 (priority 92) vs Coolie (priority 90) + Unmapped movie
        val war2 = sampleVerifiedMovie(tmdbId = 1124620, title = "War 2", indiaDate = "2026-08-14", popularity = 180.0)
        val coolie = sampleVerifiedMovie(tmdbId = 1174618, title = "Coolie", indiaDate = "2026-08-14", popularity = 210.0)

        val autoSelected = MovieAmbientEventResolver.resolve(
            cachedMovies = listOf(coolie, unmappedToday, war2),
            overrides = emptyMap(),
            todayIst = today,
            isEnabled = true,
            selectedActiveMovieId = null
        )
        assertTrue(autoSelected.isEffectActive)
        assertEquals(2, autoSelected.activeMappedReleasesToday.size)
        // Highest priority (War 2 = 92 > Coolie = 90) deterministically wins
        assertEquals(1124620, autoSelected.activeEvent?.movie?.tmdbMovieId)
        assertEquals("war2_kinetic_strikes", autoSelected.activeProfile?.effectProfileId)
        assertFalse(autoSelected.isSelectedManually)

        // User manually selects Coolie for today -> Coolie becomes the single active effect
        val userSelected = MovieAmbientEventResolver.resolve(
            cachedMovies = listOf(coolie, unmappedToday, war2),
            overrides = emptyMap(),
            todayIst = today,
            isEnabled = true,
            selectedActiveMovieId = 1174618
        )
        assertTrue(userSelected.isEffectActive)
        assertTrue(userSelected.isSelectedManually)
        assertEquals(1174618, userSelected.activeEvent?.movie?.tmdbMovieId)
        assertEquals("coolie_gilded_steel", userSelected.activeProfile?.effectProfileId)

        // Custom configuration-driven profile activates previously unmapped movie
        val customProfile = MovieAmbientProfile(
            tmdbMovieId = 9999991,
            movieTitle = "Unmapped Indian Drama",
            effectProfileId = "custom_drama_profile",
            profileDisplayName = "Custom Monsoon Glow",
            tagline = "Config-driven custom movie effect",
            backgroundAtmosphere = MovieAtmosphereStyle.MONSOON_NOIR_NEON,
            particleType = MovieParticleType.NEON_RAIN_PRISMS,
            particleMovement = MovieParticleMovement.VERTICAL_SHIMMER_FALL,
            lightingStyle = MovieLightingStyle.DUAL_NEON_WASH,
            ambientPalette = MovieAmbientPalette(0xFF00D4B4, 0xFF6366F1, 0xFFFFFFFF, 0xFF00D4B4, 0xFF05070B),
            priority = 99
        )
        val customRes = MovieAmbientEventResolver.resolve(
            cachedMovies = listOf(unmappedToday, war2),
            overrides = emptyMap(),
            customProfiles = mapOf(9999991 to customProfile),
            todayIst = today,
            isEnabled = true,
            selectedActiveMovieId = null
        )
        assertEquals("custom_drama_profile", customRes.activeProfile?.effectProfileId)

        // Manual release-date override corrects an inaccurate TMDB date
        val wrongDateKalki = sampleVerifiedMovie(tmdbId = 801688, title = "Kalki 2898 AD", indiaDate = "2024-06-27")
        val corrected = MovieAmbientEventResolver.resolve(
            cachedMovies = listOf(wrongDateKalki),
            overrides = mapOf(801688 to MovieDateOverride(801688, "2026-08-14", "Re-release correction")),
            todayIst = today,
            isEnabled = true,
            selectedActiveMovieId = null
        )
        assertTrue(corrected.isEffectActive)
        assertTrue(corrected.activeEvent!!.isManualDateOverride)
        assertEquals("kalki_2898_cosmic_rift", corrected.activeProfile?.effectProfileId)

        // Disabling Ambient Movies immediately removes all Home effects
        val disabled = MovieAmbientEventResolver.resolve(
            cachedMovies = listOf(war2),
            overrides = emptyMap(),
            todayIst = today,
            isEnabled = false,
            selectedActiveMovieId = null
        )
        assertFalse(disabled.isEffectActive)
        assertNull(disabled.activeProfile)
    }

    @Test
    fun repository_syncsFromMockedTmdbApi_handlesOfflineCache_andPreservesVerifiedEvents() = runBlocking {
        val today = LocalDate.of(2026, 11, 6)
        var online = true

        val fakeClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val path = chain.request().url.encodedPath
                val body = when {
                    path.endsWith("/authentication") -> """{"success": true}"""
                    path.endsWith("/discover/movie") -> """{"results": [{"id": 1184776}, {"id": 999888}]}"""
                    path.endsWith("/movie/1184776") -> """
                        {
                          "id": 1184776,
                          "title": "Ramayana: Part 1",
                          "original_title": "Ramayana: Part 1",
                          "popularity": 300.0,
                          "release_dates": {
                            "results": [
                              {"iso_3166_1": "IN", "release_dates": [{"release_date": "2026-11-06T00:00:00.000Z", "type": 3}]}
                            ]
                          }
                        }
                    """.trimIndent()
                    path.endsWith("/movie/999888") -> """
                        {
                          "id": 999888,
                          "title": "Foreign Only Film",
                          "original_title": "Foreign Only Film",
                          "popularity": 50.0,
                          "release_dates": {
                            "results": [
                              {"iso_3166_1": "US", "release_dates": [{"release_date": "2026-11-06T00:00:00.000Z", "type": 3}]}
                            ]
                          }
                        }
                    """.trimIndent()
                    else -> """{"status_message": "Not found"}"""
                }
                val code = if (body.contains("Not found")) 404 else 200
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message(if (code == 200) "OK" else "Not Found")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val repo = AmbientMoviesRepository(
            dao = db.movieAmbientDao(),
            preferences = prefs,
            credentialVault = vault,
            apiClient = TmdbApiClient(
                httpClient = fakeClient,
                baseUrl = "https://api.themoviedb.org/3/".toHttpUrl()
            ),
            isNetworkAvailable = { online },
            clockNowMs = { 1_762_400_000_000L }
        )

        // Save and validate API key -> auto-enables Ambient Movies once verified
        val saveRes = repo.saveApiCredential("a1b2c3d4e5f60718293a4b5c6d7e8f90")
        assertTrue(saveRes.saved)
        val testRes = repo.testApiCredential()
        assertTrue(testRes.connected)
        assertEquals(TmdbConnectionStatus.CONNECTED, testRes.status)
        assertTrue(prefs.settingsFlow.first().enabled)

        // Sync online -> persists verified IN theatrical release to Room
        val syncRes = repo.syncMovies(force = true, todayIst = today)
        assertTrue(syncRes is AmbientMoviesSyncState.Success)
        val cached = repo.cachedMoviesFlow.first()
        assertEquals(2, cached.size)
        val ramayanaCached = cached.first { it.tmdbMovieId == 1184776 }
        assertTrue(ramayanaCached.isVerifiedIndiaTheatrical)
        val foreignCached = cached.first { it.tmdbMovieId == 999888 }
        assertFalse(foreignCached.isVerifiedIndiaTheatrical)

        // Switch offline -> cached verified movie still activates cleanly, unverified stays inactive
        online = false
        val offlineSync = repo.syncMovies(force = true, todayIst = today)
        assertTrue(offlineSync is AmbientMoviesSyncState.OfflineUsingCache)
        val resolvedOffline = MovieAmbientEventResolver.resolve(
            cachedMovies = repo.cachedMoviesFlow.first(),
            overrides = emptyMap(),
            todayIst = today,
            isEnabled = prefs.settingsFlow.first().enabled,
            selectedActiveMovieId = null,
            isUsingOfflineCache = true
        )
        assertTrue(resolvedOffline.isEffectActive)
        assertTrue(resolvedOffline.isUsingOfflineCache)
        assertEquals(1184776, resolvedOffline.activeEvent?.movie?.tmdbMovieId)

        // Clear API key immediately disables Ambient Movies
        repo.clearApiCredential()
        assertFalse(prefs.settingsFlow.first().enabled)
        assertEquals(TmdbConnectionStatus.NOT_CONFIGURED, prefs.settingsFlow.first().connectionStatus)
    }

    @Test
    fun roomMigration15To16_createsAmbientMoviesTablesWithoutLosingExistingData() {
        val dbName = "ambient_movies_mig_test_${System.nanoTime()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val helper = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(15) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL)")
                        db.execSQL("INSERT INTO `playlists` (`name`) VALUES ('My Preserved Playlist')")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        val writable = helper.writableDatabase
        SonoraDatabase.MIGRATION_15_16.migrate(writable)

        // Existing table untouched
        writable.query("SELECT name FROM playlists").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("My Preserved Playlist", cursor.getString(0))
        }
        // New Ambient Movies tables exist and accept writes
        writable.execSQL(
            """
            INSERT INTO `cached_india_movies`
            (`tmdbMovieId`,`title`,`originalTitle`,`indiaTheatricalDateIso`,`releaseType`,`isVerifiedIndiaTheatrical`,`genresCsv`,`keywordsCsv`,`posterPath`,`overview`,`popularity`,`syncedAtEpochMs`,`sourceRegion`)
            VALUES (1184776,'Ramayana: Part 1','Ramayana: Part 1','2026-11-06',3,1,'Fantasy','mythology',NULL,'Epic',250.0,1000,'IN')
            """.trimIndent()
        )
        writable.query("SELECT title FROM cached_india_movies WHERE tmdbMovieId = 1184776").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Ramayana: Part 1", cursor.getString(0))
        }
        writable.close()
        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun movieAmbientOverlay_clearsParticleStateOnDeactivation_andRendersDistinctProfiles() {
        val pool = MovieParticlePool(capacity = 24)
        val kalki = MovieAmbientProfileCatalog.findExactProfile(801688)!!
        val ramayana = MovieAmbientProfileCatalog.findExactProfile(1184776)!!
        assertNotEquals(kalki.effectProfileId, ramayana.effectProfileId)
        assertNotEquals(kalki.backgroundAtmosphere, ramayana.backgroundAtmosphere)
        assertNotEquals(kalki.particleType, ramayana.particleType)
        assertNotEquals(kalki.lightingStyle, ramayana.lightingStyle)

        pool.step(0.03f, kalki, 1f)
        assertTrue(pool.elapsedSec > 0f)
        pool.clearState()
        assertEquals(0f, pool.elapsedSec)
        assertTrue(pool.alpha.all { it == 0f })

        val isActiveState = mutableStateOf(true)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MovieAmbientOverlay(
                profile = kalki,
                isActive = isActiveState.value,
                screenVisible = true,
                reduceAnimations = false,
                testTagName = "home_movie_ambient_overlay"
            )
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(64L)
        composeRule.onNodeWithTag("home_movie_ambient_overlay").assertIsDisplayed()

        // Deactivating clears the overlay completely from composition
        isActiveState.value = false
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(64L)
        composeRule.onNodeWithTag("home_movie_ambient_overlay").assertDoesNotExist()
    }

    @Test
    fun settingsPreviewMode_isTemporaryAndIsolated_andAboutIncludesTmdbAttribution() {
        val colors = EditorialColors.default()
        val today = LocalDate.of(2026, 11, 6)
        val ramayana = sampleVerifiedMovie(1184776, "Ramayana: Part 1", "2026-11-06")
        val resolution = MovieAmbientEventResolver.resolve(
            cachedMovies = listOf(ramayana),
            overrides = emptyMap(),
            todayIst = today,
            isEnabled = false, // Disabled on Home while user previews in Settings
            selectedActiveMovieId = null
        )

        var enableToggledCount = 0
        composeRule.setContent {
            AmbientMoviesSettingsContent(
                settings = AmbientMoviesSettings(
                    enabled = false,
                    connectionStatus = TmdbConnectionStatus.CONNECTED
                ),
                resolution = resolution,
                syncState = AmbientMoviesSyncState.Idle,
                credentialSnapshot = AmbientMoviesRepository.CredentialUiSnapshot(
                    hasCredential = true,
                    kind = TmdbCredentialKind.V3_API_KEY,
                    maskedPreview = "••••••••••••8f90"
                ),
                statusNotice = null,
                isNetworkOnline = true,
                reduceAnimations = false,
                isMusicPlaying = false,
                colors = colors,
                onToggleEnabled = { enableToggledCount++ },
                onToggleSoundReactive = {},
                onSaveApiKey = {},
                onTestApiKey = {},
                onClearApiKey = {},
                onSyncNow = {},
                onClearCache = {},
                onSelectActiveMovie = {},
                onSaveManualDateOverride = { _, _, _ -> },
                onRemoveManualDateOverride = {},
                onBack = {}
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ambient_movies_settings_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("ambient_movies_lazy_column")
            .performScrollToNode(hasTestTag("ambient_movies_security_disclosure"))
        composeRule.onNodeWithTag("ambient_movies_security_disclosure")
            .performScrollTo()
            .assertIsDisplayed()

        // Scroll to Ramayana preview button and pause autoAdvance before opening the animated preview modal
        composeRule.onNodeWithTag("ambient_movies_lazy_column")
            .performScrollToNode(hasTestTag("ambient_movies_preview_1184776"))
        composeRule.onNodeWithTag("ambient_movies_preview_1184776")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.mainClock.autoAdvance = false

        // Tap Preview on Ramayana -> shows temporary isolated preview dialog without toggling Home enable state
        composeRule.onNodeWithTag("ambient_movies_preview_1184776").performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(64L)
        composeRule.onNodeWithTag("ambient_movies_settings_preview_canvas").assertIsDisplayed()
        composeRule.onNodeWithTag("ambient_movies_preview_disclaimer").assertIsDisplayed()
        assertEquals(0, enableToggledCount)

        composeRule.onNodeWithTag("ambient_movies_preview_close_button").performClick()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(64L)
        composeRule.onNodeWithTag("ambient_movies_settings_preview_canvas").assertDoesNotExist()
    }

    @Test
    fun aboutSection_displaysRequiredTmdbAttributionAndLogoWithoutClaimingEndorsement() {
        val colors = EditorialColors.default()
        composeRule.setContent {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                SettingsAboutContent(
                    appVersion = InstalledAppVersionInfo("1.4.3", 10L),
                    colors = colors,
                    reduceAnimations = true,
                    developerPortraitModel = null,
                    linksContent = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("about_tmdb_attribution_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("about_tmdb_logo").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(
            "This application uses TMDB and the TMDB APIs but is not endorsed, certified, or otherwise approved by TMDB.",
            substring = true
        ).performScrollTo().assertIsDisplayed()
    }

    private fun sampleVerifiedMovie(
        tmdbId: Int,
        title: String,
        indiaDate: String,
        popularity: Double = 100.0
    ): CachedIndiaMovie = CachedIndiaMovie(
        tmdbMovieId = tmdbId,
        title = title,
        originalTitle = title,
        indiaTheatricalDateIso = indiaDate,
        releaseType = TmdbReleaseType.THEATRICAL,
        isVerifiedIndiaTheatrical = true,
        genres = listOf("Action"),
        keywords = listOf("india"),
        posterPath = null,
        overview = "",
        popularity = popularity,
        syncedAtEpochMs = 1000L,
        sourceRegion = "IN"
    )
}
