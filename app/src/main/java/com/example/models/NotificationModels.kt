package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.time.LocalDate
import java.util.Locale

/**
 * Phase 27 – Notifications & Announcements models, validation, audience filtering,
 * and deduplication helpers. Reuses existing `announcements`, `notifications`,
 * and existing HR permissions (`employeeAnnouncementMgmt` / `announcementsMgmt`).
 */
object NotificationConstants {
    const val PAGE_SIZE: Long = 30L
    const val NOTIFICATION_QUERY_LIMIT: Long = 100L
    const val MAX_TITLE_LENGTH: Int = 120
    const val MIN_TITLE_LENGTH: Int = 3
    const val MAX_BODY_LENGTH: Int = 2000
    const val MIN_BODY_LENGTH: Int = 5
    const val MAX_FANOUT_RECIPIENTS: Int = 50
    const val PUSH_BACKEND_STATUS: String = "NOT_CONFIGURED"
    const val CACHE_STALE_MS: Long = 15L * 60L * 1000L
}

@Keep
enum class AnnouncementPriority(val label: String, val rank: Int) {
    NORMAL("Normal", 1),
    IMPORTANT("Important", 2),
    URGENT("Urgent", 3);

    companion object {
        fun fromRaw(raw: String?): AnnouncementPriority = when (raw?.uppercase(Locale.US)) {
            "URGENT" -> URGENT
            "IMPORTANT", "HIGH" -> IMPORTANT
            else -> NORMAL
        }
    }
}

@Keep
enum class AnnouncementStatus(val label: String) {
    DRAFT("Draft"),
    PUBLISHED("Published"),
    ARCHIVED("Archived");

    companion object {
        fun fromRaw(raw: String?, activeFallback: Boolean = true): AnnouncementStatus =
            entries.firstOrNull { it.name == raw?.uppercase(Locale.US) }
                ?: if (activeFallback) PUBLISHED else ARCHIVED
    }
}

@Keep
enum class AnnouncementAudience(val label: String) {
    ALL_EMPLOYEES("All Employees"),
    DEPARTMENT("Specific Department"),
    SELECTED_EMPLOYEES("Selected Employees"),
    ADMIN_HR_ONLY("Hospital Admin / HR");

    companion object {
        fun fromRaw(raw: String?): AnnouncementAudience =
            entries.firstOrNull { it.name == raw?.uppercase(Locale.US) } ?: ALL_EMPLOYEES
    }
}

@Keep
enum class NotificationCenterCategory(
    val key: String,
    val label: String,
    val targetModule: EssModuleKey?,
) {
    ALL("ALL", "All", null),
    GENERAL_ANNOUNCEMENTS("GENERAL_ANNOUNCEMENT", "Announcements", EssModuleKey.NOTIFICATIONS),
    ATTENDANCE_UPDATES("ATTENDANCE", "Attendance", EssModuleKey.ATTENDANCE),
    LEAVE_STATUS("LEAVE", "Leave", EssModuleKey.LEAVE),
    CORRECTION_STATUS("CORRECTION", "Corrections", EssModuleKey.ATTENDANCE),
    OVERTIME_STATUS("OVERTIME", "Overtime", EssModuleKey.OVERTIME),
    OUTDOOR_DUTY_STATUS("OUTDOOR_DUTY", "Outdoor Duty", EssModuleKey.OUTDOOR_DUTY),
    PROFILE_UPDATE_STATUS("PROFILE_UPDATE", "Profile", EssModuleKey.MY_PROFILE),
    LOAN_STATUS("LOAN", "Loans", EssModuleKey.LOAN_ADVANCE),
    RESIGNATION_EXIT("RESIGNATION", "Exit", EssModuleKey.RESIGNATION_EXIT),
    PAYROLL_SALARY_SLIP("PAYROLL", "Payroll", EssModuleKey.SALARY_SLIPS),
    IMPORTANT_HR_NOTICE("HR_NOTICE", "HR Notice", EssModuleKey.NOTIFICATIONS);

    companion object {
        fun assignableForAnnouncements(): List<NotificationCenterCategory> = listOf(
            GENERAL_ANNOUNCEMENTS,
            IMPORTANT_HR_NOTICE,
            ATTENDANCE_UPDATES,
            LEAVE_STATUS,
            CORRECTION_STATUS,
            OVERTIME_STATUS,
            OUTDOOR_DUTY_STATUS,
            PROFILE_UPDATE_STATUS,
            LOAN_STATUS,
            RESIGNATION_EXIT,
            PAYROLL_SALARY_SLIP,
        )

        fun fromRaw(raw: String?): NotificationCenterCategory {
            val k = raw?.uppercase(Locale.US).orEmpty()
            return when {
                k.isBlank() || k == "HR_ANNOUNCEMENTS" || k == "GENERAL_ANNOUNCEMENT" || k == "ANNOUNCEMENT" -> GENERAL_ANNOUNCEMENTS
                k == "HR_NOTICE" || k == "IMPORTANT_HR_NOTICE" || k == "SYSTEM" -> IMPORTANT_HR_NOTICE
                k.contains("CORRECTION") -> CORRECTION_STATUS
                k.contains("ATTENDANCE") || k.contains("SHIFT") || k.contains("HOLIDAY") || k.contains("WEEKLY_OFF") -> ATTENDANCE_UPDATES
                k.contains("LEAVE") -> LEAVE_STATUS
                k.contains("OVERTIME") || k.startsWith("OT_") || k == "OT" -> OVERTIME_STATUS
                k.contains("OUTDOOR") || k.startsWith("OD_") -> OUTDOOR_DUTY_STATUS
                k.contains("PROFILE") -> PROFILE_UPDATE_STATUS
                k.contains("LOAN") || k.contains("ADVANCE") -> LOAN_STATUS
                k.contains("RESIGN") || k.contains("EXIT") -> RESIGNATION_EXIT
                k.contains("PAYROLL") || k.contains("SALARY") -> PAYROLL_SALARY_SLIP
                else -> GENERAL_ANNOUNCEMENTS
            }
        }
    }
}

@Keep
enum class NotificationSortOrder(val label: String) {
    NEWEST_FIRST("Newest"),
    OLDEST_FIRST("Oldest"),
    PRIORITY_FIRST("Priority"),
}

@Keep
data class NotificationCallerAccess(
    val uid: String = "",
    val hospitalId: String = "",
    val role: UserRole = UserRole.EMPLOYEE,
    val hrPermissions: HrPermissions = HrPermissions(),
    val hrAccountActive: Boolean = false,
    val employeeId: String? = null,
    val departmentId: String? = null,
    val displayLabel: String = "",
) {
    val isHospitalAdmin: Boolean get() = role == UserRole.HOSPITAL_ADMIN
    val canManageAnnouncements: Boolean
        get() = isHospitalAdmin || (
            role == UserRole.HR_MANAGER &&
                hrAccountActive &&
                (hrPermissions.employeeAnnouncementMgmt || hrPermissions.announcementsMgmt)
            )
    val canDeletePublishedAnnouncements: Boolean get() = false
    val canDeleteDraftOrArchived: Boolean get() = canManageAnnouncements
    val isAdminOrHrRole: Boolean get() = role == UserRole.HOSPITAL_ADMIN || role == UserRole.HR_MANAGER
}

@Keep
@IgnoreExtraProperties
data class AnnouncementReadReceipt(
    @DocumentId val userId: String = "",
    val hospitalId: String = "",
    val announcementId: String = "",
    val employeeId: String = "",
    val readerLabel: String = "",
    val readAtEpochMs: Long = 0L,
    @ServerTimestamp val readAt: Timestamp? = null,
)

@Keep
data class AnnouncementFormInput(
    val editingId: String? = null,
    val title: String = "",
    val body: String = "",
    val category: NotificationCenterCategory = NotificationCenterCategory.GENERAL_ANNOUNCEMENTS,
    val priority: AnnouncementPriority = AnnouncementPriority.NORMAL,
    val audience: AnnouncementAudience = AnnouncementAudience.ALL_EMPLOYEES,
    val targetDepartmentId: String? = null,
    val targetDepartmentName: String? = null,
    val targetEmployeeIds: List<String> = emptyList(),
    val targetUserIds: List<String> = emptyList(),
    val expiryDateIso: String = "",
    val publishNow: Boolean = true,
)

@Keep
data class UnifiedNotificationItem(
    val id: String,
    val sourceId: String,
    val title: String,
    val body: String,
    val category: NotificationCenterCategory,
    val priority: AnnouncementPriority,
    val audience: AnnouncementAudience = AnnouncementAudience.ALL_EMPLOYEES,
    val targetDepartmentName: String? = null,
    val expiryDateIso: String? = null,
    val isAnnouncement: Boolean,
    val read: Boolean,
    val createdAtEpochMs: Long,
    val pendingReadSync: Boolean = false,
) {
    val targetModule: EssModuleKey? get() = category.targetModule
}

sealed class AnnouncementValidationResult {
    data object Valid : AnnouncementValidationResult()
    data class Invalid(val message: String) : AnnouncementValidationResult()
}

object AnnouncementValidator {
    fun validate(
        input: AnnouncementFormInput,
        todayIso: String = LocalDate.now().toString(),
    ): AnnouncementValidationResult {
        val title = input.title.trim()
        val body = input.body.trim()
        if (title.length < NotificationConstants.MIN_TITLE_LENGTH) {
            return AnnouncementValidationResult.Invalid("Title must be at least ${NotificationConstants.MIN_TITLE_LENGTH} characters.")
        }
        if (title.length > NotificationConstants.MAX_TITLE_LENGTH) {
            return AnnouncementValidationResult.Invalid("Title cannot exceed ${NotificationConstants.MAX_TITLE_LENGTH} characters.")
        }
        if (body.length < NotificationConstants.MIN_BODY_LENGTH) {
            return AnnouncementValidationResult.Invalid("Description must be at least ${NotificationConstants.MIN_BODY_LENGTH} characters.")
        }
        if (body.length > NotificationConstants.MAX_BODY_LENGTH) {
            return AnnouncementValidationResult.Invalid("Description cannot exceed ${NotificationConstants.MAX_BODY_LENGTH} characters.")
        }
        if (input.audience == AnnouncementAudience.DEPARTMENT && input.targetDepartmentId.isNullOrBlank()) {
            return AnnouncementValidationResult.Invalid("Please select a target department.")
        }
        if (input.audience == AnnouncementAudience.SELECTED_EMPLOYEES &&
            input.targetEmployeeIds.isEmpty() && input.targetUserIds.isEmpty()
        ) {
            return AnnouncementValidationResult.Invalid("Please select at least one employee.")
        }
        val rawExpiry = input.expiryDateIso.trim()
        if (rawExpiry.isNotBlank()) {
            val expiry = runCatching { LocalDate.parse(rawExpiry) }.getOrNull()
                ?: return AnnouncementValidationResult.Invalid("Expiry date must use YYYY-MM-DD format.")
            val today = runCatching { LocalDate.parse(todayIso) }.getOrElse { LocalDate.now() }
            if (expiry.isBefore(today)) {
                return AnnouncementValidationResult.Invalid("Expiry date cannot be in the past.")
            }
        }
        return AnnouncementValidationResult.Valid
    }
}

object AnnouncementAudienceFilter {
    fun isVisibleToCaller(
        announcement: HospitalAnnouncement,
        access: NotificationCallerAccess,
        todayIso: String = LocalDate.now().toString(),
    ): Boolean {
        if (announcement.hospitalId.isNotBlank() && announcement.hospitalId != access.hospitalId) {
            return false
        }
        if (access.canManageAnnouncements) return true

        val status = AnnouncementStatus.fromRaw(announcement.status, activeFallback = announcement.active)
        if (status != AnnouncementStatus.PUBLISHED || !announcement.active) return false

        val expiryRaw = announcement.expiryDateIso?.trim().orEmpty()
        if (expiryRaw.isNotBlank()) {
            val expiry = runCatching { LocalDate.parse(expiryRaw) }.getOrNull()
            val today = runCatching { LocalDate.parse(todayIso) }.getOrElse { LocalDate.now() }
            if (expiry != null && expiry.isBefore(today)) return false
        }

        return when (AnnouncementAudience.fromRaw(announcement.targetAudience)) {
            AnnouncementAudience.ALL_EMPLOYEES -> true
            AnnouncementAudience.DEPARTMENT -> !access.departmentId.isNullOrBlank() &&
                announcement.targetDepartmentId == access.departmentId
            AnnouncementAudience.SELECTED_EMPLOYEES ->
                (!access.employeeId.isNullOrBlank() && access.employeeId in announcement.targetEmployeeIds) ||
                    (access.uid.isNotBlank() && access.uid in announcement.targetUserIds)
            AnnouncementAudience.ADMIN_HR_ONLY -> access.isAdminOrHrRole
        }
    }
}

object NotificationDeduplicationHelper {
    /** Stable Firestore-safe document ID so repeated workflow events never create duplicates. */
    fun buildStableNotificationId(
        eventKey: String,
        entityId: String,
        recipientUid: String,
    ): String {
        val raw = "ntf_${sanitize(eventKey)}_${sanitize(entityId)}_${sanitize(recipientUid)}"
        return raw.take(60)
    }

    /** Deduplicates merged items by stable `id`, merging `read` monotonically (true wins). */
    fun deduplicateAndMerge(items: List<UnifiedNotificationItem>): List<UnifiedNotificationItem> {
        val map = linkedMapOf<String, UnifiedNotificationItem>()
        for (item in items) {
            val existing = map[item.id]
            if (existing == null) {
                map[item.id] = item
            } else {
                map[item.id] = existing.copy(
                    title = item.title.ifBlank { existing.title },
                    body = item.body.ifBlank { existing.body },
                    read = existing.read || item.read,
                    pendingReadSync = if (existing.read || item.read) {
                        existing.pendingReadSync || item.pendingReadSync
                    } else false,
                    createdAtEpochMs = maxOf(existing.createdAtEpochMs, item.createdAtEpochMs),
                )
            }
        }
        return map.values.toList()
    }

    fun filterAndSort(
        items: List<UnifiedNotificationItem>,
        category: NotificationCenterCategory,
        unreadOnly: Boolean,
        sortOrder: NotificationSortOrder,
    ): List<UnifiedNotificationItem> {
        val filtered = items.filter { item ->
            val matchesRead = !unreadOnly || !item.read
            val matchesCat = category == NotificationCenterCategory.ALL || item.category == category
            matchesRead && matchesCat
        }
        return when (sortOrder) {
            NotificationSortOrder.NEWEST_FIRST ->
                filtered.sortedWith(compareByDescending<UnifiedNotificationItem> { it.createdAtEpochMs }.thenByDescending { it.priority.rank })
            NotificationSortOrder.OLDEST_FIRST ->
                filtered.sortedWith(compareBy<UnifiedNotificationItem> { it.createdAtEpochMs }.thenByDescending { it.priority.rank })
            NotificationSortOrder.PRIORITY_FIRST ->
                filtered.sortedWith(compareByDescending<UnifiedNotificationItem> { it.priority.rank }.thenByDescending { it.createdAtEpochMs })
        }
    }

    private fun sanitize(value: String): String =
        value.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "_").trim('_').ifBlank { "x" }
}
