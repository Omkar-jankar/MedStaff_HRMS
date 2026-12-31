package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

/**
 * Phase 19: Overtime (OT) Management System domain models.
 * Zero hardcoded OT rates, multipliers, salary values, employee records, or approval rules.
 * Stored strictly under `/hospitals/{hospitalId}/...`.
 */

enum class OvertimeApprovalMode(val label: String) {
    HR_THEN_ADMIN("HR Verification → Admin Approval"),
    ADMIN_ONLY("Admin Approval Only"),
    HR_ONLY("Authorized HR Approval Only");

    companion object {
        fun fromRaw(raw: String?): OvertimeApprovalMode =
            entries.firstOrNull { it.name == raw } ?: HR_THEN_ADMIN
    }
}

enum class OvertimeCalculationMethod(val label: String) {
    FIXED_HOURLY_RATE("Fixed Hourly Rate"),
    SALARY_BASED_RATE("Salary-Based Rate"),
    MULTIPLIER_BASED_RATE("Multiplier-Based Rate"),
    CUSTOM_FORMULA("Custom Formula (Linear)");

    companion object {
        fun fromRaw(raw: String?): OvertimeCalculationMethod =
            entries.firstOrNull { it.name == raw } ?: FIXED_HOURLY_RATE
    }
}

enum class OvertimeCategory(val label: String) {
    NORMAL_DAY("Normal Day OT"),
    WEEKLY_OFF("Weekly Off OT"),
    HOLIDAY("Holiday OT");

    companion object {
        fun fromRaw(raw: String?): OvertimeCategory =
            entries.firstOrNull { it.name == raw } ?: NORMAL_DAY
    }
}

enum class OvertimeRequestStatus(val label: String) {
    DRAFT("Draft"),
    PENDING_HR_VERIFICATION("Pending HR Verification"),
    PENDING_ADMIN_APPROVAL("Pending Admin Approval"),
    APPROVED("Approved"),
    REJECTED("Rejected"),
    CANCELLED("Cancelled"),
    COMPLETED("Completed"),
    PENDING_BACKEND_VALIDATION("Pending Backend Validation");

    fun isPendingReview(): Boolean = this in setOf(PENDING_HR_VERIFICATION, PENDING_ADMIN_APPROVAL, PENDING_BACKEND_VALIDATION)
    fun isActiveOverlap(): Boolean = this in setOf(PENDING_HR_VERIFICATION, PENDING_ADMIN_APPROVAL, APPROVED, PENDING_BACKEND_VALIDATION)
    fun isTerminal(): Boolean = this in setOf(REJECTED, CANCELLED, COMPLETED)
    fun isPayrollEligible(): Boolean = this == APPROVED || this == COMPLETED

    companion object {
        fun fromRaw(raw: String?): OvertimeRequestStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING_HR_VERIFICATION
    }
}

enum class OvertimeEvidenceStatus(val label: String) {
    EVIDENCE_COMPLETE("Attendance Evidence Matched"),
    ATTENDANCE_EVIDENCE_INCOMPLETE("ATTENDANCE_EVIDENCE_INCOMPLETE"),
    PENDING_BACKEND_VALIDATION("PENDING_BACKEND_VALIDATION");

    companion object {
        fun fromRaw(raw: String?): OvertimeEvidenceStatus =
            entries.firstOrNull { it.name == raw } ?: ATTENDANCE_EVIDENCE_INCOMPLETE
    }
}

enum class OvertimeAuditEventType {
    OT_POLICY_CREATED,
    OT_POLICY_UPDATED,
    OT_REQUEST_SUBMITTED,
    OT_REQUEST_VERIFIED,
    OT_REQUEST_APPROVED,
    OT_REQUEST_REJECTED,
    OT_REQUEST_CANCELLED,
    OT_ASSIGNED,
    OT_BULK_ASSIGNED,
    OT_CALCULATED,
    OT_PAYROLL_REFERENCE_CREATED,
}

enum class OvertimeNotificationCategory {
    OT_SUBMITTED,
    OT_ASSIGNED,
    OT_VERIFIED,
    OT_APPROVED,
    OT_REJECTED,
    OT_CANCELLED,
    OT_CALCULATED,
}

enum class OvertimeWorkspaceTab(val label: String) {
    REQUESTS("Requests"),
    ASSIGN("Assign OT"),
    POLICIES("Policies"),
    RATES("Rates"),
    REPORTS("Reports"),
    SETTINGS("Settings"),
}

enum class OvertimeEmployeeTab(val label: String) {
    DASHBOARD("Dashboard"),
    REQUEST("Request OT"),
    ASSIGNED("Assigned"),
    HISTORY("History"),
}

enum class OvertimeReportType(val label: String) {
    EMPLOYEE_WISE("Employee-wise OT"),
    DEPARTMENT_WISE("Department-wise OT"),
    MONTHLY("Monthly OT"),
    WEEKLY_OFF("Weekly Off OT"),
    HOLIDAY("Holiday OT"),
    APPROVED_VS_PENDING("Approved vs Pending"),
    OT_COST("OT Cost Report"),
    PAYROLL_SUMMARY("Payroll OT Summary"),
}

@Keep
@IgnoreExtraProperties
data class OvertimeHospitalConfig(
    val hospitalId: String = "",
    val approvalMode: String = OvertimeApprovalMode.HR_THEN_ADMIN.name,
    val requireSeparationOfDuties: Boolean = true,
    val allowEmployeeCancelPending: Boolean = true,
    val allowEmployeeViewAmount: Boolean = false,
    val currencyCode: String = "INR",
    val roundingIncrementMinutes: Int = 15,
    val monthlyHoursReference: Int = 208,
    val payrollSyncStatus: String = "PENDING_BACKEND_VALIDATION",
    val updatedByUid: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedApprovalMode(): OvertimeApprovalMode = OvertimeApprovalMode.fromRaw(approvalMode)
}

@Keep
@IgnoreExtraProperties
data class OvertimePolicy(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val policyName: String = "",
    val description: String = "",
    val version: Int = 1,
    val applicableDepartments: List<String> = emptyList(),
    val applicableDesignations: List<String> = emptyList(),
    val applicableEmploymentTypes: List<String> = emptyList(),
    val applicableEmployeeIds: List<String> = emptyList(),
    val normalDayOTEnabled: Boolean = true,
    val weeklyOffOTEnabled: Boolean = true,
    val holidayOTEnabled: Boolean = true,
    val minimumOTMinutes: Int = 30,
    val maximumOTMinutesPerDay: Int = 240,
    val maximumOTHoursPerMonth: Int = 50,
    val maximumConsecutiveOTDays: Int = 6,
    val roundingMinutes: Int = 15,
    val deductUnpaidBreaks: Boolean = true,
    val approvalWorkflow: String = OvertimeApprovalMode.HR_THEN_ADMIN.name,
    val calculationMethod: String = OvertimeCalculationMethod.FIXED_HOURLY_RATE.name,
    val customFormulaMultiplier: String = "1.0",
    val customFormulaFlatPaise: Long = 0L,
    val effectiveFrom: String = "",
    val effectiveTo: String = "",
    val policyStatus: String = "ACTIVE",
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun isActive(): Boolean = policyStatus.equals("ACTIVE", ignoreCase = true)
    fun parsedApprovalMode(): OvertimeApprovalMode = OvertimeApprovalMode.fromRaw(approvalWorkflow)
    fun parsedCalculationMethod(): OvertimeCalculationMethod = OvertimeCalculationMethod.fromRaw(calculationMethod)
}

@Keep
@IgnoreExtraProperties
data class OvertimeRateConfig(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val label: String = "",
    val category: String = OvertimeCategory.NORMAL_DAY.name,
    val departmentId: String? = null,
    val designationId: String? = null,
    val employeeId: String? = null,
    /** Stored in minor currency units (paise) to avoid floating-point money math. */
    val hourlyRatePaise: Long = 0L,
    /** Stored as decimal string (e.g. "1.50") for BigDecimal-safe computation. */
    val multiplierDecimal: String = "1.00",
    val currency: String = "INR",
    val effectiveFrom: String = "",
    val effectiveTo: String = "",
    val status: String = "ACTIVE",
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun isActive(): Boolean = status.equals("ACTIVE", ignoreCase = true)
    fun parsedCategory(): OvertimeCategory = OvertimeCategory.fromRaw(category)
}

@Keep
@IgnoreExtraProperties
data class OvertimeApplication(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val employeeId: String = "",
    val employeeUserId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val departmentId: String? = null,
    val designationId: String? = null,
    val attendanceId: String? = null,
    val shiftId: String? = null,
    val shiftName: String? = null,
    val dutyRosterId: String? = null,
    val assignmentId: String? = null,
    val policyId: String = "",
    val policyVersion: Int = 1,
    val rateId: String? = null,
    val otCategory: String = OvertimeCategory.NORMAL_DAY.name,
    val otDate: String = "",
    val requestedStartTime: String = "",
    val requestedEndTime: String = "",
    val overnight: Boolean = false,
    val unpaidBreakMinutes: Int = 0,
    val requestedMinutes: Int = 0,
    val actualMinutes: Int = 0,
    val approvedMinutes: Int = 0,
    val billableMinutes: Int = 0,
    val reason: String = "",
    val workDescription: String = "",
    val supportingDocument: SupportingDocumentMeta? = null,
    val documentStatus: String = SupportingDocStatus.NONE.name,
    val evidenceStatus: String = OvertimeEvidenceStatus.ATTENDANCE_EVIDENCE_INCOMPLETE.name,
    val requestStatus: String = OvertimeRequestStatus.PENDING_HR_VERIFICATION.name,
    val approvalModeSnapshot: String = OvertimeApprovalMode.HR_THEN_ADMIN.name,
    val currentApprovalStage: String = "HR_VERIFICATION",
    val calculationMethod: String = OvertimeCalculationMethod.FIXED_HOURLY_RATE.name,
    val hourlyRatePaiseSnapshot: Long = 0L,
    val multiplierSnapshot: String = "1.00",
    val calculatedAmountPaise: Long = 0L,
    val currency: String = "INR",
    val calculationStatus: String = "PENDING_APPROVAL",
    val calculationBreakdown: String = "",
    val hasLeaveConflict: Boolean = false,
    val hasWeeklyOffConflict: Boolean = false,
    val hasHolidayConflict: Boolean = false,
    val submittedByUid: String = "",
    val submittedAtIso: String = "",
    val hrVerifiedByUid: String? = null,
    val hrVerifiedByLabel: String? = null,
    val hrRemarks: String? = null,
    val adminReviewedByUid: String? = null,
    val adminReviewedByLabel: String? = null,
    val adminRemarks: String? = null,
    val cancellationReason: String? = null,
    val payrollImpactStatus: String = "NOT_FINALIZED",
    val payrollAdjustmentRefId: String? = null,
    val payrollProcessed: Boolean = false,
    val validationStatus: String = "PENDING_BACKEND_VALIDATION",
    val clientOperationId: String = "",
    @ServerTimestamp val submittedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): OvertimeRequestStatus = OvertimeRequestStatus.fromRaw(requestStatus)
    fun parsedCategory(): OvertimeCategory = OvertimeCategory.fromRaw(otCategory)
    fun parsedApprovalMode(): OvertimeApprovalMode = OvertimeApprovalMode.fromRaw(approvalModeSnapshot)
    fun parsedEvidenceStatus(): OvertimeEvidenceStatus = OvertimeEvidenceStatus.fromRaw(evidenceStatus)
    fun parsedCalculationMethod(): OvertimeCalculationMethod = OvertimeCalculationMethod.fromRaw(calculationMethod)
}

@Keep
@IgnoreExtraProperties
data class OvertimeAssignment(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val batchId: String? = null,
    val employeeId: String = "",
    val employeeUserId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val departmentId: String? = null,
    val shiftId: String? = null,
    val shiftName: String? = null,
    val dutyRosterId: String? = null,
    val otDate: String = "",
    val startTime: String = "",
    val endTime: String = "",
    val overnight: Boolean = false,
    val plannedMinutes: Int = 0,
    val otCategory: String = OvertimeCategory.NORMAL_DAY.name,
    val reason: String = "",
    val workDescription: String = "",
    val status: String = "ASSIGNED",
    val leaveConflictWarning: Boolean = false,
    val weeklyOffWarning: Boolean = false,
    val holidayWarning: Boolean = false,
    val linkedRequestId: String? = null,
    val assignedByUid: String = "",
    val assignedByLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class OvertimeHistoryEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val requestId: String = "",
    val action: String = "",
    val previousStatus: String? = null,
    val newStatus: String = "",
    val remarks: String = "",
    val amountPaiseSnapshot: Long = 0L,
    val minutesSnapshot: Int = 0,
    val actorUid: String = "",
    val actorLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class OvertimeAggregateStats(
    val totalRequests: Int = 0,
    val pendingHrVerification: Int = 0,
    val pendingAdminApproval: Int = 0,
    val approvedRequests: Int = 0,
    val rejectedRequests: Int = 0,
    val approvedMinutesTotal: Long = 0L,
    val activePolicies: Int = 0,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class OvertimeCalculationResult(
    val requestedMinutes: Int = 0,
    val actualMinutes: Int = 0,
    val billableMinutes: Int = 0,
    val unpaidBreakMinutes: Int = 0,
    val overnight: Boolean = false,
    val hourlyRatePaise: Long = 0L,
    val multiplierDecimal: String = "1.00",
    val amountPaise: Long = 0L,
    val currency: String = "INR",
    val method: OvertimeCalculationMethod = OvertimeCalculationMethod.FIXED_HOURLY_RATE,
    val evidenceStatus: OvertimeEvidenceStatus = OvertimeEvidenceStatus.ATTENDANCE_EVIDENCE_INCOMPLETE,
    val breakdown: String = "",
    val error: String? = null,
)

data class OvertimeDashboardMetrics(
    val totalRequests: Int = 0,
    val pendingHrVerification: Int = 0,
    val pendingAdminApproval: Int = 0,
    val approvedMinutes: Long = 0L,
    val rejectedRequests: Int = 0,
    val monthlyCostPaise: Long = 0L,
    val departmentHours: Map<String, Double> = emptyMap(),
)

data class OvertimeReportRow(
    val primaryLabel: String,
    val secondaryLabel: String,
    val valueLabel: String,
    val statusLabel: String,
)

data class OvertimeDashboardFilter(
    val searchQuery: String = "",
    val departmentId: String? = null,
    val designationId: String? = null,
    val fromDate: String = "",
    val toDate: String = "",
    val category: OvertimeCategory? = null,
    val status: OvertimeRequestStatus? = null,
)

data class OvertimePolicyFormInput(
    val id: String? = null,
    val policyName: String = "",
    val description: String = "",
    val applicableDepartments: List<String> = emptyList(),
    val applicableDesignations: List<String> = emptyList(),
    val applicableEmploymentTypes: List<String> = emptyList(),
    val applicableEmployeeIds: List<String> = emptyList(),
    val normalDayOTEnabled: Boolean = true,
    val weeklyOffOTEnabled: Boolean = true,
    val holidayOTEnabled: Boolean = true,
    val minimumOTMinutes: String = "30",
    val maximumOTMinutesPerDay: String = "240",
    val maximumOTHoursPerMonth: String = "50",
    val maximumConsecutiveOTDays: String = "6",
    val roundingMinutes: String = "15",
    val deductUnpaidBreaks: Boolean = true,
    val approvalWorkflow: OvertimeApprovalMode = OvertimeApprovalMode.HR_THEN_ADMIN,
    val calculationMethod: OvertimeCalculationMethod = OvertimeCalculationMethod.FIXED_HOURLY_RATE,
    val customFormulaMultiplier: String = "1.0",
    val customFormulaFlatPaise: String = "0",
    val effectiveFrom: String = "",
    val effectiveTo: String = "",
    val active: Boolean = true,
)

data class OvertimeRateFormInput(
    val id: String? = null,
    val label: String = "",
    val category: OvertimeCategory = OvertimeCategory.NORMAL_DAY,
    val departmentId: String = "",
    val designationId: String = "",
    val employeeId: String = "",
    val hourlyRateRupees: String = "",
    val multiplierDecimal: String = "1.00",
    val effectiveFrom: String = "",
    val effectiveTo: String = "",
    val active: Boolean = true,
)

data class OvertimeApplicationFormInput(
    val otDate: String = "",
    val shiftId: String = "",
    val startTime: String = "",
    val endTime: String = "",
    val unpaidBreakMinutes: String = "0",
    val reason: String = "",
    val workDescription: String = "",
    val supportingDocument: SupportingDocumentMeta? = null,
)

data class OvertimeAssignmentFormInput(
    val selectedEmployeeIds: Set<String> = emptySet(),
    val departmentId: String = "",
    val otDate: String = "",
    val startTime: String = "",
    val endTime: String = "",
    val shiftId: String = "",
    val reason: String = "",
    val workDescription: String = "",
)
