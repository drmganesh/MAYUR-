package ui.sleeptimer

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sleeptimer.SleepScheduleEntry
import com.example.sleeptimer.SleepTimerConfig
import com.example.sleeptimer.SleepTimerMode
import com.example.sleeptimer.SleepTimerScheduleMath
import com.example.sleeptimer.SleepTimerState
import com.example.sleeptimer.SleepTimerStatus
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import ui.theme.EditorialColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun SleepTimerCircularDial(
    state: SleepTimerState,
    config: SleepTimerConfig,
    colors: EditorialColors,
    modifier: Modifier = Modifier
) {
    val targetSweep = when {
        state.isActive -> (state.progressFraction * 360f).coerceIn(0f, 360f)
        config.selectedMode == SleepTimerMode.COUNTDOWN -> ((config.countdownMinutes / 120f).coerceIn(0.06f, 1f)) * 360f
        else -> 360f
    }
    val animatedSweep by animateFloatAsState(
        targetValue = targetSweep,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 240f),
        label = "sleep_dial_sweep"
    )

    val centerHeadline = when (state.status) {
        SleepTimerStatus.WAITING_TRACK_END -> "End of Song"
        SleepTimerStatus.WAITING_QUEUE_END -> "End of Queue"
        SleepTimerStatus.PAUSED -> SleepTimerScheduleMath.formatDurationCompact(state.pausedRemainingMs)
        SleepTimerStatus.FADING_OUT, SleepTimerStatus.RUNNING -> when (state.activeMode) {
            SleepTimerMode.TRACK_LIMIT -> "${state.tracksRemaining} ${if (state.tracksRemaining == 1) "song" else "songs"}"
            else -> SleepTimerScheduleMath.formatDurationCompact(state.remainingMs)
        }
        SleepTimerStatus.COMPLETED -> "Done"
        SleepTimerStatus.IDLE -> when (config.selectedMode) {
            SleepTimerMode.COUNTDOWN -> SleepTimerScheduleMath.formatDurationCompact(config.countdownMinutes * 60_000L)
            SleepTimerMode.SPECIFIC_TIME -> SleepTimerScheduleMath.formatClockTime(config.targetHour, config.targetMinute)
            SleepTimerMode.END_OF_SONG -> "Song End"
            SleepTimerMode.END_OF_QUEUE -> "Queue End"
            SleepTimerMode.TRACK_LIMIT -> "${config.trackLimitCount} ${if (config.trackLimitCount == 1) "song" else "songs"}"
        }
    }

    val statusBadge = when (state.status) {
        SleepTimerStatus.IDLE -> "Ready • ${config.selectedMode.shortLabel}"
        SleepTimerStatus.RUNNING -> "Active • ${state.activeAction.shortLabel}"
        SleepTimerStatus.PAUSED -> "Paused • Tap Resume"
        SleepTimerStatus.FADING_OUT -> "Fading out • ${(state.fadeProgress * 100).toInt()}%"
        SleepTimerStatus.WAITING_TRACK_END -> "Stops after current track"
        SleepTimerStatus.WAITING_QUEUE_END -> "Stops at end of queue"
        SleepTimerStatus.COMPLETED -> "Playback stopped"
    }

    Box(
        modifier = modifier
            .size(198.dp)
            .testTag("sleep_timer_dial"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(190.dp)) {
            val strokePx = 12.dp.toPx()
            val inset = strokePx / 2f + 6.dp.toPx()
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = arcSize.width / 2f

            // Ambient soft glow ring behind the track
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        colors.accentStrong.copy(alpha = if (state.isActive) 0.18f else 0.08f),
                        colors.accentStrong.copy(alpha = 0f)
                    ),
                    center = center,
                    radius = radius + 16.dp.toPx()
                ),
                radius = radius + 16.dp.toPx(),
                center = center
            )

            // Background track
            drawArc(
                color = colors.cardBorder.copy(alpha = 0.7f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            // Active progress arc
            if (animatedSweep > 0.5f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            colors.accentStrong.copy(alpha = 0.65f),
                            colors.accentStrong,
                            colors.accentStrong.copy(alpha = 0.85f)
                        ),
                        center = center
                    ),
                    startAngle = -90f,
                    sweepAngle = animatedSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )

                // Thumb indicator dot at sweep endpoint
                val angleRad = ((-90f + animatedSweep) * PI / 180.0)
                val dotCenter = Offset(
                    x = center.x + (radius * cos(angleRad)).toFloat(),
                    y = center.y + (radius * sin(angleRad)).toFloat()
                )
                drawCircle(color = colors.surface, radius = 8.dp.toPx(), center = dotCenter)
                drawCircle(color = colors.accentStrong, radius = 5.dp.toPx(), center = dotCenter)
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Rounded.Bedtime,
                contentDescription = null,
                tint = colors.accentStrong,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = centerHeadline,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = if (centerHeadline.length > 8) 20.sp else 28.sp,
                color = colors.textPrimary,
                maxLines = 1,
                modifier = Modifier.testTag("sleep_timer_remaining_text")
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = statusBadge,
                fontFamily = PlusJakartaFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                color = if (state.isActive) colors.accentStrong else colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("sleep_timer_status_badge")
            )
        }
    }
}

@Composable
internal fun SavedSleepScheduleRow(
    schedule: SleepScheduleEntry,
    colors: EditorialColors,
    onToggleEnabled: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val timeText = SleepTimerScheduleMath.formatClockTime(schedule.hour, schedule.minute)
    val repeatText = SleepTimerScheduleMath.formatRepeatSummary(schedule.repeatMode, schedule.daysOfWeek)
    val fadeLabel = if (schedule.fadeDurationSeconds > 0) " • ${schedule.fadeDurationSeconds}s fade" else ""

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceElevated,
        border = BorderStroke(1.dp, if (schedule.enabled) colors.accentStrong.copy(alpha = 0.4f) else colors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sleep_schedule_row_${schedule.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Schedule,
                contentDescription = null,
                tint = if (schedule.enabled) colors.accentStrong else colors.textMuted,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$timeText • ${schedule.label}",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$repeatText • ${schedule.action.shortLabel}$fadeLabel",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 11.5.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(
                checked = schedule.enabled,
                onCheckedChange = onToggleEnabled,
                modifier = Modifier.testTag("sleep_schedule_switch_${schedule.id}")
            )
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("sleep_schedule_delete_${schedule.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete schedule ${schedule.label}",
                    tint = colors.textMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
