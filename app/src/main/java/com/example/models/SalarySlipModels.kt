package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

// -----------------------------------------------------------------------------
// PHASE 22 CONSTANTS (Honest Spark Free disclosures)
// -----------------------------------------------------------------------------
object SalarySlipConstants {
    const val REMOTE_PDF_STORAGE_STATUS = "PENDING_STORAGE"
    const val PUBLIC_QR_BACKEND_STATUS = "NOT_CONFIGURED"
    const val QR_LOCAL_ONLY_LABEL = "LOCAL_REFERENCE_ONLY – NOT PUBLICLY VERIFIED"
    const val AUTOMATED_BANK_TRANSFER_STATUS = "NOT_CONFIGURED"
    const val DEFAULT_CONFIDENTIALITY_NOTICE =
        "CONFIDENTIAL: System-generated salary slip from a finalized payroll snapshot. " +
            "Not intended for unauthorized disclosure. Remote cloud backup: PENDING_STORAGE."
}

// -----------------------------------------------------------------------------
// ENUMS
// -----------------------------------------------------------------------------
@Keep
enum class SalarySlipAuditAction {
    SALARY_SLIP_GENERATED,
    SALARY_SLIP_REGENERATED,
    SALARY_SLIP_VERSION_ISSUED,
    SALARY_SLIP_DOWNLOADED,
    SALARY_SLIP_SHARED,
    PAYROLL_REPORT_GENERATED,
    PAYROLL_REPORT_EXPORTED,
    SALARY_PAYMENT_STATUS_UPDATED,
    SALARY_SLIP_VERIFICATION_ATTEMPTED,
}

enum class EmployeeSalarySlipTab(val label: String) {
    CURRENT_SLIP("Current Slip"),
    SALARY_HISTORY("Salary History"),
    PAYMENT_HISTORY("Payments"),
    DOWNLOADS("Downloads"),
}

enum class AdminSalarySlipTab(val label: String) {
    SALARY_SLIPS("Salary Slips"),
    REPORTS("Reports"),
    PAYMENTS("Payments"),
    CONFIG("Config"),
}

enum class PayrollReportCategory(val label: String) {
    MONTHLY_SUMMARY("Monthly Payroll Summary"),
    EMPLOYEE_WISE("Employee-wise Salary Report"),
    DEPARTMENT_WISE("Department-wise Payroll Report"),
    DESIGNATION_WISE("Designation-wise Payroll Report"),
    EARNINGS("Earnings Report"),
    DEDUCTIONS("Deductions Report"),
    NET_SALARY("Net Salary Report"),
    PAID_VS_UNPAID("Paid vs Unpaid Salary Report"),
    SALARY_HOLD("Salary Hold Report"),
    ATTENDANCE_DEDUCTION("Attendance Deduction Report"),
    OT_EARNINGS("OT Earnings Report"),
    LEAVE_DEDUCTION("Leave Deduction Report"),
    PAYROLL_APPROVAL("Payroll Approval Report"),
    SALARY_SLIP_GENERATION("Salary Slip Generation Report"),
    PERIOD_COMPARISON("Payroll Period Comparison Report"),
}

// -----------------------------------------------------------------------------
// FIRESTORE MODELS (NO PDF binary data stored in Firestore!)
// -----------------------------------------------------------------------------
@Keep
@IgnoreExtraProperties
data class SalarySlipConfig(
    @DocumentId val id: String = "default",
    val hospitalId: String = "",
    val numberingPrefix: String = "SLIP",
    val includePeriodInNumber: Boolean = true,
    val includeEmployeeCodeInNumber: Boolean = false,
    val nextSequenceNumber: Int = 1,
    val enableVerificationQr: Boolean = true,
    val showHospitalLogoIfAvailable: Boolean = true,
    val showHospitalContact: Boolean = true,
    val showHospitalRegistration: Boolean = true,
    val confidentialityNotice: String = SalarySlipConstants.DEFAULT_CONFIDENTIALITY_NOTICE,
    val qrBackendStatus: String = SalarySlipConstants.PUBLIC_QR_BACKEND_STATUS,
    val remoteStorageStatus: String = SalarySlipConstants.REMOTE_PDF_STORAGE_STATUS,
    val updatedByUid: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

/**
 * Issued salary slip metadata anchored strictly to an immutable finalized payroll snapshot.
 * Never stores PDF binary bytes in Firestore.
 */
@Keep
@IgnoreExtraProperties
data class SalarySlipRecord(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val payrollRunId: String = "",
    val employeePayrollId: String = "",
    val periodId: String = "",
    val periodCode: String = "",
    val employeeId: String = "",
    val employeeUserId: String = "",
    val employeeCode: String = "",
    val employeeName: String = "",
    val departmentId: String = "",
    val departmentName: String = "",
    val designationId: String = "",
    val designationName: String = "",
    val slipNumber: String = "",
    val version: Int = 1,
    val isLatestVersion: Boolean = true,
    val previousSlipId: String? = null,
    val adjustmentRefId: String? = null,
    val versionReason: String = "",
    // Immutable snapshot summary values (copied directly from finalized PayrollEmployeeRecord)
    val currency: String = "INR",
    val grossSalary: String = "0.00",
    val totalDeductions: String = "0.00",
    val netSalary: String = "0.00",
    val paymentStatus: String = PayrollWorkflowStatus.PAYMENT_PENDING.name,
    val onHold: Boolean = false,
    val paidDateIso: String? = null,
    // Verification & storage metadata
    val verificationTokenId: String? = null,
    val qrEnabled: Boolean = false,
    val qrVerificationStatus: String = SalarySlipConstants.PUBLIC_QR_BACKEND_STATUS,
    val pdfChecksumSha256: String = "",
    val pdfStorageStatus: String = SalarySlipConstants.REMOTE_PDF_STORAGE_STATUS,
    val generatedDateIso: String = "",
    val generatedByUid: String = "",
    val generatedByLabel: String = "",
    val downloadCount: Int = 0,
    val shareCount: Int = 0,
    val lastLocalFileName: String = "",
    @ServerTimestamp val generatedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class SalarySlipHistoryEntry(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val slipId: String = "",
    val slipNumber: String = "",
    val version: Int = 1,
    val action: String = SalarySlipAuditAction.SALARY_SLIP_GENERATED.name,
    val pdfChecksumSha256: String = "",
    val storageStatus: String = SalarySlipConstants.REMOTE_PDF_STORAGE_STATUS,
    val note: String = "",
    val actorUid: String = "",
    val actorLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

/**
 * Non-sensitive verification token reference. NEVER stores salary, bank, mobile, email, or employee PII.
 */
@Keep
@IgnoreExtraProperties
data class SalarySlipVerificationToken(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val tokenHashSha256: String = "",
    val slipId: String = "",
    val slipNumber: String = "",
    val periodCode: String = "",
    val version: Int = 1,
    val verificationStatus: String = SalarySlipConstants.PUBLIC_QR_BACKEND_STATUS,
    val active: Boolean = true,
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PayrollReportMetadata(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val reportType: String = PayrollReportCategory.MONTHLY_SUMMARY.name,
    val periodCode: String = "",
    val financialYear: String = "",
    val appliedFiltersSummary: String = "",
    val isOfficialFinalized: Boolean = true,
    val rowCount: Int = 0,
    val exportFormat: String = "CSV", // CSV / PDF / PREVIEW
    val storageStatus: String = SalarySlipConstants.REMOTE_PDF_STORAGE_STATUS,
    val checksumSha256: String = "",
    val generatedByUid: String = "",
    val generatedByLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

// -----------------------------------------------------------------------------
// PURE SNAPSHOT & UI MODELS
// -----------------------------------------------------------------------------
data class SalarySlipPdfSnapshot(
    val hospitalName: String,
    val hospitalAddress: String,
    val hospitalContact: String,
    val hospitalRegistration: String,
    val hospitalLogoPath: String?,
    val employeeName: String,
    val employeeCode: String,
    val departmentName: String,
    val designationName: String,
    val employmentType: String,
    val joiningDateIso: String,
    val periodLabel: String,
    val periodCode: String,
    val slipNumber: String,
    val slipVersion: Int,
    val generatedDateIso: String,
    val currency: String,
    val basicSalary: String,
    val totalEarnings: String,
    val grossSalary: String,
    val totalDeductions: String,
    val netSalary: String,
    val paymentStatus: String,
    val paidDateIso: String?,
    val earnings: List<PayrollLineBreakdown>,
    val deductions: List<PayrollLineBreakdown>,
    val totalWorkingDays: String,
    val presentDays: String,
    val absentDays: String,
    val paidLeaveDays: String,
    val unpaidLeaveDays: String,
    val halfDays: Int,
    val outdoorDutyDays: Int,
    val approvedOtHours: String,
    val confidentialityNotice: String,
    val qrPayload: String? = null,
    val qrStatusLabel: String = SalarySlipConstants.QR_LOCAL_ONLY_LABEL,
)

data class SalarySlipConfigFormInput(
    val numberingPrefix: String = "SLIP",
    val includePeriodInNumber: Boolean = true,
    val includeEmployeeCodeInNumber: Boolean = false,
    val enableVerificationQr: Boolean = true,
    val showHospitalLogoIfAvailable: Boolean = true,
    val showHospitalContact: Boolean = true,
    val showHospitalRegistration: Boolean = true,
    val confidentialityNotice: String = SalarySlipConstants.DEFAULT_CONFIDENTIALITY_NOTICE,
)

data class BulkSlipGenerationResult(
    val succeededCount: Int = 0,
    val skippedExistingCount: Int = 0,
    val failedItems: List<String> = emptyList(),
)

data class ReportFilterState(
    val periodCode: String = "",
    val financialYear: String = "",
    val departmentId: String = "",
    val designationId: String = "",
    val employeeQuery: String = "",
    val paymentStatus: String = "",
    val payrollStatus: String = "",
    val includeDraftPreview: Boolean = false,
)

data class Phase22ReportRow(
    val cols: List<String>,
)

data class Phase22ReportResult(
    val category: PayrollReportCategory,
    val title: String,
    val headers: List<String>,
    val rows: List<Phase22ReportRow>,
    val summaryTotals: List<Pair<String, String>>,
    val isOfficialFinalized: Boolean,
    val periodLabel: String,
    val filtersSummary: String,
)

data class LocalDownloadItem(
    val id: String,
    val fileName: String,
    val slipNumber: String,
    val version: Int,
    val periodCode: String,
    val savedAtIso: String,
    val storageStatus: String = SalarySlipConstants.REMOTE_PDF_STORAGE_STATUS,
    val uriString: String? = null,
)
