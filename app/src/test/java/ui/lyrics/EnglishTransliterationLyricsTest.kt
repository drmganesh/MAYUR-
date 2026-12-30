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
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ApplicationProvider
import com.example.model.PlaybackInfo
import com.example.model.Song
import data.lyrics.LyricsTransliterationCache
import data.preferences.LyricsPreferences
import domain.lyrics.IndicTransliterator
import domain.lyrics.LrcParser
import domain.lyrics.LyricsAppearanceConfig
import domain.lyrics.LyricsDocument
import domain.lyrics.LyricsFontFamilyOption
import domain.lyrics.LyricsLoadState
import domain.lyrics.LyricsSourceType
import domain.lyrics.LyricsTextAlignMode
import domain.lyrics.LyricsTimingState
import domain.lyrics.LyricsTransliterationLanguage
import domain.lyrics.LyricsVisualConfig
import domain.lyrics.LyricsWordCapitalization
import domain.lyrics.TransliterationDisplayMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
class EnglishTransliterationLyricsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun testSong(
        id: Long = 801L,
        title: String = "Namaste",
        artist: String = "MAYUR"
    ): Song = Song(
        id = id,
        title = title,
        artist = artist,
        album = "Indic",
        albumId = id,
        durationMs = 200_000L,
        uri = Uri.parse("content://media/external/audio/media/$id"),
        dataPath = "",
        mimeType = "audio/mpeg",
        sizeBytes = 3_000_000L,
        isOnline = false,
        contentUrl = ""
    )

    private fun hindiWordSyncedDoc(trackKey: String = "local:801"): LyricsDocument {
        val lrc = "[00:01.00]<00:01.00>नमस्ते <00:01.80>दुनिया<00:02.60>\n[00:04.00]<00:04.00>दिल <00:04.50>मेरा <00:05.10>गाये<00:05.90>"
        val parsed = LrcParser.parse(lrc)
        return LyricsDocument(
            trackKey = trackKey,
            title = "Namaste",
            artist = "MAYUR",
            rawText = lrc,
            lines = parsed.lines,
            syncType = parsed.syncType,
            sourceType = LyricsSourceType.IMPORTED_LRC
        )
    }

    private fun odiaLineSyncedDoc(trackKey: String = "local:802"): LyricsDocument {
        val lrc = "[00:01.00]ମୋ ମନ ତୁମକୁ ଖୋଜେ\n[00:05.00]ତୁମେ ମୋ ଜୀବନ"
        val parsed = LrcParser.parse(lrc)
        return LyricsDocument(
            trackKey = trackKey,
            title = "Mo Mana",
            artist = "MAYUR",
            rawText = lrc,
            lines = parsed.lines,
            syncType = parsed.syncType,
            sourceType = LyricsSourceType.ONLINE_LRCLIB
        )
    }

    private fun englishLineSyncedDoc(trackKey: String = "local:803"): LyricsDocument {
        val lrc = "[00:01.00]Music feels alive tonight"
        val parsed = LrcParser.parse(lrc)
        return LyricsDocument(
            trackKey = trackKey,
            title = "Alive",
            artist = "MAYUR",
            rawText = lrc,
            lines = parsed.lines,
            syncType = parsed.syncType,
            sourceType = LyricsSourceType.ONLINE_LRCLIB
        )
    }

    @Test
    fun defaultsToOff_andPreservesExactUserExamples() {
        assertFalse(LyricsVisualConfig.DEFAULT.transliterationEnabled)
        assertFalse(LyricsAppearanceConfig.DEFAULT.visualConfig.transliterationEnabled)

        assertEquals(
            "Namaste Duniya",
            IndicTransliterator.transliterate("नमस्ते दुनिया", LyricsTransliterationLanguage.HINDI)
        )
        assertEquals(
            "Mo Mana Tumaku Khoje",
            IndicTransliterator.transliterate("ମୋ ମନ ତୁମକୁ ଖୋଜେ", LyricsTransliterationLanguage.ODIA)
        )
    }

    @Test
    fun allSupportedIndicScripts_transliterateAccuratelyAndOffline() {
        val samples = listOf(
            LyricsTransliterationLanguage.HINDI to "नमस्ते दुनिया",
            LyricsTransliterationLanguage.ODIA to "ମୋ ମନ ତୁମକୁ ଖୋଜେ",
            LyricsTransliterationLanguage.BENGALI to "আমি তোমায় ভালোবাসি",
            LyricsTransliterationLanguage.SANSKRIT to "सत्यमेव जयते",
            LyricsTransliterationLanguage.TAMIL to "வணக்கம் நண்பா",
            LyricsTransliterationLanguage.TELUGU to "నేను నిన్ను ప్రేమిస్తున్నాను",
            LyricsTransliterationLanguage.KANNADA to "ನಮಸ್ಕಾರ ಗೆಳೆಯ",
            LyricsTransliterationLanguage.MALAYALAM to "നമസ്കാരം കൂട്ടുകാരാ",
            LyricsTransliterationLanguage.GUJARATI to "નમસ્તે દુનિયા",
            LyricsTransliterationLanguage.PUNJABI to "ਸਤਿ ਸ੍ਰੀ ਅਕਾਲ",
            LyricsTransliterationLanguage.MARATHI to "नमस्कार जग",
            LyricsTransliterationLanguage.ASSAMESE to "নমস্কাৰ বন্ধু",
            LyricsTransliterationLanguage.NEPALI to "नमस्ते संसार"
        )

        samples.forEach { (lang, original) ->
            val out = IndicTransliterator.transliterate(original, lang)
            assertTrue("Expected non-empty transliteration for $lang", out.isNotBlank())
            assertNotEquals("Expected Romanized output for $lang", original, out)
            assertFalse("Expected no remaining Indic chars for $lang ($out)", IndicTransliterator.containsIndicScript(out))
            assertEquals("Expected word count preserved for $lang ($out)", original.split(" ").size, out.split(" ").size)
        }

        // Sanskrit preserves final inherent 'a' (no Hindi schwa deletion)
        assertEquals("Rama", IndicTransliterator.transliterate("राम", LyricsTransliterationLanguage.SANSKRIT))
        assertEquals("Namah", IndicTransliterator.transliterate("नमः", LyricsTransliterationLanguage.SANSKRIT))
        assertEquals("Dharma", IndicTransliterator.transliterate("धर्म", LyricsTransliterationLanguage.SANSKRIT))
    }

    @Test
    fun preservesPunctuationWhitespaceLatinWordsEmojisAndNeverTranslates() {
        val mixed = "Hello! नमस्ते, दुनिया? 2027 🎵"
        val out = IndicTransliterator.transliterate(mixed, LyricsTransliterationLanguage.HINDI)
        assertEquals("Hello! Namaste, Duniya? 2027 🎵", out)

        val englishOnly = "Forever young, stay gold!"
        assertEquals(englishOnly, IndicTransliterator.transliterate(englishOnly, LyricsTransliterationLanguage.AUTO))
    }

    @Test
    fun detectsScriptsAutomatically_andFlagsMixedScriptsAsUncertain() {
        val hi = IndicTransliterator.detectLanguage("नमस्ते दुनिया")
        assertEquals(LyricsTransliterationLanguage.HINDI, hi.language)
        assertTrue(hi.hasIndicScript)
        assertFalse(hi.isUncertain)

        val or = IndicTransliterator.detectLanguage("ମୋ ମନ ତୁମକୁ ଖୋଜେ")
        assertEquals(LyricsTransliterationLanguage.ODIA, or.language)
        assertFalse(or.isUncertain)

        val sa = IndicTransliterator.detectLanguage("सत्यमेव जयते नमः")
        assertEquals(LyricsTransliterationLanguage.SANSKRIT, sa.language)

        val asLang = IndicTransliterator.detectLanguage("নমস্কাৰ বন্ধু")
        assertEquals(LyricsTransliterationLanguage.ASSAMESE, asLang.language)

        val ta = IndicTransliterator.detectLanguage("வணக்கம் நண்பா")
        assertEquals(LyricsTransliterationLanguage.TAMIL, ta.language)

        val mixed = IndicTransliterator.detectLanguage("नमस्ते दुनिया ମୋ ମନ ତୁମକୁ ଖୋଜେ")
        assertTrue(mixed.hasIndicScript)
        assertTrue("Expected mixed Hindi+Odia to be flagged uncertain", mixed.isUncertain)
    }

    @Test
    fun wordAlignment_preservesExactOriginalTimestampsAndCachesResults() {
        IndicTransliterator.clearCache()
        val doc = hindiWordSyncedDoc()
        val line = doc.lines.first()
        val originalStarts = line.words.map { it.startTimeMs }
        val originalEnds = line.words.map { it.endTimeMs }

        val aligned = IndicTransliterator.transliterateWordsAligned(
            words = line.words,
            lineText = line.text,
            language = LyricsTransliterationLanguage.HINDI
        )
        assertEquals(line.words.size, aligned.size)
        assertEquals("Namaste ", aligned[0])
        assertEquals("Duniya", aligned[1])
        // Original LyricWord objects and timestamps remain 100% untouched
        assertEquals(originalStarts, line.words.map { it.startTimeMs })
        assertEquals(originalEnds, line.words.map { it.endTimeMs })

        // Local disk cache returns identical result without recomputation failure
        val context: Context = ApplicationProvider.getApplicationContext()
        val firstRun = LyricsTransliterationCache.getOrComputeLines(
            context,
            doc.trackKey,
            doc.lines.map { it.text },
            LyricsTransliterationLanguage.HINDI
        )
        val secondRun = LyricsTransliterationCache.getOrComputeLines(
            context,
            doc.trackKey,
            doc.lines.map { it.text },
            LyricsTransliterationLanguage.HINDI
        )
        assertEquals(firstRun, secondRun)
        assertEquals("Namaste Duniya", secondRun.first())
    }

    @Test
    fun lyricsPreferences_persistsAllTransliterationSettingsRoundTrip(): Unit = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val prefs = LyricsPreferences(context)
        val initial = prefs.appearanceFlow.first()
        assertFalse(initial.visualConfig.transliterationEnabled)

        prefs.saveAppearance(
            initial.copy(
                visualConfig = initial.visualConfig.copy(
                    transliterationEnabled = true,
                    transliterationDisplayMode = TransliterationDisplayMode.BOTH,
                    transliterationLanguage = LyricsTransliterationLanguage.ODIA,
                    transliterationFontSizeMultiplier = 1.05f,
                    transliterationFontFamily = LyricsFontFamilyOption.SERIF,
                    transliterationLineSpacingDp = 10f,
                    transliterationTextAlignment = LyricsTextAlignMode.CENTER,
                    useSeparateTransliterationAlignment = true
                )
            )
        )

        val reloaded = prefs.appearanceFlow.first().visualConfig
        assertTrue(reloaded.transliterationEnabled)
        assertEquals(TransliterationDisplayMode.BOTH, reloaded.transliterationDisplayMode)
        assertEquals(LyricsTransliterationLanguage.ODIA, reloaded.transliterationLanguage)
        assertEquals(1.05f, reloaded.transliterationFontSizeMultiplier, 0.01f)
        assertEquals(LyricsFontFamilyOption.SERIF, reloaded.transliterationFontFamily)
        assertEquals(10f, reloaded.transliterationLineSpacingDp, 0.01f)
        assertEquals(LyricsTextAlignMode.CENTER, reloaded.transliterationTextAlignment)
        assertTrue(reloaded.useSeparateTransliterationAlignment)

        // Restore OFF default so other tests start clean
        prefs.saveAppearance(initial.copy(visualConfig = initial.visualConfig.copy(transliterationEnabled = false)))
        assertFalse(prefs.appearanceFlow.first().visualConfig.transliterationEnabled)
    }

    @Test
    fun settingsLyricsScreen_togglesEnglishTransliterationModesAndLanguages() {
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
        composeTestRule.onNode(hasScrollToKeyAction()).performScrollToKey("lyrics_language_display_card")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_transliteration_switch").performScrollTo().assertIsOff()
        composeTestRule.onNodeWithText("English Transliteration").performScrollTo().assertIsDisplayed()

        // Enable English Transliteration
        composeTestRule.onNodeWithTag("settings_transliteration_switch").performScrollTo().performClick()
        composeTestRule.mainClock.advanceTimeBy(400)
        composeTestRule.waitForIdle()
        assertTrue(appearance.visualConfig.transliterationEnabled)
        composeTestRule.onNodeWithTag("settings_transliteration_switch").performScrollTo().assertIsOn()
        composeTestRule.onNodeWithTag("settings_translit_preview").performScrollTo().assertIsDisplayed()

        // Scroll vertically to Language row, then horizontally to Odia and click
        composeTestRule.onNodeWithTag("settings_translit_languages_row").performScrollTo()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_translit_lang_odia").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(LyricsTransliterationLanguage.ODIA, appearance.visualConfig.transliterationLanguage)

        // Scroll vertically to Display Mode row, then click Both
        composeTestRule.onNodeWithTag("settings_translit_modes_row").performScrollTo()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_translit_mode_both").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(TransliterationDisplayMode.BOTH, appearance.visualConfig.transliterationDisplayMode)
        composeTestRule.onNodeWithTag("settings_translit_preview").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Mo Mana Tumaku Khoje").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("ମୋ ମନ ତୁମକୁ ଖୋଜେ").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_translit_font_size_slider").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_translit_spacing_slider").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun fullScreenLyrics_supportsTransliterationBothModeSingleLineAndCapitalization() {
        val colors = editorialColorsFor(HomeThemeMode.DYNAMIC_ALBUM_ART, 0xFF1A73E8L, DynamicColorPalette.default())
        val doc = odiaLineSyncedDoc()
        var posMs by mutableLongStateOf(1_500L)
        var appearance by mutableStateOf(
            LyricsAppearanceConfig.DEFAULT.copy(
                reduceMotion = true,
                visualConfig = LyricsVisualConfig.DEFAULT.copy(
                    transliterationEnabled = true,
                    transliterationDisplayMode = TransliterationDisplayMode.BOTH,
                    singleLineAnimatedLyricsEnabled = true,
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
                    song = testSong(id = 802L),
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

        // Single-Line + Both mode renders active original AND transliteration only (unrelated line absent)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("single_line_lyrics_stage").assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_lazy_column").assertDoesNotExist()
        composeTestRule.onNodeWithText("ମୋ ମନ ତୁମକୁ ଖୋଜେ").assertIsDisplayed()
        composeTestRule.onNodeWithText("MO MANA TUMAKU KHOJE").assertIsDisplayed()
        composeTestRule.onNodeWithText("ତୁମେ ମୋ ଜୀବନ").assertDoesNotExist()
        composeTestRule.onNodeWithText("TUME MO JEEBANA").assertDoesNotExist()

        // Switch to ENGLISH_TRANSLITERATION only: hides original script line
        composeTestRule.runOnIdle {
            appearance = appearance.copy(
                visualConfig = appearance.visualConfig.copy(
                    transliterationDisplayMode = TransliterationDisplayMode.ENGLISH_TRANSLITERATION,
                    wordCapitalization = LyricsWordCapitalization.ORIGINAL
                )
            )
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Mo Mana Tumaku Khoje").assertIsDisplayed()
        composeTestRule.onNodeWithText("ମୋ ମନ ତୁମକୁ ଖୋଜେ").assertDoesNotExist()

        // Advance to second line
        composeTestRule.runOnIdle { posMs = 5_500L }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Mo Mana Tumaku Khoje").assertDoesNotExist()
        composeTestRule.onNodeWithText("Tume Mo Jeebana").assertIsDisplayed()

        // Original doc remains untouched
        assertEquals("ମୋ ମନ ତୁମକୁ ଖୋଜେ", doc.lines[0].text)
    }

    @Test
    fun englishOnlyLyrics_inBothModeDoesNotDuplicateLine() {
        val colors = editorialColorsFor(HomeThemeMode.DYNAMIC_ALBUM_ART, 0xFF1A73E8L, DynamicColorPalette.default())
        val doc = englishLineSyncedDoc()
        val appearance = LyricsAppearanceConfig.DEFAULT.copy(
            reduceMotion = true,
            visualConfig = LyricsVisualConfig.DEFAULT.copy(
                transliterationEnabled = true,
                transliterationDisplayMode = TransliterationDisplayMode.BOTH
            )
        )

        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalEditorialColors provides colors,
                LocalDynamicColorPalette provides DynamicColorPalette.default()
            ) {
                FullScreenLyricsContent(
                    song = testSong(id = 803L),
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
        composeTestRule.onNodeWithText("Music feels alive tonight").assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_translit_line_0").assertDoesNotExist()
    }
}
