package domain.backdrop

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.core.graphics.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * High-performance image adjustment & blur processor for MAYUR's Backdrop Adjustment Studio.
 *
 * Two-tier architecture:
 * - Tier 1 (GPU 60fps): [buildGpuColorFilter] combines Exposure, Brightness, Contrast,
 *   Temperature, Tint, Saturation, and Grayscale (plus smooth live tonal approximation) in a
 *   single hardware [ColorMatrix] pass with zero bitmap copies.
 * - Tier 2 (Cached Off-Main-Thread): [getOrProcessAdjustedBitmap] & [getOrCreateDirectionalBlurBitmap]
 *   compute true per-pixel Highlights, Shadows, Gamma, Vibrance, Sharpness (unsharp mask),
 *   Noise Reduction, and Directional/Quality-tiered Blur on downsampled artwork off the main thread,
 *   cached by stable `(artworkKey, quantized adjustment signature)` keys.
 */
object BackdropImageProcessor {

    private const val ADJUSTED_CACHE_MAX_ENTRIES = 6
    private const val DIRECTIONAL_BLUR_CACHE_MAX_ENTRIES = 8

    // Never calls Bitmap.recycle() on eviction so active Compose frames & crossfades stay crash-free.
    private val adjustedBitmapCache = object : LruCache<String, Bitmap>(ADJUSTED_CACHE_MAX_ENTRIES) {}
    private val directionalBlurCache = object : LruCache<String, Bitmap>(DIRECTIONAL_BLUR_CACHE_MAX_ENTRIES) {}

    fun clearCache() {
        synchronized(adjustedBitmapCache) { adjustedBitmapCache.evictAll() }
        synchronized(directionalBlurCache) { directionalBlurCache.evictAll() }
    }

    /**
     * Builds a combined GPU [ColorMatrix] for real-time rendering without banding or clipping.
     *
     * When [hasCpuToneBaked] is `false`, also folds a smooth real-time approximation of
     * highlights, shadows, gamma, and vibrance into the matrix so dragging sliders stays 60fps
     * even before the off-thread LUT pass completes.
     */
    fun buildGpuColorMatrix(
        config: BackdropConfiguration,
        styleBrightnessMultiplier: Float = 1.0f,
        styleSaturationMultiplier: Float = 1.0f,
        hasCpuToneBaked: Boolean = false
    ): ColorMatrix {
        val safe = config.sanitized()
        val result = ColorMatrix()

        // 1. Saturation + Grayscale (continuous 0..1 monochrome blend)
        val vibrancePreviewBoost = if (!hasCpuToneBaked) safe.vibrance * 0.28f else 0f
        val effectiveSat = (safe.backgroundSaturation * styleSaturationMultiplier + vibrancePreviewBoost)
            .coerceIn(0f, 2.2f) * (1f - safe.grayscale)
        result.setToSaturation(effectiveSat.coerceIn(0f, 2.2f))

        // 2. Temperature (warm/cool) & Tint (green/magenta)
        val temp = safe.temperature.coerceIn(-1f, 1f)
        val tint = safe.tint.coerceIn(-1f, 1f)
        val rGain = (1f + temp * 0.22f + tint * 0.08f).coerceIn(0.65f, 1.38f)
        val gGain = (1f + temp * 0.04f - tint * 0.16f).coerceIn(0.68f, 1.32f)
        val bGain = (1f - temp * 0.24f + tint * 0.10f).coerceIn(0.65f, 1.38f)

        // 3. Exposure (EV) + Brightness + optional real-time Gamma/Shadow/Highlight preview
        val exposureScale = 2.0f.pow(safe.exposure * 0.62f)
        val baseBrightness = (safe.backgroundBrightness * styleBrightnessMultiplier).coerceIn(0.25f, 1.85f)
        val gammaPreviewGain = if (!hasCpuToneBaked) {
            (1f + (safe.gamma - 1f) * 0.28f).coerceIn(0.75f, 1.32f)
        } else 1f
        val hlPreviewGain = if (!hasCpuToneBaked) {
            (1f + safe.highlights * 0.14f).coerceIn(0.82f, 1.18f)
        } else 1f
        val shadowPreviewOffset = if (!hasCpuToneBaked) {
            safe.shadows * 26f
        } else 0f

        val c = safe.contrast.coerceIn(0.40f, 1.80f)
        val totalGain = exposureScale * baseBrightness * gammaPreviewGain * hlPreviewGain
        val contrastOffset = 127.5f * (1f - c)
        val translate = contrastOffset + shadowPreviewOffset

        val toneMatrix = ColorMatrix(
            floatArrayOf(
                c * totalGain * rGain, 0f, 0f, 0f, translate,
                0f, c * totalGain * gGain, 0f, 0f, translate,
                0f, 0f, c * totalGain * bGain, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        result.timesAssign(toneMatrix)
        return result
    }

    fun buildGpuColorFilter(
        config: BackdropConfiguration,
        styleBrightnessMultiplier: Float = 1.0f,
        styleSaturationMultiplier: Float = 1.0f,
        hasCpuToneBaked: Boolean = false
    ): ColorFilter = ColorFilter.colorMatrix(
        buildGpuColorMatrix(
            config = config,
            styleBrightnessMultiplier = styleBrightnessMultiplier,
            styleSaturationMultiplier = styleSaturationMultiplier,
            hasCpuToneBaked = hasCpuToneBaked
        )
    )

    fun buildToneAdjustmentCacheKey(artworkKey: String, config: BackdropConfiguration): String {
        val safe = config.sanitized()
        val hl = (safe.highlights * 25f).roundToInt()
        val sh = (safe.shadows * 25f).roundToInt()
        val gm = (safe.gamma * 25f).roundToInt()
        val vb = (safe.vibrance * 25f).roundToInt()
        val sp = (safe.sharpness * 20f).roundToInt()
        val nr = (safe.noiseReduction * 20f).roundToInt()
        return "adj_${artworkKey}_${safe.imageRenderingQuality.id}_h${hl}_s${sh}_g${gm}_v${vb}_p${sp}_n${nr}"
    }

    fun buildDirectionalBlurCacheKey(
        artworkKey: String,
        direction: BackdropBlurDirection,
        effectiveRadiusDp: Float,
        quality: BackdropQualityTier
    ): String {
        val radiusBucket = (effectiveRadiusDp / 3f).roundToInt().coerceIn(0, 20)
        return "dblur_${artworkKey}_${direction.id}_${quality.id}_r$radiusBucket"
    }

    fun getCachedAdjustedBitmap(cacheKey: String): Bitmap? {
        if (cacheKey.isBlank()) return null
        return synchronized(adjustedBitmapCache) {
            adjustedBitmapCache.get(cacheKey)?.takeIf { !it.isRecycled }
        }
    }

    fun getCachedDirectionalBlurBitmap(cacheKey: String): Bitmap? {
        if (cacheKey.isBlank()) return null
        return synchronized(directionalBlurCache) {
            directionalBlurCache.get(cacheKey)?.takeIf { !it.isRecycled }
        }
    }

    /**
     * Off-main-thread cached pixel processor applying Highlights, Shadows, Gamma, Vibrance,
     * Sharpness (3x3 unsharp mask), and Noise Reduction cleanly without banding or clipping.
     */
    suspend fun getOrProcessAdjustedBitmap(
        source: Bitmap?,
        artworkKey: String,
        config: BackdropConfiguration
    ): Bitmap? = withContext(Dispatchers.Default) {
        if (source == null || source.isRecycled || source.width <= 0 || source.height <= 0) {
            return@withContext null
        }
        val safe = config.sanitized()
        if (!safe.requiresCpuPixelProcessing) {
            return@withContext null
        }

        val cacheKey = buildToneAdjustmentCacheKey(artworkKey, safe)
        getCachedAdjustedBitmap(cacheKey)?.let { return@withContext it }

        val processed = runCatching {
            val maxEdge = safe.imageRenderingQuality.maxDisplayEdgePx.coerceAtMost(512)
            val working = createMutableWorkingBitmap(source, maxEdge) ?: return@runCatching null
            val w = working.width
            val h = working.height
            val pixels = IntArray(w * h)
            working.getPixels(pixels, 0, w, 0, 0, w, h)

            // 1. Optional Noise Reduction (gentle 3x3 smoothing blended by noiseReduction)
            if (safe.noiseReduction > 0.02f && w >= 3 && h >= 3) {
                applyNoiseReductionInPlace(pixels, w, h, safe.noiseReduction)
            }

            // 2. Optional Sharpness (positive = 3x3 unsharp mask; negative = soft detail blend)
            if (abs(safe.sharpness) > 0.02f && w >= 3 && h >= 3) {
                applySharpnessInPlace(pixels, w, h, safe.sharpness)
            }

            // 3. Precomputed 256-entry Tone LUT (Highlights, Shadows, Gamma) + Selective Vibrance
            val hasToneLut = abs(safe.highlights) > 0.02f ||
                abs(safe.shadows) > 0.02f ||
                abs(safe.gamma - 1.0f) > 0.02f
            val toneLut = if (hasToneLut) {
                buildToneCurveLut(
                    highlights = safe.highlights,
                    shadows = safe.shadows,
                    gamma = safe.gamma
                )
            } else null

            val applyVibrance = abs(safe.vibrance) > 0.02f
            if (toneLut != null || applyVibrance) {
                applyToneAndVibranceInPlace(pixels, toneLut, safe.vibrance)
            }

            working.setPixels(pixels, 0, w, 0, 0, w, h)
            working
        }.getOrNull()

        if (processed != null && cacheKey.isNotBlank()) {
            synchronized(adjustedBitmapCache) {
                adjustedBitmapCache.put(cacheKey, processed)
            }
        }
        processed
    }

    /**
     * Produces a cached blurred bitmap honoring [direction], [effectiveRadiusDp], and [quality].
     * Used on Android 8.0–11 (API 26–30) for full blur support and on Android 12+ for
     * `RADIAL_SOFT` edge-softness diffusion and background softness blending.
     */
    suspend fun getOrCreateDirectionalBlurBitmap(
        source: Bitmap?,
        artworkKey: String,
        direction: BackdropBlurDirection,
        effectiveRadiusDp: Float,
        quality: BackdropQualityTier
    ): Bitmap? = withContext(Dispatchers.Default) {
        if (source == null || source.isRecycled || source.width <= 0 || source.height <= 0) {
            return@withContext null
        }
        val clampedRadiusDp = effectiveRadiusDp.coerceIn(0f, quality.maxBlurRadiusDp)
        if (clampedRadiusDp < 0.8f) return@withContext null

        val cacheKey = buildDirectionalBlurCacheKey(artworkKey, direction, clampedRadiusDp, quality)
        getCachedDirectionalBlurBitmap(cacheKey)?.let { return@withContext it }

        val result = runCatching {
            val working = createMutableWorkingBitmap(source, quality.maxBlurEdgePx)
                ?: return@runCatching null
            val pxRadius = ((clampedRadiusDp / 48f) * 10f).roundToInt().coerceIn(1, 10)
            val passes = when (quality) {
                BackdropQualityTier.PERFORMANCE -> 1
                BackdropQualityTier.BALANCED -> 2
                BackdropQualityTier.HIGH -> 3
            }
            val doHorizontal = direction != BackdropBlurDirection.VERTICAL
            val doVertical = direction != BackdropBlurDirection.HORIZONTAL
            applySeparableDirectionalBoxBlur(
                bitmap = working,
                radius = pxRadius,
                passes = passes,
                horizontal = doHorizontal,
                vertical = doVertical
            )
            working
        }.getOrNull()

        if (result != null && cacheKey.isNotBlank()) {
            synchronized(directionalBlurCache) {
                directionalBlurCache.put(cacheKey, result)
            }
        }
        result
    }

    /**
     * Generates a smooth 256-entry tonal lookup table combining gamma, shadow lift/crush,
     * and highlight boost/recovery without clipping or quantization steps.
     */
    internal fun buildToneCurveLut(
        highlights: Float,
        shadows: Float,
        gamma: Float
    ): IntArray {
        val lut = IntArray(256)
        val invGamma = (1.0f / gamma.coerceIn(0.50f, 2.0f))
        val sh = shadows.coerceIn(-1f, 1f)
        val hl = highlights.coerceIn(-1f, 1f)

        for (i in 0..255) {
            var v = i / 255f
            // Midtone gamma curve
            v = v.pow(invGamma)
            // Shadow weight strongest near 0, smoothly tapering to 0 at highlights
            val shadowWeight = (1f - v) * (1f - v) * (1f - 0.5f * v)
            // Highlight weight strongest near 1, smoothly tapering to 0 at shadows
            val highlightWeight = v * v * (0.5f + 0.5f * v)

            v += sh * 0.28f * shadowWeight
            v += hl * 0.28f * highlightWeight

            lut[i] = (v.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        }
        return lut
    }

    private fun applyToneAndVibranceInPlace(
        pixels: IntArray,
        toneLut: IntArray?,
        vibrance: Float
    ) {
        val vib = vibrance.coerceIn(-1f, 1f)
        val hasVib = abs(vib) > 0.02f
        for (i in pixels.indices) {
            val px = pixels[i]
            val a = px ushr 24
            var r = (px ushr 16) and 0xFF
            var g = (px ushr 8) and 0xFF
            var b = px and 0xFF

            if (toneLut != null) {
                r = toneLut[r]
                g = toneLut[g]
                b = toneLut[b]
            }

            if (hasVib) {
                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val avg = (r + g + b) / 3f
                val sat = if (maxC > 0) (maxC - minC).toFloat() / maxC.toFloat() else 0f
                // Less-saturated pixels receive stronger boost; already vivid pixels stay natural
                val amt = if (vib >= 0f) {
                    vib * 0.72f * (1f - sat)
                } else {
                    vib * 0.65f
                }
                r = (r + (r - avg) * amt).roundToInt().coerceIn(0, 255)
                g = (g + (g - avg) * amt).roundToInt().coerceIn(0, 255)
                b = (b + (b - avg) * amt).roundToInt().coerceIn(0, 255)
            }

            pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    private fun applySharpnessInPlace(pixels: IntArray, w: Int, h: Int, sharpness: Float) {
        val src = pixels.copyOf()
        val amount = if (sharpness >= 0f) sharpness * 1.15f else sharpness * 0.65f
        for (y in 1 until h - 1) {
            val row = y * w
            val rowAbove = (y - 1) * w
            val rowBelow = (y + 1) * w
            for (x in 1 until w - 1) {
                val idx = row + x
                val c = src[idx]
                val n = src[rowAbove + x]
                val s = src[rowBelow + x]
                val l = src[idx - 1]
                val rPx = src[idx + 1]

                val cR = (c ushr 16) and 0xFF
                val cG = (c ushr 8) and 0xFF
                val cB = c and 0xFF

                val avgR = (((n ushr 16) and 0xFF) + ((s ushr 16) and 0xFF) + ((l ushr 16) and 0xFF) + ((rPx ushr 16) and 0xFF)) * 0.25f
                val avgG = (((n ushr 8) and 0xFF) + ((s ushr 8) and 0xFF) + ((l ushr 8) and 0xFF) + ((rPx ushr 8) and 0xFF)) * 0.25f
                val avgB = ((n and 0xFF) + (s and 0xFF) + (l and 0xFF) + (rPx and 0xFF)) * 0.25f

                val outR = (cR + (cR - avgR) * amount).roundToInt().coerceIn(0, 255)
                val outG = (cG + (cG - avgG) * amount).roundToInt().coerceIn(0, 255)
                val outB = (cB + (cB - avgB) * amount).roundToInt().coerceIn(0, 255)
                pixels[idx] = (c and (0xFF shl 24)) or (outR shl 16) or (outG shl 8) or outB
            }
        }
    }

    private fun applyNoiseReductionInPlace(pixels: IntArray, w: Int, h: Int, strength: Float) {
        val src = pixels.copyOf()
        val blend = (strength * 0.72f).coerceIn(0f, 0.78f)
        val inv = 1f - blend
        for (y in 1 until h - 1) {
            val row = y * w
            val rowAbove = (y - 1) * w
            val rowBelow = (y + 1) * w
            for (x in 1 until w - 1) {
                val idx = row + x
                val c = src[idx]
                val cR = (c ushr 16) and 0xFF
                val cG = (c ushr 8) and 0xFF
                val cB = c and 0xFF

                var sumR = cR * 4
                var sumG = cG * 4
                var sumB = cB * 4
                var weightSum = 4

                val neighbors = intArrayOf(
                    src[rowAbove + x],
                    src[rowBelow + x],
                    src[idx - 1],
                    src[idx + 1]
                )
                for (nb in neighbors) {
                    val nbR = (nb ushr 16) and 0xFF
                    val nbG = (nb ushr 8) and 0xFF
                    val nbB = nb and 0xFF
                    // Edge-preserving threshold: preserve strong edges while smoothing flat noisy areas
                    val diff = abs(nbR - cR) + abs(nbG - cG) + abs(nbB - cB)
                    if (diff < 85) {
                        sumR += nbR * 2
                        sumG += nbG * 2
                        sumB += nbB * 2
                        weightSum += 2
                    }
                }
                val smoothR = sumR.toFloat() / weightSum
                val smoothG = sumG.toFloat() / weightSum
                val smoothB = sumB.toFloat() / weightSum

                val outR = (cR * inv + smoothR * blend).roundToInt().coerceIn(0, 255)
                val outG = (cG * inv + smoothG * blend).roundToInt().coerceIn(0, 255)
                val outB = (cB * inv + smoothB * blend).roundToInt().coerceIn(0, 255)
                pixels[idx] = (c and (0xFF shl 24)) or (outR shl 16) or (outG shl 8) or outB
            }
        }
    }

    private fun createMutableWorkingBitmap(source: Bitmap, maxEdge: Int): Bitmap? {
        val longest = max(source.width, source.height)
        val targetW: Int
        val targetH: Int
        if (longest <= maxEdge) {
            targetW = source.width
            targetH = source.height
        } else {
            val scaleFactor = maxEdge.toFloat() / longest.toFloat()
            targetW = (source.width * scaleFactor).roundToInt().coerceAtLeast(8)
            targetH = (source.height * scaleFactor).roundToInt().coerceAtLeast(8)
        }
        val scaled = if (targetW == source.width && targetH == source.height) {
            source.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            val resized = source.scale(targetW, targetH, filter = true)
            if (resized.config == Bitmap.Config.ARGB_8888 && resized.isMutable && resized !== source) {
                resized
            } else {
                val copy = resized.copy(Bitmap.Config.ARGB_8888, true)
                if (resized !== source) resized.recycle()
                copy
            }
        }
        return scaled
    }

    internal fun applySeparableDirectionalBoxBlur(
        bitmap: Bitmap,
        radius: Int,
        passes: Int,
        horizontal: Boolean,
        vertical: Boolean
    ) {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 3 || h < 3 || radius < 1 || (!horizontal && !vertical)) return

        val pixels = IntArray(w * h)
        val temp = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val div = radius * 2 + 1

        repeat(passes.coerceIn(1, 3)) {
            if (horizontal) {
                for (y in 0 until h) {
                    val rowOffset = y * w
                    var rSum = 0
                    var gSum = 0
                    var bSum = 0
                    for (i in -radius..radius) {
                        val px = pixels[rowOffset + i.coerceIn(0, w - 1)]
                        rSum += (px ushr 16) and 0xFF
                        gSum += (px ushr 8) and 0xFF
                        bSum += px and 0xFF
                    }
                    for (x in 0 until w) {
                        temp[rowOffset + x] = (0xFF shl 24) or
                            ((rSum / div) shl 16) or
                            ((gSum / div) shl 8) or
                            (bSum / div)

                        val outPx = pixels[rowOffset + (x - radius).coerceIn(0, w - 1)]
                        val inPx = pixels[rowOffset + (x + radius + 1).coerceIn(0, w - 1)]
                        rSum += ((inPx ushr 16) and 0xFF) - ((outPx ushr 16) and 0xFF)
                        gSum += ((inPx ushr 8) and 0xFF) - ((outPx ushr 8) and 0xFF)
                        bSum += (inPx and 0xFF) - (outPx and 0xFF)
                    }
                }
                if (!vertical) {
                    temp.copyInto(pixels)
                }
            } else {
                pixels.copyInto(temp)
            }

            if (vertical) {
                for (x in 0 until w) {
                    var rSum = 0
                    var gSum = 0
                    var bSum = 0
                    for (i in -radius..radius) {
                        val px = temp[i.coerceIn(0, h - 1) * w + x]
                        rSum += (px ushr 16) and 0xFF
                        gSum += (px ushr 8) and 0xFF
                        bSum += px and 0xFF
                    }
                    for (y in 0 until h) {
                        pixels[y * w + x] = (0xFF shl 24) or
                            ((rSum / div) shl 16) or
                            ((gSum / div) shl 8) or
                            (bSum / div)

                        val outPx = temp[(y - radius).coerceIn(0, h - 1) * w + x]
                        val inPx = temp[(y + radius + 1).coerceIn(0, h - 1) * w + x]
                        rSum += ((inPx ushr 16) and 0xFF) - ((outPx ushr 16) and 0xFF)
                        gSum += ((inPx ushr 8) and 0xFF) - ((outPx ushr 8) and 0xFF)
                        bSum += (inPx and 0xFF) - (outPx and 0xFF)
                    }
                }
            }
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }
}
