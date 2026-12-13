package com.universalremote.core.protocol.wifi

import com.universalremote.core.command.CommunicationAdapter
import com.universalremote.core.model.CommandResult
import com.universalremote.core.model.ConnectionMethod
import com.universalremote.core.model.ConnectionStatus
import com.universalremote.core.model.Device
import com.universalremote.core.model.PairingState
import com.universalremote.core.model.ProtocolType
import com.universalremote.core.model.RemoteCommand
import com.universalremote.core.model.RemoteCommandType
import kotlinx.coroutines.delay
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local-network adapter for Amazon Fire TV / Fire Stick.
 *
 * Supports two local-first methods:
 * 1. Fire TV Remote REST API (port 8080 + DIAL wake on 8009) with 4-digit on-screen PIN pairing.
 * 2. Existing ADB over TCP/IP (port 5555) with RSA key authorization when ADB Debugging is enabled.
 */
@Singleton
class FireTvAdapter @Inject constructor(
    private val adbClient: AdbFireTvClient,
    private val restClient: FireTvRestClient
) : CommunicationAdapter {

    override val supportedProtocols: Set<ProtocolType> = setOf(ProtocolType.FIRE_TV_REMOTE)
    override val connectionMethod: ConnectionMethod = ConnectionMethod.WIFI

    private suspend fun resolveAdbPort(device: Device): Int {
        val current = device.port
        if (current != null && current <= 10000 && current != 8080) return current
        val ip = device.ipAddress ?: return DEFAULT_ADB_PORT
        return PortProber.findFirstOpenPort(ip, listOf(5555, 5556, 5557)) ?: DEFAULT_ADB_PORT
    }

    override suspend fun connect(device: Device): ConnectionStatus {
        val ip = device.ipAddress ?: return ConnectionStatus.ERROR
        val meta = device.pairingMetadata
        if (meta != null && meta.startsWith(REST_TOKEN_PREFIX)) {
            var openRest = PortProber.findFirstOpenPort(ip, listOf(8080), timeoutMs = 1500)
            if (openRest == null) {
                restClient.wakeRemoteService(ip)
                delay(600)
                openRest = PortProber.findFirstOpenPort(ip, listOf(8080), timeoutMs = 1500)
            }
            return if (openRest != null) ConnectionStatus.CONNECTED else ConnectionStatus.ERROR
        }
        if (meta == "adb_authorized" || device.port == DEFAULT_ADB_PORT) {
            val port = resolveAdbPort(device)
            return when (adbClient.connect(ip, port)) {
                AdbFireTvClient.ConnectResult.Connected -> ConnectionStatus.CONNECTED
                AdbFireTvClient.ConnectResult.AwaitingTvAuthorization -> ConnectionStatus.PAIRING_REQUIRED
                is AdbFireTvClient.ConnectResult.Unreachable -> ConnectionStatus.ERROR
            }
        }
        return ConnectionStatus.PAIRING_REQUIRED
    }

    override suspend fun disconnect(device: Device) {
        val ip = device.ipAddress ?: return
        adbClient.disconnect(ip)
    }

    override suspend fun startPairing(device: Device): PairingState {
        val ip = device.ipAddress ?: return PairingState.Failed("Missing Fire TV IP address.")

        // 1. Prefer PIN-based Fire TV Remote REST pairing (works without ADB Debugging)
        val pinDisplayResult = restClient.requestPinDisplay(ip)
        if (pinDisplayResult.isSuccess) {
            return PairingState.AwaitingPin(
                "Enter the 4-digit PIN displayed on your Fire TV screen."
            )
        }

        // 2. Fallback to existing ADB-over-Wi-Fi (port 5555) RSA pairing
        val port = resolveAdbPort(device)
        return when (val res = adbClient.connect(ip, port)) {
            AdbFireTvClient.ConnectResult.Connected -> PairingState.Paired("adb_authorized")
            AdbFireTvClient.ConnectResult.AwaitingTvAuthorization ->
                PairingState.AwaitingDeviceConfirmation(
                    "Check your Fire TV screen and select 'Always allow from this computer' → 'Allow'."
                )
            is AdbFireTvClient.ConnectResult.Unreachable -> {
                val restError = pinDisplayResult.exceptionOrNull()?.message
                PairingState.Failed(
                    listOfNotNull(restError, res.reason).joinToString(" | ")
                )
            }
        }
    }

    override suspend fun submitPairingPin(device: Device, pin: String): PairingState {
        val ip = device.ipAddress ?: return PairingState.Failed("Missing Fire TV IP address.")
        if (pin.isBlank()) return PairingState.Rejected("Enter the 4-digit PIN shown on your TV.")
        return restClient.verifyPin(ip, pin).fold(
            onSuccess = { token -> PairingState.Paired("$REST_TOKEN_PREFIX$token") },
            onFailure = { err -> PairingState.Rejected(err.message ?: "Invalid Fire TV PIN") }
        )
    }

    override suspend fun sendCommand(device: Device, command: RemoteCommand): CommandResult {
        val ip = device.ipAddress ?: return CommandResult.Failure("Missing Fire TV IP address.")
        val meta = device.pairingMetadata

        if (meta != null && meta.startsWith(REST_TOKEN_PREFIX)) {
            val token = meta.removePrefix(REST_TOKEN_PREFIX)

            if (command.type == RemoteCommandType.TEXT_INPUT) {
                val text = command.payload?.takeIf { it.isNotBlank() }
                    ?: return CommandResult.Failure("Text input cannot be empty.")
                return restClient.sendText(ip, token, text).fold(
                    onSuccess = { CommandResult.Success("Sent text to Fire TV") },
                    onFailure = { err -> mapRestError(err) }
                )
            }

            if (command.type == RemoteCommandType.VOICE_SEARCH) {
                val spoken = command.payload?.takeIf { it.isNotBlank() }
                    ?: return CommandResult.Failure("No spoken text recognized.")
                return restClient.sendText(ip, token, spoken).fold(
                    onSuccess = {
                        CommandResult.Success("Sent '$spoken' to Fire TV text field (open Search/Keyboard on TV first).")
                    },
                    onFailure = { err -> mapRestError(err) }
                )
            }

            val digit = digitCharFor(command.type)
            if (digit != null) {
                return restClient.sendText(ip, token, digit).fold(
                    onSuccess = { CommandResult.Success("Fire TV: $digit") },
                    onFailure = { err -> mapRestError(err) }
                )
            }

            val mediaAction = mapRestMediaAction(command.type)
            if (mediaAction != null) {
                return restClient.sendMediaAction(ip, token, mediaAction).fold(
                    onSuccess = { CommandResult.Success("Fire TV: ${command.type.name}") },
                    onFailure = { err -> mapRestError(err) }
                )
            }

            val action = mapRestAction(command.type)
                ?: return CommandResult.UnsupportedCommand(command.type, ProtocolType.FIRE_TV_REMOTE)

            return restClient.sendAction(ip, token, action).fold(
                onSuccess = { CommandResult.Success("Fire TV: ${command.type.name}") },
                onFailure = { err ->
                    if (command.type in setOf(RemoteCommandType.VOLUME_UP, RemoteCommandType.VOLUME_DOWN, RemoteCommandType.MUTE)) {
                        CommandResult.Failure(
                            "Volume/Mute not supported over Wi-Fi on this Fire TV Stick (most Fire Sticks control TV volume via IR). Try adding your TV as an IR device."
                        )
                    } else {
                        mapRestError(err)
                    }
                }
            )
        }

        // Existing ADB-over-Wi-Fi path
        val port = resolveAdbPort(device)
        val shellCmd = when (command.type) {
            RemoteCommandType.TEXT_INPUT -> {
                val text = command.payload?.takeIf { it.isNotBlank() }
                    ?: return CommandResult.Failure("Text input cannot be empty.")
                val escaped = text.replace("\\", "\\\\").replace("\"", "\\\"").replace(" ", "%s")
                "input text \"$escaped\""
            }
            RemoteCommandType.VOICE_SEARCH -> "input keyevent KEYCODE_SEARCH"
            else -> {
                val keycode = mapAdbKeyCode(command.type)
                    ?: return CommandResult.UnsupportedCommand(command.type, ProtocolType.FIRE_TV_REMOTE)
                "input keyevent $keycode"
            }
        }

        return adbClient.sendShellCommand(ip, port, shellCmd).fold(
            onSuccess = { CommandResult.Success("Fire TV (ADB): ${command.type.name}") },
            onFailure = { err ->
                val msg = err.message ?: "Fire TV command failed"
                if (msg.contains("Allow", ignoreCase = true)) {
                    CommandResult.PairingRequired(msg)
                } else {
                    CommandResult.Failure(msg)
                }
            }
        )
    }

    override fun supportedCommandsFor(protocol: ProtocolType): Set<RemoteCommandType> = setOf(
        RemoteCommandType.POWER,
        RemoteCommandType.UP, RemoteCommandType.DOWN, RemoteCommandType.LEFT, RemoteCommandType.RIGHT,
        RemoteCommandType.OK, RemoteCommandType.BACK, RemoteCommandType.HOME, RemoteCommandType.MENU,
        RemoteCommandType.PLAY, RemoteCommandType.PAUSE, RemoteCommandType.STOP,
        RemoteCommandType.REWIND, RemoteCommandType.FAST_FORWARD,
        RemoteCommandType.NUMBER_0, RemoteCommandType.NUMBER_1, RemoteCommandType.NUMBER_2,
        RemoteCommandType.NUMBER_3, RemoteCommandType.NUMBER_4, RemoteCommandType.NUMBER_5,
        RemoteCommandType.NUMBER_6, RemoteCommandType.NUMBER_7, RemoteCommandType.NUMBER_8,
        RemoteCommandType.NUMBER_9, RemoteCommandType.TEXT_INPUT, RemoteCommandType.VOICE_SEARCH,
        RemoteCommandType.SETTINGS
    )

    private fun mapRestError(err: Throwable): CommandResult =
        if (err is SecurityException) {
            CommandResult.PairingRequired(err.message ?: "Re-pair Fire TV PIN")
        } else {
            CommandResult.Failure(err.message ?: "Fire TV command failed")
        }

    private fun digitCharFor(type: RemoteCommandType): String? = when (type) {
        RemoteCommandType.NUMBER_0 -> "0"
        RemoteCommandType.NUMBER_1 -> "1"
        RemoteCommandType.NUMBER_2 -> "2"
        RemoteCommandType.NUMBER_3 -> "3"
        RemoteCommandType.NUMBER_4 -> "4"
        RemoteCommandType.NUMBER_5 -> "5"
        RemoteCommandType.NUMBER_6 -> "6"
        RemoteCommandType.NUMBER_7 -> "7"
        RemoteCommandType.NUMBER_8 -> "8"
        RemoteCommandType.NUMBER_9 -> "9"
        else -> null
    }

    private fun mapRestMediaAction(type: RemoteCommandType): String? = when (type) {
        RemoteCommandType.PLAY -> "play"
        RemoteCommandType.PAUSE -> "pause"
        RemoteCommandType.STOP -> "stop"
        RemoteCommandType.REWIND -> "rewind"
        RemoteCommandType.FAST_FORWARD -> "fast_forward"
        else -> null
    }

    private fun mapRestAction(type: RemoteCommandType): String? = when (type) {
        RemoteCommandType.UP -> "dpad_up"
        RemoteCommandType.DOWN -> "dpad_down"
        RemoteCommandType.LEFT -> "dpad_left"
        RemoteCommandType.RIGHT -> "dpad_right"
        RemoteCommandType.OK -> "select"
        RemoteCommandType.BACK -> "back"
        RemoteCommandType.HOME -> "home"
        RemoteCommandType.MENU -> "menu"
        RemoteCommandType.VOLUME_UP -> "volume_up"
        RemoteCommandType.VOLUME_DOWN -> "volume_down"
        RemoteCommandType.MUTE -> "mute"
        RemoteCommandType.POWER -> "sleep"
        RemoteCommandType.SETTINGS -> "settings"
        RemoteCommandType.INFO -> "info"
        else -> null
    }

    private fun mapAdbKeyCode(type: RemoteCommandType): String? = when (type) {
        RemoteCommandType.POWER -> "KEYCODE_POWER"
        RemoteCommandType.UP -> "KEYCODE_DPAD_UP"
        RemoteCommandType.DOWN -> "KEYCODE_DPAD_DOWN"
        RemoteCommandType.LEFT -> "KEYCODE_DPAD_LEFT"
        RemoteCommandType.RIGHT -> "KEYCODE_DPAD_RIGHT"
        RemoteCommandType.OK -> "KEYCODE_DPAD_CENTER"
        RemoteCommandType.BACK -> "KEYCODE_BACK"
        RemoteCommandType.HOME -> "KEYCODE_HOME"
        RemoteCommandType.MENU -> "KEYCODE_MENU"
        RemoteCommandType.VOLUME_UP -> "KEYCODE_VOLUME_UP"
        RemoteCommandType.VOLUME_DOWN -> "KEYCODE_VOLUME_DOWN"
        RemoteCommandType.MUTE -> "KEYCODE_VOLUME_MUTE"
        RemoteCommandType.PLAY -> "KEYCODE_MEDIA_PLAY"
        RemoteCommandType.PAUSE -> "KEYCODE_MEDIA_PAUSE"
        RemoteCommandType.STOP -> "KEYCODE_MEDIA_STOP"
        RemoteCommandType.REWIND -> "KEYCODE_MEDIA_REWIND"
        RemoteCommandType.FAST_FORWARD -> "KEYCODE_MEDIA_FAST_FORWARD"
        RemoteCommandType.NUMBER_0 -> "KEYCODE_0"
        RemoteCommandType.NUMBER_1 -> "KEYCODE_1"
        RemoteCommandType.NUMBER_2 -> "KEYCODE_2"
        RemoteCommandType.NUMBER_3 -> "KEYCODE_3"
        RemoteCommandType.NUMBER_4 -> "KEYCODE_4"
        RemoteCommandType.NUMBER_5 -> "KEYCODE_5"
        RemoteCommandType.NUMBER_6 -> "KEYCODE_6"
        RemoteCommandType.NUMBER_7 -> "KEYCODE_7"
        RemoteCommandType.NUMBER_8 -> "KEYCODE_8"
        RemoteCommandType.NUMBER_9 -> "KEYCODE_9"
        RemoteCommandType.SETTINGS -> "KEYCODE_SETTINGS"
        else -> null
    }

    companion object {
        const val DEFAULT_ADB_PORT = 5555
        private const val REST_TOKEN_PREFIX = "rest:"
    }
}
