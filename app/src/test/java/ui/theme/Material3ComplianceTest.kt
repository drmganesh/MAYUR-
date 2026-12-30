package ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.model.ThemeMode
import com.example.ui.theme.MayurM3Contrast
import com.example.ui.theme.SonoraAmoledColorScheme
import com.example.ui.theme.SonoraDarkColorScheme
import com.example.ui.theme.SonoraLightColorScheme
import com.example.ui.theme.SonoraShapes
import com.example.ui.theme.SonoraTheme
import com.example.ui.theme.Typography
import com.example.ui.theme.colorSchemeToEditorialColors
import com.example.ui.theme.editorialToColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import data.preferences.NewYear2027Settings
import domain.celebration.NewYear2027Policy
import ui.celebration.LocalNewYear2027State
import ui.celebration.NewYear2027RuntimeState
import ui.celebration.applyNewYear2027SeasonalOverlay
import ui.home.FloatingBottomNavigation
import ui.home.MayurNavigationRail

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Material3ComplianceTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun typographyDefinesAll15RolesWithValidLineHeight() {
        val roles = listOf(
            "displayLarge" to Typography.displayLarge,
            "displayMedium" to Typography.displayMedium,
            "displaySmall" to Typography.displaySmall,
            "headlineLarge" to Typography.headlineLarge,
            "headlineMedium" to Typography.headlineMedium,
            "headlineSmall" to Typography.headlineSmall,
            "titleLarge" to Typography.titleLarge,
            "titleMedium" to Typography.titleMedium,
            "titleSmall" to Typography.titleSmall,
            "bodyLarge" to Typography.bodyLarge,
            "bodyMedium" to Typography.bodyMedium,
            "bodySmall" to Typography.bodySmall,
            "labelLarge" to Typography.labelLarge,
            "labelMedium" to Typography.labelMedium,
            "labelSmall" to Typography.labelSmall
        )
        assertEquals(15, roles.size)
        roles.forEach { (name, style) ->
            assertTrue("$name fontSize must be > 0", style.fontSize.value > 0f)
            assertTrue(
                "$name lineHeight (${style.lineHeight}) must be >= fontSize (${style.fontSize})",
                style.lineHeight.value >= style.fontSize.value
            )
        }
    }

    @Test
    fun coreColorSchemesMeetWcagContrastAndDistinctTonalRoles() {
        val schemes = listOf(
            "AMOLED" to SonoraAmoledColorScheme,
            "Dark" to SonoraDarkColorScheme,
            "Light" to SonoraLightColorScheme
        )
        schemes.forEach { (name, scheme) ->
            assertSchemeCompliance(name, scheme)
        }
    }

    @Test
    fun editorialToColorSchemePreservesDistinctSecondaryAndContrastAcrossModes() {
        val darkModeColors = EditorialColors.default()
        val darkScheme = editorialToColorScheme(darkModeColors)
        assertSchemeCompliance("EditorialDarkDefault", darkScheme)
        assertNotEquals(
            "Dark editorial scheme must keep secondary distinct from primary",
            darkScheme.primary,
            darkScheme.secondary
        )

        val lightModeColors = editorialColorsFor(
            mode = HomeThemeMode.WARM_CREAM,
            customAccentArgb = 0xFF5C6BC0,
            dynamicPalette = DynamicColorPalette.default()
        )
        val lightScheme = editorialToColorScheme(lightModeColors)
        assertSchemeCompliance("EditorialWarmCream", lightScheme)

        val projected = colorSchemeToEditorialColors(lightScheme, isDark = false)
        assertEquals(lightScheme.background, projected.background)
        assertEquals(lightScheme.primary, projected.accentStrong)
    }

    @Test
    fun newYear2027OverlayRemainsM3ContrastCompliant() {
        val nyState = NewYear2027RuntimeState(
            phase = NewYear2027Policy.Phase.NEW_YEAR_DAY_24H,
            settings = NewYear2027Settings.DEFAULT,
            globalReduceAnimations = false
        )
        val overlaid = applyNewYear2027SeasonalOverlay(EditorialColors.default(), nyState)
        val scheme = editorialToColorScheme(overlaid)
        assertSchemeCompliance("NewYear2027Overlay", scheme)
    }

    @Test
    @Config(sdk = [26])
    fun dynamicYouFallsBackCleanlyOnApi26AndProvidesSonoraShapes() {
        var capturedPrimary: androidx.compose.ui.graphics.Color? = null
        var capturedMediumShape: androidx.compose.ui.graphics.Shape? = null
        composeRule.setContent {
            SonoraTheme(
                themeMode = ThemeMode.DYNAMIC_YOU,
                editorialColors = EditorialColors.default()
            ) {
                capturedPrimary = MaterialTheme.colorScheme.primary
                capturedMediumShape = MaterialTheme.shapes.medium
            }
        }
        composeRule.waitForIdle()
        assertTrue(capturedPrimary == SonoraDarkColorScheme.primary || capturedPrimary == SonoraLightColorScheme.primary)
        assertEquals(SonoraShapes.medium, capturedMediumShape)
    }

    @Test
    fun floatingBottomNavigationAndNavigationRailRenderAndDispatchClicks() {
        var selectedBottom = 0
        var selectedRail = 0
        val colors = EditorialColors.default()

        composeRule.setContent {
            SonoraTheme(editorialColors = colors) {
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalNewYear2027State provides NewYear2027RuntimeState.INACTIVE
                ) {
                    androidx.compose.foundation.layout.Column {
                        FloatingBottomNavigation(
                            selectedIndex = selectedBottom,
                            colors = colors,
                            onSelectTab = { selectedBottom = it }
                        )
                        MayurNavigationRail(
                            selectedIndex = selectedRail,
                            colors = colors,
                            onSelectTab = { selectedRail = it }
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("floating_bottom_navigation").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_library").performClick()
        assertEquals(2, selectedBottom)

        composeRule.onNodeWithTag("mayur_navigation_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_rail_tab_online").performClick()
        assertEquals(3, selectedRail)
    }

    private fun assertSchemeCompliance(name: String, scheme: ColorScheme) {
        val bgContrast = MayurM3Contrast.contrastRatio(scheme.onBackground, scheme.background)
        val surfaceContrast = MayurM3Contrast.contrastRatio(scheme.onSurface, scheme.surface)
        val primaryContrast = MayurM3Contrast.contrastRatio(scheme.onPrimary, scheme.primary)
        val errorContrast = MayurM3Contrast.contrastRatio(scheme.onError, scheme.error)

        assertTrue("$name onBackground/background contrast $bgContrast < 4.5", bgContrast >= 4.5f)
        assertTrue("$name onSurface/surface contrast $surfaceContrast < 4.5", surfaceContrast >= 4.5f)
        assertTrue("$name onPrimary/primary contrast $primaryContrast < 3.0", primaryContrast >= 3.0f)
        assertTrue("$name onError/error contrast $errorContrast < 3.0", errorContrast >= 3.0f)
        assertNotEquals("$name surfaceContainerLowest vs Highest must differ", scheme.surfaceContainerLowest, scheme.surfaceContainerHighest)
    }
}
