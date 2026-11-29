package com.example.playlistimport

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import com.example.data.SonoraDatabase
import data.library.OnlineLibraryRepository
import data.online.NetworkConnectivityMonitor
import data.online.OnlineMusicRepository
import data.online.OnlineTrackMapper
import data.playlistimport.ExportedPlaylistFileParser
import data.playlistimport.ExtractedYouTubePlaylistPage
import data.playlistimport.ExtractedYouTubeTrackItem
import data.playlistimport.PlaylistImportRepository
import data.playlistimport.PlaylistTrackSearchGateway
import data.playlistimport.SpotifyHttpClient
import data.playlistimport.SpotifyOAuthToken
import data.playlistimport.SpotifyPlaylistImporter
import data.playlistimport.SpotifyTokenVault
import data.playlistimport.YouTubePlaylistDataSource
import data.playlistimport.YouTubePlaylistImporter
import domain.online.OnlineErrorKind
import domain.online.OnlineItemKind
import domain.online.OnlineMusicProvider
import domain.online.OnlineResult
import domain.online.OnlineTrack
import domain.playlistimport.DuplicatePlaylistResolution
import domain.playlistimport.PlaylistImportError
import domain.playlistimport.PlaylistImportJobStatus
import domain.playlistimport.PlaylistImportProvider
import domain.playlistimport.PlaylistImportResult
import domain.playlistimport.PlaylistImportUrlParser
import domain.playlistimport.PlaylistTrackMatcher
import domain.playlistimport.TrackMatchCandidate
import domain.playlistimport.TrackMatchStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36])
class PlaylistImportTest {

    private lateinit var context: Context
    private lateinit var database: SonoraDatabase
    private lateinit var tokenVault: SpotifyTokenVault

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, SonoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tokenVault = SpotifyTokenVault(context)
        tokenVault.clearToken()
    }

    @After
    fun tearDown() {
        tokenVault.clearToken()
        database.close()
    }

    // -------------------------------------------------------------------------
    // 1. URL Parsing, Provider Detection & Share-Link Extraction
    // -------------------------------------------------------------------------

    @Test
    fun urlParser_recognizesSpotifyYouTubeMusicAndYouTubeFormats() {
        val spotifyStandard = PlaylistImportUrlParser.parse(
            "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=abc123"
        )
        assertTrue(spotifyStandard is PlaylistImportResult.Success)
        val spData = (spotifyStandard as PlaylistImportResult.Success).data
        assertEquals(PlaylistImportProvider.SPOTIFY, spData.provider)
        assertEquals("37i9dQZF1DXcBWIGoYBM5M", spData.playlistId)

        val spotifyIntl = PlaylistImportUrlParser.parse(
            "https://open.spotify.com/intl-en/playlist/4aB5cD6eF7gH8iJ9kL0mN1"
        )
        assertTrue(spotifyIntl is PlaylistImportResult.Success)
        assertEquals("4aB5cD6eF7gH8iJ9kL0mN1", (spotifyIntl as PlaylistImportResult.Success).data.playlistId)

        val spotifyUri = PlaylistImportUrlParser.parse("spotify:playlist:37i9dQZF1DX0XUsuxWHRQd")
        assertTrue(spotifyUri is PlaylistImportResult.Success)
        assertEquals(PlaylistImportProvider.SPOTIFY, (spotifyUri as PlaylistImportResult.Success).data.provider)

        val ytMusic = PlaylistImportUrlParser.parse(
            "https://music.youtube.com/playlist?list=PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI"
        )
        assertTrue(ytMusic is PlaylistImportResult.Success)
        assertEquals(PlaylistImportProvider.YOUTUBE_MUSIC, (ytMusic as PlaylistImportResult.Success).data.provider)
        assertEquals("PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI", (ytMusic as PlaylistImportResult.Success).data.playlistId)

        val youtubeWatch = PlaylistImportUrlParser.parse(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PL1234567890abcdef"
        )
        assertTrue(youtubeWatch is PlaylistImportResult.Success)
        assertEquals(PlaylistImportProvider.YOUTUBE, (youtubeWatch as PlaylistImportResult.Success).data.provider)
        assertEquals("PL1234567890abcdef", (youtubeWatch as PlaylistImportResult.Success).data.playlistId)

        val youtuBeShort = PlaylistImportUrlParser.parse(
            "https://youtu.be/dQw4w9WgXcQ?list=OLAK5uy_nTestAlbumPlaylist123"
        )
        assertTrue(youtuBeShort is PlaylistImportResult.Success)
        assertEquals(PlaylistImportProvider.YOUTUBE, (youtuBeShort as PlaylistImportResult.Success).data.provider)
    }

    @Test
    fun urlParser_extractsEmbeddedShareLinkAndRejectsMaliciousOrUnsupportedUrls() {
        val shared = "Check out my chill mix! https://music.youtube.com/playlist?list=PLChillMix9876543210 enjoy"
        val extracted = PlaylistImportUrlParser.extractCandidateUrlFromSharedText(shared)
        assertEquals("https://music.youtube.com/playlist?list=PLChillMix9876543210", extracted)

        val spoofed = PlaylistImportUrlParser.parse("https://evil-spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M")
        assertTrue(spoofed is PlaylistImportResult.Failure)

        val nonHttps = PlaylistImportUrlParser.parse("javascript:alert(1)")
        assertTrue(nonHttps is PlaylistImportResult.Failure)

        val missingListParam = PlaylistImportUrlParser.parse("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        assertTrue(missingListParam is PlaylistImportResult.Failure)
    }

    // -------------------------------------------------------------------------
    // 2. Spotify Official Web API Importer (Pagination, Auth, 401/403/429, Missing Creds)
    // -------------------------------------------------------------------------

    @Test
    fun spotifyImporter_fetchesMultiPagePublicPlaylistAndPreservesOrder() = runTest {
        val fakeClient = object : SpotifyHttpClient {
            override suspend fun get(url: String, headers: Map<String, String>): SpotifyHttpClient.HttpResponseData {
                assertEquals("Bearer app_token_123", headers["Authorization"])
                return when {
                    url.contains("offset=100") -> {
                        val items = JSONArray()
                        for (i in 100 until 135) {
                            items.put(spotifyTrackJson("sp_$i", "Track $i", "Artist $i", "Album $i", 200_000L + i * 1000L))
                        }
                        // Add a deleted/null track item to verify graceful handling
                        items.put(JSONObject().put("is_local", false).put("track", JSONObject.NULL))
                        val page2 = JSONObject()
                            .put("items", items)
                            .put("next", JSONObject.NULL)
                        SpotifyHttpClient.HttpResponseData(200, page2.toString())
                    }
                    else -> {
                        val items = JSONArray()
                        for (i in 0 until 100) {
                            items.put(spotifyTrackJson("sp_$i", "Track $i", "Artist $i", "Album $i", 180_000L + i * 500L))
                        }
                        val tracks = JSONObject()
                            .put("total", 136)
                            .put("next", "https://api.spotify.com/v1/playlists/37i9dQZF1DXcBWIGoYBM5M/tracks?offset=100&limit=100")
                            .put("items", items)
                        val root = JSONObject()
                            .put("id", "37i9dQZF1DXcBWIGoYBM5M")
                            .put("name", "Today's Top Hits")
                            .put("owner", JSONObject().put("display_name", "Spotify"))
                            .put("images", JSONArray().put(JSONObject().put("url", "https://i.scdn.co/image/cover.jpg")))
                            .put("tracks", tracks)
                        SpotifyHttpClient.HttpResponseData(200, root.toString())
                    }
                }
            }

            override suspend fun postForm(
                url: String,
                formParams: Map<String, String>,
                headers: Map<String, String>
            ): SpotifyHttpClient.HttpResponseData {
                val tokenBody = JSONObject()
                    .put("access_token", "app_token_123")
                    .put("expires_in", 3600)
                return SpotifyHttpClient.HttpResponseData(200, tokenBody.toString())
            }
        }

        val importer = SpotifyPlaylistImporter(
            tokenVault = tokenVault,
            clientIdProvider = { "valid_client_id" },
            clientSecretProvider = { "valid_client_secret" },
            httpClient = fakeClient
        )

        val parsed = (PlaylistImportUrlParser.parse("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M") as PlaylistImportResult.Success).data
        val pageCounts = mutableListOf<Int>()
        val result = importer.fetchPlaylistPreview(parsed) { loaded, _ -> pageCounts.add(loaded) }

        assertTrue(result is PlaylistImportResult.Success)
        val preview = (result as PlaylistImportResult.Success).data
        assertEquals("Today's Top Hits", preview.title)
        assertEquals("Spotify", preview.creatorName)
        assertEquals("https://i.scdn.co/image/cover.jpg", preview.artworkUrl)
        assertEquals(136, preview.tracks.size)
        assertEquals(1, preview.unavailableCount)
        assertEquals("Track 0", preview.tracks.first().title)
        assertEquals("Track 134", preview.tracks[134].title)
        assertFalse(preview.tracks[135].isAvailable)
        assertEquals(listOf(100, 136), pageCounts)
    }

    @Test
    fun spotifyImporter_handlesMissingCredentialsPlaceholder403And401Refresh() = runTest {
        // 1. Placeholder credentials return SpotifyCredentialsUnavailable (no scraping)
        val unconfigured = SpotifyPlaylistImporter(
            tokenVault = tokenVault,
            clientIdProvider = { "YOUR_SPOTIFY_CLIENT_ID" },
            clientSecretProvider = { "YOUR_SPOTIFY_CLIENT_SECRET" }
        )
        assertFalse(unconfigured.hasClientIdConfigured())
        val parsed = (PlaylistImportUrlParser.parse("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M") as PlaylistImportResult.Success).data
        val missingRes = unconfigured.fetchPlaylistPreview(parsed)
        assertTrue(missingRes is PlaylistImportResult.Failure)
        assertTrue((missingRes as PlaylistImportResult.Failure).error is PlaylistImportError.SpotifyCredentialsUnavailable)

        // 2. Private 403 returns SpotifyAuthRequired
        val forbiddenClient = object : SpotifyHttpClient {
            override suspend fun get(url: String, headers: Map<String, String>) =
                SpotifyHttpClient.HttpResponseData(403, """{"error":{"status":403}}""")

            override suspend fun postForm(url: String, formParams: Map<String, String>, headers: Map<String, String>) =
                SpotifyHttpClient.HttpResponseData(200, """{"access_token":"tok","expires_in":3600}""")
        }
        val forbiddenImporter = SpotifyPlaylistImporter(
            tokenVault = tokenVault,
            clientIdProvider = { "cid" },
            clientSecretProvider = { "csec" },
            httpClient = forbiddenClient
        )
        val forbiddenRes = forbiddenImporter.fetchPlaylistPreview(parsed)
        assertTrue(forbiddenRes is PlaylistImportResult.Failure)
        assertTrue((forbiddenRes as PlaylistImportResult.Failure).error is PlaylistImportError.SpotifyAuthRequired)

        // 3. 401 triggers refresh & retry automatically
        var getAttempts = 0
        val refreshClient = object : SpotifyHttpClient {
            override suspend fun get(url: String, headers: Map<String, String>): SpotifyHttpClient.HttpResponseData {
                getAttempts++
                return if (getAttempts == 1) {
                    SpotifyHttpClient.HttpResponseData(401, """{"error":"expired"}""")
                } else {
                    val tracks = JSONObject()
                        .put("total", 1)
                        .put("items", JSONArray().put(spotifyTrackJson("sp_1", "Blinding Lights", "The Weeknd", "After Hours", 200_000L)))
                    val root = JSONObject()
                        .put("id", "37i9dQZF1DXcBWIGoYBM5M")
                        .put("name", "Recovered Playlist")
                        .put("owner", JSONObject().put("display_name", "User"))
                        .put("tracks", tracks)
                    SpotifyHttpClient.HttpResponseData(200, root.toString())
                }
            }

            override suspend fun postForm(url: String, formParams: Map<String, String>, headers: Map<String, String>) =
                SpotifyHttpClient.HttpResponseData(200, """{"access_token":"fresh_tok_$getAttempts","expires_in":3600}""")
        }
        val retryImporter = SpotifyPlaylistImporter(
            tokenVault = tokenVault,
            clientIdProvider = { "cid" },
            clientSecretProvider = { "csec" },
            httpClient = refreshClient
        )
        val retryRes = retryImporter.fetchPlaylistPreview(parsed)
        assertTrue(retryRes is PlaylistImportResult.Success)
        assertEquals(2, getAttempts)
        assertEquals("Recovered Playlist", (retryRes as PlaylistImportResult.Success).data.title)
    }

    @Test
    fun spotifyImporter_handlesRateLimit429Gracefully() = runTest {
        val rateLimitedClient = object : SpotifyHttpClient {
            override suspend fun get(url: String, headers: Map<String, String>) =
                SpotifyHttpClient.HttpResponseData(429, "", retryAfterSeconds = 12)

            override suspend fun postForm(url: String, formParams: Map<String, String>, headers: Map<String, String>) =
                SpotifyHttpClient.HttpResponseData(200, """{"access_token":"tok","expires_in":3600}""")
        }
        val importer = SpotifyPlaylistImporter(
            tokenVault = tokenVault,
            clientIdProvider = { "cid" },
            clientSecretProvider = { "csec" },
            httpClient = rateLimitedClient
        )
        val parsed = (PlaylistImportUrlParser.parse("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M") as PlaylistImportResult.Success).data
        val res = importer.fetchPlaylistPreview(parsed)
        assertTrue(res is PlaylistImportResult.Failure)
        val err = (res as PlaylistImportResult.Failure).error
        assertTrue(err is PlaylistImportError.RateLimited)
        assertEquals(12, (err as PlaylistImportError.RateLimited).retryAfterSeconds)
    }

    // -------------------------------------------------------------------------
    // 3. Exported File Fallback (CSV / JSON / M3U8)
    // -------------------------------------------------------------------------

    @Test
    fun exportedFileParser_parsesCsvJsonAndM3uPreservingOrderAndQuotedFields() {
        val csv = "\uFEFFTrack Name,Artist Name(s),Album Name,Track Duration (ms)\n" +
            "\"Hello, World\",\"Daft Punk, Pharrell\",Random Access Memories,248000\n" +
            "Midnight City,M83,Hurry Up We're Dreaming,243000\n"
        val csvRes = ExportedPlaylistFileParser.parse(csv, "road_trip_mix.csv")
        assertTrue(csvRes is PlaylistImportResult.Success)
        val csvPreview = (csvRes as PlaylistImportResult.Success).data
        assertEquals(PlaylistImportProvider.EXPORTED_FILE, csvPreview.provider)
        assertEquals("road trip mix", csvPreview.title)
        assertEquals(2, csvPreview.tracks.size)
        assertEquals("Hello, World", csvPreview.tracks[0].title)
        assertEquals("Daft Punk, Pharrell", csvPreview.tracks[0].artist)
        assertEquals(248_000L, csvPreview.tracks[0].durationMs)

        val json = """
            {
              "name": "Late Night Synth",
              "creator": "MAYUR Listener",
              "tracks": [
                {"title": "Nightcall", "artist": "Kavinsky", "album": "OutRun", "durationMs": 258000},
                {"title": "Resonance", "artist": "Home", "durationMs": 212000}
              ]
            }
        """.trimIndent()
        val jsonRes = ExportedPlaylistFileParser.parse(json, "synth.json")
        assertTrue(jsonRes is PlaylistImportResult.Success)
        val jsonPreview = (jsonRes as PlaylistImportResult.Success).data
        assertEquals("Late Night Synth", jsonPreview.title)
        assertEquals(2, jsonPreview.tracks.size)
        assertEquals("Kavinsky", jsonPreview.tracks[0].artist)

        val m3u = """
            #EXTM3U
            #PLAYLIST:Morning Acoustic
            #EXTINF:215,Coldplay - Yellow
            /music/yellow.mp3
            #EXTINF:198,Adele - Easy On Me
            /music/easy.mp3
        """.trimIndent()
        val m3uRes = ExportedPlaylistFileParser.parse(m3u, "morning.m3u8")
        assertTrue(m3uRes is PlaylistImportResult.Success)
        val m3uPreview = (m3uRes as PlaylistImportResult.Success).data
        assertEquals("Morning Acoustic", m3uPreview.title)
        assertEquals(2, m3uPreview.tracks.size)
        assertEquals("Yellow", m3uPreview.tracks[0].title)
        assertEquals("Coldplay", m3uPreview.tracks[0].artist)
        assertEquals(215_000L, m3uPreview.tracks[0].durationMs)
    }

    // -------------------------------------------------------------------------
    // 4. YouTube & YouTube Music NewPipe Importer (Continuation Paging & Errors)
    // -------------------------------------------------------------------------

    @Test
    fun youtubeImporter_loadsLargePlaylistAcrossContinuationPagesAndHandlesUnavailableItems() = runTest {
        val fakeDataSource = object : YouTubePlaylistDataSource {
            override suspend fun fetchInitialPage(canonicalUrl: String): ExtractedYouTubePlaylistPage {
                val page1 = (0 until 100).map { i ->
                    ExtractedYouTubeTrackItem(
                        url = "https://www.youtube.com/watch?v=vid_$i",
                        title = "YT Song $i",
                        uploaderName = "Artist $i - Topic",
                        durationSeconds = 190L + i,
                        artworkUrl = "https://i.ytimg.com/vi/vid_$i/hqdefault.jpg"
                    )
                }
                return ExtractedYouTubePlaylistPage(
                    title = "Mega Mix 250",
                    creatorName = "Music Channel",
                    artworkUrl = "https://i.ytimg.com/cover.jpg",
                    reportedTrackCount = 252,
                    items = page1,
                    nextPageToken = "page_2"
                )
            }

            override suspend fun fetchContinuationPage(
                canonicalUrl: String,
                nextPageToken: Any
            ): ExtractedYouTubePlaylistPage {
                return when (nextPageToken) {
                    "page_2" -> {
                        val items = mutableListOf<ExtractedYouTubeTrackItem>()
                        // Repeat boundary item to test deduplication
                        items.add(
                            ExtractedYouTubeTrackItem(
                                url = "https://www.youtube.com/watch?v=vid_99",
                                title = "YT Song 99",
                                uploaderName = "Artist 99 - Topic",
                                durationSeconds = 289L,
                                artworkUrl = null
                            )
                        )
                        for (i in 100 until 200) {
                            items.add(
                                ExtractedYouTubeTrackItem(
                                    url = "https://www.youtube.com/watch?v=vid_$i",
                                    title = "YT Song $i",
                                    uploaderName = "Artist $i",
                                    durationSeconds = 200L,
                                    artworkUrl = null
                                )
                            )
                        }
                        ExtractedYouTubePlaylistPage(items = items, nextPageToken = "page_3")
                    }
                    "page_3" -> {
                        val items = (200 until 250).map { i ->
                            ExtractedYouTubeTrackItem(
                                url = "https://www.youtube.com/watch?v=vid_$i",
                                title = "YT Song $i",
                                uploaderName = "Artist $i",
                                durationSeconds = 210L,
                                artworkUrl = null
                            )
                        } + listOf(
                            ExtractedYouTubeTrackItem(
                                url = null,
                                title = "[Deleted video]",
                                uploaderName = null,
                                durationSeconds = 0L,
                                artworkUrl = null,
                                isUnavailable = true,
                                unavailableReason = "Video is deleted or private."
                            ),
                            ExtractedYouTubeTrackItem(
                                url = "https://www.youtube.com/watch?v=live_1",
                                title = "24/7 Lofi Radio",
                                uploaderName = "Lofi",
                                durationSeconds = 0L,
                                artworkUrl = null,
                                isLive = true,
                                isUnavailable = true,
                                unavailableReason = "Live stream cannot be imported."
                            )
                        )
                        ExtractedYouTubePlaylistPage(items = items, nextPageToken = null)
                    }
                    else -> ExtractedYouTubePlaylistPage()
                }
            }
        }

        val importer = YouTubePlaylistImporter(dataSource = fakeDataSource, serviceIdProvider = { 0 })
        val parsed = (PlaylistImportUrlParser.parse("https://music.youtube.com/playlist?list=PLMegaMix250") as PlaylistImportResult.Success).data
        val res = importer.fetchPlaylistPreview(parsed)

        assertTrue(res is PlaylistImportResult.Success)
        val preview = (res as PlaylistImportResult.Success).data
        assertEquals(PlaylistImportProvider.YOUTUBE_MUSIC, preview.provider)
        assertEquals(252, preview.tracks.size)
        assertEquals(2, preview.unavailableCount)
        // Verifies "- Topic" suffix cleanup and order preservation
        assertEquals("Artist 0", preview.tracks[0].artist)
        assertEquals("YT Song 0", preview.tracks[0].title)
        assertEquals("YT Song 249", preview.tracks[249].title)
        assertFalse(preview.tracks[250].isAvailable)
        assertFalse(preview.tracks[251].isAvailable)
    }

    @Test
    fun youtubeImporter_handlesPrivatePlaylistAndContinuationNetworkFailure() = runTest {
        val privateSource = object : YouTubePlaylistDataSource {
            override suspend fun fetchInitialPage(canonicalUrl: String): ExtractedYouTubePlaylistPage {
                throw PrivateContentException("This playlist is private")
            }

            override suspend fun fetchContinuationPage(canonicalUrl: String, nextPageToken: Any) =
                ExtractedYouTubePlaylistPage()
        }
        val privateImporter = YouTubePlaylistImporter(privateSource, serviceIdProvider = { 0 })
        val parsed = (PlaylistImportUrlParser.parse("https://www.youtube.com/playlist?list=PLPrivateList12345") as PlaylistImportResult.Success).data
        val privRes = privateImporter.fetchPlaylistPreview(parsed)
        assertTrue(privRes is PlaylistImportResult.Failure)
        assertTrue((privRes as PlaylistImportResult.Failure).error is PlaylistImportError.PlaylistPrivateOrUnavailable)

        val partialNetworkSource = object : YouTubePlaylistDataSource {
            override suspend fun fetchInitialPage(canonicalUrl: String): ExtractedYouTubePlaylistPage {
                return ExtractedYouTubePlaylistPage(
                    title = "Partial Playlist",
                    creatorName = "Creator",
                    reportedTrackCount = 20,
                    items = listOf(
                        ExtractedYouTubeTrackItem(
                            url = "https://www.youtube.com/watch?v=abc1",
                            title = "First Track",
                            uploaderName = "Artist A",
                            durationSeconds = 200L,
                            artworkUrl = null
                        )
                    ),
                    nextPageToken = "broken_page"
                )
            }

            override suspend fun fetchContinuationPage(canonicalUrl: String, nextPageToken: Any): ExtractedYouTubePlaylistPage {
                throw IOException("Connection reset")
            }
        }
        val partialRes = YouTubePlaylistImporter(partialNetworkSource, serviceIdProvider = { 0 })
            .fetchPlaylistPreview(parsed)
        assertTrue(partialRes is PlaylistImportResult.Success)
        val preview = (partialRes as PlaylistImportResult.Success).data
        assertTrue(preview.isPartial)
        assertNotNull(preview.warningMessage)
        assertEquals(1, preview.tracks.size)
    }

    // -------------------------------------------------------------------------
    // 5. Track Matching Confidence & No-Silent-Replacement Safety
    // -------------------------------------------------------------------------

    @Test
    fun trackMatcher_distinguishesExactUncertainAndRefusesLowConfidenceMismatches() {
        val exactCandidate = fakeOnlineTrack(
            url = "https://music.youtube.com/watch?v=exact1",
            title = "Blinding Lights",
            artist = "The Weeknd",
            durationMs = 200_000L
        )
        val exactEval = PlaylistTrackMatcher.evaluateCandidates(
            originalTitle = "Blinding Lights",
            originalArtist = "The Weeknd",
            originalDurationMs = 201_000L,
            searchResults = listOf(exactCandidate)
        )
        assertEquals(TrackMatchStatus.MATCHED_EXACT, exactEval.status)
        assertNotNull(exactEval.primaryMatch)

        // Low-confidence / wrong song / karaoke mismatch must NOT silently match
        val karaokeWrong = fakeOnlineTrack(
            url = "https://www.youtube.com/watch?v=karaoke1",
            title = "Blinding Lights (Karaoke Instrumental Cover)",
            artist = "SingKing Karaoke",
            durationMs = 240_000L
        )
        val completelyWrong = fakeOnlineTrack(
            url = "https://www.youtube.com/watch?v=wrong1",
            title = "Random Podcast Episode 42",
            artist = "Talk Radio",
            durationMs = 3_600_000L
        )
        val rejectedEval = PlaylistTrackMatcher.evaluateCandidates(
            originalTitle = "Blinding Lights",
            originalArtist = "The Weeknd",
            originalDurationMs = 200_000L,
            searchResults = listOf(karaokeWrong, completelyWrong)
        )
        assertEquals(TrackMatchStatus.UNAVAILABLE, rejectedEval.status)
        assertNull(rejectedEval.primaryMatch)
    }

    // -------------------------------------------------------------------------
    // 6. Room Migration 13 -> 14, Persistence, Duplicate Prevention, Retry & Native Actions
    // -------------------------------------------------------------------------

    @Test
    fun roomMigration13To14_createsImportTablesAndIndicesCleanly() {
        val dbName = "migration_13_14_test.db"
        context.deleteDatabase(dbName)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(13) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        // Minimal v13 baseline
                        db.execSQL("CREATE TABLE IF NOT EXISTS online_playlists (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, description TEXT NOT NULL, artworkUrl TEXT, providerKey TEXT NOT NULL, providerName TEXT NOT NULL, externalUrl TEXT, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        val writable = helper.writableDatabase
        SonoraDatabase.MIGRATION_13_14.migrate(writable)

        // Verify both tables accept inserts and enforce foreign key / schema columns
        writable.execSQL(
            """
            INSERT INTO imported_playlist_jobs
            (jobId, provider, sourceUrl, providerPlaylistId, title, creatorName, totalTracks, selectedTracks, processedTracks, matchedTracks, uncertainTracks, unavailableTracks, failedTracks, status, createdAt, updatedAt)
            VALUES ('job_1', 'spotify', 'https://open.spotify.com/playlist/abc', 'abc', 'Test Mix', 'Owner', 1, 1, 0, 0, 0, 0, 0, 'PENDING', 1000, 1000)
            """.trimIndent()
        )
        writable.execSQL(
            """
            INSERT INTO imported_playlist_tracks
            (jobId, trackOrder, sourceTrackId, originalTitle, originalArtist, originalAlbum, originalDurationMs, isSelected, matchStatus, matchConfidence, matchedServiceId, matchedDurationMs, alternateCandidatesJson, updatedAt)
            VALUES ('job_1', 0, 'trk_1', 'Song A', 'Artist A', 'Album A', 200000, 1, 'PENDING', 0.0, 0, 0, '[]', 1000)
            """.trimIndent()
        )
        writable.query("SELECT COUNT(*) FROM imported_playlist_tracks WHERE jobId = 'job_1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1, cursor.getInt(0))
        }
        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun endToEndImport_persistsProgressPreventsDuplicatesRetriesFailedAndSupportsNativeActions() = runTest {
        var failSecondTrack = true
        val fakeSearchGateway = PlaylistTrackSearchGateway { query ->
            when {
                query.contains("Track Two", ignoreCase = true) && failSecondTrack -> {
                    OnlineResult.Error(OnlineErrorKind.TIMEOUT, "Temporary timeout", isRetryable = true)
                }
                query.contains("Track One", ignoreCase = true) -> {
                    OnlineResult.Success(
                        listOf(
                            fakeOnlineTrack(
                                url = "https://music.youtube.com/watch?v=match_1",
                                title = "Track One",
                                artist = "Artist One",
                                durationMs = 195_000L
                            )
                        )
                    )
                }
                query.contains("Track Two", ignoreCase = true) -> {
                    OnlineResult.Success(
                        listOf(
                            fakeOnlineTrack(
                                url = "https://music.youtube.com/watch?v=match_2",
                                title = "Track Two",
                                artist = "Artist Two",
                                durationMs = 210_000L
                            )
                        )
                    )
                }
                else -> OnlineResult.Success(emptyList())
            }
        }

        val repo = PlaylistImportRepository(
            sonoraDao = database.dao(),
            importDao = database.playlistImportDao(),
            spotifyImporter = SpotifyPlaylistImporter(tokenVault, { "" }, { "" }),
            youtubeImporter = YouTubePlaylistImporter(serviceIdProvider = { 0 }),
            trackSearchGateway = fakeSearchGateway
        )

        val csv = """
            Track Name,Artist Name(s),Album Name,Track Duration (ms)
            Track One,Artist One,Album One,195000
            Track Two,Artist Two,Album Two,210000
            Track Three,Artist Three,Album Three,180000
        """.trimIndent()
        val preview = (ExportedPlaylistFileParser.parse(csv, "Favorites.csv") as PlaylistImportResult.Success).data
        val jobId = repo.createImportJobFromPreview(preview)

        // First execution: Track One matches, Track Two fails transiently, Track Three unavailable
        val firstRun = repo.executeMatchingAndImport(jobId, autoFinalizeIfNoUncertain = true)
        assertTrue(firstRun is PlaylistImportResult.Success)
        val firstSummary = (firstRun as PlaylistImportResult.Success).data
        assertEquals(1, firstSummary.matchedTracks)
        assertEquals(1, firstSummary.failedTracks)
        assertEquals(1, firstSummary.unavailableTracks)
        val nativePlaylistId = firstSummary.mayurPlaylistId
        assertNotNull(nativePlaylistId)

        // Retry only failed/unavailable tracks after network recovers
        failSecondTrack = false
        val retryRun = repo.executeMatchingAndImport(
            jobId = jobId,
            retryOnlyFailedOrUnavailable = true,
            duplicateResolution = DuplicatePlaylistResolution.MERGE_MISSING_TRACKS,
            autoFinalizeIfNoUncertain = true
        )
        assertTrue(retryRun is PlaylistImportResult.Success)
        val retrySummary = (retryRun as PlaylistImportResult.Success).data
        assertEquals(2, retrySummary.matchedTracks)
        assertEquals(0, retrySummary.failedTracks)
        // Same native playlist reused (no duplicate playlist created)
        assertEquals(nativePlaylistId, retrySummary.mayurPlaylistId)

        // Manual override for Track Three so all 3 tracks are matched in original order
        val tracksAfterRetry = repo.observeJobTracks(jobId).first()
        val trackThreeRow = tracksAfterRetry.first { it.originalTitle == "Track Three" }
        val manualCandidate = TrackMatchCandidate(
            stableId = OnlineTrackMapper.computeStableId(OnlineMusicProvider.KEY_YOUTUBE_MUSIC, "https://music.youtube.com/watch?v=match_3"),
            serviceId = 0,
            providerKey = OnlineMusicProvider.KEY_YOUTUBE_MUSIC,
            providerName = "YouTube Music",
            contentUrl = "https://music.youtube.com/watch?v=match_3",
            title = "Track Three (Official Audio)",
            artist = "Artist Three",
            album = "Album Three",
            durationMs = 180_000L,
            artworkUrl = null,
            confidence = 1.0f
        )
        repo.applyManualTrackOverride(trackThreeRow.rowId, manualCandidate)

        val finalized = repo.finalizeJobToNativePlaylist(
            jobId = jobId,
            duplicateResolution = DuplicatePlaylistResolution.MERGE_MISSING_TRACKS,
            includeUncertainMatches = false
        )
        assertTrue(finalized is PlaylistImportResult.Success)
        val finalSummary = (finalized as PlaylistImportResult.Success).data
        assertEquals(PlaylistImportJobStatus.COMPLETED, finalSummary.status)
        assertEquals(nativePlaylistId, finalSummary.mayurPlaylistId)

        // Verify duplicate detection finds the imported playlist cleanly
        val dup = repo.findDuplicatePlaylist(preview.provider, preview.playlistId, preview.sourceUrl)
        assertNotNull(dup)
        assertEquals(nativePlaylistId, dup!!.mayurPlaylistId)
        assertEquals(3, dup.existingTrackCount)

        // Verify native MAYUR OnlinePlaylist preserves original titles, artists, order, and supports all mutations
        val onlineLibraryRepo = OnlineLibraryRepository(
            dao = database.dao(),
            onlineMusicRepository = OnlineMusicRepository(
                dao = database.dao(),
                connectivityMonitor = NetworkConnectivityMonitor(context)
            )
        )
        val initialNativePlaylist = onlineLibraryRepo.onlinePlaylistsFlow.first().first { it.id == nativePlaylistId }
        assertEquals(listOf("Track One", "Track Two", "Track Three"), initialNativePlaylist.tracks.map { it.title })
        assertEquals(listOf("Artist One", "Artist Two", "Artist Three"), initialNativePlaylist.tracks.map { it.artist })

        // 1. Reorder tracks (move Track Three to index 0)
        val reorderedIds = listOf(
            initialNativePlaylist.tracks[2].id,
            initialNativePlaylist.tracks[0].id,
            initialNativePlaylist.tracks[1].id
        )
        onlineLibraryRepo.reorderOnlinePlaylistTracks(nativePlaylistId!!, reorderedIds)
        val afterReorder = onlineLibraryRepo.onlinePlaylistsFlow.first().first { it.id == nativePlaylistId }
        assertEquals(listOf("Track Three", "Track One", "Track Two"), afterReorder.tracks.map { it.title })

        // 2. Rename playlist
        onlineLibraryRepo.renameOnlinePlaylist(nativePlaylistId, "Imported Road Trip")
        // 3. Edit playlist artwork
        onlineLibraryRepo.updateOnlinePlaylistArtwork(nativePlaylistId, "file:///covers/custom.jpg")
        // 4. Remove a track
        onlineLibraryRepo.removeTrackFromOnlinePlaylist(nativePlaylistId, afterReorder.tracks[1].id)

        val afterEdits = onlineLibraryRepo.onlinePlaylistsFlow.first().first { it.id == nativePlaylistId }
        assertEquals("Imported Road Trip", afterEdits.name)
        assertEquals("file:///covers/custom.jpg", afterEdits.artworkUrl)
        assertEquals(listOf("Track Three", "Track Two"), afterEdits.tracks.map { it.title })
    }

    // -------------------------------------------------------------------------
    // 7. SpotifyTokenVault PKCE & Encrypted Storage Safety (API 26 & 36)
    // -------------------------------------------------------------------------

    @Test
    fun spotifyTokenVault_pkceAndSecureStorageNeverExposePlaintextTokenInPrefs() {
        val verifier = SpotifyTokenVault.generateCodeVerifier()
        assertTrue(verifier.length >= 43)
        val challenge = SpotifyTokenVault.computeCodeChallengeS256(verifier)
        assertTrue(challenge.isNotBlank())
        assertFalse(challenge.contains("="))

        val state = SpotifyTokenVault.generateState()
        tokenVault.savePendingPkceSession(
            data.playlistimport.SpotifyPkcePendingSession(state = state, codeVerifier = verifier)
        )
        // Wrong state must be rejected and invalidate the single-use PKCE session (CSRF protection)
        assertNull(tokenVault.consumePendingPkceSession("tampered_state"))
        assertNull(tokenVault.consumePendingPkceSession(state))

        // Fresh PKCE session with matching state succeeds and is consumed once
        tokenVault.savePendingPkceSession(
            data.playlistimport.SpotifyPkcePendingSession(state = state, codeVerifier = verifier)
        )
        val consumed = tokenVault.consumePendingPkceSession(state)
        assertNotNull(consumed)
        assertEquals(verifier, consumed!!.codeVerifier)
        assertNull(tokenVault.consumePendingPkceSession(state))

        val secretAccess = "BQD_SUPER_SECRET_SPOTIFY_ACCESS_TOKEN_999"
        val secretRefresh = "AQD_SUPER_SECRET_REFRESH_TOKEN_888"
        tokenVault.saveToken(
            SpotifyOAuthToken(
                accessToken = secretAccess,
                refreshToken = secretRefresh,
                expiresAtEpochMs = System.currentTimeMillis() + 3_600_000L,
                scope = "playlist-read-private"
            )
        )
        val restored = tokenVault.readToken()
        assertNotNull(restored)
        assertEquals(secretAccess, restored!!.accessToken)
        assertEquals(secretRefresh, restored.refreshToken)

        // Verify raw SharedPreferences file never contains plain-text access or refresh token
        val rawPrefs = context.getSharedPreferences("mayur_spotify_oauth_vault", Context.MODE_PRIVATE)
        val allValues = rawPrefs.all.values.joinToString("\n") { it.toString() }
        assertFalse(allValues.contains(secretAccess))
        assertFalse(allValues.contains(secretRefresh))
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun spotifyTrackJson(
        id: String,
        name: String,
        artist: String,
        album: String,
        durationMs: Long
    ): JSONObject {
        val track = JSONObject()
            .put("id", id)
            .put("name", name)
            .put("duration_ms", durationMs)
            .put("is_playable", true)
            .put("artists", JSONArray().put(JSONObject().put("name", artist)))
            .put(
                "album",
                JSONObject()
                    .put("name", album)
                    .put("images", JSONArray().put(JSONObject().put("url", "https://i.scdn.co/image/$id.jpg")))
            )
        return JSONObject()
            .put("is_local", false)
            .put("track", track)
    }

    private fun fakeOnlineTrack(
        url: String,
        title: String,
        artist: String,
        durationMs: Long
    ): OnlineTrack {
        return OnlineTrack(
            stableId = OnlineTrackMapper.computeStableId(OnlineMusicProvider.KEY_YOUTUBE_MUSIC, url),
            providerKey = OnlineMusicProvider.KEY_YOUTUBE_MUSIC,
            providerName = "YouTube Music",
            serviceId = 0,
            contentUrl = url,
            title = title,
            artist = artist,
            album = "",
            durationMs = durationMs,
            artworkUrl = null,
            kind = OnlineItemKind.TRACK
        )
    }
}
