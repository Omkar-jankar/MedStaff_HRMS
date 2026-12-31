package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.serialization.Serializable

object EssConstants {
    const val NOT_AVAILABLE = "NOT_AVAILABLE"
    const val NOT_CONFIGURED = "NOT_CONFIGURED"
    const val PENDING_BACKEND_VALIDATION = "PENDING_BACKEND_VALIDATION"
    const val PENDING_STORAGE = "PENDING_STORAGE"
    const val CACHE_STALE_THRESHOLD_MS = 15L * 60L * 1000L

    val RESTRICTED_PROFILE_FIELDS = setOf(
        "employeeId",
        "employeeCode",
        "departmentId",
        "designationId",
        "employmentStatus",
        "salaryStructureRef",
        "joiningDateIso",
        "userId",
        "hospitalId",
    )

    val DEFAULT_EDITABLE_FIELDS = listOf(
        EssEditableField.MOBILE.name,
        EssEditableField.EMAIL.name,
        EssEditableField.ADDRESS.name,
        EssEditableField.EMERGENCY_CONTACT.name,
        EssEditableField.PROFILE_PHOTO_META.name,
    )
}

@Keep
enum class EssEditableField(val label: String) {
    MOBILE("Mobile Number"),
    EMAIL("Email"),
    ADDRESS("Address"),
    EMERGENCY_CONTACT("Emergency Contact"),
    PROFILE_PHOTO_META("Profile Photo Metadata"),
}

@Keep
enum class EssModuleKey(val key: String, val defaultLabel: String) {
    MY_PROFILE("MY_PROFILE", "My Profile"),
    ATTENDANCE("ATTENDANCE", "Attendance"),
    LEAVE("LEAVE", "Leave Management"),
    MY_SHIFT("MY_SHIFT", "My Shift"),
    DUTY_ROSTER("DUTY_ROSTER", "Duty Roster"),
    OVERTIME("OVERTIME", "Overtime"),
    OUTDOOR_DUTY("OUTDOOR_DUTY", "Outdoor Duty"),
    SALARY_SLIPS("SALARY_SLIPS", "Salary Slips"),
    LOAN_ADVANCE("LOAN_ADVANCE", "Loan & Advance"),
    DOCUMENTS("DOCUMENTS", "Documents"),
    NOTIFICATIONS("NOTIFICATIONS", "Notifications"),
    RESIGNATION_EXIT("RESIGNATION_EXIT", "Resignation & Exit"),
    HELP_SUPPORT("HELP_SUPPORT", "Help & Support");

    companion object {
        fun fromKey(raw: String?): EssModuleKey? = entries.firstOrNull { it.key == raw }
        fun allKeys(): List<String> = entries.map { it.key }
    }
}

@Keep
enum class EssSummaryCardKey(val key: String, val defaultLabel: String) {
    TODAY_ATTENDANCE("TODAY_ATTENDANCE", "Today's Attendance"),
    MONTHLY_ATTENDANCE("MONTHLY_ATTENDANCE", "Monthly Attendance"),
    LEAVE_BALANCE("LEAVE_BALANCE", "Leave Balance"),
    CURRENT_SHIFT("CURRENT_SHIFT", "Current Shift"),
    PENDING_LEAVE("PENDING_LEAVE", "Pending Leave Requests"),
    UPCOMING_HOLIDAYS("UPCOMING_HOLIDAYS", "Upcoming Holidays"),
    LATEST_SALARY_SLIP("LATEST_SALARY_SLIP", "Latest Salary Slip"),
    LOAN_OUTSTANDING("LOAN_OUTSTANDING", "Loan Outstanding"),
    PENDING_TASKS("PENDING_TASKS", "Pending Tasks"),
    NOTIFICATIONS("NOTIFICATIONS", "Notifications");

    companion object {
        fun fromKey(raw: String?): EssSummaryCardKey? = entries.firstOrNull { it.key == raw }
        fun allKeys(): List<String> = entries.map { it.key }
    }
}

@Keep
enum class EssAuditAction {
    EMPLOYEE_PROFILE_UPDATE_REQUESTED,
    EMPLOYEE_PROFILE_UPDATE_APPROVED,
    EMPLOYEE_PROFILE_UPDATE_REJECTED,
    EMPLOYEE_PROFILE_UPDATE_CANCELLED,
    EMPLOYEE_SUPPORT_REQUEST_CREATED,
    EMPLOYEE_SUPPORT_REQUEST_UPDATED,
    EMPLOYEE_NOTIFICATION_READ,
    EMPLOYEE_DASHBOARD_CONFIG_UPDATED,
    EMPLOYEE_ANNOUNCEMENT_CREATED,
}

@Keep
@IgnoreExtraProperties
data class EssFaqItem(
    val id: String = "",
    val question: String = "",
    val answer: String = "",
    val category: String = "GENERAL",
)

@Keep
@IgnoreExtraProperties
data class EssHelpArticle(
    val id: String = "",
    val title: String = "",
    val summary: String = "",
    val content: String = "",
    val category: String = "GENERAL",
)

@Keep
@IgnoreExtraProperties
data class EssDashboardConfig(
    @DocumentId val id: String = "default",
    val hospitalId: String = "",
    val visibleCards: List<String> = EssSummaryCardKey.allKeys(),
    val cardOrder: List<String> = EssSummaryCardKey.allKeys(),
    val disabledModules: List<String> = emptyList(),
    val announcementsVisible: Boolean = true,
    val editableProfileFields: List<String> = EssConstants.DEFAULT_EDITABLE_FIELDS,
    val requireProfileApproval: Boolean = true,
    val hrContactName: String = "",
    val supportEmail: String = "",
    val supportPhone: String = "",
    val supportHours: String = "",
    val faqs: List<EssFaqItem> = emptyList(),
    val helpArticles: List<EssHelpArticle> = emptyList(),
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ProfileUpdateRequest(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val employeeId: String = "",
    val employeeUserId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val fieldChanges: Map<String, String> = emptyMap(),
    val previousValues: Map<String, String> = emptyMap(),
    val requestedMobileNormalized: String? = null,
    val requestedEmailLower: String? = null,
    val reason: String = "",
    val status: String = "PENDING",
    val reviewRemarks: String = "",
    val reviewedByUid: String? = null,
    val reviewedAt: Timestamp? = null,
    val clientOperationId: String = "",
    val backendValidationStatus: String = EssConstants.PENDING_BACKEND_VALIDATION,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class SupportRequest(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val employeeId: String = "",
    val employeeUserId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val category: String = "HR",
    val subject: String = "",
    val description: String = "",
    val priority: String = "MEDIUM",
    val status: String = "OPEN",
    val assignedDepartment: String = "",
    val responseRemarks: String = "",
    val updatedByUid: String? = null,
    val clientOperationId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class HospitalAnnouncement(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val title: String = "",
    val body: String = "",
    val category: String = "HR_ANNOUNCEMENTS",
    val priority: String = "NORMAL",
    val targetAudience: String = "ALL_EMPLOYEES",
    val targetDepartmentId: String? = null,
    val targetDepartmentName: String? = null,
    val targetEmployeeIds: List<String> = emptyList(),
    val targetUserIds: List<String> = emptyList(),
    val publishAtEpochMs: Long = 0L,
    val expiryDateIso: String? = null,
    val status: String = "PUBLISHED",
    val active: Boolean = true,
    val createdByUid: String = "",
    val createdByLabel: String = "",
    val updatedByUid: String = "",
    val readCount: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun effectiveStatus(): String = when {
        status.isNotBlank() -> status.uppercase()
        active -> "PUBLISHED"
        else -> "ARCHIVED"
    }
    fun effectiveAudience(): String = targetAudience.ifBlank { "ALL_EMPLOYEES" }.uppercase()
}

@Keep
@IgnoreExtraProperties
data class EssAuditEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val actorUid: String = "",
    val action: String = "",
    val entityType: String = "",
    val entityId: String = "",
    val summary: String = "",
    val clientOperationId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

enum class EssNotificationFilter(val key: String, val label: String) {
    ALL("ALL", "All"),
    ATTENDANCE("ATTENDANCE", "Attendance"),
    LEAVE("LEAVE", "Leave"),
    SHIFT("SHIFT", "Shift"),
    OVERTIME("OVERTIME", "Overtime"),
    OUTDOOR_DUTY("OUTDOOR_DUTY", "Outdoor Duty"),
    SALARY("PAYROLL", "Salary"),
    LOAN("LOAN", "Loan"),
    RESIGNATION("RESIGNATION", "Resignation"),
    HR_ANNOUNCEMENTS("HR_ANNOUNCEMENTS", "HR Announcements"),
    GENERAL("SYSTEM", "General"),
}

data class EssNotificationItem(
    val id: String,
    val title: String,
    val body: String,
    val categoryKey: String,
    val categoryLabel: String,
    val isAnnouncement: Boolean,
    val read: Boolean,
    val createdAtEpochMs: Long,
    val targetModule: EssModuleKey?,
)

@Serializable
data class EssDashboardSnapshot(
    val hospitalId: String = "",
    val userId: String = "",
    val employeeId: String = "",
    val employeeCode: String = "",
    val fullName: String = "",
    val departmentName: String = "",
    val designationName: String = "",
    val employmentStatus: String = "",
    val photoStatus: String = "",
    val todayDateIso: String = "",
    val greetingKey: String = "morning",
    val todayAttendanceText: String = EssConstants.NOT_AVAILABLE,
    val todayAttendanceSub: String = "",
    val monthlyAttendanceText: String = EssConstants.NOT_AVAILABLE,
    val monthlyAttendanceSub: String = "",
    val leaveBalanceText: String = EssConstants.NOT_AVAILABLE,
    val leaveBalanceSub: String = "",
    val currentShiftText: String = EssConstants.NOT_AVAILABLE,
    val currentShiftSub: String = "",
    val pendingLeaveText: String = EssConstants.NOT_AVAILABLE,
    val pendingLeaveSub: String = "",
    val upcomingHolidaysText: String = EssConstants.NOT_AVAILABLE,
    val upcomingHolidaysSub: String = "",
    val latestSalarySlipText: String = EssConstants.NOT_AVAILABLE,
    val latestSalarySlipSub: String = "",
    val loanOutstandingText: String = EssConstants.NOT_AVAILABLE,
    val loanOutstandingSub: String = "",
    val pendingTasksText: String = EssConstants.NOT_AVAILABLE,
    val pendingTasksSub: String = "",
    val notificationsText: String = EssConstants.NOT_AVAILABLE,
    val notificationsSub: String = "",
    val pendingTasksCount: Int = 0,
    val unreadNotificationsCount: Int = 0,
    val lastSyncedEpochMs: Long = 0L,
    val isFromCache: Boolean = false,
)

data class EssSearchItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val module: EssModuleKey,
    val keywords: String = "",
)

data class EssProfileUpdateFormInput(
    val mobile: String = "",
    val email: String = "",
    val address: String = "",
    val emergencyContact: String = "",
    val profilePhotoMeta: String = "",
    val reason: String = "",
)

data class EssSupportFormInput(
    val category: String = "HR",
    val subject: String = "",
    val description: String = "",
    val priority: String = "MEDIUM",
)

data class EssSummaryCardData(
    val key: EssSummaryCardKey,
    val title: String,
    val value: String,
    val subtitle: String,
    val isUnavailable: Boolean,
    val targetModule: EssModuleKey,
)
