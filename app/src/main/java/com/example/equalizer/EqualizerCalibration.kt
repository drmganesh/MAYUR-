package com.example.equalizer

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Shared acoustic calibration math for MAYUR's 15-band ISO graphic equalizer
 * (`25 Hz – 16 kHz`, 2/3-octave spacing, `-15 dB` to `+15 dB` range).
 *
 * Solves three classic cascaded graphic-EQ flaws without altering the 15-band layout:
 * 1. Per-band Q calibration: smooth sub-bass & air shelves, tight low-mid mud & sibilance control.
 * 2. Sign-preserving active-band interaction compensation: prevents adjacent 2/3-octave bands
 *    from piling up into excessive humps when multiple neighboring bands are boosted/cut,
 *    while preserving 100% pure single-band response when only one band is moved.
 * 3. Automatic headroom preamp calculation: reserves clean digital headroom whenever the
 *    cascaded EQ curve has positive peak gain, preventing clipping and unwanted volume jumps
 *    while remaining strictly 0.0 dB in flat or purely subtractive settings.
 */
object EqualizerCalibration {

    const val BAND_COUNT = 15
    const val MIN_GAIN_DB = -15f
    const val MAX_GAIN_DB = 15f
    const val MIN_PREAMP_DB = -12f
    const val MAX_PREAMP_DB = 12f

    // Subtle per-band Q multipliers tailored to the 15 ISO frequencies:
    //   25, 40 Hz: slightly gentler Q (0.86..0.92) for smooth, non-boomy sub-bass extension
    //   63, 100 Hz: balanced punch (1.00)
    //   160, 250, 400 Hz: tighter Q (1.08) to separate bass warmth from vocal mud
    //   630 Hz, 1 kHz, 1.6 kHz: musical vocal clarity (1.02..1.05)
    //   2.5 kHz, 4 kHz, 6.3 kHz: controlled presence/sibilance (1.06..1.08) to prevent harshness
    //   10 kHz, 16 kHz: open, airy upper treble (0.96..0.88)
    private val BAND_Q_MULTIPLIERS = floatArrayOf(
        0.86f, 0.92f, 1.00f, 1.00f, 1.08f,
        1.08f, 1.06f, 1.02f, 1.02f, 1.05f,
        1.06f, 1.08f, 1.06f, 0.96f, 0.88f
    )

    // Pre-computed 29 evaluation points: the 15 ISO center frequencies + 14 geometric midpoints
    val EVALUATION_FREQUENCIES: FloatArray = run {
        val freqs = DynamicSoundMapper.ISO_15_FREQUENCIES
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
     * Returns the calibrated Q-factor for band [bandIndex] given the active [baseQ].
     */
    fun bandQ(bandIndex: Int, baseQ: Float): Float {
        val safeBase = if (baseQ.isFinite()) baseQ.coerceIn(0.6f, 4.5f) else MacroProfile.BROAD.qFactor
        val mult = BAND_Q_MULTIPLIERS.getOrElse(bandIndex) { 1.0f }
        return (safeBase * mult).coerceIn(0.65f, 4.2f)
    }

    /**
     * Computes calibrated per-band biquad gains in [outCalibrated] (size >= 15) and per-band Qs in
     * [outBandQ] (size >= 15) so the cascaded 15-band response accurately tracks [targetGainsDb]
     * without cumulative adjacent-band gain bloat or artificial opposing-sign dips.
     *
     * Allocation-free when callers pass reusable scratch arrays.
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
        val freqs = DynamicSoundMapper.ISO_15_FREQUENCIES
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

        // Build banded coupling weights w[k, j] for |k - j| <= 3 using actual prototype biquad overlap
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

        // 6 damped sign-preserving Gauss-Seidel iterations:
        // - Inactive bands (target == 0) stay strictly 0 (pure single-band precision)
        // - Same-sign neighboring boosts/cuts share load cleanly (no muddy multi-band pileup)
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
                    val delta = k - j // in -3..3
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
     * Evaluates the true cascaded dB response across the 15 ISO frequencies and their midpoints
     * and returns the automatic preamp attenuation (in dB, `<= 0f`) needed to maintain clean
     * headroom and avoid clipping or unwanted volume spikes when EQ bands are boosted.
     *
     * Returns `0f` for flat or purely subtractive curves.
     */
    fun computeAutoPreampDb(
        calibratedGainsDb: FloatArray,
        bandQs: FloatArray,
        sampleRate: Int,
        coeffScratch: DoubleArray = DoubleArray(BAND_COUNT * 5),
        activeScratch: BooleanArray = BooleanArray(BAND_COUNT)
    ): Float {
        val freqs = DynamicSoundMapper.ISO_15_FREQUENCIES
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
        if (!anyActive) return 0f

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
            if (totalDb > peakPositiveDb) peakPositiveDb = totalDb
            if (p % 2 == 0) {
                isoSumDb += totalDb
                isoCount++
            }
        }

        if (peakPositiveDb <= 0.05f) return 0f

        val meanPositiveDb = if (isoCount > 0) (isoSumDb / isoCount).coerceAtLeast(0f) else 0f
        // Reserve ~76% of peak boost headroom (or full average boost when shifting the whole spectrum up)
        // so bass/treble boosts stay clearly audible while maintaining generous anti-clipping headroom
        // across the full ±15 dB range and preventing sudden loudness jumps.
        val attenuationDb = max(meanPositiveDb, peakPositiveDb * 0.76f).coerceIn(0f, MAX_GAIN_DB)
        return -attenuationDb
    }

    /**
     * Combines the user's manual preamp adjustment (`-12..+12 dB`) with automatic headroom
     * attenuation (`<= 0 dB`) so boosts never clip uncontrollably while preserving clean gain staging.
     */
    fun computeEffectivePreampDb(userPreampDb: Float, autoHeadroomDb: Float): Float {
        val safeUser = if (userPreampDb.isFinite()) userPreampDb.coerceIn(MIN_PREAMP_DB, MAX_PREAMP_DB) else 0f
        val safeAuto = if (autoHeadroomDb.isFinite()) autoHeadroomDb.coerceIn(-MAX_GAIN_DB, 0f) else 0f
        return (safeUser + safeAuto).coerceIn(-24f, MAX_PREAMP_DB)
    }
}
