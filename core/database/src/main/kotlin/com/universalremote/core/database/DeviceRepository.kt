package com.universalremote.core.database

import com.universalremote.core.database.dao.CatalogDao
import com.universalremote.core.database.dao.DeviceDao
import com.universalremote.core.database.dao.DiagnosticsDao
import com.universalremote.core.database.dao.FavoriteDeviceDao
import com.universalremote.core.database.dao.IrProfileDao
import com.universalremote.core.database.dao.RoomDao
import com.universalremote.core.database.entity.DeviceBrandEntity
import com.universalremote.core.database.entity.DeviceConnectionLogEntity
import com.universalremote.core.database.entity.DeviceEntity
import com.universalremote.core.database.entity.DeviceModelEntity
import com.universalremote.core.database.entity.FavoriteDeviceEntity
import com.universalremote.core.database.entity.IRCodeEntity
import com.universalremote.core.database.entity.PairingSessionEntity
import com.universalremote.core.database.entity.RemoteProfileEntity
import com.universalremote.core.database.entity.RoomEntity
import com.universalremote.core.model.ConnectionStatus
import com.universalremote.core.model.Device
import com.universalremote.core.security.CredentialCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DeviceRepository @Inject constructor(
    private val deviceDao: DeviceDao,
    private val favoriteDao: FavoriteDeviceDao,
    private val roomDao: RoomDao,
    private val catalogDao: CatalogDao,
    private val irProfileDao: IrProfileDao,
    private val diagnosticsDao: DiagnosticsDao,
    private val credentialCipher: CredentialCipher
) {
    fun observeAllDevices(): Flow<List<Device>> =
        combine(
            deviceDao.observeAllDevices(),
            favoriteDao.observeFavoriteIds()
        ) { devices, favIds ->
            val favSet = favIds.toSet()
            devices.map { it.toDomain(isFavorite = it.id in favSet) }
        }

    fun observeFavoriteDevices(): Flow<List<Device>> =
        favoriteDao.observeFavoriteDevices().map { list ->
            list.map { it.toDomain(isFavorite = true) }
        }

    fun observeRecentDevices(limit: Int = 5): Flow<List<Device>> =
        combine(
            deviceDao.observeRecentDevices(limit),
            favoriteDao.observeFavoriteIds()
        ) { devices, favIds ->
            val favSet = favIds.toSet()
            devices.map { it.toDomain(isFavorite = it.id in favSet) }
        }

    fun observeDevice(deviceId: String): Flow<Device?> =
        combine(
            deviceDao.observeDeviceById(deviceId),
            favoriteDao.observeFavoriteIds()
        ) { entity, favIds ->
            entity?.toDomain(isFavorite = entity.id in favIds)
        }

    suspend fun getDevice(deviceId: String): Device? {
        val entity = deviceDao.getDeviceById(deviceId) ?: return null
        return entity.toDomain(isFavorite = false)
    }

    suspend fun saveDevice(device: Device) {
        val encryptedMeta = device.pairingMetadata?.let { plaintext ->
            runCatching { credentialCipher.encrypt(plaintext) }.getOrNull()
        }
        val entity = DeviceEntity(
            id = device.id,
            name = device.name,
            manufacturer = device.manufacturer,
            model = device.model,
            category = device.category,
            connectionMethod = device.connectionMethod,
            protocol = device.protocol,
            ipAddress = device.ipAddress,
            port = device.port,
            macAddress = device.macAddress,
            bluetoothAddress = device.bluetoothAddress,
            irProfileId = device.irProfileId,
            roomId = device.roomId,
            supportedCommands = device.supportedCommands,
            encryptedPairingMetadata = encryptedMeta,
            connectionStatus = device.connectionStatus,
            lastConnectedAt = device.lastConnectedAt,
            lastUsedAt = System.currentTimeMillis()
        )
        deviceDao.upsertDevice(entity)
        if (device.isFavorite) {
            favoriteDao.addFavorite(FavoriteDeviceEntity(deviceId = device.id))
        }
    }

    suspend fun toggleFavorite(deviceId: String, favorite: Boolean) {
        if (favorite) {
            favoriteDao.addFavorite(FavoriteDeviceEntity(deviceId = deviceId))
        } else {
            favoriteDao.removeFavorite(deviceId)
        }
    }

    suspend fun renameDevice(deviceId: String, newName: String) {
        deviceDao.renameDevice(deviceId, newName.trim())
    }

    suspend fun deleteDevice(deviceId: String) {
        deviceDao.deleteDeviceById(deviceId)
    }

    suspend fun updateConnectionStatus(deviceId: String, status: ConnectionStatus) {
        deviceDao.updateConnectionStatus(deviceId, status)
    }

    suspend fun markDeviceUsed(deviceId: String) {
        deviceDao.updateLastUsed(deviceId, System.currentTimeMillis())
    }

    suspend fun updateNetworkEndpoint(deviceId: String, ipAddress: String, port: Int?) {
        deviceDao.updateNetworkEndpoint(deviceId, ipAddress, port)
    }

    fun observeRooms(): Flow<List<RoomEntity>> = roomDao.observeRooms()

    suspend fun addRoom(name: String) {
        val id = name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
        if (id.isNotBlank()) {
            roomDao.upsertRoom(RoomEntity(id = id, name = name.trim()))
        }
    }

    fun observeBrands(): Flow<List<DeviceBrandEntity>> = catalogDao.observeBrands()
    fun observeModelsForBrand(brandId: String): Flow<List<DeviceModelEntity>> = catalogDao.observeModelsForBrand(brandId)
    fun observeIrProfilesForBrand(brandId: String): Flow<List<RemoteProfileEntity>> = irProfileDao.observeProfilesForBrand(brandId)
    fun observeAllIrProfiles(): Flow<List<RemoteProfileEntity>> = irProfileDao.observeAllProfiles()

    suspend fun getIrCodes(profileId: String): List<IRCodeEntity> = irProfileDao.getCodesForProfile(profileId)
    suspend fun saveIrCodes(codes: List<IRCodeEntity>) = irProfileDao.upsertIrCodes(codes)

    suspend fun logEvent(deviceId: String, eventType: String, status: String, details: String) {
        diagnosticsDao.insertLog(
            DeviceConnectionLogEntity(
                deviceId = deviceId,
                eventType = eventType,
                status = status,
                details = details
            )
        )
    }

    fun observeRecentLogs(limit: Int = 100): Flow<List<DeviceConnectionLogEntity>> =
        diagnosticsDao.observeRecentLogs(limit)

    suspend fun clearLogs() = diagnosticsDao.clearLogs()

    suspend fun recordPairingSession(session: PairingSessionEntity) {
        val secured = if (session.encryptedSecret != null) {
            session.copy(encryptedSecret = runCatching { credentialCipher.encrypt(session.encryptedSecret) }.getOrNull())
        } else {
            session
        }
        diagnosticsDao.upsertPairingSession(secured)
    }

    private fun DeviceEntity.toDomain(isFavorite: Boolean): Device {
        val decryptedMeta = encryptedPairingMetadata?.let { cipher ->
            runCatching { credentialCipher.decrypt(cipher) }.getOrNull()
        }
        return Device(
            id = id,
            name = name,
            manufacturer = manufacturer,
            model = model,
            category = category,
            connectionMethod = connectionMethod,
            protocol = protocol,
            ipAddress = ipAddress,
            port = port,
            macAddress = macAddress,
            bluetoothAddress = bluetoothAddress,
            irProfileId = irProfileId,
            roomId = roomId,
            isFavorite = isFavorite,
            supportedCommands = supportedCommands,
            connectionStatus = connectionStatus,
            lastConnectedAt = lastConnectedAt,
            pairingMetadata = decryptedMeta
        )
    }
}
