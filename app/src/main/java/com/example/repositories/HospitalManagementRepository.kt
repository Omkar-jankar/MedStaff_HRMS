package com.example.repositories

import com.example.data.remote.FirestorePaths
import com.example.data.remote.HospitalAdminProvisionApi
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.models.AdminAccountStatus
import com.example.models.AdminProvisionResult
import com.example.models.AuditLog
import com.example.models.AuditOutcome
import com.example.models.Hospital
import com.example.models.HospitalAdminIndexRecord
import com.example.models.HospitalAdminInput
import com.example.models.HospitalRegistrationInput
import com.example.models.HospitalStatus
import com.example.models.PlatformAuditEventType
import com.example.utils.HospitalIdGenerator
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

interface HospitalManagementRepository {
    fun observeHospitals(): Flow<List<Hospital>>
    fun observeHospital(hospitalId: String): Flow<Hospital?>
    fun observeHospitalAuditLogs(hospitalId: String, limitCount: Long = 30): Flow<List<AuditLog>>
    fun isAdminBackendConfigured(): Boolean

    suspend fun registerHospital(
        input: HospitalRegistrationInput,
        actorLabel: String,
    ): Result<Hospital>

    suspend fun updateHospital(
        hospitalId: String,
        input: HospitalRegistrationInput,
        actorLabel: String,
    ): Result<Unit>

    suspend fun updateHospitalStatus(
        hospitalId: String,
        newStatus: HospitalStatus,
        actorLabel: String,
    ): Result<Unit>

    suspend fun fetchHospitalAdminIndex(hospitalId: String): Result<HospitalAdminIndexRecord?>

    suspend fun createInitialHospitalAdmin(
        input: HospitalAdminInput,
        actorLabel: String,
    ): Result<Pair<AdminAccountStatus, String>>

    suspend fun setHospitalAdminActive(
        hospitalId: String,
        active: Boolean,
        actorLabel: String,
    ): Result<Unit>

    suspend fun requestHospitalAdminReset(
        hospitalId: String,
        actorLabel: String,
    ): Result<String>
}

class FirebaseHospitalManagementRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val adminProvisionApi: HospitalAdminProvisionApi,
    private val authRepository: SuperAdminAuthRepository,
) : HospitalManagementRepository {

    override fun isAdminBackendConfigured(): Boolean = adminProvisionApi.isConfigured()

    private suspend fun requireVerifiedSuperAdminUid(): String {
        val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw SecurityException("Authenticated Super Admin session required.")
        val doc = db.document(FirestorePaths.superAdminDoc(uid)).get(Source.SERVER).await()
        if (!doc.exists() || doc.getBoolean("active") != true) {
            throw SecurityException("Super Admin authorization revalidation failed.")
        }
        return uid
    }

    override fun observeHospitals(): Flow<List<Hospital>> =
        db.collection(FirestorePaths.HOSPITALS)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(Hospital::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser != null) {
                    handleFirestoreError(fsErr ?: error, OperationType.LIST, FirestorePaths.HOSPITALS)
                }
                throw error
            }

    override fun observeHospital(hospitalId: String): Flow<Hospital?> =
        db.document(FirestorePaths.hospitalDoc(hospitalId))
            .snapshots()
            .map { snap ->
                if (snap.exists()) {
                    snap.toObject(Hospital::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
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
                    handleFirestoreError(fsErr ?: error, OperationType.GET, FirestorePaths.hospitalDoc(hospitalId))
                }
                throw error
            }

    override fun observeHospitalAuditLogs(hospitalId: String, limitCount: Long): Flow<List<AuditLog>> =
        db.collection(FirestorePaths.auditLogs(hospitalId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(limitCount)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(AuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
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

    override suspend fun registerHospital(
        input: HospitalRegistrationInput,
        actorLabel: String,
    ): Result<Hospital> {
        val hospitalId = input.hospitalId.trim()
        val path = FirestorePaths.hospitalDoc(hospitalId)
        return try {
            val uid = requireVerifiedSuperAdminUid()
            require(IdGenerator.isSafeFirestoreId(hospitalId)) { "Invalid Hospital ID format." }
            val regNumber = input.registrationNumber.trim()
            require(regNumber.length >= 2) { "Hospital registration number is required." }
            val regKey = HospitalIdGenerator.normalizeIndexKey(regNumber)
            require(regKey.isNotEmpty()) { "Invalid registration number." }

            val hospitalRef = db.document(path)
            val regIndexRef = db.document(FirestorePaths.hospitalRegIndexDoc(regKey))
            val isActive = input.status == HospitalStatus.ACTIVE

            val hospitalData = buildMap<String, Any> {
                put("hospitalCode", hospitalId)
                put("name", input.name.trim())
                put("registrationNumber", regNumber)
                put("hospitalType", input.hospitalType.name)
                put("email", input.email.trim().lowercase())
                put("officialMobile", input.officialMobile.trim())
                put("address", input.address.trim())
                put("city", input.city.trim())
                put("district", input.district.trim())
                put("state", input.state.trim())
                put("pinCode", input.pinCode.trim())
                input.logoUri?.takeIf { it.isNotBlank() }?.let { put("logoUri", it.take(512)) }
                put("contactPerson", input.contactPerson.trim())
                put("registrationDateIso", input.registrationDateIso.trim())
                put("status", input.status.name)
                put("timezone", "Asia/Kolkata")
                put("active", isActive)
                put("adminUids", emptyList<String>())
                put("mustChangePasswordOnFirstLogin", true)
                put("createdByUid", uid)
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }

            val regIndexData = mapOf(
                "hospitalId" to hospitalId,
                "registrationNumber" to regNumber,
                "createdByUid" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
            )

            db.runTransaction { tx ->
                val existingHospital = tx.get(hospitalRef)
                if (existingHospital.exists()) {
                    throw IllegalStateException("Hospital ID $hospitalId already exists. Please regenerate.")
                }
                val existingReg = tx.get(regIndexRef)
                if (existingReg.exists()) {
                    throw IllegalStateException("A hospital with registration number '$regNumber' is already registered.")
                }
                tx.set(hospitalRef, hospitalData)
                tx.set(regIndexRef, regIndexData)
                null
            }.await()

            recordHospitalAuditLog(
                hospitalId = hospitalId,
                actorUid = uid,
                action = "HOSPITAL_REGISTERED",
                entityType = "Hospital",
                entityId = hospitalId,
                summary = "Registered hospital ${input.name.trim()} (${input.status.name})",
            )
            authRepository.recordAuditEvent(
                actorUid = uid,
                identifierForMasking = actorLabel,
                eventType = PlatformAuditEventType.HOSPITAL_CREATED,
                outcome = AuditOutcome.SUCCESS,
                reasonCode = "HOSPITAL_$hospitalId",
            )

            Result.success(
                Hospital(
                    id = hospitalId,
                    hospitalCode = hospitalId,
                    name = input.name.trim(),
                    registrationNumber = regNumber,
                    hospitalType = input.hospitalType.name,
                    email = input.email.trim().lowercase(),
                    officialMobile = input.officialMobile.trim(),
                    address = input.address.trim(),
                    city = input.city.trim(),
                    district = input.district.trim(),
                    state = input.state.trim(),
                    pinCode = input.pinCode.trim(),
                    logoUri = input.logoUri,
                    contactPerson = input.contactPerson.trim(),
                    registrationDateIso = input.registrationDateIso.trim(),
                    status = input.status.name,
                    active = isActive,
                    createdByUid = uid,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun updateHospital(
        hospitalId: String,
        input: HospitalRegistrationInput,
        actorLabel: String,
    ): Result<Unit> {
        val path = FirestorePaths.hospitalDoc(hospitalId)
        return try {
            val uid = requireVerifiedSuperAdminUid()
            val updates = buildMap<String, Any?> {
                put("name", input.name.trim())
                put("registrationNumber", input.registrationNumber.trim())
                put("hospitalType", input.hospitalType.name)
                put("email", input.email.trim().lowercase())
                put("officialMobile", input.officialMobile.trim())
                put("address", input.address.trim())
                put("city", input.city.trim())
                put("district", input.district.trim())
                put("state", input.state.trim())
                put("pinCode", input.pinCode.trim())
                put("logoUri", input.logoUri?.takeIf { it.isNotBlank() }?.take(512))
                put("contactPerson", input.contactPerson.trim())
                put("registrationDateIso", input.registrationDateIso.trim())
                put("status", input.status.name)
                put("active", input.status == HospitalStatus.ACTIVE)
                put("updatedAt", FieldValue.serverTimestamp())
            }
            db.document(path).update(updates).await()
            recordHospitalAuditLog(
                hospitalId = hospitalId,
                actorUid = uid,
                action = "HOSPITAL_UPDATED",
                entityType = "Hospital",
                entityId = hospitalId,
                summary = "Updated hospital details for ${input.name.trim()}",
            )
            authRepository.recordAuditEvent(
                actorUid = uid,
                identifierForMasking = actorLabel,
                eventType = PlatformAuditEventType.HOSPITAL_UPDATED,
                outcome = AuditOutcome.SUCCESS,
                reasonCode = "HOSPITAL_EDIT_$hospitalId",
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun updateHospitalStatus(
        hospitalId: String,
        newStatus: HospitalStatus,
        actorLabel: String,
    ): Result<Unit> {
        val path = FirestorePaths.hospitalDoc(hospitalId)
        return try {
            val uid = requireVerifiedSuperAdminUid()
            val activeFlag = newStatus == HospitalStatus.ACTIVE
            db.document(path).update(
                mapOf(
                    "status" to newStatus.name,
                    "active" to activeFlag,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()

            // Revoke/disable backend sessions if hospital becomes inactive or suspended
            val adminDoc = db.document(FirestorePaths.hospitalAdminIndexDoc(hospitalId)).get().await()
            val adminUid = adminDoc.getString("adminUid")
            if (!activeFlag && !adminUid.isNullOrBlank()) {
                val idToken = auth.currentUser?.getIdToken(false)?.await()?.token.orEmpty()
                if (idToken.isNotBlank()) {
                    adminProvisionApi.updateHospitalAdminStatus(
                        idToken = idToken,
                        hospitalId = hospitalId,
                        adminUid = adminUid,
                        active = false,
                        reason = "HOSPITAL_${newStatus.name}",
                    )
                }
            }

            val platformEvent = when (newStatus) {
                HospitalStatus.ACTIVE -> PlatformAuditEventType.HOSPITAL_ACTIVATED
                HospitalStatus.INACTIVE -> PlatformAuditEventType.HOSPITAL_DEACTIVATED
                HospitalStatus.SUSPENDED -> PlatformAuditEventType.HOSPITAL_SUSPENDED
            }
            recordHospitalAuditLog(
                hospitalId = hospitalId,
                actorUid = uid,
                action = platformEvent.name,
                entityType = "Hospital",
                entityId = hospitalId,
                summary = "Changed hospital status to ${newStatus.name}",
            )
            authRepository.recordAuditEvent(
                actorUid = uid,
                identifierForMasking = actorLabel,
                eventType = platformEvent,
                outcome = AuditOutcome.SUCCESS,
                reasonCode = "STATUS_${newStatus.name}_$hospitalId",
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun fetchHospitalAdminIndex(hospitalId: String): Result<HospitalAdminIndexRecord?> = try {
        requireVerifiedSuperAdminUid()
        val snap = db.document(FirestorePaths.hospitalAdminIndexDoc(hospitalId)).get().await()
        val record = if (snap.exists()) {
            snap.toObject(HospitalAdminIndexRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } else {
            null
        }
        Result.success(record)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.GET, FirestorePaths.hospitalAdminIndexDoc(hospitalId))
        Result.failure(e)
    }

    override suspend fun createInitialHospitalAdmin(
        input: HospitalAdminInput,
        actorLabel: String,
    ): Result<Pair<AdminAccountStatus, String>> {
        val hospitalId = input.hospitalId.trim()
        val cleanEmail = input.email.trim().lowercase()
        val cleanUserId = input.userId.trim()
        val userIdKey = HospitalIdGenerator.normalizeIndexKey(cleanUserId)
        val emailKey = HospitalIdGenerator.normalizeIndexKey(cleanEmail)
        val adminIndexPath = FirestorePaths.hospitalAdminIndexDoc(hospitalId)

        return try {
            val uid = requireVerifiedSuperAdminUid()
            require(IdGenerator.isSafeFirestoreId(hospitalId)) { "Invalid Hospital ID." }
            require(userIdKey.isNotEmpty() && emailKey.isNotEmpty()) { "Valid User ID and Email are required." }

            // Pre-flight duplicate checks across uniqueness indexes
            if (db.document(adminIndexPath).get(Source.SERVER).await().exists()) {
                return Result.failure(IllegalStateException("This hospital already has an initial Hospital Admin account."))
            }
            if (db.document(FirestorePaths.adminUserIdIndexDoc(userIdKey)).get(Source.SERVER).await().exists()) {
                return Result.failure(IllegalStateException("Admin User ID '$cleanUserId' is already in use."))
            }
            if (db.document(FirestorePaths.adminEmailIndexDoc(emailKey)).get(Source.SERVER).await().exists()) {
                return Result.failure(IllegalStateException("Admin email '$cleanEmail' is already assigned to another hospital."))
            }

            // Never store plaintext passwords in Firestore — send strictly over HTTPS to trusted backend if configured.
            val idToken = auth.currentUser?.getIdToken(false)?.await()?.token.orEmpty()
            val provisionResult = adminProvisionApi.provisionHospitalAdmin(idToken, input)
            val (adminUid, finalStatus, message) = when (provisionResult) {
                is AdminProvisionResult.Provisioned ->
                    Triple(provisionResult.adminUid, provisionResult.status, provisionResult.message)
                is AdminProvisionResult.BackendNotConfigured ->
                    Triple(null, AdminAccountStatus.PENDING_BACKEND, provisionResult.message)
                is AdminProvisionResult.Duplicate ->
                    return Result.failure(IllegalStateException(provisionResult.message))
                is AdminProvisionResult.Error ->
                    return Result.failure(IllegalStateException(provisionResult.message))
            }

            val hospitalRef = db.document(FirestorePaths.hospitalDoc(hospitalId))
            val adminIndexRef = db.document(adminIndexPath)
            val userIdIndexRef = db.document(FirestorePaths.adminUserIdIndexDoc(userIdKey))
            val emailIndexRef = db.document(FirestorePaths.adminEmailIndexDoc(emailKey))

            val indexData = buildMap<String, Any> {
                put("hospitalId", hospitalId)
                put("adminUserId", cleanUserId)
                put("adminEmailLower", cleanEmail)
                put("adminFullName", input.fullName.trim())
                put("adminMobile", input.mobile.trim())
                if (!adminUid.isNullOrBlank()) put("adminUid", adminUid)
                put("active", true)
                put("status", finalStatus.name)
                put("mustChangePasswordOnFirstLogin", true)
                put("createdByUid", uid)
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }

            db.runTransaction { tx ->
                if (tx.get(adminIndexRef).exists()) {
                    throw IllegalStateException("Initial Hospital Admin already exists for this hospital.")
                }
                if (tx.get(userIdIndexRef).exists()) {
                    throw IllegalStateException("Admin User ID already exists.")
                }
                if (tx.get(emailIndexRef).exists()) {
                    throw IllegalStateException("Admin Email already exists.")
                }
                val hospitalSnap = tx.get(hospitalRef)
                if (!hospitalSnap.exists()) {
                    throw IllegalStateException("Hospital $hospitalId does not exist.")
                }
                tx.set(adminIndexRef, indexData)
                tx.set(
                    userIdIndexRef,
                    mapOf(
                        "userId" to cleanUserId,
                        "hospitalId" to hospitalId,
                        "adminEmailLower" to cleanEmail,
                        "createdByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
                tx.set(
                    emailIndexRef,
                    mapOf(
                        "emailLower" to cleanEmail,
                        "hospitalId" to hospitalId,
                        "adminUserId" to cleanUserId,
                        "createdByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
                val hospitalUpdates = buildMap<String, Any> {
                    put("primaryAdminUserId", cleanUserId)
                    put("primaryAdminName", input.fullName.trim())
                    put("primaryAdminEmail", cleanEmail)
                    put("primaryAdminMobile", input.mobile.trim())
                    put("primaryAdminStatus", finalStatus.name)
                    put("mustChangePasswordOnFirstLogin", true)
                    if (!adminUid.isNullOrBlank()) {
                        put("primaryAdminUid", adminUid)
                        put("adminUids", listOf(adminUid))
                    }
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                tx.update(hospitalRef, hospitalUpdates)
                null
            }.await()

            recordHospitalAuditLog(
                hospitalId = hospitalId,
                actorUid = uid,
                action = "HOSPITAL_ADMIN_CREATED",
                entityType = "HospitalAdmin",
                entityId = cleanUserId,
                summary = "Assigned initial Hospital Admin $cleanUserId (${finalStatus.name}); password change enforced on first login.",
            )
            authRepository.recordAuditEvent(
                actorUid = uid,
                identifierForMasking = actorLabel,
                eventType = PlatformAuditEventType.HOSPITAL_ADMIN_CREATED,
                outcome = AuditOutcome.SUCCESS,
                reasonCode = "ADMIN_${finalStatus.name}_$hospitalId",
            )
            Result.success(finalStatus to message)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, adminIndexPath)
            Result.failure(e)
        }
    }

    override suspend fun setHospitalAdminActive(
        hospitalId: String,
        active: Boolean,
        actorLabel: String,
    ): Result<Unit> {
        val indexPath = FirestorePaths.hospitalAdminIndexDoc(hospitalId)
        return try {
            val uid = requireVerifiedSuperAdminUid()
            val indexSnap = db.document(indexPath).get().await()
            if (!indexSnap.exists()) {
                return Result.failure(IllegalStateException("No initial Hospital Admin exists for this hospital."))
            }
            val adminUid = indexSnap.getString("adminUid")
            val newStatus = if (active) {
                if (adminUid.isNullOrBlank()) AdminAccountStatus.PENDING_BACKEND else AdminAccountStatus.ACTIVE
            } else {
                AdminAccountStatus.INACTIVE
            }

            if (!adminUid.isNullOrBlank()) {
                val idToken = auth.currentUser?.getIdToken(false)?.await()?.token.orEmpty()
                if (idToken.isNotBlank()) {
                    adminProvisionApi.updateHospitalAdminStatus(
                        idToken = idToken,
                        hospitalId = hospitalId,
                        adminUid = adminUid,
                        active = active,
                        reason = if (active) "SUPER_ADMIN_ACTIVATED" else "SUPER_ADMIN_DEACTIVATED",
                    )
                }
            }

            db.runBatch { batch ->
                batch.update(
                    db.document(indexPath),
                    mapOf(
                        "active" to active,
                        "status" to newStatus.name,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                batch.update(
                    db.document(FirestorePaths.hospitalDoc(hospitalId)),
                    mapOf(
                        "primaryAdminStatus" to newStatus.name,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()

            val event = if (active) {
                PlatformAuditEventType.HOSPITAL_ADMIN_ACTIVATED
            } else {
                PlatformAuditEventType.HOSPITAL_ADMIN_DEACTIVATED
            }
            recordHospitalAuditLog(
                hospitalId = hospitalId,
                actorUid = uid,
                action = event.name,
                entityType = "HospitalAdmin",
                entityId = indexSnap.getString("adminUserId") ?: hospitalId,
                summary = "Hospital Admin status set to ${newStatus.name}",
            )
            authRepository.recordAuditEvent(
                actorUid = uid,
                identifierForMasking = actorLabel,
                eventType = event,
                outcome = AuditOutcome.SUCCESS,
                reasonCode = "ADMIN_${newStatus.name}_$hospitalId",
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, indexPath)
            Result.failure(e)
        }
    }

    override suspend fun requestHospitalAdminReset(
        hospitalId: String,
        actorLabel: String,
    ): Result<String> {
        val indexPath = FirestorePaths.hospitalAdminIndexDoc(hospitalId)
        return try {
            val uid = requireVerifiedSuperAdminUid()
            val indexSnap = db.document(indexPath).get().await()
            if (!indexSnap.exists()) {
                return Result.failure(IllegalStateException("No Hospital Admin account assigned to reset."))
            }
            val adminUid = indexSnap.getString("adminUid").orEmpty()
            val email = indexSnap.getString("adminEmailLower").orEmpty()
            val idToken = auth.currentUser?.getIdToken(false)?.await()?.token.orEmpty()
            val msg = adminProvisionApi.requestHospitalAdminReset(idToken, hospitalId, adminUid, email)
                .getOrElse { return Result.failure(it) }

            db.runBatch { batch ->
                batch.update(
                    db.document(indexPath),
                    mapOf(
                        "status" to AdminAccountStatus.RESET_REQUIRED.name,
                        "mustChangePasswordOnFirstLogin" to true,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                batch.update(
                    db.document(FirestorePaths.hospitalDoc(hospitalId)),
                    mapOf(
                        "primaryAdminStatus" to AdminAccountStatus.RESET_REQUIRED.name,
                        "mustChangePasswordOnFirstLogin" to true,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()

            recordHospitalAuditLog(
                hospitalId = hospitalId,
                actorUid = uid,
                action = "HOSPITAL_ADMIN_RESET_REQUESTED",
                entityType = "HospitalAdmin",
                entityId = indexSnap.getString("adminUserId") ?: hospitalId,
                summary = "Triggered secure password reset and enforced password change on next login.",
            )
            authRepository.recordAuditEvent(
                actorUid = uid,
                identifierForMasking = actorLabel,
                eventType = PlatformAuditEventType.HOSPITAL_ADMIN_RESET_REQUESTED,
                outcome = AuditOutcome.SUCCESS,
                reasonCode = "ADMIN_RESET_$hospitalId",
            )
            Result.success(msg)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, indexPath)
            Result.failure(e)
        }
    }

    private suspend fun recordHospitalAuditLog(
        hospitalId: String,
        actorUid: String,
        action: String,
        entityType: String,
        entityId: String,
        summary: String,
    ) {
        val logId = IdGenerator.newOperationId("hlog")
        val path = "${FirestorePaths.auditLogs(hospitalId)}/$logId"
        val payload = mapOf(
            "hospitalId" to hospitalId,
            "actorUid" to actorUid,
            "action" to action.take(80),
            "entityType" to entityType.take(60),
            "entityId" to entityId.take(128).ifBlank { hospitalId },
            "summary" to summary.take(400),
            "clientOperationId" to IdGenerator.newOperationId("op"),
            "createdAt" to FieldValue.serverTimestamp(),
        )
        runCatching {
            db.document(path).set(payload).await()
        }.onFailure { err ->
            if (err is CancellationException) throw err
            handleFirestoreError(err, OperationType.CREATE, path)
        }
    }
}
