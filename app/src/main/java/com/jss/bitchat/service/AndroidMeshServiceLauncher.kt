package com.jss.bitchat.service

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.jss.bitchat.core.bluetooth.BleCapabilities
import com.jss.bitchat.core.domain.service.MeshServiceLauncher
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidMeshServiceLauncher @Inject constructor(
    @ApplicationContext private val context: Context
) : MeshServiceLauncher {

    override fun startMeshService() {
        // Never call startForegroundService unless connectedDevice preconditions pass,
        // otherwise Android 14+ throws SecurityException / ForegroundServiceDidNotStartInTimeException.
        if (BleCapabilities(context).evaluatePrecondition() != null) {
            return
        }
        ContextCompat.startForegroundService(
            context,
            Intent(context, MeshForegroundService::class.java)
                .setAction(MeshForegroundService.ACTION_START)
        )
    }

    override fun stopMeshService() {
        context.stopService(Intent(context, MeshForegroundService::class.java))
    }
}
