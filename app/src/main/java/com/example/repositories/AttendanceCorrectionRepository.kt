package com.example.repositories

import com.example.data.remote.FirestorePaths
import com.example.data.remote.OperationType
import com.example.domain.usecase.AttendanceCorrectionPolicy
import com.example.models.AttendanceCorrectionAggregateStats
import com.example.models.AttendanceCorrectionConfig
import com.example.models.AttendanceCorrectionFormInput
import com.example.models.AttendanceCorrectionHistoryEntry
import com.example.models.AttendanceCorrectionLock
import com.example.models.AttendanceCorrectionRequest
import com.example.models.AttendanceCorrectionStatus
import com.example.models.AttendanceCorrectionVersionRecord
import com.example.models.AttendanceRecordStatus
import com.example.models.AttendanceValidationStatus
import com.example.models.CorrectionApprovalMode
import com.example.models.CorrectionNotificationCategory
import com.example.models.Employee
import com.example.models.GpsAttendanceRecord
import com.example.models.HrAccountStatus
import com.example.models.HrPermissions
import com.example.models.PayrollAdjustmentRef
import com.example.models.PayrollRecord
import com.example.models.PayrollStatus
import com.example.models.SelfieUploadStatus
import com.example.models.SupportingDocStatus
import com.example.models.UserRole
import com.example.utils.IdGenerator
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Date

data class CorrectionCallerAccess(
    val uid: String = "",
    val role: UserRole = UserRole.EMPLOYEE,
    val isAdmin: Boolean = false,
    val canManageAttendance: Boolean = false,
    val canViewReports: Boolean = false,
)

interface AttendanceCorrectionRepository {
    suspend fun fetchCallerAccess(hospitalId: String): Result<CorrectionCallerAccess>
    fun observeConfig(hospitalId: String): Flow<AttendanceCorrectionConfig>
    suspend fun saveConfig(hospitalId: String, config: AttendanceCorrectionConfig, actorLabel: String): Result<AttendanceCorrectionConfig>

    fun observeAllRequests(hospitalId: String): Flow<List<AttendanceCorrectionRequest>>
    fun observeMyRequests(hospitalId: String, userId: String): Flow<List<AttendanceCorrectionRequest>>
    fun observeRequestHistory(hospitalId: String, requestId: String): Flow<List<AttendanceCorrectionHistoryEntry>>
    fun observeAttendanceVersions(hospitalId: String, attendanceId: String): Flow<List<AttendanceCorrectionVersionRecord>>
    fun observePayrollAdjustmentRefs(hospitalId: String): Flow<List<PayrollAdjustmentRef>>

    suspend fun submitCorrectionRequest(
        hospitalId: String,
        employee: Employee,
        attendance: GpsAttendanceRecord,
        input: AttendanceCorrectionFormInput,
        config: AttendanceCorrectionConfig,
        existingRequests: List<AttendanceCorrectionRequest>,
        todayIso: String,
        actorLabel: String,
    ): Result<AttendanceCorrectionRequest>

    suspend fun hrVerifyOrApprove(
        hospitalId: String,
        request: AttendanceCorrectionRequest,
        config: AttendanceCorrectionConfig,
        remarks: String,
        actorLabel: String,
    ): Result<AttendanceCorrectionStatus>

    suspend fun adminApprove(
        hospitalId: String,
        request: AttendanceCorrectionRequest,
        config: AttendanceCorrectionConfig,
        remarks: String,
        actorLabel: String,
    ): Result<AttendanceCorrectionStatus>

    suspend fun rejectRequest(
        hospitalId: String,
        request: AttendanceCorrectionRequest,
        actorRole: UserRole,
        canManageAttendance: Boolean,
        remarks: String,
        actorLabel: String,
    ): Result<Unit>

    suspend fun cancelRequest(
        hospitalId: String,
        request: AttendanceCorrectionRequest,
        config: AttendanceCorrectionConfig,
        actorLabel: String,
    ): Result<Unit>

    suspend fun applyApprovedCorrection(
        hospitalId: String,
        request: AttendanceCorrectionRequest,
        actorLabel: String,
    ): Result<AttendanceCorrectionStatus>

    fun observeAggregateStats(hospitalId: String): Flow<AttendanceCorrectionAggregateStats>
    suspend fun refreshAggregateStats(
        hospitalId: String,
        requests: List<AttendanceCorrectionRequest>,
    ): Result<AttendanceCorrectionAggregateStats>
}

class FirebaseAttendanceCorrectionRepository(
    db: FirebaseFirestore,
    auth: FirebaseAuth,
) : BaseHospitalRepository(db, auth), AttendanceCorrectionRepository {

    override suspend fun fetchCallerAccess(hospitalId: String): Result<CorrectionCallerAccess> =
        executeFirestoreCall(OperationType.GET, FirestorePaths.hrAccounts(hospitalId)) {
            val uid = requireUserId()
            val hId = requireHospitalId(hospitalId)
            val userSnap = db.document(FirestorePaths.userDoc(uid)).get(Source.SERVER).await()
            val role = UserRole.fromRaw(userSnap.getString("role"))
            if (userSnap.getBoolean("active") != true) {
                return@executeFirestoreCall CorrectionCallerAccess(uid = uid, role = role)
            }
            when (role) {
                UserRole.HOSPITAL_ADMIN -> CorrectionCallerAccess(
                    uid = uid,
                    role = role,
                    isAdmin = true,
                    canManageAttendance = true,
                    canViewReports = true,
                )
                UserRole.HR_MANAGER -> {
                    val hrSnap = db.document(FirestorePaths.hrAccountDoc(hId, uid)).get(Source.SERVER).await()
                    val active = hrSnap.getBoolean("active") == true &&
                        HrAccountStatus.fromRaw(hrSnap.getString("status")) == HrAccountStatus.ACTIVE
                    @Suppress("UNCHECKED_CAST")
                    val perms = HrPermissions.fromMap(hrSnap.get("permissions") as? Map<String, Boolean>)
                    CorrectionCallerAccess(
                        uid = uid,
                        role = role,
                        isAdmin = false,
                        canManageAttendance = active && perms.attendanceMgmt,
                        canViewReports = active && (perms.reportsView || perms.attendanceMgmt),
                    )
                }
                else -> CorrectionCallerAccess(uid = uid, role = role)
            }
        }

    override fun observeConfig(hospitalId: String): Flow<AttendanceCorrectionConfig> {
        val hId = hospitalId.trim()
        if (!IdGenerator.isSafeFirestoreId(hId) || auth.currentUser == null) {
            return flowOf(AttendanceCorrectionConfig(hospitalId = hId))
        }
        return db.document(FirestorePaths.attendanceCorrectionConfigDoc(hId))
            .snapshots()
            .map { snap ->
                snap.toObject(AttendanceCorrectionConfig::class.java)
                    ?: AttendanceCorrectionConfig(hospitalId = hId)
            }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(AttendanceCorrectionConfig(hospitalId = hId))
            }
    }

    override suspend fun saveConfig(
        hospitalId: String,
        config: AttendanceCorrectionConfig,
        actorLabel: String,
    ): Result<AttendanceCorrectionConfig> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.attendanceCorrectionConfigDoc(hospitalId)) {
            val uid = requireUserId()
            val hId = requireHospitalId(hospitalId)
            val payload = mapOf(
                "hospitalId" to hId,
                "approvalMode" to config.parsedApprovalMode().name,
                "requireSeparationOfDuties" to config.requireSeparationOfDuties,
                "allowFutureAttendanceDates" to config.allowFutureAttendanceDates,
                "allowEmployeeCancelPending" to config.allowEmployeeCancelPending,
                "requireDocumentForMissingPunch" to config.requireDocumentForMissingPunch,
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.document(FirestorePaths.attendanceCorrectionConfigDoc(hId)).set(payload).await()
            writeAudit(
                hospitalId = hId,
                actorUid = uid,
                actorRole = "HOSPITAL_ADMIN",
                actorLabel = actorLabel,
                action = "ATTENDANCE_CORRECTION_CONFIG_UPDATED",
                entityType = "CORRECTION_CONFIG",
                entityId = "default",
                summary = "mode=${config.approvalMode} sod=${config.requireSeparationOfDuties}",
            )
            config.copy(hospitalId = hId, updatedByUid = uid)
        }

    override fun observeAllRequests(hospitalId: String): Flow<List<AttendanceCorrectionRequest>> {
        val hId = hospitalId.trim()
        if (!IdGenerator.isSafeFirestoreId(hId) || auth.currentUser == null) return flowOf(emptyList())
        return db.collection(FirestorePaths.attendanceCorrectionRequests(hId))
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .limit(250)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(AttendanceCorrectionRequest::class.java) } }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override fun observeMyRequests(hospitalId: String, userId: String): Flow<List<AttendanceCorrectionRequest>> {
        val hId = hospitalId.trim()
        val uid = userId.trim()
        if (!IdGenerator.isSafeFirestoreId(hId) || uid.isBlank() || auth.currentUser == null) return flowOf(emptyList())
        return db.collection(FirestorePaths.attendanceCorrectionRequests(hId))
            .whereEqualTo("employeeUserId", uid)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { it.toObject(AttendanceCorrectionRequest::class.java) }
                    .sortedByDescending { it.attendanceDate }
            }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override fun observeRequestHistory(hospitalId: String, requestId: String): Flow<List<AttendanceCorrectionHistoryEntry>> {
        val hId = hospitalId.trim()
        val rId = requestId.trim()
        if (!IdGenerator.isSafeFirestoreId(hId) || !IdGenerator.isSafeFirestoreId(rId) || auth.currentUser == null) {
            return flowOf(emptyList())
        }
        return db.collection(FirestorePaths.attendanceCorrectionRequestHistory(hId, rId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(AttendanceCorrectionHistoryEntry::class.java) } }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override fun observeAttendanceVersions(hospitalId: String, attendanceId: String): Flow<List<AttendanceCorrectionVersionRecord>> {
        val hId = hospitalId.trim()
        val aId = attendanceId.trim()
        if (!IdGenerator.isSafeFirestoreId(hId) || !IdGenerator.isSafeFirestoreId(aId) || auth.currentUser == null) {
            return flowOf(emptyList())
        }
        return db.collection(FirestorePaths.attendanceCorrectionVersions(hId, aId))
            .orderBy("versionNumber", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(AttendanceCorrectionVersionRecord::class.java) } }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override fun observePayrollAdjustmentRefs(hospitalId: String): Flow<List<PayrollAdjustmentRef>> {
        val hId = hospitalId.trim()
        if (!IdGenerator.isSafeFirestoreId(hId) || auth.currentUser == null) return flowOf(emptyList())
        return db.collection(FirestorePaths.payrollAdjustmentRefs(hId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(PayrollAdjustmentRef::class.java) } }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override suspend fun submitCorrectionRequest(
        hospitalId: String,
        employee: Employee,
        attendance: GpsAttendanceRecord,
        input: AttendanceCorrectionFormInput,
        config: AttendanceCorrectionConfig,
        existingRequests: List<AttendanceCorrectionRequest>,
        todayIso: String,
        actorLabel: String,
    ): Result<AttendanceCorrectionRequest> =
        executeFirestoreCall(OperationType.CREATE, FirestorePaths.attendanceCorrectionRequests(hospitalId)) {
            val uid = requireUserId()
            val hId = requireHospitalId(hospitalId)
            val err = AttendanceCorrectionPolicy.validateSubmission(
                employee = employee,
                callerUid = uid,
                hospitalId = hId,
                attendance = attendance,
                input = input,
                existingRequests = existingRequests,
                config = config,
                todayIso = todayIso,
                timezoneId = attendance.timezoneId,
            )
            if (err != null) throw IllegalArgumentException(err)

            val requestId = IdGenerator.newOperationId("acr")
            val historyId = IdGenerator.newOperationId("ach")
            val initialStatus = AttendanceCorrectionPolicy.initialSubmittedStatus(config.parsedApprovalMode())
            val dateIso = input.attendanceDate.trim().ifBlank { attendance.effectiveDateIso() }
            val origIn = AttendanceCorrectionPolicy.formatTimestampLocal(attendance.checkInTime?.toDate(), attendance.timezoneId)
            val origOut = AttendanceCorrectionPolicy.formatTimestampLocal(attendance.checkOutTime?.toDate(), attendance.timezoneId)
            val docMeta = input.supportingDocument
            val docStatus = if (docMeta != null) SupportingDocStatus.PENDING_STORAGE.name else SupportingDocStatus.NONE.name

            val reqRef = db.document(FirestorePaths.attendanceCorrectionRequestDoc(hId, requestId))
            val lockRef = db.document(FirestorePaths.attendanceCorrectionLockDoc(hId, attendance.id))
            val histRef = db.document(FirestorePaths.attendanceCorrectionRequestHistoryDoc(hId, requestId, historyId))

            val payload = hashMapOf<String, Any?>(
                "hospitalId" to hId,
                "employeeId" to employee.id,
                "employeeCode" to employee.employeeCode,
                "employeeName" to employee.fullName,
                "employeeUserId" to uid,
                "departmentId" to employee.departmentId.ifBlank { null },
                "attendanceId" to attendance.id,
                "attendanceDate" to dateIso,
                "requestedAttendanceDate" to input.requestedAttendanceDate.trim().ifBlank { null },
                "correctionType" to input.correctionType.name,
                "originalCheckIn" to origIn,
                "originalCheckOut" to origOut,
                "originalAttendanceStatus" to attendance.parsedAttendanceStatus().name,
                "originalShiftId" to attendance.shiftId,
                "originalShiftName" to attendance.shiftName,
                "originalCheckInLat" to attendance.checkInLatitude,
                "originalCheckInLon" to attendance.checkInLongitude,
                "originalCheckInDistance" to attendance.checkInDistance,
                "originalCheckInSelfieStatus" to attendance.checkInSelfieStatus,
                "originalCheckOutSelfieStatus" to attendance.checkOutSelfieStatus,
                "originalRiskFlags" to (attendance.checkInRiskFlags + attendance.checkOutRiskFlags).distinct(),
                "requestedCheckIn" to input.requestedCheckInTime.trim().ifBlank { null },
                "requestedCheckOut" to input.requestedCheckOutTime.trim().ifBlank { null },
                "requestedAttendanceStatus" to input.requestedStatus?.name,
                "requestedShiftId" to input.requestedShiftId.trim().ifBlank { null },
                "requestedShiftName" to input.requestedShiftName.trim().ifBlank { null },
                "requestedOvernight" to (input.requestedOvernight || attendance.shiftOvernight),
                "reason" to input.reason.trim(),
                "supportingDocumentStatus" to docStatus,
                "supportingDocumentName" to docMeta?.fileName?.take(120),
                "supportingDocumentMime" to docMeta?.mimeType?.take(80),
                "supportingDocumentSizeBytes" to (docMeta?.fileSizeBytes ?: 0L),
                "supportingDocumentCategory" to docMeta?.category?.take(40),
                "requestStatus" to initialStatus.name,
                "validationStatus" to AttendanceValidationStatus.PENDING_BACKEND_VALIDATION.name,
                "approvalModeSnapshot" to config.parsedApprovalMode().name,
                "appliedVersion" to 0,
                "payrollImpactStatus" to "NOT_FINALIZED",
                "submittedByUid" to uid,
                "submittedByLabel" to actorLabel.ifBlank { employee.fullName },
                "clientOperationId" to requestId,
                "submittedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }

            db.runTransaction { tx ->
                val lockSnap = tx.get(lockRef)
                val existingTypes = if (lockSnap.exists()) {
                    @Suppress("UNCHECKED_CAST")
                    (lockSnap.get("activeTypes") as? List<String>).orEmpty()
                } else emptyList()
                if (existingTypes.contains(input.correctionType.name)) {
                    throw IllegalStateException("Duplicate pending ${input.correctionType.label} request blocked for this attendance record.")
                }
                val newVersion = (lockSnap.getLong("lockVersion") ?: 0L).toInt() + 1
                tx.set(reqRef, payload)
                tx.set(
                    lockRef,
                    mapOf(
                        "hospitalId" to hId,
                        "activeRequestId" to requestId,
                        "activeTypes" to (existingTypes + input.correctionType.name).distinct(),
                        "lockedByUid" to uid,
                        "lockVersion" to newVersion,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                tx.set(
                    histRef,
                    mapOf(
                        "hospitalId" to hId,
                        "requestId" to requestId,
                        "action" to "ATTENDANCE_CORRECTION_REQUESTED",
                        "previousStatus" to "NONE",
                        "newStatus" to initialStatus.name,
                        "actorUid" to uid,
                        "actorRole" to "EMPLOYEE",
                        "actorLabel" to actorLabel.ifBlank { employee.fullName },
                        "remarks" to input.reason.trim().take(280),
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()

            writeAudit(
                hospitalId = hId,
                actorUid = uid,
                actorRole = "EMPLOYEE",
                actorLabel = actorLabel,
                action = "ATTENDANCE_CORRECTION_REQUESTED",
                entityType = "ATTENDANCE_CORRECTION",
                entityId = requestId,
                summary = "${employee.employeeCode} ${dateIso} ${input.correctionType.name} -> ${initialStatus.name}",
            )
            AttendanceCorrectionRequest(
                id = requestId,
                hospitalId = hId,
                employeeId = employee.id,
                employeeCode = employee.employeeCode,
                employeeName = employee.fullName,
                employeeUserId = uid,
                attendanceId = attendance.id,
                attendanceDate = dateIso,
                correctionType = input.correctionType.name,
                originalCheckIn = origIn,
                originalCheckOut = origOut,
                originalAttendanceStatus = attendance.parsedAttendanceStatus().name,
                requestedCheckIn = input.requestedCheckInTime.trim().ifBlank { null },
                requestedCheckOut = input.requestedCheckOutTime.trim().ifBlank { null },
                requestedAttendanceStatus = input.requestedStatus?.name,
                reason = input.reason.trim(),
                supportingDocumentStatus = docStatus,
                supportingDocumentName = docMeta?.fileName,
                requestStatus = initialStatus.name,
                approvalModeSnapshot = config.parsedApprovalMode().name,
                submittedByUid = uid,
                submittedByLabel = actorLabel,
                clientOperationId = requestId,
            )
        }

    override suspend fun hrVerifyOrApprove(
        hospitalId: String,
        request: AttendanceCorrectionRequest,
        config: AttendanceCorrectionConfig,
        remarks: String,
        actorLabel: String,
    ): Result<AttendanceCorrectionStatus> =
        executeFirestoreCall(OperationType.UPDATE, FirestorePaths.attendanceCorrectionRequestDoc(hospitalId, request.id)) {
            val uid = requireUserId()
            val hId = requireHospitalId(hospitalId)
            val access = fetchCallerAccess(hId).getOrThrow()
            val err = AttendanceCorrectionPolicy.canHrVerifyOrApprove(
                request = request,
                actorUid = uid,
                role = access.role,
                canManageAttendance = access.canManageAttendance,
                requireSeparationOfDuties = config.requireSeparationOfDuties,
            )
            if (err != null) throw IllegalArgumentException(err)

            val nextStatus = AttendanceCorrectionPolicy.nextStatusOnHrAction(request.parsedApprovalMode())
            val isDirectApprove = nextStatus == AttendanceCorrectionStatus.APPROVED
            val cleanRemarks = remarks.trim().ifBlank { if (isDirectApprove) "Approved by authorized HR" else "Verified by HR" }
            val action = if (isDirectApprove) "ATTENDANCE_CORRECTION_APPROVED" else "ATTENDANCE_CORRECTION_VERIFIED"

            val reqRef = db.document(FirestorePaths.attendanceCorrectionRequestDoc(hId, request.id))
            val histRef = db.document(
                FirestorePaths.attendanceCorrectionRequestHistoryDoc(hId, request.id, IdGenerator.newOperationId("ach")),
            )
            db.runTransaction { tx ->
                val snap = tx.get(reqRef)
                val currentStatus = AttendanceCorrectionStatus.fromRaw(snap.getString("requestStatus"))
                if (currentStatus != AttendanceCorrectionStatus.PENDING_HR_VERIFICATION) {
                    throw IllegalStateException("Concurrent update detected: request is now ${currentStatus.name}.")
                }
                tx.update(
                    reqRef,
                    mapOf(
                        "requestStatus" to nextStatus.name,
                        "hrVerifiedByUid" to uid,
                        "hrVerifiedByLabel" to actorLabel.ifBlank { uid },
                        "hrVerifiedAt" to FieldValue.serverTimestamp(),
                        "hrRemarks" to cleanRemarks.take(300),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                tx.set(
                    histRef,
                    mapOf(
                        "hospitalId" to hId,
                        "requestId" to request.id,
                        "action" to action,
                        "previousStatus" to currentStatus.name,
                        "newStatus" to nextStatus.name,
                        "actorUid" to uid,
                        "actorRole" to "HR_MANAGER",
                        "actorLabel" to actorLabel.ifBlank { uid },
                        "remarks" to cleanRemarks.take(280),
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()

            writeAudit(
                hospitalId = hId,
                actorUid = uid,
                actorRole = "HR_MANAGER",
                actorLabel = actorLabel,
                action = action,
                entityType = "ATTENDANCE_CORRECTION",
                entityId = request.id,
                summary = "${request.employeeCode} ${request.attendanceDate} -> ${nextStatus.name}",
            )
            writeNotification(
                hospitalId = hId,
                userId = request.employeeUserId,
                title = if (isDirectApprove) "Correction Approved" else "Correction Verified by HR",
                body = "${request.attendanceDate} (${request.parsedType().label}): $cleanRemarks",
                category = if (isDirectApprove) {
                    CorrectionNotificationCategory.CORRECTION_APPROVED.name
                } else {
                    CorrectionNotificationCategory.CORRECTION_VERIFIED.name
                },
            )
            nextStatus
        }

    override suspend fun adminApprove(
        hospitalId: String,
        request: AttendanceCorrectionRequest,
        config: AttendanceCorrectionConfig,
        remarks: String,
        actorLabel: String,
    ): Result<AttendanceCorrectionStatus> =
        executeFirestoreCall(OperationType.UPDATE, FirestorePaths.attendanceCorrectionRequestDoc(hospitalId, request.id)) {
            val uid = requireUserId()
            val hId = requireHospitalId(hospitalId)
            val access = fetchCallerAccess(hId).getOrThrow()
            val err = AttendanceCorrectionPolicy.canAdminApprove(
                request = request,
                actorUid = uid,
                role = access.role,
                requireSeparationOfDuties = config.requireSeparationOfDuties,
            )
            if (err != null) throw IllegalArgumentException(err)

            val cleanRemarks = remarks.trim().ifBlank { "Approved by Hospital Admin" }
            val reqRef = db.document(FirestorePaths.attendanceCorrectionRequestDoc(hId, request.id))
            val histRef = db.document(
                FirestorePaths.attendanceCorrectionRequestHistoryDoc(hId, request.id, IdGenerator.newOperationId("ach")),
            )
            db.runTransaction { tx ->
                val snap = tx.get(reqRef)
                val currentStatus = AttendanceCorrectionStatus.fromRaw(snap.getString("requestStatus"))
                if (!AttendanceCorrectionPolicy.isValidTransition(currentStatus, AttendanceCorrectionStatus.APPROVED)) {
                    throw IllegalStateException("Invalid status transition from ${currentStatus.name} to APPROVED.")
                }
                tx.update(
                    reqRef,
                    mapOf(
                        "requestStatus" to AttendanceCorrectionStatus.APPROVED.name,
                        "adminReviewedByUid" to uid,
                        "adminReviewedByLabel" to actorLabel.ifBlank { uid },
                        "adminReviewedAt" to FieldValue.serverTimestamp(),
                        "adminRemarks" to cleanRemarks.take(300),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                tx.set(
                    histRef,
                    mapOf(
                        "hospitalId" to hId,
                        "requestId" to request.id,
                        "action" to "ATTENDANCE_CORRECTION_APPROVED",
                        "previousStatus" to currentStatus.name,
                        "newStatus" to AttendanceCorrectionStatus.APPROVED.name,
                        "actorUid" to uid,
                        "actorRole" to "HOSPITAL_ADMIN",
                        "actorLabel" to actorLabel.ifBlank { uid },
                        "remarks" to cleanRemarks.take(280),
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()

            writeAudit(
                hospitalId = hId,
                actorUid = uid,
                actorRole = "HOSPITAL_ADMIN",
                actorLabel = actorLabel,
                action = "ATTENDANCE_CORRECTION_APPROVED",
                entityType = "ATTENDANCE_CORRECTION",
                entityId = request.id,
                summary = "${request.employeeCode} ${request.attendanceDate} -> APPROVED",
            )
            writeNotification(
                hospitalId = hId,
                userId = request.employeeUserId,
                title = "Correction Approved",
                body = "${request.attendanceDate}: $cleanRemarks",
                category = CorrectionNotificationCategory.CORRECTION_APPROVED.name,
            )
            AttendanceCorrectionStatus.APPROVED
        }

    override suspend fun rejectRequest(
        hospitalId: String,
        request: AttendanceCorrectionRequest,
        actorRole: UserRole,
        canManageAttendance: Boolean,
        remarks: String,
        actorLabel: String,
    ): Result<Unit> =
        executeFirestoreCall(OperationType.UPDATE, FirestorePaths.attendanceCorrectionRequestDoc(hospitalId, request.id)) {
            val uid = requireUserId()
            val hId = requireHospitalId(hospitalId)
            val err = AttendanceCorrectionPolicy.canReject(request, uid, actorRole, canManageAttendance, remarks)
            if (err != null) throw IllegalArgumentException(err)

            val cleanRemarks = remarks.trim()
            val reqRef = db.document(FirestorePaths.attendanceCorrectionRequestDoc(hId, request.id))
            val lockRef = db.document(FirestorePaths.attendanceCorrectionLockDoc(hId, request.attendanceId))
            val histRef = db.document(
                FirestorePaths.attendanceCorrectionRequestHistoryDoc(hId, request.id, IdGenerator.newOperationId("ach")),
            )

            db.runTransaction { tx ->
                val snap = tx.get(reqRef)
                val currentStatus = AttendanceCorrectionStatus.fromRaw(snap.getString("requestStatus"))
                if (!AttendanceCorrectionPolicy.isValidTransition(currentStatus, AttendanceCorrectionStatus.REJECTED)) {
                    throw IllegalStateException("Cannot reject request in status ${currentStatus.name}.")
                }
                val lockSnap = tx.get(lockRef)
                val updates = if (actorRole == UserRole.HOSPITAL_ADMIN) {
                    mapOf(
                        "requestStatus" to AttendanceCorrectionStatus.REJECTED.name,
                        "adminReviewedByUid" to uid,
                        "adminReviewedByLabel" to actorLabel.ifBlank { uid },
                        "adminReviewedAt" to FieldValue.serverTimestamp(),
                        "adminRemarks" to cleanRemarks.take(300),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                } else {
                    mapOf(
                        "requestStatus" to AttendanceCorrectionStatus.REJECTED.name,
                        "hrVerifiedByUid" to uid,
                        "hrVerifiedByLabel" to actorLabel.ifBlank { uid },
                        "hrVerifiedAt" to FieldValue.serverTimestamp(),
                        "hrRemarks" to cleanRemarks.take(300),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                }
                tx.update(reqRef, updates)
                if (lockSnap.exists()) {
                    @Suppress("UNCHECKED_CAST")
                    val remaining = ((lockSnap.get("activeTypes") as? List<String>).orEmpty()) - request.correctionType
                    tx.update(
                        lockRef,
                        mapOf(
                            "activeTypes" to remaining,
                            "lockVersion" to (lockSnap.getLong("lockVersion") ?: 0L).toInt() + 1,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
                tx.set(
                    histRef,
                    mapOf(
                        "hospitalId" to hId,
                        "requestId" to request.id,
                        "action" to "ATTENDANCE_CORRECTION_REJECTED",
                        "previousStatus" to currentStatus.name,
                        "newStatus" to AttendanceCorrectionStatus.REJECTED.name,
                        "actorUid" to uid,
                        "actorRole" to actorRole.name,
                        "actorLabel" to actorLabel.ifBlank { uid },
                        "remarks" to cleanRemarks.take(280),
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()

            writeAudit(
                hospitalId = hId,
                actorUid = uid,
                actorRole = actorRole.name,
                actorLabel = actorLabel,
                action = "ATTENDANCE_CORRECTION_REJECTED",
                entityType = "ATTENDANCE_CORRECTION",
                entityId = request.id,
                summary = "${request.employeeCode} ${request.attendanceDate} rejected: $cleanRemarks",
            )
            writeNotification(
                hospitalId = hId,
                userId = request.employeeUserId,
                title = "Correction Rejected",
                body = "${request.attendanceDate}: $cleanRemarks",
                category = CorrectionNotificationCategory.CORRECTION_REJECTED.name,
            )
        }

    override suspend fun cancelRequest(
        hospitalId: String,
        request: AttendanceCorrectionRequest,
        config: AttendanceCorrectionConfig,
        actorLabel: String,
    ): Result<Unit> =
        executeFirestoreCall(OperationType.UPDATE, FirestorePaths.attendanceCorrectionRequestDoc(hospitalId, request.id)) {
            val uid = requireUserId()
            val hId = requireHospitalId(hospitalId)
            val err = AttendanceCorrectionPolicy.canCancel(request, uid, config.allowEmployeeCancelPending)
            if (err != null) throw IllegalArgumentException(err)

            val reqRef = db.document(FirestorePaths.attendanceCorrectionRequestDoc(hId, request.id))
            val lockRef = db.document(FirestorePaths.attendanceCorrectionLockDoc(hId, request.attendanceId))
            val histRef = db.document(
                FirestorePaths.attendanceCorrectionRequestHistoryDoc(hId, request.id, IdGenerator.newOperationId("ach")),
            )

            db.runTransaction { tx ->
                val snap = tx.get(reqRef)
                val currentStatus = AttendanceCorrectionStatus.fromRaw(snap.getString("requestStatus"))
                if (!AttendanceCorrectionPolicy.isValidTransition(currentStatus, AttendanceCorrectionStatus.CANCELLED)) {
                    throw IllegalStateException("Cannot cancel request in status ${currentStatus.name}.")
                }
                val lockSnap = tx.get(lockRef)
                tx.update(
                    reqRef,
                    mapOf(
                        "requestStatus" to AttendanceCorrectionStatus.CANCELLED.name,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                if (lockSnap.exists()) {
                    @Suppress("UNCHECKED_CAST")
                    val remaining = ((lockSnap.get("activeTypes") as? List<String>).orEmpty()) - request.correctionType
                    tx.update(
                        lockRef,
                        mapOf(
                            "activeTypes" to remaining,
                            "lockVersion" to (lockSnap.getLong("lockVersion") ?: 0L).toInt() + 1,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
                tx.set(
                    histRef,
                    mapOf(
                        "hospitalId" to hId,
                        "requestId" to request.id,
                        "action" to "ATTENDANCE_CORRECTION_CANCELLED",
                        "previousStatus" to currentStatus.name,
                        "newStatus" to AttendanceCorrectionStatus.CANCELLED.name,
                        "actorUid" to uid,
                        "actorRole" to "EMPLOYEE",
                        "actorLabel" to actorLabel.ifBlank { uid },
                        "remarks" to "Cancelled by employee",
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()

            writeAudit(
                hospitalId = hId,
                actorUid = uid,
                actorRole = "EMPLOYEE",
                actorLabel = actorLabel,
                action = "ATTENDANCE_CORRECTION_CANCELLED",
                entityType = "ATTENDANCE_CORRECTION",
                entityId = request.id,
                summary = "${request.employeeCode} ${request.attendanceDate} cancelled",
            )
        }

    /**
     * Safely applies an APPROVED correction using recoverable states:
     * APPROVED (or FAILED retry) -> APPLYING -> APPLIED / FAILED.
     * Preserves original attendance snapshot in immutable correctionHistory subcollection,
     * preserves ALL original GPS/selfie/risk evidence, and creates a PayrollAdjustmentRef
     * instead of touching finalized (PAID/LOCKED) payroll records.
     */
    override suspend fun applyApprovedCorrection(
        hospitalId: String,
        request: AttendanceCorrectionRequest,
        actorLabel: String,
    ): Result<AttendanceCorrectionStatus> =
        executeFirestoreCall(OperationType.UPDATE, FirestorePaths.attendanceDoc(hospitalId, request.attendanceId)) {
            val uid = requireUserId()
            val hId = requireHospitalId(hospitalId)
            val preErr = AttendanceCorrectionPolicy.canApply(request)
            if (preErr != null) throw IllegalStateException(preErr)

            val reqRef = db.document(FirestorePaths.attendanceCorrectionRequestDoc(hId, request.id))
            val attRef = db.document(FirestorePaths.attendanceDoc(hId, request.attendanceId))
            val lockRef = db.document(FirestorePaths.attendanceCorrectionLockDoc(hId, request.attendanceId))

            // Step 1: Transition APPROVED / FAILED -> APPLYING atomically
            db.runTransaction { tx ->
                val snap = tx.get(reqRef)
                val status = AttendanceCorrectionStatus.fromRaw(snap.getString("requestStatus"))
                if (status != AttendanceCorrectionStatus.APPROVED && status != AttendanceCorrectionStatus.FAILED) {
                    throw IllegalStateException("Duplicate or invalid apply blocked (status=${status.name}).")
                }
                tx.update(
                    reqRef,
                    mapOf(
                        "requestStatus" to AttendanceCorrectionStatus.APPLYING.name,
                        "failureReason" to null,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()

            try {
                // Check finalized payroll for this employee & month (read-only safety check)
                val periodMonth = request.attendanceDate.take(7)
                val payrollSnap = runCatching {
                    db.collection(FirestorePaths.payroll(hId))
                        .whereEqualTo("employeeId", request.employeeId)
                        .whereEqualTo("periodMonth", periodMonth)
                        .get(Source.SERVER)
                        .await()
                }.getOrNull()
                val finalizedPayroll = payrollSnap?.documents
                    ?.mapNotNull { it.toObject(PayrollRecord::class.java)?.copy(id = it.id) }
                    ?.firstOrNull { it.parsedStatus() in setOf(PayrollStatus.PAID, PayrollStatus.LOCKED) }

                var appliedVersion = 1
                var payrollRefId: String? = null

                db.runTransaction { tx ->
                    val attSnap = tx.get(attRef)
                    if (!attSnap.exists()) {
                        throw IllegalStateException("Original attendance record not found.")
                    }
                    val lockSnap = tx.get(lockRef)
                    val prevVersion = (attSnap.getLong("correctionVersion") ?: 0L).toInt()
                    appliedVersion = prevVersion + 1

                    val tz = attSnap.getString("timezoneId") ?: "Asia/Kolkata"
                    val effectiveDate = request.requestedAttendanceDate?.takeIf { it.isNotBlank() }
                        ?: attSnap.getString("attendanceDateIso")
                        ?: request.attendanceDate
                    val prevInStr = AttendanceCorrectionPolicy.formatTimestampLocal(
                        (attSnap.getTimestamp("checkInTime") ?: attSnap.getTimestamp("checkInAt"))?.toDate(),
                        tz,
                    )
                    val prevOutStr = AttendanceCorrectionPolicy.formatTimestampLocal(
                        (attSnap.getTimestamp("checkOutTime") ?: attSnap.getTimestamp("checkOutAt"))?.toDate(),
                        tz,
                    )
                    val newInStr = request.requestedCheckIn?.takeIf { it.isNotBlank() } ?: prevInStr
                    val newOutStr = request.requestedCheckOut?.takeIf { it.isNotBlank() } ?: prevOutStr
                    val overnight = request.requestedOvernight || (attSnap.getBoolean("shiftOvernight") == true)

                    val newInTs = request.requestedCheckIn?.takeIf { it.isNotBlank() }?.let { t ->
                        AttendanceCorrectionPolicy.localDateAndTimeToEpochMs(effectiveDate, t, tz, 0)
                            ?.let { Timestamp(Date(it)) }
                    }
                    val newOutTs = request.requestedCheckOut?.takeIf { it.isNotBlank() }?.let { t ->
                        val addDays = if (overnight && newInStr != null && t < newInStr) 1 else 0
                        AttendanceCorrectionPolicy.localDateAndTimeToEpochMs(effectiveDate, t, tz, addDays)
                            ?.let { Timestamp(Date(it)) }
                    }

                    val workedMinutes = if (!newInStr.isNullOrBlank() && !newOutStr.isNullOrBlank()) {
                        AttendanceCorrectionPolicy.calculateDurationMinutes(newInStr, newOutStr, overnight)
                    } else {
                        (attSnap.getLong("workingMinutes") ?: 0L).toInt()
                    }
                    val prevStatus = attSnap.getString("attendanceStatus") ?: attSnap.getString("status") ?: "PENDING_VALIDATION"
                    val newStatus = request.requestedAttendanceStatus?.takeIf { it.isNotBlank() } ?: prevStatus
                    val legacyStatus = when (AttendanceRecordStatus.fromRaw(newStatus)) {
                        AttendanceRecordStatus.PRESENT, AttendanceRecordStatus.LATE -> "PRESENT"
                        AttendanceRecordStatus.HALF_DAY -> "HALF_DAY"
                        AttendanceRecordStatus.ABSENT, AttendanceRecordStatus.REJECTED -> "ABSENT"
                        else -> newStatus
                    }

                    // 1. Immutable version snapshot preserving original GPS & selfie evidence
                    val versionRef = db.document(
                        FirestorePaths.attendanceCorrectionVersionDoc(hId, request.attendanceId, "v$appliedVersion"),
                    )
                    tx.set(
                        versionRef,
                        mapOf(
                            "hospitalId" to hId,
                            "attendanceId" to request.attendanceId,
                            "correctionRequestId" to request.id,
                            "versionNumber" to appliedVersion,
                            "previousCheckIn" to prevInStr,
                            "newCheckIn" to newInStr,
                            "previousCheckOut" to prevOutStr,
                            "newCheckOut" to newOutStr,
                            "previousStatus" to prevStatus,
                            "newStatus" to newStatus,
                            "previousShiftId" to (attSnap.getString("shiftId") ?: ""),
                            "newShiftId" to (request.requestedShiftId ?: attSnap.getString("shiftId") ?: ""),
                            "previousDateIso" to (attSnap.getString("attendanceDateIso") ?: request.attendanceDate),
                            "newDateIso" to effectiveDate,
                            "preservedCheckInLat" to attSnap.getDouble("checkInLatitude"),
                            "preservedCheckInLon" to attSnap.getDouble("checkInLongitude"),
                            "preservedCheckInDistance" to attSnap.getDouble("checkInDistance"),
                            "preservedCheckInSelfieStatus" to (attSnap.getString("checkInSelfieStatus") ?: SelfieUploadStatus.NONE.name),
                            "preservedCheckOutSelfieStatus" to (attSnap.getString("checkOutSelfieStatus") ?: SelfieUploadStatus.NONE.name),
                            "approvedByUid" to (request.adminReviewedByUid ?: request.hrVerifiedByUid ?: uid),
                            "approvedByLabel" to (request.adminReviewedByLabel ?: request.hrVerifiedByLabel ?: actorLabel),
                            "appliedByUid" to uid,
                            "appliedAt" to FieldValue.serverTimestamp(),
                        ),
                    )

                    // 2. Update attendance doc (NEVER touches GPS/selfie/risk evidence fields)
                    val attUpdates = hashMapOf<String, Any?>(
                        "attendanceDate" to effectiveDate,
                        "attendanceDateIso" to effectiveDate,
                        "attendanceStatus" to newStatus,
                        "status" to legacyStatus,
                        "validationStatus" to AttendanceValidationStatus.VALIDATED_BY_ADMIN.name,
                        "validationNote" to "Regularized via ${request.id} (v$appliedVersion)",
                        "workingMinutes" to workedMinutes,
                        "correctionRequestId" to request.id,
                        "correctionVersion" to appliedVersion,
                        "correctedAt" to FieldValue.serverTimestamp(),
                        "correctedByUid" to uid,
                        "updatedByUid" to uid,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    if (newInTs != null) {
                        attUpdates["checkInTime"] = newInTs
                        attUpdates["checkInAt"] = newInTs
                    }
                    if (newOutTs != null) {
                        attUpdates["checkOutTime"] = newOutTs
                        attUpdates["checkOutAt"] = newOutTs
                    }
                    if (!request.requestedShiftId.isNullOrBlank()) {
                        attUpdates["shiftId"] = request.requestedShiftId
                        request.requestedShiftName?.let { attUpdates["shiftName"] = it }
                        attUpdates["shiftOvernight"] = overnight
                    }
                    tx.update(attRef, attUpdates.filterValues { it != null })

                    // 3. If payroll already finalized (PAID/LOCKED), create adjustment reference instead of mutating payroll
                    val payrollImpact = if (finalizedPayroll != null) {
                        val refId = IdGenerator.newOperationId("par")
                        payrollRefId = refId
                        tx.set(
                            db.document(FirestorePaths.payrollAdjustmentRefDoc(hId, refId)),
                            mapOf(
                                "hospitalId" to hId,
                                "employeeId" to request.employeeId,
                                "employeeCode" to request.employeeCode,
                                "attendanceId" to request.attendanceId,
                                "correctionRequestId" to request.id,
                                "periodMonth" to periodMonth,
                                "payrollId" to finalizedPayroll.id,
                                "payrollStatusSnapshot" to finalizedPayroll.status,
                                "adjustmentType" to "ATTENDANCE_CORRECTION_REVERSAL_REF",
                                "summary" to "Post-finalization correction v$appliedVersion on $effectiveDate",
                                "status" to "PENDING_PAYROLL_PROCESSING",
                                "validationStatus" to AttendanceValidationStatus.PENDING_BACKEND_VALIDATION.name,
                                "createdByUid" to uid,
                                "createdAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                        "ADJUSTMENT_REFERENCE_REQUIRED"
                    } else "NOT_FINALIZED"

                    // 4. Mark request APPLIED + release lock + append immutable history
                    tx.update(
                        reqRef,
                        mapOf(
                            "requestStatus" to AttendanceCorrectionStatus.APPLIED.name,
                            "appliedByUid" to uid,
                            "appliedAt" to FieldValue.serverTimestamp(),
                            "appliedVersion" to appliedVersion,
                            "payrollImpactStatus" to payrollImpact,
                            "payrollPeriodMonth" to periodMonth,
                            "payrollAdjustmentRefId" to payrollRefId,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                    if (lockSnap.exists()) {
                        @Suppress("UNCHECKED_CAST")
                        val remaining = ((lockSnap.get("activeTypes") as? List<String>).orEmpty()) - request.correctionType
                        tx.update(
                            lockRef,
                            mapOf(
                                "activeTypes" to remaining,
                                "lockVersion" to (lockSnap.getLong("lockVersion") ?: 0L).toInt() + 1,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    }
                    tx.set(
                        db.document(
                            FirestorePaths.attendanceCorrectionRequestHistoryDoc(hId, request.id, IdGenerator.newOperationId("ach")),
                        ),
                        mapOf(
                            "hospitalId" to hId,
                            "requestId" to request.id,
                            "action" to "ATTENDANCE_CORRECTION_APPLIED",
                            "previousStatus" to AttendanceCorrectionStatus.APPLYING.name,
                            "newStatus" to AttendanceCorrectionStatus.APPLIED.name,
                            "actorUid" to uid,
                            "actorRole" to "ADMIN_OR_HR",
                            "actorLabel" to actorLabel.ifBlank { uid },
                            "remarks" to "Applied v$appliedVersion (payroll=$payrollImpact)",
                            "createdAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }.await()

                writeAudit(
                    hospitalId = hId,
                    actorUid = uid,
                    actorRole = "ADMIN_OR_HR",
                    actorLabel = actorLabel,
                    action = "ATTENDANCE_CORRECTION_APPLIED",
                    entityType = "ATTENDANCE_CORRECTION",
                    entityId = request.id,
                    summary = "${request.employeeCode} ${request.attendanceDate} applied v$appliedVersion",
                )
                writeNotification(
                    hospitalId = hId,
                    userId = request.employeeUserId,
                    title = "Attendance Correction Applied",
                    body = "${request.attendanceDate} updated (v$appliedVersion). Original GPS/selfie preserved.",
                    category = CorrectionNotificationCategory.CORRECTION_APPLIED.name,
                )
                AttendanceCorrectionStatus.APPLIED
            } catch (ex: Exception) {
                if (ex is CancellationException) throw ex
                val reason = ex.message?.take(220) ?: "Failed to apply correction"
                runCatching {
                    db.document(FirestorePaths.attendanceCorrectionRequestDoc(hId, request.id)).update(
                        mapOf(
                            "requestStatus" to AttendanceCorrectionStatus.FAILED.name,
                            "failureReason" to reason,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    ).await()
                    db.document(
                        FirestorePaths.attendanceCorrectionRequestHistoryDoc(hId, request.id, IdGenerator.newOperationId("ach")),
                    ).set(
                        mapOf(
                            "hospitalId" to hId,
                            "requestId" to request.id,
                            "action" to "ATTENDANCE_CORRECTION_FAILED",
                            "previousStatus" to AttendanceCorrectionStatus.APPLYING.name,
                            "newStatus" to AttendanceCorrectionStatus.FAILED.name,
                            "actorUid" to uid,
                            "actorRole" to "ADMIN_OR_HR",
                            "actorLabel" to actorLabel.ifBlank { uid },
                            "remarks" to reason,
                            "createdAt" to FieldValue.serverTimestamp(),
                        ),
                    ).await()
                }
                writeAudit(
                    hospitalId = hId,
                    actorUid = uid,
                    actorRole = "ADMIN_OR_HR",
                    actorLabel = actorLabel,
                    action = "ATTENDANCE_CORRECTION_FAILED",
                    entityType = "ATTENDANCE_CORRECTION",
                    entityId = request.id,
                    summary = "Apply failed: $reason",
                )
                writeNotification(
                    hospitalId = hId,
                    userId = request.employeeUserId,
                    title = "Correction Application Failed",
                    body = "${request.attendanceDate}: $reason",
                    category = CorrectionNotificationCategory.CORRECTION_FAILED.name,
                )
                throw ex
            }
        }

    override fun observeAggregateStats(hospitalId: String): Flow<AttendanceCorrectionAggregateStats> {
        val hId = hospitalId.trim()
        if (!IdGenerator.isSafeFirestoreId(hId) || auth.currentUser == null) {
            return flowOf(AttendanceCorrectionAggregateStats())
        }
        return db.document(FirestorePaths.attendanceCorrectionStatsDoc(hId))
            .snapshots()
            .map { snap -> snap.toObject(AttendanceCorrectionAggregateStats::class.java) ?: AttendanceCorrectionAggregateStats() }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(AttendanceCorrectionAggregateStats())
            }
    }

    override suspend fun refreshAggregateStats(
        hospitalId: String,
        requests: List<AttendanceCorrectionRequest>,
    ): Result<AttendanceCorrectionAggregateStats> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.attendanceCorrectionStatsDoc(hospitalId)) {
            val hId = requireHospitalId(hospitalId)
            val m = AttendanceCorrectionPolicy.buildMetrics(requests)
            val stats = AttendanceCorrectionAggregateStats(
                totalRequests = m.totalRequests,
                pendingHrVerification = m.pendingHrVerification,
                pendingAdminApproval = m.pendingAdminApproval,
                approvedRequests = m.approved,
                rejectedRequests = m.rejected,
                appliedCorrections = m.applied,
                failedApplications = m.failed,
            )
            db.document(FirestorePaths.attendanceCorrectionStatsDoc(hId)).set(
                mapOf(
                    "totalRequests" to stats.totalRequests,
                    "pendingHrVerification" to stats.pendingHrVerification,
                    "pendingAdminApproval" to stats.pendingAdminApproval,
                    "approvedRequests" to stats.approvedRequests,
                    "rejectedRequests" to stats.rejectedRequests,
                    "appliedCorrections" to stats.appliedCorrections,
                    "failedApplications" to stats.failedApplications,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            stats
        }

    private suspend fun writeAudit(
        hospitalId: String,
        actorUid: String,
        actorRole: String,
        actorLabel: String,
        action: String,
        entityType: String,
        entityId: String,
        summary: String,
    ) {
        val auditId = IdGenerator.newOperationId("ata")
        db.document(FirestorePaths.attendanceAuditDoc(hospitalId, auditId)).set(
            mapOf(
                "hospitalId" to hospitalId,
                "actorUid" to actorUid,
                "actorRole" to actorRole,
                "actorLabel" to actorLabel.ifBlank { actorUid },
                "action" to action,
                "entityType" to entityType,
                "entityId" to entityId,
                "summary" to summary.take(380),
                "clientOperationId" to auditId,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
    }

    private suspend fun writeNotification(
        hospitalId: String,
        userId: String,
        title: String,
        body: String,
        category: String,
    ) {
        if (userId.isBlank()) return
        runCatching {
            val notifId = IdGenerator.newOperationId("ntf")
            db.collection(FirestorePaths.notifications(hospitalId)).document(notifId).set(
                mapOf(
                    "hospitalId" to hospitalId,
                    "userId" to userId,
                    "title" to title.take(120),
                    "body" to body.take(480),
                    "category" to category,
                    "read" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        }
    }
}
