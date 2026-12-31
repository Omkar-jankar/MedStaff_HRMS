package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class SyncOperationStatus {
    PENDING,
    IN_PROGRESS,
    SYNCED,
    FAILED_RETRYABLE,
    CONFLICT,
}

@Entity(
    tableName = "sync_queue",
    indices = [
        Index(value = ["idempotency_key"], unique = true),
        Index(value = ["hospital_id", "status"]),
    ],
)
data class SyncQueueEntity(
    @PrimaryKey(autoGenerate = true) val localId: Long = 0L,
    @ColumnInfo(name = "idempotency_key") val idempotencyKey: String,
    @ColumnInfo(name = "client_operation_id") val clientOperationId: String,
    @ColumnInfo(name = "hospital_id") val hospitalId: String,
    @ColumnInfo(name = "collection_name") val collectionName: String,
    @ColumnInfo(name = "document_id") val documentId: String,
    @ColumnInfo(name = "operation_type") val operationType: String,
    @ColumnInfo(name = "payload_summary") val payloadSummary: String,
    @ColumnInfo(name = "status") val status: String = SyncOperationStatus.PENDING.name,
    @ColumnInfo(name = "retry_count") val retryCount: Int = 0,
    @ColumnInfo(name = "created_at_epoch_ms") val createdAtEpochMs: Long,
    @ColumnInfo(name = "updated_at_epoch_ms") val updatedAtEpochMs: Long,
)
