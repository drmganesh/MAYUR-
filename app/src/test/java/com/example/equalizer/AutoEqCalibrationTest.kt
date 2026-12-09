package com.example.equalizer

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import com.example.audio.SonoraDspProcessor
import com.example.audio.SonoraDspSnapshot
import com.example.equalizer.autoeq.AutoEqCatalogRepository
import com.example.equalizer.autoeq.AutoEqFilter
import com.example.equalizer.autoeq.AutoEqFilterType
import com.example.equalizer.autoeq.AutoEqFormFactor
import com.example.equalizer.autoeq.AutoEqTargetCurve
import com.example.model.SpatialAudioConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36]) // Verify Android 8.0 (API 26) and Android 16 (API 36)
class AutoEqCalibrationTest {

    private fun sineStereo(
        frames: Int,
        sampleRate: Int,
        freqHz: Double,
        amplitude: Float = 0.25f,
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

        val isLow = freqHz < 120.0
        val totalFrames = if (isLow) 24576 else 8192
        val skipFrames = if (isLow) 16384 else 2048
        val input = sineStereo(totalFrames, sampleRate, freqHz, amplitude)
        val output = input.copyOf()
        dsp.processStereoBuffer(output, totalFrames)

        val inRms = rmsSteadyState(input, skipFrames, totalFrames)
        val outRms = rmsSteadyState(output, skipFrames, totalFrames)
        return 20.0 * log10((outRms / inRms).coerceAtLeast(1e-9))
    }

    private fun theoreticalFiltersGainDbAt(
        filters: List<AutoEqFilter>,
        freqHz: Double,
        sampleRate: Int
    ): Double {
        val coeffs = DoubleArray(5)
        var totalDb = 0.0
        for (f in filters) {
            val active = BiquadFilter.computeAutoEqFilterCoefficients(
                filter = f,
                sampleRateHz = sampleRate.toDouble(),
                outCoeffs = coeffs,
                offset = 0
            )
            if (active) {
                totalDb += BiquadFilter.evaluateMagnitudeDb(
                    b0 = coeffs[0],
                    b1 = coeffs[1],
                    b2 = coeffs[2],
                    a1 = coeffs[3],
                    a2 = coeffs[4],
                    freqHz = freqHz,
                    sampleRateHz = sampleRate.toDouble()
                )
            }
        }
        return totalDb
    }

    private fun clearPrefs(context: Context) {
        context.getSharedPreferences("sonora_adaptive_equalizer_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun `offline AutoEq catalog loads genuine validated profiles with zero network and rejects malformed data`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = AutoEqCatalogRepository(context)
        val catalog = repo.getCatalog()

        assertEquals("Expected all 8,850 verified upstream AutoEq profiles", 8850, catalog.profiles.size)
        assertTrue("Expected > 600 manufacturers, got ${catalog.manufacturers.size}", catalog.manufacturers.size > 600)
        assertEquals("Expected all 23 upstream measurement sources", 23, catalog.sourceCount)
        assertEquals("7ae0f56d53074872b028649617a22bbb4232feb7", catalog.commitSha)
        assertTrue(catalog.licenseNotice.contains("MIT License"))

        // Verify every single packaged profile across all 8,850 entries has valid finite filters and preamp
        for (profile in catalog.profiles) {
            assertTrue("Profile ${profile.id} must have >= 1 valid filter", profile.filters.isNotEmpty())
            assertTrue("Profile ${profile.id} preamp must be finite", profile.preampDb.isFinite())
            for (filter in profile.filters) {
                assertTrue("Filter in ${profile.id} must be valid: $filter", filter.isValid())
            }
        }

        // Verify real search across both mainstream & audiophile brands from the full database
        val xm4 = repo.searchProfiles("WH-1000XM4")
        assertTrue("Expected verified Sony WH-1000XM4 profiles", xm4.isNotEmpty())
        assertTrue(xm4.all { it.manufacturer == "Sony" })

        val hd650 = repo.searchProfiles("HD 650", manufacturerFilter = "Sennheiser")
        assertTrue("Expected verified Sennheiser HD 650 profiles", hd650.isNotEmpty())

        assertTrue("Expected HIFIMAN Sundara in full catalog", repo.searchProfiles("Sundara", "HIFIMAN").isNotEmpty())
        assertTrue("Expected Focal Utopia in full catalog", repo.searchProfiles("Utopia", "Focal").isNotEmpty())
        assertTrue("Expected Koss Porta Pro in full catalog", repo.searchProfiles("Porta Pro", "Koss").isNotEmpty())
        assertTrue("Expected Truthear Hexa in full catalog", repo.searchProfiles("Hexa").isNotEmpty())
        assertTrue("Expected Audeze LCD-X in full catalog", repo.searchProfiles("LCD-X", "Audeze").isNotEmpty())

        val unavailable = repo.searchProfiles("NonExistent Unicorn Headphones 9000")
        assertTrue("Unavailable headphone model must return empty list honestly", unavailable.isEmpty())

        // Verify malformed/unsupported TSV rows are safely rejected without crashing
        val malformedTsv = listOf(
            "#schemaVersion=2",
            "#commitSha=test",
            "bad_short_line\tonly_two_cols",
            "bad_filters\tBrand\tBad\tBrand Bad\tDefault\tsrc\tover-ear\tover-ear\tharman_over_ear_2018\t-2.0\tx\tFIR:1000:5:1;PK:-10:999:0",
            "good_row\tBrand\tGood\tBrand Good\tDefault\tsrc\tover-ear\tover-ear\tharman_over_ear_2018\t-3.5\ty\tLSC:105:3.5:0.70;BOGUS:500:2:1"
        ).joinToString("\n")
        val parsedTsv = AutoEqCatalogRepository.fromTsvForTests(malformedTsv).getCatalog()
        assertEquals(1, parsedTsv.profiles.size)
        assertEquals("good_row", parsedTsv.profiles.first().id)
        assertEquals(1, parsedTsv.profiles.first().filters.size)
        assertEquals(AutoEqFilterType.LOW_SHELF, parsedTsv.profiles.first().filters.first().type)

        // Verify malformed/unsupported JSON filter data is safely rejected without crashing
        val malformedJson = """
            {
              "schemaVersion": 1,
              "repositoryUrl": "https://github.com/jaakkopasanen/AutoEq",
              "commitSha": "test",
              "commitDate": "2025-07-20",
              "licenseNotice": "MIT",
              "profiles": [
                {
                  "id": "bad_only_invalid_filters",
                  "manufacturer": "Test",
                  "model": "Bad",
                  "fullName": "Test Bad",
                  "variant": "Default",
                  "source": "test",
                  "rig": "over-ear",
                  "formFactor": "over-ear",
                  "baseTargetId": "harman_over_ear_2018",
                  "preampDb": -3.0,
                  "repoPath": "x",
                  "filters": [
                    {"type": "UNSUPPORTED_FIR", "fc": 1000, "gain": 5.0, "q": 1.0},
                    {"type": "PK", "fc": -50, "gain": 999.0, "q": 0.0}
                  ]
                },
                {
                  "id": "partial_valid",
                  "manufacturer": "Test",
                  "model": "Good",
                  "fullName": "Test Good",
                  "variant": "Default",
                  "source": "test",
                  "rig": "over-ear",
                  "formFactor": "over-ear",
                  "baseTargetId": "harman_over_ear_2018",
                  "preampDb": -4.0,
                  "repoPath": "y",
                  "filters": [
                    {"type": "LSC", "fc": 105.0, "gain": 3.5, "q": 0.70},
                    {"type": "BOGUS", "fc": 1000.0, "gain": 4.0, "q": 1.0}
                  ]
                }
              ]
            }
        """.trimIndent()
        val parsed = AutoEqCatalogRepository.fromJsonForTests(malformedJson).getCatalog()
        assertEquals(1, parsed.profiles.size)
        assertEquals("partial_valid", parsed.profiles.first().id)
        assertEquals(1, parsed.profiles.first().filters.size)
        assertEquals(AutoEqFilterType.LOW_SHELF, parsed.profiles.first().filters.first().type)
    }

    @Test
    fun `parametric PK LSC and HSC biquad filters match theoretical AutoEq response in real PCM DSP`() {
        val dsp = SonoraDspProcessor()
        val sr = 48000
        val filters = listOf(
            AutoEqFilter(AutoEqFilterType.LOW_SHELF, fcHz = 105f, gainDb = 5.0f, qFactor = 0.70f),
            AutoEqFilter(AutoEqFilterType.PEAKING, fcHz = 1000f, gainDb = -6.0f, qFactor = 1.80f),
            AutoEqFilter(AutoEqFilterType.HIGH_SHELF, fcHz = 10000f, gainDb = 4.0f, qFactor = 0.70f)
        )

        val snap = SonoraDspSnapshot(
            globalBypass = false,
            eqEnabled = true,
            eqGainsDb = FloatArray(10) { 0f },
            spatialConfig = SpatialAudioConfig(isEnabled = false),
            autoEqEnabled = true,
            autoEqFilters = filters,
            autoEqProfilePreampDb = 0f,
            autoEqIsBaseTarget = false,
            autoEqRevision = 1L
        )

        // Compare relative frequency-response differences (cancels uniform broadband headroom preamp)
        val measured40 = measureDspGainDbAt(dsp, snap, 40.0, sr)
        val measured1k = measureDspGainDbAt(dsp, snap, 1000.0, sr)
        val measured14k = measureDspGainDbAt(dsp, snap, 14000.0, sr)

        val expected40 = theoreticalFiltersGainDbAt(filters, 40.0, sr)
        val expected1k = theoreticalFiltersGainDbAt(filters, 1000.0, sr)
        val expected14k = theoreticalFiltersGainDbAt(filters, 14000.0, sr)

        assertEquals(
            "Low-shelf (40 Hz) vs mid peaking cut (1 kHz) delta should match exact RBJ biquad theory",
            expected40 - expected1k,
            measured40 - measured1k,
            0.85
        )
        assertEquals(
            "High-shelf (14 kHz) vs mid peaking cut (1 kHz) delta should match exact RBJ biquad theory",
            expected14k - expected1k,
            measured14k - measured1k,
            0.85
        )
    }

    @Test
    fun `genuine packaged headphone profiles alter audio spectrum and switching profiles updates DSP cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = AutoEqCatalogRepository(context)
        val xm4 = repo.searchProfiles("WH-1000XM4", "Sony").first()
        val hd650 = repo.searchProfiles("HD 650", "Sennheiser").first()
        assertNotEquals(xm4.id, hd650.id)

        val dsp = SonoraDspProcessor()
        val sr = 48000

        val xm4Filters = xm4.resolveFiltersForTarget(AutoEqTargetCurve.HARMAN_OVER_EAR_2018)
        val hd650Filters = hd650.resolveFiltersForTarget(AutoEqTargetCurve.HARMAN_OVER_EAR_2018)

        val snapXm4 = SonoraDspSnapshot(
            eqEnabled = true,
            eqGainsDb = FloatArray(10) { 0f },
            spatialConfig = SpatialAudioConfig(isEnabled = false),
            autoEqEnabled = true,
            autoEqFilters = xm4Filters,
            autoEqProfilePreampDb = xm4.preampDb,
            autoEqIsBaseTarget = true,
            autoEqRevision = 1L
        )
        val snapHd650 = snapXm4.copy(
            autoEqFilters = hd650Filters,
            autoEqProfilePreampDb = hd650.preampDb,
            autoEqRevision = 2L
        )

        // WH-1000XM4 has strong bass reduction around 100 Hz; HD 650 has sub-bass boost around 40-60 Hz
        val xm4Tilt = measureDspGainDbAt(dsp, snapXm4, 60.0, sr) - measureDspGainDbAt(dsp, snapXm4, 1000.0, sr)
        val hd650Tilt = measureDspGainDbAt(dsp, snapHd650, 60.0, sr) - measureDspGainDbAt(dsp, snapHd650, 1000.0, sr)

        assertTrue(
            "Expected HD 650 sub-bass correction ($hd650Tilt dB) to differ markedly from WH-1000XM4 ($xm4Tilt dB)",
            hd650Tilt - xm4Tilt > 4.0
        )
    }

    @Test
    fun `target curve switching alters bass and treble measurably and enforces form-factor compatibility`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = AutoEqCatalogRepository(context)
        val hd650 = repo.searchProfiles("HD 650", "Sennheiser").first()
        val airPodsPro = repo.searchProfiles("AirPods Pro", "Apple").first()

        // Form factor compatibility check: incompatible targets resolve to form factor default, never substituted blindly
        assertEquals(AutoEqFormFactor.OVER_EAR, hd650.formFactor)
        assertEquals(
            AutoEqTargetCurve.HARMAN_OVER_EAR_2018,
            AutoEqTargetCurve.resolveForFormFactor(AutoEqTargetCurve.HARMAN_IN_EAR_2019.id, hd650.formFactor)
        )
        assertTrue(airPodsPro.formFactor.isInEarFamily)
        assertEquals(
            AutoEqTargetCurve.AUTOEQ_IN_EAR,
            AutoEqTargetCurve.resolveForFormFactor(AutoEqTargetCurve.HARMAN_OVER_EAR_2018.id, airPodsPro.formFactor)
        )

        val dsp = SonoraDspProcessor()
        val sr = 48000

        // Over-ear target delta: Harman OE 2018 vs Harman OE 2018 (No Bass Boost) removes ~6 dB at 40 Hz relative to 1 kHz
        val harmanFilters = hd650.resolveFiltersForTarget(AutoEqTargetCurve.HARMAN_OVER_EAR_2018)
        val noBassFilters = hd650.resolveFiltersForTarget(AutoEqTargetCurve.HARMAN_OVER_EAR_2018_NO_BASS)

        val snapHarman = SonoraDspSnapshot(
            eqEnabled = true,
            eqGainsDb = FloatArray(10) { 0f },
            spatialConfig = SpatialAudioConfig(isEnabled = false),
            autoEqEnabled = true,
            autoEqFilters = harmanFilters,
            autoEqProfilePreampDb = hd650.preampDb,
            autoEqIsBaseTarget = true,
            autoEqRevision = 10L
        )
        val snapNoBass = snapHarman.copy(
            autoEqFilters = noBassFilters,
            autoEqIsBaseTarget = false,
            autoEqRevision = 11L
        )

        val harmanBassVsMid = measureDspGainDbAt(dsp, snapHarman, 40.0, sr) - measureDspGainDbAt(dsp, snapHarman, 1000.0, sr)
        val noBassBassVsMid = measureDspGainDbAt(dsp, snapNoBass, 40.0, sr) - measureDspGainDbAt(dsp, snapNoBass, 1000.0, sr)
        assertEquals(
            "Switching Harman OE 2018 -> No Bass Boost should reduce 40 Hz shelf by ~6 dB",
            6.0,
            harmanBassVsMid - noBassBassVsMid,
            1.1
        )
    }

    @Test
    fun `AutoEq and 10-band EQ work together in series and disabling AutoEq restores 10-band EQ untouched`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        clearPrefs(context)
        val engine = AdaptiveEqualizerEngine.getInstance(context)
        engine.reloadFromPreferences()
        engine.setMasterEnabled(true)
        engine.resetToFlat()
        engine.resetAutoEq()

        // Configure custom 10-band manual curve (+6 dB at 1 kHz, +4 dB at 125 Hz)
        engine.setMode(EqualizerMode.MANUAL)
        engine.setManualBandGain(2, 4.0f) // 125 Hz
        engine.setManualBandGain(5, 6.0f) // 1 kHz
        val savedManualBefore = engine.settings.value.manualBands.copyOf()

        // Enable AutoEq for Sennheiser HD 650
        val hd650 = engine.searchAutoEqProfiles("HD 650", "Sennheiser").first()
        engine.selectAutoEqProfile(hd650.id)

        // Manual 10-band values must NEVER be overwritten by AutoEq
        assertTrue(savedManualBefore.contentEquals(engine.settings.value.manualBands))
        assertTrue(engine.autoEqState.value.isActive)

        val dsp = SonoraDspProcessor()
        val sr = 48000
        val eqOnlySnap = SonoraDspSnapshot(
            eqEnabled = true,
            eqGainsDb = engine.settings.value.getEffectiveGains(),
            eqQFactor = engine.settings.value.macroProfile.qFactor,
            spatialConfig = SpatialAudioConfig(isEnabled = false),
            autoEqEnabled = false
        )
        val combinedSnap = eqOnlySnap.copy(
            autoEqEnabled = true,
            autoEqFilters = engine.autoEqState.value.resolvedFilters,
            autoEqProfilePreampDb = hd650.preampDb,
            autoEqIsBaseTarget = true,
            autoEqRevision = engine.autoEqState.value.revision
        )

        val eqOnly1kVs40 = measureDspGainDbAt(dsp, eqOnlySnap, 1000.0, sr) - measureDspGainDbAt(dsp, eqOnlySnap, 40.0, sr)
        val combined1kVs40 = measureDspGainDbAt(dsp, combinedSnap, 1000.0, sr) - measureDspGainDbAt(dsp, combinedSnap, 40.0, sr)
        assertTrue(
            "Combined AutoEq + 10-band response must differ from 10-band alone (eqOnly=$eqOnly1kVs40, combined=$combined1kVs40)",
            abs(combined1kVs40 - eqOnly1kVs40) > 2.5
        )

        engine.setAutoEqEnabled(false)
        assertFalse(engine.autoEqState.value.isActive)
        assertTrue(savedManualBefore.contentEquals(engine.settings.value.manualBands))

        val restored1kVs40 = measureDspGainDbAt(dsp, eqOnlySnap, 1000.0, sr) - measureDspGainDbAt(dsp, eqOnlySnap, 40.0, sr)
        assertEquals(eqOnly1kVs40, restored1kVs40, 0.05)

        engine.setAutoEqEnabled(true)
        engine.resetToFlat()
        assertTrue(engine.settings.value.autoEqEnabled)
        assertEquals(hd650.id, engine.settings.value.autoEqProfileId)
        assertTrue(engine.settings.value.manualBands.all { abs(it) < 0.01f })

        engine.setManualBandGain(5, 5.5f)
        engine.resetAutoEq()
        assertFalse(engine.settings.value.autoEqEnabled)
        assertNull(engine.settings.value.autoEqProfileId)
        assertEquals(5.5f, engine.settings.value.manualBands[5], 0.01f)
    }

    @Test
    fun `combined preamp and headroom prevent digital clipping without double attenuation and restore cleanly`() {
        val sr = 48000
        val autoEqBoostFilters = listOf(
            AutoEqFilter(AutoEqFilterType.LOW_SHELF, fcHz = 105f, gainDb = 6.0f, qFactor = 0.70f),
            AutoEqFilter(AutoEqFilterType.PEAKING, fcHz = 1000f, gainDb = 4.0f, qFactor = 1.41f)
        )
        val eqBoostGains = FloatArray(10) { if (it == 5) 10.0f else 0f } // +10 dB at 1 kHz (overlaps +4 dB AutoEq!)
        val calibrated = FloatArray(10)
        val bandQs = FloatArray(10)
        EqualizerCalibration.calibrateBands(eqBoostGains, MacroProfile.BROAD.qFactor, sr, calibrated, bandQs)

        val autoOnlyHeadroom = EqualizerCalibration.computeCombinedAutoHeadroomDb(
            calibratedGainsDb = FloatArray(10),
            bandQs = bandQs,
            eqEnabled = true,
            autoEqFilters = autoEqBoostFilters,
            autoEqEnabled = true,
            profileRecommendedPreampDb = -6.2f,
            isBaseTargetUnmodified = true,
            sampleRate = sr
        )
        val combinedHeadroom = EqualizerCalibration.computeCombinedAutoHeadroomDb(
            calibratedGainsDb = calibrated,
            bandQs = bandQs,
            eqEnabled = true,
            autoEqFilters = autoEqBoostFilters,
            autoEqEnabled = true,
            profileRecommendedPreampDb = -6.2f,
            isBaseTargetUnmodified = true,
            sampleRate = sr
        )

        assertTrue("AutoEq-only headroom must be <= -6.2 dB, got $autoOnlyHeadroom", autoOnlyHeadroom <= -6.2f)
        assertTrue(
            "Overlapping 1 kHz boost (+4 dB AutoEq + +10 dB 10-band) must reserve deeper headroom (~ -14 dB), got $combinedHeadroom",
            combinedHeadroom <= -13.5f
        )

        val eqCutAt1k = FloatArray(10) { if (it == 5) -6.0f else 0f }
        EqualizerCalibration.calibrateBands(eqCutAt1k, MacroProfile.BROAD.qFactor, sr, calibrated, bandQs)
        val cutCombinedHeadroom = EqualizerCalibration.computeCombinedAutoHeadroomDb(
            calibratedGainsDb = calibrated,
            bandQs = bandQs,
            eqEnabled = true,
            autoEqFilters = listOf(AutoEqFilter(AutoEqFilterType.PEAKING, fcHz = 1000f, gainDb = 6.0f, qFactor = 1.41f)),
            autoEqEnabled = true,
            profileRecommendedPreampDb = -6.0f,
            isBaseTargetUnmodified = true,
            sampleRate = sr
        )
        assertTrue(
            "Opposing -6 dB 10-band cut cancelling +6 dB AutoEq peak should not double-attenuate (got $cutCombinedHeadroom)",
            cutCombinedHeadroom > -2.5f
        )

        val dsp = SonoraDspProcessor()
        dsp.configureSampleRate(sr)
        dsp.updateSnapshot(
            SonoraDspSnapshot(
                eqEnabled = true,
                eqGainsDb = eqBoostGains,
                spatialConfig = SpatialAudioConfig(isEnabled = false),
                autoEqEnabled = true,
                autoEqFilters = autoEqBoostFilters,
                autoEqProfilePreampDb = -6.2f,
                autoEqIsBaseTarget = true,
                autoEqRevision = 1L
            )
        )
        val hotSignal = sineStereo(8192, sr, 1000.0, amplitude = 0.89f)
        dsp.processStereoBuffer(hotSignal, 8192)
        var maxSample = 0f
        for (s in hotSignal) {
            assertTrue("All samples must be finite", s.isFinite())
            val a = abs(s)
            if (a > maxSample) maxSample = a
        }
        assertTrue("Combined headroom + limiter must prevent digital clipping (max=$maxSample)", maxSample <= 0.995f)

        val restoredHeadroom = EqualizerCalibration.computeCombinedAutoHeadroomDb(
            calibratedGainsDb = FloatArray(10),
            bandQs = bandQs,
            eqEnabled = true,
            autoEqFilters = autoEqBoostFilters,
            autoEqEnabled = false,
            profileRecommendedPreampDb = -6.2f,
            isBaseTargetUnmodified = true,
            sampleRate = sr
        )
        assertEquals(0f, restoredHeadroom, 0.001f)
    }

    @Test
    fun `rapid live profile switching and sample rate transitions stay click-free continuous and pole-stable`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = AutoEqCatalogRepository(context)
        val profiles = listOf(
            repo.searchProfiles("WH-1000XM4", "Sony").first(),
            repo.searchProfiles("HD 650", "Sennheiser").first(),
            repo.searchProfiles("AirPods Pro", "Apple").first(),
            repo.searchProfiles("Aria", "Moondrop").first()
        )

        val dsp = SonoraDspProcessor()
        val sr = 48000
        dsp.configureSampleRate(sr)

        // Process continuous 440 Hz tone across rapid live profile switches (2048 frames per block)
        var sampleCursor = 0L
        var prevTailSample = 0f
        var maxBoundaryJump = 0f
        val blockFrames = 2048

        profiles.forEachIndexed { idx, profile ->
            val filters = profile.resolveFiltersForTarget(AutoEqTargetCurve.defaultFor(profile.formFactor))
            dsp.updateSnapshot(
                SonoraDspSnapshot(
                    eqEnabled = true,
                    eqGainsDb = FloatArray(10) { 0f },
                    spatialConfig = SpatialAudioConfig(isEnabled = false),
                    autoEqEnabled = true,
                    autoEqFilters = filters,
                    autoEqProfilePreampDb = profile.preampDb,
                    autoEqIsBaseTarget = true,
                    autoEqRevision = idx.toLong() + 1L
                )
            )

            repeat(3) { block ->
                val chunk = sineStereo(blockFrames, sr, 440.0, amplitude = 0.25f, startSample = sampleCursor)
                sampleCursor += blockFrames
                dsp.processStereoBuffer(chunk, blockFrames)

                assertFalse("Safety bypass must never trigger during profile switch", dsp.isSafetyBypassed)
                var maxBlockPeak = 0f
                for (i in 0 until blockFrames) {
                    val sample = chunk[i * 2]
                    assertTrue("Sample must be finite", sample.isFinite())
                    val a = abs(sample)
                    if (a > maxBlockPeak) maxBlockPeak = a
                    if (i > 0) {
                        val delta = abs(sample - chunk[(i - 1) * 2])
                        if (delta > maxBoundaryJump) maxBoundaryJump = delta
                    } else if (idx > 0 || block > 0) {
                        val boundaryDelta = abs(sample - prevTailSample)
                        if (boundaryDelta > maxBoundaryJump) maxBoundaryJump = boundaryDelta
                    }
                }
                assertTrue("Playback output must remain continuous and non-silent (peak=$maxBlockPeak)", maxBlockPeak > 0.02f)
                prevTailSample = chunk[(blockFrames - 1) * 2]
            }
        }

        // At 440 Hz / 48 kHz with amplitude 0.25, natural max sample-to-sample step is ~0.015;
        // dual-bank 18ms crossfade keeps boundary jumps far below audible click threshold (< 0.12)
        assertTrue(
            "Expected click-free profile switching (max sample-to-sample jump=$maxBoundaryJump)",
            maxBoundaryJump < 0.12f
        )

        // Verify sample rate changes (44.1 kHz -> 48 kHz -> 96 kHz) remain pole-stable and accurate
        val testRates = intArrayOf(44100, 48000, 96000)
        val hd650 = profiles[1]
        val filters = hd650.resolveFiltersForTarget(AutoEqTargetCurve.HARMAN_OVER_EAR_2018)
        for (rate in testRates) {
            val coeffs = DoubleArray(5)
            for (f in filters) {
                val active = BiquadFilter.computeAutoEqFilterCoefficients(f, rate.toDouble(), coeffs, 0)
                if (active) {
                    assertTrue(
                        "Filter $f must be pole-stable at $rate Hz",
                        BiquadFilter.isPoleStable(coeffs[0], coeffs[1], coeffs[2], coeffs[3], coeffs[4])
                    )
                }
            }
            val snap = SonoraDspSnapshot(
                eqEnabled = true,
                eqGainsDb = FloatArray(10),
                spatialConfig = SpatialAudioConfig(isEnabled = false),
                autoEqEnabled = true,
                autoEqFilters = filters,
                autoEqProfilePreampDb = hd650.preampDb,
                autoEqIsBaseTarget = true,
                autoEqRevision = 99L
            )
            val gain60 = measureDspGainDbAt(dsp, snap, 60.0, rate)
            val gain1k = measureDspGainDbAt(dsp, snap, 1000.0, rate)
            val expectedDelta = theoreticalFiltersGainDbAt(filters, 60.0, rate) - theoreticalFiltersGainDbAt(filters, 1000.0, rate)
            assertEquals("AutoEq response accuracy at $rate Hz", expectedDelta, gain60 - gain1k, 1.0)
        }
    }

    @Test
    @UnstableApi
    fun `no duplicate DSP on software path and audio session recreation preserves AutoEq and Media3 PCM continuity`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        clearPrefs(context)
        val engine = AdaptiveEqualizerEngine.getInstance(context)
        engine.reloadFromPreferences()
        engine.setMasterEnabled(true)

        val xm4 = engine.searchAutoEqProfiles("WH-1000XM4", "Sony").first()
        engine.selectAutoEqProfile(xm4.id)
        engine.setAutoEqTargetCurve(AutoEqTargetCurve.ORATORY1990_OPTIMUM_HIFI.id)

        // Software DSP path attaches session with softwareDspHandled = true (no duplicate hardware Equalizer)
        engine.attachToAudioSession(sessionId = 101, softwareDspHandled = true)
        assertTrue(engine.isUsingSoftwareDsp())
        assertEquals(101, engine.getCurrentAudioSessionId())
        assertTrue(engine.autoEqState.value.isActive)

        // Audio session recreation (e.g. new ExoPlayer session ID 202) preserves AutoEq state cleanly
        engine.attachToAudioSession(sessionId = 202, softwareDspHandled = true)
        assertEquals(202, engine.getCurrentAudioSessionId())
        assertEquals(xm4.id, engine.autoEqState.value.selectedProfileId)
        assertEquals(AutoEqTargetCurve.ORATORY1990_OPTIMUM_HIFI, engine.autoEqState.value.activeTarget)

        // Verify persistence across simulated app restart
        engine.reloadFromPreferences()
        assertTrue(engine.settings.value.autoEqEnabled)
        assertEquals(xm4.id, engine.settings.value.autoEqProfileId)
        assertEquals(AutoEqTargetCurve.ORATORY1990_OPTIMUM_HIFI.id, engine.settings.value.autoEqTargetId)
        assertTrue(engine.autoEqState.value.isActive)

        // Verify Media3 SonoraMedia3DspProcessor passes PCM audio cleanly with AutoEq active
        val dsp = SonoraDspProcessor()
        dsp.updateSnapshot(
            SonoraDspSnapshot(
                eqEnabled = true,
                eqGainsDb = FloatArray(10),
                spatialConfig = SpatialAudioConfig(isEnabled = false),
                autoEqEnabled = true,
                autoEqFilters = engine.autoEqState.value.resolvedFilters,
                autoEqProfilePreampDb = xm4.preampDb,
                autoEqIsBaseTarget = false,
                autoEqRevision = engine.autoEqState.value.revision
            )
        )
        val media3Processor = SonoraMedia3DspProcessor(
            dspProcessor = dsp,
            onVisualizerFrame = { _, _ -> },
            onAzimuthChanged = {}
        )
        val configured = media3Processor.configure(AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_16BIT))
        assertEquals(C.ENCODING_PCM_16BIT, configured.encoding)
        media3Processor.flush()

        val frames = 1024
        val inBuf = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val s = (sin(2.0 * PI * 1000.0 * i / 48000.0) * 12000.0).toInt().toShort()
            inBuf.putShort(s)
            inBuf.putShort(s)
        }
        inBuf.flip()
        media3Processor.queueInput(inBuf)
        val outBuf = media3Processor.output
        assertNotNull(outBuf)
        assertEquals(frames * 4, outBuf.remaining())

        var maxOut = 0
        while (outBuf.remaining() >= 2) {
            val v = abs(outBuf.short.toInt())
            if (v > maxOut) maxOut = v
        }
        assertTrue("Media3 PCM output with AutoEq active must contain non-zero audio (max=$maxOut)", maxOut > 500)
    }
}
