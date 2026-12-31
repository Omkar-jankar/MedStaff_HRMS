package com.example.repositories

import com.example.data.remote.FirestorePaths
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.domain.usecase.OutdoorDutyManagementPolicy
import com.example.models.AttendanceValidationStatus
import com.example.models.Employee
import com.example.models.GeofenceEvaluation
import com.example.models.HrAccount
import com.example.models.HrPermissions
import com.example.models.LocationReading
import com.example.models.OutdoorDutyAggregateStats
import com.example.models.OutdoorDutyAuditEntry
import com.example.models.OutdoorDutyAuditEventType
import com.example.models.OutdoorDutyCompletionStatus
import com.example.models.OutdoorDutyEvidenceRecord
import com.example.models.OutdoorDutyEvidenceType
import com.example.models.OutdoorDutyHistoryEntry
import com.example.models.OutdoorDutyImpactAssessment
import com.example.models.OutdoorDutyNotificationCategory
import com.example.models.OutdoorDutyPolicyConfig
import com.example.models.OutdoorDutyPolicyFormInput
import com.example.models.OutdoorDutyRequest
import com.example.models.OutdoorDutyRequestFormInput
import com.example.models.OutdoorDutyWorkflowStatus
import com.example.models.SelfieUploadStatus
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
import java.time.Duration
import java.time.LocalDateTime

data class OutdoorDutyCallerAccess(
    val uid: String = "",
    val role: UserRole = UserRole.EMPLOYEE,
    val isAdmin: Boolean = false,
    val canManagePolicies: Boolean = false,
    val canManageRequests: Boolean = false,
    val canApprove: Boolean = false,
    val canViewReports: Boolean = false,
    val legacyOutdoorDutyMgmt: Boolean = false,
) {
    val canOpenAdminWorkspace: Boolean
        get() = isAdmin || canManagePolicies || canManageRequests || canApprove || canViewReports || legacyOutdoorDutyMgmt
    val canViewEvidenceMetadata: Boolean
        get() = isAdmin || canApprove || canManageRequests || legacyOutdoorDutyMgmt
}

interface OutdoorDutyManagementRepository {
    suspend fun fetchCallerAccess(hospitalId: String): Result<OutdoorDutyCallerAccess>

    fun observePolicy(hospitalId: String): Flow<OutdoorDutyPolicyConfig?>
    suspend fun savePolicy(
        hospitalId: String,
        input: OutdoorDutyPolicyFormInput,
        existingPolicy: OutdoorDutyPolicyConfig?,
        actorLabel: String,
    ): Result<OutdoorDutyPolicyConfig>

    fun observeAllRequests(hospitalId: String): Flow<List<OutdoorDutyRequest>>
    fun observeMyRequests(hospitalId: String, userId: String): Flow<List<OutdoorDutyRequest>>
    fun observeRequestHistory(hospitalId: String, requestId: String): Flow<List<OutdoorDutyHistoryEntry>>
    fun observeEvidence(hospitalId: String): Flow<List<OutdoorDutyEvidenceRecord>>
    fun observeAudit(hospitalId: String): Flow<List<OutdoorDutyAuditEntry>>
    fun observeAggregateStats(hospitalId: String): Flow<OutdoorDutyAggregateStats>

    suspend fun refreshAggregateStats(
        hospitalId: String,
        requests: List<OutdoorDutyRequest>,
        policy: OutdoorDutyPolicyConfig?,
    ): Result<OutdoorDutyAggregateStats>

    suspend fun submitRequest(
        hospitalId: String,
        employee: Employee,
        input: OutdoorDutyRequestFormInput,
        policy: OutdoorDutyPolicyConfig?,
        reading: LocationReading?,
        hasRequestSelfie: Boolean,
        impact: OutdoorDutyImpactAssessment,
        existingRequests: List<OutdoorDutyRequest>,
        actorLabel: String,
    ): Result<OutdoorDutyRequest>

    suspend fun hrVerifyOrApprove(
        hospitalId: String,
        request: OutdoorDutyRequest,
        policy: OutdoorDutyPolicyConfig?,
        remarks: String,
        actorRole: String,
        actorLabel: String,
        isAdmin: Boolean,
        hasApprovalPerm: Boolean,
    ): Result<OutdoorDutyRequest>

    suspend fun adminApprove(
        hospitalId: String,
        request: OutdoorDutyRequest,
        policy: OutdoorDutyPolicyConfig?,
        remarks: String,
        actorLabel: String,
    ): Result<OutdoorDutyRequest>

    suspend fun rejectRequest(
        hospitalId: String,
        request: OutdoorDutyRequest,
        remarks: String,
        actorRole: String,
        actorLabel: String,
    ): Result<OutdoorDutyRequest>

    suspend fun cancelRequest(
        hospitalId: String,
        request: OutdoorDutyRequest,
        reason: String,
        actorRole: String,
        actorLabel: String,
        isManager: Boolean,
    ): Result<OutdoorDutyRequest>

    suspend fun recordStartDuty(
        hospitalId: String,
        request: OutdoorDutyRequest,
        reading: LocationReading,
        eval: GeofenceEvaluation,
        hasLiveSelfie: Boolean,
        dateIso: String,
        localTime: String,
        actorLabel: String,
    ): Result<OutdoorDutyRequest>

    suspend fun recordEndDuty(
        hospitalId: String,
        request: OutdoorDutyRequest,
        reading: LocationReading,
        eval: GeofenceEvaluation,
        hasLiveSelfie: Boolean,
        dateIso: String,
        localTime: String,
        existingAttendanceRecordId: String?,
        actorLabel: String,
    ): Result<OutdoorDutyRequest>

    suspend fun markIncomplete(
        hospitalId: String,
        request: OutdoorDutyRequest,
        actorRole: String,
        actorLabel: String,
    ): Result<OutdoorDutyRequest>

    suspend fun logValidationFailure(
        hospitalId: String,
        request: OutdoorDutyRequest,
        evidenceType: OutdoorDutyEvidenceType,
        reading: LocationReading?,
        eval: GeofenceEvaluation,
        dateIso: String,
        localTime: String,
        actorLabel: String,
    ): Result<Unit>
}

class FirebaseOutdoorDutyManagementRepository(
    db: FirebaseFirestore,
    auth: FirebaseAuth,
) : BaseHospitalRepository(db, auth), OutdoorDutyManagementRepository {

    private fun currentUid(): String? = auth.currentUser?.uid?.takeIf { it.isNotBlank() }

    private fun logFirestoreError(operationType: OperationType, path: String, error: Exception) {
        handleFirestoreError(error, operationType, path)
    }

    override suspend fun fetchCallerAccess(hospitalId: String): Result<OutdoorDutyCallerAccess> {
        val uid = currentUid() ?: return Result.failure(SecurityException("Sign in required."))
        return try {
            val userSnap = db.document(FirestorePaths.userDoc(uid)).get(Source.SERVER).await()
            val role = UserRole.fromRaw(userSnap.getString("role"))
            if (role == UserRole.HOSPITAL_ADMIN) {
                return Result.success(
                    OutdoorDutyCallerAccess(
                        uid = uid, role = role, isAdmin = true,
                        canManagePolicies = true, canManageRequests = true,
                        canApprove = true, canViewReports = true, legacyOutdoorDutyMgmt = true,
                    ),
                )
            }
            if (role == UserRole.HR_MANAGER) {
                val hrSnap = db.document(FirestorePaths.hrAccountDoc(hospitalId, uid)).get(Source.SERVER).await()
                val hr = hrSnap.toObject(HrAccount::class.java)
                val perms = if (hr != null && hr.active && hr.status == "ACTIVE") {
                    hr.parsedPermissions()
                } else {
                    HrPermissions()
                }
                return Result.success(
                    OutdoorDutyCallerAccess(
                        uid = uid,
                        role = role,
                        isAdmin = false,
                        canManagePolicies = perms.outdoorDutyPolicyMgmt,
                        canManageRequests = perms.outdoorDutyRequestMgmt || perms.outdoorDutyMgmt,
                        canApprove = perms.outdoorDutyApprovalMgmt || perms.outdoorDutyMgmt,
                        canViewReports = perms.outdoorDutyReportView || perms.reportsView,
                        legacyOutdoorDutyMgmt = perms.outdoorDutyMgmt,
                    ),
                )
            }
            Result.success(OutdoorDutyCallerAccess(uid = uid, role = role))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun observePolicy(hospitalId: String): Flow<OutdoorDutyPolicyConfig?> {
        if (hospitalId.isBlank()) return flowOf(null)
        return db.document(FirestorePaths.outdoorDutyConfigDoc(hospitalId))
            .snapshots()
            .map { snap -> snap.toObject(OutdoorDutyPolicyConfig::class.java) }
            .catch { emit(null) }
    }

    override suspend fun savePolicy(
        hospitalId: String,
        input: OutdoorDutyPolicyFormInput,
        existingPolicy: OutdoorDutyPolicyConfig?,
        actorLabel: String,
    ): Result<OutdoorDutyPolicyConfig> {
        val uid = currentUid() ?: return Result.failure(SecurityException("Sign in required."))
        val errors = OutdoorDutyManagementPolicy.validatePolicyForm(input)
        if (errors.isNotEmpty()) return Result.failure(IllegalArgumentException(errors.first()))
        val path = FirestorePaths.outdoorDutyConfigDoc(hospitalId)
        val opId = IdGenerator.newOperationId("op")
        val nextVersion = (existingPolicy?.version ?: 0) + 1
        val isCreate = existingPolicy == null
        val payload = hashMapOf<String, Any?>(
            "hospitalId" to hospitalId,
            "policyName" to input.policyName.trim(),
            "enabled" to input.enabled,
            "status" to input.status,
            "version" to nextVersion,
            "applicableDepartmentIds" to input.applicableDepartmentIds.toList(),
            "applicableDesignationIds" to input.applicableDesignationIds.toList(),
            "applicableEmploymentTypes" to input.applicableEmploymentTypes.toList(),
            "minNoticeHours" to input.minNoticeHoursText.trim().toInt(),
            "maxDurationMinutes" to input.maxDurationMinutesText.trim().toInt(),
            "maxDaysPerMonth" to input.maxDaysPerMonthText.trim().toInt(),
            "allowAdvanceRequests" to input.allowAdvanceRequests,
            "allowEmergencyRequests" to input.allowEmergencyRequests,
            "allowBackdatedRequests" to input.allowBackdatedRequests,
            "maxBackdatedDays" to input.maxBackdatedDaysText.trim().toInt(),
            "approvalMode" to input.approvalMode.name,
            "requireSeparationOfDuties" to input.requireSeparationOfDuties,
            "requireGpsValidation" to input.requireGpsValidation,
            "requireLiveSelfie" to input.requireLiveSelfie,
            "requireStartLocationValidation" to input.requireStartLocationValidation,
            "requireEndLocationValidation" to input.requireEndLocationValidation,
            "allowedDestinationDeviationMeters" to input.allowedDestinationDeviationMetersText.trim().toInt(),
            "maxAccuracyMeters" to input.maxAccuracyMetersText.trim().toInt(),
            "maxLocationAgeSeconds" to input.maxLocationAgeSecondsText.trim().toInt(),
            "blockMockLocations" to input.blockMockLocations,
            "attendanceRule" to input.attendanceRule.name,
            "otEligibilityRule" to input.otEligibilityRule.name,
            "requireSupportingDocument" to input.requireSupportingDocument,
            "allowEmployeeCancelPending" to input.allowEmployeeCancelPending,
            "effectiveFromIso" to input.effectiveFromIso.trim(),
            "effectiveToIso" to input.effectiveToIso.trim(),
            "updatedByUid" to uid,
            "updatedByLabel" to actorLabel.ifBlank { uid },
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (isCreate) payload["createdAt"] = FieldValue.serverTimestamp()

        return try {
            val batch = db.batch()
            batch.set(db.document(path), payload)
            writeAudit(
                batch = batch,
                hospitalId = hospitalId,
                actorUid = uid,
                actorRole = "HOSPITAL_ADMIN",
                actorLabel = actorLabel,
                event = if (isCreate) OutdoorDutyAuditEventType.OUTDOOR_DUTY_POLICY_CREATED else OutdoorDutyAuditEventType.OUTDOOR_DUTY_POLICY_UPDATED,
                entityType = "outdoorDutyConfig",
                entityId = "default",
                summary = "Policy '${input.policyName.trim()}' saved (v$nextVersion, mode=${input.approvalMode.name}, enabled=${input.enabled}).",
                opId = opId,
            )
            batch.commit().await()
            val saved = OutdoorDutyPolicyConfig(
                id = "default",
                hospitalId = hospitalId,
                policyName = input.policyName.trim(),
                enabled = input.enabled,
                status = input.status,
                version = nextVersion,
                applicableDepartmentIds = input.applicableDepartmentIds.toList(),
                applicableDesignationIds = input.applicableDesignationIds.toList(),
                applicableEmploymentTypes = input.applicableEmploymentTypes.toList(),
                minNoticeHours = input.minNoticeHoursText.trim().toInt(),
                maxDurationMinutes = input.maxDurationMinutesText.trim().toInt(),
                maxDaysPerMonth = input.maxDaysPerMonthText.trim().toInt(),
                allowAdvanceRequests = input.allowAdvanceRequests,
                allowEmergencyRequests = input.allowEmergencyRequests,
                allowBackdatedRequests = input.allowBackdatedRequests,
                maxBackdatedDays = input.maxBackdatedDaysText.trim().toInt(),
                approvalMode = input.approvalMode.name,
                requireSeparationOfDuties = input.requireSeparationOfDuties,
                requireGpsValidation = input.requireGpsValidation,
                requireLiveSelfie = input.requireLiveSelfie,
                requireStartLocationValidation = input.requireStartLocationValidation,
                requireEndLocationValidation = input.requireEndLocationValidation,
                allowedDestinationDeviationMeters = input.allowedDestinationDeviationMetersText.trim().toInt(),
                maxAccuracyMeters = input.maxAccuracyMetersText.trim().toInt(),
                maxLocationAgeSeconds = input.maxLocationAgeSecondsText.trim().toInt(),
                blockMockLocations = input.blockMockLocations,
                attendanceRule = input.attendanceRule.name,
                otEligibilityRule = input.otEligibilityRule.name,
                requireSupportingDocument = input.requireSupportingDocument,
                allowEmployeeCancelPending = input.allowEmployeeCancelPending,
                effectiveFromIso = input.effectiveFromIso.trim(),
                effectiveToIso = input.effectiveToIso.trim(),
                updatedByUid = uid,
                updatedByLabel = actorLabel,
            )
            Result.success(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logFirestoreError(OperationType.UPDATE, path, e)
            Result.failure(e)
        }
    }

    override fun observeAllRequests(hospitalId: String): Flow<List<OutdoorDutyRequest>> {
        if (hospitalId.isBlank()) return flowOf(emptyList())
        return db.collection(FirestorePaths.outdoorDutyRequests(hospitalId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.toObjects(OutdoorDutyRequest::class.java) }
            .catch { emit(emptyList()) }
    }

    override fun observeMyRequests(hospitalId: String, userId: String): Flow<List<OutdoorDutyRequest>> {
        if (hospitalId.isBlank() || userId.isBlank()) return flowOf(emptyList())
        return db.collection(FirestorePaths.outdoorDutyRequests(hospitalId))
            .whereEqualTo("employeeUserId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(OutdoorDutyRequest::class.java)
                    .sortedByDescending { it.dutyDateIso }
            }
            .catch { emit(emptyList()) }
    }

    override fun observeRequestHistory(hospitalId: String, requestId: String): Flow<List<OutdoorDutyHistoryEntry>> {
        if (hospitalId.isBlank() || requestId.isBlank()) return flowOf(emptyList())
        return db.collection(FirestorePaths.outdoorDutyRequestHistory(hospitalId, requestId))
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .snapshots()
            .map { snap -> snap.toObjects(OutdoorDutyHistoryEntry::class.java) }
            .catch { emit(emptyList()) }
    }

    override fun observeEvidence(hospitalId: String): Flow<List<OutdoorDutyEvidenceRecord>> {
        if (hospitalId.isBlank()) return flowOf(emptyList())
        return db.collection(FirestorePaths.outdoorDutyEvidence(hospitalId))
            .orderBy("capturedAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.toObjects(OutdoorDutyEvidenceRecord::class.java) }
            .catch { emit(emptyList()) }
    }

    override fun observeAudit(hospitalId: String): Flow<List<OutdoorDutyAuditEntry>> {
        if (hospitalId.isBlank()) return flowOf(emptyList())
        return db.collection(FirestorePaths.outdoorDutyAudit(hospitalId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .snapshots()
            .map { snap -> snap.toObjects(OutdoorDutyAuditEntry::class.java) }
            .catch { emit(emptyList()) }
    }

    override fun observeAggregateStats(hospitalId: String): Flow<OutdoorDutyAggregateStats> {
        if (hospitalId.isBlank()) return flowOf(OutdoorDutyAggregateStats())
        return db.document(FirestorePaths.outdoorDutyStatsDoc(hospitalId))
            .snapshots()
            .map { snap -> snap.toObject(OutdoorDutyAggregateStats::class.java) ?: OutdoorDutyAggregateStats() }
            .catch { emit(OutdoorDutyAggregateStats()) }
    }

    override suspend fun refreshAggregateStats(
        hospitalId: String,
        requests: List<OutdoorDutyRequest>,
        policy: OutdoorDutyPolicyConfig?,
    ): Result<OutdoorDutyAggregateStats> {
        val metrics = OutdoorDutyManagementPolicy.computeMetrics(requests)
        val path = FirestorePaths.outdoorDutyStatsDoc(hospitalId)
        val payload = hashMapOf<String, Any>(
            "totalRequests" to metrics.totalRequests,
            "pendingHrVerification" to metrics.pendingHrVerification,
            "pendingAdminApproval" to metrics.pendingAdminApproval,
            "approvedDuties" to metrics.approvedDuties,
            "activeDuties" to metrics.activeDuties,
            "completedDuties" to metrics.completedDuties,
            "incompleteDuties" to metrics.incompleteDuties,
            "rejectedRequests" to metrics.rejectedRequests,
            "policyEnabled" to (policy?.isActive() ?: false),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        return try {
            db.document(path).set(payload).await()
            Result.success(
                OutdoorDutyAggregateStats(
                    totalRequests = metrics.totalRequests,
                    pendingHrVerification = metrics.pendingHrVerification,
                    pendingAdminApproval = metrics.pendingAdminApproval,
                    approvedDuties = metrics.approvedDuties,
                    activeDuties = metrics.activeDuties,
                    completedDuties = metrics.completedDuties,
                    incompleteDuties = metrics.incompleteDuties,
                    rejectedRequests = metrics.rejectedRequests,
                    policyEnabled = policy?.isActive() ?: false,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logFirestoreError(OperationType.UPDATE, path, e)
            Result.failure(e)
        }
    }

    override suspend fun submitRequest(
        hospitalId: String,
        employee: Employee,
        input: OutdoorDutyRequestFormInput,
        policy: OutdoorDutyPolicyConfig?,
        reading: LocationReading?,
        hasRequestSelfie: Boolean,
        impact: OutdoorDutyImpactAssessment,
        existingRequests: List<OutdoorDutyRequest>,
        actorLabel: String,
    ): Result<OutdoorDutyRequest> {
        val uid = currentUid() ?: return Result.failure(SecurityException("Sign in required."))
        val errors = OutdoorDutyManagementPolicy.validateRequestForm(
            input = input,
            employee = employee,
            actorUid = uid,
            policy = policy,
            existingRequests = existingRequests,
        )
        if (errors.isNotEmpty()) return Result.failure(IllegalArgumentException(errors.first()))

        val reqGps = policy?.requireGpsValidation ?: true
        if (reqGps && reading == null) {
            return Result.failure(IllegalStateException("Capture a fresh GPS location before submitting this outdoor duty request."))
        }
        if (reading != null && reading.isMockLocation && (policy?.blockMockLocations ?: true)) {
            return Result.failure(IllegalStateException("Mock/fake GPS location detected. Disable mock location apps and retry."))
        }

        val endDateIso = input.endDateIso.ifBlank { input.dutyDateIso }
        val duration = OutdoorDutyManagementPolicy.computeDurationMinutes(
            input.dutyDateIso, input.plannedStartLocal, endDateIso, input.plannedEndLocal,
        ) ?: return Result.failure(IllegalArgumentException("Invalid duty start/end time range."))
        val mode = policy?.parsedApprovalMode() ?: com.example.models.OutdoorDutyApprovalMode.HR_THEN_ADMIN
        val initialStatus = OutdoorDutyManagementPolicy.initialStatusForMode(mode)
        val initialStage = OutdoorDutyManagementPolicy.initialStageForMode(mode)
        val requestId = IdGenerator.newOperationId("od")
        val opId = IdGenerator.newOperationId("op")
        val path = FirestorePaths.outdoorDutyRequestDoc(hospitalId, requestId)
        val isBackdated = OutdoorDutyManagementPolicy.parseDate(input.dutyDateIso)
            ?.isBefore(OutdoorDutyManagementPolicy.parseDate(OutdoorDutyManagementPolicy.currentDateIso())) == true
        val riskFlags = buildList {
            if (reading == null) add("REQUEST_GPS_NOT_CAPTURED")
            if (reading?.isMockLocation == true) add("MOCK_LOCATION_DETECTED")
            if (!hasRequestSelfie) add("REQUEST_SELFIE_PENDING")
            if (impact.hasLeaveConflict) add("LEAVE_CONFLICT")
            if (impact.hasWeeklyOffConflict) add("WEEKLY_OFF_CONFLICT")
            if (impact.hasHolidayConflict) add("HOLIDAY_CONFLICT")
            if (!impact.shortageImpactWarning.isNullOrBlank()) add("SHORTAGE_IMPACT")
        }
        val docStatus = if (!input.supportingDocName.isNullOrBlank()) OutdoorDutyManagementPolicy.STORAGE_PENDING else "NONE"
        val selfieStatus = OutdoorDutyManagementPolicy.STORAGE_PENDING

        val payload = hashMapOf<String, Any?>(
            "hospitalId" to hospitalId,
            "employeeId" to employee.id,
            "employeeCode" to employee.employeeCode,
            "employeeName" to employee.fullName,
            "employeeUserId" to uid,
            "submittedByUid" to uid,
            "departmentId" to employee.departmentId,
            "departmentName" to "",
            "designationId" to employee.designationId,
            "designationName" to "",
            "employmentType" to (employee.employmentType ?: ""),
            "dutyDateIso" to input.dutyDateIso.trim(),
            "endDateIso" to endDateIso.trim(),
            "plannedStartLocal" to input.plannedStartLocal.trim(),
            "plannedEndLocal" to input.plannedEndLocal.trim(),
            "overnight" to OutdoorDutyManagementPolicy.isOvernight(input.dutyDateIso, endDateIso),
            "plannedDurationMinutes" to duration,
            "destination" to input.destination.trim(),
            "destinationAddress" to input.destinationAddress.trim(),
            "reason" to input.purpose.trim(),
            "purpose" to input.purpose.trim(),
            "workDescription" to input.workDescription.trim(),
            "contactPerson" to input.contactPerson.trim().ifBlank { null },
            "contactPhone" to input.contactPhone.trim().ifBlank { null },
            "expectedLatitude" to input.expectedLatitudeText.trim().toDoubleOrNull(),
            "expectedLongitude" to input.expectedLongitudeText.trim().toDoubleOrNull(),
            "latitude" to (reading?.latitude ?: 0.0),
            "longitude" to (reading?.longitude ?: 0.0),
            "accuracyMeters" to (reading?.accuracyMeters?.toDouble() ?: 0.0),
            "locationAgeSeconds" to (reading?.let { ((System.currentTimeMillis() - it.timestampEpochMs) / 1000L).coerceAtLeast(0L) } ?: 0L),
            "mockLocationDetected" to (reading?.isMockLocation ?: false),
            "riskFlags" to riskFlags,
            "selfieStatus" to selfieStatus,
            "selfieLivenessStatus" to "NOT_CONFIGURED",
            "isEmergency" to input.isEmergency,
            "emergencyReason" to input.emergencyReason.trim().ifBlank { null },
            "isBackdated" to isBackdated,
            "supportingDocName" to input.supportingDocName,
            "supportingDocMimeType" to input.supportingDocMimeType,
            "supportingDocSizeBytes" to input.supportingDocSizeBytes,
            "supportingDocStatus" to docStatus,
            "policyId" to (policy?.id ?: "default"),
            "policyVersion" to (policy?.version ?: 0),
            "approvalModeSnapshot" to mode.name,
            "currentApprovalStage" to initialStage,
            "status" to initialStatus.name,
            "validationStatus" to OutdoorDutyManagementPolicy.BACKEND_PENDING,
            "completionStatus" to OutdoorDutyCompletionStatus.NOT_STARTED.name,
            "shiftId" to impact.shiftId,
            "shiftName" to impact.shiftName,
            "attendanceCountRule" to (policy?.attendanceRule ?: "LINK_ONLY_NO_DOUBLE_COUNT"),
            "hasLeaveConflict" to impact.hasLeaveConflict,
            "leaveConflictNote" to impact.leaveConflictNote,
            "hasWeeklyOffConflict" to impact.hasWeeklyOffConflict,
            "hasHolidayConflict" to impact.hasHolidayConflict,
            "holidayConflictName" to impact.holidayConflictName,
            "rosterConflictWarning" to impact.rosterConflictWarning,
            "shortageImpactWarning" to impact.shortageImpactWarning,
            "countsAsAttendance" to false,
            "autoConvertedToOt" to false,
            "clientOperationId" to opId,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )

        return try {
            val batch = db.batch()
            batch.set(db.document(path), payload)
            writeHistory(
                batch = batch,
                hospitalId = hospitalId,
                requestId = requestId,
                fromStatus = "NONE",
                toStatus = initialStatus.name,
                action = "REQUEST_SUBMITTED",
                actorUid = uid,
                actorRole = "EMPLOYEE",
                actorLabel = actorLabel,
                remarks = input.purpose.trim(),
                opId = opId,
            )
            if (reading != null) {
                writeEvidence(
                    batch = batch,
                    hospitalId = hospitalId,
                    requestId = requestId,
                    employeeId = employee.id,
                    employeeUserId = uid,
                    evidenceType = OutdoorDutyEvidenceType.REQUEST,
                    dateIso = input.dutyDateIso.trim(),
                    localTime = OutdoorDutyManagementPolicy.currentTimeLocal(),
                    reading = reading,
                    distanceExpected = null,
                    distanceHospital = null,
                    selfieStatus = selfieStatus,
                    validationStatus = OutdoorDutyManagementPolicy.BACKEND_PENDING,
                    riskFlags = riskFlags,
                    failureReason = null,
                    opId = opId,
                )
            }
            writeAudit(
                batch = batch,
                hospitalId = hospitalId,
                actorUid = uid,
                actorRole = "EMPLOYEE",
                actorLabel = actorLabel,
                event = OutdoorDutyAuditEventType.OUTDOOR_DUTY_REQUESTED,
                entityType = "outdoorDutyRequests",
                entityId = requestId,
                summary = "Outdoor duty requested for ${input.dutyDateIso} at ${input.destination.trim()} (${initialStatus.name}).",
                opId = opId,
            )
            batch.commit().await()
            Result.success(
                OutdoorDutyRequest(
                    id = requestId,
                    hospitalId = hospitalId,
                    employeeId = employee.id,
                    employeeCode = employee.employeeCode,
                    employeeName = employee.fullName,
                    employeeUserId = uid,
                    submittedByUid = uid,
                    departmentId = employee.departmentId,
                    departmentName = "",
                    designationId = employee.designationId,
                    designationName = "",
                    employmentType = employee.employmentType,
                    dutyDateIso = input.dutyDateIso.trim(),
                    endDateIso = endDateIso.trim(),
                    plannedStartLocal = input.plannedStartLocal.trim(),
                    plannedEndLocal = input.plannedEndLocal.trim(),
                    overnight = OutdoorDutyManagementPolicy.isOvernight(input.dutyDateIso, endDateIso),
                    plannedDurationMinutes = duration,
                    destination = input.destination.trim(),
                    destinationAddress = input.destinationAddress.trim(),
                    reason = input.purpose.trim(),
                    purpose = input.purpose.trim(),
                    workDescription = input.workDescription.trim(),
                    isEmergency = input.isEmergency,
                    emergencyReason = input.emergencyReason.trim().ifBlank { null },
                    isBackdated = isBackdated,
                    status = initialStatus.name,
                    validationStatus = OutdoorDutyManagementPolicy.BACKEND_PENDING,
                    selfieStatus = selfieStatus,
                    supportingDocStatus = docStatus,
                    supportingDocName = input.supportingDocName,
                    approvalModeSnapshot = mode.name,
                    currentApprovalStage = initialStage,
                    riskFlags = riskFlags,
                    clientOperationId = opId,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logFirestoreError(OperationType.CREATE, path, e)
            Result.failure(e)
        }
    }

    override suspend fun hrVerifyOrApprove(
        hospitalId: String,
        request: OutdoorDutyRequest,
        policy: OutdoorDutyPolicyConfig?,
        remarks: String,
        actorRole: String,
        actorLabel: String,
        isAdmin: Boolean,
        hasApprovalPerm: Boolean,
    ): Result<OutdoorDutyRequest> {
        val uid = currentUid() ?: return Result.failure(SecurityException("Sign in required."))
        val err = OutdoorDutyManagementPolicy.canActorVerifyOrApprove(request, uid, isAdmin, hasApprovalPerm, policy)
        if (err != null) return Result.failure(IllegalStateException(err))

        val isHrOnly = request.approvalModeSnapshot == "HR_ONLY"
        val nextStatus = if (isHrOnly) OutdoorDutyWorkflowStatus.APPROVED else OutdoorDutyWorkflowStatus.PENDING_ADMIN_APPROVAL
        val nextStage = if (isHrOnly) "APPROVED" else "ADMIN_APPROVAL"
        val opId = IdGenerator.newOperationId("op")
        val reqRef = db.document(FirestorePaths.outdoorDutyRequestDoc(hospitalId, request.id))

        return try {
            db.runTransaction { tx ->
                val snap = tx.get(reqRef)
                val currentStatus = snap.getString("status").orEmpty()
                if (currentStatus !in setOf("PENDING", "PENDING_HR_VERIFICATION")) {
                    throw IllegalStateException("Request status changed to $currentStatus. Refresh and try again.")
                }
                val updates = mutableMapOf<String, Any?>(
                    "status" to nextStatus.name,
                    "currentApprovalStage" to nextStage,
                    "hrVerifiedByUid" to uid,
                    "hrVerifiedByLabel" to actorLabel.ifBlank { uid },
                    "hrRemarks" to remarks.trim(),
                    "hrVerifiedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (isHrOnly) {
                    updates["reviewedByUid"] = uid
                    updates["reviewedByLabel"] = actorLabel.ifBlank { uid }
                    updates["reviewNote"] = remarks.trim().ifBlank { "Approved by HR." }
                    updates["reviewedAt"] = FieldValue.serverTimestamp()
                }
                tx.update(reqRef, updates)
            }.await()

            val batch = db.batch()
            writeHistory(batch, hospitalId, request.id, request.status, nextStatus.name, if (isHrOnly) "HR_APPROVED" else "HR_VERIFIED", uid, actorRole, actorLabel, remarks.trim(), opId)
            writeAudit(
                batch, hospitalId, uid, actorRole, actorLabel,
                if (isHrOnly) OutdoorDutyAuditEventType.OUTDOOR_DUTY_APPROVED else OutdoorDutyAuditEventType.OUTDOOR_DUTY_VERIFIED,
                "outdoorDutyRequests", request.id,
                "Outdoor duty ${if (isHrOnly) "approved by HR" else "verified by HR"} for ${request.employeeName}.", opId,
            )
            writeNotification(
                batch, hospitalId, request.effectiveOwnerUid(),
                if (isHrOnly) "Outdoor Duty Approved" else "Outdoor Duty HR Verified",
                "Your outdoor duty to ${request.destination} (${request.dutyDateIso}) moved to ${nextStatus.label}.",
                if (isHrOnly) OutdoorDutyNotificationCategory.OD_APPROVED else OutdoorDutyNotificationCategory.OD_VERIFIED,
            )
            batch.commit().await()
            Result.success(request.copy(status = nextStatus.name, currentApprovalStage = nextStage, hrVerifiedByUid = uid, hrRemarks = remarks.trim()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logFirestoreError(OperationType.UPDATE, reqRef.path, e)
            Result.failure(e)
        }
    }

    override suspend fun adminApprove(
        hospitalId: String,
        request: OutdoorDutyRequest,
        policy: OutdoorDutyPolicyConfig?,
        remarks: String,
        actorLabel: String,
    ): Result<OutdoorDutyRequest> {
        val uid = currentUid() ?: return Result.failure(SecurityException("Sign in required."))
        val err = OutdoorDutyManagementPolicy.canActorVerifyOrApprove(request, uid, isAdmin = true, hasApprovalPerm = true, policy = policy)
        if (err != null) return Result.failure(IllegalStateException(err))

        val opId = IdGenerator.newOperationId("op")
        val reqRef = db.document(FirestorePaths.outdoorDutyRequestDoc(hospitalId, request.id))
        return try {
            db.runTransaction { tx ->
                val snap = tx.get(reqRef)
                val currentStatus = snap.getString("status").orEmpty()
                if (currentStatus !in setOf("PENDING", "PENDING_HR_VERIFICATION", "PENDING_ADMIN_APPROVAL")) {
                    throw IllegalStateException("Request status changed to $currentStatus. Refresh and try again.")
                }
                tx.update(
                    reqRef,
                    mapOf(
                        "status" to OutdoorDutyWorkflowStatus.APPROVED.name,
                        "currentApprovalStage" to "APPROVED",
                        "reviewedByUid" to uid,
                        "reviewedByLabel" to actorLabel.ifBlank { uid },
                        "reviewNote" to remarks.trim().ifBlank { "Approved by Hospital Admin." },
                        "adminRemarks" to remarks.trim().ifBlank { "Approved by Hospital Admin." },
                        "reviewedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()

            val batch = db.batch()
            writeHistory(batch, hospitalId, request.id, request.status, "APPROVED", "ADMIN_APPROVED", uid, "HOSPITAL_ADMIN", actorLabel, remarks.trim(), opId)
            writeAudit(batch, hospitalId, uid, "HOSPITAL_ADMIN", actorLabel, OutdoorDutyAuditEventType.OUTDOOR_DUTY_APPROVED, "outdoorDutyRequests", request.id, "Outdoor duty approved for ${request.employeeName} (${request.dutyDateIso}).", opId)
            writeNotification(batch, hospitalId, request.effectiveOwnerUid(), "Outdoor Duty Approved", "Approved for ${request.destination} on ${request.dutyDateIso}. Record Start Duty with GPS & live selfie.", OutdoorDutyNotificationCategory.OD_APPROVED)
            batch.commit().await()
            Result.success(request.copy(status = "APPROVED", currentApprovalStage = "APPROVED", reviewedByUid = uid, adminRemarks = remarks.trim()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logFirestoreError(OperationType.UPDATE, reqRef.path, e)
            Result.failure(e)
        }
    }

    override suspend fun rejectRequest(
        hospitalId: String,
        request: OutdoorDutyRequest,
        remarks: String,
        actorRole: String,
        actorLabel: String,
    ): Result<OutdoorDutyRequest> {
        val uid = currentUid() ?: return Result.failure(SecurityException("Sign in required."))
        val err = OutdoorDutyManagementPolicy.validateRejection(request, uid, remarks)
        if (err != null) return Result.failure(IllegalArgumentException(err))

        val opId = IdGenerator.newOperationId("op")
        val reqRef = db.document(FirestorePaths.outdoorDutyRequestDoc(hospitalId, request.id))
        return try {
            db.runTransaction { tx ->
                val snap = tx.get(reqRef)
                val currentStatus = snap.getString("status").orEmpty()
                if (currentStatus !in setOf("PENDING", "PENDING_HR_VERIFICATION", "PENDING_ADMIN_APPROVAL")) {
                    throw IllegalStateException("Request status changed to $currentStatus.")
                }
                tx.update(
                    reqRef,
                    mapOf(
                        "status" to OutdoorDutyWorkflowStatus.REJECTED.name,
                        "currentApprovalStage" to "REJECTED",
                        "reviewedByUid" to uid,
                        "reviewedByLabel" to actorLabel.ifBlank { uid },
                        "reviewNote" to remarks.trim(),
                        "adminRemarks" to remarks.trim(),
                        "reviewedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()

            val batch = db.batch()
            writeHistory(batch, hospitalId, request.id, request.status, "REJECTED", "REJECTED", uid, actorRole, actorLabel, remarks.trim(), opId)
            writeAudit(batch, hospitalId, uid, actorRole, actorLabel, OutdoorDutyAuditEventType.OUTDOOR_DUTY_REJECTED, "outdoorDutyRequests", request.id, "Outdoor duty rejected for ${request.employeeName}: ${remarks.trim()}", opId)
            writeNotification(batch, hospitalId, request.effectiveOwnerUid(), "Outdoor Duty Rejected", "Your outdoor duty request (${request.dutyDateIso}) was rejected: ${remarks.trim()}", OutdoorDutyNotificationCategory.OD_REJECTED)
            batch.commit().await()
            Result.success(request.copy(status = "REJECTED", reviewNote = remarks.trim()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logFirestoreError(OperationType.UPDATE, reqRef.path, e)
            Result.failure(e)
        }
    }

    override suspend fun cancelRequest(
        hospitalId: String,
        request: OutdoorDutyRequest,
        reason: String,
        actorRole: String,
        actorLabel: String,
        isManager: Boolean,
    ): Result<OutdoorDutyRequest> {
        val uid = currentUid() ?: return Result.failure(SecurityException("Sign in required."))
        if (!isManager && request.effectiveOwnerUid() != uid) {
            return Result.failure(SecurityException("You can only cancel your own outdoor duty request."))
        }
        if (!request.isPending() && !(isManager && request.isApproved())) {
            return Result.failure(IllegalStateException("This request cannot be cancelled in its current status."))
        }
        val opId = IdGenerator.newOperationId("op")
        val reqRef = db.document(FirestorePaths.outdoorDutyRequestDoc(hospitalId, request.id))
        return try {
            val cleanReason = reason.trim().ifBlank { "Cancelled by $actorLabel" }
            reqRef.update(
                mapOf(
                    "status" to OutdoorDutyWorkflowStatus.CANCELLED.name,
                    "cancellationReason" to cleanReason,
                    "cancelledByUid" to uid,
                    "cancelledAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            val batch = db.batch()
            writeHistory(batch, hospitalId, request.id, request.status, "CANCELLED", "CANCELLED", uid, actorRole, actorLabel, cleanReason, opId)
            writeAudit(batch, hospitalId, uid, actorRole, actorLabel, OutdoorDutyAuditEventType.OUTDOOR_DUTY_CANCELLED, "outdoorDutyRequests", request.id, "Outdoor duty cancelled for ${request.employeeName}.", opId)
            if (isManager && request.effectiveOwnerUid() != uid) {
                writeNotification(batch, hospitalId, request.effectiveOwnerUid(), "Outdoor Duty Cancelled", "Your outdoor duty (${request.dutyDateIso}) was cancelled: $cleanReason", OutdoorDutyNotificationCategory.OD_CANCELLED)
            }
            batch.commit().await()
            Result.success(request.copy(status = "CANCELLED", cancellationReason = cleanReason))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logFirestoreError(OperationType.UPDATE, reqRef.path, e)
            Result.failure(e)
        }
    }

    override suspend fun recordStartDuty(
        hospitalId: String,
        request: OutdoorDutyRequest,
        reading: LocationReading,
        eval: GeofenceEvaluation,
        hasLiveSelfie: Boolean,
        dateIso: String,
        localTime: String,
        actorLabel: String,
    ): Result<OutdoorDutyRequest> {
        val uid = currentUid() ?: return Result.failure(SecurityException("Sign in required."))
        val err = OutdoorDutyManagementPolicy.canStartDuty(request, uid)
        if (err != null) return Result.failure(IllegalStateException(err))

        val opId = IdGenerator.newOperationId("op")
        val reqRef = db.document(FirestorePaths.outdoorDutyRequestDoc(hospitalId, request.id))
        val selfieStatus = if (hasLiveSelfie) SelfieUploadStatus.PENDING_STORAGE.name else "NOT_CAPTURED"
        val nowTs = Timestamp.now()

        return try {
            db.runTransaction { tx ->
                val snap = tx.get(reqRef)
                val statusNow = snap.getString("status").orEmpty()
                if (statusNow != "APPROVED") {
                    throw IllegalStateException("Start Duty blocked: current status is $statusNow.")
                }
                if (snap.getTimestamp("actualStartTime") != null) {
                    throw IllegalStateException("Start Duty was already recorded.")
                }
                tx.update(
                    reqRef,
                    mapOf(
                        "status" to OutdoorDutyWorkflowStatus.IN_PROGRESS.name,
                        "completionStatus" to OutdoorDutyCompletionStatus.IN_PROGRESS.name,
                        "actualStartTime" to nowTs,
                        "startDateIso" to dateIso,
                        "startLocalTime" to localTime,
                        "startLatitude" to reading.latitude,
                        "startLongitude" to reading.longitude,
                        "startAccuracyMeters" to reading.accuracyMeters.toDouble(),
                        "startDistanceMeters" to eval.distanceMeters,
                        "startLocationAgeSeconds" to (eval.locationAgeSeconds ?: 0L),
                        "startMockDetected" to reading.isMockLocation,
                        "startSelfieStatus" to selfieStatus,
                        "startValidationStatus" to OutdoorDutyManagementPolicy.BACKEND_PENDING,
                        "startRiskFlags" to eval.riskFlags,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()

            val batch = db.batch()
            writeEvidence(
                batch, hospitalId, request.id, request.employeeId, uid,
                OutdoorDutyEvidenceType.START_DUTY, dateIso, localTime, reading,
                eval.distanceMeters, null, selfieStatus,
                OutdoorDutyManagementPolicy.BACKEND_PENDING, eval.riskFlags, null, opId,
            )
            writeHistory(batch, hospitalId, request.id, request.status, "IN_PROGRESS", "START_DUTY", uid, "EMPLOYEE", actorLabel, "Start Duty GPS+Selfie captured ($dateIso $localTime).", opId)
            writeAudit(batch, hospitalId, uid, "EMPLOYEE", actorLabel, OutdoorDutyAuditEventType.OUTDOOR_DUTY_STARTED, "outdoorDutyRequests", request.id, "Started outdoor duty at ${request.destination} ($dateIso $localTime).", opId)
            batch.commit().await()
            Result.success(
                request.copy(
                    status = "IN_PROGRESS",
                    completionStatus = "IN_PROGRESS",
                    actualStartTime = nowTs,
                    startDateIso = dateIso,
                    startLocalTime = localTime,
                    startLatitude = reading.latitude,
                    startLongitude = reading.longitude,
                    startAccuracyMeters = reading.accuracyMeters.toDouble(),
                    startDistanceMeters = eval.distanceMeters,
                    startSelfieStatus = selfieStatus,
                    startValidationStatus = OutdoorDutyManagementPolicy.BACKEND_PENDING,
                    startRiskFlags = eval.riskFlags,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logFirestoreError(OperationType.UPDATE, reqRef.path, e)
            Result.failure(e)
        }
    }

    override suspend fun recordEndDuty(
        hospitalId: String,
        request: OutdoorDutyRequest,
        reading: LocationReading,
        eval: GeofenceEvaluation,
        hasLiveSelfie: Boolean,
        dateIso: String,
        localTime: String,
        existingAttendanceRecordId: String?,
        actorLabel: String,
    ): Result<OutdoorDutyRequest> {
        val uid = currentUid() ?: return Result.failure(SecurityException("Sign in required."))
        val err = OutdoorDutyManagementPolicy.canEndDuty(request, uid)
        if (err != null) return Result.failure(IllegalStateException(err))

        val opId = IdGenerator.newOperationId("op")
        val reqRef = db.document(FirestorePaths.outdoorDutyRequestDoc(hospitalId, request.id))
        val selfieStatus = if (hasLiveSelfie) SelfieUploadStatus.PENDING_STORAGE.name else "NOT_CAPTURED"
        val nowTs = Timestamp.now()

        val startDt = request.startDateIso?.let { sd ->
            request.startLocalTime?.let { st ->
                val d = OutdoorDutyManagementPolicy.parseDate(sd)
                val t = OutdoorDutyManagementPolicy.parseTime(st)
                if (d != null && t != null) LocalDateTime.of(d, t) else null
            }
        }
        val endDt = run {
            val d = OutdoorDutyManagementPolicy.parseDate(dateIso)
            val t = OutdoorDutyManagementPolicy.parseTime(localTime)
            if (d != null && t != null) LocalDateTime.of(d, t) else null
        }
        val durationMins = if (startDt != null && endDt != null && !endDt.isBefore(startDt)) {
            Duration.between(startDt, endDt).toMinutes().toInt()
        } else {
            val secDiff = (nowTs.seconds - (request.actualStartTime?.seconds ?: nowTs.seconds)).coerceAtLeast(0L)
            (secDiff / 60L).toInt()
        }

        return try {
            db.runTransaction { tx ->
                val snap = tx.get(reqRef)
                if (snap.getTimestamp("actualStartTime") == null) {
                    throw IllegalStateException("End Duty blocked: Start Duty was not recorded.")
                }
                if (snap.getTimestamp("actualEndTime") != null) {
                    throw IllegalStateException("End Duty was already recorded.")
                }
                val updates = mutableMapOf<String, Any?>(
                    "status" to OutdoorDutyWorkflowStatus.COMPLETED.name,
                    "completionStatus" to OutdoorDutyCompletionStatus.COMPLETED.name,
                    "actualEndTime" to nowTs,
                    "endLocalDateIso" to dateIso,
                    "endLocalTime" to localTime,
                    "endLatitude" to reading.latitude,
                    "endLongitude" to reading.longitude,
                    "endAccuracyMeters" to reading.accuracyMeters.toDouble(),
                    "endDistanceMeters" to eval.distanceMeters,
                    "endLocationAgeSeconds" to (eval.locationAgeSeconds ?: 0L),
                    "endMockDetected" to reading.isMockLocation,
                    "endSelfieStatus" to selfieStatus,
                    "endValidationStatus" to OutdoorDutyManagementPolicy.BACKEND_PENDING,
                    "endRiskFlags" to eval.riskFlags,
                    "actualDurationMinutes" to durationMins,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (!existingAttendanceRecordId.isNullOrBlank()) {
                    updates["attendanceRecordId"] = existingAttendanceRecordId
                }
                tx.update(reqRef, updates)
            }.await()

            val batch = db.batch()
            writeEvidence(
                batch, hospitalId, request.id, request.employeeId, uid,
                OutdoorDutyEvidenceType.END_DUTY, dateIso, localTime, reading,
                eval.distanceMeters, null, selfieStatus,
                OutdoorDutyManagementPolicy.BACKEND_PENDING, eval.riskFlags, null, opId,
            )
            writeHistory(batch, hospitalId, request.id, "IN_PROGRESS", "COMPLETED", "END_DUTY", uid, "EMPLOYEE", actorLabel, "End Duty completed ($dateIso $localTime, ${OutdoorDutyManagementPolicy.formatMinutes(durationMins)}).", opId)
            writeAudit(batch, hospitalId, uid, "EMPLOYEE", actorLabel, OutdoorDutyAuditEventType.OUTDOOR_DUTY_COMPLETED, "outdoorDutyRequests", request.id, "Completed outdoor duty (${OutdoorDutyManagementPolicy.formatMinutes(durationMins)}).", opId)
            batch.commit().await()
            Result.success(
                request.copy(
                    status = "COMPLETED",
                    completionStatus = "COMPLETED",
                    actualEndTime = nowTs,
                    endLocalDateIso = dateIso,
                    endLocalTime = localTime,
                    endLatitude = reading.latitude,
                    endLongitude = reading.longitude,
                    endAccuracyMeters = reading.accuracyMeters.toDouble(),
                    endDistanceMeters = eval.distanceMeters,
                    endSelfieStatus = selfieStatus,
                    endValidationStatus = OutdoorDutyManagementPolicy.BACKEND_PENDING,
                    endRiskFlags = eval.riskFlags,
                    actualDurationMinutes = durationMins,
                    attendanceRecordId = existingAttendanceRecordId ?: request.attendanceRecordId,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logFirestoreError(OperationType.UPDATE, reqRef.path, e)
            Result.failure(e)
        }
    }

    override suspend fun markIncomplete(
        hospitalId: String,
        request: OutdoorDutyRequest,
        actorRole: String,
        actorLabel: String,
    ): Result<OutdoorDutyRequest> {
        val uid = currentUid() ?: return Result.failure(SecurityException("Sign in required."))
        val opId = IdGenerator.newOperationId("op")
        val reqRef = db.document(FirestorePaths.outdoorDutyRequestDoc(hospitalId, request.id))
        return try {
            reqRef.update(
                mapOf(
                    "completionStatus" to OutdoorDutyCompletionStatus.INCOMPLETE.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            val batch = db.batch()
            writeHistory(batch, hospitalId, request.id, request.status, request.status, "MARK_INCOMPLETE", uid, actorRole, actorLabel, "Marked INCOMPLETE due to missing End Duty.", opId)
            writeNotification(batch, hospitalId, request.effectiveOwnerUid(), "Outdoor Duty Incomplete", "Please complete End Duty for ${request.destination} (${request.dutyDateIso}).", OutdoorDutyNotificationCategory.OD_INCOMPLETE_ALERT)
            batch.commit().await()
            Result.success(request.copy(completionStatus = "INCOMPLETE"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logFirestoreError(OperationType.UPDATE, reqRef.path, e)
            Result.failure(e)
        }
    }

    override suspend fun logValidationFailure(
        hospitalId: String,
        request: OutdoorDutyRequest,
        evidenceType: OutdoorDutyEvidenceType,
        reading: LocationReading?,
        eval: GeofenceEvaluation,
        dateIso: String,
        localTime: String,
        actorLabel: String,
    ): Result<Unit> {
        val uid = currentUid() ?: return Result.failure(SecurityException("Sign in required."))
        val opId = IdGenerator.newOperationId("op")
        return try {
            val batch = db.batch()
            if (reading != null) {
                writeEvidence(
                    batch, hospitalId, request.id, request.employeeId, uid,
                    evidenceType, dateIso, localTime, reading,
                    eval.distanceMeters, null, "NOT_CAPTURED",
                    AttendanceValidationStatus.REJECTED.name,
                    eval.riskFlags, eval.failureReason, opId,
                )
            }
            writeAudit(
                batch, hospitalId, uid, "EMPLOYEE", actorLabel,
                OutdoorDutyAuditEventType.OUTDOOR_DUTY_VALIDATION_FAILED,
                "outdoorDutyRequests", request.id,
                "${evidenceType.label} failed: ${eval.failureReason ?: "GPS validation failed"}", opId,
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun writeEvidence(
        batch: com.google.firebase.firestore.WriteBatch,
        hospitalId: String,
        requestId: String,
        employeeId: String,
        employeeUserId: String,
        evidenceType: OutdoorDutyEvidenceType,
        dateIso: String,
        localTime: String,
        reading: LocationReading,
        distanceExpected: Double?,
        distanceHospital: Double?,
        selfieStatus: String,
        validationStatus: String,
        riskFlags: List<String>,
        failureReason: String?,
        opId: String,
    ) {
        val id = IdGenerator.newOperationId("odev")
        val payload = hashMapOf<String, Any?>(
            "hospitalId" to hospitalId,
            "requestId" to requestId,
            "employeeId" to employeeId,
            "employeeUserId" to employeeUserId,
            "evidenceType" to evidenceType.name,
            "capturedDateIso" to dateIso,
            "capturedLocalTime" to localTime,
            "latitude" to reading.latitude,
            "longitude" to reading.longitude,
            "accuracyMeters" to reading.accuracyMeters.toDouble(),
            "distanceFromExpectedMeters" to distanceExpected,
            "distanceFromHospitalMeters" to distanceHospital,
            "locationAgeSeconds" to ((System.currentTimeMillis() - reading.timestampEpochMs) / 1000L).coerceAtLeast(0L),
            "mockLocationDetected" to reading.isMockLocation,
            "selfieStatus" to selfieStatus,
            "selfieLivenessStatus" to "NOT_CONFIGURED",
            "validationStatus" to validationStatus,
            "riskFlags" to riskFlags,
            "failureReason" to failureReason,
            "clientOperationId" to opId,
            "capturedAt" to FieldValue.serverTimestamp(),
        )
        batch.set(db.document(FirestorePaths.outdoorDutyEvidenceDoc(hospitalId, id)), payload)
    }

    private fun writeHistory(
        batch: com.google.firebase.firestore.WriteBatch,
        hospitalId: String,
        requestId: String,
        fromStatus: String,
        toStatus: String,
        action: String,
        actorUid: String,
        actorRole: String,
        actorLabel: String,
        remarks: String,
        opId: String,
    ) {
        val id = IdGenerator.newOperationId("odh")
        batch.set(
            db.document(FirestorePaths.outdoorDutyRequestHistoryDoc(hospitalId, requestId, id)),
            hashMapOf(
                "hospitalId" to hospitalId,
                "requestId" to requestId,
                "fromStatus" to fromStatus,
                "toStatus" to toStatus,
                "action" to action,
                "actorUid" to actorUid,
                "actorRole" to actorRole,
                "actorLabel" to actorLabel.ifBlank { actorUid },
                "remarks" to remarks.take(400),
                "clientOperationId" to opId,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
    }

    private fun writeAudit(
        batch: com.google.firebase.firestore.WriteBatch,
        hospitalId: String,
        actorUid: String,
        actorRole: String,
        actorLabel: String,
        event: OutdoorDutyAuditEventType,
        entityType: String,
        entityId: String,
        summary: String,
        opId: String,
    ) {
        val id = IdGenerator.newOperationId("oda")
        batch.set(
            db.document(FirestorePaths.outdoorDutyAuditDoc(hospitalId, id)),
            hashMapOf(
                "hospitalId" to hospitalId,
                "actorUid" to actorUid,
                "actorRole" to actorRole,
                "actorLabel" to actorLabel.ifBlank { actorUid },
                "action" to event.name,
                "entityType" to entityType,
                "entityId" to entityId,
                "summary" to summary.take(400),
                "clientOperationId" to opId,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
    }

    private fun writeNotification(
        batch: com.google.firebase.firestore.WriteBatch,
        hospitalId: String,
        targetUserId: String,
        title: String,
        body: String,
        category: OutdoorDutyNotificationCategory,
    ) {
        if (targetUserId.isBlank()) return
        val id = IdGenerator.newOperationId("ntf")
        batch.set(
            db.document("${FirestorePaths.notifications(hospitalId)}/$id"),
            hashMapOf(
                "hospitalId" to hospitalId,
                "userId" to targetUserId,
                "title" to title.take(120),
                "body" to body.take(500),
                "category" to category.name,
                "read" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )
    }
}
