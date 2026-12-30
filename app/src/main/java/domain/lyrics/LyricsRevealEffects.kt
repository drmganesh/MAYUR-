package domain.lyrics

import java.text.BreakIterator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin

/**
 * Pure-Kotlin helper powering text-reveal, blur, glow-pulse, and light-sweep modifiers
 * for MAYUR's advanced lyrics animations across normal lyrics, Single-Line Animated Lyrics,
 * Focus Word Animation, live preview, and Lyrics Story rendering.
 *
 * Uses [BreakIterator.getCharacterInstance] so multi-code-point Indic graphemes
 * (Devanagari, Odia, Bengali, Tamil, etc.) and emoji ZWJ sequences are never sliced mid-cluster.
 */
object LyricsRevealEffects {

    /**
     * Styles that progressively reveal or erase text characters/words synchronized to playback.
     */
    fun isTypingStyle(style: LyricsAnimationStyle): Boolean = when (style) {
        LyricsAnimationStyle.TYPEWRITER,
        LyricsAnimationStyle.REVERSE_TYPING,
        LyricsAnimationStyle.WORD_TYPING,
        LyricsAnimationStyle.CURSOR_TYPING,
        LyricsAnimationStyle.TERMINAL_REVEAL,
        LyricsAnimationStyle.PROGRESSIVE_REVEAL -> true
        else -> false
    }

    /**
     * Styles that apply dynamic glow intensity pulsing.
     */
    fun isGlowEffectStyle(style: LyricsAnimationStyle): Boolean = when (style) {
        LyricsAnimationStyle.GLOW_REVEAL,
        LyricsAnimationStyle.NEON_PULSE,
        LyricsAnimationStyle.LIGHT_SWEEP,
        LyricsAnimationStyle.SHIMMER_REVEAL,
        LyricsAnimationStyle.GRADIENT_FLOW,
        LyricsAnimationStyle.CINEMATIC_FADE,
        LyricsAnimationStyle.PARTICLE_REVEAL,
        LyricsAnimationStyle.RIPPLE_REVEAL -> true
        else -> false
    }

    /**
     * Styles that apply a custom light/shimmer/gradient-flow brush across text even when
     * `gradientMode == SOLID`.
     */
    fun isLightBrushStyle(style: LyricsAnimationStyle): Boolean = when (style) {
        LyricsAnimationStyle.LIGHT_SWEEP,
        LyricsAnimationStyle.SHIMMER_REVEAL,
        LyricsAnimationStyle.GRADIENT_FLOW,
        LyricsAnimationStyle.PROGRESSIVE_REVEAL,
        LyricsAnimationStyle.NEON_PULSE,
        LyricsAnimationStyle.SPLIT_REVEAL,
        LyricsAnimationStyle.RIPPLE_REVEAL -> true
        else -> false
    }

    /**
     * Styles that apply per-grapheme or per-word alpha stagger without extra layout nodes.
     */
    fun isStaggerStyle(style: LyricsAnimationStyle): Boolean =
        style == LyricsAnimationStyle.LETTER_STAGGER || style == LyricsAnimationStyle.WORD_STAGGER

    /**
     * Splits [text] into user-perceived grapheme clusters so Indic scripts and emojis stay intact.
     */
    fun splitGraphemes(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val iterator = BreakIterator.getCharacterInstance()
        iterator.setText(text)
        val result = ArrayList<String>(text.length)
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            result.add(text.substring(start, end))
            start = end
            end = iterator.next()
        }
        return result
    }

    /**
     * Computes the visible text for typing-based animation styles using authentic [progress] (0..1).
     * Never mutates original timestamps or stored lyric text — display-only projection.
     */
    fun computeRevealedText(
        text: String,
        style: LyricsAnimationStyle,
        progress: Float,
        speed: Float = 1f,
        reduceMotion: Boolean = false
    ): String {
        if (reduceMotion || text.isEmpty() || !isTypingStyle(style)) return text
        val safeSpeed = speed.coerceIn(LyricsVisualConfig.MIN_ANIM_SPEED, LyricsVisualConfig.MAX_ANIM_SPEED)
        val p = progress.coerceIn(0f, 1f)

        return when (style) {
            LyricsAnimationStyle.TYPEWRITER -> {
                val graphemes = splitGraphemes(text)
                if (graphemes.isEmpty()) return text
                val window = (0.72f / safeSpeed).coerceIn(0.32f, 0.90f)
                val fraction = (p / window).coerceIn(0f, 1f)
                val count = (fraction * graphemes.size).toInt().coerceIn(1, graphemes.size)
                graphemes.take(count).joinToString("")
            }

            LyricsAnimationStyle.REVERSE_TYPING -> {
                val graphemes = splitGraphemes(text)
                if (graphemes.isEmpty()) return text
                // Hold readable full text first, then erase cleanly from the end
                val eraseStart = 0.25f
                if (p <= eraseStart) return text
                val eraseSpan = (0.70f / safeSpeed).coerceIn(0.35f, 0.75f)
                val eraseFrac = ((p - eraseStart) / eraseSpan).coerceIn(0f, 1f)
                val remaining = ((1f - eraseFrac) * graphemes.size).toInt().coerceIn(1, graphemes.size)
                graphemes.take(remaining).joinToString("")
            }

            LyricsAnimationStyle.WORD_TYPING -> {
                val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                if (words.size <= 1) return text
                val window = (0.75f / safeSpeed).coerceIn(0.35f, 0.92f)
                val fraction = (p / window).coerceIn(0f, 1f)
                val count = (fraction * words.size + 0.35f).toInt().coerceIn(1, words.size)
                words.take(count).joinToString(" ")
            }

            LyricsAnimationStyle.CURSOR_TYPING -> {
                val graphemes = splitGraphemes(text)
                if (graphemes.isEmpty()) return text
                val window = (0.70f / safeSpeed).coerceIn(0.30f, 0.88f)
                val fraction = (p / window).coerceIn(0f, 1f)
                val count = (fraction * graphemes.size).toInt().coerceIn(1, graphemes.size)
                val showCursor = (floor(p * 10f * safeSpeed).toInt() % 2 == 0) || count < graphemes.size
                val base = graphemes.take(count).joinToString("")
                if (showCursor && p < 0.96f) "$base|" else base
            }

            LyricsAnimationStyle.TERMINAL_REVEAL -> {
                val graphemes = splitGraphemes(text)
                if (graphemes.isEmpty()) return text
                val window = (0.64f / safeSpeed).coerceIn(0.28f, 0.86f)
                val rawFrac = (p / window).coerceIn(0f, 1f)
                // Stepped terminal chunk bursts (6 crisp steps)
                val stepped = (floor(rawFrac * 8f) / 8f).coerceIn(0.125f, 1f)
                val finalFrac = if (rawFrac >= 0.98f) 1f else stepped
                val count = (finalFrac * graphemes.size).toInt().coerceIn(1, graphemes.size)
                val blinkOn = floor(p * 12f * safeSpeed).toInt() % 2 == 0
                val base = graphemes.take(count).joinToString("")
                if (blinkOn && p < 0.95f) "$base▌" else base
            }

            LyricsAnimationStyle.PROGRESSIVE_REVEAL -> {
                val graphemes = splitGraphemes(text)
                if (graphemes.isEmpty()) return text
                val window = (0.82f / safeSpeed).coerceIn(0.40f, 0.95f)
                val fraction = (p / window).coerceIn(0f, 1f)
                val count = (fraction * graphemes.size).toInt().coerceIn(1, graphemes.size)
                graphemes.take(count).joinToString("")
            }

            else -> text
        }
    }

    /**
     * Computes blur radius (in dp) for blur-capable animations.
     * Callers should gate `Modifier.blur(...)` on API 31+ (Android 12+) so Android 8–11 stay
     * lightweight and rely on the paired alpha/scale transform fallback.
     */
    fun computeBlurRadiusDp(
        style: LyricsAnimationStyle,
        progress: Float,
        intensity: Float,
        reduceMotion: Boolean
    ): Float {
        if (reduceMotion) return 0f
        val p = progress.coerceIn(0f, 1f)
        val k = intensity.coerceIn(0f, 1f)
        return when (style) {
            LyricsAnimationStyle.BLUR_TO_CLEAR -> ((1f - (p / 0.55f).coerceIn(0f, 1f)) * 10f * k).coerceIn(0f, 12f)
            LyricsAnimationStyle.ZOOM_FOCUS -> ((1f - (p / 0.50f).coerceIn(0f, 1f)) * 8f * k).coerceIn(0f, 10f)
            else -> 0f
        }
    }

    /**
     * Returns an effective glow multiplier (0f..1f) driven by playback progress for light/glow styles.
     * Returns the baseline [baseGlow] for styles without dynamic glow modulation.
     */
    fun computeEffectiveGlowIntensity(
        style: LyricsAnimationStyle,
        progress: Float,
        intensity: Float,
        baseGlow: Float,
        reduceMotion: Boolean
    ): Float {
        if (reduceMotion) return baseGlow
        val p = progress.coerceIn(0f, 1f)
        val k = intensity.coerceIn(0f, 1f)
        return when (style) {
            LyricsAnimationStyle.GLOW_REVEAL ->
                (0.25f + sin(p * PI.toFloat()).coerceIn(0f, 1f) * 0.75f * k).coerceIn(0f, 1f)
            LyricsAnimationStyle.NEON_PULSE -> {
                val pulse = 0.5f + 0.5f * abs(sin(p * PI.toFloat() * 3f))
                (0.30f + pulse * 0.70f * k).coerceIn(0f, 1f)
            }
            LyricsAnimationStyle.LIGHT_SWEEP,
            LyricsAnimationStyle.SHIMMER_REVEAL ->
                (0.20f + sin(p * PI.toFloat()).coerceIn(0f, 1f) * 0.60f * k).coerceIn(0f, 1f)
            LyricsAnimationStyle.GRADIENT_FLOW ->
                (baseGlow * 0.5f + 0.35f * k).coerceIn(0f, 1f)
            LyricsAnimationStyle.CINEMATIC_FADE ->
                (0.18f + (p / 0.6f).coerceIn(0f, 1f) * 0.45f * k).coerceIn(0f, 1f)
            LyricsAnimationStyle.PARTICLE_REVEAL,
            LyricsAnimationStyle.RIPPLE_REVEAL ->
                (0.22f + sin(p * PI.toFloat()).coerceIn(0f, 1f) * 0.55f * k).coerceIn(0f, 1f)
            else -> baseGlow
        }
    }

    /**
     * Computes per-token alpha values (0.18f..1f) for [LETTER_STAGGER] and [WORD_STAGGER]
     * so lines cascade smoothly without allocating extra Compose layout nodes.
     */
    fun computeStaggerAlpha(
        tokenIndex: Int,
        tokenCount: Int,
        progress: Float,
        speed: Float
    ): Float {
        if (tokenCount <= 1) return 1f
        val safeSpeed = speed.coerceIn(LyricsVisualConfig.MIN_ANIM_SPEED, LyricsVisualConfig.MAX_ANIM_SPEED)
        val p = progress.coerceIn(0f, 1f)
        val spread = 0.58f / safeSpeed
        val tokenStart = (tokenIndex.toFloat() / tokenCount.toFloat()) * spread.coerceIn(0.20f, 0.70f)
        val local = ((p - tokenStart) / 0.24f).coerceIn(0f, 1f)
        return (0.18f + 0.82f * local).coerceIn(0.18f, 1f)
    }
}
