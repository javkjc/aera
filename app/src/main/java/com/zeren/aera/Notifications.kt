package com.zeren.aera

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

internal const val CHANNEL_TURN_DONE = "dsh_turn_finished"
internal const val CHANNEL_NEEDS_INPUT = "dsh_needs_input"
internal const val CHANNEL_ACTIVE_TURN = "dsh_active_turn"
internal const val EXTRA_SESSION_ID = "dsh_session_id"

@Volatile
internal var dshAppInForeground: Boolean = false

internal fun shouldPostNotification(enabled: Boolean, appInForeground: Boolean): Boolean =
    enabled && !appInForeground

internal fun formatNotificationPreview(text: String?, fallback: String, maxChars: Int = 140): String {
    val cleaned = text?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
    if (cleaned.isEmpty()) return fallback
    return if (cleaned.length <= maxChars) cleaned else cleaned.take(maxChars - 1).trimEnd() + "…"
}

internal fun ensureNotificationChannels(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    val turnDone = NotificationChannel(
        CHANNEL_TURN_DONE,
        "Turn completed",
        NotificationManager.IMPORTANCE_DEFAULT,
    ).apply {
        description = "Notifies you when DSH finishes a turn of work."
    }
    val needsInput = NotificationChannel(
        CHANNEL_NEEDS_INPUT,
        "Approvals & questions",
        NotificationManager.IMPORTANCE_HIGH,
    ).apply {
        description = "Alerts you when DSH needs an approval or answer to continue."
    }
    val activeTurn = NotificationChannel(
        CHANNEL_ACTIVE_TURN,
        "Active turn",
        NotificationManager.IMPORTANCE_LOW,
    ).apply {
        description = "Keeps Aera connected while a turn is running."
        setSound(null, null)
        enableVibration(false)
        setShowBadge(false)
    }
    manager.createNotificationChannel(turnDone)
    manager.createNotificationChannel(needsInput)
    manager.createNotificationChannel(activeTurn)
}

internal fun hasNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

internal fun notifyTurnCompleted(
    context: Context,
    sessionId: String,
    sessionTitle: String,
    preview: String?,
) {
    if (!hasNotificationPermission(context)) return
    ensureNotificationChannels(context)
    val intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(EXTRA_SESSION_ID, sessionId)
    }
    val pending = PendingIntent.getActivity(
        context,
        sessionId.hashCode(),
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val title = sessionTitle.ifBlank { "Aera" }
    val body = formatNotificationPreview(preview, "Finished working on your request.")
    val notification = NotificationCompat.Builder(context, CHANNEL_TURN_DONE)
        .setSmallIcon(R.drawable.ic_launcher_monochrome)
        .setContentTitle("$title · Done")
        .setContentText(body)
        .setStyle(NotificationCompat.BigTextStyle().bigText(body))
        .setContentIntent(pending)
        .setAutoCancel(true)
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .build()
    runCatching {
        NotificationManagerCompat.from(context).notify(sessionId.hashCode(), notification)
    }
}

internal fun notifyNeedsInput(
    context: Context,
    sessionId: String,
    sessionTitle: String,
    reason: String,
) {
    if (!hasNotificationPermission(context)) return
    ensureNotificationChannels(context)
    val intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(EXTRA_SESSION_ID, sessionId)
    }
    val pending = PendingIntent.getActivity(
        context,
        sessionId.hashCode() + 1,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val title = sessionTitle.ifBlank { "Aera" }
    val notification = NotificationCompat.Builder(context, CHANNEL_NEEDS_INPUT)
        .setSmallIcon(R.drawable.ic_launcher_monochrome)
        .setContentTitle("$title · Needs input")
        .setContentText(reason)
        .setContentIntent(pending)
        .setAutoCancel(true)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .build()
    runCatching {
        NotificationManagerCompat.from(context).notify(sessionId.hashCode() + 1, notification)
    }
}
