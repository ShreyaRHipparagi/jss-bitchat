package com.jss.bitchat.core.bluetooth

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.core.location.LocationManagerCompat

/**
 * Snapshot of the device's BLE hardware, adapter, Location service, and permission readiness.
 */
data class BleCapabilityStatus(
    val hasBleHardware: Boolean,
    val hasBluetoothAdapter: Boolean,
    val isBluetoothEnabled: Boolean,
    val canScan: Boolean,
    val canAdvertise: Boolean,
    val missingPermissions: List<String>,
    val isLocationEnabled: Boolean = true
) {
    /** True when the device can operate at least as a BLE Central (scan & connect). */
    val isReadyForCentral: Boolean
        get() = hasBleHardware &&
            hasBluetoothAdapter &&
            isBluetoothEnabled &&
            canScan &&
            missingPermissions.isEmpty()

    /** True when the device supports both Central and Peripheral/Advertising roles. */
    val isReadyForFullMesh: Boolean
        get() = isReadyForCentral && canAdvertise
}

/**
 * Safely evaluates BLE hardware capabilities, adapter state, Location services, and runtime permissions.
 */
class BleCapabilities(
    private val context: Context
) {
    fun checkStatus(sdkInt: Int = Build.VERSION.SDK_INT): BleCapabilityStatus {
        val hasBleHardware = context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
        val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = bluetoothManager?.adapter
        val hasAdapter = adapter != null
        val isEnabled = adapter?.isEnabled == true
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val isLocationEnabled = locationManager?.let { LocationManagerCompat.isLocationEnabled(it) } ?: true
        val missingPermissions = BlePermissions.missingPermissions(context, sdkInt)

        val canScan = hasBleHardware && isEnabled && try {
            adapter?.bluetoothLeScanner != null
        } catch (_: SecurityException) {
            false
        }

        val canAdvertise = hasBleHardware && isEnabled && try {
            adapter?.isMultipleAdvertisementSupported == true && adapter.bluetoothLeAdvertiser != null
        } catch (_: SecurityException) {
            false
        }

        return BleCapabilityStatus(
            hasBleHardware = hasBleHardware,
            hasBluetoothAdapter = hasAdapter,
            isBluetoothEnabled = isEnabled,
            canScan = canScan,
            canAdvertise = canAdvertise,
            missingPermissions = missingPermissions,
            isLocationEnabled = isLocationEnabled
        )
    }

    /**
     * Evaluates preconditions before opening GATT server / scanner / advertiser so the UI
     * receives an accurate, actionable [BleStartResult] when startup cannot proceed.
     */
    fun evaluatePrecondition(sdkInt: Int = Build.VERSION.SDK_INT): BleStartResult? {
        return evaluatePrecondition(checkStatus(sdkInt), sdkInt)
    }

    companion object {
        fun requiresLocationServiceForScan(sdkInt: Int = Build.VERSION.SDK_INT): Boolean {
            return sdkInt < Build.VERSION_CODES.S
        }

        fun evaluatePrecondition(
            status: BleCapabilityStatus,
            sdkInt: Int = Build.VERSION_CODES.S
        ): BleStartResult? {
            if (!status.hasBleHardware || !status.hasBluetoothAdapter) {
                return BleStartResult.HardwareUnsupported(
                    "This device does not support Bluetooth Low Energy."
                )
            }
            if (status.missingPermissions.isNotEmpty()) {
                return BleStartResult.MissingPermissions(status.missingPermissions)
            }
            if (!status.isBluetoothEnabled) {
                return BleStartResult.BluetoothDisabled(
                    "Bluetooth is turned off. Turn on Bluetooth to start the offline mesh."
                )
            }
            if (requiresLocationServiceForScan(sdkInt) && !status.isLocationEnabled) {
                return BleStartResult.LocationServicesDisabled(
                    "Location services must be enabled on Android 8–11 to scan for nearby BLE peers."
                )
            }
            return null
        }
    }
}
