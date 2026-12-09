package com.example.audio

import com.example.equalizer.BiquadFilter
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.tanh

/**
 * Allocation-free, phase-coherent Multi-Band Punchy Bass & Sub-Bass Control DSP stage for MAYUR.
 *
 * Replaces single-biquad bass boosting with a mastering-grade low-frequency architecture:
 * 1. **Subsonic Excursion Protection HPF (24 Hz, 2nd-order Butterworth Q=0.707):**
 *    Removes inaudible sub-20 Hz rumble/DC that wastes headroom and causes driver rattle without
 *    attenuating audible 30–60 Hz sub-bass.
 * 2. **Separate Sub-Bass Shelf (50 Hz, Q=0.72):**
 *    Delivers deep, controlled low-frequency extension where source audio and headphones support it.
 * 3. **Tight Mid-Bass Kick-Punch Bell (78 Hz, Q=1.28):**
 *    Focuses tactile kick-drum impact without spilling broadly into the vocal midrange.
 * 4. **Low-Mid Clarity Sculpt (220 Hz, Q=1.15, subtle complementary dip):**
 *    Prevents low-end skirts from muddying vocals, acoustic instruments, and upper-bass articulation.
 * 5. **Dynamic Sub-Bass Decay & Peak Controller (<120 Hz mono detector):**
 *    Punch-preserving 14 ms attack lets kick transients hit cleanly while 110 ms release tames
 *    excessive sustained sub-bass boom/excursion by modulating ONLY the bass enhancement delta
 *    (so vocals and highs never pump or duck).
 * 6. **Controlled Psychoacoustic Sub-Harmonic Warmth (32–85 Hz -> band-limited 70–210 Hz):**
 *    Subtle soft-saturated harmonic enrichment improves perceived low-end fullness on earphones
 *    and headphones with physical sub-45 Hz rolloff while staying strictly band-limited below vocals.
 * 7. **Anti-Double-Boost Coordination & Click-Free Parameter Interpolation:**
 *    Automatically scales down when the 10-band EQ low sliders or Bass Shelf are already boosted,
 *    smooths all gain/filter transitions over ~22 ms, and provides bit-exact bypass when strength = 0.
 */
class PunchyBassDsp {

    companion object {
        private const val SUBSONIC_HPF_HZ = 24.0
        private const val SUB_SHELF_HZ = 62.0
        private const val SUB_SHELF_Q = 0.72
        private const val KICK_PUNCH_HZ = 78.0
        private const val KICK_PUNCH_Q = 1.32
        private const val MUD_CLEAN_HZ = 220.0
        private const val MUD_CLEAN_Q = 1.15

        private const val MAX_SUB_SHELF_DB = 5.2
        private const val MAX_KICK_PUNCH_DB = 3.2
        private const val MAX_MUD_CLEAN_DB = -1.7
        private const val MAX_HARMONIC_BLEND = 0.105

        /**
         * Computes effective normalized bass drive `[0f..1f]` with anti-double-boost coordination
         * so stacking Audio Studio Sub-Bass Weight + 10-band EQ bass + Bass Shelf never creates
         * uncontrolled boominess or clipping.
         */
        fun computeEffectiveDrive(
            bassBoostStrength: Int,
            eqEnabled: Boolean,
            eqGainsDb: FloatArray,
            effectiveBassShelfDb: Float
        ): Float {
            val rawDrive = (bassBoostStrength.coerceIn(0, 1000) / 1000.0f)
            if (rawDrive <= 0.0005f) return 0f
            val existingLowDb = if (eqEnabled) {
                val g0 = eqGainsDb.getOrElse(0) { 0f }.let { if (it.isFinite()) it else 0f }
                val g1 = eqGainsDb.getOrElse(1) { 0f }.let { if (it.isFinite()) it else 0f }
                val g2 = eqGainsDb.getOrElse(2) { 0f }.let { if (it.isFinite()) it else 0f }
                val eqLowAvg = ((g0 + g1 + g2) / 3f).coerceAtLeast(0f)
                val shelfPos = (if (effectiveBassShelfDb.isFinite()) effectiveBassShelfDb else 0f).coerceAtLeast(0f)
                eqLowAvg + shelfPos * 0.65f
            } else {
                0f
            }
            val antiStackScale = (1f - ((existingLowDb - 2.5f).coerceAtLeast(0f) * 0.065f)).coerceIn(0.38f, 1.0f)
            return (rawDrive * antiStackScale).coerceIn(0f, 1f)
        }

        /**
         * Returns automatic low-frequency headroom compensation (`<= 0f` dB) proportional to
         * [effectiveDrive] so punchy bass boosts preserve peak headroom and prevent limiter pumping.
         */
        fun computeBassHeadroomDb(effectiveDrive: Float): Float {
            val d = if (effectiveDrive.isFinite()) effectiveDrive.coerceIn(0f, 1f) else 0f
            if (d <= 0.001f) return 0f
            // Shaped curve leaves gentle boost crisp while guaranteeing >= 4.2 dB headroom at max drive
            return -(d.toDouble().pow(0.92) * 4.2).toFloat().coerceIn(0f, 4.6f)
        }
    }

    // 1. Subsonic excursion protection HPF (24 Hz Butterworth)
    private var hpfB0 = 1.0; private var hpfB1 = 0.0; private var hpfB2 = 0.0
    private var hpfA1 = 0.0; private var hpfA2 = 0.0
    private var hpfZ1L = 0.0; private var hpfZ2L = 0.0
    private var hpfZ1R = 0.0; private var hpfZ2R = 0.0
    private var hpfActive = false

    // 2. Sub-bass low-shelf (50 Hz)
    private var subB0 = 1.0; private var subB1 = 0.0; private var subB2 = 0.0
    private var subA1 = 0.0; private var subA2 = 0.0
    private var subZ1L = 0.0; private var subZ2L = 0.0
    private var subZ1R = 0.0; private var subZ2R = 0.0
    private var subActive = false

    // 3. Tight mid-bass kick-punch bell (78 Hz)
    private var kickB0 = 1.0; private var kickB1 = 0.0; private var kickB2 = 0.0
    private var kickA1 = 0.0; private var kickA2 = 0.0
    private var kickZ1L = 0.0; private var kickZ2L = 0.0
    private var kickZ1R = 0.0; private var kickZ2R = 0.0
    private var kickActive = false

    // 4. Low-mid clarity sculpt (220 Hz subtle dip)
    private var mudB0 = 1.0; private var mudB1 = 0.0; private var mudB2 = 0.0
    private var mudA1 = 0.0; private var mudA2 = 0.0
    private var mudZ1L = 0.0; private var mudZ2L = 0.0
    private var mudZ1R = 0.0; private var mudZ2R = 0.0
    private var mudActive = false

    // 5. Dynamic low-band (<120 Hz) decay & peak envelope detector state
    private var detLp120State = 0.0
    private var bassEnv = 0.0

    // 6. Band-limited psychoacoustic sub-harmonic warmth filter states (zero allocations)
    private var harmInLp85 = 0.0
    private var harmInLp30 = 0.0
    private var harmOutHp70 = 0.0
    private var harmOutLp210 = 0.0

    // Reusable 5-element biquad coefficient scratch buffer
    private val coeffScratch = DoubleArray(5)

    // Smoothly interpolated parameters
    private var smoothedDrive = 0f
    private var smoothedWet = 0f
    private var lastCoeffDrive = -1f
    private var configuredSr = -1

    @Volatile
    var lastEffectiveDrive: Float = 0f
        private set

    @Volatile
    var lastDynamicControlFactor: Float = 1f
        private set

    fun initialize(effectiveDrive: Float, sampleRate: Int) {
        val sr = sampleRate.coerceIn(8000, 192000)
        val safeDrive = if (effectiveDrive.isFinite()) effectiveDrive.coerceIn(0f, 1f) else 0f
        smoothedDrive = safeDrive
        smoothedWet = if (safeDrive > 0.001f) 1f else 0f
        lastEffectiveDrive = safeDrive
        lastDynamicControlFactor = 1f
        configuredSr = sr
        recomputeAllCoefficients(safeDrive, sr)
    }

    fun reset(resetSmoothers: Boolean = false) {
        hpfZ1L = 0.0; hpfZ2L = 0.0; hpfZ1R = 0.0; hpfZ2R = 0.0
        subZ1L = 0.0; subZ2L = 0.0; subZ1R = 0.0; subZ2R = 0.0
        kickZ1L = 0.0; kickZ2L = 0.0; kickZ1R = 0.0; kickZ2R = 0.0
        mudZ1L = 0.0; mudZ2L = 0.0; mudZ1R = 0.0; mudZ2R = 0.0
        detLp120State = 0.0
        bassEnv = 0.0
        harmInLp85 = 0.0
        harmInLp30 = 0.0
        harmOutHp70 = 0.0
        harmOutLp210 = 0.0
        lastDynamicControlFactor = 1f
        if (resetSmoothers) {
            smoothedDrive = 0f
            smoothedWet = 0f
            lastCoeffDrive = -1f
            configuredSr = -1
        }
    }

    private fun recomputeAllCoefficients(drive: Float, sr: Int) {
        val srD = sr.toDouble()
        val shaped = drive.toDouble().coerceIn(0.0, 1.0).pow(0.92)

        hpfActive = BiquadFilter.computeHighPassCoefficients(
            cutoffFrequencyHz = SUBSONIC_HPF_HZ,
            qFactor = 0.707,
            sampleRateHz = srD,
            outCoeffs = coeffScratch,
            offset = 0
        )
        hpfB0 = coeffScratch[0]; hpfB1 = coeffScratch[1]; hpfB2 = coeffScratch[2]
        hpfA1 = coeffScratch[3]; hpfA2 = coeffScratch[4]

        val subGainDb = shaped * MAX_SUB_SHELF_DB
        subActive = BiquadFilter.computeLowShelfCoefficients(
            centerFrequencyHz = SUB_SHELF_HZ,
            gainDb = subGainDb,
            qFactor = SUB_SHELF_Q,
            sampleRateHz = srD,
            outCoeffs = coeffScratch,
            offset = 0
        )
        subB0 = coeffScratch[0]; subB1 = coeffScratch[1]; subB2 = coeffScratch[2]
        subA1 = coeffScratch[3]; subA2 = coeffScratch[4]

        val kickGainDb = shaped * MAX_KICK_PUNCH_DB
        kickActive = BiquadFilter.computePeakingCoefficients(
            centerFrequencyHz = KICK_PUNCH_HZ,
            gainDb = kickGainDb,
            qFactor = KICK_PUNCH_Q,
            sampleRateHz = srD,
            outCoeffs = coeffScratch,
            offset = 0
        )
        kickB0 = coeffScratch[0]; kickB1 = coeffScratch[1]; kickB2 = coeffScratch[2]
        kickA1 = coeffScratch[3]; kickA2 = coeffScratch[4]

        val mudGainDb = shaped * MAX_MUD_CLEAN_DB
        mudActive = BiquadFilter.computePeakingCoefficients(
            centerFrequencyHz = MUD_CLEAN_HZ,
            gainDb = mudGainDb,
            qFactor = MUD_CLEAN_Q,
            sampleRateHz = srD,
            outCoeffs = coeffScratch,
            offset = 0
        )
        mudB0 = coeffScratch[0]; mudB1 = coeffScratch[1]; mudB2 = coeffScratch[2]
        mudA1 = coeffScratch[3]; mudA2 = coeffScratch[4]

        lastCoeffDrive = drive
        configuredSr = sr
    }

    /**
     * Processes an interleaved stereo floating-point PCM buffer in-place.
     * Strictly zero heap allocations; bit-exact bypass when [targetDrive] is 0 and settled.
     */
    fun processBlock(
        buffer: FloatArray,
        frameCount: Int,
        sampleRate: Int,
        targetDrive: Float,
        fadeMs: Float
    ) {
        if (frameCount <= 0 || buffer.size < frameCount * 2) return
        val sr = sampleRate.coerceIn(8000, 192000)
        val safeTargetDrive = if (targetDrive.isFinite()) targetDrive.coerceIn(0f, 1f) else 0f
        val targetWet = if (safeTargetDrive > 0.001f) 1f else 0f

        lastEffectiveDrive = safeTargetDrive

        // Bit-exact zero-overhead bypass when completely inactive and settled
        if (safeTargetDrive <= 0.0005f && smoothedDrive <= 0.0005f && smoothedWet <= 0.0005f) {
            smoothedDrive = 0f
            smoothedWet = 0f
            lastDynamicControlFactor = 1f
            return
        }

        val srD = sr.toDouble()
        val srChanged = configuredSr != sr
        if (srChanged || lastCoeffDrive < 0f) {
            recomputeAllCoefficients(smoothedDrive, sr)
        }

        val safeFadeSec = (if (fadeMs.isFinite()) fadeMs.coerceIn(12f, 1000f) else 22f) / 1000.0
        val wetAlpha = (1.0 - exp(-1.0 / (safeFadeSec * srD))).toFloat().coerceIn(0.00005f, 0.20f)

        // One-pole detector & harmonic isolation filter constants (guaranteed stable 8..192 kHz)
        val lp120Alpha = (1.0 - exp(-2.0 * PI * 120.0 / srD)).coerceIn(0.003, 0.55)
        val lp85Alpha = (1.0 - exp(-2.0 * PI * 85.0 / srD)).coerceIn(0.002, 0.45)
        val lp30Alpha = (1.0 - exp(-2.0 * PI * 30.0 / srD)).coerceIn(0.0008, 0.25)
        val hp70Alpha = (1.0 - exp(-2.0 * PI * 70.0 / srD)).coerceIn(0.002, 0.42)
        val lp210Alpha = (1.0 - exp(-2.0 * PI * 210.0 / srD)).coerceIn(0.005, 0.68)

        // Punch-preserving dynamic sub-bass envelope: 14 ms attack lets kick transient punch through,
        // 110 ms release tightly controls long sustained sub-bass decay without pumping mids/vocals
        val envAttack = (1.0 - exp(-1.0 / (0.014 * srD))).coerceIn(0.0004, 0.25)
        val envRelease = (1.0 - exp(-1.0 / (0.110 * srD))).coerceIn(0.00005, 0.06)

        val subBlockSize = 32
        var blockStart = 0
        var minDynControl = 1.0

        while (blockStart < frameCount) {
            val blockLen = (frameCount - blockStart).coerceAtMost(subBlockSize)
            val driveAlpha = (1.0 - exp(-blockLen.toDouble() / (0.022 * srD))).toFloat().coerceIn(0.01f, 0.50f)

            val prevDrive = smoothedDrive
            smoothedDrive += driveAlpha * (safeTargetDrive - smoothedDrive)
            if (abs(smoothedDrive) < 0.0005f && safeTargetDrive <= 0.0005f) smoothedDrive = 0f

            if (abs(smoothedDrive - lastCoeffDrive) > 0.004f || (abs(smoothedDrive - prevDrive) > 0.001f && lastCoeffDrive == 0f)) {
                recomputeAllCoefficients(smoothedDrive, sr)
            }

            val harmBlend = (smoothedDrive.toDouble().pow(1.05) * MAX_HARMONIC_BLEND).coerceIn(0.0, MAX_HARMONIC_BLEND)
            val blockEnd = blockStart + blockLen

            for (f in blockStart until blockEnd) {
                smoothedWet += wetAlpha * (targetWet - smoothedWet)
                val wet = smoothedWet.toDouble().coerceIn(0.0, 1.0)

                val lIdx = f * 2
                val rIdx = lIdx + 1
                val inL = buffer[lIdx].toDouble()
                val inR = buffer[rIdx].toDouble()

                // Stage 1: Subsonic excursion protection HPF (24 Hz)
                var baseL = inL
                var baseR = inR
                if (hpfActive) {
                    val yL = hpfB0 * inL + hpfZ1L
                    val n1L = hpfB1 * inL - hpfA1 * yL + hpfZ2L
                    val n2L = hpfB2 * inL - hpfA2 * yL
                    if (yL.isFinite() && n1L.isFinite() && n2L.isFinite()) {
                        hpfZ1L = if (abs(n1L) < 1e-20) 0.0 else n1L
                        hpfZ2L = if (abs(n2L) < 1e-20) 0.0 else n2L
                        baseL = yL
                    } else {
                        hpfZ1L = 0.0; hpfZ2L = 0.0
                    }

                    val yR = hpfB0 * inR + hpfZ1R
                    val n1R = hpfB1 * inR - hpfA1 * yR + hpfZ2R
                    val n2R = hpfB2 * inR - hpfA2 * yR
                    if (yR.isFinite() && n1R.isFinite() && n2R.isFinite()) {
                        hpfZ1R = if (abs(n1R) < 1e-20) 0.0 else n1R
                        hpfZ2R = if (abs(n2R) < 1e-20) 0.0 else n2R
                        baseR = yR
                    } else {
                        hpfZ1R = 0.0; hpfZ2R = 0.0
                    }
                }

                // Stage 2: Separate Sub-Bass Low-Shelf (50 Hz)
                var shapedL = baseL
                var shapedR = baseR
                if (subActive) {
                    val yL = subB0 * shapedL + subZ1L
                    val n1L = subB1 * shapedL - subA1 * yL + subZ2L
                    val n2L = subB2 * shapedL - subA2 * yL
                    if (yL.isFinite() && n1L.isFinite() && n2L.isFinite()) {
                        subZ1L = if (abs(n1L) < 1e-20) 0.0 else n1L
                        subZ2L = if (abs(n2L) < 1e-20) 0.0 else n2L
                        shapedL = yL
                    } else {
                        subZ1L = 0.0; subZ2L = 0.0
                    }

                    val yR = subB0 * shapedR + subZ1R
                    val n1R = subB1 * shapedR - subA1 * yR + subZ2R
                    val n2R = subB2 * shapedR - subA2 * yR
                    if (yR.isFinite() && n1R.isFinite() && n2R.isFinite()) {
                        subZ1R = if (abs(n1R) < 1e-20) 0.0 else n1R
                        subZ2R = if (abs(n2R) < 1e-20) 0.0 else n2R
                        shapedR = yR
                    } else {
                        subZ1R = 0.0; subZ2R = 0.0
                    }
                }

                // Stage 3: Tight Mid-Bass Kick-Punch Bell (78 Hz)
                if (kickActive) {
                    val yL = kickB0 * shapedL + kickZ1L
                    val n1L = kickB1 * shapedL - kickA1 * yL + kickZ2L
                    val n2L = kickB2 * shapedL - kickA2 * yL
                    if (yL.isFinite() && n1L.isFinite() && n2L.isFinite()) {
                        kickZ1L = if (abs(n1L) < 1e-20) 0.0 else n1L
                        kickZ2L = if (abs(n2L) < 1e-20) 0.0 else n2L
                        shapedL = yL
                    } else {
                        kickZ1L = 0.0; kickZ2L = 0.0
                    }

                    val yR = kickB0 * shapedR + kickZ1R
                    val n1R = kickB1 * shapedR - kickA1 * yR + kickZ2R
                    val n2R = kickB2 * shapedR - kickA2 * yR
                    if (yR.isFinite() && n1R.isFinite() && n2R.isFinite()) {
                        kickZ1R = if (abs(n1R) < 1e-20) 0.0 else n1R
                        kickZ2R = if (abs(n2R) < 1e-20) 0.0 else n2R
                        shapedR = yR
                    } else {
                        kickZ1R = 0.0; kickZ2R = 0.0
                    }
                }

                // Stage 4: Subtle Low-Mid Mud Cleanup (220 Hz) preserving vocal & acoustic clarity
                if (mudActive) {
                    val yL = mudB0 * shapedL + mudZ1L
                    val n1L = mudB1 * shapedL - mudA1 * yL + mudZ2L
                    val n2L = mudB2 * shapedL - mudA2 * yL
                    if (yL.isFinite() && n1L.isFinite() && n2L.isFinite()) {
                        mudZ1L = if (abs(n1L) < 1e-20) 0.0 else n1L
                        mudZ2L = if (abs(n2L) < 1e-20) 0.0 else n2L
                        shapedL = yL
                    } else {
                        mudZ1L = 0.0; mudZ2L = 0.0
                    }

                    val yR = mudB0 * shapedR + mudZ1R
                    val n1R = mudB1 * shapedR - mudA1 * yR + mudZ2R
                    val n2R = mudB2 * shapedR - mudA2 * yR
                    if (yR.isFinite() && n1R.isFinite() && n2R.isFinite()) {
                        mudZ1R = if (abs(n1R) < 1e-20) 0.0 else n1R
                        mudZ2R = if (abs(n2R) < 1e-20) 0.0 else n2R
                        shapedR = yR
                    } else {
                        mudZ1R = 0.0; mudZ2R = 0.0
                    }
                }

                // Stage 5: Dynamic Sub-Bass Decay & Excursion Controller (<120 Hz mono detector)
                // Modulates ONLY the bass enhancement delta so vocals and highs never pump!
                val monoShaped = 0.5 * (shapedL + shapedR)
                detLp120State += lp120Alpha * (monoShaped - detLp120State)
                if (abs(detLp120State) < 1e-20) detLp120State = 0.0
                val lowAbs = abs(detLp120State)
                val envAlpha = if (lowAbs > bassEnv) envAttack else envRelease
                bassEnv += envAlpha * (lowAbs - bassEnv)
                if (bassEnv < 1e-12) bassEnv = 0.0

                val dynControl = if (bassEnv > 0.26) {
                    val over = (bassEnv - 0.26) / 0.42
                    // Smooth soft-knee pull-back down to 0.52 on heavy sustained 808/sub peaks
                    (1.0 / (1.0 + over * 0.85)).coerceIn(0.52, 1.0)
                } else {
                    1.0
                }
                if (dynControl < minDynControl) minDynControl = dynControl

                val deltaL = shapedL - baseL
                val deltaR = shapedR - baseR
                var enhancedL = baseL + deltaL * dynControl
                var enhancedR = baseR + deltaR * dynControl

                // Stage 6: Subtle Controlled Psychoacoustic Sub-Harmonic Warmth (32–85 Hz -> 70–210 Hz)
                if (harmBlend > 0.001) {
                    val monoBase = 0.5 * (baseL + baseR)
                    harmInLp85 += lp85Alpha * (monoBase - harmInLp85)
                    harmInLp30 += lp30Alpha * (monoBase - harmInLp30)
                    if (abs(harmInLp85) < 1e-20) harmInLp85 = 0.0
                    if (abs(harmInLp30) < 1e-20) harmInLp30 = 0.0
                    val subBand = (harmInLp85 - harmInLp30).coerceIn(-1.2, 1.2)

                    // Smooth even + soft odd upper harmonics only (fundamental cancelled; strictly band-limited)
                    val satOdd = (tanh(subBand * 2.1) / 2.1) - subBand
                    val satEven = 0.24 * subBand * abs(subBand)
                    val rawHarm = (satEven - satOdd * 0.55).coerceIn(-0.45, 0.45)

                    // Band-limit harmonic residue to 70–210 Hz (removes DC & prevents midrange/vocal bleed)
                    harmOutHp70 += hp70Alpha * (rawHarm - harmOutHp70)
                    if (abs(harmOutHp70) < 1e-20) harmOutHp70 = 0.0
                    val harmHp = rawHarm - harmOutHp70
                    harmOutLp210 += lp210Alpha * (harmHp - harmOutLp210)
                    if (abs(harmOutLp210) < 1e-20) harmOutLp210 = 0.0

                    val harmonicAdd = harmOutLp210 * harmBlend * dynControl
                    enhancedL += harmonicAdd
                    enhancedR += harmonicAdd
                }

                // Smooth wet crossfade with original dry signal (click-free enable/disable)
                val outL = inL + wet * (enhancedL - inL)
                val outR = inR + wet * (enhancedR - inR)
                buffer[lIdx] = outL.toFloat()
                buffer[rIdx] = outR.toFloat()
            }

            blockStart = blockEnd
        }

        lastDynamicControlFactor = minDynControl.toFloat()
    }
}
