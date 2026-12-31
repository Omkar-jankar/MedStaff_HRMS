package com.example.repositories

import com.example.data.local.PendingAttendanceDao
import com.example.data.local.PendingAttendanceEntity
import com.example.data.local.PendingAttendanceQueueStatus
import com.example.data.remote.FirestorePaths
import com.example.data.remote.OperationType
import com.example.domain.usecase.AttendancePolicy
import com.example.models.AttendanceAggregateStats
import com.example.models.AttendanceAuditEntry
import com.example.models.AttendanceLocationConfig
import com.example.models.AttendanceLocationStatus
import com.example.models.AttendanceNotificationCategory
import com.example.models.AttendanceRecordStatus
import com.example.models.AttendanceValidationStatus
import com.example.models.Employee
import com.example.models.GeofenceEvaluation
import com.example.models.GpsAttendanceRecord
import com.example.models.HrAccountStatus
import com.example.models.HrPermissions
import com.example.models.LocationReading
import com.example.models.OutdoorDutyFormInput
import com.example.models.OutdoorDutyRequest
import com.example.models.OutdoorDutyStatus
import com.example.models.SelfieUploadStatus
import com.example.models.ShiftAssignment
import com.example.models.ShiftDefinition
import com.example.models.UserRole
import com.example.utils.IdGenerator
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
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

data class AttendanceCallerAccess(
    val uid: String = "",
    val role: UserRole = UserRole.EMPLOYEE,
    val isAdmin: Boolean = false,
    val canManageAttendance: Boolean = false,
    val canManageOutdoorDuty: Boolean = false,
)

interface AttendanceRepository {
    suspend fun fetchCallerAccess(hospitalId: String): Result<AttendanceCallerAccess>

    fun observeLocations(hospitalId: String, activeOnly: Boolean = false): Flow<List<AttendanceLocationConfig>>
    suspend fun saveLocation(
        hospitalId: String,
        existingId: String?,
        config: AttendanceLocationConfig,
        actorLabel: String,
    ): Result<AttendanceLocationConfig>
    suspend fun setLocationStatus(
        hospitalId: String,
        location: AttendanceLocationConfig,
        active: Boolean,
        actorLabel: String,
    ): Result<Unit>

    fun observeHospitalAttendance(hospitalId: String): Flow<List<GpsAttendanceRecord>>
    fun observeMyAttendance(hospitalId: String, userId: String): Flow<List<GpsAttendanceRecord>>
    suspend fun submitCheckIn(
        hospitalId: String,
        employee: Employee,
        attendanceDateIso: String,
        reading: LocationReading,
        evaluation: GeofenceEvaluation,
        hasLiveSelfie: Boolean,
        shiftAssignment: ShiftAssignment?,
        shiftDefinition: ShiftDefinition?,
        dutyRosterId: String?,
        outdoorDutyRequestId: String?,
        actorLabel: String,
    ): Result<GpsAttendanceRecord>
    suspend fun submitCheckOut(
        hospitalId: String,
        employee: Employee,
        existingRecord: GpsAttendanceRecord,
        reading: LocationReading,
        evaluation: GeofenceEvaluation,
        hasLiveSelfie: Boolean,
        shiftDefinition: ShiftDefinition?,
        shiftAssignment: ShiftAssignment?,
        actorLabel: String,
    ): Result<GpsAttendanceRecord>
    suspend fun adminReviewAttendance(
        hospitalId: String,
        record: GpsAttendanceRecord,
        newStatus: AttendanceRecordStatus,
        newValidationStatus: AttendanceValidationStatus,
        note: String,
        actorLabel: String,
    ): Result<Unit>

    fun observeOutdoorDutyRequests(hospitalId: String): Flow<List<OutdoorDutyRequest>>
    fun observeMyOutdoorDutyRequests(hospitalId: String, userId: String): Flow<List<OutdoorDutyRequest>>
    suspend fun submitOutdoorDutyRequest(
        hospitalId: String,
        employee: Employee,
        input: OutdoorDutyFormInput,
        reading: LocationReading,
        evaluation: GeofenceEvaluation,
        hasLiveSelfie: Boolean,
        actorLabel: String,
    ): Result<OutdoorDutyRequest>
    suspend fun reviewOutdoorDutyRequest(
        hospitalId: String,
        request: OutdoorDutyRequest,
        approve: Boolean,
        reviewNote: String,
        actorLabel: String,
    ): Result<Unit>
    suspend fun cancelOutdoorDutyRequest(
        hospitalId: String,
        request: OutdoorDutyRequest,
        actorLabel: String,
    ): Result<Unit>

    fun observeAuditEntries(hospitalId: String): Flow<List<AttendanceAuditEntry>>
    fun observeAggregateStats(hospitalId: String): Flow<AttendanceAggregateStats>
    suspend fun refreshAggregateStats(
        hospitalId: String,
        recordsToday: List<GpsAttendanceRecord>,
        pendingOutdoorCount: Int,
        activeLocationsCount: Int,
    ): Result<AttendanceAggregateStats>

    // Room-backed offline pending queue (never marked validated)
    fun observeOfflineQueue(hospitalId: String, userId: String): Flow<List<PendingAttendanceEntity>>
    suspend fun enqueueOfflineAttempt(
        hospitalId: String,
        employeeId: String,
        userId: String,
        actionType: String,
        attendanceDateIso: String,
        reading: LocationReading,
        maxLocationAgeSeconds: Int,
        note: String,
    ): Result<Boolean>
    suspend fun revalidateAndFlagStaleOfflineQueue(
        hospitalId: String,
        userId: String,
        nowEpochMs: Long,
    ): Result<Int>
    suspend fun discardOfflineEntry(localId: Long): Result<Unit>
}

class FirebaseAttendanceRepository(
    db: FirebaseFirestore,
    auth: FirebaseAuth,
    private val pendingDao: PendingAttendanceDao? = null,
) : BaseHospitalRepository(db, auth), AttendanceRepository {

    override suspend fun fetchCallerAccess(hospitalId: String): Result<AttendanceCallerAccess> =
        executeFirestoreCall(OperationType.GET, FirestorePaths.hrAccounts(hospitalId)) {
            val uid = requireUserId()
            val hId = requireHospitalId(hospitalId)
            val userSnap = db.document(FirestorePaths.userDoc(uid)).get(Source.SERVER).await()
            val role = UserRole.fromRaw(userSnap.getString("role"))
            if (userSnap.getBoolean("active") != true) {
                return@executeFirestoreCall AttendanceCallerAccess(uid = uid, role = role)
            }
            when (role) {
                UserRole.HOSPITAL_ADMIN -> AttendanceCallerAccess(
                    uid = uid,
                    role = role,
                    isAdmin = true,
                    canManageAttendance = true,
                    canManageOutdoorDuty = true,
                )
                UserRole.HR_MANAGER -> {
                    val hrSnap = db.document(FirestorePaths.hrAccountDoc(hId, uid)).get(Source.SERVER).await()
                    val active = hrSnap.getBoolean("active") == true &&
                        HrAccountStatus.fromRaw(hrSnap.getString("status")) == HrAccountStatus.ACTIVE
                    @Suppress("UNCHECKED_CAST")
                    val perms = HrPermissions.fromMap(hrSnap.get("permissions") as? Map<String, Boolean>)
                    AttendanceCallerAccess(
                        uid = uid,
                        role = role,
                        isAdmin = false,
                        canManageAttendance = active && perms.attendanceMgmt,
                        canManageOutdoorDuty = active && perms.outdoorDutyMgmt,
                    )
                }
                else -> AttendanceCallerAccess(uid = uid, role = role)
            }
        }

    override fun observeLocations(hospitalId: String, activeOnly: Boolean): Flow<List<AttendanceLocationConfig>> {
        val hId = hospitalId.trim()
        if (!IdGenerator.isSafeFirestoreId(hId) || auth.currentUser == null) return flowOf(emptyList())
        var q: Query = db.collection(FirestorePaths.attendanceLocations(hId))
        if (activeOnly) {
            q = q.whereEqualTo("active", true)
        }
        return q.snapshots()
            .map { snap ->
                snap.documents.mapNotNull { it.toObject(AttendanceLocationConfig::class.java) }
                    .sortedBy { it.name.lowercase() }
            }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override suspend fun saveLocation(
        hospitalId: String,
        existingId: String?,
        config: AttendanceLocationConfig,
        actorLabel: String,
    ): Result<AttendanceLocationConfig> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.attendanceLocations(hospitalId)) {
            val uid = requireUserId()
            val hId = requireHospitalId(hospitalId)
            val id = existingId?.takeIf { IdGenerator.isSafeFirestoreId(it) }
                ?: IdGenerator.newOperationId("loc")
            val docRef = db.document(FirestorePaths.attendanceLocationDoc(hId, id))
            val isCreate = existingId.isNullOrBlank()
            val payload = hashMapOf<String, Any?>(
                "hospitalId" to hId,
                "name" to config.name.trim(),
                "addressLabel" to config.addressLabel.trim(),
                "latitude" to config.latitude,
                "longitude" to config.longitude,
                "geofenceRadiusMeters" to config.geofenceRadiusMeters,
                "maxAccuracyMeters" to config.maxAccuracyMeters,
                "maxLocationAgeSeconds" to config.maxLocationAgeSeconds,
                "requireLiveSelfie" to config.requireLiveSelfie,
                "blockMockLocations" to config.blockMockLocations,
                "allowOutdoorDuty" to config.allowOutdoorDuty,
                "operatingStartLocal" to config.operatingStartLocal,
                "operatingEndLocal" to config.operatingEndLocal,
                "hospitalTimezone" to config.hospitalTimezone,
                "status" to if (config.active) AttendanceLocationStatus.ACTIVE.name else AttendanceLocationStatus.INACTIVE.name,
                "active" to config.active,
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (isCreate) {
                payload["createdByUid"] = uid
                payload["createdAt"] = FieldValue.serverTimestamp()
                docRef.set(payload).await()
            } else {
                docRef.update(payload).await()
            }
            writeAudit(
                hospitalId = hId,
                actorUid = uid,
                actorRole = "HOSPITAL_ADMIN",
                actorLabel = actorLabel,
                action = if (isCreate) "ATTENDANCE_LOCATION_CREATED" else "ATTENDANCE_LOCATION_UPDATED",
                entityType = "ATTENDANCE_LOCATION",
                entityId = id,
                summary = "${config.name} radius=${config.geofenceRadiusMeters}m",
            )
            config.copy(id = id, hospitalId = hId, updatedByUid = uid)
        }

    override suspend fun setLocationStatus(
        hospitalId: String,
        location: AttendanceLocationConfig,
        active: Boolean,
        actorLabel: String,
    ): Result<Unit> =
        executeFirestoreCall(OperationType.UPDATE, FirestorePaths.attendanceLocationDoc(hospitalId, location.id)) {
            val uid = requireUserId()
            val hId = requireHospitalId(hospitalId)
            val status = if (active) AttendanceLocationStatus.ACTIVE.name else AttendanceLocationStatus.INACTIVE.name
            db.document(FirestorePaths.attendanceLocationDoc(hId, location.id)).update(
                mapOf(
                    "active" to active,
                    "status" to status,
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            writeAudit(
                hospitalId = hId,
                actorUid = uid,
                actorRole = "HOSPITAL_ADMIN",
                actorLabel = actorLabel,
                action = if (active) "ATTENDANCE_LOCATION_ACTIVATED" else "ATTENDANCE_LOCATION_DEACTIVATED",
                entityType = "ATTENDANCE_LOCATION",
                entityId = location.id,
                summary = "${location.name} -> $status",
            )
        }

    override fun observeHospitalAttendance(hospitalId: String): Flow<List<GpsAttendanceRecord>> {
        val hId = hospitalId.trim()
        if (!IdGenerator.isSafeFirestoreId(hId) || auth.currentUser == null) return flowOf(emptyList())
        return db.collection(FirestorePaths.attendance(hId))
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .limit(250)
            .snapshots(com.google.firebase.firestore.MetadataChanges.INCLUDE)
            .map { snap ->
                snap.documents.mapNotNull { it.toGpsAttendance() }
            }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override fun observeMyAttendance(hospitalId: String, userId: String): Flow<List<GpsAttendanceRecord>> {
        val hId = hospitalId.trim()
        val uid = userId.trim()
        if (!IdGenerator.isSafeFirestoreId(hId) || uid.isBlank() || auth.currentUser == null) return flowOf(emptyList())
        return db.collection(FirestorePaths.attendance(hId))
            .whereEqualTo("userId", uid)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { it.toGpsAttendance() }
                    .sortedByDescending { it.effectiveDateIso() }
            }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override suspend fun submitCheckIn(
        hospitalId: String,
        employee: Employee,
        attendanceDateIso: String,
        reading: LocationReading,
        evaluation: GeofenceEvaluation,
        hasLiveSelfie: Boolean,
        shiftAssignment: ShiftAssignment?,
        shiftDefinition: ShiftDefinition?,
        dutyRosterId: String?,
        outdoorDutyRequestId: String?,
        actorLabel: String,
    ): Result<GpsAttendanceRecord> =
        executeFirestoreCall(OperationType.CREATE, FirestorePaths.attendance(hospitalId)) {
            val uid = requireUserId()
            val hId = requireHospitalId(hospitalId)
            require(employee.hospitalId == hId) { "Cross-hospital attendance attempt blocked." }
            require(employee.isRecordActive()) { "Inactive employees cannot check in." }
            if (outdoorDutyRequestId.isNullOrBlank()) {
                require(evaluation.isValid) { evaluation.failureReason ?: "Location failed geofence validation." }
            }
            val docId = AttendancePolicy.makeIdempotencyKey(hId, employee.id, attendanceDateIso, "day")
            val opId = AttendancePolicy.makeIdempotencyKey(hId, employee.id, attendanceDateIso, "in")
            val docRef = db.document(FirestorePaths.attendanceDoc(hId, docId))

            val existing = docRef.get(Source.SERVER).await()
            if (existing.exists() && existing.getTimestamp("checkInTime") != null) {
                throw IllegalStateException("Duplicate Check In blocked for $attendanceDateIso.")
            }

            val tz = evaluation.matchedLocation?.hospitalTimezone
                ?: shiftDefinition?.hospitalTimezone
                ?: shiftAssignment?.hospitalTimezone
                ?: "Asia/Kolkata"
            val timing = AttendancePolicy.evaluateShiftTiming(
                checkInEpochMs = System.currentTimeMillis(),
                checkOutEpochMs = null,
                attendanceDateIso = attendanceDateIso,
                shift = shiftDefinition,
                assignment = shiftAssignment,
                timezoneId = tz,
            )
            val selfieStatus = if (hasLiveSelfie) SelfieUploadStatus.PENDING_STORAGE.name else SelfieUploadStatus.NONE.name

            val payload = hashMapOf<String, Any?>(
                "hospitalId" to hId,
                "employeeId" to employee.id,
                "employeeCode" to employee.employeeCode,
                "employeeName" to employee.fullName,
                "userId" to uid,
                "departmentId" to employee.departmentId.ifBlank { null },
                "attendanceDate" to attendanceDateIso,
                "attendanceDateIso" to attendanceDateIso,
                "shiftId" to (shiftDefinition?.id ?: shiftAssignment?.shiftId),
                "shiftCode" to (shiftDefinition?.shiftCode ?: shiftAssignment?.shiftCode),
                "shiftName" to (shiftDefinition?.name ?: shiftAssignment?.shiftName),
                "shiftStartLocal" to (shiftDefinition?.startTimeLocal ?: shiftAssignment?.startTimeLocal),
                "shiftEndLocal" to (shiftDefinition?.endTimeLocal ?: shiftAssignment?.endTimeLocal),
                "shiftOvernight" to (shiftDefinition?.overnight ?: shiftAssignment?.overnight ?: false),
                "dutyRosterId" to dutyRosterId,
                "checkInTime" to FieldValue.serverTimestamp(),
                "checkInAt" to FieldValue.serverTimestamp(),
                "checkInLatitude" to reading.latitude,
                "checkInLongitude" to reading.longitude,
                "checkInAccuracy" to reading.accuracyMeters.toDouble(),
                "checkInDistance" to (evaluation.distanceMeters ?: 0.0),
                "checkInSelfieStatus" to selfieStatus,
                "checkOutSelfieStatus" to SelfieUploadStatus.NONE.name,
                "checkInLocationId" to evaluation.matchedLocation?.id,
                "checkInRiskFlags" to evaluation.riskFlags,
                "checkOutRiskFlags" to emptyList<String>(),
                "selfieLivenessStatus" to "NOT_CONFIGURED",
                // Never auto-mark PRESENT before validation!
                "attendanceStatus" to AttendanceRecordStatus.PENDING_VALIDATION.name,
                "status" to AttendanceRecordStatus.PENDING_VALIDATION.name,
                "validationStatus" to AttendanceValidationStatus.PENDING_BACKEND_VALIDATION.name,
                "suggestedPolicyStatus" to if (timing.lateMinutes > 0) AttendanceRecordStatus.LATE.name else AttendanceRecordStatus.PRESENT.name,
                "workingMinutes" to 0,
                "lateMinutes" to timing.lateMinutes,
                "outdoorDutyRequestId" to outdoorDutyRequestId,
                "timezoneId" to tz,
                "clientOperationId" to opId,
                "updatedByUid" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }

            docRef.set(payload).await()
            writeAudit(
                hospitalId = hId,
                actorUid = uid,
                actorRole = "EMPLOYEE",
                actorLabel = actorLabel,
                action = "ATTENDANCE_CHECK_IN",
                entityType = "ATTENDANCE",
                entityId = docId,
                summary = "Check-in $attendanceDateIso dist=${evaluation.distanceMeters?.toInt() ?: 0}m selfie=$selfieStatus",
            )
            GpsAttendanceRecord(
                id = docId,
                hospitalId = hId,
                employeeId = employee.id,
                employeeCode = employee.employeeCode,
                employeeName = employee.fullName,
                userId = uid,
                attendanceDate = attendanceDateIso,
                attendanceDateIso = attendanceDateIso,
                shiftId = shiftDefinition?.id ?: shiftAssignment?.shiftId,
                shiftCode = shiftDefinition?.shiftCode ?: shiftAssignment?.shiftCode,
                shiftName = shiftDefinition?.name ?: shiftAssignment?.shiftName,
                checkInLatitude = reading.latitude,
                checkInLongitude = reading.longitude,
                checkInAccuracy = reading.accuracyMeters.toDouble(),
                checkInDistance = evaluation.distanceMeters,
                checkInSelfieStatus = selfieStatus,
                attendanceStatus = AttendanceRecordStatus.PENDING_VALIDATION.name,
                status = AttendanceRecordStatus.PENDING_VALIDATION.name,
                validationStatus = AttendanceValidationStatus.PENDING_BACKEND_VALIDATION.name,
                lateMinutes = timing.lateMinutes,
                clientOperationId = opId,
            )
        }

    override suspend fun submitCheckOut(
        hospitalId: String,
        employee: Employee,
        existingRecord: GpsAttendanceRecord,
        reading: LocationReading,
        evaluation: GeofenceEvaluation,
        hasLiveSelfie: Boolean,
        shiftDefinition: ShiftDefinition?,
        shiftAssignment: ShiftAssignment?,
        actorLabel: String,
    ): Result<GpsAttendanceRecord> =
        executeFirestoreCall(OperationType.UPDATE, FirestorePaths.attendanceDoc(hospitalId, existingRecord.id)) {
            val uid = requireUserId()
            val hId = requireHospitalId(hospitalId)
            require(employee.hospitalId == hId) { "Cross-hospital attendance attempt blocked." }
            require(existingRecord.hasCheckIn()) { "Check Out blocked: no valid Check In found." }
            require(!existingRecord.hasCheckOut()) { "Duplicate Check Out blocked." }
            if (existingRecord.outdoorDutyRequestId.isNullOrBlank()) {
                require(evaluation.isValid) { evaluation.failureReason ?: "Location failed geofence validation." }
            }

            val opId = AttendancePolicy.makeIdempotencyKey(hId, employee.id, existingRecord.effectiveDateIso(), "out")
            val selfieStatus = if (hasLiveSelfie) SelfieUploadStatus.PENDING_STORAGE.name else SelfieUploadStatus.NONE.name
            val checkInMs = existingRecord.checkInTime?.toDate()?.time ?: System.currentTimeMillis()
            val timing = AttendancePolicy.evaluateShiftTiming(
                checkInEpochMs = checkInMs,
                checkOutEpochMs = System.currentTimeMillis(),
                attendanceDateIso = existingRecord.effectiveDateIso(),
                shift = shiftDefinition,
                assignment = shiftAssignment,
                timezoneId = existingRecord.timezoneId,
            )

            val updates = hashMapOf<String, Any?>(
                "checkOutTime" to FieldValue.serverTimestamp(),
                "checkOutAt" to FieldValue.serverTimestamp(),
                "checkOutLatitude" to reading.latitude,
                "checkOutLongitude" to reading.longitude,
                "checkOutAccuracy" to reading.accuracyMeters.toDouble(),
                "checkOutDistance" to (evaluation.distanceMeters ?: 0.0),
                "checkOutSelfieStatus" to selfieStatus,
                "checkOutLocationId" to evaluation.matchedLocation?.id,
                "checkOutRiskFlags" to evaluation.riskFlags,
                "workingMinutes" to timing.workingMinutes,
                "suggestedPolicyStatus" to timing.suggestedStatus.name,
                "checkOutClientOperationId" to opId,
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }

            db.document(FirestorePaths.attendanceDoc(hId, existingRecord.id)).update(updates).await()
            writeAudit(
                hospitalId = hId,
                actorUid = uid,
                actorRole = "EMPLOYEE",
                actorLabel = actorLabel,
                action = "ATTENDANCE_CHECK_OUT",
                entityType = "ATTENDANCE",
                entityId = existingRecord.id,
                summary = "Check-out ${existingRecord.effectiveDateIso()} worked=${timing.workingMinutes}m dist=${evaluation.distanceMeters?.toInt() ?: 0}m",
            )
            existingRecord.copy(
                checkOutLatitude = reading.latitude,
                checkOutLongitude = reading.longitude,
                checkOutAccuracy = reading.accuracyMeters.toDouble(),
                checkOutDistance = evaluation.distanceMeters,
                checkOutSelfieStatus = selfieStatus,
                workingMinutes = timing.workingMinutes,
                checkOutClientOperationId = opId,
            )
        }

    override suspend fun adminReviewAttendance(
        hospitalId: String,
        record: GpsAttendanceRecord,
        newStatus: AttendanceRecordStatus,
        newValidationStatus: AttendanceValidationStatus,
        note: String,
        actorLabel: String,
    ): Result<Unit> =
        executeFirestoreCall(OperationType.UPDATE, FirestorePaths.attendanceDoc(hospitalId, record.id)) {
            val uid = requireUserId()
            val hId = requireHospitalId(hospitalId)
            val cleanNote = note.trim()
            require(cleanNote.length >= 3) { "Please provide a review note (at least 3 characters)." }

            val legacyStatus = when (newStatus) {
                AttendanceRecordStatus.PRESENT, AttendanceRecordStatus.LATE -> "PRESENT"
                AttendanceRecordStatus.HALF_DAY -> "HALF_DAY"
                AttendanceRecordStatus.ABSENT, AttendanceRecordStatus.REJECTED -> "ABSENT"
                else -> newStatus.name
            }
            db.document(FirestorePaths.attendanceDoc(hId, record.id)).update(
                mapOf(
                    "attendanceStatus" to newStatus.name,
                    "status" to legacyStatus,
                    "validationStatus" to newValidationStatus.name,
                    "validationNote" to cleanNote,
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            writeAudit(
                hospitalId = hId,
                actorUid = uid,
                actorRole = "ADMIN_OR_HR",
                actorLabel = actorLabel,
                action = "ATTENDANCE_REVIEWED",
                entityType = "ATTENDANCE",
                entityId = record.id,
                summary = "${record.employeeCode} ${record.effectiveDateIso()} -> ${newStatus.name} (${newValidationStatus.name})",
            )
            val notifCategory = when (newStatus) {
                AttendanceRecordStatus.REJECTED -> AttendanceNotificationCategory.ATTENDANCE_REJECTED.name
                AttendanceRecordStatus.LATE -> AttendanceNotificationCategory.ATTENDANCE_LATE.name
                AttendanceRecordStatus.INCOMPLETE -> AttendanceNotificationCategory.ATTENDANCE_MISSING_CHECKOUT.name
                else -> AttendanceNotificationCategory.ATTENDANCE_VALIDATED.name
            }
            if (record.userId.isNotBlank()) {
                writeNotification(
                    hospitalId = hId,
                    userId = record.userId,
                    title = "Attendance ${newStatus.label}",
                    body = "${record.effectiveDateIso()}: $cleanNote",
                    category = notifCategory,
                )
            }
        }

    override fun observeOutdoorDutyRequests(hospitalId: String): Flow<List<OutdoorDutyRequest>> {
        val hId = hospitalId.trim()
        if (!IdGenerator.isSafeFirestoreId(hId) || auth.currentUser == null) return flowOf(emptyList())
        return db.collection(FirestorePaths.outdoorDutyRequests(hId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(200)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(OutdoorDutyRequest::class.java) } }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override fun observeMyOutdoorDutyRequests(hospitalId: String, userId: String): Flow<List<OutdoorDutyRequest>> {
        val hId = hospitalId.trim()
        val uid = userId.trim()
        if (!IdGenerator.isSafeFirestoreId(hId) || uid.isBlank() || auth.currentUser == null) return flowOf(emptyList())
        return db.collection(FirestorePaths.outdoorDutyRequests(hId))
            .whereEqualTo("employeeUserId", uid)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { it.toObject(OutdoorDutyRequest::class.java) }
                    .sortedByDescending { it.dutyDateIso }
            }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override suspend fun submitOutdoorDutyRequest(
        hospitalId: String,
        employee: Employee,
        input: OutdoorDutyFormInput,
        reading: LocationReading,
        evaluation: GeofenceEvaluation,
        hasLiveSelfie: Boolean,
        actorLabel: String,
    ): Result<OutdoorDutyRequest> =
        executeFirestoreCall(OperationType.CREATE, FirestorePaths.outdoorDutyRequests(hospitalId)) {
            val uid = requireUserId()
            val hId = requireHospitalId(hospitalId)
            require(employee.hospitalId == hId) { "Cross-hospital outdoor duty blocked." }
            require(employee.isRecordActive()) { "Inactive employees cannot request outdoor duty." }
            require(evaluation.isValid) { evaluation.failureReason ?: "GPS validation failed." }
            require(hasLiveSelfie) { "Live in-app selfie is required for Outdoor Duty requests." }

            val reqId = IdGenerator.newOperationId("odr")
            val opId = AttendancePolicy.makeIdempotencyKey(hId, employee.id, input.dutyDateIso.trim(), "odr_$reqId")
            val payload = hashMapOf<String, Any?>(
                "hospitalId" to hId,
                "employeeId" to employee.id,
                "employeeCode" to employee.employeeCode,
                "employeeName" to employee.fullName,
                "employeeUserId" to uid,
                "departmentId" to employee.departmentId.ifBlank { null },
                "dutyDateIso" to input.dutyDateIso.trim(),
                "plannedStartLocal" to input.plannedStartLocal.trim(),
                "plannedEndLocal" to input.plannedEndLocal.trim(),
                "reason" to input.reason.trim(),
                "destination" to input.destination.trim(),
                "workDescription" to input.workDescription.trim(),
                "latitude" to reading.latitude,
                "longitude" to reading.longitude,
                "accuracyMeters" to reading.accuracyMeters.toDouble(),
                "locationAgeSeconds" to (evaluation.locationAgeSeconds ?: 0L),
                "mockLocationDetected" to reading.isMockLocation,
                "riskFlags" to evaluation.riskFlags,
                "selfieStatus" to SelfieUploadStatus.PENDING_STORAGE.name,
                "selfieLivenessStatus" to "NOT_CONFIGURED",
                "status" to OutdoorDutyStatus.PENDING.name,
                "validationStatus" to AttendanceValidationStatus.PENDING_BACKEND_VALIDATION.name,
                "clientOperationId" to opId,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }

            db.document(FirestorePaths.outdoorDutyRequestDoc(hId, reqId)).set(payload).await()
            writeAudit(
                hospitalId = hId,
                actorUid = uid,
                actorRole = "EMPLOYEE",
                actorLabel = actorLabel,
                action = "OUTDOOR_DUTY_SUBMITTED",
                entityType = "OUTDOOR_DUTY",
                entityId = reqId,
                summary = "Outdoor duty ${input.dutyDateIso} -> ${input.destination}",
            )
            OutdoorDutyRequest(
                id = reqId,
                hospitalId = hId,
                employeeId = employee.id,
                employeeCode = employee.employeeCode,
                employeeName = employee.fullName,
                employeeUserId = uid,
                dutyDateIso = input.dutyDateIso.trim(),
                plannedStartLocal = input.plannedStartLocal.trim(),
                plannedEndLocal = input.plannedEndLocal.trim(),
                reason = input.reason.trim(),
                destination = input.destination.trim(),
                workDescription = input.workDescription.trim(),
                latitude = reading.latitude,
                longitude = reading.longitude,
                accuracyMeters = reading.accuracyMeters.toDouble(),
                selfieStatus = SelfieUploadStatus.PENDING_STORAGE.name,
                status = OutdoorDutyStatus.PENDING.name,
                clientOperationId = opId,
            )
        }

    override suspend fun reviewOutdoorDutyRequest(
        hospitalId: String,
        request: OutdoorDutyRequest,
        approve: Boolean,
        reviewNote: String,
        actorLabel: String,
    ): Result<Unit> =
        executeFirestoreCall(OperationType.UPDATE, FirestorePaths.outdoorDutyRequestDoc(hospitalId, request.id)) {
            val uid = requireUserId()
            val hId = requireHospitalId(hospitalId)
            require(request.employeeUserId != uid) { "Self-approval is blocked. Another authorized manager must review this request." }
            val cleanNote = reviewNote.trim()
            require(cleanNote.length >= 3) { "Review note must be at least 3 characters." }

            val newStatus = if (approve) OutdoorDutyStatus.APPROVED.name else OutdoorDutyStatus.REJECTED.name
            db.document(FirestorePaths.outdoorDutyRequestDoc(hId, request.id)).update(
                mapOf(
                    "status" to newStatus,
                    "reviewedByUid" to uid,
                    "reviewedByLabel" to actorLabel,
                    "reviewNote" to cleanNote,
                    "reviewedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            writeAudit(
                hospitalId = hId,
                actorUid = uid,
                actorRole = "ADMIN_OR_HR",
                actorLabel = actorLabel,
                action = if (approve) "OUTDOOR_DUTY_APPROVED" else "OUTDOOR_DUTY_REJECTED",
                entityType = "OUTDOOR_DUTY",
                entityId = request.id,
                summary = "${request.employeeCode} ${request.dutyDateIso} -> $newStatus",
            )
            if (request.employeeUserId.isNotBlank()) {
                writeNotification(
                    hospitalId = hId,
                    userId = request.employeeUserId,
                    title = if (approve) "Outdoor Duty Approved" else "Outdoor Duty Rejected",
                    body = "${request.dutyDateIso} (${request.destination}): $cleanNote",
                    category = if (approve) {
                        AttendanceNotificationCategory.OUTDOOR_DUTY_APPROVED.name
                    } else {
                        AttendanceNotificationCategory.OUTDOOR_DUTY_REJECTED.name
                    },
                )
            }
        }

    override suspend fun cancelOutdoorDutyRequest(
        hospitalId: String,
        request: OutdoorDutyRequest,
        actorLabel: String,
    ): Result<Unit> =
        executeFirestoreCall(OperationType.UPDATE, FirestorePaths.outdoorDutyRequestDoc(hospitalId, request.id)) {
            val uid = requireUserId()
            val hId = requireHospitalId(hospitalId)
            require(request.isPending()) { "Only pending requests can be cancelled." }
            db.document(FirestorePaths.outdoorDutyRequestDoc(hId, request.id)).update(
                mapOf(
                    "status" to OutdoorDutyStatus.CANCELLED.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            writeAudit(
                hospitalId = hId,
                actorUid = uid,
                actorRole = "EMPLOYEE",
                actorLabel = actorLabel,
                action = "OUTDOOR_DUTY_CANCELLED",
                entityType = "OUTDOOR_DUTY",
                entityId = request.id,
                summary = "Cancelled ${request.dutyDateIso}",
            )
        }

    override fun observeAuditEntries(hospitalId: String): Flow<List<AttendanceAuditEntry>> {
        val hId = hospitalId.trim()
        if (!IdGenerator.isSafeFirestoreId(hId) || auth.currentUser == null) return flowOf(emptyList())
        return db.collection(FirestorePaths.attendanceAudit(hId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(AttendanceAuditEntry::class.java) } }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override fun observeAggregateStats(hospitalId: String): Flow<AttendanceAggregateStats> {
        val hId = hospitalId.trim()
        if (!IdGenerator.isSafeFirestoreId(hId) || auth.currentUser == null) return flowOf(AttendanceAggregateStats())
        return db.document(FirestorePaths.attendanceStatsDoc(hId))
            .snapshots()
            .map { snap -> snap.toObject(AttendanceAggregateStats::class.java) ?: AttendanceAggregateStats() }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(AttendanceAggregateStats())
            }
    }

    override suspend fun refreshAggregateStats(
        hospitalId: String,
        recordsToday: List<GpsAttendanceRecord>,
        pendingOutdoorCount: Int,
        activeLocationsCount: Int,
    ): Result<AttendanceAggregateStats> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.attendanceStatsDoc(hospitalId)) {
            val hId = requireHospitalId(hospitalId)
            val stats = AttendanceAggregateStats(
                totalRecordsToday = recordsToday.size,
                presentToday = recordsToday.count { it.parsedAttendanceStatus() == AttendanceRecordStatus.PRESENT },
                lateToday = recordsToday.count { it.parsedAttendanceStatus() == AttendanceRecordStatus.LATE || it.lateMinutes > 0 },
                incompleteToday = recordsToday.count { it.hasCheckIn() && !it.hasCheckOut() },
                pendingValidation = recordsToday.count { it.parsedAttendanceStatus() == AttendanceRecordStatus.PENDING_VALIDATION },
                pendingOutdoorDuty = pendingOutdoorCount,
                activeLocations = activeLocationsCount,
            )
            db.document(FirestorePaths.attendanceStatsDoc(hId)).set(
                mapOf(
                    "totalRecordsToday" to stats.totalRecordsToday,
                    "presentToday" to stats.presentToday,
                    "lateToday" to stats.lateToday,
                    "incompleteToday" to stats.incompleteToday,
                    "pendingValidation" to stats.pendingValidation,
                    "pendingOutdoorDuty" to stats.pendingOutdoorDuty,
                    "activeLocations" to stats.activeLocations,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            stats
        }

    override fun observeOfflineQueue(hospitalId: String, userId: String): Flow<List<PendingAttendanceEntity>> =
        pendingDao?.observePendingForUser(hospitalId, userId) ?: flowOf(emptyList())

    override suspend fun enqueueOfflineAttempt(
        hospitalId: String,
        employeeId: String,
        userId: String,
        actionType: String,
        attendanceDateIso: String,
        reading: LocationReading,
        maxLocationAgeSeconds: Int,
        note: String,
    ): Result<Boolean> = runCatching {
        val dao = pendingDao ?: return Result.failure(IllegalStateException("Local offline queue unavailable."))
        val key = AttendancePolicy.makeIdempotencyKey(hospitalId, employeeId, attendanceDateIso, actionType.lowercase())
        val inserted = dao.enqueueIfAbsent(
            PendingAttendanceEntity(
                idempotencyKey = key,
                hospitalId = hospitalId,
                employeeId = employeeId,
                userId = userId,
                actionType = actionType,
                attendanceDateIso = attendanceDateIso,
                latitude = reading.latitude,
                longitude = reading.longitude,
                accuracyMeters = reading.accuracyMeters,
                gpsTimestampEpochMs = reading.timestampEpochMs,
                maxLocationAgeSeconds = maxLocationAgeSeconds,
                note = note.trim(),
                queueStatus = PendingAttendanceQueueStatus.PENDING_ONLINE_REVALIDATION.name,
                createdAtEpochMs = System.currentTimeMillis(),
            ),
        )
        inserted != -1L
    }

    override suspend fun revalidateAndFlagStaleOfflineQueue(
        hospitalId: String,
        userId: String,
        nowEpochMs: Long,
    ): Result<Int> = runCatching {
        val dao = pendingDao ?: return Result.success(0)
        val pending = dao.getPendingForUser(hospitalId, userId)
        var flagged = 0
        for (item in pending) {
            val ageSec = ((nowEpochMs - item.gpsTimestampEpochMs).coerceAtLeast(0L)) / 1000L
            if (ageSec > item.maxLocationAgeSeconds) {
                dao.updateStatus(item.localId, PendingAttendanceQueueStatus.EXPIRED_STALE_GPS.name)
                flagged++
            }
        }
        flagged
    }

    override suspend fun discardOfflineEntry(localId: Long): Result<Unit> = runCatching {
        pendingDao?.deleteById(localId)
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

    private fun DocumentSnapshot.toGpsAttendance(): GpsAttendanceRecord? =
        runCatching {
            val obj = toObject(GpsAttendanceRecord::class.java) ?: return@runCatching null
            val fallbackIn: Timestamp? = obj.checkInTime ?: getTimestamp("checkInAt")
            val fallbackOut: Timestamp? = obj.checkOutTime ?: getTimestamp("checkOutAt")
            obj.copy(
                attendanceDate = obj.attendanceDate.ifBlank { obj.attendanceDateIso },
                attendanceDateIso = obj.attendanceDateIso.ifBlank { obj.attendanceDate },
                checkInTime = fallbackIn,
                checkOutTime = fallbackOut,
            )
        }.getOrNull()
}
