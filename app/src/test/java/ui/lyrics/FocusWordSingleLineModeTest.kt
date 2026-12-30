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
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ApplicationProvider
import com.example.model.PlaybackInfo
import com.example.model.Song
import data.preferences.LyricsPreferences
import domain.lyrics.CombinedLyricsDisplayMode
import domain.lyrics.CombinedLyricsValidationResult
import domain.lyrics.FocusWordSingleLineResolver
import domain.lyrics.LrcParser
import domain.lyrics.LyricWord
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
class FocusWordSingleLineModeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun testSong(
        id: Long = 901L,
        title: String = "Pulse of Light",
        artist: String = "MAYUR"
    ): Song = Song(
        id = id,
        title = title,
        artist = artist,
        album = "Horizon",
        albumId = id,
        durationMs = 200_000L,
        uri = Uri.parse("content://media/external/audio/media/$id"),
        dataPath = "",
        mimeType = "audio/mpeg",
        sizeBytes = 3_500_000L,
        isOnline = false,
        contentUrl = ""
    )

    private fun wordSyncedDoc(trackKey: String = "local:901"): LyricsDocument {
        val lrc = """
            [00:01.00]<00:01.00>I <00:01.40>love <00:01.90>listening <00:02.60>to <00:03.00>music<00:03.80>
            [00:06.00]<00:06.00>Every <00:06.50>beat <00:07.00>feels <00:07.50>alive<00:08.40>
        """.trimIndent()
        val parsed = LrcParser.parse(lrc)
        return LyricsDocument(
            trackKey = trackKey,
            title = "Pulse of Light",
            artist = "MAYUR",
            rawText = lrc,
            lines = parsed.lines,
            syncType = parsed.syncType,
            sourceType = LyricsSourceType.IMPORTED_LRC
        )
    }

    private fun lineOnlyDoc(trackKey: String = "local:902"): LyricsDocument {
        val lrc = """
            [00:02.00]First line only synced
            [00:06.00]Second line carries the melody
            [00:10.00]Third line waits quietly
        """.trimIndent()
        val parsed = LrcParser.parse(lrc)
        return LyricsDocument(
            trackKey = trackKey,
            title = "Line Only",
            artist = "MAYUR",
            rawText = lrc,
            lines = parsed.lines,
            syncType = parsed.syncType,
            sourceType = LyricsSourceType.ONLINE_LRCLIB
        )
    }

    private fun unsyncedDoc(trackKey: String = "local:903"): LyricsDocument {
        val text = "Plain verse one\nPlain verse two"
        val parsed = LrcParser.parse(text)
        return LyricsDocument(
            trackKey = trackKey,
            title = "Plain Track",
            artist = "MAYUR",
            rawText = text,
            lines = parsed.lines,
            syncType = parsed.syncType,
            sourceType = LyricsSourceType.PLAIN_TEXT
        )
    }

    private fun docFromLines(lines: List<SyncedLyricLine>, syncType: LyricsSyncType = LyricsSyncType.WORD_SYNCED) =
        LyricsDocument(
            trackKey = "local:custom",
            title = "Custom",
            artist = "Test",
            rawText = lines.joinToString("\n") { it.text },
            lines = lines,
            syncType = syncType,
            sourceType = LyricsSourceType.IMPORTED_WORD_JSON
        )

    // ─── Preference Defaults & Persistence ─────────────────────────────────────────

    @Test
    fun preferenceDefaultsOff_andPersistsLocally() = runBlocking {
        assertFalse(LyricsVisualConfig.DEFAULT.focusWordSingleLineEnabled)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = LyricsPreferences(context)
        val initial = prefs.appearanceFlow.first()
        assertFalse(initial.visualConfig.focusWordSingleLineEnabled)

        val updated = initial.copy(
            visualConfig = initial.visualConfig.copy(
                focusWordSingleLineEnabled = true,
                focusedWordAnimationEnabled = false,
                singleLineAnimatedLyricsEnabled = false
            )
        )
        prefs.saveAppearance(updated)

        val reloaded = prefs.appearanceFlow.first()
        assertTrue(reloaded.visualConfig.focusWordSingleLineEnabled)
        assertFalse(reloaded.visualConfig.focusedWordAnimationEnabled)
        assertFalse(reloaded.visualConfig.singleLineAnimatedLyricsEnabled)

        // Clean up back to default
        prefs.saveAppearance(initial)
    }

    // ─── Strict Word-Timestamp Validation (No Fabrication) ─────────────────────────

    @Test
    fun validator_acceptsAuthenticSequentialWordTiming() {
        val doc = wordSyncedDoc()
        val result = FocusWordSingleLineResolver.validateDocument(doc)
        assertTrue(result is CombinedLyricsValidationResult.WordSynced)
        val ws = result as CombinedLyricsValidationResult.WordSynced
        assertEquals(setOf(0, 1), ws.validLineIndices)
    }

    @Test
    fun validator_fallsBackForLineOnlyAndUnsynchronized() {
        val lineResult = FocusWordSingleLineResolver.validateDocument(lineOnlyDoc())
        assertTrue(lineResult is CombinedLyricsValidationResult.LineSyncedFallback)

        val plainResult = FocusWordSingleLineResolver.validateDocument(unsyncedDoc())
        assertTrue(plainResult is CombinedLyricsValidationResult.Unsynchronized)
    }

    @Test
    fun validator_rejectsNegativeZeroInvertedDuplicateOverlappingAndIncompleteWords() {
        val badCases = listOf(
            // Negative start timestamp
            listOf(
                LyricWord(-100L, 200L, "Bad", trailingWhitespace = " "),
                LyricWord(200L, 500L, "word")
            ),
            // Zero duration
            listOf(
                LyricWord(1000L, 1000L, "Zero", trailingWhitespace = " "),
                LyricWord(1000L, 1400L, "span")
            ),
            // Inverted end < start
            listOf(
                LyricWord(1500L, 1200L, "Back", trailingWhitespace = " "),
                LyricWord(1600L, 2000L, "ward")
            ),
            // Duplicate start timestamp
            listOf(
                LyricWord(1000L, 1500L, "Same", trailingWhitespace = " "),
                LyricWord(1000L, 1800L, "start")
            ),
            // Overlapping word spans
            listOf(
                LyricWord(1000L, 1700L, "Over", trailingWhitespace = " "),
                LyricWord(1500L, 2000L, "lap")
            ),
            // Incomplete word boundaries (only 1 timed word out of 4 words in line text)
            listOf(
                LyricWord(1000L, 1500L, "Only")
            )
        )

        badCases.forEachIndexed { idx, badWords ->
            val line = SyncedLyricLine(
                index = 0,
                startTimeMs = 1000L,
                endTimeMs = 4000L,
                text = if (idx == badCases.lastIndex) "Only one timed word" else "Bad test line",
                words = badWords
            )
            assertFalse("Case $idx must be rejected", FocusWordSingleLineResolver.hasReliableWordTiming(line))
            val docResult = FocusWordSingleLineResolver.validateDocument(docFromLines(listOf(line)))
            assertTrue("Case $idx doc must fall back", docResult is CombinedLyricsValidationResult.LineSyncedFallback)
        }
    }

    @Test
    fun resolver_handlesMixedSong_andPreventsModeFlappingAcrossGaps() {
        val doc = docFromLines(
            lines = listOf(
                SyncedLyricLine(
                    index = 0,
                    startTimeMs = 1000L,
                    endTimeMs = 3000L,
                    text = "Hello world",
                    words = listOf(
                        LyricWord(1000L, 1800L, "Hello", trailingWhitespace = " "),
                        LyricWord(2000L, 2800L, "world")
                    )
                ),
                SyncedLyricLine(
                    index = 1,
                    startTimeMs = 5000L,
                    endTimeMs = 8000L,
                    text = "Chorus without word sync",
                    words = emptyList()
                )
            )
        )

        val validation = FocusWordSingleLineResolver.validateDocument(doc)
        assertTrue(validation is CombinedLyricsValidationResult.WordSynced)

        // Before first line: stays calmly in FOCUS_WORD with null focusedWord
        val beforeFirst = FocusWordSingleLineResolver.resolveStageState(
            document = doc,
            validation = validation,
            activeLineIndex = -1,
            playbackPositionMs = 400L
        )
        assertEquals(CombinedLyricsDisplayMode.FOCUS_WORD, beforeFirst.mode)
        assertNull(beforeFirst.focusedWord)

        // Brief silence gap between words (1800..2000ms) -> still FOCUS_WORD (zero flapping)
        val inGap = FocusWordSingleLineResolver.resolveStageState(
            document = doc,
            validation = validation,
            activeLineIndex = 0,
            playbackPositionMs = 1900L
        )
        assertEquals(CombinedLyricsDisplayMode.FOCUS_WORD, inGap.mode)

        // Active word-synced word
        val wordActive = FocusWordSingleLineResolver.resolveStageState(
            document = doc,
            validation = validation,
            activeLineIndex = 0,
            playbackPositionMs = 2100L
        )
        assertEquals(CombinedLyricsDisplayMode.FOCUS_WORD, wordActive.mode)
        assertEquals("world", wordActive.focusedWord?.text)

        // Switching into the line-only chorus falls back smoothly to SINGLE_LINE_FALLBACK
        val chorusFallback = FocusWordSingleLineResolver.resolveStageState(
            document = doc,
            validation = validation,
            activeLineIndex = 1,
            playbackPositionMs = 5500L
        )
        assertEquals(CombinedLyricsDisplayMode.SINGLE_LINE_FALLBACK, chorusFallback.mode)
        assertNull(chorusFallback.focusedWord)

        // Seeking backward returns immediately to FOCUS_WORD without mutating original lines
        val seekBack = FocusWordSingleLineResolver.resolveStageState(
            document = doc,
            validation = validation,
            activeLineIndex = 0,
            playbackPositionMs = 1100L
        )
        assertEquals(CombinedLyricsDisplayMode.FOCUS_WORD, seekBack.mode)
        assertEquals("Hello", seekBack.focusedWord?.text)
        assertEquals(1000L, doc.lines[0].words[0].startTimeMs)
        assertEquals(1800L, doc.lines[0].words[0].endTimeMs)
    }

    // ─── Compose UI Tests: Settings & Live Stage ───────────────────────────────────

    @Test
    fun settingsScreen_showsCombinedToggleUnderAnimationStyle_andEnforcesMutualExclusion() {
        val colors = editorialColorsFor(
            HomeThemeMode.DYNAMIC_ALBUM_ART,
            0xFF1A73E8L,
            DynamicColorPalette.default()
        )
        var appearance by mutableStateOf(
            LyricsAppearanceConfig.DEFAULT.copy(
                visualConfig = LyricsVisualConfig.DEFAULT.copy(
                    focusedWordAnimationEnabled = true,
                    singleLineAnimatedLyricsEnabled = false,
                    focusWordSingleLineEnabled = false
                )
            )
        )

        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalEditorialColors provides colors,
                LocalDynamicColorPalette provides DynamicColorPalette.default()
            ) {
                LyricsSettingsContent(
                    appearance = appearance,
                    dynamicAccentColor = DynamicColorPalette.default().accent,
                    colors = colors,
                    onUpdateAppearance = { transform -> appearance = transform(appearance) },
                    onBack = {},
                    enableLivePreviewLoop = false
                )
            }
        }

        composeTestRule.onNodeWithTag("lyrics_settings_lazy_column")
            .performScrollToKey("lyrics_animation_style_card")
        composeTestRule.onNodeWithTag("settings_focus_word_single_line_switch")
            .assertIsDisplayed()
            .assertIsOff()

        composeTestRule.onNodeWithText("Focus Word + Single-Line Animation").assertIsDisplayed()
        composeTestRule.onNodeWithText(
            "Display and animate only the currently active word. Automatically fall back to single-line lyrics when word synchronization is unavailable."
        ).assertIsDisplayed()

        composeTestRule.onNodeWithTag("settings_focus_word_single_line_switch").performClick()
        composeTestRule.waitForIdle()

        assertTrue(appearance.visualConfig.focusWordSingleLineEnabled)
        assertFalse(appearance.visualConfig.focusedWordAnimationEnabled)
        assertFalse(appearance.visualConfig.singleLineAnimatedLyricsEnabled)
        composeTestRule.onNodeWithTag("settings_focus_word_single_line_switch").assertIsOn()
    }

    @Test
    fun fullScreenLyrics_wordSyncedShowsSingleWord_lineOnlyFallsBackToSingleLine_andRespectsCustomization() {
        val colors = editorialColorsFor(
            HomeThemeMode.DYNAMIC_ALBUM_ART,
            0xFF1A73E8L,
            DynamicColorPalette.default()
        )
        var currentSong by mutableStateOf(testSong())
        var doc by mutableStateOf(wordSyncedDoc())
        var posMs by mutableLongStateOf(1550L) // "love"
        var appearance by mutableStateOf(
            LyricsAppearanceConfig.DEFAULT.copy(
                reduceMotion = true,
                visualConfig = LyricsVisualConfig.DEFAULT.copy(
                    focusWordSingleLineEnabled = true,
                    wordCapitalization = LyricsWordCapitalization.UPPERCASE
                )
            )
        )

        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalEditorialColors provides colors,
                LocalDynamicColorPalette provides DynamicColorPalette.default()
            ) {
                FullScreenLyricsContent(
                    song = currentSong,
                    playbackInfo = PlaybackInfo(isPlaying = true, currentPositionMs = posMs, durationMs = 200_000L),
                    currentPositionMs = posMs,
                    loadState = LyricsLoadState.Loaded(doc),
                    appearance = appearance,
                    timingState = LyricsTimingState(trackKey = doc.trackKey),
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

        // Word-synced track renders ONLY the single active word ("LOVE")
        composeTestRule.onNodeWithTag("focus_word_single_line_stage").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focused_word_active_text").assertIsDisplayed()
        composeTestRule.onNodeWithText("LOVE").assertIsDisplayed()
        composeTestRule.onNodeWithText("LISTENING").assertDoesNotExist()
        composeTestRule.onNodeWithText("MUSIC").assertDoesNotExist()
        composeTestRule.onNodeWithTag("lyrics_lazy_column").assertDoesNotExist()

        // Advance playback to next word ("MUSIC")
        composeTestRule.runOnIdle { posMs = 3100L }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("MUSIC").assertIsDisplayed()
        composeTestRule.onNodeWithText("LOVE").assertDoesNotExist()

        // Switch track to line-only LRC -> automatically falls back to Single-Line Animated Lyrics
        composeTestRule.runOnIdle {
            currentSong = testSong(id = 902L, title = "Line Only")
            doc = lineOnlyDoc()
            posMs = 6500L
            appearance = appearance.copy(
                visualConfig = appearance.visualConfig.copy(
                    wordCapitalization = LyricsWordCapitalization.ORIGINAL
                )
            )
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("single_line_lyrics_stage").assertIsDisplayed()
        composeTestRule.onNodeWithText("Second line carries the melody").assertIsDisplayed()
        composeTestRule.onNodeWithText("First line only synced").assertDoesNotExist()
        composeTestRule.onNodeWithText("Third line waits quietly").assertDoesNotExist()
        composeTestRule.onNodeWithTag("lyrics_lazy_column").assertDoesNotExist()

        // Exit button returns to full lyrics mode
        composeTestRule.onNodeWithTag("focus_word_single_line_exit_button").performClick()
        composeTestRule.waitForIdle()
        assertFalse(appearance.visualConfig.focusWordSingleLineEnabled)
        composeTestRule.onNodeWithTag("lyrics_lazy_column").assertIsDisplayed()
    }
}
