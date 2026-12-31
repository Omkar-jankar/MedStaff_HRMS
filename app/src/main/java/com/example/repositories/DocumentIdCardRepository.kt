package com.example.repositories

import com.example.data.remote.FirestorePaths
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.domain.usecase.DocumentIdCardPolicy
import com.example.models.CreateDocumentInput
import com.example.models.DocumentStorageStatus
import com.example.models.DocumentVerificationHistoryEntry
import com.example.models.DocumentVerificationStatus
import com.example.models.EmployeeDocument
import com.example.models.EmployeeIdCard
import com.example.models.Hospital
import com.example.models.HrAccountStatus
import com.example.models.HrPermissions
import com.example.models.UpdateDocumentInput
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

interface DocumentIdCardRepository {
    suspend fun fetchCallerCanManageDocuments(hospitalId: String): Result<Boolean>
    suspend fun fetchHospital(hospitalId: String): Result<Hospital?>
    suspend fun fetchDocumentsForHospital(hospitalId: String): Result<List<EmployeeDocument>>
    fun observeDocumentsForEmployee(hospitalId: String, employeeId: String): Flow<List<EmployeeDocument>>
    fun observeVerificationHistory(
        hospitalId: String,
        employeeId: String,
        documentId: String,
    ): Flow<List<DocumentVerificationHistoryEntry>>

    suspend fun createDocument(input: CreateDocumentInput, actorLabel: String): Result<EmployeeDocument>
    suspend fun updateDocument(
        hospitalId: String,
        employeeId: String,
        documentId: String,
        existing: EmployeeDocument,
        input: UpdateDocumentInput,
        actorLabel: String,
    ): Result<Unit>

    suspend fun reviewDocument(
        hospitalId: String,
        employeeId: String,
        document: EmployeeDocument,
        targetStatus: DocumentVerificationStatus,
        remarks: String,
        actorLabel: String,
    ): Result<Unit>

    fun observeIdCard(hospitalId: String, employeeId: String): Flow<EmployeeIdCard?>
    suspend fun generateOrRotateIdCard(
        hospitalId: String,
        employeeId: String,
        employeeUserId: String,
        employeeCode: String,
        validUntilIso: String?,
        actorLabel: String,
    ): Result<EmployeeIdCard>
}

class FirebaseDocumentIdCardRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val storageRepository: DocumentStorageRepository,
) : DocumentIdCardRepository {

    private data class CallerCtx(
        val uid: String,
        val role: UserRole,
        val hospitalId: String?,
        val hrActive: Boolean,
        val hrPermissions: HrPermissions,
    )

    private fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private suspend fun fetchCaller(targetHospitalId: String): CallerCtx {
        val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw SecurityException("Authenticated session required.")
        val userDoc = db.document(FirestorePaths.userDoc(uid)).get(Source.SERVER).await()
        if (!userDoc.exists() || userDoc.getBoolean("active") != true) {
            throw SecurityException("Active user account required.")
        }
        val role = UserRole.fromRaw(userDoc.getString("role"))
        val hospitalId = userDoc.getString("hospitalId")?.trim()?.takeIf { it.isNotEmpty() }
        if (role == UserRole.HR_MANAGER && hospitalId == targetHospitalId) {
            val hrSnap = db.collection(FirestorePaths.hrAccounts(targetHospitalId))
                .whereEqualTo("authUid", uid)
                .limit(1)
                .get(Source.SERVER)
                .await()
            val hrDoc = hrSnap.documents.firstOrNull()
            val active = hrDoc != null &&
                hrDoc.getBoolean("active") == true &&
                HrAccountStatus.fromRaw(hrDoc.getString("status")) == HrAccountStatus.ACTIVE
            @Suppress("UNCHECKED_CAST")
            val perms = HrPermissions.fromMap(hrDoc?.get("permissions") as? Map<String, Boolean>)
            return CallerCtx(uid, role, hospitalId, active, perms)
        }
        val adminPerms = if (role == UserRole.HOSPITAL_ADMIN && hospitalId == targetHospitalId) {
            HrPermissions(employeeDocumentMgmt = true)
        } else HrPermissions()
        return CallerCtx(uid, role, hospitalId, role == UserRole.HOSPITAL_ADMIN, adminPerms)
    }

    private suspend fun requireDocManager(targetHospitalId: String): CallerCtx {
        val ctx = fetchCaller(targetHospitalId)
        if (!DocumentIdCardPolicy.canManageDocuments(
                callerRole = ctx.role,
                callerHospitalId = ctx.hospitalId,
                targetHospitalId = targetHospitalId,
                hrPermissions = ctx.hrPermissions,
                hrAccountActive = ctx.hrActive,
            )
        ) {
            throw SecurityException("You do not have permission to manage employee documents in this hospital.")
        }
        return ctx
    }

    private suspend fun recordAudit(
        hospitalId: String,
        actorUid: String,
        actorRole: UserRole,
        action: String,
        entityType: String,
        entityId: String,
        summary: String,
    ) {
        val logId = IdGenerator.newOperationId("aud")
        val cleanSummary = DocumentIdCardPolicy.sanitizeForAudit("[$actorRole] $summary")
        val payload = hashMapOf<String, Any>(
            "hospitalId" to hospitalId,
            "actorUid" to actorUid,
            "action" to action.take(80),
            "entityType" to entityType.take(40),
            "entityId" to entityId.take(128),
            "summary" to cleanSummary,
            "clientOperationId" to IdGenerator.newOperationId("doc_audit"),
            "createdAt" to FieldValue.serverTimestamp(),
        )
        runCatching {
            db.document("${FirestorePaths.auditLogs(hospitalId)}/$logId").set(payload).await()
        }
    }

    override suspend fun fetchCallerCanManageDocuments(hospitalId: String): Result<Boolean> = try {
        val ctx = fetchCaller(hospitalId)
        Result.success(
            DocumentIdCardPolicy.canManageDocuments(
                ctx.role, ctx.hospitalId, hospitalId, ctx.hrPermissions, ctx.hrActive,
            ),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    override suspend fun fetchHospital(hospitalId: String): Result<Hospital?> = try {
        val snap = db.document(FirestorePaths.hospitalDoc(hospitalId)).get(Source.SERVER).await()
        val hospital = if (snap.exists()) {
            snap.toObject(Hospital::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } else null
        Result.success(hospital)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    override suspend fun fetchDocumentsForHospital(hospitalId: String): Result<List<EmployeeDocument>> = try {
        requireDocManager(hospitalId)
        val empsSnap = db.collection(FirestorePaths.employees(hospitalId)).get(Source.SERVER).await()
        val allDocs = mutableListOf<EmployeeDocument>()
        for (empDoc in empsSnap.documents) {
            val docsSnap = runCatching {
                db.collection(FirestorePaths.employeeDocuments(hospitalId, empDoc.id)).get(Source.SERVER).await()
            }.getOrNull() ?: continue
            allDocs += docsSnap.toObjects(EmployeeDocument::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }
        Result.success(allDocs.sortedByDescending { it.updatedAt?.seconds ?: 0L })
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.LIST, FirestorePaths.employees(hospitalId))
        Result.failure(e)
    }

    override fun observeDocumentsForEmployee(hospitalId: String, employeeId: String): Flow<List<EmployeeDocument>> =
        db.collection(FirestorePaths.employeeDocuments(hospitalId, employeeId))
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap ->
                snap.toObjects(EmployeeDocument::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser != null) {
                    handleFirestoreError(fsErr ?: error, OperationType.LIST, FirestorePaths.employeeDocuments(hospitalId, employeeId))
                }
                throw error
            }

    override fun observeVerificationHistory(
        hospitalId: String,
        employeeId: String,
        documentId: String,
    ): Flow<List<DocumentVerificationHistoryEntry>> =
        db.collection(FirestorePaths.documentVerificationHistory(hospitalId, employeeId, documentId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap ->
                snap.toObjects(DocumentVerificationHistoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser != null) {
                    handleFirestoreError(fsErr ?: error, OperationType.LIST, FirestorePaths.documentVerificationHistory(hospitalId, employeeId, documentId))
                }
                throw error
            }

    override suspend fun createDocument(
        input: CreateDocumentInput,
        actorLabel: String,
    ): Result<EmployeeDocument> = try {
        val ctx = requireDocManager(input.hospitalId)
        val validation = DocumentIdCardPolicy.validateCreateInput(input)
        if (!validation.isValid) {
            val firstErr = listOfNotNull(
                validation.titleError,
                validation.documentNumberError,
                validation.issueDateError,
                validation.expiryDateError,
            ).firstOrNull() ?: "Invalid document metadata."
            throw IllegalArgumentException(firstErr)
        }
        val fileMeta = input.fileMetadata
        var storageStatus = DocumentStorageStatus.NONE
        val docId = IdGenerator.newOperationId("doc").take(64)
        if (fileMeta != null) {
            val fCheck = DocumentIdCardPolicy.validateFileSelection(fileMeta.fileName, fileMeta.mimeType, fileMeta.sizeBytes)
            if (!fCheck.isValid) throw IllegalArgumentException(fCheck.error ?: "Invalid file selection.")
            storageStatus = storageRepository.stageLocalDocument(docId, fileMeta)
        }

        val maskedNumber = DocumentIdCardPolicy.maskDocumentNumber(input.category, input.rawDocumentNumber)
        val uploadDate = todayIso()
        val payload = hashMapOf<String, Any?>(
            "hospitalId" to input.hospitalId,
            "employeeId" to input.employeeId,
            "employeeCode" to input.employeeCode,
            "employeeName" to input.employeeName.take(120),
            "employeeUserId" to input.employeeUserId.take(64),
            "category" to input.category.name,
            "title" to input.title.trim(),
            "maskedDocumentNumber" to maskedNumber,
            "issueDateIso" to input.issueDateIso.trim().ifBlank { null },
            "expiryDateIso" to input.expiryDateIso.trim().ifBlank { null },
            "uploadedDateIso" to uploadDate,
            "uploadedByUid" to ctx.uid,
            "uploadedByLabel" to actorLabel.take(80),
            "verificationStatus" to DocumentVerificationStatus.PENDING.name,
            "verificationRemarks" to null,
            "verifiedByUid" to null,
            "verifiedAt" to null,
            "storageStatus" to storageStatus.name,
            "fileName" to fileMeta?.fileName?.take(160),
            "fileExtension" to fileMeta?.extension?.take(10),
            "mimeType" to fileMeta?.mimeType?.take(80),
            "fileSizeBytes" to (fileMeta?.sizeBytes ?: 0L),
            "archived" to false,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        val docRef = db.document(FirestorePaths.employeeDocumentDoc(input.hospitalId, input.employeeId, docId))
        val histId = IdGenerator.newOperationId("dhst").take(64)
        val histRef = db.document("${FirestorePaths.documentVerificationHistory(input.hospitalId, input.employeeId, docId)}/$histId")
        val histPayload = hashMapOf<String, Any?>(
            "hospitalId" to input.hospitalId,
            "employeeId" to input.employeeId,
            "documentId" to docId,
            "previousStatus" to "NEW",
            "newStatus" to DocumentVerificationStatus.PENDING.name,
            "remarks" to "Document metadata created (${storageStatus.name})",
            "actorUid" to ctx.uid,
            "actorRole" to ctx.role.name,
            "actorLabel" to actorLabel.take(80),
            "createdAt" to FieldValue.serverTimestamp(),
        )

        db.runBatch { batch ->
            batch.set(docRef, payload)
            batch.set(histRef, histPayload)
        }.await()

        recordAudit(
            hospitalId = input.hospitalId,
            actorUid = ctx.uid,
            actorRole = ctx.role,
            action = "EMPLOYEE_DOCUMENT_CREATED",
            entityType = "DOCUMENT",
            entityId = docId,
            summary = "Added ${input.category.name} for employee ${input.employeeCode} (storage=${storageStatus.name})",
        )

        Result.success(
            EmployeeDocument(
                id = docId,
                hospitalId = input.hospitalId,
                employeeId = input.employeeId,
                employeeCode = input.employeeCode,
                employeeName = input.employeeName,
                employeeUserId = input.employeeUserId,
                category = input.category.name,
                title = input.title.trim(),
                maskedDocumentNumber = maskedNumber,
                issueDateIso = input.issueDateIso.trim().ifBlank { null },
                expiryDateIso = input.expiryDateIso.trim().ifBlank { null },
                uploadedDateIso = uploadDate,
                uploadedByUid = ctx.uid,
                uploadedByLabel = actorLabel,
                verificationStatus = DocumentVerificationStatus.PENDING.name,
                storageStatus = storageStatus.name,
                fileName = fileMeta?.fileName,
                fileExtension = fileMeta?.extension,
                mimeType = fileMeta?.mimeType,
                fileSizeBytes = fileMeta?.sizeBytes ?: 0L,
                archived = false,
            ),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, FirestorePaths.employeeDocuments(input.hospitalId, input.employeeId))
        Result.failure(e)
    }

    override suspend fun updateDocument(
        hospitalId: String,
        employeeId: String,
        documentId: String,
        existing: EmployeeDocument,
        input: UpdateDocumentInput,
        actorLabel: String,
    ): Result<Unit> = try {
        val ctx = requireDocManager(hospitalId)
        val validation = DocumentIdCardPolicy.validateDocumentInput(
            input.title, input.rawDocumentNumber, input.issueDateIso, input.expiryDateIso,
        )
        if (!validation.isValid) {
            val firstErr = listOfNotNull(
                validation.titleError,
                validation.documentNumberError,
                validation.issueDateError,
                validation.expiryDateError,
            ).firstOrNull() ?: "Invalid document metadata."
            throw IllegalArgumentException(firstErr)
        }
        val maskedNumber = if (input.rawDocumentNumber.isNotBlank()) {
            DocumentIdCardPolicy.maskDocumentNumber(input.category, input.rawDocumentNumber)
        } else if (input.keepExistingMaskedNumber) {
            existing.maskedDocumentNumber
        } else null

        val updates = mutableMapOf<String, Any?>(
            "category" to input.category.name,
            "title" to input.title.trim(),
            "maskedDocumentNumber" to maskedNumber,
            "issueDateIso" to input.issueDateIso.trim().ifBlank { null },
            "expiryDateIso" to input.expiryDateIso.trim().ifBlank { null },
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        val fileMeta = input.fileMetadata
        if (fileMeta != null) {
            val fCheck = DocumentIdCardPolicy.validateFileSelection(fileMeta.fileName, fileMeta.mimeType, fileMeta.sizeBytes)
            if (!fCheck.isValid) throw IllegalArgumentException(fCheck.error ?: "Invalid file selection.")
            val st = storageRepository.stageLocalDocument(documentId, fileMeta)
            updates["storageStatus"] = st.name
            updates["fileName"] = fileMeta.fileName.take(160)
            updates["fileExtension"] = fileMeta.extension.take(10)
            updates["mimeType"] = fileMeta.mimeType.take(80)
            updates["fileSizeBytes"] = fileMeta.sizeBytes
        }

        db.document(FirestorePaths.employeeDocumentDoc(hospitalId, employeeId, documentId))
            .update(updates)
            .await()

        recordAudit(
            hospitalId = hospitalId,
            actorUid = ctx.uid,
            actorRole = ctx.role,
            action = "EMPLOYEE_DOCUMENT_UPDATED",
            entityType = "DOCUMENT",
            entityId = documentId,
            summary = "Updated ${input.category.name} metadata for employee ${existing.employeeCode}",
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, FirestorePaths.employeeDocumentDoc(hospitalId, employeeId, documentId))
        Result.failure(e)
    }

    override suspend fun reviewDocument(
        hospitalId: String,
        employeeId: String,
        document: EmployeeDocument,
        targetStatus: DocumentVerificationStatus,
        remarks: String,
        actorLabel: String,
    ): Result<Unit> = try {
        val ctx = requireDocManager(hospitalId)
        val transition = DocumentIdCardPolicy.validateVerificationTransition(document, targetStatus, remarks, ctx.uid)
        if (!transition.isAllowed) {
            throw IllegalArgumentException(transition.error ?: "Status transition denied.")
        }

        val cleanRemarks = DocumentIdCardPolicy.sanitizeForAudit(remarks.trim())
        val docRef = db.document(FirestorePaths.employeeDocumentDoc(hospitalId, employeeId, document.id))
        val histId = IdGenerator.newOperationId("dhst").take(64)
        val histRef = db.document("${FirestorePaths.documentVerificationHistory(hospitalId, employeeId, document.id)}/$histId")

        val updates = hashMapOf<String, Any?>(
            "verificationStatus" to targetStatus.name,
            "verificationRemarks" to cleanRemarks.ifBlank { null },
            "verifiedByUid" to ctx.uid,
            "verifiedAt" to FieldValue.serverTimestamp(),
            "archived" to (targetStatus == DocumentVerificationStatus.ARCHIVED),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        val histPayload = hashMapOf<String, Any?>(
            "hospitalId" to hospitalId,
            "employeeId" to employeeId,
            "documentId" to document.id,
            "previousStatus" to document.verificationStatus,
            "newStatus" to targetStatus.name,
            "remarks" to cleanRemarks.ifBlank { null },
            "actorUid" to ctx.uid,
            "actorRole" to ctx.role.name,
            "actorLabel" to actorLabel.take(80),
            "createdAt" to FieldValue.serverTimestamp(),
        )

        db.runBatch { batch ->
            batch.update(docRef, updates)
            batch.set(histRef, histPayload)
        }.await()

        val auditAction = when (targetStatus) {
            DocumentVerificationStatus.VERIFIED -> "EMPLOYEE_DOCUMENT_VERIFIED"
            DocumentVerificationStatus.REJECTED -> "EMPLOYEE_DOCUMENT_REJECTED"
            DocumentVerificationStatus.ARCHIVED -> "EMPLOYEE_DOCUMENT_ARCHIVED"
            DocumentVerificationStatus.PENDING -> "EMPLOYEE_DOCUMENT_UPDATED"
        }
        recordAudit(
            hospitalId = hospitalId,
            actorUid = ctx.uid,
            actorRole = ctx.role,
            action = auditAction,
            entityType = "DOCUMENT",
            entityId = document.id,
            summary = "Marked ${document.category} as ${targetStatus.name} for employee ${document.employeeCode}",
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, FirestorePaths.employeeDocumentDoc(hospitalId, employeeId, document.id))
        Result.failure(e)
    }

    override fun observeIdCard(hospitalId: String, employeeId: String): Flow<EmployeeIdCard?> =
        db.document(FirestorePaths.employeeIdCardDoc(hospitalId, employeeId))
            .snapshots()
            .map { snap ->
                if (snap.exists()) {
                    snap.toObject(EmployeeIdCard::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else null
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser != null) {
                    handleFirestoreError(fsErr ?: error, OperationType.GET, FirestorePaths.employeeIdCardDoc(hospitalId, employeeId))
                }
                throw error
            }

    override suspend fun generateOrRotateIdCard(
        hospitalId: String,
        employeeId: String,
        employeeUserId: String,
        employeeCode: String,
        validUntilIso: String?,
        actorLabel: String,
    ): Result<EmployeeIdCard> = try {
        val ctx = requireDocManager(hospitalId)
        val ref = db.document(FirestorePaths.employeeIdCardDoc(hospitalId, employeeId))
        val existing = ref.get(Source.SERVER).await()
        val token = DocumentIdCardPolicy.generateOpaqueQrToken()
        val qrPayload = DocumentIdCardPolicy.buildQrPayload(token)
        val issuedDate = todayIso()

        val payload = hashMapOf<String, Any?>(
            "hospitalId" to hospitalId,
            "employeeId" to employeeId,
            "employeeUserId" to employeeUserId.take(64),
            "employeeCode" to employeeCode.take(32),
            "verificationToken" to token,
            "qrPayload" to qrPayload,
            "cardStatus" to "ACTIVE",
            "qrVerificationState" to "NOT_CONFIGURED",
            "issuedAtIso" to issuedDate,
            "validUntilIso" to validUntilIso?.trim()?.ifBlank { null },
            "issuedByUid" to ctx.uid,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (!existing.exists()) {
            payload["createdAt"] = FieldValue.serverTimestamp()
            ref.set(payload).await()
        } else {
            ref.update(payload).await()
        }

        val action = if (existing.exists()) "EMPLOYEE_ID_CARD_UPDATED" else "EMPLOYEE_ID_CARD_GENERATED"
        recordAudit(
            hospitalId = hospitalId,
            actorUid = ctx.uid,
            actorRole = ctx.role,
            action = action,
            entityType = "ID_CARD",
            entityId = employeeId,
            summary = "${if (existing.exists()) "Rotated" else "Generated"} opaque QR ID card for $employeeCode (verification=NOT_CONFIGURED)",
        )

        Result.success(
            EmployeeIdCard(
                id = "current",
                hospitalId = hospitalId,
                employeeId = employeeId,
                employeeUserId = employeeUserId,
                employeeCode = employeeCode,
                verificationToken = token,
                qrPayload = qrPayload,
                cardStatus = "ACTIVE",
                qrVerificationState = "NOT_CONFIGURED",
                issuedAtIso = issuedDate,
                validUntilIso = validUntilIso?.trim()?.ifBlank { null },
                issuedByUid = ctx.uid,
            ),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, FirestorePaths.employeeIdCardDoc(hospitalId, employeeId))
        Result.failure(e)
    }
}
