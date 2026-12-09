package domain.color

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import com.example.model.Song
import com.example.util.AlbumArtHelper
import data.cache.AlbumColorCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Shared AMOLED-safe dynamic album-art color palette consumed by BOTH
 * Equalizer and Audio Studio (Cinematic 8D & 360 Audio).
 *
 * Preserves pure `#000000` AMOLED background and dark charcoal inactive controls while
 * smoothly adapting active accents, glows, arcs, curves, and subtle card highlights
 * to the currently playing track's album artwork.
 */
@Immutable
data class StudioDynamicColorPalette(
    val primaryAccent: Color,
    val secondaryAccent: Color,
    val supportingAccent: Color,
    val darkSurfaceTint: Color,
    val cardHighlightBorder: Color,
    val highlightColor: Color,
    val limiterAccent: Color,
    val volumeAccent: Color,
    val onPrimaryAccent: Color,
    val onSecondaryAccent: Color,
    val artworkKey: String = DEFAULT_ARTWORK_KEY,
    val isFallback: Boolean = true,
    val isMonochromeSource: Boolean = false
) {
    companion object {
        const val DEFAULT_ARTWORK_KEY = "default"

        val AmoledBackground = Color(0xFF000000)
        val BaseCharcoalCard = Color(0xFF111214)
        val BaseCharcoalBorder = Color(0xFF2B2E36)

        val DefaultPrimary = Color(0xFF7CFF50)
        val DefaultSecondary = Color(0xFF38E8FF)
        val DefaultSupporting = Color(0xFF5CE1E6)
        val DefaultHighlight = Color(0xFFB8FF9E)
        val DefaultLimiter = Color(0xFFFFB547)
        val DefaultVolume = Color(0xFFFF4D5A)

        fun default(): StudioDynamicColorPalette = StudioDynamicColorPalette(
            primaryAccent = DefaultPrimary,
            secondaryAccent = DefaultSecondary,
            supportingAccent = DefaultSupporting,
            darkSurfaceTint = BaseCharcoalCard,
            cardHighlightBorder = Color(0xFF2B3B28),
            highlightColor = DefaultHighlight,
            limiterAccent = DefaultLimiter,
            volumeAccent = DefaultVolume,
            onPrimaryAccent = Color.Black,
            onSecondaryAccent = Color.Black,
            artworkKey = DEFAULT_ARTWORK_KEY,
            isFallback = true,
            isMonochromeSource = false
        )
    }
}

@Immutable
data class StudioDynamicColorState(
    val artworkKey: String = StudioDynamicColorPalette.DEFAULT_ARTWORK_KEY,
    val palette: StudioDynamicColorPalette = StudioDynamicColorPalette.default(),
    val isLoading: Boolean = false,
    val isFromCache: Boolean = false
)

/**
 * Pure deterministic AMOLED contrast palette generator.
 * Converts an extracted [AlbumArtPalette] into a balanced, WCAG-compliant dark-studio
 * palette with guaranteed readability against `#000000` and `#111214`, safe monochrome
 * handling, and clear hue separation between primary, secondary, and supporting roles.
 */
object StudioDynamicColorGenerator {
    private const val MIN_ACCENT_CONTRAST_ON_CARD = 5.0
    private val AMOLED_BG_ARGB = StudioDynamicColorPalette.AmoledBackground.toArgb()
    private val CARD_BG_ARGB = StudioDynamicColorPalette.BaseCharcoalCard.toArgb()
    private val BASE_BORDER_ARGB = StudioDynamicColorPalette.BaseCharcoalBorder.toArgb()

    fun fromAlbumArtPalette(raw: AlbumArtPalette?): StudioDynamicColorPalette {
        if (raw == null || raw.artworkIdentifier == StudioDynamicColorPalette.DEFAULT_ARTWORK_KEY) {
            return StudioDynamicColorPalette.default()
        }

        if (raw.isMonochrome || isEffectivelyAchromatic(raw)) {
            return buildMonochromeStudioPalette(raw.artworkIdentifier)
        }

        // 1. Primary accent from vibrant/dominant swatch, contrast-tuned for AMOLED dark console
        val rawPrimary = chooseBestChromaticSeed(
            candidates = listOf(raw.vibrantColor, raw.lightVibrantColor, raw.dominantColor, raw.mutedColor),
            fallback = StudioDynamicColorPalette.DefaultPrimary
        )
        val primary = tuneAccentForAmoled(
            seed = rawPrimary,
            minSaturation = 0.56f,
            maxSaturation = 0.94f,
            targetLightness = 0.64f,
            minContrastOnCard = MIN_ACCENT_CONTRAST_ON_CARD
        )
        val primaryHsl = toHsl(primary)

        // 2. Secondary accent (Dynamic Mode, Filter, 360 Audio) — enforce >= 35° hue separation
        val rawSecondaryCandidate = chooseHueSeparatedSeed(
            candidates = listOf(raw.tertiaryColor, raw.lightVibrantColor, raw.mutedColor, raw.dominantColor),
            avoidHue = primaryHsl[0],
            minHueDistance = 35f,
            fallbackHueShift = 48f,
            baseHsl = primaryHsl
        )
        val secondary = tuneAccentForAmoled(
            seed = rawSecondaryCandidate,
            minSaturation = 0.54f,
            maxSaturation = 0.92f,
            targetLightness = 0.66f,
            minContrastOnCard = MIN_ACCENT_CONTRAST_ON_CARD
        )
        val secondaryHsl = toHsl(secondary)

        // 3. Supporting accent (AutoEq, Reverb/Spatial) — harmonious intermediate/triadic accent
        val rawSupportingCandidate = chooseHueSeparatedSeed(
            candidates = listOf(raw.lightVibrantColor, raw.mutedColor, raw.tertiaryColor),
            avoidHue = primaryHsl[0],
            minHueDistance = 24f,
            secondAvoidHue = secondaryHsl[0],
            secondMinDistance = 18f,
            fallbackHueShift = -36f,
            baseHsl = primaryHsl
        )
        val supporting = tuneAccentForAmoled(
            seed = rawSupportingCandidate,
            minSaturation = 0.48f,
            maxSaturation = 0.86f,
            targetLightness = 0.68f,
            minContrastOnCard = MIN_ACCENT_CONTRAST_ON_CARD
        )

        // 4. Highlight color (slider glow, visualizer halo, active specular)
        val highlight = buildHighlightColor(primary)

        // 5. Background-compatible subtle dark card surface tint (~11% artwork tint over #111214)
        val darkSeed = raw.darkMutedColor.takeIf { it != Color.Transparent } ?: raw.dominantColor
        val darkSurfaceTint = buildDarkSurfaceTint(darkSeed, primaryHsl[0])
        val cardHighlightBorder = buildCardHighlightBorder(primary)

        // 6. Harmonized warm limiter & volume accents (anchored in warm amber/coral ranges for audio clarity)
        val limiterAccent = tuneHarmonizedWarmAccent(
            baseHue = 38f,
            sourceHue = primaryHsl[0],
            pullRatio = 0.16f,
            saturation = 0.88f,
            lightness = 0.64f
        )
        val volumeAccent = tuneHarmonizedWarmAccent(
            baseHue = 354f,
            sourceHue = primaryHsl[0],
            pullRatio = 0.14f,
            saturation = 0.86f,
            lightness = 0.63f
        )

        return StudioDynamicColorPalette(
            primaryAccent = primary,
            secondaryAccent = secondary,
            supportingAccent = supporting,
            darkSurfaceTint = darkSurfaceTint,
            cardHighlightBorder = cardHighlightBorder,
            highlightColor = highlight,
            limiterAccent = limiterAccent,
            volumeAccent = volumeAccent,
            onPrimaryAccent = bestOnColor(primary),
            onSecondaryAccent = bestOnColor(secondary),
            artworkKey = raw.artworkIdentifier,
            isFallback = false,
            isMonochromeSource = false
        )
    }

    /**
     * Refined high-contrast cool platinum-studio palette for monochrome / B&W / pure white /
     * pure black / neutral grey album art — crisp & luminous on AMOLED without muddy grey.
     */
    private fun buildMonochromeStudioPalette(artworkKey: String): StudioDynamicColorPalette {
        val primary = Color(0xFFD6E6F5)       // Crisp cool silver-ice (contrast > 13:1 on #111214)
        val secondary = Color(0xFF7FD4FF)     // Subtle studio ice-cyan for 360 / Dynamic distinction
        val supporting = Color(0xFFA8C5E2)    // Cool studio steel-blue for AutoEq / Reverb
        val highlight = Color(0xFFF0F7FF)
        val darkTint = Color(0xFF14171B)
        val borderTint = Color(0xFF343C47)
        val limiter = Color(0xFFFFC066)
        val volume = Color(0xFFFF6B78)

        return StudioDynamicColorPalette(
            primaryAccent = primary,
            secondaryAccent = secondary,
            supportingAccent = supporting,
            darkSurfaceTint = darkTint,
            cardHighlightBorder = borderTint,
            highlightColor = highlight,
            limiterAccent = limiter,
            volumeAccent = volume,
            onPrimaryAccent = bestOnColor(primary),
            onSecondaryAccent = bestOnColor(secondary),
            artworkKey = artworkKey,
            isFallback = false,
            isMonochromeSource = true
        )
    }

    private fun isEffectivelyAchromatic(raw: AlbumArtPalette): Boolean {
        val candidates = listOf(raw.vibrantColor, raw.dominantColor, raw.lightVibrantColor, raw.mutedColor)
        return candidates.all { color ->
            val hsl = toHsl(color)
            hsl[1] < 0.14f || hsl[2] <= 0.04f || hsl[2] >= 0.96f
        }
    }

    private fun chooseBestChromaticSeed(candidates: List<Color>, fallback: Color): Color {
        var best = fallback
        var bestScore = -1f
        for (c in candidates) {
            val hsl = toHsl(c)
            // Prefer vibrant, non-muddy chromatic candidates
            val satScore = hsl[1]
            val lightScore = 1f - abs(hsl[2] - 0.52f)
            val score = satScore * 1.4f + lightScore * 0.6f
            if (hsl[1] >= 0.16f && score > bestScore) {
                bestScore = score
                best = c
            }
        }
        return best
    }

    private fun chooseHueSeparatedSeed(
        candidates: List<Color>,
        avoidHue: Float,
        minHueDistance: Float,
        secondAvoidHue: Float? = null,
        secondMinDistance: Float = 0f,
        fallbackHueShift: Float,
        baseHsl: FloatArray
    ): Color {
        for (c in candidates) {
            val hsl = toHsl(c)
            if (hsl[1] < 0.18f) continue
            val d1 = circularHueDistance(hsl[0], avoidHue)
            val d2 = if (secondAvoidHue != null) circularHueDistance(hsl[0], secondAvoidHue) else 180f
            if (d1 >= minHueDistance && d2 >= secondMinDistance) {
                return c
            }
        }
        val shiftedHue = ((baseHsl[0] + fallbackHueShift) % 360f + 360f) % 360f
        return Color(ColorUtils.HSLToColor(floatArrayOf(shiftedHue, baseHsl[1].coerceIn(0.60f, 0.88f), 0.64f)))
    }

    internal fun tuneAccentForAmoled(
        seed: Color,
        minSaturation: Float,
        maxSaturation: Float,
        targetLightness: Float,
        minContrastOnCard: Double
    ): Color {
        val hsl = toHsl(seed)
        hsl[1] = hsl[1].coerceIn(minSaturation, maxSaturation)
        hsl[2] = hsl[2].coerceIn(0.54f, 0.76f)
        // Blend lightly toward targetLightness for visual consistency across songs
        hsl[2] = (hsl[2] * 0.55f + targetLightness * 0.45f).coerceIn(0.54f, 0.78f)

        var argb = ColorUtils.HSLToColor(hsl)
        var attempts = 0
        while (attempts < 18 &&
            (ColorUtils.calculateContrast(argb, CARD_BG_ARGB) < minContrastOnCard ||
                ColorUtils.calculateContrast(argb, AMOLED_BG_ARGB) < minContrastOnCard + 0.5)
        ) {
            hsl[2] = (hsl[2] + 0.03f).coerceAtMost(0.86f)
            // Slightly relax saturation only when approaching high lightness so deep blues stay vibrant & legible
            if (hsl[2] > 0.74f) {
                hsl[1] = (hsl[1] - 0.02f).coerceAtLeast(0.45f)
            }
            argb = ColorUtils.HSLToColor(hsl)
            attempts++
        }
        return Color(argb)
    }

    private fun buildHighlightColor(primary: Color): Color {
        val hsl = toHsl(primary)
        hsl[2] = (hsl[2] + 0.14f).coerceIn(0.74f, 0.88f)
        hsl[1] = (hsl[1] * 0.92f).coerceIn(0.50f, 0.95f)
        return Color(ColorUtils.HSLToColor(hsl))
    }

    private fun buildDarkSurfaceTint(darkSeed: Color, fallbackHue: Float): Color {
        val hsl = toHsl(darkSeed)
        val hue = if (hsl[1] >= 0.12f) hsl[0] else fallbackHue
        val tintedArgb = ColorUtils.HSLToColor(floatArrayOf(hue, 0.36f, 0.12f))
        // Subtle 22% blend into #111214 keeps cards AMOLED-dark & text contrast > 12:1
        return Color(ColorUtils.blendARGB(CARD_BG_ARGB, tintedArgb, 0.22f))
    }

    private fun buildCardHighlightBorder(primary: Color): Color {
        return Color(ColorUtils.blendARGB(BASE_BORDER_ARGB, primary.toArgb(), 0.28f))
    }

    private fun tuneHarmonizedWarmAccent(
        baseHue: Float,
        sourceHue: Float,
        pullRatio: Float,
        saturation: Float,
        lightness: Float
    ): Color {
        val delta = signedCircularHueDelta(baseHue, sourceHue)
        val shifted = ((baseHue + delta * pullRatio) % 360f + 360f) % 360f
        val candidate = Color(ColorUtils.HSLToColor(floatArrayOf(shifted, saturation, lightness)))
        return tuneAccentForAmoled(
            seed = candidate,
            minSaturation = 0.72f,
            maxSaturation = 0.94f,
            targetLightness = lightness,
            minContrastOnCard = MIN_ACCENT_CONTRAST_ON_CARD
        )
    }

    internal fun bestOnColor(background: Color): Color {
        val bgArgb = background.toArgb()
        val blackContrast = ColorUtils.calculateContrast(android.graphics.Color.BLACK, bgArgb)
        val whiteContrast = ColorUtils.calculateContrast(android.graphics.Color.WHITE, bgArgb)
        return if (blackContrast >= whiteContrast) Color.Black else Color.White
    }

    internal fun circularHueDistance(h1: Float, h2: Float): Float {
        val d = abs(h1 - h2) % 360f
        return if (d > 180f) 360f - d else d
    }

    private fun signedCircularHueDelta(fromHue: Float, toHue: Float): Float {
        var delta = (toHue - fromHue) % 360f
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f
        return delta
    }

    private fun toHsl(color: Color): FloatArray {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(color.toArgb(), hsl)
        return hsl
    }
}

/**
 * Single shared repository for Equalizer and Audio Studio dynamic album-art colors.
 *
 * Reuses MAYUR's existing [AlbumArtHelper], [AlbumColorCache], and [AlbumArtColorExtractor]
 * without triggering unnecessary network requests or duplicating extraction pipelines.
 */
object StudioDynamicColorRepository {
    private const val TAG = "StudioDynamicColorRepo"
    private const val MAX_STUDIO_CACHE_SIZE = 120

    private val studioPaletteCache = object : LruCache<String, StudioDynamicColorPalette>(MAX_STUDIO_CACHE_SIZE) {}

    /**
     * Builds a stable artwork identity key so tracks sharing an album or artwork URL
     * hit the exact same cached palette with zero redundant extraction.
     */
    fun buildArtworkKey(song: Song?): String {
        if (song == null || song.isDemoTrack) return StudioDynamicColorPalette.DEFAULT_ARTWORK_KEY
        val url = song.artworkUrl?.trim()
        if (!url.isNullOrEmpty()) return "art_url_$url"
        if (song.albumId > 0L) return "art_album_${song.albumId}"
        return "art_song_${song.id}"
    }

    private fun buildLegacyAlbumColorCacheKey(song: Song): String = "song_${song.id}_${song.albumId}"

    fun getCachedPalette(artworkKey: String): StudioDynamicColorPalette? {
        if (artworkKey == StudioDynamicColorPalette.DEFAULT_ARTWORK_KEY) {
            return StudioDynamicColorPalette.default()
        }
        return synchronized(studioPaletteCache) {
            studioPaletteCache.get(artworkKey)
        }
    }

    private fun putCachedPalette(artworkKey: String, palette: StudioDynamicColorPalette) {
        if (artworkKey == StudioDynamicColorPalette.DEFAULT_ARTWORK_KEY) return
        synchronized(studioPaletteCache) {
            studioPaletteCache.put(artworkKey, palette)
        }
    }

    /**
     * Deterministic synchronous extraction from an already-loaded [Bitmap] (with cache lookup).
     * Never recycles the caller's [bitmap]; [AlbumArtColorExtractor] recycles its own downsampled copy.
     */
    suspend fun extractFromBitmap(bitmap: Bitmap?, artworkKey: String): StudioDynamicColorPalette {
        if (artworkKey == StudioDynamicColorPalette.DEFAULT_ARTWORK_KEY || bitmap == null || bitmap.isRecycled) {
            return StudioDynamicColorPalette.default()
        }
        getCachedPalette(artworkKey)?.let { return it }

        val rawPalette = AlbumColorCache.get(artworkKey)
            ?: AlbumArtColorExtractor.extractPalette(bitmap, artworkKey)
        val studioPalette = StudioDynamicColorGenerator.fromAlbumArtPalette(rawPalette)
        putCachedPalette(artworkKey, studioPalette)
        return studioPalette
    }

    /**
     * Resolves the AMOLED studio dynamic palette for [song] off the main thread.
     * Checks:
     * 1. [studioPaletteCache] (O(1) instant hit)
     * 2. Shared [AlbumColorCache] (O(1) reuse of already-extracted player/home palette, zero bitmap load)
     * 3. Existing [AlbumArtHelper.loadAlbumArt] (memory LRU + deduplicated load) -> [AlbumArtColorExtractor]
     * Falls back cleanly to [StudioDynamicColorPalette.default] when artwork is missing/invalid.
     */
    suspend fun resolveForSong(context: Context, song: Song?): StudioDynamicColorState {
        val artworkKey = buildArtworkKey(song)
        if (song == null || artworkKey == StudioDynamicColorPalette.DEFAULT_ARTWORK_KEY) {
            return StudioDynamicColorState(
                artworkKey = StudioDynamicColorPalette.DEFAULT_ARTWORK_KEY,
                palette = StudioDynamicColorPalette.default(),
                isLoading = false,
                isFromCache = true
            )
        }

        // 1. Fast path: derived studio palette cache
        getCachedPalette(artworkKey)?.let { cached ->
            return StudioDynamicColorState(
                artworkKey = artworkKey,
                palette = cached,
                isLoading = false,
                isFromCache = true
            )
        }

        // 2. Shared AlbumColorCache hit (e.g. already extracted by Home/Player Dynamic Theme)
        val legacyKey = buildLegacyAlbumColorCacheKey(song)
        val cachedRaw = AlbumColorCache.get(artworkKey) ?: AlbumColorCache.get(legacyKey)
        if (cachedRaw != null) {
            val derived = withContext(Dispatchers.Default) {
                StudioDynamicColorGenerator.fromAlbumArtPalette(
                    cachedRaw.copy(artworkIdentifier = artworkKey)
                )
            }
            putCachedPalette(artworkKey, derived)
            return StudioDynamicColorState(
                artworkKey = artworkKey,
                palette = derived,
                isLoading = false,
                isFromCache = true
            )
        }

        // 3. Load from existing AlbumArtHelper cache/source without duplicating networking
        return try {
            val bitmap = withContext(Dispatchers.IO) {
                AlbumArtHelper.loadAlbumArt(context, song)
            }
            if (bitmap == null || bitmap.isRecycled) {
                StudioDynamicColorState(
                    artworkKey = artworkKey,
                    palette = StudioDynamicColorPalette.default(),
                    isLoading = false,
                    isFromCache = false
                )
            } else {
                val derived = withContext(Dispatchers.Default) {
                    val raw = AlbumArtColorExtractor.extractPalette(bitmap, artworkKey)
                    AlbumColorCache.put(legacyKey, raw)
                    StudioDynamicColorGenerator.fromAlbumArtPalette(raw)
                }
                putCachedPalette(artworkKey, derived)
                StudioDynamicColorState(
                    artworkKey = artworkKey,
                    palette = derived,
                    isLoading = false,
                    isFromCache = false
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w(TAG, "Dynamic studio color extraction failed for $artworkKey, using default palette", t)
            StudioDynamicColorState(
                artworkKey = artworkKey,
                palette = StudioDynamicColorPalette.default(),
                isLoading = false,
                isFromCache = false
            )
        }
    }

    fun clearCache() {
        synchronized(studioPaletteCache) {
            studioPaletteCache.evictAll()
        }
    }
}
