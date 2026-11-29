package ui.pet

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import domain.pet.MayurBonePose
import domain.pet.MayurCostume
import domain.pet.ProjectedPoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * 3D skeletal wearable renderer for MAYUR's earned wardrobe cosmetics:
 * - Outfits attached to torso, chest, back, and wing bone anchors
 * - Headphones attached to 3D head-arch segments and left/right earcup bone anchors
 * - Sunglasses attached to 3D left/right eye and temple bone anchors with 360° perspective culling
 *
 * Uses caller-supplied [scratchPath] to avoid per-frame Path allocations.
 */
object Mayur3DCosmeticDrawer {

    private val CHEST_WAVEFORM_BAR_HEIGHTS = floatArrayOf(0.42f, 0.78f, 1.0f, 0.74f, 0.46f)

    data class OutfitPalette(
        val topColor: Color,
        val midColor: Color,
        val bottomColor: Color,
        val trimColor: Color,
        val secondaryTrim: Color,
        val hoodColor: Color,
        val cuffColor: Color,
        val waveformColor: Color,
        val isHoodie: Boolean = false,
        val isKurta: Boolean = false,
        val isPajama: Boolean = false,
        val isTuxedo: Boolean = false,
        val isRoyal: Boolean = false,
        val isCape: Boolean = false
    )

    fun resolveOutfitPalette(outfitId: String?): OutfitPalette? = when (outfitId) {
        null -> null
        "outfit_cute_hoodie" -> OutfitPalette(
            topColor = Color(0xFF009688),
            midColor = Color(0xFF00796B),
            bottomColor = Color(0xFF004D40),
            trimColor = Color(0xFFFFE082),
            secondaryTrim = Color(0xFFB2DFDB),
            hoodColor = Color(0xFF00897B),
            cuffColor = Color(0xFF00695C),
            waveformColor = Color(0xFFFFF59D),
            isHoodie = true
        )
        "outfit_night_pajama" -> OutfitPalette(
            topColor = Color(0xFF283593),
            midColor = Color(0xFF1A237E),
            bottomColor = Color(0xFF101652),
            trimColor = Color(0xFFFFE082),
            secondaryTrim = Color(0xFF9FA8DA),
            hoodColor = Color(0xFF1E2978),
            cuffColor = Color(0xFF1A237E),
            waveformColor = Color(0xFFFFF176),
            isPajama = true
        )
        "outfit_traditional_indian" -> OutfitPalette(
            topColor = Color(0xFFC2185B),
            midColor = Color(0xFF9C1148),
            bottomColor = Color(0xFF6A0B32),
            trimColor = Color(0xFFFFD54F),
            secondaryTrim = Color(0xFFFF8A65),
            hoodColor = Color(0xFF880E4F),
            cuffColor = Color(0xFF8E1042),
            waveformColor = Color(0xFFFFE082),
            isKurta = true
        )
        "outfit_festival" -> OutfitPalette(
            topColor = Color(0xFFF57C00),
            midColor = Color(0xFFE65100),
            bottomColor = Color(0xFFAD1457),
            trimColor = Color(0xFFFFE066),
            secondaryTrim = Color(0xFFFFCA28),
            hoodColor = Color(0xFFD84315),
            cuffColor = Color(0xFFBF360C),
            waveformColor = Color(0xFFFFF59D),
            isKurta = true
        )
        "outfit_music_performer" -> OutfitPalette(
            topColor = Color(0xFF4527A0),
            midColor = Color(0xFF24135F),
            bottomColor = Color(0xFF120836),
            trimColor = Color(0xFF00E5FF),
            secondaryTrim = Color(0xFFE040FB),
            hoodColor = Color(0xFF2E1675),
            cuffColor = Color(0xFF1F0E54),
            waveformColor = Color(0xFF00F0FF),
            isTuxedo = true
        )
        "outfit_peacock_aura" -> OutfitPalette(
            topColor = Color(0xFF00796B),
            midColor = Color(0xFF004D40),
            bottomColor = Color(0xFF062C3D),
            trimColor = Color(0xFF00E5C3),
            secondaryTrim = Color(0xFFFFD54F),
            hoodColor = Color(0xFF00695C),
            cuffColor = Color(0xFF004D40),
            waveformColor = Color(0xFF64FFDA),
            isCape = true
        )
        "outfit_special_achievement" -> OutfitPalette(
            topColor = Color(0xFF1C2333),
            midColor = Color(0xFF0D111A),
            bottomColor = Color(0xFF05070C),
            trimColor = Color(0xFFFFE082),
            secondaryTrim = Color(0xFF00E5FF),
            hoodColor = Color(0xFF131826),
            cuffColor = Color(0xFF0D111A),
            waveformColor = Color(0xFFFFE082),
            isTuxedo = true,
            isRoyal = true
        )
        "outfit_royal_golden" -> OutfitPalette(
            topColor = Color(0xFFE6AC00),
            midColor = Color(0xFFB87F00),
            bottomColor = Color(0xFF6E4700),
            trimColor = Color(0xFFFFF59D),
            secondaryTrim = Color(0xFF0D47A1),
            hoodColor = Color(0xFF0D47A1),
            cuffColor = Color(0xFFA67100),
            waveformColor = Color(0xFFFFF9C4),
            isRoyal = true,
            isCape = true
        )
        else -> OutfitPalette( // Classic Peacock Outfit (default MAYUR signature matte-black & gold jacket)
            topColor = Color(0xFF242938),
            midColor = Color(0xFF10131C),
            bottomColor = Color(0xFF080A10),
            trimColor = Color(0xFFFFCA3A),
            secondaryTrim = Color(0xFFFFD54F),
            hoodColor = Color(0xFF1A1E2B),
            cuffColor = Color(0xFF151924),
            waveformColor = Color(0xFFFFE066)
        )
    }

    /**
     * Renders the 3D torso body sphere + equipped wearable outfit (or clean plush body when unequipped).
     */
    fun drawTorsoWithOutfit(
        scope: DrawScope,
        scratchPath: Path,
        center: ProjectedPoint,
        chestEmblem: ProjectedPoint,
        backHood: ProjectedPoint,
        torsoForwardZ: Float,
        torsoRightX: Float,
        pose: MayurBonePose,
        costume: MayurCostume,
        outfitId: String?
    ) = with(scope) {
        val rX = center.scale * 0.42f
        val rY = center.scale * 0.44f

        // 1. Fluffy royal-blue body base sphere (always preserved beneath garments)
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF288CFF),
                    Color(0xFF0E4FB5),
                    Color(0xFF07235C)
                ),
                center = Offset(center.sx - rX * 0.24f, center.sy - rY * 0.26f),
                radius = maxOf(rX, rY) * 1.18f
            ),
            topLeft = Offset(center.sx - rX, center.sy - rY),
            size = Size(rX * 2f, rY * 2f)
        )

        val palette = resolveOutfitPalette(outfitId)
        val trimStroke = (center.scale * 0.026f).coerceAtLeast(1.4f)

        // When no outfit is equipped, show cute fluffy cream belly patch and return cleanly
        if (palette == null) {
            if (torsoForwardZ > -0.15f) {
                val frontVis = ((torsoForwardZ + 0.15f) / 0.45f).coerceIn(0f, 1f)
                val widthScale = torsoForwardZ.coerceIn(0.20f, 1f)
                val bellyW = rX * 1.12f * widthScale
                val bellyH = rY * 1.32f
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFFFAF0).copy(alpha = frontVis),
                            Color(0xFFF3E2C7).copy(alpha = frontVis * 0.92f)
                        ),
                        center = Offset(chestEmblem.sx, center.sy + rY * 0.05f),
                        radius = maxOf(bellyW, bellyH) * 0.72f
                    ),
                    topLeft = Offset(chestEmblem.sx - bellyW * 0.5f, center.sy - bellyH * 0.46f),
                    size = Size(bellyW, bellyH)
                )
            }
            return@with
        }

        // 2. Sculpted 3D Garment Shell fitted snugly around torso
        val jacketTop = center.sy - rY * 0.62f
        val jacketH = if (palette.isKurta || palette.isRoyal) rY * 1.56f else rY * 1.48f
        val jacketW = rX * 2.04f
        val jacketTopLeft = Offset(center.sx - jacketW * 0.5f, jacketTop)
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(palette.topColor, palette.midColor, palette.bottomColor),
                start = Offset(center.sx - rX, jacketTop),
                end = Offset(center.sx + rX, jacketTop + jacketH)
            ),
            topLeft = jacketTopLeft,
            size = Size(jacketW, jacketH),
            cornerRadius = CornerRadius(rX * 0.72f, rY * 0.68f)
        )

        // Bottom hem trim wrapping around the 3D silhouette
        drawArc(
            color = palette.trimColor,
            startAngle = 14f,
            sweepAngle = 152f,
            useCenter = false,
            topLeft = Offset(center.sx - jacketW * 0.47f, jacketTop + jacketH * 0.42f),
            size = Size(jacketW * 0.94f, jacketH * 0.56f),
            style = Stroke(width = trimStroke, cap = StrokeCap.Round)
        )

        // 3. Front-facing outfit tailoring details
        if (torsoForwardZ > -0.18f) {
            val frontVis = ((torsoForwardZ + 0.18f) / 0.45f).coerceIn(0f, 1f)
            val widthScale = torsoForwardZ.coerceIn(0.18f, 1f)
            val cx = chestEmblem.sx
            val chestY = center.sy - rY * 0.36f
            val creamW = rX * 0.68f * widthScale
            val creamH = rY * 0.56f

            // Soft cream-white fluffy chest opening
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFFAF0).copy(alpha = frontVis),
                        Color(0xFFF3E2C7).copy(alpha = frontVis)
                    ),
                    center = Offset(cx, chestY - creamH * 0.1f),
                    radius = maxOf(creamW, creamH) * 0.85f
                ),
                topLeft = Offset(cx - creamW * 0.5f, chestY - creamH * 0.45f),
                size = Size(creamW, creamH)
            )

            // V-collar / Zari / Tuxedo lapel piping
            scratchPath.reset()
            scratchPath.moveTo(cx - creamW * 0.55f, chestY - creamH * 0.32f)
            scratchPath.lineTo(cx, chestY + creamH * 0.52f)
            scratchPath.lineTo(cx + creamW * 0.55f, chestY - creamH * 0.32f)
            drawPath(
                path = scratchPath,
                color = palette.trimColor.copy(alpha = frontVis),
                style = Stroke(
                    width = if (palette.isRoyal || palette.isTuxedo) trimStroke * 1.35f else trimStroke,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )

            // Outfit-specific iconic front accents
            when {
                palette.isHoodie -> {
                    // Cozy hoodie drawstrings + kangaroo pocket curve
                    val stringTopY = chestY + creamH * 0.15f
                    val stringLen = rY * 0.42f
                    drawLine(
                        color = palette.secondaryTrim.copy(alpha = frontVis),
                        start = Offset(cx - creamW * 0.24f, stringTopY),
                        end = Offset(cx - creamW * 0.28f, stringTopY + stringLen),
                        strokeWidth = trimStroke * 0.7f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = palette.secondaryTrim.copy(alpha = frontVis),
                        start = Offset(cx + creamW * 0.24f, stringTopY),
                        end = Offset(cx + creamW * 0.28f, stringTopY + stringLen),
                        strokeWidth = trimStroke * 0.7f,
                        cap = StrokeCap.Round
                    )
                    drawCircle(palette.trimColor.copy(alpha = frontVis), radius = trimStroke * 0.65f, center = Offset(cx - creamW * 0.28f, stringTopY + stringLen))
                    drawCircle(palette.trimColor.copy(alpha = frontVis), radius = trimStroke * 0.65f, center = Offset(cx + creamW * 0.28f, stringTopY + stringLen))
                    // Kangaroo front pocket
                    val pocketW = rX * 1.1f * widthScale
                    val pocketH = rY * 0.38f
                    drawRoundRect(
                        color = palette.bottomColor.copy(alpha = 0.65f * frontVis),
                        topLeft = Offset(cx - pocketW * 0.5f, chestEmblem.sy + rY * 0.22f),
                        size = Size(pocketW, pocketH),
                        cornerRadius = CornerRadius(pocketH * 0.38f, pocketH * 0.38f)
                    )
                }
                palette.isPajama -> {
                    // Starry night pajama buttons & tiny stitched stars
                    val btnX = cx
                    for (b in 0..2) {
                        val by = chestEmblem.sy + rY * (0.04f + b * 0.22f)
                        drawCircle(palette.trimColor.copy(alpha = frontVis), radius = (center.scale * 0.026f).coerceAtLeast(1.4f), center = Offset(btnX, by))
                    }
                    // Tiny crescent/star accents on pajama chest
                    drawCircle(Color(0xFFFFF59D).copy(alpha = 0.85f * frontVis), radius = (center.scale * 0.022f).coerceAtLeast(1.2f), center = Offset(cx - rX * 0.38f * widthScale, chestEmblem.sy + rY * 0.14f))
                    drawCircle(Color(0xFFFFE082).copy(alpha = 0.78f * frontVis), radius = (center.scale * 0.018f).coerceAtLeast(1.0f), center = Offset(cx + rX * 0.40f * widthScale, chestEmblem.sy + rY * 0.32f))
                }
                palette.isKurta -> {
                    // Traditional Indian zari central placket & jewel buttons
                    val placketTop = chestY + creamH * 0.45f
                    val placketBot = chestEmblem.sy + rY * 0.56f
                    drawLine(
                        color = palette.trimColor.copy(alpha = frontVis),
                        start = Offset(cx, placketTop),
                        end = Offset(cx, placketBot),
                        strokeWidth = trimStroke * 1.15f,
                        cap = StrokeCap.Round
                    )
                    for (b in 0..2) {
                        val by = placketTop + (placketBot - placketTop) * (0.22f + b * 0.30f)
                        drawCircle(
                            color = palette.secondaryTrim.copy(alpha = frontVis),
                            radius = (center.scale * 0.026f).coerceAtLeast(1.5f),
                            center = Offset(cx, by)
                        )
                    }
                }
                palette.isRoyal -> {
                    // Royal sapphire-and-gold chest medallion + music-reactive golden waveform
                    if (torsoForwardZ > 0.08f) {
                        val emAlpha = ((torsoForwardZ - 0.08f) / 0.35f).coerceIn(0f, 1f)
                        drawCircle(
                            color = palette.secondaryTrim.copy(alpha = emAlpha),
                            radius = (center.scale * 0.075f).coerceAtLeast(3.2f),
                            center = Offset(cx, chestY + creamH * 0.50f)
                        )
                        drawCircle(
                            color = palette.trimColor.copy(alpha = emAlpha),
                            radius = (center.scale * 0.075f).coerceAtLeast(3.2f),
                            center = Offset(cx, chestY + creamH * 0.50f),
                            style = Stroke(width = trimStroke * 0.85f)
                        )
                    }
                }
            }

            // Music-reactive Chest Waveform Emblem (shown on jacket, performer tuxedo, royal, and cape outfits)
            if (torsoForwardZ > 0.08f && !palette.isPajama && !palette.isKurta) {
                val emAlpha = ((torsoForwardZ - 0.08f) / 0.35f).coerceIn(0f, 1f)
                val emScaleX = torsoForwardZ.coerceIn(0.25f, 1f)
                val emY = chestEmblem.sy + rY * (if (palette.isRoyal) 0.24f else 0.14f)
                val glowRadius = center.scale * (0.19f + pose.waveformGlow * 0.08f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            palette.waveformColor.copy(alpha = 0.44f * pose.waveformGlow * emAlpha),
                            Color.Transparent
                        ),
                        center = Offset(chestEmblem.sx, emY),
                        radius = glowRadius
                    ),
                    radius = glowRadius,
                    center = Offset(chestEmblem.sx, emY)
                )

                val barSpacing = center.scale * 0.052f * emScaleX
                val barWidth = (center.scale * 0.025f * emScaleX).coerceAtLeast(1.3f)
                val baseBarMaxH = center.scale * (0.14f + pose.audioAmplitude * 0.06f + pose.beatPulse * 0.05f)

                for (b in CHEST_WAVEFORM_BAR_HEIGHTS.indices) {
                    val dynamicFactor = if (pose.isDancing) {
                        0.72f + 0.42f * abs(sin(pose.elapsedTimeSec * 9f + b * 1.15f)) * (0.5f + pose.audioAmplitude)
                    } else {
                        0.85f + 0.15f * sin(pose.elapsedTimeSec * 2.5f + b * 0.8f)
                    }
                    val halfH = baseBarMaxH * CHEST_WAVEFORM_BAR_HEIGHTS[b] * dynamicFactor * 0.5f
                    val bx = chestEmblem.sx + (b - 2) * barSpacing
                    drawLine(
                        color = palette.waveformColor.copy(alpha = (0.72f + pose.waveformGlow * 0.28f) * emAlpha),
                        start = Offset(bx, emY - halfH),
                        end = Offset(bx, emY + halfH),
                        strokeWidth = barWidth,
                        cap = StrokeCap.Round
                    )
                }
            }
        }

        // 4. Back-facing outfit sculpture (hood / royal cape / festive back motif)
        if (torsoForwardZ < 0.25f) {
            val backVis = ((0.25f - torsoForwardZ) / 0.55f).coerceIn(0f, 1f)
            val hoodW = rX * (if (palette.isCape) 1.52f else 1.28f)
            val hoodH = rY * (if (palette.isCape) 1.05f else 0.66f)
            scratchPath.reset()
            scratchPath.moveTo(backHood.sx - hoodW * 0.5f, backHood.sy - hoodH * 0.35f)
            scratchPath.quadraticTo(backHood.sx, backHood.sy + hoodH * 0.72f, backHood.sx + hoodW * 0.5f, backHood.sy - hoodH * 0.35f)
            scratchPath.quadraticTo(backHood.sx, backHood.sy - hoodH * 0.05f, backHood.sx - hoodW * 0.5f, backHood.sy - hoodH * 0.35f)
            scratchPath.close()
            drawPath(scratchPath, palette.hoodColor.copy(alpha = backVis))
            drawPath(
                scratchPath,
                palette.trimColor.copy(alpha = 0.92f * backVis),
                style = Stroke(width = trimStroke, join = StrokeJoin.Round)
            )
            if (torsoForwardZ < -0.25f) {
                val chevY = center.sy + rY * 0.14f
                drawLine(
                    color = palette.trimColor.copy(alpha = 0.75f * backVis),
                    start = Offset(backHood.sx - rX * 0.28f, chevY),
                    end = Offset(backHood.sx + rX * 0.28f, chevY),
                    strokeWidth = trimStroke * 0.85f,
                    cap = StrokeCap.Round
                )
            }
        }

        // Festival Dussehra saffron-gold sash across outfit
        if (costume == MayurCostume.FESTIVAL_DUSSEHRA && torsoForwardZ > 0f) {
            drawLine(
                color = Color(0xFFFF7043).copy(alpha = 0.85f),
                start = Offset(center.sx - rX * 0.55f, center.sy - rY * 0.45f),
                end = Offset(center.sx + rX * 0.48f, center.sy + rY * 0.42f),
                strokeWidth = (center.scale * 0.06f).coerceAtLeast(2.4f),
                cap = StrokeCap.Round
            )
        }

        // Side-silhouette metallic rim highlight
        val rimOffsetX = torsoRightX * rX * 0.05f
        drawOval(
            color = palette.trimColor.copy(alpha = 0.22f),
            topLeft = Offset(center.sx - rX + rimOffsetX, center.sy - rY),
            size = Size(rX * 2f, rY * 2f),
            style = Stroke(width = (center.scale * 0.015f).coerceAtLeast(1f))
        )
    }

    /**
     * Renders an articulated 3D wing with sleeve cuff matched to the equipped outfit (or bare feather wing if unequipped).
     */
    fun drawArticulatedWingWithOutfit(
        scope: DrawScope,
        shoulder: ProjectedPoint,
        tip: ProjectedPoint,
        sideSign: Float,
        outfitId: String?
    ) = with(scope) {
        val dx = tip.sx - shoulder.sx
        val dy = tip.sy - shoulder.sy
        val len = hypot(dx, dy).coerceAtLeast(8f)
        val angleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        val wingW = (shoulder.scale * 0.22f).coerceAtLeast(5f)
        val palette = resolveOutfitPalette(outfitId)

        rotate(degrees = angleDeg - 90f, pivot = Offset(shoulder.sx, shoulder.sy)) {
            if (palette != null) {
                drawRoundRect(
                    color = palette.cuffColor,
                    topLeft = Offset(shoulder.sx - wingW * 0.56f, shoulder.sy - wingW * 0.25f),
                    size = Size(wingW * 1.12f, len * 0.48f),
                    cornerRadius = CornerRadius(wingW * 0.45f, wingW * 0.45f)
                )
                drawLine(
                    color = palette.trimColor,
                    start = Offset(shoulder.sx - wingW * 0.48f, shoulder.sy + len * 0.20f),
                    end = Offset(shoulder.sx + wingW * 0.48f, shoulder.sy + len * 0.20f),
                    strokeWidth = (shoulder.scale * 0.022f).coerceAtLeast(1.2f),
                    cap = StrokeCap.Round
                )
            }

            // Fluffy royal-blue to turquoise wing feathers
            drawOval(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF1D7AF2), Color(0xFF0A43A8), Color(0xFF00C4CC)),
                    startY = shoulder.sy + len * (if (palette != null) 0.16f else 0.0f),
                    endY = shoulder.sy + len * 1.15f
                ),
                topLeft = Offset(shoulder.sx - wingW * 0.46f, shoulder.sy + len * (if (palette != null) 0.18f else 0.02f)),
                size = Size(wingW * 0.92f, len * (if (palette != null) 0.92f else 1.08f))
            )
            drawCircle(
                color = Color(0x994DD0E1),
                radius = wingW * 0.22f,
                center = Offset(shoulder.sx + sideSign * wingW * 0.08f, shoulder.sy + len * 0.96f)
            )
        }
    }

    // -------------------------------------------------------------------------
    // 2. HEAD-LOCKED 3D HEADPHONES
    // -------------------------------------------------------------------------

    data class HeadphonePalette(
        val bandColor: Color,
        val bandRailColor: Color,
        val cushionColor: Color,
        val bevelTop: Color,
        val bevelMid: Color,
        val bevelBot: Color,
        val capColor: Color,
        val glowRingColor: Color,
        val emblemColor: Color,
        val isNeon: Boolean = false,
        val isRetro: Boolean = false,
        val isDj: Boolean = false,
        val isRoyalPeacock: Boolean = false
    )

    fun resolveHeadphonePalette(headphonesId: String?): HeadphonePalette? = when (headphonesId) {
        null -> null
        "hp_starter_basic" -> HeadphonePalette(
            bandColor = Color(0xFF263238),
            bandRailColor = Color(0xFF4DD0E1),
            cushionColor = Color(0xFF161D22),
            bevelTop = Color(0xFF546E7A),
            bevelMid = Color(0xFF37474F),
            bevelBot = Color(0xFF263238),
            capColor = Color(0xFF1A2229),
            glowRingColor = Color(0xFF4DD0E1),
            emblemColor = Color(0xFF80DEEA)
        )
        "hp_retro" -> HeadphonePalette(
            bandColor = Color(0xFFBDBDBD),
            bandRailColor = Color(0xFFF5F5F5),
            cushionColor = Color(0xFF5D3A1A),
            bevelTop = Color(0xFFE0E0E0),
            bevelMid = Color(0xFF9E9E9E),
            bevelBot = Color(0xFF616161),
            capColor = Color(0xFF8D5524),
            glowRingColor = Color(0xFFFFD180),
            emblemColor = Color(0xFFFFE0B2),
            isRetro = true
        )
        "hp_neon" -> HeadphonePalette(
            bandColor = Color(0xFF121524),
            bandRailColor = Color(0xFF00F0FF),
            cushionColor = Color(0xFF090B14),
            bevelTop = Color(0xFF00F0FF),
            bevelMid = Color(0xFF2979FF),
            bevelBot = Color(0xFFFF2A85),
            capColor = Color(0xFF0B0E1A),
            glowRingColor = Color(0xFFFF2A85),
            emblemColor = Color(0xFF00F0FF),
            isNeon = true
        )
        "hp_dj" -> HeadphonePalette(
            bandColor = Color(0xFF1E222D),
            bandRailColor = Color(0xFFCFD8DC),
            cushionColor = Color(0xFF0F1218),
            bevelTop = Color(0xFFECEFF1),
            bevelMid = Color(0xFF90A4AE),
            bevelBot = Color(0xFF455A64),
            capColor = Color(0xFF161A22),
            glowRingColor = Color(0xFFFF3D57),
            emblemColor = Color(0xFFFF5252),
            isDj = true
        )
        "hp_aurora" -> HeadphonePalette(
            bandColor = Color(0xFF004D40),
            bandRailColor = Color(0xFF64FFDA),
            cushionColor = Color(0xFF002B24),
            bevelTop = Color(0xFF64FFDA),
            bevelMid = Color(0xFF00BFA5),
            bevelBot = Color(0xFF7C4DFF),
            capColor = Color(0xFF0B2530),
            glowRingColor = Color(0xFFB388FF),
            emblemColor = Color(0xFF64FFDA),
            isNeon = true
        )
        "hp_royal_peacock" -> HeadphonePalette(
            bandColor = Color(0xFF00695C),
            bandRailColor = Color(0xFFFFD54F),
            cushionColor = Color(0xFF003830),
            bevelTop = Color(0xFFFFE066),
            bevelMid = Color(0xFF00A87E),
            bevelBot = Color(0xFF0B2E8A),
            capColor = Color(0xFF072B5E),
            glowRingColor = Color(0xFF00E5FF),
            emblemColor = Color(0xFFFFD54F),
            isRoyalPeacock = true
        )
        "hp_golden" -> HeadphonePalette(
            bandColor = Color(0xFFB88400),
            bandRailColor = Color(0xFFFFF9C4),
            cushionColor = Color(0xFF3E2723),
            bevelTop = Color(0xFFFFF59D),
            bevelMid = Color(0xFFFFCA28),
            bevelBot = Color(0xFF9E6600),
            capColor = Color(0xFFC48B00),
            glowRingColor = Color(0xFFFFFFFF),
            emblemColor = Color(0xFFFFFDE7)
        )
        else -> HeadphonePalette( // Classic MAYUR Black & Gold Headphones
            bandColor = Color(0xFF141824),
            bandRailColor = Color(0xFFFFCA3A),
            cushionColor = Color(0xFF0B0E17),
            bevelTop = Color(0xFFFFE57F),
            bevelMid = Color(0xFFFFB300),
            bevelBot = Color(0xFFB26A00),
            capColor = Color(0xFF101420),
            glowRingColor = Color(0xFFFFD54F),
            emblemColor = Color(0xFFFFD54F)
        )
    }

    fun drawHeadbandSegment(
        scope: DrawScope,
        p0: ProjectedPoint,
        p1: ProjectedPoint,
        palette: HeadphonePalette
    ) = with(scope) {
        val baseStroke = if (palette.isRetro) 0.058f else 0.085f
        val strokeW = (p0.scale * baseStroke).coerceAtLeast(3.0f)
        drawLine(
            color = palette.bandColor,
            start = Offset(p0.sx, p0.sy),
            end = Offset(p1.sx, p1.sy),
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )
        drawLine(
            color = palette.bandRailColor,
            start = Offset(p0.sx, p0.sy - strokeW * 0.18f),
            end = Offset(p1.sx, p1.sy - strokeW * 0.18f),
            strokeWidth = strokeW * (if (palette.isNeon) 0.38f else 0.30f),
            cap = StrokeCap.Round
        )
    }

    fun drawHeadphoneCup(
        scope: DrawScope,
        scratchPath: Path,
        inner: ProjectedPoint,
        outer: ProjectedPoint,
        outwardNormalZ: Float,
        beatPulse: Float,
        waveformGlow: Float,
        palette: HeadphonePalette
    ) = with(scope) {
        val cupScale = if (palette.isDj) 0.205f else if (palette.isRetro) 0.165f else 0.185f
        val cupRy = outer.scale * cupScale
        val foreshorten = (0.34f + abs(outwardNormalZ).coerceIn(0f, 1f) * 0.66f)
        val cupRx = cupRy * foreshorten

        // Soft ear cushion connecting inner & outer housing
        drawOval(
            color = palette.cushionColor,
            topLeft = Offset(inner.sx - cupRx * 0.92f, inner.sy - cupRy * 1.04f),
            size = Size(cupRx * 1.84f, cupRy * 2.08f)
        )

        // Outer metallic / neon bevel
        drawOval(
            brush = Brush.linearGradient(
                colors = listOf(palette.bevelTop, palette.bevelMid, palette.bevelBot),
                start = Offset(outer.sx - cupRx, outer.sy - cupRy),
                end = Offset(outer.sx + cupRx, outer.sy + cupRy)
            ),
            topLeft = Offset(outer.sx - cupRx, outer.sy - cupRy),
            size = Size(cupRx * 2f, cupRy * 2f)
        )

        // Recessed acoustic cap
        val capRx = cupRx * 0.80f
        val capRy = cupRy * 0.80f
        drawOval(
            color = palette.capColor,
            topLeft = Offset(outer.sx - capRx, outer.sy - capRy),
            size = Size(capRx * 2f, capRy * 2f)
        )

        // Beat-reactive glow ring
        if (palette.isNeon || palette.isDj || beatPulse > 0.05f || waveformGlow > 0.4f) {
            val ringAlpha = if (palette.isNeon) (0.62f + beatPulse * 0.38f).coerceAtMost(1f)
            else (0.28f + beatPulse * 0.55f).coerceIn(0f, 0.85f)
            drawOval(
                color = palette.glowRingColor.copy(alpha = ringAlpha),
                topLeft = Offset(outer.sx - capRx * 0.88f, outer.sy - capRy * 0.88f),
                size = Size(capRx * 1.76f, capRy * 1.76f),
                style = Stroke(width = (outer.scale * (if (palette.isNeon) 0.022f else 0.016f)).coerceAtLeast(1.1f))
            )
        }

        // Outer face emblem (Peacock-Vinyl Crest or Jeweled Peacock Ocellus)
        if (outwardNormalZ > 0.14f) {
            val logoAlpha = ((outwardNormalZ - 0.14f) / 0.35f).coerceIn(0f, 1f)
            val emblem = palette.emblemColor.copy(alpha = logoAlpha)
            val stroke = Stroke(width = (outer.scale * 0.016f).coerceAtLeast(1.0f), cap = StrokeCap.Round)

            if (palette.isRoyalPeacock) {
                // Jeweled peacock ocellus eye on royal peacock earcups
                drawOval(
                    color = Color(0xFF00E5FF).copy(alpha = logoAlpha),
                    topLeft = Offset(outer.sx - capRx * 0.56f, outer.sy - capRy * 0.56f),
                    size = Size(capRx * 1.12f, capRy * 1.12f)
                )
                drawOval(
                    color = Color(0xFF0B2E8A).copy(alpha = logoAlpha),
                    topLeft = Offset(outer.sx - capRx * 0.34f, outer.sy - capRy * 0.34f),
                    size = Size(capRx * 0.68f, capRy * 0.68f)
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.85f * logoAlpha),
                    radius = (minOf(capRx, capRy) * 0.14f).coerceAtLeast(1f),
                    center = Offset(outer.sx - capRx * 0.12f, outer.sy - capRy * 0.12f)
                )
            } else {
                val vinylRx = capRx * 0.52f
                val vinylRy = capRy * 0.52f
                drawOval(
                    color = emblem,
                    topLeft = Offset(outer.sx - vinylRx, outer.sy - vinylRy * 0.65f),
                    size = Size(vinylRx * 2f, vinylRy * 1.65f),
                    style = stroke
                )
                scratchPath.reset()
                scratchPath.moveTo(outer.sx, outer.sy + vinylRy * 0.25f)
                scratchPath.quadraticTo(outer.sx + vinylRx * 0.45f, outer.sy - vinylRy * 0.10f, outer.sx - vinylRx * 0.10f, outer.sy - vinylRy * 0.55f)
                scratchPath.quadraticTo(outer.sx + vinylRx * 0.18f, outer.sy - vinylRy * 0.88f, outer.sx + vinylRx * 0.42f, outer.sy - vinylRy * 0.72f)
                drawPath(scratchPath, emblem, style = stroke)
                drawCircle(emblem, radius = (minOf(vinylRx, vinylRy) * 0.22f).coerceAtLeast(1.0f), center = Offset(outer.sx, outer.sy + vinylRy * 0.15f))
            }
        }
    }

    // -------------------------------------------------------------------------
    // 3. HEAD-LOCKED 3D SUNGLASSES (aligned strictly to eye & temple anchors)
    // -------------------------------------------------------------------------

    fun drawHeadLockedSunglasses(
        scope: DrawScope,
        scratchPath: Path,
        sunglassesId: String,
        leftEye: ProjectedPoint,
        rightEye: ProjectedPoint,
        leftTemple: ProjectedPoint,
        rightTemple: ProjectedPoint,
        headForwardZ: Float,
        scale: Float
    ) = with(scope) {
        if (headForwardZ <= 0.10f) return@with

        val visAlpha = ((headForwardZ - 0.10f) / 0.22f).coerceIn(0f, 1f)
        val midX = (leftEye.sx + rightEye.sx) * 0.5f
        val midY = (leftEye.sy + rightEye.sy) * 0.5f
        val eyeSpan = hypot(rightEye.sx - leftEye.sx, rightEye.sy - leftEye.sy)
        val angleDeg = Math.toDegrees(
            atan2((rightEye.sy - leftEye.sy).toDouble(), (rightEye.sx - leftEye.sx).toDouble())
        ).toFloat()

        val lensW = (eyeSpan * 0.72f).coerceAtLeast(scale * 0.15f)
        val lensH = scale * 0.148f
        val frameStroke = (scale * 0.022f).coerceAtLeast(1.4f)

        val frameColor = when (sunglassesId) {
            "sg_classic_black" -> Color(0xFF141820)
            "sg_night_shades" -> Color(0xFF7986CB)
            "sg_round_retro" -> Color(0xFFFFCA28)
            "sg_neon" -> Color(0xFF00F0FF)
            "sg_star" -> Color(0xFFFFF176)
            "sg_golden" -> Color(0xFFFFD54F)
            "sg_royal" -> Color(0xFFFFD54F)
            else -> Color(0xFFFFD54F)
        }.copy(alpha = visAlpha)

        // Wraparound 3D temple arms connecting outer lens hinges to projected temple anchors
        val cosA = cos(Math.toRadians(angleDeg.toDouble())).toFloat()
        val sinA = sin(Math.toRadians(angleDeg.toDouble())).toFloat()
        val leftOuterX = midX - (eyeSpan * 0.5f + lensW * 0.45f) * cosA
        val leftOuterY = midY - (eyeSpan * 0.5f + lensW * 0.45f) * sinA
        val rightOuterX = midX + (eyeSpan * 0.5f + lensW * 0.45f) * cosA
        val rightOuterY = midY + (eyeSpan * 0.5f + lensW * 0.45f) * sinA

        drawLine(
            color = frameColor,
            start = Offset(leftOuterX, leftOuterY),
            end = Offset(leftTemple.sx, leftTemple.sy),
            strokeWidth = frameStroke * 0.85f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = frameColor,
            start = Offset(rightOuterX, rightOuterY),
            end = Offset(rightTemple.sx, rightTemple.sy),
            strokeWidth = frameStroke * 0.85f,
            cap = StrokeCap.Round
        )

        rotate(degrees = angleDeg, pivot = Offset(midX, midY)) {
            val leftCenter = Offset(midX - eyeSpan * 0.5f, midY)
            val rightCenter = Offset(midX + eyeSpan * 0.5f, midY)

            when (sunglassesId) {
                "sg_round_retro" -> {
                    val radius = minOf(lensW, lensH) * 0.58f
                    val lensBrush = Brush.radialGradient(
                        colors = listOf(Color(0xCCFFB300).copy(alpha = 0.82f * visAlpha), Color(0xDD4E342E).copy(alpha = 0.90f * visAlpha)),
                        center = leftCenter,
                        radius = radius * 1.2f
                    )
                    drawCircle(lensBrush, radius = radius, center = leftCenter)
                    drawCircle(lensBrush, radius = radius, center = rightCenter)
                    drawCircle(frameColor, radius = radius, center = leftCenter, style = Stroke(width = frameStroke))
                    drawCircle(frameColor, radius = radius, center = rightCenter, style = Stroke(width = frameStroke))
                    drawLine(frameColor, Offset(leftCenter.x + radius, midY), Offset(rightCenter.x - radius, midY), strokeWidth = frameStroke)
                }

                "sg_neon" -> {
                    // Continuous sleek futuristic cyber visor across both eyes
                    val visorW = eyeSpan + lensW * 1.08f
                    val visorH = lensH * 0.92f
                    val topLeft = Offset(midX - visorW * 0.5f, midY - visorH * 0.5f)
                    val corner = CornerRadius(visorH * 0.42f, visorH * 0.42f)
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xDD00E5FF).copy(alpha = 0.84f * visAlpha),
                                Color(0xDD1A103D).copy(alpha = 0.90f * visAlpha),
                                Color(0xDDFF2A85).copy(alpha = 0.84f * visAlpha)
                            ),
                            startX = topLeft.x,
                            endX = topLeft.x + visorW
                        ),
                        topLeft = topLeft,
                        size = Size(visorW, visorH),
                        cornerRadius = corner
                    )
                    drawRoundRect(
                        color = Color(0xFF00F0FF).copy(alpha = visAlpha),
                        topLeft = topLeft,
                        size = Size(visorW, visorH),
                        cornerRadius = corner,
                        style = Stroke(width = frameStroke * 1.15f)
                    )
                }

                "sg_star" -> {
                    // Playful 5-point star-shaped lenses
                    val starR = minOf(lensW, lensH) * 0.72f
                    fun drawStarLens(center: Offset) {
                        scratchPath.reset()
                        for (i in 0 until 10) {
                            val r = if (i % 2 == 0) starR else starR * 0.46f
                            val rad = Math.toRadians(-90.0 + i * 36.0)
                            val px = center.x + cos(rad).toFloat() * r
                            val py = center.y + sin(rad).toFloat() * r
                            if (i == 0) scratchPath.moveTo(px, py) else scratchPath.lineTo(px, py)
                        }
                        scratchPath.close()
                        drawPath(scratchPath, Color(0xDDFF8F00).copy(alpha = 0.88f * visAlpha))
                        drawPath(scratchPath, frameColor, style = Stroke(width = frameStroke, join = StrokeJoin.Round))
                    }
                    drawStarLens(leftCenter)
                    drawStarLens(rightCenter)
                    drawLine(frameColor, Offset(leftCenter.x + starR * 0.45f, midY), Offset(rightCenter.x - starR * 0.45f, midY), strokeWidth = frameStroke)
                }

                else -> {
                    // Classic Black, Night Shades, Golden Aviators, and Royal Sapphire Sunglasses
                    val topColor: Color
                    val botColor: Color
                    when (sunglassesId) {
                        "sg_classic_black" -> {
                            topColor = Color(0xEE0B0E14)
                            botColor = Color(0xDD222938)
                        }
                        "sg_night_shades" -> {
                            topColor = Color(0xEE111633)
                            botColor = Color(0xCC3949AB)
                        }
                        "sg_golden" -> {
                            topColor = Color(0xEEFFE082)
                            botColor = Color(0xDDAD6800)
                        }
                        "sg_royal" -> {
                            topColor = Color(0xEE0A2A7A)
                            botColor = Color(0xCC00BCD4)
                        }
                        else -> {
                            topColor = Color(0xDD101C3D)
                            botColor = Color(0xCC006064)
                        }
                    }

                    val leftTopLeft = Offset(leftCenter.x - lensW * 0.5f, midY - lensH * 0.5f)
                    val rightTopLeft = Offset(rightCenter.x - lensW * 0.5f, midY - lensH * 0.5f)
                    val lensSize = Size(lensW, lensH)
                    val corner = CornerRadius(lensH * 0.44f, lensH * 0.44f)
                    val tint = Brush.linearGradient(
                        colors = listOf(topColor.copy(alpha = topColor.alpha * visAlpha), botColor.copy(alpha = botColor.alpha * visAlpha)),
                        start = leftTopLeft,
                        end = Offset(leftTopLeft.x + lensW, leftTopLeft.y + lensH)
                    )
                    drawRoundRect(tint, leftTopLeft, lensSize, corner)
                    drawRoundRect(tint, rightTopLeft, lensSize, corner)

                    // Crisp specular lens glint
                    drawLine(
                        color = Color.White.copy(alpha = 0.34f * visAlpha),
                        start = Offset(leftTopLeft.x + lensW * 0.22f, leftTopLeft.y + lensH * 0.22f),
                        end = Offset(leftTopLeft.x + lensW * 0.42f, leftTopLeft.y + lensH * 0.68f),
                        strokeWidth = frameStroke * 0.6f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = Color.White.copy(alpha = 0.34f * visAlpha),
                        start = Offset(rightTopLeft.x + lensW * 0.22f, rightTopLeft.y + lensH * 0.22f),
                        end = Offset(rightTopLeft.x + lensW * 0.42f, rightTopLeft.y + lensH * 0.68f),
                        strokeWidth = frameStroke * 0.6f,
                        cap = StrokeCap.Round
                    )

                    val stroke = Stroke(width = frameStroke)
                    drawRoundRect(frameColor, leftTopLeft, lensSize, corner, style = stroke)
                    drawRoundRect(frameColor, rightTopLeft, lensSize, corner, style = stroke)
                    // Nose bridge
                    drawLine(
                        color = frameColor,
                        start = Offset(leftTopLeft.x + lensW, midY - lensH * 0.10f),
                        end = Offset(rightTopLeft.x, midY - lensH * 0.10f),
                        strokeWidth = frameStroke
                    )
                    // Double aviator brow bar for Golden & Royal styles
                    if (sunglassesId == "sg_golden" || sunglassesId == "sg_royal") {
                        drawLine(
                            color = frameColor,
                            start = Offset(leftTopLeft.x + lensW * 0.25f, leftTopLeft.y),
                            end = Offset(rightTopLeft.x + lensW * 0.75f, rightTopLeft.y),
                            strokeWidth = frameStroke * 0.85f,
                            cap = StrokeCap.Round
                        )
                    }
                    // Tiny royal sapphire jewel at bridge center for Royal Sunglasses
                    if (sunglassesId == "sg_royal") {
                        drawCircle(
                            color = Color(0xFF00E5FF).copy(alpha = visAlpha),
                            radius = frameStroke * 1.1f,
                            center = Offset(midX, midY - lensH * 0.18f)
                        )
                    }
                }
            }
        }
    }
}
