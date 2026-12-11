package com.jss.bitchat.core.bluetooth

import android.Manifest
import android.os.Build
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BleStartResultTest {

    @Test
    fun `evaluatePrecondition returns BluetoothDisabled when adapter is off`() {
        val status = BleCapabilityStatus(
            hasBleHardware = true,
            hasBluetoothAdapter = true,
            isBluetoothEnabled = false,
            canScan = false,
            canAdvertise = false,
            missingPermissions = emptyList(),
            isLocationEnabled = true
        )

        val result = BleCapabilities.evaluatePrecondition(status, sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        assertThat(result).isInstanceOf(BleStartResult.BluetoothDisabled::class.java)
    }

    @Test
    fun `evaluatePrecondition returns MissingPermissions before BluetoothDisabled`() {
        val status = BleCapabilityStatus(
            hasBleHardware = true,
            hasBluetoothAdapter = true,
            isBluetoothEnabled = false,
            canScan = false,
            canAdvertise = false,
            missingPermissions = listOf(Manifest.permission.BLUETOOTH_SCAN),
            isLocationEnabled = true
        )

        val result = BleCapabilities.evaluatePrecondition(status, sdkInt = Build.VERSION_CODES.S)
        assertThat(result).isInstanceOf(BleStartResult.MissingPermissions::class.java)
        val missing = result as BleStartResult.MissingPermissions
        assertThat(missing.missing).containsExactly(Manifest.permission.BLUETOOTH_SCAN)
    }

    @Test
    fun `evaluatePrecondition requires location services only below Android 12`() {
        val status = BleCapabilityStatus(
            hasBleHardware = true,
            hasBluetoothAdapter = true,
            isBluetoothEnabled = true,
            canScan = true,
            canAdvertise = true,
            missingPermissions = emptyList(),
            isLocationEnabled = false
        )

        val legacyResult = BleCapabilities.evaluatePrecondition(status, sdkInt = Build.VERSION_CODES.R)
        val modernResult = BleCapabilities.evaluatePrecondition(status, sdkInt = Build.VERSION_CODES.S)

        assertThat(legacyResult).isInstanceOf(BleStartResult.LocationServicesDisabled::class.java)
        assertThat(modernResult).isNull()
    }

    @Test
    fun `evaluatePrecondition returns HardwareUnsupported when BLE is absent`() {
        val status = BleCapabilityStatus(
            hasBleHardware = false,
            hasBluetoothAdapter = false,
            isBluetoothEnabled = false,
            canScan = false,
            canAdvertise = false,
            missingPermissions = emptyList(),
            isLocationEnabled = true
        )

        val result = BleCapabilities.evaluatePrecondition(status, sdkInt = Build.VERSION_CODES.S)
        assertThat(result).isInstanceOf(BleStartResult.HardwareUnsupported::class.java)
    }
}
