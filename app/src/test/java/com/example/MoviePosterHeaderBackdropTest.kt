package com.example

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil.ComponentRegistry
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.DefaultRequestOptions
import coil.request.Disposable
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.ImageResult
import coil.request.SuccessResult
import com.example.model.Song
import com.example.model.UserProfile
import domain.home.HomeMusicMode
import domain.movies.CachedIndiaMovie
import domain.movies.MovieAmbientEventResolver
import domain.movies.MoviePosterBackdropResolver
import domain.movies.MoviePosterBackdropState
import domain.movies.TmdbPosterImageSize
import domain.movies.TmdbReleaseType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.components.MoviePosterHeaderBackdrop
import ui.home.GreetingHeader
import ui.home.YourMixSection
import ui.theme.EditorialColors
import java.io.IOException
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class MoviePosterHeaderBackdropTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun appContext(): Context = ApplicationProvider.getApplicationContext()

    private fun fakeMovie(
        tmdbId: Int,
        title: String,
        indiaReleaseDateIso: String?,
        posterPath: String?,
        verified: Boolean = indiaReleaseDateIso != null,
        popularity: Double = 250.0
    ): CachedIndiaMovie = CachedIndiaMovie(
        tmdbMovieId = tmdbId,
        title = title,
        originalTitle = title,
        indiaTheatricalDateIso = indiaReleaseDateIso,
        releaseType = if (verified) TmdbReleaseType.THEATRICAL else 0,
        isVerifiedIndiaTheatrical = verified,
        genres = listOf("Action", "Sci-Fi"),
        keywords = listOf("epic"),
        posterPath = posterPath,
        overview = "Official theatrical release",
        popularity = popularity,
        syncedAtEpochMs = 1_700_000_000_000L
    )

    private fun fakeImageLoader(succeed: Boolean): ImageLoader = object : ImageLoader {
        override val defaults: DefaultRequestOptions = DefaultRequestOptions()
        override val components: ComponentRegistry = ComponentRegistry()
        override val memoryCache: MemoryCache? = null
        override val diskCache: DiskCache? = null

        override fun enqueue(request: ImageRequest): Disposable {
            val result = buildResult(request)
            val deferred: Deferred<ImageResult> = CompletableDeferred(result)
            request.target?.let { target ->
                if (result is SuccessResult) {
                    target.onSuccess(result.drawable)
                } else if (result is ErrorResult) {
                    target.onError(result.drawable)
                }
            }
            return object : Disposable {
                override val job: Deferred<ImageResult> = deferred
                override val isDisposed: Boolean = true
                override fun dispose() = Unit
            }
        }

        override suspend fun execute(request: ImageRequest): ImageResult = buildResult(request)

        override fun newBuilder(): ImageLoader.Builder = ImageLoader.Builder(appContext())

        override fun shutdown() = Unit

        private fun buildResult(request: ImageRequest): ImageResult = if (succeed) {
            SuccessResult(
                drawable = ColorDrawable(Color.rgb(28, 42, 74)),
                request = request,
                dataSource = coil.decode.DataSource.DISK
            )
        } else {
            ErrorResult(
                drawable = null,
                request = request,
                throwable = IOException("Simulated poster load failure")
            )
        }
    }

    @Test
    fun `01 - Poster URL resolver uses official TMDB poster path and rejects invalid or missing posters`() {
        assertEquals(
            "https://image.tmdb.org/t/p/w780/kalkiOriginalPoster.jpg",
            MoviePosterBackdropResolver.resolveOriginalPosterUrl("/kalkiOriginalPoster.jpg")
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w500/ramayanaPoster.jpg",
            MoviePosterBackdropResolver.resolveOriginalPosterUrl("ramayanaPoster.jpg", TmdbPosterImageSize.W500)
        )
        assertEquals(
            "https://image.tmdb.org/t/p/original/pushpa2.jpg",
            MoviePosterBackdropResolver.resolveOriginalPosterUrl("https://image.tmdb.org/t/p/original/pushpa2.jpg")
        )

        // Never returns a random/fallback poster when missing, blank, "null", insecure, or malformed
        assertNull(MoviePosterBackdropResolver.resolveOriginalPosterUrl(null))
        assertNull(MoviePosterBackdropResolver.resolveOriginalPosterUrl(""))
        assertNull(MoviePosterBackdropResolver.resolveOriginalPosterUrl("   "))
        assertNull(MoviePosterBackdropResolver.resolveOriginalPosterUrl("null"))
        assertNull(MoviePosterBackdropResolver.resolveOriginalPosterUrl("http://insecure.example/poster.jpg"))
        assertNull(MoviePosterBackdropResolver.resolveOriginalPosterUrl("/../secret.jpg"))
        assertNull(MoviePosterBackdropResolver.resolveOriginalPosterUrl("/nested/path.jpg"))
    }

    @Test
    fun `02 - Backdrop activates strictly on Indian release date and removes itself automatically after release day`() {
        val releaseDay = LocalDate.of(2026, 11, 6)
        val ramayana = fakeMovie(
            tmdbId = 1184776, // Built-in mapped profile: Ramayana: Part 1
            title = "Ramayana: Part 1",
            indiaReleaseDateIso = "2026-11-06",
            posterPath = "/ramayana_official_in.jpg"
        )

        // Day before release -> inactive
        val beforeRes = MovieAmbientEventResolver.resolve(
            cachedMovies = listOf(ramayana),
            overrides = emptyMap(),
            todayIst = releaseDay.minusDays(1),
            isEnabled = true,
            selectedActiveMovieId = null
        )
        assertFalse(MoviePosterBackdropResolver.resolveForHome(beforeRes).hasValidPoster)

        // Exact Indian theatrical release date -> active with exact original poster URL & deterministic cache key
        val onDayRes = MovieAmbientEventResolver.resolve(
            cachedMovies = listOf(ramayana),
            overrides = emptyMap(),
            todayIst = releaseDay,
            isEnabled = true,
            selectedActiveMovieId = null
        )
        val activeBackdrop = MoviePosterBackdropResolver.resolveForHome(onDayRes)
        assertTrue(activeBackdrop.hasValidPoster)
        assertEquals(1184776, activeBackdrop.tmdbMovieId)
        assertEquals("https://image.tmdb.org/t/p/w780/ramayana_official_in.jpg", activeBackdrop.posterUrl)
        assertEquals("mayur_movie_poster_1184776_w780_ramayana_official_in.jpg", activeBackdrop.cacheKey)

        // Day after release -> automatically expired & normal Home background restored
        val afterRes = MovieAmbientEventResolver.resolve(
            cachedMovies = listOf(ramayana),
            overrides = emptyMap(),
            todayIst = releaseDay.plusDays(1),
            isEnabled = true,
            selectedActiveMovieId = null
        )
        assertFalse(MoviePosterBackdropResolver.resolveForHome(afterRes).hasValidPoster)

        // Feature disabled on release day -> inactive
        val disabledRes = MovieAmbientEventResolver.resolve(
            cachedMovies = listOf(ramayana),
            overrides = emptyMap(),
            todayIst = releaseDay,
            isEnabled = false,
            selectedActiveMovieId = null
        )
        assertFalse(MoviePosterBackdropResolver.resolveForHome(disabledRes).hasValidPoster)

        // Missing poster_path on active movie -> inactive (no random fallback poster)
        val noPosterRes = MovieAmbientEventResolver.resolve(
            cachedMovies = listOf(ramayana.copy(posterPath = null)),
            overrides = emptyMap(),
            todayIst = releaseDay,
            isEnabled = true,
            selectedActiveMovieId = null
        )
        assertFalse(MoviePosterBackdropResolver.resolveForHome(noPosterRes).hasValidPoster)
    }

    @Test
    fun `03 - Same-day multiple movie releases use the currently selected active movie poster`() {
        val sharedDate = LocalDate.of(2026, 11, 6)
        val ramayana = fakeMovie(
            tmdbId = 1184776, // Priority 100
            title = "Ramayana: Part 1",
            indiaReleaseDateIso = "2026-11-06",
            posterPath = "/ramayana_poster.jpg"
        )
        val kalki = fakeMovie(
            tmdbId = 801688, // Priority 96
            title = "Kalki 2898 AD",
            indiaReleaseDateIso = "2026-11-06",
            posterPath = "/kalki_poster.jpg"
        )

        // Default selection -> highest priority movie poster (Ramayana)
        val defaultRes = MovieAmbientEventResolver.resolve(
            cachedMovies = listOf(ramayana, kalki),
            overrides = emptyMap(),
            todayIst = sharedDate,
            isEnabled = true,
            selectedActiveMovieId = null
        )
        val defaultBackdrop = MoviePosterBackdropResolver.resolveForHome(defaultRes)
        assertEquals("https://image.tmdb.org/t/p/w780/ramayana_poster.jpg", defaultBackdrop.posterUrl)

        // User selects Kalki 2898 AD for today -> backdrop switches to Kalki's original poster
        val selectedRes = MovieAmbientEventResolver.resolve(
            cachedMovies = listOf(ramayana, kalki),
            overrides = emptyMap(),
            todayIst = sharedDate,
            isEnabled = true,
            selectedActiveMovieId = 801688
        )
        val selectedBackdrop = MoviePosterBackdropResolver.resolveForHome(selectedRes)
        assertEquals(801688, selectedBackdrop.tmdbMovieId)
        assertEquals("https://image.tmdb.org/t/p/w780/kalki_poster.jpg", selectedBackdrop.posterUrl)
    }

    @Test
    fun `04 - Active poster renders behind Home header without blocking any header buttons or Your Mix`() {
        val backdrop = MoviePosterBackdropState(
            isActive = true,
            tmdbMovieId = 801688,
            movieTitle = "Kalki 2898 AD",
            posterUrl = "https://image.tmdb.org/t/p/w780/kalki_poster.jpg",
            cacheKey = "mayur_movie_poster_801688_w780_kalki_poster.jpg",
            palette = null
        )
        val colors = EditorialColors.default()
        var avatarClicks = 0
        var modeClicks = 0
        var settingsClicks = 0
        var mixClicks = 0

        composeRule.setContent {
            Box(modifier = Modifier.fillMaxSize()) {
                MoviePosterHeaderBackdrop(
                    backdropState = backdrop,
                    colors = colors,
                    headerHeightDp = 310.dp,
                    reduceAnimations = true,
                    imageLoaderOverride = fakeImageLoader(succeed = true),
                    modifier = Modifier.align(Alignment.TopCenter)
                )
                Column(modifier = Modifier.fillMaxSize()) {
                    GreetingHeader(
                        greeting = "Good evening",
                        userProfile = UserProfile(),
                        colors = colors,
                        activeMode = HomeMusicMode.ONLINE,
                        reduceAnimations = true,
                        onAvatarClick = { avatarClicks++ },
                        onDiscoveryClick = { modeClicks++ },
                        onSettingsClick = { settingsClicks++ }
                    )
                    YourMixSection(
                        contributorsSummary = "Sai Abhyankkar, G. V. Prakash Kumar",
                        artistChips = emptyList(),
                        isMixPlaying = false,
                        hasTracks = true,
                        colors = colors,
                        onPlayMix = { mixClicks++ },
                        onShuffleMix = {},
                        onArtistChipClick = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_movie_poster_header_backdrop").assertIsDisplayed()

        // All Home header interactive elements remain fully clickable above the poster backdrop
        composeRule.onNodeWithTag("header_profile_avatar").performClick()
        composeRule.onNodeWithTag("discovery_icon_button").performClick()
        composeRule.onNodeWithTag("header_settings_button").performClick()
        composeRule.onNodeWithTag("your_mix_heading").performClick()
        composeRule.waitForIdle()

        assertEquals(1, avatarClicks)
        assertEquals(1, modeClicks)
        assertEquals(1, settingsClicks)
        assertEquals(1, mixClicks)
    }

    @Test
    fun `05 - Failed poster load or inactive state preserves normal Home background without random artwork`() {
        val activeBackdrop = MoviePosterBackdropState(
            isActive = true,
            tmdbMovieId = 1184776,
            movieTitle = "Ramayana: Part 1",
            posterUrl = "https://image.tmdb.org/t/p/w780/broken_poster.jpg",
            cacheKey = "mayur_movie_poster_1184776_w780_broken_poster.jpg",
            palette = null
        )

        composeRule.setContent {
            Box(modifier = Modifier.fillMaxSize()) {
                MoviePosterHeaderBackdrop(
                    backdropState = activeBackdrop,
                    colors = EditorialColors.default(),
                    headerHeightDp = 300.dp,
                    reduceAnimations = true,
                    imageLoaderOverride = fakeImageLoader(succeed = false)
                )
            }
        }

        composeRule.waitForIdle()
        // When poster loading fails, the loaded backdrop layer is never shown
        composeRule.onNodeWithTag("home_movie_poster_header_backdrop").assertDoesNotExist()
    }
}
