package com.jss.bitchat.core.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.IOException

/**
 * Wraps Android BLE L2CAP Connection-Oriented Channels (CoC, API 29+) so paired or unbonded
 * connected BLE peers can upgrade voice calls to a streaming Bluetooth data channel.
 *
 * When a device is on API 26-28 or a chipset rejects L2CAP CoC, callers cleanly fall back to
 * low-bitrate ADPCM frames over the BLE GATT control channel.
 */
object BleL2capVoiceSocket {

    data class ServerHandle(
        val psm: Int,
        private val serverSocket: BluetoothServerSocket
    ) : Closeable {
        @SuppressLint("MissingPermission")
        suspend fun accept(timeoutMs: Int = 5_000): BluetoothSocket? = withContext(Dispatchers.IO) {
            try {
                serverSocket.accept(timeoutMs)
            } catch (_: IOException) {
                null
            } catch (_: SecurityException) {
                null
            }
        }

        override fun close() {
            runCatching { serverSocket.close() }
        }
    }

    @SuppressLint("MissingPermission")
    fun openServer(context: Context): ServerHandle? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return null
        val adapter = manager.adapter ?: return null
        return try {
            if (!adapter.isEnabled) return null
            val server = adapter.listenUsingInsecureL2capChannel()
            val psm = server.psm
            if (psm <= 0) {
                runCatching { server.close() }
                null
            } else {
                ServerHandle(psm = psm, serverSocket = server)
            }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun connectClient(device: BluetoothDevice, psm: Int): BluetoothSocket? = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || psm <= 0) return@withContext null
        var socket: BluetoothSocket? = null
        try {
            socket = device.createInsecureL2capChannel(psm)
            socket.connect()
            socket
        } catch (_: IOException) {
            runCatching { socket?.close() }
            null
        } catch (_: SecurityException) {
            runCatching { socket?.close() }
            null
        }
    }
}
