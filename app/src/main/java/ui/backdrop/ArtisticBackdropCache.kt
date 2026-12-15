package ui.backdrop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import domain.backdrop.ExtractedBackdropPalette

/**
 * Six harmonized colors derived strictly from the active playing track's extracted album-art
 * palette (plus contrast-safe deep void and luminous accent tones).
 */
internal class HarmonizedArtPalette {
    var deepVoid: Color = Color(0xFF07080D)
    var dominant: Color = Color(0xFF7B4A58)
    var secondary: Color = Color(0xFF2B3552)
    var complementary: Color = Color(0xFF1F4C5A)
    var accent: Color = Color(0xFFD890A8)
    var highlight: Color = Color(0xFFF3D4C8)

    // Pre-computed warm-shifted & cool-shifted derivatives for styles like Fire & Smoke / Frost
    var warmFlame: Color = Color(0xFFE87236)
    var coolMist: Color = Color(0xFF3982B8)

    fun colorAt(index: Int): Color = when (((index % 6) + 6) % 6) {
        0 -> dominant
        1 -> complementary
        2 -> highlight
        3 -> secondary
        4 -> accent
        else -> lerp(dominant, highlight, 0.5f)
    }

    fun updateFrom(
        source: ExtractedBackdropPalette,
        temperature: Float,
        saturation: Float,
        backgroundDarkness: Float,
        isDarkTheme: Boolean
    ) {
        val sat = saturation.coerceIn(0.25f, 1.85f)
        fun tune(c: Color, lift: Float = 0f): Color {
            val lum = c.red * 0.299f + c.green * 0.587f + c.blue * 0.114f
            var r = lum + (c.red - lum) * sat + lift
            var g = lum + (c.green - lum) * sat + lift
            var b = lum + (c.blue - lum) * sat + lift
            if (temperature > 0.01f) {
                r += temperature * 0.14f
                g += temperature * 0.05f
                b -= temperature * 0.10f
            } else if (temperature < -0.01f) {
                r += temperature * 0.10f
                b -= temperature * 0.14f
            }
            if (!isDarkTheme) {
                r = r * 0.78f + 0.18f
                g = g * 0.78f + 0.18f
                b = b * 0.78f + 0.18f
            }
            return Color(
                red = r.coerceIn(0f, 1f),
                green = g.coerceIn(0f, 1f),
                blue = b.coerceIn(0f, 1f),
                alpha = 1f
            )
        }

        val darkFloor = if (isDarkTheme) {
            lerp(Color(0xFF0E1018), Color(0xFF030407), backgroundDarkness.coerceIn(0f, 1f))
        } else {
            lerp(Color(0xFFF6F4F8), Color(0xFFE7E2EC), backgroundDarkness.coerceIn(0f, 1f))
        }

        val tunedDeep = tune(source.deepBase)
        deepVoid = lerp(tunedDeep, darkFloor, if (isDarkTheme) 0.55f + backgroundDarkness * 0.35f else 0.70f)
        dominant = tune(source.dominant, lift = if (isDarkTheme) 0.04f else 0f)
        secondary = tune(source.secondary, lift = if (isDarkTheme) 0.03f else 0f)
        complementary = tune(source.complementary, lift = if (isDarkTheme) 0.04f else 0f)
        highlight = tune(source.highlight, lift = if (isDarkTheme) 0.10f else 0f)
        accent = lerp(dominant, highlight, 0.45f)

        // Blend warm & cool harmonies strictly anchored to the song's palette
        warmFlame = lerp(highlight, Color(0xFFFF7A30), 0.48f)
        coolMist = lerp(complementary, Color(0xFF3DA6D6), 0.45f)
    }
}

/**
 * Reusable zero-allocation drawing cache attached to a single [ArtisticBackdropLayer] instance.
 *
 * Pre-allocates reusable [Path]s, [FloatArray] scratch buffers, [Stroke] styles, and cached
 * unit-radius radial glow [Brush]es (transformed per draw call via `translate` + `scale`) so
 * continuous 60 FPS procedural rendering allocates ZERO Shaders, ZERO Brushes, ZERO Lists,
 * and ZERO Paths per animation frame.
 */
internal class ProceduralBackdropCache {

    val path0 = Path()
    val path1 = Path()
    val path2 = Path()
    val path3 = Path()

    val scratchX = FloatArray(64)
    val scratchY = FloatArray(64)
    val scratchTopY = FloatArray(64)
    val scratchBotY = FloatArray(64)

    // Pre-allocated Stroke objects to eliminate per-frame Stroke allocations
    val hairlineStroke = Stroke(width = 1.25f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val fineStroke = Stroke(width = 2.0f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val mediumStroke = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val boldStroke = Stroke(width = 5.0f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val wideGlowStroke = Stroke(width = 9.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)

    val artPalette = HarmonizedArtPalette()

    // Cached unit-radius (r = 1f at Offset.Zero) radial glow brushes per palette swatch (index 0..5)
    // Plus index 6 = warmFlame glow, index 7 = coolMist glow
    val unitGlowBrushes = Array<Brush>(8) {
        Brush.radialGradient(
            colorStops = arrayOf(0f to Color.White, 1f to Color.Transparent),
            center = Offset.Zero,
            radius = 1f
        )
    }

    // Soft bright-core spark brushes (index 0..5) for stardust, dewdrops, frost glints, notes
    val unitSparkBrushes = Array<Brush>(6) {
        Brush.radialGradient(
            colorStops = arrayOf(0f to Color.White, 1f to Color.Transparent),
            center = Offset.Zero,
            radius = 1f
        )
    }

    // Soft ring-halo brushes (bright edge fading inward and outward) for ripples / blooms / rings
    val unitRingBrushes = Array<Brush>(6) {
        Brush.radialGradient(
            colorStops = arrayOf(0f to Color.Transparent, 0.72f to Color.White, 1f to Color.Transparent),
            center = Offset.Zero,
            radius = 1f
        )
    }

    var cachedBaseBrush: Brush = Brush.verticalGradient(listOf(Color.Black, Color.Black))
        private set
    var cachedVeilBrush: Brush? = null
        private set

    private var lastPaletteSignature: Long = Long.MIN_VALUE
    private var lastBaseSignature: Long = Long.MIN_VALUE
    private var lastVeilSignature: Long = Long.MIN_VALUE

    /**
     * Updates harmonized palette & cached unit shaders ONLY when inputs actually change.
     * During steady 60 FPS animation on the same song, this returns immediately in nanoseconds.
     */
    fun ensurePaletteUpToDate(
        palette: ExtractedBackdropPalette,
        temperature: Float,
        saturation: Float,
        backgroundDarkness: Float,
        backgroundDepth: Float,
        isDarkTheme: Boolean,
        darkOverlayIntensity: Float,
        canvasHeight: Float
    ) {
        val tempQ = (temperature * 50f).toInt()
        val satQ = (saturation * 50f).toInt()
        val darkQ = (backgroundDarkness * 50f).toInt()
        val paletteSig = computePaletteSignature(palette, tempQ, satQ, darkQ, isDarkTheme)

        if (paletteSig != lastPaletteSignature) {
            lastPaletteSignature = paletteSig
            artPalette.updateFrom(palette, temperature, saturation, backgroundDarkness, isDarkTheme)

            for (i in 0 until 6) {
                val c = artPalette.colorAt(i)
                val core = lerp(c, Color.White, if (isDarkTheme) 0.28f else 0.12f)
                unitGlowBrushes[i] = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to core.copy(alpha = 0.95f),
                        0.38f to c.copy(alpha = 0.62f),
                        0.74f to c.copy(alpha = 0.18f),
                        1.0f to Color.Transparent
                    ),
                    center = Offset.Zero,
                    radius = 1f
                )
                unitSparkBrushes[i] = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to Color.White.copy(alpha = 0.96f),
                        0.28f to core.copy(alpha = 0.78f),
                        0.68f to c.copy(alpha = 0.22f),
                        1.0f to Color.Transparent
                    ),
                    center = Offset.Zero,
                    radius = 1f
                )
                unitRingBrushes[i] = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Transparent,
                        0.55f to c.copy(alpha = 0.18f),
                        0.78f to core.copy(alpha = 0.85f),
                        0.92f to c.copy(alpha = 0.35f),
                        1.0f to Color.Transparent
                    ),
                    center = Offset.Zero,
                    radius = 1f
                )
            }
            // Special warm flame & cool mist cached glow shaders
            unitGlowBrushes[6] = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to lerp(artPalette.warmFlame, Color.White, 0.30f).copy(alpha = 0.95f),
                    0.42f to artPalette.warmFlame.copy(alpha = 0.62f),
                    0.78f to artPalette.warmFlame.copy(alpha = 0.16f),
                    1.0f to Color.Transparent
                ),
                center = Offset.Zero,
                radius = 1f
            )
            unitGlowBrushes[7] = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to lerp(artPalette.coolMist, Color.White, 0.22f).copy(alpha = 0.90f),
                    0.44f to artPalette.coolMist.copy(alpha = 0.56f),
                    0.80f to artPalette.coolMist.copy(alpha = 0.14f),
                    1.0f to Color.Transparent
                ),
                center = Offset.Zero,
                radius = 1f
            )
        }

        val depthQ = (backgroundDepth * 40f).toInt()
        val heightQ = (canvasHeight / 16f).toInt()
        val baseSig = paletteSig * 31L + depthQ * 131L + heightQ
        if (baseSig != lastBaseSignature) {
            lastBaseSignature = baseSig
            val topTone = lerp(artPalette.deepVoid, artPalette.secondary, (0.24f + backgroundDepth * 0.22f) * (1f - backgroundDarkness * 0.45f))
            val midTone = artPalette.deepVoid
            val botTone = lerp(artPalette.deepVoid, artPalette.dominant, (0.18f + backgroundDepth * 0.16f) * (1f - backgroundDarkness * 0.40f))
            cachedBaseBrush = Brush.verticalGradient(
                colors = listOf(topTone, midTone, botTone),
                startY = 0f,
                endY = canvasHeight.coerceAtLeast(1f)
            )
        }

        val veilAlpha = ((darkOverlayIntensity * 0.42f + backgroundDarkness * 0.28f)).coerceIn(0f, 0.68f)
        val veilQ = (veilAlpha * 100f).toInt()
        val veilSig = (if (isDarkTheme) 1L else 0L) * 100000L + veilQ * 1000L + heightQ
        if (veilSig != lastVeilSignature) {
            lastVeilSignature = veilSig
            cachedVeilBrush = if (veilAlpha > 0.02f) {
                val veilColor = if (isDarkTheme) Color(0xFF050609) else Color(0xFFF7F5F9)
                Brush.verticalGradient(
                    colors = listOf(
                        veilColor.copy(alpha = veilAlpha * 0.52f),
                        veilColor.copy(alpha = veilAlpha * 0.26f),
                        veilColor.copy(alpha = veilAlpha * 0.80f)
                    ),
                    startY = 0f,
                    endY = canvasHeight.coerceAtLeast(1f)
                )
            } else {
                null
            }
        }
    }

    private fun computePaletteSignature(
        p: ExtractedBackdropPalette,
        tempQ: Int,
        satQ: Int,
        darkQ: Int,
        isDark: Boolean
    ): Long {
        var sig = p.dominant.toArgb().toLong()
        sig = sig * 31L + p.secondary.toArgb().toLong()
        sig = sig * 31L + p.complementary.toArgb().toLong()
        sig = sig * 31L + p.deepBase.toArgb().toLong()
        sig = sig * 31L + p.highlight.toArgb().toLong()
        sig = sig * 31L + tempQ
        sig = sig * 31L + satQ
        sig = sig * 31L + darkQ
        sig = sig * 31L + (if (isDark) 1L else 0L)
        return sig
    }
}

/**
 * Draws a cached unit-radius radial shader stretched to `(rx, ry)` at `(cx, cy)` with ZERO
 * per-frame Shader, Brush, Offset, or Array allocations.
 */
internal fun DrawScope.drawCachedGlowOrb(
    unitBrush: Brush,
    cx: Float,
    cy: Float,
    rx: Float,
    ry: Float = rx,
    alpha: Float = 1f,
    blendMode: BlendMode = BlendMode.SrcOver
) {
    if (alpha <= 0.006f || rx <= 0.5f || ry <= 0.5f) return
    val clampedAlpha = alpha.coerceIn(0f, 1f)
    withTransform({
        translate(left = cx, top = cy)
        scale(scaleX = rx, scaleY = ry, pivot = Offset.Zero)
    }) {
        drawCircle(
            brush = unitBrush,
            radius = 1f,
            center = Offset.Zero,
            alpha = clampedAlpha,
            blendMode = blendMode
        )
    }
}
