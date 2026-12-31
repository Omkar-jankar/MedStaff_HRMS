package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.core.AppConfig

@Database(
    entities = [
        SyncQueueEntity::class,
        PendingAttendanceEntity::class,
        EssCacheEntity::class,
        AdminDashboardCacheEntity::class,
        CachedNotificationEntity::class,
        CachedAnnouncementEntity::class,
        ReportExportHistoryEntity::class,
        CachedReportSnapshotEntity::class,
    ],
    version = 6,
    exportSchema = false,
)
abstract class MedStaffLocalDatabase : RoomDatabase() {
    abstract fun syncQueueDao(): SyncQueueDao
    abstract fun pendingAttendanceDao(): PendingAttendanceDao
    abstract fun essCacheDao(): EssCacheDao
    abstract fun adminDashboardCacheDao(): AdminDashboardCacheDao
    abstract fun notificationCenterDao(): NotificationCenterDao
    abstract fun reportExportDao(): ReportExportDao

    companion object {
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pending_attendance` (
                        `localId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `idempotency_key` TEXT NOT NULL,
                        `hospital_id` TEXT NOT NULL,
                        `employee_id` TEXT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `action_type` TEXT NOT NULL,
                        `attendance_date_iso` TEXT NOT NULL,
                        `latitude` REAL NOT NULL,
                        `longitude` REAL NOT NULL,
                        `accuracy_meters` REAL NOT NULL,
                        `gps_timestamp_epoch_ms` INTEGER NOT NULL,
                        `max_location_age_seconds` INTEGER NOT NULL,
                        `note` TEXT NOT NULL,
                        `queue_status` TEXT NOT NULL,
                        `created_at_epoch_ms` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_pending_attendance_idempotency_key` ON `pending_attendance` (`idempotency_key`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pending_attendance_hospital_id_user_id_queue_status` ON `pending_attendance` (`hospital_id`, `user_id`, `queue_status`)")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ess_dashboard_cache` (
                        `cache_key` TEXT NOT NULL PRIMARY KEY,
                        `hospital_id` TEXT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `employee_id` TEXT NOT NULL,
                        `snapshot_json` TEXT NOT NULL,
                        `read_announcement_ids_csv` TEXT NOT NULL,
                        `last_synced_epoch_ms` INTEGER NOT NULL,
                        `updated_at_epoch_ms` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `admin_dashboard_cache` (
                        `cache_key` TEXT NOT NULL PRIMARY KEY,
                        `hospital_id` TEXT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `snapshot_json` TEXT NOT NULL,
                        `last_synced_epoch_ms` INTEGER NOT NULL,
                        `updated_at_epoch_ms` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cached_notifications` (
                        `cache_key` TEXT NOT NULL PRIMARY KEY,
                        `hospital_id` TEXT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `notification_id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `body` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `priority` TEXT NOT NULL,
                        `is_announcement` INTEGER NOT NULL,
                        `is_read` INTEGER NOT NULL,
                        `pending_read_sync` INTEGER NOT NULL,
                        `expiry_date_iso` TEXT NOT NULL,
                        `target_department_name` TEXT NOT NULL,
                        `created_at_epoch_ms` INTEGER NOT NULL,
                        `updated_at_epoch_ms` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cached_notifications_hospital_id_user_id_is_read` ON `cached_notifications` (`hospital_id`, `user_id`, `is_read`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cached_notifications_hospital_id_user_id_pending_read_sync` ON `cached_notifications` (`hospital_id`, `user_id`, `pending_read_sync`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cached_announcements` (
                        `cache_key` TEXT NOT NULL PRIMARY KEY,
                        `hospital_id` TEXT NOT NULL,
                        `announcement_id` TEXT NOT NULL,
                        `payload_json` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `updated_at_epoch_ms` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cached_announcements_hospital_id_status` ON `cached_announcements` (`hospital_id`, `status`)")
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `report_export_history` (
                        `export_id` TEXT NOT NULL PRIMARY KEY,
                        `hospital_id` TEXT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `report_type` TEXT NOT NULL,
                        `report_title` TEXT NOT NULL,
                        `export_format` TEXT NOT NULL,
                        `file_name` TEXT NOT NULL,
                        `file_size_bytes` INTEGER NOT NULL,
                        `row_count` INTEGER NOT NULL,
                        `sha256_checksum` TEXT NOT NULL,
                        `filters_summary` TEXT NOT NULL,
                        `created_at_epoch_ms` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_report_export_history_hospital_id_user_id_created_at_epoch_ms` ON `report_export_history` (`hospital_id`, `user_id`, `created_at_epoch_ms`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cached_report_snapshots` (
                        `cache_key` TEXT NOT NULL PRIMARY KEY,
                        `hospital_id` TEXT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `report_type` TEXT NOT NULL,
                        `payload_json` TEXT NOT NULL,
                        `last_synced_epoch_ms` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cached_report_snapshots_hospital_id_user_id` ON `cached_report_snapshots` (`hospital_id`, `user_id`)")
            }
        }

        @Volatile
        private var instance: MedStaffLocalDatabase? = null

        fun getInstance(context: Context): MedStaffLocalDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MedStaffLocalDatabase::class.java,
                    AppConfig.LOCAL_DB_NAME,
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build()
                    .also { instance = it }
            }
    }
}
