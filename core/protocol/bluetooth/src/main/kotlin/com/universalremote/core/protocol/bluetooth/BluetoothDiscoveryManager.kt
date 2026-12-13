package com.universalremote.core.protocol.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.universalremote.core.model.CompatibilityStatus
import com.universalremote.core.model.ConnectionMethod
import com.universalremote.core.model.DeviceCategory
import com.universalremote.core.model.DiscoveryResult
import com.universalremote.core.model.ProtocolType
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BluetoothDiscoveryManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val bluetoothAdapter: BluetoothAdapter? by lazy {
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    }

    fun isBluetoothSupported(): Boolean = bluetoothAdapter != null
    fun isBluetoothEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    fun hasScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    /**
     * Lists already-bonded Bluetooth devices and evaluates whether they advertise
     * compatible remote-control profiles (never assuming discovery == compatibility).
     */
    @SuppressLint("MissingPermission")
    fun getBondedDevicesWithCompatibility(): List<DiscoveryResult> {
        if (!hasConnectPermission() || bluetoothAdapter == null) return emptyList()
        val bonded = bluetoothAdapter?.bondedDevices.orEmpty()
        return bonded.map { device -> evaluateDevice(device) }
    }

    @SuppressLint("MissingPermission")
    internal fun evaluateDevice(device: BluetoothDevice): DiscoveryResult {
        val name = device.name ?: "Bluetooth Device"
        val majorClass = device.bluetoothClass?.majorDeviceClass
        val uuids = device.uuids?.map { it.uuid.toString().lowercase() }.orEmpty()

        val hasHid = uuids.any { it.startsWith("00001812") || it.startsWith("00001124") }
        val isTvOrAv = majorClass == BluetoothClass.Device.Major.AUDIO_VIDEO ||
            name.contains("tv", ignoreCase = true) ||
            name.contains("fire", ignoreCase = true) ||
            name.contains("shield", ignoreCase = true)

        val (compat, protocol, reason) = when {
            hasHid -> Triple(
                CompatibilityStatus.SUPPORTED,
                ProtocolType.BT_HID_DEVICE,
                "Bluetooth HID / HOGP profile advertised."
            )
            isTvOrAv -> Triple(
                CompatibilityStatus.UNVERIFIED_COMPATIBILITY,
                ProtocolType.BT_HID_DEVICE,
                "Media/TV Bluetooth device detected; requires HID host support verification on target."
            )
            else -> Triple(
                CompatibilityStatus.UNSUPPORTED,
                null,
                "Bluetooth device does not advertise a compatible remote-control profile."
            )
        }

        return DiscoveryResult(
            discoveryId = "bt_${device.address}",
            displayName = name,
            manufacturer = "Bluetooth",
            model = device.address,
            category = DeviceCategory.BLUETOOTH_DEVICE,
            connectionMethod = ConnectionMethod.BLUETOOTH,
            serviceType = "BLUETOOTH",
            bluetoothAddress = device.address,
            detectedProtocol = protocol,
            compatibilityStatus = compat,
            compatibilityReason = reason
        )
    }
}
