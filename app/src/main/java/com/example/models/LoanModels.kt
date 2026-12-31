package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

// -----------------------------------------------------------------------------
// PHASE 23: EMPLOYEE LOAN & ADVANCE MANAGEMENT
// -----------------------------------------------------------------------------

object LoanConstants {
    const val CALCULATION_VERSION = "LOAN_CALC_V1_BIGDECIMAL"
    const val BACKEND_STATUS = "PENDING_BACKEND_VALIDATION"
    const val AUTO_BANK_TRANSFER_STATUS = "NOT_CONFIGURED"
    const val CURRENCY_INR = "INR"
}

@Keep
enum class LoanTransactionType(val label: String) {
    LOAN("Employee Loan"),
    SALARY_ADVANCE("Salary Advance");

    companion object {
        fun fromRaw(raw: String?): LoanTransactionType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: LOAN
    }
}

@Keep
enum class LoanInterestMethod(val label: String) {
    NO_INTEREST("No Interest (0%)"),
    FLAT_INTEREST("Flat Interest"),
    REDUCING_BALANCE("Reducing Balance (EMI)");

    companion object {
        fun fromRaw(raw: String?): LoanInterestMethod =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NO_INTEREST
    }
}

@Keep
enum class LoanApprovalMode(val label: String) {
    ADMIN_ONLY("Admin Only"),
    HR_ONLY("HR Only (Permitted)"),
    HR_THEN_ADMIN("HR Verify, then Admin Approve");

    companion object {
        fun fromRaw(raw: String?): LoanApprovalMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: HR_THEN_ADMIN
    }
}

@Keep
enum class LoanRepaymentPriority(val label: String) {
    INTEREST_FIRST("Interest First"),
    PRINCIPAL_FIRST("Principal First"),
    PROPORTIONAL("Proportional");

    companion object {
        fun fromRaw(raw: String?): LoanRepaymentPriority =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: INTEREST_FIRST
    }
}

@Keep
enum class LoanRecoveryFrequency(val label: String) {
    MONTHLY("Monthly");

    companion object {
        fun fromRaw(raw: String?): LoanRecoveryFrequency =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MONTHLY
    }
}

@Keep
enum class LoanApplicationStatus(val label: String) {
    DRAFT("Draft"),
    SUBMITTED("Submitted"),
    PENDING_HR_VERIFICATION("Pending HR Verification"),
    PENDING_ADMIN_APPROVAL("Pending Admin Approval"),
    APPROVED("Approved"),
    REJECTED("Rejected"),
    CANCELLED("Cancelled"),
    WITHDRAWN("Withdrawn"),
    EXPIRED("Expired");

    val isOpen: Boolean
        get() = this == DRAFT || this == SUBMITTED || this == PENDING_HR_VERIFICATION || this == PENDING_ADMIN_APPROVAL

    companion object {
        fun fromRaw(raw: String?): LoanApplicationStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DRAFT
    }
}

@Keep
enum class LoanDisbursementStatus(val label: String) {
    NOT_DISBURSED("Not Disbursed"),
    PARTIALLY_DISBURSED("Partially Disbursed"),
    FULLY_DISBURSED("Fully Disbursed"),
    CANCELLED("Cancelled");

    companion object {
        fun fromRaw(raw: String?): LoanDisbursementStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NOT_DISBURSED
    }
}

@Keep
enum class LoanInstallmentStatus(val label: String) {
    UPCOMING("Upcoming"),
    DUE("Due"),
    PARTIALLY_PAID("Partially Paid"),
    PAID("Paid"),
    OVERDUE("Overdue"),
    WAIVED("Waived"),
    CANCELLED("Cancelled");

    val isRecoverable: Boolean
        get() = this == DUE || this == PARTIALLY_PAID || this == OVERDUE

    companion object {
        fun fromRaw(raw: String?): LoanInstallmentStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: UPCOMING
    }
}

@Keep
enum class LoanPaymentMethod(val label: String) {
    CASH("Cash"),
    BANK_TRANSFER("Bank Transfer"),
    UPI("UPI"),
    OTHER("Other");

    companion object {
        fun fromRaw(raw: String?): LoanPaymentMethod =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: BANK_TRANSFER
    }
}

@Keep
enum class LoanClosureStatus(val label: String) {
    OPEN("Open"),
    CLOSED("Closed"),
    EARLY_CLOSED("Early Closed"),
    CANCELLED("Cancelled");

    companion object {
        fun fromRaw(raw: String?): LoanClosureStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OPEN
    }
}

@Keep
enum class LoanRecoverySource(val label: String) {
    PAYROLL("Payroll"),
    MANUAL("Manual"),
    ADJUSTMENT("Adjustment"),
    WAIVER("Waiver");

    companion object {
        fun fromRaw(raw: String?): LoanRecoverySource =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MANUAL
    }
}

@Keep
enum class LoanLedgerEntryType(val label: String) {
    DISBURSEMENT("Disbursement"),
    PAYROLL_RECOVERY("Payroll Recovery"),
    MANUAL_REPAYMENT("Manual Repayment"),
    EARLY_REPAYMENT("Early Repayment"),
    ADJUSTMENT("Adjustment"),
    WAIVER("Waiver"),
    CLOSURE("Closure"),
}

@Keep
enum class LoanAuditAction {
    POLICY_CREATED,
    POLICY_UPDATED,
    POLICY_ACTIVATED,
    POLICY_DEACTIVATED,
    APPLICATION_SAVED,
    APPLICATION_SUBMITTED,
    APPLICATION_WITHDRAWN,
    APPLICATION_CANCELLED,
    APPLICATION_HR_VERIFIED,
    APPLICATION_APPROVED,
    APPLICATION_REJECTED,
    LOAN_DISBURSED,
    MANUAL_REPAYMENT_RECORDED,
    PAYROLL_RECOVERY_POSTED,
    LOAN_CLOSED,
}

enum class LoanAdminTab(val label: String) {
    DASHBOARD("Dashboard"),
    POLICIES("Policies"),
    APPLICATIONS("Requests"),
    ACCOUNTS("Accounts"),
    RECOVERY("Recovery"),
    AUDIT("Audit"),
}

enum class LoanEmployeeTab(val label: String) {
    APPLY("Apply"),
    APPLICATIONS("Requests"),
    ACCOUNTS("My Loans"),
    REPAYMENTS("Repayments"),
}

/**
 * Configurable, versioned Loan or Salary Advance policy owned by a hospital.
 * ZERO hardcoded limits, rates, or recovery policies.
 */
@Keep
@IgnoreExtraProperties
data class LoanPolicy(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val policyCode: String = "",
    val policyName: String = "",
    val transactionType: String = LoanTransactionType.LOAN.name,
    val version: Int = 1,
    val enabled: Boolean = false,
    val applicableDepartmentIds: List<String> = emptyList(), // empty = all
    val applicableDesignationIds: List<String> = emptyList(), // empty = all
    val applicableEmploymentTypes: List<String> = emptyList(), // empty = all
    val minEmploymentMonths: Int = 0,
    val minSalaryAmount: String = "0.00",
    val maxLoanAmount: String = "0.00",
    val maxLoanToSalaryRatio: String = "0.00", // 0 = ratio cap disabled
    val minInstallments: Int = 1,
    val maxInstallments: Int = 1,
    val interestEnabled: Boolean = false,
    val interestMethod: String = LoanInterestMethod.NO_INTEREST.name,
    val annualInterestRate: String = "0.00",
    val processingFeeAmount: String = "0.00",
    val earlyRepaymentAllowed: Boolean = true,
    val partialRepaymentAllowed: Boolean = true,
    val allowPartialDisbursement: Boolean = false,
    val allowDuplicateActiveApplications: Boolean = false,
    val allowAdvanceCredit: Boolean = false,
    val closureRequiresZeroBalance: Boolean = true,
    val monthlyPayrollRecoveryEnabled: Boolean = true,
    val maxMonthlyRecoveryAmount: String = "0.00", // 0 = unlimited up to installment
    val recoveryFrequency: String = LoanRecoveryFrequency.MONTHLY.name,
    val repaymentPriority: String = LoanRepaymentPriority.INTEREST_FIRST.name,
    val roundingMode: String = PayrollRoundingMode.HALF_UP.name,
    val defaultDueDayOfMonth: Int = 1,
    val recoveryStartAfterDisbursementOnly: Boolean = true,
    val approvalMode: String = LoanApprovalMode.HR_THEN_ADMIN.name,
    val effectiveFromIso: String = "",
    val effectiveToIso: String = "",
    val active: Boolean = true,
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedType(): LoanTransactionType = LoanTransactionType.fromRaw(transactionType)
    fun parsedInterestMethod(): LoanInterestMethod = LoanInterestMethod.fromRaw(interestMethod)
    fun parsedApprovalMode(): LoanApprovalMode = LoanApprovalMode.fromRaw(approvalMode)
    fun parsedPriority(): LoanRepaymentPriority = LoanRepaymentPriority.fromRaw(repaymentPriority)
    fun parsedRoundingMode(): PayrollRoundingMode = PayrollRoundingMode.fromRaw(roundingMode)
}

@Keep
@IgnoreExtraProperties
data class LoanApplication(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val employeeId: String = "",
    val employeeUserId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val departmentId: String = "",
    val designationId: String = "",
    val employmentType: String = "",
    val transactionType: String = LoanTransactionType.LOAN.name,
    val policyId: String = "",
    val policyName: String = "",
    val policyVersion: Int = 1,
    val policySnapshot: Map<String, String> = emptyMap(),
    val purpose: String = "",
    val requestedAmount: String = "0.00",
    val preferredInstallments: Int = 1,
    val preferredFirstRecoveryMonth: String = "", // YYYY-MM
    val requestedDateIso: String = "",
    val supportingDocTitle: String? = null,
    val supportingDocRef: String? = null, // Metadata only; no binaries stored
    val remarks: String = "",
    val status: String = LoanApplicationStatus.DRAFT.name,
    val approvalModeSnapshot: String = LoanApprovalMode.HR_THEN_ADMIN.name,
    val estimatedInstallment: String = "0.00",
    val estimatedTotalInterest: String = "0.00",
    val estimatedProcessingFee: String = "0.00",
    val estimatedTotalPayable: String = "0.00",
    val basicSalarySnapshot: String = "0.00",
    val grossSalarySnapshot: String = "0.00",
    val existingOutstandingSnapshot: String = "0.00",
    val eligibleAmountSnapshot: String = "0.00",
    val calculationVersion: String = LoanConstants.CALCULATION_VERSION,
    val rejectionReason: String? = null,
    val hrVerifiedByUid: String? = null,
    val hrVerifiedByLabel: String? = null,
    val hrVerifiedAtIso: String? = null,
    val approvedByUid: String? = null,
    val approvedByLabel: String? = null,
    val approvedAtIso: String? = null,
    val linkedLoanId: String? = null,
    val backendValidationStatus: String = LoanConstants.BACKEND_STATUS,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedType(): LoanTransactionType = LoanTransactionType.fromRaw(transactionType)
    fun parsedStatus(): LoanApplicationStatus = LoanApplicationStatus.fromRaw(status)
    fun parsedApprovalMode(): LoanApprovalMode = LoanApprovalMode.fromRaw(approvalModeSnapshot)
}

/**
 * Approved Loan or Salary Advance account + real-time Loan Ledger summary.
 * Retains immutable snapshot of the policy and calculation engine version used at approval.
 */
@Keep
@IgnoreExtraProperties
data class LoanAccount(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val loanNumber: String = "",
    val applicationId: String = "",
    val employeeId: String = "",
    val employeeUserId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val departmentId: String = "",
    val designationId: String = "",
    val transactionType: String = LoanTransactionType.LOAN.name,
    val policyId: String = "",
    val policyName: String = "",
    val policyVersion: Int = 1,
    val policySnapshot: Map<String, String> = emptyMap(),
    val approvedByUid: String = "",
    val approvedByLabel: String = "",
    val approvedAtIso: String = "",
    val interestMethod: String = LoanInterestMethod.NO_INTEREST.name,
    val annualInterestRate: String = "0.00",
    val installmentCount: Int = 1,
    val monthlyInstallmentAmount: String = "0.00",
    val firstRecoveryMonth: String = "", // YYYY-MM
    val dueDayOfMonth: Int = 1,
    val repaymentPriority: String = LoanRepaymentPriority.INTEREST_FIRST.name,
    val roundingMode: String = PayrollRoundingMode.HALF_UP.name,
    val monthlyPayrollRecoveryEnabled: Boolean = true,
    val maxMonthlyRecoveryAmount: String = "0.00",
    val allowPartialDisbursement: Boolean = false,
    val allowEarlyRepayment: Boolean = true,
    val allowPartialRepayment: Boolean = true,
    val allowAdvanceCredit: Boolean = false,
    // Ledger totals (BigDecimal serialized strings, never Float/Double)
    val originalPrincipal: String = "0.00",
    val totalInterest: String = "0.00",
    val processingFee: String = "0.00",
    val totalPayable: String = "0.00",
    val disbursedAmount: String = "0.00",
    val disbursementStatus: String = LoanDisbursementStatus.NOT_DISBURSED.name,
    val totalRepaidPayroll: String = "0.00",
    val totalRepaidManual: String = "0.00",
    val waivedAmount: String = "0.00",
    val advanceCreditAmount: String = "0.00",
    val outstandingPrincipal: String = "0.00",
    val outstandingInterest: String = "0.00",
    val totalOutstanding: String = "0.00",
    val nextDueDateIso: String? = null,
    val closureStatus: String = LoanClosureStatus.OPEN.name,
    val closedAtIso: String? = null,
    val calculationVersion: String = LoanConstants.CALCULATION_VERSION,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedType(): LoanTransactionType = LoanTransactionType.fromRaw(transactionType)
    fun parsedDisbursementStatus(): LoanDisbursementStatus = LoanDisbursementStatus.fromRaw(disbursementStatus)
    fun parsedClosureStatus(): LoanClosureStatus = LoanClosureStatus.fromRaw(closureStatus)
    fun parsedPriority(): LoanRepaymentPriority = LoanRepaymentPriority.fromRaw(repaymentPriority)
    fun parsedInterestMethod(): LoanInterestMethod = LoanInterestMethod.fromRaw(interestMethod)
    fun isDisbursed(): Boolean =
        parsedDisbursementStatus() == LoanDisbursementStatus.PARTIALLY_DISBURSED ||
            parsedDisbursementStatus() == LoanDisbursementStatus.FULLY_DISBURSED
}

@Keep
@IgnoreExtraProperties
data class LoanInstallment(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val loanId: String = "",
    val employeeId: String = "",
    val employeeUserId: String = "",
    val transactionType: String = LoanTransactionType.LOAN.name,
    val installmentNumber: Int = 1,
    val periodCode: String = "", // YYYY-MM
    val dueDateIso: String = "",
    val principalAmount: String = "0.00",
    val interestAmount: String = "0.00",
    val totalInstallmentAmount: String = "0.00",
    val paidPrincipalAmount: String = "0.00",
    val paidInterestAmount: String = "0.00",
    val paidAmount: String = "0.00",
    val remainingAmount: String = "0.00",
    val recoverySource: String? = null,
    val payrollRunIdRef: String? = null,
    val status: String = LoanInstallmentStatus.UPCOMING.name,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): LoanInstallmentStatus = LoanInstallmentStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class LoanDisbursementRecord(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val loanId: String = "",
    val employeeId: String = "",
    val amount: String = "0.00",
    val disbursementDateIso: String = "",
    val paymentMethod: String = LoanPaymentMethod.BANK_TRANSFER.name,
    val paymentReference: String = "",
    val remarks: String = "",
    val recordedByUid: String = "",
    val recordedByLabel: String = "",
    val autoBankTransferStatus: String = LoanConstants.AUTO_BANK_TRANSFER_STATUS,
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class LoanRepaymentRecord(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val loanId: String = "",
    val employeeId: String = "",
    val amount: String = "0.00",
    val principalAllocated: String = "0.00",
    val interestAllocated: String = "0.00",
    val paymentDateIso: String = "",
    val paymentMethod: String = LoanPaymentMethod.BANK_TRANSFER.name,
    val transactionReference: String = "",
    val recoverySource: String = LoanRecoverySource.MANUAL.name,
    val payrollRunId: String? = null,
    val payrollPeriodCode: String? = null,
    val installmentId: String? = null,
    val remarks: String = "",
    val isEarlyRepayment: Boolean = false,
    val recordedByUid: String = "",
    val recordedByLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class LoanLedgerEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val loanId: String = "",
    val employeeId: String = "",
    val transactionType: String = LoanTransactionType.LOAN.name,
    val entryType: String = LoanLedgerEntryType.DISBURSEMENT.name,
    val amount: String = "0.00",
    val principalDelta: String = "0.00",
    val interestDelta: String = "0.00",
    val balanceAfter: String = "0.00",
    val sourceRef: String = "",
    val entryDateIso: String = "",
    val remarks: String = "",
    val actorUid: String = "",
    val actorLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class LoanHistoryEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val entityId: String = "",
    val action: String = "",
    val fromStatus: String = "",
    val toStatus: String = "",
    val remarks: String = "",
    val actorUid: String = "",
    val actorRole: String = "",
    val actorLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class LoanAuditEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val actorUid: String = "",
    val actorRole: String = "",
    val actorLabel: String = "",
    val action: String = "",
    val entityType: String = "",
    val entityId: String = "",
    val summary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

// -----------------------------------------------------------------------------
// PURE UI / ENGINE CONTRACT MODELS
// -----------------------------------------------------------------------------

data class LoanCalculationSummary(
    val principal: String,
    val interestAmount: String,
    val processingFee: String,
    val totalPayable: String,
    val installmentAmount: String,
    val calculationVersion: String = LoanConstants.CALCULATION_VERSION,
    val schedule: List<LoanInstallment> = emptyList(),
)

data class LoanEligibilityResult(
    val eligible: Boolean,
    val eligibleMaxAmount: String,
    val existingOutstanding: String,
    val existingMonthlyRecovery: String,
    val reasons: List<String>,
)

data class LoanAllocationResult(
    val updatedInstallments: List<LoanInstallment>,
    val principalPaid: String,
    val interestPaid: String,
    val advanceCreditAdded: String,
    val newOutstandingPrincipal: String,
    val newOutstandingInterest: String,
    val newTotalOutstanding: String,
    val shouldClose: Boolean,
    val nextDueDateIso: String?,
)

data class LoanPolicyFormInput(
    val editingId: String? = null,
    val policyCode: String = "",
    val policyName: String = "",
    val transactionType: LoanTransactionType = LoanTransactionType.LOAN,
    val enabled: Boolean = true,
    val minEmploymentMonthsText: String = "0",
    val minSalaryText: String = "0.00",
    val maxLoanAmountText: String = "0.00",
    val maxRatioText: String = "0.00",
    val minInstallmentsText: String = "1",
    val maxInstallmentsText: String = "12",
    val interestEnabled: Boolean = false,
    val interestMethod: LoanInterestMethod = LoanInterestMethod.NO_INTEREST,
    val annualInterestRateText: String = "0.00",
    val processingFeeText: String = "0.00",
    val earlyRepaymentAllowed: Boolean = true,
    val partialRepaymentAllowed: Boolean = true,
    val allowPartialDisbursement: Boolean = false,
    val allowDuplicateActive: Boolean = false,
    val allowAdvanceCredit: Boolean = false,
    val monthlyPayrollRecoveryEnabled: Boolean = true,
    val maxMonthlyRecoveryText: String = "0.00",
    val repaymentPriority: LoanRepaymentPriority = LoanRepaymentPriority.INTEREST_FIRST,
    val roundingMode: PayrollRoundingMode = PayrollRoundingMode.HALF_UP,
    val defaultDueDayText: String = "1",
    val approvalMode: LoanApprovalMode = LoanApprovalMode.HR_THEN_ADMIN,
    val effectiveFromIso: String = "",
    val effectiveToIso: String = "",
)

data class LoanApplicationFormInput(
    val transactionType: LoanTransactionType = LoanTransactionType.LOAN,
    val policyId: String = "",
    val purpose: String = "",
    val requestedAmountText: String = "",
    val preferredInstallmentsText: String = "1",
    val preferredFirstRecoveryMonth: String = "",
    val supportingDocTitle: String = "",
    val supportingDocRef: String = "",
    val remarks: String = "",
)

data class LoanAccountingSummary(
    val activeLoansCount: Int = 0,
    val loanTotalPrincipal: String = "0.00",
    val loanTotalOutstanding: String = "0.00",
    val activeAdvancesCount: Int = 0,
    val advanceTotalPrincipal: String = "0.00",
    val advanceTotalOutstanding: String = "0.00",
    val pendingApplicationsCount: Int = 0,
    val undisbursedCount: Int = 0,
)
