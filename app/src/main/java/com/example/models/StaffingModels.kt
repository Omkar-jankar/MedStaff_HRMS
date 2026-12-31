package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
enum class ShortageSeverity(val label: String, val sortOrder: Int) {
    CRITICAL("Critical", 0),
    HIGH("High", 1),
    MEDIUM("Medium", 2),
    LOW("Low", 3),
    NO_SHORTAGE("No Shortage", 4);

    companion object {
        fun fromRaw(raw: String?): ShortageSeverity =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NO_SHORTAGE
    }
}

@Keep
enum class ShortageAlertStatus(val label: String) {
    OPEN("Open"),
    RESOLVED("Resolved");

    companion object {
        fun fromRaw(raw: String?): ShortageAlertStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OPEN
    }
}

@Keep
enum class ReplacementApprovalMode(val label: String) {
    ADMIN_ONLY("Hospital Admin Only"),
    HR_THEN_ADMIN("HR then Hospital Admin"),
    HR_ONLY("Authorized HR Only");

    companion object {
        fun fromRaw(raw: String?): ReplacementApprovalMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ADMIN_ONLY
    }
}

@Keep
enum class ReplacementRequestStatus(val label: String) {
    PENDING("Pending"),
    HR_APPROVED("HR Approved"),
    APPROVED("Approved"),
    REJECTED("Rejected"),
    CANCELLED("Cancelled"),
    COMPLETED("Completed"),
    EXECUTION_FAILED("Execution Failed");

    companion object {
        fun fromRaw(raw: String?): ReplacementRequestStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDING
    }
}

@Keep
enum class StaffingNotificationCategory(val label: String) {
    STAFF_SHORTAGE_DETECTED("Staff Shortage Detected"),
    CRITICAL_STAFF_SHORTAGE("Critical Staff Shortage"),
    REPLACEMENT_REQUESTED("Replacement Requested"),
    REPLACEMENT_APPROVAL_REQUIRED("Replacement Approval Required"),
    REPLACEMENT_APPROVED("Replacement Approved"),
    REPLACEMENT_REJECTED("Replacement Rejected"),
    REPLACEMENT_DUTY_ASSIGNED("Replacement Duty Assigned"),
    REPLACEMENT_CANCELLED("Replacement Cancelled"),
}

enum class StaffingWorkspaceTab(val label: String) {
    ALERTS("Alerts"),
    REQUIREMENTS("Requirements"),
    REPLACEMENTS("Replacements"),
    CONFIG("Config"),
}

/**
 * Hospital-Admin configurable severity thresholds (percentage of required staff missing)
 * and replacement approval workflow stored at `/hospitals/{hospitalId}/staffingConfig/default`.
 */
@Keep
@IgnoreExtraProperties
data class HospitalStaffingConfig(
    @DocumentId val id: String = "default",
    val hospitalId: String = "",
    val criticalShortagePercent: Int = 50,
    val highShortagePercent: Int = 30,
    val mediumShortagePercent: Int = 15,
    val lowShortagePercent: Int = 1,
    val approvalMode: String = ReplacementApprovalMode.ADMIN_ONLY.name,
    val requireSeparationOfDuties: Boolean = true,
    val updatedByUid: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedApprovalMode(): ReplacementApprovalMode = ReplacementApprovalMode.fromRaw(approvalMode)
}

/**
 * Minimum staffing requirement stored at `/hospitals/{hospitalId}/staffingRequirements/{requirementId}`.
 * Never hardcodes counts, departments, designations, or shifts.
 */
@Keep
@IgnoreExtraProperties
data class StaffingRequirement(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val departmentId: String = "",
    val departmentName: String = "",
    val designationId: String? = null,
    val designationName: String? = null,
    val shiftId: String = "",
    val shiftCode: String = "",
    val shiftName: String = "",
    val minimumRequiredStaff: Int = 1,
    val effectiveFromIso: String = "",
    val effectiveToIso: String = "",
    val priority: Int = 1,
    val status: String = CalendarEntityStatus.ACTIVE.name,
    val createdByUid: String = "",
    val createdByLabel: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun isActive(): Boolean = CalendarEntityStatus.fromRaw(status) == CalendarEntityStatus.ACTIVE
}

/**
 * Shortage alert stored at `/hospitals/{hospitalId}/staffShortageAlerts/{alertId}`.
 * Historical alerts are resolved, never permanently deleted.
 */
@Keep
@IgnoreExtraProperties
data class StaffShortageAlert(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val requirementId: String = "",
    val departmentId: String = "",
    val departmentName: String = "",
    val designationId: String? = null,
    val designationName: String? = null,
    val shiftId: String = "",
    val shiftCode: String = "",
    val shiftName: String = "",
    val dutyDateIso: String = "",
    val requiredStaff: Int = 0,
    val assignedStaff: Int = 0,
    val shortageCount: Int = 0,
    val severity: String = ShortageSeverity.NO_SHORTAGE.name,
    val status: String = ShortageAlertStatus.OPEN.name,
    val detectedAtIso: String = "",
    val lastErrorNote: String? = null,
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedSeverity(): ShortageSeverity = ShortageSeverity.fromRaw(severity)
    fun parsedStatus(): ShortageAlertStatus = ShortageAlertStatus.fromRaw(status)
    fun isOpen(): Boolean = parsedStatus() == ShortageAlertStatus.OPEN
}

/**
 * Shift replacement request stored at `/hospitals/{hospitalId}/replacementRequests/{requestId}`.
 * Always executes via Phase 12 `ShiftAssignmentRepository` (never bypasses `shiftSlotLocks`).
 */
@Keep
@IgnoreExtraProperties
data class ReplacementRequest(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val shortageAlertId: String? = null,
    val originalAssignmentId: String = "",
    val replacementAssignmentId: String? = null,
    val originalEmployeeId: String = "",
    val originalEmployeeCode: String = "",
    val originalEmployeeName: String = "",
    val originalEmployeeUserId: String = "",
    val replacementEmployeeId: String = "",
    val replacementEmployeeCode: String = "",
    val replacementEmployeeName: String = "",
    val replacementEmployeeUserId: String = "",
    val departmentId: String? = null,
    val departmentName: String? = null,
    val shiftId: String = "",
    val shiftCode: String = "",
    val shiftName: String = "",
    val dutyDateIso: String = "",
    val linkedRosterId: String? = null,
    val linkedRosterEntryId: String? = null,
    val replacementReason: String = "",
    val conflictWarningSummary: String? = null,
    val leaveAvailability: String = LeaveAvailabilityStatus.NOT_VERIFIED,
    val status: String = ReplacementRequestStatus.PENDING.name,
    val requestedByUid: String = "",
    val requestedByLabel: String = "",
    val hrApprovedByUid: String? = null,
    val hrApprovedByLabel: String? = null,
    val approvedByUid: String? = null,
    val approvedByLabel: String? = null,
    val approvedAt: Timestamp? = null,
    val rejectionReason: String? = null,
    val executionError: String? = null,
    val updatedByUid: String = "",
    @ServerTimestamp val requestedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): ReplacementRequestStatus = ReplacementRequestStatus.fromRaw(status)
    fun isTerminal(): Boolean = parsedStatus() in setOf(
        ReplacementRequestStatus.REJECTED,
        ReplacementRequestStatus.CANCELLED,
        ReplacementRequestStatus.COMPLETED,
    )
}

@Keep
@IgnoreExtraProperties
data class ReplacementHistoryEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val requestId: String = "",
    val action: String = "",
    val previousStatus: String = "",
    val newStatus: String = "",
    val reason: String? = null,
    val actorUid: String = "",
    val actorRole: String = "",
    val actorLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

/** Non-PII hospital-level aggregate counts readable by Super Admin. */
@Keep
@IgnoreExtraProperties
data class StaffingAggregateStats(
    val totalRequirements: Int = 0,
    val totalOpenAlerts: Int = 0,
    val criticalAlerts: Int = 0,
    val highAlerts: Int = 0,
    val resolvedAlerts: Int = 0,
    val pendingReplacements: Int = 0,
    val completedReplacements: Int = 0,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class ReplacementCandidateEvaluation(
    val employee: Employee,
    val eligible: Boolean,
    val blockingReason: String? = null,
    val conflictWarning: String? = null,
    val leaveAvailability: String = LeaveAvailabilityStatus.NOT_VERIFIED,
)

data class StaffingRequirementFormInput(
    val departmentId: String = "",
    val designationId: String? = null,
    val shiftId: String = "",
    val minimumRequiredStaff: Int = 1,
    val effectiveFromIso: String = "",
    val effectiveToIso: String = "",
    val priority: Int = 1,
)

data class ReplacementRequestFormInput(
    val shortageAlertId: String? = null,
    val originalAssignmentId: String = "",
    val replacementEmployeeId: String = "",
    val reason: String = "",
    val linkedRosterId: String? = null,
    val linkedRosterEntryId: String? = null,
)

data class StaffingAlertFilter(
    val departmentId: String? = null,
    val shiftId: String? = null,
    val dateIso: String = "",
    val severity: ShortageSeverity? = null,
    val status: ShortageAlertStatus? = null,
)

data class StaffingDashboardSummary(
    val totalAlerts: Int = 0,
    val criticalAlerts: Int = 0,
    val highAlerts: Int = 0,
    val resolvedAlerts: Int = 0,
    val pendingReplacements: Int = 0,
    val byDepartment: Map<String, Int> = emptyMap(),
    val byShift: Map<String, Int> = emptyMap(),
    val byDate: Map<String, Int> = emptyMap(),
)
