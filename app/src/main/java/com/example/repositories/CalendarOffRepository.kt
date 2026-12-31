package com.example.repositories

import com.example.data.remote.FirestorePaths
import com.example.domain.usecase.CalendarOffPolicy
import com.example.domain.usecase.DocumentIdCardPolicy
import com.example.models.CalendarAggregateStats
import com.example.models.CalendarEntityStatus
import com.example.models.CalendarHistoryEntry
import com.example.models.CalendarNotificationCategory
import com.example.models.CalendarScopeType
import com.example.models.Employee
import com.example.models.HolidayFormInput
import com.example.models.HolidayRecord
import com.example.models.HrAccountStatus
import com.example.models.HrPermissions
import com.example.models.PlatformAuditEventType
import com.example.models.RotationPattern
import com.example.models.RotationPatternFormInput
import com.example.models.UserRole
import com.example.models.WeeklyOffException
import com.example.models.WeeklyOffExceptionFormInput
import com.example.models.WeeklyOffPolicy
import com.example.models.WeeklyOffPolicyFormInput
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

interface CalendarOffRepository {
    suspend fun fetchCallerCanManage(hospitalId: String): Result<Boolean>
    fun observeHolidays(hospitalId: String): Flow<List<HolidayRecord>>
    fun observeWeeklyOffPolicies(hospitalId: String): Flow<List<WeeklyOffPolicy>>
    fun observeRotationPatterns(hospitalId: String): Flow<List<RotationPattern>>
    fun observeExceptions(hospitalId: String): Flow<List<WeeklyOffException>>
    fun observeMyExceptions(hospitalId: String, employeeId: String?, employeeUserId: String): Flow<List<WeeklyOffException>>
    fun observeEntityHistory(hospitalId: String, entityType: String, entityId: String): Flow<List<CalendarHistoryEntry>>
    fun observeAggregateStats(hospitalId: String): Flow<CalendarAggregateStats>
    suspend fun refreshAggregateStats(hospitalId: String): Result<CalendarAggregateStats>

    suspend fun createHoliday(hospitalId: String, input: HolidayFormInput, actorLabel: String): Result<HolidayRecord>
    suspend fun updateHoliday(hospitalId: String, existing: HolidayRecord, input: HolidayFormInput, actorLabel: String): Result<HolidayRecord>
    suspend fun setHolidayStatus(hospitalId: String, existing: HolidayRecord, targetStatus: CalendarEntityStatus, reason: String, actorLabel: String): Result<Unit>

    suspend fun createWeeklyOffPolicy(hospitalId: String, input: WeeklyOffPolicyFormInput, actorLabel: String): Result<WeeklyOffPolicy>
    suspend fun updateWeeklyOffPolicy(hospitalId: String, existing: WeeklyOffPolicy, input: WeeklyOffPolicyFormInput, actorLabel: String): Result<WeeklyOffPolicy>

    suspend fun createRotationPattern(hospitalId: String, input: RotationPatternFormInput, actorLabel: String): Result<RotationPattern>
    suspend fun updateRotationPattern(hospitalId: String, existing: RotationPattern, input: RotationPatternFormInput, actorLabel: String): Result<RotationPattern>

    suspend fun createWeeklyOffException(hospitalId: String, input: WeeklyOffExceptionFormInput, actorLabel: String): Result<WeeklyOffException>
}

class FirebaseCalendarOffRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
) : CalendarOffRepository {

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
        val adminPerms = if (isAdmin) HrPermissions(holidayCalendarMgmt = true) else HrPermissions()
        return CallerCtx(uid, role, hospitalId, isAdmin, adminPerms)
    }

    private suspend fun requireManager(targetHospitalId: String): CallerCtx {
        val ctx = fetchCaller(targetHospitalId)
        if (!CalendarOffPolicy.canManageCalendar(ctx.role, ctx.hospitalId, targetHospitalId, ctx.hrPermissions, ctx.hrActive)) {
            throw SecurityException("You do not have permission to manage the holiday & weekly-off calendar.")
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
            "entityType" to entityType.take(60),
            "entityId" to entityId.take(128),
            "summary" to DocumentIdCardPolicy.sanitizeForAudit("[$actorRole] $summary"),
            "clientOperationId" to IdGenerator.newOperationId("cal_aud"),
            "createdAt" to FieldValue.serverTimestamp(),
        )
        runCatching {
            db.document("${FirestorePaths.auditLogs(hospitalId)}/$logId").set(payload).await()
        }
    }

    private suspend fun postNotification(
        hospitalId: String,
        targetUserId: String,
        category: CalendarNotificationCategory,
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
        runCatching {
            db.document("${FirestorePaths.notifications(hospitalId)}/$ntfId").set(payload).await()
        }
    }

    private suspend fun notifyTargetEmployees(
        hospitalId: String,
        empIds: List<String>,
        category: CalendarNotificationCategory,
        title: String,
        body: String,
    ) {
        if (empIds.isEmpty()) return
        // Bounded to avoid excessive Firestore reads on Spark plan.
        for (eid in empIds.distinct().take(25)) {
            runCatching {
                val snap = db.document(FirestorePaths.employeeDoc(hospitalId, eid)).get(Source.SERVER).await()
                val uid = snap.getString("userId").orEmpty()
                if (uid.isNotBlank()) postNotification(hospitalId, uid, category, title, body)
            }
        }
    }

    override suspend fun fetchCallerCanManage(hospitalId: String): Result<Boolean> = runCatching {
        val ctx = fetchCaller(hospitalId)
        CalendarOffPolicy.canManageCalendar(ctx.role, ctx.hospitalId, hospitalId, ctx.hrPermissions, ctx.hrActive)
    }.onFailure { if (it is CancellationException) throw it }

    override fun observeHolidays(hospitalId: String): Flow<List<HolidayRecord>> =
        db.collection(FirestorePaths.holidays(hospitalId))
            .orderBy("dateIso", Query.Direction.ASCENDING)
            .limit(400)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(HolidayRecord::class.java)?.copy(id = it.id) } }
            .catch { err -> if (err is CancellationException) throw err; emit(emptyList()) }

    override fun observeWeeklyOffPolicies(hospitalId: String): Flow<List<WeeklyOffPolicy>> =
        db.collection(FirestorePaths.weeklyOffPolicies(hospitalId))
            .orderBy("effectiveFromIso", Query.Direction.DESCENDING)
            .limit(200)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(WeeklyOffPolicy::class.java)?.copy(id = it.id) } }
            .catch { err -> if (err is CancellationException) throw err; emit(emptyList()) }

    override fun observeRotationPatterns(hospitalId: String): Flow<List<RotationPattern>> =
        db.collection(FirestorePaths.rotationPatterns(hospitalId))
            .orderBy("effectiveFromIso", Query.Direction.DESCENDING)
            .limit(100)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(RotationPattern::class.java)?.copy(id = it.id) } }
            .catch { err -> if (err is CancellationException) throw err; emit(emptyList()) }

    override fun observeExceptions(hospitalId: String): Flow<List<WeeklyOffException>> =
        db.collection(FirestorePaths.weeklyOffExceptions(hospitalId))
            .orderBy("effectiveDateIso", Query.Direction.DESCENDING)
            .limit(250)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(WeeklyOffException::class.java)?.copy(id = it.id) } }
            .catch { err -> if (err is CancellationException) throw err; emit(emptyList()) }

    override fun observeMyExceptions(
        hospitalId: String,
        employeeId: String?,
        employeeUserId: String,
    ): Flow<List<WeeklyOffException>> {
        val col = db.collection(FirestorePaths.weeklyOffExceptions(hospitalId))
        val query = if (!employeeId.isNullOrBlank()) {
            col.whereEqualTo("employeeId", employeeId).orderBy("effectiveDateIso", Query.Direction.DESCENDING)
        } else {
            col.whereEqualTo("employeeUserId", employeeUserId).orderBy("effectiveDateIso", Query.Direction.DESCENDING)
        }
        return query.limit(100)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(WeeklyOffException::class.java)?.copy(id = it.id) } }
            .catch { err -> if (err is CancellationException) throw err; emit(emptyList()) }
    }

    override fun observeEntityHistory(
        hospitalId: String,
        entityType: String,
        entityId: String,
    ): Flow<List<CalendarHistoryEntry>> {
        val path = when (entityType) {
            "HOLIDAY" -> FirestorePaths.holidayHistory(hospitalId, entityId)
            "POLICY" -> FirestorePaths.weeklyOffPolicyHistory(hospitalId, entityId)
            "ROTATION" -> FirestorePaths.rotationPatternHistory(hospitalId, entityId)
            else -> return kotlinx.coroutines.flow.flowOf(emptyList())
        }
        return db.collection(path)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(CalendarHistoryEntry::class.java)?.copy(id = it.id) } }
            .catch { err -> if (err is CancellationException) throw err; emit(emptyList()) }
    }

    override fun observeAggregateStats(hospitalId: String): Flow<CalendarAggregateStats> =
        db.document(FirestorePaths.calendarStatsDoc(hospitalId))
            .snapshots()
            .map { snap ->
                if (!snap.exists()) CalendarAggregateStats()
                else snap.toObject(CalendarAggregateStats::class.java) ?: CalendarAggregateStats()
            }
            .catch { err -> if (err is CancellationException) throw err; emit(CalendarAggregateStats()) }

    override suspend fun refreshAggregateStats(hospitalId: String): Result<CalendarAggregateStats> = runCatching {
        requireManager(hospitalId)
        val holSnap = db.collection(FirestorePaths.holidays(hospitalId)).get(Source.SERVER).await()
        val polSnap = db.collection(FirestorePaths.weeklyOffPolicies(hospitalId)).get(Source.SERVER).await()
        val rotSnap = db.collection(FirestorePaths.rotationPatterns(hospitalId)).get(Source.SERVER).await()
        val excSnap = db.collection(FirestorePaths.weeklyOffExceptions(hospitalId)).get(Source.SERVER).await()
        val hols = holSnap.documents.mapNotNull { it.toObject(HolidayRecord::class.java) }
        val stats = CalendarAggregateStats(
            totalHolidays = hols.size,
            activeHolidays = hols.count { it.isActive() },
            recurringHolidays = hols.count { it.isActive() && it.recurringYearly },
            activeWeeklyOffPolicies = polSnap.documents.count { it.getString("status") == CalendarEntityStatus.ACTIVE.name },
            activeRotationPatterns = rotSnap.documents.count { it.getString("status") == CalendarEntityStatus.ACTIVE.name },
            totalExceptions = excSnap.size(),
        )
        db.document(FirestorePaths.calendarStatsDoc(hospitalId)).set(
            hashMapOf<String, Any>(
                "totalHolidays" to stats.totalHolidays,
                "activeHolidays" to stats.activeHolidays,
                "recurringHolidays" to stats.recurringHolidays,
                "activeWeeklyOffPolicies" to stats.activeWeeklyOffPolicies,
                "activeRotationPatterns" to stats.activeRotationPatterns,
                "totalExceptions" to stats.totalExceptions,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        stats
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun createHoliday(
        hospitalId: String,
        input: HolidayFormInput,
        actorLabel: String,
    ): Result<HolidayRecord> = runCatching {
        val ctx = requireManager(hospitalId)
        val check = CalendarOffPolicy.validateHoliday(hospitalId, input)
        if (!check.isValid) throw IllegalArgumentException(check.error ?: "Invalid holiday.")
        val cleanActor = actorLabel.trim().ifBlank { ctx.role.name }.take(100)
        val holidayId = IdGenerator.newOperationId("hol")
        val histId = IdGenerator.newOperationId("holh")
        val dateIso = input.dateIso.trim()
        val deptIds = if (input.scopeType == CalendarScopeType.DEPARTMENT) input.applicableDepartmentIds.distinct() else emptyList()
        val empIds = if (input.scopeType == CalendarScopeType.EMPLOYEE) input.applicableEmployeeIds.distinct() else emptyList()
        val lockKeys = CalendarOffPolicy.holidayDuplicateLockKeys(dateIso, input.scopeType, deptIds, empIds)
        val holRef = db.document(FirestorePaths.holidayDoc(hospitalId, holidayId))
        val histRef = db.document(FirestorePaths.holidayHistoryDoc(hospitalId, holidayId, histId))
        val lockRefs = lockKeys.map { k -> k to db.document(FirestorePaths.holidaySlotLockDoc(hospitalId, k)) }
        val payload = hashMapOf<String, Any>(
            "hospitalId" to hospitalId,
            "name" to input.name.trim(),
            "dateIso" to dateIso,
            "holidayType" to input.holidayType.name,
            "description" to input.description.trim().take(400),
            "scopeType" to input.scopeType.name,
            "applicableDepartmentIds" to deptIds,
            "applicableEmployeeIds" to empIds,
            "paid" to input.paid,
            "recurringYearly" to input.recurringYearly,
            "referencedByRecords" to false,
            "status" to CalendarEntityStatus.ACTIVE.name,
            "createdByUid" to ctx.uid,
            "createdByLabel" to cleanActor,
            "updatedByUid" to ctx.uid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        val summary = "${input.name.trim()} (${input.holidayType.label}) | $dateIso | ${input.scopeType.label}"

        db.runTransaction { txn ->
            val snaps = lockRefs.map { (k, ref) -> k to txn.get(ref) }
            val conflict = snaps.firstOrNull { (_, s) ->
                s.exists() && s.getString("status") == CalendarEntityStatus.ACTIVE.name
            }
            if (conflict != null) {
                throw IllegalStateException("Duplicate active holiday already exists for $dateIso in this applicability scope.")
            }
            lockRefs.forEach { (_, ref) ->
                txn.set(
                    ref,
                    hashMapOf<String, Any>(
                        "hospitalId" to hospitalId,
                        "holidayId" to holidayId,
                        "dateIso" to dateIso,
                        "status" to CalendarEntityStatus.ACTIVE.name,
                        "updatedByUid" to ctx.uid,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
            txn.set(holRef, payload)
            txn.set(
                histRef,
                hashMapOf<String, Any?>(
                    "hospitalId" to hospitalId,
                    "entityType" to "HOLIDAY",
                    "entityId" to holidayId,
                    "action" to PlatformAuditEventType.HOLIDAY_CREATED.name,
                    "previousSummary" to "",
                    "newSummary" to summary,
                    "reason" to input.reason.trim().take(240).ifBlank { null },
                    "actorUid" to ctx.uid,
                    "actorRole" to ctx.role.name,
                    "actorLabel" to cleanActor,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
        }.await()

        recordAudit(hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.HOLIDAY_CREATED, "HOLIDAY", holidayId, "Created holiday $summary")
        if (empIds.isNotEmpty()) {
            notifyTargetEmployees(
                hospitalId,
                empIds,
                CalendarNotificationCategory.HOLIDAY_ADDED,
                "New Holiday: ${input.name.trim()}",
                "${input.holidayType.label} holiday on $dateIso.",
            )
            if (dateIso > todayIso()) {
                notifyTargetEmployees(
                    hospitalId,
                    empIds,
                    CalendarNotificationCategory.UPCOMING_HOLIDAY,
                    "Upcoming Holiday: ${input.name.trim()}",
                    "Scheduled for $dateIso.",
                )
            }
        }
        runCatching { refreshAggregateStats(hospitalId) }
        HolidayRecord(
            id = holidayId,
            hospitalId = hospitalId,
            name = input.name.trim(),
            dateIso = dateIso,
            holidayType = input.holidayType.name,
            description = input.description.trim(),
            scopeType = input.scopeType.name,
            applicableDepartmentIds = deptIds,
            applicableEmployeeIds = empIds,
            paid = input.paid,
            recurringYearly = input.recurringYearly,
            status = CalendarEntityStatus.ACTIVE.name,
            createdByUid = ctx.uid,
            createdByLabel = cleanActor,
            updatedByUid = ctx.uid,
        )
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun updateHoliday(
        hospitalId: String,
        existing: HolidayRecord,
        input: HolidayFormInput,
        actorLabel: String,
    ): Result<HolidayRecord> = runCatching {
        val ctx = requireManager(hospitalId)
        val check = CalendarOffPolicy.validateHoliday(hospitalId, input, excludeHolidayId = existing.id)
        if (!check.isValid) throw IllegalArgumentException(check.error ?: "Invalid holiday update.")
        val cleanActor = actorLabel.trim().ifBlank { ctx.role.name }.take(100)
        val dateIso = input.dateIso.trim()
        val deptIds = if (input.scopeType == CalendarScopeType.DEPARTMENT) input.applicableDepartmentIds.distinct() else emptyList()
        val empIds = if (input.scopeType == CalendarScopeType.EMPLOYEE) input.applicableEmployeeIds.distinct() else emptyList()
        val oldKeys = CalendarOffPolicy.holidayDuplicateLockKeys(existing.dateIso, existing.parsedScope(), existing.applicableDepartmentIds, existing.applicableEmployeeIds)
        val newKeys = if (existing.isActive()) CalendarOffPolicy.holidayDuplicateLockKeys(dateIso, input.scopeType, deptIds, empIds) else emptyList()
        val unionKeys = (oldKeys + newKeys).distinct()
        val removedKeys = oldKeys.filterNot { it in newKeys }
        val holRef = db.document(FirestorePaths.holidayDoc(hospitalId, existing.id))
        val histRef = db.document(FirestorePaths.holidayHistoryDoc(hospitalId, existing.id, IdGenerator.newOperationId("holh")))
        val newSummary = "${input.name.trim()} (${input.holidayType.label}) | $dateIso | ${input.scopeType.label}"

        db.runTransaction { txn ->
            val lockRefs = unionKeys.associateWith { db.document(FirestorePaths.holidaySlotLockDoc(hospitalId, it)) }
            val snaps = lockRefs.mapValues { (_, ref) -> txn.get(ref) }
            newKeys.forEach { k ->
                val s = snaps[k]
                if (s != null && s.exists() && s.getString("status") == CalendarEntityStatus.ACTIVE.name &&
                    s.getString("holidayId") != existing.id
                ) {
                    throw IllegalStateException("Duplicate active holiday already exists for $dateIso in this scope.")
                }
            }
            removedKeys.forEach { k ->
                val s = snaps[k]
                if (s != null && s.exists() && s.getString("holidayId") == existing.id) {
                    txn.update(
                        lockRefs[k]!!,
                        hashMapOf<String, Any>(
                            "status" to "RELEASED",
                            "updatedByUid" to ctx.uid,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
            }
            newKeys.forEach { k ->
                txn.set(
                    lockRefs[k]!!,
                    hashMapOf<String, Any>(
                        "hospitalId" to hospitalId,
                        "holidayId" to existing.id,
                        "dateIso" to dateIso,
                        "status" to CalendarEntityStatus.ACTIVE.name,
                        "updatedByUid" to ctx.uid,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
            txn.update(
                holRef,
                hashMapOf<String, Any>(
                    "name" to input.name.trim(),
                    "dateIso" to dateIso,
                    "holidayType" to input.holidayType.name,
                    "description" to input.description.trim().take(400),
                    "scopeType" to input.scopeType.name,
                    "applicableDepartmentIds" to deptIds,
                    "applicableEmployeeIds" to empIds,
                    "paid" to input.paid,
                    "recurringYearly" to input.recurringYearly,
                    "updatedByUid" to ctx.uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            txn.set(
                histRef,
                hashMapOf<String, Any?>(
                    "hospitalId" to hospitalId,
                    "entityType" to "HOLIDAY",
                    "entityId" to existing.id,
                    "action" to PlatformAuditEventType.HOLIDAY_UPDATED.name,
                    "previousSummary" to CalendarOffPolicy.summarizeHoliday(existing),
                    "newSummary" to newSummary,
                    "reason" to input.reason.trim().take(240).ifBlank { null },
                    "actorUid" to ctx.uid,
                    "actorRole" to ctx.role.name,
                    "actorLabel" to cleanActor,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
        }.await()

        recordAudit(hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.HOLIDAY_UPDATED, "HOLIDAY", existing.id, "Updated holiday $newSummary")
        if (empIds.isNotEmpty()) {
            notifyTargetEmployees(hospitalId, empIds, CalendarNotificationCategory.HOLIDAY_UPDATED, "Holiday Updated: ${input.name.trim()}", "Updated to $dateIso (${input.holidayType.label}).")
        }
        runCatching { refreshAggregateStats(hospitalId) }
        existing.copy(
            name = input.name.trim(),
            dateIso = dateIso,
            holidayType = input.holidayType.name,
            description = input.description.trim(),
            scopeType = input.scopeType.name,
            applicableDepartmentIds = deptIds,
            applicableEmployeeIds = empIds,
            paid = input.paid,
            recurringYearly = input.recurringYearly,
            updatedByUid = ctx.uid,
        )
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun setHolidayStatus(
        hospitalId: String,
        existing: HolidayRecord,
        targetStatus: CalendarEntityStatus,
        reason: String,
        actorLabel: String,
    ): Result<Unit> = runCatching {
        val ctx = requireManager(hospitalId)
        val cleanActor = actorLabel.trim().ifBlank { ctx.role.name }.take(100)
        val event = if (targetStatus == CalendarEntityStatus.ACTIVE) {
            PlatformAuditEventType.HOLIDAY_ACTIVATED
        } else {
            PlatformAuditEventType.HOLIDAY_DEACTIVATED
        }
        val keys = CalendarOffPolicy.holidayDuplicateLockKeys(existing.dateIso, existing.parsedScope(), existing.applicableDepartmentIds, existing.applicableEmployeeIds)
        val holRef = db.document(FirestorePaths.holidayDoc(hospitalId, existing.id))
        val histRef = db.document(FirestorePaths.holidayHistoryDoc(hospitalId, existing.id, IdGenerator.newOperationId("holh")))

        db.runTransaction { txn ->
            val lockRefs = keys.map { it to db.document(FirestorePaths.holidaySlotLockDoc(hospitalId, it)) }
            val snaps = lockRefs.map { (k, ref) -> Triple(k, ref, txn.get(ref)) }
            if (targetStatus == CalendarEntityStatus.ACTIVE) {
                snaps.forEach { (_, _, s) ->
                    if (s.exists() && s.getString("status") == CalendarEntityStatus.ACTIVE.name && s.getString("holidayId") != existing.id) {
                        throw IllegalStateException("Cannot reactivate: another active holiday holds this date and scope.")
                    }
                }
                snaps.forEach { (_, ref, _) ->
                    txn.set(
                        ref,
                        hashMapOf<String, Any>(
                            "hospitalId" to hospitalId,
                            "holidayId" to existing.id,
                            "dateIso" to existing.dateIso,
                            "status" to CalendarEntityStatus.ACTIVE.name,
                            "updatedByUid" to ctx.uid,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
            } else {
                snaps.forEach { (_, ref, s) ->
                    if (s.exists() && s.getString("holidayId") == existing.id) {
                        txn.update(ref, hashMapOf<String, Any>("status" to "RELEASED", "updatedByUid" to ctx.uid, "updatedAt" to FieldValue.serverTimestamp()))
                    }
                }
            }
            txn.update(holRef, hashMapOf<String, Any>("status" to targetStatus.name, "updatedByUid" to ctx.uid, "updatedAt" to FieldValue.serverTimestamp()))
            txn.set(
                histRef,
                hashMapOf<String, Any?>(
                    "hospitalId" to hospitalId,
                    "entityType" to "HOLIDAY",
                    "entityId" to existing.id,
                    "action" to event.name,
                    "previousSummary" to CalendarOffPolicy.summarizeHoliday(existing),
                    "newSummary" to "${existing.name} | ${targetStatus.name}",
                    "reason" to reason.trim().take(240).ifBlank { null },
                    "actorUid" to ctx.uid,
                    "actorRole" to ctx.role.name,
                    "actorLabel" to cleanActor,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
        }.await()

        recordAudit(hospitalId, ctx.uid, ctx.role, event, "HOLIDAY", existing.id, "${event.name}: ${existing.name}")
        runCatching { refreshAggregateStats(hospitalId) }
        Unit
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun createWeeklyOffPolicy(
        hospitalId: String,
        input: WeeklyOffPolicyFormInput,
        actorLabel: String,
    ): Result<WeeklyOffPolicy> = runCatching {
        val ctx = requireManager(hospitalId)
        val check = CalendarOffPolicy.validateWeeklyOffPolicy(input)
        if (!check.isValid) throw IllegalArgumentException(check.error ?: "Invalid weekly-off policy.")
        val cleanActor = actorLabel.trim().ifBlank { ctx.role.name }.take(100)
        val policyId = IdGenerator.newOperationId("wop")
        val emp = input.employeeId?.takeIf { it.isNotBlank() && input.scopeType == CalendarScopeType.EMPLOYEE }?.let {
            val s = db.document(FirestorePaths.employeeDoc(hospitalId, it)).get(Source.SERVER).await()
            if (!s.exists()) throw IllegalArgumentException("Selected employee not found in this hospital.")
            s.toObject(Employee::class.java)?.copy(id = s.id)
        }
        val offDays = input.weeklyOffDays.distinct().map { it.name }
        val payload = hashMapOf<String, Any?>(
            "hospitalId" to hospitalId,
            "name" to input.name.trim(),
            "scopeType" to input.scopeType.name,
            "departmentId" to input.departmentId?.takeIf { input.scopeType == CalendarScopeType.DEPARTMENT && it.isNotBlank() },
            "employeeId" to emp?.id,
            "employeeCode" to emp?.employeeCode,
            "employeeName" to emp?.fullName,
            "employeeUserId" to emp?.userId,
            "weeklyOffDays" to offDays,
            "effectiveFromIso" to input.effectiveFromIso.trim(),
            "effectiveToIso" to input.effectiveToIso.trim().ifBlank { null },
            "status" to CalendarEntityStatus.ACTIVE.name,
            "notes" to input.notes.trim().take(300),
            "createdByUid" to ctx.uid,
            "createdByLabel" to cleanActor,
            "updatedByUid" to ctx.uid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        val summary = "${input.name.trim()} | ${offDays.joinToString(",")} | from ${input.effectiveFromIso.trim()}"
        val batch = db.batch()
        batch.set(db.document(FirestorePaths.weeklyOffPolicyDoc(hospitalId, policyId)), payload)
        batch.set(
            db.document(FirestorePaths.weeklyOffPolicyHistoryDoc(hospitalId, policyId, IdGenerator.newOperationId("woph"))),
            hashMapOf<String, Any?>(
                "hospitalId" to hospitalId,
                "entityType" to "POLICY",
                "entityId" to policyId,
                "action" to PlatformAuditEventType.WEEKLY_OFF_POLICY_CREATED.name,
                "previousSummary" to "",
                "newSummary" to summary,
                "reason" to input.reason.trim().take(240).ifBlank { null },
                "actorUid" to ctx.uid,
                "actorRole" to ctx.role.name,
                "actorLabel" to cleanActor,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.commit().await()
        recordAudit(hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.WEEKLY_OFF_POLICY_CREATED, "WEEKLY_OFF_POLICY", policyId, summary)
        emp?.userId?.let { uid ->
            postNotification(hospitalId, uid, CalendarNotificationCategory.WEEKLY_OFF_CHANGED, "Weekly Off Policy Assigned", summary)
        }
        runCatching { refreshAggregateStats(hospitalId) }
        WeeklyOffPolicy(
            id = policyId,
            hospitalId = hospitalId,
            name = input.name.trim(),
            scopeType = input.scopeType.name,
            departmentId = input.departmentId,
            employeeId = emp?.id,
            employeeCode = emp?.employeeCode,
            employeeName = emp?.fullName,
            employeeUserId = emp?.userId,
            weeklyOffDays = offDays,
            effectiveFromIso = input.effectiveFromIso.trim(),
            effectiveToIso = input.effectiveToIso.trim().ifBlank { null },
            status = CalendarEntityStatus.ACTIVE.name,
            notes = input.notes.trim(),
            createdByUid = ctx.uid,
            createdByLabel = cleanActor,
            updatedByUid = ctx.uid,
        )
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun updateWeeklyOffPolicy(
        hospitalId: String,
        existing: WeeklyOffPolicy,
        input: WeeklyOffPolicyFormInput,
        actorLabel: String,
    ): Result<WeeklyOffPolicy> = runCatching {
        val ctx = requireManager(hospitalId)
        val check = CalendarOffPolicy.validateWeeklyOffPolicy(input)
        if (!check.isValid) throw IllegalArgumentException(check.error ?: "Invalid weekly-off policy update.")
        val cleanActor = actorLabel.trim().ifBlank { ctx.role.name }.take(100)
        val offDays = input.weeklyOffDays.distinct().map { it.name }
        val summary = "${input.name.trim()} | ${offDays.joinToString(",")} | from ${input.effectiveFromIso.trim()}"
        val batch = db.batch()
        batch.update(
            db.document(FirestorePaths.weeklyOffPolicyDoc(hospitalId, existing.id)),
            hashMapOf<String, Any?>(
                "name" to input.name.trim(),
                "weeklyOffDays" to offDays,
                "effectiveFromIso" to input.effectiveFromIso.trim(),
                "effectiveToIso" to input.effectiveToIso.trim().ifBlank { null },
                "notes" to input.notes.trim().take(300),
                "updatedByUid" to ctx.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.set(
            db.document(FirestorePaths.weeklyOffPolicyHistoryDoc(hospitalId, existing.id, IdGenerator.newOperationId("woph"))),
            hashMapOf<String, Any?>(
                "hospitalId" to hospitalId,
                "entityType" to "POLICY",
                "entityId" to existing.id,
                "action" to PlatformAuditEventType.WEEKLY_OFF_POLICY_UPDATED.name,
                "previousSummary" to CalendarOffPolicy.summarizePolicy(existing),
                "newSummary" to summary,
                "reason" to input.reason.trim().take(240).ifBlank { null },
                "actorUid" to ctx.uid,
                "actorRole" to ctx.role.name,
                "actorLabel" to cleanActor,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.commit().await()
        recordAudit(hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.WEEKLY_OFF_POLICY_UPDATED, "WEEKLY_OFF_POLICY", existing.id, summary)
        existing.employeeUserId?.let { uid ->
            postNotification(hospitalId, uid, CalendarNotificationCategory.WEEKLY_OFF_CHANGED, "Weekly Off Updated", summary)
        }
        runCatching { refreshAggregateStats(hospitalId) }
        existing.copy(
            name = input.name.trim(),
            weeklyOffDays = offDays,
            effectiveFromIso = input.effectiveFromIso.trim(),
            effectiveToIso = input.effectiveToIso.trim().ifBlank { null },
            notes = input.notes.trim(),
            updatedByUid = ctx.uid,
        )
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun createRotationPattern(
        hospitalId: String,
        input: RotationPatternFormInput,
        actorLabel: String,
    ): Result<RotationPattern> = runCatching {
        val ctx = requireManager(hospitalId)
        val check = CalendarOffPolicy.validateRotationPattern(input)
        if (!check.isValid) throw IllegalArgumentException(check.error ?: "Invalid rotation pattern.")
        val cleanActor = actorLabel.trim().ifBlank { ctx.role.name }.take(100)
        val rotId = IdGenerator.newOperationId("rot")
        val slotCsv = input.slotOffDays.map { days -> days.distinct().joinToString(",") { it.name } }
        val deptIds = if (input.scopeType == CalendarScopeType.DEPARTMENT) input.applicableDepartmentIds.distinct() else emptyList()
        val empIds = if (input.scopeType == CalendarScopeType.EMPLOYEE) input.applicableEmployeeIds.distinct() else emptyList()
        val summary = "${input.name.trim()} (${input.cycleType.label}) | from ${input.effectiveFromIso.trim()}"
        val batch = db.batch()
        batch.set(
            db.document(FirestorePaths.rotationPatternDoc(hospitalId, rotId)),
            hashMapOf<String, Any?>(
                "hospitalId" to hospitalId,
                "name" to input.name.trim(),
                "cycleType" to input.cycleType.name,
                "customCycleDays" to input.customCycleDays,
                "slotOffDaysCsv" to slotCsv,
                "scopeType" to input.scopeType.name,
                "applicableDepartmentIds" to deptIds,
                "applicableEmployeeIds" to empIds,
                "effectiveFromIso" to input.effectiveFromIso.trim(),
                "effectiveToIso" to input.effectiveToIso.trim().ifBlank { null },
                "status" to CalendarEntityStatus.ACTIVE.name,
                "notes" to input.notes.trim().take(300),
                "createdByUid" to ctx.uid,
                "createdByLabel" to cleanActor,
                "updatedByUid" to ctx.uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.set(
            db.document(FirestorePaths.rotationPatternHistoryDoc(hospitalId, rotId, IdGenerator.newOperationId("roth"))),
            hashMapOf<String, Any?>(
                "hospitalId" to hospitalId,
                "entityType" to "ROTATION",
                "entityId" to rotId,
                "action" to PlatformAuditEventType.ROTATION_PATTERN_CREATED.name,
                "previousSummary" to "",
                "newSummary" to summary,
                "reason" to input.reason.trim().take(240).ifBlank { null },
                "actorUid" to ctx.uid,
                "actorRole" to ctx.role.name,
                "actorLabel" to cleanActor,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.commit().await()
        recordAudit(hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.ROTATION_PATTERN_CREATED, "ROTATION_PATTERN", rotId, summary)
        if (empIds.isNotEmpty()) {
            notifyTargetEmployees(hospitalId, empIds, CalendarNotificationCategory.ROTATIONAL_WEEKLY_OFF_UPDATED, "Rotational Weekly Off Added", summary)
        }
        runCatching { refreshAggregateStats(hospitalId) }
        RotationPattern(
            id = rotId,
            hospitalId = hospitalId,
            name = input.name.trim(),
            cycleType = input.cycleType.name,
            customCycleDays = input.customCycleDays,
            slotOffDaysCsv = slotCsv,
            scopeType = input.scopeType.name,
            applicableDepartmentIds = deptIds,
            applicableEmployeeIds = empIds,
            effectiveFromIso = input.effectiveFromIso.trim(),
            effectiveToIso = input.effectiveToIso.trim().ifBlank { null },
            status = CalendarEntityStatus.ACTIVE.name,
            notes = input.notes.trim(),
            createdByUid = ctx.uid,
            createdByLabel = cleanActor,
            updatedByUid = ctx.uid,
        )
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun updateRotationPattern(
        hospitalId: String,
        existing: RotationPattern,
        input: RotationPatternFormInput,
        actorLabel: String,
    ): Result<RotationPattern> = runCatching {
        val ctx = requireManager(hospitalId)
        val check = CalendarOffPolicy.validateRotationPattern(input)
        if (!check.isValid) throw IllegalArgumentException(check.error ?: "Invalid rotation pattern update.")
        val cleanActor = actorLabel.trim().ifBlank { ctx.role.name }.take(100)
        val slotCsv = input.slotOffDays.map { days -> days.distinct().joinToString(",") { it.name } }
        val summary = "${input.name.trim()} (${input.cycleType.label}) | from ${input.effectiveFromIso.trim()}"
        val batch = db.batch()
        batch.update(
            db.document(FirestorePaths.rotationPatternDoc(hospitalId, existing.id)),
            hashMapOf<String, Any?>(
                "name" to input.name.trim(),
                "cycleType" to input.cycleType.name,
                "customCycleDays" to input.customCycleDays,
                "slotOffDaysCsv" to slotCsv,
                "effectiveFromIso" to input.effectiveFromIso.trim(),
                "effectiveToIso" to input.effectiveToIso.trim().ifBlank { null },
                "notes" to input.notes.trim().take(300),
                "updatedByUid" to ctx.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.set(
            db.document(FirestorePaths.rotationPatternHistoryDoc(hospitalId, existing.id, IdGenerator.newOperationId("roth"))),
            hashMapOf<String, Any?>(
                "hospitalId" to hospitalId,
                "entityType" to "ROTATION",
                "entityId" to existing.id,
                "action" to PlatformAuditEventType.ROTATION_PATTERN_UPDATED.name,
                "previousSummary" to CalendarOffPolicy.summarizeRotation(existing),
                "newSummary" to summary,
                "reason" to input.reason.trim().take(240).ifBlank { null },
                "actorUid" to ctx.uid,
                "actorRole" to ctx.role.name,
                "actorLabel" to cleanActor,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.commit().await()
        recordAudit(hospitalId, ctx.uid, ctx.role, PlatformAuditEventType.ROTATION_PATTERN_UPDATED, "ROTATION_PATTERN", existing.id, summary)
        if (existing.applicableEmployeeIds.isNotEmpty()) {
            notifyTargetEmployees(hospitalId, existing.applicableEmployeeIds, CalendarNotificationCategory.ROTATIONAL_WEEKLY_OFF_UPDATED, "Rotational Weekly Off Updated", summary)
        }
        runCatching { refreshAggregateStats(hospitalId) }
        existing.copy(
            name = input.name.trim(),
            cycleType = input.cycleType.name,
            customCycleDays = input.customCycleDays,
            slotOffDaysCsv = slotCsv,
            effectiveFromIso = input.effectiveFromIso.trim(),
            effectiveToIso = input.effectiveToIso.trim().ifBlank { null },
            notes = input.notes.trim(),
            updatedByUid = ctx.uid,
        )
    }.onFailure { if (it is CancellationException) throw it }

    override suspend fun createWeeklyOffException(
        hospitalId: String,
        input: WeeklyOffExceptionFormInput,
        actorLabel: String,
    ): Result<WeeklyOffException> = runCatching {
        val ctx = requireManager(hospitalId)
        val empSnap = db.document(FirestorePaths.employeeDoc(hospitalId, input.employeeId)).get(Source.SERVER).await()
        if (!empSnap.exists()) throw IllegalArgumentException("Selected employee was not found in this hospital.")
        val emp = empSnap.toObject(Employee::class.java)?.copy(id = empSnap.id)
            ?: throw IllegalArgumentException("Employee record could not be read.")
        val check = CalendarOffPolicy.validateException(input, emp, hospitalId)
        if (!check.isValid) throw IllegalArgumentException(check.error ?: "Invalid weekly-off exception.")
        val cleanActor = actorLabel.trim().ifBlank { ctx.role.name }.take(100)
        val excId = IdGenerator.newOperationId("woe")
        val origDays = input.originalWeeklyOffDays.distinct().map { it.name }
        val revDays = input.revisedWeeklyOffDays.distinct().map { it.name }
        val payload = hashMapOf<String, Any?>(
            "hospitalId" to hospitalId,
            "employeeId" to emp.id,
            "employeeCode" to emp.employeeCode,
            "employeeName" to emp.fullName,
            "employeeUserId" to emp.userId,
            "departmentId" to emp.departmentId.takeIf { it.isNotBlank() },
            "originalWeeklyOffDays" to origDays,
            "revisedWeeklyOffDays" to revDays,
            "effectiveDateIso" to input.effectiveDateIso.trim(),
            "reason" to input.reason.trim().take(240),
            "approvedByUid" to ctx.uid,
            "approvedByLabel" to cleanActor,
            "createdAt" to FieldValue.serverTimestamp(),
        )
        db.document(FirestorePaths.weeklyOffExceptionDoc(hospitalId, excId)).set(payload).await()
        recordAudit(
            hospitalId,
            ctx.uid,
            ctx.role,
            PlatformAuditEventType.WEEKLY_OFF_EXCEPTION_CREATED,
            "WEEKLY_OFF_EXCEPTION",
            excId,
            "Exception for ${emp.employeeCode} on ${input.effectiveDateIso.trim()}: ${revDays.joinToString(",")}",
        )
        postNotification(
            hospitalId,
            emp.userId,
            CalendarNotificationCategory.WEEKLY_OFF_CHANGED,
            "Temporary Weekly Off Change",
            "On ${input.effectiveDateIso.trim()}, your weekly off is set to ${revDays.joinToString(", ")}. Reason: ${input.reason.trim()}",
        )
        runCatching { refreshAggregateStats(hospitalId) }
        WeeklyOffException(
            id = excId,
            hospitalId = hospitalId,
            employeeId = emp.id,
            employeeCode = emp.employeeCode,
            employeeName = emp.fullName,
            employeeUserId = emp.userId,
            departmentId = emp.departmentId,
            originalWeeklyOffDays = origDays,
            revisedWeeklyOffDays = revDays,
            effectiveDateIso = input.effectiveDateIso.trim(),
            reason = input.reason.trim(),
            approvedByUid = ctx.uid,
            approvedByLabel = cleanActor,
        )
    }.onFailure { if (it is CancellationException) throw it }
}
