package ui.sleeptimer

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.sleeptimer.SleepScheduleEntry
import com.example.sleeptimer.SleepScheduleRepeatMode
import com.example.sleeptimer.SleepTimerAction
import com.example.sleeptimer.SleepTimerController
import com.example.sleeptimer.SleepTimerDefaults
import com.example.sleeptimer.SleepTimerMode
import com.example.sleeptimer.SleepTimerScheduleMath
import com.example.sleeptimer.SleepTimerStatus
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import ui.theme.EditorialColors
import kotlin.math.roundToInt

/**
 * Full-featured, responsive Sleep Timer sheet matching MAYUR's editorial visual design.
 * Supports Countdown, End of Song, End of Queue, Specific Time (+ recurring schedules), Track Limit,
 * smooth fade-out controls, completion actions, reminders, and active timer controls.
 */
@Composable
fun SleepTimerSheetContent(
    controller: SleepTimerController,
    currentSongTitle: String?,
    remainingQueueTracks: Int,
    colors: EditorialColors,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by controller.state.collectAsStateWithLifecycle()
    val config by controller.config.collectAsStateWithLifecycle()

    var showCustomFadeSlider by remember {
        mutableStateOf(config.fadeDurationSeconds !in SleepTimerDefaults.FADE_PRESET_SECONDS)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 6.dp)
            .testTag("sleep_timer_sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Sleep Timer",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 21.sp,
                    color = colors.textPrimary
                )
                Text(
                    text = if (state.exactAlarmAvailable) "Exact clock scheduling ready"
                    else "Doze-aware scheduling active",
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 11.5.sp,
                    color = colors.textSecondary
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("sleep_timer_close_btn")
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Close Sleep Timer", tint = colors.textSecondary)
            }
        }

        // Circular Countdown Dial
        BoxCenter {
            SleepTimerCircularDial(
                state = state,
                config = config,
                colors = colors
            )
        }

        // Primary Start / Pause / Resume / Cancel / +5 min Action Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when {
                !state.isActive -> {
                    Button(
                        onClick = { controller.startFromCurrentConfig() },
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("sleep_timer_start_btn")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Start Timer", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold)
                    }
                }
                state.status == SleepTimerStatus.PAUSED -> {
                    Button(
                        onClick = { controller.resumeTimer() },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("sleep_timer_resume_btn")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Resume", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { controller.cancelTimer() },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("sleep_timer_cancel_btn")
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Cancel", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold)
                    }
                }
                else -> {
                    if (state.activeMode == SleepTimerMode.COUNTDOWN) {
                        OutlinedButton(
                            onClick = { controller.pauseTimer() },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("sleep_timer_pause_btn")
                        ) {
                            Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Pause", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (state.activeMode == SleepTimerMode.COUNTDOWN || state.activeMode == SleepTimerMode.SPECIFIC_TIME) {
                        OutlinedButton(
                            onClick = { controller.extendActiveTimerByMinutes(5) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("sleep_timer_extend_btn")
                        ) {
                            Text("+5m", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold)
                        }
                    }
                    Button(
                        onClick = { controller.cancelTimer() },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("sleep_timer_cancel_btn")
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Cancel", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Timer Mode Selector
        SectionLabel("TIMER MODE", colors)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SleepTimerMode.entries.forEach { mode ->
                FilterChip(
                    selected = config.selectedMode == mode,
                    onClick = { controller.updateConfig { it.copy(selectedMode = mode) } },
                    label = {
                        Text(mode.label, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    },
                    modifier = Modifier.testTag("sleep_mode_${mode.name.lowercase()}")
                )
            }
        }

        // Mode-Specific Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.surfaceElevated,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            AnimatedContent(
                targetState = config.selectedMode,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "sleep_mode_body"
            ) { mode ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (mode) {
                        SleepTimerMode.COUNTDOWN -> {
                            Text(
                                text = "Quick presets",
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = colors.textSecondary
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SleepTimerDefaults.QUICK_DURATION_MINUTES.forEach { mins ->
                                    FilterChip(
                                        selected = config.countdownMinutes == mins,
                                        onClick = {
                                            controller.updateConfig { it.copy(countdownMinutes = mins) }
                                        },
                                        label = {
                                            Text("${mins}m", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold)
                                        },
                                        modifier = Modifier.testTag("sleep_preset_${mins}m")
                                    )
                                }
                            }
                            val hrs = config.countdownMinutes / 60
                            val remMins = config.countdownMinutes % 60
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                ValueStepper(
                                    label = "Hours",
                                    valueText = "$hrs h",
                                    colors = colors,
                                    onDecrement = {
                                        controller.updateConfig { it.copy(countdownMinutes = (it.countdownMinutes - 60).coerceAtLeast(1)) }
                                    },
                                    onIncrement = {
                                        controller.updateConfig { it.copy(countdownMinutes = (it.countdownMinutes + 60).coerceAtMost(SleepTimerDefaults.MAX_COUNTDOWN_MINUTES)) }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                ValueStepper(
                                    label = "Minutes",
                                    valueText = "$remMins m",
                                    colors = colors,
                                    onDecrement = {
                                        controller.updateConfig { it.copy(countdownMinutes = (it.countdownMinutes - 1).coerceAtLeast(1)) }
                                    },
                                    onIncrement = {
                                        controller.updateConfig { it.copy(countdownMinutes = (it.countdownMinutes + 1).coerceAtMost(SleepTimerDefaults.MAX_COUNTDOWN_MINUTES)) }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        SleepTimerMode.END_OF_SONG -> {
                            Text(
                                text = currentSongTitle?.let { "Playback will stop after \"$it\" finishes." }
                                    ?: "Playback will stop right after the current song finishes.",
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 13.sp,
                                color = colors.textPrimary
                            )
                        }

                        SleepTimerMode.END_OF_QUEUE -> {
                            val queueDesc = if (remainingQueueTracks > 0) {
                                "$remainingQueueTracks track(s) remaining in your current queue."
                            } else {
                                "Will stop when the active queue reaches its end (Repeat Off)."
                            }
                            Text(
                                text = queueDesc,
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 13.sp,
                                color = colors.textPrimary
                            )
                        }

                        SleepTimerMode.TRACK_LIMIT -> {
                            ValueStepper(
                                label = "Stop after additional tracks",
                                valueText = "${config.trackLimitCount} ${if (config.trackLimitCount == 1) "track" else "tracks"}",
                                colors = colors,
                                onDecrement = {
                                    controller.updateConfig { it.copy(trackLimitCount = (it.trackLimitCount - 1).coerceAtLeast(1)) }
                                },
                                onIncrement = {
                                    controller.updateConfig { it.copy(trackLimitCount = (it.trackLimitCount + 1).coerceAtMost(SleepTimerDefaults.MAX_TRACK_LIMIT)) }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        SleepTimerMode.SPECIFIC_TIME -> {
                            Text(
                                text = "Scheduled stop at ${SleepTimerScheduleMath.formatClockTime(config.targetHour, config.targetMinute)}",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = colors.textPrimary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                ValueStepper(
                                    label = "Hour",
                                    valueText = config.targetHour.toString().padStart(2, '0'),
                                    colors = colors,
                                    onDecrement = {
                                        controller.updateConfig { it.copy(targetHour = (it.targetHour + 23) % 24) }
                                    },
                                    onIncrement = {
                                        controller.updateConfig { it.copy(targetHour = (it.targetHour + 1) % 24) }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                ValueStepper(
                                    label = "Minute",
                                    valueText = config.targetMinute.toString().padStart(2, '0'),
                                    colors = colors,
                                    onDecrement = {
                                        controller.updateConfig { it.copy(targetMinute = (it.targetMinute + 59) % 60) }
                                    },
                                    onIncrement = {
                                        controller.updateConfig { it.copy(targetMinute = (it.targetMinute + 1) % 60) }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SleepScheduleRepeatMode.entries.forEach { repeat ->
                                    FilterChip(
                                        selected = config.repeatMode == repeat,
                                        onClick = { controller.updateConfig { it.copy(repeatMode = repeat) } },
                                        label = { Text(repeat.label, fontSize = 11.5.sp, fontFamily = PlusJakartaFontFamily) }
                                    )
                                }
                            }
                            if (config.repeatMode == SleepScheduleRepeatMode.CUSTOM_DAYS) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    (1..7).forEach { day ->
                                        val selected = day in config.customDaysOfWeek
                                        Surface(
                                            onClick = {
                                                controller.updateConfig { cfg ->
                                                    val next = if (selected && cfg.customDaysOfWeek.size > 1) {
                                                        cfg.customDaysOfWeek - day
                                                    } else {
                                                        cfg.customDaysOfWeek + day
                                                    }
                                                    cfg.copy(customDaysOfWeek = next)
                                                }
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (selected) colors.accentPill else colors.surface,
                                            border = BorderStroke(1.dp, if (selected) colors.accentStrong else colors.cardBorder),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text(
                                                text = SleepTimerScheduleMath.dayInitial(day),
                                                fontFamily = OutfitFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = if (selected) colors.onAccentPill else colors.textSecondary,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    controller.saveSchedule(
                                        SleepScheduleEntry(
                                            label = "Bedtime",
                                            hour = config.targetHour,
                                            minute = config.targetMinute,
                                            repeatMode = config.repeatMode,
                                            daysOfWeek = config.customDaysOfWeek,
                                            enabled = true,
                                            fadeDurationSeconds = config.fadeDurationSeconds,
                                            action = config.action,
                                            reminderMinutesBefore = config.reminderMinutesBefore,
                                            clearQueueOnStop = config.clearQueueOnStop
                                        )
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("sleep_save_schedule_btn")
                            ) {
                                Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Save Recurring Schedule", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Fade-Out Duration
        SectionLabel("FADE-OUT BEFORE STOP", colors)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SleepTimerDefaults.FADE_PRESET_SECONDS.forEach { sec ->
                FilterChip(
                    selected = !showCustomFadeSlider && config.fadeDurationSeconds == sec,
                    onClick = {
                        showCustomFadeSlider = false
                        controller.updateConfig { it.copy(fadeDurationSeconds = sec) }
                    },
                    label = {
                        Text(if (sec == 0) "Off" else "${sec}s", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    },
                    modifier = Modifier.testTag("sleep_fade_${sec}s")
                )
            }
            FilterChip(
                selected = showCustomFadeSlider,
                onClick = { showCustomFadeSlider = true },
                label = { Text("Custom", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
            )
        }
        if (showCustomFadeSlider) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Slider(
                    value = config.fadeDurationSeconds.toFloat(),
                    onValueChange = { v ->
                        controller.updateConfig { it.copy(fadeDurationSeconds = v.roundToInt()) }
                    },
                    valueRange = 0f..180f,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${config.fadeDurationSeconds}s",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                    fontSize = 13.sp
                )
            }
        }

        // Completion Action Selector
        SectionLabel("WHEN TIMER ENDS", colors)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SleepTimerAction.entries.forEach { act ->
                FilterChip(
                    selected = config.action == act,
                    onClick = { controller.updateConfig { it.copy(action = act) } },
                    label = { Text(act.shortLabel, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp) },
                    modifier = Modifier.testTag("sleep_action_${act.name.lowercase()}")
                )
            }
        }

        // Smart Sleep Options (Reminder + Optional Clear Queue toggle)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.surfaceElevated,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Sleep reminder before stop",
                    fontFamily = PlusJakartaFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    color = colors.textPrimary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SleepTimerDefaults.REMINDER_PRESET_MINUTES.forEach { mins ->
                        FilterChip(
                            selected = config.reminderMinutesBefore == mins,
                            onClick = { controller.updateConfig { it.copy(reminderMinutesBefore = mins) } },
                            label = { Text(if (mins == 0) "Off" else "${mins}m", fontSize = 11.5.sp, fontFamily = PlusJakartaFontFamily) }
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable {
                            controller.updateConfig { it.copy(clearQueueOnStop = !it.clearQueueOnStop) }
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Clear queue on stop",
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Off by default so your queue stays safe",
                            fontFamily = PlusJakartaFontFamily,
                            fontSize = 11.sp,
                            color = colors.textSecondary
                        )
                    }
                    Switch(
                        checked = config.clearQueueOnStop,
                        onCheckedChange = { checked ->
                            controller.updateConfig { it.copy(clearQueueOnStop = checked) }
                        },
                        modifier = Modifier.testTag("sleep_clear_queue_switch")
                    )
                }
            }
        }

        // Saved Schedules
        if (config.schedules.isNotEmpty()) {
            SectionLabel("SAVED SCHEDULES", colors)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                config.schedules.forEach { sched ->
                    SavedSleepScheduleRow(
                        schedule = sched,
                        colors = colors,
                        onToggleEnabled = { enabled -> controller.toggleScheduleEnabled(sched.id, enabled) },
                        onDelete = { controller.deleteSchedule(sched.id) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun BoxCenter(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center
    ) {
        content()
    }
}

@Composable
private fun SectionLabel(text: String, colors: EditorialColors) {
    Text(
        text = text,
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 11.sp,
        letterSpacing = 0.8.sp,
        color = colors.textSecondary,
        modifier = Modifier.padding(top = 2.dp)
    )
}

@Composable
private fun ValueStepper(
    label: String,
    valueText: String,
    colors: EditorialColors,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.cardBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                fontFamily = PlusJakartaFontFamily,
                fontSize = 11.sp,
                color = colors.textSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onDecrement) {
                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease $label", tint = colors.textPrimary)
                }
                Text(
                    text = valueText,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = colors.textPrimary
                )
                IconButton(onClick = onIncrement) {
                    Icon(Icons.Rounded.Add, contentDescription = "Increase $label", tint = colors.textPrimary)
                }
            }
        }
    }
}
