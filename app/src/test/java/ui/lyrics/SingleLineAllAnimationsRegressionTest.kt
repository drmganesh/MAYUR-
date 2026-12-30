package ui.lyrics

import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.model.PlaybackInfo
import com.example.model.Song
import domain.lyrics.IndicTransliterator
import domain.lyrics.LrcParser
import domain.lyrics.LyricsAnimationMath
import domain.lyrics.LyricsAnimationStyle
import domain.lyrics.LyricsAppearanceConfig
import domain.lyrics.LyricsDocument
import domain.lyrics.LyricsLoadState
import domain.lyrics.LyricsSourceType
import domain.lyrics.LyricsTimingState
import domain.lyrics.LyricsTransliterationLanguage
import domain.lyrics.LyricsVisualConfig
import domain.lyrics.LyricsWordCapitalization
import domain.lyrics.SyncedLyricLine
import domain.lyrics.TransliterationDisplayMode
import domain.lyrics.WordAnimationTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.theme.DynamicColorPalette
import ui.theme.HomeThemeMode
import ui.theme.LocalDynamicColorPalette
import ui.theme.LocalEditorialColors
import ui.theme.editorialColorsFor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SingleLineAllAnimationsRegressionTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun testSong(id: Long = 810L, title: String = "Starlight"): Song = Song(
        id = id,
        title = title,
        artist = "MAYUR",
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

    private fun lineOnlyDoc(
        trackKey: String = "local:810",
        title: String = "Starlight",
        line1Text: String = "First line glowing bright",
        line2Text: String = "Second line floats on air"
    ): LyricsDocument {
        val lrc = """
            [00:02.00]$line1Text
            [00:06.00]$line2Text
            [00:10.00]Third line gently fades
        """.trimIndent()
        val parsed = LrcParser.parse(lrc)
        return LyricsDocument(
            trackKey = trackKey,
            title = title,
            artist = "MAYUR",
            rawText = lrc,
            lines = parsed.lines,
            syncType = parsed.syncType,
            sourceType = LyricsSourceType.ONLINE_LRCLIB
        )
    }

    private fun wordSyncedDoc(trackKey: String = "local:811", title: String = "Pulse"): LyricsDocument {
        val lrc = """
            [00:01.00]<00:01.00>I <00:01.40>love <00:01.90>listening <00:02.60>to <00:03.00>music<00:03.80>
            [00:06.00]<00:06.00>Feel <00:06.50>the <00:07.00>rhythm <00:07.60>glow<00:08.50>
        """.trimIndent()
        val parsed = LrcParser.parse(lrc)
        return LyricsDocument(
            trackKey = trackKey,
            title = title,
            artist = "MAYUR",
            rawText = lrc,
            lines = parsed.lines,
            syncType = parsed.syncType,
            sourceType = LyricsSourceType.IMPORTED_LRC
        )
    }

    private fun hindiLineOnlyDoc(trackKey: String = "local:812", title: String = "Namaste"): LyricsDocument {
        val lrc = """
            [00:02.00]नमस्ते दुनिया
            [00:06.00]दिल की आवाज़ सुनो
        """.trimIndent()
        val parsed = LrcParser.parse(lrc)
        return LyricsDocument(
            trackKey = trackKey,
            title = title,
            artist = "MAYUR",
            rawText = lrc,
            lines = parsed.lines,
            syncType = parsed.syncType,
            sourceType = LyricsSourceType.ONLINE_LRCLIB
        )
    }

    // ─── Engine & Lifecycle Regression Tests (All 27 Styles) ───────────────────────

    @Test
    fun all27Styles_produceValidLineLevelTransforms_andRespectControlsAndReduceMotion() {
        val baseConfig = LyricsVisualConfig.DEFAULT.copy(
            animationEnabled = true,
            animationIntensity = 0.85f,
            movementDistance = 0.75f,
            perspectiveDepth = 0.75f,
            scaleIntensity = 0.80f,
            animationSpeed = 1.2f,
            emojiEnabled = true
        )

        for (style in LyricsAnimationStyle.entries) {
            val cfg = baseConfig.copy(animationStyle = style)
            val transform = LyricsAnimationMath.computeWordTransform(
                style = style,
                wordIndex = 0,
                wordCount = 1,
                activeWordIndex = 0,
                wordProgress = 0.35f,
                config = cfg,
                reduceMotion = false
            )
            assertTrue("$style transform must be finite", transform.isFinite())
            if (style == LyricsAnimationStyle.CLASSIC) {
                assertEquals("CLASSIC must be identity", WordAnimationTransform.IDENTITY, transform)
            } else {
                assertNotEquals("$style must animate active line", WordAnimationTransform.IDENTITY, transform)
            }

            // Reduce motion & disabled animations must strictly return IDENTITY
            assertEquals(
                WordAnimationTransform.IDENTITY,
                LyricsAnimationMath.computeWordTransform(
                    style = style, wordIndex = 0, wordCount = 1,
                    activeWordIndex = 0, wordProgress = 0.35f,
                    config = cfg, reduceMotion = true
                )
            )
            assertEquals(
                WordAnimationTransform.IDENTITY,
                LyricsAnimationMath.computeWordTransform(
                    style = style, wordIndex = 0, wordCount = 1,
                    activeWordIndex = 0, wordProgress = 0.35f,
                    config = cfg.copy(animationEnabled = false), reduceMotion = false
                )
            )

            // Both single-line and focused-word transition builders must return valid transforms
            assertNotNull(singleLineContentTransform(cfg, reduceMotion = false, isPlaying = true))
            assertNotNull(singleLineContentTransform(cfg, reduceMotion = false, isPlaying = false))
            assertNotNull(singleLineContentTransform(cfg, reduceMotion = true, isPlaying = true))
            assertNotNull(focusedWordContentTransform(style, cfg, reduceMotion = false, isPlaying = true))

            // Particles must stay bounded for every style
            val particles = LyricsAnimationMath.computeEffectParticles(
                style = style,
                activeWordIndex = 0,
                wordCount = 1,
                wordProgress = 0.35f,
                config = cfg,
                lineText = "Love and starlight tonight",
                reduceMotion = false
            )
            particles.forEach { p ->
                assertTrue("$style particle nx finite", p.nx.isFinite())
                assertTrue("$style particle ny finite", p.ny.isFinite())
            }
        }
    }

    @Test
    fun intensityAndSpeed_affectLineAnimationDeterministically() {
        val low = LyricsVisualConfig.DEFAULT.copy(
            animationStyle = LyricsAnimationStyle.WAVE,
            animationIntensity = 0.2f,
            animationSpeed = 0.6f
        )
        val high = low.copy(animationIntensity = 1.0f, animationSpeed = 1.8f)

        val tLow = LyricsAnimationMath.computeWordTransform(
            style = LyricsAnimationStyle.WAVE,
            wordIndex = 0, wordCount = 1, activeWordIndex = 0,
            wordProgress = 0.4f, config = low
        )
        val tHigh = LyricsAnimationMath.computeWordTransform(
            style = LyricsAnimationStyle.WAVE,
            wordIndex = 0, wordCount = 1, activeWordIndex = 0,
            wordProgress = 0.4f, config = high
        )
        assertNotEquals(tLow, tHigh)
    }

    @Test
    fun resolveSingleLineLyricState_stableWithinLine_changesOnReloadEditSeekAndTrackSwitch() {
        val linesA = listOf(
            SyncedLyricLine(0, 2000L, 6000L, "Hello world"),
            SyncedLyricLine(1, 6000L, 10000L, "Second line")
        )
        val sameTick1 = resolveSingleLineLyricState("t1", linesA, 0)!!
        val sameTick2 = resolveSingleLineLyricState("t1", linesA, 0)!!
        assertEquals("Same line must keep stable key", sameTick1.lineKey, sameTick2.lineKey)

        val nextLine = resolveSingleLineLyricState("t1", linesA, 1)!!
        assertNotEquals(sameTick1.lineKey, nextLine.lineKey)

        val otherTrack = resolveSingleLineLyricState("t2", linesA, 0)!!
        assertNotEquals(sameTick1.lineKey, otherTrack.lineKey)

        // Reloaded lyrics with identical trackKey/index/startTimeMs but changed endTimeMs or text
        val reloadedEnd = listOf(SyncedLyricLine(0, 2000L, 5500L, "Hello world"))
        assertNotEquals(sameTick1.lineKey, resolveSingleLineLyricState("t1", reloadedEnd, 0)!!.lineKey)

        val reloadedText = listOf(SyncedLyricLine(0, 2000L, 6000L, "Hello galaxy"))
        assertNotEquals(sameTick1.lineKey, resolveSingleLineLyricState("t1", reloadedText, 0)!!.lineKey)
    }

    // ─── Compose UI Regression Across All 4 Modes ──────────────────────────────────

    @Test
    fun singleLineMode_runsExistingEngineOnLineOnlyTracks_andHandlesStyleSwitchSeekPauseAndTrackChange() {
        val colors = editorialColorsFor(
            HomeThemeMode.DYNAMIC_ALBUM_ART,
            0xFF1A73E8L,
            DynamicColorPalette.default()
        )
        var currentSong by mutableStateOf(testSong(810L, "Starlight"))
        var doc by mutableStateOf(lineOnlyDoc())
        var posMs by mutableLongStateOf(3000L)
        var isPlaying by mutableStateOf(true)
        var appearance by mutableStateOf(
            LyricsAppearanceConfig.DEFAULT.copy(
                reduceMotion = false,
                visualConfig = LyricsVisualConfig.DEFAULT.copy(
                    singleLineAnimatedLyricsEnabled = true,
                    animationEnabled = true,
                    animationStyle = LyricsAnimationStyle.FIREWORKS,
                    emojiEnabled = true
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
                    playbackInfo = PlaybackInfo(isPlaying = isPlaying, currentPositionMs = posMs, durationMs = 200_000L),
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

        // Line-only active line MUST use the animated engine (not static fallback Text)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("single_line_lyrics_stage").assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_animated_line_0", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_animated_line_text_0", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("First line glowing bright").assertIsDisplayed()
        composeTestRule.onNodeWithText("Second line floats on air").assertDoesNotExist()
        composeTestRule.onNodeWithTag("lyrics_lazy_column").assertDoesNotExist()

        // Switch animation style live -> active line stays animated without restarting or disappearing
        composeTestRule.runOnIdle {
            appearance = appearance.copy(
                visualConfig = appearance.visualConfig.copy(animationStyle = LyricsAnimationStyle.DNA)
            )
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("lyrics_animated_line_0", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("First line glowing bright").assertIsDisplayed()

        // Pause & seek forward to line 1
        composeTestRule.runOnIdle {
            isPlaying = false
            posMs = 6800L
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("lyrics_animated_line_1", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Second line floats on air").assertIsDisplayed()

        // Resume & switch to word-synced track -> uses full word-by-word karaoke renderer inside Single-Line
        composeTestRule.runOnIdle {
            isPlaying = true
            currentSong = testSong(811L, "Pulse")
            doc = wordSyncedDoc()
            posMs = 1550L
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("lyrics_word_synced_line_0", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_word_0_1", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_lazy_column").assertDoesNotExist()

        // Switch to CLASSIC -> uses calm non-transform branch cleanly
        composeTestRule.runOnIdle {
            currentSong = testSong(810L, "Starlight")
            doc = lineOnlyDoc()
            posMs = 3000L
            appearance = appearance.copy(
                visualConfig = appearance.visualConfig.copy(animationStyle = LyricsAnimationStyle.CLASSIC)
            )
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("lyrics_animated_line_0", useUnmergedTree = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("First line glowing bright").assertIsDisplayed()
    }

    @Test
    fun normalFullLyricsMode_andCombinedFallback_shareSameAnimatedLineEngine_andPreserveTransliteration() {
        val colors = editorialColorsFor(
            HomeThemeMode.DYNAMIC_ALBUM_ART,
            0xFF1A73E8L,
            DynamicColorPalette.default()
        )
        var currentSong by mutableStateOf(testSong(812L, "Namaste"))
        var doc by mutableStateOf(hindiLineOnlyDoc())
        var posMs by mutableLongStateOf(2500L)
        var appearance by mutableStateOf(
            LyricsAppearanceConfig.DEFAULT.copy(
                reduceMotion = false,
                visualConfig = LyricsVisualConfig.DEFAULT.copy(
                    singleLineAnimatedLyricsEnabled = false,
                    focusWordSingleLineEnabled = false,
                    animationEnabled = true,
                    animationStyle = LyricsAnimationStyle.CUBE,
                    wordCapitalization = LyricsWordCapitalization.UPPERCASE,
                    transliterationEnabled = true,
                    transliterationDisplayMode = TransliterationDisplayMode.ENGLISH_TRANSLITERATION,
                    transliterationLanguage = LyricsTransliterationLanguage.HINDI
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

        // 1. Normal full lyrics mode: only active line is animated; transliteration + uppercase applied
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("lyrics_lazy_column").assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_animated_line_0", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_animated_line_1", useUnmergedTree = true).assertDoesNotExist()
        val expectedTranslit = IndicTransliterator.transliterate(
            text = "नमस्ते दुनिया",
            language = LyricsTransliterationLanguage.HINDI,
            capitalizeEachWord = false
        ).uppercase()
        composeTestRule.onNodeWithText(expectedTranslit).assertIsDisplayed()

        // 2. Combined Focus Word + Single-Line fallback on line-only track uses identical animated line engine
        composeTestRule.runOnIdle {
            appearance = appearance.copy(
                visualConfig = appearance.visualConfig.copy(
                    focusWordSingleLineEnabled = true,
                    animationStyle = LyricsAnimationStyle.WAVE
                )
            )
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("focus_word_single_line_stage").assertIsDisplayed()
        composeTestRule.onNodeWithTag("single_line_lyrics_stage").assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_animated_line_0", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText(expectedTranslit).assertIsDisplayed()

        // 3. Combined mode on word-synced track keeps Focus Word Animation primary
        composeTestRule.runOnIdle {
            currentSong = testSong(811L, "Pulse")
            doc = wordSyncedDoc()
            posMs = 1450L // stays inside "love" [1400, 1900) across the 350ms interpolator lead window
            appearance = appearance.copy(
                visualConfig = appearance.visualConfig.copy(
                    transliterationEnabled = false,
                    animationStyle = LyricsAnimationStyle.POP
                )
            )
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("focused_word_stage").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focused_word_active_text").assertIsDisplayed()
        composeTestRule.onNodeWithText("LOVE").assertIsDisplayed()
    }
}
