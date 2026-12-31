package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface AdminDashboardCacheDao {
    @Query("SELECT * FROM admin_dashboard_cache WHERE cache_key = :cacheKey LIMIT 1")
    suspend fun getCache(cacheKey: String): AdminDashboardCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCache(entity: AdminDashboardCacheEntity)

    @Query("DELETE FROM admin_dashboard_cache WHERE cache_key = :cacheKey")
    suspend fun clearCache(cacheKey: String)

    @Query("DELETE FROM admin_dashboard_cache WHERE hospital_id = :hospitalId AND user_id = :userId")
    suspend fun clearForUser(hospitalId: String, userId: String)
}
