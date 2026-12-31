package com.example.repositories

import com.example.data.remote.FirestorePaths
import com.example.domain.usecase.DocumentIdCardPolicy
import com.example.domain.usecase.DutyRosterPolicy
import com.example.domain.usecase.StaffingPolicy
import com.example.models.Department
import com.example.models.Designation
import com.example.models.DutyConflictType
import com.example.models.DutyEntryStatus
import com.example.models.DutyRoster
import com.example.models.DutyRosterEntry
import com.example.models.DutyRosterStatus
import com.example.models.Employee
import com.example.models.HolidayRecord
import com.example.models.HospitalStaffingConfig
import com.example.models.HrAccountStatus
import com.example.models.HrPermissions
import com.example.models.LeaveAvailabilityStatus
import com.example.models.PlatformAuditEventType
import com.example.models.ReplacementHistoryEntry
import com.example.models.ReplacementRequest
import com.example.models.ReplacementRequestFormInput
import com.example.models.ReplacementRequestStatus
import com.example.models.RotationPattern
import com.example.models.ShiftAssignment
import com.example.models.ShiftAssignmentFormInput
import com.example.models.ShiftAssignmentType
import com.example.models.ShiftDefinition
import com.example.models.ShortageAlertStatus
import com.example.models.ShortageSeverity
import com.example.models.StaffShortageAlert
import com.example.models.StaffingAggregateStats
import com.example.models.StaffingNotificationCategory
import com.example.models.StaffingRequirement
import com.example.models.StaffingRequirementFormInput
import com.example.models.UserRole
import com.example.models.WeeklyOffException
import com.example.models.WeeklyOffPolicy
import com.example.utils.IdGenerator
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class StaffingCallerAccess(
    val uid: String = "",
    val role: UserRole = UserRole.EMPLOYEE,
    val isAdmin: Boolean = false,
    val canManageShortage: Boolean = false,
    val canManageReplacements: Boolean = false,
)

interface StaffingReplacementRepository {
    suspend fun fetchCallerAccess(hospitalId: String): Result<StaffingCallerAccess>
    fun observeConfig(hospitalId: String): Flow<HospitalStaffingConfig>
    suspend fun saveConfig(hospitalId: String, config: HospitalStaffingConfig, actorLabel: String): Result<HospitalStaffingConfig>

    fun observeRequirements(hospitalId: String): Flow<List<StaffingRequirement>>
    suspend fun saveRequirement(
        hospitalId: String,
        existingId: String?,
        input: StaffingRequirementFormInput,
        department: Department,
        designation: Designation?,
        shift: ShiftDefinition,
        actorLabel: String,
    ): Result<StaffingRequirement>
    suspend fun setRequirementStatus(
        hospitalId: String,
        requirement: StaffingRequirement,
        active: Boolean,
        actorLabel: String,
    ): Result<Unit>

    fun observeAlerts(hospitalId: String): Flow<List<StaffShortageAlert>>
    suspend fun runShortageDetection(
        hospitalId: String,
        dates: List<String>,
        requirements: List<StaffingRequirement>,
        employees: List<Employee>,
        assignments: List<ShiftAssignment>,
        publishedRosterEntries: List<DutyRosterEntry>,
        config: HospitalStaffingConfig,
        actorLabel: String,
    ): Result<List<StaffShortageAlert>>

    fun observeRequests(hospitalId: String): Flow<List<ReplacementRequest>>
    fun observeMyRequests(hospitalId: String, employeeId: String?, employeeUserId: String): Flow<List<ReplacementRequest>>
    fun observeRequestHistory(hospitalId: String, requestId: String): Flow<List<ReplacementHistoryEntry>>
    fun observeAggregateStats(hospitalId: String): Flow<StaffingAggregateStats>
    suspend fun refreshAggregateStats(hospitalId: String): Result<StaffingAggregateStats>

    suspend fun createReplacementRequest(
        hospitalId: String,
        input: ReplacementRequestFormInput,
        originalAssignment: ShiftAssignment,
        replacementEmployee: Employee,
        shift: ShiftDefinition,
        existingAssignments: List<ShiftAssignment>,
        rosterEntries: List<DutyRosterEntry>,
        holidays: List<HolidayRecord>,
        policies: List<WeeklyOffPolicy>,
        rotations: List<RotationPattern>,
        exceptions: List<WeeklyOffException>,
        config: HospitalStaffingConfig,
        actorLabel: String,
    ): Result<ReplacementRequest>

    suspend fun approveOrAdvanceRequest(
        hospitalId: String,
        request: ReplacementRequest,
        config: HospitalStaffingConfig,
        replacementEmployee: Employee,
        shift: ShiftDefinition,
        existingAssignments: List<ShiftAssignment>,
        rosterEntries: List<DutyRosterEntry>,
        holidays: List<HolidayRecord>,
        policies: List<WeeklyOffPolicy>,
        rotations: List<RotationPattern>,
        exceptions: List<WeeklyOffException>,
        actorLabel: String,
        remarks: String = "",
    ): Result<ReplacementRequest>

    suspend fun rejectRequest(
        hospitalId: String,
        request: ReplacementRequest,
        reason: String,
        actorLabel: String,
    ): Result<Unit>

    suspend fun cancelRequest(
        hospitalId: String,
        request: ReplacementRequest,
        reason: String,
        actorLabel: String,
    ): Result<Unit>

    suspend fun executeReplacement(
        hospitalId: String,
        request: ReplacementRequest,
        originalAssignment: ShiftAssignment?,
        linkedRoster: DutyRoster?,
        linkedRosterEntry: DutyRosterEntry?,
        replacementEmployee: Employee,
        shift: ShiftDefinition,
        existingAssignments: List<ShiftAssignment>,
        rosterEntries: List<DutyRosterEntry>,
        holidays: List<HolidayRecord>,
        policies: List<WeeklyOffPolicy>,
        rotations: List<RotationPattern>,
        exceptions: List<WeeklyOffException>,
        actorLabel: String,
    ): Result<ReplacementRequest>
}

/**
 * Multi-tenant Phase 15 repository for Staff Shortage Alerts & Shift Replacement.
 *
 * Key invariants:
 * - Zero hardcoded counts, departments, designations, shifts, or replacement rules.
 * - NEVER writes directly to `shiftAssignments`; ALL assignment cancellations and creations
 *   execute through Phase 12 `ShiftAssignmentRepository` (respecting `shiftSlotLocks`).
 * - When updating a linked Phase 14 roster, NEVER calls `DutyRosterRepository.scheduleEntry`
 *   (which would duplicate the Phase 12 assignment). Instead updates the roster revision,
 *   history, cancels the old roster entry, and records the replacement entry pointing to the
 *   already-created Phase 12 replacement `assignmentId`.
 * - Enforces rollback best-effort and recoverable `EXECUTION_FAILED` state if assignment
 *   creation fails after cancelling the original assignment.
 * - Never permanently deletes requirements, alerts, replacement requests, or history logs.
 * - Remote push notifications remain `NOT_CONFIGURED` on Spark Free Plan; uses in-app `/notifications`.
 */
class FirebaseStaffingReplacementRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val shiftAssignmentRepository: ShiftAssignmentRepository,
) : StaffingReplacementRepository {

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
        val isAdmin = role == UserRole.HOSPITAL_ADMIN && hospitalId == targetHospitalId
        return CallerCtx(
            uid = uid,
            role = role,
            hospitalId = hospitalId,
            hrActive = isAdmin,
            hrPermissions = if (isAdmin) HrPermissions(staffShortageMgmt = true, shiftReplacementMgmt = true) else HrPermissions(),
        )
    }

    private suspend fun requireAdmin(targetHospitalId: String): CallerCtx {
        val ctx = fetchCaller(targetHospitalId)
        if (ctx.role != UserRole.HOSPITAL_ADMIN || ctx.hospitalId != targetHospitalId) {
            throw SecurityException("Hospital Admin access is required.")
        }
        return ctx
    }

    private suspend fun requireShortageManager(targetHospitalId: String): CallerCtx {
        val ctx = fetchCaller(targetHospitalId)
        if (!StaffingPolicy.canManageShortage(ctx.role, ctx.hospitalId, targetHospitalId, ctx.hrPermissions, ctx.hrActive)) {
            throw SecurityException("You do not have permission to manage staff shortage rules.")
        }
        return ctx
    }

    private suspend fun requireReplacementManager(targetHospitalId: String): CallerCtx {
        val ctx = fetchCaller(targetHospitalId)
        if (!StaffingPolicy.canManageReplacements(ctx.role, ctx.hospitalId, targetHospitalId, ctx.hrPermissions, ctx.hrActive)) {
            throw SecurityException("You do not have permission to manage shift replacements.")
        }
        return ctx
    }

    private suspend fun recordAudit(
        hospitalId: String,
        actorUid: String,
        actorRole: UserRole,
        event: PlatformAuditEventType,
        entityType: String,
        entityId: String,
        summary: String,
    ) {
        val logId = IdGenerator.newOperationId("aud")
        val payload = hashMapOf<String, Any>(
            "hospitalId" to hospitalId,
            "actorUid" to actorUid,
            "action" to event.name,
            "entityType" to entityType,
            "entityId" to entityId.take(128),
            "summary" to DocumentIdCardPolicy.sanitizeForAudit("[$actorRole] $summary"),
            "clientOperationId" to IdGenerator.newOperationId("stf_aud"),
            "createdAt" to FieldValue.serverTimestamp(),
        )
        runCatching { db.document("${FirestorePaths.auditLogs(hospitalId)}/$logId").set(payload).await() }
    }

    private suspend fun appendHistory(
        hospitalId: String,
        requestId: String,
        action: String,
        previousStatus: String,
        newStatus: String,
        reason: String?,
        ctx: CallerCtx,
        actorLabel: String,
    ) {
        val histId = IdGenerator.newOperationId("rph")
        val payload = hashMapOf<String, Any?>(
            "hospitalId" to hospitalId,
            "requestId" to requestId,
            "action" to action,
            "previousStatus" to previousStatus,
            "newStatus" to newStatus,
            "reason" to reason?.trim()?.takeIf { it.isNotEmpty() }?.let { DocumentIdCardPolicy.sanitizeForAudit(it).take(240) },
            "actorUid" to ctx.uid,
            "actorRole" to ctx.role.name,
            "actorLabel" to actorLabel.ifBlank { ctx.role.name }.take(80),
            "createdAt" to FieldValue.serverTimestamp(),
        )
        db.document(FirestorePaths.replacementRequestHistoryDoc(hospitalId, requestId, histId)).set(payload).await()
    }

    private suspend fun postNotification(
        hospitalId: String,
        targetUserId: String,
        category: StaffingNotificationCategory,
        title: String,
        message: String,
        entityId: String,
    ) {
        val notifId = IdGenerator.newOperationId("ntf")
        val payload = hashMapOf<String, Any>(
            "hospitalId" to hospitalId,
            "recipientUserId" to targetUserId.ifBlank { "HOSPITAL_STAFFING_MANAGERS" },
            "category" to category.name,
            "title" to title.take(100),
            "message" to message.take(260),
            "entityId" to entityId.take(120),
            "read" to false,
            "channel" to "IN_APP",
            "createdAt" to FieldValue.serverTimestamp(),
        )
        runCatching { db.document("${FirestorePaths.notifications(hospitalId)}/$notifId").set(payload).await() }
    }

    override suspend fun fetchCallerAccess(hospitalId: String): Result<StaffingCallerAccess> = runCatching {
        val ctx = fetchCaller(hospitalId)
        StaffingCallerAccess(
            uid = ctx.uid,
            role = ctx.role,
            isAdmin = ctx.role == UserRole.HOSPITAL_ADMIN && ctx.hospitalId == hospitalId,
            canManageShortage = StaffingPolicy.canManageShortage(ctx.role, ctx.hospitalId, hospitalId, ctx.hrPermissions, ctx.hrActive),
            canManageReplacements = StaffingPolicy.canManageReplacements(ctx.role, ctx.hospitalId, hospitalId, ctx.hrPermissions, ctx.hrActive),
        )
    }.onFailure { if (it is CancellationException) throw it }

    override fun observeConfig(hospitalId: String): Flow<HospitalStaffingConfig> =
        db.document(FirestorePaths.staffingConfigDoc(hospitalId))
            .snapshots()
            .map { snap -> snap.toObject(HospitalStaffingConfig::class.java) ?: HospitalStaffingConfig(hospitalId = hospitalId) }
            .catch { emit(HospitalStaffingConfig(hospitalId = hospitalId)) }

    override suspend fun saveConfig(
        hospitalId: String,
        config: HospitalStaffingConfig,
        actorLabel: String,
    ): Result<HospitalStaffingConfig> = runCatching {
        val ctx = requireAdmin(hospitalId)
        val crit = config.criticalShortagePercent.coerceIn(1, 100)
        val high = config.highShortagePercent.coerceIn(1, crit)
        val med = config.mediumShortagePercent.coerceIn(1, high)
        val low = config.lowShortagePercent.coerceIn(1, med)
        val normalized = config.copy(
            id = "default",
            hospitalId = hospitalId,
            criticalShortagePercent = crit,
            highShortagePercent = high,
            mediumShortagePercent = med,
            lowShortagePercent = low,
            approvalMode = config.parsedApprovalMode().name,
            updatedByUid = ctx.uid,
        )
        val payload = hashMapOf<String, Any>(
            "hospitalId" to hospitalId,
            "criticalShortagePercent" to normalized.criticalShortagePercent,
            "highShortagePercent" to normalized.highShortagePercent,
            "mediumShortagePercent" to normalized.mediumShortagePercent,
            "lowShortagePercent" to normalized.lowShortagePercent,
            "approvalMode" to normalized.approvalMode,
            "requireSeparationOfDuties" to normalized.requireSeparationOfDuties,
            "updatedByUid" to ctx.uid,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        db.document(FirestorePaths.staffingConfigDoc(hospitalId)).set(payload).await()
        recordAudit(
            hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.STAFFING_REQUIREMENT_UPDATED,
            "STAFFING_CONFIG", "default",
            "Updated staffing config by $actorLabel: mode=${normalized.approvalMode}, sod=${normalized.requireSeparationOfDuties}, thresholds=$crit/$high/$med/$low",
        )
        normalized
    }.onFailure { if (it is CancellationException) throw it }

    override fun observeRequirements(hospitalId: String): Flow<List<StaffingRequirement>> =
        db.collection(FirestorePaths.staffingRequirements(hospitalId))
            .orderBy("priority", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.toObjects(StaffingRequirement::class.java) }
            .catch { emit(emptyList()) }

    override suspend fun saveRequirement(
        hospitalId: String,
        existingId: String?,
        input: StaffingRequirementFormInput,
        department: Department,
        designation: Designation?,
        shift: ShiftDefinition,
        actorLabel: String,
    ): Result<StaffingRequirement> = runCatching {
        val ctx = requireShortageManager(hospitalId)
        val check = StaffingPolicy.validateRequirement(input, setOf(department.id), setOf(shift.id))
        if (!check.isValid) throw IllegalArgumentException(check.error ?: "Invalid requirement.")
        if (department.hospitalId.isNotBlank() && department.hospitalId != hospitalId) {
            throw SecurityException("Department belongs to another hospital.")
        }
        if (shift.hospitalId.isNotBlank() && shift.hospitalId != hospitalId) {
            throw SecurityException("Shift belongs to another hospital.")
        }
        if (!shift.active) {
            throw IllegalStateException("Only active shifts can be used for staffing requirements.")
        }

        val isCreate = existingId.isNullOrBlank()
        val id = existingId?.takeIf { it.isNotBlank() } ?: IdGenerator.newOperationId("srq")
        val docRef = db.document(FirestorePaths.staffingRequirementDoc(hospitalId, id))
        val payload = hashMapOf<String, Any?>(
            "hospitalId" to hospitalId,
            "departmentId" to department.id,
            "departmentName" to department.name.take(80),
            "designationId" to designation?.id,
            "designationName" to designation?.title?.take(80),
            "shiftId" to shift.id,
            "shiftCode" to shift.shiftCode.take(24),
            "shiftName" to shift.name.take(80),
            "minimumRequiredStaff" to input.minimumRequiredStaff,
            "effectiveFromIso" to input.effectiveFromIso.trim(),
            "effectiveToIso" to input.effectiveToIso.trim(),
            "priority" to input.priority,
            "status" to "ACTIVE",
            "updatedByUid" to ctx.uid,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (isCreate) {
            payload["createdByUid"] = ctx.uid
            payload["createdByLabel"] = actorLabel.ifBlank { ctx.role.name }.take(80)
            payload["createdAt"] = FieldValue.serverTimestamp()
            docRef.set(payload).await()
        } else {
            docRef.update(payload).await()
        }

        val saved = StaffingRequirement(
            id = id,
            hospitalId = hospitalId,
            departmentId = department.id,
            departmentName = department.name,
            designationId = designation?.id,
            designationName = designation?.title,
            shiftId = shift.id,
            shiftCode = shift.shiftCode,
            shiftName = shift.name,
            minimumRequiredStaff = input.minimumRequiredStaff,
            effectiveFromIso = input.effectiveFromIso.trim(),
            effectiveToIso = input.effectiveToIso.trim(),
            priority = input.priority,
            status = "ACTIVE",
            createdByUid = ctx.uid,
            createdByLabel = actorLabel.ifBlank { ctx.role.name },
            updatedByUid = ctx.uid,
        )
        recordAudit(
            hospitalId, ctx.uid, ctx.role,
            if (isCreate) PlatformAuditEventType.STAFFING_REQUIREMENT_CREATED else PlatformAuditEventType.STAFFING_REQUIREMENT_UPDATED,
            "STAFFING_REQUIREMENT", id, StaffingPolicy.summarizeRequirement(saved),
        )
        runCatching { refreshAggregateStats(hospitalId) }
        saved
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun setRequirementStatus(
        hospitalId: String,
        requirement: StaffingRequirement,
        active: Boolean,
        actorLabel: String,
    ): Result<Unit> = runCatching {
        val ctx = requireShortageManager(hospitalId)
        val newStatus = if (active) "ACTIVE" else "INACTIVE"
        db.document(FirestorePaths.staffingRequirementDoc(hospitalId, requirement.id)).update(
            mapOf(
                "status" to newStatus,
                "updatedByUid" to ctx.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        recordAudit(
            hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.STAFFING_REQUIREMENT_UPDATED,
            "STAFFING_REQUIREMENT", requirement.id,
            "Status changed ${requirement.status} -> $newStatus by $actorLabel",
        )
        runCatching { refreshAggregateStats(hospitalId) }
        Unit
    }.onFailure { if (it is CancellationException) throw it }

    override fun observeAlerts(hospitalId: String): Flow<List<StaffShortageAlert>> =
        db.collection(FirestorePaths.staffShortageAlerts(hospitalId))
            .orderBy("dutyDateIso", Query.Direction.ASCENDING)
            .snapshots()
            .map { snap -> snap.toObjects(StaffShortageAlert::class.java) }
            .catch { emit(emptyList()) }

    override suspend fun runShortageDetection(
        hospitalId: String,
        dates: List<String>,
        requirements: List<StaffingRequirement>,
        employees: List<Employee>,
        assignments: List<ShiftAssignment>,
        publishedRosterEntries: List<DutyRosterEntry>,
        config: HospitalStaffingConfig,
        actorLabel: String,
    ): Result<List<StaffShortageAlert>> = runCatching {
        val ctx = requireShortageManager(hospitalId)
        val detectedAtIso = todayIso()
        val evaluated = StaffingPolicy.detectAllShortages(
            hospitalId = hospitalId,
            requirements = requirements,
            dates = dates,
            employees = employees,
            assignments = assignments,
            publishedRosterEntries = publishedRosterEntries,
            config = config,
            detectedAtIso = detectedAtIso,
        )

        val existingSnap = db.collection(FirestorePaths.staffShortageAlerts(hospitalId)).get(Source.SERVER).await()
        val existingById = existingSnap.toObjects(StaffShortageAlert::class.java).associateBy { it.id }

        val batch = db.batch()
        val newOpenAlerts = mutableListOf<StaffShortageAlert>()
        val resolvedAlerts = mutableListOf<StaffShortageAlert>()

        for (alert in evaluated) {
            val prev = existingById[alert.id]
            val docRef = db.document(FirestorePaths.staffShortageAlertDoc(hospitalId, alert.id))
            val payload = hashMapOf<String, Any?>(
                "hospitalId" to hospitalId,
                "requirementId" to alert.requirementId,
                "departmentId" to alert.departmentId,
                "departmentName" to alert.departmentName.take(80),
                "designationId" to alert.designationId,
                "designationName" to alert.designationName?.take(80),
                "shiftId" to alert.shiftId,
                "shiftCode" to alert.shiftCode.take(24),
                "shiftName" to alert.shiftName.take(80),
                "dutyDateIso" to alert.dutyDateIso,
                "requiredStaff" to alert.requiredStaff,
                "assignedStaff" to alert.assignedStaff,
                "shortageCount" to alert.shortageCount,
                "severity" to alert.severity,
                "status" to alert.status,
                "detectedAtIso" to detectedAtIso,
                "updatedByUid" to ctx.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (prev == null) {
                if (alert.isOpen()) {
                    payload["createdAt"] = FieldValue.serverTimestamp()
                    batch.set(docRef, payload)
                    newOpenAlerts += alert
                }
            } else {
                batch.set(docRef, payload)
                if (!prev.isOpen() && alert.isOpen()) newOpenAlerts += alert
                if (prev.isOpen() && !alert.isOpen()) resolvedAlerts += alert
            }
        }
        batch.commit().await()

        for (a in newOpenAlerts.take(15)) {
            val category = if (a.parsedSeverity() == ShortageSeverity.CRITICAL) {
                StaffingNotificationCategory.CRITICAL_STAFF_SHORTAGE
            } else {
                StaffingNotificationCategory.STAFF_SHORTAGE_DETECTED
            }
            postNotification(
                hospitalId = hospitalId,
                targetUserId = "HOSPITAL_STAFFING_MANAGERS",
                category = category,
                title = "${a.parsedSeverity().label} Shortage · ${a.shiftCode}",
                message = "${a.departmentName} on ${a.dutyDateIso}: ${a.assignedStaff}/${a.requiredStaff} assigned (short ${a.shortageCount}).",
                entityId = a.id,
            )
            recordAudit(
                hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.STAFF_SHORTAGE_DETECTED,
                "STAFF_SHORTAGE_ALERT", a.id,
                "${a.departmentName} ${a.shiftCode} ${a.dutyDateIso} short ${a.shortageCount} (${a.severity}) by $actorLabel",
            )
        }
        for (a in resolvedAlerts.take(15)) {
            recordAudit(
                hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.STAFF_SHORTAGE_RESOLVED,
                "STAFF_SHORTAGE_ALERT", a.id,
                "Resolved ${a.departmentName} ${a.shiftCode} ${a.dutyDateIso} (${a.assignedStaff}/${a.requiredStaff})",
            )
        }
        runCatching { refreshAggregateStats(hospitalId) }
        evaluated
    }.onFailure { if (it is CancellationException) throw it }

    override fun observeRequests(hospitalId: String): Flow<List<ReplacementRequest>> =
        db.collection(FirestorePaths.replacementRequests(hospitalId))
            .orderBy("dutyDateIso", Query.Direction.ASCENDING)
            .snapshots()
            .map { snap -> snap.toObjects(ReplacementRequest::class.java) }
            .catch { emit(emptyList()) }

    override fun observeMyRequests(
        hospitalId: String,
        employeeId: String?,
        employeeUserId: String,
    ): Flow<List<ReplacementRequest>> {
        val asOrig = db.collection(FirestorePaths.replacementRequests(hospitalId))
            .whereEqualTo("originalEmployeeUserId", employeeUserId)
            .snapshots()
            .map { it.toObjects(ReplacementRequest::class.java) }
            .catch { emit(emptyList()) }
        val asRepl = db.collection(FirestorePaths.replacementRequests(hospitalId))
            .whereEqualTo("replacementEmployeeUserId", employeeUserId)
            .snapshots()
            .map { it.toObjects(ReplacementRequest::class.java) }
            .catch { emit(emptyList()) }
        return combine(asOrig, asRepl) { orig, repl ->
            (orig + repl)
                .distinctBy { it.id }
                .filter { employeeId.isNullOrBlank() || it.originalEmployeeId == employeeId || it.replacementEmployeeId == employeeId || it.originalEmployeeUserId == employeeUserId || it.replacementEmployeeUserId == employeeUserId }
                .sortedByDescending { it.dutyDateIso }
        }
    }

    override fun observeRequestHistory(hospitalId: String, requestId: String): Flow<List<ReplacementHistoryEntry>> =
        db.collection(FirestorePaths.replacementRequestHistory(hospitalId, requestId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.toObjects(ReplacementHistoryEntry::class.java) }
            .catch { emit(emptyList()) }

    override fun observeAggregateStats(hospitalId: String): Flow<StaffingAggregateStats> =
        db.document(FirestorePaths.staffingStatsDoc(hospitalId))
            .snapshots()
            .map { snap -> snap.toObject(StaffingAggregateStats::class.java) ?: StaffingAggregateStats() }
            .catch { emit(StaffingAggregateStats()) }

    override suspend fun refreshAggregateStats(hospitalId: String): Result<StaffingAggregateStats> = runCatching {
        val reqSnap = db.collection(FirestorePaths.staffingRequirements(hospitalId)).get(Source.SERVER).await()
        val alertSnap = db.collection(FirestorePaths.staffShortageAlerts(hospitalId)).get(Source.SERVER).await()
        val replSnap = db.collection(FirestorePaths.replacementRequests(hospitalId)).get(Source.SERVER).await()

        val reqs = reqSnap.toObjects(StaffingRequirement::class.java)
        val alerts = alertSnap.toObjects(StaffShortageAlert::class.java)
        val repls = replSnap.toObjects(ReplacementRequest::class.java)

        val open = alerts.filter { it.isOpen() }
        val stats = StaffingAggregateStats(
            totalRequirements = reqs.count { it.isActive() },
            totalOpenAlerts = open.size,
            criticalAlerts = open.count { it.parsedSeverity() == ShortageSeverity.CRITICAL },
            highAlerts = open.count { it.parsedSeverity() == ShortageSeverity.HIGH },
            resolvedAlerts = alerts.count { !it.isOpen() },
            pendingReplacements = repls.count {
                it.parsedStatus() in setOf(
                    ReplacementRequestStatus.PENDING,
                    ReplacementRequestStatus.HR_APPROVED,
                    ReplacementRequestStatus.APPROVED,
                    ReplacementRequestStatus.EXECUTION_FAILED,
                )
            },
            completedReplacements = repls.count { it.parsedStatus() == ReplacementRequestStatus.COMPLETED },
        )
        db.document(FirestorePaths.staffingStatsDoc(hospitalId)).set(
            hashMapOf(
                "totalRequirements" to stats.totalRequirements,
                "totalOpenAlerts" to stats.totalOpenAlerts,
                "criticalAlerts" to stats.criticalAlerts,
                "highAlerts" to stats.highAlerts,
                "resolvedAlerts" to stats.resolvedAlerts,
                "pendingReplacements" to stats.pendingReplacements,
                "completedReplacements" to stats.completedReplacements,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        stats
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun createReplacementRequest(
        hospitalId: String,
        input: ReplacementRequestFormInput,
        originalAssignment: ShiftAssignment,
        replacementEmployee: Employee,
        shift: ShiftDefinition,
        existingAssignments: List<ShiftAssignment>,
        rosterEntries: List<DutyRosterEntry>,
        holidays: List<HolidayRecord>,
        policies: List<WeeklyOffPolicy>,
        rotations: List<RotationPattern>,
        exceptions: List<WeeklyOffException>,
        config: HospitalStaffingConfig,
        actorLabel: String,
    ): Result<ReplacementRequest> = runCatching {
        val ctx = requireReplacementManager(hospitalId)
        val cleanReason = input.reason.trim()
        if (cleanReason.length < 3) throw IllegalArgumentException("Enter a replacement reason (3+ chars).")
        if (!originalAssignment.isActive()) throw IllegalStateException("Only active shift assignments can be replaced.")
        if (originalAssignment.hospitalId != hospitalId) throw SecurityException("Original assignment belongs to another hospital.")
        if (StaffingPolicy.isSelfReplacementAttempt(ctx.uid, originalAssignment.employeeUserId, replacementEmployee.userId)) {
            throw SecurityException("Self-replacement is not permitted.")
        }

        val candidateEval = StaffingPolicy.evaluateReplacementCandidate(
            hospitalId = hospitalId,
            candidate = replacementEmployee,
            originalEmployeeId = originalAssignment.employeeId,
            requiredDepartmentId = originalAssignment.departmentId,
            requiredDesignationId = null,
            shift = shift,
            dutyDateIso = originalAssignment.startDateIso,
            existingAssignments = existingAssignments,
            rosterEntries = rosterEntries,
            holidays = holidays,
            policies = policies,
            rotations = rotations,
            exceptions = exceptions,
        )
        if (!candidateEval.eligible) {
            throw IllegalStateException(candidateEval.blockingReason ?: "Replacement employee is not eligible.")
        }

        // Prevent duplicate active replacement requests for the same original assignment
        val dupSnap = db.collection(FirestorePaths.replacementRequests(hospitalId))
            .whereEqualTo("originalAssignmentId", originalAssignment.id)
            .get(Source.SERVER)
            .await()
        val hasOpenDup = dupSnap.toObjects(ReplacementRequest::class.java).any {
            it.parsedStatus() in setOf(
                ReplacementRequestStatus.PENDING,
                ReplacementRequestStatus.HR_APPROVED,
                ReplacementRequestStatus.APPROVED,
                ReplacementRequestStatus.EXECUTION_FAILED,
            )
        }
        if (hasOpenDup) {
            throw IllegalStateException("An active replacement request already exists for this assignment.")
        }

        val reqId = IdGenerator.newOperationId("rpl")
        val payload = hashMapOf<String, Any?>(
            "hospitalId" to hospitalId,
            "shortageAlertId" to input.shortageAlertId,
            "originalAssignmentId" to originalAssignment.id,
            "replacementAssignmentId" to null,
            "originalEmployeeId" to originalAssignment.employeeId,
            "originalEmployeeCode" to originalAssignment.employeeCode.take(32),
            "originalEmployeeName" to originalAssignment.employeeName.take(80),
            "originalEmployeeUserId" to originalAssignment.employeeUserId,
            "replacementEmployeeId" to replacementEmployee.id,
            "replacementEmployeeCode" to replacementEmployee.employeeCode.take(32),
            "replacementEmployeeName" to replacementEmployee.fullName.take(80),
            "replacementEmployeeUserId" to replacementEmployee.userId,
            "departmentId" to originalAssignment.departmentId,
            "departmentName" to originalAssignment.departmentName?.take(80),
            "shiftId" to shift.id,
            "shiftCode" to shift.shiftCode.take(24),
            "shiftName" to shift.name.take(80),
            "dutyDateIso" to originalAssignment.startDateIso,
            "linkedRosterId" to input.linkedRosterId,
            "linkedRosterEntryId" to input.linkedRosterEntryId,
            "replacementReason" to DocumentIdCardPolicy.sanitizeForAudit(cleanReason).take(240),
            "conflictWarningSummary" to candidateEval.conflictWarning?.take(200),
            "leaveAvailability" to LeaveAvailabilityStatus.NOT_VERIFIED,
            "status" to ReplacementRequestStatus.PENDING.name,
            "requestedByUid" to ctx.uid,
            "requestedByLabel" to actorLabel.ifBlank { ctx.role.name }.take(80),
            "updatedByUid" to ctx.uid,
            "requestedAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        db.document(FirestorePaths.replacementRequestDoc(hospitalId, reqId)).set(payload).await()

        val created = ReplacementRequest(
            id = reqId,
            hospitalId = hospitalId,
            shortageAlertId = input.shortageAlertId,
            originalAssignmentId = originalAssignment.id,
            originalEmployeeId = originalAssignment.employeeId,
            originalEmployeeCode = originalAssignment.employeeCode,
            originalEmployeeName = originalAssignment.employeeName,
            originalEmployeeUserId = originalAssignment.employeeUserId,
            replacementEmployeeId = replacementEmployee.id,
            replacementEmployeeCode = replacementEmployee.employeeCode,
            replacementEmployeeName = replacementEmployee.fullName,
            replacementEmployeeUserId = replacementEmployee.userId,
            departmentId = originalAssignment.departmentId,
            departmentName = originalAssignment.departmentName,
            shiftId = shift.id,
            shiftCode = shift.shiftCode,
            shiftName = shift.name,
            dutyDateIso = originalAssignment.startDateIso,
            linkedRosterId = input.linkedRosterId,
            linkedRosterEntryId = input.linkedRosterEntryId,
            replacementReason = cleanReason,
            conflictWarningSummary = candidateEval.conflictWarning,
            leaveAvailability = LeaveAvailabilityStatus.NOT_VERIFIED,
            status = ReplacementRequestStatus.PENDING.name,
            requestedByUid = ctx.uid,
            requestedByLabel = actorLabel.ifBlank { ctx.role.name },
            updatedByUid = ctx.uid,
        )
        appendHistory(
            hospitalId, reqId, PlatformAuditEventType.REPLACEMENT_REQUESTED.name,
            "NONE", ReplacementRequestStatus.PENDING.name, cleanReason, ctx, actorLabel,
        )
        recordAudit(
            hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.REPLACEMENT_REQUESTED,
            "REPLACEMENT_REQUEST", reqId, StaffingPolicy.summarizeRequest(created),
        )
        postNotification(
            hospitalId = hospitalId,
            targetUserId = "HOSPITAL_STAFFING_MANAGERS",
            category = StaffingNotificationCategory.REPLACEMENT_APPROVAL_REQUIRED,
            title = "Replacement Approval Required · ${shift.shiftCode}",
            message = "${originalAssignment.employeeName} -> ${replacementEmployee.fullName} on ${originalAssignment.startDateIso} (${config.parsedApprovalMode().label}).",
            entityId = reqId,
        )
        runCatching { refreshAggregateStats(hospitalId) }
        created
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun approveOrAdvanceRequest(
        hospitalId: String,
        request: ReplacementRequest,
        config: HospitalStaffingConfig,
        replacementEmployee: Employee,
        shift: ShiftDefinition,
        existingAssignments: List<ShiftAssignment>,
        rosterEntries: List<DutyRosterEntry>,
        holidays: List<HolidayRecord>,
        policies: List<WeeklyOffPolicy>,
        rotations: List<RotationPattern>,
        exceptions: List<WeeklyOffException>,
        actorLabel: String,
        remarks: String,
    ): Result<ReplacementRequest> = runCatching {
        val ctx = requireReplacementManager(hospitalId)
        val hasPerm = StaffingPolicy.canManageReplacements(ctx.role, ctx.hospitalId, hospitalId, ctx.hrPermissions, ctx.hrActive)

        val candidateEval = StaffingPolicy.evaluateReplacementCandidate(
            hospitalId = hospitalId,
            candidate = replacementEmployee,
            originalEmployeeId = request.originalEmployeeId,
            requiredDepartmentId = request.departmentId,
            requiredDesignationId = null,
            shift = shift,
            dutyDateIso = request.dutyDateIso,
            existingAssignments = existingAssignments,
            rosterEntries = rosterEntries,
            holidays = holidays,
            policies = policies,
            rotations = rotations,
            exceptions = exceptions,
        )
        if (!candidateEval.eligible) {
            throw IllegalStateException("Candidate is no longer eligible: ${candidateEval.blockingReason}")
        }

        val docRef = db.document(FirestorePaths.replacementRequestDoc(hospitalId, request.id))
        val (prevStatus, nextStatus) = db.runTransaction { tx ->
            val snap = tx.get(docRef)
            if (!snap.exists()) throw IllegalStateException("Replacement request not found.")
            val live = snap.toObject(ReplacementRequest::class.java) ?: throw IllegalStateException("Invalid request document.")
            val gate = StaffingPolicy.canApproveStep(live, ctx.uid, ctx.role, hasPerm, config)
            if (!gate.isValid) throw SecurityException(gate.error ?: "Approval not allowed.")
            val currentStatus = live.parsedStatus()
            val targetStatus = StaffingPolicy.nextStatusOnApproval(currentStatus, ctx.role, config)
            val updates = hashMapOf<String, Any?>(
                "status" to targetStatus.name,
                "conflictWarningSummary" to candidateEval.conflictWarning?.take(200),
                "updatedByUid" to ctx.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (targetStatus == ReplacementRequestStatus.HR_APPROVED) {
                updates["hrApprovedByUid"] = ctx.uid
                updates["hrApprovedByLabel"] = actorLabel.ifBlank { ctx.role.name }.take(80)
            } else if (targetStatus == ReplacementRequestStatus.APPROVED) {
                updates["approvedByUid"] = ctx.uid
                updates["approvedByLabel"] = actorLabel.ifBlank { ctx.role.name }.take(80)
                updates["approvedAt"] = FieldValue.serverTimestamp()
            }
            tx.update(docRef, updates)
            currentStatus to targetStatus
        }.await()

        appendHistory(
            hospitalId, request.id, PlatformAuditEventType.REPLACEMENT_APPROVED.name,
            prevStatus.name, nextStatus.name, remarks.ifBlank { null }, ctx, actorLabel,
        )
        recordAudit(
            hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.REPLACEMENT_APPROVED,
            "REPLACEMENT_REQUEST", request.id,
            "${prevStatus.name} -> ${nextStatus.name} by $actorLabel",
        )
        if (nextStatus == ReplacementRequestStatus.APPROVED && request.originalEmployeeUserId.isNotBlank()) {
            postNotification(
                hospitalId, request.originalEmployeeUserId, StaffingNotificationCategory.REPLACEMENT_APPROVED,
                "Shift Replacement Approved · ${request.shiftCode}",
                "Your shift on ${request.dutyDateIso} replacement with ${request.replacementEmployeeName} has been approved.",
                request.id,
            )
        }
        runCatching { refreshAggregateStats(hospitalId) }
        request.copy(status = nextStatus.name, updatedByUid = ctx.uid)
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun rejectRequest(
        hospitalId: String,
        request: ReplacementRequest,
        reason: String,
        actorLabel: String,
    ): Result<Unit> = runCatching {
        val ctx = requireReplacementManager(hospitalId)
        val cleanReason = reason.trim()
        if (cleanReason.length < 3) throw IllegalArgumentException("Provide a rejection reason (3+ chars).")
        val docRef = db.document(FirestorePaths.replacementRequestDoc(hospitalId, request.id))
        val prevStatus = db.runTransaction { tx ->
            val snap = tx.get(docRef)
            val live = snap.toObject(ReplacementRequest::class.java) ?: throw IllegalStateException("Request not found.")
            if (live.isTerminal()) throw IllegalStateException("Request is already ${live.parsedStatus().label}.")
            tx.update(
                docRef,
                mapOf(
                    "status" to ReplacementRequestStatus.REJECTED.name,
                    "rejectionReason" to DocumentIdCardPolicy.sanitizeForAudit(cleanReason).take(240),
                    "updatedByUid" to ctx.uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            live.parsedStatus()
        }.await()

        appendHistory(
            hospitalId, request.id, PlatformAuditEventType.REPLACEMENT_REJECTED.name,
            prevStatus.name, ReplacementRequestStatus.REJECTED.name, cleanReason, ctx, actorLabel,
        )
        recordAudit(
            hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.REPLACEMENT_REJECTED,
            "REPLACEMENT_REQUEST", request.id, "Rejected: $cleanReason",
        )
        if (request.requestedByUid.isNotBlank()) {
            postNotification(
                hospitalId, request.requestedByUid, StaffingNotificationCategory.REPLACEMENT_REJECTED,
                "Replacement Rejected · ${request.shiftCode}",
                "${request.originalEmployeeName} -> ${request.replacementEmployeeName} on ${request.dutyDateIso}: $cleanReason",
                request.id,
            )
        }
        runCatching { refreshAggregateStats(hospitalId) }
        Unit
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun cancelRequest(
        hospitalId: String,
        request: ReplacementRequest,
        reason: String,
        actorLabel: String,
    ): Result<Unit> = runCatching {
        val ctx = requireReplacementManager(hospitalId)
        val cleanReason = reason.trim()
        if (cleanReason.length < 3) throw IllegalArgumentException("Provide a cancellation reason (3+ chars).")
        val docRef = db.document(FirestorePaths.replacementRequestDoc(hospitalId, request.id))
        val prevStatus = db.runTransaction { tx ->
            val snap = tx.get(docRef)
            val live = snap.toObject(ReplacementRequest::class.java) ?: throw IllegalStateException("Request not found.")
            if (live.parsedStatus() == ReplacementRequestStatus.COMPLETED) {
                throw IllegalStateException("Completed replacements cannot be cancelled.")
            }
            if (live.parsedStatus() == ReplacementRequestStatus.CANCELLED) {
                throw IllegalStateException("Request is already cancelled.")
            }
            tx.update(
                docRef,
                mapOf(
                    "status" to ReplacementRequestStatus.CANCELLED.name,
                    "rejectionReason" to DocumentIdCardPolicy.sanitizeForAudit(cleanReason).take(240),
                    "updatedByUid" to ctx.uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            live.parsedStatus()
        }.await()

        appendHistory(
            hospitalId, request.id, PlatformAuditEventType.REPLACEMENT_CANCELLED.name,
            prevStatus.name, ReplacementRequestStatus.CANCELLED.name, cleanReason, ctx, actorLabel,
        )
        recordAudit(
            hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.REPLACEMENT_CANCELLED,
            "REPLACEMENT_REQUEST", request.id, "Cancelled: $cleanReason",
        )
        runCatching { refreshAggregateStats(hospitalId) }
        Unit
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun executeReplacement(
        hospitalId: String,
        request: ReplacementRequest,
        originalAssignment: ShiftAssignment?,
        linkedRoster: DutyRoster?,
        linkedRosterEntry: DutyRosterEntry?,
        replacementEmployee: Employee,
        shift: ShiftDefinition,
        existingAssignments: List<ShiftAssignment>,
        rosterEntries: List<DutyRosterEntry>,
        holidays: List<HolidayRecord>,
        policies: List<WeeklyOffPolicy>,
        rotations: List<RotationPattern>,
        exceptions: List<WeeklyOffException>,
        actorLabel: String,
    ): Result<ReplacementRequest> = runCatching {
        val ctx = requireReplacementManager(hospitalId)
        val docRef = db.document(FirestorePaths.replacementRequestDoc(hospitalId, request.id))
        val live = docRef.get(Source.SERVER).await().toObject(ReplacementRequest::class.java)
            ?: throw IllegalStateException("Replacement request not found.")

        // Idempotent return if already completed
        if (live.parsedStatus() == ReplacementRequestStatus.COMPLETED) return@runCatching live
        if (live.parsedStatus() !in setOf(ReplacementRequestStatus.APPROVED, ReplacementRequestStatus.EXECUTION_FAILED)) {
            throw IllegalStateException("Only APPROVED (or retryable EXECUTION_FAILED) requests can be executed.")
        }

        val candidateEval = StaffingPolicy.evaluateReplacementCandidate(
            hospitalId = hospitalId,
            candidate = replacementEmployee,
            originalEmployeeId = live.originalEmployeeId,
            requiredDepartmentId = live.departmentId,
            requiredDesignationId = null,
            shift = shift,
            dutyDateIso = live.dutyDateIso,
            existingAssignments = existingAssignments,
            rosterEntries = rosterEntries,
            holidays = holidays,
            policies = policies,
            rotations = rotations,
            exceptions = exceptions,
        )
        if (!candidateEval.eligible) {
            throw IllegalStateException(candidateEval.blockingReason ?: "Replacement employee is no longer eligible.")
        }

        val origAssign = originalAssignment ?: existingAssignments.firstOrNull { it.id == live.originalAssignmentId }
        var cancelledOriginal = false
        if (origAssign != null && origAssign.isActive()) {
            val cancelRes = shiftAssignmentRepository.cancelAssignment(
                hospitalId = hospitalId,
                assignmentId = origAssign.id,
                existing = origAssign,
                reason = "Replaced by ${replacementEmployee.employeeCode} (Request ${live.id})",
                actorLabel = actorLabel,
            )
            if (cancelRes.isFailure) {
                val err = cancelRes.exceptionOrNull()?.message ?: "Failed to cancel original assignment."
                markExecutionFailed(hospitalId, live, err, ctx, actorLabel)
                throw IllegalStateException(err)
            }
            cancelledOriginal = true
        }

        val newAssignmentRes = shiftAssignmentRepository.createAssignment(
            hospitalId = hospitalId,
            input = ShiftAssignmentFormInput(
                employeeId = replacementEmployee.id,
                shiftId = shift.id,
                startDateIso = live.dutyDateIso,
                endDateIso = live.dutyDateIso,
                assignmentType = ShiftAssignmentType.DAILY,
                notes = "Replacement for ${live.originalEmployeeCode} (Req ${live.id})",
            ),
            actorLabel = actorLabel,
        )

        if (newAssignmentRes.isFailure) {
            val err = newAssignmentRes.exceptionOrNull()?.message ?: "Failed to create replacement assignment."
            // Best-effort rollback of original assignment if we just cancelled it
            if (cancelledOriginal && origAssign != null) {
                runCatching {
                    shiftAssignmentRepository.createAssignment(
                        hospitalId = hospitalId,
                        input = ShiftAssignmentFormInput(
                            employeeId = origAssign.employeeId,
                            shiftId = origAssign.shiftId,
                            startDateIso = origAssign.startDateIso,
                            endDateIso = origAssign.endDateIso,
                            assignmentType = origAssign.parsedType(),
                            notes = "Rollback restore after failed replacement ${live.id}",
                        ),
                        actorLabel = actorLabel,
                    )
                }
            }
            markExecutionFailed(hospitalId, live, err, ctx, actorLabel)
            throw IllegalStateException(err)
        }

        val newAssignment = newAssignmentRes.getOrThrow()

        // Safe Phase 14 roster update WITHOUT calling scheduleEntry (which would duplicate the Phase 12 assignment).
        if (!live.linkedRosterId.isNullOrBlank()) {
            runCatching {
                val rosterRef = db.document(FirestorePaths.dutyRosterDoc(hospitalId, live.linkedRosterId))
                val rosterObj = linkedRoster ?: rosterRef.get(Source.SERVER).await().toObject(DutyRoster::class.java)
                if (rosterObj != null) {
                    val nextRev = if (rosterObj.isPublished()) rosterObj.revision + 1 else rosterObj.revision
                    rosterRef.update(
                        mapOf(
                            "revision" to nextRev,
                            "lastRevisedReason" to "Replacement ${live.originalEmployeeCode} -> ${replacementEmployee.employeeCode} (Req ${live.id})",
                            "updatedByUid" to ctx.uid,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    ).await()
                    if (!live.linkedRosterEntryId.isNullOrBlank()) {
                        db.document(FirestorePaths.dutyRosterEntryDoc(hospitalId, live.linkedRosterId, live.linkedRosterEntryId)).update(
                            mapOf(
                                "dutyStatus" to DutyEntryStatus.CANCELLED.name,
                                "updatedByUid" to ctx.uid,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        ).await()
                    }
                    val newEntryId = IdGenerator.newOperationId("dre")
                    val conflict = DutyRosterPolicy.evaluateCalendarConflict(
                        employeeId = replacementEmployee.id,
                        departmentId = replacementEmployee.departmentId,
                        dateIso = live.dutyDateIso,
                        holidays = holidays,
                        policies = policies,
                        rotations = rotations,
                        exceptions = exceptions,
                    )
                    val entryPayload = hashMapOf<String, Any?>(
                        "hospitalId" to hospitalId,
                        "rosterId" to live.linkedRosterId,
                        "assignmentId" to newAssignment.id,
                        "employeeId" to replacementEmployee.id,
                        "employeeCode" to replacementEmployee.employeeCode,
                        "employeeName" to replacementEmployee.fullName,
                        "employeeUserId" to replacementEmployee.userId,
                        "departmentId" to replacementEmployee.departmentId,
                        "departmentName" to (live.departmentName ?: linkedRosterEntry?.departmentName),
                        "designationId" to replacementEmployee.designationId,
                        "designationName" to linkedRosterEntry?.designationName,
                        "shiftId" to shift.id,
                        "shiftCode" to shift.shiftCode,
                        "shiftName" to shift.name,
                        "shiftType" to shift.shiftType,
                        "dutyDateIso" to live.dutyDateIso,
                        "startTimeLocal" to shift.startTimeLocal,
                        "endTimeLocal" to shift.endTimeLocal,
                        "overnight" to shift.overnight,
                        "breakDurationMinutes" to shift.breakDurationMinutes,
                        "dutyStatus" to DutyEntryStatus.SCHEDULED.name,
                        "rosterStatusSnapshot" to if (rosterObj.isPublished()) DutyRosterStatus.PUBLISHED.name else DutyRosterStatus.DRAFT.name,
                        "leaveAvailability" to LeaveAvailabilityStatus.NOT_VERIFIED,
                        "conflictType" to if (conflict.hasConflict) conflict.type.name else DutyConflictType.NONE.name,
                        "conflictDetails" to conflict.details,
                        "conflictReviewDecision" to "NONE",
                        "updatedByUid" to ctx.uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    db.document(FirestorePaths.dutyRosterEntryDoc(hospitalId, live.linkedRosterId, newEntryId)).set(entryPayload).await()
                    val histId = IdGenerator.newOperationId("drh")
                    db.document(FirestorePaths.dutyRosterHistoryDoc(hospitalId, live.linkedRosterId, histId)).set(
                        hashMapOf(
                            "hospitalId" to hospitalId,
                            "rosterId" to live.linkedRosterId,
                            "action" to PlatformAuditEventType.REPLACEMENT_EXECUTED.name,
                            "revision" to nextRev,
                            "previousSummary" to "${live.originalEmployeeCode} ${live.shiftCode} ${live.dutyDateIso}",
                            "newSummary" to "${replacementEmployee.employeeCode} ${live.shiftCode} ${live.dutyDateIso} (Asgn ${newAssignment.id})",
                            "reason" to "Shift replacement request ${live.id}",
                            "actorUid" to ctx.uid,
                            "actorRole" to ctx.role.name,
                            "actorLabel" to actorLabel.ifBlank { ctx.role.name }.take(80),
                            "createdAt" to FieldValue.serverTimestamp(),
                        ),
                    ).await()
                }
            }
        }

        docRef.update(
            mapOf(
                "status" to ReplacementRequestStatus.COMPLETED.name,
                "replacementAssignmentId" to newAssignment.id,
                "executionError" to null,
                "updatedByUid" to ctx.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()

        val completed = live.copy(
            status = ReplacementRequestStatus.COMPLETED.name,
            replacementAssignmentId = newAssignment.id,
            executionError = null,
            updatedByUid = ctx.uid,
        )
        appendHistory(
            hospitalId, live.id, PlatformAuditEventType.REPLACEMENT_EXECUTED.name,
            live.status, ReplacementRequestStatus.COMPLETED.name,
            "Executed via assignment ${newAssignment.id}", ctx, actorLabel,
        )
        recordAudit(
            hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.REPLACEMENT_EXECUTED,
            "REPLACEMENT_REQUEST", live.id,
            "Replaced ${live.originalEmployeeCode} -> ${replacementEmployee.employeeCode} on ${live.dutyDateIso} (asgn=${newAssignment.id})",
        )
        if (replacementEmployee.userId.isNotBlank()) {
            postNotification(
                hospitalId, replacementEmployee.userId, StaffingNotificationCategory.REPLACEMENT_DUTY_ASSIGNED,
                "Replacement Duty Assigned · ${shift.shiftCode}",
                "You are assigned ${shift.shiftCode} (${shift.startTimeLocal}-${shift.endTimeLocal}) on ${live.dutyDateIso} replacing ${live.originalEmployeeName}.",
                live.id,
            )
        }
        if (live.originalEmployeeUserId.isNotBlank()) {
            postNotification(
                hospitalId, live.originalEmployeeUserId, StaffingNotificationCategory.REPLACEMENT_CANCELLED,
                "Original Duty Replaced · ${shift.shiftCode}",
                "Your shift on ${live.dutyDateIso} has been replaced by ${replacementEmployee.fullName}.",
                live.id,
            )
        }
        runCatching { refreshAggregateStats(hospitalId) }
        completed
    }.onFailure { if (it is CancellationException) throw it }

    private suspend fun markExecutionFailed(
        hospitalId: String,
        req: ReplacementRequest,
        errorMsg: String,
        ctx: CallerCtx,
        actorLabel: String,
    ) {
        runCatching {
            db.document(FirestorePaths.replacementRequestDoc(hospitalId, req.id)).update(
                mapOf(
                    "status" to ReplacementRequestStatus.EXECUTION_FAILED.name,
                    "executionError" to errorMsg.take(240),
                    "updatedByUid" to ctx.uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            appendHistory(
                hospitalId, req.id, "REPLACEMENT_EXECUTION_FAILED",
                req.status, ReplacementRequestStatus.EXECUTION_FAILED.name, errorMsg, ctx, actorLabel,
            )
        }
    }
}
