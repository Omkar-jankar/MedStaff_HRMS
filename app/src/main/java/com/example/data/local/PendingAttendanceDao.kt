package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PendingAttendanceDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun enqueueIfAbsent(entity: PendingAttendanceEntity): Long

    @Query(
        "SELECT * FROM pending_attendance " +
            "WHERE hospital_id = :hospitalId AND user_id = :userId " +
            "AND queue_status IN ('PENDING_ONLINE_REVALIDATION', 'EXPIRED_STALE_GPS') " +
            "ORDER BY created_at_epoch_ms DESC",
    )
    fun observePendingForUser(hospitalId: String, userId: String): Flow<List<PendingAttendanceEntity>>

    @Query(
        "SELECT * FROM pending_attendance " +
            "WHERE hospital_id = :hospitalId AND user_id = :userId " +
            "AND queue_status = 'PENDING_ONLINE_REVALIDATION'",
    )
    suspend fun getPendingForUser(hospitalId: String, userId: String): List<PendingAttendanceEntity>

    @Query("UPDATE pending_attendance SET queue_status = :newStatus WHERE localId = :localId")
    suspend fun updateStatus(localId: Long, newStatus: String)

    @Query("DELETE FROM pending_attendance WHERE localId = :localId")
    suspend fun deleteById(localId: Long)
}
