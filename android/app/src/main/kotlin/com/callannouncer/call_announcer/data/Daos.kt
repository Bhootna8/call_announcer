package com.callannouncer.call_announcer.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

@Dao
interface AliasDao {
    @Query("SELECT * FROM aliases ORDER BY isVip DESC, displayName COLLATE NOCASE ASC")
    suspend fun getAll(): List<AliasEntity>

    @Query(
        """
        SELECT * FROM aliases
        WHERE :pattern = ''
           OR LOWER(displayName) LIKE :pattern
           OR LOWER(spokenAlias) LIKE :pattern
           OR LOWER(rawPhoneNumber) LIKE :pattern
           OR LOWER(COALESCE(normalizedE164, '')) LIKE :pattern
        ORDER BY isVip DESC, displayName COLLATE NOCASE ASC
        LIMIT :limit OFFSET :offset
        """,
    )
    suspend fun getPage(pattern: String, limit: Int, offset: Int): List<AliasEntity>

    @Query(
        """
        SELECT COUNT(*) FROM aliases
        WHERE :pattern = ''
           OR LOWER(displayName) LIKE :pattern
           OR LOWER(spokenAlias) LIKE :pattern
           OR LOWER(rawPhoneNumber) LIKE :pattern
           OR LOWER(COALESCE(normalizedE164, '')) LIKE :pattern
        """,
    )
    suspend fun countMatching(pattern: String): Int

    @Query("SELECT * FROM aliases WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): AliasEntity?

    @Query("SELECT * FROM aliases WHERE normalizedE164 = :e164 ORDER BY updatedAtMs DESC LIMIT 1")
    suspend fun findByE164(e164: String): AliasEntity?

    @Query("SELECT * FROM aliases WHERE lastTenDigits = :lastTen ORDER BY updatedAtMs DESC LIMIT 1")
    suspend fun findByLastTenDigits(lastTen: String): AliasEntity?

    @Query("SELECT * FROM aliases WHERE voipDisplayName = :normalizedName ORDER BY updatedAtMs DESC LIMIT 1")
    suspend fun findByVoipName(normalizedName: String): AliasEntity?

    @Query("SELECT * FROM aliases WHERE LOWER(TRIM(displayName)) = LOWER(TRIM(:name)) ORDER BY updatedAtMs DESC LIMIT 1")
    suspend fun findByDisplayNameInsensitive(name: String): AliasEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: AliasEntity): Long

    @Update
    suspend fun update(entity: AliasEntity)

    @Query("DELETE FROM aliases WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE aliases SET isEnabled = :isEnabled, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun setEnabled(id: Long, isEnabled: Boolean, updatedAtMs: Long)
}

@Dao
interface AppSettingsDao {
    @Query("SELECT * FROM app_settings WHERE id = 1 LIMIT 1")
    suspend fun getSettings(): AppSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(settings: AppSettingsEntity)
}

@Dao
interface DiagnosticLogDao {
    @Query("SELECT * FROM diagnostic_logs ORDER BY timestampMs DESC, id DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 200): List<DiagnosticLogEntity>

    @Insert
    suspend fun insert(log: DiagnosticLogEntity)

    @Query(
        """
        DELETE FROM diagnostic_logs
        WHERE id NOT IN (
            SELECT id FROM diagnostic_logs ORDER BY timestampMs DESC, id DESC LIMIT :keepCount
        )
        """,
    )
    suspend fun trimTo(keepCount: Int = 500)

    @Query("DELETE FROM diagnostic_logs")
    suspend fun clearAll()
}
