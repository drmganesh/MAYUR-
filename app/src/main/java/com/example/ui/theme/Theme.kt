package com.example.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.model.ThemeMode
import ui.theme.DynamicColorPalette
import ui.theme.EditorialColors
import ui.theme.LocalDynamicColorPalette
import ui.theme.LocalEditorialColors
import ui.theme.LocalReduceAnimations

internal val SonoraAmoledColorScheme: ColorScheme = darkColorScheme(
    primary = SonoraGold,
    onPrimary = SonoraOnGold,
    primaryContainer = SonoraGoldDark,
    onPrimaryContainer = SonoraGoldLight,
    secondary = SonoraCyan,
    onSecondary = Color.Black,
    secondaryContainer = SonoraCyanDark,
    onSecondaryContainer = SonoraCyanGlow,
    tertiary = SonoraAmber,
    onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF5A3200),
    onTertiaryContainer = Color(0xFFFFDCBE),
    error = SonoraErrorDark,
    onError = SonoraOnErrorDark,
    errorContainer = SonoraErrorContainerDark,
    onErrorContainer = SonoraOnErrorContainerDark,
    background = SonoraBlack,
    onBackground = SonoraTextPrimary,
    surface = SonoraBlack,
    onSurface = SonoraTextPrimary,
    surfaceVariant = SonoraSurfaceDark,
    onSurfaceVariant = SonoraTextSecondary,
    surfaceContainerLowest = SonoraBlack,
    surfaceContainerLow = SonoraSurfaceContainerLowDark,
    surfaceContainer = SonoraSurfaceDark,
    surfaceContainerHigh = SonoraSurfaceElevated,
    surfaceContainerHighest = SonoraSurfaceHighlight,
    surfaceBright = SonoraSurfaceBrightDark,
    surfaceDim = SonoraBlack,
    inverseSurface = SonoraInverseSurfaceDark,
    inverseOnSurface = SonoraInverseOnSurfaceDark,
    inversePrimary = SonoraInversePrimaryDark,
    outline = SonoraCardBorder,
    outlineVariant = SonoraOutlineVariantDark,
    scrim = SonoraScrim
)

internal val SonoraDarkColorScheme: ColorScheme = darkColorScheme(
    primary = SonoraGold,
    onPrimary = SonoraOnGold,
    primaryContainer = SonoraGoldDark,
    onPrimaryContainer = SonoraGoldLight,
    secondary = SonoraCyan,
    onSecondary = Color.Black,
    secondaryContainer = SonoraCyanDark,
    onSecondaryContainer = SonoraCyanGlow,
    tertiary = SonoraAmber,
    onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF5A3200),
    onTertiaryContainer = Color(0xFFFFDCBE),
    error = SonoraErrorDark,
    onError = SonoraOnErrorDark,
    errorContainer = SonoraErrorContainerDark,
    onErrorContainer = SonoraOnErrorContainerDark,
    background = SonoraObsidian,
    onBackground = SonoraTextPrimary,
    surface = SonoraSurfaceDark,
    onSurface = SonoraTextPrimary,
    surfaceVariant = SonoraSurfaceElevated,
    onSurfaceVariant = SonoraTextSecondary,
    surfaceContainerLowest = SonoraSurfaceContainerLowestDark,
    surfaceContainerLow = SonoraSurfaceContainerLowDark,
    surfaceContainer = SonoraSurfaceElevated,
    surfaceContainerHigh = SonoraSurfaceHighlight,
    surfaceContainerHighest = SonoraSurfaceContainerHighestDark,
    surfaceBright = SonoraSurfaceBrightDark,
    surfaceDim = SonoraSurfaceDimDark,
    inverseSurface = SonoraInverseSurfaceDark,
    inverseOnSurface = SonoraInverseOnSurfaceDark,
    inversePrimary = SonoraInversePrimaryDark,
    outline = SonoraCardBorder,
    outlineVariant = SonoraOutlineVariantDark,
    scrim = SonoraScrim
)

internal val SonoraLightColorScheme: ColorScheme = lightColorScheme(
    primary = SonoraLightPrimary,
    onPrimary = Color.White,
    primaryContainer = SonoraLightPrimaryContainer,
    onPrimaryContainer = SonoraLightOnPrimaryContainer,
    secondary = SonoraCyanDark,
    onSecondary = Color.White,
    secondaryContainer = SonoraLightSecondaryContainer,
    onSecondaryContainer = SonoraLightOnSecondaryContainer,
    tertiary = SonoraLightTertiary,
    onTertiary = SonoraLightOnTertiary,
    tertiaryContainer = SonoraLightTertiaryContainer,
    onTertiaryContainer = SonoraLightOnTertiaryContainer,
    error = SonoraErrorLight,
    onError = SonoraOnErrorLight,
    errorContainer = SonoraErrorContainerLight,
    onErrorContainer = SonoraOnErrorContainerLight,
    background = SonoraLightBackground,
    onBackground = SonoraLightOnSurface,
    surface = SonoraLightSurface,
    onSurface = SonoraLightOnSurface,
    surfaceVariant = SonoraLightSurfaceVariant,
    onSurfaceVariant = SonoraLightOnSurfaceVariant,
    surfaceContainerLowest = SonoraLightContainerLowest,
    surfaceContainerLow = SonoraLightContainerLow,
    surfaceContainer = SonoraLightContainer,
    surfaceContainerHigh = SonoraLightContainerHigh,
    surfaceContainerHighest = SonoraLightContainerHighest,
    surfaceBright = SonoraLightSurfaceBright,
    surfaceDim = SonoraLightSurfaceDim,
    inverseSurface = SonoraLightInverseSurface,
    inverseOnSurface = SonoraLightInverseOnSurface,
    inversePrimary = SonoraLightInversePrimary,
    outline = SonoraLightOutline,
    outlineVariant = SonoraLightOutlineVariant,
    scrim = SonoraScrim
)

/**
 * Projects [EditorialColors] onto a complete Material 3 [ColorScheme] with distinct
 * primary, secondary, tertiary, container, surface elevation, inverse, and error roles.
 */
fun editorialToColorScheme(colors: EditorialColors): ColorScheme {
    val distinctSecondary = if (colors.tertiaryAccent != colors.accentStrong) {
        colors.tertiaryAccent
    } else {
        MayurM3Contrast.blendTonal(colors.accentStrong, colors.textPrimary, 0.22f)
    }
    val onSecondary = MayurM3Contrast.onColorFor(distinctSecondary)
    val tertiaryContainer = if (colors.isDark) {
        MayurM3Contrast.blendTonal(colors.surfaceElevated, colors.tertiaryAccent, 0.28f)
    } else {
        MayurM3Contrast.blendTonal(colors.surface, colors.tertiaryAccent, 0.22f)
    }
    val onTertiaryContainer = MayurM3Contrast.onColorFor(tertiaryContainer)
    val outlineVariant = colors.cardBorder.copy(alpha = if (colors.isDark) 0.55f else 0.72f)
    val containerLowest = if (colors.isDark) {
        MayurM3Contrast.blendTonal(colors.background, Color.Black, 0.35f)
    } else {
        Color.White
    }
    val containerHighest = if (colors.isDark) {
        MayurM3Contrast.blendTonal(colors.surfaceTinted, colors.accentStrong, 0.10f)
    } else {
        MayurM3Contrast.blendTonal(colors.surfaceTinted, colors.textPrimary, 0.08f)
    }
    val inverseSurface = if (colors.isDark) SonoraInverseSurfaceDark else SonoraLightInverseSurface
    val inverseOnSurface = if (colors.isDark) SonoraInverseOnSurfaceDark else SonoraLightInverseOnSurface
    val inversePrimary = if (colors.isDark) {
        MayurM3Contrast.blendTonal(colors.accentStrong, Color.Black, 0.35f)
    } else {
        MayurM3Contrast.blendTonal(colors.accentStrong, Color.White, 0.45f)
    }

    return if (colors.isDark) {
        darkColorScheme(
            primary = colors.accentStrong,
            onPrimary = MayurM3Contrast.onColorFor(colors.accentStrong),
            primaryContainer = colors.accentPill,
            onPrimaryContainer = MayurM3Contrast.onColorFor(colors.accentPill),
            secondary = distinctSecondary,
            onSecondary = onSecondary,
            secondaryContainer = colors.secondarySurface,
            onSecondaryContainer = colors.textPrimary,
            tertiary = colors.tertiaryAccent,
            onTertiary = MayurM3Contrast.onColorFor(colors.tertiaryAccent),
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            error = SonoraErrorDark,
            onError = SonoraOnErrorDark,
            errorContainer = SonoraErrorContainerDark,
            onErrorContainer = SonoraOnErrorContainerDark,
            background = colors.background,
            onBackground = colors.textPrimary,
            surface = colors.surface,
            onSurface = colors.textPrimary,
            surfaceVariant = colors.secondarySurface,
            onSurfaceVariant = colors.textSecondary,
            surfaceContainerLowest = containerLowest,
            surfaceContainerLow = colors.surface,
            surfaceContainer = colors.surfaceElevated,
            surfaceContainerHigh = colors.surfaceTinted,
            surfaceContainerHighest = containerHighest,
            surfaceBright = MayurM3Contrast.blendTonal(colors.surfaceTinted, Color.White, 0.08f),
            surfaceDim = containerLowest,
            inverseSurface = inverseSurface,
            inverseOnSurface = inverseOnSurface,
            inversePrimary = inversePrimary,
            outline = colors.cardBorder,
            outlineVariant = outlineVariant,
            scrim = SonoraScrim
        )
    } else {
        lightColorScheme(
            primary = colors.accentStrong,
            onPrimary = MayurM3Contrast.onColorFor(colors.accentStrong),
            primaryContainer = colors.accentPill,
            onPrimaryContainer = MayurM3Contrast.onColorFor(colors.accentPill),
            secondary = distinctSecondary,
            onSecondary = onSecondary,
            secondaryContainer = colors.secondarySurface,
            onSecondaryContainer = colors.textPrimary,
            tertiary = colors.tertiaryAccent,
            onTertiary = MayurM3Contrast.onColorFor(colors.tertiaryAccent),
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            error = SonoraErrorLight,
            onError = SonoraOnErrorLight,
            errorContainer = SonoraErrorContainerLight,
            onErrorContainer = SonoraOnErrorContainerLight,
            background = colors.background,
            onBackground = colors.textPrimary,
            surface = colors.surface,
            onSurface = colors.textPrimary,
            surfaceVariant = colors.secondarySurface,
            onSurfaceVariant = colors.textSecondary,
            surfaceContainerLowest = containerLowest,
            surfaceContainerLow = colors.surface,
            surfaceContainer = colors.surfaceElevated,
            surfaceContainerHigh = colors.surfaceTinted,
            surfaceContainerHighest = containerHighest,
            surfaceBright = Color.White,
            surfaceDim = MayurM3Contrast.blendTonal(colors.background, colors.textPrimary, 0.06f),
            inverseSurface = inverseSurface,
            inverseOnSurface = inverseOnSurface,
            inversePrimary = inversePrimary,
            outline = colors.cardBorder,
            outlineVariant = outlineVariant,
            scrim = SonoraScrim
        )
    }
}

/**
 * Resolves system Material You dynamic colors on Android 12+ (API 31+) with safe fallback on API 26–30.
 */
@Composable
fun resolvePlatformDynamicColorScheme(darkTheme: Boolean = isSystemInDarkTheme()): ColorScheme {
    val context = LocalContext.current
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        if (darkTheme) SonoraDarkColorScheme else SonoraLightColorScheme
    }
}

/**
 * Projects a Material You [ColorScheme] into [EditorialColors] so both official M3 components
 * and custom MAYUR music surfaces reflect system wallpaper tones when [ThemeMode.DYNAMIC_YOU] is active.
 */
fun colorSchemeToEditorialColors(scheme: ColorScheme, isDark: Boolean): EditorialColors {
    return EditorialColors(
        isDark = isDark,
        background = scheme.background,
        surface = scheme.surface,
        surfaceElevated = scheme.surfaceContainer,
        surfaceTinted = scheme.surfaceContainerHigh,
        accentPill = scheme.primaryContainer,
        onAccentPill = scheme.onPrimaryContainer,
        accentStrong = scheme.primary,
        onAccentStrong = scheme.onPrimary,
        textPrimary = scheme.onSurface,
        textSecondary = scheme.onSurfaceVariant,
        textMuted = scheme.onSurfaceVariant.copy(alpha = 0.72f),
        cardBorder = scheme.outlineVariant,
        floatingNavBackground = scheme.surfaceContainer,
        floatingNavIndicator = scheme.secondaryContainer,
        floatingNavActiveTint = scheme.onSecondaryContainer,
        floatingNavInactiveTint = scheme.onSurfaceVariant,
        miniPlayerBackground = scheme.surfaceContainerHigh,
        shadowColor = scheme.scrim,
        tertiaryAccent = scheme.tertiary,
        secondarySurface = scheme.surfaceContainerLow,
        gradientTop = scheme.surfaceContainerLow,
        gradientMiddle = scheme.background,
        gradientBottom = scheme.background,
        gradientEnabled = true
    )
}

@Composable
fun SonoraTheme(
    themeMode: ThemeMode = ThemeMode.AMOLED_BLACK,
    dynamicPalette: DynamicColorPalette? = null,
    editorialColors: EditorialColors? = null,
    reduceAnimations: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val usePlatformDynamicYou = themeMode == ThemeMode.DYNAMIC_YOU
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                val lightIcons = when {
                    usePlatformDynamicYou -> !systemDark
                    editorialColors != null -> !editorialColors.isDark
                    else -> themeMode == ThemeMode.LIGHT
                }
                controller.isAppearanceLightStatusBars = lightIcons
                controller.isAppearanceLightNavigationBars = lightIcons
            }
        }
    }

    if (usePlatformDynamicYou) {
        val m3Scheme = resolvePlatformDynamicColorScheme(darkTheme = systemDark)
        val dynamicEditorial = colorSchemeToEditorialColors(m3Scheme, isDark = systemDark)
        val animatedDynamicPalette = ui.theme.rememberAnimatedDynamicPalette(
            palette = dynamicPalette ?: DynamicColorPalette.default(),
            animationDurationMs = if (reduceAnimations) 0 else 600
        )
        CompositionLocalProvider(
            LocalDynamicColorPalette provides animatedDynamicPalette,
            LocalEditorialColors provides dynamicEditorial,
            LocalReduceAnimations provides reduceAnimations
        ) {
            MaterialTheme(
                colorScheme = m3Scheme,
                typography = Typography,
                shapes = SonoraShapes,
                content = content
            )
        }
        return
    }

    val activeEditorial = editorialColors ?: EditorialColors.default()

    if (editorialColors != null) {
        val m3Scheme = editorialToColorScheme(editorialColors)
        val animatedDynamicPalette = ui.theme.rememberAnimatedDynamicPalette(
            palette = dynamicPalette ?: DynamicColorPalette.default(),
            animationDurationMs = if (reduceAnimations) 0 else 600
        )
        CompositionLocalProvider(
            LocalDynamicColorPalette provides animatedDynamicPalette,
            LocalEditorialColors provides editorialColors,
            LocalReduceAnimations provides reduceAnimations
        ) {
            MaterialTheme(
                colorScheme = m3Scheme,
                typography = Typography,
                shapes = SonoraShapes,
                content = content
            )
        }
        return
    }

    if (dynamicPalette != null) {
        ui.theme.DynamicTheme(
            palette = dynamicPalette,
            themeMode = themeMode,
            content = {
                CompositionLocalProvider(
                    LocalEditorialColors provides activeEditorial,
                    LocalReduceAnimations provides reduceAnimations
                ) {
                    content()
                }
            }
        )
        return
    }

    val colorScheme = when (themeMode) {
        ThemeMode.AMOLED_BLACK -> SonoraAmoledColorScheme
        ThemeMode.DARK -> SonoraDarkColorScheme
        ThemeMode.LIGHT -> SonoraLightColorScheme
        ThemeMode.DYNAMIC_YOU -> resolvePlatformDynamicColorScheme(darkTheme = systemDark)
    }

    CompositionLocalProvider(
        LocalDynamicColorPalette provides DynamicColorPalette.default(),
        LocalEditorialColors provides activeEditorial,
        LocalReduceAnimations provides reduceAnimations
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = SonoraShapes,
            content = content
        )
    }
}

