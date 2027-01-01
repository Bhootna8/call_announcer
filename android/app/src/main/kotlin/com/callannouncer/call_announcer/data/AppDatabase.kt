package com.callannouncer.call_announcer.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        AliasEntity::class,
        AppSettingsEntity::class,
        DiagnosticLogEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun aliasDao(): AliasDao
    abstract fun appSettingsDao(): AppSettingsDao
    abstract fun diagnosticLogDao(): DiagnosticLogDao

    companion object {
        private const val DATABASE_NAME = "call_announcer.db"

        /**
         * Non-destructive migration adding Phase 3 audio/policy columns while
         * preserving all user-saved aliases and logs.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE app_settings ADD COLUMN allowVipInSilent INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "ALTER TABLE app_settings ADD COLUMN duckRingtoneEnabled INTEGER NOT NULL DEFAULT 1",
                )
                db.execSQL(
                    "ALTER TABLE app_settings ADD COLUMN bluetoothOnly INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        /**
         * Non-destructive migration adding listen-start chime & unsaved number mode.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE app_settings ADD COLUMN listenChimeEnabled INTEGER NOT NULL DEFAULT 1",
                )
                db.execSQL(
                    "ALTER TABLE app_settings ADD COLUMN unsavedNumberMode TEXT NOT NULL DEFAULT 'last_4'",
                )
            }
        }

        /**
         * Non-destructive migration adding v1.1 optional message announcer settings
         * and per-caller readMessages toggle.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE aliases ADD COLUMN readMessages INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "ALTER TABLE app_settings ADD COLUMN messageAnnounceEnabled INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "ALTER TABLE app_settings ADD COLUMN messageReadBody INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "ALTER TABLE app_settings ADD COLUMN messageHeadsetOnly INTEGER NOT NULL DEFAULT 1",
                )
                db.execSQL(
                    "ALTER TABLE app_settings ADD COLUMN messageVipOnly INTEGER NOT NULL DEFAULT 1",
                )
                db.execSQL(
                    "ALTER TABLE app_settings ADD COLUMN messageSkipOtp INTEGER NOT NULL DEFAULT 1",
                )
                db.execSQL(
                    "ALTER TABLE app_settings ADD COLUMN messageMuteGroups INTEGER NOT NULL DEFAULT 1",
                )
                db.execSQL(
                    "ALTER TABLE app_settings ADD COLUMN messageCooldownSeconds INTEGER NOT NULL DEFAULT 20",
                )
                db.execSQL(
                    "ALTER TABLE app_settings ADD COLUMN messageAllowedApps TEXT NOT NULL DEFAULT '${AppSettingsEntity.DEFAULT_MESSAGE_APPS}'",
                )
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME,
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { created -> instance = created }
            }
        }
    }
}
