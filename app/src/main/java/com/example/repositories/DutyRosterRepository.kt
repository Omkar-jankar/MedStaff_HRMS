package com.example.repositories

import com.example.data.remote.FirestorePaths
import com.example.domain.usecase.DocumentIdCardPolicy
import com.example.domain.usecase.DutyRosterPolicy
import com.example.domain.usecase.ShiftAssignmentPolicy
import com.example.models.BulkDutyExecutionItem
import com.example.models.BulkDutyExecutionResult
import com.example.models.ConflictReviewDecision
import com.example.models.Department
import com.example.models.Designation
import com.example.models.DutyConflictType
import com.example.models.DutyEntryFormInput
import com.example.models.DutyEntryStatus
import com.example.models.DutyRoster
import com.example.models.DutyRosterAggregateStats
import com.example.models.DutyRosterEntry
import com.example.models.DutyRosterFormInput
import com.example.models.DutyRosterHistoryEntry
import com.example.models.DutyRosterNotificationCategory
import com.example.models.DutyRosterStatus
import com.example.models.Employee
import com.example.models.HolidayRecord
import com.example.models.HrAccountStatus
import com.example.models.HrPermissions
import com.example.models.LeaveAvailabilityStatus
import com.example.models.PlatformAuditEventType
import com.example.models.RotationPattern
import com.example.models.ShiftAssignment
import com.example.models.ShiftAssignmentFormInput
import com.example.models.ShiftAssignmentType
import com.example.models.ShiftDefinition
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

interface DutyRosterRepository {
    suspend fun fetchCallerCanManage(hospitalId: String): Result<Boolean>
    fun observeRosters(hospitalId: String): Flow<List<DutyRoster>>
    fun observePublishedRosters(hospitalId: String): Flow<List<DutyRoster>>
    fun observeRosterEntries(hospitalId: String, rosterId: String): Flow<List<DutyRosterEntry>>
    fun observeMyRosterEntries(
        hospitalId: String,
        rosterId: String,
        employeeId: String?,
        employeeUserId: String,
    ): Flow<List<DutyRosterEntry>>
    fun observeRosterHistory(hospitalId: String, rosterId: String): Flow<List<DutyRosterHistoryEntry>>
    fun observeAggregateStats(hospitalId: String): Flow<DutyRosterAggregateStats>
    suspend fun refreshAggregateStats(hospitalId: String): Result<DutyRosterAggregateStats>

    suspend fun createRoster(
        hospitalId: String,
        input: DutyRosterFormInput,
        departmentName: String,
        actorLabel: String,
    ): Result<DutyRoster>

    suspend fun updateDraftRoster(
        hospitalId: String,
        existing: DutyRoster,
        input: DutyRosterFormInput,
        departmentName: String,
        actorLabel: String,
    ): Result<DutyRoster>

    suspend fun scheduleEntry(
        hospitalId: String,
        roster: DutyRoster,
        input: DutyEntryFormInput,
        employee: Employee,
        department: Department?,
        designation: Designation?,
        shift: ShiftDefinition,
        existingAssignments: List<ShiftAssignment>,
        holidays: List<HolidayRecord>,
        policies: List<WeeklyOffPolicy>,
        rotations: List<RotationPattern>,
        exceptions: List<WeeklyOffException>,
        actorLabel: String,
        revisionReason: String? = null,
    ): Result<DutyRosterEntry>

    suspend fun bulkScheduleEntries(
        hospitalId: String,
        roster: DutyRoster,
        employees: List<Employee>,
        departmentsById: Map<String, Department>,
        designationsById: Map<String, Designation>,
        shift: ShiftDefinition,
        dates: List<String>,
        existingAssignments: List<ShiftAssignment>,
        holidays: List<HolidayRecord>,
        policies: List<WeeklyOffPolicy>,
        rotations: List<RotationPattern>,
        exceptions: List<WeeklyOffException>,
        confirmConflictExceptions: Boolean,
        conflictReason: String,
        actorLabel: String,
    ): Result<BulkDutyExecutionResult>

    suspend fun cancelRosterEntry(
        hospitalId: String,
        roster: DutyRoster,
        entry: DutyRosterEntry,
        existingAssignment: ShiftAssignment?,
        reason: String,
        actorLabel: String,
    ): Result<Unit>

    suspend fun reviewEntryConflict(
        hospitalId: String,
        roster: DutyRoster,
        entry: DutyRosterEntry,
        decision: ConflictReviewDecision,
        reason: String,
        actorLabel: String,
    ): Result<Unit>

    suspend fun publishRoster(
        hospitalId: String,
        roster: DutyRoster,
        entries: List<DutyRosterEntry>,
        knownActiveAssignmentIds: Set<String>,
        actorLabel: String,
    ): Result<DutyRoster>

    suspend fun revisePublishedRoster(
        hospitalId: String,
        roster: DutyRoster,
        reason: String,
        actorLabel: String,
    ): Result<DutyRoster>

    suspend fun archiveRoster(
        hospitalId: String,
        roster: DutyRoster,
        reason: String,
        actorLabel: String,
    ): Result<Unit>
}

/**
 * Multi-tenant Phase 14 repository for Monthly Duty Roster Management.
 *
 * Key invariants:
 * - Reuses Phase 12 `ShiftAssignmentRepository` for ALL shift assignment creation/updates/cancellation.
 *   Never writes duplicate assignment documents and never bypasses Phase 12 `shiftSlotLocks`.
 * - Reuses Phase 6 `HrPermissionKey.SHIFT_ROSTER_MGMT` (`shiftRosterMgmt`) with zero auto-granting.
 * - Uses transactional `/dutyRosterLocks/{deptKey_YYYY_MM}` to block duplicate active/published rosters.
 * - Never permanently deletes rosters, entries, locks, or immutable history records.
 * - Remote push notifications remain `NOT_CONFIGURED` on Spark Free Plan; uses in-app `/notifications`.
 */
class FirebaseDutyRosterRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val shiftAssignmentRepository: ShiftAssignmentRepository,
) : DutyRosterRepository {

    private data class CallerCtx(
        val uid: String,
        val role: UserRole,
        val hospitalId: String?,
        val hrActive: Boolean,
        val hrPermissions: HrPermissions,
    )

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
        return CallerCtx(uid, role, hospitalId, isAdmin, if (isAdmin) HrPermissions(shiftRosterMgmt = true) else HrPermissions())
    }

    private suspend fun requireManager(targetHospitalId: String): CallerCtx {
        val ctx = fetchCaller(targetHospitalId)
        if (!DutyRosterPolicy.canManageRosters(ctx.role, ctx.hospitalId, targetHospitalId, ctx.hrPermissions, ctx.hrActive)) {
            throw SecurityException("You do not have permission to manage duty rosters.")
        }
        return ctx
    }

    private suspend fun recordAudit(
        hospitalId: String,
        actorUid: String,
        actorRole: UserRole,
        event: PlatformAuditEventType,
        entityId: String,
        summary: String,
    ) {
        val logId = IdGenerator.newOperationId("aud")
        val payload = hashMapOf<String, Any>(
            "hospitalId" to hospitalId,
            "actorUid" to actorUid,
            "action" to event.name,
            "entityType" to "DUTY_ROSTER",
            "entityId" to entityId.take(128),
            "summary" to DocumentIdCardPolicy.sanitizeForAudit("[$actorRole] $summary"),
            "clientOperationId" to IdGenerator.newOperationId("dr_aud"),
            "createdAt" to FieldValue.serverTimestamp(),
        )
        runCatching { db.document("${FirestorePaths.auditLogs(hospitalId)}/$logId").set(payload).await() }
    }

    private suspend fun appendHistory(
        hospitalId: String,
        rosterId: String,
        action: PlatformAuditEventType,
        revision: Int,
        previousSummary: String,
        newSummary: String,
        reason: String?,
        ctx: CallerCtx,
        actorLabel: String,
    ) {
        val histId = IdGenerator.newOperationId("drh")
        val payload = hashMapOf<String, Any?>(
            "hospitalId" to hospitalId,
            "rosterId" to rosterId,
            "action" to action.name,
            "revision" to revision,
            "previousSummary" to DocumentIdCardPolicy.sanitizeForAudit(previousSummary).take(300),
            "newSummary" to DocumentIdCardPolicy.sanitizeForAudit(newSummary).take(300),
            "reason" to reason?.trim()?.takeIf { it.isNotEmpty() }?.let { DocumentIdCardPolicy.sanitizeForAudit(it).take(240) },
            "actorUid" to ctx.uid,
            "actorRole" to ctx.role.name,
            "actorLabel" to actorLabel.ifBlank { ctx.role.name }.take(80),
            "createdAt" to FieldValue.serverTimestamp(),
        )
        runCatching {
            db.document(FirestorePaths.dutyRosterHistoryDoc(hospitalId, rosterId, histId)).set(payload).await()
        }
    }

    private suspend fun postNotification(
        hospitalId: String,
        targetUserId: String,
        category: DutyRosterNotificationCategory,
        title: String,
        body: String,
    ) {
        if (targetUserId.isBlank()) return
        val ntfId = IdGenerator.newOperationId("ntf")
        val payload = hashMapOf<String, Any>(
            "hospitalId" to hospitalId,
            "userId" to targetUserId,
            "title" to title.take(120),
            "body" to DocumentIdCardPolicy.sanitizeForAudit(body).take(400),
            "category" to category.name,
            "read" to false,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        runCatching { db.document("${FirestorePaths.notifications(hospitalId)}/$ntfId").set(payload).await() }
    }

    override suspend fun fetchCallerCanManage(hospitalId: String): Result<Boolean> = runCatching {
        val ctx = fetchCaller(hospitalId)
        DutyRosterPolicy.canManageRosters(ctx.role, ctx.hospitalId, hospitalId, ctx.hrPermissions, ctx.hrActive)
    }.onFailure { if (it is CancellationException) throw it }

    override fun observeRosters(hospitalId: String): Flow<List<DutyRoster>> =
        db.collection(FirestorePaths.dutyRosters(hospitalId))
            .orderBy("rosterYear", Query.Direction.DESCENDING)
            .orderBy("rosterMonth", Query.Direction.DESCENDING)
            .limit(120)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(DutyRoster::class.java)?.copy(id = it.id) } }
            .catch { err -> if (err is CancellationException) throw err; emit(emptyList()) }

    override fun observePublishedRosters(hospitalId: String): Flow<List<DutyRoster>> =
        db.collection(FirestorePaths.dutyRosters(hospitalId))
            .whereEqualTo("status", DutyRosterStatus.PUBLISHED.name)
            .limit(60)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { it.toObject(DutyRoster::class.java)?.copy(id = it.id) }
                    .sortedWith(compareByDescending<DutyRoster> { it.rosterYear }.thenByDescending { it.rosterMonth })
            }
            .catch { err -> if (err is CancellationException) throw err; emit(emptyList()) }

    override fun observeRosterEntries(hospitalId: String, rosterId: String): Flow<List<DutyRosterEntry>> =
        db.collection(FirestorePaths.dutyRosterEntries(hospitalId, rosterId))
            .orderBy("dutyDateIso", Query.Direction.ASCENDING)
            .limit(500)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(DutyRosterEntry::class.java)?.copy(id = it.id) } }
            .catch { err -> if (err is CancellationException) throw err; emit(emptyList()) }

    override fun observeMyRosterEntries(
        hospitalId: String,
        rosterId: String,
        employeeId: String?,
        employeeUserId: String,
    ): Flow<List<DutyRosterEntry>> {
        val col = db.collection(FirestorePaths.dutyRosterEntries(hospitalId, rosterId))
        val query = if (!employeeId.isNullOrBlank()) {
            col.whereEqualTo("employeeId", employeeId).orderBy("dutyDateIso", Query.Direction.ASCENDING)
        } else {
            col.whereEqualTo("employeeUserId", employeeUserId).orderBy("dutyDateIso", Query.Direction.ASCENDING)
        }
        return query.limit(120)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(DutyRosterEntry::class.java)?.copy(id = it.id) } }
            .catch { err -> if (err is CancellationException) throw err; emit(emptyList()) }
    }

    override fun observeRosterHistory(hospitalId: String, rosterId: String): Flow<List<DutyRosterHistoryEntry>> =
        db.collection(FirestorePaths.dutyRosterHistory(hospitalId, rosterId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(DutyRosterHistoryEntry::class.java)?.copy(id = it.id) } }
            .catch { err -> if (err is CancellationException) throw err; emit(emptyList()) }

    override fun observeAggregateStats(hospitalId: String): Flow<DutyRosterAggregateStats> =
        db.document(FirestorePaths.dutyRosterStatsDoc(hospitalId))
            .snapshots()
            .map { snap ->
                if (!snap.exists()) DutyRosterAggregateStats()
                else snap.toObject(DutyRosterAggregateStats::class.java) ?: DutyRosterAggregateStats()
            }
            .catch { err -> if (err is CancellationException) throw err; emit(DutyRosterAggregateStats()) }

    override suspend fun refreshAggregateStats(hospitalId: String): Result<DutyRosterAggregateStats> = runCatching {
        val snap = db.collection(FirestorePaths.dutyRosters(hospitalId)).limit(200).get(Source.SERVER).await()
        val rosters = snap.documents.mapNotNull { it.toObject(DutyRoster::class.java) }
        val stats = DutyRosterAggregateStats(
            totalRosters = rosters.size,
            draftRosters = rosters.count { it.isDraft() },
            publishedRosters = rosters.count { it.isPublished() },
            archivedRosters = rosters.count { it.isArchived() },
            totalDutyAssignments = rosters.filter { !it.isArchived() }.sumOf { it.entryCount },
            totalEmployeesScheduled = rosters.filter { !it.isArchived() }.sumOf { it.scheduledEmployeeCount },
            pendingConflictReviews = rosters.filter { !it.isArchived() }.sumOf { it.pendingConflictCount },
        )
        val payload = hashMapOf<String, Any>(
            "totalRosters" to stats.totalRosters,
            "draftRosters" to stats.draftRosters,
            "publishedRosters" to stats.publishedRosters,
            "archivedRosters" to stats.archivedRosters,
            "totalDutyAssignments" to stats.totalDutyAssignments,
            "totalEmployeesScheduled" to stats.totalEmployeesScheduled,
            "pendingConflictReviews" to stats.pendingConflictReviews,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        db.document(FirestorePaths.dutyRosterStatsDoc(hospitalId)).set(payload).await()
        stats
    }.onFailure { if (it is CancellationException) throw it }

    private suspend fun recountRoster(hospitalId: String, rosterId: String) {
        runCatching {
            val entriesSnap = db.collection(FirestorePaths.dutyRosterEntries(hospitalId, rosterId))
                .limit(500).get(Source.SERVER).await()
            val entries = entriesSnap.documents.mapNotNull { it.toObject(DutyRosterEntry::class.java) }
            val active = entries.filter { it.isScheduled() }
            db.document(FirestorePaths.dutyRosterDoc(hospitalId, rosterId)).update(
                mapOf(
                    "entryCount" to active.size,
                    "scheduledEmployeeCount" to active.map { it.employeeId }.distinct().size,
                    "pendingConflictCount" to active.count { it.isPendingConflictReview() },
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        }
        runCatching { refreshAggregateStats(hospitalId) }
    }

    override suspend fun createRoster(
        hospitalId: String,
        input: DutyRosterFormInput,
        departmentName: String,
        actorLabel: String,
    ): Result<DutyRoster> = runCatching {
        val ctx = requireManager(hospitalId)
        val deptId = input.departmentId?.trim()?.takeIf { it.isNotEmpty() }
        val existingSnap = db.collection(FirestorePaths.dutyRosters(hospitalId)).limit(150).get(Source.SERVER).await()
        val existing = existingSnap.documents.mapNotNull { it.toObject(DutyRoster::class.java)?.copy(id = it.id) }
        val validation = DutyRosterPolicy.validateRosterForm(input, existing)
        if (!validation.isValid) throw IllegalArgumentException(validation.error)

        val rosterId = IdGenerator.newOperationId("rst")
        val lockKey = DutyRosterPolicy.rosterLockKey(deptId, input.rosterYear, input.rosterMonth)
        val rosterRef = db.document(FirestorePaths.dutyRosterDoc(hospitalId, rosterId))
        val lockRef = db.document(FirestorePaths.dutyRosterLockDoc(hospitalId, lockKey))
        val resolvedDeptName = if (deptId == null) "All Departments" else departmentName.ifBlank { deptId }

        val payload = hashMapOf<String, Any?>(
            "hospitalId" to hospitalId,
            "departmentId" to deptId,
            "departmentName" to resolvedDeptName.take(100),
            "rosterMonth" to input.rosterMonth,
            "rosterYear" to input.rosterYear,
            "name" to input.name.trim(),
            "status" to DutyRosterStatus.DRAFT.name,
            "revision" to 1,
            "notes" to input.notes.trim().take(400),
            "entryCount" to 0,
            "scheduledEmployeeCount" to 0,
            "pendingConflictCount" to 0,
            "createdByUid" to ctx.uid,
            "createdByLabel" to actorLabel.ifBlank { ctx.role.name }.take(80),
            "updatedByUid" to ctx.uid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )

        db.runTransaction { tx ->
            val lockSnap = tx.get(lockRef)
            if (lockSnap.exists() && lockSnap.getBoolean("active") == true) {
                throw IllegalStateException("An active duty roster already exists for this department and month.")
            }
            tx.set(rosterRef, payload)
            tx.set(
                lockRef,
                mapOf(
                    "hospitalId" to hospitalId,
                    "rosterId" to rosterId,
                    "departmentId" to (deptId ?: DutyRosterPolicy.ALL_DEPARTMENTS_KEY),
                    "rosterYear" to input.rosterYear,
                    "rosterMonth" to input.rosterMonth,
                    "active" to true,
                    "updatedByUid" to ctx.uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
        }.await()

        val created = DutyRoster(
            id = rosterId,
            hospitalId = hospitalId,
            departmentId = deptId,
            departmentName = resolvedDeptName,
            rosterMonth = input.rosterMonth,
            rosterYear = input.rosterYear,
            name = input.name.trim(),
            status = DutyRosterStatus.DRAFT.name,
            revision = 1,
            notes = input.notes.trim(),
            createdByUid = ctx.uid,
            createdByLabel = actorLabel.ifBlank { ctx.role.name },
            updatedByUid = ctx.uid,
        )
        appendHistory(
            hospitalId, rosterId, PlatformAuditEventType.DUTY_ROSTER_CREATED, 1,
            "", DutyRosterPolicy.summarizeRoster(created), input.reason, ctx, actorLabel,
        )
        recordAudit(
            hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.DUTY_ROSTER_CREATED,
            rosterId, "Created draft duty roster ${created.name} (${created.periodKey()})",
        )
        runCatching { refreshAggregateStats(hospitalId) }
        created
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun updateDraftRoster(
        hospitalId: String,
        existing: DutyRoster,
        input: DutyRosterFormInput,
        departmentName: String,
        actorLabel: String,
    ): Result<DutyRoster> = runCatching {
        val ctx = requireManager(hospitalId)
        if (!existing.isDraft()) {
            throw IllegalStateException("Published or archived rosters cannot be edited directly. Create a revision instead.")
        }
        val cleanName = input.name.trim()
        if (cleanName.length < 3 || cleanName.length > 100) {
            throw IllegalArgumentException("Roster name must be between 3 and 100 characters.")
        }
        db.document(FirestorePaths.dutyRosterDoc(hospitalId, existing.id)).update(
            mapOf(
                "name" to cleanName,
                "notes" to input.notes.trim().take(400),
                "updatedByUid" to ctx.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        val updated = existing.copy(name = cleanName, notes = input.notes.trim(), updatedByUid = ctx.uid)
        appendHistory(
            hospitalId, existing.id, PlatformAuditEventType.DUTY_ROSTER_UPDATED, existing.revision,
            DutyRosterPolicy.summarizeRoster(existing), DutyRosterPolicy.summarizeRoster(updated),
            input.reason, ctx, actorLabel,
        )
        recordAudit(
            hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.DUTY_ROSTER_UPDATED,
            existing.id, "Updated draft roster ${updated.name}",
        )
        updated
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun scheduleEntry(
        hospitalId: String,
        roster: DutyRoster,
        input: DutyEntryFormInput,
        employee: Employee,
        department: Department?,
        designation: Designation?,
        shift: ShiftDefinition,
        existingAssignments: List<ShiftAssignment>,
        holidays: List<HolidayRecord>,
        policies: List<WeeklyOffPolicy>,
        rotations: List<RotationPattern>,
        exceptions: List<WeeklyOffException>,
        actorLabel: String,
        revisionReason: String?,
    ): Result<DutyRosterEntry> = runCatching {
        val ctx = requireManager(hospitalId)
        if (roster.isArchived()) throw IllegalStateException("Archived rosters cannot be modified.")
        if (roster.isPublished() && revisionReason.isNullOrBlank()) {
            throw IllegalArgumentException("A revision reason is required to modify a published roster.")
        }

        val err = DutyRosterPolicy.validateSingleCandidate(
            hospitalId = hospitalId,
            roster = roster,
            employee = employee,
            shift = shift,
            dateIso = input.dutyDateIso.trim(),
            existingAssignments = existingAssignments,
        )
        if (err != null) throw IllegalArgumentException(err)

        val conflict = DutyRosterPolicy.evaluateCalendarConflict(
            employeeId = employee.id,
            departmentId = employee.departmentId,
            dateIso = input.dutyDateIso.trim(),
            holidays = holidays,
            policies = policies,
            rotations = rotations,
            exceptions = exceptions,
        )
        val decision = when {
            !conflict.hasConflict -> ConflictReviewDecision.NONE
            input.confirmConflictException -> ConflictReviewDecision.APPROVED_EXCEPTION
            else -> ConflictReviewDecision.PENDING_REVIEW
        }
        if (conflict.hasConflict && input.confirmConflictException && input.conflictExceptionReason.trim().length < 3) {
            throw IllegalArgumentException("Provide a reason (3+ chars) when confirming a holiday/weekly-off exception.")
        }

        // Delegate actual assignment creation to Phase 12 repository (preserves shiftSlotLocks & history!).
        val assignment = shiftAssignmentRepository.createAssignment(
            hospitalId = hospitalId,
            input = ShiftAssignmentFormInput(
                employeeId = employee.id,
                shiftId = shift.id,
                startDateIso = input.dutyDateIso.trim(),
                endDateIso = input.dutyDateIso.trim(),
                assignmentType = ShiftAssignmentType.DAILY,
                notes = input.notes.trim().ifBlank { "Roster: ${roster.name}" }.take(300),
            ),
            actorLabel = actorLabel,
        ).getOrThrow()

        val entryId = IdGenerator.newOperationId("dre")
        val payload = hashMapOf<String, Any?>(
            "hospitalId" to hospitalId,
            "rosterId" to roster.id,
            "assignmentId" to assignment.id,
            "employeeId" to employee.id,
            "employeeCode" to employee.employeeCode,
            "employeeName" to employee.fullName,
            "employeeUserId" to employee.userId,
            "departmentId" to employee.departmentId.ifBlank { null },
            "departmentName" to department?.name,
            "designationId" to employee.designationId.ifBlank { null },
            "designationName" to designation?.name,
            "shiftId" to shift.id,
            "shiftCode" to shift.shiftCode,
            "shiftName" to shift.name,
            "shiftType" to shift.shiftType,
            "dutyDateIso" to input.dutyDateIso.trim(),
            "startTimeLocal" to shift.startTimeLocal,
            "endTimeLocal" to shift.endTimeLocal,
            "overnight" to shift.overnight,
            "breakDurationMinutes" to shift.breakDurationMinutes,
            "dutyStatus" to DutyEntryStatus.SCHEDULED.name,
            "rosterStatusSnapshot" to roster.status,
            "leaveAvailability" to LeaveAvailabilityStatus.NOT_VERIFIED,
            "conflictType" to conflict.type.name,
            "conflictDetails" to conflict.details,
            "conflictReviewDecision" to decision.name,
            "conflictReviewedByUid" to if (decision == ConflictReviewDecision.APPROVED_EXCEPTION) ctx.uid else null,
            "conflictReviewedByLabel" to if (decision == ConflictReviewDecision.APPROVED_EXCEPTION) actorLabel.take(80) else null,
            "conflictReviewReason" to if (decision == ConflictReviewDecision.APPROVED_EXCEPTION) input.conflictExceptionReason.trim().take(240) else null,
            "conflictReviewedAt" to if (decision == ConflictReviewDecision.APPROVED_EXCEPTION) FieldValue.serverTimestamp() else null,
            "updatedByUid" to ctx.uid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        db.document(FirestorePaths.dutyRosterEntryDoc(hospitalId, roster.id, entryId)).set(payload).await()

        val entry = DutyRosterEntry(
            id = entryId,
            hospitalId = hospitalId,
            rosterId = roster.id,
            assignmentId = assignment.id,
            employeeId = employee.id,
            employeeCode = employee.employeeCode,
            employeeName = employee.fullName,
            employeeUserId = employee.userId,
            departmentId = employee.departmentId.ifBlank { null },
            departmentName = department?.name,
            designationId = employee.designationId.ifBlank { null },
            designationName = designation?.name,
            shiftId = shift.id,
            shiftCode = shift.shiftCode,
            shiftName = shift.name,
            shiftType = shift.shiftType,
            dutyDateIso = input.dutyDateIso.trim(),
            startTimeLocal = shift.startTimeLocal,
            endTimeLocal = shift.endTimeLocal,
            overnight = shift.overnight,
            breakDurationMinutes = shift.breakDurationMinutes,
            dutyStatus = DutyEntryStatus.SCHEDULED.name,
            rosterStatusSnapshot = roster.status,
            leaveAvailability = LeaveAvailabilityStatus.NOT_VERIFIED,
            conflictType = conflict.type.name,
            conflictDetails = conflict.details,
            conflictReviewDecision = decision.name,
        )
        appendHistory(
            hospitalId, roster.id, PlatformAuditEventType.DUTY_ROSTER_ENTRY_ADDED, roster.revision,
            "", "${employee.employeeCode} -> ${shift.shiftCode} on ${input.dutyDateIso.trim()}",
            revisionReason ?: input.conflictExceptionReason.takeIf { it.isNotBlank() },
            ctx, actorLabel,
        )
        recordAudit(
            hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.DUTY_ROSTER_ENTRY_ADDED,
            roster.id, "Added duty ${employee.employeeCode} (${shift.shiftCode}) on ${input.dutyDateIso.trim()} ref=${assignment.id}",
        )
        postNotification(
            hospitalId,
            employee.userId,
            DutyRosterNotificationCategory.DUTY_ASSIGNED,
            "Duty Assigned",
            "${shift.shiftCode} (${shift.startTimeLocal}–${shift.endTimeLocal}) on ${input.dutyDateIso.trim()} in ${roster.name}.",
        )
        recountRoster(hospitalId, roster.id)
        entry
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun bulkScheduleEntries(
        hospitalId: String,
        roster: DutyRoster,
        employees: List<Employee>,
        departmentsById: Map<String, Department>,
        designationsById: Map<String, Designation>,
        shift: ShiftDefinition,
        dates: List<String>,
        existingAssignments: List<ShiftAssignment>,
        holidays: List<HolidayRecord>,
        policies: List<WeeklyOffPolicy>,
        rotations: List<RotationPattern>,
        exceptions: List<WeeklyOffException>,
        confirmConflictExceptions: Boolean,
        conflictReason: String,
        actorLabel: String,
    ): Result<BulkDutyExecutionResult> = runCatching {
        requireManager(hospitalId)
        val runningAssignments = existingAssignments.toMutableList()
        val results = mutableListOf<BulkDutyExecutionItem>()
        for (emp in employees) {
            for (d in dates.distinct().sorted()) {
                val res = scheduleEntry(
                    hospitalId = hospitalId,
                    roster = roster,
                    input = DutyEntryFormInput(
                        employeeId = emp.id,
                        shiftId = shift.id,
                        dutyDateIso = d,
                        confirmConflictException = confirmConflictExceptions,
                        conflictExceptionReason = conflictReason,
                    ),
                    employee = emp,
                    department = departmentsById[emp.departmentId],
                    designation = designationsById[emp.designationId],
                    shift = shift,
                    existingAssignments = runningAssignments,
                    holidays = holidays,
                    policies = policies,
                    rotations = rotations,
                    exceptions = exceptions,
                    actorLabel = actorLabel,
                    revisionReason = if (roster.isPublished()) "Bulk schedule revision" else null,
                )
                res.fold(
                    onSuccess = { entry ->
                        runningAssignments += ShiftAssignment(
                            id = entry.assignmentId,
                            hospitalId = hospitalId,
                            employeeId = emp.id,
                            shiftId = shift.id,
                            shiftCode = shift.shiftCode,
                            shiftName = shift.name,
                            startTimeLocal = shift.startTimeLocal,
                            endTimeLocal = shift.endTimeLocal,
                            overnight = shift.overnight,
                            startDateIso = d,
                            endDateIso = d,
                            status = "ACTIVE",
                        )
                        results += BulkDutyExecutionItem(emp.id, emp.employeeCode, emp.fullName, d, true, entry.assignmentId, "Scheduled ${shift.shiftCode}")
                    },
                    onFailure = { e ->
                        results += BulkDutyExecutionItem(emp.id, emp.employeeCode, emp.fullName, d, false, null, e.message ?: "Validation failed")
                    },
                )
            }
        }
        BulkDutyExecutionResult(results)
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun cancelRosterEntry(
        hospitalId: String,
        roster: DutyRoster,
        entry: DutyRosterEntry,
        existingAssignment: ShiftAssignment?,
        reason: String,
        actorLabel: String,
    ): Result<Unit> = runCatching {
        val ctx = requireManager(hospitalId)
        val cleanReason = reason.trim()
        if (cleanReason.length < 3) throw IllegalArgumentException("Enter a cancellation reason (3+ chars).")
        if (roster.isArchived()) throw IllegalStateException("Archived rosters cannot be modified.")

        if (existingAssignment != null && existingAssignment.isActive()) {
            shiftAssignmentRepository.cancelAssignment(
                hospitalId = hospitalId,
                assignmentId = existingAssignment.id,
                existing = existingAssignment,
                reason = cleanReason,
                actorLabel = actorLabel,
            ).getOrThrow()
        }

        db.document(FirestorePaths.dutyRosterEntryDoc(hospitalId, roster.id, entry.id)).update(
            mapOf(
                "dutyStatus" to DutyEntryStatus.CANCELLED.name,
                "updatedByUid" to ctx.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        appendHistory(
            hospitalId, roster.id, PlatformAuditEventType.DUTY_ROSTER_ENTRY_UPDATED, roster.revision,
            "${entry.employeeCode} ${entry.shiftCode} ${entry.dutyDateIso} SCHEDULED",
            "${entry.employeeCode} ${entry.shiftCode} ${entry.dutyDateIso} CANCELLED",
            cleanReason, ctx, actorLabel,
        )
        recordAudit(
            hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.DUTY_ROSTER_ENTRY_UPDATED,
            roster.id, "Cancelled duty entry ${entry.id} (${entry.employeeCode} on ${entry.dutyDateIso})",
        )
        postNotification(
            hospitalId,
            entry.employeeUserId,
            DutyRosterNotificationCategory.DUTY_CANCELLED,
            "Duty Cancelled",
            "${entry.shiftCode} on ${entry.dutyDateIso} was cancelled: $cleanReason",
        )
        recountRoster(hospitalId, roster.id)
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun reviewEntryConflict(
        hospitalId: String,
        roster: DutyRoster,
        entry: DutyRosterEntry,
        decision: ConflictReviewDecision,
        reason: String,
        actorLabel: String,
    ): Result<Unit> = runCatching {
        val ctx = requireManager(hospitalId)
        val cleanReason = reason.trim()
        if (cleanReason.length < 3) throw IllegalArgumentException("Provide a review reason (3+ chars).")
        if (decision !in setOf(ConflictReviewDecision.APPROVED_EXCEPTION, ConflictReviewDecision.REJECTED)) {
            throw IllegalArgumentException("Choose Approved Exception or Rejected.")
        }
        db.document(FirestorePaths.dutyRosterEntryDoc(hospitalId, roster.id, entry.id)).update(
            mapOf(
                "conflictReviewDecision" to decision.name,
                "conflictReviewedByUid" to ctx.uid,
                "conflictReviewedByLabel" to actorLabel.ifBlank { ctx.role.name }.take(80),
                "conflictReviewReason" to cleanReason.take(240),
                "conflictReviewedAt" to FieldValue.serverTimestamp(),
                "updatedByUid" to ctx.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        appendHistory(
            hospitalId, roster.id, PlatformAuditEventType.DUTY_ROSTER_CONFLICT_REVIEWED, roster.revision,
            "${entry.employeeCode} ${entry.dutyDateIso} ${entry.conflictReviewDecision}",
            "${entry.employeeCode} ${entry.dutyDateIso} ${decision.name}",
            cleanReason, ctx, actorLabel,
        )
        recordAudit(
            hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.DUTY_ROSTER_CONFLICT_REVIEWED,
            roster.id, "Conflict ${decision.name} for ${entry.employeeCode} on ${entry.dutyDateIso} (${entry.conflictType})",
        )
        recountRoster(hospitalId, roster.id)
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun publishRoster(
        hospitalId: String,
        roster: DutyRoster,
        entries: List<DutyRosterEntry>,
        knownActiveAssignmentIds: Set<String>,
        actorLabel: String,
    ): Result<DutyRoster> = runCatching {
        val ctx = requireManager(hospitalId)
        val readiness = DutyRosterPolicy.evaluatePublishReadiness(roster, entries, knownActiveAssignmentIds)
        if (!readiness.canPublish) throw IllegalStateException(readiness.blockingReason ?: "Roster cannot be published.")

        val rosterRef = db.document(FirestorePaths.dutyRosterDoc(hospitalId, roster.id))
        db.runTransaction { tx ->
            val snap = tx.get(rosterRef)
            if (!snap.exists()) throw IllegalStateException("Roster no longer exists.")
            val currentStatus = DutyRosterStatus.fromRaw(snap.getString("status"))
            if (currentStatus == DutyRosterStatus.ARCHIVED) throw IllegalStateException("Archived rosters cannot be published.")
            tx.update(
                rosterRef,
                mapOf(
                    "status" to DutyRosterStatus.PUBLISHED.name,
                    "entryCount" to readiness.activeEntries,
                    "scheduledEmployeeCount" to readiness.affectedEmployeeCount,
                    "pendingConflictCount" to readiness.pendingConflicts,
                    "publishedByUid" to ctx.uid,
                    "publishedByLabel" to actorLabel.ifBlank { ctx.role.name }.take(80),
                    "publishedAt" to FieldValue.serverTimestamp(),
                    "updatedByUid" to ctx.uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
        }.await()

        // Mark entry rosterStatusSnapshot so Employee queries only see PUBLISHED roster entries.
        entries.filter { it.isScheduled() }.take(200).forEach { e ->
            runCatching {
                db.document(FirestorePaths.dutyRosterEntryDoc(hospitalId, roster.id, e.id))
                    .update("rosterStatusSnapshot", DutyRosterStatus.PUBLISHED.name).await()
            }
        }

        val updated = roster.copy(
            status = DutyRosterStatus.PUBLISHED.name,
            publishedByUid = ctx.uid,
            publishedByLabel = actorLabel.ifBlank { ctx.role.name },
            updatedByUid = ctx.uid,
        )
        appendHistory(
            hospitalId, roster.id, PlatformAuditEventType.DUTY_ROSTER_PUBLISHED, roster.revision,
            DutyRosterPolicy.summarizeRoster(roster), DutyRosterPolicy.summarizeRoster(updated),
            "Published with ${readiness.activeEntries} duties across ${readiness.affectedEmployeeCount} staff",
            ctx, actorLabel,
        )
        recordAudit(
            hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.DUTY_ROSTER_PUBLISHED,
            roster.id, "Published roster ${roster.name} (${roster.periodKey()}) Rev ${roster.revision}",
        )
        // Bounded fan-out to stay Spark-Free friendly.
        entries.filter { it.isScheduled() }.map { it.employeeUserId }.distinct().take(40).forEach { uid ->
            postNotification(
                hospitalId,
                uid,
                DutyRosterNotificationCategory.DUTY_ROSTER_PUBLISHED,
                "Monthly Duty Roster Published",
                "${roster.name} (${DutyRosterPolicy.monthDisplayName(roster.rosterMonth)} ${roster.rosterYear}) is now published.",
            )
        }
        runCatching { refreshAggregateStats(hospitalId) }
        updated
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun revisePublishedRoster(
        hospitalId: String,
        roster: DutyRoster,
        reason: String,
        actorLabel: String,
    ): Result<DutyRoster> = runCatching {
        val ctx = requireManager(hospitalId)
        val cleanReason = reason.trim()
        if (cleanReason.length < 3) throw IllegalArgumentException("Provide a revision reason (3+ chars).")
        if (!roster.isPublished()) throw IllegalStateException("Only published rosters require a revision.")

        val nextRev = roster.revision + 1
        db.document(FirestorePaths.dutyRosterDoc(hospitalId, roster.id)).update(
            mapOf(
                "revision" to nextRev,
                "lastRevisedReason" to cleanReason.take(240),
                "updatedByUid" to ctx.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        val updated = roster.copy(revision = nextRev, lastRevisedReason = cleanReason, updatedByUid = ctx.uid)
        appendHistory(
            hospitalId, roster.id, PlatformAuditEventType.DUTY_ROSTER_REVISED, nextRev,
            DutyRosterPolicy.summarizeRoster(roster), DutyRosterPolicy.summarizeRoster(updated),
            cleanReason, ctx, actorLabel,
        )
        recordAudit(
            hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.DUTY_ROSTER_REVISED,
            roster.id, "Opened revision $nextRev for published roster ${roster.name}: $cleanReason",
        )
        updated
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun archiveRoster(
        hospitalId: String,
        roster: DutyRoster,
        reason: String,
        actorLabel: String,
    ): Result<Unit> = runCatching {
        val ctx = requireManager(hospitalId)
        val cleanReason = reason.trim()
        if (cleanReason.length < 3) throw IllegalArgumentException("Provide an archive reason (3+ chars).")
        val lockKey = DutyRosterPolicy.rosterLockKey(roster.departmentId, roster.rosterYear, roster.rosterMonth)
        val rosterRef = db.document(FirestorePaths.dutyRosterDoc(hospitalId, roster.id))
        val lockRef = db.document(FirestorePaths.dutyRosterLockDoc(hospitalId, lockKey))

        db.runTransaction { tx ->
            tx.update(
                rosterRef,
                mapOf(
                    "status" to DutyRosterStatus.ARCHIVED.name,
                    "updatedByUid" to ctx.uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            val lockSnap = tx.get(lockRef)
            if (lockSnap.exists() && lockSnap.getString("rosterId") == roster.id) {
                tx.update(lockRef, mapOf("active" to false, "updatedByUid" to ctx.uid, "updatedAt" to FieldValue.serverTimestamp()))
            }
        }.await()

        appendHistory(
            hospitalId, roster.id, PlatformAuditEventType.DUTY_ROSTER_ARCHIVED, roster.revision,
            DutyRosterPolicy.summarizeRoster(roster), "${roster.name} | ARCHIVED",
            cleanReason, ctx, actorLabel,
        )
        recordAudit(
            hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.DUTY_ROSTER_ARCHIVED,
            roster.id, "Archived roster ${roster.name} (${roster.periodKey()})",
        )
        runCatching { refreshAggregateStats(hospitalId) }
        Unit
    }.onFailure { if (it is CancellationException) throw it }
}
