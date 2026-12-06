package com.bolosahayak.app.data.device

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.bolosahayak.app.MainActivity
import com.bolosahayak.app.R

/** Notification channels and the deadline reminder notification. */
object Notifications {
    const val CHANNEL_VOICE = "voice_session"
    const val CHANNEL_REMINDERS = "reminders"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_VOICE, context.getString(R.string.mic_notification_channel), NotificationManager.IMPORTANCE_LOW).apply {
                description = context.getString(R.string.mic_notification_channel_desc)
                setShowBadge(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_REMINDERS, "Deadline reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "A nudge before a claim window closes"
            },
        )
    }

    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun openAppIntent(context: Context, caseId: String? = null): PendingIntent = PendingIntent.getActivity(
        context,
        caseId?.hashCode() ?: 0,
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .apply { if (caseId != null) putExtra(MainActivity.EXTRA_CASE_ID, caseId) },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun remind(context: Context, id: Int, title: String, text: String, caseId: String?, callNumber: String? = null) {
        if (!canPost(context)) return
        ensureChannels(context)
        val n = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_clock)
            .setColor(0xFFF26B3A.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openAppIntent(context, caseId))
            .setAutoCancel(true)
            .apply {
                if (callNumber != null) {
                    val dial = PendingIntent.getActivity(
                        context, id, Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:$callNumber")),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                    addAction(R.drawable.ic_mic, "Call $callNumber", dial)
                }
            }
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, n) }
    }

    /** 23 · second card: shown while the user is on a helpline call started from a conversation. */
    fun callInProgress(context: Context, number: String) {
        if (!canPost(context)) return
        ensureChannels(context)
        val n = NotificationCompat.Builder(context, CHANNEL_VOICE)
            .setSmallIcon(R.drawable.ic_mic)
            .setColor(0xFFF26B3A.toInt())
            .setContentTitle("Call $number in progress")
            .setContentText("Your complaint details are on screen in BoloSahayak if the officer asks.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Your complaint details are on screen in BoloSahayak if the officer asks."))
            .setContentIntent(openAppIntent(context))
            .setAutoCancel(true)
            .setTimeoutAfter(30 * 60 * 1000L)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(CALL_NOTIFICATION_ID, n) }
    }

    const val CALL_NOTIFICATION_ID = 4130
}
