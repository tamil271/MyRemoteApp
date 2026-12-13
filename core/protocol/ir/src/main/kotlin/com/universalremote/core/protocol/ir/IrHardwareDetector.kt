package com.universalremote.core.protocol.ir

import android.content.Context
import android.hardware.ConsumerIrManager
import android.hardware.usb.UsbManager
import com.universalremote.core.model.IrHardwareStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class IrHardwareDetector @Inject constructor(
    @ApplicationContext private val context: Context,
    private val externalIrBridge: ExternalIrBridge
) {
    private val irManager: ConsumerIrManager? by lazy {
        context.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
    }

    fun getHardwareStatus(): IrHardwareStatus {
        val builtIn = irManager
        if (builtIn != null && builtIn.hasIrEmitter()) {
            val ranges = runCatching {
                builtIn.carrierFrequencies?.map { it.minFrequency to it.maxFrequency }.orEmpty()
            }.getOrDefault(emptyList())
            return IrHardwareStatus.Available(ranges)
        }

        val externalName = externalIrBridge.connectedDeviceName(context.getSystemService(Context.USB_SERVICE) as? UsbManager)
        if (externalName != null) {
            return IrHardwareStatus.ExternalUsbConnected(externalName)
        }

        return IrHardwareStatus.NoBuiltInEmitter
    }

    fun hasBuiltInIr(): Boolean = irManager?.hasIrEmitter() == true

    fun transmitBuiltIn(carrierFrequencyHz: Int, patternMicros: IntArray): Result<Unit> {
        val manager = irManager ?: return Result.failure(IllegalStateException("ConsumerIrManager unavailable"))
        if (!manager.hasIrEmitter()) {
            return Result.failure(IllegalStateException("Device does not have a built-in IR blaster"))
        }
        return runCatching {
            manager.transmit(carrierFrequencyHz, patternMicros)
        }
    }
}
