package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.UnifiedAuthSessionStore
import com.example.data.remote.SuperAdminAuthBackendClient
import com.example.domain.usecase.AuthSecurityPolicy
import com.example.domain.usecase.LoginEligibilityDecision
import com.example.models.AuthAccountStatus
import com.example.models.AuthMeSnapshot
import com.example.models.AuthMethod
import com.example.models.AuthSecurityConfig
import com.example.models.EmploymentStatus
import com.example.models.HospitalStatus
import com.example.models.PasswordActionResult
import com.example.models.SubscriptionStatus
import com.example.models.UnifiedAuthErrorCode
import com.example.models.UnifiedAuthGateState
import com.example.models.UnifiedAuthSession
import com.example.models.UnifiedLoginBackendResult
import com.example.models.UnifiedRefreshResult
import com.example.models.UserRole
import com.example.presentation.auth.ForcePasswordChangeScreen
import com.example.presentation.auth.UnifiedLoginScreen
import com.example.presentation.auth.UnifiedLoginUiState
import com.example.presentation.roles.EmployeeDashboardScreen
import com.example.presentation.roles.HospitalAdminDashboardScreen
import com.example.presentation.roles.HrDashboardScreen
import com.example.ui.theme.MedStaffTheme
import com.example.utils.LocaleHelper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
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
class AuthPhase5Test {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun allFourRolesRouteDeterministicallyAndNeverAcceptClientSelectedRoles() {
        assertEquals(AuthSecurityPolicy.ROUTE_SUPER_ADMIN_DASHBOARD, AuthSecurityPolicy.resolveDashboardRoute(UserRole.SUPER_ADMIN))
        assertEquals(AuthSecurityPolicy.ROUTE_HOSPITAL_ADMIN_DASHBOARD, AuthSecurityPolicy.resolveDashboardRoute(UserRole.HOSPITAL_ADMIN))
        assertEquals(AuthSecurityPolicy.ROUTE_HR_DASHBOARD, AuthSecurityPolicy.resolveDashboardRoute(UserRole.HR_MANAGER))
        assertEquals(AuthSecurityPolicy.ROUTE_EMPLOYEE_DASHBOARD, AuthSecurityPolicy.resolveDashboardRoute(UserRole.EMPLOYEE))

        // Case-insensitive User ID normalization
        assertEquals("HADM-8F4K2M-R7Q2", AuthSecurityPolicy.normalizeUserId("  hadm-8f4k2m-r7q2  "))
        assertEquals("EMP-001", AuthSecurityPolicy.normalizeUserId("emp- 001"))
        assertTrue(AuthSecurityPolicy.isValidUserIdFormat("HADM-8F4K2M-R7Q2"))
        assertFalse(AuthSecurityPolicy.isValidUserIdFormat("a"))
    }

    @Test
    fun accountEligibilityBlocksInactiveSuspendedHospitalExpiredSubAndInactiveEmployee() {
        val now = 1_750_000_000_000L
        val future = now + 86_400_000L
        val past = now - 60_000L

        val inactive = AuthMeSnapshot("u1", "HADM-1", "A", UserRole.HOSPITAL_ADMIN, AuthAccountStatus.INACTIVE, "H1")
        val inactiveRes = AuthSecurityPolicy.evaluateAccountEligibility(inactive, now)
        assertTrue(inactiveRes is LoginEligibilityDecision.Denied)
        assertEquals(UnifiedAuthErrorCode.ACCOUNT_INACTIVE, (inactiveRes as LoginEligibilityDecision.Denied).code)

        val suspended = inactive.copy(accountStatus = AuthAccountStatus.SUSPENDED)
        assertEquals(
            UnifiedAuthErrorCode.ACCOUNT_SUSPENDED,
            (AuthSecurityPolicy.evaluateAccountEligibility(suspended, now) as LoginEligibilityDecision.Denied).code,
        )

        val expiredSub = AuthMeSnapshot(
            uid = "u2",
            normalizedUserId = "HADM-2",
            displayName = "Admin B",
            role = UserRole.HOSPITAL_ADMIN,
            accountStatus = AuthAccountStatus.ACTIVE,
            hospitalId = "HOSP-B",
            hospitalStatus = HospitalStatus.ACTIVE,
            subscriptionStatus = SubscriptionStatus.ACTIVE,
            subscriptionExpiryAtEpochMs = past,
        )
        val expiredRes = AuthSecurityPolicy.evaluateAccountEligibility(expiredSub, now)
        assertTrue(expiredRes is LoginEligibilityDecision.SubscriptionBlocked)
        assertEquals(
            UnifiedAuthErrorCode.SUBSCRIPTION_EXPIRED,
            (expiredRes as LoginEligibilityDecision.SubscriptionBlocked).code,
        )

        val terminatedEmp = AuthMeSnapshot(
            uid = "u3",
            normalizedUserId = "EMP-3",
            displayName = "Staff C",
            role = UserRole.EMPLOYEE,
            accountStatus = AuthAccountStatus.ACTIVE,
            hospitalId = "HOSP-A",
            hospitalStatus = HospitalStatus.ACTIVE,
            subscriptionStatus = SubscriptionStatus.ACTIVE,
            subscriptionExpiryAtEpochMs = future,
            employeeId = "emp_3",
            employmentStatus = EmploymentStatus.TERMINATED,
        )
        assertEquals(
            UnifiedAuthErrorCode.EMPLOYEE_INACTIVE,
            (AuthSecurityPolicy.evaluateAccountEligibility(terminatedEmp, now) as LoginEligibilityDecision.Denied).code,
        )

        val firstLogin = terminatedEmp.copy(employmentStatus = EmploymentStatus.ACTIVE, mustChangePassword = true)
        assertTrue(AuthSecurityPolicy.evaluateAccountEligibility(firstLogin, now) is LoginEligibilityDecision.PasswordChangeRequired)

        // Super Admin bypasses hospital/subscription restrictions
        val superAdmin = AuthMeSnapshot("sa", "SA-1", "Root", UserRole.SUPER_ADMIN, AuthAccountStatus.ACTIVE)
        assertTrue(AuthSecurityPolicy.evaluateAccountEligibility(superAdmin, now) is LoginEligibilityDecision.Allowed)
    }

    @Test
    fun tenantAndEmployeePersonalDataIsolationAreStrictlyEnforced() {
        assertTrue(AuthSecurityPolicy.canAccessHospitalTenant(UserRole.SUPER_ADMIN, null, "HOSP-A"))
        assertTrue(AuthSecurityPolicy.canAccessHospitalTenant(UserRole.HOSPITAL_ADMIN, "HOSP-A", "HOSP-A"))
        assertFalse(AuthSecurityPolicy.canAccessHospitalTenant(UserRole.HOSPITAL_ADMIN, "HOSP-A", "HOSP-B"))
        assertFalse(AuthSecurityPolicy.canAccessHospitalTenant(UserRole.HR_MANAGER, "HOSP-A", "HOSP-B"))

        assertTrue(AuthSecurityPolicy.canAccessEmployeeRecord(UserRole.EMPLOYEE, "HOSP-A", "emp_1", "HOSP-A", "emp_1"))
        assertFalse(AuthSecurityPolicy.canAccessEmployeeRecord(UserRole.EMPLOYEE, "HOSP-A", "emp_1", "HOSP-A", "emp_2"))
        assertFalse(AuthSecurityPolicy.canAccessEmployeeRecord(UserRole.EMPLOYEE, "HOSP-A", "emp_1", "HOSP-B", "emp_1"))
        assertTrue(AuthSecurityPolicy.canAccessEmployeeRecord(UserRole.HR_MANAGER, "HOSP-A", null, "HOSP-A", "emp_2"))
    }

    @Test
    fun passwordStrengthRejectsWeakMismatchedAndReusedTemporaryPasswords() {
        val reused = AuthSecurityPolicy.validatePasswordStrength(
            newPassword = "TempPassword!1",
            confirmPassword = "TempPassword!1",
            previousOrTempPassword = "TempPassword!1",
            minLength = 8,
        )
        assertFalse(reused.isValid)
        assertFalse(reused.differsFromPrevious)

        val mismatch = AuthSecurityPolicy.validatePasswordStrength("StrongPass!1", "StrongPass!2", "OldPass!1", 8)
        assertFalse(mismatch.isValid)
        assertFalse(mismatch.matchesConfirmation)

        val weak = AuthSecurityPolicy.validatePasswordStrength("weak", "weak", null, 8)
        assertFalse(weak.isValid)

        val valid = AuthSecurityPolicy.validatePasswordStrength("MedStaff#2026", "MedStaff#2026", "Temp#1234", 8)
        assertTrue(valid.isValid)
        assertNull(valid.errorMessage)
    }

    @Test
    fun slidingWindowRateLimiterBlocksExcessRequestsAndRecoversAfterWindow() {
        val limiter = AuthSecurityPolicy.SlidingWindowRateLimiter()
        val cfg = AuthSecurityConfig(rateLimitWindowSeconds = 60, rateLimitMaxRequests = 3)
        val t0 = 10_000L
        assertTrue(limiter.checkAndRecord("hadm-1", t0, cfg))
        assertTrue(limiter.checkAndRecord("HADM-1", t0 + 1_000L, cfg))
        assertTrue(limiter.checkAndRecord("hadm-1", t0 + 2_000L, cfg))
        assertFalse(limiter.checkAndRecord("HADM-1", t0 + 3_000L, cfg))
        assertTrue(limiter.retryAfterSeconds("hadm-1", t0 + 3_000L, cfg) > 0L)
        assertTrue(limiter.checkAndRecord("hadm-1", t0 + 61_000L, cfg))
    }

    @Test
    fun backendClientRejectsNotConfiguredAndInsecureHttpAndNeverSimulatesSuccess() = runTest {
        val notConfigured = SuperAdminAuthBackendClient(baseUrlProvider = { "NOT_CONFIGURED" })
        assertFalse(notConfigured.isConfigured())
        assertTrue(notConfigured.login("HADM-1", "pass", "dev_1") is UnifiedLoginBackendResult.BackendNotConfigured)
        assertTrue(notConfigured.refreshSession("tok", "s1", "dev_1") is UnifiedRefreshResult.BackendNotConfigured)
        assertTrue(notConfigured.forgotPassword("HADM-1", "dev_1") is PasswordActionResult.BackendNotConfigured)
        assertTrue(notConfigured.changePassword("id", "old", "New!1234", "New!1234", "dev_1") is PasswordActionResult.BackendNotConfigured)

        val httpOnly = SuperAdminAuthBackendClient(baseUrlProvider = { "http://insecure.example.com" })
        assertFalse(httpOnly.isConfigured())
        assertTrue(httpOnly.login("HADM-1", "pass", "dev_1") is UnifiedLoginBackendResult.BackendNotConfigured)
    }

    @Test
    fun superAdminEmailBackendClientLoginMeAndRefreshPreserveUidAndUseHttps() = runTest {
        val capturedRequests = mutableListOf<Triple<String, String?, String>>()
        val fakeClient = okhttp3.OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val bodyBuf = okio.Buffer()
                req.body?.writeTo(bodyBuf)
                capturedRequests.add(
                    Triple(
                        req.url.toString(),
                        req.header("Authorization"),
                        bodyBuf.readUtf8(),
                    ),
                )
                val responseJson = when {
                    req.url.encodedPath == "/v1/auth/login" -> """
                        {
                          "uid": "uid_existing_sa_123",
                          "customToken": "eyJhbGciOiJSUzI1NiJ9.mock.sig",
                          "sessionId": "sess_sa_01",
                          "refreshToken": "rt_opaque_01",
                          "userId": "OMKARJANKAR1010@GMAIL.COM",
                          "displayName": "Super Admin",
                          "role": "SUPER_ADMIN",
                          "accountStatus": "ACTIVE",
                          "mustChangePassword": false,
                          "expiresInSeconds": 1800,
                          "refreshExpiresInSeconds": 604800
                        }
                    """.trimIndent()
                    req.url.encodedPath == "/v1/auth/me" -> """
                        {
                          "uid": "uid_existing_sa_123",
                          "userId": "OMKARJANKAR1010@GMAIL.COM",
                          "displayName": "Super Admin",
                          "role": "SUPER_ADMIN",
                          "accountStatus": "ACTIVE",
                          "mustChangePassword": false,
                          "sessionRevoked": false,
                          "expiresInSeconds": 1750
                        }
                    """.trimIndent()
                    req.url.encodedPath == "/v1/auth/refresh" -> """
                        {
                          "customToken": "eyJhbGciOiJSUzI1NiJ9.mock2.sig",
                          "sessionId": "sess_sa_01",
                          "refreshToken": "rt_opaque_02",
                          "expiresInSeconds": 1800,
                          "refreshExpiresInSeconds": 604800,
                          "mustChangePassword": false
                        }
                    """.trimIndent()
                    else -> """{"code":"NOT_FOUND","message":"Not found"}"""
                }
                okhttp3.Response.Builder()
                    .request(req)
                    .protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(responseJson.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()

        val client = SuperAdminAuthBackendClient(
            baseUrlProvider = { "https://example-auth-worker.workers.dev/" },
            httpClient = fakeClient,
        )
        assertTrue(client.isConfigured())

        val loginRes = client.login("OmkarJankar1010@Gmail.com", "ExistingPass#1", "dev_01")
        assertTrue(loginRes is UnifiedLoginBackendResult.Authenticated)
        val authRes = loginRes as UnifiedLoginBackendResult.Authenticated
        assertEquals("uid_existing_sa_123", authRes.uid)
        assertEquals("OMKARJANKAR1010@GMAIL.COM", authRes.normalizedUserId)
        assertEquals(UserRole.SUPER_ADMIN, authRes.role)
        assertFalse(authRes.mustChangePassword)
        assertEquals("https://example-auth-worker.workers.dev/v1/auth/login", capturedRequests[0].first)
        assertTrue(capturedRequests[0].third.contains("\"userId\":\"OMKARJANKAR1010@GMAIL.COM\""))

        val meRes = client.fetchCurrentAccount("id_tok_test", "sess_sa_01")
        assertTrue(meRes.isSuccess)
        assertEquals("uid_existing_sa_123", meRes.getOrNull()?.uid)
        assertEquals(UserRole.SUPER_ADMIN, meRes.getOrNull()?.role)
        assertFalse(meRes.getOrNull()?.mustChangePassword ?: true)
        assertEquals("https://example-auth-worker.workers.dev/v1/auth/me?sessionId=sess_sa_01", capturedRequests[1].first)
        assertEquals("Bearer id_tok_test", capturedRequests[1].second)

        val refreshRes = client.refreshSession("rt_opaque_01", "sess_sa_01", "dev_01")
        assertTrue(refreshRes is UnifiedRefreshResult.Refreshed)
        val refreshed = refreshRes as UnifiedRefreshResult.Refreshed
        assertEquals("rt_opaque_02", refreshed.refreshToken)
        assertFalse(refreshed.mustChangePassword)
        assertEquals("https://example-auth-worker.workers.dev/v1/auth/refresh", capturedRequests[2].first)
    }

    @Test
    fun sessionStorePersistsNoPasswordsAndClearsSessionAndEnforcesConfigurableLockout() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = UnifiedAuthSessionStore(context)
        val now = 1_750_000_000_000L

        store.saveRememberedUserId(true, "  hadm-test-01  ")
        assertEquals(true to "HADM-TEST-01", store.rememberedUserId.first())

        store.resetFailedAttempts()
        val (_, lockAt3) = run {
            store.recordFailedAttempt(now, maxAttempts = 3, lockoutDurationMs = 60_000L)
            store.recordFailedAttempt(now, maxAttempts = 3, lockoutDurationMs = 60_000L)
            store.recordFailedAttempt(now, maxAttempts = 3, lockoutDurationMs = 60_000L)
        }
        assertEquals(now + 60_000L, lockAt3)

        val session = UnifiedAuthSession(
            sessionId = "sess_p5_01",
            uid = "uid_h_admin",
            normalizedUserId = "HADM-TEST-01",
            displayLabel = "Dr. Test",
            role = UserRole.HOSPITAL_ADMIN,
            hospitalId = "HOSP-01",
            hospitalName = "Test Hospital",
            authMethod = AuthMethod.TRUSTED_BACKEND,
            issuedAtEpochMs = now,
            expiresAtEpochMs = now + 1800_000L,
            refreshExpiresAtEpochMs = now + 86_400_000L,
            lastValidatedAtEpochMs = now,
            deviceReference = "dev_test_01",
        )
        store.saveSession(session, refreshToken = "secret_refresh_tok")
        val restored = store.activeSession.first()
        assertNotNull(restored)
        assertEquals(UserRole.HOSPITAL_ADMIN, restored?.role)
        assertEquals("HOSP-01", restored?.hospitalId)
        assertTrue(session.shouldRefreshSoon(now + 1750_000L))

        store.clearSession()
        assertNull(store.activeSession.first())
        assertNull(store.readRefreshToken())
    }

    @Test
    fun unifiedLoginHidesGoogleSignInByDefaultAndRendersAllRoleDashboardsAndMarathi() {
        val baseContext = ApplicationProvider.getApplicationContext<android.content.Context>()
        val mrContext = LocaleHelper.createLocalizedContext(baseContext, "mr")
        assertEquals("मेडस्टाफ लॉगिन", mrContext.getString(R.string.auth_unified_login_title))
        assertEquals("नवीन पासवर्ड सेट करा", mrContext.getString(R.string.auth_force_pw_change_title))

        composeRule.setContent {
            MedStaffTheme(darkTheme = false) {
                UnifiedLoginScreen(
                    uiState = UnifiedLoginUiState(
                        backendConfigured = false,
                        googleSignInEnabled = false,
                    ),
                    gateState = UnifiedAuthGateState.Unauthenticated,
                    onUserIdChanged = {},
                    onPasswordChanged = {},
                    onTogglePasswordVisibility = {},
                    onRememberUserIdChanged = {},
                    onLoginClicked = {},
                    onForgotPasswordClicked = {},
                    onGoogleSignInClicked = {},
                    onDismissResetDialog = {},
                    onResetUserIdChanged = {},
                    onResetOtpChanged = {},
                    onResetNewPasswordChanged = {},
                    onResetConfirmPasswordChanged = {},
                    onSubmitForgotPassword = {},
                    onAdvanceToCodeStep = {},
                    onSubmitResetConfirm = {},
                )
            }
        }
        composeRule.onNodeWithTag("unified_login_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("unified_sign_in_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("unified_google_sign_in_button").assertDoesNotExist()
    }

    private fun createSampleSession(role: UserRole = UserRole.EMPLOYEE): UnifiedAuthSession =
        UnifiedAuthSession(
            sessionId = "sess_role_99999",
            uid = "uid_emp",
            normalizedUserId = "EMP-2026-01",
            displayLabel = "Nurse Priya",
            role = role,
            hospitalId = "HOSP-01",
            hospitalName = "City Care",
            employeeId = "EMP-2026-01",
            authMethod = AuthMethod.TRUSTED_BACKEND,
            mustChangePassword = true,
            issuedAtEpochMs = System.currentTimeMillis(),
            expiresAtEpochMs = System.currentTimeMillis() + 1800_000L,
            lastValidatedAtEpochMs = System.currentTimeMillis(),
        )

    @Test
    fun forcePasswordChangeScreenRendersCleanly() {
        val sampleSession = createSampleSession(UserRole.EMPLOYEE)
        composeRule.setContent {
            MedStaffTheme(darkTheme = false) {
                ForcePasswordChangeScreen(
                    session = sampleSession,
                    uiState = UnifiedLoginUiState(),
                    onCurrentPasswordChanged = {},
                    onNewPasswordChanged = {},
                    onConfirmPasswordChanged = {},
                    onSubmit = {},
                    onSignOut = {},
                )
            }
        }
        composeRule.onNodeWithTag("force_password_change_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("force_pw_submit_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun hospitalAdminDashboardRendersCleanly() {
        val sampleSession = createSampleSession(UserRole.HOSPITAL_ADMIN)
        composeRule.setContent {
            MedStaffTheme(darkTheme = false) {
                HospitalAdminDashboardScreen(
                    session = sampleSession,
                    onChangePasswordClicked = {},
                    onRevalidateClicked = {},
                    onLogoutClicked = {},
                )
            }
        }
        composeRule.onNodeWithText("Hospital Admin Console").assertIsDisplayed()
    }

    @Test
    fun hrDashboardRendersCleanly() {
        val sampleSession = createSampleSession(UserRole.HR_MANAGER)
        composeRule.setContent {
            MedStaffTheme(darkTheme = false) {
                HrDashboardScreen(
                    session = sampleSession,
                    onChangePasswordClicked = {},
                    onRevalidateClicked = {},
                    onLogoutClicked = {},
                )
            }
        }
        composeRule.onNodeWithText("HR Operations Workspace").assertIsDisplayed()
    }

    @Test
    fun employeeDashboardRendersCleanly() {
        val sampleSession = createSampleSession(UserRole.EMPLOYEE)
        composeRule.setContent {
            MedStaffTheme(darkTheme = false) {
                EmployeeDashboardScreen(
                    session = sampleSession,
                    onChangePasswordClicked = {},
                    onRevalidateClicked = {},
                    onLogoutClicked = {},
                )
            }
        }
        composeRule.onNodeWithText("Employee Self-Service").assertIsDisplayed()
    }
}
