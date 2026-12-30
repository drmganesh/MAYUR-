package ui.lyrics

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.model.PlaybackInfo
import com.example.model.Song
import data.preferences.LyricsPreferences
import domain.lyrics.LrcParser
import domain.lyrics.LyricsAnimationStyle
import domain.lyrics.LyricsAppearanceConfig
import domain.lyrics.LyricsDocument
import domain.lyrics.LyricsLoadState
import domain.lyrics.LyricsSourceType
import domain.lyrics.LyricsSyncType
import domain.lyrics.LyricsTimingState
import domain.lyrics.LyricsVisualConfig
import domain.lyrics.LyricsWordCapitalization
import domain.lyrics.SyncedLyricLine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.settings.LyricsSettingsContent
import ui.theme.DynamicColorPalette
import ui.theme.HomeThemeMode
import ui.theme.LocalDynamicColorPalette
import ui.theme.LocalEditorialColors
import ui.theme.editorialColorsFor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SingleLineAnimatedLyricsModeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun testSong(
        id: Long = 701L,
        title: String = "Midnight Signal",
        artist: String = "Aria"
    ): Song = Song(
        id = id,
        title = title,
        artist = artist,
        album = "Horizon",
        albumId = id,
        durationMs = 210_000L,
        uri = Uri.parse("content://media/external/audio/media/$id"),
        dataPath = "",
        mimeType = "audio/mpeg",
        sizeBytes = 4_000_000L,
        isOnline = false,
        contentUrl = ""
    )

    private fun syncedLineDoc(trackKey: String = "local:701"): LyricsDocument {
        val lrc = """
            [00:02.00]First glowing line in the night
            [00:06.00]Second line carries the rhythm
            [00:10.00]Third line fades into morning
        """.trimIndent()
        val parsed = LrcParser.parse(lrc)
        return LyricsDocument(
            trackKey = trackKey,
            title = "Midnight Signal",
            artist = "Aria",
            rawText = lrc,
            lines = parsed.lines,
            syncType = parsed.syncType,
            sourceType = LyricsSourceType.ONLINE_LRCLIB
        )
    }

    private fun wordSyncedDoc(trackKey: String = "local:702"): LyricsDocument {
        val lrc = """
            [00:01.00]<00:01.00>I <00:01.40>love <00:01.80>music <00:02.40>tonight<00:03.20>
            [00:05.00]<00:05.00>Under <00:05.50>golden <00:06.10>lights<00:07.00>
        """.trimIndent()
        val parsed = LrcParser.parse(lrc)
        return LyricsDocument(
            trackKey = trackKey,
            title = "Golden Lights",
            artist = "Aria",
            rawText = lrc,
            lines = parsed.lines,
            syncType = parsed.syncType,
            sourceType = LyricsSourceType.IMPORTED_LRC
        )
    }

    private fun plainUnsyncedDoc(trackKey: String = "local:703"): LyricsDocument {
        val text = "Plain line one\nPlain line two"
        val parsed = LrcParser.parse(text)
        return LyricsDocument(
            trackKey = trackKey,
            title = "Unsynced Song",
            artist = "Aria",
            rawText = text,
            lines = parsed.lines,
            syncType = LyricsSyncType.UNSYNCED,
            sourceType = LyricsSourceType.ONLINE_LRCLIB
        )
    }

    @Test
    fun defaultsToOff() {
        assertFalse(LyricsVisualConfig.DEFAULT.singleLineAnimatedLyricsEnabled)
        assertFalse(LyricsAppearanceConfig.DEFAULT.visualConfig.singleLineAnimatedLyricsEnabled)
    }

    @Test
    fun lyricsPreferences_persistsSingleLineToggleRoundTrip(): Unit = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val prefs = LyricsPreferences(context)

        val initial = prefs.appearanceFlow.first()
        assertFalse(initial.visualConfig.singleLineAnimatedLyricsEnabled)

        prefs.saveAppearance(
            initial.copy(
                fontSizeSp = 22f,
                visualConfig = initial.visualConfig.copy(
                    singleLineAnimatedLyricsEnabled = true,
                    animationStyle = LyricsAnimationStyle.WAVE
                )
            )
        )

        val reloaded = prefs.appearanceFlow.first()
        assertTrue(reloaded.visualConfig.singleLineAnimatedLyricsEnabled)
        assertEquals(LyricsAnimationStyle.WAVE, reloaded.visualConfig.animationStyle)
        assertEquals(22f, reloaded.fontSizeSp, 0.01f)

        prefs.saveAppearance(
            reloaded.copy(
                visualConfig = reloaded.visualConfig.copy(singleLineAnimatedLyricsEnabled = false)
            )
        )
        assertFalse(prefs.appearanceFlow.first().visualConfig.singleLineAnimatedLyricsEnabled)
    }

    @Test
    fun resolveSingleLineLyricState_handlesBoundsUntimedBlankAndKeys() {
        val lines = listOf(
            SyncedLyricLine(index = 0, text = "First line", startTimeMs = 1_000L, endTimeMs = 4_000L),
            SyncedLyricLine(index = 1, text = "   ", startTimeMs = 4_000L, endTimeMs = 6_000L),
            SyncedLyricLine(index = 2, text = "Untimed line", startTimeMs = -1L, endTimeMs = -1L),
            SyncedLyricLine(index = 3, text = "Fourth line", startTimeMs = 6_000L, endTimeMs = 9_000L)
        )

        assertNull(resolveSingleLineLyricState("track_a", lines, -1))
        assertNull(resolveSingleLineLyricState("track_a", lines, 4))
        assertNull(resolveSingleLineLyricState("track_a", lines, 1))
        assertNull(resolveSingleLineLyricState("track_a", lines, 2))

        val firstA = resolveSingleLineLyricState("track_a", lines, 0)
        val fourthA = resolveSingleLineLyricState("track_a", lines, 3)
        val firstB = resolveSingleLineLyricState("track_b", lines, 0)

        assertNotNull(firstA)
        assertNotNull(fourthA)
        assertNotNull(firstB)
        assertEquals("First line", firstA!!.line.text)
        assertEquals(0, firstA.lineIndex)
        assertNotEquals(firstA.lineKey, fourthA!!.lineKey)
        assertNotEquals(firstA.lineKey, firstB!!.lineKey)
    }

    @Test
    fun settingsLyricsScreen_showsToggleAndMutuallyExcludesFocusedWord() {
        val colors = editorialColorsFor(
            HomeThemeMode.DYNAMIC_ALBUM_ART,
            0xFF1A73E8L,
            DynamicColorPalette.default()
        )
        var appearance by mutableStateOf(LyricsAppearanceConfig.DEFAULT)

        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalEditorialColors provides colors,
                LocalDynamicColorPalette provides DynamicColorPalette.default()
            ) {
                LyricsSettingsContent(
                    appearance = appearance,
                    dynamicAccentColor = colors.accentStrong,
                    colors = colors,
                    onUpdateAppearance = { transform -> appearance = transform(appearance) },
                    onBack = {},
                    enableLivePreviewLoop = false
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Single-Line Animated Lyrics").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Display only the currently active lyric line with smooth transitions.")
            .performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_single_line_lyrics_switch").performScrollTo().assertIsOff()

        // Enable Single-Line mode
        composeTestRule.onNodeWithTag("settings_single_line_lyrics_switch").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertTrue(appearance.visualConfig.singleLineAnimatedLyricsEnabled)
        assertFalse(appearance.visualConfig.focusedWordAnimationEnabled)
        composeTestRule.onNodeWithTag("settings_single_line_lyrics_switch").performScrollTo().assertIsOn()
        composeTestRule.onNodeWithText("SINGLE-LINE PREVIEW").performScrollTo().assertIsDisplayed()

        // Switching to Focused Word automatically turns off Single-Line mode
        composeTestRule.onNodeWithTag("settings_focused_word_switch").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertTrue(appearance.visualConfig.focusedWordAnimationEnabled)
        assertFalse(appearance.visualConfig.singleLineAnimatedLyricsEnabled)
        composeTestRule.onNodeWithTag("settings_single_line_lyrics_switch").performScrollTo().assertIsOff()
        composeTestRule.onNodeWithTag("settings_focused_word_switch").performScrollTo().assertIsOn()

        // Switching back to Single-Line automatically turns off Focused Word mode
        composeTestRule.onNodeWithTag("settings_single_line_lyrics_switch").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertTrue(appearance.visualConfig.singleLineAnimatedLyricsEnabled)
        assertFalse(appearance.visualConfig.focusedWordAnimationEnabled)
    }

    @Test
    fun defaultOff_rendersFullLyricsListWithoutSingleLineStage() {
        val colors = editorialColorsFor(
            HomeThemeMode.DYNAMIC_ALBUM_ART,
            0xFF1A73E8L,
            DynamicColorPalette.default()
        )
        val doc = syncedLineDoc()

        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalEditorialColors provides colors,
                LocalDynamicColorPalette provides DynamicColorPalette.default()
            ) {
                FullScreenLyricsContent(
                    song = testSong(),
                    playbackInfo = PlaybackInfo(isPlaying = true, currentPositionMs = 6_500L, durationMs = 210_000L),
                    currentPositionMs = 6_500L,
                    loadState = LyricsLoadState.Loaded(doc),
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
        composeTestRule.onNodeWithTag("lyrics_lazy_column").assertIsDisplayed()
        composeTestRule.onNodeWithTag("single_line_lyrics_stage").assertDoesNotExist()
        composeTestRule.onNodeWithText("First glowing line in the night").assertIsDisplayed()
        composeTestRule.onNodeWithText("Second line carries the rhythm").assertIsDisplayed()
    }

    @Test
    fun singleLineOn_rendersOnlyActiveLineHandlesIdleSeekAndExit() {
        val colors = editorialColorsFor(
            HomeThemeMode.DYNAMIC_ALBUM_ART,
            0xFF1A73E8L,
            DynamicColorPalette.default()
        )
        val doc = syncedLineDoc()
        var posMs by mutableLongStateOf(500L) // Before first timestamp (2_000L)
        var appearance by mutableStateOf(
            LyricsAppearanceConfig.DEFAULT.copy(
                reduceMotion = true,
                visualConfig = LyricsVisualConfig.DEFAULT.copy(
                    singleLineAnimatedLyricsEnabled = true
                )
            )
        )

        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalEditorialColors provides colors,
                LocalDynamicColorPalette provides DynamicColorPalette.default()
            ) {
                FullScreenLyricsContent(
                    song = testSong(),
                    playbackInfo = PlaybackInfo(isPlaying = true, currentPositionMs = posMs, durationMs = 210_000L),
                    currentPositionMs = posMs,
                    loadState = LyricsLoadState.Loaded(doc),
                    appearance = appearance,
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
                    onUpdateAppearance = { transform -> appearance = transform(appearance) },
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

        // Before first timestamp: idle indicator, no LazyColumn, no lyric lines mounted
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("single_line_lyrics_stage").assertIsDisplayed()
        composeTestRule.onNodeWithTag("single_line_lyrics_idle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_lazy_column").assertDoesNotExist()
        composeTestRule.onNodeWithTag("lyrics_resume_auto_scroll").assertDoesNotExist()
        composeTestRule.onNodeWithText("First glowing line in the night").assertDoesNotExist()

        // Active line 0
        composeTestRule.runOnIdle { posMs = 2_500L }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("single_line_lyrics_active_line").assertIsDisplayed()
        composeTestRule.onNodeWithText("First glowing line in the night").assertIsDisplayed()
        composeTestRule.onNodeWithText("Second line carries the rhythm").assertDoesNotExist()
        composeTestRule.onNodeWithText("Third line fades into morning").assertDoesNotExist()
        composeTestRule.onNodeWithTag("lyrics_lazy_column").assertDoesNotExist()

        // Seek forward to line 2
        composeTestRule.runOnIdle { posMs = 10_500L }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Third line fades into morning").assertIsDisplayed()
        composeTestRule.onNodeWithText("First glowing line in the night").assertDoesNotExist()
        composeTestRule.onNodeWithText("Second line carries the rhythm").assertDoesNotExist()

        // Seek backward to line 1
        composeTestRule.runOnIdle { posMs = 6_200L }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Second line carries the rhythm").assertIsDisplayed()
        composeTestRule.onNodeWithText("Third line fades into morning").assertDoesNotExist()

        // One-tap exit disables Single-Line mode and restores full LazyColumn
        composeTestRule.onNodeWithTag("single_line_lyrics_exit_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertFalse(appearance.visualConfig.singleLineAnimatedLyricsEnabled)
        composeTestRule.onNodeWithTag("lyrics_lazy_column").assertIsDisplayed()
        composeTestRule.onNodeWithTag("single_line_lyrics_stage").assertDoesNotExist()
    }

    @Test
    fun singleLineOn_appliesWordCapitalizationAndCustomHighlight() {
        val colors = editorialColorsFor(
            HomeThemeMode.DYNAMIC_ALBUM_ART,
            0xFF1A73E8L,
            DynamicColorPalette.default()
        )
        val doc = wordSyncedDoc()
        val appearance = LyricsAppearanceConfig.DEFAULT.copy(
            reduceMotion = true,
            wordHighlightEnabled = true,
            customHighlightColorArgb = 0xFFFFD54FL,
            visualConfig = LyricsVisualConfig.DEFAULT.copy(
                singleLineAnimatedLyricsEnabled = true,
                wordCapitalization = LyricsWordCapitalization.UPPERCASE
            )
        )

        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalEditorialColors provides colors,
                LocalDynamicColorPalette provides DynamicColorPalette.default()
            ) {
                FullScreenLyricsContent(
                    song = testSong(id = 702L),
                    playbackInfo = PlaybackInfo(isPlaying = true, currentPositionMs = 1_600L, durationMs = 210_000L),
                    currentPositionMs = 1_600L,
                    loadState = LyricsLoadState.Loaded(doc),
                    appearance = appearance,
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
        composeTestRule.onNodeWithTag("single_line_lyrics_stage").assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_lazy_column").assertDoesNotExist()
        composeTestRule.onNodeWithText("I LOVE MUSIC TONIGHT").assertIsDisplayed()
        composeTestRule.onNodeWithText("UNDER GOLDEN LIGHTS").assertDoesNotExist()
    }

    @Test
    fun singleLineOn_unsynchronizedLyricsFallsBackWithBanner() {
        val colors = editorialColorsFor(
            HomeThemeMode.DYNAMIC_ALBUM_ART,
            0xFF1A73E8L,
            DynamicColorPalette.default()
        )
        val doc = plainUnsyncedDoc()
        val appearance = LyricsAppearanceConfig.DEFAULT.copy(
            visualConfig = LyricsVisualConfig.DEFAULT.copy(
                singleLineAnimatedLyricsEnabled = true
            )
        )

        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalEditorialColors provides colors,
                LocalDynamicColorPalette provides DynamicColorPalette.default()
            ) {
                FullScreenLyricsContent(
                    song = testSong(id = 703L),
                    playbackInfo = PlaybackInfo(isPlaying = true, currentPositionMs = 1_000L, durationMs = 210_000L),
                    currentPositionMs = 1_000L,
                    loadState = LyricsLoadState.Loaded(doc),
                    appearance = appearance,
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
        composeTestRule.onNodeWithTag("single_line_unavailable_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_lazy_column").assertIsDisplayed()
        composeTestRule.onNodeWithTag("single_line_lyrics_stage").assertDoesNotExist()
    }
}
