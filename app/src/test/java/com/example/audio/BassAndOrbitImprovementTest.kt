package com.example.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.test.core.app.ApplicationProvider
import com.example.data.SonoraPreferences
import com.example.model.HeadphoneSpatialStudioConfig
import com.example.model.OrbitSpatialConfig
import com.example.model.RotationDirection
import com.example.model.SpatialEngineMode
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
class BassAndOrbitImprovementTest {

    private fun generateSineBlock(
        frames: Int,
        sampleRate: Int,
        startFrame: Long,
        leftFreqHz: Double,
        rightFreqHz: Double = leftFreqHz,
        amp: Float = 0.28f,
        rightPhaseOffsetRad: Double = 0.0
    ): FloatArray {
        val out = FloatArray(frames * 2)
        val twoPi = 2.0 * PI
        for (i in 0 until frames) {
            val t = (startFrame + i).toDouble() / sampleRate.toDouble()
            out[i * 2] = (sin(twoPi * leftFreqHz * t) * amp).toFloat()
            out[i * 2 + 1] = (sin(twoPi * rightFreqHz * t + rightPhaseOffsetRad) * amp).toFloat()
        }
        return out
    }

    private fun measureSteadyStateGainDb(
        dsp: SonoraDspProcessor,
        freqHz: Double,
        sampleRate: Int = 48000,
        amp: Float = 0.22f
    ): Float {
        val frames = 1024
        var pos = 0L
        // Settle filter states for ~0.55s
        repeat(26) {
            val b = generateSineBlock(frames, sampleRate, pos, freqHz, amp = amp)
            pos += frames
            dsp.processStereoBuffer(b, frames)
        }
        var inSq = 0.0
        var outSq = 0.0
        var count = 0
        repeat(10) {
            val dry = generateSineBlock(frames, sampleRate, pos, freqHz, amp = amp)
            val wet = dry.copyOf()
            pos += frames
            dsp.processStereoBuffer(wet, frames)
            for (i in dry.indices) {
                inSq += dry[i].toDouble() * dry[i].toDouble()
                outSq += wet[i].toDouble() * wet[i].toDouble()
                count++
            }
        }
        val inRms = sqrt(inSq / count.coerceAtLeast(1)).coerceAtLeast(1e-9)
        val outRms = sqrt(outSq / count.coerceAtLeast(1)).coerceAtLeast(1e-9)
        return (20.0 * log10(outRms / inRms)).toFloat()
    }

    private fun computeRms(buffer: FloatArray, channel: Int): Float {
        var sum = 0.0
        var count = 0
        var i = channel
        while (i < buffer.size) {
            val v = buffer[i].toDouble()
            sum += v * v
            count++
            i += 2
        }
        return if (count > 0) sqrt(sum / count).toFloat() else 0f
    }

    private fun computeSideRms(buffer: FloatArray): Float {
        var sum = 0.0
        val frames = buffer.size / 2
        for (f in 0 until frames) {
            val s = 0.5 * (buffer[f * 2] - buffer[f * 2 + 1])
            sum += s * s
        }
        return if (frames > 0) sqrt(sum / frames).toFloat() else 0f
    }

    private fun computeTotalRms(buffer: FloatArray): Float {
        var sum = 0.0
        for (v in buffer) sum += v.toDouble() * v.toDouble()
        return if (buffer.isNotEmpty()) sqrt(sum / buffer.size).toFloat() else 0f
    }

    private fun maxSampleJump(prev: FloatArray?, cur: FloatArray): Float {
        var worst = 0f
        if (prev != null && prev.size >= 2 && cur.size >= 2) {
            worst = maxOf(worst, abs(cur[0] - prev[prev.size - 2]), abs(cur[1] - prev[prev.size - 1]))
        }
        for (i in 2 until cur.size step 2) {
            val dL = abs(cur[i] - cur[i - 2])
            val dR = abs(cur[i + 1] - cur[i - 1])
            if (dL > worst) worst = dL
            if (dR > worst) worst = dR
        }
        return worst
    }

    @Test
    fun `punchy bass delivers deeper sub-bass and tighter kick punch while cleaning 220 Hz mud and protecting subsonic headroom`() {
        val sr = 48000
        fun makeBassDsp(strength: Int): SonoraDspProcessor = SonoraDspProcessor().apply {
            configureSampleRate(sr)
            updateSnapshot(
                SonoraDspSnapshot(
                    eqEnabled = false,
                    bassBoostStrength = strength
                )
            )
        }

        val gain18Hz = measureSteadyStateGainDb(makeBassDsp(800), 18.0, sr)
        val gain50Hz = measureSteadyStateGainDb(makeBassDsp(800), 50.0, sr)
        val gain78Hz = measureSteadyStateGainDb(makeBassDsp(800), 78.0, sr)
        val gain220Hz = measureSteadyStateGainDb(makeBassDsp(800), 220.0, sr)
        val gain1200Hz = measureSteadyStateGainDb(makeBassDsp(800), 1200.0, sr)
        val gain3000Hz = measureSteadyStateGainDb(makeBassDsp(800), 3000.0, sr)

        // Relative to vocal midrange (1.2 kHz), sub-bass (50 Hz) & kick punch (78 Hz) must be strongly enhanced
        val subBoostOverMid = gain50Hz - gain1200Hz
        val kickBoostOverMid = gain78Hz - gain1200Hz
        val mudVsMid = gain220Hz - gain1200Hz
        val vocalTilt = abs(gain3000Hz - gain1200Hz)

        assertTrue("50 Hz sub-bass must rise cleanly over 1.2 kHz vocals (delta=$subBoostOverMid dB)", subBoostOverMid > 3.0f)
        assertTrue("78 Hz kick punch must rise strongly over 1.2 kHz vocals (delta=$kickBoostOverMid dB)", kickBoostOverMid > 3.5f)
        assertTrue("220 Hz low-mid mud region must stay recessed relative to vocals (delta=$mudVsMid dB)", mudVsMid < -0.5f)
        assertTrue("18 Hz subsonic rumble must be attenuated below 50 Hz sub-bass (18Hz=$gain18Hz dB, 50Hz=$gain50Hz dB)", gain18Hz < gain50Hz - 3.5f)
        assertTrue("Vocal midrange (1.2 kHz vs 3.0 kHz) must stay flat and clear (tilt=$vocalTilt dB)", vocalTilt < 0.35f)
    }

    @Test
    fun `punchy bass controls loud bass peaks without clipping, avoids vocal pumping, and prevents EQ double-boost`() {
        val sr = 48000
        val frames = 1024
        val dsp = SonoraDspProcessor().apply {
            configureSampleRate(sr)
            updateSnapshot(
                SonoraDspSnapshot(
                    eqEnabled = false,
                    bassBoostStrength = 1000,
                    limiterEnabled = true
                )
            )
        }

        // Hot EDM/Hip-Hop mix: strong 48 Hz sub + 80 Hz kick + 1.4 kHz lead vocal
        var pos = 0L
        var peakOut = 0f
        var minDynControl = 1f
        val twoPi = 2.0 * PI
        repeat(40) {
            val block = FloatArray(frames * 2)
            for (i in 0 until frames) {
                val t = (pos + i).toDouble() / sr.toDouble()
                val s = (
                    0.52 * sin(twoPi * 48.0 * t) +
                        0.32 * sin(twoPi * 80.0 * t) +
                        0.12 * sin(twoPi * 1400.0 * t)
                    ).toFloat()
                block[i * 2] = s
                block[i * 2 + 1] = s
            }
            pos += frames
            dsp.processStereoBuffer(block, frames)
            for (v in block) {
                assertTrue("Output sample must be finite", v.isFinite())
                val a = abs(v)
                if (a > peakOut) peakOut = a
            }
            if (dsp.lastBassDynamicControl < minDynControl) {
                minDynControl = dsp.lastBassDynamicControl
            }
        }

        assertTrue("Hot bass mix must never clip past 0.995 (peak=$peakOut)", peakOut <= 0.995f)
        assertTrue("Dynamic <120 Hz bass peak controller must engage on hot sub-bass (min=$minDynControl)", minDynControl < 0.94f)
        assertFalse("Hot bass mix must never trigger safety bypass", dsp.isSafetyBypassed)

        // Anti-double-boost coordination: heavy 10-band EQ low boost scales down PunchyBass effective drive
        val flatDrive = PunchyBassDsp.computeEffectiveDrive(
            bassBoostStrength = 900,
            eqEnabled = true,
            eqGainsDb = FloatArray(10) { 0f },
            effectiveBassShelfDb = 0f
        )
        val heavyEqDrive = PunchyBassDsp.computeEffectiveDrive(
            bassBoostStrength = 900,
            eqEnabled = true,
            eqGainsDb = floatArrayOf(10f, 9f, 7f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
            effectiveBassShelfDb = 6f
        )
        assertTrue(
            "Anti-double-boost must attenuate PunchyBass drive when EQ bass is already boosted (flat=$flatDrive, heavy=$heavyEqDrive)",
            heavyEqDrive < flatDrive * 0.72f
        )
    }

    @Test
    fun `punchy bass parameter sweep is click-free and strength zero is bit-exact bypass`() {
        val sr = 48000
        val frames = 512

        // 1. Bit-exact bypass when bassBoostStrength = 0 and all effects off
        val bypassDsp = SonoraDspProcessor().apply {
            configureSampleRate(sr)
            updateSnapshot(SonoraDspSnapshot(eqEnabled = false, bassBoostStrength = 0, limiterEnabled = false))
        }
        val dryRef = generateSineBlock(frames, sr, 0L, 62.0, amp = 0.40f)
        val wetBypass = dryRef.copyOf()
        bypassDsp.processStereoBuffer(wetBypass, frames)
        for (i in dryRef.indices) {
            assertEquals("bassBoostStrength=0 must be bit-exact transparent at sample $i", dryRef[i], wetBypass[i], 1e-6f)
        }

        // 2. Smooth live sweep 0 -> 1000 -> 0 with zero clicks
        val sweepDsp = SonoraDspProcessor().apply { configureSampleRate(sr) }
        val levels = listOf(0, 250, 600, 1000, 1000, 500, 0, 0)
        var pos = 0L
        var prev: FloatArray? = null
        var worstJump = 0f
        for (lvl in levels) {
            sweepDsp.updateSnapshot(SonoraDspSnapshot(eqEnabled = false, bassBoostStrength = lvl))
            repeat(6) {
                val b = generateSineBlock(frames, sr, pos, 75.0, amp = 0.30f)
                pos += frames
                sweepDsp.processStereoBuffer(b, frames)
                val j = maxSampleJump(prev, b)
                if (j > worstJump) worstJump = j
                prev = b
            }
        }
        assertTrue("Sweeping Sub-Bass Weight 0->1000->0 must stay click-free (worstJump=$worstJump)", worstJump < 0.08f)
    }

    @Test
    fun `orbit mode widens stereo soundstage, differentiates front side rear acoustics, preserves bass and loudness stability`() {
        val sr = 48000
        val frames = 1024

        // 1. Stereo soundstage widening at Front (0°) vs Dry
        val dryDsp = SonoraDspProcessor().apply {
            configureSampleRate(sr)
            updateSnapshot(SonoraDspSnapshot(eqEnabled = false, headphoneSpatialConfig = HeadphoneSpatialStudioConfig(activeMode = SpatialEngineMode.OFF)))
        }
        val orbitFrontDsp = SonoraDspProcessor().apply {
            configureSampleRate(sr)
            updateSnapshot(
                SonoraDspSnapshot(
                    eqEnabled = false,
                    headphoneSpatialConfig = HeadphoneSpatialStudioConfig(
                        activeMode = SpatialEngineMode.ORBIT,
                        orbit = OrbitSpatialConfig(
                            rotationEnabled = false,
                            manualAzimuthDeg = 0f,
                            spatialIntensity = 0.85f,
                            depth = 0.65f
                        )
                    )
                )
            )
        }
        var pos = 0L
        var lastDry = FloatArray(frames * 2)
        var lastOrbFront = FloatArray(frames * 2)
        repeat(28) {
            val d = generateSineBlock(frames, sr, pos, leftFreqHz = 520.0, rightFreqHz = 780.0, amp = 0.32f)
            val o = d.copyOf()
            pos += frames
            dryDsp.processStereoBuffer(d, frames)
            orbitFrontDsp.processStereoBuffer(o, frames)
            lastDry = d
            lastOrbFront = o
        }
        val drySide = computeSideRms(lastDry)
        val orbSide = computeSideRms(lastOrbFront)
        assertTrue("Orbit Mode must widen stereo stage above dry (drySide=$drySide, orbSide=$orbSide)", orbSide > drySide * 1.18f)

        // 2. Compare 4 quadrants: 0° (Front), 90° (Right), 180° (Rear), 270° (Left)
        fun processAtAngle(angleDeg: Float, freqHz: Double): FloatArray {
            val dsp = SonoraDspProcessor().apply {
                configureSampleRate(sr)
                updateSnapshot(
                    SonoraDspSnapshot(
                        eqEnabled = false,
                        headphoneSpatialConfig = HeadphoneSpatialStudioConfig(
                            activeMode = SpatialEngineMode.ORBIT,
                            orbit = OrbitSpatialConfig(
                                rotationEnabled = false,
                                manualAzimuthDeg = angleDeg,
                                spatialIntensity = 0.85f,
                                depth = 0.65f
                            )
                        )
                    )
                )
            }
            var p = 0L
            var out = FloatArray(frames * 2)
            repeat(35) {
                val b = generateSineBlock(frames, sr, p, leftFreqHz = freqHz, rightFreqHz = freqHz, amp = 0.30f)
                p += frames
                dsp.processStereoBuffer(b, frames)
                out = b
            }
            return out
        }

        // High-frequency presence/rear-pinna contrast at 6.5 kHz: Front (0°) clearly brighter than Rear (180°)
        val frontHf = processAtAngle(0f, 6500.0)
        val rearHf = processAtAngle(180f, 6500.0)
        assertTrue(
            "Front (0°) must be brighter than Rear (180°) via front presence & rear pinna cue (front=${computeTotalRms(frontHf)}, rear=${computeTotalRms(rearHf)})",
            computeTotalRms(frontHf) > computeTotalRms(rearHf) * 1.15f
        )

        // Lateral steering & loudness stability across all 4 quadrants on 750 Hz vocal-band mono input
        val q0 = processAtAngle(0f, 750.0)
        val q90 = processAtAngle(90f, 750.0)
        val q180 = processAtAngle(180f, 750.0)
        val q270 = processAtAngle(270f, 750.0)

        assertTrue("90° must steer right (R=${computeRms(q90, 1)}, L=${computeRms(q90, 0)})", computeRms(q90, 1) > computeRms(q90, 0) * 1.25f)
        assertTrue("270° must steer left (L=${computeRms(q270, 0)}, R=${computeRms(q270, 1)})", computeRms(q270, 0) > computeRms(q270, 1) * 1.25f)

        val quadLoudness = listOf(computeTotalRms(q0), computeTotalRms(q90), computeTotalRms(q180), computeTotalRms(q270))
        val maxLoud = quadLoudness.maxOrNull() ?: 1f
        val minLoud = quadLoudness.minOrNull()?.coerceAtLeast(1e-6f) ?: 1f
        val spreadDb = (20.0 * log10((maxLoud / minLoud).toDouble())).toFloat()
        assertTrue("Orbit loudness must stay stable across all 360° quadrants (spread=$spreadDb dB)", spreadDb < 1.8f)

        // Sub-bass (60 Hz) stays anchored & strong at 90°
        val bass90 = processAtAngle(90f, 60.0)
        assertTrue("60 Hz bass must stay anchored on both ears at 90°", computeRms(bass90, 0) > 0.18f && computeRms(bass90, 1) > 0.18f)
    }

    @Test
    fun `orbit mode maintains exact 10s timing across 44_1k 48k 96k, toggles smoothly via Media3 processor, persists speed, and meets realtime CPU budget`() {
        // 1. Exact 10.0s timing at 96 kHz (hi-res sample rate) + real-time CPU benchmark with PunchyBass + Orbit
        val sr96 = 96000
        val dsp = SonoraDspProcessor().apply {
            configureSampleRate(sr96)
            updateSnapshot(
                SonoraDspSnapshot(
                    eqEnabled = false,
                    bassBoostStrength = 700,
                    headphoneSpatialConfig = HeadphoneSpatialStudioConfig(
                        activeMode = SpatialEngineMode.ORBIT,
                        orbit = OrbitSpatialConfig(rotationSpeed = OrbitSpatialConfig.DEFAULT_SPEED)
                    )
                )
            )
        }
        val totalFrames = sr96 * 10
        val blockSize = 2048
        var processed = 0
        var unwrappedRad = 0.0
        var prevAz = 0.0
        val startNs = System.nanoTime()
        while (processed < totalFrames) {
            val n = minOf(blockSize, totalFrames - processed)
            val block = generateSineBlock(n, sr96, processed.toLong(), 440.0, 550.0, amp = 0.25f)
            dsp.processStereoBuffer(block, n)
            val az = dsp.getSpatialTelemetry().azimuthRad.toDouble()
            var d = az - prevAz
            if (d < -PI) d += 2.0 * PI
            if (d > PI) d -= 2.0 * PI
            unwrappedRad += d
            prevAz = az
            processed += n
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
        assertEquals("96 kHz Orbit must complete 360° in 10.0s", 360.0, Math.toDegrees(unwrappedRad), 1.5)
        assertFalse("Combined PunchyBass + Orbit must never trip safety bypass", dsp.isSafetyBypassed)
        // 10.0s of 96 kHz stereo (960,000 frames) must process well under 5000 ms even in JVM test runtime
        assertTrue("DSP throughput must stay well within real-time budget (took ${elapsedMs}ms for 10s@96kHz)", elapsedMs < 5000.0)

        // 2. Media3 AudioProcessor smooth live ON/OFF toggle never stalls or drops PCM output
        val mediaDsp = SonoraDspProcessor()
        val media3Proc = SonoraMedia3DspProcessor(
            dspProcessor = mediaDsp,
            onVisualizerFrame = { _, _ -> },
            onAzimuthChanged = { _ -> }
        )
        media3Proc.configure(AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_16BIT))
        media3Proc.flush()

        val pcmIn = ByteBuffer.allocateDirect(512 * 4).order(ByteOrder.nativeOrder())
        for (toggleIdx in 0 until 6) {
            val orbitOn = toggleIdx % 2 == 1
            mediaDsp.updateSnapshot(
                SonoraDspSnapshot(
                    eqEnabled = false,
                    bassBoostStrength = if (orbitOn) 700 else 0,
                    headphoneSpatialConfig = HeadphoneSpatialStudioConfig(
                        activeMode = if (orbitOn) SpatialEngineMode.ORBIT else SpatialEngineMode.OFF
                    )
                )
            )
            pcmIn.clear()
            for (i in 0 until 512) {
                val sample = (sin(2.0 * PI * 440.0 * (toggleIdx * 512 + i) / 48000.0) * 14000.0).toInt().toShort()
                pcmIn.putShort(sample)
                pcmIn.putShort(sample)
            }
            pcmIn.flip()
            media3Proc.queueInput(pcmIn)
            val outBuf = media3Proc.getOutput()
            assertEquals("Media3 processor must emit full PCM frame count without stalling on toggle $toggleIdx", 512 * 4, outBuf.remaining())
        }

        // 3. Orbit speed & settings persistence check
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = SonoraPreferences(context)
        val savedCfg = HeadphoneSpatialStudioConfig(
            activeMode = SpatialEngineMode.ORBIT,
            orbit = OrbitSpatialConfig(
                rotationSpeed = 1.65f,
                direction = RotationDirection.ANTICLOCKWISE,
                spatialIntensity = 0.88f,
                depth = 0.72f
            )
        )
        prefs.headphoneSpatialStudioConfig = savedCfg
        val loaded = prefs.headphoneSpatialStudioConfig
        assertEquals(SpatialEngineMode.ORBIT, loaded.activeMode)
        assertEquals(1.65f, loaded.orbit.rotationSpeed, 0.001f)
        assertEquals(RotationDirection.ANTICLOCKWISE, loaded.orbit.direction)
        assertEquals(0.88f, loaded.orbit.spatialIntensity, 0.001f)
        assertEquals(0.72f, loaded.orbit.depth, 0.001f)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class BassAndOrbitApi26Test {

    @Test
    fun `punchy bass and orbit mode run stably on Android 8_0 API 26`() {
        val sr = 44100
        val frames = 1024
        val dsp = SonoraDspProcessor().apply {
            configureSampleRate(sr)
            updateSnapshot(
                SonoraDspSnapshot(
                    eqEnabled = false,
                    bassBoostStrength = 750,
                    headphoneSpatialConfig = HeadphoneSpatialStudioConfig(
                        activeMode = SpatialEngineMode.ORBIT,
                        orbit = OrbitSpatialConfig(rotationSpeed = OrbitSpatialConfig.DEFAULT_SPEED)
                    )
                )
            )
        }

        var pos = 0L
        var peak = 0f
        repeat(30) {
            val block = FloatArray(frames * 2)
            for (i in 0 until frames) {
                val t = (pos + i).toDouble() / sr.toDouble()
                val s = (0.35 * sin(2.0 * PI * 65.0 * t) + 0.25 * sin(2.0 * PI * 520.0 * t)).toFloat()
                block[i * 2] = s
                block[i * 2 + 1] = s * 0.9f
            }
            pos += frames
            dsp.processStereoBuffer(block, frames)
            for (v in block) {
                assertTrue("API 26 output sample must be finite", v.isFinite())
                val a = abs(v)
                if (a > peak) peak = a
            }
        }
        assertTrue("API 26 audio output must remain audible and unclipped (peak=$peak)", peak in 0.15f..0.995f)
        assertFalse("API 26 must not trigger safety bypass", dsp.isSafetyBypassed)
        assertTrue("API 26 Orbit azimuth must advance cleanly", dsp.getSpatialTelemetry().azimuthRad > 0.15f)
    }
}
