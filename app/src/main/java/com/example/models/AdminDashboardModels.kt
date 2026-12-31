package com.example.models

import androidx.annotation.Keep

/**
 * Phase 26 – Hospital Admin / HR Dashboard models.
 * Reuses existing Phase 1–25 entities, enums, and HR permissions without adding duplicate collections or permissions.
 */
object AdminDashboardConstants {
    const val EMPLOYEE_QUERY_LIMIT: Long = 500L
    const val DEPARTMENT_QUERY_LIMIT: Long = 100L
    const val ATTENDANCE_QUERY_LIMIT: Long = 1500L
    const val REQUEST_QUERY_LIMIT: Long = 300L
    const val AUDIT_QUERY_LIMIT: Long = 30L
    const val BIRTHDAY_LOOKAHEAD_DAYS: Int = 30
    const val MAX_RECENT_ACTIVITIES: Int = 10
    const val MAX_UPCOMING_BIRTHDAYS: Int = 8
    const val MAX_DEPARTMENTS_SHOWN: Int = 10
    const val CACHE_STALE_MS: Long = 15L * 60L * 1000L
}

@Keep
enum class AdminQuickActionKey {
    EMPLOYEES,
    ATTENDANCE,
    LEAVE,
    SHIFTS,
    OVERTIME,
    OUTDOOR_DUTY,
    PAYROLL,
    LOANS,
    EXIT,
    REPORTS,
    NOTIFICATIONS,
    HR_ACCOUNTS,
    DEPARTMENTS,
    DESIGNATIONS,
    DOCUMENTS,
    JOINING_PROBATION,
    SHIFT_ASSIGNMENTS,
    CALENDAR,
    DUTY_ROSTER,
    STAFFING,
    CORRECTIONS,
    SALARY_SLIPS,
    ESS_ADMIN,
}

@Keep
data class AdminDashboardCallerAccess(
    val uid: String = "",
    val hospitalId: String = "",
    val role: UserRole = UserRole.HR_MANAGER,
    val hrPermissions: HrPermissions = HrPermissions(),
    val displayLabel: String = "",
    val hospitalName: String = "",
) {
    val isHospitalAdmin: Boolean get() = role == UserRole.HOSPITAL_ADMIN
    val isAuthorizedDashboardRole: Boolean get() = role == UserRole.HOSPITAL_ADMIN || role == UserRole.HR_MANAGER

    val canManageHr: Boolean get() = isHospitalAdmin
    val canViewEmployees: Boolean get() = isHospitalAdmin || hrPermissions.employeeProfileMgmt
    val canViewDepartments: Boolean get() = isHospitalAdmin || hrPermissions.departmentMgmt
    val canViewDesignations: Boolean get() = isHospitalAdmin || hrPermissions.designationMgmt
    val canViewDocuments: Boolean get() = isHospitalAdmin || hrPermissions.employeeDocumentMgmt
    val canViewJoiningProbation: Boolean get() = isHospitalAdmin || hrPermissions.employeeProfileMgmt
    val canViewShifts: Boolean get() = isHospitalAdmin || hrPermissions.shiftRosterMgmt
    val canViewCalendar: Boolean get() = isHospitalAdmin || hrPermissions.holidayCalendarMgmt
    val canViewStaffing: Boolean get() = isHospitalAdmin || hrPermissions.staffShortageMgmt || hrPermissions.shiftReplacementMgmt
    val canViewAttendance: Boolean get() = isHospitalAdmin || hrPermissions.attendanceMgmt
    val canViewCorrections: Boolean get() = isHospitalAdmin || hrPermissions.attendanceMgmt
    val canViewLeave: Boolean get() = isHospitalAdmin || hrPermissions.leaveMgmt ||
        hrPermissions.leavePolicyMgmt || hrPermissions.leaveRequestMgmt ||
        hrPermissions.leaveBalanceMgmt || hrPermissions.leaveAccrualMgmt ||
        hrPermissions.leaveReportView
    val canViewOvertime: Boolean get() = isHospitalAdmin || hrPermissions.otMgmt ||
        hrPermissions.overtimePolicyMgmt || hrPermissions.overtimeRequestMgmt ||
        hrPermissions.overtimeApprovalMgmt || hrPermissions.overtimeAssignmentMgmt ||
        hrPermissions.overtimeRateMgmt || hrPermissions.overtimeReportView
    val canViewOutdoorDuty: Boolean get() = isHospitalAdmin || hrPermissions.outdoorDutyMgmt ||
        hrPermissions.outdoorDutyPolicyMgmt || hrPermissions.outdoorDutyRequestMgmt ||
        hrPermissions.outdoorDutyApprovalMgmt || hrPermissions.outdoorDutyReportView
    val canViewPayroll: Boolean get() = isHospitalAdmin || hrPermissions.payrollView ||
        hrPermissions.payrollProcess || hrPermissions.salaryComponentMgmt ||
        hrPermissions.salaryStructureMgmt || hrPermissions.payrollGenerate ||
        hrPermissions.payrollVerify || hrPermissions.payrollApprove ||
        hrPermissions.payrollReportView || hrPermissions.salaryHoldMgmt
    val canViewSalarySlips: Boolean get() = isHospitalAdmin || hrPermissions.salarySlipGenerate ||
        hrPermissions.salarySlipView || hrPermissions.payrollReportExport ||
        hrPermissions.salaryPaymentHistoryView || hrPermissions.payrollReportView
    val canViewLoans: Boolean get() = isHospitalAdmin || hrPermissions.loanPolicyMgmt ||
        hrPermissions.loanRequestMgmt || hrPermissions.loanApprovalMgmt ||
        hrPermissions.loanDisbursementMgmt || hrPermissions.loanRepaymentMgmt ||
        hrPermissions.loanReportView
    val canViewExit: Boolean get() = isHospitalAdmin || hrPermissions.resignationPolicyMgmt ||
        hrPermissions.resignationReviewMgmt || hrPermissions.resignationApprovalMgmt ||
        hrPermissions.noticePeriodMgmt || hrPermissions.handoverMgmt ||
        hrPermissions.assetReturnMgmt || hrPermissions.exitInterviewMgmt ||
        hrPermissions.exitClearanceMgmt || hrPermissions.finalSettlementMgmt ||
        hrPermissions.exitDocumentMgmt || hrPermissions.exitReportView
    val canViewProfileRequests: Boolean get() = isHospitalAdmin || hrPermissions.employeeProfileRequestMgmt ||
        hrPermissions.employeeDashboardConfig
    val canViewNotificationsHub: Boolean get() = isHospitalAdmin || hrPermissions.employeeDashboardConfig ||
        hrPermissions.employeeProfileRequestMgmt || hrPermissions.employeeSupportMgmt ||
        hrPermissions.employeeAnnouncementMgmt || hrPermissions.announcementsMgmt
    val canViewReports: Boolean get() = isHospitalAdmin || hrPermissions.reportsView ||
        hrPermissions.payrollReportView || hrPermissions.payrollReportExport ||
        hrPermissions.leaveReportView || hrPermissions.overtimeReportView ||
        hrPermissions.outdoorDutyReportView || hrPermissions.loanReportView ||
        hrPermissions.exitReportView
    val canViewRecentActivities: Boolean get() = isHospitalAdmin || hrPermissions.reportsView
    val canViewBirthdays: Boolean get() = canViewEmployees

    fun isQuickActionAllowed(key: AdminQuickActionKey): Boolean = when (key) {
        AdminQuickActionKey.EMPLOYEES -> canViewEmployees
        AdminQuickActionKey.ATTENDANCE -> canViewAttendance || canViewOutdoorDuty
        AdminQuickActionKey.LEAVE -> canViewLeave
        AdminQuickActionKey.SHIFTS -> canViewShifts
        AdminQuickActionKey.OVERTIME -> canViewOvertime
        AdminQuickActionKey.OUTDOOR_DUTY -> canViewOutdoorDuty
        AdminQuickActionKey.PAYROLL -> canViewPayroll
        AdminQuickActionKey.LOANS -> canViewLoans
        AdminQuickActionKey.EXIT -> canViewExit
        AdminQuickActionKey.REPORTS -> canViewSalarySlips || canViewReports
        AdminQuickActionKey.NOTIFICATIONS -> canViewNotificationsHub
        AdminQuickActionKey.HR_ACCOUNTS -> canManageHr
        AdminQuickActionKey.DEPARTMENTS -> canViewDepartments
        AdminQuickActionKey.DESIGNATIONS -> canViewDesignations
        AdminQuickActionKey.DOCUMENTS -> canViewDocuments
        AdminQuickActionKey.JOINING_PROBATION -> canViewJoiningProbation
        AdminQuickActionKey.SHIFT_ASSIGNMENTS -> canViewShifts
        AdminQuickActionKey.CALENDAR -> canViewCalendar
        AdminQuickActionKey.DUTY_ROSTER -> canViewShifts
        AdminQuickActionKey.STAFFING -> canViewStaffing
        AdminQuickActionKey.CORRECTIONS -> canViewCorrections
        AdminQuickActionKey.SALARY_SLIPS -> canViewSalarySlips
        AdminQuickActionKey.ESS_ADMIN -> canViewNotificationsHub
    }

    fun hasAnyPendingApprovalAccess(): Boolean = canViewLeave || canViewCorrections ||
        canViewOvertime || canViewOutdoorDuty || canViewProfileRequests ||
        canViewLoans || canViewExit
}

@Keep
data class EmployeeSummaryStats(
    val totalEmployees: Int = 0,
    val activeEmployees: Int = 0,
    val inactiveEmployees: Int = 0,
    val onLeaveStatusEmployees: Int = 0,
    val totalHrAccounts: Int = 0,
    val activeHrAccounts: Int = 0,
    val inactiveHrAccounts: Int = 0,
    val pendingBackendHrAccounts: Int = 0,
    val available: Boolean = false,
)

@Keep
data class AttendanceSummaryStats(
    val totalRecords: Int = 0,
    val present: Int = 0,
    val late: Int = 0,
    val halfDay: Int = 0,
    val absent: Int = 0,
    val onLeave: Int = 0,
    val pendingValidation: Int = 0,
    val incomplete: Int = 0,
    val attendanceRatePercent: Int = 0,
    val available: Boolean = false,
) {
    /** Present count inclusive of late/half-day check-ins for overview headline. */
    val totalAttended: Int get() = present + late + halfDay
}

@Keep
data class DailyAttendancePoint(
    val dateIso: String = "",
    val shortLabel: String = "",
    val present: Int = 0,
    val late: Int = 0,
    val absent: Int = 0,
    val onLeave: Int = 0,
) {
    val total: Int get() = present + late + absent + onLeave
}

@Keep
data class PendingApprovalsSummary(
    val leave: Int? = null,
    val attendanceCorrections: Int? = null,
    val overtime: Int? = null,
    val outdoorDuty: Int? = null,
    val profileUpdates: Int? = null,
    val loans: Int? = null,
    val resignations: Int? = null,
) {
    fun totalVisible(): Int = listOfNotNull(
        leave,
        attendanceCorrections,
        overtime,
        outdoorDuty,
        profileUpdates,
        loans,
        resignations,
    ).sum()
}

@Keep
data class DepartmentSummaryItem(
    val departmentId: String = "",
    val departmentName: String = "",
    val departmentCode: String = "",
    val totalEmployees: Int = 0,
    val activeEmployees: Int = 0,
    val inactiveEmployees: Int = 0,
)

@Keep
data class UpcomingBirthdayItem(
    val employeeId: String = "",
    val fullName: String = "",
    val employeeCode: String = "",
    val departmentName: String = "",
    val dateOfBirthIso: String = "",
    val birthdayDateIso: String = "",
    val daysUntil: Int = 0,
)

@Keep
data class AdminActivityItem(
    val id: String = "",
    val action: String = "",
    val summary: String = "",
    val entityType: String = "",
    val timestampEpochMs: Long = 0L,
)

@Keep
data class AdminDashboardSnapshot(
    val hospitalId: String = "",
    val userId: String = "",
    val asOfDateIso: String = "",
    val employees: EmployeeSummaryStats = EmployeeSummaryStats(),
    val todayAttendance: AttendanceSummaryStats = AttendanceSummaryStats(),
    val weeklyAttendance: List<DailyAttendancePoint> = emptyList(),
    val monthlyAttendance: AttendanceSummaryStats = AttendanceSummaryStats(),
    val pendingApprovals: PendingApprovalsSummary = PendingApprovalsSummary(),
    val departmentSummaries: List<DepartmentSummaryItem> = emptyList(),
    val upcomingBirthdays: List<UpcomingBirthdayItem> = emptyList(),
    val recentActivities: List<AdminActivityItem> = emptyList(),
    val openSupportCount: Int? = null,
    val unreadNotificationsCount: Int? = null,
    val lastSyncedEpochMs: Long = 0L,
    val dataTruncated: Boolean = false,
) {
    val isEmpty: Boolean
        get() = !employees.available &&
            !todayAttendance.available &&
            !monthlyAttendance.available &&
            weeklyAttendance.all { it.total == 0 } &&
            departmentSummaries.isEmpty() &&
            upcomingBirthdays.isEmpty() &&
            recentActivities.isEmpty() &&
            pendingApprovals.totalVisible() == 0
}
