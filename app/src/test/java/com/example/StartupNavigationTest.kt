package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.domain.usecase.AuthSecurityPolicy
import com.example.models.AuthMethod
import com.example.models.SupportedLanguage
import com.example.models.UnifiedAuthErrorCode
import com.example.models.UnifiedAuthGateState
import com.example.models.UnifiedAuthSession
import com.example.models.UserRole
import com.example.navigation.StartupSessionCheckingScreen
import com.example.presentation.auth.UnifiedLoginScreen
import com.example.presentation.auth.UnifiedLoginUiState
import com.example.ui.theme.MedStaffTheme
import com.example.utils.LocaleHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StartupNavigationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun checkingScreenDisplaysBrandedVerificationStateWithNoDiagnosticTabs() {
        composeRule.setContent {
            MedStaffTheme(darkTheme = false) {
                StartupSessionCheckingScreen()
            }
        }
        composeRule.onNodeWithTag("auth_gate_checking").assertIsDisplayed()
        composeRule.onNodeWithText("MedStaff HRMS").assertIsDisplayed()
        composeRule.onNodeWithText("Verifying session…").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_overview").assertDoesNotExist()
        composeRule.onNodeWithTag("nav_schema").assertDoesNotExist()
        composeRule.onNodeWithTag("nav_security").assertDoesNotExist()
        composeRule.onNodeWithTag("nav_settings").assertDoesNotExist()
    }

    @Test
    fun freshLaunchLoginScreenDisplaysAllRequiredElementsAndNoDiagnosticTabsOrRoleSelector() {
        var chosenLanguage = SupportedLanguage.ENGLISH
        var signInClicked = 0
        var forgotClicked = 0

        composeRule.setContent {
            MedStaffTheme(darkTheme = false) {
                UnifiedLoginScreen(
                    uiState = UnifiedLoginUiState(
                        backendConfigured = false,
                        googleSignInEnabled = false,
                    ),
                    gateState = UnifiedAuthGateState.Unauthenticated,
                    selectedLanguage = chosenLanguage,
                    onLanguageSelected = { chosenLanguage = it },
                    onUserIdChanged = {},
                    onPasswordChanged = {},
                    onTogglePasswordVisibility = {},
                    onRememberUserIdChanged = {},
                    onLoginClicked = { signInClicked++ },
                    onForgotPasswordClicked = { forgotClicked++ },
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

        // Core branding & Welcome Back heading
        composeRule.onNodeWithTag("unified_login_screen").assertIsDisplayed()
        composeRule.onNodeWithText("MedStaff HRMS").assertIsDisplayed()
        composeRule.onNodeWithTag("login_welcome_back_heading").assertIsDisplayed()
        composeRule.onNodeWithText("Welcome Back").assertIsDisplayed()

        // Language toggle switches EN -> MR
        composeRule.onNodeWithTag("auth_language_toggle").assertIsDisplayed().performClick()
        assertEquals(SupportedLanguage.MARATHI, chosenLanguage)

        // All required credentials inputs & actions
        composeRule.onNodeWithTag("unified_user_id_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("unified_password_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("unified_toggle_password_visibility").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("unified_remember_user_id").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("unified_forgot_password_button").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, forgotClicked)
        composeRule.onNodeWithTag("unified_sign_in_button").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, signInClicked)

        // Unconfigured backend notice appears clearly (no fake login)
        composeRule.onNodeWithTag("auth_backend_pending_notice").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("unified_login_list").performScrollToNode(hasTestTag("auth_no_role_selector_note"))
        composeRule.onNodeWithTag("auth_no_role_selector_note").assertIsDisplayed()

        // Diagnostic Foundation tabs and Google Sign-In must NOT exist
        composeRule.onNodeWithTag("nav_overview").assertDoesNotExist()
        composeRule.onNodeWithTag("nav_schema").assertDoesNotExist()
        composeRule.onNodeWithTag("nav_security").assertDoesNotExist()
        composeRule.onNodeWithTag("nav_settings").assertDoesNotExist()
        composeRule.onNodeWithTag("unified_google_sign_in_button").assertDoesNotExist()
    }

    @Test
    fun unconfiguredBackendErrorAndExpiredSessionBannerDisplayOnLoginScreen() {
        composeRule.setContent {
            MedStaffTheme(darkTheme = false) {
                UnifiedLoginScreen(
                    uiState = UnifiedLoginUiState(
                        backendConfigured = false,
                        errorCode = UnifiedAuthErrorCode.BACKEND_NOT_CONFIGURED,
                        errorMessage = "Authentication backend (AUTH_BACKEND_BASE_URL) is NOT_CONFIGURED.",
                    ),
                    gateState = UnifiedAuthGateState.SessionExpired(
                        previousMaskedId = "HA***01",
                        reason = "Your session expired automatically. Please sign in again.",
                    ),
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
        composeRule.onNodeWithTag("auth_session_expired_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("auth_error_banner").assertIsDisplayed()
    }

    @Test
    fun marathiLoginStringsAndAllRoleRoutesAreVerified() {
        val baseContext = ApplicationProvider.getApplicationContext<android.content.Context>()
        val mrContext = LocaleHelper.createLocalizedContext(baseContext, "mr")
        assertEquals("पुन्हा स्वागत आहे", mrContext.getString(R.string.auth_welcome_back_heading))
        assertEquals("सत्र तपासत आहे…", mrContext.getString(R.string.auth_checking_session))
        assertEquals("मराठी", mrContext.getString(R.string.auth_lang_mr))
        assertEquals("EN", mrContext.getString(R.string.auth_lang_en))

        assertEquals(AuthSecurityPolicy.ROUTE_SUPER_ADMIN_DASHBOARD, AuthSecurityPolicy.resolveDashboardRoute(UserRole.SUPER_ADMIN))
        assertEquals(AuthSecurityPolicy.ROUTE_HOSPITAL_ADMIN_DASHBOARD, AuthSecurityPolicy.resolveDashboardRoute(UserRole.HOSPITAL_ADMIN))
        assertEquals(AuthSecurityPolicy.ROUTE_HR_DASHBOARD, AuthSecurityPolicy.resolveDashboardRoute(UserRole.HR_MANAGER))
        assertEquals(AuthSecurityPolicy.ROUTE_EMPLOYEE_DASHBOARD, AuthSecurityPolicy.resolveDashboardRoute(UserRole.EMPLOYEE))

        // Confirm expired session helper fails closed
        val now = 1_750_000_000_000L
        val expiredSession = UnifiedAuthSession(
            sessionId = "sess_exp",
            uid = "uid_1",
            normalizedUserId = "HADM-1",
            displayLabel = "Admin",
            role = UserRole.HOSPITAL_ADMIN,
            hospitalId = "hosp_1",
            authMethod = AuthMethod.TRUSTED_BACKEND,
            issuedAtEpochMs = now - 3_600_000L,
            expiresAtEpochMs = now - 1_000L,
            lastValidatedAtEpochMs = now - 3_600_000L,
        )
        assertFalse(expiredSession.expiresAtEpochMs > now)
        assert(expiredSession.isExpired(now))
    }
}
