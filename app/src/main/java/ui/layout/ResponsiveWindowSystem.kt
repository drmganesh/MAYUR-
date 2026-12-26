package ui.layout

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import domain.layout.FoldablePosture
import domain.layout.ResponsiveWindowMetrics
import domain.layout.resolveResponsiveWindowMetrics

/**
 * Provides live [ResponsiveWindowMetrics] measured from the actual application window
 * (never hardcoded to physical device dimensions). Recomputes smoothly on split-screen
 * resizing, foldable fold/unfold, orientation changes, font scaling, and inset changes.
 */
val LocalResponsiveWindowMetrics = compositionLocalOf { ResponsiveWindowMetrics.DEFAULT }

/**
 * Root provider that measures actual available app window dimensions via [BoxWithConstraints]
 * and supplies cached [ResponsiveWindowMetrics] down the entire Compose hierarchy.
 */
@Composable
fun ProvideResponsiveWindowMetrics(
    modifier: Modifier = Modifier,
    foldablePosture: FoldablePosture = FoldablePosture.NONE,
    content: @Composable (ResponsiveWindowMetrics) -> Unit
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val statusBarPadding = WindowInsets.statusBars.asPaddingValues()
    val navBarPadding = WindowInsets.navigationBars.asPaddingValues()
    val cutoutPadding = WindowInsets.displayCutout.asPaddingValues()
    val gesturePadding = WindowInsets.systemGestures.asPaddingValues()
    val imePadding = WindowInsets.ime.asPaddingValues()

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val windowW = maxWidth.value
        val windowH = maxHeight.value
        val statusTop = statusBarPadding.calculateTopPadding().value
        val navBottom = navBarPadding.calculateBottomPadding().value
        val cutoutTop = cutoutPadding.calculateTopPadding().value
        val cutoutStart = if (layoutDirection == LayoutDirection.Ltr) {
            cutoutPadding.calculateLeftPadding(layoutDirection).value
        } else {
            cutoutPadding.calculateRightPadding(layoutDirection).value
        }
        val cutoutEnd = if (layoutDirection == LayoutDirection.Ltr) {
            cutoutPadding.calculateRightPadding(layoutDirection).value
        } else {
            cutoutPadding.calculateLeftPadding(layoutDirection).value
        }
        val gestureBottom = gesturePadding.calculateBottomPadding().value
        val imeBottom = imePadding.calculateBottomPadding().value

        val metrics = remember(
            windowW,
            windowH,
            density.density,
            density.fontScale,
            statusTop,
            navBottom,
            cutoutTop,
            cutoutStart,
            cutoutEnd,
            gestureBottom,
            imeBottom,
            foldablePosture
        ) {
            resolveResponsiveWindowMetrics(
                windowWidthDp = windowW,
                windowHeightDp = windowH,
                density = density.density,
                fontScale = density.fontScale,
                statusBarTopDp = statusTop,
                navBarBottomDp = navBottom,
                cutoutTopDp = cutoutTop,
                cutoutStartDp = cutoutStart,
                cutoutEndDp = cutoutEnd,
                gestureInsetBottomDp = gestureBottom,
                imeBottomDp = imeBottom,
                foldablePosture = foldablePosture
            )
        }

        CompositionLocalProvider(LocalResponsiveWindowMetrics provides metrics) {
            content(metrics)
        }
    }
}

/**
 * Applies adaptive start/end display cutout protection only when horizontal cutouts exist,
 * preserving full edge-to-edge layout on devices without side cutouts.
 */
fun Modifier.responsiveCutoutHorizontalPadding(metrics: ResponsiveWindowMetrics): Modifier =
    if (metrics.cutoutStartDp > 0f || metrics.cutoutEndDp > 0f) {
        this.padding(
            start = metrics.cutoutStartDp.dp,
            end = metrics.cutoutEndDp.dp
        )
    } else {
        this
    }

/**
 * Applies centered max-width + responsive horizontal padding so content never stretches
 * awkwardly across tablets, foldables, or ultra-wide landscape windows.
 */
fun Modifier.responsiveContentContainer(
    metrics: ResponsiveWindowMetrics,
    maxWidthDp: Dp = metrics.contentMaxWidthDp.dp,
    horizontalPaddingDp: Dp = metrics.horizontalPaddingDp.dp
): Modifier = this
    .fillMaxWidth()
    .widthIn(max = maxWidthDp)
    .padding(horizontal = horizontalPaddingDp)

/**
 * Responsive dialog / popup width constraint honoring narrow phones, foldables, and tablets.
 */
fun Modifier.responsiveDialogWidth(metrics: ResponsiveWindowMetrics): Modifier = this
    .fillMaxWidth()
    .widthIn(max = metrics.dialogMaxWidthDp.dp)

/**
 * Centralized typography helper that preserves font hierarchy while keeping text legible
 * across narrow 320dp screens, tall 21:9 screens, tablets, and accessibility font scales.
 */
object ResponsiveTypography {
    fun sp(baseSp: Float, metrics: ResponsiveWindowMetrics, minSp: Float = 11f): TextUnit =
        metrics.scaledFontSp(baseSp = baseSp, minSp = minSp).sp

    fun maxLinesForTitle(metrics: ResponsiveWindowMetrics, defaultLines: Int = 1): Int =
        if (metrics.fontScale >= 1.35f || metrics.isNarrowScreen) (defaultLines + 1).coerceAtMost(3) else defaultLines
}

/**
 * Centralized artwork & image optimization rules preserving original aspect ratio.
 */
object ResponsiveArtwork {
    fun contentScaleFor(isHeroBackdrop: Boolean = false): ContentScale =
        if (isHeroBackdrop) ContentScale.Crop else ContentScale.Crop

    fun decodeSizePx(targetDp: Dp, metrics: ResponsiveWindowMetrics, maxCapPx: Int = 1080): Int =
        metrics.optimalArtworkDecodePx(targetDp.value, maxCapPx)
}
