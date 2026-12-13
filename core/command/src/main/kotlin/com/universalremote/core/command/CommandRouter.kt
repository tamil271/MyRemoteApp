package com.universalremote.core.command

import com.universalremote.core.database.DeviceRepository
import com.universalremote.core.model.CommandResult
import com.universalremote.core.model.ConnectionStatus
import com.universalremote.core.model.Device
import com.universalremote.core.model.PairingState
import com.universalremote.core.model.ProtocolType
import com.universalremote.core.model.RemoteCommand
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Central Command Router.
 * Workflow:
 * 1. Identify target device
 * 2. Resolve CommunicationAdapter by protocol
 * 3. Translate and transmit command with timeout protection
 * 4. Log diagnostics and update connection status
 */
@Singleton
class CommandRouter @Inject constructor(
    private val adapters: Set<@JvmSuppressWildcards CommunicationAdapter>,
    private val deviceRepository: DeviceRepository
) {
    private val adapterByProtocol: Map<ProtocolType, CommunicationAdapter> by lazy {
        buildMap {
            for (adapter in adapters) {
                for (protocol in adapter.supportedProtocols) {
                    put(protocol, adapter)
                }
            }
        }
    }

    fun hasAdapter(protocol: ProtocolType): Boolean = adapterByProtocol.containsKey(protocol)

    suspend fun connect(device: Device): ConnectionStatus {
        val adapter = adapterByProtocol[device.protocol] ?: return ConnectionStatus.UNSUPPORTED
        deviceRepository.updateConnectionStatus(device.id, ConnectionStatus.CONNECTING)
        val status = runCatching {
            withTimeoutOrNull(CONNECT_TIMEOUT_MS) { adapter.connect(device) }
                ?: ConnectionStatus.ERROR
        }.getOrElse { ConnectionStatus.ERROR }

        deviceRepository.updateConnectionStatus(device.id, status)
        deviceRepository.logEvent(
            deviceId = device.id,
            eventType = "CONNECT",
            status = status.name,
            details = "Protocol=${device.protocol}, endpoint=${device.ipAddress ?: device.bluetoothAddress ?: device.irProfileId}"
        )
        return status
    }

    suspend fun disconnect(device: Device) {
        val adapter = adapterByProtocol[device.protocol] ?: return
        runCatching { adapter.disconnect(device) }
        deviceRepository.updateConnectionStatus(device.id, ConnectionStatus.DISCONNECTED)
        deviceRepository.logEvent(device.id, "DISCONNECT", "OK", "Disconnected by user")
    }

    suspend fun startPairing(device: Device): PairingState {
        val adapter = adapterByProtocol[device.protocol]
            ?: return PairingState.Failed("No adapter registered for ${device.protocol}")
        val state = runCatching { adapter.startPairing(device) }
            .getOrElse { PairingState.Failed(it.message ?: "Pairing error") }
        deviceRepository.logEvent(device.id, "PAIRING_START", state::class.simpleName ?: "UNKNOWN", state.toString())
        return state
    }

    suspend fun submitPairingPin(device: Device, pin: String): PairingState {
        val adapter = adapterByProtocol[device.protocol]
            ?: return PairingState.Failed("No adapter registered for ${device.protocol}")
        val state = runCatching { adapter.submitPairingPin(device, pin) }
            .getOrElse { PairingState.Failed(it.message ?: "PIN verification error") }
        if (state is PairingState.Paired) {
            deviceRepository.saveDevice(
                device.copy(
                    pairingMetadata = state.encryptedTokenOrMetadata,
                    connectionStatus = ConnectionStatus.CONNECTED,
                    lastConnectedAt = System.currentTimeMillis()
                )
            )
        }
        deviceRepository.logEvent(device.id, "PAIRING_PIN", state::class.simpleName ?: "UNKNOWN", "PIN submitted")
        return state
    }

    suspend fun dispatch(device: Device, command: RemoteCommand, timeoutMs: Long = COMMAND_TIMEOUT_MS): CommandResult {
        val adapter = adapterByProtocol[device.protocol]
            ?: return CommandResult.Failure("No adapter available for ${device.protocol}", recoverable = false)

        val supported = adapter.supportedCommandsFor(device.protocol)
        if (supported.isNotEmpty() && command.type !in supported) {
            deviceRepository.logEvent(
                device.id,
                "COMMAND",
                "UNSUPPORTED",
                "Command ${command.type} not supported by ${device.protocol}"
            )
            return CommandResult.UnsupportedCommand(command.type, device.protocol)
        }

        val result = try {
            withTimeoutOrNull(timeoutMs) {
                adapter.sendCommand(device, command)
            } ?: CommandResult.Timeout(timeoutMs)
        } catch (t: Throwable) {
            CommandResult.Failure(t.message ?: "Command transmission failed", recoverable = true)
        }

        when (result) {
            is CommandResult.Success -> {
                deviceRepository.markDeviceUsed(device.id)
                deviceRepository.updateConnectionStatus(device.id, ConnectionStatus.CONNECTED)
            }
            is CommandResult.PairingRequired -> {
                deviceRepository.updateConnectionStatus(device.id, ConnectionStatus.PAIRING_REQUIRED)
            }
            is CommandResult.Timeout, is CommandResult.Failure -> {
                deviceRepository.updateConnectionStatus(device.id, ConnectionStatus.ERROR)
            }
            else -> Unit
        }

        deviceRepository.logEvent(
            deviceId = device.id,
            eventType = "COMMAND_${command.type.name}",
            status = result::class.simpleName ?: "UNKNOWN",
            details = when (result) {
                is CommandResult.Success -> result.message ?: "OK"
                is CommandResult.Failure -> result.reason
                is CommandResult.Timeout -> "Timed out after ${result.timeoutMs}ms"
                is CommandResult.UnsupportedCommand -> "Unsupported on ${result.protocol}"
                is CommandResult.PairingRequired -> result.reason
                is CommandResult.PermissionDenied -> "Missing permission: ${result.permission}"
            }
        )
        return result
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 6_000L
        private const val COMMAND_TIMEOUT_MS = 4_000L
    }
}
