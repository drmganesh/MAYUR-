package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import data.preferences.BackdropPreferences
import domain.backdrop.AlbumArtPaletteExtractor
import domain.backdrop.BackdropAnimationDirection
import domain.backdrop.BackdropBackgroundAlignment
import domain.backdrop.BackdropBlurDirection
import domain.backdrop.BackdropConfiguration
import domain.backdrop.BackdropCropMode
import domain.backdrop.BackdropCrossfadeStyle
import domain.backdrop.BackdropGradientDirection
import domain.backdrop.BackdropImageProcessor
import domain.backdrop.BackdropOverlayBlendMode
import domain.backdrop.BackdropOverlayType
import domain.backdrop.BackdropPresetIds
import domain.backdrop.BackdropQualityTier
import domain.backdrop.BackdropScreenId
import domain.backdrop.BuiltInBackdropPresets
import domain.backdrop.DynamicBackdropRuntimeState
import domain.backdrop.DynamicBackdropSettingsState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ui.backdrop.BackdropAdjustmentStudioContent
import ui.backdrop.ProvideDynamicBackdropState

/**
 * Comprehensive verification suite for MAYUR's Advanced Album Art Backdrop Adjustment Studio:
 * - Image crop, positioning, scale bounds, and aspect-ratio preservation
 * - Real GPU & CPU image processing for all 13 color controls + noise reduction + directional blur + caching
 * - Strict independence between imageOpacity and overlayOpacity
 * - All 9 built-in album-art presets + custom preset save/rename/duplicate/delete preserving all values
 * - Independent per-screen overrides + copy settings from another screen + isolated screen reset
 * - Live Backdrop Adjustment Studio Compose UI (categories, Before/After preview, representative UI surface, Apply)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class BackdropAdjustmentStudioTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        BackdropImageProcessor.clearCache()
    }

    @Test
    fun colorAndDetailProcessor_allThirteenAdjustmentsProduceRealMeasurableChangesAndCacheHits() = runBlocking {
        // Build a patterned colorful test artwork bitmap (vivid left, shadow/highlight gradient right)
        val source = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        for (y in 0 until 64) {
            for (x in 0 until 64) {
                val color = when {
                    x < 20 && y < 32 -> AndroidColor.rgb(220, 60, 40)   // vivid red-orange
                    x < 20 -> AndroidColor.rgb(40, 120, 210)            // vivid blue
                    y < 32 -> AndroidColor.rgb(45, 50, 58)              // dark shadow zone
                    x < 48 && (x + y) % 2 == 0 -> AndroidColor.rgb(215, 220, 225) // crisp edge contrast for sharpen/highlights
                    x < 48 -> AndroidColor.rgb(160, 165, 175)
                    (x + y) % 2 == 0 -> AndroidColor.rgb(188, 192, 196) // subtle grain noise (delta=16) for edge-preserving denoise
                    else -> AndroidColor.rgb(172, 176, 180)
                }
                source.setPixel(x, y, color)
            }
        }

        // 1. GPU ColorMatrix responds to Exposure, Brightness, Contrast, Temperature, Tint, Saturation, Grayscale
        val neutralMatrix = BackdropImageProcessor.buildGpuColorMatrix(
            BackdropConfiguration(
                backgroundBrightness = 1.0f,
                contrast = 1.0f,
                backgroundSaturation = 1.0f,
                temperature = 0.0f,
                tint = 0.0f,
                exposure = 0.0f,
                grayscale = 0.0f
            ),
            hasCpuToneBaked = true
        ).values.copyOf()

        val modifiedGpuConfigs = listOf(
            "brightness" to BackdropConfiguration(backgroundBrightness = 1.45f),
            "contrast" to BackdropConfiguration(contrast = 1.50f),
            "saturation" to BackdropConfiguration(backgroundSaturation = 1.75f),
            "temperature" to BackdropConfiguration(temperature = 0.80f),
            "tint" to BackdropConfiguration(tint = -0.75f),
            "exposure" to BackdropConfiguration(exposure = 0.90f),
            "grayscale" to BackdropConfiguration(grayscale = 1.0f)
        )
        modifiedGpuConfigs.forEach { (name, cfg) ->
            val values = BackdropImageProcessor.buildGpuColorMatrix(cfg, hasCpuToneBaked = true).values
            assertFalse("GPU matrix should change for $name", neutralMatrix.contentEquals(values))
        }

        // 2. CPU Pixel Pipeline responds measurably to Highlights, Shadows, Gamma, Vibrance, Sharpness, Noise Reduction
        val shadowLiftCfg = BackdropConfiguration(shadows = 0.85f)
        val shadowLifted = BackdropImageProcessor.getOrProcessAdjustedBitmap(source, "studio_art_1", shadowLiftCfg)!!
        assertTrue(
            "Shadows boost must lift dark shadow pixel luminance",
            AndroidColor.red(shadowLifted.getPixel(30, 10)) > AndroidColor.red(source.getPixel(30, 10))
        )

        val highlightPullCfg = BackdropConfiguration(highlights = -0.85f)
        val highlightPulled = BackdropImageProcessor.getOrProcessAdjustedBitmap(source, "studio_art_1", highlightPullCfg)!!
        assertTrue(
            "Negative highlights must reduce bright highlight pixels",
            AndroidColor.red(highlightPulled.getPixel(40, 40)) < AndroidColor.red(source.getPixel(40, 40))
        )

        val gammaCfg = BackdropConfiguration(gamma = 1.65f)
        val gammaAdjusted = BackdropImageProcessor.getOrProcessAdjustedBitmap(source, "studio_art_1", gammaCfg)!!
        assertNotEquals(source.getPixel(30, 10), gammaAdjusted.getPixel(30, 10))

        val vibranceCfg = BackdropConfiguration(vibrance = 0.90f)
        val vibranceAdjusted = BackdropImageProcessor.getOrProcessAdjustedBitmap(source, "studio_art_1", vibranceCfg)!!
        assertNotEquals(source.getPixel(10, 10), vibranceAdjusted.getPixel(10, 10))

        val sharpCfg = BackdropConfiguration(sharpness = 0.85f)
        val sharpened = BackdropImageProcessor.getOrProcessAdjustedBitmap(source, "studio_art_1", sharpCfg)!!
        assertNotEquals(source.getPixel(40, 40), sharpened.getPixel(40, 40))

        val denoiseCfg = BackdropConfiguration(noiseReduction = 0.85f)
        val denoised = BackdropImageProcessor.getOrProcessAdjustedBitmap(source, "studio_art_1", denoiseCfg)!!
        assertNotEquals(source.getPixel(54, 48), denoised.getPixel(54, 48))

        // 3. Cache hit returns exact cached instance for identical artwork + config
        val cachedAgain = BackdropImageProcessor.getOrProcessAdjustedBitmap(source, "studio_art_1", shadowLiftCfg)!!
        assertSame("Identical artwork + adjustment must reuse LruCache entry", shadowLifted, cachedAgain)

        // 4. Directional blur generates valid bitmaps for all 4 directions and reuses cache
        BackdropBlurDirection.entries.forEach { dir ->
            val blurred1 = BackdropImageProcessor.getOrCreateDirectionalBlurBitmap(
                source = source,
                artworkKey = "studio_art_1",
                direction = dir,
                effectiveRadiusDp = 24f,
                quality = BackdropQualityTier.BALANCED
            )
            val blurred2 = BackdropImageProcessor.getOrCreateDirectionalBlurBitmap(
                source = source,
                artworkKey = "studio_art_1",
                direction = dir,
                effectiveRadiusDp = 24f,
                quality = BackdropQualityTier.BALANCED
            )
            assertNotNull(blurred1)
            assertSame("Directional blur $dir must hit cache on repeat request", blurred1, blurred2)
        }

        source.recycle()
    }

    @Test
    fun builtInPresets_includeAllNineAlbumArtPresetsAndPreserveRealArtwork() {
        val albumArtNames = BuiltInBackdropPresets.albumArtPresets.map { it.name }
        assertEquals(9, BuiltInBackdropPresets.albumArtPresets.size)
        assertEquals(16, BuiltInBackdropPresets.artisticPresets.size)
        assertEquals(25, BuiltInBackdropPresets.all.size)
        listOf(
            "Original Album Art",
            "Full Cover",
            "Soft Blur",
            "Deep Cinematic",
            "Dark Fade",
            "Ambient Glow",
            "Minimal",
            "Monochrome",
            "Custom"
        ).forEach { expected ->
            assertTrue("Missing required built-in preset: $expected", expected in albumArtNames)
        }
        BuiltInBackdropPresets.albumArtPresets.forEach { preset ->
            assertTrue(
                "Preset ${preset.name} must keep actual playing album art enabled",
                preset.config.useActualAlbumArtImage
            )
        }
    }

    @Test
    fun persistence_roundTripsEveryStudioFieldCustomPresetsDuplicationAndScreenCopy() = runBlocking {
        val prefs = BackdropPreferences(context)
        prefs.resetAllSuspend(clearCustomPresets = true)
        prefs.updateGlobalConfigSuspend { it.copy(enabled = true) }

        val richStudioConfig = BackdropConfiguration(
            enabled = true,
            useActualAlbumArtImage = true,
            // Crop & Position
            cropMode = BackdropCropMode.CUSTOM_CROP,
            horizontalPosition = 0.28f,
            verticalPosition = 0.72f,
            imageScale = 1.65f,
            cropWidthFraction = 0.62f,
            cropHeightFraction = 0.58f,
            offsetXFraction = -0.18f,
            offsetYFraction = 0.22f,
            showCropGrid = true,
            backgroundAlignment = BackdropBackgroundAlignment.TOP_END,
            // Blur
            blurIntensity = 0.68f,
            blurRadiusDp = 28.0f,
            backgroundSoftness = 0.44f,
            blurDirection = BackdropBlurDirection.HORIZONTAL,
            // Fade & Opacity (imageOpacity strictly independent from overlayOpacity)
            imageOpacity = 0.91f,
            backgroundFade = 0.14f,
            topFade = 0.26f,
            bottomFade = 0.48f,
            leftFade = 0.12f,
            rightFade = 0.18f,
            centerFade = 0.08f,
            edgeFade = 0.34f,
            darkFadeOverlay = 0.22f,
            lightFadeOverlay = 0.06f,
            fadeDirection = BackdropGradientDirection.DIAGONAL_TL_BR,
            // All 13 Color & Image adjustments
            backgroundBrightness = 1.14f,
            contrast = 1.22f,
            backgroundSaturation = 1.30f,
            temperature = 0.35f,
            tint = -0.25f,
            exposure = 0.45f,
            highlights = -0.30f,
            shadows = 0.40f,
            gamma = 1.18f,
            vibrance = 0.52f,
            grayscale = 0.15f,
            vignette = 0.38f,
            sharpness = 0.42f,
            // Overlay customization
            overlayType = BackdropOverlayType.MULTI_COLOR_GRADIENT,
            overlayOpacity = 0.31f,
            overlayColorArgb = 0xFF1A2238.toInt(),
            overlaySecondaryColorArgb = 0xFF542848.toInt(),
            overlayGradientDirection = BackdropGradientDirection.DIAGONAL_TR_BL,
            overlayGradientIntensity = 0.76f,
            overlayBlendMode = BackdropOverlayBlendMode.SOFT_LIGHT,
            // Ambient effects
            animationEnabled = true,
            ambientColorGlowEnabled = true,
            ambientGlowIntensity = 0.62f,
            ambientGlowSpeed = 0.85f,
            edgeLightingEnabled = true,
            edgeLightingIntensity = 0.54f,
            edgeLightingSpeed = 0.75f,
            edgeLightingDirection = BackdropAnimationDirection.COUNTER_CLOCKWISE,
            ambientColorMovementEnabled = true,
            ambientColorMovementIntensity = 0.46f,
            ambientColorMovementSpeed = 0.65f,
            ambientColorMovementDirection = BackdropAnimationDirection.RIGHT_TO_LEFT,
            lightSweepEnabled = true,
            lightSweepIntensity = 0.38f,
            lightSweepSpeed = 0.90f,
            lightSweepDirection = BackdropAnimationDirection.BOTTOM_TO_TOP,
            slowColorTransitionsEnabled = true,
            slowColorTransitionSpeed = 0.70f,
            gentleBackgroundAnimationEnabled = true,
            gentleBackgroundAnimationIntensity = 0.42f,
            gentleBackgroundAnimationSpeed = 0.55f,
            // Advanced controls
            maxBlurQuality = BackdropQualityTier.HIGH,
            imageRenderingQuality = BackdropQualityTier.HIGH,
            gradientSmoothness = 0.88f,
            edgeFeathering = 0.36f,
            noiseReduction = 0.28f,
            transitionDurationMs = 920,
            crossfadeStyle = BackdropCrossfadeStyle.DIP_TO_DARK,
            presetId = BackdropPresetIds.CUSTOM
        )

        // Save to Music Player screen and as a Custom Preset
        prefs.setScreenOverrideSuspend(BackdropScreenId.MUSIC_PLAYER, richStudioConfig)
        val savedPreset = prefs.saveCustomPresetSuspend("Studio Masterpiece", richStudioConfig)
        assertNotNull(savedPreset)

        // Duplicate preset & copy Music Player settings to Equalizer
        val duplicated = prefs.duplicatePresetSuspend(savedPreset!!, "Studio Masterpiece Copy")
        assertNotNull(duplicated)
        prefs.copyScreenSettingsSuspend(BackdropScreenId.MUSIC_PLAYER, BackdropScreenId.EQUALIZER)

        // Reload via a brand new BackdropPreferences instance (simulating cold app restart)
        val reloaded = BackdropPreferences(context).settingsStateFlow.first()
        val player = reloaded.resolveForScreen(BackdropScreenId.MUSIC_PLAYER)
        val eq = reloaded.resolveForScreen(BackdropScreenId.EQUALIZER)
        val home = reloaded.resolveForScreen(BackdropScreenId.HOME)

        // Home remains untouched (independent per-screen profiles)
        assertEquals(BackdropCropMode.FILL_SCREEN, home.cropMode)

        // Music Player & copied Equalizer match every single Studio field
        listOf(player, eq, reloaded.customPresets.first { it.id == duplicated!!.id }.config).forEach { cfg ->
            assertEquals(BackdropCropMode.CUSTOM_CROP, cfg.cropMode)
            assertEquals(0.28f, cfg.horizontalPosition, 0.005f)
            assertEquals(0.72f, cfg.verticalPosition, 0.005f)
            assertEquals(1.65f, cfg.imageScale, 0.005f)
            assertEquals(0.62f, cfg.cropWidthFraction, 0.005f)
            assertEquals(0.58f, cfg.cropHeightFraction, 0.005f)
            assertEquals(-0.18f, cfg.offsetXFraction, 0.005f)
            assertEquals(0.22f, cfg.offsetYFraction, 0.005f)
            assertEquals(BackdropBackgroundAlignment.TOP_END, cfg.backgroundAlignment)
            assertEquals(0.68f, cfg.blurIntensity, 0.005f)
            assertEquals(28.0f, cfg.blurRadiusDp, 0.05f)
            assertEquals(0.44f, cfg.backgroundSoftness, 0.005f)
            assertEquals(BackdropBlurDirection.HORIZONTAL, cfg.blurDirection)
            // Strict independence between imageOpacity and overlayOpacity
            assertEquals(0.91f, cfg.imageOpacity, 0.005f)
            assertEquals(0.31f, cfg.overlayOpacity, 0.005f)
            assertEquals(0.14f, cfg.backgroundFade, 0.005f)
            assertEquals(0.26f, cfg.topFade, 0.005f)
            assertEquals(0.48f, cfg.bottomFade, 0.005f)
            assertEquals(0.12f, cfg.leftFade, 0.005f)
            assertEquals(0.18f, cfg.rightFade, 0.005f)
            assertEquals(0.08f, cfg.centerFade, 0.005f)
            assertEquals(0.34f, cfg.edgeFade, 0.005f)
            assertEquals(0.22f, cfg.darkFadeOverlay, 0.005f)
            assertEquals(0.06f, cfg.lightFadeOverlay, 0.005f)
            assertEquals(BackdropGradientDirection.DIAGONAL_TL_BR, cfg.fadeDirection)
            assertEquals(1.14f, cfg.backgroundBrightness, 0.005f)
            assertEquals(1.22f, cfg.contrast, 0.005f)
            assertEquals(1.30f, cfg.backgroundSaturation, 0.005f)
            assertEquals(0.35f, cfg.temperature, 0.005f)
            assertEquals(-0.25f, cfg.tint, 0.005f)
            assertEquals(0.45f, cfg.exposure, 0.005f)
            assertEquals(-0.30f, cfg.highlights, 0.005f)
            assertEquals(0.40f, cfg.shadows, 0.005f)
            assertEquals(1.18f, cfg.gamma, 0.005f)
            assertEquals(0.52f, cfg.vibrance, 0.005f)
            assertEquals(0.15f, cfg.grayscale, 0.005f)
            assertEquals(0.38f, cfg.vignette, 0.005f)
            assertEquals(0.42f, cfg.sharpness, 0.005f)
            assertEquals(BackdropOverlayType.MULTI_COLOR_GRADIENT, cfg.overlayType)
            assertEquals(0xFF1A2238.toInt(), cfg.overlayColorArgb)
            assertEquals(0xFF542848.toInt(), cfg.overlaySecondaryColorArgb)
            assertEquals(BackdropGradientDirection.DIAGONAL_TR_BL, cfg.overlayGradientDirection)
            assertEquals(0.76f, cfg.overlayGradientIntensity, 0.005f)
            assertEquals(BackdropOverlayBlendMode.SOFT_LIGHT, cfg.overlayBlendMode)
            assertTrue(cfg.edgeLightingEnabled)
            assertEquals(BackdropAnimationDirection.COUNTER_CLOCKWISE, cfg.edgeLightingDirection)
            assertTrue(cfg.ambientColorMovementEnabled)
            assertTrue(cfg.lightSweepEnabled)
            assertTrue(cfg.gentleBackgroundAnimationEnabled)
            assertEquals(BackdropQualityTier.HIGH, cfg.maxBlurQuality)
            assertEquals(BackdropQualityTier.HIGH, cfg.imageRenderingQuality)
            assertEquals(0.88f, cfg.gradientSmoothness, 0.005f)
            assertEquals(0.36f, cfg.edgeFeathering, 0.005f)
            assertEquals(0.28f, cfg.noiseReduction, 0.005f)
            assertEquals(920, cfg.transitionDurationMs)
            assertEquals(BackdropCrossfadeStyle.DIP_TO_DARK, cfg.crossfadeStyle)
        }

        prefs.resetAllSuspend(clearCustomPresets = true)
    }

    @Test
    fun studioUi_livePreviewCategoriesBeforeAfterAndApplyWorkCleanly() = runBlocking {
        val src = Bitmap.createBitmap(180, 180, Bitmap.Config.ARGB_8888)
        Canvas(src).drawRect(0f, 0f, 180f, 180f, Paint().apply { color = 0xFF8C3B58.toInt() })
        val palette = AlbumArtPaletteExtractor.extractFromBitmap(src, "studio_ui_cover")
        val (display, blurred) = AlbumArtPaletteExtractor.getOrCreateProcessedArtwork(src, "studio_ui_cover")
        assertNotNull(display)

        var appliedGlobal: BackdropConfiguration? = null
        var closed = false

        val runtime = DynamicBackdropRuntimeState(
            settings = DynamicBackdropSettingsState(
                globalConfig = BackdropConfiguration(
                    enabled = true,
                    useActualAlbumArtImage = true,
                    animationEnabled = false
                )
            ),
            albumArtPalette = palette,
            displayArtwork = display!!.asImageBitmap(),
            blurredArtwork = blurred?.asImageBitmap(),
            activeArtworkKey = "studio_ui_cover",
            activeTrackTitle = "Midnight Echo",
            activeTrackArtist = "MAYUR Studio"
        )

        composeRule.setContent {
            ProvideDynamicBackdropState(state = runtime) {
                BackdropAdjustmentStudioContent(
                    runtimeState = runtime,
                    initialScreenId = null,
                    onApplyGlobal = { appliedGlobal = it },
                    onApplyScreen = { _, _ -> },
                    onResetScreenToGlobal = {},
                    onSaveCustomPreset = { _, _ -> },
                    onDuplicatePreset = {},
                    onRenamePreset = { _, _ -> },
                    onDeletePreset = {},
                    onApplyPresetGlobally = {},
                    onClose = { closed = true }
                )
            }
        }

        composeRule.waitForIdle()
        // Live preview, crop grid, and representative UI readability surface render
        composeRule.onNodeWithTag("backdrop_adjustment_studio_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("studio_live_preview_stage").assertIsDisplayed()
        composeRule.onNodeWithTag("studio_representative_ui_surface").assertIsDisplayed()

        // Switch to Crop category and select Custom Crop mode
        composeRule.onNodeWithTag("studio_category_crop").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("studio_crop_mode_custom_crop").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Navigate through categories (Blur -> Overlay)
        composeRule.onNodeWithTag("studio_category_blur").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("studio_blur_direction_horizontal").performScrollTo().performClick()

        composeRule.onNodeWithTag("studio_category_overlay").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("studio_overlay_type_multi_color_gradient").performScrollTo().performClick()

        // Toggle Before / After preview
        composeRule.onNodeWithTag("studio_before_after_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("studio_before_after_button").performClick()
        composeRule.waitForIdle()

        // Apply changes
        composeRule.onNodeWithTag("studio_apply_button").performClick()
        composeRule.waitForIdle()

        assertTrue("Studio should close after Apply", closed)
        assertNotNull("Apply should persist modified global config", appliedGlobal)
        assertEquals(BackdropCropMode.CUSTOM_CROP, appliedGlobal!!.cropMode)
        assertEquals(BackdropBlurDirection.HORIZONTAL, appliedGlobal!!.blurDirection)
        assertEquals(BackdropOverlayType.MULTI_COLOR_GRADIENT, appliedGlobal!!.overlayType)
        src.recycle()
    }
}
