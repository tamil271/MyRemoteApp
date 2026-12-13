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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SonyBraviaAdapter @Inject constructor(
    private val okHttpClient: OkHttpClient
) : CommunicationAdapter {

    override val supportedProtocols: Set<ProtocolType> = setOf(ProtocolType.SONY_BRAVIA_IRCC)
    override val connectionMethod: ConnectionMethod = ConnectionMethod.WIFI

    override suspend fun connect(device: Device): ConnectionStatus = withContext(Dispatchers.IO) {
        val ip = device.ipAddress ?: return@withContext ConnectionStatus.ERROR
        val psk = device.pairingMetadata
        if (psk.isNullOrBlank()) return@withContext ConnectionStatus.PAIRING_REQUIRED

        val body = """{"method":"getPowerStatus","id":1,"params":[],"version":"1.0"}"""
            .toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url("http://$ip/sony/system")
            .header("X-Auth-PSK", psk)
            .post(body)
            .build()

        runCatching {
            okHttpClient.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> ConnectionStatus.CONNECTED
                    response.code == 403 -> ConnectionStatus.PAIRING_REQUIRED
                    else -> ConnectionStatus.ERROR
                }
            }
        }.getOrElse { ConnectionStatus.ERROR }
    }

    override suspend fun disconnect(device: Device) = Unit

    override suspend fun startPairing(device: Device): PairingState =
        PairingState.AwaitingPin("Enter the Pre-Shared Key (PSK) configured on your Sony Bravia TV (Settings > Network > Home Network > IP Control).")

    override suspend fun submitPairingPin(device: Device, pin: String): PairingState {
        if (pin.isBlank()) return PairingState.Rejected("Pre-Shared Key cannot be empty")
        val testDevice = device.copy(pairingMetadata = pin.trim())
        return when (connect(testDevice)) {
            ConnectionStatus.CONNECTED -> PairingState.Paired(pin.trim())
            ConnectionStatus.PAIRING_REQUIRED -> PairingState.Rejected("Sony Bravia rejected the Pre-Shared Key (HTTP 403)")
            else -> PairingState.Failed("Could not reach Sony Bravia TV at ${device.ipAddress}")
        }
    }

    override suspend fun sendCommand(device: Device, command: RemoteCommand): CommandResult = withContext(Dispatchers.IO) {
        val ip = device.ipAddress ?: return@withContext CommandResult.Failure("Missing IP address")
        val psk = device.pairingMetadata
            ?: return@withContext CommandResult.PairingRequired("Pre-Shared Key required for Sony Bravia")

        val irccCode = mapIrccCode(command.type)
            ?: return@withContext CommandResult.UnsupportedCommand(command.type, ProtocolType.SONY_BRAVIA_IRCC)

        val soapBody = """
            <?xml version="1.0"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>
                <u:X_SendIRCC xmlns:u="urn:schemas-sony-com:service:IRCC:1">
                  <IRCCCode>$irccCode</IRCCCode>
                </u:X_SendIRCC>
              </s:Body>
            </s:Envelope>
        """.trimIndent().toRequestBody("text/xml; charset=utf-8".toMediaType())

        val request = Request.Builder()
            .url("http://$ip/sony/IRCC")
            .header("X-Auth-PSK", psk)
            .header("SOAPACTION", "\"urn:schemas-sony-com:service:IRCC:1#X_SendIRCC\"")
            .post(soapBody)
            .build()

        runCatching {
            okHttpClient.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> CommandResult.Success("Sony IRCC sent")
                    response.code == 403 -> CommandResult.PairingRequired("Invalid Sony Bravia PSK")
                    else -> CommandResult.Failure("Sony TV returned HTTP ${response.code}")
                }
            }
        }.getOrElse { err ->
            CommandResult.Failure(err.message ?: "Failed to reach Sony Bravia TV")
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
        RemoteCommandType.NUMBER_9, RemoteCommandType.INPUT_SOURCE
    )

    private fun mapIrccCode(type: RemoteCommandType): String? = when (type) {
        RemoteCommandType.POWER -> "AAAAAQAAAAEAAAAVAw=="
        RemoteCommandType.UP -> "AAAAAQAAAAEAAAB0Aw=="
        RemoteCommandType.DOWN -> "AAAAAQAAAAEAAAB1Aw=="
        RemoteCommandType.LEFT -> "AAAAAQAAAAEAAAA0Aw=="
        RemoteCommandType.RIGHT -> "AAAAAQAAAAEAAAAzAw=="
        RemoteCommandType.OK -> "AAAAAQAAAAEAAABlAw=="
        RemoteCommandType.BACK -> "AAAAAgAAAJcAAAAjAw=="
        RemoteCommandType.HOME -> "AAAAAQAAAAEAAABgAw=="
        RemoteCommandType.MENU -> "AAAAAQAAAAEAAAA1Aw=="
        RemoteCommandType.VOLUME_UP -> "AAAAAQAAAAEAAAASAw=="
        RemoteCommandType.VOLUME_DOWN -> "AAAAAQAAAAEAAAATAw=="
        RemoteCommandType.MUTE -> "AAAAAQAAAAEAAAAUAw=="
        RemoteCommandType.CHANNEL_UP -> "AAAAAQAAAAEAAAAQAw=="
        RemoteCommandType.CHANNEL_DOWN -> "AAAAAQAAAAEAAAARAw=="
        RemoteCommandType.PLAY -> "AAAAAgAAAJcAAAAaAw=="
        RemoteCommandType.PAUSE -> "AAAAAgAAAJcAAAAZAw=="
        RemoteCommandType.STOP -> "AAAAAgAAAJcAAAAYAw=="
        RemoteCommandType.REWIND -> "AAAAAgAAAJcAAAAbAw=="
        RemoteCommandType.FAST_FORWARD -> "AAAAAgAAAJcAAAAcAw=="
        RemoteCommandType.NUMBER_0 -> "AAAAAQAAAAEAAAAJAw=="
        RemoteCommandType.NUMBER_1 -> "AAAAAQAAAAEAAAAAAw=="
        RemoteCommandType.NUMBER_2 -> "AAAAAQAAAAEAAAABAw=="
        RemoteCommandType.NUMBER_3 -> "AAAAAQAAAAEAAAACAw=="
        RemoteCommandType.NUMBER_4 -> "AAAAAQAAAAEAAAADAw=="
        RemoteCommandType.NUMBER_5 -> "AAAAAQAAAAEAAAAEAw=="
        RemoteCommandType.NUMBER_6 -> "AAAAAQAAAAEAAAAFAw=="
        RemoteCommandType.NUMBER_7 -> "AAAAAQAAAAEAAAAGAw=="
        RemoteCommandType.NUMBER_8 -> "AAAAAQAAAAEAAAAHAw=="
        RemoteCommandType.NUMBER_9 -> "AAAAAQAAAAEAAAAIAw=="
        RemoteCommandType.INPUT_SOURCE -> "AAAAAQAAAAEAAAAlAw=="
        else -> null
    }
}
