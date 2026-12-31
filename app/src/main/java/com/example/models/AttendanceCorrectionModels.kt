package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
enum class AttendanceCorrectionType(val label: String) {
    MISSING_CHECK_IN("Missing Check In"),
    MISSING_CHECK_OUT("Missing Check Out"),
    INCORRECT_CHECK_IN_TIME("Incorrect Check In Time"),
    INCORRECT_CHECK_OUT_TIME("Incorrect Check Out Time"),
    INCORRECT_STATUS("Incorrect Attendance Status"),
    WRONG_SHIFT_REFERENCE("Wrong Shift Assignment"),
    INCORRECT_ATTENDANCE_DATE("Incorrect Attendance Date"),
    GPS_VALIDATION_ISSUE("GPS Validation Issue"),
    OTHER("Other Attendance Issue");

    companion object {
        fun fromRaw(raw: String?): AttendanceCorrectionType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OTHER
    }
}

@Keep
enum class AttendanceCorrectionStatus(val label: String) {
    DRAFT("Draft"),
    PENDING_HR_VERIFICATION("Pending HR Verification"),
    PENDING_ADMIN_APPROVAL("Pending Admin Approval"),
    APPROVED("Approved"),
    APPLYING("Applying"),
    APPLIED("Applied"),
    REJECTED("Rejected"),
    CANCELLED("Cancelled"),
    FAILED("Failed");

    fun isTerminal(): Boolean = this in setOf(APPLIED, REJECTED, CANCELLED)
    fun isPendingReview(): Boolean = this in setOf(PENDING_HR_VERIFICATION, PENDING_ADMIN_APPROVAL)
    fun isActiveLock(): Boolean = this in setOf(PENDING_HR_VERIFICATION, PENDING_ADMIN_APPROVAL, APPROVED, APPLYING)

    companion object {
        fun fromRaw(raw: String?): AttendanceCorrectionStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DRAFT
    }
}

@Keep
enum class CorrectionApprovalMode(val label: String) {
    ADMIN_ONLY("Admin Only Approval"),
    HR_THEN_ADMIN("HR Verification → Admin Approval"),
    HR_ONLY("Authorized HR Only Approval");

    companion object {
        fun fromRaw(raw: String?): CorrectionApprovalMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: HR_THEN_ADMIN
    }
}

@Keep
enum class SupportingDocStatus(val label: String) {
    NONE("No Document"),
    PENDING_STORAGE("PENDING_STORAGE");

    companion object {
        fun fromRaw(raw: String?): SupportingDocStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NONE
    }
}

@Keep
enum class PayrollImpactStatus(val label: String) {
    NOT_FINALIZED("Not Finalized"),
    ADJUSTMENT_REFERENCE_REQUIRED("Adjustment Ref Required");

    companion object {
        fun fromRaw(raw: String?): PayrollImpactStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NOT_FINALIZED
    }
}

@Keep
enum class CorrectionNotificationCategory {
    CORRECTION_SUBMITTED,
    CORRECTION_VERIFIED,
    CORRECTION_APPROVED,
    CORRECTION_REJECTED,
    CORRECTION_APPLIED,
    CORRECTION_FAILED,
    CORRECTION_INFO_REQUIRED,
}

enum class CorrectionWorkspaceTab(val label: String) {
    DASHBOARD("Dashboard"),
    REQUESTS("Requests"),
    REPORTS("Reports"),
    SETTINGS("Workflow"),
}

enum class CorrectionEmployeeTab(val label: String) {
    RAISE("Raise Request"),
    TRACK("My Requests"),
}

enum class CorrectionReportType(val label: String) {
    EMPLOYEE_WISE("Employee-wise"),
    DEPARTMENT_WISE("Department-wise"),
    MONTHLY("Monthly"),
    PENDING("Approval Pending"),
    REJECTED("Rejected"),
    APPLIED("Applied"),
}

/**
 * Hospital-level configurable attendance correction workflow stored at:
 * `/hospitals/{hospitalId}/attendanceCorrectionConfig/default`.
 * Written exclusively by Hospital Admin; never auto-grants HR permissions.
 */
@Keep
@IgnoreExtraProperties
data class AttendanceCorrectionConfig(
    val hospitalId: String = "",
    val approvalMode: String = CorrectionApprovalMode.HR_THEN_ADMIN.name,
    val requireSeparationOfDuties: Boolean = true,
    val allowFutureAttendanceDates: Boolean = false,
    val allowEmployeeCancelPending: Boolean = true,
    val requireDocumentForMissingPunch: Boolean = false,
    val updatedByUid: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedApprovalMode(): CorrectionApprovalMode = CorrectionApprovalMode.fromRaw(approvalMode)
}

/**
 * Metadata-only supporting evidence descriptor attached via Android Photo Picker / SAF.
 * Never holds raw bytes, Base64, or persistent storage paths.
 */
@Keep
@IgnoreExtraProperties
data class SupportingDocumentMeta(
    val fileName: String = "",
    val mimeType: String = "",
    val fileSizeBytes: Long = 0L,
    val category: String = "OFFICIAL_PROOF",
    val storageStatus: String = SupportingDocStatus.PENDING_STORAGE.name,
)

/**
 * Attendance Correction / Regularization request stored at:
 * `/hospitals/{hospitalId}/attendanceCorrectionRequests/{requestId}`.
 */
@Keep
@IgnoreExtraProperties
data class AttendanceCorrectionRequest(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val employeeId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val employeeUserId: String = "",
    val departmentId: String? = null,
    val departmentName: String? = null,
    val attendanceId: String = "",
    val attendanceDate: String = "",
    val requestedAttendanceDate: String? = null,
    val correctionType: String = AttendanceCorrectionType.OTHER.name,
    // Immutable original snapshot preserved from Phase 16 attendance record
    val originalCheckIn: String? = null,
    val originalCheckOut: String? = null,
    val originalAttendanceStatus: String = AttendanceRecordStatus.PENDING_VALIDATION.name,
    val originalShiftId: String? = null,
    val originalShiftName: String? = null,
    val originalCheckInLat: Double? = null,
    val originalCheckInLon: Double? = null,
    val originalCheckInDistance: Double? = null,
    val originalCheckInSelfieStatus: String = SelfieUploadStatus.NONE.name,
    val originalCheckOutSelfieStatus: String = SelfieUploadStatus.NONE.name,
    val originalRiskFlags: List<String> = emptyList(),
    // Requested changes
    val requestedCheckIn: String? = null,
    val requestedCheckOut: String? = null,
    val requestedAttendanceStatus: String? = null,
    val requestedShiftId: String? = null,
    val requestedShiftName: String? = null,
    val requestedOvernight: Boolean = false,
    val reason: String = "",
    val supportingDocumentStatus: String = SupportingDocStatus.NONE.name,
    val supportingDocumentName: String? = null,
    val supportingDocumentMime: String? = null,
    val supportingDocumentSizeBytes: Long = 0L,
    val supportingDocumentCategory: String? = null,
    // Workflow state
    val requestStatus: String = AttendanceCorrectionStatus.PENDING_HR_VERIFICATION.name,
    val validationStatus: String = AttendanceValidationStatus.PENDING_BACKEND_VALIDATION.name,
    val approvalModeSnapshot: String = CorrectionApprovalMode.HR_THEN_ADMIN.name,
    val hrVerifiedByUid: String? = null,
    val hrVerifiedByLabel: String? = null,
    val hrVerifiedAt: Timestamp? = null,
    val hrRemarks: String? = null,
    val adminReviewedByUid: String? = null,
    val adminReviewedByLabel: String? = null,
    val adminReviewedAt: Timestamp? = null,
    val adminRemarks: String? = null,
    val appliedByUid: String? = null,
    val appliedAt: Timestamp? = null,
    val appliedVersion: Int = 0,
    val failureReason: String? = null,
    // Payroll traceability (never mutates finalized payroll)
    val payrollImpactStatus: String = PayrollImpactStatus.NOT_FINALIZED.name,
    val payrollPeriodMonth: String? = null,
    val payrollAdjustmentRefId: String? = null,
    val submittedByUid: String = "",
    val submittedByLabel: String = "",
    val clientOperationId: String = "",
    @ServerTimestamp val submittedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedType(): AttendanceCorrectionType = AttendanceCorrectionType.fromRaw(correctionType)
    fun parsedStatus(): AttendanceCorrectionStatus = AttendanceCorrectionStatus.fromRaw(requestStatus)
    fun parsedApprovalMode(): CorrectionApprovalMode = CorrectionApprovalMode.fromRaw(approvalModeSnapshot)
    fun parsedSupportingDocStatus(): SupportingDocStatus = SupportingDocStatus.fromRaw(supportingDocumentStatus)
    fun parsedPayrollImpact(): PayrollImpactStatus = PayrollImpactStatus.fromRaw(payrollImpactStatus)
    fun latestRemarks(): String? = adminRemarks?.takeIf { it.isNotBlank() } ?: hrRemarks?.takeIf { it.isNotBlank() }
}

/**
 * Immutable append-only approval/status history entry stored at:
 * `/hospitals/{hospitalId}/attendanceCorrectionRequests/{requestId}/history/{historyId}`.
 */
@Keep
@IgnoreExtraProperties
data class AttendanceCorrectionHistoryEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val requestId: String = "",
    val action: String = "",
    val previousStatus: String = "",
    val newStatus: String = "",
    val actorUid: String = "",
    val actorRole: String = "",
    val actorLabel: String = "",
    val remarks: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

/**
 * Immutable versioned correction snapshot stored at:
 * `/hospitals/{hospitalId}/attendance/{attendanceId}/correctionHistory/{versionId}`.
 * Original GPS & selfie metadata are preserved intact across every version.
 */
@Keep
@IgnoreExtraProperties
data class AttendanceCorrectionVersionRecord(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val attendanceId: String = "",
    val correctionRequestId: String = "",
    val versionNumber: Int = 1,
    val previousCheckIn: String? = null,
    val newCheckIn: String? = null,
    val previousCheckOut: String? = null,
    val newCheckOut: String? = null,
    val previousStatus: String = "",
    val newStatus: String = "",
    val previousShiftId: String? = null,
    val newShiftId: String? = null,
    val previousDateIso: String = "",
    val newDateIso: String = "",
    // Preserved GPS / selfie validation evidence
    val preservedCheckInLat: Double? = null,
    val preservedCheckInLon: Double? = null,
    val preservedCheckInDistance: Double? = null,
    val preservedCheckInSelfieStatus: String = SelfieUploadStatus.NONE.name,
    val preservedCheckOutSelfieStatus: String = SelfieUploadStatus.NONE.name,
    val approvedByUid: String = "",
    val approvedByLabel: String = "",
    val appliedByUid: String = "",
    @ServerTimestamp val appliedAt: Timestamp? = null,
)

/**
 * Concurrency & duplicate lock document stored at:
 * `/hospitals/{hospitalId}/attendanceCorrectionLocks/{attendanceId}`.
 */
@Keep
@IgnoreExtraProperties
data class AttendanceCorrectionLock(
    @DocumentId val attendanceId: String = "",
    val hospitalId: String = "",
    val activeRequestId: String? = null,
    val activeTypes: List<String> = emptyList(),
    val lockedByUid: String = "",
    val lockVersion: Int = 0,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

/**
 * Traceability record for future Phase 21 Payroll when an approved correction applies
 * to a period where payroll is already PAID or LOCKED. Never mutates finalized payroll.
 */
@Keep
@IgnoreExtraProperties
data class PayrollAdjustmentRef(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val employeeId: String = "",
    val employeeCode: String = "",
    val attendanceId: String = "",
    val correctionRequestId: String = "",
    val periodMonth: String = "", // YYYY-MM
    val payrollId: String = "",
    val payrollStatusSnapshot: String = "",
    val adjustmentType: String = "ATTENDANCE_CORRECTION_REVERSAL_REF",
    val summary: String = "",
    val status: String = "PENDING_PAYROLL_PROCESSING",
    val validationStatus: String = AttendanceValidationStatus.PENDING_BACKEND_VALIDATION.name,
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

/**
 * Non-PII hospital-level aggregate metrics stored at:
 * `/hospitals/{hospitalId}/attendanceCorrectionStats/current` for Super Admin visibility.
 */
@Keep
@IgnoreExtraProperties
data class AttendanceCorrectionAggregateStats(
    val totalRequests: Int = 0,
    val pendingHrVerification: Int = 0,
    val pendingAdminApproval: Int = 0,
    val approvedRequests: Int = 0,
    val rejectedRequests: Int = 0,
    val appliedCorrections: Int = 0,
    val failedApplications: Int = 0,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class AttendanceCorrectionFormInput(
    val attendanceId: String = "",
    val attendanceDate: String = "",
    val requestedAttendanceDate: String = "",
    val correctionType: AttendanceCorrectionType = AttendanceCorrectionType.MISSING_CHECK_OUT,
    val requestedCheckInTime: String = "",
    val requestedCheckOutTime: String = "",
    val requestedStatus: AttendanceRecordStatus? = null,
    val requestedShiftId: String = "",
    val requestedShiftName: String = "",
    val requestedOvernight: Boolean = false,
    val reason: String = "",
    val supportingDocument: SupportingDocumentMeta? = null,
)

data class CorrectionDashboardFilter(
    val searchQuery: String = "",
    val departmentId: String? = null,
    val dateIso: String = "",
    val correctionType: AttendanceCorrectionType? = null,
    val status: AttendanceCorrectionStatus? = null,
)

data class CorrectionDashboardMetrics(
    val totalRequests: Int = 0,
    val pendingHrVerification: Int = 0,
    val pendingAdminApproval: Int = 0,
    val approved: Int = 0,
    val rejected: Int = 0,
    val applied: Int = 0,
    val failed: Int = 0,
)

data class CorrectionReportRow(
    val groupLabel: String,
    val count: Int,
    val pendingCount: Int,
    val appliedCount: Int,
    val rejectedCount: Int,
)
