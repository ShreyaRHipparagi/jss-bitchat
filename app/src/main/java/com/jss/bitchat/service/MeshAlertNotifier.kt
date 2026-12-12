package com.jss.bitchat.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jss.bitchat.MainActivity
import com.jss.bitchat.R
import com.jss.bitchat.core.domain.model.AlertKind
import com.jss.bitchat.core.domain.model.CampusAlertItem
import com.jss.bitchat.core.domain.service.IncomingCallNotifier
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
) : IncomingCallNotifier {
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

    override fun showIncomingCall(callId: String, callerName: String) {
        if (!hasNotificationPermission()) return
        ensureCallChannel()
        val callIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_INCOMING_CALL, true)
            putExtra(EXTRA_INCOMING_CALL_ID, callId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            callId.hashCode(),
            callIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val canLaunchFullScreen = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
            manager.canUseFullScreenIntent()
        val notification = NotificationCompat.Builder(context, CALL_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mesh_notification)
            .setContentTitle("Incoming Bluetooth call")
            .setContentText("$callerName is calling")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(pendingIntent)
            .setFullScreenIntent(pendingIntent, canLaunchFullScreen)
            .apply {
                if (!canLaunchFullScreen) {
                    val settingsIntent = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    val settingsPendingIntent = PendingIntent.getActivity(
                        context,
                        FULL_SCREEN_SETTINGS_REQUEST,
                        settingsIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    addAction(
                        R.drawable.ic_mesh_notification,
                        "Enable lock screen calls",
                        settingsPendingIntent
                    )
                }
            }
            .build()
        manager.notify(INCOMING_CALL_NOTIFICATION_ID, notification)
    }

    override fun dismissIncomingCall(callId: String) {
        context.getSystemService(NotificationManager::class.java)
            ?.cancel(INCOMING_CALL_NOTIFICATION_ID)
    }

    private fun ensureCallChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CALL_CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CALL_CHANNEL_ID,
            "Incoming calls",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Incoming Bluetooth voice calls"
            enableVibration(true)
            setShowBadge(true)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val ALERT_CHANNEL_ID = "mesh_alerts"
        const val CALL_CHANNEL_ID = "incoming_calls"
        const val EXTRA_TARGET_TAB = "extra_target_tab"
        const val EXTRA_CONVERSATION_ID = "extra_conversation_id"
        const val EXTRA_INCOMING_CALL = "extra_incoming_call"
        const val EXTRA_INCOMING_CALL_ID = "extra_incoming_call_id"

        private const val INCOMING_CALL_NOTIFICATION_ID = 2001
        private const val FULL_SCREEN_SETTINGS_REQUEST = 2002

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
