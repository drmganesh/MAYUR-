package com.example.equalizer

import android.content.Context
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure DSP & Data Migration Robolectric tests (NO Compose rule so execution stays fast < 2s).
 * Covers: Bass/Treble shelves + anti-double-boost, Dynamic Mode adaptation & Manual decay,
 * Compressor + sidechain HPF, Master Filter & Damping, Schroeder Reverb & Phase-Safe Stereo Expansion,
 * Balance, EQ Output Volume, Effect Fade, Peak Limiter ceiling, extreme stress stability,
 * and lossless v1 (15-band) -> v2 (10-band) migration.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EqualizerEffectsAndMigrationTest {

    private fun sineStereo(
        frames: Int,
        sampleRate: Int,
        freqHz: Double,
        amplitude: Float = 0.35f,
        phaseShiftR: Double = 0.0
    ): FloatArray {
        val buf = FloatArray(frames * 2)
        for (i in 0 until frames) {
            buf[i * 2] = (sin(2.0 * PI * freqHz * i / sampleRate) * amplitude).toFloat()
            buf[i * 2 + 1] = (sin(2.0 * PI * freqHz * i / sampleRate + phaseShiftR) * amplitude).toFloat()
        }
        return buf
    }

    private fun rmsChannel(buf: FloatArray, channel: Int, skipFrames: Int, totalFrames: Int): Double {
        var sumSq = 0.0
        var count = 0
        for (i in skipFrames until totalFrames) {
            val s = buf[i * 2 + channel].toDouble()
            sumSq += s * s
            count++
        }
        return sqrt(sumSq / count.coerceAtLeast(1))
    }

    private fun measureGainDb(
        dsp: SonoraDspProcessor,
        snapshot: SonoraDspSnapshot,
        freqHz: Double,
        sr: Int = 48000,
        amplitude: Float = 0.2f
    ): Double {
        dsp.configureSampleRate(sr)
        dsp.resetTransientState(resetSmoothers = true)
        dsp.updateSnapshot(snapshot)
        val frames = if (freqHz < 120.0) 16384 else 8192
        val skip = frames / 2
        val input = sineStereo(frames, sr, freqHz, amplitude)
        val output = input.copyOf()
        dsp.processStereoBuffer(output, frames)
        val inRms = rmsChannel(input, 0, skip, frames)
        val outRms = rmsChannel(output, 0, skip, frames)
        return 20.0 * log10((outRms / inRms).coerceAtLeast(1e-9))
    }

    @Test
    fun `bass and treble rotary shelves shape low and high ends cleanly with anti-double-boost protection`() {
        val dsp = SonoraDspProcessor()
        val sr = 48000
        val baseSnap = SonoraDspSnapshot(
            eqEnabled = true,
            eqGainsDb = FloatArray(10) { 0f },
            spatialConfig = SpatialAudioConfig(isEnabled = false)
        )

        val bassSnap = baseSnap.copy(bassShelfDb = 8.0f)
        val bassVsMid = measureGainDb(dsp, bassSnap, 50.0, sr) - measureGainDb(dsp, bassSnap, 1000.0, sr)
        assertEquals("Bass shelf +8 dB should boost 50 Hz relative to 1 kHz", 8.0, bassVsMid, 1.4)

        val trebleSnap = baseSnap.copy(trebleShelfDb = 8.0f)
        val trebleVsMid = measureGainDb(dsp, trebleSnap, 12000.0, sr) - measureGainDb(dsp, trebleSnap, 1000.0, sr)
        assertEquals("Treble shelf +8 dB should boost 12 kHz relative to 1 kHz", 8.0, trebleVsMid, 1.6)

        // Anti-double-boost protection when 10-band bass is already heavily boosted
        val heavyBassEq = floatArrayOf(12f, 12f, 10f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
        val (effBass, effTreble) = EqualizerCalibration.computeEffectiveToneShelvesDb(
            requestedBassDb = 10.0f,
            requestedTrebleDb = 6.0f,
            eq10GainsDb = heavyBassEq
        )
        assertTrue(
            "Anti-double-boost must scale Bass shelf down when 10-band bass is already +12 dB (got $effBass)",
            effBass in 2.0f..7.5f
        )
        assertEquals("Unboosted Treble shelf should pass through at full requested gain", 6.0f, effTreble, 0.25f)
    }

    @Test
    fun `dynamic mode computes real-time bounded spectral offsets and smoothly returns to zero in manual mode`() {
        val dsp = SonoraDspProcessor()
        val sr = 48000
        dsp.configureSampleRate(sr)

        val dynSnap = SonoraDspSnapshot(
            eqEnabled = true,
            dynamicModeEnabled = true,
            eqGainsDb = FloatArray(10) { 0f },
            spatialConfig = SpatialAudioConfig(isEnabled = false)
        )
        dsp.updateSnapshot(dynSnap)

        // Feed quiet 1 kHz audio so loudness contour + spectral adaptation produces non-zero offsets
        repeat(24) {
            val block = sineStereo(1024, sr, 1000.0, amplitude = 0.04f)
            dsp.processStereoBuffer(block, 1024)
        }
        val activeOffsets = FloatArray(10)
        dsp.copyDynamicBandOffsets(activeOffsets)
        assertTrue(
            "Dynamic Mode must produce measurable bounded band offsets (got ${activeOffsets.toList()})",
            activeOffsets.any { abs(it) > 0.15f }
        )
        assertTrue("All dynamic offsets must stay bounded within ±3.5 dB", activeOffsets.all { it in -3.6f..3.6f })

        // Switch back to Manual mode -> offsets must smoothly decay back to 0.0 dB
        dsp.updateSnapshot(dynSnap.copy(dynamicModeEnabled = false))
        repeat(48) {
            val block = sineStereo(1024, sr, 1000.0, amplitude = 0.25f)
            dsp.processStereoBuffer(block, 1024)
        }
        val manualOffsets = FloatArray(10)
        dsp.copyDynamicBandOffsets(manualOffsets)
        assertTrue(
            "Switching back to Manual must decay all Dynamic offsets to 0 dB (got ${manualOffsets.toList()})",
            manualOffsets.all { abs(it) < 0.08f }
        )
    }

    @Test
    fun `stereo compressor applies ratio gain reduction makeup gain and sidechain HPF filtering`() {
        val dsp = SonoraDspProcessor()
        val sr = 48000
        dsp.configureSampleRate(sr)

        val compSnap = SonoraDspSnapshot(
            eqEnabled = true,
            eqGainsDb = FloatArray(10) { 0f },
            spatialConfig = SpatialAudioConfig(isEnabled = false),
            compressorEnabled = true,
            compressorAttackMs = 2.0f,
            compressorReleaseMs = 80.0f,
            compressorRatio = 8.0f,
            compressorThresholdDb = -24.0f,
            compressorMakeupGainDb = 0.0f,
            compressorSidechainFreqHz = 80.0f
        )
        val loudIn = sineStereo(8192, sr, 1000.0, amplitude = 0.70f)
        dsp.resetTransientState(resetSmoothers = true)
        dsp.updateSnapshot(compSnap)
        val compOut = loudIn.copyOf()
        dsp.processStereoBuffer(compOut, 8192)

        val grAt80HzSc = dsp.lastCompressorGainReductionDb
        val inRms = rmsChannel(loudIn, 0, 2048, 8192)
        val compRms = rmsChannel(compOut, 0, 2048, 8192)
        assertTrue("Compressor must report positive gain reduction (was $grAt80HzSc dB)", grAt80HzSc > 8.0f)
        assertTrue("Compressed loud signal must be attenuated (in=$inRms, out=$compRms)", compRms < inRms * 0.45)

        // Makeup gain boosts compressed output
        dsp.resetTransientState(resetSmoothers = true)
        dsp.updateSnapshot(compSnap.copy(compressorMakeupGainDb = 6.0f))
        val makeupOut = loudIn.copyOf()
        dsp.processStereoBuffer(makeupOut, 8192)
        val makeupRms = rmsChannel(makeupOut, 0, 2048, 8192)
        assertTrue("Makeup gain +6 dB must raise compressed level (noMakeup=$compRms, makeup=$makeupRms)", makeupRms > compRms * 1.55)

        // Sidechain HPF verification: 80 Hz tone triggers heavy GR at 20 Hz sidechain, much less at 1500 Hz sidechain
        val bassTone = sineStereo(8192, sr, 80.0, amplitude = 0.65f)
        dsp.resetTransientState(resetSmoothers = true)
        dsp.updateSnapshot(compSnap.copy(compressorSidechainFreqHz = 20.0f))
        dsp.processStereoBuffer(bassTone.copyOf(), 8192)
        val grLowSc = dsp.lastCompressorGainReductionDb

        dsp.resetTransientState(resetSmoothers = true)
        dsp.updateSnapshot(compSnap.copy(compressorSidechainFreqHz = 1500.0f))
        dsp.processStereoBuffer(bassTone.copyOf(), 8192)
        val grHighSc = dsp.lastCompressorGainReductionDb
        assertTrue(
            "High sidechain HPF (1500 Hz) must ignore 80 Hz bass energy compared to 20 Hz sidechain (lowSc=$grLowSc, highSc=$grHighSc)",
            grHighSc < grLowSc - 6.0f
        )
    }

    @Test
    fun `master filter LPF HPF BPF and resonance damping shape spectrum accurately`() {
        val dsp = SonoraDspProcessor()
        val sr = 48000
        val base = SonoraDspSnapshot(
            eqEnabled = true,
            eqGainsDb = FloatArray(10) { 0f },
            spatialConfig = SpatialAudioConfig(isEnabled = false),
            filterEnabled = true,
            filterResonanceQ = 0.71f,
            filterDamping = 0.0f
        )

        // LPF @ 1000 Hz passes 200 Hz, strongly attenuates 8 kHz
        val lpf = base.copy(filterType = EqFilterType.LOW_PASS, filterCutoffHz = 1000f)
        val lpfLow = measureGainDb(dsp, lpf, 200.0, sr)
        val lpfHigh = measureGainDb(dsp, lpf, 8000.0, sr)
        assertTrue("LPF @ 1 kHz must attenuate 8 kHz by > 24 dB relative to 200 Hz (delta=${lpfLow - lpfHigh})", lpfLow - lpfHigh > 24.0)

        // HPF @ 1000 Hz passes 5 kHz, strongly attenuates 100 Hz
        val hpf = base.copy(filterType = EqFilterType.HIGH_PASS, filterCutoffHz = 1000f)
        val hpfLow = measureGainDb(dsp, hpf, 100.0, sr)
        val hpfHigh = measureGainDb(dsp, hpf, 5000.0, sr)
        assertTrue("HPF @ 1 kHz must attenuate 100 Hz by > 24 dB relative to 5 kHz (delta=${hpfHigh - hpfLow})", hpfHigh - hpfLow > 24.0)

        // BPF @ 1000 Hz passes 1 kHz, attenuates 100 Hz & 8 kHz
        val bpf = base.copy(filterType = EqFilterType.BAND_PASS, filterCutoffHz = 1000f, filterResonanceQ = 2.0f)
        val bpfCenter = measureGainDb(dsp, bpf, 1000.0, sr)
        val bpfLow = measureGainDb(dsp, bpf, 100.0, sr)
        val bpfHigh = measureGainDb(dsp, bpf, 8000.0, sr)
        assertTrue("BPF @ 1 kHz must attenuate 100 Hz (delta=${bpfCenter - bpfLow})", bpfCenter - bpfLow > 14.0)
        assertTrue("BPF @ 1 kHz must attenuate 8 kHz (delta=${bpfCenter - bpfHigh})", bpfCenter - bpfHigh > 14.0)

        // High-Q damping tames resonant peak at cutoff
        val resonantUndamped = base.copy(filterType = EqFilterType.LOW_PASS, filterCutoffHz = 2000f, filterResonanceQ = 6.0f, filterDamping = 0.0f)
        val resonantDamped = resonantUndamped.copy(filterDamping = 0.85f)
        val peakUndamped = measureGainDb(dsp, resonantUndamped, 2000.0, sr, amplitude = 0.05f)
        val peakDamped = measureGainDb(dsp, resonantDamped, 2000.0, sr, amplitude = 0.05f)
        assertTrue("Filter damping must tame high-Q resonant peak (undamped=$peakUndamped, damped=$peakDamped)", peakUndamped - peakDamped > 6.0)
    }

    @Test
    fun `reverb produces decaying acoustic tail and stereo expansion widens highs while preserving mono bass`() {
        val dsp = SonoraDspProcessor()
        val sr = 48000
        dsp.configureSampleRate(sr)

        // 1. Reverb impulse tail verification
        val revSnap = SonoraDspSnapshot(
            eqEnabled = true,
            eqGainsDb = FloatArray(10) { 0f },
            spatialConfig = SpatialAudioConfig(isEnabled = false),
            reverbEnabled = true,
            reverbRoomSize = 0.75f,
            reverbPreDelayMs = 15f,
            reverbPreDelayMix = 35f,
            reverbMix = 55f,
            reverbDamping = 0.30f,
            stereoExpansionPercent = 0f
        )
        dsp.resetTransientState(resetSmoothers = true)
        dsp.updateSnapshot(revSnap)
        val frames = 16384
        val impulseBuf = FloatArray(frames * 2)
        for (i in 0 until 256) {
            val s = (sin(2.0 * PI * 1200.0 * i / sr) * 0.5).toFloat()
            impulseBuf[i * 2] = s
            impulseBuf[i * 2 + 1] = s
        }
        dsp.processStereoBuffer(impulseBuf, frames)
        val tailRms = rmsChannel(impulseBuf, 0, skipFrames = 4096, totalFrames = 10000)
        assertTrue("Reverb must generate audible decaying tail after burst (tailRms=$tailRms)", tailRms > 0.004)
        assertFalse("Reverb must never trigger safety bypass", dsp.isSafetyBypassed)

        // 2. Phase-safe Stereo Expansion: widens HF side energy while tightening <120 Hz bass side
        val wideSnap = revSnap.copy(reverbMix = 0f, reverbPreDelayMix = 0f, stereoExpansionPercent = 90f)
        val hfStereo = sineStereo(8192, sr, 2500.0, amplitude = 0.30f, phaseShiftR = 0.6)
        val lfStereo = sineStereo(8192, sr, 60.0, amplitude = 0.30f, phaseShiftR = 0.6)

        fun sideRms(buf: FloatArray): Double {
            var sumSq = 0.0
            for (i in 2048 until 8192) {
                val side = 0.5 * (buf[i * 2] - buf[i * 2 + 1])
                sumSq += side * side
            }
            return sqrt(sumSq / (8192 - 2048))
        }

        val hfDrySide = sideRms(hfStereo)
        val lfDrySide = sideRms(lfStereo)

        dsp.resetTransientState(resetSmoothers = true)
        dsp.updateSnapshot(wideSnap)
        val hfOut = hfStereo.copyOf()
        dsp.processStereoBuffer(hfOut, 8192)
        val hfWetSide = sideRms(hfOut)

        dsp.resetTransientState(resetSmoothers = true)
        dsp.updateSnapshot(wideSnap)
        val lfOut = lfStereo.copyOf()
        dsp.processStereoBuffer(lfOut, 8192)
        val lfWetSide = sideRms(lfOut)

        assertTrue("Stereo expansion must increase 2.5 kHz side width (dry=$hfDrySide, wet=$hfWetSide)", hfWetSide > hfDrySide * 1.45)
        assertTrue("Stereo expansion must tighten 60 Hz sub-bass toward mono (dry=$lfDrySide, wet=$lfWetSide)", lfWetSide < lfDrySide * 0.75)
    }

    @Test
    fun `balance output volume peak limiter ceiling and extreme stacked effects remain finite and clipping-free`() {
        val dsp = SonoraDspProcessor()
        val sr = 48000
        dsp.configureSampleRate(sr)

        // 1. Balance right (+0.8): Left attenuated, Right full
        val balSnap = SonoraDspSnapshot(
            eqEnabled = true,
            eqGainsDb = FloatArray(10) { 0f },
            spatialConfig = SpatialAudioConfig(isEnabled = false),
            eqBalance = 0.8f
        )
        dsp.resetTransientState(resetSmoothers = true)
        dsp.updateSnapshot(balSnap)
        val balBuf = sineStereo(4096, sr, 1000.0, amplitude = 0.4f)
        dsp.processStereoBuffer(balBuf, 4096)
        val balL = rmsChannel(balBuf, 0, 1024, 4096)
        val balR = rmsChannel(balBuf, 1, 1024, 4096)
        assertTrue("Right balance (+0.8) must attenuate Left vs Right (L=$balL, R=$balR)", balL < balR * 0.30)

        // 2. EQ Output Volume = 0% produces clean silence WITHOUT triggering safety bypass
        val muteSnap = balSnap.copy(eqBalance = 0f, eqOutputGainLinear = 0f)
        dsp.resetTransientState(resetSmoothers = true)
        dsp.updateSnapshot(muteSnap)
        val muteBuf = sineStereo(4096, sr, 1000.0, amplitude = 0.5f)
        dsp.processStereoBuffer(muteBuf, 4096)
        assertFalse("0% EQ Output Volume must not trigger safety bypass", dsp.isSafetyBypassed)
        assertTrue("0% EQ Output Volume must output silence", rmsChannel(muteBuf, 0, 1024, 4096) < 1e-4)

        // 3. Peak Limiter strictly honors configured -6 dB (0.501) ceiling
        val limSnap = SonoraDspSnapshot(
            eqEnabled = true,
            eqGainsDb = FloatArray(10) { 0f },
            spatialConfig = SpatialAudioConfig(isEnabled = false),
            eqOutputGainLinear = 1.8f,
            limiterEnabled = true,
            limiterThresholdDb = -6.0f,
            limiterAttackMs = 0.2f,
            limiterReleaseMs = 50.0f
        )
        dsp.resetTransientState(resetSmoothers = true)
        dsp.updateSnapshot(limSnap)
        val hotBuf = sineStereo(8192, sr, 1000.0, amplitude = 0.70f)
        dsp.processStereoBuffer(hotBuf, 8192)
        var steadyPeak = 0f
        for (i in 2048 until 8192) {
            val a = maxOf(abs(hotBuf[i * 2]), abs(hotBuf[i * 2 + 1]))
            if (a > steadyPeak) steadyPeak = a
        }
        assertTrue("Peak limiter at -6 dB must hold steady peaks <= 0.55f (was $steadyPeak)", steadyPeak <= 0.55f)
        assertTrue("Peak limiter must report gain reduction", dsp.lastLimiterGainReductionDb > 3.0f)

        // 4. Extreme stacked DSP stress test (All modules active at high settings)
        val extremeSnap = SonoraDspSnapshot(
            eqEnabled = true,
            dynamicModeEnabled = true,
            eqGainsDb = FloatArray(10) { 15f },
            eqPreampDb = 6f,
            bassShelfDb = 12f,
            trebleShelfDb = 12f,
            compressorEnabled = true,
            compressorRatio = 12f,
            compressorThresholdDb = -30f,
            compressorMakeupGainDb = 18f,
            filterEnabled = true,
            filterType = EqFilterType.LOW_PASS,
            filterCutoffHz = 6000f,
            filterResonanceQ = 5.0f,
            filterDamping = 0.4f,
            reverbEnabled = true,
            reverbRoomSize = 0.9f,
            reverbMix = 60f,
            stereoExpansionPercent = 85f,
            eqOutputGainLinear = 3.16f,
            limiterEnabled = true,
            limiterThresholdDb = -0.8f,
            spatialConfig = SpatialAudioConfig(isEnabled = false)
        )
        dsp.resetTransientState(resetSmoothers = true)
        dsp.updateSnapshot(extremeSnap)
        val stressBuf = sineStereo(8192, sr, 440.0, amplitude = 0.85f)
        dsp.processStereoBuffer(stressBuf, 8192)
        assertFalse("Extreme stacked DSP must never trip safety bypass", dsp.isSafetyBypassed)
        assertTrue("All samples must be finite and <= 0.995f", stressBuf.all { it.isFinite() && abs(it) <= 0.995f })
    }

    @Test
    fun `lossless v1 15-band to v2 10-band preferences migration preserves backups and persists new effects`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val rawPrefs = context.getSharedPreferences("sonora_adaptive_equalizer_prefs", Context.MODE_PRIVATE)
        rawPrefs.edit().clear().commit()

        // Seed legacy v1 15-band preferences (schema version absent / 1)
        val legacy15 = "6.0,5.5,5.0,4.0,2.5,1.0,0.0,-1.0,-2.0,-1.5,0.0,1.5,3.0,4.5,5.0"
        val legacyCustom15 = "3.0,3.0,2.0,1.0,0.0,0.0,0.0,0.0,1.0,2.0,2.0,2.0,3.0,4.0,4.0"
        rawPrefs.edit()
            .putBoolean("eq_enabled", true)
            .putString("eq_mode", "MANUAL")
            .putString("eq_profile_id", "custom")
            .putString("eq_manual_gains", legacy15)
            .putString("eq_custom_gains", legacyCustom15)
            .putFloat("eq_preamp_db", -2.5f)
            .commit()

        val eqPrefs = EqualizerPreferences(context)
        val migrated = eqPrefs.loadSettings()

        assertEquals("Migrated manualBands must have 10 ISO octave bands", 10, migrated.manualBands.size)
        assertEquals("Migrated customBands must have 10 ISO octave bands", 10, migrated.customBands.size)
        assertEquals(-2.5f, migrated.preampDb, 0.01f)
        // Bass (~31-62 Hz) stays positive (~+5..6 dB), mid (~1 kHz) stays negative (~-2 dB), treble (~16 kHz) stays +5 dB
        assertTrue("Migrated 31 Hz band preserves bass boost (${migrated.manualBands[0]})", migrated.manualBands[0] > 4.5f)
        assertTrue("Migrated 1 kHz band preserves mid cut (${migrated.manualBands[5]})", migrated.manualBands[5] < -1.0f)
        assertEquals("Migrated 16 kHz band matches exact 16 kHz endpoint", 5.0f, migrated.manualBands[9], 0.2f)

        // Verify backups were preserved losslessly
        assertEquals(2, rawPrefs.getInt("eq_schema_version", 0))
        assertEquals(legacy15, rawPrefs.getString("eq_legacy_15band_manual_backup", null))
        assertEquals(legacyCustom15, rawPrefs.getString("eq_legacy_15band_custom_backup", null))

        // Verify legacy 15-band Room custom preset resamples cleanly via applyCustomPresetGains
        val engine = AdaptiveEqualizerEngine.getInstance(context)
        engine.reloadFromPreferences()
        val legacyRoomGains = floatArrayOf(4f, 4f, 3f, 2f, 1f, 0f, 0f, 0f, -2f, -1f, 0f, 1f, 2f, 3f, 4f)
        engine.applyCustomPresetGains(legacyRoomGains, "user_LegacyRoom")
        assertEquals(10, engine.settings.value.manualBands.size)
        assertEquals("user_LegacyRoom", engine.settings.value.selectedProfileId)

        // Verify new Effects settings persist and restore cleanly
        engine.setBassDb(4.5f)
        engine.setTrebleDb(-2.0f)
        engine.setCompressorEnabled(true)
        engine.setCompressorRatio(6.0f)
        engine.setFilterEnabled(true)
        engine.setFilterType(EqFilterType.HIGH_PASS)
        engine.setFilterCutoffHz(180f)
        engine.setReverbEnabled(true)
        engine.setStereoExpansionPercent(45f)
        engine.setBalance(-0.25f)
        engine.setOutputVolumePercent(120f)
        engine.setLimiterThresholdDb(-2.5f)

        val restored = eqPrefs.loadSettings()
        assertEquals(4.5f, restored.bassDb, 0.01f)
        assertEquals(-2.0f, restored.trebleDb, 0.01f)
        assertTrue(restored.compressorEnabled)
        assertEquals(6.0f, restored.compressorRatio, 0.01f)
        assertTrue(restored.filterEnabled)
        assertEquals(EqFilterType.HIGH_PASS, restored.filterType)
        assertEquals(180f, restored.filterCutoffHz, 0.5f)
        assertTrue(restored.reverbEnabled)
        assertEquals(45f, restored.stereoExpansionPercent, 0.1f)
        assertEquals(-0.25f, restored.balance, 0.01f)
        assertEquals(120f, restored.outputVolumePercent, 0.1f)
        assertEquals(-2.5f, restored.limiterThresholdDb, 0.01f)
    }
}
