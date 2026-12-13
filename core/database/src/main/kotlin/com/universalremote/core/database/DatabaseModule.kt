package com.universalremote.core.database

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.universalremote.core.database.dao.CatalogDao
import com.universalremote.core.database.dao.DeviceDao
import com.universalremote.core.database.dao.DiagnosticsDao
import com.universalremote.core.database.dao.FavoriteDeviceDao
import com.universalremote.core.database.dao.IrDatabaseManagementDao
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

    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE remote_profiles ADD COLUMN remoteModelNumber TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE remote_profiles ADD COLUMN sourceId TEXT NOT NULL DEFAULT 'builtin'")
            db.execSQL("ALTER TABLE remote_profiles ADD COLUMN licence TEXT NOT NULL DEFAULT 'Internal'")
            db.execSQL("ALTER TABLE remote_profiles ADD COLUMN databaseVersion TEXT NOT NULL DEFAULT '1.0.0'")
            db.execSQL("ALTER TABLE remote_profiles ADD COLUMN verificationStatus TEXT NOT NULL DEFAULT 'REQUIRES_TESTING'")
            db.execSQL("ALTER TABLE remote_profiles ADD COLUMN importJobId TEXT")
            db.execSQL("ALTER TABLE remote_profiles ADD COLUMN importedAt INTEGER NOT NULL DEFAULT 0")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_remote_profiles_importJobId ON remote_profiles(importJobId)")

            db.execSQL("ALTER TABLE ir_codes ADD COLUMN originalButtonName TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE ir_codes ADD COLUMN deviceCode INTEGER")
            db.execSQL("ALTER TABLE ir_codes ADD COLUMN subdeviceCode INTEGER")
            db.execSQL("ALTER TABLE ir_codes ADD COLUMN functionCode INTEGER")
            db.execSQL("ALTER TABLE ir_codes ADD COLUMN prontoHex TEXT")
            db.execSQL("ALTER TABLE ir_codes ADD COLUMN importJobId TEXT")
            db.execSQL("ALTER TABLE ir_codes ADD COLUMN verificationStatus TEXT NOT NULL DEFAULT 'IMPORTED'")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_ir_codes_importJobId ON ir_codes(importJobId)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS ir_sources (
                    id TEXT NOT NULL PRIMARY KEY,
                    name TEXT NOT NULL,
                    repositoryUrl TEXT NOT NULL,
                    licence TEXT NOT NULL,
                    attributionRequired INTEGER NOT NULL,
                    attributionText TEXT NOT NULL,
                    commercialRedistributionAllowed INTEGER NOT NULL,
                    format TEXT NOT NULL,
                    notes TEXT NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS ir_import_jobs (
                    id TEXT NOT NULL PRIMARY KEY,
                    sourceId TEXT NOT NULL,
                    sourceName TEXT NOT NULL,
                    format TEXT NOT NULL,
                    databaseVersion TEXT NOT NULL,
                    importedAt INTEGER NOT NULL,
                    totalRows INTEGER NOT NULL,
                    validRows INTEGER NOT NULL,
                    invalidRows INTEGER NOT NULL,
                    duplicateRows INTEGER NOT NULL,
                    status TEXT NOT NULL,
                    summaryNotes TEXT NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS ir_test_results (
                    id TEXT NOT NULL PRIMARY KEY,
                    profileId TEXT NOT NULL,
                    deviceModel TEXT NOT NULL,
                    remoteModelNumber TEXT NOT NULL,
                    commandType TEXT NOT NULL,
                    testedAt INTEGER NOT NULL,
                    deviceResponded INTEGER NOT NULL,
                    status TEXT NOT NULL,
                    notes TEXT NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS index_ir_test_results_profileId ON ir_test_results(profileId)")
        }
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): UniversalRemoteDatabase =
        Room.databaseBuilder(
            context,
            UniversalRemoteDatabase::class.java,
            "universal_remote.db"
        )
            .addMigrations(MIGRATION_1_2)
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

    @Provides
    fun provideIrManagementDao(db: UniversalRemoteDatabase): IrDatabaseManagementDao = db.irManagementDao()
}
