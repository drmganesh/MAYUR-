package playback

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.test.core.app.ApplicationProvider
import com.example.audio.SonoraDspProcessor
import data.cache.CacheManagementPreferences
import data.cache.SonoraMediaCacheManager
import domain.online.OnlineAudioStreamOption
import domain.online.ResolvedOnlineStreamResult
import domain.online.StreamDeliveryType
import kotlinx.coroutines.runBlocking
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
import java.io.File

/**
 * Verifies Media3 MediaItem MIME routing and MediaSource selection across HLS, DASH, and
 * progressive online audio streams to prevent UnrecognizedInputFormatException in ProgressiveMediaPeriod.
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OnlineStreamMediaItemResolutionTest {

    private lateinit var context: Context
    private lateinit var tempRoot: File
    private lateinit var cacheManager: SonoraMediaCacheManager
    private lateinit var handler: OnlinePlaybackHandler

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext<Application>()
        tempRoot = File(context.cacheDir, "test_media_item_resolution_${System.nanoTime()}").apply {
            mkdirs()
        }
        cacheManager = SonoraMediaCacheManager(
            context = context,
            rootCacheDir = tempRoot,
            preferences = CacheManagementPreferences(context),
            storageBytesProvider = { 2L * 1024L * 1024L * 1024L },
            networkSnapshotProvider = {
                SonoraMediaCacheManager.NetworkConditionSnapshot(
                    isConnected = true,
                    isMetered = false,
                    isDataSaverEnabled = false
                )
            }
        )
        handler = OnlinePlaybackHandler(
            context = context,
            dspProcessor = SonoraDspProcessor(),
            onVisualizerFrame = { _, _ -> },
            onAzimuthChanged = {},
            onBufferingChanged = {},
            cacheManager = cacheManager
        )
    }

    @After
    fun tearDown() {
        handler.release()
        cacheManager.releaseCaches()
        tempRoot.deleteRecursively()
    }

    private fun buildResolved(stream: OnlineAudioStreamOption): ResolvedOnlineStreamResult {
        return ResolvedOnlineStreamResult(
            serviceId = 1,
            providerKey = "soundcloud",
            providerName = "SoundCloud",
            contentUrl = "https://soundcloud.com/artist/track-test",
            title = "Track Test",
            artist = "Artist",
            artistUrl = null,
            durationMs = 210_000L,
            artworkUrl = null,
            selectedStream = stream,
            availableStreams = listOf(stream)
        )
    }

    @Test
    fun `SoundCloud HLS stream with audio mpeg mime routes to HlsMediaSource without customCacheKey`() {
        val stream = OnlineAudioStreamOption(
            id = "sc_hls_mp3",
            url = "https://cf-hls-media.sndcdn.com/playlist/abc123/128/playlist.m3u8?Policy=xyz",
            mimeType = "audio/mpeg",
            codec = "MP3",
            formatName = "MP3",
            averageBitrateKbps = 128,
            deliveryType = StreamDeliveryType.HLS,
            isAudioOnly = true
        )

        val item = handler.buildMediaItem(buildResolved(stream))
        assertEquals(MimeTypes.APPLICATION_M3U8, item.localConfiguration?.mimeType)
        assertNull(item.localConfiguration?.customCacheKey)

        val factory = DefaultMediaSourceFactory(DataSource.Factory { ByteArrayDataSource(ByteArray(16)) })
        val mediaSource = factory.createMediaSource(item)
        assertTrue(
            "SoundCloud HLS stream must create HlsMediaSource rather than ProgressiveMediaSource",
            mediaSource is HlsMediaSource
        )
    }

    @Test
    fun `extensionless HLS stream with audio ogg mime routes to HlsMediaSource`() {
        val stream = OnlineAudioStreamOption(
            id = "sc_hls_opus",
            url = "https://playback.media-streaming.soundcloud.cloud/stream/998877?token=secret",
            mimeType = "audio/ogg",
            codec = "OPUS",
            formatName = "OPUS",
            averageBitrateKbps = 160,
            deliveryType = StreamDeliveryType.HLS,
            isAudioOnly = true
        )

        val item = handler.buildMediaItem(buildResolved(stream))
        assertEquals(MimeTypes.APPLICATION_M3U8, item.localConfiguration?.mimeType)
        assertNull(item.localConfiguration?.customCacheKey)

        val factory = DefaultMediaSourceFactory(DataSource.Factory { ByteArrayDataSource(ByteArray(16)) })
        val mediaSource = factory.createMediaSource(item)
        assertTrue(mediaSource is HlsMediaSource)
    }

    @Test
    fun `m3u8 URL even with UNKNOWN deliveryType routes to HlsMediaSource`() {
        assertEquals(
            MimeTypes.APPLICATION_M3U8,
            OnlineMediaItemHelper.resolveMedia3MimeType(
                url = "https://cdn.example.com/audio/master.m3u8?sig=123",
                deliveryType = StreamDeliveryType.UNKNOWN,
                mimeType = "audio/mp4"
            )
        )
    }

    @Test
    fun `DASH MPD manifest routes to DashMediaSource without customCacheKey`() {
        val stream = OnlineAudioStreamOption(
            id = "dash_mpd",
            url = "https://manifest.googlevideo.com/api/manifest/dash/id/abc123",
            mimeType = "application/dash+xml",
            codec = "AAC",
            formatName = "DASH",
            averageBitrateKbps = 128,
            deliveryType = StreamDeliveryType.DASH,
            isAudioOnly = true
        )

        val item = handler.buildMediaItem(buildResolved(stream))
        assertEquals(MimeTypes.APPLICATION_MPD, item.localConfiguration?.mimeType)
        assertNull(item.localConfiguration?.customCacheKey)

        val factory = DefaultMediaSourceFactory(DataSource.Factory { ByteArrayDataSource(ByteArray(16)) })
        val mediaSource = factory.createMediaSource(item)
        assertTrue(mediaSource is DashMediaSource)
    }

    @Test
    fun `YouTube adaptive videoplayback URL stays progressive with null mimeType and valid cacheKey`() {
        val stream = OnlineAudioStreamOption(
            id = "itag_251",
            url = "https://rr1---sn-abc.googlevideo.com/videoplayback?expire=999999&itag=251&mime=audio%2Fwebm",
            mimeType = "audio/webm",
            codec = "opus",
            formatName = "WEBMA_OPUS",
            averageBitrateKbps = 160,
            deliveryType = StreamDeliveryType.DASH,
            isAudioOnly = true
        )

        assertFalse(
            OnlineMediaItemHelper.isAdaptiveManifestStream(
                url = stream.url,
                deliveryType = stream.deliveryType,
                mimeType = stream.mimeType
            )
        )

        val item = handler.buildMediaItem(buildResolved(stream))
        assertNull("Progressive audio must leave mimeType null for Media3 extractor sniffing", item.localConfiguration?.mimeType)
        assertNotNull(item.localConfiguration?.customCacheKey)

        val factory = DefaultMediaSourceFactory(DataSource.Factory { ByteArrayDataSource(ByteArray(16)) })
        val mediaSource = factory.createMediaSource(item)
        assertTrue(mediaSource is ProgressiveMediaSource)
    }

    @Test
    fun `progressive MP4 audio leaves mimeType unset for container sniffing and sets cacheKey`() {
        val stream = OnlineAudioStreamOption(
            id = "saavn_320",
            url = "https://aac.saavncdn.com/123/track_320.mp4",
            mimeType = "audio/mp4",
            codec = "AAC",
            formatName = "M4A",
            averageBitrateKbps = 320,
            deliveryType = StreamDeliveryType.PROGRESSIVE_HTTP,
            isAudioOnly = true
        )

        val item = handler.buildMediaItem(buildResolved(stream))
        assertNull(item.localConfiguration?.mimeType)
        assertNotNull(item.localConfiguration?.customCacheKey)
    }

    @Test
    fun `evictMusicCacheKeySync removes corrupted cached entry immediately`() = runBlocking {
        val key = cacheManager.buildMusicCacheKey("https://example.com/song", "stream1")
        val payload = "<html>not audio</html>".toByteArray()
        val upstream = DataSource.Factory { ByteArrayDataSource(payload) }
        val cacheDataSource = cacheManager.createMusicDataSourceFactory(upstream, allowCacheWrite = true)
            .createDataSource() as CacheDataSource
        val spec = DataSpec.Builder()
            .setUri(Uri.parse("https://cdn.example.com/corrupt.m4a"))
            .setKey(key)
            .build()
        CacheWriter(cacheDataSource, spec, ByteArray(1024), null).cache()

        assertTrue(cacheManager.isKeyCached(SonoraMediaCacheManager.CacheNamespace.MUSIC, key))

        cacheManager.evictMusicCacheKeySync(key)

        assertFalse(cacheManager.isKeyCached(SonoraMediaCacheManager.CacheNamespace.MUSIC, key))
    }
}
