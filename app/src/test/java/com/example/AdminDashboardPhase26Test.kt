package com.example

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AdminDashboardCacheEntity
import com.example.data.local.MedStaffLocalDatabase
import com.example.domain.usecase.AdminDashboardCalculator
import com.example.models.AdminActivityItem
import com.example.models.AdminDashboardCallerAccess
import com.example.models.AdminDashboardSnapshot
import com.example.models.AdminQuickActionKey
import com.example.models.AttendanceCorrectionRequest
import com.example.models.AttendanceCorrectionStatus
import com.example.models.AttendanceRecordStatus
import com.example.models.AuditLog
import com.example.models.DailyAttendancePoint
import com.example.models.Department
import com.example.models.Employee
import com.example.models.EmploymentStatus
import com.example.models.GpsAttendanceRecord
import com.example.models.HrAccount
import com.example.models.HrAccountStatus
import com.example.models.HrPermissions
import com.example.models.LeaveApplication
import com.example.models.LeaveRequestStatus
import com.example.models.LoanApplication
import com.example.models.LoanApplicationStatus
import com.example.models.OutdoorDutyRequest
import com.example.models.OutdoorDutyWorkflowStatus
import com.example.models.OvertimeApplication
import com.example.models.OvertimeRequestStatus
import com.example.models.ProfileUpdateRequest
import com.example.models.ResignationApplication
import com.example.models.ResignationStatus
import com.example.models.SupportRequest
import com.example.models.UserRole
import com.example.presentation.admindash.AdminDashboardUiState
import com.example.presentation.admindash.AdminHrDashboardScreen
import com.example.repositories.FirebaseAdminDashboardRepository
import com.example.ui.theme.MedStaffTheme
import com.google.firebase.Timestamp
import kotlinx.coroutines.runBlocking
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
import java.util.Date
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdminDashboardPhase26Test {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun adminAccess(hid: String = "hosp_1") = AdminDashboardCallerAccess(
        uid = "uid_admin",
        hospitalId = hid,
        role = UserRole.HOSPITAL_ADMIN,
        hrPermissions = HrPermissions(),
        displayLabel = "Hospital Admin",
        hospitalName = "City Care Hospital",
    )

    @Test
    fun hrPermissions_allDefaultFalse_andEmployeeRoleBlocked() {
        val perms = HrPermissions()
        assertTrue(perms.toFirestoreMap().values.all { !it })

        val empAccess = AdminDashboardCallerAccess(uid = "u1", hospitalId = "h1", role = UserRole.EMPLOYEE)
        assertFalse(empAccess.isAuthorizedDashboardRole)

        val zeroHr = AdminDashboardCallerAccess(uid = "u2", hospitalId = "h1", role = UserRole.HR_MANAGER, hrPermissions = perms)
        assertTrue(zeroHr.isAuthorizedDashboardRole)
        assertFalse(zeroHr.canViewEmployees)
        assertFalse(zeroHr.canViewAttendance)
        assertFalse(zeroHr.canViewLeave)
        assertFalse(zeroHr.canViewOvertime)
        assertFalse(zeroHr.canViewOutdoorDuty)
        assertFalse(zeroHr.canViewPayroll)
        assertFalse(zeroHr.canViewLoans)
        assertFalse(zeroHr.canViewExit)
        assertFalse(zeroHr.hasAnyPendingApprovalAccess())
        assertTrue(AdminQuickActionKey.entries.none { zeroHr.isQuickActionAllowed(it) })
    }

    @Test
    fun calculator_computesHeadcountsAttendanceApprovalsAndBirthdays() {
        val departments = listOf(
            Department(id = "d_icu", name = "ICU", code = "ICU", active = true),
            Department(id = "d_opd", name = "OPD", code = "OPD", active = true),
        )
        val employees = listOf(
            Employee(id = "e1", fullName = "Asha Patil", employeeCode = "E001", departmentId = "d_icu", employmentStatus = EmploymentStatus.ACTIVE.name, active = true, dateOfBirthIso = "1992-05-12"),
            Employee(id = "e2", fullName = "Rohan Joshi", employeeCode = "E002", departmentId = "d_icu", employmentStatus = EmploymentStatus.ACTIVE.name, active = true, dateOfBirthIso = "1988-05-20"),
            Employee(id = "e3", fullName = "Meera Kulkarni", employeeCode = "E003", departmentId = "d_opd", employmentStatus = EmploymentStatus.ON_LEAVE.name, active = true, dateOfBirthIso = "1995-05-15"),
            Employee(id = "e4", fullName = "Inactive Staff", employeeCode = "E004", departmentId = "d_opd", employmentStatus = EmploymentStatus.RESIGNED.name, active = false, dateOfBirthIso = "1990-05-11"),
        )
        val hrs = listOf(
            HrAccount(id = "hr1", status = HrAccountStatus.ACTIVE.name, active = true),
            HrAccount(id = "hr2", status = HrAccountStatus.PENDING_BACKEND.name, active = false),
            HrAccount(id = "hr3", status = HrAccountStatus.INACTIVE.name, active = false),
        )
        val attendance = listOf(
            // Duplicate for e1 today: PRESENT should win over ABSENT
            GpsAttendanceRecord(id = "a1", employeeId = "e1", attendanceDateIso = "2026-05-10", attendanceStatus = AttendanceRecordStatus.ABSENT.name),
            GpsAttendanceRecord(id = "a2", employeeId = "e1", attendanceDateIso = "2026-05-10", attendanceStatus = AttendanceRecordStatus.PRESENT.name),
            GpsAttendanceRecord(id = "a3", employeeId = "e2", attendanceDateIso = "2026-05-10", attendanceStatus = AttendanceRecordStatus.LATE.name),
            GpsAttendanceRecord(id = "a4", employeeId = "e1", attendanceDateIso = "2026-05-09", attendanceStatus = AttendanceRecordStatus.PRESENT.name),
            GpsAttendanceRecord(id = "a5", employeeId = "e2", attendanceDateIso = "2026-05-08", attendanceStatus = AttendanceRecordStatus.ABSENT.name),
        )
        val leaves = listOf(
            LeaveApplication(id = "l1", employeeId = "e3", fromDate = "2026-05-09", toDate = "2026-05-12", requestStatus = LeaveRequestStatus.APPROVED.name),
            LeaveApplication(id = "l2", employeeId = "e1", fromDate = "2026-05-20", toDate = "2026-05-21", requestStatus = LeaveRequestStatus.PENDING_HR_VERIFICATION.name),
            LeaveApplication(id = "l3", employeeId = "e2", fromDate = "2026-05-25", toDate = "2026-05-26", requestStatus = LeaveRequestStatus.PENDING_ADMIN_APPROVAL.name),
        )
        val corrections = listOf(
            AttendanceCorrectionRequest(id = "c1", requestStatus = AttendanceCorrectionStatus.PENDING_HR_VERIFICATION.name),
        )
        val overtimes = listOf(
            OvertimeApplication(id = "ot1", requestStatus = OvertimeRequestStatus.PENDING_ADMIN_APPROVAL.name),
            OvertimeApplication(id = "ot2", requestStatus = OvertimeRequestStatus.APPROVED.name),
        )
        val outdoor = listOf(
            OutdoorDutyRequest(id = "od1", status = OutdoorDutyWorkflowStatus.PENDING_HR_VERIFICATION.name),
            OutdoorDutyRequest(id = "od2", status = OutdoorDutyWorkflowStatus.COMPLETED.name),
        )
        val profileReqs = listOf(
            ProfileUpdateRequest(id = "p1", status = "PENDING"),
            ProfileUpdateRequest(id = "p2", status = "APPROVED"),
        )
        val loans = listOf(
            LoanApplication(id = "ln1", status = LoanApplicationStatus.SUBMITTED.name),
            LoanApplication(id = "ln2", status = LoanApplicationStatus.PENDING_ADMIN_APPROVAL.name),
            LoanApplication(id = "ln3", status = LoanApplicationStatus.REJECTED.name),
        )
        val resignations = listOf(
            ResignationApplication(id = "r1", status = ResignationStatus.PENDING_HR_REVIEW.name),
        )
        val audits = (1..12).map { i ->
            AuditLog(id = "log$i", action = "ACTION_$i", summary = "Summary $i", entityType = "EMP", createdAt = Timestamp(Date(1000L * i)))
        }
        val supports = listOf(
            SupportRequest(id = "s1", status = "OPEN"),
            SupportRequest(id = "s2", status = "RESOLVED"),
        )

        val snapshot = AdminDashboardCalculator.buildSnapshot(
            access = adminAccess(),
            todayIso = "2026-05-10",
            employees = employees,
            departments = departments,
            hrAccounts = hrs,
            attendanceRecords = attendance,
            leaveApplications = leaves,
            correctionRequests = corrections,
            overtimeApplications = overtimes,
            outdoorDutyRequests = outdoor,
            profileUpdateRequests = profileReqs,
            loanApplications = loans,
            resignationApplications = resignations,
            auditLogs = audits,
            supportRequests = supports,
        )

        assertEquals(4, snapshot.employees.totalEmployees)
        assertEquals(2, snapshot.employees.activeEmployees)
        assertEquals(2, snapshot.employees.inactiveEmployees)
        assertEquals(1, snapshot.employees.onLeaveStatusEmployees)
        assertEquals(3, snapshot.employees.totalHrAccounts)
        assertEquals(1, snapshot.employees.activeHrAccounts)
        assertEquals(1, snapshot.employees.pendingBackendHrAccounts)
        assertEquals(1, snapshot.employees.inactiveHrAccounts)

        assertEquals(1, snapshot.todayAttendance.present)
        assertEquals(1, snapshot.todayAttendance.late)
        assertEquals(0, snapshot.todayAttendance.absent)
        assertEquals(1, snapshot.todayAttendance.onLeave)
        assertEquals(100, snapshot.todayAttendance.attendanceRatePercent)

        assertEquals(7, snapshot.weeklyAttendance.size)
        assertEquals("2026-05-10", snapshot.weeklyAttendance.last().dateIso)
        assertEquals(4, snapshot.monthlyAttendance.totalRecords)
        assertEquals(75, snapshot.monthlyAttendance.attendanceRatePercent)

        assertEquals(2, snapshot.pendingApprovals.leave)
        assertEquals(1, snapshot.pendingApprovals.attendanceCorrections)
        assertEquals(1, snapshot.pendingApprovals.overtime)
        assertEquals(1, snapshot.pendingApprovals.outdoorDuty)
        assertEquals(1, snapshot.pendingApprovals.profileUpdates)
        assertEquals(2, snapshot.pendingApprovals.loans)
        assertEquals(1, snapshot.pendingApprovals.resignations)
        assertEquals(9, snapshot.pendingApprovals.totalVisible())

        assertEquals(2, snapshot.departmentSummaries.size)
        assertEquals("ICU", snapshot.departmentSummaries.first().departmentName)
        assertEquals(2, snapshot.departmentSummaries.first().activeEmployees)

        // Active employees only, sorted ascending by daysUntil
        assertEquals(2, snapshot.upcomingBirthdays.size)
        assertEquals("Asha Patil", snapshot.upcomingBirthdays[0].fullName)
        assertEquals(2, snapshot.upcomingBirthdays[0].daysUntil)
        assertEquals("Rohan Joshi", snapshot.upcomingBirthdays[1].fullName)
        assertEquals(10, snapshot.upcomingBirthdays[1].daysUntil)

        // Capped at 10 newest first
        assertEquals(10, snapshot.recentActivities.size)
        assertEquals("log12", snapshot.recentActivities.first().id)
        assertEquals(1, snapshot.openSupportCount)
    }

    @Test
    fun calculator_handlesYearWrapAndLeapYearBirthdays() {
        val employees = listOf(
            Employee(id = "e1", fullName = "New Year", active = true, employmentStatus = EmploymentStatus.ACTIVE.name, dateOfBirthIso = "1990-01-05"),
            Employee(id = "e2", fullName = "Leap Day", active = true, employmentStatus = EmploymentStatus.ACTIVE.name, dateOfBirthIso = "2000-02-29"),
        )
        val decWrap = AdminDashboardCalculator.computeUpcomingBirthdays(
            today = java.time.LocalDate.of(2026, 12, 25),
            employees = employees,
            departments = emptyList(),
        )
        assertEquals(1, decWrap.size)
        assertEquals("New Year", decWrap.first().fullName)
        assertEquals(11, decWrap.first().daysUntil)

        val leapFallback = AdminDashboardCalculator.computeUpcomingBirthdays(
            today = java.time.LocalDate.of(2027, 2, 20), // 2027 is non-leap
            employees = employees,
            departments = emptyList(),
        )
        assertEquals(1, leapFallback.size)
        assertEquals("2027-02-28", leapFallback.first().birthdayDateIso)
        assertEquals(8, leapFallback.first().daysUntil)
    }

    @Test
    fun calculator_partialHrPermissions_hideUnauthorizedCounts() {
        val access = AdminDashboardCallerAccess(
            uid = "u_hr",
            hospitalId = "h1",
            role = UserRole.HR_MANAGER,
            hrPermissions = HrPermissions(leaveRequestMgmt = true),
        )
        val snapshot = AdminDashboardCalculator.buildSnapshot(
            access = access,
            todayIso = "2026-05-10",
            employees = listOf(Employee(id = "e1", fullName = "A", active = true)),
            leaveApplications = listOf(LeaveApplication(id = "l1", requestStatus = LeaveRequestStatus.PENDING_HR_VERIFICATION.name)),
            loanApplications = listOf(LoanApplication(id = "ln1", status = LoanApplicationStatus.SUBMITTED.name)),
            auditLogs = listOf(AuditLog(id = "a1", action = "SECRET")),
        )
        assertFalse(snapshot.employees.available)
        assertFalse(snapshot.todayAttendance.available)
        assertEquals(1, snapshot.pendingApprovals.leave)
        assertNull(snapshot.pendingApprovals.loans)
        assertNull(snapshot.pendingApprovals.resignations)
        assertNull(snapshot.pendingApprovals.overtime)
        assertTrue(snapshot.recentActivities.isEmpty())
    }

    @Test
    fun roomCache_roundTripAndMigration3To4() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MedStaffLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val original = AdminDashboardSnapshot(
                hospitalId = "h1",
                userId = "u1",
                asOfDateIso = "2026-05-10",
                weeklyAttendance = listOf(DailyAttendancePoint("2026-05-10", "Sun", 5, 1, 0, 2)),
                recentActivities = listOf(AdminActivityItem("a1", "CREATE", "Added employee", "EMP", 123456L)),
                lastSyncedEpochMs = 999L,
            )
            val json = FirebaseAdminDashboardRepository.encodeSnapshot(original)
            db.adminDashboardCacheDao().upsertCache(
                AdminDashboardCacheEntity(
                    cacheKey = "h1::u1",
                    hospitalId = "h1",
                    userId = "u1",
                    snapshotJson = json,
                    lastSyncedEpochMs = 999L,
                    updatedAtEpochMs = 999L,
                ),
            )
            val loaded = db.adminDashboardCacheDao().getCache("h1::u1")
            assertNotNull(loaded)
            val decoded = FirebaseAdminDashboardRepository.decodeSnapshot(loaded!!.snapshotJson)
            assertNotNull(decoded)
            assertEquals("h1", decoded!!.hospitalId)
            assertEquals(1, decoded.weeklyAttendance.size)
            assertEquals(5, decoded.weeklyAttendance.first().present)
            assertEquals("Added employee", decoded.recentActivities.first().summary)
        } finally {
            db.close()
        }

        // Verify MIGRATION_3_4 creates admin_dashboard_cache cleanly
        val cfg = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(null)
            .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `ess_dashboard_cache` (`cache_key` TEXT NOT NULL PRIMARY KEY)")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        val sqlite = FrameworkSQLiteOpenHelperFactory().create(cfg).writableDatabase
        try {
            MedStaffLocalDatabase.MIGRATION_3_4.migrate(sqlite)
            val cursor = sqlite.query("SELECT name FROM sqlite_master WHERE type='table' AND name='admin_dashboard_cache'")
            assertTrue(cursor.moveToFirst())
            cursor.close()
        } finally {
            sqlite.close()
        }
    }

    @Test
    fun ui_displaysPopulatedDashboardOfflineBannerAndDispatchesQuickAction() {
        var clicked: AdminQuickActionKey? = null
        val snapshot = AdminDashboardCalculator.buildSnapshot(
            access = adminAccess(),
            todayIso = "2026-05-10",
            employees = listOf(Employee(id = "e1", fullName = "Dr. Neha", departmentId = "d1", active = true)),
            departments = listOf(Department(id = "d1", name = "Cardiology", active = true)),
            attendanceRecords = listOf(GpsAttendanceRecord(id = "a1", employeeId = "e1", attendanceDateIso = "2026-05-10", attendanceStatus = AttendanceRecordStatus.PRESENT.name)),
            leaveApplications = listOf(LeaveApplication(id = "l1", requestStatus = LeaveRequestStatus.PENDING_HR_VERIFICATION.name)),
        )

        composeTestRule.setContent {
            MedStaffTheme {
                AdminHrDashboardScreen(
                    uiState = AdminDashboardUiState(
                        loading = false,
                        isOffline = true,
                        isShowingCached = true,
                        snapshot = snapshot,
                        lastSyncedEpochMs = System.currentTimeMillis(),
                    ),
                    access = adminAccess(),
                    onRefresh = {},
                    onDismissError = {},
                    onQuickAction = { clicked = it },
                    onChangePassword = {},
                    onRevalidateSession = {},
                    onSignOut = {},
                )
            }
        }

        composeTestRule.onNodeWithTag("admin_hr_dashboard_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ad_offline_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ad_kpi_total_employees").assertIsDisplayed()
        composeTestRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("ad_quick_action_employees"))
        composeTestRule.onNodeWithTag("ad_quick_action_employees").performClick()
        assertEquals(AdminQuickActionKey.EMPLOYEES, clicked)
    }

    @Test
    fun ui_unauthorizedEmployee_showsRestrictedState() {
        composeTestRule.setContent {
            MedStaffTheme {
                AdminHrDashboardScreen(
                    uiState = AdminDashboardUiState(loading = false),
                    access = AdminDashboardCallerAccess(uid = "e1", hospitalId = "h1", role = UserRole.EMPLOYEE),
                    onRefresh = {},
                    onDismissError = {},
                    onQuickAction = {},
                    onChangePassword = {},
                    onRevalidateSession = {},
                    onSignOut = {},
                )
            }
        }
        composeTestRule.onNodeWithTag("admin_hr_dashboard_unauthorized").assertIsDisplayed()
    }

    @Test
    fun ui_zeroPermissionHr_showsLimitedAccessState() {
        val zeroHr = AdminDashboardCallerAccess(uid = "hr0", hospitalId = "h1", role = UserRole.HR_MANAGER, hrPermissions = HrPermissions())
        val emptySnapshot = AdminDashboardCalculator.buildSnapshot(access = zeroHr, todayIso = "2026-05-10")
        composeTestRule.setContent {
            MedStaffTheme {
                AdminHrDashboardScreen(
                    uiState = AdminDashboardUiState(loading = false, snapshot = emptySnapshot),
                    access = zeroHr,
                    onRefresh = {},
                    onDismissError = {},
                    onQuickAction = {},
                    onChangePassword = {},
                    onRevalidateSession = {},
                    onSignOut = {},
                )
            }
        }
        composeTestRule.onNodeWithTag("ad_no_permissions_state").assertIsDisplayed()
    }

    @Test
    fun ui_loadingAndErrorStates_displayed() {
        composeTestRule.setContent {
            MedStaffTheme {
                AdminHrDashboardScreen(
                    uiState = AdminDashboardUiState(loading = true, errorMessage = "Network failed"),
                    access = adminAccess(),
                    onRefresh = {},
                    onDismissError = {},
                    onQuickAction = {},
                    onChangePassword = {},
                    onRevalidateSession = {},
                    onSignOut = {},
                )
            }
        }
        composeTestRule.onNodeWithTag("ad_error_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ad_loading_state").assertIsDisplayed()
        composeTestRule.onNodeWithText("Network failed").assertIsDisplayed()
    }

    @Test
    fun marathiResources_loadCorrectly() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val cfg = Configuration(base.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("mr"))
        }
        val mrContext = base.createConfigurationContext(cfg)
        assertEquals("हॉस्पिटल अ‍ॅडमिन डॅशबोर्ड", mrContext.getString(R.string.ad_title_admin))
        assertEquals("प्रलंबित मंजुरी", mrContext.getString(R.string.ad_section_pending_approvals))
    }
}
