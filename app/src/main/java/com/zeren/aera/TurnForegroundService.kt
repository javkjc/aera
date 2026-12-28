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

internal enum class TurnForegroundEffect {
    START_TURN,
    START_KEEP_ALIVE,
    STOP_SERVICE,
    NO_OP,
}

internal class TurnForegroundState {
    var activeTurnCount: Int = 0
        private set
    var keepAliveActive: Boolean = false
        private set
    var currentTurnTitle: String = DEFAULT_TURN_TITLE
        private set
    var currentKeepAliveLabel: String = DEFAULT_KEEP_ALIVE_LABEL
        private set

    fun onTurnStart(sessionTitle: String = DEFAULT_TURN_TITLE): TurnForegroundEffect {
        activeTurnCount++
        currentTurnTitle = sessionTitle.ifBlank { DEFAULT_TURN_TITLE }
        return TurnForegroundEffect.START_TURN
    }

    fun onTurnStop(): TurnForegroundEffect {
        if (activeTurnCount <= 0) {
            return TurnForegroundEffect.NO_OP
        }
        activeTurnCount--
        return when {
            activeTurnCount > 0 -> TurnForegroundEffect.NO_OP
            keepAliveActive -> TurnForegroundEffect.START_KEEP_ALIVE
            else -> TurnForegroundEffect.STOP_SERVICE
        }
    }

    fun onKeepAliveStart(label: String = DEFAULT_KEEP_ALIVE_LABEL): TurnForegroundEffect {
        keepAliveActive = true
        currentKeepAliveLabel = label.ifBlank { DEFAULT_KEEP_ALIVE_LABEL }
        return if (activeTurnCount == 0) {
            TurnForegroundEffect.START_KEEP_ALIVE
        } else {
            TurnForegroundEffect.NO_OP
        }
    }

    fun onKeepAliveStop(): TurnForegroundEffect {
        if (!keepAliveActive) {
            return TurnForegroundEffect.NO_OP
        }
        keepAliveActive = false
        return if (activeTurnCount == 0) {
            TurnForegroundEffect.STOP_SERVICE
        } else {
            TurnForegroundEffect.NO_OP
        }
    }

    fun reset() {
        activeTurnCount = 0
        keepAliveActive = false
    }

    companion object {
        const val DEFAULT_TURN_TITLE = "Aera"
        const val DEFAULT_KEEP_ALIVE_LABEL = "Connected to DSH"
    }
}

class TurnForegroundService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            synchronized(state) {
                state.reset()
            }
            stopSelf()
            return START_NOT_STICKY
        }
        ensureNotificationChannels(applicationContext)
        val sessionTitle = intent?.getStringExtra(EXTRA_SESSION_TITLE).orEmpty().ifBlank {
            TurnForegroundState.DEFAULT_TURN_TITLE
        }
        val contentText = intent?.getStringExtra(EXTRA_CONTENT_TEXT).orEmpty().ifBlank { "Running turn…" }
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
            .setContentText(contentText)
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
            synchronized(state) {
                state.reset()
            }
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
        private const val EXTRA_CONTENT_TEXT = "dsh_turn_content_text"
        private const val ACTION_STOP = "com.zeren.aera.action.STOP_TURN_SERVICE"

        private val state = TurnForegroundState()

        private fun startForegroundWith(context: Context, title: String, contentText: String) {
            val appContext = context.applicationContext
            val intent = Intent(appContext, TurnForegroundService::class.java).apply {
                putExtra(EXTRA_SESSION_TITLE, title)
                putExtra(EXTRA_CONTENT_TEXT, contentText)
            }
            runCatching {
                ContextCompat.startForegroundService(appContext, intent)
            }
        }

        private fun stopService(context: Context) {
            val appContext = context.applicationContext
            val intent = Intent(appContext, TurnForegroundService::class.java)
            runCatching {
                appContext.stopService(intent)
            }
        }

        internal fun startForTurn(context: Context, sessionTitle: String) {
            val (effect, title) = synchronized(state) {
                state.onTurnStart(sessionTitle) to state.currentTurnTitle
            }
            if (effect == TurnForegroundEffect.START_TURN) {
                startForegroundWith(context, title, "Running turn…")
            }
        }

        internal fun stopForTurn(context: Context) {
            val (effect, label) = synchronized(state) {
                state.onTurnStop() to state.currentKeepAliveLabel
            }
            when (effect) {
                TurnForegroundEffect.START_KEEP_ALIVE ->
                    startForegroundWith(context, label, "Connected in background")
                TurnForegroundEffect.STOP_SERVICE ->
                    stopService(context)
                TurnForegroundEffect.START_TURN,
                TurnForegroundEffect.NO_OP -> Unit
            }
        }

        internal fun startKeepAlive(
            context: Context,
            label: String = TurnForegroundState.DEFAULT_KEEP_ALIVE_LABEL,
        ) {
            val (effect, resolvedLabel) = synchronized(state) {
                state.onKeepAliveStart(label) to state.currentKeepAliveLabel
            }
            if (effect == TurnForegroundEffect.START_KEEP_ALIVE) {
                startForegroundWith(context, resolvedLabel, "Connected in background")
            }
        }

        internal fun stopKeepAlive(context: Context) {
            val effect = synchronized(state) {
                state.onKeepAliveStop()
            }
            if (effect == TurnForegroundEffect.STOP_SERVICE) {
                stopService(context)
            }
        }
    }
}
