package com.example.sleeptimer

import androidx.compose.runtime.Immutable
import java.util.UUID

enum class SleepTimerMode(val label: String, val shortLabel: String) {
    COUNTDOWN("Countdown", "Countdown"),
    END_OF_SONG("End of Song", "Song end"),
    END_OF_QUEUE("End of Queue", "Queue end"),
    SPECIFIC_TIME("Specific Time", "At time"),
    TRACK_LIMIT("Track Limit", "Tracks")
}

enum class SleepTimerAction(val label: String, val shortLabel: String) {
    PAUSE("Pause playback", "Pause"),
    STOP("Stop playback", "Stop"),
    STOP_AFTER_CURRENT_TRACK("Stop after current track", "After track"),
    FADE_OUT_AND_PAUSE("Fade out and pause", "Fade & Pause"),
    FADE_OUT_AND_STOP("Fade out and stop", "Fade & Stop");

    val usesFadeOut: Boolean
        get() = this == FADE_OUT_AND_PAUSE || this == FADE_OUT_AND_STOP

    val isStopPlayback: Boolean
        get() = this == STOP || this == STOP_AFTER_CURRENT_TRACK || this == FADE_OUT_AND_STOP
}

enum class SleepTimerStatus {
    IDLE,
    RUNNING,
    PAUSED,
    FADING_OUT,
    WAITING_TRACK_END,
    WAITING_QUEUE_END,
    COMPLETED;

    val isActive: Boolean
        get() = this == RUNNING ||
            this == PAUSED ||
            this == FADING_OUT ||
            this == WAITING_TRACK_END ||
            this == WAITING_QUEUE_END
}

enum class SleepScheduleRepeatMode(val label: String) {
    ONE_TIME("One-time"),
    DAILY("Daily"),
    WEEKDAYS("Weekdays"),
    CUSTOM_DAYS("Custom days")
}

@Immutable
data class SleepScheduleEntry(
    val id: String = UUID.randomUUID().toString(),
    val label: String = "Bedtime",
    val hour: Int = 23,
    val minute: Int = 0,
    val repeatMode: SleepScheduleRepeatMode = SleepScheduleRepeatMode.DAILY,
    /** ISO-8601 day-of-week values: 1 = Monday .. 7 = Sunday. */
    val daysOfWeek: Set<Int> = setOf(1, 2, 3, 4, 5, 6, 7),
    val enabled: Boolean = true,
    val fadeDurationSeconds: Int = 30,
    val action: SleepTimerAction = SleepTimerAction.FADE_OUT_AND_PAUSE,
    val reminderMinutesBefore: Int = 2,
    val clearQueueOnStop: Boolean = false,
    val zoneId: String = ""
) {
    fun normalized(): SleepScheduleEntry {
        val safeDays = when (repeatMode) {
            SleepScheduleRepeatMode.WEEKDAYS -> setOf(1, 2, 3, 4, 5)
            SleepScheduleRepeatMode.DAILY -> setOf(1, 2, 3, 4, 5, 6, 7)
            SleepScheduleRepeatMode.CUSTOM_DAYS -> daysOfWeek.filter { it in 1..7 }.toSet().ifEmpty { setOf(1, 2, 3, 4, 5, 6, 7) }
            SleepScheduleRepeatMode.ONE_TIME -> emptySet()
        }
        return copy(
            label = label.trim().ifBlank { "Sleep Schedule" }.take(32),
            hour = hour.coerceIn(0, 23),
            minute = minute.coerceIn(0, 59),
            daysOfWeek = safeDays,
            fadeDurationSeconds = fadeDurationSeconds.coerceIn(0, SleepTimerDefaults.MAX_FADE_SECONDS),
            reminderMinutesBefore = reminderMinutesBefore.coerceIn(0, SleepTimerDefaults.MAX_REMINDER_MINUTES)
        )
    }
}

@Immutable
data class SleepTimerConfig(
    val selectedMode: SleepTimerMode = SleepTimerMode.COUNTDOWN,
    val countdownMinutes: Int = 30,
    val targetHour: Int = 23,
    val targetMinute: Int = 0,
    val repeatMode: SleepScheduleRepeatMode = SleepScheduleRepeatMode.ONE_TIME,
    val customDaysOfWeek: Set<Int> = setOf(1, 2, 3, 4, 5),
    val trackLimitCount: Int = 3,
    val fadeDurationSeconds: Int = 15,
    val action: SleepTimerAction = SleepTimerAction.FADE_OUT_AND_PAUSE,
    val reminderMinutesBefore: Int = 2,
    val clearQueueOnStop: Boolean = false,
    val schedules: List<SleepScheduleEntry> = emptyList()
) {
    fun normalized(): SleepTimerConfig = copy(
        countdownMinutes = countdownMinutes.coerceIn(1, SleepTimerDefaults.MAX_COUNTDOWN_MINUTES),
        targetHour = targetHour.coerceIn(0, 23),
        targetMinute = targetMinute.coerceIn(0, 59),
        customDaysOfWeek = customDaysOfWeek.filter { it in 1..7 }.toSet().ifEmpty { setOf(1, 2, 3, 4, 5) },
        trackLimitCount = trackLimitCount.coerceIn(1, SleepTimerDefaults.MAX_TRACK_LIMIT),
        fadeDurationSeconds = fadeDurationSeconds.coerceIn(0, SleepTimerDefaults.MAX_FADE_SECONDS),
        reminderMinutesBefore = reminderMinutesBefore.coerceIn(0, SleepTimerDefaults.MAX_REMINDER_MINUTES),
        schedules = schedules.map { it.normalized() }.take(SleepTimerDefaults.MAX_SAVED_SCHEDULES)
    )
}

@Immutable
data class SleepTimerState(
    val status: SleepTimerStatus = SleepTimerStatus.IDLE,
    val activeMode: SleepTimerMode = SleepTimerMode.COUNTDOWN,
    val activeAction: SleepTimerAction = SleepTimerAction.FADE_OUT_AND_PAUSE,
    val fadeDurationSeconds: Int = 15,
    val reminderMinutesBefore: Int = 0,
    val clearQueueOnStop: Boolean = false,
    val totalDurationMs: Long = 0L,
    val remainingMs: Long = 0L,
    val deadlineElapsedRealtimeMs: Long = 0L,
    val deadlineWallClockMs: Long = 0L,
    val pausedRemainingMs: Long = 0L,
    val tracksRemaining: Int = 0,
    val tracksTotal: Int = 0,
    val activeScheduleId: String? = null,
    val activeScheduleLabel: String? = null,
    val fadeProgress: Float = 0f,
    val reminderSent: Boolean = false,
    val executionToken: Long = 0L,
    val lastCompletionMessage: String? = null,
    val exactAlarmAvailable: Boolean = false
) {
    val isActive: Boolean get() = status.isActive

    val progressFraction: Float
        get() = when {
            status == SleepTimerStatus.IDLE || status == SleepTimerStatus.COMPLETED -> 0f
            activeMode == SleepTimerMode.TRACK_LIMIT && tracksTotal > 0 -> {
                (tracksRemaining.toFloat() / tracksTotal.toFloat()).coerceIn(0f, 1f)
            }
            totalDurationMs > 0L -> (remainingMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
            else -> 1f
        }

    /** Backwards-compatible rounded-up remaining minutes for existing UI consumers. */
    val remainingMinutesRoundedUp: Int?
        get() = when {
            !isActive -> null
            status == SleepTimerStatus.WAITING_TRACK_END || status == SleepTimerStatus.WAITING_QUEUE_END -> null
            activeMode == SleepTimerMode.TRACK_LIMIT -> null
            remainingMs <= 0L -> 0
            else -> ((remainingMs + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
        }

    fun compactLabel(): String? = when (status) {
        SleepTimerStatus.IDLE, SleepTimerStatus.COMPLETED -> null
        SleepTimerStatus.WAITING_TRACK_END -> "End of song"
        SleepTimerStatus.WAITING_QUEUE_END -> "End of queue"
        SleepTimerStatus.PAUSED -> "Paused ${SleepTimerScheduleMath.formatDurationCompact(pausedRemainingMs)}"
        SleepTimerStatus.FADING_OUT -> "Fading ${SleepTimerScheduleMath.formatDurationCompact(remainingMs)}"
        SleepTimerStatus.RUNNING -> when (activeMode) {
            SleepTimerMode.TRACK_LIMIT -> "$tracksRemaining ${if (tracksRemaining == 1) "track" else "tracks"}"
            else -> SleepTimerScheduleMath.formatDurationCompact(remainingMs)
        }
    }
}

data class PersistedActiveSleepTimer(
    val status: SleepTimerStatus,
    val activeMode: SleepTimerMode,
    val activeAction: SleepTimerAction,
    val fadeDurationSeconds: Int,
    val reminderMinutesBefore: Int,
    val clearQueueOnStop: Boolean,
    val totalDurationMs: Long,
    val deadlineElapsedRealtimeMs: Long,
    val deadlineWallClockMs: Long,
    val pausedRemainingMs: Long,
    val tracksRemaining: Int,
    val tracksTotal: Int,
    val activeScheduleId: String?,
    val activeScheduleLabel: String?,
    val reminderSent: Boolean,
    val executionToken: Long,
    val bootCount: Int
)

object SleepTimerDefaults {
    val QUICK_DURATION_MINUTES = listOf(5, 10, 15, 30, 45, 60, 90)
    val FADE_PRESET_SECONDS = listOf(0, 5, 10, 15, 30, 60)
    val REMINDER_PRESET_MINUTES = listOf(0, 1, 2, 5, 10)
    const val MAX_COUNTDOWN_MINUTES = 12 * 60 // 12 hours
    const val MAX_FADE_SECONDS = 300 // 5 minutes
    const val MAX_REMINDER_MINUTES = 30
    const val MAX_TRACK_LIMIT = 50
    const val MAX_SAVED_SCHEDULES = 20
    const val REBOOT_EXPIRY_GRACE_MS = 2 * 60 * 1000L
}
