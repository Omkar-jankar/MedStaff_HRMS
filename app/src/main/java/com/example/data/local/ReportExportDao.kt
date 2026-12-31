package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface ReportExportDao {
    @Query(
        "SELECT * FROM report_export_history " +
            "WHERE hospital_id = :hospitalId AND user_id = :userId " +
            "ORDER BY created_at_epoch_ms DESC LIMIT 100",
    )
    suspend fun getExportHistory(hospitalId: String, userId: String): List<ReportExportHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExportRecord(record: ReportExportHistoryEntity)

    @Query("DELETE FROM report_export_history WHERE export_id = :exportId")
    suspend fun deleteExportRecord(exportId: String)

    @Query("SELECT * FROM cached_report_snapshots WHERE cache_key = :cacheKey LIMIT 1")
    suspend fun getCachedSnapshot(cacheKey: String): CachedReportSnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCachedSnapshot(snapshot: CachedReportSnapshotEntity)

    @Query("DELETE FROM cached_report_snapshots WHERE cache_key = :cacheKey")
    suspend fun deleteCachedSnapshot(cacheKey: String)

    @Query("DELETE FROM cached_report_snapshots WHERE hospital_id = :hospitalId AND user_id = :userId")
    suspend fun clearCachedSnapshotsForUser(hospitalId: String, userId: String)
}
