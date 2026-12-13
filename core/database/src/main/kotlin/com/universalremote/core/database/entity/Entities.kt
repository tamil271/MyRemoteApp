package com.universalremote.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.universalremote.core.model.ConnectionMethod
import com.universalremote.core.model.ConnectionStatus
import com.universalremote.core.model.DeviceCategory
import com.universalremote.core.model.ProtocolType
import com.universalremote.core.model.RemoteCommandType

@Entity(tableName = "rooms")
data class RoomEntity(
    @PrimaryKey val id: String,
    val name: String,
    val iconName: String = "living_room",
    val sortOrder: Int = 0
)

@Entity(tableName = "device_brands")
data class DeviceBrandEntity(
    @PrimaryKey val id: String,
    val name: String,
    val supportsWifi: Boolean,
    val supportsIr: Boolean,
    val supportsBluetooth: Boolean
)

@Entity(
    tableName = "device_models",
    foreignKeys = [
        ForeignKey(
            entity = DeviceBrandEntity::class,
            parentColumns = ["id"],
            childColumns = ["brandId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("brandId")]
)
data class DeviceModelEntity(
    @PrimaryKey val id: String,
    val brandId: String,
    val modelName: String,
    val category: DeviceCategory,
    val defaultProtocol: ProtocolType
)

@Entity(tableName = "device_protocols")
data class DeviceProtocolEntity(
    @PrimaryKey val protocolType: ProtocolType,
    val displayName: String,
    val connectionMethod: ConnectionMethod,
    val requiresPairing: Boolean,
    val supportsDiscovery: Boolean,
    val description: String
)

@Entity(
    tableName = "remote_profiles",
    indices = [Index("brandId"), Index("protocol")]
)
data class RemoteProfileEntity(
    @PrimaryKey val id: String,
    val brandId: String,
    val modelPattern: String,
    val name: String,
    val category: DeviceCategory,
    val protocol: ProtocolType,
    val isHardwareVerified: Boolean,
    val verificationNotes: String
)

@Entity(
    tableName = "ir_codes",
    foreignKeys = [
        ForeignKey(
            entity = RemoteProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("profileId"), Index("commandType")]
)
data class IRCodeEntity(
    @PrimaryKey val id: String,
    val profileId: String,
    val commandType: RemoteCommandType,
    val irProtocol: String,
    val frequencyHz: Int,
    val patternMicros: List<Int>,
    val isHardwareVerified: Boolean
)

@Entity(
    tableName = "devices",
    indices = [Index("roomId"), Index("irProfileId")]
)
data class DeviceEntity(
    @PrimaryKey val id: String,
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
    val supportedCommands: Set<RemoteCommandType> = emptySet(),
    val encryptedPairingMetadata: String? = null,
    val connectionStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val lastConnectedAt: Long? = null,
    val lastUsedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "favorite_devices",
    foreignKeys = [
        ForeignKey(
            entity = DeviceEntity::class,
            parentColumns = ["id"],
            childColumns = ["deviceId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class FavoriteDeviceEntity(
    @PrimaryKey val deviceId: String,
    val sortOrder: Int = 0,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "pairing_sessions",
    indices = [Index("deviceId")]
)
data class PairingSessionEntity(
    @PrimaryKey val id: String,
    val deviceId: String,
    val protocol: ProtocolType,
    val status: String,
    val encryptedSecret: String? = null,
    val startedAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val errorMessage: String? = null
)

@Entity(
    tableName = "device_connection_logs",
    indices = [Index("deviceId"), Index("timestamp")]
)
data class DeviceConnectionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deviceId: String,
    val eventType: String,
    val status: String,
    val details: String,
    val timestamp: Long = System.currentTimeMillis()
)
