package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "ess_dashboard_cache")
data class EssCacheEntity(
    @PrimaryKey
    @ColumnInfo(name = "cache_key")
    val cacheKey: String,
    @ColumnInfo(name = "hospital_id")
    val hospitalId: String,
    @ColumnInfo(name = "user_id")
    val userId: String,
    @ColumnInfo(name = "employee_id")
    val employeeId: String,
    @ColumnInfo(name = "snapshot_json")
    val snapshotJson: String,
    @ColumnInfo(name = "read_announcement_ids_csv")
    val readAnnouncementIdsCsv: String = "",
    @ColumnInfo(name = "last_synced_epoch_ms")
    val lastSyncedEpochMs: Long = 0L,
    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long = 0L,
)
