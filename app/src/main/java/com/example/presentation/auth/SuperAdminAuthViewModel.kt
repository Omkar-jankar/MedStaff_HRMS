package com.example.presentation.auth

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.AppContainer
import com.example.models.BootstrapStatus
import com.example.models.SuperAdminGateState
import com.example.models.SuperAdminSessionInfo
import com.example.repositories.SuperAdminAuthRepository
import com.example.repositories.SuperAdminLoginResult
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

data class SuperAdminLoginUiState(
    val userId: String = "",
    val password: String = "",
    val passwordVisible: Boolean = false,
    val rememberUserId: Boolean = false,
    val isSubmitting: Boolean = false,
    val isGoogleSigningIn: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val attemptsRemaining: Int? = null,
    val lockedUntilEpochMs: Long = 0L,
    val lockoutRemainingSeconds: Long = 0L,
    val recoveryDialogOpen: Boolean = false,
    val recoveryUserId: String = "",
    val recoverySubmitting: Boolean = false,
    val recoveryResultMessage: String? = null,
    val backendConfigured: Boolean = false,
    val bootstrapStatus: BootstrapStatus? = null,
) {
    val isLocked: Boolean get() = lockoutRemainingSeconds > 0L
}

class SuperAdminAuthViewModel(
    private val authRepository: SuperAdminAuthRepository,
    private val auth: FirebaseAuth,
) : ViewModel() {

    private val _gateState = MutableStateFlow<SuperAdminGateState>(SuperAdminGateState.Checking)
    val gateState: StateFlow<SuperAdminGateState> = _gateState.asStateFlow()

    private val _loginUiState = MutableStateFlow(
        SuperAdminLoginUiState(backendConfigured = authRepository.isCredentialBackendConfigured()),
    )
    val loginUiState: StateFlow<SuperAdminLoginUiState> = _loginUiState.asStateFlow()

    init {
        viewModelScope.launch {
            val (remember, savedId) = authRepository.rememberedUserId.first()
            _loginUiState.update {
                it.copy(
                    rememberUserId = remember,
                    userId = if (remember) savedId else "",
                )
            }
        }
        viewModelScope.launch {
            val status = authRepository.fetchBootstrapStatus()
            _loginUiState.update { it.copy(bootstrapStatus = status) }
        }
        observeLockout()
        restoreAndValidateSession()
        startSessionExpiryWatcher()
    }

    private fun observeLockout() {
        viewModelScope.launch {
            authRepository.lockoutState.collect { (attempts, lockedUntil) ->
                val remaining = ((lockedUntil - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
                _loginUiState.update {
                    it.copy(
                        lockedUntilEpochMs = lockedUntil,
                        lockoutRemainingSeconds = remaining,
                        attemptsRemaining = if (attempts > 0 && remaining == 0L) {
                            (5 - attempts).coerceAtLeast(0)
                        } else {
                            it.attemptsRemaining
                        },
                    )
                }
            }
        }
    }

    private fun startSessionExpiryWatcher() {
        viewModelScope.launch {
            while (true) {
                delay(1000L)
                // Update lockout countdown if active
                val lockedUntil = _loginUiState.value.lockedUntilEpochMs
                if (lockedUntil > 0L) {
                    val remaining = ((lockedUntil - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
                    if (remaining != _loginUiState.value.lockoutRemainingSeconds) {
                        _loginUiState.update {
                            it.copy(
                                lockoutRemainingSeconds = remaining,
                                errorMessage = if (remaining == 0L) null else it.errorMessage,
                            )
                        }
                    }
                }
                // Auto-expire dashboard session when TTL elapses
                val currentGate = _gateState.value
                if (currentGate is SuperAdminGateState.Authorized && currentGate.session.isExpired()) {
                    expireActiveSession(currentGate.session)
                }
            }
        }
    }

    private fun restoreAndValidateSession() {
        viewModelScope.launch {
            _gateState.value = SuperAdminGateState.Checking
            val saved = authRepository.activeSession.first()
            if (saved == null) {
                _gateState.value = SuperAdminGateState.Unauthenticated
                return@launch
            }
            if (saved.isExpired()) {
                expireActiveSession(saved)
                return@launch
            }
            val valid = authRepository.revalidateSession(saved)
            _gateState.value = if (valid) {
                SuperAdminGateState.Authorized(saved)
            } else {
                SuperAdminGateState.Unauthenticated
            }
        }
    }

    private suspend fun expireActiveSession(session: SuperAdminSessionInfo) {
        authRepository.logout(
            session = session,
            reasonCode = "SESSION_EXPIRED",
            clearAuthCallback = { auth.signOut() },
        )
        _gateState.value = SuperAdminGateState.SessionExpired(
            previousMaskedId = SecuritySanitizer.maskIdentifier(session.displayLabel),
        )
    }

    fun onUserIdChanged(value: String) {
        _loginUiState.update { it.copy(userId = value, errorMessage = null, infoMessage = null) }
    }

    fun onPasswordChanged(value: String) {
        _loginUiState.update { it.copy(password = value, errorMessage = null, infoMessage = null) }
    }

    fun togglePasswordVisibility() {
        _loginUiState.update { it.copy(passwordVisible = !it.passwordVisible) }
    }

    fun onRememberUserIdChanged(checked: Boolean) {
        _loginUiState.update { it.copy(rememberUserId = checked) }
    }

    fun submitCredentialLogin() {
        val current = _loginUiState.value
        if (current.isSubmitting || current.isLocked) return
        if (current.userId.isBlank() || current.password.isBlank()) {
            _loginUiState.update { it.copy(errorMessage = "Please enter both User ID and password.") }
            return
        }

        val enteredPassword = current.password
        viewModelScope.launch {
            // Clear password from UI state promptly after capturing for TLS transmission
            _loginUiState.update { it.copy(isSubmitting = true, errorMessage = null, infoMessage = null, password = "") }
            when (val result = authRepository.loginWithBackendCredentials(current.userId, enteredPassword, current.rememberUserId)) {
                is SuperAdminLoginResult.Success -> {
                    _loginUiState.update { it.copy(isSubmitting = false, attemptsRemaining = null, errorMessage = null) }
                    _gateState.value = SuperAdminGateState.Authorized(result.session)
                }
                is SuperAdminLoginResult.Unauthorized -> {
                    _loginUiState.update { it.copy(isSubmitting = false) }
                    _gateState.value = SuperAdminGateState.Unauthorized(result.maskedIdentifier, result.reason)
                }
                is SuperAdminLoginResult.Locked -> {
                    val remaining = ((result.lockedUntilEpochMs - System.currentTimeMillis()) / 1000L).coerceAtLeast(1L)
                    _loginUiState.update {
                        it.copy(
                            isSubmitting = false,
                            lockedUntilEpochMs = result.lockedUntilEpochMs,
                            lockoutRemainingSeconds = remaining,
                            errorMessage = result.message,
                        )
                    }
                }
                is SuperAdminLoginResult.Inactive -> {
                    _loginUiState.update { it.copy(isSubmitting = false, errorMessage = result.message) }
                }
                is SuperAdminLoginResult.BackendNotConfigured -> {
                    _loginUiState.update {
                        it.copy(
                            isSubmitting = false,
                            errorMessage = result.message,
                            backendConfigured = false,
                        )
                    }
                }
                is SuperAdminLoginResult.Failed -> {
                    _loginUiState.update {
                        it.copy(
                            isSubmitting = false,
                            errorMessage = result.message,
                            attemptsRemaining = result.attemptsRemaining,
                        )
                    }
                }
            }
        }
    }

    fun signInWithGoogle(context: Context) {
        if (_loginUiState.value.isGoogleSigningIn || _loginUiState.value.isSubmitting) return
        viewModelScope.launch {
            _loginUiState.update { it.copy(isGoogleSigningIn = true, errorMessage = null, infoMessage = null) }
            when (val outcome = GoogleCredentialSignInHelper.signInInteractive(context, auth)) {
                is GoogleSignInOutcome.Cancelled -> {
                    _loginUiState.update { it.copy(isGoogleSigningIn = false) }
                }
                is GoogleSignInOutcome.Failure -> {
                    _loginUiState.update { it.copy(isGoogleSigningIn = false, errorMessage = outcome.message) }
                }
                is GoogleSignInOutcome.Success -> {
                    when (val verifyResult = authRepository.completeGoogleSignInSession(outcome.uid, outcome.email, outcome.displayName)) {
                        is SuperAdminLoginResult.Success -> {
                            _loginUiState.update { it.copy(isGoogleSigningIn = false, errorMessage = null) }
                            _gateState.value = SuperAdminGateState.Authorized(verifyResult.session)
                        }
                        is SuperAdminLoginResult.Unauthorized -> {
                            _loginUiState.update { it.copy(isGoogleSigningIn = false) }
                            _gateState.value = SuperAdminGateState.Unauthorized(
                                maskedIdentifier = verifyResult.maskedIdentifier,
                                reason = verifyResult.reason,
                            )
                        }
                        is SuperAdminLoginResult.Failed -> {
                            _loginUiState.update { it.copy(isGoogleSigningIn = false, errorMessage = verifyResult.message) }
                        }
                        else -> {
                            _loginUiState.update { it.copy(isGoogleSigningIn = false) }
                        }
                    }
                }
            }
        }
    }

    fun revalidateActiveSession() {
        val current = _gateState.value as? SuperAdminGateState.Authorized ?: return
        viewModelScope.launch {
            val ok = authRepository.revalidateSession(current.session)
            if (!ok) {
                _gateState.value = if (current.session.isExpired()) {
                    SuperAdminGateState.SessionExpired(SecuritySanitizer.maskIdentifier(current.session.displayLabel))
                } else {
                    SuperAdminGateState.Unauthenticated
                }
            }
        }
    }

    fun logout(context: Context) {
        val activeSession = (_gateState.value as? SuperAdminGateState.Authorized)?.session
        viewModelScope.launch {
            authRepository.logout(
                session = activeSession,
                reasonCode = "USER_LOGOUT",
                clearAuthCallback = {
                    GoogleCredentialSignInHelper.clearCredentialsAndSignOut(context, auth)
                },
            )
            _loginUiState.update {
                it.copy(password = "", errorMessage = null, infoMessage = null)
            }
            _gateState.value = SuperAdminGateState.Unauthenticated
        }
    }

    fun openRecoveryDialog() {
        _loginUiState.update {
            it.copy(
                recoveryDialogOpen = true,
                recoveryUserId = it.userId,
                recoveryResultMessage = null,
            )
        }
    }

    fun dismissRecoveryDialog() {
        _loginUiState.update { it.copy(recoveryDialogOpen = false, recoveryResultMessage = null) }
    }

    fun onRecoveryUserIdChanged(value: String) {
        _loginUiState.update { it.copy(recoveryUserId = value) }
    }

    fun submitRecoveryRequest() {
        val targetId = _loginUiState.value.recoveryUserId.trim()
        if (targetId.isEmpty()) {
            _loginUiState.update { it.copy(recoveryResultMessage = "Please enter your User ID.") }
            return
        }
        viewModelScope.launch {
            _loginUiState.update { it.copy(recoverySubmitting = true, recoveryResultMessage = null) }
            val result = authRepository.requestSecureRecovery(targetId)
            _loginUiState.update {
                it.copy(
                    recoverySubmitting = false,
                    recoveryResultMessage = result.getOrElse { err ->
                        err.localizedMessage ?: "Recovery service unavailable."
                    },
                )
            }
        }
    }

    fun returnToLogin() {
        _gateState.value = SuperAdminGateState.Unauthenticated
    }

    companion object {
        fun provideFactory(container: AppContainer): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    SuperAdminAuthViewModel(
                        authRepository = container.superAdminAuthRepository,
                        auth = container.firebaseAuth,
                    )
                }
            }
    }
}
