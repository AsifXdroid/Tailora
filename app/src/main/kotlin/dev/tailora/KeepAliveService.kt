package dev.tailora

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder

/**
 * After switching to the background the system freezes ordinary apps within seconds and the
 * connection drops. This foreground service only keeps the app running; MainActivity decides
 * when to give up. No notification permission is requested, so the notification may only
 * appear under the system's "Running apps".
 */
class KeepAliveService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.keep_alive), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_mono)
            .setContentTitle(getString(R.string.keep_alive))
            .setContentText(getString(R.string.keep_alive_text))
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        try {
            startForeground(1, notification)
        } catch (e: IllegalStateException) {
            // If the system refuses, give up keeping alive; it reconnects when the user returns
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL = "keep_alive"

        /** Call while the UI is visible; in the background the system will not allow it. */
        fun start(context: Context) {
            try {
                context.startService(Intent(context, KeepAliveService::class.java))
            } catch (e: IllegalStateException) {
                // Same as above
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, KeepAliveService::class.java))
        }
    }
}
