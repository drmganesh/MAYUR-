package ui.celebration

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import data.celebration.NewYear2027ChimePlayer
import data.celebration.NewYear2027ExporterContract
import data.celebration.NewYear2027GreetingExporter
import data.celebration.NewYear2027ShareState
import domain.celebration.NewYear2027Policy
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val MidnightTop = Color(0xFF080D24)
private val DeepPurple = Color(0xFF1D103D)
private val MidnightIndigo = Color(0xFF12143A)
private val MidnightBottom = Color(0xFF070A1A)
private val GoldBright = Color(0xFFF7D47A)
private val GoldWarm = Color(0xFFE5AB4F)
private val Champagne = Color(0xFFFDEBC4)
private val WarmWhite = Color(0xFFFFF8EE)
private val SoftLavender = Color(0xFFCBB8EE)

private data class FireworkSpec(
    val xFraction: Float,
    val yFraction: Float,
    val radiusFraction: Float,
    val phaseOffset: Float,
    val primary: Color,
    val secondary: Color
)

private val FireworksSpecs = listOf(
    FireworkSpec(0.20f, 0.16f, 0.15f, 0.00f, GoldBright, Champagne),
    FireworkSpec(0.82f, 0.14f, 0.13f, 0.27f, Champagne, SoftLavender),
    FireworkSpec(0.86f, 0.34f, 0.10f, 0.54f, GoldBright, WarmWhite),
    FireworkSpec(0.13f, 0.36f, 0.11f, 0.78f, SoftLavender, GoldBright),
    FireworkSpec(0.52f, 0.10f, 0.09f, 0.41f, WarmWhite, GoldBright)
)

/**
 * Full-screen Happy New Year 2027 celebration popup shown to every MAYUR user on
 * 01 January 2027 (00:00:00 – 23:59:59 user local time).
 *
 * - Completely offline, zero duplicate dialogs, never interrupts playing music.
 * - Battery-friendly Canvas animations halt automatically when [reduceAnimations] is enabled.
 * - Soft exit transition when dismissed via "Celebrate with MAYUR", close icon, or back press.
 * - Exports high-res 1080×1920 PNG and launches native Android Sharesheet strictly on user tap.
 */
@Composable
fun NewYear2027GreetingDialog(
    reduceAnimations: Boolean,
    isAppMusicPlaying: Boolean,
    onDismiss: () -> Unit,
    exporterOverride: NewYear2027ExporterContract? = null,
    autoPlayChime: Boolean = true,
    onShareLaunched: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val exporter = remember(context, exporterOverride) {
        exporterOverride ?: NewYear2027GreetingExporter(context)
    }
    val chimePlayer = remember(context) { NewYear2027ChimePlayer(context) }

    var isMuted by remember { mutableStateOf(false) }
    var isClosing by remember { mutableStateOf(false) }
    var entered by remember { mutableStateOf(reduceAnimations) }
    var shareState by remember { mutableStateOf<NewYear2027ShareState>(NewYear2027ShareState.Idle) }

    val triggerDismiss: () -> Unit = {
        if (!isClosing) {
            isClosing = true
            chimePlayer.stop()
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            scope.launch {
                if (!reduceAnimations) delay(240L)
                onDismiss()
            }
        }
    }

    // Play gentle opening chime once only when music is NOT playing and device is not silent.
    LaunchedEffect(Unit) {
        entered = true
        if (!reduceAnimations) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        if (autoPlayChime) {
            chimePlayer.playSoftChimeIfAllowed(
                isAppMusicPlaying = isAppMusicPlaying,
                isMuted = isMuted
            )
        }
    }

    // Automatically close if the 24-hour local-time window expires while the dialog stays open.
    LaunchedEffect(Unit) {
        val remainingMs = NewYear2027Policy.remainingMsUntilEnd()
        if (remainingMs in 1L..86_400_000L) {
            delay(remainingMs + 250L)
            triggerDismiss()
        }
    }

    DisposableEffect(Unit) {
        onDispose { chimePlayer.release() }
    }

    // Entrance & exit choreography
    val overlayAlpha by animateFloatAsState(
        targetValue = when {
            isClosing -> 0f
            entered -> 1f
            else -> 0f
        },
        animationSpec = if (reduceAnimations) tween(0) else tween(if (isClosing) 230 else 420),
        label = "ny2027_overlay_alpha"
    )
    val cardScale by animateFloatAsState(
        targetValue = when {
            isClosing -> 0.92f
            entered -> 1f
            else -> 0.88f
        },
        animationSpec = if (reduceAnimations) tween(0) else spring(
            dampingRatio = 0.74f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "ny2027_card_scale"
    )
    val yearTranslateY by animateFloatAsState(
        targetValue = if (entered && !isClosing) 0f else 28f,
        animationSpec = if (reduceAnimations) tween(0) else spring(
            dampingRatio = 0.76f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "ny2027_year_y"
    )

    // Optimized ambient celebration clock (single infinite transition instead of multiple timers)
    val celebrationPhase = if (reduceAnimations || isClosing) {
        0.38f
    } else {
        val infinite = rememberInfiniteTransition(label = "ny2027_celebration")
        val progress by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 7_500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ny2027_phase"
        )
        progress
    }

    val shimmerAlpha = if (reduceAnimations || isClosing) {
        0.92f
    } else {
        0.82f + 0.18f * sin(celebrationPhase * 2f * PI.toFloat() * 2f)
    }

    // Deterministic lightweight star & confetti seeds (zero allocations per frame)
    val stars = remember {
        List(38) { idx ->
            Triple(
                ((idx * 173 + 47) % 97) / 97f,
                ((idx * 229 + 19) % 99) / 99f,
                1.4f + (idx % 3) * 0.95f
            )
        }
    }
    val confetti = remember {
        List(22) { idx ->
            Triple(
                ((idx * 197 + 31) % 91) / 91f,
                ((idx * 149 + 73) % 95) / 95f,
                idx
            )
        }
    }

    Dialog(
        onDismissRequest = triggerDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = overlayAlpha }
                .background(
                    Brush.verticalGradient(
                        listOf(MidnightTop, DeepPurple, MidnightIndigo, MidnightBottom)
                    )
                )
                .testTag("new_year_2027_dialog")
        ) {
            val cardPreviewPainter = if (LocalInspectionMode.current) {
                painterResource(R.drawable.img_newyear_2027_card_art)
            } else {
                null
            }
            AsyncImage(
                model = R.drawable.img_newyear_2027_card_art,
                contentDescription = null,
                placeholder = cardPreviewPainter,
                error = cardPreviewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0.58f }
            )

            // Layer 1: Battery-friendly animated fireworks, starfield, light trails & confetti
            Canvas(modifier = Modifier.fillMaxSize()) {
                val minDim = size.minDimension
                val driftX = sin(celebrationPhase * 2f * PI.toFloat()) * minDim * 0.06f
                val driftY = cos(celebrationPhase * 2f * PI.toFloat()) * minDim * 0.04f

                // Soft animated radial blooms
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(GoldBright.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(size.width * 0.50f + driftX, size.height * 0.36f + driftY),
                        radius = minDim * 0.62f
                    ),
                    center = Offset(size.width * 0.50f + driftX, size.height * 0.36f + driftY),
                    radius = minDim * 0.62f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFF7C4DFF).copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(size.width * 0.16f - driftX, size.height * 0.20f),
                        radius = minDim * 0.48f
                    ),
                    center = Offset(size.width * 0.16f - driftX, size.height * 0.20f),
                    radius = minDim * 0.48f
                )

                // Sparkling stars
                stars.forEachIndexed { i, (sx, sy, sr) ->
                    val twinkle = 0.35f + 0.65f * ((sin(celebrationPhase * 2f * PI.toFloat() * 2f + i * 1.1f) + 1f) * 0.5f)
                    val color = when (i % 3) {
                        0 -> WarmWhite
                        1 -> GoldBright
                        else -> SoftLavender
                    }
                    drawCircle(
                        color = color.copy(alpha = twinkle * 0.78f),
                        radius = sr.dp.toPx(),
                        center = Offset(sx * size.width, sy * size.height)
                    )
                }

                // Multi-position blooming fireworks bursts with subtle launch trails
                FireworksSpecs.forEach { spec ->
                    val localPhase = (celebrationPhase + spec.phaseOffset) % 1f
                    drawFirework(spec, localPhase, minDim)
                }

                // Gentle drifting confetti
                confetti.forEach { (baseX, baseY, idx) ->
                    val y = ((baseY + celebrationPhase * (0.45f + (idx % 3) * 0.12f)) % 1f) * size.height
                    val x = (baseX + sin(celebrationPhase * 2f * PI.toFloat() + idx) * 0.025f).coerceIn(0f, 1f) * size.width
                    val color = when (idx % 3) {
                        0 -> GoldBright.copy(alpha = 0.55f)
                        1 -> Champagne.copy(alpha = 0.48f)
                        else -> SoftLavender.copy(alpha = 0.42f)
                    }
                    val cw = (6f + (idx % 3) * 2.5f).dp.toPx()
                    val ch = 3.dp.toPx()
                    rotate(degrees = (idx * 37f + celebrationPhase * 240f) % 360f, pivot = Offset(x, y)) {
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(x - cw / 2f, y - ch / 2f),
                            size = Size(cw, ch),
                            cornerRadius = CornerRadius(ch / 2f, ch / 2f)
                        )
                    }
                }
            }

            // Layer 2: Safe-area controls & centered greeting card
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Top action bar: Mute toggle (optional sound control) & Close button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = GoldBright.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, GoldBright.copy(alpha = 0.42f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = GoldBright,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = NewYear2027Policy.DATE_BADGE,
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.5.sp,
                                letterSpacing = 1.2.sp,
                                color = Champagne
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                val nextMuted = !isMuted
                                isMuted = nextMuted
                                if (nextMuted) {
                                    chimePlayer.stop()
                                } else if (autoPlayChime) {
                                    chimePlayer.playSoftChimeIfAllowed(
                                        isAppMusicPlaying = isAppMusicPlaying,
                                        isMuted = false
                                    )
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("ny2027_mute_button")
                        ) {
                            Icon(
                                imageVector = if (isMuted) {
                                    Icons.AutoMirrored.Rounded.VolumeOff
                                } else {
                                    Icons.AutoMirrored.Rounded.VolumeUp
                                },
                                contentDescription = if (isMuted) "Unmute celebration chime" else "Mute celebration chime",
                                tint = Champagne
                            )
                        }

                        IconButton(
                            onClick = triggerDismiss,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("ny2027_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close New Year greeting",
                                tint = WarmWhite
                            )
                        }
                    }
                }

                // Centered scrollable greeting card (handles compact screens & large font scales gracefully)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val responsiveMetrics = ui.layout.LocalResponsiveWindowMetrics.current
                    Surface(
                        shape = RoundedCornerShape(responsiveMetrics.cardCornerRadiusDp.dp.coerceAtLeast(22.dp)),
                        color = Color(0x660B0F28),
                        border = BorderStroke(
                            width = 1.2.dp,
                            brush = Brush.linearGradient(
                                listOf(
                                    GoldBright.copy(alpha = 0.65f),
                                    SoftLavender.copy(alpha = 0.35f),
                                    Champagne.copy(alpha = 0.65f)
                                )
                            )
                        ),
                        modifier = Modifier
                            .widthIn(max = responsiveMetrics.dialogMaxWidthDp.dp)
                            .fillMaxWidth()
                            .graphicsLayer {
                                scaleX = cardScale
                                scaleY = cardScale
                            }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = if (responsiveMetrics.isNarrowScreen) 18.dp else 24.dp,
                                    vertical = if (responsiveMetrics.isUltraShortScreen) 18.dp else 28.dp
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Animated MAYUR harmonic crest
                            MayurCelebrationCrest(
                                phase = celebrationPhase,
                                reduceAnimations = reduceAnimations
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                text = "MAYUR",
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                letterSpacing = 3.2.sp,
                                color = Champagne.copy(alpha = 0.92f)
                            )

                            Spacer(modifier = Modifier.height(18.dp))

                            Text(
                                text = NewYear2027Policy.HEADING,
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 24.sp,
                                letterSpacing = 2.6.sp,
                                color = WarmWhite,
                                textAlign = TextAlign.Center
                            )

                            Spacer(modifier = Modifier.height(4.dp))

                            // Large illuminated golden/champagne 2027 numerals
                            Text(
                                text = NewYear2027Policy.YEAR_LABEL,
                                style = TextStyle(
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 78.sp,
                                    letterSpacing = 3.sp,
                                    brush = Brush.verticalGradient(
                                        listOf(WarmWhite, GoldBright, GoldWarm, Champagne)
                                    )
                                ),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.graphicsLayer {
                                    translationY = yearTranslateY
                                    alpha = shimmerAlpha
                                }
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            // Ornamental divider
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.54f)
                                    .height(1.5.dp)
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color.Transparent, GoldBright, Color.Transparent)
                                        )
                                    )
                            )

                            Spacer(modifier = Modifier.height(20.dp))

                            // Exact heartfelt New Year message
                            Text(
                                text = NewYear2027Policy.MESSAGE,
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.Normal,
                                fontSize = 14.5.sp,
                                lineHeight = 23.sp,
                                color = WarmWhite.copy(alpha = 0.94f),
                                textAlign = TextAlign.Center
                            )

                            Spacer(modifier = Modifier.height(20.dp))

                            Text(
                                text = "With love,",
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 12.5.sp,
                                color = SoftLavender,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Team MAYUR",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                letterSpacing = 0.8.sp,
                                color = GoldBright,
                                textAlign = TextAlign.Center
                            )

                            if (shareState is NewYear2027ShareState.Error) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = (shareState as NewYear2027ShareState.Error).message,
                                    fontFamily = PlusJakartaFontFamily,
                                    fontSize = 11.5.sp,
                                    color = Color(0xFFFCA5A5),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.testTag("ny2027_share_error")
                                )
                            }
                        }
                    }
                }

                // Bottom CTA Buttons
                val ctaResponsiveMetrics = ui.layout.LocalResponsiveWindowMetrics.current
                Column(
                    modifier = Modifier
                        .widthIn(max = ctaResponsiveMetrics.dialogMaxWidthDp.dp)
                        .fillMaxWidth()
                        .align(Alignment.CenterHorizontally)
                        .padding(horizontal = ctaResponsiveMetrics.horizontalPaddingDp.dp)
                        .padding(bottom = if (ctaResponsiveMetrics.isUltraShortScreen) 12.dp else 22.dp, top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(if (ctaResponsiveMetrics.isUltraShortScreen) 6.dp else 10.dp)
                ) {
                    Button(
                        onClick = triggerDismiss,
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoldBright,
                            contentColor = Color(0xFF101222)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .testTag("ny2027_celebrate_button")
                    ) {
                        Text(
                            text = NewYear2027Policy.PRIMARY_ACTION_LABEL,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.5.sp
                        )
                    }

                    val isExporting = shareState is NewYear2027ShareState.Exporting
                    OutlinedButton(
                        onClick = {
                            if (isExporting) return@OutlinedButton
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            shareState = NewYear2027ShareState.Exporting
                            scope.launch {
                                when (val result = exporter.exportHighResGreetingCard()) {
                                    is NewYear2027ShareState.Ready -> {
                                        shareState = result
                                        val shareIntent = exporter.buildShareIntent(result.uri)
                                        onShareLaunched?.invoke()
                                        runCatching { context.startActivity(shareIntent) }
                                    }
                                    is NewYear2027ShareState.Error -> {
                                        shareState = result
                                    }
                                    else -> Unit
                                }
                            }
                        },
                        enabled = !isExporting,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, Champagne.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Champagne),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("ny2027_share_button")
                    ) {
                        if (isExporting) {
                            CircularProgressIndicator(
                                color = Champagne,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Preparing Greeting Card…",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = NewYear2027Policy.SHARE_ACTION_LABEL,
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MayurCelebrationCrest(
    phase: Float,
    reduceAnimations: Boolean
) {
    Canvas(modifier = Modifier.size(64.dp)) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val maxR = size.minDimension / 2f
        val pulse = if (reduceAnimations) 0f else sin(phase * 2f * PI.toFloat() * 2f)

        drawCircle(
            brush = Brush.radialGradient(
                listOf(GoldBright.copy(alpha = 0.34f), Color.Transparent),
                center = c,
                radius = maxR
            ),
            center = c,
            radius = maxR
        )
        drawCircle(
            color = GoldBright.copy(alpha = 0.65f),
            radius = maxR * (0.76f + 0.04f * pulse),
            center = c,
            style = Stroke(width = 1.8.dp.toPx())
        )
        val barHeights = listOf(0.24f, 0.42f, 0.58f, 0.42f, 0.24f)
        val barW = size.width * 0.062f
        val gap = size.width * 0.042f
        val totalW = barHeights.size * barW + (barHeights.size - 1) * gap
        val startX = c.x - totalW / 2f
        barHeights.forEachIndexed { idx, base ->
            val wave = if (reduceAnimations) 1f else 1f + 0.16f * sin(phase * 2f * PI.toFloat() * 2f + idx * 0.9f)
            val bh = size.height * base * wave * 0.72f
            drawRoundRect(
                color = if (idx == 2) GoldBright else Champagne,
                topLeft = Offset(startX + idx * (barW + gap), c.y - bh / 2f),
                size = Size(barW, bh),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}

private fun DrawScope.drawFirework(
    spec: FireworkSpec,
    localPhase: Float,
    minDim: Float
) {
    val cx = spec.xFraction * size.width
    val cy = spec.yFraction * size.height
    val maxR = spec.radiusFraction * minDim

    if (localPhase < 0.28f) {
        // Ascending rocket light trail
        val t = FastOutSlowInEasing.transform(localPhase / 0.28f)
        val startY = cy + maxR * 1.65f
        val headY = startY + (cy - startY) * t
        val tailY = headY + maxR * 0.35f * (1f - t * 0.5f)
        drawLine(
            brush = Brush.verticalGradient(
                listOf(spec.primary.copy(alpha = 0.85f), Color.Transparent),
                startY = headY,
                endY = tailY
            ),
            start = Offset(cx, headY),
            end = Offset(cx, tailY),
            strokeWidth = 2.4.dp.toPx()
        )
        drawCircle(
            color = WarmWhite.copy(alpha = 0.95f),
            radius = 2.6.dp.toPx(),
            center = Offset(cx, headY)
        )
    } else {
        // Graceful blooming burst & sparkle fade
        val burstT = ((localPhase - 0.28f) / 0.72f).coerceIn(0f, 1f)
        val eased = 1f - (1f - burstT) * (1f - burstT)
        val fade = (1f - burstT).coerceIn(0f, 1f)
        val rayCount = 14
        val innerR = maxR * 0.14f + maxR * 0.34f * eased
        val outerR = maxR * 0.26f + maxR * 0.82f * eased

        drawCircle(
            brush = Brush.radialGradient(
                listOf(spec.primary.copy(alpha = 0.28f * fade), Color.Transparent),
                center = Offset(cx, cy),
                radius = outerR * 0.95f
            ),
            center = Offset(cx, cy),
            radius = outerR * 0.95f
        )

        for (i in 0 until rayCount) {
            val angle = (2.0 * PI * i) / rayCount
            val alt = if (i % 2 == 0) 1f else 0.74f
            val x1 = cx + (cos(angle) * innerR * alt).toFloat()
            val y1 = cy + (sin(angle) * innerR * alt).toFloat()
            val x2 = cx + (cos(angle) * outerR * alt).toFloat()
            val y2 = cy + (sin(angle) * outerR * alt).toFloat()
            val rayColor = if (i % 2 == 0) spec.primary else spec.secondary
            drawLine(
                color = rayColor.copy(alpha = fade * 0.82f),
                start = Offset(x1, y1),
                end = Offset(x2, y2),
                strokeWidth = (if (i % 2 == 0) 2.2f else 1.4f).dp.toPx()
            )
            drawCircle(
                color = WarmWhite.copy(alpha = fade * 0.92f),
                radius = (if (i % 2 == 0) 2.4f else 1.6f).dp.toPx(),
                center = Offset(x2, y2)
            )
        }
    }
}
