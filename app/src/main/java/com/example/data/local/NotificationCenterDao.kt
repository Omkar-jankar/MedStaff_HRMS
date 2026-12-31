package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface NotificationCenterDao {
    @Query("SELECT * FROM cached_notifications WHERE hospital_id = :hospitalId AND user_id = :userId ORDER BY created_at_epoch_ms DESC")
    suspend fun getNotificationsForUser(hospitalId: String, userId: String): List<CachedNotificationEntity>

    @Query("SELECT * FROM cached_notifications WHERE cache_key = :cacheKey LIMIT 1")
    suspend fun getNotification(cacheKey: String): CachedNotificationEntity?

    @Query("SELECT * FROM cached_notifications WHERE hospital_id = :hospitalId AND user_id = :userId AND pending_read_sync = 1")
    suspend fun getPendingReadSync(hospitalId: String, userId: String): List<CachedNotificationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNotifications(items: List<CachedNotificationEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNotification(item: CachedNotificationEntity)

    @Query("UPDATE cached_notifications SET is_read = 1, pending_read_sync = :pendingSync, updated_at_epoch_ms = :nowMs WHERE cache_key = :cacheKey")
    suspend fun markRead(cacheKey: String, pendingSync: Boolean, nowMs: Long)

    @Query("UPDATE cached_notifications SET is_read = 1, pending_read_sync = 1, updated_at_epoch_ms = :nowMs WHERE hospital_id = :hospitalId AND user_id = :userId AND is_read = 0")
    suspend fun markAllReadPendingSync(hospitalId: String, userId: String, nowMs: Long)

    @Query("UPDATE cached_notifications SET pending_read_sync = 0, updated_at_epoch_ms = :nowMs WHERE cache_key = :cacheKey")
    suspend fun clearPendingReadSync(cacheKey: String, nowMs: Long)

    @Query("SELECT * FROM cached_announcements WHERE hospital_id = :hospitalId ORDER BY updated_at_epoch_ms DESC")
    suspend fun getAnnouncements(hospitalId: String): List<CachedAnnouncementEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAnnouncements(items: List<CachedAnnouncementEntity>)

    @Query("DELETE FROM cached_announcements WHERE cache_key = :cacheKey")
    suspend fun deleteAnnouncement(cacheKey: String)
}
