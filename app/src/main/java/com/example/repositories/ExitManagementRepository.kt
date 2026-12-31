package com.example.repositories

import com.example.data.remote.FirestorePaths
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.domain.usecase.ExitCalculationEngine
import com.example.models.AssetReturnRecord
import com.example.models.AssetReturnStatus
import com.example.models.ClearanceStatus
import com.example.models.Employee
import com.example.models.EmployeeExitRecord
import com.example.models.EmploymentStatus
import com.example.models.ExitApprovalMode
import com.example.models.ExitAuditEntry
import com.example.models.ExitAuditEvent
import com.example.models.ExitClearanceItem
import com.example.models.ExitConstants
import com.example.models.ExitDocumentRecord
import com.example.models.ExitDocumentType
import com.example.models.ExitInterviewConfig
import com.example.models.ExitInterviewResponse
import com.example.models.ExitPolicyFormInput
import com.example.models.FinalSettlementRecord
import com.example.models.FinalSettlementStatus
import com.example.models.HandoverTask
import com.example.models.HandoverTaskStatus
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import com.example.models.NoticePeriodRecord
import com.example.models.NoticePeriodStatus
import com.example.models.NoticePeriodUnit
import com.example.models.NotificationCategory
import com.example.models.ResignationApplication
import com.example.models.ResignationPolicy
import com.example.models.ResignationStatus
import com.example.models.ResignationSubmitInput
import com.example.models.SettlementLineItem
import com.example.models.UserRole
import com.example.utils.IdGenerator
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class ExitCallerAccess(
    val uid: String,
    val role: UserRole,
    val hospitalId: String,
    val hrPermissions: HrPermissions = HrPermissions(),
    val hrAccountActive: Boolean = false,
) {
    val isAdmin: Boolean get() = role == UserRole.HOSPITAL_ADMIN
    fun hasHrPerm(key: HrPermissionKey): Boolean =
        role == UserRole.HR_MANAGER && hrAccountActive && hrPermissions.hasPermission(key)
    fun canManage(key: HrPermissionKey): Boolean = isAdmin || hasHrPerm(key)
    val canAccessAnyAdminExit: Boolean
        get() = isAdmin || (role == UserRole.HR_MANAGER && hrAccountActive && (
            hrPermissions.resignationPolicyMgmt || hrPermissions.resignationReviewMgmt ||
                hrPermissions.resignationApprovalMgmt || hrPermissions.noticePeriodMgmt ||
                hrPermissions.handoverMgmt || hrPermissions.assetReturnMgmt ||
                hrPermissions.exitInterviewMgmt || hrPermissions.exitClearanceMgmt ||
                hrPermissions.finalSettlementMgmt || hrPermissions.exitDocumentMgmt ||
                hrPermissions.exitReportView
            ))
}

interface ExitManagementRepository {
    fun observePolicies(hospitalId: String): Flow<List<ResignationPolicy>>
    fun observeAllApplications(hospitalId: String): Flow<List<ResignationApplication>>
    fun observeMyApplications(hospitalId: String, userId: String): Flow<List<ResignationApplication>>
    fun observeAllExits(hospitalId: String): Flow<List<EmployeeExitRecord>>
    fun observeMyExits(hospitalId: String, userId: String): Flow<List<EmployeeExitRecord>>
    fun observeAllNoticePeriods(hospitalId: String): Flow<List<NoticePeriodRecord>>
    fun observeMyNoticePeriods(hospitalId: String, userId: String): Flow<List<NoticePeriodRecord>>
    fun observeAllHandovers(hospitalId: String): Flow<List<HandoverTask>>
    fun observeMyHandovers(hospitalId: String, userId: String): Flow<List<HandoverTask>>
    fun observeAllAssets(hospitalId: String): Flow<List<AssetReturnRecord>>
    fun observeMyAssets(hospitalId: String, userId: String): Flow<List<AssetReturnRecord>>
    fun observeInterviewConfig(hospitalId: String): Flow<ExitInterviewConfig?>
    fun observeAllInterviews(hospitalId: String): Flow<List<ExitInterviewResponse>>
    fun observeMyInterviews(hospitalId: String, userId: String): Flow<List<ExitInterviewResponse>>
    fun observeAllClearances(hospitalId: String): Flow<List<ExitClearanceItem>>
    fun observeMyClearances(hospitalId: String, userId: String): Flow<List<ExitClearanceItem>>
    fun observeAllSettlements(hospitalId: String): Flow<List<FinalSettlementRecord>>
    fun observeMySettlements(hospitalId: String, userId: String): Flow<List<FinalSettlementRecord>>
    fun observeAllDocuments(hospitalId: String): Flow<List<ExitDocumentRecord>>
    fun observeMyDocuments(hospitalId: String, userId: String): Flow<List<ExitDocumentRecord>>
    fun observeAudit(hospitalId: String): Flow<List<ExitAuditEntry>>

    suspend fun savePolicy(access: ExitCallerAccess, input: ExitPolicyFormInput): Result<ResignationPolicy>
    suspend fun setPolicyEnabled(access: ExitCallerAccess, policyId: String, enabled: Boolean): Result<Unit>
    suspend fun saveInterviewConfig(access: ExitCallerAccess, enabled: Boolean, mandatory: Boolean, questions: List<String>): Result<Unit>

    suspend fun submitResignation(
        access: ExitCallerAccess,
        input: ResignationSubmitInput,
        employee: Employee,
        policy: ResignationPolicy,
        existingApps: List<ResignationApplication>,
        calculatedNoticeDays: Int,
        proposedLwdIso: String,
    ): Result<ResignationApplication>

    suspend fun hrReviewResignation(access: ExitCallerAccess, appId: String, approveForAdmin: Boolean, remarks: String): Result<Unit>
    suspend fun adminDecideResignation(
        access: ExitCallerAccess,
        appId: String,
        approve: Boolean,
        remarks: String,
        confirmedLwdIso: String,
        policy: ResignationPolicy?,
        employee: Employee?,
    ): Result<EmployeeExitRecord?>

    suspend fun requestWithdrawal(access: ExitCallerAccess, appId: String, reason: String): Result<Unit>
    suspend fun decideWithdrawal(access: ExitCallerAccess, appId: String, approve: Boolean, remarks: String): Result<Unit>

    suspend fun updateNoticePeriod(
        access: ExitCallerAccess,
        noticeId: String,
        status: NoticePeriodStatus,
        waivedDays: Int,
        extendedDays: Int,
        confirmedLwdIso: String,
        earlyReleaseApproved: Boolean,
        buyoutApproved: Boolean,
        buyoutUnservedDays: Int,
        buyoutDailyRate: String,
        buyoutAmount: String,
        buyoutFormula: String,
        reason: String,
    ): Result<Unit>

    suspend fun createHandoverTask(
        access: ExitCallerAccess,
        exit: EmployeeExitRecord,
        title: String,
        description: String,
        responsibleEmployeeId: String,
        responsibleName: String,
        dueDateIso: String,
        mandatory: Boolean,
    ): Result<HandoverTask>
    suspend fun submitHandoverTask(access: ExitCallerAccess, taskId: String, note: String, attachmentMeta: String): Result<Unit>
    suspend fun reviewHandoverTask(access: ExitCallerAccess, taskId: String, status: HandoverTaskStatus, remarks: String): Result<Unit>

    suspend fun createAssetReturn(
        access: ExitCallerAccess,
        exit: EmployeeExitRecord,
        category: String,
        assetName: String,
        serialTag: String,
        issuedDateIso: String,
        issuedCondition: String,
        dueDateIso: String,
        mandatory: Boolean,
    ): Result<AssetReturnRecord>
    suspend fun verifyAssetReturn(
        access: ExitCallerAccess,
        assetId: String,
        status: AssetReturnStatus,
        returnedDateIso: String,
        returnedCondition: String,
        damageOrMissingRemarks: String,
        estimatedRecovery: String,
    ): Result<Unit>

    suspend fun submitExitInterview(
        access: ExitCallerAccess,
        exit: EmployeeExitRecord,
        primaryReason: String,
        wouldRecommend: String,
        answers: Map<String, String>,
        confidentialComments: String,
    ): Result<ExitInterviewResponse>

    suspend fun createClearanceItem(
        access: ExitCallerAccess,
        exit: EmployeeExitRecord,
        departmentName: String,
        description: String,
        mandatory: Boolean,
    ): Result<ExitClearanceItem>
    suspend fun updateClearanceItem(
        access: ExitCallerAccess,
        clearanceId: String,
        status: ClearanceStatus,
        remarks: String,
        pendingDues: String,
    ): Result<Unit>

    suspend fun saveFinalSettlementDraft(
        access: ExitCallerAccess,
        exit: EmployeeExitRecord,
        earnings: List<SettlementLineItem>,
        deductions: List<SettlementLineItem>,
        pendingSalary: String,
        approvedOt: String,
        leaveDays: String,
        leaveAmount: String,
        loanRecovery: String,
        advanceRecovery: String,
        buyoutAmount: String,
        recoveredLoanIds: List<String>,
        remarks: String,
        existingSettlementId: String? = null,
    ): Result<FinalSettlementRecord>

    suspend fun transitionSettlementStatus(
        access: ExitCallerAccess,
        settlementId: String,
        targetStatus: FinalSettlementStatus,
        remarks: String,
        paidAmount: String = "",
        paymentRef: String = "",
    ): Result<Unit>

    suspend fun recordExitDocument(
        access: ExitCallerAccess,
        exit: EmployeeExitRecord,
        docType: ExitDocumentType,
        documentNumber: String,
        signatoryLabel: String,
        sha256: String,
        localFileName: String,
        snapshotSummary: Map<String, String>,
    ): Result<ExitDocumentRecord>

    suspend fun completeEmployeeExit(
        access: ExitCallerAccess,
        exitId: String,
        actualLwdIso: String,
        completionDateIso: String,
        handovers: List<HandoverTask>,
        assets: List<AssetReturnRecord>,
        interview: ExitInterviewResponse?,
        clearances: List<ExitClearanceItem>,
    ): Result<Unit>

    suspend fun reinstateEmployee(
        access: ExitCallerAccess,
        exitId: String,
        reason: String,
    ): Result<Unit>
}

class FirebaseExitManagementRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
) : ExitManagementRepository {

    private fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("Asia/Kolkata")
    }.format(Date())

    private fun nowIso(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date())

    private fun requireAuthUid(access: ExitCallerAccess): String {
        val current = auth.currentUser?.uid ?: throw SecurityException("Authentication required.")
        if (current != access.uid) throw SecurityException("Session mismatch.")
        return current
    }

    private fun <T> observeList(
        query: Query,
        mapper: (com.google.firebase.firestore.QuerySnapshot) -> List<T>,
    ): Flow<List<T>> = callbackFlow {
        val reg: ListenerRegistration = query.addSnapshotListener { snap, err ->
            if (err != null) {
                trySend(emptyList())
                return@addSnapshotListener
            }
            if (snap != null) trySend(mapper(snap))
        }
        awaitClose { reg.remove() }
    }

    override fun observePolicies(hospitalId: String): Flow<List<ResignationPolicy>> =
        observeList(db.collection(FirestorePaths.resignationPolicies(hospitalId)).limit(100)) {
            it.toObjects(ResignationPolicy::class.java).sortedBy { p -> p.policyCode }
        }

    override fun observeAllApplications(hospitalId: String): Flow<List<ResignationApplication>> =
        observeList(db.collection(FirestorePaths.resignationApplications(hospitalId)).limit(200)) {
            it.toObjects(ResignationApplication::class.java).sortedByDescending { a -> a.resignationDateIso }
        }

    override fun observeMyApplications(hospitalId: String, userId: String): Flow<List<ResignationApplication>> =
        observeList(
            db.collection(FirestorePaths.resignationApplications(hospitalId))
                .whereEqualTo("employeeUserId", userId)
                .limit(100),
        ) { it.toObjects(ResignationApplication::class.java).sortedByDescending { a -> a.resignationDateIso } }

    override fun observeAllExits(hospitalId: String): Flow<List<EmployeeExitRecord>> =
        observeList(db.collection(FirestorePaths.employeeExits(hospitalId)).limit(200)) {
            it.toObjects(EmployeeExitRecord::class.java).sortedByDescending { e -> e.resignationDateIso }
        }

    override fun observeMyExits(hospitalId: String, userId: String): Flow<List<EmployeeExitRecord>> =
        observeList(
            db.collection(FirestorePaths.employeeExits(hospitalId))
                .whereEqualTo("employeeUserId", userId)
                .limit(100),
        ) { it.toObjects(EmployeeExitRecord::class.java).sortedByDescending { e -> e.resignationDateIso } }

    override fun observeAllNoticePeriods(hospitalId: String): Flow<List<NoticePeriodRecord>> =
        observeList(db.collection(FirestorePaths.noticePeriods(hospitalId)).limit(200)) {
            it.toObjects(NoticePeriodRecord::class.java).sortedByDescending { n -> n.startDateIso }
        }

    override fun observeMyNoticePeriods(hospitalId: String, userId: String): Flow<List<NoticePeriodRecord>> =
        observeList(
            db.collection(FirestorePaths.noticePeriods(hospitalId))
                .whereEqualTo("employeeUserId", userId)
                .limit(100),
        ) { it.toObjects(NoticePeriodRecord::class.java).sortedByDescending { n -> n.startDateIso } }

    override fun observeAllHandovers(hospitalId: String): Flow<List<HandoverTask>> =
        observeList(db.collection(FirestorePaths.handoverTasks(hospitalId)).limit(200)) {
            it.toObjects(HandoverTask::class.java).sortedBy { h -> h.dueDateIso }
        }

    override fun observeMyHandovers(hospitalId: String, userId: String): Flow<List<HandoverTask>> =
        observeList(
            db.collection(FirestorePaths.handoverTasks(hospitalId))
                .whereEqualTo("employeeUserId", userId)
                .limit(100),
        ) { it.toObjects(HandoverTask::class.java).sortedBy { h -> h.dueDateIso } }

    override fun observeAllAssets(hospitalId: String): Flow<List<AssetReturnRecord>> =
        observeList(db.collection(FirestorePaths.assetReturns(hospitalId)).limit(200)) {
            it.toObjects(AssetReturnRecord::class.java).sortedBy { a -> a.returnDueDateIso }
        }

    override fun observeMyAssets(hospitalId: String, userId: String): Flow<List<AssetReturnRecord>> =
        observeList(
            db.collection(FirestorePaths.assetReturns(hospitalId))
                .whereEqualTo("employeeUserId", userId)
                .limit(100),
        ) { it.toObjects(AssetReturnRecord::class.java).sortedBy { a -> a.returnDueDateIso } }

    override fun observeInterviewConfig(hospitalId: String): Flow<ExitInterviewConfig?> = callbackFlow {
        val reg = db.document(FirestorePaths.exitInterviewConfigDoc(hospitalId)).addSnapshotListener { snap, err ->
            if (err != null) {
                trySend(null)
                return@addSnapshotListener
            }
            trySend(snap?.toObject(ExitInterviewConfig::class.java))
        }
        awaitClose { reg.remove() }
    }

    override fun observeAllInterviews(hospitalId: String): Flow<List<ExitInterviewResponse>> =
        observeList(db.collection(FirestorePaths.exitInterviews(hospitalId)).limit(200)) {
            it.toObjects(ExitInterviewResponse::class.java).sortedByDescending { i -> i.submittedAtIso }
        }

    override fun observeMyInterviews(hospitalId: String, userId: String): Flow<List<ExitInterviewResponse>> =
        observeList(
            db.collection(FirestorePaths.exitInterviews(hospitalId))
                .whereEqualTo("employeeUserId", userId)
                .limit(100),
        ) { it.toObjects(ExitInterviewResponse::class.java) }

    override fun observeAllClearances(hospitalId: String): Flow<List<ExitClearanceItem>> =
        observeList(db.collection(FirestorePaths.exitClearances(hospitalId)).limit(200)) {
            it.toObjects(ExitClearanceItem::class.java).sortedBy { c -> c.departmentName }
        }

    override fun observeMyClearances(hospitalId: String, userId: String): Flow<List<ExitClearanceItem>> =
        observeList(
            db.collection(FirestorePaths.exitClearances(hospitalId))
                .whereEqualTo("employeeUserId", userId)
                .limit(100),
        ) { it.toObjects(ExitClearanceItem::class.java).sortedBy { c -> c.departmentName } }

    override fun observeAllSettlements(hospitalId: String): Flow<List<FinalSettlementRecord>> =
        observeList(db.collection(FirestorePaths.finalSettlements(hospitalId)).limit(200)) {
            it.toObjects(FinalSettlementRecord::class.java).sortedByDescending { s -> s.lastWorkingDateIso }
        }

    override fun observeMySettlements(hospitalId: String, userId: String): Flow<List<FinalSettlementRecord>> =
        observeList(
            db.collection(FirestorePaths.finalSettlements(hospitalId))
                .whereEqualTo("employeeUserId", userId)
                .limit(100),
        ) { it.toObjects(FinalSettlementRecord::class.java).sortedByDescending { s -> s.lastWorkingDateIso } }

    override fun observeAllDocuments(hospitalId: String): Flow<List<ExitDocumentRecord>> =
        observeList(db.collection(FirestorePaths.exitDocuments(hospitalId)).limit(200)) {
            it.toObjects(ExitDocumentRecord::class.java).sortedByDescending { d -> d.issuedDateIso }
        }

    override fun observeMyDocuments(hospitalId: String, userId: String): Flow<List<ExitDocumentRecord>> =
        observeList(
            db.collection(FirestorePaths.exitDocuments(hospitalId))
                .whereEqualTo("employeeUserId", userId)
                .limit(100),
        ) { it.toObjects(ExitDocumentRecord::class.java).sortedByDescending { d -> d.issuedDateIso } }

    override fun observeAudit(hospitalId: String): Flow<List<ExitAuditEntry>> =
        observeList(db.collection(FirestorePaths.exitAudit(hospitalId)).limit(100)) {
            it.toObjects(ExitAuditEntry::class.java).sortedByDescending { a -> a.createdAtIso }
        }

    private suspend fun writeAudit(
        hospitalId: String,
        event: ExitAuditEvent,
        entityType: String,
        entityId: String,
        employeeId: String,
        actorUid: String,
        summary: String,
        details: String = "",
    ) {
        runCatching {
            val id = IdGenerator.newOperationId("exaud")
            val payload = hashMapOf(
                "hospitalId" to hospitalId,
                "eventType" to event.name,
                "entityType" to entityType,
                "entityId" to entityId,
                "employeeId" to employeeId,
                "actorUid" to actorUid,
                "summary" to summary.take(240),
                "details" to details.take(600),
                "createdAtIso" to nowIso(),
                "createdAt" to FieldValue.serverTimestamp(),
            )
            db.document(FirestorePaths.exitAuditDoc(hospitalId, id)).set(payload).await()
        }
    }

    private suspend fun writeNotification(
        hospitalId: String,
        targetUserId: String,
        title: String,
        body: String,
    ) {
        if (targetUserId.isBlank()) return
        runCatching {
            val id = IdGenerator.newOperationId("exntf")
            val payload = hashMapOf(
                "hospitalId" to hospitalId,
                "userId" to targetUserId,
                "title" to title.take(100),
                "body" to body.take(280),
                "category" to NotificationCategory.SYSTEM.name,
                "read" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.collection(FirestorePaths.notifications(hospitalId)).document(id).set(payload).await()
        }
    }

    override suspend fun savePolicy(
        access: ExitCallerAccess,
        input: ExitPolicyFormInput,
    ): Result<ResignationPolicy> = runCatching {
        val uid = requireAuthUid(access)
        if (!access.canManage(HrPermissionKey.RESIGNATION_POLICY_MGMT)) {
            throw SecurityException("Missing resignation policy management permission.")
        }
        val valid = ExitCalculationEngine.validatePolicy(input)
        if (!valid.isValid) throw IllegalArgumentException(valid.error)

        val isNew = input.id.isBlank()
        val id = if (isNew) IdGenerator.newOperationId("expol") else input.id
        val ref = db.document(FirestorePaths.resignationPolicyDoc(access.hospitalId, id))
        val data = hashMapOf<String, Any>(
            "hospitalId" to access.hospitalId,
            "policyCode" to input.policyCode.trim().uppercase(Locale.US),
            "name" to input.name.trim(),
            "version" to (if (isNew) 1 else maxOf(1, input.version)),
            "enabled" to input.enabled,
            "status" to input.status.name,
            "applicableDepartmentIds" to input.applicableDepartmentIds,
            "applicableDesignationIds" to input.applicableDesignationIds,
            "applicableEmploymentTypes" to input.applicableEmploymentTypes,
            "minServiceMonths" to input.minServiceMonths,
            "standardNoticeValue" to input.standardNoticeValue,
            "standardNoticeUnit" to input.standardNoticeUnit.name,
            "noticeDayCalcMode" to input.noticeDayCalcMode.name,
            "noticeWaiverAllowed" to input.noticeWaiverAllowed,
            "noticeBuyoutAllowed" to input.noticeBuyoutAllowed,
            "buyoutSalaryBasis" to input.buyoutSalaryBasis.name,
            "buyoutComponentCodes" to input.buyoutComponentCodes,
            "buyoutDailyDivisor" to input.buyoutDailyDivisor.trim(),
            "buyoutRoundingMode" to input.buyoutRoundingMode.name,
            "earlyReleaseAllowed" to input.earlyReleaseAllowed,
            "withdrawalAllowed" to input.withdrawalAllowed,
            "withdrawalDeadlineDaysBeforeLwd" to input.withdrawalDeadlineDaysBeforeLwd,
            "approvalMode" to input.approvalMode.name,
            "handoverMandatory" to input.handoverMandatory,
            "assetReturnMandatory" to input.assetReturnMandatory,
            "exitInterviewMandatory" to input.exitInterviewMandatory,
            "noDuesClearanceMandatory" to input.noDuesClearanceMandatory,
            "defaultClearanceDepartments" to input.defaultClearanceDepartments,
            "defaultHandoverTitles" to input.defaultHandoverTitles,
            "defaultAssetCategories" to input.defaultAssetCategories,
            "leaveEncashmentEnabled" to input.leaveEncashmentEnabled,
            "leaveEncashmentComponentCodes" to input.leaveEncashmentComponentCodes,
            "leaveEncashmentDailyDivisor" to input.leaveEncashmentDailyDivisor.trim(),
            "eligibleLeaveTypeCodes" to input.eligibleLeaveTypeCodes,
            "loanRecoveryRule" to input.loanRecoveryRule.name,
            "settlementRoundingMode" to input.settlementRoundingMode.name,
            "effectiveFromIso" to input.effectiveFromIso.trim(),
            "effectiveToIso" to input.effectiveToIso.trim(),
            "notes" to input.notes.trim(),
            "updatedByUid" to uid,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (isNew) {
            data["createdByUid"] = uid
            data["createdAt"] = FieldValue.serverTimestamp()
            ref.set(data).await()
        } else {
            ref.update(data).await()
        }
        writeAudit(
            access.hospitalId,
            if (isNew) ExitAuditEvent.RESIGNATION_POLICY_CREATED else ExitAuditEvent.RESIGNATION_POLICY_UPDATED,
            "resignationPolicy", id, "", uid,
            "${if (isNew) "Created" else "Updated"} policy ${input.policyCode}",
        )
        ref.get().await().toObject(ResignationPolicy::class.java)
            ?: ResignationPolicy(id = id, hospitalId = access.hospitalId, policyCode = input.policyCode, name = input.name)
    }.onFailure { handleFirestoreError(it, OperationType.WRITE, "exit/savePolicy") }

    override suspend fun setPolicyEnabled(
        access: ExitCallerAccess,
        policyId: String,
        enabled: Boolean,
    ): Result<Unit> = runCatching {
        val uid = requireAuthUid(access)
        if (!access.canManage(HrPermissionKey.RESIGNATION_POLICY_MGMT)) {
            throw SecurityException("Missing resignation policy management permission.")
        }
        db.document(FirestorePaths.resignationPolicyDoc(access.hospitalId, policyId)).update(
            mapOf(
                "enabled" to enabled,
                "status" to if (enabled) "ACTIVE" else "INACTIVE",
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        writeAudit(access.hospitalId, ExitAuditEvent.RESIGNATION_POLICY_UPDATED, "resignationPolicy", policyId, "", uid, "Set policy enabled=$enabled")
    }.onFailure { handleFirestoreError(it, OperationType.WRITE, "exit/setPolicyEnabled") }

    override suspend fun saveInterviewConfig(
        access: ExitCallerAccess,
        enabled: Boolean,
        mandatory: Boolean,
        questions: List<String>,
    ): Result<Unit> = runCatching {
        val uid = requireAuthUid(access)
        if (!access.canManage(HrPermissionKey.EXIT_INTERVIEW_MGMT)) {
            throw SecurityException("Missing exit interview management permission.")
        }
        val ref = db.document(FirestorePaths.exitInterviewConfigDoc(access.hospitalId))
        val exists = ref.get().await().exists()
        val data = hashMapOf<String, Any>(
            "hospitalId" to access.hospitalId,
            "enabled" to enabled,
            "mandatory" to mandatory,
            "questions" to questions.map { it.trim() }.filter { it.isNotEmpty() }.take(30),
            "updatedByUid" to uid,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (!exists) {
            data["createdAt"] = FieldValue.serverTimestamp()
            ref.set(data, SetOptions.merge()).await()
        } else {
            ref.update(data).await()
        }
        Unit
    }.onFailure { handleFirestoreError(it, OperationType.WRITE, "exit/saveInterviewConfig") }

    override suspend fun submitResignation(
        access: ExitCallerAccess,
        input: ResignationSubmitInput,
        employee: Employee,
        policy: ResignationPolicy,
        existingApps: List<ResignationApplication>,
        calculatedNoticeDays: Int,
        proposedLwdIso: String,
    ): Result<ResignationApplication> = runCatching {
        val uid = requireAuthUid(access)
        if (employee.userId != uid && !access.isAdmin) {
            throw SecurityException("Employees can only submit their own resignation.")
        }
        val validation = ExitCalculationEngine.validateResignationSubmission(input, employee, policy, existingApps)
        if (!validation.isValid) throw IllegalArgumentException(validation.error)

        val appId = IdGenerator.newOperationId("res")
        val appNum = "RES-${todayIso().replace("-", "")}-${appId.takeLast(5).uppercase(Locale.US)}"
        val initialStatus = when {
            !input.submitImmediately -> ResignationStatus.DRAFT
            policy.parsedApprovalMode() == ExitApprovalMode.ADMIN_ONLY -> ResignationStatus.PENDING_ADMIN_APPROVAL
            else -> ResignationStatus.PENDING_HR_REVIEW
        }
        val snapshot = policy.toSnapshotMap()
        val data = hashMapOf<String, Any>(
            "hospitalId" to access.hospitalId,
            "applicationNumber" to appNum,
            "employeeId" to employee.id,
            "employeeCode" to employee.employeeCode,
            "employeeName" to employee.fullName,
            "employeeUserId" to employee.userId,
            "departmentId" to employee.departmentId,
            "designationId" to employee.designationId,
            "employmentType" to employee.parsedEmploymentType().name,
            "joiningDateIso" to employee.joiningDateIso,
            "policyId" to policy.id,
            "policyVersion" to policy.version,
            "policyName" to policy.name,
            "policySnapshot" to snapshot,
            "resignationDateIso" to input.resignationDateIso,
            "reasonCategory" to input.reasonCategory.trim(),
            "reasonDetail" to input.reasonDetail.trim(),
            "employeeRemarks" to input.employeeRemarks.trim(),
            "requiredNoticeValue" to policy.standardNoticeValue,
            "requiredNoticeUnit" to policy.standardNoticeUnit,
            "calculatedNoticeDays" to calculatedNoticeDays,
            "proposedLastWorkingDateIso" to input.requestedLastWorkingDateIso.ifBlank { proposedLwdIso },
            "confirmedLastWorkingDateIso" to "",
            "withdrawalReason" to "",
            "withdrawalRequestedAtIso" to "",
            "status" to initialStatus.name,
            "hrVerifiedByUid" to "",
            "hrRemarks" to "",
            "hrVerifiedAtIso" to "",
            "adminDecidedByUid" to "",
            "adminRemarks" to "",
            "adminDecidedAtIso" to "",
            "rejectionRemarks" to "",
            "linkedExitId" to "",
            "backendStatus" to ExitConstants.BACKEND_STATUS,
            "version" to 1,
            "createdByUid" to uid,
            "updatedByUid" to uid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        db.document(FirestorePaths.resignationApplicationDoc(access.hospitalId, appId)).set(data).await()
        writeAudit(
            access.hospitalId, ExitAuditEvent.RESIGNATION_SUBMITTED,
            "resignationApplication", appId, employee.id, uid,
            "Resignation $appNum submitted (${initialStatus.name})", input.reasonCategory,
        )
        ResignationApplication(
            id = appId,
            hospitalId = access.hospitalId,
            applicationNumber = appNum,
            employeeId = employee.id,
            employeeCode = employee.employeeCode,
            employeeName = employee.fullName,
            employeeUserId = employee.userId,
            departmentId = employee.departmentId,
            designationId = employee.designationId,
            policyId = policy.id,
            policyVersion = policy.version,
            policyName = policy.name,
            policySnapshot = snapshot,
            resignationDateIso = input.resignationDateIso,
            calculatedNoticeDays = calculatedNoticeDays,
            proposedLastWorkingDateIso = input.requestedLastWorkingDateIso.ifBlank { proposedLwdIso },
            status = initialStatus.name,
        )
    }.onFailure { handleFirestoreError(it, OperationType.WRITE, "exit/submitResignation") }

    override suspend fun hrReviewResignation(
        access: ExitCallerAccess,
        appId: String,
        approveForAdmin: Boolean,
        remarks: String,
    ): Result<Unit> = runCatching {
        val uid = requireAuthUid(access)
        if (!access.canManage(HrPermissionKey.RESIGNATION_REVIEW_MGMT)) {
            throw SecurityException("Missing resignation review permission.")
        }
        if (!approveForAdmin && remarks.trim().length < 3) {
            throw IllegalArgumentException("Rejection remarks are mandatory.")
        }
        val ref = db.document(FirestorePaths.resignationApplicationDoc(access.hospitalId, appId))
        var empUserId = ""
        var empId = ""
        db.runTransaction { tx ->
            val snap = tx.get(ref)
            val app = snap.toObject(ResignationApplication::class.java)
                ?: throw IllegalStateException("Resignation application not found.")
            if (app.employeeUserId == uid) throw SecurityException("Self-approval is prohibited.")
            if (app.parsedStatus() !in setOf(ResignationStatus.SUBMITTED, ResignationStatus.PENDING_HR_REVIEW)) {
                throw IllegalStateException("Application is not awaiting HR review (status: ${app.status}).")
            }
            empUserId = app.employeeUserId
            empId = app.employeeId
            val mode = ExitApprovalMode.fromRaw(app.policySnapshot["approvalMode"])
            val nextStatus = when {
                !approveForAdmin -> ResignationStatus.REJECTED
                mode == ExitApprovalMode.HR_ONLY -> ResignationStatus.APPROVED
                else -> ResignationStatus.PENDING_ADMIN_APPROVAL
            }
            tx.update(
                ref,
                mapOf(
                    "status" to nextStatus.name,
                    "hrVerifiedByUid" to uid,
                    "hrRemarks" to remarks.trim(),
                    "hrVerifiedAtIso" to nowIso(),
                    "rejectionRemarks" to if (!approveForAdmin) remarks.trim() else "",
                    "version" to (app.version + 1),
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
        }.await()
        writeAudit(
            access.hospitalId,
            if (approveForAdmin) ExitAuditEvent.RESIGNATION_REVIEWED else ExitAuditEvent.RESIGNATION_REJECTED,
            "resignationApplication", appId, empId, uid,
            if (approveForAdmin) "HR verified resignation" else "HR rejected resignation",
            remarks.trim(),
        )
        writeNotification(
            access.hospitalId, empUserId,
            if (approveForAdmin) "Resignation Reviewed" else "Resignation Rejected",
            remarks.trim().ifBlank { "Your resignation application status has been updated." },
        )
    }.onFailure { handleFirestoreError(it, OperationType.WRITE, "exit/hrReviewResignation") }

    override suspend fun adminDecideResignation(
        access: ExitCallerAccess,
        appId: String,
        approve: Boolean,
        remarks: String,
        confirmedLwdIso: String,
        policy: ResignationPolicy?,
        employee: Employee?,
    ): Result<EmployeeExitRecord?> = runCatching {
        val uid = requireAuthUid(access)
        if (!access.canManage(HrPermissionKey.RESIGNATION_APPROVAL_MGMT)) {
            throw SecurityException("Missing resignation approval permission.")
        }
        if (!approve && remarks.trim().length < 3) {
            throw IllegalArgumentException("Rejection remarks are mandatory.")
        }
        val appRef = db.document(FirestorePaths.resignationApplicationDoc(access.hospitalId, appId))
        val exitId = IdGenerator.newOperationId("exit")
        val noticeId = IdGenerator.newOperationId("ntc")
        var createdExit: EmployeeExitRecord? = null
        var targetUserId = ""
        var targetEmpId = ""

        db.runTransaction { tx ->
            val snap = tx.get(appRef)
            val app = snap.toObject(ResignationApplication::class.java)
                ?: throw IllegalStateException("Resignation application not found.")
            if (app.employeeUserId == uid) throw SecurityException("Self-approval is prohibited.")
            val mode = ExitApprovalMode.fromRaw(app.policySnapshot["approvalMode"])
            if (app.parsedStatus() !in setOf(ResignationStatus.SUBMITTED, ResignationStatus.PENDING_HR_REVIEW, ResignationStatus.PENDING_ADMIN_APPROVAL)) {
                throw IllegalStateException("Application cannot be decided in status ${app.status}.")
            }
            if (approve && mode == ExitApprovalMode.HR_THEN_ADMIN && app.hrVerifiedByUid.isBlank()) {
                throw IllegalStateException("HR verification is required before Admin approval under this policy.")
            }
            if (approve && employee != null && (!employee.active || employee.parsedStatus() == EmploymentStatus.EXITED)) {
                throw IllegalStateException("Employee is no longer active.")
            }
            targetUserId = app.employeeUserId
            targetEmpId = app.employeeId
            val finalLwd = confirmedLwdIso.ifBlank { app.proposedLastWorkingDateIso }
            val nextStatus = if (approve) ResignationStatus.APPROVED else ResignationStatus.REJECTED

            tx.update(
                appRef,
                mapOf(
                    "status" to nextStatus.name,
                    "adminDecidedByUid" to uid,
                    "adminRemarks" to remarks.trim(),
                    "adminDecidedAtIso" to nowIso(),
                    "confirmedLastWorkingDateIso" to if (approve) finalLwd else "",
                    "rejectionRemarks" to if (!approve) remarks.trim() else "",
                    "linkedExitId" to if (approve) exitId else "",
                    "version" to (app.version + 1),
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            if (approve) {
                val ps = app.policySnapshot
                val handoverMand = ps["handoverMandatory"]?.equals("true", true) ?: false
                val assetMand = ps["assetReturnMandatory"]?.equals("true", true) ?: false
                val interviewMand = ps["exitInterviewMandatory"]?.equals("true", true) ?: false
                val clearanceMand = ps["noDuesClearanceMandatory"]?.equals("true", true) ?: false
                val exitNum = "EXIT-${todayIso().replace("-", "")}-${exitId.takeLast(5).uppercase(Locale.US)}"
                val exitData = hashMapOf<String, Any>(
                    "hospitalId" to access.hospitalId,
                    "exitNumber" to exitNum,
                    "resignationApplicationId" to app.id,
                    "employeeId" to app.employeeId,
                    "employeeCode" to app.employeeCode,
                    "employeeName" to app.employeeName,
                    "employeeUserId" to app.employeeUserId,
                    "departmentId" to app.departmentId,
                    "designationId" to app.designationId,
                    "policyId" to app.policyId,
                    "policyVersion" to app.policyVersion,
                    "policySnapshot" to ps,
                    "resignationDateIso" to app.resignationDateIso,
                    "expectedLastWorkingDateIso" to finalLwd,
                    "actualLastWorkingDateIso" to "",
                    "exitCompletionDateIso" to "",
                    "exitStatus" to ResignationStatus.APPROVED.name,
                    "handoverMandatory" to handoverMand,
                    "assetReturnMandatory" to assetMand,
                    "exitInterviewMandatory" to interviewMand,
                    "noDuesClearanceMandatory" to clearanceMand,
                    "handoverCompleted" to !handoverMand,
                    "assetReturnCompleted" to !assetMand,
                    "exitInterviewCompleted" to !interviewMand,
                    "noDuesCompleted" to !clearanceMand,
                    "finalSettlementId" to "",
                    "finalSettlementStatus" to FinalSettlementStatus.NOT_STARTED.name,
                    "completedByUid" to "",
                    "reinstated" to false,
                    "reinstatedByUid" to "",
                    "reinstatedAtIso" to "",
                    "reinstatementReason" to "",
                    "notes" to remarks.trim(),
                    "createdByUid" to uid,
                    "updatedByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                tx.set(db.document(FirestorePaths.employeeExitDoc(access.hospitalId, exitId)), exitData)

                val noticeData = hashMapOf<String, Any>(
                    "hospitalId" to access.hospitalId,
                    "exitId" to exitId,
                    "resignationApplicationId" to app.id,
                    "employeeId" to app.employeeId,
                    "employeeName" to app.employeeName,
                    "employeeUserId" to app.employeeUserId,
                    "startDateIso" to app.resignationDateIso,
                    "requiredNoticeValue" to app.requiredNoticeValue,
                    "requiredNoticeUnit" to app.requiredNoticeUnit,
                    "calcMode" to (ps["noticeDayCalcMode"] ?: "CALENDAR_DAYS"),
                    "requiredDays" to app.calculatedNoticeDays,
                    "servedDays" to 0,
                    "remainingDays" to app.calculatedNoticeDays,
                    "waivedDays" to 0,
                    "extendedDays" to 0,
                    "expectedLastWorkingDateIso" to app.proposedLastWorkingDateIso,
                    "confirmedLastWorkingDateIso" to finalLwd,
                    "buyoutRequested" to false,
                    "buyoutApproved" to false,
                    "buyoutUnservedDays" to 0,
                    "buyoutDailyRate" to "0.00",
                    "buyoutAmount" to "0.00",
                    "buyoutFormulaSnapshot" to "",
                    "earlyReleaseRequested" to false,
                    "earlyReleaseApproved" to false,
                    "modificationReason" to "",
                    "approvedByUid" to uid,
                    "status" to NoticePeriodStatus.IN_PROGRESS.name,
                    "createdByUid" to uid,
                    "updatedByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                tx.set(db.document(FirestorePaths.noticePeriodDoc(access.hospitalId, noticeId)), noticeData)

                // Seed policy-configured checklists (NEVER auto-complete or deactivate employee)
                policy?.defaultHandoverTitles.orEmpty().forEach { title ->
                    if (title.isNotBlank()) {
                        val tid = IdGenerator.newOperationId("hnd")
                        tx.set(
                            db.document(FirestorePaths.handoverTaskDoc(access.hospitalId, tid)),
                            hashMapOf(
                                "hospitalId" to access.hospitalId,
                                "exitId" to exitId,
                                "resignationApplicationId" to app.id,
                                "employeeId" to app.employeeId,
                                "employeeName" to app.employeeName,
                                "employeeUserId" to app.employeeUserId,
                                "title" to title.trim(),
                                "description" to "",
                                "departmentId" to app.departmentId,
                                "responsibleEmployeeId" to "",
                                "responsibleName" to "",
                                "dueDateIso" to finalLwd,
                                "status" to HandoverTaskStatus.PENDING.name,
                                "employeeSubmissionNote" to "",
                                "attachmentMetadataName" to "",
                                "attachmentStorageStatus" to ExitConstants.STORAGE_STATUS,
                                "reviewerUid" to "",
                                "reviewerRemarks" to "",
                                "reviewedAtIso" to "",
                                "mandatory" to handoverMand,
                                "createdByUid" to uid,
                                "updatedByUid" to uid,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    }
                }
                policy?.defaultAssetCategories.orEmpty().forEach { cat ->
                    if (cat.isNotBlank()) {
                        val aid = IdGenerator.newOperationId("ast")
                        tx.set(
                            db.document(FirestorePaths.assetReturnDoc(access.hospitalId, aid)),
                            hashMapOf(
                                "hospitalId" to access.hospitalId,
                                "exitId" to exitId,
                                "resignationApplicationId" to app.id,
                                "employeeId" to app.employeeId,
                                "employeeName" to app.employeeName,
                                "employeeUserId" to app.employeeUserId,
                                "assetCategory" to cat.trim(),
                                "assetName" to cat.trim(),
                                "serialOrTagNumber" to "",
                                "issuedDateIso" to "",
                                "issuedCondition" to "",
                                "returnDueDateIso" to finalLwd,
                                "returnedDateIso" to "",
                                "returnedCondition" to "",
                                "status" to AssetReturnStatus.PENDING.name,
                                "damageOrMissingRemarks" to "",
                                "recoveryReferenceId" to "",
                                "estimatedRecoveryAmount" to "0.00",
                                "verifiedByUid" to "",
                                "verifiedAtIso" to "",
                                "mandatory" to assetMand,
                                "createdByUid" to uid,
                                "updatedByUid" to uid,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    }
                }
                policy?.defaultClearanceDepartments.orEmpty().forEach { dept ->
                    if (dept.isNotBlank()) {
                        val cid = IdGenerator.newOperationId("clr")
                        tx.set(
                            db.document(FirestorePaths.exitClearanceDoc(access.hospitalId, cid)),
                            hashMapOf(
                                "hospitalId" to access.hospitalId,
                                "exitId" to exitId,
                                "resignationApplicationId" to app.id,
                                "employeeId" to app.employeeId,
                                "employeeName" to app.employeeName,
                                "employeeUserId" to app.employeeUserId,
                                "departmentName" to dept.trim(),
                                "checklistDescription" to "$dept clearance",
                                "mandatory" to clearanceMand,
                                "status" to ClearanceStatus.PENDING.name,
                                "remarks" to "",
                                "clearedByUid" to "",
                                "clearedAtIso" to "",
                                "pendingFinancialDues" to "0.00",
                                "createdByUid" to uid,
                                "updatedByUid" to uid,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    }
                }
                createdExit = EmployeeExitRecord(
                    id = exitId,
                    hospitalId = access.hospitalId,
                    exitNumber = exitNum,
                    resignationApplicationId = app.id,
                    employeeId = app.employeeId,
                    employeeCode = app.employeeCode,
                    employeeName = app.employeeName,
                    employeeUserId = app.employeeUserId,
                    departmentId = app.departmentId,
                    designationId = app.designationId,
                    expectedLastWorkingDateIso = finalLwd,
                    exitStatus = ResignationStatus.APPROVED.name,
                )
            }
        }.await()

        writeAudit(
            access.hospitalId,
            if (approve) ExitAuditEvent.RESIGNATION_APPROVED else ExitAuditEvent.RESIGNATION_REJECTED,
            "resignationApplication", appId, targetEmpId, uid,
            if (approve) "Approved resignation & created exit workflow" else "Rejected resignation",
            remarks.trim(),
        )
        writeNotification(
            access.hospitalId, targetUserId,
            if (approve) "Resignation Approved" else "Resignation Rejected",
            if (approve) "Your resignation has been approved. Notice period and exit checklist are now active." else remarks.trim(),
        )
        createdExit
    }.onFailure { handleFirestoreError(it, OperationType.WRITE, "exit/adminDecideResignation") }

    override suspend fun requestWithdrawal(
        access: ExitCallerAccess,
        appId: String,
        reason: String,
    ): Result<Unit> = runCatching {
        val uid = requireAuthUid(access)
        if (reason.trim().length < 5) throw IllegalArgumentException("Withdrawal reason is mandatory.")
        val ref = db.document(FirestorePaths.resignationApplicationDoc(access.hospitalId, appId))
        db.runTransaction { tx ->
            val app = tx.get(ref).toObject(ResignationApplication::class.java)
                ?: throw IllegalStateException("Application not found.")
            if (app.employeeUserId != uid) throw SecurityException("Only the applicant can request withdrawal.")
            val check = ExitCalculationEngine.canWithdrawResignation(app, app.policySnapshot, todayIso())
            if (!check.isValid) throw IllegalStateException(check.error)
            tx.update(
                ref,
                mapOf(
                    "status" to ResignationStatus.WITHDRAWAL_REQUESTED.name,
                    "withdrawalReason" to reason.trim(),
                    "withdrawalRequestedAtIso" to nowIso(),
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
        }.await()
        writeAudit(access.hospitalId, ExitAuditEvent.RESIGNATION_WITHDRAWN, "resignationApplication", appId, "", uid, "Withdrawal requested", reason.trim())
    }.onFailure { handleFirestoreError(it, OperationType.WRITE, "exit/requestWithdrawal") }

    override suspend fun decideWithdrawal(
        access: ExitCallerAccess,
        appId: String,
        approve: Boolean,
        remarks: String,
    ): Result<Unit> = runCatching {
        val uid = requireAuthUid(access)
        if (!access.canManage(HrPermissionKey.RESIGNATION_APPROVAL_MGMT) && !access.canManage(HrPermissionKey.RESIGNATION_REVIEW_MGMT)) {
            throw SecurityException("Missing resignation approval permission.")
        }
        val ref = db.document(FirestorePaths.resignationApplicationDoc(access.hospitalId, appId))
        var targetUserId = ""
        var linkedExitId = ""
        db.runTransaction { tx ->
            val app = tx.get(ref).toObject(ResignationApplication::class.java)
                ?: throw IllegalStateException("Application not found.")
            if (app.employeeUserId == uid) throw SecurityException("Self-approval is prohibited.")
            if (app.parsedStatus() != ResignationStatus.WITHDRAWAL_REQUESTED) {
                throw IllegalStateException("Application does not have a pending withdrawal request.")
            }
            targetUserId = app.employeeUserId
            linkedExitId = app.linkedExitId
            val next = if (approve) ResignationStatus.WITHDRAWN else if (linkedExitId.isNotBlank()) ResignationStatus.APPROVED else ResignationStatus.PENDING_ADMIN_APPROVAL
            tx.update(
                ref,
                mapOf(
                    "status" to next.name,
                    "adminRemarks" to remarks.trim(),
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            if (approve && linkedExitId.isNotBlank()) {
                tx.update(
                    db.document(FirestorePaths.employeeExitDoc(access.hospitalId, linkedExitId)),
                    mapOf(
                        "exitStatus" to ResignationStatus.WITHDRAWN.name,
                        "updatedByUid" to uid,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
        }.await()
        writeAudit(access.hospitalId, ExitAuditEvent.RESIGNATION_WITHDRAWN, "resignationApplication", appId, "", uid, if (approve) "Withdrawal approved" else "Withdrawal rejected", remarks.trim())
        writeNotification(access.hospitalId, targetUserId, if (approve) "Withdrawal Approved" else "Withdrawal Rejected", remarks.trim().ifBlank { "Resignation withdrawal decision recorded." })
    }.onFailure { handleFirestoreError(it, OperationType.WRITE, "exit/decideWithdrawal") }

    override suspend fun updateNoticePeriod(
        access: ExitCallerAccess,
        noticeId: String,
        status: NoticePeriodStatus,
        waivedDays: Int,
        extendedDays: Int,
        confirmedLwdIso: String,
        earlyReleaseApproved: Boolean,
        buyoutApproved: Boolean,
        buyoutUnservedDays: Int,
        buyoutDailyRate: String,
        buyoutAmount: String,
        buyoutFormula: String,
        reason: String,
    ): Result<Unit> = runCatching {
        val uid = requireAuthUid(access)
        if (!access.canManage(HrPermissionKey.NOTICE_PERIOD_MGMT)) {
            throw SecurityException("Missing notice period management permission.")
        }
        val ref = db.document(FirestorePaths.noticePeriodDoc(access.hospitalId, noticeId))
        val snap = ref.get().await()
        val existing = snap.toObject(NoticePeriodRecord::class.java) ?: throw IllegalStateException("Notice record not found.")
        if (existing.employeeUserId == uid) throw SecurityException("Self-approval is prohibited.")
        ref.update(
            mapOf(
                "status" to status.name,
                "waivedDays" to maxOf(0, waivedDays),
                "extendedDays" to maxOf(0, extendedDays),
                "confirmedLastWorkingDateIso" to confirmedLwdIso,
                "earlyReleaseApproved" to earlyReleaseApproved,
                "buyoutRequested" to (buyoutApproved || ExitCalculationEngine.parseMoney(buyoutAmount) > BigDecimal.ZERO),
                "buyoutApproved" to buyoutApproved,
                "buyoutUnservedDays" to maxOf(0, buyoutUnservedDays),
                "buyoutDailyRate" to buyoutDailyRate,
                "buyoutAmount" to buyoutAmount,
                "buyoutFormulaSnapshot" to buyoutFormula,
                "modificationReason" to reason.trim(),
                "approvedByUid" to uid,
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        val event = when {
            earlyReleaseApproved -> ExitAuditEvent.EARLY_RELEASE_APPROVED
            buyoutApproved -> ExitAuditEvent.NOTICE_BUYOUT_CALCULATED
            else -> ExitAuditEvent.NOTICE_PERIOD_MODIFIED
        }
        writeAudit(access.hospitalId, event, "noticePeriod", noticeId, existing.employeeId, uid, "Notice updated: ${status.name}", reason.trim())
    }.onFailure { handleFirestoreError(it, OperationType.WRITE, "exit/updateNoticePeriod") }

    override suspend fun createHandoverTask(
        access: ExitCallerAccess,
        exit: EmployeeExitRecord,
        title: String,
        description: String,
        responsibleEmployeeId: String,
        responsibleName: String,
        dueDateIso: String,
        mandatory: Boolean,
    ): Result<HandoverTask> = runCatching {
        val uid = requireAuthUid(access)
        if (!access.canManage(HrPermissionKey.HANDOVER_MGMT)) {
            throw SecurityException("Missing handover management permission.")
        }
        require(title.trim().length >= 2) { "Task title is required." }
        val id = IdGenerator.newOperationId("hnd")
        val data = hashMapOf<String, Any>(
            "hospitalId" to access.hospitalId,
            "exitId" to exit.id,
            "resignationApplicationId" to exit.resignationApplicationId,
            "employeeId" to exit.employeeId,
            "employeeName" to exit.employeeName,
            "employeeUserId" to exit.employeeUserId,
            "title" to title.trim(),
            "description" to description.trim(),
            "departmentId" to exit.departmentId,
            "responsibleEmployeeId" to responsibleEmployeeId,
            "responsibleName" to responsibleName.trim(),
            "dueDateIso" to dueDateIso.ifBlank { exit.expectedLastWorkingDateIso },
            "status" to HandoverTaskStatus.PENDING.name,
            "employeeSubmissionNote" to "",
            "attachmentMetadataName" to "",
            "attachmentStorageStatus" to ExitConstants.STORAGE_STATUS,
            "reviewerUid" to "",
            "reviewerRemarks" to "",
            "reviewedAtIso" to "",
            "mandatory" to mandatory,
            "createdByUid" to uid,
            "updatedByUid" to uid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        db.document(FirestorePaths.handoverTaskDoc(access.hospitalId, id)).set(data).await()
        writeAudit(access.hospitalId, ExitAuditEvent.HANDOVER_TASK_UPDATED, "handoverTask", id, exit.employeeId, uid, "Assigned handover: $title")
        writeNotification(access.hospitalId, exit.employeeUserId, "Handover Task Assigned", title.trim())
        HandoverTask(id = id, hospitalId = access.hospitalId, exitId = exit.id, title = title.trim(), mandatory = mandatory)
    }.onFailure { handleFirestoreError(it, OperationType.WRITE, "exit/createHandoverTask") }

    override suspend fun submitHandoverTask(
        access: ExitCallerAccess,
        taskId: String,
        note: String,
        attachmentMeta: String,
    ): Result<Unit> = runCatching {
        val uid = requireAuthUid(access)
        val ref = db.document(FirestorePaths.handoverTaskDoc(access.hospitalId, taskId))
        val task = ref.get().await().toObject(HandoverTask::class.java) ?: throw IllegalStateException("Task not found.")
        if (task.employeeUserId != uid) throw SecurityException("Only the exiting employee can submit this handover task.")
        ref.update(
            mapOf(
                "status" to HandoverTaskStatus.SUBMITTED.name,
                "employeeSubmissionNote" to note.trim(),
                "attachmentMetadataName" to attachmentMeta.trim(),
                "attachmentStorageStatus" to ExitConstants.STORAGE_STATUS,
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        Unit
        writeAudit(access.hospitalId, ExitAuditEvent.HANDOVER_TASK_UPDATED, "handoverTask", taskId, task.employeeId, uid, "Employee submitted handover")
    }.onFailure { handleFirestoreError(it, OperationType.WRITE, "exit/submitHandoverTask") }

    override suspend fun reviewHandoverTask(
        access: ExitCallerAccess,
        taskId: String,
        status: HandoverTaskStatus,
        remarks: String,
    ): Result<Unit> = runCatching {
        val uid = requireAuthUid(access)
        if (!access.canManage(HrPermissionKey.HANDOVER_MGMT)) {
            throw SecurityException("Missing handover management permission.")
        }
        val ref = db.document(FirestorePaths.handoverTaskDoc(access.hospitalId, taskId))
        val task = ref.get().await().toObject(HandoverTask::class.java) ?: throw IllegalStateException("Task not found.")
        if (task.employeeUserId == uid && status.isDone) {
            throw SecurityException("Self-approval of handover task is prohibited.")
        }
        if (status == HandoverTaskStatus.REJECTED && remarks.trim().length < 3) {
            throw IllegalArgumentException("Remarks are required when rejecting a handover task.")
        }
        ref.update(
            mapOf(
                "status" to status.name,
                "reviewerUid" to uid,
                "reviewerRemarks" to remarks.trim(),
                "reviewedAtIso" to nowIso(),
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        Unit
        writeAudit(access.hospitalId, ExitAuditEvent.HANDOVER_TASK_UPDATED, "handoverTask", taskId, task.employeeId, uid, "Handover ${status.name}", remarks.trim())
    }.onFailure { handleFirestoreError(it, OperationType.WRITE, "exit/reviewHandoverTask") }

    override suspend fun createAssetReturn(
        access: ExitCallerAccess,
        exit: EmployeeExitRecord,
        category: String,
        assetName: String,
        serialTag: String,
        issuedDateIso: String,
        issuedCondition: String,
        dueDateIso: String,
        mandatory: Boolean,
    ): Result<AssetReturnRecord> = runCatching {
        val uid = requireAuthUid(access)
        if (!access.canManage(HrPermissionKey.ASSET_RETURN_MGMT)) {
            throw SecurityException("Missing asset return management permission.")
        }
        val id = IdGenerator.newOperationId("ast")
        val data = hashMapOf<String, Any>(
            "hospitalId" to access.hospitalId,
            "exitId" to exit.id,
            "resignationApplicationId" to exit.resignationApplicationId,
            "employeeId" to exit.employeeId,
            "employeeName" to exit.employeeName,
            "employeeUserId" to exit.employeeUserId,
            "assetCategory" to category.trim(),
            "assetName" to assetName.trim(),
            "serialOrTagNumber" to serialTag.trim(),
            "issuedDateIso" to issuedDateIso.trim(),
            "issuedCondition" to issuedCondition.trim(),
            "returnDueDateIso" to dueDateIso.ifBlank { exit.expectedLastWorkingDateIso },
            "returnedDateIso" to "",
            "returnedCondition" to "",
            "status" to AssetReturnStatus.PENDING.name,
            "damageOrMissingRemarks" to "",
            "recoveryReferenceId" to "",
            "estimatedRecoveryAmount" to "0.00",
            "verifiedByUid" to "",
            "verifiedAtIso" to "",
            "mandatory" to mandatory,
            "createdByUid" to uid,
            "updatedByUid" to uid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        db.document(FirestorePaths.assetReturnDoc(access.hospitalId, id)).set(data).await()
        writeAudit(access.hospitalId, ExitAuditEvent.ASSET_RETURN_RECORDED, "assetReturn", id, exit.employeeId, uid, "Tracked asset return: $assetName")
        AssetReturnRecord(id = id, hospitalId = access.hospitalId, exitId = exit.id, assetCategory = category, assetName = assetName)
    }.onFailure { handleFirestoreError(it, OperationType.WRITE, "exit/createAssetReturn") }

    override suspend fun verifyAssetReturn(
        access: ExitCallerAccess,
        assetId: String,
        status: AssetReturnStatus,
        returnedDateIso: String,
        returnedCondition: String,
        damageOrMissingRemarks: String,
        estimatedRecovery: String,
    ): Result<Unit> = runCatching {
        val uid = requireAuthUid(access)
        if (!access.canManage(HrPermissionKey.ASSET_RETURN_MGMT)) {
            throw SecurityException("Missing asset return management permission.")
        }
        if ((status == AssetReturnStatus.DAMAGED || status == AssetReturnStatus.MISSING) && damageOrMissingRemarks.trim().length < 3) {
            throw IllegalArgumentException("Mandatory remarks required for damaged or missing assets.")
        }
        val ref = db.document(FirestorePaths.assetReturnDoc(access.hospitalId, assetId))
        val rec = ref.get().await().toObject(AssetReturnRecord::class.java) ?: throw IllegalStateException("Asset record not found.")
        if (rec.employeeUserId == uid) throw SecurityException("Self-verification of asset return is prohibited.")
        ref.update(
            mapOf(
                "status" to status.name,
                "returnedDateIso" to returnedDateIso.ifBlank { todayIso() },
                "returnedCondition" to returnedCondition.trim(),
                "damageOrMissingRemarks" to damageOrMissingRemarks.trim(),
                "estimatedRecoveryAmount" to ExitCalculationEngine.moneyString(ExitCalculationEngine.parseMoney(estimatedRecovery)),
                "verifiedByUid" to uid,
                "verifiedAtIso" to nowIso(),
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        Unit
        writeAudit(access.hospitalId, ExitAuditEvent.ASSET_RETURN_RECORDED, "assetReturn", assetId, rec.employeeId, uid, "Asset verified: ${status.name}", damageOrMissingRemarks.trim())
    }.onFailure { handleFirestoreError(it, OperationType.WRITE, "exit/verifyAssetReturn") }

    override suspend fun submitExitInterview(
        access: ExitCallerAccess,
        exit: EmployeeExitRecord,
        primaryReason: String,
        wouldRecommend: String,
        answers: Map<String, String>,
        confidentialComments: String,
    ): Result<ExitInterviewResponse> = runCatching {
        val uid = requireAuthUid(access)
        if (exit.employeeUserId != uid) throw SecurityException("Only the exiting employee can submit their exit interview.")
        val id = "eint_${exit.id}"
        val data = hashMapOf<String, Any>(
            "hospitalId" to access.hospitalId,
            "exitId" to exit.id,
            "resignationApplicationId" to exit.resignationApplicationId,
            "employeeId" to exit.employeeId,
            "employeeName" to exit.employeeName,
            "employeeUserId" to exit.employeeUserId,
            "primaryReason" to primaryReason.trim(),
            "wouldRecommend" to wouldRecommend.trim(),
            "answers" to answers,
            "confidentialComments" to confidentialComments.trim(),
            "submitted" to true,
            "submittedAtIso" to nowIso(),
            "createdByUid" to uid,
            "updatedByUid" to uid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        db.document(FirestorePaths.exitInterviewDoc(access.hospitalId, id)).set(data).await()
        writeAudit(access.hospitalId, ExitAuditEvent.EXIT_INTERVIEW_SUBMITTED, "exitInterview", id, exit.employeeId, uid, "Confidential exit interview submitted")
        ExitInterviewResponse(id = id, hospitalId = access.hospitalId, exitId = exit.id, submitted = true, submittedAtIso = nowIso())
    }.onFailure { handleFirestoreError(it, OperationType.WRITE, "exit/submitExitInterview") }

    override suspend fun createClearanceItem(
        access: ExitCallerAccess,
        exit: EmployeeExitRecord,
        departmentName: String,
        description: String,
        mandatory: Boolean,
    ): Result<ExitClearanceItem> = runCatching {
        val uid = requireAuthUid(access)
        if (!access.canManage(HrPermissionKey.EXIT_CLEARANCE_MGMT)) {
            throw SecurityException("Missing exit clearance permission.")
        }
        val id = IdGenerator.newOperationId("clr")
        val data = hashMapOf<String, Any>(
            "hospitalId" to access.hospitalId,
            "exitId" to exit.id,
            "resignationApplicationId" to exit.resignationApplicationId,
            "employeeId" to exit.employeeId,
            "employeeName" to exit.employeeName,
            "employeeUserId" to exit.employeeUserId,
            "departmentName" to departmentName.trim(),
            "checklistDescription" to description.trim(),
            "mandatory" to mandatory,
            "status" to ClearanceStatus.PENDING.name,
            "remarks" to "",
            "clearedByUid" to "",
            "clearedAtIso" to "",
            "pendingFinancialDues" to "0.00",
            "createdByUid" to uid,
            "updatedByUid" to uid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        db.document(FirestorePaths.exitClearanceDoc(access.hospitalId, id)).set(data).await()
        ExitClearanceItem(id = id, hospitalId = access.hospitalId, exitId = exit.id, departmentName = departmentName.trim(), mandatory = mandatory)
    }.onFailure { handleFirestoreError(it, OperationType.WRITE, "exit/createClearanceItem") }

    override suspend fun updateClearanceItem(
        access: ExitCallerAccess,
        clearanceId: String,
        status: ClearanceStatus,
        remarks: String,
        pendingDues: String,
    ): Result<Unit> = runCatching {
        val uid = requireAuthUid(access)
        if (!access.canManage(HrPermissionKey.EXIT_CLEARANCE_MGMT)) {
            throw SecurityException("Missing exit clearance permission.")
        }
        if ((status == ClearanceStatus.REJECTED || status == ClearanceStatus.WAIVED) && remarks.trim().length < 3) {
            throw IllegalArgumentException("Remarks are mandatory when rejecting or waiving clearance.")
        }
        val ref = db.document(FirestorePaths.exitClearanceDoc(access.hospitalId, clearanceId))
        val item = ref.get().await().toObject(ExitClearanceItem::class.java) ?: throw IllegalStateException("Clearance item not found.")
        if (item.employeeUserId == uid) throw SecurityException("Self-clearance is prohibited.")
        ref.update(
            mapOf(
                "status" to status.name,
                "remarks" to remarks.trim(),
                "pendingFinancialDues" to ExitCalculationEngine.moneyString(ExitCalculationEngine.parseMoney(pendingDues)),
                "clearedByUid" to uid,
                "clearedAtIso" to nowIso(),
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        Unit
        writeAudit(access.hospitalId, ExitAuditEvent.CLEARANCE_UPDATED, "exitClearance", clearanceId, item.employeeId, uid, "${item.departmentName}: ${status.name}", remarks.trim())
    }.onFailure { handleFirestoreError(it, OperationType.WRITE, "exit/updateClearanceItem") }

    override suspend fun saveFinalSettlementDraft(
        access: ExitCallerAccess,
        exit: EmployeeExitRecord,
        earnings: List<SettlementLineItem>,
        deductions: List<SettlementLineItem>,
        pendingSalary: String,
        approvedOt: String,
        leaveDays: String,
        leaveAmount: String,
        loanRecovery: String,
        advanceRecovery: String,
        buyoutAmount: String,
        recoveredLoanIds: List<String>,
        remarks: String,
        existingSettlementId: String?,
    ): Result<FinalSettlementRecord> = runCatching {
        val uid = requireAuthUid(access)
        if (!access.canManage(HrPermissionKey.FINAL_SETTLEMENT_MGMT)) {
            throw SecurityException("Missing final settlement permission.")
        }
        val isNew = existingSettlementId.isNullOrBlank()
        val id = if (isNew) IdGenerator.newOperationId("fnf") else existingSettlementId!!
        val ref = db.document(FirestorePaths.finalSettlementDoc(access.hospitalId, id))
        if (!isNew) {
            val prev = ref.get().await().toObject(FinalSettlementRecord::class.java)
            if (prev?.parsedStatus()?.isImmutableSnapshot == true) {
                throw IllegalStateException("Finalized settlements are immutable. Create a linked adjustment record instead.")
            }
        }
        val totalE = earnings.fold(BigDecimal("0.00")) { acc, l -> acc + ExitCalculationEngine.parseMoney(l.amount) }
        val totalD = deductions.fold(BigDecimal("0.00")) { acc, l -> acc + ExitCalculationEngine.parseMoney(l.amount) }
        val net = totalE - totalD
        val num = "FNF-${todayIso().replace("-", "")}-${id.takeLast(5).uppercase(Locale.US)}"
        val data = hashMapOf<String, Any>(
            "hospitalId" to access.hospitalId,
            "settlementNumber" to num,
            "exitId" to exit.id,
            "resignationApplicationId" to exit.resignationApplicationId,
            "employeeId" to exit.employeeId,
            "employeeCode" to exit.employeeCode,
            "employeeName" to exit.employeeName,
            "employeeUserId" to exit.employeeUserId,
            "departmentId" to exit.departmentId,
            "currency" to ExitConstants.CURRENCY_INR,
            "calculationVersion" to ExitConstants.CALCULATION_VERSION,
            "lastWorkingDateIso" to exit.actualLastWorkingDateIso.ifBlank { exit.expectedLastWorkingDateIso },
            "policySnapshot" to exit.policySnapshot,
            "earnings" to earnings.map {
                mapOf("code" to it.code, "label" to it.label, "category" to it.category, "amount" to it.amount, "sourceRef" to it.sourceRef, "formulaNote" to it.formulaNote, "manualAdjustment" to it.manualAdjustment)
            },
            "deductions" to deductions.map {
                mapOf("code" to it.code, "label" to it.label, "category" to it.category, "amount" to it.amount, "sourceRef" to it.sourceRef, "formulaNote" to it.formulaNote, "manualAdjustment" to it.manualAdjustment)
            },
            "totalEarnings" to ExitCalculationEngine.moneyString(totalE),
            "totalDeductions" to ExitCalculationEngine.moneyString(totalD),
            "netPayable" to ExitCalculationEngine.moneyString(net),
            "pendingSalaryAmount" to pendingSalary,
            "approvedOtAmount" to approvedOt,
            "leaveEncashmentDays" to leaveDays,
            "leaveEncashmentAmount" to leaveAmount,
            "loanRecoveryAmount" to loanRecovery,
            "advanceRecoveryAmount" to advanceRecovery,
            "noticeBuyoutAmount" to buyoutAmount,
            "recoveredLoanIds" to recoveredLoanIds,
            "paidAmount" to "0.00",
            "paymentReference" to "",
            "paymentDateIso" to "",
            "adjustmentOfSettlementId" to "",
            "status" to FinalSettlementStatus.DRAFT.name,
            "remarks" to remarks.trim(),
            "bankTransferStatus" to ExitConstants.AUTO_BANK_TRANSFER_STATUS,
            "backendStatus" to ExitConstants.BACKEND_STATUS,
            "version" to 1,
            "updatedByUid" to uid,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (isNew) {
            data["hrApprovedByUid"] = ""
            data["hrApprovedAtIso"] = ""
            data["adminApprovedByUid"] = ""
            data["adminApprovedAtIso"] = ""
            data["finalizedByUid"] = ""
            data["finalizedAtIso"] = ""
            data["createdByUid"] = uid
            data["createdAt"] = FieldValue.serverTimestamp()
            ref.set(data).await()
        } else {
            ref.update(data).await()
        }
        db.document(FirestorePaths.employeeExitDoc(access.hospitalId, exit.id)).update(
            mapOf("finalSettlementId" to id, "finalSettlementStatus" to FinalSettlementStatus.DRAFT.name, "updatedByUid" to uid, "updatedAt" to FieldValue.serverTimestamp()),
        ).await()
        writeAudit(access.hospitalId, ExitAuditEvent.FINAL_SETTLEMENT_CREATED, "finalSettlement", id, exit.employeeId, uid, "Settlement draft $num saved (Net ${ExitCalculationEngine.moneyString(net)})")
        FinalSettlementRecord(id = id, hospitalId = access.hospitalId, settlementNumber = num, exitId = exit.id, employeeId = exit.employeeId, netPayable = ExitCalculationEngine.moneyString(net), status = FinalSettlementStatus.DRAFT.name)
    }.onFailure { handleFirestoreError(it, OperationType.WRITE, "exit/saveFinalSettlementDraft") }

    override suspend fun transitionSettlementStatus(
        access: ExitCallerAccess,
        settlementId: String,
        targetStatus: FinalSettlementStatus,
        remarks: String,
        paidAmount: String,
        paymentRef: String,
    ): Result<Unit> = runCatching {
        val uid = requireAuthUid(access)
        if (!access.canManage(HrPermissionKey.FINAL_SETTLEMENT_MGMT)) {
            throw SecurityException("Missing final settlement permission.")
        }
        val ref = db.document(FirestorePaths.finalSettlementDoc(access.hospitalId, settlementId))
        var empId = ""
        var empUserId = ""
        var exitId = ""
        db.runTransaction { tx ->
            val st = tx.get(ref).toObject(FinalSettlementRecord::class.java)
                ?: throw IllegalStateException("Settlement not found.")
            if (st.employeeUserId == uid) throw SecurityException("Self-approval of settlement is prohibited.")
            val current = st.parsedStatus()
            if (current.isImmutableSnapshot && targetStatus !in setOf(FinalSettlementStatus.PARTIALLY_PAID, FinalSettlementStatus.PAID)) {
                throw IllegalStateException("Finalized settlements are immutable and cannot revert to ${targetStatus.name}.")
            }
            empId = st.employeeId
            empUserId = st.employeeUserId
            exitId = st.exitId
            val updates = hashMapOf<String, Any>(
                "status" to targetStatus.name,
                "remarks" to remarks.trim().ifBlank { st.remarks },
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            when (targetStatus) {
                FinalSettlementStatus.PENDING_ADMIN_APPROVAL -> {
                    updates["hrApprovedByUid"] = uid
                    updates["hrApprovedAtIso"] = nowIso()
                }
                FinalSettlementStatus.APPROVED -> {
                    updates["adminApprovedByUid"] = uid
                    updates["adminApprovedAtIso"] = nowIso()
                }
                FinalSettlementStatus.FINALIZED -> {
                    updates["finalizedByUid"] = uid
                    updates["finalizedAtIso"] = nowIso()
                }
                FinalSettlementStatus.PARTIALLY_PAID, FinalSettlementStatus.PAID -> {
                    updates["paidAmount"] = ExitCalculationEngine.moneyString(ExitCalculationEngine.parseMoney(paidAmount))
                    updates["paymentReference"] = paymentRef.trim()
                    updates["paymentDateIso"] = todayIso()
                }
                else -> Unit
            }
            tx.update(ref, updates)
            if (exitId.isNotBlank()) {
                tx.update(
                    db.document(FirestorePaths.employeeExitDoc(access.hospitalId, exitId)),
                    mapOf("finalSettlementStatus" to targetStatus.name, "updatedByUid" to uid, "updatedAt" to FieldValue.serverTimestamp()),
                )
            }
        }.await()
        if (targetStatus == FinalSettlementStatus.FINALIZED) {
            writeAudit(access.hospitalId, ExitAuditEvent.FINAL_SETTLEMENT_FINALIZED, "finalSettlement", settlementId, empId, uid, "Settlement finalized & locked")
            writeNotification(access.hospitalId, empUserId, "Final Settlement Finalized", "Your Full & Final Settlement statement is now finalized.")
        }
    }.onFailure { handleFirestoreError(it, OperationType.WRITE, "exit/transitionSettlementStatus") }

    override suspend fun recordExitDocument(
        access: ExitCallerAccess,
        exit: EmployeeExitRecord,
        docType: ExitDocumentType,
        documentNumber: String,
        signatoryLabel: String,
        sha256: String,
        localFileName: String,
        snapshotSummary: Map<String, String>,
    ): Result<ExitDocumentRecord> = runCatching {
        val uid = requireAuthUid(access)
        if (!access.canManage(HrPermissionKey.EXIT_DOCUMENT_MGMT)) {
            throw SecurityException("Missing exit document permission.")
        }
        if (docType.requiresFinalizedExit && exit.exitStatus != ResignationStatus.COMPLETED.name &&
            docType != ExitDocumentType.FULL_FINAL_SETTLEMENT_STATEMENT
        ) {
            throw IllegalStateException("${docType.label} cannot be issued before exit clearances are completed.")
        }
        val id = IdGenerator.newOperationId("exdoc")
        val data = hashMapOf<String, Any>(
            "hospitalId" to access.hospitalId,
            "exitId" to exit.id,
            "resignationApplicationId" to exit.resignationApplicationId,
            "employeeId" to exit.employeeId,
            "employeeCode" to exit.employeeCode,
            "employeeName" to exit.employeeName,
            "employeeUserId" to exit.employeeUserId,
            "documentType" to docType.name,
            "documentNumber" to documentNumber,
            "title" to docType.label,
            "issuedDateIso" to todayIso(),
            "issuedByUid" to uid,
            "signatoryLabel" to signatoryLabel,
            "sha256Checksum" to sha256,
            "localFileName" to localFileName,
            "storageStatus" to ExitConstants.STORAGE_STATUS,
            "version" to 1,
            "snapshotSummary" to snapshotSummary,
            "createdByUid" to uid,
            "updatedByUid" to uid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        db.document(FirestorePaths.exitDocumentDoc(access.hospitalId, id)).set(data).await()
        writeAudit(access.hospitalId, ExitAuditEvent.EXIT_DOCUMENT_GENERATED, "exitDocument", id, exit.employeeId, uid, "Generated ${docType.label}")
        writeNotification(access.hospitalId, exit.employeeUserId, "Exit Document Issued", "${docType.label} is available in your Exit Documents.")
        ExitDocumentRecord(id = id, hospitalId = access.hospitalId, exitId = exit.id, documentType = docType.name, documentNumber = documentNumber, title = docType.label, sha256Checksum = sha256, localFileName = localFileName)
    }.onFailure { handleFirestoreError(it, OperationType.WRITE, "exit/recordExitDocument") }

    override suspend fun completeEmployeeExit(
        access: ExitCallerAccess,
        exitId: String,
        actualLwdIso: String,
        completionDateIso: String,
        handovers: List<HandoverTask>,
        assets: List<AssetReturnRecord>,
        interview: ExitInterviewResponse?,
        clearances: List<ExitClearanceItem>,
    ): Result<Unit> = runCatching {
        val uid = requireAuthUid(access)
        if (!access.canManage(HrPermissionKey.RESIGNATION_APPROVAL_MGMT)) {
            throw SecurityException("Missing resignation approval permission to complete exit.")
        }
        val exitRef = db.document(FirestorePaths.employeeExitDoc(access.hospitalId, exitId))
        var targetEmpId = ""
        var targetUserId = ""
        db.runTransaction { tx ->
            val exit = tx.get(exitRef).toObject(EmployeeExitRecord::class.java)
                ?: throw IllegalStateException("Exit record not found.")
            val gate = ExitCalculationEngine.evaluateExitCompletionGate(exit, handovers, assets, interview, clearances)
            if (!gate.canComplete) throw IllegalStateException(gate.blockingReasons.joinToString(" "))
            targetEmpId = exit.employeeId
            targetUserId = exit.employeeUserId
            val lwd = actualLwdIso.ifBlank { exit.expectedLastWorkingDateIso }
            val doneDate = completionDateIso.ifBlank { todayIso() }
            tx.update(
                exitRef,
                mapOf(
                    "exitStatus" to ResignationStatus.COMPLETED.name,
                    "actualLastWorkingDateIso" to lwd,
                    "exitCompletionDateIso" to doneDate,
                    "handoverCompleted" to true,
                    "assetReturnCompleted" to true,
                    "exitInterviewCompleted" to (interview?.submitted == true || !exit.exitInterviewMandatory),
                    "noDuesCompleted" to true,
                    "completedByUid" to uid,
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            tx.update(
                db.document(FirestorePaths.resignationApplicationDoc(access.hospitalId, exit.resignationApplicationId)),
                mapOf("status" to ResignationStatus.COMPLETED.name, "confirmedLastWorkingDateIso" to lwd, "updatedByUid" to uid, "updatedAt" to FieldValue.serverTimestamp()),
            )
            // Only at exit completion: transition Employee to EXITED & inactive (preserves record & Auth identity)
            tx.update(
                db.document(FirestorePaths.employeeDoc(access.hospitalId, exit.employeeId)),
                mapOf(
                    "employmentStatus" to EmploymentStatus.EXITED.name,
                    "active" to false,
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
        }.await()
        writeAudit(access.hospitalId, ExitAuditEvent.EMPLOYEE_EXIT_COMPLETED, "employeeExit", exitId, targetEmpId, uid, "Employee exit completed & status marked EXITED")
        writeNotification(access.hospitalId, targetUserId, "Exit Completed", "Your exit process has been completed. You can download your final documents.")
    }.onFailure { handleFirestoreError(it, OperationType.WRITE, "exit/completeEmployeeExit") }

    override suspend fun reinstateEmployee(
        access: ExitCallerAccess,
        exitId: String,
        reason: String,
    ): Result<Unit> = runCatching {
        val uid = requireAuthUid(access)
        if (!access.canManage(HrPermissionKey.RESIGNATION_APPROVAL_MGMT)) {
            throw SecurityException("Only authorized Admin/HR can reinstate an exited employee.")
        }
        if (reason.trim().length < 5) throw IllegalArgumentException("Reinstatement reason is mandatory.")
        val exitRef = db.document(FirestorePaths.employeeExitDoc(access.hospitalId, exitId))
        var empId = ""
        db.runTransaction { tx ->
            val exit = tx.get(exitRef).toObject(EmployeeExitRecord::class.java)
                ?: throw IllegalStateException("Exit record not found.")
            empId = exit.employeeId
            tx.update(
                exitRef,
                mapOf(
                    "reinstated" to true,
                    "reinstatedByUid" to uid,
                    "reinstatedAtIso" to nowIso(),
                    "reinstatementReason" to reason.trim(),
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            tx.update(
                db.document(FirestorePaths.employeeDoc(access.hospitalId, exit.employeeId)),
                mapOf(
                    "employmentStatus" to EmploymentStatus.ACTIVE.name,
                    "active" to true,
                    "rejoinedAtIso" to todayIso(),
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
        }.await()
        writeAudit(access.hospitalId, ExitAuditEvent.EMPLOYEE_REINSTATED, "employeeExit", exitId, empId, uid, "Employee reinstated", reason.trim())
    }.onFailure { handleFirestoreError(it, OperationType.WRITE, "exit/reinstateEmployee") }
}
