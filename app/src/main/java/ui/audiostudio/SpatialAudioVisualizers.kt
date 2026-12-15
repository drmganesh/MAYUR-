package ui.audiostudio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.HeadphoneSpatialStudioConfig
import com.example.model.SpatialEngineMode
import com.example.model.SpatialTelemetry
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import ui.theme.LocalStudioDynamicColors
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Interactive 4-mode Headphone Spatial Audio Visualizer Card.
 * Renders a distinct acoustic diagram tailored to Orbit, Around, Wide, or Hall,
 * driven directly from live [SpatialTelemetry] emitted by [com.example.audio.SpatialAudioDspEngine].
 */
@Composable
fun SpatialModeVisualizerCard(
    selectedTab: SpatialConsoleTab,
    config: HeadphoneSpatialStudioConfig,
    telemetry: SpatialTelemetry,
    globalBypass: Boolean,
    modifier: Modifier = Modifier
) {
    val dynColors = LocalStudioDynamicColors.current
    val accent = selectedTab.accentColor(dynColors)
    val isModeActive = !globalBypass &&
        config.activeMode == selectedTab.engineMode &&
        !telemetry.speakerBypassed

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = if (isModeActive) dynColors.darkSurfaceTint else SpatialConsolePalette.SurfaceCard,
        border = BorderStroke(
            1.dp,
            if (isModeActive) accent.copy(alpha = 0.42f) else SpatialConsolePalette.BorderSubtle
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("spatial_visualizer_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header + Live DSP Mode Status Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = when (selectedTab) {
                            SpatialConsoleTab.ORBIT -> "360° ORBITAL PATH"
                            SpatialConsoleTab.AROUND -> "SURROUNDING SOUNDSTAGE"
                            SpatialConsoleTab.WIDE -> "EXPANDED STEREO STAGE"
                            SpatialConsoleTab.HALL -> "CONCERT HALL ENVELOPE"
                        },
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        letterSpacing = 1.0.sp,
                        color = if (isModeActive) accent else SpatialConsolePalette.TextSecondary
                    )
                    Text(
                        text = when {
                            globalBypass -> "Master DSP Bypassed"
                            telemetry.speakerBypassed && config.activeMode == selectedTab.engineMode ->
                                "Speaker Safe Bypass • Connect Headphones"
                            isModeActive -> "${selectedTab.label} Live on Headphone Bus"
                            else -> "${selectedTab.label} Preview • Toggle On Below"
                        },
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 11.sp,
                        color = SpatialConsolePalette.TextSecondary
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isModeActive) accent.copy(alpha = 0.16f) else SpatialConsolePalette.SurfaceElevated,
                    border = BorderStroke(
                        1.dp,
                        if (isModeActive) accent.copy(alpha = 0.55f) else SpatialConsolePalette.BorderSubtle
                    )
                ) {
                    Text(
                        text = if (isModeActive) "LIVE" else "STANDBY",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        letterSpacing = 0.8.sp,
                        color = if (isModeActive) accent else SpatialConsolePalette.TextMuted,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Mode-Specific Canvas Stage
            val wideLeftWingPath = remember { Path() }
            val wideRightWingPath = remember { Path() }
            val hallEnvelopeFillPath = remember { Path() }
            val hallEnvelopeStrokePath = remember { Path() }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
                    .semantics {
                        contentDescription = "${selectedTab.label} spatial audio acoustic visualization"
                    },
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    when (selectedTab) {
                        SpatialConsoleTab.ORBIT -> drawOrbitStage(
                            azimuthRad = telemetry.azimuthRad,
                            intensity = config.orbit.spatialIntensity,
                            depth = config.orbit.depth,
                            isActive = isModeActive,
                            accent = accent,
                            secondary = dynColors.secondaryAccent
                        )
                        SpatialConsoleTab.AROUND -> drawAroundStage(
                            surround = config.around.surroundIntensity,
                            frontSide = config.around.frontToSideBalance,
                            ambience = config.around.roomAmbience,
                            reflections = config.around.reflectionLevel,
                            isActive = isModeActive,
                            accent = accent,
                            secondary = dynColors.primaryAccent
                        )
                        SpatialConsoleTab.WIDE -> drawWideStage(
                            width = config.wide.width,
                            separation = config.wide.separation,
                            depth = config.wide.spatialDepth,
                            phaseCorr = telemetry.phaseCorrelation,
                            isActive = isModeActive,
                            accent = accent,
                            secondary = dynColors.primaryAccent,
                            leftWing = wideLeftWingPath,
                            rightWing = wideRightWingPath
                        )
                        SpatialConsoleTab.HALL -> drawHallStage(
                            hallSize = config.hall.hallSize,
                            decaySec = config.hall.decayTimeSec,
                            preDelayMs = config.hall.preDelayMs,
                            damping = config.hall.damping,
                            mix = config.hall.reverbMix,
                            isActive = isModeActive,
                            accent = accent,
                            secondary = dynColors.secondaryAccent,
                            envelopeFill = hallEnvelopeFillPath,
                            envelopeStroke = hallEnvelopeStrokePath
                        )
                    }
                }
            }

            // Real-Time DSP Telemetry Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (selectedTab) {
                    SpatialConsoleTab.ORBIT -> {
                        val deg = (((Math.toDegrees(telemetry.azimuthRad.toDouble()) % 360.0) + 360.0) % 360.0).roundToInt()
                        TelemetryBadge("ANGLE", "$deg°", accent, isModeActive, Modifier.weight(1f))
                        TelemetryBadge("CYCLE", String.format(Locale.US, "%.1fs", config.orbit.rotationPeriodSeconds), accent, isModeActive, Modifier.weight(1f))
                        TelemetryBadge("L / R", String.format(Locale.US, "%.2f / %.2f", telemetry.leftGain, telemetry.rightGain), accent, isModeActive, Modifier.weight(1f))
                    }
                    SpatialConsoleTab.AROUND -> {
                        TelemetryBadge("VOCALS", "Front Lock", accent, isModeActive, Modifier.weight(1f))
                        TelemetryBadge("WRAP", "${(config.around.surroundIntensity * 100f).roundToInt()}%", accent, isModeActive, Modifier.weight(1f))
                        TelemetryBadge("BASS", "<140Hz Clean", accent, isModeActive, Modifier.weight(1f))
                    }
                    SpatialConsoleTab.WIDE -> {
                        TelemetryBadge("WIDTH", "${(config.wide.width * 100f).roundToInt()}%", accent, isModeActive, Modifier.weight(1f))
                        TelemetryBadge("PHASE", String.format(Locale.US, "%+.2f", telemetry.phaseCorrelation), accent, isModeActive, Modifier.weight(1f))
                        TelemetryBadge("MONO", "Safe", accent, isModeActive, Modifier.weight(1f))
                    }
                    SpatialConsoleTab.HALL -> {
                        TelemetryBadge("RT60", String.format(Locale.US, "%.2fs", config.hall.decayTimeSec), accent, isModeActive, Modifier.weight(1f))
                        TelemetryBadge("PRE-DLY", "${config.hall.preDelayMs.roundToInt()}ms", accent, isModeActive, Modifier.weight(1f))
                        TelemetryBadge("DAMP", "${(config.hall.damping * 100f).roundToInt()}%", accent, isModeActive, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryBadge(
    label: String,
    value: String,
    accent: Color,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SpatialConsolePalette.SurfaceElevated,
        border = BorderStroke(1.dp, if (isActive) accent.copy(alpha = 0.25f) else SpatialConsolePalette.BorderSubtle),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 9.sp,
                letterSpacing = 0.7.sp,
                color = SpatialConsolePalette.TextMuted
            )
            Text(
                text = value,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = if (isActive) accent else SpatialConsolePalette.TextSecondary
            )
        }
    }
}

// =========================================================================================
// MODE 1 CANVAS: ORBIT — 360° Headphone Radar with Live Azimuth Orb & Trailing Arc
// =========================================================================================
private fun DrawScope.drawOrbitStage(
    azimuthRad: Float,
    intensity: Float,
    depth: Float,
    isActive: Boolean,
    accent: Color,
    secondary: Color
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.52f
    val maxR = min(size.width, size.height) * 0.41f
    val orbitR = maxR * (0.58f + 0.36f * intensity)
    val dimAlpha = if (isActive) 1f else 0.42f

    // Concentric acoustic distance rings
    for (ring in listOf(0.45f, 0.72f, 1.0f)) {
        drawCircle(
            color = Color.White.copy(alpha = 0.08f),
            radius = maxR * ring,
            center = Offset(cx, cy),
            style = Stroke(width = 1.dp.toPx())
        )
    }

    // Active orbital ring track
    drawCircle(
        color = accent.copy(alpha = 0.26f * dimAlpha),
        radius = orbitR,
        center = Offset(cx, cy),
        style = Stroke(
            width = 2.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
        )
    )

    // Listener head & headphone cups at center
    drawListenerHead(Offset(cx, cy), radius = maxR * 0.20f, accent = accent, dimAlpha = dimAlpha)

    // Sound source position (azimuth 0 = Front/Top, +PI/2 = Right, PI = Rear/Bottom, -PI/2 = Left)
    val sx = cx + sin(azimuthRad) * orbitR
    val sy = cy - cos(azimuthRad) * orbitR
    val sourcePos = Offset(sx, sy)

    // Directional vector line from head to orbiting source
    drawLine(
        color = accent.copy(alpha = 0.36f * dimAlpha),
        start = Offset(cx, cy),
        end = sourcePos,
        strokeWidth = 1.5.dp.toPx()
    )

    // Smooth motion trail behind the orb
    val trailSteps = 10
    for (i in 1..trailSteps) {
        val trailAngle = azimuthRad - i * 0.14f
        val tx = cx + sin(trailAngle) * orbitR
        val ty = cy - cos(trailAngle) * orbitR
        val frac = 1f - (i.toFloat() / (trailSteps + 1))
        drawCircle(
            color = accent.copy(alpha = 0.28f * frac * dimAlpha),
            radius = (4.dp.toPx() + 5.dp.toPx() * frac),
            center = Offset(tx, ty)
        )
    }

    // Soft acoustic glow + orbiting beacon
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(accent.copy(alpha = 0.45f * dimAlpha), secondary.copy(alpha = 0.12f * dimAlpha), Color.Transparent),
            center = sourcePos,
            radius = (18.dp.toPx() + 12.dp.toPx() * depth)
        ),
        radius = (18.dp.toPx() + 12.dp.toPx() * depth),
        center = sourcePos
    )
    drawCircle(
        color = accent.copy(alpha = dimAlpha),
        radius = 7.dp.toPx(),
        center = sourcePos
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.9f * dimAlpha),
        radius = 3.dp.toPx(),
        center = sourcePos
    )
}

// =========================================================================================
// MODE 2 CANVAS: AROUND — Stationary Front Vocal Anchor + Wraparound Surround Field
// =========================================================================================
private fun DrawScope.drawAroundStage(
    surround: Float,
    frontSide: Float,
    ambience: Float,
    reflections: Float,
    isActive: Boolean,
    accent: Color,
    secondary: Color
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.56f
    val maxR = min(size.width, size.height) * 0.42f
    val dimAlpha = if (isActive) 1f else 0.42f

    // Surrounding room ambience halo behind & around listener
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                accent.copy(alpha = (0.14f + 0.18f * ambience) * dimAlpha),
                accent.copy(alpha = 0.04f * dimAlpha),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = maxR * (0.95f + 0.25f * surround)
        ),
        radius = maxR * (0.95f + 0.25f * surround),
        center = Offset(cx, cy)
    )

    // Wraparound reflection arcs (Left, Right, and Rear dome)
    val arcR = maxR * (0.65f + 0.30f * surround)
    drawArc(
        color = accent.copy(alpha = (0.30f + 0.55f * reflections) * dimAlpha),
        startAngle = 150f,
        sweepAngle = 240f,
        useCenter = false,
        topLeft = Offset(cx - arcR, cy - arcR),
        size = Size(arcR * 2f, arcR * 2f),
        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
    )

    // Lateral reflection nodes (Left & Right side instruments projected outward)
    val sideSpread = maxR * (0.64f + 0.34f * frontSide)
    val sideNodes = listOf(
        Offset(cx - sideSpread, cy - maxR * 0.18f),
        Offset(cx + sideSpread, cy - maxR * 0.18f),
        Offset(cx - sideSpread * 0.78f, cy + maxR * 0.52f),
        Offset(cx + sideSpread * 0.78f, cy + maxR * 0.52f)
    )
    for (node in sideNodes) {
        drawLine(
            color = accent.copy(alpha = 0.22f * dimAlpha),
            start = Offset(cx, cy),
            end = node,
            strokeWidth = 1.dp.toPx()
        )
        drawCircle(
            color = accent.copy(alpha = (0.45f + 0.45f * surround) * dimAlpha),
            radius = 5.dp.toPx(),
            center = node
        )
    }

    // Rock-solid Front-Centered Vocal Anchor directly in front of listener
    val vocalPos = Offset(cx, cy - maxR * 0.76f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(secondary.copy(alpha = 0.48f * dimAlpha), Color.Transparent),
            center = vocalPos,
            radius = 20.dp.toPx()
        ),
        radius = 20.dp.toPx(),
        center = vocalPos
    )
    drawCircle(
        color = secondary.copy(alpha = dimAlpha),
        radius = 6.5.dp.toPx(),
        center = vocalPos
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.9f * dimAlpha),
        radius = 2.8.dp.toPx(),
        center = vocalPos
    )

    drawListenerHead(Offset(cx, cy), radius = maxR * 0.19f, accent = accent, dimAlpha = dimAlpha)
}

// =========================================================================================
// MODE 3 CANVAS: WIDE — Expanded Stereo Wings + Rock-Solid Center + Phase Guard
// =========================================================================================
private fun DrawScope.drawWideStage(
    width: Float,
    separation: Float,
    depth: Float,
    phaseCorr: Float,
    isActive: Boolean,
    accent: Color,
    secondary: Color,
    leftWing: Path,
    rightWing: Path
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.55f
    val halfW = size.width * 0.44f
    val dimAlpha = if (isActive) 1f else 0.42f

    // Horizontal stereo horizon axis
    drawLine(
        color = Color.White.copy(alpha = 0.10f),
        start = Offset(cx - halfW, cy),
        end = Offset(cx + halfW, cy),
        strokeWidth = 1.dp.toPx()
    )

    // Expanded Left & Right stereo stage wings (reused Path buffers)
    val wingReach = halfW * (0.35f + 0.62f * width)
    val wingHeight = size.height * (0.16f + 0.24f * separation)
    leftWing.reset()
    leftWing.apply {
        moveTo(cx, cy)
        cubicTo(
            cx - wingReach * 0.45f, cy - wingHeight * 1.15f,
            cx - wingReach * 0.92f, cy - wingHeight * 0.65f,
            cx - wingReach, cy
        )
        cubicTo(
            cx - wingReach * 0.92f, cy + wingHeight * 0.55f,
            cx - wingReach * 0.45f, cy + wingHeight * 0.65f,
            cx, cy
        )
        close()
    }
    rightWing.reset()
    rightWing.apply {
        moveTo(cx, cy)
        cubicTo(
            cx + wingReach * 0.45f, cy - wingHeight * 1.15f,
            cx + wingReach * 0.92f, cy - wingHeight * 0.65f,
            cx + wingReach, cy
        )
        cubicTo(
            cx + wingReach * 0.92f, cy + wingHeight * 0.55f,
            cx + wingReach * 0.45f, cy + wingHeight * 0.65f,
            cx, cy
        )
        close()
    }

    drawPath(leftWing, color = accent.copy(alpha = 0.16f * dimAlpha))
    drawPath(rightWing, color = accent.copy(alpha = 0.16f * dimAlpha))
    drawPath(leftWing, color = accent.copy(alpha = 0.72f * dimAlpha), style = Stroke(width = 2.dp.toPx()))
    drawPath(rightWing, color = accent.copy(alpha = 0.72f * dimAlpha), style = Stroke(width = 2.dp.toPx()))

    // Outer stereo wing endpoints
    drawCircle(accent.copy(alpha = dimAlpha), radius = 5.dp.toPx(), center = Offset(cx - wingReach, cy))
    drawCircle(accent.copy(alpha = dimAlpha), radius = 5.dp.toPx(), center = Offset(cx + wingReach, cy))

    // Center vocal pillar (stable mono core)
    val pillarH = size.height * (0.28f + 0.14f * depth)
    drawLine(
        color = secondary.copy(alpha = 0.85f * dimAlpha),
        start = Offset(cx, cy - pillarH),
        end = Offset(cx, cy + pillarH * 0.45f),
        strokeWidth = 3.dp.toPx(),
        cap = StrokeCap.Round
    )
    drawCircle(
        color = secondary.copy(alpha = dimAlpha),
        radius = 6.dp.toPx(),
        center = Offset(cx, cy - pillarH)
    )

    // Bottom phase-correlation safety bar (-1 .. +1)
    val barW = size.width * 0.56f
    val barY = size.height * 0.88f
    val barLeft = cx - barW * 0.5f
    drawRoundRect(
        color = Color.White.copy(alpha = 0.10f),
        topLeft = Offset(barLeft, barY),
        size = Size(barW, 4.dp.toPx()),
        cornerRadius = CornerRadius(4f, 4f)
    )
    val normCorr = ((phaseCorr + 1f) * 0.5f).coerceIn(0f, 1f)
    val indicatorX = barLeft + barW * normCorr
    drawCircle(
        color = if (phaseCorr >= 0f) accent.copy(alpha = dimAlpha) else Color(0xFFFFB74D),
        radius = 4.5.dp.toPx(),
        center = Offset(indicatorX, barY + 2.dp.toPx())
    )
}

// =========================================================================================
// MODE 4 CANVAS: HALL — Pre-Delay Gap + Early Reflections Impulses + Damped FDN Decay Curve
// =========================================================================================
private fun DrawScope.drawHallStage(
    hallSize: Float,
    decaySec: Float,
    preDelayMs: Float,
    damping: Float,
    mix: Float,
    isActive: Boolean,
    accent: Color,
    secondary: Color,
    envelopeFill: Path,
    envelopeStroke: Path
) {
    val leftPad = 14.dp.toPx()
    val rightPad = size.width - 14.dp.toPx()
    val baseY = size.height * 0.82f
    val topY = size.height * 0.16f
    val plotW = (rightPad - leftPad).coerceAtLeast(1f)
    val plotH = (baseY - topY).coerceAtLeast(1f)
    val dimAlpha = if (isActive) 1f else 0.42f

    // Acoustic floor baseline
    drawLine(
        color = Color.White.copy(alpha = 0.14f),
        start = Offset(leftPad, baseY),
        end = Offset(rightPad, baseY),
        strokeWidth = 1.dp.toPx()
    )

    // Direct dry sound impulse at t = 0
    drawLine(
        color = Color.White.copy(alpha = 0.90f * dimAlpha),
        start = Offset(leftPad + 6.dp.toPx(), baseY),
        end = Offset(leftPad + 6.dp.toPx(), topY),
        strokeWidth = 3.dp.toPx(),
        cap = StrokeCap.Round
    )

    // Pre-delay gap marker (0..80 ms mapped across first 18% of timeline)
    val preDelayFrac = (preDelayMs / 80f).coerceIn(0f, 1f)
    val erStartX = leftPad + 10.dp.toPx() + plotW * (0.04f + 0.16f * preDelayFrac)

    // Early reflection impulses (scaled by hallSize)
    val erSpan = plotW * (0.14f + 0.12f * hallSize)
    for (i in 0 until 4) {
        val erAmp = when (i) {
            0 -> 0.68f
            1 -> 0.52f
            2 -> 0.40f
            else -> 0.30f
        }
        val x = erStartX + erSpan * ((i + 0.25f) / 4f)
        val h = plotH * erAmp * (0.45f + 0.85f * mix).coerceAtMost(1f)
        drawLine(
            color = secondary.copy(alpha = 0.85f * dimAlpha),
            start = Offset(x, baseY),
            end = Offset(x, baseY - h),
            strokeWidth = 2.2.dp.toPx(),
            cap = StrokeCap.Round
        )
    }

    // Smooth exponential FDN concert hall reverberation decay envelope (reused Path buffers)
    val tailStartX = erStartX + erSpan * 0.55f
    val tailSpan = (rightPad - tailStartX).coerceAtLeast(10f)
    val rtScale = (decaySec / 4.5f).coerceIn(0.15f, 1f)
    val dampSlope = 1.0f + damping * 1.45f
    val mixHeight = (0.32f + 1.05f * mix).coerceIn(0.25f, 0.92f)

    envelopeFill.reset()
    envelopeStroke.reset()
    envelopeFill.moveTo(tailStartX, baseY)
    val steps = 40
    for (s in 0..steps) {
        val t = s.toFloat() / steps
        val x = tailStartX + t * tailSpan
        val decayVal = exp((-t * (4.2f / rtScale) * (0.65f + 0.35f * dampSlope)).toDouble()).toFloat()
        val y = baseY - plotH * mixHeight * decayVal
        envelopeFill.lineTo(x, y)
        if (s == 0) envelopeStroke.moveTo(x, y) else envelopeStroke.lineTo(x, y)
    }
    envelopeFill.lineTo(rightPad, baseY)
    envelopeFill.close()

    drawPath(
        path = envelopeFill,
        brush = Brush.verticalGradient(
            colors = listOf(accent.copy(alpha = 0.36f * dimAlpha), accent.copy(alpha = 0.03f * dimAlpha)),
            startY = topY,
            endY = baseY
        )
    )
    drawPath(
        path = envelopeStroke,
        color = accent.copy(alpha = 0.90f * dimAlpha),
        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
    )
}

private fun DrawScope.drawListenerHead(
    center: Offset,
    radius: Float,
    accent: Color,
    dimAlpha: Float
) {
    // Head circle
    drawCircle(
        color = SpatialConsolePalette.SurfaceElevated,
        radius = radius,
        center = center
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.25f * dimAlpha),
        radius = radius,
        center = center,
        style = Stroke(width = 1.5.dp.toPx())
    )
    // Nose indicator (pointing forward/up)
    drawCircle(
        color = accent.copy(alpha = 0.75f * dimAlpha),
        radius = radius * 0.20f,
        center = Offset(center.x, center.y - radius)
    )
    // Left & Right headphone cups
    val cupW = radius * 0.32f
    val cupH = radius * 0.85f
    drawRoundRect(
        color = accent.copy(alpha = 0.85f * dimAlpha),
        topLeft = Offset(center.x - radius - cupW * 0.65f, center.y - cupH * 0.5f),
        size = Size(cupW, cupH),
        cornerRadius = CornerRadius(cupW * 0.5f, cupW * 0.5f)
    )
    drawRoundRect(
        color = accent.copy(alpha = 0.85f * dimAlpha),
        topLeft = Offset(center.x + radius - cupW * 0.35f, center.y - cupH * 0.5f),
        size = Size(cupW, cupH),
        cornerRadius = CornerRadius(cupW * 0.5f, cupW * 0.5f)
    )
}
