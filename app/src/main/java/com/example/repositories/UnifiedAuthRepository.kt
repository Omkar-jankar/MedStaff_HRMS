package com.example.repositories

import com.example.data.local.UnifiedAuthSessionStore
import com.example.data.remote.FirestorePaths
import com.example.data.remote.OperationType
import com.example.data.remote.UnifiedAuthApi
import com.example.data.remote.handleFirestoreError
import com.example.domain.usecase.AuthSecurityPolicy
import com.example.domain.usecase.LoginEligibilityDecision
import com.example.models.AuditOutcome
import com.example.models.AuthAccountStatus
import com.example.models.AuthMeSnapshot
import com.example.models.AuthMethod
import com.example.models.AuthSecurityConfig
import com.example.models.EmploymentStatus
import com.example.models.HospitalStatus
import com.example.models.PasswordActionResult
import com.example.models.PlatformAuditEventType
import com.example.models.SubscriptionAccessDecision
import com.example.models.SubscriptionStatus
import com.example.models.UnifiedAuthErrorCode
import com.example.models.UnifiedAuthSession
import com.example.models.UnifiedLoginBackendResult
import com.example.models.UnifiedRefreshResult
import com.example.models.UserRole
import com.example.utils.IdGenerator
import com.example.utils.SecuritySanitizer
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Date

sealed interface UnifiedLoginOutcome {
    data class Authorized(val session: UnifiedAuthSession) : UnifiedLoginOutcome
    data class PasswordChangeRequired(val session: UnifiedAuthSession) : UnifiedLoginOutcome
    data class SubscriptionBlocked(
        val session: UnifiedAuthSession,
        val blocked: SubscriptionAccessDecision.Blocked,
    ) : UnifiedLoginOutcome
    data class Rejected(
        val code: UnifiedAuthErrorCode,
        val message: String,
        val attemptsRemaining: Int? = null,
        val lockedUntilEpochMs: Long? = null,
    ) : UnifiedLoginOutcome
}

interface UnifiedAuthRepository {
    val rememberedUserId: Flow<Pair<Boolean, String>>
    val activeSession: Flow<UnifiedAuthSession?>
    val lockoutState: Flow<Pair<Int, Long>>

    fun isBackendConfigured(): Boolean
    suspend fun loadSecurityConfig(): AuthSecurityConfig
    suspend fun saveSecurityConfig(config: AuthSecurityConfig, actorLabel: String): Result<AuthSecurityConfig>
    suspend fun loginWithUserIdAndPassword(
        rawUserId: String,
        password: String,
        rememberUserId: Boolean,
    ): UnifiedLoginOutcome
    suspend fun completeGoogleSignInIfEnabled(
        uid: String,
        email: String?,
        displayName: String?,
    ): UnifiedLoginOutcome
    suspend fun validateOrRefreshSession(session: UnifiedAuthSession): UnifiedLoginOutcome
    suspend fun forgotPassword(rawUserId: String): PasswordActionResult
    suspend fun resetPassword(
        rawUserId: String,
        otpOrToken: String,
        newPassword: String,
        confirmPassword: String,
    ): PasswordActionResult
    suspend fun changePassword(
        session: UnifiedAuthSession,
        currentOrTempPassword: String,
        newPassword: String,
        confirmPassword: String,
    ): PasswordActionResult
    suspend fun logout(
        session: UnifiedAuthSession?,
        reasonCode: String = "USER_LOGOUT",
        revokeAllDevices: Boolean = false,
        clearExternalAuth: suspend () -> Unit = {},
    )
    suspend fun recordAuthAudit(
        actorUid: String,
        identifierForMasking: String,
        eventType: PlatformAuditEventType,
        outcome: AuditOutcome,
        reasonCode: String,
        sessionId: String? = null,
        role: UserRole? = null,
        hospitalId: String? = null,
        deviceReference: String? = null,
    )
}

class FirebaseUnifiedAuthRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val authApi: UnifiedAuthApi,
    private val sessionStore: UnifiedAuthSessionStore,
    private val subscriptionRepository: SubscriptionRepository,
) : UnifiedAuthRepository {

    private val rateLimiter = AuthSecurityPolicy.SlidingWindowRateLimiter()

    override val rememberedUserId: Flow<Pair<Boolean, String>> = sessionStore.rememberedUserId
    override val activeSession: Flow<UnifiedAuthSession?> = sessionStore.activeSession
    override val lockoutState: Flow<Pair<Int, Long>> = sessionStore.lockoutState

    override fun isBackendConfigured(): Boolean = authApi.isConfigured()

    override suspend fun loadSecurityConfig(): AuthSecurityConfig {
        val path = FirestorePaths.authSecurityConfigDoc()
        return runCatching {
            val snap = db.document(path).get(Source.DEFAULT).await()
            if (!snap.exists()) return@runCatching AuthSecurityConfig()
            AuthSecurityConfig(
                maxFailedLoginAttempts = (snap.getLong("maxFailedLoginAttempts") ?: 5L).toInt(),
                lockoutDurationMinutes = (snap.getLong("lockoutDurationMinutes") ?: 15L).toInt(),
                sessionTimeoutMinutes = (snap.getLong("sessionTimeoutMinutes") ?: 30L).toInt(),
                refreshTokenTtlDays = (snap.getLong("refreshTokenTtlDays") ?: 7L).toInt(),
                rateLimitWindowSeconds = (snap.getLong("rateLimitWindowSeconds") ?: 60L).toInt(),
                rateLimitMaxRequests = (snap.getLong("rateLimitMaxRequests") ?: 10L).toInt(),
                otpExpiryMinutes = (snap.getLong("otpExpiryMinutes") ?: 10L).toInt(),
                otpMaxAttempts = (snap.getLong("otpMaxAttempts") ?: 5L).toInt(),
                passwordMinLength = (snap.getLong("passwordMinLength") ?: 8L).toInt(),
                googleSignInEnabled = snap.getBoolean("googleSignInEnabled") ?: false,
                updatedByUid = snap.getString("updatedByUid").orEmpty(),
                updatedAt = snap.getTimestamp("updatedAt"),
            ).sanitized()
        }.getOrElse { AuthSecurityConfig() }
    }

    override suspend fun saveSecurityConfig(
        config: AuthSecurityConfig,
        actorLabel: String,
    ): Result<AuthSecurityConfig> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Super Admin sign-in required."))
        val sanitized = config.sanitized()
        val path = FirestorePaths.authSecurityConfigDoc()
        val payload = mapOf(
            "maxFailedLoginAttempts" to sanitized.maxFailedLoginAttempts,
            "lockoutDurationMinutes" to sanitized.lockoutDurationMinutes,
            "sessionTimeoutMinutes" to sanitized.sessionTimeoutMinutes,
            "refreshTokenTtlDays" to sanitized.refreshTokenTtlDays,
            "rateLimitWindowSeconds" to sanitized.rateLimitWindowSeconds,
            "rateLimitMaxRequests" to sanitized.rateLimitMaxRequests,
            "otpExpiryMinutes" to sanitized.otpExpiryMinutes,
            "otpMaxAttempts" to sanitized.otpMaxAttempts,
            "passwordMinLength" to sanitized.passwordMinLength,
            "googleSignInEnabled" to sanitized.googleSignInEnabled,
            "updatedByUid" to uid,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        return try {
            db.document(path).set(payload).await()
            val deviceRef = sessionStore.getOrCreateDeviceReference()
            recordAuthAudit(
                actorUid = uid,
                identifierForMasking = actorLabel,
                eventType = PlatformAuditEventType.AUTH_SECURITY_CONFIG_UPDATED,
                outcome = AuditOutcome.SUCCESS,
                reasonCode = "GOOGLE_${sanitized.googleSignInEnabled}_MAX_${sanitized.maxFailedLoginAttempts}",
                role = UserRole.SUPER_ADMIN,
                deviceReference = deviceRef,
            )
            Result.success(sanitized.copy(updatedByUid = uid))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun loginWithUserIdAndPassword(
        rawUserId: String,
        password: String,
        rememberUserId: Boolean,
    ): UnifiedLoginOutcome {
        val normalizedUserId = AuthSecurityPolicy.normalizeUserId(rawUserId)
        if (!AuthSecurityPolicy.isValidUserIdFormat(normalizedUserId) || password.isEmpty()) {
            return UnifiedLoginOutcome.Rejected(
                code = UnifiedAuthErrorCode.INVALID_INPUT,
                message = "Enter a valid User ID and password.",
            )
        }

        // Persist ONLY normalized User ID if requested — NEVER passwords.
        sessionStore.saveRememberedUserId(rememberUserId, normalizedUserId)

        val config = loadSecurityConfig()
        val now = System.currentTimeMillis()
        val deviceRef = sessionStore.getOrCreateDeviceReference()

        if (!rateLimiter.checkAndRecord(normalizedUserId, now, config)) {
            val retryAfter = rateLimiter.retryAfterSeconds(normalizedUserId, now, config)
            return UnifiedLoginOutcome.Rejected(
                code = UnifiedAuthErrorCode.RATE_LIMITED,
                message = "Too many login requests. Please wait ${retryAfter}s before trying again.",
                lockedUntilEpochMs = now + retryAfter * 1000L,
            )
        }

        if (!authApi.isConfigured()) {
            return UnifiedLoginOutcome.Rejected(
                code = UnifiedAuthErrorCode.BACKEND_NOT_CONFIGURED,
                message = "Authentication backend (AUTH_BACKEND_BASE_URL) is NOT_CONFIGURED. Live login cannot proceed until the trusted HTTPS server is configured.",
            )
        }

        return when (val result = authApi.login(normalizedUserId, password, deviceRef)) {
            is UnifiedLoginBackendResult.BackendNotConfigured ->
                UnifiedLoginOutcome.Rejected(UnifiedAuthErrorCode.BACKEND_NOT_CONFIGURED, result.message)

            is UnifiedLoginBackendResult.NetworkUnavailable ->
                UnifiedLoginOutcome.Rejected(UnifiedAuthErrorCode.NETWORK_UNAVAILABLE, result.message)

            is UnifiedLoginBackendResult.BackendUnavailable ->
                UnifiedLoginOutcome.Rejected(UnifiedAuthErrorCode.BACKEND_UNAVAILABLE, result.message)

            is UnifiedLoginBackendResult.Denied -> {
                if (result.code == UnifiedAuthErrorCode.ACCOUNT_LOCKED) {
                    val retrySec = (result.retryAfterSeconds ?: (config.lockoutDurationMinutes * 60L)).coerceAtLeast(1L)
                    sessionStore.applyServerLockout(retrySec, config.maxFailedLoginAttempts, now)
                    UnifiedLoginOutcome.Rejected(
                        code = UnifiedAuthErrorCode.ACCOUNT_LOCKED,
                        message = result.message,
                        lockedUntilEpochMs = now + retrySec * 1000L,
                    )
                } else if (result.code == UnifiedAuthErrorCode.INVALID_CREDENTIALS) {
                    val (attempts, lockUntil) = sessionStore.recordFailedAttempt(
                        nowEpochMs = now,
                        maxAttempts = config.maxFailedLoginAttempts,
                        lockoutDurationMs = config.lockoutDurationMs,
                    )
                    if (lockUntil > now) {
                        UnifiedLoginOutcome.Rejected(
                            code = UnifiedAuthErrorCode.ACCOUNT_LOCKED,
                            message = "Too many failed attempts. Account temporarily locked.",
                            lockedUntilEpochMs = lockUntil,
                        )
                    } else {
                        val remaining = result.attemptsRemaining
                            ?: (config.maxFailedLoginAttempts - attempts).coerceAtLeast(0)
                        UnifiedLoginOutcome.Rejected(
                            code = UnifiedAuthErrorCode.INVALID_CREDENTIALS,
                            message = result.message,
                            attemptsRemaining = remaining,
                        )
                    }
                } else {
                    UnifiedLoginOutcome.Rejected(
                        code = result.code,
                        message = result.message,
                    )
                }
            }

            is UnifiedLoginBackendResult.Authenticated -> {
                try {
                    auth.signInWithCustomToken(result.customToken).await()
                    val firebaseUid = auth.currentUser?.uid
                    if (firebaseUid.isNullOrBlank() || firebaseUid != result.uid) {
                        runCatching { auth.signOut() }
                        return UnifiedLoginOutcome.Rejected(
                            code = UnifiedAuthErrorCode.UNAUTHORIZED_ROLE,
                            message = "Authenticated Firebase account UID did not match the backend session.",
                        )
                    }
                    val idToken = auth.currentUser?.getIdToken(false)?.await()?.token.orEmpty()
                    val serverNow = subscriptionRepository.fetchServerTimeEpochMs()
                    val snapshot = verifyTrustedAccountSnapshot(
                        uid = firebaseUid,
                        idToken = idToken,
                        sessionId = result.sessionId,
                        fallbackNormalizedUserId = result.normalizedUserId,
                        fallbackRole = result.role,
                        fallbackHospitalId = result.hospitalId,
                        fallbackHospitalName = result.hospitalName,
                        fallbackEmployeeId = result.employeeId,
                        fallbackMustChangePassword = result.mustChangePassword,
                    )

                    val ttlMs = result.expiresInSeconds.coerceIn(60L, 86400L) * 1000L
                    val refreshTtlMs = result.refreshExpiresInSeconds.coerceIn(300L, 2_592_000L) * 1000L
                    val session = UnifiedAuthSession(
                        sessionId = result.sessionId,
                        uid = firebaseUid,
                        normalizedUserId = result.normalizedUserId,
                        displayLabel = snapshot.displayName.ifBlank { result.displayName },
                        role = snapshot.role,
                        hospitalId = snapshot.hospitalId,
                        hospitalName = snapshot.hospitalName,
                        employeeId = snapshot.employeeId,
                        authMethod = AuthMethod.TRUSTED_BACKEND,
                        mustChangePassword = snapshot.mustChangePassword,
                        accountStatus = snapshot.accountStatus,
                        issuedAtEpochMs = now,
                        expiresAtEpochMs = now + ttlMs,
                        refreshExpiresAtEpochMs = now + refreshTtlMs,
                        lastValidatedAtEpochMs = now,
                        deviceReference = deviceRef,
                    )
                    applyEligibilityAndPersistSession(session, snapshot, serverNow, result.refreshToken)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    runCatching { auth.signOut() }
                    UnifiedLoginOutcome.Rejected(
                        code = UnifiedAuthErrorCode.BACKEND_UNAVAILABLE,
                        message = e.localizedMessage ?: "Unable to complete authentication session.",
                    )
                }
            }
        }
    }

    override suspend fun completeGoogleSignInIfEnabled(
        uid: String,
        email: String?,
        displayName: String?,
    ): UnifiedLoginOutcome {
        val config = loadSecurityConfig()
        if (!config.googleSignInEnabled) {
            runCatching { auth.signOut() }
            return UnifiedLoginOutcome.Rejected(
                code = UnifiedAuthErrorCode.UNAUTHORIZED_ROLE,
                message = "Google Sign-In is disabled by platform policy. Use your User ID and Password.",
            )
        }
        val label = email ?: displayName ?: uid
        val deviceRef = sessionStore.getOrCreateDeviceReference()
        val isSuperAdmin = runCatching {
            val doc = db.document(FirestorePaths.superAdminDoc(uid)).get(Source.SERVER).await()
            doc.exists() && doc.getBoolean("active") == true
        }.getOrDefault(false)

        if (!isSuperAdmin) {
            recordAuthAudit(
                actorUid = uid,
                identifierForMasking = label,
                eventType = PlatformAuditEventType.UNAUTHORIZED_ACCESS,
                outcome = AuditOutcome.DENIED,
                reasonCode = "GOOGLE_UID_NOT_SUPER_ADMIN",
                deviceReference = deviceRef,
            )
            runCatching { auth.signOut() }
            return UnifiedLoginOutcome.Rejected(
                code = UnifiedAuthErrorCode.UNAUTHORIZED_ROLE,
                message = "This Google account is not authorized as the platform Super Admin.",
            )
        }

        val now = System.currentTimeMillis()
        val session = UnifiedAuthSession(
            sessionId = IdGenerator.newOperationId("sess"),
            uid = uid,
            normalizedUserId = AuthSecurityPolicy.normalizeUserId(email ?: uid),
            displayLabel = displayName?.takeIf { it.isNotBlank() } ?: SecuritySanitizer.maskIdentifier(email),
            role = UserRole.SUPER_ADMIN,
            authMethod = AuthMethod.GOOGLE_SIGN_IN,
            issuedAtEpochMs = now,
            expiresAtEpochMs = now + config.sessionTimeoutMs,
            refreshExpiresAtEpochMs = now + config.sessionTimeoutMs,
            lastValidatedAtEpochMs = now,
            deviceReference = deviceRef,
        )
        sessionStore.saveSession(session, refreshToken = null)
        writeSuperAdminSessionDoc(session)
        recordAuthAudit(
            actorUid = uid,
            identifierForMasking = label,
            eventType = PlatformAuditEventType.LOGIN_SUCCESS,
            outcome = AuditOutcome.SUCCESS,
            reasonCode = "GOOGLE_SIGN_IN_ENABLED_BY_CONFIG",
            sessionId = session.sessionId,
            role = UserRole.SUPER_ADMIN,
            deviceReference = deviceRef,
        )
        return UnifiedLoginOutcome.Authorized(session)
    }

    override suspend fun validateOrRefreshSession(session: UnifiedAuthSession): UnifiedLoginOutcome {
        val now = System.currentTimeMillis()
        val deviceRef = session.deviceReference.ifBlank { sessionStore.getOrCreateDeviceReference() }

        if (session.revoked) {
            sessionStore.clearSession()
            runCatching { auth.signOut() }
            return UnifiedLoginOutcome.Rejected(
                UnifiedAuthErrorCode.SESSION_REVOKED,
                "Your session has been revoked. Please sign in again.",
            )
        }

        if (session.isExpired(now) || session.shouldRefreshSoon(now)) {
            if (session.authMethod == AuthMethod.TRUSTED_BACKEND && authApi.isConfigured() && !session.isRefreshExpired(now)) {
                val refreshToken = sessionStore.readRefreshToken().orEmpty()
                when (val refreshed = authApi.refreshSession(refreshToken, session.sessionId, deviceRef)) {
                    is UnifiedRefreshResult.Refreshed -> {
                        return runCatching {
                            auth.signInWithCustomToken(refreshed.customToken).await()
                            val renewed = session.copy(
                                sessionId = refreshed.sessionId,
                                expiresAtEpochMs = now + refreshed.expiresInSeconds * 1000L,
                                refreshExpiresAtEpochMs = now + refreshed.refreshExpiresInSeconds * 1000L,
                                mustChangePassword = refreshed.mustChangePassword,
                                lastValidatedAtEpochMs = now,
                            )
                            sessionStore.saveSession(renewed, refreshed.refreshToken)
                            recordAuthAudit(
                                actorUid = renewed.uid,
                                identifierForMasking = renewed.normalizedUserId.ifBlank { renewed.displayLabel },
                                eventType = PlatformAuditEventType.TOKEN_REFRESHED,
                                outcome = AuditOutcome.SUCCESS,
                                reasonCode = "REFRESH_TOKEN_ROTATED",
                                sessionId = renewed.sessionId,
                                role = renewed.role,
                                hospitalId = renewed.hospitalId,
                                deviceReference = deviceRef,
                            )
                            if (renewed.mustChangePassword) {
                                UnifiedLoginOutcome.PasswordChangeRequired(renewed)
                            } else {
                                UnifiedLoginOutcome.Authorized(renewed)
                            }
                        }.getOrElse {
                            sessionStore.clearSession()
                            UnifiedLoginOutcome.Rejected(
                                UnifiedAuthErrorCode.SESSION_EXPIRED,
                                "Session expired. Please sign in again.",
                            )
                        }
                    }
                    is UnifiedRefreshResult.RevokedOrExpired -> {
                        sessionStore.clearSession()
                        runCatching { auth.signOut() }
                        return UnifiedLoginOutcome.Rejected(refreshed.code, refreshed.message)
                    }
                    else -> {
                        if (session.isExpired(now)) {
                            sessionStore.clearSession()
                            return UnifiedLoginOutcome.Rejected(
                                UnifiedAuthErrorCode.SESSION_EXPIRED,
                                "Your session has expired. Please sign in again.",
                            )
                        }
                    }
                }
            } else if (session.isExpired(now)) {
                sessionStore.clearSession()
                runCatching { auth.signOut() }
                return UnifiedLoginOutcome.Rejected(
                    UnifiedAuthErrorCode.SESSION_EXPIRED,
                    "Your session has expired. Please sign in again.",
                )
            }
        }

        val currentUid = auth.currentUser?.uid
        if (currentUid == null || currentUid != session.uid) {
            sessionStore.clearSession()
            return UnifiedLoginOutcome.Rejected(
                UnifiedAuthErrorCode.SESSION_EXPIRED,
                "Please sign in again to verify your session.",
            )
        }

        // Revalidate trusted account / hospital / subscription state on restore or check
        val idToken = runCatching { auth.currentUser?.getIdToken(false)?.await()?.token.orEmpty() }.getOrDefault("")
        val serverNow = subscriptionRepository.fetchServerTimeEpochMs()
        val snapshot = verifyTrustedAccountSnapshot(
            uid = currentUid,
            idToken = idToken,
            sessionId = session.sessionId,
            fallbackNormalizedUserId = session.normalizedUserId,
            fallbackRole = session.role,
            fallbackHospitalId = session.hospitalId,
            fallbackHospitalName = session.hospitalName,
            fallbackEmployeeId = session.employeeId,
            fallbackMustChangePassword = session.mustChangePassword,
        )
        return when (val decision = AuthSecurityPolicy.evaluateAccountEligibility(snapshot, serverNow)) {
            is LoginEligibilityDecision.Allowed -> {
                sessionStore.updateLastValidated(now)
                UnifiedLoginOutcome.Authorized(session.copy(lastValidatedAtEpochMs = now, mustChangePassword = false))
            }
            is LoginEligibilityDecision.PasswordChangeRequired ->
                UnifiedLoginOutcome.PasswordChangeRequired(session.copy(mustChangePassword = true))
            is LoginEligibilityDecision.SubscriptionBlocked ->
                UnifiedLoginOutcome.SubscriptionBlocked(session, decision.decision)
            is LoginEligibilityDecision.Denied -> {
                sessionStore.clearSession()
                runCatching { auth.signOut() }
                UnifiedLoginOutcome.Rejected(decision.code, decision.reason)
            }
        }
    }

    override suspend fun forgotPassword(rawUserId: String): PasswordActionResult {
        val normalized = AuthSecurityPolicy.normalizeUserId(rawUserId)
        if (!AuthSecurityPolicy.isValidUserIdFormat(normalized)) {
            return PasswordActionResult.Rejected(
                UnifiedAuthErrorCode.INVALID_INPUT,
                "Please enter a valid User ID.",
            )
        }
        val config = loadSecurityConfig()
        val deviceRef = sessionStore.getOrCreateDeviceReference()
        if (!rateLimiter.checkAndRecord("forgot_$normalized", System.currentTimeMillis(), config)) {
            return PasswordActionResult.Rejected(
                UnifiedAuthErrorCode.RATE_LIMITED,
                "Too many recovery requests. Please wait before trying again.",
            )
        }
        return authApi.forgotPassword(normalized, deviceRef)
    }

    override suspend fun resetPassword(
        rawUserId: String,
        otpOrToken: String,
        newPassword: String,
        confirmPassword: String,
    ): PasswordActionResult {
        val normalized = AuthSecurityPolicy.normalizeUserId(rawUserId)
        if (!AuthSecurityPolicy.isValidUserIdFormat(normalized)) {
            return PasswordActionResult.Rejected(
                UnifiedAuthErrorCode.INVALID_INPUT,
                "Enter a valid User ID.",
            )
        }
        if (otpOrToken.trim().length < 4) {
            return PasswordActionResult.Rejected(
                UnifiedAuthErrorCode.OTP_INVALID_OR_EXPIRED,
                "Enter the verification code sent to your recovery channel.",
            )
        }
        val config = loadSecurityConfig()
        val strength = AuthSecurityPolicy.validatePasswordStrength(
            newPassword = newPassword,
            confirmPassword = confirmPassword,
            minLength = config.passwordMinLength,
        )
        if (!strength.isValid) {
            return PasswordActionResult.Rejected(
                UnifiedAuthErrorCode.INVALID_INPUT,
                strength.errorMessage ?: "Password does not meet security requirements.",
            )
        }
        val deviceRef = sessionStore.getOrCreateDeviceReference()
        return authApi.resetPassword(normalized, otpOrToken, newPassword, confirmPassword, deviceRef)
    }

    override suspend fun changePassword(
        session: UnifiedAuthSession,
        currentOrTempPassword: String,
        newPassword: String,
        confirmPassword: String,
    ): PasswordActionResult {
        val config = loadSecurityConfig()
        val strength = AuthSecurityPolicy.validatePasswordStrength(
            newPassword = newPassword,
            confirmPassword = confirmPassword,
            previousOrTempPassword = currentOrTempPassword,
            minLength = config.passwordMinLength,
        )
        if (!strength.isValid) {
            return PasswordActionResult.Rejected(
                UnifiedAuthErrorCode.INVALID_INPUT,
                strength.errorMessage ?: "Password does not meet security requirements.",
            )
        }
        val idToken = runCatching { auth.currentUser?.getIdToken(false)?.await()?.token.orEmpty() }.getOrDefault("")
        val deviceRef = session.deviceReference.ifBlank { sessionStore.getOrCreateDeviceReference() }
        val result = authApi.changePassword(idToken, currentOrTempPassword, newPassword, confirmPassword, deviceRef)
        if (result is PasswordActionResult.Success) {
            sessionStore.updateSessionAfterPasswordChange()
            recordAuthAudit(
                actorUid = session.uid,
                identifierForMasking = session.normalizedUserId.ifBlank { session.displayLabel },
                eventType = PlatformAuditEventType.PASSWORD_CHANGED,
                outcome = AuditOutcome.SUCCESS,
                reasonCode = if (session.mustChangePassword) "FIRST_LOGIN_CHANGE" else "USER_CHANGE",
                sessionId = session.sessionId,
                role = session.role,
                hospitalId = session.hospitalId,
                deviceReference = deviceRef,
            )
        }
        return result
    }

    override suspend fun logout(
        session: UnifiedAuthSession?,
        reasonCode: String,
        revokeAllDevices: Boolean,
        clearExternalAuth: suspend () -> Unit,
    ) {
        withContext(NonCancellable) {
            val user = auth.currentUser
            val refreshToken = runCatching { sessionStore.readRefreshToken() }.getOrNull()
            if (user != null && session != null) {
                val idToken = runCatching { user.getIdToken(false).await().token.orEmpty() }.getOrDefault("")
                if (authApi.isConfigured()) {
                    runCatching { authApi.logout(idToken, session.sessionId, refreshToken, revokeAllDevices) }
                }
                if (session.role == UserRole.SUPER_ADMIN) {
                    runCatching {
                        db.document(FirestorePaths.superAdminSessionDoc(session.sessionId))
                            .update(mapOf("revoked" to true, "lastValidatedAt" to FieldValue.serverTimestamp()))
                            .await()
                    }
                }
                recordAuthAudit(
                    actorUid = user.uid,
                    identifierForMasking = session.normalizedUserId.ifBlank { session.displayLabel },
                    eventType = if (revokeAllDevices) PlatformAuditEventType.SESSION_REVOKED else PlatformAuditEventType.LOGOUT,
                    outcome = AuditOutcome.SUCCESS,
                    reasonCode = reasonCode,
                    sessionId = session.sessionId,
                    role = session.role,
                    hospitalId = session.hospitalId,
                    deviceReference = session.deviceReference,
                )
            }
            runCatching { sessionStore.clearSession() }
            runCatching { clearExternalAuth() }
            runCatching { auth.signOut() }
        }
    }

    override suspend fun recordAuthAudit(
        actorUid: String,
        identifierForMasking: String,
        eventType: PlatformAuditEventType,
        outcome: AuditOutcome,
        reasonCode: String,
        sessionId: String?,
        role: UserRole?,
        hospitalId: String?,
        deviceReference: String?,
    ) {
        if (actorUid.isBlank()) return
        val logId = IdGenerator.newOperationId("aud")
        val path = FirestorePaths.platformAuditLogDoc(logId)
        val payload = buildMap<String, Any> {
            put("actorUid", actorUid)
            put("actorIdentifierMasked", SecuritySanitizer.maskIdentifier(identifierForMasking).ifBlank { "user" })
            put("eventType", eventType.name)
            put("outcome", outcome.name)
            put("reasonCode", reasonCode.take(80).ifBlank { "AUTH_EVENT" })
            if (!sessionId.isNullOrBlank()) put("sessionId", sessionId.take(128))
            if (role != null) put("role", role.name)
            if (!hospitalId.isNullOrBlank()) put("hospitalId", hospitalId.take(128))
            if (!deviceReference.isNullOrBlank()) put("deviceReference", deviceReference.take(64))
            put("clientOperationId", IdGenerator.newOperationId("op"))
            put("createdAt", FieldValue.serverTimestamp())
        }
        runCatching { db.document(path).set(payload).await() }
            .onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, OperationType.CREATE, path)
            }
    }

    private suspend fun applyEligibilityAndPersistSession(
        session: UnifiedAuthSession,
        snapshot: AuthMeSnapshot,
        serverNow: Long,
        refreshToken: String?,
    ): UnifiedLoginOutcome {
        return when (val eligibility = AuthSecurityPolicy.evaluateAccountEligibility(snapshot, serverNow)) {
            is LoginEligibilityDecision.Allowed -> {
                sessionStore.saveSession(session, refreshToken)
                if (session.role == UserRole.SUPER_ADMIN) {
                    writeSuperAdminSessionDoc(session)
                }
                recordAuthAudit(
                    actorUid = session.uid,
                    identifierForMasking = session.normalizedUserId,
                    eventType = PlatformAuditEventType.LOGIN_SUCCESS,
                    outcome = AuditOutcome.SUCCESS,
                    reasonCode = "UNIFIED_LOGIN_VERIFIED",
                    sessionId = session.sessionId,
                    role = session.role,
                    hospitalId = session.hospitalId,
                    deviceReference = session.deviceReference,
                )
                UnifiedLoginOutcome.Authorized(session)
            }
            is LoginEligibilityDecision.PasswordChangeRequired -> {
                sessionStore.saveSession(session.copy(mustChangePassword = true), refreshToken)
                UnifiedLoginOutcome.PasswordChangeRequired(session.copy(mustChangePassword = true))
            }
            is LoginEligibilityDecision.SubscriptionBlocked -> {
                sessionStore.saveSession(session, refreshToken)
                UnifiedLoginOutcome.SubscriptionBlocked(session, eligibility.decision)
            }
            is LoginEligibilityDecision.Denied -> {
                recordAuthAudit(
                    actorUid = session.uid,
                    identifierForMasking = session.normalizedUserId,
                    eventType = PlatformAuditEventType.UNAUTHORIZED_ACCESS,
                    outcome = AuditOutcome.DENIED,
                    reasonCode = eligibility.code.name,
                    sessionId = session.sessionId,
                    role = session.role,
                    hospitalId = session.hospitalId,
                    deviceReference = session.deviceReference,
                )
                runCatching { auth.signOut() }
                UnifiedLoginOutcome.Rejected(eligibility.code, eligibility.reason)
            }
        }
    }

    private suspend fun verifyTrustedAccountSnapshot(
        uid: String,
        idToken: String,
        sessionId: String,
        fallbackNormalizedUserId: String,
        fallbackRole: UserRole,
        fallbackHospitalId: String?,
        fallbackHospitalName: String?,
        fallbackEmployeeId: String?,
        fallbackMustChangePassword: Boolean,
    ): AuthMeSnapshot {
        // 1. Prefer authoritative GET /v1/auth/me from trusted backend
        if (authApi.isConfigured() && idToken.isNotBlank()) {
            val remote = authApi.fetchCurrentAccount(idToken, sessionId).getOrNull()
            if (remote != null) return remote
        }

        // 2. Fallback verification from server-governed Firestore documents (never trusts client role)
        val superDoc = runCatching {
            db.document(FirestorePaths.superAdminDoc(uid)).get(Source.SERVER).await()
        }.getOrNull()
        if (superDoc != null && superDoc.exists() && superDoc.getBoolean("active") == true) {
            return AuthMeSnapshot(
                uid = uid,
                normalizedUserId = fallbackNormalizedUserId,
                displayName = "Super Admin",
                role = UserRole.SUPER_ADMIN,
                accountStatus = AuthAccountStatus.ACTIVE,
                mustChangePassword = fallbackMustChangePassword,
            )
        }

        val userDoc = runCatching {
            db.document(FirestorePaths.userDoc(uid)).get(Source.SERVER).await()
        }.getOrNull()
        val role = userDoc?.getString("role")?.let { UserRole.fromRaw(it) } ?: fallbackRole
        val active = userDoc?.getBoolean("active") ?: true
        val hospitalId = userDoc?.getString("hospitalId")?.takeIf { it.isNotBlank() } ?: fallbackHospitalId
        val employeeId = userDoc?.getString("employeeId")?.takeIf { it.isNotBlank() } ?: fallbackEmployeeId

        val hospitalSnap = if (!hospitalId.isNullOrBlank()) {
            runCatching { db.document(FirestorePaths.hospitalDoc(hospitalId)).get(Source.SERVER).await() }.getOrNull()
        } else null

        val empSnap = if (role == UserRole.EMPLOYEE && !hospitalId.isNullOrBlank() && !employeeId.isNullOrBlank()) {
            runCatching {
                db.document("${FirestorePaths.employees(hospitalId)}/$employeeId").get(Source.SERVER).await()
            }.getOrNull()
        } else null

        return AuthMeSnapshot(
            uid = uid,
            normalizedUserId = fallbackNormalizedUserId,
            displayName = userDoc?.getString("displayName").orEmpty().ifBlank { "MedStaff User" },
            role = role,
            accountStatus = if (active) AuthAccountStatus.ACTIVE else AuthAccountStatus.INACTIVE,
            hospitalId = hospitalId,
            hospitalName = hospitalSnap?.getString("name") ?: fallbackHospitalName,
            hospitalStatus = hospitalSnap?.getString("status")?.let { HospitalStatus.fromRaw(it) },
            subscriptionStatus = hospitalSnap?.getString("subscriptionStatus")?.let { SubscriptionStatus.fromRaw(it) },
            subscriptionExpiryAtEpochMs = hospitalSnap?.getTimestamp("subscriptionExpiryAt")?.toDate()?.time,
            subscriptionCancelEffectiveAtEpochMs = hospitalSnap?.getTimestamp("subscriptionCancelEffectiveAt")?.toDate()?.time,
            employeeId = employeeId,
            employmentStatus = empSnap?.getString("employmentStatus")?.let { EmploymentStatus.fromRaw(it) },
            mustChangePassword = fallbackMustChangePassword,
        )
    }

    private suspend fun writeSuperAdminSessionDoc(session: UnifiedAuthSession) {
        val path = FirestorePaths.superAdminSessionDoc(session.sessionId)
        val payload = mapOf(
            "uid" to session.uid,
            "authMethod" to session.authMethod.name,
            "revoked" to false,
            "createdAt" to FieldValue.serverTimestamp(),
            "expiresAt" to Timestamp(Date(session.expiresAtEpochMs)),
            "lastValidatedAt" to FieldValue.serverTimestamp(),
        )
        runCatching { db.document(path).set(payload).await() }
    }
}
