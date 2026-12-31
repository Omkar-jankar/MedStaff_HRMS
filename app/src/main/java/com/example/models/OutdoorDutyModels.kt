package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
enum class OutdoorDutyApprovalMode(val label: String) {
    HR_THEN_ADMIN("HR Verify, then Admin Approve"),
    ADMIN_ONLY("Hospital Admin Only"),
    HR_ONLY("HR Only (with permission)");

    companion object {
        fun fromRaw(raw: String?): OutdoorDutyApprovalMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: HR_THEN_ADMIN
    }
}

@Keep
enum class OutdoorDutyWorkflowStatus(val label: String) {
    DRAFT("Draft"),
    PENDING("Pending"), // Phase 16 legacy compatibility
    PENDING_HR_VERIFICATION("Pending HR Verification"),
    PENDING_ADMIN_APPROVAL("Pending Admin Approval"),
    APPROVED("Approved"),
    IN_PROGRESS("In Progress"),
    COMPLETED("Completed"),
    REJECTED("Rejected"),
    CANCELLED("Cancelled"),
    FAILED("Failed"),
    PENDING_BACKEND_VALIDATION("Pending Backend Validation");

    companion object {
        fun fromRaw(raw: String?): OutdoorDutyWorkflowStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDING
    }
}

@Keep
enum class OutdoorDutyCompletionStatus(val label: String) {
    NOT_STARTED("Not Started"),
    IN_PROGRESS("In Progress"),
    COMPLETED("Completed"),
    INCOMPLETE("Incomplete (Missing End Duty)"),
    FAILED("Validation Failed");

    companion object {
        fun fromRaw(raw: String?): OutdoorDutyCompletionStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NOT_STARTED
    }
}

@Keep
enum class OutdoorDutyAttendanceRule(val label: String) {
    LINK_ONLY_NO_DOUBLE_COUNT("Link Only (No Double Count)"),
    COUNT_AS_OUTDOOR_DUTY_ON_COMPLETION("Mark Outdoor Duty on Completion"),
    MANUAL_ADMIN_REVIEW("Require Manual Admin Review");

    companion object {
        fun fromRaw(raw: String?): OutdoorDutyAttendanceRule =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: LINK_ONLY_NO_DOUBLE_COUNT
    }
}

@Keep
enum class OutdoorDutyOtRule(val label: String) {
    NOT_ELIGIBLE("Not Eligible for OT"),
    SEPARATE_APPROVED_OT_ONLY("Separate Approved OT Request Only");

    companion object {
        fun fromRaw(raw: String?): OutdoorDutyOtRule =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SEPARATE_APPROVED_OT_ONLY
    }
}

@Keep
enum class OutdoorDutyEvidenceType(val label: String) {
    REQUEST("Request Submission"),
    START_DUTY("Start Duty Check-In"),
    END_DUTY("End Duty Check-Out");

    companion object {
        fun fromRaw(raw: String?): OutdoorDutyEvidenceType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: REQUEST
    }
}

@Keep
enum class OutdoorDutyAuditEventType {
    OUTDOOR_DUTY_POLICY_CREATED,
    OUTDOOR_DUTY_POLICY_UPDATED,
    OUTDOOR_DUTY_REQUESTED,
    OUTDOOR_DUTY_VERIFIED,
    OUTDOOR_DUTY_APPROVED,
    OUTDOOR_DUTY_REJECTED,
    OUTDOOR_DUTY_CANCELLED,
    OUTDOOR_DUTY_STARTED,
    OUTDOOR_DUTY_COMPLETED,
    OUTDOOR_DUTY_VALIDATION_FAILED,
}

@Keep
enum class OutdoorDutyNotificationCategory {
    OD_SUBMITTED,
    OD_VERIFIED,
    OD_APPROVED,
    OD_REJECTED,
    OD_CANCELLED,
    OD_STARTED,
    OD_COMPLETED,
    OD_INCOMPLETE_ALERT,
    OD_VALIDATION_FAILED,
}

enum class OutdoorDutyEmployeeTab {
    DASHBOARD,
    NEW_REQUEST,
    APPROVED,
    ACTIVE_DUTY,
    HISTORY,
}

enum class OutdoorDutyWorkspaceTab {
    REQUESTS,
    POLICY,
    REPORTS,
    AUDIT,
}

enum class OutdoorDutyReportType(val label: String) {
    EMPLOYEE_WISE("Employee-wise Outdoor Duty"),
    DEPARTMENT_WISE("Department-wise Outdoor Duty"),
    MONTHLY_SUMMARY("Monthly Outdoor Duty"),
    DESTINATION_WISE("Destination-wise Summary"),
    APPROVED_VS_REJECTED("Approved vs Rejected"),
    COMPLETED_VS_INCOMPLETE("Completed vs Incomplete"),
    GPS_VALIDATION_FAILURES("GPS Validation Failures"),
    ATTENDANCE_LINKAGE("Attendance Linkage Report"),
    DURATION_REPORT("Outdoor Duty Duration"),
}

/**
 * Hospital-scoped Outdoor Duty Policy stored at:
 * `/hospitals/{hospitalId}/outdoorDutyConfig/default`.
 * Zero hardcoded hospital coordinates, limits, or approval defaults.
 */
@Keep
@IgnoreExtraProperties
data class OutdoorDutyPolicyConfig(
    @DocumentId val id: String = "default",
    val hospitalId: String = "",
    val policyName: String = "",
    val enabled: Boolean = true,
    val status: String = "ACTIVE",
    val version: Int = 1,
    val applicableDepartmentIds: List<String> = emptyList(), // empty = all
    val applicableDesignationIds: List<String> = emptyList(), // empty = all
    val applicableEmploymentTypes: List<String> = emptyList(), // empty = all
    val minNoticeHours: Int = 0,
    val maxDurationMinutes: Int = 720,
    val maxDaysPerMonth: Int = 10,
    val allowAdvanceRequests: Boolean = true,
    val allowEmergencyRequests: Boolean = true,
    val allowBackdatedRequests: Boolean = false,
    val maxBackdatedDays: Int = 3,
    val approvalMode: String = OutdoorDutyApprovalMode.HR_THEN_ADMIN.name,
    val requireSeparationOfDuties: Boolean = true,
    val requireGpsValidation: Boolean = true,
    val requireLiveSelfie: Boolean = true,
    val requireStartLocationValidation: Boolean = true,
    val requireEndLocationValidation: Boolean = true,
    val allowedDestinationDeviationMeters: Int = 500,
    val maxAccuracyMeters: Int = 100,
    val maxLocationAgeSeconds: Int = 60,
    val blockMockLocations: Boolean = true,
    val attendanceRule: String = OutdoorDutyAttendanceRule.LINK_ONLY_NO_DOUBLE_COUNT.name,
    val otEligibilityRule: String = OutdoorDutyOtRule.SEPARATE_APPROVED_OT_ONLY.name,
    val requireSupportingDocument: Boolean = false,
    val allowEmployeeCancelPending: Boolean = true,
    val effectiveFromIso: String = "",
    val effectiveToIso: String = "",
    val updatedByUid: String = "",
    val updatedByLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedApprovalMode(): OutdoorDutyApprovalMode = OutdoorDutyApprovalMode.fromRaw(approvalMode)
    fun parsedAttendanceRule(): OutdoorDutyAttendanceRule = OutdoorDutyAttendanceRule.fromRaw(attendanceRule)
    fun parsedOtRule(): OutdoorDutyOtRule = OutdoorDutyOtRule.fromRaw(otEligibilityRule)
    fun isActive(): Boolean = enabled && status.equals("ACTIVE", ignoreCase = true)
}

/**
 * Immutable GPS + Selfie metadata evidence record stored at:
 * `/hospitals/{hospitalId}/outdoorDutyEvidence/{evidenceId}`.
 * Selfie binary is never uploaded to Firebase Storage on Spark Free -> `PENDING_STORAGE`.
 */
@Keep
@IgnoreExtraProperties
data class OutdoorDutyEvidenceRecord(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val requestId: String = "",
    val employeeId: String = "",
    val employeeUserId: String = "",
    val evidenceType: String = OutdoorDutyEvidenceType.START_DUTY.name,
    val capturedDateIso: String = "",
    val capturedLocalTime: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val accuracyMeters: Double = 0.0,
    val distanceFromExpectedMeters: Double? = null,
    val distanceFromHospitalMeters: Double? = null,
    val locationAgeSeconds: Long = 0L,
    val mockLocationDetected: Boolean = false,
    val selfieStatus: String = SelfieUploadStatus.PENDING_STORAGE.name,
    val selfieLivenessStatus: String = "NOT_CONFIGURED",
    val validationStatus: String = AttendanceValidationStatus.PENDING_BACKEND_VALIDATION.name,
    val riskFlags: List<String> = emptyList(),
    val failureReason: String? = null,
    val clientOperationId: String = "",
    @ServerTimestamp val capturedAt: Timestamp? = null,
)

/**
 * Immutable workflow history entry stored at:
 * `/hospitals/{hospitalId}/outdoorDutyRequests/{requestId}/history/{historyId}`.
 */
@Keep
@IgnoreExtraProperties
data class OutdoorDutyHistoryEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val requestId: String = "",
    val fromStatus: String = "",
    val toStatus: String = "",
    val action: String = "",
    val actorUid: String = "",
    val actorRole: String = "",
    val actorLabel: String = "",
    val remarks: String = "",
    val clientOperationId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

/**
 * Immutable append-only audit entry stored at:
 * `/hospitals/{hospitalId}/outdoorDutyAudit/{auditId}`.
 */
@Keep
@IgnoreExtraProperties
data class OutdoorDutyAuditEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val actorUid: String = "",
    val actorRole: String = "",
    val actorLabel: String = "",
    val action: String = "",
    val entityType: String = "",
    val entityId: String = "",
    val summary: String = "",
    val clientOperationId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

/**
 * Non-PII hospital-level aggregate stats stored at:
 * `/hospitals/{hospitalId}/outdoorDutyStats/current` for Super Admin visibility.
 */
@Keep
@IgnoreExtraProperties
data class OutdoorDutyAggregateStats(
    val totalRequests: Int = 0,
    val pendingHrVerification: Int = 0,
    val pendingAdminApproval: Int = 0,
    val approvedDuties: Int = 0,
    val activeDuties: Int = 0,
    val completedDuties: Int = 0,
    val incompleteDuties: Int = 0,
    val rejectedRequests: Int = 0,
    val policyEnabled: Boolean = false,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class OutdoorDutyPolicyFormInput(
    val policyName: String = "",
    val enabled: Boolean = true,
    val status: String = "ACTIVE",
    val applicableDepartmentIds: Set<String> = emptySet(),
    val applicableDesignationIds: Set<String> = emptySet(),
    val applicableEmploymentTypes: Set<String> = emptySet(),
    val minNoticeHoursText: String = "0",
    val maxDurationMinutesText: String = "720",
    val maxDaysPerMonthText: String = "10",
    val allowAdvanceRequests: Boolean = true,
    val allowEmergencyRequests: Boolean = true,
    val allowBackdatedRequests: Boolean = false,
    val maxBackdatedDaysText: String = "3",
    val approvalMode: OutdoorDutyApprovalMode = OutdoorDutyApprovalMode.HR_THEN_ADMIN,
    val requireSeparationOfDuties: Boolean = true,
    val requireGpsValidation: Boolean = true,
    val requireLiveSelfie: Boolean = true,
    val requireStartLocationValidation: Boolean = true,
    val requireEndLocationValidation: Boolean = true,
    val allowedDestinationDeviationMetersText: String = "500",
    val maxAccuracyMetersText: String = "100",
    val maxLocationAgeSecondsText: String = "60",
    val blockMockLocations: Boolean = true,
    val attendanceRule: OutdoorDutyAttendanceRule = OutdoorDutyAttendanceRule.LINK_ONLY_NO_DOUBLE_COUNT,
    val otEligibilityRule: OutdoorDutyOtRule = OutdoorDutyOtRule.SEPARATE_APPROVED_OT_ONLY,
    val requireSupportingDocument: Boolean = false,
    val allowEmployeeCancelPending: Boolean = true,
    val effectiveFromIso: String = "",
    val effectiveToIso: String = "",
)

data class OutdoorDutyRequestFormInput(
    val dutyDateIso: String = "",
    val endDateIso: String = "",
    val plannedStartLocal: String = "09:00",
    val plannedEndLocal: String = "17:00",
    val destination: String = "",
    val destinationAddress: String = "",
    val purpose: String = "",
    val workDescription: String = "",
    val contactPerson: String = "",
    val contactPhone: String = "",
    val expectedLatitudeText: String = "",
    val expectedLongitudeText: String = "",
    val isEmergency: Boolean = false,
    val emergencyReason: String = "",
    val supportingDocName: String? = null,
    val supportingDocMimeType: String? = null,
    val supportingDocSizeBytes: Long? = null,
)

data class OutdoorDutyDashboardFilter(
    val searchQuery: String = "",
    val departmentId: String? = null,
    val designationId: String? = null,
    val statusFilter: String? = null,
    val fromDateIso: String = "",
    val toDateIso: String = "",
)

data class OutdoorDutyMetrics(
    val totalRequests: Int = 0,
    val pendingHrVerification: Int = 0,
    val pendingAdminApproval: Int = 0,
    val approvedDuties: Int = 0,
    val activeDuties: Int = 0,
    val completedDuties: Int = 0,
    val incompleteDuties: Int = 0,
    val rejectedRequests: Int = 0,
)

data class OutdoorDutyReportRow(
    val key: String,
    val primaryLabel: String,
    val secondaryLabel: String = "",
    val metricA: String = "",
    val metricB: String = "",
    val statusLabel: String = "",
)

data class OutdoorDutyImpactAssessment(
    val hasLeaveConflict: Boolean = false,
    val leaveConflictNote: String? = null,
    val hasWeeklyOffConflict: Boolean = false,
    val hasHolidayConflict: Boolean = false,
    val holidayConflictName: String? = null,
    val rosterConflictWarning: String? = null,
    val shortageImpactWarning: String? = null,
    val shiftId: String? = null,
    val shiftName: String? = null,
) {
    fun hasAnyWarning(): Boolean =
        hasLeaveConflict || hasWeeklyOffConflict || hasHolidayConflict ||
            !rosterConflictWarning.isNullOrBlank() || !shortageImpactWarning.isNullOrBlank()
}
