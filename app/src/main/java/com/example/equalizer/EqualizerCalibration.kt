package com.example.equalizer

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Shared acoustic calibration math for MAYUR's 10-band ISO octave graphic equalizer
 * (`31 Hz – 16 kHz`, 1-octave spacing, `-15 dB` to `+15 dB` range), dedicated Bass/Treble
 * shelving controls, and AutoEq parametric calibration headroom.
 */
object EqualizerCalibration {

    const val BAND_COUNT = 10
    const val LEGACY_BAND_COUNT = 15
    const val MIN_GAIN_DB = -15f
    const val MAX_GAIN_DB = 15f
    const val MIN_PREAMP_DB = -12f
    const val MAX_PREAMP_DB = 12f
    const val MIN_TONE_DB = -12f
    const val MAX_TONE_DB = 12f

    // Dedicated Tone Shelving filter centers (Audio EQ Cookbook 2nd-order shelves)
    const val BASS_SHELF_FREQ_HZ = 105.0
    const val TREBLE_SHELF_FREQ_HZ = 8000.0
    const val TONE_SHELF_Q = 0.707

    // Per-band Q multipliers tailored to the 10 ISO octave frequencies:
    //   31, 62 Hz: smooth sub-bass & punch (0.90..0.98)
    //   125, 250 Hz: clean warmth vs mud separation (1.06..1.08)
    //   500 Hz, 1 kHz, 2 kHz: natural vocal presence (1.02..1.04)
    //   4 kHz: sibilance-safe detail (1.06)
    //   8 kHz, 16 kHz: open air & sparkle (0.96..0.88)
    private val BAND_Q_MULTIPLIERS = floatArrayOf(
        0.90f, 0.98f, 1.06f, 1.08f, 1.03f,
        1.02f, 1.04f, 1.06f, 0.96f, 0.88f
    )

    // Pre-computed 19 evaluation points: the 10 ISO octave frequencies + 9 geometric midpoints
    val EVALUATION_FREQUENCIES: FloatArray = run {
        val freqs = DynamicSoundMapper.ISO_10_FREQUENCIES
        FloatArray(BAND_COUNT * 2 - 1) { idx ->
            val band = idx / 2
            if (idx % 2 == 0) {
                freqs[band].toFloat()
            } else {
                sqrt(freqs[band].toDouble() * freqs[band + 1].toDouble()).toFloat()
            }
        }
    }

    /**
     * Lossless log-frequency resampling from MAYUR's legacy 15-band ISO layout
     * (`[25, 40, 63, 100, 160, 250, 400, 630, 1k, 1.6k, 2.5k, 4k, 6.3k, 10k, 16k]`)
     * to the 10-band octave layout (`[31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k]`).
     */
    fun resampleLegacy15To10(legacy15: FloatArray): FloatArray {
        val oldFreqs = DynamicSoundMapper.LEGACY_ISO_15_FREQUENCIES
        val newFreqs = DynamicSoundMapper.ISO_10_FREQUENCIES
        val out = FloatArray(BAND_COUNT)
        for (i in 0 until BAND_COUNT) {
            val targetF = newFreqs[i].toDouble()
            val targetLog = ln(targetF)
            var lowerIdx = 0
            while (lowerIdx < oldFreqs.lastIndex && oldFreqs[lowerIdx + 1].toDouble() <= targetF) {
                lowerIdx++
            }
            val upperIdx = (lowerIdx + 1).coerceAtMost(oldFreqs.lastIndex)
            val gLow = legacy15.getOrElse(lowerIdx) { 0f }.let {
                if (it.isFinite()) it.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB) else 0f
            }
            val gHigh = legacy15.getOrElse(upperIdx) { gLow }.let {
                if (it.isFinite()) it.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB) else gLow
            }
            val interp = if (lowerIdx == upperIdx) {
                gLow
            } else {
                val logLow = ln(oldFreqs[lowerIdx].toDouble())
                val logHigh = ln(oldFreqs[upperIdx].toDouble())
                val t = ((targetLog - logLow) / (logHigh - logLow).coerceAtLeast(1e-6)).toFloat().coerceIn(0f, 1f)
                gLow + t * (gHigh - gLow)
            }
            out[i] = (Math.round(interp.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB) * 10f) / 10f)
        }
        return out
    }

    /**
     * Normalizes any band array (10-band, legacy 15-band, or partial) safely into a finite 10-band array.
     */
    fun normalizeTo10Bands(gains: FloatArray): FloatArray {
        if (gains.size == LEGACY_BAND_COUNT) {
            return resampleLegacy15To10(gains)
        }
        return FloatArray(BAND_COUNT) { i ->
            val v = gains.getOrElse(i) { 0f }
            if (v.isFinite()) v.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB) else 0f
        }
    }

    /**
     * Softly prevents excessive cumulative double-boost distortion when the user pushes BOTH
     * the 10-band EQ low/high sliders AND the dedicated Bass/Treble shelving knobs strongly positive.
     * Cutting or moderate boosting passes through unmodified (1:1).
     */
    fun computeEffectiveToneShelvesDb(
        requestedBassDb: Float,
        requestedTrebleDb: Float,
        eq10GainsDb: FloatArray
    ): Pair<Float, Float> {
        val safeBass = if (requestedBassDb.isFinite()) requestedBassDb.coerceIn(MIN_TONE_DB, MAX_TONE_DB) else 0f
        val safeTreble = if (requestedTrebleDb.isFinite()) requestedTrebleDb.coerceIn(MIN_TONE_DB, MAX_TONE_DB) else 0f

        val effectiveBass = if (safeBass > 0.1f) {
            val lowAvg = ((eq10GainsDb.getOrElse(0) { 0f } + eq10GainsDb.getOrElse(1) { 0f } + eq10GainsDb.getOrElse(2) { 0f }) / 3f)
                .coerceAtLeast(0f)
            val overlapScale = (1f - ((lowAvg - 3f).coerceAtLeast(0f) * 0.08f)).coerceIn(0.34f, 1f)
            safeBass * overlapScale
        } else {
            safeBass
        }

        val effectiveTreble = if (safeTreble > 0.1f) {
            val highAvg = ((eq10GainsDb.getOrElse(8) { 0f } + eq10GainsDb.getOrElse(9) { 0f }) / 2f)
                .coerceAtLeast(0f)
            val overlapScale = (1f - ((highAvg - 3f).coerceAtLeast(0f) * 0.08f)).coerceIn(0.34f, 1f)
            safeTreble * overlapScale
        } else {
            safeTreble
        }

        return effectiveBass to effectiveTreble
    }

    fun bandQ(bandIndex: Int, baseQ: Float): Float {
        val safeBase = if (baseQ.isFinite()) baseQ.coerceIn(0.6f, 4.5f) else MacroProfile.BROAD.qFactor
        val mult = BAND_Q_MULTIPLIERS.getOrElse(bandIndex) { 1.0f }
        return (safeBase * mult).coerceIn(0.65f, 4.2f)
    }

    /**
     * Computes calibrated per-band biquad gains in [outCalibrated] (size >= 10) and per-band Qs in
     * [outBandQ] (size >= 10) so the cascaded 10-band octave response accurately tracks [targetGainsDb]
     * without cumulative adjacent-band gain bloat or artificial opposing-sign dips.
     */
    fun calibrateBands(
        targetGainsDb: FloatArray,
        baseQ: Float,
        sampleRate: Int,
        outCalibrated: FloatArray,
        outBandQ: FloatArray,
        coeffScratch: DoubleArray = DoubleArray(5),
        couplingScratch: FloatArray = FloatArray(BAND_COUNT * 7)
    ) {
        val freqs = DynamicSoundMapper.ISO_10_FREQUENCIES
        val sr = sampleRate.coerceIn(8000, 192000).toDouble()

        var anyActive = false
        for (i in 0 until BAND_COUNT) {
            val raw = targetGainsDb.getOrElse(i) { 0f }
            val safe = if (raw.isFinite()) raw.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB) else 0f
            outBandQ[i] = bandQ(i, baseQ)
            if (abs(safe) >= 0.02f && freqs[i].toDouble() < sr * 0.465) {
                outCalibrated[i] = safe
                anyActive = true
            } else {
                outCalibrated[i] = 0f
            }
        }

        if (!anyActive) return

        val refGainDb = 6.0
        for (j in 0 until BAND_COUNT) {
            val fj = freqs[j].toDouble()
            val qj = outBandQ[j].toDouble()
            val activeProto = BiquadFilter.computePeakingCoefficients(
                centerFrequencyHz = fj,
                gainDb = refGainDb,
                qFactor = qj,
                sampleRateHz = sr,
                outCoeffs = coeffScratch,
                offset = 0
            )
            val baseSlot = j * 7
            for (delta in -3..3) {
                val k = j + delta
                val weight = if (!activeProto || k !in 0 until BAND_COUNT) {
                    0f
                } else if (delta == 0) {
                    1f
                } else {
                    val magAtK = BiquadFilter.evaluateMagnitudeDb(
                        b0 = coeffScratch[0],
                        b1 = coeffScratch[1],
                        b2 = coeffScratch[2],
                        a1 = coeffScratch[3],
                        a2 = coeffScratch[4],
                        freqHz = freqs[k].toDouble(),
                        sampleRateHz = sr
                    )
                    (magAtK / refGainDb.toFloat()).coerceIn(0f, 0.85f)
                }
                couplingScratch[baseSlot + (delta + 3)] = weight
            }
        }

        repeat(6) {
            for (k in 0 until BAND_COUNT) {
                val target = targetGainsDb.getOrElse(k) { 0f }.let {
                    if (it.isFinite()) it.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB) else 0f
                }
                if (abs(target) < 0.02f || freqs[k].toDouble() >= sr * 0.465) {
                    outCalibrated[k] = 0f
                    continue
                }

                var bleed = 0f
                val minJ = (k - 3).coerceAtLeast(0)
                val maxJ = (k + 3).coerceAtMost(BAND_COUNT - 1)
                for (j in minJ..maxJ) {
                    if (j == k) continue
                    val delta = k - j
                    val weight = couplingScratch[j * 7 + (delta + 3)]
                    bleed += weight * outCalibrated[j]
                }

                val needed = target - bleed
                val clampedNeeded = if (target > 0f) {
                    needed.coerceIn(0f, (target * 1.15f).coerceAtMost(MAX_GAIN_DB))
                } else {
                    needed.coerceIn((target * 1.15f).coerceAtLeast(MIN_GAIN_DB), 0f)
                }
                outCalibrated[k] = outCalibrated[k] + 0.65f * (clampedNeeded - outCalibrated[k])
            }
        }
    }

    /**
     * Evaluates the true cascaded dB response across the 10 ISO octave frequencies, their midpoints,
     * and optional Bass/Treble shelves, returning automatic headroom attenuation (`<= 0f` dB).
     */
    fun computeAutoPreampDb(
        calibratedGainsDb: FloatArray,
        bandQs: FloatArray,
        sampleRate: Int,
        bassShelfDb: Float = 0f,
        trebleShelfDb: Float = 0f,
        coeffScratch: DoubleArray = DoubleArray(BAND_COUNT * 5),
        activeScratch: BooleanArray = BooleanArray(BAND_COUNT)
    ): Float {
        val freqs = DynamicSoundMapper.ISO_10_FREQUENCIES
        val sr = sampleRate.coerceIn(8000, 192000).toDouble()

        var anyActive = false
        for (b in 0 until BAND_COUNT) {
            val g = calibratedGainsDb.getOrElse(b) { 0f }
            val q = bandQs.getOrElse(b) { MacroProfile.BROAD.qFactor }
            val isAct = BiquadFilter.computePeakingCoefficients(
                centerFrequencyHz = freqs[b].toDouble(),
                gainDb = g.toDouble(),
                qFactor = q.toDouble(),
                sampleRateHz = sr,
                outCoeffs = coeffScratch,
                offset = b * 5
            )
            activeScratch[b] = isAct
            if (isAct) anyActive = true
        }

        val bassCoeff = DoubleArray(5)
        val trebleCoeff = DoubleArray(5)
        val bassActive = abs(bassShelfDb) >= 0.05f && BiquadFilter.computeLowShelfCoefficients(
            centerFrequencyHz = BASS_SHELF_FREQ_HZ,
            gainDb = bassShelfDb.toDouble(),
            qFactor = TONE_SHELF_Q,
            sampleRateHz = sr,
            outCoeffs = bassCoeff,
            offset = 0
        )
        val trebleActive = abs(trebleShelfDb) >= 0.05f && BiquadFilter.computeHighShelfCoefficients(
            centerFrequencyHz = TREBLE_SHELF_FREQ_HZ,
            gainDb = trebleShelfDb.toDouble(),
            qFactor = TONE_SHELF_Q,
            sampleRateHz = sr,
            outCoeffs = trebleCoeff,
            offset = 0
        )

        if (!anyActive && !bassActive && !trebleActive) return 0f

        var peakPositiveDb = 0f
        var isoSumDb = 0f
        var isoCount = 0

        for (p in EVALUATION_FREQUENCIES.indices) {
            val f = EVALUATION_FREQUENCIES[p].toDouble()
            if (f >= sr * 0.48) continue
            var totalDb = 0f
            for (b in 0 until BAND_COUNT) {
                if (!activeScratch[b]) continue
                val off = b * 5
                totalDb += BiquadFilter.evaluateMagnitudeDb(
                    b0 = coeffScratch[off],
                    b1 = coeffScratch[off + 1],
                    b2 = coeffScratch[off + 2],
                    a1 = coeffScratch[off + 3],
                    a2 = coeffScratch[off + 4],
                    freqHz = f,
                    sampleRateHz = sr
                )
            }
            if (bassActive) {
                totalDb += BiquadFilter.evaluateMagnitudeDb(
                    bassCoeff[0], bassCoeff[1], bassCoeff[2], bassCoeff[3], bassCoeff[4], f, sr
                )
            }
            if (trebleActive) {
                totalDb += BiquadFilter.evaluateMagnitudeDb(
                    trebleCoeff[0], trebleCoeff[1], trebleCoeff[2], trebleCoeff[3], trebleCoeff[4], f, sr
                )
            }
            if (totalDb > peakPositiveDb) peakPositiveDb = totalDb
            if (p % 2 == 0) {
                isoSumDb += totalDb
                isoCount++
            }
        }

        if (peakPositiveDb <= 0.05f) return 0f

        val meanPositiveDb = if (isoCount > 0) (isoSumDb / isoCount).coerceAtLeast(0f) else 0f
        val attenuationDb = max(meanPositiveDb, peakPositiveDb * 0.76f).coerceIn(0f, 18f)
        return -attenuationDb
    }

    val COMBINED_EVALUATION_FREQUENCIES: FloatArray = run {
        val count = 64
        val minLog = kotlin.math.log10(20.0)
        val maxLog = kotlin.math.log10(20000.0)
        FloatArray(count) { i ->
            val frac = i.toDouble() / (count - 1)
            10.0.pow(minLog + frac * (maxLog - minLog)).toFloat()
        }
    }

    fun computeAutoEqPreampDb(
        autoEqFilters: List<com.example.equalizer.autoeq.AutoEqFilter>,
        sampleRate: Int,
        profileRecommendedPreampDb: Float = 0f,
        isBaseTargetUnmodified: Boolean = false,
        autoEqCoeffScratch: DoubleArray = DoubleArray(com.example.equalizer.autoeq.AutoEqFilter.MAX_ACTIVE_FILTERS * 5),
        autoEqActiveScratch: BooleanArray = BooleanArray(com.example.equalizer.autoeq.AutoEqFilter.MAX_ACTIVE_FILTERS)
    ): Float {
        if (autoEqFilters.isEmpty()) return 0f
        val sr = sampleRate.coerceIn(8000, 192000).toDouble()
        val count = minOf(autoEqFilters.size, com.example.equalizer.autoeq.AutoEqFilter.MAX_ACTIVE_FILTERS)

        var anyActive = false
        for (i in 0 until count) {
            val act = BiquadFilter.computeAutoEqFilterCoefficients(
                filter = autoEqFilters[i],
                sampleRateHz = sr,
                outCoeffs = autoEqCoeffScratch,
                offset = i * 5
            )
            autoEqActiveScratch[i] = act
            if (act) anyActive = true
        }
        if (!anyActive) return 0f

        var peakPositiveDb = 0f
        for (p in COMBINED_EVALUATION_FREQUENCIES.indices) {
            val f = COMBINED_EVALUATION_FREQUENCIES[p].toDouble()
            if (f >= sr * 0.485) continue
            var db = 0f
            for (i in 0 until count) {
                if (!autoEqActiveScratch[i]) continue
                val off = i * 5
                db += BiquadFilter.evaluateMagnitudeDb(
                    autoEqCoeffScratch[off], autoEqCoeffScratch[off + 1], autoEqCoeffScratch[off + 2],
                    autoEqCoeffScratch[off + 3], autoEqCoeffScratch[off + 4], f, sr
                )
            }
            if (db > peakPositiveDb) peakPositiveDb = db
        }
        for (k in 0 until count) {
            if (!autoEqActiveScratch[k]) continue
            val f = autoEqFilters[k].fcHz.toDouble()
            if (f <= 1.0 || f >= sr * 0.485) continue
            var db = 0f
            for (i in 0 until count) {
                if (!autoEqActiveScratch[i]) continue
                val off = i * 5
                db += BiquadFilter.evaluateMagnitudeDb(
                    autoEqCoeffScratch[off], autoEqCoeffScratch[off + 1], autoEqCoeffScratch[off + 2],
                    autoEqCoeffScratch[off + 3], autoEqCoeffScratch[off + 4], f, sr
                )
            }
            if (db > peakPositiveDb) peakPositiveDb = db
        }

        val computedPreamp = if (peakPositiveDb > 0.05f) -(peakPositiveDb + 0.2f) else 0f
        val safeProfilePreamp = if (profileRecommendedPreampDb.isFinite()) {
            profileRecommendedPreampDb.coerceIn(-24f, 0f)
        } else {
            0f
        }
        val chosen = if (isBaseTargetUnmodified && safeProfilePreamp < 0f) {
            minOf(safeProfilePreamp, computedPreamp)
        } else {
            computedPreamp
        }
        return chosen.coerceIn(-24f, 0f)
    }

    /**
     * Evaluates the true cascaded magnitude response `H_AutoEq(f) + H_10Band(f) + H_BassShelf(f) + H_TrebleShelf(f)`
     * across 20 Hz – 20 kHz so headroom is calculated ONCE for the complete tonal chain without double attenuation.
     */
    fun computeCombinedAutoHeadroomDb(
        calibratedGainsDb: FloatArray,
        bandQs: FloatArray,
        eqEnabled: Boolean,
        autoEqFilters: List<com.example.equalizer.autoeq.AutoEqFilter>,
        autoEqEnabled: Boolean,
        profileRecommendedPreampDb: Float,
        isBaseTargetUnmodified: Boolean,
        sampleRate: Int,
        bassShelfDb: Float = 0f,
        trebleShelfDb: Float = 0f,
        eqCoeffScratch: DoubleArray = DoubleArray(BAND_COUNT * 5),
        eqActiveScratch: BooleanArray = BooleanArray(BAND_COUNT),
        autoEqCoeffScratch: DoubleArray = DoubleArray(com.example.equalizer.autoeq.AutoEqFilter.MAX_ACTIVE_FILTERS * 5),
        autoEqActiveScratch: BooleanArray = BooleanArray(com.example.equalizer.autoeq.AutoEqFilter.MAX_ACTIVE_FILTERS)
    ): Float {
        if (!autoEqEnabled || autoEqFilters.isEmpty()) {
            return if (eqEnabled) {
                computeAutoPreampDb(
                    calibratedGainsDb = calibratedGainsDb,
                    bandQs = bandQs,
                    sampleRate = sampleRate,
                    bassShelfDb = bassShelfDb,
                    trebleShelfDb = trebleShelfDb,
                    coeffScratch = eqCoeffScratch,
                    activeScratch = eqActiveScratch
                )
            } else {
                0f
            }
        }

        val sr = sampleRate.coerceIn(8000, 192000).toDouble()
        val autoCount = minOf(autoEqFilters.size, com.example.equalizer.autoeq.AutoEqFilter.MAX_ACTIVE_FILTERS)
        var anyAutoActive = false
        for (i in 0 until autoCount) {
            val act = BiquadFilter.computeAutoEqFilterCoefficients(
                filter = autoEqFilters[i],
                sampleRateHz = sr,
                outCoeffs = autoEqCoeffScratch,
                offset = i * 5
            )
            autoEqActiveScratch[i] = act
            if (act) anyAutoActive = true
        }

        val freqs = DynamicSoundMapper.ISO_10_FREQUENCIES
        var anyEqActive = false
        if (eqEnabled) {
            for (b in 0 until BAND_COUNT) {
                val g = calibratedGainsDb.getOrElse(b) { 0f }
                val q = bandQs.getOrElse(b) { MacroProfile.BROAD.qFactor }
                val act = BiquadFilter.computePeakingCoefficients(
                    centerFrequencyHz = freqs[b].toDouble(),
                    gainDb = g.toDouble(),
                    qFactor = q.toDouble(),
                    sampleRateHz = sr,
                    outCoeffs = eqCoeffScratch,
                    offset = b * 5
                )
                eqActiveScratch[b] = act
                if (act) anyEqActive = true
            }
        } else {
            eqActiveScratch.fill(false)
        }

        val bassCoeff = DoubleArray(5)
        val trebleCoeff = DoubleArray(5)
        val bassActive = eqEnabled && abs(bassShelfDb) >= 0.05f && BiquadFilter.computeLowShelfCoefficients(
            BASS_SHELF_FREQ_HZ, bassShelfDb.toDouble(), TONE_SHELF_Q, sr, bassCoeff, 0
        )
        val trebleActive = eqEnabled && abs(trebleShelfDb) >= 0.05f && BiquadFilter.computeHighShelfCoefficients(
            TREBLE_SHELF_FREQ_HZ, trebleShelfDb.toDouble(), TONE_SHELF_Q, sr, trebleCoeff, 0
        )

        if (!anyAutoActive && !anyEqActive && !bassActive && !trebleActive) return 0f
        if (!anyAutoActive) {
            return computeAutoPreampDb(
                calibratedGainsDb = calibratedGainsDb,
                bandQs = bandQs,
                sampleRate = sampleRate,
                bassShelfDb = bassShelfDb,
                trebleShelfDb = trebleShelfDb,
                coeffScratch = eqCoeffScratch,
                activeScratch = eqActiveScratch
            )
        }

        fun evalCombinedAt(f: Double): Float {
            var totalDb = 0f
            for (i in 0 until autoCount) {
                if (!autoEqActiveScratch[i]) continue
                val off = i * 5
                totalDb += BiquadFilter.evaluateMagnitudeDb(
                    autoEqCoeffScratch[off], autoEqCoeffScratch[off + 1], autoEqCoeffScratch[off + 2],
                    autoEqCoeffScratch[off + 3], autoEqCoeffScratch[off + 4], f, sr
                )
            }
            if (anyEqActive) {
                for (b in 0 until BAND_COUNT) {
                    if (!eqActiveScratch[b]) continue
                    val off = b * 5
                    totalDb += BiquadFilter.evaluateMagnitudeDb(
                        eqCoeffScratch[off], eqCoeffScratch[off + 1], eqCoeffScratch[off + 2],
                        eqCoeffScratch[off + 3], eqCoeffScratch[off + 4], f, sr
                    )
                }
            }
            if (bassActive) {
                totalDb += BiquadFilter.evaluateMagnitudeDb(
                    bassCoeff[0], bassCoeff[1], bassCoeff[2], bassCoeff[3], bassCoeff[4], f, sr
                )
            }
            if (trebleActive) {
                totalDb += BiquadFilter.evaluateMagnitudeDb(
                    trebleCoeff[0], trebleCoeff[1], trebleCoeff[2], trebleCoeff[3], trebleCoeff[4], f, sr
                )
            }
            return totalDb
        }

        var combinedPeakPositiveDb = 0f
        for (p in COMBINED_EVALUATION_FREQUENCIES.indices) {
            val f = COMBINED_EVALUATION_FREQUENCIES[p].toDouble()
            if (f >= sr * 0.485) continue
            val db = evalCombinedAt(f)
            if (db > combinedPeakPositiveDb) combinedPeakPositiveDb = db
        }
        for (k in 0 until autoCount) {
            if (!autoEqActiveScratch[k]) continue
            val f = autoEqFilters[k].fcHz.toDouble()
            if (f > 1.0 && f < sr * 0.485) {
                val db = evalCombinedAt(f)
                if (db > combinedPeakPositiveDb) combinedPeakPositiveDb = db
            }
        }
        if (anyEqActive) {
            for (b in 0 until BAND_COUNT) {
                if (!eqActiveScratch[b]) continue
                val f = freqs[b].toDouble()
                if (f > 1.0 && f < sr * 0.485) {
                    val db = evalCombinedAt(f)
                    if (db > combinedPeakPositiveDb) combinedPeakPositiveDb = db
                }
            }
        }

        val combinedNeededPreamp = if (combinedPeakPositiveDb > 0.05f) {
            -(combinedPeakPositiveDb + 0.2f)
        } else {
            0f
        }
        val safeProfilePreamp = if (profileRecommendedPreampDb.isFinite()) {
            profileRecommendedPreampDb.coerceIn(-24f, 0f)
        } else {
            0f
        }
        val finalHeadroom = if (!anyEqActive && !bassActive && !trebleActive && isBaseTargetUnmodified && safeProfilePreamp < 0f) {
            minOf(safeProfilePreamp, combinedNeededPreamp)
        } else {
            combinedNeededPreamp
        }
        return finalHeadroom.coerceIn(-24f, 0f)
    }

    fun computeEffectivePreampDb(userPreampDb: Float, autoHeadroomDb: Float): Float {
        val safeUser = if (userPreampDb.isFinite()) userPreampDb.coerceIn(MIN_PREAMP_DB, MAX_PREAMP_DB) else 0f
        val safeAuto = if (autoHeadroomDb.isFinite()) autoHeadroomDb.coerceIn(-24f, 0f) else 0f
        return (safeUser + safeAuto).coerceIn(-30f, MAX_PREAMP_DB)
    }
}
