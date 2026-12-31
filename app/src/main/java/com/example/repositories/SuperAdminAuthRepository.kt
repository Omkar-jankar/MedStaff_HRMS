package com.example.repositories

import com.example.data.local.SuperAdminSessionStore
import com.example.data.remote.FirestorePaths
import com.example.data.remote.OperationType
import com.example.data.remote.SuperAdminAuthApi
import com.example.data.remote.handleFirestoreError
import com.example.models.AuditOutcome
import com.example.models.AuthMethod
import com.example.models.BootstrapStatus
import com.example.models.PlatformAuditEventType
import com.example.models.SuperAdminAuthResult
import com.example.models.SuperAdminSessionInfo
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

sealed interface SuperAdminLoginResult {
    data class Success(val session: SuperAdminSessionInfo) : SuperAdminLoginResult
    data class Unauthorized(val maskedIdentifier: String, val reason: String) : SuperAdminLoginResult
    data class Failed(val message: String, val attemptsRemaining: Int? = null) : SuperAdminLoginResult
    data class Locked(val message: String, val lockedUntilEpochMs: Long) : SuperAdminLoginResult
    data class Inactive(val message: String) : SuperAdminLoginResult
    data class BackendNotConfigured(val message: String) : SuperAdminLoginResult
}

interface SuperAdminAuthRepository {
    val rememberedUserId: Flow<Pair<Boolean, String>>
    val activeSession: Flow<SuperAdminSessionInfo?>
    val lockoutState: Flow<Pair<Int, Long>>

    fun isCredentialBackendConfigured(): Boolean
    suspend fun fetchBootstrapStatus(): BootstrapStatus
    suspend fun loginWithBackendCredentials(
        userId: String,
        password: String,
        rememberUserId: Boolean,
    ): SuperAdminLoginResult
    suspend fun completeGoogleSignInSession(
        uid: String,
        email: String?,
        displayName: String?,
    ): SuperAdminLoginResult
    suspend fun revalidateSession(session: SuperAdminSessionInfo): Boolean
    suspend fun recordAuditEvent(
        actorUid: String,
        identifierForMasking: String,
        eventType: PlatformAuditEventType,
        outcome: AuditOutcome,
        reasonCode: String,
        sessionId: String? = null,
    ): Result<Unit>
    suspend fun requestSecureRecovery(userId: String): Result<String>
    suspend fun logout(
        session: SuperAdminSessionInfo?,
        reasonCode: String = "USER_LOGOUT",
        clearAuthCallback: suspend () -> Unit,
    )
}

class FirebaseSuperAdminAuthRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val authApi: SuperAdminAuthApi,
    private val sessionStore: SuperAdminSessionStore,
) : SuperAdminAuthRepository {

    override val rememberedUserId: Flow<Pair<Boolean, String>> = sessionStore.rememberedUserId
    override val activeSession: Flow<SuperAdminSessionInfo?> = sessionStore.activeSession
    override val lockoutState: Flow<Pair<Int, Long>> = sessionStore.lockoutState

    override fun isCredentialBackendConfigured(): Boolean = authApi.isConfigured()

    override suspend fun fetchBootstrapStatus(): BootstrapStatus = authApi.fetchBootstrapStatus()

    override suspend fun loginWithBackendCredentials(
        userId: String,
        password: String,
        rememberUserId: Boolean,
    ): SuperAdminLoginResult {
        val cleanUserId = userId.trim()
        if (cleanUserId.isEmpty() || password.isEmpty()) {
            return SuperAdminLoginResult.Failed("User ID and password are required.")
        }

        // Persist ONLY User ID if requested — NEVER persist passwords.
        sessionStore.saveRememberedUserId(rememberUserId, cleanUserId)

        val now = System.currentTimeMillis()
        val backendResult = authApi.authenticateWithCredentials(cleanUserId, password)

        return when (backendResult) {
            is SuperAdminAuthResult.BackendNotConfigured ->
                SuperAdminLoginResult.BackendNotConfigured(backendResult.message)

            is SuperAdminAuthResult.InvalidCredentials -> {
                val (attempts, lockedUntil) = sessionStore.recordFailedAttempt(nowEpochMs = now)
                if (lockedUntil > now) {
                    SuperAdminLoginResult.Locked(
                        message = "Too many failed attempts. Sign-in temporarily locked.",
                        lockedUntilEpochMs = lockedUntil,
                    )
                } else {
                    val remaining = backendResult.attemptsRemaining
                        ?: (SuperAdminSessionStore.DEFAULT_MAX_FAILED_ATTEMPTS - attempts).coerceAtLeast(0)
                    SuperAdminLoginResult.Failed(backendResult.message, attemptsRemaining = remaining)
                }
            }

            is SuperAdminAuthResult.AccountInactive ->
                SuperAdminLoginResult.Inactive(backendResult.message)

            is SuperAdminAuthResult.AccountLocked -> {
                sessionStore.applyServerLockout(backendResult.retryAfterSeconds, now)
                val lockedUntil = now + (backendResult.retryAfterSeconds.coerceAtLeast(1L) * 1000L)
                SuperAdminLoginResult.Locked(backendResult.message, lockedUntil)
            }

            is SuperAdminAuthResult.Error ->
                SuperAdminLoginResult.Failed(backendResult.message)

            is SuperAdminAuthResult.Authenticated -> {
                try {
                    auth.signInWithCustomToken(backendResult.customToken).await()
                    val firebaseUid = auth.currentUser?.uid ?: backendResult.uid
                    val isVerified = verifySuperAdminMarker(firebaseUid)
                    if (!isVerified) {
                        recordAuditEvent(
                            actorUid = firebaseUid,
                            identifierForMasking = cleanUserId,
                            eventType = PlatformAuditEventType.UNAUTHORIZED_ACCESS,
                            outcome = AuditOutcome.DENIED,
                            reasonCode = "MISSING_ACTIVE_SUPER_ADMIN_ROLE",
                        )
                        auth.signOut()
                        return SuperAdminLoginResult.Unauthorized(
                            maskedIdentifier = SecuritySanitizer.maskIdentifier(cleanUserId),
                            reason = "Account is not authorized as the platform Super Admin.",
                        )
                    }
                    val ttlMs = backendResult.expiresInSeconds.coerceIn(60L, 86400L) * 1000L
                    val session = SuperAdminSessionInfo(
                        sessionId = backendResult.sessionId,
                        uid = firebaseUid,
                        displayLabel = backendResult.displayName.ifBlank { SecuritySanitizer.maskIdentifier(cleanUserId) },
                        authMethod = AuthMethod.TRUSTED_BACKEND,
                        issuedAtEpochMs = now,
                        expiresAtEpochMs = now + ttlMs,
                        lastValidatedAtEpochMs = now,
                    )
                    createFirestoreSession(session)
                    sessionStore.saveSession(session)
                    recordAuditEvent(
                        actorUid = firebaseUid,
                        identifierForMasking = cleanUserId,
                        eventType = PlatformAuditEventType.LOGIN_SUCCESS,
                        outcome = AuditOutcome.SUCCESS,
                        reasonCode = "TRUSTED_BACKEND_VERIFIED",
                        sessionId = session.sessionId,
                    )
                    recordAuditEvent(
                        actorUid = firebaseUid,
                        identifierForMasking = cleanUserId,
                        eventType = PlatformAuditEventType.SESSION_CREATED,
                        outcome = AuditOutcome.INFO,
                        reasonCode = "SESSION_TTL_${backendResult.expiresInSeconds}S",
                        sessionId = session.sessionId,
                    )
                    SuperAdminLoginResult.Success(session)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    SuperAdminLoginResult.Failed(e.localizedMessage ?: "Failed to establish Firebase session.")
                }
            }
        }
    }

    override suspend fun completeGoogleSignInSession(
        uid: String,
        email: String?,
        displayName: String?,
    ): SuperAdminLoginResult {
        val label = email ?: displayName ?: uid
        val isVerified = verifySuperAdminMarker(uid)
        if (!isVerified) {
            recordAuditEvent(
                actorUid = uid,
                identifierForMasking = label,
                eventType = PlatformAuditEventType.UNAUTHORIZED_ACCESS,
                outcome = AuditOutcome.DENIED,
                reasonCode = "GOOGLE_UID_NOT_SUPER_ADMIN",
            )
            return SuperAdminLoginResult.Unauthorized(
                maskedIdentifier = SecuritySanitizer.maskIdentifier(label),
                reason = "This Google account is not registered as the single platform Super Admin.",
            )
        }

        val now = System.currentTimeMillis()
        val sessionId = IdGenerator.newOperationId("sess")
        val session = SuperAdminSessionInfo(
            sessionId = sessionId,
            uid = uid,
            displayLabel = displayName?.takeIf { it.isNotBlank() } ?: SecuritySanitizer.maskIdentifier(email),
            authMethod = AuthMethod.GOOGLE_SIGN_IN,
            issuedAtEpochMs = now,
            expiresAtEpochMs = now + SuperAdminSessionStore.DEFAULT_SESSION_TTL_MS,
            lastValidatedAtEpochMs = now,
        )
        createFirestoreSession(session)
        sessionStore.saveSession(session)
        recordAuditEvent(
            actorUid = uid,
            identifierForMasking = label,
            eventType = PlatformAuditEventType.LOGIN_SUCCESS,
            outcome = AuditOutcome.SUCCESS,
            reasonCode = "GOOGLE_SIGN_IN_VERIFIED",
            sessionId = session.sessionId,
        )
        recordAuditEvent(
            actorUid = uid,
            identifierForMasking = label,
            eventType = PlatformAuditEventType.SESSION_CREATED,
            outcome = AuditOutcome.INFO,
            reasonCode = "SESSION_TTL_1800S",
            sessionId = session.sessionId,
        )
        return SuperAdminLoginResult.Success(session)
    }

    override suspend fun revalidateSession(session: SuperAdminSessionInfo): Boolean {
        val now = System.currentTimeMillis()
        if (session.isExpired(now)) {
            recordAuditEvent(
                actorUid = session.uid,
                identifierForMasking = session.displayLabel,
                eventType = PlatformAuditEventType.SESSION_EXPIRED,
                outcome = AuditOutcome.INFO,
                reasonCode = "TTL_EXPIRED",
                sessionId = session.sessionId,
            )
            sessionStore.clearSession()
            return false
        }
        val currentUid = auth.currentUser?.uid
        if (currentUid == null || currentUid != session.uid) {
            sessionStore.clearSession()
            return false
        }
        val stillActiveSuperAdmin = verifySuperAdminMarker(currentUid)
        if (!stillActiveSuperAdmin) {
            sessionStore.clearSession()
            return false
        }
        sessionStore.updateLastValidated(now)
        runCatching {
            db.document(FirestorePaths.superAdminSessionDoc(session.sessionId))
                .update(mapOf("lastValidatedAt" to FieldValue.serverTimestamp()))
                .await()
        }
        recordAuditEvent(
            actorUid = currentUid,
            identifierForMasking = session.displayLabel,
            eventType = PlatformAuditEventType.SESSION_REVALIDATED,
            outcome = AuditOutcome.SUCCESS,
            reasonCode = "SUPER_ADMIN_RECHECK_OK",
            sessionId = session.sessionId,
        )
        return true
    }

    override suspend fun recordAuditEvent(
        actorUid: String,
        identifierForMasking: String,
        eventType: PlatformAuditEventType,
        outcome: AuditOutcome,
        reasonCode: String,
        sessionId: String?,
    ): Result<Unit> {
        if (actorUid.isBlank()) return Result.success(Unit)
        val logId = IdGenerator.newOperationId("aud")
        val path = FirestorePaths.platformAuditLogDoc(logId)
        val payload = buildMap<String, Any> {
            put("actorUid", actorUid)
            put("actorIdentifierMasked", SecuritySanitizer.maskIdentifier(identifierForMasking).ifBlank { "user" })
            put("eventType", eventType.name)
            put("outcome", outcome.name)
            put("reasonCode", reasonCode.take(80).ifBlank { "EVENT" })
            if (!sessionId.isNullOrBlank()) {
                put("sessionId", sessionId.take(128))
            }
            put("clientOperationId", IdGenerator.newOperationId("op"))
            put("createdAt", FieldValue.serverTimestamp())
        }
        return try {
            db.document(path).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun requestSecureRecovery(userId: String): Result<String> =
        authApi.requestSecureRecovery(userId)

    override suspend fun logout(
        session: SuperAdminSessionInfo?,
        reasonCode: String,
        clearAuthCallback: suspend () -> Unit,
    ) {
        withContext(NonCancellable) {
            val activeUser = auth.currentUser
            if (activeUser != null && session != null) {
                runCatching {
                    val token = activeUser.getIdToken(false).await().token.orEmpty()
                    if (token.isNotBlank()) {
                        authApi.notifyLogout(token, session.sessionId)
                    }
                }
                runCatching {
                    db.document(FirestorePaths.superAdminSessionDoc(session.sessionId))
                        .update(
                            mapOf(
                                "revoked" to true,
                                "lastValidatedAt" to FieldValue.serverTimestamp(),
                            ),
                        ).await()
                }
                runCatching {
                    recordAuditEvent(
                        actorUid = activeUser.uid,
                        identifierForMasking = session.displayLabel,
                        eventType = PlatformAuditEventType.LOGOUT,
                        outcome = AuditOutcome.SUCCESS,
                        reasonCode = reasonCode,
                        sessionId = session.sessionId,
                    )
                }
            }
            runCatching { sessionStore.clearSession() }
            runCatching { clearAuthCallback() }
        }
    }

    private suspend fun verifySuperAdminMarker(uid: String): Boolean {
        val path = FirestorePaths.superAdminDoc(uid)
        return try {
            val doc = db.document(path).get(Source.SERVER).await()
            doc.exists() && doc.getBoolean("active") == true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            false
        }
    }

    private suspend fun createFirestoreSession(session: SuperAdminSessionInfo) {
        val path = FirestorePaths.superAdminSessionDoc(session.sessionId)
        val payload = mapOf(
            "uid" to session.uid,
            "authMethod" to session.authMethod.name,
            "revoked" to false,
            "createdAt" to FieldValue.serverTimestamp(),
            "expiresAt" to Timestamp(Date(session.expiresAtEpochMs)),
            "lastValidatedAt" to FieldValue.serverTimestamp(),
        )
        runCatching {
            db.document(path).set(payload).await()
        }.onFailure { err ->
            if (err is CancellationException) throw err
            handleFirestoreError(err, OperationType.CREATE, path)
        }
    }
}
