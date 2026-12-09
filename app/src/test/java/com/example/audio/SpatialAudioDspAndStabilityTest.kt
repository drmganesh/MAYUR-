package com.example.audio

import android.media.audiofx.PresetReverb
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.test.core.app.ApplicationProvider
import com.example.data.SonoraPreferences
import com.example.equalizer.autoeq.AutoEqFilter
import com.example.equalizer.autoeq.AutoEqFilterType
import com.example.model.AroundSpatialConfig
import com.example.model.HallSpatialConfig
import com.example.model.HeadphoneSpatialStudioConfig
import com.example.model.OrbitSpatialConfig
import com.example.model.RotationDirection
import com.example.model.SpatialAudioConfig
import com.example.model.SpatialEngineMode
import com.example.model.WideSpatialConfig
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
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SpatialAudioDspAndStabilityTest {

    private fun generateStereoTestBlock(
        frames: Int,
        sampleRate: Int,
        startFrame: Long,
        leftFreqHz: Double = 330.0,
        rightFreqHz: Double = 495.0,
        leftAmp: Float = 0.42f,
        rightAmp: Float = 0.42f,
        rightPhaseOffsetRad: Double = 0.0
    ): FloatArray {
        val out = FloatArray(frames * 2)
        val twoPi = 2.0 * PI
        for (i in 0 until frames) {
            val t = (startFrame + i).toDouble() / sampleRate.toDouble()
            out[i * 2] = (sin(twoPi * leftFreqHz * t) * leftAmp).toFloat()
            out[i * 2 + 1] = (sin(twoPi * rightFreqHz * t + rightPhaseOffsetRad) * rightAmp).toFloat()
        }
        return out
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

    private fun computeSideEnergy(buffer: FloatArray): Float {
        var sum = 0.0
        val frames = buffer.size / 2
        for (f in 0 until frames) {
            val s = 0.5 * (buffer[f * 2] - buffer[f * 2 + 1])
            sum += s * s
        }
        return if (frames > 0) sqrt(sum / frames).toFloat() else 0f
    }

    private fun computeMidEnergy(buffer: FloatArray): Float {
        var sum = 0.0
        val frames = buffer.size / 2
        for (f in 0 until frames) {
            val m = 0.5 * (buffer[f * 2] + buffer[f * 2 + 1])
            sum += m * m
        }
        return if (frames > 0) sqrt(sum / frames).toFloat() else 0f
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
    fun `orbit mode completes exact 10 second default 360 degree rotation smoothly at 44_1 kHz and 48 kHz`() {
        for (sr in listOf(44100, 48000)) {
            val dsp = SonoraDspProcessor()
            dsp.configureSampleRate(sr)
            dsp.updateSnapshot(
                SonoraDspSnapshot(
                    eqEnabled = false,
                    headphoneSpatialConfig = HeadphoneSpatialStudioConfig(
                        activeMode = SpatialEngineMode.ORBIT,
                        orbit = OrbitSpatialConfig(
                            rotationSpeed = OrbitSpatialConfig.DEFAULT_SPEED,
                            direction = RotationDirection.CLOCKWISE,
                            spatialIntensity = 0.78f,
                            depth = 0.50f,
                            rotationEnabled = true,
                            rotationPaused = false
                        )
                    ),
                    headphoneOutputActive = true
                )
            )

            // Process exactly 10.0 seconds = 10 * sr samples in realistic 1024-frame blocks
            val totalFrames = sr * 10
            val blockSize = 1024
            var processed = 0
            var unwrappedRad = 0.0
            var prevAz = 0.0
            var prevBlock: FloatArray? = null
            var worstJump = 0f
            var quarterDeg = -1.0
            var halfDeg = -1.0
            var threeQuarterDeg = -1.0

            while (processed < totalFrames) {
                val n = minOf(blockSize, totalFrames - processed)
                val block = generateStereoTestBlock(n, sr, processed.toLong(), leftFreqHz = 360.0, rightFreqHz = 360.0)
                dsp.processStereoBuffer(block, n)

                val jump = maxSampleJump(prevBlock, block)
                if (jump > worstJump) worstJump = jump
                prevBlock = block

                val az = dsp.getSpatialTelemetry().azimuthRad.toDouble()
                var delta = az - prevAz
                if (delta < -PI) delta += 2.0 * PI
                if (delta > PI) delta -= 2.0 * PI
                assertTrue("CW Orbit must never step backward (delta=$delta)", delta >= -1e-4)
                unwrappedRad += delta
                prevAz = az

                processed += n
                val elapsedSec = processed.toDouble() / sr.toDouble()
                if (quarterDeg < 0 && elapsedSec >= 2.5) quarterDeg = Math.toDegrees(unwrappedRad)
                if (halfDeg < 0 && elapsedSec >= 5.0) halfDeg = Math.toDegrees(unwrappedRad)
                if (threeQuarterDeg < 0 && elapsedSec >= 7.5) threeQuarterDeg = Math.toDegrees(unwrappedRad)
            }

            val finalDegrees = Math.toDegrees(unwrappedRad)
            assertEquals("Orbit at $sr Hz must complete 360.0° in 10.0s", 360.0, finalDegrees, 1.5)
            assertEquals("Orbit at 2.5s must be ~90°", 90.0, quarterDeg, 2.5)
            assertEquals("Orbit at 5.0s must be ~180°", 180.0, halfDeg, 2.5)
            assertEquals("Orbit at 7.5s must be ~270°", 270.0, threeQuarterDeg, 2.5)
            assertTrue("Orbit continuous 360° wrap must be click-free (worstJump=$worstJump)", worstJump < 0.14f)
            assertFalse("Orbit must never trigger safety bypass", dsp.isSafetyBypassed)
        }
    }

    @Test
    fun `orbit mode reverses CCW, pauses cleanly, steers manual angle, and preserves sub-bass weight`() {
        val sr = 48000
        val frames = 1024
        val dsp = SonoraDspProcessor()
        dsp.configureSampleRate(sr)

        // 1. Counter-Clockwise rotation advances negatively
        dsp.updateSnapshot(
            SonoraDspSnapshot(
                eqEnabled = false,
                headphoneSpatialConfig = HeadphoneSpatialStudioConfig(
                    activeMode = SpatialEngineMode.ORBIT,
                    orbit = OrbitSpatialConfig(
                        rotationSpeed = 2.0f,
                        direction = RotationDirection.ANTICLOCKWISE,
                        spatialIntensity = 0.85f
                    )
                )
            )
        )
        var samplePos = 0L
        repeat(15) {
            val block = generateStereoTestBlock(frames, sr, samplePos)
            samplePos += frames
            dsp.processStereoBuffer(block, frames)
        }
        val ccwAz = dsp.getSpatialTelemetry().azimuthRad
        assertTrue("CCW Orbit should wrap into (PI..2*PI) after start (got $ccwAz)", ccwAz > PI.toFloat())

        // 2. Pause Orbit freezes azimuth cleanly without clicks
        dsp.updateSnapshot(
            SonoraDspSnapshot(
                eqEnabled = false,
                headphoneSpatialConfig = HeadphoneSpatialStudioConfig(
                    activeMode = SpatialEngineMode.ORBIT,
                    orbit = OrbitSpatialConfig(
                        rotationSpeed = 2.0f,
                        direction = RotationDirection.ANTICLOCKWISE,
                        rotationPaused = true
                    )
                )
            )
        )
        repeat(8) {
            val block = generateStereoTestBlock(frames, sr, samplePos)
            samplePos += frames
            dsp.processStereoBuffer(block, frames)
        }
        val pausedAz1 = dsp.getSpatialTelemetry().azimuthRad
        repeat(12) {
            val block = generateStereoTestBlock(frames, sr, samplePos)
            samplePos += frames
            dsp.processStereoBuffer(block, frames)
        }
        val pausedAz2 = dsp.getSpatialTelemetry().azimuthRad
        assertEquals("Paused Orbit must hold steady angle", pausedAz1, pausedAz2, 0.02f)

        // 3. Manual Hold Angle 90° steers mid-band right while keeping 65 Hz sub-bass anchored on both ears
        dsp.updateSnapshot(
            SonoraDspSnapshot(
                eqEnabled = false,
                headphoneSpatialConfig = HeadphoneSpatialStudioConfig(
                    activeMode = SpatialEngineMode.ORBIT,
                    orbit = OrbitSpatialConfig(
                        rotationEnabled = false,
                        manualAzimuthDeg = 90f,
                        spatialIntensity = 0.90f,
                        depth = 0.60f
                    )
                )
            )
        )
        var lastMid = FloatArray(frames * 2)
        repeat(35) {
            val block = generateStereoTestBlock(frames, sr, samplePos, leftFreqHz = 600.0, rightFreqHz = 600.0)
            samplePos += frames
            dsp.processStereoBuffer(block, frames)
            lastMid = block
        }
        assertTrue("Manual 90° should steer mid-band right", computeRms(lastMid, 1) > computeRms(lastMid, 0) * 1.15f)

        var lastSub = FloatArray(frames * 2)
        repeat(25) {
            val block = generateStereoTestBlock(frames, sr, samplePos, leftFreqHz = 65.0, rightFreqHz = 65.0, leftAmp = 0.45f, rightAmp = 0.45f)
            samplePos += frames
            dsp.processStereoBuffer(block, frames)
            lastSub = block
        }
        val subL = computeRms(lastSub, 0)
        val subR = computeRms(lastSub, 1)
        assertTrue("Sub-bass (<140 Hz) must stay anchored on both ears during Orbit (L=$subL, R=$subR)", subL > 0.25f && subR > 0.25f)
    }

    @Test
    fun `around mode keeps center vocals centered, preserves instrument panning, adds surrounding reflections, and keeps bass intact`() {
        val sr = 48000
        val frames = 1024
        val aroundCfg = HeadphoneSpatialStudioConfig(
            activeMode = SpatialEngineMode.AROUND,
            around = AroundSpatialConfig(
                surroundIntensity = 0.80f,
                frontToSideBalance = 0.60f,
                roomAmbience = 0.50f,
                depth = 0.72f,
                reflectionLevel = 0.65f
            )
        )

        // 1. Center-panned vocal (mono 650 Hz, L == R) must stay balanced L ≈ R (stationary front anchor!)
        val dspVocal = SonoraDspProcessor().apply {
            configureSampleRate(sr)
            updateSnapshot(SonoraDspSnapshot(eqEnabled = false, headphoneSpatialConfig = aroundCfg))
        }
        var samplePos = 0L
        var lastVocal = FloatArray(frames * 2)
        repeat(30) {
            val block = generateStereoTestBlock(frames, sr, samplePos, leftFreqHz = 650.0, rightFreqHz = 650.0)
            samplePos += frames
            dspVocal.processStereoBuffer(block, frames)
            lastVocal = block
        }
        val vocL = computeRms(lastVocal, 0)
        val vocR = computeRms(lastVocal, 1)
        val imbalance = abs(vocL - vocR) / maxOf(vocL, vocR, 1e-5f)
        assertTrue("Around mode must keep center vocals centered (L=$vocL, R=$vocR, imbalance=$imbalance)", imbalance < 0.08f)
        assertTrue("Around mode must preserve audible center vocal energy", vocL > 0.20f && vocR > 0.20f)

        // 2. Left-panned instrument (L=0.45, R=0.10 at 880 Hz) must preserve its Left stereo side placement
        val dspPan = SonoraDspProcessor().apply {
            configureSampleRate(sr)
            updateSnapshot(SonoraDspSnapshot(eqEnabled = false, headphoneSpatialConfig = aroundCfg))
        }
        var lastPanned = FloatArray(frames * 2)
        repeat(25) {
            val block = generateStereoTestBlock(frames, sr, samplePos, leftFreqHz = 880.0, rightFreqHz = 880.0, leftAmp = 0.45f, rightAmp = 0.10f)
            samplePos += frames
            dspPan.processStereoBuffer(block, frames)
            lastPanned = block
        }
        assertTrue(
            "Around mode must preserve existing left instrument panning (L=${computeRms(lastPanned, 0)}, R=${computeRms(lastPanned, 1)})",
            computeRms(lastPanned, 0) > computeRms(lastPanned, 1) * 1.45f
        )

        // 3. Surrounding early reflections & room ambience produce measurable decorrelated tail after burst stops
        val silenceAfterBurst = FloatArray(frames * 2)
        dspPan.processStereoBuffer(silenceAfterBurst, frames)
        val reflTailEnergy = maxOf(computeRms(silenceAfterBurst, 0), computeRms(silenceAfterBurst, 1))
        assertTrue("Around mode should emit subtle surrounding reflections/ambience tail (got $reflTailEnergy)", reflTailEnergy > 0.01f)

        // 4. Sub-bass (65 Hz) remains solid and unaltered
        val dspBass = SonoraDspProcessor().apply {
            configureSampleRate(sr)
            updateSnapshot(SonoraDspSnapshot(eqEnabled = false, headphoneSpatialConfig = aroundCfg))
        }
        var lastBass = FloatArray(frames * 2)
        repeat(20) {
            val block = generateStereoTestBlock(frames, sr, samplePos, leftFreqHz = 65.0, rightFreqHz = 65.0, leftAmp = 0.45f, rightAmp = 0.45f)
            samplePos += frames
            dspBass.processStereoBuffer(block, frames)
            lastBass = block
        }
        assertTrue("Around mode must preserve 65 Hz sub-bass energy", computeRms(lastBass, 0) > 0.28f && computeRms(lastBass, 1) > 0.28f)
    }

    @Test
    fun `wide mode expands stereo width above bass crossover, preserves mono vocal stability, and guards out-of-phase audio`() {
        val sr = 48000
        val frames = 1024
        val wideCfg = HeadphoneSpatialStudioConfig(
            activeMode = SpatialEngineMode.WIDE,
            wide = WideSpatialConfig(width = 0.90f, separation = 0.80f, spatialDepth = 0.55f, intensity = 0.90f)
        )

        // 1. Stereo material above 140 Hz exhibits measurable Side expansion vs dry
        val dryDsp = SonoraDspProcessor().apply {
            configureSampleRate(sr)
            updateSnapshot(SonoraDspSnapshot(eqEnabled = false, headphoneSpatialConfig = HeadphoneSpatialStudioConfig(activeMode = SpatialEngineMode.OFF)))
        }
        val wideDsp = SonoraDspProcessor().apply {
            configureSampleRate(sr)
            updateSnapshot(SonoraDspSnapshot(eqEnabled = false, headphoneSpatialConfig = wideCfg))
        }
        var samplePos = 0L
        var lastDry = FloatArray(frames * 2)
        var lastWide = FloatArray(frames * 2)
        repeat(25) {
            val bDry = generateStereoTestBlock(frames, sr, samplePos, leftFreqHz = 500.0, rightFreqHz = 740.0)
            val bWide = bDry.copyOf()
            samplePos += frames
            dryDsp.processStereoBuffer(bDry, frames)
            wideDsp.processStereoBuffer(bWide, frames)
            lastDry = bDry
            lastWide = bWide
        }
        val drySide = computeSideEnergy(lastDry)
        val wideSide = computeSideEnergy(lastWide)
        assertTrue("Wide mode must expand stereo side energy above 140 Hz (dry=$drySide, wide=$wideSide)", wideSide > drySide * 1.25f)

        // 2. Center mono vocal (L == R at 700 Hz) keeps Mid intact with near-zero side collapse
        val vocalDsp = SonoraDspProcessor().apply {
            configureSampleRate(sr)
            updateSnapshot(SonoraDspSnapshot(eqEnabled = false, headphoneSpatialConfig = wideCfg))
        }
        var lastMono = FloatArray(frames * 2)
        repeat(25) {
            val block = generateStereoTestBlock(frames, sr, samplePos, leftFreqHz = 700.0, rightFreqHz = 700.0)
            samplePos += frames
            vocalDsp.processStereoBuffer(block, frames)
            lastMono = block
        }
        assertTrue("Wide mode must preserve strong center vocal Mid energy", computeMidEnergy(lastMono) > 0.24f)
        assertTrue("Wide mode must keep pure mono vocals balanced", computeSideEnergy(lastMono) < 0.03f)

        // 3. Out-of-phase (180° inverted) stereo triggers phase-correlation safety guard
        val phaseDsp = SonoraDspProcessor().apply {
            configureSampleRate(sr)
            updateSnapshot(SonoraDspSnapshot(eqEnabled = false, headphoneSpatialConfig = wideCfg))
        }
        repeat(35) {
            val invBlock = generateStereoTestBlock(frames, sr, samplePos, leftFreqHz = 600.0, rightFreqHz = 600.0, rightPhaseOffsetRad = PI)
            samplePos += frames
            phaseDsp.processStereoBuffer(invBlock, frames)
        }
        assertTrue(
            "Phase correlation telemetry must detect inverted phase (got ${phaseDsp.getSpatialTelemetry().phaseCorrelation})",
            phaseDsp.getSpatialTelemetry().phaseCorrelation < -0.5f
        )
    }

    @Test
    fun `hall mode honors pre-delay, decay time, high-frequency damping, clean bass HPF, and suppresses duplicate EQ reverb`() {
        val sr = 48000

        fun measureHallBurstTail(config: HallSpatialConfig, freqHz: Double): FloatArray {
            val dsp = SonoraDspProcessor().apply {
                configureSampleRate(sr)
                updateSnapshot(
                    SonoraDspSnapshot(
                        eqEnabled = false,
                        headphoneSpatialConfig = HeadphoneSpatialStudioConfig(
                            activeMode = SpatialEngineMode.HALL,
                            hall = config
                        )
                    )
                )
            }
            val burstFrames = (sr * 0.010).toInt() // 10 ms short burst
            val tailFrames = sr // 1.0 second observation tail
            val burst = generateStereoTestBlock(burstFrames, sr, 0L, leftFreqHz = freqHz, rightFreqHz = freqHz, leftAmp = 0.55f, rightAmp = 0.55f)
            dsp.processStereoBuffer(burst, burstFrames)
            val tail = FloatArray(tailFrames * 2)
            dsp.processStereoBuffer(tail, tailFrames)
            return tail
        }

        fun windowRms(buf: FloatArray, startFrame: Int, endFrame: Int): Float {
            var sum = 0.0
            var count = 0
            for (f in startFrame until endFrame) {
                val l = buf[f * 2].toDouble()
                val r = buf[f * 2 + 1].toDouble()
                sum += 0.5 * (l * l + r * r)
                count++
            }
            return if (count > 0) sqrt(sum / count).toFloat() else 0f
        }

        // 1. Pre-delay check: 60 ms pre-delay stays quiet during 5..40 ms after burst vs 4 ms pre-delay
        val shortPre = measureHallBurstTail(HallSpatialConfig(preDelayMs = 4f, decayTimeSec = 2.0f, reverbMix = 0.45f), 1000.0)
        val longPre = measureHallBurstTail(HallSpatialConfig(preDelayMs = 60f, decayTimeSec = 2.0f, reverbMix = 0.45f), 1000.0)
        val earlyShort = windowRms(shortPre, (sr * 0.006).toInt(), (sr * 0.040).toInt())
        val earlyLong = windowRms(longPre, (sr * 0.006).toInt(), (sr * 0.040).toInt())
        assertTrue("Longer pre-delay must defer early reverb onset (short=$earlyShort vs long=$earlyLong)", earlyShort > earlyLong * 2.5f)

        // 2. Decay Time check: 4.0s decay sustains noticeably longer at 0.50..0.95s than 0.7s decay
        val shortDecay = measureHallBurstTail(HallSpatialConfig(decayTimeSec = 0.7f, preDelayMs = 15f, reverbMix = 0.45f), 1000.0)
        val longDecay = measureHallBurstTail(HallSpatialConfig(decayTimeSec = 4.0f, preDelayMs = 15f, reverbMix = 0.45f), 1000.0)
        val lateShort = windowRms(shortDecay, (sr * 0.50).toInt(), (sr * 0.95).toInt())
        val lateLong = windowRms(longDecay, (sr * 0.50).toInt(), (sr * 0.95).toInt())
        assertTrue("Longer Hall RT60 decay must sustain stronger late tail (short=$lateShort vs long=$lateLong)", lateLong > lateShort * 2.2f)

        // 3. High-Frequency Damping check: 6 kHz tail decays significantly faster when damping = 0.90 vs 0.10
        val brightHf = measureHallBurstTail(
            HallSpatialConfig(hallSize = 0.65f, decayTimeSec = 2.5f, preDelayMs = 15f, damping = 0.10f, reverbMix = 0.45f),
            freqHz = 6000.0
        )
        val dampedHf = measureHallBurstTail(
            HallSpatialConfig(hallSize = 0.65f, decayTimeSec = 2.5f, preDelayMs = 15f, damping = 0.90f, reverbMix = 0.45f),
            freqHz = 6000.0
        )
        val brightHfTail = windowRms(brightHf, sr / 4, (sr * 3) / 4)
        val dampedHfTail = windowRms(dampedHf, sr / 4, (sr * 3) / 4)
        assertTrue("Higher Hall damping must absorb HF tail energy (bright=$brightHfTail vs damped=$dampedHfTail)", brightHfTail > dampedHfTail * 1.8f)

        // 4. Clean Bass HPF check: 2nd-order 185 Hz bass HPF keeps 55 Hz sub-bass out of reverb tail
        val subBassTail = measureHallBurstTail(
            HallSpatialConfig(hallSize = 0.7f, decayTimeSec = 2.5f, preDelayMs = 15f, damping = 0.45f, reverbMix = 0.45f),
            freqHz = 55.0
        )
        val midTail = measureHallBurstTail(
            HallSpatialConfig(hallSize = 0.7f, decayTimeSec = 2.5f, preDelayMs = 15f, damping = 0.45f, reverbMix = 0.45f),
            freqHz = 1000.0
        )
        val subTailRms = windowRms(subBassTail, sr / 4, (sr * 3) / 4)
        val midTailRms = windowRms(midTail, sr / 4, (sr * 3) / 4)
        assertTrue("Hall 2nd-order 185 Hz bass HPF must keep sub-bass reverb tail clean (sub=$subTailRms vs mid=$midTailRms)", midTailRms > subTailRms * 3.0f)

        // 5. Anti-reverb-stacking check: when Hall is active, EQ Reverb + PresetReverb MUST NOT stack!
        val hallOnlyDsp = SonoraDspProcessor().apply { configureSampleRate(sr) }
        val hallPlusEqRevDsp = SonoraDspProcessor().apply { configureSampleRate(sr) }
        val hallCfg = HeadphoneSpatialStudioConfig(
            activeMode = SpatialEngineMode.HALL,
            hall = HallSpatialConfig(reverbMix = 0.38f, decayTimeSec = 2.2f)
        )
        hallOnlyDsp.updateSnapshot(SonoraDspSnapshot(eqEnabled = true, reverbEnabled = false, reverbPreset = PresetReverb.PRESET_NONE, headphoneSpatialConfig = hallCfg))
        hallPlusEqRevDsp.updateSnapshot(SonoraDspSnapshot(eqEnabled = true, reverbEnabled = true, reverbMix = 60f, reverbPreset = PresetReverb.PRESET_LARGEHALL, headphoneSpatialConfig = hallCfg))

        var maxDiff = 0f
        repeat(20) { idx ->
            val b1 = generateStereoTestBlock(512, sr, idx * 512L, leftFreqHz = 440.0, rightFreqHz = 660.0)
            val b2 = b1.copyOf()
            hallOnlyDsp.processStereoBuffer(b1, 512)
            hallPlusEqRevDsp.processStereoBuffer(b2, 512)
            for (i in b1.indices) {
                val d = abs(b1[i] - b2[i])
                if (d > maxDiff) maxDiff = d
            }
        }
        assertTrue("Hall must own reverb and suppress duplicate EQ/Preset reverb (maxDiff=$maxDiff)", maxDiff < 1e-4f)
        assertTrue("Telemetry must report hallOwnsReverb=true", hallPlusEqRevDsp.getSpatialTelemetry().hallOwnsReverb)
    }

    @Test
    fun `smooth click-free transitions across all four modes, headphone disconnect bypass, EQ+AutoEq+Limiter, and sample rates`() {
        val dsp = SonoraDspProcessor()
        var sr = 48000
        dsp.configureSampleRate(sr)
        val frames = 1024
        var samplePos = 0L
        var prevBlock: FloatArray? = null
        var worstJump = 0f

        val eqGains = floatArrayOf(4.0f, 2.5f, 1.0f, 0f, -1.0f, 0.5f, 2.0f, 3.0f, 3.5f, 2.0f)
        val autoEq = listOf(
            AutoEqFilter(AutoEqFilterType.PEAKING, 120f, -2.0f, 1.4f),
            AutoEqFilter(AutoEqFilterType.PEAKING, 3500f, 2.5f, 1.8f)
        )

        val steps = listOf(
            SpatialEngineMode.OFF to true,
            SpatialEngineMode.ORBIT to true,
            SpatialEngineMode.AROUND to true,
            SpatialEngineMode.WIDE to true,
            SpatialEngineMode.HALL to true,
            SpatialEngineMode.HALL to false, // Headphones disconnected -> speaker-safe smooth bypass!
            SpatialEngineMode.ORBIT to true, // Headphones reconnected!
            SpatialEngineMode.OFF to true
        )

        for ((mode, headphoneConnected) in steps) {
            dsp.updateSnapshot(
                SonoraDspSnapshot(
                    eqEnabled = true,
                    eqGainsDb = eqGains,
                    bassShelfDb = 3.5f,
                    trebleShelfDb = 2.5f,
                    autoEqEnabled = true,
                    autoEqFilters = autoEq,
                    autoEqProfilePreampDb = -2.5f,
                    compressorEnabled = true,
                    compressorThresholdDb = -16f,
                    compressorRatio = 3.2f,
                    limiterEnabled = true,
                    headphoneSpatialConfig = HeadphoneSpatialStudioConfig(
                        activeMode = mode,
                        allowSpeakerPreview = false
                    ),
                    headphoneOutputActive = headphoneConnected
                )
            )
            repeat(25) {
                val block = generateStereoTestBlock(frames, sr, samplePos, leftFreqHz = 260.0, rightFreqHz = 520.0, leftAmp = 0.50f, rightAmp = 0.50f)
                samplePos += frames
                dsp.processStereoBuffer(block, frames)

                assertFalse("EQ + AutoEq + Limiter + $mode must never trigger safety bypass", dsp.isSafetyBypassed)
                for (s in block) {
                    assertTrue("All PCM samples must be finite and within ceiling", s.isFinite() && abs(s) <= 1.0f)
                }
                val rmsL = computeRms(block, 0)
                val rmsR = computeRms(block, 1)
                assertTrue(
                    "Audio must remain continuously audible on both ears in $mode (L=$rmsL, R=$rmsR)",
                    rmsL > 0.02f && rmsR > 0.02f && maxOf(rmsL, rmsR) > 0.06f
                )

                val jump = maxSampleJump(prevBlock, block)
                if (jump > worstJump) worstJump = jump
                prevBlock = block
            }
            val tel = dsp.getSpatialTelemetry()
            if (mode != SpatialEngineMode.OFF && !headphoneConnected) {
                assertTrue("Speaker disconnect must report speakerBypassed=true", tel.speakerBypassed)
                assertEquals(SpatialEngineMode.OFF, tel.activeMode)
            } else {
                assertFalse("Headphone connected must not report speakerBypassed", tel.speakerBypassed)
                assertEquals(mode, tel.activeMode)
            }
        }
        assertTrue("Switching across all 4 modes and headphone connect/disconnect must stay click-free (worstJump=$worstJump)", worstJump < 0.16f)

        // Verify stability across 44.1 kHz, 96 kHz, 48 kHz sample rate switches
        for (nextSr in listOf(44100, 96000, 48000)) {
            sr = nextSr
            dsp.configureSampleRate(sr)
            dsp.updateSnapshot(
                SonoraDspSnapshot(
                    eqEnabled = true,
                    eqGainsDb = eqGains,
                    headphoneSpatialConfig = HeadphoneSpatialStudioConfig(activeMode = SpatialEngineMode.HALL)
                )
            )
            repeat(15) {
                val block = generateStereoTestBlock(1024, sr, samplePos)
                samplePos += 1024
                dsp.processStereoBuffer(block, 1024)
                assertFalse("Sample rate $sr must process cleanly", dsp.isSafetyBypassed)
            }
        }
    }

    @Test
    fun `media3 dsp processor downmixes 5_1 multichannel audio cleanly through Wide and Hall and survives flush and reset`() {
        val dsp = SonoraDspProcessor()
        dsp.updateSnapshot(
            SonoraDspSnapshot(
                eqEnabled = true,
                headphoneSpatialConfig = HeadphoneSpatialStudioConfig(activeMode = SpatialEngineMode.WIDE)
            )
        )
        val processor = SonoraMedia3DspProcessor(
            dspProcessor = dsp,
            onVisualizerFrame = { _, _ -> },
            onAzimuthChanged = {}
        )
        val outFormat = processor.configure(AudioProcessor.AudioFormat(48000, 6, C.ENCODING_PCM_16BIT))
        assertEquals("5.1 input must fold down cleanly to 2-channel stereo output", 2, outFormat.channelCount)
        processor.flush()

        val frames = 256
        val input = ByteBuffer.allocateDirect(frames * 6 * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (f in 0 until frames) {
            val s = (sin(2.0 * PI * 440.0 * f / 48000.0) * 12000.0).toInt().toShort()
            repeat(6) { input.putShort(s) }
        }
        input.flip()

        processor.queueInput(input)
        val out = processor.getOutput()
        assertEquals("Stereo output byte count must match 2 channels", frames * 2 * 2, out.remaining())

        var nonZero = false
        while (out.remaining() >= 2) {
            if (out.short.toInt() != 0) nonZero = true
        }
        assertTrue("Downmixed 5.1 audio through Wide mode must remain audible", nonZero)

        processor.flush()
        dsp.updateSnapshot(
            SonoraDspSnapshot(
                eqEnabled = true,
                headphoneSpatialConfig = HeadphoneSpatialStudioConfig(activeMode = SpatialEngineMode.HALL)
            )
        )
        input.rewind()
        processor.queueInput(input)
        val hallOut = processor.getOutput()
        assertTrue("Media3 output must stay active after flush + mode switch to Hall", hallOut.remaining() > 0)
        processor.reset()
    }

    @Test
    fun `preferences persist and restore all four headphone spatial audio mode configurations`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = SonoraPreferences(context)
        val saved = HeadphoneSpatialStudioConfig(
            activeMode = SpatialEngineMode.HALL,
            orbit = OrbitSpatialConfig(
                rotationSpeed = 1.5f,
                direction = RotationDirection.ANTICLOCKWISE,
                spatialIntensity = 0.82f,
                depth = 0.61f,
                rotationEnabled = false,
                rotationPaused = true,
                manualAzimuthDeg = 135f
            ),
            around = AroundSpatialConfig(
                surroundIntensity = 0.77f,
                frontToSideBalance = 0.64f,
                roomAmbience = 0.44f,
                depth = 0.58f,
                reflectionLevel = 0.52f
            ),
            wide = WideSpatialConfig(
                width = 0.81f,
                separation = 0.69f,
                spatialDepth = 0.47f,
                intensity = 0.76f
            ),
            hall = HallSpatialConfig(
                hallSize = 0.74f,
                decayTimeSec = 2.65f,
                preDelayMs = 36f,
                damping = 0.57f,
                reverbMix = 0.41f
            ),
            allowSpeakerPreview = true
        )

        prefs.headphoneSpatialStudioConfig = saved
        val restored = SonoraPreferences(context).headphoneSpatialStudioConfig

        assertEquals(SpatialEngineMode.HALL, restored.activeMode)
        assertTrue(restored.allowSpeakerPreview)
        assertEquals(1.5f, restored.orbit.rotationSpeed, 1e-3f)
        assertEquals(RotationDirection.ANTICLOCKWISE, restored.orbit.direction)
        assertEquals(135f, restored.orbit.manualAzimuthDeg, 1e-3f)
        assertEquals(0.77f, restored.around.surroundIntensity, 1e-3f)
        assertEquals(0.64f, restored.around.frontToSideBalance, 1e-3f)
        assertEquals(0.81f, restored.wide.width, 1e-3f)
        assertEquals(0.69f, restored.wide.separation, 1e-3f)
        assertEquals(2.65f, restored.hall.decayTimeSec, 1e-3f)
        assertEquals(36f, restored.hall.preDelayMs, 1e-3f)
    }
}
