package com.example.domain.usecase

import com.example.models.AuthAccountStatus
import com.example.models.AuthMeSnapshot
import com.example.models.AuthSecurityConfig
import com.example.models.EmploymentStatus
import com.example.models.HospitalStatus
import com.example.models.PasswordStrengthResult
import com.example.models.SubscriptionAccessDecision
import com.example.models.SubscriptionStatus
import com.example.models.UnifiedAuthErrorCode
import com.example.models.UserRole
import com.google.firebase.Timestamp
import java.util.Date
import java.util.Locale

sealed interface LoginEligibilityDecision {
    data object Allowed : LoginEligibilityDecision
    data object PasswordChangeRequired : LoginEligibilityDecision
    data class SubscriptionBlocked(
        val code: UnifiedAuthErrorCode,
        val decision: SubscriptionAccessDecision.Blocked,
    ) : LoginEligibilityDecision
    data class Denied(
        val code: UnifiedAuthErrorCode,
        val reason: String,
    ) : LoginEligibilityDecision
}

object AuthSecurityPolicy {

    const val ROUTE_SUPER_ADMIN_DASHBOARD = "role_super_admin_dashboard"
    const val ROUTE_HOSPITAL_ADMIN_DASHBOARD = "role_hospital_admin_dashboard"
    const val ROUTE_HR_DASHBOARD = "role_hr_dashboard"
    const val ROUTE_EMPLOYEE_DASHBOARD = "role_employee_dashboard"

    private val USER_ID_REGEX = Regex("^[A-Za-z0-9._@\\-]{3,64}$")
    private val UPPERCASE_REGEX = Regex("[A-Z]")
    private val LOWERCASE_REGEX = Regex("[a-z]")
    private val DIGIT_REGEX = Regex("[0-9]")
    private val SPECIAL_CHAR_REGEX = Regex("[^A-Za-z0-9\\s]")

    /**
     * Canonical case-insensitive normalization for User ID lookup & uniqueness.
     * Supports Super Admin User IDs, HADM-xxx, HR-xxx, EMP-xxx, and email-like IDs.
     */
    fun normalizeUserId(raw: String): String =
        raw.trim().replace(Regex("\\s+"), "").uppercase(Locale.ROOT)

    fun isValidUserIdFormat(raw: String): Boolean {
        val compact = raw.trim()
        return USER_ID_REGEX.matches(compact)
    }

    /**
     * Resolves the authoritative dashboard destination strictly from the verified server role.
     * Never accepts client-selected role parameters.
     */
    fun resolveDashboardRoute(role: UserRole): String = when (role) {
        UserRole.SUPER_ADMIN -> ROUTE_SUPER_ADMIN_DASHBOARD
        UserRole.HOSPITAL_ADMIN -> ROUTE_HOSPITAL_ADMIN_DASHBOARD
        UserRole.HR_MANAGER -> ROUTE_HR_DASHBOARD
        UserRole.EMPLOYEE -> ROUTE_EMPLOYEE_DASHBOARD
    }

    fun validatePasswordStrength(
        newPassword: String,
        confirmPassword: String,
        previousOrTempPassword: String? = null,
        minLength: Int = 8,
    ): PasswordStrengthResult {
        val effectiveMin = minLength.coerceIn(8, 32)
        val hasMin = newPassword.length >= effectiveMin
        val hasUpper = UPPERCASE_REGEX.containsMatchIn(newPassword)
        val hasLower = LOWERCASE_REGEX.containsMatchIn(newPassword)
        val hasDigit = DIGIT_REGEX.containsMatchIn(newPassword)
        val hasSpecial = SPECIAL_CHAR_REGEX.containsMatchIn(newPassword)
        val matches = newPassword.isNotEmpty() && newPassword == confirmPassword
        val differs = previousOrTempPassword.isNullOrEmpty() || newPassword != previousOrTempPassword

        val error = when {
            !hasMin -> "Password must be at least $effectiveMin characters long."
            !hasUpper -> "Password must include at least one uppercase letter."
            !hasLower -> "Password must include at least one lowercase letter."
            !hasDigit -> "Password must include at least one number."
            !hasSpecial -> "Password must include at least one special character."
            !differs -> "New password cannot be the same as the temporary or current password."
            !matches -> "New password and confirmation do not match."
            else -> null
        }

        return PasswordStrengthResult(
            isValid = error == null,
            hasMinLength = hasMin,
            hasUppercase = hasUpper,
            hasLowercase = hasLower,
            hasDigit = hasDigit,
            hasSpecialChar = hasSpecial,
            matchesConfirmation = matches,
            differsFromPrevious = differs,
            errorMessage = error,
        )
    }

    /**
     * Authoritative eligibility evaluation after authentication using trusted account,
     * hospital, subscription (Phase 4), and employee status data.
     */
    fun evaluateAccountEligibility(
        snapshot: AuthMeSnapshot,
        serverNowEpochMs: Long,
    ): LoginEligibilityDecision {
        if (snapshot.sessionRevoked) {
            return LoginEligibilityDecision.Denied(
                code = UnifiedAuthErrorCode.SESSION_REVOKED,
                reason = "This session has been revoked. Please sign in again.",
            )
        }

        when (snapshot.accountStatus) {
            AuthAccountStatus.INACTIVE -> return LoginEligibilityDecision.Denied(
                code = UnifiedAuthErrorCode.ACCOUNT_INACTIVE,
                reason = "Your account is inactive. Contact your administrator.",
            )
            AuthAccountStatus.SUSPENDED -> return LoginEligibilityDecision.Denied(
                code = UnifiedAuthErrorCode.ACCOUNT_SUSPENDED,
                reason = "Your account has been suspended. Contact your administrator.",
            )
            AuthAccountStatus.LOCKED -> return LoginEligibilityDecision.Denied(
                code = UnifiedAuthErrorCode.ACCOUNT_LOCKED,
                reason = "Your account is temporarily locked due to repeated failed attempts.",
            )
            AuthAccountStatus.PENDING_BACKEND -> return LoginEligibilityDecision.Denied(
                code = UnifiedAuthErrorCode.BACKEND_NOT_CONFIGURED,
                reason = "Account activation is pending trusted backend setup.",
            )
            AuthAccountStatus.ACTIVE -> Unit
        }

        // Super Admin bypasses hospital and subscription checks platform-wide
        if (snapshot.role == UserRole.SUPER_ADMIN) {
            return if (snapshot.mustChangePassword) {
                LoginEligibilityDecision.PasswordChangeRequired
            } else {
                LoginEligibilityDecision.Allowed
            }
        }

        // All non-Super Admin roles MUST belong to exactly one valid hospital
        val hospitalId = snapshot.hospitalId?.trim().orEmpty()
        if (hospitalId.isEmpty()) {
            return LoginEligibilityDecision.Denied(
                code = UnifiedAuthErrorCode.UNAUTHORIZED_ROLE,
                reason = "Account is not assigned to a valid hospital tenant.",
            )
        }

        when (snapshot.hospitalStatus) {
            HospitalStatus.INACTIVE -> return LoginEligibilityDecision.Denied(
                code = UnifiedAuthErrorCode.HOSPITAL_INACTIVE,
                reason = "Your hospital account is currently inactive.",
            )
            HospitalStatus.SUSPENDED -> return LoginEligibilityDecision.Denied(
                code = UnifiedAuthErrorCode.HOSPITAL_SUSPENDED,
                reason = "Your hospital account has been suspended by platform administration.",
            )
            HospitalStatus.ACTIVE, null -> Unit
        }

        // Enforce Employee account status where applicable
        if (snapshot.role == UserRole.EMPLOYEE) {
            when (snapshot.employmentStatus) {
                EmploymentStatus.SUSPENDED -> return LoginEligibilityDecision.Denied(
                    code = UnifiedAuthErrorCode.EMPLOYEE_INACTIVE,
                    reason = "Your employee profile is suspended. Contact Hospital HR.",
                )
                EmploymentStatus.RESIGNED,
                EmploymentStatus.TERMINATED,
                EmploymentStatus.EXITED,
                -> return LoginEligibilityDecision.Denied(
                    code = UnifiedAuthErrorCode.EMPLOYEE_INACTIVE,
                    reason = "Your employee profile is no longer active.",
                )
                EmploymentStatus.ACTIVE,
                EmploymentStatus.ON_LEAVE,
                null,
                -> Unit
            }
        }

        // Enforce Phase 4 subscription access control (server-authoritative timestamp)
        val subStatus = snapshot.subscriptionStatus
        if (subStatus != null) {
            val effective = SubscriptionAccessPolicy.resolveEffectiveStatus(
                rawStatus = subStatus,
                expiryAt = snapshot.subscriptionExpiryAtEpochMs?.let { Timestamp(Date(it)) },
                cancellationEffectiveAt = snapshot.subscriptionCancelEffectiveAtEpochMs?.let { Timestamp(Date(it)) },
                referenceTimeEpochMs = serverNowEpochMs,
            )
            val allowsAccess = effective == SubscriptionStatus.ACTIVE ||
                effective == SubscriptionStatus.TRIAL ||
                (effective == SubscriptionStatus.CANCELLED &&
                    snapshot.subscriptionCancelEffectiveAtEpochMs != null &&
                    snapshot.subscriptionCancelEffectiveAtEpochMs > serverNowEpochMs &&
                    (snapshot.subscriptionExpiryAtEpochMs == null || snapshot.subscriptionExpiryAtEpochMs > serverNowEpochMs))
            if (!allowsAccess) {
                val code = when (effective) {
                    SubscriptionStatus.EXPIRED -> UnifiedAuthErrorCode.SUBSCRIPTION_EXPIRED
                    SubscriptionStatus.SUSPENDED -> UnifiedAuthErrorCode.SUBSCRIPTION_SUSPENDED
                    SubscriptionStatus.PENDING -> UnifiedAuthErrorCode.SUBSCRIPTION_PENDING
                    SubscriptionStatus.CANCELLED -> UnifiedAuthErrorCode.SUBSCRIPTION_CANCELLED
                    else -> UnifiedAuthErrorCode.SUBSCRIPTION_EXPIRED
                }
                val reason = when (effective) {
                    SubscriptionStatus.EXPIRED ->
                        "Hospital subscription has expired. Operational HRMS access is paused until renewed."
                    SubscriptionStatus.SUSPENDED ->
                        "Hospital subscription is suspended. Operational access is blocked immediately."
                    SubscriptionStatus.PENDING ->
                        "Hospital subscription is pending activation."
                    SubscriptionStatus.CANCELLED ->
                        "Hospital subscription has been cancelled."
                    else -> "Hospital subscription is not active."
                }
                return LoginEligibilityDecision.SubscriptionBlocked(
                    code = code,
                    decision = SubscriptionAccessDecision.Blocked(
                        effectiveStatus = effective,
                        hospitalName = snapshot.hospitalName.orEmpty(),
                        planName = "",
                        expiryAtEpochMs = snapshot.subscriptionExpiryAtEpochMs,
                        cancellationEffectiveAtEpochMs = snapshot.subscriptionCancelEffectiveAtEpochMs,
                        reason = reason,
                    ),
                )
            }
        }

        return if (snapshot.mustChangePassword) {
            LoginEligibilityDecision.PasswordChangeRequired
        } else {
            LoginEligibilityDecision.Allowed
        }
    }

    /**
     * Defense-in-depth sliding window rate limiter for login/recovery requests on device.
     * Authoritative brute-force protection MUST always run on the trusted backend.
     */
    class SlidingWindowRateLimiter {
        private val buckets = mutableMapOf<String, ArrayDeque<Long>>()

        @Synchronized
        fun checkAndRecord(
            key: String,
            nowEpochMs: Long,
            config: AuthSecurityConfig,
        ): Boolean {
            val sanitized = config.sanitized()
            val windowMs = sanitized.rateLimitWindowSeconds * 1000L
            val maxRequests = sanitized.rateLimitMaxRequests
            val normalizedKey = normalizeUserId(key).ifEmpty { "GLOBAL" }
            val queue = buckets.getOrPut(normalizedKey) { ArrayDeque() }
            while (queue.isNotEmpty() && nowEpochMs - queue.first() >= windowMs) {
                queue.removeFirst()
            }
            if (queue.size >= maxRequests) {
                return false
            }
            queue.addLast(nowEpochMs)
            return true
        }

        @Synchronized
        fun retryAfterSeconds(
            key: String,
            nowEpochMs: Long,
            config: AuthSecurityConfig,
        ): Long {
            val sanitized = config.sanitized()
            val windowMs = sanitized.rateLimitWindowSeconds * 1000L
            val normalizedKey = normalizeUserId(key).ifEmpty { "GLOBAL" }
            val queue = buckets[normalizedKey] ?: return 0L
            val oldest = queue.firstOrNull() ?: return 0L
            val remainingMs = (oldest + windowMs) - nowEpochMs
            return if (remainingMs > 0L) (remainingMs + 999L) / 1000L else 0L
        }

        @Synchronized
        fun reset(key: String? = null) {
            if (key == null) {
                buckets.clear()
            } else {
                buckets.remove(normalizeUserId(key).ifEmpty { "GLOBAL" })
            }
        }
    }

    /**
     * Verifies whether a signed-in user session can access a specific hospital tenant.
     * Super Admin has platform-wide access; all other roles are strictly pinned to their own hospitalId.
     */
    fun canAccessHospitalTenant(
        role: UserRole,
        sessionHospitalId: String?,
        targetHospitalId: String,
    ): Boolean {
        if (role == UserRole.SUPER_ADMIN) return true
        val own = sessionHospitalId?.trim().orEmpty()
        val target = targetHospitalId.trim()
        return own.isNotEmpty() && own == target
    }

    /**
     * Verifies whether a user can read an employee personal record.
     * Employees can read ONLY their own record inside their assigned hospital.
     */
    fun canAccessEmployeeRecord(
        role: UserRole,
        sessionHospitalId: String?,
        sessionEmployeeId: String?,
        targetHospitalId: String,
        targetEmployeeId: String,
    ): Boolean {
        if (!canAccessHospitalTenant(role, sessionHospitalId, targetHospitalId)) return false
        return when (role) {
            UserRole.SUPER_ADMIN, UserRole.HOSPITAL_ADMIN, UserRole.HR_MANAGER -> true
            UserRole.EMPLOYEE -> !sessionEmployeeId.isNullOrBlank() && sessionEmployeeId == targetEmployeeId
        }
    }
}
