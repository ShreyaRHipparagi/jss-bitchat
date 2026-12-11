package com.jss.bitchat.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.jss.bitchat.MainActivity
import com.jss.bitchat.R
import com.jss.bitchat.core.domain.service.MeshSessionController
import com.jss.bitchat.core.domain.service.MeshSessionState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

/**
 * Keeps the BLE mesh session alive while the app is in the background.
 */
@AndroidEntryPoint
class MeshForegroundService : Service() {

    @Inject
    lateinit var session: MeshSessionController

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateJob: Job? = null
    private var startJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                // Must call startForeground synchronously inside onStartCommand before any stopSelf().
                startForegroundCompat(buildNotification(MeshSessionState.Starting))
                ensureStateCollector()

                if (startJob?.isActive != true) {
                    startJob = serviceScope.launch {
                        val started = session.start()
                        if (!started) {
                            stopForegroundCompat()
                            stopSelf()
                        }
                    }
                }
            }

            ACTION_STOP -> {
                startJob?.cancel()
                serviceScope.launch { session.stop() }
                stopForegroundCompat()
                stopSelf()
            }

            else -> {
                // If restarted by the system via startForegroundService, satisfy foreground
                // contract briefly before shutting down cleanly.
                try {
                    startForegroundCompat(buildNotification(MeshSessionState.Stopped))
                    stopForegroundCompat()
                } catch (_: SecurityException) {
                    // Permission revoked before OS restart.
                }
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun ensureStateCollector() {
        if (stateJob?.isActive == true) return
        stateJob = serviceScope.launch {
            var sawActiveSession = false
            // Drop the initial Stopped emission so onStartCommand isn't cancelled before start() runs.
            session.state.drop(1).collect { state ->
                when (state) {
                    MeshSessionState.Starting -> {
                        getSystemService(NotificationManager::class.java)
                            .notify(NOTIFICATION_ID, buildNotification(state))
                    }
                    is MeshSessionState.Running -> {
                        sawActiveSession = true
                        getSystemService(NotificationManager::class.java)
                            .notify(NOTIFICATION_ID, buildNotification(state))
                    }
                    is MeshSessionState.BluetoothDisabled,
                    is MeshSessionState.LocationServicesDisabled,
                    is MeshSessionState.PermissionRequired,
                    is MeshSessionState.Failed,
                    MeshSessionState.Stopped -> {
                        if (sawActiveSession) {
                            stopForegroundCompat()
                            stopSelf()
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        stateJob?.cancel()
        startJob?.cancel()
        serviceScope.cancel()
        runBlocking {
            val current = session.state.value
            if (current is MeshSessionState.Running || current is MeshSessionState.Starting) {
                session.stop()
            }
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.mesh_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.mesh_notification_channel_description)
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(channel)
    }

    private fun buildNotification(state: MeshSessionState): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, MeshForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val text = when (state) {
            MeshSessionState.Starting -> getString(R.string.mesh_notification_starting)
            is MeshSessionState.Running -> resources.getQuantityString(
                R.plurals.mesh_notification_running,
                state.readyPeers.size,
                state.readyPeers.size
            )
            is MeshSessionState.BluetoothDisabled -> "Bluetooth is turned off"
            is MeshSessionState.LocationServicesDisabled -> "Enable Location services to scan"
            is MeshSessionState.PermissionRequired -> "Bluetooth permissions required"
            is MeshSessionState.Failed -> getString(R.string.mesh_notification_failed)
            MeshSessionState.Stopped -> getString(R.string.mesh_notification_stopped)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mesh_notification)
            .setContentTitle(getString(R.string.mesh_notification_title))
            .setContentText(text)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                R.drawable.ic_mesh_notification,
                getString(R.string.mesh_notification_stop),
                stopIntent
            )
            .build()
    }

    companion object {
        const val ACTION_START = "com.jss.bitchat.action.START_MESH"
        const val ACTION_STOP = "com.jss.bitchat.action.STOP_MESH"

        private const val CHANNEL_ID = "mesh_session"
        private const val NOTIFICATION_ID = 1001
    }
}
