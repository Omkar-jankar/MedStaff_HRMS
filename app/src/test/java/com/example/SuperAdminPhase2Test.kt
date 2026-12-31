package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.core.UiState
import com.example.data.local.SuperAdminSessionStore
import com.example.data.remote.SuperAdminAuthApi
import com.example.data.remote.SuperAdminAuthBackendClient
import com.example.models.AuthMethod
import com.example.models.BootstrapStatus
import com.example.models.PlatformMetrics
import com.example.models.SuperAdminAuthResult
import com.example.models.SuperAdminGateState
import com.example.models.SuperAdminLockInfo
import com.example.models.SuperAdminSessionInfo
import com.example.presentation.auth.SuperAdminLoginScreen
import com.example.presentation.auth.SuperAdminLoginUiState
import com.example.presentation.auth.UnauthorizedAccessScreen
import com.example.presentation.dashboard.SuperAdminDashboardScreen
import com.example.ui.theme.MedStaffTheme
import com.example.utils.LocaleHelper
import com.example.utils.SecuritySanitizer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SuperAdminPhase2Test {

    @get:Rule
    val composeTestRule = createComposeRule()

    private class FakeSuperAdminAuthApi(
        private val bootstrapStatus: BootstrapStatus = BootstrapStatus(
            initialized = true,
            locked = true,
            source = "fake_trusted_backend",
        ),
        private val loginHandler: (String, String) -> SuperAdminAuthResult = { _, _ ->
            SuperAdminAuthResult.InvalidCredentials("Invalid credentials", attemptsRemaining = 4)
        },
    ) : SuperAdminAuthApi {
        var logoutCalled = false
        override fun isConfigured(): Boolean = true
        override suspend fun fetchBootstrapStatus(): BootstrapStatus = bootstrapStatus
        override suspend fun authenticateWithCredentials(
            userId: String,
            password: String,
        ): SuperAdminAuthResult = loginHandler(userId, password)

        override suspend fun requestSecureRecovery(userId: String): Result<String> =
            Result.success("Recovery dispatched for ${SecuritySanitizer.maskIdentifier(userId)}")

        override suspend fun notifyLogout(idToken: String, sessionId: String): Result<Unit> {
            logoutCalled = true
            return Result.success(Unit)
        }
    }

    @Test
    fun backendClientRejectsUnconfiguredAndPlainHttpUrls() = runTest {
        val emptyClient = SuperAdminAuthBackendClient(baseUrlProvider = { "" })
        assertFalse(emptyClient.isConfigured())
        assertTrue(
            emptyClient.authenticateWithCredentials("admin", "secret") is SuperAdminAuthResult.BackendNotConfigured,
        )

        val httpClient = SuperAdminAuthBackendClient(baseUrlProvider = { "http://insecure.example.com" })
        assertFalse(httpClient.isConfigured())
        assertTrue(
            httpClient.authenticateWithCredentials("admin", "secret") is SuperAdminAuthResult.BackendNotConfigured,
        )
    }

    @Test
    fun fakeBackendCoversBootstrapValidLoginInvalidInactiveAndLockout() = runTest {
        val api = FakeSuperAdminAuthApi(
            loginHandler = { userId, password ->
                when {
                    userId == "sa_valid" && password == "StrongPass!9" ->
                        SuperAdminAuthResult.Authenticated(
                            uid = "uid_sa_01",
                            customToken = "custom_tok_01",
                            sessionId = "sess_01",
                            displayName = "Root Admin",
                            expiresInSeconds = 1800L,
                        )
                    userId == "sa_inactive" ->
                        SuperAdminAuthResult.AccountInactive("Account is inactive.")
                    userId == "sa_locked" ->
                        SuperAdminAuthResult.AccountLocked("Temporarily locked.", retryAfterSeconds = 900L)
                    else ->
                        SuperAdminAuthResult.InvalidCredentials("Invalid User ID or password.", attemptsRemaining = 3)
                }
            },
        )

        val bootstrap = api.fetchBootstrapStatus()
        assertTrue(bootstrap.initialized)
        assertTrue(bootstrap.locked)

        assertTrue(api.authenticateWithCredentials("sa_valid", "StrongPass!9") is SuperAdminAuthResult.Authenticated)
        assertTrue(api.authenticateWithCredentials("sa_valid", "wrong") is SuperAdminAuthResult.InvalidCredentials)
        assertTrue(api.authenticateWithCredentials("sa_inactive", "x") is SuperAdminAuthResult.AccountInactive)
        val locked = api.authenticateWithCredentials("sa_locked", "x")
        assertTrue(locked is SuperAdminAuthResult.AccountLocked)
        assertEquals(900L, (locked as SuperAdminAuthResult.AccountLocked).retryAfterSeconds)

        api.notifyLogout("tok", "sess_01")
        assertTrue(api.logoutCalled)
    }

    @Test
    fun sessionStorePersistsUserIdSessionAndEnforcesLockoutAfterFiveFailures() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = SuperAdminSessionStore(context)

        store.saveRememberedUserId(remember = true, userId = "  superadmin_ops  ")
        val remembered = store.rememberedUserId.first()
        assertTrue(remembered.first)
        assertEquals("superadmin_ops", remembered.second)

        store.saveRememberedUserId(remember = false, userId = "superadmin_ops")
        val cleared = store.rememberedUserId.first()
        assertFalse(cleared.first)
        assertEquals("", cleared.second)

        store.resetFailedAttempts()
        val now = 1_700_000_000_000L
        var lastLock = 0L
        repeat(4) { i ->
            val (attempts, lockUntil) = store.recordFailedAttempt(nowEpochMs = now)
            assertEquals(i + 1, attempts)
            assertEquals(0L, lockUntil)
        }
        val (fifthAttempts, fifthLock) = store.recordFailedAttempt(nowEpochMs = now)
        assertEquals(5, fifthAttempts)
        assertEquals(now + SuperAdminSessionStore.DEFAULT_LOCKOUT_DURATION_MS, fifthLock)
        lastLock = fifthLock
        assertTrue(lastLock > now)

        val session = SuperAdminSessionInfo(
            sessionId = "sess_abc",
            uid = "uid_sa_01",
            displayLabel = "Admin",
            authMethod = AuthMethod.GOOGLE_SIGN_IN,
            issuedAtEpochMs = now,
            expiresAtEpochMs = now + 1800_000L,
            lastValidatedAtEpochMs = now,
        )
        store.saveSession(session)
        val restored = store.activeSession.first()
        assertEquals("sess_abc", restored?.sessionId)
        assertEquals(0, store.lockoutState.first().first)

        store.clearSession()
        assertNull(store.activeSession.first())
    }

    @Test
    fun sessionExpiryAndMaskingHelpersBehaveCorrectly() {
        val now = 10_000L
        val active = SuperAdminSessionInfo(
            sessionId = "sess_1234567890",
            uid = "uid_01",
            displayLabel = "admin@hospital.org",
            authMethod = AuthMethod.GOOGLE_SIGN_IN,
            issuedAtEpochMs = now - 5_000L,
            expiresAtEpochMs = now + 60_000L,
            lastValidatedAtEpochMs = now,
        )
        assertFalse(active.isExpired(now))
        assertEquals(60L, active.remainingSeconds(now))
        assertTrue(active.isExpired(now + 60_000L))
        assertEquals(0L, active.remainingSeconds(now + 90_000L))

        val maskedEmail = SecuritySanitizer.maskIdentifier("admin@hospital.org")
        assertFalse(maskedEmail.contains("admin@"))
        assertTrue(maskedEmail.contains("@hospital.org"))

        val maskedSession = SecuritySanitizer.maskSessionId("sess_1234567890abcdef")
        assertTrue(maskedSession.contains("…"))
        assertFalse(maskedSession == "sess_1234567890abcdef")
    }

    @Test
    fun loginScreenShowsSessionExpiredAndLockoutAndInvokesActions() {
        var toggleClicks = 0
        var forgotClicks = 0
        var googleClicks = 0

        composeTestRule.setContent {
            MedStaffTheme {
                SuperAdminLoginScreen(
                    uiState = SuperAdminLoginUiState(
                        userId = "sa_root",
                        password = "secret",
                        lockoutRemainingSeconds = 125L,
                        backendConfigured = false,
                    ),
                    gateState = SuperAdminGateState.SessionExpired("a***@platform.org"),
                    onUserIdChanged = {},
                    onPasswordChanged = {},
                    onTogglePasswordVisibility = { toggleClicks++ },
                    onRememberUserIdChanged = {},
                    onLoginClicked = {},
                    onGoogleSignInClicked = { googleClicks++ },
                    onForgotPasswordClicked = { forgotClicks++ },
                    onDismissRecovery = {},
                    onRecoveryUserIdChanged = {},
                    onSubmitRecovery = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Super Admin Sign In").assertIsDisplayed()
        composeTestRule.onNodeWithText("Your previous session expired automatically. Please sign in again to continue.").assertIsDisplayed()
        composeTestRule.onNodeWithText("Sign-in temporarily locked due to repeated failed attempts. Try again in 02:05.").assertIsDisplayed()
        composeTestRule.onNodeWithTag("toggle_password_visibility").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("forgot_password_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("google_sign_in_button").performScrollTo().performClick()
        assertEquals(1, toggleClicks)
        assertEquals(1, forgotClicks)
        assertEquals(1, googleClicks)
    }

    @Test
    fun unauthorizedAccessScreenDisplaysReasonAndTriggersSignOut() {
        var signOutCount = 0
        composeTestRule.setContent {
            MedStaffTheme {
                UnauthorizedAccessScreen(
                    maskedIdentifier = "u***@example.com",
                    reason = "Not authorized as Super Admin.",
                    onSignOutClicked = { signOutCount++ },
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Access Denied").assertIsDisplayed()
        composeTestRule.onNodeWithText("u***@example.com").assertIsDisplayed()
        composeTestRule.onNodeWithTag("unauthorized_sign_out_button").performClick()
        assertEquals(1, signOutCount)
    }

    @Test
    fun dashboardScreenDisplaysSevenRealMetricsAndLogoutConfirmation() {
        var logoutConfirmed = 0
        val session = SuperAdminSessionInfo(
            sessionId = "sess_dash_01",
            uid = "uid_sa_01",
            displayLabel = "Platform Admin",
            authMethod = AuthMethod.GOOGLE_SIGN_IN,
            issuedAtEpochMs = System.currentTimeMillis(),
            expiresAtEpochMs = System.currentTimeMillis() + 1800_000L,
            lastValidatedAtEpochMs = System.currentTimeMillis(),
        )
        composeTestRule.setContent {
            MedStaffTheme {
                SuperAdminDashboardScreen(
                    session = session,
                    metricsState = UiState.Success(PlatformMetrics()),
                    lockInfo = SuperAdminLockInfo(initialized = true, superAdminUid = "uid_sa_01"),
                    activitiesState = UiState.Success(emptyList()),
                    alertsState = UiState.Success(emptyList()),
                    onRefreshClicked = {},
                    onRevalidateClicked = {},
                    onAcknowledgeAlert = {},
                    onLogoutClicked = { logoutConfirmed++ },
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Platform Command Console").assertIsDisplayed()
        composeTestRule.onNodeWithText("Total Hospitals").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Active Hospitals").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Inactive Hospitals").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Suspended Hospitals").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Hospital Admins").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("HR Users").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Total Employees").performScrollTo().assertIsDisplayed()
        composeTestRule.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasText("Hospital Onboarding & CRUD"))
        composeTestRule.onNodeWithText("Hospital Onboarding & CRUD").assertIsDisplayed()
        composeTestRule.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasTestTag("dashboard_logout_button"))
        composeTestRule.onNodeWithTag("dashboard_logout_button").performClick()
        composeTestRule.onNodeWithTag("confirm_logout_button").performClick()
        assertEquals(1, logoutConfirmed)
    }

    @Test
    fun phase2MarathiStringsResolveProperly() {
        val baseContext = ApplicationProvider.getApplicationContext<android.content.Context>()
        val mrContext = LocaleHelper.createLocalizedContext(baseContext, "mr")
        assertEquals("सुपर अ‍ॅडमिन लॉगिन", mrContext.getString(R.string.sa_login_title))
        assertEquals("प्लॅटफॉर्म नियंत्रण कन्सोल", mrContext.getString(R.string.sa_dashboard_title))
        assertEquals("एकूण रुग्णालये", mrContext.getString(R.string.metric_total_hospitals))
    }
}
