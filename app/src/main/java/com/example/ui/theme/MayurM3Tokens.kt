package com.example.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * Centralized Material Design 3 motion, spacing, and contrast helpers for MAYUR.
 *
 * Aligns motion easing curves and timing with official M3 specifications
 * (https://m3.material.io/styles/motion/easing-and-duration/tokens-specs).
 */
object MayurM3Motion {
    val Emphasized: Easing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)
    val EmphasizedDecelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    val EmphasizedAccelerate: Easing = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)
    val Standard: Easing = FastOutSlowInEasing
    val StandardDecelerate: Easing = CubicBezierEasing(0.0f, 0.0f, 0.0f, 1.0f)
    val StandardAccelerate: Easing = CubicBezierEasing(0.3f, 0.0f, 1.0f, 1.0f)

    const val ShortDurationMs = 150
    const val MediumDurationMs = 300
    const val LongDurationMs = 450
    const val ExtraLongDurationMs = 600
}

/**
 * Standard Material 3 accessibility & color contrast utilities (WCAG 2.1 relative luminance).
 */
object MayurM3Contrast {
    const val MinBodyTextRatio = 4.5f
    const val MinLargeTextAndUiRatio = 3.0f

    fun contrastRatio(foreground: Color, background: Color): Float {
        val fgLum = foreground.luminance()
        val bgLum = background.luminance()
        val lighter = maxOf(fgLum, bgLum)
        val darker = minOf(fgLum, bgLum)
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    /**
     * Derives an accessible foreground color (light or dark) for any dynamic container color.
     */
    fun onColorFor(container: Color, lightOn: Color = Color(0xFFF6F7FB), darkOn: Color = Color(0xFF101318)): Color {
        val lightRatio = contrastRatio(lightOn, container)
        val darkRatio = contrastRatio(darkOn, container)
        return if (lightRatio >= darkRatio) lightOn else darkOn
    }

    /**
     * Blends [tint] into [base] using [amount] (0f..1f) for deterministic M3 tonal surface elevation steps.
     */
    fun blendTonal(base: Color, tint: Color, amount: Float): Color {
        val t = amount.coerceIn(0f, 1f)
        return Color(
            red = base.red + (tint.red - base.red) * t,
            green = base.green + (tint.green - base.green) * t,
            blue = base.blue + (tint.blue - base.blue) * t,
            alpha = 1f
        )
    }
}
