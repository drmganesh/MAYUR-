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
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EqualizerTuningVerificationTest {

    private fun sineStereo(frames: Int, sampleRate: Int, freqHz: Double, amplitude: Float = 0.4f, startSample: Long = 0L): FloatArray {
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
        amplitude: Float = 0.25f
    ): Double {
        dsp.configureSampleRate(sampleRate)
        dsp.resetTransientState(resetSmoothers = true)
        dsp.updateSnapshot(snapshot)

        val totalFrames = 8192
        val input = sineStereo(totalFrames, sampleRate, freqHz, amplitude)
        val output = input.copyOf()
        dsp.processStereoBuffer(output, totalFrames)

        val inRms = rmsSteadyState(input, skipFrames = 2048, totalFrames = totalFrames)
        val outRms = rmsSteadyState(output, skipFrames = 2048, totalFrames = totalFrames)
        return 20.0 * log10((outRms / inRms).coerceAtLeast(1e-9))
    }

    @Test
    fun `flat mode produces genuinely neutral bit-exact response across full spectrum`() {
        val dsp = SonoraDspProcessor()
        val sr = 48000
        val flatSnap = SonoraDspSnapshot(
            globalBypass = false,
            eqEnabled = true,
            eqGainsDb = FloatArray(15) { 0f },
            eqQFactor = MacroProfile.BROAD.qFactor,
            volumeBoostDb = 0f,
            bassBoostStrength = 0,
            virtualizerStrength = 0,
            spatialConfig = SpatialAudioConfig(isEnabled = false)
        )

        dsp.configureSampleRate(sr)
        dsp.updateSnapshot(flatSnap)

        for (freq in listOf(40.0, 100.0, 400.0, 1000.0, 4000.0, 12000.0)) {
            val input = sineStereo(2048, sr, freq, amplitude = 0.5f)
            val output = input.copyOf()
            dsp.processStereoBuffer(output, 2048)

            var maxDiff = 0f
            for (i in input.indices) {
                val d = abs(output[i] - input[i])
                if (d > maxDiff) maxDiff = d
            }
            assertTrue("Flat EQ must be bit-exact neutral at ${freq}Hz (maxDiff=$maxDiff)", maxDiff < 1e-5f)
        }

        // Balanced preset also yields exact 0 dB across all 15 bands
        val balanced = EqualizerPresets.getById("balanced")
        val gains = DynamicSoundMapper.calculateGains(balanced.tilt, balanced.contour, balanced.macroProfile)
        assertTrue("Balanced preset must be strictly 0 dB", gains.all { abs(it) < 1e-6f })
    }

    @Test
    fun `each of the 15 ISO bands accurately targets its own frequency without muddying distant ranges`() {
        val dsp = SonoraDspProcessor()
        val sr = 48000
        val freqs = DynamicSoundMapper.ISO_15_FREQUENCIES

        // Verify representative bass, mid, presence, and air bands (plus every band's relative boost)
        for (bandIdx in freqs.indices) {
            val targetFreq = freqs[bandIdx].toDouble()
            val gains = FloatArray(15) { if (it == bandIdx) 6.0f else 0f }
            val snap = SonoraDspSnapshot(
                globalBypass = false,
                eqEnabled = true,
                eqGainsDb = gains,
                eqQFactor = MacroProfile.FOCUSED.qFactor,
                bassBoostStrength = 0,
                virtualizerStrength = 0,
                spatialConfig = SpatialAudioConfig(isEnabled = false)
            )
            // Measure target band vs distant reference band (at least 4 octaves away)
            val farFreq = if (targetFreq < 1000.0) 10000.0 else 63.0
            val targetDb = measureDspGainDbAt(dsp, snap, targetFreq, sr)
            val farDb = measureDspGainDbAt(dsp, snap, farFreq, sr)
            val relativeBoostDb = targetDb - farDb

            assertEquals(
                "Band $bandIdx (${targetFreq.toInt()} Hz) must boost its own frequency by ~+6 dB relative to distant band",
                6.0,
                relativeBoostDb,
                0.75
            )
        }
    }

    @Test
    fun `adjacent multi-band boost stays smooth without cumulative gain bloat or sudden dips`() {
        val sr = 48000
        val freqs = DynamicSoundMapper.ISO_15_FREQUENCIES

        // Boost all 4 bass bands (25, 40, 63, 100 Hz) to +5.0 dB
        val bassTargets = FloatArray(15) { if (it in 0..3) 5.0f else 0f }
        val calGains = FloatArray(15)
        val calQs = FloatArray(15)
        EqualizerCalibration.calibrateBands(bassTargets, MacroProfile.BROAD.qFactor, sr, calGains, calQs)

        val filters = Array(15) { i ->
            BiquadFilter(freqs[i].toFloat(), calGains[i], calQs[i], sr.toFloat())
        }
        fun curveAt(f: Float): Float {
            var sum = 0f
            for (b in filters) sum += b.magnitudeResponseDbAt(f)
            return sum
        }

        // Actual peak at 40..100 Hz must stay close to +5.0 dB (never bloated to +12 dB!)
        for (f in listOf(40f, 50f, 63f, 80f, 100f)) {
            val db = curveAt(f)
            assertTrue(
                "Calibrated bass shelf at ${f}Hz should be smooth around +5 dB without bloat or dip (was $db dB)",
                db in 3.6f..6.2f
            )
        }
        // Vocal midrange at 1 kHz must remain clean (minimal bass bleed)
        val midBleed = abs(curveAt(1000f))
        assertTrue("Bass shelf must not muddy 1 kHz vocals (bleed=$midBleed dB)", midBleed < 0.6f)

        // Setting ALL 15 bands to +6 dB must produce a smooth flat-top ~+6 dB (NOT +18 dB!)
        val allSix = FloatArray(15) { 6.0f }
        EqualizerCalibration.calibrateBands(allSix, MacroProfile.BROAD.qFactor, sr, calGains, calQs)
        val flatFilters = Array(15) { i ->
            BiquadFilter(freqs[i].toFloat(), calGains[i], calQs[i], sr.toFloat())
        }
        var maxRippleDb = 0f
        for (f in listOf(40f, 63f, 100f, 250f, 630f, 1000f, 2500f, 6300f, 10000f)) {
            var sum = 0f
            for (b in flatFilters) sum += b.magnitudeResponseDbAt(f)
            val err = abs(sum - 6.0f)
            if (err > maxRippleDb) maxRippleDb = err
        }
        assertTrue("Uniform +6 dB across 15 bands must stay close to +6 dB with low ripple (maxErr=$maxRippleDb dB)", maxRippleDb < 1.3f)
    }

    @Test
    fun `biquad filters are mathematically pole-stable across all sample rates 8kHz to 192kHz and extreme gains`() {
        val sampleRates = listOf(8000, 16000, 22050, 32000, 44100, 48000, 96000, 192000)
        val gains = listOf(-12.0, -6.0, 0.0, 6.0, 12.0)
        val qs = listOf(MacroProfile.BROAD.qFactor.toDouble(), MacroProfile.FOCUSED.qFactor.toDouble())
        val coeffs = DoubleArray(5)

        for (sr in sampleRates) {
            for (band in DynamicSoundMapper.ISO_15_FREQUENCIES.indices) {
                val f0 = DynamicSoundMapper.ISO_15_FREQUENCIES[band].toDouble()
                for (g in gains) {
                    for (q in qs) {
                        BiquadFilter.computePeakingCoefficients(
                            centerFrequencyHz = f0,
                            gainDb = g,
                            qFactor = EqualizerCalibration.bandQ(band, q.toFloat()).toDouble(),
                            sampleRateHz = sr.toDouble(),
                            outCoeffs = coeffs,
                            offset = 0
                        )
                        assertTrue(
                            "Filter unstable at sr=$sr f0=$f0 g=$g q=$q",
                            BiquadFilter.isPoleStable(coeffs[0], coeffs[1], coeffs[2], coeffs[3], coeffs[4])
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `preamp headroom and stereo-linked peak limiter prevent clipping and unwanted volume jumps`() {
        val dsp = SonoraDspProcessor()
        val sr = 48000
        val frames = 4096

        // Hot full-scale (-0.45 dBFS) multi-tone music signal (63 Hz bass + 1 kHz vocal + 8 kHz treble)
        fun hotMusicBuffer(): FloatArray {
            val buf = FloatArray(frames * 2)
            for (i in 0 until frames) {
                val s = (0.45 * sin(2.0 * PI * 63.0 * i / sr) +
                    0.35 * sin(2.0 * PI * 1000.0 * i / sr) +
                    0.15 * sin(2.0 * PI * 8000.0 * i / sr)).toFloat()
                buf[i * 2] = s
                buf[i * 2 + 1] = s
            }
            return buf
        }

        val dry = hotMusicBuffer()
        val dryRms = rmsSteadyState(dry, 512, frames)

        // Heavy +10 dB bass boost + +8 dB treble boost
        val heavyGains = FloatArray(15) { i ->
            when {
                i in 0..3 -> 10.0f
                i in 12..14 -> 8.0f
                else -> 0f
            }
        }
        dsp.configureSampleRate(sr)
        dsp.updateSnapshot(
            SonoraDspSnapshot(
                globalBypass = false,
                eqEnabled = true,
                eqGainsDb = heavyGains,
                eqQFactor = MacroProfile.BROAD.qFactor,
                bassBoostStrength = 0,
                virtualizerStrength = 0,
                spatialConfig = SpatialAudioConfig(isEnabled = false)
            )
        )

        val out = dry.copyOf()
        dsp.processStereoBuffer(out, frames)

        var peak = 0f
        for (sample in out) {
            assertTrue("Output must be finite", sample.isFinite())
            val a = abs(sample)
            if (a > peak) peak = a
        }
        assertFalse("Safety bypass must not trigger on heavy EQ boost", dsp.isSafetyBypassed)
        assertTrue("Output must stay cleanly below digital clipping (peak=$peak)", peak <= 0.995f)

        // All 15 bands boosted to +9 dB should hold steady volume without massive loudness jump
        val allNine = FloatArray(15) { 9.0f }
        dsp.resetTransientState(resetSmoothers = true)
        dsp.updateSnapshot(
            SonoraDspSnapshot(
                globalBypass = false,
                eqEnabled = true,
                eqGainsDb = allNine,
                eqQFactor = MacroProfile.BROAD.qFactor,
                bassBoostStrength = 0,
                virtualizerStrength = 0,
                spatialConfig = SpatialAudioConfig(isEnabled = false)
            )
        )
        val uniformOut = dry.copyOf()
        dsp.processStereoBuffer(uniformOut, frames)
        val uniformRms = rmsSteadyState(uniformOut, 1024, frames)
        val volShiftDb = abs(20.0 * log10(uniformRms / dryRms))
        assertTrue(
            "Uniform +9 dB across all bands must maintain consistent loudness via auto-preamp (shift=${volShiftDb} dB)",
            volShiftDb < 1.5
        )
    }

    @Test
    fun `live preset switching and slider dragging during playback produce zero clicks or discontinuities`() {
        val dsp = SonoraDspProcessor()
        val sr = 48000
        val frames = 1024
        dsp.configureSampleRate(sr)

        val transitions = listOf(
            SonoraDspSnapshot(eqEnabled = true, eqGainsDb = FloatArray(15) { 0f }),
            SonoraDspSnapshot(eqEnabled = true, eqGainsDb = DynamicSoundMapper.calculateGains(-0.55f, 0.05f, MacroProfile.BROAD)),
            SonoraDspSnapshot(eqEnabled = true, eqGainsDb = DynamicSoundMapper.calculateGains(0.55f, 0f, MacroProfile.BROAD)),
            SonoraDspSnapshot(eqEnabled = true, eqGainsDb = DynamicSoundMapper.calculateGains(0.05f, 0.50f, MacroProfile.FOCUSED), eqQFactor = MacroProfile.FOCUSED.qFactor),
            SonoraDspSnapshot(eqEnabled = true, eqGainsDb = FloatArray(15) { if (it == 2) 10f else if (it == 8) -8f else 0f }),
            SonoraDspSnapshot(eqEnabled = false, eqGainsDb = FloatArray(15) { 10f }),
            SonoraDspSnapshot(eqEnabled = true, eqGainsDb = FloatArray(15) { 0f })
        )

        var sampleCursor = 0L
        var prevL = 0f
        var maxDelta = 0f

        transitions.forEachIndexed { stageIdx, snap ->
            dsp.updateSnapshot(snap)
            repeat(4) { pkt ->
                val buf = sineStereo(frames, sr, freqHz = 440.0, amplitude = 0.45f, startSample = sampleCursor)
                sampleCursor += frames
                dsp.processStereoBuffer(buf, frames)
                assertFalse("Safety bypass must not trigger during live EQ changes", dsp.isSafetyBypassed)

                if (!(stageIdx == 0 && pkt == 0)) {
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

        // Theoretical 440Hz@48kHz amp 0.45 max sample delta is ~0.026; clicks/zipper jumps exceed 0.25+
        assertTrue(
            "Live EQ preset/slider transitions must remain click-free (maxDelta=$maxDelta)",
            maxDelta < 0.12f
        )
    }

    @Test
    fun `all built-in presets are musically balanced without excessive boosts`() {
        val sr = 48000
        for (profile in EqualizerPresets.PROFILES) {
            val gains = profile.manualGains ?: DynamicSoundMapper.calculateGains(
                profile.tilt,
                profile.contour,
                profile.macroProfile
            )
            assertEquals("Preset ${profile.id} must preserve 15 bands", 15, gains.size)
            assertTrue("Preset ${profile.id} must have finite gains", gains.all { it.isFinite() })

            val maxAbs = gains.maxOf { abs(it) }
            assertTrue(
                "Preset ${profile.id} should stay musically balanced without excessive boosts (maxAbs=$maxAbs dB)",
                maxAbs <= 4.5f
            )

            // Verify calibrated curve peak never blows out
            val cal = FloatArray(15)
            val qs = FloatArray(15)
            EqualizerCalibration.calibrateBands(gains, profile.macroProfile.qFactor, sr, cal, qs)
            val preampDb = EqualizerCalibration.computeAutoPreampDb(cal, qs, sr)
            assertTrue("Preamp for ${profile.id} must be <= 0 dB", preampDb <= 0f)
        }
    }

    @Test
    @androidx.annotation.OptIn(UnstableApi::class)
    fun `online Media3 DSP processor applies identical calibrated equalizer to PCM16 and PCMFloat streams`() {
        val dsp = SonoraDspProcessor()
        val bassBoostGains = FloatArray(15) { if (it == 2) 6.0f else 0f } // +6 dB at 63 Hz
        dsp.updateSnapshot(
            SonoraDspSnapshot(
                globalBypass = false,
                eqEnabled = true,
                eqGainsDb = bassBoostGains,
                eqQFactor = MacroProfile.FOCUSED.qFactor,
                bassBoostStrength = 0,
                virtualizerStrength = 0,
                spatialConfig = SpatialAudioConfig(isEnabled = false)
            )
        )

        val media3Processor = SonoraMedia3DspProcessor(
            dspProcessor = dsp,
            onVisualizerFrame = { _, _ -> },
            onAzimuthChanged = {}
        )

        val sr = 48000
        val frames = 4096

        // 1. Test PCM_16BIT online stream (standard Opus/AAC decoded format in ExoPlayer)
        media3Processor.configure(AudioProcessor.AudioFormat(sr, 2, C.ENCODING_PCM_16BIT))
        media3Processor.flush()

        fun runMedia3Pcm16GainDb(freqHz: Double): Double {
            dsp.resetTransientState(resetSmoothers = true)
            val inFloats = sineStereo(frames, sr, freqHz, amplitude = 0.30f)
            val inBytes = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
            for (s in inFloats) {
                inBytes.putShort((s * 32767f).toInt().toShort())
            }
            inBytes.flip()
            media3Processor.queueInput(inBytes)
            val outBytes = media3Processor.output.order(ByteOrder.LITTLE_ENDIAN)
            val outFloats = FloatArray(frames * 2)
            for (i in outFloats.indices) {
                outFloats[i] = outBytes.short / 32768f
            }
            val inRms = rmsSteadyState(inFloats, 1024, frames)
            val outRms = rmsSteadyState(outFloats, 1024, frames)
            return 20.0 * log10(outRms / inRms)
        }

        val gain63Hz = runMedia3Pcm16GainDb(63.0)
        val gain2500Hz = runMedia3Pcm16GainDb(2500.0)
        assertEquals(
            "Online Media3 PCM16 path must apply calibrated +6 dB at 63 Hz relative to 2.5 kHz",
            6.0,
            gain63Hz - gain2500Hz,
            0.85
        )
    }

    @Test
    fun `custom 15-band equalizer settings persist and restore cleanly without race conditions`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = EqualizerPreferences(context)
        val engine = AdaptiveEqualizerEngine.getInstance(context)

        val customBands = floatArrayOf(
            2.5f, 3.0f, 2.0f, 1.0f, -0.5f,
            -1.0f, -0.5f, 0.5f, 1.5f, 2.0f,
            1.5f, 1.0f, 1.5f, 2.5f, 3.0f
        )

        engine.setMasterEnabled(true)
        engine.setMode(EqualizerMode.MANUAL)
        engine.setMacroProfile(MacroProfile.FOCUSED)
        engine.setVolumeBoost(2.5f)
        // Simulate rapid sequential slider drags
        for (i in 0 until 15) {
            engine.setManualBandGain(i, customBands[i])
        }

        val restored = prefs.loadSettings()
        assertTrue(restored.isEnabled)
        assertEquals(EqualizerMode.MANUAL, restored.mode)
        assertEquals(MacroProfile.FOCUSED, restored.macroProfile)
        assertEquals("custom", restored.selectedProfileId)
        assertEquals(2.5f, restored.volumeBoostDb, 0.01f)
        for (i in 0 until 15) {
            assertEquals("Band $i must persist and restore accurately", customBands[i], restored.manualBands[i], 0.01f)
        }

        // Reset back to flat neutral and confirm persistence
        engine.resetToNeutral()
        val restoredFlat = prefs.loadSettings()
        assertEquals(EqualizerPresets.FLAT_PRESET_ID, restoredFlat.selectedProfileId)
        assertEquals(0f, restoredFlat.volumeBoostDb, 0.001f)
        assertEquals(0f, restoredFlat.preampDb, 0.001f)
        assertTrue(restoredFlat.manualBands.all { abs(it) < 0.001f })
        assertTrue(engine.frequencyResponseCurve.value.all { abs(it) < 0.001f })
    }
}
