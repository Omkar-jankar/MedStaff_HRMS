package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.example.domain.usecase.ExitCalculationEngine
import com.example.models.AssetReturnRecord
import com.example.models.AssetReturnStatus
import com.example.models.ClearanceStatus
import com.example.models.Employee
import com.example.models.EmployeeExitRecord
import com.example.models.EmploymentStatus
import com.example.models.ExitBuyoutSalaryBasis
import com.example.models.ExitClearanceItem
import com.example.models.ExitDocumentType
import com.example.models.ExitInterviewResponse
import com.example.models.ExitLoanRecoveryRule
import com.example.models.ExitPolicyFormInput
import com.example.models.ExitPolicyStatus
import com.example.models.ExitReportType
import com.example.models.FinalSettlementRecord
import com.example.models.HandoverTask
import com.example.models.HandoverTaskStatus
import com.example.models.HolidayRecord
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import com.example.models.LoanAccount
import com.example.models.LoanTransactionType
import com.example.models.NoticeDayCalculationMode
import com.example.models.NoticePeriodRecord
import com.example.models.NoticePeriodUnit
import com.example.models.ResignationApplication
import com.example.models.ResignationPolicy
import com.example.models.ResignationStatus
import com.example.models.ResignationSubmitInput
import com.example.models.SalaryStructure
import com.example.models.SalaryStructureLine
import com.example.presentation.exit.AdminExitScreen
import com.example.presentation.exit.EmployeeExitScreen
import com.example.presentation.exit.ExitUiState
import com.example.services.ExitDocumentPdfGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExitManagementPhase24Test {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun phase24_hrPermissionsTotal63AndAllDefaultFalse() {
        val perms = HrPermissions()
        assertEquals(63, HrPermissionKey.entries.size)
        assertEquals(0, perms.enabledCount())
        assertFalse(perms.resignationPolicyMgmt)
        assertFalse(perms.resignationReviewMgmt)
        assertFalse(perms.resignationApprovalMgmt)
        assertFalse(perms.noticePeriodMgmt)
        assertFalse(perms.handoverMgmt)
        assertFalse(perms.assetReturnMgmt)
        assertFalse(perms.exitInterviewMgmt)
        assertFalse(perms.exitClearanceMgmt)
        assertFalse(perms.finalSettlementMgmt)
        assertFalse(perms.exitDocumentMgmt)
        assertFalse(perms.exitReportView)
    }

    @Test
    fun phase24_policyValidationAndDuplicatePrevention() {
        val badBuyout = ExitPolicyFormInput(
            policyCode = "STD",
            name = "Standard Exit",
            standardNoticeValue = 30,
            noticeBuyoutAllowed = true,
            buyoutDailyDivisor = "0",
        )
        assertFalse(ExitCalculationEngine.validatePolicy(badBuyout).isValid)

        val goodPolicy = ResignationPolicy(
            id = "pol_1",
            policyCode = "STD",
            name = "Standard Exit",
            enabled = true,
            status = ExitPolicyStatus.ACTIVE.name,
            standardNoticeValue = 30,
            minServiceMonths = 6,
            withdrawalAllowed = true,
            withdrawalDeadlineDaysBeforeLwd = 7,
        )
        val emp = Employee(
            id = "emp_1",
            userId = "uid_1",
            employeeCode = "E001",
            fullName = "Dr. A",
            joiningDateIso = "2024-01-01",
            employmentStatus = EmploymentStatus.ACTIVE.name,
            active = true,
        )
        val input = ResignationSubmitInput("emp_1", "pol_1", "2026-04-01", "Career", "Moving to another city")
        assertTrue(ExitCalculationEngine.validateResignationSubmission(input, emp, goodPolicy, emptyList()).isValid)

        // Duplicate active application blocked
        val existing = ResignationApplication(id = "r1", employeeId = "emp_1", status = ResignationStatus.PENDING_HR_REVIEW.name)
        assertFalse(ExitCalculationEngine.validateResignationSubmission(input, emp, goodPolicy, listOf(existing)).isValid)

        // Withdrawal deadline enforced
        val app = ResignationApplication(
            id = "r1",
            status = ResignationStatus.APPROVED.name,
            proposedLastWorkingDateIso = "2026-05-01",
            policySnapshot = goodPolicy.toSnapshotMap(),
        )
        assertTrue(ExitCalculationEngine.canWithdrawResignation(app, app.policySnapshot, "2026-04-20").isValid)
        assertFalse(ExitCalculationEngine.canWithdrawResignation(app, app.policySnapshot, "2026-04-28").isValid)
    }

    @Test
    fun phase24_noticePeriodMonthEndLeapYearAndWorkingDays() {
        // Leap year month-end clamping: 2024-01-31 + 1 month -> 2024-02-29
        assertEquals("2024-02-29", ExitCalculationEngine.addMonthsClampedIso("2024-01-31", 1))
        // Common year month-end clamping: 2025-01-31 + 1 month -> 2025-02-28
        assertEquals("2025-02-28", ExitCalculationEngine.addMonthsClampedIso("2025-01-31", 1))

        val calResult = ExitCalculationEngine.calculateNoticePeriod(
            startDateIso = "2026-04-01",
            requiredValue = 30,
            unit = NoticePeriodUnit.DAYS,
            calcMode = NoticeDayCalculationMode.CALENDAR_DAYS,
            todayIso = "2026-04-11",
        )
        assertEquals(30, calResult.requiredDays)
        assertEquals("2026-05-01", calResult.expectedLastWorkingDateIso)
        assertEquals(10, calResult.servedDays)
        assertEquals(20, calResult.remainingDays)

        // Working-day calculation skips configured holiday
        val holiday = HolidayRecord(id = "h1", name = "Founders Day", dateIso = "2026-04-02", scopeType = "HOSPITAL", status = "ACTIVE")
        val workResult = ExitCalculationEngine.calculateNoticePeriod(
            startDateIso = "2026-04-01",
            requiredValue = 3,
            unit = NoticePeriodUnit.DAYS,
            calcMode = NoticeDayCalculationMode.WORKING_DAYS,
            todayIso = "2026-04-01",
            holidays = listOf(holiday),
        )
        assertEquals("2026-04-05", workResult.expectedLastWorkingDateIso)
    }

    @Test
    fun phase24_bigDecimalBuyoutAndFinalSettlementWithLoanRule() {
        val structure = SalaryStructure(
            id = "ss_1",
            employeeId = "emp_1",
            earnings = listOf(
                SalaryStructureLine(componentCode = "BASIC", componentName = "Basic", category = "EARNING", estimatedAmount = "30000.00"),
                SalaryStructureLine(componentCode = "HRA", componentName = "HRA", category = "EARNING", estimatedAmount = "15000.00"),
            ),
        )
        val policySnap = mapOf(
            "noticeBuyoutAllowed" to "true",
            "buyoutSalaryBasis" to ExitBuyoutSalaryBasis.GROSS_MONTHLY.name,
            "buyoutDailyDivisor" to "30",
            "buyoutRoundingMode" to "HALF_UP",
            "leaveEncashmentEnabled" to "true",
            "loanRecoveryRule" to ExitLoanRecoveryRule.MANUAL_SELECTION.name,
            "settlementRoundingMode" to "HALF_UP",
        )
        val buyout = ExitCalculationEngine.calculateNoticeBuyout(policySnap, unservedDays = 10, salaryStructure = structure)
        assertTrue(buyout.allowed)
        assertEquals(BigDecimal("15000.00"), buyout.finalAmount)

        val loan = LoanAccount(
            id = "ln_1",
            loanNumber = "LN-001",
            transactionType = LoanTransactionType.LOAN.name,
            totalOutstanding = "20000.00",
        )
        // MANUAL_SELECTION never auto-deducts full balance without explicit approval
        val outNoManual = ExitCalculationEngine.calculateFinalSettlement(
            ExitCalculationEngine.SettlementCalculationInput(
                policySnapshot = policySnap,
                pendingSalaryAmount = BigDecimal("25000.00"),
                approvedOtAmount = BigDecimal("1500.00"),
                eligibleLeaveDays = BigDecimal("2.0"),
                leaveEncashmentDailyBase = BigDecimal("1000.00"),
                noticeBuyoutAmount = buyout.finalAmount,
                loans = listOf(loan),
            ),
        )
        assertEquals(BigDecimal("0.00"), outNoManual.loanRecoveryAmount)
        assertEquals(BigDecimal("28500.00"), outNoManual.totalEarnings)
        assertEquals(BigDecimal("15000.00"), outNoManual.totalDeductions)
        assertEquals(BigDecimal("13500.00"), outNoManual.netPayable)
    }

    @Test
    fun phase24_exitCompletionGateBlocksPendingMandatoryItems() {
        val exit = EmployeeExitRecord(
            id = "ex_1",
            handoverMandatory = true,
            assetReturnMandatory = true,
            exitInterviewMandatory = true,
            noDuesClearanceMandatory = true,
            exitStatus = ResignationStatus.APPROVED.name,
        )
        val blocked = ExitCalculationEngine.evaluateExitCompletionGate(
            exit = exit,
            handovers = listOf(HandoverTask(id = "h1", exitId = "ex_1", mandatory = true, status = HandoverTaskStatus.PENDING.name)),
            assets = listOf(AssetReturnRecord(id = "a1", exitId = "ex_1", mandatory = true, status = AssetReturnStatus.DAMAGED.name)),
            interview = null,
            clearances = listOf(ExitClearanceItem(id = "c1", exitId = "ex_1", mandatory = true, status = ClearanceStatus.PENDING.name)),
        )
        assertFalse(blocked.canComplete)
        assertEquals(4, blocked.blockingReasons.size)

        val ready = ExitCalculationEngine.evaluateExitCompletionGate(
            exit = exit,
            handovers = listOf(HandoverTask(id = "h1", exitId = "ex_1", mandatory = true, status = HandoverTaskStatus.APPROVED.name)),
            assets = listOf(AssetReturnRecord(id = "a1", exitId = "ex_1", mandatory = true, status = AssetReturnStatus.RETURNED.name)),
            interview = ExitInterviewResponse(id = "i1", exitId = "ex_1", submitted = true),
            clearances = listOf(ExitClearanceItem(id = "c1", exitId = "ex_1", mandatory = true, status = ClearanceStatus.CLEARED.name)),
        )
        assertTrue(ready.canComplete)
    }

    @Test
    fun phase24_all15ReportsAndCsvFormulaSanitization() {
        val app = ResignationApplication(
            id = "r1",
            applicationNumber = "RES-001",
            employeeName = "=CMD|'/C calc'!A0",
            departmentId = "d1",
            resignationDateIso = "2026-04-01",
            proposedLastWorkingDateIso = "2026-05-01",
            reasonCategory = "Relocation",
            status = ResignationStatus.SUBMITTED.name,
        )
        val exit = EmployeeExitRecord(id = "ex_1", exitNumber = "EXIT-1", employeeName = "Alice", departmentId = "d1", expectedLastWorkingDateIso = "2026-05-01", exitStatus = ResignationStatus.APPROVED.name)
        val notice = NoticePeriodRecord(id = "n1", employeeName = "Alice", startDateIso = "2026-04-01", requiredDays = 30, buyoutAmount = "5000.00", buyoutRequested = true)
        val st = FinalSettlementRecord(id = "s1", settlementNumber = "FNF-1", employeeName = "Alice", totalEarnings = "30000.00", totalDeductions = "5000.00", netPayable = "25000.00", loanRecoveryAmount = "5000.00")

        ExitReportType.entries.forEach { rt ->
            val rep = ExitCalculationEngine.buildReport(
                type = rt,
                periodLabel = "2026-04",
                applications = listOf(app),
                exits = listOf(exit),
                notices = listOf(notice),
                handovers = emptyList(),
                assets = emptyList(),
                clearances = emptyList(),
                settlements = listOf(st),
                interviews = listOf(ExitInterviewResponse(id = "i1", employeeName = "Alice", confidentialComments = "SECRET_NEVER_IN_REPORT", submitted = true)),
            )
            val csv = ExitCalculationEngine.buildReportCsv(rep, "City Hospital", "2026-04-10")
            assertFalse(csv.contains("SECRET_NEVER_IN_REPORT"))
            if (rt == ExitReportType.RESIGNATION_SUMMARY) {
                assertTrue("Formula must be neutralized with leading apostrophe", csv.contains("'=CMD"))
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun phase24_exitDocumentPdfBitmapRendersCleanly() {
        val payload = ExitDocumentPdfGenerator.ExitDocumentPdfPayload(
            hospitalName = "City Care Hospital",
            hospitalAddress = "Pune, MH",
            documentType = ExitDocumentType.FULL_FINAL_SETTLEMENT_STATEMENT,
            documentNumber = "FNF-2026-001",
            issuedDateIso = "2026-05-01",
            employeeName = "Dr. Meera Joshi",
            employeeCode = "EMP-042",
            departmentName = "ICU",
            designationTitle = "Senior Nurse",
            joiningDateIso = "2022-01-10",
            resignationDateIso = "2026-04-01",
            lastWorkingDateIso = "2026-05-01",
            bodyParagraphs = listOf("Final settlement statement prepared offline using BigDecimal calculations."),
            settlement = FinalSettlementRecord(
                currency = "INR",
                totalEarnings = "45000.00",
                totalDeductions = "5000.00",
                netPayable = "40000.00",
            ),
        )
        val bitmaps = ExitDocumentPdfGenerator.renderExitDocumentPagesToBitmaps(payload)
        assertTrue(bitmaps.isNotEmpty())
        assertEquals(595, bitmaps.first().width)
        assertEquals(842, bitmaps.first().height)
        bitmaps.forEach { it.recycle() }
    }

    @Test
    fun phase24_employeeAndAdminScreensRenderSmoke() {
        composeRule.setContent {
            AdminExitScreen(
                state = ExitUiState(),
                todayIso = "2026-04-10",
                canManagePolicy = true,
                canReview = true,
                canApprove = true,
                canManageNotice = true,
                canManageHandover = true,
                canManageAssets = true,
                canManageInterview = true,
                canManageClearance = true,
                canManageSettlement = true,
                canManageDocuments = true,
                canViewReports = true,
                onBack = {},
                onSavePolicy = {},
                onTogglePolicy = { _, _ -> },
                onSaveInterviewConfig = { _, _, _ -> },
                onHrReview = { _, _, _ -> },
                onAdminDecide = { _, _, _, _ -> },
                onDecideWithdrawal = { _, _, _ -> },
                onUpdateNotice = { _, _, _, _, _, _, _, _ -> },
                onAddHandover = { _, _, _, _, _, _ -> },
                onReviewHandover = { _, _, _ -> },
                onAddAsset = { _, _, _, _, _, _ -> },
                onVerifyAsset = { _, _, _, _, _ -> },
                onAddClearance = { _, _, _, _ -> },
                onUpdateClearance = { _, _, _, _ -> },
                onSaveSettlementDraft = { _, _, _, _, _, _, _ -> },
                onTransitionSettlement = { _, _, _, _, _ -> },
                onCompleteExit = { _, _ -> },
                onReinstate = { _, _ -> },
                onGenerateDoc = { _, _ -> },
                onGenerateReport = {},
                onExportCsv = {},
                onExportPdf = {},
                onSearchChange = {},
                onClearMessages = {},
            )
        }
        composeRule.onNodeWithTag("ex_admin_kpis").assertIsDisplayed()
        composeRule.onNodeWithTag("ex_admin_tabs").assertIsDisplayed()
    }

    @Test
    fun phase24_employeeExitScreenRendersSmoke() {
        composeRule.setContent {
            EmployeeExitScreen(
                state = ExitUiState(isEmployeeMode = true),
                todayIso = "2026-04-10",
                onBack = {},
                onSubmitResignation = {},
                onRequestWithdrawal = { _, _ -> },
                onSubmitHandover = { _, _, _ -> },
                onSubmitInterview = { _, _, _, _, _ -> },
                onGenerateDoc = { _, _ -> },
                onClearMessages = {},
            )
        }
        composeRule.onNodeWithTag("ex_emp_tabs").assertIsDisplayed()
        composeRule.onNodeWithTag("ex_emp_apply_btn").assertIsDisplayed()
    }
}
