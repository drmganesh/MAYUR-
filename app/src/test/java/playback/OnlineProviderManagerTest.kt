package playback

import android.app.Application
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.SonoraDatabase
import com.example.model.Song
import data.hq.JioSaavnHQProvider
import data.online.NetworkConnectivityMonitor
import data.online.OnlineMusicRepository
import domain.hq.HqAudioSettings
import domain.hq.JioSaavnLegalNotice
import domain.online.AudioQualityPreference
import domain.online.OnlineAudioStreamOption
import domain.online.OnlineErrorKind
import domain.online.OnlineResult
import domain.online.ResolvedOnlineStreamResult
import domain.online.StreamDeliveryType
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36])
class OnlineProviderManagerTest {

    private lateinit var db: SonoraDatabase
    private lateinit var onlineRepository: OnlineMusicRepository

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        db = Room.inMemoryDatabaseBuilder(app, SonoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val monitor = NetworkConnectivityMonitor(app)
        onlineRepository = OnlineMusicRepository(dao = db.dao(), connectivityMonitor = monitor)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun sampleSong(
        title: String = "Kesariya",
        artist: String = "Arijit Singh",
        album: String = "Brahmastra",
        durationMs: Long = 268_000L,
        contentUrl: String = "https://music.youtube.com/watch?v=BddP6PYo2gs"
    ): Song = Song(
        id = 42L,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        uri = Uri.parse(contentUrl),
        albumId = 0L,
        dataPath = contentUrl,
        mimeType = "audio/mp4",
        sizeBytes = 0L,
        isOnline = true,
        providerKey = "youtube_music",
        providerName = "YT Music",
        serviceId = 0,
        contentUrl = contentUrl
    )

    private fun newPipeResolved(
        song: Song,
        bitrateKbps: Int,
        codec: String = "opus",
        sampleRateHz: Int = 48000,
        isLossless: Boolean = false
    ): ResolvedOnlineStreamResult {
        val option = OnlineAudioStreamOption(
            id = "np:${song.id}:${bitrateKbps}",
            url = "https://rr1---sn.googlevideo.com/videoplayback?id=${song.id}&br=$bitrateKbps",
            mimeType = "audio/webm",
            codec = codec,
            formatName = "WEBM",
            averageBitrateKbps = bitrateKbps,
            deliveryType = StreamDeliveryType.PROGRESSIVE_HTTP,
            isAudioOnly = true,
            isLossless = isLossless,
            sampleRateHz = sampleRateHz,
            audioChannels = 2
        )
        return ResolvedOnlineStreamResult(
            serviceId = 0,
            providerKey = "youtube_music",
            providerName = "YT Music",
            contentUrl = song.contentUrl,
            title = song.title,
            artist = song.artist,
            artistUrl = null,
            durationMs = song.durationMs,
            artworkUrl = null,
            selectedStream = option,
            availableStreams = listOf(option)
        )
    }

    private fun jioSaavnClient(
        requestCounter: AtomicInteger,
        name: String = "Kesariya",
        artist: String = "Arijit Singh",
        album: String = "Brahmastra",
        durationSec: Int = 268,
        bitrate320: Boolean = true,
        bitrate160: Boolean = true,
        sampleRateHz: Int? = null
    ): OkHttpClient {
        val srField = sampleRateHz?.let { ""","sampleRate":$it""" }.orEmpty()
        val urls = buildList {
            if (bitrate160) add("""{"quality":"160kbps","url":"https://aac.saavncdn.com/191/yDeAS8Eh_160.mp4"$srField}""")
            if (bitrate320) add("""{"quality":"320kbps","url":"https://aac.saavncdn.com/191/yDeAS8Eh_320.mp4"$srField}""")
        }
        val body = """
            {"success":true,"data":{"total":1,"start":1,"results":[
              {"id":"yDeAS8Eh","name":"$name","album":{"id":"a1","name":"$album"},"duration":$durationSec,
               "language":"hindi","hasLyrics":true,
               "artists":{"primary":[{"id":"ar1","name":"$artist"}]},
               "downloadUrl":[${urls.joinToString(",")}]}
            ]}}
        """.trimIndent()
        return OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                requestCounter.incrementAndGet()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }).build()
    }

    @Test
    fun newPipePrimary_whenQualitySatisfied_neverCallsJioSaavn() = runBlocking {
        val saavnRequests = AtomicInteger(0)
        val saavn = JioSaavnHQProvider(
            isSignedInProvider = { true },
            isNetworkOnlineProvider = { true },
            okHttpClient = jioSaavnClient(saavnRequests)
        ).apply { syncState(HqAudioSettings(enabled = true), isSignedIn = true) }

        val manager = OnlineProviderManager(onlineRepository, saavn.fallbackManager)
        val song = sampleSong()
        val outcome = manager.resolveTrack(
            song = song,
            qualityPreference = AudioQualityPreference.HIGHEST,
            primaryResolverOverride = { OnlineResult.Success(newPipeResolved(song, bitrateKbps = 256)) }
        )

        assertTrue(outcome.result is OnlineResult.Success)
        assertFalse(outcome.usedSecondaryFallback)
        assertEquals("youtube_music", (outcome.result as OnlineResult.Success).value.providerKey)
        assertEquals("JioSaavn must not be called when NewPipe already satisfies quality", 0, saavnRequests.get())
    }

    @Test
    fun highestQuality_whenNewPipeIs128kbps_upgradesToVerified320kbpsJioSaavn() = runBlocking {
        val saavnRequests = AtomicInteger(0)
        val saavn = JioSaavnHQProvider(
            isSignedInProvider = { true },
            isNetworkOnlineProvider = { true },
            okHttpClient = jioSaavnClient(saavnRequests, sampleRateHz = 44100)
        ).apply { syncState(HqAudioSettings(enabled = true), isSignedIn = true) }

        val manager = OnlineProviderManager(onlineRepository, saavn.fallbackManager)
        val song = sampleSong()
        val outcome = manager.resolveTrack(
            song = song,
            qualityPreference = AudioQualityPreference.HIGHEST,
            primaryResolverOverride = { OnlineResult.Success(newPipeResolved(song, bitrateKbps = 128)) }
        )

        assertTrue(outcome.result is OnlineResult.Success)
        assertTrue(outcome.usedSecondaryFallback)
        val stream = (outcome.result as OnlineResult.Success).value
        assertEquals(JioSaavnLegalNotice.PROVIDER_KEY, stream.providerKey)
        assertEquals(320, stream.selectedStream.averageBitrateKbps)
        assertFalse("AAC 320 kbps must never claim lossless", stream.selectedStream.isLossless)
        assertEquals(44100, stream.selectedStream.sampleRateHz)
        assertEquals(1, saavnRequests.get())

        val info = OnlineProviderManager.buildActiveProviderInfo(stream, secondaryEnabled = true, secondaryStatusLabel = "Connected")
        assertEquals("NewPipe", info.primaryProviderName)
        assertEquals("JioSaavn", info.secondaryProviderName)
        assertTrue(info.isSecondaryActive)
        assertFalse(info.isLossless)
        assertTrue(info.verifiedQualitySummary.contains("320 kbps"))
        assertTrue(info.verifiedQualitySummary.contains("44.1 kHz"))
    }

    @Test
    fun newPipeFailure_fallsBackToJioSaavn_andWrongEditionReturnsPrimaryError() = runBlocking {
        val saavnOkReqs = AtomicInteger(0)
        val saavnOk = JioSaavnHQProvider(
            isSignedInProvider = { true },
            isNetworkOnlineProvider = { true },
            okHttpClient = jioSaavnClient(saavnOkReqs)
        ).apply { syncState(HqAudioSettings(enabled = true), isSignedIn = true) }

        val managerOk = OnlineProviderManager(onlineRepository, saavnOk.fallbackManager)
        val song = sampleSong()
        val fallbackOutcome = managerOk.resolveTrack(
            song = song,
            qualityPreference = AudioQualityPreference.AUTO,
            primaryResolverOverride = {
                OnlineResult.Error(OnlineErrorKind.EXTRACTION_FAILED, "NewPipe extraction failed", isRetryable = true)
            }
        )
        assertTrue(fallbackOutcome.result is OnlineResult.Success)
        assertTrue(fallbackOutcome.usedSecondaryFallback)
        assertEquals(JioSaavnLegalNotice.PROVIDER_KEY, (fallbackOutcome.result as OnlineResult.Success).value.providerKey)

        // Wrong remix candidate must be rejected and surface understandable combined error
        val saavnRemixReqs = AtomicInteger(0)
        val saavnRemix = JioSaavnHQProvider(
            isSignedInProvider = { true },
            isNetworkOnlineProvider = { true },
            okHttpClient = jioSaavnClient(saavnRemixReqs, name = "Kesariya (DJ Remix)")
        ).apply { syncState(HqAudioSettings(enabled = true), isSignedIn = true) }

        val managerFail = OnlineProviderManager(onlineRepository, saavnRemix.fallbackManager)
        val bothFail = managerFail.resolveTrack(
            song = song,
            qualityPreference = AudioQualityPreference.AUTO,
            primaryResolverOverride = {
                OnlineResult.Error(OnlineErrorKind.EXTRACTION_FAILED, "NewPipe extraction failed", isRetryable = true)
            }
        )
        assertTrue(bothFail.result is OnlineResult.Error)
        assertFalse(bothFail.usedSecondaryFallback)
        val msg = (bothFail.result as OnlineResult.Error).message
        assertTrue(msg.contains("NewPipe extraction failed"))
        assertTrue(msg.contains("Secondary JioSaavn fallback"))
    }

    @Test
    fun dataSaver_and_neverDowngradeNewPipe_areEnforced() = runBlocking {
        val saavnRequests = AtomicInteger(0)
        val saavn160 = JioSaavnHQProvider(
            isSignedInProvider = { true },
            isNetworkOnlineProvider = { true },
            okHttpClient = jioSaavnClient(saavnRequests, bitrate320 = false, bitrate160 = true)
        ).apply { syncState(HqAudioSettings(enabled = true), isSignedIn = true) }

        val manager = OnlineProviderManager(onlineRepository, saavn160.fallbackManager)
        val song = sampleSong()

        val ds = manager.resolveTrack(
            song = song,
            qualityPreference = AudioQualityPreference.DATA_SAVER,
            primaryResolverOverride = { OnlineResult.Success(newPipeResolved(song, bitrateKbps = 64)) }
        )
        assertFalse(ds.usedSecondaryFallback)
        assertEquals(0, saavnRequests.get())

        val noDowngrade = manager.resolveTrack(
            song = song,
            qualityPreference = AudioQualityPreference.HIGHEST,
            primaryResolverOverride = { OnlineResult.Success(newPipeResolved(song, bitrateKbps = 192)) }
        )
        assertFalse("JioSaavn 160 kbps must never downgrade NewPipe 192 kbps", noDowngrade.usedSecondaryFallback)
        assertEquals(192, (noDowngrade.result as OnlineResult.Success).value.selectedStream.averageBitrateKbps)
    }

    @Test
    fun onlineDiagnostics_tracksProviderKeySeparatelyForNewPipeAndJioSaavn() {
        val diag = AudioPlaybackDiagnostics(elapsedRealtimeProvider = { 1000L })

        diag.markAudioLoadStarted(
            streamId = "https://music.youtube.com/watch?v=abc",
            bufferProfileTier = "FAST",
            extractionDurationMs = 120L,
            providerKey = "youtube_music"
        )
        assertEquals("youtube_music", diag.currentSnapshot().activeProviderKey)

        diag.markAudioLoadStarted(
            streamId = "https://music.youtube.com/watch?v=abc",
            bufferProfileTier = "FAST",
            extractionDurationMs = 80L,
            providerKey = JioSaavnLegalNotice.PROVIDER_KEY
        )
        assertEquals(JioSaavnLegalNotice.PROVIDER_KEY, diag.currentSnapshot().activeProviderKey)
        assertTrue(diag.currentSnapshot().recentEvents.any { it.detail.contains("provider=jiosaavn_hq") })
    }
}
