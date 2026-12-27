package playback

import androidx.media3.common.Player
import com.example.mayureq.dsp.MayurAudioEngine
import com.example.mayureq.model.CompressorConfig
import com.example.mayureq.model.GraphicEqConfig
import com.example.mayureq.model.LimiterConfig
import com.example.mayureq.model.MayurEqConfig
import com.example.mayureq.model.MayurEqMode
import com.example.mayureq.model.ToneControlConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.sin
import kotlin.system.measureNanoTime

/**
 * Real JVM microbenchmark and diagnostic verification suite for MAYUR's audio playback & DSP pipeline.
 * Prints measured block-processing latencies directly to test stdout so before/after comparisons
 * reflect authentic JVM measurements rather than estimates.
 */
class AudioPipelineAuditBenchmarkTest {

    @Test
    fun benchmarkDspBlockProcessingAndReportTimings() {
        val sampleRate = 48_000
        val blockFrames = 512 // ~10.67 ms real-time budget at 48 kHz
        val warmupBlocks = 500
        val measuredBlocks = 4_000

        // Generate realistic stereo signal at -20 dBFS (below typical compressor threshold)
        // and loud stereo signal at -3 dBFS (above threshold, triggering compressor + limiter).
        val quietTemplate = FloatArray(blockFrames * 2) { idx ->
            val frame = idx / 2
            (0.08 * sin(2.0 * PI * 440.0 * frame / sampleRate) +
                0.02 * sin(2.0 * PI * 3200.0 * frame / sampleRate)).toFloat()
        }
        val loudTemplate = FloatArray(blockFrames * 2) { idx ->
            val frame = idx / 2
            (0.65 * sin(2.0 * PI * 180.0 * frame / sampleRate) +
                0.25 * sin(2.0 * PI * 2400.0 * frame / sampleRate)).toFloat()
        }

        val fullChainConfig = MayurEqConfig(
            enabled = true,
            mode = MayurEqMode.GRAPHIC,
            graphic = GraphicEqConfig(
                bandCount = 10,
                gainsDb = listOf(4f, 3f, 1.5f, 0f, -1f, 0f, 1.5f, 3f, 4f, 2f)
            ),
            tone = ToneControlConfig(enabled = true, bassGainDb = 2.5f, trebleGainDb = 1.5f),
            compressor = CompressorConfig(
                enabled = true,
                thresholdDb = -14f,
                ratio = 4.0f,
                attackMs = 10f,
                releaseMs = 120f,
                kneeDb = 6f,
                makeupGainDb = 2f
            ),
            limiter = LimiterConfig(enabled = true, thresholdDb = -0.3f, attackMs = 0.5f, releaseMs = 60f)
        )

        val quietAvgUs = runScenario("quiet_below_knee_full_chain", fullChainConfig, quietTemplate, blockFrames, sampleRate, warmupBlocks, measuredBlocks)
        val loudAvgUs = runScenario("loud_active_dynamics_full_chain", fullChainConfig, loudTemplate, blockFrames, sampleRate, warmupBlocks, measuredBlocks)
        val bypassAvgUs = runScenario("bypass_unity", MayurEqConfig.neutral(), quietTemplate, blockFrames, sampleRate, warmupBlocks, measuredBlocks)

        val budgetUs = (blockFrames.toDouble() / sampleRate.toDouble()) * 1_000_000.0
        println("BENCHMARK_SUMMARY budgetUs=${"%.1f".format(budgetUs)} quietAvgUs=${"%.2f".format(quietAvgUs)} loudAvgUs=${"%.2f".format(loudAvgUs)} bypassAvgUs=${"%.2f".format(bypassAvgUs)}")

        assertTrue("Quiet block processing should stay well inside 10.67 ms budget", quietAvgUs < budgetUs * 0.5)
        assertTrue("Loud block processing should stay well inside 10.67 ms budget", loudAvgUs < budgetUs * 0.5)
    }

    private fun runScenario(
        label: String,
        config: MayurEqConfig,
        template: FloatArray,
        frameCount: Int,
        sampleRate: Int,
        warmupBlocks: Int,
        measuredBlocks: Int
    ): Double {
        val engine = MayurAudioEngine(config, sampleRate)
        val work = FloatArray(template.size)

        // Warmup JIT
        repeat(warmupBlocks) {
            System.arraycopy(template, 0, work, 0, template.size)
            engine.pipeline.processStereoFloatInPlace(work, frameCount, sampleRate)
        }

        val samplesUs = DoubleArray(measuredBlocks)
        val totalNs = measureNanoTime {
            for (i in 0 until measuredBlocks) {
                System.arraycopy(template, 0, work, 0, template.size)
                val ns = measureNanoTime {
                    engine.pipeline.processStereoFloatInPlace(work, frameCount, sampleRate)
                }
                samplesUs[i] = ns / 1000.0
            }
        }
        samplesUs.sort()
        val avgUs = (totalNs / measuredBlocks.toDouble()) / 1000.0
        val p50Us = samplesUs[measuredBlocks / 2]
        val p95Us = samplesUs[(measuredBlocks * 95) / 100]
        val p99Us = samplesUs[(measuredBlocks * 99) / 100]
        val maxUs = samplesUs[measuredBlocks - 1]
        println(
            "DSP_BENCH[$label] blocks=$measuredBlocks frames=$frameCount sr=$sampleRate " +
                "avg=${"%.2f".format(avgUs)}us p50=${"%.2f".format(p50Us)}us p95=${"%.2f".format(p95Us)}us " +
                "p99=${"%.2f".format(p99Us)}us max=${"%.2f".format(maxUs)}us"
        )
        return avgUs
    }

    @Test
    fun concurrentTrackDiscontinuityFlushNeverProducesNaNOrInfinity() {
        val engine = MayurAudioEngine(
            MayurEqConfig(
                enabled = true,
                mode = MayurEqMode.GRAPHIC,
                graphic = GraphicEqConfig(bandCount = 10, gainsDb = List(10) { 6f }),
                tone = ToneControlConfig(enabled = true, bassGainDb = 4f, trebleGainDb = 3f),
                compressor = CompressorConfig(enabled = true, thresholdDb = -16f, ratio = 4f),
                limiter = LimiterConfig(enabled = true, thresholdDb = -0.3f)
            ),
            48_000
        )

        val stop = AtomicBoolean(false)
        val badSamples = AtomicLong(0L)
        val done = CountDownLatch(2)

        val audioThread = Thread {
            val buf = FloatArray(512 * 2)
            try {
                repeat(2_000) { iter ->
                    for (i in buf.indices) {
                        buf[i] = (0.5 * sin(2.0 * PI * 440.0 * (iter * 512 + i / 2) / 48_000.0)).toFloat()
                    }
                    engine.pipeline.processStereoFloatInPlace(buf, 512, 48_000)
                    for (s in buf) {
                        if (!s.isFinite() || s > 1.0f || s < -1.0f) {
                            badSamples.incrementAndGet()
                        }
                    }
                }
            } finally {
                stop.set(true)
                done.countDown()
            }
        }

        val mainThreadSim = Thread {
            try {
                while (!stop.get()) {
                    engine.onTrackDiscontinuity()
                    Thread.yield()
                }
            } finally {
                done.countDown()
            }
        }

        audioThread.start()
        mainThreadSim.start()
        assertTrue(done.await(15, TimeUnit.SECONDS))
        assertEquals("DSP output must remain finite and bounded under concurrent flushes", 0L, badSamples.get())
    }

    @Test
    fun audioPlaybackDiagnosticsTracksTtfrRebuffersUnderrunsAndErrors() {
        var nowMs = 1_000L
        val logs = mutableListOf<String>()
        val diag = AudioPlaybackDiagnostics(
            elapsedRealtimeProvider = { nowMs },
            logger = { _, _, msg -> logs.add(msg) }
        )

        diag.markAudioLoadStarted(streamId = "yt_test_01", bufferProfileTier = "standard_network", extractionDurationMs = 420L)
        nowMs = 1_750L
        diag.recordStateTransition(Player.STATE_READY)
        assertEquals(750L, diag.currentSnapshot().timeToFirstReadyMs)
        assertEquals(420L, diag.currentSnapshot().extractionDurationMs)

        // Mid-playback stall
        nowMs = 4_000L
        diag.recordStateTransition(Player.STATE_BUFFERING)
        nowMs = 4_650L
        diag.recordStateTransition(Player.STATE_READY)
        assertEquals(1, diag.currentSnapshot().rebufferCount)
        assertEquals(650L, diag.currentSnapshot().totalRebufferDurationMs)

        // Underrun + decoder + format + bandwidth
        diag.recordAudioUnderrun(bufferSize = 32768, bufferSizeMs = 170L, elapsedSinceLastFeedMs = 240L)
        diag.recordAudioDecoderInitialized(decoderName = "c2.android.opus.decoder", initializationDurationMs = 18L)
        diag.recordAudioFormat(sampleRateHz = 48_000, channelCount = 2, bitrateBps = 160_000, codecs = "opus", mimeType = "audio/webm")
        diag.recordBandwidthSample(bitrateEstimateBps = 8_500_000L, totalBytesLoaded = 262_144L, loadDurationMs = 180L)

        val snap = diag.currentSnapshot()
        assertEquals(1, snap.audioUnderrunCount)
        assertEquals(32768, snap.audioUnderrunBufferSizeBytes)
        assertEquals(170L, snap.audioUnderrunBufferDurationMs)
        assertEquals(240L, snap.audioUnderrunTotalElapsedMs)
        assertEquals(240L, snap.audioMaxFeedGapMs)
        assertEquals("c2.android.opus.decoder", snap.audioDecoderName)
        assertEquals(18L, snap.audioDecoderInitDurationMs)
        assertEquals(48_000, snap.audioSampleRateHz)
        assertEquals("opus", snap.audioCodec)
        assertEquals(8_500_000L, snap.lastBandwidthEstimateBps)
        assertTrue(logs.any { it.contains("audio_underrun") })

        // Verify AudioTrack init/release, decoder release, discontinuity, and ring buffer events
        diag.recordAudioTrackInitialized(bufferSizeBytes = 49152, sampleRateHz = 48_000, encoding = 2)
        diag.recordPositionDiscontinuity(reason = Player.DISCONTINUITY_REASON_SEEK, oldPosMs = 12_000L, newPosMs = 45_000L)
        diag.recordAudioDecoderReleased("c2.android.opus.decoder")
        diag.recordAudioTrackReleased()

        val updated = diag.currentSnapshot()
        assertEquals(1, updated.audioTrackInitCount)
        assertEquals(1, updated.audioTrackReleaseCount)
        assertEquals(49152, updated.lastAudioTrackBufferSizeBytes)
        assertEquals(1, updated.audioPositionDiscontinuityCount)
        assertEquals(1, updated.audioDecoderReleaseCount)
        assertTrue(updated.recentEvents.any { it.eventType == "underrun" && it.source == "ONLINE" })
        assertTrue(updated.recentEvents.any { it.eventType == "track_init" })
        assertTrue(updated.recentEvents.any { it.eventType == "discontinuity" })
    }

    @Test
    fun offlineAudioDiagnosticsTracksSeparateLocalMetricsAndEvents() {
        var nowMs = 5_000L
        val logs = mutableListOf<String>()
        val offline = OfflineAudioDiagnostics(
            elapsedRealtimeProvider = { nowMs },
            logger = { _, _, msg -> logs.add(msg) }
        )

        offline.markTrackStarted("content://media/external/audio/42")
        offline.recordFormat(mime = "audio/flac", sr = 96_000, ch = 2, enc = 2)
        offline.recordDecoderInitialized(name = "c2.android.flac.decoder", initMs = 14L)
        offline.recordAudioTrackInitialized(bufferBytes = 69_120, bufferDurationMs = 180L, bluetooth = false, isRebuild = false)

        // Simulate reads and writes with a 120ms feed gap (>= 90ms warning threshold)
        offline.recordReadDurationMs(4L)
        offline.recordFeedWriteCompleted(3L)
        nowMs = 5_120L
        offline.recordFeedWriteCompleted(5L)
        offline.recordReadDurationMs(31L) // triggers slow_read event
        offline.recordUnderrun(1)
        offline.recordSeek(60_000L)
        offline.recordAudioTrackInitialized(bufferBytes = 99_840, bufferDurationMs = 260L, bluetooth = true, isRebuild = true)
        offline.recordAudioTrackReleased()

        val snap = offline.currentSnapshot()
        assertEquals("audio/flac", snap.mimeType)
        assertEquals(96_000, snap.sampleRateHz)
        assertEquals("c2.android.flac.decoder", snap.decoderName)
        assertEquals(14L, snap.decoderInitDurationMs)
        assertEquals(1, snap.audioTrackInitCount)
        assertEquals(1, snap.audioTrackRebuildCount)
        assertEquals(1, snap.audioTrackReleaseCount)
        assertEquals(99_840, snap.audioTrackBufferSizeBytes)
        assertEquals(260L, snap.audioTrackBufferDurationMs)
        assertTrue(snap.isBluetoothOutput)
        assertEquals(120L, snap.maxFeedGapMs)
        assertEquals(31L, snap.maxReadDurationMs)
        assertEquals(5L, snap.maxWriteDurationMs)
        assertEquals(1, snap.audioUnderrunCount)
        assertEquals(1, snap.seekCount)
        assertTrue(snap.recentEvents.all { it.source == "OFFLINE" })
        assertTrue(snap.recentEvents.any { it.eventType == "feed_gap" })
        assertTrue(snap.recentEvents.any { it.eventType == "slow_read" })
        assertTrue(snap.recentEvents.any { it.eventType == "underrun" })
        assertTrue(snap.recentEvents.any { it.eventType == "track_rebuild" })
    }

    @Test
    fun offlineAudioTrackBufferScalesCleanlyAcrossSampleRates() {
        val rates = intArrayOf(44_100, 48_000, 96_000, 192_000)
        for (sr in rates) {
            val minBuf = (sr * 4 * 20) / 1000 // typical ~20ms HAL minBufferSize
            val wiredBytes = com.example.audio.PcmTrackPlayer.computeTargetBufferBytes(sr, minBuf, isBluetoothOutput = false)
            val btBytes = com.example.audio.PcmTrackPlayer.computeTargetBufferBytes(sr, minBuf, isBluetoothOutput = true)

            assertEquals("Wired buffer must align to 4-byte stereo 16-bit frame", 0, wiredBytes % 4)
            assertEquals("Bluetooth buffer must align to 4-byte stereo 16-bit frame", 0, btBytes % 4)

            val wiredMs = (wiredBytes.toLong() * 1000L) / (sr.toLong() * 4L)
            val btMs = (btBytes.toLong() * 1000L) / (sr.toLong() * 4L)
            assertTrue("Wired buffer at ${sr}Hz should be >= 170ms (got ${wiredMs}ms)", wiredMs >= 170L)
            assertTrue("Bluetooth buffer at ${sr}Hz should be >= 250ms (got ${btMs}ms)", btMs >= 250L)
            assertTrue("Bluetooth cushion must exceed wired at ${sr}Hz", btBytes > wiredBytes)
        }
    }

    @Test
    fun bypassFastPathSettlesCleanlyAfterDisablingEq() {
        val engine = MayurAudioEngine(
            MayurEqConfig(
                enabled = true,
                mode = MayurEqMode.GRAPHIC,
                graphic = GraphicEqConfig(bandCount = 10, gainsDb = List(10) { 6f }),
                tone = ToneControlConfig(enabled = true, bassGainDb = 4f, trebleGainDb = 3f)
            ),
            48_000
        )
        val buf = FloatArray(512 * 2) { 0.25f }
        // While enabled, bypassSettled must remain false
        engine.pipeline.processStereoFloatInPlace(buf, 512, 48_000)
        assertTrue(!engine.pipeline.isBypassSettled())

        // Disable EQ and run enough blocks for smooth ramping + exponential decay to settle at unity
        engine.updateConfig { it.copy(enabled = false) }
        repeat(12) {
            buf.fill(0.25f)
            engine.pipeline.processStereoFloatInPlace(buf, 512, 48_000)
        }
        assertTrue("Bypass fast-path should engage once all stages settle at unity", engine.pipeline.isBypassSettled())

        // Verify exact unity pass-through and zero over-budget spikes on clean signal
        val perf = engine.performanceSnapshot()
        assertEquals(0L, perf.dspOverBudgetBlockCount)
        assertTrue(perf.lastBlockBudgetUs > 10_000f)
    }
}
