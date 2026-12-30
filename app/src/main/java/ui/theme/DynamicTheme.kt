package ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import com.example.model.ThemeMode
import com.example.ui.theme.MayurM3Contrast
import com.example.ui.theme.SonoraErrorContainerDark
import com.example.ui.theme.SonoraErrorContainerLight
import com.example.ui.theme.SonoraErrorDark
import com.example.ui.theme.SonoraErrorLight
import com.example.ui.theme.SonoraInverseOnSurfaceDark
import com.example.ui.theme.SonoraInverseSurfaceDark
import com.example.ui.theme.SonoraLightInverseOnSurface
import com.example.ui.theme.SonoraLightInverseSurface
import com.example.ui.theme.SonoraOnErrorContainerDark
import com.example.ui.theme.SonoraOnErrorContainerLight
import com.example.ui.theme.SonoraOnErrorDark
import com.example.ui.theme.SonoraOnErrorLight
import com.example.ui.theme.SonoraScrim
import com.example.ui.theme.SonoraShapes
import com.example.ui.theme.Typography

/**
 * CompositionLocal providing access to the current active DynamicColorPalette.
 */
val LocalDynamicColorPalette = compositionLocalOf {
    DynamicColorPalette.default()
}

@Composable
fun rememberAnimatedDynamicPalette(
    palette: DynamicColorPalette,
    animationDurationMs: Int = 600
): DynamicColorPalette {
    if (animationDurationMs <= 0) return palette
    val animSpec = tween<Color>(durationMillis = animationDurationMs, easing = FastOutSlowInEasing)

    val animPrimary by animateColorAsState(targetValue = palette.primary, animationSpec = animSpec, label = "dynPrimary")
    val animOnPrimary by animateColorAsState(targetValue = palette.onPrimary, animationSpec = animSpec, label = "dynOnPrimary")
    val animSecondary by animateColorAsState(targetValue = palette.secondary, animationSpec = animSpec, label = "dynSecondary")
    val animOnSecondary by animateColorAsState(targetValue = palette.onSecondary, animationSpec = animSpec, label = "dynOnSecondary")
    val animTertiary by animateColorAsState(targetValue = palette.tertiary, animationSpec = animSpec, label = "dynTertiary")
    val animOnTertiary by animateColorAsState(targetValue = palette.onTertiary, animationSpec = animSpec, label = "dynOnTertiary")
    val animAccent by animateColorAsState(targetValue = palette.accent, animationSpec = animSpec, label = "dynAccent")
    val animBackground by animateColorAsState(targetValue = palette.background, animationSpec = animSpec, label = "dynBackground")
    val animOnBackground by animateColorAsState(targetValue = palette.onBackground, animationSpec = animSpec, label = "dynOnBackground")
    val animSurface by animateColorAsState(targetValue = palette.surface, animationSpec = animSpec, label = "dynSurface")
    val animOnSurface by animateColorAsState(targetValue = palette.onSurface, animationSpec = animSpec, label = "dynOnSurface")
    val animSurfaceVariant by animateColorAsState(targetValue = palette.surfaceVariant, animationSpec = animSpec, label = "dynSurfaceVariant")
    val animSecondarySurface by animateColorAsState(targetValue = palette.secondarySurface, animationSpec = animSpec, label = "dynSecSurface")
    val animElevatedSurface by animateColorAsState(targetValue = palette.elevatedSurface, animationSpec = animSpec, label = "dynElevSurface")
    val animCardBg by animateColorAsState(targetValue = palette.cardBackground, animationSpec = animSpec, label = "dynCardBg")
    val animCardBorder by animateColorAsState(targetValue = palette.cardBorder, animationSpec = animSpec, label = "dynCardBorder")
    val animOutline by animateColorAsState(targetValue = palette.outline, animationSpec = animSpec, label = "dynOutline")
    val animProgressBar by animateColorAsState(targetValue = palette.progressBar, animationSpec = animSpec, label = "dynProgressBar")
    val animSeekbarPlayed by animateColorAsState(targetValue = palette.seekbarPlayed, animationSpec = animSpec, label = "dynSeekbarPlayed")
    val animSeekbarRemaining by animateColorAsState(targetValue = palette.seekbarRemaining, animationSpec = animSpec, label = "dynSeekbarRemaining")
    val animPlaybackButton by animateColorAsState(targetValue = palette.playbackButton, animationSpec = animSpec, label = "dynPlaybackButton")
    val animOnPlaybackButton by animateColorAsState(targetValue = palette.onPlaybackButton, animationSpec = animSpec, label = "dynOnPlaybackButton")
    val animGlowColor by animateColorAsState(targetValue = palette.glowColor, animationSpec = animSpec, label = "dynGlowColor")
    val animGradTop by animateColorAsState(targetValue = palette.gradientTop, animationSpec = animSpec, label = "dynGradTop")
    val animGradMid by animateColorAsState(targetValue = palette.gradientMiddle, animationSpec = animSpec, label = "dynGradMid")
    val animGradBot by animateColorAsState(targetValue = palette.gradientBottom, animationSpec = animSpec, label = "dynGradBot")
    val animTextPrimary by animateColorAsState(targetValue = palette.textPrimary, animationSpec = animSpec, label = "dynTextPrimary")
    val animTextSecondary by animateColorAsState(targetValue = palette.textSecondary, animationSpec = animSpec, label = "dynTextSecondary")
    val animTextMuted by animateColorAsState(targetValue = palette.textMuted, animationSpec = animSpec, label = "dynTextMuted")
    val animSubtleTint by animateColorAsState(targetValue = palette.subtleTint, animationSpec = animSpec, label = "dynSubtleTint")

    return DynamicColorPalette(
        primary = animPrimary,
        onPrimary = animOnPrimary,
        secondary = animSecondary,
        onSecondary = animOnSecondary,
        accent = animAccent,
        background = animBackground,
        onBackground = animOnBackground,
        surface = animSurface,
        onSurface = animOnSurface,
        surfaceVariant = animSurfaceVariant,
        cardBackground = animCardBg,
        cardBorder = animCardBorder,
        progressBar = animProgressBar,
        seekbarPlayed = animSeekbarPlayed,
        seekbarRemaining = animSeekbarRemaining,
        playbackButton = animPlaybackButton,
        onPlaybackButton = animOnPlaybackButton,
        glowColor = animGlowColor,
        gradientTop = animGradTop,
        gradientMiddle = animGradMid,
        gradientBottom = animGradBot,
        textPrimary = animTextPrimary,
        textSecondary = animTextSecondary,
        textMuted = animTextMuted,
        subtleTint = animSubtleTint,
        tertiary = animTertiary,
        onTertiary = animOnTertiary,
        secondarySurface = animSecondarySurface,
        elevatedSurface = animElevatedSurface,
        outline = animOutline,
        isDarkPalette = palette.isDarkPalette,
        gradientEnabled = palette.gradientEnabled
    )
}

/**
 * Animated Dynamic Theme wrapper for SONORA.
 * Smoothly interpolates all interface colors (600ms default) when track or album art changes.
 */
@Composable
fun DynamicTheme(
    palette: DynamicColorPalette,
    themeMode: ThemeMode = ThemeMode.AMOLED_BLACK,
    animationDurationMs: Int = 600,
    content: @Composable () -> Unit
) {
    val animatedPalette = rememberAnimatedDynamicPalette(palette, animationDurationMs)

    val useLight = !palette.isDarkPalette || themeMode == ThemeMode.LIGHT
    val m3ColorScheme: ColorScheme = if (useLight) {
        val secondaryContainer = MayurM3Contrast.blendTonal(animatedPalette.surface, animatedPalette.secondary, 0.18f)
        val tertiaryContainer = MayurM3Contrast.blendTonal(animatedPalette.surface, animatedPalette.tertiary, 0.20f)
        val highestContainer = MayurM3Contrast.blendTonal(animatedPalette.elevatedSurface, animatedPalette.textPrimary, 0.08f)
        lightColorScheme(
            primary = animatedPalette.primary,
            onPrimary = MayurM3Contrast.onColorFor(animatedPalette.primary),
            primaryContainer = animatedPalette.secondarySurface,
            onPrimaryContainer = MayurM3Contrast.onColorFor(animatedPalette.secondarySurface),
            secondary = animatedPalette.secondary,
            onSecondary = MayurM3Contrast.onColorFor(animatedPalette.secondary),
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = MayurM3Contrast.onColorFor(secondaryContainer),
            tertiary = animatedPalette.tertiary,
            onTertiary = MayurM3Contrast.onColorFor(animatedPalette.tertiary),
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = MayurM3Contrast.onColorFor(tertiaryContainer),
            error = SonoraErrorLight,
            onError = SonoraOnErrorLight,
            errorContainer = SonoraErrorContainerLight,
            onErrorContainer = SonoraOnErrorContainerLight,
            background = animatedPalette.background,
            onBackground = animatedPalette.onBackground,
            surface = animatedPalette.surface,
            onSurface = animatedPalette.onSurface,
            surfaceVariant = animatedPalette.surfaceVariant,
            onSurfaceVariant = animatedPalette.textSecondary,
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = animatedPalette.surface,
            surfaceContainer = animatedPalette.elevatedSurface,
            surfaceContainerHigh = animatedPalette.secondarySurface,
            surfaceContainerHighest = highestContainer,
            surfaceBright = Color.White,
            surfaceDim = MayurM3Contrast.blendTonal(animatedPalette.background, animatedPalette.textPrimary, 0.06f),
            inverseSurface = SonoraLightInverseSurface,
            inverseOnSurface = SonoraLightInverseOnSurface,
            inversePrimary = MayurM3Contrast.blendTonal(animatedPalette.primary, Color.White, 0.45f),
            outline = animatedPalette.outline,
            outlineVariant = animatedPalette.outline.copy(alpha = 0.65f),
            scrim = SonoraScrim
        )
    } else {
        val secondaryContainer = MayurM3Contrast.blendTonal(animatedPalette.elevatedSurface, animatedPalette.secondary, 0.25f)
        val tertiaryContainer = MayurM3Contrast.blendTonal(animatedPalette.elevatedSurface, animatedPalette.tertiary, 0.25f)
        val highestContainer = MayurM3Contrast.blendTonal(animatedPalette.elevatedSurface, animatedPalette.primary, 0.12f)
        val lowestContainer = MayurM3Contrast.blendTonal(animatedPalette.background, Color.Black, 0.35f)
        darkColorScheme(
            primary = animatedPalette.primary,
            onPrimary = MayurM3Contrast.onColorFor(animatedPalette.primary),
            primaryContainer = animatedPalette.cardBackground,
            onPrimaryContainer = MayurM3Contrast.onColorFor(animatedPalette.cardBackground),
            secondary = animatedPalette.secondary,
            onSecondary = MayurM3Contrast.onColorFor(animatedPalette.secondary),
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = MayurM3Contrast.onColorFor(secondaryContainer),
            tertiary = animatedPalette.tertiary,
            onTertiary = MayurM3Contrast.onColorFor(animatedPalette.tertiary),
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = MayurM3Contrast.onColorFor(tertiaryContainer),
            error = SonoraErrorDark,
            onError = SonoraOnErrorDark,
            errorContainer = SonoraErrorContainerDark,
            onErrorContainer = SonoraOnErrorContainerDark,
            background = animatedPalette.background,
            onBackground = animatedPalette.onBackground,
            surface = animatedPalette.surface,
            onSurface = animatedPalette.onSurface,
            surfaceVariant = animatedPalette.surfaceVariant,
            onSurfaceVariant = animatedPalette.textSecondary,
            surfaceContainerLowest = lowestContainer,
            surfaceContainerLow = animatedPalette.surface,
            surfaceContainer = animatedPalette.elevatedSurface,
            surfaceContainerHigh = animatedPalette.secondarySurface,
            surfaceContainerHighest = highestContainer,
            surfaceBright = MayurM3Contrast.blendTonal(animatedPalette.elevatedSurface, Color.White, 0.08f),
            surfaceDim = lowestContainer,
            inverseSurface = SonoraInverseSurfaceDark,
            inverseOnSurface = SonoraInverseOnSurfaceDark,
            inversePrimary = MayurM3Contrast.blendTonal(animatedPalette.primary, Color.Black, 0.35f),
            outline = animatedPalette.outline,
            outlineVariant = animatedPalette.outline.copy(alpha = 0.55f),
            scrim = SonoraScrim
        )
    }

    CompositionLocalProvider(LocalDynamicColorPalette provides animatedPalette) {
        MaterialTheme(
            colorScheme = m3ColorScheme,
            typography = Typography,
            shapes = SonoraShapes,
            content = content
        )
    }
}
