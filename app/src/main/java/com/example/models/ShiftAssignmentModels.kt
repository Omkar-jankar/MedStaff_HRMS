package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
enum class ShiftAssignmentType(val label: String) {
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly");

    companion object {
        fun fromRaw(raw: String?): ShiftAssignmentType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DAILY
    }
}

@Keep
enum class ShiftAssignmentStatus(val label: String) {
    ACTIVE("Active"),
    CANCELLED("Cancelled"),
    COMPLETED("Completed");

    companion object {
        fun fromRaw(raw: String?): ShiftAssignmentStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ACTIVE
    }
}

@Keep
enum class ShiftNotificationCategory(val label: String) {
    SHIFT_ASSIGNED("New Shift Assignment"),
    SHIFT_TIMING_CHANGED("Shift Timing Changed"),
    SHIFT_REASSIGNED("Shift Reassigned"),
    SHIFT_CANCELLED("Shift Cancelled"),
    UPCOMING_SHIFT("Upcoming Shift");
}

enum class ShiftCalendarViewMode(val label: String) {
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
}

enum class ShiftScheduleGrouping(val label: String) {
    EMPLOYEE("Employee"),
    DEPARTMENT("Department"),
    SHIFT("Shift"),
}

/**
 * Flexible shift assignment stored at:
 * `/hospitals/{hospitalId}/shiftAssignments/{assignmentId}`.
 *
 * Snapshots Phase 11 Shift timing/break metadata at assignment time so historical
 * schedules remain accurate even if the shift template is later edited or deactivated.
 * Permanent deletion is forbidden — use status CANCELLED instead.
 */
@Keep
@IgnoreExtraProperties
data class ShiftAssignment(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val employeeId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val employeeUserId: String = "",
    val departmentId: String? = null,
    val departmentName: String? = null,
    val shiftId: String = "",
    val shiftName: String = "",
    val shiftCode: String = "",
    val shiftType: String = ShiftType.CUSTOM.name,
    val startTimeLocal: String = "",
    val endTimeLocal: String = "",
    val hospitalTimezone: String = "Asia/Kolkata",
    val overnight: Boolean = false,
    val grossDurationMinutes: Int = 0,
    val breakDurationMinutes: Int = 0,
    val paidBreakMinutes: Int = 0,
    val unpaidBreakMinutes: Int = 0,
    val netWorkingMinutes: Int = 0,
    val breaks: List<ShiftBreakEntry> = emptyList(),
    val startDateIso: String = "",
    val endDateIso: String = "",
    val assignmentType: String = ShiftAssignmentType.DAILY.name,
    val status: String = ShiftAssignmentStatus.ACTIVE.name,
    val notes: String = "",
    val assignedByUid: String = "",
    val assignedByLabel: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedType(): ShiftAssignmentType = ShiftAssignmentType.fromRaw(assignmentType)
    fun parsedStatus(): ShiftAssignmentStatus = ShiftAssignmentStatus.fromRaw(status)
    fun isActive(): Boolean = parsedStatus() == ShiftAssignmentStatus.ACTIVE
    fun isSingleDay(): Boolean = startDateIso == endDateIso
}

/**
 * Immutable append-only history entry stored at:
 * `/hospitals/{hospitalId}/shiftAssignments/{assignmentId}/history/{historyId}`.
 */
@Keep
@IgnoreExtraProperties
data class ShiftAssignmentHistoryEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val assignmentId: String = "",
    val employeeId: String = "",
    val employeeUserId: String = "",
    val action: String = "",
    val previousShiftSummary: String = "",
    val newShiftSummary: String = "",
    val reason: String? = null,
    val actorUid: String = "",
    val actorRole: String = "",
    val actorLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

/**
 * Non-PII hospital-level shift assignment aggregates stored at:
 * `/hospitals/{hospitalId}/shiftAssignmentStats/current` for Super Admin visibility.
 */
@Keep
@IgnoreExtraProperties
data class ShiftAssignmentAggregateStats(
    val totalAssignments: Int = 0,
    val activeAssignments: Int = 0,
    val cancelledAssignments: Int = 0,
    val completedAssignments: Int = 0,
    val employeesScheduled: Int = 0,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class ShiftAssignmentFormInput(
    val employeeId: String = "",
    val shiftId: String = "",
    val startDateIso: String = "",
    val endDateIso: String = "",
    val assignmentType: ShiftAssignmentType = ShiftAssignmentType.DAILY,
    val notes: String = "",
    val reason: String = "",
)

data class BulkAssignmentItemResult(
    val employeeId: String,
    val employeeCode: String,
    val employeeName: String,
    val success: Boolean,
    val assignmentId: String? = null,
    val message: String,
)

data class BulkAssignmentResult(
    val items: List<BulkAssignmentItemResult> = emptyList(),
) {
    val successCount: Int get() = items.count { it.success }
    val failureCount: Int get() = items.count { !it.success }
}

data class ShiftAssignmentFilter(
    val searchQuery: String = "",
    val departmentId: String? = null,
    val shiftId: String? = null,
    val employeeId: String? = null,
    val status: ShiftAssignmentStatus? = null,
)

data class EmployeeShiftScheduleSummary(
    val todayAssignments: List<ShiftAssignment> = emptyList(),
    val upcomingAssignments: List<ShiftAssignment> = emptyList(),
    val weeklyAssignments: List<ShiftAssignment> = emptyList(),
    val monthlyAssignments: List<ShiftAssignment> = emptyList(),
    val historyAssignments: List<ShiftAssignment> = emptyList(),
)
