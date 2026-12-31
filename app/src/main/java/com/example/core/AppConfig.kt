package com.example.core

import android.content.Context
import com.example.R

object AppConfig {
    const val PHASE_NUMBER = 1
    const val PHASE_LABEL = "Phase 1"
    const val OFFLINE_CACHE_SIZE_BYTES = 100L * 1024L * 1024L // 100 MB persistent Firestore cache
    const val LOCAL_DB_NAME = "medstaff_offline_sync.db"
    const val FCM_CHANNEL_ID = "medstaff_hrms_alerts"
    const val DEFAULT_TIMEZONE = "Asia/Kolkata"

    fun resolveFirestoreDatabaseId(context: Context): String =
        context.applicationContext.getString(R.string.firestore_database_id)
}
