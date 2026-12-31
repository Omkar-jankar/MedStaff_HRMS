package com.example.models

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
enum class AuthAccountStatus {
    ACTIVE,
    INACTIVE,
    SUSPENDED,
    LOCKED,
    PENDING_BACKEND;

    companion object {
        fun fromRaw(raw: String?): AuthAccountStatus =
            entries.firstOrNull { it.name == raw?.uppercase() } ?: INACTIVE
    }
}

@Keep
enum class UnifiedAuthErrorCode {
    INVALID_CREDENTIALS,
    ACCOUNT_INACTIVE,
    ACCOUNT_SUSPENDED,
    HOSPITAL_INACTIVE,
    HOSPITAL_SUSPENDED,
    SUBSCRIPTION_EXPIRED,
    SUBSCRIPTION_SUSPENDED,
    SUBSCRIPTION_PENDING,
    SUBSCRIPTION_CANCELLED,
    EMPLOYEE_INACTIVE,
    ACCOUNT_LOCKED,
    RATE_LIMITED,
    SESSION_EXPIRED,
    SESSION_REVOKED,
    PASSWORD_CHANGE_REQUIRED,
    BACKEND_NOT_CONFIGURED,
    BACKEND_UNAVAILABLE,
    NETWORK_UNAVAILABLE,
    UNAUTHORIZED_ROLE,
    INVALID_INPUT,
    OTP_INVALID_OR_EXPIRED,
    OTP_ATTEMPTS_EXCEEDED,
    REAUTH_REQUIRED,
    UNKNOWN;

    companion object {
        fun fromRaw(raw: String?): UnifiedAuthErrorCode =
            entries.firstOrNull { it.name == raw?.uppercase() } ?: UNKNOWN
    }
}

/**
 * Super Admin configurable authentication & lockout policy stored at
 * `/platformSettings/authSecurityConfig`. Zero secrets are kept here.
 * Google Sign-In defaults to false so User ID + Password is the sole login method
 * unless Super Admin explicitly enables it.
 */
@Keep
@IgnoreExtraProperties
data class AuthSecurityConfig(
    val maxFailedLoginAttempts: Int = 5,
    val lockoutDurationMinutes: Int = 15,
    val sessionTimeoutMinutes: Int = 30,
    val refreshTokenTtlDays: Int = 7,
    val rateLimitWindowSeconds: Int = 60,
    val rateLimitMaxRequests: Int = 10,
    val otpExpiryMinutes: Int = 10,
    val otpMaxAttempts: Int = 5,
    val passwordMinLength: Int = 8,
    val googleSignInEnabled: Boolean = false,
    val updatedByUid: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val lockoutDurationMs: Long
        get() = lockoutDurationMinutes.coerceIn(1, 1440) * 60L * 1000L

    val sessionTimeoutMs: Long
        get() = sessionTimeoutMinutes.coerceIn(5, 720) * 60L * 1000L

    fun sanitized(): AuthSecurityConfig = copy(
        maxFailedLoginAttempts = maxFailedLoginAttempts.coerceIn(3, 20),
        lockoutDurationMinutes = lockoutDurationMinutes.coerceIn(1, 1440),
        sessionTimeoutMinutes = sessionTimeoutMinutes.coerceIn(5, 720),
        refreshTokenTtlDays = refreshTokenTtlDays.coerceIn(1, 30),
        rateLimitWindowSeconds = rateLimitWindowSeconds.coerceIn(10, 600),
        rateLimitMaxRequests = rateLimitMaxRequests.coerceIn(3, 60),
        otpExpiryMinutes = otpExpiryMinutes.coerceIn(2, 60),
        otpMaxAttempts = otpMaxAttempts.coerceIn(3, 10),
        passwordMinLength = passwordMinLength.coerceIn(8, 32),
    )
}

/**
 * Non-secret authenticated session metadata persisted locally.
 * NEVER stores passwords, OTPs, reset tokens, or raw secrets.
 */
data class UnifiedAuthSession(
    val sessionId: String,
    val uid: String,
    val normalizedUserId: String,
    val displayLabel: String,
    val role: UserRole,
    val hospitalId: String? = null,
    val hospitalName: String? = null,
    val employeeId: String? = null,
    val authMethod: AuthMethod,
    val mustChangePassword: Boolean = false,
    val accountStatus: AuthAccountStatus = AuthAccountStatus.ACTIVE,
    val issuedAtEpochMs: Long,
    val expiresAtEpochMs: Long,
    val refreshExpiresAtEpochMs: Long = 0L,
    val lastValidatedAtEpochMs: Long,
    val deviceReference: String = "",
    val revoked: Boolean = false,
) {
    fun isExpired(nowEpochMs: Long = System.currentTimeMillis()): Boolean =
        revoked || nowEpochMs >= expiresAtEpochMs

    fun isRefreshExpired(nowEpochMs: Long = System.currentTimeMillis()): Boolean =
        revoked || refreshExpiresAtEpochMs <= 0L || nowEpochMs >= refreshExpiresAtEpochMs

    fun shouldRefreshSoon(
        nowEpochMs: Long = System.currentTimeMillis(),
        thresholdMs: Long = 120_000L,
    ): Boolean = !isExpired(nowEpochMs) && (expiresAtEpochMs - nowEpochMs) <= thresholdMs

    fun remainingSeconds(nowEpochMs: Long = System.currentTimeMillis()): Long =
        ((expiresAtEpochMs - nowEpochMs) / 1000L).coerceAtLeast(0L)

    fun toSuperAdminSessionInfo(): SuperAdminSessionInfo = SuperAdminSessionInfo(
        sessionId = sessionId,
        uid = uid,
        displayLabel = displayLabel,
        authMethod = authMethod,
        issuedAtEpochMs = issuedAtEpochMs,
        expiresAtEpochMs = expiresAtEpochMs,
        lastValidatedAtEpochMs = lastValidatedAtEpochMs,
    )
}

/**
 * Trusted account snapshot returned by GET /v1/auth/me or post-login verification.
 */
data class AuthMeSnapshot(
    val uid: String,
    val normalizedUserId: String,
    val displayName: String,
    val role: UserRole,
    val accountStatus: AuthAccountStatus,
    val hospitalId: String? = null,
    val hospitalName: String? = null,
    val hospitalStatus: HospitalStatus? = null,
    val subscriptionStatus: SubscriptionStatus? = null,
    val subscriptionExpiryAtEpochMs: Long? = null,
    val subscriptionCancelEffectiveAtEpochMs: Long? = null,
    val employeeId: String? = null,
    val employmentStatus: EmploymentStatus? = null,
    val mustChangePassword: Boolean = false,
    val sessionRevoked: Boolean = false,
    val expiresInSeconds: Long = 1800L,
)

data class PasswordStrengthResult(
    val isValid: Boolean,
    val hasMinLength: Boolean,
    val hasUppercase: Boolean,
    val hasLowercase: Boolean,
    val hasDigit: Boolean,
    val hasSpecialChar: Boolean,
    val matchesConfirmation: Boolean,
    val differsFromPrevious: Boolean,
    val errorMessage: String? = null,
)

sealed interface UnifiedLoginBackendResult {
    data class Authenticated(
        val uid: String,
        val customToken: String,
        val sessionId: String,
        val refreshToken: String,
        val normalizedUserId: String,
        val displayName: String,
        val role: UserRole,
        val hospitalId: String? = null,
        val hospitalName: String? = null,
        val employeeId: String? = null,
        val accountStatus: AuthAccountStatus = AuthAccountStatus.ACTIVE,
        val mustChangePassword: Boolean = false,
        val expiresInSeconds: Long = 1800L,
        val refreshExpiresInSeconds: Long = 604800L,
    ) : UnifiedLoginBackendResult

    data class Denied(
        val code: UnifiedAuthErrorCode,
        val message: String,
        val attemptsRemaining: Int? = null,
        val retryAfterSeconds: Long? = null,
    ) : UnifiedLoginBackendResult

    data class BackendNotConfigured(val message: String) : UnifiedLoginBackendResult
    data class NetworkUnavailable(val message: String) : UnifiedLoginBackendResult
    data class BackendUnavailable(val message: String) : UnifiedLoginBackendResult
}

sealed interface UnifiedRefreshResult {
    data class Refreshed(
        val customToken: String,
        val sessionId: String,
        val refreshToken: String,
        val expiresInSeconds: Long,
        val refreshExpiresInSeconds: Long,
        val mustChangePassword: Boolean = false,
    ) : UnifiedRefreshResult

    data class RevokedOrExpired(val code: UnifiedAuthErrorCode, val message: String) : UnifiedRefreshResult
    data class BackendNotConfigured(val message: String) : UnifiedRefreshResult
    data class Error(val code: UnifiedAuthErrorCode, val message: String) : UnifiedRefreshResult
}

sealed interface PasswordActionResult {
    data class Success(val message: String, val sessionRevoked: Boolean = false) : PasswordActionResult
    data class Rejected(
        val code: UnifiedAuthErrorCode,
        val message: String,
        val attemptsRemaining: Int? = null,
    ) : PasswordActionResult
    data class BackendNotConfigured(val message: String) : PasswordActionResult
    data class Unavailable(val code: UnifiedAuthErrorCode, val message: String) : PasswordActionResult
}

sealed interface UnifiedAuthGateState {
    data object Checking : UnifiedAuthGateState
    data object Unauthenticated : UnifiedAuthGateState
    data class SessionExpired(
        val previousMaskedId: String,
        val reason: String,
        val errorCode: UnifiedAuthErrorCode = UnifiedAuthErrorCode.SESSION_EXPIRED,
    ) : UnifiedAuthGateState
    data class PasswordChangeRequired(
        val session: UnifiedAuthSession,
        val isFirstLogin: Boolean,
    ) : UnifiedAuthGateState
    data class SubscriptionBlocked(
        val session: UnifiedAuthSession,
        val blocked: SubscriptionAccessDecision.Blocked,
    ) : UnifiedAuthGateState
    data class Unauthorized(
        val maskedIdentifier: String,
        val reason: String,
        val errorCode: UnifiedAuthErrorCode = UnifiedAuthErrorCode.UNAUTHORIZED_ROLE,
    ) : UnifiedAuthGateState
    data class Authorized(val session: UnifiedAuthSession) : UnifiedAuthGateState
}
