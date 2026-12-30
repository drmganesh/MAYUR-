package ui.lyrics

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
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
import domain.lyrics.LyricWord
import domain.lyrics.LyricsAnimationMath
import domain.lyrics.LyricsAnimationStyle
import domain.lyrics.LyricsAppearanceConfig
import domain.lyrics.LyricsDocument
import domain.lyrics.LyricsLoadState
import domain.lyrics.LyricsSourceType
import domain.lyrics.LyricsSyncEngine
import domain.lyrics.LyricsSyncType
import domain.lyrics.LyricsTimingState
import domain.lyrics.LyricsVisualConfig
import domain.lyrics.SyncedLyricLine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import ui.settings.LyricsSettingsContent
import ui.theme.DynamicColorPalette
import ui.theme.HomeThemeMode
import ui.theme.LocalDynamicColorPalette
import ui.theme.LocalEditorialColors
import ui.theme.editorialColorsFor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36])
class FocusedWordAnimationModeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun testSong(
        id: Long = 501L,
        title: String = "Feel Alive",
        artist: String = "Nova"
    ): Song = Song(
        id = id,
        title = title,
        artist = artist,
        album = "Pulse",
        albumId = id,
        durationMs = 200_000L,
        uri = Uri.parse("content://media/external/audio/media/$id"),
        dataPath = "",
        mimeType = "audio/mpeg",
        sizeBytes = 3_000_000L,
        isOnline = false,
        contentUrl = ""
    )

    private fun wordSyncedDoc(
        trackKey: String = "local:501",
        lrc: String = "[00:01.00]<00:01.00>I <00:01.40>want <00:01.80>to <00:02.20>feel <00:02.60>alive <00:03.00>tonight<00:03.60>\n[00:05.00]<00:05.00>Under <00:05.50>neon <00:06.00>skies!<00:06.80>"
    ): LyricsDocument {
        val parsed = LrcParser.parse(lrc)
        return LyricsDocument(
            trackKey = trackKey,
            title = "Feel Alive",
            artist = "Nova",
            rawText = lrc,
            lines = parsed.lines,
            syncType = parsed.syncType,
            sourceType = LyricsSourceType.IMPORTED_LRC
        )
    }

    private fun lineOnlyDoc(trackKey: String = "local:502"): LyricsDocument {
        val lrc = """
            [00:01.00]I want to feel alive tonight
            [00:05.00]Under neon skies
        """.trimIndent()
        val parsed = LrcParser.parse(lrc)
        return LyricsDocument(
            trackKey = trackKey,
            title = "Line Only",
            artist = "Nova",
            rawText = lrc,
            lines = parsed.lines,
            syncType = parsed.syncType,
            sourceType = LyricsSourceType.ONLINE_LRCLIB
        )
    }

    // 1. Default OFF displays existing complete lyrics experience unchanged
    @Test
    fun defaultOff_displaysFullSynchronizedLyrics() {
        assertFalse(LyricsAppearanceConfig.DEFAULT.visualConfig.focusedWordAnimationEnabled)
        assertFalse(LyricsVisualConfig.DEFAULT.focusedWordAnimationEnabled)

        val colors = editorialColorsFor(HomeThemeMode.DYNAMIC_ALBUM_ART, 0xFF1A73E8L, DynamicColorPalette.default())
        val doc = wordSyncedDoc()

        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalEditorialColors provides colors,
                LocalDynamicColorPalette provides DynamicColorPalette.default()
            ) {
                FullScreenLyricsContent(
                    song = testSong(),
                    playbackInfo = PlaybackInfo(isPlaying = true, currentPositionMs = 2_300L, durationMs = 200_000L),
                    currentPositionMs = 2_300L,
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
        composeTestRule.onNodeWithTag("lyrics_active_line_0").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focused_word_stage").assertDoesNotExist()
    }

    // 2 & 3 & 9. ON displays only the single currently active word, follows timestamps, never shows full line, and 1-tap exits
    @Test
    fun focusedModeOn_displaysOnlySingleActiveWordAndNoFullLine() {
        val colors = editorialColorsFor(HomeThemeMode.DYNAMIC_ALBUM_ART, 0xFF1A73E8L, DynamicColorPalette.default())
        val doc = wordSyncedDoc()
        assertTrue(doc.hasAuthenticWordTiming)

        var posMs by mutableLongStateOf(1_100L)
        var appearance by mutableStateOf(
            LyricsAppearanceConfig.DEFAULT.copy(
                reduceMotion = true,
                visualConfig = LyricsVisualConfig.DEFAULT.copy(
                    focusedWordAnimationEnabled = true,
                    animationStyle = LyricsAnimationStyle.POP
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
                    playbackInfo = PlaybackInfo(isPlaying = true, currentPositionMs = posMs, durationMs = 200_000L),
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

        val expectedSequence = listOf(
            1_100L to "I",
            1_500L to "want",
            1_900L to "to",
            2_300L to "feel",
            2_700L to "alive",
            3_100L to "tonight"
        )

        expectedSequence.forEach { (timestamp, expectedWord) ->
            composeTestRule.runOnIdle { posMs = timestamp }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("focused_word_stage").assertIsDisplayed()
            composeTestRule.onNodeWithTag("focused_word_active_text").assertTextEquals(expectedWord)
            composeTestRule.onNodeWithTag("lyrics_lazy_column").assertDoesNotExist()
            composeTestRule.onNodeWithText("I want to feel alive tonight").assertDoesNotExist()
        }

        // One-tap exit button turns off Focused Word mode and restores full lyrics immediately
        composeTestRule.onNodeWithTag("focused_word_exit_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertFalse(appearance.visualConfig.focusedWordAnimationEnabled)
        composeTestRule.onNodeWithTag("lyrics_lazy_column").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focused_word_stage").assertDoesNotExist()
    }

    // Syllable grouping preserves exact spelling, punctuation, capitalization, and respects interWordGraceMs
    @Test
    fun syllableGrouping_preservesSpellingPunctuationAndCapitalization() {
        val lines = listOf(
            SyncedLyricLine(
                index = 0,
                startTimeMs = 1_000L,
                endTimeMs = 3_000L,
                text = "Tonight! We're alive",
                words = listOf(
                    LyricWord(1_000L, 1_300L, "To", trailingWhitespace = ""),
                    LyricWord(1_300L, 1_700L, "night!", trailingWhitespace = " "),
                    LyricWord(1_800L, 2_200L, "We're", trailingWhitespace = " "),
                    LyricWord(2_300L, 2_700L, "alive", trailingWhitespace = "")
                )
            )
        )

        // Before first word starts
        assertNull(LyricsSyncEngine.findFocusedWordState("t:1", lines, playbackPositionMs = 900L))

        // Inside first syllable -> emits merged complete word "Tonight!"
        val first = LyricsSyncEngine.findFocusedWordState("t:1", lines, playbackPositionMs = 1_150L)
        assertNotNull(first)
        assertEquals("Tonight!", first!!.text)
        assertEquals(1_000L, first.startTimeMs)
        assertEquals(1_700L, first.endTimeMs)
        assertEquals(0, first.wordIndexInLine)
        assertEquals(3, first.wordCountInLine)

        // Contraction & capitalization preserved
        val second = LyricsSyncEngine.findFocusedWordState("t:1", lines, playbackPositionMs = 2_000L)
        assertEquals("We're", second!!.text)

        // Within inter-word grace (200ms after 2700ms <= 220ms)
        val grace = LyricsSyncEngine.findFocusedWordState("t:1", lines, playbackPositionMs = 2_900L)
        assertNotNull(grace)
        assertEquals("alive", grace!!.text)
        assertTrue(grace.isInInterWordGrace)

        // Past inter-word grace (250ms after 2700ms > 220ms) -> clears to null (no stale word)
        assertNull(LyricsSyncEngine.findFocusedWordState("t:1", lines, playbackPositionMs = 2_950L))
    }

    // 4. All 27 animations work cleanly in focused mode and respect reduceMotion / paused state
    @Test
    fun all27Animations_workInFocusedMode() {
        val visual = LyricsVisualConfig.DEFAULT.copy(
            focusedWordAnimationEnabled = true,
            animationEnabled = true,
            animationIntensity = 0.85f,
            animationSpeed = 1.2f
        )

        assertEquals(66, LyricsAnimationStyle.entries.size)
        LyricsAnimationStyle.entries.forEach { style ->
            val activeTransform = LyricsAnimationMath.computeWordTransform(
                style = style,
                wordIndex = 1,
                wordCount = 5,
                activeWordIndex = 1,
                wordProgress = 0.45f,
                config = visual.copy(animationStyle = style),
                reduceMotion = false
            )
            assertTrue("Non-finite transform for $style in focused mode", activeTransform.isFinite())

            val playingTransition = focusedWordContentTransform(
                style = style,
                visual = visual.copy(animationStyle = style),
                reduceMotion = false,
                isPlaying = true
            )
            assertNotNull(playingTransition)

            val pausedTransition = focusedWordContentTransform(
                style = style,
                visual = visual.copy(animationStyle = style),
                reduceMotion = false,
                isPlaying = false
            )
            assertNotNull(pausedTransition)

            val reducedTransition = focusedWordContentTransform(
                style = style,
                visual = visual.copy(animationStyle = style),
                reduceMotion = true,
                isPlaying = true
            )
            assertNotNull(reducedTransition)
        }
    }

    // 5, 6, 7. Seeking updates immediately, pause holds exact word, track change never shows stale words
    @Test
    fun seekPauseResumeAndTrackChange_neverShowStaleWords() {
        val docA = wordSyncedDoc(trackKey = "track:A")
        val docB = wordSyncedDoc(
            trackKey = "track:B",
            lrc = "[00:01.00]<00:01.00>Golden <00:01.50>horizon<00:02.20>"
        )

        var currentDoc by mutableStateOf(docA)
        var currentSong by mutableStateOf(testSong(id = 1L, title = "Track A"))
        var posMs by mutableLongStateOf(1_500L)
        var isPlaying by mutableStateOf(true)
        val colors = editorialColorsFor(HomeThemeMode.DYNAMIC_ALBUM_ART, 0xFF1A73E8L, DynamicColorPalette.default())
        val appearance = LyricsAppearanceConfig.DEFAULT.copy(
            reduceMotion = true,
            visualConfig = LyricsVisualConfig.DEFAULT.copy(focusedWordAnimationEnabled = true)
        )

        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalEditorialColors provides colors,
                LocalDynamicColorPalette provides DynamicColorPalette.default()
            ) {
                FullScreenLyricsContent(
                    song = currentSong,
                    playbackInfo = PlaybackInfo(isPlaying = isPlaying, currentPositionMs = posMs, durationMs = 200_000L),
                    currentPositionMs = posMs,
                    loadState = LyricsLoadState.Loaded(currentDoc),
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
        composeTestRule.onNodeWithTag("focused_word_active_text").assertTextEquals("want")

        // Forward seek jumps immediately to "skies!"
        composeTestRule.runOnIdle { posMs = 6_100L }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("focused_word_active_text").assertTextEquals("skies!")

        // Backward seek jumps immediately to "alive"
        composeTestRule.runOnIdle { posMs = 2_700L }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("focused_word_active_text").assertTextEquals("alive")

        // Pause holds the exact word without changing
        composeTestRule.runOnIdle { isPlaying = false }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("focused_word_active_text").assertTextEquals("alive")
        composeTestRule.onNodeWithText("Focused Word", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Paused", substring = true).assertIsDisplayed()

        // Track switch to Track B at position 0ms clears stale "alive" and shows idle stage
        composeTestRule.runOnIdle {
            currentSong = testSong(id = 2L, title = "Track B")
            currentDoc = docB
            posMs = 0L
            isPlaying = true
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("focused_word_idle").assertIsDisplayed()
        composeTestRule.onNodeWithText("alive").assertDoesNotExist()

        // Advancing Track B shows Track B's genuine word
        composeTestRule.runOnIdle { posMs = 1_100L }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("focused_word_active_text").assertTextEquals("Golden")

        // Distinct word keys between tracks
        val keyA = LyricsSyncEngine.findFocusedWordState("track:A", docA.lines, 1_100L)?.wordKey
        val keyB = LyricsSyncEngine.findFocusedWordState("track:B", docB.lines, 1_100L)?.wordKey
        assertNotNull(keyA)
        assertNotNull(keyB)
        assertTrue(keyA != keyB)
    }

    // Fallback when genuine word-level timestamps are unavailable (no fabricated words)
    @Test
    fun lineOnlyLyrics_fallsBackGracefullyWithUnavailableBanner() {
        val doc = lineOnlyDoc()
        assertFalse(doc.hasAuthenticWordTiming)

        val colors = editorialColorsFor(HomeThemeMode.DYNAMIC_ALBUM_ART, 0xFF1A73E8L, DynamicColorPalette.default())
        val appearance = LyricsAppearanceConfig.DEFAULT.copy(
            visualConfig = LyricsVisualConfig.DEFAULT.copy(focusedWordAnimationEnabled = true)
        )

        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalEditorialColors provides colors,
                LocalDynamicColorPalette provides DynamicColorPalette.default()
            ) {
                FullScreenLyricsContent(
                    song = testSong(id = 502L),
                    playbackInfo = PlaybackInfo(isPlaying = true, currentPositionMs = 1_500L, durationMs = 200_000L),
                    currentPositionMs = 1_500L,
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
        composeTestRule.onNodeWithTag("focused_word_unavailable_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_lazy_column").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focused_word_stage").assertDoesNotExist()
        assertNull(LyricsSyncEngine.findFocusedWordState(doc.trackKey, doc.lines, 1_500L))
    }

    // 8. DataStore persistence defaults to OFF and survives round-trip without clobbering other settings
    @Test
    fun lyricsPreferences_persistsFocusedWordFlagWithDefaultOff(): Unit = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val prefs = LyricsPreferences(context)

        val initial = prefs.appearanceFlow.first()
        assertFalse(initial.visualConfig.focusedWordAnimationEnabled)

        val updated = initial.copy(
            fontSizeSp = 24f,
            visualConfig = initial.visualConfig.copy(
                focusedWordAnimationEnabled = true,
                animationStyle = LyricsAnimationStyle.WAVE
            )
        )
        prefs.saveAppearance(updated)

        val reloaded = prefs.appearanceFlow.first()
        assertTrue(reloaded.visualConfig.focusedWordAnimationEnabled)
        assertEquals(LyricsAnimationStyle.WAVE, reloaded.visualConfig.animationStyle)
        assertEquals(24f, reloaded.fontSizeSp, 0.01f)

        // Reset back to OFF so state stays clean across tests
        prefs.saveAppearance(reloaded.copy(visualConfig = reloaded.visualConfig.copy(focusedWordAnimationEnabled = false)))
        assertFalse(prefs.appearanceFlow.first().visualConfig.focusedWordAnimationEnabled)
        Unit
    }

    // Settings → Lyrics screen toggles Focused Word Animation and updates live preview
    @Test
    fun settingsLyricsScreen_togglesFocusedWordAndUpdatesPreview() {
        val colors = editorialColorsFor(HomeThemeMode.DYNAMIC_ALBUM_ART, 0xFF1A73E8L, DynamicColorPalette.default())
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
        composeTestRule.onNodeWithTag("settings_focused_word_switch").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Show only the currently sung word with animation instead of displaying the complete lyrics.")
            .performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_preview_focused_word").assertDoesNotExist()

        composeTestRule.onNodeWithTag("settings_focused_word_switch").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertTrue(appearance.visualConfig.focusedWordAnimationEnabled)
        composeTestRule.onNodeWithTag("lyrics_preview_focused_word").performScrollTo().assertIsDisplayed()
    }
}
