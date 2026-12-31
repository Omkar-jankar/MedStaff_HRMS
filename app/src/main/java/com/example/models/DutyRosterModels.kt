package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
enum class DutyRosterStatus(val label: String) {
    DRAFT("Draft"),
    PUBLISHED("Published"),
    ARCHIVED("Archived");

    companion object {
        fun fromRaw(raw: String?): DutyRosterStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DRAFT
    }
}

@Keep
enum class DutyEntryStatus(val label: String) {
    SCHEDULED("Scheduled"),
    CANCELLED("Cancelled"),
    COMPLETED("Completed");

    companion object {
        fun fromRaw(raw: String?): DutyEntryStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SCHEDULED
    }
}

@Keep
enum class DutyConflictType(val label: String) {
    NONE("None"),
    WEEKLY_OFF("Weekly Off"),
    NATIONAL_HOLIDAY("National Holiday"),
    FESTIVAL_HOLIDAY("Festival Holiday"),
    HOSPITAL_HOLIDAY("Hospital Holiday"),
    OPTIONAL_HOLIDAY("Optional Holiday"),
    CUSTOM_HOLIDAY("Custom Holiday"),
    EMPLOYEE_HOLIDAY("Employee Holiday"),
    MULTIPLE("Holiday & Weekly Off");

    companion object {
        fun fromRaw(raw: String?): DutyConflictType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NONE
    }
}

@Keep
enum class ConflictReviewDecision(val label: String) {
    NONE("No Conflict"),
    PENDING_REVIEW("Pending Review"),
    APPROVED_EXCEPTION("Approved Exception"),
    REJECTED("Rejected");

    companion object {
        fun fromRaw(raw: String?): ConflictReviewDecision =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NONE
    }
}

@Keep
enum class DutyRosterNotificationCategory(val label: String) {
    DUTY_ROSTER_PUBLISHED("Monthly Duty Roster Published"),
    DUTY_ASSIGNED("Duty Assigned"),
    DUTY_CHANGED("Duty Changed"),
    DUTY_CANCELLED("Duty Cancelled"),
    UPCOMING_DUTY("Upcoming Duty"),
    DUTY_ROSTER_REVISED("Roster Revised"),
}

enum class DutyRosterCalendarMode(val label: String) {
    MONTHLY("Monthly"),
    WEEKLY("Weekly"),
    DAILY("Daily"),
    EMPLOYEE("Employee"),
    DEPARTMENT("Department"),
    SHIFT("Shift"),
}

enum class RosterWorkspaceTab(val label: String) {
    ROSTERS("Rosters"),
    CALENDAR("Calendar"),
    CONFLICTS("Conflicts"),
    STATS("Stats"),
}

/**
 * Staff availability marker for leave integration.
 * Because Leave Management is not yet implemented, leave availability is never assumed —
 * it is explicitly reported as NOT_VERIFIED.
 */
object LeaveAvailabilityStatus {
    const val NOT_VERIFIED = "NOT_VERIFIED"
}

/**
 * Hospital-scoped Monthly Duty Roster header stored at:
 * `/hospitals/{hospitalId}/dutyRosters/{rosterId}`.
 *
 * Never permanently deleted — published rosters are protected and revised via versioned
 * history or transitioned to ARCHIVED.
 */
@Keep
@IgnoreExtraProperties
data class DutyRoster(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val departmentId: String? = null,
    val departmentName: String = "All Departments",
    val rosterMonth: Int = 1, // 1..12
    val rosterYear: Int = 2027,
    val name: String = "",
    val status: String = DutyRosterStatus.DRAFT.name,
    val revision: Int = 1,
    val notes: String = "",
    val entryCount: Int = 0,
    val scheduledEmployeeCount: Int = 0,
    val pendingConflictCount: Int = 0,
    val createdByUid: String = "",
    val createdByLabel: String = "",
    val publishedByUid: String? = null,
    val publishedByLabel: String? = null,
    val publishedAt: Timestamp? = null,
    val lastRevisedReason: String? = null,
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): DutyRosterStatus = DutyRosterStatus.fromRaw(status)
    fun isDraft(): Boolean = parsedStatus() == DutyRosterStatus.DRAFT
    fun isPublished(): Boolean = parsedStatus() == DutyRosterStatus.PUBLISHED
    fun isArchived(): Boolean = parsedStatus() == DutyRosterStatus.ARCHIVED
    fun periodKey(): String = "%04d-%02d".format(java.util.Locale.US, rosterYear, rosterMonth)
}

/**
 * Duty roster entry linking to an existing Phase 12 `ShiftAssignment` record via [assignmentId].
 * Stored at `/hospitals/{hospitalId}/dutyRosters/{rosterId}/entries/{entryId}`.
 * Avoids duplicating assignment ownership; actual scheduling/cancellation always executes
 * through `ShiftAssignmentRepository` and Phase 12 `shiftSlotLocks`.
 */
@Keep
@IgnoreExtraProperties
data class DutyRosterEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val rosterId: String = "",
    val assignmentId: String = "",
    val employeeId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val employeeUserId: String = "",
    val departmentId: String? = null,
    val departmentName: String? = null,
    val designationId: String? = null,
    val designationName: String? = null,
    val shiftId: String = "",
    val shiftCode: String = "",
    val shiftName: String = "",
    val shiftType: String = ShiftType.CUSTOM.name,
    val dutyDateIso: String = "",
    val startTimeLocal: String = "",
    val endTimeLocal: String = "",
    val overnight: Boolean = false,
    val breakDurationMinutes: Int = 0,
    val dutyStatus: String = DutyEntryStatus.SCHEDULED.name,
    val rosterStatusSnapshot: String = DutyRosterStatus.DRAFT.name,
    val leaveAvailability: String = LeaveAvailabilityStatus.NOT_VERIFIED,
    val conflictType: String = DutyConflictType.NONE.name,
    val conflictDetails: String? = null,
    val conflictReviewDecision: String = ConflictReviewDecision.NONE.name,
    val conflictReviewedByUid: String? = null,
    val conflictReviewedByLabel: String? = null,
    val conflictReviewReason: String? = null,
    val conflictReviewedAt: Timestamp? = null,
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): DutyEntryStatus = DutyEntryStatus.fromRaw(dutyStatus)
    fun parsedConflictType(): DutyConflictType = DutyConflictType.fromRaw(conflictType)
    fun parsedReviewDecision(): ConflictReviewDecision = ConflictReviewDecision.fromRaw(conflictReviewDecision)
    fun isScheduled(): Boolean = parsedStatus() == DutyEntryStatus.SCHEDULED
    fun hasConflict(): Boolean = parsedConflictType() != DutyConflictType.NONE
    fun isPendingConflictReview(): Boolean =
        isScheduled() && hasConflict() && parsedReviewDecision() == ConflictReviewDecision.PENDING_REVIEW
}

/**
 * Immutable append-only audit history stored at:
 * `/hospitals/{hospitalId}/dutyRosters/{rosterId}/history/{historyId}`.
 */
@Keep
@IgnoreExtraProperties
data class DutyRosterHistoryEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val rosterId: String = "",
    val action: String = "",
    val revision: Int = 1,
    val previousSummary: String = "",
    val newSummary: String = "",
    val reason: String? = null,
    val actorUid: String = "",
    val actorRole: String = "",
    val actorLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

/**
 * Non-PII hospital-level aggregate statistics stored at:
 * `/hospitals/{hospitalId}/dutyRosterStats/current` for Super Admin visibility.
 */
@Keep
@IgnoreExtraProperties
data class DutyRosterAggregateStats(
    val totalRosters: Int = 0,
    val draftRosters: Int = 0,
    val publishedRosters: Int = 0,
    val archivedRosters: Int = 0,
    val totalDutyAssignments: Int = 0,
    val totalEmployeesScheduled: Int = 0,
    val pendingConflictReviews: Int = 0,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class DutyRosterFormInput(
    val name: String = "",
    val departmentId: String? = null,
    val rosterMonth: Int = 1,
    val rosterYear: Int = 2027,
    val notes: String = "",
    val reason: String = "",
)

data class DutyEntryFormInput(
    val employeeId: String = "",
    val shiftId: String = "",
    val dutyDateIso: String = "",
    val notes: String = "",
    val confirmConflictException: Boolean = false,
    val conflictExceptionReason: String = "",
)

data class BulkDutyPreviewItem(
    val employeeId: String,
    val employeeCode: String,
    val employeeName: String,
    val departmentId: String?,
    val departmentName: String?,
    val dutyDateIso: String,
    val valid: Boolean,
    val errorReason: String? = null,
    val conflictType: DutyConflictType = DutyConflictType.NONE,
    val conflictDetails: String? = null,
    val leaveAvailability: String = LeaveAvailabilityStatus.NOT_VERIFIED,
)

data class BulkDutyExecutionItem(
    val employeeId: String,
    val employeeCode: String,
    val employeeName: String,
    val dutyDateIso: String,
    val success: Boolean,
    val assignmentId: String? = null,
    val message: String,
)

data class BulkDutyExecutionResult(
    val items: List<BulkDutyExecutionItem> = emptyList(),
) {
    val successCount: Int get() = items.count { it.success }
    val failureCount: Int get() = items.count { !it.success }
}

data class DutyRosterFilter(
    val month: Int = 1,
    val year: Int = 2027,
    val departmentId: String? = null,
    val designationId: String? = null,
    val employeeId: String? = null,
    val shiftId: String? = null,
    val entryStatus: DutyEntryStatus? = null,
    val rosterStatus: DutyRosterStatus? = null,
    val searchQuery: String = "",
)

data class DutyRosterStatsSummary(
    val totalEmployeesScheduled: Int = 0,
    val totalDutyAssignments: Int = 0,
    val unassignedDutySlots: Int = 0,
    val deptCounts: Map<String, Int> = emptyMap(),
    val shiftCounts: Map<String, Int> = emptyMap(),
    val publicationStatusLabel: String = "No Roster",
    val pendingConflictReviews: Int = 0,
)

data class DutyPublishValidationSummary(
    val canPublish: Boolean = false,
    val totalEntries: Int = 0,
    val activeEntries: Int = 0,
    val pendingConflicts: Int = 0,
    val approvedExceptions: Int = 0,
    val affectedEmployeeCount: Int = 0,
    val missingAssignmentRefs: Int = 0,
    val blockingReason: String? = null,
)

data class EmployeeDutyRosterSummary(
    val todayDuties: List<DutyRosterEntry> = emptyList(),
    val upcomingDuties: List<DutyRosterEntry> = emptyList(),
    val weeklyDuties: List<DutyRosterEntry> = emptyList(),
    val monthlyDuties: List<DutyRosterEntry> = emptyList(),
    val publishedHistory: List<DutyRoster> = emptyList(),
)
