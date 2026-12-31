package com.example.repositories

import com.example.data.remote.FirestorePaths
import com.example.data.remote.HrAccountProvisionApi
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.domain.usecase.AuthSecurityPolicy
import com.example.domain.usecase.HrAccountPolicy
import com.example.models.AuditLog
import com.example.models.CreateHrAccountInput
import com.example.models.Employee
import com.example.models.HospitalAdminDashboardStats
import com.example.models.HrAccount
import com.example.models.HrAccountStatus
import com.example.models.HrCredentialHandoff
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import com.example.models.HrProvisionResult
import com.example.models.UpdateHrAccountInput
import com.example.models.UserRole
import com.example.utils.IdGenerator
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

sealed interface HrCreateOutcome {
    data class Provisioned(
        val hrAccount: HrAccount?,
        val handoff: HrCredentialHandoff?,
        val message: String,
    ) : HrCreateOutcome

    data class PendingBackend(
        val hrId: String,
        val hrUserId: String,
        val message: String,
    ) : HrCreateOutcome
}

interface HrManagementRepository {
    fun isHrBackendConfigured(): Boolean
    fun observeHrAccounts(hospitalId: String, limitCount: Long = 25): Flow<List<HrAccount>>
    fun observeHrAccount(hospitalId: String, hrId: String): Flow<HrAccount?>
    fun observeHrActivityLogs(hospitalId: String, hrId: String? = null, limitCount: Long = 40): Flow<List<AuditLog>>
    suspend fun fetchDashboardStats(hospitalId: String): Result<HospitalAdminDashboardStats>

    suspend fun createHrAccount(
        input: CreateHrAccountInput,
        actorRole: UserRole,
        actorHospitalId: String?,
        actorLabel: String,
    ): Result<HrCreateOutcome>

    suspend fun updateHrAccount(
        hospitalId: String,
        hrId: String,
        input: UpdateHrAccountInput,
        actorRole: UserRole,
        actorHospitalId: String?,
        actorLabel: String,
    ): Result<Unit>

    suspend fun setHrAccountActive(
        hospitalId: String,
        hrId: String,
        active: Boolean,
        reason: String,
        actorRole: UserRole,
        actorHospitalId: String?,
        actorLabel: String,
    ): Result<Unit>

    suspend fun updateHrPermissions(
        hospitalId: String,
        hrId: String,
        updatedPermissions: HrPermissions,
        actorRole: UserRole,
        actorHospitalId: String?,
        actorLabel: String,
    ): Result<Unit>

    suspend fun requestHrPasswordReset(
        hospitalId: String,
        hrId: String,
        actorRole: UserRole,
        actorHospitalId: String?,
        actorLabel: String,
    ): Result<String>

    suspend fun assertHrOperationalPermission(
        hospitalId: String,
        permission: HrPermissionKey,
    ): Result<Unit>
}

/**
 * Multi-tenant HR management repository enforcing:
 * - Strict Hospital Admin-only HR creation, edits, status toggles, and permission control.
 * - Cross-role global uniqueness indexes for User ID, normalized Indian mobile, and email.
 * - Zero client-side password creation or plaintext storage when backend is NOT_CONFIGURED.
 * - Immutable append-only audit logs under `/hospitals/{hospitalId}/auditLogs`.
 */
class FirebaseHrManagementRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val hrProvisionApi: HrAccountProvisionApi,
) : HrManagementRepository {

    override fun isHrBackendConfigured(): Boolean = hrProvisionApi.isConfigured()

    private suspend fun fetchVerifiedCallerContext(): Triple<String, UserRole, String?> {
        val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw SecurityException("Authenticated session required.")
        val userDoc = db.document(FirestorePaths.userDoc(uid)).get(Source.SERVER).await()
        if (!userDoc.exists() || userDoc.getBoolean("active") != true) {
            throw SecurityException("Active user account required.")
        }
        val role = UserRole.fromRaw(userDoc.getString("role"))
        val hospitalId = userDoc.getString("hospitalId")?.trim()?.takeIf { it.isNotEmpty() }
        return Triple(uid, role, hospitalId)
    }

    private suspend fun requireHospitalAdminFor(targetHospitalId: String): String {
        val (uid, role, callerHospitalId) = fetchVerifiedCallerContext()
        if (!HrAccountPolicy.canManageHrAccount(role, callerHospitalId, targetHospitalId)) {
            recordUnauthorizedHrAttempt(
                actorUid = uid,
                actorRole = role,
                targetHospitalId = targetHospitalId,
                targetHrId = null,
                summary = "Denied HR management attempt by $role (caller hospital=${callerHospitalId ?: "none"})",
            )
            throw SecurityException("Only the Hospital Admin of this hospital can manage HR accounts.")
        }
        return uid
    }

    private suspend fun recordHospitalAudit(
        hospitalId: String,
        actorUid: String,
        action: String,
        entityId: String,
        summary: String,
    ) {
        val logId = IdGenerator.newOperationId("aud")
        val data = hashMapOf<String, Any>(
            "hospitalId" to hospitalId,
            "actorUid" to actorUid,
            "action" to action.take(80),
            "entityType" to "HR_ACCOUNT",
            "entityId" to entityId.take(128),
            "summary" to summary.take(300),
            "clientOperationId" to IdGenerator.newOperationId("hr_audit"),
            "createdAt" to FieldValue.serverTimestamp(),
        )
        runCatching {
            db.document("${FirestorePaths.auditLogs(hospitalId)}/$logId").set(data).await()
        }
    }

    private suspend fun recordUnauthorizedHrAttempt(
        actorUid: String,
        actorRole: UserRole,
        targetHospitalId: String,
        targetHrId: String?,
        summary: String,
    ) {
        val logId = IdGenerator.newOperationId("aud")
        val data = buildMap<String, Any> {
            put("actorUid", actorUid)
            put("actorIdentifierMasked", actorUid.take(4) + "***")
            put("eventType", "UNAUTHORIZED_ACCESS")
            put("outcome", "DENIED")
            put("reasonCode", "UNAUTHORIZED_HR_ACTION")
            put("role", actorRole.name)
            if (targetHospitalId.isNotBlank()) put("hospitalId", targetHospitalId)
            put("clientOperationId", IdGenerator.newOperationId("hr_deny"))
            put("createdAt", FieldValue.serverTimestamp())
        }
        runCatching {
            db.document(FirestorePaths.platformAuditLogDoc(logId)).set(data).await()
        }
        if (targetHospitalId.isNotBlank() && targetHrId != null) {
            recordHospitalAudit(targetHospitalId, actorUid, "UNAUTHORIZED_HR_ACTION", targetHrId, summary)
        }
    }

    override fun observeHrAccounts(hospitalId: String, limitCount: Long): Flow<List<HrAccount>> =
        db.collection(FirestorePaths.hrAccounts(hospitalId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(limitCount.coerceIn(1L, 200L))
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(HrAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser != null) {
                    handleFirestoreError(fsErr ?: error, OperationType.LIST, FirestorePaths.hrAccounts(hospitalId))
                }
                throw error
            }

    override fun observeHrAccount(hospitalId: String, hrId: String): Flow<HrAccount?> =
        db.document(FirestorePaths.hrAccountDoc(hospitalId, hrId))
            .snapshots()
            .map { snap ->
                if (snap.exists()) {
                    snap.toObject(HrAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else {
                    null
                }
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser != null) {
                    handleFirestoreError(fsErr ?: error, OperationType.GET, FirestorePaths.hrAccountDoc(hospitalId, hrId))
                }
                throw error
            }

    override fun observeHrActivityLogs(
        hospitalId: String,
        hrId: String?,
        limitCount: Long,
    ): Flow<List<AuditLog>> =
        db.collection(FirestorePaths.auditLogs(hospitalId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(limitCount.coerceIn(1L, 100L))
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(AuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .filter { log ->
                        log.entityType == "HR_ACCOUNT" &&
                            (hrId.isNullOrBlank() || log.entityId == hrId)
                    }
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser != null) {
                    handleFirestoreError(fsErr ?: error, OperationType.LIST, FirestorePaths.auditLogs(hospitalId))
                }
                throw error
            }

    override suspend fun fetchDashboardStats(hospitalId: String): Result<HospitalAdminDashboardStats> = try {
        val (_, role, callerHospitalId) = fetchVerifiedCallerContext()
        if (!HrAccountPolicy.canManageHrAccount(role, callerHospitalId, hospitalId)) {
            throw SecurityException("Hospital Admin access required for dashboard metrics.")
        }

        val empSnap = db.collection(FirestorePaths.employees(hospitalId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .get()
            .await()
        val recentEmployees = empSnap.documents
            .take(5)
            .mapNotNull { it.toObject(Employee::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }

        val hrSnap = db.collection(FirestorePaths.hrAccounts(hospitalId)).get().await()
        var activeHr = 0
        var inactiveHr = 0
        var pendingHr = 0
        for (doc in hrSnap.documents) {
            when (HrAccountStatus.fromRaw(doc.getString("status"))) {
                HrAccountStatus.ACTIVE -> if (doc.getBoolean("active") == true) activeHr++ else inactiveHr++
                HrAccountStatus.INACTIVE -> inactiveHr++
                HrAccountStatus.PENDING_BACKEND -> pendingHr++
                HrAccountStatus.RESET_REQUIRED -> inactiveHr++
            }
        }

        val auditSnap = db.collection(FirestorePaths.auditLogs(hospitalId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(25L)
            .get()
            .await()
        val recentHrLogs = auditSnap.documents
            .mapNotNull { it.toObject(AuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .filter { it.entityType == "HR_ACCOUNT" || it.action.startsWith("HR_") }
            .take(8)

        Result.success(
            HospitalAdminDashboardStats(
                totalEmployees = empSnap.size(),
                totalHrAccounts = hrSnap.size(),
                activeHrAccounts = activeHr,
                inactiveHrAccounts = inactiveHr,
                pendingBackendHrAccounts = pendingHr,
                recentlyAddedEmployees = recentEmployees,
                recentHrActivities = recentHrLogs,
            ),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.LIST, FirestorePaths.hrAccounts(hospitalId))
        Result.failure(e)
    }

    override suspend fun createHrAccount(
        input: CreateHrAccountInput,
        actorRole: UserRole,
        actorHospitalId: String?,
        actorLabel: String,
    ): Result<HrCreateOutcome> = try {
        val hospitalId = input.hospitalId.trim()
        // Immediate local RBAC defense-in-depth before any remote call
        if (!HrAccountPolicy.canCreateHrAccount(actorRole, actorHospitalId, hospitalId)) {
            throw SecurityException("Only the Hospital Admin of this hospital can create HR accounts.")
        }
        val uid = requireHospitalAdminFor(hospitalId)

        val validation = HrAccountPolicy.validateCreateInput(input)
        if (!validation.isValid) {
            val firstError = listOfNotNull(
                validation.fullNameError,
                validation.mobileError,
                validation.emailError,
                validation.joiningDateError,
                validation.userIdError,
            ).firstOrNull() ?: "Invalid HR account details."
            throw IllegalArgumentException(firstError)
        }

        val userIdKey = HrAccountPolicy.userIdIndexKey(validation.normalizedUserId)
        val mobileKey = HrAccountPolicy.mobileIndexKey(validation.normalizedMobile)
        val emailKey = HrAccountPolicy.emailIndexKey(validation.normalizedEmail)

        // Check existing Phase 3 Hospital Admin uniqueness indexes too
        val adminUidDup = runCatching { db.document(FirestorePaths.adminUserIdIndexDoc(userIdKey)).get().await().exists() }.getOrDefault(false)
        if (adminUidDup) {
            throw IllegalStateException("This User ID is already in use by another platform account.")
        }
        val adminEmailDup = runCatching { db.document(FirestorePaths.adminEmailIndexDoc(emailKey)).get().await().exists() }.getOrDefault(false)
        if (adminEmailDup) {
            throw IllegalStateException("This email address is already registered to another platform account.")
        }

        // If trusted backend is configured, delegate provisioning & SecureRandom password creation to server
        if (hrProvisionApi.isConfigured()) {
            val idToken = auth.currentUser?.getIdToken(false)?.await()?.token.orEmpty()
            when (val res = hrProvisionApi.createHrAccount(idToken, input, validation.normalizedMobile, validation.normalizedEmail)) {
                is HrProvisionResult.Provisioned -> {
                    val handoff = res.temporaryPassword?.takeIf { it.isNotBlank() }?.let { pwd ->
                        HrCredentialHandoff(
                            hospitalId = hospitalId,
                            hrId = res.hrId,
                            hrUserId = res.hrUserId,
                            fullName = input.fullName.trim(),
                            temporaryPassword = pwd,
                            mustChangePassword = true,
                        )
                    }
                    recordHospitalAudit(
                        hospitalId = hospitalId,
                        actorUid = uid,
                        action = "HR_ACCOUNT_CREATED",
                        entityId = res.hrId,
                        summary = "Created HR ${res.hrUserId} (${actorLabel}) via trusted backend; perms=${input.permissions.enabledCount()}",
                    )
                    val loaded = runCatching {
                        db.document(FirestorePaths.hrAccountDoc(hospitalId, res.hrId)).get().await()
                            .toObject(HrAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    }.getOrNull()
                    return Result.success(HrCreateOutcome.Provisioned(loaded, handoff, res.message))
                }
                is HrProvisionResult.Duplicate -> throw IllegalStateException(res.message)
                is HrProvisionResult.Forbidden -> throw SecurityException(res.message)
                is HrProvisionResult.Error -> throw IllegalStateException(res.message)
                is HrProvisionResult.BackendNotConfigured -> Unit // fall through to honest PENDING_BACKEND path
            }
        }

        // Backend NOT_CONFIGURED: NEVER generate a fake password client-side.
        // Atomically reserve uniqueness locks + persist HR record as PENDING_BACKEND (active=false, authUid=null).
        val hrId = IdGenerator.newOperationId("hr").take(64)
        val hrRef = db.document(FirestorePaths.hrAccountDoc(hospitalId, hrId))
        val userIdIdxRef = db.document(FirestorePaths.globalUserIdIndexDoc(userIdKey))
        val mobileIdxRef = db.document(FirestorePaths.globalMobileIndexDoc(mobileKey))
        val emailIdxRef = db.document(FirestorePaths.globalEmailIndexDoc(emailKey))

        val hrData = hashMapOf<String, Any?>(
            "hospitalId" to hospitalId,
            "hrUserId" to validation.normalizedUserId,
            "fullName" to input.fullName.trim(),
            "mobileNormalized" to validation.normalizedMobile,
            "mobileRaw" to input.mobile.trim().take(24),
            "emailLower" to validation.normalizedEmail,
            "department" to input.department.trim().take(100),
            "designation" to input.designation.trim().take(100),
            "joiningDateIso" to input.joiningDateIso.trim(),
            "status" to HrAccountStatus.PENDING_BACKEND.name,
            "active" to false,
            "authUid" to null,
            "mustChangePasswordOnFirstLogin" to true,
            "permissions" to input.permissions.toFirestoreMap(),
            "createdByUid" to uid,
            "updatedByUid" to uid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )

        db.runTransaction { tx ->
            if (tx.get(userIdIdxRef).exists()) {
                throw IllegalStateException("Duplicate HR User ID: ${validation.normalizedUserId} is already registered.")
            }
            if (tx.get(mobileIdxRef).exists()) {
                throw IllegalStateException("Duplicate mobile number: ${validation.normalizedMobile} is already registered across accounts.")
            }
            if (tx.get(emailIdxRef).exists()) {
                throw IllegalStateException("Duplicate email: ${validation.normalizedEmail} is already registered across accounts.")
            }

            tx.set(
                userIdIdxRef,
                mapOf(
                    "value" to validation.normalizedUserId,
                    "role" to UserRole.HR_MANAGER.name,
                    "hospitalId" to hospitalId,
                    "ownerId" to hrId,
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            tx.set(
                mobileIdxRef,
                mapOf(
                    "value" to validation.normalizedMobile,
                    "role" to UserRole.HR_MANAGER.name,
                    "hospitalId" to hospitalId,
                    "ownerId" to hrId,
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            tx.set(
                emailIdxRef,
                mapOf(
                    "value" to validation.normalizedEmail,
                    "role" to UserRole.HR_MANAGER.name,
                    "hospitalId" to hospitalId,
                    "ownerId" to hrId,
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            tx.set(hrRef, hrData)
        }.await()

        recordHospitalAudit(
            hospitalId = hospitalId,
            actorUid = uid,
            action = "HR_ACCOUNT_CREATED",
            entityId = hrId,
            summary = "Registered HR ${validation.normalizedUserId} as PENDING_BACKEND (actor=$actorLabel, perms=${input.permissions.enabledCount()}; no password created on client)",
        )

        Result.success(
            HrCreateOutcome.PendingBackend(
                hrId = hrId,
                hrUserId = validation.normalizedUserId,
                message = "HR record saved as PENDING_BACKEND. No password was generated or stored on device. Configure AUTH_BACKEND_BASE_URL to activate login credentials.",
            ),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, FirestorePaths.hrAccounts(input.hospitalId))
        Result.failure(e)
    }

    override suspend fun updateHrAccount(
        hospitalId: String,
        hrId: String,
        input: UpdateHrAccountInput,
        actorRole: UserRole,
        actorHospitalId: String?,
        actorLabel: String,
    ): Result<Unit> = try {
        if (!HrAccountPolicy.canManageHrAccount(actorRole, actorHospitalId, hospitalId)) {
            throw SecurityException("Only the Hospital Admin of this hospital can edit HR accounts.")
        }
        val uid = requireHospitalAdminFor(hospitalId)
        val validation = HrAccountPolicy.validateUpdateInput(input)
        if (!validation.isValid) {
            val firstError = listOfNotNull(
                validation.fullNameError,
                validation.mobileError,
                validation.emailError,
                validation.joiningDateError,
            ).firstOrNull() ?: "Invalid HR details."
            throw IllegalArgumentException(firstError)
        }

        if (hrProvisionApi.isConfigured()) {
            val idToken = auth.currentUser?.getIdToken(false)?.await()?.token.orEmpty()
            val res = hrProvisionApi.updateHrAccount(
                idToken, hospitalId, hrId, input, validation.normalizedMobile, validation.normalizedEmail,
            )
            if (res is HrProvisionResult.Duplicate) throw IllegalStateException(res.message)
            if (res is HrProvisionResult.Forbidden) throw SecurityException(res.message)
            if (res is HrProvisionResult.Error) throw IllegalStateException(res.message)
        }

        val hrRef = db.document(FirestorePaths.hrAccountDoc(hospitalId, hrId))
        val newMobileKey = HrAccountPolicy.mobileIndexKey(validation.normalizedMobile)
        val newEmailKey = HrAccountPolicy.emailIndexKey(validation.normalizedEmail)

        db.runTransaction { tx ->
            val snap = tx.get(hrRef)
            if (!snap.exists()) throw IllegalStateException("HR account not found.")
            val oldMobile = snap.getString("mobileNormalized").orEmpty()
            val oldEmail = snap.getString("emailLower").orEmpty()

            if (oldMobile != validation.normalizedMobile) {
                val mRef = db.document(FirestorePaths.globalMobileIndexDoc(newMobileKey))
                if (tx.get(mRef).exists()) {
                    throw IllegalStateException("Duplicate mobile number: ${validation.normalizedMobile} is already in use.")
                }
                tx.set(
                    mRef,
                    mapOf(
                        "value" to validation.normalizedMobile,
                        "role" to UserRole.HR_MANAGER.name,
                        "hospitalId" to hospitalId,
                        "ownerId" to hrId,
                        "createdByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
            if (oldEmail != validation.normalizedEmail) {
                val eRef = db.document(FirestorePaths.globalEmailIndexDoc(newEmailKey))
                if (tx.get(eRef).exists()) {
                    throw IllegalStateException("Duplicate email: ${validation.normalizedEmail} is already in use.")
                }
                tx.set(
                    eRef,
                    mapOf(
                        "value" to validation.normalizedEmail,
                        "role" to UserRole.HR_MANAGER.name,
                        "hospitalId" to hospitalId,
                        "ownerId" to hrId,
                        "createdByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }

            tx.update(
                hrRef,
                mapOf(
                    "fullName" to input.fullName.trim(),
                    "mobileNormalized" to validation.normalizedMobile,
                    "mobileRaw" to input.mobile.trim().take(24),
                    "emailLower" to validation.normalizedEmail,
                    "department" to input.department.trim().take(100),
                    "designation" to input.designation.trim().take(100),
                    "joiningDateIso" to input.joiningDateIso.trim(),
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
        }.await()

        recordHospitalAudit(
            hospitalId = hospitalId,
            actorUid = uid,
            action = "HR_ACCOUNT_EDITED",
            entityId = hrId,
            summary = "Updated HR profile details ($actorLabel)",
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, FirestorePaths.hrAccountDoc(hospitalId, hrId))
        Result.failure(e)
    }

    override suspend fun setHrAccountActive(
        hospitalId: String,
        hrId: String,
        active: Boolean,
        reason: String,
        actorRole: UserRole,
        actorHospitalId: String?,
        actorLabel: String,
    ): Result<Unit> = try {
        if (!HrAccountPolicy.canManageHrAccount(actorRole, actorHospitalId, hospitalId)) {
            throw SecurityException("Only the Hospital Admin of this hospital can change HR status.")
        }
        val uid = requireHospitalAdminFor(hospitalId)
        val hrRef = db.document(FirestorePaths.hrAccountDoc(hospitalId, hrId))
        val snap = hrRef.get(Source.SERVER).await()
        if (!snap.exists()) throw IllegalStateException("HR account not found.")

        val authUid = snap.getString("authUid")
        if (active && authUid.isNullOrBlank()) {
            throw IllegalStateException("Cannot activate a PENDING_BACKEND HR account until AUTH_BACKEND_BASE_URL provisions login credentials.")
        }

        if (hrProvisionApi.isConfigured()) {
            val idToken = auth.currentUser?.getIdToken(false)?.await()?.token.orEmpty()
            hrProvisionApi.updateHrAccountStatus(idToken, hospitalId, hrId, active, reason).getOrThrow()
        }

        val newStatus = if (active) HrAccountStatus.ACTIVE.name else HrAccountStatus.INACTIVE.name
        hrRef.update(
            mapOf(
                "active" to active,
                "status" to newStatus,
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()

        recordHospitalAudit(
            hospitalId = hospitalId,
            actorUid = uid,
            action = if (active) "HR_ACCOUNT_ACTIVATED" else "HR_ACCOUNT_DEACTIVATED",
            entityId = hrId,
            summary = "${if (active) "Activated" else "Deactivated"} HR account ($actorLabel): ${reason.trim().ifEmpty { "status update" }}",
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, FirestorePaths.hrAccountDoc(hospitalId, hrId))
        Result.failure(e)
    }

    override suspend fun updateHrPermissions(
        hospitalId: String,
        hrId: String,
        updatedPermissions: HrPermissions,
        actorRole: UserRole,
        actorHospitalId: String?,
        actorLabel: String,
    ): Result<Unit> = try {
        if (!HrAccountPolicy.canModifyHrPermissions(actorRole, actorHospitalId, hospitalId)) {
            throw SecurityException("Only the Hospital Admin can modify HR permissions.")
        }
        val uid = requireHospitalAdminFor(hospitalId)
        val hrRef = db.document(FirestorePaths.hrAccountDoc(hospitalId, hrId))
        val snap = hrRef.get(Source.SERVER).await()
        if (!snap.exists()) throw IllegalStateException("HR account not found.")

        @Suppress("UNCHECKED_CAST")
        val oldMap = snap.get("permissions") as? Map<String, Boolean>
        val oldPerms = HrPermissions.fromMap(oldMap)
        val diffSummary = HrAccountPolicy.summarizePermissionChanges(oldPerms, updatedPermissions)

        if (hrProvisionApi.isConfigured()) {
            val idToken = auth.currentUser?.getIdToken(false)?.await()?.token.orEmpty()
            hrProvisionApi.updateHrPermissions(idToken, hospitalId, hrId, updatedPermissions).getOrThrow()
        }

        hrRef.update(
            mapOf(
                "permissions" to updatedPermissions.toFirestoreMap(),
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()

        recordHospitalAudit(
            hospitalId = hospitalId,
            actorUid = uid,
            action = "HR_PERMISSIONS_CHANGED",
            entityId = hrId,
            summary = "Updated HR permissions ($actorLabel): $diffSummary",
        )
        if (oldPerms.departmentMgmt != updatedPermissions.departmentMgmt) {
            recordHospitalAudit(
                hospitalId = hospitalId,
                actorUid = uid,
                action = "DEPARTMENT_PERMISSION_CHANGED",
                entityId = hrId,
                summary = "departmentMgmt changed to ${if (updatedPermissions.departmentMgmt) "ON" else "OFF"} for HR $hrId ($actorLabel)",
            )
        }
        if (oldPerms.designationMgmt != updatedPermissions.designationMgmt) {
            recordHospitalAudit(
                hospitalId = hospitalId,
                actorUid = uid,
                action = "DESIGNATION_PERMISSION_CHANGED",
                entityId = hrId,
                summary = "designationMgmt changed to ${if (updatedPermissions.designationMgmt) "ON" else "OFF"} for HR $hrId ($actorLabel)",
            )
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, FirestorePaths.hrAccountDoc(hospitalId, hrId))
        Result.failure(e)
    }

    override suspend fun requestHrPasswordReset(
        hospitalId: String,
        hrId: String,
        actorRole: UserRole,
        actorHospitalId: String?,
        actorLabel: String,
    ): Result<String> = try {
        if (!HrAccountPolicy.canManageHrAccount(actorRole, actorHospitalId, hospitalId)) {
            throw SecurityException("Only the Hospital Admin can request HR password resets.")
        }
        val uid = requireHospitalAdminFor(hospitalId)
        val hrSnap = db.document(FirestorePaths.hrAccountDoc(hospitalId, hrId)).get(Source.SERVER).await()
        if (!hrSnap.exists()) throw IllegalStateException("HR account not found.")
        val emailLower = hrSnap.getString("emailLower").orEmpty()

        recordHospitalAudit(
            hospitalId = hospitalId,
            actorUid = uid,
            action = "HR_PASSWORD_RESET_REQUESTED",
            entityId = hrId,
            summary = "Password reset requested by Hospital Admin ($actorLabel); backendConfigured=${hrProvisionApi.isConfigured()}",
        )

        if (!hrProvisionApi.isConfigured()) {
            return Result.success(
                "Reset request logged in immutable audit trail as PENDING_BACKEND. Configure AUTH_BACKEND_BASE_URL to dispatch secure resets.",
            )
        }
        val idToken = auth.currentUser?.getIdToken(false)?.await()?.token.orEmpty()
        hrProvisionApi.requestHrPasswordReset(idToken, hospitalId, hrId, emailLower)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, FirestorePaths.hrAccountDoc(hospitalId, hrId))
        Result.failure(e)
    }

    override suspend fun assertHrOperationalPermission(
        hospitalId: String,
        permission: HrPermissionKey,
    ): Result<Unit> = try {
        val (uid, role, callerHospitalId) = fetchVerifiedCallerContext()
        if (role == UserRole.HOSPITAL_ADMIN && callerHospitalId == hospitalId) {
            return Result.success(Unit)
        }
        if (role != UserRole.HR_MANAGER || callerHospitalId != hospitalId) {
            throw SecurityException("Access denied for permission ${permission.key} in hospital $hospitalId.")
        }
        val hrQuery = db.collection(FirestorePaths.hrAccounts(hospitalId))
            .whereEqualTo("authUid", uid)
            .limit(1)
            .get(Source.SERVER)
            .await()
        val hrDoc = hrQuery.documents.firstOrNull()
            ?: throw SecurityException("HR profile record not found for current account.")
        val active = hrDoc.getBoolean("active") == true &&
            HrAccountStatus.fromRaw(hrDoc.getString("status")) == HrAccountStatus.ACTIVE
        @Suppress("UNCHECKED_CAST")
        val perms = HrPermissions.fromMap(hrDoc.get("permissions") as? Map<String, Boolean>)
        if (!HrAccountPolicy.hasOperationalPermission(role, callerHospitalId, hospitalId, perms, permission, active)) {
            throw SecurityException("HR account does not have permission: ${permission.label}.")
        }
        Result.success(Unit)
    } catch (e: Exception) {
        Result.failure(e)
    }
}
