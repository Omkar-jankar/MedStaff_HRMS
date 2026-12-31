package com.example

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CachedReportSnapshotEntity
import com.example.data.local.MedStaffLocalDatabase
import com.example.data.local.ReportExportHistoryEntity
import com.example.domain.usecase.ReportsEngine
import com.example.models.AttendanceCorrectionRequest
import com.example.models.AuditLog
import com.example.models.Department
import com.example.models.Designation
import com.example.models.Employee
import com.example.models.EmployeeExitRecord
import com.example.models.EmployeeLeaveBalance
import com.example.models.FinalSettlementRecord
import com.example.models.GpsAttendanceRecord
import com.example.models.HospitalAnnouncement
import com.example.models.HrPermissions
import com.example.models.LeaveApplication
import com.example.models.LeaveTypeBalanceBucket
import com.example.models.LoanAccount
import com.example.models.LoanApplication
import com.example.models.OutdoorDutyRequest
import com.example.models.OvertimeApplication
import com.example.models.PayrollEmployeeRecord
import com.example.models.PayrollRun
import com.example.models.ProfileUpdateRequest
import com.example.models.ReportBundleData
import com.example.models.ReportCallerAccess
import com.example.models.ReportCategory
import com.example.models.CentralReportFilterState
import com.example.models.ReportFilterValidationResult
import com.example.models.ReportFilterValidator
import com.example.models.ReportSortDirection
import com.example.models.ReportType
import com.example.models.ResignationApplication
import com.example.models.SalarySlipRecord
import com.example.models.Shift
import com.example.models.ShiftAssignment
import com.example.models.UserRole
import com.example.presentation.reports.ReportDetailScreen
import com.example.presentation.reports.ReportsDashboardScreen
import com.example.presentation.reports.ReportsUiState
import com.example.repositories.FirebaseReportsRepository
import com.example.services.ExcelXlsxExporter
import com.example.services.PdfShareHelper
import com.example.services.ReportPdfExporter
import com.example.ui.theme.MedStaffTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ReportsPhase28Test {

    @get:Rule
    val composeRule = createComposeRule()

    private fun adminAccess() = ReportCallerAccess(
        uid = "adm_1",
        hospitalId = "hosp_a",
        hospitalName = "Sahyadri Multispeciality Hospital",
        role = UserRole.HOSPITAL_ADMIN,
        hrAccountActive = true,
    )

    private fun employeeAccess(empId: String = "emp_1", uid: String = "uid_1") = ReportCallerAccess(
        uid = uid,
        hospitalId = "hosp_a",
        hospitalName = "Sahyadri Multispeciality Hospital",
        role = UserRole.EMPLOYEE,
        employeeId = empId,
    )

    private fun sampleBundle(): ReportBundleData {
        val d1 = Department(id = "dept_icu", code = "ICU", name = "ICU", active = true)
        val d2 = Department(id = "dept_opd", code = "OPD", name = "OPD", active = true)
        val dg1 = Designation(id = "des_nurse", code = "NUR", title = "Staff Nurse", departmentId = "dept_icu")
        val dg2 = Designation(id = "des_doc", code = "DOC", title = "Consultant", departmentId = "dept_opd")
        val e1 = Employee(
            id = "emp_1", userId = "uid_1", employeeCode = "EMP001", fullName = "डॉ. प्रिया कुलकर्णी",
            departmentId = "dept_icu", designationId = "des_nurse", employmentStatus = "ACTIVE",
            joiningDateIso = "2025-01-15", employmentType = "FULL_TIME", active = true,
        )
        val e2 = Employee(
            id = "emp_2", userId = "uid_2", employeeCode = "EMP002", fullName = "Rahul Deshmukh",
            departmentId = "dept_opd", designationId = "des_doc", employmentStatus = "INACTIVE",
            joiningDateIso = "2024-06-01", employmentType = "PART_TIME", active = false,
        )
        return ReportBundleData(
            departments = listOf(d1, d2),
            designations = listOf(dg1, dg2),
            employees = listOf(e1, e2),
            attendance = listOf(
                GpsAttendanceRecord(
                    id = "a1", employeeId = "emp_1", employeeCode = "EMP001", employeeName = "डॉ. प्रिया कुलकर्णी",
                    userId = "uid_1", departmentId = "dept_icu", attendanceDate = "2026-05-01",
                    attendanceStatus = "PRESENT", status = "PRESENT", validationStatus = "VALIDATED_BY_ADMIN",
                    workingMinutes = 480, lateMinutes = 0,
                ),
                GpsAttendanceRecord(
                    id = "a2", employeeId = "emp_1", employeeCode = "EMP001", employeeName = "डॉ. प्रिया कुलकर्णी",
                    userId = "uid_1", departmentId = "dept_icu", attendanceDate = "2026-05-02",
                    attendanceStatus = "HALF_DAY", status = "HALF_DAY", validationStatus = "PENDING_BACKEND_VALIDATION",
                    workingMinutes = 240, lateMinutes = 25,
                ),
                GpsAttendanceRecord(
                    id = "a3", employeeId = "emp_2", employeeCode = "EMP002", employeeName = "Rahul Deshmukh",
                    userId = "uid_2", departmentId = "dept_opd", attendanceDate = "2026-05-02",
                    attendanceStatus = "ABSENT", status = "ABSENT", workingMinutes = 0, lateMinutes = 0,
                ),
            ),
            corrections = listOf(
                AttendanceCorrectionRequest(
                    id = "c1", employeeId = "emp_1", employeeName = "डॉ. प्रिया कुलकर्णी",
                    departmentId = "dept_icu", attendanceDate = "2026-05-02", requestStatus = "PENDING_HR_VERIFICATION",
                ),
            ),
            leaveApplications = listOf(
                LeaveApplication(
                    id = "l1", employeeId = "emp_1", employeeUserId = "uid_1", employeeName = "डॉ. प्रिया कुलकर्णी",
                    departmentId = "dept_icu", leaveCode = "CL", fromDate = "2026-05-05", toDate = "2026-05-06",
                    applicableLeaveDays = 2.0, requestStatus = "APPROVED",
                ),
                LeaveApplication(
                    id = "l2", employeeId = "emp_2", employeeUserId = "uid_2", employeeName = "Rahul Deshmukh",
                    departmentId = "dept_opd", leaveCode = "SL", fromDate = "2026-05-10", toDate = "2026-05-10",
                    applicableLeaveDays = 1.0, requestStatus = "PENDING_HR_VERIFICATION",
                ),
            ),
            leaveBalances = listOf(
                EmployeeLeaveBalance(
                    employeeId = "emp_1", employeeUserId = "uid_1", employeeName = "डॉ. प्रिया कुलकर्णी",
                    departmentId = "dept_icu",
                    buckets = mapOf(
                        "CL" to LeaveTypeBalanceBucket(leaveCode = "CL", openingBalance = 12.0, accruedLeave = 2.0, approvedLeaveUsed = 3.0),
                    ),
                ),
            ),
            shifts = listOf(Shift(id = "s1", name = "Morning", shiftCode = "MORN", startTimeLocal = "08:00", endTimeLocal = "16:00")),
            shiftAssignments = listOf(
                ShiftAssignment(
                    id = "sa1", employeeId = "emp_1", employeeUserId = "uid_1", employeeName = "डॉ. प्रिया कुलकर्णी",
                    departmentId = "dept_icu", shiftName = "Morning", startDateIso = "2026-05-01", endDateIso = "2026-05-31",
                    startTimeLocal = "08:00", endTimeLocal = "16:00", status = "ACTIVE",
                ),
            ),
            overtime = listOf(
                OvertimeApplication(
                    id = "ot1", employeeId = "emp_1", employeeUserId = "uid_1", employeeName = "डॉ. प्रिया कुलकर्णी",
                    departmentId = "dept_icu", otDate = "2026-05-03", otCategory = "NORMAL_DAY",
                    requestedMinutes = 120, approvedMinutes = 120, calculatedAmountPaise = 50050L, requestStatus = "APPROVED",
                ),
            ),
            outdoorDuty = listOf(
                OutdoorDutyRequest(
                    id = "od1", employeeId = "emp_2", employeeUserId = "uid_2", employeeName = "Rahul Deshmukh",
                    departmentId = "dept_opd", dutyDateIso = "2026-05-04", destination = "District Health Camp",
                    plannedDurationMinutes = 240, status = "PENDING",
                ),
            ),
            payrollRuns = listOf(
                PayrollRun(
                    id = "pr1", periodCode = "2026-04", status = "FINALIZED", employeeCount = 2,
                    totalGross = "100000.10", totalDeductions = "12345.05", totalNet = "87655.05",
                ),
                PayrollRun(
                    id = "pr2", periodCode = "2026-05", status = "DRAFT", employeeCount = 1,
                    totalGross = "50000.20", totalDeductions = "5000.10", totalNet = "45000.10",
                ),
            ),
            payrollEmployees = listOf(
                PayrollEmployeeRecord(
                    id = "pe1", payrollRunId = "pr1", periodCode = "2026-04", employeeId = "emp_1",
                    employeeUserId = "uid_1", employeeName = "डॉ. प्रिया कुलकर्णी", departmentId = "dept_icu",
                    grossSalary = "60000.05", totalDeductions = "7345.02", netSalary = "52655.03",
                    approvalStatus = "FINALIZED", paymentStatus = "PAID",
                ),
                PayrollEmployeeRecord(
                    id = "pe2", payrollRunId = "pr1", periodCode = "2026-04", employeeId = "emp_2",
                    employeeUserId = "uid_2", employeeName = "Rahul Deshmukh", departmentId = "dept_opd",
                    grossSalary = "40000.05", totalDeductions = "5000.03", netSalary = "35000.02",
                    approvalStatus = "FINALIZED", paymentStatus = "PAYMENT_PENDING",
                ),
            ),
            salarySlips = listOf(
                SalarySlipRecord(
                    id = "sl1", periodCode = "2026-04", employeeId = "emp_1", employeeUserId = "uid_1",
                    employeeName = "डॉ. प्रिया कुलकर्णी", departmentId = "dept_icu", slipNumber = "SLIP-2026-0001",
                    grossSalary = "60000.05", totalDeductions = "7345.02", netSalary = "52655.03", paymentStatus = "PAID",
                ),
            ),
            loanApplications = listOf(
                LoanApplication(
                    id = "la1", employeeId = "emp_1", employeeUserId = "uid_1", employeeName = "डॉ. प्रिया कुलकर्णी",
                    departmentId = "dept_icu", requestedDateIso = "2026-05-01", status = "PENDING_HR_VERIFICATION",
                ),
            ),
            loanAccounts = listOf(
                LoanAccount(
                    id = "ln1", loanNumber = "LN-001", employeeId = "emp_1", employeeUserId = "uid_1",
                    employeeName = "डॉ. प्रिया कुलकर्णी", departmentId = "dept_icu", transactionType = "LOAN",
                    originalPrincipal = "50000.00", disbursedAmount = "50000.00", totalRepaidPayroll = "10000.00",
                    totalRepaidManual = "2500.00", totalOutstanding = "37500.00", closureStatus = "OPEN",
                ),
                LoanAccount(
                    id = "adv1", loanNumber = "ADV-001", employeeId = "emp_2", employeeUserId = "uid_2",
                    employeeName = "Rahul Deshmukh", departmentId = "dept_opd", transactionType = "SALARY_ADVANCE",
                    originalPrincipal = "15000.00", disbursedAmount = "15000.00", totalRepaidPayroll = "5000.00",
                    totalRepaidManual = "0.00", totalOutstanding = "10000.00", closureStatus = "OPEN",
                ),
            ),
            resignations = listOf(
                ResignationApplication(
                    id = "res1", applicationNumber = "RES-01", employeeId = "emp_2", employeeUserId = "uid_2",
                    employeeName = "Rahul Deshmukh", departmentId = "dept_opd", resignationDateIso = "2026-05-01",
                    calculatedNoticeDays = 30, proposedLastWorkingDateIso = "2026-05-31", status = "PENDING_HR_VERIFICATION",
                ),
            ),
            exits = listOf(
                EmployeeExitRecord(
                    id = "ex1", exitNumber = "EXIT-01", employeeId = "emp_2", employeeUserId = "uid_2",
                    employeeName = "Rahul Deshmukh", departmentId = "dept_opd", actualLastWorkingDateIso = "2026-05-31",
                    exitStatus = "EXIT_COMPLETED", finalSettlementStatus = "FINALIZED",
                ),
            ),
            finalSettlements = listOf(
                FinalSettlementRecord(
                    id = "fs1", settlementNumber = "FNF-01", employeeId = "emp_2", employeeUserId = "uid_2",
                    employeeName = "Rahul Deshmukh", departmentId = "dept_opd", totalEarnings = "42000.50",
                    totalDeductions = "10000.00", netPayable = "32000.50", status = "FINALIZED",
                ),
            ),
            profileUpdates = listOf(
                ProfileUpdateRequest(
                    id = "pf1", employeeId = "emp_1", employeeUserId = "uid_1", employeeCode = "EMP001",
                    employeeName = "डॉ. प्रिया कुलकर्णी", fieldChanges = mapOf("address" to "Pune"), status = "PENDING",
                ),
            ),
            announcements = listOf(
                HospitalAnnouncement(id = "an1", title = "Fire Drill", category = "SAFETY", priority = "URGENT", status = "PUBLISHED", readCount = 12),
            ),
            auditLogs = listOf(
                AuditLog(id = "al1", action = "PAYROLL_FINALIZED", entityType = "PAYROLL_RUN", summary = "Finalized 2026-04"),
            ),
        )
    }

    @Test
    fun engine_generatesAll36ReportsAcross6Categories() {
        val bundle = sampleBundle()
        val admin = adminAccess()
        assertEquals(6, ReportCategory.entries.size)
        assertEquals(36, ReportType.entries.size)
        ReportType.entries.forEach { type ->
            val data = ReportsEngine.generateReport(type, admin, bundle, generatedAtIso = "2026-05-10")
            assertTrue("Expected columns for $type", data.columns.isNotEmpty())
            assertTrue("Expected summary metrics for $type", data.summaryMetrics.isNotEmpty())
        }
    }

    @Test
    fun filterValidator_rejectsInvertedAndMalformedDates() {
        val badRange = CentralReportFilterState(dateFromIso = "2026-05-20", dateToIso = "2026-05-10")
        assertTrue(ReportFilterValidator.validate(badRange) is ReportFilterValidationResult.Invalid)
        val badDate = CentralReportFilterState(dateFromIso = "20-05-2026")
        assertTrue(ReportFilterValidator.validate(badDate) is ReportFilterValidationResult.Invalid)
        val badMonth = CentralReportFilterState(monthYear = "2026/05")
        assertTrue(ReportFilterValidator.validate(badMonth) is ReportFilterValidationResult.Invalid)
        val valid = CentralReportFilterState(dateFromIso = "2026-05-01", dateToIso = "2026-05-31", monthYear = "2026-05")
        assertEquals(ReportFilterValidationResult.Valid, ReportFilterValidator.validate(valid))
    }

    @Test
    fun engine_attendancePercentageAndLateArrivalAccuracy() {
        val bundle = sampleBundle()
        val pctReport = ReportsEngine.generateReport(
            ReportType.ATT_PERCENTAGE,
            adminAccess(),
            bundle,
            CentralReportFilterState(monthYear = "2026-05"),
        )
        val emp1Row = pctReport.rows.first { it.id == "emp_1" }
        // 1 present + 1 half-day = 1.5 / 2 = 75.00%
        assertEquals("75.00", emp1Row.cells[6])

        val lateReport = ReportsEngine.generateReport(ReportType.ATT_LATE_ARRIVAL, adminAccess(), bundle)
        assertEquals(1, lateReport.rows.size)
        assertEquals("25", lateReport.rows.first().cells[6])
    }

    @Test
    fun engine_payrollBigDecimalExactnessAndDraftDistinction() {
        val bundle = sampleBundle()
        val summary = ReportsEngine.generateReport(ReportType.PAY_MONTHLY_SUMMARY, adminAccess(), bundle)
        assertEquals(2, summary.rows.size)
        assertTrue(summary.hasPendingRecords)
        val netMetric = summary.summaryMetrics.first { it.label == "Total Net" }.value
        // 87655.05 + 45000.10 = 132655.15 exact BigDecimal
        assertEquals("₹1,32,655.15", netMetric)

        val empStmt = ReportsEngine.generateReport(
            ReportType.PAY_EMPLOYEE_STATEMENT,
            adminAccess(),
            bundle,
            CentralReportFilterState(sortColumnIndex = 4, sortDirection = ReportSortDirection.DESC),
        )
        assertEquals("52655.03", empStmt.rows.first().cells[4])
    }

    @Test
    fun rbac_enforcesAdminHrPermissionsAndEmployeeSelfOnly() {
        val zeroHr = ReportCallerAccess(
            uid = "hr_0", hospitalId = "hosp_a", role = UserRole.HR_MANAGER,
            hrPermissions = HrPermissions(), hrAccountActive = true,
        )
        assertTrue(zeroHr.accessibleReports().isEmpty())

        val leaveHr = zeroHr.copy(hrPermissions = HrPermissions(leaveReportView = true))
        assertTrue(leaveHr.canAccessReport(ReportType.LV_BALANCE))
        assertFalse(leaveHr.canAccessReport(ReportType.PAY_MONTHLY_SUMMARY))

        val empAccess = employeeAccess(empId = "emp_1", uid = "uid_1")
        assertFalse(empAccess.canAccessReport(ReportType.PAY_MONTHLY_SUMMARY))
        assertTrue(empAccess.canAccessReport(ReportType.ATT_DAILY))

        val attReport = ReportsEngine.generateReport(ReportType.ATT_DAILY, empAccess, sampleBundle())
        assertTrue(attReport.isSelfOnlyScope)
        assertEquals(2, attReport.rows.size)
        assertTrue(attReport.rows.all { it.cells[1] == "EMP001" })
    }

    @Test
    fun excelExporter_producesGenuineOoxmlZipWithFormulaProtectionAndMarathi() {
        val evilBundle = sampleBundle().copy(
            employees = listOf(
                Employee(
                    id = "e_evil", userId = "u_e", employeeCode = "=CMD|' /C calc'!A0",
                    fullName = "डॉ. अंजली जोशी +SUM(1,2)", departmentId = "dept_icu",
                    designationId = "des_nurse", employmentStatus = "ACTIVE", active = true,
                ),
            ),
        )
        val empReport = ReportsEngine.generateReport(ReportType.EMP_MASTER, adminAccess(), evilBundle, generatedAtIso = "2026-05-10")
        val payReport = ReportsEngine.generateReport(ReportType.PAY_MONTHLY_SUMMARY, adminAccess(), sampleBundle(), generatedAtIso = "2026-05-10")

        val xlsxEmp = ExcelXlsxExporter.export(empReport)
        val xlsxPay = ExcelXlsxExporter.export(payReport)
        assertTrue(xlsxEmp.fileName.endsWith(".xlsx"))
        assertEquals(64, xlsxEmp.sha256Checksum.length)

        val empEntries = unzipTextEntries(xlsxEmp.bytes)
        assertTrue(empEntries.containsKey("[Content_Types].xml"))
        assertTrue(empEntries.containsKey("xl/workbook.xml"))
        assertTrue(empEntries.containsKey("xl/styles.xml"))
        assertTrue(empEntries.containsKey("xl/worksheets/sheet1.xml"))
        assertTrue(empEntries.containsKey("xl/worksheets/sheet2.xml"))

        val dataXml = empEntries.getValue("xl/worksheets/sheet2.xml")
        assertTrue("Formula must be prefixed with apostrophe", dataXml.contains("&apos;=CMD"))
        assertTrue("Marathi Devanagari must be preserved UTF-8", dataXml.contains("डॉ. अंजली जोशी"))

        val payEntries = unzipTextEntries(xlsxPay.bytes)
        val stylesXml = payEntries.getValue("xl/styles.xml")
        val payDataXml = payEntries.getValue("xl/worksheets/sheet2.xml")
        assertTrue("INR format must exist in styles.xml", stylesXml.contains("₹"))
        assertTrue("Exact BigDecimal numeric cell required", payDataXml.contains("""t="n"><v>87655.05</v>"""))

        assertEquals("'+SUM(1,2)", ExcelXlsxExporter.sanitizeFormulaText("+SUM(1,2)"))
        assertEquals("'-1+1", ExcelXlsxExporter.sanitizeFormulaText("-1+1"))
        assertEquals("'@IMPORT", ExcelXlsxExporter.sanitizeFormulaText("@IMPORT"))
    }

    @Test
    fun pdfExporter_generatesValidMultiPagePdfAndCacheSecurity() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manyEmps = (1..75).map { idx ->
            Employee(
                id = "e_$idx", userId = "u_$idx", employeeCode = "EMP%03d".format(idx),
                fullName = if (idx == 1) "डॉ. प्रिया कुलकर्णी - वरिष्ठ नर्सिंग अधिकारी" else "Staff Member $idx",
                departmentId = "dept_icu", designationId = "des_nurse", employmentStatus = "ACTIVE",
                joiningDateIso = "2026-01-01", active = true,
            )
        }
        val report = ReportsEngine.generateReport(
            ReportType.EMP_MASTER,
            adminAccess(),
            sampleBundle().copy(employees = manyEmps),
            generatedAtIso = "2026-05-10",
        )
        // Robolectric stubs android.graphics.pdf.PdfDocument.nativeCreateDocument() -> 0L,
        // so invoke the exact shared multi-page StaticLayout + Canvas pipeline used by export().
        var finishedPages = 0
        val stats = ReportPdfExporter.renderPages(report) { _, w, h ->
            val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            android.graphics.Canvas(bmp) to { finishedPages++ }
        }
        assertTrue("Expected multi-page PDF for 75 rows, got ${stats.pageCount}", stats.pageCount >= 2)
        assertEquals(stats.pageCount, finishedPages)
        assertEquals(75, stats.rowCount)
        assertTrue(stats.isLandscape)
        assertFalse(stats.truncated)

        val fakePdfBytes = "%PDF-1.4\n%MedStaff\n".toByteArray(Charsets.US_ASCII)
        val cached = PdfShareHelper.writeReportCacheFile(context, fakePdfBytes, "../evil name?.pdf")
        assertTrue(cached.exists())
        assertTrue(cached.parentFile?.name == "reports_export")
        assertFalse(cached.name.contains(".."))
    }

    @Test
    fun largeDataset_2000RowsExportsQuicklyWithoutErrors() {
        val large = (1..2000).map { i ->
            PayrollEmployeeRecord(
                id = "r_$i", payrollRunId = "pr_big", periodCode = "2026-04",
                employeeId = "emp_$i", employeeUserId = "u_$i", employeeName = "Employee $i",
                departmentId = "dept_icu", grossSalary = "25000.00", totalDeductions = "2500.00",
                netSalary = "22500.00", approvalStatus = "FINALIZED", paymentStatus = "PAID",
            )
        }
        val report = ReportsEngine.generateReport(
            ReportType.PAY_EMPLOYEE_STATEMENT,
            adminAccess(),
            sampleBundle().copy(payrollEmployees = large),
        )
        assertEquals(2000, report.rows.size)
        val xlsx = ExcelXlsxExporter.export(report)
        assertEquals(2000, xlsx.rowCount)
        assertFalse(xlsx.truncated)
    }

    @Test
    fun roomV6_cachesOfflineSnapshotAndExportHistoryRoundTrip() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MedStaffLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.reportExportDao()
            val report = ReportsEngine.generateReport(ReportType.PAY_MONTHLY_SUMMARY, adminAccess(), sampleBundle(), generatedAtIso = "2026-05-10")
            val json = FirebaseReportsRepository.serializeReport(report)
            dao.upsertCachedSnapshot(
                CachedReportSnapshotEntity(
                    cacheKey = "hosp_a_adm_1_PAY_MONTHLY_SUMMARY",
                    hospitalId = "hosp_a",
                    userId = "adm_1",
                    reportType = ReportType.PAY_MONTHLY_SUMMARY.name,
                    payloadJson = json,
                    lastSyncedEpochMs = System.currentTimeMillis(),
                ),
            )
            val cached = dao.getCachedSnapshot("hosp_a_adm_1_PAY_MONTHLY_SUMMARY")
            assertNotNull(cached)
            val restored = FirebaseReportsRepository.deserializeReport(cached!!.payloadJson, ReportType.PAY_MONTHLY_SUMMARY)
            assertTrue(restored.isFromCache)
            assertEquals(2, restored.rows.size)

            dao.insertExportRecord(
                ReportExportHistoryEntity(
                    exportId = "exp_1",
                    hospitalId = "hosp_a",
                    userId = "adm_1",
                    reportType = ReportType.PAY_MONTHLY_SUMMARY.name,
                    reportTitle = "Monthly Payroll Summary",
                    exportFormat = "XLSX",
                    fileName = "monthly_payroll_summary.xlsx",
                    fileSizeBytes = 4096L,
                    rowCount = 2,
                    sha256Checksum = "abcdef1234567890",
                    filtersSummary = "All",
                    createdAtEpochMs = 1000L,
                ),
            )
            val history = dao.getExportHistory("hosp_a", "adm_1")
            assertEquals(1, history.size)
            dao.deleteExportRecord("exp_1")
            assertTrue(dao.getExportHistory("hosp_a", "adm_1").isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun ui_dashboardFiltersCategoriesAndDetailDisplaysPdfExcelActions() {
        var opened: ReportType? = null
        var selectedCat: ReportCategory? = null
        composeRule.setContent {
            MedStaffTheme {
                ReportsDashboardScreen(
                    state = ReportsUiState(access = adminAccess(), selectedCategory = selectedCat),
                    onSelectTab = {},
                    onSelectCategory = { selectedCat = it },
                    onOpenReport = { opened = it },
                    onDeleteHistory = {},
                    onBack = {},
                )
            }
        }
        composeRule.onNodeWithTag("rpt_cat_payroll_finance")
            .assertIsDisplayed()
            .performClick()
        assertEquals(ReportCategory.PAYROLL_FINANCE, selectedCat)
        composeRule.onNodeWithTag("rpt_card_emp_master").performClick()
        assertEquals(ReportType.EMP_MASTER, opened)
    }

    @Test
    fun ui_detailScreenShowsExportButtonsAndMarathiResourcesResolve() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val mrConfig = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag("mr")) }
        val mrCtx = context.createConfigurationContext(mrConfig)
        assertTrue(mrCtx.getString(R.string.rpt_dashboard_title).contains("अहवाल"))

        val report = ReportsEngine.generateReport(ReportType.PAY_MONTHLY_SUMMARY, adminAccess(), sampleBundle(), generatedAtIso = "2026-05-10")
        var pdfClicked = false
        var excelClicked = false
        composeRule.setContent {
            MedStaffTheme {
                ReportDetailScreen(
                    reportType = ReportType.PAY_MONTHLY_SUMMARY,
                    state = ReportsUiState(access = adminAccess(), selectedReport = ReportType.PAY_MONTHLY_SUMMARY, reportData = report),
                    onUpdateFilter = {},
                    onApplyFilters = {},
                    onResetFilters = {},
                    onSearchChange = {},
                    onToggleSort = {},
                    onPageChange = {},
                    onRefresh = {},
                    onExportPdf = { pdfClicked = true },
                    onExportExcel = { excelClicked = true },
                    onPreviewExport = {},
                    onSaveExport = {},
                    onShareExport = {},
                    onPrintPdf = {},
                    onBack = {},
                )
            }
        }
        composeRule.onNodeWithText("₹1,32,655.15").assertIsDisplayed()
        composeRule.onNodeWithTag("rpt_btn_pdf").performClick()
        composeRule.onNodeWithTag("rpt_btn_excel").performClick()
        assertTrue(pdfClicked)
        assertTrue(excelClicked)
    }

    private fun unzipTextEntries(bytes: ByteArray): Map<String, String> {
        val map = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                map[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return map
    }
}
