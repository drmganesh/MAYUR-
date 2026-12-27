package playback

import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderCounters
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import com.example.mayureq.model.AudioPerformanceSnapshot
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReferenceArray

/**
 * Timestamped anomaly or lifecycle event recorded in a bounded lock-free ring buffer so
 * audible jitters can be correlated directly with underruns, discontinuities, decoder/track
 * events, sink/load errors, DSP spikes, and memory pressure without inducing GC jitter.
 */
data class AudioDiagnosticEvent(
    val timestampElapsedMs: Long,
    val source: String, // "ONLINE" or "OFFLINE"
    val eventType: String,
    val detail: String
)

/**
 * Lock-free bounded ring buffer for lightweight audio diagnostic events.
 */
class AudioDiagnosticEventRing(private val capacity: Int = 64) {
    private val buffer = AtomicReferenceArray<AudioDiagnosticEvent>(capacity)
    private val writeIndex = AtomicInteger(0)

    fun record(source: String, eventType: String, detail: String, elapsedMs: Long) {
        val idx = (writeIndex.getAndIncrement() and Int.MAX_VALUE) % capacity
        buffer.set(idx, AudioDiagnosticEvent(elapsedMs, source, eventType, detail))
    }

    fun snapshot(): List<AudioDiagnosticEvent> {
        val out = ArrayList<AudioDiagnosticEvent>(capacity)
        val end = writeIndex.get() and Int.MAX_VALUE
        val count = minOf(end, capacity)
        val start = end - count
        for (i in start until end) {
            buffer.get(i % capacity)?.let { out.add(it) }
        }
        return out
    }

    fun clear() {
        for (i in 0 until capacity) {
            buffer.set(i, null)
        }
        writeIndex.set(0)
    }
}

/**
 * Point-in-time snapshot of MAYUR's real-time ONLINE audio playback diagnostics.
 * Populated via Media3 [AnalyticsListener] callbacks without per-sample allocations
 * or blocking locks.
 */
data class AudioPlaybackMetricsSnapshot(
    val streamId: String? = null,
    val activeProviderKey: String = "",
    val bufferProfileTier: String = "",
    val extractionDurationMs: Long = 0L,
    val timeToFirstReadyMs: Long = -1L,
    val rebufferCount: Int = 0,
    val totalRebufferDurationMs: Long = 0L,
    val audioUnderrunCount: Int = 0,
    val audioUnderrunBufferSizeBytes: Int = 0,
    val audioUnderrunBufferDurationMs: Long = 0L,
    val audioUnderrunTotalElapsedMs: Long = 0L,
    val audioMaxFeedGapMs: Long = 0L,
    val audioTrackInitCount: Int = 0,
    val audioTrackReleaseCount: Int = 0,
    val lastAudioTrackBufferSizeBytes: Int = 0,
    val audioDecoderName: String = "",
    val audioDecoderInitDurationMs: Long = -1L,
    val audioDecoderReleaseCount: Int = 0,
    val audioSampleRateHz: Int = 0,
    val audioChannelCount: Int = 0,
    val audioBitrateBps: Int = 0,
    val audioCodec: String = "",
    val audioMimeType: String = "",
    val audioPositionDiscontinuityCount: Int = 0,
    val audioPositionAdvancingElapsedMs: Long = 0L,
    val lastBandwidthEstimateBps: Long = 0L,
    val lastLoadBytes: Long = 0L,
    val lastLoadDurationMs: Long = 0L,
    val loadErrorCount: Int = 0,
    val audioSinkErrorCount: Int = 0,
    val audioCodecErrorCount: Int = 0,
    val playbackErrorCount: Int = 0,
    val lastErrorCodeName: String? = null,
    val lastPlaybackState: Int = Player.STATE_IDLE,
    val jvmUsedHeapMb: Long = 0L,
    val jvmMaxHeapMb: Long = 0L,
    val dspAvgBlockUs: Float = 0f,
    val dspMaxBlockUs: Float = 0f,
    val dspOverBudgetBlockCount: Long = 0L,
    val lastUpdatedElapsedMs: Long = 0L,
    val recentEvents: List<AudioDiagnosticEvent> = emptyList()
)

/**
 * Point-in-time snapshot of MAYUR's real-time OFFLINE ([com.example.audio.PcmTrackPlayer])
 * audio playback diagnostics — strictly isolated from online network diagnostics.
 */
data class OfflineAudioPlaybackSnapshot(
    val trackId: String? = null,
    val mimeType: String = "",
    val sampleRateHz: Int = 0,
    val channelCount: Int = 0,
    val pcmEncoding: Int = 0,
    val decoderName: String = "",
    val decoderInitDurationMs: Long = -1L,
    val audioTrackInitCount: Int = 0,
    val audioTrackRebuildCount: Int = 0,
    val audioTrackReleaseCount: Int = 0,
    val audioTrackBufferSizeBytes: Int = 0,
    val audioTrackBufferDurationMs: Long = 0L,
    val isBluetoothOutput: Boolean = false,
    val audioUnderrunCount: Int = 0,
    val maxFeedGapMs: Long = 0L,
    val maxWriteDurationMs: Long = 0L,
    val maxReadDurationMs: Long = 0L,
    val seekCount: Int = 0,
    val errorCount: Int = 0,
    val fallbackTriggered: Boolean = false,
    val lastErrorMessage: String? = null,
    val jvmUsedHeapMb: Long = 0L,
    val jvmMaxHeapMb: Long = 0L,
    val dspAvgBlockUs: Float = 0f,
    val dspMaxBlockUs: Float = 0f,
    val dspOverBudgetBlockCount: Long = 0L,
    val lastUpdatedElapsedMs: Long = 0L,
    val recentEvents: List<AudioDiagnosticEvent> = emptyList()
)

private fun readHeapMb(): Pair<Long, Long> {
    val rt = Runtime.getRuntime()
    val usedMb = ((rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)).coerceAtLeast(0L)
    val maxMb = (rt.maxMemory() / (1024L * 1024L)).coerceAtLeast(0L)
    return usedMb to maxMb
}

/**
 * Lightweight, lock-free diagnostics collector for offline [com.example.audio.PcmTrackPlayer]
 * sessions. Hot-path recording methods avoid allocations unless a real anomaly occurs.
 */
class OfflineAudioDiagnostics(
    private val elapsedRealtimeProvider: () -> Long = { SystemClock.elapsedRealtime() },
    private val logger: (level: Int, tag: String, message: String) -> Unit = { level, tag, msg ->
        when (level) {
            Log.WARN -> Log.w(tag, msg)
            Log.ERROR -> Log.e(tag, msg)
            else -> Log.d(tag, msg)
        }
    }
) {
    companion object {
        private const val TAG = "MayurOfflineAudioPerf"
        private const val SLOW_WRITE_THRESHOLD_MS = 45L
        private const val SLOW_READ_THRESHOLD_MS = 25L
    }

    private val events = AudioDiagnosticEventRing(64)

    @Volatile
    private var trackId: String? = null
    @Volatile
    private var mimeType: String = ""
    @Volatile
    private var sampleRateHz: Int = 0
    @Volatile
    private var channelCount: Int = 0
    @Volatile
    private var pcmEncoding: Int = 0
    @Volatile
    private var decoderName: String = ""
    @Volatile
    private var decoderInitDurationMs: Long = -1L
    @Volatile
    private var audioTrackBufferSizeBytes: Int = 0
    @Volatile
    private var audioTrackBufferDurationMs: Long = 0L
    @Volatile
    private var isBluetoothOutput: Boolean = false
    @Volatile
    private var fallbackTriggered: Boolean = false
    @Volatile
    private var lastErrorMessage: String? = null

    private val trackInitCount = AtomicInteger(0)
    private val trackRebuildCount = AtomicInteger(0)
    private val trackReleaseCount = AtomicInteger(0)
    private val underrunCount = AtomicInteger(0)
    private val seekCount = AtomicInteger(0)
    private val errorCount = AtomicInteger(0)
    private val maxFeedGapMs = AtomicLong(0L)
    private val maxWriteDurationMs = AtomicLong(0L)
    private val maxReadDurationMs = AtomicLong(0L)
    private val lastFeedElapsedMs = AtomicLong(0L)
    private val lastUpdatedElapsedMs = AtomicLong(0L)

    @Volatile
    var dspPerformanceProvider: (() -> AudioPerformanceSnapshot)? = null

    fun markTrackStarted(id: String) {
        val now = elapsedRealtimeProvider()
        events.clear()
        trackId = id
        mimeType = ""
        sampleRateHz = 0
        channelCount = 0
        pcmEncoding = 0
        decoderName = ""
        decoderInitDurationMs = -1L
        audioTrackBufferSizeBytes = 0
        audioTrackBufferDurationMs = 0L
        isBluetoothOutput = false
        fallbackTriggered = false
        lastErrorMessage = null
        trackInitCount.set(0)
        trackRebuildCount.set(0)
        trackReleaseCount.set(0)
        underrunCount.set(0)
        seekCount.set(0)
        errorCount.set(0)
        maxFeedGapMs.set(0L)
        maxWriteDurationMs.set(0L)
        maxReadDurationMs.set(0L)
        lastFeedElapsedMs.set(0L)
        lastUpdatedElapsedMs.set(now)
        val (used, max) = readHeapMb()
        events.record("OFFLINE", "track_start", "id=$id heap=${used}/${max}MB", now)
        logger(Log.DEBUG, TAG, "offline_start id=$id heap=${used}/${max}MB")
    }

    fun recordFormat(mime: String, sr: Int, ch: Int, enc: Int) {
        val now = elapsedRealtimeProvider()
        mimeType = mime
        sampleRateHz = sr
        channelCount = ch
        pcmEncoding = enc
        lastUpdatedElapsedMs.set(now)
        events.record("OFFLINE", "format", "mime=$mime sr=$sr ch=$ch enc=$enc", now)
    }

    fun recordDecoderInitialized(name: String, initMs: Long) {
        val now = elapsedRealtimeProvider()
        decoderName = name
        decoderInitDurationMs = initMs.coerceAtLeast(0L)
        lastUpdatedElapsedMs.set(now)
        events.record("OFFLINE", "decoder_init", "name=$name initMs=${decoderInitDurationMs}", now)
        logger(Log.DEBUG, TAG, "offline_decoder id=$trackId name=$name initMs=$decoderInitDurationMs")
    }

    fun recordAudioTrackInitialized(bufferBytes: Int, bufferDurationMs: Long, bluetooth: Boolean, isRebuild: Boolean) {
        val now = elapsedRealtimeProvider()
        audioTrackBufferSizeBytes = bufferBytes
        audioTrackBufferDurationMs = bufferDurationMs
        isBluetoothOutput = bluetooth
        lastUpdatedElapsedMs.set(now)
        if (isRebuild) {
            val c = trackRebuildCount.incrementAndGet()
            events.record("OFFLINE", "track_rebuild", "count=$c bufBytes=$bufferBytes bufMs=$bufferDurationMs bt=$bluetooth", now)
            logger(Log.WARN, TAG, "offline_track_rebuild id=$trackId count=$c bufBytes=$bufferBytes bufMs=$bufferDurationMs bt=$bluetooth")
        } else {
            val c = trackInitCount.incrementAndGet()
            events.record("OFFLINE", "track_init", "count=$c bufBytes=$bufferBytes bufMs=$bufferDurationMs bt=$bluetooth", now)
            logger(Log.DEBUG, TAG, "offline_track_init id=$trackId count=$c bufBytes=$bufferBytes bufMs=$bufferDurationMs bt=$bluetooth")
        }
    }

    fun recordAudioTrackReleased() {
        val now = elapsedRealtimeProvider()
        val c = trackReleaseCount.incrementAndGet()
        lastUpdatedElapsedMs.set(now)
        events.record("OFFLINE", "track_release", "count=$c", now)
    }

    /** Zero-allocation hot-path timing update for extractor/file reads. */
    fun recordReadDurationMs(durationMs: Long) {
        val safe = durationMs.coerceAtLeast(0L)
        updateMax(maxReadDurationMs, safe)
        if (safe >= SLOW_READ_THRESHOLD_MS) {
            val now = elapsedRealtimeProvider()
            events.record("OFFLINE", "slow_read", "durMs=$safe", now)
            logger(Log.WARN, TAG, "offline_slow_read id=$trackId durMs=$safe")
        }
    }

    /** Zero-allocation hot-path timing update for AudioTrack writes and feed gaps. */
    fun recordFeedWriteCompleted(writeDurationMs: Long) {
        val now = elapsedRealtimeProvider()
        val prevFeed = lastFeedElapsedMs.getAndSet(now)
        val safeWrite = writeDurationMs.coerceAtLeast(0L)
        updateMax(maxWriteDurationMs, safeWrite)
        if (prevFeed > 0L) {
            val gapMs = (now - prevFeed).coerceAtLeast(0L)
            updateMax(maxFeedGapMs, gapMs)
            val warnGap = (audioTrackBufferDurationMs / 2L).coerceAtLeast(80L)
            if (gapMs >= warnGap && audioTrackBufferDurationMs > 0L) {
                events.record("OFFLINE", "feed_gap", "gapMs=$gapMs bufMs=$audioTrackBufferDurationMs writeMs=$safeWrite", now)
            }
        }
        if (safeWrite >= SLOW_WRITE_THRESHOLD_MS) {
            events.record("OFFLINE", "slow_write", "writeMs=$safeWrite", now)
        }
        lastUpdatedElapsedMs.set(now)
    }

    fun recordUnderrun(totalCount: Int) {
        val now = elapsedRealtimeProvider()
        underrunCount.set(totalCount.coerceAtLeast(0))
        lastUpdatedElapsedMs.set(now)
        val (used, max) = readHeapMb()
        events.record(
            "OFFLINE",
            "underrun",
            "count=$totalCount bufMs=$audioTrackBufferDurationMs maxGapMs=${maxFeedGapMs.get()} heap=${used}/${max}MB",
            now
        )
        logger(
            Log.WARN,
            TAG,
            "offline_underrun id=$trackId count=$totalCount bufMs=$audioTrackBufferDurationMs maxGapMs=${maxFeedGapMs.get()} heap=${used}/${max}MB"
        )
    }

    fun recordSeek(targetMs: Long) {
        val now = elapsedRealtimeProvider()
        seekCount.incrementAndGet()
        lastFeedElapsedMs.set(0L) // Reset feed gap across intentional seeks
        lastUpdatedElapsedMs.set(now)
        events.record("OFFLINE", "seek", "targetMs=$targetMs", now)
    }

    fun recordError(message: String, triggersFallback: Boolean) {
        val now = elapsedRealtimeProvider()
        errorCount.incrementAndGet()
        lastErrorMessage = message
        if (triggersFallback) fallbackTriggered = true
        lastUpdatedElapsedMs.set(now)
        events.record("OFFLINE", if (triggersFallback) "fallback" else "error", message, now)
        logger(Log.WARN, TAG, "offline_error id=$trackId fallback=$triggersFallback err=$message")
    }

    fun currentSnapshot(): OfflineAudioPlaybackSnapshot {
        val (used, max) = readHeapMb()
        val dsp = dspPerformanceProvider?.invoke()
        return OfflineAudioPlaybackSnapshot(
            trackId = trackId,
            mimeType = mimeType,
            sampleRateHz = sampleRateHz,
            channelCount = channelCount,
            pcmEncoding = pcmEncoding,
            decoderName = decoderName,
            decoderInitDurationMs = decoderInitDurationMs,
            audioTrackInitCount = trackInitCount.get(),
            audioTrackRebuildCount = trackRebuildCount.get(),
            audioTrackReleaseCount = trackReleaseCount.get(),
            audioTrackBufferSizeBytes = audioTrackBufferSizeBytes,
            audioTrackBufferDurationMs = audioTrackBufferDurationMs,
            isBluetoothOutput = isBluetoothOutput,
            audioUnderrunCount = underrunCount.get(),
            maxFeedGapMs = maxFeedGapMs.get(),
            maxWriteDurationMs = maxWriteDurationMs.get(),
            maxReadDurationMs = maxReadDurationMs.get(),
            seekCount = seekCount.get(),
            errorCount = errorCount.get(),
            fallbackTriggered = fallbackTriggered,
            lastErrorMessage = lastErrorMessage,
            jvmUsedHeapMb = used,
            jvmMaxHeapMb = max,
            dspAvgBlockUs = dsp?.avgBlockProcessUs ?: 0f,
            dspMaxBlockUs = dsp?.maxBlockProcessUs ?: 0f,
            dspOverBudgetBlockCount = dsp?.dspOverBudgetBlockCount ?: 0L,
            lastUpdatedElapsedMs = lastUpdatedElapsedMs.get(),
            recentEvents = events.snapshot()
        )
    }

    private fun updateMax(target: AtomicLong, candidate: Long) {
        var prev = target.get()
        while (candidate > prev) {
            if (target.compareAndSet(prev, candidate)) break
            prev = target.get()
        }
    }
}

/**
 * Internal Media3 [AnalyticsListener] for ONLINE audio playback diagnostics, matching
 * [VideoPlaybackDiagnostics] conventions. Tracks real underruns, AudioTrack init/release,
 * decoder init/release latency, position discontinuities, rebuffer stalls, network
 * throughput estimates, DSP spikes, and audio sink/codec failures with throttled
 * structured logging to avoid inducing logcat jitter.
 */
@OptIn(UnstableApi::class)
class AudioPlaybackDiagnostics(
    private val elapsedRealtimeProvider: () -> Long = { SystemClock.elapsedRealtime() },
    private val logger: (level: Int, tag: String, message: String) -> Unit = { level, tag, msg ->
        when (level) {
            Log.WARN -> Log.w(tag, msg)
            Log.ERROR -> Log.e(tag, msg)
            else -> Log.d(tag, msg)
        }
    }
) : AnalyticsListener {

    companion object {
        private const val TAG = "MayurAudioPerf"
        private const val BANDWIDTH_LOG_INTERVAL_MS = 5_000L
    }

    private val events = AudioDiagnosticEventRing(64)

    @Volatile
    private var snapshot = AudioPlaybackMetricsSnapshot()

    @Volatile
    private var loadStartElapsedMs: Long = 0L

    @Volatile
    private var rebufferStartElapsedMs: Long = 0L

    @Volatile
    private var hasReachedInitialReady: Boolean = false

    @Volatile
    var dspPerformanceProvider: (() -> AudioPerformanceSnapshot)? = null

    private val lastBandwidthLogElapsedMs = AtomicLong(0L)
    private val underrunEvents = AtomicInteger(0)

    fun currentSnapshot(): AudioPlaybackMetricsSnapshot {
        val dsp = dspPerformanceProvider?.invoke()
        val (used, max) = readHeapMb()
        return snapshot.copy(
            jvmUsedHeapMb = used,
            jvmMaxHeapMb = max,
            dspAvgBlockUs = dsp?.avgBlockProcessUs ?: snapshot.dspAvgBlockUs,
            dspMaxBlockUs = dsp?.maxBlockProcessUs ?: snapshot.dspMaxBlockUs,
            dspOverBudgetBlockCount = dsp?.dspOverBudgetBlockCount ?: snapshot.dspOverBudgetBlockCount,
            recentEvents = events.snapshot()
        )
    }

    fun markAudioLoadStarted(
        streamId: String,
        bufferProfileTier: String,
        extractionDurationMs: Long = 0L,
        providerKey: String = ""
    ) {
        val now = elapsedRealtimeProvider()
        events.clear()
        loadStartElapsedMs = now
        rebufferStartElapsedMs = 0L
        hasReachedInitialReady = false
        underrunEvents.set(0)
        val (usedMb, maxMb) = readHeapMb()
        snapshot = AudioPlaybackMetricsSnapshot(
            streamId = streamId,
            activeProviderKey = providerKey,
            bufferProfileTier = bufferProfileTier,
            extractionDurationMs = extractionDurationMs.coerceAtLeast(0L),
            jvmUsedHeapMb = usedMb,
            jvmMaxHeapMb = maxMb,
            lastUpdatedElapsedMs = now
        )
        events.record("ONLINE", "load_start", "provider=$providerKey tier=$bufferProfileTier extractMs=$extractionDurationMs heap=${usedMb}/${maxMb}MB", now)
        logger(
            Log.DEBUG,
            TAG,
            "audio_load_start id=$streamId provider=$providerKey tier=$bufferProfileTier extractMs=$extractionDurationMs heap=${usedMb}/${maxMb}MB"
        )
    }

    fun recordExtractionDuration(extractionDurationMs: Long) {
        val now = elapsedRealtimeProvider()
        snapshot = snapshot.copy(
            extractionDurationMs = extractionDurationMs.coerceAtLeast(0L),
            lastUpdatedElapsedMs = now
        )
    }

    fun recordStateTransition(playbackState: Int) {
        val now = elapsedRealtimeProvider()
        when (playbackState) {
            Player.STATE_READY -> {
                var updated = snapshot.copy(lastPlaybackState = playbackState, lastUpdatedElapsedMs = now)
                if (!hasReachedInitialReady && loadStartElapsedMs > 0L) {
                    hasReachedInitialReady = true
                    val ttfr = (now - loadStartElapsedMs).coerceAtLeast(0L)
                    updated = updated.copy(timeToFirstReadyMs = ttfr)
                    events.record("ONLINE", "ready", "ttfrMs=$ttfr", now)
                    logger(
                        Log.DEBUG,
                        TAG,
                        "audio_ready id=${updated.streamId} ttfrMs=$ttfr extractMs=${updated.extractionDurationMs} tier=${updated.bufferProfileTier}"
                    )
                }
                if (rebufferStartElapsedMs > 0L) {
                    val stallMs = (now - rebufferStartElapsedMs).coerceAtLeast(0L)
                    rebufferStartElapsedMs = 0L
                    updated = updated.copy(
                        totalRebufferDurationMs = updated.totalRebufferDurationMs + stallMs
                    )
                    events.record("ONLINE", "rebuffer_end", "stallMs=$stallMs count=${updated.rebufferCount}", now)
                    logger(
                        Log.DEBUG,
                        TAG,
                        "audio_rebuffer_end id=${updated.streamId} stallMs=$stallMs totalMs=${updated.totalRebufferDurationMs} count=${updated.rebufferCount}"
                    )
                }
                snapshot = updated
            }

            Player.STATE_BUFFERING -> {
                if (hasReachedInitialReady && rebufferStartElapsedMs == 0L) {
                    rebufferStartElapsedMs = now
                    val nextCount = snapshot.rebufferCount + 1
                    snapshot = snapshot.copy(
                        rebufferCount = nextCount,
                        lastPlaybackState = playbackState,
                        lastUpdatedElapsedMs = now
                    )
                    events.record("ONLINE", "rebuffer_start", "count=$nextCount tier=${snapshot.bufferProfileTier}", now)
                    logger(
                        Log.WARN,
                        TAG,
                        "audio_rebuffer_start id=${snapshot.streamId} count=$nextCount tier=${snapshot.bufferProfileTier}"
                    )
                } else {
                    snapshot = snapshot.copy(lastPlaybackState = playbackState, lastUpdatedElapsedMs = now)
                }
            }

            Player.STATE_IDLE, Player.STATE_ENDED -> {
                var updated = snapshot.copy(lastPlaybackState = playbackState, lastUpdatedElapsedMs = now)
                if (rebufferStartElapsedMs > 0L) {
                    val stallMs = (now - rebufferStartElapsedMs).coerceAtLeast(0L)
                    rebufferStartElapsedMs = 0L
                    updated = updated.copy(totalRebufferDurationMs = updated.totalRebufferDurationMs + stallMs)
                }
                snapshot = updated
            }

            else -> {
                snapshot = snapshot.copy(lastPlaybackState = playbackState, lastUpdatedElapsedMs = now)
            }
        }
    }

    fun recordAudioUnderrun(bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) {
        val now = elapsedRealtimeProvider()
        val count = underrunEvents.incrementAndGet()
        val nextElapsed = snapshot.audioUnderrunTotalElapsedMs + elapsedSinceLastFeedMs.coerceAtLeast(0L)
        val nextMaxGap = maxOf(snapshot.audioMaxFeedGapMs, elapsedSinceLastFeedMs.coerceAtLeast(0L))
        snapshot = snapshot.copy(
            audioUnderrunCount = count,
            audioUnderrunBufferSizeBytes = bufferSize.coerceAtLeast(0),
            audioUnderrunBufferDurationMs = bufferSizeMs.coerceAtLeast(0L),
            audioUnderrunTotalElapsedMs = nextElapsed,
            audioMaxFeedGapMs = nextMaxGap,
            lastUpdatedElapsedMs = now
        )
        events.record("ONLINE", "underrun", "count=$count bufBytes=$bufferSize bufMs=$bufferSizeMs sinceFeedMs=$elapsedSinceLastFeedMs", now)
        logger(
            Log.WARN,
            TAG,
            "audio_underrun id=${snapshot.streamId} count=$count bufBytes=$bufferSize bufMs=$bufferSizeMs sinceFeedMs=$elapsedSinceLastFeedMs"
        )
    }

    fun recordAudioTrackInitialized(bufferSizeBytes: Int, sampleRateHz: Int, encoding: Int) {
        val now = elapsedRealtimeProvider()
        val nextCount = snapshot.audioTrackInitCount + 1
        snapshot = snapshot.copy(
            audioTrackInitCount = nextCount,
            lastAudioTrackBufferSizeBytes = bufferSizeBytes.coerceAtLeast(0),
            lastUpdatedElapsedMs = now
        )
        events.record("ONLINE", "track_init", "count=$nextCount bufBytes=$bufferSizeBytes sr=$sampleRateHz enc=$encoding", now)
        logger(Log.DEBUG, TAG, "audio_track_init id=${snapshot.streamId} count=$nextCount bufBytes=$bufferSizeBytes sr=$sampleRateHz enc=$encoding")
    }

    fun recordAudioTrackReleased() {
        val now = elapsedRealtimeProvider()
        val nextCount = snapshot.audioTrackReleaseCount + 1
        snapshot = snapshot.copy(
            audioTrackReleaseCount = nextCount,
            lastUpdatedElapsedMs = now
        )
        events.record("ONLINE", "track_release", "count=$nextCount", now)
    }

    fun recordAudioDecoderInitialized(decoderName: String, initializationDurationMs: Long) {
        val now = elapsedRealtimeProvider()
        snapshot = snapshot.copy(
            audioDecoderName = decoderName,
            audioDecoderInitDurationMs = initializationDurationMs.coerceAtLeast(0L),
            lastUpdatedElapsedMs = now
        )
        events.record("ONLINE", "decoder_init", "name=$decoderName initMs=$initializationDurationMs", now)
        logger(
            Log.DEBUG,
            TAG,
            "audio_decoder id=${snapshot.streamId} name=$decoderName initMs=$initializationDurationMs"
        )
    }

    fun recordAudioDecoderReleased(decoderName: String) {
        val now = elapsedRealtimeProvider()
        snapshot = snapshot.copy(
            audioDecoderReleaseCount = snapshot.audioDecoderReleaseCount + 1,
            lastUpdatedElapsedMs = now
        )
        events.record("ONLINE", "decoder_release", "name=$decoderName", now)
    }

    fun recordPositionDiscontinuity(reason: Int, oldPosMs: Long, newPosMs: Long) {
        val now = elapsedRealtimeProvider()
        val nextCount = snapshot.audioPositionDiscontinuityCount + 1
        snapshot = snapshot.copy(
            audioPositionDiscontinuityCount = nextCount,
            lastUpdatedElapsedMs = now
        )
        events.record("ONLINE", "discontinuity", "reason=$reason fromMs=$oldPosMs toMs=$newPosMs", now)
    }

    fun recordAudioFormat(
        sampleRateHz: Int,
        channelCount: Int,
        bitrateBps: Int,
        codecs: String?,
        mimeType: String?
    ) {
        val now = elapsedRealtimeProvider()
        snapshot = snapshot.copy(
            audioSampleRateHz = sampleRateHz.coerceAtLeast(0),
            audioChannelCount = channelCount.coerceAtLeast(0),
            audioBitrateBps = bitrateBps.coerceAtLeast(0),
            audioCodec = codecs.orEmpty(),
            audioMimeType = mimeType.orEmpty(),
            lastUpdatedElapsedMs = now
        )
        events.record("ONLINE", "format", "sr=$sampleRateHz ch=$channelCount bps=$bitrateBps codec=${codecs.orEmpty()}", now)
        logger(
            Log.DEBUG,
            TAG,
            "audio_format id=${snapshot.streamId} sr=$sampleRateHz ch=$channelCount bps=$bitrateBps codec=${codecs.orEmpty()} mime=${mimeType.orEmpty()}"
        )
    }

    fun recordBandwidthSample(bitrateEstimateBps: Long, totalBytesLoaded: Long, loadDurationMs: Long) {
        val now = elapsedRealtimeProvider()
        snapshot = snapshot.copy(
            lastBandwidthEstimateBps = bitrateEstimateBps.coerceAtLeast(0L),
            lastLoadBytes = totalBytesLoaded.coerceAtLeast(0L),
            lastLoadDurationMs = loadDurationMs.coerceAtLeast(0L),
            lastUpdatedElapsedMs = now
        )
        val prev = lastBandwidthLogElapsedMs.get()
        if (now - prev >= BANDWIDTH_LOG_INTERVAL_MS && lastBandwidthLogElapsedMs.compareAndSet(prev, now)) {
            logger(
                Log.DEBUG,
                TAG,
                "audio_bw id=${snapshot.streamId} estKbps=${bitrateEstimateBps / 1000L} loadedB=$totalBytesLoaded durMs=$loadDurationMs"
            )
        }
    }

    override fun onPlaybackStateChanged(eventTime: AnalyticsListener.EventTime, state: Int) {
        recordStateTransition(state)
    }

    override fun onAudioUnderrun(
        eventTime: AnalyticsListener.EventTime,
        bufferSize: Int,
        bufferSizeMs: Long,
        elapsedSinceLastFeedMs: Long
    ) {
        recordAudioUnderrun(bufferSize, bufferSizeMs, elapsedSinceLastFeedMs)
    }

    override fun onAudioTrackInitialized(
        eventTime: AnalyticsListener.EventTime,
        audioTrackConfig: AudioSink.AudioTrackConfig
    ) {
        recordAudioTrackInitialized(
            bufferSizeBytes = audioTrackConfig.bufferSize,
            sampleRateHz = audioTrackConfig.sampleRate,
            encoding = audioTrackConfig.encoding
        )
    }

    override fun onAudioTrackReleased(
        eventTime: AnalyticsListener.EventTime,
        audioTrackConfig: AudioSink.AudioTrackConfig
    ) {
        recordAudioTrackReleased()
    }

    override fun onAudioPositionAdvancing(
        eventTime: AnalyticsListener.EventTime,
        playoutStartSystemTimeMs: Long
    ) {
        val now = elapsedRealtimeProvider()
        snapshot = snapshot.copy(
            audioPositionAdvancingElapsedMs = now,
            lastUpdatedElapsedMs = now
        )
    }

    override fun onPositionDiscontinuity(
        eventTime: AnalyticsListener.EventTime,
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int
    ) {
        recordPositionDiscontinuity(reason, oldPosition.positionMs, newPosition.positionMs)
    }

    override fun onAudioDecoderInitialized(
        eventTime: AnalyticsListener.EventTime,
        decoderName: String,
        initializedTimestampMs: Long,
        initializationDurationMs: Long
    ) {
        recordAudioDecoderInitialized(decoderName, initializationDurationMs)
    }

    override fun onAudioDecoderReleased(
        eventTime: AnalyticsListener.EventTime,
        decoderName: String
    ) {
        recordAudioDecoderReleased(decoderName)
    }

    override fun onAudioInputFormatChanged(
        eventTime: AnalyticsListener.EventTime,
        format: Format,
        decoderReuseEvaluation: DecoderReuseEvaluation?
    ) {
        val effectiveBps = if (format.averageBitrate > 0) format.averageBitrate else format.bitrate
        recordAudioFormat(
            sampleRateHz = format.sampleRate,
            channelCount = format.channelCount,
            bitrateBps = effectiveBps,
            codecs = format.codecs,
            mimeType = format.sampleMimeType ?: format.containerMimeType
        )
    }

    override fun onBandwidthEstimate(
        eventTime: AnalyticsListener.EventTime,
        totalLoadTimeMs: Int,
        totalBytesLoaded: Long,
        bitrateEstimate: Long
    ) {
        recordBandwidthSample(
            bitrateEstimateBps = bitrateEstimate,
            totalBytesLoaded = totalBytesLoaded,
            loadDurationMs = totalLoadTimeMs.toLong()
        )
    }

    override fun onLoadCompleted(
        eventTime: AnalyticsListener.EventTime,
        loadEventInfo: LoadEventInfo,
        mediaLoadData: MediaLoadData
    ) {
        val now = elapsedRealtimeProvider()
        if (loadEventInfo.bytesLoaded > 0L) {
            snapshot = snapshot.copy(
                lastLoadBytes = loadEventInfo.bytesLoaded,
                lastLoadDurationMs = loadEventInfo.loadDurationMs.coerceAtLeast(0L),
                lastUpdatedElapsedMs = now
            )
        }
    }

    override fun onLoadError(
        eventTime: AnalyticsListener.EventTime,
        loadEventInfo: LoadEventInfo,
        mediaLoadData: MediaLoadData,
        error: IOException,
        wasCanceled: Boolean
    ) {
        if (wasCanceled) return
        val now = elapsedRealtimeProvider()
        val count = snapshot.loadErrorCount + 1
        snapshot = snapshot.copy(loadErrorCount = count, lastUpdatedElapsedMs = now)
        events.record("ONLINE", "load_error", "${error.javaClass.simpleName}: ${error.message}", now)
        logger(
            Log.WARN,
            TAG,
            "audio_load_error id=${snapshot.streamId} count=$count err=${error.javaClass.simpleName}: ${error.message}"
        )
    }

    override fun onAudioSinkError(
        eventTime: AnalyticsListener.EventTime,
        audioSinkError: Exception
    ) {
        val now = elapsedRealtimeProvider()
        val count = snapshot.audioSinkErrorCount + 1
        snapshot = snapshot.copy(audioSinkErrorCount = count, lastUpdatedElapsedMs = now)
        events.record("ONLINE", "sink_error", "${audioSinkError.javaClass.simpleName}: ${audioSinkError.message}", now)
        logger(
            Log.ERROR,
            TAG,
            "audio_sink_error id=${snapshot.streamId} count=$count err=${audioSinkError.javaClass.simpleName}: ${audioSinkError.message}"
        )
    }

    override fun onAudioCodecError(
        eventTime: AnalyticsListener.EventTime,
        audioCodecError: Exception
    ) {
        val now = elapsedRealtimeProvider()
        val count = snapshot.audioCodecErrorCount + 1
        snapshot = snapshot.copy(audioCodecErrorCount = count, lastUpdatedElapsedMs = now)
        events.record("ONLINE", "codec_error", "${audioCodecError.javaClass.simpleName}: ${audioCodecError.message}", now)
        logger(
            Log.ERROR,
            TAG,
            "audio_codec_error id=${snapshot.streamId} count=$count err=${audioCodecError.javaClass.simpleName}: ${audioCodecError.message}"
        )
    }

    override fun onAudioDisabled(
        eventTime: AnalyticsListener.EventTime,
        decoderCounters: DecoderCounters
    ) {
        val s = snapshot
        if (s.streamId != null) {
            logger(
                Log.DEBUG,
                TAG,
                "audio_session_summary id=${s.streamId} tier=${s.bufferProfileTier} ttfrMs=${s.timeToFirstReadyMs} rebuffers=${s.rebufferCount} rebufMs=${s.totalRebufferDurationMs} underruns=${s.audioUnderrunCount} trackInits=${s.audioTrackInitCount} discont=${s.audioPositionDiscontinuityCount} dec=${s.audioDecoderName} decInitMs=${s.audioDecoderInitDurationMs} sr=${s.audioSampleRateHz}"
            )
        }
    }

    override fun onPlayerError(eventTime: AnalyticsListener.EventTime, error: PlaybackException) {
        val now = elapsedRealtimeProvider()
        snapshot = snapshot.copy(
            playbackErrorCount = snapshot.playbackErrorCount + 1,
            lastErrorCodeName = error.errorCodeName,
            lastUpdatedElapsedMs = now
        )
        events.record("ONLINE", "player_error", "code=${error.errorCodeName}", now)
        logger(
            Log.WARN,
            TAG,
            "audio_player_error id=${snapshot.streamId} code=${error.errorCodeName} errors=${snapshot.playbackErrorCount}"
        )
    }
}
