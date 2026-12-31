package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "cached_notifications",
    indices = [
        Index(value = ["hospital_id", "user_id", "is_read"]),
        Index(value = ["hospital_id", "user_id", "pending_read_sync"]),
    ],
)
data class CachedNotificationEntity(
    @PrimaryKey
    @ColumnInfo(name = "cache_key")
    val cacheKey: String,
    @ColumnInfo(name = "hospital_id")
    val hospitalId: String,
    @ColumnInfo(name = "user_id")
    val userId: String,
    @ColumnInfo(name = "notification_id")
    val notificationId: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "body")
    val body: String,
    @ColumnInfo(name = "category")
    val category: String,
    @ColumnInfo(name = "priority")
    val priority: String,
    @ColumnInfo(name = "is_announcement")
    val isAnnouncement: Boolean,
    @ColumnInfo(name = "is_read")
    val isRead: Boolean,
    @ColumnInfo(name = "pending_read_sync")
    val pendingReadSync: Boolean,
    @ColumnInfo(name = "expiry_date_iso")
    val expiryDateIso: String = "",
    @ColumnInfo(name = "target_department_name")
    val targetDepartmentName: String = "",
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long,
    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "cached_announcements",
    indices = [
        Index(value = ["hospital_id", "status"]),
    ],
)
data class CachedAnnouncementEntity(
    @PrimaryKey
    @ColumnInfo(name = "cache_key")
    val cacheKey: String,
    @ColumnInfo(name = "hospital_id")
    val hospitalId: String,
    @ColumnInfo(name = "announcement_id")
    val announcementId: String,
    @ColumnInfo(name = "payload_json")
    val payloadJson: String,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long,
)
