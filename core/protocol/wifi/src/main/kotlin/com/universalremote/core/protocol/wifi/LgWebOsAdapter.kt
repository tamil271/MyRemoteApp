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
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LgWebOsAdapter @Inject constructor(
    private val okHttpClient: OkHttpClient
) : CommunicationAdapter {

    override val supportedProtocols: Set<ProtocolType> = setOf(ProtocolType.LG_WEBOS_SSAP)
    override val connectionMethod: ConnectionMethod = ConnectionMethod.WIFI

    private val activeSockets = ConcurrentHashMap<String, WebSocket>()
    private val requestCounter = AtomicInteger(1)
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun connect(device: Device): ConnectionStatus = withContext(Dispatchers.IO) {
        val ip = device.ipAddress ?: return@withContext ConnectionStatus.ERROR
        val port = device.port ?: 3000
        val url = "ws://$ip:$port"
        val deferred = CompletableDeferred<ConnectionStatus>()

        val ws = okHttpClient.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                activeSockets[device.id] = webSocket
                webSocket.send(buildRegisterMessage(device.pairingMetadata))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
                when (root["type"]?.jsonPrimitive?.content) {
                    "registered" -> if (!deferred.isCompleted) deferred.complete(ConnectionStatus.CONNECTED)
                    "error" -> if (!deferred.isCompleted) deferred.complete(ConnectionStatus.PAIRING_REQUIRED)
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
        val ip = device.ipAddress ?: return@withContext PairingState.Failed("Missing LG TV IP address")
        val port = device.port ?: 3000
        val url = "ws://$ip:$port"
        val deferred = CompletableDeferred<PairingState>()

        okHttpClient.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(buildRegisterMessage(null))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
                when (root["type"]?.jsonPrimitive?.content) {
                    "registered" -> {
                        val clientKey = root["payload"]?.jsonObject?.get("client-key")?.jsonPrimitive?.content
                        activeSockets[device.id] = webSocket
                        deferred.complete(PairingState.Paired(clientKey))
                    }
                    "error" -> deferred.complete(PairingState.Rejected("LG webOS rejected pairing"))
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (!deferred.isCompleted) {
                    deferred.complete(PairingState.Failed(t.message ?: "Unable to connect to LG TV"))
                }
            }
        })

        withTimeoutOrNull(15_000L) { deferred.await() }
            ?: PairingState.AwaitingDeviceConfirmation("Accept the pairing prompt on your LG webOS TV.")
    }

    override suspend fun submitPairingPin(device: Device, pin: String): PairingState =
        PairingState.NotRequired

    override suspend fun sendCommand(device: Device, command: RemoteCommand): CommandResult {
        val uri = mapCommandUri(command.type)
            ?: return CommandResult.UnsupportedCommand(command.type, ProtocolType.LG_WEBOS_SSAP)

        val socket = activeSockets[device.id] ?: run {
            val status = connect(device)
            if (status != ConnectionStatus.CONNECTED) {
                return CommandResult.Failure("LG TV not connected (status: $status)")
            }
            activeSockets[device.id]
        } ?: return CommandResult.Failure("LG WebSocket unavailable")

        val msgId = "req_${requestCounter.getAndIncrement()}"
        val textPayload = command.payload
        val payload = if (command.type == RemoteCommandType.TEXT_INPUT && textPayload != null) {
            """{"id":"$msgId","type":"request","uri":"$uri","payload":{"text":"${textPayload.replace("\"", "\\\"")}"}}"""
        } else {
            """{"id":"$msgId","type":"request","uri":"$uri"}"""
        }

        return if (socket.send(payload)) {
            CommandResult.Success("Sent SSAP $uri")
        } else {
            activeSockets.remove(device.id)
            CommandResult.Failure("Failed to send SSAP command")
        }
    }

    override fun supportedCommandsFor(protocol: ProtocolType): Set<RemoteCommandType> = setOf(
        RemoteCommandType.POWER,
        RemoteCommandType.VOLUME_UP, RemoteCommandType.VOLUME_DOWN, RemoteCommandType.MUTE,
        RemoteCommandType.CHANNEL_UP, RemoteCommandType.CHANNEL_DOWN,
        RemoteCommandType.PLAY, RemoteCommandType.PAUSE, RemoteCommandType.STOP,
        RemoteCommandType.REWIND, RemoteCommandType.FAST_FORWARD,
        RemoteCommandType.HOME, RemoteCommandType.BACK, RemoteCommandType.OK,
        RemoteCommandType.TEXT_INPUT
    )

    private fun buildRegisterMessage(clientKey: String?): String {
        val keyPart = clientKey?.let { "\"client-key\":\"$it\"," }.orEmpty()
        return """
            {
              "id": "register_0",
              "type": "register",
              "payload": {
                $keyPart
                "pairingType": "PROMPT",
                "manifest": {
                  "manifestVersion": 1,
                  "permissions": [
                    "LAUNCH", "CONTROL_AUDIO", "CONTROL_POWER",
                    "CONTROL_MEDIA_PLAYBACK", "CONTROL_INPUT_TEXT", "CONTROL_DISPLAY"
                  ]
                }
              }
            }
        """.trimIndent()
    }

    private fun mapCommandUri(type: RemoteCommandType): String? = when (type) {
        RemoteCommandType.POWER -> "ssap://system/turnOff"
        RemoteCommandType.VOLUME_UP -> "ssap://audio/volumeUp"
        RemoteCommandType.VOLUME_DOWN -> "ssap://audio/volumeDown"
        RemoteCommandType.MUTE -> "ssap://audio/setMute"
        RemoteCommandType.CHANNEL_UP -> "ssap://tv/channelUp"
        RemoteCommandType.CHANNEL_DOWN -> "ssap://tv/channelDown"
        RemoteCommandType.PLAY -> "ssap://media.controls/play"
        RemoteCommandType.PAUSE -> "ssap://media.controls/pause"
        RemoteCommandType.STOP -> "ssap://media.controls/stop"
        RemoteCommandType.REWIND -> "ssap://media.controls/rewind"
        RemoteCommandType.FAST_FORWARD -> "ssap://media.controls/fastForward"
        RemoteCommandType.HOME -> "ssap://system.launcher/launch"
        RemoteCommandType.OK -> "ssap://com.webos.service.ime/sendEnterKey"
        RemoteCommandType.TEXT_INPUT -> "ssap://com.webos.service.ime/insertText"
        else -> null
    }
}
