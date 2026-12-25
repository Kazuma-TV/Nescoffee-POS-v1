package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.data.local.entity.SyncStateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncStateDao {

    @Query("SELECT COUNT(*) FROM sync_state WHERE dirty = 1")
    fun observeDirtyCount(): Flow<Int>

    @Query("SELECT MAX(lastAckedAt) FROM sync_state WHERE lastAckedAt IS NOT NULL")
    fun observeLatestAckedAt(): Flow<Long?>

    @Query("SELECT businessDate FROM sync_state WHERE dirty = 1 ORDER BY businessDate ASC")
    suspend fun getDirtyBusinessDates(): List<String>

    @Query("SELECT * FROM sync_state ORDER BY businessDate ASC")
    suspend fun getAllSyncStates(): List<SyncStateEntity>

    @Query("INSERT OR IGNORE INTO sync_state (businessDate, dirty, lastAckedAt) VALUES (:businessDate, 1, NULL)")
    suspend fun insertIfAbsentDirty(businessDate: String)

    @Query("UPDATE sync_state SET dirty = 1 WHERE businessDate = :businessDate")
    suspend fun updateSetDirty(businessDate: String)

    @Transaction
    suspend fun markDirty(businessDate: String) {
        insertIfAbsentDirty(businessDate)
        updateSetDirty(businessDate)
    }

    @Query("INSERT OR IGNORE INTO sync_state (businessDate, dirty, lastAckedAt) VALUES (:businessDate, 0, :ackedAtMillis)")
    suspend fun insertIfAbsentAcked(businessDate: String, ackedAtMillis: Long)

    @Query("UPDATE sync_state SET dirty = 0, lastAckedAt = :ackedAtMillis WHERE businessDate = :businessDate")
    suspend fun updateSetServerAcked(businessDate: String, ackedAtMillis: Long)

    @Transaction
    suspend fun markServerAcked(businessDate: String, ackedAtMillis: Long) {
        insertIfAbsentAcked(businessDate, ackedAtMillis)
        updateSetServerAcked(businessDate, ackedAtMillis)
    }

    @Query("DELETE FROM sync_state")
    suspend fun clearAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<SyncStateEntity>)
}
