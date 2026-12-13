package com.universalremote.core.command

import com.universalremote.core.database.dao.IrProfileDao
import com.universalremote.core.model.ConnectionMethod
import com.universalremote.core.model.ConnectionStatus
import com.universalremote.core.model.Device
import com.universalremote.core.model.DeviceCategory
import com.universalremote.core.model.ProtocolType
import com.universalremote.core.model.RemoteCommandType
import javax.inject.Inject
import javax.inject.Singleton

data class DeviceCapabilities(
    val supportedCommands: Set<RemoteCommandType>,
    val supportsTextInput: Boolean,
    val supportsVoiceSearch: Boolean,
    val supportsNumberPad: Boolean,
    val supportsMediaControls: Boolean,
    val supportsChannelControls: Boolean,
    val supportsVolumeUp: Boolean,
    val supportsVolumeDown: Boolean,
    val supportsMute: Boolean,
    val supportsVolumeControls: Boolean,
    val supportsDpad: Boolean,
    val requiresPairing: Boolean,
    val connectionLabel: String,
    val compatibilitySummary: String
)

@Singleton
class DeviceCapabilityRegistry @Inject constructor(
    private val adapters: Set<@JvmSuppressWildcards CommunicationAdapter>,
    private val irProfileDao: IrProfileDao
) {
    suspend fun resolveCapabilities(device: Device): DeviceCapabilities {
        val adapter = adapters.firstOrNull { device.protocol in it.supportedProtocols }
        val baseCommands = adapter?.supportedCommandsFor(device.protocol) ?: emptySet()

        val effectiveCommands = if (device.protocol.name.startsWith("IR_") && device.irProfileId != null) {
            val storedCodes = irProfileDao.getCodesForProfile(device.irProfileId!!)
            if (storedCodes.isNotEmpty()) {
                val storedSet = storedCodes.map { it.commandType }.toSet()
                baseCommands.intersect(storedSet)
            } else {
                emptySet()
            }
        } else if (device.supportedCommands.isNotEmpty()) {
            baseCommands.intersect(device.supportedCommands)
        } else {
            baseCommands
        }

        val supportsText = RemoteCommandType.TEXT_INPUT in effectiveCommands
        val supportsVoice = RemoteCommandType.VOICE_SEARCH in effectiveCommands
        val supportsNumbers = (0..9).any { RemoteCommandType.fromDigit(it) in effectiveCommands }
        val supportsMedia = listOf(
            RemoteCommandType.PLAY, RemoteCommandType.PAUSE, RemoteCommandType.STOP,
            RemoteCommandType.REWIND, RemoteCommandType.FAST_FORWARD
        ).any { it in effectiveCommands }
        val supportsChannels = RemoteCommandType.CHANNEL_UP in effectiveCommands || RemoteCommandType.CHANNEL_DOWN in effectiveCommands
        val supportsVolUp = RemoteCommandType.VOLUME_UP in effectiveCommands
        val supportsVolDown = RemoteCommandType.VOLUME_DOWN in effectiveCommands
        val supportsMute = RemoteCommandType.MUTE in effectiveCommands
        val supportsVolume = supportsVolUp || supportsVolDown || supportsMute
        val supportsDpad = RemoteCommandType.UP in effectiveCommands || RemoteCommandType.OK in effectiveCommands

        val requiresPairing = device.connectionMethod == ConnectionMethod.WIFI && device.pairingMetadata.isNullOrBlank()
        val connectionLabel = friendlyConnectionLabel(device)
        val summary = when {
            effectiveCommands.isEmpty() && device.protocol.name.startsWith("IR_") ->
                "No IR codes loaded for this profile. Select a verified IR profile in Device Settings."
            device.category == DeviceCategory.FIRE_TV ->
                "Wi-Fi Fire TV control. TV volume/mute may require IR on some Fire Sticks."
            device.connectionMethod == ConnectionMethod.IR_BUILTIN ->
                "Point your phone's top IR blaster at the device."
            else ->
                "${effectiveCommands.size} verified control(s) ready via $connectionLabel."
        }

        return DeviceCapabilities(
            supportedCommands = effectiveCommands,
            supportsTextInput = supportsText,
            supportsVoiceSearch = supportsVoice,
            supportsNumberPad = supportsNumbers,
            supportsMediaControls = supportsMedia,
            supportsChannelControls = supportsChannels,
            supportsVolumeUp = supportsVolUp,
            supportsVolumeDown = supportsVolDown,
            supportsMute = supportsMute,
            supportsVolumeControls = supportsVolume,
            supportsDpad = supportsDpad,
            requiresPairing = requiresPairing,
            connectionLabel = connectionLabel,
            compatibilitySummary = summary
        )
    }

    companion object {
        fun friendlyConnectionLabel(device: Device): String = when (device.connectionMethod) {
            ConnectionMethod.WIFI -> "Wi-Fi"
            ConnectionMethod.IR_BUILTIN -> "Infrared (IR)"
            ConnectionMethod.IR_EXTERNAL_USB -> "USB-C IR"
            ConnectionMethod.BLUETOOTH -> "Bluetooth"
        }

        fun friendlyProtocolLabel(protocol: ProtocolType): String = when (protocol) {
            ProtocolType.FIRE_TV_REMOTE -> "Fire TV (Wi-Fi)"
            ProtocolType.ANDROID_TV_REMOTE -> "Android / Google TV"
            ProtocolType.SAMSUNG_WS -> "Samsung Smart TV"
            ProtocolType.LG_WEBOS_SSAP -> "LG webOS TV"
            ProtocolType.SONY_BRAVIA_IRCC -> "Sony Bravia TV"
            ProtocolType.XIAOMI_TV_WIFI -> "Xiaomi TV (Wi-Fi)"
            ProtocolType.TCL_TV_WIFI -> "TCL TV (Wi-Fi)"
            ProtocolType.GENERIC_NETWORK_STB -> "Network Set-Top Box"
            ProtocolType.IR_NEC -> "IR (NEC 38kHz)"
            ProtocolType.IR_SAMSUNG32 -> "IR (Samsung)"
            ProtocolType.IR_SONY_SIRC -> "IR (Sony)"
            ProtocolType.IR_PANASONIC -> "IR (Panasonic)"
            ProtocolType.IR_RC5 -> "IR (RC5)"
            ProtocolType.IR_RC6 -> "IR (RC6)"
            ProtocolType.IR_RAW_TIMING -> "IR (Custom)"
            ProtocolType.BT_HID_DEVICE -> "Bluetooth Remote"
            ProtocolType.BT_BLE_GATT_REMOTE -> "Bluetooth LE"
            ProtocolType.BT_CLASSIC_SPP -> "Bluetooth Serial"
        }

        fun friendlyStatusLabel(status: ConnectionStatus): String = when (status) {
            ConnectionStatus.CONNECTED -> "Ready"
            ConnectionStatus.CONNECTING -> "Connecting"
            ConnectionStatus.RECONNECTING -> "Reconnecting"
            ConnectionStatus.PAIRING_REQUIRED -> "Needs Pairing"
            ConnectionStatus.DISCONNECTED -> "Tap to Connect"
            ConnectionStatus.ERROR -> "Offline / Error"
            ConnectionStatus.UNSUPPORTED -> "Unsupported"
        }
    }
}
