package com.jss.bitchat.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jss.bitchat.MainActivity
import com.jss.bitchat.R
import com.jss.bitchat.core.domain.model.AlertKind
import com.jss.bitchat.core.domain.model.CampusAlertItem
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Posts Android system notifications for incoming BLE messages, broadcasts,
 * shared notes, and file transfers when the app is not actively in foreground.
 */
@Singleton
class MeshAlertNotifier @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun ensureChannel() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val existing = manager.getNotificationChannel(ALERT_CHANNEL_ID)
        if (existing == null) {
            val channel = NotificationChannel(
                ALERT_CHANNEL_ID,
                context.getString(R.string.alert_notification_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.alert_notification_channel_description)
                enableVibration(true)
                setShowBadge(true)
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun postIncomingAlert(alert: CampusAlertItem) {
        if (!hasNotificationPermission()) return
        ensureChannel()

        val targetTab = targetTabFor(alert.kind)
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_TARGET_TAB, targetTab)
            alert.conversationId?.let { putExtra(EXTRA_CONVERSATION_ID, it) }
        }
        val requestCode = alert.id.hashCode() and 0x7FFF_FFFF
        val pendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mesh_notification)
            .setContentTitle("${alert.kind.label} · ${alert.title}")
            .setContentText(alert.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(alert.body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager?.notify(requestCode, notification)
        }
    }

    companion object {
        const val ALERT_CHANNEL_ID = "mesh_alerts"
        const val EXTRA_TARGET_TAB = "extra_target_tab"
        const val EXTRA_CONVERSATION_ID = "extra_conversation_id"

        fun targetTabFor(kind: AlertKind): String = when (kind) {
            AlertKind.DIRECT_MESSAGE,
            AlertKind.GROUP_MESSAGE -> "CHATS"
            AlertKind.BROADCAST -> "BROADCASTS"
            AlertKind.STUDY_NOTE -> "NOTES"
            AlertKind.FILE_TRANSFER -> "FILES"
            AlertKind.VOICE_CALL -> "CHATS"
        }
    }
}
