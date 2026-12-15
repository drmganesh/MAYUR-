package ui.backdrop

import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import domain.backdrop.BackdropAnimationDirection
import domain.backdrop.BackdropArtworkStyle
import domain.backdrop.BackdropBackgroundAlignment
import domain.backdrop.BackdropBlurDirection
import domain.backdrop.BackdropConfiguration
import domain.backdrop.BackdropCropMode
import domain.backdrop.BackdropCrossfadeStyle
import domain.backdrop.BackdropGradientDirection
import domain.backdrop.BackdropImageProcessor
import domain.backdrop.BackdropOverlayBlendMode
import domain.backdrop.BackdropOverlayType
import domain.backdrop.BackdropQualityTier
import domain.backdrop.BackdropScreenId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

@Immutable
private data class ArtworkCrossfadeFrame(
    val artworkKey: String,
    val displayArtwork: ImageBitmap?,
    val blurredArtwork: ImageBitmap?
)

/**
 * Renders the currently playing track's actual album art image behind MAYUR's UI using
 * the full Backdrop Adjustment Studio pipeline.
 *
 * Shared directly by BOTH live app screens and the Studio preview canvas so preview and
 * applied results are 100% identical.
 *
 * Capabilities:
 * - Aspect-ratio-preserving Crop Modes (Fill Screen, Fit Image, Center Crop, Aspect Fill, Custom Crop)
 *   plus manual zoom, horizontal/vertical position, X/Y offsets, crop width/height, and alignment.
 * - GPU blur (API 31+, supporting Uniform / Horizontal / Vertical / Edge Soft) and cached
 *   off-main-thread separable directional blur (API 26–30 & Radial Soft / Background Softness).
 * - All 13 Color & Image Adjustments: Brightness, Contrast, Saturation, Temperature, Tint,
 *   Exposure, Highlights, Shadows, Gamma, Vibrance, Grayscale, Vignette, Sharpness.
 * - Strictly independent Image Opacity, 10 Fade controls, and Overlay Customization (8 types,
 *   5 blend modes, gradient direction & intensity).
 * - Optional subtle Ambient Effects (Color Glow, Edge Lighting, Ambient Color Movement,
 *   Light Sweep, Slow Color Transitions, Gentle Background Animation).
 * - Advanced Quality, Gradient Smoothness, Edge Feathering, Noise Reduction, and Crossfade controls.
 */
@Composable
internal fun ActualAlbumArtBackdropLayer(
    screenId: BackdropScreenId,
    displayArtwork: ImageBitmap?,
    blurredArtwork: ImageBitmap?,
    artworkKey: String,
    config: BackdropConfiguration,
    dominant: Color,
    secondary: Color,
    complementary: Color,
    highlight: Color,
    deepBase: Color,
    isDarkTheme: Boolean,
    phase: Float,
    shouldAnimateAmbient: Boolean,
    animateCrossfade: Boolean,
    modifier: Modifier = Modifier
) {
    val safe = remember(config) { config.sanitized() }
    val style = safe.artworkStyle

    val baseFill = remember(deepBase, isDarkTheme) {
        if (isDarkTheme) blendBackdropColors(Color(0xFF07080C), deepBase, 0.44f)
        else blendBackdropColors(Color(0xFFF5F6FA), deepBase, 0.12f)
    }

    // Effective blur calculation honoring Blur Intensity, Blur Radius, Blur Direction, and Max Blur Quality
    val effectiveBlurDp = remember(style, safe.blurIntensity, safe.blurRadiusDp, safe.maxBlurQuality) {
        computeEffectiveBlurDp(style, safe.blurIntensity, safe.blurRadiusDp, safe.maxBlurQuality)
    }
    val preBlurBlendRatio = remember(style, safe.blurIntensity, safe.blurRadiusDp, safe.backgroundSoftness) {
        computeLegacyPreBlurRatio(style, safe.blurIntensity, safe.blurRadiusDp, safe.backgroundSoftness)
    }

    // Off-main-thread cached tone/sharpness/noise-reduction bitmap when needed
    var processedDisplayBitmap by remember(artworkKey) { mutableStateOf<ImageBitmap?>(null) }
    var processedToneKey by remember(artworkKey) { mutableStateOf<String?>(null) }

    val targetToneKey = remember(artworkKey, safe) {
        if (safe.requiresCpuPixelProcessing) {
            BackdropImageProcessor.buildToneAdjustmentCacheKey(artworkKey, safe)
        } else null
    }

    LaunchedEffect(artworkKey, displayArtwork, targetToneKey) {
        if (targetToneKey == null || displayArtwork == null) {
            processedDisplayBitmap = null
            processedToneKey = null
            return@LaunchedEffect
        }
        // Check instant memory cache first
        BackdropImageProcessor.getCachedAdjustedBitmap(targetToneKey)?.let { cached ->
            processedDisplayBitmap = cached.asImageBitmap()
            processedToneKey = targetToneKey
            return@LaunchedEffect
        }
        val sourceAndroid = runCatching { displayArtwork.asAndroidBitmap() }.getOrNull() ?: return@LaunchedEffect
        val computed = BackdropImageProcessor.getOrProcessAdjustedBitmap(sourceAndroid, artworkKey, safe)
        if (computed != null && !computed.isRecycled) {
            processedDisplayBitmap = computed.asImageBitmap()
            processedToneKey = targetToneKey
        }
    }

    // Off-main-thread cached directional/quality blur bitmap (used on API 26-30 and for Softness/Radial Soft)
    var directionalBlurBitmap by remember(artworkKey) { mutableStateOf<ImageBitmap?>(null) }
    val needsCustomCpuBlur = remember(effectiveBlurDp, safe.blurDirection, safe.backgroundSoftness, safe.maxBlurQuality) {
        val radiusVal = effectiveBlurDp.value
        val legacyNeedsBlur = Build.VERSION.SDK_INT < Build.VERSION_CODES.S && (radiusVal > 0.6f || safe.backgroundSoftness > 0.04f)
        val directionalNeedsSoft = safe.blurDirection == BackdropBlurDirection.RADIAL_SOFT && radiusVal > 0.6f
        val softnessNeedsLayer = safe.backgroundSoftness > 0.04f
        legacyNeedsBlur || directionalNeedsSoft || softnessNeedsLayer
    }
    val targetBlurCacheKey = remember(artworkKey, needsCustomCpuBlur, safe.blurDirection, effectiveBlurDp, safe.maxBlurQuality) {
        if (needsCustomCpuBlur) {
            val reqRadius = max(effectiveBlurDp.value, if (safe.backgroundSoftness > 0.04f) 14f else 0f)
            BackdropImageProcessor.buildDirectionalBlurCacheKey(
                artworkKey = artworkKey,
                direction = safe.blurDirection,
                effectiveRadiusDp = reqRadius,
                quality = safe.maxBlurQuality
            )
        } else null
    }

    LaunchedEffect(artworkKey, displayArtwork, targetBlurCacheKey) {
        if (targetBlurCacheKey == null || displayArtwork == null) {
            directionalBlurBitmap = null
            return@LaunchedEffect
        }
        BackdropImageProcessor.getCachedDirectionalBlurBitmap(targetBlurCacheKey)?.let { cached ->
            directionalBlurBitmap = cached.asImageBitmap()
            return@LaunchedEffect
        }
        val sourceAndroid = runCatching { displayArtwork.asAndroidBitmap() }.getOrNull() ?: return@LaunchedEffect
        val reqRadius = max(effectiveBlurDp.value, if (safe.backgroundSoftness > 0.04f) 14f else 0f)
        val computed = BackdropImageProcessor.getOrCreateDirectionalBlurBitmap(
            source = sourceAndroid,
            artworkKey = artworkKey,
            direction = safe.blurDirection,
            effectiveRadiusDp = reqRadius,
            quality = safe.maxBlurQuality
        )
        if (computed != null && !computed.isRecycled) {
            directionalBlurBitmap = computed.asImageBitmap()
        }
    }

    val hasCpuToneBaked = targetToneKey != null && processedToneKey == targetToneKey && processedDisplayBitmap != null
    val styleBrightnessMult = remember(style) {
        when (style) {
            BackdropArtworkStyle.DARK_CINEMATIC -> 0.90f
            BackdropArtworkStyle.MINIMAL_ARTWORK -> 0.94f
            else -> 1.0f
        }
    }
    val styleSaturationMult = remember(style) {
        when (style) {
            BackdropArtworkStyle.MINIMAL_ARTWORK -> 0.80f
            BackdropArtworkStyle.FROSTED_ARTWORK -> 0.95f
            else -> 1.0f
        }
    }

    val colorFilter = remember(safe, styleBrightnessMult, styleSaturationMult, hasCpuToneBaked) {
        BackdropImageProcessor.buildGpuColorFilter(
            config = safe,
            styleBrightnessMultiplier = styleBrightnessMult,
            styleSaturationMultiplier = styleSaturationMult,
            hasCpuToneBaked = hasCpuToneBaked
        )
    }

    val filterQuality = remember(safe.imageRenderingQuality) {
        when (safe.imageRenderingQuality) {
            BackdropQualityTier.PERFORMANCE -> FilterQuality.Low
            BackdropQualityTier.BALANCED -> FilterQuality.Medium
            BackdropQualityTier.HIGH -> FilterQuality.High
        }
    }

    // Strictly independent Image Opacity (modulated cleanly by Background Fade, never mixed with Overlay Opacity)
    val effectiveImageAlpha = remember(safe.imageOpacity, safe.backgroundFade) {
        (safe.imageOpacity * (1f - safe.backgroundFade * 0.88f)).coerceIn(0f, 1f)
    }

    val effectiveSharpBitmap = processedDisplayBitmap ?: displayArtwork
    val effectiveSoftBitmap = directionalBlurBitmap ?: blurredArtwork ?: effectiveSharpBitmap

    val frame = remember(artworkKey, effectiveSharpBitmap, effectiveSoftBitmap) {
        ArtworkCrossfadeFrame(
            artworkKey = artworkKey,
            displayArtwork = effectiveSharpBitmap,
            blurredArtwork = effectiveSoftBitmap
        )
    }

    val crossfadeDurationMs = remember(animateCrossfade, safe.transitionDurationMs, safe.crossfadeStyle) {
        when {
            !animateCrossfade -> 0
            safe.crossfadeStyle == BackdropCrossfadeStyle.INSTANT -> 0
            safe.crossfadeStyle == BackdropCrossfadeStyle.DIP_TO_DARK -> (safe.transitionDurationMs * 1.15f).toInt().coerceIn(0, 2200)
            else -> safe.transitionDurationMs.coerceIn(0, 2000)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .background(baseFill)
            .testTag("dynamic_backdrop_artwork_${screenId.id}_${style.id}")
    ) {
        // Subtle extracted-palette bed underneath so FIT_IMAGE, low image opacity, custom crop frames, and fades never show blank edges
        Canvas(modifier = Modifier.fillMaxSize()) {
            val bedAlpha = if (isDarkTheme) 0.42f else 0.22f
            drawRect(
                brush = buildSmoothLinearBrush(
                    colors = listOf(
                        dominant.copy(alpha = bedAlpha),
                        secondary.copy(alpha = bedAlpha * 0.78f),
                        baseFill
                    ),
                    direction = BackdropGradientDirection.TOP_TO_BOTTOM,
                    width = size.width,
                    height = size.height,
                    smoothness = safe.gradientSmoothness
                )
            )
        }

        // Crossfade smoothly between previous and new playing album art
        Crossfade(
            targetState = frame,
            animationSpec = tween(
                durationMillis = crossfadeDurationMs,
                easing = FastOutSlowInEasing
            ),
            label = "actual_album_art_backdrop_crossfade"
        ) { target ->
            val sharp = target.displayArtwork ?: target.blurredArtwork
            val soft = target.blurredArtwork ?: target.displayArtwork
            if (sharp != null && effectiveImageAlpha > 0.005f) {
                val rad = (phase * 2.0 * PI).toFloat()

                // Gentle Background Animation (optional)
                val gentleAnimActive = shouldAnimateAmbient &&
                    (safe.gentleBackgroundAnimationEnabled || style == BackdropArtworkStyle.AMBIENT_COVER)
                val gentleAmp = if (safe.gentleBackgroundAnimationEnabled) {
                    safe.gentleBackgroundAnimationIntensity.coerceIn(0f, 1f)
                } else if (style == BackdropArtworkStyle.AMBIENT_COVER) {
                    0.35f
                } else 0f

                val gentleSpeedMult = safe.gentleBackgroundAnimationSpeed.coerceIn(0.15f, 1.50f)
                val gentleRad = rad * gentleSpeedMult

                // Base scale preserves aspect ratio and avoids blur-edge bleed
                val blurBleedComp = if (effectiveBlurDp > 1.dp && safe.cropMode != BackdropCropMode.FIT_IMAGE) 1.06f else 1.0f
                val modeScaleBase = when (safe.cropMode) {
                    BackdropCropMode.ASPECT_FILL -> 1.12f
                    BackdropCropMode.FIT_IMAGE -> 1.0f
                    else -> blurBleedComp
                }
                val gentleZoomBoost = if (gentleAnimActive && gentleAmp > 0.01f) {
                    (0.03f + 0.045f * sin(gentleRad)) * gentleAmp
                } else 0f

                // Crop width/height in CUSTOM_CROP scales uniformly (max of inverse fractions) so aspect ratio NEVER distorts!
                val customCropZoom = if (safe.cropMode == BackdropCropMode.CUSTOM_CROP) {
                    max(
                        1f / safe.cropWidthFraction.coerceIn(0.25f, 1f),
                        1f / safe.cropHeightFraction.coerceIn(0.25f, 1f)
                    ).coerceAtMost(4.0f)
                } else 1.0f

                val finalScale = (safe.imageScale * modeScaleBase * customCropZoom + gentleZoomBoost)
                    .coerceIn(0.45f, 4.50f)

                val gentleShiftX = if (gentleAnimActive && gentleAmp > 0.01f) {
                    0.025f * gentleAmp * cos(gentleRad)
                } else 0f
                val gentleShiftY = if (gentleAnimActive && gentleAmp > 0.01f) {
                    0.020f * gentleAmp * sin(gentleRad * 0.85f)
                } else 0f

                // Combine alignment, horizontal/vertical position bias, and explicit X/Y offset
                val (alignBiasX, alignBiasY) = alignmentToBias(safe.backgroundAlignment)
                val posBiasX = ((safe.horizontalPosition - 0.5f) * 2f + alignBiasX).coerceIn(-1f, 1f)
                val posBiasY = ((safe.verticalPosition - 0.5f) * 2f + alignBiasY).coerceIn(-1f, 1f)
                val imageAlignment: Alignment = BiasAlignment(posBiasX, posBiasY)

                val contentScale = when (safe.cropMode) {
                    BackdropCropMode.FIT_IMAGE -> ContentScale.Fit
                    BackdropCropMode.FILL_SCREEN,
                    BackdropCropMode.CENTER_CROP,
                    BackdropCropMode.ASPECT_FILL,
                    BackdropCropMode.CUSTOM_CROP -> ContentScale.Crop
                }

                val transformModifier = Modifier.graphicsLayer {
                    scaleX = finalScale
                    scaleY = finalScale
                    translationX = size.width * (safe.offsetXFraction + gentleShiftX)
                    translationY = size.height * (safe.offsetYFraction + gentleShiftY)
                }

                // For FIT_IMAGE, render a softly blurred ambient bed behind the fitted cover so letterboxing blends cleanly
                if (safe.cropMode == BackdropCropMode.FIT_IMAGE && soft != null) {
                    val bedBlurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Modifier.blur(26.dp)
                    } else Modifier
                    Image(
                        bitmap = soft,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.Center,
                        alpha = (effectiveImageAlpha * 0.50f).coerceIn(0f, 0.55f),
                        colorFilter = colorFilter,
                        filterQuality = FilterQuality.Low,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = 1.12f
                                scaleY = 1.12f
                            }
                            .then(bedBlurMod)
                    )
                }

                // Primary artwork image layer (with GPU blur on API 31+ or cached pre-blur blending on API 26-30)
                RenderBlurredOrSharpArtwork(
                    sharp = sharp,
                    soft = soft,
                    contentScale = contentScale,
                    alignment = imageAlignment,
                    alpha = effectiveImageAlpha,
                    colorFilter = colorFilter,
                    filterQuality = filterQuality,
                    effectiveBlurDp = effectiveBlurDp,
                    blurDirection = safe.blurDirection,
                    backgroundSoftness = safe.backgroundSoftness,
                    preBlurBlendRatio = preBlurBlendRatio,
                    transformModifier = transformModifier
                )
            }
        }

        // Unified GPU Canvas layer: Vignette, 10 Fade controls, Edge Feathering, Overlay Customization, and Ambient Effects
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas
            val maxDim = max(w, h)
            val rad = (phase * 2.0 * PI).toFloat()

            // 1. Style-specific subtle atmospheric treatment (e.g. Frosted sheen)
            if (style == BackdropArtworkStyle.FROSTED_ARTWORK) {
                val frostBase = if (isDarkTheme) Color(0xFF141720) else Color(0xFFF6F8FC)
                val frostAlpha = if (isDarkTheme) 0.24f else 0.34f
                drawRect(color = frostBase.copy(alpha = frostAlpha))
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (isDarkTheme) 0.08f else 0.20f),
                            Color.Transparent,
                            highlight.copy(alpha = if (isDarkTheme) 0.06f else 0.12f),
                            Color.Transparent
                        ),
                        start = Offset.Zero,
                        end = Offset(w, h)
                    )
                )
            }

            // 2. Vignette (from Color & Image Adjustments)
            if (safe.vignette > 0.01f) {
                val vigAlpha = (safe.vignette * 0.86f).coerceIn(0f, 0.90f)
                drawRect(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Transparent,
                            (0.55f - safe.vignette * 0.20f).coerceIn(0.28f, 0.62f) to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = vigAlpha)
                        ),
                        center = Offset(w * 0.5f, h * 0.5f),
                        radius = maxDim * 0.74f
                    )
                )
            }

            // 3. Independent Fade & Transparency Controls (Top, Bottom, Left, Right, Center, Edge, Dark Fade, Light Fade, Edge Feathering)
            drawFadeLayers(
                config = safe,
                baseFill = baseFill,
                w = w,
                h = h,
                maxDim = maxDim
            )

            // 4. Overlay Customization (strictly independent from imageOpacity & brightness)
            drawCustomOverlayLayer(
                config = safe,
                dominant = dominant,
                secondary = secondary,
                complementary = complementary,
                highlight = highlight,
                isDarkTheme = isDarkTheme,
                w = w,
                h = h,
                maxDim = maxDim
            )

            // 5. Optional Subtle Ambient Effects (Glow, Edge Lighting, Color Movement, Light Sweep)
            drawAmbientEffectsLayer(
                config = safe,
                dominant = dominant,
                secondary = secondary,
                complementary = complementary,
                highlight = highlight,
                w = w,
                h = h,
                maxDim = maxDim,
                phase = phase,
                rad = rad
            )
        }
    }
}

@Composable
private fun RenderBlurredOrSharpArtwork(
    sharp: ImageBitmap,
    soft: ImageBitmap?,
    contentScale: ContentScale,
    alignment: Alignment,
    alpha: Float,
    colorFilter: ColorFilter,
    filterQuality: FilterQuality,
    effectiveBlurDp: Dp,
    blurDirection: BackdropBlurDirection,
    backgroundSoftness: Float,
    preBlurBlendRatio: Float,
    transformModifier: Modifier
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val (rx, ry) = when (blurDirection) {
            BackdropBlurDirection.UNIFORM -> effectiveBlurDp to effectiveBlurDp
            BackdropBlurDirection.HORIZONTAL -> effectiveBlurDp to 0.dp
            BackdropBlurDirection.VERTICAL -> 0.dp to effectiveBlurDp
            BackdropBlurDirection.RADIAL_SOFT -> (effectiveBlurDp * 0.35f) to (effectiveBlurDp * 0.35f)
        }
        val blurModifier = if (rx > 0.5.dp || ry > 0.5.dp) {
            Modifier.blur(radiusX = rx, radiusY = ry)
        } else {
            Modifier
        }

        // Base image (sharp or GPU-blurred)
        Image(
            bitmap = sharp,
            contentDescription = null,
            contentScale = contentScale,
            alignment = alignment,
            alpha = alpha,
            colorFilter = colorFilter,
            filterQuality = filterQuality,
            modifier = Modifier
                .fillMaxSize()
                .then(transformModifier)
                .then(blurModifier)
        )

        // Optional Background Softness / Edge-Soft diffusion veil blended cleanly using cached soft artwork
        val softnessBlend = when {
            blurDirection == BackdropBlurDirection.RADIAL_SOFT && effectiveBlurDp > 1.dp ->
                max(backgroundSoftness * 0.65f, 0.38f)
            backgroundSoftness > 0.03f -> backgroundSoftness * 0.62f
            else -> 0f
        }
        if (soft != null && softnessBlend > 0.02f) {
            Image(
                bitmap = soft,
                contentDescription = null,
                contentScale = contentScale,
                alignment = alignment,
                alpha = (alpha * softnessBlend).coerceIn(0f, 0.85f),
                colorFilter = colorFilter,
                filterQuality = FilterQuality.Medium,
                modifier = Modifier
                    .fillMaxSize()
                    .then(transformModifier)
            )
        }
    } else {
        // Android 8.0–11 (API 26–30): zero per-frame CPU blur — smoothly cross-blend sharp + cached directional blur
        val sharpWeight = (1f - preBlurBlendRatio).coerceIn(0f, 1f)
        if (sharpWeight > 0.03f) {
            Image(
                bitmap = sharp,
                contentDescription = null,
                contentScale = contentScale,
                alignment = alignment,
                alpha = (alpha * sharpWeight).coerceIn(0f, 1f),
                colorFilter = colorFilter,
                filterQuality = filterQuality,
                modifier = Modifier
                    .fillMaxSize()
                    .then(transformModifier)
            )
        }
        if (soft != null && preBlurBlendRatio > 0.03f) {
            Image(
                bitmap = soft,
                contentDescription = null,
                contentScale = contentScale,
                alignment = alignment,
                alpha = (alpha * preBlurBlendRatio).coerceIn(0f, 1f),
                colorFilter = colorFilter,
                filterQuality = FilterQuality.Medium,
                modifier = Modifier
                    .fillMaxSize()
                    .then(transformModifier)
            )
        }
    }
}

private fun DrawScope.drawFadeLayers(
    config: BackdropConfiguration,
    baseFill: Color,
    w: Float,
    h: Float,
    maxDim: Float
) {
    val smoothness = config.gradientSmoothness

    // Top fade
    if (config.topFade > 0.01f) {
        val reach = (0.22f + config.topFade * 0.56f).coerceIn(0.15f, 0.85f)
        val alpha = (config.topFade * 0.96f).coerceIn(0f, 0.98f)
        drawRect(
            brush = buildSmoothVerticalEdgeFade(
                edgeColor = baseFill.copy(alpha = alpha),
                startY = 0f,
                endY = h * reach,
                smoothness = smoothness
            )
        )
    }

    // Bottom fade
    if (config.bottomFade > 0.01f) {
        val reach = (0.22f + config.bottomFade * 0.56f).coerceIn(0.15f, 0.85f)
        val alpha = (config.bottomFade * 0.96f).coerceIn(0f, 0.98f)
        drawRect(
            brush = buildSmoothVerticalEdgeFade(
                edgeColor = baseFill.copy(alpha = alpha),
                startY = h,
                endY = h * (1f - reach),
                smoothness = smoothness
            )
        )
    }

    // Left fade
    if (config.leftFade > 0.01f) {
        val reach = (0.20f + config.leftFade * 0.55f).coerceIn(0.15f, 0.85f)
        val alpha = (config.leftFade * 0.94f).coerceIn(0f, 0.96f)
        drawRect(
            brush = buildSmoothHorizontalEdgeFade(
                edgeColor = baseFill.copy(alpha = alpha),
                startX = 0f,
                endX = w * reach,
                smoothness = smoothness
            )
        )
    }

    // Right fade
    if (config.rightFade > 0.01f) {
        val reach = (0.20f + config.rightFade * 0.55f).coerceIn(0.15f, 0.85f)
        val alpha = (config.rightFade * 0.94f).coerceIn(0f, 0.96f)
        drawRect(
            brush = buildSmoothHorizontalEdgeFade(
                edgeColor = baseFill.copy(alpha = alpha),
                startX = w,
                endX = w * (1f - reach),
                smoothness = smoothness
            )
        )
    }

    // Center fade (softens center area behind foreground text/cards)
    if (config.centerFade > 0.01f) {
        val alpha = (config.centerFade * 0.84f).coerceIn(0f, 0.88f)
        drawRect(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to baseFill.copy(alpha = alpha),
                    0.48f to baseFill.copy(alpha = alpha * 0.45f),
                    1.0f to Color.Transparent
                ),
                center = Offset(w * 0.5f, h * 0.5f),
                radius = maxDim * (0.44f + config.centerFade * 0.24f)
            )
        )
    }

    // Edge fade & Edge Feathering (perimeter softness)
    val combinedEdgeFade = max(config.edgeFade, config.edgeFeathering)
    if (combinedEdgeFade > 0.01f) {
        val alpha = (combinedEdgeFade * 0.94f).coerceIn(0f, 0.96f)
        val innerStop = (0.64f - combinedEdgeFade * 0.34f).coerceIn(0.22f, 0.72f)
        drawRect(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to Color.Transparent,
                    innerStop to Color.Transparent,
                    ((innerStop + 1f) * 0.5f) to baseFill.copy(alpha = alpha * (0.42f + smoothness * 0.14f)),
                    1.0f to baseFill.copy(alpha = alpha)
                ),
                center = Offset(w * 0.5f, h * 0.5f),
                radius = maxDim * 0.72f
            )
        )
    }

    // Dark fade overlay (directional dark transition)
    if (config.darkFadeOverlay > 0.01f) {
        val a = (config.darkFadeOverlay * 0.90f).coerceIn(0f, 0.92f)
        drawRect(
            brush = buildSmoothLinearBrush(
                colors = listOf(
                    Color(0xFF050609).copy(alpha = a),
                    Color(0xFF050609).copy(alpha = a * 0.35f),
                    Color.Transparent
                ),
                direction = config.fadeDirection,
                width = w,
                height = h,
                smoothness = smoothness
            )
        )
    }

    // Light fade overlay (directional light/airy transition)
    if (config.lightFadeOverlay > 0.01f) {
        val a = (config.lightFadeOverlay * 0.84f).coerceIn(0f, 0.88f)
        drawRect(
            brush = buildSmoothLinearBrush(
                colors = listOf(
                    Color(0xFFF6F7FB).copy(alpha = a),
                    Color(0xFFF6F7FB).copy(alpha = a * 0.35f),
                    Color.Transparent
                ),
                direction = config.fadeDirection,
                width = w,
                height = h,
                smoothness = smoothness
            )
        )
    }
}

private fun DrawScope.drawCustomOverlayLayer(
    config: BackdropConfiguration,
    dominant: Color,
    secondary: Color,
    complementary: Color,
    highlight: Color,
    isDarkTheme: Boolean,
    w: Float,
    h: Float,
    maxDim: Float
) {
    val overlayOpacity = config.overlayOpacity.coerceIn(0f, 0.95f)
    val gradIntensity = config.overlayGradientIntensity.coerceIn(0f, 1f)
    val blendMode = toComposeBlendMode(config.overlayBlendMode)
    val primaryOverlay = Color(config.overlayColorArgb)
    val secondaryOverlay = Color(config.overlaySecondaryColorArgb)
    val smoothness = config.gradientSmoothness

    if (config.overlayType != BackdropOverlayType.NONE && overlayOpacity > 0.005f) {
        when (config.overlayType) {
            BackdropOverlayType.NONE -> Unit

            BackdropOverlayType.BLACK -> {
                drawRect(
                    color = Color(0xFF050609).copy(alpha = overlayOpacity),
                    blendMode = blendMode
                )
            }

            BackdropOverlayType.WHITE -> {
                drawRect(
                    color = Color(0xFFF7F8FC).copy(alpha = overlayOpacity),
                    blendMode = blendMode
                )
            }

            BackdropOverlayType.CUSTOM_SOLID -> {
                drawRect(
                    color = primaryOverlay.copy(alpha = overlayOpacity),
                    blendMode = blendMode
                )
            }

            BackdropOverlayType.ALBUM_ART_COLOR -> {
                val artTint = if (isDarkTheme) dominant else blendBackdropColors(dominant, Color(0xFFF6F7FB), 0.30f)
                drawRect(
                    color = artTint.copy(alpha = overlayOpacity),
                    blendMode = blendMode
                )
            }

            BackdropOverlayType.GRADIENT -> {
                val c1 = if (config.useAlbumArtColors) dominant else primaryOverlay
                val c2 = if (config.useAlbumArtColors) secondary else secondaryOverlay
                val topAlpha = (overlayOpacity * (0.45f + gradIntensity * 0.55f)).coerceIn(0f, 0.95f)
                val midAlpha = (overlayOpacity * 0.42f * gradIntensity).coerceIn(0f, 0.85f)
                val endAlpha = (overlayOpacity * (0.65f + gradIntensity * 0.35f)).coerceIn(0f, 0.95f)
                drawRect(
                    brush = buildSmoothLinearBrush(
                        colors = listOf(
                            c1.copy(alpha = topAlpha),
                            c2.copy(alpha = midAlpha),
                            c2.copy(alpha = endAlpha)
                        ),
                        direction = config.overlayGradientDirection,
                        width = w,
                        height = h,
                        smoothness = smoothness
                    ),
                    blendMode = blendMode
                )
            }

            BackdropOverlayType.MULTI_COLOR_GRADIENT -> {
                val c1 = if (config.useAlbumArtColors) dominant else primaryOverlay
                val c2 = if (config.useAlbumArtColors) complementary else secondaryOverlay
                val c3 = if (config.useAlbumArtColors) secondary else blendBackdropColors(primaryOverlay, secondaryOverlay, 0.5f)
                val strength = (overlayOpacity * (0.40f + gradIntensity * 0.60f)).coerceIn(0f, 0.92f)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(c1.copy(alpha = strength), Color.Transparent),
                        center = Offset(w * 0.20f, h * 0.18f),
                        radius = maxDim * 0.78f
                    ),
                    blendMode = blendMode
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(c2.copy(alpha = strength * 0.85f), Color.Transparent),
                        center = Offset(w * 0.84f, h * 0.32f),
                        radius = maxDim * 0.72f
                    ),
                    blendMode = blendMode
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(c3.copy(alpha = strength * 0.90f), Color.Transparent),
                        center = Offset(w * 0.45f, h * 0.86f),
                        radius = maxDim * 0.76f
                    ),
                    blendMode = blendMode
                )
            }

            BackdropOverlayType.DARK_CINEMATIC -> {
                val topAlpha = (overlayOpacity * 0.62f).coerceIn(0f, 0.90f)
                val midAlpha = (overlayOpacity * 0.78f).coerceIn(0f, 0.92f)
                val bottomAlpha = (overlayOpacity * 1.08f).coerceIn(0f, 0.96f)
                drawRect(
                    brush = buildSmoothLinearBrush(
                        colors = listOf(
                            Color(0xFF06070B).copy(alpha = topAlpha),
                            Color(0xFF06070B).copy(alpha = midAlpha),
                            Color(0xFF040508).copy(alpha = bottomAlpha)
                        ),
                        direction = config.overlayGradientDirection,
                        width = w,
                        height = h,
                        smoothness = smoothness
                    ),
                    blendMode = blendMode
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Black.copy(alpha = (overlayOpacity * 0.64f * gradIntensity).coerceIn(0f, 0.80f))
                        ),
                        center = Offset(w * 0.5f, h * 0.38f),
                        radius = maxDim * 0.78f
                    ),
                    blendMode = blendMode
                )
            }
        }
    }

    // Optional legacy colorOverlayIntensity tint when explicitly non-zero and overlay is not already album-art color
    if (config.colorOverlayIntensity > 0.02f &&
        config.overlayType != BackdropOverlayType.ALBUM_ART_COLOR &&
        config.overlayType != BackdropOverlayType.MULTI_COLOR_GRADIENT &&
        config.overlayType != BackdropOverlayType.NONE
    ) {
        val colorAlpha = (config.colorOverlayIntensity * 0.42f).coerceIn(0f, 0.46f)
        val topTint = if (isDarkTheme) dominant else blendBackdropColors(dominant, Color(0xFFF6F7FB), 0.35f)
        val bottomTint = if (isDarkTheme) secondary else blendBackdropColors(secondary, Color(0xFFF4F6FB), 0.45f)
        drawRect(
            brush = buildSmoothLinearBrush(
                colors = listOf(
                    topTint.copy(alpha = colorAlpha),
                    complementary.copy(alpha = colorAlpha * 0.45f),
                    bottomTint.copy(alpha = colorAlpha * 0.85f)
                ),
                direction = config.gradientDirection,
                width = w,
                height = h,
                smoothness = smoothness
            )
        )
    }
}

private fun DrawScope.drawAmbientEffectsLayer(
    config: BackdropConfiguration,
    dominant: Color,
    secondary: Color,
    complementary: Color,
    highlight: Color,
    w: Float,
    h: Float,
    maxDim: Float,
    phase: Float,
    rad: Float
) {
    // 1. Soft Album-Art Color Glow
    if (config.ambientColorGlowEnabled && config.ambientGlowIntensity > 0.01f) {
        val glow = config.ambientGlowIntensity.coerceIn(0f, 1f)
        val gRad = rad * config.ambientGlowSpeed.coerceIn(0.15f, 1.50f)
        val orbAlpha = (0.14f + glow * 0.42f).coerceIn(0.08f, 0.60f)
        val c1 = Offset(w * (0.26f + 0.16f * cos(gRad)), h * (0.20f + 0.10f * sin(gRad)))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    highlight.copy(alpha = orbAlpha * 0.72f),
                    dominant.copy(alpha = orbAlpha * 0.26f),
                    Color.Transparent
                ),
                center = c1,
                radius = maxDim * 0.60f
            ),
            radius = maxDim * 0.60f,
            center = c1
        )
        val c2 = Offset(w * (0.78f - 0.14f * sin(gRad)), h * (0.74f + 0.10f * cos(gRad * 0.9f)))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    complementary.copy(alpha = orbAlpha * 0.60f),
                    secondary.copy(alpha = orbAlpha * 0.22f),
                    Color.Transparent
                ),
                center = c2,
                radius = maxDim * 0.56f
            ),
            radius = maxDim * 0.56f,
            center = c2
        )
    }

    // 2. Ambient Color Movement
    if (config.ambientColorMovementEnabled && config.ambientColorMovementIntensity > 0.01f) {
        val mInt = config.ambientColorMovementIntensity.coerceIn(0f, 1f)
        val dirSign = when (config.ambientColorMovementDirection) {
            BackdropAnimationDirection.RIGHT_TO_LEFT,
            BackdropAnimationDirection.BOTTOM_TO_TOP,
            BackdropAnimationDirection.COUNTER_CLOCKWISE -> -1f
            else -> 1f
        }
        val mRad = rad * config.ambientColorMovementSpeed.coerceIn(0.15f, 1.50f) * dirSign
        val isVertical = config.ambientColorMovementDirection == BackdropAnimationDirection.TOP_TO_BOTTOM ||
            config.ambientColorMovementDirection == BackdropAnimationDirection.BOTTOM_TO_TOP
        val cx = if (isVertical) w * (0.5f + 0.18f * sin(mRad)) else w * (0.5f + 0.34f * cos(mRad))
        val cy = if (isVertical) h * (0.5f + 0.34f * cos(mRad)) else h * (0.45f + 0.18f * sin(mRad))
        val waveAlpha = (mInt * 0.44f).coerceIn(0f, 0.48f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    dominant.copy(alpha = waveAlpha),
                    complementary.copy(alpha = waveAlpha * 0.42f),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = maxDim * 0.64f
            ),
            radius = maxDim * 0.64f,
            center = Offset(cx, cy)
        )
    }

    // 3. Edge Lighting (soft perimeter rim illumination animated along screen edges)
    if (config.edgeLightingEnabled && config.edgeLightingIntensity > 0.01f) {
        val eInt = config.edgeLightingIntensity.coerceIn(0f, 1f)
        val dirSign = if (config.edgeLightingDirection == BackdropAnimationDirection.COUNTER_CLOCKWISE ||
            config.edgeLightingDirection == BackdropAnimationDirection.RIGHT_TO_LEFT ||
            config.edgeLightingDirection == BackdropAnimationDirection.BOTTOM_TO_TOP
        ) -1f else 1f
        val angle = rad * config.edgeLightingSpeed.coerceIn(0.15f, 1.50f) * dirSign
        val start = Offset(w * (0.5f + 0.5f * cos(angle)), h * (0.5f + 0.5f * sin(angle)))
        val end = Offset(w - start.x, h - start.y)
        val strokeWidthPx = min(w, h) * (0.045f + eInt * 0.055f)
        val edgeAlpha = (0.18f + eInt * 0.46f).coerceIn(0.10f, 0.68f)
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    highlight.copy(alpha = edgeAlpha),
                    dominant.copy(alpha = edgeAlpha * 0.45f),
                    complementary.copy(alpha = edgeAlpha * 0.72f)
                ),
                start = start,
                end = end
            ),
            style = Stroke(width = strokeWidthPx)
        )
    }

    // 4. Subtle Light Sweep
    if (config.lightSweepEnabled && config.lightSweepIntensity > 0.01f) {
        val sInt = config.lightSweepIntensity.coerceIn(0f, 1f)
        val speed = config.lightSweepSpeed.coerceIn(0.15f, 1.50f)
        val t = (phase * speed) % 1.0f
        val sweepPos = when (config.lightSweepDirection) {
            BackdropAnimationDirection.RIGHT_TO_LEFT,
            BackdropAnimationDirection.BOTTOM_TO_TOP,
            BackdropAnimationDirection.COUNTER_CLOCKWISE -> 1f - t
            else -> t
        }
        val sweepAlpha = (0.08f + sInt * 0.24f).coerceIn(0.05f, 0.36f)
        val isVertical = config.lightSweepDirection == BackdropAnimationDirection.TOP_TO_BOTTOM ||
            config.lightSweepDirection == BackdropAnimationDirection.BOTTOM_TO_TOP

        val bandStart: Offset
        val bandEnd: Offset
        if (isVertical) {
            val cy = h * (-0.25f + sweepPos * 1.50f)
            val span = h * 0.28f
            bandStart = Offset(w * 0.35f, cy - span)
            bandEnd = Offset(w * 0.65f, cy + span)
        } else {
            val cx = w * (-0.25f + sweepPos * 1.50f)
            val span = w * 0.30f
            bandStart = Offset(cx - span, h * 0.20f)
            bandEnd = Offset(cx + span, h * 0.80f)
        }

        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    highlight.copy(alpha = sweepAlpha),
                    Color.White.copy(alpha = sweepAlpha * 0.55f),
                    Color.Transparent
                ),
                start = bandStart,
                end = bandEnd
            )
        )
    }
}

internal fun computeEffectiveBlurDp(
    style: BackdropArtworkStyle,
    blurIntensity: Float,
    blurRadiusDp: Float,
    maxBlurQuality: BackdropQualityTier = BackdropQualityTier.BALANCED
): Dp {
    val b = blurIntensity.coerceIn(0f, 1f)
    val r = blurRadiusDp.coerceIn(0f, maxBlurQuality.maxBlurRadiusDp)
    if (b <= 0.005f || r <= 0.25f) return 0.dp
    // Scale radius smoothly by intensity so both Blur Intensity and Blur Radius have direct, predictable effect
    val styleMultiplier = when (style) {
        BackdropArtworkStyle.FULL_COVER -> 0.85f
        BackdropArtworkStyle.BLURRED_COVER -> 1.15f
        BackdropArtworkStyle.FROSTED_ARTWORK -> 1.10f
        else -> 1.0f
    }
    return (r * (0.20f + b * 0.80f) * styleMultiplier)
        .coerceIn(0f, maxBlurQuality.maxBlurRadiusDp)
        .dp
}

internal fun computeTargetBlurDp(style: BackdropArtworkStyle, blurIntensity: Float): Dp {
    return computeEffectiveBlurDp(
        style = style,
        blurIntensity = blurIntensity,
        blurRadiusDp = when (style) {
            BackdropArtworkStyle.FULL_COVER -> 0f
            BackdropArtworkStyle.BLURRED_COVER -> 32f
            BackdropArtworkStyle.FROSTED_ARTWORK -> 26f
            BackdropArtworkStyle.AMBIENT_COVER -> 18f
            else -> 14f
        }
    )
}

internal fun computeLegacyPreBlurRatio(
    style: BackdropArtworkStyle,
    blurIntensity: Float,
    blurRadiusDp: Float = 16f,
    backgroundSoftness: Float = 0.20f
): Float {
    val b = blurIntensity.coerceIn(0f, 1f)
    val rNorm = (blurRadiusDp / 36f).coerceIn(0f, 1f)
    val base = if (style == BackdropArtworkStyle.FULL_COVER && b <= 0.01f) {
        0f
    } else {
        (b * (0.35f + rNorm * 0.65f))
    }
    return max(base, backgroundSoftness * 0.65f).coerceIn(0f, 1f)
}

private fun alignmentToBias(alignment: BackdropBackgroundAlignment): Pair<Float, Float> = when (alignment) {
    BackdropBackgroundAlignment.CENTER -> 0f to 0f
    BackdropBackgroundAlignment.TOP_CENTER -> 0f to -1f
    BackdropBackgroundAlignment.BOTTOM_CENTER -> 0f to 1f
    BackdropBackgroundAlignment.CENTER_START -> -1f to 0f
    BackdropBackgroundAlignment.CENTER_END -> 1f to 0f
    BackdropBackgroundAlignment.TOP_START -> -1f to -1f
    BackdropBackgroundAlignment.TOP_END -> 1f to -1f
    BackdropBackgroundAlignment.BOTTOM_START -> -1f to 1f
    BackdropBackgroundAlignment.BOTTOM_END -> 1f to 1f
}

private fun toComposeBlendMode(mode: BackdropOverlayBlendMode): BlendMode = when (mode) {
    BackdropOverlayBlendMode.NORMAL -> BlendMode.SrcOver
    BackdropOverlayBlendMode.MULTIPLY -> BlendMode.Multiply
    BackdropOverlayBlendMode.SCREEN -> BlendMode.Screen
    BackdropOverlayBlendMode.OVERLAY -> BlendMode.Overlay
    BackdropOverlayBlendMode.SOFT_LIGHT -> BlendMode.Softlight
}

private fun buildSmoothVerticalEdgeFade(
    edgeColor: Color,
    startY: Float,
    endY: Float,
    smoothness: Float
): Brush {
    if (smoothness < 0.25f) {
        return Brush.verticalGradient(
            colors = listOf(edgeColor, Color.Transparent),
            startY = startY,
            endY = endY
        )
    }
    // Smooth eased multi-stop ramp reduces visible gradient banding on dark OLED displays
    val stops = listOf(
        0.0f to edgeColor,
        0.28f to edgeColor.copy(alpha = edgeColor.alpha * (0.68f + smoothness * 0.08f)),
        0.62f to edgeColor.copy(alpha = edgeColor.alpha * (0.24f + smoothness * 0.06f)),
        1.0f to Color.Transparent
    )
    return Brush.linearGradient(
        colorStops = stops.toTypedArray(),
        start = Offset(0f, startY),
        end = Offset(0f, endY)
    )
}

private fun buildSmoothHorizontalEdgeFade(
    edgeColor: Color,
    startX: Float,
    endX: Float,
    smoothness: Float
): Brush {
    if (smoothness < 0.25f) {
        return Brush.horizontalGradient(
            colors = listOf(edgeColor, Color.Transparent),
            startX = startX,
            endX = endX
        )
    }
    val stops = listOf(
        0.0f to edgeColor,
        0.28f to edgeColor.copy(alpha = edgeColor.alpha * (0.68f + smoothness * 0.08f)),
        0.62f to edgeColor.copy(alpha = edgeColor.alpha * (0.24f + smoothness * 0.06f)),
        1.0f to Color.Transparent
    )
    return Brush.linearGradient(
        colorStops = stops.toTypedArray(),
        start = Offset(startX, 0f),
        end = Offset(endX, 0f)
    )
}

private fun buildSmoothLinearBrush(
    colors: List<Color>,
    direction: BackdropGradientDirection,
    width: Float,
    height: Float,
    smoothness: Float
): Brush {
    if (direction == BackdropGradientDirection.CENTER_RADIAL) {
        return Brush.radialGradient(
            colors = colors,
            center = Offset(width * 0.5f, height * 0.5f),
            radius = max(width, height) * 0.76f
        )
    }
    val (start, end) = when (direction) {
        BackdropGradientDirection.TOP_TO_BOTTOM -> Offset(width * 0.5f, 0f) to Offset(width * 0.5f, height)
        BackdropGradientDirection.BOTTOM_TO_TOP -> Offset(width * 0.5f, height) to Offset(width * 0.5f, 0f)
        BackdropGradientDirection.LEFT_TO_RIGHT -> Offset(0f, height * 0.5f) to Offset(width, height * 0.5f)
        BackdropGradientDirection.RIGHT_TO_LEFT -> Offset(width, height * 0.5f) to Offset(0f, height * 0.5f)
        BackdropGradientDirection.DIAGONAL_TL_BR -> Offset(0f, 0f) to Offset(width, height)
        BackdropGradientDirection.DIAGONAL_TR_BL -> Offset(width, 0f) to Offset(0f, height)
        BackdropGradientDirection.CENTER_RADIAL -> Offset(width * 0.5f, 0f) to Offset(width * 0.5f, height)
    }
    if (smoothness >= 0.45f && colors.size == 3) {
        val mid1 = blendWithAlpha(colors[0], colors[1], 0.5f)
        val mid2 = blendWithAlpha(colors[1], colors[2], 0.5f)
        return Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to colors[0],
                0.25f to mid1,
                0.50f to colors[1],
                0.75f to mid2,
                1.0f to colors[2]
            ),
            start = start,
            end = end
        )
    }
    return Brush.linearGradient(
        colors = colors,
        start = start,
        end = end
    )
}

private fun blendWithAlpha(a: Color, b: Color, ratio: Float): Color {
    val t = ratio.coerceIn(0f, 1f)
    val inv = 1f - t
    return Color(
        red = (a.red * inv + b.red * t).coerceIn(0f, 1f),
        green = (a.green * inv + b.green * t).coerceIn(0f, 1f),
        blue = (a.blue * inv + b.blue * t).coerceIn(0f, 1f),
        alpha = (a.alpha * inv + b.alpha * t).coerceIn(0f, 1f)
    )
}

private fun blendBackdropColors(a: Color, b: Color, ratio: Float): Color {
    val t = ratio.coerceIn(0f, 1f)
    val inv = 1f - t
    return Color(
        red = (a.red * inv + b.red * t).coerceIn(0f, 1f),
        green = (a.green * inv + b.green * t).coerceIn(0f, 1f),
        blue = (a.blue * inv + b.blue * t).coerceIn(0f, 1f),
        alpha = 1f
    )
}
