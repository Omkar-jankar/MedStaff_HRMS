package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.example.domain.usecase.LoanCalculationEngine
import com.example.domain.usecase.SalaryCalculationEngine
import com.example.models.Employee
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import com.example.models.LoanAccount
import com.example.models.LoanAdminTab
import com.example.models.LoanApplication
import com.example.models.LoanApplicationStatus
import com.example.models.LoanClosureStatus
import com.example.models.LoanConstants
import com.example.models.LoanDisbursementStatus
import com.example.models.LoanEmployeeTab
import com.example.models.LoanInstallmentStatus
import com.example.models.LoanInterestMethod
import com.example.models.LoanPolicy
import com.example.models.LoanRepaymentPriority
import com.example.models.LoanTransactionType
import com.example.models.PayrollHospitalConfig
import com.example.models.PayrollPeriod
import com.example.models.PayrollRoundingMode
import com.example.models.SalaryStructure
import com.example.presentation.loans.AdminLoanScreen
import com.example.presentation.loans.EmployeeLoanScreen
import com.example.presentation.loans.LoanUiState
import com.example.repositories.LoanCallerAccess
import com.example.ui.theme.MedStaffTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LoanManagementPhase23Test {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleEmployee(
        id: String = "emp_1",
        joiningDateIso: String = "2024-01-15",
        active: Boolean = true,
        deptId: String = "dept_icu",
        desgId: String = "desg_rn",
    ) = Employee(
        id = id,
        hospitalId = "hosp_1",
        userId = "uid_emp_1",
        employeeCode = "EMP001",
        fullName = "Sister Priya Patil",
        departmentId = deptId,
        designationId = desgId,
        employmentType = "PERMANENT",
        joiningDateIso = joiningDateIso,
        active = active,
        employmentStatus = if (active) "ACTIVE" else "RESIGNED",
    )

    private fun samplePolicy(
        type: LoanTransactionType = LoanTransactionType.LOAN,
        maxAmount: String = "100000.00",
        maxRatio: String = "3.00",
        minMonths: Int = 6,
        minSalary: String = "20000.00",
        allowDuplicate: Boolean = false,
        interestMethod: LoanInterestMethod = LoanInterestMethod.NO_INTEREST,
        annualRate: String = "0.00",
        maxMonthlyRecovery: String = "0.00",
    ) = LoanPolicy(
        id = "pol_1",
        hospitalId = "hosp_1",
        policyCode = if (type == LoanTransactionType.LOAN) "STD-LN" else "SAL-ADV",
        policyName = if (type == LoanTransactionType.LOAN) "Standard Staff Loan" else "Emergency Salary Advance",
        transactionType = type.name,
        version = 1,
        enabled = true,
        active = true,
        minEmploymentMonths = minMonths,
        minSalaryAmount = minSalary,
        maxLoanAmount = maxAmount,
        maxLoanToSalaryRatio = maxRatio,
        minInstallments = 1,
        maxInstallments = 24,
        interestEnabled = interestMethod != LoanInterestMethod.NO_INTEREST,
        interestMethod = interestMethod.name,
        annualInterestRate = annualRate,
        processingFeeAmount = "250.00",
        allowDuplicateActiveApplications = allowDuplicate,
        maxMonthlyRecoveryAmount = maxMonthlyRecovery,
        defaultDueDayOfMonth = 31,
    )

    @Test
    fun phase23_hrPermissionsTotal63AndAllDefaultFalse() {
        val perms = HrPermissions()
        assertEquals(63, HrPermissionKey.entries.size)
        assertFalse(perms.loanPolicyMgmt)
        assertFalse(perms.loanRequestMgmt)
        assertFalse(perms.loanApprovalMgmt)
        assertFalse(perms.loanDisbursementMgmt)
        assertFalse(perms.loanRepaymentMgmt)
        assertFalse(perms.loanReportView)
        assertEquals(0, perms.enabledCount())
    }

    @Test
    fun bigDecimalCalculations_noInterest_flat_reducingBalance_exactPrincipalSum() {
        // 1. NO_INTEREST with uneven division (10000 / 3)
        val noInt = LoanCalculationEngine.calculateLoanAndSchedule(
            principalRaw = "10000.00",
            installments = 3,
            interestEnabled = false,
            interestMethod = LoanInterestMethod.NO_INTEREST,
            annualRateRaw = "0.00",
            processingFeeRaw = "100.00",
            roundingMode = PayrollRoundingMode.HALF_UP,
            firstRecoveryMonth = YearMonth.of(2026, 1),
            dueDayOfMonth = 5,
            loanId = "ln_no",
        )
        assertEquals("0.00", noInt.interestAmount)
        assertEquals("10100.00", noInt.totalPayable)
        assertEquals(LoanConstants.CALCULATION_VERSION, noInt.calculationVersion)
        val sumNoIntP = noInt.schedule.fold(BigDecimal.ZERO) { a, i -> a.add(BigDecimal(i.principalAmount)) }
        assertEquals(0, sumNoIntP.compareTo(BigDecimal("10000.00")))

        // 2. FLAT_INTEREST: 12000 * 10% * (12/12) = 1200.00
        val flat = LoanCalculationEngine.calculateLoanAndSchedule(
            principalRaw = "12000.00",
            installments = 12,
            interestEnabled = true,
            interestMethod = LoanInterestMethod.FLAT_INTEREST,
            annualRateRaw = "10.00",
            processingFeeRaw = "0.00",
            roundingMode = PayrollRoundingMode.HALF_UP,
            firstRecoveryMonth = YearMonth.of(2026, 4),
            dueDayOfMonth = 1,
            loanId = "ln_flat",
        )
        assertEquals("1200.00", flat.interestAmount)
        assertEquals("13200.00", flat.totalPayable)
        assertEquals("1100.00", flat.installmentAmount)
        val sumFlatP = flat.schedule.fold(BigDecimal.ZERO) { a, i -> a.add(BigDecimal(i.principalAmount)) }
        val sumFlatI = flat.schedule.fold(BigDecimal.ZERO) { a, i -> a.add(BigDecimal(i.interestAmount)) }
        assertEquals(0, sumFlatP.compareTo(BigDecimal("12000.00")))
        assertEquals(0, sumFlatI.compareTo(BigDecimal("1200.00")))

        // 3. REDUCING_BALANCE: exact sum of principal == P, declining interest, zero negatives
        val red = LoanCalculationEngine.calculateLoanAndSchedule(
            principalRaw = "50000.00",
            installments = 12,
            interestEnabled = true,
            interestMethod = LoanInterestMethod.REDUCING_BALANCE,
            annualRateRaw = "12.00",
            processingFeeRaw = "500.00",
            roundingMode = PayrollRoundingMode.HALF_UP,
            firstRecoveryMonth = YearMonth.of(2026, 1),
            dueDayOfMonth = 10,
            loanId = "ln_red",
        )
        val sumRedP = red.schedule.fold(BigDecimal.ZERO) { a, i -> a.add(BigDecimal(i.principalAmount)) }
        assertEquals(0, sumRedP.compareTo(BigDecimal("50000.00")))
        assertTrue(BigDecimal(red.interestAmount) > BigDecimal.ZERO)
        assertTrue(BigDecimal(red.schedule.first().interestAmount) > BigDecimal(red.schedule.last().interestAmount))
        assertTrue(red.schedule.all { BigDecimal(it.remainingAmount) >= BigDecimal.ZERO })
    }

    @Test
    fun dueDateResolution_monthEndAndLeapYearSafe() {
        assertEquals(LocalDate.of(2024, 2, 29), LoanCalculationEngine.resolveDueDate(YearMonth.of(2024, 2), 31))
        assertEquals(LocalDate.of(2025, 2, 28), LoanCalculationEngine.resolveDueDate(YearMonth.of(2025, 2), 31))
        assertEquals(LocalDate.of(2026, 4, 30), LoanCalculationEngine.resolveDueDate(YearMonth.of(2026, 4), 31))
        assertEquals(LocalDate.of(2026, 1, 15), LoanCalculationEngine.resolveDueDate(YearMonth.of(2026, 1), 15))
    }

    @Test
    fun eligibilityValidation_checksTenureSalaryRatioExistingBalanceAndDuplicates() {
        val emp = sampleEmployee(joiningDateIso = "2024-01-15")
        val policy = samplePolicy(maxAmount = "100000.00", maxRatio = "3.00", minMonths = 6, minSalary = "20000.00")

        // Eligible case: 3x 30000 = 90000 cap (lower than 100000 absolute cap)
        val ok = LoanCalculationEngine.evaluateEligibility(
            employee = emp, policy = policy,
            requestedAmountRaw = "50000.00", requestedInstallments = 10,
            basicSalaryRaw = "30000.00",
            existingAccounts = emptyList(), existingApplications = emptyList(),
            asOfDate = LocalDate.of(2026, 4, 1),
        )
        assertTrue(ok.eligible)
        assertEquals("90000.00", ok.eligibleMaxAmount)

        // Blocks excessive amount after subtracting existing balance
        val existingAcc = LoanAccount(
            id = "ln_e1", employeeId = emp.id, transactionType = LoanTransactionType.LOAN.name,
            totalOutstanding = "50000.00", monthlyInstallmentAmount = "5000.00",
            closureStatus = LoanClosureStatus.OPEN.name,
        )
        val tooHigh = LoanCalculationEngine.evaluateEligibility(
            employee = emp, policy = policy,
            requestedAmountRaw = "45000.00", requestedInstallments = 10,
            basicSalaryRaw = "30000.00",
            existingAccounts = listOf(existingAcc), existingApplications = emptyList(),
            asOfDate = LocalDate.of(2026, 4, 1),
        )
        assertFalse(tooHigh.eligible)
        assertEquals("40000.00", tooHigh.eligibleMaxAmount)
        assertTrue(tooHigh.reasons.any { it.contains("exceeds eligible limit") })

        // Blocks duplicate open application & short tenure & inactive employee
        val openApp = LoanApplication(
            id = "app_1", employeeId = emp.id, transactionType = LoanTransactionType.LOAN.name,
            status = LoanApplicationStatus.PENDING_HR_VERIFICATION.name,
        )
        val blocked = LoanCalculationEngine.evaluateEligibility(
            employee = sampleEmployee(joiningDateIso = "2026-03-01", active = false),
            policy = policy,
            requestedAmountRaw = "10000.00", requestedInstallments = 30,
            basicSalaryRaw = "15000.00",
            existingAccounts = emptyList(), existingApplications = listOf(openApp),
            asOfDate = LocalDate.of(2026, 4, 1),
        )
        assertFalse(blocked.eligible)
        assertTrue(blocked.reasons.any { it.contains("ACTIVE") })
        assertTrue(blocked.reasons.any { it.contains("Minimum employment") })
        assertTrue(blocked.reasons.any { it.contains("below minimum") })
        assertTrue(blocked.reasons.any { it.contains("already exists") })
        assertTrue(blocked.reasons.any { it.contains("Installments must be") })
    }

    @Test
    fun disbursementStatus_andRepaymentAllocationPriorityAndClosure() {
        assertEquals(LoanDisbursementStatus.NOT_DISBURSED, LoanCalculationEngine.computeDisbursementStatus("10000.00", "0.00"))
        assertEquals(LoanDisbursementStatus.PARTIALLY_DISBURSED, LoanCalculationEngine.computeDisbursementStatus("10000.00", "4000.00"))
        assertEquals(LoanDisbursementStatus.FULLY_DISBURSED, LoanCalculationEngine.computeDisbursementStatus("10000.00", "10000.00"))

        val calc = LoanCalculationEngine.calculateLoanAndSchedule(
            principalRaw = "12000.00", installments = 2, interestEnabled = true,
            interestMethod = LoanInterestMethod.FLAT_INTEREST, annualRateRaw = "12.00",
            processingFeeRaw = "0.00", roundingMode = PayrollRoundingMode.HALF_UP,
            firstRecoveryMonth = YearMonth.of(2026, 4), dueDayOfMonth = 5, loanId = "ln_a",
        )
        // Each installment: P=6000.00, I=120.00, Total=6120.00
        val accIntFirst = LoanAccount(
            id = "ln_a", originalPrincipal = "12000.00", totalInterest = "240.00",
            outstandingPrincipal = "12000.00", outstandingInterest = "240.00",
            totalOutstanding = "12240.00",
            repaymentPriority = LoanRepaymentPriority.INTEREST_FIRST.name,
            allowAdvanceCredit = false,
        )
        val alloc1 = LoanCalculationEngine.allocatePayment(accIntFirst, calc.schedule, "500.00")
        assertEquals("120.00", alloc1.interestPaid)
        assertEquals("380.00", alloc1.principalPaid)
        assertEquals(LoanInstallmentStatus.PARTIALLY_PAID.name, alloc1.updatedInstallments.first().status)
        assertFalse(alloc1.shouldClose)

        // Full payoff closes account cleanly with zero balance
        val accPrinFirst = accIntFirst.copy(repaymentPriority = LoanRepaymentPriority.PRINCIPAL_FIRST.name)
        val allocFull = LoanCalculationEngine.allocatePayment(accPrinFirst, calc.schedule, "12240.00")
        assertTrue(allocFull.shouldClose)
        assertEquals("0.00", allocFull.newTotalOutstanding)
        assertTrue(allocFull.updatedInstallments.all { it.status == LoanInstallmentStatus.PAID.name })

        // Overpayment rejected when advance credit is disabled
        val overErr = runCatching {
            LoanCalculationEngine.allocatePayment(accIntFirst, calc.schedule, "15000.00")
        }.exceptionOrNull()
        assertTrue(overErr is IllegalArgumentException)
    }

    @Test
    fun payrollRecovery_excludesUndisbursed_enforcesCapAndLock_separatesLoanFromAdvance() {
        val calcLoan = LoanCalculationEngine.calculateLoanAndSchedule(
            principalRaw = "10000.00", installments = 2, interestEnabled = false,
            interestMethod = LoanInterestMethod.NO_INTEREST, annualRateRaw = "0",
            processingFeeRaw = "0", roundingMode = PayrollRoundingMode.HALF_UP,
            firstRecoveryMonth = YearMonth.of(2026, 4), dueDayOfMonth = 5, loanId = "ln_1",
        )
        val calcUndisb = LoanCalculationEngine.calculateLoanAndSchedule(
            principalRaw = "5000.00", installments = 1, interestEnabled = false,
            interestMethod = LoanInterestMethod.NO_INTEREST, annualRateRaw = "0",
            processingFeeRaw = "0", roundingMode = PayrollRoundingMode.HALF_UP,
            firstRecoveryMonth = YearMonth.of(2026, 4), dueDayOfMonth = 5, loanId = "ln_un",
        )
        val calcAdv = LoanCalculationEngine.calculateLoanAndSchedule(
            principalRaw = "4000.00", installments = 1, interestEnabled = false,
            interestMethod = LoanInterestMethod.NO_INTEREST, annualRateRaw = "0",
            processingFeeRaw = "0", roundingMode = PayrollRoundingMode.HALF_UP,
            firstRecoveryMonth = YearMonth.of(2026, 4), dueDayOfMonth = 5, loanId = "adv_1",
            transactionType = LoanTransactionType.SALARY_ADVANCE,
        )

        val loanAcc = LoanAccount(
            id = "ln_1", loanNumber = "LN/2026-04/001", employeeId = "emp_1",
            transactionType = LoanTransactionType.LOAN.name,
            originalPrincipal = "10000.00", disbursedAmount = "10000.00",
            disbursementStatus = LoanDisbursementStatus.FULLY_DISBURSED.name,
            totalOutstanding = "10000.00", maxMonthlyRecoveryAmount = "3000.00", // caps 5000 installment to 3000
            firstRecoveryMonth = "2026-04", monthlyPayrollRecoveryEnabled = true,
            closureStatus = LoanClosureStatus.OPEN.name,
        )
        val undisbAcc = loanAcc.copy(
            id = "ln_un", loanNumber = "LN/2026-04/002", disbursedAmount = "0.00",
            disbursementStatus = LoanDisbursementStatus.NOT_DISBURSED.name, totalOutstanding = "5000.00",
        )
        val advAcc = loanAcc.copy(
            id = "adv_1", loanNumber = "ADV/2026-04/001", transactionType = LoanTransactionType.SALARY_ADVANCE.name,
            originalPrincipal = "4000.00", disbursedAmount = "4000.00", totalOutstanding = "4000.00",
            maxMonthlyRecoveryAmount = "0.00",
        )
        val accounts = listOf(loanAcc, undisbAcc, advAcc)
        val instMap = mapOf("ln_1" to calcLoan.schedule, "ln_un" to calcUndisb.schedule, "adv_1" to calcAdv.schedule)

        val items = LoanCalculationEngine.buildApprovedPayrollRecoveryItems("2026-04", accounts, instMap)
        assertEquals(2, items.size) // undisbursed excluded!
        assertEquals("3000.00", items.first { it.loanRefId == "ln_1" }.monthlyRecoveryAmount) // capped
        assertEquals("4000.00", items.first { it.loanRefId == "adv_1" }.monthlyRecoveryAmount)

        // Lock skips already posted recovery
        val lock = LoanCalculationEngine.recoveryLockKey("ln_1", calcLoan.schedule.first().id, "2026-04")
        val afterLock = LoanCalculationEngine.buildApprovedPayrollRecoveryItems("2026-04", accounts, instMap, setOf(lock))
        assertEquals(1, afterLock.size)
        assertEquals("adv_1", afterLock.first().loanRefId)

        // Separate accounting summary (never combines LOAN and SALARY_ADVANCE)
        val summary = LoanCalculationEngine.computeAccountingSummary(accounts, emptyList())
        assertEquals(2, summary.activeLoansCount)
        assertEquals("15000.00", summary.loanTotalOutstanding)
        assertEquals(1, summary.activeAdvancesCount)
        assertEquals("4000.00", summary.advanceTotalOutstanding)
        assertEquals(1, summary.undisbursedCount)

        // Phase 21 SalaryCalculationEngine respects disbursed flag & distinct codes (LOAN_REC vs ADV_REC)
        val payrollSummary = SalaryCalculationEngine.summarizeEmployeePeriodInputs(
            employee = sampleEmployee(), period = PayrollPeriod(id = "p1", periodCode = "2026-04", startDateIso = "2026-04-01", endDateIso = "2026-04-30"),
            config = PayrollHospitalConfig(), attendanceRecords = emptyList(), correctionRequests = emptyList(),
            leaveApplications = emptyList(), overtimeApplications = emptyList(), outdoorDutyRequests = emptyList(),
            holidayRecords = emptyList(), resolvedHolidays = emptyList(), weeklyOffPolicies = emptyList(),
            rotationPatterns = emptyList(), weeklyOffExceptions = emptyList(), adjustmentRefs = emptyList(),
        )
        val res = SalaryCalculationEngine.calculateEmployeePayroll(
            hospitalId = "hosp_1", payrollRunId = "run_1", employee = sampleEmployee(),
            structure = SalaryStructure(id = "ss_1", basicSalary = "30000.00"),
            period = PayrollPeriod(id = "p1", periodCode = "2026-04", startDateIso = "2026-04-01", endDateIso = "2026-04-30"),
            config = PayrollHospitalConfig(), summary = payrollSummary,
            activeComponentsById = emptyMap(),
            approvedLoans = items + items.first().copy(loanRefId = "ln_un_blocked", disbursed = false),
        )
        assertTrue(res.record.deductionsBreakdown.any { it.componentCode == "LOAN_REC" && it.amount == "3000.00" })
        assertTrue(res.record.deductionsBreakdown.any { it.componentCode == "ADV_REC" && it.amount == "4000.00" })
        assertFalse(res.record.deductionsBreakdown.any { it.componentId == "LOAN_ln_un_blocked" })
    }

    @Test
    fun composeScreens_employeeAndAdminLoanRender() {
        composeRule.setContent {
            MedStaffTheme {
                EmployeeLoanScreen(
                    state = LoanUiState(
                        employeeTab = LoanEmployeeTab.APPLY,
                        policies = listOf(samplePolicy()),
                    ),
                    onSelectTab = {}, onUpdateApplicationForm = {}, onSubmitApplication = {},
                    onWithdrawApplication = {}, onOpenLoanDetail = {}, onCloseLoanDetail = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("loan_employee_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("loan_emp_tab_apply").assertIsDisplayed()
    }

    @Test
    fun composeAdminScreen_rendersDashboardAndTabs() {
        composeRule.setContent {
            MedStaffTheme {
                AdminLoanScreen(
                    state = LoanUiState(
                        adminTab = LoanAdminTab.DASHBOARD,
                        access = LoanCallerAccess(uid = "adm", isAdmin = true),
                    ),
                    onSelectTab = {}, onUpdateTypeFilter = {}, onUpdatePolicyForm = {},
                    onSavePolicy = {}, onTogglePolicy = {}, onHrVerify = { _, _ -> },
                    onApprove = { _, _ -> }, onReject = { _, _ -> }, onOpenLoanDetail = {},
                    onCloseLoanDetail = {}, onRecordDisbursement = { _, _, _, _, _, _ -> },
                    onRecordRepayment = { _, _, _, _, _, _, _ -> }, onPostPayrollRecoveries = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("loan_admin_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("loan_admin_tab_dashboard").assertIsDisplayed()
    }
}
