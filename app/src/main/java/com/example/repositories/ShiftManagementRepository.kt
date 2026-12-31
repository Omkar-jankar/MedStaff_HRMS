package com.example.repositories

import com.example.data.remote.FirestorePaths
import com.example.domain.usecase.DocumentIdCardPolicy
import com.example.domain.usecase.ShiftPolicy
import com.example.models.Department
import com.example.models.HrAccountStatus
import com.example.models.HrPermissions
import com.example.models.PlatformAuditEventType
import com.example.models.ShiftAggregateStats
import com.example.models.ShiftDefinition
import com.example.models.ShiftFormInput
import com.example.models.ShiftHistoryEntry
import com.example.models.ShiftStatus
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

interface ShiftManagementRepository {
    suspend fun fetchCallerCanManage(hospitalId: String): Result<Boolean>
    suspend fun fetchHospitalTimezone(hospitalId: String): Result<String>
    fun observeShifts(hospitalId: String): Flow<List<ShiftDefinition>>
    fun observeShiftHistory(hospitalId: String, shiftId: String): Flow<List<ShiftHistoryEntry>>
    fun observeAggregateStats(hospitalId: String): Flow<ShiftAggregateStats>
    suspend fun refreshAggregateStats(hospitalId: String): Result<ShiftAggregateStats>

    suspend fun createShift(
        hospitalId: String,
        input: ShiftFormInput,
        actorLabel: String,
    ): Result<ShiftDefinition>

    suspend fun updateShift(
        hospitalId: String,
        shiftId: String,
        existing: ShiftDefinition,
        input: ShiftFormInput,
        actorLabel: String,
    ): Result<ShiftDefinition>

    suspend fun setShiftActive(
        hospitalId: String,
        shiftId: String,
        existing: ShiftDefinition,
        active: Boolean,
        reason: String,
        actorLabel: String,
    ): Result<Unit>
}

/**
 * Multi-tenant Phase 11 repository for hospital Custom Shift Management.
 *
 * Security & Spark-plan notes:
 * - Enforces duplicate shift-code prevention per hospital using transaction-backed
 *   create-only reservations under `/hospitals/{hospitalId}/shiftCodeIndex/{key}`.
 * - Reuses existing Phase 6 `HrPermissionKey.SHIFT_ROSTER_MGMT` (`shiftRosterMgmt`);
 *   HR accounts without that permission are denied both client-side and in Firestore rules.
 * - Permanent deletion of shifts is intentionally omitted; deactivation preserves references.
 * - Immutable shift history entries are appended at `/hospitals/{hospitalId}/shifts/{shiftId}/history/{historyId}`.
 * - Late mark rules never trigger automatic salary deductions in this phase.
 */
class FirebaseShiftManagementRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
) : ShiftManagementRepository {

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
        val isHospitalAdmin = role == UserRole.HOSPITAL_ADMIN && hospitalId == targetHospitalId
        val adminPerms = if (isHospitalAdmin) HrPermissions(shiftRosterMgmt = true) else HrPermissions()
        return CallerCtx(uid, role, hospitalId, isHospitalAdmin, adminPerms)
    }

    private suspend fun requireManager(targetHospitalId: String): CallerCtx {
        val ctx = fetchCaller(targetHospitalId)
        if (!ShiftPolicy.canManageShifts(
                callerRole = ctx.role,
                callerHospitalId = ctx.hospitalId,
                targetHospitalId = targetHospitalId,
                hrPermissions = ctx.hrPermissions,
                hrAccountActive = ctx.hrActive,
            )
        ) {
            throw SecurityException("You do not have permission to manage shifts in this hospital.")
        }
        return ctx
    }

    private suspend fun fetchAndValidateDepartment(
        hospitalId: String,
        departmentId: String?,
        allowInactiveExistingDeptId: String? = null,
    ): Department? {
        val cleanId = departmentId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val snap = db.document(FirestorePaths.departmentDoc(hospitalId, cleanId)).get(Source.SERVER).await()
        if (!snap.exists()) {
            throw IllegalArgumentException("Selected department does not belong to this hospital.")
        }
        val dept = snap.toObject(Department::class.java)?.copy(id = snap.id)
            ?: throw IllegalArgumentException("Selected department record could not be read.")
        if (dept.hospitalId.isNotBlank() && dept.hospitalId != hospitalId) {
            throw SecurityException("Cross-hospital department assignment is not allowed.")
        }
        if (!dept.active && dept.id != allowInactiveExistingDeptId) {
            throw IllegalArgumentException("Cannot assign a shift to an inactive department.")
        }
        return dept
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
        val cleanSummary = DocumentIdCardPolicy.sanitizeForAudit("[$actorRole] $summary")
        val payload = hashMapOf<String, Any>(
            "hospitalId" to hospitalId,
            "actorUid" to actorUid,
            "action" to event.name,
            "entityType" to "SHIFT",
            "entityId" to entityId.take(128),
            "summary" to cleanSummary,
            "clientOperationId" to IdGenerator.newOperationId("shift_audit"),
            "createdAt" to FieldValue.serverTimestamp(),
        )
        runCatching {
            db.document("${FirestorePaths.auditLogs(hospitalId)}/$logId").set(payload).await()
        }
    }

    override suspend fun fetchCallerCanManage(hospitalId: String): Result<Boolean> = runCatching {
        val ctx = fetchCaller(hospitalId)
        ShiftPolicy.canManageShifts(
            callerRole = ctx.role,
            callerHospitalId = ctx.hospitalId,
            targetHospitalId = hospitalId,
            hrPermissions = ctx.hrPermissions,
            hrAccountActive = ctx.hrActive,
        )
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun fetchHospitalTimezone(hospitalId: String): Result<String> = runCatching {
        val doc = db.document(FirestorePaths.hospitalDoc(hospitalId)).get(Source.SERVER).await()
        val raw = doc.getString("timezone")?.trim().orEmpty()
        if (ShiftPolicy.isValidTimezone(raw)) raw else "Asia/Kolkata"
    }.onFailure { if (it is CancellationException) throw it }

    override fun observeShifts(hospitalId: String): Flow<List<ShiftDefinition>> =
        db.collection(FirestorePaths.shifts(hospitalId))
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .limit(200)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    doc.toObject(ShiftDefinition::class.java)?.copy(id = doc.id)
                }
            }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }

    override fun observeShiftHistory(hospitalId: String, shiftId: String): Flow<List<ShiftHistoryEntry>> =
        db.collection(FirestorePaths.shiftHistory(hospitalId, shiftId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    doc.toObject(ShiftHistoryEntry::class.java)?.copy(id = doc.id)
                }
            }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }

    override fun observeAggregateStats(hospitalId: String): Flow<ShiftAggregateStats> =
        db.document(FirestorePaths.shiftStatsDoc(hospitalId))
            .snapshots()
            .map { snap ->
                if (!snap.exists()) ShiftAggregateStats()
                else snap.toObject(ShiftAggregateStats::class.java) ?: ShiftAggregateStats()
            }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(ShiftAggregateStats())
            }

    override suspend fun refreshAggregateStats(hospitalId: String): Result<ShiftAggregateStats> = runCatching {
        requireManager(hospitalId)
        val snap = db.collection(FirestorePaths.shifts(hospitalId)).get(Source.SERVER).await()
        val shifts = snap.documents.mapNotNull { doc ->
            doc.toObject(ShiftDefinition::class.java)?.copy(id = doc.id)
        }
        val active = shifts.count { it.active }
        val inactive = shifts.size - active
        val distinctDepts = shifts.mapNotNull { it.departmentId?.takeIf { id -> id.isNotBlank() } }.toSet().size
        val stats = ShiftAggregateStats(
            totalShifts = shifts.size,
            activeShifts = active,
            inactiveShifts = inactive,
            departmentCountWithShifts = distinctDepts,
        )
        val payload = hashMapOf<String, Any>(
            "totalShifts" to stats.totalShifts,
            "activeShifts" to stats.activeShifts,
            "inactiveShifts" to stats.inactiveShifts,
            "departmentCountWithShifts" to stats.departmentCountWithShifts,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        db.document(FirestorePaths.shiftStatsDoc(hospitalId)).set(payload).await()
        stats
    }.onFailure { if (it is CancellationException) throw it }

    private fun buildShiftPayload(
        hospitalId: String,
        shiftId: String,
        input: ShiftFormInput,
        normalizedCode: String,
        dept: Department?,
        timing: com.example.models.ShiftTimeCalculationResult,
        active: Boolean,
        assignedEmployeeCount: Int,
        createdByUid: String,
        updatedByUid: String,
        includeCreatedAt: Boolean,
    ): HashMap<String, Any?> {
        val cleanBreaks = input.breaks.map { b ->
            val resolvedDur = ShiftPolicy.resolveBreakMinutes(b)
            hashMapOf<String, Any>(
                "label" to b.label.trim().take(60),
                "startTimeLocal" to b.startTimeLocal.trim(),
                "endTimeLocal" to b.endTimeLocal.trim(),
                "durationMinutes" to resolvedDur,
                "breakType" to b.parsedBreakType().name,
            )
        }
        val map = hashMapOf<String, Any?>(
            "hospitalId" to hospitalId,
            "name" to input.name.trim(),
            "shiftCode" to normalizedCode,
            "normalizedCode" to normalizedCode,
            "description" to input.description.trim(),
            "departmentId" to dept?.id,
            "departmentName" to dept?.name,
            "shiftType" to input.shiftType.name,
            "status" to if (active) ShiftStatus.ACTIVE.name else ShiftStatus.INACTIVE.name,
            "active" to active,
            "startTimeLocal" to input.startTimeLocal.trim(),
            "endTimeLocal" to input.endTimeLocal.trim(),
            "hospitalTimezone" to timing.timezoneId,
            "overnight" to timing.overnight,
            "grossDurationMinutes" to timing.grossDurationMinutes,
            "breakDurationMinutes" to timing.totalBreakMinutes,
            "paidBreakMinutes" to timing.paidBreakMinutes,
            "unpaidBreakMinutes" to timing.unpaidBreakMinutes,
            "netWorkingMinutes" to timing.netWorkingMinutes,
            "breaks" to cleanBreaks,
            "gracePeriodMinutes" to input.gracePeriodMinutes,
            "lateMarkAfterGrace" to input.lateMarkAfterGrace,
            "lateMarkThresholdMinutes" to input.lateMarkThresholdMinutes,
            "maxLateMarksPerPeriod" to input.maxLateMarksPerPeriod,
            "lateMarkPeriodDays" to input.lateMarkPeriodDays,
            "lateMarkAction" to input.lateMarkAction.name,
            "halfDayWorkingHoursMinutes" to input.halfDayWorkingHoursMinutes,
            "halfDayThresholdMinutes" to input.halfDayThresholdMinutes,
            "minimumPresenceMinutes" to input.minimumPresenceMinutes,
            "halfDayEvaluationPolicy" to input.halfDayEvaluationPolicy.name,
            "minWorkingHoursMinutes" to input.minWorkingHoursMinutes,
            "maxWorkingHoursMinutes" to input.maxWorkingHoursMinutes,
            "weeklyWorkingDays" to input.weeklyWorkingDays.map { it.name }.distinct(),
            "assignedEmployeeCount" to assignedEmployeeCount,
            "createdByUid" to createdByUid,
            "updatedByUid" to updatedByUid,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (includeCreatedAt) {
            map["createdAt"] = FieldValue.serverTimestamp()
        }
        return map
    }

    private fun buildShiftModelForSummary(
        shiftId: String,
        hospitalId: String,
        input: ShiftFormInput,
        normalizedCode: String,
        dept: Department?,
        timing: com.example.models.ShiftTimeCalculationResult,
        active: Boolean,
        assignedEmployeeCount: Int,
        createdByUid: String,
        updatedByUid: String,
    ): ShiftDefinition = ShiftDefinition(
        id = shiftId,
        hospitalId = hospitalId,
        name = input.name.trim(),
        shiftCode = normalizedCode,
        normalizedCode = normalizedCode,
        description = input.description.trim(),
        departmentId = dept?.id,
        departmentName = dept?.name,
        shiftType = input.shiftType.name,
        status = if (active) ShiftStatus.ACTIVE.name else ShiftStatus.INACTIVE.name,
        active = active,
        startTimeLocal = input.startTimeLocal.trim(),
        endTimeLocal = input.endTimeLocal.trim(),
        hospitalTimezone = timing.timezoneId,
        overnight = timing.overnight,
        grossDurationMinutes = timing.grossDurationMinutes,
        breakDurationMinutes = timing.totalBreakMinutes,
        paidBreakMinutes = timing.paidBreakMinutes,
        unpaidBreakMinutes = timing.unpaidBreakMinutes,
        netWorkingMinutes = timing.netWorkingMinutes,
        breaks = input.breaks.map { b ->
            b.copy(
                label = b.label.trim().take(60),
                startTimeLocal = b.startTimeLocal.trim(),
                endTimeLocal = b.endTimeLocal.trim(),
                durationMinutes = ShiftPolicy.resolveBreakMinutes(b),
                breakType = b.parsedBreakType().name,
            )
        },
        gracePeriodMinutes = input.gracePeriodMinutes,
        lateMarkAfterGrace = input.lateMarkAfterGrace,
        lateMarkThresholdMinutes = input.lateMarkThresholdMinutes,
        maxLateMarksPerPeriod = input.maxLateMarksPerPeriod,
        lateMarkPeriodDays = input.lateMarkPeriodDays,
        lateMarkAction = input.lateMarkAction.name,
        halfDayWorkingHoursMinutes = input.halfDayWorkingHoursMinutes,
        halfDayThresholdMinutes = input.halfDayThresholdMinutes,
        minimumPresenceMinutes = input.minimumPresenceMinutes,
        halfDayEvaluationPolicy = input.halfDayEvaluationPolicy.name,
        minWorkingHoursMinutes = input.minWorkingHoursMinutes,
        maxWorkingHoursMinutes = input.maxWorkingHoursMinutes,
        weeklyWorkingDays = input.weeklyWorkingDays.map { it.name }.distinct(),
        assignedEmployeeCount = assignedEmployeeCount,
        createdByUid = createdByUid,
        updatedByUid = updatedByUid,
    )

    override suspend fun createShift(
        hospitalId: String,
        input: ShiftFormInput,
        actorLabel: String,
    ): Result<ShiftDefinition> = runCatching {
        val ctx = requireManager(hospitalId)
        val dept = fetchAndValidateDepartment(hospitalId, input.departmentId)
        val deptList = if (dept != null) listOf(dept) else emptyList()
        val validation = ShiftPolicy.validateShiftForm(input, hospitalId, deptList)
        if (!validation.isValid || validation.timing == null) {
            throw IllegalArgumentException(validation.error ?: "Invalid shift configuration.")
        }
        val timing = validation.timing
        val normalizedCode = ShiftPolicy.normalizeShiftCode(input.shiftCode)
        val codeIndexKey = ShiftPolicy.shiftCodeIndexKey(normalizedCode)
        val shiftId = IdGenerator.newOperationId("shf")
        val histId = IdGenerator.newOperationId("shfh")

        val shiftRef = db.document(FirestorePaths.shiftDoc(hospitalId, shiftId))
        val indexRef = db.document(FirestorePaths.shiftCodeIndexDoc(hospitalId, codeIndexKey))
        val histRef = db.document(FirestorePaths.shiftHistoryDoc(hospitalId, shiftId, histId))

        val createdModel = buildShiftModelForSummary(
            shiftId = shiftId,
            hospitalId = hospitalId,
            input = input,
            normalizedCode = normalizedCode,
            dept = dept,
            timing = timing,
            active = true,
            assignedEmployeeCount = 0,
            createdByUid = ctx.uid,
            updatedByUid = ctx.uid,
        )
        val shiftPayload = buildShiftPayload(
            hospitalId = hospitalId,
            shiftId = shiftId,
            input = input,
            normalizedCode = normalizedCode,
            dept = dept,
            timing = timing,
            active = true,
            assignedEmployeeCount = 0,
            createdByUid = ctx.uid,
            updatedByUid = ctx.uid,
            includeCreatedAt = true,
        )
        val indexPayload = hashMapOf<String, Any>(
            "hospitalId" to hospitalId,
            "shiftId" to shiftId,
            "normalizedCode" to normalizedCode,
            "createdByUid" to ctx.uid,
            "createdAt" to FieldValue.serverTimestamp(),
        )
        val histPayload = hashMapOf<String, Any?>(
            "hospitalId" to hospitalId,
            "shiftId" to shiftId,
            "action" to PlatformAuditEventType.SHIFT_CREATED.name,
            "actorUid" to ctx.uid,
            "actorRole" to ctx.role.name,
            "actorLabel" to actorLabel.trim().ifBlank { ctx.role.name }.take(100),
            "previousValues" to "",
            "newValues" to DocumentIdCardPolicy.sanitizeForAudit(ShiftPolicy.summarizeShiftForHistory(createdModel)),
            "reason" to input.reason.trim().take(240).ifBlank { null },
            "createdAt" to FieldValue.serverTimestamp(),
        )

        db.runTransaction { txn ->
            val existingIdx = txn.get(indexRef)
            if (existingIdx.exists()) {
                throw IllegalStateException("Shift code '$normalizedCode' is already used in this hospital.")
            }
            txn.set(indexRef, indexPayload)
            txn.set(shiftRef, shiftPayload)
            txn.set(histRef, histPayload)
        }.await()

        recordAudit(
            hospitalId = hospitalId,
            actorUid = ctx.uid,
            actorRole = ctx.role,
            event = PlatformAuditEventType.SHIFT_CREATED,
            entityId = shiftId,
            summary = "Created shift $normalizedCode (${input.name.trim()})",
        )
        runCatching { refreshAggregateStats(hospitalId) }
        createdModel
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun updateShift(
        hospitalId: String,
        shiftId: String,
        existing: ShiftDefinition,
        input: ShiftFormInput,
        actorLabel: String,
    ): Result<ShiftDefinition> = runCatching {
        val ctx = requireManager(hospitalId)
        val shiftRef = db.document(FirestorePaths.shiftDoc(hospitalId, shiftId))
        val serverSnap = shiftRef.get(Source.SERVER).await()
        if (!serverSnap.exists()) {
            throw IllegalStateException("Shift record no longer exists.")
        }
        val current = serverSnap.toObject(ShiftDefinition::class.java)?.copy(id = serverSnap.id)
            ?: existing
        val dept = fetchAndValidateDepartment(
            hospitalId = hospitalId,
            departmentId = input.departmentId,
            allowInactiveExistingDeptId = current.departmentId,
        )
        val deptList = if (dept != null) listOf(dept) else emptyList()
        val validation = ShiftPolicy.validateShiftForm(
            input = input,
            hospitalId = hospitalId,
            availableDepartments = deptList,
            allowInactiveExistingDeptId = current.departmentId,
        )
        if (!validation.isValid || validation.timing == null) {
            throw IllegalArgumentException(validation.error ?: "Invalid shift configuration.")
        }
        val timing = validation.timing
        val normalizedCode = ShiftPolicy.normalizeShiftCode(input.shiftCode)
        val codeChanged = normalizedCode != current.normalizedCode && normalizedCode != ShiftPolicy.normalizeShiftCode(current.shiftCode)
        val newIndexRef = db.document(
            FirestorePaths.shiftCodeIndexDoc(hospitalId, ShiftPolicy.shiftCodeIndexKey(normalizedCode)),
        )

        val updatedModel = buildShiftModelForSummary(
            shiftId = shiftId,
            hospitalId = hospitalId,
            input = input,
            normalizedCode = normalizedCode,
            dept = dept,
            timing = timing,
            active = current.active,
            assignedEmployeeCount = current.assignedEmployeeCount,
            createdByUid = current.createdByUid,
            updatedByUid = ctx.uid,
        )
        val shiftPayload = buildShiftPayload(
            hospitalId = hospitalId,
            shiftId = shiftId,
            input = input,
            normalizedCode = normalizedCode,
            dept = dept,
            timing = timing,
            active = current.active,
            assignedEmployeeCount = current.assignedEmployeeCount,
            createdByUid = current.createdByUid,
            updatedByUid = ctx.uid,
            includeCreatedAt = false,
        )
        val events = ShiftPolicy.classifyUpdateEvents(current, updatedModel)
        val prevSummary = DocumentIdCardPolicy.sanitizeForAudit(ShiftPolicy.summarizeShiftForHistory(current))
        val newSummary = DocumentIdCardPolicy.sanitizeForAudit(ShiftPolicy.summarizeShiftForHistory(updatedModel))
        val cleanActor = actorLabel.trim().ifBlank { ctx.role.name }.take(100)
        val cleanReason = input.reason.trim().take(240).ifBlank { null }

        db.runTransaction { txn ->
            val freshSnap = txn.get(shiftRef)
            if (!freshSnap.exists()) {
                throw IllegalStateException("Shift record was removed concurrently.")
            }
            if (codeChanged) {
                val idxSnap = txn.get(newIndexRef)
                if (idxSnap.exists() && idxSnap.getString("shiftId") != shiftId) {
                    throw IllegalStateException("Shift code '$normalizedCode' is already used in this hospital.")
                }
                if (!idxSnap.exists()) {
                    txn.set(
                        newIndexRef,
                        hashMapOf<String, Any>(
                            "hospitalId" to hospitalId,
                            "shiftId" to shiftId,
                            "normalizedCode" to normalizedCode,
                            "createdByUid" to ctx.uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
            }
            txn.update(shiftRef, shiftPayload)
            events.forEach { ev ->
                val histRef = db.document(
                    FirestorePaths.shiftHistoryDoc(hospitalId, shiftId, IdGenerator.newOperationId("shfh")),
                )
                txn.set(
                    histRef,
                    hashMapOf<String, Any?>(
                        "hospitalId" to hospitalId,
                        "shiftId" to shiftId,
                        "action" to ev.name,
                        "actorUid" to ctx.uid,
                        "actorRole" to ctx.role.name,
                        "actorLabel" to cleanActor,
                        "previousValues" to prevSummary,
                        "newValues" to newSummary,
                        "reason" to cleanReason,
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
        }.await()

        events.forEach { ev ->
            recordAudit(
                hospitalId = hospitalId,
                actorUid = ctx.uid,
                actorRole = ctx.role,
                event = ev,
                entityId = shiftId,
                summary = "Updated shift $normalizedCode (${ev.name})",
            )
        }
        runCatching { refreshAggregateStats(hospitalId) }
        updatedModel
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun setShiftActive(
        hospitalId: String,
        shiftId: String,
        existing: ShiftDefinition,
        active: Boolean,
        reason: String,
        actorLabel: String,
    ): Result<Unit> = runCatching {
        val ctx = requireManager(hospitalId)
        val shiftRef = db.document(FirestorePaths.shiftDoc(hospitalId, shiftId))
        val event = if (active) PlatformAuditEventType.SHIFT_ACTIVATED else PlatformAuditEventType.SHIFT_DEACTIVATED
        val newStatus = if (active) ShiftStatus.ACTIVE.name else ShiftStatus.INACTIVE.name
        val cleanActor = actorLabel.trim().ifBlank { ctx.role.name }.take(100)
        val cleanReason = reason.trim().take(240).ifBlank { null }

        db.runTransaction { txn ->
            val snap = txn.get(shiftRef)
            if (!snap.exists()) {
                throw IllegalStateException("Shift record does not exist.")
            }
            val current = snap.toObject(ShiftDefinition::class.java)?.copy(id = snap.id) ?: existing
            val updated = current.copy(active = active, status = newStatus)
            txn.update(
                shiftRef,
                hashMapOf<String, Any>(
                    "active" to active,
                    "status" to newStatus,
                    "updatedByUid" to ctx.uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            val histRef = db.document(
                FirestorePaths.shiftHistoryDoc(hospitalId, shiftId, IdGenerator.newOperationId("shfh")),
            )
            txn.set(
                histRef,
                hashMapOf<String, Any?>(
                    "hospitalId" to hospitalId,
                    "shiftId" to shiftId,
                    "action" to event.name,
                    "actorUid" to ctx.uid,
                    "actorRole" to ctx.role.name,
                    "actorLabel" to cleanActor,
                    "previousValues" to DocumentIdCardPolicy.sanitizeForAudit(ShiftPolicy.summarizeShiftForHistory(current)),
                    "newValues" to DocumentIdCardPolicy.sanitizeForAudit(ShiftPolicy.summarizeShiftForHistory(updated)),
                    "reason" to cleanReason,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
        }.await()

        recordAudit(
            hospitalId = hospitalId,
            actorUid = ctx.uid,
            actorRole = ctx.role,
            event = event,
            entityId = shiftId,
            summary = "${if (active) "Activated" else "Deactivated"} shift ${existing.shiftCode}",
        )
        runCatching { refreshAggregateStats(hospitalId) }
        Unit
    }.onFailure { if (it is CancellationException) throw it }
}
