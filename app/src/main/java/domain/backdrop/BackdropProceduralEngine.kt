package domain.backdrop

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.runtime.Immutable
import kotlin.math.PI

/**
 * Deterministic per-(song, style) artistic composition seed.
 *
 * Hashing `(artworkKey, style.id)` produces a rich, repeatable variation in focal points,
 * flow angle, curve harmonics, layer depth, scale, and pre-computed particle/node positions.
 * Because every random table is computed ONCE per song/style change (never per animation frame),
 * animations stay strictly continuous with zero flickering and zero per-frame allocations.
 */
@Immutable
class BackdropCompositionSeed(
    val seedHash: Long,
    val focalX: Float,
    val focalY: Float,
    val secondaryFocalX: Float,
    val secondaryFocalY: Float,
    val flowAngleOffsetRad: Float,
    val harmonicScale: Float,
    val layerDepthBias: Float,
    val scaleVariation: Float,
    val twistFactor: Float,
    val colorRotation: Int,
    val densityBias: Float,
    val nodeX: FloatArray,
    val nodeY: FloatArray,
    val nodePhase: FloatArray,
    val nodeSize: FloatArray,
    val nodeDepth: FloatArray,
    val nodeColorIdx: IntArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BackdropCompositionSeed) return false
        return seedHash == other.seedHash
    }

    override fun hashCode(): Int = (seedHash xor (seedHash ushr 32)).toInt()

    companion object {
        const val MAX_SEEDED_NODES = 72
        private const val CACHE_LIMIT = 48

        private val cache = object : LinkedHashMap<String, BackdropCompositionSeed>(CACHE_LIMIT, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, BackdropCompositionSeed>?): Boolean {
                return size > CACHE_LIMIT
            }
        }

        fun forTrackAndStyle(artworkKey: String, style: ArtisticBackdropStyle): BackdropCompositionSeed {
            val compositeKey = "${artworkKey.ifBlank { "default" }}|${style.id}"
            synchronized(cache) {
                cache[compositeKey]?.let { return it }
            }
            val seed = generate(compositeKey)
            synchronized(cache) {
                cache[compositeKey] = seed
            }
            return seed
        }

        fun clearCache() {
            synchronized(cache) { cache.clear() }
        }

        private fun generate(key: String): BackdropCompositionSeed {
            // 64-bit FNV-1a hash
            var h = -3750763034362895579L
            for (i in key.indices) {
                h = h xor key[i].code.toLong()
                h *= 1099511628211L
            }
            val initialHash = h

            // SplitMix64 PRNG for deterministic, uniform floating-point generation
            var state = if (h == 0L) 0x9E3779B97F4A7C15UL.toLong() else h
            fun nextLong(): Long {
                state += -7046029254386353131L
                var z = state
                z = (z xor (z ushr 30)) * -4658895280553007687L
                z = (z xor (z ushr 27)) * -7723592293110705685L
                return z xor (z ushr 31)
            }

            fun nextFloat(): Float = ((nextLong() ushr 40) and 0xFFFFFFL).toFloat() / 16777216f
            fun nextRange(min: Float, max: Float): Float = min + nextFloat() * (max - min)

            val focalX = nextRange(0.24f, 0.76f)
            val focalY = nextRange(0.24f, 0.70f)
            val secondaryFocalX = (1f - focalX + nextRange(-0.14f, 0.14f)).coerceIn(0.16f, 0.84f)
            val secondaryFocalY = (1f - focalY + nextRange(-0.14f, 0.14f)).coerceIn(0.18f, 0.82f)
            val flowAngleOffsetRad = nextRange(0f, (PI * 2.0).toFloat())
            val harmonicScale = nextRange(0.84f, 1.24f)
            val layerDepthBias = nextRange(0.85f, 1.18f)
            val scaleVariation = nextRange(0.88f, 1.16f)
            val twistFactor = nextRange(0.75f, 1.32f)
            val colorRotation = ((nextLong() ushr 1) % 4L).toInt()
            val densityBias = nextRange(0.86f, 1.14f)

            val nodeX = FloatArray(MAX_SEEDED_NODES)
            val nodeY = FloatArray(MAX_SEEDED_NODES)
            val nodePhase = FloatArray(MAX_SEEDED_NODES)
            val nodeSize = FloatArray(MAX_SEEDED_NODES)
            val nodeDepth = FloatArray(MAX_SEEDED_NODES)
            val nodeColorIdx = IntArray(MAX_SEEDED_NODES)

            for (i in 0 until MAX_SEEDED_NODES) {
                // Stratified quasi-random placement blended with seed for even visual balance
                val strata = (i + 0.5f) / MAX_SEEDED_NODES.toFloat()
                nodeX[i] = ((strata * 1.6180339f + nextFloat() * 0.35f) % 1f)
                nodeY[i] = nextFloat()
                nodePhase[i] = nextRange(0f, (PI * 2.0).toFloat())
                nodeSize[i] = nextRange(0.45f, 1.35f)
                nodeDepth[i] = nextRange(0.35f, 1.0f)
                nodeColorIdx[i] = ((nextLong() ushr 2) % 5L).toInt()
            }

            return BackdropCompositionSeed(
                seedHash = initialHash,
                focalX = focalX,
                focalY = focalY,
                secondaryFocalX = secondaryFocalX,
                secondaryFocalY = secondaryFocalY,
                flowAngleOffsetRad = flowAngleOffsetRad,
                harmonicScale = harmonicScale,
                layerDepthBias = layerDepthBias,
                scaleVariation = scaleVariation,
                twistFactor = twistFactor,
                colorRotation = colorRotation,
                densityBias = densityBias,
                nodeX = nodeX,
                nodeY = nodeY,
                nodePhase = nodePhase,
                nodeSize = nodeSize,
                nodeDepth = nodeDepth,
                nodeColorIdx = nodeColorIdx
            )
        }
    }
}

/**
 * Resolved rendering budget combining device capability (API level, RAM class, CPU cores,
 * power-save mode) with the user's selected [BackdropPerformancePreset].
 */
@Immutable
data class BackdropRenderProfile(
    val targetFps: Int,
    val frameIntervalNanos: Long,
    val detailScale: Float,
    val particleScale: Float,
    val maxCurveSteps: Int,
    val allowAdditiveGlow: Boolean,
    val isLowCapabilityFallback: Boolean
) {
    companion object {
        val THUMBNAIL = BackdropRenderProfile(
            targetFps = 1,
            frameIntervalNanos = 1_000_000_000L,
            detailScale = 0.52f,
            particleScale = 0.35f,
            maxCurveSteps = 14,
            allowAdditiveGlow = true,
            isLowCapabilityFallback = true
        )
    }
}

/**
 * Detects device rendering capability safely on Android 8.0 (API 26) and later,
 * applying graceful performance scaling on older or low-RAM devices without disabling visuals.
 */
object BackdropDeviceCapability {

    @Volatile
    private var cachedIsLowRam: Boolean? = null

    fun isLowCapabilityDevice(context: Context?): Boolean {
        val sdk = Build.VERSION.SDK_INT
        val cores = Runtime.getRuntime().availableProcessors()
        val lowRam = cachedIsLowRam ?: run {
            val detected = try {
                val am = context?.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                am?.isLowRamDevice == true || (am != null && am.memoryClass <= 128)
            } catch (_: Throwable) {
                false
            }
            if (context != null) cachedIsLowRam = detected
            detected
        }
        return lowRam || cores <= 4 || sdk < Build.VERSION_CODES.P
    }

    fun resolveRenderProfile(
        preset: BackdropPerformancePreset,
        isLowCapabilityDevice: Boolean,
        isPowerSaveMode: Boolean,
        customComplexity: Float = 0.62f
    ): BackdropRenderProfile {
        val effectivePreset = when {
            isPowerSaveMode -> BackdropPerformancePreset.LOW
            isLowCapabilityDevice && preset == BackdropPerformancePreset.HIGH -> BackdropPerformancePreset.BALANCED
            else -> preset
        }

        val targetFps = when (effectivePreset) {
            BackdropPerformancePreset.LOW -> 30
            BackdropPerformancePreset.BALANCED -> if (isLowCapabilityDevice) 36 else 48
            BackdropPerformancePreset.HIGH -> 60
            BackdropPerformancePreset.CUSTOM -> if (isLowCapabilityDevice) 40 else 60
        }

        val detailScale = when (effectivePreset) {
            BackdropPerformancePreset.LOW -> 0.55f
            BackdropPerformancePreset.BALANCED -> if (isLowCapabilityDevice) 0.70f else 0.84f
            BackdropPerformancePreset.HIGH -> 1.0f
            BackdropPerformancePreset.CUSTOM -> (0.50f + customComplexity.coerceIn(0f, 1f) * 0.50f)
        }

        val particleScale = when (effectivePreset) {
            BackdropPerformancePreset.LOW -> 0.42f
            BackdropPerformancePreset.BALANCED -> if (isLowCapabilityDevice) 0.58f else 0.78f
            BackdropPerformancePreset.HIGH -> 1.0f
            BackdropPerformancePreset.CUSTOM -> (0.45f + customComplexity.coerceIn(0f, 1f) * 0.55f)
        }

        val maxCurveSteps = when (effectivePreset) {
            BackdropPerformancePreset.LOW -> 16
            BackdropPerformancePreset.BALANCED -> 24
            BackdropPerformancePreset.HIGH -> 32
            BackdropPerformancePreset.CUSTOM -> (16 + (customComplexity.coerceIn(0f, 1f) * 16f).toInt())
        }

        // On API 26–28 low-RAM devices, avoid expensive Screen/Plus blend passes to prevent HWUI stalls
        val allowAdditiveGlow = !(isLowCapabilityDevice && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q)

        return BackdropRenderProfile(
            targetFps = targetFps,
            frameIntervalNanos = 1_000_000_000L / targetFps.coerceAtLeast(15),
            detailScale = detailScale,
            particleScale = particleScale,
            maxCurveSteps = maxCurveSteps,
            allowAdditiveGlow = allowAdditiveGlow,
            isLowCapabilityFallback = isLowCapabilityDevice || isPowerSaveMode
        )
    }
}
