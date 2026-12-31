package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

// -----------------------------------------------------------------------------
// PHASE 21: SALARY STRUCTURE & PAYROLL MANAGEMENT ENUMS
// -----------------------------------------------------------------------------

@Keep
enum class SalaryComponentCategory(val label: String) {
    EARNING("Earning"),
    DEDUCTION("Deduction");

    companion object {
        fun fromRaw(raw: String?): SalaryComponentCategory =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: EARNING
    }
}

@Keep
enum class SalaryCalcType(val label: String) {
    FIXED_AMOUNT("Fixed Amount"),
    PERCENTAGE_OF_BASIC("Percentage of Basic"),
    PERCENTAGE_OF_GROSS("Percentage of Gross"),
    FORMULA("Safe Formula");

    companion object {
        fun fromRaw(raw: String?): SalaryCalcType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: FIXED_AMOUNT
    }
}

@Keep
enum class SalaryFrequency(val label: String) {
    MONTHLY("Monthly"),
    DAILY("Daily"),
    HOURLY("Hourly");

    companion object {
        fun fromRaw(raw: String?): SalaryFrequency =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MONTHLY
    }
}

@Keep
enum class PayrollRoundingMode(val label: String) {
    HALF_UP("Half Up (Standard)"),
    HALF_EVEN("Half Even (Banker's)"),
    DOWN("Round Down"),
    UP("Round Up");

    companion object {
        fun fromRaw(raw: String?): PayrollRoundingMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: HALF_UP
    }
}

@Keep
enum class PayrollApprovalMode(val label: String) {
    HR_THEN_ADMIN("HR Verify, then Admin Approve"),
    ADMIN_ONLY("Hospital Admin Only"),
    HR_ONLY("HR Only (with permission)");

    companion object {
        fun fromRaw(raw: String?): PayrollApprovalMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: HR_THEN_ADMIN
    }
}

@Keep
enum class PayrollPeriodStatus(val label: String) {
    OPEN("Open"),
    LOCKED("Locked"),
    CLOSED("Closed"),
    REOPENED("Reopened");

    companion object {
        fun fromRaw(raw: String?): PayrollPeriodStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OPEN
    }
}

@Keep
enum class PayrollWorkflowStatus(val label: String) {
    DRAFT("Draft"),
    CALCULATED("Calculated"),
    PENDING_HR_VERIFICATION("Pending HR Verification"),
    PENDING_ADMIN_APPROVAL("Pending Admin Approval"),
    APPROVED("Approved"),
    REJECTED("Rejected"),
    FINALIZED("Finalized"),
    PAYMENT_PENDING("Payment Pending"),
    PARTIALLY_PAID("Partially Paid"),
    PAID("Paid"),
    ON_HOLD("On Hold"),
    FAILED("Failed"),
    CANCELLED("Cancelled");

    val isLockedOrFinal: Boolean
        get() = this == FINALIZED || this == PAYMENT_PENDING || this == PARTIALLY_PAID || this == PAID

    companion object {
        fun fromRaw(raw: String?): PayrollWorkflowStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DRAFT
    }
}

@Keep
enum class PayrollOutdoorDutyEligibility(val label: String) {
    APPROVED_AND_COMPLETED_ONLY("Approved & Completed Only"),
    APPROVED_ANY("Approved (Flag Incomplete)"),
    EXCLUDE_FROM_PAYROLL("Exclude Outdoor Duty");

    companion object {
        fun fromRaw(raw: String?): PayrollOutdoorDutyEligibility =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: APPROVED_AND_COMPLETED_ONLY
    }
}

@Keep
enum class PayrollOtCrossPeriodPolicy(val label: String) {
    INCLUDE_BY_OT_DATE("By OT Work Date"),
    INCLUDE_BY_APPROVAL_DATE("By Approval Date");

    companion object {
        fun fromRaw(raw: String?): PayrollOtCrossPeriodPolicy =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: INCLUDE_BY_OT_DATE
    }
}

@Keep
enum class PayrollAuditEventType {
    SALARY_COMPONENT_CREATED,
    SALARY_COMPONENT_UPDATED,
    SALARY_STRUCTURE_CREATED,
    SALARY_STRUCTURE_UPDATED,
    SALARY_REVISION_CREATED,
    PAYROLL_PERIOD_CREATED,
    PAYROLL_GENERATED,
    PAYROLL_VERIFIED,
    PAYROLL_APPROVED,
    PAYROLL_REJECTED,
    PAYROLL_FINALIZED,
    PAYROLL_PUT_ON_HOLD,
    PAYROLL_RELEASED,
    PAYROLL_PAYMENT_UPDATED,
}

@Keep
enum class PayrollNotificationCategory {
    PAYROLL_GENERATED,
    PAYROLL_PENDING_VERIFICATION,
    PAYROLL_APPROVED,
    PAYROLL_REJECTED,
    PAYROLL_ON_HOLD,
    PAYROLL_RELEASED,
    PAYROLL_PAYMENT_UPDATED,
}

enum class PayrollAdminTab(val label: String) {
    DASHBOARD("Dashboard"),
    COMPONENTS("Components"),
    STRUCTURES("Structures"),
    PERIODS("Periods"),
    RUNS("Payroll"),
    HOLDS("Holds"),
    REPORTS("Reports"),
    AUDIT("Audit"),
}

enum class PayrollEmployeeTab(val label: String) {
    SUMMARY("Summary"),
    CURRENT_STRUCTURE("Structure"),
    BREAKDOWN("Breakdown"),
    HISTORY("History"),
}

enum class PayrollReportType(val label: String) {
    EMPLOYEE_WISE_SALARY("Employee-wise Salary"),
    DEPARTMENT_WISE_PAYROLL("Department-wise Payroll"),
    MONTHLY_SUMMARY("Monthly Payroll Summary"),
    EARNINGS("Earnings Report"),
    DEDUCTIONS("Deductions Report"),
    NET_SALARY("Net Salary Report"),
    ATTENDANCE_DEDUCTION("Attendance Deduction"),
    OT_EARNINGS("OT Earnings Report"),
    LEAVE_DEDUCTION("Leave Deduction Report"),
    SALARY_HOLD("Salary Hold Report"),
    PAYROLL_APPROVAL("Payroll Approval Report"),
    PAYROLL_ERROR("Payroll Error Report"),
}

// -----------------------------------------------------------------------------
// SUGGESTED COMPONENT NAMES (NOT AUTO-SEEDED / NOT HARDCODED RATES)
// -----------------------------------------------------------------------------
object SuggestedSalaryComponentNames {
    val EARNINGS = listOf(
        "Basic Salary", "HRA", "Dearness Allowance", "Medical Allowance",
        "Travel Allowance", "Conveyance Allowance", "Special Allowance", "Other Allowance",
    )
    val DEDUCTIONS = listOf(
        "Provident Fund (PF)", "ESIC", "Professional Tax (PT)", "TDS",
        "Loan Recovery", "Salary Advance Recovery", "Other Deduction",
    )
}

// -----------------------------------------------------------------------------
// FIRESTORE DOCUMENTS (BigDecimal strings + exact paise Long; NO float math)
// -----------------------------------------------------------------------------

@Keep
@IgnoreExtraProperties
data class PayrollHospitalConfig(
    @DocumentId val id: String = "default",
    val hospitalId: String = "",
    val policyName: String = "",
    val currency: String = "INR",
    val approvalMode: String = PayrollApprovalMode.HR_THEN_ADMIN.name,
    val roundingMode: String = PayrollRoundingMode.HALF_UP.name,
    val decimalScale: Int = 2,
    val requireSeparationOfDuties: Boolean = true,
    val allowNegativeNet: Boolean = false,
    val applyProRataForJoinExit: Boolean = true,
    val deductUnpaidLeave: Boolean = true,
    val includeApprovedOt: Boolean = true,
    val outdoorDutyEligibility: String = PayrollOutdoorDutyEligibility.APPROVED_AND_COMPLETED_ONLY.name,
    val otCrossPeriodPolicy: String = PayrollOtCrossPeriodPolicy.INCLUDE_BY_OT_DATE.name,
    val deductAbsentDays: Boolean = true,
    val halfDayFactor: String = "0.50",
    val workingDaysBasis: Int = 30, // configurable: 0 = actual calendar days in period
    val requireHoldApproval: Boolean = false,
    val loanRecoveryModuleStatus: String = "NOT_CONFIGURED",
    val version: Int = 1,
    val updatedByUid: String = "",
    val updatedByLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedApprovalMode(): PayrollApprovalMode = PayrollApprovalMode.fromRaw(approvalMode)
    fun parsedRoundingMode(): PayrollRoundingMode = PayrollRoundingMode.fromRaw(roundingMode)
    fun parsedOdEligibility(): PayrollOutdoorDutyEligibility =
        PayrollOutdoorDutyEligibility.fromRaw(outdoorDutyEligibility)
    fun parsedOtCrossPolicy(): PayrollOtCrossPeriodPolicy =
        PayrollOtCrossPeriodPolicy.fromRaw(otCrossPeriodPolicy)
}

@Keep
@IgnoreExtraProperties
data class SalaryComponent(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val code: String = "",
    val normalizedCode: String = "",
    val name: String = "",
    val description: String = "",
    val category: String = SalaryComponentCategory.EARNING.name,
    val calculationType: String = SalaryCalcType.FIXED_AMOUNT.name,
    val fixedAmount: String = "0.00", // BigDecimal decimal string
    val percentageValue: String = "0.00", // BigDecimal percentage (e.g. "40.00" for 40%)
    val formulaExpression: String = "",
    val applicableConditions: String = "",
    val taxable: Boolean = true,
    val recurring: Boolean = true,
    val roundingMode: String = PayrollRoundingMode.HALF_UP.name,
    val effectiveFromIso: String = "",
    val effectiveToIso: String = "",
    val active: Boolean = true,
    val referencedInFinalizedPayroll: Boolean = false,
    val version: Int = 1,
    val statutoryNotice: String = "CONFIGURED_ESTIMATE_NOT_LEGAL_TAX_ADVICE",
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedCategory(): SalaryComponentCategory = SalaryComponentCategory.fromRaw(category)
    fun parsedCalcType(): SalaryCalcType = SalaryCalcType.fromRaw(calculationType)
    fun parsedRoundingMode(): PayrollRoundingMode = PayrollRoundingMode.fromRaw(roundingMode)
}

@Keep
@IgnoreExtraProperties
data class SalaryStructureLine(
    val componentId: String = "",
    val componentCode: String = "",
    val componentName: String = "",
    val category: String = SalaryComponentCategory.EARNING.name,
    val calculationType: String = SalaryCalcType.FIXED_AMOUNT.name,
    val configuredValue: String = "0.00", // amount, percentage, or formula string
    val formulaExpression: String = "",
    val estimatedAmount: String = "0.00", // BigDecimal string
    val taxable: Boolean = true,
    val recurring: Boolean = true,
)

@Keep
@IgnoreExtraProperties
data class SalaryStructure(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val structureName: String = "",
    val isTemplate: Boolean = false,
    val employeeId: String = "",
    val employeeUserId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val departmentId: String = "",
    val designationId: String = "",
    val employmentType: String = "",
    val effectiveFromIso: String = "",
    val effectiveToIso: String = "",
    val basicSalary: String = "0.00", // BigDecimal string
    val earnings: List<SalaryStructureLine> = emptyList(),
    val deductions: List<SalaryStructureLine> = emptyList(),
    val grossSalary: String = "0.00",
    val estimatedDeductions: String = "0.00",
    val estimatedNetSalary: String = "0.00",
    val grossPaise: Long = 0L,
    val deductionsPaise: Long = 0L,
    val netPaise: Long = 0L,
    val currency: String = "INR",
    val paymentFrequency: String = SalaryFrequency.MONTHLY.name,
    val status: String = "ACTIVE", // ACTIVE / INACTIVE / SUPERSEDED
    val version: Int = 1,
    val previousStructureId: String? = null,
    val revisionReason: String = "",
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun isActive(): Boolean = status.equals("ACTIVE", ignoreCase = true)
    fun parsedFrequency(): SalaryFrequency = SalaryFrequency.fromRaw(paymentFrequency)
}

@Keep
@IgnoreExtraProperties
data class SalaryStructureHistoryEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val structureId: String = "",
    val employeeId: String = "",
    val version: Int = 1,
    val action: String = "",
    val previousGrossSalary: String = "0.00",
    val newGrossSalary: String = "0.00",
    val previousNetSalary: String = "0.00",
    val newNetSalary: String = "0.00",
    val reason: String = "",
    val actorUid: String = "",
    val actorLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PayrollPeriod(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val periodName: String = "",
    val periodCode: String = "", // e.g., YYYY-MM or custom
    val startDateIso: String = "",
    val endDateIso: String = "",
    val paymentDateIso: String = "",
    val frequency: String = SalaryFrequency.MONTHLY.name,
    val timezoneId: String = "Asia/Kolkata",
    val status: String = PayrollPeriodStatus.OPEN.name,
    val reopenReason: String? = null,
    val reopenedByUid: String? = null,
    val lockedByUid: String? = null,
    val lockedAt: Timestamp? = null,
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): PayrollPeriodStatus = PayrollPeriodStatus.fromRaw(status)
    fun parsedFrequency(): SalaryFrequency = SalaryFrequency.fromRaw(frequency)
}

@Keep
@IgnoreExtraProperties
data class PayrollLineBreakdown(
    val componentId: String = "",
    val componentCode: String = "",
    val componentName: String = "",
    val category: String = SalaryComponentCategory.EARNING.name,
    val calculationType: String = SalaryCalcType.FIXED_AMOUNT.name,
    val amount: String = "0.00",
    val amountPaise: Long = 0L,
    val taxable: Boolean = true,
    val sourceRef: String = "",
    val note: String = "",
)

@Keep
@IgnoreExtraProperties
data class PayrollRun(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val periodId: String = "",
    val periodCode: String = "",
    val periodName: String = "",
    val departmentFilterId: String? = null,
    val version: Int = 1,
    val status: String = PayrollWorkflowStatus.DRAFT.name,
    val approvalModeSnapshot: String = PayrollApprovalMode.HR_THEN_ADMIN.name,
    val validationStatus: String = "PENDING_BACKEND_VALIDATION",
    val employeeCount: Int = 0,
    val failedCount: Int = 0,
    val onHoldCount: Int = 0,
    val paidCount: Int = 0,
    val totalGross: String = "0.00",
    val totalDeductions: String = "0.00",
    val totalNet: String = "0.00",
    val totalGrossPaise: Long = 0L,
    val totalDeductionsPaise: Long = 0L,
    val totalNetPaise: Long = 0L,
    val currency: String = "INR",
    val failedEmployees: List<String> = emptyList(),
    val warningMessages: List<String> = emptyList(),
    val generatedByUid: String = "",
    val generatedByLabel: String = "",
    val hrVerifiedByUid: String? = null,
    val hrVerifiedByLabel: String? = null,
    val hrRemarks: String? = null,
    val adminApprovedByUid: String? = null,
    val adminApprovedByLabel: String? = null,
    val adminRemarks: String? = null,
    val rejectionReason: String? = null,
    val finalizedByUid: String? = null,
    val finalizedAt: Timestamp? = null,
    val idempotencyKey: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): PayrollWorkflowStatus = PayrollWorkflowStatus.fromRaw(status)
    fun parsedApprovalMode(): PayrollApprovalMode = PayrollApprovalMode.fromRaw(approvalModeSnapshot)
}

@Keep
@IgnoreExtraProperties
data class PayrollEmployeeRecord(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val payrollRunId: String = "",
    val periodId: String = "",
    val periodCode: String = "",
    val employeeId: String = "",
    val employeeUserId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val departmentId: String = "",
    val designationId: String = "",
    val salaryStructureId: String = "",
    val salaryStructureVersion: Int = 1,
    val calculationVersion: Int = 1,
    val currency: String = "INR",
    // BigDecimal string totals + exact paise
    val basicSalary: String = "0.00",
    val grossSalary: String = "0.00",
    val totalDeductions: String = "0.00",
    val netSalary: String = "0.00",
    val grossPaise: Long = 0L,
    val deductionsPaise: Long = 0L,
    val netPaise: Long = 0L,
    val otEarnings: String = "0.00",
    val unpaidLeaveDeduction: String = "0.00",
    val attendanceDeduction: String = "0.00",
    val loanRecoveryAmount: String = "0.00",
    // Attendance / Leave summary snapshot
    val totalPeriodDays: Int = 0,
    val payableDays: String = "0.00",
    val presentDays: String = "0.00",
    val absentDays: String = "0.00",
    val halfDays: Int = 0,
    val lateMarks: Int = 0,
    val weeklyOffDays: Int = 0,
    val paidHolidays: Int = 0,
    val unpaidHolidays: Int = 0,
    val approvedCorrectionsCount: Int = 0,
    val outdoorDutyDays: Int = 0,
    val incompleteAttendanceCount: Int = 0,
    val paidLeaveDays: String = "0.00",
    val unpaidLeaveDays: String = "0.00",
    val approvedOtMinutes: Int = 0,
    // Breakdown & Source traceability references
    val earningsBreakdown: List<PayrollLineBreakdown> = emptyList(),
    val deductionsBreakdown: List<PayrollLineBreakdown> = emptyList(),
    val attendanceSourceRefs: List<String> = emptyList(),
    val leaveSourceRefs: List<String> = emptyList(),
    val otSourceRefs: List<String> = emptyList(),
    val outdoorDutySourceRefs: List<String> = emptyList(),
    val adjustmentRefs: List<String> = emptyList(),
    val loanRecoveryRefs: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    // Status & hold
    val approvalStatus: String = PayrollWorkflowStatus.CALCULATED.name,
    val paymentStatus: String = PayrollWorkflowStatus.PAYMENT_PENDING.name,
    val onHold: Boolean = false,
    val holdReason: String? = null,
    val holdRecordId: String? = null,
    val paidAmount: String = "0.00",
    val paidDateIso: String? = null,
    val validationStatus: String = "PENDING_BACKEND_VALIDATION",
    val calculatedAtIso: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedApprovalStatus(): PayrollWorkflowStatus = PayrollWorkflowStatus.fromRaw(approvalStatus)
    fun parsedPaymentStatus(): PayrollWorkflowStatus = PayrollWorkflowStatus.fromRaw(paymentStatus)
}

@Keep
@IgnoreExtraProperties
data class PayrollRunHistoryEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val payrollRunId: String = "",
    val fromStatus: String = "",
    val toStatus: String = "",
    val action: String = "",
    val remarks: String = "",
    val actorUid: String = "",
    val actorRole: String = "",
    val actorLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class SalaryHoldRecord(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val payrollRunId: String = "",
    val employeePayrollId: String = "",
    val employeeId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val periodCode: String = "",
    val action: String = "HOLD", // HOLD / RELEASE
    val reason: String = "",
    val remarks: String = "",
    val originalNetSalary: String = "0.00",
    val actorUid: String = "",
    val actorLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PayrollAuditEntry(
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

/** Non-PII hospital-level aggregate counts only (never individual salaries). */
@Keep
@IgnoreExtraProperties
data class PayrollAggregateStats(
    val totalPeriods: Int = 0,
    val totalRuns: Int = 0,
    val draftRuns: Int = 0,
    val pendingApprovalRuns: Int = 0,
    val finalizedRuns: Int = 0,
    val employeesOnHold: Int = 0,
    val activeComponents: Int = 0,
    val activeStructures: Int = 0,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

// -----------------------------------------------------------------------------
// OPTIONAL LOAN / ADVANCE RECOVERY CONTRACT (Phase 23 integration hook)
// -----------------------------------------------------------------------------
data class ApprovedLoanRecoveryItem(
    val loanRefId: String,
    val employeeId: String,
    val label: String,
    val monthlyRecoveryAmount: String,
    val outstandingBalance: String,
    val recoveryStartPeriodCode: String,
    val approved: Boolean,
    val transactionType: String = "LOAN",
    val installmentId: String = "",
    val principalComponent: String = "0.00",
    val interestComponent: String = "0.00",
    val payrollPeriodCode: String = "",
    val disbursed: Boolean = true,
)

// -----------------------------------------------------------------------------
// UI FORM INPUTS & REPORT MODELS
// -----------------------------------------------------------------------------
data class SalaryComponentFormInput(
    val editingId: String? = null,
    val code: String = "",
    val name: String = "",
    val description: String = "",
    val category: SalaryComponentCategory = SalaryComponentCategory.EARNING,
    val calculationType: SalaryCalcType = SalaryCalcType.FIXED_AMOUNT,
    val fixedAmountText: String = "0.00",
    val percentageValueText: String = "0.00",
    val formulaExpression: String = "",
    val applicableConditions: String = "",
    val taxable: Boolean = true,
    val recurring: Boolean = true,
    val roundingMode: PayrollRoundingMode = PayrollRoundingMode.HALF_UP,
    val effectiveFromIso: String = "",
    val effectiveToIso: String = "",
    val active: Boolean = true,
)

data class SalaryStructureFormInput(
    val editingId: String? = null,
    val previousStructureId: String? = null,
    val structureName: String = "",
    val isTemplate: Boolean = false,
    val employeeId: String = "",
    val effectiveFromIso: String = "",
    val effectiveToIso: String = "",
    val basicSalaryText: String = "",
    val selectedComponentIds: Set<String> = emptySet(),
    val componentOverrides: Map<String, String> = emptyMap(),
    val paymentFrequency: SalaryFrequency = SalaryFrequency.MONTHLY,
    val revisionReason: String = "",
)

data class PayrollPeriodFormInput(
    val periodName: String = "",
    val periodCode: String = "",
    val startDateIso: String = "",
    val endDateIso: String = "",
    val paymentDateIso: String = "",
    val frequency: SalaryFrequency = SalaryFrequency.MONTHLY,
    val timezoneId: String = "Asia/Kolkata",
)

data class PayrollPolicyFormInput(
    val policyName: String = "",
    val approvalMode: PayrollApprovalMode = PayrollApprovalMode.HR_THEN_ADMIN,
    val roundingMode: PayrollRoundingMode = PayrollRoundingMode.HALF_UP,
    val requireSeparationOfDuties: Boolean = true,
    val allowNegativeNet: Boolean = false,
    val applyProRataForJoinExit: Boolean = true,
    val deductUnpaidLeave: Boolean = true,
    val includeApprovedOt: Boolean = true,
    val deductAbsentDays: Boolean = true,
    val halfDayFactorText: String = "0.50",
    val workingDaysBasisText: String = "30",
    val outdoorDutyEligibility: PayrollOutdoorDutyEligibility = PayrollOutdoorDutyEligibility.APPROVED_AND_COMPLETED_ONLY,
    val otCrossPeriodPolicy: PayrollOtCrossPeriodPolicy = PayrollOtCrossPeriodPolicy.INCLUDE_BY_OT_DATE,
)

data class PayrollKpiMetrics(
    val totalEmployees: Int = 0,
    val payrollGenerated: Int = 0,
    val totalGross: String = "0.00",
    val totalDeductions: String = "0.00",
    val totalNet: String = "0.00",
    val pendingApprovals: Int = 0,
    val salaryOnHold: Int = 0,
    val paymentPending: Int = 0,
    val paidEmployees: Int = 0,
)

data class PayrollReportRow(
    val col1: String,
    val col2: String,
    val col3: String,
    val col4: String,
    val col5: String = "",
)

data class PayrollAttendanceSummary(
    val employeeId: String,
    val totalPeriodDays: Int,
    val presentDays: String,
    val absentDays: String,
    val halfDays: Int,
    val lateMarks: Int,
    val weeklyOffDays: Int,
    val paidHolidays: Int,
    val unpaidHolidays: Int,
    val approvedCorrectionsCount: Int,
    val outdoorDutyDays: Int,
    val incompleteAttendanceCount: Int,
    val paidLeaveDays: String,
    val unpaidLeaveDays: String,
    val approvedOtMinutes: Int,
    val otEarnings: String,
    val attendanceSourceRefs: List<String>,
    val leaveSourceRefs: List<String>,
    val otSourceRefs: List<String>,
    val outdoorDutySourceRefs: List<String>,
    val adjustmentRefs: List<String>,
    val warnings: List<String>,
    val hasBlockingIssue: Boolean = false,
)

data class PayrollCalculationResult(
    val record: PayrollEmployeeRecord,
    val warnings: List<String>,
    val error: String? = null,
)
