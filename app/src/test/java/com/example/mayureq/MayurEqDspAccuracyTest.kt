package com.example.mayureq

import com.example.mayureq.dsp.FilterCoefficientCalculator
import com.example.mayureq.dsp.MayurAudioEngine
import com.example.mayureq.model.CompressorConfig
import com.example.mayureq.model.GraphicBandCount
import com.example.mayureq.model.GraphicEqConfig
import com.example.mayureq.model.LimiterConfig
import com.example.mayureq.model.MayurEqConfig
import com.example.mayureq.model.MayurEqMode
import com.example.mayureq.model.MayurFilterType
import com.example.mayureq.model.ParametricBand
import com.example.mayureq.model.PreampConfig
import com.example.mayureq.model.StereoBalanceConfig
import com.example.mayureq.model.ToneControlConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-JVM mathematical accuracy, numerical stability, dynamics, real-time ramp,
 * and honest throughput benchmark tests for the independent MAYUR DSP engine.
 */
class MayurEqDspAccuracyTest {

    private val sampleRates = intArrayOf(22_050, 44_100, 48_000, 96_000, 192_000)

    @Test
    fun allFilterTypesRemainPoleStableAcrossSampleRatesAndExtremeQ() {
        val frequencies = floatArrayOf(20f, 60f, 250f, 1_000f, 4_000f, 12_000f, 19_500f, 25_000f)
        val qValues = floatArrayOf(0.1f, 0.5f, 0.7071f, 2.0f, 6.0f, 12.0f)
        val gains = floatArrayOf(-18f, -6f, 0f, 6f, 18f)

        var checked = 0
        for (fs in sampleRates) {
            for (type in MayurFilterType.entries) {
                for (f in frequencies) {
                    for (q in qValues) {
                        for (g in gains) {
                            val coeffs = FilterCoefficientCalculator.calculate(type, f, g, q, fs)
                            assertTrue(
                                "Unstable filter: type=$type fs=$fs f=$f q=$q g=$g coeffs=$coeffs",
                                coeffs.isStable()
                            )
                            checked++
                        }
                    }
                }
            }
        }
        assertTrue("Expected extensive stability sweep", checked > 5_000)
        println("[MAYUR-DSP] Stability sweep passed: $checked filter configurations across 22.05k-192k Hz")
    }

    @Test
    fun graphicEqAllStandardAndCustomBandCountsMatchTheoreticalResponse() {
        val fs = 48_000
        val testCounts = GraphicBandCount.entries.map { it.count } + listOf(12)

        for (count in testCounts) {
            val midIdx = count / 2
            val gains = List(count) { if (it == midIdx) 6.0f else 0f }
            val cfg = MayurEqConfig(
                enabled = true,
                mode = MayurEqMode.GRAPHIC,
                graphic = GraphicEqConfig(bandCount = count, minFreqHz = 31.5f, maxFreqHz = 16_000f, gainsDb = gains, autoHeadroom = false),
                preamp = PreampConfig(gainDb = 0f, autoHeadroomCompensation = false),
                limiter = LimiterConfig(enabled = false)
            )
            val freqs = cfg.graphic.bandFrequencies(fs)
            val targetHz = freqs[midIdx].toDouble()
            val theoreticalDb = FilterCoefficientCalculator.computeCompositeResponseDb(
                config = cfg,
                sampleRateHz = fs,
                frequenciesHz = doubleArrayOf(targetHz),
                includePreamp = false
            )[0].toDouble()

            val measuredDb = measureSteadyStateGainDb(cfg, fs, targetHz, amplitude = 0.25f)
            assertEquals(
                "Graphic EQ ($count bands) mismatch at ${targetHz}Hz: expected=$theoreticalDb measured=$measuredDb",
                theoreticalDb,
                measuredDb,
                0.25
            )
            assertEquals("Boost should match +6 dB within 0.2 dB", 6.0, measuredDb, 0.25)
        }
        println("[MAYUR-DSP] Graphic EQ RMS accuracy passed for band counts: $testCounts")
    }

    @Test
    fun parametricAllSevenFilterTypesMatchTheoreticalMagnitude() {
        val fs = 48_000
        val cases = listOf(
            Triple(ParametricBand(1, 1_000f, 8f, 1.5f, MayurFilterType.PEAKING), 1_000.0, 8.0),
            Triple(ParametricBand(2, 150f, 6f, 0.71f, MayurFilterType.LOW_SHELF), 40.0, 5.9),
            Triple(ParametricBand(3, 6_000f, -6f, 0.71f, MayurFilterType.HIGH_SHELF), 15_000.0, -5.9),
            Triple(ParametricBand(4, 1_000f, 0f, 0.7071f, MayurFilterType.LOW_PASS), 4_000.0, -24.0),
            Triple(ParametricBand(5, 1_000f, 0f, 0.7071f, MayurFilterType.HIGH_PASS), 250.0, -24.0),
            Triple(ParametricBand(6, 2_000f, 0f, 4.0f, MayurFilterType.NOTCH), 2_000.0, -25.0),
            Triple(ParametricBand(7, 1_500f, 0f, 2.0f, MayurFilterType.BAND_PASS), 1_500.0, 0.0)
        )

        for ((band, probeHz, approxExpectedDb) in cases) {
            val cfg = MayurEqConfig(
                enabled = true,
                mode = MayurEqMode.PARAMETRIC,
                parametricBands = listOf(band),
                preamp = PreampConfig(gainDb = 0f, autoHeadroomCompensation = false),
                limiter = LimiterConfig(enabled = false)
            )
            val theory = FilterCoefficientCalculator.computeCompositeResponseDb(
                config = cfg,
                sampleRateHz = fs,
                frequenciesHz = doubleArrayOf(probeHz)
            )[0].toDouble()
            val measured = measureSteadyStateGainDb(cfg, fs, probeHz, amplitude = 0.25f, totalFrames = 48_000)

            if (band.filterType == MayurFilterType.NOTCH) {
                assertTrue("Notch should deeply attenuate at center freq (measured=$measured dB)", measured < approxExpectedDb)
            } else {
                assertEquals(
                    "Filter ${band.filterType} mismatch vs theory at ${probeHz}Hz",
                    theory,
                    measured,
                    0.45
                )
            }
            println(
                String.format(
                    Locale.US,
                    "[MAYUR-DSP] Parametric %-10s @ %7.1f Hz | theory=%+6.2f dB | measured=%+6.2f dB",
                    band.filterType.name, probeHz, theory, measured
                )
            )
        }
    }

    @Test
    fun bassAndTrebleToneShelvesBoostAccurately() {
        val fs = 48_000
        val cfg = MayurEqConfig(
            enabled = true,
            mode = MayurEqMode.GRAPHIC,
            graphic = GraphicEqConfig(bandCount = 10, gainsDb = List(10) { 0f }, autoHeadroom = false),
            tone = ToneControlConfig(enabled = true, bassGainDb = 6f, bassFreqHz = 120f, trebleGainDb = -6f, trebleFreqHz = 8_000f),
            preamp = PreampConfig(gainDb = 0f, autoHeadroomCompensation = false),
            limiter = LimiterConfig(enabled = false)
        )
        val bassMeasured = measureSteadyStateGainDb(cfg, fs, 40.0, 0.2f)
        val midMeasured = measureSteadyStateGainDb(cfg, fs, 1_000.0, 0.2f)
        val trebleMeasured = measureSteadyStateGainDb(cfg, fs, 16_000.0, 0.2f)
        assertEquals("Bass shelf should boost +6 dB", 6.0, bassMeasured, 0.6)
        assertEquals("Midrange should stay flat", 0.0, midMeasured, 0.35)
        assertEquals("Treble shelf should cut -6 dB", -6.0, trebleMeasured, 0.6)
    }

    @Test
    fun preampAutoHeadroomPreventsOverloadOnBoost() {
        val cfgAuto = MayurEqConfig(
            enabled = true,
            mode = MayurEqMode.GRAPHIC,
            graphic = GraphicEqConfig(bandCount = 10, gainsDb = List(10) { if (it == 4) 10f else 0f }),
            preamp = PreampConfig(gainDb = 0f, autoHeadroomCompensation = true),
            limiter = LimiterConfig(enabled = false)
        )
        assertEquals(-10f, cfgAuto.recommendedAutoHeadroomDb(), 0.01f)
        assertEquals(-10f, cfgAuto.effectivePreampDb(), 0.01f)

        val freqs = cfgAuto.graphic.bandFrequencies(48_000)
        val measured = measureSteadyStateGainDb(cfgAuto, 48_000, freqs[4].toDouble(), amplitude = 0.8f)
        assertEquals("Auto-headroom +10 dB boost should net ~0 dB peak", 0.0, measured, 0.3)
    }

    @Test
    fun preampFullPlus24DbRangeAndAutoHeadroomCalculations() {
        assertEquals(-24f, com.example.mayureq.model.MayurEqBounds.MIN_PREAMP_DB, 0.001f)
        assertEquals(24f, com.example.mayureq.model.MayurEqBounds.MAX_PREAMP_DB, 0.001f)

        val fs = 48_000

        // 1. +24.0 dB manual preamp with Auto-Headroom OFF applies full +24 dB in DSP
        val cfgPlus24 = MayurEqConfig(
            enabled = true,
            mode = MayurEqMode.GRAPHIC,
            graphic = GraphicEqConfig(bandCount = 10, gainsDb = List(10) { 0f }),
            preamp = PreampConfig(gainDb = 24f, autoHeadroomCompensation = false),
            limiter = LimiterConfig(enabled = false)
        )
        assertEquals(0f, cfgPlus24.recommendedAutoHeadroomDb(), 0.001f)
        assertEquals(24f, cfgPlus24.effectivePreampDb(), 0.001f)
        val measuredPlus24 = measureSteadyStateGainDb(cfgPlus24, fs, 1_000.0, amplitude = 0.03f)
        assertEquals("Manual +24 dB preamp must apply full +24 dB DSP gain", 24.0, measuredPlus24, 0.25)

        // 2. -24.0 dB manual preamp applies full -24 dB attenuation
        val cfgMinus24 = cfgPlus24.copy(preamp = PreampConfig(gainDb = -24f, autoHeadroomCompensation = false))
        assertEquals(-24f, cfgMinus24.effectivePreampDb(), 0.001f)
        val measuredMinus24 = measureSteadyStateGainDb(cfgMinus24, fs, 1_000.0, amplitude = 0.5f)
        assertEquals("Manual -24 dB preamp must apply full -24 dB DSP attenuation", -24.0, measuredMinus24, 0.25)

        // 3. +24 dB manual preamp + 10 dB EQ boost with Auto-Headroom ON nets ~0 dB peak
        val cfgProtected = MayurEqConfig(
            enabled = true,
            mode = MayurEqMode.GRAPHIC,
            graphic = GraphicEqConfig(bandCount = 10, gainsDb = List(10) { if (it == 4) 10f else 0f }),
            preamp = PreampConfig(gainDb = 24f, autoHeadroomCompensation = true),
            limiter = LimiterConfig(enabled = false)
        )
        assertEquals(-34f, cfgProtected.recommendedAutoHeadroomDb(), 0.01f)
        assertEquals(-10f, cfgProtected.effectivePreampDb(), 0.01f)
        val freqs = cfgProtected.graphic.bandFrequencies(fs)
        val measuredProtected = measureSteadyStateGainDb(cfgProtected, fs, freqs[4].toDouble(), amplitude = 0.8f)
        assertEquals("Auto-headroom with +24 dB preamp and +10 dB EQ should net ~0 dB peak", 0.0, measuredProtected, 0.3)

        // 4. Max positive EQ + Tone + Preamp stays fully compensated (no 18 dB cap)
        val cfgWorstCase = MayurEqConfig(
            enabled = true,
            mode = MayurEqMode.GRAPHIC,
            graphic = GraphicEqConfig(bandCount = 10, gainsDb = List(10) { 18f }),
            tone = ToneControlConfig(enabled = true, bassGainDb = 15f, trebleGainDb = 15f),
            preamp = PreampConfig(gainDb = 24f, autoHeadroomCompensation = true)
        )
        assertEquals(-49.5f, cfgWorstCase.recommendedAutoHeadroomDb(), 0.01f)
        assertEquals(-25.5f, cfgWorstCase.effectivePreampDb(), 0.01f)

        // 5. No double attenuation when negative manual preamp already provides headroom
        val cfgAlreadySafe = MayurEqConfig(
            enabled = true,
            mode = MayurEqMode.GRAPHIC,
            graphic = GraphicEqConfig(bandCount = 10, gainsDb = List(10) { if (it == 4) 10f else 0f }),
            preamp = PreampConfig(gainDb = -12f, autoHeadroomCompensation = true)
        )
        assertEquals(0f, cfgAlreadySafe.recommendedAutoHeadroomDb(), 0.01f)
        assertEquals(-12f, cfgAlreadySafe.effectivePreampDb(), 0.01f)

        // 6. Partial excess only compensates the remaining positive peak
        val cfgPartialExcess = cfgAlreadySafe.copy(preamp = PreampConfig(gainDb = -4f, autoHeadroomCompensation = true))
        assertEquals(-6f, cfgPartialExcess.recommendedAutoHeadroomDb(), 0.01f)
        assertEquals(-10f, cfgPartialExcess.effectivePreampDb(), 0.01f)

        // 7. Real-time preamp sweep stays finite and smoothed
        val engine = MayurAudioEngine(cfgMinus24.copy(limiter = LimiterConfig(enabled = true)), fs)
        val stream = generateStereoSine(fs, 440.0, 0.2f, 2_048)
        val block = FloatArray(256 * 2)
        for (b in 0 until 8) {
            System.arraycopy(stream, b * 512, block, 0, 512)
            when (b) {
                2 -> engine.updateConfig { it.copy(preamp = it.preamp.copy(gainDb = 24f)) }
                5 -> engine.updateConfig { it.copy(preamp = it.preamp.copy(gainDb = 0f)) }
            }
            engine.pipeline.processStereoFloatInPlace(block, 256, fs)
            for (s in block) {
                assertTrue("Real-time preamp sweep produced non-finite sample", s.isFinite())
                assertTrue("Limiter must keep output bounded during +24 dB sweep", abs(s) <= 1.0f)
            }
        }
    }

    @Test
    fun compressorReducesDynamicPeaksAboveThreshold() {
        val fs = 48_000
        val cfg = MayurEqConfig(
            enabled = true,
            preamp = PreampConfig(gainDb = 0f, autoHeadroomCompensation = false),
            compressor = CompressorConfig(enabled = true, thresholdDb = -18f, ratio = 4f, attackMs = 2f, releaseMs = 80f, makeupGainDb = 0f, kneeDb = 2f),
            limiter = LimiterConfig(enabled = false)
        )
        val engine = MayurAudioEngine(cfg, fs)
        val buf = generateStereoSine(fs, 1_000.0, amplitude = 0.7f, frames = 24_000)
        val inRms = rmsDb(buf, 12_000, 24_000)
        engine.pipeline.processStereoFloatInPlace(buf, 24_000, fs)
        val outRms = rmsDb(buf, 12_000, 24_000)
        val reduction = inRms - outRms
        val snap = engine.performanceSnapshot()
        assertTrue("Compressor should reduce loud sine significantly (reduction=$reduction dB)", reduction > 6.0)
        assertTrue("Telemetry GR should report positive reduction (gr=${snap.compressorGainReductionDb})", snap.compressorGainReductionDb > 2.0f)
        println(String.format(Locale.US, "[MAYUR-DSP] Compressor: in=%.2f dB, out=%.2f dB, GR=%.2f dB", inRms, outRms, reduction))
    }

    @Test
    fun limiterHardGuardsCeilingAgainstExtremeHotSignal() {
        val fs = 48_000
        val cfg = MayurEqConfig(
            enabled = true,
            preamp = PreampConfig(gainDb = 12f, autoHeadroomCompensation = false),
            limiter = LimiterConfig(enabled = true, thresholdDb = -1.0f, attackMs = 0.1f, releaseMs = 40f)
        )
        val ceilingLinear = Math.pow(10.0, -1.0 / 20.0).toFloat()
        val engine = MayurAudioEngine(cfg, fs)
        val buf = generateStereoSine(fs, 440.0, amplitude = 0.9f, frames = 16_000)
        engine.pipeline.processStereoFloatInPlace(buf, 16_000, fs)

        var maxAbs = 0f
        for (i in 4_000 until buf.size) {
            val v = abs(buf[i])
            assertTrue("Non-finite sample emitted!", buf[i].isFinite())
            if (v > maxAbs) maxAbs = v
        }
        assertTrue("Peak limiter must enforce ceiling ~$ceilingLinear (maxAbs=$maxAbs)", maxAbs <= ceilingLinear + 0.025f)
        println(String.format(Locale.US, "[MAYUR-DSP] Limiter ceiling: target=%.4f, measured max=%.4f, clipsPrevented=%d", ceilingLinear, maxAbs, engine.performanceSnapshot().clippedSamplesPrevented))
    }

    @Test
    fun stereoBalanceAttenuatesOppositeChannelWithoutInversion() {
        val fs = 48_000
        val leftOnlyCfg = MayurEqConfig(
            enabled = true,
            preamp = PreampConfig(0f, false),
            balance = StereoBalanceConfig(balance = -0.8f),
            limiter = LimiterConfig(enabled = false)
        )
        val engine = MayurAudioEngine(leftOnlyCfg, fs)
        val buf = generateStereoSine(fs, 1_000.0, amplitude = 0.5f, frames = 8_000)
        engine.pipeline.processStereoFloatInPlace(buf, 8_000, fs)

        var lSumSq = 0.0
        var rSumSq = 0.0
        for (f in 4_000 until 8_000) {
            val l = buf[f * 2].toDouble()
            val r = buf[f * 2 + 1].toDouble()
            lSumSq += l * l
            rSumSq += r * r
        }
        val lRms = sqrt(lSumSq / 4_000.0)
        val rRms = sqrt(rSumSq / 4_000.0)
        assertTrue("Left channel must remain full level ($lRms)", lRms > 0.30)
        assertTrue("Right channel must be attenuated ~20% ($rRms)", rRms < lRms * 0.25)
    }

    @Test
    fun bypassMatchesInputIdenticallyAndSanitizesNonFiniteInputs() {
        val fs = 48_000
        val bypassed = MayurEqConfig(
            enabled = false,
            mode = MayurEqMode.GRAPHIC,
            graphic = GraphicEqConfig(bandCount = 10, gainsDb = List(10) { 12f }),
            preamp = PreampConfig(gainDb = -12f, autoHeadroomCompensation = true)
        )
        val engine = MayurAudioEngine(bypassed, fs)
        val buf = generateStereoSine(fs, 1_000.0, 0.4f, 2_048)
        val orig = buf.copyOf()
        engine.pipeline.processStereoFloatInPlace(buf, 2_048, fs)
        for (i in orig.indices) {
            assertEquals("Bypassed sample mismatch at $i", orig[i], buf[i], 1e-6f)
        }

        // Inject NaN and Inf; confirm sanitizer prevents propagation
        val dirty = floatArrayOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 100f, 0.2f, -0.2f)
        engine.updateConfig(bypassed.copy(enabled = true, limiter = LimiterConfig(enabled = true)))
        engine.pipeline.processStereoFloatInPlace(dirty, 3, fs)
        for (s in dirty) {
            assertTrue("Output must always be finite, got $s", s.isFinite())
            assertTrue("Output must be clamped to [-1, 1], got $s", abs(s) <= 1.0f)
        }
    }

    @Test
    fun impulseResponseDecaysAndMidStreamParameterUpdatesStayClickFree() {
        val fs = 48_000
        val cfg = MayurEqConfig(
            enabled = true,
            mode = MayurEqMode.GRAPHIC,
            graphic = GraphicEqConfig(bandCount = 10, gainsDb = listOf(8f, 6f, 2f, -2f, 0f, 3f, 5f, 4f, 2f, 1f)),
            preamp = PreampConfig(0f, autoHeadroomCompensation = true),
            limiter = LimiterConfig(enabled = true)
        )
        val engine = MayurAudioEngine(cfg, fs)

        // Impulse decay check
        val impulse = FloatArray(16_384 * 2)
        impulse[0] = 0.5f
        impulse[1] = 0.5f
        engine.pipeline.processStereoFloatInPlace(impulse, 16_384, fs)
        var tailPeak = 0f
        for (i in 12_000 * 2 until impulse.size) {
            assertTrue(impulse[i].isFinite())
            tailPeak = maxOf(tailPeak, abs(impulse[i]))
        }
        assertTrue("Impulse tail should decay cleanly (tailPeak=$tailPeak)", tailPeak < 1e-3f)

        // Mid-stream update continuity check
        val stream = generateStereoSine(fs, 440.0, 0.4f, 4_096)
        val block = FloatArray(256 * 2)
        var maxSampleDelta = 0f
        var prevSample = 0f
        for (b in 0 until 16) {
            System.arraycopy(stream, b * 512, block, 0, 512)
            if (b == 5) {
                engine.updateConfig { it.copy(graphic = it.graphic.copy(gainsDb = List(10) { -8f })) }
            }
            if (b == 10) {
                engine.updateConfig { it.copy(mode = MayurEqMode.PARAMETRIC, activePresetName = "SwitchTest") }
            }
            engine.pipeline.processStereoFloatInPlace(block, 256, fs)
            for (f in 0 until 256) {
                val cur = block[f * 2]
                assertTrue(cur.isFinite())
                if (b > 0 || f > 0) {
                    maxSampleDelta = maxOf(maxSampleDelta, abs(cur - prevSample))
                }
                prevSample = cur
            }
        }
        assertTrue("Mid-stream parameter swap should stay smooth (maxDelta=$maxSampleDelta)", maxSampleDelta < 0.35f)
        println(String.format(Locale.US, "[MAYUR-DSP] Impulse tailPeak=%.6f | mid-stream maxDelta=%.4f", tailPeak, maxSampleDelta))
    }

    @Test
    fun benchmarkFiveSecondsOf48kStereoFloat32HeavyChain() {
        val fs = 48_000
        val blockFrames = 512
        val totalSeconds = 5
        val totalBlocks = (fs * totalSeconds) / blockFrames // ~468 blocks
        val blockDurationUs = (blockFrames.toDouble() / fs.toDouble()) * 1_000_000.0 // 10,666.7 us

        val heavyConfig = MayurEqConfig(
            enabled = true,
            mode = MayurEqMode.GRAPHIC,
            graphic = GraphicEqConfig(
                bandCount = 31,
                minFreqHz = 20f,
                maxFreqHz = 20_000f,
                gainsDb = List(31) { ((it % 7) - 3) * 1.5f }
            ),
            tone = ToneControlConfig(enabled = true, bassGainDb = 4f, trebleGainDb = 3f),
            preamp = PreampConfig(gainDb = 0f, autoHeadroomCompensation = true),
            compressor = CompressorConfig(enabled = true, thresholdDb = -16f, ratio = 3.5f),
            limiter = LimiterConfig(enabled = true, thresholdDb = -0.3f),
            balance = StereoBalanceConfig(balance = 0.05f)
        )
        val engine = MayurAudioEngine(heavyConfig, fs)
        val block = generateStereoSine(fs, 1_000.0, 0.45f, blockFrames)
        val template = block.copyOf()

        // Warmup JIT
        repeat(40) {
            System.arraycopy(template, 0, block, 0, block.size)
            engine.pipeline.processStereoFloatInPlace(block, blockFrames, fs)
        }

        val rt = Runtime.getRuntime()
        val memBefore = rt.totalMemory() - rt.freeMemory()
        var totalNs = 0L
        var maxNs = 0L
        for (i in 0 until totalBlocks) {
            System.arraycopy(template, 0, block, 0, block.size)
            val t0 = System.nanoTime()
            engine.pipeline.processStereoFloatInPlace(block, blockFrames, fs)
            val dt = System.nanoTime() - t0
            totalNs += dt
            if (dt > maxNs) maxNs = dt
        }
        val memAfter = rt.totalMemory() - rt.freeMemory()

        val avgUs = (totalNs.toDouble() / totalBlocks) / 1_000.0
        val maxUs = maxNs.toDouble() / 1_000.0
        val cpuPctOfRealTime = (avgUs / blockDurationUs) * 100.0
        val memDeltaKb = (memAfter - memBefore) / 1024.0

        assertFalse("Processing must never hit NaN", block[0].isNaN())
        assertTrue("31-band + Tone + Comp + Limiter must comfortably beat real-time budget (avgUs=$avgUs, budget=$blockDurationUs)", avgUs < blockDurationUs)

        println(
            String.format(
                Locale.US,
                "[MAYUR-BENCHMARK-JVM] 5s @ 48kHz stereo Float32 (31-band GEQ + Tone + Comp + Balance + Limiter, block=%d frames / %.1f ms): avg=%.1f us/block, max=%.1f us/block, realtime_budget_used=%.2f%%, heap_delta=%.1f KB",
                blockFrames, blockDurationUs / 1000.0, avgUs, maxUs, cpuPctOfRealTime, memDeltaKb
            )
        )
    }

    private fun measureSteadyStateGainDb(
        config: MayurEqConfig,
        sampleRateHz: Int,
        freqHz: Double,
        amplitude: Float,
        totalFrames: Int = 24_000
    ): Double {
        val engine = MayurAudioEngine(config, sampleRateHz)
        val buf = generateStereoSine(sampleRateHz, freqHz, amplitude, totalFrames)
        val inDb = rmsDb(buf, totalFrames / 2, totalFrames)
        engine.pipeline.processStereoFloatInPlace(buf, totalFrames, sampleRateHz)
        val outDb = rmsDb(buf, totalFrames / 2, totalFrames)
        return outDb - inDb
    }

    private fun generateStereoSine(fs: Int, freqHz: Double, amplitude: Float, frames: Int): FloatArray {
        val out = FloatArray(frames * 2)
        val omega = 2.0 * PI * freqHz / fs.toDouble()
        for (i in 0 until frames) {
            val s = (sin(omega * i) * amplitude).toFloat()
            out[i * 2] = s
            out[i * 2 + 1] = s
        }
        return out
    }

    private fun rmsDb(interleavedStereo: FloatArray, startFrame: Int, endFrame: Int): Double {
        var sumSq = 0.0
        var count = 0
        for (f in startFrame until endFrame) {
            val v = interleavedStereo[f * 2].toDouble()
            sumSq += v * v
            count++
        }
        val rms = sqrt((sumSq / count.coerceAtLeast(1)).coerceAtLeast(1e-18))
        return 20.0 * (ln(rms) / ln(10.0))
    }
}
