package ui.motion

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.motion.EffectiveMotionState
import domain.motion.GestureTransitionAxis
import domain.motion.GestureTransitionConfig
import domain.motion.GestureTransitionStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ui.theme.EditorialColors

/**
 * Interactive preview stage powered by the EXACT same [InteractiveGestureTransitionBox],
 * [GestureTransitionMath], and [applyGestureTransitionTransform] used in live app gestures.
 *
 * Users can:
 * - Drag directly on the stage to feel the transition under their finger
 * - Tap **Preview** to run a single forward/reverse pass
 * - Toggle **Repeat** to loop continuously while tuning sliders
 * - Toggle **Compare** to run two transition styles side-by-side in sync
 * - Tap **Apply** to activate the previewed style globally
 */
@Composable
fun GestureTransitionPreviewStage(
    primaryStyle: GestureTransitionStyle,
    compareStyle: GestureTransitionStyle,
    config: GestureTransitionConfig,
    motionState: EffectiveMotionState,
    colors: EditorialColors,
    compareMode: Boolean,
    onToggleCompare: () -> Unit,
    onApplyPrimary: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var animatedProgress by remember { mutableFloatStateOf(0f) }
    var isAutoPlaying by remember { mutableStateOf(false) }
    var repeatEnabled by remember { mutableStateOf(false) }
    var replayTrigger by remember { mutableIntStateOf(0) }
    var swapped by remember { mutableStateOf(false) }
    var dragOrigin by remember { mutableStateOf(Offset(0.75f, 0.5f)) }
    var liveDragProgress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(replayTrigger, repeatEnabled, primaryStyle, compareStyle, config.animationSpeed) {
        if (replayTrigger == 0 && !repeatEnabled) return@LaunchedEffect
        isAutoPlaying = true
        do {
            val dur = config.resolvedDurationMs(520, motionState).coerceAtLeast(220)
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = if (primaryStyle == GestureTransitionStyle.ELASTIC || primaryStyle == GestureTransitionStyle.SPRING) {
                    spring(
                        dampingRatio = config.springDampingRatio(primaryStyle),
                        stiffness = config.springStiffness(primaryStyle)
                    )
                } else {
                    tween(durationMillis = dur, easing = SonoraMotionSpecs.EmphasizedDecelerate)
                }
            ) { value, _ ->
                animatedProgress = value.coerceIn(-1f, 1f)
            }
            swapped = !swapped
            animatedProgress = 0f
            if (repeatEnabled) delay(520L)
        } while (repeatEnabled)
        isAutoPlaying = false
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!compareMode) {
            InteractiveGestureTransitionBox(
                style = primaryStyle,
                config = config,
                motionState = motionState,
                axis = GestureTransitionAxis.HORIZONTAL,
                progressOverride = if (isAutoPlaying) animatedProgress else null,
                originOverride = if (isAutoPlaying) dragOrigin else null,
                onProgressChanged = { p -> liveDragProgress = p },
                onCommitForward = { swapped = !swapped },
                onCommitBackward = { swapped = !swapped },
                outgoingContent = {
                    PreviewMusicCard(
                        title = if (swapped) "Midnight Echoes" else "Monsoon Horizon",
                        subtitle = if (swapped) "Now Playing • ${primaryStyle.label}" else "Drag left/right or tap Preview",
                        badge = primaryStyle.shortLabel.uppercase(),
                        accentStart = colors.accentStrong,
                        accentEnd = colors.accentPill,
                        colors = colors
                    )
                },
                incomingContent = {
                    PreviewMusicCard(
                        title = if (swapped) "Monsoon Horizon" else "Midnight Echoes",
                        subtitle = "Next Track • ${primaryStyle.label}",
                        badge = primaryStyle.shortLabel.uppercase(),
                        accentStart = colors.accentPill,
                        accentEnd = colors.accentStrong,
                        colors = colors
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .testTag("gesture_preview_stage")
            )
            val pct = (kotlin.math.abs(if (isAutoPlaying) animatedProgress else liveDragProgress) * 100f).toInt().coerceIn(0, 100)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (pct > 0) "FingerFlow tracking live" else "Drag card left or right to feel ${primaryStyle.shortLabel}",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 11.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "$pct%",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = if (pct > 0) colors.accentStrong else colors.textSecondary,
                    modifier = Modifier.testTag("gesture_preview_progress_label")
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "A · ${primaryStyle.shortLabel}",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = colors.accentStrong,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    InteractiveGestureTransitionBox(
                        style = primaryStyle,
                        config = config,
                        motionState = motionState,
                        axis = GestureTransitionAxis.HORIZONTAL,
                        progressOverride = if (isAutoPlaying) animatedProgress else null,
                        originOverride = if (isAutoPlaying) dragOrigin else null,
                        onCommitForward = { swapped = !swapped },
                        onCommitBackward = { swapped = !swapped },
                        outgoingContent = {
                            PreviewMusicCard(
                                title = if (swapped) "Track B" else "Track A",
                                subtitle = primaryStyle.shortLabel,
                                badge = "A",
                                accentStart = colors.accentStrong,
                                accentEnd = colors.accentPill,
                                colors = colors,
                                compact = true
                            )
                        },
                        incomingContent = {
                            PreviewMusicCard(
                                title = if (swapped) "Track A" else "Track B",
                                subtitle = primaryStyle.shortLabel,
                                badge = "A",
                                accentStart = colors.accentPill,
                                accentEnd = colors.accentStrong,
                                colors = colors,
                                compact = true
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(126.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .testTag("gesture_compare_stage_a")
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "B · ${compareStyle.shortLabel}",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    InteractiveGestureTransitionBox(
                        style = compareStyle,
                        config = config,
                        motionState = motionState,
                        axis = GestureTransitionAxis.HORIZONTAL,
                        progressOverride = if (isAutoPlaying) animatedProgress else null,
                        originOverride = if (isAutoPlaying) dragOrigin else null,
                        onCommitForward = { swapped = !swapped },
                        onCommitBackward = { swapped = !swapped },
                        outgoingContent = {
                            PreviewMusicCard(
                                title = if (swapped) "Track B" else "Track A",
                                subtitle = compareStyle.shortLabel,
                                badge = "B",
                                accentStart = colors.textSecondary.copy(alpha = 0.6f),
                                accentEnd = colors.accentPill,
                                colors = colors,
                                compact = true
                            )
                        },
                        incomingContent = {
                            PreviewMusicCard(
                                title = if (swapped) "Track A" else "Track B",
                                subtitle = compareStyle.shortLabel,
                                badge = "B",
                                accentStart = colors.accentPill,
                                accentEnd = colors.textSecondary.copy(alpha = 0.6f),
                                colors = colors,
                                compact = true
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(126.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .testTag("gesture_compare_stage_b")
                    )
                }
            }
        }

        // Control row: Preview / Repeat / Compare / Apply
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = {
                    dragOrigin = Offset(if (swapped) 0.25f else 0.78f, 0.5f)
                    replayTrigger += 1
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accentStrong,
                    contentColor = colors.onAccentStrong
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("gesture_preview_play_button")
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Preview transition", modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Preview", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (repeatEnabled) colors.accentPill else colors.surfaceTinted,
                border = BorderStroke(1.dp, if (repeatEnabled) colors.accentStrong else colors.cardBorder),
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                        repeatEnabled = !repeatEnabled
                        if (repeatEnabled) {
                            scope.launch { replayTrigger += 1 }
                        }
                    }
                    .testTag("gesture_preview_repeat_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Replay,
                        contentDescription = if (repeatEnabled) "Stop repeating preview" else "Repeat preview",
                        tint = if (repeatEnabled) colors.accentStrong else colors.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (compareMode) colors.accentPill else colors.surfaceTinted,
                border = BorderStroke(1.dp, if (compareMode) colors.accentStrong else colors.cardBorder),
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                        onToggleCompare()
                        replayTrigger += 1
                    }
                    .testTag("gesture_preview_compare_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.CompareArrows,
                        contentDescription = "Compare two transition styles",
                        tint = if (compareMode) colors.accentStrong else colors.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            OutlinedButton(
                onClick = onApplyPrimary,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, colors.accentStrong.copy(alpha = 0.6f)),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("gesture_preview_apply_button")
            ) {
                Icon(Icons.Rounded.Check, contentDescription = "Apply style", tint = colors.accentStrong, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Apply", fontFamily = PlusJakartaFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = colors.accentStrong)
            }
        }
    }
}

@Composable
private fun PreviewMusicCard(
    title: String,
    subtitle: String,
    badge: String,
    accentStart: Color,
    accentEnd: Color,
    colors: EditorialColors,
    compact: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(if (compact) 18.dp else 20.dp),
        border = BorderStroke(1.dp, colors.cardBorder),
        color = colors.surfaceTinted,
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        listOf(
                            accentStart.copy(alpha = 0.24f),
                            accentEnd.copy(alpha = 0.14f),
                            colors.surfaceTinted
                        )
                    )
                )
                .padding(if (compact) 12.dp else 16.dp)
        ) {
            Column(
                modifier = Modifier.align(Alignment.CenterStart),
                verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = accentStart.copy(alpha = 0.18f)
                ) {
                    Text(
                        text = badge,
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        letterSpacing = 0.8.sp,
                        color = colors.accentStrong,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Text(
                    text = title,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (compact) 15.sp else 18.sp,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = if (compact) 11.sp else 12.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
