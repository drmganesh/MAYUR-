package ui.story

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.model.PlaybackInfo
import com.example.model.Song
import data.story.StoryCanvasRenderer
import data.story.StoryExportEngine
import data.story.StoryMediaCapabilities
import data.story.StoryMediaStoreRepository
import domain.lyrics.LrcParser
import domain.lyrics.LyricsAnimationMath
import domain.lyrics.LyricsAnimationStyle
import domain.lyrics.LyricsAppearanceConfig
import domain.lyrics.LyricsDocument
import domain.lyrics.LyricsFontPairId
import domain.lyrics.LyricsLoadState
import domain.lyrics.LyricsSourceType
import domain.lyrics.LyricsTimingState
import domain.lyrics.SyncedLyricLine
import domain.story.ExportedVideoReport
import domain.story.StoryAspectRatio
import domain.story.StoryAudioAvailability
import domain.story.StoryBackgroundConfig
import domain.story.StoryBackgroundMode
import domain.story.StoryEncoderCapabilities
import domain.story.StoryExportState
import domain.story.StoryProject
import domain.story.StoryResolution
import domain.story.StoryTrimRange
import domain.story.StoryVisualPreset
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.lyrics.FullScreenLyricsContent
import ui.theme.DynamicColorPalette
import ui.theme.HomeThemeMode
import ui.theme.LocalDynamicColorPalette
import ui.theme.LocalEditorialColors
import ui.theme.editorialColorsFor
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36])
class LyricsStoryStudioTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun testSong(
        id: Long = 901L,
        title: String = "Starlight Drive",
        artist: String = "Aurelia",
        isOnline: Boolean = false,
        contentUrl: String = "",
        dataPath: String = ""
    ): Song = Song(
        id = id,
        title = title,
        artist = artist,
        album = "Midnight",
        albumId = 0L,
        durationMs = 180_000L,
        uri = Uri.parse("content://media/external/audio/media/$id"),
        dataPath = dataPath,
        mimeType = "audio/mpeg",
        sizeBytes = 4_000_000L,
        isOnline = isOnline,
        contentUrl = contentUrl
    )

    private fun wordSyncedDoc(): LyricsDocument {
        val lrc = """
            [00:10.00]<00:10.00>We <00:10.50>chase <00:11.00>the <00:11.40>neon <00:12.00>lights<00:12.80>
            [00:14.00]<00:14.00>Under <00:14.60>midnight <00:15.30>skies!<00:16.20>
            [00:45.00]<00:45.00>Far <00:45.50>away<00:46.20>
        """.trimIndent()
        val parsed = LrcParser.parse(lrc)
        return LyricsDocument(
            trackKey = "local:901",
            title = "Starlight Drive",
            artist = "Aurelia",
            rawText = lrc,
            lines = parsed.lines,
            syncType = parsed.syncType,
            sourceType = LyricsSourceType.IMPORTED_LRC
        )
    }

    // 1. Exact vertical (9:16) and horizontal (16:9) dimensions across 480p, 720p, and 1080p
    @Test
    fun resolutionsAndAspectRatios_matchExactRequiredDimensions() {
        assertEquals(480, StoryResolution.P480.widthFor(StoryAspectRatio.VERTICAL_9_16))
        assertEquals(854, StoryResolution.P480.heightFor(StoryAspectRatio.VERTICAL_9_16))
        assertEquals(854, StoryResolution.P480.widthFor(StoryAspectRatio.HORIZONTAL_16_9))
        assertEquals(480, StoryResolution.P480.heightFor(StoryAspectRatio.HORIZONTAL_16_9))

        assertEquals(720, StoryResolution.P720.widthFor(StoryAspectRatio.VERTICAL_9_16))
        assertEquals(1280, StoryResolution.P720.heightFor(StoryAspectRatio.VERTICAL_9_16))
        assertEquals(1280, StoryResolution.P720.widthFor(StoryAspectRatio.HORIZONTAL_16_9))
        assertEquals(720, StoryResolution.P720.heightFor(StoryAspectRatio.HORIZONTAL_16_9))

        assertEquals(1080, StoryResolution.P1080.widthFor(StoryAspectRatio.VERTICAL_9_16))
        assertEquals(1920, StoryResolution.P1080.heightFor(StoryAspectRatio.VERTICAL_9_16))
        assertEquals(1920, StoryResolution.P1080.widthFor(StoryAspectRatio.HORIZONTAL_16_9))
        assertEquals(1080, StoryResolution.P1080.heightFor(StoryAspectRatio.HORIZONTAL_16_9))
    }

    // 2. Maximum 60-second duration enforcement and accurate timestamp shifting relative to clip start
    @Test
    fun trimRange_enforces60SecondMaxAndShiftsWordTimestampsAccurately() {
        val overLong = StoryTrimRange(startMs = 10_000L, endMs = 120_000L, trackDurationMs = 180_000L).normalized()
        assertEquals(10_000L, overLong.startMs)
        assertEquals(70_000L, overLong.endMs)
        assertEquals(StoryTrimRange.MAX_DURATION_MS, overLong.durationMs)
        assertTrue(overLong.isWithinMaxDuration)

        val clip = StoryTrimRange(startMs = 10_000L, endMs = 30_000L, trackDurationMs = 180_000L).normalized()
        val shifted = clip.shiftLinesToClip(wordSyncedDoc().lines)
        assertEquals(2, shifted.size) // line at 45s is outside [10s, 30s]
        assertEquals(0L, shifted[0].startTimeMs)
        assertEquals(0L, shifted[0].words.first().startTimeMs)
        assertEquals(500L, shifted[0].words[1].startTimeMs)
        assertEquals(4_000L, shifted[1].startTimeMs)
        assertEquals(4_600L, shifted[1].words[1].startTimeMs)

        // Line-only lyrics must NEVER fabricate word timestamps
        val lineOnly = LrcParser.parse("[00:10.00]Plain synced line\n[00:15.00]Second line").lines
        val shiftedLineOnly = clip.shiftLinesToClip(lineOnly)
        assertEquals(2, shiftedLineOnly.size)
        assertTrue(shiftedLineOnly.all { !it.hasWordTiming && it.words.isEmpty() })
    }

    // 3. Honest FPS resolution and low-memory recommendation
    @Test
    fun encoderCapabilities_reportHonest60FpsOr30FpsFallbackAndLowRamSafeDefault() {
        val highEnd = StoryEncoderCapabilities(
            supportsHardwareAvc = true,
            supportsAvc60FpsAt1080p = true,
            supportsAvc60FpsAt720p = true,
            supportsAvc60FpsAt480p = true,
            isLowMemoryDevice = false,
            recommendedResolution = StoryResolution.P1080
        )
        assertEquals(60, highEnd.resolveOutputFps(StoryResolution.P1080, prefer60Fps = true))
        assertEquals(30, highEnd.resolveOutputFps(StoryResolution.P1080, prefer60Fps = false))

        val midRange = highEnd.copy(supportsAvc60FpsAt1080p = false, supportsAvc60FpsAt720p = true)
        assertEquals(30, midRange.resolveOutputFps(StoryResolution.P1080, prefer60Fps = true))
        assertEquals(60, midRange.resolveOutputFps(StoryResolution.P720, prefer60Fps = true))

        val context: Context = ApplicationProvider.getApplicationContext()
        val probed = StoryMediaCapabilities.probe(context)
        assertFalse(probed.supportsVp9AlphaMuxing)
        assertTrue(probed.vp9AlphaLimitationReason.isNotBlank())
    }

    // 4. Audio export eligibility strictly blocks online/protected streams
    @Test
    fun audioAvailability_distinguishesLocalVsProtectedOnlineTracks() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val tempAudio = File(context.cacheDir, "story_test_audio.mp3").apply { writeBytes(ByteArray(128)) }

        assertEquals(
            StoryAudioAvailability.AVAILABLE_LOCAL,
            StoryMediaCapabilities.checkAudioAvailability(context, testSong(dataPath = tempAudio.absolutePath))
        )
        assertEquals(
            StoryAudioAvailability.UNAVAILABLE_STREAM_PROTECTED,
            StoryMediaCapabilities.checkAudioAvailability(
                context,
                testSong(isOnline = true, contentUrl = "https://example.com/stream")
            )
        )
        assertEquals(
            StoryAudioAvailability.UNAVAILABLE_NO_SOURCE,
            StoryMediaCapabilities.checkAudioAvailability(context, null)
        )

        tempAudio.delete()
    }

    // 5. All 27 animations and all 32 font pairs render cleanly on native Canvas renderer
    @Test
    fun canvasRenderer_supportsAll27AnimationsAnd32FontPairsWithoutError() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val doc = wordSyncedDoc()
        val trim = StoryTrimRange(10_000L, 25_000L, 180_000L)
        val clipped = trim.shiftLinesToClip(doc.lines)
        val art = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        art.eraseColor(android.graphics.Color.rgb(80, 120, 220))
        val target = Bitmap.createBitmap(480, 854, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(target)

        assertEquals(27, LyricsAnimationStyle.entries.size)
        assertEquals(32, LyricsFontPairId.entries.size)

        LyricsAnimationStyle.entries.forEach { style ->
            val project = StoryProject(
                songId = 901L,
                songTitle = "Starlight Drive",
                songArtist = "Aurelia",
                songAlbum = "Midnight",
                trackDurationMs = 180_000L,
                aspectRatio = StoryAspectRatio.VERTICAL_9_16,
                resolution = StoryResolution.P480,
                trimRange = trim,
                animationStyle = style,
                focusedWordMode = style.ordinal % 2 == 0
            )
            val renderer = StoryCanvasRenderer(context, project, clipped)
            renderer.prepare(art)
            renderer.renderFrame(canvas, clipTimeMs = 700L)
            renderer.release()

            val t = LyricsAnimationMath.computeWordTransform(
                style = style,
                wordIndex = 1,
                wordCount = 5,
                activeWordIndex = 1,
                wordProgress = 0.5f,
                config = project.toLyricsVisualConfig(),
                reduceMotion = false
            )
            assertTrue("Non-finite transform for $style", t.isFinite())
        }

        LyricsFontPairId.entries.forEach { pair ->
            val project = StoryProject(
                songId = 901L,
                songTitle = "Starlight Drive",
                songArtist = "Aurelia",
                songAlbum = "Midnight",
                trackDurationMs = 180_000L,
                aspectRatio = StoryAspectRatio.HORIZONTAL_16_9,
                resolution = StoryResolution.P480,
                trimRange = trim,
                typography = StoryProject(
                    songId = 901L, songTitle = "", songArtist = "", songAlbum = "", trackDurationMs = 180_000L
                ).typography.copy(fontPair = pair)
            )
            val renderer = StoryCanvasRenderer(context, project, clipped)
            renderer.prepare(null)
            renderer.renderFrame(canvas, clipTimeMs = 1_200L)
            renderer.release()
        }

        target.recycle()
        art.recycle()
    }

    // 6. Preset persistence round-trip, filename sanitization, and native Sharesheet intent
    @Test
    fun mediaStoreRepository_persistsPresetsSanitizesNamesAndBuildsShareIntent() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val repo = StoryMediaStoreRepository(context)

        val preset = StoryVisualPreset(
            id = "preset_1",
            name = "Neon Reel",
            aspectRatio = StoryAspectRatio.VERTICAL_9_16,
            backgroundMode = StoryBackgroundMode.ALBUM_ART,
            animationStyle = LyricsAnimationStyle.WAVE,
            fontPair = LyricsFontPairId.CINEMA_SERIF,
            activeWordColorArgb = 0xFFFFD54FL,
            completedWordColorArgb = 0xFFFFFFFFL,
            upcomingWordColorArgb = 0x80FFFFFFL,
            gradientMode = domain.lyrics.LyricsGradientMode.LINEAR,
            shadowEnabled = true,
            glowEnabled = true,
            textAlignment = domain.lyrics.LyricsTextAlignMode.CENTER,
            blurIntensity = 0.5f,
            darkOverlayOpacity = 0.35f
        )
        repo.saveCustomPreset(preset)
        val loaded = repo.loadCustomPresets()
        assertTrue(loaded.any { it.id == "preset_1" && it.name == "Neon Reel" && it.animationStyle == LyricsAnimationStyle.WAVE })

        repo.deleteCustomPreset("preset_1")
        assertTrue(repo.loadCustomPresets().none { it.id == "preset_1" })

        val cleanName = repo.sanitizeFileName("Song: Title / #1?*", "mp4")
        assertTrue(cleanName.startsWith("MAYUR_") && cleanName.endsWith(".mp4"))
        assertFalse(cleanName.contains("/") || cleanName.contains("?") || cleanName.contains("*"))

        val fakeUri = Uri.parse("content://media/external/video/media/42")
        val shareIntent = repo.buildShareIntent(fakeUri, "video/mp4")
        assertEquals(Intent.ACTION_CHOOSER, shareIntent.action)
        val targetIntent = shareIntent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertNotNull(targetIntent)
        assertEquals(Intent.ACTION_SEND, targetIntent!!.action)
        assertEquals("video/mp4", targetIntent.type)
        assertEquals(fakeUri, targetIntent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        assertTrue((targetIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
    }

    // 7. Full Compose UI test: format switch, transparent block, export success/share flow, and entry from FullScreenLyrics
    @Test
    fun storyStudioUi_switchesFormatsBlocksUnsupportedAlphaAndExportsViaPipeline() {
        val colors = editorialColorsFor(HomeThemeMode.DYNAMIC_ALBUM_ART, 0xFF1A73E8L, DynamicColorPalette.default())
        var exportedWithProject: StoryProject? = null

        val fakeEngine = object : StoryExportEngine {
            override suspend fun export(
                project: StoryProject,
                song: Song?,
                originalLines: List<SyncedLyricLine>,
                albumArtworkBitmap: Bitmap?,
                capabilities: StoryEncoderCapabilities,
                isCancelled: AtomicBoolean,
                onState: (StoryExportState) -> Unit
            ): StoryExportState {
                exportedWithProject = project
                onState(StoryExportState.Rendering(0.5f, 300, 600, 60, "Rendering frames (60 FPS)..."))
                delay(20L)
                val success = StoryExportState.Success(
                    outputUriString = "content://media/external/video/media/99",
                    displayName = "MAYUR_Starlight_Drive.mp4",
                    mimeType = "video/mp4",
                    report = ExportedVideoReport(
                        width = project.outputWidth,
                        height = project.outputHeight,
                        durationMs = project.trimRange.durationMs,
                        actualFps = capabilities.resolveOutputFps(project.resolution, project.prefer60Fps),
                        hasAudio = project.effectiveIncludeAudio,
                        mimeType = "video/mp4",
                        fileSizeBytes = 12_400_000L,
                        isValid = true
                    ),
                    isTransparent = false
                )
                onState(success)
                return success
            }
        }

        val caps = StoryEncoderCapabilities(
            supportsHardwareAvc = true,
            avcCodecName = "OMX.test.avc.encoder",
            supportsAvc60FpsAt1080p = true,
            supportsAvc60FpsAt720p = true,
            supportsAvc60FpsAt480p = true,
            supportsVp9AlphaMuxing = false,
            recommendedResolution = StoryResolution.P1080
        )

        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalEditorialColors provides colors,
                LocalDynamicColorPalette provides DynamicColorPalette.default()
            ) {
                LyricsStoryStudioScreen(
                    song = testSong(),
                    document = wordSyncedDoc(),
                    appearance = LyricsAppearanceConfig.DEFAULT,
                    timingState = LyricsTimingState(),
                    currentPositionMs = 10_000L,
                    accentColor = colors.accentStrong,
                    colors = colors,
                    onBack = {},
                    exportEngineOverride = fakeEngine,
                    capabilitiesOverride = caps,
                    enablePreviewLoop = false
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("lyrics_story_studio_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("story_safe_area_guide").assertIsDisplayed()
        composeTestRule.onNodeWithTag("story_ratio_horizontal_16_9").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("story_res_p720").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("16:9 • 720p • 60 FPS").assertIsDisplayed()

        // Transparent mode explains limitation honestly & disables export
        composeTestRule.onNodeWithTag("story_tab_background").performClick()
        composeTestRule.onNodeWithTag("story_bg_transparent").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("story_alpha_limitation_notice").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("story_open_export_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("story_export_alpha_blocked_banner").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("story_start_export_button").performScrollTo().assertIsNotEnabled()
        composeTestRule.onNodeWithTag("story_export_close_button").performScrollTo().performClick()

        // Switch back to Album Art and export cleanly
        composeTestRule.onNodeWithTag("story_bg_album_art").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("story_open_export_button").performClick()
        composeTestRule.onNodeWithTag("story_start_export_button").performScrollTo().performClick()
        composeTestRule.waitUntil(timeoutMillis = 3_000L) { exportedWithProject != null }
        composeTestRule.waitForIdle()
        assertEquals(StoryAspectRatio.HORIZONTAL_16_9, exportedWithProject!!.aspectRatio)
        assertEquals(1280, exportedWithProject!!.outputWidth)
        assertEquals(720, exportedWithProject!!.outputHeight)
        composeTestRule.onNodeWithTag("story_export_success_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("story_share_video_button").performScrollTo().assertIsDisplayed()
    }

    // 8. Entry button inside FullScreenLyricsContent opens Lyrics Story Studio cleanly
    @Test
    fun fullScreenLyricsHeader_opensLyricsStoryStudio() {
        val colors = editorialColorsFor(HomeThemeMode.DYNAMIC_ALBUM_ART, 0xFF1A73E8L, DynamicColorPalette.default())

        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalEditorialColors provides colors,
                LocalDynamicColorPalette provides DynamicColorPalette.default()
            ) {
                FullScreenLyricsContent(
                    song = testSong(),
                    playbackInfo = PlaybackInfo(isPlaying = false, currentPositionMs = 10_500L, durationMs = 180_000L),
                    currentPositionMs = 10_500L,
                    loadState = LyricsLoadState.Loaded(wordSyncedDoc()),
                    appearance = LyricsAppearanceConfig.DEFAULT,
                    timingState = LyricsTimingState(),
                    availableSources = emptyList(),
                    searchResults = emptyList(),
                    isSearching = false,
                    feedbackMessage = null,
                    colors = colors,
                    palette = DynamicColorPalette.default(),
                    onBack = {},
                    onTogglePlayPause = {},
                    onPlayNext = {},
                    onPlayPrevious = {},
                    onSeekTo = {},
                    onSeekToLyricLine = {},
                    onAdjustTimingDelta = {},
                    onSetTimingOffset = {},
                    onResetTimingOffset = {},
                    onSaveGlobalTimingOffset = {},
                    onUseGlobalTimingOffset = {},
                    onApplyPreset = {},
                    onUpdateAppearance = {},
                    onSelectSource = {},
                    onRefreshLyrics = {},
                    onRequestImportLrc = {},
                    onSearchOnline = {},
                    onApplySearchCandidate = {},
                    onSaveEditedLyrics = {},
                    onSaveLyricsLocally = {},
                    onDismissFeedback = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("lyrics_story_studio_button").assertIsDisplayed()
        composeTestRule.mainClock.autoAdvance = false
        try {
            composeTestRule.onNodeWithTag("lyrics_story_studio_button").performClick()
            composeTestRule.mainClock.advanceTimeBy(300L)
            composeTestRule.onNodeWithTag("lyrics_story_studio_screen").assertIsDisplayed()
        } finally {
            composeTestRule.mainClock.autoAdvance = true
        }
    }
}
