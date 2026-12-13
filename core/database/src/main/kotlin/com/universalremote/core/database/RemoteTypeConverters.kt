package com.universalremote.core.database

import androidx.room.TypeConverter
import com.universalremote.core.model.ConnectionMethod
import com.universalremote.core.model.ConnectionStatus
import com.universalremote.core.model.DeviceCategory
import com.universalremote.core.model.IRVerificationStatus
import com.universalremote.core.model.ProtocolType
import com.universalremote.core.model.RemoteCommandType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class RemoteTypeConverters {
    private val json = Json { ignoreUnknownKeys = true }

    @TypeConverter
    fun fromDeviceCategory(value: DeviceCategory): String = value.name

    @TypeConverter
    fun toDeviceCategory(value: String): DeviceCategory = DeviceCategory.valueOf(value)

    @TypeConverter
    fun fromConnectionMethod(value: ConnectionMethod): String = value.name

    @TypeConverter
    fun toConnectionMethod(value: String): ConnectionMethod = ConnectionMethod.valueOf(value)

    @TypeConverter
    fun fromProtocolType(value: ProtocolType): String = value.name

    @TypeConverter
    fun toProtocolType(value: String): ProtocolType = ProtocolType.valueOf(value)

    @TypeConverter
    fun fromConnectionStatus(value: ConnectionStatus): String = value.name

    @TypeConverter
    fun toConnectionStatus(value: String): ConnectionStatus = ConnectionStatus.valueOf(value)

    @TypeConverter
    fun fromRemoteCommandType(value: RemoteCommandType): String = value.name

    @TypeConverter
    fun toRemoteCommandType(value: String): RemoteCommandType = RemoteCommandType.valueOf(value)

    @TypeConverter
    fun fromCommandSet(commands: Set<RemoteCommandType>): String =
        json.encodeToString(commands.map { it.name })

    @TypeConverter
    fun toCommandSet(encoded: String): Set<RemoteCommandType> {
        if (encoded.isBlank()) return emptySet()
        return json.decodeFromString<List<String>>(encoded)
            .mapNotNull { runCatching { RemoteCommandType.valueOf(it) }.getOrNull() }
            .toSet()
    }

    @TypeConverter
    fun fromIntList(values: List<Int>): String = json.encodeToString(values)

    @TypeConverter
    fun toIntList(encoded: String): List<Int> {
        if (encoded.isBlank()) return emptyList()
        return json.decodeFromString(encoded)
    }

    @TypeConverter
    fun fromIRVerificationStatus(value: IRVerificationStatus): String = value.name

    @TypeConverter
    fun toIRVerificationStatus(value: String): IRVerificationStatus =
        runCatching { IRVerificationStatus.valueOf(value) }.getOrDefault(IRVerificationStatus.IMPORTED)
}
