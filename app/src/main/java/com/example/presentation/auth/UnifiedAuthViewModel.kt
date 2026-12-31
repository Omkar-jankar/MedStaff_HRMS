package com.example.presentation.auth

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.AppContainer
import com.example.domain.usecase.AuthSecurityPolicy
import com.example.models.AuthSecurityConfig
import com.example.models.PasswordActionResult
import com.example.models.UnifiedAuthErrorCode
import com.example.models.UnifiedAuthGateState
import com.example.models.UnifiedAuthSession
import com.example.repositories.UnifiedAuthRepository
import com.example.repositories.UnifiedLoginOutcome
import com.example.services.GoogleCredentialSignInHelper
import com.example.services.GoogleSignInOutcome
import com.example.utils.SecuritySanitizer
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UnifiedLoginUiState(
    val userId: String = "",
    val password: String = "",
    val passwordVisible: Boolean = false,
    val rememberUserId: Boolean = false,
    val isSubmitting: Boolean = false,
    val isGoogleSigningIn: Boolean = false,
    val errorCode: UnifiedAuthErrorCode? = null,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val attemptsRemaining: Int? = null,
    val lockedUntilEpochMs: Long = 0L,
    val lockoutRemainingSeconds: Long = 0L,
    val backendConfigured: Boolean = false,
    val googleSignInEnabled: Boolean = false,
    val securityConfig: AuthSecurityConfig = AuthSecurityConfig(),
    // Forgot / Reset Password dialog state (2-step non-enumerating flow)
    val resetDialogOpen: Boolean = false,
    val resetStep: Int = 1, // 1 = request OTP/link, 2 = submit verification code + new password
    val resetUserId: String = "",
    val resetOtpCode: String = "",
    val resetNewPassword: String = "",
    val resetConfirmPassword: String = "",
    val resetSubmitting: Boolean = false,
    val resetMessage: String? = null,
    val resetIsError: Boolean = false,
    // Password change state (first login or user-initiated)
    val changePasswordDialogOpen: Boolean = false,
    val currentPasswordInput: String = "",
    val newPasswordInput: String = "",
    val confirmPasswordInput: String = "",
    val changePasswordBusy: Boolean = false,
    val changePasswordError: String? = null,
    val changePasswordSuccess: String? = null,
    // Super Admin Auth Security Config dialog
    val securityPolicyDialogOpen: Boolean = false,
    val policySaveBusy: Boolean = false,
) {
    val isLocked: Boolean get() = lockoutRemainingSeconds > 0L
}

class UnifiedAuthViewModel(
    private val authRepository: UnifiedAuthRepository,
    private val auth: FirebaseAuth,
) : ViewModel() {

    private val _gateState = MutableStateFlow<UnifiedAuthGateState>(UnifiedAuthGateState.Checking)
    val gateState: StateFlow<UnifiedAuthGateState> = _gateState.asStateFlow()

    private val _uiState = MutableStateFlow(
        UnifiedLoginUiState(backendConfigured = authRepository.isBackendConfigured()),
    )
    val uiState: StateFlow<UnifiedLoginUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val (remember, savedId) = authRepository.rememberedUserId.first()
            val config = authRepository.loadSecurityConfig()
            _uiState.update {
                it.copy(
                    rememberUserId = remember,
                    userId = if (remember) savedId else "",
                    securityConfig = config,
                    googleSignInEnabled = config.googleSignInEnabled,
                )
            }
        }
        observeLockout()
        restoreSession()
        startSessionWatcher()
    }

    private fun observeLockout() {
        viewModelScope.launch {
            authRepository.lockoutState.collect { (attempts, lockedUntil) ->
                val remaining = ((lockedUntil - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
                _uiState.update {
                    val maxAttempts = it.securityConfig.maxFailedLoginAttempts
                    it.copy(
                        lockedUntilEpochMs = lockedUntil,
                        lockoutRemainingSeconds = remaining,
                        attemptsRemaining = if (attempts > 0 && remaining == 0L) {
                            (maxAttempts - attempts).coerceAtLeast(0)
                        } else {
                            it.attemptsRemaining
                        },
                    )
                }
            }
        }
    }

    private fun startSessionWatcher() {
        viewModelScope.launch {
            while (true) {
                delay(1000L)
                val lockedUntil = _uiState.value.lockedUntilEpochMs
                if (lockedUntil > 0L) {
                    val remaining = ((lockedUntil - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
                    if (remaining != _uiState.value.lockoutRemainingSeconds) {
                        _uiState.update {
                            it.copy(
                                lockoutRemainingSeconds = remaining,
                                errorMessage = if (remaining == 0L) null else it.errorMessage,
                                errorCode = if (remaining == 0L) null else it.errorCode,
                            )
                        }
                    }
                }
                val currentGate = _gateState.value
                if (currentGate is UnifiedAuthGateState.Authorized) {
                    val s = currentGate.session
                    if (s.shouldRefreshSoon() && !s.isRefreshExpired()) {
                        revalidateOrRefreshActiveSession()
                    } else if (s.isExpired()) {
                        expireSession(s, "Your session expired automatically. Please sign in again.")
                    }
                }
            }
        }
    }

    private fun restoreSession() {
        viewModelScope.launch {
            _gateState.value = UnifiedAuthGateState.Checking
            val saved = authRepository.activeSession.first()
            if (saved == null) {
                _gateState.value = UnifiedAuthGateState.Unauthenticated
                return@launch
            }
            applyLoginOutcome(authRepository.validateOrRefreshSession(saved), clearErrors = false)
        }
    }

    private suspend fun expireSession(session: UnifiedAuthSession, reason: String) {
        authRepository.logout(session = session, reasonCode = "SESSION_EXPIRED")
        _gateState.value = UnifiedAuthGateState.SessionExpired(
            previousMaskedId = SecuritySanitizer.maskIdentifier(session.normalizedUserId.ifBlank { session.displayLabel }),
            reason = reason,
        )
    }

    fun onUserIdChanged(value: String) {
        _uiState.update { it.copy(userId = value, errorMessage = null, errorCode = null, infoMessage = null) }
    }

    fun onPasswordChanged(value: String) {
        _uiState.update { it.copy(password = value, errorMessage = null, errorCode = null, infoMessage = null) }
    }

    fun togglePasswordVisibility() {
        _uiState.update { it.copy(passwordVisible = !it.passwordVisible) }
    }

    fun onRememberUserIdChanged(checked: Boolean) {
        _uiState.update { it.copy(rememberUserId = checked) }
    }

    fun submitLogin() {
        val current = _uiState.value
        if (current.isSubmitting || current.isLocked) return
        val normalized = AuthSecurityPolicy.normalizeUserId(current.userId)
        if (normalized.isBlank() || current.password.isEmpty()) {
            _uiState.update {
                it.copy(
                    errorCode = UnifiedAuthErrorCode.INVALID_INPUT,
                    errorMessage = "Please enter both your User ID and Password.",
                )
            }
            return
        }
        val enteredPassword = current.password
        viewModelScope.launch {
            // Wipe password from Compose UI state immediately before network transmission
            _uiState.update {
                it.copy(
                    isSubmitting = true,
                    password = "",
                    errorMessage = null,
                    errorCode = null,
                    infoMessage = null,
                )
            }
            val outcome = authRepository.loginWithUserIdAndPassword(
                rawUserId = normalized,
                password = enteredPassword,
                rememberUserId = current.rememberUserId,
            )
            _uiState.update { it.copy(isSubmitting = false) }
            applyLoginOutcome(outcome, clearErrors = true)
        }
    }

    fun signInWithGoogle(context: Context) {
        if (!_uiState.value.googleSignInEnabled || _uiState.value.isGoogleSigningIn || _uiState.value.isSubmitting) return
        viewModelScope.launch {
            _uiState.update { it.copy(isGoogleSigningIn = true, errorMessage = null, errorCode = null) }
            when (val outcome = GoogleCredentialSignInHelper.signInInteractive(context, auth)) {
                is GoogleSignInOutcome.Cancelled -> _uiState.update { it.copy(isGoogleSigningIn = false) }
                is GoogleSignInOutcome.Failure -> _uiState.update {
                    it.copy(isGoogleSigningIn = false, errorMessage = outcome.message, errorCode = UnifiedAuthErrorCode.UNKNOWN)
                }
                is GoogleSignInOutcome.Success -> {
                    val result = authRepository.completeGoogleSignInIfEnabled(
                        uid = outcome.uid,
                        email = outcome.email,
                        displayName = outcome.displayName,
                    )
                    _uiState.update { it.copy(isGoogleSigningIn = false) }
                    applyLoginOutcome(result, clearErrors = true)
                }
            }
        }
    }

    private fun applyLoginOutcome(outcome: UnifiedLoginOutcome, clearErrors: Boolean) {
        when (outcome) {
            is UnifiedLoginOutcome.Authorized -> {
                _uiState.update {
                    it.copy(
                        attemptsRemaining = null,
                        errorMessage = if (clearErrors) null else it.errorMessage,
                        errorCode = if (clearErrors) null else it.errorCode,
                    )
                }
                _gateState.value = UnifiedAuthGateState.Authorized(outcome.session)
            }
            is UnifiedLoginOutcome.PasswordChangeRequired -> {
                _uiState.update {
                    it.copy(
                        currentPasswordInput = "",
                        newPasswordInput = "",
                        confirmPasswordInput = "",
                        changePasswordError = null,
                        changePasswordSuccess = null,
                    )
                }
                _gateState.value = UnifiedAuthGateState.PasswordChangeRequired(
                    session = outcome.session,
                    isFirstLogin = true,
                )
            }
            is UnifiedLoginOutcome.SubscriptionBlocked -> {
                _gateState.value = UnifiedAuthGateState.SubscriptionBlocked(
                    session = outcome.session,
                    blocked = outcome.blocked,
                )
            }
            is UnifiedLoginOutcome.Rejected -> {
                val lockUntil = outcome.lockedUntilEpochMs ?: _uiState.value.lockedUntilEpochMs
                val remaining = if (lockUntil > System.currentTimeMillis()) {
                    ((lockUntil - System.currentTimeMillis()) / 1000L).coerceAtLeast(1L)
                } else 0L
                _uiState.update {
                    it.copy(
                        errorCode = outcome.code,
                        errorMessage = outcome.message,
                        attemptsRemaining = outcome.attemptsRemaining,
                        lockedUntilEpochMs = if (remaining > 0L) lockUntil else 0L,
                        lockoutRemainingSeconds = remaining,
                        backendConfigured = authRepository.isBackendConfigured(),
                    )
                }
                if (outcome.code == UnifiedAuthErrorCode.SESSION_EXPIRED ||
                    outcome.code == UnifiedAuthErrorCode.SESSION_REVOKED
                ) {
                    _gateState.value = UnifiedAuthGateState.SessionExpired(
                        previousMaskedId = "",
                        reason = outcome.message,
                        errorCode = outcome.code,
                    )
                } else if (_gateState.value is UnifiedAuthGateState.Checking) {
                    _gateState.value = UnifiedAuthGateState.Unauthenticated
                }
            }
        }
    }

    fun revalidateOrRefreshActiveSession() {
        val currentSession = when (val g = _gateState.value) {
            is UnifiedAuthGateState.Authorized -> g.session
            is UnifiedAuthGateState.SubscriptionBlocked -> g.session
            is UnifiedAuthGateState.PasswordChangeRequired -> g.session
            else -> return
        }
        viewModelScope.launch {
            val outcome = authRepository.validateOrRefreshSession(currentSession)
            applyLoginOutcome(outcome, clearErrors = true)
        }
    }

    fun logout(context: Context, revokeAllDevices: Boolean = false) {
        val activeSession = when (val g = _gateState.value) {
            is UnifiedAuthGateState.Authorized -> g.session
            is UnifiedAuthGateState.PasswordChangeRequired -> g.session
            is UnifiedAuthGateState.SubscriptionBlocked -> g.session
            else -> null
        }
        viewModelScope.launch {
            authRepository.logout(
                session = activeSession,
                reasonCode = if (revokeAllDevices) "REVOKE_ALL_DEVICES" else "USER_LOGOUT",
                revokeAllDevices = revokeAllDevices,
                clearExternalAuth = { GoogleCredentialSignInHelper.clearCredentialsAndSignOut(context, auth) },
            )
            _uiState.update {
                it.copy(
                    password = "",
                    currentPasswordInput = "",
                    newPasswordInput = "",
                    confirmPasswordInput = "",
                    errorMessage = null,
                    errorCode = null,
                    infoMessage = null,
                    changePasswordDialogOpen = false,
                )
            }
            _gateState.value = UnifiedAuthGateState.Unauthenticated
        }
    }

    // -------------------------------------------------------------------------
    // Forgot / Reset Password (2-Step Non-Enumerating Flow)
    // -------------------------------------------------------------------------
    fun openResetDialog() {
        _uiState.update {
            it.copy(
                resetDialogOpen = true,
                resetStep = 1,
                resetUserId = it.userId,
                resetOtpCode = "",
                resetNewPassword = "",
                resetConfirmPassword = "",
                resetMessage = null,
                resetIsError = false,
            )
        }
    }

    fun dismissResetDialog() {
        _uiState.update {
            it.copy(
                resetDialogOpen = false,
                resetOtpCode = "",
                resetNewPassword = "",
                resetConfirmPassword = "",
                resetMessage = null,
                resetIsError = false,
            )
        }
    }

    fun onResetUserIdChanged(value: String) = _uiState.update { it.copy(resetUserId = value, resetMessage = null) }
    fun onResetOtpChanged(value: String) = _uiState.update { it.copy(resetOtpCode = value, resetMessage = null) }
    fun onResetNewPasswordChanged(value: String) = _uiState.update { it.copy(resetNewPassword = value, resetMessage = null) }
    fun onResetConfirmPasswordChanged(value: String) = _uiState.update { it.copy(resetConfirmPassword = value, resetMessage = null) }
    fun advanceToResetCodeStep() = _uiState.update { it.copy(resetStep = 2, resetMessage = null, resetIsError = false) }

    fun submitForgotPasswordRequest() {
        val id = _uiState.value.resetUserId
        viewModelScope.launch {
            _uiState.update { it.copy(resetSubmitting = true, resetMessage = null, resetIsError = false) }
            when (val res = authRepository.forgotPassword(id)) {
                is PasswordActionResult.Success -> _uiState.update {
                    it.copy(resetSubmitting = false, resetStep = 2, resetMessage = res.message, resetIsError = false)
                }
                is PasswordActionResult.BackendNotConfigured -> _uiState.update {
                    it.copy(resetSubmitting = false, resetMessage = res.message, resetIsError = true)
                }
                is PasswordActionResult.Rejected -> _uiState.update {
                    it.copy(resetSubmitting = false, resetMessage = res.message, resetIsError = true)
                }
                is PasswordActionResult.Unavailable -> _uiState.update {
                    it.copy(resetSubmitting = false, resetMessage = res.message, resetIsError = true)
                }
            }
        }
    }

    fun submitResetPasswordConfirm() {
        val s = _uiState.value
        val otp = s.resetOtpCode
        val newPw = s.resetNewPassword
        val confirmPw = s.resetConfirmPassword
        viewModelScope.launch {
            // Clear sensitive inputs immediately after capture
            _uiState.update {
                it.copy(
                    resetSubmitting = true,
                    resetOtpCode = "",
                    resetNewPassword = "",
                    resetConfirmPassword = "",
                    resetMessage = null,
                    resetIsError = false,
                )
            }
            when (val res = authRepository.resetPassword(s.resetUserId, otp, newPw, confirmPw)) {
                is PasswordActionResult.Success -> _uiState.update {
                    it.copy(
                        resetSubmitting = false,
                        resetDialogOpen = false,
                        infoMessage = res.message,
                        errorMessage = null,
                    )
                }
                is PasswordActionResult.BackendNotConfigured -> _uiState.update {
                    it.copy(resetSubmitting = false, resetMessage = res.message, resetIsError = true)
                }
                is PasswordActionResult.Rejected -> _uiState.update {
                    it.copy(resetSubmitting = false, resetMessage = res.message, resetIsError = true)
                }
                is PasswordActionResult.Unavailable -> _uiState.update {
                    it.copy(resetSubmitting = false, resetMessage = res.message, resetIsError = true)
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Change Password (First Login & Re-Authenticated User Change)
    // -------------------------------------------------------------------------
    fun openChangePasswordDialog() {
        _uiState.update {
            it.copy(
                changePasswordDialogOpen = true,
                currentPasswordInput = "",
                newPasswordInput = "",
                confirmPasswordInput = "",
                changePasswordError = null,
                changePasswordSuccess = null,
            )
        }
    }

    fun dismissChangePasswordDialog() {
        _uiState.update {
            it.copy(
                changePasswordDialogOpen = false,
                currentPasswordInput = "",
                newPasswordInput = "",
                confirmPasswordInput = "",
                changePasswordError = null,
                changePasswordSuccess = null,
            )
        }
    }

    fun onCurrentPasswordInput(value: String) = _uiState.update { it.copy(currentPasswordInput = value, changePasswordError = null) }
    fun onNewPasswordInput(value: String) = _uiState.update { it.copy(newPasswordInput = value, changePasswordError = null) }
    fun onConfirmPasswordInput(value: String) = _uiState.update { it.copy(confirmPasswordInput = value, changePasswordError = null) }

    fun submitChangePassword() {
        val activeSession = when (val g = _gateState.value) {
            is UnifiedAuthGateState.Authorized -> g.session
            is UnifiedAuthGateState.PasswordChangeRequired -> g.session
            else -> return
        }
        val currentPw = _uiState.value.currentPasswordInput
        val newPw = _uiState.value.newPasswordInput
        val confirmPw = _uiState.value.confirmPasswordInput
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    changePasswordBusy = true,
                    changePasswordError = null,
                    changePasswordSuccess = null,
                )
            }
            val result = authRepository.changePassword(activeSession, currentPw, newPw, confirmPw)
            when (result) {
                is PasswordActionResult.Success -> {
                    _uiState.update {
                        it.copy(
                            changePasswordBusy = false,
                            currentPasswordInput = "",
                            newPasswordInput = "",
                            confirmPasswordInput = "",
                            changePasswordDialogOpen = false,
                            changePasswordSuccess = result.message,
                            infoMessage = result.message,
                        )
                    }
                    _gateState.value = UnifiedAuthGateState.Authorized(
                        activeSession.copy(mustChangePassword = false, lastValidatedAtEpochMs = System.currentTimeMillis()),
                    )
                }
                is PasswordActionResult.BackendNotConfigured -> _uiState.update {
                    it.copy(changePasswordBusy = false, changePasswordError = result.message)
                }
                is PasswordActionResult.Rejected -> _uiState.update {
                    it.copy(changePasswordBusy = false, changePasswordError = result.message)
                }
                is PasswordActionResult.Unavailable -> _uiState.update {
                    it.copy(changePasswordBusy = false, changePasswordError = result.message)
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Super Admin Configurable Security Policy
    // -------------------------------------------------------------------------
    fun openSecurityPolicyDialog() {
        viewModelScope.launch {
            val fresh = authRepository.loadSecurityConfig()
            _uiState.update {
                it.copy(
                    securityConfig = fresh,
                    googleSignInEnabled = fresh.googleSignInEnabled,
                    securityPolicyDialogOpen = true,
                )
            }
        }
    }

    fun dismissSecurityPolicyDialog() {
        _uiState.update { it.copy(securityPolicyDialogOpen = false) }
    }

    fun saveSecurityPolicy(config: AuthSecurityConfig) {
        val actor = (_gateState.value as? UnifiedAuthGateState.Authorized)?.session?.displayLabel ?: "Super Admin"
        viewModelScope.launch {
            _uiState.update { it.copy(policySaveBusy = true) }
            val result = authRepository.saveSecurityConfig(config, actor)
            result.onSuccess { saved ->
                _uiState.update {
                    it.copy(
                        policySaveBusy = false,
                        securityPolicyDialogOpen = false,
                        securityConfig = saved,
                        googleSignInEnabled = saved.googleSignInEnabled,
                        infoMessage = "Authentication security policy saved.",
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        policySaveBusy = false,
                        errorMessage = err.localizedMessage ?: "Failed to update security policy.",
                    )
                }
            }
        }
    }

    fun clearInfoMessage() {
        _uiState.update { it.copy(infoMessage = null) }
    }

    companion object {
        fun provideFactory(container: AppContainer): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    UnifiedAuthViewModel(
                        authRepository = container.unifiedAuthRepository,
                        auth = container.firebaseAuth,
                    )
                }
            }
    }
}
