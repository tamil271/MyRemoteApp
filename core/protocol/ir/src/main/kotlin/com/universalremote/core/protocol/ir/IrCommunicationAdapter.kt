package com.universalremote.core.protocol.ir

import com.universalremote.core.command.CommunicationAdapter
import com.universalremote.core.database.DeviceRepository
import com.universalremote.core.model.CommandResult
import com.universalremote.core.model.ConnectionMethod
import com.universalremote.core.model.ConnectionStatus
import com.universalremote.core.model.Device
import com.universalremote.core.model.IrHardwareStatus
import com.universalremote.core.model.PairingState
import com.universalremote.core.model.ProtocolType
import com.universalremote.core.model.RemoteCommand
import com.universalremote.core.model.RemoteCommandType
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class IrCommunicationAdapter @Inject constructor(
    private val hardwareDetector: IrHardwareDetector,
    private val externalIrBridge: ExternalIrBridge,
    private val deviceRepository: DeviceRepository
) : CommunicationAdapter {

    override val supportedProtocols: Set<ProtocolType> = setOf(
        ProtocolType.IR_NEC,
        ProtocolType.IR_SONY_SIRC,
        ProtocolType.IR_RC5,
        ProtocolType.IR_RC6,
        ProtocolType.IR_SAMSUNG32,
        ProtocolType.IR_PANASONIC,
        ProtocolType.IR_RAW_TIMING
    )

    override val connectionMethod: ConnectionMethod = ConnectionMethod.IR_BUILTIN

    override suspend fun connect(device: Device): ConnectionStatus {
        return when (hardwareDetector.getHardwareStatus()) {
            is IrHardwareStatus.Available,
            is IrHardwareStatus.ExternalUsbConnected -> ConnectionStatus.CONNECTED
            IrHardwareStatus.NoBuiltInEmitter -> ConnectionStatus.UNSUPPORTED
        }
    }

    override suspend fun disconnect(device: Device) {
        // IR is stateless and one-way; no persistent link to close.
    }

    override suspend fun startPairing(device: Device): PairingState = PairingState.NotRequired

    override suspend fun submitPairingPin(device: Device, pin: String): PairingState = PairingState.NotRequired

    override suspend fun sendCommand(device: Device, command: RemoteCommand): CommandResult {
        val status = hardwareDetector.getHardwareStatus()
        if (status is IrHardwareStatus.NoBuiltInEmitter) {
            return CommandResult.Failure(
                reason = "This phone has no built-in IR blaster and no external USB-C IR transmitter was detected.",
                errorCode = "NO_IR_HARDWARE",
                recoverable = false
            )
        }

        val profileId = device.irProfileId
            ?: return CommandResult.Failure(
                reason = "No IR profile is selected for ${device.name}. Select an IR profile in Device Settings.",
                errorCode = "NO_IR_PROFILE"
            )

        val codes = deviceRepository.getIrCodes(profileId)
        val irCode = codes.firstOrNull { it.commandType == command.type }
            ?: return CommandResult.Failure(
                reason = "No verified IR timing stored for ${command.type.name} in profile '$profileId'.",
                errorCode = "IR_CODE_MISSING"
            )

        val pattern = irCode.patternMicros.toIntArray()
        val txResult = when (status) {
            is IrHardwareStatus.Available -> hardwareDetector.transmitBuiltIn(irCode.frequencyHz, pattern)
            is IrHardwareStatus.ExternalUsbConnected -> externalIrBridge.transmit(irCode.frequencyHz, pattern)
            IrHardwareStatus.NoBuiltInEmitter -> return CommandResult.Failure("No IR hardware", recoverable = false)
        }

        return txResult.fold(
            onSuccess = {
                val verificationNote = if (irCode.isHardwareVerified) "Verified IR sent" else "Unverified test IR sent"
                CommandResult.Success(verificationNote)
            },
            onFailure = { err ->
                CommandResult.Failure(err.message ?: "IR transmission failed", errorCode = "IR_TX_ERROR")
            }
        )
    }

    suspend fun testRawPattern(frequencyHz: Int, patternMicros: IntArray): CommandResult {
        return when (val status = hardwareDetector.getHardwareStatus()) {
            is IrHardwareStatus.Available -> hardwareDetector.transmitBuiltIn(frequencyHz, patternMicros).fold(
                onSuccess = { CommandResult.Success("Test IR pulse transmitted (${frequencyHz} Hz)") },
                onFailure = { CommandResult.Failure(it.message ?: "IR test failed") }
            )
            is IrHardwareStatus.ExternalUsbConnected -> externalIrBridge.transmit(frequencyHz, patternMicros).fold(
                onSuccess = { CommandResult.Success("Test IR pulse transmitted via USB-C IR") },
                onFailure = { CommandResult.Failure(it.message ?: "External IR test failed") }
            )
            IrHardwareStatus.NoBuiltInEmitter -> CommandResult.Failure(
                reason = "No IR blaster hardware available on this device.",
                errorCode = "NO_IR_HARDWARE",
                recoverable = false
            )
        }
    }

    override fun supportedCommandsFor(protocol: ProtocolType): Set<RemoteCommandType> = setOf(
        RemoteCommandType.POWER,
        RemoteCommandType.UP,
        RemoteCommandType.DOWN,
        RemoteCommandType.LEFT,
        RemoteCommandType.RIGHT,
        RemoteCommandType.OK,
        RemoteCommandType.BACK,
        RemoteCommandType.HOME,
        RemoteCommandType.MENU,
        RemoteCommandType.VOLUME_UP,
        RemoteCommandType.VOLUME_DOWN,
        RemoteCommandType.MUTE,
        RemoteCommandType.CHANNEL_UP,
        RemoteCommandType.CHANNEL_DOWN,
        RemoteCommandType.PLAY,
        RemoteCommandType.PAUSE,
        RemoteCommandType.STOP,
        RemoteCommandType.REWIND,
        RemoteCommandType.FAST_FORWARD,
        RemoteCommandType.NUMBER_0,
        RemoteCommandType.NUMBER_1,
        RemoteCommandType.NUMBER_2,
        RemoteCommandType.NUMBER_3,
        RemoteCommandType.NUMBER_4,
        RemoteCommandType.NUMBER_5,
        RemoteCommandType.NUMBER_6,
        RemoteCommandType.NUMBER_7,
        RemoteCommandType.NUMBER_8,
        RemoteCommandType.NUMBER_9,
        RemoteCommandType.INPUT_SOURCE,
        RemoteCommandType.INFO,
        RemoteCommandType.EXIT
    )
}
