package com.example.domain.usecase

import com.example.models.ApprovedLeaveAttendanceMarker
import com.example.models.DutyRosterEntry
import com.example.models.Employee
import com.example.models.EmployeeLeaveBalance
import com.example.models.HolidayRecord
import com.example.models.HrPermissions
import com.example.models.LeaveAccrualFrequency
import com.example.models.LeaveAccrualRun
import com.example.models.LeaveApplicationFormInput
import com.example.models.LeaveApprovalMode
import com.example.models.LeaveBalanceTransaction
import com.example.models.LeaveCalculationResult
import com.example.models.LeaveDashboardMetrics
import com.example.models.LeaveDayBreakdownItem
import com.example.models.LeaveHalfDayType
import com.example.models.LeaveHospitalConfig
import com.example.models.LeavePolicyDefinition
import com.example.models.LeavePolicyFormInput
import com.example.models.LeaveReportRow
import com.example.models.LeaveReportType
import com.example.models.LeaveApplication
import com.example.models.LeaveRequestStatus
import com.example.models.LeaveRosterConflict
import com.example.models.LeaveTypeBalanceBucket
import com.example.models.LeaveTypeDefinition
import com.example.models.LeaveTypeFormInput
import com.example.models.LeaveYearType
import com.example.models.PayrollRecord
import com.example.models.RotationPattern
import com.example.models.ShiftAssignment
import com.example.models.StaffingRequirement
import com.example.models.UserRole
import com.example.models.WeeklyOffException
import com.example.models.WeeklyOffPolicy
import java.util.Calendar
import java.util.Locale

/**
 * Pure domain logic for Phase 18 Leave Management System.
 * Reuses Phase 12/13 calendar & shift resolution and Phase 17 payroll/CSV safety helpers.
 * Zero hardcoded leave types, entitlements, balances, or approval rules.
 */
object LeaveManagementPolicy {

    private val CODE_REGEX = Regex("^[A-Z0-9_-]{1,16}$")

    // -------------------------------------------------------------------------
    // RBAC / Granular HR Permissions
    // -------------------------------------------------------------------------

    fun canManagePolicies(
        role: UserRole,
        callerHospitalId: String?,
        targetHospitalId: String,
        permissions: HrPermissions = HrPermissions(),
        hrActive: Boolean = false,
    ): Boolean = checkPerm(role, callerHospitalId, targetHospitalId, hrActive, permissions.leavePolicyMgmt)

    fun canManageRequests(
        role: UserRole,
        callerHospitalId: String?,
        targetHospitalId: String,
        permissions: HrPermissions = HrPermissions(),
        hrActive: Boolean = false,
    ): Boolean = checkPerm(role, callerHospitalId, targetHospitalId, hrActive, permissions.leaveRequestMgmt)

    fun canManageBalances(
        role: UserRole,
        callerHospitalId: String?,
        targetHospitalId: String,
        permissions: HrPermissions = HrPermissions(),
        hrActive: Boolean = false,
    ): Boolean = checkPerm(role, callerHospitalId, targetHospitalId, hrActive, permissions.leaveBalanceMgmt)

    fun canProcessAccrual(
        role: UserRole,
        callerHospitalId: String?,
        targetHospitalId: String,
        permissions: HrPermissions = HrPermissions(),
        hrActive: Boolean = false,
    ): Boolean = checkPerm(role, callerHospitalId, targetHospitalId, hrActive, permissions.leaveAccrualMgmt)

    fun canViewReports(
        role: UserRole,
        callerHospitalId: String?,
        targetHospitalId: String,
        permissions: HrPermissions = HrPermissions(),
        hrActive: Boolean = false,
    ): Boolean = checkPerm(role, callerHospitalId, targetHospitalId, hrActive, permissions.leaveReportView)

    private fun checkPerm(
        role: UserRole,
        callerHospitalId: String?,
        targetHospitalId: String,
        hrActive: Boolean,
        flag: Boolean,
    ): Boolean {
        if (callerHospitalId.isNullOrBlank() || callerHospitalId != targetHospitalId) return false
        return when (role) {
            UserRole.HOSPITAL_ADMIN -> true
            UserRole.HR_MANAGER -> hrActive && flag
            else -> false
        }
    }

    // -------------------------------------------------------------------------
    // Leave Types & Policies Validation
    // -------------------------------------------------------------------------

    fun normalizeLeaveCode(raw: String): String =
        raw.trim().uppercase(Locale.ROOT).replace(Regex("\\s+"), "_")

    fun validateLeaveType(
        input: LeaveTypeFormInput,
        existingTypes: List<LeaveTypeDefinition>,
        excludeId: String? = null,
    ): String? {
        val name = input.name.trim()
        val code = normalizeLeaveCode(input.code)
        if (name.length < 2 || name.length > 80) return "Leave type name must be between 2 and 80 characters."
        if (!CODE_REGEX.matches(code)) return "Leave code must be 1–16 uppercase alphanumeric characters (A-Z, 0-9, _, -)."
        if (input.active) {
            val dup = existingTypes.firstOrNull {
                it.id != excludeId && it.isActive() && normalizeLeaveCode(it.code) == code
            }
            if (dup != null) return "Duplicate active leave code '$code' already exists in this hospital."
        }
        return null
    }

    fun validateLeavePolicy(
        input: LeavePolicyFormInput,
        leaveTypes: List<LeaveTypeDefinition>,
        existingPolicies: List<LeavePolicyDefinition>,
        excludeId: String? = null,
    ): String? {
        if (input.leaveTypeId.isBlank()) return "Select a leave type."
        if (leaveTypes.none { it.id == input.leaveTypeId }) return "Selected leave type does not exist."
        val annual = input.annualEntitlementDays.toDoubleOrNull()
            ?: return "Enter a valid Annual Entitlement number."
        if (annual < 0.0 || annual > 366.0) return "Annual Entitlement must be between 0 and 366 days."
        val maxAccum = input.maxAccumulationDays.toDoubleOrNull()
            ?: return "Enter a valid Maximum Accumulation value."
        if (maxAccum < 0.0) return "Maximum Accumulation cannot be negative."
        val cfLimit = input.carryForwardLimitDays.toDoubleOrNull() ?: 0.0
        if (input.carryForwardAllowed && cfLimit < 0.0) return "Carry forward limit cannot be negative."
        val minDays = input.minApplicationDays.toDoubleOrNull()
            ?: return "Enter a valid Minimum Application Days value."
        if (minDays <= 0.0) return "Minimum Application Days must be greater than 0."
        val maxConsec = input.maxConsecutiveLeaveDays.toDoubleOrNull() ?: 0.0
        if (maxConsec < 0.0 || (maxConsec > 0.0 && maxConsec < minDays)) {
            return "Maximum Consecutive Days must be 0 (unlimited) or >= Minimum Application Days."
        }
        val notice = input.advanceApplicationNoticeDays.toIntOrNull() ?: -1
        if (notice < 0) return "Advance application notice days cannot be negative."
        val postFacto = input.postFactoWindowDays.toIntOrNull() ?: -1
        if (postFacto < 0) return "Post-facto window days cannot be negative."
        val maxPending = input.maxPendingRequests.toIntOrNull() ?: 0
        if (maxPending < 1) return "Maximum pending requests must be at least 1."
        if (!ShiftAssignmentPolicy.isValidIsoDate(input.effectiveFromIso)) {
            return "Enter a valid Effective From date (YYYY-MM-DD)."
        }
        val toIso = input.effectiveToIso.trim()
        if (toIso.isNotEmpty()) {
            if (!ShiftAssignmentPolicy.isValidIsoDate(toIso)) {
                return "Enter a valid Effective To date (YYYY-MM-DD)."
            }
            if (toIso < input.effectiveFromIso.trim()) {
                return "Effective To date cannot be earlier than Effective From date."
            }
        }
        // Prevent overlapping active policies for the same leaveTypeId
        if (input.active) {
            val start = input.effectiveFromIso.trim()
            val end = toIso.ifBlank { "9999-12-31" }
            val overlap = existingPolicies.firstOrNull { p ->
                p.id != excludeId && p.isActive() && p.leaveTypeId == input.leaveTypeId &&
                    datesOverlap(start, end, p.effectiveFromIso, p.effectiveToIso.ifBlank { "9999-12-31" })
            }
            if (overlap != null) {
                return "Overlapping active policy exists for this leave type (${overlap.effectiveFromIso} to ${overlap.effectiveToIso.ifBlank { "open" }})."
            }
        }
        return null
    }

    fun datesOverlap(startA: String, endA: String, startB: String, endB: String): Boolean =
        startA <= endB && startB <= endA

    // -------------------------------------------------------------------------
    // Leave Year, Leap Year & Accrual Engine
    // -------------------------------------------------------------------------

    fun isLeapYear(year: Int): Boolean =
        (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

    fun daysInMonth(year: Int, month1Based: Int): Int {
        val cal = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, (month1Based - 1).coerceIn(0, 11))
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    /**
     * Resolves leave year label & start/end bounds for [dateIso] according to hospital config.
     */
    fun resolveLeaveYearBounds(dateIso: String, config: LeaveHospitalConfig): Triple<String, String, String> {
        val cal = ShiftAssignmentPolicy.parseIsoDateToCalendar(dateIso)
            ?: return Triple(dateIso.take(4), "${dateIso.take(4)}-01-01", "${dateIso.take(4)}-12-31")
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val startMonth = when (config.parsedLeaveYearType()) {
            LeaveYearType.CALENDAR_YEAR -> 1
            LeaveYearType.FINANCIAL_YEAR -> 4
            LeaveYearType.CUSTOM -> config.leaveYearStartMonth.coerceIn(1, 12)
        }
        val startYear = if (month >= startMonth) year else year - 1
        val endMonth = if (startMonth == 1) 12 else startMonth - 1
        val endYear = if (startMonth == 1) startYear else startYear + 1
        val endDay = daysInMonth(endYear, endMonth)
        val startIso = String.format(Locale.US, "%04d-%02d-01", startYear, startMonth)
        val endIso = String.format(Locale.US, "%04d-%02d-%02d", endYear, endMonth, endDay)
        val label = if (startMonth == 1) "$startYear" else "$startYear-${(endYear % 100).toString().padStart(2, '0')}"
        return Triple(label, startIso, endIso)
    }

    fun accrualIdempotencyKey(policyId: String, periodKey: String, employeeId: String): String =
        "accr_${policyId}_${periodKey}_$employeeId"

    /**
     * Calculates accrual days for an employee and period with pro-rata joining date,
     * probation eligibility, leap-year safety, and maximum accumulation cap.
     */
    fun calculateAccrualDays(
        policy: LeavePolicyDefinition,
        employee: Employee,
        periodStartIso: String,
        periodEndIso: String,
        currentBucket: LeaveTypeBalanceBucket?,
        isOnProbation: Boolean,
        existingTxKeys: Set<String>,
        periodKey: String,
    ): Double {
        if (!policy.isActive()) return 0.0
        if (!employee.isRecordActive()) return 0.0
        if (isOnProbation && !policy.probationEligible) return 0.0
        if (!isEmployeeEligibleForPolicy(employee, policy)) return 0.0

        val idempKey = accrualIdempotencyKey(policy.id, periodKey, employee.id)
        if (idempKey in existingTxKeys || currentBucket?.lastAccrualKey == idempKey) return 0.0

        val totalPeriodDays = ((CalendarOffPolicy.daysBetween(periodStartIso, periodEndIso) ?: -1L) + 1L)
        if (totalPeriodDays <= 0L) return 0.0

        val rawBase = when (policy.parsedAccrualFrequency()) {
            LeaveAccrualFrequency.MONTHLY -> policy.annualEntitlementDays / 12.0
            LeaveAccrualFrequency.YEARLY -> policy.annualEntitlementDays
            LeaveAccrualFrequency.NONE -> return 0.0
        }

        // Pro-rata for employees joining inside this period
        val effectiveStart = if (employee.joiningDateIso.isNotBlank() && employee.joiningDateIso > periodStartIso) {
            employee.joiningDateIso
        } else periodStartIso
        if (effectiveStart > periodEndIso) return 0.0

        val eligibleDays = (CalendarOffPolicy.daysBetween(effectiveStart, periodEndIso) ?: -1L) + 1L
        val proRata = if (eligibleDays < totalPeriodDays) {
            rawBase * (eligibleDays.toDouble() / totalPeriodDays.toDouble())
        } else rawBase

        val rounded = LeaveTypeBalanceBucket.roundHalf(proRata.coerceAtLeast(0.0))
        if (policy.maxAccumulationDays > 0.0) {
            val existingAvailable = currentBucket?.computeAvailable() ?: 0.0
            val headroom = (policy.maxAccumulationDays - existingAvailable).coerceAtLeast(0.0)
            return LeaveTypeBalanceBucket.roundHalf(minOf(rounded, headroom))
        }
        return rounded
    }

    /**
     * Computes carry-forward and expiry at leave-year rollover without mutating existing records.
     */
    fun calculateCarryForwardAndExpiry(
        policy: LeavePolicyDefinition,
        closingAvailable: Double,
    ): Pair<Double, Double> {
        val positive = closingAvailable.coerceAtLeast(0.0)
        if (!policy.carryForwardAllowed) {
            val expired = if (policy.expiryEnabled) positive else 0.0
            return 0.0 to LeaveTypeBalanceBucket.roundHalf(expired)
        }
        val limit = if (policy.carryForwardLimitDays > 0.0) policy.carryForwardLimitDays else positive
        val carried = LeaveTypeBalanceBucket.roundHalf(minOf(positive, limit))
        val expired = if (policy.expiryEnabled) LeaveTypeBalanceBucket.roundHalf((positive - carried).coerceAtLeast(0.0)) else 0.0
        return carried to expired
    }

    // -------------------------------------------------------------------------
    // Phase 13 Calendar-Integrated Leave Day Calculation
    // -------------------------------------------------------------------------

    fun calculateLeaveDays(
        fromDateIso: String,
        toDateIso: String,
        halfDayType: LeaveHalfDayType,
        policy: LeavePolicyDefinition,
        employeeId: String,
        departmentId: String?,
        holidays: List<HolidayRecord>,
        weeklyOffPolicies: List<WeeklyOffPolicy>,
        rotations: List<RotationPattern>,
        weeklyOffExceptions: List<WeeklyOffException>,
    ): LeaveCalculationResult {
        if (!ShiftAssignmentPolicy.isValidIsoDate(fromDateIso) || !ShiftAssignmentPolicy.isValidIsoDate(toDateIso)) {
            return LeaveCalculationResult(0, 0.0, emptyList(), "Enter valid From and To dates (YYYY-MM-DD).")
        }
        if (fromDateIso > toDateIso) {
            return LeaveCalculationResult(0, 0.0, emptyList(), "Start date cannot be after end date.")
        }
        if (halfDayType != LeaveHalfDayType.FULL_DAY) {
            if (!policy.halfDayAllowed) {
                return LeaveCalculationResult(0, 0.0, emptyList(), "Half-day leave is not allowed under this policy.")
            }
            if (fromDateIso != toDateIso) {
                return LeaveCalculationResult(0, 0.0, emptyList(), "Half-day leave must be for a single date (From = To).")
            }
        }
        val span = (CalendarOffPolicy.daysBetween(fromDateIso, toDateIso) ?: 0L) + 1L
        if (span > 366L) {
            return LeaveCalculationResult(0, 0.0, emptyList(), "Leave duration cannot exceed 366 calendar days.")
        }

        val resolvedByYear = mutableMapOf<Int, List<com.example.models.ResolvedHoliday>>()
        val breakdown = mutableListOf<LeaveDayBreakdownItem>()
        val seenDates = mutableSetOf<String>()
        var totalApplicable = 0.0

        val cur = ShiftAssignmentPolicy.parseIsoDateToCalendar(fromDateIso)!!
        for (i in 0 until span.toInt()) {
            val dateIso = String.format(
                Locale.US,
                "%04d-%02d-%02d",
                cur.get(Calendar.YEAR),
                cur.get(Calendar.MONTH) + 1,
                cur.get(Calendar.DAY_OF_MONTH),
            )
            if (seenDates.add(dateIso)) {
                val year = cur.get(Calendar.YEAR)
                val yearHolidays = resolvedByYear.getOrPut(year) {
                    CalendarOffPolicy.resolveHolidaysForYear(holidays, year, includeInactive = false)
                }
                val matchingHoliday = yearHolidays.firstOrNull {
                    it.effectiveDateIso == dateIso &&
                        CalendarOffPolicy.doesHolidayApplyToEmployee(it.sourceHoliday, employeeId, departmentId)
                }
                val (isOff, offSource) = CalendarOffPolicy.isWeeklyOffOnDate(
                    employeeId = employeeId,
                    departmentId = departmentId,
                    dateIso = dateIso,
                    policies = weeklyOffPolicies,
                    rotations = rotations,
                    exceptions = weeklyOffExceptions,
                )
                val weekday = CalendarOffPolicy.weekdayOfDate(dateIso)?.label.orEmpty()
                val excludedHoliday = matchingHoliday != null && !policy.includeHolidaysInLeaveDays
                val excludedOff = isOff && !policy.includeWeeklyOffsInLeaveDays
                val counted = !(excludedHoliday || excludedOff)
                val value = when {
                    !counted -> 0.0
                    halfDayType != LeaveHalfDayType.FULL_DAY -> 0.5
                    else -> 1.0
                }
                val note = when {
                    excludedHoliday -> "Excluded holiday: ${matchingHoliday!!.sourceHoliday.name}"
                    excludedOff -> "Excluded weekly off ($offSource)"
                    matchingHoliday != null -> "Counted holiday (policy rule): ${matchingHoliday.sourceHoliday.name}"
                    isOff -> "Counted weekly off (policy rule)"
                    halfDayType != LeaveHalfDayType.FULL_DAY -> halfDayType.label
                    else -> "Working day"
                }
                totalApplicable += value
                breakdown += LeaveDayBreakdownItem(
                    dateIso = dateIso,
                    weekday = weekday,
                    isHoliday = matchingHoliday != null,
                    holidayName = matchingHoliday?.sourceHoliday?.name,
                    isWeeklyOff = isOff,
                    weeklyOffSource = offSource,
                    counted = counted,
                    dayValue = value,
                    note = note,
                )
            }
            cur.add(Calendar.DAY_OF_MONTH, 1)
        }

        return LeaveCalculationResult(
            totalCalendarDays = breakdown.size,
            applicableLeaveDays = LeaveTypeBalanceBucket.roundHalf(totalApplicable),
            breakdown = breakdown,
            error = null,
        )
    }

    // -------------------------------------------------------------------------
    // Eligibility & Application Validation
    // -------------------------------------------------------------------------

    fun isEmployeeEligibleForPolicy(employee: Employee, policy: LeavePolicyDefinition): Boolean {
        if (policy.eligibleDepartmentIds.isNotEmpty() && !policy.eligibleDepartmentIds.contains(employee.departmentId)) {
            return false
        }
        if (policy.eligibleEmploymentTypes.isNotEmpty() &&
            !policy.eligibleEmploymentTypes.any { it.equals(employee.employmentType, ignoreCase = true) }
        ) {
            return false
        }
        val reqGender = policy.genderEligibility?.trim().orEmpty()
        if (reqGender.isNotEmpty() && !reqGender.equals("ALL", ignoreCase = true)) {
            if (!reqGender.equals(employee.gender.orEmpty(), ignoreCase = true)) {
                return false
            }
        }
        return true
    }

    fun validateLeaveApplication(
        employee: Employee?,
        callerUid: String,
        hospitalId: String,
        leaveType: LeaveTypeDefinition?,
        policy: LeavePolicyDefinition?,
        input: LeaveApplicationFormInput,
        calculation: LeaveCalculationResult,
        balance: EmployeeLeaveBalance?,
        existingRequests: List<LeaveApplication>,
        todayIso: String,
        isOnProbation: Boolean = false,
    ): String? {
        if (callerUid.isBlank()) return "Authenticated employee session required."
        if (employee == null) return "Employee profile not found."
        if (employee.hospitalId != hospitalId) return "Cross-hospital leave application is blocked."
        if (employee.userId.isNotBlank() && employee.userId != callerUid) {
            return "Employees cannot apply leave for another employee."
        }
        if (!employee.isRecordActive()) return "Only active employees can apply for leave."
        if (leaveType == null || !leaveType.isActive()) return "Select an active leave type."
        if (policy == null || !policy.isActive()) return "No active leave policy configured for ${leaveType.name}."
        if (isOnProbation && !policy.probationEligible) {
            return "Employees on probation are not eligible for ${leaveType.name}."
        }
        if (!isEmployeeEligibleForPolicy(employee, policy)) {
            return "You are not eligible for ${leaveType.name} under current hospital policy."
        }
        if (calculation.error != null) return calculation.error
        if (calculation.applicableLeaveDays <= 0.0) {
            return "Selected dates contain 0 applicable leave days after holiday/weekly-off rules."
        }
        if (calculation.applicableLeaveDays < policy.minApplicationDays) {
            return "Minimum application for ${leaveType.name} is ${policy.minApplicationDays} day(s)."
        }
        if (policy.maxConsecutiveLeaveDays > 0.0 && calculation.applicableLeaveDays > policy.maxConsecutiveLeaveDays) {
            return "Maximum consecutive leave for ${leaveType.name} is ${policy.maxConsecutiveLeaveDays} day(s)."
        }

        val isBackdated = input.fromDate < todayIso
        if (input.emergency && !policy.emergencyLeaveAllowed) {
            return "Emergency leave is not permitted under the ${leaveType.name} policy."
        }
        if (isBackdated) {
            if (input.emergency) {
                val daysAgo = CalendarOffPolicy.daysBetween(input.fromDate, todayIso) ?: 0L
                if (policy.postFactoWindowDays > 0 && daysAgo > policy.postFactoWindowDays.toLong()) {
                    return "Post-facto emergency leave window (${policy.postFactoWindowDays} days) has expired."
                }
                if (policy.postFactoWindowDays == 0 && !policy.backdatedLeaveAllowed) {
                    return "Backdated/post-facto emergency leave is disabled under this policy."
                }
            } else if (!policy.backdatedLeaveAllowed) {
                return "Backdated leave is not allowed under the ${leaveType.name} policy."
            }
        } else if (!input.emergency && policy.advanceApplicationNoticeDays > 0) {
            val leadDays = CalendarOffPolicy.daysBetween(todayIso, input.fromDate) ?: 0L
            if (leadDays < policy.advanceApplicationNoticeDays.toLong()) {
                return "${leaveType.name} requires at least ${policy.advanceApplicationNoticeDays} day(s) advance notice."
            }
        }

        if (input.reason.trim().length < 5) {
            return if (input.emergency) "Emergency reason is mandatory (at least 5 characters)."
            else "Please provide a clear reason (at least 5 characters)."
        }
        if ((policy.supportingDocumentRequired || leaveType.supportingDocumentRequired) && input.supportingDocument == null) {
            return "Supporting document metadata is required for ${leaveType.name}."
        }

        // Duplicate / overlapping pending or approved leave check
        val overlap = existingRequests.firstOrNull { r ->
            r.employeeId == employee.id &&
                r.parsedStatus().isActiveOverlap() &&
                datesOverlap(input.fromDate, input.toDate, r.fromDate, r.toDate)
        }
        if (overlap != null) {
            return "Overlapping ${overlap.parsedStatus().label} leave already exists (${overlap.fromDate} to ${overlap.toDate})."
        }

        val pendingCount = existingRequests.count {
            it.employeeId == employee.id && it.parsedStatus().isPendingReview()
        }
        if (pendingCount >= policy.maxPendingRequests) {
            return "Maximum pending leave requests (${policy.maxPendingRequests}) reached."
        }

        // Paid balance check (pending leave is NOT deducted as approved leave)
        if (policy.paid && !policy.allowNegativeBalance) {
            val available = balance?.bucketFor(leaveType.id)?.computeAvailable() ?: 0.0
            if (calculation.applicableLeaveDays > available) {
                return "Insufficient ${leaveType.code} balance (available: $available, requested: ${calculation.applicableLeaveDays})."
            }
        }
        return null
    }

    // -------------------------------------------------------------------------
    // Approval Workflow & State Transitions
    // -------------------------------------------------------------------------

    fun initialSubmittedStatus(mode: LeaveApprovalMode): LeaveRequestStatus = when (mode) {
        LeaveApprovalMode.ADMIN_ONLY -> LeaveRequestStatus.PENDING_ADMIN_APPROVAL
        LeaveApprovalMode.HR_THEN_ADMIN -> LeaveRequestStatus.PENDING_HR_VERIFICATION
        LeaveApprovalMode.HR_ONLY -> LeaveRequestStatus.PENDING_HR_VERIFICATION
    }

    fun nextStatusOnHrAction(mode: LeaveApprovalMode): LeaveRequestStatus = when (mode) {
        LeaveApprovalMode.HR_ONLY -> LeaveRequestStatus.APPROVED
        LeaveApprovalMode.HR_THEN_ADMIN,
        LeaveApprovalMode.ADMIN_ONLY,
        -> LeaveRequestStatus.PENDING_ADMIN_APPROVAL
    }

    fun isValidTransition(from: LeaveRequestStatus, to: LeaveRequestStatus): Boolean = when (from) {
        LeaveRequestStatus.DRAFT -> to in setOf(
            LeaveRequestStatus.PENDING_HR_VERIFICATION,
            LeaveRequestStatus.PENDING_ADMIN_APPROVAL,
            LeaveRequestStatus.CANCELLED,
        )
        LeaveRequestStatus.PENDING_HR_VERIFICATION -> to in setOf(
            LeaveRequestStatus.PENDING_ADMIN_APPROVAL,
            LeaveRequestStatus.APPROVED,
            LeaveRequestStatus.REJECTED,
            LeaveRequestStatus.CANCELLED,
        )
        LeaveRequestStatus.PENDING_ADMIN_APPROVAL -> to in setOf(
            LeaveRequestStatus.APPROVED,
            LeaveRequestStatus.REJECTED,
            LeaveRequestStatus.CANCELLED,
        )
        LeaveRequestStatus.APPROVED -> to in setOf(
            LeaveRequestStatus.WITHDRAWAL_REQUESTED,
            LeaveRequestStatus.CANCELLED,
            LeaveRequestStatus.COMPLETED,
        )
        LeaveRequestStatus.WITHDRAWAL_REQUESTED -> to in setOf(
            LeaveRequestStatus.CANCELLED,
            LeaveRequestStatus.APPROVED,
        )
        LeaveRequestStatus.REJECTED,
        LeaveRequestStatus.CANCELLED,
        LeaveRequestStatus.COMPLETED,
        -> false
    }

    fun canHrVerifyOrApprove(
        request: LeaveApplication,
        actorUid: String,
        role: UserRole,
        canManageRequests: Boolean,
        requireSeparationOfDuties: Boolean,
    ): String? {
        if (role != UserRole.HR_MANAGER || !canManageRequests) {
            return "HR leave request management permission (leaveRequestMgmt) is required."
        }
        if (request.employeeUserId == actorUid) return "Self-approval is strictly blocked."
        if (requireSeparationOfDuties && request.submittedByUid == actorUid) {
            return "Separation of duties blocks approving a request you submitted."
        }
        if (request.parsedStatus() != LeaveRequestStatus.PENDING_HR_VERIFICATION) {
            return "Request is not awaiting HR verification."
        }
        return null
    }

    fun canAdminApprove(
        request: LeaveApplication,
        actorUid: String,
        role: UserRole,
        requireSeparationOfDuties: Boolean,
    ): String? {
        if (role != UserRole.HOSPITAL_ADMIN) return "Hospital Admin role is required for final approval."
        if (request.employeeUserId == actorUid) return "Self-approval is strictly blocked."
        if (requireSeparationOfDuties && request.submittedByUid == actorUid) {
            return "Separation of duties blocks approving a request you submitted."
        }
        if (request.parsedStatus() !in setOf(LeaveRequestStatus.PENDING_ADMIN_APPROVAL, LeaveRequestStatus.PENDING_HR_VERIFICATION)) {
            return "Request is not awaiting approval."
        }
        if (request.parsedApprovalMode() == LeaveApprovalMode.HR_THEN_ADMIN &&
            request.parsedStatus() == LeaveRequestStatus.PENDING_HR_VERIFICATION
        ) {
            return "HR verification must be completed before Admin approval."
        }
        return null
    }

    fun canReject(
        request: LeaveApplication,
        actorUid: String,
        role: UserRole,
        canManageRequests: Boolean,
        remarks: String,
    ): String? {
        if (request.parsedStatus().isTerminal()) return "This request can no longer be rejected."
        if (request.employeeUserId == actorUid) return "Employees cannot reject their own request."
        val ok = role == UserRole.HOSPITAL_ADMIN || (role == UserRole.HR_MANAGER && canManageRequests)
        if (!ok) return "Not authorized to reject leave requests."
        if (remarks.trim().length < 3) return "Rejection remarks are mandatory (at least 3 characters)."
        return null
    }

    fun canEmployeeCancel(
        request: LeaveApplication,
        actorUid: String,
        allowEmployeeCancelPending: Boolean,
    ): String? {
        if (!allowEmployeeCancelPending) return "Hospital policy disables cancelling pending requests."
        if (request.employeeUserId != actorUid && request.submittedByUid != actorUid) {
            return "You can only cancel your own leave requests."
        }
        if (!request.parsedStatus().isPendingReview() && request.parsedStatus() != LeaveRequestStatus.DRAFT) {
            return "Only pending requests can be cancelled directly. Use withdrawal request for approved future leave."
        }
        return null
    }

    fun canRequestWithdrawal(
        request: LeaveApplication,
        actorUid: String,
        todayIso: String,
    ): String? {
        if (request.employeeUserId != actorUid && request.submittedByUid != actorUid) {
            return "You can only withdraw your own leave requests."
        }
        if (request.parsedStatus() != LeaveRequestStatus.APPROVED) {
            return "Only approved future leave can request withdrawal."
        }
        if (request.fromDate <= todayIso) {
            return "Leave that has already started or completed cannot be withdrawn by employee."
        }
        return null
    }

    // -------------------------------------------------------------------------
    // Phase 14 Duty Roster & Phase 15 Staff Shortage Conflict Detection
    // -------------------------------------------------------------------------

    fun detectRosterAndShortageConflicts(
        employeeId: String,
        departmentId: String?,
        fromDateIso: String,
        toDateIso: String,
        shiftAssignments: List<ShiftAssignment>,
        rosterEntries: List<DutyRosterEntry>,
        staffingRequirements: List<StaffingRequirement>,
    ): List<LeaveRosterConflict> {
        val conflicts = mutableListOf<LeaveRosterConflict>()
        val seenKeys = mutableSetOf<String>()

        // Check Phase 14 Duty Roster entries
        rosterEntries.filter {
            it.employeeId == employeeId &&
                it.dutyDateIso >= fromDateIso &&
                it.dutyDateIso <= toDateIso &&
                it.dutyStatus != "CANCELLED"
        }.forEach { entry ->
            val key = "${entry.dutyDateIso}_${entry.shiftId}"
            if (seenKeys.add(key)) {
                val scheduled = rosterEntries.count {
                    it.dutyDateIso == entry.dutyDateIso &&
                        it.shiftId == entry.shiftId &&
                        it.departmentId == entry.departmentId &&
                        it.dutyStatus != "CANCELLED"
                }
                val minReq = staffingRequirements.firstOrNull { req ->
                    req.isActive() &&
                        req.shiftId == entry.shiftId &&
                        req.departmentId == (entry.departmentId ?: departmentId) &&
                        CalendarOffPolicy.isDateInEffectiveRange(entry.dutyDateIso, req.effectiveFromIso, req.effectiveToIso)
                }?.minimumRequiredStaff ?: 0
                conflicts += LeaveRosterConflict(
                    dateIso = entry.dutyDateIso,
                    shiftId = entry.shiftId,
                    shiftName = entry.shiftName,
                    departmentId = entry.departmentId.orEmpty(),
                    departmentName = entry.departmentName.orEmpty(),
                    source = "DUTY_ROSTER",
                    scheduledCount = scheduled,
                    minimumRequired = minReq,
                    causesShortage = minReq > 0 && (scheduled - 1) < minReq,
                )
            }
        }

        // Check Phase 12 Shift Assignments not already covered by roster
        shiftAssignments.filter {
            it.employeeId == employeeId &&
                it.isActive() &&
                datesOverlap(fromDateIso, toDateIso, it.startDateIso, it.endDateIso)
        }.forEach { a ->
            val overlapStart = maxOf(fromDateIso, a.startDateIso)
            val overlapEnd = minOf(toDateIso, a.endDateIso)
            val span = ((CalendarOffPolicy.daysBetween(overlapStart, overlapEnd) ?: -1L) + 1L).coerceAtMost(31L)
            val cur = ShiftAssignmentPolicy.parseIsoDateToCalendar(overlapStart) ?: return@forEach
            for (i in 0 until span.toInt()) {
                val d = String.format(
                    Locale.US,
                    "%04d-%02d-%02d",
                    cur.get(Calendar.YEAR),
                    cur.get(Calendar.MONTH) + 1,
                    cur.get(Calendar.DAY_OF_MONTH),
                )
                val key = "${d}_${a.shiftId}"
                if (seenKeys.add(key)) {
                    val scheduled = shiftAssignments.count {
                        it.isActive() && it.shiftId == a.shiftId &&
                            it.departmentId == a.departmentId &&
                            d >= it.startDateIso && d <= it.endDateIso
                    }
                    val minReq = staffingRequirements.firstOrNull { req ->
                        req.isActive() &&
                            req.shiftId == a.shiftId &&
                            req.departmentId == (a.departmentId ?: departmentId) &&
                            CalendarOffPolicy.isDateInEffectiveRange(d, req.effectiveFromIso, req.effectiveToIso)
                    }?.minimumRequiredStaff ?: 0
                    conflicts += LeaveRosterConflict(
                        dateIso = d,
                        shiftId = a.shiftId,
                        shiftName = a.shiftName,
                        departmentId = a.departmentId.orEmpty(),
                        departmentName = a.departmentName.orEmpty(),
                        source = "SHIFT_ASSIGNMENT",
                        scheduledCount = scheduled,
                        minimumRequired = minReq,
                        causesShortage = minReq > 0 && (scheduled - 1) < minReq,
                    )
                }
                cur.add(Calendar.DAY_OF_MONTH, 1)
            }
        }

        return conflicts.sortedBy { it.dateIso }
    }

    // -------------------------------------------------------------------------
    // Phase 16/17 Attendance Markers & Payroll Safety Hook
    // -------------------------------------------------------------------------

    /**
     * Generates read-only attendance markers for APPROVED/COMPLETED leave requests only.
     * Pending leave is strictly excluded. Never mutates attendance or GPS/selfie records.
     */
    fun buildAttendanceMarkers(requests: List<LeaveApplication>): List<ApprovedLeaveAttendanceMarker> {
        val out = mutableListOf<ApprovedLeaveAttendanceMarker>()
        requests.filter {
            it.parsedStatus() in setOf(LeaveRequestStatus.APPROVED, LeaveRequestStatus.COMPLETED)
        }.forEach { req ->
            val span = ((CalendarOffPolicy.daysBetween(req.fromDate, req.toDate) ?: -1L) + 1L).coerceAtMost(366L)
            val cur = ShiftAssignmentPolicy.parseIsoDateToCalendar(req.fromDate) ?: return@forEach
            for (i in 0 until span.toInt()) {
                val d = String.format(
                    Locale.US,
                    "%04d-%02d-%02d",
                    cur.get(Calendar.YEAR),
                    cur.get(Calendar.MONTH) + 1,
                    cur.get(Calendar.DAY_OF_MONTH),
                )
                out += ApprovedLeaveAttendanceMarker(
                    employeeId = req.employeeId,
                    dateIso = d,
                    leaveRequestId = req.id,
                    leaveCode = req.leaveCode,
                    paid = req.paid,
                    halfDayType = req.parsedHalfDay(),
                )
                cur.add(Calendar.DAY_OF_MONTH, 1)
            }
        }
        return out
    }

    fun findFinalizedPayrollForLeave(
        payrolls: List<PayrollRecord>,
        employeeId: String,
        fromDateIso: String,
    ): PayrollRecord? = AttendanceCorrectionPolicy.findFinalizedPayroll(payrolls, employeeId, fromDateIso)

    // -------------------------------------------------------------------------
    // KPI Metrics, 9 Reports & CSV-Injection-Safe Export
    // -------------------------------------------------------------------------

    fun buildMetrics(requests: List<LeaveApplication>, todayIso: String): LeaveDashboardMetrics {
        val monthPrefix = todayIso.take(7)
        return LeaveDashboardMetrics(
            onLeaveToday = requests.count {
                it.parsedStatus() in setOf(LeaveRequestStatus.APPROVED, LeaveRequestStatus.COMPLETED) &&
                    todayIso >= it.fromDate && todayIso <= it.toDate
            },
            pendingHrVerification = requests.count { it.parsedStatus() == LeaveRequestStatus.PENDING_HR_VERIFICATION },
            pendingAdminApproval = requests.count { it.parsedStatus() == LeaveRequestStatus.PENDING_ADMIN_APPROVAL },
            approvedThisMonth = requests.count {
                it.parsedStatus() in setOf(LeaveRequestStatus.APPROVED, LeaveRequestStatus.COMPLETED) &&
                    it.fromDate.startsWith(monthPrefix)
            },
            rejectedRequests = requests.count { it.parsedStatus() == LeaveRequestStatus.REJECTED },
            emergencyRequests = requests.count { it.emergency },
            unpaidRequests = requests.count { !it.paid },
        )
    }

    fun buildReport(
        type: LeaveReportType,
        requests: List<LeaveApplication>,
        balances: List<EmployeeLeaveBalance> = emptyList(),
        accrualRuns: List<LeaveAccrualRun> = emptyList(),
    ): List<LeaveReportRow> = when (type) {
        LeaveReportType.LEAVE_BALANCE -> balances.map { bal ->
            LeaveReportRow(
                groupLabel = "${bal.employeeName} (${bal.employeeCode})",
                count = bal.buckets.size,
                totalDays = bal.totalAvailablePaid(),
                pendingCount = bal.buckets.values.count { it.pendingLeave > 0.0 },
                approvedCount = bal.buckets.values.count { it.approvedLeaveUsed > 0.0 },
                rejectedCount = 0,
            )
        }.sortedBy { it.groupLabel }

        LeaveReportType.ACCRUAL -> accrualRuns.map { run ->
            LeaveReportRow(
                groupLabel = "${run.periodKey} (${run.frequency})",
                count = run.employeesProcessed,
                totalDays = LeaveTypeBalanceBucket.roundHalf(run.totalDaysAccrued),
                pendingCount = 0,
                approvedCount = run.employeesProcessed,
                rejectedCount = run.skippedDuplicates,
            )
        }.sortedByDescending { it.groupLabel }

        else -> {
            val filtered = when (type) {
                LeaveReportType.PENDING_APPROVAL -> requests.filter { it.parsedStatus().isPendingReview() }
                LeaveReportType.EMERGENCY -> requests.filter { it.emergency }
                else -> requests
            }
            val grouped = when (type) {
                LeaveReportType.EMPLOYEE_WISE -> filtered.groupBy { "${it.employeeName} (${it.employeeCode})" }
                LeaveReportType.DEPARTMENT_WISE -> filtered.groupBy { it.departmentName.ifBlank { "Unassigned" } }
                LeaveReportType.MONTHLY -> filtered.groupBy { it.fromDate.take(7).ifBlank { "Unknown" } }
                LeaveReportType.ANNUAL -> filtered.groupBy { it.fromDate.take(4).ifBlank { "Unknown" } }
                LeaveReportType.PAID_VS_UNPAID -> filtered.groupBy { if (it.paid) "Paid Leave" else "Unpaid Leave (LWP)" }
                LeaveReportType.PENDING_APPROVAL,
                LeaveReportType.EMERGENCY,
                -> filtered.groupBy { it.leaveCode.ifBlank { it.leaveTypeName } }
                else -> emptyMap()
            }
            grouped.entries.map { (label, list) ->
                LeaveReportRow(
                    groupLabel = label,
                    count = list.size,
                    totalDays = LeaveTypeBalanceBucket.roundHalf(list.sumOf { it.applicableLeaveDays }),
                    pendingCount = list.count { it.parsedStatus().isPendingReview() },
                    approvedCount = list.count { it.parsedStatus() in setOf(LeaveRequestStatus.APPROVED, LeaveRequestStatus.COMPLETED) },
                    rejectedCount = list.count { it.parsedStatus() == LeaveRequestStatus.REJECTED },
                )
            }.sortedByDescending { it.totalDays }
        }
    }

    fun buildRequestsCsv(requests: List<LeaveApplication>): String {
        val sb = StringBuilder()
        sb.appendLine("requestId,employeeCode,employeeName,department,leaveCode,paid,fromDate,toDate,halfDay,applicableDays,emergency,postFacto,documentStatus,requestStatus,payrollImpact,validationStatus,reason")
        for (r in requests) {
            sb.appendLine(
                listOf(
                    r.id,
                    r.employeeCode,
                    r.employeeName,
                    r.departmentName,
                    r.leaveCode,
                    r.paid.toString(),
                    r.fromDate,
                    r.toDate,
                    r.halfDayType,
                    r.applicableLeaveDays.toString(),
                    r.emergency.toString(),
                    r.postFacto.toString(),
                    r.documentStatus,
                    r.requestStatus,
                    r.payrollImpactStatus,
                    r.validationStatus,
                    r.reason,
                ).joinToString(",") { AttendanceCorrectionPolicy.sanitizeCsvCell(it) },
            )
        }
        return sb.toString()
    }
}
