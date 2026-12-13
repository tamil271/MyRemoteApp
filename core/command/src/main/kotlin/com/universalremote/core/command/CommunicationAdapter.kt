package com.universalremote.core.command

import com.universalremote.core.model.CommandResult
import com.universalremote.core.model.ConnectionMethod
import com.universalremote.core.model.ConnectionStatus
import com.universalremote.core.model.Device
import com.universalremote.core.model.PairingState
import com.universalremote.core.model.ProtocolType
import com.universalremote.core.model.RemoteCommand
import com.universalremote.core.model.RemoteCommandType

/**
 * Independent protocol adapter contract.
 * Each transport (Wi-Fi manufacturer adapters, IR, Bluetooth) implements this interface.
 */
interface CommunicationAdapter {
    val supportedProtocols: Set<ProtocolType>
    val connectionMethod: ConnectionMethod

    suspend fun connect(device: Device): ConnectionStatus
    suspend fun disconnect(device: Device)
    suspend fun startPairing(device: Device): PairingState
    suspend fun submitPairingPin(device: Device, pin: String): PairingState
    suspend fun sendCommand(device: Device, command: RemoteCommand): CommandResult
    fun supportedCommandsFor(protocol: ProtocolType): Set<RemoteCommandType>
}
