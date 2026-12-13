package com.universalremote.core.protocol.wifi

import android.util.Base64
import com.universalremote.core.command.CommunicationAdapter
import com.universalremote.core.model.CommandResult
import com.universalremote.core.model.ConnectionMethod
import com.universalremote.core.model.ConnectionStatus
import com.universalremote.core.model.Device
import com.universalremote.core.model.PairingState
import com.universalremote.core.model.ProtocolType
import com.universalremote.core.model.RemoteCommand
import com.universalremote.core.model.RemoteCommandType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SamsungTvAdapter @Inject constructor(
    private val okHttpClient: OkHttpClient
) : CommunicationAdapter {

    override val supportedProtocols: Set<ProtocolType> = setOf(ProtocolType.SAMSUNG_WS)
    override val connectionMethod: ConnectionMethod = ConnectionMethod.WIFI

    private val activeSockets = ConcurrentHashMap<String, WebSocket>()
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun connect(device: Device): ConnectionStatus = withContext(Dispatchers.IO) {
        val ip = device.ipAddress ?: return@withContext ConnectionStatus.ERROR
        val port = device.port ?: 8001
        val tokenParam = device.pairingMetadata?.let { "&token=$it" }.orEmpty()
        val appName = Base64.encodeToString("UniversalRemote".toByteArray(), Base64.NO_WRAP)
        val scheme = if (port == 8002) "wss" else "ws"
        val url = "$scheme://$ip:$port/api/v2/channels/samsung.remote.control?name=$appName$tokenParam"

        val deferred = CompletableDeferred<ConnectionStatus>()
        val request = Request.Builder().url(url).build()
        val ws = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                activeSockets[device.id] = webSocket
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val event = runCatching {
                    json.parseToJsonElement(text).jsonObject["event"]?.jsonPrimitive?.content
                }.getOrNull()
                when (event) {
                    "ms.channel.connect" -> deferred.complete(ConnectionStatus.CONNECTED)
                    "ms.channel.unauthorized" -> deferred.complete(ConnectionStatus.PAIRING_REQUIRED)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                activeSockets.remove(device.id)
                if (!deferred.isCompleted) deferred.complete(ConnectionStatus.ERROR)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                activeSockets.remove(device.id)
            }
        })

        withTimeoutOrNull(4500L) { deferred.await() } ?: run {
            ws.cancel()
            ConnectionStatus.ERROR
        }
    }

    override suspend fun disconnect(device: Device) {
        activeSockets.remove(device.id)?.close(1000, "User disconnected")
    }

    override suspend fun startPairing(device: Device): PairingState = withContext(Dispatchers.IO) {
        val ip = device.ipAddress ?: return@withContext PairingState.Failed("Missing Samsung TV IP address")
        val port = device.port ?: 8001
        val appName = Base64.encodeToString("UniversalRemote".toByteArray(), Base64.NO_WRAP)
        val scheme = if (port == 8002) "wss" else "ws"
        val url = "$scheme://$ip:$port/api/v2/channels/samsung.remote.control?name=$appName"

        val deferred = CompletableDeferred<PairingState>()
        okHttpClient.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
                val event = root["event"]?.jsonPrimitive?.content
                when (event) {
                    "ms.channel.connect" -> {
                        val token = root["data"]?.jsonObject?.get("token")?.jsonPrimitive?.content
                        activeSockets[device.id] = webSocket
                        deferred.complete(PairingState.Paired(token))
                    }
                    "ms.channel.unauthorized" -> {
                        deferred.complete(PairingState.Rejected("Pairing rejected on Samsung TV"))
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (!deferred.isCompleted) {
                    deferred.complete(PairingState.Failed(t.message ?: "Unable to reach Samsung TV"))
                }
            }
        })

        withTimeoutOrNull(15_000L) { deferred.await() }
            ?: PairingState.AwaitingDeviceConfirmation("Accept the UniversalRemote prompt on your Samsung TV.")
    }

    override suspend fun submitPairingPin(device: Device, pin: String): PairingState =
        PairingState.NotRequired

    override suspend fun sendCommand(device: Device, command: RemoteCommand): CommandResult {
        val keyCode = mapKey(command.type)
            ?: return CommandResult.UnsupportedCommand(command.type, ProtocolType.SAMSUNG_WS)

        val socket = activeSockets[device.id] ?: run {
            val status = connect(device)
            if (status == ConnectionStatus.PAIRING_REQUIRED) {
                return CommandResult.PairingRequired("Approve UniversalRemote on your Samsung TV")
            }
            if (status != ConnectionStatus.CONNECTED) {
                return CommandResult.Failure("Samsung TV is unreachable at ${device.ipAddress}")
            }
            activeSockets[device.id]
        } ?: return CommandResult.Failure("WebSocket not connected")

        val payload = """
            {
              "method": "ms.remote.control",
              "params": {
                "Cmd": "Click",
                "DataOfCmd": "$keyCode",
                "Option": "false",
                "TypeOfRemote": "SendRemoteKey"
              }
            }
        """.trimIndent()

        return if (socket.send(payload)) {
            CommandResult.Success("Sent $keyCode")
        } else {
            activeSockets.remove(device.id)
            CommandResult.Failure("Failed to send command over Samsung WebSocket")
        }
    }

    override fun supportedCommandsFor(protocol: ProtocolType): Set<RemoteCommandType> = setOf(
        RemoteCommandType.POWER, RemoteCommandType.UP, RemoteCommandType.DOWN,
        RemoteCommandType.LEFT, RemoteCommandType.RIGHT, RemoteCommandType.OK,
        RemoteCommandType.BACK, RemoteCommandType.HOME, RemoteCommandType.MENU,
        RemoteCommandType.VOLUME_UP, RemoteCommandType.VOLUME_DOWN, RemoteCommandType.MUTE,
        RemoteCommandType.CHANNEL_UP, RemoteCommandType.CHANNEL_DOWN,
        RemoteCommandType.PLAY, RemoteCommandType.PAUSE, RemoteCommandType.STOP,
        RemoteCommandType.REWIND, RemoteCommandType.FAST_FORWARD,
        RemoteCommandType.NUMBER_0, RemoteCommandType.NUMBER_1, RemoteCommandType.NUMBER_2,
        RemoteCommandType.NUMBER_3, RemoteCommandType.NUMBER_4, RemoteCommandType.NUMBER_5,
        RemoteCommandType.NUMBER_6, RemoteCommandType.NUMBER_7, RemoteCommandType.NUMBER_8,
        RemoteCommandType.NUMBER_9, RemoteCommandType.INPUT_SOURCE, RemoteCommandType.INFO,
        RemoteCommandType.EXIT
    )

    private fun mapKey(type: RemoteCommandType): String? = when (type) {
        RemoteCommandType.POWER -> "KEY_POWER"
        RemoteCommandType.UP -> "KEY_UP"
        RemoteCommandType.DOWN -> "KEY_DOWN"
        RemoteCommandType.LEFT -> "KEY_LEFT"
        RemoteCommandType.RIGHT -> "KEY_RIGHT"
        RemoteCommandType.OK -> "KEY_ENTER"
        RemoteCommandType.BACK -> "KEY_RETURN"
        RemoteCommandType.HOME -> "KEY_HOME"
        RemoteCommandType.MENU -> "KEY_MENU"
        RemoteCommandType.VOLUME_UP -> "KEY_VOLUP"
        RemoteCommandType.VOLUME_DOWN -> "KEY_VOLDOWN"
        RemoteCommandType.MUTE -> "KEY_MUTE"
        RemoteCommandType.CHANNEL_UP -> "KEY_CHUP"
        RemoteCommandType.CHANNEL_DOWN -> "KEY_CHDOWN"
        RemoteCommandType.PLAY -> "KEY_PLAY"
        RemoteCommandType.PAUSE -> "KEY_PAUSE"
        RemoteCommandType.STOP -> "KEY_STOP"
        RemoteCommandType.REWIND -> "KEY_REWIND"
        RemoteCommandType.FAST_FORWARD -> "KEY_FF"
        RemoteCommandType.NUMBER_0 -> "KEY_0"
        RemoteCommandType.NUMBER_1 -> "KEY_1"
        RemoteCommandType.NUMBER_2 -> "KEY_2"
        RemoteCommandType.NUMBER_3 -> "KEY_3"
        RemoteCommandType.NUMBER_4 -> "KEY_4"
        RemoteCommandType.NUMBER_5 -> "KEY_5"
        RemoteCommandType.NUMBER_6 -> "KEY_6"
        RemoteCommandType.NUMBER_7 -> "KEY_7"
        RemoteCommandType.NUMBER_8 -> "KEY_8"
        RemoteCommandType.NUMBER_9 -> "KEY_9"
        RemoteCommandType.INPUT_SOURCE -> "KEY_SOURCE"
        RemoteCommandType.INFO -> "KEY_INFO"
        RemoteCommandType.EXIT -> "KEY_EXIT"
        else -> null
    }
}
