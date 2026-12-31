package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.core.UiState
import com.example.data.remote.SuperAdminAuthBackendClient
import com.example.domain.usecase.HrAccountPolicy
import com.example.models.AuditLog
import com.example.models.AuthMethod
import com.example.models.CreateHrAccountInput
import com.example.models.Employee
import com.example.models.HospitalAdminDashboardStats
import com.example.models.HrAccount
import com.example.models.HrAccountStatus
import com.example.models.HrFilter
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import com.example.models.HrProvisionResult
import com.example.models.UnifiedAuthSession
import com.example.models.UpdateHrAccountInput
import com.example.models.UserRole
import com.example.presentation.hr.CreateHrScreen
import com.example.presentation.hr.HrActivityHistoryScreen
import com.example.presentation.hr.HrCreateFormState
import com.example.presentation.hr.HrManagementScreen
import com.example.presentation.hr.HrPermissionsScreen
import com.example.presentation.hr.HrProfileScreen
import com.example.presentation.roles.HospitalAdminDashboardScreen
import com.example.ui.theme.MedStaffTheme
import com.example.utils.LocaleHelper
import kotlinx.coroutines.test.runTest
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HrPhase6Test {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun hrUserIdGenerationAndIndianMobileNormalizationWorkAcrossFormats() {
        val id = HrAccountPolicy.generateHrUserId("HSP-2026-ALPHA1")
        assertTrue("Expected HR-XXXXXX-XXXX format, got $id", HrAccountPolicy.isValidHrUserId(id))

        assertEquals("+919876543210", HrAccountPolicy.normalizeIndianMobile("9876543210"))
        assertEquals("+919876543210", HrAccountPolicy.normalizeIndianMobile("09876543210"))
        assertEquals("+919876543210", HrAccountPolicy.normalizeIndianMobile("91 98765-43210"))
        assertEquals("+919876543210", HrAccountPolicy.normalizeIndianMobile("+91-98765 43210"))
        assertNull(HrAccountPolicy.normalizeIndianMobile("1234567890")) // invalid starting digit
        assertNull(HrAccountPolicy.normalizeIndianMobile("98765"))

        // Case-insensitive uniqueness keys
        assertEquals(
            HrAccountPolicy.userIdIndexKey("hr-alpha1-k9q2"),
            HrAccountPolicy.userIdIndexKey("  HR-ALPHA1-K9Q2  "),
        )
        assertEquals(
            HrAccountPolicy.emailIndexKey("Priya.HR@Hospital.Org"),
            HrAccountPolicy.emailIndexKey("priya.hr@hospital.org"),
        )
        assertEquals(
            HrAccountPolicy.mobileIndexKey("+919876543210"),
            HrAccountPolicy.mobileIndexKey(HrAccountPolicy.normalizeIndianMobile("09876543210")!!),
        )
    }

    @Test
    fun rolePermissionsEnforceStrictHospitalAdminIsolationAndLeastPrivilege() {
        // Only Hospital Admin of same hospital can create/manage HR or modify permissions
        assertTrue(HrAccountPolicy.canCreateHrAccount(UserRole.HOSPITAL_ADMIN, "HOSP-A", "HOSP-A"))
        assertFalse(HrAccountPolicy.canCreateHrAccount(UserRole.HOSPITAL_ADMIN, "HOSP-A", "HOSP-B"))
        assertFalse(HrAccountPolicy.canCreateHrAccount(UserRole.HR_MANAGER, "HOSP-A", "HOSP-A"))
        assertFalse(HrAccountPolicy.canCreateHrAccount(UserRole.EMPLOYEE, "HOSP-A", "HOSP-A"))
        assertFalse(HrAccountPolicy.canCreateHrAccount(UserRole.SUPER_ADMIN, null, "HOSP-A"))
        assertTrue(HrAccountPolicy.canCreateHrAccount(UserRole.SUPER_ADMIN, null, "HOSP-A", superAdminOverrideAuthorized = true))

        assertFalse(HrAccountPolicy.canModifyHrPermissions(UserRole.HR_MANAGER, "HOSP-A", "HOSP-A"))
        assertTrue(HrAccountPolicy.canModifyHrPermissions(UserRole.HOSPITAL_ADMIN, "HOSP-A", "HOSP-A"))

        // Default permissions are ALL false — no sensitive permission granted automatically
        val defaults = HrPermissions()
        assertEquals(0, defaults.enabledCount())
        assertFalse(defaults.payrollProcess)
        assertFalse(defaults.payrollView)
        assertFalse(defaults.employeeDocumentMgmt)
        assertFalse(defaults.reportsView)

        val granted = defaults
            .withPermission(HrPermissionKey.ATTENDANCE_MGMT, true)
            .withPermission(HrPermissionKey.LEAVE_MGMT, true)

        // Active HR allowed only for granted modules within same hospital
        assertTrue(
            HrAccountPolicy.hasOperationalPermission(
                UserRole.HR_MANAGER, "HOSP-A", "HOSP-A", granted, HrPermissionKey.ATTENDANCE_MGMT, hrAccountActive = true,
            ),
        )
        assertFalse(
            HrAccountPolicy.hasOperationalPermission(
                UserRole.HR_MANAGER, "HOSP-A", "HOSP-A", granted, HrPermissionKey.PAYROLL_PROCESS, hrAccountActive = true,
            ),
        )
        // Cross-hospital denied even if permission enabled
        assertFalse(
            HrAccountPolicy.hasOperationalPermission(
                UserRole.HR_MANAGER, "HOSP-A", "HOSP-B", granted, HrPermissionKey.ATTENDANCE_MGMT, hrAccountActive = true,
            ),
        )
        // Deactivated HR immediately loses operational access
        assertFalse(
            HrAccountPolicy.hasOperationalPermission(
                UserRole.HR_MANAGER, "HOSP-A", "HOSP-A", granted, HrPermissionKey.ATTENDANCE_MGMT, hrAccountActive = false,
            ),
        )

        val summary = HrAccountPolicy.summarizePermissionChanges(defaults, granted)
        assertTrue(summary.contains("attendanceMgmt:ON"))
        assertTrue(summary.contains("leaveMgmt:ON"))
    }

    @Test
    fun validationRejectsBadEmailsMobilesDatesAndUserIds() {
        val valid = HrAccountPolicy.validateCreateInput(
            CreateHrAccountInput(
                hospitalId = "HOSP-A",
                hrUserId = "HR-ALPHA1-K9Q2",
                fullName = "Priya Kulkarni",
                mobile = "09876543210",
                email = "Priya.HR@Alpha.org",
                joiningDateIso = "2026-12-25",
            ),
        )
        assertTrue(valid.isValid)
        assertEquals("+919876543210", valid.normalizedMobile)
        assertEquals("priya.hr@alpha.org", valid.normalizedEmail)

        val invalid = HrAccountPolicy.validateCreateInput(
            CreateHrAccountInput(
                hospitalId = "HOSP-A",
                hrUserId = "BAD-ID",
                fullName = "A",
                mobile = "12345",
                email = "not-an-email",
                joiningDateIso = "2026-02-30",
            ),
        )
        assertFalse(invalid.isValid)
        assertNotNull(invalid.fullNameError)
        assertNotNull(invalid.mobileError)
        assertNotNull(invalid.emailError)
        assertNotNull(invalid.joiningDateError)
        assertNotNull(invalid.userIdError)

        val badUpdate = HrAccountPolicy.validateUpdateInput(
            UpdateHrAccountInput("Ok Name", "12345", "bad", "", "", "2026-13-01"),
        )
        assertFalse(badUpdate.isValid)
    }

    @Test
    fun hrProvisionClientRejectsNotConfiguredAndHttpAndNeverSimulatesPasswords() = runTest {
        val unconfigured = SuperAdminAuthBackendClient(baseUrlProvider = { "NOT_CONFIGURED" })
        assertFalse(unconfigured.isConfigured())
        val input = CreateHrAccountInput(
            hospitalId = "HOSP-A",
            hrUserId = "HR-ALPHA1-K9Q2",
            fullName = "Priya Kulkarni",
            mobile = "9876543210",
            email = "priya@alpha.test",
            joiningDateIso = "2026-12-25",
        )
        val res = unconfigured.createHrAccount("id_tok", input, "+919876543210", "priya@alpha.test")
        assertTrue(res is HrProvisionResult.BackendNotConfigured)
        assertTrue(unconfigured.requestHrPasswordReset("id_tok", "HOSP-A", "hr_1", "priya@alpha.test").isFailure)

        val insecure = SuperAdminAuthBackendClient(baseUrlProvider = { "http://insecure.example.com" })
        assertTrue(
            insecure.createHrAccount("id_tok", input, "+919876543210", "priya@alpha.test")
                is HrProvisionResult.BackendNotConfigured,
        )
    }

    @Test
    fun marathiLocalizationContainsPhase6HrStrings() {
        val baseContext = ApplicationProvider.getApplicationContext<android.content.Context>()
        val mrContext = LocaleHelper.createLocalizedContext(baseContext, "mr")
        assertEquals("एचआर व्यवस्थापन", mrContext.getString(R.string.hr_mgmt_title))
        assertEquals("एचआर परवानग्या", mrContext.getString(R.string.hr_permissions_title))
        assertEquals("एचआर तयार करा", mrContext.getString(R.string.hr_quick_create_hr))
    }

    private fun sampleSession(): UnifiedAuthSession = UnifiedAuthSession(
        sessionId = "sess_hadm_p6_01",
        uid = "uid_hadm_a",
        normalizedUserId = "HADM-ALPHA1-X9Q2",
        displayLabel = "Dr. Admin A",
        role = UserRole.HOSPITAL_ADMIN,
        hospitalId = "HOSP-A",
        hospitalName = "Alpha Care Hospital",
        authMethod = AuthMethod.TRUSTED_BACKEND,
        issuedAtEpochMs = System.currentTimeMillis(),
        expiresAtEpochMs = System.currentTimeMillis() + 1800_000L,
        lastValidatedAtEpochMs = System.currentTimeMillis(),
    )

    private fun sampleHr(): HrAccount = HrAccount(
        id = "hr_01",
        hospitalId = "HOSP-A",
        hrUserId = "HR-ALPHA1-K9Q2",
        fullName = "Priya Kulkarni",
        mobileNormalized = "+919876543210",
        mobileRaw = "9876543210",
        emailLower = "priya.hr@alpha.test",
        department = "HR",
        designation = "Executive",
        joiningDateIso = "2026-12-25",
        status = HrAccountStatus.PENDING_BACKEND.name,
        active = false,
        authUid = null,
        permissions = HrPermissions(attendanceMgmt = true).toFirestoreMap(),
    )

    @Test
    fun hospitalAdminDashboardShowsLiveStatsAndHrQuickActions() {
        val stats = HospitalAdminDashboardStats(
            totalEmployees = 42,
            totalHrAccounts = 3,
            activeHrAccounts = 2,
            inactiveHrAccounts = 1,
            pendingBackendHrAccounts = 0,
            recentlyAddedEmployees = listOf(Employee(id = "e1", employeeCode = "EMP-01", fullName = "Dr. Sneha")),
            recentHrActivities = listOf(AuditLog(id = "a1", action = "HR_ACCOUNT_CREATED", summary = "Created HR")),
        )
        composeRule.setContent {
            MedStaffTheme(darkTheme = false) {
                HospitalAdminDashboardScreen(
                    session = sampleSession(),
                    dashboardStatsState = UiState.Success(stats),
                    onChangePasswordClicked = {},
                    onRevalidateClicked = {},
                    onLogoutClicked = {},
                    onCreateHrClicked = {},
                    onManageHrClicked = {},
                )
            }
        }
        composeRule.onNodeWithText("42").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("hospital_admin_create_hr_button"))
        composeRule.onNodeWithTag("hospital_admin_create_hr_button").assertIsDisplayed()
        composeRule.onNodeWithTag("hospital_admin_manage_hr_button").assertIsDisplayed()
    }

    @Test
    fun hrManagementScreenRendersSearchFiltersAndAccountCard() {
        val hr = sampleHr()
        composeRule.setContent {
            MedStaffTheme(darkTheme = false) {
                HrManagementScreen(
                    hrAccountsState = UiState.Success(listOf(hr)),
                    filteredAccounts = listOf(hr),
                    searchQuery = "",
                    selectedFilter = HrFilter.ALL,
                    pageLimit = 25L,
                    onSearchChanged = {},
                    onFilterSelected = {},
                    onCreateHrClicked = {},
                    onHrClicked = {},
                    onLoadMoreClicked = {},
                    onRetryClicked = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("hr_management_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("hr_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("hr_account_card_HR-ALPHA1-K9Q2").assertIsDisplayed()
    }

    @Test
    fun createHrScreenRendersPendingBackendBannerAndSubmit() {
        composeRule.setContent {
            MedStaffTheme(darkTheme = false) {
                CreateHrScreen(
                    formState = HrCreateFormState(hrUserId = "HR-ALPHA1-K9Q2"),
                    isBackendConfigured = false,
                    onUpdateForm = {},
                    onRegenerateUserId = {},
                    onTogglePermission = { _, _ -> },
                    onSubmit = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("create_hr_screen").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("create_hr_submit_button"))
        composeRule.onNodeWithTag("create_hr_submit_button").assertIsDisplayed()
    }

    @Test
    fun hrPermissionsAndProfileAndHistoryRenderCleanly() {
        composeRule.setContent {
            MedStaffTheme(darkTheme = false) {
                HrPermissionsScreen(
                    hrName = "Priya Kulkarni",
                    hrUserId = "HR-ALPHA1-K9Q2",
                    permissions = HrPermissions(attendanceMgmt = true),
                    isBusy = false,
                    onTogglePermission = { _, _ -> },
                    onSaveClicked = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("hr_permissions_screen").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("hr_permissions_save_button"))
        composeRule.onNodeWithTag("hr_permissions_save_button").assertIsDisplayed()
    }

    @Test
    fun hrProfileScreenRendersCleanly() {
        composeRule.setContent {
            MedStaffTheme(darkTheme = false) {
                HrProfileScreen(
                    hr = sampleHr(),
                    isBusy = false,
                    onEditClicked = {},
                    onPermissionsClicked = {},
                    onActivityHistoryClicked = {},
                    onToggleActiveRequested = { _, _, _ -> },
                    onResetPasswordRequested = {},
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("hr_profile_screen").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("hr_profile_permissions_button"))
        composeRule.onNodeWithTag("hr_profile_permissions_button").assertIsDisplayed()
    }

    @Test
    fun hrActivityHistoryScreenRendersAuditEntries() {
        composeRule.setContent {
            MedStaffTheme(darkTheme = false) {
                HrActivityHistoryScreen(
                    hrName = "Priya Kulkarni",
                    logsState = UiState.Success(
                        listOf(
                            AuditLog(id = "l1", action = "HR_PERMISSIONS_CHANGED", summary = "attendanceMgmt:ON"),
                        ),
                    ),
                    onBackClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("hr_activity_history_screen").assertIsDisplayed()
        composeRule.onNodeWithText("HR_PERMISSIONS_CHANGED").assertIsDisplayed()
    }
}
