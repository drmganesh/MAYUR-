package com.example.sleeptimer

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import java.time.ZoneId
import kotlin.math.abs

interface SleepTimerAlarmBridge {
    fun canScheduleExactAlarms(): Boolean
    fun scheduleCountdownExpiry(triggerElapsedRealtimeMs: Long, token: Long)
    fun scheduleReminder(triggerWallClockMs: Long, token: Long, isElapsedRealtime: Boolean = false)
    fun scheduleSpecificTimeStop(triggerWallClockMs: Long, token: Long)
    fun scheduleRecurringEntry(schedule: SleepScheduleEntry, triggerWallClockMs: Long)
    fun cancelActiveTimerAlarms()
    fun cancelRecurringEntry(scheduleId: String)
}

/**
 * AlarmManager-backed scheduler respecting Android Doze and API 31+ exact-alarm rules.
 * Requires zero restricted permissions (never declares USE_EXACT_ALARM).
 */
class SleepTimerScheduler(private val context: Context) : SleepTimerAlarmBridge {

    private val alarmManager: AlarmManager? =
        context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    override fun canScheduleExactAlarms(): Boolean {
        val am = alarmManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { am.canScheduleExactAlarms() }.getOrDefault(false)
        } else {
            true
        }
    }

    override fun scheduleCountdownExpiry(triggerElapsedRealtimeMs: Long, token: Long) {
        val pi = createReceiverPendingIntent(
            requestCode = REQ_ACTIVE_EXPIRE,
            action = SleepTimerReceiver.ACTION_TIMER_EXPIRE,
            token = token
        )
        scheduleAlarm(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerElapsedRealtimeMs, pi)
    }

    override fun scheduleReminder(triggerWallClockMs: Long, token: Long, isElapsedRealtime: Boolean) {
        val pi = createReceiverPendingIntent(
            requestCode = REQ_ACTIVE_REMINDER,
            action = SleepTimerReceiver.ACTION_TIMER_REMINDER,
            token = token
        )
        val type = if (isElapsedRealtime) {
            AlarmManager.ELAPSED_REALTIME_WAKEUP
        } else {
            AlarmManager.RTC_WAKEUP
        }
        scheduleAlarm(type, triggerWallClockMs, pi)
    }

    override fun scheduleSpecificTimeStop(triggerWallClockMs: Long, token: Long) {
        val pi = createReceiverPendingIntent(
            requestCode = REQ_ACTIVE_EXPIRE,
            action = SleepTimerReceiver.ACTION_TIMER_EXPIRE,
            token = token
        )
        scheduleAlarm(AlarmManager.RTC_WAKEUP, triggerWallClockMs, pi)
    }

    override fun scheduleRecurringEntry(schedule: SleepScheduleEntry, triggerWallClockMs: Long) {
        val reqCode = scheduleRequestCode(schedule.id)
        val pi = createReceiverPendingIntent(
            requestCode = reqCode,
            action = SleepTimerReceiver.ACTION_SCHEDULE_TRIGGER,
            token = 0L,
            scheduleId = schedule.id
        )
        scheduleAlarm(AlarmManager.RTC_WAKEUP, triggerWallClockMs, pi)
    }

    override fun cancelActiveTimerAlarms() {
        val am = alarmManager ?: return
        runCatching {
            am.cancel(
                createReceiverPendingIntent(REQ_ACTIVE_EXPIRE, SleepTimerReceiver.ACTION_TIMER_EXPIRE, 0L)
            )
            am.cancel(
                createReceiverPendingIntent(REQ_ACTIVE_REMINDER, SleepTimerReceiver.ACTION_TIMER_REMINDER, 0L)
            )
        }.onFailure { err ->
            Log.w(TAG, "Failed canceling active sleep timer alarms: ${err.message}")
        }
    }

    override fun cancelRecurringEntry(scheduleId: String) {
        val am = alarmManager ?: return
        runCatching {
            val pi = createReceiverPendingIntent(
                requestCode = scheduleRequestCode(scheduleId),
                action = SleepTimerReceiver.ACTION_SCHEDULE_TRIGGER,
                token = 0L,
                scheduleId = scheduleId
            )
            am.cancel(pi)
        }.onFailure { err ->
            Log.w(TAG, "Failed canceling schedule alarm $scheduleId: ${err.message}")
        }
    }

    fun rescheduleAllEnabledSchedules(
        schedules: List<SleepScheduleEntry>,
        nowEpochMs: Long = System.currentTimeMillis(),
        systemZone: ZoneId = ZoneId.systemDefault()
    ) {
        schedules.forEach { schedule ->
            if (schedule.enabled) {
                val next = SleepTimerScheduleMath.computeNextTriggerForSchedule(schedule, nowEpochMs, systemZone)
                if (next != null) {
                    scheduleRecurringEntry(schedule, next)
                } else {
                    cancelRecurringEntry(schedule.id)
                }
            } else {
                cancelRecurringEntry(schedule.id)
            }
        }
    }

    private fun scheduleAlarm(type: Int, triggerAtMs: Long, pendingIntent: PendingIntent) {
        val am = alarmManager ?: return
        val exact = canScheduleExactAlarms()
        runCatching {
            if (exact) {
                am.setExactAndAllowWhileIdle(type, triggerAtMs, pendingIntent)
            } else {
                // Doze-aware fallback requiring zero restricted permissions on API 31+
                am.setAndAllowWhileIdle(type, triggerAtMs, pendingIntent)
            }
        }.onFailure { err ->
            Log.w(TAG, "Falling back to non-exact alarm after error: ${err.message}")
            runCatching { am.set(type, triggerAtMs, pendingIntent) }
        }
    }

    private fun createReceiverPendingIntent(
        requestCode: Int,
        action: String,
        token: Long,
        scheduleId: String? = null
    ): PendingIntent {
        val intent = Intent(context, SleepTimerReceiver::class.java).apply {
            this.action = action
            putExtra(SleepTimerReceiver.EXTRA_EXECUTION_TOKEN, token)
            if (!scheduleId.isNullOrBlank()) {
                putExtra(SleepTimerReceiver.EXTRA_SCHEDULE_ID, scheduleId)
            }
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    companion object {
        private const val TAG = "SleepTimerScheduler"
        private const val REQ_ACTIVE_EXPIRE = 82001
        private const val REQ_ACTIVE_REMINDER = 82002
        private const val REQ_SCHEDULE_BASE = 83000

        private fun scheduleRequestCode(scheduleId: String): Int {
            return REQ_SCHEDULE_BASE + (abs(scheduleId.hashCode()) % 10_000)
        }
    }
}
