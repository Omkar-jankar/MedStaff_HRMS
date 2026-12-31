package com.example.repositories

import com.example.data.remote.FirestorePaths
import com.example.domain.usecase.DocumentIdCardPolicy
import com.example.domain.usecase.ShiftAssignmentPolicy
import com.example.models.BulkAssignmentItemResult
import com.example.models.BulkAssignmentResult
import com.example.models.Employee
import com.example.models.HrAccountStatus
import com.example.models.HrPermissions
import com.example.models.PlatformAuditEventType
import com.example.models.ShiftAssignment
import com.example.models.ShiftAssignmentAggregateStats
import com.example.models.ShiftAssignmentFormInput
import com.example.models.ShiftAssignmentHistoryEntry
import com.example.models.ShiftAssignmentStatus
import com.example.models.ShiftAssignmentType
import com.example.models.ShiftDefinition
import com.example.models.ShiftNotificationCategory
import com.example.models.UserRole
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

interface ShiftAssignmentRepository {
    suspend fun fetchCallerCanManage(hospitalId: String): Result<Boolean>
    fun observeAssignments(hospitalId: String): Flow<List<ShiftAssignment>>
    fun observeMyAssignments(hospitalId: String, employeeId: String?, employeeUserId: String): Flow<List<ShiftAssignment>>
    fun observeAssignmentHistory(hospitalId: String, assignmentId: String): Flow<List<ShiftAssignmentHistoryEntry>>
    fun observeAggregateStats(hospitalId: String): Flow<ShiftAssignmentAggregateStats>
    suspend fun refreshAggregateStats(hospitalId: String): Result<ShiftAssignmentAggregateStats>

    suspend fun createAssignment(
        hospitalId: String,
        input: ShiftAssignmentFormInput,
        actorLabel: String,
    ): Result<ShiftAssignment>

    suspend fun bulkAssign(
        hospitalId: String,
        employeeIds: List<String>,
        shiftId: String,
        startDateIso: String,
        endDateIso: String,
        assignmentType: ShiftAssignmentType,
        notes: String,
        actorLabel: String,
    ): Result<BulkAssignmentResult>

    suspend fun updateAssignment(
        hospitalId: String,
        assignmentId: String,
        existing: ShiftAssignment,
        input: ShiftAssignmentFormInput,
        actorLabel: String,
    ): Result<ShiftAssignment>

    suspend fun cancelAssignment(
        hospitalId: String,
        assignmentId: String,
        existing: ShiftAssignment,
        reason: String,
        actorLabel: String,
    ): Result<Unit>
}

/**
 * Multi-tenant Phase 12 repository for Flexible Shift Assignment.
 *
 * Security & Spark-plan notes:
 * - Concurrency-safe duplicate/overlap prevention uses per-day lock documents under
 *   `/hospitals/{hospitalId}/shiftSlotLocks/{employeeId}_{yyyy-MM-dd}` claimed/released
 *   inside Firestore transactions (never deleted).
 * - Historical assignments are immutable and NEVER permanently deleted; cancellation
 *   transitions status to CANCELLED and releases locks while appending immutable history.
 * - Reuses existing Phase 6 `HrPermissionKey.SHIFT_ROSTER_MGMT` (`shiftRosterMgmt`).
 * - In-app notifications are persisted under `/hospitals/{hospitalId}/notifications`.
 *   Scheduled remote push notifications remain NOT_CONFIGURED on the Spark Free Plan.
 */
class FirebaseShiftAssignmentRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
) : ShiftAssignmentRepository {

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
        val adminPerms = if (isAdmin) HrPermissions(shiftRosterMgmt = true) else HrPermissions()
        return CallerCtx(uid, role, hospitalId, isAdmin, adminPerms)
    }

    private suspend fun requireManager(targetHospitalId: String): CallerCtx {
        val ctx = fetchCaller(targetHospitalId)
        if (!ShiftAssignmentPolicy.canManageAssignments(
                callerRole = ctx.role,
                callerHospitalId = ctx.hospitalId,
                targetHospitalId = targetHospitalId,
                hrPermissions = ctx.hrPermissions,
                hrAccountActive = ctx.hrActive,
            )
        ) {
            throw SecurityException("You do not have permission to assign shifts in this hospital.")
        }
        return ctx
    }

    private suspend fun fetchEmployee(hospitalId: String, employeeId: String): Employee {
        val snap = db.document(FirestorePaths.employeeDoc(hospitalId, employeeId)).get(Source.SERVER).await()
        if (!snap.exists()) throw IllegalArgumentException("Selected employee was not found in this hospital.")
        return snap.toObject(Employee::class.java)?.copy(id = snap.id)
            ?: throw IllegalArgumentException("Employee record could not be read.")
    }

    private suspend fun fetchShift(hospitalId: String, shiftId: String): ShiftDefinition {
        val snap = db.document(FirestorePaths.shiftDoc(hospitalId, shiftId)).get(Source.SERVER).await()
        if (!snap.exists()) throw IllegalArgumentException("Selected shift was not found in this hospital.")
        return snap.toObject(ShiftDefinition::class.java)?.copy(id = snap.id)
            ?: throw IllegalArgumentException("Shift record could not be read.")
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
            "entityType" to "SHIFT_ASSIGNMENT",
            "entityId" to entityId.take(128),
            "summary" to DocumentIdCardPolicy.sanitizeForAudit("[$actorRole] $summary"),
            "clientOperationId" to IdGenerator.newOperationId("sa_audit"),
            "createdAt" to FieldValue.serverTimestamp(),
        )
        runCatching {
            db.document("${FirestorePaths.auditLogs(hospitalId)}/$logId").set(payload).await()
        }
    }

    private suspend fun postInAppNotification(
        hospitalId: String,
        targetUserId: String,
        category: ShiftNotificationCategory,
        title: String,
        body: String,
    ) {
        if (targetUserId.isBlank()) return
        val notifId = IdGenerator.newOperationId("ntf")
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
        runCatching {
            db.document("${FirestorePaths.notifications(hospitalId)}/$notifId").set(payload).await()
        }
    }

    override suspend fun fetchCallerCanManage(hospitalId: String): Result<Boolean> = runCatching {
        val ctx = fetchCaller(hospitalId)
        ShiftAssignmentPolicy.canManageAssignments(
            callerRole = ctx.role,
            callerHospitalId = ctx.hospitalId,
            targetHospitalId = hospitalId,
            hrPermissions = ctx.hrPermissions,
            hrAccountActive = ctx.hrActive,
        )
    }.onFailure { if (it is CancellationException) throw it }

    override fun observeAssignments(hospitalId: String): Flow<List<ShiftAssignment>> =
        db.collection(FirestorePaths.shiftAssignments(hospitalId))
            .orderBy("startDateIso", Query.Direction.DESCENDING)
            .limit(400)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    doc.toObject(ShiftAssignment::class.java)?.copy(id = doc.id)
                }
            }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }

    override fun observeMyAssignments(
        hospitalId: String,
        employeeId: String?,
        employeeUserId: String,
    ): Flow<List<ShiftAssignment>> {
        val col = db.collection(FirestorePaths.shiftAssignments(hospitalId))
        val query = if (!employeeId.isNullOrBlank()) {
            col.whereEqualTo("employeeId", employeeId).orderBy("startDateIso", Query.Direction.DESCENDING)
        } else {
            col.whereEqualTo("employeeUserId", employeeUserId).orderBy("startDateIso", Query.Direction.DESCENDING)
        }
        return query.limit(200)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    doc.toObject(ShiftAssignment::class.java)?.copy(id = doc.id)
                }
            }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override fun observeAssignmentHistory(
        hospitalId: String,
        assignmentId: String,
    ): Flow<List<ShiftAssignmentHistoryEntry>> =
        db.collection(FirestorePaths.shiftAssignmentHistory(hospitalId, assignmentId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    doc.toObject(ShiftAssignmentHistoryEntry::class.java)?.copy(id = doc.id)
                }
            }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }

    override fun observeAggregateStats(hospitalId: String): Flow<ShiftAssignmentAggregateStats> =
        db.document(FirestorePaths.shiftAssignmentStatsDoc(hospitalId))
            .snapshots()
            .map { snap ->
                if (!snap.exists()) ShiftAssignmentAggregateStats()
                else snap.toObject(ShiftAssignmentAggregateStats::class.java) ?: ShiftAssignmentAggregateStats()
            }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(ShiftAssignmentAggregateStats())
            }

    override suspend fun refreshAggregateStats(hospitalId: String): Result<ShiftAssignmentAggregateStats> = runCatching {
        requireManager(hospitalId)
        val snap = db.collection(FirestorePaths.shiftAssignments(hospitalId)).get(Source.SERVER).await()
        val list = snap.documents.mapNotNull { doc ->
            doc.toObject(ShiftAssignment::class.java)?.copy(id = doc.id)
        }
        val active = list.count { it.parsedStatus() == ShiftAssignmentStatus.ACTIVE }
        val cancelled = list.count { it.parsedStatus() == ShiftAssignmentStatus.CANCELLED }
        val completed = list.count { it.parsedStatus() == ShiftAssignmentStatus.COMPLETED }
        val scheduledEmployees = list.filter { it.isActive() }.map { it.employeeId }.toSet().size
        val stats = ShiftAssignmentAggregateStats(
            totalAssignments = list.size,
            activeAssignments = active,
            cancelledAssignments = cancelled,
            completedAssignments = completed,
            employeesScheduled = scheduledEmployees,
        )
        db.document(FirestorePaths.shiftAssignmentStatsDoc(hospitalId)).set(
            hashMapOf<String, Any>(
                "totalAssignments" to stats.totalAssignments,
                "activeAssignments" to stats.activeAssignments,
                "cancelledAssignments" to stats.cancelledAssignments,
                "completedAssignments" to stats.completedAssignments,
                "employeesScheduled" to stats.employeesScheduled,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        stats
    }.onFailure { if (it is CancellationException) throw it }

    private fun buildSnapshotPayload(
        hospitalId: String,
        employee: Employee,
        shift: ShiftDefinition,
        startIso: String,
        endIso: String,
        type: ShiftAssignmentType,
        status: ShiftAssignmentStatus,
        notes: String,
        assignedByUid: String,
        assignedByLabel: String,
        updatedByUid: String,
        includeCreatedAt: Boolean,
    ): HashMap<String, Any?> {
        val breaksList = shift.breaks.map { b ->
            hashMapOf<String, Any>(
                "label" to b.label,
                "startTimeLocal" to b.startTimeLocal,
                "endTimeLocal" to b.endTimeLocal,
                "durationMinutes" to b.durationMinutes,
                "breakType" to b.breakType,
            )
        }
        val map = hashMapOf<String, Any?>(
            "hospitalId" to hospitalId,
            "employeeId" to employee.id,
            "employeeCode" to employee.employeeCode,
            "employeeName" to employee.fullName,
            "employeeUserId" to employee.userId,
            "departmentId" to (employee.departmentId.takeIf { it.isNotBlank() } ?: shift.departmentId),
            "departmentName" to shift.departmentName,
            "shiftId" to shift.id,
            "shiftName" to shift.name,
            "shiftCode" to shift.shiftCode,
            "shiftType" to shift.shiftType,
            "startTimeLocal" to shift.startTimeLocal,
            "endTimeLocal" to shift.endTimeLocal,
            "hospitalTimezone" to shift.hospitalTimezone,
            "overnight" to shift.overnight,
            "grossDurationMinutes" to shift.grossDurationMinutes,
            "breakDurationMinutes" to shift.breakDurationMinutes,
            "paidBreakMinutes" to shift.paidBreakMinutes,
            "unpaidBreakMinutes" to shift.unpaidBreakMinutes,
            "netWorkingMinutes" to shift.netWorkingMinutes,
            "breaks" to breaksList,
            "startDateIso" to startIso,
            "endDateIso" to endIso,
            "assignmentType" to type.name,
            "status" to status.name,
            "notes" to notes.trim().take(300),
            "assignedByUid" to assignedByUid,
            "assignedByLabel" to assignedByLabel.take(100),
            "updatedByUid" to updatedByUid,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (includeCreatedAt) map["createdAt"] = FieldValue.serverTimestamp()
        return map
    }

    override suspend fun createAssignment(
        hospitalId: String,
        input: ShiftAssignmentFormInput,
        actorLabel: String,
    ): Result<ShiftAssignment> = runCatching {
        val ctx = requireManager(hospitalId)
        val emp = fetchEmployee(hospitalId, input.employeeId)
        val shift = fetchShift(hospitalId, input.shiftId)
        val startIso = input.startDateIso.trim()
        val endIso = ShiftAssignmentPolicy.resolveEndDateForType(startIso, input.assignmentType, input.endDateIso)
        val validation = ShiftAssignmentPolicy.validateAssignment(
            hospitalId = hospitalId,
            input = input.copy(startDateIso = startIso, endDateIso = endIso),
            employee = emp,
            shift = shift,
        )
        if (!validation.isValid) {
            throw IllegalArgumentException(validation.error ?: "Invalid shift assignment.")
        }
        val dates = validation.expandedDates
        val assignmentId = IdGenerator.newOperationId("sha")
        val histId = IdGenerator.newOperationId("shah")
        val cleanActor = actorLabel.trim().ifBlank { ctx.role.name }.take(100)
        val assignRef = db.document(FirestorePaths.shiftAssignmentDoc(hospitalId, assignmentId))
        val histRef = db.document(FirestorePaths.shiftAssignmentHistoryDoc(hospitalId, assignmentId, histId))
        val lockRefs = dates.map { d ->
            d to db.document(FirestorePaths.shiftSlotLockDoc(hospitalId, ShiftAssignmentPolicy.slotLockKey(emp.id, d)))
        }
        val payload = buildSnapshotPayload(
            hospitalId = hospitalId,
            employee = emp,
            shift = shift,
            startIso = startIso,
            endIso = endIso,
            type = input.assignmentType,
            status = ShiftAssignmentStatus.ACTIVE,
            notes = input.notes,
            assignedByUid = ctx.uid,
            assignedByLabel = cleanActor,
            updatedByUid = ctx.uid,
            includeCreatedAt = true,
        )
        val newSummary = DocumentIdCardPolicy.sanitizeForAudit(
            ShiftAssignmentPolicy.summarizeShift(shift, startIso, endIso, ShiftAssignmentStatus.ACTIVE),
        )

        db.runTransaction { txn ->
            val existingLocks = lockRefs.map { (d, ref) -> d to txn.get(ref) }
            val conflict = existingLocks.firstOrNull { (_, snap) ->
                snap.exists() && snap.getString("status") == ShiftAssignmentStatus.ACTIVE.name
            }
            if (conflict != null) {
                throw IllegalStateException("Overlapping active shift already assigned on ${conflict.first} for ${emp.employeeCode}.")
            }
            lockRefs.forEach { (d, ref) ->
                txn.set(
                    ref,
                    hashMapOf<String, Any>(
                        "hospitalId" to hospitalId,
                        "employeeId" to emp.id,
                        "dateIso" to d,
                        "assignmentId" to assignmentId,
                        "shiftId" to shift.id,
                        "status" to ShiftAssignmentStatus.ACTIVE.name,
                        "updatedByUid" to ctx.uid,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
            txn.set(assignRef, payload)
            txn.set(
                histRef,
                hashMapOf<String, Any?>(
                    "hospitalId" to hospitalId,
                    "assignmentId" to assignmentId,
                    "employeeId" to emp.id,
                    "employeeUserId" to emp.userId,
                    "action" to PlatformAuditEventType.SHIFT_ASSIGNED.name,
                    "previousShiftSummary" to "",
                    "newShiftSummary" to newSummary,
                    "reason" to input.reason.trim().take(240).ifBlank { null },
                    "actorUid" to ctx.uid,
                    "actorRole" to ctx.role.name,
                    "actorLabel" to cleanActor,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
        }.await()

        recordAudit(
            hospitalId = hospitalId,
            actorUid = ctx.uid,
            actorRole = ctx.role,
            event = PlatformAuditEventType.SHIFT_ASSIGNED,
            entityId = assignmentId,
            summary = "Assigned ${shift.shiftCode} to ${emp.employeeCode} ($startIso to $endIso)",
        )
        postInAppNotification(
            hospitalId = hospitalId,
            targetUserId = emp.userId,
            category = ShiftNotificationCategory.SHIFT_ASSIGNED,
            title = "New Shift Assigned: ${shift.name}",
            body = "${shift.shiftCode} (${shift.startTimeLocal}–${shift.endTimeLocal}) from $startIso to $endIso.",
        )
        if (startIso > todayIso()) {
            postInAppNotification(
                hospitalId = hospitalId,
                targetUserId = emp.userId,
                category = ShiftNotificationCategory.UPCOMING_SHIFT,
                title = "Upcoming Shift Scheduled",
                body = "${shift.shiftCode} begins on $startIso at ${shift.startTimeLocal}.",
            )
        }
        runCatching { refreshAggregateStats(hospitalId) }
        ShiftAssignment(
            id = assignmentId,
            hospitalId = hospitalId,
            employeeId = emp.id,
            employeeCode = emp.employeeCode,
            employeeName = emp.fullName,
            employeeUserId = emp.userId,
            departmentId = employeeDept(emp, shift),
            departmentName = shift.departmentName,
            shiftId = shift.id,
            shiftName = shift.name,
            shiftCode = shift.shiftCode,
            shiftType = shift.shiftType,
            startTimeLocal = shift.startTimeLocal,
            endTimeLocal = shift.endTimeLocal,
            hospitalTimezone = shift.hospitalTimezone,
            overnight = shift.overnight,
            grossDurationMinutes = shift.grossDurationMinutes,
            breakDurationMinutes = shift.breakDurationMinutes,
            paidBreakMinutes = shift.paidBreakMinutes,
            unpaidBreakMinutes = shift.unpaidBreakMinutes,
            netWorkingMinutes = shift.netWorkingMinutes,
            breaks = shift.breaks,
            startDateIso = startIso,
            endDateIso = endIso,
            assignmentType = input.assignmentType.name,
            status = ShiftAssignmentStatus.ACTIVE.name,
            notes = input.notes.trim(),
            assignedByUid = ctx.uid,
            assignedByLabel = cleanActor,
            updatedByUid = ctx.uid,
        )
    }.onFailure { if (it is CancellationException) throw it }

    private fun employeeDept(emp: Employee, shift: ShiftDefinition): String? =
        emp.departmentId.takeIf { it.isNotBlank() } ?: shift.departmentId

    override suspend fun bulkAssign(
        hospitalId: String,
        employeeIds: List<String>,
        shiftId: String,
        startDateIso: String,
        endDateIso: String,
        assignmentType: ShiftAssignmentType,
        notes: String,
        actorLabel: String,
    ): Result<BulkAssignmentResult> = runCatching {
        val ctx = requireManager(hospitalId)
        val distinctIds = employeeIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (distinctIds.isEmpty()) throw IllegalArgumentException("Select at least one employee for bulk assignment.")
        val items = mutableListOf<BulkAssignmentItemResult>()
        for (empId in distinctIds) {
            val empMeta = runCatching { fetchEmployee(hospitalId, empId) }.getOrNull()
            val res = createAssignment(
                hospitalId = hospitalId,
                input = ShiftAssignmentFormInput(
                    employeeId = empId,
                    shiftId = shiftId,
                    startDateIso = startDateIso,
                    endDateIso = endDateIso,
                    assignmentType = assignmentType,
                    notes = notes,
                ),
                actorLabel = actorLabel,
            )
            res.fold(
                onSuccess = { assigned ->
                    items += BulkAssignmentItemResult(
                        employeeId = empId,
                        employeeCode = empMeta?.employeeCode ?: assigned.employeeCode,
                        employeeName = empMeta?.fullName ?: assigned.employeeName,
                        success = true,
                        assignmentId = assigned.id,
                        message = "Assigned ${assigned.shiftCode} (${assigned.startDateIso} to ${assigned.endDateIso})",
                    )
                },
                onFailure = { err ->
                    items += BulkAssignmentItemResult(
                        employeeId = empId,
                        employeeCode = empMeta?.employeeCode ?: empId,
                        employeeName = empMeta?.fullName ?: "Employee",
                        success = false,
                        message = err.message ?: "Assignment failed",
                    )
                },
            )
        }
        val result = BulkAssignmentResult(items)
        recordAudit(
            hospitalId = hospitalId,
            actorUid = ctx.uid,
            actorRole = ctx.role,
            event = PlatformAuditEventType.SHIFT_BULK_ASSIGNED,
            entityId = shiftId,
            summary = "Bulk assigned shift $shiftId: ${result.successCount} succeeded, ${result.failureCount} failed",
        )
        runCatching { refreshAggregateStats(hospitalId) }
        result
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun updateAssignment(
        hospitalId: String,
        assignmentId: String,
        existing: ShiftAssignment,
        input: ShiftAssignmentFormInput,
        actorLabel: String,
    ): Result<ShiftAssignment> = runCatching {
        val ctx = requireManager(hospitalId)
        val emp = fetchEmployee(hospitalId, existing.employeeId)
        val shift = fetchShift(hospitalId, input.shiftId)
        val startIso = input.startDateIso.trim()
        val endIso = ShiftAssignmentPolicy.resolveEndDateForType(startIso, input.assignmentType, input.endDateIso)
        val validation = ShiftAssignmentPolicy.validateAssignment(
            hospitalId = hospitalId,
            input = input.copy(employeeId = existing.employeeId, startDateIso = startIso, endDateIso = endIso),
            employee = emp,
            shift = shift,
        )
        if (!validation.isValid) {
            throw IllegalArgumentException(validation.error ?: "Invalid shift assignment update.")
        }
        val oldDates = ShiftAssignmentPolicy.expandDateRange(existing.startDateIso, existing.endDateIso).orEmpty()
        val newDates = validation.expandedDates
        val unionDates = (oldDates + newDates).distinct()
        val removedDates = oldDates.filterNot { newDates.contains(it) }
        val cleanActor = actorLabel.trim().ifBlank { ctx.role.name }.take(100)
        val assignRef = db.document(FirestorePaths.shiftAssignmentDoc(hospitalId, assignmentId))
        val event = ShiftAssignmentPolicy.classifyUpdateEvent(existing, shift.id)
        val histRef = db.document(
            FirestorePaths.shiftAssignmentHistoryDoc(hospitalId, assignmentId, IdGenerator.newOperationId("shah")),
        )
        val payload = buildSnapshotPayload(
            hospitalId = hospitalId,
            employee = emp,
            shift = shift,
            startIso = startIso,
            endIso = endIso,
            type = input.assignmentType,
            status = ShiftAssignmentStatus.ACTIVE,
            notes = input.notes,
            assignedByUid = existing.assignedByUid,
            assignedByLabel = existing.assignedByLabel,
            updatedByUid = ctx.uid,
            includeCreatedAt = false,
        )
        val prevSummary = DocumentIdCardPolicy.sanitizeForAudit(ShiftAssignmentPolicy.summarizeAssignment(existing))
        val newSummary = DocumentIdCardPolicy.sanitizeForAudit(
            ShiftAssignmentPolicy.summarizeShift(shift, startIso, endIso, ShiftAssignmentStatus.ACTIVE),
        )

        db.runTransaction { txn ->
            val currentSnap = txn.get(assignRef)
            if (!currentSnap.exists()) throw IllegalStateException("Assignment record no longer exists.")
            if (currentSnap.getString("status") == ShiftAssignmentStatus.CANCELLED.name) {
                throw IllegalStateException("Cancelled assignments cannot be edited. Create a new assignment instead.")
            }
            val lockRefs = unionDates.associateWith { d ->
                db.document(FirestorePaths.shiftSlotLockDoc(hospitalId, ShiftAssignmentPolicy.slotLockKey(emp.id, d)))
            }
            val lockSnaps = lockRefs.mapValues { (_, ref) -> txn.get(ref) }
            newDates.forEach { d ->
                val snap = lockSnaps[d]
                if (snap != null && snap.exists() &&
                    snap.getString("status") == ShiftAssignmentStatus.ACTIVE.name &&
                    snap.getString("assignmentId") != assignmentId
                ) {
                    throw IllegalStateException("Overlapping active shift already assigned on $d for ${emp.employeeCode}.")
                }
            }
            removedDates.forEach { d ->
                val snap = lockSnaps[d]
                val ref = lockRefs[d]!!
                if (snap != null && snap.exists() && snap.getString("assignmentId") == assignmentId) {
                    txn.update(
                        ref,
                        hashMapOf<String, Any>(
                            "status" to "RELEASED",
                            "updatedByUid" to ctx.uid,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
            }
            newDates.forEach { d ->
                val ref = lockRefs[d]!!
                txn.set(
                    ref,
                    hashMapOf<String, Any>(
                        "hospitalId" to hospitalId,
                        "employeeId" to emp.id,
                        "dateIso" to d,
                        "assignmentId" to assignmentId,
                        "shiftId" to shift.id,
                        "status" to ShiftAssignmentStatus.ACTIVE.name,
                        "updatedByUid" to ctx.uid,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
            txn.update(assignRef, payload)
            txn.set(
                histRef,
                hashMapOf<String, Any?>(
                    "hospitalId" to hospitalId,
                    "assignmentId" to assignmentId,
                    "employeeId" to emp.id,
                    "employeeUserId" to emp.userId,
                    "action" to event.name,
                    "previousShiftSummary" to prevSummary,
                    "newShiftSummary" to newSummary,
                    "reason" to input.reason.trim().take(240).ifBlank { null },
                    "actorUid" to ctx.uid,
                    "actorRole" to ctx.role.name,
                    "actorLabel" to cleanActor,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
        }.await()

        recordAudit(
            hospitalId = hospitalId,
            actorUid = ctx.uid,
            actorRole = ctx.role,
            event = event,
            entityId = assignmentId,
            summary = "Updated assignment for ${emp.employeeCode} to ${shift.shiftCode} ($startIso to $endIso)",
        )
        val notifCat = if (existing.shiftId != shift.id) {
            ShiftNotificationCategory.SHIFT_REASSIGNED
        } else {
            ShiftNotificationCategory.SHIFT_TIMING_CHANGED
        }
        postInAppNotification(
            hospitalId = hospitalId,
            targetUserId = emp.userId,
            category = notifCat,
            title = notifCat.label,
            body = "Updated to ${shift.shiftCode} (${shift.startTimeLocal}–${shift.endTimeLocal}) for $startIso to $endIso.",
        )
        runCatching { refreshAggregateStats(hospitalId) }
        existing.copy(
            shiftId = shift.id,
            shiftName = shift.name,
            shiftCode = shift.shiftCode,
            shiftType = shift.shiftType,
            startTimeLocal = shift.startTimeLocal,
            endTimeLocal = shift.endTimeLocal,
            overnight = shift.overnight,
            grossDurationMinutes = shift.grossDurationMinutes,
            breakDurationMinutes = shift.breakDurationMinutes,
            paidBreakMinutes = shift.paidBreakMinutes,
            unpaidBreakMinutes = shift.unpaidBreakMinutes,
            netWorkingMinutes = shift.netWorkingMinutes,
            breaks = shift.breaks,
            startDateIso = startIso,
            endDateIso = endIso,
            assignmentType = input.assignmentType.name,
            notes = input.notes.trim(),
            updatedByUid = ctx.uid,
        )
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun cancelAssignment(
        hospitalId: String,
        assignmentId: String,
        existing: ShiftAssignment,
        reason: String,
        actorLabel: String,
    ): Result<Unit> = runCatching {
        val ctx = requireManager(hospitalId)
        val assignRef = db.document(FirestorePaths.shiftAssignmentDoc(hospitalId, assignmentId))
        val dates = ShiftAssignmentPolicy.expandDateRange(existing.startDateIso, existing.endDateIso).orEmpty()
        val cleanActor = actorLabel.trim().ifBlank { ctx.role.name }.take(100)
        val cleanReason = reason.trim().take(240).ifBlank { null }
        val histRef = db.document(
            FirestorePaths.shiftAssignmentHistoryDoc(hospitalId, assignmentId, IdGenerator.newOperationId("shah")),
        )

        db.runTransaction { txn ->
            val currentSnap = txn.get(assignRef)
            if (!currentSnap.exists()) throw IllegalStateException("Assignment record does not exist.")
            val lockRefs = dates.map { d ->
                db.document(FirestorePaths.shiftSlotLockDoc(hospitalId, ShiftAssignmentPolicy.slotLockKey(existing.employeeId, d)))
            }
            val lockSnaps = lockRefs.map { it to txn.get(it) }
            txn.update(
                assignRef,
                hashMapOf<String, Any>(
                    "status" to ShiftAssignmentStatus.CANCELLED.name,
                    "updatedByUid" to ctx.uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            lockSnaps.forEach { (ref, snap) ->
                if (snap.exists() && snap.getString("assignmentId") == assignmentId) {
                    txn.update(
                        ref,
                        hashMapOf<String, Any>(
                            "status" to "RELEASED",
                            "updatedByUid" to ctx.uid,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
            }
            txn.set(
                histRef,
                hashMapOf<String, Any?>(
                    "hospitalId" to hospitalId,
                    "assignmentId" to assignmentId,
                    "employeeId" to existing.employeeId,
                    "employeeUserId" to existing.employeeUserId,
                    "action" to PlatformAuditEventType.SHIFT_ASSIGNMENT_CANCELLED.name,
                    "previousShiftSummary" to DocumentIdCardPolicy.sanitizeForAudit(ShiftAssignmentPolicy.summarizeAssignment(existing)),
                    "newShiftSummary" to "${existing.shiftCode} | CANCELLED",
                    "reason" to cleanReason,
                    "actorUid" to ctx.uid,
                    "actorRole" to ctx.role.name,
                    "actorLabel" to cleanActor,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
        }.await()

        recordAudit(
            hospitalId = hospitalId,
            actorUid = ctx.uid,
            actorRole = ctx.role,
            event = PlatformAuditEventType.SHIFT_ASSIGNMENT_CANCELLED,
            entityId = assignmentId,
            summary = "Cancelled assignment ${existing.shiftCode} for ${existing.employeeCode}",
        )
        postInAppNotification(
            hospitalId = hospitalId,
            targetUserId = existing.employeeUserId,
            category = ShiftNotificationCategory.SHIFT_CANCELLED,
            title = "Shift Cancelled: ${existing.shiftName}",
            body = "${existing.shiftCode} (${existing.startDateIso} to ${existing.endDateIso}) was cancelled.${cleanReason?.let { " Reason: $it" } ?: ""}",
        )
        runCatching { refreshAggregateStats(hospitalId) }
        Unit
    }.onFailure { if (it is CancellationException) throw it }
}
