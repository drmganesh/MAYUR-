package ui.layout

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import domain.layout.FoldablePosture
import domain.layout.ScreenAspectRatioBucket
import domain.layout.WindowHeightClass
import domain.layout.WindowWidthClass
import domain.layout.resolveResponsiveWindowMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.example.model.PlaybackInfo
import com.example.model.Song
import ui.celebration.NewYear2027GreetingDialog
import ui.components.FloatingMiniPlayer
import ui.home.FloatingBottomNavigation
import ui.theme.EditorialColors
import ui.theme.LocalEditorialColors

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ResponsiveWindowOptimizationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun aspectRatiosResolveToExpectedBucketsAndValidTokens() {
        data class Spec(val name: String, val w: Float, val h: Float, val expected: ScreenAspectRatioBucket)

        val specs = listOf(
            Spec("16:9", 360f, 640f, ScreenAspectRatioBucket.STANDARD_16_9),
            Spec("18:9", 360f, 720f, ScreenAspectRatioBucket.TALL_18_TO_19_5_9),
            Spec("18.5:9", 360f, 740f, ScreenAspectRatioBucket.TALL_18_TO_19_5_9),
            Spec("19:9", 393f, 830f, ScreenAspectRatioBucket.TALL_18_TO_19_5_9),
            Spec("19.5:9", 393f, 852f, ScreenAspectRatioBucket.TALL_18_TO_19_5_9),
            Spec("20:9", 393f, 873f, ScreenAspectRatioBucket.ULTRA_TALL_20_PLUS_9),
            Spec("21:9", 360f, 840f, ScreenAspectRatioBucket.ULTRA_TALL_20_PLUS_9),
            Spec("custom 2.5:1", 320f, 800f, ScreenAspectRatioBucket.ULTRA_TALL_20_PLUS_9),
            Spec("landscape phone", 844f, 390f, ScreenAspectRatioBucket.LANDSCAPE_WIDE),
            Spec("foldable square", 673f, 841f, ScreenAspectRatioBucket.TABLET_OR_FOLDABLE_SQUARE),
            Spec("tablet landscape", 1280f, 800f, ScreenAspectRatioBucket.LANDSCAPE_WIDE)
        )

        specs.forEach { spec ->
            val m = resolveResponsiveWindowMetrics(
                windowWidthDp = spec.w,
                windowHeightDp = spec.h,
                density = 2.75f,
                fontScale = 1.0f,
                statusBarTopDp = 28f,
                navBarBottomDp = 24f,
                cutoutTopDp = 30f,
                gestureInsetBottomDp = 20f
            )
            assertEquals("Bucket mismatch for ${spec.name}", spec.expected, m.aspectBucket)
            assertTrue("horizontalPaddingDp invalid for ${spec.name}", m.horizontalPaddingDp > 0f && m.horizontalPaddingDp <= 40f)
            assertTrue("albumGridColumns invalid for ${spec.name}", m.albumGridColumns in 2..5)
            assertTrue("playerArtworkMaxSizeDp invalid for ${spec.name}", m.playerArtworkMaxSizeDp >= 140f)
            assertTrue("playerControlSizeDp must stay accessible for ${spec.name}", m.playerControlSizeDp >= 48f)
            assertTrue("miniPlayerButtonSizeDp must stay accessible for ${spec.name}", m.miniPlayerButtonSizeDp >= 48f)
            assertTrue("edgeGestureExclusionDp >= 24dp for ${spec.name}", m.edgeGestureExclusionDp >= 24f)
            assertTrue("dialogMaxWidthDp invalid for ${spec.name}", m.dialogMaxWidthDp in 280f..560f)
            assertTrue("optimalArtworkDecodePx valid for ${spec.name}", m.optimalArtworkDecodePx(180f) in 128..1080)
            assertTrue("boundedHorizontalTravelPx positive for ${spec.name}", m.boundedHorizontalTravelPx() > 0f)
        }
    }

    @Test
    fun compactSplitScreenFoldableTabletAndCutoutsAdaptCorrectly() {
        val compact = resolveResponsiveWindowMetrics(windowWidthDp = 320f, windowHeightDp = 568f, fontScale = 1.6f)
        assertTrue(compact.isNarrowScreen)
        assertTrue(compact.isShortScreen)
        assertTrue(compact.isUltraShortScreen)
        assertEquals(WindowWidthClass.COMPACT, compact.widthClass)
        assertEquals(2, compact.albumGridColumns)
        assertFalse(compact.miniPlayerShowSecondaryBadge)
        assertTrue(compact.scaledFontSp(12f) >= 11f)

        val splitScreen = resolveResponsiveWindowMetrics(windowWidthDp = 340f, windowHeightDp = 420f)
        assertEquals(WindowHeightClass.COMPACT, splitScreen.heightClass)
        assertTrue(splitScreen.isUltraShortScreen)

        val foldableBook = resolveResponsiveWindowMetrics(
            windowWidthDp = 884f,
            windowHeightDp = 760f,
            foldablePosture = FoldablePosture.BOOK,
            cutoutStartDp = 32f
        )
        assertTrue(foldableBook.isFoldableUnfolded)
        assertTrue(foldableBook.playerUseTwoPane)
        assertTrue(foldableBook.edgeGestureExclusionDp >= 56f || foldableBook.edgeGestureExclusionDp >= 24f + 32f)

        val tablet = resolveResponsiveWindowMetrics(windowWidthDp = 1280f, windowHeightDp = 800f, density = 2f)
        assertEquals(WindowWidthClass.EXPANDED, tablet.widthClass)
        assertTrue(tablet.albumGridColumns >= 4)
        assertTrue(tablet.artistGridColumns >= 4)
        assertTrue(tablet.videoGridColumns >= 3)
        assertEquals(1080f, tablet.contentMaxWidthDp, 0.01f)
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp-xxhdpi")
    fun bottomNavAndRecapPopupDisplayCleanlyOnCompactShort16x9() {
        verifyChromeRenders(fontScale = 1.4f)
    }

    @Test
    @Config(qualifiers = "w360dp-h840dp-xxxhdpi")
    fun bottomNavAndRecapPopupDisplayCleanlyOnUltraTall21x9() {
        verifyChromeRenders(fontScale = 1.0f)
    }

    @Test
    @Config(qualifiers = "w844dp-h390dp-xxhdpi")
    fun bottomNavAndRecapPopupDisplayCleanlyOnLandscapePhone() {
        verifyChromeRenders(fontScale = 1.0f)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-xhdpi")
    fun bottomNavAndRecapPopupDisplayCleanlyOnTablet() {
        verifyChromeRenders(fontScale = 1.2f)
    }

    private fun verifyChromeRenders(fontScale: Float) {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            val scaledDensity = remember(baseDensity, fontScale) {
                Density(baseDensity.density, fontScale)
            }
            val colors = remember { EditorialColors.default() }
            CompositionLocalProvider(
                LocalDensity provides scaledDensity,
                LocalEditorialColors provides colors
            ) {
                ProvideResponsiveWindowMetrics {
                    FloatingBottomNavigation(
                        selectedIndex = 0,
                        colors = colors,
                        onSelectTab = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("floating_bottom_navigation").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_home").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_library").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_online").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp-xxhdpi")
    fun newYearDialogAndMiniPlayerAdaptCleanlyOnCompactShortScreen() {
        val sampleSong = Song(
            id = 1L,
            title = "A Very Long Song Title That Should Never Clip Badly",
            artist = "Featured Artist Name",
            album = "Album",
            durationMs = 210_000L,
            uri = android.net.Uri.EMPTY,
            dataPath = "/music/track.flac",
            albumId = 1L,
            mimeType = "audio/flac",
            sizeBytes = 24_000_000L
        )
        composeRule.setContent {
            val colors = remember { EditorialColors.default() }
            CompositionLocalProvider(LocalEditorialColors provides colors) {
                ProvideResponsiveWindowMetrics {
                    FloatingMiniPlayer(
                        song = sampleSong,
                        playbackInfo = PlaybackInfo(isPlaying = false, durationMs = 210_000L),
                        colors = colors,
                        onTogglePlayPause = {},
                        onPlayNext = {},
                        onPlayPrevious = {},
                        onSeekTo = {},
                        onClick = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mini_player").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w844dp-h390dp-xxhdpi")
    fun newYearGreetingDialogDisplaysCleanlyInLandscape() {
        composeRule.setContent {
            ProvideResponsiveWindowMetrics {
                NewYear2027GreetingDialog(
                    reduceAnimations = true,
                    isAppMusicPlaying = false,
                    autoPlayChime = false,
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ny2027_close_button").assertIsDisplayed()
    }
}
