package com.universalremote.core.database

import android.content.Context
import androidx.room.Room
import com.universalremote.core.database.dao.CatalogDao
import com.universalremote.core.database.dao.DeviceDao
import com.universalremote.core.database.dao.DiagnosticsDao
import com.universalremote.core.database.dao.FavoriteDeviceDao
import com.universalremote.core.database.dao.IrProfileDao
import com.universalremote.core.database.dao.RoomDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): UniversalRemoteDatabase =
        Room.databaseBuilder(
            context,
            UniversalRemoteDatabase::class.java,
            "universal_remote.db"
        )
            .fallbackToDestructiveMigration()
            .build()

    @Provides
    fun provideDeviceDao(db: UniversalRemoteDatabase): DeviceDao = db.deviceDao()

    @Provides
    fun provideFavoriteDeviceDao(db: UniversalRemoteDatabase): FavoriteDeviceDao = db.favoriteDeviceDao()

    @Provides
    fun provideRoomDao(db: UniversalRemoteDatabase): RoomDao = db.roomDao()

    @Provides
    fun provideCatalogDao(db: UniversalRemoteDatabase): CatalogDao = db.catalogDao()

    @Provides
    fun provideIrProfileDao(db: UniversalRemoteDatabase): IrProfileDao = db.irProfileDao()

    @Provides
    fun provideDiagnosticsDao(db: UniversalRemoteDatabase): DiagnosticsDao = db.diagnosticsDao()
}
