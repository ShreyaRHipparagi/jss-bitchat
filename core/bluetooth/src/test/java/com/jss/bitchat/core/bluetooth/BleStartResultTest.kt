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
            isLocationEnabled = false
        )

        val result = BleCapabilities.evaluatePrecondition(status, sdkInt = Build.VERSION_CODES.S)
        assertThat(result).isInstanceOf(BleStartResult.MissingPermissions::class.java)
        val missing = result as BleStartResult.MissingPermissions
        assertThat(missing.missing).containsExactly(Manifest.permission.BLUETOOTH_SCAN)
    }

    @Test
    fun `evaluatePrecondition checks BluetoothDisabled before LocationServicesDisabled on legacy OS`() {
        val status = BleCapabilityStatus(
            hasBleHardware = true,
            hasBluetoothAdapter = true,
            isBluetoothEnabled = false,
            canScan = false,
            canAdvertise = false,
            missingPermissions = emptyList(),
            isLocationEnabled = false
        )

        val result = BleCapabilities.evaluatePrecondition(status, sdkInt = Build.VERSION_CODES.Q)
        assertThat(result).isInstanceOf(BleStartResult.BluetoothDisabled::class.java)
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

        val api26Result = BleCapabilities.evaluatePrecondition(status, sdkInt = Build.VERSION_CODES.O)
        val api30Result = BleCapabilities.evaluatePrecondition(status, sdkInt = Build.VERSION_CODES.R)
        val api31Result = BleCapabilities.evaluatePrecondition(status, sdkInt = Build.VERSION_CODES.S)
        val api34Result = BleCapabilities.evaluatePrecondition(status, sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)

        assertThat(api26Result).isInstanceOf(BleStartResult.LocationServicesDisabled::class.java)
        assertThat(api30Result).isInstanceOf(BleStartResult.LocationServicesDisabled::class.java)
        assertThat(api31Result).isNull()
        assertThat(api34Result).isNull()
    }

    @Test
    fun `evaluatePrecondition allows central-only device when advertising is unsupported`() {
        val status = BleCapabilityStatus(
            hasBleHardware = true,
            hasBluetoothAdapter = true,
            isBluetoothEnabled = true,
            canScan = true,
            canAdvertise = false,
            missingPermissions = emptyList(),
            isLocationEnabled = true
        )

        assertThat(status.isReadyForCentral).isTrue()
        assertThat(status.isReadyForFullMesh).isFalse()
        assertThat(BleCapabilities.evaluatePrecondition(status, sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)).isNull()
    }

    @Test
    fun `evaluatePrecondition returns HardwareUnsupported when BLE or adapter is absent`() {
        val noBle = BleCapabilityStatus(
            hasBleHardware = false,
            hasBluetoothAdapter = true,
            isBluetoothEnabled = false,
            canScan = false,
            canAdvertise = false,
            missingPermissions = emptyList(),
            isLocationEnabled = true
        )
        val noAdapter = noBle.copy(hasBleHardware = true, hasBluetoothAdapter = false)

        assertThat(BleCapabilities.evaluatePrecondition(noBle)).isInstanceOf(BleStartResult.HardwareUnsupported::class.java)
        assertThat(BleCapabilities.evaluatePrecondition(noAdapter)).isInstanceOf(BleStartResult.HardwareUnsupported::class.java)
    }
}
