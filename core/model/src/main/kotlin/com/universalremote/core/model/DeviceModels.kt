package com.universalremote.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class DeviceCategory {
    SMART_TV,
    ANDROID_TV,
    GOOGLE_TV,
    FIRE_TV,
    TRADITIONAL_TV,
    DTH_SET_TOP_BOX,
    BLUETOOTH_DEVICE,
    STREAMING_DEVICE,
    AIR_CONDITIONER,
    FAN,
    PROJECTOR,
    SOUNDBAR,
    HOME_THEATRE,
    AUDIO_RECEIVER,
    DVD_BLURAY_PLAYER,
    MEDIA_PLAYER
}

@Serializable
enum class ConnectionMethod {
    WIFI,
    IR_BUILTIN,
    IR_EXTERNAL_USB,
    BLUETOOTH
}

@Serializable
enum class ProtocolType {
    // Wi-Fi / Local Network Protocols
    SAMSUNG_WS,
    LG_WEBOS_SSAP,
    SONY_BRAVIA_IRCC,
    ANDROID_TV_REMOTE,
    FIRE_TV_REMOTE,
    XIAOMI_TV_WIFI,
    TCL_TV_WIFI,
    GENERIC_NETWORK_STB,

    // Infrared Protocols
    IR_NEC,
    IR_SONY_SIRC,
    IR_RC5,
    IR_RC6,
    IR_SAMSUNG32,
    IR_PANASONIC,
    IR_RAW_TIMING,

    // Bluetooth Protocols
    BT_HID_DEVICE,
    BT_BLE_GATT_REMOTE,
    BT_CLASSIC_SPP
}

@Serializable
enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    PAIRING_REQUIRED,
    CONNECTED,
    RECONNECTING,
    ERROR,
    UNSUPPORTED
}

@Serializable
enum class CompatibilityStatus {
    SUPPORTED,
    REQUIRES_PAIRING,
    UNVERIFIED_COMPATIBILITY,
    UNSUPPORTED
}

@Serializable
data class Device(
    val id: String,
    val name: String,
    val manufacturer: String,
    val model: String,
    val category: DeviceCategory,
    val connectionMethod: ConnectionMethod,
    val protocol: ProtocolType,
    val ipAddress: String? = null,
    val port: Int? = null,
    val macAddress: String? = null,
    val bluetoothAddress: String? = null,
    val irProfileId: String? = null,
    val roomId: String? = null,
    val isFavorite: Boolean = false,
    val supportedCommands: Set<RemoteCommandType> = emptySet(),
    val connectionStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val lastConnectedAt: Long? = null,
    val pairingMetadata: String? = null
)

/**
 * Represents a discovered device prior to pairing/saving.
 * Explicitly separates network/BT discovery from control compatibility.
 */
@Serializable
data class DiscoveryResult(
    val discoveryId: String,
    val displayName: String,
    val manufacturer: String,
    val model: String,
    val category: DeviceCategory,
    val connectionMethod: ConnectionMethod,
    val serviceType: String,
    val ipAddress: String? = null,
    val port: Int? = null,
    val macAddress: String? = null,
    val bluetoothAddress: String? = null,
    val detectedProtocol: ProtocolType? = null,
    val compatibilityStatus: CompatibilityStatus,
    val compatibilityReason: String
)

sealed interface CommandResult {
    data class Success(val message: String? = null) : CommandResult
    data class Failure(
        val reason: String,
        val errorCode: String? = null,
        val recoverable: Boolean = true
    ) : CommandResult
    data class Timeout(val timeoutMs: Long) : CommandResult
    data class UnsupportedCommand(val command: RemoteCommandType, val protocol: ProtocolType) : CommandResult
    data class PairingRequired(val reason: String) : CommandResult
    data class PermissionDenied(val permission: String) : CommandResult
}

sealed interface PairingState {
    data object NotRequired : PairingState
    data class AwaitingPin(val prompt: String) : PairingState
    data class AwaitingDeviceConfirmation(val prompt: String) : PairingState
    data class Paired(val encryptedTokenOrMetadata: String? = null) : PairingState
    data class Rejected(val reason: String) : PairingState
    data class Failed(val reason: String) : PairingState
}

sealed interface IrHardwareStatus {
    data class Available(val carrierFrequencyRangesHz: List<Pair<Int, Int>>) : IrHardwareStatus
    data object NoBuiltInEmitter : IrHardwareStatus
    data class ExternalUsbConnected(val deviceName: String) : IrHardwareStatus
}

@Serializable
enum class IRVerificationStatus {
    IMPORTED,
    VALIDATED,
    REQUIRES_TESTING,
    HARDWARE_VERIFIED,
    PARTIALLY_VERIFIED,
    FAILED,
    INCOMPATIBLE
}
