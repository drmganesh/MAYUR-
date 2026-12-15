package com.example

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.example.model.PlaybackInfo
import com.example.model.PlayerStyle
import com.example.model.SeekbarStyle
import com.example.model.Song
import com.example.ui.equalizer.DynamicEqualizerPad
import com.example.util.AlbumArtHelper
import data.artwork.ArtworkDisplayRole
import domain.video.OnlineVideoItem
import domain.video.VideoChromeSummary
import domain.video.VideoPlayerUiState
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.components.CircularFloatingMiniPlayer
import ui.home.animations.FloatingArtwork
import ui.home.animations.HomeAmbientMotionClock
import ui.home.animations.LocalHomeAmbientClock
import ui.player.PlayerAudioStreamRequirement
import ui.player.PlayerEdgeGestureMath
import ui.player.PlayerEdgeVerticalAction
import ui.player.seekbar.M3ExpressiveSeekbar
import ui.player.seekbar.NeonGlowSeekbar
import ui.player.seekbar.WaveLineSeekbar
import ui.theme.EditorialColors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Multi-SDK Robolectric verification (Android 8 / API 26 and API 36) for MAYUR UI fluidity,
 * recomposition isolation, shared artwork caching, draw-phase animations, and gesture math.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36], qualifiers = "w411dp-h891dp-xxhdpi")
class UiFluidityAndPerformanceOptimizationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUp() {
        AlbumArtHelper.clearOnlineArtworkCache()
    }

    @After
    fun tearDown() {
        AlbumArtHelper.clearOnlineArtworkCache()
    }

    @Test
    fun circularMiniPlayer_playbackTicks_causeZeroOuterHostRecompositions() {
        val sampleSong = Song(
            id = 101L,
            title = "Fluidity Nocturne",
            artist = "Mayur Ensemble",
            album = "Quiet Studio",
            albumId = 501L,
            durationMs = 240_000L,
            uri = Uri.EMPTY,
            dataPath = "",
            mimeType = "audio/mpeg",
            sizeBytes = 5_100_000L
        )
        val initialPlayback = PlaybackInfo(
            isPlaying = true,
            currentPositionMs = 0L,
            durationMs = 240_000L
        )
        val playbackFlow = MutableStateFlow(initialPlayback)
        val outerRecompositions = AtomicInteger(0)

        composeRule.setContent {
            SideEffect { outerRecompositions.incrementAndGet() }
            Box(modifier = Modifier.fillMaxSize()) {
                CircularFloatingMiniPlayer(
                    song = sampleSong,
                    playbackInfo = initialPlayback,
                    playbackInfoFlow = playbackFlow,
                    colors = EditorialColors.default(),
                    onTapExpand = {},
                    onRestoreBar = {},
                    onDismiss = {},
                    onTogglePlayPause = {}
                )
            }
        }
        composeRule.waitForIdle()
        val baselineCount = outerRecompositions.get()

        // Emit 20 playback position ticks (simulating 5 seconds at 4Hz)
        repeat(20) { tick ->
            playbackFlow.value = initialPlayback.copy(
                currentPositionMs = (tick + 1) * 250L
            )
            composeRule.waitForIdle()
        }

        assertEquals(
            "Playback position ticks inside CircularFloatingMiniPlayer must not recompose outer host",
            baselineCount,
            outerRecompositions.get()
        )
        composeRule.onNodeWithTag("circular_mini_player").assertIsDisplayed()
    }

    @Test
    fun homeAmbientMotionClock_advancing60Frames_causesZeroCardRecompositions() {
        val clock = HomeAmbientMotionClock()
        val cardContentRecompositions = AtomicInteger(0)

        composeRule.setContent {
            CompositionLocalProvider(LocalHomeAmbientClock provides clock) {
                FloatingArtwork(
                    enabled = true,
                    baseAmplitudeDp = 2.5.dp,
                    durationMillis = 4200,
                    phaseOffsetMillis = 120
                ) {
                    SideEffect { cardContentRecompositions.incrementAndGet() }
                    Box(modifier = Modifier.size(120.dp).testTag("home_ambient_card"))
                }
            }
        }
        composeRule.waitForIdle()
        val baseline = cardContentRecompositions.get()

        val observedOffsets = mutableSetOf<Int>()
        repeat(60) {
            clock.advanceBySeconds(1f / 60f)
            val offset = clock.computeFloatOffsetPx(maxPx = 8f, durationMillis = 4200, phaseOffsetMillis = 120)
            assertTrue("Float offset must remain bounded within [-8, 8]", offset in -8.01f..8.01f)
            val zoom = clock.computeSlowZoomScale(zoomDelta = 0.04f, durationMillis = 8000, phaseOffsetMillis = 0)
            assertTrue("Slow zoom scale must remain bounded within [1.0, 1.04]", zoom in 1.0f..1.041f)
            val pulse = clock.computePulseScale(pulseDelta = 0.08f, durationMillis = 950)
            assertTrue("Pulse scale must remain bounded within [1.0, 1.08]", pulse in 1.0f..1.081f)
            observedOffsets += (offset * 100f).toInt()
        }
        composeRule.waitForIdle()

        assertTrue("Ambient clock should smoothly vary over 60 frames", observedOffsets.size > 10)
        assertEquals(
            "Advancing shared HomeAmbientMotionClock must trigger zero card recompositions",
            baseline,
            cardContentRecompositions.get()
        )
    }

    @Test
    fun videoChromeSummary_filtersOutHighFrequencyNonChromeMutations() {
        val activeVideo = OnlineVideoItem(
            videoId = "vid_fluid_1",
            contentUrl = "https://example.com/watch?v=vid_fluid_1",
            title = "Concert Session",
            channelName = "Studio Live",
            channelUrl = "",
            thumbnailUrl = "",
            durationSeconds = 600L
        )
        val base = VideoPlayerUiState(
            activeVideo = activeVideo,
            isPlayerExpanded = true,
            isFullScreenLandscape = false,
            isPlaying = true,
            isBuffering = false,
            estimatedBandwidthBps = 4_500_000L,
            activeSubtitleCues = emptyList()
        )
        val baseSummary = VideoChromeSummary.from(base)

        val mutated = base.copy(
            isBuffering = true,
            estimatedBandwidthBps = 9_200_000L,
            activeSubtitleCues = listOf("Hello world"),
            actualVideoBitrateKbps = 2400,
            actualVideoFps = 60f
        )
        assertEquals(
            "Buffering, subtitles, bandwidth, and codec telemetry updates must not mutate VideoChromeSummary",
            baseSummary,
            VideoChromeSummary.from(mutated)
        )
        assertFalse(baseSummary.isVideoMiniPlayerVisible)

        val minimized = base.copy(isPlayerExpanded = false)
        val minimizedSummary = VideoChromeSummary.from(minimized)
        assertNotEquals(baseSummary, minimizedSummary)
        assertTrue(minimizedSummary.isVideoMiniPlayerVisible)
    }

    @Test
    fun playerAudioStreamRequirement_gatesFftAndWaveformToReactiveStylesOnly() {
        val reactiveStyles = setOf(
            PlayerStyle.SPECTRUM,
            PlayerStyle.AUDIO_VISUALIZER,
            PlayerStyle.LIQUID_MUSIC,
            PlayerStyle.PARTICLE_FLOW,
            PlayerStyle.SPATIAL_3D
        )
        val nonReactiveCount = PlayerStyle.entries.count { !PlayerAudioStreamRequirement.requiresLiveFrequencies(it) }
        assertEquals(PlayerStyle.entries.size - reactiveStyles.size, nonReactiveCount)

        for (style in PlayerStyle.entries) {
            assertEquals(
                "Unexpected FFT gating for $style",
                style in reactiveStyles,
                PlayerAudioStreamRequirement.requiresLiveFrequencies(style)
            )
        }

        assertTrue(PlayerAudioStreamRequirement.requiresLiveWaveform(PlayerStyle.WAVEFORM, SeekbarStyle.CLASSIC))
        assertTrue(PlayerAudioStreamRequirement.requiresLiveWaveform(PlayerStyle.CLASSIC, SeekbarStyle.WAVEFORM))
        assertFalse(PlayerAudioStreamRequirement.requiresLiveWaveform(PlayerStyle.CLASSIC, SeekbarStyle.CLASSIC))
        assertFalse(PlayerAudioStreamRequirement.requiresLiveWaveform(PlayerStyle.EDITORIAL, SeekbarStyle.M3_EXPRESSIVE))
    }

    @Test
    fun albumArtHelper_deduplicatesSharedAlbumAndOnlineArtworkAndCachesImageBitmap() {
        val sampleBitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)

        // 1. Offline album deduplication: 10 songs sharing albumId = 4201L
        val albumSongs = (1..10).map { idx ->
            Song(
                id = 10_000L + idx,
                title = "Track $idx",
                artist = "Album Artist",
                album = "Shared Album",
                albumId = 4201L,
                durationMs = 200_000L,
                uri = Uri.EMPTY,
                dataPath = "/storage/emulated/0/Music/track_$idx.mp3",
                mimeType = "audio/mpeg",
                sizeBytes = 4_000_000L
            )
        }
        val expectedKey = AlbumArtHelper.cacheKeyForTesting(albumSongs.first(), ArtworkDisplayRole.THUMBNAIL)
        albumSongs.forEach { song ->
            assertEquals(
                "All tracks in the same offline album must share one thumbnail cache key",
                expectedKey,
                AlbumArtHelper.cacheKeyForTesting(song, ArtworkDisplayRole.THUMBNAIL)
            )
        }

        AlbumArtHelper.putCachedBitmapForTesting(albumSongs.first(), sampleBitmap, ArtworkDisplayRole.THUMBNAIL)
        val firstImageBitmap = AlbumArtHelper.getCachedImageBitmap(albumSongs.first(), ArtworkDisplayRole.THUMBNAIL)
        assertNotNull(firstImageBitmap)

        var offlineHits = 0
        albumSongs.forEach { song ->
            val bmp = AlbumArtHelper.getCachedBitmap(song, ArtworkDisplayRole.THUMBNAIL)
            val img = AlbumArtHelper.getCachedImageBitmap(song, ArtworkDisplayRole.THUMBNAIL)
            if (bmp != null && img === firstImageBitmap) {
                offlineHits++
            }
        }
        assertEquals("All 10 album tracks must hit the single cached ImageBitmap instance", 10, offlineHits)
        assertEquals("Only 1 memoryCache put should exist for the entire 10-track album", 1, AlbumArtHelper.cacheEntryCountForTesting())

        // 2. Online URL deduplication: 10 online tracks sharing the same cover URL
        val sharedUrl = "https://example.com/art/album_shared_544.jpg"
        val onlineSongs = (1..10).map { idx ->
            Song(
                id = -5000L - idx,
                title = "Online Track $idx",
                artist = "Online Artist",
                album = "Online Album",
                albumId = 0L,
                durationMs = 180_000L,
                uri = Uri.EMPTY,
                dataPath = "",
                mimeType = "audio/mp4",
                sizeBytes = 0L,
                isOnline = true,
                contentUrl = "https://example.com/watch?v=online_vid_$idx",
                artworkUrl = sharedUrl
            )
        }
        AlbumArtHelper.putCachedBitmapForTesting(onlineSongs.first(), sampleBitmap, ArtworkDisplayRole.CARD)
        val firstOnlineImg = AlbumArtHelper.getCachedImageBitmap(onlineSongs.first(), ArtworkDisplayRole.CARD)
        assertNotNull(firstOnlineImg)
        onlineSongs.forEach { song ->
            assertSame(
                "Online tracks sharing artworkUrl must reuse the exact cached ImageBitmap",
                firstOnlineImg,
                AlbumArtHelper.getCachedImageBitmap(song, ArtworkDisplayRole.CARD)
            )
        }
    }

    @Test
    fun playerEdgeGestureMath_rejectsMicroTwitchesAndResolvesIntentionalSwipes() {
        val threshold = 160f
        val velocityThreshold = 700f

        // 5px micro-twitch with noisy 3000px/s velocity spike must NOT trigger minimize or queue
        assertEquals(
            PlayerEdgeVerticalAction.NONE,
            PlayerEdgeGestureMath.resolveVerticalEdgeAction(
                dragYPx = 5f,
                velocityYPxPerSec = 3000f,
                thresholdPx = threshold,
                velocityThresholdPxPerSec = velocityThreshold,
                allowMinimizeDown = true,
                allowOpenQueueUp = true
            )
        )
        assertEquals(
            PlayerEdgeVerticalAction.NONE,
            PlayerEdgeGestureMath.resolveVerticalEdgeAction(
                dragYPx = -12f,
                velocityYPxPerSec = -2500f,
                thresholdPx = threshold,
                velocityThresholdPxPerSec = velocityThreshold,
                allowMinimizeDown = true,
                allowOpenQueueUp = true
            )
        )

        // Deliberate fling down (>= 35% threshold = 56px) triggers MINIMIZE_PLAYER
        assertEquals(
            PlayerEdgeVerticalAction.MINIMIZE_PLAYER,
            PlayerEdgeGestureMath.resolveVerticalEdgeAction(
                dragYPx = 70f,
                velocityYPxPerSec = 900f,
                thresholdPx = threshold,
                velocityThresholdPxPerSec = velocityThreshold,
                allowMinimizeDown = true,
                allowOpenQueueUp = true
            )
        )

        // Deliberate slow drag up past full threshold triggers OPEN_QUEUE
        assertEquals(
            PlayerEdgeVerticalAction.OPEN_QUEUE,
            PlayerEdgeGestureMath.resolveVerticalEdgeAction(
                dragYPx = -180f,
                velocityYPxPerSec = -120f,
                thresholdPx = threshold,
                velocityThresholdPxPerSec = velocityThreshold,
                allowMinimizeDown = true,
                allowOpenQueueUp = true
            )
        )

        // Disabled flags cleanly suppress triggers
        assertEquals(
            PlayerEdgeVerticalAction.NONE,
            PlayerEdgeGestureMath.resolveVerticalEdgeAction(
                dragYPx = 240f,
                velocityYPxPerSec = 1500f,
                thresholdPx = threshold,
                velocityThresholdPxPerSec = velocityThreshold,
                allowMinimizeDown = false,
                allowOpenQueueUp = true
            )
        )
    }

    @Test
    fun dynamicEqualizerPad_idlePulseFrames_causeZeroOuterRecompositions() {
        composeRule.mainClock.autoAdvance = false
        val hostRecompositions = AtomicInteger(0)

        composeRule.setContent {
            SideEffect { hostRecompositions.incrementAndGet() }
            DynamicEqualizerPad(
                tilt = 0.25f,
                contour = -0.15f,
                isEnabled = true,
                onPositionChanged = { _, _ -> },
                onReset = {}
            )
        }
        composeRule.mainClock.advanceTimeBy(16L)
        val baseline = hostRecompositions.get()

        // Advance 60 animation frames (~1000ms) while pulsing
        repeat(60) {
            composeRule.mainClock.advanceTimeBy(16L)
        }

        assertEquals(
            "DynamicEqualizerPad pulse animation must stay strictly in draw phase (0 recompositions)",
            baseline,
            hostRecompositions.get()
        )
    }

    @Test
    fun animatedSeekbars_playingFrames_causeZeroHostRecompositions() {
        composeRule.mainClock.autoAdvance = false
        val hostRecompositions = AtomicInteger(0)

        composeRule.setContent {
            SideEffect { hostRecompositions.incrementAndGet() }
            Column(modifier = Modifier.fillMaxWidth()) {
                M3ExpressiveSeekbar(
                    progress = 0.45f,
                    isPlaying = true,
                    onSeekProgress = {},
                    onSeekConfirmed = {}
                )
                WaveLineSeekbar(
                    progress = 0.6f,
                    isPlaying = true,
                    onSeekProgress = {},
                    onSeekConfirmed = {}
                )
                NeonGlowSeekbar(
                    progress = 0.75f,
                    isPlaying = true,
                    onSeekProgress = {},
                    onSeekConfirmed = {}
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(16L)
        val baseline = hostRecompositions.get()

        // Advance 60 frames (~1000ms) while all three animated seekbars are playing
        repeat(60) {
            composeRule.mainClock.advanceTimeBy(16L)
        }

        assertEquals(
            "M3Expressive, WaveLine, and NeonGlow seekbars must animate in draw phase without recomposing host",
            baseline,
            hostRecompositions.get()
        )
    }
}
