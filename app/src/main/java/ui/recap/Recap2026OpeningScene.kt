package ui.recap

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.recap.Recap2026Snapshot
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

private val OPENING_SCENES = listOf(
    "Every song tells a story.",
    "Every replay became a memory.",
    "Your 2026 had its own soundtrack.",
    "Let's discover what your year sounded like."
)

/**
 * Full-screen, short, skippable cinematic opening sequence for MAYUR 2026 Recap.
 * Builds anticipation with an animated MAYUR acoustic emblem, dynamic scenes, and a
 * personalized greeting from the user's real listening identity — never forcing the user to wait.
 */
@Composable
fun Recap2026OpeningScene(
    snapshot: Recap2026Snapshot,
    reduceAnimations: Boolean,
    onBeginStory: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val identity = snapshot.visualIdentity
    val accent = Color(identity.accentColorArgb)
    val textPrimary = Color(identity.textPrimaryArgb)
    val textSecondary = Color(identity.textSecondaryArgb)

    var sceneIndex by remember { mutableIntStateOf(if (reduceAnimations) OPENING_SCENES.lastIndex else 0) }
    var emblemEntered by remember { mutableStateOf(reduceAnimations) }

    LaunchedEffect(reduceAnimations) {
        emblemEntered = true
        if (!reduceAnimations) {
            for (next in 1 until OPENING_SCENES.size) {
                delay(1_450L)
                sceneIndex = next
            }
        }
    }

    val logoScale by animateFloatAsState(
        targetValue = if (emblemEntered) 1f else 0.72f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessLow),
        label = "opening_logo_scale"
    )

    val pulsePhase = if (reduceAnimations) {
        0.5f
    } else {
        val transition = rememberInfiniteTransition(label = "opening_emblem_pulse")
        val anim by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4_200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "opening_pulse_phase"
        )
        anim
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (sceneIndex < OPENING_SCENES.lastIndex) {
                    sceneIndex += 1
                } else {
                    onBeginStory()
                }
            }
            .testTag("recap_opening_scene")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar: chapter label + Skip Intro
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "MAYUR • 2026 RECAP",
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 1.6.sp,
                    color = accent
                )
                TextButton(
                    onClick = onSkip,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("recap_skip_intro_button")
                ) {
                    Text(
                        text = "Skip Intro",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp,
                        color = textSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Animated MAYUR Geometric Emblem Reveal
            Box(
                modifier = Modifier
                    .size(164.dp)
                    .graphicsLayer {
                        scaleX = logoScale
                        scaleY = logoScale
                    },
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val maxR = size.minDimension / 2f
                    // Ambient halo
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(accent.copy(alpha = 0.34f), Color.Transparent),
                            center = c,
                            radius = maxR
                        ),
                        center = c,
                        radius = maxR
                    )
                    // Concentric breathing rings
                    drawCircle(
                        color = accent.copy(alpha = 0.42f),
                        radius = maxR * (0.74f + 0.04f * sin(pulsePhase)),
                        center = c,
                        style = Stroke(width = 2.2f)
                    )
                    drawCircle(
                        color = textPrimary.copy(alpha = 0.24f),
                        radius = maxR * (0.58f + 0.03f * sin(pulsePhase + 1.8f)),
                        center = c,
                        style = Stroke(width = 1.6f)
                    )
                    // Original 5-bar MAYUR harmonic crest
                    val barCount = 5
                    val barW = size.width * 0.055f
                    val gap = size.width * 0.04f
                    val totalW = barCount * barW + (barCount - 1) * gap
                    val startX = c.x - totalW / 2f
                    val baseHeights = listOf(0.24f, 0.42f, 0.56f, 0.42f, 0.24f)
                    baseHeights.forEachIndexed { idx, baseH ->
                        val wave = 1f + 0.22f * sin(pulsePhase * 1.4f + idx * 0.9f)
                        val barH = size.height * baseH * wave * 0.72f
                        drawRoundRect(
                            color = if (idx == 2) accent else textPrimary,
                            topLeft = Offset(startX + idx * (barW + gap), c.y - barH / 2f),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Personalised Greeting Badge
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = accent.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                    Text(
                        text = "Built for ${snapshot.personality.title}",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        color = accent
                    )
                }
            }

            Spacer(modifier = Modifier.height(26.dp))

            // Staggered Cinematic Typography Scene
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(118.dp),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = sceneIndex,
                    transitionSpec = {
                        (slideInVertically { it / 3 } + fadeIn(tween(340))) togetherWith
                            (slideOutVertically { -it / 4 } + fadeOut(tween(220)))
                    },
                    label = "opening_line_transition"
                ) { idx ->
                    Text(
                        text = OPENING_SCENES[idx],
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 31.sp,
                        lineHeight = 37.sp,
                        textAlign = TextAlign.Center,
                        color = textPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }

            // Scene progress pips
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OPENING_SCENES.indices.forEach { idx ->
                    Surface(
                        shape = RoundedCornerShape(99.dp),
                        color = if (idx == sceneIndex) accent else textSecondary.copy(alpha = 0.30f),
                        modifier = Modifier
                            .height(4.dp)
                            .width(if (idx == sceneIndex) 26.dp else 8.dp)
                    ) {}
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            Button(
                onClick = onBeginStory,
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = Color(0xFF0E1016)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .testTag("recap_begin_story_button")
            ) {
                Text(
                    text = "Start My 2026 Story",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.5.sp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Tap anywhere to advance • 100% on-device",
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.sp,
                color = textSecondary.copy(alpha = 0.8f)
            )
        }
    }
}
