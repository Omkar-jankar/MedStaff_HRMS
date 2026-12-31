package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

// -----------------------------------------------------------------------------
// PHASE 24: RESIGNATION & EXIT MANAGEMENT
// -----------------------------------------------------------------------------

object ExitConstants {
    const val CALCULATION_VERSION = "EXIT_CALC_V1_BIGDECIMAL"
    const val BACKEND_STATUS = "PENDING_BACKEND_VALIDATION"
    const val STORAGE_STATUS = "PENDING_STORAGE"
    const val AUTO_BANK_TRANSFER_STATUS = "NOT_CONFIGURED"
    const val PUSH_NOTIFICATION_STATUS = "NOT_CONFIGURED"
    const val CURRENCY_INR = "INR"
}

@Keep
enum class ExitPolicyStatus(val label: String) {
    DRAFT("Draft"),
    ACTIVE("Active"),
    INACTIVE("Inactive"),
    ARCHIVED("Archived");

    companion object {
        fun fromRaw(raw: String?): ExitPolicyStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DRAFT
    }
}

@Keep
enum class NoticePeriodUnit(val label: String) {
    DAYS("Days"),
    MONTHS("Months");

    companion object {
        fun fromRaw(raw: String?): NoticePeriodUnit =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DAYS
    }
}

@Keep
enum class NoticeDayCalculationMode(val label: String) {
    CALENDAR_DAYS("Calendar Days"),
    WORKING_DAYS("Working Days (excl. Holidays & Weekly Off)");

    companion object {
        fun fromRaw(raw: String?): NoticeDayCalculationMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CALENDAR_DAYS
    }
}

@Keep
enum class ExitApprovalMode(val label: String) {
    ADMIN_ONLY("Admin Only"),
    HR_ONLY("HR Only (Permitted)"),
    HR_THEN_ADMIN("HR Verify, then Admin Approve");

    companion object {
        fun fromRaw(raw: String?): ExitApprovalMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: HR_THEN_ADMIN
    }
}

@Keep
enum class ResignationStatus(val label: String) {
    DRAFT("Draft"),
    SUBMITTED("Submitted"),
    PENDING_HR_REVIEW("Pending HR Review"),
    PENDING_ADMIN_APPROVAL("Pending Admin Approval"),
    APPROVED("Approved"),
    REJECTED("Rejected"),
    WITHDRAWAL_REQUESTED("Withdrawal Requested"),
    WITHDRAWN("Withdrawn"),
    CANCELLED("Cancelled"),
    COMPLETED("Completed");

    val isActiveWorkflow: Boolean
        get() = this == DRAFT || this == SUBMITTED || this == PENDING_HR_REVIEW ||
            this == PENDING_ADMIN_APPROVAL || this == APPROVED || this == WITHDRAWAL_REQUESTED

    companion object {
        fun fromRaw(raw: String?): ResignationStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DRAFT
    }
}

@Keep
enum class NoticePeriodStatus(val label: String) {
    NOT_STARTED("Not Started"),
    IN_PROGRESS("In Progress"),
    COMPLETED("Completed"),
    WAIVED("Waived"),
    EARLY_RELEASE_APPROVED("Early Release Approved"),
    BUYOUT_PENDING("Buyout Pending"),
    BUYOUT_APPROVED("Buyout Approved"),
    EXEMPTED("Exempted");

    companion object {
        fun fromRaw(raw: String?): NoticePeriodStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NOT_STARTED
    }
}

@Keep
enum class HandoverTaskStatus(val label: String) {
    PENDING("Pending"),
    IN_PROGRESS("In Progress"),
    SUBMITTED("Submitted"),
    UNDER_REVIEW("Under Review"),
    APPROVED("Approved"),
    REJECTED("Rejected"),
    COMPLETED("Completed");

    val isDone: Boolean get() = this == APPROVED || this == COMPLETED

    companion object {
        fun fromRaw(raw: String?): HandoverTaskStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDING
    }
}

@Keep
enum class AssetReturnStatus(val label: String) {
    PENDING("Pending Return"),
    RETURNED("Returned"),
    DAMAGED("Damaged"),
    MISSING("Missing"),
    WAIVED("Waived");

    val isResolved: Boolean get() = this == RETURNED || this == WAIVED

    companion object {
        fun fromRaw(raw: String?): AssetReturnStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDING
    }
}

@Keep
enum class ClearanceStatus(val label: String) {
    PENDING("Pending"),
    IN_PROGRESS("In Progress"),
    CLEARED("Cleared"),
    REJECTED("Rejected"),
    WAIVED("Waived");

    val isSatisfied: Boolean get() = this == CLEARED || this == WAIVED

    companion object {
        fun fromRaw(raw: String?): ClearanceStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDING
    }
}

@Keep
enum class FinalSettlementStatus(val label: String) {
    NOT_STARTED("Not Started"),
    DRAFT("Draft"),
    PENDING_HR_APPROVAL("Pending HR Approval"),
    PENDING_ADMIN_APPROVAL("Pending Admin Approval"),
    APPROVED("Approved"),
    FINALIZED("Finalized"),
    PARTIALLY_PAID("Partially Paid"),
    PAID("Paid"),
    CANCELLED("Cancelled");

    val isImmutableSnapshot: Boolean
        get() = this == FINALIZED || this == PARTIALLY_PAID || this == PAID

    companion object {
        fun fromRaw(raw: String?): FinalSettlementStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NOT_STARTED
    }
}

@Keep
enum class ExitBuyoutSalaryBasis(val label: String) {
    GROSS_MONTHLY("Gross Monthly Salary"),
    BASIC_MONTHLY("Basic Monthly Salary"),
    CONFIGURED_COMPONENTS("Selected Salary Components");

    companion object {
        fun fromRaw(raw: String?): ExitBuyoutSalaryBasis =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: GROSS_MONTHLY
    }
}

@Keep
enum class ExitLoanRecoveryRule(val label: String) {
    INSTALLMENT_ONLY("Only Due Installments"),
    POLICY_APPROVED_FULL_RECOVERY("Policy-Approved Full Outstanding"),
    MANUAL_SELECTION("Authorized Manual Recovery Only");

    companion object {
        fun fromRaw(raw: String?): ExitLoanRecoveryRule =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MANUAL_SELECTION
    }
}

@Keep
enum class ExitDocumentType(val label: String, val requiresFinalizedExit: Boolean = false) {
    RESIGNATION_ACKNOWLEDGEMENT("Resignation Acknowledgement", false),
    RESIGNATION_APPROVAL_LETTER("Resignation Approval Letter", false),
    NOTICE_PERIOD_LETTER("Notice Period Letter", false),
    EARLY_RELEASE_LETTER("Early Release Letter", false),
    HANDOVER_COMPLETION_CERTIFICATE("Handover Completion Certificate", false),
    ASSET_RETURN_ACKNOWLEDGEMENT("Asset Return Acknowledgement", false),
    NO_DUES_CERTIFICATE("No-Dues Certificate", true),
    RELIEVING_LETTER("Relieving Letter", true),
    EXPERIENCE_CERTIFICATE("Experience Certificate", true),
    FULL_FINAL_SETTLEMENT_STATEMENT("Full & Final Settlement Statement", true);

    companion object {
        fun fromRaw(raw: String?): ExitDocumentType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: RESIGNATION_ACKNOWLEDGEMENT
    }
}

@Keep
enum class ExitReportType(val label: String) {
    RESIGNATION_SUMMARY("Resignation Summary"),
    PENDING_RESIGNATION_APPROVALS("Pending Resignation Approvals"),
    EMPLOYEE_NOTICE_PERIOD("Employee Notice Period"),
    UPCOMING_EXITS("Upcoming Exits"),
    COMPLETED_EXITS("Completed Exits"),
    WITHDRAWN_RESIGNATIONS("Withdrawn Resignations"),
    DEPARTMENT_WISE_ATTRITION("Department-Wise Attrition"),
    HANDOVER_PENDING("Handover Pending"),
    ASSET_RETURN_PENDING("Asset Return Pending"),
    NO_DUES_CLEARANCE("No-Dues Clearance"),
    FINAL_SETTLEMENT_REGISTER("Full & Final Settlement Register"),
    NOTICE_BUYOUT_REPORT("Notice Buyout Report"),
    LOAN_RECOVERY_ON_EXIT("Loan Recovery on Exit"),
    EXIT_REASON_ANALYSIS("Exit Reason Analysis"),
    EXIT_INTERVIEW_COMPLETION("Exit Interview Completion");

    companion object {
        fun fromRaw(raw: String?): ExitReportType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: RESIGNATION_SUMMARY
    }
}

@Keep
enum class ExitAuditEvent(val label: String) {
    RESIGNATION_POLICY_CREATED("Resignation Policy Created"),
    RESIGNATION_POLICY_UPDATED("Resignation Policy Updated"),
    RESIGNATION_SUBMITTED("Resignation Submitted"),
    RESIGNATION_REVIEWED("Resignation Reviewed"),
    RESIGNATION_APPROVED("Resignation Approved"),
    RESIGNATION_REJECTED("Resignation Rejected"),
    RESIGNATION_WITHDRAWN("Resignation Withdrawn"),
    NOTICE_PERIOD_MODIFIED("Notice Period Modified"),
    EARLY_RELEASE_APPROVED("Early Release Approved"),
    NOTICE_BUYOUT_CALCULATED("Notice Buyout Calculated"),
    HANDOVER_TASK_UPDATED("Handover Task Updated"),
    ASSET_RETURN_RECORDED("Asset Return Recorded"),
    EXIT_INTERVIEW_SUBMITTED("Exit Interview Submitted"),
    CLEARANCE_UPDATED("No-Dues Clearance Updated"),
    FINAL_SETTLEMENT_CREATED("Final Settlement Created"),
    FINAL_SETTLEMENT_FINALIZED("Final Settlement Finalized"),
    EXIT_DOCUMENT_GENERATED("Exit Document Generated"),
    EMPLOYEE_EXIT_COMPLETED("Employee Exit Completed"),
    EMPLOYEE_REINSTATED("Employee Reinstated"),
}

@Keep
@IgnoreExtraProperties
data class ResignationPolicy(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val policyCode: String = "",
    val name: String = "",
    val version: Int = 1,
    val enabled: Boolean = false,
    val status: String = ExitPolicyStatus.DRAFT.name,
    val applicableDepartmentIds: List<String> = emptyList(),
    val applicableDesignationIds: List<String> = emptyList(),
    val applicableEmploymentTypes: List<String> = emptyList(),
    val minServiceMonths: Int = 0,
    val standardNoticeValue: Int = 0,
    val standardNoticeUnit: String = NoticePeriodUnit.DAYS.name,
    val noticeDayCalcMode: String = NoticeDayCalculationMode.CALENDAR_DAYS.name,
    val noticeWaiverAllowed: Boolean = false,
    val noticeBuyoutAllowed: Boolean = false,
    val buyoutSalaryBasis: String = ExitBuyoutSalaryBasis.GROSS_MONTHLY.name,
    val buyoutComponentCodes: List<String> = emptyList(),
    val buyoutDailyDivisor: String = "0",
    val buyoutRoundingMode: String = PayrollRoundingMode.HALF_UP.name,
    val earlyReleaseAllowed: Boolean = false,
    val withdrawalAllowed: Boolean = false,
    val withdrawalDeadlineDaysBeforeLwd: Int = 0,
    val approvalMode: String = ExitApprovalMode.HR_THEN_ADMIN.name,
    val handoverMandatory: Boolean = false,
    val assetReturnMandatory: Boolean = false,
    val exitInterviewMandatory: Boolean = false,
    val noDuesClearanceMandatory: Boolean = false,
    val defaultClearanceDepartments: List<String> = emptyList(),
    val defaultHandoverTitles: List<String> = emptyList(),
    val defaultAssetCategories: List<String> = emptyList(),
    val leaveEncashmentEnabled: Boolean = false,
    val leaveEncashmentComponentCodes: List<String> = emptyList(),
    val leaveEncashmentDailyDivisor: String = "0",
    val eligibleLeaveTypeCodes: List<String> = emptyList(),
    val loanRecoveryRule: String = ExitLoanRecoveryRule.MANUAL_SELECTION.name,
    val settlementRoundingMode: String = PayrollRoundingMode.HALF_UP.name,
    val effectiveFromIso: String = "",
    val effectiveToIso: String = "",
    val notes: String = "",
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): ExitPolicyStatus = ExitPolicyStatus.fromRaw(status)
    fun parsedNoticeUnit(): NoticePeriodUnit = NoticePeriodUnit.fromRaw(standardNoticeUnit)
    fun parsedCalcMode(): NoticeDayCalculationMode = NoticeDayCalculationMode.fromRaw(noticeDayCalcMode)
    fun parsedApprovalMode(): ExitApprovalMode = ExitApprovalMode.fromRaw(approvalMode)
    fun parsedBuyoutBasis(): ExitBuyoutSalaryBasis = ExitBuyoutSalaryBasis.fromRaw(buyoutSalaryBasis)
    fun parsedLoanRecoveryRule(): ExitLoanRecoveryRule = ExitLoanRecoveryRule.fromRaw(loanRecoveryRule)
    fun toSnapshotMap(): Map<String, String> = mapOf(
        "policyId" to id,
        "policyCode" to policyCode,
        "policyName" to name,
        "policyVersion" to version.toString(),
        "standardNoticeValue" to standardNoticeValue.toString(),
        "standardNoticeUnit" to standardNoticeUnit,
        "noticeDayCalcMode" to noticeDayCalcMode,
        "noticeWaiverAllowed" to noticeWaiverAllowed.toString(),
        "noticeBuyoutAllowed" to noticeBuyoutAllowed.toString(),
        "buyoutSalaryBasis" to buyoutSalaryBasis,
        "buyoutDailyDivisor" to buyoutDailyDivisor,
        "buyoutRoundingMode" to buyoutRoundingMode,
        "earlyReleaseAllowed" to earlyReleaseAllowed.toString(),
        "withdrawalAllowed" to withdrawalAllowed.toString(),
        "withdrawalDeadlineDaysBeforeLwd" to withdrawalDeadlineDaysBeforeLwd.toString(),
        "approvalMode" to approvalMode,
        "handoverMandatory" to handoverMandatory.toString(),
        "assetReturnMandatory" to assetReturnMandatory.toString(),
        "exitInterviewMandatory" to exitInterviewMandatory.toString(),
        "noDuesClearanceMandatory" to noDuesClearanceMandatory.toString(),
        "leaveEncashmentEnabled" to leaveEncashmentEnabled.toString(),
        "leaveEncashmentDailyDivisor" to leaveEncashmentDailyDivisor,
        "loanRecoveryRule" to loanRecoveryRule,
        "settlementRoundingMode" to settlementRoundingMode,
    )
}

@Keep
@IgnoreExtraProperties
data class ResignationApplication(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val applicationNumber: String = "",
    val employeeId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val employeeUserId: String = "",
    val departmentId: String = "",
    val designationId: String = "",
    val employmentType: String = "",
    val joiningDateIso: String = "",
    val policyId: String = "",
    val policyVersion: Int = 1,
    val policyName: String = "",
    val policySnapshot: Map<String, String> = emptyMap(),
    val resignationDateIso: String = "",
    val reasonCategory: String = "",
    val reasonDetail: String = "",
    val employeeRemarks: String = "",
    val requiredNoticeValue: Int = 0,
    val requiredNoticeUnit: String = NoticePeriodUnit.DAYS.name,
    val calculatedNoticeDays: Int = 0,
    val proposedLastWorkingDateIso: String = "",
    val confirmedLastWorkingDateIso: String = "",
    val withdrawalReason: String = "",
    val withdrawalRequestedAtIso: String = "",
    val status: String = ResignationStatus.DRAFT.name,
    val hrVerifiedByUid: String = "",
    val hrRemarks: String = "",
    val hrVerifiedAtIso: String = "",
    val adminDecidedByUid: String = "",
    val adminRemarks: String = "",
    val adminDecidedAtIso: String = "",
    val rejectionRemarks: String = "",
    val linkedExitId: String = "",
    val backendStatus: String = ExitConstants.BACKEND_STATUS,
    val version: Int = 1,
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): ResignationStatus = ResignationStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class EmployeeExitRecord(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val exitNumber: String = "",
    val resignationApplicationId: String = "",
    val employeeId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val employeeUserId: String = "",
    val departmentId: String = "",
    val designationId: String = "",
    val policyId: String = "",
    val policyVersion: Int = 1,
    val policySnapshot: Map<String, String> = emptyMap(),
    val resignationDateIso: String = "",
    val expectedLastWorkingDateIso: String = "",
    val actualLastWorkingDateIso: String = "",
    val exitCompletionDateIso: String = "",
    val exitStatus: String = ResignationStatus.APPROVED.name,
    val handoverMandatory: Boolean = false,
    val assetReturnMandatory: Boolean = false,
    val exitInterviewMandatory: Boolean = false,
    val noDuesClearanceMandatory: Boolean = false,
    val handoverCompleted: Boolean = false,
    val assetReturnCompleted: Boolean = false,
    val exitInterviewCompleted: Boolean = false,
    val noDuesCompleted: Boolean = false,
    val finalSettlementId: String = "",
    val finalSettlementStatus: String = FinalSettlementStatus.NOT_STARTED.name,
    val completedByUid: String = "",
    val reinstated: Boolean = false,
    val reinstatedByUid: String = "",
    val reinstatedAtIso: String = "",
    val reinstatementReason: String = "",
    val notes: String = "",
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): ResignationStatus = ResignationStatus.fromRaw(exitStatus)
}

@Keep
@IgnoreExtraProperties
data class NoticePeriodRecord(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val exitId: String = "",
    val resignationApplicationId: String = "",
    val employeeId: String = "",
    val employeeName: String = "",
    val employeeUserId: String = "",
    val startDateIso: String = "",
    val requiredNoticeValue: Int = 0,
    val requiredNoticeUnit: String = NoticePeriodUnit.DAYS.name,
    val calcMode: String = NoticeDayCalculationMode.CALENDAR_DAYS.name,
    val requiredDays: Int = 0,
    val servedDays: Int = 0,
    val remainingDays: Int = 0,
    val waivedDays: Int = 0,
    val extendedDays: Int = 0,
    val expectedLastWorkingDateIso: String = "",
    val confirmedLastWorkingDateIso: String = "",
    val buyoutRequested: Boolean = false,
    val buyoutApproved: Boolean = false,
    val buyoutUnservedDays: Int = 0,
    val buyoutDailyRate: String = "0.00",
    val buyoutAmount: String = "0.00",
    val buyoutFormulaSnapshot: String = "",
    val earlyReleaseRequested: Boolean = false,
    val earlyReleaseApproved: Boolean = false,
    val modificationReason: String = "",
    val approvedByUid: String = "",
    val status: String = NoticePeriodStatus.IN_PROGRESS.name,
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): NoticePeriodStatus = NoticePeriodStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class HandoverTask(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val exitId: String = "",
    val resignationApplicationId: String = "",
    val employeeId: String = "",
    val employeeName: String = "",
    val employeeUserId: String = "",
    val title: String = "",
    val description: String = "",
    val departmentId: String = "",
    val responsibleEmployeeId: String = "",
    val responsibleName: String = "",
    val dueDateIso: String = "",
    val status: String = HandoverTaskStatus.PENDING.name,
    val employeeSubmissionNote: String = "",
    val attachmentMetadataName: String = "",
    val attachmentStorageStatus: String = ExitConstants.STORAGE_STATUS,
    val reviewerUid: String = "",
    val reviewerRemarks: String = "",
    val reviewedAtIso: String = "",
    val mandatory: Boolean = true,
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): HandoverTaskStatus = HandoverTaskStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class AssetReturnRecord(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val exitId: String = "",
    val resignationApplicationId: String = "",
    val employeeId: String = "",
    val employeeName: String = "",
    val employeeUserId: String = "",
    val assetCategory: String = "",
    val assetName: String = "",
    val serialOrTagNumber: String = "",
    val issuedDateIso: String = "",
    val issuedCondition: String = "",
    val returnDueDateIso: String = "",
    val returnedDateIso: String = "",
    val returnedCondition: String = "",
    val status: String = AssetReturnStatus.PENDING.name,
    val damageOrMissingRemarks: String = "",
    val recoveryReferenceId: String = "",
    val estimatedRecoveryAmount: String = "0.00",
    val verifiedByUid: String = "",
    val verifiedAtIso: String = "",
    val mandatory: Boolean = true,
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): AssetReturnStatus = AssetReturnStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class ExitInterviewConfig(
    @DocumentId val id: String = "default",
    val hospitalId: String = "",
    val enabled: Boolean = false,
    val mandatory: Boolean = false,
    val questions: List<String> = emptyList(),
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ExitInterviewResponse(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val exitId: String = "",
    val resignationApplicationId: String = "",
    val employeeId: String = "",
    val employeeName: String = "",
    val employeeUserId: String = "",
    val primaryReason: String = "",
    val wouldRecommend: String = "",
    val answers: Map<String, String> = emptyMap(),
    val confidentialComments: String = "",
    val submitted: Boolean = false,
    val submittedAtIso: String = "",
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ExitClearanceItem(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val exitId: String = "",
    val resignationApplicationId: String = "",
    val employeeId: String = "",
    val employeeName: String = "",
    val employeeUserId: String = "",
    val departmentName: String = "",
    val checklistDescription: String = "",
    val mandatory: Boolean = true,
    val status: String = ClearanceStatus.PENDING.name,
    val remarks: String = "",
    val clearedByUid: String = "",
    val clearedAtIso: String = "",
    val pendingFinancialDues: String = "0.00",
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): ClearanceStatus = ClearanceStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class SettlementLineItem(
    val code: String = "",
    val label: String = "",
    val category: String = "EARNING", // EARNING | DEDUCTION
    val amount: String = "0.00",
    val sourceRef: String = "",
    val formulaNote: String = "",
    val manualAdjustment: Boolean = false,
)

@Keep
@IgnoreExtraProperties
data class FinalSettlementRecord(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val settlementNumber: String = "",
    val exitId: String = "",
    val resignationApplicationId: String = "",
    val employeeId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val employeeUserId: String = "",
    val departmentId: String = "",
    val currency: String = ExitConstants.CURRENCY_INR,
    val calculationVersion: String = ExitConstants.CALCULATION_VERSION,
    val lastWorkingDateIso: String = "",
    val policySnapshot: Map<String, String> = emptyMap(),
    val earnings: List<SettlementLineItem> = emptyList(),
    val deductions: List<SettlementLineItem> = emptyList(),
    val totalEarnings: String = "0.00",
    val totalDeductions: String = "0.00",
    val netPayable: String = "0.00",
    val pendingSalaryAmount: String = "0.00",
    val approvedOtAmount: String = "0.00",
    val leaveEncashmentDays: String = "0.00",
    val leaveEncashmentAmount: String = "0.00",
    val loanRecoveryAmount: String = "0.00",
    val advanceRecoveryAmount: String = "0.00",
    val noticeBuyoutAmount: String = "0.00",
    val recoveredLoanIds: List<String> = emptyList(),
    val paidAmount: String = "0.00",
    val paymentReference: String = "",
    val paymentDateIso: String = "",
    val adjustmentOfSettlementId: String = "",
    val status: String = FinalSettlementStatus.DRAFT.name,
    val hrApprovedByUid: String = "",
    val hrApprovedAtIso: String = "",
    val adminApprovedByUid: String = "",
    val adminApprovedAtIso: String = "",
    val finalizedByUid: String = "",
    val finalizedAtIso: String = "",
    val remarks: String = "",
    val bankTransferStatus: String = ExitConstants.AUTO_BANK_TRANSFER_STATUS,
    val backendStatus: String = ExitConstants.BACKEND_STATUS,
    val version: Int = 1,
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): FinalSettlementStatus = FinalSettlementStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class ExitDocumentRecord(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val exitId: String = "",
    val resignationApplicationId: String = "",
    val employeeId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val employeeUserId: String = "",
    val documentType: String = ExitDocumentType.RESIGNATION_ACKNOWLEDGEMENT.name,
    val documentNumber: String = "",
    val title: String = "",
    val issuedDateIso: String = "",
    val issuedByUid: String = "",
    val signatoryLabel: String = "",
    val sha256Checksum: String = "",
    val localFileName: String = "",
    val storageStatus: String = ExitConstants.STORAGE_STATUS,
    val version: Int = 1,
    val snapshotSummary: Map<String, String> = emptyMap(),
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedType(): ExitDocumentType = ExitDocumentType.fromRaw(documentType)
}

@Keep
@IgnoreExtraProperties
data class ExitAuditEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val eventType: String = "",
    val entityType: String = "",
    val entityId: String = "",
    val employeeId: String = "",
    val actorUid: String = "",
    val summary: String = "",
    val details: String = "",
    val createdAtIso: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

data class ExitKpiMetrics(
    val activeResignations: Int = 0,
    val pendingHrReview: Int = 0,
    val pendingAdminApproval: Int = 0,
    val employeesInNoticePeriod: Int = 0,
    val upcomingExitsNext30Days: Int = 0,
    val pendingHandoverTasks: Int = 0,
    val pendingAssetReturns: Int = 0,
    val pendingNoDuesClearances: Int = 0,
    val pendingFinalSettlements: Int = 0,
    val completedExits: Int = 0,
)

data class ExitAttendanceLeaveSnapshot(
    val presentDays: Int = 0,
    val absentDays: Int = 0,
    val halfDays: Int = 0,
    val lateCount: Int = 0,
    val pendingRegularizations: Int = 0,
    val pendingLeaveRequests: Int = 0,
    val approvedLeaveDaysUpToLwd: String = "0.00",
    val eligibleEncashmentDays: String = "0.00",
    val approvedOtMinutes: Int = 0,
)

data class ExitReportRow(val cols: List<String>)

data class ExitReportResult(
    val type: ExitReportType,
    val title: String,
    val periodLabel: String,
    val filtersSummary: String,
    val headers: List<String>,
    val rows: List<ExitReportRow>,
    val summaryTotals: List<Pair<String, String>>,
)

data class ExitPolicyFormInput(
    val id: String = "",
    val policyCode: String,
    val name: String,
    val version: Int = 1,
    val enabled: Boolean = true,
    val status: ExitPolicyStatus = ExitPolicyStatus.ACTIVE,
    val applicableDepartmentIds: List<String> = emptyList(),
    val applicableDesignationIds: List<String> = emptyList(),
    val applicableEmploymentTypes: List<String> = emptyList(),
    val minServiceMonths: Int = 0,
    val standardNoticeValue: Int = 0,
    val standardNoticeUnit: NoticePeriodUnit = NoticePeriodUnit.DAYS,
    val noticeDayCalcMode: NoticeDayCalculationMode = NoticeDayCalculationMode.CALENDAR_DAYS,
    val noticeWaiverAllowed: Boolean = false,
    val noticeBuyoutAllowed: Boolean = false,
    val buyoutSalaryBasis: ExitBuyoutSalaryBasis = ExitBuyoutSalaryBasis.GROSS_MONTHLY,
    val buyoutComponentCodes: List<String> = emptyList(),
    val buyoutDailyDivisor: String = "0",
    val buyoutRoundingMode: PayrollRoundingMode = PayrollRoundingMode.HALF_UP,
    val earlyReleaseAllowed: Boolean = false,
    val withdrawalAllowed: Boolean = false,
    val withdrawalDeadlineDaysBeforeLwd: Int = 0,
    val approvalMode: ExitApprovalMode = ExitApprovalMode.HR_THEN_ADMIN,
    val handoverMandatory: Boolean = false,
    val assetReturnMandatory: Boolean = false,
    val exitInterviewMandatory: Boolean = false,
    val noDuesClearanceMandatory: Boolean = false,
    val defaultClearanceDepartments: List<String> = emptyList(),
    val defaultHandoverTitles: List<String> = emptyList(),
    val defaultAssetCategories: List<String> = emptyList(),
    val leaveEncashmentEnabled: Boolean = false,
    val leaveEncashmentComponentCodes: List<String> = emptyList(),
    val leaveEncashmentDailyDivisor: String = "0",
    val eligibleLeaveTypeCodes: List<String> = emptyList(),
    val loanRecoveryRule: ExitLoanRecoveryRule = ExitLoanRecoveryRule.MANUAL_SELECTION,
    val settlementRoundingMode: PayrollRoundingMode = PayrollRoundingMode.HALF_UP,
    val effectiveFromIso: String = "",
    val effectiveToIso: String = "",
    val notes: String = "",
)

data class ResignationSubmitInput(
    val employeeId: String,
    val policyId: String,
    val resignationDateIso: String,
    val reasonCategory: String,
    val reasonDetail: String,
    val employeeRemarks: String = "",
    val requestedLastWorkingDateIso: String = "",
    val submitImmediately: Boolean = true,
)
