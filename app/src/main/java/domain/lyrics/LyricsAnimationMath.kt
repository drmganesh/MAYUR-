package domain.lyrics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin deterministic transform computed for each synchronized lyric word, syllable, or line.
 * Zero Android dependencies so all 66 animation styles are directly unit-testable on the JVM.
 *
 * All values are finite and bounded so GPU `graphicsLayer` rendering stays stable at 60+ FPS.
 */
data class WordAnimationTransform(
    val translationX: Float = 0f,
    val translationY: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val rotationX: Float = 0f,
    val rotationY: Float = 0f,
    val rotationZ: Float = 0f,
    val alphaMultiplier: Float = 1f,
    val cameraDistanceFactor: Float = 12f
) {
    fun isFinite(): Boolean =
        translationX.isFinite() && translationY.isFinite() &&
            scaleX.isFinite() && scaleY.isFinite() &&
            rotationX.isFinite() && rotationY.isFinite() && rotationZ.isFinite() &&
            alphaMultiplier.isFinite() && cameraDistanceFactor.isFinite()

    companion object {
        val IDENTITY = WordAnimationTransform()
    }
}

/**
 * Lightweight normalized particle/node marker drawn in a reused Canvas overlay behind the line.
 * Coordinates `nx` and `ny` are normalized relative to the line box (`0..1`).
 */
data class LyricsParticleMarker(
    val nx: Float,
    val ny: Float,
    val radiusFraction: Float,
    val alpha: Float,
    val kind: ParticleKind = ParticleKind.DOT,
    val targetNx: Float = nx,
    val targetNy: Float = ny,
    val emoji: String = ""
)

enum class ParticleKind {
    DOT,
    RING_LINE,
    SHARD,
    EMOJI
}

/**
 * Pure-Kotlin mathematical engine implementing all 66 genuinely distinct lyrics animations
 * (all 27 existing + 39 new across Typing, Zoom, Movement, Light, and Creative categories).
 *
 * Every transform is driven directly by the active word/line index and playback-derived `wordProgress`
 * (0f..1f) from Media3/ExoPlayer — never by a separate drifting timer.
 */
object LyricsAnimationMath {

    private val TWO_PI = (PI * 2.0).toFloat()

    /**
     * Computes the transform for [wordIndex] in a line of [wordCount] words/syllables.
     * Returns [WordAnimationTransform.IDENTITY] when animations are disabled, [reduceMotion] is true,
     * or [LyricsAnimationStyle.CLASSIC] is active.
     */
    fun computeWordTransform(
        style: LyricsAnimationStyle,
        wordIndex: Int,
        wordCount: Int,
        activeWordIndex: Int,
        wordProgress: Float,
        config: LyricsVisualConfig,
        reduceMotion: Boolean = false
    ): WordAnimationTransform {
        if (!config.animationEnabled || reduceMotion || style == LyricsAnimationStyle.CLASSIC) {
            return WordAnimationTransform.IDENTITY
        }
        val safeCount = wordCount.coerceAtLeast(1)
        val clampedProgress = wordProgress.coerceIn(0f, 1f)
        val intensity = config.animationIntensity.coerceIn(0f, 1f)
        val move = (14f * config.movementDistance.coerceIn(0f, 1f) * intensity)
        val depth = config.perspectiveDepth.coerceIn(0f, 1f) * intensity
        val scaleBoost = (0.20f * config.scaleIntensity.coerceIn(0f, 1f) * intensity)
        val speed = config.animationSpeed.coerceIn(LyricsVisualConfig.MIN_ANIM_SPEED, LyricsVisualConfig.MAX_ANIM_SPEED)
        val smooth = config.transitionSmoothness.coerceIn(0f, 1f)

        val isActive = wordIndex == activeWordIndex
        val isDone = activeWordIndex >= 0 && wordIndex < activeWordIndex
        val safeActive = if (activeWordIndex >= 0) activeWordIndex else 0
        val relOffset = (wordIndex - safeActive).toFloat()
        val normPos = if (safeCount > 1) (wordIndex.toFloat() / (safeCount - 1)) - 0.5f else 0f
        val focusPhase = ((safeActive + clampedProgress) * speed)
        val absRel = abs(relOffset)
        val focusBell = exp(-(relOffset * relOffset) / (1.8f + smooth * 1.4f))
        val envelope = if (isActive) sin(clampedProgress * PI.toFloat()).coerceIn(0f, 1f) else 0f
        val popEase = if (isActive) {
            val t = clampedProgress
            val elastic = sin(t * PI.toFloat()) * (1f + 0.35f * (1f - t))
            elastic.coerceIn(0f, 1.35f)
        } else 0f
        val camDist = (18f - depth * 10f).coerceIn(6f, 22f)

        val raw = when (style) {
            LyricsAnimationStyle.CLASSIC -> WordAnimationTransform.IDENTITY

            // ─── A. Typing Animations ──────────────────────────────────────────
            LyricsAnimationStyle.TYPEWRITER -> {
                val pulse = if (isActive) sin(clampedProgress * PI.toFloat() * 6f) * 0.45f * intensity else 0f
                WordAnimationTransform(
                    translationY = pulse,
                    scaleX = if (isActive) 1.015f else 1f,
                    scaleY = if (isActive) 1.015f else 1f,
                    alphaMultiplier = if (isActive) 1f else if (isDone) 0.94f else 0.72f
                )
            }

            LyricsAnimationStyle.REVERSE_TYPING -> {
                val fadeOutTail = if (isActive && clampedProgress > 0.72f) {
                    1f - ((clampedProgress - 0.72f) / 0.28f) * 0.45f
                } else 1f
                WordAnimationTransform(
                    translationX = if (isActive) -(clampedProgress * 3.2f * intensity) else 0f,
                    alphaMultiplier = (if (isActive) fadeOutTail else if (isDone) 0.86f else 0.74f).coerceIn(0.42f, 1f)
                )
            }

            LyricsAnimationStyle.WORD_TYPING -> {
                val enter = if (isActive) (clampedProgress / 0.28f).coerceIn(0f, 1f) else 1f
                val sc = 0.93f + enter * (0.07f + scaleBoost * 0.45f)
                WordAnimationTransform(
                    translationY = if (isActive) (1f - enter) * 6.5f * intensity else 0f,
                    scaleX = if (isActive) sc else 1f,
                    scaleY = if (isActive) sc else 1f,
                    alphaMultiplier = if (isActive) (0.45f + 0.55f * enter) else if (isDone) 0.96f else 0.65f
                )
            }

            LyricsAnimationStyle.CURSOR_TYPING -> {
                val caretBeat = if (isActive) (1f + 0.028f * intensity * sin(clampedProgress * TWO_PI * 2f)) else 1f
                WordAnimationTransform(
                    translationX = if (isActive) sin(clampedProgress * TWO_PI) * 1.1f * intensity else 0f,
                    scaleX = caretBeat,
                    scaleY = caretBeat,
                    alphaMultiplier = if (isActive) 1f else if (isDone) 0.94f else 0.74f
                )
            }

            LyricsAnimationStyle.TERMINAL_REVEAL -> {
                val step = if (isActive) ((clampedProgress * 6f).toInt() % 2) else 0
                WordAnimationTransform(
                    translationX = if (isActive && clampedProgress < 0.6f) (if (step == 0) -1.2f else 1.2f) * intensity else 0f,
                    scaleY = if (isActive) 1f + (1f - (clampedProgress / 0.3f).coerceIn(0f, 1f)) * 0.06f * intensity else 1f,
                    alphaMultiplier = if (isActive) 0.96f + 0.04f * step else if (isDone) 0.90f else 0.70f
                )
            }

            LyricsAnimationStyle.PROGRESSIVE_REVEAL -> {
                val reveal = if (isActive) (clampedProgress / 0.55f).coerceIn(0f, 1f) else if (isDone) 1f else 0.6f
                WordAnimationTransform(
                    translationX = if (isActive) (1f - reveal) * -4.2f * intensity else 0f,
                    alphaMultiplier = (0.38f + 0.62f * reveal).coerceIn(0.35f, 1f)
                )
            }

            // ─── B. Zoom Animations ────────────────────────────────────────────
            LyricsAnimationStyle.ZOOM_IN -> {
                val enter = if (isActive) (1f - (1f - (clampedProgress / 0.48f).coerceIn(0f, 1f)).pow(2.4f)) else 1f
                val sc = if (isActive) (0.76f + 0.24f * enter) + scaleBoost * 0.55f * enter else if (isDone) 1.0f else 0.92f
                WordAnimationTransform(
                    scaleX = sc,
                    scaleY = sc,
                    alphaMultiplier = if (isActive) (0.42f + 0.58f * enter) else if (isDone) 0.92f else 0.72f
                )
            }

            LyricsAnimationStyle.ZOOM_OUT -> {
                val enter = if (isActive) (1f - (1f - (clampedProgress / 0.48f).coerceIn(0f, 1f)).pow(2.2f)) else 1f
                val sc = if (isActive) (1.30f - 0.30f * enter) + scaleBoost * 0.35f * (1f - enter) else if (isDone) 0.96f else 1.04f
                WordAnimationTransform(
                    scaleX = sc,
                    scaleY = sc,
                    alphaMultiplier = if (isActive) (0.46f + 0.54f * enter) else if (isDone) 0.90f else 0.72f
                )
            }

            LyricsAnimationStyle.ZOOM_THROUGH -> {
                val z = if (isActive) (1f - (1f - (clampedProgress / 0.60f).coerceIn(0f, 1f)).pow(2.0f)) else 1f
                val sc = (0.72f + 0.28f * z) + (if (isActive) scaleBoost * 0.95f * z else 0f)
                WordAnimationTransform(
                    translationY = if (isActive) (1f - z) * 14f * depth else 0f,
                    scaleX = sc,
                    scaleY = sc,
                    rotationX = if (isActive) (1f - z) * 20f * depth else 0f,
                    alphaMultiplier = (0.36f + 0.64f * z).coerceIn(0.32f, 1f),
                    cameraDistanceFactor = camDist
                )
            }

            LyricsAnimationStyle.ZOOM_FOCUS -> {
                val sharpen = if (isActive) (clampedProgress / 0.50f).coerceIn(0f, 1f) else if (isDone) 1f else 0.4f
                val sc = if (isActive) 1.16f - 0.16f * sharpen + scaleBoost * 0.45f * sharpen else 0.96f
                WordAnimationTransform(
                    scaleX = sc,
                    scaleY = sc,
                    alphaMultiplier = (0.40f + 0.60f * sharpen).coerceIn(0.38f, 1f),
                    cameraDistanceFactor = camDist
                )
            }

            LyricsAnimationStyle.MICRO_ZOOM -> {
                val breath = if (isActive) sin(clampedProgress * PI.toFloat()) else 0f
                val sc = 1f + breath * (0.045f + scaleBoost * 0.28f)
                WordAnimationTransform(
                    scaleX = sc,
                    scaleY = sc,
                    alphaMultiplier = if (isActive) 0.90f + 0.10f * breath else if (isDone) 0.94f else 0.80f
                )
            }

            LyricsAnimationStyle.CINEMATIC_ZOOM -> {
                val glide = if (isActive) clampedProgress else if (isDone) 1f else 0f
                val sc = 0.92f + glide * (0.14f + scaleBoost * 0.72f)
                WordAnimationTransform(
                    translationY = if (isActive) (0.5f - glide) * 5.0f * intensity else 0f,
                    scaleX = sc,
                    scaleY = sc,
                    alphaMultiplier = if (isActive) (0.48f + 0.52f * (glide / 0.35f).coerceIn(0f, 1f)) else if (isDone) 0.88f else 0.66f,
                    cameraDistanceFactor = camDist
                )
            }

            // ─── C. Movement Animations ────────────────────────────────────────
            LyricsAnimationStyle.SLIDE_UP -> {
                val t = if (isActive) (1f - (1f - (clampedProgress / 0.40f).coerceIn(0f, 1f)).pow(2.5f)) else 1f
                WordAnimationTransform(
                    translationY = if (isActive) (1f - t) * move * 1.45f else 0f,
                    alphaMultiplier = if (isActive) (0.35f + 0.65f * t) else if (isDone) 0.94f else 0.74f
                )
            }

            LyricsAnimationStyle.SLIDE_DOWN -> {
                val t = if (isActive) (1f - (1f - (clampedProgress / 0.40f).coerceIn(0f, 1f)).pow(2.5f)) else 1f
                WordAnimationTransform(
                    translationY = if (isActive) -(1f - t) * move * 1.45f else 0f,
                    alphaMultiplier = if (isActive) (0.35f + 0.65f * t) else if (isDone) 0.94f else 0.74f
                )
            }

            LyricsAnimationStyle.SLIDE_LEFT -> {
                val t = if (isActive) (1f - (1f - (clampedProgress / 0.42f).coerceIn(0f, 1f)).pow(2.4f)) else 1f
                WordAnimationTransform(
                    translationX = if (isActive) (1f - t) * move * 1.65f else 0f,
                    alphaMultiplier = if (isActive) (0.35f + 0.65f * t) else if (isDone) 0.94f else 0.74f
                )
            }

            LyricsAnimationStyle.SLIDE_RIGHT -> {
                val t = if (isActive) (1f - (1f - (clampedProgress / 0.42f).coerceIn(0f, 1f)).pow(2.4f)) else 1f
                WordAnimationTransform(
                    translationX = if (isActive) -(1f - t) * move * 1.65f else 0f,
                    alphaMultiplier = if (isActive) (0.35f + 0.65f * t) else if (isDone) 0.94f else 0.74f
                )
            }

            LyricsAnimationStyle.FLOATING_TEXT -> {
                val floatT = focusPhase * 1.15f + wordIndex * 0.55f
                WordAnimationTransform(
                    translationX = sin(floatT * 0.65f) * move * 0.34f,
                    translationY = -abs(sin(floatT * 0.85f)) * move * 0.88f,
                    scaleX = 1f + envelope * scaleBoost * 0.38f,
                    scaleY = 1f + envelope * scaleBoost * 0.38f,
                    rotationZ = sin(floatT * 0.5f) * 1.6f * intensity
                )
            }

            LyricsAnimationStyle.ELASTIC_ENTRANCE -> {
                val t = if (isActive) clampedProgress.coerceIn(0f, 1f) else 1f
                val elastic = if (isActive) 1f - exp(-6.5f * t) * cos(t * 14f) else 1f
                WordAnimationTransform(
                    translationY = if (isActive) (1f - elastic) * move * 1.25f else 0f,
                    scaleX = 0.90f + 0.10f * elastic + envelope * scaleBoost * 0.65f,
                    scaleY = 0.90f + 0.10f * elastic + envelope * scaleBoost * 0.65f,
                    alphaMultiplier = if (isActive) (0.45f + 0.55f * (t / 0.25f).coerceIn(0f, 1f)) else 0.90f
                )
            }

            LyricsAnimationStyle.SMOOTH_BOUNCE -> {
                val t = if (isActive) clampedProgress else 1f
                val hop = if (isActive) abs(sin(t * PI.toFloat() * 2.2f)) * exp(-3.4f * t) else 0f
                WordAnimationTransform(
                    translationY = -hop * move * 1.35f,
                    scaleX = 1f - hop * 0.04f * intensity + envelope * scaleBoost * 0.55f,
                    scaleY = 1f + hop * 0.10f * intensity + envelope * scaleBoost * 0.55f,
                    alphaMultiplier = if (isActive) 1f else if (isDone) 0.94f else 0.78f
                )
            }

            // ─── D. Opacity & Light Animations ─────────────────────────────────
            LyricsAnimationStyle.FADE_IN -> {
                val fade = if (isActive) (clampedProgress / 0.52f).coerceIn(0f, 1f) else if (isDone) 0.94f else 0.34f
                val settle = 1f - fade
                val microScale = if (isActive) 0.975f + 0.025f * fade else 1f
                WordAnimationTransform(
                    translationY = if (isActive) settle * move * 0.16f else 0f,
                    scaleX = microScale,
                    scaleY = microScale,
                    alphaMultiplier = (0.30f + 0.70f * fade).coerceIn(0.30f, 1f)
                )
            }

            LyricsAnimationStyle.FADE_OUT -> {
                val outProgress = if (isActive) {
                    ((clampedProgress - 0.18f) / 0.82f).coerceIn(0f, 1f)
                } else 0f
                val alpha = if (isActive) {
                    1f - outProgress * 0.68f
                } else if (isDone) 0.42f else 0.86f
                val microScale = if (isActive) 1f - outProgress * 0.045f else 1f
                WordAnimationTransform(
                    translationY = if (isActive) -outProgress * move * 0.18f else 0f,
                    scaleX = microScale,
                    scaleY = microScale,
                    alphaMultiplier = alpha.coerceIn(0.30f, 1f)
                )
            }

            LyricsAnimationStyle.GLOW_REVEAL -> {
                val bloom = if (isActive) sin(clampedProgress * PI.toFloat()).coerceIn(0f, 1f) else 0f
                WordAnimationTransform(
                    scaleX = 1f + bloom * (0.04f + scaleBoost * 0.55f),
                    scaleY = 1f + bloom * (0.04f + scaleBoost * 0.55f),
                    alphaMultiplier = (0.58f + 0.42f * bloom + (if (isDone) 0.25f else 0f)).coerceIn(0.42f, 1f)
                )
            }

            LyricsAnimationStyle.NEON_PULSE -> {
                val pulse = if (isActive) 0.5f + 0.5f * abs(sin(clampedProgress * PI.toFloat() * 3f)) else 0f
                WordAnimationTransform(
                    scaleX = 1f + pulse * (0.03f + scaleBoost * 0.42f),
                    scaleY = 1f + pulse * (0.03f + scaleBoost * 0.42f),
                    alphaMultiplier = if (isActive) (0.80f + 0.20f * pulse) else if (isDone) 0.88f else 0.62f
                )
            }

            LyricsAnimationStyle.LIGHT_SWEEP -> {
                val sweep = if (isActive) sin(clampedProgress * PI.toFloat()) else 0f
                WordAnimationTransform(
                    translationX = if (isActive) (clampedProgress - 0.5f) * 4.5f * intensity else 0f,
                    scaleX = 1f + sweep * scaleBoost * 0.36f,
                    scaleY = 1f + sweep * scaleBoost * 0.36f,
                    alphaMultiplier = if (isActive) (0.72f + 0.28f * sweep) else if (isDone) 0.92f else 0.68f
                )
            }

            LyricsAnimationStyle.BLUR_TO_CLEAR -> {
                val clear = if (isActive) (clampedProgress / 0.55f).coerceIn(0f, 1f) else if (isDone) 1f else 0.42f
                WordAnimationTransform(
                    scaleX = 1.04f - 0.04f * clear,
                    scaleY = 1.04f - 0.04f * clear,
                    alphaMultiplier = (0.36f + 0.64f * clear).coerceIn(0.32f, 1f)
                )
            }

            LyricsAnimationStyle.SHIMMER_REVEAL -> {
                val sparkle = if (isActive) abs(sin(clampedProgress * PI.toFloat() * 2.5f)) else 0f
                WordAnimationTransform(
                    translationY = -sparkle * 2.8f * intensity,
                    scaleX = 1f + sparkle * scaleBoost * 0.48f,
                    scaleY = 1f + sparkle * scaleBoost * 0.48f,
                    alphaMultiplier = if (isActive) (0.76f + 0.24f * sparkle) else if (isDone) 0.94f else 0.66f
                )
            }

            LyricsAnimationStyle.GRADIENT_FLOW -> {
                val flow = focusPhase * 1.4f + wordIndex * 0.6f
                WordAnimationTransform(
                    translationY = sin(flow) * 2.4f * intensity,
                    scaleX = 1f + envelope * scaleBoost * 0.40f,
                    scaleY = 1f + envelope * scaleBoost * 0.40f,
                    alphaMultiplier = (0.78f + 0.22f * focusBell).coerceIn(0.55f, 1f)
                )
            }

            // ─── E. Creative Animations ────────────────────────────────────────
            LyricsAnimationStyle.LETTER_STAGGER -> {
                val wave = if (isActive) sin(clampedProgress * PI.toFloat()) else 0f
                WordAnimationTransform(
                    translationY = (1f - wave) * move * 0.28f - wave * 3.0f * intensity,
                    scaleX = 1f + wave * scaleBoost * 0.35f,
                    scaleY = 1f + wave * scaleBoost * 0.35f,
                    alphaMultiplier = if (isActive) (0.65f + 0.35f * wave) else if (isDone) 0.94f else 0.60f
                )
            }

            LyricsAnimationStyle.WORD_STAGGER -> {
                val stagger = (wordIndex * 0.14f).coerceAtMost(0.55f)
                val local = if (isActive) ((clampedProgress - stagger * 0.3f) / 0.45f).coerceIn(0f, 1f) else if (isDone) 1f else 0f
                WordAnimationTransform(
                    translationY = (1f - local) * move * 0.95f,
                    scaleX = 0.94f + local * (0.06f + scaleBoost * 0.45f),
                    scaleY = 0.94f + local * (0.06f + scaleBoost * 0.45f),
                    alphaMultiplier = (0.38f + 0.62f * local).coerceIn(0.35f, 1f)
                )
            }

            LyricsAnimationStyle.WAVE_REVEAL -> {
                val p = (wordIndex * 0.58f) - focusPhase * 2.0f
                val rise = if (isActive) (clampedProgress / 0.45f).coerceIn(0f, 1f) else 1f
                WordAnimationTransform(
                    translationY = sin(p) * move * 0.78f + (if (isActive) (1f - rise) * move * 0.65f else 0f),
                    rotationZ = sin(p) * 3.6f * intensity,
                    scaleX = 1f + envelope * scaleBoost * 0.52f,
                    scaleY = 1f + envelope * scaleBoost * 0.52f,
                    alphaMultiplier = (0.50f + 0.50f * rise).coerceIn(0.45f, 1f)
                )
            }

            LyricsAnimationStyle.ROTATION_ENTRANCE -> {
                val t = if (isActive) (1f - (1f - (clampedProgress / 0.46f).coerceIn(0f, 1f)).pow(2.4f)) else 1f
                val dir = if (wordIndex % 2 == 0) -1f else 1f
                WordAnimationTransform(
                    rotationZ = if (isActive) dir * (1f - t) * 18f * (0.4f + depth) else 0f,
                    scaleX = if (isActive) 0.88f + 0.12f * t else 1f,
                    scaleY = if (isActive) 0.88f + 0.12f * t else 1f,
                    alphaMultiplier = if (isActive) (0.40f + 0.60f * t) else if (isDone) 0.94f else 0.72f,
                    cameraDistanceFactor = camDist
                )
            }

            LyricsAnimationStyle.FLIP_REVEAL -> {
                val t = if (isActive) (1f - (1f - (clampedProgress / 0.50f).coerceIn(0f, 1f)).pow(2.2f)) else 1f
                WordAnimationTransform(
                    rotationX = if (isActive) (1f - t) * 68f * (0.4f + depth * 0.6f) else 0f,
                    scaleX = 0.92f + 0.08f * t + envelope * scaleBoost * 0.38f,
                    scaleY = 0.92f + 0.08f * t + envelope * scaleBoost * 0.38f,
                    alphaMultiplier = (0.35f + 0.65f * t).coerceIn(0.32f, 1f),
                    cameraDistanceFactor = camDist
                )
            }

            LyricsAnimationStyle.SPLIT_REVEAL -> {
                val t = if (isActive) (1f - (1f - (clampedProgress / 0.46f).coerceIn(0f, 1f)).pow(2.3f)) else 1f
                val side = if (normPos < 0f) -1f else if (normPos > 0f) 1f else 0f
                WordAnimationTransform(
                    translationX = side * (1f - t) * move * 1.35f,
                    scaleX = 0.86f + 0.14f * t + envelope * scaleBoost * 0.45f,
                    scaleY = 0.94f + 0.06f * t,
                    alphaMultiplier = (0.40f + 0.60f * t).coerceIn(0.38f, 1f)
                )
            }

            LyricsAnimationStyle.GLITCH_REVEAL -> {
                val glitchPhase = if (isActive && clampedProgress < 0.42f) 1f - (clampedProgress / 0.42f) else 0f
                val hash = ((wordIndex * 17 + (clampedProgress * 31f).toInt()) % 7) - 3
                WordAnimationTransform(
                    translationX = hash * glitchPhase * move * 0.34f,
                    translationY = (if (hash % 2 == 0) -1f else 1f) * glitchPhase * 3.8f * intensity,
                    rotationZ = hash * glitchPhase * 2.1f * intensity,
                    scaleX = 1f + glitchPhase * 0.08f * intensity,
                    scaleY = 1f - glitchPhase * 0.05f * intensity,
                    alphaMultiplier = if (glitchPhase > 0.2f && hash == 0) 0.55f else 1f
                )
            }

            LyricsAnimationStyle.CINEMATIC_FADE -> {
                val enter = if (isActive) (clampedProgress / 0.62f).coerceIn(0f, 1f) else if (isDone) 0.9f else 0.38f
                val sc = 0.96f + enter * (0.06f + scaleBoost * 0.35f)
                WordAnimationTransform(
                    translationY = if (isActive) (1f - enter) * 6.0f * intensity else 0f,
                    scaleX = sc,
                    scaleY = sc,
                    alphaMultiplier = (0.30f + 0.70f * enter).coerceIn(0.28f, 1f)
                )
            }

            LyricsAnimationStyle.PARTICLE_REVEAL -> {
                val emerge = if (isActive) (1f - (1f - (clampedProgress / 0.50f).coerceIn(0f, 1f)).pow(2.0f)) else 1f
                WordAnimationTransform(
                    translationY = if (isActive) (1f - emerge) * 4.5f * intensity else 0f,
                    scaleX = 0.92f + emerge * (0.08f + scaleBoost * 0.52f),
                    scaleY = 0.92f + emerge * (0.08f + scaleBoost * 0.52f),
                    alphaMultiplier = (0.42f + 0.58f * emerge).coerceIn(0.38f, 1f)
                )
            }

            LyricsAnimationStyle.MAGNETIC_TEXT -> {
                val pull = if (isActive) exp(-5.0f * clampedProgress) * cos(clampedProgress * 9f) else 0f
                val dir = if (normPos < 0f) -1f else if (normPos > 0f) 1f else if (wordIndex % 2 == 0) -1f else 1f
                WordAnimationTransform(
                    translationX = dir * pull * move * 1.15f,
                    translationY = -envelope * 3.8f * intensity,
                    scaleX = 1f + abs(pull) * 0.08f * intensity + envelope * scaleBoost * 0.58f,
                    scaleY = 1f + abs(pull) * 0.08f * intensity + envelope * scaleBoost * 0.58f,
                    rotationY = dir * pull * 14f * depth,
                    cameraDistanceFactor = camDist
                )
            }

            LyricsAnimationStyle.RIPPLE_REVEAL -> {
                val dist = abs(relOffset)
                val ring = sin((clampedProgress * 2.2f - dist * 0.35f) * PI.toFloat()).coerceAtLeast(0f)
                WordAnimationTransform(
                    translationY = -ring * 3.2f * intensity,
                    scaleX = 1f + ring * (0.05f + scaleBoost * 0.65f),
                    scaleY = 1f + ring * (0.05f + scaleBoost * 0.65f),
                    alphaMultiplier = (0.58f + 0.42f * ring + (if (isDone) 0.25f else 0f)).coerceIn(0.45f, 1f)
                )
            }

            LyricsAnimationStyle.ELASTIC_WAVE -> {
                val phase = wordIndex * 0.85f - focusPhase * 2.2f
                val damp = if (isActive) exp(-2.2f * clampedProgress) else 0.35f
                val wave = sin(phase) * (0.55f + 0.45f * damp)
                WordAnimationTransform(
                    translationY = wave * move * 0.98f,
                    scaleX = 1f - abs(wave) * 0.04f * intensity + envelope * scaleBoost * 0.55f,
                    scaleY = 1f + abs(wave) * 0.09f * intensity + envelope * scaleBoost * 0.55f,
                    rotationZ = cos(phase) * 5.2f * intensity
                )
            }

            // ─── Existing Built-in Styles (all 27 retained verbatim) ──────────
            LyricsAnimationStyle.TOWER -> {
                val lift = -(focusBell * move * 1.35f) + (absRel * move * 0.14f)
                val sc = 1f + focusBell * scaleBoost * 1.15f - absRel.coerceAtMost(4f) * 0.025f * intensity
                WordAnimationTransform(
                    translationY = lift,
                    scaleX = sc,
                    scaleY = sc,
                    rotationX = (relOffset * 3.5f * depth).coerceIn(-22f, 22f),
                    alphaMultiplier = (0.72f + 0.28f * focusBell).coerceIn(0.45f, 1f),
                    cameraDistanceFactor = camDist
                )
            }

            LyricsAnimationStyle.LENS -> {
                val lensPower = focusBell
                val sc = 1f + lensPower * scaleBoost * 1.85f
                val pushX = (relOffset * (1f - lensPower) * 4.5f * intensity).coerceIn(-18f, 18f)
                WordAnimationTransform(
                    translationX = pushX,
                    translationY = -lensPower * 3.5f * intensity,
                    scaleX = sc,
                    scaleY = sc,
                    alphaMultiplier = (0.64f + 0.36f * lensPower).coerceIn(0.45f, 1f),
                    cameraDistanceFactor = camDist
                )
            }

            LyricsAnimationStyle.POP -> {
                val sc = 1f + popEase * scaleBoost * 1.45f
                WordAnimationTransform(
                    translationY = -popEase * 5.2f * intensity,
                    scaleX = sc,
                    scaleY = sc,
                    alphaMultiplier = if (isActive) 1f else if (isDone) 0.96f else 0.78f
                )
            }

            LyricsAnimationStyle.DRIFT -> {
                val t = focusPhase * 0.95f + wordIndex * 0.73f
                val dx = sin(t) * move * 0.68f
                val dy = cos(t * 0.82f + 0.4f) * move * 0.62f - envelope * 3.0f * intensity
                WordAnimationTransform(
                    translationX = dx,
                    translationY = dy,
                    scaleX = 1f + envelope * scaleBoost * 0.7f,
                    scaleY = 1f + envelope * scaleBoost * 0.7f,
                    rotationZ = sin(t * 0.6f) * 2.2f * intensity,
                    alphaMultiplier = (0.80f + 0.20f * focusBell).coerceIn(0.55f, 1f)
                )
            }

            LyricsAnimationStyle.WALL -> {
                val rowTilt = if (wordIndex % 2 == 0) -1f else 1f
                WordAnimationTransform(
                    translationX = normPos * depth * 12f,
                    translationY = -focusBell * 4.5f * intensity + rowTilt * 1.8f * intensity,
                    scaleX = 0.96f + focusBell * (0.04f + scaleBoost * 0.9f),
                    scaleY = 0.96f + focusBell * (0.04f + scaleBoost * 0.9f),
                    rotationX = (12f * depth * (1f - focusBell)) - (focusBell * 4f * depth),
                    rotationY = normPos * 16f * depth,
                    alphaMultiplier = (0.72f + 0.28f * focusBell).coerceIn(0.48f, 1f),
                    cameraDistanceFactor = camDist
                )
            }

            LyricsAnimationStyle.FISHEYE,
            LyricsAnimationStyle.FISHEYE_EMOJI -> {
                val r = normPos * 2f // -1..1
                val curve = cos(r * (PI.toFloat() / 2.6f)).coerceAtLeast(0.45f)
                val barrelX = r * (r * r) * move * 1.15f
                val barrelY = (1f - curve) * move * 0.75f - envelope * 4f * intensity
                val sc = (0.84f + 0.16f * curve) + focusBell * scaleBoost * 1.55f
                WordAnimationTransform(
                    translationX = barrelX,
                    translationY = barrelY,
                    scaleX = sc,
                    scaleY = sc,
                    rotationY = -r * 24f * depth,
                    alphaMultiplier = (0.62f + 0.38f * focusBell).coerceIn(0.42f, 1f),
                    cameraDistanceFactor = camDist
                )
            }

            LyricsAnimationStyle.EMOJI_STACK -> {
                val bounce = if (isActive) sin(clampedProgress * PI.toFloat()) else 0f
                WordAnimationTransform(
                    translationY = -bounce * move * 0.75f,
                    scaleX = 1f + bounce * scaleBoost * 1.1f,
                    scaleY = 1f + bounce * scaleBoost * 1.1f,
                    rotationZ = if (isActive) sin(clampedProgress * TWO_PI) * 2.5f * intensity else 0f
                )
            }

            LyricsAnimationStyle.WAVE -> {
                val wavePhase = (wordIndex * 0.72f) - (focusPhase * 1.85f)
                val dy = sin(wavePhase) * move * 0.92f
                val rot = cos(wavePhase) * 4.8f * intensity
                WordAnimationTransform(
                    translationY = dy,
                    scaleX = 1f + envelope * scaleBoost * 0.85f,
                    scaleY = 1f + envelope * scaleBoost * 0.85f,
                    rotationZ = rot
                )
            }

            LyricsAnimationStyle.SPIRAL -> {
                val angle = relOffset * 0.85f - clampedProgress * 1.25f * speed
                val radius = (1f - focusBell) * move * 1.05f
                val dx = cos(angle) * radius * 0.52f
                val dy = sin(angle) * radius * 0.78f - envelope * 3f * intensity
                WordAnimationTransform(
                    translationX = dx,
                    translationY = dy,
                    scaleX = (0.88f + focusBell * (0.12f + scaleBoost * 1.1f)),
                    scaleY = (0.88f + focusBell * (0.12f + scaleBoost * 1.1f)),
                    rotationZ = (relOffset * 8f * (1f - focusBell) * intensity).coerceIn(-28f, 28f),
                    alphaMultiplier = (0.64f + 0.36f * focusBell).coerceIn(0.45f, 1f),
                    cameraDistanceFactor = camDist
                )
            }

            LyricsAnimationStyle.SHATTER -> {
                val seed = ((wordIndex * 37 + 13) % 11) - 5
                val shardFactor = if (isActive) (1f - clampedProgress).pow(2.2f) else if (isDone) 0f else 0.35f
                val scatter = shardFactor * move * 1.2f
                WordAnimationTransform(
                    translationX = seed * scatter * 0.18f,
                    translationY = (if (wordIndex % 2 == 0) -1f else 1f) * scatter * 0.52f - envelope * 2.5f * intensity,
                    scaleX = 1f + envelope * scaleBoost * 1.05f - shardFactor * 0.08f * intensity,
                    scaleY = 1f + envelope * scaleBoost * 1.05f - shardFactor * 0.08f * intensity,
                    rotationZ = seed * shardFactor * 4.5f * intensity,
                    alphaMultiplier = (1f - shardFactor * 0.35f).coerceIn(0.48f, 1f)
                )
            }

            LyricsAnimationStyle.FIREWORKS -> {
                val burst = if (isActive) sin((clampedProgress * 1.35f).coerceAtMost(1f) * PI.toFloat()) else 0f
                WordAnimationTransform(
                    translationY = -burst * 6.5f * intensity,
                    scaleX = 1f + burst * scaleBoost * 1.35f,
                    scaleY = 1f + burst * scaleBoost * 1.35f,
                    alphaMultiplier = if (isActive) 1f else if (isDone) 0.94f else 0.78f
                )
            }

            LyricsAnimationStyle.SWARM -> {
                val t = focusPhase * 1.6f + wordIndex * 1.4f
                WordAnimationTransform(
                    translationX = sin(t) * move * 0.45f,
                    translationY = sin(t * 1.7f) * move * 0.45f - envelope * 3.0f * intensity,
                    scaleX = 1f + envelope * scaleBoost * 0.9f,
                    scaleY = 1f + envelope * scaleBoost * 0.9f,
                    rotationZ = cos(t) * 2.6f * intensity
                )
            }

            LyricsAnimationStyle.BLACK_HOLE -> {
                val pull = (1f - focusBell)
                val swirlAngle = focusPhase * 0.85f + wordIndex * 0.9f
                val shrink = (1f - pull * 0.22f * depth).coerceIn(0.68f, 1.3f)
                WordAnimationTransform(
                    translationX = -relOffset * pull * move * 0.22f + cos(swirlAngle) * pull * move * 0.25f,
                    translationY = sin(swirlAngle) * pull * move * 0.55f - envelope * 2f * intensity,
                    scaleX = shrink + envelope * scaleBoost * 1.15f,
                    scaleY = shrink + envelope * scaleBoost * 1.15f,
                    rotationZ = (relOffset * pull * 10f * depth).coerceIn(-30f, 30f),
                    alphaMultiplier = (0.58f + 0.42f * focusBell).coerceIn(0.4f, 1f),
                    cameraDistanceFactor = camDist
                )
            }

            LyricsAnimationStyle.CYLINDER -> {
                val theta = (relOffset * 0.38f).coerceIn(-1.2f, 1.2f)
                val cosT = cos(theta)
                val sinT = sin(theta)
                WordAnimationTransform(
                    translationY = sinT * 9f * depth - envelope * 3.5f * intensity,
                    scaleX = (0.86f + 0.14f * cosT) + focusBell * scaleBoost * 0.9f,
                    scaleY = (0.86f + 0.14f * cosT) + focusBell * scaleBoost * 0.9f,
                    rotationX = (theta * 36f * depth).coerceIn(-42f, 42f),
                    alphaMultiplier = (0.58f + 0.42f * cosT).coerceIn(0.4f, 1f),
                    cameraDistanceFactor = camDist
                )
            }

            LyricsAnimationStyle.GLOBE -> {
                val lon = normPos * 1.55f
                val lat = (relOffset * 0.22f).coerceIn(-0.85f, 0.85f)
                val depthZ = cos(lon) * cos(lat)
                WordAnimationTransform(
                    translationX = sin(lon) * 6f * depth,
                    translationY = sin(lat) * 10f * depth - focusBell * 3.5f * intensity,
                    scaleX = (0.82f + 0.18f * depthZ) + focusBell * scaleBoost * 1.15f,
                    scaleY = (0.82f + 0.18f * depthZ) + focusBell * scaleBoost * 1.15f,
                    rotationX = (lat * 32f * depth).coerceIn(-36f, 36f),
                    rotationY = (-lon * 26f * depth).coerceIn(-36f, 36f),
                    alphaMultiplier = (0.56f + 0.44f * depthZ).coerceIn(0.4f, 1f),
                    cameraDistanceFactor = camDist
                )
            }

            LyricsAnimationStyle.HELIX -> {
                val strand = if (wordIndex % 2 == 0) 1f else -1f
                val theta = wordIndex * 0.9f - focusPhase * 1.7f
                val dy = sin(theta) * move * 0.82f * strand
                val zDepth = (cos(theta) * strand + 1f) * 0.5f // 0..1
                WordAnimationTransform(
                    translationY = dy,
                    scaleX = (0.90f + 0.14f * zDepth) + envelope * scaleBoost * 0.8f,
                    scaleY = (0.90f + 0.14f * zDepth) + envelope * scaleBoost * 0.8f,
                    rotationX = cos(theta) * 16f * depth * strand,
                    alphaMultiplier = (0.68f + 0.32f * zDepth).coerceIn(0.48f, 1f),
                    cameraDistanceFactor = camDist
                )
            }

            LyricsAnimationStyle.DNA -> {
                val parity = if (wordIndex % 2 == 0) 1f else -1f
                val theta = wordIndex * 0.85f - focusPhase * 1.55f
                val dy = sin(theta) * move * 0.72f * parity
                WordAnimationTransform(
                    translationY = dy,
                    scaleX = 0.95f + focusBell * (0.08f + scaleBoost * 0.9f),
                    scaleY = 0.95f + focusBell * (0.08f + scaleBoost * 0.9f),
                    rotationZ = cos(theta) * 4.2f * intensity * parity,
                    rotationY = sin(theta) * 18f * depth * parity,
                    alphaMultiplier = (0.74f + 0.26f * focusBell).coerceIn(0.5f, 1f),
                    cameraDistanceFactor = camDist
                )
            }

            LyricsAnimationStyle.TORNADO -> {
                val funnel = ((absRel + 0.4f) / 4f).coerceIn(0.1f, 1f)
                val spin = focusPhase * 2.1f + wordIndex * 1.15f
                WordAnimationTransform(
                    translationX = sin(spin) * move * 0.55f * funnel,
                    translationY = -focusBell * move * 1.15f + cos(spin) * move * 0.35f * funnel,
                    scaleX = 0.92f + focusBell * scaleBoost * 1.2f,
                    scaleY = 0.92f + focusBell * scaleBoost * 1.2f,
                    rotationY = sin(spin) * 26f * depth,
                    rotationZ = cos(spin) * 5f * intensity * funnel,
                    alphaMultiplier = (0.68f + 0.32f * focusBell).coerceIn(0.45f, 1f),
                    cameraDistanceFactor = camDist
                )
            }

            LyricsAnimationStyle.KNOT -> {
                val t = wordIndex * 0.65f + focusPhase * 1.25f
                val knotX = (sin(t) + 0.5f * sin(2f * t)) * move * 0.38f
                val knotY = (cos(t) - 0.5f * cos(2f * t)) * move * 0.48f - envelope * 2.5f * intensity
                WordAnimationTransform(
                    translationX = knotX,
                    translationY = knotY,
                    scaleX = 1f + focusBell * scaleBoost * 0.95f,
                    scaleY = 1f + focusBell * scaleBoost * 0.95f,
                    rotationZ = sin(t * 2f) * 4.5f * intensity,
                    rotationX = cos(t) * 14f * depth,
                    cameraDistanceFactor = camDist
                )
            }

            LyricsAnimationStyle.MOBIUS -> {
                val t = wordIndex * 0.72f + focusPhase * 1.35f
                val x = sin(t) * move * 0.42f
                val y = sin(2f * t) * 0.5f * move * 0.75f
                val flip = sin(t * 0.5f) * 24f * depth
                WordAnimationTransform(
                    translationX = x,
                    translationY = y - envelope * 2f * intensity,
                    scaleX = 0.96f + focusBell * scaleBoost * 1.0f,
                    scaleY = 0.96f + focusBell * scaleBoost * 1.0f,
                    rotationX = flip,
                    rotationY = cos(t) * 14f * depth,
                    cameraDistanceFactor = camDist
                )
            }

            LyricsAnimationStyle.RIBBON -> {
                val s = normPos * PI.toFloat() * 1.6f - focusPhase * 1.3f
                val dy = sin(s) * move * 0.85f
                val dx = cos(s) * move * 0.25f
                WordAnimationTransform(
                    translationX = dx,
                    translationY = dy,
                    scaleX = 1f + envelope * scaleBoost * 0.95f,
                    scaleY = 1f + envelope * scaleBoost * 0.95f,
                    rotationZ = cos(s) * 5.2f * intensity
                )
            }

            LyricsAnimationStyle.ORBIT -> {
                val phi = focusPhase * 1.2f + wordIndex * 0.85f
                val depthFactor = (sin(phi) + 1f) * 0.5f
                WordAnimationTransform(
                    translationX = cos(phi) * move * 0.45f,
                    translationY = sin(phi) * move * 0.55f - envelope * 2.5f * intensity,
                    scaleX = (0.90f + 0.12f * depthFactor) + envelope * scaleBoost * 0.9f,
                    scaleY = (0.90f + 0.12f * depthFactor) + envelope * scaleBoost * 0.9f,
                    rotationY = cos(phi) * 16f * depth,
                    alphaMultiplier = (0.68f + 0.32f * depthFactor).coerceIn(0.48f, 1f),
                    cameraDistanceFactor = camDist
                )
            }

            LyricsAnimationStyle.ATOM -> {
                val plane = wordIndex % 3
                val t = focusPhase * 1.45f + wordIndex * 1.1f
                val orbitOffset = sin(t) * move * 0.45f
                val dy = if (plane == 0) orbitOffset else if (plane == 1) orbitOffset * 0.6f else -orbitOffset * 0.6f
                WordAnimationTransform(
                    translationX = cos(t) * move * 0.28f,
                    translationY = dy - envelope * 2.5f * intensity,
                    scaleX = 0.94f + focusBell * (0.08f + scaleBoost * 1.0f),
                    scaleY = 0.94f + focusBell * (0.08f + scaleBoost * 1.0f),
                    rotationZ = when (plane) {
                        1 -> 5.5f * sin(t) * intensity
                        2 -> -5.5f * sin(t) * intensity
                        else -> 0f
                    },
                    cameraDistanceFactor = camDist
                )
            }

            LyricsAnimationStyle.TUNNEL -> {
                val dist = absRel.coerceAtMost(4f) / 4f
                val zoom = (0.76f + 0.24f * (1f - dist)) + focusBell * scaleBoost * 1.45f
                WordAnimationTransform(
                    translationX = normPos * dist * -move * 0.6f,
                    translationY = -focusBell * 3.5f * intensity,
                    scaleX = zoom,
                    scaleY = zoom,
                    alphaMultiplier = (0.48f + 0.52f * focusBell).coerceIn(0.35f, 1f),
                    cameraDistanceFactor = camDist
                )
            }

            LyricsAnimationStyle.CUBE -> {
                val faceFlip = if (isActive) (1f - clampedProgress) * 58f * depth else if (isDone) -10f * depth else 16f * depth
                val sc = 0.94f + focusBell * (0.08f + scaleBoost * 0.95f)
                WordAnimationTransform(
                    translationY = -envelope * 3.2f * intensity,
                    scaleX = sc,
                    scaleY = sc,
                    rotationX = faceFlip.coerceIn(-68f, 68f),
                    rotationY = (relOffset * 8f * depth).coerceIn(-28f, 28f),
                    alphaMultiplier = (0.64f + 0.36f * focusBell).coerceIn(0.45f, 1f),
                    cameraDistanceFactor = camDist
                )
            }
        }

        // Clamp final outputs cleanly so layout/GPU remain rock-solid across all slider extremes
        return raw.copy(
            translationX = raw.translationX.coerceIn(-48f, 48f),
            translationY = raw.translationY.coerceIn(-42f, 42f),
            scaleX = raw.scaleX.coerceIn(0.65f, 1.65f),
            scaleY = raw.scaleY.coerceIn(0.65f, 1.65f),
            rotationX = raw.rotationX.coerceIn(-75f, 75f),
            rotationY = raw.rotationY.coerceIn(-75f, 75f),
            rotationZ = raw.rotationZ.coerceIn(-40f, 40f),
            alphaMultiplier = raw.alphaMultiplier.coerceIn(0.25f, 1.0f),
            cameraDistanceFactor = raw.cameraDistanceFactor.coerceIn(6f, 24f)
        )
    }

    /**
     * Computes lightweight normalized decorative particle / rung / emoji markers for animations
     * that benefit from secondary visual accents behind the active lyric line.
     */
    fun computeEffectParticles(
        style: LyricsAnimationStyle,
        activeWordIndex: Int,
        wordCount: Int,
        wordProgress: Float,
        config: LyricsVisualConfig,
        lineText: String,
        reduceMotion: Boolean = false
    ): List<LyricsParticleMarker> {
        if (!config.animationEnabled || reduceMotion) return emptyList()
        val p = wordProgress.coerceIn(0f, 1f)
        val density = config.particleDensity.coerceIn(0f, 1f)
        val intensity = config.animationIntensity.coerceIn(0f, 1f)
        val safeCount = wordCount.coerceAtLeast(1)
        val anchorNx = if (activeWordIndex >= 0) {
            ((activeWordIndex + 0.5f) / safeCount.toFloat()).coerceIn(0.12f, 0.88f)
        } else 0.5f
        val phase = (activeWordIndex.coerceAtLeast(0) + p) * config.animationSpeed

        return when (style) {
            LyricsAnimationStyle.FIREWORKS -> {
                val count = (6 + (density * 14f).toInt()).coerceAtMost(20)
                val spread = 0.04f + p * 0.24f * (0.6f + intensity * 0.6f)
                val fade = (1f - p).pow(1.25f) * (0.45f + intensity * 0.55f)
                val dots = List(count) { i ->
                    val angle = (i.toFloat() / count) * TWO_PI + activeWordIndex * 0.7f
                    val jitter = 0.78f + ((i * 19) % 7) * 0.07f
                    LyricsParticleMarker(
                        nx = (anchorNx + cos(angle) * spread * jitter).coerceIn(0.02f, 0.98f),
                        ny = (0.5f + sin(angle) * spread * jitter * 1.45f).coerceIn(0.05f, 0.95f),
                        radiusFraction = 0.06f + (1f - p) * 0.05f,
                        alpha = fade.coerceIn(0f, 0.95f),
                        kind = ParticleKind.DOT
                    )
                }
                if (config.emojiEnabled) {
                    dots + buildEmojiDecorations(style, anchorNx, p, phase, config, lineText)
                } else {
                    dots
                }
            }

            LyricsAnimationStyle.SWARM -> {
                val count = (6 + (density * 12f).toInt()).coerceAtMost(18)
                List(count) { i ->
                    val t = phase * 2.2f + i * (TWO_PI / count)
                    val nx = (anchorNx + cos(t) * (0.14f + (i % 3) * 0.05f)).coerceIn(0.03f, 0.97f)
                    val ny = (0.5f + sin(t * 1.5f) * (0.28f + (i % 2) * 0.12f)).coerceIn(0.06f, 0.94f)
                    LyricsParticleMarker(
                        nx = nx,
                        ny = ny,
                        radiusFraction = 0.045f + (i % 3) * 0.015f,
                        alpha = (0.35f + 0.45f * sin(t).coerceIn(0f, 1f)) * intensity,
                        kind = ParticleKind.DOT
                    )
                }
            }

            LyricsAnimationStyle.SHATTER -> {
                val count = (5 + (density * 9f).toInt()).coerceAtMost(14)
                val burst = (1f - p).pow(1.8f)
                List(count) { i ->
                    val angle = (i.toFloat() / count) * TWO_PI + activeWordIndex * 0.9f
                    val dist = (0.04f + (1f - burst) * 0.18f) * (0.6f + intensity * 0.6f)
                    LyricsParticleMarker(
                        nx = (anchorNx + cos(angle) * dist).coerceIn(0.02f, 0.98f),
                        ny = (0.5f + sin(angle) * dist * 1.5f).coerceIn(0.04f, 0.96f),
                        radiusFraction = 0.06f + burst * 0.05f,
                        alpha = burst * 0.65f * intensity,
                        kind = ParticleKind.SHARD
                    )
                }
            }

            LyricsAnimationStyle.DNA -> {
                val rungs = (5 + (density * 7f).toInt()).coerceAtMost(12)
                List(rungs) { i ->
                    val nx = (i + 0.5f) / rungs.toFloat()
                    val t = i * 0.85f - phase * 1.55f
                    val amp = sin(t) * 0.34f * intensity
                    LyricsParticleMarker(
                        nx = nx,
                        ny = (0.5f + amp).coerceIn(0.08f, 0.92f),
                        targetNx = nx,
                        targetNy = (0.5f - amp).coerceIn(0.08f, 0.92f),
                        radiusFraction = 0.04f,
                        alpha = 0.32f + 0.28f * abs(cos(t)),
                        kind = ParticleKind.RING_LINE
                    )
                }
            }

            LyricsAnimationStyle.ATOM -> {
                val electrons = (3 + (density * 6f).toInt()).coerceAtMost(9)
                List(electrons) { i ->
                    val planeAngle = (i % 3) * (PI.toFloat() / 3f)
                    val t = phase * (2.0f + (i % 3) * 0.3f) + i * 2.1f
                    val rx = 0.38f
                    val ry = 0.26f
                    val lx = cos(t) * rx
                    val ly = sin(t) * ry
                    val rotX = lx * cos(planeAngle) - ly * sin(planeAngle)
                    val rotY = lx * sin(planeAngle) + ly * cos(planeAngle)
                    LyricsParticleMarker(
                        nx = (0.5f + rotX).coerceIn(0.04f, 0.96f),
                        ny = (0.5f + rotY).coerceIn(0.08f, 0.92f),
                        radiusFraction = 0.055f,
                        alpha = 0.45f + 0.40f * intensity,
                        kind = ParticleKind.DOT
                    )
                }
            }

            LyricsAnimationStyle.BLACK_HOLE -> {
                val count = (6 + (density * 10f).toInt()).coerceAtMost(16)
                List(count) { i ->
                    val baseAngle = (i.toFloat() / count) * TWO_PI + phase * 1.6f
                    val r = 0.08f + ((i + (1f - p) * 2f) % 4f) * 0.06f
                    LyricsParticleMarker(
                        nx = (anchorNx + cos(baseAngle) * r).coerceIn(0.02f, 0.98f),
                        ny = (0.5f + sin(baseAngle) * r * 1.4f).coerceIn(0.06f, 0.94f),
                        radiusFraction = 0.04f + (1f - r / 0.36f).coerceIn(0f, 1f) * 0.03f,
                        alpha = (0.28f + 0.50f * intensity * (1f - r / 0.36f).coerceIn(0f, 1f)),
                        kind = ParticleKind.DOT
                    )
                }
            }

            LyricsAnimationStyle.FISHEYE_EMOJI,
            LyricsAnimationStyle.EMOJI_STACK,
            LyricsAnimationStyle.ORBIT -> {
                if (!config.emojiEnabled) return emptyList()
                buildEmojiDecorations(style, anchorNx, p, phase, config, lineText)
            }

            LyricsAnimationStyle.PARTICLE_REVEAL -> {
                val count = (8 + (density * 14f).toInt()).coerceAtMost(22)
                val converge = (1f - (p / 0.65f).coerceIn(0f, 1f))
                List(count) { i ->
                    val angle = (i.toFloat() / count) * TWO_PI + activeWordIndex * 0.5f
                    val dist = (0.03f + converge * 0.26f) * (0.65f + intensity * 0.55f)
                    LyricsParticleMarker(
                        nx = (anchorNx + cos(angle) * dist).coerceIn(0.02f, 0.98f),
                        ny = (0.5f + sin(angle) * dist * 1.4f).coerceIn(0.05f, 0.95f),
                        radiusFraction = 0.045f + converge * 0.045f,
                        alpha = (0.28f + 0.62f * converge) * intensity,
                        kind = ParticleKind.DOT
                    )
                }
            }

            LyricsAnimationStyle.SHIMMER_REVEAL,
            LyricsAnimationStyle.LIGHT_SWEEP -> {
                val count = (4 + (density * 6f).toInt()).coerceAtMost(10)
                val sweepX = (p * 1.15f - 0.08f).coerceIn(0.04f, 0.96f)
                List(count) { i ->
                    val offset = (i - count / 2f) * 0.035f
                    val ny = (0.25f + ((i * 29) % 50) / 100f).coerceIn(0.12f, 0.88f)
                    LyricsParticleMarker(
                        nx = (sweepX + offset).coerceIn(0.03f, 0.97f),
                        ny = ny,
                        radiusFraction = 0.05f + (if (i % 2 == 0) 0.025f else 0f),
                        alpha = (sin(p * PI.toFloat()).coerceIn(0f, 1f) * 0.65f * intensity),
                        kind = ParticleKind.SHARD
                    )
                }
            }

            LyricsAnimationStyle.GLITCH_REVEAL -> {
                if (p > 0.45f) return emptyList()
                val count = (4 + (density * 8f).toInt()).coerceAtMost(12)
                val strength = 1f - (p / 0.45f)
                List(count) { i ->
                    val hash = ((i * 37 + (p * 23f).toInt()) % 100) / 100f
                    LyricsParticleMarker(
                        nx = (0.08f + hash * 0.84f).coerceIn(0.04f, 0.96f),
                        ny = (0.18f + ((i * 53) % 64) / 100f).coerceIn(0.10f, 0.90f),
                        radiusFraction = 0.055f * strength,
                        alpha = (0.35f + 0.50f * strength) * intensity,
                        kind = ParticleKind.SHARD
                    )
                }
            }

            LyricsAnimationStyle.RIPPLE_REVEAL -> {
                val count = (6 + (density * 10f).toInt()).coerceAtMost(16)
                val radius = 0.05f + p * 0.36f
                List(count) { i ->
                    val angle = (i.toFloat() / count) * TWO_PI
                    LyricsParticleMarker(
                        nx = (0.5f + cos(angle) * radius).coerceIn(0.03f, 0.97f),
                        ny = (0.5f + sin(angle) * radius * 0.9f).coerceIn(0.06f, 0.94f),
                        radiusFraction = 0.042f + (1f - p) * 0.03f,
                        alpha = ((1f - p) * 0.72f * intensity).coerceIn(0f, 0.85f),
                        kind = ParticleKind.DOT
                    )
                }
            }

            else -> {
                if (style.supportsEmoji && config.emojiEnabled) {
                    buildEmojiDecorations(style, anchorNx, p, phase, config, lineText)
                } else {
                    emptyList()
                }
            }
        }
    }

    private fun buildEmojiDecorations(
        style: LyricsAnimationStyle,
        anchorNx: Float,
        wordProgress: Float,
        phase: Float,
        config: LyricsVisualConfig,
        lineText: String
    ): List<LyricsParticleMarker> {
        val pack = resolveEmojiPack(lineText)
        val count = (1 + (config.emojiDensity.coerceIn(0.1f, 1f) * 4f).toInt()).coerceIn(1, 5)
        val size = config.emojiSizeMultiplier.coerceIn(0.6f, 1.6f)
        return List(count) { i ->
            val emoji = pack[i % pack.size]
            when (style) {
                LyricsAnimationStyle.EMOJI_STACK -> {
                    val stackX = (anchorNx + if (i % 2 == 0) 0.14f else -0.14f).coerceIn(0.05f, 0.95f)
                    val stackY = (0.72f - i * 0.16f - sin(wordProgress * PI.toFloat()) * 0.14f).coerceIn(0.08f, 0.92f)
                    LyricsParticleMarker(
                        nx = stackX,
                        ny = stackY,
                        radiusFraction = 0.22f * size,
                        alpha = (0.72f - i * 0.10f).coerceIn(0.32f, 0.92f),
                        kind = ParticleKind.EMOJI,
                        emoji = emoji
                    )
                }
                else -> {
                    val angle = phase * 1.1f + i * (TWO_PI / count)
                    val r = 0.22f + (i % 2) * 0.08f
                    LyricsParticleMarker(
                        nx = (anchorNx + cos(angle) * r).coerceIn(0.05f, 0.95f),
                        ny = (0.5f + sin(angle) * r * 1.35f).coerceIn(0.08f, 0.92f),
                        radiusFraction = 0.20f * size,
                        alpha = (0.68f + 0.24f * sin(angle).coerceIn(0f, 1f)).coerceIn(0.35f, 0.92f),
                        kind = ParticleKind.EMOJI,
                        emoji = emoji
                    )
                }
            }
        }
    }

    /**
     * Restrained, context-appropriate decorative emoji set derived from lyric mood keywords.
     * Never alters or injects emojis into the actual synchronized lyric text.
     */
    fun resolveEmojiPack(lineText: String): List<String> {
        val lower = lineText.lowercase()
        return when {
            lower.contains("love") || lower.contains("heart") -> listOf("✨", "💫", "❤️", "🌙")
            lower.contains("night") || lower.contains("moon") || lower.contains("light") || lower.contains("star") ->
                listOf("✨", "🌙", "⭐", "💫")
            lower.contains("fire") || lower.contains("burn") || lower.contains("hot") ->
                listOf("🔥", "✨", "⚡", "💫")
            lower.contains("rain") || lower.contains("tear") || lower.contains("cry") ->
                listOf("💧", "🌙", "✨", "🫧")
            lower.contains("dance") || lower.contains("party") || lower.contains("beat") ->
                listOf("🎶", "✨", "🎧", "💫")
            else -> listOf("✨", "🎵", "💫", "🎶")
        }
    }

    /**
     * Computes horizontal/vertical distance helper for tests and diagnostics.
     */
    fun magnitude(t: WordAnimationTransform): Float =
        sqrt(t.translationX * t.translationX + t.translationY * t.translationY) +
            abs(t.scaleX - 1f) * 10f + abs(t.rotationX) + abs(t.rotationY) + abs(t.rotationZ)
}
