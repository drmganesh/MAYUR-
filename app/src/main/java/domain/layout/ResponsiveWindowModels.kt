package domain.layout

import androidx.compose.runtime.Immutable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Classifies the actual available application window aspect ratio without locking
 * or assuming any fixed physical display ratio.
 */
enum class ScreenAspectRatioBucket(val label: String) {
    /** Landscape or wide multi-window pane where width clearly exceeds height. */
    LANDSCAPE_WIDE("Landscape / Wide"),
    /** Unfolded foldables, tablets, or square-ish split-screen panes (~0.75:1 – 1.45:1). */
    TABLET_OR_FOLDABLE_SQUARE("Tablet / Foldable"),
    /** Classic 16:9 / 16:10 smartphones (height/width ~1.50 – 1.85). */
    STANDARD_16_9("16:9"),
    /** Modern 18:9, 18.5:9, 19:9, 19.5:9 smartphones (height/width ~1.86 – 2.18). */
    TALL_18_TO_19_5_9("18:9–19.5:9"),
    /** Extra-tall 20:9, 21:9, and custom elongated smartphones (height/width > 2.18). */
    ULTRA_TALL_20_PLUS_9("20:9+")
}

enum class WindowWidthClass {
    /** < 600dp available width (smartphones, narrow split-screen panes). */
    COMPACT,
    /** 600dp – 839dp available width (unfolded foldables, small tablets, landscape phones). */
    MEDIUM,
    /** >= 840dp available width (tablets, desktop/large landscape windows). */
    EXPANDED
}

enum class WindowHeightClass {
    /** < 560dp available height (landscape phones, compact split-screen). */
    COMPACT,
    /** 560dp – 799dp available height (16:9 phones, medium windows). */
    MEDIUM,
    /** >= 800dp available height (tall modern phones, portrait tablets). */
    EXPANDED
}

enum class FoldablePosture {
    NONE,
    FLAT_UNFOLDED,
    TABLETOP,
    BOOK
}

/**
 * Immutable snapshot of the actual app window dimensions, insets, posture, and all
 * centralized responsive design tokens derived from them.
 */
@Immutable
data class ResponsiveWindowMetrics(
    val windowWidthDp: Float,
    val windowHeightDp: Float,
    val density: Float,
    val fontScale: Float,
    val widthClass: WindowWidthClass,
    val heightClass: WindowHeightClass,
    val aspectBucket: ScreenAspectRatioBucket,
    val isLandscape: Boolean,
    val isNarrowScreen: Boolean,
    val isShortScreen: Boolean,
    val isUltraShortScreen: Boolean,
    val isWideOrTablet: Boolean,
    val isFoldableUnfolded: Boolean,
    val foldablePosture: FoldablePosture,
    val statusBarTopDp: Float,
    val navBarBottomDp: Float,
    val cutoutTopDp: Float,
    val cutoutStartDp: Float,
    val cutoutEndDp: Float,
    val gestureInsetBottomDp: Float,
    val imeBottomDp: Float,
    // Derived centralized layout tokens (all in dp/sp/ratio)
    val horizontalPaddingDp: Float,
    val verticalSectionSpacingDp: Float,
    val cardPaddingDp: Float,
    val cardCornerRadiusDp: Float,
    val gridSpacingDp: Float,
    val contentMaxWidthDp: Float,
    val albumGridColumns: Int,
    val artistGridColumns: Int,
    val playlistGridColumns: Int,
    val videoGridColumns: Int,
    val recommendationCardWidthDp: Float,
    // Typography multiplier (always clamped for accessibility readability)
    val typographyScale: Float,
    // Player layout tokens
    val playerMaxContentWidthDp: Float,
    val playerHorizontalPaddingDp: Float,
    val playerVerticalGapDp: Float,
    val playerArtworkFraction: Float,
    val playerArtworkMaxSizeDp: Float,
    val playerControlSizeDp: Float,
    val playerPlayButtonSizeDp: Float,
    val playerUseTwoPane: Boolean,
    // Mini-player tokens
    val miniPlayerMaxWidthDp: Float,
    val miniPlayerHorizontalPaddingDp: Float,
    val miniPlayerInnerPaddingDp: Float,
    val miniPlayerArtworkSizeDp: Float,
    val miniPlayerButtonSizeDp: Float,
    val miniPlayerShowSecondaryBadge: Boolean,
    // Bottom navigation tokens
    val bottomNavMaxWidthDp: Float,
    val bottomNavHorizontalPaddingDp: Float,
    val bottomNavVerticalPaddingDp: Float,
    val bottomNavItemHeightDp: Float,
    val bottomNavIconSizeDp: Float,
    // Dialog / popup / bottom sheet tokens
    val dialogMaxWidthDp: Float,
    val dialogMaxHeightFraction: Float,
    val sheetMaxWidthDp: Float,
    // Adaptive gesture & motion geometry tokens
    val swipeThresholdDp: Float,
    val swipeVelocityThresholdDpPerSec: Float,
    val edgeGestureExclusionDp: Float,
    val transitionMaxTravelFraction: Float
) {
    /** Height divided by width (always >= 0.1f and finite). */
    val heightToWidthRatio: Float
        get() = (windowHeightDp / windowWidthDp.coerceAtLeast(1f)).coerceIn(0.1f, 5f)

    /** Width divided by height (always >= 0.1f and finite). */
    val widthToHeightRatio: Float
        get() = (windowWidthDp / windowHeightDp.coerceAtLeast(1f)).coerceIn(0.1f, 5f)

    /** Effective bottom safe margin accounting for gesture pill or 3-button nav bar. */
    val safeBottomInsetDp: Float
        get() = max(navBarBottomDp, gestureInsetBottomDp).coerceAtLeast(0f)

    /** Effective top safe margin accounting for status bar and display cutouts. */
    val safeTopInsetDp: Float
        get() = max(statusBarTopDp, cutoutTopDp).coerceAtLeast(0f)

    /** Safe usable width after horizontal cutout insets. */
    val safeWidthDp: Float
        get() = (windowWidthDp - cutoutStartDp - cutoutEndDp).coerceAtLeast(1f)

    /** Scales a base `sp` font size subtly for screen space while preserving readability floors. */
    fun scaledFontSp(baseSp: Float, minSp: Float = 11f, maxSp: Float = baseSp * 1.15f): Float =
        (baseSp * typographyScale).coerceIn(minSp, maxSp.coerceAtLeast(minSp))

    /** Optimal square artwork decode size in pixels for Coil without over-decoding. */
    fun optimalArtworkDecodePx(targetSizeDp: Float, maxCapPx: Int = 1080): Int {
        val px = (targetSizeDp.coerceAtLeast(48f) * density.coerceIn(1f, 4f)).roundToInt()
        return px.coerceIn(128, maxCapPx)
    }

    /** Computes a bounded gesture transition travel distance in pixels for actual window width. */
    fun boundedHorizontalTravelPx(fraction: Float = transitionMaxTravelFraction): Float =
        (safeWidthDp * density * fraction.coerceIn(0.05f, 1f)).coerceAtLeast(1f)

    /** Computes a bounded gesture transition travel distance in pixels for actual window height. */
    fun boundedVerticalTravelPx(fraction: Float = transitionMaxTravelFraction): Float =
        (windowHeightDp * density * fraction.coerceIn(0.05f, 1f)).coerceAtLeast(1f)

    companion object {
        val DEFAULT = resolveResponsiveWindowMetrics(
            windowWidthDp = 412f,
            windowHeightDp = 915f,
            density = 2.625f,
            fontScale = 1f
        )
    }
}

/**
 * Pure, deterministic resolver that computes [ResponsiveWindowMetrics] from actual
 * available app window dimensions, system insets, density, font scale, and posture.
 */
fun resolveResponsiveWindowMetrics(
    windowWidthDp: Float,
    windowHeightDp: Float,
    density: Float = 2.5f,
    fontScale: Float = 1f,
    statusBarTopDp: Float = 0f,
    navBarBottomDp: Float = 0f,
    cutoutTopDp: Float = 0f,
    cutoutStartDp: Float = 0f,
    cutoutEndDp: Float = 0f,
    gestureInsetBottomDp: Float = 0f,
    imeBottomDp: Float = 0f,
    foldablePosture: FoldablePosture = FoldablePosture.NONE
): ResponsiveWindowMetrics {
    val w = windowWidthDp.takeIf { it.isFinite() && it > 0f }?.coerceIn(240f, 3840f) ?: 412f
    val h = windowHeightDp.takeIf { it.isFinite() && it > 0f }?.coerceIn(240f, 3840f) ?: 915f
    val safeDensity = density.takeIf { it.isFinite() && it > 0f }?.coerceIn(0.75f, 5f) ?: 2.5f
    val safeFontScale = fontScale.takeIf { it.isFinite() && it > 0f }?.coerceIn(0.75f, 2.5f) ?: 1f

    val safeCutoutStart = cutoutStartDp.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val safeCutoutEnd = cutoutEndDp.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val safeStatusBar = statusBarTopDp.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val safeCutoutTop = cutoutTopDp.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val safeNavBar = navBarBottomDp.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val safeGestureBottom = gestureInsetBottomDp.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val safeImeBottom = imeBottomDp.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f

    val effectiveW = (w - safeCutoutStart - safeCutoutEnd).coerceAtLeast(240f)
    val effectiveH = (h - max(safeStatusBar, safeCutoutTop) - max(safeNavBar, safeGestureBottom)).coerceAtLeast(240f)

    val isLandscape = w > h * 1.05f
    val hToW = h / w

    val widthClass = when {
        effectiveW >= 840f -> WindowWidthClass.EXPANDED
        effectiveW >= 600f -> WindowWidthClass.MEDIUM
        else -> WindowWidthClass.COMPACT
    }
    val heightClass = when {
        effectiveH < 560f -> WindowHeightClass.COMPACT
        effectiveH < 800f -> WindowHeightClass.MEDIUM
        else -> WindowHeightClass.EXPANDED
    }

    val aspectBucket = when {
        isLandscape -> ScreenAspectRatioBucket.LANDSCAPE_WIDE
        hToW < 1.48f -> ScreenAspectRatioBucket.TABLET_OR_FOLDABLE_SQUARE
        hToW <= 1.85f -> ScreenAspectRatioBucket.STANDARD_16_9
        hToW <= 2.18f -> ScreenAspectRatioBucket.TALL_18_TO_19_5_9
        else -> ScreenAspectRatioBucket.ULTRA_TALL_20_PLUS_9
    }

    val isNarrowScreen = effectiveW < 350f
    val isShortScreen = h < 680f
    val isUltraShortScreen = h < 580f
    val isWideOrTablet = widthClass != WindowWidthClass.COMPACT
    val isFoldableUnfolded = foldablePosture != FoldablePosture.NONE ||
        (!isLandscape && effectiveW >= 600f && hToW < 1.48f)

    // Spacing & margins
    val horizontalPaddingDp = when {
        effectiveW < 330f -> 12f
        effectiveW < 370f -> 14f
        effectiveW < 420f -> 18f
        widthClass == WindowWidthClass.MEDIUM -> 24f
        else -> 28f
    }
    val verticalSectionSpacingDp = when {
        isUltraShortScreen -> 10f
        isShortScreen -> 13f
        aspectBucket == ScreenAspectRatioBucket.ULTRA_TALL_20_PLUS_9 -> 20f
        isWideOrTablet -> 22f
        else -> 16f
    }
    val cardPaddingDp = when {
        isNarrowScreen -> 12f
        isWideOrTablet -> 18f
        else -> 16f
    }
    val cardCornerRadiusDp = when {
        isNarrowScreen -> 16f
        isWideOrTablet -> 22f
        else -> 20f
    }
    val gridSpacingDp = when {
        isNarrowScreen -> 10f
        isWideOrTablet -> 16f
        else -> 12f
    }
    val contentMaxWidthDp = when (widthClass) {
        WindowWidthClass.COMPACT -> effectiveW
        WindowWidthClass.MEDIUM -> 760f
        WindowWidthClass.EXPANDED -> 1080f
    }

    // Adaptive grid columns based on actual available width (not physical display)
    val fontAdjustedW = effectiveW / safeFontScale.coerceIn(0.9f, 1.35f)
    val albumGridColumns = when {
        fontAdjustedW >= 1120f -> 5
        fontAdjustedW >= 840f -> 4
        fontAdjustedW >= 560f -> 3
        else -> 2
    }
    val artistGridColumns = when {
        fontAdjustedW >= 1040f -> 5
        fontAdjustedW >= 780f -> 4
        fontAdjustedW >= 500f -> 3
        else -> 2
    }
    val playlistGridColumns = when {
        fontAdjustedW >= 1000f -> 4
        fontAdjustedW >= 620f -> 3
        else -> 2
    }
    val videoGridColumns = when {
        effectiveW >= 1100f -> 3
        effectiveW >= 640f -> 2
        else -> 1
    }
    val recommendationCardWidthDp = when {
        isNarrowScreen -> (effectiveW * 0.44f).coerceIn(132f, 152f)
        isWideOrTablet -> 186f
        else -> 162f
    }

    // Subtle typography scale — avoids shrinking excessively under compact widths or high font scale
    val typographyScale = when {
        isNarrowScreen -> 0.94f
        effectiveW >= 840f -> 1.06f
        effectiveW >= 600f -> 1.03f
        else -> 1.0f
    }

    // Full music player geometry
    val playerUseTwoPane = (isLandscape && effectiveW >= 560f) ||
        (foldablePosture == FoldablePosture.BOOK && effectiveW >= 640f)
    val playerMaxContentWidthDp = when {
        playerUseTwoPane -> min(effectiveW, 1080f)
        isWideOrTablet -> 640f
        else -> effectiveW
    }
    val playerHorizontalPaddingDp = when {
        isNarrowScreen -> 14f
        isWideOrTablet -> 28f
        else -> 20f
    }
    val playerVerticalGapDp = when {
        isUltraShortScreen -> 4f
        isShortScreen -> 8f
        aspectBucket == ScreenAspectRatioBucket.ULTRA_TALL_20_PLUS_9 -> 16f
        else -> 12f
    }
    val playerArtworkFraction = when {
        playerUseTwoPane -> 0.42f
        isUltraShortScreen -> 0.56f
        isShortScreen -> 0.66f
        aspectBucket == ScreenAspectRatioBucket.STANDARD_16_9 -> 0.72f
        aspectBucket == ScreenAspectRatioBucket.ULTRA_TALL_20_PLUS_9 -> 0.84f
        else -> 0.78f
    }
    val playerArtworkMaxSizeDp = when {
        playerUseTwoPane -> min(effectiveH * 0.66f, 360f).coerceAtLeast(160f)
        isUltraShortScreen -> min(effectiveW * 0.60f, effectiveH * 0.36f).coerceAtLeast(148f)
        isShortScreen -> min(effectiveW * 0.72f, effectiveH * 0.40f).coerceAtLeast(180f)
        isWideOrTablet -> min(effectiveW * 0.55f, min(effectiveH * 0.46f, 420f))
        else -> min(effectiveW - playerHorizontalPaddingDp * 2f, effectiveH * 0.44f).coerceIn(200f, 390f)
    }
    val playerControlSizeDp = when {
        isNarrowScreen || isUltraShortScreen -> 48f
        isWideOrTablet -> 56f
        else -> 50f
    }
    val playerPlayButtonSizeDp = when {
        isUltraShortScreen -> 60f
        isNarrowScreen -> 64f
        isWideOrTablet -> 78f
        else -> 72f
    }

    // Mini-player geometry
    val miniPlayerHorizontalPaddingDp = when {
        effectiveW < 340f -> 6f
        effectiveW < 390f -> 10f
        isWideOrTablet -> 24f
        else -> 16f
    }
    val miniPlayerMaxWidthDp = if (isWideOrTablet) 580f else effectiveW
    val miniPlayerInnerPaddingDp = if (isNarrowScreen) 8f else 12f
    val miniPlayerArtworkSizeDp = when {
        isNarrowScreen -> 42f
        isWideOrTablet -> 50f
        else -> 46f
    }
    val miniPlayerButtonSizeDp = 48f // Enforce minimum accessible touch target everywhere
    val miniPlayerShowSecondaryBadge = effectiveW >= 370f && safeFontScale <= 1.25f

    // Bottom navigation geometry
    val bottomNavMaxWidthDp = when (widthClass) {
        WindowWidthClass.EXPANDED -> 520f
        WindowWidthClass.MEDIUM -> 480f
        WindowWidthClass.COMPACT -> 460f
    }
    val bottomNavHorizontalPaddingDp = when {
        effectiveW < 340f -> 8f
        effectiveW < 390f -> 12f
        else -> 16f
    }
    val bottomNavVerticalPaddingDp = when {
        isUltraShortScreen -> 4f
        isShortScreen -> 6f
        else -> 10f
    }
    val bottomNavItemHeightDp = when {
        isUltraShortScreen -> 48f
        else -> 50f
    }
    val bottomNavIconSizeDp = when {
        isNarrowScreen -> 20f
        isWideOrTablet -> 22f
        else -> 21f
    }

    // Dialog / popup / sheet geometry
    val dialogMaxWidthDp = when (widthClass) {
        WindowWidthClass.EXPANDED -> 560f
        WindowWidthClass.MEDIUM -> 500f
        WindowWidthClass.COMPACT -> (effectiveW - 28f).coerceIn(280f, 440f)
    }
    val dialogMaxHeightFraction = when {
        isUltraShortScreen -> 0.94f
        isShortScreen -> 0.90f
        else -> 0.86f
    }
    val sheetMaxWidthDp = when (widthClass) {
        WindowWidthClass.EXPANDED -> 640f
        WindowWidthClass.MEDIUM -> 560f
        WindowWidthClass.COMPACT -> effectiveW
    }

    // Adaptive gesture & transition travel geometry
    val swipeThresholdDp = (effectiveW * 0.16f).coerceIn(44f, 96f)
    val swipeVelocityThresholdDpPerSec = when {
        isWideOrTablet -> 440f
        isNarrowScreen -> 280f
        else -> 360f
    }
    val edgeGestureExclusionDp = (24f + max(safeCutoutStart, safeCutoutEnd)).coerceIn(24f, 56f)
    val transitionMaxTravelFraction = when {
        isWideOrTablet -> 0.55f
        aspectBucket == ScreenAspectRatioBucket.ULTRA_TALL_20_PLUS_9 -> 0.88f
        else -> 0.85f
    }

    // Keep unused warning quiet on abs if ratio calculation needs sanity check
    if (abs(hToW) < 0f) error("Unreachable")

    return ResponsiveWindowMetrics(
        windowWidthDp = w,
        windowHeightDp = h,
        density = safeDensity,
        fontScale = safeFontScale,
        widthClass = widthClass,
        heightClass = heightClass,
        aspectBucket = aspectBucket,
        isLandscape = isLandscape,
        isNarrowScreen = isNarrowScreen,
        isShortScreen = isShortScreen,
        isUltraShortScreen = isUltraShortScreen,
        isWideOrTablet = isWideOrTablet,
        isFoldableUnfolded = isFoldableUnfolded,
        foldablePosture = foldablePosture,
        statusBarTopDp = safeStatusBar,
        navBarBottomDp = safeNavBar,
        cutoutTopDp = safeCutoutTop,
        cutoutStartDp = safeCutoutStart,
        cutoutEndDp = safeCutoutEnd,
        gestureInsetBottomDp = safeGestureBottom,
        imeBottomDp = safeImeBottom,
        horizontalPaddingDp = horizontalPaddingDp,
        verticalSectionSpacingDp = verticalSectionSpacingDp,
        cardPaddingDp = cardPaddingDp,
        cardCornerRadiusDp = cardCornerRadiusDp,
        gridSpacingDp = gridSpacingDp,
        contentMaxWidthDp = contentMaxWidthDp,
        albumGridColumns = albumGridColumns,
        artistGridColumns = artistGridColumns,
        playlistGridColumns = playlistGridColumns,
        videoGridColumns = videoGridColumns,
        recommendationCardWidthDp = recommendationCardWidthDp,
        typographyScale = typographyScale,
        playerMaxContentWidthDp = playerMaxContentWidthDp,
        playerHorizontalPaddingDp = playerHorizontalPaddingDp,
        playerVerticalGapDp = playerVerticalGapDp,
        playerArtworkFraction = playerArtworkFraction,
        playerArtworkMaxSizeDp = playerArtworkMaxSizeDp,
        playerControlSizeDp = playerControlSizeDp,
        playerPlayButtonSizeDp = playerPlayButtonSizeDp,
        playerUseTwoPane = playerUseTwoPane,
        miniPlayerMaxWidthDp = miniPlayerMaxWidthDp,
        miniPlayerHorizontalPaddingDp = miniPlayerHorizontalPaddingDp,
        miniPlayerInnerPaddingDp = miniPlayerInnerPaddingDp,
        miniPlayerArtworkSizeDp = miniPlayerArtworkSizeDp,
        miniPlayerButtonSizeDp = miniPlayerButtonSizeDp,
        miniPlayerShowSecondaryBadge = miniPlayerShowSecondaryBadge,
        bottomNavMaxWidthDp = bottomNavMaxWidthDp,
        bottomNavHorizontalPaddingDp = bottomNavHorizontalPaddingDp,
        bottomNavVerticalPaddingDp = bottomNavVerticalPaddingDp,
        bottomNavItemHeightDp = bottomNavItemHeightDp,
        bottomNavIconSizeDp = bottomNavIconSizeDp,
        dialogMaxWidthDp = dialogMaxWidthDp,
        dialogMaxHeightFraction = dialogMaxHeightFraction,
        sheetMaxWidthDp = sheetMaxWidthDp,
        swipeThresholdDp = swipeThresholdDp,
        swipeVelocityThresholdDpPerSec = swipeVelocityThresholdDpPerSec,
        edgeGestureExclusionDp = edgeGestureExclusionDp,
        transitionMaxTravelFraction = transitionMaxTravelFraction
    )
}
