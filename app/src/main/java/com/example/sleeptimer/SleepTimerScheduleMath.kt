package com.example.sleeptimer

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos

/**
 * Pure, deterministic scheduling math and fade curve utilities.
 * Uses java.time (native on Android API 26+) so time-zone and DST transitions are handled safely.
 */
object SleepTimerScheduleMath {

    private val TIME_FMT_12H = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    private val DAY_LABELS = mapOf(
        1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat", 7 to "Sun"
    )
    private val DAY_SHORT_INITIALS = mapOf(
        1 to "M", 2 to "T", 3 to "W", 4 to "T", 5 to "F", 6 to "S", 7 to "S"
    )

    /**
     * Resolves a ZoneId safely, falling back to system default if stored ID is empty or unknown.
     */
    fun resolveZone(zoneId: String?, fallback: ZoneId = ZoneId.systemDefault()): ZoneId {
        if (zoneId.isNullOrBlank()) return fallback
        return runCatching { ZoneId.of(zoneId) }.getOrDefault(fallback)
    }

    /**
     * Computes the next future wall-clock trigger timestamp (epoch ms) for a target clock time
     * and repeat rule.
     *
     * Handles DST transitions safely via [ZonedDateTime.of]:
     * - Spring-forward non-existent local times automatically shift forward past the gap.
     * - Fall-back ambiguous local times resolve deterministically to the earlier valid offset.
     */
    fun computeNextTriggerMillis(
        hour: Int,
        minute: Int,
        repeatMode: SleepScheduleRepeatMode,
        daysOfWeek: Set<Int>,
        zoneId: ZoneId,
        nowEpochMs: Long
    ): Long? {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        val targetTime = LocalTime.of(safeHour, safeMinute)
        val nowZoned = Instant.ofEpochMilli(nowEpochMs).atZone(zoneId)

        val allowedDays: Set<Int> = when (repeatMode) {
            SleepScheduleRepeatMode.ONE_TIME -> emptySet()
            SleepScheduleRepeatMode.DAILY -> setOf(1, 2, 3, 4, 5, 6, 7)
            SleepScheduleRepeatMode.WEEKDAYS -> setOf(1, 2, 3, 4, 5)
            SleepScheduleRepeatMode.CUSTOM_DAYS -> daysOfWeek.filter { it in 1..7 }.toSet()
        }

        if (repeatMode != SleepScheduleRepeatMode.ONE_TIME && allowedDays.isEmpty()) {
            return null
        }

        // Check up to 8 days ahead so every valid day-of-week rule matches deterministically
        for (offsetDays in 0L..7L) {
            val candidateDate: LocalDate = nowZoned.toLocalDate().plusDays(offsetDays)
            if (allowedDays.isNotEmpty() && candidateDate.dayOfWeek.value !in allowedDays) {
                continue
            }
            val candidate = ZonedDateTime.of(candidateDate, targetTime, zoneId)
            val candidateMs = candidate.toInstant().toEpochMilli()
            // Strict > now + 1000ms prevents immediately re-firing the exact same minute
            if (candidateMs > nowEpochMs + 1_000L) {
                return candidateMs
            }
        }
        return null
    }

    fun computeNextTriggerForSchedule(
        schedule: SleepScheduleEntry,
        nowEpochMs: Long,
        systemZone: ZoneId = ZoneId.systemDefault()
    ): Long? {
        if (!schedule.enabled) return null
        // Follow current system time zone so travel and DST changes stay aligned with local clock time
        return computeNextTriggerMillis(
            hour = schedule.hour,
            minute = schedule.minute,
            repeatMode = schedule.repeatMode,
            daysOfWeek = schedule.daysOfWeek,
            zoneId = systemZone,
            nowEpochMs = nowEpochMs
        )
    }

    /**
     * Smooth cosine fade-out curve (equal-perceived loudness taper).
     * Returns 1.0f at progress <= 0, 0.0f at progress >= 1, with zero derivative at both endpoints
     * so there is no abrupt step, click, or harsh cutoff.
     */
    fun fadeGainForProgress(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        if (p <= 0f) return 1f
        if (p >= 1f) return 0f
        // Raised cosine mapped cleanly to [1, 0], slightly squared for gentle perceived loudness drop
        val raisedCos = 0.5 * (1.0 + cos(PI * p.toDouble()))
        return (raisedCos * raisedCos).toFloat().coerceIn(0f, 1f)
    }

    fun formatDurationCompact(ms: Long): String {
        val safeMs = ms.coerceAtLeast(0L)
        val totalSeconds = (safeMs + 999L) / 1_000L
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatClockTime(hour: Int, minute: Int): String {
        return LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59)).format(TIME_FMT_12H)
    }

    fun formatRepeatSummary(repeatMode: SleepScheduleRepeatMode, daysOfWeek: Set<Int>): String = when (repeatMode) {
        SleepScheduleRepeatMode.ONE_TIME -> "One-time"
        SleepScheduleRepeatMode.DAILY -> "Every day"
        SleepScheduleRepeatMode.WEEKDAYS -> "Mon – Fri"
        SleepScheduleRepeatMode.CUSTOM_DAYS -> {
            val sorted = daysOfWeek.filter { it in 1..7 }.sorted()
            when {
                sorted.isEmpty() -> "No days"
                sorted.size == 7 -> "Every day"
                sorted == listOf(1, 2, 3, 4, 5) -> "Mon – Fri"
                sorted == listOf(6, 7) -> "Weekends"
                else -> sorted.joinToString(", ") { DAY_LABELS[it] ?: DayOfWeek.of(it).name.take(3) }
            }
        }
    }

    fun dayInitial(isoDay: Int): String = DAY_SHORT_INITIALS[isoDay] ?: "?"
    fun dayShortLabel(isoDay: Int): String = DAY_LABELS[isoDay] ?: "?"
}
