package com.example.models

import androidx.annotation.Keep
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

/**
 * Phase 28 – Centralized Reports & PDF/Excel Export models.
 * Reuses all existing Phase 1–27 entities and existing 63 HR permissions (0 new permissions added).
 */
object ReportConstants {
    const val EMPLOYEE_QUERY_LIMIT: Long = 500L
    const val MASTER_QUERY_LIMIT: Long = 200L
    const val TRANSACTION_QUERY_LIMIT: Long = 1000L
    const val AUDIT_QUERY_LIMIT: Long = 200L
    const val PAGE_SIZE: Int = 50
    const val MAX_EXPORT_ROWS: Int = 5000
    const val CACHE_STALE_MS: Long = 15L * 60L * 1000L
    const val EXPORT_CACHE_DIR: String = "reports_export"
    const val MIME_PDF: String = "application/pdf"
    const val MIME_XLSX: String = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
}

@Keep
enum class ReportCategory(val key: String, val label: String) {
    EMPLOYEE("EMPLOYEE", "Employee"),
    ATTENDANCE("ATTENDANCE", "Attendance"),
    LEAVE("LEAVE", "Leave"),
    SHIFT_DUTY("SHIFT_DUTY", "Shift & Duty"),
    PAYROLL_FINANCE("PAYROLL_FINANCE", "Payroll & Finance"),
    HR_ADMIN("HR_ADMIN", "HR & Admin"),
}

@Keep
enum class ReportColumnType {
    TEXT,
    NUMBER,
    CURRENCY_INR,
    DATE,
    PERCENT,
}

@Keep
enum class ReportSortDirection {
    ASC,
    DESC,
}

@Keep
enum class ReportExportFormat(val extension: String, val mimeType: String, val label: String) {
    PDF("pdf", ReportConstants.MIME_PDF, "PDF"),
    XLSX("xlsx", ReportConstants.MIME_XLSX, "Excel (.xlsx)"),
}

@Keep
data class ReportColumnDef(
    val key: String,
    val label: String,
    val type: ReportColumnType = ReportColumnType.TEXT,
    val weight: Float = 1f,
)

@Keep
enum class ReportType(
    val category: ReportCategory,
    val title: String,
    val subtitle: String,
    val supportsDateRange: Boolean = false,
    val supportsMonthYear: Boolean = false,
    val supportsEmployeeFilter: Boolean = true,
    val supportsDepartmentFilter: Boolean = true,
    val supportsDesignationFilter: Boolean = false,
    val supportsAttendanceStatusFilter: Boolean = false,
    val supportsApprovalStatusFilter: Boolean = false,
    val supportsSalaryPeriodFilter: Boolean = false,
    val employeeSelfAllowed: Boolean = false,
    val isFinancial: Boolean = false,
) {
    // 1. Employee Reports
    EMP_MASTER(
        category = ReportCategory.EMPLOYEE,
        title = "Employee Master Report",
        subtitle = "Directory with codes, department, designation, and status",
        supportsDesignationFilter = true,
        employeeSelfAllowed = true,
    ),
    EMP_ACTIVE_INACTIVE(
        category = ReportCategory.EMPLOYEE,
        title = "Active / Inactive Employees",
        subtitle = "Headcount split by employment status",
        supportsDesignationFilter = true,
        supportsApprovalStatusFilter = true,
    ),
    EMP_BY_DEPARTMENT(
        category = ReportCategory.EMPLOYEE,
        title = "Department-wise Employees",
        subtitle = "Staff count and active ratio per department",
        supportsEmployeeFilter = false,
    ),
    EMP_BY_DESIGNATION(
        category = ReportCategory.EMPLOYEE,
        title = "Designation-wise Employees",
        subtitle = "Staff count grouped by role title",
        supportsEmployeeFilter = false,
        supportsDesignationFilter = true,
    ),
    EMP_JOINING(
        category = ReportCategory.EMPLOYEE,
        title = "Employee Joining Report",
        subtitle = "New joiners within selected joining date range",
        supportsDateRange = true,
        supportsDesignationFilter = true,
    ),
    EMP_EXIT(
        category = ReportCategory.EMPLOYEE,
        title = "Employee Exit Report",
        subtitle = "Completed and in-progress exits with last working dates",
        supportsDateRange = true,
        supportsApprovalStatusFilter = true,
    ),

    // 2. Attendance Reports
    ATT_DAILY(
        category = ReportCategory.ATTENDANCE,
        title = "Daily Attendance Report",
        subtitle = "Date-level check-in, check-out, shift, and status",
        supportsDateRange = true,
        supportsAttendanceStatusFilter = true,
        employeeSelfAllowed = true,
    ),
    ATT_MONTHLY(
        category = ReportCategory.ATTENDANCE,
        title = "Monthly Attendance Report",
        subtitle = "Monthly attendance rollup per employee",
        supportsMonthYear = true,
        supportsAttendanceStatusFilter = true,
        employeeSelfAllowed = true,
    ),
    ATT_PRESENT_ABSENT(
        category = ReportCategory.ATTENDANCE,
        title = "Present / Absent Report",
        subtitle = "Records filtered to present and absent entries",
        supportsDateRange = true,
        supportsAttendanceStatusFilter = true,
        employeeSelfAllowed = true,
    ),
    ATT_LATE_ARRIVAL(
        category = ReportCategory.ATTENDANCE,
        title = "Late Arrival Report",
        subtitle = "Late check-ins with delay minutes",
        supportsDateRange = true,
        employeeSelfAllowed = true,
    ),
    ATT_HALF_DAY(
        category = ReportCategory.ATTENDANCE,
        title = "Half-Day Report",
        subtitle = "Half-day attendance entries and working minutes",
        supportsDateRange = true,
        employeeSelfAllowed = true,
    ),
    ATT_PERCENTAGE(
        category = ReportCategory.ATTENDANCE,
        title = "Attendance Percentage Report",
        subtitle = "Attendance % computed from recorded days",
        supportsMonthYear = true,
        employeeSelfAllowed = true,
    ),
    ATT_BY_EMPLOYEE(
        category = ReportCategory.ATTENDANCE,
        title = "Employee-wise Attendance",
        subtitle = "Per-employee totals across present, absent, half-day, late",
        supportsDateRange = true,
        employeeSelfAllowed = true,
    ),
    ATT_BY_DEPARTMENT(
        category = ReportCategory.ATTENDANCE,
        title = "Department-wise Attendance",
        subtitle = "Attendance summary grouped by department",
        supportsDateRange = true,
        supportsEmployeeFilter = false,
    ),

    // 3. Leave Reports
    LV_HISTORY(
        category = ReportCategory.LEAVE,
        title = "Employee Leave History",
        subtitle = "Individual leave applications with dates and status",
        supportsDateRange = true,
        supportsApprovalStatusFilter = true,
        employeeSelfAllowed = true,
    ),
    LV_MONTHLY_SUMMARY(
        category = ReportCategory.LEAVE,
        title = "Monthly Leave Summary",
        subtitle = "Monthly leave counts and days by type",
        supportsMonthYear = true,
        supportsApprovalStatusFilter = true,
        employeeSelfAllowed = true,
    ),
    LV_BALANCE(
        category = ReportCategory.LEAVE,
        title = "Leave Balance Report",
        subtitle = "Opening, accrued, used, and available leave buckets",
        employeeSelfAllowed = true,
    ),
    LV_STATUS_BREAKDOWN(
        category = ReportCategory.LEAVE,
        title = "Approved / Rejected / Pending Leave",
        subtitle = "Leave applications grouped by decision status",
        supportsDateRange = true,
        supportsApprovalStatusFilter = true,
        employeeSelfAllowed = true,
    ),

    // 4. Shift & Duty Reports
    SH_ALLOCATION(
        category = ReportCategory.SHIFT_DUTY,
        title = "Shift Allocation Report",
        subtitle = "Assigned shifts with date range and timings",
        supportsDateRange = true,
        supportsApprovalStatusFilter = true,
        employeeSelfAllowed = true,
    ),
    SH_BY_EMPLOYEE(
        category = ReportCategory.SHIFT_DUTY,
        title = "Shift-wise Employee Report",
        subtitle = "Employee count assigned per shift",
        supportsDateRange = true,
        supportsEmployeeFilter = false,
    ),
    SH_OVERTIME(
        category = ReportCategory.SHIFT_DUTY,
        title = "Overtime Report",
        subtitle = "Requested, approved minutes, and calculated OT amount",
        supportsDateRange = true,
        supportsApprovalStatusFilter = true,
        employeeSelfAllowed = true,
        isFinancial = true,
    ),
    SH_OUTDOOR_DUTY(
        category = ReportCategory.SHIFT_DUTY,
        title = "Outdoor Duty Report",
        subtitle = "Field duty dates, destination, and approval status",
        supportsDateRange = true,
        supportsApprovalStatusFilter = true,
        employeeSelfAllowed = true,
    ),
    SH_DUTY_APPROVAL_STATUS(
        category = ReportCategory.SHIFT_DUTY,
        title = "Duty Approval Status Report",
        subtitle = "Combined OT & Outdoor Duty approval tracker",
        supportsDateRange = true,
        supportsApprovalStatusFilter = true,
        employeeSelfAllowed = true,
    ),

    // 5. Payroll & Finance Reports
    PAY_MONTHLY_SUMMARY(
        category = ReportCategory.PAYROLL_FINANCE,
        title = "Monthly Payroll Summary",
        subtitle = "Period-level gross, deductions, and net salary totals",
        supportsMonthYear = true,
        supportsSalaryPeriodFilter = true,
        supportsApprovalStatusFilter = true,
        supportsEmployeeFilter = false,
        isFinancial = true,
    ),
    PAY_EMPLOYEE_STATEMENT(
        category = ReportCategory.PAYROLL_FINANCE,
        title = "Employee Salary Statement",
        subtitle = "Snapshot salary details per employee and period",
        supportsSalaryPeriodFilter = true,
        supportsApprovalStatusFilter = true,
        employeeSelfAllowed = true,
        isFinancial = true,
    ),
    PAY_SALARY_SLIP(
        category = ReportCategory.PAYROLL_FINANCE,
        title = "Salary Slip Report",
        subtitle = "Issued salary slips, versions, and payment status",
        supportsSalaryPeriodFilter = true,
        supportsApprovalStatusFilter = true,
        employeeSelfAllowed = true,
        isFinancial = true,
    ),
    PAY_BY_DEPARTMENT(
        category = ReportCategory.PAYROLL_FINANCE,
        title = "Department-wise Payroll Summary",
        subtitle = "Payroll cost totals grouped by department",
        supportsSalaryPeriodFilter = true,
        supportsApprovalStatusFilter = true,
        supportsEmployeeFilter = false,
        isFinancial = true,
    ),
    PAY_LOAN_REPORT(
        category = ReportCategory.PAYROLL_FINANCE,
        title = "Loan Report",
        subtitle = "Active & closed employee loans with exact balances",
        supportsApprovalStatusFilter = true,
        employeeSelfAllowed = true,
        isFinancial = true,
    ),
    PAY_SALARY_ADVANCE(
        category = ReportCategory.PAYROLL_FINANCE,
        title = "Salary Advance Report",
        subtitle = "Salary advances, disbursed totals, and outstanding",
        supportsApprovalStatusFilter = true,
        employeeSelfAllowed = true,
        isFinancial = true,
    ),
    PAY_LOAN_RECOVERY(
        category = ReportCategory.PAYROLL_FINANCE,
        title = "Loan Recovery Report",
        subtitle = "Repaid vs outstanding loan and advance recoveries",
        supportsApprovalStatusFilter = true,
        employeeSelfAllowed = true,
        isFinancial = true,
    ),
    PAY_FINAL_SETTLEMENT(
        category = ReportCategory.PAYROLL_FINANCE,
        title = "Final Settlement Report",
        subtitle = "Full & final exit settlement earnings, deductions, net",
        supportsApprovalStatusFilter = true,
        employeeSelfAllowed = true,
        isFinancial = true,
    ),

    // 6. HR & Administration Reports
    HR_RESIGNATION(
        category = ReportCategory.HR_ADMIN,
        title = "Resignation Report",
        subtitle = "Resignation applications, notice days, and status",
        supportsDateRange = true,
        supportsApprovalStatusFilter = true,
        employeeSelfAllowed = true,
    ),
    HR_PENDING_APPROVALS(
        category = ReportCategory.HR_ADMIN,
        title = "Pending Approval Report",
        subtitle = "Pending leaves, corrections, OT, OD, loans, profile, exits",
        supportsDateRange = true,
        supportsEmployeeFilter = true,
    ),
    HR_PROFILE_UPDATES(
        category = ReportCategory.HR_ADMIN,
        title = "Profile Update Request Report",
        subtitle = "Employee profile change requests and review status",
        supportsDateRange = true,
        supportsApprovalStatusFilter = true,
        employeeSelfAllowed = true,
    ),
    HR_ANNOUNCEMENTS(
        category = ReportCategory.HR_ADMIN,
        title = "Notification / Announcement Report",
        subtitle = "Published, draft, and archived hospital announcements",
        supportsDateRange = true,
        supportsApprovalStatusFilter = true,
        supportsEmployeeFilter = false,
        supportsDepartmentFilter = false,
    ),
    HR_ACTIVITY(
        category = ReportCategory.HR_ADMIN,
        title = "HR Activity Report",
        subtitle = "Audit log trail of administrative actions",
        supportsDateRange = true,
        supportsEmployeeFilter = false,
        supportsDepartmentFilter = false,
    ),
}

@Keep
data class CentralReportFilterState(
    val dateFromIso: String = "",
    val dateToIso: String = "",
    val monthYear: String = "", // YYYY-MM
    val employeeId: String = "",
    val departmentId: String = "",
    val designationId: String = "",
    val attendanceStatus: String = "",
    val approvalStatus: String = "",
    val salaryPeriodCode: String = "",
    val searchQuery: String = "",
    val sortColumnIndex: Int = 0,
    val sortDirection: ReportSortDirection = ReportSortDirection.ASC,
) {
    fun toSummaryString(
        employeeName: String? = null,
        departmentName: String? = null,
        designationName: String? = null,
    ): String = buildList {
        if (dateFromIso.isNotBlank() || dateToIso.isNotBlank()) {
            add("Date: ${dateFromIso.ifBlank { "Start" }} to ${dateToIso.ifBlank { "Today" }}")
        }
        if (monthYear.isNotBlank()) add("Month: $monthYear")
        if (salaryPeriodCode.isNotBlank()) add("Period: $salaryPeriodCode")
        if (departmentId.isNotBlank()) add("Dept: ${departmentName ?: departmentId}")
        if (designationId.isNotBlank()) add("Desig: ${designationName ?: designationId}")
        if (employeeId.isNotBlank()) add("Employee: ${employeeName ?: employeeId}")
        if (attendanceStatus.isNotBlank()) add("Attendance: $attendanceStatus")
        if (approvalStatus.isNotBlank()) add("Status: $approvalStatus")
        if (searchQuery.isNotBlank()) add("Search: ${searchQuery.trim()}")
    }.joinToString(" | ").ifBlank { "All records (within bounded query limit)" }
}

sealed class ReportFilterValidationResult {
    data object Valid : ReportFilterValidationResult()
    data class Invalid(val message: String) : ReportFilterValidationResult()
}

object ReportFilterValidator {
    fun validate(filter: CentralReportFilterState): ReportFilterValidationResult {
        val fromRaw = filter.dateFromIso.trim()
        val toRaw = filter.dateToIso.trim()
        val fromDate = if (fromRaw.isNotBlank()) {
            runCatching { LocalDate.parse(fromRaw) }.getOrNull()
                ?: return ReportFilterValidationResult.Invalid("Date From must use YYYY-MM-DD format.")
        } else null
        val toDate = if (toRaw.isNotBlank()) {
            runCatching { LocalDate.parse(toRaw) }.getOrNull()
                ?: return ReportFilterValidationResult.Invalid("Date To must use YYYY-MM-DD format.")
        } else null
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            return ReportFilterValidationResult.Invalid("Date From cannot be after Date To.")
        }
        val monthRaw = filter.monthYear.trim()
        if (monthRaw.isNotBlank()) {
            runCatching { YearMonth.parse(monthRaw) }.getOrNull()
                ?: return ReportFilterValidationResult.Invalid("Month / Year must use YYYY-MM format.")
        }
        val periodRaw = filter.salaryPeriodCode.trim()
        if (periodRaw.isNotBlank() && periodRaw.length > 20) {
            return ReportFilterValidationResult.Invalid("Salary period code is too long.")
        }
        return ReportFilterValidationResult.Valid
    }
}

@Keep
data class ReportRowData(
    val id: String,
    val cells: List<String>,
    val statusBadge: String = "",
    val isFinalized: Boolean = true,
)

@Keep
data class ReportSummaryMetric(
    val label: String,
    val value: String,
)

@Keep
data class GeneratedReportData(
    val reportType: ReportType,
    val hospitalName: String,
    val generatedAtIso: String,
    val filtersSummary: String,
    val columns: List<ReportColumnDef>,
    val rows: List<ReportRowData>,
    val summaryMetrics: List<ReportSummaryMetric>,
    val isFromCache: Boolean = false,
    val isCacheStale: Boolean = false,
    val lastSyncedEpochMs: Long = 0L,
    val hasPendingRecords: Boolean = false,
    val isSelfOnlyScope: Boolean = false,
)

/**
 * Strict role-based report authorization reusing existing 63 HR permissions.
 * Zero new permissions are added; all default to false.
 */
@Keep
data class ReportCallerAccess(
    val uid: String = "",
    val hospitalId: String = "",
    val hospitalName: String = "",
    val role: UserRole = UserRole.EMPLOYEE,
    val hrPermissions: HrPermissions = HrPermissions(),
    val hrAccountActive: Boolean = false,
    val employeeId: String? = null,
    val displayLabel: String = "",
) {
    val isHospitalAdmin: Boolean get() = role == UserRole.HOSPITAL_ADMIN
    val isHrManager: Boolean get() = role == UserRole.HR_MANAGER && hrAccountActive
    val isEmployee: Boolean get() = role == UserRole.EMPLOYEE

    private val hasReportsView: Boolean get() = isHrManager && hrPermissions.reportsView

    fun canAccessReport(type: ReportType): Boolean {
        if (isHospitalAdmin) return true
        if (isEmployee) return type.employeeSelfAllowed && (!employeeId.isNullOrBlank() || uid.isNotBlank())
        if (!isHrManager) return false

        return when (type.category) {
            ReportCategory.EMPLOYEE -> when (type) {
                ReportType.EMP_EXIT -> hrPermissions.exitReportView || hrPermissions.employeeProfileMgmt || hasReportsView
                else -> hrPermissions.employeeProfileMgmt || hrPermissions.departmentMgmt || hrPermissions.designationMgmt || hasReportsView
            }
            ReportCategory.ATTENDANCE -> hrPermissions.attendanceMgmt || hasReportsView
            ReportCategory.LEAVE -> hrPermissions.leaveMgmt || hrPermissions.leaveReportView || hasReportsView
            ReportCategory.SHIFT_DUTY -> when (type) {
                ReportType.SH_OVERTIME -> hrPermissions.otMgmt || hrPermissions.overtimeReportView || hrPermissions.overtimeApprovalMgmt
                ReportType.SH_OUTDOOR_DUTY -> hrPermissions.outdoorDutyMgmt || hrPermissions.outdoorDutyReportView || hrPermissions.outdoorDutyApprovalMgmt
                ReportType.SH_DUTY_APPROVAL_STATUS -> hrPermissions.otMgmt || hrPermissions.overtimeReportView || hrPermissions.outdoorDutyMgmt || hrPermissions.outdoorDutyReportView
                else -> hrPermissions.shiftRosterMgmt || hasReportsView
            }
            ReportCategory.PAYROLL_FINANCE -> when (type) {
                ReportType.PAY_LOAN_REPORT,
                ReportType.PAY_SALARY_ADVANCE,
                ReportType.PAY_LOAN_RECOVERY,
                -> hrPermissions.loanReportView || hrPermissions.loanRequestMgmt || hrPermissions.loanApprovalMgmt || hrPermissions.loanDisbursementMgmt || hrPermissions.loanRepaymentMgmt
                ReportType.PAY_FINAL_SETTLEMENT -> hrPermissions.finalSettlementMgmt || hrPermissions.exitReportView
                ReportType.PAY_SALARY_SLIP -> hrPermissions.salarySlipView || hrPermissions.salarySlipGenerate || hrPermissions.payrollReportView || hrPermissions.payrollReportExport
                else -> hrPermissions.payrollView || hrPermissions.payrollReportView || hrPermissions.payrollReportExport
            }
            ReportCategory.HR_ADMIN -> when (type) {
                ReportType.HR_RESIGNATION -> hrPermissions.exitReportView || hrPermissions.resignationReviewMgmt || hrPermissions.resignationApprovalMgmt
                ReportType.HR_PROFILE_UPDATES -> hrPermissions.employeeProfileRequestMgmt || hasReportsView
                ReportType.HR_ANNOUNCEMENTS -> hrPermissions.announcementsMgmt || hrPermissions.employeeAnnouncementMgmt || hasReportsView
                ReportType.HR_ACTIVITY -> hasReportsView
                ReportType.HR_PENDING_APPROVALS -> hasReportsView || hrPermissions.leaveMgmt || hrPermissions.attendanceMgmt || hrPermissions.otMgmt || hrPermissions.outdoorDutyMgmt || hrPermissions.employeeProfileRequestMgmt
                else -> false
            }
        }
    }

    fun canExportReport(type: ReportType): Boolean {
        if (!canAccessReport(type)) return false
        if (isHospitalAdmin) return true
        if (isEmployee) return type.employeeSelfAllowed
        if (!isHrManager) return false
        if (type.category == ReportCategory.PAYROLL_FINANCE && type in setOf(
                ReportType.PAY_MONTHLY_SUMMARY,
                ReportType.PAY_EMPLOYEE_STATEMENT,
                ReportType.PAY_SALARY_SLIP,
                ReportType.PAY_BY_DEPARTMENT,
            )
        ) {
            return hrPermissions.payrollReportExport || hrPermissions.payrollReportView
        }
        return true
    }

    fun accessibleReports(): List<ReportType> = ReportType.entries.filter { canAccessReport(it) }

    fun accessibleCategories(): List<ReportCategory> =
        ReportCategory.entries.filter { cat -> ReportType.entries.any { it.category == cat && canAccessReport(it) } }
}

/**
 * Immutable snapshot of authorized source records fetched via bounded one-shot queries.
 * Missing or unauthorized collections are simply empty — never fabricated.
 */
data class ReportBundleData(
    val departments: List<Department> = emptyList(),
    val designations: List<Designation> = emptyList(),
    val employees: List<Employee> = emptyList(),
    val attendance: List<GpsAttendanceRecord> = emptyList(),
    val corrections: List<AttendanceCorrectionRequest> = emptyList(),
    val leaveApplications: List<LeaveApplication> = emptyList(),
    val leaveBalances: List<EmployeeLeaveBalance> = emptyList(),
    val shifts: List<Shift> = emptyList(),
    val shiftAssignments: List<ShiftAssignment> = emptyList(),
    val overtime: List<OvertimeApplication> = emptyList(),
    val outdoorDuty: List<OutdoorDutyRequest> = emptyList(),
    val payrollRuns: List<PayrollRun> = emptyList(),
    val payrollEmployees: List<PayrollEmployeeRecord> = emptyList(),
    val salarySlips: List<SalarySlipRecord> = emptyList(),
    val loanApplications: List<LoanApplication> = emptyList(),
    val loanAccounts: List<LoanAccount> = emptyList(),
    val resignations: List<ResignationApplication> = emptyList(),
    val exits: List<EmployeeExitRecord> = emptyList(),
    val finalSettlements: List<FinalSettlementRecord> = emptyList(),
    val profileUpdates: List<ProfileUpdateRequest> = emptyList(),
    val announcements: List<HospitalAnnouncement> = emptyList(),
    val auditLogs: List<AuditLog> = emptyList(),
    val isFromCache: Boolean = false,
    val lastSyncedEpochMs: Long = 0L,
)

fun String.safeReportFileSlug(): String =
    trim().lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "report" }
