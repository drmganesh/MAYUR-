package domain.recap

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Deterministic visual identity generator for MAYUR 2026 Music Recap.
 *
 * Derives palette, pattern motif, and particle density from the user's real listening
 * signature and (when available) extracted album artwork color swatches.
 * Guarantees strong readable contrast and identical styling on every revisit.
 */
object Recap2026DesignGenerator {

    private data class MoodPalettePreset(
        val primary: Long,
        val secondary: Long,
        val accent: Long
    )

    private val curatedPalettes = listOf(
        MoodPalettePreset(0xFF102145L, 0xFF284D7FL, 0xFFFFC857L), // Midnight Gold
        MoodPalettePreset(0xFF1D1538L, 0xFF472C72L, 0xFF63E2C6L), // Aurora Teal
        MoodPalettePreset(0xFF2C1320L, 0xFF6A2A43L, 0xFFFF9B71L), // Velvet Ember
        MoodPalettePreset(0xFF0E2930L, 0xFF1B5763L, 0xFFF4D35EL), // Peacock Horizon
        MoodPalettePreset(0xFF1B2432L, 0xFF3A4E6CL, 0xFFA5B4FCL), // Slate Nocturne
        MoodPalettePreset(0xFF251E12L, 0xFF5A431FL, 0xFF8BE9FDL)  // Brass & Cyan
    )

    fun generate(
        signatureHex: String,
        personalityId: String,
        topGenreLabel: String?,
        artworkDominantArgb: Long? = null,
        artworkVibrantArgb: Long? = null
    ): RecapVisualIdentity {
        val seed = parseSeed(signatureHex)
        val hasArtColors = artworkDominantArgb != null && artworkDominantArgb != 0L

        val basePreset = pickBasePalette(personalityId, topGenreLabel, seed)
        val primaryRaw = if (hasArtColors) artworkDominantArgb!! else basePreset.primary
        val accentRaw = when {
            artworkVibrantArgb != null && artworkVibrantArgb != 0L -> artworkVibrantArgb
            hasArtColors -> shiftAccentFromPrimary(primaryRaw, basePreset.accent)
            else -> basePreset.accent
        }

        val deepSurface = darkenToBackground(primaryRaw, maxLuminance = 0.045)
        val primary = clampLuminanceRange(primaryRaw, minLum = 0.07, maxLum = 0.19)
        val secondary = blendArgb(primary, accentRaw, 0.28f)
        val accent = ensureContrastAgainst(accentRaw, deepSurface, minContrast = 4.6)
        val textPrimary = 0xFFF8FAFFL
        val textSecondary = ensureContrastAgainst(blendArgb(0xFFBFC8DAL, accent, 0.16f), deepSurface, minContrast = 5.2)

        val patternStyle = when (personalityId) {
            "night_owl" -> RecapPatternStyle.STARFIELD_PULSE
            "replay_architect" -> RecapPatternStyle.VINYL_RINGS
            "genre_explorer" -> RecapPatternStyle.PRISM_RIBBONS
            "album_devotee" -> RecapPatternStyle.ORBITAL_WAVES
            "deep_listener" -> RecapPatternStyle.AURORA_VEIL
            "dawn_dreamer" -> RecapPatternStyle.AURORA_VEIL
            else -> RecapPatternStyle.entries[abs((seed xor (seed ushr 17)).toInt()) % RecapPatternStyle.entries.size]
        }

        val particleCount = 14 + (abs((seed ushr 8).toInt()) % 15)

        return RecapVisualIdentity(
            seedHex = signatureHex.take(12).ifBlank { "00000000" },
            primaryColorArgb = primary,
            secondaryColorArgb = clampLuminanceRange(secondary, minLum = 0.11, maxLum = 0.30),
            accentColorArgb = accent,
            surfaceDeepArgb = deepSurface,
            textPrimaryArgb = textPrimary,
            textSecondaryArgb = textSecondary,
            patternStyle = patternStyle,
            particleCount = particleCount,
            artworkDriven = hasArtColors
        )
    }

    private fun pickBasePalette(personalityId: String, topGenreLabel: String?, seed: Long): MoodPalettePreset {
        val genre = topGenreLabel.orEmpty().lowercase()
        val index = when {
            "rock" in genre || "metal" in genre || "punk" in genre -> 2
            "classical" in genre || "jazz" in genre || "acoustic" in genre -> 5
            "electronic" in genre || "edm" in genre || "synth" in genre -> 1
            "pop" in genre || "dance" in genre || "bollywood" in genre -> 3
            "lofi" in genre || "lo-fi" in genre || "ambient" in genre || "chill" in genre -> 4
            personalityId == "night_owl" -> 4
            personalityId == "replay_architect" -> 0
            personalityId == "genre_explorer" -> 1
            personalityId == "dawn_dreamer" -> 3
            else -> abs(seed.toInt()) % curatedPalettes.size
        }
        return curatedPalettes[index]
    }

    private fun parseSeed(hex: String): Long {
        val clean = hex.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }.take(12)
        if (clean.isEmpty()) return 0x2026CAFEAL
        return clean.toLongOrNull(16) ?: 0x2026CAFEAL
    }

    private fun shiftAccentFromPrimary(primary: Long, fallback: Long): Long {
        val lum = relativeLuminance(primary)
        return if (lum < 0.12) lighten(fallback, 0.12f) else fallback
    }

    private fun darkenToBackground(argb: Long, maxLuminance: Double): Long {
        var c = argb or 0xFF000000L
        var steps = 0
        while (relativeLuminance(c) > maxLuminance && steps < 10) {
            c = blendArgb(c, 0xFF06080FL, 0.35f)
            steps++
        }
        return c or 0xFF000000L
    }

    private fun clampLuminanceRange(argb: Long, minLum: Double, maxLum: Double): Long {
        var c = argb or 0xFF000000L
        var i = 0
        while (relativeLuminance(c) < minLum && i < 8) {
            c = lighten(c, 0.14f)
            i++
        }
        i = 0
        while (relativeLuminance(c) > maxLum && i < 8) {
            c = blendArgb(c, 0xFF070A12L, 0.25f)
            i++
        }
        return c or 0xFF000000L
    }

    private fun ensureContrastAgainst(fgArgb: Long, bgArgb: Long, minContrast: Double): Long {
        var c = fgArgb or 0xFF000000L
        var steps = 0
        while (contrastRatio(c, bgArgb) < minContrast && steps < 12) {
            c = lighten(c, 0.14f)
            steps++
        }
        return c or 0xFF000000L
    }

    private fun lighten(argb: Long, fraction: Float): Long =
        blendArgb(argb, 0xFFFFFFFFL, fraction.coerceIn(0f, 1f))

    internal fun blendArgb(c1: Long, c2: Long, ratio: Float): Long {
        val t = ratio.coerceIn(0f, 1f)
        val r1 = (c1 shr 16) and 0xFF
        val g1 = (c1 shr 8) and 0xFF
        val b1 = c1 and 0xFF
        val r2 = (c2 shr 16) and 0xFF
        val g2 = (c2 shr 8) and 0xFF
        val b2 = c2 and 0xFF
        val r = (r1 + (r2 - r1) * t).toInt().coerceIn(0, 255)
        val g = (g1 + (g2 - g1) * t).toInt().coerceIn(0, 255)
        val b = (b1 + (b2 - b1) * t).toInt().coerceIn(0, 255)
        return (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
    }

    internal fun contrastRatio(fgArgb: Long, bgArgb: Long): Double {
        val l1 = relativeLuminance(fgArgb)
        val l2 = relativeLuminance(bgArgb)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    internal fun relativeLuminance(argb: Long): Double {
        fun channel(v: Long): Double {
            val s = (v and 0xFF) / 255.0
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        val r = channel(argb shr 16)
        val g = channel(argb shr 8)
        val b = channel(argb)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }
}
