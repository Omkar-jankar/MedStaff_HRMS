package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "report_export_history",
    indices = [
        Index(value = ["hospital_id", "user_id", "created_at_epoch_ms"]),
    ],
)
data class ReportExportHistoryEntity(
    @PrimaryKey
    @ColumnInfo(name = "export_id")
    val exportId: String,
    @ColumnInfo(name = "hospital_id")
    val hospitalId: String,
    @ColumnInfo(name = "user_id")
    val userId: String,
    @ColumnInfo(name = "report_type")
    val reportType: String,
    @ColumnInfo(name = "report_title")
    val reportTitle: String,
    @ColumnInfo(name = "export_format")
    val exportFormat: String,
    @ColumnInfo(name = "file_name")
    val fileName: String,
    @ColumnInfo(name = "file_size_bytes")
    val fileSizeBytes: Long,
    @ColumnInfo(name = "row_count")
    val rowCount: Int,
    @ColumnInfo(name = "sha256_checksum")
    val sha256Checksum: String,
    @ColumnInfo(name = "filters_summary")
    val filtersSummary: String,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long,
)

@Entity(
    tableName = "cached_report_snapshots",
    indices = [
        Index(value = ["hospital_id", "user_id"]),
    ],
)
data class CachedReportSnapshotEntity(
    @PrimaryKey
    @ColumnInfo(name = "cache_key")
    val cacheKey: String,
    @ColumnInfo(name = "hospital_id")
    val hospitalId: String,
    @ColumnInfo(name = "user_id")
    val userId: String,
    @ColumnInfo(name = "report_type")
    val reportType: String,
    @ColumnInfo(name = "payload_json")
    val payloadJson: String,
    @ColumnInfo(name = "last_synced_epoch_ms")
    val lastSyncedEpochMs: Long,
)
