package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import com.example.model.OnlinePlaybackStage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Central MAYUR playback engine managing local PCM playback ([PcmTrackPlayer]),
 * online streaming playback ([playback.OnlinePlaybackHandler]), and [MediaPlayer] fallback.
 */
class SonoraAudioEngine(private val context: Context) {

    private val tag = "SonoraAudioEngine"
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager

    private val cacheManager = data.cache.SonoraMediaCacheManager.getInstance(context)
    val mayurEqController = com.example.mayureq.MayurEqHost.getInstance(context)
    val mayurEqEngine = mayurEqController.engine

    private val pcmPlayer = PcmTrackPlayer(
        context = context,
        onVisualizerFrame = { fft, wave ->
            _visualizerFrequencies.value = fft
            _waveformSamples.value = wave
            lastRealTelemetryMs = System.currentTimeMillis()
        },
        onAudioSessionChanged = { newSessionId ->
            if (!usingFallbackPlayer && newSessionId != 0) {
                currentSessionId = newSessionId
                mayurEqEngine.onSessionChanged(newSessionId, "Local PCM (Float32 DSP)")
            }
        },
        mayurAudioEngine = mayurEqEngine
    )

    private val onlinePlaybackHandler = playback.OnlinePlaybackHandler(
        context = context,
        onBufferingChanged = { buffering ->
            if (usingOnlinePlayer) _isBuffering.value = buffering
        },
        onStageChanged = { stage, msg ->
            if (usingOnlinePlayer) {
                _playbackStage.value = stage
                _statusMessage.value = msg
            }
        },
        onAudioSessionIdChanged = { newSessionId ->
            if (usingOnlinePlayer && newSessionId != 0) {
                currentSessionId = newSessionId
                mayurEqEngine.onSessionChanged(
                    sessionId = newSessionId,
                    backend = "Media3 ExoPlayer (Float32 DSP)",
                    sampleRateHz = onlineDecodedSampleRateHz.takeIf { it > 0 },
                    channelCount = onlineDecodedChannelCount.takeIf { it > 0 }
                )
            }
        },
        mayurAudioEngine = mayurEqEngine
    )

    private var fallbackMediaPlayer: MediaPlayer? = null
    private var usingFallbackPlayer: Boolean = false
    private var usingOnlinePlayer: Boolean = false

    private val _isBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

    private val _playbackStage = MutableStateFlow(OnlinePlaybackStage.IDLE)
    val playbackStage: StateFlow<OnlinePlaybackStage> = _playbackStage.asStateFlow()

    private val _statusMessage = MutableStateFlow("")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    val bufferedPositionMs: Long
        get() = if (usingOnlinePlayer) onlinePlaybackHandler.cachedBufferedPositionMs else 0L

    val lastOnlineErrorKind: playback.OnlinePlaybackErrorKind?
        get() = if (usingOnlinePlayer) onlinePlaybackHandler.lastErrorKind else null

    val onlineDecodedSampleRateHz: Int
        get() = if (usingOnlinePlayer) onlinePlaybackHandler.decodedSampleRateHz else 0

    val onlineDecodedChannelCount: Int
        get() = if (usingOnlinePlayer) onlinePlaybackHandler.decodedChannelCount else 0

    val onlineDecodedBitrateKbps: Int
        get() = if (usingOnlinePlayer) onlinePlaybackHandler.decodedBitrateKbps else 0

    val onlineDecodedCodec: String
        get() = if (usingOnlinePlayer) onlinePlaybackHandler.decodedCodec else ""

    val activeOnlineBufferProfile: playback.OnlineAudioBufferProfile?
        get() = onlinePlaybackHandler.activeBufferProfile

    val audioPlaybackDiagnosticsSnapshot: playback.AudioPlaybackMetricsSnapshot
        get() = onlinePlaybackHandler.audioDiagnosticsSnapshot()

    val offlinePlaybackDiagnosticsSnapshot: playback.OfflineAudioPlaybackSnapshot
        get() = pcmPlayer.offlineDiagnostics.currentSnapshot()

    fun recordOnlineExtractionDurationMs(durationMs: Long) {
        onlinePlaybackHandler.recordExtractionDurationMs(durationMs)
    }

    @Volatile
    private var lastRealTelemetryMs: Long = 0L

    @Volatile
    private var _isPreparedState: Boolean = false
    val isPrepared: Boolean
        get() = when {
            usingOnlinePlayer -> onlinePlaybackHandler.isPrepared
            usingFallbackPlayer -> _isPreparedState
            else -> pcmPlayer.isPrepared
        }

    @Volatile
    private var _isPlayingState: Boolean = false
    val isPlaying: Boolean
        get() = when {
            usingOnlinePlayer -> onlinePlaybackHandler.isPlaying
            usingFallbackPlayer -> _isPlayingState
            else -> pcmPlayer.isPlaying
        }

    @Volatile
    private var cachedDurationMs: Long = 0L
    val duration: Long
        get() = when {
            usingOnlinePlayer -> onlinePlaybackHandler.cachedDurationMs.coerceAtLeast(cachedDurationMs)
            usingFallbackPlayer -> cachedDurationMs
            else -> pcmPlayer.durationMs.coerceAtLeast(cachedDurationMs)
        }

    val isCurrentTrackLive: Boolean
        get() = usingOnlinePlayer && onlinePlaybackHandler.isCurrentItemLive

    val isCurrentTrackSeekable: Boolean
        get() = when {
            usingOnlinePlayer -> onlinePlaybackHandler.isCurrentItemSeekable && !onlinePlaybackHandler.isCurrentItemLive && duration > 0L
            else -> duration > 0L
        }

    @Volatile
    private var cachedPositionMs: Long = 0L
    val currentPosition: Long
        get() = when {
            usingOnlinePlayer -> onlinePlaybackHandler.refreshPositionSnapshot().also { cachedPositionMs = it }
            usingFallbackPlayer -> {
                if (_isPreparedState && fallbackMediaPlayer != null) {
                    try {
                        fallbackMediaPlayer?.currentPosition?.toLong()?.also { cachedPositionMs = it } ?: cachedPositionMs
                    } catch (_: Exception) {
                        cachedPositionMs
                    }
                } else cachedPositionMs
            }
            else -> pcmPlayer.currentPositionMs.also { cachedPositionMs = it }
        }

    private val _visualizerFrequencies = MutableStateFlow(FloatArray(32) { 0f })
    val visualizerFrequencies: StateFlow<FloatArray> = _visualizerFrequencies.asStateFlow()

    private val _waveformSamples = MutableStateFlow(FloatArray(64) { 0f })
    val waveformSamples: StateFlow<FloatArray> = _waveformSamples.asStateFlow()

    private val _isTwsConnected = MutableStateFlow(false)
    val isTwsConnected: StateFlow<Boolean> = _isTwsConnected.asStateFlow()

    private val _isHeadphoneConnected = MutableStateFlow(false)
    val isHeadphoneConnected: StateFlow<Boolean> = _isHeadphoneConnected.asStateFlow()

    private val _connectedAudioDeviceName = MutableStateFlow("Phone Speaker")
    val connectedAudioDeviceName: StateFlow<String> = _connectedAudioDeviceName.asStateFlow()

    private var audioDeviceCallback: Any? = null
    private var currentSessionId = 0
    private var currentPlaybackSpeed = 1.0f
    val playbackSpeed: Float get() = currentPlaybackSpeed

    private var crossfadeJob: Job? = null
    @Volatile
    private var currentVolumeScale = 1.0f
    @Volatile
    internal var focusDuckScale = 1.0f
        private set
    @Volatile
    internal var sleepTimerFadeScale = 1.0f
        private set
    private var visualizerDecayJob: Job? = null
    @Volatile
    private var playbackRequestGeneration = 0L

    init {
        setupAudioDeviceDetection()
        applyVolumeScale()
        startVisualizerDecayLoop()
    }

    private fun applyVolumeScale() {
        val vol = (currentVolumeScale * focusDuckScale * sleepTimerFadeScale).coerceIn(0f, 1f)
        pcmPlayer.setVolume(vol)
        onlinePlaybackHandler.setVolume(vol)
        if (usingFallbackPlayer) applyFallbackVolume()
    }

    fun setFocusDuckScale(scale: Float) {
        val target = (if (scale.isFinite()) scale else 1.0f).coerceIn(0.15f, 1.0f)
        if (abs(focusDuckScale - target) < 0.01f) return
        focusDuckScale = target
        applyVolumeScale()
    }

    fun setSleepTimerFadeScale(scale: Float) {
        val target = (if (scale.isFinite()) scale else 1.0f).coerceIn(0.0f, 1.0f)
        if (abs(sleepTimerFadeScale - target) < 0.002f && target != 0f && target != 1f) return
        sleepTimerFadeScale = target
        applyVolumeScale()
    }

    private fun setupAudioDeviceDetection() {
        checkCurrentAudioDevices()
        val manager = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val callback = object : AudioDeviceCallback() {
                    override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                        checkCurrentAudioDevices()
                        onAudioRoutingChanged()
                    }

                    override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                        checkCurrentAudioDevices()
                        onAudioRoutingChanged()
                    }
                }
                audioDeviceCallback = callback
                manager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
            } catch (e: Throwable) {
                Log.w(tag, "AudioDeviceCallback registration failed: ${e.message}")
            }
        }
    }

    fun checkCurrentAudioDevices() {
        val manager = audioManager
        if (manager == null) {
            _isTwsConnected.value = false
            _isHeadphoneConnected.value = false
            _connectedAudioDeviceName.value = "Phone Speaker"
            return
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val devices = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                var isBluetooth = false
                var isHeadphone = false
                var devName = "Phone Speaker"

                for (dev in devices) {
                    when (dev.type) {
                        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> {
                            isBluetooth = true
                            isHeadphone = true
                            devName = dev.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Bluetooth Headphones"
                            break
                        }
                        AudioDeviceInfo.TYPE_WIRED_HEADSET,
                        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> {
                            isHeadphone = true
                            devName = dev.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Wired Headphones"
                        }
                        AudioDeviceInfo.TYPE_USB_HEADSET,
                        AudioDeviceInfo.TYPE_USB_DEVICE -> {
                            isHeadphone = true
                            devName = dev.productName?.toString()?.takeIf { it.isNotBlank() } ?: "USB-C Headphones"
                        }
                        AudioDeviceInfo.TYPE_HEARING_AID -> {
                            isHeadphone = true
                            devName = dev.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Hearing Aid"
                        }
                        else -> {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                if (dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                                    dev.type == AudioDeviceInfo.TYPE_BLE_BROADCAST) {
                                    isBluetooth = true
                                    isHeadphone = true
                                    devName = dev.productName?.toString()?.takeIf { it.isNotBlank() } ?: "BLE Headphones"
                                    break
                                }
                                if (dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER) {
                                    isBluetooth = true
                                    devName = dev.productName?.toString()?.takeIf { it.isNotBlank() } ?: "BLE Speaker"
                                }
                            }
                        }
                    }
                }
                _isTwsConnected.value = isBluetooth
                _isHeadphoneConnected.value = isHeadphone
                _connectedAudioDeviceName.value = devName
                mayurEqEngine.onOutputRouteChanged(devName)
            }
        } catch (e: Throwable) {
            Log.w(tag, "Audio device query failed: ${e.message}")
        }
    }

    fun onAudioRoutingChanged() {
        scope.launch {
            checkCurrentAudioDevices()
            applyVolumeScale()
            delay(150)
            checkCurrentAudioDevices()
            applyVolumeScale()
        }
    }

    fun getAudioSessionId(): Int = currentSessionId

    fun prepareAndPlay(
        uri: Uri,
        fallbackPath: String? = null,
        onPrepared: () -> Unit,
        onCompletion: () -> Unit,
        onError: (String) -> Unit
    ) {
        val reqGen = ++playbackRequestGeneration
        var preparedDispatched = false
        val dispatchPreparedOnce = {
            if (!preparedDispatched && reqGen == playbackRequestGeneration) {
                preparedDispatched = true
                onPrepared()
            }
        }

        crossfadeJob?.cancel()
        crossfadeJob = null
        currentVolumeScale = 1.0f
        focusDuckScale = 1.0f
        applyVolumeScale()

        stopFallbackMediaPlayer()
        onlinePlaybackHandler.stop()
        cacheManager.onMusicPlayerStateChanged(isOpen = true)
        usingFallbackPlayer = false
        usingOnlinePlayer = false
        _isBuffering.value = false
        _playbackStage.value = OnlinePlaybackStage.IDLE
        _statusMessage.value = ""
        _isPreparedState = false
        _isPlayingState = false
        cachedPositionMs = 0L

        pcmPlayer.prepareAndPlay(
            uri = uri,
            fallbackPath = fallbackPath,
            initialSpeed = currentPlaybackSpeed,
            onPrepared = { sessionId, durMs ->
                if (reqGen != playbackRequestGeneration) return@prepareAndPlay
                usingFallbackPlayer = false
                currentSessionId = sessionId
                cachedDurationMs = durMs
                _isPreparedState = true
                _isPlayingState = true
                _playbackStage.value = OnlinePlaybackStage.PLAYING
                _statusMessage.value = OnlinePlaybackStage.PLAYING.defaultMessage
                dispatchPreparedOnce()
            },
            onCompletion = {
                if (reqGen != playbackRequestGeneration) return@prepareAndPlay
                _isPreparedState = false
                _isPlayingState = false
                _playbackStage.value = OnlinePlaybackStage.IDLE
                _statusMessage.value = ""
                onCompletion()
            },
            onFallbackRequired = { resumePositionMs, reason ->
                if (reqGen != playbackRequestGeneration) return@prepareAndPlay
                Log.w(tag, "Switching to MediaPlayer fallback at ${resumePositionMs}ms: $reason")
                prepareFallbackMediaPlayer(
                    requestGeneration = reqGen,
                    uri = uri,
                    fallbackPath = fallbackPath,
                    startPositionMs = resumePositionMs,
                    onPrepared = dispatchPreparedOnce,
                    onCompletion = onCompletion,
                    onError = onError
                )
            }
        )
    }

    fun prepareAndPlayOnlineStream(
        resolved: domain.online.ResolvedOnlineStreamResult,
        startPositionMs: Long = 0L,
        onPrepared: (durationMs: Long) -> Unit,
        onCompletion: () -> Unit,
        onError: (message: String, mayBeExpiredStream: Boolean) -> Unit,
        onAutoTransitionToNext: ((mediaId: String) -> Unit)? = null
    ) {
        val reqGen = ++playbackRequestGeneration
        crossfadeJob?.cancel()
        crossfadeJob = null
        currentVolumeScale = 1.0f
        focusDuckScale = 1.0f
        applyVolumeScale()

        pcmPlayer.stop()
        stopFallbackMediaPlayer()
        usingFallbackPlayer = false
        usingOnlinePlayer = true
        _isPreparedState = false
        _isPlayingState = false
        _isBuffering.value = true
        _playbackStage.value = OnlinePlaybackStage.PREPARING_PLAYER
        _statusMessage.value = OnlinePlaybackStage.PREPARING_PLAYER.defaultMessage
        cachedPositionMs = startPositionMs.coerceAtLeast(0L)
        cachedDurationMs = resolved.durationMs

        onlinePlaybackHandler.prepareAndPlayStream(
            resolved = resolved,
            startPositionMs = startPositionMs,
            speed = currentPlaybackSpeed,
            pitch = 1.0f,
            onPrepared = { dur ->
                if (reqGen != playbackRequestGeneration) return@prepareAndPlayStream
                cachedDurationMs = dur.coerceAtLeast(resolved.durationMs)
                _isPreparedState = true
                _isPlayingState = true
                _isBuffering.value = false
                _playbackStage.value = OnlinePlaybackStage.PLAYING
                _statusMessage.value = OnlinePlaybackStage.PLAYING.defaultMessage
                val sid = onlinePlaybackHandler.audioSessionId
                if (sid != 0) currentSessionId = sid
                onPrepared(cachedDurationMs)
            },
            onCompletion = {
                if (reqGen != playbackRequestGeneration) return@prepareAndPlayStream
                _isPreparedState = false
                _isPlayingState = false
                _isBuffering.value = false
                _playbackStage.value = OnlinePlaybackStage.IDLE
                _statusMessage.value = ""
                onCompletion()
            },
            onError = { msg, mayBeExpired ->
                if (reqGen != playbackRequestGeneration) return@prepareAndPlayStream
                _isPreparedState = false
                _isPlayingState = false
                _isBuffering.value = false
                _playbackStage.value = OnlinePlaybackStage.FAILED
                _statusMessage.value = msg
                onError(msg, mayBeExpired)
            },
            onAutoTransitionToNext = { mediaId ->
                if (reqGen != playbackRequestGeneration) return@prepareAndPlayStream
                cachedDurationMs = onlinePlaybackHandler.cachedDurationMs
                cachedPositionMs = onlinePlaybackHandler.cachedPositionMs
                _isPreparedState = onlinePlaybackHandler.isPrepared
                _isPlayingState = onlinePlaybackHandler.isPlaying
                _isBuffering.value = onlinePlaybackHandler.isBuffering
                _playbackStage.value = onlinePlaybackHandler.currentStage
                _statusMessage.value = onlinePlaybackHandler.currentStage.defaultMessage
                val sid = onlinePlaybackHandler.audioSessionId
                if (sid != 0) currentSessionId = sid
                onAutoTransitionToNext?.invoke(mediaId)
            }
        )
    }

    fun stageNextOnlineStream(resolvedNext: domain.online.ResolvedOnlineStreamResult) {
        if (!usingOnlinePlayer) return
        onlinePlaybackHandler.stageNextStream(resolvedNext)
    }

    fun preloadNextOnlineTrackWindow(resolvedNext: domain.online.ResolvedOnlineStreamResult) {
        onlinePlaybackHandler.preloadNextTrackWindow(resolvedNext)
    }

    fun clearStagedNextOnlineStream() {
        onlinePlaybackHandler.clearStagedNextStream()
    }

    fun isNextOnlineStreamStaged(contentUrl: String): Boolean =
        onlinePlaybackHandler.isNextStreamStaged(contentUrl)

    private fun prepareFallbackMediaPlayer(
        requestGeneration: Long,
        uri: Uri,
        fallbackPath: String?,
        startPositionMs: Long,
        onPrepared: () -> Unit,
        onCompletion: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (requestGeneration != playbackRequestGeneration) return
        usingFallbackPlayer = true
        stopFallbackMediaPlayer()

        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setWakeMode(context, android.os.PowerManager.PARTIAL_WAKE_LOCK)

                try {
                    setDataSource(context, uri)
                } catch (uriErr: Throwable) {
                    val altPath = fallbackPath?.takeIf { it.isNotBlank() }
                        ?: if (uri.scheme.equals("file", ignoreCase = true)) uri.path else null
                    if (altPath != null) setDataSource(altPath) else throw uriErr
                }

                setOnPreparedListener { preparedMp ->
                    if (requestGeneration != playbackRequestGeneration) {
                        try { preparedMp.release() } catch (_: Throwable) {}
                        return@setOnPreparedListener
                    }
                    _isPreparedState = true
                    cachedDurationMs = try { preparedMp.duration.toLong().coerceAtLeast(0L) } catch (_: Exception) { 0L }
                    currentSessionId = preparedMp.audioSessionId

                    applyFallbackVolume()

                    if (startPositionMs > 0L) {
                        try {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                preparedMp.seekTo(startPositionMs, MediaPlayer.SEEK_CLOSEST)
                            } else {
                                preparedMp.seekTo(startPositionMs.toInt())
                            }
                        } catch (_: Throwable) {}
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && currentPlaybackSpeed != 1.0f) {
                        try {
                            val params = preparedMp.playbackParams ?: android.media.PlaybackParams()
                            params.speed = currentPlaybackSpeed.coerceIn(0.5f, 2.0f)
                            preparedMp.playbackParams = params
                        } catch (e: Throwable) {
                            Log.w(tag, "Fallback playback speed warning: ${e.message}")
                        }
                    }

                    try {
                        preparedMp.start()
                        _isPlayingState = true
                    } catch (e: Exception) {
                        _isPlayingState = false
                        Log.e(tag, "Fallback start error", e)
                    }
                    onPrepared()
                }

                setOnCompletionListener {
                    if (requestGeneration != playbackRequestGeneration) return@setOnCompletionListener
                    _isPreparedState = false
                    _isPlayingState = false
                    onCompletion()
                }

                setOnErrorListener { _, what, extra ->
                    if (requestGeneration != playbackRequestGeneration) return@setOnErrorListener true
                    Log.w(tag, "Fallback MediaPlayer error: what=$what, extra=$extra")
                    _isPreparedState = false
                    _isPlayingState = false
                    onError("Playback error ($what, $extra)")
                    true
                }

                prepareAsync()
            }
            fallbackMediaPlayer = mp
        } catch (e: Exception) {
            Log.e(tag, "Fallback MediaPlayer setup failed", e)
            _isPreparedState = false
            _isPlayingState = false
            onError(e.message ?: "Failed to play audio")
        }
    }

    private fun stopFallbackMediaPlayer() {
        try {
            fallbackMediaPlayer?.release()
        } catch (_: Throwable) {}
        fallbackMediaPlayer = null
    }

    fun play() {
        when {
            usingOnlinePlayer -> {
                if (!onlinePlaybackHandler.isPrepared) return
                onlinePlaybackHandler.play()
                _isPlayingState = true
            }
            usingFallbackPlayer -> {
                if (!_isPreparedState) return
                try {
                    fallbackMediaPlayer?.start()
                    _isPlayingState = true
                } catch (e: Exception) {
                    _isPlayingState = false
                    Log.e(tag, "Play error", e)
                }
            }
            else -> {
                if (!pcmPlayer.isPrepared) return
                pcmPlayer.play()
                _isPlayingState = true
            }
        }
    }

    fun pause() {
        when {
            usingOnlinePlayer -> {
                onlinePlaybackHandler.pause()
                _isPlayingState = false
            }
            usingFallbackPlayer -> {
                if (!_isPreparedState) return
                try {
                    fallbackMediaPlayer?.pause()
                    _isPlayingState = false
                } catch (e: Exception) {
                    Log.e(tag, "Pause error", e)
                }
            }
            else -> {
                if (!pcmPlayer.isPrepared) return
                pcmPlayer.pause()
                _isPlayingState = false
            }
        }
    }

    fun stopPlayback() {
        cachedPositionMs = currentPosition
        _isPlayingState = false
        runCatching { onlinePlaybackHandler.stop() }
        runCatching {
            if (usingFallbackPlayer) fallbackMediaPlayer?.pause()
            else if (pcmPlayer.isPrepared) pcmPlayer.pause()
        }
    }

    fun seekTo(positionMs: Long) {
        if (usingOnlinePlayer && (!onlinePlaybackHandler.isCurrentItemSeekable || onlinePlaybackHandler.isCurrentItemLive)) return
        val maxDur = duration
        val clamped = if (maxDur > 0L) positionMs.coerceIn(0L, maxDur) else positionMs.coerceAtLeast(0L)
        cachedPositionMs = clamped
        when {
            usingOnlinePlayer -> onlinePlaybackHandler.seekTo(clamped)
            usingFallbackPlayer -> {
                if (!_isPreparedState) return
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        fallbackMediaPlayer?.seekTo(clamped, MediaPlayer.SEEK_CLOSEST)
                    } else {
                        fallbackMediaPlayer?.seekTo(clamped.toInt())
                    }
                } catch (e: Exception) {
                    Log.e(tag, "Seek error", e)
                }
            }
            else -> pcmPlayer.seekTo(clamped)
        }
    }

    fun crossfadeOut(fadeDurationMs: Long, onFadedOut: () -> Unit) {
        crossfadeJob?.cancel()
        if (fadeDurationMs <= 0 || !isPlaying) {
            currentVolumeScale = 1.0f
            applyVolumeScale()
            onFadedOut()
            return
        }
        crossfadeJob = scope.launch {
            val steps = 20
            val stepDelay = (fadeDurationMs / steps).coerceAtLeast(10L)
            for (i in steps downTo 0) {
                currentVolumeScale = (i.toFloat() / steps.toFloat()).coerceIn(0f, 1f)
                applyVolumeScale()
                delay(stepDelay)
            }
            onFadedOut()
        }
    }

    fun crossfadeIn(fadeDurationMs: Long) {
        crossfadeJob?.cancel()
        if (fadeDurationMs <= 0) {
            currentVolumeScale = 1.0f
            applyVolumeScale()
            return
        }
        crossfadeJob = scope.launch {
            currentVolumeScale = 0f
            applyVolumeScale()
            val steps = 20
            val stepDelay = (fadeDurationMs / steps).coerceAtLeast(10L)
            for (i in 0..steps) {
                currentVolumeScale = (i.toFloat() / steps.toFloat()).coerceIn(0f, 1f)
                applyVolumeScale()
                delay(stepDelay)
            }
            currentVolumeScale = 1.0f
            applyVolumeScale()
        }
    }

    fun setPlaybackSpeed(speed: Float, pitch: Float = 1.0f) {
        val safeSpeed = if (speed.isFinite()) speed else 1.0f
        val safePitch = if (pitch.isFinite()) pitch else 1.0f
        currentPlaybackSpeed = safeSpeed.coerceIn(0.5f, 2.0f)
        when {
            usingOnlinePlayer -> onlinePlaybackHandler.setPlaybackSpeed(currentPlaybackSpeed, safePitch.coerceIn(0.5f, 2.0f))
            usingFallbackPlayer -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && _isPreparedState) {
                    try {
                        val params = fallbackMediaPlayer?.playbackParams ?: android.media.PlaybackParams()
                        params.speed = currentPlaybackSpeed
                        params.pitch = safePitch.coerceIn(0.5f, 2.0f)
                        fallbackMediaPlayer?.playbackParams = params
                    } catch (e: Exception) {
                        Log.w(tag, "Failed to set playback params: ${e.message}")
                    }
                }
            }
            else -> pcmPlayer.setPlaybackSpeed(currentPlaybackSpeed, safePitch.coerceIn(0.5f, 2.0f))
        }
    }

    fun setPlaybackSpeed(speed: Float) = setPlaybackSpeed(speed, 1.0f)

    private fun applyFallbackVolume() {
        val effectiveVol = (currentVolumeScale * focusDuckScale * sleepTimerFadeScale).coerceIn(0f, 1f)
        try {
            fallbackMediaPlayer?.setVolume(effectiveVol, effectiveVol)
        } catch (e: Throwable) {
            Log.w(tag, "Fallback volume error: ${e.message}")
        }
    }

    private val decayFreqA = FloatArray(32)
    private val decayFreqB = FloatArray(32)
    private val decayWaveA = FloatArray(64)
    private val decayWaveB = FloatArray(64)
    private var decaySlot = 0

    private fun startVisualizerDecayLoop() {
        visualizerDecayJob?.cancel()
        visualizerDecayJob = scope.launch(Dispatchers.Default) {
            var phase = 0f
            while (isActive) {
                val interactive = powerManager?.isInteractive ?: true
                if (!interactive) {
                    delay(500L)
                    continue
                }
                val now = System.currentTimeMillis()
                if (isPlaying) {
                    if (now - lastRealTelemetryMs > 180L) {
                        // Gentle 50 ms (~20 Hz) zero-allocation fallback animation off Main thread
                        phase += 0.22f
                        val nextFreq = if (decaySlot == 0) decayFreqA else decayFreqB
                        val nextWave = if (decaySlot == 0) decayWaveA else decayWaveB
                        decaySlot = decaySlot xor 1
                        for (i in 0 until 32) {
                            val f = (i + 1) * 0.4
                            nextFreq[i] = (0.45 * sin(phase * 1.5 + f) + 0.35 * cos(phase * 0.8 - f * 0.5) + 0.20 * sin(phase * 2.3 + i))
                                .toFloat().coerceIn(0f, 1f)
                        }
                        for (i in 0 until 64) {
                            val p = i * 0.15f + phase
                            nextWave[i] = (0.7f * sin(p) + 0.3f * cos(p * 2.1f)).coerceIn(-1f, 1f)
                        }
                        _visualizerFrequencies.value = nextFreq
                        _waveformSamples.value = nextWave
                        delay(50L)
                    } else {
                        delay(120L)
                    }
                } else {
                    val curFreq = _visualizerFrequencies.value
                    val curWave = _waveformSamples.value
                    var freqActive = false
                    for (v in curFreq) {
                        if (abs(v) > 0.002f) { freqActive = true; break }
                    }
                    var waveActive = false
                    for (v in curWave) {
                        if (abs(v) > 0.002f) { waveActive = true; break }
                    }
                    if (freqActive || waveActive) {
                        val nextFreq = if (decaySlot == 0) decayFreqA else decayFreqB
                        val nextWave = if (decaySlot == 0) decayWaveA else decayWaveB
                        decaySlot = decaySlot xor 1
                        if (freqActive) {
                            for (i in nextFreq.indices) {
                                val src = if (i < curFreq.size) curFreq[i] else 0f
                                val v = src * 0.82f
                                nextFreq[i] = if (v > 0.002f) v else 0f
                            }
                            _visualizerFrequencies.value = nextFreq
                        }
                        if (waveActive) {
                            for (i in nextWave.indices) {
                                val src = if (i < curWave.size) curWave[i] else 0f
                                val v = src * 0.82f
                                nextWave[i] = if (abs(v) > 0.002f) v else 0f
                            }
                            _waveformSamples.value = nextWave
                        }
                        delay(33L)
                    } else {
                        delay(500L)
                    }
                }
            }
        }
    }

    fun release() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && audioDeviceCallback != null) {
            try {
                (audioDeviceCallback as? AudioDeviceCallback)?.let { cb ->
                    audioManager?.unregisterAudioDeviceCallback(cb)
                }
            } catch (e: Exception) {
                Log.w(tag, "AudioDeviceCallback unregister skipped: ${e.message}")
            }
            audioDeviceCallback = null
        }
        crossfadeJob?.cancel()
        visualizerDecayJob?.cancel()
        pcmPlayer.release()
        stopFallbackMediaPlayer()
        onlinePlaybackHandler.release()
        cacheManager.onMusicPlayerStateChanged(isOpen = false)
        scope.cancel()
        _isPreparedState = false
        _isPlayingState = false
        _isBuffering.value = false
        _playbackStage.value = OnlinePlaybackStage.IDLE
        _statusMessage.value = ""
    }
}
