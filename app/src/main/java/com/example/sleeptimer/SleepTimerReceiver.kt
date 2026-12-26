package com.example.sleeptimer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Handles Sleep Timer alarm triggers, notification quick actions, device boot recovery,
 * and system clock/time-zone changes safely without duplicating playback services.
 */
class SleepTimerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val controller = SleepTimerController.getInstance(context.applicationContext)
        when (action) {
            ACTION_TIMER_EXPIRE -> {
                val token = intent.getLongExtra(EXTRA_EXECUTION_TOKEN, 0L)
                controller.onAlarmExpired(token)
            }
            ACTION_TIMER_REMINDER -> {
                val token = intent.getLongExtra(EXTRA_EXECUTION_TOKEN, 0L)
                controller.onReminderAlarm(token)
            }
            ACTION_SCHEDULE_TRIGGER -> {
                val scheduleId = intent.getStringExtra(EXTRA_SCHEDULE_ID) ?: return
                controller.onScheduleAlarmTriggered(scheduleId)
            }
            ACTION_EXTEND_5M -> {
                controller.extendActiveTimerByMinutes(5)
            }
            ACTION_CANCEL_FROM_NOTIFICATION -> {
                controller.cancelTimer()
            }
            Intent.ACTION_BOOT_COMPLETED -> {
                controller.onDeviceBootOrClockChanged(isBoot = true)
            }
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> {
                controller.onDeviceBootOrClockChanged(isBoot = false)
            }
        }
    }

    companion object {
        const val ACTION_TIMER_EXPIRE = "com.example.mayur.sleeptimer.ACTION_EXPIRE"
        const val ACTION_TIMER_REMINDER = "com.example.mayur.sleeptimer.ACTION_REMINDER"
        const val ACTION_SCHEDULE_TRIGGER = "com.example.mayur.sleeptimer.ACTION_SCHEDULE_TRIGGER"
        const val ACTION_EXTEND_5M = "com.example.mayur.sleeptimer.ACTION_EXTEND_5M"
        const val ACTION_CANCEL_FROM_NOTIFICATION = "com.example.mayur.sleeptimer.ACTION_CANCEL"
        const val EXTRA_EXECUTION_TOKEN = "extra_execution_token"
        const val EXTRA_SCHEDULE_ID = "extra_schedule_id"
    }
}
