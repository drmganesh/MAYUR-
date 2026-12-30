package ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ui.motion.rememberMotionAwareHaptic
import ui.theme.EditorialColors

/**
 * Official Material Design 3 [NavigationRail] shown automatically on expanded screens
 * (`WindowWidthClass.EXPANDED`, >= 840.dp tablets, unfolded foldables, landscape desktop windows).
 */
@Composable
fun MayurNavigationRail(
    selectedIndex: Int,
    colors: EditorialColors,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier,
    showMoviesTab: Boolean = false
) {
    val triggerHaptic = rememberMotionAwareHaptic()
    val ny2027State = ui.celebration.LocalNewYear2027State.current
    val dividerColor = if (ny2027State.isSeasonalVisualActive) {
        ui.celebration.NewYear2027Palette.ChampagneGold.copy(alpha = 0.28f)
    } else {
        colors.cardBorder.copy(alpha = 0.65f)
    }

    Surface(
        color = colors.floatingNavBackground.copy(alpha = 0.96f),
        contentColor = colors.floatingNavActiveTint,
        tonalElevation = 2.dp,
        modifier = modifier
            .fillMaxHeight()
            .width(80.dp)
            .testTag("mayur_navigation_rail")
    ) {
        BoxWithDivider(dividerColor = dividerColor) {
            NavigationRail(
                containerColor = Color.Transparent,
                contentColor = colors.floatingNavActiveTint,
                windowInsets = WindowInsets(0, 0, 0, 0),
                modifier = Modifier
                    .fillMaxHeight()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(vertical = 12.dp)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxHeight()
                ) {
                    Spacer(modifier = Modifier.height(12.dp))
                    val visibleTabs = androidx.compose.runtime.remember(showMoviesTab) {
                        EditorialNavTab.entries.filter { it != EditorialNavTab.MOVIES || showMoviesTab }
                    }
                    visibleTabs.forEach { tab ->
                        val isSelected = selectedIndex == tab.index
                        NavigationRailItem(
                            selected = isSelected,
                            onClick = {
                                if (!isSelected) triggerHaptic(HapticFeedbackType.TextHandleMove)
                                onSelectTab(tab.index)
                            },
                            icon = {
                                Icon(
                                    imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tab.label,
                                    modifier = Modifier.size(24.dp)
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
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = colors.floatingNavActiveTint,
                                selectedTextColor = colors.floatingNavActiveTint,
                                indicatorColor = colors.floatingNavIndicator,
                                unselectedIconColor = colors.floatingNavInactiveTint,
                                unselectedTextColor = colors.floatingNavInactiveTint
                            ),
                            modifier = Modifier.testTag("nav_rail_tab_${tab.label.lowercase()}")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BoxWithDivider(
    dividerColor: Color,
    content: @Composable () -> Unit
) {
    androidx.compose.foundation.layout.Row(modifier = Modifier.fillMaxHeight()) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            contentAlignment = Alignment.TopCenter
        ) {
            content()
        }
        androidx.compose.material3.VerticalDivider(
            thickness = 1.dp,
            color = dividerColor,
            modifier = Modifier.fillMaxHeight()
        )
    }
}
