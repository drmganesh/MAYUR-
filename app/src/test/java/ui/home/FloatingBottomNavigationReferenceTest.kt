package ui.home

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.ui.theme.SonoraTheme
import data.preferences.NewYear2027Settings
import domain.celebration.NewYear2027Policy
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.celebration.LocalNewYear2027State
import ui.celebration.NewYear2027RuntimeState
import ui.theme.DynamicColorPalette
import ui.theme.EditorialColors
import ui.theme.HomeThemeMode
import ui.theme.LocalReduceAnimations
import ui.theme.editorialColorsFor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FloatingBottomNavigationReferenceTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun selectedTabShowsLabelAndUnselectedTabsShowIconsOnly() {
        var selected by mutableIntStateOf(0)
        val colors = EditorialColors.default()

        composeRule.setContent {
            SonoraTheme(editorialColors = colors) {
                CompositionLocalProvider(
                    LocalNewYear2027State provides NewYear2027RuntimeState.INACTIVE,
                    LocalReduceAnimations provides true
                ) {
                    FloatingBottomNavigation(
                        selectedIndex = selected,
                        colors = colors,
                        showMoviesTab = false,
                        onSelectTab = { selected = it }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("floating_bottom_navigation").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_home").assertIsSelected()
        composeRule.onNodeWithTag("nav_tab_search").assertIsNotSelected()
        composeRule.onNodeWithTag("nav_tab_movies").assertDoesNotExist()

        // Only selected label ("Home") is rendered
        composeRule.onNodeWithText("Home").assertIsDisplayed()
        composeRule.onNodeWithText("Search").assertDoesNotExist()
        composeRule.onNodeWithText("Library").assertDoesNotExist()
        composeRule.onNodeWithText("Online").assertDoesNotExist()

        // Clicking Library smoothly switches label and selection state
        composeRule.onNodeWithTag("nav_tab_library").performClick()
        composeRule.waitForIdle()
        assertEquals(2, selected)
        composeRule.onNodeWithTag("nav_tab_library").assertIsSelected()
        composeRule.onNodeWithTag("nav_tab_home").assertIsNotSelected()
        composeRule.onNodeWithText("Library").assertIsDisplayed()
        composeRule.onNodeWithText("Home").assertDoesNotExist()
    }

    @Test
    fun conditionalMoviesTabRendersAndSelectsWhenEnabled() {
        var selected by mutableIntStateOf(0)
        var showMovies by mutableStateOf(false)
        val colors = EditorialColors.default()

        composeRule.setContent {
            SonoraTheme(editorialColors = colors) {
                CompositionLocalProvider(
                    LocalNewYear2027State provides NewYear2027RuntimeState.INACTIVE,
                    LocalReduceAnimations provides true
                ) {
                    FloatingBottomNavigation(
                        selectedIndex = selected,
                        colors = colors,
                        showMoviesTab = showMovies,
                        onSelectTab = { selected = it }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("nav_tab_movies").assertDoesNotExist()
        composeRule.runOnIdle { showMovies = true }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_tab_movies").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(4, selected)
        composeRule.onNodeWithTag("nav_tab_movies").assertIsSelected()
        composeRule.onNodeWithText("Movies").assertIsDisplayed()
        composeRule.onNodeWithText("Home").assertDoesNotExist()
    }

    @Test
    fun rendersCleanlyInLightAndSeasonalThemes() {
        val lightColors = editorialColorsFor(
            mode = HomeThemeMode.WARM_CREAM,
            customAccentArgb = 0xFF0284C7,
            dynamicPalette = DynamicColorPalette.default()
        )
        val nyState = NewYear2027RuntimeState(
            phase = NewYear2027Policy.Phase.NEW_YEAR_DAY_24H,
            settings = NewYear2027Settings.DEFAULT,
            globalReduceAnimations = true
        )
        var useSeasonal by mutableStateOf(false)

        composeRule.setContent {
            SonoraTheme(editorialColors = lightColors) {
                CompositionLocalProvider(
                    LocalNewYear2027State provides if (useSeasonal) nyState else NewYear2027RuntimeState.INACTIVE,
                    LocalReduceAnimations provides true
                ) {
                    FloatingBottomNavigation(
                        selectedIndex = 3,
                        colors = lightColors,
                        showMoviesTab = true,
                        onSelectTab = {}
                    )
                }
            }
        }

        composeRule.onNodeWithText("Online").assertIsDisplayed()
        composeRule.runOnIdle { useSeasonal = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Online").assertIsDisplayed()
    }
}
