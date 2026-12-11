package com.jss.bitchat.core.bluetooth

/**
 * Explicit outcome of attempting to start the BLE transport engine.
 *
 * Replaces opaque boolean failures so higher layers can distinguish Bluetooth
 * being turned off from missing runtime permissions, disabled Location services
 * on Android 8..11, or GATT/advertising hardware failure.
 */
sealed interface BleStartResult {
    data class Started(
        val canAdvertise: Boolean,
        val serverReady: Boolean,
        val scanStarted: Boolean
    ) : BleStartResult

    data class MissingPermissions(val missing: List<String>) : BleStartResult

    data class HardwareUnsupported(val reason: String) : BleStartResult

    data class BluetoothDisabled(val reason: String) : BleStartResult

    data class LocationServicesDisabled(val reason: String) : BleStartResult

    data class StartupFailed(val reason: String) : BleStartResult
}
