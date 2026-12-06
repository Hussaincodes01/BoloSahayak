package com.bolosahayak.app.data.device

import android.Manifest
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.bolosahayak.app.R
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Microphone foreground service (architecture rule 1): started from the conversation screen so the
 * session survives while the user is in the dialer, SMS app or a government site. It shows an
 * ongoing notification with a Stop button (screen 23) and ends at hand-off.
 */
class VoiceSessionService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            _stopRequests.tryEmit(Unit)
            stopForegroundCompat()
            return START_NOT_STICKY
        }
        val topic = intent?.getStringExtra(EXTRA_TOPIC) ?: "Conversation"
        Notifications.ensureChannels(this)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, VoiceSessionService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(this, Notifications.CHANNEL_VOICE)
            .setSmallIcon(R.drawable.ic_mic)
            .setColor(0xFFF26B3A.toInt())
            .setContentTitle("Sahayak is listening")
            .setContentText("Still with you while you are in the dialer. Say \"stop\" or tap Stop anytime.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Still with you while you are in the dialer. Say \"stop\" or tap Stop anytime."))
            .setSubText(topic)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setUsesChronometer(true)
            .setWhen(System.currentTimeMillis())
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(Notifications.openAppIntent(this))
            .addAction(R.drawable.ic_stop, getString(R.string.voice_stop), stop)
            .addAction(R.drawable.ic_mic, "Open app", Notifications.openAppIntent(this))
            .build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        val ok = runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type) }.isSuccess
        _running.value = ok
        if (!ok) stopSelf()
        return START_NOT_STICKY
    }

    private fun stopForegroundCompat() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        _running.value = false
        stopSelf()
    }

    override fun onDestroy() {
        _running.value = false
        super.onDestroy()
    }

    companion object {
        private const val ACTION_STOP = "com.bolosahayak.app.STOP_VOICE"
        private const val EXTRA_TOPIC = "topic"
        private const val NOTIFICATION_ID = 1001

        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running.asStateFlow()

        private val _stopRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        /** Emits when the user taps Stop in the notification. */
        val stopRequests: SharedFlow<Unit> = _stopRequests.asSharedFlow()

        fun start(context: Context, topic: String) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
            val intent = Intent(context, VoiceSessionService::class.java).putExtra(EXTRA_TOPIC, topic)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            if (!_running.value) return
            runCatching { context.stopService(Intent(context, VoiceSessionService::class.java)) }
            _running.value = false
        }
    }
}
