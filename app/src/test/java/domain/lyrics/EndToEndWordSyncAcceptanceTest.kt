package domain.lyrics

import com.example.data.SonoraDao
import com.example.model.Song
import data.lyrics.CompositeOnlineLyricsProvider
import data.lyrics.LrcRedLyricsClient
import data.lyrics.LyricsPlusOnlineLyricsClient
import data.lyrics.LyricsRepository
import data.lyrics.OnlineLyricsProvider
import data.lyrics.SingAlongSyncClient
import data.lyrics.TrackLyricsEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

/**
 * End-to-end acceptance tests for MAYUR's word-by-word synchronized lyrics fix,
 * backed by **real live-captured fixtures** from:
 * - https://lrc.red/s/USUG11904206.song.json ("Blinding Lights" - The Weeknd)
 * - https://lyricsplus.binimum.org/v2/lyrics/get ("Blinding Lights" - The Weeknd)
 * - Exact 0xaadesh/SingAlongSync `build_karaoke()` karaoke.json schema
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EndToEndWordSyncAcceptanceTest {

    private fun readResource(path: String): String {
        val stream = javaClass.classLoader!!.getResourceAsStream(path)
            ?: error("Missing test fixture resource: $path")
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    private val blindingLightsSong = Song(
        id = 101L,
        title = "Blinding Lights",
        artist = "The Weeknd",
        album = "After Hours",
        albumId = 101L,
        durationMs = 201_570L,
        uri = android.net.Uri.parse("https://example.invalid/blinding-lights"),
        dataPath = "",
        mimeType = "audio/mpeg",
        sizeBytes = 5_000_000L,
        isOnline = true
    )

    private val singAlongSyncKaraokeJson = """
        [
          {
            "line": "La da, la da da!",
            "start": 3.721,
            "end": 7.119,
            "words": [
              {"word": "La", "start": 3.721, "end": 3.983},
              {"word": "da,", "start": 4.020, "end": 4.650},
              {"word": "la", "start": 4.710, "end": 5.012},
              {"word": "da", "start": 5.050, "end": 5.620},
              {"word": "da!", "start": 5.680, "end": 7.119}
            ]
          },
          {
            "line": "Hold on, hold on",
            "start": 8.000,
            "end": 10.500,
            "words": [
              {"word": "Hold", "start": 8.000, "end": 8.400},
              {"word": "on,", "start": 8.400, "end": 8.900},
              {"word": "hold", "start": 9.100, "end": 9.550},
              {"word": "on", "start": 9.550, "end": 10.500}
            ]
          },
          {
            "line": "(Instrumental break)",
            "start": 11.000,
            "end": 14.000,
            "words": []
          }
        ]
    """.trimIndent()

    @Test
    fun realLrcRedTtmlFixture_parsesWordsSyllablesSongPartsAndBackgroundVocals() {
        val rawSongJson = readResource("lyrics/lrc_red_blinding_lights.song.json")
        val candidate = LrcRedLyricsClient.parseSongJsonToCandidate(rawSongJson, fallbackIsrc = "USUG11904206")
        assertNotNull(candidate)
        assertTrue("lrc.red must expose genuine word-level TTML", candidate!!.hasWordLevelLyrics)
        assertNotNull(candidate.ttmlLyrics)

        val parsed = LyricsDocumentParser.parse(candidate.preferredRawText, blindingLightsSong.durationMs)
        assertEquals(LyricsSyncType.WORD_SYNCED, parsed.syncType)
        assertTrue("Must parse 35+ lines including background vocals", parsed.lines.size >= 35)
        assertTrue("Must detect overlapping Bridge background vocals", parsed.hasBackgroundVocals)

        // Check Verse songPart extracted from lrc:songPart
        val firstLine = parsed.lines.first()
        assertEquals("Verse", firstLine.songPart)
        assertEquals("I been tryna call", firstLine.text)
        assertEquals(4, firstLine.words.size)
        assertEquals(27_395L, firstLine.words[0].startTimeMs)
        assertEquals(27_549L, firstLine.words[0].endTimeMs)
        assertEquals("call", firstLine.words[3].text)

        // Check joined syllable word "e" + "nough" has no bogus space between syllables
        val secondLine = parsed.lines[1]
        val eSyl = secondLine.words.first { it.text == "e" }
        val noughSyl = secondLine.words.first { it.text == "nough" }
        assertEquals("", eSyl.trailingWhitespace)
        assertEquals(31_839L, eSyl.startTimeMs)
        assertEquals(32_529L, noughSyl.endTimeMs)

        // Check Bridge overlapping background vocal "(Back to let you know)"
        val bgLine = parsed.lines.firstOrNull { it.isBackgroundVocal && it.text.contains("Back to let you know") }
        assertNotNull("Expected Bridge overlapping background vocal", bgLine)
        val activeAtOverlap = LyricsSyncEngine.findActiveLineIndices(parsed.lines, 141_900L)
        assertTrue(activeAtOverlap.primaryLineIndex >= 0)
        assertTrue(
            "Background vocal must be active simultaneously with primary line",
            activeAtOverlap.activeBackgroundIndices.contains(bgLine!!.index)
        )
    }

    @Test
    fun realLrcRedNestedJsonFallback_parsesSyllablesAndBgObjectWithoutTtml() {
        val rawSongJson = readResource("lyrics/lrc_red_blinding_lights.song.json")
        val root = org.json.JSONObject(rawSongJson)
        root.remove("source") // Force nested JSON path
        val parsed = WordJsonLyricsParser.parse(root.toString(), blindingLightsSong.durationMs)
        assertEquals(LyricsSyncType.WORD_SYNCED, parsed.syncType)
        assertEquals(LyricTimingQuality.SYLLABLE, parsed.timingQuality)
        assertTrue(parsed.lines.any { it.isBackgroundVocal && it.text.contains("Back to let you know") })
        val line1 = parsed.lines.first { it.text.contains("long enough") }
        val eSyl = line1.words.first { it.text == "e" }
        assertEquals("", eSyl.trailingWhitespace)
        assertEquals("e", eSyl.displayText)
    }

    @Test
    fun realLyricsPlusKpoeFixture_parsesWordsSyllablesAndWordBoundaries() {
        val rawKpoe = readResource("lyrics/lyricsplus_blinding_lights.kpoe.json")
        val candidate = LyricsPlusOnlineLyricsClient.parseKpoePayloadToCandidate(
            body = rawKpoe,
            fallbackTitle = blindingLightsSong.title,
            fallbackArtist = blindingLightsSong.artist
        )
        assertNotNull(candidate)
        assertTrue(candidate!!.hasWordLevelLyrics)

        val parsed = LyricsDocumentParser.parse(rawKpoe, blindingLightsSong.durationMs)
        assertEquals(LyricsSyncType.WORD_SYNCED, parsed.syncType)
        assertEquals(LyricTimingQuality.SYLLABLE, parsed.timingQuality)

        val line0 = parsed.lines[0]
        assertEquals("Verse", line0.songPart)
        assertEquals("I been tryna call", line0.text)
        assertEquals(4, line0.words.size)
        assertEquals("I ", line0.words[0].displayText)

        // Verify "e" + "nough" stays joined into one word while individually timed
        val line1 = parsed.lines[1]
        val eIdx = line1.words.indexOfFirst { it.text == "e" }
        assertTrue(eIdx >= 0)
        assertEquals("", line1.words[eIdx].trailingWhitespace)
        assertEquals("nough", line1.words[eIdx + 1].text)

        // Verify KPoe "type: Line" NEVER fabricates word timings
        val lineOnlyKpoe = """
            {"type":"Line","metadata":{"source":"LRCLIB"},"lyrics":[
              {"time":1000,"duration":3000,"text":"Only line timing"}
            ]}
        """.trimIndent()
        val lineOnlyParsed = LyricsDocumentParser.parse(lineOnlyKpoe, 120_000L)
        assertEquals(LyricsSyncType.LINE_SYNCED, lineOnlyParsed.syncType)
        assertFalse(lineOnlyParsed.lines.first().hasWordTiming)
    }

    @Test
    fun singAlongSyncExactKaraokeJson_parsesSecondsToMsPunctuationRepeatedWordsAndEmptyWords() {
        val parsed = LyricsDocumentParser.parse(singAlongSyncKaraokeJson, 60_000L, fileNameHint = "karaoke.json")
        assertEquals(LyricsSyncType.WORD_SYNCED, parsed.syncType)
        assertEquals(3, parsed.lines.size)

        val line0 = parsed.lines[0]
        assertEquals("La da, la da da!", line0.text)
        assertEquals(3_721L, line0.startTimeMs)
        assertEquals(7_119L, line0.endTimeMs)
        assertEquals(5, line0.words.size)
        assertEquals("da,", line0.words[1].text)
        assertEquals("da!", line0.words[4].text)

        // Repeated words "Hold on, hold on" keep distinct timestamps
        val line1 = parsed.lines[1]
        assertEquals(4, line1.words.size)
        assertEquals(8_000L, line1.words[0].startTimeMs)
        assertEquals(9_100L, line1.words[2].startTimeMs)

        // Line with empty words[] gracefully stays line-synced without crashing or fabricating
        val line2 = parsed.lines[2]
        assertTrue(line2.isTimed)
        assertFalse(line2.hasWordTiming)

        // Corrupted JSON rejected safely
        val bad = WordJsonLyricsParser.parse("{bad json [", 60_000L)
        assertEquals(LyricsSyncType.NONE, bad.syncType)
        assertTrue(bad.lines.isEmpty())

        // SingAlongSync /api/songs/{video_id} wrapper parses identically
        val wrappedResult = SingAlongSyncClient.parseKaraokeResponse(
            """{"videoId":"abc123","lines":$singAlongSyncKaraokeJson}""",
            60_000L
        )
        assertTrue(wrappedResult is WordAlignmentResult.Success)
    }

    @Test
    fun compositeProvider_enforcesPriorityAndStaleLineCacheUpgradePreservingOffset() = runTest {
        val realLrcRedJson = readResource("lyrics/lrc_red_blinding_lights.song.json")
        val realLrcRedCandidate = LrcRedLyricsClient.parseSongJsonToCandidate(realLrcRedJson)!!
        val lineOnlyLrcLib = LyricsSearchCandidate(
            id = "lrc-1",
            title = "Blinding Lights",
            artist = "The Weeknd",
            album = "After Hours",
            durationSec = 201,
            syncedLyrics = "[00:27.39]I been tryna call\n[00:30.18]I've been on my own for long enough",
            plainLyrics = null,
            sourceLabel = "LRCLIB"
        )

        val lrcRedProvider = fakeProvider(realLrcRedCandidate)
        val lyricsPlusProvider = fakeProvider(null)
        val lrcLibProvider = fakeProvider(lineOnlyLrcLib)
        val composite = CompositeOnlineLyricsProvider(lrcRedProvider, lyricsPlusProvider, lrcLibProvider)

        // 1. Composite prefers word-synced lrc.red over line-synced LRCLIB
        val picked = composite.fetchExactLyricsWithIsrc("Blinding Lights", "The Weeknd", "After Hours", 201_570L)
        assertNotNull(picked)
        assertTrue(picked!!.hasWordLevelLyrics)
        assertEquals("lrc.red TTML", picked.sourceLabel)

        // 2. When lrc.red fails, composite falls back to LyricsPlus KPoe word-synced
        val realKpoeJson = readResource("lyrics/lyricsplus_blinding_lights.kpoe.json")
        val kpoeCandidate = LyricsPlusOnlineLyricsClient.parseKpoePayloadToCandidate(realKpoeJson)!!
        val compositeKpoe = CompositeOnlineLyricsProvider(
            fakeProvider(null),
            fakeProvider(kpoeCandidate),
            lrcLibProvider
        )
        val pickedKpoe = compositeKpoe.fetchExactLyricsWithIsrc("Blinding Lights", "The Weeknd", "After Hours", 201_570L)
        assertTrue(pickedKpoe!!.hasWordLevelLyrics)
        assertTrue(pickedKpoe.sourceLabel.startsWith("LyricsPlus"))

        // 3. When both word-sync sources fail, composite returns honest line-synced LRCLIB
        val compositeFallback = CompositeOnlineLyricsProvider(
            fakeProvider(null),
            fakeProvider(null),
            lrcLibProvider
        )
        val pickedFallback = compositeFallback.fetchExactLyricsWithIsrc("Blinding Lights", "The Weeknd", "After Hours", 201_570L)
        assertFalse(pickedFallback!!.hasWordLevelLyrics)
        assertTrue(pickedFallback.hasSyncedLyrics)
        assertEquals("LRCLIB", pickedFallback.sourceLabel)

        // 4. Repository upgrades stale cached LINE_SYNCED LRCLIB entry to WORD_SYNCED lrc.red & preserves offset!
        val store = mutableMapOf<String, TrackLyricsEntity>()
        val fakeDao = createInMemoryLyricsDao(store)
        val ctx = RuntimeEnvironment.getApplication()
        val repo = LyricsRepository(ctx, fakeDao, composite)
        val trackKey = repo.trackKeyFor(blindingLightsSong)
        store[trackKey] = TrackLyricsEntity(
            trackKey = trackKey,
            songId = blindingLightsSong.id,
            title = blindingLightsSong.title,
            artist = blindingLightsSong.artist,
            rawLyrics = lineOnlyLrcLib.syncedLyrics!!,
            sourceType = LyricsSourceType.ONLINE_LRCLIB.name,
            sourceLabel = "Online Synced (LRCLIB)",
            syncType = LyricsSyncType.LINE_SYNCED.name,
            timingOffsetMs = -250L,
            hasCustomOffset = true,
            isUserEdited = false
        )

        val upgraded = repo.loadLyricsForSong(blindingLightsSong, allowNetwork = true)
        assertNotNull(upgraded)
        assertEquals(LyricsSyncType.WORD_SYNCED, upgraded!!.syncType)
        assertTrue(upgraded.hasAuthenticWordTiming)
        assertEquals(-250L, store[trackKey]!!.timingOffsetMs)
        assertTrue(store[trackKey]!!.hasCustomOffset)

        // 5. Offline restart keeps upgraded word-synced lyrics persisted in Room
        val repoAfterRestart = LyricsRepository(ctx, fakeDao, fakeProvider(null))
        val restored = repoAfterRestart.loadLyricsForSong(blindingLightsSong, allowNetwork = false)
        assertNotNull(restored)
        assertEquals(LyricsSyncType.WORD_SYNCED, restored!!.syncType)
        assertTrue(restored.hasAuthenticWordTiming)
    }

    @Test
    fun syncEngineAndInterpolator_handlePauseResumeSeekSpeedAndTrackSwitch() {
        val rawSongJson = readResource("lyrics/lrc_red_blinding_lights.song.json")
        val doc = LyricsDocumentParser.parse(rawSongJson, blindingLightsSong.durationMs)
        val line0 = doc.lines[0] // "I been tryna call" (27395..28960)

        // Exact word progression at "tryna" (27740..28077)
        val midTryna = LyricsSyncEngine.findWordHighlightState(line0, 27_908L)
        assertTrue(midTryna.isWordSynced)
        assertEquals(2, midTryna.activeWordIndex)
        assertTrue("Expected partial progress ~0.5, got ${midTryna.activeWordProgress}", midTryna.activeWordProgress in 0.4f..0.6f)

        // Backward seek snaps back to "I"
        val seekBack = LyricsSyncEngine.findWordHighlightState(line0, 27_420L)
        assertEquals(0, seekBack.activeWordIndex)

        // Forward seek jumps directly to "call"
        val seekForward = LyricsSyncEngine.findWordHighlightState(line0, 28_500L)
        assertEquals(3, seekForward.activeWordIndex)

        // Interpolator respects playback speed, freezes on pause, snaps on seek & track switch
        val interp = LyricsPlaybackInterpolator(maxExtrapolationMs = 350L, seekSnapThresholdMs = 280L)
        val t0 = 1_000_000_000L
        interp.onSample("track-1", 27_400L, isPlaying = true, isBuffering = false, playbackSpeed = 1.5f, frameTimeNanos = t0)
        val after100ms = interp.interpolatePositionMs(t0 + 100_000_000L, 201_570L)
        assertEquals(27_550L, after100ms) // 100ms * 1.5x

        // Pause halts advancement immediately
        interp.onSample("track-1", 27_550L, isPlaying = false, isBuffering = false, playbackSpeed = 1.5f, frameTimeNanos = t0 + 100_000_000L)
        assertEquals(27_550L, interp.interpolatePositionMs(t0 + 300_000_000L, 201_570L))

        // Track switch snaps immediately to 0ms
        interp.onSample("track-2", 0L, isPlaying = true, isBuffering = false, playbackSpeed = 1.0f, frameTimeNanos = t0 + 350_000_000L)
        assertEquals(0L, interp.interpolatePositionMs(t0 + 350_000_000L, 180_000L))
    }

    private fun fakeProvider(candidate: LyricsSearchCandidate?): OnlineLyricsProvider =
        object : OnlineLyricsProvider {
            override suspend fun fetchExactLyrics(
                title: String,
                artist: String,
                album: String,
                durationMs: Long
            ): LyricsSearchCandidate? = candidate

            override suspend fun searchLyrics(
                query: String,
                trackName: String?,
                artistName: String?
            ): List<LyricsSearchCandidate> = listOfNotNull(candidate)
        }

    private fun createInMemoryLyricsDao(store: MutableMap<String, TrackLyricsEntity>): SonoraDao {
        return Proxy.newProxyInstance(
            SonoraDao::class.java.classLoader,
            arrayOf(SonoraDao::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getTrackLyrics" -> store[args?.get(0) as String]
                "upsertTrackLyrics" -> {
                    val entity = args?.get(0) as TrackLyricsEntity
                    store[entity.trackKey] = entity
                    Unit
                }
                "updateTrackLyricsOffset" -> {
                    val key = args?.get(0) as String
                    val offset = args[1] as Long
                    val hasCustom = args[2] as Boolean
                    val updatedAt = args[3] as Long
                    store[key]?.let {
                        store[key] = it.copy(timingOffsetMs = offset, hasCustomOffset = hasCustom, updatedAt = updatedAt)
                    }
                    Unit
                }
                "toString" -> "InMemoryLyricsDao"
                "hashCode" -> store.hashCode()
                "equals" -> false
                else -> null
            }
        } as SonoraDao
    }
}
