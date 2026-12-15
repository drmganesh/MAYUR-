package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import domain.backdrop.AlbumArtPaletteExtractor
import domain.backdrop.ArtisticBackdropStyle
import domain.backdrop.BackdropCombinationMode
import domain.backdrop.BackdropConfiguration
import domain.backdrop.BackdropPerformancePreset
import domain.backdrop.BackdropScreenId
import domain.backdrop.DynamicBackdropRuntimeState
import domain.backdrop.DynamicBackdropSettingsState
import domain.backdrop.MusicCharacterProfile
import domain.backdrop.MusicReactiveModulation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.backdrop.BackdropAdjustmentStudioContent
import ui.backdrop.BackdropSharedClock
import ui.backdrop.DynamicBackdropLayer
import ui.backdrop.LocalBackdropMusicReactiveState
import ui.backdrop.LocalBackdropSharedClock
import ui.backdrop.ProvideDynamicBackdropState

/**
 * Verifies Android 11 (API 30) and Expanded Tablet screen dimensions (840x1280dp) compatibility
 * for MAYUR's 16-style zero-allocation artistic backdrop engine, smooth style crossfade,
 * draw-phase music sync, shared animation clock, and Studio UI.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w840dp-h1280dp-xhdpi")
class DynamicBackdropApi30AndAdaptiveTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun api30Tablet_allSixteenProceduralStylesAndMusicSyncRenderSmoothlyWithoutCrash() = runBlocking {
        val src = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        Canvas(src).drawRect(0f, 0f, 200f, 200f, Paint().apply { color = 0xFF8C2F52.toInt() })
        val palette = AlbumArtPaletteExtractor.extractFromBitmap(src, "api30_tablet_cover")
        val (display, blurred) = AlbumArtPaletteExtractor.getOrCreateProcessedArtwork(src, "api30_tablet_cover")
        assertNotNull(display)

        val liveMod = MutableStateFlow(
            MusicReactiveModulation(
                lowEnergy = 0.72f,
                midEnergy = 0.54f,
                highEnergy = 0.48f,
                overallAmplitude = 0.66f,
                onsetStrength = 0.60f,
                hasLiveSignal = true,
                isPlaying = true,
                characterProfile = MusicCharacterProfile.ELECTRONIC
            )
        )
        val sharedClock = BackdropSharedClock(initialPhase = 0.35f)
        val runtime = DynamicBackdropRuntimeState(
            settings = DynamicBackdropSettingsState(
                globalConfig = BackdropConfiguration(
                    enabled = true,
                    combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                    performancePreset = BackdropPerformancePreset.BALANCED,
                    animationEnabled = false,
                    musicSyncEnabled = false
                )
            ),
            albumArtPalette = palette,
            displayArtwork = display!!.asImageBitmap(),
            blurredArtwork = blurred?.asImageBitmap(),
            activeArtworkKey = "api30_tablet_cover"
        )

        composeRule.setContent {
            CompositionLocalProvider(
                LocalBackdropSharedClock provides sharedClock,
                LocalBackdropMusicReactiveState provides liveMod
            ) {
                ProvideDynamicBackdropState(state = runtime) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        ArtisticBackdropStyle.entries.forEach { style ->
                            DynamicBackdropLayer(
                                screenId = BackdropScreenId.HOME,
                                overrideConfig = BackdropConfiguration(
                                    enabled = true,
                                    combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                                    artisticStyle = style,
                                    performancePreset = BackdropPerformancePreset.HIGH,
                                    animationEnabled = false,
                                    musicSyncEnabled = true
                                ),
                                overrideModulation = liveMod.value,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        ArtisticBackdropStyle.entries.forEach { style ->
            composeRule.onNodeWithTag("dynamic_backdrop_artistic_home_${style.id}").assertIsDisplayed()
        }
        src.recycle()
    }

    @Test
    fun api30Tablet_styleCrossfadeAndStudioSelectionWorkCleanly() = runBlocking {
        val src = Bitmap.createBitmap(180, 180, Bitmap.Config.ARGB_8888)
        Canvas(src).drawRect(0f, 0f, 180f, 180f, Paint().apply { color = 0xFF1F6B7A.toInt() })
        val palette = AlbumArtPaletteExtractor.extractFromBitmap(src, "api30_crossfade_cover")
        val (display, blurred) = AlbumArtPaletteExtractor.getOrCreateProcessedArtwork(src, "api30_crossfade_cover")
        assertNotNull(display)

        var selectedStyle by mutableStateOf(ArtisticBackdropStyle.COSMIC_FLOW)
        val runtime = DynamicBackdropRuntimeState(
            settings = DynamicBackdropSettingsState(
                globalConfig = BackdropConfiguration(
                    enabled = true,
                    combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                    animationEnabled = false,
                    musicSyncEnabled = false
                )
            ),
            albumArtPalette = palette,
            displayArtwork = display!!.asImageBitmap(),
            blurredArtwork = blurred?.asImageBitmap(),
            activeArtworkKey = "api30_crossfade_cover"
        )

        composeRule.setContent {
            ProvideDynamicBackdropState(state = runtime) {
                Box(modifier = Modifier.fillMaxSize()) {
                    DynamicBackdropLayer(
                        screenId = BackdropScreenId.MUSIC_PLAYER,
                        overrideConfig = BackdropConfiguration(
                            enabled = true,
                            combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                            artisticStyle = selectedStyle,
                            animationEnabled = false,
                            musicSyncEnabled = false,
                            transitionDurationMs = 300
                        ),
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dynamic_backdrop_artistic_music_player_cosmic_flow").assertIsDisplayed()

        // Switch style to Lotus Bloom and verify smooth crossfade settles cleanly
        selectedStyle = ArtisticBackdropStyle.LOTUS_BLOOM
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dynamic_backdrop_artistic_music_player_lotus_bloom").assertIsDisplayed()

        // Switch again to Musical Flow
        selectedStyle = ArtisticBackdropStyle.MUSICAL_FLOW
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dynamic_backdrop_artistic_music_player_musical_flow").assertIsDisplayed()

        src.recycle()
    }

    @Test
    fun api30Tablet_studioSelectsNewStylesAndPerformancePresetCleanly() = runBlocking {
        val src = Bitmap.createBitmap(180, 180, Bitmap.Config.ARGB_8888)
        Canvas(src).drawRect(0f, 0f, 180f, 180f, Paint().apply { color = 0xFF5A3E99.toInt() })
        val palette = AlbumArtPaletteExtractor.extractFromBitmap(src, "api30_studio_cover")
        val (display, blurred) = AlbumArtPaletteExtractor.getOrCreateProcessedArtwork(src, "api30_studio_cover")
        assertNotNull(display)

        var applied: BackdropConfiguration? = null
        val runtime = DynamicBackdropRuntimeState(
            settings = DynamicBackdropSettingsState(
                globalConfig = BackdropConfiguration(
                    enabled = true,
                    combinationMode = BackdropCombinationMode.ARTISTIC_COLORS_ONLY,
                    animationEnabled = false,
                    musicSyncEnabled = false
                )
            ),
            albumArtPalette = palette,
            displayArtwork = display!!.asImageBitmap(),
            blurredArtwork = blurred?.asImageBitmap(),
            activeArtworkKey = "api30_studio_cover",
            activeTrackTitle = "Crystal Horizon",
            activeTrackArtist = "MAYUR"
        )

        composeRule.setContent {
            ProvideDynamicBackdropState(state = runtime) {
                BackdropAdjustmentStudioContent(
                    runtimeState = runtime,
                    initialScreenId = null,
                    onApplyGlobal = { applied = it },
                    onApplyScreen = { _, _ -> },
                    onResetScreenToGlobal = {},
                    onSaveCustomPreset = { _, _ -> },
                    onDuplicatePreset = {},
                    onRenamePreset = { _, _ -> },
                    onDeletePreset = {},
                    onApplyPresetGlobally = {},
                    onClose = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("studio_artistic_style_crystal_frost").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("studio_performance_preset_${BackdropPerformancePreset.LOW.id}")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("studio_apply_button").performClick()
        composeRule.waitForIdle()

        assertNotNull(applied)
        assertEquals(ArtisticBackdropStyle.CRYSTAL_FROST, applied!!.artisticStyle)
        assertEquals(BackdropPerformancePreset.LOW, applied!!.performancePreset)
        src.recycle()
    }
}
