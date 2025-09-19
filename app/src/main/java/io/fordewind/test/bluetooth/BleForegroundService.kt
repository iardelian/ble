package io.fordewind.test.ble

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import io.fordewind.test.R
import io.fordewind.test.ui.MainActivity

class BleForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "ble_keep_alive"
        private const val NOTIFICATION_ID = 1001

        fun start(ctx: Context) {
            val serviceIntent = Intent(ctx, BleForegroundService::class.java)
            ctx.startForegroundService(serviceIntent)
        }

        fun stop(ctx: Context) {
            val serviceIntent = Intent(ctx, BleForegroundService::class.java)
            ctx.stopService(serviceIntent)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification())
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "BLE Connection",
                    NotificationManager.IMPORTANCE_LOW
                )
                nm.createNotificationChannel(ch)
            }
    }

    private fun buildNotification(): Notification {
        val pending = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground) // add a small icon in your res/drawable
            .setContentTitle("Device connected")
            .setContentText("Keeping BLE active")
            .setContentIntent(pending)
            .setOngoing(true)
            .build()
    }
}
