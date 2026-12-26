package com.example.sleeptimer

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.SonoraApplication

interface SleepTimerNotificationBridge {
    fun showReminderNotification(remainingLabel: String, token: Long)
    fun showCompletionNotification(message: String)
    fun dismissReminderNotification()
}

/**
 * Low-noise Sleep Timer reminder and completion notifications.
 * Respects Android 13+ POST_NOTIFICATIONS runtime permission safely.
 */
class SleepTimerNotifier(private val context: Context) : SleepTimerNotificationBridge {

    override fun showReminderNotification(remainingLabel: String, token: Long) {
        if (!canPostNotifications()) return
        val openIntent = PendingIntent.getActivity(
            context,
            REQ_OPEN_APP,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val extendIntent = PendingIntent.getBroadcast(
            context,
            REQ_EXTEND_5M,
            Intent(context, SleepTimerReceiver::class.java).apply {
                action = SleepTimerReceiver.ACTION_EXTEND_5M
                putExtra(SleepTimerReceiver.EXTRA_EXECUTION_TOKEN, token)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val cancelIntent = PendingIntent.getBroadcast(
            context,
            REQ_CANCEL,
            Intent(context, SleepTimerReceiver::class.java).apply {
                action = SleepTimerReceiver.ACTION_CANCEL_FROM_NOTIFICATION
                putExtra(SleepTimerReceiver.EXTRA_EXECUTION_TOKEN, token)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, SonoraApplication.SLEEP_TIMER_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_sonora_logo)
            .setContentTitle("Sleep Timer ending soon")
            .setContentText("Playback will stop in $remainingLabel")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(0, "+5 min", extendIntent)
            .addAction(0, "Cancel", cancelIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_REMINDER, notification)
        }.onFailure { err ->
            Log.w(TAG, "Unable to show sleep timer reminder notification: ${err.message}")
        }
    }

    override fun showCompletionNotification(message: String) {
        dismissReminderNotification()
        if (!canPostNotifications()) return
        val openIntent = PendingIntent.getActivity(
            context,
            REQ_OPEN_APP,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, SonoraApplication.SLEEP_TIMER_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_sonora_logo)
            .setContentTitle("Sleep Timer")
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_COMPLETED, notification)
        }.onFailure { err ->
            Log.w(TAG, "Unable to show sleep timer completion notification: ${err.message}")
        }
    }

    override fun dismissReminderNotification() {
        runCatching {
            NotificationManagerCompat.from(context).cancel(NOTIF_ID_REMINDER)
        }
    }

    private fun canPostNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    companion object {
        private const val TAG = "SleepTimerNotifier"
        private const val NOTIF_ID_REMINDER = 2041
        private const val NOTIF_ID_COMPLETED = 2042
        private const val REQ_OPEN_APP = 84001
        private const val REQ_EXTEND_5M = 84002
        private const val REQ_CANCEL = 84003
    }
}
