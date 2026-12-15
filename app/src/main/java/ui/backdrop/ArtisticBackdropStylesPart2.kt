package ui.backdrop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import domain.backdrop.BackdropCompositionSeed
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// ============================================================================
// 9. CELESTIAL RINGS — Sweeping orbital light trails & orbiting stardust
// ============================================================================
internal fun DrawScope.drawCelestialRings(
    cache: ProceduralBackdropCache,
    seed: BackdropCompositionSeed,
    ctx: ProceduralDrawContext
) {
    val w = size.width
    val h = size.height
    val minDim = min(w, h)
    val cx = w * (0.38f + seed.focalX * 0.24f)
    val cy = h * (0.36f + seed.focalY * 0.26f)
    val angleDeg = ctx.phase * 360f
    val angleRad = ctx.phase * ART_TWO_PI
    val bassScale = 1f + ctx.modulation.backgroundPulse * 0.14f + ctx.modulation.geometricScaleBoost * 0.12f

    // Subtle dark portal center with warm rim halo
    val mainR = minDim * 0.34f * seed.scaleVariation * bassScale
    drawCachedGlowOrb(
        unitBrush = cache.unitRingBrushes[(2 + seed.colorRotation) % 6],
        cx = cx,
        cy = cy,
        rx = mainR * 1.28f,
        ry = mainR * 1.28f,
        alpha = (ctx.alpha * 0.44f * ctx.glowGain).coerceIn(0.06f, 0.72f),
        blendMode = ctx.glowBlend
    )

    // Nested tilted sweeping orbital light trails (inspired by moodboard row 3 col 2)
    val ringCount = (4 + (ctx.complexity * 5f).toInt()).coerceIn(4, 9)
    for (r in 0 until ringCount) {
        val rt = r.toFloat() / max(1, ringCount - 1).toFloat()
        val rx = mainR * (0.76f + rt * 0.62f)
        val ry = rx * (0.68f + (r % 3) * 0.13f)
        val tilt = (r * 24f - 36f) + sin(angleRad + r) * 8f + (if (r % 2 == 0) angleDeg * 0.15f else -angleDeg * 0.12f)
        val ringColor = cache.artPalette.colorAt(r + seed.colorRotation)
        val ringAlpha = (ctx.alpha * (0.28f + (1f - rt * 0.35f) * 0.36f + ctx.modulation.lightIntensityBoost * 0.20f) * ctx.glowGain)
            .coerceIn(0.06f, 0.84f)

        rotate(degrees = tilt, pivot = Offset(cx, cy)) {
            val topLeft = Offset(cx - rx, cy - ry)
            val ovalSize = Size(rx * 2f, ry * 2f)

            // Soft luminous full orbital loop
            drawOval(
                color = ringColor.copy(alpha = ringAlpha * 0.45f),
                topLeft = topLeft,
                size = ovalSize,
                style = cache.mediumStroke,
                blendMode = ctx.glowBlend
            )

            // Sweeping glowing comet arc racing smoothly around the ring
            val sweepStart = (angleDeg * (0.65f + (r % 3) * 0.25f) + r * 52f) % 360f
            drawArc(
                color = lerp(ringColor, Color.White, 0.42f).copy(alpha = ringAlpha),
                startAngle = sweepStart,
                sweepAngle = 110f + ctx.modulation.onsetStrength * 45f,
                useCenter = false,
                topLeft = topLeft,
                size = ovalSize,
                style = if (r % 2 == 0) cache.boldStroke else cache.fineStroke,
                blendMode = ctx.glowBlend
            )
        }
    }

    // Orbiting stardust particles energized by treble
    val dustCount = (14 + (ctx.particleFactor * 28f).toInt()).coerceIn(10, 42)
    for (i in 0 until dustCount) {
        val orbitR = mainR * (0.55f + seed.nodeDepth[i] * 1.05f)
        val theta = seed.nodePhase[i] + angleRad * (0.45f + (i % 3) * 0.22f)
        val px = cx + cos(theta) * orbitR
        val py = cy + sin(theta) * orbitR * (0.72f + seed.nodeY[i] * 0.34f)
        val sparkle = 0.5f + 0.5f * sin(angleRad * 2f + seed.nodePhase[i] * 3f)
        val r = (minDim * 0.008f * seed.nodeSize[i] * (1f + ctx.modulation.particleActivity * 0.5f)).coerceIn(2f, 15f)
        drawCachedGlowOrb(
            unitBrush = cache.unitSparkBrushes[(seed.nodeColorIdx[i] + seed.colorRotation) % 6],
            cx = px,
            cy = py,
            rx = r,
            ry = r,
            alpha = (ctx.alpha * (0.30f + sparkle * 0.55f) * ctx.glowGain).coerceIn(0.06f, 0.90f),
            blendMode = ctx.glowBlend
        )
    }
}

// ============================================================================
// 10. LOTUS BLOOM — Multi-tier translucent luminous blooming lotus petals
// ============================================================================
internal fun DrawScope.drawLotusBloom(
    cache: ProceduralBackdropCache,
    seed: BackdropCompositionSeed,
    ctx: ProceduralDrawContext
) {
    val w = size.width
    val h = size.height
    val minDim = min(w, h)
    val cx = w * (0.42f + seed.focalX * 0.16f)
    val cy = h * (0.58f + (seed.focalY - 0.5f) * 0.18f)
    val angle = ctx.phase * ART_TWO_PI
    val bloomOpen = 1f + 0.07f * sin(angle) + ctx.modulation.bloomBoost * 0.18f + ctx.modulation.backgroundPulse * 0.12f
    val path = cache.path0

    // Radiant lotus core glow (inspired by moodboard row 3 col 3)
    drawCachedGlowOrb(
        unitBrush = cache.unitGlowBrushes[(2 + seed.colorRotation) % 6],
        cx = cx,
        cy = cy - minDim * 0.06f,
        rx = minDim * 0.50f * bloomOpen,
        ry = minDim * 0.42f * bloomOpen,
        alpha = (ctx.alpha * 0.48f * ctx.glowGain).coerceIn(0.08f, 0.78f),
        blendMode = ctx.glowBlend
    )

    // 3 concentric tiers of layered translucent glowing petals fanning gracefully upward
    val tiers = if (ctx.complexity > 0.45f) 3 else 2
    for (tier in 0 until tiers) {
        val petalsInTier = when (tier) {
            0 -> (7 + (ctx.complexity * 4f).toInt()).coerceIn(7, 11)
            1 -> (5 + (ctx.complexity * 3f).toInt()).coerceIn(5, 8)
            else -> 5
        }
        val spreadDeg = when (tier) {
            0 -> 158f
            1 -> 118f
            else -> 76f
        } * (0.94f + ctx.modulation.bloomBoost * 0.09f)
        val petalLen = minDim * when (tier) {
            0 -> 0.42f
            1 -> 0.34f
            else -> 0.25f
        } * bloomOpen * seed.scaleVariation
        val petalWid = petalLen * (0.38f + tier * 0.06f)

        for (p in 0 until petalsInTier) {
            val u = if (petalsInTier <= 1) 0.5f else p.toFloat() / (petalsInTier - 1).toFloat()
            val fanDeg = (u - 0.5f) * spreadDeg + sin(angle + p * 0.6f + tier) * (2.5f + ctx.movementFactor * 3f)
            val color = lerp(
                cache.artPalette.colorAt(tier + seed.colorRotation),
                cache.artPalette.colorAt(tier + 2 + seed.colorRotation),
                u
            )
            val pAlpha = (ctx.alpha * (0.28f + tier * 0.10f) * ctx.glowGain).coerceIn(0.08f, 0.72f)

            rotate(degrees = fanDeg, pivot = Offset(cx, cy)) {
                path.reset()
                path.moveTo(cx, cy)
                path.cubicTo(
                    cx - petalWid, cy - petalLen * 0.30f,
                    cx - petalWid * 0.72f, cy - petalLen * 0.76f,
                    cx, cy - petalLen
                )
                path.cubicTo(
                    cx + petalWid * 0.72f, cy - petalLen * 0.76f,
                    cx + petalWid, cy - petalLen * 0.30f,
                    cx, cy
                )
                path.close()

                // Luminous translucent petal body
                drawPath(
                    path = path,
                    color = color.copy(alpha = pAlpha * 0.48f),
                    blendMode = ctx.glowBlend
                )
                // Glowing petal rim
                drawPath(
                    path = path,
                    color = lerp(color, Color.White, 0.45f).copy(alpha = (pAlpha * 1.15f).coerceIn(0.10f, 0.85f)),
                    style = cache.fineStroke,
                    blendMode = ctx.glowBlend
                )
                // Central luminous petal vein
                drawLine(
                    color = lerp(color, Color.White, 0.55f).copy(alpha = pAlpha * 0.75f),
                    start = Offset(cx, cy - petalLen * 0.08f),
                    end = Offset(cx, cy - petalLen * 0.84f),
                    strokeWidth = 1.5f,
                    blendMode = ctx.glowBlend
                )
            }
        }
    }

    // Floating luminous pollen sparks rising around the lotus
    val sparkCount = (10 + (ctx.particleFactor * 18f).toInt()).coerceIn(8, 28)
    for (i in 0 until sparkCount) {
        val rise = ((seed.nodeY[i] - ctx.phase * (0.4f + seed.nodeDepth[i] * 0.4f)) % 1f + 1f) % 1f
        val sx = w * (0.12f + seed.nodeX[i] * 0.76f) + sin(angle + seed.nodePhase[i]) * (minDim * 0.04f)
        val sy = h * rise
        val r = (minDim * 0.008f * seed.nodeSize[i] * (1f + ctx.modulation.particleActivity * 0.45f)).coerceIn(2f, 12f)
        drawCachedGlowOrb(
            unitBrush = cache.unitSparkBrushes[(seed.nodeColorIdx[i] + seed.colorRotation) % 6],
            cx = sx,
            cy = sy,
            rx = r,
            ry = r,
            alpha = (ctx.alpha * sin(rise * ART_PI) * 0.75f * ctx.glowGain).coerceIn(0.04f, 0.82f),
            blendMode = ctx.glowBlend
        )
    }
}

// ============================================================================
// 11. FIRE AND SMOKE — Warm flame-like curves & cool billowing smoke curls
// ============================================================================
internal fun DrawScope.drawFireAndSmoke(
    cache: ProceduralBackdropCache,
    seed: BackdropCompositionSeed,
    ctx: ProceduralDrawContext
) {
    val w = size.width
    val h = size.height
    val maxDim = max(w, h)
    val angle = ctx.phase * ART_TWO_PI
    val steps = ctx.maxSteps.coerceIn(14, 26)
    val bassLift = 1f + ctx.modulation.backgroundPulse * 0.22f + ctx.modulation.bloomBoost * 0.16f
    val path = cache.path0
    val xs = cache.scratchX
    val topYs = cache.scratchTopY

    // Cool contrasting smoke plumes on one side + warm fire plumes rising on the opposite side (moodboard row 1 col 3)
    val plumeCount = (4 + (ctx.complexity * 3f).toInt()).coerceIn(4, 7)
    for (i in 0 until plumeCount) {
        val isWarm = i % 2 == 0
        val u = i.toFloat() / max(1, plumeCount - 1).toFloat()
        val driftY = ((u - ctx.phase * (0.35f + (i % 3) * 0.12f)) % 1f + 1f) % 1f
        val baseX = if (isWarm) (0.58f + (seed.focalX - 0.5f) * 0.25f) else (0.36f - (seed.focalX - 0.5f) * 0.20f)
        val cx = w * (baseX + sin(angle + i * 1.4f + driftY * ART_PI) * 0.15f)
        val cy = h * (0.15f + driftY * 0.75f)
        val rx = maxDim * (0.24f + seed.nodeSize[i] * 0.14f) * bassLift
        val ry = rx * 1.25f
        val brushIdx = if (isWarm) 6 else 7
        val env = sin(driftY * ART_PI).coerceIn(0.18f, 1f)
        drawCachedGlowOrb(
            unitBrush = cache.unitGlowBrushes[brushIdx],
            cx = cx,
            cy = cy,
            rx = rx,
            ry = ry,
            alpha = (ctx.alpha * env * 0.44f * ctx.glowGain).coerceIn(0.05f, 0.72f),
            blendMode = if (isWarm) ctx.glowBlend else BlendMode.SrcOver
        )
    }

    // Sinuous rising flame tongues and curling smoke ribbons
    val ribbonCount = (4 + (ctx.complexity * 4f).toInt()).coerceIn(4, 8)
    for (r in 0 until ribbonCount) {
        val isFlame = r % 2 == 0
        val anchorX = w * (if (isFlame) 0.46f + (r * 0.07f) else 0.18f + (r * 0.06f))
        val swayW = w * (0.10f + ctx.config.waveAmplitude * 0.08f + ctx.modulation.waveAmplitudeBoost * 0.07f)
        val rPhase = angle + r * 1.05f + seed.flowAngleOffsetRad

        path.reset()
        for (s in 0..steps) {
            val v = s.toFloat() / steps.toFloat()
            val y = h * (1.06f - v * 1.12f)
            val x = anchorX +
                sin(v * ART_TWO_PI * (1.2f * seed.harmonicScale) - rPhase) * swayW * (0.4f + v * 0.75f) +
                cos(v * ART_TWO_PI * 2.1f + rPhase * 0.6f) * (swayW * 0.28f)
            xs[s] = x
            topYs[s] = y
            if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }

        val strokeColor = if (isFlame) cache.artPalette.warmFlame else cache.artPalette.coolMist
        val rAlpha = (ctx.alpha * (0.30f + ctx.modulation.lightIntensityBoost * 0.24f) * ctx.glowGain).coerceIn(0.06f, 0.74f)
        drawPath(
            path = path,
            color = strokeColor.copy(alpha = rAlpha * 0.55f),
            style = cache.wideGlowStroke,
            blendMode = ctx.glowBlend
        )
        drawPath(
            path = path,
            color = lerp(strokeColor, Color.White, if (isFlame) 0.45f else 0.22f).copy(alpha = rAlpha),
            style = cache.fineStroke,
            blendMode = ctx.glowBlend
        )
    }

    // Rising glowing embers synced to treble/beat
    val emberCount = (10 + (ctx.particleFactor * 20f).toInt()).coerceIn(8, 30)
    for (i in 0 until emberCount) {
        val rise = ((seed.nodeY[i] - ctx.phase * (0.55f + seed.nodeDepth[i] * 0.55f)) % 1f + 1f) % 1f
        val ex = w * (0.20f + seed.nodeX[i] * 0.65f) + sin(angle * 1.5f + seed.nodePhase[i]) * (w * 0.05f)
        val ey = h * rise
        val r = (maxDim * 0.0055f * seed.nodeSize[i] * (1f + ctx.modulation.onsetStrength * 0.5f)).coerceIn(2f, 11f)
        drawCachedGlowOrb(
            unitBrush = cache.unitGlowBrushes[6],
            cx = ex,
            cy = ey,
            rx = r,
            ry = r,
            alpha = (ctx.alpha * sin(rise * ART_PI) * 0.82f * ctx.glowGain).coerceIn(0.04f, 0.88f),
            blendMode = ctx.glowBlend
        )
    }
}

// ============================================================================
// 12. WATER REFLECTIONS — Expanding concentric ripples & glowing reflections
// ============================================================================
internal fun DrawScope.drawWaterReflections(
    cache: ProceduralBackdropCache,
    seed: BackdropCompositionSeed,
    ctx: ProceduralDrawContext
) {
    val w = size.width
    val h = size.height
    val minDim = min(w, h)
    val horizonY = h * (0.48f + (seed.focalY - 0.5f) * 0.14f)
    val focusX = w * (0.35f + seed.focalX * 0.30f)
    val angle = ctx.phase * ART_TWO_PI
    val bassRipple = 1f + ctx.modulation.backgroundPulse * 0.18f + ctx.modulation.waveAmplitudeBoost * 0.12f

    // Glowing light source reflected above and below the water plane (moodboard row 1 col 4)
    drawCachedGlowOrb(
        unitBrush = cache.unitGlowBrushes[(2 + seed.colorRotation) % 6],
        cx = focusX,
        cy = horizonY - h * 0.06f,
        rx = minDim * 0.42f * bassRipple,
        ry = minDim * 0.28f,
        alpha = (ctx.alpha * 0.48f * ctx.glowGain).coerceIn(0.06f, 0.78f),
        blendMode = ctx.glowBlend
    )
    drawCachedGlowOrb(
        unitBrush = cache.unitGlowBrushes[(0 + seed.colorRotation) % 6],
        cx = focusX,
        cy = horizonY + h * 0.16f,
        rx = minDim * 0.54f,
        ry = minDim * 0.24f,
        alpha = (ctx.alpha * 0.38f * ctx.glowGain).coerceIn(0.06f, 0.65f),
        blendMode = ctx.glowBlend
    )

    // Expanding perspective-foreshortened concentric ripples on the water surface
    val rippleCount = (5 + (ctx.complexity * 5f).toInt()).coerceIn(5, 10)
    val rippleCenterY = horizonY + h * 0.14f
    for (r in 0 until rippleCount) {
        val cycle = ((ctx.phase + r.toFloat() / rippleCount.toFloat()) % 1f + 1f) % 1f
        val env = sin(cycle * ART_PI).coerceIn(0f, 1f)
        val rx = w * (0.08f + cycle * 0.66f) * bassRipple
        val ry = rx * (0.22f + cycle * 0.08f)
        val rippleColor = lerp(cache.artPalette.colorAt(r + seed.colorRotation), cache.artPalette.highlight, 0.45f)
        val rAlpha = (ctx.alpha * env * (0.48f + ctx.modulation.lightIntensityBoost * 0.25f) * ctx.glowGain)
            .coerceIn(0.04f, 0.78f)

        drawOval(
            color = rippleColor.copy(alpha = rAlpha),
            topLeft = Offset(focusX - rx, rippleCenterY - ry),
            size = Size(rx * 2f, ry * 2f),
            style = if (cycle < 0.45f) cache.mediumStroke else cache.hairlineStroke,
            blendMode = ctx.glowBlend
        )
    }

    // Shimmering horizontal reflection streaks across the lower half
    val streakCount = (8 + (ctx.complexity * 8f).toInt()).coerceIn(8, 16)
    for (i in 0 until streakCount) {
        val t = (i + 0.5f) / streakCount.toFloat()
        val sy = horizonY + t * (h - horizonY) * 0.92f
        val sway = sin(angle * 1.5f + i * 1.1f + seed.flowAngleOffsetRad) * (w * 0.05f)
        val halfW = w * (0.08f + (1f - t) * 0.24f) * (0.8f + 0.25f * cos(angle + i))
        val sColor = lerp(cache.artPalette.highlight, cache.artPalette.colorAt(i + seed.colorRotation), 0.45f)
        val sAlpha = (ctx.alpha * (0.20f + (1f - t) * 0.28f + ctx.modulation.particleActivity * 0.18f) * ctx.glowGain)
            .coerceIn(0.04f, 0.64f)
        drawLine(
            color = sColor.copy(alpha = sAlpha),
            start = Offset(focusX + sway - halfW, sy),
            end = Offset(focusX + sway + halfW, sy),
            strokeWidth = 2.0f + (1f - t) * 2.2f,
            blendMode = ctx.glowBlend
        )
    }

    // Soft floating bokeh / water droplets in upper atmosphere (moodboard row 3 col 1)
    val bokehCount = (6 + (ctx.particleFactor * 12f).toInt()).coerceIn(5, 18)
    for (i in 0 until bokehCount) {
        val bx = w * seed.nodeX[i] + sin(angle * 0.5f + seed.nodePhase[i]) * (w * 0.03f)
        val by = h * (0.08f + seed.nodeY[i] * 0.44f)
        val br = minDim * (0.025f + seed.nodeSize[i] * 0.04f)
        drawCachedGlowOrb(
            unitBrush = cache.unitGlowBrushes[(seed.nodeColorIdx[i] + seed.colorRotation) % 6],
            cx = bx,
            cy = by,
            rx = br,
            ry = br,
            alpha = (ctx.alpha * 0.30f * ctx.glowGain).coerceIn(0.04f, 0.50f),
            blendMode = ctx.glowBlend
        )
    }
}

// ============================================================================
// 13. DREAMSCAPE — Layered misty ridges, celestial orb & drifting haze
// ============================================================================
internal fun DrawScope.drawDreamscapeStyle(
    cache: ProceduralBackdropCache,
    seed: BackdropCompositionSeed,
    ctx: ProceduralDrawContext
) {
    val w = size.width
    val h = size.height
    val minDim = min(w, h)
    val angle = ctx.phase * ART_TWO_PI
    val depth = 0.55f + ctx.config.backgroundDepth * 0.45f
    val path = cache.path0

    // Glowing sun/moon celestial orb in upper sky (inspired by moodboard row 2 col 4 & row 4 col 3)
    val orbX = w * (0.28f + seed.focalX * 0.44f)
    val orbY = h * (0.20f + seed.focalY * 0.16f)
    val orbR = minDim * (0.095f + ctx.modulation.bloomBoost * 0.025f) * seed.scaleVariation

    drawCachedGlowOrb(
        unitBrush = cache.unitGlowBrushes[(2 + seed.colorRotation) % 6],
        cx = orbX,
        cy = orbY,
        rx = orbR * 4.4f,
        ry = orbR * 4.4f,
        alpha = (ctx.alpha * 0.54f * ctx.glowGain).coerceIn(0.08f, 0.80f),
        blendMode = ctx.glowBlend
    )
    drawCircle(
        color = lerp(cache.artPalette.highlight, Color.White, 0.60f).copy(
            alpha = (ctx.alpha * 0.82f).coerceIn(0.15f, 0.92f)
        ),
        radius = orbR,
        center = Offset(orbX, orbY)
    )

    // Atmospheric parallax misty horizon silhouettes / dune waves
    val ridgeLayers = (4 + (ctx.complexity * 3f).toInt()).coerceIn(4, 7)
    val steps = ctx.maxSteps.coerceIn(14, 24)
    for (layer in 0 until ridgeLayers) {
        val lt = layer.toFloat() / max(1, ridgeLayers - 1).toFloat()
        val yBase = h * (0.44f + lt * 0.46f)
        val hillAmp = h * (0.045f + (1f - lt * 0.35f) * 0.065f) * depth
        val drift = sin(angle * (0.5f + lt * 0.3f) + layer) * (0.12f * ctx.movementFactor)

        path.reset()
        path.moveTo(0f, h)
        for (s in 0..steps) {
            val u = s.toFloat() / steps.toFloat()
            val y = yBase +
                sin((u + drift) * ART_PI * (1.8f + layer * 0.45f) * seed.harmonicScale + seed.flowAngleOffsetRad + layer) * hillAmp +
                cos((u - drift * 0.5f) * ART_PI * 3.1f + layer * 1.4f) * (hillAmp * 0.32f)
            path.lineTo(u * w, y)
        }
        path.lineTo(w, h)
        path.close()

        val layerColor = lerp(
            cache.artPalette.colorAt((layer + seed.colorRotation) % 6),
            cache.artPalette.deepVoid,
            0.22f + lt * 0.58f
        )
        drawPath(
            path = path,
            color = layerColor.copy(alpha = (ctx.alpha * (0.44f + lt * 0.36f)).coerceIn(0.12f, 0.88f))
        )

        // Soft glowing sunlit ridge rim
        if (layer < ridgeLayers - 1) {
            drawCachedGlowOrb(
                unitBrush = cache.unitGlowBrushes[(layer + seed.colorRotation) % 6],
                cx = w * (0.20f + ((layer * 0.27f + seed.focalX) % 0.65f)),
                cy = yBase,
                rx = w * 0.48f,
                ry = h * 0.11f,
                alpha = (ctx.alpha * 0.22f * ctx.glowGain).coerceIn(0.03f, 0.40f),
                blendMode = ctx.glowBlend
            )
        }
    }
}

// ============================================================================
// 14. FRACTAL FLOW — Self-similar golden-angle geometric lattices
// ============================================================================
internal fun DrawScope.drawFractalFlowStyle(
    cache: ProceduralBackdropCache,
    seed: BackdropCompositionSeed,
    ctx: ProceduralDrawContext
) {
    val w = size.width
    val h = size.height
    val minDim = min(w, h)
    val cx = w * (0.42f + seed.focalX * 0.16f)
    val cy = h * (0.42f + seed.focalY * 0.16f)
    val angle = ctx.phase * ART_TWO_PI
    val scalePulse = 1f + ctx.modulation.geometricScaleBoost * 0.18f + ctx.modulation.bloomBoost * 0.12f
    val arms = (5 + (ctx.complexity * 7f).toInt()).coerceIn(5, 12)
    val rings = (3 + (ctx.complexity * 4f).toInt()).coerceIn(3, 7)
    val path = cache.path0
    val subPath = cache.path1

    // Center harmonic bloom
    drawCachedGlowOrb(
        unitBrush = cache.unitGlowBrushes[(0 + seed.colorRotation) % 6],
        cx = cx,
        cy = cy,
        rx = minDim * 0.42f * scalePulse,
        ry = minDim * 0.42f * scalePulse,
        alpha = (ctx.alpha * 0.36f * ctx.glowGain).coerceIn(0.05f, 0.60f),
        blendMode = ctx.glowBlend
    )

    for (ring in 0 until rings) {
        val rt = (ring + 1).toFloat() / rings.toFloat()
        val ringR = minDim * (0.12f + rt * 0.46f) * scalePulse * seed.scaleVariation
        val ringColor = cache.artPalette.colorAt(ring + seed.colorRotation)
        val ringAlpha = (ctx.alpha * (0.44f - rt * 0.12f + ctx.modulation.lightIntensityBoost * 0.18f) * ctx.glowGain)
            .coerceIn(0.08f, 0.78f)
        val rotSpeed = if (ring % 2 == 0) 0.5f else -0.4f

        path.reset()
        subPath.reset()
        for (a in 0..arms) {
            val theta = (a.toFloat() / arms.toFloat()) * ART_TWO_PI + angle * rotSpeed + ring * 0.618f + seed.flowAngleOffsetRad
            val wobble = 1f + 0.18f * sin(theta * 3f + angle + ring)
            val px = cx + cos(theta) * ringR * wobble
            val py = cy + sin(theta) * ringR * wobble
            if (a == 0) path.moveTo(px, py) else path.lineTo(px, py)

            // Self-similar recursive sub-diamond at each fractal vertex
            if (a < arms) {
                val subR = ringR * 0.19f
                val subAngle = theta + angle * 0.8f
                val dx1 = cos(subAngle) * subR
                val dy1 = sin(subAngle) * subR
                val dx2 = -dy1 * 0.65f
                val dy2 = dx1 * 0.65f
                subPath.moveTo(px + dx1, py + dy1)
                subPath.lineTo(px + dx2, py + dy2)
                subPath.lineTo(px - dx1, py - dy1)
                subPath.lineTo(px - dx2, py - dy2)
                subPath.close()

                // Zero-allocation cached glowing node at alternating vertices
                if (a % 2 == 0) {
                    val nodeR = (minDim * 0.055f * (1.1f - rt * 0.35f) * scalePulse).coerceIn(6f, 40f)
                    drawCachedGlowOrb(
                        unitBrush = cache.unitSparkBrushes[(ring + seed.colorRotation) % 6],
                        cx = px,
                        cy = py,
                        rx = nodeR,
                        ry = nodeR,
                        alpha = ringAlpha * 0.68f,
                        blendMode = ctx.glowBlend
                    )
                }
            }
        }
        path.close()
        drawPath(
            path = path,
            color = lerp(ringColor, cache.artPalette.highlight, 0.40f).copy(alpha = ringAlpha),
            style = if (ring == 0) cache.mediumStroke else cache.fineStroke,
            blendMode = ctx.glowBlend
        )
        drawPath(
            path = subPath,
            color = lerp(ringColor, Color.White, 0.35f).copy(alpha = ringAlpha * 0.72f),
            style = cache.hairlineStroke,
            blendMode = ctx.glowBlend
        )
    }
}

// ============================================================================
// 15. CRYSTAL FROST — Six-fold snowflake dendrites & icy faceted prisms
// ============================================================================
internal fun DrawScope.drawCrystalFrost(
    cache: ProceduralBackdropCache,
    seed: BackdropCompositionSeed,
    ctx: ProceduralDrawContext
) {
    val w = size.width
    val h = size.height
    val minDim = min(w, h)
    val angleDeg = ctx.phase * 360f
    val angleRad = ctx.phase * ART_TWO_PI
    val path = cache.path0
    val facetPath = cache.path1

    // Cool crystalline ambient backdrop aura (moodboard row 4 col 4)
    drawCachedGlowOrb(
        unitBrush = cache.unitGlowBrushes[7],
        cx = w * seed.focalX,
        cy = h * seed.focalY,
        rx = minDim * 0.66f,
        ry = minDim * 0.66f,
        alpha = (ctx.alpha * 0.42f * ctx.glowGain).coerceIn(0.06f, 0.68f),
        blendMode = ctx.glowBlend
    )

    val crystalCount = (3 + (ctx.complexity * 3f).toInt()).coerceIn(3, 6)
    val branchTiers = if (ctx.complexity > 0.50f) 3 else 2

    for (c in 0 until crystalCount) {
        val cx = w * (0.16f + seed.nodeX[c] * 0.68f) + sin(angleRad * 0.5f + c) * (minDim * 0.03f * ctx.movementFactor)
        val cy = h * (0.16f + seed.nodeY[c] * 0.68f) + cos(angleRad * 0.4f + c) * (minDim * 0.03f * ctx.movementFactor)
        val radius = minDim * (0.15f + seed.nodeSize[c] * 0.14f) * (1f + ctx.modulation.geometricScaleBoost * 0.12f)
        val rot = (if (c % 2 == 0) 1f else -1f) * angleDeg * 0.14f + c * 30f
        val iceColor = lerp(cache.artPalette.coolMist, cache.artPalette.colorAt(c + seed.colorRotation), 0.45f)
        val brightIce = lerp(iceColor, Color.White, 0.62f)
        val cAlpha = (ctx.alpha * (0.34f + seed.nodeDepth[c] * 0.36f) * ctx.glowGain).coerceIn(0.08f, 0.86f)

        rotate(degrees = rot, pivot = Offset(cx, cy)) {
            path.reset()
            facetPath.reset()

            // Hexagonal icy core facet
            val coreR = radius * 0.24f
            for (k in 0 until 6) {
                val theta = (k / 6f) * ART_TWO_PI
                val fx = cx + cos(theta) * coreR
                val fy = cy + sin(theta) * coreR
                if (k == 0) facetPath.moveTo(fx, fy) else facetPath.lineTo(fx, fy)
            }
            facetPath.close()

            // Six symmetrical crystalline snowflake dendrite arms + V-branches
            for (arm in 0 until 6) {
                val theta = (arm / 6f) * ART_TWO_PI
                val cosT = cos(theta)
                val sinT = sin(theta)
                val tipX = cx + cosT * radius
                val tipY = cy + sinT * radius

                path.moveTo(cx, cy)
                path.lineTo(tipX, tipY)

                for (b in 1..branchTiers) {
                    val bt = 0.36f + b * (0.50f / branchTiers.toFloat())
                    val bx = cx + cosT * (radius * bt)
                    val by = cy + sinT * (radius * bt)
                    val bLen = radius * (0.34f - bt * 0.20f)

                    val leftAngle = theta - 0.92f
                    val rightAngle = theta + 0.92f
                    path.moveTo(bx, by)
                    path.lineTo(bx + cos(leftAngle) * bLen, by + sin(leftAngle) * bLen)
                    path.moveTo(bx, by)
                    path.lineTo(bx + cos(rightAngle) * bLen, by + sin(rightAngle) * bLen)
                }
            }

            drawPath(
                path = facetPath,
                color = iceColor.copy(alpha = cAlpha * 0.28f),
                blendMode = ctx.glowBlend
            )
            drawPath(
                path = facetPath,
                color = brightIce.copy(alpha = cAlpha * 0.85f),
                style = cache.fineStroke,
                blendMode = ctx.glowBlend
            )
            drawPath(
                path = path,
                color = iceColor.copy(alpha = cAlpha * 0.35f),
                style = cache.boldStroke,
                blendMode = ctx.glowBlend
            )
            drawPath(
                path = path,
                color = brightIce.copy(alpha = cAlpha),
                style = cache.hairlineStroke,
                blendMode = ctx.glowBlend
            )
        }
    }

    // Crisp diamond frost glints driven by high-frequency sparkle
    val glintCount = (10 + (ctx.particleFactor * 22f).toInt()).coerceIn(8, 32)
    for (i in 0 until glintCount) {
        val gx = w * seed.nodeX[i]
        val gy = h * seed.nodeY[i]
        val glint = 0.35f + 0.65f * sin(angleRad * 2f + seed.nodePhase[i] * 3f)
        val r = (minDim * 0.008f * seed.nodeSize[i] * (1f + ctx.modulation.particleActivity * 0.55f)).coerceIn(2f, 13f)
        drawCachedGlowOrb(
            unitBrush = cache.unitSparkBrushes[(i + seed.colorRotation) % 6],
            cx = gx,
            cy = gy,
            rx = r,
            ry = r,
            alpha = (ctx.alpha * glint * 0.82f * ctx.glowGain).coerceIn(0.05f, 0.92f),
            blendMode = ctx.glowBlend
        )
    }
}

// ============================================================================
// 16. MUSICAL FLOW — Luminous 5-line melody staff ribbons & glowing notes
// ============================================================================
internal fun DrawScope.drawMusicalFlow(
    cache: ProceduralBackdropCache,
    seed: BackdropCompositionSeed,
    ctx: ProceduralDrawContext
) {
    val w = size.width
    val h = size.height
    val minDim = min(w, h)
    val angle = ctx.phase * ART_TWO_PI
    val steps = ctx.maxSteps.coerceIn(18, 30)
    val xs = cache.scratchX
    val ys = cache.scratchY
    val path = cache.path0

    val centerY = h * (0.48f + (seed.focalY - 0.5f) * 0.16f)
    val swayAmp = h * (0.075f + ctx.config.waveAmplitude * 0.07f + ctx.modulation.waveAmplitudeBoost * 0.065f)
    val staffSpacing = minDim * 0.026f
    val freq = 1.05f * seed.harmonicScale

    // Luminous nebula wash behind the flowing musical staff (moodboard row 4 col 2)
    drawCachedGlowOrb(
        unitBrush = cache.unitGlowBrushes[(0 + seed.colorRotation) % 6],
        cx = w * 0.32f,
        cy = centerY - h * 0.06f,
        rx = minDim * 0.58f * (1f + ctx.modulation.backgroundPulse * 0.14f),
        ry = minDim * 0.36f,
        alpha = (ctx.alpha * 0.42f * ctx.glowGain).coerceIn(0.06f, 0.70f),
        blendMode = ctx.glowBlend
    )
    drawCachedGlowOrb(
        unitBrush = cache.unitGlowBrushes[(1 + seed.colorRotation) % 6],
        cx = w * 0.74f,
        cy = centerY + h * 0.05f,
        rx = minDim * 0.52f,
        ry = minDim * 0.34f,
        alpha = (ctx.alpha * 0.38f * ctx.glowGain).coerceIn(0.06f, 0.65f),
        blendMode = ctx.glowBlend
    )

    // Precompute flowing melody spine into scratch arrays once
    for (s in 0..steps) {
        val u = s.toFloat() / steps.toFloat()
        xs[s] = -w * 0.03f + u * (w * 1.06f)
        ys[s] = centerY +
            (u - 0.5f) * (-h * 0.18f) +
            sin(u * ART_TWO_PI * freq + angle + seed.flowAngleOffsetRad) * swayAmp +
            cos(u * ART_TWO_PI * (freq * 0.6f) - angle * 0.5f) * (swayAmp * 0.35f)
    }

    // Draw 5 sweeping luminous staff lines
    val staffColor = lerp(cache.artPalette.colorAt(2 + seed.colorRotation), Color.White, 0.30f)
    val staffAlpha = (ctx.alpha * (0.34f + ctx.modulation.lightIntensityBoost * 0.24f) * ctx.glowGain).coerceIn(0.08f, 0.76f)
    for (line in -2..2) {
        val offset = line * staffSpacing
        path.reset()
        for (s in 0..steps) {
            val u = s.toFloat() / steps.toFloat()
            val spread = 0.85f + 0.30f * sin(u * ART_PI + angle * 0.5f)
            val ly = ys[s] + offset * spread
            if (s == 0) path.moveTo(xs[s], ly) else path.lineTo(xs[s], ly)
        }
        drawPath(
            path = path,
            color = staffColor.copy(alpha = staffAlpha * (if (line == 0) 1f else 0.72f)),
            style = if (line == 0) cache.fineStroke else cache.hairlineStroke,
            blendMode = ctx.glowBlend
        )
    }

    // Draw graceful procedural glowing musical notes gliding continuously along the staff
    val noteCount = (4 + (ctx.complexity * 4f).toInt()).coerceIn(4, 8)
    val noteColor = lerp(cache.artPalette.highlight, cache.artPalette.warmFlame, 0.38f)
    val noteHeadRx = (minDim * 0.022f).coerceIn(5f, 15f)
    val noteHeadRy = noteHeadRx * 0.72f
    val stemH = noteHeadRx * 4.2f

    for (n in 0 until noteCount) {
        val u = ((n.toFloat() / noteCount.toFloat() + ctx.phase * 0.38f) % 1f + 1f) % 1f
        val env = sin(u * ART_PI).coerceIn(0f, 1f)
        if (env < 0.08f) continue

        val nx = w * u
        val spineY = centerY +
            (u - 0.5f) * (-h * 0.18f) +
            sin(u * ART_TWO_PI * freq + angle + seed.flowAngleOffsetRad) * swayAmp +
            cos(u * ART_TWO_PI * (freq * 0.6f) - angle * 0.5f) * (swayAmp * 0.35f)
        val pitchStep = ((n * 3 + seed.colorRotation) % 5 - 2) * (staffSpacing * 0.85f)
        val ny = spineY + pitchStep
        val beatBounce = 1f + ctx.modulation.onsetStrength * 0.20f
        val nAlpha = (ctx.alpha * env * (0.62f + ctx.modulation.lightIntensityBoost * 0.25f) * ctx.glowGain)
            .coerceIn(0.08f, 0.94f)

        // Soft aura halo around each musical note
        drawCachedGlowOrb(
            unitBrush = cache.unitSparkBrushes[(2 + n) % 6],
            cx = nx,
            cy = ny - stemH * 0.3f,
            rx = noteHeadRx * 3.0f * beatBounce,
            ry = noteHeadRx * 3.0f * beatBounce,
            alpha = nAlpha * 0.42f,
            blendMode = ctx.glowBlend
        )

        // Beamed pair for even notes, elegant single eighth-note for odd notes
        val isBeamedPair = n % 2 == 0
        val headColor = lerp(noteColor, Color.White, 0.25f).copy(alpha = nAlpha)

        rotate(degrees = -18f, pivot = Offset(nx, ny)) {
            drawOval(
                color = headColor,
                topLeft = Offset(nx - noteHeadRx, ny - noteHeadRy),
                size = Size(noteHeadRx * 2f, noteHeadRy * 2f),
                blendMode = ctx.glowBlend
            )
        }
        val stemX = nx + noteHeadRx * 0.82f
        val stemTopY = ny - stemH * beatBounce
        drawLine(
            color = headColor,
            start = Offset(stemX, ny),
            end = Offset(stemX, stemTopY),
            strokeWidth = 2.4f,
            blendMode = ctx.glowBlend
        )

        if (isBeamedPair) {
            val nx2 = nx + noteHeadRx * 3.0f
            val ny2 = ny - staffSpacing * 0.55f
            val stemX2 = nx2 + noteHeadRx * 0.82f
            val stemTopY2 = ny2 - stemH * beatBounce
            rotate(degrees = -18f, pivot = Offset(nx2, ny2)) {
                drawOval(
                    color = headColor,
                    topLeft = Offset(nx2 - noteHeadRx, ny2 - noteHeadRy),
                    size = Size(noteHeadRx * 2f, noteHeadRy * 2f),
                    blendMode = ctx.glowBlend
                )
            }
            drawLine(
                color = headColor,
                start = Offset(stemX2, ny2),
                end = Offset(stemX2, stemTopY2),
                strokeWidth = 2.4f,
                blendMode = ctx.glowBlend
            )
            // Connecting melodic beam
            drawLine(
                color = headColor,
                start = Offset(stemX, stemTopY),
                end = Offset(stemX2, stemTopY2),
                strokeWidth = 4.2f,
                blendMode = ctx.glowBlend
            )
        } else {
            // Flowing eighth-note flag
            path.reset()
            path.moveTo(stemX, stemTopY)
            path.quadraticTo(
                stemX + noteHeadRx * 2.1f, stemTopY + stemH * 0.25f,
                stemX + noteHeadRx * 1.4f, stemTopY + stemH * 0.55f
            )
            drawPath(
                path = path,
                color = headColor,
                style = cache.mediumStroke,
                blendMode = ctx.glowBlend
            )
        }
    }

    // Harmonic melody sparkles drifting along the ribbon
    val sparkCount = (8 + (ctx.particleFactor * 16f).toInt()).coerceIn(6, 24)
    for (i in 0 until sparkCount) {
        val sx = w * seed.nodeX[i]
        val sy = h * (0.20f + seed.nodeY[i] * 0.60f) + sin(angle + seed.nodePhase[i]) * (minDim * 0.03f)
        val r = (minDim * 0.007f * seed.nodeSize[i] * (1f + ctx.modulation.particleActivity * 0.45f)).coerceIn(2f, 11f)
        drawCachedGlowOrb(
            unitBrush = cache.unitSparkBrushes[(seed.nodeColorIdx[i] + seed.colorRotation) % 6],
            cx = sx,
            cy = sy,
            rx = r,
            ry = r,
            alpha = (ctx.alpha * 0.68f * ctx.glowGain).coerceIn(0.05f, 0.85f),
            blendMode = ctx.glowBlend
        )
    }
}
