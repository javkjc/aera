package com.zeren.aera

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class TurnForegroundService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        ensureNotificationChannels(applicationContext)
        val sessionTitle = intent?.getStringExtra(EXTRA_SESSION_TITLE).orEmpty().ifBlank { "Aera" }
        val openIntent = Intent(this, MainActivity::class.java).apply {
            this.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ACTIVE_TURN)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(sessionTitle)
            .setContentText("Running turn…")
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
        if (started.isFailure) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 4201
        private const val EXTRA_SESSION_TITLE = "dsh_turn_session_title"
        private const val ACTION_STOP = "com.zeren.aera.action.STOP_TURN_SERVICE"

        internal fun startForTurn(context: Context, sessionTitle: String) {
            val appContext = context.applicationContext
            val intent = Intent(appContext, TurnForegroundService::class.java).apply {
                putExtra(EXTRA_SESSION_TITLE, sessionTitle)
            }
            runCatching {
                ContextCompat.startForegroundService(appContext, intent)
            }
        }

        internal fun stopForTurn(context: Context) {
            val appContext = context.applicationContext
            val intent = Intent(appContext, TurnForegroundService::class.java)
            runCatching {
                appContext.stopService(intent)
            }
        }
    }
}
