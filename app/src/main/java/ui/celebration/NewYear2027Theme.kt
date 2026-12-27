package ui.celebration

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import data.preferences.NewYear2027Settings
import domain.celebration.NewYear2027Intensity
import domain.celebration.NewYear2027Policy
import ui.theme.EditorialColors

/**
 * Curated seasonal color tokens for MAYUR's temporary New Year 2027 Special Edition.
 * Pairs midnight navy and deep obsidian surfaces with champagne gold and soft silver accents.
 */
object NewYear2027Palette {
    val MidnightObsidian = Color(0xFF060913)
    val MidnightNavy = Color(0xFF0B1224)
    val MidnightElevated = Color(0xFF131D35)
    val MidnightSurfaceTinted = Color(0xFF1A243E)
    val MidnightBorder = Color(0xFF3A3528)

    val ChampagneGold = Color(0xFFF3D07A)
    val BrightGold = Color(0xFFFFDF8E)
    val WarmGold = Color(0xFFD8A94B)
    val DeepGoldContainer = Color(0xFF332917)
    val SoftChampagne = Color(0xFFFBEBC6)
    val SilverAccent = Color(0xFFC8D2E3)
    val WarmIvory = Color(0xFFFFFAF0)
    val MutedChampagne = Color(0xFFB7B1A2)
    val OnGoldInk = Color(0xFF12100A)
}

/**
 * Live seasonal runtime state distributed via [LocalNewYear2027State] across every screen.
 * Strictly becomes inactive outside 27 Dec 2026 – 01 Jan 2027 (user local timezone) or
 * whenever the user disables the seasonal theme in Settings.
 */
@Immutable
data class NewYear2027RuntimeState(
    val phase: NewYear2027Policy.Phase = NewYear2027Policy.Phase.INACTIVE,
    val settings: NewYear2027Settings = NewYear2027Settings.DEFAULT,
    val globalReduceAnimations: Boolean = false
) {
    /** True when the temporary seasonal visual layer should be applied across MAYUR. */
    val isSeasonalVisualActive: Boolean
        get() = phase.isSeasonalThemeActive && settings.seasonalThemeEnabled

    /** True when ambient floating particles/sparkles should render (pauses if disabled or reduced). */
    val isAmbientEffectsActive: Boolean
        get() = isSeasonalVisualActive && settings.ambientEffectsEnabled

    /** True when decorative motion (shimmer, floating drift, gentle firework blooms) may animate. */
    val isDecorativeMotionEnabled: Boolean
        get() = isSeasonalVisualActive && settings.decorativeAnimationsEnabled && !globalReduceAnimations

    /** True when pre-New-Year countdown should appear on visible seasonal surfaces. */
    val shouldShowCountdown: Boolean
        get() = isSeasonalVisualActive && settings.showCountdown && phase.showCountdown

    /** True during 01 Jan 2027 (first 24h local time) when the Greeting Card is available. */
    val isGreetingCardWindow: Boolean
        get() = phase.isGreetingCardWindow

    /** True on 31 Dec 2026 and 01 Jan 2027 (full celebration intensity). */
    val isFullCelebration: Boolean
        get() = isSeasonalVisualActive && phase.isFullCelebration

    /** Effective blend strength scaled gently for preparation days vs. full celebration. */
    val effectiveThemeBlend: Float
        get() {
            if (!isSeasonalVisualActive) return 0f
            val phaseFactor = when (phase) {
                NewYear2027Policy.Phase.PREPARATION -> 0.72f
                NewYear2027Policy.Phase.EVE_CELEBRATION -> 0.96f
                NewYear2027Policy.Phase.NEW_YEAR_DAY_24H -> 1.0f
                NewYear2027Policy.Phase.INACTIVE -> 0f
            }
            return (settings.visualIntensity.themeBlendStrength * phaseFactor).coerceIn(0.35f, 1f)
        }

    /** Effective particle cap keeping CPU/GPU lightweight across Android 8+ devices. */
    val effectiveParticleCount: Int
        get() {
            if (!isAmbientEffectsActive) return 0
            val phaseScale = if (phase == NewYear2027Policy.Phase.PREPARATION) 0.65f else 1.0f
            return (settings.visualIntensity.particleCount * phaseScale).toInt().coerceIn(6, 28)
        }

    val effectiveEffectAlpha: Float
        get() {
            if (!isAmbientEffectsActive) return 0f
            val phaseScale = if (phase == NewYear2027Policy.Phase.PREPARATION) 0.72f else 1.0f
            return (settings.visualIntensity.effectAlpha * phaseScale).coerceIn(0.18f, 0.78f)
        }

    companion object {
        val INACTIVE = NewYear2027RuntimeState()
    }
}

val LocalNewYear2027State = compositionLocalOf { NewYear2027RuntimeState.INACTIVE }

private fun lerpChannel(from: Float, to: Float, fraction: Float): Float =
    from + (to - from) * fraction.coerceIn(0f, 1f)

private fun blend(base: Color, target: Color, ratio: Float): Color {
    val r = ratio.coerceIn(0f, 1f)
    return Color(
        red = lerpChannel(base.red, target.red, r),
        green = lerpChannel(base.green, target.green, r),
        blue = lerpChannel(base.blue, target.blue, r),
        alpha = lerpChannel(base.alpha, target.alpha, r)
    )
}

/**
 * Applies MAYUR's temporary New Year 2027 Midnight Navy & Champagne Gold visual layer
 * on top of the user's existing [EditorialColors] without modifying persisted preferences.
 * When [state] is inactive or disabled, returns [base] untouched.
 */
fun applyNewYear2027SeasonalOverlay(
    base: EditorialColors,
    state: NewYear2027RuntimeState
): EditorialColors {
    if (!state.isSeasonalVisualActive) return base
    val strength = state.effectiveThemeBlend
    val subtleFactor = when (state.settings.visualIntensity) {
        NewYear2027Intensity.SUBTLE -> 0.62f
        NewYear2027Intensity.BALANCED -> 0.84f
        NewYear2027Intensity.FESTIVE -> 1.0f
    }
    val surfaceMix = if (base.isDark) {
        (0.82f * strength).coerceIn(0.45f, 0.94f)
    } else {
        // Shift light themes gracefully into the midnight navy edition while active
        (0.92f * subtleFactor + 0.06f).coerceIn(0.75f, 0.98f)
    }

    val goldBorder = NewYear2027Palette.ChampagneGold.copy(alpha = 0.28f + 0.14f * subtleFactor)
    val bgTop = NewYear2027Palette.MidnightNavy
    val bgMid = blend(NewYear2027Palette.MidnightNavy, NewYear2027Palette.MidnightObsidian, 0.58f)
    val bgBottom = NewYear2027Palette.MidnightObsidian

    return EditorialColors(
        isDark = true,
        background = blend(base.background, NewYear2027Palette.MidnightObsidian, surfaceMix),
        surface = blend(base.surface, NewYear2027Palette.MidnightNavy, surfaceMix),
        surfaceElevated = blend(base.surfaceElevated, NewYear2027Palette.MidnightElevated, surfaceMix),
        surfaceTinted = blend(base.surfaceTinted, NewYear2027Palette.MidnightSurfaceTinted, surfaceMix),
        accentPill = blend(base.accentPill, NewYear2027Palette.DeepGoldContainer, 0.88f),
        onAccentPill = NewYear2027Palette.SoftChampagne,
        accentStrong = blend(base.accentStrong, NewYear2027Palette.ChampagneGold, 0.90f),
        onAccentStrong = NewYear2027Palette.OnGoldInk,
        textPrimary = NewYear2027Palette.WarmIvory,
        textSecondary = NewYear2027Palette.SilverAccent.copy(alpha = 0.88f),
        textMuted = NewYear2027Palette.MutedChampagne,
        cardBorder = goldBorder,
        floatingNavBackground = NewYear2027Palette.MidnightNavy.copy(alpha = 0.97f),
        floatingNavIndicator = NewYear2027Palette.ChampagneGold.copy(alpha = 0.22f),
        floatingNavActiveTint = NewYear2027Palette.BrightGold,
        floatingNavInactiveTint = NewYear2027Palette.SilverAccent.copy(alpha = 0.72f),
        miniPlayerBackground = NewYear2027Palette.MidnightElevated,
        shadowColor = Color.Black.copy(alpha = 0.52f),
        tertiaryAccent = NewYear2027Palette.SilverAccent,
        secondarySurface = NewYear2027Palette.MidnightSurfaceTinted,
        gradientTop = blend(base.gradientTop, bgTop, surfaceMix),
        gradientMiddle = blend(base.gradientMiddle, bgMid, surfaceMix),
        gradientBottom = blend(base.gradientBottom, bgBottom, surfaceMix),
        gradientEnabled = true
    )
}
