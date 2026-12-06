package playback

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import android.net.Uri
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.audio.SonoraAudioEngine
import com.example.audio.SonoraDspProcessor
import com.example.audio.SonoraDspSnapshot
import com.example.data.SonoraDao
import com.example.data.SonoraDatabase
import com.example.model.Song
import data.online.NetworkConnectivityMonitor
import data.online.NewPipeDownloader
import data.online.OnlineMusicRepository
import data.online.OnlineSearchDataSource
import data.online.OnlineStreamResolver
import data.online.OnlineTrackMapper
import domain.online.AudioQualityPreference
import domain.online.OnlineAudioStreamOption
import domain.online.OnlineMusicProvider
import domain.online.OnlineTrack
import domain.online.ResolvedOnlineStreamResult
import domain.online.StreamDeliveryType
import kotlinx.coroutines.runBlocking
import okhttp3.Protocol
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.system.measureNanoTime

/**
 * Comprehensive verification suite for MAYUR's online audio playback optimization:
 * - HTTP connection pooling & zero-callTimeout streaming client
 * - Fast-fail expired-URL vs bounded transient backoff LoadErrorHandlingPolicy
 * - Network- and memory-aware music LoadControl profiles
 * - Truthful audio stream quality selection & codec/sample-rate metadata
 * - Native 32-bit float & 16-bit PCM DSP bridge across sample rates (EQ on/off, headroom, CPU)
 * - Continuity, single EQ chain, track switching, and API 26..36 compatibility
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36])
class OnlineAudioPlaybackOptimizationTest {

    private lateinit var context: Context
    private lateinit var db: SonoraDatabase
    private lateinit var dao: SonoraDao
    private lateinit var connectivityMonitor: NetworkConnectivityMonitor

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext<Application>()
        configureNetwork(connected = true, metered = false, downstreamKbps = 50_000)
        db = Room.inMemoryDatabaseBuilder(context, SonoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.dao()
        connectivityMonitor = NetworkConnectivityMonitor(context)
    }

    @After
    fun tearDown() {
        connectivityMonitor.unregister()
        data.cache.SonoraMediaCacheManager.getInstance(context).releaseCaches()
        db.close()
    }

    private fun configureNetwork(
        connected: Boolean,
        metered: Boolean,
        downstreamKbps: Int = 25_000
    ) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        if (connected) {
            val type = if (metered) ConnectivityManager.TYPE_MOBILE else ConnectivityManager.TYPE_WIFI
            @Suppress("DEPRECATION")
            Shadows.shadowOf(cm).setActiveNetworkInfo(
                ShadowNetworkInfo.newInstance(
                    NetworkInfo.DetailedState.CONNECTED,
                    type,
                    0,
                    true,
                    true
                )
            )
        } else {
            @Suppress("DEPRECATION")
            Shadows.shadowOf(cm).setActiveNetworkInfo(null)
        }
        val activeNetwork = cm.activeNetwork
        if (activeNetwork != null) {
            val caps = ShadowNetworkCapabilities.newInstance()
            val shadowCaps = Shadows.shadowOf(caps)
            if (connected) {
                shadowCaps.addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                shadowCaps.addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                if (!metered) {
                    shadowCaps.addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                    shadowCaps.addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                } else {
                    shadowCaps.addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                }
                shadowCaps.setLinkDownstreamBandwidthKbps(downstreamKbps)
            }
            Shadows.shadowOf(cm).setNetworkCapabilities(activeNetwork, caps)
        }
    }

    private fun pumpMainLooper(rounds: Int = 15) {
        repeat(rounds) {
            Thread.sleep(10)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    // -------------------------------------------------------------------------
    // 1. HTTP Streaming Client & Connection Reuse Verification
    // -------------------------------------------------------------------------

    @Test
    fun `mediaStreamingClient shares ConnectionPool and CookieJar while disabling whole-call timeout`() {
        val downloader = NewPipeDownloader()
        val extractionClient = downloader.okHttpClient
        val streamingClient = downloader.mediaStreamingClient

        // Extraction client keeps bounded call timeout; streaming client MUST disable it so long tracks never abort at 25s
        assertEquals(25_000, extractionClient.callTimeoutMillis)
        assertEquals(
            "Streaming client must not impose a whole-call timeout that cuts off progressive audio streams",
            0,
            streamingClient.callTimeoutMillis
        )

        // Shared infrastructure ensures warm DNS/TLS/HTTP2 socket reuse without duplicate pools
        assertSame(extractionClient.connectionPool, streamingClient.connectionPool)
        assertSame(extractionClient.dispatcher, streamingClient.dispatcher)
        assertSame(extractionClient.cookieJar, streamingClient.cookieJar)

        assertTrue(streamingClient.followRedirects)
        assertTrue(streamingClient.followSslRedirects)
        assertTrue(streamingClient.retryOnConnectionFailure)
        assertTrue(streamingClient.protocols.contains(Protocol.HTTP_2))
        assertTrue(streamingClient.protocols.contains(Protocol.HTTP_1_1))
        assertTrue(streamingClient.dispatcher.maxRequests >= 64)
        assertTrue(streamingClient.dispatcher.maxRequestsPerHost >= 12)
        assertTrue(streamingClient.connectTimeoutMillis in 5_000..10_000)
        assertTrue(streamingClient.readTimeoutMillis in 10_000..20_000)
    }

    // -------------------------------------------------------------------------
    // 2. LoadErrorHandlingPolicy: Fast-Fail Expired URLs & Controlled Backoff
    // -------------------------------------------------------------------------

    @Test
    fun `LoadErrorHandlingPolicy fails fast on expired 401 403 404 410 416 and bounds transient retries`() {
        val policy = OnlineAudioLoadErrorHandlingPolicy()
        val dummySpec = DataSpec(Uri.parse("https://rr1---sn.googlevideo.com/videoplayback?itag=251"))

        // Permanent/expired HTTP statuses MUST return C.TIME_UNSET immediately (no 6s stall)
        for (code in listOf(401, 403, 404, 410, 416)) {
            val err = HttpDataSource.InvalidResponseCodeException(
                code,
                "HTTP $code",
                null,
                emptyMap(),
                dummySpec,
                ByteArray(0)
            )
            assertEquals(
                "HTTP $code must fail fast with C.TIME_UNSET so expired URL refreshes immediately",
                C.TIME_UNSET,
                policy.computeRetryDelayMs(err, errorCount = 1)
            )
        }

        // Unrecoverable parser error must fail immediately
        val parserErr = ParserException.createForMalformedContainer("Bad container", null)
        assertEquals(C.TIME_UNSET, policy.computeRetryDelayMs(parserErr, errorCount = 1))

        // Transient 503 / socket timeout: increasing bounded backoff for attempts 1..3, then stop
        val timeoutErr = SocketTimeoutException("Read timed out")
        val d1 = policy.computeRetryDelayMs(timeoutErr, errorCount = 1)
        val d2 = policy.computeRetryDelayMs(timeoutErr, errorCount = 2)
        val d3 = policy.computeRetryDelayMs(timeoutErr, errorCount = 3)
        val d4 = policy.computeRetryDelayMs(timeoutErr, errorCount = 4)
        assertTrue("Attempt 1 backoff should be fast (was $d1)", d1 in 200L..600L)
        assertTrue("Attempt 2 backoff should exceed attempt 1 ($d1 -> $d2)", d2 > d1)
        assertTrue("Attempt 3 backoff should exceed attempt 2 ($d2 -> $d3)", d3 > d2)
        assertEquals("Retries must stop after max bound to prevent buffering loops", C.TIME_UNSET, d4)

        // HTTP 500 server error follows transient backoff
        val serverErr = HttpDataSource.InvalidResponseCodeException(
            503,
            "Service Unavailable",
            null,
            emptyMap(),
            dummySpec,
            ByteArray(0)
        )
        assertTrue(policy.computeRetryDelayMs(serverErr, errorCount = 1) > 0L)
        assertEquals(C.TIME_UNSET, policy.computeRetryDelayMs(serverErr, errorCount = 4))

        // HTTP 429 honors Retry-After header within safe cap and stops after 2 retries
        val rateLimited = HttpDataSource.InvalidResponseCodeException(
            429,
            "Too Many Requests",
            null,
            mapOf("Retry-After" to listOf("2")),
            dummySpec,
            ByteArray(0)
        )
        assertEquals(2_000L, policy.computeRetryDelayMs(rateLimited, errorCount = 1))
        assertEquals(C.TIME_UNSET, policy.computeRetryDelayMs(rateLimited, errorCount = 3))

        // Error classification accuracy
        val expiredPlaybackEx = PlaybackException(
            "403",
            HttpDataSource.InvalidResponseCodeException(403, "Forbidden", null, emptyMap(), dummySpec, ByteArray(0)),
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
        )
        assertEquals(
            OnlinePlaybackErrorKind.EXPIRED_OR_FORBIDDEN,
            OnlineAudioLoadErrorHandlingPolicy.classifyPlaybackError(expiredPlaybackEx)
        )

        val offlinePlaybackEx = PlaybackException(
            "Offline",
            UnknownHostException("Unable to resolve host"),
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
        )
        assertEquals(
            OnlinePlaybackErrorKind.TRANSIENT_NETWORK,
            OnlineAudioLoadErrorHandlingPolicy.classifyPlaybackError(offlinePlaybackEx)
        )

        val formatPlaybackEx = PlaybackException(
            "Unsupported",
            IOException("Decoder init failed"),
            PlaybackException.ERROR_CODE_DECODING_FAILED
        )
        assertEquals(
            OnlinePlaybackErrorKind.UNSUPPORTED_FORMAT,
            OnlineAudioLoadErrorHandlingPolicy.classifyPlaybackError(formatPlaybackEx)
        )
    }

    // -------------------------------------------------------------------------
    // 3. Adaptive Music LoadControl Profiles (Fast / Slow / Unstable / Low-RAM)
    // -------------------------------------------------------------------------

    @Test
    fun `OnlineAudioBufferProfile tunes startup latency and buffer depth cleanly per network and RAM tier`() {
        val fast = OnlineAudioBufferProfile.compute(
            isLowRam = false,
            maxHeapMb = 512L,
            networkTier = NetworkConnectivityMonitor.NetworkQualityTier.FAST
        )
        val constrained = OnlineAudioBufferProfile.compute(
            isLowRam = false,
            maxHeapMb = 512L,
            networkTier = NetworkConnectivityMonitor.NetworkQualityTier.CONSTRAINED
        )
        val standard = OnlineAudioBufferProfile.compute(
            isLowRam = false,
            maxHeapMb = 512L,
            networkTier = NetworkConnectivityMonitor.NetworkQualityTier.STANDARD
        )
        val lowRam = OnlineAudioBufferProfile.compute(
            isLowRam = true,
            maxHeapMb = 128L,
            networkTier = NetworkConnectivityMonitor.NetworkQualityTier.FAST
        )

        // Fast Wi-Fi starts faster than constrained/cellular
        assertTrue(fast.bufferForPlaybackMs < constrained.bufferForPlaybackMs)
        assertTrue("Fast startup threshold should be <= 300ms", fast.bufferForPlaybackMs <= 300)

        // Constrained/unstable network holds deeper buffer cushion to prevent stutter/dropouts
        assertTrue(constrained.minBufferMs > fast.minBufferMs)
        assertTrue(constrained.maxBufferMs >= fast.maxBufferMs)

        // Music-appropriate RAM caps (never bloated 16MB+ video buffers)
        for (profile in listOf(fast, constrained, standard, lowRam)) {
            assertTrue("Target bytes must stay <= 8 MB for music", profile.targetBufferBytes <= 8 * 1024 * 1024)
            assertTrue(profile.bufferForPlaybackMs <= profile.minBufferMs)
            assertTrue(profile.bufferForPlaybackAfterRebufferMs <= profile.minBufferMs)
            assertTrue(profile.minBufferMs <= profile.maxBufferMs)
            assertTrue(profile.backBufferMs >= 3_000)
            // Must construct a valid Media3 DefaultLoadControl without throwing
            assertNotNull(profile.toLoadControl())
        }
        assertTrue("Low-RAM target bytes should be <= 4 MB", lowRam.targetBufferBytes <= 4 * 1024 * 1024)
    }

    @Test
    fun `NetworkConnectivityMonitor accurately detects fast Wi-Fi, slow or metered cellular, and offline tiers`() {
        configureNetwork(connected = true, metered = false, downstreamKbps = 50_000)
        connectivityMonitor.refreshState()
        assertEquals(NetworkConnectivityMonitor.NetworkQualityTier.FAST, connectivityMonitor.getCurrentQualityTier())

        configureNetwork(connected = true, metered = true, downstreamKbps = 10_000)
        connectivityMonitor.refreshState()
        assertEquals(NetworkConnectivityMonitor.NetworkQualityTier.CONSTRAINED, connectivityMonitor.getCurrentQualityTier())

        configureNetwork(connected = true, metered = false, downstreamKbps = 800)
        connectivityMonitor.refreshState()
        assertEquals(NetworkConnectivityMonitor.NetworkQualityTier.CONSTRAINED, connectivityMonitor.getCurrentQualityTier())

        configureNetwork(connected = false, metered = false, downstreamKbps = 0)
        connectivityMonitor.refreshState()
        assertEquals(NetworkConnectivityMonitor.NetworkQualityTier.OFFLINE, connectivityMonitor.getCurrentQualityTier())
    }

    // -------------------------------------------------------------------------
    // 4. Audio Quality Selection, Format Filtering & Truthful Metadata
    // -------------------------------------------------------------------------

    @Test
    fun `stream selector picks highest genuine audio quality, filters exotic surround, and never fabricates specs`() {
        val resolver = OnlineStreamResolver(connectivityMonitor)
        val options = listOf(
            OnlineAudioStreamOption(
                id = "invalid_uri",
                url = "ftp://invalid.example.com/audio.opus",
                mimeType = "audio/webm",
                codec = "opus",
                formatName = "WEBMA_OPUS",
                averageBitrateKbps = 512,
                deliveryType = StreamDeliveryType.PROGRESSIVE_HTTP,
                isAudioOnly = true,
                isLossless = false
            ),
            OnlineAudioStreamOption(
                id = "surround_ec3",
                url = "https://cdn.example.com/audio_ec3.m4a",
                mimeType = "audio/mp4",
                codec = "ec-3",
                formatName = "M4A",
                averageBitrateKbps = 384,
                deliveryType = StreamDeliveryType.PROGRESSIVE_HTTP,
                isAudioOnly = true,
                isLossless = false,
                sampleRateHz = 48_000,
                audioChannels = 6
            ),
            OnlineAudioStreamOption(
                id = "opus_160",
                url = "https://cdn.example.com/audio_251.webm",
                mimeType = "audio/webm",
                codec = "opus",
                formatName = "WEBMA_OPUS",
                averageBitrateKbps = 160,
                deliveryType = StreamDeliveryType.PROGRESSIVE_HTTP,
                isAudioOnly = true,
                isLossless = false,
                sampleRateHz = 48_000,
                audioChannels = 2
            ),
            OnlineAudioStreamOption(
                id = "aac_128",
                url = "https://cdn.example.com/audio_140.m4a",
                mimeType = "audio/mp4",
                codec = "mp4a.40.2",
                formatName = "M4A",
                averageBitrateKbps = 128,
                deliveryType = StreamDeliveryType.PROGRESSIVE_HTTP,
                isAudioOnly = true,
                isLossless = false,
                sampleRateHz = 44_100,
                audioChannels = 2
            ),
            OnlineAudioStreamOption(
                id = "he_aac_48",
                url = "https://cdn.example.com/audio_599.m4a",
                mimeType = "audio/mp4",
                codec = "mp4a.40.5",
                formatName = "M4A",
                averageBitrateKbps = 48,
                deliveryType = StreamDeliveryType.PROGRESSIVE_HTTP,
                isAudioOnly = true,
                isLossless = false,
                sampleRateHz = 22_050,
                audioChannels = 2
            )
        )

        // HIGHEST filters out ftp:// and exotic ec-3 surround, picking crisp 160 kbps Opus
        val highest = resolver.selectBestAudioStream(options, AudioQualityPreference.HIGHEST, isMeteredConnection = false)
        assertEquals("opus_160", highest?.id)

        // If a genuine 256 kbps AAC-LC stream is also present, HIGHEST chooses it over 160 kbps Opus
        val aac256 = OnlineAudioStreamOption(
            id = "aac_256",
            url = "https://cdn.example.com/audio_141.m4a",
            mimeType = "audio/mp4",
            codec = "mp4a.40.2",
            formatName = "M4A",
            averageBitrateKbps = 256,
            deliveryType = StreamDeliveryType.PROGRESSIVE_HTTP,
            isAudioOnly = true,
            isLossless = false,
            sampleRateHz = 44_100,
            audioChannels = 2
        )
        val highestWith256 = resolver.selectBestAudioStream(
            options + aac256,
            AudioQualityPreference.HIGHEST,
            isMeteredConnection = false
        )
        assertEquals("aac_256", highestWith256?.id)

        // Genuine lossless FLAC wins in HIGHEST when actually provided by source
        val flac = OnlineAudioStreamOption(
            id = "flac_lossless",
            url = "https://cdn.example.com/audio.flac",
            mimeType = "audio/flac",
            codec = "flac",
            formatName = "FLAC",
            averageBitrateKbps = 920,
            deliveryType = StreamDeliveryType.PROGRESSIVE_HTTP,
            isAudioOnly = true,
            isLossless = true,
            sampleRateHz = 44_100,
            audioChannels = 2
        )
        val highestWithFlac = resolver.selectBestAudioStream(
            options + aac256 + flac,
            AudioQualityPreference.HIGHEST,
            isMeteredConnection = false
        )
        assertEquals("flac_lossless", highestWithFlac?.id)

        // Truthful lossless classifier
        assertFalse(OnlineTrackMapper.isGenuinelyLosslessFormat("audio/webm", "opus", "WEBMA_OPUS"))
        assertFalse(OnlineTrackMapper.isGenuinelyLosslessFormat("audio/mp4", "mp4a.40.2", "M4A"))
        assertFalse(OnlineTrackMapper.isGenuinelyLosslessFormat("audio/mpeg", "mp3", "MP3"))
        assertTrue(OnlineTrackMapper.isGenuinelyLosslessFormat("audio/flac", "flac", "FLAC"))
        assertTrue(OnlineTrackMapper.isGenuinelyLosslessFormat("audio/mp4", "alac", "ALAC"))

        // Truthful Song mapping preserves real sampleRateHz without fabricating unknown values
        val track = OnlineTrack(
            stableId = -777L,
            serviceId = 0,
            providerKey = OnlineMusicProvider.KEY_YOUTUBE_MUSIC,
            providerName = "YT Music",
            contentUrl = "https://music.youtube.com/watch?v=realMetaTest",
            title = "Real Audio",
            artist = "Artist",
            artistUrl = null,
            album = "YT Music",
            durationMs = 240_000L,
            artworkUrl = null
        )
        val knownSrSong = OnlineTrackMapper.toUnifiedSong(
            track = track,
            resolved = ResolvedOnlineStreamResult(
                serviceId = 0,
                providerKey = track.providerKey,
                providerName = track.providerName,
                contentUrl = track.contentUrl,
                title = track.title,
                artist = track.artist,
                artistUrl = null,
                durationMs = track.durationMs,
                artworkUrl = null,
                selectedStream = options[2], // opus_160 @ 48_000 Hz
                availableStreams = options
            )
        )
        assertEquals(48_000, knownSrSong.sampleRateHz)
        assertTrue(knownSrSong.isSampleRateKnown)
        assertEquals(160, knownSrSong.bitrateKbps)
        assertTrue(knownSrSong.isBitrateKnown)

        val unknownSrOption = options[2].copy(sampleRateHz = 0)
        val unknownSrSong = OnlineTrackMapper.toUnifiedSong(
            track = track,
            resolved = ResolvedOnlineStreamResult(
                serviceId = 0,
                providerKey = track.providerKey,
                providerName = track.providerName,
                contentUrl = track.contentUrl,
                title = track.title,
                artist = track.artist,
                artistUrl = null,
                durationMs = track.durationMs,
                artworkUrl = null,
                selectedStream = unknownSrOption,
                availableStreams = listOf(unknownSrOption)
            )
        )
        assertEquals(0, unknownSrSong.sampleRateHz)
        assertFalse("Unknown sample rate must never be fabricated", unknownSrSong.isSampleRateKnown)
    }

    // -------------------------------------------------------------------------
    // 5. Audio Output & DSP Stability: Float32 & PCM16, Sample Rates, EQ On/Off
    // -------------------------------------------------------------------------

    @Test
    fun `SonoraMedia3DspProcessor preserves exact sample rate across 22k to 96k in Float32 and PCM16 without clipping`() {
        val sampleRates = listOf(22_050, 44_100, 48_000, 96_000)
        val encodings = listOf(C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_16BIT)

        for (encoding in encodings) {
            for (sr in sampleRates) {
                val dsp = SonoraDspProcessor()
                // Test both EQ disabled (clean flat pass-through) and EQ enabled (heavy boost)
                for (eqEnabled in listOf(false, true)) {
                    val gains = if (eqEnabled) {
                        FloatArray(15) { idx -> if (idx < 3 || idx > 11) 12f else 4f }
                    } else {
                        FloatArray(15) { 0f }
                    }
                    dsp.updateSnapshot(
                        SonoraDspSnapshot(
                            globalBypass = !eqEnabled,
                            eqEnabled = eqEnabled,
                            eqGainsDb = gains,
                            eqPreampDb = 0f,
                            volumeScale = 1.0f
                        )
                    )

                    val processor = SonoraMedia3DspProcessor(
                        dspProcessor = dsp,
                        onVisualizerFrame = { _, _ -> },
                        onAzimuthChanged = {}
                    )
                    val inFmt = AudioProcessor.AudioFormat(sr, 2, encoding)
                    val outFmt = processor.configure(inFmt)
                    processor.flush()

                    // Must preserve original sample rate (zero resampling!) and requested encoding
                    assertEquals("Sample rate must be preserved without resampling", sr, outFmt.sampleRate)
                    assertEquals(2, outFmt.channelCount)
                    assertEquals(encoding, outFmt.encoding)

                    val frameCount = 1024
                    val bytesPerSample = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2
                    val inBuf = ByteBuffer.allocateDirect(frameCount * 2 * bytesPerSample)
                        .order(ByteOrder.LITTLE_ENDIAN)

                    for (f in 0 until frameCount) {
                        val s = (0.75 * sin(2.0 * PI * 440.0 * f / sr)).toFloat()
                        if (encoding == C.ENCODING_PCM_FLOAT) {
                            inBuf.putFloat(s)
                            inBuf.putFloat(s)
                        } else {
                            val pcm16 = (s * 32767f).toInt().toShort()
                            inBuf.putShort(pcm16)
                            inBuf.putShort(pcm16)
                        }
                    }
                    inBuf.flip()

                    processor.queueInput(inBuf)
                    val outBuf = processor.output
                    assertEquals(frameCount * 2 * bytesPerSample, outBuf.remaining())

                    var maxAbs = 0f
                    var sumSq = 0.0
                    var count = 0
                    while (outBuf.hasRemaining()) {
                        val v = if (encoding == C.ENCODING_PCM_FLOAT) {
                            outBuf.float
                        } else {
                            outBuf.short / 32768f
                        }
                        assertTrue("Output sample must be finite (sr=$sr, enc=$encoding, eq=$eqEnabled)", v.isFinite())
                        assertTrue("Output sample must not exceed [-1, 1] headroom (was $v)", abs(v) <= 1.0001f)
                        maxAbs = maxOf(maxAbs, abs(v))
                        sumSq += (v * v).toDouble()
                        count++
                    }
                    assertTrue("Processed audio must remain audible (sr=$sr, eq=$eqEnabled)", maxAbs > 0.1f)
                    assertTrue("RMS signal energy must be healthy", sumSq / count > 0.01)
                }
            }
        }
    }

    @Test
    fun `SonoraMedia3DspProcessor sanitizes NaN and Inf packets and stays well within real-time CPU budget`() {
        val dsp = SonoraDspProcessor()
        dsp.updateSnapshot(
            SonoraDspSnapshot(
                globalBypass = false,
                eqEnabled = true,
                eqGainsDb = FloatArray(15) { i -> if (i % 2 == 0) 6f else -3f }
            )
        )
        val processor = SonoraMedia3DspProcessor(
            dspProcessor = dsp,
            onVisualizerFrame = { _, _ -> },
            onAzimuthChanged = {}
        )
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        processor.flush()

        // Feed corrupted NaN / Infinity samples
        val corruptBuf = ByteBuffer.allocateDirect(64 * 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 128) {
            corruptBuf.putFloat(
                when (i % 4) {
                    0 -> Float.NaN
                    1 -> Float.POSITIVE_INFINITY
                    2 -> Float.NEGATIVE_INFINITY
                    else -> 0.5f
                }
            )
        }
        corruptBuf.flip()
        processor.queueInput(corruptBuf)
        val safeOut = processor.output
        while (safeOut.hasRemaining()) {
            val v = safeOut.float
            assertTrue("Non-finite input must be sanitized to finite output", v.isFinite())
            assertTrue(abs(v) <= 1f)
        }

        // CPU budget benchmark: process 5 seconds of 48 kHz stereo Float32 audio (240,000 frames)
        val chunkFrames = 2048
        val chunkBuf = ByteBuffer.allocateDirect(chunkFrames * 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (f in 0 until chunkFrames) {
            val s = (0.5 * sin(2.0 * PI * 1000.0 * f / 48_000.0)).toFloat()
            chunkBuf.putFloat(s)
            chunkBuf.putFloat(s)
        }

        val totalChunks = (48_000 * 5) / chunkFrames // ~5 seconds of audio
        val elapsedNs = measureNanoTime {
            repeat(totalChunks) {
                chunkBuf.rewind()
                processor.queueInput(chunkBuf)
                val out = processor.output
                out.position(out.limit())
            }
        }
        val elapsedMs = elapsedNs / 1_000_000L
        assertTrue(
            "Processing 5,000ms of 48kHz stereo Float32 audio with 15-band EQ took ${elapsedMs}ms (must be < 1500ms)",
            elapsedMs < 1_500L
        )
    }

    // -------------------------------------------------------------------------
    // 6. Continuity: Single EQ Chain, Preloaded Track Switching & Clean Cancel
    // -------------------------------------------------------------------------

    @Test
    fun `online playback preserves single active DSP chain and cleans up recovery state on track switch`() = runBlocking {
        val resolver = OnlineStreamResolver(connectivityMonitor)
        val repo = OnlineMusicRepository(
            dao = dao,
            connectivityMonitor = connectivityMonitor,
            searchDataSource = OnlineSearchDataSource(connectivityMonitor),
            streamResolver = resolver
        )
        val audioEngine = SonoraAudioEngine(context)
        val controller = UnifiedPlaybackController(audioEngine, repo)

        val futureSec = (System.currentTimeMillis() / 1000L) + 900L
        val opt = OnlineAudioStreamOption(
            id = "opus_251",
            url = "https://rr1---sn.googlevideo.com/videoplayback?itag=251&expire=$futureSec",
            mimeType = "audio/webm",
            codec = "opus",
            formatName = "WEBMA_OPUS",
            averageBitrateKbps = 160,
            deliveryType = StreamDeliveryType.PROGRESSIVE_HTTP,
            isAudioOnly = true,
            isLossless = false,
            sampleRateHz = 48_000,
            audioChannels = 2
        )

        val song1 = Song(
            id = -901L,
            title = "Short Track",
            artist = "Artist 1",
            album = "YT Music",
            albumId = 901L,
            durationMs = 45_000L,
            uri = Uri.EMPTY,
            dataPath = "https://music.youtube.com/watch?v=shortTrack01",
            mimeType = "audio/webm",
            sizeBytes = 0L,
            isOnline = true,
            sourceType = "ONLINE",
            serviceId = 0,
            providerKey = OnlineMusicProvider.KEY_YOUTUBE_MUSIC,
            providerName = "YT Music",
            contentUrl = "https://music.youtube.com/watch?v=shortTrack01"
        )
        val song2 = song1.copy(
            id = -902L,
            title = "Long Symphony Track",
            durationMs = 1_800_000L, // 30 minutes
            dataPath = "https://music.youtube.com/watch?v=longTrack002",
            contentUrl = "https://music.youtube.com/watch?v=longTrack002"
        )

        resolver.putPreResolvedForTesting(
            ResolvedOnlineStreamResult(
                serviceId = 0,
                providerKey = song1.providerKey,
                providerName = song1.providerName,
                contentUrl = song1.contentUrl,
                title = song1.title,
                artist = song1.artist,
                artistUrl = null,
                durationMs = song1.durationMs,
                artworkUrl = null,
                selectedStream = opt,
                availableStreams = listOf(opt),
                expiresAtMs = (futureSec - 60L) * 1000L
            )
        )
        resolver.putPreResolvedForTesting(
            ResolvedOnlineStreamResult(
                serviceId = 0,
                providerKey = song2.providerKey,
                providerName = song2.providerName,
                contentUrl = song2.contentUrl,
                title = song2.title,
                artist = song2.artist,
                artistUrl = null,
                durationMs = song2.durationMs,
                artworkUrl = null,
                selectedStream = opt,
                availableStreams = listOf(opt),
                expiresAtMs = (futureSec - 60L) * 1000L
            )
        )

        // Start short track, then switch rapidly to 30-min track
        controller.playSong(
            song = song1,
            qualityPreference = AudioQualityPreference.HIGHEST,
            onResolvingStarted = {},
            onPrepared = { _, _, _ -> },
            onCompletion = {},
            onError = { _, _ -> }
        )
        pumpMainLooper(10)

        controller.playSong(
            song = song2,
            qualityPreference = AudioQualityPreference.HIGHEST,
            onResolvingStarted = {},
            onPrepared = { _, _, _ -> },
            onCompletion = {},
            onError = { _, _ -> }
        )
        pumpMainLooper(10)

        // Single adaptive equalizer & active music buffer profile remain healthy without duplicate chains
        assertNotNull(audioEngine.adaptiveEqualizer)
        assertNotNull(audioEngine.activeOnlineBufferProfile)
        assertEquals(song2.contentUrl, controller.currentResolvedStream.value?.contentUrl)

        controller.cancelPendingResolution()
        assertFalse(controller.isWaitingForNetworkRecovery)
        pumpMainLooper(5)
        audioEngine.release()
    }
}
