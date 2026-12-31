package com.example

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.EssCacheEntity
import com.example.data.local.MedStaffLocalDatabase
import com.example.domain.usecase.EssHelper
import com.example.models.AuthMethod
import com.example.models.Employee
import com.example.models.EssConstants
import com.example.models.EssDashboardConfig
import com.example.models.EssDashboardSnapshot
import com.example.models.EssEditableField
import com.example.models.EssModuleKey
import com.example.models.EssProfileUpdateFormInput
import com.example.models.EssSummaryCardKey
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import com.example.models.PayrollWorkflowStatus
import com.example.models.ProfileUpdateRequest
import com.example.models.SalarySlipRecord
import com.example.models.UnifiedAuthSession
import com.example.models.UserRole
import com.example.presentation.ess.AdminEssScreen
import com.example.presentation.ess.EmployeeEssDashboardScreen
import com.example.presentation.ess.EssUiState
import com.example.repositories.EssCallerAccess
import com.example.ui.theme.MedStaffTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EssPhase25Test {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleEmployee() = Employee(
        id = "emp_1",
        hospitalId = "hosp_1",
        userId = "uid_emp_1",
        employeeCode = "EMP-001",
        fullName = "Asha Kulkarni",
        departmentId = "dept_icu",
        designationId = "desig_nurse",
        phone = "9876543210",
        mobileNormalized = "+919876543210",
        email = "asha@hospital.org",
        emailLower = "asha@hospital.org",
        employmentStatus = "ACTIVE",
        joiningDateIso = "2024-01-10",
    )

    @Test
    fun phase25_hrPermissionsTotal63AndDefaultFalse() {
        val p = HrPermissions()
        assertEquals(63, HrPermissionKey.entries.size)
        assertEquals(0, p.enabledCount())
        assertFalse(p.employeeDashboardConfig)
        assertFalse(p.employeeProfileRequestMgmt)
        assertFalse(p.employeeSupportMgmt)
        assertFalse(p.employeeAnnouncementMgmt)
    }

    @Test
    fun phase25_greetingByHour() {
        assertEquals("morning", EssHelper.greetingKeyForHour(8))
        assertEquals("afternoon", EssHelper.greetingKeyForHour(13))
        assertEquals("evening", EssHelper.greetingKeyForHour(18))
        assertEquals("night", EssHelper.greetingKeyForHour(23))
        assertEquals("night", EssHelper.greetingKeyForHour(2))
    }

    @Test
    fun phase25_unavailableDataIsHonestNotAvailable() {
        val snap = EssHelper.buildDashboardSnapshot(
            hospitalId = "hosp_1",
            userId = "uid_emp_1",
            employee = null,
            departmentName = "",
            designationName = "",
            todayIso = "2026-12-29",
            hour24 = 9,
            attendanceRecords = emptyList(),
            correctionRequests = emptyList(),
            leaveBalance = null,
            leaveApplications = emptyList(),
            shiftAssignments = emptyList(),
            holidays = emptyList(),
            salarySlips = emptyList(),
            loanAccounts = emptyList(),
            handoverTasks = emptyList(),
            notifications = emptyList(),
            lastSyncedEpochMs = 0L,
        )
        assertEquals(EssConstants.NOT_AVAILABLE, snap.todayAttendanceText)
        assertEquals(EssConstants.NOT_AVAILABLE, snap.monthlyAttendanceText)
        assertEquals(EssConstants.NOT_AVAILABLE, snap.leaveBalanceText)
        assertEquals(EssConstants.NOT_AVAILABLE, snap.currentShiftText)
        assertEquals(EssConstants.NOT_AVAILABLE, snap.latestSalarySlipText)
        assertEquals(EssConstants.NOT_AVAILABLE, snap.loanOutstandingText)
        assertEquals(EssConstants.NOT_AVAILABLE, snap.notificationsText)
    }

    @Test
    fun phase25_salarySlipGuardHidesDraftAndShowsFinalized() {
        val draft = SalarySlipRecord(id = "s1", isLatestVersion = true, paymentStatus = PayrollWorkflowStatus.DRAFT.name)
        val calc = SalarySlipRecord(id = "s2", isLatestVersion = true, paymentStatus = PayrollWorkflowStatus.CALCULATED.name)
        val hrVerified = SalarySlipRecord(id = "s3", isLatestVersion = true, paymentStatus = "HR_VERIFIED")
        val oldFinal = SalarySlipRecord(id = "s4", isLatestVersion = false, paymentStatus = PayrollWorkflowStatus.FINALIZED.name)
        val finalized = SalarySlipRecord(id = "s5", isLatestVersion = true, paymentStatus = PayrollWorkflowStatus.FINALIZED.name)
        val paid = SalarySlipRecord(id = "s6", isLatestVersion = true, paymentStatus = PayrollWorkflowStatus.PAID.name)

        assertFalse(EssHelper.isVisibleEmployeeSalarySlip(draft))
        assertFalse(EssHelper.isVisibleEmployeeSalarySlip(calc))
        assertFalse(EssHelper.isVisibleEmployeeSalarySlip(hrVerified))
        assertFalse(EssHelper.isVisibleEmployeeSalarySlip(oldFinal))
        assertTrue(EssHelper.isVisibleEmployeeSalarySlip(finalized))
        assertTrue(EssHelper.isVisibleEmployeeSalarySlip(paid))
    }

    @Test
    fun phase25_configControlsCardOrderVisibilityAndDisabledModules() {
        val cfg = EssDashboardConfig(
            visibleCards = listOf(EssSummaryCardKey.LEAVE_BALANCE.key, EssSummaryCardKey.LOAN_OUTSTANDING.key),
            cardOrder = listOf(EssSummaryCardKey.LOAN_OUTSTANDING.key, EssSummaryCardKey.LEAVE_BALANCE.key),
            disabledModules = listOf(EssModuleKey.LOAN_ADVANCE.key),
        )
        assertFalse(EssHelper.isModuleEnabled(cfg, EssModuleKey.LOAN_ADVANCE))
        assertTrue(EssHelper.isModuleEnabled(cfg, EssModuleKey.LEAVE))
        val cards = EssHelper.buildSummaryCards(EssDashboardSnapshot(), cfg)
        // LOAN_OUTSTANDING hidden because LOAN_ADVANCE module is disabled
        assertEquals(listOf(EssSummaryCardKey.LEAVE_BALANCE), cards.map { it.key })

        val searchItems = EssHelper.buildSearchItems(cfg, emptyList(), emptyList(), emptyList())
        assertTrue(EssHelper.filterSearchItems("loan", cfg, searchItems).isEmpty())
    }

    @Test
    fun phase25_profileUpdateValidationBlocksDuplicateAndDisabledAndInvalid() {
        val emp = sampleEmployee()
        val cfg = EssDashboardConfig(editableProfileFields = listOf(EssEditableField.MOBILE.name, EssEditableField.ADDRESS.name))

        // Duplicate pending request blocked
        val pendingRes = EssHelper.validateProfileUpdateInput(
            employee = emp,
            config = cfg,
            input = EssProfileUpdateFormInput(mobile = "9876543211", reason = "Changed SIM"),
            existingRequests = listOf(ProfileUpdateRequest(id = "r1", status = "PENDING")),
        )
        assertFalse(pendingRes.valid)

        // Disabled field blocked
        val disabledRes = EssHelper.validateProfileUpdateInput(
            employee = emp,
            config = cfg,
            input = EssProfileUpdateFormInput(email = "new@hospital.org", reason = "Updated email"),
            existingRequests = emptyList(),
        )
        assertFalse(disabledRes.valid)

        // Duplicate mobile blocked
        val dupMob = EssHelper.validateProfileUpdateInput(
            employee = emp,
            config = cfg,
            input = EssProfileUpdateFormInput(mobile = "9876543219", reason = "New number"),
            existingRequests = emptyList(),
            duplicateMobileFound = true,
        )
        assertFalse(dupMob.valid)

        // Valid mobile update
        val ok = EssHelper.validateProfileUpdateInput(
            employee = emp,
            config = cfg,
            input = EssProfileUpdateFormInput(mobile = "9876543212", reason = "Personal mobile changed"),
            existingRequests = emptyList(),
        )
        assertTrue(ok.valid)
        assertEquals("+919876543212", ok.normalizedMobile)
    }

    @Test
    fun phase25_cacheStalenessCheckAndRoomDaoRoundTrip() = runBlocking {
        val now = 2_000_000L
        assertTrue(EssHelper.isCacheStale(0L, now))
        assertFalse(EssHelper.isCacheStale(now - 60_000L, now))
        assertTrue(EssHelper.isCacheStale(now - EssConstants.CACHE_STALE_THRESHOLD_MS - 1_000L, now))

        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, MedStaffLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.essCacheDao()
            dao.upsertCache(
                EssCacheEntity(
                    cacheKey = "hosp_1:uid_emp_1",
                    hospitalId = "hosp_1",
                    userId = "uid_emp_1",
                    employeeId = "emp_1",
                    snapshotJson = "{\"fullName\":\"Asha Kulkarni\"}",
                    readAnnouncementIdsCsv = "ann_1,ann_2",
                    lastSyncedEpochMs = now,
                    updatedAtEpochMs = now,
                ),
            )
            val loaded = dao.getCache("hosp_1:uid_emp_1")
            assertEquals("emp_1", loaded?.employeeId)
            assertEquals("ann_1,ann_2", loaded?.readAnnouncementIdsCsv)
            dao.clearForUser("hosp_1", "uid_emp_1")
            assertEquals(null, dao.getCache("hosp_1:uid_emp_1"))
        } finally {
            db.close()
        }
    }

    @Test
    fun phase25_marathiStringsExist() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val config = Configuration(ctx.resources.configuration)
        config.setLocale(Locale("mr"))
        val mrCtx = ctx.createConfigurationContext(config)
        val title = mrCtx.getString(R.string.ess_dashboard_title)
        assertTrue(title.isNotBlank())
        assertTrue(mrCtx.getString(R.string.ess_nav_home).isNotBlank())
        assertTrue(mrCtx.getString(R.string.ess_support_title).isNotBlank())
    }

    @Test
    fun phase25_employeeEssDashboardAndAdminEssScreenRender() {
        val session = UnifiedAuthSession(
            sessionId = "sess_123456",
            uid = "uid_emp_1",
            normalizedUserId = "EMP-001",
            displayLabel = "Asha Kulkarni",
            role = UserRole.EMPLOYEE,
            hospitalId = "hosp_1",
            hospitalName = "Care Hospital",
            employeeId = "emp_1",
            authMethod = AuthMethod.GOOGLE_SIGN_IN,
            issuedAtEpochMs = 1_000_000L,
            expiresAtEpochMs = 9_999_999_999_000L,
            lastValidatedAtEpochMs = 1_000_000L,
        )
        val snap = EssDashboardSnapshot(
            hospitalId = "hosp_1",
            userId = "uid_emp_1",
            employeeId = "emp_1",
            employeeCode = "EMP-001",
            fullName = "Asha Kulkarni",
            departmentName = "ICU",
            designationName = "Staff Nurse",
            employmentStatus = "ACTIVE",
            todayDateIso = "2026-12-29",
            greetingKey = "morning",
        )
        val cfg = EssDashboardConfig(hospitalId = "hosp_1")
        val state = EssUiState(
            loading = false,
            isOnline = false,
            isFromCache = true,
            isCacheStale = true,
            hospitalId = "hosp_1",
            userId = "uid_emp_1",
            employee = sampleEmployee(),
            config = cfg,
            snapshot = snap,
            summaryCards = EssHelper.buildSummaryCards(snap, cfg),
        )
        composeRule.setContent {
            MedStaffTheme {
                EmployeeEssDashboardScreen(
                    session = session,
                    state = state,
                    onRefresh = {},
                    onSearchChange = {},
                    onOpenModule = {},
                    onOpenQuickCorrection = {},
                    onOpenQuickLeave = {},
                    onOpenQuickLoan = {},
                    onOpenIdCard = {},
                    onOpenEmploymentDocs = {},
                    onSubmitProfileUpdate = {},
                    onCancelProfileUpdate = {},
                    onSelectNotifFilter = {},
                    onMarkNotifRead = {},
                    onMarkAllNotifRead = {},
                    onSubmitSupportRequest = { _, _, _, _ -> },
                    onChangePasswordClicked = {},
                    onRevalidateClicked = {},
                    onLogoutClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("ess_dashboard_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("ess_hero_header").assertIsDisplayed()
        composeRule.onNodeWithTag("ess_offline_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("ess_bottom_nav").assertIsDisplayed()
    }

    @Test
    fun phase25_adminEssScreenRendersTabs() {
        val access = EssCallerAccess(
            uid = "uid_admin",
            role = UserRole.HOSPITAL_ADMIN,
            hospitalId = "hosp_1",
            hrAccountActive = true,
        )
        composeRule.setContent {
            MedStaffTheme {
                AdminEssScreen(
                    access = access,
                    state = EssUiState(loading = false, hospitalId = "hosp_1", userId = "uid_admin"),
                    onSaveConfig = {},
                    onReviewProfileRequest = { _, _, _ -> },
                    onUpdateSupportRequest = { _, _, _, _ -> },
                    onCreateAnnouncement = { _, _, _ -> },
                    onToggleAnnouncement = { _, _ -> },
                    onBack = {},
                )
            }
        }
        composeRule.onNodeWithTag("admin_ess_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("ess_admin_tab_config").assertIsDisplayed()
        composeRule.onNodeWithTag("ess_admin_tab_profile").assertIsDisplayed()
        composeRule.onNodeWithTag("ess_admin_tab_support").assertIsDisplayed()
        composeRule.onNodeWithTag("ess_admin_tab_announce").assertIsDisplayed()
        composeRule.onNodeWithTag("ess_admin_tab_audit").performScrollTo().assertIsDisplayed()
    }
}
