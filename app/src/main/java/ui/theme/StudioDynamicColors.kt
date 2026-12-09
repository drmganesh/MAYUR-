package ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import domain.color.StudioDynamicColorPalette

/**
 * Shared CompositionLocal supplying the active, smoothly animated album-art studio palette
 * to both Equalizer and Audio Studio (Cinematic 8D and 360 Audio).
 */
val LocalStudioDynamicColors = compositionLocalOf { StudioDynamicColorPalette.default() }

/**
 * Smoothly crossfades every adaptive color role in [StudioDynamicColorPalette] when the
 * currently playing song changes, preventing harsh flashing and respecting reduced-motion
 * accessibility preferences. Purely visual — zero side effects on DSP or playback state.
 */
@Composable
fun rememberAnimatedStudioDynamicPalette(
    targetPalette: StudioDynamicColorPalette,
    durationMs: Int = 550
): StudioDynamicColorPalette {
    val reduceAnimations = LocalReduceAnimations.current
    val effectiveDuration = if (reduceAnimations) 0 else durationMs.coerceIn(150, 900)
    val spec = remember(effectiveDuration) {
        tween<androidx.compose.ui.graphics.Color>(
            durationMillis = effectiveDuration,
            easing = FastOutSlowInEasing
        )
    }

    val primaryAccent by animateColorAsState(targetPalette.primaryAccent, spec, label = "studio_primary")
    val secondaryAccent by animateColorAsState(targetPalette.secondaryAccent, spec, label = "studio_secondary")
    val supportingAccent by animateColorAsState(targetPalette.supportingAccent, spec, label = "studio_supporting")
    val darkSurfaceTint by animateColorAsState(targetPalette.darkSurfaceTint, spec, label = "studio_surface_tint")
    val cardHighlightBorder by animateColorAsState(targetPalette.cardHighlightBorder, spec, label = "studio_card_border")
    val highlightColor by animateColorAsState(targetPalette.highlightColor, spec, label = "studio_highlight")
    val limiterAccent by animateColorAsState(targetPalette.limiterAccent, spec, label = "studio_limiter")
    val volumeAccent by animateColorAsState(targetPalette.volumeAccent, spec, label = "studio_volume")
    val onPrimaryAccent by animateColorAsState(targetPalette.onPrimaryAccent, spec, label = "studio_on_primary")
    val onSecondaryAccent by animateColorAsState(targetPalette.onSecondaryAccent, spec, label = "studio_on_secondary")

    return remember(
        primaryAccent,
        secondaryAccent,
        supportingAccent,
        darkSurfaceTint,
        cardHighlightBorder,
        highlightColor,
        limiterAccent,
        volumeAccent,
        onPrimaryAccent,
        onSecondaryAccent,
        targetPalette.artworkKey,
        targetPalette.isFallback,
        targetPalette.isMonochromeSource
    ) {
        StudioDynamicColorPalette(
            primaryAccent = primaryAccent,
            secondaryAccent = secondaryAccent,
            supportingAccent = supportingAccent,
            darkSurfaceTint = darkSurfaceTint,
            cardHighlightBorder = cardHighlightBorder,
            highlightColor = highlightColor,
            limiterAccent = limiterAccent,
            volumeAccent = volumeAccent,
            onPrimaryAccent = onPrimaryAccent,
            onSecondaryAccent = onSecondaryAccent,
            artworkKey = targetPalette.artworkKey,
            isFallback = targetPalette.isFallback,
            isMonochromeSource = targetPalette.isMonochromeSource
        )
    }
}

/**
 * Provides a smoothly animated [StudioDynamicColorPalette] to Equalizer or Audio Studio content.
 */
@Composable
fun ProvideStudioDynamicColors(
    palette: StudioDynamicColorPalette,
    animationDurationMs: Int = 550,
    content: @Composable () -> Unit
) {
    val animated = rememberAnimatedStudioDynamicPalette(
        targetPalette = palette,
        durationMs = animationDurationMs
    )
    CompositionLocalProvider(LocalStudioDynamicColors provides animated, content = content)
}
