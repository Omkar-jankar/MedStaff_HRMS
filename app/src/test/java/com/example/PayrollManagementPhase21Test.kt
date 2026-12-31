package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import com.example.domain.usecase.SafeFormulaEvaluator
import com.example.domain.usecase.SalaryCalculationEngine
import com.example.models.ApprovedLoanRecoveryItem
import com.example.models.AttendanceRecordStatus
import com.example.models.Employee
import com.example.models.GpsAttendanceRecord
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import com.example.models.LeaveApplication
import com.example.models.LeaveRequestStatus
import com.example.models.OutdoorDutyRequest
import com.example.models.OvertimeApplication
import com.example.models.OvertimeRequestStatus
import com.example.models.PayrollAdminTab
import com.example.models.PayrollApprovalMode
import com.example.models.PayrollEmployeeRecord
import com.example.models.PayrollEmployeeTab
import com.example.models.PayrollHospitalConfig
import com.example.models.PayrollOtCrossPeriodPolicy
import com.example.models.PayrollOutdoorDutyEligibility
import com.example.models.PayrollPeriod
import com.example.models.PayrollPeriodFormInput
import com.example.models.PayrollReportType
import com.example.models.PayrollRoundingMode
import com.example.models.PayrollRun
import com.example.models.PayrollWorkflowStatus
import com.example.models.SalaryCalcType
import com.example.models.SalaryComponent
import com.example.models.SalaryComponentCategory
import com.example.models.SalaryComponentFormInput
import com.example.models.SalaryFrequency
import com.example.models.SalaryHoldRecord
import com.example.models.SalaryStructure
import com.example.models.SalaryStructureFormInput
import com.example.models.SalaryStructureLine
import com.example.presentation.payroll.AdminPayrollDashboardScreen
import com.example.presentation.payroll.EmployeeSalaryScreen
import com.example.presentation.payroll.PayrollUiState
import com.example.repositories.PayrollCallerAccess
import com.example.ui.theme.MedStaffTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PayrollManagementPhase21Test {

    @get:Rule
    val composeRule = createComposeRule()

    private fun baseEmployee(
        id: String = "emp_1",
        joinIso: String = "2025-01-01",
    ) = Employee(
        id = id,
        hospitalId = "hosp_1",
        userId = "uid_1",
        employeeCode = "EMP-001",
        fullName = "Dr. Meera Kulkarni",
        departmentId = "dept_icu",
        designationId = "desg_mo",
        joiningDateIso = joinIso,
        active = true,
        employmentStatus = "ACTIVE",
    )

    private fun basePeriod(
        code: String = "2027-01",
        start: String = "2027-01-01",
        end: String = "2027-01-31",
    ) = PayrollPeriod(
        id = "pp_1",
        hospitalId = "hosp_1",
        periodName = "January 2027",
        periodCode = code,
        startDateIso = start,
        endDateIso = end,
    )

    private fun baseConfig(
        basis: Int = 31,
        odEligibility: PayrollOutdoorDutyEligibility = PayrollOutdoorDutyEligibility.APPROVED_AND_COMPLETED_ONLY,
    ) = PayrollHospitalConfig(
        id = "default",
        hospitalId = "hosp_1",
        approvalMode = PayrollApprovalMode.HR_THEN_ADMIN.name,
        roundingMode = PayrollRoundingMode.HALF_UP.name,
        requireSeparationOfDuties = true,
        allowNegativeNet = false,
        applyProRataForJoinExit = true,
        deductUnpaidLeave = true,
        includeApprovedOt = true,
        deductAbsentDays = true,
        halfDayFactor = "0.50",
        workingDaysBasis = basis,
        outdoorDutyEligibility = odEligibility.name,
        otCrossPeriodPolicy = PayrollOtCrossPeriodPolicy.INCLUDE_BY_OT_DATE.name,
    )

    @Test
    fun phase21_hrPermissionsDefaultFalseAndTotal38() {
        val perms = HrPermissions()
        assertEquals(63, HrPermissionKey.entries.size)
        assertFalse(perms.salaryComponentMgmt)
        assertFalse(perms.salaryStructureMgmt)
        assertFalse(perms.payrollGenerate)
        assertFalse(perms.payrollVerify)
        assertFalse(perms.payrollApprove)
        assertFalse(perms.payrollReportView)
        assertFalse(perms.salaryHoldMgmt)
    }

    @Test
    fun componentValidation_duplicateCodeAndFinalizedDeleteBlock() {
        val existing = listOf(
            SalaryComponent(
                id = "sc_hra",
                code = "HRA",
                normalizedCode = "HRA",
                name = "House Rent Allowance",
                category = SalaryComponentCategory.EARNING.name,
                calculationType = SalaryCalcType.PERCENTAGE_OF_BASIC.name,
                percentageValue = "40.00",
                referencedInFinalizedPayroll = true,
            ),
        )
        val dupErrors = SalaryCalculationEngine.validateComponentForm(
            SalaryComponentFormInput(
                code = "hra",
                name = "Duplicate HRA",
                calculationType = SalaryCalcType.PERCENTAGE_OF_BASIC,
                percentageValueText = "30",
            ),
            existing,
        )
        assertTrue(dupErrors.any { it.contains("already exists") })

        val badPct = SalaryCalculationEngine.validateComponentForm(
            SalaryComponentFormInput(
                code = "BONUS",
                name = "Bonus",
                calculationType = SalaryCalcType.PERCENTAGE_OF_BASIC,
                percentageValueText = "150",
            ),
            existing,
        )
        assertTrue(badPct.any { it.contains("0 and 100") })

        assertNotNull(SalaryCalculationEngine.canDeleteComponent(existing.first()))
        assertNull(SalaryCalculationEngine.canDeleteComponent(existing.first().copy(referencedInFinalizedPayroll = false)))
    }

    @Test
    fun safeFormulaEvaluator_evaluatesValidAndBlocksInjectionUnknownVarAndDivZero() {
        val vars = mapOf(
            "BASIC" to BigDecimal("30000"),
            "GROSS" to BigDecimal("45000"),
            "OT_HOURS" to BigDecimal("5"),
            "HOURLY_RATE" to BigDecimal("200"),
        )
        val res = SafeFormulaEvaluator.evaluate("(BASIC * 0.10) + (OT_HOURS * HOURLY_RATE)", vars)
        assertEquals(0, res.compareTo(BigDecimal("4000")))

        assertNotNull(SafeFormulaEvaluator.validate("Runtime.getRuntime().exec('ls')"))
        assertNotNull(SafeFormulaEvaluator.validate("UNKNOWN_VAR * 2"))
        val divErr = runCatching {
            SafeFormulaEvaluator.evaluate("BASIC / 0", vars)
        }.exceptionOrNull()
        assertNotNull(divErr)
    }

    @Test
    fun structureValidation_preventsOverlappingActiveStructuresForEmployee() {
        val existing = listOf(
            SalaryStructure(
                id = "ss_1",
                structureName = "MO 2027",
                employeeId = "emp_1",
                effectiveFromIso = "2027-01-01",
                effectiveToIso = "2027-06-30",
                status = "ACTIVE",
            ),
        )
        val overlapErrors = SalaryCalculationEngine.validateStructureForm(
            SalaryStructureFormInput(
                structureName = "MO Revised",
                isTemplate = false,
                employeeId = "emp_1",
                basicSalaryText = "50000",
                effectiveFromIso = "2027-06-01",
                effectiveToIso = "2027-12-31",
            ),
            existing,
            emptyList(),
        )
        assertTrue(overlapErrors.any { it.contains("Overlaps") })

        val nonOverlapErrors = SalaryCalculationEngine.validateStructureForm(
            SalaryStructureFormInput(
                structureName = "MO H2",
                isTemplate = false,
                employeeId = "emp_1",
                basicSalaryText = "50000",
                effectiveFromIso = "2027-07-01",
                effectiveToIso = "2027-12-31",
            ),
            existing,
            emptyList(),
        )
        assertTrue(nonOverlapErrors.isEmpty())
    }

    @Test
    fun periodValidation_blocksDuplicateCodeAndDateOverlap() {
        val existing = listOf(basePeriod())
        val dup = SalaryCalculationEngine.validatePeriodForm(
            PayrollPeriodFormInput(
                periodName = "Jan Dup",
                periodCode = "2027-01",
                startDateIso = "2027-01-15",
                endDateIso = "2027-02-15",
            ),
            existing,
        )
        assertTrue(dup.any { it.contains("already exists") })
        assertTrue(dup.any { it.contains("overlap") })
    }

    @Test
    fun bigDecimalPayrollCalculation_exactMathWithProRataLeaveOtAndLoanCap() {
        val emp = baseEmployee(joinIso = "2027-01-01")
        val period = basePeriod()
        val cfg = baseConfig(basis = 31)
        val structure = SalaryStructure(
            id = "ss_1",
            employeeId = emp.id,
            basicSalary = "31000.00",
            paymentFrequency = SalaryFrequency.MONTHLY.name,
            version = 2,
            earnings = listOf(
                SalaryStructureLine(
                    componentId = "c_hra",
                    componentCode = "HRA",
                    componentName = "HRA",
                    category = SalaryComponentCategory.EARNING.name,
                    calculationType = SalaryCalcType.PERCENTAGE_OF_BASIC.name,
                    configuredValue = "40",
                ),
                SalaryStructureLine(
                    componentId = "c_med",
                    componentCode = "MED",
                    componentName = "Medical Allowance",
                    category = SalaryComponentCategory.EARNING.name,
                    calculationType = SalaryCalcType.FIXED_AMOUNT.name,
                    configuredValue = "2000.00",
                ),
                SalaryStructureLine(
                    componentId = "c_perf",
                    componentCode = "SHIFT_ALLOW",
                    componentName = "Shift Formula Allowance",
                    category = SalaryComponentCategory.EARNING.name,
                    calculationType = SalaryCalcType.FORMULA.name,
                    formulaExpression = "BASIC * 0.05",
                ),
            ),
            deductions = listOf(
                SalaryStructureLine(
                    componentId = "d_custom",
                    componentCode = "PROF_DED",
                    componentName = "Configured Deduction",
                    category = SalaryComponentCategory.DEDUCTION.name,
                    calculationType = SalaryCalcType.PERCENTAGE_OF_GROSS.name,
                    configuredValue = "10",
                ),
            ),
        )
        val summary = SalaryCalculationEngine.summarizeEmployeePeriodInputs(
            employee = emp,
            period = period,
            config = cfg,
            attendanceRecords = listOf(
                GpsAttendanceRecord(
                    id = "att_1",
                    employeeId = emp.id,
                    attendanceDateIso = "2027-01-02",
                    attendanceStatus = AttendanceRecordStatus.PRESENT.name,
                ),
                GpsAttendanceRecord(
                    id = "att_2",
                    employeeId = emp.id,
                    attendanceDateIso = "2027-01-03",
                    attendanceStatus = AttendanceRecordStatus.PENDING_VALIDATION.name,
                ),
                GpsAttendanceRecord(
                    id = "att_3",
                    employeeId = emp.id,
                    attendanceDateIso = "2027-01-04",
                    attendanceStatus = AttendanceRecordStatus.ABSENT.name,
                ),
            ),
            correctionRequests = emptyList(),
            leaveApplications = listOf(
                LeaveApplication(
                    id = "lv_unpaid_ok",
                    employeeId = emp.id,
                    requestStatus = LeaveRequestStatus.APPROVED.name,
                    fromDate = "2027-01-05",
                    toDate = "2027-01-05",
                    totalCalendarDays = 1,
                    applicableLeaveDays = 1.0,
                    paid = false,
                ),
                LeaveApplication(
                    id = "lv_pending",
                    employeeId = emp.id,
                    requestStatus = LeaveRequestStatus.PENDING_ADMIN_APPROVAL.name,
                    fromDate = "2027-01-06",
                    toDate = "2027-01-07",
                    totalCalendarDays = 2,
                    applicableLeaveDays = 2.0,
                    paid = false,
                ),
            ),
            overtimeApplications = listOf(
                OvertimeApplication(
                    id = "ot_ok",
                    employeeId = emp.id,
                    otDate = "2027-01-08",
                    requestStatus = OvertimeRequestStatus.APPROVED.name,
                    billableMinutes = 120,
                    calculatedAmountPaise = 100000L, // INR 1000.00
                    payrollProcessed = false,
                ),
                OvertimeApplication(
                    id = "ot_dup",
                    employeeId = emp.id,
                    otDate = "2027-01-09",
                    requestStatus = OvertimeRequestStatus.APPROVED.name,
                    billableMinutes = 60,
                    calculatedAmountPaise = 50000L,
                    payrollProcessed = true,
                ),
                OvertimeApplication(
                    id = "ot_pend",
                    employeeId = emp.id,
                    otDate = "2027-01-10",
                    requestStatus = OvertimeRequestStatus.PENDING_HR_VERIFICATION.name,
                    billableMinutes = 180,
                    calculatedAmountPaise = 150000L,
                ),
            ),
            outdoorDutyRequests = listOf(
                // Already has normal attendance on 2027-01-02 -> MUST NOT double count
                OutdoorDutyRequest(
                    id = "od_overlap",
                    employeeId = emp.id,
                    dutyDateIso = "2027-01-02",
                    status = "COMPLETED",
                ),
                // Separate completed OD day -> counted once
                OutdoorDutyRequest(
                    id = "od_ok",
                    employeeId = emp.id,
                    dutyDateIso = "2027-01-11",
                    status = "COMPLETED",
                ),
                // Pending OD -> excluded
                OutdoorDutyRequest(
                    id = "od_pend",
                    employeeId = emp.id,
                    dutyDateIso = "2027-01-12",
                    status = "PENDING_HR_VERIFICATION",
                ),
            ),
            holidayRecords = emptyList(),
            resolvedHolidays = emptyList(),
            weeklyOffPolicies = emptyList(),
            rotationPatterns = emptyList(),
            weeklyOffExceptions = emptyList(),
            adjustmentRefs = emptyList(),
        )
        assertEquals("1.00", summary.unpaidLeaveDays) // pending leave excluded
        assertEquals(120, summary.approvedOtMinutes) // processed & pending OT excluded
        assertEquals("1000.00", summary.otEarnings)
        assertEquals(1, summary.outdoorDutyDays) // overlapping & pending OD excluded
        assertEquals("1.00", summary.absentDays)

        val loans = listOf(
            ApprovedLoanRecoveryItem(
                loanRefId = "loan_1",
                employeeId = emp.id,
                label = "Medical Loan",
                monthlyRecoveryAmount = "5000.00",
                outstandingBalance = "1200.00", // caps recovery at 1200.00
                recoveryStartPeriodCode = "2026-04",
                approved = true,
            ),
            ApprovedLoanRecoveryItem(
                loanRefId = "loan_dup",
                employeeId = emp.id,
                label = "Advance",
                monthlyRecoveryAmount = "500.00",
                outstandingBalance = "500.00",
                recoveryStartPeriodCode = "2026-04",
                approved = true,
            ),
        )
        val res = SalaryCalculationEngine.calculateEmployeePayroll(
            hospitalId = "hosp_1",
            payrollRunId = "pr_1",
            employee = emp,
            structure = structure,
            period = period,
            config = cfg,
            summary = summary,
            activeComponentsById = emptyMap(),
            approvedLoans = loans,
            alreadyRecoveredLoanIds = setOf("loan_dup"),
        )
        assertNull(res.error)
        val rec = res.record
        // Basic 31000 + HRA 12400 + MED 2000 + Formula 1550 + OT 1000 = 47950.00
        assertEquals("47950.00", rec.grossSalary)
        assertEquals(4795000L, rec.grossPaise)
        // Deductions: 10% gross (4795.00) + 1 unpaid leave (1000.00) + 1 absent (1000.00) + loan capped (1200.00) = 7995.00
        assertEquals("7995.00", rec.totalDeductions)
        assertEquals("39955.00", rec.netSalary)
        assertEquals(3995500L, rec.netPaise)
        assertEquals("1200.00", rec.loanRecoveryAmount)
        assertEquals(listOf("loan_1"), rec.loanRecoveryRefs)
    }

    @Test
    fun workflowGuards_sodSelfApprovalRejectionRemarksAndHoldBlocksPaid() {
        val cfg = baseConfig()
        val run = PayrollRun(
            id = "pr_1",
            status = PayrollWorkflowStatus.PENDING_HR_VERIFICATION.name,
            approvalModeSnapshot = PayrollApprovalMode.HR_THEN_ADMIN.name,
            generatedByUid = "uid_gen",
        )
        assertNotNull(SalaryCalculationEngine.canVerifyRun(run, "uid_gen", true, cfg))
        assertNull(SalaryCalculationEngine.canVerifyRun(run, "uid_hr", true, cfg))
        assertNotNull(SalaryCalculationEngine.validateRejection(run, "no"))
        assertNull(SalaryCalculationEngine.validateRejection(run, "Missing overtime source reference."))

        val held = PayrollEmployeeRecord(
            employeeId = "emp_1",
            onHold = true,
            approvalStatus = PayrollWorkflowStatus.FINALIZED.name,
            paymentStatus = PayrollWorkflowStatus.ON_HOLD.name,
        )
        assertNotNull(SalaryCalculationEngine.canMarkPaid(held))
        assertNull(SalaryCalculationEngine.canMarkPaid(held.copy(onHold = false, paymentStatus = PayrollWorkflowStatus.PAYMENT_PENDING.name)))
    }

    @Test
    fun kpisReportsAndCsvSanitization_coverAll12ReportsAndNeutralizeFormulaInjection() {
        val runs = listOf(
            PayrollRun(
                id = "pr_1",
                periodCode = "2027-01",
                status = PayrollWorkflowStatus.PENDING_ADMIN_APPROVAL.name,
                totalGross = "47950.00",
                totalDeductions = "7995.00",
                totalNet = "39955.00",
                failedEmployees = listOf("EMP-9: Missing structure"),
            ),
        )
        val records = listOf(
            PayrollEmployeeRecord(
                employeeId = "emp_1",
                employeeCode = "EMP-001",
                employeeName = "=SUM(A1:A2)",
                departmentId = "dept_icu",
                periodCode = "2027-01",
                basicSalary = "31000.00",
                grossSalary = "47950.00",
                totalDeductions = "7995.00",
                netSalary = "39955.00",
                otEarnings = "1000.00",
                approvedOtMinutes = 120,
                paymentStatus = PayrollWorkflowStatus.PAYMENT_PENDING.name,
            ),
        )
        val holds = listOf(
            SalaryHoldRecord(
                employeeCode = "EMP-001",
                employeeName = "Dr. Meera",
                action = "HOLD",
                periodCode = "2027-01",
                reason = "Audit check",
            ),
        )
        val kpis = SalaryCalculationEngine.computeKpis(5, runs, records)
        assertEquals(5, kpis.totalEmployees)
        assertEquals(1, kpis.payrollGenerated)
        assertEquals(1, kpis.pendingApprovals)
        assertEquals("39955.00", kpis.totalNet)

        PayrollReportType.entries.forEach { rt ->
            val rows = SalaryCalculationEngine.buildReport(rt, runs, records, holds, mapOf("dept_icu" to "ICU"))
            assertTrue("Expected rows for $rt", rows.isNotEmpty())
        }

        val csvCell = SalaryCalculationEngine.sanitizeCsvCell("=cmd|' /C calc'!A0")
        assertTrue(csvCell.startsWith("\"'="))
        val csv = SalaryCalculationEngine.buildCsv(PayrollReportType.EMPLOYEE_WISE_SALARY, SalaryCalculationEngine.buildReport(PayrollReportType.EMPLOYEE_WISE_SALARY, runs, records, holds))
        assertTrue(csv.contains("\"'=SUM(A1:A2)\""))
    }

    @Test
    fun composeScreens_renderAdminAndEmployeePayrollTabs() {
        composeRule.setContent {
            MedStaffTheme {
                AdminPayrollDashboardScreen(
                    state = PayrollUiState(
                        adminTab = PayrollAdminTab.DASHBOARD,
                        access = PayrollCallerAccess(uid = "adm", isAdmin = true),
                    ),
                    onSelectTab = {}, onUpdateSearch = {}, onUpdatePolicyForm = {}, onSavePolicy = {},
                    onUpdateComponentForm = {}, onSaveComponent = {}, onToggleComponentActive = {},
                    onUpdateStructureForm = {}, onSaveStructure = {}, onUpdatePeriodForm = {},
                    onCreatePeriod = {}, onSelectPeriod = {}, onUpdatePeriodStatus = { _, _, _ -> },
                    onSelectRun = {}, onPreviewGenerate = {}, onConfirmGenerate = {}, onDismissPreview = {},
                    onSubmitRun = {}, onVerifyRun = { _, _ -> }, onApproveRun = { _, _ -> },
                    onRejectRun = { _, _ -> }, onFinalizeRun = {}, onHoldSalary = { _, _, _ -> },
                    onReleaseSalary = { _, _ -> }, onMarkPaid = {}, onSelectReportType = {},
                    onExportCsv = {}, onDismissCsv = {}, onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("payroll_admin_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("payroll_tab_dashboard").assertIsDisplayed()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(1)
        composeRule.onNodeWithTag("payroll_save_policy_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun composeEmployeeScreen_rendersSelfServiceTabs() {
        composeRule.setContent {
            MedStaffTheme {
                EmployeeSalaryScreen(
                    state = PayrollUiState(employeeTab = PayrollEmployeeTab.SUMMARY),
                    onSelectTab = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("payroll_employee_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("payroll_emp_tab_summary").assertIsDisplayed()
    }
}
