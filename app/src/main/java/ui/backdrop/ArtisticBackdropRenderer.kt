package ui.backdrop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import domain.backdrop.ArtisticBackdropStyle
import domain.backdrop.BackdropAnimationDirection
import domain.backdrop.BackdropCompositionSeed
import domain.backdrop.BackdropConfiguration
import domain.backdrop.BackdropRenderProfile
import domain.backdrop.ExtractedBackdropPalette
import domain.backdrop.MusicReactiveModulation
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

internal const val ART_TWO_PI = (PI * 2.0).toFloat()
internal const val ART_PI = PI.toFloat()

/**
 * Draw-phase parameters passed cleanly to each of the 16 procedural style renderers
 * without per-frame heap allocations.
 */
internal class ProceduralDrawContext {
    var phase: Float = 0f
    var alpha: Float = 1f
    var complexity: Float = 0.62f
    var glowGain: Float = 0.68f
    var darkness: Float = 0.42f
    var particleFactor: Float = 0.55f
    var movementFactor: Float = 0.58f
    var isDarkTheme: Boolean = true
    var glowBlend: BlendMode = BlendMode.Screen
    var maxSteps: Int = 24
    var modulation: MusicReactiveModulation = MusicReactiveModulation.IDLE
    var config: BackdropConfiguration = BackdropConfiguration.defaultGlobal()
}

/**
 * Zero-recomposition Jetpack Compose Canvas renderer for MAYUR's 16 procedural artistic styles.
 *
 * Reads [phaseProvider], [modulationProvider], and [styleTransitionProvider] strictly inside the
 * Canvas draw lambda so steady 60 FPS animation and live music synchronization cause **ZERO**
 * Jetpack Compose recompositions. All Paths, scratch arrays, Strokes, and unit-radius radial
 * glow Shaders are cached in [ProceduralBackdropCache] and reused across frames.
 */
@Composable
fun ArtisticBackdropLayer(
    artisticStyle: ArtisticBackdropStyle,
    palette: ExtractedBackdropPalette,
    config: BackdropConfiguration,
    phaseProvider: () -> Float,
    modulationProvider: () -> MusicReactiveModulation,
    isDarkTheme: Boolean,
    overAlbumArt: Boolean,
    renderProfile: BackdropRenderProfile,
    modifier: Modifier = Modifier,
    previousStyle: ArtisticBackdropStyle? = null,
    styleTransitionProvider: () -> Float = { 1f },
    testTagName: String? = null
) {
    val cache = remember { ProceduralBackdropCache() }
    val drawCtx = remember { ProceduralDrawContext() }
    val currentSeed = remember(palette.artworkKey, artisticStyle) {
        BackdropCompositionSeed.forTrackAndStyle(palette.artworkKey, artisticStyle)
    }
    val previousSeed = remember(palette.artworkKey, previousStyle) {
        previousStyle?.let { BackdropCompositionSeed.forTrackAndStyle(palette.artworkKey, it) }
    }

    val effectiveAlpha = if (overAlbumArt) {
        (config.artisticIntensity * (0.30f + config.artisticBlendIntensity * 0.68f)).coerceIn(0.05f, 0.94f)
    } else {
        (config.artisticIntensity * (0.62f + config.backgroundOpacity * 0.38f)).coerceIn(0.14f, 1.0f)
    }

    val dirSign = directionSign(config.flowDirection)
    val glowBlend = if (isDarkTheme && renderProfile.allowAdditiveGlow) BlendMode.Screen else BlendMode.SrcOver
    val effectiveComplexity = (config.patternComplexity * renderProfile.detailScale).coerceIn(0.18f, 1.0f)
    val effectiveParticleFactor = (config.particleDensity * renderProfile.particleScale).coerceIn(0.12f, 1.0f)

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .then(if (testTagName != null) Modifier.testTag(testTagName) else Modifier)
    ) {
        if (size.width <= 1f || size.height <= 1f) return@Canvas

        cache.ensurePaletteUpToDate(
            palette = palette,
            temperature = config.temperature,
            saturation = config.backgroundSaturation,
            backgroundDarkness = config.backgroundDarkness,
            backgroundDepth = config.backgroundDepth,
            isDarkTheme = isDarkTheme,
            darkOverlayIntensity = config.darkOverlayIntensity,
            canvasHeight = size.height
        )

        if (!overAlbumArt) {
            drawRect(brush = cache.cachedBaseBrush)
        }

        val rawPhase = phaseProvider()
        val modulation = modulationProvider()
        val basePhase = if (dirSign >= 0f) rawPhase else (1f - rawPhase)
        val effectivePhase = ((basePhase + modulation.phaseOffset * dirSign) % 1f + 1f) % 1f

        val transitionProgress = if (previousStyle != null && previousStyle != artisticStyle) {
            styleTransitionProvider().coerceIn(0f, 1f)
        } else {
            1f
        }

        drawCtx.phase = effectivePhase
        drawCtx.complexity = effectiveComplexity
        drawCtx.glowGain = (0.35f + config.glowIntensity * 0.95f) * (1f + modulation.bloomBoost * 0.30f)
        drawCtx.darkness = config.backgroundDarkness
        drawCtx.particleFactor = effectiveParticleFactor
        drawCtx.movementFactor = config.movementIntensity
        drawCtx.isDarkTheme = isDarkTheme
        drawCtx.glowBlend = glowBlend
        drawCtx.maxSteps = renderProfile.maxCurveSteps.coerceIn(12, 36)
        drawCtx.modulation = modulation
        drawCtx.config = config

        // Crossfade smoothly from outgoing style to incoming style without resetting animation phase
        if (previousStyle != null && previousSeed != null && previousStyle != artisticStyle && transitionProgress < 0.99f) {
            drawCtx.alpha = effectiveAlpha * (1f - transitionProgress)
            if (drawCtx.alpha > 0.01f) {
                dispatchProceduralStyle(previousStyle, cache, previousSeed, drawCtx)
            }
        }

        drawCtx.alpha = effectiveAlpha * transitionProgress
        if (drawCtx.alpha > 0.01f) {
            dispatchProceduralStyle(artisticStyle, cache, currentSeed, drawCtx)
        }

        if (!overAlbumArt) {
            cache.cachedVeilBrush?.let { veil ->
                drawRect(brush = veil)
            }
        }
    }
}

/**
 * Convenience overload for static/thumbnail previews (e.g., Studio style selector tiles).
 */
@Composable
fun ArtisticBackdropLayer(
    artisticStyle: ArtisticBackdropStyle,
    palette: ExtractedBackdropPalette,
    config: BackdropConfiguration,
    modulation: MusicReactiveModulation,
    phase: Float,
    isDarkTheme: Boolean,
    overAlbumArt: Boolean,
    modifier: Modifier = Modifier,
    renderProfile: BackdropRenderProfile = BackdropRenderProfile.THUMBNAIL,
    testTagName: String? = null
) {
    ArtisticBackdropLayer(
        artisticStyle = artisticStyle,
        palette = palette,
        config = config,
        phaseProvider = { phase },
        modulationProvider = { modulation },
        isDarkTheme = isDarkTheme,
        overAlbumArt = overAlbumArt,
        renderProfile = renderProfile,
        modifier = modifier,
        testTagName = testTagName
    )
}

private fun DrawScope.dispatchProceduralStyle(
    style: ArtisticBackdropStyle,
    cache: ProceduralBackdropCache,
    seed: BackdropCompositionSeed,
    ctx: ProceduralDrawContext
) {
    when (style) {
        ArtisticBackdropStyle.COSMIC_FLOW -> drawCosmicFlow(cache, seed, ctx)
        ArtisticBackdropStyle.AURORA_FLOW -> drawAuroraFlow(cache, seed, ctx)
        ArtisticBackdropStyle.FLUID_COLOR_WAVES -> drawFluidColorWaves(cache, seed, ctx)
        ArtisticBackdropStyle.LIQUID_MARBLE -> drawLiquidMarble(cache, seed, ctx)
        ArtisticBackdropStyle.INK_FLOW -> drawInkFlowStyle(cache, seed, ctx)
        ArtisticBackdropStyle.FLORAL_GEOMETRY -> drawFloralGeometry(cache, seed, ctx)
        ArtisticBackdropStyle.BOTANICAL_GLOW -> drawBotanicalGlow(cache, seed, ctx)
        ArtisticBackdropStyle.ENERGY_SPECTRUM -> drawEnergySpectrum(cache, seed, ctx)
        ArtisticBackdropStyle.CELESTIAL_RINGS -> drawCelestialRings(cache, seed, ctx)
        ArtisticBackdropStyle.LOTUS_BLOOM -> drawLotusBloom(cache, seed, ctx)
        ArtisticBackdropStyle.FIRE_AND_SMOKE -> drawFireAndSmoke(cache, seed, ctx)
        ArtisticBackdropStyle.WATER_REFLECTIONS -> drawWaterReflections(cache, seed, ctx)
        ArtisticBackdropStyle.DREAMSCAPE -> drawDreamscapeStyle(cache, seed, ctx)
        ArtisticBackdropStyle.FRACTAL_FLOW -> drawFractalFlowStyle(cache, seed, ctx)
        ArtisticBackdropStyle.CRYSTAL_FROST -> drawCrystalFrost(cache, seed, ctx)
        ArtisticBackdropStyle.MUSICAL_FLOW -> drawMusicalFlow(cache, seed, ctx)
    }
}

internal fun directionSign(direction: BackdropAnimationDirection): Float = when (direction) {
    BackdropAnimationDirection.RIGHT_TO_LEFT,
    BackdropAnimationDirection.COUNTER_CLOCKWISE,
    BackdropAnimationDirection.BOTTOM_TO_TOP -> -1f
    else -> 1f
}

// ============================================================================
// 1. COSMIC FLOW — Deep-space nebula spiral swirls, light trails & starfield
// ============================================================================
private fun DrawScope.drawCosmicFlow(
    cache: ProceduralBackdropCache,
    seed: BackdropCompositionSeed,
    ctx: ProceduralDrawContext
) {
    val w = size.width
    val h = size.height
    val minDim = min(w, h)
    val maxDim = max(w, h)
    val cx = w * (0.36f + seed.focalX * 0.28f)
    val cy = h * (0.34f + seed.focalY * 0.28f)
    val angleBase = ctx.phase * ART_TWO_PI
    val bassPulse = 1f + ctx.modulation.backgroundPulse * 0.16f + ctx.modulation.bloomBoost * 0.12f
    val midSwirl = 0.08f + ctx.modulation.colorTransitionBoost * 0.12f

    // Deep galactic core glow
    drawCachedGlowOrb(
        unitBrush = cache.unitGlowBrushes[(2 + seed.colorRotation) % 6],
        cx = cx,
        cy = cy,
        rx = minDim * 0.44f * bassPulse * seed.scaleVariation,
        ry = minDim * 0.38f * bassPulse,
        alpha = (ctx.alpha * 0.52f * ctx.glowGain).coerceIn(0.06f, 0.82f),
        blendMode = ctx.glowBlend
    )

    // Logarithmic spiral nebula arms (3 to 5 arms based on complexity)
    val armCount = (3 + (ctx.complexity * 2.4f).toInt()).coerceIn(3, 5)
    val knotsPerArm = (5 + (ctx.complexity * 5f).toInt()).coerceIn(5, 10)
    val path = cache.path0

    for (arm in 0 until armCount) {
        val armAngleOffset = (arm.toFloat() / armCount) * ART_TWO_PI + seed.flowAngleOffsetRad
        val colorIdx = (arm + seed.colorRotation) % 6
        val trailColor = cache.artPalette.colorAt(colorIdx)
        val brush = cache.unitGlowBrushes[colorIdx]

        path.reset()
        for (k in 0..knotsPerArm) {
            val t = k.toFloat() / knotsPerArm.toFloat()
            val radius = minDim * (0.06f + t * 0.62f) * seed.scaleVariation * bassPulse
            val spiralTheta = armAngleOffset + t * (2.6f * seed.twistFactor) + angleBase * 0.5f +
                sin(t * ART_PI + angleBase) * midSwirl
            val px = cx + cos(spiralTheta) * radius
            val py = cy + sin(spiralTheta) * radius * 0.84f

            if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)

            // Nebula cloud knot along the spiral arm
            if (k > 0 && k < knotsPerArm) {
                val knotR = minDim * (0.14f + (1f - t * 0.4f) * 0.14f) * (0.85f + ctx.config.fluidSoftness * 0.3f)
                val knotAlpha = (ctx.alpha * (0.34f - t * 0.14f) * ctx.glowGain).coerceIn(0.04f, 0.56f)
                drawCachedGlowOrb(
                    unitBrush = brush,
                    cx = px,
                    cy = py,
                    rx = knotR,
                    ry = knotR * 0.78f,
                    alpha = knotAlpha,
                    blendMode = ctx.glowBlend
                )
            }
        }

        // Luminous cosmic filament trail along each spiral arm
        drawPath(
            path = path,
            color = lerp(trailColor, cache.artPalette.highlight, 0.42f).copy(
                alpha = (ctx.alpha * 0.30f * ctx.glowGain).coerceIn(0.05f, 0.55f)
            ),
            style = cache.fineStroke,
            blendMode = ctx.glowBlend
        )
    }

    // Orbiting deep-space starfield reacting to treble/high-frequency detail
    val starCount = (14 + (ctx.particleFactor * 34f).toInt()).coerceIn(10, 48)
    val trebleBoost = 1f + ctx.modulation.particleActivity * 0.55f
    for (i in 0 until starCount) {
        val sx = seed.nodeX[i] * w + sin(angleBase * 0.5f + seed.nodePhase[i]) * (minDim * 0.025f * ctx.movementFactor)
        val sy = seed.nodeY[i] * h + cos(angleBase * 0.4f + seed.nodePhase[i]) * (minDim * 0.025f * ctx.movementFactor)
        val twinkle = 0.45f + 0.55f * sin(angleBase * 2f + seed.nodePhase[i] * 2f)
        val r = (maxDim * 0.0045f * seed.nodeSize[i] * trebleBoost * (0.75f + twinkle * 0.45f)).coerceIn(2f, 16f)
        val sAlpha = (ctx.alpha * (0.28f + twinkle * 0.52f) * ctx.glowGain * seed.nodeDepth[i]).coerceIn(0.05f, 0.90f)
        drawCachedGlowOrb(
            unitBrush = cache.unitSparkBrushes[(seed.nodeColorIdx[i] + seed.colorRotation) % 6],
            cx = sx,
            cy = sy,
            rx = r,
            ry = r,
            alpha = sAlpha,
            blendMode = ctx.glowBlend
        )
    }
}

// ============================================================================
// 2. AURORA FLOW — Luminous northern-light curtains & vertical polar rays
// ============================================================================
private fun DrawScope.drawAuroraFlow(
    cache: ProceduralBackdropCache,
    seed: BackdropCompositionSeed,
    ctx: ProceduralDrawContext
) {
    val w = size.width
    val h = size.height
    val layers = (2 + (ctx.complexity * 3.5f).toInt()).coerceIn(2, 5)
    val steps = ctx.maxSteps.coerceIn(14, 30)
    val angle = ctx.phase * ART_TWO_PI
    val waveAmp = h * (0.045f + ctx.config.waveAmplitude * 0.06f + ctx.modulation.waveAmplitudeBoost * 0.05f)
    val ribbonIntensity = (ctx.config.auroraRibbonIntensity * ctx.glowGain).coerceIn(0.25f, 1.35f)
    val path = cache.path0
    val topYs = cache.scratchTopY
    val botYs = cache.scratchBotY
    val xs = cache.scratchX

    // Soft upper polar atmosphere glow
    drawCachedGlowOrb(
        unitBrush = cache.unitGlowBrushes[(2 + seed.colorRotation) % 6],
        cx = w * (0.3f + seed.focalX * 0.4f + 0.12f * sin(angle)),
        cy = h * 0.22f,
        rx = w * 0.72f,
        ry = h * 0.34f * (1f + ctx.modulation.bloomBoost * 0.16f),
        alpha = (ctx.alpha * 0.38f * ribbonIntensity).coerceIn(0.05f, 0.65f),
        blendMode = ctx.glowBlend
    )

    for (layer in 0 until layers) {
        val ratio = layer.toFloat() / max(1, layers - 1).toFloat()
        val yBase = h * (0.24f + ratio * 0.32f)
        val curtainH = h * (0.20f + (1f - ratio * 0.35f) * 0.16f + ctx.modulation.backgroundPulse * 0.07f)
        val freq = (1.35f + layer * 0.38f) * seed.harmonicScale
        val layerPhase = angle + layer * 1.15f + seed.flowAngleOffsetRad

        for (s in 0..steps) {
            val u = s.toFloat() / steps.toFloat()
            xs[s] = u * w
            val wave = sin(u * ART_TWO_PI * freq + layerPhase) * waveAmp +
                cos(u * ART_TWO_PI * (freq * 0.55f) - layerPhase * 0.5f) * (waveAmp * 0.42f)
            val arch = sin(u * ART_PI)
            botYs[s] = yBase + wave + curtainH * 0.22f
            topYs[s] = botYs[s] - curtainH * (0.55f + 0.55f * arch)
        }

        // Translucent aurora curtain fill
        path.reset()
        path.moveTo(xs[0], topYs[0])
        for (s in 1..steps) path.lineTo(xs[s], topYs[s])
        for (s in steps downTo 0) path.lineTo(xs[s], botYs[s])
        path.close()

        val color = cache.artPalette.colorAt(layer + seed.colorRotation)
        val fillAlpha = (ctx.alpha * ribbonIntensity * (0.26f - ratio * 0.04f)).coerceIn(0.05f, 0.50f)
        drawPath(
            path = path,
            color = color.copy(alpha = fillAlpha),
            blendMode = ctx.glowBlend
        )

        // Bright sinuous lower aurora edge
        path.reset()
        path.moveTo(xs[0], botYs[0])
        for (s in 1..steps) path.lineTo(xs[s], botYs[s])
        val edgeColor = lerp(color, cache.artPalette.highlight, 0.52f)
        drawPath(
            path = path,
            color = edgeColor.copy(alpha = (fillAlpha * 1.65f).coerceIn(0.08f, 0.72f)),
            style = cache.mediumStroke,
            blendMode = ctx.glowBlend
        )

        // Vertical shimmering aurora ray striations (distinctive northern-lights texture!)
        val rayStep = max(2, steps / (6 + (ctx.complexity * 5f).toInt()))
        var s = 1
        while (s < steps) {
            val shimmer = 0.45f + 0.55f * sin(angle * 2f + s * 0.9f + layer * 1.4f)
            val rayAlpha = (fillAlpha * (0.65f + shimmer * 0.75f + ctx.modulation.lightIntensityBoost * 0.35f))
                .coerceIn(0.04f, 0.55f)
            drawLine(
                color = edgeColor.copy(alpha = rayAlpha),
                start = Offset(xs[s], botYs[s]),
                end = Offset(xs[s], topYs[s] + (botYs[s] - topYs[s]) * (0.15f + (1f - shimmer) * 0.35f)),
                strokeWidth = 2.6f,
                blendMode = ctx.glowBlend
            )
            s += rayStep
        }
    }

    // Subtle dark mountain horizon silhouette grounding the northern sky (inspired by moodboard)
    path.reset()
    path.moveTo(0f, h)
    val ridgeSteps = 12
    for (i in 0..ridgeSteps) {
        val u = i.toFloat() / ridgeSteps.toFloat()
        val peak = sin(u * ART_PI * (2.2f + seed.harmonicScale * 0.5f) + seed.flowAngleOffsetRad) * 0.5f + 0.5f
        val ridgeY = h * (0.88f - peak * 0.11f * (0.6f + ctx.config.backgroundDepth * 0.5f))
        path.lineTo(u * w, ridgeY)
    }
    path.lineTo(w, h)
    path.close()
    drawPath(
        path = path,
        color = cache.artPalette.deepVoid.copy(alpha = (ctx.alpha * 0.72f).coerceIn(0.15f, 0.85f))
    )
}

// ============================================================================
// 3. FLUID COLOUR WAVES — Overlapping silky twisting colour ribbons
// ============================================================================
private fun DrawScope.drawFluidColorWaves(
    cache: ProceduralBackdropCache,
    seed: BackdropCompositionSeed,
    ctx: ProceduralDrawContext
) {
    val w = size.width
    val h = size.height
    val maxDim = max(w, h)
    val ribbonCount = (4 + (ctx.complexity * 4f).toInt()).coerceIn(4, 8)
    val steps = ctx.maxSteps.coerceIn(16, 30)
    val angle = ctx.phase * ART_TWO_PI
    val ampBase = h * (0.07f + ctx.config.waveAmplitude * 0.09f + ctx.modulation.waveAmplitudeBoost * 0.08f)
    val xs = cache.scratchX
    val topYs = cache.scratchTopY
    val botYs = cache.scratchBotY
    val path = cache.path0

    // Soft glowing focal under-bloom
    drawCachedGlowOrb(
        unitBrush = cache.unitGlowBrushes[(0 + seed.colorRotation) % 6],
        cx = w * (seed.focalX + 0.08f * sin(angle)),
        cy = h * (seed.focalY + 0.06f * cos(angle)),
        rx = maxDim * 0.52f * (1f + ctx.modulation.backgroundPulse * 0.16f),
        ry = maxDim * 0.44f,
        alpha = (ctx.alpha * 0.42f * ctx.glowGain).coerceIn(0.06f, 0.68f),
        blendMode = ctx.glowBlend
    )

    for (r in 0 until ribbonCount) {
        val rt = r.toFloat() / max(1, ribbonCount - 1).toFloat()
        val yCenter = h * (0.14f + rt * 0.72f)
        val freq = (0.85f + (r % 3) * 0.34f) * seed.harmonicScale
        val rPhase = angle + r * 0.95f + seed.flowAngleOffsetRad
        val halfThick = h * (0.045f + (1f - rt * 0.35f) * 0.065f) * (0.75f + ctx.config.fluidSoftness * 0.5f)

        for (s in 0..steps) {
            val u = s.toFloat() / steps.toFloat()
            xs[s] = -w * 0.04f + u * (w * 1.08f)
            val spine = yCenter +
                sin(u * ART_TWO_PI * freq + rPhase) * ampBase +
                cos(u * ART_TWO_PI * (freq * 1.45f) - rPhase * 0.6f) * (ampBase * 0.40f)
            val pinch = 0.45f + 0.55f * sin(u * ART_PI * 1.6f + r * 0.8f + angle)
            val thick = halfThick * pinch * (1f + ctx.modulation.bloomBoost * 0.25f)
            topYs[s] = spine - thick
            botYs[s] = spine + thick
        }

        path.reset()
        path.moveTo(xs[0], topYs[0])
        for (s in 1..steps) path.lineTo(xs[s], topYs[s])
        for (s in steps downTo 0) path.lineTo(xs[s], botYs[s])
        path.close()

        val color = cache.artPalette.colorAt(r + seed.colorRotation)
        val bodyAlpha = (ctx.alpha * (0.24f + (1f - rt * 0.3f) * 0.18f)).coerceIn(0.06f, 0.56f)
        drawPath(
            path = path,
            color = color.copy(alpha = bodyAlpha),
            blendMode = if (r % 2 == 1) ctx.glowBlend else BlendMode.SrcOver
        )

        // Luminous silky upper highlight edge
        path.reset()
        path.moveTo(xs[0], topYs[0])
        for (s in 1..steps) path.lineTo(xs[s], topYs[s])
        drawPath(
            path = path,
            color = lerp(color, cache.artPalette.highlight, 0.55f).copy(
                alpha = (ctx.alpha * (0.26f + ctx.modulation.lightIntensityBoost * 0.28f) * ctx.glowGain).coerceIn(0.06f, 0.72f)
            ),
            style = cache.fineStroke,
            blendMode = ctx.glowBlend
        )
    }
}

// ============================================================================
// 4. LIQUID MARBLE — Organic marbled bands with shimmering mineral veins
// ============================================================================
private fun DrawScope.drawLiquidMarble(
    cache: ProceduralBackdropCache,
    seed: BackdropCompositionSeed,
    ctx: ProceduralDrawContext
) {
    val w = size.width
    val h = size.height
    val strataCount = (5 + (ctx.complexity * 5f).toInt()).coerceIn(5, 10)
    val steps = ctx.maxSteps.coerceIn(16, 28)
    val angle = ctx.phase * ART_TWO_PI
    val warpAmp = h * (0.065f + ctx.config.fluidSoftness * 0.06f + ctx.modulation.waveAmplitudeBoost * 0.045f)
    val xs = cache.scratchX
    val topYs = cache.scratchTopY
    val botYs = cache.scratchBotY
    val path = cache.path0

    for (i in 0 until strataCount) {
        val t = i.toFloat() / max(1, strataCount - 1).toFloat()
        val yBase = h * (-0.06f + t * 1.12f)
        val bandH = h * (0.13f + (i % 2) * 0.05f)
        val slant = (0.18f - (i % 2) * 0.08f) * h * (if (seed.colorRotation % 2 == 0) 1f else -1f)
        val phaseShift = angle * 0.5f + i * 0.72f + seed.flowAngleOffsetRad

        for (s in 0..steps) {
            val u = s.toFloat() / steps.toFloat()
            xs[s] = u * w
            // Two-octave domain-warped organic marble fold
            val uWarp = u + 0.10f * sin(u * ART_TWO_PI * 1.5f + phaseShift)
            val fold = sin(uWarp * ART_TWO_PI * (1.2f * seed.harmonicScale) + phaseShift) * warpAmp +
                sin(uWarp * ART_TWO_PI * 2.7f - phaseShift * 0.8f + i) * (warpAmp * 0.36f)
            val yLine = yBase + (u - 0.5f) * slant + fold
            topYs[s] = yLine - bandH * 0.45f
            botYs[s] = yLine + bandH * 0.55f
        }

        // Deep rich marble body stratum
        path.reset()
        path.moveTo(xs[0], topYs[0])
        for (s in 1..steps) path.lineTo(xs[s], topYs[s])
        for (s in steps downTo 0) path.lineTo(xs[s], botYs[s])
        path.close()

        val baseColor = if (i % 3 == 0) {
            lerp(cache.artPalette.deepVoid, cache.artPalette.dominant, 0.52f)
        } else {
            cache.artPalette.colorAt(i + seed.colorRotation)
        }
        drawPath(
            path = path,
            color = baseColor.copy(alpha = (ctx.alpha * (0.34f + (i % 2) * 0.12f)).coerceIn(0.08f, 0.62f))
        )

        // Luminous metallic/gold-accented marble vein along the fold seam
        path.reset()
        path.moveTo(xs[0], topYs[0])
        for (s in 1..steps) path.lineTo(xs[s], topYs[s])
        val veinColor = lerp(cache.artPalette.highlight, cache.artPalette.warmFlame, 0.35f)
        val veinAlpha = (ctx.alpha * (0.28f + ctx.modulation.lightIntensityBoost * 0.28f) * ctx.glowGain).coerceIn(0.06f, 0.78f)
        // Soft vein glow pass
        drawPath(
            path = path,
            color = veinColor.copy(alpha = veinAlpha * 0.38f),
            style = cache.boldStroke,
            blendMode = ctx.glowBlend
        )
        // Crisp luminous vein core
        drawPath(
            path = path,
            color = lerp(veinColor, Color.White, 0.38f).copy(alpha = veinAlpha),
            style = cache.hairlineStroke,
            blendMode = ctx.glowBlend
        )
    }
}

// ============================================================================
// 5. INK FLOW — Billowing coloured ink plumes & curled pigment tendrils
// ============================================================================
private fun DrawScope.drawInkFlowStyle(
    cache: ProceduralBackdropCache,
    seed: BackdropCompositionSeed,
    ctx: ProceduralDrawContext
) {
    val w = size.width
    val h = size.height
    val maxDim = max(w, h)
    val angle = ctx.phase * ART_TWO_PI
    val spread = (0.48f + ctx.config.inkSpreadRadius * 0.50f) * seed.scaleVariation
    val density = (0.46f + ctx.config.inkColorDensity * 0.54f).coerceIn(0.20f, 1.0f)
    val bassExpand = 1f + ctx.modulation.bloomBoost * 0.22f + ctx.modulation.backgroundPulse * 0.14f

    val plumeCount = (5 + (ctx.complexity * 4f).toInt()).coerceIn(5, 9)
    for (i in 0 until plumeCount) {
        val anchorX = seed.nodeX[i]
        val anchorY = seed.nodeY[i]
        val orbit = 0.08f + ctx.config.inkSpreadRadius * 0.08f
        val cx = w * (anchorX + sin(angle + seed.nodePhase[i]) * orbit)
        val cy = h * (anchorY + cos(angle * 0.8f + seed.nodePhase[i] * 1.2f) * orbit)
        val rx = maxDim * (0.26f + seed.nodeSize[i] * 0.18f) * spread * bassExpand
        val ry = rx * (0.72f + 0.22f * sin(angle + i * 1.1f))
        val colorIdx = (seed.nodeColorIdx[i] + seed.colorRotation) % 6
        val pAlpha = (ctx.alpha * density * (0.40f + seed.nodeDepth[i] * 0.18f)).coerceIn(0.06f, 0.74f)

        drawCachedGlowOrb(
            unitBrush = cache.unitGlowBrushes[colorIdx],
            cx = cx,
            cy = cy,
            rx = rx,
            ry = ry,
            alpha = pAlpha,
            blendMode = if (i % 3 == 2) ctx.glowBlend else BlendMode.SrcOver
        )
    }

    // Swirling translucent ink tendrils curling between plumes
    val tendrilCount = (3 + (ctx.complexity * 3f).toInt()).coerceIn(3, 6)
    val path = cache.path0
    for (t in 0 until tendrilCount) {
        val startX = w * seed.nodeX[t]
        val startY = h * seed.nodeY[t]
        val curlR = maxDim * (0.22f + (t % 3) * 0.07f) * spread
        val cColor = cache.artPalette.colorAt(t + seed.colorRotation)
        path.reset()
        path.moveTo(startX, startY)
        for (s in 1..14) {
            val f = s / 14f
            val theta = seed.nodePhase[t] + f * ART_TWO_PI * (1.1f * seed.twistFactor) + angle
            val px = startX + cos(theta) * curlR * f
            val py = startY + sin(theta) * curlR * f
            path.lineTo(px, py)
        }
        drawPath(
            path = path,
            color = lerp(cColor, cache.artPalette.highlight, 0.35f).copy(
                alpha = (ctx.alpha * 0.22f * ctx.glowGain).coerceIn(0.04f, 0.45f)
            ),
            style = cache.wideGlowStroke,
            blendMode = ctx.glowBlend
        )
        drawPath(
            path = path,
            color = lerp(cColor, Color.White, 0.25f).copy(
                alpha = (ctx.alpha * 0.28f * ctx.glowGain).coerceIn(0.05f, 0.52f)
            ),
            style = cache.fineStroke,
            blendMode = ctx.glowBlend
        )
    }
}

// ============================================================================
// 6. FLORAL GEOMETRY — Symmetrical luminous mandala petals & sacred rings
// ============================================================================
private fun DrawScope.drawFloralGeometry(
    cache: ProceduralBackdropCache,
    seed: BackdropCompositionSeed,
    ctx: ProceduralDrawContext
) {
    val w = size.width
    val h = size.height
    val minDim = min(w, h)
    // Position mandala artistically off-center or near upper focal point like the reference
    val cx = w * (0.34f + seed.focalX * 0.36f)
    val cy = h * (0.22f + seed.focalY * 0.34f)
    val angleDeg = ctx.phase * 360f
    val bassBreath = 1f + ctx.modulation.geometricScaleBoost * 0.14f + ctx.modulation.backgroundPulse * 0.10f
    val tierCount = (3 + (ctx.complexity * 3f).toInt()).coerceIn(3, 6)
    val petalCount = (8 + (ctx.complexity * 8f).toInt()).coerceIn(8, 16)
    val path = cache.path0

    // Warm glowing mandala core aura
    drawCachedGlowOrb(
        unitBrush = cache.unitGlowBrushes[(2 + seed.colorRotation) % 6],
        cx = cx,
        cy = cy,
        rx = minDim * 0.46f * bassBreath,
        ry = minDim * 0.46f * bassBreath,
        alpha = (ctx.alpha * 0.36f * ctx.glowGain).coerceIn(0.05f, 0.62f),
        blendMode = ctx.glowBlend
    )

    for (tier in 0 until tierCount) {
        val t = (tier + 1).toFloat() / tierCount.toFloat()
        val innerR = minDim * (0.06f + (t - 0.18f).coerceAtLeast(0f) * 0.44f) * bassBreath * seed.scaleVariation
        val outerR = minDim * (0.14f + t * 0.46f) * bassBreath * seed.scaleVariation
        val rotDir = if (tier % 2 == 0) 1f else -1f
        val rotDeg = rotDir * angleDeg * (0.18f + tier * 0.04f) + tier * (180f / petalCount)
        val tierColor = cache.artPalette.colorAt(tier + seed.colorRotation)
        val strokeColor = lerp(tierColor, cache.artPalette.highlight, 0.45f)
        val tierAlpha = (ctx.alpha * (0.36f + (1f - t * 0.35f) * 0.30f) * ctx.glowGain).coerceIn(0.08f, 0.82f)

        rotate(degrees = rotDeg, pivot = Offset(cx, cy)) {
            // Concentric sacred geometry ring
            drawCircle(
                color = strokeColor.copy(alpha = tierAlpha * 0.55f),
                radius = outerR * 0.92f,
                center = Offset(cx, cy),
                style = cache.hairlineStroke,
                blendMode = ctx.glowBlend
            )

            // Symmetrical pointed mandala petals built into single reusable path per tier
            path.reset()
            val halfSpan = (ART_PI / petalCount.toFloat()) * 0.88f
            for (p in 0 until petalCount) {
                val theta = (p.toFloat() / petalCount.toFloat()) * ART_TWO_PI
                val baseX = cx + cos(theta) * innerR
                val baseY = cy + sin(theta) * innerR
                val tipX = cx + cos(theta) * outerR
                val tipY = cy + sin(theta) * outerR
                val midR = (innerR + outerR) * 0.58f
                val leftX = cx + cos(theta - halfSpan) * midR
                val leftY = cy + sin(theta - halfSpan) * midR
                val rightX = cx + cos(theta + halfSpan) * midR
                val rightY = cy + sin(theta + halfSpan) * midR

                path.moveTo(baseX, baseY)
                path.quadraticTo(leftX, leftY, tipX, tipY)
                path.quadraticTo(rightX, rightY, baseX, baseY)
            }

            // Delicate translucent petal fill
            drawPath(
                path = path,
                color = tierColor.copy(alpha = tierAlpha * 0.16f),
                blendMode = ctx.glowBlend
            )
            // Crisp illuminated mandala lace linework
            drawPath(
                path = path,
                color = strokeColor.copy(alpha = tierAlpha),
                style = if (tier == tierCount - 1) cache.fineStroke else cache.hairlineStroke,
                blendMode = ctx.glowBlend
            )
        }
    }
}

// ============================================================================
// 7. BOTANICAL GLOW — Translucent glowing leaves, luminous veins & dewdrops
// ============================================================================
private fun DrawScope.drawBotanicalGlow(
    cache: ProceduralBackdropCache,
    seed: BackdropCompositionSeed,
    ctx: ProceduralDrawContext
) {
    val w = size.width
    val h = size.height
    val minDim = min(w, h)
    val angle = ctx.phase * ART_TWO_PI
    val leafCount = (3 + (ctx.complexity * 3f).toInt()).coerceIn(3, 6)
    val veinPairs = (4 + (ctx.complexity * 4f).toInt()).coerceIn(4, 8)
    val swayAmp = 4.5f + ctx.movementFactor * 6.5f + ctx.modulation.waveAmplitudeBoost * 5f
    val path = cache.path0
    val veinPath = cache.path1

    // Soft forest-canopy ambient glow behind leaves
    drawCachedGlowOrb(
        unitBrush = cache.unitGlowBrushes[(1 + seed.colorRotation) % 6],
        cx = w * seed.focalX,
        cy = h * seed.focalY,
        rx = minDim * 0.62f,
        ry = minDim * 0.62f,
        alpha = (ctx.alpha * 0.34f * ctx.glowGain).coerceIn(0.05f, 0.56f),
        blendMode = ctx.glowBlend
    )

    for (i in 0 until leafCount) {
        val anchorX = w * (0.14f + seed.nodeX[i] * 0.72f)
        val anchorY = h * (0.18f + seed.nodeY[i] * 0.64f)
        val leafLen = minDim * (0.34f + seed.nodeSize[i] * 0.22f) * (1f + ctx.modulation.bloomBoost * 0.10f)
        val leafWid = leafLen * (0.44f + (i % 2) * 0.10f)
        val baseRotDeg = (seed.nodePhase[i] * 57.3f) % 360f
        val swayDeg = sin(angle + seed.nodePhase[i]) * swayAmp

        val bodyColor = cache.artPalette.colorAt(i + seed.colorRotation)
        val veinColor = lerp(bodyColor, cache.artPalette.highlight, 0.62f)
        val leafAlpha = (ctx.alpha * (0.34f + seed.nodeDepth[i] * 0.28f) * ctx.glowGain).coerceIn(0.08f, 0.80f)

        rotate(degrees = baseRotDeg + swayDeg, pivot = Offset(anchorX, anchorY)) {
            val tipX = anchorX
            val tipY = anchorY - leafLen

            // Organic pointed leaf silhouette
            path.reset()
            path.moveTo(anchorX, anchorY)
            path.cubicTo(
                anchorX - leafWid, anchorY - leafLen * 0.28f,
                anchorX - leafWid * 0.78f, anchorY - leafLen * 0.74f,
                tipX, tipY
            )
            path.cubicTo(
                anchorX + leafWid * 0.78f, anchorY - leafLen * 0.74f,
                anchorX + leafWid, anchorY - leafLen * 0.28f,
                anchorX, anchorY
            )
            path.close()

            drawPath(
                path = path,
                color = bodyColor.copy(alpha = leafAlpha * 0.24f),
                blendMode = BlendMode.SrcOver
            )
            // Glowing outer leaf margin
            drawPath(
                path = path,
                color = veinColor.copy(alpha = leafAlpha * 0.88f),
                style = cache.fineStroke,
                blendMode = ctx.glowBlend
            )

            // Illuminated central midrib + curved branching lateral veins
            veinPath.reset()
            veinPath.moveTo(anchorX, anchorY)
            veinPath.lineTo(tipX, tipY)
            for (v in 1..veinPairs) {
                val vt = v.toFloat() / (veinPairs + 1).toFloat()
                val vy = anchorY - leafLen * vt
                val envelope = sin(vt * ART_PI)
                val branchW = leafWid * 0.74f * envelope
                val branchLift = leafLen * 0.09f

                // Left vein
                veinPath.moveTo(anchorX, vy)
                veinPath.quadraticTo(anchorX - branchW * 0.55f, vy - branchLift * 0.3f, anchorX - branchW, vy - branchLift)
                // Right vein
                veinPath.moveTo(anchorX, vy)
                veinPath.quadraticTo(anchorX + branchW * 0.55f, vy - branchLift * 0.3f, anchorX + branchW, vy - branchLift)
            }
            drawPath(
                path = veinPath,
                color = lerp(veinColor, Color.White, 0.30f).copy(alpha = (leafAlpha * 0.78f).coerceIn(0.06f, 0.82f)),
                style = cache.hairlineStroke,
                blendMode = ctx.glowBlend
            )

            // Luminous dewdrop highlight sparkling with treble energy
            val dropY = anchorY - leafLen * (0.35f + (i % 3) * 0.16f)
            val dropX = anchorX + (if (i % 2 == 0) 1f else -1f) * leafWid * 0.26f
            val dropR = (minDim * 0.018f * (1f + ctx.modulation.particleActivity * 0.35f)).coerceIn(3f, 14f)
            drawCachedGlowOrb(
                unitBrush = cache.unitSparkBrushes[(2 + i) % 6],
                cx = dropX,
                cy = dropY,
                rx = dropR,
                ry = dropR,
                alpha = (leafAlpha * 0.92f).coerceIn(0.10f, 0.95f),
                blendMode = ctx.glowBlend
            )
        }
    }
}

// ============================================================================
// 8. ENERGY SPECTRUM — Luminous 3D frequency mesh waves & spectral columns
// ============================================================================
private fun DrawScope.drawEnergySpectrum(
    cache: ProceduralBackdropCache,
    seed: BackdropCompositionSeed,
    ctx: ProceduralDrawContext
) {
    val w = size.width
    val h = size.height
    val angle = ctx.phase * ART_TWO_PI
    val steps = ctx.maxSteps.coerceIn(18, 32)
    val xs = cache.scratchX
    val ys = cache.scratchY
    val path = cache.path0

    // 1. Soft glowing vertical audio-reactive spectrum bars behind the mesh (moodboard row 2 col 2)
    val barCount = (12 + (ctx.complexity * 14f).toInt()).coerceIn(10, 26)
    val barSpacing = w / barCount.toFloat()
    val midY = h * (0.50f + (seed.focalY - 0.5f) * 0.14f)

    for (b in 0 until barCount) {
        val u = (b + 0.5f) / barCount.toFloat()
        val bandEnergy = when {
            u < 0.33f -> ctx.modulation.lowEnergy
            u < 0.66f -> ctx.modulation.midEnergy
            else -> ctx.modulation.highEnergy
        }
        val harmonic = 0.35f + 0.65f * absFloat(sin(u * ART_PI * (2.6f * seed.harmonicScale) + angle + seed.flowAngleOffsetRad))
        val barH = h * (0.06f + harmonic * 0.16f + bandEnergy * 0.22f + ctx.modulation.onsetStrength * 0.08f)
        val bx = b * barSpacing + barSpacing * 0.5f
        val barColor = cache.artPalette.colorAt((b / 3) + seed.colorRotation)
        val barAlpha = (ctx.alpha * (0.14f + bandEnergy * 0.28f) * ctx.glowGain).coerceIn(0.04f, 0.48f)

        drawLine(
            color = barColor.copy(alpha = barAlpha),
            start = Offset(bx, midY - barH),
            end = Offset(bx, midY + barH * 0.55f),
            strokeWidth = (barSpacing * 0.36f).coerceIn(2f, 8f),
            blendMode = ctx.glowBlend
        )
    }

    // 2. Flowing parallel frequency-mesh contour lines (silk wireframe wave look)
    val strandCount = (6 + (ctx.complexity * 7f).toInt()).coerceIn(5, 13)
    val baseAmp = h * (0.055f + ctx.config.waveAmplitude * 0.085f + ctx.modulation.waveAmplitudeBoost * 0.085f)

    for (k in 0 until strandCount) {
        val kt = k.toFloat() / max(1, strandCount - 1).toFloat()
        val yOffset = (kt - 0.5f) * h * 0.24f
        val freq = (1.15f + ctx.config.waveFrequency * 0.9f) * seed.harmonicScale
        val strandPhase = angle + kt * 1.1f + seed.flowAngleOffsetRad

        path.reset()
        for (s in 0..steps) {
            val u = s.toFloat() / steps.toFloat()
            xs[s] = u * w
            val envelope = 0.25f + 0.75f * sin(u * ART_PI)
            val y = midY + yOffset +
                sin(u * ART_TWO_PI * freq + strandPhase) * baseAmp * envelope +
                cos(u * ART_TWO_PI * (freq * 1.75f) - strandPhase * 0.65f + kt) * (baseAmp * 0.32f * envelope)
            ys[s] = y
            if (s == 0) path.moveTo(xs[s], ys[s]) else path.lineTo(xs[s], ys[s])
        }

        val strandColor = lerp(
            cache.artPalette.colorAt(seed.colorRotation),
            cache.artPalette.colorAt(2 + seed.colorRotation),
            kt
        )
        val lineAlpha = (ctx.alpha * (0.24f + sin(kt * ART_PI) * 0.42f + ctx.modulation.lightIntensityBoost * 0.20f) * ctx.glowGain)
            .coerceIn(0.06f, 0.85f)

        drawPath(
            path = path,
            color = strandColor.copy(alpha = lineAlpha),
            style = if (k == strandCount / 2) cache.mediumStroke else cache.hairlineStroke,
            blendMode = ctx.glowBlend
        )
    }
}

internal fun absFloat(v: Float): Float = if (v < 0f) -v else v
