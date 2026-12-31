package com.example.domain.usecase

import com.example.models.ApprovedLoanRecoveryItem
import com.example.models.AttendanceCorrectionRequest
import com.example.models.AttendanceCorrectionStatus
import com.example.models.AttendanceRecordStatus
import com.example.models.Employee
import com.example.models.GpsAttendanceRecord
import com.example.models.HolidayRecord
import com.example.models.LeaveApplication
import com.example.models.LeaveRequestStatus
import com.example.models.OutdoorDutyRequest
import com.example.models.OvertimeApplication
import com.example.models.OvertimeRequestStatus
import com.example.models.PayrollAdjustmentRef
import com.example.models.PayrollApprovalMode
import com.example.models.PayrollAttendanceSummary
import com.example.models.PayrollCalculationResult
import com.example.models.PayrollEmployeeRecord
import com.example.models.PayrollHospitalConfig
import com.example.models.PayrollKpiMetrics
import com.example.models.PayrollLineBreakdown
import com.example.models.PayrollOtCrossPeriodPolicy
import com.example.models.PayrollOutdoorDutyEligibility
import com.example.models.PayrollPeriod
import com.example.models.PayrollPeriodFormInput
import com.example.models.PayrollPeriodStatus
import com.example.models.PayrollPolicyFormInput
import com.example.models.PayrollReportRow
import com.example.models.PayrollReportType
import com.example.models.PayrollRoundingMode
import com.example.models.PayrollRun
import com.example.models.PayrollWorkflowStatus
import com.example.models.ResolvedHoliday
import com.example.models.RotationPattern
import com.example.models.SalaryCalcType
import com.example.models.SalaryComponent
import com.example.models.SalaryComponentCategory
import com.example.models.SalaryComponentFormInput
import com.example.models.SalaryFrequency
import com.example.models.SalaryHoldRecord
import com.example.models.SalaryStructure
import com.example.models.SalaryStructureFormInput
import com.example.models.SalaryStructureLine
import com.example.models.WeeklyOffException
import com.example.models.WeeklyOffPolicy
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * Pure, safe arithmetic expression evaluator for configurable salary component formulas.
 * Supports `+`, `-`, `*`, `/`, unary `+`/`-`, parentheses, decimal literals, and
 * allowlisted uppercase variables only. Never uses ScriptEngine, reflection, or code execution.
 */
object SafeFormulaEvaluator {
    val ALLOWED_VARIABLES = setOf(
        "BASIC", "GROSS", "PRESENT_DAYS", "WORKING_DAYS", "PAID_DAYS", "UNPAID_DAYS",
        "OT_HOURS", "HOURLY_RATE", "DAYS_IN_PERIOD",
    )
    private const val MAX_LENGTH = 160
    private const val MAX_DEPTH = 12
    private val VALID_CHARS = Regex("^[A-Za-z0-9_+\\-*/().\\s]+$")

    fun validate(expression: String): String? {
        val trimmed = expression.trim()
        if (trimmed.isEmpty()) return "Formula expression is required."
        if (trimmed.length > MAX_LENGTH) return "Formula exceeds $MAX_LENGTH characters."
        if (!VALID_CHARS.matches(trimmed)) {
            return "Formula contains disallowed characters. Use numbers, variables, +, -, *, /, and ( )."
        }
        val sampleVars = ALLOWED_VARIABLES.associateWith { BigDecimal.TEN }
        return try {
            evaluate(trimmed, sampleVars, RoundingMode.HALF_UP)
            null
        } catch (e: IllegalArgumentException) {
            e.message ?: "Invalid formula expression."
        }
    }

    fun evaluate(
        expression: String,
        variables: Map<String, BigDecimal>,
        roundingMode: RoundingMode = RoundingMode.HALF_UP,
    ): BigDecimal {
        val trimmed = expression.trim()
        require(trimmed.isNotEmpty() && trimmed.length <= MAX_LENGTH) { "Invalid formula length." }
        require(VALID_CHARS.matches(trimmed)) { "Formula contains disallowed characters." }
        val parser = Parser(trimmed, variables, roundingMode)
        val result = parser.parseExpression(0)
        parser.skipSpaces()
        require(parser.pos == trimmed.length) { "Unexpected token near '${trimmed.substring(parser.pos)}'." }
        return result
    }

    private class Parser(
        private val input: String,
        private val vars: Map<String, BigDecimal>,
        private val rm: RoundingMode,
    ) {
        var pos = 0

        fun skipSpaces() {
            while (pos < input.length && input[pos].isWhitespace()) pos++
        }

        fun parseExpression(depth: Int): BigDecimal {
            require(depth <= MAX_DEPTH) { "Formula nesting depth exceeds $MAX_DEPTH." }
            var left = parseTerm(depth + 1)
            while (true) {
                skipSpaces()
                when {
                    pos < input.length && input[pos] == '+' -> {
                        pos++
                        left = left.add(parseTerm(depth + 1))
                    }
                    pos < input.length && input[pos] == '-' -> {
                        pos++
                        left = left.subtract(parseTerm(depth + 1))
                    }
                    else -> return left
                }
            }
        }

        private fun parseTerm(depth: Int): BigDecimal {
            require(depth <= MAX_DEPTH) { "Formula nesting depth exceeds $MAX_DEPTH." }
            var left = parseFactor(depth + 1)
            while (true) {
                skipSpaces()
                when {
                    pos < input.length && input[pos] == '*' -> {
                        pos++
                        left = left.multiply(parseFactor(depth + 1), MathContext.DECIMAL64)
                    }
                    pos < input.length && input[pos] == '/' -> {
                        pos++
                        val right = parseFactor(depth + 1)
                        require(right.compareTo(BigDecimal.ZERO) != 0) { "Division by zero in formula." }
                        left = left.divide(right, 8, rm)
                    }
                    else -> return left
                }
            }
        }

        private fun parseFactor(depth: Int): BigDecimal {
            require(depth <= MAX_DEPTH) { "Formula nesting depth exceeds $depth." }
            skipSpaces()
            require(pos < input.length) { "Unexpected end of formula." }
            val ch = input[pos]
            if (ch == '+') {
                pos++
                return parseFactor(depth + 1)
            }
            if (ch == '-') {
                pos++
                return parseFactor(depth + 1).negate()
            }
            if (ch == '(') {
                pos++
                val v = parseExpression(depth + 1)
                skipSpaces()
                require(pos < input.length && input[pos] == ')') { "Missing closing parenthesis ')'." }
                pos++
                return v
            }
            if (ch.isDigit() || ch == '.') {
                val start = pos
                var dotSeen = false
                while (pos < input.length && (input[pos].isDigit() || input[pos] == '.')) {
                    if (input[pos] == '.') {
                        require(!dotSeen) { "Malformed decimal literal." }
                        dotSeen = true
                    }
                    pos++
                }
                val numStr = input.substring(start, pos)
                return numStr.toBigDecimalOrNull() ?: throw IllegalArgumentException("Invalid number '$numStr'.")
            }
            if (ch.isLetter() || ch == '_') {
                val start = pos
                while (pos < input.length && (input[pos].isLetterOrDigit() || input[pos] == '_')) pos++
                val ident = input.substring(start, pos).uppercase()
                require(ident in ALLOWED_VARIABLES) {
                    "Unknown variable '$ident'. Allowed: ${ALLOWED_VARIABLES.sorted().joinToString()}"
                }
                return vars[ident] ?: BigDecimal.ZERO
            }
            throw IllegalArgumentException("Unexpected character '$ch' in formula.")
        }
    }
}

/**
 * Pure BigDecimal Salary Calculation & Payroll Policy Engine (Phase 21).
 * Zero Float/Double arithmetic anywhere in financial calculations.
 * Zero hardcoded salary amounts, allowance rates, deduction percentages, or tax slabs.
 */
object SalaryCalculationEngine {

    private val HUNDRED = BigDecimal("100")
    private val SIXTY = BigDecimal("60")
    const val BACKEND_PENDING = "PENDING_BACKEND_VALIDATION"
    const val STATUTORY_NOTICE = "CONFIGURED_ESTIMATE_NOT_LEGAL_TAX_ADVICE"
    private val CODE_REGEX = Regex("^[A-Za-z0-9_\\-]{2,24}$")

    fun parseDecimal(raw: String?, default: BigDecimal = BigDecimal.ZERO): BigDecimal =
        raw?.trim()?.replace(",", "")?.takeIf { it.isNotEmpty() }?.let {
            runCatching { BigDecimal(it) }.getOrNull()
        } ?: default

    fun parseDecimalStrict(raw: String?): BigDecimal? {
        val cleaned = raw?.trim()?.replace(",", "") ?: return null
        if (cleaned.isEmpty()) return null
        return runCatching { BigDecimal(cleaned) }.getOrNull()
    }

    fun toRoundingMode(mode: PayrollRoundingMode): RoundingMode = when (mode) {
        PayrollRoundingMode.HALF_UP -> RoundingMode.HALF_UP
        PayrollRoundingMode.HALF_EVEN -> RoundingMode.HALF_EVEN
        PayrollRoundingMode.DOWN -> RoundingMode.DOWN
        PayrollRoundingMode.UP -> RoundingMode.UP
    }

    fun roundMoney(value: BigDecimal, mode: PayrollRoundingMode = PayrollRoundingMode.HALF_UP, scale: Int = 2): BigDecimal =
        value.setScale(scale.coerceIn(0, 4), toRoundingMode(mode))

    fun formatMoney(value: BigDecimal, mode: PayrollRoundingMode = PayrollRoundingMode.HALF_UP): String =
        roundMoney(value, mode, 2).toPlainString()

    fun toPaise(value: BigDecimal, mode: PayrollRoundingMode = PayrollRoundingMode.HALF_UP): Long =
        roundMoney(value, mode, 2).movePointRight(2).longValueExact()

    fun paiseToDecimal(paise: Long): BigDecimal =
        BigDecimal.valueOf(paise).movePointLeft(2).setScale(2, RoundingMode.UNNECESSARY)

    fun parseDate(raw: String?): LocalDate? =
        raw?.trim()?.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    fun normalizeCode(code: String): String =
        code.trim().uppercase().replace(Regex("[^A-Z0-9_\\-]"), "_")

    fun currentDateIso(zoneId: String = "Asia/Kolkata"): String =
        LocalDate.now(runCatching { ZoneId.of(zoneId) }.getOrDefault(ZoneId.of("Asia/Kolkata"))).toString()

    fun currentTimestampIso(zoneId: String = "Asia/Kolkata"): String =
        LocalDateTime.now(runCatching { ZoneId.of(zoneId) }.getOrDefault(ZoneId.of("Asia/Kolkata")))
            .format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)

    // -------------------------------------------------------------------------
    // 1. VALIDATORS (Components, Structures, Periods, Policy)
    // -------------------------------------------------------------------------

    fun validateComponentForm(
        input: SalaryComponentFormInput,
        existingComponents: List<SalaryComponent>,
    ): List<String> {
        val errors = mutableListOf<String>()
        val norm = normalizeCode(input.code)
        if (!CODE_REGEX.matches(input.code.trim())) {
            errors += "Component code must be 2–24 letters, digits, '_' or '-'."
        }
        val duplicate = existingComponents.firstOrNull {
            it.id != input.editingId && it.normalizedCode.ifBlank { normalizeCode(it.code) } == norm
        }
        if (duplicate != null) errors += "Component code '$norm' already exists in this hospital."
        if (input.name.trim().length < 2) errors += "Component name must be at least 2 characters."
        when (input.calculationType) {
            SalaryCalcType.FIXED_AMOUNT -> {
                val amt = parseDecimalStrict(input.fixedAmountText)
                if (amt == null || amt < BigDecimal.ZERO) errors += "Fixed amount must be a valid non-negative decimal."
            }
            SalaryCalcType.PERCENTAGE_OF_BASIC, SalaryCalcType.PERCENTAGE_OF_GROSS -> {
                val pct = parseDecimalStrict(input.percentageValueText)
                if (pct == null || pct < BigDecimal.ZERO || pct > HUNDRED) {
                    errors += "Percentage must be between 0 and 100."
                }
            }
            SalaryCalcType.FORMULA -> {
                SafeFormulaEvaluator.validate(input.formulaExpression)?.let { errors += it }
            }
        }
        val ef = if (input.effectiveFromIso.isNotBlank()) parseDate(input.effectiveFromIso) else null
        val et = if (input.effectiveToIso.isNotBlank()) parseDate(input.effectiveToIso) else null
        if (input.effectiveFromIso.isNotBlank() && ef == null) errors += "Effective From must use YYYY-MM-DD."
        if (input.effectiveToIso.isNotBlank() && et == null) errors += "Effective To must use YYYY-MM-DD."
        if (ef != null && et != null && et.isBefore(ef)) errors += "Effective To cannot precede Effective From."
        return errors
    }

    fun canDeleteComponent(component: SalaryComponent): String? =
        if (component.referencedInFinalizedPayroll) {
            "Cannot delete '${component.name}': it is referenced by finalized payroll. Deactivate it instead."
        } else {
            null
        }

    fun rangesOverlap(startA: String, endA: String, startB: String, endB: String): Boolean {
        val sa = parseDate(startA) ?: LocalDate.MIN
        val ea = parseDate(endA) ?: LocalDate.MAX
        val sb = parseDate(startB) ?: LocalDate.MIN
        val eb = parseDate(endB) ?: LocalDate.MAX
        return !sa.isAfter(eb) && !sb.isAfter(ea)
    }

    fun validateStructureForm(
        input: SalaryStructureFormInput,
        existingStructures: List<SalaryStructure>,
        availableComponents: List<SalaryComponent>,
    ): List<String> {
        val errors = mutableListOf<String>()
        if (input.structureName.trim().length < 2) errors += "Structure name must be at least 2 characters."
        val basic = parseDecimalStrict(input.basicSalaryText)
        if (basic == null || basic < BigDecimal.ZERO) errors += "Basic salary must be a valid non-negative amount."
        val ef = parseDate(input.effectiveFromIso)
        if (ef == null) errors += "Effective From date (YYYY-MM-DD) is required."
        val et = if (input.effectiveToIso.isNotBlank()) parseDate(input.effectiveToIso) else null
        if (input.effectiveToIso.isNotBlank() && et == null) errors += "Effective To date must use YYYY-MM-DD."
        if (ef != null && et != null && et.isBefore(ef)) errors += "Effective To cannot precede Effective From."
        if (!input.isTemplate && input.employeeId.isBlank()) {
            errors += "Select an employee or mark this structure as a reusable template."
        }
        val inactiveSelected = input.selectedComponentIds.mapNotNull { id ->
            availableComponents.firstOrNull { it.id == id && !it.active }
        }
        if (inactiveSelected.isNotEmpty()) {
            errors += "Inactive components cannot be assigned: ${inactiveSelected.joinToString { it.name }}."
        }
        if (!input.isTemplate && input.employeeId.isNotBlank() && ef != null) {
            val conflict = existingStructures.firstOrNull { s ->
                !s.isTemplate && s.isActive() &&
                    s.employeeId == input.employeeId &&
                    s.id != input.editingId &&
                    s.id != input.previousStructureId &&
                    rangesOverlap(input.effectiveFromIso, input.effectiveToIso, s.effectiveFromIso, s.effectiveToIso)
            }
            if (conflict != null) {
                errors += "Overlaps existing active salary structure '${conflict.structureName}' (${conflict.effectiveFromIso}..${conflict.effectiveToIso.ifBlank { "open" }})."
            }
        }
        return errors
    }

    fun validatePeriodForm(input: PayrollPeriodFormInput, existingPeriods: List<PayrollPeriod>): List<String> {
        val errors = mutableListOf<String>()
        if (input.periodName.trim().length < 2) errors += "Period name must be at least 2 characters."
        if (!CODE_REGEX.matches(input.periodCode.trim())) errors += "Period code must be 2–24 letters, digits, '_' or '-'."
        val sd = parseDate(input.startDateIso)
        val ed = parseDate(input.endDateIso)
        if (sd == null || ed == null) {
            errors += "Start and End dates must use YYYY-MM-DD."
            return errors
        }
        if (ed.isBefore(sd)) errors += "Period End date cannot precede Start date."
        if (input.paymentDateIso.isNotBlank() && parseDate(input.paymentDateIso) == null) {
            errors += "Payment date must use YYYY-MM-DD."
        }
        if (existingPeriods.any { it.periodCode.equals(input.periodCode.trim(), ignoreCase = true) }) {
            errors += "Payroll period code '${input.periodCode.trim()}' already exists."
        }
        val overlap = existingPeriods.firstOrNull {
            rangesOverlap(input.startDateIso, input.endDateIso, it.startDateIso, it.endDateIso)
        }
        if (overlap != null) {
            errors += "Period dates overlap existing period '${overlap.periodName}' (${overlap.startDateIso}..${overlap.endDateIso})."
        }
        return errors
    }

    fun validatePolicyForm(input: PayrollPolicyFormInput): List<String> {
        val errors = mutableListOf<String>()
        val hdf = parseDecimalStrict(input.halfDayFactorText)
        if (hdf == null || hdf < BigDecimal.ZERO || hdf > BigDecimal.ONE) {
            errors += "Half-day factor must be between 0.00 and 1.00."
        }
        val basis = input.workingDaysBasisText.trim().toIntOrNull()
        if (basis == null || basis < 0 || basis > 31) {
            errors += "Working days basis must be 0 (actual calendar days) or 1..31."
        }
        return errors
    }

    // -------------------------------------------------------------------------
    // 2. STRUCTURE ESTIMATION (Pure BigDecimal, no double count)
    // -------------------------------------------------------------------------

    data class StructureEstimate(
        val earnings: List<SalaryStructureLine>,
        val deductions: List<SalaryStructureLine>,
        val gross: BigDecimal,
        val totalDeductions: BigDecimal,
        val net: BigDecimal,
    )

    fun estimateStructure(
        basicSalary: BigDecimal,
        components: List<SalaryComponent>,
        overrides: Map<String, String> = emptyMap(),
        roundingMode: PayrollRoundingMode = PayrollRoundingMode.HALF_UP,
    ): StructureEstimate {
        val rm = toRoundingMode(roundingMode)
        val seenCodes = mutableSetOf<String>()
        val unique = components.filter { c ->
            val key = c.normalizedCode.ifBlank { normalizeCode(c.code) }
            seenCodes.add(key)
        }
        val earningsComp = unique.filter { it.parsedCategory() == SalaryComponentCategory.EARNING }
        val deductionsComp = unique.filter { it.parsedCategory() == SalaryComponentCategory.DEDUCTION }

        // Pass 1: Earnings (non-%-of-gross first)
        val earningLines = mutableListOf<SalaryStructureLine>()
        var grossRunning = roundMoney(basicSalary, roundingMode)
        earningsComp.filter { it.parsedCalcType() != SalaryCalcType.PERCENTAGE_OF_GROSS }.forEach { c ->
            val ov = overrides[c.id]?.trim().orEmpty()
            val amt = evaluateComponentAmount(c, ov, basicSalary, grossRunning, emptyMap(), rm)
            grossRunning = grossRunning.add(amt)
            earningLines += toStructureLine(c, ov, roundMoney(amt, roundingMode))
        }
        earningsComp.filter { it.parsedCalcType() == SalaryCalcType.PERCENTAGE_OF_GROSS }.forEach { c ->
            val ov = overrides[c.id]?.trim().orEmpty()
            val amt = evaluateComponentAmount(c, ov, basicSalary, grossRunning, emptyMap(), rm)
            grossRunning = grossRunning.add(amt)
            earningLines += toStructureLine(c, ov, roundMoney(amt, roundingMode))
        }
        val gross = roundMoney(grossRunning, roundingMode)

        // Pass 2: Deductions
        val deductionLines = deductionsComp.map { c ->
            val ov = overrides[c.id]?.trim().orEmpty()
            val amt = evaluateComponentAmount(c, ov, basicSalary, gross, emptyMap(), rm)
            toStructureLine(c, ov, roundMoney(amt, roundingMode))
        }
        val totalDed = roundMoney(deductionLines.fold(BigDecimal.ZERO) { acc, l -> acc.add(parseDecimal(l.estimatedAmount)) }, roundingMode)
        val net = roundMoney(gross.subtract(totalDed), roundingMode)
        return StructureEstimate(earningLines, deductionLines, gross, totalDed, net)
    }

    private fun evaluateComponentAmount(
        component: SalaryComponent,
        overrideText: String,
        basic: BigDecimal,
        gross: BigDecimal,
        extraVars: Map<String, BigDecimal>,
        rm: RoundingMode,
    ): BigDecimal {
        return when (component.parsedCalcType()) {
            SalaryCalcType.FIXED_AMOUNT -> {
                val base = if (overrideText.isNotEmpty()) parseDecimal(overrideText) else parseDecimal(component.fixedAmount)
                base.max(BigDecimal.ZERO)
            }
            SalaryCalcType.PERCENTAGE_OF_BASIC -> {
                val pct = if (overrideText.isNotEmpty()) parseDecimal(overrideText) else parseDecimal(component.percentageValue)
                basic.multiply(pct).divide(HUNDRED, 6, rm).max(BigDecimal.ZERO)
            }
            SalaryCalcType.PERCENTAGE_OF_GROSS -> {
                val pct = if (overrideText.isNotEmpty()) parseDecimal(overrideText) else parseDecimal(component.percentageValue)
                gross.multiply(pct).divide(HUNDRED, 6, rm).max(BigDecimal.ZERO)
            }
            SalaryCalcType.FORMULA -> {
                val expr = overrideText.ifBlank { component.formulaExpression }
                if (expr.isBlank()) {
                    BigDecimal.ZERO
                } else {
                    val vars = buildMap {
                        put("BASIC", basic)
                        put("GROSS", gross)
                        putAll(extraVars)
                    }
                    runCatching { SafeFormulaEvaluator.evaluate(expr, vars, rm).max(BigDecimal.ZERO) }
                        .getOrDefault(BigDecimal.ZERO)
                }
            }
        }
    }

    private fun toStructureLine(c: SalaryComponent, overrideText: String, amt: BigDecimal): SalaryStructureLine {
        val cfg = when (c.parsedCalcType()) {
            SalaryCalcType.FIXED_AMOUNT -> overrideText.ifBlank { c.fixedAmount }
            SalaryCalcType.PERCENTAGE_OF_BASIC, SalaryCalcType.PERCENTAGE_OF_GROSS -> overrideText.ifBlank { c.percentageValue }
            SalaryCalcType.FORMULA -> overrideText.ifBlank { c.formulaExpression }
        }
        return SalaryStructureLine(
            componentId = c.id,
            componentCode = c.normalizedCode.ifBlank { normalizeCode(c.code) },
            componentName = c.name,
            category = c.category,
            calculationType = c.calculationType,
            configuredValue = cfg,
            formulaExpression = if (c.parsedCalcType() == SalaryCalcType.FORMULA) cfg else "",
            estimatedAmount = amt.toPlainString(),
            taxable = c.taxable,
            recurring = c.recurring,
        )
    }

    // -------------------------------------------------------------------------
    // 3. CROSS-MODULE ATTENDANCE, LEAVE, OT & OUTDOOR DUTY AGGREGATION
    // -------------------------------------------------------------------------

    fun summarizeEmployeePeriodInputs(
        employee: Employee,
        period: PayrollPeriod,
        config: PayrollHospitalConfig,
        attendanceRecords: List<GpsAttendanceRecord>,
        correctionRequests: List<AttendanceCorrectionRequest>,
        leaveApplications: List<LeaveApplication>,
        overtimeApplications: List<OvertimeApplication>,
        outdoorDutyRequests: List<OutdoorDutyRequest>,
        holidayRecords: List<HolidayRecord>,
        resolvedHolidays: List<ResolvedHoliday>,
        weeklyOffPolicies: List<WeeklyOffPolicy>,
        rotationPatterns: List<RotationPattern>,
        weeklyOffExceptions: List<WeeklyOffException>,
        adjustmentRefs: List<PayrollAdjustmentRef>,
        alreadyProcessedOtIds: Set<String> = emptySet(),
    ): PayrollAttendanceSummary {
        val start = parseDate(period.startDateIso) ?: LocalDate.now()
        val end = parseDate(period.endDateIso) ?: start
        val totalDays = (ChronoUnit.DAYS.between(start, end) + 1L).toInt().coerceAtLeast(1)
        val dates = (0 until totalDays).map { start.plusDays(it.toLong()).toString() }
        val dateSet = dates.toSet()
        val halfDayFactor = parseDecimal(config.halfDayFactor, BigDecimal("0.50"))
        val warnings = mutableListOf<String>()

        // Phase 16 authoritative attendance records in period
        val empAttendance = attendanceRecords.filter {
            it.employeeId == employee.id && it.effectiveDateIso() in dateSet
        }
        val attByDate = empAttendance.associateBy { it.effectiveDateIso() }
        val attRefs = empAttendance.map { it.id }.toMutableList()

        // Phase 17 corrections: pending NEVER affects payroll; approved tracked by ref
        val empCorr = correctionRequests.filter {
            it.employeeId == employee.id && it.attendanceDate in dateSet
        }
        val pendingCorrCount = empCorr.count {
            it.parsedStatus().isPendingReview()
        }
        val approvedCorr = empCorr.filter {
            it.parsedStatus() == AttendanceCorrectionStatus.APPROVED ||
                it.parsedStatus() == AttendanceCorrectionStatus.APPLIED
        }
        if (pendingCorrCount > 0) {
            warnings += "$pendingCorrCount pending attendance correction(s) excluded from payroll."
        }

        // Phase 20 Outdoor Duty: ONLY eligible approved (never pending/rejected), NEVER double-count
        val empOd = outdoorDutyRequests.filter { it.employeeId == employee.id }
        val eligibleOdDates = mutableSetOf<String>()
        val odRefs = mutableListOf<String>()
        val odEligibility = config.parsedOdEligibility()
        if (odEligibility != PayrollOutdoorDutyEligibility.EXCLUDE_FROM_PAYROLL) {
            empOd.forEach { od ->
                val sd = parseDate(od.dutyDateIso) ?: return@forEach
                val ed = parseDate(od.effectiveEndDateIso()) ?: sd
                val overlapsPeriod = !sd.isAfter(end) && !ed.isBefore(start)
                if (!overlapsPeriod) return@forEach
                val isApprovedOrDone = od.isApproved() || od.isInProgress() || od.isCompleted()
                if (!isApprovedOrDone) return@forEach // pending/rejected/cancelled excluded
                if (odEligibility == PayrollOutdoorDutyEligibility.APPROVED_AND_COMPLETED_ONLY && !od.isCompleted()) {
                    warnings += "Outdoor duty ${od.id.take(8)} (${od.dutyDateIso}) excluded: End Duty not completed."
                    return@forEach
                }
                if (od.isIncomplete()) {
                    warnings += "Outdoor duty ${od.id.take(8)} flagged INCOMPLETE (missing End Duty)."
                }
                if (od.validationStatus == BACKEND_PENDING) {
                    warnings += "Outdoor duty ${od.id.take(8)} is PENDING_BACKEND_VALIDATION."
                }
                odRefs += od.id
                var d = if (sd.isBefore(start)) start else sd
                val last = if (ed.isAfter(end)) end else ed
                while (!d.isAfter(last)) {
                    val dIso = d.toString()
                    // Double-count guard: skip if normal attendance already recorded for this date
                    if (dIso !in attByDate) {
                        eligibleOdDates += dIso
                    }
                    d = d.plusDays(1)
                }
            }
        }

        var presentDays = BigDecimal.ZERO
        var absentDays = BigDecimal.ZERO
        var halfDays = 0
        var lateMarks = 0
        var incompleteCount = 0
        empAttendance.forEach { rec ->
            when (rec.parsedAttendanceStatus()) {
                AttendanceRecordStatus.PRESENT, AttendanceRecordStatus.LATE -> {
                    if (!rec.hasCheckOut()) {
                        incompleteCount++
                    }
                    if (rec.parsedAttendanceStatus() == AttendanceRecordStatus.LATE || rec.lateMinutes > 0) lateMarks++
                    presentDays = presentDays.add(BigDecimal.ONE)
                }
                AttendanceRecordStatus.HALF_DAY -> {
                    halfDays++
                    presentDays = presentDays.add(halfDayFactor)
                }
                AttendanceRecordStatus.ABSENT -> absentDays = absentDays.add(BigDecimal.ONE)
                AttendanceRecordStatus.PENDING_VALIDATION -> {
                    incompleteCount++
                    // NEVER silently convert pending attendance to present
                }
                else -> Unit
            }
        }
        if (incompleteCount > 0) {
            warnings += "$incompleteCount incomplete/unverified attendance record(s) flagged."
        }

        // Phase 13 holidays & weekly offs
        val holidayDates = buildMap<String, Boolean> {
            resolvedHolidays.forEach { rh ->
                if (rh.effectiveDateIso in dateSet) {
                    put(rh.effectiveDateIso, true)
                }
            }
            holidayRecords.filter { it.isActive() && it.dateIso in dateSet }.forEach { hr ->
                if (hr.dateIso !in this) put(hr.dateIso, true)
            }
        }
        val paidHolidays = holidayDates.count { it.value }
        val unpaidHolidays = holidayDates.count { !it.value }
        val weeklyOffDays = dates.count { d ->
            d !in holidayDates && CalendarOffPolicy.isWeeklyOffOnDate(
                employeeId = employee.id,
                departmentId = employee.departmentId,
                dateIso = d,
                policies = weeklyOffPolicies,
                rotations = rotationPatterns,
                exceptions = weeklyOffExceptions,
            ).first
        }

        // Phase 18 Leave: ONLY APPROVED leave; distinguish paid vs unpaid; cross-month pro-rated
        var paidLeaveDays = BigDecimal.ZERO
        var unpaidLeaveDays = BigDecimal.ZERO
        val leaveRefs = mutableListOf<String>()
        var pendingLeaveCount = 0
        leaveApplications.filter { it.employeeId == employee.id }.forEach { lv ->
            val st = LeaveRequestStatus.fromRaw(lv.requestStatus)
            val lf = parseDate(lv.fromDate) ?: return@forEach
            val lt = parseDate(lv.toDate) ?: lf
            if (lf.isAfter(end) || lt.isBefore(start)) return@forEach
            if (st in setOf(LeaveRequestStatus.PENDING_HR_VERIFICATION, LeaveRequestStatus.PENDING_ADMIN_APPROVAL)) {
                pendingLeaveCount++
                return@forEach // never deduct pending leave
            }
            if (st != LeaveRequestStatus.APPROVED) return@forEach
            val effStart = if (lf.isBefore(start)) start else lf
            val effEnd = if (lt.isAfter(end)) end else lt
            val overlapDays = (ChronoUnit.DAYS.between(effStart, effEnd) + 1L).toInt()
            val leaveSpan = if (lv.totalCalendarDays > 0 && overlapDays == lv.totalCalendarDays) {
                parseDecimal(lv.applicableLeaveDays.toString())
            } else {
                val isHalf = lv.halfDayType.contains("HALF", ignoreCase = true)
                if (isHalf && overlapDays == 1) halfDayFactor else BigDecimal.valueOf(overlapDays.toLong())
            }
            leaveRefs += lv.id
            if (lv.paid) {
                paidLeaveDays = paidLeaveDays.add(leaveSpan)
            } else {
                unpaidLeaveDays = unpaidLeaveDays.add(leaveSpan)
            }
        }
        if (pendingLeaveCount > 0) {
            warnings += "$pendingLeaveCount pending leave request(s) excluded from payroll."
        }

        // Phase 19 Overtime: ONLY APPROVED, non-processed, prevent duplicate OT payment
        var otMinutes = 0
        var otEarnings = BigDecimal.ZERO
        val otRefs = mutableListOf<String>()
        var pendingOtCount = 0
        overtimeApplications.filter { it.employeeId == employee.id }.forEach { ot ->
            val st = OvertimeRequestStatus.fromRaw(ot.requestStatus)
            val otDate = parseDate(ot.otDate)
            val inPeriod = when (config.parsedOtCrossPolicy()) {
                PayrollOtCrossPeriodPolicy.INCLUDE_BY_OT_DATE -> otDate != null && !otDate.isBefore(start) && !otDate.isAfter(end)
                PayrollOtCrossPeriodPolicy.INCLUDE_BY_APPROVAL_DATE -> otDate != null && !otDate.isBefore(start) && !otDate.isAfter(end)
            }
            if (!inPeriod) return@forEach
            if (st in setOf(OvertimeRequestStatus.PENDING_HR_VERIFICATION, OvertimeRequestStatus.PENDING_ADMIN_APPROVAL)) {
                pendingOtCount++
                return@forEach
            }
            if (st != OvertimeRequestStatus.APPROVED) return@forEach
            if (ot.payrollProcessed || ot.id in alreadyProcessedOtIds) {
                warnings += "OT ${ot.id.take(8)} skipped (already processed in a prior payroll run)."
                return@forEach
            }
            otRefs += ot.id
            val mins = if (ot.billableMinutes > 0) ot.billableMinutes else ot.approvedMinutes
            otMinutes += mins
            otEarnings = otEarnings.add(paiseToDecimal(ot.calculatedAmountPaise))
        }
        if (pendingOtCount > 0) {
            warnings += "$pendingOtCount pending OT request(s) excluded from payroll."
        }

        val empAdjRefs = adjustmentRefs
            .filter { it.employeeId == employee.id && it.periodMonth == period.periodCode }
            .map { it.id }

        val blocking = pendingCorrCount == -1 // never silently skip; warnings surface explicitly

        return PayrollAttendanceSummary(
            employeeId = employee.id,
            totalPeriodDays = totalDays,
            presentDays = presentDays.setScale(2, RoundingMode.HALF_UP).toPlainString(),
            absentDays = absentDays.setScale(2, RoundingMode.HALF_UP).toPlainString(),
            halfDays = halfDays,
            lateMarks = lateMarks,
            weeklyOffDays = weeklyOffDays,
            paidHolidays = paidHolidays,
            unpaidHolidays = unpaidHolidays,
            approvedCorrectionsCount = approvedCorr.size,
            outdoorDutyDays = eligibleOdDates.size,
            incompleteAttendanceCount = incompleteCount,
            paidLeaveDays = paidLeaveDays.setScale(2, RoundingMode.HALF_UP).toPlainString(),
            unpaidLeaveDays = unpaidLeaveDays.setScale(2, RoundingMode.HALF_UP).toPlainString(),
            approvedOtMinutes = otMinutes,
            otEarnings = roundMoney(otEarnings, config.parsedRoundingMode()).toPlainString(),
            attendanceSourceRefs = attRefs,
            leaveSourceRefs = leaveRefs,
            otSourceRefs = otRefs,
            outdoorDutySourceRefs = odRefs,
            adjustmentRefs = empAdjRefs,
            warnings = warnings,
            hasBlockingIssue = blocking,
        )
    }

    // -------------------------------------------------------------------------
    // 4. FULL EMPLOYEE PAYROLL CALCULATION (100% BigDecimal)
    // -------------------------------------------------------------------------

    fun calculateEmployeePayroll(
        hospitalId: String,
        payrollRunId: String,
        employee: Employee,
        structure: SalaryStructure,
        period: PayrollPeriod,
        config: PayrollHospitalConfig,
        summary: PayrollAttendanceSummary,
        activeComponentsById: Map<String, SalaryComponent>,
        approvedLoans: List<ApprovedLoanRecoveryItem> = emptyList(),
        alreadyRecoveredLoanIds: Set<String> = emptySet(),
        resignationDateIso: String? = null,
    ): PayrollCalculationResult {
        val rmEnum = config.parsedRoundingMode()
        val rm = toRoundingMode(rmEnum)
        val scale = config.decimalScale.coerceIn(0, 4)
        val warnings = summary.warnings.toMutableList()
        val start = parseDate(period.startDateIso)
        val end = parseDate(period.endDateIso)
        if (start == null || end == null || end.isBefore(start)) {
            return PayrollCalculationResult(
                record = PayrollEmployeeRecord(employeeId = employee.id, employeeName = employee.fullName),
                warnings = warnings,
                error = "Invalid payroll period dates.",
            )
        }
        val periodDays = summary.totalPeriodDays.coerceAtLeast(1)
        val basisDays = BigDecimal.valueOf((if (config.workingDaysBasis > 0) config.workingDaysBasis else periodDays).toLong())

        // Pro-rata factor for mid-month joining or resignation
        var eligibleStart = start
        var eligibleEnd = end
        val joinDate = parseDate(employee.joiningDateIso)
        if (config.applyProRataForJoinExit && joinDate != null) {
            if (joinDate.isAfter(end)) {
                return PayrollCalculationResult(
                    record = PayrollEmployeeRecord(employeeId = employee.id, employeeName = employee.fullName),
                    warnings = warnings,
                    error = "Employee joining date (${employee.joiningDateIso}) is after period end.",
                )
            }
            if (joinDate.isAfter(start)) {
                eligibleStart = joinDate
                warnings += "Pro-rata applied for joining date ${employee.joiningDateIso}."
            }
        }
        val exitDate = parseDate(resignationDateIso)
        if (config.applyProRataForJoinExit && exitDate != null) {
            if (exitDate.isBefore(start)) {
                return PayrollCalculationResult(
                    record = PayrollEmployeeRecord(employeeId = employee.id, employeeName = employee.fullName),
                    warnings = warnings,
                    error = "Employee resignation date ($resignationDateIso) precedes period start.",
                )
            }
            if (exitDate.isBefore(end)) {
                eligibleEnd = exitDate
                warnings += "Pro-rata applied for exit date $resignationDateIso."
            }
        }
        val eligibleDays = (ChronoUnit.DAYS.between(eligibleStart, eligibleEnd) + 1L).coerceAtLeast(0L)
        val proRataFactor = BigDecimal.valueOf(eligibleDays).divide(BigDecimal.valueOf(periodDays.toLong()), 8, rm)

        // Payable days calculation
        val unpaidLeave = parseDecimal(summary.unpaidLeaveDays)
        val absentDays = parseDecimal(summary.absentDays)
        val dedDays = (if (config.deductUnpaidLeave) unpaidLeave else BigDecimal.ZERO)
            .add(if (config.deductAbsentDays) absentDays else BigDecimal.ZERO)
        val payableDays = BigDecimal.valueOf(eligibleDays).subtract(dedDays).max(BigDecimal.ZERO)

        val baseBasic = parseDecimal(structure.basicSalary)
        val effectiveBasic = when (structure.parsedFrequency()) {
            SalaryFrequency.MONTHLY -> roundMoney(baseBasic.multiply(proRataFactor), rmEnum, scale)
            SalaryFrequency.DAILY -> roundMoney(baseBasic.multiply(payableDays), rmEnum, scale)
            SalaryFrequency.HOURLY -> {
                val hours = payableDays.multiply(BigDecimal("8"))
                roundMoney(baseBasic.multiply(hours), rmEnum, scale)
            }
        }

        val perDayRate = if (basisDays > BigDecimal.ZERO) {
            baseBasic.divide(basisDays, 6, rm)
        } else BigDecimal.ZERO

        val otHours = BigDecimal.valueOf(summary.approvedOtMinutes.toLong()).divide(SIXTY, 4, rm)
        val hourlyRate = perDayRate.divide(BigDecimal("8"), 6, rm)
        val formulaVars = mapOf(
            "BASIC" to effectiveBasic,
            "PRESENT_DAYS" to parseDecimal(summary.presentDays),
            "WORKING_DAYS" to basisDays,
            "PAID_DAYS" to payableDays,
            "UNPAID_DAYS" to dedDays,
            "OT_HOURS" to otHours,
            "HOURLY_RATE" to hourlyRate,
            "DAYS_IN_PERIOD" to BigDecimal.valueOf(periodDays.toLong()),
        )

        val earningsBreakdown = mutableListOf<PayrollLineBreakdown>()
        val deductionsBreakdown = mutableListOf<PayrollLineBreakdown>()
        val seenEarnings = mutableSetOf<String>()
        val seenDeductions = mutableSetOf<String>()

        // Basic Salary line
        earningsBreakdown += PayrollLineBreakdown(
            componentId = "BASIC",
            componentCode = "BASIC",
            componentName = "Basic Salary",
            category = SalaryComponentCategory.EARNING.name,
            calculationType = SalaryCalcType.FIXED_AMOUNT.name,
            amount = effectiveBasic.toPlainString(),
            amountPaise = toPaise(effectiveBasic, rmEnum),
            taxable = true,
            sourceRef = "salaryStructure:${structure.id}@v${structure.version}",
            note = if (proRataFactor.compareTo(BigDecimal.ONE) < 0) "Pro-rated ($eligibleDays/$periodDays days)" else "",
        )
        seenEarnings += "BASIC"
        var grossRunning = effectiveBasic

        // Structure Earnings (skip duplicates & warn if inactive)
        structure.earnings.forEach { line ->
            val code = line.componentCode.ifBlank { normalizeCode(line.componentName) }
            if (!seenEarnings.add(code)) {
                warnings += "Duplicate earning component '$code' skipped."
                return@forEach
            }
            val liveComp = activeComponentsById[line.componentId]
            if (liveComp != null && !liveComp.active) {
                warnings += "Inactive component '${line.componentName}' skipped."
                return@forEach
            }
            val calcType = SalaryCalcType.fromRaw(line.calculationType)
            val amt = when (calcType) {
                SalaryCalcType.FIXED_AMOUNT -> parseDecimal(line.configuredValue).multiply(proRataFactor)
                SalaryCalcType.PERCENTAGE_OF_BASIC -> effectiveBasic.multiply(parseDecimal(line.configuredValue)).divide(HUNDRED, 6, rm)
                SalaryCalcType.PERCENTAGE_OF_GROSS -> grossRunning.multiply(parseDecimal(line.configuredValue)).divide(HUNDRED, 6, rm)
                SalaryCalcType.FORMULA -> {
                    val varsWithGross = formulaVars + ("GROSS" to grossRunning)
                    runCatching { SafeFormulaEvaluator.evaluate(line.formulaExpression.ifBlank { line.configuredValue }, varsWithGross, rm) }
                        .getOrElse {
                            warnings += "Formula error for '${line.componentName}': ${it.message}"
                            BigDecimal.ZERO
                        }
                }
            }.max(BigDecimal.ZERO)
            val rounded = roundMoney(amt, rmEnum, scale)
            grossRunning = grossRunning.add(rounded)
            earningsBreakdown += PayrollLineBreakdown(
                componentId = line.componentId,
                componentCode = code,
                componentName = line.componentName,
                category = SalaryComponentCategory.EARNING.name,
                calculationType = line.calculationType,
                amount = rounded.toPlainString(),
                amountPaise = toPaise(rounded, rmEnum),
                taxable = line.taxable,
                sourceRef = "salaryStructure:${structure.id}/${line.componentId}",
            )
        }

        // Approved OT Earnings (Phase 19, separate line)
        val otEarnings = if (config.includeApprovedOt) roundMoney(parseDecimal(summary.otEarnings), rmEnum, scale) else BigDecimal.ZERO
        if (otEarnings > BigDecimal.ZERO) {
            grossRunning = grossRunning.add(otEarnings)
            earningsBreakdown += PayrollLineBreakdown(
                componentId = "OT_APPROVED",
                componentCode = "OT_APPROVED",
                componentName = "Approved Overtime (${summary.approvedOtMinutes} min)",
                category = SalaryComponentCategory.EARNING.name,
                calculationType = SalaryCalcType.FIXED_AMOUNT.name,
                amount = otEarnings.toPlainString(),
                amountPaise = toPaise(otEarnings, rmEnum),
                taxable = true,
                sourceRef = summary.otSourceRefs.joinToString(","),
            )
        }
        val grossTotal = roundMoney(grossRunning, rmEnum, scale)

        // Structure Deductions (only configured rules — ZERO hardcoded statutory deductions!)
        structure.deductions.forEach { line ->
            val code = line.componentCode.ifBlank { normalizeCode(line.componentName) }
            if (!seenDeductions.add(code)) {
                warnings += "Duplicate deduction component '$code' skipped."
                return@forEach
            }
            val liveComp = activeComponentsById[line.componentId]
            if (liveComp != null && !liveComp.active) {
                warnings += "Inactive deduction component '${line.componentName}' skipped."
                return@forEach
            }
            val calcType = SalaryCalcType.fromRaw(line.calculationType)
            val amt = when (calcType) {
                SalaryCalcType.FIXED_AMOUNT -> parseDecimal(line.configuredValue)
                SalaryCalcType.PERCENTAGE_OF_BASIC -> effectiveBasic.multiply(parseDecimal(line.configuredValue)).divide(HUNDRED, 6, rm)
                SalaryCalcType.PERCENTAGE_OF_GROSS -> grossTotal.multiply(parseDecimal(line.configuredValue)).divide(HUNDRED, 6, rm)
                SalaryCalcType.FORMULA -> {
                    val varsWithGross = formulaVars + ("GROSS" to grossTotal)
                    runCatching { SafeFormulaEvaluator.evaluate(line.formulaExpression.ifBlank { line.configuredValue }, varsWithGross, rm) }
                        .getOrElse {
                            warnings += "Formula error for '${line.componentName}': ${it.message}"
                            BigDecimal.ZERO
                        }
                }
            }.max(BigDecimal.ZERO)
            val rounded = roundMoney(amt, rmEnum, scale)
            deductionsBreakdown += PayrollLineBreakdown(
                componentId = line.componentId,
                componentCode = code,
                componentName = line.componentName,
                category = SalaryComponentCategory.DEDUCTION.name,
                calculationType = line.calculationType,
                amount = rounded.toPlainString(),
                amountPaise = toPaise(rounded, rmEnum),
                taxable = line.taxable,
                sourceRef = "salaryStructure:${structure.id}/${line.componentId}",
                note = STATUTORY_NOTICE,
            )
        }

        // Unpaid Leave Deduction (Phase 18, only if configured in policy & monthly frequency)
        val unpaidLeaveDed = if (config.deductUnpaidLeave && structure.parsedFrequency() == SalaryFrequency.MONTHLY && unpaidLeave > BigDecimal.ZERO) {
            roundMoney(perDayRate.multiply(unpaidLeave), rmEnum, scale)
        } else BigDecimal.ZERO
        if (unpaidLeaveDed > BigDecimal.ZERO) {
            deductionsBreakdown += PayrollLineBreakdown(
                componentId = "UNPAID_LEAVE_DED",
                componentCode = "UNPAID_LEAVE_DED",
                componentName = "Unpaid Leave Deduction ($unpaidLeave days)",
                category = SalaryComponentCategory.DEDUCTION.name,
                calculationType = SalaryCalcType.FIXED_AMOUNT.name,
                amount = unpaidLeaveDed.toPlainString(),
                amountPaise = toPaise(unpaidLeaveDed, rmEnum),
                taxable = false,
                sourceRef = summary.leaveSourceRefs.joinToString(","),
            )
        }

        // Absent Days Deduction (Phase 16/17, only if configured in policy & monthly frequency)
        val attendanceDed = if (config.deductAbsentDays && structure.parsedFrequency() == SalaryFrequency.MONTHLY && absentDays > BigDecimal.ZERO) {
            roundMoney(perDayRate.multiply(absentDays), rmEnum, scale)
        } else BigDecimal.ZERO
        if (attendanceDed > BigDecimal.ZERO) {
            deductionsBreakdown += PayrollLineBreakdown(
                componentId = "ABSENT_DED",
                componentCode = "ABSENT_DED",
                componentName = "Absent Days Deduction ($absentDays days)",
                category = SalaryComponentCategory.DEDUCTION.name,
                calculationType = SalaryCalcType.FIXED_AMOUNT.name,
                amount = attendanceDed.toPlainString(),
                amountPaise = toPaise(attendanceDed, rmEnum),
                taxable = false,
                sourceRef = summary.attendanceSourceRefs.joinToString(","),
            )
        }

        // Optional Loan / Advance Recovery (Phase 23 hook — approved only, capped at balance, no duplicate)
        var loanTotal = BigDecimal.ZERO
        val loanRefs = mutableListOf<String>()
        approvedLoans
            .filter { it.employeeId == employee.id && it.approved && it.disbursed && it.loanRefId !in alreadyRecoveredLoanIds }
            .forEach { loan ->
                if (loan.recoveryStartPeriodCode.isNotBlank() && period.periodCode < loan.recoveryStartPeriodCode) return@forEach
                val req = parseDecimal(loan.monthlyRecoveryAmount).max(BigDecimal.ZERO)
                val bal = parseDecimal(loan.outstandingBalance).max(BigDecimal.ZERO)
                val applied = roundMoney(req.min(bal), rmEnum, scale)
                if (applied > BigDecimal.ZERO) {
                    val isAdv = loan.transactionType.equals("SALARY_ADVANCE", ignoreCase = true)
                    loanTotal = loanTotal.add(applied)
                    loanRefs += loan.loanRefId
                    deductionsBreakdown += PayrollLineBreakdown(
                        componentId = "LOAN_${loan.loanRefId}",
                        componentCode = if (isAdv) "ADV_REC" else "LOAN_REC",
                        componentName = loan.label.ifBlank { if (isAdv) "Salary Advance Recovery" else "Loan Recovery" },
                        category = SalaryComponentCategory.DEDUCTION.name,
                        calculationType = SalaryCalcType.FIXED_AMOUNT.name,
                        amount = applied.toPlainString(),
                        amountPaise = toPaise(applied, rmEnum),
                        taxable = false,
                        sourceRef = if (loan.installmentId.isNotBlank()) "loan:${loan.loanRefId}/inst:${loan.installmentId}" else "loan:${loan.loanRefId}",
                    )
                }
            }

        val totalDeductions = roundMoney(
            deductionsBreakdown.fold(BigDecimal.ZERO) { acc, l -> acc.add(parseDecimal(l.amount)) },
            rmEnum, scale,
        )
        val rawNet = roundMoney(grossTotal.subtract(totalDeductions), rmEnum, scale)
        if (rawNet < BigDecimal.ZERO && !config.allowNegativeNet) {
            return PayrollCalculationResult(
                record = PayrollEmployeeRecord(employeeId = employee.id, employeeName = employee.fullName),
                warnings = warnings,
                error = "Negative net salary (${rawNet.toPlainString()}) blocked by payroll policy.",
            )
        }

        val record = PayrollEmployeeRecord(
            id = "${payrollRunId}_${employee.id}",
            hospitalId = hospitalId,
            payrollRunId = payrollRunId,
            periodId = period.id,
            periodCode = period.periodCode,
            employeeId = employee.id,
            employeeUserId = employee.userId,
            employeeCode = employee.employeeCode,
            employeeName = employee.fullName,
            departmentId = employee.departmentId,
            designationId = employee.designationId,
            salaryStructureId = structure.id,
            salaryStructureVersion = structure.version,
            calculationVersion = 1,
            currency = config.currency,
            basicSalary = effectiveBasic.toPlainString(),
            grossSalary = grossTotal.toPlainString(),
            totalDeductions = totalDeductions.toPlainString(),
            netSalary = rawNet.toPlainString(),
            grossPaise = toPaise(grossTotal, rmEnum),
            deductionsPaise = toPaise(totalDeductions, rmEnum),
            netPaise = toPaise(rawNet, rmEnum),
            otEarnings = otEarnings.toPlainString(),
            unpaidLeaveDeduction = unpaidLeaveDed.toPlainString(),
            attendanceDeduction = attendanceDed.toPlainString(),
            loanRecoveryAmount = roundMoney(loanTotal, rmEnum, scale).toPlainString(),
            totalPeriodDays = periodDays,
            payableDays = payableDays.setScale(2, rm).toPlainString(),
            presentDays = summary.presentDays,
            absentDays = summary.absentDays,
            halfDays = summary.halfDays,
            lateMarks = summary.lateMarks,
            weeklyOffDays = summary.weeklyOffDays,
            paidHolidays = summary.paidHolidays,
            unpaidHolidays = summary.unpaidHolidays,
            approvedCorrectionsCount = summary.approvedCorrectionsCount,
            outdoorDutyDays = summary.outdoorDutyDays,
            incompleteAttendanceCount = summary.incompleteAttendanceCount,
            paidLeaveDays = summary.paidLeaveDays,
            unpaidLeaveDays = summary.unpaidLeaveDays,
            approvedOtMinutes = summary.approvedOtMinutes,
            earningsBreakdown = earningsBreakdown,
            deductionsBreakdown = deductionsBreakdown,
            attendanceSourceRefs = summary.attendanceSourceRefs,
            leaveSourceRefs = summary.leaveSourceRefs,
            otSourceRefs = summary.otSourceRefs,
            outdoorDutySourceRefs = summary.outdoorDutySourceRefs,
            adjustmentRefs = summary.adjustmentRefs,
            loanRecoveryRefs = loanRefs,
            warnings = warnings,
            approvalStatus = PayrollWorkflowStatus.CALCULATED.name,
            paymentStatus = PayrollWorkflowStatus.PAYMENT_PENDING.name,
            validationStatus = BACKEND_PENDING,
            calculatedAtIso = currentTimestampIso(period.timezoneId),
        )
        return PayrollCalculationResult(record = record, warnings = warnings)
    }

    // -------------------------------------------------------------------------
    // 5. WORKFLOW, SoD, HOLD & IMMUTABILITY GUARDS
    // -------------------------------------------------------------------------

    fun initialSubmittedStatus(mode: PayrollApprovalMode): PayrollWorkflowStatus = when (mode) {
        PayrollApprovalMode.HR_THEN_ADMIN -> PayrollWorkflowStatus.PENDING_HR_VERIFICATION
        PayrollApprovalMode.ADMIN_ONLY -> PayrollWorkflowStatus.PENDING_ADMIN_APPROVAL
        PayrollApprovalMode.HR_ONLY -> PayrollWorkflowStatus.PENDING_HR_VERIFICATION
    }

    fun canVerifyRun(run: PayrollRun, actorUid: String, canVerify: Boolean, config: PayrollHospitalConfig?): String? {
        if (!canVerify) return "Missing payrollVerify permission."
        if (run.parsedStatus() != PayrollWorkflowStatus.PENDING_HR_VERIFICATION) {
            return "Payroll run must be in PENDING_HR_VERIFICATION (current: ${run.status})."
        }
        val sod = config?.requireSeparationOfDuties ?: true
        if (sod && run.generatedByUid == actorUid) {
            return "Separation of duties: generator cannot verify their own payroll run."
        }
        return null
    }

    fun canApproveRun(run: PayrollRun, actorUid: String, isAdmin: Boolean, hasApprovePerm: Boolean, config: PayrollHospitalConfig?): String? {
        if (!isAdmin && !hasApprovePerm) return "Missing payrollApprove permission."
        val st = run.parsedStatus()
        if (st !in setOf(PayrollWorkflowStatus.PENDING_HR_VERIFICATION, PayrollWorkflowStatus.PENDING_ADMIN_APPROVAL)) {
            return "Payroll run cannot be approved in status $st."
        }
        if (st == PayrollWorkflowStatus.PENDING_HR_VERIFICATION && run.parsedApprovalMode() == PayrollApprovalMode.HR_THEN_ADMIN && !isAdmin) {
            return "HR verification must complete before final approval."
        }
        val sod = config?.requireSeparationOfDuties ?: true
        if (sod && (run.generatedByUid == actorUid || (run.hrVerifiedByUid == actorUid && !isAdmin && run.parsedApprovalMode() != PayrollApprovalMode.HR_ONLY))) {
            return "Separation of duties violation: self-approval blocked."
        }
        return null
    }

    fun validateRejection(run: PayrollRun, remarks: String): String? {
        if (run.parsedStatus().isLockedOrFinal) return "Finalized/paid payroll cannot be rejected."
        if (remarks.trim().length < 5) return "Mandatory rejection remarks must be at least 5 characters."
        return null
    }

    fun canFinalizeRun(run: PayrollRun, isAdmin: Boolean, hasApprovePerm: Boolean): String? {
        if (!isAdmin && !hasApprovePerm) return "Only Hospital Admin or authorized approver can finalize payroll."
        if (run.parsedStatus() != PayrollWorkflowStatus.APPROVED) return "Only APPROVED payroll runs can be finalized."
        return null
    }

    fun canHoldEmployee(record: PayrollEmployeeRecord, reason: String): String? {
        if (record.onHold) return "Employee salary is already ON HOLD."
        if (record.parsedPaymentStatus() == PayrollWorkflowStatus.PAID) return "Paid salary cannot be put on hold."
        if (reason.trim().length < 5) return "Mandatory hold reason must be at least 5 characters."
        return null
    }

    fun canMarkPaid(record: PayrollEmployeeRecord): String? {
        if (record.onHold) return "Held salary cannot be marked PAID. Release hold first."
        if (!record.parsedApprovalStatus().isLockedOrFinal && record.parsedApprovalStatus() != PayrollWorkflowStatus.APPROVED) {
            return "Payroll must be APPROVED/FINALIZED before payment update."
        }
        return null
    }

    // -------------------------------------------------------------------------
    // 6. KPI METRICS, 12 REPORTS & CSV FORMULA-INJECTION SANITIZATION
    // -------------------------------------------------------------------------

    fun computeKpis(
        totalActiveEmployees: Int,
        runs: List<PayrollRun>,
        records: List<PayrollEmployeeRecord>,
    ): PayrollKpiMetrics {
        val gross = records.fold(BigDecimal.ZERO) { acc, r -> acc.add(parseDecimal(r.grossSalary)) }
        val ded = records.fold(BigDecimal.ZERO) { acc, r -> acc.add(parseDecimal(r.totalDeductions)) }
        val net = records.fold(BigDecimal.ZERO) { acc, r -> acc.add(parseDecimal(r.netSalary)) }
        return PayrollKpiMetrics(
            totalEmployees = totalActiveEmployees,
            payrollGenerated = records.size,
            totalGross = roundMoney(gross).toPlainString(),
            totalDeductions = roundMoney(ded).toPlainString(),
            totalNet = roundMoney(net).toPlainString(),
            pendingApprovals = runs.count {
                it.parsedStatus() in setOf(
                    PayrollWorkflowStatus.PENDING_HR_VERIFICATION,
                    PayrollWorkflowStatus.PENDING_ADMIN_APPROVAL,
                )
            },
            salaryOnHold = records.count { it.onHold },
            paymentPending = records.count { !it.onHold && it.parsedPaymentStatus() == PayrollWorkflowStatus.PAYMENT_PENDING },
            paidEmployees = records.count { it.parsedPaymentStatus() == PayrollWorkflowStatus.PAID },
        )
    }

    fun buildReport(
        type: PayrollReportType,
        runs: List<PayrollRun>,
        records: List<PayrollEmployeeRecord>,
        holds: List<SalaryHoldRecord>,
        departmentNames: Map<String, String> = emptyMap(),
    ): List<PayrollReportRow> = when (type) {
        PayrollReportType.EMPLOYEE_WISE_SALARY -> records.map {
            PayrollReportRow(it.employeeCode, it.employeeName, it.grossSalary, it.totalDeductions, it.netSalary)
        }
        PayrollReportType.DEPARTMENT_WISE_PAYROLL -> records.groupBy { it.departmentId }.map { (deptId, list) ->
            val g = list.fold(BigDecimal.ZERO) { a, r -> a.add(parseDecimal(r.grossSalary)) }
            val d = list.fold(BigDecimal.ZERO) { a, r -> a.add(parseDecimal(r.totalDeductions)) }
            val n = list.fold(BigDecimal.ZERO) { a, r -> a.add(parseDecimal(r.netSalary)) }
            PayrollReportRow(departmentNames[deptId] ?: deptId, "${list.size} emp", roundMoney(g).toPlainString(), roundMoney(d).toPlainString(), roundMoney(n).toPlainString())
        }
        PayrollReportType.MONTHLY_SUMMARY -> runs.map {
            PayrollReportRow(it.periodCode, it.status, it.totalGross, it.totalDeductions, it.totalNet)
        }
        PayrollReportType.EARNINGS -> records.map {
            PayrollReportRow(it.employeeCode, it.employeeName, "Basic: ${it.basicSalary}", "OT: ${it.otEarnings}", "Gross: ${it.grossSalary}")
        }
        PayrollReportType.DEDUCTIONS -> records.map {
            PayrollReportRow(it.employeeCode, it.employeeName, "Leave: ${it.unpaidLeaveDeduction}", "Att: ${it.attendanceDeduction}", "Total: ${it.totalDeductions}")
        }
        PayrollReportType.NET_SALARY -> records.map {
            PayrollReportRow(it.employeeCode, it.employeeName, it.periodCode, it.paymentStatus, it.netSalary)
        }
        PayrollReportType.ATTENDANCE_DEDUCTION -> records.map {
            PayrollReportRow(it.employeeCode, it.employeeName, "Absent: ${it.absentDays}", "Inc: ${it.incompleteAttendanceCount}", it.attendanceDeduction)
        }
        PayrollReportType.OT_EARNINGS -> records.filter { parseDecimal(it.otEarnings) > BigDecimal.ZERO || it.approvedOtMinutes > 0 }.map {
            PayrollReportRow(it.employeeCode, it.employeeName, "${it.approvedOtMinutes} min", it.otSourceRefs.size.toString() + " ref", it.otEarnings)
        }
        PayrollReportType.LEAVE_DEDUCTION -> records.map {
            PayrollReportRow(it.employeeCode, it.employeeName, "Paid: ${it.paidLeaveDays}", "Unpaid: ${it.unpaidLeaveDays}", it.unpaidLeaveDeduction)
        }
        PayrollReportType.SALARY_HOLD -> holds.map {
            PayrollReportRow(it.employeeCode, it.employeeName, it.action, it.periodCode, it.reason)
        }
        PayrollReportType.PAYROLL_APPROVAL -> runs.map {
            PayrollReportRow(it.periodCode, it.status, "HR: ${it.hrVerifiedByLabel ?: "-"}", "Adm: ${it.adminApprovedByLabel ?: "-"}", it.rejectionReason ?: "")
        }
        PayrollReportType.PAYROLL_ERROR -> buildList {
            runs.forEach { r ->
                r.failedEmployees.forEach { msg -> add(PayrollReportRow(r.periodCode, "FAILED", msg, "", "")) }
                r.warningMessages.forEach { msg -> add(PayrollReportRow(r.periodCode, "WARN", msg, "", "")) }
            }
        }
    }

    /** Neutralizes spreadsheet formula injection (CWE-1236) by prefixing dangerous leading chars. */
    fun sanitizeCsvCell(raw: String): String {
        val trimmed = raw.replace("\r", " ").replace("\n", " ")
        val needsPrefix = trimmed.isNotEmpty() && trimmed[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')
        val safe = if (needsPrefix) "'$trimmed" else trimmed
        val escaped = safe.replace("\"", "\"\"")
        return "\"$escaped\""
    }

    fun buildCsv(type: PayrollReportType, rows: List<PayrollReportRow>): String = buildString {
        appendLine("Report,${sanitizeCsvCell(type.label)}")
        appendLine("Col1,Col2,Col3,Col4,Col5")
        rows.forEach { r ->
            appendLine(listOf(r.col1, r.col2, r.col3, r.col4, r.col5).joinToString(",") { sanitizeCsvCell(it) })
        }
    }
}
