package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
enum class AttendanceRecordStatus(val label: String) {
    PRESENT("Present"),
    LATE("Late"),
    HALF_DAY("Half Day"),
    ABSENT("Absent"),
    PENDING_VALIDATION("Pending Validation"),
    REJECTED("Rejected"),
    INCOMPLETE("Incomplete");

    companion object {
        fun fromRaw(raw: String?): AttendanceRecordStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDING_VALIDATION
    }
}

@Keep
enum class AttendanceValidationStatus(val label: String) {
    PENDING_BACKEND_VALIDATION("Pending Backend Validation"),
    VALIDATED_BY_ADMIN("Validated by Admin/HR"),
    REJECTED("Rejected");

    companion object {
        fun fromRaw(raw: String?): AttendanceValidationStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDING_BACKEND_VALIDATION
    }
}

@Keep
enum class SelfieUploadStatus(val label: String) {
    NONE("None"),
    PENDING_STORAGE("PENDING_STORAGE"),
    REJECTED("Rejected");

    companion object {
        fun fromRaw(raw: String?): SelfieUploadStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NONE
    }
}

@Keep
enum class AttendanceLocationStatus(val label: String) {
    ACTIVE("Active"),
    INACTIVE("Inactive");

    companion object {
        fun fromRaw(raw: String?): AttendanceLocationStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: INACTIVE
    }
}

@Keep
enum class OutdoorDutyStatus(val label: String) {
    PENDING("Pending"),
    APPROVED("Approved"),
    REJECTED("Rejected"),
    CANCELLED("Cancelled");

    companion object {
        fun fromRaw(raw: String?): OutdoorDutyStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDING
    }
}

@Keep
enum class AttendanceNotificationCategory(val label: String) {
    ATTENDANCE_VALIDATED("Attendance Validated"),
    ATTENDANCE_REJECTED("Attendance Rejected"),
    ATTENDANCE_LATE("Late Attendance"),
    ATTENDANCE_MISSING_CHECKOUT("Missing Check Out"),
    OUTDOOR_DUTY_APPROVED("Outdoor Duty Approved"),
    OUTDOOR_DUTY_REJECTED("Outdoor Duty Rejected"),
    ATTENDANCE_ALERT("Attendance Alert"),
}

enum class AttendanceWorkspaceTab(val label: String) {
    DASHBOARD("Dashboard"),
    RECORDS("Records"),
    OUTDOOR_DUTY("Outdoor Duty"),
    LOCATIONS("Locations"),
}

enum class AttendanceEmployeeTab(val label: String) {
    TODAY("Today"),
    HISTORY("History"),
    OUTDOOR_DUTY("Outdoor Duty"),
}

enum class AttendanceCaptureAction {
    CHECK_IN,
    CHECK_OUT,
    OUTDOOR_DUTY,
}

/**
 * Hospital-configured GPS location and geofence rules stored at:
 * `/hospitals/{hospitalId}/attendanceLocations/{locationId}`.
 * Never ships with hardcoded hospital coordinates or geofence defaults.
 */
@Keep
@IgnoreExtraProperties
data class AttendanceLocationConfig(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val name: String = "",
    val addressLabel: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val geofenceRadiusMeters: Int = 100,
    val maxAccuracyMeters: Int = 50,
    val maxLocationAgeSeconds: Int = 60,
    val requireLiveSelfie: Boolean = true,
    val blockMockLocations: Boolean = true,
    val allowOutdoorDuty: Boolean = true,
    val operatingStartLocal: String = "00:00",
    val operatingEndLocal: String = "23:59",
    val hospitalTimezone: String = "Asia/Kolkata",
    val status: String = AttendanceLocationStatus.ACTIVE.name,
    val active: Boolean = true,
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun isOperational(): Boolean = active && AttendanceLocationStatus.fromRaw(status) == AttendanceLocationStatus.ACTIVE
}

/**
 * Phase 16 GPS + Live Selfie Attendance record stored at:
 * `/hospitals/{hospitalId}/attendance/{attendanceId}`.
 * Reuses Phase 11 Shift, Phase 12 ShiftAssignment, and Phase 14 DutyRoster identifiers.
 */
@Keep
@IgnoreExtraProperties
data class GpsAttendanceRecord(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val employeeId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val userId: String = "",
    val departmentId: String? = null,
    val departmentName: String? = null,
    val attendanceDate: String = "",
    val attendanceDateIso: String = "",
    val shiftId: String? = null,
    val shiftCode: String? = null,
    val shiftName: String? = null,
    val shiftStartLocal: String? = null,
    val shiftEndLocal: String? = null,
    val shiftOvernight: Boolean = false,
    val dutyRosterId: String? = null,
    val checkInTime: Timestamp? = null,
    val checkOutTime: Timestamp? = null,
    val checkInLatitude: Double? = null,
    val checkInLongitude: Double? = null,
    val checkOutLatitude: Double? = null,
    val checkOutLongitude: Double? = null,
    val checkInAccuracy: Double? = null,
    val checkOutAccuracy: Double? = null,
    val checkInDistance: Double? = null,
    val checkOutDistance: Double? = null,
    val checkInSelfieStatus: String = SelfieUploadStatus.NONE.name,
    val checkOutSelfieStatus: String = SelfieUploadStatus.NONE.name,
    val checkInLocationId: String? = null,
    val checkOutLocationId: String? = null,
    val checkInRiskFlags: List<String> = emptyList(),
    val checkOutRiskFlags: List<String> = emptyList(),
    val selfieLivenessStatus: String = "NOT_CONFIGURED",
    val attendanceStatus: String = AttendanceRecordStatus.PENDING_VALIDATION.name,
    val status: String = AttendanceRecordStatus.PENDING_VALIDATION.name,
    val validationStatus: String = AttendanceValidationStatus.PENDING_BACKEND_VALIDATION.name,
    val validationNote: String? = null,
    val suggestedPolicyStatus: String? = null,
    val workingMinutes: Int = 0,
    val lateMinutes: Int = 0,
    val outdoorDutyRequestId: String? = null,
    val timezoneId: String = "Asia/Kolkata",
    val clientOperationId: String = "",
    val checkOutClientOperationId: String? = null,
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedAttendanceStatus(): AttendanceRecordStatus =
        AttendanceRecordStatus.fromRaw(attendanceStatus.ifBlank { status })

    fun parsedValidationStatus(): AttendanceValidationStatus =
        AttendanceValidationStatus.fromRaw(validationStatus)

    fun effectiveDateIso(): String = attendanceDate.ifBlank { attendanceDateIso }
    fun hasCheckIn(): Boolean = checkInTime != null
    fun hasCheckOut(): Boolean = checkOutTime != null
    fun isValidated(): Boolean = parsedValidationStatus() == AttendanceValidationStatus.VALIDATED_BY_ADMIN
}

/**
 * Separate Outdoor Duty request stored at:
 * `/hospitals/{hospitalId}/outdoorDutyRequests/{requestId}`.
 * Pending requests never count as attendance. Self-approval is strictly blocked.
 */
@Keep
@IgnoreExtraProperties
data class OutdoorDutyRequest(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val employeeId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val employeeUserId: String = "",
    val departmentId: String? = null,
    val departmentName: String? = null,
    val dutyDateIso: String = "",
    val plannedStartLocal: String = "",
    val plannedEndLocal: String = "",
    val reason: String = "",
    val destination: String = "",
    val workDescription: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val accuracyMeters: Double = 0.0,
    val locationAgeSeconds: Long = 0L,
    val mockLocationDetected: Boolean = false,
    val riskFlags: List<String> = emptyList(),
    val selfieStatus: String = SelfieUploadStatus.PENDING_STORAGE.name,
    val selfieLivenessStatus: String = "NOT_CONFIGURED",
    val status: String = OutdoorDutyStatus.PENDING.name,
    val validationStatus: String = AttendanceValidationStatus.PENDING_BACKEND_VALIDATION.name,
    val reviewedByUid: String? = null,
    val reviewedByLabel: String? = null,
    val reviewNote: String? = null,
    val reviewedAt: Timestamp? = null,
    val clientOperationId: String = "",
    // Phase 20 extended fields (all defaulted for full Phase 16 backward compatibility)
    val designationId: String? = null,
    val designationName: String? = null,
    val employmentType: String? = null,
    val submittedByUid: String = "",
    val endDateIso: String = "",
    val overnight: Boolean = false,
    val plannedDurationMinutes: Int = 0,
    val destinationAddress: String = "",
    val purpose: String = "",
    val contactPerson: String? = null,
    val contactPhone: String? = null,
    val expectedLatitude: Double? = null,
    val expectedLongitude: Double? = null,
    val isEmergency: Boolean = false,
    val emergencyReason: String? = null,
    val isBackdated: Boolean = false,
    val supportingDocName: String? = null,
    val supportingDocMimeType: String? = null,
    val supportingDocSizeBytes: Long? = null,
    val supportingDocStatus: String = "NONE",
    val policyId: String? = null,
    val policyVersion: Int = 0,
    val approvalModeSnapshot: String = "HR_THEN_ADMIN",
    val currentApprovalStage: String = "",
    val hrVerifiedByUid: String? = null,
    val hrVerifiedByLabel: String? = null,
    val hrRemarks: String? = null,
    val hrVerifiedAt: Timestamp? = null,
    val adminRemarks: String? = null,
    val cancellationReason: String? = null,
    val cancelledByUid: String? = null,
    val cancelledAt: Timestamp? = null,
    // Start Duty evidence summary
    val actualStartTime: Timestamp? = null,
    val startDateIso: String? = null,
    val startLocalTime: String? = null,
    val startLatitude: Double? = null,
    val startLongitude: Double? = null,
    val startAccuracyMeters: Double? = null,
    val startDistanceMeters: Double? = null,
    val startLocationAgeSeconds: Long? = null,
    val startMockDetected: Boolean = false,
    val startSelfieStatus: String? = null,
    val startValidationStatus: String? = null,
    val startRiskFlags: List<String> = emptyList(),
    // End Duty evidence summary
    val actualEndTime: Timestamp? = null,
    val endLocalDateIso: String? = null,
    val endLocalTime: String? = null,
    val endLatitude: Double? = null,
    val endLongitude: Double? = null,
    val endAccuracyMeters: Double? = null,
    val endDistanceMeters: Double? = null,
    val endLocationAgeSeconds: Long? = null,
    val endMockDetected: Boolean = false,
    val endSelfieStatus: String? = null,
    val endValidationStatus: String? = null,
    val endRiskFlags: List<String> = emptyList(),
    val actualDurationMinutes: Int = 0,
    val completionStatus: String = "NOT_STARTED",
    // Cross-module linkage & impact warnings (never auto-cancelled/auto-counted)
    val shiftId: String? = null,
    val shiftName: String? = null,
    val attendanceRecordId: String? = null,
    val attendanceCountRule: String = "LINK_ONLY_NO_DOUBLE_COUNT",
    val linkedOtRequestId: String? = null,
    val hasLeaveConflict: Boolean = false,
    val leaveConflictNote: String? = null,
    val hasWeeklyOffConflict: Boolean = false,
    val hasHolidayConflict: Boolean = false,
    val holidayConflictName: String? = null,
    val rosterConflictWarning: String? = null,
    val shortageImpactWarning: String? = null,
    val countsAsAttendance: Boolean = false,
    val autoConvertedToOt: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): OutdoorDutyStatus = OutdoorDutyStatus.fromRaw(status)
    fun parsedWorkflowStatus(): OutdoorDutyWorkflowStatus = OutdoorDutyWorkflowStatus.fromRaw(status)
    fun effectiveEndDateIso(): String = endDateIso.ifBlank { dutyDateIso }
    fun effectivePurpose(): String = purpose.ifBlank { reason }
    fun effectiveOwnerUid(): String = employeeUserId.ifBlank { submittedByUid }
    fun isPending(): Boolean = parsedWorkflowStatus() in setOf(
        OutdoorDutyWorkflowStatus.PENDING,
        OutdoorDutyWorkflowStatus.PENDING_HR_VERIFICATION,
        OutdoorDutyWorkflowStatus.PENDING_ADMIN_APPROVAL,
    )
    fun isApproved(): Boolean = parsedWorkflowStatus() == OutdoorDutyWorkflowStatus.APPROVED
    fun isInProgress(): Boolean = parsedWorkflowStatus() == OutdoorDutyWorkflowStatus.IN_PROGRESS
    fun isCompleted(): Boolean = parsedWorkflowStatus() == OutdoorDutyWorkflowStatus.COMPLETED
    fun isIncomplete(): Boolean = completionStatus == OutdoorDutyCompletionStatus.INCOMPLETE.name
    fun hasStarted(): Boolean = actualStartTime != null
    fun hasEnded(): Boolean = actualEndTime != null
    fun combinedRiskFlags(): List<String> = (riskFlags + startRiskFlags + endRiskFlags).distinct()
}

/**
 * Immutable append-only audit entry stored at:
 * `/hospitals/{hospitalId}/attendanceAudit/{auditId}`.
 */
@Keep
@IgnoreExtraProperties
data class AttendanceAuditEntry(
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
 * Non-PII hospital-level attendance aggregate stats stored at:
 * `/hospitals/{hospitalId}/attendanceStats/current` for Super Admin visibility.
 */
@Keep
@IgnoreExtraProperties
data class AttendanceAggregateStats(
    val totalRecordsToday: Int = 0,
    val presentToday: Int = 0,
    val lateToday: Int = 0,
    val incompleteToday: Int = 0,
    val pendingValidation: Int = 0,
    val pendingOutdoorDuty: Int = 0,
    val activeLocations: Int = 0,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class LocationReading(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val timestampEpochMs: Long,
    val isMockLocation: Boolean = false,
    val provider: String = "",
)

data class GeofenceEvaluation(
    val isValid: Boolean,
    val distanceMeters: Double? = null,
    val locationAgeSeconds: Long? = null,
    val matchedLocation: AttendanceLocationConfig? = null,
    val failureReason: String? = null,
    val riskFlags: List<String> = emptyList(),
)

data class AttendanceLocationFormInput(
    val name: String = "",
    val addressLabel: String = "",
    val latitudeText: String = "",
    val longitudeText: String = "",
    val geofenceRadiusMetersText: String = "",
    val maxAccuracyMetersText: String = "50",
    val maxLocationAgeSecondsText: String = "60",
    val requireLiveSelfie: Boolean = true,
    val blockMockLocations: Boolean = true,
    val allowOutdoorDuty: Boolean = true,
    val operatingStartLocal: String = "00:00",
    val operatingEndLocal: String = "23:59",
    val hospitalTimezone: String = "Asia/Kolkata",
)

data class OutdoorDutyFormInput(
    val dutyDateIso: String = "",
    val plannedStartLocal: String = "",
    val plannedEndLocal: String = "",
    val destination: String = "",
    val reason: String = "",
    val workDescription: String = "",
)

data class AttendanceDashboardFilter(
    val searchQuery: String = "",
    val departmentId: String? = null,
    val shiftId: String? = null,
    val dateIso: String = "",
)

data class AttendanceDashboardMetrics(
    val totalEmployees: Int = 0,
    val presentToday: Int = 0,
    val absentToday: Int = 0,
    val lateToday: Int = 0,
    val incompleteToday: Int = 0,
    val pendingValidation: Int = 0,
    val pendingOutdoorDuty: Int = 0,
    val byDepartment: Map<String, Int> = emptyMap(),
    val byShift: Map<String, Int> = emptyMap(),
)

data class ShiftTimingEvaluation(
    val attendanceDateIso: String,
    val lateMinutes: Int,
    val workingMinutes: Int,
    val suggestedStatus: AttendanceRecordStatus,
)
