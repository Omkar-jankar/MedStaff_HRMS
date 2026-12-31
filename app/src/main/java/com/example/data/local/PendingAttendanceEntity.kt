package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class PendingAttendanceQueueStatus {
    PENDING_ONLINE_REVALIDATION,
    EXPIRED_STALE_GPS,
    SUBMITTED,
    DISCARDED,
}

/**
 * Local-only offline pending attendance queue.
 * Never marks offline entries as validated or PRESENT, and never stores raw selfie bytes.
 * Idempotency key prevents duplicate submissions once connectivity returns.
 */
@Entity(
    tableName = "pending_attendance",
    indices = [
        Index(value = ["idempotency_key"], unique = true),
        Index(value = ["hospital_id", "user_id", "queue_status"]),
    ],
)
data class PendingAttendanceEntity(
    @PrimaryKey(autoGenerate = true) val localId: Long = 0L,
    @ColumnInfo(name = "idempotency_key") val idempotencyKey: String,
    @ColumnInfo(name = "hospital_id") val hospitalId: String,
    @ColumnInfo(name = "employee_id") val employeeId: String,
    @ColumnInfo(name = "user_id") val userId: String,
    @ColumnInfo(name = "action_type") val actionType: String, // CHECK_IN | CHECK_OUT | OUTDOOR_DUTY
    @ColumnInfo(name = "attendance_date_iso") val attendanceDateIso: String,
    @ColumnInfo(name = "latitude") val latitude: Double,
    @ColumnInfo(name = "longitude") val longitude: Double,
    @ColumnInfo(name = "accuracy_meters") val accuracyMeters: Float,
    @ColumnInfo(name = "gps_timestamp_epoch_ms") val gpsTimestampEpochMs: Long,
    @ColumnInfo(name = "max_location_age_seconds") val maxLocationAgeSeconds: Int,
    @ColumnInfo(name = "note") val note: String,
    @ColumnInfo(name = "queue_status") val queueStatus: String = PendingAttendanceQueueStatus.PENDING_ONLINE_REVALIDATION.name,
    @ColumnInfo(name = "created_at_epoch_ms") val createdAtEpochMs: Long,
)
