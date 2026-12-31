package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

/**
 * Phase 18: Leave Management System domain models.
 * Zero hardcoded leave entitlements, balances, types, employee records, or approval rules.
 * Stored strictly under `/hospitals/{hospitalId}/...`.
 */

enum class LeaveApprovalMode(val label: String) {
    HR_THEN_ADMIN("HR Verification → Admin Approval"),
    ADMIN_ONLY("Admin Approval Only"),
    HR_ONLY("Authorized HR Approval Only");

    companion object {
        fun fromRaw(raw: String?): LeaveApprovalMode =
            entries.firstOrNull { it.name == raw } ?: HR_THEN_ADMIN
    }
}

enum class LeaveAccrualFrequency(val label: String) {
    MONTHLY("Monthly"),
    YEARLY("Yearly"),
    NONE("No Accrual (Manual/Policy Grant)");

    companion object {
        fun fromRaw(raw: String?): LeaveAccrualFrequency =
            entries.firstOrNull { it.name == raw } ?: YEARLY
    }
}

enum class LeaveYearType(val label: String) {
    CALENDAR_YEAR("Calendar Year (Jan–Dec)"),
    FINANCIAL_YEAR("Financial Year (Apr–Mar)"),
    CUSTOM("Custom Start Month");

    companion object {
        fun fromRaw(raw: String?): LeaveYearType =
            entries.firstOrNull { it.name == raw } ?: CALENDAR_YEAR
    }
}

enum class LeaveHalfDayType(val label: String) {
    FULL_DAY("Full Day"),
    FIRST_HALF("First Half"),
    SECOND_HALF("Second Half");

    companion object {
        fun fromRaw(raw: String?): LeaveHalfDayType =
            entries.firstOrNull { it.name == raw } ?: FULL_DAY
    }
}

enum class LeaveRequestStatus(val label: String) {
    DRAFT("Draft"),
    PENDING_HR_VERIFICATION("Pending HR Verification"),
    PENDING_ADMIN_APPROVAL("Pending Admin Approval"),
    APPROVED("Approved"),
    REJECTED("Rejected"),
    CANCELLED("Cancelled"),
    WITHDRAWAL_REQUESTED("Withdrawal Requested"),
    COMPLETED("Completed");

    fun isPendingReview(): Boolean = this in setOf(PENDING_HR_VERIFICATION, PENDING_ADMIN_APPROVAL)
    fun isActiveOverlap(): Boolean = this in setOf(PENDING_HR_VERIFICATION, PENDING_ADMIN_APPROVAL, APPROVED, WITHDRAWAL_REQUESTED)
    fun isTerminal(): Boolean = this in setOf(REJECTED, CANCELLED, COMPLETED)

    companion object {
        fun fromRaw(raw: String?): LeaveRequestStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING_HR_VERIFICATION
    }
}

enum class LeaveBalanceTxType(val label: String) {
    OPENING("Opening Balance"),
    ACCRUAL("Accrual"),
    CARRY_FORWARD("Carry Forward"),
    EXPIRY("Expiry"),
    MANUAL_ADJUSTMENT("Manual Adjustment"),
    LEAVE_APPROVED_DEBIT("Leave Approved"),
    LEAVE_CANCELLED_REVERSAL("Leave Cancelled Reversal"),
    LEAVE_WITHDRAWN_REVERSAL("Leave Withdrawn Reversal");

    companion object {
        fun fromRaw(raw: String?): LeaveBalanceTxType =
            entries.firstOrNull { it.name == raw } ?: MANUAL_ADJUSTMENT
    }
}

enum class LeaveAuditEventType {
    LEAVE_POLICY_CREATED,
    LEAVE_POLICY_UPDATED,
    LEAVE_TYPE_CREATED,
    LEAVE_REQUEST_SUBMITTED,
    LEAVE_REQUEST_VERIFIED,
    LEAVE_REQUEST_APPROVED,
    LEAVE_REQUEST_REJECTED,
    LEAVE_REQUEST_CANCELLED,
    LEAVE_BALANCE_ADJUSTED,
    LEAVE_ACCRUAL_PROCESSED,
    LEAVE_WITHDRAWAL_REQUESTED,
}

enum class LeaveNotificationCategory {
    LEAVE_SUBMITTED,
    LEAVE_VERIFIED,
    LEAVE_APPROVED,
    LEAVE_REJECTED,
    LEAVE_CANCELLED,
    LEAVE_EMERGENCY_SUBMITTED,
    LEAVE_BALANCE_UPDATED,
    LEAVE_UPCOMING_APPROVED,
}

enum class LeaveWorkspaceTab(val label: String) {
    DASHBOARD("Dashboard"),
    REQUESTS("Requests"),
    TYPES_POLICIES("Types & Policies"),
    BALANCES("Balances"),
    ACCRUAL("Accrual"),
    REPORTS("Reports"),
    SETTINGS("Settings"),
}

enum class LeaveEmployeeTab(val label: String) {
    DASHBOARD("Overview"),
    APPLY("Apply Leave"),
    TRACK("My Requests"),
    POLICIES("Policies"),
}

enum class LeaveReportType(val label: String) {
    EMPLOYEE_WISE("Employee-wise Leave"),
    DEPARTMENT_WISE("Department-wise Leave"),
    MONTHLY("Monthly Leave"),
    ANNUAL("Annual Leave"),
    LEAVE_BALANCE("Leave Balance"),
    PAID_VS_UNPAID("Paid vs Unpaid"),
    PENDING_APPROVAL("Pending Approval"),
    EMERGENCY("Emergency Leave"),
    ACCRUAL("Leave Accrual"),
}

/**
 * Hospital-level Leave workflow & leave-year configuration:
 * `/hospitals/{hospitalId}/leaveConfig/default`
 */
@Keep
@IgnoreExtraProperties
data class LeaveHospitalConfig(
    val hospitalId: String = "",
    val approvalMode: String = LeaveApprovalMode.HR_THEN_ADMIN.name,
    val requireSeparationOfDuties: Boolean = true,
    val leaveYearType: String = LeaveYearType.CALENDAR_YEAR.name,
    val leaveYearStartMonth: Int = 1,
    val timezoneId: String = "Asia/Kolkata",
    val allowEmployeeCancelPending: Boolean = true,
    val allowPartialCancellation: Boolean = false,
    val autoAccrualSchedulingStatus: String = "PENDING_BACKEND_SCHEDULING",
    val updatedByUid: String = "",
    val updatedByLabel: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedApprovalMode(): LeaveApprovalMode = LeaveApprovalMode.fromRaw(approvalMode)
    fun parsedLeaveYearType(): LeaveYearType = LeaveYearType.fromRaw(leaveYearType)
}

/**
 * Configurable hospital leave type:
 * `/hospitals/{hospitalId}/leaveTypes/{leaveTypeId}`
 */
@Keep
@IgnoreExtraProperties
data class LeaveTypeDefinition(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val name: String = "",
    val code: String = "",
    val description: String = "",
    val paid: Boolean = true,
    val applicableDepartmentIds: List<String> = emptyList(),
    val applicableEmploymentTypes: List<String> = emptyList(),
    val eligibilityNotes: String = "",
    val supportingDocumentRequired: Boolean = false,
    val approvalMode: String = LeaveApprovalMode.HR_THEN_ADMIN.name,
    val active: Boolean = true,
    val status: String = CalendarEntityStatus.ACTIVE.name,
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun isActive(): Boolean = active && CalendarEntityStatus.fromRaw(status) == CalendarEntityStatus.ACTIVE
    fun parsedApprovalMode(): LeaveApprovalMode = LeaveApprovalMode.fromRaw(approvalMode)
}

/**
 * Configurable hospital leave policy:
 * `/hospitals/{hospitalId}/leavePolicies/{policyId}`
 */
@Keep
@IgnoreExtraProperties
data class LeavePolicyDefinition(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val leaveTypeId: String = "",
    val leaveTypeName: String = "",
    val leaveCode: String = "",
    val description: String = "",
    val annualEntitlementDays: Double = 0.0,
    val accrualFrequency: String = LeaveAccrualFrequency.YEARLY.name,
    val maxAccumulationDays: Double = 0.0,
    val carryForwardAllowed: Boolean = false,
    val carryForwardLimitDays: Double = 0.0,
    val expiryEnabled: Boolean = false,
    val minApplicationDays: Double = 0.5,
    val maxConsecutiveLeaveDays: Double = 0.0,
    val advanceApplicationNoticeDays: Int = 0,
    val probationEligible: Boolean = false,
    val eligibleEmploymentTypes: List<String> = emptyList(),
    val eligibleDepartmentIds: List<String> = emptyList(),
    val genderEligibility: String? = null,
    val paid: Boolean = true,
    val halfDayAllowed: Boolean = true,
    val backdatedLeaveAllowed: Boolean = false,
    val emergencyLeaveAllowed: Boolean = false,
    val postFactoWindowDays: Int = 0,
    val supportingDocumentRequired: Boolean = false,
    val allowNegativeBalance: Boolean = false,
    val includeHolidaysInLeaveDays: Boolean = false,
    val includeWeeklyOffsInLeaveDays: Boolean = false,
    val maxPendingRequests: Int = 3,
    val effectiveFromIso: String = "",
    val effectiveToIso: String = "",
    val status: String = CalendarEntityStatus.ACTIVE.name,
    val version: Int = 1,
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun isActive(): Boolean = CalendarEntityStatus.fromRaw(status) == CalendarEntityStatus.ACTIVE
    fun parsedAccrualFrequency(): LeaveAccrualFrequency = LeaveAccrualFrequency.fromRaw(accrualFrequency)
}

/**
 * Per-leave-type balance bucket inside an employee's leave balance document.
 */
@Keep
@IgnoreExtraProperties
data class LeaveTypeBalanceBucket(
    val leaveTypeId: String = "",
    val leaveCode: String = "",
    val leaveTypeName: String = "",
    val paid: Boolean = true,
    val openingBalance: Double = 0.0,
    val annualEntitlement: Double = 0.0,
    val accruedLeave: Double = 0.0,
    val carryForward: Double = 0.0,
    val approvedAdjustments: Double = 0.0,
    val approvedLeaveUsed: Double = 0.0,
    val pendingLeave: Double = 0.0,
    val rejectedLeave: Double = 0.0,
    val cancelledLeave: Double = 0.0,
    val availableBalance: Double = 0.0,
    val lastAccrualKey: String? = null,
) {
    /**
     * Exact specification formula:
     * Available = Opening + Accrued + CarryForward + ApprovedAdjustments - ApprovedPaidLeaveUsed
     * (Pending leave is NEVER deducted as approved leave.)
     */
    fun computeAvailable(): Double {
        val paidUsed = if (paid) approvedLeaveUsed else 0.0
        return roundHalf(openingBalance + accruedLeave + carryForward + approvedAdjustments - paidUsed)
    }

    companion object {
        fun roundHalf(v: Double): Double = kotlin.math.round(v * 100.0) / 100.0
    }
}

/**
 * Per-employee leave balance document:
 * `/hospitals/{hospitalId}/leaveBalances/{employeeId}`
 */
@Keep
@IgnoreExtraProperties
data class EmployeeLeaveBalance(
    @DocumentId val employeeId: String = "",
    val hospitalId: String = "",
    val employeeUserId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val departmentId: String = "",
    val leaveYearLabel: String = "",
    val buckets: Map<String, LeaveTypeBalanceBucket> = emptyMap(),
    val updatedByUid: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun totalAvailablePaid(): Double =
        LeaveTypeBalanceBucket.roundHalf(
            buckets.values.filter { it.paid }.sumOf { it.computeAvailable() },
        )

    fun bucketFor(leaveTypeId: String): LeaveTypeBalanceBucket? = buckets[leaveTypeId]
}

/**
 * Immutable append-only leave balance transaction ledger:
 * `/hospitals/{hospitalId}/leaveBalanceTransactions/{transactionId}`
 */
@Keep
@IgnoreExtraProperties
data class LeaveBalanceTransaction(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val employeeId: String = "",
    val employeeUserId: String = "",
    val leaveTypeId: String = "",
    val leaveCode: String = "",
    val leaveYearLabel: String = "",
    val txType: String = LeaveBalanceTxType.MANUAL_ADJUSTMENT.name,
    val deltaDays: Double = 0.0,
    val balanceBefore: Double = 0.0,
    val balanceAfter: Double = 0.0,
    val idempotencyKey: String = "",
    val referenceRequestId: String? = null,
    val reason: String = "",
    val actorUid: String = "",
    val actorLabel: String = "",
    val validationStatus: String = "PENDING_BACKEND_VALIDATION",
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    fun parsedType(): LeaveBalanceTxType = LeaveBalanceTxType.fromRaw(txType)
}

/**
 * Per-date breakdown row calculated using Phase 13 calendar rules.
 */
@Keep
@IgnoreExtraProperties
data class LeaveDayBreakdownItem(
    val dateIso: String = "",
    val weekday: String = "",
    val isHoliday: Boolean = false,
    val holidayName: String? = null,
    val isWeeklyOff: Boolean = false,
    val weeklyOffSource: String? = null,
    val counted: Boolean = true,
    val dayValue: Double = 1.0,
    val note: String = "",
)

/**
 * Roster conflict warning surfaced during leave preview and HR/Admin approval.
 */
@Keep
@IgnoreExtraProperties
data class LeaveRosterConflict(
    val dateIso: String = "",
    val shiftId: String = "",
    val shiftName: String = "",
    val departmentId: String = "",
    val departmentName: String = "",
    val source: String = "DUTY_ROSTER",
    val scheduledCount: Int = 0,
    val minimumRequired: Int = 0,
    val causesShortage: Boolean = false,
)

/**
 * Employee leave request:
 * `/hospitals/{hospitalId}/leaveRequests/{requestId}`
 */
@Keep
@IgnoreExtraProperties
data class LeaveApplication(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val employeeId: String = "",
    val employeeUserId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val departmentId: String = "",
    val departmentName: String = "",
    val leaveTypeId: String = "",
    val leaveCode: String = "",
    val leaveTypeName: String = "",
    val leavePolicyId: String = "",
    val paid: Boolean = true,
    val fromDate: String = "",
    val toDate: String = "",
    val halfDayType: String = LeaveHalfDayType.FULL_DAY.name,
    val totalCalendarDays: Int = 0,
    val applicableLeaveDays: Double = 0.0,
    val reason: String = "",
    val emergency: Boolean = false,
    val postFacto: Boolean = false,
    val backdated: Boolean = false,
    val supportingDocument: SupportingDocumentMeta? = null,
    val documentStatus: String = SupportingDocStatus.NONE.name,
    val requestStatus: String = LeaveRequestStatus.PENDING_HR_VERIFICATION.name,
    val approvalModeSnapshot: String = LeaveApprovalMode.HR_THEN_ADMIN.name,
    val currentApprovalStage: String = "HR_VERIFICATION",
    val submittedByUid: String = "",
    val submittedAtIso: String = "",
    val hrVerifiedByUid: String? = null,
    val hrVerifiedByLabel: String? = null,
    val hrVerifiedAt: Timestamp? = null,
    val hrRemarks: String? = null,
    val adminReviewedByUid: String? = null,
    val adminReviewedByLabel: String? = null,
    val adminReviewedAt: Timestamp? = null,
    val adminRemarks: String? = null,
    val cancellationReason: String? = null,
    val cancelledByUid: String? = null,
    val withdrawalReason: String? = null,
    val balanceDeducted: Boolean = false,
    val payrollImpactStatus: String = "NOT_FINALIZED",
    val payrollAdjustmentRefId: String? = null,
    val validationStatus: String = "PENDING_BACKEND_VALIDATION",
    val hasRosterConflict: Boolean = false,
    val hasShortageRisk: Boolean = false,
    val clientOperationId: String = "",
    @ServerTimestamp val submittedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): LeaveRequestStatus = LeaveRequestStatus.fromRaw(requestStatus)
    fun parsedHalfDay(): LeaveHalfDayType = LeaveHalfDayType.fromRaw(halfDayType)
    fun parsedApprovalMode(): LeaveApprovalMode = LeaveApprovalMode.fromRaw(approvalModeSnapshot)
    fun parsedDocumentStatus(): SupportingDocStatus = SupportingDocStatus.fromRaw(documentStatus)
}

/**
 * Immutable history entry inside `/hospitals/{hospitalId}/leaveRequests/{requestId}/history/{historyId}`.
 */
@Keep
@IgnoreExtraProperties
data class LeaveRequestHistoryEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val requestId: String = "",
    val action: String = "",
    val previousStatus: String? = null,
    val newStatus: String = "",
    val remarks: String? = null,
    val actorUid: String = "",
    val actorLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

/**
 * Idempotent manual leave accrual run record:
 * `/hospitals/{hospitalId}/leaveAccrualRuns/{runId}`
 */
@Keep
@IgnoreExtraProperties
data class LeaveAccrualRun(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val periodKey: String = "",
    val leaveYearLabel: String = "",
    val frequency: String = LeaveAccrualFrequency.MONTHLY.name,
    val policyId: String? = null,
    val employeesProcessed: Int = 0,
    val totalDaysAccrued: Double = 0.0,
    val skippedDuplicates: Int = 0,
    val schedulingStatus: String = "PENDING_BACKEND_SCHEDULING",
    val validationStatus: String = "PENDING_BACKEND_VALIDATION",
    val processedByUid: String = "",
    val processedByLabel: String = "",
    @ServerTimestamp val processedAt: Timestamp? = null,
)

/**
 * Immutable leave audit trail event:
 * `/hospitals/{hospitalId}/leaveAudit/{auditId}`
 */
@Keep
@IgnoreExtraProperties
data class LeaveAuditLog(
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
 * Non-PII aggregate statistics readable by Super Admin:
 * `/hospitals/{hospitalId}/leaveStats/current`
 */
@Keep
@IgnoreExtraProperties
data class LeaveAggregateStats(
    val onLeaveToday: Int = 0,
    val pendingHrVerification: Int = 0,
    val pendingAdminApproval: Int = 0,
    val approvedThisMonth: Int = 0,
    val rejectedRequests: Int = 0,
    val emergencyRequests: Int = 0,
    val unpaidRequests: Int = 0,
    val activePolicies: Int = 0,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class LeaveDashboardMetrics(
    val onLeaveToday: Int = 0,
    val pendingHrVerification: Int = 0,
    val pendingAdminApproval: Int = 0,
    val approvedThisMonth: Int = 0,
    val rejectedRequests: Int = 0,
    val emergencyRequests: Int = 0,
    val unpaidRequests: Int = 0,
)

data class LeaveCalculationResult(
    val totalCalendarDays: Int,
    val applicableLeaveDays: Double,
    val breakdown: List<LeaveDayBreakdownItem>,
    val error: String? = null,
)

data class LeaveTypeFormInput(
    val id: String = "",
    val name: String = "",
    val code: String = "",
    val description: String = "",
    val paid: Boolean = true,
    val applicableDepartmentIds: List<String> = emptyList(),
    val applicableEmploymentTypes: List<String> = emptyList(),
    val eligibilityNotes: String = "",
    val supportingDocumentRequired: Boolean = false,
    val approvalMode: LeaveApprovalMode = LeaveApprovalMode.HR_THEN_ADMIN,
    val active: Boolean = true,
)

data class LeavePolicyFormInput(
    val id: String = "",
    val leaveTypeId: String = "",
    val description: String = "",
    val annualEntitlementDays: String = "0",
    val accrualFrequency: LeaveAccrualFrequency = LeaveAccrualFrequency.YEARLY,
    val maxAccumulationDays: String = "0",
    val carryForwardAllowed: Boolean = false,
    val carryForwardLimitDays: String = "0",
    val expiryEnabled: Boolean = false,
    val minApplicationDays: String = "0.5",
    val maxConsecutiveLeaveDays: String = "0",
    val advanceApplicationNoticeDays: String = "0",
    val probationEligible: Boolean = false,
    val eligibleEmploymentTypes: List<String> = emptyList(),
    val eligibleDepartmentIds: List<String> = emptyList(),
    val genderEligibility: String = "",
    val paid: Boolean = true,
    val halfDayAllowed: Boolean = true,
    val backdatedLeaveAllowed: Boolean = false,
    val emergencyLeaveAllowed: Boolean = false,
    val postFactoWindowDays: String = "0",
    val supportingDocumentRequired: Boolean = false,
    val allowNegativeBalance: Boolean = false,
    val includeHolidaysInLeaveDays: Boolean = false,
    val includeWeeklyOffsInLeaveDays: Boolean = false,
    val maxPendingRequests: String = "3",
    val effectiveFromIso: String = "",
    val effectiveToIso: String = "",
    val active: Boolean = true,
)

data class LeaveApplicationFormInput(
    val leaveTypeId: String = "",
    val fromDate: String = "",
    val toDate: String = "",
    val halfDayType: LeaveHalfDayType = LeaveHalfDayType.FULL_DAY,
    val reason: String = "",
    val emergency: Boolean = false,
    val supportingDocument: SupportingDocumentMeta? = null,
)

data class LeaveDashboardFilter(
    val searchQuery: String = "",
    val departmentId: String? = null,
    val leaveTypeId: String? = null,
    val fromDate: String = "",
    val toDate: String = "",
    val status: LeaveRequestStatus? = null,
)

data class LeaveReportRow(
    val groupLabel: String,
    val count: Int,
    val totalDays: Double,
    val pendingCount: Int,
    val approvedCount: Int,
    val rejectedCount: Int,
)

/**
 * Attendance visibility helper exposed to Phase 16 / Phase 17 calculations
 * without creating duplicate attendance records or mutating GPS/selfie evidence.
 */
data class ApprovedLeaveAttendanceMarker(
    val employeeId: String,
    val dateIso: String,
    val leaveRequestId: String,
    val leaveCode: String,
    val paid: Boolean,
    val halfDayType: LeaveHalfDayType,
    val validationStatus: String = "PENDING_BACKEND_VALIDATION",
)
