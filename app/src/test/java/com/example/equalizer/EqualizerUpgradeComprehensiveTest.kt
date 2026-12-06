package com.example.equalizer

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import com.example.audio.SonoraDspProcessor
import com.example.audio.SonoraDspSnapshot
import com.example.model.SpatialAudioConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import playback.SonoraMedia3DspProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36]) // Verify Android 8.0 (API 26) through Android 16 (API 36)
class EqualizerUpgradeComprehensiveTest {

    private fun sineStereo(
        frames: Int,
        sampleRate: Int,
        freqHz: Double,
        amplitude: Float = 0.3f,
        startSample: Long = 0L
    ): FloatArray {
        val buf = FloatArray(frames * 2)
        for (i in 0 until frames) {
            val s = (sin(2.0 * PI * freqHz * (startSample + i) / sampleRate) * amplitude).toFloat()
            buf[i * 2] = s
            buf[i * 2 + 1] = s
        }
        return buf
    }

    private fun rmsSteadyState(buf: FloatArray, skipFrames: Int, totalFrames: Int): Double {
        var sumSq = 0.0
        var count = 0
        for (i in skipFrames until totalFrames) {
            val l = buf[i * 2].toDouble()
            sumSq += l * l
            count++
        }
        return sqrt(sumSq / count.coerceAtLeast(1))
    }

    private fun measureDspGainDbAt(
        dsp: SonoraDspProcessor,
        snapshot: SonoraDspSnapshot,
        freqHz: Double,
        sampleRate: Int = 48000,
        amplitude: Float = 0.15f
    ): Double {
        dsp.configureSampleRate(sampleRate)
        dsp.resetTransientState(resetSmoothers = true)
        dsp.updateSnapshot(snapshot)

        val isSubBass = freqHz < 120.0
        val totalFrames = if (isSubBass) 24576 else 8192
        val skipFrames = if (isSubBass) 16384 else 2048
        val input = sineStereo(totalFrames, sampleRate, freqHz, amplitude)
        val output = input.copyOf()
        dsp.processStereoBuffer(output, totalFrames)

        val inRms = rmsSteadyState(input, skipFrames = skipFrames, totalFrames = totalFrames)
        val outRms = rmsSteadyState(output, skipFrames = skipFrames, totalFrames = totalFrames)
        return 20.0 * log10((outRms / inRms).coerceAtLeast(1e-9))
    }

    @Test
    fun `all 15 ISO bands operate independently across full minus15 to plus15 dB range`() {
        val expectedFreqs = intArrayOf(
            25, 40, 63, 100, 160, 250, 400, 630, 1000, 1600, 2500, 4000, 6300, 10000, 16000
        )
        assertTrue(expectedFreqs.contentEquals(DynamicSoundMapper.ISO_15_FREQUENCIES))

        val dsp = SonoraDspProcessor()
        val sr = 48000

        for (bandIdx in expectedFreqs.indices) {
            val f0 = expectedFreqs[bandIdx].toDouble()
            val farFreq = if (f0 < 1000.0) 10000.0 else 63.0

            // Test extreme +15 dB boost on single band
            val boostGains = FloatArray(15) { if (it == bandIdx) 15.0f else 0f }
            val boostSnap = SonoraDspSnapshot(
                globalBypass = false,
                eqEnabled = true,
                eqGainsDb = boostGains,
                eqQFactor = MacroProfile.FOCUSED.qFactor,
                bassBoostStrength = 0,
                virtualizerStrength = 0,
                spatialConfig = SpatialAudioConfig(isEnabled = false)
            )
            val targetBoostDb = measureDspGainDbAt(dsp, boostSnap, f0, sr, amplitude = 0.12f)
            val farBoostDb = measureDspGainDbAt(dsp, boostSnap, farFreq, sr, amplitude = 0.12f)
            assertEquals(
                "Band $bandIdx (${f0.toInt()} Hz) +15 dB boost relative to far band",
                15.0,
                targetBoostDb - farBoostDb,
                1.2
            )

            // Test extreme -15 dB cut on single band
            val cutGains = FloatArray(15) { if (it == bandIdx) -15.0f else 0f }
            val cutSnap = boostSnap.copy(eqGainsDb = cutGains)
            val targetCutDb = measureDspGainDbAt(dsp, cutSnap, f0, sr, amplitude = 0.25f)
            val farCutDb = measureDspGainDbAt(dsp, cutSnap, farFreq, sr, amplitude = 0.25f)
            assertEquals(
                "Band $bandIdx (${f0.toInt()} Hz) -15 dB cut relative to far band",
                -15.0,
                targetCutDb - farCutDb,
                1.2
            )
        }
    }

    @Test
    fun `all 16 professional presets exist, are genuinely distinct, and apply cleanly`() {
        val expectedNames = listOf(
            "Flat",
            "Bass Boost",
            "Deep Bass",
            "Treble Boost",
            "Vocal",
            "Acoustic",
            "Classical",
            "Jazz",
            "Rock",
            "Pop",
            "Electronic",
            "Hip-Hop",
            "R&B",
            "Dance",
            "Podcast",
            "Night Mode"
        )
        val presets = EqualizerPresets.AUDIO_PRESETS
        assertEquals("Must provide all 16 professional audio presets", 16, presets.size)
        assertEquals(expectedNames, presets.map { it.name })

        // Verify Flat is strictly neutral 0.0 dB
        val flat = EqualizerPresets.getAudioPresetById(EqualizerPresets.FLAT_PRESET_ID)
        assertNotNull(flat)
        assertTrue("Flat must be 0 dB across all 15 bands", flat!!.manualGains!!.all { it == 0f })

        // Verify every preset pair has genuinely distinct 15-band tuning (minimum L2 distance >= 2.2 dB)
        for (i in presets.indices) {
            val gA = presets[i].manualGains!!
            assertEquals(15, gA.size)
            assertTrue(gA.all { it.isFinite() && it in EqualizerCalibration.MIN_GAIN_DB..EqualizerCalibration.MAX_GAIN_DB })
            for (j in i + 1 until presets.size) {
                val gB = presets[j].manualGains!!
                var sqSum = 0.0
                for (b in 0 until 15) {
                    val d = (gA[b] - gB[b]).toDouble()
                    sqSum += d * d
                }
                val dist = sqrt(sqSum)
                assertTrue(
                    "Presets '${presets[i].name}' and '${presets[j].name}' are too similar (L2=$dist dB)",
                    dist >= 2.2
                )
            }
        }

        // Verify Night Mode has dynamic range compression enabled and actually reduces loud-vs-quiet ratio
        val nightMode = EqualizerPresets.getAudioPresetById("night_mode")!!
        assertTrue("Night Mode must enable dynamic range compression", nightMode.nightModeCompression)

        val dsp = SonoraDspProcessor()
        val sr = 48000
        val nightSnap = SonoraDspSnapshot(
            globalBypass = false,
            eqEnabled = true,
            eqGainsDb = FloatArray(15) { 0f },
            nightModeCompression = true,
            bassBoostStrength = 0,
            virtualizerStrength = 0,
            spatialConfig = SpatialAudioConfig(isEnabled = false)
        )
        val quietIn = sineStereo(4096, sr, 1000.0, amplitude = 0.08f)
        val loudIn = sineStereo(4096, sr, 1000.0, amplitude = 0.80f)
        val inputDynamicRatioDb = 20.0 * log10(
            rmsSteadyState(loudIn, 1024, 4096) / rmsSteadyState(quietIn, 1024, 4096)
        )

        dsp.configureSampleRate(sr)
        dsp.resetTransientState(resetSmoothers = true)
        dsp.updateSnapshot(nightSnap)
        val quietOut = quietIn.copyOf()
        dsp.processStereoBuffer(quietOut, 4096)

        dsp.resetTransientState(resetSmoothers = true)
        dsp.updateSnapshot(nightSnap)
        val loudOut = loudIn.copyOf()
        dsp.processStereoBuffer(loudOut, 4096)

        val outputDynamicRatioDb = 20.0 * log10(
            rmsSteadyState(loudOut, 1500, 4096) / rmsSteadyState(quietOut, 1500, 4096)
        )
        assertTrue(
            "Night Mode must reduce dynamic intensity (in=${inputDynamicRatioDb} dB, out=${outputDynamicRatioDb} dB)",
            outputDynamicRatioDb < inputDynamicRatioDb - 5.0
        )
    }

    @Test
    fun `preset switching, Custom auto-label, custom preservation, Reset to Flat, and persistence across restart`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = AdaptiveEqualizerEngine.getInstance(context)

        // 1. Select Rock preset immediately
        engine.setMasterEnabled(true)
        engine.setMode(EqualizerMode.MANUAL)
        engine.selectSoundProfile("rock")
        assertEquals("rock", engine.settings.value.selectedProfileId)
        assertEquals("Rock", EqualizerPresets.resolveDisplayName(engine.settings.value.selectedProfileId))
        val rockPreset = EqualizerPresets.getAudioPresetById("rock")!!
        assertTrue(rockPreset.manualGains!!.contentEquals(engine.settings.value.manualBands))

        // 2. Manual slider drag switches label to Custom and preserves custom bands
        engine.setManualBandGain(0, 14.5f)
        engine.setManualBandGain(8, -13.5f)
        engine.setPreampDb(-3.5f)
        assertEquals(EqualizerPresets.CUSTOM_PRESET_ID, engine.settings.value.selectedProfileId)
        assertEquals("Custom", EqualizerPresets.resolveDisplayName(engine.settings.value.selectedProfileId))
        assertEquals(14.5f, engine.settings.value.manualBands[0], 0.01f)
        assertEquals(-13.5f, engine.settings.value.manualBands[8], 0.01f)
        assertEquals(-3.5f, engine.settings.value.preampDb, 0.01f)

        // 3. Switch to Jazz preset — custom curve must stay preserved
        engine.selectSoundProfile("jazz")
        assertEquals("jazz", engine.settings.value.selectedProfileId)
        assertEquals(14.5f, engine.settings.value.customBands[0], 0.01f)
        assertEquals(-13.5f, engine.settings.value.customBands[8], 0.01f)
        assertEquals(-3.5f, engine.settings.value.customPreampDb, 0.01f)

        // 4. Simulate app restart by reloading from local SharedPreferences
        engine.reloadFromPreferences()
        assertEquals("jazz", engine.settings.value.selectedProfileId)
        assertEquals(14.5f, engine.settings.value.customBands[0], 0.01f)
        assertEquals(-13.5f, engine.settings.value.customBands[8], 0.01f)

        // 5. Recall preserved Custom configuration
        engine.restoreCustomPreset()
        assertEquals(EqualizerPresets.CUSTOM_PRESET_ID, engine.settings.value.selectedProfileId)
        assertEquals(14.5f, engine.settings.value.manualBands[0], 0.01f)
        assertEquals(-13.5f, engine.settings.value.manualBands[8], 0.01f)
        assertEquals(-3.5f, engine.settings.value.preampDb, 0.01f)

        // 6. Reset to Flat produces neutral 0 dB across all 15 bands and 0 dB preamp
        engine.resetToFlat()
        assertEquals(EqualizerPresets.FLAT_PRESET_ID, engine.settings.value.selectedProfileId)
        assertEquals("Flat", EqualizerPresets.resolveDisplayName(engine.settings.value.selectedProfileId))
        assertEquals(0f, engine.settings.value.preampDb, 0.001f)
        assertEquals(0f, engine.autoHeadroomDb.value, 0.001f)
        assertTrue(engine.settings.value.manualBands.all { it == 0f })
        assertFalse(engine.settings.value.nightModeCompression)
    }

    @Test
    fun `preamp and automatic headroom prevent digital clipping even at maximum plus15 dB boosts`() {
        val dsp = SonoraDspProcessor()
        val sr = 48000
        val frames = 4096

        val input = FloatArray(frames * 2)
        for (i in 0 until frames) {
            val s = (0.45 * sin(2.0 * PI * 63.0 * i / sr) +
                0.35 * sin(2.0 * PI * 1000.0 * i / sr) +
                0.15 * sin(2.0 * PI * 6300.0 * i / sr)).toFloat()
            input[i * 2] = s
            input[i * 2 + 1] = s
        }

        // Max +15 dB across multiple bands + positive +6 dB user preamp
        val maxBoostSnap = SonoraDspSnapshot(
            globalBypass = false,
            eqEnabled = true,
            eqGainsDb = FloatArray(15) { if (it in 0..4 || it in 10..14) 15.0f else 0f },
            eqPreampDb = 6.0f,
            eqQFactor = MacroProfile.BROAD.qFactor,
            bassBoostStrength = 0,
            virtualizerStrength = 0,
            spatialConfig = SpatialAudioConfig(isEnabled = false)
        )

        dsp.configureSampleRate(sr)
        dsp.updateSnapshot(maxBoostSnap)
        val out = input.copyOf()
        dsp.processStereoBuffer(out, frames)

        var peak = 0f
        for (s in out) {
            assertTrue("Sample must remain finite", s.isFinite())
            val a = abs(s)
            if (a > peak) peak = a
        }
        assertFalse("Safety bypass must not trigger under max +15 dB EQ + preamp", dsp.isSafetyBypassed)
        assertTrue("Digital peak must stay strictly below clipping ceiling (peak=$peak)", peak <= 0.995f)

        // Negative preamp (-6 dB) cleanly attenuates output relative to unity preamp
        val flatUnity = SonoraDspSnapshot(
            globalBypass = false,
            eqEnabled = true,
            eqGainsDb = FloatArray(15) { 0f },
            eqPreampDb = 0f,
            bassBoostStrength = 0,
            virtualizerStrength = 0,
            spatialConfig = SpatialAudioConfig(isEnabled = false)
        )
        val flatAtten = flatUnity.copy(eqPreampDb = -6.0f)
        val unityDb = measureDspGainDbAt(dsp, flatUnity, 1000.0, sr, amplitude = 0.4f)
        val attenDb = measureDspGainDbAt(dsp, flatAtten, 1000.0, sr, amplitude = 0.4f)
        assertEquals("-6 dB preamp must attenuate cleanly by 6 dB", -6.0, attenDb - unityDb, 0.25)
    }

    @Test
    fun `switching all 16 presets continuously during playback causes zero clicks or dropouts`() {
        val dsp = SonoraDspProcessor()
        val sr = 48000
        val frames = 1024
        dsp.configureSampleRate(sr)

        var sampleCursor = 0L
        var prevL = 0f
        var maxDelta = 0f

        EqualizerPresets.AUDIO_PRESETS.forEachIndexed { idx, preset ->
            dsp.updateSnapshot(
                SonoraDspSnapshot(
                    globalBypass = false,
                    eqEnabled = true,
                    eqGainsDb = preset.manualGains!!.copyOf(),
                    eqQFactor = preset.macroProfile.qFactor,
                    nightModeCompression = preset.nightModeCompression,
                    bassBoostStrength = 0,
                    virtualizerStrength = 0,
                    spatialConfig = SpatialAudioConfig(isEnabled = false)
                )
            )
            repeat(3) { pkt ->
                val buf = sineStereo(frames, sr, 440.0, amplitude = 0.40f, startSample = sampleCursor)
                sampleCursor += frames
                dsp.processStereoBuffer(buf, frames)
                assertFalse("Safety bypass must never trigger on preset ${preset.name}", dsp.isSafetyBypassed)

                if (!(idx == 0 && pkt == 0)) {
                    for (i in 0 until frames) {
                        val cur = buf[i * 2]
                        val d = abs(cur - prevL)
                        if (d > maxDelta) maxDelta = d
                        prevL = cur
                    }
                } else {
                    prevL = buf[(frames - 1) * 2]
                }
            }
        }

        assertTrue("Switching all 16 presets mid-playback must be click-free (maxDelta=$maxDelta)", maxDelta < 0.14f)
    }

    @Test
    @androidx.annotation.OptIn(UnstableApi::class)
    fun `audio session recreation and online-offline parity keep single active DSP chain`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = AdaptiveEqualizerEngine.getInstance(context)

        // Simulate audio session recreation across multiple sessions
        engine.selectSoundProfile("electronic")
        engine.attachToAudioSession(sessionId = 101, softwareDspHandled = true)
        assertEquals(101, engine.getCurrentAudioSessionId())
        assertTrue(engine.isUsingSoftwareDsp())

        engine.attachToAudioSession(sessionId = 202, softwareDspHandled = true)
        assertEquals(202, engine.getCurrentAudioSessionId())
        assertTrue(engine.isUsingSoftwareDsp())

        // Verify fallback attachment handles recreation gracefully on both Android 8 and 16 without throwing
        engine.attachToAudioSession(sessionId = 303, softwareDspHandled = false)
        engine.attachToAudioSession(sessionId = 404, softwareDspHandled = true)
        assertEquals(404, engine.getCurrentAudioSessionId())
        assertTrue(engine.isUsingSoftwareDsp())

        // Verify online Media3 PCM_FLOAT and offline PCM produce matching EQ gain
        val dspOffline = SonoraDspProcessor()
        val dspOnline = SonoraDspProcessor()
        val presetGains = EqualizerPresets.getAudioPresetById("rock")!!.manualGains!!.copyOf()
        val snap = SonoraDspSnapshot(
            globalBypass = false,
            eqEnabled = true,
            eqGainsDb = presetGains,
            eqQFactor = MacroProfile.FOCUSED.qFactor,
            bassBoostStrength = 0,
            virtualizerStrength = 0,
            spatialConfig = SpatialAudioConfig(isEnabled = false)
        )
        dspOffline.updateSnapshot(snap)
        dspOnline.updateSnapshot(snap)

        val sr = 48000
        val frames = 4096
        val offlineGain4k = measureDspGainDbAt(dspOffline, snap, 4000.0, sr, amplitude = 0.25f)

        val media3 = SonoraMedia3DspProcessor(
            dspProcessor = dspOnline,
            onVisualizerFrame = { _, _ -> },
            onAzimuthChanged = {}
        )
        media3.configure(AudioProcessor.AudioFormat(sr, 2, C.ENCODING_PCM_FLOAT))
        media3.flush()
        dspOnline.resetTransientState(resetSmoothers = true)

        val inFloats = sineStereo(frames, sr, 4000.0, amplitude = 0.25f)
        val inBytes = ByteBuffer.allocateDirect(frames * 8).order(ByteOrder.LITTLE_ENDIAN)
        for (s in inFloats) inBytes.putFloat(s)
        inBytes.flip()
        media3.queueInput(inBytes)
        val outBytes = media3.output.order(ByteOrder.LITTLE_ENDIAN)
        val outFloats = FloatArray(frames * 2) { outBytes.float }

        val onlineGain4k = 20.0 * log10(
            rmsSteadyState(outFloats, 1024, frames) / rmsSteadyState(inFloats, 1024, frames)
        )
        assertEquals(
            "Online Media3 and offline DSP paths must produce identical calibrated EQ response",
            offlineGain4k,
            onlineGain4k,
            0.25
        )
    }

    @Test
    fun `CPU processing budget and harmonic distortion remain cleanly within audiophile limits`() {
        val dsp = SonoraDspProcessor()
        val sr = 48000
        val rockGains = EqualizerPresets.getAudioPresetById("rock")!!.manualGains!!.copyOf()
        dsp.configureSampleRate(sr)
        dsp.updateSnapshot(
            SonoraDspSnapshot(
                globalBypass = false,
                eqEnabled = true,
                eqGainsDb = rockGains,
                eqQFactor = MacroProfile.FOCUSED.qFactor,
                bassBoostStrength = 0,
                virtualizerStrength = 0,
                spatialConfig = SpatialAudioConfig(isEnabled = false)
            )
        )

        // 1. THD check on steady-state 1 kHz sine through active 15-band EQ
        val n = 4096
        val testSignal = sineStereo(n, sr, freqHz = 1000.0, amplitude = 0.30f)
        dsp.processStereoBuffer(testSignal, n)

        // Measure fundamental (1 kHz) vs 2nd..5th harmonic energy using DFT
        fun dftMagAt(freqHz: Double): Double {
            var re = 0.0
            var im = 0.0
            val start = 1024
            val len = n - start
            val w = 2.0 * PI * freqHz / sr
            for (i in 0 until len) {
                val sample = testSignal[(start + i) * 2].toDouble()
                re += sample * cos(w * i)
                im -= sample * sin(w * i)
            }
            return sqrt(re * re + im * im) / len
        }

        val fund = dftMagAt(1000.0)
        var harmonicSq = 0.0
        for (h in 2..5) {
            val hm = dftMagAt(1000.0 * h)
            harmonicSq += hm * hm
        }
        val thdPercent = (sqrt(harmonicSq) / fund.coerceAtLeast(1e-9)) * 100.0
        assertTrue("Active 15-band EQ THD must remain ultra-low (< 0.5%, was $thdPercent%)", thdPercent < 0.5)

        // 2. CPU throughput check: process 1 full second (48,000 stereo frames in 1024-frame blocks)
        val block = sineStereo(1024, sr, 440.0, amplitude = 0.35f)
        // Warmup JIT
        repeat(10) { dsp.processStereoBuffer(block.copyOf(), 1024) }
        val startNs = System.nanoTime()
        repeat(47) {
            dsp.processStereoBuffer(block, 1024)
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
        assertTrue(
            "Processing 1 second of 48 kHz stereo PCM with all 15 bands active must run well faster than real-time (took ${elapsedMs}ms)",
            elapsedMs < 250.0
        )
    }
}
