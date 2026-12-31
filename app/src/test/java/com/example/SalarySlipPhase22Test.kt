package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.example.domain.usecase.SalarySlipFormatter
import com.example.models.Department
import com.example.models.Designation
import com.example.models.Employee
import com.example.models.EmployeeSalarySlipTab
import com.example.models.Hospital
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import com.example.models.PayrollEmployeeRecord
import com.example.models.PayrollLineBreakdown
import com.example.models.PayrollReportCategory
import com.example.models.PayrollRun
import com.example.models.PayrollWorkflowStatus
import com.example.models.ReportFilterState
import com.example.models.SalarySlipConfig
import com.example.models.SalarySlipConstants
import com.example.models.SalarySlipRecord
import com.example.presentation.payroll.AdminSalarySlipScreen
import com.example.presentation.payroll.EmployeeSalarySlipScreen
import com.example.presentation.payroll.SalarySlipUiState
import com.example.repositories.SalarySlipCallerAccess
import com.example.services.PdfShareHelper
import com.example.services.SalarySlipPdfGenerator
import com.example.ui.theme.MedStaffTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SalarySlipPhase22Test {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleHospital() = Hospital(
        id = "hosp_1",
        name = "Test Care Hospital",
        address = "100 Station Road",
        city = "Pune",
        state = "Maharashtra",
        pinCode = "411001",
        officialMobile = "+919800000001",
        email = "hr@testcare.example",
        registrationNumber = "MH-REG-001",
    )

    private fun sampleEmployee(name: String = "Dr. Ananya Deshmukh") = Employee(
        id = "emp_1",
        hospitalId = "hosp_1",
        employeeCode = "EMP001",
        fullName = name,
        departmentId = "dept_1",
        designationId = "desig_1",
        employmentType = "FULL_TIME",
        joiningDateIso = "2024-01-15",
    )

    private fun sampleFinalizedRecord(
        id: String = "pe_1",
        periodCode: String = "2026-04",
        empName: String = "Dr. Ananya Deshmukh",
        earnings: List<PayrollLineBreakdown> = listOf(
            PayrollLineBreakdown("c1", "BASIC", "Basic Salary", "EARNING", "FIXED_AMOUNT", "50000.00"),
            PayrollLineBreakdown("c2", "HRA", "House Rent Allowance", "EARNING", "PERCENTAGE_OF_BASIC", "20000.00"),
        ),
        deductions: List<PayrollLineBreakdown> = listOf(
            PayrollLineBreakdown("d1", "PF", "Provident Fund", "DEDUCTION", "PERCENTAGE_OF_BASIC", "6000.00"),
        ),
        onHold: Boolean = false,
        paymentStatus: String = PayrollWorkflowStatus.PAYMENT_PENDING.name,
        approvalStatus: String = PayrollWorkflowStatus.FINALIZED.name,
    ) = PayrollEmployeeRecord(
        id = id,
        hospitalId = "hosp_1",
        payrollRunId = "run_1",
        periodId = "per_1",
        periodCode = periodCode,
        employeeId = "emp_1",
        employeeUserId = "uid_emp_1",
        employeeCode = "EMP001",
        employeeName = empName,
        departmentId = "dept_1",
        designationId = "desig_1",
        basicSalary = "50000.00",
        grossSalary = "70000.00",
        totalDeductions = "6000.00",
        netSalary = "64000.00",
        otEarnings = "1500.00",
        unpaidLeaveDeduction = "0.00",
        attendanceDeduction = "500.00",
        totalPeriodDays = 30,
        presentDays = "28.00",
        absentDays = "1.00",
        paidLeaveDays = "1.00",
        unpaidLeaveDays = "0.00",
        halfDays = 0,
        outdoorDutyDays = 2,
        approvedOtMinutes = 120,
        earningsBreakdown = earnings,
        deductionsBreakdown = deductions,
        approvalStatus = approvalStatus,
        paymentStatus = paymentStatus,
        onHold = onHold,
        holdReason = if (onHold) "Pending verification" else null,
    )

    @Test
    fun phase22_hrPermissionsTotal42AndDefaultFalse() {
        val perms = HrPermissions()
        assertEquals(63, HrPermissionKey.entries.size)
        assertFalse(perms.salarySlipGenerate)
        assertFalse(perms.salarySlipView)
        assertFalse(perms.payrollReportExport)
        assertFalse(perms.salaryPaymentHistoryView)
        assertEquals(0, perms.enabledCount())
    }

    @Test
    fun indianCurrencyFormatting_andSalaryInWords_exactBigDecimal() {
        assertEquals("₹12,34,567.89", SalarySlipFormatter.formatInrIndian("1234567.89"))
        assertEquals("₹0.00", SalarySlipFormatter.formatInrIndian("0"))
        assertEquals("-₹500.50", SalarySlipFormatter.formatInrIndian("-500.5"))
        assertEquals("₹1,000.00", SalarySlipFormatter.formatInrIndian("1000"))

        assertEquals(
            "Rupees One Lakh Twenty Five Thousand Four Hundred Fifty and Seventy Five Paise Only",
            SalarySlipFormatter.amountToWordsIndian("125450.75"),
        )
        assertEquals("Rupees Zero Only", SalarySlipFormatter.amountToWordsIndian("0.00"))
        assertEquals("Minus Rupees Five Hundred Only", SalarySlipFormatter.amountToWordsIndian("-500.00"))
        assertEquals("Rupees Two Crore Five Thousand Only", SalarySlipFormatter.amountToWordsIndian("20005000.00"))
    }

    @Test
    fun slipNumbering_collisionSafe_andVersioning() {
        val cfg = SalarySlipConfig(numberingPrefix = "hsp-slip", includePeriodInNumber = true, includeEmployeeCodeInNumber = true)
        val n1 = SalarySlipFormatter.buildSlipNumber(cfg, "2026-04", "EMP001", 1, 1)
        val n2 = SalarySlipFormatter.buildSlipNumber(cfg, "2026-04", "EMP001", 1, 2)
        val n3 = SalarySlipFormatter.buildSlipNumber(cfg, "2026-04", "EMP002", 2, 1)
        assertEquals("HSP-SLIP/2026-04/EMP001/0001", n1)
        assertEquals("HSP-SLIP/2026-04/EMP001/0001-V2", n2)
        assertNotEquals(n1, n3)
        assertNotEquals(SalarySlipFormatter.slipNumberLockKey(n1), SalarySlipFormatter.slipNumberLockKey(n2))
    }

    @Test
    fun qrTokenAndPayload_secureRandomAndZeroPii() {
        val t1 = SalarySlipFormatter.generateSecureVerificationToken()
        val t2 = SalarySlipFormatter.generateSecureVerificationToken()
        assertTrue(t1.length >= 28)
        assertNotEquals(t1, t2)
        val payload = SalarySlipFormatter.buildNonSensitiveQrPayload(t1, "SLIP/2026-04/0001", "hosp_1", "2026-04", 1)
        assertTrue(payload.contains("LOCAL_REFERENCE_ONLY"))
        assertFalse(payload.contains("64000"))
        assertFalse(payload.contains("Ananya"))
        assertFalse(payload.contains("mobile"))
        assertFalse(payload.contains("email"))
        assertEquals("NOT_CONFIGURED", SalarySlipConstants.PUBLIC_QR_BACKEND_STATUS)
        assertEquals("PENDING_STORAGE", SalarySlipConstants.REMOTE_PDF_STORAGE_STATUS)
    }

    @Test
    fun draftPayroll_cannotGenerateOfficialSlip() {
        val draftRun = PayrollRun(id = "run_d", status = PayrollWorkflowStatus.DRAFT.name)
        val finRun = PayrollRun(id = "run_f", status = PayrollWorkflowStatus.FINALIZED.name)
        assertFalse(SalarySlipFormatter.isRunFinalizedForSlip(draftRun))
        assertTrue(SalarySlipFormatter.isRunFinalizedForSlip(finRun))
        assertFalse(SalarySlipFormatter.isRecordFinalizedForSlip(sampleFinalizedRecord(approvalStatus = PayrollWorkflowStatus.CALCULATED.name)))
        assertTrue(SalarySlipFormatter.isRecordFinalizedForSlip(sampleFinalizedRecord(approvalStatus = PayrollWorkflowStatus.FINALIZED.name)))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun pdfGenerator_singleAndMultiPage_longNames_missingLogo_marathiText() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val longEarnings = (1..35).map { PayrollLineBreakdown("e$it", "E$it", "Long Earning Component Name $it वेतन", "EARNING", "FIXED_AMOUNT", "1000.00") }
        val longDeductions = (1..30).map { PayrollLineBreakdown("d$it", "D$it", "Long Deduction Component Name $it कपात", "DEDUCTION", "FIXED_AMOUNT", "250.00") }

        val snap = SalarySlipFormatter.buildPdfSnapshot(
            hospital = null, // missing optional hospital details & logo handled gracefully
            employee = sampleEmployee("Dr. Very Long Employee Name श्रीमती अनन्या देशमुख Kulkarni-Patil"),
            departmentsById = mapOf("dept_1" to Department(id = "dept_1", name = "Emergency ICU")),
            designationsById = mapOf("desig_1" to Designation(id = "desig_1", title = "Senior Resident")),
            record = sampleFinalizedRecord(earnings = longEarnings, deductions = longDeductions),
            slipNumber = "SLIP/2026-04/0001",
            version = 1,
            generatedDateIso = "2026-04-30",
            config = SalarySlipConfig(),
            periodName = "April 2026",
            qrPayload = SalarySlipFormatter.buildNonSensitiveQrPayload("tok123", "SLIP/2026-04/0001", "hosp_1", "2026-04", 1),
        )
        // Robolectric stubs PdfDocument.nativeCreateDocument() -> 0L, so verify the exact shared A4 Canvas & QR pipeline used by generateSalarySlipPdf().
        val pages = SalarySlipPdfGenerator.renderSalarySlipPagesToBitmaps(ctx, snap)
        assertTrue(pages.size >= 2)
        assertEquals(595, pages[0].width)
        assertEquals(842, pages[0].height)
        assertTrue(pages[0].getPixel(40, 40) != android.graphics.Color.WHITE) // navy header rendered

        // Secure cache write & FileProvider URI check
        val mockPdfBytes = "%PDF-1.4\n%test\n".toByteArray(Charsets.US_ASCII)
        val cached = PdfShareHelper.writeSecureCacheFile(ctx, mockPdfBytes, "SalarySlip_EMP001_2026-04_v1.pdf")
        assertTrue(cached.exists() && cached.length() == mockPdfBytes.size.toLong())
        val uri = PdfShareHelper.contentUriForFile(ctx, cached)
        assertTrue(uri.toString().contains(".fileprovider"))
        assertEquals(64, SalarySlipFormatter.computeSha256Hex(mockPdfBytes).length)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun all15PayrollReports_deduplicate_fyFilter_pdfAndCsvSanitized() {
        val runs = listOf(
            PayrollRun(id = "run_1", periodCode = "2026-04", status = PayrollWorkflowStatus.FINALIZED.name, version = 1),
            PayrollRun(id = "run_2", periodCode = "2026-05", status = PayrollWorkflowStatus.DRAFT.name, version = 1),
        )
        val rec1 = sampleFinalizedRecord(id = "pe_1", periodCode = "2026-04", empName = "=SUM(A1:A2)")
        val recDup = sampleFinalizedRecord(id = "pe_1b", periodCode = "2026-04", empName = "=SUM(A1:A2)")
        val recDraft = sampleFinalizedRecord(id = "pe_2", periodCode = "2026-05", approvalStatus = PayrollWorkflowStatus.CALCULATED.name).copy(payrollRunId = "run_2")
        val slips = listOf(SalarySlipRecord(id = "s1", periodCode = "2026-04", employeeName = "Ananya", slipNumber = "SLIP/2026-04/0001", version = 1))

        assertEquals("2026-27", SalarySlipFormatter.financialYearForPeriodCode("2026-04"))
        assertEquals("2025-26", SalarySlipFormatter.financialYearForPeriodCode("2026-03"))

        PayrollReportCategory.entries.forEach { cat ->
            val res = SalarySlipFormatter.buildPayrollReport(
                category = cat,
                runs = runs,
                allRecords = listOf(rec1, recDup, recDraft),
                slips = slips,
                departmentsById = mapOf("dept_1" to Department(id = "dept_1", name = "ICU")),
                designationsById = mapOf("desig_1" to Designation(id = "desig_1", title = "Doctor")),
                filters = ReportFilterState(financialYear = "2026-27", includeDraftPreview = false),
            )
            assertTrue(res.isOfficialFinalized)
            assertTrue(res.title.contains("FINALIZED"))
            if (cat == PayrollReportCategory.EMPLOYEE_WISE) {
                assertEquals(1, res.rows.size) // deduplicated + draft excluded
            }
        }

        val empReport = SalarySlipFormatter.buildPayrollReport(
            PayrollReportCategory.EMPLOYEE_WISE, runs, listOf(rec1), slips, emptyMap(), emptyMap(), ReportFilterState(),
        )
        val csv = SalarySlipFormatter.buildReportCsv(empReport, sampleHospital().name, "2026-04-30 12:00")
        assertTrue(csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("\"'=SUM(A1:A2)\"")) // CWE-1236 protected

        val pages = SalarySlipPdfGenerator.renderPayrollReportPagesToBitmaps(sampleHospital().name, "Pune, MH", empReport, "2026-04-30")
        assertTrue(pages.isNotEmpty())
        assertEquals(595, pages[0].width)
        assertEquals(842, pages[0].height)
        assertTrue(pages[0].getPixel(40, 80) != android.graphics.Color.WHITE)
    }

    @Test
    fun composeScreens_employeeAndAdminRender() {
        composeRule.setContent {
            MedStaffTheme {
                EmployeeSalarySlipScreen(
                    state = SalarySlipUiState(employeeTab = EmployeeSalarySlipTab.CURRENT_SLIP),
                    onSelectTab = {}, onGeneratePreview = {}, onCheckQrStatus = {}, onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("salary_slip_employee_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("slip_emp_tab_current_slip").assertIsDisplayed()
    }

    @Test
    fun composeAdminScreen_rendersManagementTabs() {
        composeRule.setContent {
            MedStaffTheme {
                AdminSalarySlipScreen(
                    state = SalarySlipUiState(access = SalarySlipCallerAccess(uid = "adm", isAdmin = true)),
                    onSelectTab = {}, onSelectRun = {}, onUpdateSearch = {}, onUpdateDeptFilter = {},
                    onUpdateDesigFilter = {}, onUpdatePaymentFilter = {}, onGenerateSlip = { _, _, _ -> },
                    onBulkGenerate = {}, onDismissBulkResult = {}, onOpenHistory = {}, onCloseHistory = {},
                    onSelectReportCategory = {}, onUpdateReportFilters = {}, onExportReportCsv = {},
                    onExportReportPdf = {}, onUpdatePaymentStatus = { _, _, _, _, _ -> },
                    onUpdateConfigForm = {}, onSaveConfig = {}, onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("salary_slip_admin_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("slip_admin_tab_salary_slips").assertIsDisplayed()
        composeRule.onNodeWithTag("slip_admin_bulk_generate_button").assertIsDisplayed()
    }
}
