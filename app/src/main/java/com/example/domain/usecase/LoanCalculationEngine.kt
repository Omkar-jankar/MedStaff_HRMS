package com.example.domain.usecase

import com.example.models.ApprovedLoanRecoveryItem
import com.example.models.Employee
import com.example.models.LoanAccount
import com.example.models.LoanAccountingSummary
import com.example.models.LoanAllocationResult
import com.example.models.LoanApplication
import com.example.models.LoanCalculationSummary
import com.example.models.LoanClosureStatus
import com.example.models.LoanConstants
import com.example.models.LoanDisbursementStatus
import com.example.models.LoanEligibilityResult
import com.example.models.LoanInstallment
import com.example.models.LoanInstallmentStatus
import com.example.models.LoanInterestMethod
import com.example.models.LoanPolicy
import com.example.models.LoanRepaymentPriority
import com.example.models.LoanTransactionType
import com.example.models.PayrollRoundingMode
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * Pure JVM, BigDecimal-only financial calculation engine for Employee Loans & Salary Advances.
 * Zero Float or Double arithmetic. Documented decimal-safe reducing balance EMI calculation.
 * Never mutates finalized payroll or silently rewrites past installments.
 */
object LoanCalculationEngine {

    private val MC = MathContext(20, RoundingMode.HALF_UP)
    private val ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
    private val HUNDRED = BigDecimal("100")
    private val TWELVE = BigDecimal("12")

    fun parseDecimal(raw: String?): BigDecimal {
        if (raw.isNullOrBlank()) return BigDecimal.ZERO
        return try {
            BigDecimal(raw.trim().replace(",", ""))
        } catch (_: NumberFormatException) {
            BigDecimal.ZERO
        }
    }

    fun toJavaRounding(mode: PayrollRoundingMode): RoundingMode = when (mode) {
        PayrollRoundingMode.HALF_UP -> RoundingMode.HALF_UP
        PayrollRoundingMode.HALF_EVEN -> RoundingMode.HALF_EVEN
        PayrollRoundingMode.DOWN -> RoundingMode.DOWN
        PayrollRoundingMode.UP -> RoundingMode.UP
    }

    fun money(value: BigDecimal, mode: RoundingMode = RoundingMode.HALF_UP): BigDecimal =
        value.setScale(2, mode)

    fun formatMoney(value: BigDecimal, mode: RoundingMode = RoundingMode.HALF_UP): String =
        money(value, mode).toPlainString()

    /**
     * Exact month-end & leap-year safe due date resolver.
     * E.g. dueDay=31 in 2024-02 -> 2024-02-29; in 2025-02 -> 2025-02-28.
     */
    fun resolveDueDate(period: YearMonth, dueDayOfMonth: Int): LocalDate {
        val clampedDay = dueDayOfMonth.coerceIn(1, 31)
        return period.atDay(minOf(clampedDay, period.lengthOfMonth()))
    }

    fun parsePeriodMonth(raw: String?): YearMonth? {
        if (raw.isNullOrBlank()) return null
        return try {
            YearMonth.parse(raw.trim())
        } catch (_: Exception) {
            null
        }
    }

    fun buildPolicySnapshot(policy: LoanPolicy): Map<String, String> = mapOf(
        "policyId" to policy.id,
        "policyCode" to policy.policyCode,
        "policyName" to policy.policyName,
        "policyVersion" to policy.version.toString(),
        "transactionType" to policy.transactionType,
        "interestEnabled" to policy.interestEnabled.toString(),
        "interestMethod" to policy.interestMethod,
        "annualInterestRate" to policy.annualInterestRate,
        "processingFeeAmount" to policy.processingFeeAmount,
        "maxMonthlyRecoveryAmount" to policy.maxMonthlyRecoveryAmount,
        "repaymentPriority" to policy.repaymentPriority,
        "roundingMode" to policy.roundingMode,
        "approvalMode" to policy.approvalMode,
        "earlyRepaymentAllowed" to policy.earlyRepaymentAllowed.toString(),
        "partialRepaymentAllowed" to policy.partialRepaymentAllowed.toString(),
        "allowPartialDisbursement" to policy.allowPartialDisbursement.toString(),
        "allowAdvanceCredit" to policy.allowAdvanceCredit.toString(),
        "recoveryStartAfterDisbursementOnly" to policy.recoveryStartAfterDisbursementOnly.toString(),
        "calculationVersion" to LoanConstants.CALCULATION_VERSION,
    )

    /**
     * Calculates principal, interest, processing fee, total payable, monthly installment,
     * and complete month-end-safe repayment schedule using BigDecimal only.
     *
     * Reducing Balance EMI formula (decimal-safe):
     *   r = (annualRate / 100) / 12   (computed at scale 20)
     *   pow = (1 + r)^n               (exact iterative BigDecimal exponentiation)
     *   EMI = P * r * pow / (pow - 1)
     * Final installment absorbs rounding delta so SUM(principal) == P exactly and balance >= 0.
     */
    fun calculateLoanAndSchedule(
        principalRaw: String,
        installments: Int,
        interestEnabled: Boolean,
        interestMethod: LoanInterestMethod,
        annualRateRaw: String,
        processingFeeRaw: String,
        roundingMode: PayrollRoundingMode,
        firstRecoveryMonth: YearMonth,
        dueDayOfMonth: Int,
        hospitalId: String = "",
        loanId: String = "",
        employeeId: String = "",
        employeeUserId: String = "",
        transactionType: LoanTransactionType = LoanTransactionType.LOAN,
    ): LoanCalculationSummary {
        val rm = toJavaRounding(roundingMode)
        val principal = money(parseDecimal(principalRaw), rm)
        require(principal > BigDecimal.ZERO) { "Principal amount must be positive." }
        require(installments >= 1) { "Installment count must be at least 1." }
        val fee = money(parseDecimal(processingFeeRaw).max(BigDecimal.ZERO), rm)
        val annualRate = parseDecimal(annualRateRaw).max(BigDecimal.ZERO)
        val effectiveMethod = if (!interestEnabled || annualRate.compareTo(BigDecimal.ZERO) == 0) {
            LoanInterestMethod.NO_INTEREST
        } else {
            interestMethod
        }

        val n = BigDecimal.valueOf(installments.toLong())
        val schedule = mutableListOf<LoanInstallment>()
        var totalInterest = ZERO
        var displayInstallment = ZERO

        when (effectiveMethod) {
            LoanInterestMethod.NO_INTEREST -> {
                val basePrincipal = principal.divide(n, 2, rm)
                var remainingP = principal
                for (i in 1..installments) {
                    val pPart = if (i == installments) remainingP else basePrincipal.min(remainingP)
                    remainingP = remainingP.subtract(pPart).max(BigDecimal.ZERO)
                    val ym = firstRecoveryMonth.plusMonths((i - 1).toLong())
                    val due = resolveDueDate(ym, dueDayOfMonth)
                    schedule += LoanInstallment(
                        id = if (loanId.isNotBlank()) "${loanId}_inst_$i" else "inst_$i",
                        hospitalId = hospitalId,
                        loanId = loanId,
                        employeeId = employeeId,
                        employeeUserId = employeeUserId,
                        transactionType = transactionType.name,
                        installmentNumber = i,
                        periodCode = ym.toString(),
                        dueDateIso = due.toString(),
                        principalAmount = formatMoney(pPart, rm),
                        interestAmount = "0.00",
                        totalInstallmentAmount = formatMoney(pPart, rm),
                        paidPrincipalAmount = "0.00",
                        paidInterestAmount = "0.00",
                        paidAmount = "0.00",
                        remainingAmount = formatMoney(pPart, rm),
                        status = LoanInstallmentStatus.UPCOMING.name,
                    )
                }
                displayInstallment = schedule.first().let { parseDecimal(it.totalInstallmentAmount) }
            }

            LoanInterestMethod.FLAT_INTEREST -> {
                // Total Flat Interest = P * (annualRate / 100) * (n / 12)
                val interestExact = principal
                    .multiply(annualRate, MC)
                    .divide(HUNDRED, MC)
                    .multiply(n, MC)
                    .divide(TWELVE, MC)
                totalInterest = money(interestExact, rm)

                val baseP = principal.divide(n, 2, rm)
                val baseI = totalInterest.divide(n, 2, rm)
                var remP = principal
                var remI = totalInterest
                for (i in 1..installments) {
                    val pPart = if (i == installments) remP else baseP.min(remP)
                    val iPart = if (i == installments) remI else baseI.min(remI)
                    remP = remP.subtract(pPart).max(BigDecimal.ZERO)
                    remI = remI.subtract(iPart).max(BigDecimal.ZERO)
                    val instTotal = pPart.add(iPart)
                    val ym = firstRecoveryMonth.plusMonths((i - 1).toLong())
                    val due = resolveDueDate(ym, dueDayOfMonth)
                    schedule += LoanInstallment(
                        id = if (loanId.isNotBlank()) "${loanId}_inst_$i" else "inst_$i",
                        hospitalId = hospitalId,
                        loanId = loanId,
                        employeeId = employeeId,
                        employeeUserId = employeeUserId,
                        transactionType = transactionType.name,
                        installmentNumber = i,
                        periodCode = ym.toString(),
                        dueDateIso = due.toString(),
                        principalAmount = formatMoney(pPart, rm),
                        interestAmount = formatMoney(iPart, rm),
                        totalInstallmentAmount = formatMoney(instTotal, rm),
                        paidPrincipalAmount = "0.00",
                        paidInterestAmount = "0.00",
                        paidAmount = "0.00",
                        remainingAmount = formatMoney(instTotal, rm),
                        status = LoanInstallmentStatus.UPCOMING.name,
                    )
                }
                displayInstallment = schedule.first().let { parseDecimal(it.totalInstallmentAmount) }
            }

            LoanInterestMethod.REDUCING_BALANCE -> {
                val monthlyRate = annualRate.divide(HUNDRED, MC).divide(TWELVE, MC)
                val onePlusR = BigDecimal.ONE.add(monthlyRate, MC)
                val pow = onePlusR.pow(installments, MC)
                val denominator = pow.subtract(BigDecimal.ONE, MC)
                val emiExact = if (denominator.compareTo(BigDecimal.ZERO) == 0) {
                    principal.divide(n, MC)
                } else {
                    principal.multiply(monthlyRate, MC).multiply(pow, MC).divide(denominator, MC)
                }
                val emi = money(emiExact, rm)
                var remP = principal
                var accI = ZERO
                for (i in 1..installments) {
                    val iPart = money(remP.multiply(monthlyRate, MC), rm)
                    val pPart = if (i == installments) {
                        remP
                    } else {
                        emi.subtract(iPart).max(BigDecimal.ZERO).min(remP)
                    }
                    remP = remP.subtract(pPart).max(BigDecimal.ZERO)
                    accI = accI.add(iPart)
                    val instTotal = pPart.add(iPart)
                    val ym = firstRecoveryMonth.plusMonths((i - 1).toLong())
                    val due = resolveDueDate(ym, dueDayOfMonth)
                    schedule += LoanInstallment(
                        id = if (loanId.isNotBlank()) "${loanId}_inst_$i" else "inst_$i",
                        hospitalId = hospitalId,
                        loanId = loanId,
                        employeeId = employeeId,
                        employeeUserId = employeeUserId,
                        transactionType = transactionType.name,
                        installmentNumber = i,
                        periodCode = ym.toString(),
                        dueDateIso = due.toString(),
                        principalAmount = formatMoney(pPart, rm),
                        interestAmount = formatMoney(iPart, rm),
                        totalInstallmentAmount = formatMoney(instTotal, rm),
                        paidPrincipalAmount = "0.00",
                        paidInterestAmount = "0.00",
                        paidAmount = "0.00",
                        remainingAmount = formatMoney(instTotal, rm),
                        status = LoanInstallmentStatus.UPCOMING.name,
                    )
                }
                totalInterest = money(accI, rm)
                displayInstallment = emi
            }
        }

        val totalPayable = money(principal.add(totalInterest).add(fee), rm)
        return LoanCalculationSummary(
            principal = formatMoney(principal, rm),
            interestAmount = formatMoney(totalInterest, rm),
            processingFee = formatMoney(fee, rm),
            totalPayable = formatMoney(totalPayable, rm),
            installmentAmount = formatMoney(displayInstallment, rm),
            calculationVersion = LoanConstants.CALCULATION_VERSION,
            schedule = schedule,
        )
    }

    /**
     * Validates employee eligibility against a versioned hospital Loan/Advance policy.
     */
    fun evaluateEligibility(
        employee: Employee,
        policy: LoanPolicy,
        requestedAmountRaw: String,
        requestedInstallments: Int,
        basicSalaryRaw: String,
        existingAccounts: List<LoanAccount>,
        existingApplications: List<LoanApplication>,
        asOfDate: LocalDate = LocalDate.now(),
    ): LoanEligibilityResult {
        val reasons = mutableListOf<String>()
        val requested = parseDecimal(requestedAmountRaw)
        val basic = parseDecimal(basicSalaryRaw).max(BigDecimal.ZERO)

        val sameTypeActiveAccounts = existingAccounts.filter {
            it.employeeId == employee.id &&
                it.transactionType == policy.transactionType &&
                it.parsedClosureStatus() == LoanClosureStatus.OPEN &&
                parseDecimal(it.totalOutstanding) > BigDecimal.ZERO
        }
        val existingOutstanding = sameTypeActiveAccounts.fold(BigDecimal.ZERO) { a, l ->
            a.add(parseDecimal(l.totalOutstanding))
        }
        val existingMonthlyRecovery = sameTypeActiveAccounts.fold(BigDecimal.ZERO) { a, l ->
            a.add(parseDecimal(l.monthlyInstallmentAmount))
        }

        if (!employee.isRecordActive()) {
            reasons += "Employee must be ACTIVE to apply."
        }
        if (!policy.active || !policy.enabled) {
            reasons += "Selected policy is disabled or inactive."
        }
        if (policy.effectiveFromIso.isNotBlank()) {
            runCatching { LocalDate.parse(policy.effectiveFromIso) }.getOrNull()?.let { from ->
                if (asOfDate.isBefore(from)) reasons += "Policy is not yet effective (starts $from)."
            }
        }
        if (policy.effectiveToIso.isNotBlank()) {
            runCatching { LocalDate.parse(policy.effectiveToIso) }.getOrNull()?.let { to ->
                if (asOfDate.isAfter(to)) reasons += "Policy has expired (ended $to)."
            }
        }
        if (policy.applicableDepartmentIds.isNotEmpty() && employee.departmentId !in policy.applicableDepartmentIds) {
            reasons += "Employee department is not eligible under this policy."
        }
        if (policy.applicableDesignationIds.isNotEmpty() && employee.designationId !in policy.applicableDesignationIds) {
            reasons += "Employee designation is not eligible under this policy."
        }
        val empType = employee.employmentType.orEmpty().trim()
        if (policy.applicableEmploymentTypes.isNotEmpty() && empType.isNotBlank() &&
            policy.applicableEmploymentTypes.none { it.equals(empType, ignoreCase = true) }
        ) {
            reasons += "Employment type ($empType) is not eligible under this policy."
        }
        if (policy.minEmploymentMonths > 0) {
            val joinDate = runCatching { LocalDate.parse(employee.joiningDateIso) }.getOrNull()
            if (joinDate == null) {
                reasons += "Employee joining date missing; cannot verify minimum tenure (${policy.minEmploymentMonths} months)."
            } else {
                val months = ChronoUnit.MONTHS.between(joinDate, asOfDate)
                if (months < policy.minEmploymentMonths) {
                    reasons += "Minimum employment duration of ${policy.minEmploymentMonths} months required (current: $months)."
                }
            }
        }
        val minSalary = parseDecimal(policy.minSalaryAmount)
        if (minSalary > BigDecimal.ZERO && basic < minSalary) {
            reasons += "Basic salary (${formatMoney(basic)}) is below minimum required (${formatMoney(minSalary)})."
        }
        if (!policy.allowDuplicateActiveApplications) {
            val hasOpenApp = existingApplications.any {
                it.employeeId == employee.id &&
                    it.transactionType == policy.transactionType &&
                    it.parsedStatus().isOpen
            }
            if (hasOpenApp) {
                reasons += "An active ${policy.parsedType().label} application already exists."
            }
        }

        val maxAbs = parseDecimal(policy.maxLoanAmount)
        val maxRatio = parseDecimal(policy.maxLoanToSalaryRatio)
        val ratioCap = if (maxRatio > BigDecimal.ZERO && basic > BigDecimal.ZERO) {
            basic.multiply(maxRatio, MC)
        } else {
            BigDecimal.ZERO
        }
        val rawCap = when {
            maxAbs > BigDecimal.ZERO && ratioCap > BigDecimal.ZERO -> maxAbs.min(ratioCap)
            maxAbs > BigDecimal.ZERO -> maxAbs
            ratioCap > BigDecimal.ZERO -> ratioCap
            else -> BigDecimal.ZERO
        }
        val eligibleMax = if (rawCap > BigDecimal.ZERO) {
            rawCap.subtract(existingOutstanding).max(BigDecimal.ZERO)
        } else {
            BigDecimal.ZERO
        }

        if (requested <= BigDecimal.ZERO) {
            reasons += "Requested amount must be greater than zero."
        } else if (rawCap > BigDecimal.ZERO && requested > eligibleMax) {
            reasons += "Requested amount (${formatMoney(requested)}) exceeds eligible limit (${formatMoney(eligibleMax)}) after existing balance."
        }
        if (requestedInstallments < policy.minInstallments || requestedInstallments > policy.maxInstallments) {
            reasons += "Installments must be between ${policy.minInstallments} and ${policy.maxInstallments}."
        }

        return LoanEligibilityResult(
            eligible = reasons.isEmpty(),
            eligibleMaxAmount = formatMoney(eligibleMax),
            existingOutstanding = formatMoney(existingOutstanding),
            existingMonthlyRecovery = formatMoney(existingMonthlyRecovery),
            reasons = reasons,
        )
    }

    /**
     * Allocates a repayment across open installments according to configured priority.
     * Enforces non-negative balances, partial/early/advance credit flags, and closure detection.
     */
    fun allocatePayment(
        account: LoanAccount,
        installments: List<LoanInstallment>,
        paymentAmountRaw: String,
        targetInstallmentId: String? = null,
        roundingMode: PayrollRoundingMode = PayrollRoundingMode.HALF_UP,
    ): LoanAllocationResult {
        val rm = toJavaRounding(roundingMode)
        val payment = money(parseDecimal(paymentAmountRaw), rm)
        require(payment > BigDecimal.ZERO) { "Payment amount must be positive." }

        val currentOutstanding = parseDecimal(account.totalOutstanding).max(BigDecimal.ZERO)
        if (!account.allowAdvanceCredit && payment > currentOutstanding) {
            throw IllegalArgumentException(
                "Payment (${formatMoney(payment, rm)}) exceeds outstanding balance (${formatMoney(currentOutstanding, rm)})."
            )
        }

        val priority = account.parsedPriority()
        var remainingPayment = payment
        var totalPrincipalPaid = BigDecimal.ZERO
        var totalInterestPaid = BigDecimal.ZERO

        val ordered = installments.sortedBy { it.installmentNumber }.toMutableList()
        val targetIndices = ordered.indices.filter { idx ->
            val inst = ordered[idx]
            val rem = parseDecimal(inst.remainingAmount)
            val eligibleStatus = inst.parsedStatus() != LoanInstallmentStatus.PAID &&
                inst.parsedStatus() != LoanInstallmentStatus.WAIVED &&
                inst.parsedStatus() != LoanInstallmentStatus.CANCELLED
            rem > BigDecimal.ZERO && eligibleStatus &&
                (targetInstallmentId.isNullOrBlank() || inst.id == targetInstallmentId)
        }

        for (idx in targetIndices) {
            if (remainingPayment <= BigDecimal.ZERO) break
            val inst = ordered[idx]
            val remP = parseDecimal(inst.principalAmount).subtract(parseDecimal(inst.paidPrincipalAmount)).max(BigDecimal.ZERO)
            val remI = parseDecimal(inst.interestAmount).subtract(parseDecimal(inst.paidInterestAmount)).max(BigDecimal.ZERO)
            val instRem = remP.add(remI)
            val applyTotal = remainingPayment.min(instRem)

            var payP = BigDecimal.ZERO
            var payI = BigDecimal.ZERO
            when (priority) {
                LoanRepaymentPriority.INTEREST_FIRST -> {
                    payI = applyTotal.min(remI)
                    payP = applyTotal.subtract(payI).min(remP)
                }
                LoanRepaymentPriority.PRINCIPAL_FIRST -> {
                    payP = applyTotal.min(remP)
                    payI = applyTotal.subtract(payP).min(remI)
                }
                LoanRepaymentPriority.PROPORTIONAL -> {
                    if (instRem > BigDecimal.ZERO) {
                        payI = money(applyTotal.multiply(remI, MC).divide(instRem, MC), rm).min(remI)
                        payP = applyTotal.subtract(payI).min(remP)
                    }
                }
            }
            val actualApplied = payP.add(payI)
            val newPaidP = parseDecimal(inst.paidPrincipalAmount).add(payP)
            val newPaidI = parseDecimal(inst.paidInterestAmount).add(payI)
            val newPaidTotal = parseDecimal(inst.paidAmount).add(actualApplied)
            val newRemTotal = parseDecimal(inst.totalInstallmentAmount).subtract(newPaidTotal).max(BigDecimal.ZERO)
            val newStatus = when {
                newRemTotal.compareTo(BigDecimal.ZERO) == 0 -> LoanInstallmentStatus.PAID
                newPaidTotal > BigDecimal.ZERO -> LoanInstallmentStatus.PARTIALLY_PAID
                else -> inst.parsedStatus()
            }

            ordered[idx] = inst.copy(
                paidPrincipalAmount = formatMoney(newPaidP, rm),
                paidInterestAmount = formatMoney(newPaidI, rm),
                paidAmount = formatMoney(newPaidTotal, rm),
                remainingAmount = formatMoney(newRemTotal, rm),
                status = newStatus.name,
            )
            totalPrincipalPaid = totalPrincipalPaid.add(payP)
            totalInterestPaid = totalInterestPaid.add(payI)
            remainingPayment = remainingPayment.subtract(actualApplied).max(BigDecimal.ZERO)
        }

        val advanceCreditAdded = if (account.allowAdvanceCredit) remainingPayment else BigDecimal.ZERO
        val newOutP = ordered
            .filter { it.parsedStatus() != LoanInstallmentStatus.CANCELLED && it.parsedStatus() != LoanInstallmentStatus.WAIVED }
            .fold(BigDecimal.ZERO) { acc, i ->
                acc.add(parseDecimal(i.principalAmount).subtract(parseDecimal(i.paidPrincipalAmount)).max(BigDecimal.ZERO))
            }
        val newOutI = ordered
            .filter { it.parsedStatus() != LoanInstallmentStatus.CANCELLED && it.parsedStatus() != LoanInstallmentStatus.WAIVED }
            .fold(BigDecimal.ZERO) { acc, i ->
                acc.add(parseDecimal(i.interestAmount).subtract(parseDecimal(i.paidInterestAmount)).max(BigDecimal.ZERO))
            }
        val newTotalOut = money(newOutP.add(newOutI), rm)
        val nextDue = ordered
            .filter { it.parsedStatus() != LoanInstallmentStatus.PAID && it.parsedStatus() != LoanInstallmentStatus.WAIVED && it.parsedStatus() != LoanInstallmentStatus.CANCELLED }
            .minByOrNull { it.installmentNumber }
            ?.dueDateIso

        return LoanAllocationResult(
            updatedInstallments = ordered,
            principalPaid = formatMoney(totalPrincipalPaid, rm),
            interestPaid = formatMoney(totalInterestPaid, rm),
            advanceCreditAdded = formatMoney(advanceCreditAdded, rm),
            newOutstandingPrincipal = formatMoney(newOutP, rm),
            newOutstandingInterest = formatMoney(newOutI, rm),
            newTotalOutstanding = formatMoney(newTotalOut, rm),
            shouldClose = newTotalOut.compareTo(BigDecimal.ZERO) == 0,
            nextDueDateIso = nextDue,
        )
    }

    fun computeDisbursementStatus(
        approvedPrincipalRaw: String,
        newTotalDisbursedRaw: String,
    ): LoanDisbursementStatus {
        val approved = parseDecimal(approvedPrincipalRaw)
        val disbursed = parseDecimal(newTotalDisbursedRaw)
        return when {
            disbursed <= BigDecimal.ZERO -> LoanDisbursementStatus.NOT_DISBURSED
            disbursed < approved -> LoanDisbursementStatus.PARTIALLY_DISBURSED
            else -> LoanDisbursementStatus.FULLY_DISBURSED
        }
    }

    /**
     * Generates Phase 21 `ApprovedLoanRecoveryItem` deductions for a payroll period.
     * STRICT RULES:
     * - Only approved, OPEN, and disbursed loans/advances.
     * - Only due/partially-paid/overdue installments matching periodCode <= target period.
     * - Never exceeds outstanding balance OR policy max monthly recovery limit.
     * - Skips installments already posted in `postedLockKeys`.
     * - Does NOT mutate loan balances or mark installments PAID (posting happens only after payroll finalization!).
     */
    fun buildApprovedPayrollRecoveryItems(
        periodCode: String,
        accounts: List<LoanAccount>,
        installmentsByLoanId: Map<String, List<LoanInstallment>>,
        postedLockKeys: Set<String> = emptySet(),
    ): List<ApprovedLoanRecoveryItem> {
        val items = mutableListOf<ApprovedLoanRecoveryItem>()
        for (acc in accounts) {
            if (acc.parsedClosureStatus() != LoanClosureStatus.OPEN) continue
            if (!acc.monthlyPayrollRecoveryEnabled) continue
            if (!acc.isDisbursed()) continue // Undisbursed amount must NEVER be recovered
            val disbursedAmt = parseDecimal(acc.disbursedAmount)
            if (disbursedAmt <= BigDecimal.ZERO) continue
            val outstanding = parseDecimal(acc.totalOutstanding)
            if (outstanding <= BigDecimal.ZERO) continue

            val dueInstallments = installmentsByLoanId[acc.id].orEmpty()
                .filter { inst ->
                    inst.periodCode.isNotBlank() && inst.periodCode <= periodCode &&
                        parseDecimal(inst.remainingAmount) > BigDecimal.ZERO &&
                        inst.parsedStatus() != LoanInstallmentStatus.PAID &&
                        inst.parsedStatus() != LoanInstallmentStatus.WAIVED &&
                        inst.parsedStatus() != LoanInstallmentStatus.CANCELLED
                }
                .sortedBy { it.installmentNumber }

            val targetInst = dueInstallments.firstOrNull() ?: continue
            val lockKey = recoveryLockKey(acc.id, targetInst.id, periodCode)
            if (lockKey in postedLockKeys) continue

            val instRem = parseDecimal(targetInst.remainingAmount)
            val maxCap = parseDecimal(acc.maxMonthlyRecoveryAmount)
            var recoverAmt = instRem.min(outstanding).min(disbursedAmt)
            if (maxCap > BigDecimal.ZERO) recoverAmt = recoverAmt.min(maxCap)
            if (recoverAmt <= BigDecimal.ZERO) continue

            val remI = parseDecimal(targetInst.interestAmount).subtract(parseDecimal(targetInst.paidInterestAmount)).max(BigDecimal.ZERO)
            val remP = parseDecimal(targetInst.principalAmount).subtract(parseDecimal(targetInst.paidPrincipalAmount)).max(BigDecimal.ZERO)
            val interestPart = recoverAmt.min(remI)
            val principalPart = recoverAmt.subtract(interestPart).min(remP)
            val tag = if (acc.parsedType() == LoanTransactionType.SALARY_ADVANCE) "Advance Recovery" else "Loan Recovery"

            items += ApprovedLoanRecoveryItem(
                loanRefId = acc.id,
                employeeId = acc.employeeId,
                label = "$tag (${acc.loanNumber})",
                monthlyRecoveryAmount = formatMoney(recoverAmt),
                outstandingBalance = formatMoney(outstanding),
                recoveryStartPeriodCode = acc.firstRecoveryMonth,
                approved = true,
                transactionType = acc.transactionType,
                installmentId = targetInst.id,
                principalComponent = formatMoney(principalPart),
                interestComponent = formatMoney(interestPart),
                payrollPeriodCode = periodCode,
                disbursed = true,
            )
        }
        return items
    }

    fun recoveryLockKey(loanId: String, installmentId: String, periodCode: String): String =
        "${loanId}_${installmentId}_${periodCode}".replace(Regex("[^A-Za-z0-9_\\-]"), "_")

    fun paymentRefLockKey(kind: String, reference: String): String =
        "${kind}_${reference.trim().uppercase()}".replace(Regex("[^A-Za-z0-9_\\-]"), "_").take(120)

    /** Separate accounting totals for LOAN vs SALARY_ADVANCE (never combined). */
    fun computeAccountingSummary(
        accounts: List<LoanAccount>,
        applications: List<LoanApplication>,
    ): LoanAccountingSummary {
        val openLoans = accounts.filter {
            it.parsedType() == LoanTransactionType.LOAN && it.parsedClosureStatus() == LoanClosureStatus.OPEN
        }
        val openAdvances = accounts.filter {
            it.parsedType() == LoanTransactionType.SALARY_ADVANCE && it.parsedClosureStatus() == LoanClosureStatus.OPEN
        }
        return LoanAccountingSummary(
            activeLoansCount = openLoans.size,
            loanTotalPrincipal = formatMoney(openLoans.fold(BigDecimal.ZERO) { a, l -> a.add(parseDecimal(l.originalPrincipal)) }),
            loanTotalOutstanding = formatMoney(openLoans.fold(BigDecimal.ZERO) { a, l -> a.add(parseDecimal(l.totalOutstanding)) }),
            activeAdvancesCount = openAdvances.size,
            advanceTotalPrincipal = formatMoney(openAdvances.fold(BigDecimal.ZERO) { a, l -> a.add(parseDecimal(l.originalPrincipal)) }),
            advanceTotalOutstanding = formatMoney(openAdvances.fold(BigDecimal.ZERO) { a, l -> a.add(parseDecimal(l.totalOutstanding)) }),
            pendingApplicationsCount = applications.count { it.parsedStatus().isOpen },
            undisbursedCount = accounts.count {
                it.parsedClosureStatus() == LoanClosureStatus.OPEN &&
                    it.parsedDisbursementStatus() == LoanDisbursementStatus.NOT_DISBURSED
            },
        )
    }
}
