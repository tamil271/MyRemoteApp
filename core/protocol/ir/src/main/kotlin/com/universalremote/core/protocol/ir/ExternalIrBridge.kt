package com.universalremote.core.protocol.ir

import android.hardware.usb.UsbManager
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Abstraction for external USB-C IR transmitters (e.g., CDC/HID USB-C IR dongles).
 */
interface ExternalIrBridge {
    fun connectedDeviceName(usbManager: UsbManager?): String?
    suspend fun transmit(carrierFrequencyHz: Int, patternMicros: IntArray): Result<Unit>
}

@Singleton
class DefaultExternalIrBridge @Inject constructor() : ExternalIrBridge {
    override fun connectedDeviceName(usbManager: UsbManager?): String? {
        if (usbManager == null) return null
        // Detect attached USB devices; specific VID/PID matching is added per supported dongle.
        val devices = runCatching { usbManager.deviceList.values }.getOrDefault(emptyList())
        val knownIrDongle = devices.firstOrNull { device ->
            val name = (device.productName ?: "").lowercase()
            name.contains("infrared") || name.contains("ir blaster") || name.contains("irda")
        }
        return knownIrDongle?.productName ?: knownIrDongle?.deviceName
    }

    override suspend fun transmit(carrierFrequencyHz: Int, patternMicros: IntArray): Result<Unit> {
        return Result.failure(
            UnsupportedOperationException("No compatible external USB-C IR transmitter driver is active.")
        )
    }
}
