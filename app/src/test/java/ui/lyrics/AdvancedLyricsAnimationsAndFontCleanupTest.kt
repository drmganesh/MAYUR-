package ui.lyrics

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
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
import domain.lyrics.LyricsAnimationCategory
import domain.lyrics.LyricsAnimationStyle
import domain.lyrics.LyricsAppearanceConfig
import domain.lyrics.LyricsCustomPreset
import domain.lyrics.LyricsDocument
import domain.lyrics.LyricsFontBase
import domain.lyrics.LyricsFontPairId
import domain.lyrics.LyricsLoadState
import domain.lyrics.LyricsRevealEffects
import domain.lyrics.LyricsSourceType
import domain.lyrics.LyricsTimingState
import domain.lyrics.LyricsVisualConfig
import domain.lyrics.LyricsWordCapitalization
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class AdvancedLyricsAnimationsAndFontCleanupTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun testSong(id: Long = 900L, title: String = "Aurora"): Song = Song(
        id = id,
        title = title,
        artist = "MAYUR",
        album = "Collection",
        albumId = id,
        durationMs = 200_000L,
        uri = Uri.parse("content://media/external/audio/media/$id"),
        dataPath = "",
        mimeType = "audio/mpeg",
        sizeBytes = 3_000_000L,
        isOnline = false,
        contentUrl = ""
    )

    private fun lineOnlyDoc(): LyricsDocument {
        val lrc = """
            [00:02.00]Hello bright starlight
            [00:06.00]Echoes fade tonight
        """.trimIndent()
        val parsed = LrcParser.parse(lrc)
        return LyricsDocument(
            trackKey = "local:900",
            title = "Aurora",
            artist = "MAYUR",
            rawText = lrc,
            lines = parsed.lines,
            syncType = parsed.syncType,
            sourceType = LyricsSourceType.ONLINE_LRCLIB
        )
    }

    private fun wordSyncedDoc(): LyricsDocument {
        val lrc = """
            [00:01.00]<00:01.00>I <00:01.40>love <00:02.10>singing <00:02.90>now<00:03.70>
        """.trimIndent()
        val parsed = LrcParser.parse(lrc)
        return LyricsDocument(
            trackKey = "local:901",
            title = "Pulse",
            artist = "MAYUR",
            rawText = lrc,
            lines = parsed.lines,
            syncType = parsed.syncType,
            sourceType = LyricsSourceType.IMPORTED_LRC
        )
    }

    @Test
    fun fontCleanup_retainsExactlyTwoBundledBuiltInFonts_andFallsBackDeletedNamesSafely() = runBlocking {
        assertEquals(listOf(LyricsFontPairId.STAGE_GEOMETRIC, LyricsFontPairId.STUDIO_CLEAN), LyricsFontPairId.entries)
        assertEquals(listOf(LyricsFontBase.OUTFIT, LyricsFontBase.PLUS_JAKARTA), LyricsFontBase.entries)

        // Legacy preset referencing removed font falls back safely to STAGE_GEOMETRIC
        val legacyJson = JSONObject().apply {
            put("id", "legacy_1")
            put("name", "Old Serif")
            put("animationStyle", "WAVE")
            put("fontPair", "CINEMA_SERIF")
        }
        val parsed = LyricsCustomPreset.fromJson(legacyJson)
        assertEquals(LyricsFontPairId.STAGE_GEOMETRIC, parsed?.fontPair)

        // Custom imported fontId survives save/load untouched
        val context: Context = ApplicationProvider.getApplicationContext()
        val prefs = LyricsPreferences(context)
        prefs.saveAppearance(
            LyricsAppearanceConfig.DEFAULT.copy(
                visualConfig = LyricsVisualConfig.DEFAULT.copy(
                    fontPair = LyricsFontPairId.STUDIO_CLEAN,
                    customFontId = "user_custom_ttf_123"
                )
            )
        )
        val loaded = prefs.appearanceFlow.first()
        assertEquals("user_custom_ttf_123", loaded.visualConfig.customFontId)
        assertEquals(LyricsFontPairId.STUDIO_CLEAN, loaded.visualConfig.fontPair)
    }

    @Test
    fun all40RequestedAnimations_existInExpectedCategories() {
        val typing = LyricsAnimationStyle.entries.filter { it.category == LyricsAnimationCategory.TYPING }
        val zoom = LyricsAnimationStyle.entries.filter { it.category == LyricsAnimationCategory.ZOOM }
        val movement = LyricsAnimationStyle.entries.filter { it.category == LyricsAnimationCategory.MOVEMENT }
        val light = LyricsAnimationStyle.entries.filter { it.category == LyricsAnimationCategory.LIGHT }
        val creative = LyricsAnimationStyle.entries.filter { it.category == LyricsAnimationCategory.CREATIVE }

        assertEquals(6, typing.size)
        assertEquals(6, zoom.size)
        assertEquals(8, movement.size)
        assertTrue(movement.contains(LyricsAnimationStyle.DRIFT))
        assertEquals(8, light.size)
        assertEquals(12, creative.size)
        assertEquals(40, typing.size + zoom.size + movement.size + light.size + creative.size)
        assertEquals(66, LyricsAnimationStyle.entries.size)
    }

    @Test
    fun revealEffects_handleTypingIndicGraphemesCursorBlurGlowAndStaggerSafely() {
        val english = "Hello world today"
        val tEarly = LyricsRevealEffects.computeRevealedText(english, LyricsAnimationStyle.TYPEWRITER, 0.25f)
        val tFull = LyricsRevealEffects.computeRevealedText(english, LyricsAnimationStyle.TYPEWRITER, 1.0f)
        assertTrue(tEarly.length < english.length)
        assertEquals(english, tFull)

        val revEarly = LyricsRevealEffects.computeRevealedText(english, LyricsAnimationStyle.REVERSE_TYPING, 0.1f)
        val revLate = LyricsRevealEffects.computeRevealedText(english, LyricsAnimationStyle.REVERSE_TYPING, 0.85f)
        assertEquals(english, revEarly)
        assertTrue(revLate.length < english.length)

        val wEarly = LyricsRevealEffects.computeRevealedText(english, LyricsAnimationStyle.WORD_TYPING, 0.2f)
        assertEquals("Hello", wEarly)
        assertEquals(english, LyricsRevealEffects.computeRevealedText(english, LyricsAnimationStyle.WORD_TYPING, 1.0f))

        val cursor = LyricsRevealEffects.computeRevealedText(english, LyricsAnimationStyle.CURSOR_TYPING, 0.2f)
        assertTrue(cursor.endsWith("|"))

        val terminal = LyricsRevealEffects.computeRevealedText(english, LyricsAnimationStyle.TERMINAL_REVEAL, 0.0f)
        assertTrue(terminal.endsWith("▌"))

        // Indic Devanagari & Odia clusters must never break mid-matra
        val hindi = "नमस्ते दुनिया"
        val clusters = LyricsRevealEffects.splitGraphemes(hindi)
        val partialHindi = LyricsRevealEffects.computeRevealedText(hindi, LyricsAnimationStyle.TYPEWRITER, 0.35f)
        assertTrue(partialHindi.isNotEmpty())
        assertTrue(clusters.joinToString("") == hindi)
        assertEquals(hindi, LyricsRevealEffects.computeRevealedText(hindi, LyricsAnimationStyle.TYPEWRITER, 0.5f, reduceMotion = true))

        // Blur & glow helpers
        assertTrue(LyricsRevealEffects.computeBlurRadiusDp(LyricsAnimationStyle.BLUR_TO_CLEAR, 0f, 1f, false) > 0f)
        assertEquals(0f, LyricsRevealEffects.computeBlurRadiusDp(LyricsAnimationStyle.BLUR_TO_CLEAR, 0f, 1f, true), 0.001f)
        assertTrue(LyricsRevealEffects.computeEffectiveGlowIntensity(LyricsAnimationStyle.NEON_PULSE, 0.5f, 1f, 0.2f, false) > 0.2f)
        assertTrue(LyricsRevealEffects.computeStaggerAlpha(0, 5, 0.2f, 1f) > LyricsRevealEffects.computeStaggerAlpha(4, 5, 0.2f, 1f))
    }

    @Test
    fun animationSelector_shows66Styles2BuiltInFontsAndPreviewButton() {
        var config by mutableStateOf(LyricsAppearanceConfig.DEFAULT)
        val colors = editorialColorsFor(HomeThemeMode.DYNAMIC_ALBUM_ART, 0xFF1A73E8L, DynamicColorPalette.default())

        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalEditorialColors provides colors,
                LocalDynamicColorPalette provides DynamicColorPalette.default()
            ) {
                LyricsAppearanceSheetContent(
                    config = config,
                    dynamicAccentColor = Color(0xFF4DD0E1L),
                    colors = colors,
                    onApplyPreset = { config = config.withPreset(it) },
                    onUpdateConfig = { transform -> config = transform(config) },
                    onDismiss = {},
                    enableLivePreviewLoop = false
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("66 Styles · Live Preview").assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_anim_preview_button").performScrollTo().assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("lyrics_anim_filter_typing").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("lyrics_anim_typewriter").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("lyrics_anim_apply_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(LyricsAnimationStyle.TYPEWRITER, config.visualConfig.animationStyle)

        // Fonts tab shows only the 2 retained built-in fonts
        composeTestRule.onNodeWithTag("lyrics_tab_fonts").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("BUILT-IN FONTS (2)").assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_font_pair_stage_geometric").assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_font_pair_studio_clean").assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_font_pair_cinema_serif").assertDoesNotExist()
    }

    @Test
    fun singleLineAndFocusWordModes_renderNewTypingAndLightAnimationsCleanly() {
        val colors = editorialColorsFor(HomeThemeMode.DYNAMIC_ALBUM_ART, 0xFF1A73E8L, DynamicColorPalette.default())
        var song by mutableStateOf(testSong(900L, "Aurora"))
        var doc by mutableStateOf(lineOnlyDoc())
        var posMs by mutableLongStateOf(4200L)
        var appearance by mutableStateOf(
            LyricsAppearanceConfig.DEFAULT.copy(
                reduceMotion = false,
                visualConfig = LyricsVisualConfig.DEFAULT.copy(
                    singleLineAnimatedLyricsEnabled = true,
                    animationEnabled = true,
                    animationStyle = LyricsAnimationStyle.CURSOR_TYPING,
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
                    song = song,
                    playbackInfo = PlaybackInfo(isPlaying = false, currentPositionMs = posMs, durationMs = 200_000L),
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
                    onBack = {}, onTogglePlayPause = {}, onPlayNext = {}, onPlayPrevious = {},
                    onSeekTo = {}, onSeekToLyricLine = {}, onAdjustTimingDelta = {},
                    onSetTimingOffset = {}, onResetTimingOffset = {}, onSaveGlobalTimingOffset = {},
                    onUseGlobalTimingOffset = {}, onApplyPreset = {},
                    onUpdateAppearance = { transform -> appearance = transform(appearance) },
                    onSelectSource = {}, onRefreshLyrics = {}, onRequestImportLrc = {},
                    onSearchOnline = {}, onApplySearchCandidate = {}, onSaveEditedLyrics = {},
                    onSaveLyricsLocally = {}, onDismissFeedback = {}
                )
            }
        }

        // Single-line Cursor Typing reveals active line with uppercase + cursor
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("single_line_lyrics_stage").assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_animated_line_0", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Echoes fade tonight").assertDoesNotExist()

        // Switch to Focus Word + Single-Line on word-synced track with LIGHT_SWEEP
        composeTestRule.runOnIdle {
            song = testSong(901L, "Pulse")
            doc = wordSyncedDoc()
            posMs = 1650L
            appearance = appearance.copy(
                visualConfig = appearance.visualConfig.copy(
                    singleLineAnimatedLyricsEnabled = false,
                    focusWordSingleLineEnabled = true,
                    animationStyle = LyricsAnimationStyle.LIGHT_SWEEP
                )
            )
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("focused_word_stage").assertIsDisplayed()
        composeTestRule.onNodeWithTag("focused_word_active_text").assertIsDisplayed()
        composeTestRule.onNodeWithText("LOVE").assertIsDisplayed()
        assertFalse(LyricsFontPairId.entries.any { it.name == "CINEMA_SERIF" })
    }
}
