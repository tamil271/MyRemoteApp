package com.universalremote.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.universalremote.core.database.dao.CatalogDao
import com.universalremote.core.database.dao.DeviceDao
import com.universalremote.core.database.dao.DiagnosticsDao
import com.universalremote.core.database.dao.FavoriteDeviceDao
import com.universalremote.core.database.dao.IrDatabaseManagementDao
import com.universalremote.core.database.dao.IrProfileDao
import com.universalremote.core.database.dao.RoomDao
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

@Database(
    entities = [
        DeviceEntity::class,
        DeviceBrandEntity::class,
        DeviceModelEntity::class,
        DeviceProtocolEntity::class,
        RemoteProfileEntity::class,
        IRCodeEntity::class,
        IRSourceEntity::class,
        IRImportJobEntity::class,
        IRTestResultEntity::class,
        PairingSessionEntity::class,
        DeviceConnectionLogEntity::class,
        FavoriteDeviceEntity::class,
        RoomEntity::class
    ],
    version = 2,
    exportSchema = false
)
@TypeConverters(RemoteTypeConverters::class)
abstract class UniversalRemoteDatabase : RoomDatabase() {
    abstract fun deviceDao(): DeviceDao
    abstract fun favoriteDeviceDao(): FavoriteDeviceDao
    abstract fun roomDao(): RoomDao
    abstract fun catalogDao(): CatalogDao
    abstract fun irProfileDao(): IrProfileDao
    abstract fun diagnosticsDao(): DiagnosticsDao
    abstract fun irManagementDao(): IrDatabaseManagementDao
}
