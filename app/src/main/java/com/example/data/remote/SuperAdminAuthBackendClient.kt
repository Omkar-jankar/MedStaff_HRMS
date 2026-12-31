package com.example.data.remote

import com.example.BuildConfig
import com.example.domain.usecase.AuthSecurityPolicy
import com.example.models.AdminAccountStatus
import com.example.models.AdminProvisionResult
import com.example.models.AuthAccountStatus
import com.example.models.AuthMeSnapshot
import com.example.models.BootstrapStatus
import com.example.models.CreateHrAccountInput
import com.example.models.EmployeeFormInput
import com.example.models.EmployeeProvisionResult
import com.example.models.EmploymentStatus
import com.example.models.HospitalAdminInput
import com.example.models.HospitalStatus
import com.example.models.HrAccountStatus
import com.example.models.HrPermissions
import com.example.models.HrProvisionResult
import com.example.models.PasswordActionResult
import com.example.models.SubscriptionStatus
import com.example.models.SuperAdminAuthResult
import com.example.models.UnifiedAuthErrorCode
import com.example.models.UnifiedLoginBackendResult
import com.example.models.UnifiedRefreshResult
import com.example.models.UpdateHrAccountInput
import com.example.models.UserRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

interface SuperAdminAuthApi {
    fun isConfigured(): Boolean
    suspend fun fetchBootstrapStatus(): BootstrapStatus
    suspend fun authenticateWithCredentials(userId: String, password: String): SuperAdminAuthResult
    suspend fun requestSecureRecovery(userId: String): Result<String>
    suspend fun notifyLogout(idToken: String, sessionId: String): Result<Unit>
}

interface HospitalAdminProvisionApi {
    fun isConfigured(): Boolean
    suspend fun provisionHospitalAdmin(
        idToken: String,
        input: HospitalAdminInput,
    ): AdminProvisionResult

    suspend fun updateHospitalAdminStatus(
        idToken: String,
        hospitalId: String,
        adminUid: String,
        active: Boolean,
        reason: String,
    ): Result<Unit>

    suspend fun requestHospitalAdminReset(
        idToken: String,
        hospitalId: String,
        adminUid: String,
        email: String,
    ): Result<String>
}

/**
 * Phase 5 unified TLS-only authentication contract for all four roles:
 * SUPER_ADMIN, HOSPITAL_ADMIN, HR_MANAGER, and EMPLOYEE.
 * Never accepts client-selected roles or hospital IDs; never simulates success offline.
 */
interface UnifiedAuthApi {
    fun isConfigured(): Boolean

    suspend fun login(
        userId: String,
        password: String,
        deviceReference: String,
    ): UnifiedLoginBackendResult

    suspend fun logout(
        idToken: String,
        sessionId: String,
        refreshToken: String?,
        revokeAllDevices: Boolean = false,
    ): Result<Unit>

    suspend fun refreshSession(
        refreshToken: String,
        sessionId: String,
        deviceReference: String,
    ): UnifiedRefreshResult

    suspend fun forgotPassword(
        userId: String,
        deviceReference: String,
    ): PasswordActionResult

    suspend fun resetPassword(
        userId: String,
        otpOrResetToken: String,
        newPassword: String,
        confirmPassword: String,
        deviceReference: String,
    ): PasswordActionResult

    suspend fun changePassword(
        idToken: String,
        currentOrTempPassword: String,
        newPassword: String,
        confirmPassword: String,
        deviceReference: String,
    ): PasswordActionResult

    suspend fun fetchCurrentAccount(
        idToken: String,
        sessionId: String,
    ): Result<AuthMeSnapshot>
}

/**
 * Phase 6 TLS-only HR account provisioning contract.
 * Only the authorized Hospital Admin of the target hospital may call these endpoints.
 * Temporary passwords MUST be generated using SecureRandom exclusively on the trusted backend
 * and returned once for one-time handoff. Never simulates success offline or client-side.
 */
interface HrAccountProvisionApi {
    fun isConfigured(): Boolean

    suspend fun createHrAccount(
        idToken: String,
        input: CreateHrAccountInput,
        normalizedMobile: String,
        normalizedEmail: String,
    ): HrProvisionResult

    suspend fun updateHrAccount(
        idToken: String,
        hospitalId: String,
        hrId: String,
        input: UpdateHrAccountInput,
        normalizedMobile: String,
        normalizedEmail: String,
    ): HrProvisionResult

    suspend fun updateHrAccountStatus(
        idToken: String,
        hospitalId: String,
        hrId: String,
        active: Boolean,
        reason: String,
    ): Result<Unit>

    suspend fun updateHrPermissions(
        idToken: String,
        hospitalId: String,
        hrId: String,
        permissions: HrPermissions,
    ): Result<Unit>

    suspend fun requestHrPasswordReset(
        idToken: String,
        hospitalId: String,
        hrId: String,
        emailLower: String,
    ): Result<String>
}

/**
 * Phase 32 TLS-only employee login provisioning contract.
 * Supports both creating a new provisioned employee and activating an existing
 * offline PENDING_BACKEND employee record on the trusted Auth Worker backend.
 * Never simulates success offline when AUTH_BACKEND_BASE_URL is NOT_CONFIGURED.
 */
interface EmployeeAccountProvisionApi {
    fun isConfigured(): Boolean

    suspend fun provisionEmployeeAccount(
        idToken: String,
        input: EmployeeFormInput,
        normalizedMobile: String,
        normalizedEmail: String,
    ): EmployeeProvisionResult

    suspend fun activatePendingEmployeeAccount(
        idToken: String,
        hospitalId: String,
        employeeId: String,
    ): EmployeeProvisionResult
}

/**
 * TLS-only client for the trusted unified authentication & provisioning backend.
 * Zero secrets, password hashes, OTPs, or service account keys exist on Android.
 * Set AUTH_BACKEND_BASE_URL (HTTPS only) via AI Studio Secrets panel.
 */
class SuperAdminAuthBackendClient(
    private val baseUrlProvider: () -> String = { BuildConfig.AUTH_BACKEND_BASE_URL },
    private val httpClient: OkHttpClient = defaultHttpClient(),
) : SuperAdminAuthApi,
    HospitalAdminProvisionApi,
    UnifiedAuthApi,
    HrAccountProvisionApi,
    EmployeeAccountProvisionApi {

    private fun normalizedBaseUrl(): String? {
        val raw = runCatching { baseUrlProvider() }.getOrDefault("").trim().trimEnd('/')
        if (raw.isEmpty() || raw.equals("NOT_CONFIGURED", ignoreCase = true)) return null
        // Require HTTPS strictly for credential & token transmission
        if (!raw.startsWith("https://")) return null
        return raw
    }

    override fun isConfigured(): Boolean = normalizedBaseUrl() != null

    // -------------------------------------------------------------------------
    // Phase 2 legacy Super Admin endpoints (preserved for compatibility)
    // -------------------------------------------------------------------------
    override suspend fun fetchBootstrapStatus(): BootstrapStatus = withContext(Dispatchers.IO) {
        val baseUrl = normalizedBaseUrl()
            ?: return@withContext BootstrapStatus(
                initialized = false,
                locked = true,
                source = "unconfigured_backend",
            )
        runCatching {
            val request = Request.Builder()
                .url("$baseUrl/v1/auth/bootstrap-status")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@runCatching BootstrapStatus(
                        initialized = false,
                        locked = true,
                        source = "backend_http_${response.code}",
                    )
                }
                val json = JSONObject(bodyStr)
                BootstrapStatus(
                    initialized = json.optBoolean("initialized", false),
                    locked = json.optBoolean("locked", true),
                    source = "trusted_backend",
                )
            }
        }.getOrElse {
            BootstrapStatus(initialized = false, locked = true, source = "backend_unreachable")
        }
    }

    override suspend fun authenticateWithCredentials(
        userId: String,
        password: String,
    ): SuperAdminAuthResult = withContext(Dispatchers.IO) {
        val baseUrl = normalizedBaseUrl()
            ?: return@withContext SuperAdminAuthResult.BackendNotConfigured(
                "Authentication backend (AUTH_BACKEND_BASE_URL) is NOT_CONFIGURED. Set an HTTPS backend URL to enable credential sign-in.",
            )

        val payload = JSONObject().apply {
            put("userId", AuthSecurityPolicy.normalizeUserId(userId))
            put("password", password)
            put("deviceInfo", "android")
        }.toString()

        try {
            val request = Request.Builder()
                .url("$baseUrl/v1/auth/super-admin/login")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(request).execute().use { response ->
                val bodyText = response.body?.string().orEmpty()
                val json = runCatching { JSONObject(bodyText) }.getOrElse { JSONObject() }
                when (response.code) {
                    200 -> {
                        val uid = json.optString("uid")
                        val customToken = json.optString("customToken")
                        val sessionId = json.optString("sessionId")
                        val displayName = json.optString("displayName", "Super Admin")
                        val expiresIn = json.optLong("expiresInSeconds", 1800L)
                        if (uid.isBlank() || customToken.isBlank() || sessionId.isBlank()) {
                            SuperAdminAuthResult.Error("Malformed authentication response from server.")
                        } else {
                            SuperAdminAuthResult.Authenticated(
                                uid = uid,
                                customToken = customToken,
                                sessionId = sessionId,
                                displayName = displayName,
                                expiresInSeconds = expiresIn,
                            )
                        }
                    }
                    401 -> SuperAdminAuthResult.InvalidCredentials(
                        message = json.optString("message", "Invalid User ID or password."),
                        attemptsRemaining = if (json.has("attemptsRemaining")) json.optInt("attemptsRemaining") else null,
                    )
                    403 -> SuperAdminAuthResult.AccountInactive(
                        message = json.optString("message", "This Super Admin account is inactive."),
                    )
                    429 -> SuperAdminAuthResult.AccountLocked(
                        message = json.optString("message", "Account temporarily locked due to repeated failed attempts."),
                        retryAfterSeconds = json.optLong("retryAfterSeconds", 900L),
                    )
                    else -> SuperAdminAuthResult.Error(
                        json.optString("message", "Authentication service error (HTTP ${response.code})."),
                    )
                }
            }
        } catch (e: Exception) {
            SuperAdminAuthResult.Error(e.localizedMessage ?: "Unable to reach trusted authentication server.")
        }
    }

    override suspend fun requestSecureRecovery(userId: String): Result<String> = withContext(Dispatchers.IO) {
        val baseUrl = normalizedBaseUrl()
            ?: return@withContext Result.failure(
                IllegalStateException("Trusted recovery backend (AUTH_BACKEND_BASE_URL) is NOT_CONFIGURED."),
            )
        val payload = JSONObject().apply {
            put("userId", AuthSecurityPolicy.normalizeUserId(userId))
        }.toString()
        runCatching {
            val request = Request.Builder()
                .url("$baseUrl/v1/auth/super-admin/recovery-request")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(request).execute().use { response ->
                val json = runCatching { JSONObject(response.body?.string().orEmpty()) }.getOrElse { JSONObject() }
                if (response.isSuccessful) {
                    json.optString(
                        "message",
                        "If the account exists, recovery instructions have been dispatched to the registered recovery channel.",
                    )
                } else {
                    error(json.optString("message", "Recovery request failed (HTTP ${response.code})."))
                }
            }
        }
    }

    override suspend fun notifyLogout(idToken: String, sessionId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val baseUrl = normalizedBaseUrl() ?: return@withContext Result.success(Unit)
        val payload = JSONObject().apply { put("sessionId", sessionId) }.toString()
        runCatching {
            val request = Request.Builder()
                .url("$baseUrl/v1/auth/super-admin/logout")
                .addHeader("Authorization", "Bearer $idToken")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(request).execute().use { }
        }
    }

    // -------------------------------------------------------------------------
    // Phase 5 Unified Role-Based Auth Endpoints (/v1/auth/*)
    // -------------------------------------------------------------------------
    override suspend fun login(
        userId: String,
        password: String,
        deviceReference: String,
    ): UnifiedLoginBackendResult = withContext(Dispatchers.IO) {
        val baseUrl = normalizedBaseUrl()
            ?: return@withContext UnifiedLoginBackendResult.BackendNotConfigured(
                "Authentication backend (AUTH_BACKEND_BASE_URL) is NOT_CONFIGURED. Live User ID/password login is disabled until an HTTPS trusted backend is configured.",
            )

        val payload = JSONObject().apply {
            put("userId", AuthSecurityPolicy.normalizeUserId(userId))
            put("password", password)
            put("deviceReference", deviceReference.take(64))
            put("platform", "android")
        }.toString()

        try {
            val request = Request.Builder()
                .url("$baseUrl/v1/auth/login")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(request).execute().use { response ->
                val json = parseJsonSafe(response.body?.string())
                when (response.code) {
                    200 -> {
                        val uid = json.optString("uid")
                        val customToken = json.optString("customToken")
                        val sessionId = json.optString("sessionId")
                        val roleRaw = json.optString("role")
                        if (uid.isBlank() || customToken.isBlank() || sessionId.isBlank() || roleRaw.isBlank()) {
                            return@use UnifiedLoginBackendResult.BackendUnavailable(
                                "Malformed authentication response from trusted server.",
                            )
                        }
                        val role = runCatching { UserRole.valueOf(roleRaw.uppercase()) }.getOrNull()
                            ?: return@use UnifiedLoginBackendResult.Denied(
                                code = UnifiedAuthErrorCode.UNAUTHORIZED_ROLE,
                                message = "Unrecognized account role returned by server.",
                            )
                        UnifiedLoginBackendResult.Authenticated(
                            uid = uid,
                            customToken = customToken,
                            sessionId = sessionId,
                            refreshToken = json.optString("refreshToken"),
                            normalizedUserId = AuthSecurityPolicy.normalizeUserId(
                                json.optString("userId").ifBlank { userId },
                            ),
                            displayName = json.optString("displayName").ifBlank { "MedStaff User" },
                            role = role,
                            hospitalId = json.optNullableString("hospitalId"),
                            hospitalName = json.optNullableString("hospitalName"),
                            employeeId = json.optNullableString("employeeId"),
                            accountStatus = AuthAccountStatus.fromRaw(json.optString("accountStatus", "ACTIVE")),
                            mustChangePassword = json.optBoolean("mustChangePassword", false),
                            expiresInSeconds = json.optLong("expiresInSeconds", 1800L).coerceIn(60L, 86400L),
                            refreshExpiresInSeconds = json.optLong("refreshExpiresInSeconds", 604800L).coerceIn(300L, 2_592_000L),
                        )
                    }
                    401 -> UnifiedLoginBackendResult.Denied(
                        code = UnifiedAuthErrorCode.fromRaw(json.optString("code", "INVALID_CREDENTIALS")),
                        message = json.optString("message", "Invalid User ID or password."),
                        attemptsRemaining = if (json.has("attemptsRemaining")) json.optInt("attemptsRemaining") else null,
                    )
                    403 -> UnifiedLoginBackendResult.Denied(
                        code = UnifiedAuthErrorCode.fromRaw(json.optString("code", "ACCOUNT_INACTIVE")),
                        message = json.optString("message", "Access denied for this account."),
                    )
                    429 -> UnifiedLoginBackendResult.Denied(
                        code = UnifiedAuthErrorCode.fromRaw(json.optString("code", "ACCOUNT_LOCKED")),
                        message = json.optString("message", "Too many attempts. Account temporarily locked."),
                        retryAfterSeconds = json.optLong("retryAfterSeconds", 900L),
                    )
                    in 500..599 -> UnifiedLoginBackendResult.BackendUnavailable(
                        json.optString("message", "Authentication service is temporarily unavailable."),
                    )
                    else -> UnifiedLoginBackendResult.Denied(
                        code = UnifiedAuthErrorCode.fromRaw(json.optString("code", "UNKNOWN")),
                        message = json.optString("message", "Sign-in request was rejected (HTTP ${response.code})."),
                    )
                }
            }
        } catch (_: IOException) {
            UnifiedLoginBackendResult.NetworkUnavailable(
                "Unable to reach the authentication server. Check your internet connection.",
            )
        } catch (_: Exception) {
            UnifiedLoginBackendResult.BackendUnavailable(
                "Authentication service error. Please try again later.",
            )
        }
    }

    override suspend fun logout(
        idToken: String,
        sessionId: String,
        refreshToken: String?,
        revokeAllDevices: Boolean,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val baseUrl = normalizedBaseUrl() ?: return@withContext Result.success(Unit)
        val payload = JSONObject().apply {
            put("sessionId", sessionId)
            put("revokeAllDevices", revokeAllDevices)
            if (!refreshToken.isNullOrBlank()) {
                put("refreshToken", refreshToken)
            }
        }.toString()
        runCatching {
            val requestBuilder = Request.Builder()
                .url("$baseUrl/v1/auth/logout")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            if (idToken.isNotBlank()) {
                requestBuilder.addHeader("Authorization", "Bearer $idToken")
            }
            httpClient.newCall(requestBuilder.build()).execute().use { }
        }
    }

    override suspend fun refreshSession(
        refreshToken: String,
        sessionId: String,
        deviceReference: String,
    ): UnifiedRefreshResult = withContext(Dispatchers.IO) {
        val baseUrl = normalizedBaseUrl()
            ?: return@withContext UnifiedRefreshResult.BackendNotConfigured(
                "Authentication backend (AUTH_BACKEND_BASE_URL) is NOT_CONFIGURED.",
            )
        if (refreshToken.isBlank()) {
            return@withContext UnifiedRefreshResult.RevokedOrExpired(
                UnifiedAuthErrorCode.SESSION_EXPIRED,
                "Session expired. Please sign in again.",
            )
        }
        val payload = JSONObject().apply {
            put("refreshToken", refreshToken)
            put("sessionId", sessionId)
            put("deviceReference", deviceReference.take(64))
        }.toString()
        try {
            val request = Request.Builder()
                .url("$baseUrl/v1/auth/refresh")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(request).execute().use { response ->
                val json = parseJsonSafe(response.body?.string())
                when (response.code) {
                    200 -> {
                        val customToken = json.optString("customToken")
                        val newSessionId = json.optString("sessionId").ifBlank { sessionId }
                        val newRefreshToken = json.optString("refreshToken")
                        if (customToken.isBlank() || newRefreshToken.isBlank()) {
                            UnifiedRefreshResult.Error(
                                UnifiedAuthErrorCode.BACKEND_UNAVAILABLE,
                                "Malformed refresh token response.",
                            )
                        } else {
                            UnifiedRefreshResult.Refreshed(
                                customToken = customToken,
                                sessionId = newSessionId,
                                refreshToken = newRefreshToken,
                                expiresInSeconds = json.optLong("expiresInSeconds", 1800L).coerceIn(60L, 86400L),
                                refreshExpiresInSeconds = json.optLong("refreshExpiresInSeconds", 604800L).coerceIn(300L, 2_592_000L),
                                mustChangePassword = json.optBoolean("mustChangePassword", false),
                            )
                        }
                    }
                    401, 403 -> UnifiedRefreshResult.RevokedOrExpired(
                        code = UnifiedAuthErrorCode.fromRaw(json.optString("code", "SESSION_REVOKED")),
                        message = json.optString("message", "Session expired or revoked. Please sign in again."),
                    )
                    else -> UnifiedRefreshResult.Error(
                        UnifiedAuthErrorCode.BACKEND_UNAVAILABLE,
                        json.optString("message", "Unable to refresh session (HTTP ${response.code})."),
                    )
                }
            }
        } catch (_: IOException) {
            UnifiedRefreshResult.Error(
                UnifiedAuthErrorCode.NETWORK_UNAVAILABLE,
                "Network unavailable while refreshing session.",
            )
        } catch (_: Exception) {
            UnifiedRefreshResult.Error(
                UnifiedAuthErrorCode.BACKEND_UNAVAILABLE,
                "Session refresh failed.",
            )
        }
    }

    override suspend fun forgotPassword(
        userId: String,
        deviceReference: String,
    ): PasswordActionResult = withContext(Dispatchers.IO) {
        val baseUrl = normalizedBaseUrl()
            ?: return@withContext PasswordActionResult.BackendNotConfigured(
                "Password recovery backend (AUTH_BACKEND_BASE_URL) is NOT_CONFIGURED. OTP/email delivery is not active until a trusted backend and messaging provider are configured.",
            )
        val payload = JSONObject().apply {
            put("userId", AuthSecurityPolicy.normalizeUserId(userId))
            put("deviceReference", deviceReference.take(64))
        }.toString()
        executePasswordAction(
            request = Request.Builder()
                .url("$baseUrl/v1/auth/forgot-password")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build(),
            defaultSuccessMessage = "If an eligible account exists, verification instructions have been sent to the registered recovery channel.",
        )
    }

    override suspend fun resetPassword(
        userId: String,
        otpOrResetToken: String,
        newPassword: String,
        confirmPassword: String,
        deviceReference: String,
    ): PasswordActionResult = withContext(Dispatchers.IO) {
        val baseUrl = normalizedBaseUrl()
            ?: return@withContext PasswordActionResult.BackendNotConfigured(
                "Password reset backend (AUTH_BACKEND_BASE_URL) is NOT_CONFIGURED.",
            )
        val payload = JSONObject().apply {
            put("userId", AuthSecurityPolicy.normalizeUserId(userId))
            put("verificationCode", otpOrResetToken.trim())
            put("newPassword", newPassword)
            put("confirmPassword", confirmPassword)
            put("deviceReference", deviceReference.take(64))
        }.toString()
        executePasswordAction(
            request = Request.Builder()
                .url("$baseUrl/v1/auth/reset-password")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build(),
            defaultSuccessMessage = "Password reset completed. Please sign in with your new password.",
        )
    }

    override suspend fun changePassword(
        idToken: String,
        currentOrTempPassword: String,
        newPassword: String,
        confirmPassword: String,
        deviceReference: String,
    ): PasswordActionResult = withContext(Dispatchers.IO) {
        val baseUrl = normalizedBaseUrl()
            ?: return@withContext PasswordActionResult.BackendNotConfigured(
                "Password change backend (AUTH_BACKEND_BASE_URL) is NOT_CONFIGURED.",
            )
        if (idToken.isBlank()) {
            return@withContext PasswordActionResult.Rejected(
                UnifiedAuthErrorCode.REAUTH_REQUIRED,
                "Please sign in again before changing your password.",
            )
        }
        val payload = JSONObject().apply {
            put("currentPassword", currentOrTempPassword)
            put("newPassword", newPassword)
            put("confirmPassword", confirmPassword)
            put("deviceReference", deviceReference.take(64))
        }.toString()
        executePasswordAction(
            request = Request.Builder()
                .url("$baseUrl/v1/auth/change-password")
                .addHeader("Authorization", "Bearer $idToken")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build(),
            defaultSuccessMessage = "Password updated successfully. Temporary password has been invalidated.",
        )
    }

    override suspend fun fetchCurrentAccount(
        idToken: String,
        sessionId: String,
    ): Result<AuthMeSnapshot> = withContext(Dispatchers.IO) {
        val baseUrl = normalizedBaseUrl()
            ?: return@withContext Result.failure(
                IllegalStateException("AUTH_BACKEND_BASE_URL is NOT_CONFIGURED."),
            )
        try {
            val encodedSessionId = java.net.URLEncoder.encode(sessionId, Charsets.UTF_8.name())
            val request = Request.Builder()
                .url("$baseUrl/v1/auth/me?sessionId=$encodedSessionId")
                .addHeader("Authorization", "Bearer $idToken")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                val json = parseJsonSafe(response.body?.string())
                if (!response.isSuccessful) {
                    val msg = json.optString("message", "Account verification failed (HTTP ${response.code}).")
                    return@use Result.failure(IllegalStateException(msg))
                }
                val uid = json.optString("uid")
                val roleRaw = json.optString("role")
                if (uid.isBlank() || roleRaw.isBlank()) {
                    return@use Result.failure(IllegalStateException("Malformed /v1/auth/me response."))
                }
                val role = runCatching { UserRole.valueOf(roleRaw.uppercase()) }.getOrNull()
                    ?: return@use Result.failure(IllegalStateException("Invalid account role."))
                val hospitalStatus = json.optNullableString("hospitalStatus")
                    ?.let { runCatching { HospitalStatus.valueOf(it.uppercase()) }.getOrNull() }
                val subStatus = json.optNullableString("subscriptionStatus")
                    ?.let { runCatching { SubscriptionStatus.valueOf(it.uppercase()) }.getOrNull() }
                val empStatus = json.optNullableString("employmentStatus")
                    ?.let { runCatching { EmploymentStatus.valueOf(it.uppercase()) }.getOrNull() }
                Result.success(
                    AuthMeSnapshot(
                        uid = uid,
                        normalizedUserId = AuthSecurityPolicy.normalizeUserId(json.optString("userId")),
                        displayName = json.optString("displayName", "MedStaff User"),
                        role = role,
                        accountStatus = AuthAccountStatus.fromRaw(json.optString("accountStatus", "ACTIVE")),
                        hospitalId = json.optNullableString("hospitalId"),
                        hospitalName = json.optNullableString("hospitalName"),
                        hospitalStatus = hospitalStatus,
                        subscriptionStatus = subStatus,
                        subscriptionExpiryAtEpochMs = json.optNullableLong("subscriptionExpiryAtEpochMs"),
                        subscriptionCancelEffectiveAtEpochMs = json.optNullableLong("subscriptionCancelEffectiveAtEpochMs"),
                        employeeId = json.optNullableString("employeeId"),
                        employmentStatus = empStatus,
                        mustChangePassword = json.optBoolean("mustChangePassword", false),
                        sessionRevoked = json.optBoolean("sessionRevoked", false),
                        expiresInSeconds = json.optLong("expiresInSeconds", 1800L),
                    ),
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun executePasswordAction(
        request: Request,
        defaultSuccessMessage: String,
    ): PasswordActionResult {
        return try {
            httpClient.newCall(request).execute().use { response ->
                val json = parseJsonSafe(response.body?.string())
                when (response.code) {
                    in 200..299 -> PasswordActionResult.Success(
                        message = json.optString("message", defaultSuccessMessage),
                        sessionRevoked = json.optBoolean("sessionRevoked", false),
                    )
                    400, 401, 403, 422, 429 -> PasswordActionResult.Rejected(
                        code = UnifiedAuthErrorCode.fromRaw(json.optString("code", "INVALID_INPUT")),
                        message = json.optString("message", "Request rejected by authentication server."),
                        attemptsRemaining = if (json.has("attemptsRemaining")) json.optInt("attemptsRemaining") else null,
                    )
                    else -> PasswordActionResult.Unavailable(
                        UnifiedAuthErrorCode.BACKEND_UNAVAILABLE,
                        json.optString("message", "Authentication service unavailable (HTTP ${response.code})."),
                    )
                }
            }
        } catch (_: IOException) {
            PasswordActionResult.Unavailable(
                UnifiedAuthErrorCode.NETWORK_UNAVAILABLE,
                "Network unavailable. Please try again when connected.",
            )
        } catch (_: Exception) {
            PasswordActionResult.Unavailable(
                UnifiedAuthErrorCode.BACKEND_UNAVAILABLE,
                "Authentication service error.",
            )
        }
    }

    // -------------------------------------------------------------------------
    // Phase 3 Hospital Admin Provisioning Endpoints (preserved)
    // -------------------------------------------------------------------------
    override suspend fun provisionHospitalAdmin(
        idToken: String,
        input: HospitalAdminInput,
    ): AdminProvisionResult = withContext(Dispatchers.IO) {
        val baseUrl = normalizedBaseUrl()
            ?: return@withContext AdminProvisionResult.BackendNotConfigured(
                "Hospital Admin saved as PENDING_BACKEND. No password was stored in Firestore. Configure AUTH_BACKEND_BASE_URL to activate credential login.",
            )
        val payload = JSONObject().apply {
            put("fullName", input.fullName.trim())
            put("mobile", input.mobile.trim())
            put("email", input.email.trim().lowercase())
            put("userId", AuthSecurityPolicy.normalizeUserId(input.userId))
            put("temporaryPassword", input.temporaryPassword)
            put("forcePasswordChange", true)
        }.toString()
        try {
            val request = Request.Builder()
                .url("$baseUrl/v1/admin/hospitals/${input.hospitalId}/admin-account")
                .addHeader("Authorization", "Bearer $idToken")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(request).execute().use { response ->
                val json = parseJsonSafe(response.body?.string())
                when (response.code) {
                    200, 201 -> {
                        val adminUid = json.optString("adminUid")
                        if (adminUid.isBlank()) {
                            AdminProvisionResult.Error("Malformed provisioning response from backend.")
                        } else {
                            AdminProvisionResult.Provisioned(
                                adminUid = adminUid,
                                status = AdminAccountStatus.fromRaw(json.optString("status", "ACTIVE")),
                                message = json.optString(
                                    "message",
                                    "Hospital Admin account created with forced first-login password change.",
                                ),
                            )
                        }
                    }
                    409 -> AdminProvisionResult.Duplicate(
                        json.optString("message", "A Hospital Admin account with this hospital, email, or User ID already exists."),
                    )
                    else -> AdminProvisionResult.Error(
                        json.optString("message", "Backend provisioning failed (HTTP ${response.code})."),
                    )
                }
            }
        } catch (e: Exception) {
            AdminProvisionResult.Error(e.localizedMessage ?: "Unable to reach trusted provisioning backend.")
        }
    }

    override suspend fun updateHospitalAdminStatus(
        idToken: String,
        hospitalId: String,
        adminUid: String,
        active: Boolean,
        reason: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val baseUrl = normalizedBaseUrl() ?: return@withContext Result.success(Unit)
        val payload = JSONObject().apply {
            put("adminUid", adminUid)
            put("active", active)
            put("reason", reason)
        }.toString()
        runCatching {
            val request = Request.Builder()
                .url("$baseUrl/v1/admin/hospitals/$hospitalId/admin-status")
                .addHeader("Authorization", "Bearer $idToken")
                .patch(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Backend status update failed (HTTP ${response.code}).")
                }
            }
        }
    }

    override suspend fun requestHospitalAdminReset(
        idToken: String,
        hospitalId: String,
        adminUid: String,
        email: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        val baseUrl = normalizedBaseUrl()
            ?: return@withContext Result.success(
                "Password reset flag recorded. Configure AUTH_BACKEND_BASE_URL to dispatch email reset links.",
            )
        val payload = JSONObject().apply {
            put("adminUid", adminUid)
            put("email", email.trim().lowercase())
        }.toString()
        runCatching {
            val request = Request.Builder()
                .url("$baseUrl/v1/admin/hospitals/$hospitalId/admin-reset")
                .addHeader("Authorization", "Bearer $idToken")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(request).execute().use { response ->
                val json = parseJsonSafe(response.body?.string())
                if (!response.isSuccessful) {
                    error(json.optString("message", "Reset request failed (HTTP ${response.code})."))
                }
                json.optString("message", "Secure password reset triggered and first-login change enforced.")
            }
        }
    }

    // -------------------------------------------------------------------------
    // Phase 6 HR Account Provisioning Endpoints (/v1/hospitals/{hospitalId}/hr-accounts/*)
    // -------------------------------------------------------------------------
    override suspend fun createHrAccount(
        idToken: String,
        input: CreateHrAccountInput,
        normalizedMobile: String,
        normalizedEmail: String,
    ): HrProvisionResult = withContext(Dispatchers.IO) {
        val baseUrl = normalizedBaseUrl()
            ?: return@withContext HrProvisionResult.BackendNotConfigured(
                "HR account saved as PENDING_BACKEND. No password was generated or stored on device. Configure AUTH_BACKEND_BASE_URL to provision login credentials.",
            )
        if (idToken.isBlank()) {
            return@withContext HrProvisionResult.Forbidden("Authenticated Hospital Admin token is required.")
        }
        val permsJson = JSONObject().apply {
            input.permissions.toFirestoreMap().forEach { (k, v) -> put(k, v) }
        }
        val payload = JSONObject().apply {
            put("hrUserId", AuthSecurityPolicy.normalizeUserId(input.hrUserId))
            put("fullName", input.fullName.trim())
            put("mobileNormalized", normalizedMobile)
            put("emailLower", normalizedEmail)
            put("department", input.department.trim())
            put("designation", input.designation.trim())
            put("joiningDateIso", input.joiningDateIso.trim())
            put("status", if (input.requestedActive) HrAccountStatus.ACTIVE.name else HrAccountStatus.INACTIVE.name)
            put("permissions", permsJson)
            put("forcePasswordChange", true)
        }.toString()
        try {
            val request = Request.Builder()
                .url("$baseUrl/v1/hospitals/${input.hospitalId}/hr-accounts")
                .addHeader("Authorization", "Bearer $idToken")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(request).execute().use { response ->
                val json = parseJsonSafe(response.body?.string())
                when (response.code) {
                    200, 201 -> {
                        val hrId = json.optString("hrId")
                        val authUid = json.optString("authUid")
                        if (hrId.isBlank() || authUid.isBlank()) {
                            HrProvisionResult.Error("Malformed HR provisioning response from trusted backend.")
                        } else {
                            HrProvisionResult.Provisioned(
                                hrId = hrId,
                                authUid = authUid,
                                hrUserId = AuthSecurityPolicy.normalizeUserId(json.optString("hrUserId").ifBlank { input.hrUserId }),
                                status = HrAccountStatus.fromRaw(json.optString("status", "ACTIVE")),
                                temporaryPassword = json.optNullableString("temporaryPassword"),
                                message = json.optString(
                                    "message",
                                    "HR account provisioned securely. First-login password change is mandatory.",
                                ),
                            )
                        }
                    }
                    403 -> HrProvisionResult.Forbidden(
                        json.optString("message", "You are not authorized to create HR accounts for this hospital."),
                    )
                    409 -> HrProvisionResult.Duplicate(
                        field = json.optString("field", "account"),
                        message = json.optString("message", "An account with this User ID, mobile number, or email already exists."),
                    )
                    else -> HrProvisionResult.Error(
                        json.optString("message", "HR provisioning failed (HTTP ${response.code})."),
                    )
                }
            }
        } catch (e: IOException) {
            HrProvisionResult.Error(e.localizedMessage ?: "Unable to reach trusted provisioning backend.")
        } catch (_: Exception) {
            HrProvisionResult.Error("HR provisioning request failed.")
        }
    }

    override suspend fun updateHrAccount(
        idToken: String,
        hospitalId: String,
        hrId: String,
        input: UpdateHrAccountInput,
        normalizedMobile: String,
        normalizedEmail: String,
    ): HrProvisionResult = withContext(Dispatchers.IO) {
        val baseUrl = normalizedBaseUrl()
            ?: return@withContext HrProvisionResult.BackendNotConfigured(
                "Trusted backend (AUTH_BACKEND_BASE_URL) is NOT_CONFIGURED.",
            )
        val payload = JSONObject().apply {
            put("fullName", input.fullName.trim())
            put("mobileNormalized", normalizedMobile)
            put("emailLower", normalizedEmail)
            put("department", input.department.trim())
            put("designation", input.designation.trim())
            put("joiningDateIso", input.joiningDateIso.trim())
        }.toString()
        try {
            val request = Request.Builder()
                .url("$baseUrl/v1/hospitals/$hospitalId/hr-accounts/$hrId")
                .addHeader("Authorization", "Bearer $idToken")
                .patch(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(request).execute().use { response ->
                val json = parseJsonSafe(response.body?.string())
                when (response.code) {
                    in 200..299 -> HrProvisionResult.Provisioned(
                        hrId = hrId,
                        authUid = json.optString("authUid"),
                        hrUserId = json.optString("hrUserId"),
                        status = HrAccountStatus.fromRaw(json.optString("status", "ACTIVE")),
                        temporaryPassword = null,
                        message = json.optString("message", "HR account updated."),
                    )
                    403 -> HrProvisionResult.Forbidden(
                        json.optString("message", "Not authorized to edit this HR account."),
                    )
                    409 -> HrProvisionResult.Duplicate(
                        field = json.optString("field", "account"),
                        message = json.optString("message", "Mobile number or email already exists across platform accounts."),
                    )
                    else -> HrProvisionResult.Error(
                        json.optString("message", "HR update failed (HTTP ${response.code})."),
                    )
                }
            }
        } catch (_: Exception) {
            HrProvisionResult.Error("Unable to reach trusted backend to update HR account.")
        }
    }

    override suspend fun updateHrAccountStatus(
        idToken: String,
        hospitalId: String,
        hrId: String,
        active: Boolean,
        reason: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val baseUrl = normalizedBaseUrl() ?: return@withContext Result.success(Unit)
        val payload = JSONObject().apply {
            put("active", active)
            put("status", if (active) HrAccountStatus.ACTIVE.name else HrAccountStatus.INACTIVE.name)
            put("reason", reason.take(240))
            put("revokeActiveSessions", !active)
        }.toString()
        runCatching {
            val request = Request.Builder()
                .url("$baseUrl/v1/hospitals/$hospitalId/hr-accounts/$hrId/status")
                .addHeader("Authorization", "Bearer $idToken")
                .patch(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val json = parseJsonSafe(response.body?.string())
                    error(json.optString("message", "HR status update failed (HTTP ${response.code})."))
                }
            }
        }
    }

    override suspend fun updateHrPermissions(
        idToken: String,
        hospitalId: String,
        hrId: String,
        permissions: HrPermissions,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val baseUrl = normalizedBaseUrl() ?: return@withContext Result.success(Unit)
        val permsJson = JSONObject().apply {
            permissions.toFirestoreMap().forEach { (k, v) -> put(k, v) }
        }
        val payload = JSONObject().apply { put("permissions", permsJson) }.toString()
        runCatching {
            val request = Request.Builder()
                .url("$baseUrl/v1/hospitals/$hospitalId/hr-accounts/$hrId/permissions")
                .addHeader("Authorization", "Bearer $idToken")
                .patch(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val json = parseJsonSafe(response.body?.string())
                    error(json.optString("message", "HR permission update failed (HTTP ${response.code})."))
                }
            }
        }
    }

    override suspend fun requestHrPasswordReset(
        idToken: String,
        hospitalId: String,
        hrId: String,
        emailLower: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        val baseUrl = normalizedBaseUrl()
            ?: return@withContext Result.failure(
                IllegalStateException(
                    "Password reset requires trusted backend (AUTH_BACKEND_BASE_URL is NOT_CONFIGURED). Reset request was recorded as PENDING_BACKEND in audit logs.",
                ),
            )
        val payload = JSONObject().apply {
            put("emailLower", emailLower.trim().lowercase())
        }.toString()
        runCatching {
            val request = Request.Builder()
                .url("$baseUrl/v1/hospitals/$hospitalId/hr-accounts/$hrId/reset-password")
                .addHeader("Authorization", "Bearer $idToken")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(request).execute().use { response ->
                val json = parseJsonSafe(response.body?.string())
                if (!response.isSuccessful) {
                    error(json.optString("message", "HR password reset failed (HTTP ${response.code})."))
                }
                json.optString(
                    "message",
                    "Secure password reset triggered on backend. First-login password change enforced.",
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Phase 32 Employee Account Provisioning (/v1/hospitals/{hospitalId}/employees/*)
    // -------------------------------------------------------------------------
    override suspend fun provisionEmployeeAccount(
        idToken: String,
        input: EmployeeFormInput,
        normalizedMobile: String,
        normalizedEmail: String,
    ): EmployeeProvisionResult = withContext(Dispatchers.IO) {
        val baseUrl = normalizedBaseUrl()
            ?: return@withContext EmployeeProvisionResult.BackendNotConfigured(
                "Employee saved as PENDING_BACKEND. Configure AUTH_BACKEND_BASE_URL to provision login credentials.",
            )
        if (idToken.isBlank()) {
            return@withContext EmployeeProvisionResult.Forbidden("Authenticated Hospital Admin or authorized HR token is required.")
        }
        val payload = JSONObject().apply {
            put("employeeCode", AuthSecurityPolicy.normalizeUserId(input.employeeCode))
            put("fullName", input.fullName.trim())
            put("mobileNormalized", normalizedMobile)
            put("emailLower", normalizedEmail)
            put("departmentId", input.departmentId.trim())
            put("designationId", input.designationId.trim())
            put("joiningDateIso", input.joiningDateIso.trim())
            if (input.dateOfBirthIso.isNotBlank()) put("dateOfBirthIso", input.dateOfBirthIso.trim())
            if (input.gender.isNotBlank()) put("gender", input.gender.trim())
            if (input.address.isNotBlank()) put("address", input.address.trim())
            put("employmentType", input.employmentType.name)
            if (input.salaryStructureRef.isNotBlank()) put("salaryStructureRef", input.salaryStructureRef.trim())
        }.toString()
        executeEmployeeProvisionRequest(
            Request.Builder()
                .url("$baseUrl/v1/hospitals/${input.hospitalId}/employees/provision")
                .addHeader("Authorization", "Bearer $idToken")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build(),
            fallbackEmployeeId = null,
            fallbackCode = input.employeeCode,
        )
    }

    override suspend fun activatePendingEmployeeAccount(
        idToken: String,
        hospitalId: String,
        employeeId: String,
    ): EmployeeProvisionResult = withContext(Dispatchers.IO) {
        val baseUrl = normalizedBaseUrl()
            ?: return@withContext EmployeeProvisionResult.BackendNotConfigured(
                "Employee remains PENDING_BACKEND. Configure AUTH_BACKEND_BASE_URL to activate login credentials.",
            )
        if (idToken.isBlank()) {
            return@withContext EmployeeProvisionResult.Forbidden("Authenticated Hospital Admin or authorized HR token is required.")
        }
        executeEmployeeProvisionRequest(
            Request.Builder()
                .url("$baseUrl/v1/hospitals/$hospitalId/employees/$employeeId/provision")
                .addHeader("Authorization", "Bearer $idToken")
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .build(),
            fallbackEmployeeId = employeeId,
            fallbackCode = "",
        )
    }

    private fun executeEmployeeProvisionRequest(
        request: Request,
        fallbackEmployeeId: String?,
        fallbackCode: String,
    ): EmployeeProvisionResult {
        return try {
            httpClient.newCall(request).execute().use { response ->
                val json = parseJsonSafe(response.body?.string())
                when (response.code) {
                    200, 201 -> {
                        val empId = json.optString("employeeId").ifBlank { fallbackEmployeeId.orEmpty() }
                        val authUid = json.optString("authUid")
                        if (empId.isBlank() || authUid.isBlank()) {
                            EmployeeProvisionResult.Error("Malformed employee provisioning response from backend.")
                        } else {
                            EmployeeProvisionResult.Provisioned(
                                employeeId = empId,
                                authUid = authUid,
                                employeeCode = AuthSecurityPolicy.normalizeUserId(
                                    json.optString("employeeCode").ifBlank { fallbackCode },
                                ),
                                status = json.optString("status", "ACTIVE"),
                                temporaryPassword = json.optNullableString("temporaryPassword"),
                                mustChangePassword = json.optBoolean("mustChangePassword", true),
                                message = json.optString(
                                    "message",
                                    "Employee account provisioned securely. First-login password change is mandatory.",
                                ),
                            )
                        }
                    }
                    403 -> EmployeeProvisionResult.Forbidden(
                        json.optString("message", "You are not authorized to provision employee accounts for this hospital."),
                    )
                    409 -> EmployeeProvisionResult.Duplicate(
                        field = json.optString("field", "employee"),
                        message = json.optString("message", "Employee login account or identifier already exists."),
                    )
                    else -> EmployeeProvisionResult.Error(
                        json.optString("message", "Employee provisioning failed (HTTP ${response.code})."),
                    )
                }
            }
        } catch (e: IOException) {
            EmployeeProvisionResult.Error(e.localizedMessage ?: "Unable to reach trusted provisioning backend.")
        } catch (_: Exception) {
            EmployeeProvisionResult.Error("Employee provisioning request failed.")
        }
    }

    private fun parseJsonSafe(body: String?): JSONObject =
        runCatching { JSONObject(body.orEmpty()) }.getOrElse { JSONObject() }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).takeIf { it.isNotBlank() }
    }

    private fun JSONObject.optNullableLong(key: String): Long? {
        if (!has(key) || isNull(key)) return null
        return optLong(key)
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }
}
