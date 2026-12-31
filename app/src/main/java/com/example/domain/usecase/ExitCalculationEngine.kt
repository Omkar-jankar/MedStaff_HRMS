package com.example.domain.usecase

import com.example.models.AssetReturnRecord
import com.example.models.AssetReturnStatus
import com.example.models.ClearanceStatus
import com.example.models.Employee
import com.example.models.EmployeeExitRecord
import com.example.models.EmploymentStatus
import com.example.models.ExitAttendanceLeaveSnapshot
import com.example.models.ExitBuyoutSalaryBasis
import com.example.models.ExitClearanceItem
import com.example.models.ExitInterviewResponse
import com.example.models.ExitKpiMetrics
import com.example.models.ExitLoanRecoveryRule
import com.example.models.ExitPolicyFormInput
import com.example.models.ExitPolicyStatus
import com.example.models.ExitReportResult
import com.example.models.ExitReportRow
import com.example.models.ExitReportType
import com.example.models.FinalSettlementRecord
import com.example.models.FinalSettlementStatus
import com.example.models.HandoverTask
import com.example.models.HandoverTaskStatus
import com.example.models.HolidayRecord
import com.example.models.LoanAccount
import com.example.models.LoanInstallment
import com.example.models.LoanTransactionType
import com.example.models.NoticeDayCalculationMode
import com.example.models.NoticePeriodRecord
import com.example.models.NoticePeriodStatus
import com.example.models.NoticePeriodUnit
import com.example.models.PayrollRoundingMode
import com.example.models.ResignationApplication
import com.example.models.ResignationPolicy
import com.example.models.ResignationStatus
import com.example.models.ResignationSubmitInput
import com.example.models.RotationPattern
import com.example.models.SalaryStructure
import com.example.models.SettlementLineItem
import com.example.models.WeeklyOffException
import com.example.models.WeeklyOffPolicy
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Pure JVM BigDecimal calculation, validation, reporting, and exit-gate engine for Phase 24.
 *
 * Guarantees:
 * - Zero hardcoded notice periods, buyout divisors, salary values, or financial rules.
 * - All financial calculations use BigDecimal exclusively.
 * - Month-end & leap-year safe date math (API 24+).
 * - Reuses Phase 13 CalendarOffPolicy for working-day notice calculations.
 * - Reuses SalaryCalculationEngine.sanitizeCsvCell for CWE-1236 CSV protection.
 */
object ExitCalculationEngine {

    private val ZERO = BigDecimal("0.00")

    fun parseMoney(raw: String?): BigDecimal {
        if (raw.isNullOrBlank()) return ZERO
        return runCatching { BigDecimal(raw.trim()).setScale(2, RoundingMode.HALF_UP) }.getOrDefault(ZERO)
    }

    fun parseDecimal(raw: String?): BigDecimal {
        if (raw.isNullOrBlank()) return BigDecimal.ZERO
        return runCatching { BigDecimal(raw.trim()) }.getOrDefault(BigDecimal.ZERO)
    }

    fun toJavaRounding(mode: PayrollRoundingMode): RoundingMode = when (mode) {
        PayrollRoundingMode.HALF_UP -> RoundingMode.HALF_UP
        PayrollRoundingMode.HALF_EVEN -> RoundingMode.HALF_EVEN
        PayrollRoundingMode.DOWN -> RoundingMode.DOWN
        PayrollRoundingMode.UP -> RoundingMode.UP
    }

    fun applyRounding(amount: BigDecimal, mode: PayrollRoundingMode): BigDecimal =
        amount.setScale(2, toJavaRounding(mode))

    fun moneyString(value: BigDecimal): String = value.setScale(2, RoundingMode.HALF_UP).toPlainString()

    // -------------------------------------------------------------------------
    // DATE MATH (API-24 safe, month-end & leap-year safe)
    // -------------------------------------------------------------------------

    fun addDaysIso(dateIso: String, days: Int): String? {
        val cal = ShiftAssignmentPolicy.parseIsoDateToCalendar(dateIso) ?: return null
        cal.add(Calendar.DAY_OF_MONTH, days)
        return formatCalendarIso(cal)
    }

    /**
     * Adds months with month-end clamping (e.g., 2024-01-31 + 1 month -> 2024-02-29 in leap year,
     * 2025-01-31 + 1 month -> 2025-02-28 in common year).
     */
    fun addMonthsClampedIso(dateIso: String, months: Int): String? {
        val cal = ShiftAssignmentPolicy.parseIsoDateToCalendar(dateIso) ?: return null
        val origDay = cal.get(Calendar.DAY_OF_MONTH)
        cal.set(Calendar.DAY_OF_MONTH, 1)
        cal.add(Calendar.MONTH, months)
        val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        cal.set(Calendar.DAY_OF_MONTH, minOf(origDay, maxDay))
        return formatCalendarIso(cal)
    }

    fun formatCalendarIso(cal: Calendar): String = String.format(
        Locale.US,
        "%04d-%02d-%02d",
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH) + 1,
        cal.get(Calendar.DAY_OF_MONTH),
    )

    fun completedMonthsBetween(startIso: String, endIso: String): Int {
        val s = ShiftAssignmentPolicy.parseIsoDateToCalendar(startIso) ?: return 0
        val e = ShiftAssignmentPolicy.parseIsoDateToCalendar(endIso) ?: return 0
        if (e.timeInMillis < s.timeInMillis) return 0
        var months = (e.get(Calendar.YEAR) - s.get(Calendar.YEAR)) * 12 +
            (e.get(Calendar.MONTH) - s.get(Calendar.MONTH))
        if (e.get(Calendar.DAY_OF_MONTH) < s.get(Calendar.DAY_OF_MONTH)) {
            months -= 1
        }
        return maxOf(0, months)
    }

    // -------------------------------------------------------------------------
    // POLICY VALIDATION & ELIGIBILITY
    // -------------------------------------------------------------------------

    data class ValidationResult(val isValid: Boolean, val error: String? = null)

    fun validatePolicy(input: ExitPolicyFormInput): ValidationResult {
        if (input.policyCode.trim().length < 2 || input.policyCode.trim().length > 32) {
            return ValidationResult(false, "Policy code must be 2 to 32 characters.")
        }
        if (input.name.trim().length < 2 || input.name.trim().length > 100) {
            return ValidationResult(false, "Policy name must be 2 to 100 characters.")
        }
        if (input.minServiceMonths < 0 || input.minServiceMonths > 600) {
            return ValidationResult(false, "Minimum service months must be between 0 and 600.")
        }
        if (input.standardNoticeValue < 0 || input.standardNoticeValue > 365) {
            return ValidationResult(false, "Notice period value must be between 0 and 365.")
        }
        if (input.noticeBuyoutAllowed) {
            val divisor = parseDecimal(input.buyoutDailyDivisor)
            if (divisor <= BigDecimal.ZERO) {
                return ValidationResult(false, "Configure a positive notice buyout daily divisor when buyout is enabled.")
            }
            if (input.buyoutSalaryBasis == ExitBuyoutSalaryBasis.CONFIGURED_COMPONENTS && input.buyoutComponentCodes.isEmpty()) {
                return ValidationResult(false, "Select at least one salary component code for buyout calculation.")
            }
        }
        if (input.leaveEncashmentEnabled) {
            val divisor = parseDecimal(input.leaveEncashmentDailyDivisor)
            if (divisor <= BigDecimal.ZERO) {
                return ValidationResult(false, "Configure a positive leave encashment daily divisor when encashment is enabled.")
            }
        }
        if (input.withdrawalDeadlineDaysBeforeLwd < 0) {
            return ValidationResult(false, "Withdrawal deadline days cannot be negative.")
        }
        if (input.effectiveFromIso.isNotBlank() && !ShiftAssignmentPolicy.isValidIsoDate(input.effectiveFromIso)) {
            return ValidationResult(false, "Effective-from date must be YYYY-MM-DD.")
        }
        if (input.effectiveToIso.isNotBlank()) {
            if (!ShiftAssignmentPolicy.isValidIsoDate(input.effectiveToIso)) {
                return ValidationResult(false, "Effective-to date must be YYYY-MM-DD.")
            }
            if (input.effectiveFromIso.isNotBlank() && input.effectiveToIso < input.effectiveFromIso) {
                return ValidationResult(false, "Effective-to date cannot be earlier than effective-from date.")
            }
        }
        return ValidationResult(true)
    }

    fun isPolicyApplicable(
        policy: ResignationPolicy,
        employee: Employee,
        asOfDateIso: String,
    ): ValidationResult {
        if (!policy.enabled || policy.parsedStatus() != ExitPolicyStatus.ACTIVE) {
            return ValidationResult(false, "Selected resignation policy is disabled or inactive.")
        }
        if (policy.effectiveFromIso.isNotBlank() && asOfDateIso < policy.effectiveFromIso) {
            return ValidationResult(false, "Policy is not yet effective on $asOfDateIso.")
        }
        if (policy.effectiveToIso.isNotBlank() && asOfDateIso > policy.effectiveToIso) {
            return ValidationResult(false, "Policy expired on ${policy.effectiveToIso}.")
        }
        if (policy.applicableDepartmentIds.isNotEmpty() && employee.departmentId !in policy.applicableDepartmentIds) {
            return ValidationResult(false, "Policy does not apply to employee's department.")
        }
        if (policy.applicableDesignationIds.isNotEmpty() && employee.designationId !in policy.applicableDesignationIds) {
            return ValidationResult(false, "Policy does not apply to employee's designation.")
        }
        if (policy.applicableEmploymentTypes.isNotEmpty()) {
            val empType = employee.parsedEmploymentType().name
            if (policy.applicableEmploymentTypes.none { it.equals(empType, ignoreCase = true) }) {
                return ValidationResult(false, "Policy does not apply to employment type $empType.")
            }
        }
        if (policy.minServiceMonths > 0 && employee.joiningDateIso.isNotBlank()) {
            val served = completedMonthsBetween(employee.joiningDateIso, asOfDateIso)
            if (served < policy.minServiceMonths) {
                return ValidationResult(
                    false,
                    "Minimum service duration of ${policy.minServiceMonths} months not met (served: $served months).",
                )
            }
        }
        return ValidationResult(true)
    }

    fun validateResignationSubmission(
        input: ResignationSubmitInput,
        employee: Employee,
        policy: ResignationPolicy,
        existingApplications: List<ResignationApplication>,
    ): ValidationResult {
        if (employee.parsedStatus() == EmploymentStatus.EXITED || !employee.active) {
            return ValidationResult(false, "Inactive or exited employees cannot submit a new resignation.")
        }
        if (!ShiftAssignmentPolicy.isValidIsoDate(input.resignationDateIso)) {
            return ValidationResult(false, "Resignation date must be a valid YYYY-MM-DD date.")
        }
        if (input.reasonCategory.trim().isEmpty()) {
            return ValidationResult(false, "Select a resignation reason category.")
        }
        if (input.reasonDetail.trim().length < 5) {
            return ValidationResult(false, "Provide a resignation reason (at least 5 characters).")
        }
        val duplicate = existingApplications.any {
            it.employeeId == employee.id && it.parsedStatus().isActiveWorkflow
        }
        if (duplicate) {
            return ValidationResult(false, "An active resignation application already exists for this employee.")
        }
        if (input.requestedLastWorkingDateIso.isNotBlank()) {
            if (!ShiftAssignmentPolicy.isValidIsoDate(input.requestedLastWorkingDateIso)) {
                return ValidationResult(false, "Requested last working date must be YYYY-MM-DD.")
            }
            if (input.requestedLastWorkingDateIso < input.resignationDateIso) {
                return ValidationResult(false, "Requested last working date cannot precede resignation date.")
            }
        }
        return isPolicyApplicable(policy, employee, input.resignationDateIso)
    }

    fun canWithdrawResignation(
        app: ResignationApplication,
        policySnapshot: Map<String, String>,
        todayIso: String,
    ): ValidationResult {
        val status = app.parsedStatus()
        if (status == ResignationStatus.COMPLETED || status == ResignationStatus.WITHDRAWN ||
            status == ResignationStatus.REJECTED || status == ResignationStatus.CANCELLED
        ) {
            return ValidationResult(false, "Resignation in status ${status.label} cannot be withdrawn.")
        }
        val allowed = policySnapshot["withdrawalAllowed"]?.equals("true", ignoreCase = true) ?: false
        if (!allowed) {
            return ValidationResult(false, "Resignation withdrawal is disabled by the applied policy.")
        }
        val deadlineDays = policySnapshot["withdrawalDeadlineDaysBeforeLwd"]?.toIntOrNull() ?: 0
        val lwd = app.confirmedLastWorkingDateIso.ifBlank { app.proposedLastWorkingDateIso }
        if (lwd.isNotBlank() && deadlineDays > 0) {
            val cutoffIso = addDaysIso(lwd, -deadlineDays) ?: lwd
            if (todayIso > cutoffIso) {
                return ValidationResult(false, "Withdrawal deadline ($cutoffIso) has passed.")
            }
        }
        return ValidationResult(true)
    }

    // -------------------------------------------------------------------------
    // NOTICE PERIOD CALCULATION
    // -------------------------------------------------------------------------

    data class NoticeCalculationResult(
        val requiredDays: Int,
        val expectedLastWorkingDateIso: String,
        val servedDays: Int,
        val remainingDays: Int,
    )

    fun calculateNoticePeriod(
        startDateIso: String,
        requiredValue: Int,
        unit: NoticePeriodUnit,
        calcMode: NoticeDayCalculationMode,
        todayIso: String,
        employeeId: String = "",
        departmentId: String? = null,
        holidays: List<HolidayRecord> = emptyList(),
        weeklyOffPolicies: List<WeeklyOffPolicy> = emptyList(),
        rotations: List<RotationPattern> = emptyList(),
        exceptions: List<WeeklyOffException> = emptyList(),
        waivedDays: Int = 0,
        extendedDays: Int = 0,
    ): NoticeCalculationResult {
        if (!ShiftAssignmentPolicy.isValidIsoDate(startDateIso) || requiredValue <= 0) {
            val safeLwd = if (extendedDays > 0) addDaysIso(startDateIso, extendedDays) ?: startDateIso else startDateIso
            return NoticeCalculationResult(0, safeLwd, 0, 0)
        }
        val baseLwdIso: String
        val requiredDays: Int
        if (unit == NoticePeriodUnit.MONTHS) {
            baseLwdIso = addMonthsClampedIso(startDateIso, requiredValue) ?: startDateIso
            val diff = CalendarOffPolicy.daysBetween(startDateIso, baseLwdIso)?.toInt() ?: 0
            requiredDays = maxOf(0, diff + extendedDays - waivedDays)
        } else if (calcMode == NoticeDayCalculationMode.CALENDAR_DAYS) {
            requiredDays = maxOf(0, requiredValue + extendedDays - waivedDays)
            baseLwdIso = addDaysIso(startDateIso, requiredDays) ?: startDateIso
        } else {
            // WORKING_DAYS reusing Phase 13 holidays & weekly-off rules
            val targetWorkingDays = maxOf(0, requiredValue + extendedDays - waivedDays)
            var counted = 0
            var cursor = startDateIso
            var guard = 0
            while (counted < targetWorkingDays && guard < 1500) {
                cursor = addDaysIso(cursor, 1) ?: break
                guard++
                val isOff = CalendarOffPolicy.isWeeklyOffOnDate(
                    employeeId = employeeId,
                    departmentId = departmentId,
                    dateIso = cursor,
                    policies = weeklyOffPolicies,
                    rotations = rotations,
                    exceptions = exceptions,
                ).first
                val year = cursor.take(4).toIntOrNull() ?: 0
                val isHoliday = CalendarOffPolicy.resolveHolidaysForYear(holidays, year)
                    .any { it.effectiveDateIso == cursor && CalendarOffPolicy.doesHolidayApplyToEmployee(it.sourceHoliday, employeeId, departmentId) }
                if (!isOff && !isHoliday) counted++
            }
            requiredDays = targetWorkingDays
            baseLwdIso = cursor
        }
        val finalLwd = if (unit == NoticePeriodUnit.MONTHS && (extendedDays > 0 || waivedDays > 0)) {
            addDaysIso(baseLwdIso, extendedDays - waivedDays) ?: baseLwdIso
        } else {
            baseLwdIso
        }
        val served = if (ShiftAssignmentPolicy.isValidIsoDate(todayIso)) {
            maxOf(0, (CalendarOffPolicy.daysBetween(startDateIso, todayIso)?.toInt() ?: 0).coerceAtMost(requiredDays))
        } else 0
        val remaining = maxOf(0, requiredDays - served)
        return NoticeCalculationResult(
            requiredDays = requiredDays,
            expectedLastWorkingDateIso = finalLwd,
            servedDays = served,
            remainingDays = remaining,
        )
    }

    // -------------------------------------------------------------------------
    // NOTICE BUYOUT CALCULATION (100% BigDecimal)
    // -------------------------------------------------------------------------

    data class NoticeBuyoutResult(
        val allowed: Boolean,
        val unservedDays: Int,
        val salaryBasisAmount: BigDecimal,
        val dailyRate: BigDecimal,
        val rawAmount: BigDecimal,
        val finalAmount: BigDecimal,
        val formulaSnapshot: String,
        val error: String? = null,
    )

    fun calculateNoticeBuyout(
        policySnapshot: Map<String, String>,
        unservedDays: Int,
        salaryStructure: SalaryStructure?,
        buyoutComponentCodes: List<String> = emptyList(),
        partialWaiverDays: Int = 0,
        fullWaiver: Boolean = false,
    ): NoticeBuyoutResult {
        val allowed = policySnapshot["noticeBuyoutAllowed"]?.equals("true", ignoreCase = true) ?: false
        if (!allowed) {
            return NoticeBuyoutResult(false, 0, ZERO, ZERO, ZERO, ZERO, "Buyout disabled by policy", "Notice buyout is disabled by the applied policy.")
        }
        if (fullWaiver) {
            return NoticeBuyoutResult(true, 0, ZERO, ZERO, ZERO, ZERO, "Full waiver applied (amount 0.00)")
        }
        val effectiveDays = maxOf(0, unservedDays - maxOf(0, partialWaiverDays))
        if (effectiveDays == 0) {
            return NoticeBuyoutResult(true, 0, ZERO, ZERO, ZERO, ZERO, "0 unserved days after waiver")
        }
        val divisor = parseDecimal(policySnapshot["buyoutDailyDivisor"])
        if (divisor <= BigDecimal.ZERO) {
            return NoticeBuyoutResult(false, effectiveDays, ZERO, ZERO, ZERO, ZERO, "Invalid divisor", "Notice buyout daily divisor is not configured.")
        }
        val basis = ExitBuyoutSalaryBasis.fromRaw(policySnapshot["buyoutSalaryBasis"])
        val rounding = PayrollRoundingMode.fromRaw(policySnapshot["buyoutRoundingMode"])
        val earnings = salaryStructure?.earnings.orEmpty()
        val basisMonthly: BigDecimal = when (basis) {
            ExitBuyoutSalaryBasis.GROSS_MONTHLY -> earnings.fold(ZERO) { acc, c -> acc + parseMoney(c.estimatedAmount) }
                .takeIf { it > BigDecimal.ZERO } ?: parseMoney(salaryStructure?.grossSalary)
            ExitBuyoutSalaryBasis.BASIC_MONTHLY -> earnings.firstOrNull {
                it.componentCode.equals("BASIC", ignoreCase = true) || it.componentName.contains("Basic", ignoreCase = true)
            }?.let { parseMoney(it.estimatedAmount) } ?: parseMoney(salaryStructure?.basicSalary)
            ExitBuyoutSalaryBasis.CONFIGURED_COMPONENTS -> {
                val codes = buyoutComponentCodes.map { it.uppercase(Locale.US) }.toSet()
                earnings.filter { it.componentCode.uppercase(Locale.US) in codes }
                    .fold(ZERO) { acc, c -> acc + parseMoney(c.estimatedAmount) }
            }
        }
        val dailyRate = basisMonthly.divide(divisor, 6, RoundingMode.HALF_UP)
        val raw = dailyRate.multiply(BigDecimal(effectiveDays))
        val finalAmt = applyRounding(raw, rounding)
        val formula = "${basis.name}(${moneyString(basisMonthly)}) / ${divisor.toPlainString()} * $effectiveDays days [${rounding.name}]"
        return NoticeBuyoutResult(
            allowed = true,
            unservedDays = effectiveDays,
            salaryBasisAmount = basisMonthly.setScale(2, RoundingMode.HALF_UP),
            dailyRate = dailyRate.setScale(2, RoundingMode.HALF_UP),
            rawAmount = raw.setScale(2, RoundingMode.HALF_UP),
            finalAmount = finalAmt,
            formulaSnapshot = formula,
        )
    }

    // -------------------------------------------------------------------------
    // FULL & FINAL SETTLEMENT (100% BigDecimal)
    // -------------------------------------------------------------------------

    data class SettlementCalculationInput(
        val policySnapshot: Map<String, String>,
        val pendingSalaryAmount: BigDecimal,
        val approvedOtAmount: BigDecimal,
        val eligibleLeaveDays: BigDecimal,
        val leaveEncashmentDailyBase: BigDecimal,
        val otherEarnings: List<SettlementLineItem> = emptyList(),
        val noticeBuyoutAmount: BigDecimal = ZERO,
        val loans: List<LoanAccount> = emptyList(),
        val installmentsByLoan: Map<String, List<LoanInstallment>> = emptyMap(),
        val manuallyApprovedLoanRecoveries: Map<String, BigDecimal> = emptyMap(),
        val alreadyRecoveredLoanIds: Set<String> = emptySet(),
        val otherDeductions: List<SettlementLineItem> = emptyList(),
    )

    data class SettlementCalculationOutput(
        val earnings: List<SettlementLineItem>,
        val deductions: List<SettlementLineItem>,
        val totalEarnings: BigDecimal,
        val totalDeductions: BigDecimal,
        val netPayable: BigDecimal,
        val leaveEncashmentAmount: BigDecimal,
        val loanRecoveryAmount: BigDecimal,
        val advanceRecoveryAmount: BigDecimal,
        val recoveredLoanIds: List<String>,
    )

    fun calculateFinalSettlement(input: SettlementCalculationInput): SettlementCalculationOutput {
        val rounding = PayrollRoundingMode.fromRaw(input.policySnapshot["settlementRoundingMode"])
        val earnings = mutableListOf<SettlementLineItem>()
        val deductions = mutableListOf<SettlementLineItem>()

        if (input.pendingSalaryAmount > BigDecimal.ZERO) {
            earnings += SettlementLineItem(
                code = "PENDING_SALARY",
                label = "Pending Salary",
                category = "EARNING",
                amount = moneyString(applyRounding(input.pendingSalaryAmount, rounding)),
                formulaNote = "Prorated / unpaid salary up to LWD",
            )
        }
        if (input.approvedOtAmount > BigDecimal.ZERO) {
            earnings += SettlementLineItem(
                code = "APPROVED_OT",
                label = "Approved Overtime",
                category = "EARNING",
                amount = moneyString(applyRounding(input.approvedOtAmount, rounding)),
                formulaNote = "Phase 19 approved OT",
            )
        }
        val encashEnabled = input.policySnapshot["leaveEncashmentEnabled"]?.equals("true", ignoreCase = true) ?: false
        val encashAmount = if (encashEnabled && input.eligibleLeaveDays > BigDecimal.ZERO && input.leaveEncashmentDailyBase > BigDecimal.ZERO) {
            applyRounding(input.leaveEncashmentDailyBase.multiply(input.eligibleLeaveDays), rounding)
        } else ZERO
        if (encashAmount > BigDecimal.ZERO) {
            earnings += SettlementLineItem(
                code = "LEAVE_ENCASH",
                label = "Eligible Leave Encashment",
                category = "EARNING",
                amount = moneyString(encashAmount),
                formulaNote = "${input.eligibleLeaveDays.toPlainString()} days * ${moneyString(input.leaveEncashmentDailyBase)}",
            )
        }
        input.otherEarnings.forEach {
            val amt = applyRounding(parseMoney(it.amount), rounding)
            if (amt > BigDecimal.ZERO) {
                earnings += it.copy(category = "EARNING", amount = moneyString(amt))
            }
        }

        val loanRule = ExitLoanRecoveryRule.fromRaw(input.policySnapshot["loanRecoveryRule"])
        var totalLoanRec = ZERO
        var totalAdvRec = ZERO
        val recoveredIds = mutableListOf<String>()
        input.loans.forEach { loan ->
            if (loan.id in input.alreadyRecoveredLoanIds) return@forEach
            val outstanding = parseMoney(loan.totalOutstanding)
            if (outstanding <= BigDecimal.ZERO) return@forEach
            val recoveryAmt: BigDecimal = when (loanRule) {
                ExitLoanRecoveryRule.POLICY_APPROVED_FULL_RECOVERY -> outstanding
                ExitLoanRecoveryRule.INSTALLMENT_ONLY -> {
                    val dueInst = input.installmentsByLoan[loan.id].orEmpty()
                        .filter { it.status == "DUE" || it.status == "OVERDUE" || it.status == "PARTIALLY_PAID" }
                        .fold(ZERO) { acc, i -> acc + parseMoney(i.remainingAmount) }
                    minOf(outstanding, dueInst)
                }
                ExitLoanRecoveryRule.MANUAL_SELECTION -> {
                    val manual = input.manuallyApprovedLoanRecoveries[loan.id] ?: ZERO
                    minOf(outstanding, manual)
                }
            }
            val roundedRec = applyRounding(recoveryAmt, rounding)
            if (roundedRec > BigDecimal.ZERO) {
                val isAdvance = loan.parsedType() == LoanTransactionType.SALARY_ADVANCE
                if (isAdvance) totalAdvRec += roundedRec else totalLoanRec += roundedRec
                recoveredIds += loan.id
                deductions += SettlementLineItem(
                    code = if (isAdvance) "ADV_EXIT_REC" else "LOAN_EXIT_REC",
                    label = if (isAdvance) "Salary Advance Recovery (${loan.loanNumber})" else "Loan Recovery (${loan.loanNumber})",
                    category = "DEDUCTION",
                    amount = moneyString(roundedRec),
                    sourceRef = loan.id,
                    formulaNote = "Rule: ${loanRule.name}",
                )
            }
        }
        val roundedBuyout = applyRounding(input.noticeBuyoutAmount, rounding)
        if (roundedBuyout > BigDecimal.ZERO) {
            deductions += SettlementLineItem(
                code = "NOTICE_BUYOUT",
                label = "Approved Notice Period Buyout",
                category = "DEDUCTION",
                amount = moneyString(roundedBuyout),
                formulaNote = "Authorized buyout deduction",
            )
        }
        input.otherDeductions.forEach {
            val amt = applyRounding(parseMoney(it.amount), rounding)
            if (amt > BigDecimal.ZERO) {
                deductions += it.copy(category = "DEDUCTION", amount = moneyString(amt))
            }
        }

        val totalEarnings = applyRounding(earnings.fold(ZERO) { acc, l -> acc + parseMoney(l.amount) }, rounding)
        val totalDeductions = applyRounding(deductions.fold(ZERO) { acc, l -> acc + parseMoney(l.amount) }, rounding)
        val net = applyRounding(totalEarnings - totalDeductions, rounding)
        return SettlementCalculationOutput(
            earnings = earnings,
            deductions = deductions,
            totalEarnings = totalEarnings,
            totalDeductions = totalDeductions,
            netPayable = net,
            leaveEncashmentAmount = encashAmount,
            loanRecoveryAmount = totalLoanRec,
            advanceRecoveryAmount = totalAdvRec,
            recoveredLoanIds = recoveredIds,
        )
    }

    // -------------------------------------------------------------------------
    // MANDATORY EXIT COMPLETION GATE
    // -------------------------------------------------------------------------

    data class ExitGateResult(
        val canComplete: Boolean,
        val blockingReasons: List<String>,
    )

    fun evaluateExitCompletionGate(
        exit: EmployeeExitRecord,
        handovers: List<HandoverTask>,
        assets: List<AssetReturnRecord>,
        interview: ExitInterviewResponse?,
        clearances: List<ExitClearanceItem>,
    ): ExitGateResult {
        val blockers = mutableListOf<String>()
        if (exit.exitStatus == ResignationStatus.COMPLETED.name) {
            blockers += "Exit is already marked COMPLETED."
        }
        if (exit.handoverMandatory) {
            val mandatoryTasks = handovers.filter { it.exitId == exit.id && it.mandatory }
            val pending = mandatoryTasks.count { !it.parsedStatus().isDone }
            if (pending > 0) blockers += "$pending mandatory handover task(s) remain incomplete."
        }
        if (exit.assetReturnMandatory) {
            val mandatoryAssets = assets.filter { it.exitId == exit.id && it.mandatory }
            val unresolved = mandatoryAssets.count { !it.parsedStatus().isResolved }
            if (unresolved > 0) blockers += "$unresolved mandatory asset return(s) are pending/damaged/missing."
        }
        if (exit.exitInterviewMandatory && interview?.submitted != true) {
            blockers += "Mandatory exit interview has not been submitted."
        }
        if (exit.noDuesClearanceMandatory) {
            val mandatoryClearances = clearances.filter { it.exitId == exit.id && it.mandatory }
            if (mandatoryClearances.isEmpty()) {
                blockers += "No mandatory no-dues clearance checklist items configured."
            } else {
                val pendingClearances = mandatoryClearances.count { !it.parsedStatus().isSatisfied }
                if (pendingClearances > 0) blockers += "$pendingClearances mandatory no-dues clearance(s) remain pending."
            }
        }
        return ExitGateResult(canComplete = blockers.isEmpty(), blockingReasons = blockers)
    }

    // -------------------------------------------------------------------------
    // KPI METRICS
    // -------------------------------------------------------------------------

    fun computeKpis(
        applications: List<ResignationApplication>,
        exits: List<EmployeeExitRecord>,
        notices: List<NoticePeriodRecord>,
        handovers: List<HandoverTask>,
        assets: List<AssetReturnRecord>,
        clearances: List<ExitClearanceItem>,
        settlements: List<FinalSettlementRecord>,
        todayIso: String,
    ): ExitKpiMetrics {
        val plus30 = addDaysIso(todayIso, 30) ?: todayIso
        return ExitKpiMetrics(
            activeResignations = applications.count { it.parsedStatus().isActiveWorkflow },
            pendingHrReview = applications.count {
                it.parsedStatus() == ResignationStatus.SUBMITTED || it.parsedStatus() == ResignationStatus.PENDING_HR_REVIEW
            },
            pendingAdminApproval = applications.count {
                it.parsedStatus() == ResignationStatus.PENDING_ADMIN_APPROVAL || it.parsedStatus() == ResignationStatus.WITHDRAWAL_REQUESTED
            },
            employeesInNoticePeriod = notices.count { it.parsedStatus() == NoticePeriodStatus.IN_PROGRESS },
            upcomingExitsNext30Days = exits.count {
                it.exitStatus != ResignationStatus.COMPLETED.name &&
                    it.expectedLastWorkingDateIso.isNotBlank() &&
                    it.expectedLastWorkingDateIso in todayIso..plus30
            },
            pendingHandoverTasks = handovers.count { !it.parsedStatus().isDone },
            pendingAssetReturns = assets.count { !it.parsedStatus().isResolved },
            pendingNoDuesClearances = clearances.count { !it.parsedStatus().isSatisfied },
            pendingFinalSettlements = settlements.count {
                val s = it.parsedStatus()
                s != FinalSettlementStatus.PAID && s != FinalSettlementStatus.CANCELLED
            },
            completedExits = exits.count { it.exitStatus == ResignationStatus.COMPLETED.name },
        )
    }

    // -------------------------------------------------------------------------
    // 15 EXIT REPORTS + CWE-1236 CSV EXPORT
    // -------------------------------------------------------------------------

    fun buildReport(
        type: ExitReportType,
        periodLabel: String,
        departmentFilter: String = "",
        statusFilter: String = "",
        applications: List<ResignationApplication>,
        exits: List<EmployeeExitRecord>,
        notices: List<NoticePeriodRecord>,
        handovers: List<HandoverTask>,
        assets: List<AssetReturnRecord>,
        clearances: List<ExitClearanceItem>,
        settlements: List<FinalSettlementRecord>,
        interviews: List<ExitInterviewResponse>,
        departmentNames: Map<String, String> = emptyMap(),
    ): ExitReportResult {
        val deptMatch: (String) -> Boolean = { departmentFilter.isBlank() || it == departmentFilter }
        val filters = buildString {
            append("Dept: ").append(departmentFilter.ifBlank { "All" })
            append(" | Status: ").append(statusFilter.ifBlank { "All" })
        }
        val filteredApps = applications.filter {
            deptMatch(it.departmentId) && (statusFilter.isBlank() || it.status.equals(statusFilter, true))
        }
        val filteredExits = exits.filter { deptMatch(it.departmentId) }
        return when (type) {
            ExitReportType.RESIGNATION_SUMMARY -> ExitReportResult(
                type, type.label, periodLabel, filters,
                listOf("App #", "Employee", "Department", "Resignation Date", "Proposed LWD", "Status"),
                filteredApps.map { ExitReportRow(listOf(it.applicationNumber, it.employeeName, departmentNames[it.departmentId] ?: it.departmentId, it.resignationDateIso, it.proposedLastWorkingDateIso, it.status)) },
                listOf("Total Applications" to filteredApps.size.toString()),
            )
            ExitReportType.PENDING_RESIGNATION_APPROVALS -> {
                val pending = filteredApps.filter {
                    it.parsedStatus() in setOf(ResignationStatus.SUBMITTED, ResignationStatus.PENDING_HR_REVIEW, ResignationStatus.PENDING_ADMIN_APPROVAL, ResignationStatus.WITHDRAWAL_REQUESTED)
                }
                ExitReportResult(
                    type, type.label, periodLabel, filters,
                    listOf("App #", "Employee", "Department", "Reason", "Proposed LWD", "Stage"),
                    pending.map { ExitReportRow(listOf(it.applicationNumber, it.employeeName, departmentNames[it.departmentId] ?: it.departmentId, it.reasonCategory, it.proposedLastWorkingDateIso, it.status)) },
                    listOf("Pending Approvals" to pending.size.toString()),
                )
            }
            ExitReportType.EMPLOYEE_NOTICE_PERIOD -> ExitReportResult(
                type, type.label, periodLabel, filters,
                listOf("Employee", "Start Date", "Required Days", "Served", "Remaining", "Expected LWD", "Status"),
                notices.map { ExitReportRow(listOf(it.employeeName, it.startDateIso, it.requiredDays.toString(), it.servedDays.toString(), it.remainingDays.toString(), it.confirmedLastWorkingDateIso.ifBlank { it.expectedLastWorkingDateIso }, it.status)) },
                listOf("Total Notice Records" to notices.size.toString()),
            )
            ExitReportType.UPCOMING_EXITS -> {
                val up = filteredExits.filter { it.exitStatus != ResignationStatus.COMPLETED.name }
                ExitReportResult(
                    type, type.label, periodLabel, filters,
                    listOf("Exit #", "Employee", "Department", "Expected LWD", "Clearance", "Settlement"),
                    up.map { ExitReportRow(listOf(it.exitNumber, it.employeeName, departmentNames[it.departmentId] ?: it.departmentId, it.expectedLastWorkingDateIso, if (it.noDuesCompleted) "CLEARED" else "PENDING", it.finalSettlementStatus)) },
                    listOf("Upcoming Exits" to up.size.toString()),
                )
            }
            ExitReportType.COMPLETED_EXITS -> {
                val done = filteredExits.filter { it.exitStatus == ResignationStatus.COMPLETED.name }
                ExitReportResult(
                    type, type.label, periodLabel, filters,
                    listOf("Exit #", "Employee", "Department", "Actual LWD", "Completed On", "Settlement"),
                    done.map { ExitReportRow(listOf(it.exitNumber, it.employeeName, departmentNames[it.departmentId] ?: it.departmentId, it.actualLastWorkingDateIso, it.exitCompletionDateIso, it.finalSettlementStatus)) },
                    listOf("Completed Exits" to done.size.toString()),
                )
            }
            ExitReportType.WITHDRAWN_RESIGNATIONS -> {
                val wd = filteredApps.filter { it.parsedStatus() == ResignationStatus.WITHDRAWN }
                ExitReportResult(
                    type, type.label, periodLabel, filters,
                    listOf("App #", "Employee", "Resignation Date", "Withdrawal Reason", "Status"),
                    wd.map { ExitReportRow(listOf(it.applicationNumber, it.employeeName, it.resignationDateIso, it.withdrawalReason, it.status)) },
                    listOf("Withdrawn Count" to wd.size.toString()),
                )
            }
            ExitReportType.DEPARTMENT_WISE_ATTRITION -> {
                val grouped = filteredExits.groupBy { departmentNames[it.departmentId] ?: it.departmentId.ifBlank { "Unassigned" } }
                ExitReportResult(
                    type, type.label, periodLabel, filters,
                    listOf("Department", "Total Exits", "Completed", "In Progress"),
                    grouped.entries.sortedBy { it.key }.map { (dept, list) ->
                        val c = list.count { it.exitStatus == ResignationStatus.COMPLETED.name }
                        ExitReportRow(listOf(dept, list.size.toString(), c.toString(), (list.size - c).toString()))
                    },
                    listOf("Departments" to grouped.size.toString(), "Total Exits" to filteredExits.size.toString()),
                )
            }
            ExitReportType.HANDOVER_PENDING -> {
                val pend = handovers.filter { !it.parsedStatus().isDone }
                ExitReportResult(
                    type, type.label, periodLabel, filters,
                    listOf("Employee", "Task", "Responsible", "Due Date", "Mandatory", "Status"),
                    pend.map { ExitReportRow(listOf(it.employeeName, it.title, it.responsibleName, it.dueDateIso, if (it.mandatory) "YES" else "NO", it.status)) },
                    listOf("Pending Handovers" to pend.size.toString()),
                )
            }
            ExitReportType.ASSET_RETURN_PENDING -> {
                val pend = assets.filter { !it.parsedStatus().isResolved }
                ExitReportResult(
                    type, type.label, periodLabel, filters,
                    listOf("Employee", "Category", "Asset", "Serial/Tag", "Status", "Remarks"),
                    pend.map { ExitReportRow(listOf(it.employeeName, it.assetCategory, it.assetName, it.serialOrTagNumber, it.status, it.damageOrMissingRemarks)) },
                    listOf("Pending/Issue Assets" to pend.size.toString()),
                )
            }
            ExitReportType.NO_DUES_CLEARANCE -> ExitReportResult(
                type, type.label, periodLabel, filters,
                listOf("Employee", "Department", "Checklist", "Mandatory", "Status", "Remarks"),
                clearances.map { ExitReportRow(listOf(it.employeeName, it.departmentName, it.checklistDescription, if (it.mandatory) "YES" else "NO", it.status, it.remarks)) },
                listOf("Pending Clearances" to clearances.count { !it.parsedStatus().isSatisfied }.toString()),
            )
            ExitReportType.FINAL_SETTLEMENT_REGISTER -> {
                val totalNet = settlements.fold(ZERO) { acc, s -> acc + parseMoney(s.netPayable) }
                ExitReportResult(
                    type, type.label, periodLabel, filters,
                    listOf("Settlement #", "Employee", "LWD", "Earnings", "Deductions", "Net Payable", "Status"),
                    settlements.map { ExitReportRow(listOf(it.settlementNumber, it.employeeName, it.lastWorkingDateIso, it.totalEarnings, it.totalDeductions, it.netPayable, it.status)) },
                    listOf("Records" to settlements.size.toString(), "Total Net Payable" to moneyString(totalNet)),
                )
            }
            ExitReportType.NOTICE_BUYOUT_REPORT -> {
                val bo = notices.filter { it.buyoutRequested || parseMoney(it.buyoutAmount) > BigDecimal.ZERO }
                val total = bo.fold(ZERO) { acc, n -> acc + parseMoney(n.buyoutAmount) }
                ExitReportResult(
                    type, type.label, periodLabel, filters,
                    listOf("Employee", "Unserved Days", "Daily Rate", "Buyout Amount", "Approved", "Status"),
                    bo.map { ExitReportRow(listOf(it.employeeName, it.buyoutUnservedDays.toString(), it.buyoutDailyRate, it.buyoutAmount, if (it.buyoutApproved) "YES" else "NO", it.status)) },
                    listOf("Total Buyout" to moneyString(total)),
                )
            }
            ExitReportType.LOAN_RECOVERY_ON_EXIT -> {
                val lr = settlements.filter { parseMoney(it.loanRecoveryAmount) > BigDecimal.ZERO || parseMoney(it.advanceRecoveryAmount) > BigDecimal.ZERO }
                val totalLoan = lr.fold(ZERO) { acc, s -> acc + parseMoney(s.loanRecoveryAmount) }
                val totalAdv = lr.fold(ZERO) { acc, s -> acc + parseMoney(s.advanceRecoveryAmount) }
                ExitReportResult(
                    type, type.label, periodLabel, filters,
                    listOf("Settlement #", "Employee", "Loan Recovery", "Advance Recovery", "Status"),
                    lr.map { ExitReportRow(listOf(it.settlementNumber, it.employeeName, it.loanRecoveryAmount, it.advanceRecoveryAmount, it.status)) },
                    listOf("Total Loan Recovery" to moneyString(totalLoan), "Total Advance Recovery" to moneyString(totalAdv)),
                )
            }
            ExitReportType.EXIT_REASON_ANALYSIS -> {
                val grouped = filteredApps.groupBy { it.reasonCategory.ifBlank { "Unspecified" } }
                ExitReportResult(
                    type, type.label, periodLabel, filters,
                    listOf("Reason Category", "Count"),
                    grouped.entries.sortedByDescending { it.value.size }.map { (r, l) -> ExitReportRow(listOf(r, l.size.toString())) },
                    listOf("Total Resignations" to filteredApps.size.toString()),
                )
            }
            ExitReportType.EXIT_INTERVIEW_COMPLETION -> {
                // Privacy-safe: aggregate completion only; never expose confidential response text
                val submittedCount = interviews.count { it.submitted }
                ExitReportResult(
                    type, type.label, periodLabel, filters,
                    listOf("Employee", "Submitted", "Submitted On"),
                    interviews.map { ExitReportRow(listOf(it.employeeName, if (it.submitted) "YES" else "NO", it.submittedAtIso.ifBlank { "-" })) },
                    listOf("Submitted" to submittedCount.toString(), "Pending" to (interviews.size - submittedCount).toString()),
                )
            }
        }
    }

    /** Generates UTF-8 BOM CSV with CWE-1236 formula-injection sanitization on every cell. */
    fun buildReportCsv(report: ExitReportResult, hospitalName: String, generatedAtIso: String): String = buildString {
        append('\uFEFF')
        appendLine("Hospital,${SalaryCalculationEngine.sanitizeCsvCell(hospitalName)}")
        appendLine("Report,${SalaryCalculationEngine.sanitizeCsvCell(report.title)}")
        appendLine("Period,${SalaryCalculationEngine.sanitizeCsvCell(report.periodLabel)}")
        appendLine("Filters,${SalaryCalculationEngine.sanitizeCsvCell(report.filtersSummary)}")
        appendLine("Generated,${SalaryCalculationEngine.sanitizeCsvCell(generatedAtIso)}")
        appendLine(report.headers.joinToString(",") { SalaryCalculationEngine.sanitizeCsvCell(it) })
        report.rows.forEach { row ->
            appendLine(row.cols.joinToString(",") { SalaryCalculationEngine.sanitizeCsvCell(it) })
        }
        appendLine()
        report.summaryTotals.forEach { (k, v) ->
            appendLine("${SalaryCalculationEngine.sanitizeCsvCell(k)},${SalaryCalculationEngine.sanitizeCsvCell(v)}")
        }
    }
}
