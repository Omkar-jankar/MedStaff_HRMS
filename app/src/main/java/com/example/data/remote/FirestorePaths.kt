package com.example.data.remote

object FirestorePaths {
    // Root governance & tenant collections
    const val SUPER_ADMINS = "superAdmins"
    const val HOSPITALS = "hospitals"
    const val USERS = "users"
    const val PLATFORM_CONFIG = "platformConfig"
    const val PLATFORM_AUDIT_LOGS = "platformAuditLogs"
    const val SECURITY_ALERTS = "securityAlerts"
    const val SUPER_ADMIN_SESSIONS = "superAdminSessions"
    const val HOSPITAL_REG_INDEX = "hospitalRegIndex"
    const val HOSPITAL_ADMIN_INDEX = "hospitalAdminIndex"
    const val ADMIN_USER_ID_INDEX = "adminUserIdIndex"
    const val ADMIN_EMAIL_INDEX = "adminEmailIndex"
    const val SUBSCRIPTION_PLANS = "subscriptionPlans"
    const val PLATFORM_SETTINGS = "platformSettings"
    const val GLOBAL_USER_ID_INDEX = "globalUserIdIndex"
    const val GLOBAL_MOBILE_INDEX = "globalMobileIndex"
    const val GLOBAL_EMAIL_INDEX = "globalEmailIndex"

    const val AUTH_SESSIONS = "authSessions"

    const val SUPER_ADMIN_LOCK_DOC = "superAdminLock"
    const val PLATFORM_STATS_DOC = "platformStats"
    const val SUBSCRIPTION_CONFIG_DOC = "subscriptionConfig"
    const val AUTH_SECURITY_CONFIG_DOC = "authSecurityConfig"

    // Hospital-scoped isolated subcollection names
    const val DEPARTMENTS = "departments"
    const val DESIGNATIONS = "designations"
    const val EMPLOYEES = "employees"
    const val ATTENDANCE = "attendance"
    const val LEAVE = "leave"
    const val SHIFTS = "shifts"
    const val PAYROLL = "payroll"
    const val NOTIFICATIONS = "notifications"
    const val AUDIT_LOGS = "auditLogs"
    const val SUBSCRIPTIONS = "subscriptions"
    const val SUBSCRIPTION_HISTORY = "subscriptionHistory"
    const val HR_ACCOUNTS = "hrAccounts"
    const val DEPT_NAME_INDEX = "deptNameIndex"
    const val DEPT_CODE_INDEX = "deptCodeIndex"
    const val DESIG_NAME_INDEX = "desigNameIndex"
    const val DESIG_CODE_INDEX = "desigCodeIndex"

    fun superAdminDoc(uid: String): String = "$SUPER_ADMINS/$uid"
    fun superAdminLockDoc(): String = "$PLATFORM_CONFIG/$SUPER_ADMIN_LOCK_DOC"
    fun platformStatsDoc(): String = "$PLATFORM_CONFIG/$PLATFORM_STATS_DOC"
    fun subscriptionConfigDoc(): String = "$PLATFORM_SETTINGS/$SUBSCRIPTION_CONFIG_DOC"
    fun authSecurityConfigDoc(): String = "$PLATFORM_SETTINGS/$AUTH_SECURITY_CONFIG_DOC"
    fun authSessionDoc(sessionId: String): String = "$AUTH_SESSIONS/$sessionId"
    fun subscriptionPlanDoc(planId: String): String = "$SUBSCRIPTION_PLANS/$planId"
    fun platformAuditLogDoc(logId: String): String = "$PLATFORM_AUDIT_LOGS/$logId"
    fun securityAlertDoc(alertId: String): String = "$SECURITY_ALERTS/$alertId"
    fun superAdminSessionDoc(sessionId: String): String = "$SUPER_ADMIN_SESSIONS/$sessionId"
    fun hospitalRegIndexDoc(regKey: String): String = "$HOSPITAL_REG_INDEX/$regKey"
    fun hospitalAdminIndexDoc(hospitalId: String): String = "$HOSPITAL_ADMIN_INDEX/$hospitalId"
    fun adminUserIdIndexDoc(userIdKey: String): String = "$ADMIN_USER_ID_INDEX/$userIdKey"
    fun adminEmailIndexDoc(emailKey: String): String = "$ADMIN_EMAIL_INDEX/$emailKey"
    fun globalUserIdIndexDoc(userIdKey: String): String = "$GLOBAL_USER_ID_INDEX/$userIdKey"
    fun globalMobileIndexDoc(mobileKey: String): String = "$GLOBAL_MOBILE_INDEX/$mobileKey"
    fun globalEmailIndexDoc(emailKey: String): String = "$GLOBAL_EMAIL_INDEX/$emailKey"
    fun hospitalDoc(hospitalId: String): String = "$HOSPITALS/$hospitalId"
    fun userDoc(userId: String): String = "$USERS/$userId"
    fun departments(hospitalId: String): String = "$HOSPITALS/$hospitalId/$DEPARTMENTS"
    fun departmentDoc(hospitalId: String, departmentId: String): String = "$HOSPITALS/$hospitalId/$DEPARTMENTS/$departmentId"
    fun designations(hospitalId: String): String = "$HOSPITALS/$hospitalId/$DESIGNATIONS"
    fun designationDoc(hospitalId: String, designationId: String): String = "$HOSPITALS/$hospitalId/$DESIGNATIONS/$designationId"
    fun deptNameIndexDoc(hospitalId: String, key: String): String = "$HOSPITALS/$hospitalId/$DEPT_NAME_INDEX/$key"
    fun deptCodeIndexDoc(hospitalId: String, key: String): String = "$HOSPITALS/$hospitalId/$DEPT_CODE_INDEX/$key"
    fun desigNameIndexDoc(hospitalId: String, key: String): String = "$HOSPITALS/$hospitalId/$DESIG_NAME_INDEX/$key"
    fun desigCodeIndexDoc(hospitalId: String, key: String): String = "$HOSPITALS/$hospitalId/$DESIG_CODE_INDEX/$key"
    fun employees(hospitalId: String): String = "$HOSPITALS/$hospitalId/$EMPLOYEES"
    fun employeeDoc(hospitalId: String, employeeId: String): String = "$HOSPITALS/$hospitalId/$EMPLOYEES/$employeeId"
    fun attendance(hospitalId: String): String = "$HOSPITALS/$hospitalId/$ATTENDANCE"
    fun leave(hospitalId: String): String = "$HOSPITALS/$hospitalId/$LEAVE"
    fun shifts(hospitalId: String): String = "$HOSPITALS/$hospitalId/$SHIFTS"
    fun payroll(hospitalId: String): String = "$HOSPITALS/$hospitalId/$PAYROLL"
    fun notifications(hospitalId: String): String = "$HOSPITALS/$hospitalId/$NOTIFICATIONS"
    fun auditLogs(hospitalId: String): String = "$HOSPITALS/$hospitalId/$AUDIT_LOGS"
    fun hrAccounts(hospitalId: String): String = "$HOSPITALS/$hospitalId/$HR_ACCOUNTS"
    fun hrAccountDoc(hospitalId: String, hrId: String): String = "$HOSPITALS/$hospitalId/$HR_ACCOUNTS/$hrId"
    fun subscriptions(hospitalId: String): String = "$HOSPITALS/$hospitalId/$SUBSCRIPTIONS"
    fun subscriptionDoc(hospitalId: String, subscriptionId: String): String =
        "$HOSPITALS/$hospitalId/$SUBSCRIPTIONS/$subscriptionId"
    fun subscriptionHistory(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$SUBSCRIPTION_HISTORY"
    fun subscriptionHistoryDoc(hospitalId: String, historyId: String): String =
        "$HOSPITALS/$hospitalId/$SUBSCRIPTION_HISTORY/$historyId"

    const val DOCUMENTS = "documents"
    const val VERIFICATION_HISTORY = "verificationHistory"
    const val ID_CARDS = "idCards"

    fun employeeDocuments(hospitalId: String, employeeId: String): String =
        "$HOSPITALS/$hospitalId/$EMPLOYEES/$employeeId/$DOCUMENTS"
    fun employeeDocumentDoc(hospitalId: String, employeeId: String, documentId: String): String =
        "$HOSPITALS/$hospitalId/$EMPLOYEES/$employeeId/$DOCUMENTS/$documentId"
    fun documentVerificationHistory(hospitalId: String, employeeId: String, documentId: String): String =
        "$HOSPITALS/$hospitalId/$EMPLOYEES/$employeeId/$DOCUMENTS/$documentId/$VERIFICATION_HISTORY"
    fun employeeIdCardDoc(hospitalId: String, employeeId: String, cardId: String = "current"): String =
        "$HOSPITALS/$hospitalId/$EMPLOYEES/$employeeId/$ID_CARDS/$cardId"

    // Phase 10: Joining & Probation Management
    const val JOINING_RECORDS = "joiningRecords"
    const val CHECKLIST_ITEMS = "checklistItems"
    const val JOINING_CHECKLIST_TEMPLATES = "joiningChecklistTemplates"
    const val PROBATION_POLICIES = "probationPolicies"
    const val PROBATION_RECORDS = "probationRecords"
    const val PROBATION_REVIEWS = "reviews"
    const val PROBATION_EXTENSIONS = "extensions"
    const val PROBATION_CONFIRMATIONS = "confirmations"
    const val JOINING_PROBATION_STATS = "joiningProbationStats"

    fun joiningRecords(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$JOINING_RECORDS"
    fun joiningRecordDoc(hospitalId: String, recordId: String): String =
        "$HOSPITALS/$hospitalId/$JOINING_RECORDS/$recordId"
    fun joiningChecklistItems(hospitalId: String, recordId: String): String =
        "$HOSPITALS/$hospitalId/$JOINING_RECORDS/$recordId/$CHECKLIST_ITEMS"
    fun joiningChecklistItemDoc(hospitalId: String, recordId: String, itemId: String): String =
        "$HOSPITALS/$hospitalId/$JOINING_RECORDS/$recordId/$CHECKLIST_ITEMS/$itemId"
    fun joiningChecklistTemplates(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$JOINING_CHECKLIST_TEMPLATES"
    fun joiningChecklistTemplateDoc(hospitalId: String, templateId: String): String =
        "$HOSPITALS/$hospitalId/$JOINING_CHECKLIST_TEMPLATES/$templateId"
    fun probationPolicies(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$PROBATION_POLICIES"
    fun probationPolicyDoc(hospitalId: String, policyId: String = "default"): String =
        "$HOSPITALS/$hospitalId/$PROBATION_POLICIES/$policyId"
    fun probationRecords(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$PROBATION_RECORDS"
    fun probationRecordDoc(hospitalId: String, employeeId: String): String =
        "$HOSPITALS/$hospitalId/$PROBATION_RECORDS/$employeeId"
    fun probationReviews(hospitalId: String, employeeId: String): String =
        "$HOSPITALS/$hospitalId/$PROBATION_RECORDS/$employeeId/$PROBATION_REVIEWS"
    fun probationExtensions(hospitalId: String, employeeId: String): String =
        "$HOSPITALS/$hospitalId/$PROBATION_RECORDS/$employeeId/$PROBATION_EXTENSIONS"
    fun probationConfirmations(hospitalId: String, employeeId: String): String =
        "$HOSPITALS/$hospitalId/$PROBATION_RECORDS/$employeeId/$PROBATION_CONFIRMATIONS"
    fun joiningProbationStatsDoc(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$JOINING_PROBATION_STATS/current"

    // Phase 11: Custom Shift Management
    const val SHIFT_HISTORY = "history"
    const val SHIFT_CODE_INDEX = "shiftCodeIndex"
    const val SHIFT_STATS = "shiftStats"

    fun shiftDoc(hospitalId: String, shiftId: String): String =
        "$HOSPITALS/$hospitalId/$SHIFTS/$shiftId"
    fun shiftHistory(hospitalId: String, shiftId: String): String =
        "$HOSPITALS/$hospitalId/$SHIFTS/$shiftId/$SHIFT_HISTORY"
    fun shiftHistoryDoc(hospitalId: String, shiftId: String, historyId: String): String =
        "$HOSPITALS/$hospitalId/$SHIFTS/$shiftId/$SHIFT_HISTORY/$historyId"
    fun shiftCodeIndexDoc(hospitalId: String, key: String): String =
        "$HOSPITALS/$hospitalId/$SHIFT_CODE_INDEX/$key"
    fun shiftStatsDoc(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$SHIFT_STATS/current"

    // Phase 12: Flexible Shift Assignment
    const val SHIFT_ASSIGNMENTS = "shiftAssignments"
    const val SHIFT_SLOT_LOCKS = "shiftSlotLocks"
    const val SHIFT_ASSIGNMENT_STATS = "shiftAssignmentStats"

    fun shiftAssignments(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$SHIFT_ASSIGNMENTS"
    fun shiftAssignmentDoc(hospitalId: String, assignmentId: String): String =
        "$HOSPITALS/$hospitalId/$SHIFT_ASSIGNMENTS/$assignmentId"
    fun shiftAssignmentHistory(hospitalId: String, assignmentId: String): String =
        "$HOSPITALS/$hospitalId/$SHIFT_ASSIGNMENTS/$assignmentId/$SHIFT_HISTORY"
    fun shiftAssignmentHistoryDoc(hospitalId: String, assignmentId: String, historyId: String): String =
        "$HOSPITALS/$hospitalId/$SHIFT_ASSIGNMENTS/$assignmentId/$SHIFT_HISTORY/$historyId"
    fun shiftSlotLockDoc(hospitalId: String, lockKey: String): String =
        "$HOSPITALS/$hospitalId/$SHIFT_SLOT_LOCKS/$lockKey"
    fun shiftAssignmentStatsDoc(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$SHIFT_ASSIGNMENT_STATS/current"

    // Phase 13: Weekly Off & Holiday Calendar
    const val HOLIDAYS = "holidays"
    const val HOLIDAY_SLOT_LOCKS = "holidaySlotLocks"
    const val WEEKLY_OFF_POLICIES = "weeklyOffPolicies"
    const val WEEKLY_OFF_EXCEPTIONS = "weeklyOffExceptions"
    const val ROTATION_PATTERNS = "rotationPatterns"
    const val CALENDAR_STATS = "calendarStats"

    fun holidays(hospitalId: String): String = "$HOSPITALS/$hospitalId/$HOLIDAYS"
    fun holidayDoc(hospitalId: String, holidayId: String): String = "$HOSPITALS/$hospitalId/$HOLIDAYS/$holidayId"
    fun holidayHistory(hospitalId: String, holidayId: String): String = "$HOSPITALS/$hospitalId/$HOLIDAYS/$holidayId/$SHIFT_HISTORY"
    fun holidayHistoryDoc(hospitalId: String, holidayId: String, historyId: String): String =
        "$HOSPITALS/$hospitalId/$HOLIDAYS/$holidayId/$SHIFT_HISTORY/$historyId"
    fun holidaySlotLockDoc(hospitalId: String, lockKey: String): String =
        "$HOSPITALS/$hospitalId/$HOLIDAY_SLOT_LOCKS/$lockKey"
    fun weeklyOffPolicies(hospitalId: String): String = "$HOSPITALS/$hospitalId/$WEEKLY_OFF_POLICIES"
    fun weeklyOffPolicyDoc(hospitalId: String, policyId: String): String = "$HOSPITALS/$hospitalId/$WEEKLY_OFF_POLICIES/$policyId"
    fun weeklyOffPolicyHistory(hospitalId: String, policyId: String): String =
        "$HOSPITALS/$hospitalId/$WEEKLY_OFF_POLICIES/$policyId/$SHIFT_HISTORY"
    fun weeklyOffPolicyHistoryDoc(hospitalId: String, policyId: String, historyId: String): String =
        "$HOSPITALS/$hospitalId/$WEEKLY_OFF_POLICIES/$policyId/$SHIFT_HISTORY/$historyId"
    fun weeklyOffExceptions(hospitalId: String): String = "$HOSPITALS/$hospitalId/$WEEKLY_OFF_EXCEPTIONS"
    fun weeklyOffExceptionDoc(hospitalId: String, exceptionId: String): String =
        "$HOSPITALS/$hospitalId/$WEEKLY_OFF_EXCEPTIONS/$exceptionId"
    fun rotationPatterns(hospitalId: String): String = "$HOSPITALS/$hospitalId/$ROTATION_PATTERNS"
    fun rotationPatternDoc(hospitalId: String, rotationId: String): String = "$HOSPITALS/$hospitalId/$ROTATION_PATTERNS/$rotationId"
    fun rotationPatternHistory(hospitalId: String, rotationId: String): String =
        "$HOSPITALS/$hospitalId/$ROTATION_PATTERNS/$rotationId/$SHIFT_HISTORY"
    fun rotationPatternHistoryDoc(hospitalId: String, rotationId: String, historyId: String): String =
        "$HOSPITALS/$hospitalId/$ROTATION_PATTERNS/$rotationId/$SHIFT_HISTORY/$historyId"
    fun calendarStatsDoc(hospitalId: String): String = "$HOSPITALS/$hospitalId/$CALENDAR_STATS/current"

    // Phase 14: Monthly Duty Roster Management
    const val DUTY_ROSTERS = "dutyRosters"
    const val DUTY_ROSTER_ENTRIES = "entries"
    const val DUTY_ROSTER_LOCKS = "dutyRosterLocks"
    const val DUTY_ROSTER_STATS = "dutyRosterStats"

    fun dutyRosters(hospitalId: String): String = "$HOSPITALS/$hospitalId/$DUTY_ROSTERS"
    fun dutyRosterDoc(hospitalId: String, rosterId: String): String =
        "$HOSPITALS/$hospitalId/$DUTY_ROSTERS/$rosterId"
    fun dutyRosterEntries(hospitalId: String, rosterId: String): String =
        "$HOSPITALS/$hospitalId/$DUTY_ROSTERS/$rosterId/$DUTY_ROSTER_ENTRIES"
    fun dutyRosterEntryDoc(hospitalId: String, rosterId: String, entryId: String): String =
        "$HOSPITALS/$hospitalId/$DUTY_ROSTERS/$rosterId/$DUTY_ROSTER_ENTRIES/$entryId"
    fun dutyRosterHistory(hospitalId: String, rosterId: String): String =
        "$HOSPITALS/$hospitalId/$DUTY_ROSTERS/$rosterId/$SHIFT_HISTORY"
    fun dutyRosterHistoryDoc(hospitalId: String, rosterId: String, historyId: String): String =
        "$HOSPITALS/$hospitalId/$DUTY_ROSTERS/$rosterId/$SHIFT_HISTORY/$historyId"
    fun dutyRosterLockDoc(hospitalId: String, lockKey: String): String =
        "$HOSPITALS/$hospitalId/$DUTY_ROSTER_LOCKS/$lockKey"
    fun dutyRosterStatsDoc(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$DUTY_ROSTER_STATS/current"

    // Phase 15: Staff Shortage Alerts & Shift Replacement
    const val STAFFING_CONFIG = "staffingConfig"
    const val STAFFING_REQUIREMENTS = "staffingRequirements"
    const val STAFF_SHORTAGE_ALERTS = "staffShortageAlerts"
    const val REPLACEMENT_REQUESTS = "replacementRequests"
    const val STAFFING_STATS = "staffingStats"

    fun staffingConfigDoc(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$STAFFING_CONFIG/default"
    fun staffingRequirements(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$STAFFING_REQUIREMENTS"
    fun staffingRequirementDoc(hospitalId: String, requirementId: String): String =
        "$HOSPITALS/$hospitalId/$STAFFING_REQUIREMENTS/$requirementId"
    fun staffShortageAlerts(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$STAFF_SHORTAGE_ALERTS"
    fun staffShortageAlertDoc(hospitalId: String, alertId: String): String =
        "$HOSPITALS/$hospitalId/$STAFF_SHORTAGE_ALERTS/$alertId"
    fun replacementRequests(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$REPLACEMENT_REQUESTS"
    fun replacementRequestDoc(hospitalId: String, requestId: String): String =
        "$HOSPITALS/$hospitalId/$REPLACEMENT_REQUESTS/$requestId"
    fun replacementRequestHistory(hospitalId: String, requestId: String): String =
        "$HOSPITALS/$hospitalId/$REPLACEMENT_REQUESTS/$requestId/$SHIFT_HISTORY"
    fun replacementRequestHistoryDoc(hospitalId: String, requestId: String, historyId: String): String =
        "$HOSPITALS/$hospitalId/$REPLACEMENT_REQUESTS/$requestId/$SHIFT_HISTORY/$historyId"
    fun staffingStatsDoc(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$STAFFING_STATS/current"

    // Phase 16: GPS + Live Selfie Attendance Management
    const val ATTENDANCE_LOCATIONS = "attendanceLocations"
    const val OUTDOOR_DUTY_REQUESTS = "outdoorDutyRequests"
    const val ATTENDANCE_AUDIT = "attendanceAudit"
    const val ATTENDANCE_STATS = "attendanceStats"

    fun attendanceDoc(hospitalId: String, attendanceId: String): String =
        "$HOSPITALS/$hospitalId/$ATTENDANCE/$attendanceId"
    fun attendanceLocations(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$ATTENDANCE_LOCATIONS"
    fun attendanceLocationDoc(hospitalId: String, locationId: String): String =
        "$HOSPITALS/$hospitalId/$ATTENDANCE_LOCATIONS/$locationId"
    fun outdoorDutyRequests(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$OUTDOOR_DUTY_REQUESTS"
    fun outdoorDutyRequestDoc(hospitalId: String, requestId: String): String =
        "$HOSPITALS/$hospitalId/$OUTDOOR_DUTY_REQUESTS/$requestId"
    fun attendanceAudit(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$ATTENDANCE_AUDIT"
    fun attendanceAuditDoc(hospitalId: String, auditId: String): String =
        "$HOSPITALS/$hospitalId/$ATTENDANCE_AUDIT/$auditId"
    fun attendanceStatsDoc(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$ATTENDANCE_STATS/current"

    // Phase 17: Attendance Correction & Regularization Management
    const val ATTENDANCE_CORRECTION_CONFIG = "attendanceCorrectionConfig"
    const val ATTENDANCE_CORRECTION_REQUESTS = "attendanceCorrectionRequests"
    const val ATTENDANCE_CORRECTION_LOCKS = "attendanceCorrectionLocks"
    const val ATTENDANCE_CORRECTION_HISTORY = "correctionHistory"
    const val ATTENDANCE_CORRECTION_STATS = "attendanceCorrectionStats"
    const val PAYROLL_ADJUSTMENT_REFS = "payrollAdjustmentRefs"

    fun attendanceCorrectionConfigDoc(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$ATTENDANCE_CORRECTION_CONFIG/default"
    fun attendanceCorrectionRequests(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$ATTENDANCE_CORRECTION_REQUESTS"
    fun attendanceCorrectionRequestDoc(hospitalId: String, requestId: String): String =
        "$HOSPITALS/$hospitalId/$ATTENDANCE_CORRECTION_REQUESTS/$requestId"
    fun attendanceCorrectionRequestHistory(hospitalId: String, requestId: String): String =
        "$HOSPITALS/$hospitalId/$ATTENDANCE_CORRECTION_REQUESTS/$requestId/$SHIFT_HISTORY"
    fun attendanceCorrectionRequestHistoryDoc(hospitalId: String, requestId: String, historyId: String): String =
        "$HOSPITALS/$hospitalId/$ATTENDANCE_CORRECTION_REQUESTS/$requestId/$SHIFT_HISTORY/$historyId"
    fun attendanceCorrectionLockDoc(hospitalId: String, attendanceId: String): String =
        "$HOSPITALS/$hospitalId/$ATTENDANCE_CORRECTION_LOCKS/$attendanceId"
    fun attendanceCorrectionVersions(hospitalId: String, attendanceId: String): String =
        "$HOSPITALS/$hospitalId/$ATTENDANCE/$attendanceId/$ATTENDANCE_CORRECTION_HISTORY"
    fun attendanceCorrectionVersionDoc(hospitalId: String, attendanceId: String, versionId: String): String =
        "$HOSPITALS/$hospitalId/$ATTENDANCE/$attendanceId/$ATTENDANCE_CORRECTION_HISTORY/$versionId"
    fun payrollAdjustmentRefs(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$PAYROLL_ADJUSTMENT_REFS"
    fun payrollAdjustmentRefDoc(hospitalId: String, refId: String): String =
        "$HOSPITALS/$hospitalId/$PAYROLL_ADJUSTMENT_REFS/$refId"
    fun attendanceCorrectionStatsDoc(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$ATTENDANCE_CORRECTION_STATS/current"

    // Phase 18: Leave Management System
    const val LEAVE_CONFIG = "leaveConfig"
    const val LEAVE_TYPES = "leaveTypes"
    const val LEAVE_TYPE_CODE_LOCKS = "leaveTypeCodeLocks"
    const val LEAVE_POLICIES = "leavePolicies"
    const val LEAVE_BALANCES = "leaveBalances"
    const val LEAVE_BALANCE_TRANSACTIONS = "leaveBalanceTransactions"
    const val LEAVE_REQUESTS = "leaveRequests"
    const val LEAVE_ACCRUAL_RUNS = "leaveAccrualRuns"
    const val LEAVE_AUDIT = "leaveAudit"
    const val LEAVE_STATS = "leaveStats"

    fun leaveConfigDoc(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$LEAVE_CONFIG/default"
    fun leaveTypes(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$LEAVE_TYPES"
    fun leaveTypeDoc(hospitalId: String, leaveTypeId: String): String =
        "$HOSPITALS/$hospitalId/$LEAVE_TYPES/$leaveTypeId"
    fun leaveTypeCodeLockDoc(hospitalId: String, codeKey: String): String =
        "$HOSPITALS/$hospitalId/$LEAVE_TYPE_CODE_LOCKS/$codeKey"
    fun leavePolicies(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$LEAVE_POLICIES"
    fun leavePolicyDoc(hospitalId: String, policyId: String): String =
        "$HOSPITALS/$hospitalId/$LEAVE_POLICIES/$policyId"
    fun leaveBalances(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$LEAVE_BALANCES"
    fun leaveBalanceDoc(hospitalId: String, employeeId: String): String =
        "$HOSPITALS/$hospitalId/$LEAVE_BALANCES/$employeeId"
    fun leaveBalanceTransactions(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$LEAVE_BALANCE_TRANSACTIONS"
    fun leaveBalanceTransactionDoc(hospitalId: String, transactionId: String): String =
        "$HOSPITALS/$hospitalId/$LEAVE_BALANCE_TRANSACTIONS/$transactionId"
    fun leaveRequests(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$LEAVE_REQUESTS"
    fun leaveRequestDoc(hospitalId: String, requestId: String): String =
        "$HOSPITALS/$hospitalId/$LEAVE_REQUESTS/$requestId"
    fun leaveRequestHistory(hospitalId: String, requestId: String): String =
        "$HOSPITALS/$hospitalId/$LEAVE_REQUESTS/$requestId/$SHIFT_HISTORY"
    fun leaveRequestHistoryDoc(hospitalId: String, requestId: String, historyId: String): String =
        "$HOSPITALS/$hospitalId/$LEAVE_REQUESTS/$requestId/$SHIFT_HISTORY/$historyId"
    fun leaveAccrualRuns(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$LEAVE_ACCRUAL_RUNS"
    fun leaveAccrualRunDoc(hospitalId: String, runId: String): String =
        "$HOSPITALS/$hospitalId/$LEAVE_ACCRUAL_RUNS/$runId"
    fun leaveAudit(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$LEAVE_AUDIT"
    fun leaveAuditDoc(hospitalId: String, auditId: String): String =
        "$HOSPITALS/$hospitalId/$LEAVE_AUDIT/$auditId"
    fun leaveStatsDoc(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$LEAVE_STATS/current"

    // Phase 19: Overtime (OT) Management System
    const val OVERTIME_CONFIG = "overtimeConfig"
    const val OVERTIME_POLICIES = "overtimePolicies"
    const val OVERTIME_RATES = "overtimeRates"
    const val OVERTIME_REQUESTS = "overtimeRequests"
    const val OVERTIME_ASSIGNMENTS = "overtimeAssignments"
    const val OVERTIME_HISTORY = "overtimeHistory"
    const val OVERTIME_AUDIT = "overtimeAudit"
    const val OVERTIME_STATS = "overtimeStats"

    fun overtimeConfigDoc(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$OVERTIME_CONFIG/default"
    fun overtimePolicies(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$OVERTIME_POLICIES"
    fun overtimePolicyDoc(hospitalId: String, policyId: String): String =
        "$HOSPITALS/$hospitalId/$OVERTIME_POLICIES/$policyId"
    fun overtimeRates(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$OVERTIME_RATES"
    fun overtimeRateDoc(hospitalId: String, rateId: String): String =
        "$HOSPITALS/$hospitalId/$OVERTIME_RATES/$rateId"
    fun overtimeRequests(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$OVERTIME_REQUESTS"
    fun overtimeRequestDoc(hospitalId: String, requestId: String): String =
        "$HOSPITALS/$hospitalId/$OVERTIME_REQUESTS/$requestId"
    fun overtimeHistory(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$OVERTIME_HISTORY"
    fun overtimeHistoryDoc(hospitalId: String, historyId: String): String =
        "$HOSPITALS/$hospitalId/$OVERTIME_HISTORY/$historyId"
    fun overtimeAssignments(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$OVERTIME_ASSIGNMENTS"
    fun overtimeAssignmentDoc(hospitalId: String, assignmentId: String): String =
        "$HOSPITALS/$hospitalId/$OVERTIME_ASSIGNMENTS/$assignmentId"
    fun overtimeAudit(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$OVERTIME_AUDIT"
    fun overtimeAuditDoc(hospitalId: String, auditId: String): String =
        "$HOSPITALS/$hospitalId/$OVERTIME_AUDIT/$auditId"
    fun overtimeStatsDoc(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$OVERTIME_STATS/current"

    // Phase 20: Outdoor Duty Management System (reuses Phase 16 OUTDOOR_DUTY_REQUESTS)
    const val OUTDOOR_DUTY_CONFIG = "outdoorDutyConfig"
    const val OUTDOOR_DUTY_EVIDENCE = "outdoorDutyEvidence"
    const val OUTDOOR_DUTY_AUDIT = "outdoorDutyAudit"
    const val OUTDOOR_DUTY_STATS = "outdoorDutyStats"

    fun outdoorDutyConfigDoc(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$OUTDOOR_DUTY_CONFIG/default"
    fun outdoorDutyRequestHistory(hospitalId: String, requestId: String): String =
        "$HOSPITALS/$hospitalId/$OUTDOOR_DUTY_REQUESTS/$requestId/$SHIFT_HISTORY"
    fun outdoorDutyRequestHistoryDoc(hospitalId: String, requestId: String, historyId: String): String =
        "$HOSPITALS/$hospitalId/$OUTDOOR_DUTY_REQUESTS/$requestId/$SHIFT_HISTORY/$historyId"
    fun outdoorDutyEvidence(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$OUTDOOR_DUTY_EVIDENCE"
    fun outdoorDutyEvidenceDoc(hospitalId: String, evidenceId: String): String =
        "$HOSPITALS/$hospitalId/$OUTDOOR_DUTY_EVIDENCE/$evidenceId"
    fun outdoorDutyAudit(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$OUTDOOR_DUTY_AUDIT"
    fun outdoorDutyAuditDoc(hospitalId: String, auditId: String): String =
        "$HOSPITALS/$hospitalId/$OUTDOOR_DUTY_AUDIT/$auditId"
    fun outdoorDutyStatsDoc(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$OUTDOOR_DUTY_STATS/current"

    // Phase 21: Salary Structure & Payroll Management
    const val PAYROLL_CONFIG = "payrollConfig"
    const val SALARY_COMPONENTS = "salaryComponents"
    const val SALARY_STRUCTURES = "salaryStructures"
    const val SALARY_STRUCTURE_HISTORY = "salaryStructureHistory"
    const val PAYROLL_PERIODS = "payrollPeriods"
    const val PAYROLL_RUNS = "payrollRuns"
    const val PAYROLL_RUN_EMPLOYEES = "employees"
    const val SALARY_HOLD_RECORDS = "salaryHoldRecords"
    const val PAYROLL_AUDIT = "payrollAudit"
    const val PAYROLL_STATS = "payrollStats"

    fun payrollConfigDoc(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$PAYROLL_CONFIG/default"
    fun salaryComponents(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$SALARY_COMPONENTS"
    fun salaryComponentDoc(hospitalId: String, componentId: String): String =
        "$HOSPITALS/$hospitalId/$SALARY_COMPONENTS/$componentId"
    fun salaryStructures(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$SALARY_STRUCTURES"
    fun salaryStructureDoc(hospitalId: String, structureId: String): String =
        "$HOSPITALS/$hospitalId/$SALARY_STRUCTURES/$structureId"
    fun salaryStructureHistory(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$SALARY_STRUCTURE_HISTORY"
    fun salaryStructureHistoryDoc(hospitalId: String, historyId: String): String =
        "$HOSPITALS/$hospitalId/$SALARY_STRUCTURE_HISTORY/$historyId"
    fun payrollPeriods(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$PAYROLL_PERIODS"
    fun payrollPeriodDoc(hospitalId: String, periodId: String): String =
        "$HOSPITALS/$hospitalId/$PAYROLL_PERIODS/$periodId"
    fun payrollRuns(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$PAYROLL_RUNS"
    fun payrollRunDoc(hospitalId: String, runId: String): String =
        "$HOSPITALS/$hospitalId/$PAYROLL_RUNS/$runId"
    fun payrollRunEmployees(hospitalId: String, runId: String): String =
        "$HOSPITALS/$hospitalId/$PAYROLL_RUNS/$runId/$PAYROLL_RUN_EMPLOYEES"
    fun payrollRunEmployeeDoc(hospitalId: String, runId: String, empPayrollId: String): String =
        "$HOSPITALS/$hospitalId/$PAYROLL_RUNS/$runId/$PAYROLL_RUN_EMPLOYEES/$empPayrollId"
    fun payrollRunHistory(hospitalId: String, runId: String): String =
        "$HOSPITALS/$hospitalId/$PAYROLL_RUNS/$runId/$SHIFT_HISTORY"
    fun payrollRunHistoryDoc(hospitalId: String, runId: String, historyId: String): String =
        "$HOSPITALS/$hospitalId/$PAYROLL_RUNS/$runId/$SHIFT_HISTORY/$historyId"
    fun salaryHoldRecords(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$SALARY_HOLD_RECORDS"
    fun salaryHoldRecordDoc(hospitalId: String, holdId: String): String =
        "$HOSPITALS/$hospitalId/$SALARY_HOLD_RECORDS/$holdId"
    fun payrollAudit(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$PAYROLL_AUDIT"
    fun payrollAuditDoc(hospitalId: String, auditId: String): String =
        "$HOSPITALS/$hospitalId/$PAYROLL_AUDIT/$auditId"
    fun payrollStatsDoc(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$PAYROLL_STATS/current"

    // Phase 22: Salary Slip & Payroll Reports
    const val SALARY_SLIP_CONFIG = "salarySlipConfig"
    const val SALARY_SLIP_RECORDS = "salarySlipRecords"
    const val SALARY_SLIP_NUMBER_LOCKS = "salarySlipNumberLocks"
    const val SALARY_SLIP_VERIFICATION_TOKENS = "salarySlipVerificationTokens"
    const val PAYROLL_REPORT_METADATA = "payrollReportMetadata"

    fun salarySlipConfigDoc(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$SALARY_SLIP_CONFIG/default"
    fun salarySlipRecords(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$SALARY_SLIP_RECORDS"
    fun salarySlipRecordDoc(hospitalId: String, slipId: String): String =
        "$HOSPITALS/$hospitalId/$SALARY_SLIP_RECORDS/$slipId"
    fun salarySlipHistory(hospitalId: String, slipId: String): String =
        "$HOSPITALS/$hospitalId/$SALARY_SLIP_RECORDS/$slipId/$SHIFT_HISTORY"
    fun salarySlipHistoryDoc(hospitalId: String, slipId: String, historyId: String): String =
        "$HOSPITALS/$hospitalId/$SALARY_SLIP_RECORDS/$slipId/$SHIFT_HISTORY/$historyId"
    fun salarySlipNumberLockDoc(hospitalId: String, lockKey: String): String =
        "$HOSPITALS/$hospitalId/$SALARY_SLIP_NUMBER_LOCKS/$lockKey"
    fun salarySlipVerificationTokens(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$SALARY_SLIP_VERIFICATION_TOKENS"
    fun salarySlipVerificationTokenDoc(hospitalId: String, tokenId: String): String =
        "$HOSPITALS/$hospitalId/$SALARY_SLIP_VERIFICATION_TOKENS/$tokenId"
    fun payrollReportMetadata(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$PAYROLL_REPORT_METADATA"
    fun payrollReportMetadataDoc(hospitalId: String, reportId: String): String =
        "$HOSPITALS/$hospitalId/$PAYROLL_REPORT_METADATA/$reportId"

    // Phase 23: Employee Loan & Advance Management
    const val LOAN_POLICIES = "loanPolicies"
    const val LOAN_APPLICATIONS = "loanApplications"
    const val LOAN_ACCOUNTS = "loanAccounts"
    const val LOAN_INSTALLMENTS = "installments"
    const val LOAN_DISBURSEMENTS = "disbursements"
    const val LOAN_REPAYMENTS = "repayments"
    const val LOAN_LEDGER = "ledger"
    const val LOAN_REF_LOCKS = "loanRefLocks"
    const val LOAN_RECOVERY_LOCKS = "loanRecoveryLocks"
    const val LOAN_AUDIT = "loanAudit"

    fun loanPolicies(hospitalId: String): String = "$HOSPITALS/$hospitalId/$LOAN_POLICIES"
    fun loanPolicyDoc(hospitalId: String, policyId: String): String = "$HOSPITALS/$hospitalId/$LOAN_POLICIES/$policyId"
    fun loanApplications(hospitalId: String): String = "$HOSPITALS/$hospitalId/$LOAN_APPLICATIONS"
    fun loanApplicationDoc(hospitalId: String, applicationId: String): String =
        "$HOSPITALS/$hospitalId/$LOAN_APPLICATIONS/$applicationId"
    fun loanApplicationHistory(hospitalId: String, applicationId: String): String =
        "$HOSPITALS/$hospitalId/$LOAN_APPLICATIONS/$applicationId/$SHIFT_HISTORY"
    fun loanApplicationHistoryDoc(hospitalId: String, applicationId: String, historyId: String): String =
        "$HOSPITALS/$hospitalId/$LOAN_APPLICATIONS/$applicationId/$SHIFT_HISTORY/$historyId"
    fun loanAccounts(hospitalId: String): String = "$HOSPITALS/$hospitalId/$LOAN_ACCOUNTS"
    fun loanAccountDoc(hospitalId: String, loanId: String): String = "$HOSPITALS/$hospitalId/$LOAN_ACCOUNTS/$loanId"
    fun loanInstallments(hospitalId: String, loanId: String): String =
        "$HOSPITALS/$hospitalId/$LOAN_ACCOUNTS/$loanId/$LOAN_INSTALLMENTS"
    fun loanInstallmentDoc(hospitalId: String, loanId: String, installmentId: String): String =
        "$HOSPITALS/$hospitalId/$LOAN_ACCOUNTS/$loanId/$LOAN_INSTALLMENTS/$installmentId"
    fun loanDisbursements(hospitalId: String, loanId: String): String =
        "$HOSPITALS/$hospitalId/$LOAN_ACCOUNTS/$loanId/$LOAN_DISBURSEMENTS"
    fun loanDisbursementDoc(hospitalId: String, loanId: String, disbursementId: String): String =
        "$HOSPITALS/$hospitalId/$LOAN_ACCOUNTS/$loanId/$LOAN_DISBURSEMENTS/$disbursementId"
    fun loanRepayments(hospitalId: String, loanId: String): String =
        "$HOSPITALS/$hospitalId/$LOAN_ACCOUNTS/$loanId/$LOAN_REPAYMENTS"
    fun loanRepaymentDoc(hospitalId: String, loanId: String, repaymentId: String): String =
        "$HOSPITALS/$hospitalId/$LOAN_ACCOUNTS/$loanId/$LOAN_REPAYMENTS/$repaymentId"
    fun loanLedger(hospitalId: String, loanId: String): String =
        "$HOSPITALS/$hospitalId/$LOAN_ACCOUNTS/$loanId/$LOAN_LEDGER"
    fun loanLedgerDoc(hospitalId: String, loanId: String, entryId: String): String =
        "$HOSPITALS/$hospitalId/$LOAN_ACCOUNTS/$loanId/$LOAN_LEDGER/$entryId"
    fun loanAccountHistory(hospitalId: String, loanId: String): String =
        "$HOSPITALS/$hospitalId/$LOAN_ACCOUNTS/$loanId/$SHIFT_HISTORY"
    fun loanAccountHistoryDoc(hospitalId: String, loanId: String, historyId: String): String =
        "$HOSPITALS/$hospitalId/$LOAN_ACCOUNTS/$loanId/$SHIFT_HISTORY/$historyId"
    fun loanRefLockDoc(hospitalId: String, lockKey: String): String =
        "$HOSPITALS/$hospitalId/$LOAN_REF_LOCKS/$lockKey"
    fun loanRecoveryLockDoc(hospitalId: String, lockKey: String): String =
        "$HOSPITALS/$hospitalId/$LOAN_RECOVERY_LOCKS/$lockKey"
    fun loanAudit(hospitalId: String): String = "$HOSPITALS/$hospitalId/$LOAN_AUDIT"
    fun loanAuditDoc(hospitalId: String, auditId: String): String = "$HOSPITALS/$hospitalId/$LOAN_AUDIT/$auditId"

    // Phase 24: Resignation & Exit Management
    const val RESIGNATION_POLICIES = "resignationPolicies"
    const val RESIGNATION_APPLICATIONS = "resignationApplications"
    const val EMPLOYEE_EXITS = "employeeExits"
    const val NOTICE_PERIODS = "noticePeriods"
    const val HANDOVER_TASKS = "handoverTasks"
    const val ASSET_RETURNS = "assetReturns"
    const val EXIT_INTERVIEWS = "exitInterviews"
    const val EXIT_INTERVIEW_CONFIG = "exitInterviewConfig"
    const val EXIT_CLEARANCES = "exitClearances"
    const val FINAL_SETTLEMENTS = "finalSettlements"
    const val EXIT_DOCUMENTS = "exitDocuments"
    const val EXIT_AUDIT = "exitAudit"

    fun resignationPolicies(hospitalId: String): String = "$HOSPITALS/$hospitalId/$RESIGNATION_POLICIES"
    fun resignationPolicyDoc(hospitalId: String, policyId: String): String =
        "$HOSPITALS/$hospitalId/$RESIGNATION_POLICIES/$policyId"
    fun resignationApplications(hospitalId: String): String = "$HOSPITALS/$hospitalId/$RESIGNATION_APPLICATIONS"
    fun resignationApplicationDoc(hospitalId: String, applicationId: String): String =
        "$HOSPITALS/$hospitalId/$RESIGNATION_APPLICATIONS/$applicationId"
    fun resignationApplicationHistory(hospitalId: String, applicationId: String): String =
        "$HOSPITALS/$hospitalId/$RESIGNATION_APPLICATIONS/$applicationId/$SHIFT_HISTORY"
    fun resignationApplicationHistoryDoc(hospitalId: String, applicationId: String, historyId: String): String =
        "$HOSPITALS/$hospitalId/$RESIGNATION_APPLICATIONS/$applicationId/$SHIFT_HISTORY/$historyId"
    fun employeeExits(hospitalId: String): String = "$HOSPITALS/$hospitalId/$EMPLOYEE_EXITS"
    fun employeeExitDoc(hospitalId: String, exitId: String): String =
        "$HOSPITALS/$hospitalId/$EMPLOYEE_EXITS/$exitId"
    fun noticePeriods(hospitalId: String): String = "$HOSPITALS/$hospitalId/$NOTICE_PERIODS"
    fun noticePeriodDoc(hospitalId: String, noticeId: String): String =
        "$HOSPITALS/$hospitalId/$NOTICE_PERIODS/$noticeId"
    fun handoverTasks(hospitalId: String): String = "$HOSPITALS/$hospitalId/$HANDOVER_TASKS"
    fun handoverTaskDoc(hospitalId: String, taskId: String): String =
        "$HOSPITALS/$hospitalId/$HANDOVER_TASKS/$taskId"
    fun assetReturns(hospitalId: String): String = "$HOSPITALS/$hospitalId/$ASSET_RETURNS"
    fun assetReturnDoc(hospitalId: String, assetId: String): String =
        "$HOSPITALS/$hospitalId/$ASSET_RETURNS/$assetId"
    fun exitInterviewConfigDoc(hospitalId: String): String =
        "$HOSPITALS/$hospitalId/$EXIT_INTERVIEW_CONFIG/default"
    fun exitInterviews(hospitalId: String): String = "$HOSPITALS/$hospitalId/$EXIT_INTERVIEWS"
    fun exitInterviewDoc(hospitalId: String, interviewId: String): String =
        "$HOSPITALS/$hospitalId/$EXIT_INTERVIEWS/$interviewId"
    fun exitClearances(hospitalId: String): String = "$HOSPITALS/$hospitalId/$EXIT_CLEARANCES"
    fun exitClearanceDoc(hospitalId: String, clearanceId: String): String =
        "$HOSPITALS/$hospitalId/$EXIT_CLEARANCES/$clearanceId"
    fun finalSettlements(hospitalId: String): String = "$HOSPITALS/$hospitalId/$FINAL_SETTLEMENTS"
    fun finalSettlementDoc(hospitalId: String, settlementId: String): String =
        "$HOSPITALS/$hospitalId/$FINAL_SETTLEMENTS/$settlementId"
    fun exitDocuments(hospitalId: String): String = "$HOSPITALS/$hospitalId/$EXIT_DOCUMENTS"
    fun exitDocumentDoc(hospitalId: String, docId: String): String =
        "$HOSPITALS/$hospitalId/$EXIT_DOCUMENTS/$docId"
    fun exitAudit(hospitalId: String): String = "$HOSPITALS/$hospitalId/$EXIT_AUDIT"
    fun exitAuditDoc(hospitalId: String, auditId: String): String =
        "$HOSPITALS/$hospitalId/$EXIT_AUDIT/$auditId"

    // Phase 25: Employee Self-Service Dashboard (ESS)
    const val ESS_CONFIG = "essConfig"
    const val PROFILE_UPDATE_REQUESTS = "profileUpdateRequests"
    const val SUPPORT_REQUESTS = "supportRequests"
    const val ANNOUNCEMENTS = "announcements"
    const val ESS_AUDIT = "essAudit"

    fun essConfigDoc(hospitalId: String): String = "$HOSPITALS/$hospitalId/$ESS_CONFIG/default"
    fun profileUpdateRequests(hospitalId: String): String = "$HOSPITALS/$hospitalId/$PROFILE_UPDATE_REQUESTS"
    fun profileUpdateRequestDoc(hospitalId: String, requestId: String): String =
        "$HOSPITALS/$hospitalId/$PROFILE_UPDATE_REQUESTS/$requestId"
    fun supportRequests(hospitalId: String): String = "$HOSPITALS/$hospitalId/$SUPPORT_REQUESTS"
    fun supportRequestDoc(hospitalId: String, requestId: String): String =
        "$HOSPITALS/$hospitalId/$SUPPORT_REQUESTS/$requestId"
    fun announcements(hospitalId: String): String = "$HOSPITALS/$hospitalId/$ANNOUNCEMENTS"
    fun announcementDoc(hospitalId: String, announcementId: String): String =
        "$HOSPITALS/$hospitalId/$ANNOUNCEMENTS/$announcementId"
    fun announcementReads(hospitalId: String, announcementId: String): String =
        "$HOSPITALS/$hospitalId/$ANNOUNCEMENTS/$announcementId/reads"
    fun announcementReadDoc(hospitalId: String, announcementId: String, userId: String): String =
        "$HOSPITALS/$hospitalId/$ANNOUNCEMENTS/$announcementId/reads/$userId"
    fun essAudit(hospitalId: String): String = "$HOSPITALS/$hospitalId/$ESS_AUDIT"
    fun essAuditDoc(hospitalId: String, auditId: String): String =
        "$HOSPITALS/$hospitalId/$ESS_AUDIT/$auditId"
}
