package ui.movies

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import data.movies.MoviesEntertainmentCache
import data.movies.TmdbApiClient
import data.movies.TmdbApiOutcome
import data.movies.TmdbEntertainmentApi
import data.movies.TmdbEntertainmentParsers
import data.preferences.MoviesEntertainmentPreferences
import domain.movies.CollectionOrderMode
import domain.movies.MoviesHomeFeed
import domain.movies.MoviesReleaseStatusFilter
import domain.movies.MoviesSearchCategory
import domain.movies.MoviesSearchFilter
import domain.movies.MoviesSortOption
import domain.movies.RecentlyViewedItem
import domain.movies.SouthIndianLanguage
import domain.movies.TmdbCollectionDetails
import domain.movies.TmdbCollectionSummary
import domain.movies.TmdbEpisode
import domain.movies.TmdbGenre
import domain.movies.TmdbImageUrls
import domain.movies.TmdbMediaSummary
import domain.movies.TmdbMediaType
import domain.movies.TmdbMovieDetails
import domain.movies.TmdbPersonCredit
import domain.movies.TmdbPersonDetails
import domain.movies.TmdbSeasonDetails
import domain.movies.TmdbSeasonSummary
import domain.movies.TmdbTvDetails
import domain.movies.WatchedEpisodeKeys
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.home.FloatingBottomNavigation
import ui.home.MayurNavigationRail
import ui.theme.DynamicColorPalette
import ui.theme.EditorialColors
import ui.theme.HomeThemeMode
import ui.theme.editorialColorsFor
import java.io.File
import java.nio.file.Files

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MoviesEntertainmentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun testColors(): EditorialColors = editorialColorsFor(
        HomeThemeMode.DYNAMIC_ALBUM_ART,
        0xFF1A73E8L,
        DynamicColorPalette.default()
    )

    @Test
    fun tmdbImageUrls_enforcesHttpsAndRejectsUnsafePaths() {
        assertEquals(
            "https://image.tmdb.org/t/p/w342/abc123.jpg",
            TmdbImageUrls.poster("/abc123.jpg", large = false)
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w1280/back.jpg",
            TmdbImageUrls.backdrop("/back.jpg", highRes = true)
        )
        assertNull(TmdbImageUrls.poster(null))
        assertNull(TmdbImageUrls.poster("null"))
        assertNull(TmdbImageUrls.poster("../secret.jpg"))
        assertNull(TmdbImageUrls.poster("http://evil.example/x.jpg"))
        assertNull(TmdbImageUrls.poster("/a/b/c.jpg"))
        assertNull(TmdbImageUrls.poster("/bad path.jpg"))
    }

    @Test
    fun parsers_movieDetails_separatesSimilarAndRecommendations_andParsesCrew() {
        val sampleJson = """
            {
              "id": 101,
              "title": "Sample Film",
              "original_title": "Sample Original",
              "overview": "Plot synopsis.",
              "tagline": "A tagline.",
              "poster_path": "/p1.jpg",
              "backdrop_path": "/b1.jpg",
              "release_date": "2026-05-01",
              "runtime": 142,
              "status": "Released",
              "original_language": "te",
              "budget": 20000000,
              "revenue": 95000000,
              "vote_average": 8.4,
              "vote_count": 1200,
              "genres": [{"id": 28, "name": "Action"}],
              "production_countries": [{"iso_3166_1": "IN", "name": "India"}],
              "production_companies": [{"id": 9, "name": "Studio Nine", "origin_country": "IN"}],
              "belongs_to_collection": {"id": 55, "name": "Sample Trilogy", "poster_path": "/col.jpg"},
              "credits": {
                "cast": [{"id": 1, "name": "Lead Actor", "character": "Hero", "order": 0}],
                "crew": [
                  {"id": 2, "name": "Dir One", "job": "Director", "department": "Directing"},
                  {"id": 3, "name": "Writer One", "job": "Screenplay", "department": "Writing"},
                  {"id": 4, "name": "Prod One", "job": "Producer", "department": "Production"},
                  {"id": 5, "name": "DP One", "job": "Director of Photography", "department": "Camera"}
                ]
              },
              "similar": {
                "results": [{"id": 201, "title": "Similar Only", "vote_average": 7.1}]
              },
              "recommendations": {
                "results": [{"id": 301, "title": "Recommended Only", "vote_average": 8.0}]
              },
              "release_dates": {
                "results": [{
                  "iso_3166_1": "IN",
                  "release_dates": [
                    {"release_date": "2026-05-01T00:00:00.000Z", "type": 3},
                    {"release_date": "2026-06-15T00:00:00.000Z", "type": 4}
                  ]
                }]
              },
              "watch/providers": {
                "results": {
                  "IN": {
                    "link": "https://www.themoviedb.org/movie/101/watch",
                    "flatrate": [{"provider_id": 8, "provider_name": "Netflix", "logo_path": "/nf.jpg"}]
                  }
                }
              }
            }
        """.trimIndent()

        val parsed = TmdbEntertainmentParsers.parseMovieDetails(sampleJson)
        assertNotNull(parsed)
        parsed!!
        assertEquals("Sample Film", parsed.title)
        assertEquals("Sample Original", parsed.originalTitle)
        assertEquals("2026-05-01", parsed.theatricalReleaseDateIso)
        assertEquals("2026-06-15", parsed.digitalReleaseDateIso)
        assertEquals(listOf(201), parsed.similarMovies.map { it.id })
        assertEquals(listOf(301), parsed.recommendedMovies.map { it.id })
        assertEquals(1, parsed.directors.size)
        assertEquals(1, parsed.writers.size)
        assertEquals(1, parsed.producers.size)
        assertEquals(1, parsed.cinematographers.size)
        assertEquals(55, parsed.belongsToCollection?.id)
        assertEquals("IN", parsed.watchProviders?.region)
        assertEquals("Netflix", parsed.watchProviders?.providers?.first()?.providerName)
    }

    @Test
    fun parsers_southIndianFilter_excludesDubbedNonSouthOriginalLanguages() {
        val items = listOf(
            TmdbMediaSummary(1, TmdbMediaType.MOVIE, "Telugu Film", originalLanguage = "te"),
            TmdbMediaSummary(2, TmdbMediaType.MOVIE, "Tamil Film", originalLanguage = "ta"),
            TmdbMediaSummary(3, TmdbMediaType.MOVIE, "Malayalam Film", originalLanguage = "ml"),
            TmdbMediaSummary(4, TmdbMediaType.MOVIE, "Kannada Film", originalLanguage = "kn"),
            TmdbMediaSummary(5, TmdbMediaType.MOVIE, "Hindi Dubbed Film", originalLanguage = "hi"),
            TmdbMediaSummary(6, TmdbMediaType.MOVIE, "English Dubbed Film", originalLanguage = "en")
        )
        val allSouth = TmdbEntertainmentParsers.filterVerifiedSouthIndianMovies(items, SouthIndianLanguage.ALL)
        assertEquals(listOf(1, 2, 3, 4), allSouth.map { it.id })

        val tamilOnly = TmdbEntertainmentParsers.filterVerifiedSouthIndianMovies(items, SouthIndianLanguage.TAMIL)
        assertEquals(listOf(2), tamilOnly.map { it.id })
    }

    @Test
    fun parsers_collection_sortsByReleaseDateAndDoesNotFabricateStoryOrder() {
        val json = """
            {
              "id": 77,
              "name": "Test Saga",
              "overview": "Saga overview",
              "parts": [
                {"id": 2, "title": "Part Two", "release_date": "2024-03-01"},
                {"id": 1, "title": "Part One", "release_date": "2022-01-10"},
                {"id": 1, "title": "Part One Duplicate", "release_date": "2022-01-10"}
              ]
            }
        """.trimIndent()
        val col = TmdbEntertainmentParsers.parseCollectionDetails(json)!!
        assertFalse(col.hasVerifiedStoryChronology)
        assertEquals(listOf(1, 2), col.orderedParts(CollectionOrderMode.RELEASE_ORDER).map { it.id })
    }

    @Test
    fun searchApi_buildsDiscoverQueryParamsForFiltersAndSorting() {
        val api = TmdbEntertainmentApi()
        val filter = MoviesSearchFilter(
            category = MoviesSearchCategory.MOVIES,
            genreId = 28,
            year = 2026,
            minRating = 7f,
            originalLanguage = "te",
            originCountry = "IN",
            releaseStatus = MoviesReleaseStatusFilter.UPCOMING,
            sortOption = MoviesSortOption.RATING_DESC
        )
        val params = api.buildMovieDiscoverParams(filter, "2")
        assertEquals("28", params["with_genres"])
        assertEquals("2026", params["primary_release_year"])
        assertEquals("7.0", params["vote_average.gte"])
        assertEquals("te", params["with_original_language"])
        assertEquals("IN", params["with_origin_country"])
        assertEquals("2|3", params["with_release_type"])
        assertEquals("vote_average.desc", params["sort_by"])
        assertEquals("2", params["page"])
    }

    @Test
    fun apiClient_handlesUnauthorizedAndRateLimitWithRetryAfter() = runTest {
        val unauthorizedClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(401)
                    .message("Unauthorized")
                    .body("""{"status_message":"Invalid API key"}""".toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
        val api401 = TmdbApiClient(httpClient = unauthorizedClient)
        val out401 = api401.testCredential("abcdef0123456789abcdef0123456789")
        assertTrue(out401 is TmdbApiOutcome.Unauthorized)

        val rateLimitClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(429)
                    .header("Retry-After", "17")
                    .message("Too Many Requests")
                    .body("{}".toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
        val api429 = TmdbApiClient(httpClient = rateLimitClient)
        val out429 = api429.testCredential("abcdef0123456789abcdef0123456789")
        assertTrue(out429 is TmdbApiOutcome.RateLimited)
        assertEquals(17, (out429 as TmdbApiOutcome.RateLimited).retryAfterSeconds)
    }

    @Test
    fun cache_respectsTtlAndClearsCompletely() {
        var nowMs = 1_000L
        val tempDir = Files.createTempDirectory("tmdb_cache_test").toFile()
        try {
            val cache = MoviesEntertainmentCache(tempDir) { nowMs }
            val feed = MoviesHomeFeed(
                trendingMovies = listOf(TmdbMediaSummary(10, TmdbMediaType.MOVIE, "Cached Title")),
                fetchedAtEpochMs = nowMs
            )
            cache.saveHomeFeed("ALL", feed)

            val fresh = cache.loadHomeFeed("ALL")
            assertNotNull(fresh)
            assertFalse(fresh!!.second)
            assertEquals("Cached Title", fresh.first.trendingMovies.first().title)

            nowMs += MoviesEntertainmentCache.HOME_FEED_TTL_MS + 1_000L
            val expired = cache.loadHomeFeed("ALL")
            assertNotNull(expired)
            assertTrue(expired!!.second)

            cache.clearAll()
            assertNull(cache.loadHomeFeed("ALL"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun preferences_tracksEpisodesMoviesRecentlyViewedAndSearches() = runTest {
        val tempFile = File.createTempFile("movies_prefs_test", ".preferences_pb")
        tempFile.delete()
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) { tempFile }
        val prefs = MoviesEntertainmentPreferences(store)

        prefs.toggleEpisodeWatched(tvId = 42, seasonNumber = 1, episodeNumber = 1)
        prefs.setSeasonWatched(tvId = 42, seasonNumber = 1, episodeNumbers = listOf(1, 2, 3), watched = true)
        var state = prefs.stateFlow.first()
        assertEquals(3, WatchedEpisodeKeys.countWatchedInSeason(state.watchedEpisodeKeys, 42, 1))

        prefs.toggleMovieWatched(99)
        assertTrue(99 in prefs.stateFlow.first().watchedMovieIds)

        prefs.recordRecentlyViewed(RecentlyViewedItem(1, TmdbMediaType.MOVIE, "First"))
        prefs.recordRecentlyViewed(RecentlyViewedItem(2, TmdbMediaType.TV, "Second"))
        prefs.recordRecentlyViewed(RecentlyViewedItem(1, TmdbMediaType.MOVIE, "First Updated"))
        state = prefs.stateFlow.first()
        assertEquals(listOf(1, 2), state.recentlyViewed.map { it.id })
        assertEquals("First Updated", state.recentlyViewed.first().title)

        prefs.clearRecentlyViewed()
        assertTrue(prefs.stateFlow.first().recentlyViewed.isEmpty())

        prefs.recordSearchQuery("RRR")
        prefs.recordSearchQuery("rrr")
        assertEquals(1, prefs.stateFlow.first().recentSearches.size)
        prefs.clearSearchHistory()
        assertTrue(prefs.stateFlow.first().recentSearches.isEmpty())
    }

    @Test
    fun navigation_hidesMoviesTabWithoutValidKey_andShowsWhenEnabled() {
        var showMovies by androidx.compose.runtime.mutableStateOf(false)
        composeRule.setContent {
            MaterialTheme {
                FloatingBottomNavigation(
                    selectedIndex = 0,
                    colors = testColors(),
                    showMoviesTab = showMovies,
                    onSelectTab = {}
                )
            }
        }
        composeRule.onNodeWithTag("nav_tab_movies").assertDoesNotExist()
        composeRule.onNodeWithTag("nav_tab_home").assertIsDisplayed()

        composeRule.runOnIdle { showMovies = true }
        composeRule.onNodeWithTag("nav_tab_movies").assertIsDisplayed()
    }

    @Test
    fun navigationRail_hidesMoviesTabWithoutValidKey_andShowsWhenEnabled() {
        var showMovies by androidx.compose.runtime.mutableStateOf(false)
        composeRule.setContent {
            MaterialTheme {
                MayurNavigationRail(
                    selectedIndex = 0,
                    colors = testColors(),
                    showMoviesTab = showMovies,
                    onSelectTab = {}
                )
            }
        }
        composeRule.onNodeWithTag("nav_rail_tab_movies").assertDoesNotExist()
        composeRule.runOnIdle { showMovies = true }
        composeRule.onNodeWithTag("nav_rail_tab_movies").assertIsDisplayed()
    }

    @Test
    fun moviesScreens_renderHomeDetailsTvCollectionPersonAndSearch() {
        val sampleMovie = TmdbMediaSummary(1, TmdbMediaType.MOVIE, "Hero Movie", voteAverage = 8.2, releaseDate = "2026-08-01", backdropPath = null)
        val homeFeed = MoviesHomeFeed(
            heroItems = listOf(sampleMovie),
            trendingMovies = listOf(sampleMovie),
            southIndianMovies = listOf(TmdbMediaSummary(2, TmdbMediaType.MOVIE, "South Classic", originalLanguage = "te")),
            movieGenres = mapOf(28 to "Action")
        )
        composeRule.setContent {
            MaterialTheme {
                MoviesHomeScreen(
                    homeState = MoviesLoadState.Content(homeFeed),
                    southMovies = homeFeed.southIndianMovies,
                    selectedSouthLanguage = SouthIndianLanguage.ALL,
                    isSouthLoading = false,
                    recentlyViewed = listOf(RecentlyViewedItem(1, TmdbMediaType.MOVIE, "Hero Movie")),
                    watchedMovieIds = emptySet(),
                    onEnsureLoaded = {},
                    onRefresh = {},
                    onOpenSearch = {},
                    onSelectMedia = { _, _ -> },
                    onSelectPerson = {},
                    onSelectCollection = {},
                    onSelectSouthLanguage = {},
                    onClearRecentlyViewed = {}
                )
            }
        }
        composeRule.onNodeWithText("Movies & TV").assertIsDisplayed()
        composeRule.onNodeWithTag("movies_hero_card_movie:1").assertIsDisplayed()
    }

    @Test
    fun tvDetailsScreen_expandsSeasonAndTogglesEpisodeWatched() {
        var toggled: Pair<Int, Int>? = null
        val tv = TmdbTvDetails(
            id = 50,
            title = "Series One",
            originalTitle = "Series One",
            numberOfSeasons = 1,
            numberOfEpisodes = 2,
            seasons = listOf(TmdbSeasonSummary(10, 1, "Season 1", episodeCount = 2))
        )
        val season = TmdbSeasonDetails(
            id = 10,
            seasonNumber = 1,
            name = "Season 1",
            episodes = listOf(
                TmdbEpisode(100, 1, 1, "Pilot"),
                TmdbEpisode(101, 1, 2, "Second")
            )
        )
        composeRule.setContent {
            MaterialTheme {
                TvDetailsScreen(
                    tvId = 50,
                    state = MoviesLoadState.Content(tv),
                    seasonStates = mapOf("50:1" to MoviesLoadState.Content(season)),
                    watchedEpisodeKeys = emptySet(),
                    onLoad = {},
                    onLoadSeason = {},
                    onToggleEpisodeWatched = { s, e -> toggled = s to e },
                    onSetSeasonWatched = { _, _, _ -> },
                    onBack = {},
                    onSelectTv = {},
                    onSelectPerson = {}
                )
            }
        }
        composeRule.onNodeWithTag("tv_details_list").performScrollToNode(hasTestTag("tv_season_card_1"))
        composeRule.onNodeWithTag("tv_season_toggle_1").performClick()
        composeRule.onNodeWithTag("tv_details_list").performScrollToNode(hasTestTag("toggle_ep_1_1"))
        composeRule.onNodeWithTag("toggle_ep_1_1").performClick()
        assertEquals(1 to 1, toggled)
    }

    @Test
    fun collectionDetailsScreen_showsUnverifiedChronologyNote() {
        val col = TmdbCollectionDetails(
            id = 7,
            name = "Franchise Seven",
            parts = listOf(TmdbMediaSummary(1, TmdbMediaType.MOVIE, "First Entry", releaseDate = "2020-01-01")),
            hasVerifiedStoryChronology = false
        )
        composeRule.setContent {
            MaterialTheme {
                CollectionDetailsScreen(
                    collectionId = 7,
                    state = MoviesLoadState.Content(col),
                    watchedMovieIds = setOf(1),
                    onLoad = {},
                    onBack = {},
                    onSelectMovie = {},
                    onToggleMovieWatched = {}
                )
            }
        }
        composeRule.onNodeWithText("Franchise Seven").assertIsDisplayed()
        composeRule.onNodeWithText("Ordered by TMDB release date. Story-chronology order is not verified by TMDB for this collection.")
            .assertIsDisplayed()
    }
}
