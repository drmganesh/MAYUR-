package playback

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.model.OnlinePlaybackStage
import data.cache.SonoraMediaCacheManager
import data.online.NetworkConnectivityMonitor
import data.online.NewPipeDownloader
import data.online.NewPipeInitializer
import domain.online.ResolvedOnlineStreamResult
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Manages the single Media3 [ExoPlayer] instance for online audio streaming, next-track playlist staging,
 * adaptive buffering, seeking, speed/pitch, and HTTP error detection.
 */
@OptIn(UnstableApi::class)
class OnlinePlaybackHandler(
    private val context: Context,
    private val onBufferingChanged: (Boolean) -> Unit,
    private val onStageChanged: (OnlinePlaybackStage, String) -> Unit = { _, _ -> },
    private val cacheManager: SonoraMediaCacheManager = SonoraMediaCacheManager.getInstance(context),
    private val onAudioSessionIdChanged: (Int) -> Unit = {},
    private val mayurAudioEngine: com.example.mayureq.dsp.MayurAudioEngine? = null
) {

    private val tag = "OnlinePlaybackHandler"
    private val mainHandler = Handler(Looper.getMainLooper())

    private var exoPlayer: ExoPlayer? = null
    private val streamTokenGenerator = AtomicLong(0L)

    @Volatile
    private var activeStreamToken: Long = 0L

    private var preparedNotifiedForCurrentItem = false

    @Volatile
    private var activeContentUrl: String? = null

    @Volatile
    private var stagedNextContentUrl: String? = null

    @Volatile
    private var stagedNextStreamUrl: String? = null

    @Volatile
    private var stagedNextProviderKey: String = ""

    @Volatile
    private var onPreparedCallback: ((durationMs: Long) -> Unit)? = null

    @Volatile
    private var onCompletionCallback: (() -> Unit)? = null

    @Volatile
    private var onErrorCallback: ((message: String, mayBeExpiredStream: Boolean) -> Unit)? = null

    @Volatile
    private var onAutoTransitionCallback: ((mediaId: String) -> Unit)? = null

    private val perStreamHeaders = ConcurrentHashMap<String, Map<String, String>>()

    @Volatile
    private var activeStreamHeaders: Map<String, String> = emptyMap()

    @Volatile
    private var activeMusicCacheKeyForStream: String? = null

    @Volatile
    var isPrepared: Boolean = false
        private set

    @Volatile
    var isPlaying: Boolean = false
        private set

    @Volatile
    var isBuffering: Boolean = false
        private set

    @Volatile
    var currentStage: OnlinePlaybackStage = OnlinePlaybackStage.IDLE
        private set

    @Volatile
    var cachedDurationMs: Long = 0L
        private set

    @Volatile
    var cachedPositionMs: Long = 0L
        private set

    @Volatile
    var cachedBufferedPositionMs: Long = 0L
        private set

    @Volatile
    var isCurrentItemSeekable: Boolean = true
        private set

    @Volatile
    var isCurrentItemLive: Boolean = false
        private set

    @Volatile
    var audioSessionId: Int = 0
        private set

    @Volatile
    var lastErrorKind: OnlinePlaybackErrorKind? = null
        private set

    @Volatile
    var decodedSampleRateHz: Int = 0
        private set

    @Volatile
    var decodedChannelCount: Int = 0
        private set

    @Volatile
    var decodedBitrateKbps: Int = 0
        private set

    @Volatile
    var decodedCodec: String = ""
        private set

    @Volatile
    var activeBufferProfile: OnlineAudioBufferProfile? = null
        private set

    @Volatile
    private var volumeScale: Float = 1.0f

    private val loadErrorHandlingPolicy = OnlineAudioLoadErrorHandlingPolicy()
    val audioDiagnostics = AudioPlaybackDiagnostics().also { diag ->
        if (mayurAudioEngine != null) {
            diag.dspPerformanceProvider = { mayurAudioEngine.performanceSnapshot() }
        }
    }

    @Volatile
    private var pendingExtractionDurationMs: Long = 0L

    fun recordExtractionDurationMs(durationMs: Long) {
        val safe = durationMs.coerceAtLeast(0L)
        pendingExtractionDurationMs = safe
        audioDiagnostics.recordExtractionDuration(safe)
    }

    fun audioDiagnosticsSnapshot(): AudioPlaybackMetricsSnapshot = audioDiagnostics.currentSnapshot()

    /**
     * Uses [NewPipeDownloader.mediaStreamingClient] (shared ConnectionPool/Dispatcher/CookieJar
     * with `callTimeout = 0`) so warm TLS/HTTP2 sockets are reused without aborting long tracks mid-stream.
     */
    private val upstreamHttpFactory: OkHttpDataSource.Factory by lazy {
        OkHttpDataSource.Factory(NewPipeInitializer.getDownloader().mediaStreamingClient)
            .setUserAgent(NewPipeDownloader.DEFAULT_USER_AGENT)
    }

    /**
     * Stateless per-request wrapper around [upstreamHttpFactory] so Track A and a pre-buffered Track B
     * can maintain independent HTTP headers without mutating global default request properties.
     * Ensures `Accept-Encoding: identity` for reliable HTTP Range seeking and accurate Content-Length.
     */
    private val perStreamDataSourceFactory: DataSource.Factory by lazy {
        DataSource.Factory {
            val delegate = upstreamHttpFactory.createDataSource()
            object : DataSource {
                override fun addTransferListener(transferListener: TransferListener) {
                    delegate.addTransferListener(transferListener)
                }

                override fun open(dataSpec: DataSpec): Long {
                    val key = dataSpec.uri.toString()
                    val customHeaders = perStreamHeaders[key] ?: activeStreamHeaders
                    val mergedHeaders = HashMap<String, String>(customHeaders.size + 1)
                    if (customHeaders.isNotEmpty()) {
                        mergedHeaders.putAll(customHeaders)
                    }
                    if (mergedHeaders.keys.none { it.equals("Accept-Encoding", ignoreCase = true) }) {
                        mergedHeaders["Accept-Encoding"] = "identity"
                    }
                    val finalSpec = dataSpec.withAdditionalHeaders(mergedHeaders)
                    return delegate.open(finalSpec)
                }

                override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                    return delegate.read(buffer, offset, length)
                }

                override fun getUri(): Uri? = delegate.uri

                override fun getResponseHeaders(): MutableMap<String, MutableList<String>> {
                    return delegate.responseHeaders
                }

                override fun close() {
                    delegate.close()
                }
            }
        }
    }

    // Reused MediaSourceFactory pair (read-write vs read-only cache) wired with fast-fail LoadErrorHandlingPolicy
    private val readWriteMediaSourceFactory: DefaultMediaSourceFactory by lazy {
        DefaultMediaSourceFactory(
            cacheManager.createMusicDataSourceFactory(perStreamDataSourceFactory, allowCacheWrite = true)
        ).setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
    }

    private val readOnlyMediaSourceFactory: DefaultMediaSourceFactory by lazy {
        DefaultMediaSourceFactory(
            cacheManager.createMusicDataSourceFactory(perStreamDataSourceFactory, allowCacheWrite = false)
        ).setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
    }

    private fun selectMediaSourceFactory(allowCacheWrite: Boolean): DefaultMediaSourceFactory {
        return if (allowCacheWrite) readWriteMediaSourceFactory else readOnlyMediaSourceFactory
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun updateStage(stage: OnlinePlaybackStage, message: String = stage.defaultMessage) {
        currentStage = stage
        val buffering = stage == OnlinePlaybackStage.RESOLVING_STREAM ||
            stage == OnlinePlaybackStage.PREPARING_PLAYER ||
            stage == OnlinePlaybackStage.BUFFERING_AUDIO
        if (isBuffering != buffering) {
            isBuffering = buffering
            onBufferingChanged(buffering)
        }
        onStageChanged(stage, message)
    }

    private fun detectNetworkQualityTier(appContext: Context): NetworkConnectivityMonitor.NetworkQualityTier {
        return runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return NetworkConnectivityMonitor.NetworkQualityTier.STANDARD
            val active = cm.activeNetwork ?: return NetworkConnectivityMonitor.NetworkQualityTier.OFFLINE
            val caps = cm.getNetworkCapabilities(active)
                ?: return NetworkConnectivityMonitor.NetworkQualityTier.OFFLINE
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                return NetworkConnectivityMonitor.NetworkQualityTier.OFFLINE
            }
            val downstreamKbps = runCatching { caps.linkDownstreamBandwidthKbps }.getOrDefault(0)
            val metered = cm.isActiveNetworkMetered
            val wifiOrEth = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            when {
                downstreamKbps in 1..1500 -> NetworkConnectivityMonitor.NetworkQualityTier.CONSTRAINED
                metered -> NetworkConnectivityMonitor.NetworkQualityTier.CONSTRAINED
                wifiOrEth && (downstreamKbps == 0 || downstreamKbps >= 5000) ->
                    NetworkConnectivityMonitor.NetworkQualityTier.FAST
                else -> NetworkConnectivityMonitor.NetworkQualityTier.STANDARD
            }
        }.getOrDefault(NetworkConnectivityMonitor.NetworkQualityTier.STANDARD)
    }

    private fun buildAdaptiveLoadControl(appContext: Context): DefaultLoadControl {
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = am?.isLowRamDevice == true
        val maxHeapMb = (Runtime.getRuntime().maxMemory() / (1024L * 1024L)).coerceAtLeast(64L)
        val networkTier = detectNetworkQualityTier(appContext)
        val profile = OnlineAudioBufferProfile.compute(
            isLowRam = isLowRam,
            maxHeapMb = maxHeapMb,
            networkTier = networkTier
        )
        activeBufferProfile = profile
        return profile.toLoadControl()
    }

    private fun ensurePlayerCreated(): ExoPlayer {
        exoPlayer?.let { return it }

        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioOutputPlaybackParameters: Boolean
            ): AudioSink {
                // Honor Media3's enableFloatOutput instead of forcing ENCODING_PCM_FLOAT on all API 26+
                // devices, avoiding HAL float->int16 conversion & non-fast-mixer jitter on older OEM/BT stacks.
                // MAYUR's internal DSP pipeline still processes in full Float32/Double64 precision.
                val bufferSizeProvider = DefaultAudioTrackBufferSizeProvider.Builder()
                    .setMinPcmBufferDurationUs(250_000)
                    .setMaxPcmBufferDurationUs(750_000)
                    .setPcmBufferMultiplicationFactor(4)
                    .build()
                val builder = DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParameters)
                    .setAudioTrackBufferSizeProvider(bufferSizeProvider)
                if (mayurAudioEngine != null) {
                    builder.setAudioProcessors(
                        arrayOf(com.example.mayureq.playback.MayurMedia3AudioProcessor(mayurAudioEngine))
                    )
                }
                return builder.build()
            }
        }

        val loadControl = buildAdaptiveLoadControl(context)
        val defaultFactory = selectMediaSourceFactory(cacheManager.shouldAllowMusicCacheWrites())

        val player = ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(defaultFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ false
            )
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        player.volume = volumeScale
        player.addAnalyticsListener(audioDiagnostics)

        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val tokenAtEvent = activeStreamToken
                if (tokenAtEvent == 0L || onErrorCallback == null && playbackState == Player.STATE_IDLE) {
                    if (playbackState == Player.STATE_IDLE) {
                        isPlaying = false
                        isPrepared = false
                        if (isBuffering) {
                            isBuffering = false
                            onBufferingChanged(false)
                        }
                    }
                    return
                }
                when (playbackState) {
                    Player.STATE_BUFFERING -> {
                        if (tokenAtEvent != activeStreamToken) return
                        updateStage(OnlinePlaybackStage.BUFFERING_AUDIO)
                    }

                    Player.STATE_READY -> {
                        if (tokenAtEvent != activeStreamToken) return
                        handleReadyState(player, tokenAtEvent)
                    }

                    Player.STATE_ENDED -> {
                        if (tokenAtEvent != activeStreamToken) return
                        isPlaying = false
                        isPrepared = false
                        stagedNextContentUrl = null
                        stagedNextStreamUrl = null
                        updateStage(OnlinePlaybackStage.IDLE, "")
                        onCompletionCallback?.invoke()
                    }

                    Player.STATE_IDLE -> {
                        isPlaying = false
                        isPrepared = false
                        if (isBuffering) {
                            isBuffering = false
                            onBufferingChanged(false)
                        }
                    }
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || mediaItem == null) return
                val expectedStagedId = stagedNextContentUrl ?: return
                if (mediaItem.mediaId != expectedStagedId) return

                val autoCb = onAutoTransitionCallback ?: return
                val curIdx = player.currentMediaItemIndex
                if (curIdx > 0) {
                    runCatching { player.removeMediaItems(0, curIdx) }
                }
                stagedNextContentUrl = null
                stagedNextStreamUrl = null
                activeContentUrl = expectedStagedId
                activeStreamToken = streamTokenGenerator.incrementAndGet()
                val nextUriKey = mediaItem.localConfiguration?.uri?.toString()
                if (!nextUriKey.isNullOrBlank()) {
                    perStreamHeaders[nextUriKey]?.let { activeStreamHeaders = it }
                }
                val promotedCacheKey = mediaItem.localConfiguration?.customCacheKey
                activeMusicCacheKeyForStream = promotedCacheKey
                cacheManager.setActiveMusicCacheKey(promotedCacheKey)
                preparedNotifiedForCurrentItem = true

                val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                cachedDurationMs = dur
                cachedPositionMs = player.currentPosition.coerceAtLeast(0L)
                cachedBufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L)
                isCurrentItemLive = player.isCurrentMediaItemLive
                isCurrentItemSeekable = player.isCurrentMediaItemSeekable && !player.isCurrentMediaItemLive && dur > 0L
                audioSessionId = player.audioSessionId
                // Do NOT call mayurAudioEngine.onTrackDiscontinuity() from the Main thread on gapless
                // auto-transition: the audio thread may still be draining Track A's tail, causing a click.
                // MayurMedia3AudioProcessor.onFlush() resets filter registers safely on the audio thread
                // whenever Media3 actually flushes (seek, hard track switch, or stop).
                audioDiagnostics.markAudioLoadStarted(
                    streamId = expectedStagedId,
                    bufferProfileTier = activeBufferProfile?.tierLabel.orEmpty(),
                    extractionDurationMs = 0L,
                    providerKey = stagedNextProviderKey
                )
                stagedNextProviderKey = ""
                onAudioSessionIdChanged(player.audioSessionId)

                if (player.playbackState == Player.STATE_READY) {
                    isPrepared = true
                    isPlaying = player.isPlaying
                    updateStage(OnlinePlaybackStage.PLAYING)
                } else {
                    isPrepared = false
                    updateStage(OnlinePlaybackStage.BUFFERING_AUDIO)
                }
                autoCb.invoke(expectedStagedId)
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing && currentStage == OnlinePlaybackStage.BUFFERING_AUDIO && player.playbackState == Player.STATE_READY) {
                    updateStage(OnlinePlaybackStage.PLAYING)
                }
                player.currentPosition.let { pos ->
                    if (pos >= 0L) cachedPositionMs = pos
                }
                player.bufferedPosition.let { buf ->
                    if (buf >= 0L) cachedBufferedPositionMs = buf
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                for (group in tracks.groups) {
                    if (group.type == C.TRACK_TYPE_AUDIO && group.isSelected) {
                        for (i in 0 until group.length) {
                            if (group.isTrackSelected(i)) {
                                val fmt = group.getTrackFormat(i)
                                if (fmt.sampleRate > 0) decodedSampleRateHz = fmt.sampleRate
                                if (fmt.channelCount > 0) decodedChannelCount = fmt.channelCount
                                val bps = fmt.averageBitrate.takeIf { it > 0 } ?: fmt.bitrate
                                if (bps > 0) decodedBitrateKbps = (bps / 1000).coerceAtLeast(1)
                                val codecLabel = fmt.codecs?.takeIf { it.isNotBlank() }
                                    ?: fmt.sampleMimeType?.substringAfter('/')
                                    ?: ""
                                if (codecLabel.isNotBlank()) decodedCodec = codecLabel
                                return
                            }
                        }
                    }
                }
            }

            override fun onAudioSessionIdChanged(newSessionId: Int) {
                audioSessionId = newSessionId
                if (newSessionId != 0) {
                    this@OnlinePlaybackHandler.onAudioSessionIdChanged.invoke(newSessionId)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val tokenAtEvent = activeStreamToken
                if (tokenAtEvent == 0L) return
                isPlaying = false
                isPrepared = false
                val errorCb = onErrorCallback ?: return
                val errorKind = OnlineAudioLoadErrorHandlingPolicy.classifyPlaybackError(error)
                lastErrorKind = errorKind
                if (errorKind == OnlinePlaybackErrorKind.UNSUPPORTED_FORMAT ||
                    errorKind == OnlinePlaybackErrorKind.EXPIRED_OR_FORBIDDEN
                ) {
                    val staleKey = activeMusicCacheKeyForStream
                    if (!staleKey.isNullOrBlank()) {
                        cacheManager.evictMusicCacheKey(staleKey)
                    }
                }
                val expired = errorKind == OnlinePlaybackErrorKind.EXPIRED_OR_FORBIDDEN
                val userMessage = buildFriendlyPlaybackErrorMessage(error, errorKind)
                Log.w(tag, "ExoPlayer playback error (kind=$errorKind): ${error.errorCodeName}", error)
                updateStage(OnlinePlaybackStage.FAILED, userMessage)
                errorCb.invoke(userMessage, expired)
            }
        })

        exoPlayer = player
        return player
    }

    private fun handleReadyState(player: ExoPlayer, tokenAtEvent: Long) {
        if (tokenAtEvent != activeStreamToken) return
        isPrepared = true
        val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        if (dur > 0L) cachedDurationMs = dur
        cachedPositionMs = player.currentPosition.coerceAtLeast(0L)
        cachedBufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L)
        isCurrentItemLive = player.isCurrentMediaItemLive
        isCurrentItemSeekable = player.isCurrentMediaItemSeekable && !player.isCurrentMediaItemLive && cachedDurationMs > 0L
        audioSessionId = player.audioSessionId
        isPlaying = player.isPlaying || player.playWhenReady
        updateStage(OnlinePlaybackStage.PLAYING)
        if (!preparedNotifiedForCurrentItem) {
            preparedNotifiedForCurrentItem = true
            onPreparedCallback?.invoke(cachedDurationMs)
        }
    }

    private fun normalizeHeaders(rawHeaders: Map<String, String>): Map<String, String> {
        val headers = HashMap(rawHeaders)
        if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
            headers["User-Agent"] = NewPipeDownloader.DEFAULT_USER_AGENT
        }
        return headers
    }

    private fun registerHeaders(streamUrl: String, rawHeaders: Map<String, String>): Map<String, String> {
        val headers = normalizeHeaders(rawHeaders)
        perStreamHeaders[streamUrl] = headers
        if (perStreamHeaders.size > 24) {
            val activeUrl = stagedNextStreamUrl
            val iter = perStreamHeaders.keys.iterator()
            while (perStreamHeaders.size > 16 && iter.hasNext()) {
                val k = iter.next()
                if (k != streamUrl && k != activeUrl) {
                    iter.remove()
                }
            }
        }
        return headers
    }

    internal fun buildMediaItem(resolved: ResolvedOnlineStreamResult): MediaItem {
        val stream = resolved.selectedStream
        registerHeaders(stream.url, stream.headers)
        val adaptiveMime = OnlineMediaItemHelper.resolveMedia3MimeType(
            url = stream.url,
            deliveryType = stream.deliveryType,
            mimeType = stream.mimeType
        )
        val builder = MediaItem.Builder()
            .setMediaId(resolved.contentUrl)
            .setUri(stream.url)
        // Only declare MIME type for adaptive manifests (HLS/DASH). Passing a container MIME
        // such as "audio/mpeg" or "audio/ogg" on an HLS URL forces ProgressiveMediaSource and
        // causes UnrecognizedInputFormatException, while leaving progressive streams unset lets
        // Media3 sniff the actual container header accurately.
        if (adaptiveMime != null) {
            builder.setMimeType(adaptiveMime)
        }
        val isAdaptiveManifest = adaptiveMime != null
        val isCacheable = !isAdaptiveManifest && cacheManager.isCachePermitted(
            url = stream.url,
            isLive = resolved.isLive || resolved.durationMs <= 0L,
            hasDrm = false
        )
        if (isCacheable) {
            builder.setCustomCacheKey(
                cacheManager.buildMusicCacheKey(resolved.contentUrl, stream.id)
            )
        }
        return builder.build()
    }

    fun prepareAndPlayStream(
        resolved: ResolvedOnlineStreamResult,
        startPositionMs: Long = 0L,
        speed: Float = 1.0f,
        pitch: Float = 1.0f,
        onPrepared: (durationMs: Long) -> Unit,
        onCompletion: () -> Unit,
        onError: (message: String, mayBeExpiredStream: Boolean) -> Unit,
        onAutoTransitionToNext: ((mediaId: String) -> Unit)? = null
    ) {
        runOnMain {
            val player = ensurePlayerCreated()
            val reqToken = streamTokenGenerator.incrementAndGet()
            activeStreamToken = reqToken

            // Clear old callbacks BEFORE player.stop() so synchronous STATE_IDLE cannot emit stale failures
            onPreparedCallback = null
            onCompletionCallback = null
            onErrorCallback = null
            onAutoTransitionCallback = onAutoTransitionToNext

            preparedNotifiedForCurrentItem = false
            isPrepared = false
            isPlaying = false
            lastErrorKind = null
            decodedSampleRateHz = resolved.selectedStream.sampleRateHz.coerceAtLeast(0)
            decodedChannelCount = resolved.selectedStream.audioChannels.coerceAtLeast(0)
            decodedBitrateKbps = resolved.selectedStream.averageBitrateKbps.coerceAtLeast(0)
            decodedCodec = resolved.selectedStream.codec
            activeContentUrl = resolved.contentUrl
            cachedDurationMs = resolved.durationMs
            cachedPositionMs = startPositionMs.coerceAtLeast(0L)
            cachedBufferedPositionMs = 0L

            audioDiagnostics.markAudioLoadStarted(
                streamId = resolved.contentUrl,
                bufferProfileTier = activeBufferProfile?.tierLabel.orEmpty(),
                extractionDurationMs = pendingExtractionDurationMs,
                providerKey = resolved.providerKey
            )
            pendingExtractionDurationMs = 0L
            updateStage(OnlinePlaybackStage.PREPARING_PLAYER)

            val safeStartPos = startPositionMs.coerceAtLeast(0L)
            val curIdx = player.currentMediaItemIndex
            val nextIdx = curIdx + 1
            val canSeekToStagedNext = safeStartPos == 0L &&
                stagedNextContentUrl == resolved.contentUrl &&
                stagedNextStreamUrl == resolved.selectedStream.url &&
                player.playbackState != Player.STATE_IDLE &&
                nextIdx < player.mediaItemCount &&
                player.getMediaItemAt(nextIdx).mediaId == resolved.contentUrl

            onPreparedCallback = onPrepared
            onCompletionCallback = onCompletion
            onErrorCallback = onError

            // Foreground playback always takes priority over speculative preloading
            cacheManager.cancelBackgroundPreloadsForForegroundPlayback()
            cacheManager.onMusicPlayerStateChanged(isOpen = true)

            if (canSeekToStagedNext) {
                stagedNextContentUrl = null
                stagedNextStreamUrl = null
                activeStreamHeaders = registerHeaders(resolved.selectedStream.url, resolved.selectedStream.headers)
                val nextKey = runCatching { player.getMediaItemAt(nextIdx).localConfiguration?.customCacheKey }.getOrNull()
                activeMusicCacheKeyForStream = nextKey
                cacheManager.setActiveMusicCacheKey(nextKey)
                player.seekToNextMediaItem()
                val newCurIdx = player.currentMediaItemIndex
                if (newCurIdx > 0) {
                    runCatching { player.removeMediaItems(0, newCurIdx) }
                }
                player.playbackParameters = PlaybackParameters(
                    speed.coerceIn(0.5f, 2.0f),
                    pitch.coerceIn(0.5f, 2.0f)
                )
                player.playWhenReady = true
                player.play()

                if (player.playbackState == Player.STATE_READY) {
                    handleReadyState(player, reqToken)
                } else {
                    updateStage(OnlinePlaybackStage.BUFFERING_AUDIO)
                }
                Log.d(tag, "Instant staged handoff for ${resolved.title}")
                return@runOnMain
            }

            stagedNextContentUrl = null
            stagedNextStreamUrl = null
            activeStreamHeaders = registerHeaders(resolved.selectedStream.url, resolved.selectedStream.headers)
            val mediaItem = buildMediaItem(resolved)
            val cacheKey = mediaItem.localConfiguration?.customCacheKey
            activeMusicCacheKeyForStream = cacheKey
            cacheManager.setActiveMusicCacheKey(cacheKey)

            // Evaluate Cache Music policy freshly on every new track load so toggling OFF stops new writes immediately
            val allowCacheWrite = cacheKey != null && cacheManager.shouldAllowMusicCacheWrites()
            val mediaSourceFactory = selectMediaSourceFactory(allowCacheWrite)

            player.stop()
            player.clearMediaItems()
            player.setMediaSource(mediaSourceFactory.createMediaSource(mediaItem), safeStartPos)
            player.playbackParameters = PlaybackParameters(
                speed.coerceIn(0.5f, 2.0f),
                pitch.coerceIn(0.5f, 2.0f)
            )
            player.prepare()
            player.playWhenReady = true
            player.play()
        }
    }

    /**
     * Stages a pre-resolved next track into the single [ExoPlayer] playlist right after the currently
     * playing track without interrupting active playback, letting Media3 pre-buffer it ahead of time.
     */
    fun stageNextStream(resolvedNext: ResolvedOnlineStreamResult) {
        runOnMain {
            val player = exoPlayer ?: return@runOnMain
            if (activeContentUrl == null || activeContentUrl == resolvedNext.contentUrl) return@runOnMain
            if (player.playbackState == Player.STATE_IDLE || player.mediaItemCount == 0) return@runOnMain

            val curIdx = player.currentMediaItemIndex.coerceAtLeast(0)
            val existingNextIdx = curIdx + 1
            if (stagedNextContentUrl == resolvedNext.contentUrl &&
                stagedNextStreamUrl == resolvedNext.selectedStream.url &&
                existingNextIdx < player.mediaItemCount &&
                player.getMediaItemAt(existingNextIdx).mediaId == resolvedNext.contentUrl
            ) {
                return@runOnMain
            }

            val nextItem = buildMediaItem(resolvedNext)
            val allowCacheWrite = nextItem.localConfiguration?.customCacheKey != null &&
                cacheManager.shouldAllowMusicCacheWrites()
            val mediaSourceFactory = selectMediaSourceFactory(allowCacheWrite)
            if (existingNextIdx < player.mediaItemCount) {
                player.removeMediaItems(existingNextIdx, player.mediaItemCount)
            }
            player.addMediaSource(mediaSourceFactory.createMediaSource(nextItem))
            stagedNextContentUrl = resolvedNext.contentUrl
            stagedNextStreamUrl = resolvedNext.selectedStream.url
            stagedNextProviderKey = resolvedNext.providerKey
            Log.d(tag, "Staged next stream into single ExoPlayer queue: ${resolvedNext.title}")
        }
    }

    /**
     * Preloads a small bounded audio window of an upcoming resolved track into Media3 Music SimpleCache,
     * honoring network conditions, Data Saver, low storage, and the Preload Upcoming Media toggle.
     */
    fun preloadNextTrackWindow(resolvedNext: ResolvedOnlineStreamResult) {
        val stream = resolvedNext.selectedStream
        if (OnlineMediaItemHelper.isAdaptiveManifestStream(stream.url, stream.deliveryType, stream.mimeType)) {
            return
        }
        if (!cacheManager.isCachePermitted(stream.url, isLive = resolvedNext.isLive || resolvedNext.durationMs <= 0L)) {
            return
        }
        registerHeaders(stream.url, stream.headers)
        val key = cacheManager.buildMusicCacheKey(resolvedNext.contentUrl, stream.id)
        cacheManager.preloadMusicWindow(
            cacheKey = key,
            streamUrl = stream.url,
            headers = stream.headers,
            upstreamFactory = perStreamDataSourceFactory
        )
    }

    fun clearStagedNextStream() {
        runOnMain {
            val player = exoPlayer ?: return@runOnMain
            stagedNextContentUrl = null
            stagedNextStreamUrl = null
            val nextIdx = player.currentMediaItemIndex.coerceAtLeast(0) + 1
            if (nextIdx < player.mediaItemCount) {
                runCatching { player.removeMediaItems(nextIdx, player.mediaItemCount) }
            }
        }
    }

    fun isNextStreamStaged(contentUrl: String): Boolean {
        return contentUrl.isNotBlank() && stagedNextContentUrl == contentUrl
    }

    fun play() {
        runOnMain {
            val player = exoPlayer ?: return@runOnMain
            if (!isPrepared) return@runOnMain
            player.playWhenReady = true
            player.play()
            isPlaying = true
            if (currentStage != OnlinePlaybackStage.BUFFERING_AUDIO) {
                updateStage(OnlinePlaybackStage.PLAYING)
            }
        }
    }

    fun pause() {
        runOnMain {
            val player = exoPlayer ?: return@runOnMain
            player.playWhenReady = false
            player.pause()
            isPlaying = false
        }
    }

    fun seekTo(positionMs: Long) {
        if (!isCurrentItemSeekable || isCurrentItemLive) return
        val maxDur = cachedDurationMs
        val safe = if (maxDur > 0L) positionMs.coerceIn(0L, maxDur) else positionMs.coerceAtLeast(0L)
        cachedPositionMs = safe
        runOnMain {
            val player = exoPlayer ?: return@runOnMain
            if (isPrepared && player.isCurrentMediaItemSeekable && !player.isCurrentMediaItemLive) {
                player.seekTo(safe)
            }
        }
    }

    fun setVolume(volume: Float) {
        val safe = (if (volume.isFinite()) volume else 1.0f).coerceIn(0f, 1f)
        volumeScale = safe
        runOnMain {
            exoPlayer?.volume = safe
        }
    }

    fun setPlaybackSpeed(speed: Float, pitch: Float = 1.0f) {
        val s = speed.coerceIn(0.5f, 2.0f)
        val p = pitch.coerceIn(0.5f, 2.0f)
        runOnMain {
            exoPlayer?.playbackParameters = PlaybackParameters(s, p)
        }
    }

    fun refreshPositionSnapshot(): Long {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            exoPlayer?.let { p ->
                if (isPrepared) {
                    cachedPositionMs = p.currentPosition.coerceAtLeast(0L)
                    cachedBufferedPositionMs = p.bufferedPosition.coerceAtLeast(0L)
                    val dur = p.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                    if (dur > 0L) cachedDurationMs = dur
                    isCurrentItemLive = p.isCurrentMediaItemLive
                    isCurrentItemSeekable = p.isCurrentMediaItemSeekable && !p.isCurrentMediaItemLive && cachedDurationMs > 0L
                }
            }
        } else {
            mainHandler.post {
                exoPlayer?.let { p ->
                    if (isPrepared) {
                        cachedPositionMs = p.currentPosition.coerceAtLeast(0L)
                        cachedBufferedPositionMs = p.bufferedPosition.coerceAtLeast(0L)
                        val dur = p.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                        if (dur > 0L) cachedDurationMs = dur
                        isCurrentItemLive = p.isCurrentMediaItemLive
                        isCurrentItemSeekable = p.isCurrentMediaItemSeekable && !p.isCurrentMediaItemLive && cachedDurationMs > 0L
                    }
                }
            }
        }
        return cachedPositionMs
    }

    fun stop() {
        activeStreamToken = 0L
        activeContentUrl = null
        stagedNextContentUrl = null
        stagedNextStreamUrl = null
        activeStreamHeaders = emptyMap()
        activeMusicCacheKeyForStream = null
        isPlaying = false
        isPrepared = false
        preparedNotifiedForCurrentItem = false
        onPreparedCallback = null
        onCompletionCallback = null
        onErrorCallback = null
        onAutoTransitionCallback = null
        cacheManager.setActiveMusicCacheKey(null)
        cacheManager.onMusicPlayerStateChanged(isOpen = false)
        updateStage(OnlinePlaybackStage.IDLE, "")
        runOnMain {
            exoPlayer?.apply {
                playWhenReady = false
                stop()
                clearMediaItems()
            }
        }
    }

    fun release() {
        stop()
        perStreamHeaders.clear()
        runOnMain {
            exoPlayer?.release()
            exoPlayer = null
        }
    }

    private fun buildFriendlyPlaybackErrorMessage(
        error: PlaybackException,
        kind: OnlinePlaybackErrorKind
    ): String {
        return when (kind) {
            OnlinePlaybackErrorKind.EXPIRED_OR_FORBIDDEN ->
                "Stream link expired. Switching format or refreshing..."
            OnlinePlaybackErrorKind.TRANSIENT_NETWORK ->
                "Network connection interrupted while streaming."
            OnlinePlaybackErrorKind.UNSUPPORTED_FORMAT ->
                "Audio stream format is unsupported on this device."
            OnlinePlaybackErrorKind.OTHER ->
                error.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "Online playback failed (${error.errorCodeName})."
        }
    }
}
