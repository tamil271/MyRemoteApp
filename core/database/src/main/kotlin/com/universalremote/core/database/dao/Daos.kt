package com.universalremote.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.universalremote.core.database.entity.DeviceBrandEntity
import com.universalremote.core.database.entity.DeviceConnectionLogEntity
import com.universalremote.core.database.entity.DeviceEntity
import com.universalremote.core.database.entity.DeviceModelEntity
import com.universalremote.core.database.entity.DeviceProtocolEntity
import com.universalremote.core.database.entity.FavoriteDeviceEntity
import com.universalremote.core.database.entity.IRCodeEntity
import com.universalremote.core.database.entity.IRImportJobEntity
import com.universalremote.core.database.entity.IRSourceEntity
import com.universalremote.core.database.entity.IRTestResultEntity
import com.universalremote.core.database.entity.PairingSessionEntity
import com.universalremote.core.database.entity.RemoteProfileEntity
import com.universalremote.core.database.entity.RoomEntity
import com.universalremote.core.model.ConnectionStatus
import com.universalremote.core.model.IRVerificationStatus
import com.universalremote.core.model.RemoteCommandType
import kotlinx.coroutines.flow.Flow

@Dao
interface DeviceDao {
    @Query("SELECT * FROM devices ORDER BY lastUsedAt DESC, createdAt DESC")
    fun observeAllDevices(): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM devices WHERE roomId = :roomId ORDER BY lastUsedAt DESC, createdAt DESC")
    fun observeDevicesByRoom(roomId: String): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM devices WHERE lastUsedAt IS NOT NULL ORDER BY lastUsedAt DESC LIMIT :limit")
    fun observeRecentDevices(limit: Int = 5): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM devices WHERE id = :deviceId")
    suspend fun getDeviceById(deviceId: String): DeviceEntity?

    @Query("SELECT * FROM devices WHERE id = :deviceId")
    fun observeDeviceById(deviceId: String): Flow<DeviceEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDevice(device: DeviceEntity)

    @Update
    suspend fun updateDevice(device: DeviceEntity)

    @Query("UPDATE devices SET name = :newName WHERE id = :deviceId")
    suspend fun renameDevice(deviceId: String, newName: String)

    @Query("UPDATE devices SET connectionStatus = :status WHERE id = :deviceId")
    suspend fun updateConnectionStatus(deviceId: String, status: ConnectionStatus)

    @Query("UPDATE devices SET lastUsedAt = :timestamp WHERE id = :deviceId")
    suspend fun updateLastUsed(deviceId: String, timestamp: Long)

    @Query("UPDATE devices SET ipAddress = :ipAddress, port = :port WHERE id = :deviceId")
    suspend fun updateNetworkEndpoint(deviceId: String, ipAddress: String, port: Int?)

    @Query("DELETE FROM devices WHERE id = :deviceId")
    suspend fun deleteDeviceById(deviceId: String)
}

@Dao
interface FavoriteDeviceDao {
    @Query(
        """
        SELECT d.* FROM devices d
        INNER JOIN favorite_devices f ON d.id = f.deviceId
        ORDER BY f.sortOrder ASC, f.addedAt DESC
        """
    )
    fun observeFavoriteDevices(): Flow<List<DeviceEntity>>

    @Query("SELECT deviceId FROM favorite_devices")
    fun observeFavoriteIds(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(favorite: FavoriteDeviceEntity)

    @Query("DELETE FROM favorite_devices WHERE deviceId = :deviceId")
    suspend fun removeFavorite(deviceId: String)
}

@Dao
interface RoomDao {
    @Query("SELECT * FROM rooms ORDER BY sortOrder ASC, name ASC")
    fun observeRooms(): Flow<List<RoomEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoom(room: RoomEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(rooms: List<RoomEntity>)

    @Query("DELETE FROM rooms WHERE id = :roomId")
    suspend fun deleteRoom(roomId: String)
}

@Dao
interface CatalogDao {
    @Query("SELECT * FROM device_brands ORDER BY name ASC")
    fun observeBrands(): Flow<List<DeviceBrandEntity>>

    @Query("SELECT * FROM device_models WHERE brandId = :brandId ORDER BY modelName ASC")
    fun observeModelsForBrand(brandId: String): Flow<List<DeviceModelEntity>>

    @Query("SELECT * FROM device_protocols")
    fun observeProtocols(): Flow<List<DeviceProtocolEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBrands(brands: List<DeviceBrandEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertModels(models: List<DeviceModelEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProtocols(protocols: List<DeviceProtocolEntity>)
}

@Dao
interface IrProfileDao {
    @Query("SELECT * FROM remote_profiles WHERE brandId = :brandId ORDER BY name ASC")
    fun observeProfilesForBrand(brandId: String): Flow<List<RemoteProfileEntity>>

    @Query("SELECT * FROM remote_profiles ORDER BY name ASC")
    fun observeAllProfiles(): Flow<List<RemoteProfileEntity>>

    @Query("SELECT * FROM ir_codes WHERE profileId = :profileId")
    suspend fun getCodesForProfile(profileId: String): List<IRCodeEntity>

    @Query("SELECT * FROM ir_codes WHERE profileId = :profileId AND commandType = :commandType LIMIT 1")
    suspend fun getCode(profileId: String, commandType: RemoteCommandType): IRCodeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfiles(profiles: List<RemoteProfileEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertIrCodes(codes: List<IRCodeEntity>)

    @Query(
        """
        SELECT * FROM remote_profiles
        WHERE (:query = '' OR name LIKE '%' || :query || '%'
               OR modelPattern LIKE '%' || :query || '%'
               OR remoteModelNumber LIKE '%' || :query || '%'
               OR brandId LIKE '%' || :query || '%')
        ORDER BY isHardwareVerified DESC, name ASC
        """
    )
    fun searchProfiles(query: String): Flow<List<RemoteProfileEntity>>

    @Query("UPDATE remote_profiles SET isHardwareVerified = :verified, verificationStatus = :status, verificationNotes = :notes WHERE id = :profileId")
    suspend fun updateProfileVerification(profileId: String, verified: Boolean, status: IRVerificationStatus, notes: String)

    @Query("UPDATE ir_codes SET isHardwareVerified = :verified, verificationStatus = :status WHERE profileId = :profileId AND commandType = :commandType")
    suspend fun updateCodeVerification(profileId: String, commandType: RemoteCommandType, verified: Boolean, status: IRVerificationStatus)
}

@Dao
interface IrDatabaseManagementDao {
    @Query("SELECT * FROM ir_sources ORDER BY name ASC")
    fun observeSources(): Flow<List<IRSourceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSources(sources: List<IRSourceEntity>)

    @Query("SELECT * FROM ir_import_jobs ORDER BY importedAt DESC")
    fun observeImportJobs(): Flow<List<IRImportJobEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertImportJob(job: IRImportJobEntity)

    @Query("UPDATE ir_import_jobs SET status = :status WHERE id = :jobId")
    suspend fun updateImportJobStatus(jobId: String, status: String)

    @Query("DELETE FROM ir_codes WHERE importJobId = :jobId")
    suspend fun deleteCodesForJob(jobId: String)

    @Query("DELETE FROM remote_profiles WHERE importJobId = :jobId")
    suspend fun deleteProfilesForJob(jobId: String)

    @Query("SELECT * FROM ir_test_results WHERE profileId = :profileId ORDER BY testedAt DESC")
    fun observeTestResults(profileId: String): Flow<List<IRTestResultEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTestResult(result: IRTestResultEntity)

    @Query("SELECT * FROM ir_codes")
    suspend fun getAllIrCodes(): List<IRCodeEntity>
}

@Dao
interface DiagnosticsDao {
    @Query("SELECT * FROM pairing_sessions WHERE deviceId = :deviceId ORDER BY startedAt DESC")
    fun observePairingSessions(deviceId: String): Flow<List<PairingSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPairingSession(session: PairingSessionEntity)

    @Query("SELECT * FROM device_connection_logs ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecentLogs(limit: Int = 100): Flow<List<DeviceConnectionLogEntity>>

    @Query("SELECT * FROM device_connection_logs WHERE deviceId = :deviceId ORDER BY timestamp DESC LIMIT :limit")
    fun observeLogsForDevice(deviceId: String, limit: Int = 50): Flow<List<DeviceConnectionLogEntity>>

    @Insert
    suspend fun insertLog(log: DeviceConnectionLogEntity)

    @Query("DELETE FROM device_connection_logs")
    suspend fun clearLogs()
}
