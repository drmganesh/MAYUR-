package domain.backdrop

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.scale
import domain.color.AlbumArtColorExtractor
import domain.color.AlbumArtPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Extracts and caches backdrop-ready color palettes and lightweight downsampled blurred bitmaps
 * from album artwork. Reuses MAYUR's [AlbumArtColorExtractor] and LRU cache to avoid redundant
 * bitmap quantization or repeated decoding.
 */
object AlbumArtPaletteExtractor {

    private const val MAX_BLUR_SOURCE_DIMENSION = 112
    private const val MAX_DISPLAY_ARTWORK_DIMENSION = 512
    private const val PALETTE_CACHE_MAX_ENTRIES = 160
    private const val DISPLAY_CACHE_MAX_ENTRIES = 4
    private const val BLUR_CACHE_MAX_ENTRIES = 8

    private val backdropPaletteCache = object : LruCache<String, ExtractedBackdropPalette>(PALETTE_CACHE_MAX_ENTRIES) {}

    // Separate bounded caches for processed backdrop bitmaps (distinct from AlbumArtHelper originals).
    // Deliberately avoids manual Bitmap.recycle() on eviction so in-flight Compose crossfades never touch recycled memory.
    private val processedDisplayCache = object : LruCache<String, Bitmap>(DISPLAY_CACHE_MAX_ENTRIES) {}
    private val processedBlurCache = object : LruCache<String, Bitmap>(BLUR_CACHE_MAX_ENTRIES) {}

    fun getCachedPalette(artworkKey: String): ExtractedBackdropPalette? {
        if (artworkKey.isBlank()) return null
        return synchronized(backdropPaletteCache) {
            backdropPaletteCache.get(artworkKey)
        }
    }

    fun getCachedProcessedDisplayBitmap(artworkKey: String): Bitmap? {
        if (artworkKey.isBlank()) return null
        return synchronized(processedDisplayCache) {
            processedDisplayCache.get(artworkKey)?.takeIf { !it.isRecycled }
        }
    }

    fun getCachedProcessedBlurredBitmap(artworkKey: String): Bitmap? {
        if (artworkKey.isBlank()) return null
        return synchronized(processedBlurCache) {
            processedBlurCache.get(artworkKey)?.takeIf { !it.isRecycled }
        }
    }

    fun clearCache() {
        synchronized(backdropPaletteCache) {
            backdropPaletteCache.evictAll()
        }
        synchronized(processedDisplayCache) {
            processedDisplayCache.evictAll()
        }
        synchronized(processedBlurCache) {
            processedBlurCache.evictAll()
        }
    }

    /**
     * Extracts (or returns cached) [ExtractedBackdropPalette] from [bitmap].
     * Safe for null, recycled, monochrome, transparent, or low-quality bitmaps.
     */
    suspend fun extractFromBitmap(
        bitmap: Bitmap?,
        artworkKey: String
    ): ExtractedBackdropPalette = withContext(Dispatchers.Default) {
        if (artworkKey.isNotBlank()) {
            getCachedPalette(artworkKey)?.let { return@withContext it }
        }
        if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return@withContext ExtractedBackdropPalette.default(artworkKey.ifBlank { "fallback" })
        }
        val raw = AlbumArtColorExtractor.extractPalette(bitmap, artworkKey)
        val extracted = fromRawAlbumArtPalette(raw, artworkKey)
        if (artworkKey.isNotBlank()) {
            synchronized(backdropPaletteCache) {
                backdropPaletteCache.put(artworkKey, extracted)
            }
        }
        extracted
    }

    /**
     * Converts MAYUR's raw [AlbumArtPalette] into a visually balanced [ExtractedBackdropPalette]
     * with controlled saturation and luminance so backdrop layers stay rich without washing out UI text.
     */
    fun fromRawAlbumArtPalette(
        raw: AlbumArtPalette,
        artworkKey: String = raw.artworkIdentifier
    ): ExtractedBackdropPalette {
        if (raw.isMonochrome) {
            val monoDom = clampForBackdrop(raw.dominantColor, minSat = 0.04f, maxSat = 0.18f, minLum = 0.16f, maxLum = 0.34f)
            val monoSec = clampForBackdrop(raw.mutedColor, minSat = 0.04f, maxSat = 0.16f, minLum = 0.10f, maxLum = 0.24f)
            val monoComp = clampForBackdrop(raw.lightMutedColor, minSat = 0.05f, maxSat = 0.22f, minLum = 0.26f, maxLum = 0.44f)
            val deep = darken(monoSec, 0.56f)
            val hi = lighten(monoComp, 0.22f)
            return ExtractedBackdropPalette(
                dominant = monoDom,
                secondary = monoSec,
                complementary = monoComp,
                deepBase = deep,
                highlight = hi,
                artworkKey = artworkKey,
                isFallback = false,
                isMonochrome = true
            )
        }

        val dominant = clampForBackdrop(
            source = raw.vibrantColor,
            minSat = 0.32f,
            maxSat = 0.78f,
            minLum = 0.24f,
            maxLum = 0.54f
        )

        val secondarySource = if (hueDistance(raw.dominantColor, raw.vibrantColor) >= 20f) {
            raw.darkVibrantColor
        } else {
            raw.mutedColor
        }
        val secondary = clampForBackdrop(
            source = secondarySource,
            minSat = 0.24f,
            maxSat = 0.68f,
            minLum = 0.14f,
            maxLum = 0.38f
        )

        val complementarySource = if (hueDistance(raw.tertiaryColor, dominant) >= 26f) {
            raw.tertiaryColor
        } else {
            rotateHue(dominant, 42f)
        }
        val complementary = clampForBackdrop(
            source = complementarySource,
            minSat = 0.30f,
            maxSat = 0.76f,
            minLum = 0.24f,
            maxLum = 0.52f
        )

        val deepBase = clampForBackdrop(
            source = raw.darkMutedColor,
            minSat = 0.16f,
            maxSat = 0.48f,
            minLum = 0.05f,
            maxLum = 0.14f
        )

        val highlight = clampForBackdrop(
            source = raw.lightVibrantColor,
            minSat = 0.34f,
            maxSat = 0.82f,
            minLum = 0.46f,
            maxLum = 0.72f
        )

        return ExtractedBackdropPalette(
            dominant = dominant,
            secondary = secondary,
            complementary = complementary,
            deepBase = deepBase,
            highlight = highlight,
            artworkKey = artworkKey,
            isFallback = false,
            isMonochrome = false
        )
    }

    /**
     * Produces a crisp, memory-safe downsampled bitmap (max 512px on the longest edge, ~1 MB ARGB_8888)
     * for rendering the actual playing album art directly as the full-app backdrop without retaining
     * unnecessarily large full-resolution bitmaps in memory.
     */
    suspend fun createDownsampledDisplayBitmap(
        source: Bitmap?,
        maxEdge: Int = MAX_DISPLAY_ARTWORK_DIMENSION
    ): Bitmap? = withContext(Dispatchers.Default) {
        if (source == null || source.isRecycled || source.width <= 0 || source.height <= 0) {
            return@withContext null
        }
        runCatching {
            val longest = maxOf(source.width, source.height)
            val targetW: Int
            val targetH: Int
            if (longest <= maxEdge) {
                targetW = source.width
                targetH = source.height
            } else {
                val scaleFactor = maxEdge.toFloat() / longest.toFloat()
                targetW = (source.width * scaleFactor).toInt().coerceAtLeast(16)
                targetH = (source.height * scaleFactor).toInt().coerceAtLeast(16)
            }
            val scaled = if (targetW == source.width && targetH == source.height) {
                source.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                val resized = source.scale(targetW, targetH, filter = true)
                if (resized.config == Bitmap.Config.ARGB_8888 && resized !== source) {
                    resized
                } else {
                    val copy = resized.copy(Bitmap.Config.ARGB_8888, false)
                    if (resized !== source) resized.recycle()
                    copy
                }
            }
            scaled
        }.getOrNull()
    }

    /**
     * Returns cached or newly processed (displayBitmap, blurredBitmap) pair for [artworkKey],
     * stored in bounded backdrop caches separate from original artwork caches.
     */
    suspend fun getOrCreateProcessedArtwork(
        source: Bitmap?,
        artworkKey: String
    ): Pair<Bitmap?, Bitmap?> = withContext(Dispatchers.Default) {
        val cachedDisplay = getCachedProcessedDisplayBitmap(artworkKey)
        val cachedBlur = getCachedProcessedBlurredBitmap(artworkKey)
        if (cachedDisplay != null && cachedBlur != null) {
            return@withContext cachedDisplay to cachedBlur
        }
        if (source == null || source.isRecycled || source.width <= 0 || source.height <= 0) {
            return@withContext cachedDisplay to cachedBlur
        }
        val display = cachedDisplay ?: createDownsampledDisplayBitmap(source)
        val blur = cachedBlur ?: createDownsampledBlurredBitmap(display ?: source)
        if (artworkKey.isNotBlank()) {
            if (display != null) {
                synchronized(processedDisplayCache) {
                    processedDisplayCache.put(artworkKey, display)
                }
            }
            if (blur != null) {
                synchronized(processedBlurCache) {
                    processedBlurCache.put(artworkKey, blur)
                }
            }
        }
        display to blur
    }

    /**
     * Produces a lightweight downsampled and softly pre-blurred bitmap (max 112px on the longest edge,
     * ~50 KB RAM) suitable for smooth Blurred/Frosted Album Art backdrops on Android 8.0 (API 26) and newer.
     * Never mutates or recycles the caller's [source] bitmap.
     */
    suspend fun createDownsampledBlurredBitmap(
        source: Bitmap?,
        blurPasses: Int = 2
    ): Bitmap? = withContext(Dispatchers.Default) {
        if (source == null || source.isRecycled || source.width <= 0 || source.height <= 0) {
            return@withContext null
        }
        runCatching {
            val ratio = source.width.toFloat() / source.height.toFloat().coerceAtLeast(1f)
            val targetW: Int
            val targetH: Int
            if (ratio >= 1f) {
                targetW = MAX_BLUR_SOURCE_DIMENSION.coerceAtMost(source.width)
                targetH = (targetW / ratio).toInt().coerceAtLeast(8)
            } else {
                targetH = MAX_BLUR_SOURCE_DIMENSION.coerceAtMost(source.height)
                targetW = (targetH * ratio).toInt().coerceAtLeast(8)
            }

            val scaled = source.scale(targetW, targetH, filter = true)
            val argb = if (scaled.config == Bitmap.Config.ARGB_8888 && scaled.isMutable) {
                scaled
            } else {
                val copy = scaled.copy(Bitmap.Config.ARGB_8888, true)
                if (scaled !== source) scaled.recycle()
                copy ?: return@runCatching null
            }

            applyFastBoxBlur(argb, radius = 5, passes = blurPasses.coerceIn(1, 3))
            argb
        }.getOrNull()
    }

    /**
     * Fast separable box blur operating purely in Kotlin on a tiny downsampled bitmap (~112x112).
     * Runs in ~1-3ms off the main thread and works identically on Android 8.0+ without RenderScript.
     */
    internal fun applyFastBoxBlur(bitmap: Bitmap, radius: Int, passes: Int) {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 3 || h < 3 || radius < 1) return

        val pixels = IntArray(w * h)
        val temp = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val div = radius * 2 + 1

        repeat(passes) {
            // Horizontal pass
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

                    val removeIdx = (x - radius).coerceIn(0, w - 1)
                    val addIdx = (x + radius + 1).coerceIn(0, w - 1)
                    val outPx = pixels[rowOffset + removeIdx]
                    val inPx = pixels[rowOffset + addIdx]
                    rSum += ((inPx ushr 16) and 0xFF) - ((outPx ushr 16) and 0xFF)
                    gSum += ((inPx ushr 8) and 0xFF) - ((outPx ushr 8) and 0xFF)
                    bSum += (inPx and 0xFF) - (outPx and 0xFF)
                }
            }
            // Vertical pass
            for (x in 0 until w) {
                var rSum = 0
                var gSum = 0
                var bSum = 0
                for (i in -radius..radius) {
                    val py = i.coerceIn(0, h - 1)
                    val px = temp[py * w + x]
                    rSum += (px ushr 16) and 0xFF
                    gSum += (px ushr 8) and 0xFF
                    bSum += px and 0xFF
                }
                for (y in 0 until h) {
                    pixels[y * w + x] = (0xFF shl 24) or
                        ((rSum / div) shl 16) or
                        ((gSum / div) shl 8) or
                        (bSum / div)

                    val removeY = (y - radius).coerceIn(0, h - 1)
                    val addY = (y + radius + 1).coerceIn(0, h - 1)
                    val outPx = temp[removeY * w + x]
                    val inPx = temp[addY * w + x]
                    rSum += ((inPx ushr 16) and 0xFF) - ((outPx ushr 16) and 0xFF)
                    gSum += ((inPx ushr 8) and 0xFF) - ((outPx ushr 8) and 0xFF)
                    bSum += (inPx and 0xFF) - (outPx and 0xFF)
                }
            }
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun clampForBackdrop(
        source: Color,
        minSat: Float,
        maxSat: Float,
        minLum: Float,
        maxLum: Float
    ): Color {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(toArgb(source), hsl)
        hsl[1] = hsl[1].coerceIn(minSat, maxSat)
        hsl[2] = hsl[2].coerceIn(minLum, maxLum)
        return Color(ColorUtils.HSLToColor(hsl))
    }

    private fun hueDistance(a: Color, b: Color): Float {
        val hslA = FloatArray(3)
        val hslB = FloatArray(3)
        ColorUtils.colorToHSL(toArgb(a), hslA)
        ColorUtils.colorToHSL(toArgb(b), hslB)
        val diff = abs(hslA[0] - hslB[0])
        return minOf(diff, 360f - diff)
    }

    private fun rotateHue(source: Color, degrees: Float): Color {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(toArgb(source), hsl)
        hsl[0] = (hsl[0] + degrees + 360f) % 360f
        return Color(ColorUtils.HSLToColor(hsl))
    }

    private fun darken(color: Color, factor: Float): Color = Color(
        red = (color.red * (1f - factor)).coerceIn(0f, 1f),
        green = (color.green * (1f - factor)).coerceIn(0f, 1f),
        blue = (color.blue * (1f - factor)).coerceIn(0f, 1f),
        alpha = 1f
    )

    private fun lighten(color: Color, factor: Float): Color = Color(
        red = (color.red + (1f - color.red) * factor).coerceIn(0f, 1f),
        green = (color.green + (1f - color.green) * factor).coerceIn(0f, 1f),
        blue = (color.blue + (1f - color.blue) * factor).coerceIn(0f, 1f),
        alpha = 1f
    )

    private fun toArgb(color: Color): Int = android.graphics.Color.argb(
        (color.alpha * 255f).toInt().coerceIn(0, 255),
        (color.red * 255f).toInt().coerceIn(0, 255),
        (color.green * 255f).toInt().coerceIn(0, 255),
        (color.blue * 255f).toInt().coerceIn(0, 255)
    )
}
