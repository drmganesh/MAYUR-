package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import domain.backdrop.AlbumArtPaletteExtractor
import domain.backdrop.BackdropArtworkStyle
import domain.backdrop.BackdropConfiguration
import domain.backdrop.BackdropImageScaleMode
import domain.backdrop.BackdropScreenId
import domain.backdrop.BackdropStyle
import domain.backdrop.DynamicBackdropRuntimeState
import domain.backdrop.DynamicBackdropSettingsState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.backdrop.DynamicBackdropLayer
import ui.backdrop.ProvideDynamicBackdropState

/**
 * Verifies Android 8.0 (API 26) compatibility for Actual Playing Album Art backdrops
 * (all 7 artwork display styles using sharp + pre-blurred blending without RenderEffect API 31+)
 * and fallback gradient/wave styles.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class DynamicBackdropApi26Test {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun api26_actualAlbumArtAllSevenStylesAndFallbackRenderWithoutCrash() = runBlocking {
        val src = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
        Canvas(src).drawRect(0f, 0f, 240f, 240f, Paint().apply { color = 0xFF3A5BA0.toInt() })
        val palette = AlbumArtPaletteExtractor.extractFromBitmap(src, "api26_test_cover")
        val (display, blurred) = AlbumArtPaletteExtractor.getOrCreateProcessedArtwork(src, "api26_test_cover")
        assertNotNull(display)
        assertNotNull(blurred)

        val runtime = DynamicBackdropRuntimeState(
            settings = DynamicBackdropSettingsState(
                globalConfig = BackdropConfiguration(
                    enabled = true,
                    useActualAlbumArtImage = true,
                    artworkStyle = BackdropArtworkStyle.BLURRED_COVER,
                    blurIntensity = 0.75f,
                    animationEnabled = false
                )
            ),
            albumArtPalette = palette,
            displayArtwork = display!!.asImageBitmap(),
            blurredArtwork = blurred!!.asImageBitmap(),
            activeArtworkKey = "api26_test_cover"
        )

        composeRule.setContent {
            ProvideDynamicBackdropState(state = runtime) {
                Box(modifier = Modifier.fillMaxSize()) {
                    BackdropArtworkStyle.entries.forEach { artStyle ->
                        DynamicBackdropLayer(
                            screenId = BackdropScreenId.MUSIC_PLAYER,
                            overrideConfig = BackdropConfiguration(
                                enabled = true,
                                useActualAlbumArtImage = true,
                                artworkStyle = artStyle,
                                imageScaleMode = BackdropImageScaleMode.FIT_CENTER,
                                blurIntensity = 0.70f,
                                animationEnabled = false
                            ),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    DynamicBackdropLayer(
                        screenId = BackdropScreenId.AUDIO_STUDIO,
                        overrideConfig = BackdropConfiguration(
                            enabled = true,
                            useActualAlbumArtImage = false,
                            style = BackdropStyle.ABSTRACT_COLOR_WAVES,
                            animationEnabled = false
                        ),
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        composeRule.waitForIdle()
        BackdropArtworkStyle.entries.forEach { artStyle ->
            composeRule.onNodeWithTag("dynamic_backdrop_artwork_music_player_${artStyle.id}").assertIsDisplayed()
        }
        composeRule.onNodeWithTag("dynamic_backdrop_audio_studio").assertIsDisplayed()

        src.recycle()
    }

    @Test
    fun api26_allSixteenArtisticStylesAndEightCombinationModesRenderWithoutCrash() = runBlocking {
        val src = Bitmap.createBitmap(180, 180, Bitmap.Config.ARGB_8888)
        Canvas(src).drawRect(0f, 0f, 180f, 180f, Paint().apply { color = 0xFF6A3890.toInt() })
        val palette = AlbumArtPaletteExtractor.extractFromBitmap(src, "api26_artistic_cover")
        val (display, blurred) = AlbumArtPaletteExtractor.getOrCreateProcessedArtwork(src, "api26_artistic_cover")
        assertNotNull(display)

        val runtime = DynamicBackdropRuntimeState(
            settings = DynamicBackdropSettingsState(
                globalConfig = BackdropConfiguration(
                    enabled = true,
                    combinationMode = domain.backdrop.BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                    animationEnabled = false,
                    musicSyncEnabled = false
                )
            ),
            albumArtPalette = palette,
            displayArtwork = display!!.asImageBitmap(),
            blurredArtwork = blurred?.asImageBitmap(),
            activeArtworkKey = "api26_artistic_cover"
        )

        composeRule.setContent {
            ProvideDynamicBackdropState(state = runtime) {
                Box(modifier = Modifier.fillMaxSize()) {
                    domain.backdrop.ArtisticBackdropStyle.entries.forEach { artStyle ->
                        DynamicBackdropLayer(
                            screenId = BackdropScreenId.HOME,
                            overrideConfig = BackdropConfiguration(
                                enabled = true,
                                combinationMode = domain.backdrop.BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                                artisticStyle = artStyle,
                                animationEnabled = false,
                                musicSyncEnabled = false
                            ),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    domain.backdrop.BackdropCombinationMode.entries.forEach { combo ->
                        DynamicBackdropLayer(
                            screenId = BackdropScreenId.EQUALIZER,
                            overrideConfig = BackdropConfiguration(
                                enabled = true,
                                combinationMode = combo,
                                artisticStyle = domain.backdrop.ArtisticBackdropStyle.AURORA_FLOW,
                                animationEnabled = false,
                                musicSyncEnabled = false
                            ),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        domain.backdrop.ArtisticBackdropStyle.entries.forEach { artStyle ->
            composeRule.onNodeWithTag("dynamic_backdrop_artistic_home_${artStyle.id}").assertIsDisplayed()
        }
        src.recycle()
    }
}
