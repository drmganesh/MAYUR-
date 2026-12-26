package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.example.model.MiniPlayerStyle
import com.example.model.PlaybackInfo
import com.example.model.Song
import com.example.util.AlbumArtHelper
import data.artwork.ArtworkDisplayRole
import com.example.util.ScrollFrameBudgetEvaluator
import com.example.util.ScrollPerformanceMonitor
import data.preferences.WeatherAmbientSettings
import domain.festival.FestivalEffectId
import domain.festival.FestivalRenderPlan
import domain.motion.EffectiveMotionState
import domain.weather.WeatherAtmospherePlan
import domain.weather.WeatherSurfaceRole
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.components.FestivalAnimationRenderer
import ui.components.FloatingMiniPlayer
import ui.components.WeatherAtmosphereOverlay
import ui.motion.horizontalSwipeNavigation
import ui.theme.EditorialColors
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ScrollPerformanceOptimizationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun frameBudgetEvaluator_scalesAccuratelyFor60_90_120Hz() {
        val budget60 = ScrollFrameBudgetEvaluator.computeFrameBudgetNanos(60f)
        val budget90 = ScrollFrameBudgetEvaluator.computeFrameBudgetNanos(90f)
        val budget120 = ScrollFrameBudgetEvaluator.computeFrameBudgetNanos(120f)

        assertTrue(budget60 in 16_600_000L..16_700_000L)
        assertTrue(budget90 in 11_100_000L..11_200_000L)
        assertTrue(budget120 in 8_300_000L..8_400_000L)

        // 12ms frame is smooth at 60Hz, borderline/smooth at 90Hz with 1ms margin, janky at 120Hz
        assertFalse(ScrollFrameBudgetEvaluator.isJankyFrame(12_000_000L, budget60))
        assertFalse(ScrollFrameBudgetEvaluator.isJankyFrame(12_000_000L, budget90))
        assertTrue(ScrollFrameBudgetEvaluator.isJankyFrame(12_000_000L, budget120))
    }

    @Test
    fun scrollPerformanceMonitor_tracksJankRatioAndResetsCleanly() {
        val monitor = ScrollPerformanceMonitor()
        // Record 29 smooth frames and 1 janky frame at 60Hz
        repeat(29) {
            monitor.recordFrameDurationForTest(10_000_000L, overrideRefreshHz = 60f)
        }
        monitor.recordFrameDurationForTest(28_000_000L, overrideRefreshHz = 60f)

        val snap = monitor.snapshot.value
        assertEquals(30, snap.totalFrames)
        assertEquals(1, snap.jankyFrames)
        assertEquals(28_000_000L, snap.worstFrameNanos)
        assertTrue(snap.jankPercent in 3.0f..3.5f)

        monitor.reset()
        val resetSnap = monitor.snapshot.value
        assertEquals(0, resetSnap.totalFrames)
        assertEquals(0, resetSnap.jankyFrames)
        assertEquals(0L, resetSnap.worstFrameNanos)
    }

    @Test
    fun albumArtDecodeBounds_areStrictlyOrderedByRole() {
        val thumb = AlbumArtHelper.targetDimensionForRole(ArtworkDisplayRole.THUMBNAIL)
        val card = AlbumArtHelper.targetDimensionForRole(ArtworkDisplayRole.CARD)
        val header = AlbumArtHelper.targetDimensionForRole(ArtworkDisplayRole.ALBUM_HEADER)
        val nowPlaying = AlbumArtHelper.targetDimensionForRole(ArtworkDisplayRole.NOW_PLAYING)

        assertTrue("Thumbnail should decode smallest", thumb < card)
        assertTrue("Card should decode smaller than album header", card < header)
        assertTrue("Album header should decode smaller than full-screen Now Playing", header < nowPlaying)
        assertTrue("Card decode bound should stay memory-efficient (<= 512px)", card <= 512)
    }

    @Test
    fun ambientScrollProviderToggle_causesZeroParentRecompositions() {
        val isScrollingState = mutableStateOf(false)
        val parentRecompositions = AtomicInteger(0)

        val weatherPlan = WeatherAtmospherePlan.INACTIVE.copy(
            isActive = true,
            rainDensityFactor = 0.55f,
            summaryLabel = "Light rain"
        )
        val festivalPlan = FestivalRenderPlan.INACTIVE.copy(
            isActive = true,
            effectId = FestivalEffectId.DIWALI_FIREWORKS,
            particleLimit = 24,
            opacityScale = 0.5f,
            speedMultiplier = 1f,
            minFrameIntervalNanos = 16_000_000L,
            isStaticReducedMotion = false
        )
        val colors = EditorialColors.default()

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            SideEffect { parentRecompositions.incrementAndGet() }
            val scrollingProvider: () -> Boolean = { isScrollingState.value }
            Box(modifier = Modifier.size(320.dp)) {
                WeatherAtmosphereOverlay(
                    plan = weatherPlan,
                    settings = WeatherAmbientSettings.DEFAULT,
                    colors = colors,
                    surfaceRole = WeatherSurfaceRole.HomeBackground,
                    isActive = true,
                    screenVisible = true,
                    isScrollingProvider = scrollingProvider
                )
                FestivalAnimationRenderer(
                    plan = festivalPlan,
                    colors = colors,
                    screenVisible = true,
                    isScrollingProvider = scrollingProvider
                )
            }
        }

        composeRule.mainClock.advanceTimeBy(120L)
        val baselineCount = parentRecompositions.get()
        assertTrue(baselineCount >= 1)

        // Toggle scroll start -> scroll stop multiple times; parent must NOT recompose
        isScrollingState.value = true
        composeRule.mainClock.advanceTimeBy(120L)
        isScrollingState.value = false
        composeRule.mainClock.advanceTimeBy(120L)
        isScrollingState.value = true
        composeRule.mainClock.advanceTimeBy(120L)
        isScrollingState.value = false
        composeRule.mainClock.advanceTimeBy(120L)

        assertEquals(
            "Scrolling toggles via isScrollingProvider must not trigger parent recompositions",
            baselineCount,
            parentRecompositions.get()
        )
    }

    @Test
    fun floatingMiniPlayer_isolatesPlaybackProgressAndVisualizerTicks() {
        val hostRecompositions = AtomicInteger(0)
        val song = Song(
            id = 42L,
            title = "Midnight Raga",
            artist = "Mayur Ensemble",
            album = "Starlight",
            albumId = 7L,
            durationMs = 200_000L,
            uri = android.net.Uri.EMPTY,
            dataPath = "",
            mimeType = "audio/mpeg",
            sizeBytes = 4_200_000L
        )
        val statusSummary = PlaybackInfo(
            isPlaying = true,
            currentPositionMs = 0L,
            durationMs = 200_000L
        )
        val livePlaybackFlow = MutableStateFlow(statusSummary)
        val liveFreqFlow = MutableStateFlow(FloatArray(16) { 0.1f })

        composeRule.setContent {
            MiniPlayerHostCounter(hostRecompositions) {
                FloatingMiniPlayer(
                    song = song,
                    playbackInfo = statusSummary,
                    colors = EditorialColors.default(),
                    onTogglePlayPause = {},
                    onPlayNext = {},
                    onPlayPrevious = {},
                    onClick = {},
                    miniPlayerStyle = MiniPlayerStyle.FLOATING_PILL,
                    playbackInfoFlow = livePlaybackFlow,
                    frequenciesFlow = liveFreqFlow
                )
            }
        }

        composeRule.waitForIdle()
        val baselineHostCount = hostRecompositions.get()
        composeRule.onNodeWithTag("mini_player_seekbar").assertIsDisplayed()

        // Emit rapid playback progress ticks and 30Hz visualizer bursts
        for (sec in 1..6) {
            livePlaybackFlow.value = statusSummary.copy(currentPositionMs = sec * 10_000L)
            liveFreqFlow.value = FloatArray(16) { (sec * 0.12f).coerceIn(0f, 1f) }
        }
        composeRule.waitForIdle()

        assertEquals(
            "Playback progress ticks & visualizer bursts must not recompose the FloatingMiniPlayer host",
            baselineHostCount,
            hostRecompositions.get()
        )
        // Verify the isolated leaf seekbar actually reflects the latest 01:00 position!
        composeRule.onNodeWithTag("mini_player_seekbar")
            .assertContentDescriptionContains("01:00", substring = true)
    }

    @Test
    fun horizontalSwipeNavigation_yieldsToVerticalScrollWithoutTriggeringHorizontalSwipe() {
        val leftSwipes = AtomicInteger(0)
        val rightSwipes = AtomicInteger(0)

        composeRule.setContent {
            val motion = ui.motion.LocalEffectiveMotionState.current
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .horizontalSwipeNavigation(
                        enabled = true,
                        motion = motion,
                        onSwipeLeft = { leftSwipes.incrementAndGet() },
                        onSwipeRight = { rightSwipes.incrementAndGet() }
                    )
                    .testTag("swipe_surface")
            )
        }

        // Pure vertical drag with slight diagonal drift must yield to vertical scrolling, not swipe
        composeRule.onNodeWithTag("swipe_surface").performTouchInput {
            down(Offset(width * 0.5f, height * 0.6f))
            moveBy(Offset(-18f, -140f))
            moveBy(Offset(-120f, -160f))
            up()
        }
        composeRule.waitForIdle()
        assertEquals(0, leftSwipes.get())
        assertEquals(0, rightSwipes.get())

        // Clean deliberate horizontal swipe left must still trigger navigation
        composeRule.onNodeWithTag("swipe_surface").performTouchInput {
            down(Offset(width * 0.8f, height * 0.5f))
            moveBy(Offset(-320f, 4f))
            up()
        }
        composeRule.waitForIdle()
        assertEquals(1, leftSwipes.get())
        assertEquals(0, rightSwipes.get())
    }

    @Test
    fun gestureBlurQuantization_roundsToHalfPixelStepsAndHandlesInvalidInputs() {
        assertEquals(0f, ui.motion.quantizeBlurRadiusPx(0f), 0.001f)
        assertEquals(0f, ui.motion.quantizeBlurRadiusPx(0.3f), 0.001f)
        assertEquals(0f, ui.motion.quantizeBlurRadiusPx(Float.NaN), 0.001f)
        assertEquals(0f, ui.motion.quantizeBlurRadiusPx(Float.POSITIVE_INFINITY), 0.001f)
        assertEquals(0.5f, ui.motion.quantizeBlurRadiusPx(0.4f), 0.001f)
        assertEquals(6.0f, ui.motion.quantizeBlurRadiusPx(6.12f), 0.001f)
        assertEquals(6.5f, ui.motion.quantizeBlurRadiusPx(6.38f), 0.001f)
        assertEquals(24.0f, ui.motion.quantizeBlurRadiusPx(40f, maxRadiusPx = 24f), 0.001f)
    }

    @Test
    fun gestureRenderEffectCache_reusesQuantizedEntriesAndRespectsBound() {
        ui.motion.GestureRenderEffectCache.clear()
        assertEquals(0, ui.motion.GestureRenderEffectCache.size())

        val first = ui.motion.GestureRenderEffectCache.blur(8.1f)
        val second = ui.motion.GestureRenderEffectCache.blur(8.2f)
        assertTrue(first !== null)
        org.junit.Assert.assertSame(first, second)
        assertEquals(1, ui.motion.GestureRenderEffectCache.size())

        for (i in 1..80) {
            ui.motion.GestureRenderEffectCache.blur(i * 0.5f, maxRadiusPx = 48f)
        }
        assertTrue(
            "GestureRenderEffectCache must stay bounded (<= 48 entries)",
            ui.motion.GestureRenderEffectCache.size() <= 48
        )

        ui.motion.GestureRenderEffectCache.clear()
        assertEquals(0, ui.motion.GestureRenderEffectCache.size())
    }

    @Composable
    private fun MiniPlayerHostCounter(
        counter: AtomicInteger,
        content: @Composable () -> Unit
    ) {
        SideEffect { counter.incrementAndGet() }
        content()
    }
}
