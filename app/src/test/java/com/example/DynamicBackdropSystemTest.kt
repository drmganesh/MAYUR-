package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.example.model.Song
import data.preferences.BackdropPreferences
import domain.backdrop.AlbumArtPaletteExtractor
import domain.backdrop.BackdropArtworkStyle
import domain.backdrop.BackdropColorUtils
import domain.backdrop.BackdropConfiguration
import domain.backdrop.BackdropGradientDirection
import domain.backdrop.BackdropImageScaleMode
import domain.backdrop.BackdropPresetIds
import domain.backdrop.BackdropScreenId
import domain.backdrop.BackdropStyle
import domain.backdrop.BuiltInBackdropPresets
import domain.backdrop.DynamicBackdropManager
import domain.backdrop.DynamicBackdropRuntimeState
import domain.backdrop.DynamicBackdropSettingsState
import domain.backdrop.ExtractedBackdropPalette
import domain.backdrop.PerScreenBackdropSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.backdrop.DynamicBackdropLayer
import ui.backdrop.ProvideDynamicBackdropState

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DynamicBackdropSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AlbumArtPaletteExtractor.clearCache()
    }

    private fun createVibrantTestBitmap(primaryArgb: Int, secondaryArgb: Int): Bitmap {
        val bmp = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint()
        paint.color = primaryArgb
        canvas.drawRect(0f, 0f, 240f, 140f, paint)
        paint.color = secondaryArgb
        canvas.drawRect(0f, 140f, 240f, 240f, paint)
        return bmp
    }

    @Test
    fun paletteExtractor_extractsDistinctColorsCachesAndFallsBackSafely() = runBlocking {
        // Missing artwork falls back gracefully
        val fallback = AlbumArtPaletteExtractor.extractFromBitmap(null, "missing_art")
        assertTrue("Null bitmap must return fallback palette", fallback.isFallback)

        // Real vibrant artwork extracts and caches
        val bitmapA = createVibrantTestBitmap(0xFFD93848.toInt(), 0xFF1D4E89.toInt())
        val bitmapB = createVibrantTestBitmap(0xFF14A38B.toInt(), 0xFF6B2FA0.toInt())
        try {
            val palA = AlbumArtPaletteExtractor.extractFromBitmap(bitmapA, "track_red_blue")
            val palB = AlbumArtPaletteExtractor.extractFromBitmap(bitmapB, "track_teal_purple")

            assertFalse(palA.isFallback)
            assertFalse(palB.isFallback)
            assertNotEquals("Different album art must extract distinct dominant colors", palA.dominant, palB.dominant)
            assertEquals("Cached palette should match extracted palette", palA, AlbumArtPaletteExtractor.getCachedPalette("track_red_blue"))

            // Downsampled blur bitmap stays compact in memory (<= 112px max edge)
            val blurred = AlbumArtPaletteExtractor.createDownsampledBlurredBitmap(bitmapA)
            assertNotNull("Blurred downsampled bitmap should succeed", blurred)
            assertTrue("Blurred bitmap width must stay <= 112px", blurred!!.width <= 112)
            assertTrue("Blurred bitmap height must stay <= 112px", blurred.height <= 112)
            blurred.recycle()
        } finally {
            bitmapA.recycle()
            bitmapB.recycle()
        }
    }

    @Test
    fun backdropManager_artworkKeyReactsToTrackChangeAndLateArrivingOnlineArtwork() {
        val offlineTrack = Song(
            id = 101L,
            title = "Offline Song",
            artist = "Local Artist",
            album = "Album A",
            albumId = 10L,
            durationMs = 200_000L,
            uri = Uri.parse("content://media/external/audio/media/101"),
            dataPath = "/storage/emulated/0/Music/offline_101.mp3",
            mimeType = "audio/mpeg",
            sizeBytes = 5_000_000L,
            isOnline = false
        )
        val onlineWithoutArt = Song(
            id = 202L,
            title = "Online Song",
            artist = "Streaming Artist",
            album = "Single",
            albumId = 0L,
            durationMs = 210_000L,
            uri = Uri.parse("https://example.com/stream/202"),
            dataPath = "",
            mimeType = "audio/mp4",
            sizeBytes = 0L,
            isOnline = true,
            artworkUrl = null
        )
        val onlineWithArt = onlineWithoutArt.copy(artworkUrl = "https://img.example.com/cover_202.jpg")

        val keyOffline = DynamicBackdropManager.buildArtworkKey(offlineTrack)
        val keyOnlineBefore = DynamicBackdropManager.buildArtworkKey(onlineWithoutArt)
        val keyOnlineAfter = DynamicBackdropManager.buildArtworkKey(onlineWithArt)

        assertNotEquals(keyOffline, keyOnlineBefore)
        assertNotEquals(
            "Late-arriving artworkUrl must produce a distinct key so backdrop refreshes automatically",
            keyOnlineBefore,
            keyOnlineAfter
        )
    }

    @Test
    fun inheritanceHierarchy_globalDefaultAndPerScreenOverridesStayIndependent() {
        val global = BackdropConfiguration(
            enabled = true,
            useAlbumArtColors = true,
            style = BackdropStyle.SOFT_GRADIENT
        )
        val eqOverride = BackdropConfiguration(
            enabled = true,
            useAlbumArtColors = false,
            style = BackdropStyle.DARK_CINEMATIC_GRADIENT,
            primaryColorArgb = 0xFF1E293B.toInt()
        )
        val studioOverride = BackdropConfiguration(
            enabled = true,
            useAlbumArtColors = true,
            style = BackdropStyle.ABSTRACT_COLOR_WAVES
        )
        val orbitOverride = BackdropConfiguration(
            enabled = true,
            useAlbumArtColors = false,
            style = BackdropStyle.AMBIENT_COLOR_GLOW,
            primaryColorArgb = 0xFF00A8B5.toInt()
        )

        val state = DynamicBackdropSettingsState(
            globalConfig = global,
            screenOverrides = mapOf(
                BackdropScreenId.EQUALIZER.id to PerScreenBackdropSettings(
                    screenId = BackdropScreenId.EQUALIZER.id,
                    useGlobalSettings = false,
                    config = eqOverride
                ),
                BackdropScreenId.AUDIO_STUDIO.id to PerScreenBackdropSettings(
                    screenId = BackdropScreenId.AUDIO_STUDIO.id,
                    useGlobalSettings = false,
                    config = studioOverride
                ),
                BackdropScreenId.STUDIO_ORBIT.id to PerScreenBackdropSettings(
                    screenId = BackdropScreenId.STUDIO_ORBIT.id,
                    useGlobalSettings = false,
                    config = orbitOverride
                )
            )
        )

        // Home inherits global
        assertEquals(BackdropStyle.SOFT_GRADIENT, state.resolveForScreen(BackdropScreenId.HOME).style)
        // Equalizer uses its own independent override
        assertEquals(BackdropStyle.DARK_CINEMATIC_GRADIENT, state.resolveForScreen(BackdropScreenId.EQUALIZER).style)
        // Hall inherits Audio Studio override
        assertEquals(BackdropStyle.ABSTRACT_COLOR_WAVES, state.resolveForScreen(BackdropScreenId.STUDIO_HALL).style)
        // Orbit uses its own mode-specific override without changing Hall
        assertEquals(BackdropStyle.AMBIENT_COLOR_GLOW, state.resolveForScreen(BackdropScreenId.STUDIO_ORBIT).style)
    }

    @Test
    fun dataStorePersistence_persistsGlobalOverridesPresetsAndIsolatedResets() = runBlocking {
        val prefs = BackdropPreferences(context)
        prefs.resetAllSuspend(clearCustomPresets = true)

        // 1. Customize Equalizer and Profile independently
        val eqConfig = BackdropConfiguration(
            enabled = true,
            useAlbumArtColors = false,
            style = BackdropStyle.DARK_CINEMATIC_GRADIENT,
            primaryColorArgb = 0xFF223344.toInt(),
            gradientDirection = BackdropGradientDirection.DIAGONAL_TL_BR
        )
        val profileConfig = BackdropConfiguration(
            enabled = true,
            useAlbumArtColors = false,
            style = BackdropStyle.MINIMAL_SOLID,
            primaryColorArgb = 0xFF442255.toInt()
        )
        prefs.setScreenOverrideSuspend(BackdropScreenId.EQUALIZER, eqConfig)
        prefs.setScreenOverrideSuspend(BackdropScreenId.PROFILE, profileConfig)

        // 2. Updating global must NOT overwrite individually customized screens
        prefs.updateGlobalConfigSuspend {
            it.copy(style = BackdropStyle.RADIAL_GRADIENT, gradientIntensity = 0.77f)
        }

        // 3. Save, rename, and apply custom preset to multiple screens
        val savedPreset = prefs.saveCustomPresetSuspend(
            name = "Velvet Night",
            config = BackdropConfiguration(
                enabled = true,
                useAlbumArtColors = false,
                style = BackdropStyle.AMBIENT_COLOR_GLOW,
                primaryColorArgb = 0xFF7733AA.toInt()
            )
        )
        assertNotNull(savedPreset)
        prefs.renameCustomPresetSuspend(savedPreset!!.id, "Velvet Aurora")
        prefs.applyPresetToScreensSuspend(
            savedPreset.copy(name = "Velvet Aurora"),
            setOf(BackdropScreenId.MUSIC_PLAYER, BackdropScreenId.QUEUE)
        )

        // 4. Read back via a fresh BackdropPreferences handle (simulating app restart)
        val reloaded = BackdropPreferences(context).settingsStateFlow.first()
        assertEquals(BackdropStyle.RADIAL_GRADIENT, reloaded.globalConfig.style)
        assertEquals(BackdropStyle.DARK_CINEMATIC_GRADIENT, reloaded.resolveForScreen(BackdropScreenId.EQUALIZER).style)
        assertEquals(BackdropStyle.MINIMAL_SOLID, reloaded.resolveForScreen(BackdropScreenId.PROFILE).style)
        assertEquals(BackdropStyle.AMBIENT_COLOR_GLOW, reloaded.resolveForScreen(BackdropScreenId.MUSIC_PLAYER).style)
        assertEquals(BackdropStyle.AMBIENT_COLOR_GLOW, reloaded.resolveForScreen(BackdropScreenId.QUEUE).style)
        assertTrue(reloaded.customPresets.any { it.name == "Velvet Aurora" })

        // 5. Resetting one screen must NOT reset other customized screens
        prefs.resetScreenToGlobalSuspend(BackdropScreenId.EQUALIZER)
        val afterSingleReset = prefs.settingsStateFlow.first()
        assertEquals(BackdropStyle.RADIAL_GRADIENT, afterSingleReset.resolveForScreen(BackdropScreenId.EQUALIZER).style)
        assertEquals(BackdropStyle.MINIMAL_SOLID, afterSingleReset.resolveForScreen(BackdropScreenId.PROFILE).style)

        // 6. Delete custom preset & Reset All restores defaults
        prefs.deleteCustomPresetSuspend(savedPreset.id)
        prefs.resetAllSuspend(clearCustomPresets = true)
        val afterResetAll = prefs.settingsStateFlow.first()
        assertEquals(BackdropStyle.SOFT_GRADIENT, afterResetAll.globalConfig.style)
        assertEquals(0, afterResetAll.customizedScreenCount())
        assertTrue(afterResetAll.customPresets.isEmpty())
    }

    @Test
    fun hexColorUtils_parsesValidAndRejectsMalformedValues() {
        assertEquals(0xFF7B4A58.toInt(), BackdropColorUtils.parseHexColor("#7B4A58"))
        assertEquals(0xFF00A8B5.toInt(), BackdropColorUtils.parseHexColor("00a8b5"))
        assertEquals("#7B4A58", BackdropColorUtils.formatHexRgb(0xFF7B4A58.toInt()))
        assertNull(BackdropColorUtils.parseHexColor("#123"))
        assertNull(BackdropColorUtils.parseHexColor("ZZZZZZ"))
        assertEquals(25, BuiltInBackdropPresets.all.size)
        assertEquals(9, BuiltInBackdropPresets.albumArtPresets.size)
        assertEquals(16, BuiltInBackdropPresets.artisticPresets.size)
        assertNotNull(BuiltInBackdropPresets.findById(BackdropPresetIds.DYNAMIC_ALBUM_ART))
    }

    @Test
    fun composeRenderer_allNineBackdropStylesRenderAndRespectPerScreenDisable() {
        val runtime = DynamicBackdropRuntimeState(
            settings = DynamicBackdropSettingsState(
                globalConfig = BackdropConfiguration(
                    enabled = true,
                    style = BackdropStyle.SOFT_GRADIENT,
                    animationEnabled = false
                ),
                screenOverrides = mapOf(
                    BackdropScreenId.SEARCH.id to PerScreenBackdropSettings(
                        screenId = BackdropScreenId.SEARCH.id,
                        useGlobalSettings = false,
                        config = BackdropConfiguration(enabled = false)
                    )
                )
            ),
            albumArtPalette = ExtractedBackdropPalette.default("test_palette")
        )

        composeRule.setContent {
            ProvideDynamicBackdropState(state = runtime) {
                Box(modifier = Modifier.fillMaxSize()) {
                    BackdropStyle.entries.forEach { style ->
                        DynamicBackdropLayer(
                            screenId = BackdropScreenId.HOME,
                            overrideConfig = BackdropConfiguration(
                                enabled = true,
                                style = style,
                                animationEnabled = false
                            ),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    // Disabled screen renders no backdrop node
                    DynamicBackdropLayer(
                        screenId = BackdropScreenId.SEARCH,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(9, BackdropStyle.entries.size)
        composeRule.onNodeWithTag("dynamic_backdrop_search").assertDoesNotExist()
        val homeNodes = composeRule.onAllNodesWithTag("dynamic_backdrop_home")
        homeNodes.assertCountEquals(BackdropStyle.entries.size)
        homeNodes[0].assertIsDisplayed()
    }

    @Test
    fun actualArtworkPipeline_downsamplesCachesSeparatelyAndSupportsAllSevenStylesAndFallback() = runBlocking {
        // 1. Oversized artwork is downsampled cleanly (<= 512px display, <= 112px pre-blur) and cached separately
        val largeSource = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888)
        Canvas(largeSource).drawRect(0f, 0f, 1200f, 900f, Paint().apply { color = 0xFFCC4466.toInt() })
        val (displayBmp, blurredBmp) = AlbumArtPaletteExtractor.getOrCreateProcessedArtwork(largeSource, "cover_large_1")
        assertNotNull(displayBmp)
        assertNotNull(blurredBmp)
        assertTrue("Display artwork max edge must be <= 512px", maxOf(displayBmp!!.width, displayBmp.height) <= 512)
        assertTrue("Blurred artwork max edge must be <= 112px", maxOf(blurredBmp!!.width, blurredBmp.height) <= 112)
        assertEquals(displayBmp, AlbumArtPaletteExtractor.getCachedProcessedDisplayBitmap("cover_large_1"))
        assertEquals(blurredBmp, AlbumArtPaletteExtractor.getCachedProcessedBlurredBitmap("cover_large_1"))
        assertEquals(7, BackdropArtworkStyle.entries.size)
        assertEquals(4, BackdropImageScaleMode.entries.size)

        // 2. Render all 7 actual album art styles + 4 scaling modes + independent per-screen styles
        val palette = AlbumArtPaletteExtractor.extractFromBitmap(largeSource, "cover_large_1")
        val runtimeWithArt = DynamicBackdropRuntimeState(
            settings = DynamicBackdropSettingsState(
                globalConfig = BackdropConfiguration(
                    enabled = true,
                    useActualAlbumArtImage = true,
                    artworkStyle = BackdropArtworkStyle.AMBIENT_COVER,
                    animationEnabled = false
                ),
                screenOverrides = mapOf(
                    BackdropScreenId.MUSIC_PLAYER.id to PerScreenBackdropSettings(
                        screenId = BackdropScreenId.MUSIC_PLAYER.id,
                        useGlobalSettings = false,
                        config = BackdropConfiguration(
                            enabled = true,
                            useActualAlbumArtImage = true,
                            artworkStyle = BackdropArtworkStyle.FULL_COVER,
                            imageScaleMode = BackdropImageScaleMode.FIT_CENTER,
                            imageOpacity = 0.92f,
                            darkOverlayIntensity = 0.30f,
                            colorOverlayIntensity = 0.15f,
                            backgroundBrightness = 1.05f,
                            backgroundSaturation = 1.15f,
                            animationEnabled = false
                        )
                    ),
                    BackdropScreenId.EQUALIZER.id to PerScreenBackdropSettings(
                        screenId = BackdropScreenId.EQUALIZER.id,
                        useGlobalSettings = false,
                        config = BackdropConfiguration(
                            enabled = true,
                            useActualAlbumArtImage = true,
                            artworkStyle = BackdropArtworkStyle.DARK_CINEMATIC,
                            imageScaleMode = BackdropImageScaleMode.ZOOMED_IMMERSIVE,
                            animationEnabled = false
                        )
                    ),
                    BackdropScreenId.AUDIO_STUDIO.id to PerScreenBackdropSettings(
                        screenId = BackdropScreenId.AUDIO_STUDIO.id,
                        useGlobalSettings = false,
                        config = BackdropConfiguration(
                            enabled = true,
                            useActualAlbumArtImage = true,
                            artworkStyle = BackdropArtworkStyle.BLURRED_COVER,
                            blurIntensity = 0.80f,
                            animationEnabled = false
                        )
                    ),
                    BackdropScreenId.LIBRARY.id to PerScreenBackdropSettings(
                        screenId = BackdropScreenId.LIBRARY.id,
                        useGlobalSettings = false,
                        config = BackdropConfiguration(
                            enabled = true,
                            useActualAlbumArtImage = true,
                            artworkStyle = BackdropArtworkStyle.SOFT_COVER,
                            imageScaleMode = BackdropImageScaleMode.TOP_FOCUS,
                            animationEnabled = false
                        )
                    ),
                    BackdropScreenId.PROFILE.id to PerScreenBackdropSettings(
                        screenId = BackdropScreenId.PROFILE.id,
                        useGlobalSettings = false,
                        config = BackdropConfiguration(
                            enabled = true,
                            useActualAlbumArtImage = true,
                            artworkStyle = BackdropArtworkStyle.MINIMAL_ARTWORK,
                            animationEnabled = false
                        )
                    )
                )
            ),
            albumArtPalette = palette,
            displayArtwork = displayBmp.asImageBitmap(),
            blurredArtwork = blurredBmp.asImageBitmap(),
            activeArtworkKey = "cover_large_1"
        )

        composeRule.setContent {
            ProvideDynamicBackdropState(state = runtimeWithArt) {
                Box(modifier = Modifier.fillMaxSize()) {
                    DynamicBackdropLayer(screenId = BackdropScreenId.HOME, modifier = Modifier.fillMaxSize())
                    DynamicBackdropLayer(screenId = BackdropScreenId.MUSIC_PLAYER, modifier = Modifier.fillMaxSize())
                    DynamicBackdropLayer(screenId = BackdropScreenId.EQUALIZER, modifier = Modifier.fillMaxSize())
                    DynamicBackdropLayer(screenId = BackdropScreenId.STUDIO_ORBIT, modifier = Modifier.fillMaxSize())
                    DynamicBackdropLayer(screenId = BackdropScreenId.LIBRARY, modifier = Modifier.fillMaxSize())
                    DynamicBackdropLayer(screenId = BackdropScreenId.PROFILE, modifier = Modifier.fillMaxSize())
                    DynamicBackdropLayer(
                        screenId = BackdropScreenId.QUEUE,
                        overrideConfig = BackdropConfiguration(
                            enabled = true,
                            useActualAlbumArtImage = true,
                            artworkStyle = BackdropArtworkStyle.FROSTED_ARTWORK,
                            animationEnabled = false
                        ),
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dynamic_backdrop_artwork_home_ambient_cover").assertIsDisplayed()
        composeRule.onNodeWithTag("dynamic_backdrop_artwork_music_player_full_cover").assertIsDisplayed()
        composeRule.onNodeWithTag("dynamic_backdrop_artwork_equalizer_dark_cinematic").assertIsDisplayed()
        composeRule.onNodeWithTag("dynamic_backdrop_artwork_studio_orbit_blurred_cover").assertIsDisplayed()
        composeRule.onNodeWithTag("dynamic_backdrop_artwork_library_soft_cover").assertIsDisplayed()
        composeRule.onNodeWithTag("dynamic_backdrop_artwork_profile_minimal_artwork").assertIsDisplayed()
        composeRule.onNodeWithTag("dynamic_backdrop_artwork_queue_frosted_artwork").assertIsDisplayed()
        largeSource.recycle()
    }

    @Test
    fun dataStorePersistence_persistsActualArtworkStylesOverlaysScalingAndMissingArtFallback() = runBlocking {
        val prefs = BackdropPreferences(context)
        prefs.resetAllSuspend(clearCustomPresets = true)
        prefs.updateGlobalConfigSuspend { it.copy(enabled = true) }

        prefs.setScreenOverrideSuspend(
            BackdropScreenId.MUSIC_PLAYER,
            BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                artworkStyle = BackdropArtworkStyle.FULL_COVER,
                imageScaleMode = BackdropImageScaleMode.FIT_CENTER,
                blurIntensity = 0.25f,
                imageOpacity = 0.94f,
                darkOverlayIntensity = 0.28f,
                colorOverlayIntensity = 0.18f,
                backgroundBrightness = 1.10f,
                backgroundSaturation = 1.25f,
                animationEnabled = false
            )
        )
        prefs.setScreenOverrideSuspend(
            BackdropScreenId.PROFILE,
            BackdropConfiguration(
                enabled = true,
                useActualAlbumArtImage = true,
                artworkStyle = BackdropArtworkStyle.FROSTED_ARTWORK,
                imageScaleMode = BackdropImageScaleMode.TOP_FOCUS
            )
        )

        val reloaded = BackdropPreferences(context).settingsStateFlow.first()
        val playerCfg = reloaded.resolveForScreen(BackdropScreenId.MUSIC_PLAYER)
        val profileCfg = reloaded.resolveForScreen(BackdropScreenId.PROFILE)

        assertTrue(playerCfg.useActualAlbumArtImage)
        assertEquals(BackdropArtworkStyle.FULL_COVER, playerCfg.artworkStyle)
        assertEquals(BackdropImageScaleMode.FIT_CENTER, playerCfg.imageScaleMode)
        assertEquals(0.94f, playerCfg.imageOpacity, 0.005f)
        assertEquals(0.28f, playerCfg.darkOverlayIntensity, 0.005f)
        assertEquals(0.18f, playerCfg.colorOverlayIntensity, 0.005f)
        assertEquals(1.10f, playerCfg.backgroundBrightness, 0.005f)
        assertEquals(1.25f, playerCfg.backgroundSaturation, 0.005f)
        assertEquals(BackdropArtworkStyle.FROSTED_ARTWORK, profileCfg.artworkStyle)
        assertEquals(BackdropImageScaleMode.TOP_FOCUS, profileCfg.imageScaleMode)

        // Missing artwork gracefully falls back to color backdrop without crashing
        val missingArtRuntime = DynamicBackdropRuntimeState(
            settings = reloaded,
            albumArtPalette = ExtractedBackdropPalette.default("missing"),
            displayArtwork = null,
            blurredArtwork = null,
            activeArtworkKey = "missing"
        )
        composeRule.setContent {
            ProvideDynamicBackdropState(state = missingArtRuntime) {
                DynamicBackdropLayer(
                    screenId = BackdropScreenId.MUSIC_PLAYER,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dynamic_backdrop_music_player").assertIsDisplayed()
        composeRule.onNodeWithTag("dynamic_backdrop_artwork_music_player_full_cover").assertDoesNotExist()
        prefs.resetAllSuspend(clearCustomPresets = true)
    }
}
