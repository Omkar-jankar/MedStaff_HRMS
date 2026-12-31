package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncQueueDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun enqueueIfAbsent(entity: SyncQueueEntity): Long

    @Query("SELECT COUNT(*) FROM sync_queue WHERE status IN ('PENDING', 'FAILED_RETRYABLE')")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM sync_queue WHERE hospital_id = :hospitalId AND status IN ('PENDING', 'FAILED_RETRYABLE') ORDER BY created_at_epoch_ms ASC")
    suspend fun getPendingForHospital(hospitalId: String): List<SyncQueueEntity>

    @Query("UPDATE sync_queue SET status = :newStatus, retry_count = :retryCount, updated_at_epoch_ms = :updatedAtMs WHERE localId = :localId")
    suspend fun updateStatus(localId: Long, newStatus: String, retryCount: Int, updatedAtMs: Long)

    @Query("DELETE FROM sync_queue WHERE status = 'SYNCED'")
    suspend fun purgeSynced(): Int
}
