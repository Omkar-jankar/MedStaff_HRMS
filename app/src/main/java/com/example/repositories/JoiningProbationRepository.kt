package com.example.repositories

import com.example.data.remote.FirestorePaths
import com.example.domain.usecase.DocumentIdCardPolicy
import com.example.domain.usecase.JoiningProbationPolicy
import com.example.models.CreateJoiningRecordInput
import com.example.models.Employee
import com.example.models.HrAccountStatus
import com.example.models.HrPermissions
import com.example.models.JoiningChecklistItem
import com.example.models.JoiningChecklistTemplate
import com.example.models.JoiningNotificationCategory
import com.example.models.JoiningProbationDashboardStats
import com.example.models.JoiningRecord
import com.example.models.JoiningStatus
import com.example.models.PlatformAuditEventType
import com.example.models.ProbationConfirmationEntry
import com.example.models.ProbationConfirmationInput
import com.example.models.ProbationExtensionEntry
import com.example.models.ProbationExtensionInput
import com.example.models.ProbationPolicy
import com.example.models.ProbationRecord
import com.example.models.ProbationReviewEntry
import com.example.models.ProbationReviewInput
import com.example.models.ProbationStatus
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

interface JoiningProbationRepository {
    suspend fun fetchCallerCanManage(hospitalId: String): Result<Boolean>
    suspend fun fetchProbationPolicy(hospitalId: String): Result<ProbationPolicy>
    suspend fun saveProbationPolicy(policy: ProbationPolicy): Result<Unit>

    fun observeChecklistTemplates(hospitalId: String): Flow<List<JoiningChecklistTemplate>>
    suspend fun initializeSuggestedChecklistTemplates(hospitalId: String): Result<Unit>
    suspend fun saveChecklistTemplate(template: JoiningChecklistTemplate): Result<Unit>
    suspend fun toggleChecklistTemplateActive(hospitalId: String, templateId: String, active: Boolean): Result<Unit>

    fun observeJoiningRecords(hospitalId: String): Flow<List<JoiningRecord>>
    fun observeChecklistItems(hospitalId: String, recordId: String): Flow<List<JoiningChecklistItem>>
    fun observeProbationRecords(hospitalId: String): Flow<List<ProbationRecord>>
    fun observeProbationReviews(hospitalId: String, employeeId: String): Flow<List<ProbationReviewEntry>>
    fun observeProbationExtensions(hospitalId: String, employeeId: String): Flow<List<ProbationExtensionEntry>>
    fun observeProbationConfirmations(hospitalId: String, employeeId: String): Flow<List<ProbationConfirmationEntry>>

    /** Non-PII hospital aggregate counts for Super Admin & dashboard cards. */
    fun observeAggregateStats(hospitalId: String): Flow<JoiningProbationDashboardStats>
    suspend fun refreshAggregateStats(hospitalId: String): Result<JoiningProbationDashboardStats>

    suspend fun createJoiningRecord(input: CreateJoiningRecordInput, actorLabel: String): Result<JoiningRecord>
    suspend fun updateJoiningRecord(
        hospitalId: String,
        recordId: String,
        existing: JoiningRecord,
        joiningDateIso: String,
        departmentId: String,
        designationId: String,
        reportingManagerId: String?,
        reportingManagerName: String?,
        probationApplicable: Boolean,
        joiningStatus: JoiningStatus,
        remarks: String?,
    ): Result<Unit>

    suspend fun updateChecklistItem(
        hospitalId: String,
        recordId: String,
        item: JoiningChecklistItem,
        completed: Boolean,
        linkedDocumentId: String?,
        linkedDocumentTitle: String?,
        remarks: String?,
    ): Result<Unit>

    suspend fun addChecklistItemToEmployee(
        hospitalId: String,
        record: JoiningRecord,
        title: String,
        required: Boolean,
        linkedDocumentCategory: String?,
    ): Result<Unit>

    suspend fun recordProbationReview(
        hospitalId: String,
        record: ProbationRecord,
        input: ProbationReviewInput,
        actorLabel: String,
    ): Result<Unit>

    suspend fun extendProbation(
        hospitalId: String,
        record: ProbationRecord,
        input: ProbationExtensionInput,
        actorLabel: String,
    ): Result<Unit>

    suspend fun confirmEmployee(
        hospitalId: String,
        record: ProbationRecord,
        input: ProbationConfirmationInput,
        actorLabel: String,
    ): Result<Unit>
}

class FirebaseJoiningProbationRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
) : JoiningProbationRepository {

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
            HrPermissions(employeeProfileMgmt = true, reportsView = true)
        } else HrPermissions()
        return CallerCtx(uid, role, hospitalId, role == UserRole.HOSPITAL_ADMIN, adminPerms)
    }

    private suspend fun requireManager(targetHospitalId: String): CallerCtx {
        val ctx = fetchCaller(targetHospitalId)
        if (!JoiningProbationPolicy.canManageJoiningProbation(
                callerRole = ctx.role,
                callerHospitalId = ctx.hospitalId,
                targetHospitalId = targetHospitalId,
                hrPermissions = ctx.hrPermissions,
                hrAccountActive = ctx.hrActive,
            )
        ) {
            throw SecurityException("You do not have permission to manage joining and probation in this hospital.")
        }
        return ctx
    }

    private suspend fun requireHospitalAdmin(targetHospitalId: String): CallerCtx {
        val ctx = fetchCaller(targetHospitalId)
        if (!JoiningProbationPolicy.canConfigureProbationPolicy(ctx.role, ctx.hospitalId, targetHospitalId)) {
            throw SecurityException("Only the Hospital Admin can configure probation policies.")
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
        val cleanSummary = DocumentIdCardPolicy.sanitizeForAudit("[$actorRole] $summary")
        val payload = hashMapOf<String, Any>(
            "hospitalId" to hospitalId,
            "actorUid" to actorUid,
            "action" to event.name,
            "entityType" to entityType.take(40),
            "entityId" to entityId.take(128),
            "summary" to cleanSummary,
            "clientOperationId" to IdGenerator.newOperationId("jp_audit"),
            "createdAt" to FieldValue.serverTimestamp(),
        )
        runCatching {
            db.document("${FirestorePaths.auditLogs(hospitalId)}/$logId").set(payload).await()
        }
    }

    /**
     * Logs an in-app notification record into the existing hospital notifications collection.
     * Scheduled remote FCM pushes are NOT configured on the Spark Free Plan.
     */
    private suspend fun postInAppNotification(
        hospitalId: String,
        targetUserId: String,
        category: JoiningNotificationCategory,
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
        JoiningProbationPolicy.canManageJoiningProbation(
            callerRole = ctx.role,
            callerHospitalId = ctx.hospitalId,
            targetHospitalId = hospitalId,
            hrPermissions = ctx.hrPermissions,
            hrAccountActive = ctx.hrActive,
        )
    }

    override suspend fun fetchProbationPolicy(hospitalId: String): Result<ProbationPolicy> = runCatching {
        val doc = db.document(FirestorePaths.probationPolicyDoc(hospitalId)).get().await()
        if (doc.exists()) {
            doc.toObject(ProbationPolicy::class.java)?.copy(id = doc.id)
                ?: ProbationPolicy(id = "default", hospitalId = hospitalId)
        } else {
            ProbationPolicy(id = "default", hospitalId = hospitalId)
        }
    }

    override suspend fun saveProbationPolicy(policy: ProbationPolicy): Result<Unit> = runCatching {
        val ctx = requireHospitalAdmin(policy.hospitalId)
        val validation = JoiningProbationPolicy.validateProbationPolicy(policy)
        require(validation.isValid) { validation.error ?: "Invalid probation policy." }
        val docRef = db.document(FirestorePaths.probationPolicyDoc(policy.hospitalId))
        val existing = docRef.get(Source.SERVER).await()
        if (existing.exists()) {
            docRef.update(
                mapOf(
                    "probationApplicable" to policy.probationApplicable,
                    "defaultDurationMonths" to policy.defaultDurationMonths,
                    "maxExtensionMonths" to policy.maxExtensionMonths,
                    "maxExtensionCount" to policy.maxExtensionCount,
                    "reminderDaysBeforeConfirmation" to policy.reminderDaysBeforeConfirmation,
                    "reviewRequiredBeforeConfirmation" to policy.reviewRequiredBeforeConfirmation,
                    "updatedByUid" to ctx.uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        } else {
            docRef.set(
                hashMapOf<String, Any>(
                    "hospitalId" to policy.hospitalId,
                    "probationApplicable" to policy.probationApplicable,
                    "defaultDurationMonths" to policy.defaultDurationMonths,
                    "maxExtensionMonths" to policy.maxExtensionMonths,
                    "maxExtensionCount" to policy.maxExtensionCount,
                    "reminderDaysBeforeConfirmation" to policy.reminderDaysBeforeConfirmation,
                    "reviewRequiredBeforeConfirmation" to policy.reviewRequiredBeforeConfirmation,
                    "updatedByUid" to ctx.uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        }
        recordAudit(
            policy.hospitalId,
            ctx.uid,
            ctx.role,
            PlatformAuditEventType.JOINING_RECORD_UPDATED,
            "PROBATION_POLICY",
            "default",
            "Updated probation policy: ${policy.defaultDurationMonths}m default, max ${policy.maxExtensionCount} ext / ${policy.maxExtensionMonths}m.",
        )
    }

    override fun observeChecklistTemplates(hospitalId: String): Flow<List<JoiningChecklistTemplate>> =
        db.collection(FirestorePaths.joiningChecklistTemplates(hospitalId))
            .orderBy("sortOrder", Query.Direction.ASCENDING)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(JoiningChecklistTemplate::class.java)?.copy(id = it.id) } }
            .catch { emit(emptyList()) }

    override suspend fun initializeSuggestedChecklistTemplates(hospitalId: String): Result<Unit> = runCatching {
        val ctx = requireManager(hospitalId)
        val batch = db.batch()
        JoiningProbationPolicy.suggestedChecklistTemplates(hospitalId).forEach { tmpl ->
            val ref = db.document(FirestorePaths.joiningChecklistTemplateDoc(hospitalId, tmpl.id))
            val data = hashMapOf<String, Any?>(
                "hospitalId" to hospitalId,
                "title" to tmpl.title,
                "description" to tmpl.description,
                "required" to tmpl.required,
                "linkedDocumentCategory" to tmpl.linkedDocumentCategory,
                "sortOrder" to tmpl.sortOrder,
                "active" to true,
                "createdByUid" to ctx.uid,
                "updatedByUid" to ctx.uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            batch.set(ref, data)
        }
        batch.commit().await()
        recordAudit(
            hospitalId,
            ctx.uid,
            ctx.role,
            PlatformAuditEventType.JOINING_CHECKLIST_UPDATED,
            "CHECKLIST_TEMPLATE",
            hospitalId,
            "Initialized configurable hospital joining checklist templates.",
        )
    }

    override suspend fun saveChecklistTemplate(template: JoiningChecklistTemplate): Result<Unit> = runCatching {
        val ctx = requireManager(template.hospitalId)
        require(template.title.trim().length in 2..120) { "Template title must be 2–120 characters." }
        val isNew = template.id.isBlank()
        val id = if (isNew) IdGenerator.newOperationId("jct") else template.id
        val ref = db.document(FirestorePaths.joiningChecklistTemplateDoc(template.hospitalId, id))
        if (isNew) {
            ref.set(
                hashMapOf<String, Any?>(
                    "hospitalId" to template.hospitalId,
                    "title" to template.title.trim(),
                    "description" to template.description.trim().take(240),
                    "required" to template.required,
                    "linkedDocumentCategory" to template.linkedDocumentCategory?.takeIf { it.isNotBlank() },
                    "sortOrder" to template.sortOrder.coerceIn(0, 999),
                    "active" to true,
                    "createdByUid" to ctx.uid,
                    "updatedByUid" to ctx.uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        } else {
            ref.update(
                mapOf(
                    "title" to template.title.trim(),
                    "description" to template.description.trim().take(240),
                    "required" to template.required,
                    "linkedDocumentCategory" to template.linkedDocumentCategory?.takeIf { it.isNotBlank() },
                    "sortOrder" to template.sortOrder.coerceIn(0, 999),
                    "updatedByUid" to ctx.uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        }
        recordAudit(
            template.hospitalId,
            ctx.uid,
            ctx.role,
            PlatformAuditEventType.JOINING_CHECKLIST_UPDATED,
            "CHECKLIST_TEMPLATE",
            id,
            "Saved joining checklist template '${template.title.trim()}'.",
        )
    }

    override suspend fun toggleChecklistTemplateActive(hospitalId: String, templateId: String, active: Boolean): Result<Unit> = runCatching {
        val ctx = requireManager(hospitalId)
        db.document(FirestorePaths.joiningChecklistTemplateDoc(hospitalId, templateId)).update(
            mapOf(
                "active" to active,
                "updatedByUid" to ctx.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        recordAudit(
            hospitalId,
            ctx.uid,
            ctx.role,
            PlatformAuditEventType.JOINING_CHECKLIST_UPDATED,
            "CHECKLIST_TEMPLATE",
            templateId,
            "Checklist template ${if (active) "activated" else "deactivated"}.",
        )
    }

    override fun observeJoiningRecords(hospitalId: String): Flow<List<JoiningRecord>> =
        db.collection(FirestorePaths.joiningRecords(hospitalId))
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(JoiningRecord::class.java)?.copy(id = it.id) } }
            .catch { emit(emptyList()) }

    override fun observeChecklistItems(hospitalId: String, recordId: String): Flow<List<JoiningChecklistItem>> =
        db.collection(FirestorePaths.joiningChecklistItems(hospitalId, recordId))
            .orderBy("sortOrder", Query.Direction.ASCENDING)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(JoiningChecklistItem::class.java)?.copy(id = it.id) } }
            .catch { emit(emptyList()) }

    override fun observeProbationRecords(hospitalId: String): Flow<List<ProbationRecord>> =
        db.collection(FirestorePaths.probationRecords(hospitalId))
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(ProbationRecord::class.java)?.copy(id = it.id) } }
            .catch { emit(emptyList()) }

    override fun observeProbationReviews(hospitalId: String, employeeId: String): Flow<List<ProbationReviewEntry>> =
        db.collection(FirestorePaths.probationReviews(hospitalId, employeeId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(ProbationReviewEntry::class.java)?.copy(id = it.id) } }
            .catch { emit(emptyList()) }

    override fun observeProbationExtensions(hospitalId: String, employeeId: String): Flow<List<ProbationExtensionEntry>> =
        db.collection(FirestorePaths.probationExtensions(hospitalId, employeeId))
            .orderBy("extensionNumber", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(ProbationExtensionEntry::class.java)?.copy(id = it.id) } }
            .catch { emit(emptyList()) }

    override fun observeProbationConfirmations(hospitalId: String, employeeId: String): Flow<List<ProbationConfirmationEntry>> =
        db.collection(FirestorePaths.probationConfirmations(hospitalId, employeeId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(ProbationConfirmationEntry::class.java)?.copy(id = it.id) } }
            .catch { emit(emptyList()) }

    override fun observeAggregateStats(hospitalId: String): Flow<JoiningProbationDashboardStats> =
        db.document(FirestorePaths.joiningProbationStatsDoc(hospitalId))
            .snapshots()
            .map { snap ->
                snap.toObject(JoiningProbationDashboardStats::class.java) ?: JoiningProbationDashboardStats()
            }
            .catch { emit(JoiningProbationDashboardStats()) }

    override suspend fun refreshAggregateStats(hospitalId: String): Result<JoiningProbationDashboardStats> = runCatching {
        val joiningSnap = db.collection(FirestorePaths.joiningRecords(hospitalId)).get(Source.SERVER).await()
        val probSnap = db.collection(FirestorePaths.probationRecords(hospitalId)).get(Source.SERVER).await()
        val joinings = joiningSnap.documents.mapNotNull { it.toObject(JoiningRecord::class.java)?.copy(id = it.id) }
        val probs = probSnap.documents.mapNotNull { it.toObject(ProbationRecord::class.java)?.copy(id = it.id) }
        val stats = JoiningProbationPolicy.computeDashboardStats(joinings, probs, todayIso())
        runCatching {
            db.document(FirestorePaths.joiningProbationStatsDoc(hospitalId)).set(
                hashMapOf<String, Any>(
                    "totalNewJoinings" to stats.totalNewJoinings,
                    "joiningChecklistPending" to stats.joiningChecklistPending,
                    "employeesOnProbation" to stats.employeesOnProbation,
                    "confirmationDue" to stats.confirmationDue,
                    "probationExtended" to stats.probationExtended,
                    "confirmedEmployees" to stats.confirmedEmployees,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        }
        stats
    }

    override suspend fun createJoiningRecord(
        input: CreateJoiningRecordInput,
        actorLabel: String,
    ): Result<JoiningRecord> = runCatching {
        val emp: Employee = input.employee
        val hospitalId = emp.hospitalId
        val ctx = requireManager(hospitalId)
        require(JoiningProbationPolicy.isValidIsoDate(input.joiningDateIso)) {
            "Enter a valid joining date (YYYY-MM-DD)."
        }

        // Canonical doc ID = employeeId to prevent duplicate joining records for an employee
        val joiningRef = db.document(FirestorePaths.joiningRecordDoc(hospitalId, emp.id))
        val existingJoining = joiningRef.get(Source.SERVER).await()
        if (existingJoining.exists()) {
            throw IllegalStateException("Joining record already exists for ${emp.employeeCode}.")
        }

        // Fetch active checklist templates (fallback to empty if not configured yet — never hardcode completion!)
        val tmplSnap = db.collection(FirestorePaths.joiningChecklistTemplates(hospitalId))
            .whereEqualTo("active", true)
            .get(Source.SERVER)
            .await()
        val activeTemplates = tmplSnap.documents
            .mapNotNull { it.toObject(JoiningChecklistTemplate::class.java)?.copy(id = it.id) }
            .sortedBy { it.sortOrder }

        val policy = fetchProbationPolicy(hospitalId).getOrDefault(ProbationPolicy(hospitalId = hospitalId))
        val durationMonths = (input.probationDurationMonths ?: policy.defaultDurationMonths).coerceIn(1, 36)
        val expectedConfirmIso = if (input.probationApplicable) {
            JoiningProbationPolicy.addMonthsIso(input.joiningDateIso, durationMonths)
                ?: throw IllegalArgumentException("Could not compute expected confirmation date.")
        } else ""

        val batch = db.batch()
        val joiningData = hashMapOf<String, Any?>(
            "hospitalId" to hospitalId,
            "employeeId" to emp.id,
            "employeeCode" to emp.employeeCode,
            "employeeName" to emp.fullName,
            "joiningDateIso" to input.joiningDateIso.trim(),
            "departmentId" to input.departmentId,
            "designationId" to input.designationId,
            "employmentType" to input.employmentType.name,
            "reportingManagerId" to input.reportingManagerId.trim().takeIf { it.isNotEmpty() },
            "reportingManagerName" to input.reportingManagerName.trim().takeIf { it.isNotEmpty() },
            "probationApplicable" to input.probationApplicable,
            "joiningStatus" to input.joiningStatus.name,
            "joiningRemarks" to input.joiningRemarks.trim().takeIf { it.isNotEmpty() },
            "checklistTotalCount" to activeTemplates.size,
            "checklistCompletedCount" to 0,
            "createdByUid" to ctx.uid,
            "updatedByUid" to ctx.uid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        batch.set(joiningRef, joiningData)

        activeTemplates.forEach { tmpl ->
            val itemRef = db.document(FirestorePaths.joiningChecklistItemDoc(hospitalId, emp.id, tmpl.id))
            batch.set(
                itemRef,
                hashMapOf<String, Any?>(
                    "hospitalId" to hospitalId,
                    "joiningRecordId" to emp.id,
                    "employeeId" to emp.id,
                    "templateId" to tmpl.id,
                    "title" to tmpl.title,
                    "required" to tmpl.required,
                    "completed" to false,
                    "linkedDocumentCategory" to tmpl.linkedDocumentCategory,
                    "linkedDocumentId" to null,
                    "linkedDocumentTitle" to null,
                    "remarks" to null,
                    "completedByUid" to null,
                    "completedAtIso" to null,
                    "sortOrder" to tmpl.sortOrder,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
        }

        // Create companion probation record (idempotent per employeeId)
        val probRef = db.document(FirestorePaths.probationRecordDoc(hospitalId, emp.id))
        val probStatus = if (input.probationApplicable) ProbationStatus.IN_PROGRESS else ProbationStatus.NOT_APPLICABLE
        batch.set(
            probRef,
            hashMapOf<String, Any?>(
                "hospitalId" to hospitalId,
                "employeeId" to emp.id,
                "employeeCode" to emp.employeeCode,
                "employeeName" to emp.fullName,
                "departmentId" to input.departmentId,
                "designationId" to input.designationId,
                "employmentType" to input.employmentType.name,
                "probationStartDateIso" to input.joiningDateIso.trim(),
                "originalDurationMonths" to if (input.probationApplicable) durationMonths else 0,
                "expectedConfirmationDateIso" to expectedConfirmIso,
                "currentExpectedConfirmationDateIso" to expectedConfirmIso,
                "status" to probStatus.name,
                "extensionCount" to 0,
                "currentExtensionMonths" to 0,
                "totalExtensionMonths" to 0,
                "lastReviewDateIso" to null,
                "nextReviewDateIso" to null,
                "finalConfirmationDateIso" to null,
                "confirmationLetterDocumentId" to null,
                "confirmationLetterTitle" to null,
                "remarks" to input.joiningRemarks.trim().takeIf { it.isNotEmpty() },
                "createdByUid" to ctx.uid,
                "updatedByUid" to ctx.uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )

        batch.commit().await()
        recordAudit(
            hospitalId,
            ctx.uid,
            ctx.role,
            PlatformAuditEventType.JOINING_RECORD_CREATED,
            "JOINING_RECORD",
            emp.id,
            "Created joining record for ${emp.employeeCode} (probation=${input.probationApplicable}).",
        )
        if (input.probationApplicable) {
            recordAudit(
                hospitalId,
                ctx.uid,
                ctx.role,
                PlatformAuditEventType.PROBATION_STARTED,
                "PROBATION_RECORD",
                emp.id,
                "Started ${durationMonths}m probation for ${emp.employeeCode}; expected confirmation $expectedConfirmIso.",
            )
        }
        if (activeTemplates.isNotEmpty()) {
            postInAppNotification(
                hospitalId,
                ctx.uid,
                JoiningNotificationCategory.JOINING_CHECKLIST_PENDING,
                "Joining Checklist Pending",
                "${emp.fullName} (${emp.employeeCode}) has ${activeTemplates.size} pending checklist items.",
            )
        }
        refreshAggregateStats(hospitalId)
        JoiningRecord(
            id = emp.id,
            hospitalId = hospitalId,
            employeeId = emp.id,
            employeeCode = emp.employeeCode,
            employeeName = emp.fullName,
            joiningDateIso = input.joiningDateIso.trim(),
            departmentId = input.departmentId,
            designationId = input.designationId,
            employmentType = input.employmentType.name,
            reportingManagerId = input.reportingManagerId.trim().takeIf { it.isNotEmpty() },
            reportingManagerName = input.reportingManagerName.trim().takeIf { it.isNotEmpty() },
            probationApplicable = input.probationApplicable,
            joiningStatus = input.joiningStatus.name,
            joiningRemarks = input.joiningRemarks.trim().takeIf { it.isNotEmpty() },
            checklistTotalCount = activeTemplates.size,
            checklistCompletedCount = 0,
            createdByUid = ctx.uid,
            updatedByUid = ctx.uid,
        )
    }

    override suspend fun updateJoiningRecord(
        hospitalId: String,
        recordId: String,
        existing: JoiningRecord,
        joiningDateIso: String,
        departmentId: String,
        designationId: String,
        reportingManagerId: String?,
        reportingManagerName: String?,
        probationApplicable: Boolean,
        joiningStatus: JoiningStatus,
        remarks: String?,
    ): Result<Unit> = runCatching {
        val ctx = requireManager(hospitalId)
        require(JoiningProbationPolicy.isValidIsoDate(joiningDateIso)) { "Enter a valid joining date (YYYY-MM-DD)." }
        db.document(FirestorePaths.joiningRecordDoc(hospitalId, recordId)).update(
            mapOf(
                "joiningDateIso" to joiningDateIso.trim(),
                "departmentId" to departmentId,
                "designationId" to designationId,
                "reportingManagerId" to reportingManagerId?.trim()?.takeIf { it.isNotEmpty() },
                "reportingManagerName" to reportingManagerName?.trim()?.takeIf { it.isNotEmpty() },
                "probationApplicable" to probationApplicable,
                "joiningStatus" to joiningStatus.name,
                "joiningRemarks" to remarks?.trim()?.takeIf { it.isNotEmpty() },
                "updatedByUid" to ctx.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        recordAudit(
            hospitalId,
            ctx.uid,
            ctx.role,
            PlatformAuditEventType.JOINING_RECORD_UPDATED,
            "JOINING_RECORD",
            recordId,
            "Updated joining record for ${existing.employeeCode} (status=${joiningStatus.name}).",
        )
        refreshAggregateStats(hospitalId)
    }

    override suspend fun updateChecklistItem(
        hospitalId: String,
        recordId: String,
        item: JoiningChecklistItem,
        completed: Boolean,
        linkedDocumentId: String?,
        linkedDocumentTitle: String?,
        remarks: String?,
    ): Result<Unit> = runCatching {
        val ctx = requireManager(hospitalId)
        val itemRef = db.document(FirestorePaths.joiningChecklistItemDoc(hospitalId, recordId, item.id))
        val parentRef = db.document(FirestorePaths.joiningRecordDoc(hospitalId, recordId))
        val nowIso = todayIso()
        itemRef.update(
            mapOf(
                "completed" to completed,
                "linkedDocumentId" to linkedDocumentId?.trim()?.takeIf { it.isNotEmpty() },
                "linkedDocumentTitle" to linkedDocumentTitle?.trim()?.takeIf { it.isNotEmpty() },
                "remarks" to remarks?.trim()?.takeIf { it.isNotEmpty() },
                "completedByUid" to if (completed) ctx.uid else null,
                "completedAtIso" to if (completed) nowIso else null,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()

        // Recount accurately from server to guarantee cached dashboard counts match
        val allItems = db.collection(FirestorePaths.joiningChecklistItems(hospitalId, recordId))
            .get(Source.SERVER)
            .await()
        val total = allItems.size()
        val done = allItems.documents.count { it.getBoolean("completed") == true }
        parentRef.update(
            mapOf(
                "checklistTotalCount" to total,
                "checklistCompletedCount" to done,
                "updatedByUid" to ctx.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()

        recordAudit(
            hospitalId,
            ctx.uid,
            ctx.role,
            PlatformAuditEventType.JOINING_CHECKLIST_UPDATED,
            "JOINING_CHECKLIST_ITEM",
            item.id,
            "Checklist '${item.title}' marked ${if (completed) "COMPLETED" else "PENDING"} ($done/$total).",
        )
        refreshAggregateStats(hospitalId)
    }

    override suspend fun addChecklistItemToEmployee(
        hospitalId: String,
        record: JoiningRecord,
        title: String,
        required: Boolean,
        linkedDocumentCategory: String?,
    ): Result<Unit> = runCatching {
        val ctx = requireManager(hospitalId)
        require(title.trim().length in 2..120) { "Checklist item title must be 2–120 characters." }
        val itemId = IdGenerator.newOperationId("jci")
        val itemRef = db.document(FirestorePaths.joiningChecklistItemDoc(hospitalId, record.id, itemId))
        itemRef.set(
            hashMapOf<String, Any?>(
                "hospitalId" to hospitalId,
                "joiningRecordId" to record.id,
                "employeeId" to record.employeeId,
                "templateId" to null,
                "title" to title.trim(),
                "required" to required,
                "completed" to false,
                "linkedDocumentCategory" to linkedDocumentCategory?.takeIf { it.isNotBlank() },
                "linkedDocumentId" to null,
                "linkedDocumentTitle" to null,
                "remarks" to null,
                "completedByUid" to null,
                "completedAtIso" to null,
                "sortOrder" to record.checklistTotalCount + 1,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        val allItems = db.collection(FirestorePaths.joiningChecklistItems(hospitalId, record.id)).get(Source.SERVER).await()
        val total = allItems.size()
        val done = allItems.documents.count { it.getBoolean("completed") == true }
        db.document(FirestorePaths.joiningRecordDoc(hospitalId, record.id)).update(
            mapOf(
                "checklistTotalCount" to total,
                "checklistCompletedCount" to done,
                "updatedByUid" to ctx.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        recordAudit(
            hospitalId,
            ctx.uid,
            ctx.role,
            PlatformAuditEventType.JOINING_CHECKLIST_UPDATED,
            "JOINING_CHECKLIST_ITEM",
            itemId,
            "Added custom checklist item '${title.trim()}' for ${record.employeeCode}.",
        )
        refreshAggregateStats(hospitalId)
    }

    override suspend fun recordProbationReview(
        hospitalId: String,
        record: ProbationRecord,
        input: ProbationReviewInput,
        actorLabel: String,
    ): Result<Unit> = runCatching {
        val ctx = requireManager(hospitalId)
        val validation = JoiningProbationPolicy.validateProbationReview(record, input)
        require(validation.isValid) { validation.error ?: "Invalid review input." }

        val reviewId = IdGenerator.newOperationId("prv")
        val reviewRef = db.document("${FirestorePaths.probationReviews(hospitalId, record.employeeId)}/$reviewId")
        val probRef = db.document(FirestorePaths.probationRecordDoc(hospitalId, record.employeeId))
        val batch = db.batch()
        batch.set(
            reviewRef,
            hashMapOf<String, Any?>(
                "hospitalId" to hospitalId,
                "employeeId" to record.employeeId,
                "reviewDateIso" to input.reviewDateIso.trim(),
                "outcome" to input.outcome.name,
                "remarks" to input.remarks.trim(),
                "nextReviewDateIso" to input.nextReviewDateIso.trim().takeIf { it.isNotEmpty() },
                "reviewerUid" to ctx.uid,
                "reviewerRole" to ctx.role.name,
                "reviewerLabel" to actorLabel.ifBlank { ctx.role.name }.take(80),
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.update(
            probRef,
            mapOf(
                "lastReviewDateIso" to input.reviewDateIso.trim(),
                "nextReviewDateIso" to input.nextReviewDateIso.trim().takeIf { it.isNotEmpty() },
                "remarks" to input.remarks.trim(),
                "updatedByUid" to ctx.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.commit().await()
        recordAudit(
            hospitalId,
            ctx.uid,
            ctx.role,
            PlatformAuditEventType.PROBATION_REVIEWED,
            "PROBATION_RECORD",
            record.employeeId,
            "Recorded probation review (${input.outcome.name}) for ${record.employeeCode}.",
        )
        postInAppNotification(
            hospitalId,
            ctx.uid,
            JoiningNotificationCategory.PROBATION_REVIEW_UPCOMING,
            "Probation Review Recorded",
            "${record.employeeName} (${record.employeeCode}): ${input.outcome.label}.",
        )
        refreshAggregateStats(hospitalId)
    }

    override suspend fun extendProbation(
        hospitalId: String,
        record: ProbationRecord,
        input: ProbationExtensionInput,
        actorLabel: String,
    ): Result<Unit> = runCatching {
        val ctx = requireManager(hospitalId)
        val policy = fetchProbationPolicy(hospitalId).getOrDefault(ProbationPolicy(hospitalId = hospitalId))
        val validation = JoiningProbationPolicy.validateProbationExtension(record, policy, input)
        require(validation.isValid) { validation.error ?: "Extension violates hospital probation policy." }

        val newExpectedIso = JoiningProbationPolicy.computeNewExpectedConfirmationAfterExtension(
            record = record,
            extensionStartDateIso = input.extensionStartDateIso,
            extensionMonths = input.extensionDurationMonths,
        ) ?: throw IllegalArgumentException("Could not compute new expected confirmation date.")

        val extNumber = record.extensionCount + 1
        val extId = IdGenerator.newOperationId("pext")
        val extRef = db.document("${FirestorePaths.probationExtensions(hospitalId, record.employeeId)}/$extId")
        val probRef = db.document(FirestorePaths.probationRecordDoc(hospitalId, record.employeeId))

        // Immutable extension history + update mutable current fields only (original dates untouched!)
        val batch = db.batch()
        batch.set(
            extRef,
            hashMapOf<String, Any?>(
                "hospitalId" to hospitalId,
                "employeeId" to record.employeeId,
                "extensionNumber" to extNumber,
                "extensionDurationMonths" to input.extensionDurationMonths,
                "extensionStartDateIso" to input.extensionStartDateIso.trim(),
                "previousExpectedConfirmationDateIso" to record.currentExpectedConfirmationDateIso,
                "newExpectedConfirmationDateIso" to newExpectedIso,
                "reason" to input.reason.trim(),
                "reviewerRemarks" to input.reviewerRemarks.trim().takeIf { it.isNotEmpty() },
                "approvedByUid" to ctx.uid,
                "approvedByLabel" to actorLabel.ifBlank { ctx.role.name }.take(80),
                "approvalDateIso" to input.approvalDateIso.trim(),
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.update(
            probRef,
            mapOf(
                "status" to ProbationStatus.EXTENDED.name,
                "currentExpectedConfirmationDateIso" to newExpectedIso,
                "extensionCount" to extNumber,
                "currentExtensionMonths" to input.extensionDurationMonths,
                "totalExtensionMonths" to (record.totalExtensionMonths + input.extensionDurationMonths),
                "remarks" to input.reason.trim(),
                "updatedByUid" to ctx.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.commit().await()
        recordAudit(
            hospitalId,
            ctx.uid,
            ctx.role,
            PlatformAuditEventType.PROBATION_EXTENDED,
            "PROBATION_RECORD",
            record.employeeId,
            "Extended probation (#$extNumber) by ${input.extensionDurationMonths}m for ${record.employeeCode} until $newExpectedIso.",
        )
        postInAppNotification(
            hospitalId,
            ctx.uid,
            JoiningNotificationCategory.PROBATION_EXTENDED,
            "Probation Extended",
            "${record.employeeName} (${record.employeeCode}) probation extended by ${input.extensionDurationMonths}m until $newExpectedIso.",
        )
        refreshAggregateStats(hospitalId)
    }

    override suspend fun confirmEmployee(
        hospitalId: String,
        record: ProbationRecord,
        input: ProbationConfirmationInput,
        actorLabel: String,
    ): Result<Unit> = runCatching {
        val ctx = requireManager(hospitalId)
        val policy = fetchProbationPolicy(hospitalId).getOrDefault(ProbationPolicy(hospitalId = hospitalId))
        val reviewsSnap = db.collection(FirestorePaths.probationReviews(hospitalId, record.employeeId))
            .limit(1)
            .get(Source.SERVER)
            .await()
        val hasReview = !reviewsSnap.isEmpty
        val validation = JoiningProbationPolicy.validateConfirmation(record, policy, input, hasReview)
        require(validation.isValid) { validation.error ?: "Confirmation validation failed." }

        // Double-check live status from server to prevent accidental duplicate confirmation
        val probRef = db.document(FirestorePaths.probationRecordDoc(hospitalId, record.employeeId))
        val liveProb = probRef.get(Source.SERVER).await()
        if (ProbationStatus.fromRaw(liveProb.getString("status")) == ProbationStatus.CONFIRMED) {
            throw IllegalStateException("Employee is already confirmed. Duplicate confirmation is blocked.")
        }

        val confId = IdGenerator.newOperationId("pconf")
        val confRef = db.document("${FirestorePaths.probationConfirmations(hospitalId, record.employeeId)}/$confId")
        val batch = db.batch()
        batch.set(
            confRef,
            hashMapOf<String, Any?>(
                "hospitalId" to hospitalId,
                "employeeId" to record.employeeId,
                "confirmationDateIso" to input.confirmationDateIso.trim(),
                "remarks" to input.remarks.trim(),
                "confirmationLetterDocumentId" to input.confirmationLetterDocumentId.trim().takeIf { it.isNotEmpty() },
                "confirmationLetterTitle" to input.confirmationLetterTitle.trim().takeIf { it.isNotEmpty() },
                "confirmedByUid" to ctx.uid,
                "confirmedByRole" to ctx.role.name,
                "confirmedByLabel" to actorLabel.ifBlank { ctx.role.name }.take(80),
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.update(
            probRef,
            mapOf(
                "status" to ProbationStatus.CONFIRMED.name,
                "finalConfirmationDateIso" to input.confirmationDateIso.trim(),
                "confirmationLetterDocumentId" to input.confirmationLetterDocumentId.trim().takeIf { it.isNotEmpty() },
                "confirmationLetterTitle" to input.confirmationLetterTitle.trim().takeIf { it.isNotEmpty() },
                "remarks" to input.remarks.trim(),
                "updatedByUid" to ctx.uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.commit().await()
        recordAudit(
            hospitalId,
            ctx.uid,
            ctx.role,
            PlatformAuditEventType.EMPLOYEE_CONFIRMED,
            "PROBATION_RECORD",
            record.employeeId,
            "Confirmed ${record.employeeCode} effective ${input.confirmationDateIso.trim()}.",
        )
        postInAppNotification(
            hospitalId,
            ctx.uid,
            JoiningNotificationCategory.EMPLOYEE_CONFIRMED,
            "Employee Confirmed",
            "${record.employeeName} (${record.employeeCode}) confirmed effective ${input.confirmationDateIso.trim()}.",
        )
        refreshAggregateStats(hospitalId)
    }
}
