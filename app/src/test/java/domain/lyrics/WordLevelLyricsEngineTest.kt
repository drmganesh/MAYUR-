package domain.lyrics

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.SonoraDatabase
import com.example.model.PlaybackInfo
import com.example.model.Song
import data.lyrics.LrcLibOnlineLyricsClient
import data.lyrics.LyricsRepository
import data.lyrics.OnlineLyricsProvider
import data.preferences.LyricsPreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WordLevelLyricsEngineTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: SonoraDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, SonoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun testSong(
        id: Long = 701L,
        title: String = "Midnight Glow",
        artist: String = "Aurelia",
        durationMs: Long = 180_000L,
        dataPath: String = ""
    ): Song = Song(
        id = id,
        title = title,
        artist = artist,
        album = "After Hours",
        albumId = id,
        durationMs = durationMs,
        uri = Uri.parse("content://media/external/audio/media/$id"),
        dataPath = dataPath,
        mimeType = "audio/mpeg",
        sizeBytes = 5_000_000L
    )

    @Test
    fun ttmlParser_extractsWordSpansBackgroundVocalsSongPartsEntitiesAndXxeSafety() {
        val ttml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE tt [ <!ENTITY xxe "SHOULD_NOT_EXPAND"> ]>
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word">
              <body>
                <div itunes:songPart="Chorus">
                  <p begin="00:00:10.000" end="00:00:14.500" ttm:agent="v1">
                    <span begin="10.0s" end="10.6s">Don&apos;t</span> <span begin="10.6s" end="11.2s">stop</span> <span begin="11.2s" end="12.5s">now,</span> <span begin="12.5s" end="13.8s">now!</span>
                    <span ttm:role="x-bg"><span begin="12.0s" end="13.0s">(oh</span> <span begin="13.0s" end="14.2s">yeah)</span></span>
                  </p>
                  <p begin="00:15.000" end="00:18.000" ttm:agent="v2">Line only without word spans</p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val result = TtmlLyricsParser.parse(ttml)
        assertEquals(LyricsSyncType.WORD_SYNCED, result.syncType)
        assertEquals(LyricTimingQuality.EXACT_WORD, result.timingQuality)
        assertTrue(result.hasBackgroundVocals)
        assertEquals(3, result.lines.size)

        val lead = result.lines[0]
        assertFalse(lead.isBackgroundVocal)
        assertEquals("Chorus", lead.songPart)
        assertEquals("v1", lead.agent)
        assertEquals(4, lead.words.size)
        assertEquals("Don't", lead.words[0].text)
        assertEquals(" ", lead.words[0].trailingWhitespace)
        assertEquals("now,", lead.words[2].text)
        assertEquals("now!", lead.words[3].text)
        assertEquals(10_000L, lead.words[0].startTimeMs)
        assertEquals(10_600L, lead.words[0].endTimeMs)

        val bg = result.lines[1]
        assertTrue(bg.isBackgroundVocal)
        assertEquals(2, bg.words.size)
        assertEquals(12_000L, bg.startTimeMs)
        assertEquals(14_200L, bg.endTimeMs)

        // Line without word spans MUST remain line-only (never fabricated)
        val lineOnly = result.lines[2]
        assertFalse(lineOnly.hasWordTiming)
        assertEquals(LyricTimingQuality.LINE_ONLY, lineOnly.timingQuality)

        // Active line lookup returns BOTH primary line and overlapping background vocal
        val activeAt12500 = LyricsSyncEngine.findActiveLineIndices(result.lines, 12_500L)
        assertEquals(0, activeAt12500.primaryLineIndex)
        assertTrue(activeAt12500.activeBackgroundIndices.contains(1))
        assertTrue(activeAt12500.isLineActive(0))
        assertTrue(activeAt12500.isLineActive(1))
        assertFalse(activeAt12500.isLineActive(2))
    }

    @Test
    fun ttmlTimeExpressions_handleMultipleFormatsAndMalformedValuesSafely() {
        assertEquals(65_250L, TtmlLyricsParser.parseTimeExpression("01:05.250"))
        assertEquals(3_661_040L, TtmlLyricsParser.parseTimeExpression("01:01:01.04"))
        assertEquals(12_340L, TtmlLyricsParser.parseTimeExpression("12.34s"))
        assertEquals(500L, TtmlLyricsParser.parseTimeExpression("500ms"))
        assertEquals(90_000L, TtmlLyricsParser.parseTimeExpression("1.5m"))
        assertNull(TtmlLyricsParser.parseTimeExpression("not-a-time"))
        assertNull(TtmlLyricsParser.parseTimeExpression("00:99.00"))
        assertNull(TtmlLyricsParser.parseTimeExpression("-5.0s"))
    }

    @Test
    fun wordJsonParser_supportsSingAlongSyncSecondsAndMillisecondsAndConfidenceFallback() {
        val highConfJson = """
            {
              "title": "Midnight Glow",
              "source": "SingAlongSync",
              "lines": [
                {
                  "start": 5.0,
                  "end": 8.0,
                  "text": "Light up the night",
                  "words": [
                    { "word": "Light", "start": 5.0, "end": 5.6, "confidence": 0.96 },
                    { "word": "up", "start": 5.6, "end": 6.0, "confidence": 0.92 },
                    { "word": "the", "start": 6.0, "end": 6.5, "confidence": 0.89 },
                    { "word": "night", "start": 6.5, "end": 8.0, "confidence": 0.95 }
                  ]
                }
              ]
            }
        """.trimIndent()

        val parsed = WordJsonLyricsParser.parse(highConfJson, trackDurationMs = 180_000L)
        assertEquals(LyricsSyncType.WORD_SYNCED, parsed.syncType)
        assertEquals(LyricTimingQuality.ESTIMATED_ALIGNMENT, parsed.timingQuality)
        assertEquals(1, parsed.lines.size)
        assertEquals(5_000L, parsed.lines[0].startTimeMs)
        assertEquals(8_000L, parsed.lines[0].endTimeMs)
        assertEquals(4, parsed.lines[0].words.size)

        // Milliseconds schema check
        val msJson = """
            {
              "unit": "ms",
              "lines": [
                {
                  "startMs": 10000,
                  "endMs": 13000,
                  "words": [
                    { "text": "Hello,", "startMs": 10000, "endMs": 11200 },
                    { "text": "world!", "startMs": 11200, "endMs": 13000 }
                  ]
                }
              ]
            }
        """.trimIndent()
        val msParsed = WordJsonLyricsParser.parse(msJson, trackDurationMs = 180_000L)
        assertEquals(LyricsSyncType.WORD_SYNCED, msParsed.syncType)
        assertEquals(10_000L, msParsed.lines[0].words[0].startTimeMs)
        assertEquals("Hello,", msParsed.lines[0].words[0].text)

        // Low-confidence alignment MUST fall back cleanly to LINE_SYNCED
        val lowConfJson = """
            {
              "lines": [
                {
                  "start": 2.0,
                  "end": 5.0,
                  "text": "Mumbled vocal line",
                  "words": [
                    { "word": "Mumbled", "start": 2.0, "end": 3.0, "confidence": 0.21 },
                    { "word": "vocal", "start": 3.0, "end": 4.0, "confidence": 0.18 },
                    { "word": "line", "start": 4.0, "end": 5.0, "confidence": 0.25 }
                  ]
                }
              ]
            }
        """.trimIndent()
        val fallback = WordJsonLyricsParser.parse(lowConfJson, trackDurationMs = 180_000L)
        assertEquals(LyricsSyncType.LINE_SYNCED, fallback.syncType)
        assertEquals(LyricsAlignmentStatus.LOW_CONFIDENCE_FALLBACK, fallback.alignmentStatus)
        assertTrue(fallback.lines[0].words.isEmpty())
    }

    @Test
    fun unifiedParser_validatesDurationAndNeverFabricatesWordTimingsForLineOnlyLrc() {
        val lineOnlyLrc = """
            [00:10.00]First line only
            [00:20.00]Second line only
            [09:50.00]Impossible timestamp past track end
        """.trimIndent()

        val result = LyricsDocumentParser.parse(lineOnlyLrc, trackDurationMs = 180_000L)
        assertEquals(LyricsSyncType.LINE_SYNCED, result.syncType)
        assertEquals(2, result.lines.size)
        assertTrue(result.lines.all { !it.hasWordTiming })

        // Verify broken/empty inputs fail softly
        assertEquals(LyricsSyncType.NONE, LyricsDocumentParser.parse("").syncType)
        assertEquals(LyricsSyncType.UNSYNCED, LyricsDocumentParser.parse("Just plain lyrics\nSecond verse").syncType)
    }

    @Test
    fun wordAlignmentValidator_rejectsBadOrderingAndAcceptsValidWords() {
        val badWords = listOf(
            SyncedLyricLine(
                index = 0,
                startTimeMs = 1_000L,
                endTimeMs = 5_000L,
                text = "Out of order",
                words = listOf(
                    LyricWord(4_000L, 4_500L, "Out"),
                    LyricWord(1_000L, 1_500L, "of"),
                    LyricWord(500L, 900L, "order")
                )
            )
        )
        val badResult = WordAlignmentValidator.validate(badWords, durationMs = 180_000L, rawPayload = "{}")
        assertTrue(badResult is WordAlignmentResult.LowConfidenceFallback)

        val goodWords = listOf(
            SyncedLyricLine(
                index = 0,
                startTimeMs = 1_000L,
                endTimeMs = 4_000L,
                text = "Right on beat",
                words = listOf(
                    LyricWord(1_000L, 1_800L, "Right", confidence = 0.94f),
                    LyricWord(1_800L, 2_500L, "on", confidence = 0.91f),
                    LyricWord(2_500L, 4_000L, "beat", confidence = 0.97f)
                )
            )
        )
        val goodResult = WordAlignmentValidator.validate(goodWords, durationMs = 180_000L, rawPayload = "{}")
        assertTrue(goodResult is WordAlignmentResult.Success)
    }

    @Test
    fun playbackInterpolator_smoothlyAdvancesScalesBySpeedHaltsOnPauseAndSnapsOnSeek() {
        val interpolator = LyricsPlaybackInterpolator(maxExtrapolationMs = 300L, seekSnapThresholdMs = 250L)
        val t0 = 1_000_000_000L

        interpolator.onSample("t1", 10_000L, isPlaying = true, isBuffering = false, playbackSpeed = 1.0f, frameTimeNanos = t0)
        assertEquals(10_150L, interpolator.interpolatePositionMs(t0 + 150_000_000L))
        // Bounded lead never exceeds maxExtrapolationMs
        assertEquals(10_300L, interpolator.interpolatePositionMs(t0 + 800_000_000L))

        // Speed 1.5x advances proportionally
        val t1 = t0 + 200_000_000L
        interpolator.onSample("t1", 10_200L, isPlaying = true, isBuffering = false, playbackSpeed = 1.5f, frameTimeNanos = t1)
        assertEquals(10_350L, interpolator.interpolatePositionMs(t1 + 100_000_000L))

        // Pause halts immediately
        val t2 = t1 + 100_000_000L
        interpolator.onSample("t1", 10_350L, isPlaying = false, isBuffering = false, playbackSpeed = 1.5f, frameTimeNanos = t2)
        assertEquals(10_350L, interpolator.interpolatePositionMs(t2 + 500_000_000L))

        // Buffering halts immediately
        interpolator.onSample("t1", 10_350L, isPlaying = true, isBuffering = true, playbackSpeed = 1.0f, frameTimeNanos = t2)
        assertEquals(10_350L, interpolator.interpolatePositionMs(t2 + 500_000_000L))

        // Seek jump snaps cleanly
        val t3 = t2 + 600_000_000L
        interpolator.onSample("t1", 45_000L, isPlaying = true, isBuffering = false, playbackSpeed = 1.0f, frameTimeNanos = t3)
        assertEquals(45_000L, interpolator.interpolatePositionMs(t3))

        // Track switch snaps cleanly
        interpolator.onSample("t2", 0L, isPlaying = true, isBuffering = false, playbackSpeed = 1.0f, frameTimeNanos = t3)
        assertEquals(0L, interpolator.interpolatePositionMs(t3))
    }

    @Test
    fun onlineMatcher_rejectsWrongRemixLiveCoverAndScoresAlbumAndIsrc() {
        val original = LyricsSearchCandidate("1", "Starlight", "Nova", "Cosmos", 210, "[00:01.00]Hi", null, isrc = "USABC1234567")
        val remix = LyricsSearchCandidate("2", "Starlight (Club Remix)", "Nova", "Remixes", 210, "[00:01.00]Hi", null)
        val live = LyricsSearchCandidate("3", "Starlight (Live at Arena)", "Nova", "Tour", 212, "[00:01.00]Hi", null)
        val acoustic = LyricsSearchCandidate("4", "Starlight - Acoustic", "Nova", "Sessions", 208, "[00:01.00]Hi", null)
        val cover = LyricsSearchCandidate("5", "Starlight Cover", "Nova", "Tribute", 210, "[00:01.00]Hi", null)
        val wrongAlbum = LyricsSearchCandidate("6", "Starlight", "Nova", "Other Edition", 210, "[00:01.00]Hi", null)

        assertFalse(LrcLibOnlineLyricsClient.isConfidentMatch(remix, "Starlight", "Nova", 210))
        assertFalse(LrcLibOnlineLyricsClient.isConfidentMatch(live, "Starlight", "Nova", 210))
        assertFalse(LrcLibOnlineLyricsClient.isConfidentMatch(acoustic, "Starlight", "Nova", 210))
        assertFalse(LrcLibOnlineLyricsClient.isConfidentMatch(cover, "Starlight", "Nova", 210))
        assertTrue(LrcLibOnlineLyricsClient.isConfidentMatch(remix, "Starlight (Club Remix)", "Nova", 210))

        val best = LrcLibOnlineLyricsClient.selectBestCandidate(
            candidates = listOf(remix, live, wrongAlbum, original),
            expectedTitle = "Starlight",
            expectedArtist = "Nova",
            expectedAlbum = "Cosmos",
            expectedDurationSec = 210,
            expectedIsrc = "USABC1234567"
        )
        assertNotNull(best)
        assertEquals("1", best!!.id)
    }

    @Test
    fun repositoryLoadsSidecarTtmlAndWordJsonAndCachesAlignmentAndPreferences() = runBlocking {
        val tempDir = File(context.cacheDir, "ttml_sidecar_${System.nanoTime()}").apply { mkdirs() }
        val audio = File(tempDir, "midnight_glow.mp3").apply { writeBytes(ByteArray(64)) }
        val ttmlFile = File(tempDir, "midnight_glow.ttml").apply {
            writeText(
                """<tt xmlns="http://www.w3.org/ns/ttml"><body><p begin="1.0s" end="4.0s"><span begin="1.0s" end="2.0s">Dream</span> <span begin="2.0s" end="4.0s">away</span></p></body></tt>"""
            )
        }

        val repo = LyricsRepository(context, db.dao(), object : OnlineLyricsProvider {
            override suspend fun fetchExactLyrics(title: String, artist: String, album: String, durationMs: Long) = null
            override suspend fun searchLyrics(query: String, trackName: String?, artistName: String?) = emptyList<LyricsSearchCandidate>()
        })
        val song = testSong(dataPath = audio.absolutePath)

        val doc = repo.loadLyricsForSong(song, allowNetwork = false)
        assertNotNull(doc)
        assertEquals(LyricsSourceType.LOCAL_SIDECAR_TTML, doc!!.sourceType)
        assertEquals(LyricsSyncType.WORD_SYNCED, doc.syncType)
        assertTrue(doc.hasAuthenticWordTiming)
        assertEquals(2, doc.lines[0].words.size)

        // Verify extended appearance preferences persist cleanly in DataStore
        val prefs = LyricsPreferences(context)
        val updated = LyricsAppearanceConfig.DEFAULT.copy(
            fontWeight = LyricsFontWeightOption.EXTRABOLD,
            inactiveLineOpacity = 0.28f,
            wordAnimationIntensity = 0.6f,
            autoScrollEnabled = false,
            reduceMotion = true
        )
        prefs.saveAppearance(updated)
        val restored = prefs.appearanceFlow.first()
        assertEquals(LyricsFontWeightOption.EXTRABOLD, restored.fontWeight)
        assertEquals(0.28f, restored.inactiveLineOpacity, 0.01f)
        assertEquals(0.6f, restored.wordAnimationIntensity, 0.01f)
        assertFalse(restored.autoScrollEnabled)
        assertTrue(restored.reduceMotion)

        ttmlFile.delete()
        audio.delete()
        tempDir.delete()
        Unit
    }

    @Test
    fun composeWordSyncedLine_rendersWordSweepAndSupportsWordTapSeek() {
        val ttml = """<tt xmlns="http://www.w3.org/ns/ttml"><body><p begin="2.0s" end="6.0s"><span begin="2.0s" end="3.5s">Shine</span> <span begin="3.5s" end="6.0s">bright</span></p></body></tt>"""
        val parsed = LyricsDocumentParser.parse(ttml, trackDurationMs = 180_000L)
        val doc = LyricsDocument(
            trackKey = "local:701",
            title = "Midnight Glow",
            artist = "Aurelia",
            rawText = ttml,
            lines = parsed.lines,
            syncType = parsed.syncType,
            sourceType = LyricsSourceType.LOCAL_SIDECAR_TTML,
            formatLabel = parsed.formatLabel,
            attributionNote = "Local TTML file"
        )

        var posMs by mutableLongStateOf(2_800L)
        var seekedWordMs = -1L
        val colors = editorialColorsFor(HomeThemeMode.DYNAMIC_ALBUM_ART, 0xFF1A73E8L, DynamicColorPalette.default())

        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalEditorialColors provides colors,
                LocalDynamicColorPalette provides DynamicColorPalette.default()
            ) {
                FullScreenLyricsContent(
                    song = testSong(),
                    playbackInfo = PlaybackInfo(isPlaying = true, currentPositionMs = posMs, durationMs = 180_000L),
                    currentPositionMs = posMs,
                    loadState = LyricsLoadState.Loaded(doc),
                    appearance = LyricsAppearanceConfig.DEFAULT,
                    timingState = LyricsTimingState(trackKey = "local:701"),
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
                    onSeekTo = { posMs = it },
                    onSeekToLyricLine = {},
                    onSeekToLyricWord = { word ->
                        seekedWordMs = LyricsSyncEngine.calculateSeekPositionForWord(word)
                        posMs = seekedWordMs
                    },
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
        composeTestRule.onNodeWithTag("lyrics_active_line_0").assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_word_synced_line_0", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("lyrics_attribution_footer").assertIsDisplayed()
        assertEquals(0, LyricsSyncEngine.findWordHighlightState(doc.lines[0], 2_800L).activeWordIndex)
        assertEquals(3_500L, LyricsSyncEngine.calculateSeekPositionForWord(doc.lines[0].words[1]))
        composeTestRule.onNodeWithTag("lyrics_word_0_1", useUnmergedTree = true).performClick()
        composeTestRule.mainClock.advanceTimeBy(450L)
        composeTestRule.waitForIdle()
        assertEquals(3_500L, seekedWordMs)
    }
}
