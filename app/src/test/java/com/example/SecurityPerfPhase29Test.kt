package com.example

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.MedStaffLocalDatabase
import com.example.data.remote.maskEmailForLog
import com.example.domain.usecase.AuthSecurityPolicy
import com.example.domain.usecase.ReportsEngine
import com.example.models.CentralReportFilterState
import com.example.models.Employee
import com.example.models.GeneratedReportData
import com.example.models.HrPermissions
import com.example.models.ReportBundleData
import com.example.models.ReportCallerAccess
import com.example.models.ReportColumnDef
import com.example.models.ReportColumnType
import com.example.models.ReportExportFormat
import com.example.models.ReportRowData
import com.example.models.ReportSortDirection
import com.example.models.ReportSummaryMetric
import com.example.models.ReportType
import com.example.models.UserRole
import com.example.presentation.reports.ReportsViewModel
import com.example.repositories.ReportsRepository
import com.example.services.ExcelXlsxExporter
import com.example.services.GeneratedExportFile
import com.example.services.PdfShareHelper
import com.google.firebase.Timestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.math.BigDecimal
import java.util.Date
import java.util.zip.ZipInputStream

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class SecurityPerfPhase29Test {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun all63HrPermissionsDefaultToFalse() {
        val defaults = HrPermissions()
        val boolFields = HrPermissions::class.java.declaredFields.filter { it.type == java.lang.Boolean.TYPE }
        assertEquals("Expected all 63 granular HR permissions", 63, boolFields.size)
        boolFields.forEach { field ->
            field.isAccessible = true
            assertFalse("Permission ${field.name} must default to false", field.getBoolean(defaults))
        }
    }

    @Test
    fun rbacTenantAndSelfOnlyIsolationEnforced() {
        assertFalse(AuthSecurityPolicy.canAccessHospitalTenant(UserRole.HOSPITAL_ADMIN, "hosp_a", "hosp_b"))
        assertTrue(AuthSecurityPolicy.canAccessHospitalTenant(UserRole.HOSPITAL_ADMIN, "hosp_a", "hosp_a"))
        assertFalse(AuthSecurityPolicy.canAccessEmployeeRecord(UserRole.EMPLOYEE, "hosp_a", "emp_1", "hosp_a", "emp_2"))
        assertTrue(AuthSecurityPolicy.canAccessEmployeeRecord(UserRole.EMPLOYEE, "hosp_a", "emp_1", "hosp_a", "emp_1"))
        assertFalse(AuthSecurityPolicy.canAccessEmployeeRecord(UserRole.EMPLOYEE, "hosp_a", "emp_1", "hosp_b", "emp_1"))

        val zeroPermHr = ReportCallerAccess(
            uid = "hr_1",
            role = UserRole.HR_MANAGER,
            hospitalId = "hosp_a",
            hospitalName = "Hospital A",
            hrPermissions = HrPermissions(),
        )
        assertTrue("Zero-permission HR must see no reports", zeroPermHr.accessibleReports().isEmpty())

        val emp = ReportCallerAccess(
            uid = "u_1",
            role = UserRole.EMPLOYEE,
            hospitalId = "hosp_a",
            hospitalName = "Hospital A",
            employeeId = "emp_1",
        )
        assertFalse(emp.canAccessReport(ReportType.PAY_BY_DEPARTMENT))
        assertTrue(emp.canAccessReport(ReportType.PAY_SALARY_SLIP))
    }

    @Test
    fun piiEmailMaskingNeverExposesRawEmail() {
        assertEquals("ad***@hospital.org", maskEmailForLog("admin@hospital.org"))
        assertEquals("a***@h.in", maskEmailForLog("a@h.in"))
        assertEquals("***", maskEmailForLog("not-an-email"))
        assertEquals(null, maskEmailForLog(""))
    }

    @Test
    fun pdfShareHelperConfinesPathsAndCleansStaleFiles() {
        val base = File(context.cacheDir, "audit_confined_test").apply {
            deleteRecursively()
            mkdirs()
        }
        val safe1 = PdfShareHelper.resolveConfinedFile(base, "../../etc/passwd")
        assertTrue(safe1.canonicalPath.startsWith(base.canonicalPath + File.separator))
        assertFalse(safe1.name.contains(".."))
        assertFalse(safe1.name.contains('/'))

        val safe2 = PdfShareHelper.resolveConfinedFile(base, "...hidden.pdf")
        assertTrue(safe2.canonicalPath.startsWith(base.canonicalPath + File.separator))
        assertFalse(safe2.name.startsWith("."))

        // Verify stale cache file (> 24h) is pruned when writing a report cache file
        val reportDir = File(context.cacheDir, com.example.models.ReportConstants.EXPORT_CACHE_DIR).apply { mkdirs() }
        val staleFile = File(reportDir, "stale_report.pdf").apply {
            writeBytes(byteArrayOf(1, 2, 3))
            setLastModified(System.currentTimeMillis() - 48L * 60L * 60L * 1000L)
        }
        val fresh = PdfShareHelper.writeReportCacheFile(context, "PDFDATA".toByteArray(), "fresh.pdf")
        assertFalse("Stale file older than 24h must be deleted", staleFile.exists())
        assertTrue("Fresh file must exist", fresh.exists())
        fresh.delete()
        base.deleteRecursively()
    }

    @Test
    fun excelExporterNeutralizesFormulasAndPreservesExactBigDecimalAndMarathi() {
        val report = GeneratedReportData(
            reportType = ReportType.PAY_EMPLOYEE_STATEMENT,
            hospitalName = "आरोग्य रुग्णालय",
            generatedAtIso = "2026-12-31",
            filtersSummary = "Period: 2026-12",
            columns = listOf(
                ReportColumnDef("name", "नाव / Name", ReportColumnType.TEXT, 1.5f),
                ReportColumnDef("net", "Net Pay", ReportColumnType.CURRENCY_INR, 1.2f),
            ),
            rows = listOf(
                ReportRowData(
                    id = "r1",
                    cells = listOf("=HYPERLINK(\"http://evil\")", "12345.67"),
                    statusBadge = "FINALIZED",
                ),
            ),
            summaryMetrics = listOf(ReportSummaryMetric("Total", "₹12345.67")),
        )
        val out = ExcelXlsxExporter.export(report)
        assertEquals(ReportExportFormat.XLSX, out.format)
        assertEquals("'=HYPERLINK(\"http://evil\")", ExcelXlsxExporter.sanitizeFormulaText("=HYPERLINK(\"http://evil\")"))
        assertEquals("'+SUM(A1)", ExcelXlsxExporter.sanitizeFormulaText("+SUM(A1)"))
        assertEquals("'@cmd", ExcelXlsxExporter.sanitizeFormulaText("@cmd"))

        var sheet2 = ""
        ZipInputStream(ByteArrayInputStream(out.bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name == "xl/worksheets/sheet2.xml") {
                    sheet2 = zis.readBytes().toString(Charsets.UTF_8)
                }
                entry = zis.nextEntry
            }
        }
        assertTrue("Formula must be prefixed with apostrophe in XLSX", sheet2.contains("&apos;=HYPERLINK"))
        assertTrue("Exact BigDecimal numeric value must be preserved", sheet2.contains("<v>12345.67</v>"))
    }

    @Test
    fun reportsViewModelSearchAndSortExecuteInMemoryWithZeroExtraReads() = runTest(testDispatcher) {
        var loadCalls = 0
        val sampleRows = listOf(
            ReportRowData("r1", listOf("Dr. Asha", "1000.50")),
            ReportRowData("r2", listOf("Nurse Meera", "500.25")),
            ReportRowData("r3", listOf("Ward Boy Ravi", "2500.00")),
        )
        val fakeRepo = object : ReportsRepository {
            override suspend fun loadReport(
                reportType: ReportType,
                access: ReportCallerAccess,
                filter: CentralReportFilterState,
                forceRefresh: Boolean,
            ): Result<GeneratedReportData> {
                loadCalls += 1
                return Result.success(
                    GeneratedReportData(
                        reportType = reportType,
                        hospitalName = "Test Hospital",
                        generatedAtIso = "2026-12-31",
                        filtersSummary = "Default",
                        columns = listOf(
                            ReportColumnDef("name", "Name", ReportColumnType.TEXT, 1.5f),
                            ReportColumnDef("amt", "Amount", ReportColumnType.CURRENCY_INR, 1.0f),
                        ),
                        rows = sampleRows,
                        summaryMetrics = listOf(ReportSummaryMetric("Count", sampleRows.size.toString())),
                    ),
                )
            }

            override suspend fun loadFilterOptions(access: ReportCallerAccess) =
                Triple(emptyList<Employee>(), emptyList<com.example.models.Department>(), emptyList<com.example.models.Designation>())

            override suspend fun recordExportHistory(
                access: ReportCallerAccess,
                report: GeneratedReportData,
                exportFile: GeneratedExportFile,
            ) = error("unused")

            override suspend fun getExportHistory(hospitalId: String, userId: String) = emptyList<com.example.data.local.ReportExportHistoryEntity>()
            override suspend fun deleteExportHistory(exportId: String) = Unit
        }

        val admin = ReportCallerAccess(
            uid = "admin_1",
            role = UserRole.HOSPITAL_ADMIN,
            hospitalId = "hosp_1",
            hospitalName = "Test Hospital",
        )
        val vm = ReportsViewModel(fakeRepo, admin)
        advanceUntilIdle()

        vm.openReport(ReportType.EMP_MASTER)
        advanceUntilIdle()
        assertEquals("Initial open should load once", 1, loadCalls)
        assertEquals(3, vm.state.value.reportData?.rows?.size)

        // Rapid search updates must NOT trigger additional repository reads
        vm.setSearchQuery("m")
        vm.setSearchQuery("me")
        vm.setSearchQuery("meera")
        advanceUntilIdle()
        assertEquals("Search typing must trigger 0 extra Firestore reads", 1, loadCalls)
        assertEquals(1, vm.state.value.reportData?.rows?.size)
        assertEquals("Nurse Meera", vm.state.value.reportData?.rows?.first()?.cells?.first())

        // Clearing search restores full row list without re-fetching
        vm.setSearchQuery("")
        advanceUntilIdle()
        assertEquals(1, loadCalls)
        assertEquals(3, vm.state.value.reportData?.rows?.size)

        // Numeric currency sort executes locally with 0 extra reads (exact BigDecimal comparison!)
        vm.toggleSort(1) // ASC
        vm.toggleSort(1) // DESC
        advanceUntilIdle()
        assertEquals("Column sorting must trigger 0 extra Firestore reads", 1, loadCalls)
        assertEquals("2500.00", vm.state.value.reportData?.rows?.first()?.cells?.get(1))
        assertEquals("500.25", vm.state.value.reportData?.rows?.last()?.cells?.get(1))
    }

    @Test
    fun reportsEngineApplySearchAndSortMatchesBigDecimalOrder() {
        val base = GeneratedReportData(
            reportType = ReportType.PAY_EMPLOYEE_STATEMENT,
            hospitalName = "H",
            generatedAtIso = "2026-12-31",
            filtersSummary = "",
            columns = listOf(
                ReportColumnDef("name", "Name", ReportColumnType.TEXT),
                ReportColumnDef("net", "Net", ReportColumnType.CURRENCY_INR),
            ),
            rows = listOf(
                ReportRowData("1", listOf("A", "90.00")),
                ReportRowData("2", listOf("B", "1000.00")),
                ReportRowData("3", listOf("C", "100.01")),
            ),
            summaryMetrics = emptyList(),
        )
        val asc = ReportsEngine.applySearchAndSort(base, "", 1, ReportSortDirection.ASC)
        assertEquals(listOf("90.00", "100.01", "1000.00"), asc.rows.map { it.cells[1] })
        assertEquals(
            0,
            BigDecimal("1000.00").compareTo(BigDecimal(asc.rows.last().cells[1])),
        )
    }

    @Test
    fun roomMigrations1Through6PreserveSchemaAndData() {
        val dbName = "migration_audit_v1_v6.db"
        context.deleteDatabase(dbName)
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `sync_queue` (
                            `localId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `client_operation_id` TEXT NOT NULL,
                            `hospital_id` TEXT NOT NULL,
                            `entity_type` TEXT NOT NULL,
                            `entity_id` TEXT NOT NULL,
                            `operation_type` TEXT NOT NULL,
                            `payload_json` TEXT NOT NULL,
                            `status` TEXT NOT NULL,
                            `retry_count` INTEGER NOT NULL,
                            `last_error` TEXT,
                            `created_at_epoch_ms` INTEGER NOT NULL,
                            `updated_at_epoch_ms` INTEGER NOT NULL
                        )
                        """.trimIndent(),
                    )
                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_sync_queue_client_operation_id` ON `sync_queue` (`client_operation_id`)")
                    db.execSQL(
                        """
                        INSERT INTO `sync_queue` (
                            `client_operation_id`, `hospital_id`, `entity_type`, `entity_id`,
                            `operation_type`, `payload_json`, `status`, `retry_count`,
                            `last_error`, `created_at_epoch_ms`, `updated_at_epoch_ms`
                        ) VALUES ('op_keep_1', 'hosp_a', 'ATTENDANCE', 'att_1', 'CREATE', '{}', 'PENDING', 0, NULL, 1000, 1000)
                        """.trimIndent(),
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val rawDb = helper.writableDatabase
        listOf(
            MedStaffLocalDatabase.MIGRATION_1_2,
            MedStaffLocalDatabase.MIGRATION_2_3,
            MedStaffLocalDatabase.MIGRATION_3_4,
            MedStaffLocalDatabase.MIGRATION_4_5,
            MedStaffLocalDatabase.MIGRATION_5_6,
        ).forEach { it.migrate(rawDb) }

        val tables = mutableSetOf<String>()
        rawDb.query("SELECT name FROM sqlite_master WHERE type='table'").use { cursor ->
            while (cursor.moveToNext()) tables.add(cursor.getString(0))
        }
        assertTrue(tables.contains("sync_queue"))
        assertTrue(tables.contains("pending_attendance"))
        assertTrue(tables.contains("ess_dashboard_cache"))
        assertTrue(tables.contains("admin_dashboard_cache"))
        assertTrue(tables.contains("cached_notifications"))
        assertTrue(tables.contains("cached_announcements"))
        assertTrue(tables.contains("report_export_history"))
        assertTrue(tables.contains("cached_report_snapshots"))

        // Verify v1 row survived all migrations 1->6 untouched
        rawDb.query("SELECT client_operation_id FROM sync_queue WHERE hospital_id='hosp_a'").use { cursor ->
            assertTrue("v1 sync_queue row must survive migrations 1..6", cursor.moveToFirst())
            assertEquals("op_keep_1", cursor.getString(0))
        }
        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun reportsEngineEnforcesZeroUnscopedLeakForEmployee() {
        val nowTs = Timestamp(Date())
        val bundle = ReportBundleData(
            employees = listOf(
                Employee(id = "emp_1", userId = "u_1", hospitalId = "h1", employeeCode = "E001", fullName = "Self User", createdAt = nowTs),
                Employee(id = "emp_2", userId = "u_2", hospitalId = "h1", employeeCode = "E002", fullName = "Other User", createdAt = nowTs),
            ),
        )
        val empAccess = ReportCallerAccess(
            uid = "u_1",
            role = UserRole.EMPLOYEE,
            hospitalId = "h1",
            hospitalName = "Hospital",
            employeeId = "emp_1",
        )
        val report = ReportsEngine.generateReport(ReportType.EMP_MASTER, empAccess, bundle)
        assertNotNull(report)
        assertTrue(report.isSelfOnlyScope)
        assertEquals(1, report.rows.size)
        assertTrue(report.rows.first().cells.any { it.contains("Self User") })
        assertFalse(report.rows.any { row -> row.cells.any { it.contains("Other User") } })
    }
}
