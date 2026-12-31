package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
enum class HrAccountStatus(val label: String) {
    PENDING_BACKEND("Pending Backend"),
    ACTIVE("Active"),
    INACTIVE("Inactive"),
    RESET_REQUIRED("Reset Required");

    companion object {
        fun fromRaw(raw: String?): HrAccountStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDING_BACKEND
    }
}

enum class HrFilter {
    ALL,
    ACTIVE,
    INACTIVE,
    PENDING_BACKEND,
}

/**
 * Granular configurable HR permissions controlled exclusively by Hospital Admin.
 * Sensitive permissions default to false and are never granted automatically.
 */
@Keep
enum class HrPermissionKey(
    val key: String,
    val label: String,
    val isSensitive: Boolean = false,
) {
    EMPLOYEE_PROFILE_MGMT("employeeProfileMgmt", "Employee profile management"),
    EMPLOYEE_DOCUMENT_MGMT("employeeDocumentMgmt", "Employee document management", isSensitive = true),
    ATTENDANCE_MGMT("attendanceMgmt", "Attendance management"),
    LEAVE_MGMT("leaveMgmt", "Leave management"),
    OT_MGMT("otMgmt", "Overtime (OT) management"),
    OUTDOOR_DUTY_MGMT("outdoorDutyMgmt", "Outdoor duty management"),
    SHIFT_ROSTER_MGMT("shiftRosterMgmt", "Shift & roster management"),
    PAYROLL_VIEW("payrollView", "Payroll viewing", isSensitive = true),
    PAYROLL_PROCESS("payrollProcess", "Payroll processing", isSensitive = true),
    REPORTS_VIEW("reportsView", "Reports", isSensitive = true),
    ANNOUNCEMENTS_MGMT("announcementsMgmt", "Announcements"),
    DEPARTMENT_MANAGEMENT("departmentMgmt", "Department management"),
    DESIGNATION_MANAGEMENT("designationMgmt", "Designation management"),
    HOLIDAY_CALENDAR_MGMT("holidayCalendarMgmt", "Holiday & weekly-off calendar"),
    STAFF_SHORTAGE_MGMT("staffShortageMgmt", "Staff shortage alerts"),
    SHIFT_REPLACEMENT_MGMT("shiftReplacementMgmt", "Shift replacement management"),
    LEAVE_POLICY_MGMT("leavePolicyMgmt", "Leave policy & type management", isSensitive = true),
    LEAVE_REQUEST_MGMT("leaveRequestMgmt", "Leave request verification/approval"),
    LEAVE_BALANCE_MGMT("leaveBalanceMgmt", "Leave balance adjustments", isSensitive = true),
    LEAVE_ACCRUAL_MGMT("leaveAccrualMgmt", "Leave accrual processing", isSensitive = true),
    LEAVE_REPORT_VIEW("leaveReportView", "Leave reports viewing", isSensitive = true),
    OVERTIME_POLICY_MGMT("overtimePolicyMgmt", "Overtime policy management", isSensitive = true),
    OVERTIME_REQUEST_MGMT("overtimeRequestMgmt", "Overtime request management"),
    OVERTIME_APPROVAL_MGMT("overtimeApprovalMgmt", "Overtime verification/approval"),
    OVERTIME_ASSIGNMENT_MGMT("overtimeAssignmentMgmt", "Overtime assignment management"),
    OVERTIME_RATE_MGMT("overtimeRateMgmt", "Overtime rate configuration", isSensitive = true),
    OVERTIME_REPORT_VIEW("overtimeReportView", "Overtime reports & cost viewing", isSensitive = true),
    OUTDOOR_DUTY_POLICY_MGMT("outdoorDutyPolicyMgmt", "Outdoor duty policy management", isSensitive = true),
    OUTDOOR_DUTY_REQUEST_MGMT("outdoorDutyRequestMgmt", "Outdoor duty request management"),
    OUTDOOR_DUTY_APPROVAL_MGMT("outdoorDutyApprovalMgmt", "Outdoor duty verification/approval"),
    OUTDOOR_DUTY_REPORT_VIEW("outdoorDutyReportView", "Outdoor duty reports viewing", isSensitive = true),
    SALARY_COMPONENT_MGMT("salaryComponentMgmt", "Salary component management", isSensitive = true),
    SALARY_STRUCTURE_MGMT("salaryStructureMgmt", "Salary structure management", isSensitive = true),
    PAYROLL_GENERATE("payrollGenerate", "Payroll calculation & generation", isSensitive = true),
    PAYROLL_VERIFY("payrollVerify", "Payroll HR verification", isSensitive = true),
    PAYROLL_APPROVE("payrollApprove", "Payroll approval & finalization", isSensitive = true),
    PAYROLL_REPORT_VIEW("payrollReportView", "Payroll reports viewing", isSensitive = true),
    SALARY_HOLD_MGMT("salaryHoldMgmt", "Salary hold & release management", isSensitive = true),
    SALARY_SLIP_GENERATE("salarySlipGenerate", "Salary slip generation & versioning", isSensitive = true),
    SALARY_SLIP_VIEW("salarySlipView", "Salary slip viewing & sharing", isSensitive = true),
    PAYROLL_REPORT_EXPORT("payrollReportExport", "Payroll report PDF/CSV export", isSensitive = true),
    SALARY_PAYMENT_HISTORY_VIEW("salaryPaymentHistoryView", "Salary payment history viewing", isSensitive = true),
    LOAN_POLICY_MGMT("loanPolicyMgmt", "Loan & advance policy management", isSensitive = true),
    LOAN_REQUEST_MGMT("loanRequestMgmt", "Loan & advance request management", isSensitive = true),
    LOAN_APPROVAL_MGMT("loanApprovalMgmt", "Loan & advance verification/approval", isSensitive = true),
    LOAN_DISBURSEMENT_MGMT("loanDisbursementMgmt", "Loan & advance disbursement recording", isSensitive = true),
    LOAN_REPAYMENT_MGMT("loanRepaymentMgmt", "Loan & advance manual repayment recording", isSensitive = true),
    LOAN_REPORT_VIEW("loanReportView", "Loan & advance reports viewing", isSensitive = true),
    RESIGNATION_POLICY_MGMT("resignationPolicyMgmt", "Resignation policy management", isSensitive = true),
    RESIGNATION_REVIEW_MGMT("resignationReviewMgmt", "Resignation HR review & verification", isSensitive = true),
    RESIGNATION_APPROVAL_MGMT("resignationApprovalMgmt", "Resignation final approval & reinstatement", isSensitive = true),
    NOTICE_PERIOD_MGMT("noticePeriodMgmt", "Notice period, waiver, early release & buyout", isSensitive = true),
    HANDOVER_MGMT("handoverMgmt", "Handover task assignment & review", isSensitive = true),
    ASSET_RETURN_MGMT("assetReturnMgmt", "Company asset return verification", isSensitive = true),
    EXIT_INTERVIEW_MGMT("exitInterviewMgmt", "Confidential exit interview management", isSensitive = true),
    EXIT_CLEARANCE_MGMT("exitClearanceMgmt", "No-dues clearance verification", isSensitive = true),
    FINAL_SETTLEMENT_MGMT("finalSettlementMgmt", "Full & final settlement calculation & approval", isSensitive = true),
    EXIT_DOCUMENT_MGMT("exitDocumentMgmt", "Exit letter & certificate generation", isSensitive = true),
    EXIT_REPORT_VIEW("exitReportView", "Exit reports & analytics viewing", isSensitive = true),
    EMPLOYEE_DASHBOARD_CONFIG("employeeDashboardConfig", "Employee dashboard & widget config", isSensitive = true),
    EMPLOYEE_PROFILE_REQUEST_MGMT("employeeProfileRequestMgmt", "Employee profile update requests", isSensitive = true),
    EMPLOYEE_SUPPORT_MGMT("employeeSupportMgmt", "Employee help & support requests", isSensitive = false),
    EMPLOYEE_ANNOUNCEMENT_MGMT("employeeAnnouncementMgmt", "Hospital announcements management", isSensitive = false);

    companion object {
        fun fromKey(key: String): HrPermissionKey? =
            entries.firstOrNull { it.key == key }
    }
}

/**
 * All configurable HR permissions. Defaults to all false (least privilege) so
 * sensitive operations like payroll processing are never auto-granted.
 */
@Keep
@IgnoreExtraProperties
data class HrPermissions(
    val employeeProfileMgmt: Boolean = false,
    val employeeDocumentMgmt: Boolean = false,
    val attendanceMgmt: Boolean = false,
    val leaveMgmt: Boolean = false,
    val otMgmt: Boolean = false,
    val outdoorDutyMgmt: Boolean = false,
    val shiftRosterMgmt: Boolean = false,
    val payrollView: Boolean = false,
    val payrollProcess: Boolean = false,
    val reportsView: Boolean = false,
    val announcementsMgmt: Boolean = false,
    val departmentMgmt: Boolean = false,
    val designationMgmt: Boolean = false,
    val holidayCalendarMgmt: Boolean = false,
    val staffShortageMgmt: Boolean = false,
    val shiftReplacementMgmt: Boolean = false,
    val leavePolicyMgmt: Boolean = false,
    val leaveRequestMgmt: Boolean = false,
    val leaveBalanceMgmt: Boolean = false,
    val leaveAccrualMgmt: Boolean = false,
    val leaveReportView: Boolean = false,
    val overtimePolicyMgmt: Boolean = false,
    val overtimeRequestMgmt: Boolean = false,
    val overtimeApprovalMgmt: Boolean = false,
    val overtimeAssignmentMgmt: Boolean = false,
    val overtimeRateMgmt: Boolean = false,
    val overtimeReportView: Boolean = false,
    val outdoorDutyPolicyMgmt: Boolean = false,
    val outdoorDutyRequestMgmt: Boolean = false,
    val outdoorDutyApprovalMgmt: Boolean = false,
    val outdoorDutyReportView: Boolean = false,
    val salaryComponentMgmt: Boolean = false,
    val salaryStructureMgmt: Boolean = false,
    val payrollGenerate: Boolean = false,
    val payrollVerify: Boolean = false,
    val payrollApprove: Boolean = false,
    val payrollReportView: Boolean = false,
    val salaryHoldMgmt: Boolean = false,
    val salarySlipGenerate: Boolean = false,
    val salarySlipView: Boolean = false,
    val payrollReportExport: Boolean = false,
    val salaryPaymentHistoryView: Boolean = false,
    val loanPolicyMgmt: Boolean = false,
    val loanRequestMgmt: Boolean = false,
    val loanApprovalMgmt: Boolean = false,
    val loanDisbursementMgmt: Boolean = false,
    val loanRepaymentMgmt: Boolean = false,
    val loanReportView: Boolean = false,
    val resignationPolicyMgmt: Boolean = false,
    val resignationReviewMgmt: Boolean = false,
    val resignationApprovalMgmt: Boolean = false,
    val noticePeriodMgmt: Boolean = false,
    val handoverMgmt: Boolean = false,
    val assetReturnMgmt: Boolean = false,
    val exitInterviewMgmt: Boolean = false,
    val exitClearanceMgmt: Boolean = false,
    val finalSettlementMgmt: Boolean = false,
    val exitDocumentMgmt: Boolean = false,
    val exitReportView: Boolean = false,
    val employeeDashboardConfig: Boolean = false,
    val employeeProfileRequestMgmt: Boolean = false,
    val employeeSupportMgmt: Boolean = false,
    val employeeAnnouncementMgmt: Boolean = false,
) {
    fun hasPermission(permission: HrPermissionKey): Boolean = when (permission) {
        HrPermissionKey.EMPLOYEE_PROFILE_MGMT -> employeeProfileMgmt
        HrPermissionKey.EMPLOYEE_DOCUMENT_MGMT -> employeeDocumentMgmt
        HrPermissionKey.ATTENDANCE_MGMT -> attendanceMgmt
        HrPermissionKey.LEAVE_MGMT -> leaveMgmt
        HrPermissionKey.OT_MGMT -> otMgmt
        HrPermissionKey.OUTDOOR_DUTY_MGMT -> outdoorDutyMgmt
        HrPermissionKey.SHIFT_ROSTER_MGMT -> shiftRosterMgmt
        HrPermissionKey.PAYROLL_VIEW -> payrollView
        HrPermissionKey.PAYROLL_PROCESS -> payrollProcess
        HrPermissionKey.REPORTS_VIEW -> reportsView
        HrPermissionKey.ANNOUNCEMENTS_MGMT -> announcementsMgmt
        HrPermissionKey.DEPARTMENT_MANAGEMENT -> departmentMgmt
        HrPermissionKey.DESIGNATION_MANAGEMENT -> designationMgmt
        HrPermissionKey.HOLIDAY_CALENDAR_MGMT -> holidayCalendarMgmt
        HrPermissionKey.STAFF_SHORTAGE_MGMT -> staffShortageMgmt
        HrPermissionKey.SHIFT_REPLACEMENT_MGMT -> shiftReplacementMgmt
        HrPermissionKey.LEAVE_POLICY_MGMT -> leavePolicyMgmt
        HrPermissionKey.LEAVE_REQUEST_MGMT -> leaveRequestMgmt
        HrPermissionKey.LEAVE_BALANCE_MGMT -> leaveBalanceMgmt
        HrPermissionKey.LEAVE_ACCRUAL_MGMT -> leaveAccrualMgmt
        HrPermissionKey.LEAVE_REPORT_VIEW -> leaveReportView
        HrPermissionKey.OVERTIME_POLICY_MGMT -> overtimePolicyMgmt
        HrPermissionKey.OVERTIME_REQUEST_MGMT -> overtimeRequestMgmt
        HrPermissionKey.OVERTIME_APPROVAL_MGMT -> overtimeApprovalMgmt
        HrPermissionKey.OVERTIME_ASSIGNMENT_MGMT -> overtimeAssignmentMgmt
        HrPermissionKey.OVERTIME_RATE_MGMT -> overtimeRateMgmt
        HrPermissionKey.OVERTIME_REPORT_VIEW -> overtimeReportView
        HrPermissionKey.OUTDOOR_DUTY_POLICY_MGMT -> outdoorDutyPolicyMgmt
        HrPermissionKey.OUTDOOR_DUTY_REQUEST_MGMT -> outdoorDutyRequestMgmt
        HrPermissionKey.OUTDOOR_DUTY_APPROVAL_MGMT -> outdoorDutyApprovalMgmt
        HrPermissionKey.OUTDOOR_DUTY_REPORT_VIEW -> outdoorDutyReportView
        HrPermissionKey.SALARY_COMPONENT_MGMT -> salaryComponentMgmt
        HrPermissionKey.SALARY_STRUCTURE_MGMT -> salaryStructureMgmt
        HrPermissionKey.PAYROLL_GENERATE -> payrollGenerate
        HrPermissionKey.PAYROLL_VERIFY -> payrollVerify
        HrPermissionKey.PAYROLL_APPROVE -> payrollApprove
        HrPermissionKey.PAYROLL_REPORT_VIEW -> payrollReportView
        HrPermissionKey.SALARY_HOLD_MGMT -> salaryHoldMgmt
        HrPermissionKey.SALARY_SLIP_GENERATE -> salarySlipGenerate
        HrPermissionKey.SALARY_SLIP_VIEW -> salarySlipView
        HrPermissionKey.PAYROLL_REPORT_EXPORT -> payrollReportExport
        HrPermissionKey.SALARY_PAYMENT_HISTORY_VIEW -> salaryPaymentHistoryView
        HrPermissionKey.LOAN_POLICY_MGMT -> loanPolicyMgmt
        HrPermissionKey.LOAN_REQUEST_MGMT -> loanRequestMgmt
        HrPermissionKey.LOAN_APPROVAL_MGMT -> loanApprovalMgmt
        HrPermissionKey.LOAN_DISBURSEMENT_MGMT -> loanDisbursementMgmt
        HrPermissionKey.LOAN_REPAYMENT_MGMT -> loanRepaymentMgmt
        HrPermissionKey.LOAN_REPORT_VIEW -> loanReportView
        HrPermissionKey.RESIGNATION_POLICY_MGMT -> resignationPolicyMgmt
        HrPermissionKey.RESIGNATION_REVIEW_MGMT -> resignationReviewMgmt
        HrPermissionKey.RESIGNATION_APPROVAL_MGMT -> resignationApprovalMgmt
        HrPermissionKey.NOTICE_PERIOD_MGMT -> noticePeriodMgmt
        HrPermissionKey.HANDOVER_MGMT -> handoverMgmt
        HrPermissionKey.ASSET_RETURN_MGMT -> assetReturnMgmt
        HrPermissionKey.EXIT_INTERVIEW_MGMT -> exitInterviewMgmt
        HrPermissionKey.EXIT_CLEARANCE_MGMT -> exitClearanceMgmt
        HrPermissionKey.FINAL_SETTLEMENT_MGMT -> finalSettlementMgmt
        HrPermissionKey.EXIT_DOCUMENT_MGMT -> exitDocumentMgmt
        HrPermissionKey.EXIT_REPORT_VIEW -> exitReportView
        HrPermissionKey.EMPLOYEE_DASHBOARD_CONFIG -> employeeDashboardConfig
        HrPermissionKey.EMPLOYEE_PROFILE_REQUEST_MGMT -> employeeProfileRequestMgmt
        HrPermissionKey.EMPLOYEE_SUPPORT_MGMT -> employeeSupportMgmt
        HrPermissionKey.EMPLOYEE_ANNOUNCEMENT_MGMT -> employeeAnnouncementMgmt
    }

    fun withPermission(permission: HrPermissionKey, enabled: Boolean): HrPermissions = when (permission) {
        HrPermissionKey.EMPLOYEE_PROFILE_MGMT -> copy(employeeProfileMgmt = enabled)
        HrPermissionKey.EMPLOYEE_DOCUMENT_MGMT -> copy(employeeDocumentMgmt = enabled)
        HrPermissionKey.ATTENDANCE_MGMT -> copy(attendanceMgmt = enabled)
        HrPermissionKey.LEAVE_MGMT -> copy(leaveMgmt = enabled)
        HrPermissionKey.OT_MGMT -> copy(otMgmt = enabled)
        HrPermissionKey.OUTDOOR_DUTY_MGMT -> copy(outdoorDutyMgmt = enabled)
        HrPermissionKey.SHIFT_ROSTER_MGMT -> copy(shiftRosterMgmt = enabled)
        HrPermissionKey.PAYROLL_VIEW -> copy(payrollView = enabled)
        HrPermissionKey.PAYROLL_PROCESS -> copy(payrollProcess = enabled)
        HrPermissionKey.REPORTS_VIEW -> copy(reportsView = enabled)
        HrPermissionKey.ANNOUNCEMENTS_MGMT -> copy(announcementsMgmt = enabled)
        HrPermissionKey.DEPARTMENT_MANAGEMENT -> copy(departmentMgmt = enabled)
        HrPermissionKey.DESIGNATION_MANAGEMENT -> copy(designationMgmt = enabled)
        HrPermissionKey.HOLIDAY_CALENDAR_MGMT -> copy(holidayCalendarMgmt = enabled)
        HrPermissionKey.STAFF_SHORTAGE_MGMT -> copy(staffShortageMgmt = enabled)
        HrPermissionKey.SHIFT_REPLACEMENT_MGMT -> copy(shiftReplacementMgmt = enabled)
        HrPermissionKey.LEAVE_POLICY_MGMT -> copy(leavePolicyMgmt = enabled)
        HrPermissionKey.LEAVE_REQUEST_MGMT -> copy(leaveRequestMgmt = enabled)
        HrPermissionKey.LEAVE_BALANCE_MGMT -> copy(leaveBalanceMgmt = enabled)
        HrPermissionKey.LEAVE_ACCRUAL_MGMT -> copy(leaveAccrualMgmt = enabled)
        HrPermissionKey.LEAVE_REPORT_VIEW -> copy(leaveReportView = enabled)
        HrPermissionKey.OVERTIME_POLICY_MGMT -> copy(overtimePolicyMgmt = enabled)
        HrPermissionKey.OVERTIME_REQUEST_MGMT -> copy(overtimeRequestMgmt = enabled)
        HrPermissionKey.OVERTIME_APPROVAL_MGMT -> copy(overtimeApprovalMgmt = enabled)
        HrPermissionKey.OVERTIME_ASSIGNMENT_MGMT -> copy(overtimeAssignmentMgmt = enabled)
        HrPermissionKey.OVERTIME_RATE_MGMT -> copy(overtimeRateMgmt = enabled)
        HrPermissionKey.OVERTIME_REPORT_VIEW -> copy(overtimeReportView = enabled)
        HrPermissionKey.OUTDOOR_DUTY_POLICY_MGMT -> copy(outdoorDutyPolicyMgmt = enabled)
        HrPermissionKey.OUTDOOR_DUTY_REQUEST_MGMT -> copy(outdoorDutyRequestMgmt = enabled)
        HrPermissionKey.OUTDOOR_DUTY_APPROVAL_MGMT -> copy(outdoorDutyApprovalMgmt = enabled)
        HrPermissionKey.OUTDOOR_DUTY_REPORT_VIEW -> copy(outdoorDutyReportView = enabled)
        HrPermissionKey.SALARY_COMPONENT_MGMT -> copy(salaryComponentMgmt = enabled)
        HrPermissionKey.SALARY_STRUCTURE_MGMT -> copy(salaryStructureMgmt = enabled)
        HrPermissionKey.PAYROLL_GENERATE -> copy(payrollGenerate = enabled)
        HrPermissionKey.PAYROLL_VERIFY -> copy(payrollVerify = enabled)
        HrPermissionKey.PAYROLL_APPROVE -> copy(payrollApprove = enabled)
        HrPermissionKey.PAYROLL_REPORT_VIEW -> copy(payrollReportView = enabled)
        HrPermissionKey.SALARY_HOLD_MGMT -> copy(salaryHoldMgmt = enabled)
        HrPermissionKey.SALARY_SLIP_GENERATE -> copy(salarySlipGenerate = enabled)
        HrPermissionKey.SALARY_SLIP_VIEW -> copy(salarySlipView = enabled)
        HrPermissionKey.PAYROLL_REPORT_EXPORT -> copy(payrollReportExport = enabled)
        HrPermissionKey.SALARY_PAYMENT_HISTORY_VIEW -> copy(salaryPaymentHistoryView = enabled)
        HrPermissionKey.LOAN_POLICY_MGMT -> copy(loanPolicyMgmt = enabled)
        HrPermissionKey.LOAN_REQUEST_MGMT -> copy(loanRequestMgmt = enabled)
        HrPermissionKey.LOAN_APPROVAL_MGMT -> copy(loanApprovalMgmt = enabled)
        HrPermissionKey.LOAN_DISBURSEMENT_MGMT -> copy(loanDisbursementMgmt = enabled)
        HrPermissionKey.LOAN_REPAYMENT_MGMT -> copy(loanRepaymentMgmt = enabled)
        HrPermissionKey.LOAN_REPORT_VIEW -> copy(loanReportView = enabled)
        HrPermissionKey.RESIGNATION_POLICY_MGMT -> copy(resignationPolicyMgmt = enabled)
        HrPermissionKey.RESIGNATION_REVIEW_MGMT -> copy(resignationReviewMgmt = enabled)
        HrPermissionKey.RESIGNATION_APPROVAL_MGMT -> copy(resignationApprovalMgmt = enabled)
        HrPermissionKey.NOTICE_PERIOD_MGMT -> copy(noticePeriodMgmt = enabled)
        HrPermissionKey.HANDOVER_MGMT -> copy(handoverMgmt = enabled)
        HrPermissionKey.ASSET_RETURN_MGMT -> copy(assetReturnMgmt = enabled)
        HrPermissionKey.EXIT_INTERVIEW_MGMT -> copy(exitInterviewMgmt = enabled)
        HrPermissionKey.EXIT_CLEARANCE_MGMT -> copy(exitClearanceMgmt = enabled)
        HrPermissionKey.FINAL_SETTLEMENT_MGMT -> copy(finalSettlementMgmt = enabled)
        HrPermissionKey.EXIT_DOCUMENT_MGMT -> copy(exitDocumentMgmt = enabled)
        HrPermissionKey.EXIT_REPORT_VIEW -> copy(exitReportView = enabled)
        HrPermissionKey.EMPLOYEE_DASHBOARD_CONFIG -> copy(employeeDashboardConfig = enabled)
        HrPermissionKey.EMPLOYEE_PROFILE_REQUEST_MGMT -> copy(employeeProfileRequestMgmt = enabled)
        HrPermissionKey.EMPLOYEE_SUPPORT_MGMT -> copy(employeeSupportMgmt = enabled)
        HrPermissionKey.EMPLOYEE_ANNOUNCEMENT_MGMT -> copy(employeeAnnouncementMgmt = enabled)
    }

    fun enabledCount(): Int = HrPermissionKey.entries.count { hasPermission(it) }

    fun toFirestoreMap(): Map<String, Boolean> = mapOf(
        HrPermissionKey.EMPLOYEE_PROFILE_MGMT.key to employeeProfileMgmt,
        HrPermissionKey.EMPLOYEE_DOCUMENT_MGMT.key to employeeDocumentMgmt,
        HrPermissionKey.ATTENDANCE_MGMT.key to attendanceMgmt,
        HrPermissionKey.LEAVE_MGMT.key to leaveMgmt,
        HrPermissionKey.OT_MGMT.key to otMgmt,
        HrPermissionKey.OUTDOOR_DUTY_MGMT.key to outdoorDutyMgmt,
        HrPermissionKey.SHIFT_ROSTER_MGMT.key to shiftRosterMgmt,
        HrPermissionKey.PAYROLL_VIEW.key to payrollView,
        HrPermissionKey.PAYROLL_PROCESS.key to payrollProcess,
        HrPermissionKey.REPORTS_VIEW.key to reportsView,
        HrPermissionKey.ANNOUNCEMENTS_MGMT.key to announcementsMgmt,
        HrPermissionKey.DEPARTMENT_MANAGEMENT.key to departmentMgmt,
        HrPermissionKey.DESIGNATION_MANAGEMENT.key to designationMgmt,
        HrPermissionKey.HOLIDAY_CALENDAR_MGMT.key to holidayCalendarMgmt,
        HrPermissionKey.STAFF_SHORTAGE_MGMT.key to staffShortageMgmt,
        HrPermissionKey.SHIFT_REPLACEMENT_MGMT.key to shiftReplacementMgmt,
        HrPermissionKey.LEAVE_POLICY_MGMT.key to leavePolicyMgmt,
        HrPermissionKey.LEAVE_REQUEST_MGMT.key to leaveRequestMgmt,
        HrPermissionKey.LEAVE_BALANCE_MGMT.key to leaveBalanceMgmt,
        HrPermissionKey.LEAVE_ACCRUAL_MGMT.key to leaveAccrualMgmt,
        HrPermissionKey.LEAVE_REPORT_VIEW.key to leaveReportView,
        HrPermissionKey.OVERTIME_POLICY_MGMT.key to overtimePolicyMgmt,
        HrPermissionKey.OVERTIME_REQUEST_MGMT.key to overtimeRequestMgmt,
        HrPermissionKey.OVERTIME_APPROVAL_MGMT.key to overtimeApprovalMgmt,
        HrPermissionKey.OVERTIME_ASSIGNMENT_MGMT.key to overtimeAssignmentMgmt,
        HrPermissionKey.OVERTIME_RATE_MGMT.key to overtimeRateMgmt,
        HrPermissionKey.OVERTIME_REPORT_VIEW.key to overtimeReportView,
        HrPermissionKey.OUTDOOR_DUTY_POLICY_MGMT.key to outdoorDutyPolicyMgmt,
        HrPermissionKey.OUTDOOR_DUTY_REQUEST_MGMT.key to outdoorDutyRequestMgmt,
        HrPermissionKey.OUTDOOR_DUTY_APPROVAL_MGMT.key to outdoorDutyApprovalMgmt,
        HrPermissionKey.OUTDOOR_DUTY_REPORT_VIEW.key to outdoorDutyReportView,
        HrPermissionKey.SALARY_COMPONENT_MGMT.key to salaryComponentMgmt,
        HrPermissionKey.SALARY_STRUCTURE_MGMT.key to salaryStructureMgmt,
        HrPermissionKey.PAYROLL_GENERATE.key to payrollGenerate,
        HrPermissionKey.PAYROLL_VERIFY.key to payrollVerify,
        HrPermissionKey.PAYROLL_APPROVE.key to payrollApprove,
        HrPermissionKey.PAYROLL_REPORT_VIEW.key to payrollReportView,
        HrPermissionKey.SALARY_HOLD_MGMT.key to salaryHoldMgmt,
        HrPermissionKey.SALARY_SLIP_GENERATE.key to salarySlipGenerate,
        HrPermissionKey.SALARY_SLIP_VIEW.key to salarySlipView,
        HrPermissionKey.PAYROLL_REPORT_EXPORT.key to payrollReportExport,
        HrPermissionKey.SALARY_PAYMENT_HISTORY_VIEW.key to salaryPaymentHistoryView,
        HrPermissionKey.LOAN_POLICY_MGMT.key to loanPolicyMgmt,
        HrPermissionKey.LOAN_REQUEST_MGMT.key to loanRequestMgmt,
        HrPermissionKey.LOAN_APPROVAL_MGMT.key to loanApprovalMgmt,
        HrPermissionKey.LOAN_DISBURSEMENT_MGMT.key to loanDisbursementMgmt,
        HrPermissionKey.LOAN_REPAYMENT_MGMT.key to loanRepaymentMgmt,
        HrPermissionKey.LOAN_REPORT_VIEW.key to loanReportView,
        HrPermissionKey.RESIGNATION_POLICY_MGMT.key to resignationPolicyMgmt,
        HrPermissionKey.RESIGNATION_REVIEW_MGMT.key to resignationReviewMgmt,
        HrPermissionKey.RESIGNATION_APPROVAL_MGMT.key to resignationApprovalMgmt,
        HrPermissionKey.NOTICE_PERIOD_MGMT.key to noticePeriodMgmt,
        HrPermissionKey.HANDOVER_MGMT.key to handoverMgmt,
        HrPermissionKey.ASSET_RETURN_MGMT.key to assetReturnMgmt,
        HrPermissionKey.EXIT_INTERVIEW_MGMT.key to exitInterviewMgmt,
        HrPermissionKey.EXIT_CLEARANCE_MGMT.key to exitClearanceMgmt,
        HrPermissionKey.FINAL_SETTLEMENT_MGMT.key to finalSettlementMgmt,
        HrPermissionKey.EXIT_DOCUMENT_MGMT.key to exitDocumentMgmt,
        HrPermissionKey.EXIT_REPORT_VIEW.key to exitReportView,
        HrPermissionKey.EMPLOYEE_DASHBOARD_CONFIG.key to employeeDashboardConfig,
        HrPermissionKey.EMPLOYEE_PROFILE_REQUEST_MGMT.key to employeeProfileRequestMgmt,
        HrPermissionKey.EMPLOYEE_SUPPORT_MGMT.key to employeeSupportMgmt,
        HrPermissionKey.EMPLOYEE_ANNOUNCEMENT_MGMT.key to employeeAnnouncementMgmt,
    )

    companion object {
        fun fromMap(raw: Map<String, Boolean>?): HrPermissions {
            if (raw.isNullOrEmpty()) return HrPermissions()
            return HrPermissions(
                employeeProfileMgmt = raw[HrPermissionKey.EMPLOYEE_PROFILE_MGMT.key] == true,
                employeeDocumentMgmt = raw[HrPermissionKey.EMPLOYEE_DOCUMENT_MGMT.key] == true,
                attendanceMgmt = raw[HrPermissionKey.ATTENDANCE_MGMT.key] == true,
                leaveMgmt = raw[HrPermissionKey.LEAVE_MGMT.key] == true,
                otMgmt = raw[HrPermissionKey.OT_MGMT.key] == true,
                outdoorDutyMgmt = raw[HrPermissionKey.OUTDOOR_DUTY_MGMT.key] == true,
                shiftRosterMgmt = raw[HrPermissionKey.SHIFT_ROSTER_MGMT.key] == true,
                payrollView = raw[HrPermissionKey.PAYROLL_VIEW.key] == true,
                payrollProcess = raw[HrPermissionKey.PAYROLL_PROCESS.key] == true,
                reportsView = raw[HrPermissionKey.REPORTS_VIEW.key] == true,
                announcementsMgmt = raw[HrPermissionKey.ANNOUNCEMENTS_MGMT.key] == true,
                departmentMgmt = raw[HrPermissionKey.DEPARTMENT_MANAGEMENT.key] == true,
                designationMgmt = raw[HrPermissionKey.DESIGNATION_MANAGEMENT.key] == true,
                holidayCalendarMgmt = raw[HrPermissionKey.HOLIDAY_CALENDAR_MGMT.key] == true,
                staffShortageMgmt = raw[HrPermissionKey.STAFF_SHORTAGE_MGMT.key] == true,
                shiftReplacementMgmt = raw[HrPermissionKey.SHIFT_REPLACEMENT_MGMT.key] == true,
                leavePolicyMgmt = raw[HrPermissionKey.LEAVE_POLICY_MGMT.key] == true,
                leaveRequestMgmt = raw[HrPermissionKey.LEAVE_REQUEST_MGMT.key] == true,
                leaveBalanceMgmt = raw[HrPermissionKey.LEAVE_BALANCE_MGMT.key] == true,
                leaveAccrualMgmt = raw[HrPermissionKey.LEAVE_ACCRUAL_MGMT.key] == true,
                leaveReportView = raw[HrPermissionKey.LEAVE_REPORT_VIEW.key] == true,
                overtimePolicyMgmt = raw[HrPermissionKey.OVERTIME_POLICY_MGMT.key] == true,
                overtimeRequestMgmt = raw[HrPermissionKey.OVERTIME_REQUEST_MGMT.key] == true,
                overtimeApprovalMgmt = raw[HrPermissionKey.OVERTIME_APPROVAL_MGMT.key] == true,
                overtimeAssignmentMgmt = raw[HrPermissionKey.OVERTIME_ASSIGNMENT_MGMT.key] == true,
                overtimeRateMgmt = raw[HrPermissionKey.OVERTIME_RATE_MGMT.key] == true,
                overtimeReportView = raw[HrPermissionKey.OVERTIME_REPORT_VIEW.key] == true,
                outdoorDutyPolicyMgmt = raw[HrPermissionKey.OUTDOOR_DUTY_POLICY_MGMT.key] == true,
                outdoorDutyRequestMgmt = raw[HrPermissionKey.OUTDOOR_DUTY_REQUEST_MGMT.key] == true,
                outdoorDutyApprovalMgmt = raw[HrPermissionKey.OUTDOOR_DUTY_APPROVAL_MGMT.key] == true,
                outdoorDutyReportView = raw[HrPermissionKey.OUTDOOR_DUTY_REPORT_VIEW.key] == true,
                salaryComponentMgmt = raw[HrPermissionKey.SALARY_COMPONENT_MGMT.key] == true,
                salaryStructureMgmt = raw[HrPermissionKey.SALARY_STRUCTURE_MGMT.key] == true,
                payrollGenerate = raw[HrPermissionKey.PAYROLL_GENERATE.key] == true,
                payrollVerify = raw[HrPermissionKey.PAYROLL_VERIFY.key] == true,
                payrollApprove = raw[HrPermissionKey.PAYROLL_APPROVE.key] == true,
                payrollReportView = raw[HrPermissionKey.PAYROLL_REPORT_VIEW.key] == true,
                salaryHoldMgmt = raw[HrPermissionKey.SALARY_HOLD_MGMT.key] == true,
                salarySlipGenerate = raw[HrPermissionKey.SALARY_SLIP_GENERATE.key] == true,
                salarySlipView = raw[HrPermissionKey.SALARY_SLIP_VIEW.key] == true,
                payrollReportExport = raw[HrPermissionKey.PAYROLL_REPORT_EXPORT.key] == true,
                salaryPaymentHistoryView = raw[HrPermissionKey.SALARY_PAYMENT_HISTORY_VIEW.key] == true,
                loanPolicyMgmt = raw[HrPermissionKey.LOAN_POLICY_MGMT.key] == true,
                loanRequestMgmt = raw[HrPermissionKey.LOAN_REQUEST_MGMT.key] == true,
                loanApprovalMgmt = raw[HrPermissionKey.LOAN_APPROVAL_MGMT.key] == true,
                loanDisbursementMgmt = raw[HrPermissionKey.LOAN_DISBURSEMENT_MGMT.key] == true,
                loanRepaymentMgmt = raw[HrPermissionKey.LOAN_REPAYMENT_MGMT.key] == true,
                loanReportView = raw[HrPermissionKey.LOAN_REPORT_VIEW.key] == true,
                resignationPolicyMgmt = raw[HrPermissionKey.RESIGNATION_POLICY_MGMT.key] == true,
                resignationReviewMgmt = raw[HrPermissionKey.RESIGNATION_REVIEW_MGMT.key] == true,
                resignationApprovalMgmt = raw[HrPermissionKey.RESIGNATION_APPROVAL_MGMT.key] == true,
                noticePeriodMgmt = raw[HrPermissionKey.NOTICE_PERIOD_MGMT.key] == true,
                handoverMgmt = raw[HrPermissionKey.HANDOVER_MGMT.key] == true,
                assetReturnMgmt = raw[HrPermissionKey.ASSET_RETURN_MGMT.key] == true,
                exitInterviewMgmt = raw[HrPermissionKey.EXIT_INTERVIEW_MGMT.key] == true,
                exitClearanceMgmt = raw[HrPermissionKey.EXIT_CLEARANCE_MGMT.key] == true,
                finalSettlementMgmt = raw[HrPermissionKey.FINAL_SETTLEMENT_MGMT.key] == true,
                exitDocumentMgmt = raw[HrPermissionKey.EXIT_DOCUMENT_MGMT.key] == true,
                exitReportView = raw[HrPermissionKey.EXIT_REPORT_VIEW.key] == true,
                employeeDashboardConfig = raw[HrPermissionKey.EMPLOYEE_DASHBOARD_CONFIG.key] == true,
                employeeProfileRequestMgmt = raw[HrPermissionKey.EMPLOYEE_PROFILE_REQUEST_MGMT.key] == true,
                employeeSupportMgmt = raw[HrPermissionKey.EMPLOYEE_SUPPORT_MGMT.key] == true,
                employeeAnnouncementMgmt = raw[HrPermissionKey.EMPLOYEE_ANNOUNCEMENT_MGMT.key] == true,
            )
        }
    }
}

/**
 * Hospital-scoped HR account stored at `/hospitals/{hospitalId}/hrAccounts/{hrId}`.
 * NEVER stores plaintext passwords, password hashes, OTPs, or tokens.
 */
@Keep
@IgnoreExtraProperties
data class HrAccount(
    @DocumentId val id: String = "",
    val hospitalId: String = "",
    val hrUserId: String = "",
    val fullName: String = "",
    val mobileNormalized: String = "",
    val mobileRaw: String = "",
    val emailLower: String = "",
    val department: String? = null,
    val designation: String? = null,
    val joiningDateIso: String = "",
    val status: String = HrAccountStatus.PENDING_BACKEND.name,
    val active: Boolean = false,
    val authUid: String? = null,
    val mustChangePasswordOnFirstLogin: Boolean = true,
    val permissions: Map<String, Boolean> = HrPermissions().toFirestoreMap(),
    val createdByUid: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): HrAccountStatus = HrAccountStatus.fromRaw(status)
    fun parsedPermissions(): HrPermissions = HrPermissions.fromMap(permissions)
    fun isOperational(): Boolean = active && parsedStatus() == HrAccountStatus.ACTIVE && !authUid.isNullOrBlank()
}

data class HospitalAdminDashboardStats(
    val totalEmployees: Int = 0,
    val totalHrAccounts: Int = 0,
    val activeHrAccounts: Int = 0,
    val inactiveHrAccounts: Int = 0,
    val pendingBackendHrAccounts: Int = 0,
    val recentlyAddedEmployees: List<Employee> = emptyList(),
    val recentHrActivities: List<AuditLog> = emptyList(),
)

data class CreateHrAccountInput(
    val hospitalId: String,
    val hrUserId: String,
    val fullName: String,
    val mobile: String,
    val email: String,
    val department: String = "",
    val designation: String = "",
    val joiningDateIso: String,
    val requestedActive: Boolean = true,
    val permissions: HrPermissions = HrPermissions(),
)

data class UpdateHrAccountInput(
    val fullName: String,
    val mobile: String,
    val email: String,
    val department: String = "",
    val designation: String = "",
    val joiningDateIso: String,
)

/**
 * One-time credential handoff returned ONLY by the trusted HTTPS provisioning backend.
 * Never generated client-side, never persisted, and cleared on dialog dismiss.
 */
data class HrCredentialHandoff(
    val hospitalId: String,
    val hrId: String,
    val hrUserId: String,
    val fullName: String,
    val temporaryPassword: String,
    val mustChangePassword: Boolean = true,
)

sealed interface HrProvisionResult {
    data class Provisioned(
        val hrId: String,
        val authUid: String,
        val hrUserId: String,
        val status: HrAccountStatus,
        val temporaryPassword: String?,
        val message: String,
    ) : HrProvisionResult

    data class BackendNotConfigured(val message: String) : HrProvisionResult
    data class Duplicate(val field: String, val message: String) : HrProvisionResult
    data class Forbidden(val message: String) : HrProvisionResult
    data class Error(val message: String) : HrProvisionResult
}
