package com.example.domain.usecase

import com.example.models.Employee
import com.example.models.GpsAttendanceRecord
import com.example.models.HolidayRecord
import com.example.models.LeaveApplication
import com.example.models.LeaveRequestStatus
import com.example.models.OvertimeApplication
import com.example.models.OvertimeApplicationFormInput
import com.example.models.OvertimeApprovalMode
import com.example.models.OvertimeAssignment
import com.example.models.OvertimeCalculationMethod
import com.example.models.OvertimeCalculationResult
import com.example.models.OvertimeCategory
import com.example.models.OvertimeDashboardMetrics
import com.example.models.OvertimeEvidenceStatus
import com.example.models.OvertimeHospitalConfig
import com.example.models.OvertimePolicy
import com.example.models.OvertimePolicyFormInput
import com.example.models.OvertimeRateConfig
import com.example.models.OvertimeRateFormInput
import com.example.models.OvertimeReportRow
import com.example.models.OvertimeReportType
import com.example.models.OvertimeRequestStatus
import com.example.models.PayrollRecord
import com.example.models.PayrollStatus
import com.example.models.RotationPattern
import com.example.models.ShiftDefinition
import com.example.models.UserRole
import com.example.models.WeeklyOffException
import com.example.models.WeeklyOffPolicy
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * Pure, deterministic Phase 19 Overtime (OT) policy, calendar classification,
 * actual attendance evidence comparison, BigDecimal-safe calculation engine,
 * approval workflow validation, payroll safety guard, reporting, and CSV sanitizer.
 */
object OvertimeManagementPolicy {

    private val DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val TIME_REGEX = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")

    fun isValidIsoDate(date: String): Boolean = DATE_REGEX.matches(date.trim())
    fun isValidTime(time: String): Boolean = TIME_REGEX.matches(time.trim())

    fun parseTimeMinutes(time: String): Int? {
        val t = time.trim()
        if (!TIME_REGEX.matches(t)) return null
        val h = t.substring(0, 2).toIntOrNull() ?: return null
        val m = t.substring(3, 5).toIntOrNull() ?: return null
        return h * 60 + m
    }

    /**
     * Computes duration between start and end HH:mm times with overnight wrap support.
     * Returns (durationMinutes, overnight).
     */
    fun computeTimeRangeMinutes(startTime: String, endTime: String): Pair<Int, Boolean>? {
        val s = parseTimeMinutes(startTime) ?: return null
        val e = parseTimeMinutes(endTime) ?: return null
        if (s == e) return null
        return if (e > s) (e - s) to false else ((1440 - s) + e) to true
    }

    /** Converts two time windows on a given date into minute intervals handling overnight wrap. */
    private fun toIntervals(dateIso: String, start: String, end: String): List<Pair<Int, Int>> {
        val s = parseTimeMinutes(start) ?: return emptyList()
        val e = parseTimeMinutes(end) ?: return emptyList()
        if (s == e) return emptyList()
        return if (e > s) listOf(s to e) else listOf(s to 1440, 0 to e)
    }

    fun rangesOverlap(
        dateA: String,
        startA: String,
        endA: String,
        dateB: String,
        startB: String,
        endB: String,
    ): Boolean {
        if (dateA != dateB) return false
        val a = toIntervals(dateA, startA, endA)
        val b = toIntervals(dateB, startB, endB)
        return a.any { (as1, ae1) ->
            b.any { (bs1, be1) -> as1 < be1 && bs1 < ae1 }
        }
    }

    // -------------------------------------------------------------------------
    // Policy & Rate Validation
    // -------------------------------------------------------------------------

    fun validatePolicyInput(
        input: OvertimePolicyFormInput,
        existingPolicies: List<OvertimePolicy>,
    ): String? {
        if (input.policyName.trim().length < 2) return "Policy name must be at least 2 characters."
        if (!isValidIsoDate(input.effectiveFrom)) return "Effective From must use YYYY-MM-DD."
        if (input.effectiveTo.isNotBlank()) {
            if (!isValidIsoDate(input.effectiveTo)) return "Effective To must use YYYY-MM-DD."
            if (input.effectiveTo < input.effectiveFrom) return "Effective To cannot precede Effective From."
        }
        val minM = input.minimumOTMinutes.toIntOrNull() ?: return "Minimum OT minutes must be a valid integer."
        val maxDay = input.maximumOTMinutesPerDay.toIntOrNull() ?: return "Maximum daily OT minutes must be valid."
        val maxMonth = input.maximumOTHoursPerMonth.toIntOrNull() ?: return "Maximum monthly OT hours must be valid."
        val maxConsec = input.maximumConsecutiveOTDays.toIntOrNull() ?: return "Maximum consecutive OT days must be valid."
        val rounding = input.roundingMinutes.toIntOrNull() ?: return "Rounding increment must be valid."
        if (minM < 0) return "Minimum OT minutes cannot be negative."
        if (maxDay < minM || maxDay <= 0) return "Maximum daily OT must be positive and >= minimum OT."
        if (maxMonth <= 0) return "Maximum monthly OT hours must be positive."
        if (maxConsec <= 0) return "Maximum consecutive OT days must be positive."
        if (rounding < 1 || rounding > 60) return "Rounding increment must be between 1 and 60 minutes."
        if (!input.normalDayOTEnabled && !input.weeklyOffOTEnabled && !input.holidayOTEnabled) {
            return "Enable at least one OT category (Normal Day, Weekly Off, or Holiday)."
        }
        if (input.calculationMethod == OvertimeCalculationMethod.CUSTOM_FORMULA) {
            val mult = input.customFormulaMultiplier.toBigDecimalOrNull()
                ?: return "Custom formula multiplier must be a valid decimal."
            if (mult <= BigDecimal.ZERO) return "Custom formula multiplier must be greater than zero."
        }

        if (input.active) {
            val conflict = existingPolicies.any { existing ->
                existing.isActive() &&
                    existing.id != input.id &&
                    existing.policyName.equals(input.policyName.trim(), ignoreCase = true) &&
                    dateRangesOverlap(
                        input.effectiveFrom,
                        input.effectiveTo,
                        existing.effectiveFrom,
                        existing.effectiveTo,
                    )
            }
            if (conflict) {
                return "An active OT policy with the same name overlaps the selected effective date range."
            }
            val scopeOverlap = existingPolicies.any { existing ->
                existing.isActive() &&
                    existing.id != input.id &&
                    existing.applicableDepartments.sorted() == input.applicableDepartments.sorted() &&
                    existing.applicableDesignations.sorted() == input.applicableDesignations.sorted() &&
                    existing.applicableEmploymentTypes.sorted() == input.applicableEmploymentTypes.sorted() &&
                    existing.applicableEmployeeIds.sorted() == input.applicableEmployeeIds.sorted() &&
                    dateRangesOverlap(
                        input.effectiveFrom,
                        input.effectiveTo,
                        existing.effectiveFrom,
                        existing.effectiveTo,
                    )
            }
            if (scopeOverlap) {
                return "An active OT policy with identical scope already overlaps these effective dates."
            }
        }
        return null
    }

    fun dateRangesOverlap(startA: String, endA: String, startB: String, endB: String): Boolean {
        val effEndA = endA.ifBlank { "9999-12-31" }
        val effEndB = endB.ifBlank { "9999-12-31" }
        return startA <= effEndB && startB <= effEndA
    }

    fun validateRateInput(
        input: OvertimeRateFormInput,
        existingRates: List<OvertimeRateConfig>,
    ): String? {
        if (input.label.trim().length < 2) return "Rate label must be at least 2 characters."
        if (!isValidIsoDate(input.effectiveFrom)) return "Effective From must use YYYY-MM-DD."
        if (input.effectiveTo.isNotBlank() && (!isValidIsoDate(input.effectiveTo) || input.effectiveTo < input.effectiveFrom)) {
            return "Invalid Effective To date."
        }
        val rupees = input.hourlyRateRupees.trim().toBigDecimalOrNull()
        if (rupees != null && rupees < BigDecimal.ZERO) return "Hourly rate cannot be negative."
        val mult = input.multiplierDecimal.trim().toBigDecimalOrNull()
            ?: return "Multiplier must be a valid decimal (e.g., 1.50)."
        if (mult <= BigDecimal.ZERO) return "Multiplier must be greater than zero."
        if (rupees == null && mult <= BigDecimal.ZERO) {
            return "Enter an hourly rate or a valid multiplier."
        }
        if (input.active) {
            val dup = existingRates.any { r ->
                r.isActive() &&
                    r.id != input.id &&
                    r.category == input.category.name &&
                    r.departmentId.orEmpty() == input.departmentId.trim() &&
                    r.designationId.orEmpty() == input.designationId.trim() &&
                    r.employeeId.orEmpty() == input.employeeId.trim() &&
                    dateRangesOverlap(input.effectiveFrom, input.effectiveTo, r.effectiveFrom, r.effectiveTo)
            }
            if (dup) return "An active OT rate with identical category and scope overlaps these dates."
        }
        return null
    }

    fun parseRupeesToPaise(raw: String): Long {
        val bd = raw.trim().toBigDecimalOrNull() ?: return 0L
        return bd.multiply(BigDecimal(100)).setScale(0, RoundingMode.HALF_UP).toLong().coerceAtLeast(0L)
    }

    fun formatPaise(paise: Long, currency: String = "INR"): String {
        val amt = BigDecimal(paise).divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
        val sym = when (currency.uppercase(Locale.US)) {
            "INR" -> "₹"
            "USD" -> "$"
            "EUR" -> "€"
            else -> "$currency "
        }
        return "$sym${amt.toPlainString()}"
    }

    fun formatMinutes(minutes: Int): String {
        val m = minutes.coerceAtLeast(0)
        return String.format(Locale.US, "%dh %02dm", m / 60, m % 60)
    }

    fun formatMinutesLong(minutes: Long): String {
        val m = minutes.coerceAtLeast(0L)
        return String.format(Locale.US, "%dh %02dm", m / 60L, m % 60L)
    }

    // -------------------------------------------------------------------------
    // Policy & Rate Resolution (Priority: Employee > Designation > Dept > General)
    // -------------------------------------------------------------------------

    fun resolveApplicablePolicy(
        employee: Employee,
        otDateIso: String,
        policies: List<OvertimePolicy>,
    ): OvertimePolicy? = policies
        .filter { p ->
            p.isActive() &&
                CalendarOffPolicy.isDateInEffectiveRange(otDateIso, p.effectiveFrom, p.effectiveTo.ifBlank { null }) &&
                (p.applicableEmployeeIds.isEmpty() || employee.id in p.applicableEmployeeIds) &&
                (p.applicableDepartments.isEmpty() || employee.departmentId in p.applicableDepartments) &&
                (p.applicableDesignations.isEmpty() || employee.designationId in p.applicableDesignations) &&
                (p.applicableEmploymentTypes.isEmpty() || employee.employmentType in p.applicableEmploymentTypes)
        }
        .maxByOrNull { p ->
            var score = 0
            if (p.applicableEmployeeIds.isNotEmpty()) score += 8
            if (p.applicableDesignations.isNotEmpty()) score += 4
            if (p.applicableDepartments.isNotEmpty()) score += 2
            if (p.applicableEmploymentTypes.isNotEmpty()) score += 1
            score * 1000 + p.version
        }

    fun resolveApplicableRate(
        employee: Employee,
        category: OvertimeCategory,
        otDateIso: String,
        rates: List<OvertimeRateConfig>,
    ): OvertimeRateConfig? = rates
        .filter { r ->
            r.isActive() &&
                r.parsedCategory() == category &&
                CalendarOffPolicy.isDateInEffectiveRange(otDateIso, r.effectiveFrom, r.effectiveTo.ifBlank { null }) &&
                (r.employeeId.isNullOrBlank() || r.employeeId == employee.id) &&
                (r.designationId.isNullOrBlank() || r.designationId == employee.designationId) &&
                (r.departmentId.isNullOrBlank() || r.departmentId == employee.departmentId)
        }
        .maxByOrNull { r ->
            var score = 0
            if (!r.employeeId.isNullOrBlank()) score += 8
            if (!r.designationId.isNullOrBlank()) score += 4
            if (!r.departmentId.isNullOrBlank()) score += 2
            score
        }

    // -------------------------------------------------------------------------
    // Phase 13 Weekly Off & Holiday Classification (Priority: Holiday > Weekly Off > Normal)
    // Prevents duplicate holiday/weekly-off classification.
    // -------------------------------------------------------------------------

    data class OtDayClassification(
        val category: OvertimeCategory,
        val isHoliday: Boolean,
        val isWeeklyOff: Boolean,
        val detail: String,
    )

    fun classifyOtDay(
        employeeId: String,
        departmentId: String?,
        otDateIso: String,
        holidays: List<HolidayRecord>,
        weeklyOffPolicies: List<WeeklyOffPolicy>,
        rotations: List<RotationPattern>,
        weeklyOffExceptions: List<WeeklyOffException>,
    ): OtDayClassification {
        val year = otDateIso.take(4).toIntOrNull() ?: return OtDayClassification(OvertimeCategory.NORMAL_DAY, false, false, "Normal working day")
        val matchingHoliday = CalendarOffPolicy.resolveHolidaysForYear(holidays, year, includeInactive = false)
            .firstOrNull { rh ->
                rh.effectiveDateIso == otDateIso &&
                    CalendarOffPolicy.doesHolidayApplyToEmployee(rh.sourceHoliday, employeeId, departmentId)
            }
        val (isWeeklyOff, offDetail) = CalendarOffPolicy.isWeeklyOffOnDate(
            employeeId = employeeId,
            departmentId = departmentId,
            dateIso = otDateIso,
            policies = weeklyOffPolicies,
            rotations = rotations,
            exceptions = weeklyOffExceptions,
        )
        return when {
            matchingHoliday != null -> OtDayClassification(
                category = OvertimeCategory.HOLIDAY,
                isHoliday = true,
                isWeeklyOff = isWeeklyOff,
                detail = "Holiday: ${matchingHoliday.sourceHoliday.name}",
            )
            isWeeklyOff -> OtDayClassification(
                category = OvertimeCategory.WEEKLY_OFF,
                isHoliday = false,
                isWeeklyOff = true,
                detail = offDetail?.ifBlank { "Weekly Off" } ?: "Weekly Off",
            )
            else -> OtDayClassification(
                category = OvertimeCategory.NORMAL_DAY,
                isHoliday = false,
                isWeeklyOff = false,
                detail = "Normal working day",
            )
        }
    }

    fun hasApprovedLeaveOnDate(
        employeeId: String,
        otDateIso: String,
        leaveRequests: List<LeaveApplication>,
    ): Boolean = leaveRequests.any { lr ->
        lr.employeeId == employeeId &&
            lr.parsedStatus() in setOf(LeaveRequestStatus.APPROVED, LeaveRequestStatus.COMPLETED) &&
            otDateIso >= lr.fromDate && otDateIso <= lr.toDate
    }

    // -------------------------------------------------------------------------
    // Actual Attendance Validation & BigDecimal-Safe Calculation Engine
    // -------------------------------------------------------------------------

    fun roundToIncrement(minutes: Int, increment: Int): Int {
        if (minutes <= 0 || increment <= 1) return minutes.coerceAtLeast(0)
        return (minutes / increment) * increment
    }

    fun calculateOvertime(
        requestedStartTime: String,
        requestedEndTime: String,
        unpaidBreakMinutes: Int,
        category: OvertimeCategory,
        policy: OvertimePolicy,
        rate: OvertimeRateConfig?,
        config: OvertimeHospitalConfig,
        attendance: GpsAttendanceRecord?,
        shift: ShiftDefinition?,
        employeeMonthlyBasicPaise: Long = 0L,
    ): OvertimeCalculationResult {
        val range = computeTimeRangeMinutes(requestedStartTime, requestedEndTime)
            ?: return OvertimeCalculationResult(error = "Enter valid start and end times (HH:mm) that are not equal.")
        val (grossRequested, overnight) = range
        val breakDeduct = if (policy.deductUnpaidBreaks) unpaidBreakMinutes.coerceAtLeast(0) else 0
        val netRequested = (grossRequested - breakDeduct).coerceAtLeast(0)

        // Compare against Phase 16/17 actual attendance evidence (never fabricate actual OT hours)
        val hasEvidence = attendance != null && attendance.hasCheckIn() && attendance.hasCheckOut()
        val evidenceStatus = if (hasEvidence) {
            OvertimeEvidenceStatus.EVIDENCE_COMPLETE
        } else {
            OvertimeEvidenceStatus.ATTENDANCE_EVIDENCE_INCOMPLETE
        }
        val actualOtMinutes = if (hasEvidence) {
            val attWork = attendance.workingMinutes.coerceAtLeast(0)
            val normalShiftMinutes = shift?.netWorkingMinutes?.takeIf { it > 0 } ?: 0
            if (category == OvertimeCategory.NORMAL_DAY && normalShiftMinutes > 0) {
                (attWork - normalShiftMinutes).coerceAtLeast(0)
            } else {
                attWork
            }
        } else {
            0
        }

        // Billable base: if attendance complete, cap at min(requested, actual); else show planned estimate flagged incomplete
        val rawBillableBase = if (hasEvidence && actualOtMinutes > 0) {
            minOf(netRequested, actualOtMinutes)
        } else {
            netRequested
        }
        val cappedDaily = rawBillableBase.coerceAtMost(policy.maximumOTMinutesPerDay.coerceAtLeast(0))
        val rounded = roundToIncrement(cappedDaily, policy.roundingMinutes.coerceAtLeast(1))
        val billable = if (rounded < policy.minimumOTMinutes) 0 else rounded

        val currency = rate?.currency?.ifBlank { config.currencyCode } ?: config.currencyCode
        val baseHourlyPaise = when (policy.parsedCalculationMethod()) {
            OvertimeCalculationMethod.FIXED_HOURLY_RATE -> rate?.hourlyRatePaise ?: 0L
            OvertimeCalculationMethod.SALARY_BASED_RATE -> {
                val refHours = config.monthlyHoursReference.coerceAtLeast(1)
                if (employeeMonthlyBasicPaise > 0L) {
                    BigDecimal(employeeMonthlyBasicPaise)
                        .divide(BigDecimal(refHours), 0, RoundingMode.HALF_UP)
                        .toLong()
                } else {
                    rate?.hourlyRatePaise ?: 0L
                }
            }
            OvertimeCalculationMethod.MULTIPLIER_BASED_RATE -> {
                if (rate != null && rate.hourlyRatePaise > 0L) {
                    rate.hourlyRatePaise
                } else if (employeeMonthlyBasicPaise > 0L) {
                    BigDecimal(employeeMonthlyBasicPaise)
                        .divide(BigDecimal(config.monthlyHoursReference.coerceAtLeast(1)), 0, RoundingMode.HALF_UP)
                        .toLong()
                } else 0L
            }
            OvertimeCalculationMethod.CUSTOM_FORMULA -> rate?.hourlyRatePaise ?: 0L
        }

        val multStr = when (policy.parsedCalculationMethod()) {
            OvertimeCalculationMethod.MULTIPLIER_BASED_RATE -> rate?.multiplierDecimal ?: "1.00"
            OvertimeCalculationMethod.CUSTOM_FORMULA -> policy.customFormulaMultiplier.ifBlank { "1.00" }
            else -> rate?.multiplierDecimal ?: "1.00"
        }
        val multiplier = multStr.toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO } ?: BigDecimal.ONE

        val hoursBd = BigDecimal(billable).divide(BigDecimal(60), 6, RoundingMode.HALF_UP)
        var amountBd = BigDecimal(baseHourlyPaise).multiply(hoursBd).multiply(multiplier)
        if (policy.parsedCalculationMethod() == OvertimeCalculationMethod.CUSTOM_FORMULA) {
            amountBd = amountBd.add(BigDecimal(policy.customFormulaFlatPaise.coerceAtLeast(0L)))
        }
        val amountPaise = amountBd.setScale(0, RoundingMode.HALF_UP).toLong().coerceAtLeast(0L)

        val breakdown = buildString {
            append("Requested: ${formatMinutes(netRequested)}")
            if (breakDeduct > 0) append(" (after ${breakDeduct}m unpaid break)")
            if (overnight) append(" [Overnight]")
            append(" • Evidence: ${evidenceStatus.name}")
            if (hasEvidence) append(" (${formatMinutes(actualOtMinutes)} actual beyond shift)")
            append(" • Billable: ${formatMinutes(billable)}")
            append(" • Method: ${policy.parsedCalculationMethod().label} × $multStr")
        }

        return OvertimeCalculationResult(
            requestedMinutes = netRequested,
            actualMinutes = actualOtMinutes,
            billableMinutes = billable,
            unpaidBreakMinutes = breakDeduct,
            overnight = overnight,
            hourlyRatePaise = baseHourlyPaise,
            multiplierDecimal = multiplier.setScale(2, RoundingMode.HALF_UP).toPlainString(),
            amountPaise = amountPaise,
            currency = currency,
            method = policy.parsedCalculationMethod(),
            evidenceStatus = evidenceStatus,
            breakdown = breakdown,
        )
    }

    // -------------------------------------------------------------------------
    // Employee OT Request & Workflow Validation
    // -------------------------------------------------------------------------

    fun validateOtApplication(
        employee: Employee,
        callerUid: String,
        hospitalId: String,
        policy: OvertimePolicy?,
        input: OvertimeApplicationFormInput,
        category: OvertimeCategory,
        existingRequests: List<OvertimeApplication>,
    ): String? {
        if (employee.hospitalId != hospitalId) return "Cross-hospital OT request denied."
        if (!employee.isRecordActive()) return "Only active employees can submit OT requests."
        if (employee.userId.isBlank() || employee.userId != callerUid) {
            return "Employees can only submit OT requests for themselves."
        }
        if (!isValidIsoDate(input.otDate)) return "OT date must use YYYY-MM-DD."
        if (policy == null || !policy.isActive()) return "No active OT policy applies to your profile on this date."
        when (category) {
            OvertimeCategory.NORMAL_DAY -> if (!policy.normalDayOTEnabled) return "Normal day OT is disabled by policy."
            OvertimeCategory.WEEKLY_OFF -> if (!policy.weeklyOffOTEnabled) return "Weekly off OT is disabled by policy."
            OvertimeCategory.HOLIDAY -> if (!policy.holidayOTEnabled) return "Holiday OT is disabled by policy."
        }
        val range = computeTimeRangeMinutes(input.startTime, input.endTime)
            ?: return "Start and end time must use HH:mm and cannot be equal."
        val breakM = input.unpaidBreakMinutes.toIntOrNull() ?: 0
        if (breakM < 0) return "Break minutes cannot be negative."
        val netMinutes = (range.first - if (policy.deductUnpaidBreaks) breakM else 0).coerceAtLeast(0)
        if (netMinutes < policy.minimumOTMinutes) {
            return "Minimum OT duration is ${policy.minimumOTMinutes} minutes."
        }
        if (netMinutes > policy.maximumOTMinutesPerDay) {
            return "Daily OT limit exceeded (max ${policy.maximumOTMinutesPerDay} minutes)."
        }
        if (input.reason.trim().length < 3) return "Enter an OT reason (at least 3 characters)."

        val overlap = existingRequests.any { r ->
            r.employeeId == employee.id &&
                r.parsedStatus().isActiveOverlap() &&
                rangesOverlap(r.otDate, r.requestedStartTime, r.requestedEndTime, input.otDate, input.startTime, input.endTime)
        }
        if (overlap) return "An active or pending OT request already overlaps this time range."

        // Monthly limit counts ONLY APPROVED/COMPLETED OT (pending OT never counts as approved)
        val monthPrefix = input.otDate.take(7)
        val approvedMonthMinutes = existingRequests
            .filter { it.employeeId == employee.id && it.otDate.startsWith(monthPrefix) && it.parsedStatus().isPayrollEligible() }
            .sumOf { it.approvedMinutes.coerceAtLeast(0) }
        val maxMonthMinutes = policy.maximumOTHoursPerMonth * 60
        if (approvedMonthMinutes + netMinutes > maxMonthMinutes) {
            return "Monthly OT limit exceeded (approved: ${formatMinutes(approvedMonthMinutes)}, limit: ${policy.maximumOTHoursPerMonth}h)."
        }
        return null
    }

    fun initialSubmittedStatus(mode: OvertimeApprovalMode): OvertimeRequestStatus = when (mode) {
        OvertimeApprovalMode.ADMIN_ONLY -> OvertimeRequestStatus.PENDING_ADMIN_APPROVAL
        OvertimeApprovalMode.HR_THEN_ADMIN, OvertimeApprovalMode.HR_ONLY -> OvertimeRequestStatus.PENDING_HR_VERIFICATION
    }

    fun nextStatusOnHrAction(mode: OvertimeApprovalMode): OvertimeRequestStatus = when (mode) {
        OvertimeApprovalMode.HR_ONLY -> OvertimeRequestStatus.APPROVED
        OvertimeApprovalMode.HR_THEN_ADMIN, OvertimeApprovalMode.ADMIN_ONLY -> OvertimeRequestStatus.PENDING_ADMIN_APPROVAL
    }

    fun canHrVerifyOrApprove(
        request: OvertimeApplication,
        actorUid: String,
        role: UserRole,
        hasApprovalPermission: Boolean,
        requireSeparationOfDuties: Boolean,
    ): String? {
        if (role != UserRole.HR_MANAGER && role != UserRole.HOSPITAL_ADMIN) return "Not authorized to verify OT."
        if (role == UserRole.HR_MANAGER && !hasApprovalPermission) return "Missing overtimeApprovalMgmt permission."
        if (request.employeeUserId == actorUid) return "Self-approval is strictly blocked."
        if (requireSeparationOfDuties && request.submittedByUid == actorUid) return "Separation of duties violation."
        if (request.parsedStatus() != OvertimeRequestStatus.PENDING_HR_VERIFICATION) {
            return "Request is not awaiting HR verification."
        }
        return null
    }

    fun canAdminApprove(
        request: OvertimeApplication,
        actorUid: String,
        role: UserRole,
        requireSeparationOfDuties: Boolean,
    ): String? {
        if (role != UserRole.HOSPITAL_ADMIN) return "Only Hospital Admin can give final OT approval."
        if (request.employeeUserId == actorUid) return "Self-approval is strictly blocked."
        if (requireSeparationOfDuties && request.submittedByUid == actorUid) return "Separation of duties violation."
        if (request.parsedStatus() !in setOf(OvertimeRequestStatus.PENDING_ADMIN_APPROVAL, OvertimeRequestStatus.PENDING_HR_VERIFICATION)) {
            return "Request is not in an approvable state."
        }
        return null
    }

    fun canEmployeeCancel(request: OvertimeApplication, callerUid: String, allowCancel: Boolean): String? {
        if (!allowCancel) return "Employee cancellation is disabled by hospital policy."
        if (request.employeeUserId != callerUid) return "You can only cancel your own OT request."
        if (request.parsedStatus() !in setOf(OvertimeRequestStatus.DRAFT, OvertimeRequestStatus.PENDING_HR_VERIFICATION, OvertimeRequestStatus.PENDING_ADMIN_APPROVAL)) {
            return "Only pending OT requests can be cancelled."
        }
        return null
    }

    // -------------------------------------------------------------------------
    // Assignment Validation & Payroll Safety
    // -------------------------------------------------------------------------

    fun hasAssignmentOverlap(
        employeeId: String,
        otDateIso: String,
        startTime: String,
        endTime: String,
        existingAssignments: List<OvertimeAssignment>,
    ): Boolean = existingAssignments.any { a ->
        a.employeeId == employeeId &&
            !a.status.equals("CANCELLED", ignoreCase = true) &&
            rangesOverlap(a.otDate, a.startTime, a.endTime, otDateIso, startTime, endTime)
    }

    fun findFinalizedPayrollForOt(
        payrollRecords: List<PayrollRecord>,
        employeeId: String,
        otDateIso: String,
    ): PayrollRecord? {
        val month = otDateIso.take(7)
        return payrollRecords.firstOrNull {
            it.employeeId == employeeId &&
                it.periodMonth == month &&
                it.parsedStatus() in setOf(PayrollStatus.PAID, PayrollStatus.LOCKED)
        }
    }

    // -------------------------------------------------------------------------
    // Metrics, 8 Reports & CSV-Injection-Safe Export
    // -------------------------------------------------------------------------

    fun buildMetrics(requests: List<OvertimeApplication>, currentMonthPrefix: String): OvertimeDashboardMetrics {
        val approved = requests.filter { it.parsedStatus().isPayrollEligible() }
        val monthApproved = approved.filter { it.otDate.startsWith(currentMonthPrefix) }
        val deptHours = monthApproved
            .groupBy { it.departmentId?.ifBlank { "Unassigned" } ?: "Unassigned" }
            .mapValues { (_, list) ->
                BigDecimal(list.sumOf { it.approvedMinutes.toLong() })
                    .divide(BigDecimal(60), 2, RoundingMode.HALF_UP)
                    .toDouble()
            }
        return OvertimeDashboardMetrics(
            totalRequests = requests.size,
            pendingHrVerification = requests.count { it.parsedStatus() == OvertimeRequestStatus.PENDING_HR_VERIFICATION },
            pendingAdminApproval = requests.count { it.parsedStatus() == OvertimeRequestStatus.PENDING_ADMIN_APPROVAL },
            approvedMinutes = approved.sumOf { it.approvedMinutes.toLong() },
            rejectedRequests = requests.count { it.parsedStatus() == OvertimeRequestStatus.REJECTED },
            monthlyCostPaise = monthApproved.sumOf { it.calculatedAmountPaise },
            departmentHours = deptHours,
        )
    }

    fun buildReport(
        type: OvertimeReportType,
        requests: List<OvertimeApplication>,
        currency: String = "INR",
        showAmounts: Boolean = true,
    ): List<OvertimeReportRow> {
        fun amt(paise: Long): String = if (showAmounts) formatPaise(paise, currency) else "RESTRICTED"
        return when (type) {
            OvertimeReportType.EMPLOYEE_WISE -> requests.groupBy { "${it.employeeCode} • ${it.employeeName}" }
                .map { (k, list) ->
                    OvertimeReportRow(
                        primaryLabel = k,
                        secondaryLabel = "${list.size} request(s)",
                        valueLabel = formatMinutesLong(list.sumOf { it.approvedMinutes.toLong() }),
                        statusLabel = amt(list.filter { it.parsedStatus().isPayrollEligible() }.sumOf { it.calculatedAmountPaise }),
                    )
                }
            OvertimeReportType.DEPARTMENT_WISE -> requests.groupBy { it.departmentId?.ifBlank { "Unassigned" } ?: "Unassigned" }
                .map { (k, list) ->
                    OvertimeReportRow(
                        primaryLabel = k,
                        secondaryLabel = "${list.size} request(s)",
                        valueLabel = formatMinutesLong(list.sumOf { it.approvedMinutes.toLong() }),
                        statusLabel = amt(list.filter { it.parsedStatus().isPayrollEligible() }.sumOf { it.calculatedAmountPaise }),
                    )
                }
            OvertimeReportType.MONTHLY -> requests.groupBy { it.otDate.take(7) }
                .map { (k, list) ->
                    OvertimeReportRow(k, "${list.size} request(s)", formatMinutesLong(list.sumOf { it.approvedMinutes.toLong() }), amt(list.sumOf { it.calculatedAmountPaise }))
                }
            OvertimeReportType.WEEKLY_OFF -> requests.filter { it.parsedCategory() == OvertimeCategory.WEEKLY_OFF }
                .map { OvertimeReportRow("${it.employeeName} (${it.otDate})", it.shiftName.orEmpty(), formatMinutes(it.approvedMinutes), it.requestStatus) }
            OvertimeReportType.HOLIDAY -> requests.filter { it.parsedCategory() == OvertimeCategory.HOLIDAY }
                .map { OvertimeReportRow("${it.employeeName} (${it.otDate})", it.shiftName.orEmpty(), formatMinutes(it.approvedMinutes), it.requestStatus) }
            OvertimeReportType.APPROVED_VS_PENDING -> listOf(
                OvertimeReportRow(
                    "Approved / Completed",
                    "${requests.count { it.parsedStatus().isPayrollEligible() }} req",
                    formatMinutesLong(requests.filter { it.parsedStatus().isPayrollEligible() }.sumOf { it.approvedMinutes.toLong() }),
                    "PAYROLL_ELIGIBLE",
                ),
                OvertimeReportRow(
                    "Pending / Review",
                    "${requests.count { it.parsedStatus().isPendingReview() }} req",
                    formatMinutesLong(requests.filter { it.parsedStatus().isPendingReview() }.sumOf { it.requestedMinutes.toLong() }),
                    "EXCLUDED_FROM_PAYROLL",
                ),
            )
            OvertimeReportType.OT_COST -> requests.filter { it.parsedStatus().isPayrollEligible() }
                .map { OvertimeReportRow("${it.employeeName} (${it.otDate})", it.otCategory, formatMinutes(it.billableMinutes), amt(it.calculatedAmountPaise)) }
            OvertimeReportType.PAYROLL_SUMMARY -> requests.filter { it.parsedStatus().isPayrollEligible() }
                .groupBy { "${it.employeeCode} • ${it.otDate.take(7)}" }
                .map { (k, list) ->
                    OvertimeReportRow(
                        k,
                        "${list.size} approved OT",
                        formatMinutesLong(list.sumOf { it.billableMinutes.toLong() }),
                        "${amt(list.sumOf { it.calculatedAmountPaise })} • ${if (list.any { it.payrollImpactStatus == "ADJUSTMENT_REFERENCE_REQUIRED" }) "ADJ_REF" else "PENDING_PAYROLL_PROCESSING"}",
                    )
                }
        }
    }

    /** Protects CSV exports from Excel/Sheets formula injection (=, +, -, @, tab, CR). */
    fun sanitizeCsvCell(raw: String): String {
        val cleaned = raw.replace("\r", " ").replace("\n", " ")
        val neutralized = if (cleaned.isNotEmpty() && cleaned[0] in charArrayOf('=', '+', '-', '@', '\t')) {
            "'$cleaned"
        } else {
            cleaned
        }
        return "\"${neutralized.replace("\"", "\"\"")}\""
    }

    fun buildRequestsCsv(
        requests: List<OvertimeApplication>,
        currency: String = "INR",
        showAmounts: Boolean = true,
    ): String {
        val header = listOf(
            "RequestID", "EmployeeCode", "EmployeeName", "Department", "OTDate",
            "Category", "RequestedMin", "ActualMin", "ApprovedMin", "BillableMin",
            "EvidenceStatus", "Status", "Amount", "PayrollImpact", "DocumentStatus", "ValidationStatus",
        ).joinToString(",")
        val rows = requests.map { r ->
            listOf(
                r.id,
                r.employeeCode,
                r.employeeName,
                r.departmentId.orEmpty(),
                r.otDate,
                r.otCategory,
                r.requestedMinutes.toString(),
                r.actualMinutes.toString(),
                r.approvedMinutes.toString(),
                r.billableMinutes.toString(),
                r.evidenceStatus,
                r.requestStatus,
                if (showAmounts) formatPaise(r.calculatedAmountPaise, currency) else "RESTRICTED",
                r.payrollImpactStatus,
                r.documentStatus,
                r.validationStatus,
            ).joinToString(",") { sanitizeCsvCell(it) }
        }
        return (listOf(header) + rows).joinToString("\n")
    }
}
