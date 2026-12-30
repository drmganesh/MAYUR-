package ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import ui.motion.rememberMotionAwareHaptic
import ui.theme.EditorialColors
import ui.theme.LocalReduceAnimations
import kotlin.math.roundToInt

enum class EditorialNavTab(
    val index: Int,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME(0, "Home", Icons.Rounded.Home, Icons.Outlined.Home),
    SEARCH(1, "Search", Icons.Rounded.Search, Icons.Outlined.Search),
    LIBRARY(2, "Library", Icons.Rounded.LibraryMusic, Icons.Outlined.LibraryMusic),
    ONLINE(3, "Online", Icons.Rounded.Explore, Icons.Outlined.Explore),
    MOVIES(4, "Movies", Icons.Rounded.Movie, Icons.Outlined.Movie)
}

/**
 * Floating translucent pill-shaped bottom navigation bar matching the reference design:
 * - Full-capsule dark glass-like translucent container with a refined cyan outline
 * - Spring-animated sliding blue/cyan capsule behind the selected destination
 * - Selected destination shows filled cyan icon + text label side-by-side
 * - Unselected destinations show muted centered outlined icons only
 * - Movies destination remains conditionally visible via [showMoviesTab]
 *
 * Compatible with Android 8.0 (API 26) and newer without requiring API 31+ RenderEffect blur.
 */
@Composable
fun FloatingBottomNavigation(
    selectedIndex: Int,
    colors: EditorialColors,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier,
    showMoviesTab: Boolean = false
) {
    val responsiveMetrics = ui.layout.LocalResponsiveWindowMetrics.current
    val triggerHaptic = rememberMotionAwareHaptic()
    val reduceAnimations = LocalReduceAnimations.current
    val ny2027State = ui.celebration.LocalNewYear2027State.current
    val isSeasonal = ny2027State.isSeasonalVisualActive
    val isDarkSurface = colors.isDark || isSeasonal

    val visibleTabs = remember(showMoviesTab) {
        EditorialNavTab.entries.filter { it != EditorialNavTab.MOVIES || showMoviesTab }
    }
    val selectedPosition = remember(visibleTabs, selectedIndex) {
        visibleTabs.indexOfFirst { it.index == selectedIndex }.coerceAtLeast(0)
    }

    // Visual tokens anchored to M3 roles & reference translucent cyan capsule aesthetic
    val containerBaseColor = when {
        isSeasonal -> ui.celebration.NewYear2027Palette.MidnightNavy.copy(alpha = 0.84f)
        isDarkSurface -> Color(0xFF1A1F2C).copy(alpha = 0.82f)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
    }
    val glassSheenBrush = remember(isDarkSurface, isSeasonal) {
        when {
            isSeasonal -> Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.08f),
                    Color.Transparent,
                    ui.celebration.NewYear2027Palette.ChampagneGold.copy(alpha = 0.05f)
                )
            )
            isDarkSurface -> Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.07f),
                    Color.Transparent,
                    Color(0xFF56B4E9).copy(alpha = 0.05f)
                )
            )
            else -> Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.45f),
                    Color.Transparent
                )
            )
        }
    }
    val outlineBrush = remember(isDarkSurface, isSeasonal) {
        when {
            isSeasonal -> Brush.horizontalGradient(
                colors = listOf(
                    ui.celebration.NewYear2027Palette.ChampagneGold.copy(alpha = 0.56f),
                    ui.celebration.NewYear2027Palette.BrightGold.copy(alpha = 0.36f),
                    ui.celebration.NewYear2027Palette.ChampagneGold.copy(alpha = 0.56f)
                )
            )
            isDarkSurface -> Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFF67B7E8).copy(alpha = 0.62f),
                    Color(0xFF81D4FA).copy(alpha = 0.44f),
                    Color(0xFF67B7E8).copy(alpha = 0.62f)
                )
            )
            else -> Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFF0284C7).copy(alpha = 0.48f),
                    Color(0xFF38BDF8).copy(alpha = 0.34f),
                    Color(0xFF0284C7).copy(alpha = 0.48f)
                )
            )
        }
    }
    val indicatorFillColor = when {
        isSeasonal -> ui.celebration.NewYear2027Palette.ChampagneGold.copy(alpha = 0.24f)
        isDarkSurface -> Color(0xFF3B5A76).copy(alpha = 0.56f)
        else -> Color(0xFF0284C7).copy(alpha = 0.16f)
    }
    val indicatorSheenBrush = remember(isDarkSurface, isSeasonal) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isDarkSurface || isSeasonal) 0.08f else 0.24f),
                Color.Transparent
            )
        )
    }
    val activeContentColor = when {
        isSeasonal -> ui.celebration.NewYear2027Palette.BrightGold
        isDarkSurface -> Color(0xFF7DD3FC)
        else -> Color(0xFF0369A1)
    }
    val inactiveIconColor = when {
        isSeasonal -> ui.celebration.NewYear2027Palette.SilverAccent.copy(alpha = 0.78f)
        isDarkSurface -> Color(0xFFD0D7E2).copy(alpha = 0.80f)
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
    }

    val motionSpring = if (reduceAnimations) {
        snap<Float>()
    } else {
        spring(dampingRatio = 0.80f, stiffness = 380f)
    }
    val selectedWeightTarget = if (visibleTabs.size >= 5) 1.88f else 1.72f
    val innerHeight = if (responsiveMetrics.isUltraShortScreen) 48.dp else 52.dp
    val iconSize = if (visibleTabs.size >= 5) {
        responsiveMetrics.bottomNavIconSizeDp.coerceAtMost(21f).dp
    } else {
        responsiveMetrics.bottomNavIconSizeDp.coerceAtLeast(22f).dp
    }
    val horizontalPad = if (visibleTabs.size >= 5) 12.dp else responsiveMetrics.bottomNavHorizontalPaddingDp.dp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = horizontalPad,
                vertical = responsiveMetrics.bottomNavVerticalPaddingDp.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = containerBaseColor,
            border = BorderStroke(width = 1.dp, brush = outlineBrush),
            shadowElevation = 10.dp,
            tonalElevation = 0.dp,
            modifier = Modifier
                .widthIn(max = responsiveMetrics.bottomNavMaxWidthDp.dp)
                .fillMaxWidth()
                .testTag("floating_bottom_navigation")
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(glassSheenBrush)
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(innerHeight)
                ) {
                    val density = LocalDensity.current
                    val maxWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)

                    // Compute smooth weighted slots so active item expands gently to fit icon + label
                    val animatedWeights = visibleTabs.mapIndexed { pos, _ ->
                        val isPosSelected = pos == selectedPosition
                        animateFloatAsState(
                            targetValue = if (isPosSelected) selectedWeightTarget else 1f,
                            animationSpec = motionSpring,
                            label = "nav_weight_$pos"
                        ).value
                    }
                    val totalWeight = animatedWeights.sum().coerceAtLeast(1f)

                    // Compute target geometry of the selected capsule using target weights so it glides smoothly
                    val targetTotalWeight = (visibleTabs.size - 1) * 1f + selectedWeightTarget
                    val targetLeftFraction = (selectedPosition * 1f) / targetTotalWeight
                    val targetWidthFraction = selectedWeightTarget / targetTotalWeight

                    // Keep animated fractions as State<Float> and read strictly inside drawBehind
                    // so the indicator glides smoothly with zero per-frame relayout or recomposition.
                    val animatedLeftFractionState = animateFloatAsState(
                        targetValue = targetLeftFraction,
                        animationSpec = motionSpring,
                        label = "nav_indicator_left"
                    )
                    val animatedWidthFractionState = animateFloatAsState(
                        targetValue = targetWidthFraction,
                        animationSpec = motionSpring,
                        label = "nav_indicator_width"
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawBehind {
                                val w = size.width
                                val h = size.height
                                val pillWidth = (animatedWidthFractionState.value * w).coerceIn(0f, w)
                                val pillLeft = (animatedLeftFractionState.value * w)
                                    .coerceIn(0f, (w - pillWidth).coerceAtLeast(0f))
                                val radius = CornerRadius(h * 0.5f, h * 0.5f)
                                val topLeft = Offset(pillLeft, 0f)
                                val pillSize = Size(pillWidth, h)
                                drawRoundRect(
                                    color = indicatorFillColor,
                                    topLeft = topLeft,
                                    size = pillSize,
                                    cornerRadius = radius
                                )
                                drawRoundRect(
                                    brush = indicatorSheenBrush,
                                    topLeft = topLeft,
                                    size = pillSize,
                                    cornerRadius = radius
                                )
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        visibleTabs.forEachIndexed { pos, tab ->
                            val isSelected = pos == selectedPosition
                            val slotWeight = animatedWeights[pos].coerceAtLeast(0.5f) / totalWeight

                            FloatingPillNavItem(
                                tab = tab,
                                isSelected = isSelected,
                                iconSize = iconSize,
                                activeColor = activeContentColor,
                                inactiveColor = inactiveIconColor,
                                reduceAnimations = reduceAnimations,
                                onClick = {
                                    if (!isSelected) triggerHaptic(HapticFeedbackType.TextHandleMove)
                                    onSelectTab(tab.index)
                                },
                                modifier = Modifier
                                    .weight(slotWeight)
                                    .fillMaxHeight()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingPillNavItem(
    tab: EditorialNavTab,
    isSelected: Boolean,
    iconSize: androidx.compose.ui.unit.Dp,
    activeColor: Color,
    inactiveColor: Color,
    reduceAnimations: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = if (reduceAnimations) snap() else spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "nav_item_scale_${tab.index}"
    )
    val contentTint by animateColorAsState(
        targetValue = if (isSelected) activeColor else inactiveColor,
        animationSpec = if (reduceAnimations) snap() else tween(durationMillis = 180),
        label = "nav_item_tint_${tab.index}"
    )

    val labelEnter = if (reduceAnimations) {
        fadeIn(snap()) + expandHorizontally(snap())
    } else {
        fadeIn(tween(durationMillis = 180, delayMillis = 40)) +
            expandHorizontally(
                animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
                expandFrom = Alignment.Start
            )
    }
    val labelExit = if (reduceAnimations) {
        fadeOut(snap()) + shrinkHorizontally(snap())
    } else {
        fadeOut(tween(durationMillis = 110)) +
            shrinkHorizontally(
                animationSpec = tween(durationMillis = 150),
                shrinkTowards = Alignment.Start
            )
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = activeColor.copy(alpha = 0.28f)),
                role = Role.Tab,
                onClick = onClick
            )
            .semantics {
                role = Role.Tab
                selected = isSelected
                contentDescription = tab.label
            }
            .testTag("nav_tab_${tab.label.lowercase()}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            Icon(
                imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                contentDescription = null,
                tint = contentTint,
                modifier = Modifier.size(iconSize)
            )
            AnimatedVisibility(
                visible = isSelected,
                enter = labelEnter,
                exit = labelExit
            ) {
                Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = contentTint,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 6.dp)
                )
            }
        }
    }
}
