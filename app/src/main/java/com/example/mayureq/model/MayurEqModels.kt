package com.example.mayureq.model

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sinh

/**
 * Active equalizer operating mode. Graphic and Parametric modes are independent
 * so switching or tweaking one never corrupts the other.
 */
enum class MayurEqMode(val label: String) {
    GRAPHIC("Graphic"),
    PARAMETRIC("Parametric")
}

/**
 * Supported biquad filter topologies for the independent Parametric EQ engine.
 */
enum class MayurFilterType(
    val shortLabel: String,
    val displayName: String,
    val usesGain: Boolean,
    val usesQ: Boolean
) {
    PEAKING("Bell", "Peaking / Bell", usesGain = true, usesQ = true),
    LOW_SHELF("L-Shelf", "Low Shelf", usesGain = true, usesQ = true),
    HIGH_SHELF("H-Shelf", "High Shelf", usesGain = true, usesQ = true),
    LOW_PASS("LPF", "Low Pass", usesGain = false, usesQ = true),
    HIGH_PASS("HPF", "High Pass", usesGain = false, usesQ = true),
    NOTCH("Notch", "Notch", usesGain = false, usesQ = true),
    BAND_PASS("BPF", "Band Pass", usesGain = false, usesQ = true)
}

/**
 * Standard presets for Graphic EQ band count (plus custom 3..32 supported).
 */
enum class GraphicBandCount(val count: Int, val label: String) {
    FIVE(5, "5"),
    EIGHT(8, "8"),
    TEN(10, "10"),
    FIFTEEN(15, "15"),
    TWENTY(20, "20"),
    TWENTY_FOUR(24, "24"),
    THIRTY_ONE(31, "31")
}

/**
 * Quick frequency-range presets for Graphic EQ distribution.
 */
enum class FrequencyRangePreset(
    val label: String,
    val minHz: Float,
    val maxHz: Float
) {
    FULL("20 Hz – 20 kHz", 20f, 20_000f),
    STANDARD("31 Hz – 16 kHz", 31.5f, 16_000f),
    COMPACT("60 Hz – 14 kHz", 60f, 14_000f),
    STUDIO("25 Hz – 18 kHz", 25f, 18_000f)
}

data class GraphicEqConfig(
    val bandCount: Int = 10,
    val minFreqHz: Float = 31.5f,
    val maxFreqHz: Float = 16_000f,
    val gainsDb: List<Float> = List(10) { 0f },
    val autoHeadroom: Boolean = true
) {
    fun normalized(): GraphicEqConfig {
        val safeCount = bandCount.coerceIn(MayurEqBounds.MIN_BANDS, MayurEqBounds.MAX_BANDS)
        val safeMin = minFreqHz.sanitize(MayurEqBounds.MIN_FREQ_HZ, MayurEqBounds.MAX_FREQ_HZ * 0.5f, 31.5f)
        val safeMax = maxFreqHz.sanitize(safeMin * 2f, MayurEqBounds.MAX_FREQ_HZ, 16_000f)
            .coerceAtMost(MayurEqBounds.MAX_FREQ_HZ)
        val fixedGains = List(safeCount) { i ->
            gainsDb.getOrElse(i) { 0f }.sanitize(MayurEqBounds.MIN_BAND_GAIN_DB, MayurEqBounds.MAX_BAND_GAIN_DB, 0f)
        }
        return copy(
            bandCount = safeCount,
            minFreqHz = safeMin,
            maxFreqHz = safeMax,
            gainsDb = fixedGains
        )
    }

    /**
     * Logarithmically distributes [bandCount] center frequencies across [[minFreqHz], [maxFreqHz]]
     * using musically matched ISO-style proportions and returns exact computed octave bandwidth Q.
     */
    fun bandFrequencies(sampleRateHz: Int = 48_000): FloatArray {
        val safe = normalized()
        val nyquistSafe = (sampleRateHz * 0.45f).coerceAtLeast(1000f)
        val lo = safe.minFreqHz.coerceIn(MayurEqBounds.MIN_FREQ_HZ, nyquistSafe * 0.5f)
        val hi = safe.maxFreqHz.coerceIn(lo * 1.5f, nyquistSafe)
        val n = safe.bandCount
        if (n == 1) return floatArrayOf(kotlin.math.sqrt(lo * hi))
        val ratio = (hi / lo).toDouble()
        return FloatArray(n) { idx ->
            val t = idx.toDouble() / (n - 1).toDouble()
            (lo * ratio.pow(t)).toFloat()
        }
    }

    /**
     * Calculates constant-Q matching the logarithmic spacing between adjacent graphic bands
     * so adjacent bell curves sum smoothly without comb-filtering ripples.
     */
    fun computedBandQ(): Float {
        val safe = normalized()
        if (safe.bandCount <= 1) return 1.0f
        val totalOctaves = ln((safe.maxFreqHz / safe.minFreqHz).toDouble().coerceAtLeast(1.1)) / ln(2.0)
        val octaveStep = (totalOctaves / (safe.bandCount - 1).toDouble()).coerceIn(0.15, 3.0)
        val q = 1.0 / (2.0 * sinh((ln(2.0) / 2.0) * octaveStep))
        return q.toFloat().coerceIn(0.5f, 8.0f)
    }

    fun peakPositiveBoostDb(): Float {
        val maxGain = gainsDb.maxOfOrNull { if (it.isFinite()) it else 0f } ?: 0f
        return maxGain.coerceAtLeast(0f)
    }
}

data class ParametricBand(
    val id: Long,
    val frequencyHz: Float = 1_000f,
    val gainDb: Float = 0f,
    val q: Float = 1.0f,
    val filterType: MayurFilterType = MayurFilterType.PEAKING,
    val enabled: Boolean = true
) {
    fun normalized(): ParametricBand = copy(
        frequencyHz = frequencyHz.sanitize(MayurEqBounds.MIN_FREQ_HZ, MayurEqBounds.MAX_FREQ_HZ, 1_000f),
        gainDb = gainDb.sanitize(MayurEqBounds.MIN_BAND_GAIN_DB, MayurEqBounds.MAX_BAND_GAIN_DB, 0f),
        q = q.sanitize(MayurEqBounds.MIN_Q, MayurEqBounds.MAX_Q, 1.0f)
    )
}

data class ToneControlConfig(
    val enabled: Boolean = false,
    val bassGainDb: Float = 0f,
    val bassFreqHz: Float = 100f,
    val trebleGainDb: Float = 0f,
    val trebleFreqHz: Float = 10_000f
) {
    fun normalized(): ToneControlConfig = copy(
        bassGainDb = bassGainDb.sanitize(-15f, 15f, 0f),
        bassFreqHz = bassFreqHz.sanitize(35f, 350f, 100f),
        trebleGainDb = trebleGainDb.sanitize(-15f, 15f, 0f),
        trebleFreqHz = trebleFreqHz.sanitize(2_000f, 16_000f, 10_000f)
    )
}

data class PreampConfig(
    val gainDb: Float = 0f,
    val autoHeadroomCompensation: Boolean = true
) {
    fun normalized(): PreampConfig = copy(
        gainDb = gainDb.sanitize(MayurEqBounds.MIN_PREAMP_DB, MayurEqBounds.MAX_PREAMP_DB, 0f)
    )
}

data class CompressorConfig(
    val enabled: Boolean = false,
    val thresholdDb: Float = -18f,
    val ratio: Float = 3.0f,
    val attackMs: Float = 10f,
    val releaseMs: Float = 120f,
    val makeupGainDb: Float = 0f,
    val kneeDb: Float = 6f
) {
    fun normalized(): CompressorConfig = copy(
        thresholdDb = thresholdDb.sanitize(-40f, 0f, -18f),
        ratio = ratio.sanitize(1f, 20f, 3f),
        attackMs = attackMs.sanitize(0.5f, 200f, 10f),
        releaseMs = releaseMs.sanitize(10f, 1000f, 120f),
        makeupGainDb = makeupGainDb.sanitize(0f, 24f, 0f),
        kneeDb = kneeDb.sanitize(0f, 12f, 6f)
    )
}

data class LimiterConfig(
    val enabled: Boolean = true,
    val thresholdDb: Float = -0.3f,
    val attackMs: Float = 0.5f,
    val releaseMs: Float = 60f
) {
    fun normalized(): LimiterConfig = copy(
        thresholdDb = thresholdDb.sanitize(-12f, 0f, -0.3f),
        attackMs = attackMs.sanitize(0.05f, 20f, 0.5f),
        releaseMs = releaseMs.sanitize(5f, 500f, 60f)
    )
}

data class StereoBalanceConfig(
    /** -1.0 = full left, 0.0 = center, +1.0 = full right */
    val balance: Float = 0f
) {
    fun normalized(): StereoBalanceConfig = copy(
        balance = balance.sanitize(-1f, 1f, 0f)
    )
}

data class MayurEqConfig(
    val enabled: Boolean = false,
    val mode: MayurEqMode = MayurEqMode.GRAPHIC,
    val graphic: GraphicEqConfig = GraphicEqConfig(),
    val parametricBands: List<ParametricBand> = defaultNeutralParametricBands(),
    val tone: ToneControlConfig = ToneControlConfig(),
    val preamp: PreampConfig = PreampConfig(),
    val compressor: CompressorConfig = CompressorConfig(),
    val limiter: LimiterConfig = LimiterConfig(),
    val balance: StereoBalanceConfig = StereoBalanceConfig(),
    val activePresetName: String = "Flat"
) {
    fun normalized(): MayurEqConfig {
        val safeGraphic = graphic.normalized()
        val safeParametric = parametricBands
            .take(MayurEqBounds.MAX_BANDS)
            .map { it.normalized() }
        return copy(
            graphic = safeGraphic,
            parametricBands = safeParametric,
            tone = tone.normalized(),
            preamp = preamp.normalized(),
            compressor = compressor.normalized(),
            limiter = limiter.normalized(),
            balance = balance.normalized()
        )
    }

    /**
     * Computes recommended negative preamp offset in dB to prevent internal digital clipping
     * when auto-headroom compensation is enabled. Accounts for positive EQ/tone boosts plus
     * manual preamp gain while avoiding double attenuation when manual preamp already leaves
     * sufficient headroom.
     */
    fun recommendedAutoHeadroomDb(): Float {
        if (!preamp.autoHeadroomCompensation) return 0f
        var eqBoostPeak = 0f
        if (mode == MayurEqMode.GRAPHIC) {
            eqBoostPeak = maxOf(eqBoostPeak, graphic.peakPositiveBoostDb())
        } else {
            val activeMax = parametricBands
                .filter { it.enabled && it.filterType.usesGain }
                .maxOfOrNull { it.gainDb } ?: 0f
            eqBoostPeak = maxOf(eqBoostPeak, activeMax.coerceAtLeast(0f))
        }
        if (tone.enabled) {
            eqBoostPeak += maxOf(tone.bassGainDb, tone.trebleGainDb, 0f) * 0.5f
        }
        val manualGainDb = preamp.gainDb.sanitize(MayurEqBounds.MIN_PREAMP_DB, MayurEqBounds.MAX_PREAMP_DB, 0f)
        val projectedPeakBoostDb = manualGainDb + eqBoostPeak
        return if (projectedPeakBoostDb > 0f) {
            -projectedPeakBoostDb.coerceAtMost(MayurEqBounds.MAX_AUTO_HEADROOM_ATTENUATION_DB)
        } else {
            0f
        }
    }

    fun effectivePreampDb(): Float {
        val manualGainDb = preamp.gainDb.sanitize(MayurEqBounds.MIN_PREAMP_DB, MayurEqBounds.MAX_PREAMP_DB, 0f)
        val auto = recommendedAutoHeadroomDb()
        return (manualGainDb + auto).coerceIn(MayurEqBounds.MIN_EFFECTIVE_PREAMP_DB, MayurEqBounds.MAX_PREAMP_DB)
    }

    companion object {
        fun neutral(): MayurEqConfig = MayurEqConfig()

        fun defaultNeutralParametricBands(): List<ParametricBand> = listOf(
            ParametricBand(id = 1L, frequencyHz = 60f, gainDb = 0f, q = 0.71f, filterType = MayurFilterType.LOW_SHELF),
            ParametricBand(id = 2L, frequencyHz = 250f, gainDb = 0f, q = 1.2f, filterType = MayurFilterType.PEAKING),
            ParametricBand(id = 3L, frequencyHz = 1_000f, gainDb = 0f, q = 1.4f, filterType = MayurFilterType.PEAKING),
            ParametricBand(id = 4L, frequencyHz = 4_000f, gainDb = 0f, q = 1.4f, filterType = MayurFilterType.PEAKING),
            ParametricBand(id = 5L, frequencyHz = 12_000f, gainDb = 0f, q = 0.71f, filterType = MayurFilterType.HIGH_SHELF)
        )
    }
}

enum class MayurEqPresetSource(val label: String) {
    BUILT_IN("Built-in"),
    CREATED_IN_MAYUR("Created in MAYUR"),
    IMPORTED_POWERAMP("Imported • Poweramp"),
    IMPORTED_MAYUR("Imported • MAYUR"),
    IMPORTED_APO("Imported • APO Text")
}

data class MayurEqPreset(
    val id: String,
    val name: String,
    val isBuiltIn: Boolean,
    val config: MayurEqConfig,
    val source: MayurEqPresetSource = if (isBuiltIn) MayurEqPresetSource.BUILT_IN else MayurEqPresetSource.CREATED_IN_MAYUR,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    val warnings: List<String> = emptyList()
)

data class AudioPerformanceSnapshot(
    val processedFrames: Long = 0L,
    val inputPeakDb: Float = -96f,
    val outputPeakDb: Float = -96f,
    val compressorGainReductionDb: Float = 0f,
    val limiterGainReductionDb: Float = 0f,
    val avgBlockProcessUs: Float = 0f,
    val maxBlockProcessUs: Float = 0f,
    val clippedSamplesPrevented: Long = 0L,
    val parameterUpdateCount: Long = 0L,
    val dspOverBudgetBlockCount: Long = 0L,
    val lastBlockBudgetUs: Float = 0f
)

data class AudioSessionSnapshot(
    val activeSessionId: Int = 0,
    val sampleRateHz: Int = 48_000,
    val channelCount: Int = 2,
    val outputRouteName: String = "Phone Speaker",
    val activeBackend: String = "Idle",
    val isFloatPipelineActive: Boolean = true,
    val apiLevel: Int = 26,
    val platformDynamicsProcessingAvailable: Boolean = false
)

object MayurEqBounds {
    const val MIN_BANDS = 3
    const val MAX_BANDS = 32
    const val MIN_FREQ_HZ = 20f
    const val MAX_FREQ_HZ = 20_000f
    const val MIN_BAND_GAIN_DB = -18f
    const val MAX_BAND_GAIN_DB = 18f
    const val MIN_PREAMP_DB = -24f
    const val MAX_PREAMP_DB = 24f
    const val MAX_AUTO_HEADROOM_ATTENUATION_DB = 60f
    const val MIN_EFFECTIVE_PREAMP_DB = -60f
    const val MIN_Q = 0.1f
    const val MAX_Q = 12.0f
}

internal fun Float.sanitize(min: Float, max: Float, fallback: Float): Float {
    return if (this.isFinite()) this.coerceIn(min, max) else fallback
}

fun formatFrequencyHz(freqHz: Float): String {
    val safe = freqHz.coerceAtLeast(1f)
    return if (safe >= 1000f) {
        val khz = safe / 1000f
        if (khz >= 10f) "${khz.roundToInt()}k"
        else String.format(java.util.Locale.US, "%.1fk", khz).replace(".0k", "k")
    } else {
        "${safe.roundToInt()}"
    }
}

fun dbToLinear(db: Float): Double {
    val safe = if (db.isFinite()) db.coerceIn(-96f, 36f) else 0f
    return if (safe <= -95.9f) 0.0 else 10.0.pow(safe / 20.0)
}

fun linearToDb(linear: Double): Float {
    if (!linear.isFinite() || linear <= 1e-5) return -96f
    return (20.0 * ln(linear) / ln(10.0)).toFloat().coerceIn(-96f, 24f)
}

/** Smoothly snaps a value to a step increment for crisp UI readouts. */
fun snapToStep(value: Float, step: Float): Float {
    if (step <= 0f || !value.isFinite()) return value
    return (value / step).roundToInt() * step
}

/** Exponential smoothing coefficient for a given time constant in milliseconds. */
fun timeConstantCoeff(timeMs: Float, sampleRateHz: Int): Double {
    val safeMs = timeMs.coerceAtLeast(0.05f).toDouble()
    val safeFs = sampleRateHz.coerceAtLeast(8_000).toDouble()
    return exp(-1.0 / (safeMs * 0.001 * safeFs))
}
