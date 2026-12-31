package com.example.repositories

import com.example.data.remote.FirestorePaths
import com.example.domain.usecase.SalarySlipFormatter
import com.example.models.PayrollEmployeeRecord
import com.example.models.PayrollRun
import com.example.models.PayrollWorkflowStatus
import com.example.models.SalarySlipAuditAction
import com.example.models.SalarySlipConfig
import com.example.models.SalarySlipConfigFormInput
import com.example.models.SalarySlipConstants
import com.example.models.SalarySlipHistoryEntry
import com.example.models.SalarySlipRecord
import com.example.models.SalarySlipVerificationToken
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.utils.IdGenerator
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.time.LocalDate

data class SalarySlipCallerAccess(
    val uid: String = "",
    val label: String = "",
    val isAdmin: Boolean = false,
    val canGenerateSlips: Boolean = false,
    val canViewSlips: Boolean = false,
    val canViewReports: Boolean = false,
    val canExportReports: Boolean = false,
    val canViewPaymentHistory: Boolean = false,
    val canUpdatePayments: Boolean = false,
) {
    fun hasAnyAdminSlipAccess(): Boolean =
        isAdmin || canGenerateSlips || canViewSlips || canViewReports || canExportReports || canViewPaymentHistory || canUpdatePayments
}

interface SalarySlipRepository {
    fun observeConfig(hospitalId: String): Flow<SalarySlipConfig>
    fun observeAllSlips(hospitalId: String): Flow<List<SalarySlipRecord>>
    fun observeMySlips(hospitalId: String, userId: String): Flow<List<SalarySlipRecord>>
    fun observeSlipHistory(hospitalId: String, slipId: String): Flow<List<SalarySlipHistoryEntry>>
    fun observeReportMetadata(hospitalId: String): Flow<List<com.example.models.PayrollReportMetadata>>

    suspend fun saveConfig(
        hospitalId: String,
        input: SalarySlipConfigFormInput,
        access: SalarySlipCallerAccess,
    ): Result<Unit>

    suspend fun issueOrRegenerateSlip(
        hospitalId: String,
        run: PayrollRun,
        record: PayrollEmployeeRecord,
        departmentName: String,
        designationName: String,
        config: SalarySlipConfig,
        issueNewVersion: Boolean,
        versionReason: String,
        adjustmentRefId: String?,
        pdfChecksumSha256: String,
        verificationToken: String?,
        access: SalarySlipCallerAccess,
    ): Result<SalarySlipRecord>

    suspend fun recordSlipEvent(
        hospitalId: String,
        slip: SalarySlipRecord,
        action: SalarySlipAuditAction,
        localFileName: String,
        checksumSha256: String,
        access: SalarySlipCallerAccess,
    ): Result<Unit>

    suspend fun logReportMetadata(
        hospitalId: String,
        reportType: String,
        periodCode: String,
        financialYear: String,
        filtersSummary: String,
        isOfficialFinalized: Boolean,
        rowCount: Int,
        exportFormat: String,
        checksumSha256: String,
        access: SalarySlipCallerAccess,
    ): Result<Unit>

    suspend fun updatePaymentStatus(
        hospitalId: String,
        record: PayrollEmployeeRecord,
        newStatus: PayrollWorkflowStatus,
        paidAmount: String,
        paidDateIso: String,
        remarks: String,
        access: SalarySlipCallerAccess,
    ): Result<Unit>

    suspend fun recordVerificationAttempt(
        hospitalId: String,
        slipId: String,
        slipNumber: String,
        access: SalarySlipCallerAccess,
    ): Result<Unit>
}

class FirebaseSalarySlipRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
) : SalarySlipRepository {

    private fun currentUid(): String = auth.currentUser?.uid.orEmpty()

    override fun observeConfig(hospitalId: String): Flow<SalarySlipConfig> = callbackFlow {
        val reg = db.document(FirestorePaths.salarySlipConfigDoc(hospitalId))
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.GET, FirestorePaths.salarySlipConfigDoc(hospitalId))
                    trySend(SalarySlipConfig(hospitalId = hospitalId))
                    return@addSnapshotListener
                }
                val cfg = snap?.toObject(SalarySlipConfig::class.java) ?: SalarySlipConfig(hospitalId = hospitalId)
                trySend(cfg)
            }
        awaitClose { reg.remove() }
    }

    override fun observeAllSlips(hospitalId: String): Flow<List<SalarySlipRecord>> = callbackFlow {
        val reg = db.collection(FirestorePaths.salarySlipRecords(hospitalId))
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .limit(200)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, FirestorePaths.salarySlipRecords(hospitalId))
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                trySend(snap?.toObjects(SalarySlipRecord::class.java).orEmpty())
            }
        awaitClose { reg.remove() }
    }

    override fun observeMySlips(hospitalId: String, userId: String): Flow<List<SalarySlipRecord>> = callbackFlow {
        val reg = db.collection(FirestorePaths.salarySlipRecords(hospitalId))
            .whereEqualTo("employeeUserId", userId)
            .limit(120)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, FirestorePaths.salarySlipRecords(hospitalId))
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val sorted = snap?.toObjects(SalarySlipRecord::class.java).orEmpty()
                    .sortedWith(compareByDescending<SalarySlipRecord> { it.periodCode }.thenByDescending { it.version })
                trySend(sorted)
            }
        awaitClose { reg.remove() }
    }

    override fun observeSlipHistory(hospitalId: String, slipId: String): Flow<List<SalarySlipHistoryEntry>> = callbackFlow {
        val reg = db.collection(FirestorePaths.salarySlipHistory(hospitalId, slipId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, FirestorePaths.salarySlipHistory(hospitalId, slipId))
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                trySend(snap?.toObjects(SalarySlipHistoryEntry::class.java).orEmpty())
            }
        awaitClose { reg.remove() }
    }

    override fun observeReportMetadata(hospitalId: String): Flow<List<com.example.models.PayrollReportMetadata>> = callbackFlow {
        val reg = db.collection(FirestorePaths.payrollReportMetadata(hospitalId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(40)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, FirestorePaths.payrollReportMetadata(hospitalId))
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                trySend(snap?.toObjects(com.example.models.PayrollReportMetadata::class.java).orEmpty())
            }
        awaitClose { reg.remove() }
    }

    override suspend fun saveConfig(
        hospitalId: String,
        input: SalarySlipConfigFormInput,
        access: SalarySlipCallerAccess,
    ): Result<Unit> = runCatching {
        require(access.isAdmin) { "Only Hospital Admin can modify salary slip configuration." }
        val uid = currentUid().ifBlank { access.uid }
        val prefix = SalarySlipFormatter.sanitizePrefix(input.numberingPrefix)
        val docRef = db.document(FirestorePaths.salarySlipConfigDoc(hospitalId))
        val existingSeq = try {
            docRef.get().await().getLong("nextSequenceNumber")?.toInt() ?: 1
        } catch (_: Exception) { 1 }
        val data = hashMapOf<String, Any>(
            "hospitalId" to hospitalId,
            "numberingPrefix" to prefix,
            "includePeriodInNumber" to input.includePeriodInNumber,
            "includeEmployeeCodeInNumber" to input.includeEmployeeCodeInNumber,
            "nextSequenceNumber" to existingSeq.coerceAtLeast(1),
            "enableVerificationQr" to input.enableVerificationQr,
            "showHospitalLogoIfAvailable" to input.showHospitalLogoIfAvailable,
            "showHospitalContact" to input.showHospitalContact,
            "showHospitalRegistration" to input.showHospitalRegistration,
            "confidentialityNotice" to input.confidentialityNotice.trim().ifBlank { SalarySlipConstants.DEFAULT_CONFIDENTIALITY_NOTICE }.take(400),
            "qrBackendStatus" to SalarySlipConstants.PUBLIC_QR_BACKEND_STATUS,
            "remoteStorageStatus" to SalarySlipConstants.REMOTE_PDF_STORAGE_STATUS,
            "updatedByUid" to uid,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        docRef.set(data).await()
        Unit
    }

    override suspend fun issueOrRegenerateSlip(
        hospitalId: String,
        run: PayrollRun,
        record: PayrollEmployeeRecord,
        departmentName: String,
        designationName: String,
        config: SalarySlipConfig,
        issueNewVersion: Boolean,
        versionReason: String,
        adjustmentRefId: String?,
        pdfChecksumSha256: String,
        verificationToken: String?,
        access: SalarySlipCallerAccess,
    ): Result<SalarySlipRecord> = runCatching {
        require(SalarySlipFormatter.isRunFinalizedForSlip(run) && SalarySlipFormatter.isRecordFinalizedForSlip(record)) {
            "Official salary slips can only be generated from finalized payroll records."
        }
        val uid = currentUid().ifBlank { access.uid }
        val isEmployeeSelf = record.employeeUserId == uid && uid.isNotBlank()
        require(access.isAdmin || access.canGenerateSlips || (isEmployeeSelf && !issueNewVersion)) {
            "You do not have permission to generate salary slips."
        }

        // Check existing slips for this employeePayrollId
        val existingSnap = db.collection(FirestorePaths.salarySlipRecords(hospitalId))
            .whereEqualTo("employeePayrollId", record.id)
            .get().await()
        val existingList = existingSnap.toObjects(SalarySlipRecord::class.java)
            .sortedByDescending { it.version }
        val latest = existingList.firstOrNull()

        // Regeneration of existing finalized slip preserves the same slip number & version
        if (latest != null && !issueNewVersion) {
            val histId = IdGenerator.newOperationId("sh")
            val batch = db.batch()
            batch.set(
                db.document(FirestorePaths.salarySlipHistoryDoc(hospitalId, latest.id, histId)),
                hashMapOf<String, Any>(
                    "hospitalId" to hospitalId,
                    "slipId" to latest.id,
                    "slipNumber" to latest.slipNumber,
                    "version" to latest.version,
                    "action" to SalarySlipAuditAction.SALARY_SLIP_REGENERATED.name,
                    "pdfChecksumSha256" to pdfChecksumSha256,
                    "storageStatus" to SalarySlipConstants.REMOTE_PDF_STORAGE_STATUS,
                    "note" to "Regenerated PDF from finalized snapshot (version preserved)",
                    "actorUid" to uid,
                    "actorLabel" to access.label.ifBlank { uid.take(8) },
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            writeAudit(batch, hospitalId, SalarySlipAuditAction.SALARY_SLIP_REGENERATED, latest.id, "Slip ${latest.slipNumber} v${latest.version} regenerated", uid, access.label)
            batch.commit().await()
            return@runCatching latest
        }

        // Explicit new version requires permission and optional adjustment ref / reason
        if (latest != null && issueNewVersion) {
            require(access.isAdmin || access.canGenerateSlips) {
                "Only Admin or authorized HR can issue a new salary slip version."
            }
            require(versionReason.trim().length >= 5) {
                "Please provide a clear reason (at least 5 characters) to issue a new version."
            }
        }

        val newVersion = (latest?.version ?: 0) + 1
        val slipId = IdGenerator.newOperationId("slip")
        val histId = IdGenerator.newOperationId("sh")
        val todayIso = LocalDate.now().toString()

        // Reserve collision-safe slip number via Firestore transaction
        val slipNumber = db.runTransaction { tx ->
            val cfgRef = db.document(FirestorePaths.salarySlipConfigDoc(hospitalId))
            val cfgSnap = tx.get(cfgRef)
            val seq = cfgSnap.getLong("nextSequenceNumber")?.toInt()?.coerceAtLeast(1) ?: config.nextSequenceNumber.coerceAtLeast(1)
            val candidate = SalarySlipFormatter.buildSlipNumber(
                config = config,
                periodCode = record.periodCode,
                employeeCode = record.employeeCode,
                sequence = seq,
                version = newVersion,
            )
            val lockKey = SalarySlipFormatter.slipNumberLockKey(candidate)
            val lockRef = db.document(FirestorePaths.salarySlipNumberLockDoc(hospitalId, lockKey))
            if (tx.get(lockRef).exists()) {
                throw IllegalStateException("Salary slip number collision detected ($candidate). Please retry.")
            }
            tx.set(
                lockRef,
                hashMapOf<String, Any>(
                    "hospitalId" to hospitalId,
                    "slipNumber" to candidate,
                    "slipId" to slipId,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            if (cfgSnap.exists()) {
                tx.update(cfgRef, mapOf("nextSequenceNumber" to (seq + 1), "updatedAt" to FieldValue.serverTimestamp()))
            } else {
                tx.set(
                    cfgRef,
                    hashMapOf<String, Any>(
                        "hospitalId" to hospitalId,
                        "numberingPrefix" to SalarySlipFormatter.sanitizePrefix(config.numberingPrefix),
                        "includePeriodInNumber" to config.includePeriodInNumber,
                        "includeEmployeeCodeInNumber" to config.includeEmployeeCodeInNumber,
                        "nextSequenceNumber" to (seq + 1),
                        "enableVerificationQr" to config.enableVerificationQr,
                        "showHospitalLogoIfAvailable" to config.showHospitalLogoIfAvailable,
                        "showHospitalContact" to config.showHospitalContact,
                        "showHospitalRegistration" to config.showHospitalRegistration,
                        "confidentialityNotice" to config.confidentialityNotice,
                        "qrBackendStatus" to SalarySlipConstants.PUBLIC_QR_BACKEND_STATUS,
                        "remoteStorageStatus" to SalarySlipConstants.REMOTE_PDF_STORAGE_STATUS,
                        "updatedByUid" to uid,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }

            // Mark previous version superseded (never overwrite or delete!)
            if (latest != null) {
                tx.update(
                    db.document(FirestorePaths.salarySlipRecordDoc(hospitalId, latest.id)),
                    mapOf("isLatestVersion" to false, "updatedAt" to FieldValue.serverTimestamp()),
                )
            }

            // Optional non-sensitive verification token doc (hashed; raw token NOT persisted in Firestore!)
            val tokenDocId = if (config.enableVerificationQr && !verificationToken.isNullOrBlank()) {
                val tid = IdGenerator.newOperationId("svt")
                val tokenHash = SalarySlipFormatter.computeSha256Hex(verificationToken.toByteArray(Charsets.UTF_8))
                tx.set(
                    db.document(FirestorePaths.salarySlipVerificationTokenDoc(hospitalId, tid)),
                    hashMapOf<String, Any>(
                        "hospitalId" to hospitalId,
                        "tokenHashSha256" to tokenHash,
                        "slipId" to slipId,
                        "slipNumber" to candidate,
                        "periodCode" to record.periodCode,
                        "version" to newVersion,
                        "verificationStatus" to SalarySlipConstants.PUBLIC_QR_BACKEND_STATUS,
                        "active" to true,
                        "createdByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
                tid
            } else null

            val slipMap = hashMapOf<String, Any?>(
                "hospitalId" to hospitalId,
                "payrollRunId" to run.id,
                "employeePayrollId" to record.id,
                "periodId" to record.periodId,
                "periodCode" to record.periodCode,
                "employeeId" to record.employeeId,
                "employeeUserId" to record.employeeUserId,
                "employeeCode" to record.employeeCode,
                "employeeName" to record.employeeName,
                "departmentId" to record.departmentId,
                "departmentName" to departmentName,
                "designationId" to record.designationId,
                "designationName" to designationName,
                "slipNumber" to candidate,
                "version" to newVersion,
                "isLatestVersion" to true,
                "previousSlipId" to latest?.id,
                "adjustmentRefId" to adjustmentRefId?.takeIf { it.isNotBlank() },
                "versionReason" to versionReason.trim().take(240),
                "currency" to record.currency.ifBlank { "INR" },
                "grossSalary" to record.grossSalary,
                "totalDeductions" to record.totalDeductions,
                "netSalary" to record.netSalary,
                "paymentStatus" to if (record.onHold) "ON_HOLD" else record.paymentStatus,
                "onHold" to record.onHold,
                "paidDateIso" to record.paidDateIso,
                "verificationTokenId" to tokenDocId,
                "qrEnabled" to (tokenDocId != null),
                "qrVerificationStatus" to SalarySlipConstants.PUBLIC_QR_BACKEND_STATUS,
                "pdfChecksumSha256" to pdfChecksumSha256,
                "pdfStorageStatus" to SalarySlipConstants.REMOTE_PDF_STORAGE_STATUS,
                "generatedDateIso" to todayIso,
                "generatedByUid" to uid,
                "generatedByLabel" to access.label.ifBlank { uid.take(8) },
                "downloadCount" to 0,
                "shareCount" to 0,
                "lastLocalFileName" to "",
                "generatedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            tx.set(db.document(FirestorePaths.salarySlipRecordDoc(hospitalId, slipId)), slipMap)

            val action = if (latest == null) SalarySlipAuditAction.SALARY_SLIP_GENERATED else SalarySlipAuditAction.SALARY_SLIP_VERSION_ISSUED
            tx.set(
                db.document(FirestorePaths.salarySlipHistoryDoc(hospitalId, slipId, histId)),
                hashMapOf<String, Any>(
                    "hospitalId" to hospitalId,
                    "slipId" to slipId,
                    "slipNumber" to candidate,
                    "version" to newVersion,
                    "action" to action.name,
                    "pdfChecksumSha256" to pdfChecksumSha256,
                    "storageStatus" to SalarySlipConstants.REMOTE_PDF_STORAGE_STATUS,
                    "note" to versionReason.trim().ifBlank { "Initial salary slip issued from finalized payroll" }.take(240),
                    "actorUid" to uid,
                    "actorLabel" to access.label.ifBlank { uid.take(8) },
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            candidate
        }.await()

        val auditAction = if (latest == null) SalarySlipAuditAction.SALARY_SLIP_GENERATED else SalarySlipAuditAction.SALARY_SLIP_VERSION_ISSUED
        val auditBatch = db.batch()
        writeAudit(auditBatch, hospitalId, auditAction, slipId, "Slip $slipNumber v$newVersion issued for period ${record.periodCode}", uid, access.label)
        auditBatch.commit().await()

        SalarySlipRecord(
            id = slipId,
            hospitalId = hospitalId,
            payrollRunId = run.id,
            employeePayrollId = record.id,
            periodId = record.periodId,
            periodCode = record.periodCode,
            employeeId = record.employeeId,
            employeeUserId = record.employeeUserId,
            employeeCode = record.employeeCode,
            employeeName = record.employeeName,
            departmentId = record.departmentId,
            departmentName = departmentName,
            designationId = record.designationId,
            designationName = designationName,
            slipNumber = slipNumber,
            version = newVersion,
            isLatestVersion = true,
            previousSlipId = latest?.id,
            adjustmentRefId = adjustmentRefId,
            versionReason = versionReason,
            currency = record.currency,
            grossSalary = record.grossSalary,
            totalDeductions = record.totalDeductions,
            netSalary = record.netSalary,
            paymentStatus = if (record.onHold) "ON_HOLD" else record.paymentStatus,
            onHold = record.onHold,
            paidDateIso = record.paidDateIso,
            qrEnabled = config.enableVerificationQr && !verificationToken.isNullOrBlank(),
            pdfChecksumSha256 = pdfChecksumSha256,
            generatedDateIso = todayIso,
            generatedByUid = uid,
            generatedByLabel = access.label,
        )
    }

    override suspend fun recordSlipEvent(
        hospitalId: String,
        slip: SalarySlipRecord,
        action: SalarySlipAuditAction,
        localFileName: String,
        checksumSha256: String,
        access: SalarySlipCallerAccess,
    ): Result<Unit> = runCatching {
        val uid = currentUid().ifBlank { access.uid }
        val histId = IdGenerator.newOperationId("sh")
        val batch = db.batch()
        batch.set(
            db.document(FirestorePaths.salarySlipHistoryDoc(hospitalId, slip.id, histId)),
            hashMapOf<String, Any>(
                "hospitalId" to hospitalId,
                "slipId" to slip.id,
                "slipNumber" to slip.slipNumber,
                "version" to slip.version,
                "action" to action.name,
                "pdfChecksumSha256" to checksumSha256,
                "storageStatus" to SalarySlipConstants.REMOTE_PDF_STORAGE_STATUS,
                "note" to if (localFileName.isNotBlank()) "Local file: $localFileName" else action.name,
                "actorUid" to uid,
                "actorLabel" to access.label.ifBlank { uid.take(8) },
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        writeAudit(batch, hospitalId, action, slip.id, "Slip ${slip.slipNumber} v${slip.version} ${action.name}", uid, access.label)
        batch.commit().await()
        Unit
    }

    override suspend fun logReportMetadata(
        hospitalId: String,
        reportType: String,
        periodCode: String,
        financialYear: String,
        filtersSummary: String,
        isOfficialFinalized: Boolean,
        rowCount: Int,
        exportFormat: String,
        checksumSha256: String,
        access: SalarySlipCallerAccess,
    ): Result<Unit> = runCatching {
        val uid = currentUid().ifBlank { access.uid }
        require(access.isAdmin || access.canViewReports || access.canExportReports) {
            "You do not have permission to generate or export payroll reports."
        }
        val reportId = IdGenerator.newOperationId("prm")
        val batch = db.batch()
        batch.set(
            db.document(FirestorePaths.payrollReportMetadataDoc(hospitalId, reportId)),
            hashMapOf<String, Any>(
                "hospitalId" to hospitalId,
                "reportType" to reportType,
                "periodCode" to periodCode,
                "financialYear" to financialYear,
                "appliedFiltersSummary" to filtersSummary.take(240),
                "isOfficialFinalized" to isOfficialFinalized,
                "rowCount" to rowCount,
                "exportFormat" to exportFormat,
                "storageStatus" to SalarySlipConstants.REMOTE_PDF_STORAGE_STATUS,
                "checksumSha256" to checksumSha256,
                "generatedByUid" to uid,
                "generatedByLabel" to access.label.ifBlank { uid.take(8) },
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        val act = if (exportFormat == "PREVIEW") SalarySlipAuditAction.PAYROLL_REPORT_GENERATED else SalarySlipAuditAction.PAYROLL_REPORT_EXPORTED
        writeAudit(batch, hospitalId, act, reportId, "Report $reportType ($exportFormat) rows=$rowCount official=$isOfficialFinalized", uid, access.label)
        batch.commit().await()
        Unit
    }

    override suspend fun updatePaymentStatus(
        hospitalId: String,
        record: PayrollEmployeeRecord,
        newStatus: PayrollWorkflowStatus,
        paidAmount: String,
        paidDateIso: String,
        remarks: String,
        access: SalarySlipCallerAccess,
    ): Result<Unit> = runCatching {
        require(access.isAdmin || access.canUpdatePayments) {
            "Only Admin or authorized approver can update payment status."
        }
        require(newStatus in setOf(PayrollWorkflowStatus.PAYMENT_PENDING, PayrollWorkflowStatus.PARTIALLY_PAID, PayrollWorkflowStatus.PAID)) {
            "Unsupported payment status transition."
        }
        require(!(newStatus == PayrollWorkflowStatus.PAID && record.onHold)) {
            "Cannot mark PAID while an active salary hold exists."
        }
        val uid = currentUid().ifBlank { access.uid }
        val normalizedAmt = SalarySlipFormatter.parseExact(paidAmount).toPlainString()
        val batch = db.batch()
        batch.update(
            db.document(FirestorePaths.payrollRunEmployeeDoc(hospitalId, record.payrollRunId, record.id)),
            mapOf(
                "paymentStatus" to newStatus.name,
                "paidAmount" to normalizedAmt,
                "paidDateIso" to paidDateIso.trim().ifBlank { null },
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )
        writeAudit(
            batch, hospitalId,
            SalarySlipAuditAction.SALARY_PAYMENT_STATUS_UPDATED,
            record.id,
            "Payment status updated to ${newStatus.name} for period ${record.periodCode}${if (remarks.isNotBlank()) " (${remarks.trim().take(80)})" else ""}",
            uid, access.label,
        )
        batch.commit().await()
        Unit
    }

    override suspend fun recordVerificationAttempt(
        hospitalId: String,
        slipId: String,
        slipNumber: String,
        access: SalarySlipCallerAccess,
    ): Result<Unit> = runCatching {
        val uid = currentUid().ifBlank { access.uid }
        val batch = db.batch()
        writeAudit(
            batch, hospitalId,
            SalarySlipAuditAction.SALARY_SLIP_VERIFICATION_ATTEMPTED,
            slipId,
            "Verification status checked for $slipNumber (public backend NOT_CONFIGURED)",
            uid, access.label,
        )
        batch.commit().await()
        Unit
    }

    private fun writeAudit(
        batch: com.google.firebase.firestore.WriteBatch,
        hospitalId: String,
        action: SalarySlipAuditAction,
        entityId: String,
        summary: String, // Strictly NO sensitive salary amounts!
        actorUid: String,
        actorLabel: String,
    ) {
        val auditId = IdGenerator.newOperationId("pa")
        batch.set(
            db.document(FirestorePaths.payrollAuditDoc(hospitalId, auditId)),
            hashMapOf<String, Any>(
                "hospitalId" to hospitalId,
                "action" to action.name,
                "entityId" to entityId,
                "summary" to summary.take(240),
                "actorUid" to actorUid,
                "actorLabel" to actorLabel.ifBlank { actorUid.take(8) },
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
    }
}
