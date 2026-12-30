package ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.MayurShapeTokens
import ui.motion.rememberMotionAwareHaptic
import ui.theme.EditorialColors

enum class EditorialNavTab(
    val index: Int,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME(0, "Home", Icons.Rounded.Home, Icons.Outlined.Home),
    SEARCH(1, "Search", Icons.Rounded.Search, Icons.Rounded.Search),
    LIBRARY(2, "Library", Icons.Rounded.LibraryMusic, Icons.Outlined.LibraryMusic),
    ONLINE(3, "Online", Icons.Rounded.Explore, Icons.Outlined.Explore),
    MOVIES(4, "Movies", Icons.Rounded.Movie, Icons.Outlined.Movie)
}

/**
 * Floating Material Design 3 [NavigationBar] housing primary destinations
 * (Home, Search, Library, Online, and conditionally Movies when a valid TMDB API key is active).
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

    val ny2027State = ui.celebration.LocalNewYear2027State.current
    val navBorder = if (ny2027State.isSeasonalVisualActive) {
        BorderStroke(
            width = 1.dp,
            color = ui.celebration.NewYear2027Palette.ChampagneGold.copy(alpha = 0.42f)
        )
    } else {
        BorderStroke(0.75.dp, colors.cardBorder.copy(alpha = 0.85f))
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = responsiveMetrics.bottomNavHorizontalPaddingDp.dp,
                vertical = responsiveMetrics.bottomNavVerticalPaddingDp.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = MayurShapeTokens.FloatingNavBar,
            color = colors.floatingNavBackground.copy(alpha = 0.96f),
            border = navBorder,
            shadowElevation = 6.dp,
            tonalElevation = 3.dp,
            modifier = Modifier
                .widthIn(max = responsiveMetrics.bottomNavMaxWidthDp.dp)
                .fillMaxWidth()
                .testTag("floating_bottom_navigation")
        ) {
            NavigationBar(
                containerColor = Color.Transparent,
                contentColor = colors.floatingNavActiveTint,
                tonalElevation = 0.dp,
                windowInsets = WindowInsets(0, 0, 0, 0),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (responsiveMetrics.isUltraShortScreen) 64.dp else 72.dp)
            ) {
                val visibleTabs = androidx.compose.runtime.remember(showMoviesTab) {
                    EditorialNavTab.entries.filter { it != EditorialNavTab.MOVIES || showMoviesTab }
                }
                visibleTabs.forEach { tab ->
                    val isSelected = selectedIndex == tab.index
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = {
                            if (!isSelected) triggerHaptic(HapticFeedbackType.TextHandleMove)
                            onSelectTab(tab.index)
                        },
                        icon = {
                            Icon(
                                imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label,
                                modifier = Modifier.size(responsiveMetrics.bottomNavIconSizeDp.dp)
                            )
                        },
                        label = {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        alwaysShowLabel = true,
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = colors.floatingNavActiveTint,
                            selectedTextColor = colors.floatingNavActiveTint,
                            indicatorColor = colors.floatingNavIndicator,
                            unselectedIconColor = colors.floatingNavInactiveTint,
                            unselectedTextColor = colors.floatingNavInactiveTint
                        ),
                        modifier = Modifier.testTag("nav_tab_${tab.label.lowercase()}")
                    )
                }
            }
        }
    }
}

