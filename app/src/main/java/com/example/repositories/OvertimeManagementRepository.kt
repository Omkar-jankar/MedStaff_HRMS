package com.example.repositories

import com.example.data.remote.FirestorePaths
import com.example.data.remote.OperationType
import com.example.domain.usecase.OvertimeManagementPolicy
import com.example.models.Employee
import com.example.models.HrAccount
import com.example.models.HrPermissions
import com.example.models.OvertimeAggregateStats
import com.example.models.OvertimeApplication
import com.example.models.OvertimeApplicationFormInput
import com.example.models.OvertimeAssignment
import com.example.models.OvertimeAssignmentFormInput
import com.example.models.OvertimeAuditEventType
import com.example.models.OvertimeCalculationResult
import com.example.models.OvertimeCategory
import com.example.models.OvertimeHistoryEntry
import com.example.models.OvertimeHospitalConfig
import com.example.models.OvertimeNotificationCategory
import com.example.models.OvertimePolicy
import com.example.models.OvertimePolicyFormInput
import com.example.models.OvertimeRateConfig
import com.example.models.OvertimeRateFormInput
import com.example.models.OvertimeRequestStatus
import com.example.models.PayrollRecord
import com.example.models.ShiftDefinition
import com.example.models.SupportingDocStatus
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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

data class OvertimeCallerAccess(
    val uid: String = "",
    val role: UserRole = UserRole.EMPLOYEE,
    val isAdmin: Boolean = false,
    val canManagePolicies: Boolean = false,
    val canManageRequests: Boolean = false,
    val canApprove: Boolean = false,
    val canAssign: Boolean = false,
    val canManageRates: Boolean = false,
    val canViewReports: Boolean = false,
    val canViewAmounts: Boolean = false,
) {
    val canOpenAdminWorkspace: Boolean
        get() = isAdmin || canManagePolicies || canManageRequests || canApprove || canAssign || canManageRates || canViewReports
}

interface OvertimeManagementRepository {
    suspend fun fetchCallerAccess(hospitalId: String): Result<OvertimeCallerAccess>

    fun observeConfig(hospitalId: String): Flow<OvertimeHospitalConfig>
    suspend fun saveConfig(hospitalId: String, config: OvertimeHospitalConfig, actorLabel: String): Result<OvertimeHospitalConfig>

    fun observePolicies(hospitalId: String): Flow<List<OvertimePolicy>>
    suspend fun savePolicy(
        hospitalId: String,
        input: OvertimePolicyFormInput,
        existingPolicies: List<OvertimePolicy>,
        actorLabel: String,
    ): Result<OvertimePolicy>

    fun observeRates(hospitalId: String): Flow<List<OvertimeRateConfig>>
    suspend fun saveRate(
        hospitalId: String,
        input: OvertimeRateFormInput,
        currency: String,
        existingRates: List<OvertimeRateConfig>,
        actorLabel: String,
    ): Result<OvertimeRateConfig>

    fun observeAllRequests(hospitalId: String): Flow<List<OvertimeApplication>>
    fun observeMyRequests(hospitalId: String, userId: String): Flow<List<OvertimeApplication>>
    fun observeAssignments(hospitalId: String): Flow<List<OvertimeAssignment>>
    fun observeMyAssignments(hospitalId: String, userId: String): Flow<List<OvertimeAssignment>>
    fun observeRequestHistory(hospitalId: String, requestId: String): Flow<List<OvertimeHistoryEntry>>
    fun observeAggregateStats(hospitalId: String): Flow<OvertimeAggregateStats>

    suspend fun refreshAggregateStats(
        hospitalId: String,
        requests: List<OvertimeApplication>,
        policies: List<OvertimePolicy>,
        monthPrefix: String,
    ): Result<OvertimeAggregateStats>

    suspend fun submitOtRequest(
        hospitalId: String,
        employee: Employee,
        policy: OvertimePolicy,
        rate: OvertimeRateConfig?,
        shift: ShiftDefinition?,
        input: OvertimeApplicationFormInput,
        category: OvertimeCategory,
        calculation: OvertimeCalculationResult,
        existingRequests: List<OvertimeApplication>,
        config: OvertimeHospitalConfig,
        todayIso: String,
        hasLeaveConflict: Boolean,
        hasWeeklyOffConflict: Boolean,
        hasHolidayConflict: Boolean,
        attendanceId: String?,
        dutyRosterId: String?,
        actorLabel: String,
    ): Result<OvertimeApplication>

    suspend fun assignOvertimeBulk(
        hospitalId: String,
        employees: List<Employee>,
        input: OvertimeAssignmentFormInput,
        shift: ShiftDefinition?,
        categoryForEmployee: (Employee) -> OvertimeCategory,
        conflictsForEmployee: (Employee) -> Triple<Boolean, Boolean, Boolean>,
        existingAssignments: List<OvertimeAssignment>,
        actorLabel: String,
    ): Result<Int>

    suspend fun hrVerifyOrApprove(
        hospitalId: String,
        request: OvertimeApplication,
        remarks: String,
        config: OvertimeHospitalConfig,
        actorLabel: String,
    ): Result<OvertimeRequestStatus>

    suspend fun adminApprove(
        hospitalId: String,
        request: OvertimeApplication,
        remarks: String,
        approvedMinutesOverride: Int?,
        config: OvertimeHospitalConfig,
        actorLabel: String,
    ): Result<OvertimeRequestStatus>

    suspend fun rejectRequest(
        hospitalId: String,
        request: OvertimeApplication,
        remarks: String,
        actorLabel: String,
    ): Result<Unit>

    suspend fun cancelRequest(
        hospitalId: String,
        request: OvertimeApplication,
        reason: String,
        config: OvertimeHospitalConfig,
        actorLabel: String,
        isManagerAction: Boolean,
    ): Result<Unit>
}

class FirebaseOvertimeManagementRepository(
    db: FirebaseFirestore,
    auth: FirebaseAuth,
) : BaseHospitalRepository(db, auth), OvertimeManagementRepository {

    override suspend fun fetchCallerAccess(hospitalId: String): Result<OvertimeCallerAccess> =
        executeFirestoreCall(OperationType.GET, FirestorePaths.hospitalDoc(hospitalId)) {
            val hId = requireHospitalId(hospitalId)
            val uid = requireUserId()
            val userSnap = db.document(FirestorePaths.userDoc(uid)).get(Source.SERVER).await()
            val role = UserRole.fromRaw(userSnap.getString("role"))
            if (role == UserRole.HOSPITAL_ADMIN) {
                return@executeFirestoreCall OvertimeCallerAccess(
                    uid = uid,
                    role = role,
                    isAdmin = true,
                    canManagePolicies = true,
                    canManageRequests = true,
                    canApprove = true,
                    canAssign = true,
                    canManageRates = true,
                    canViewReports = true,
                    canViewAmounts = true,
                )
            }
            if (role == UserRole.HR_MANAGER) {
                val hrSnap = db.document(FirestorePaths.hrAccountDoc(hId, uid)).get(Source.SERVER).await()
                val hr = hrSnap.toObject(HrAccount::class.java)
                val perms = if (hr != null && hr.active && hr.status == "ACTIVE") {
                    HrPermissions.fromMap(hr.permissions)
                } else {
                    HrPermissions()
                }
                return@executeFirestoreCall OvertimeCallerAccess(
                    uid = uid,
                    role = role,
                    isAdmin = false,
                    canManagePolicies = perms.overtimePolicyMgmt,
                    canManageRequests = perms.overtimeRequestMgmt,
                    canApprove = perms.overtimeApprovalMgmt,
                    canAssign = perms.overtimeAssignmentMgmt,
                    canManageRates = perms.overtimeRateMgmt,
                    canViewReports = perms.overtimeReportView,
                    canViewAmounts = perms.overtimeRateMgmt || perms.payrollView || perms.overtimeReportView,
                )
            }
            OvertimeCallerAccess(uid = uid, role = role)
        }

    override fun observeConfig(hospitalId: String): Flow<OvertimeHospitalConfig> {
        val hId = hospitalId.trim()
        if (hId.isEmpty()) return flowOf(OvertimeHospitalConfig())
        return db.document(FirestorePaths.overtimeConfigDoc(hId))
            .snapshots()
            .map { snap -> snap.toObject(OvertimeHospitalConfig::class.java) ?: OvertimeHospitalConfig(hospitalId = hId) }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(OvertimeHospitalConfig(hospitalId = hId))
            }
    }

    override suspend fun saveConfig(
        hospitalId: String,
        config: OvertimeHospitalConfig,
        actorLabel: String,
    ): Result<OvertimeHospitalConfig> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.overtimeConfigDoc(hospitalId)) {
            val hId = requireHospitalId(hospitalId)
            val uid = requireUserId()
            val saved = config.copy(
                hospitalId = hId,
                payrollSyncStatus = "PENDING_BACKEND_VALIDATION",
                updatedByUid = uid,
            )
            db.document(FirestorePaths.overtimeConfigDoc(hId)).set(
                mapOf(
                    "hospitalId" to hId,
                    "approvalMode" to saved.approvalMode,
                    "requireSeparationOfDuties" to saved.requireSeparationOfDuties,
                    "allowEmployeeCancelPending" to saved.allowEmployeeCancelPending,
                    "allowEmployeeViewAmount" to saved.allowEmployeeViewAmount,
                    "currencyCode" to saved.currencyCode.ifBlank { "INR" }.uppercase(),
                    "roundingIncrementMinutes" to saved.roundingIncrementMinutes.coerceIn(1, 60),
                    "monthlyHoursReference" to saved.monthlyHoursReference.coerceIn(1, 744),
                    "payrollSyncStatus" to "PENDING_BACKEND_VALIDATION",
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            writeAudit(hId, uid, "HOSPITAL_ADMIN", actorLabel, OvertimeAuditEventType.OT_POLICY_UPDATED.name, "OT_CONFIG", "default", "Updated OT workflow (${saved.approvalMode})")
            saved
        }

    override fun observePolicies(hospitalId: String): Flow<List<OvertimePolicy>> {
        val hId = hospitalId.trim()
        if (hId.isEmpty()) return flowOf(emptyList())
        return db.collection(FirestorePaths.overtimePolicies(hId))
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(OvertimePolicy::class.java)?.copy(id = it.id) } }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override suspend fun savePolicy(
        hospitalId: String,
        input: OvertimePolicyFormInput,
        existingPolicies: List<OvertimePolicy>,
        actorLabel: String,
    ): Result<OvertimePolicy> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.overtimePolicies(hospitalId)) {
            val hId = requireHospitalId(hospitalId)
            val uid = requireUserId()
            val err = OvertimeManagementPolicy.validatePolicyInput(input, existingPolicies)
            require(err == null) { err.orEmpty() }

            val isEdit = !input.id.isNullOrBlank()
            val policyId = input.id?.trim().takeUnless { it.isNullOrBlank() } ?: IdGenerator.newOperationId("otp")
            val prevVersion = existingPolicies.firstOrNull { it.id == policyId }?.version ?: 0
            val nextVersion = if (isEdit) prevVersion + 1 else 1
            val status = if (input.active) "ACTIVE" else "INACTIVE"
            val docRef = db.document(FirestorePaths.overtimePolicyDoc(hId, policyId))
            val data = mutableMapOf<String, Any?>(
                "hospitalId" to hId,
                "policyName" to input.policyName.trim(),
                "description" to input.description.trim().take(300),
                "version" to nextVersion,
                "applicableDepartments" to input.applicableDepartments,
                "applicableDesignations" to input.applicableDesignations,
                "applicableEmploymentTypes" to input.applicableEmploymentTypes,
                "applicableEmployeeIds" to input.applicableEmployeeIds,
                "normalDayOTEnabled" to input.normalDayOTEnabled,
                "weeklyOffOTEnabled" to input.weeklyOffOTEnabled,
                "holidayOTEnabled" to input.holidayOTEnabled,
                "minimumOTMinutes" to (input.minimumOTMinutes.toIntOrNull() ?: 30),
                "maximumOTMinutesPerDay" to (input.maximumOTMinutesPerDay.toIntOrNull() ?: 240),
                "maximumOTHoursPerMonth" to (input.maximumOTHoursPerMonth.toIntOrNull() ?: 50),
                "maximumConsecutiveOTDays" to (input.maximumConsecutiveOTDays.toIntOrNull() ?: 6),
                "roundingMinutes" to (input.roundingMinutes.toIntOrNull() ?: 15),
                "deductUnpaidBreaks" to input.deductUnpaidBreaks,
                "approvalWorkflow" to input.approvalWorkflow.name,
                "calculationMethod" to input.calculationMethod.name,
                "customFormulaMultiplier" to input.customFormulaMultiplier.trim().ifBlank { "1.0" },
                "customFormulaFlatPaise" to (input.customFormulaFlatPaise.toLongOrNull() ?: 0L).coerceAtLeast(0L),
                "effectiveFrom" to input.effectiveFrom.trim(),
                "effectiveTo" to input.effectiveTo.trim(),
                "policyStatus" to status,
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (!isEdit) {
                data["createdByUid"] = uid
                data["createdAt"] = FieldValue.serverTimestamp()
            }
            docRef.set(data, com.google.firebase.firestore.SetOptions.merge()).await()
            writeAudit(
                hId, uid, "MANAGER", actorLabel,
                if (isEdit) OvertimeAuditEventType.OT_POLICY_UPDATED.name else OvertimeAuditEventType.OT_POLICY_CREATED.name,
                "OT_POLICY", policyId,
                "${input.policyName.trim()} v$nextVersion ($status)",
            )
            OvertimePolicy(
                id = policyId,
                hospitalId = hId,
                policyName = input.policyName.trim(),
                description = input.description.trim(),
                version = nextVersion,
                applicableDepartments = input.applicableDepartments,
                applicableDesignations = input.applicableDesignations,
                applicableEmploymentTypes = input.applicableEmploymentTypes,
                applicableEmployeeIds = input.applicableEmployeeIds,
                normalDayOTEnabled = input.normalDayOTEnabled,
                weeklyOffOTEnabled = input.weeklyOffOTEnabled,
                holidayOTEnabled = input.holidayOTEnabled,
                minimumOTMinutes = input.minimumOTMinutes.toIntOrNull() ?: 30,
                maximumOTMinutesPerDay = input.maximumOTMinutesPerDay.toIntOrNull() ?: 240,
                maximumOTHoursPerMonth = input.maximumOTHoursPerMonth.toIntOrNull() ?: 50,
                maximumConsecutiveOTDays = input.maximumConsecutiveOTDays.toIntOrNull() ?: 6,
                roundingMinutes = input.roundingMinutes.toIntOrNull() ?: 15,
                deductUnpaidBreaks = input.deductUnpaidBreaks,
                approvalWorkflow = input.approvalWorkflow.name,
                calculationMethod = input.calculationMethod.name,
                effectiveFrom = input.effectiveFrom.trim(),
                effectiveTo = input.effectiveTo.trim(),
                policyStatus = status,
                updatedByUid = uid,
            )
        }

    override fun observeRates(hospitalId: String): Flow<List<OvertimeRateConfig>> {
        val hId = hospitalId.trim()
        if (hId.isEmpty()) return flowOf(emptyList())
        return db.collection(FirestorePaths.overtimeRates(hId))
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(OvertimeRateConfig::class.java)?.copy(id = it.id) } }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override suspend fun saveRate(
        hospitalId: String,
        input: OvertimeRateFormInput,
        currency: String,
        existingRates: List<OvertimeRateConfig>,
        actorLabel: String,
    ): Result<OvertimeRateConfig> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.overtimeRates(hospitalId)) {
            val hId = requireHospitalId(hospitalId)
            val uid = requireUserId()
            val err = OvertimeManagementPolicy.validateRateInput(input, existingRates)
            require(err == null) { err.orEmpty() }
            val isEdit = !input.id.isNullOrBlank()
            val rateId = input.id?.trim().takeUnless { it.isNullOrBlank() } ?: IdGenerator.newOperationId("otr")
            val paise = OvertimeManagementPolicy.parseRupeesToPaise(input.hourlyRateRupees)
            val status = if (input.active) "ACTIVE" else "INACTIVE"
            val data = mutableMapOf<String, Any?>(
                "hospitalId" to hId,
                "label" to input.label.trim(),
                "category" to input.category.name,
                "departmentId" to input.departmentId.trim().ifBlank { null },
                "designationId" to input.designationId.trim().ifBlank { null },
                "employeeId" to input.employeeId.trim().ifBlank { null },
                "hourlyRatePaise" to paise,
                "multiplierDecimal" to input.multiplierDecimal.trim().ifBlank { "1.00" },
                "currency" to currency.ifBlank { "INR" }.uppercase(),
                "effectiveFrom" to input.effectiveFrom.trim(),
                "effectiveTo" to input.effectiveTo.trim(),
                "status" to status,
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (!isEdit) {
                data["createdByUid"] = uid
                data["createdAt"] = FieldValue.serverTimestamp()
            }
            db.document(FirestorePaths.overtimeRateDoc(hId, rateId))
                .set(data, com.google.firebase.firestore.SetOptions.merge())
                .await()
            writeAudit(hId, uid, "MANAGER", actorLabel, OvertimeAuditEventType.OT_POLICY_UPDATED.name, "OT_RATE", rateId, "${input.label.trim()} (${input.category.name})")
            OvertimeRateConfig(
                id = rateId,
                hospitalId = hId,
                label = input.label.trim(),
                category = input.category.name,
                departmentId = input.departmentId.trim().ifBlank { null },
                designationId = input.designationId.trim().ifBlank { null },
                employeeId = input.employeeId.trim().ifBlank { null },
                hourlyRatePaise = paise,
                multiplierDecimal = input.multiplierDecimal.trim().ifBlank { "1.00" },
                currency = currency.ifBlank { "INR" }.uppercase(),
                effectiveFrom = input.effectiveFrom.trim(),
                effectiveTo = input.effectiveTo.trim(),
                status = status,
                updatedByUid = uid,
            )
        }

    override fun observeAllRequests(hospitalId: String): Flow<List<OvertimeApplication>> {
        val hId = hospitalId.trim()
        if (hId.isEmpty()) return flowOf(emptyList())
        return db.collection(FirestorePaths.overtimeRequests(hId))
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(OvertimeApplication::class.java)?.copy(id = it.id) } }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override fun observeMyRequests(hospitalId: String, userId: String): Flow<List<OvertimeApplication>> {
        val hId = hospitalId.trim()
        val uId = userId.trim()
        if (hId.isEmpty() || uId.isEmpty()) return flowOf(emptyList())
        return db.collection(FirestorePaths.overtimeRequests(hId))
            .whereEqualTo("employeeUserId", uId)
            .orderBy("otDate", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(OvertimeApplication::class.java)?.copy(id = it.id) } }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override fun observeAssignments(hospitalId: String): Flow<List<OvertimeAssignment>> {
        val hId = hospitalId.trim()
        if (hId.isEmpty()) return flowOf(emptyList())
        return db.collection(FirestorePaths.overtimeAssignments(hId))
            .orderBy("otDate", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(OvertimeAssignment::class.java)?.copy(id = it.id) } }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override fun observeMyAssignments(hospitalId: String, userId: String): Flow<List<OvertimeAssignment>> {
        val hId = hospitalId.trim()
        val uId = userId.trim()
        if (hId.isEmpty() || uId.isEmpty()) return flowOf(emptyList())
        return db.collection(FirestorePaths.overtimeAssignments(hId))
            .whereEqualTo("employeeUserId", uId)
            .orderBy("otDate", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(OvertimeAssignment::class.java)?.copy(id = it.id) } }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override fun observeRequestHistory(hospitalId: String, requestId: String): Flow<List<OvertimeHistoryEntry>> {
        val hId = hospitalId.trim()
        val rId = requestId.trim()
        if (hId.isEmpty() || rId.isEmpty()) return flowOf(emptyList())
        return db.collection(FirestorePaths.overtimeHistory(hId))
            .whereEqualTo("requestId", rId)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(OvertimeHistoryEntry::class.java)?.copy(id = it.id) } }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override fun observeAggregateStats(hospitalId: String): Flow<OvertimeAggregateStats> {
        val hId = hospitalId.trim()
        if (hId.isEmpty()) return flowOf(OvertimeAggregateStats())
        return db.document(FirestorePaths.overtimeStatsDoc(hId))
            .snapshots()
            .map { snap -> snap.toObject(OvertimeAggregateStats::class.java) ?: OvertimeAggregateStats() }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(OvertimeAggregateStats())
            }
    }

    override suspend fun refreshAggregateStats(
        hospitalId: String,
        requests: List<OvertimeApplication>,
        policies: List<OvertimePolicy>,
        monthPrefix: String,
    ): Result<OvertimeAggregateStats> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.overtimeStatsDoc(hospitalId)) {
            val hId = requireHospitalId(hospitalId)
            val m = OvertimeManagementPolicy.buildMetrics(requests, monthPrefix)
            val stats = OvertimeAggregateStats(
                totalRequests = m.totalRequests,
                pendingHrVerification = m.pendingHrVerification,
                pendingAdminApproval = m.pendingAdminApproval,
                approvedRequests = requests.count { it.parsedStatus().isPayrollEligible() },
                rejectedRequests = m.rejectedRequests,
                approvedMinutesTotal = m.approvedMinutes,
                activePolicies = policies.count { it.isActive() },
            )
            db.document(FirestorePaths.overtimeStatsDoc(hId)).set(
                mapOf(
                    "totalRequests" to stats.totalRequests,
                    "pendingHrVerification" to stats.pendingHrVerification,
                    "pendingAdminApproval" to stats.pendingAdminApproval,
                    "approvedRequests" to stats.approvedRequests,
                    "rejectedRequests" to stats.rejectedRequests,
                    "approvedMinutesTotal" to stats.approvedMinutesTotal,
                    "activePolicies" to stats.activePolicies,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            stats
        }

    override suspend fun submitOtRequest(
        hospitalId: String,
        employee: Employee,
        policy: OvertimePolicy,
        rate: OvertimeRateConfig?,
        shift: ShiftDefinition?,
        input: OvertimeApplicationFormInput,
        category: OvertimeCategory,
        calculation: OvertimeCalculationResult,
        existingRequests: List<OvertimeApplication>,
        config: OvertimeHospitalConfig,
        todayIso: String,
        hasLeaveConflict: Boolean,
        hasWeeklyOffConflict: Boolean,
        hasHolidayConflict: Boolean,
        attendanceId: String?,
        dutyRosterId: String?,
        actorLabel: String,
    ): Result<OvertimeApplication> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.overtimeRequests(hospitalId)) {
            val hId = requireHospitalId(hospitalId)
            val uid = requireUserId()
            val err = OvertimeManagementPolicy.validateOtApplication(
                employee = employee,
                callerUid = uid,
                hospitalId = hId,
                policy = policy,
                input = input,
                category = category,
                existingRequests = existingRequests,
            )
            require(err == null) { err.orEmpty() }

            val reqId = IdGenerator.newOperationId("otq")
            val opId = IdGenerator.newOperationId("opo")
            val mode = policy.parsedApprovalMode()
            val initialStatus = OvertimeManagementPolicy.initialSubmittedStatus(mode)
            val stage = if (initialStatus == OvertimeRequestStatus.PENDING_HR_VERIFICATION) "HR_VERIFICATION" else "ADMIN_APPROVAL"
            val docStatus = if (input.supportingDocument != null) SupportingDocStatus.PENDING_STORAGE.name else SupportingDocStatus.NONE.name
            val histId = IdGenerator.newOperationId("oth")

            db.runTransaction { tx ->
                tx.set(
                    db.document(FirestorePaths.overtimeRequestDoc(hId, reqId)),
                    mapOf(
                        "hospitalId" to hId,
                        "employeeId" to employee.id,
                        "employeeUserId" to uid,
                        "employeeCode" to employee.employeeCode,
                        "employeeName" to employee.fullName,
                        "departmentId" to employee.departmentId,
                        "designationId" to employee.designationId,
                        "attendanceId" to attendanceId,
                        "shiftId" to (shift?.id ?: input.shiftId.ifBlank { null }),
                        "shiftName" to shift?.name,
                        "dutyRosterId" to dutyRosterId,
                        "policyId" to policy.id,
                        "policyVersion" to policy.version,
                        "rateId" to rate?.id,
                        "otCategory" to category.name,
                        "otDate" to input.otDate.trim(),
                        "requestedStartTime" to input.startTime.trim(),
                        "requestedEndTime" to input.endTime.trim(),
                        "overnight" to calculation.overnight,
                        "unpaidBreakMinutes" to calculation.unpaidBreakMinutes,
                        "requestedMinutes" to calculation.requestedMinutes,
                        "actualMinutes" to calculation.actualMinutes,
                        "approvedMinutes" to 0,
                        "billableMinutes" to calculation.billableMinutes,
                        "reason" to input.reason.trim().take(300),
                        "workDescription" to input.workDescription.trim().take(500),
                        "supportingDocument" to input.supportingDocument?.let {
                            mapOf(
                                "fileName" to it.fileName,
                                "mimeType" to it.mimeType,
                                "fileSizeBytes" to it.fileSizeBytes,
                                "category" to it.category,
                                "storageStatus" to SupportingDocStatus.PENDING_STORAGE.name,
                            )
                        },
                        "documentStatus" to docStatus,
                        "evidenceStatus" to calculation.evidenceStatus.name,
                        "requestStatus" to initialStatus.name,
                        "approvalModeSnapshot" to mode.name,
                        "currentApprovalStage" to stage,
                        "calculationMethod" to calculation.method.name,
                        "hourlyRatePaiseSnapshot" to calculation.hourlyRatePaise,
                        "multiplierSnapshot" to calculation.multiplierDecimal,
                        "calculatedAmountPaise" to calculation.amountPaise,
                        "currency" to calculation.currency,
                        "calculationStatus" to "ESTIMATED_PENDING_APPROVAL",
                        "calculationBreakdown" to calculation.breakdown,
                        "hasLeaveConflict" to hasLeaveConflict,
                        "hasWeeklyOffConflict" to hasWeeklyOffConflict,
                        "hasHolidayConflict" to hasHolidayConflict,
                        "submittedByUid" to uid,
                        "submittedAtIso" to todayIso,
                        "payrollImpactStatus" to "NOT_FINALIZED",
                        "payrollProcessed" to false,
                        "validationStatus" to "PENDING_BACKEND_VALIDATION",
                        "clientOperationId" to opId,
                        "submittedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                tx.set(
                    db.document(FirestorePaths.overtimeHistoryDoc(hId, histId)),
                    mapOf(
                        "hospitalId" to hId,
                        "requestId" to reqId,
                        "action" to "SUBMITTED",
                        "newStatus" to initialStatus.name,
                        "remarks" to input.reason.trim().take(240),
                        "amountPaiseSnapshot" to calculation.amountPaise,
                        "minutesSnapshot" to calculation.requestedMinutes,
                        "actorUid" to uid,
                        "actorLabel" to actorLabel.take(120),
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()

            writeAudit(hId, uid, "EMPLOYEE", actorLabel, OvertimeAuditEventType.OT_REQUEST_SUBMITTED.name, "OT_REQUEST", reqId, "${input.otDate} ${input.startTime}-${input.endTime} (${calculation.requestedMinutes}m)")
            sendNotification(hId, uid, "OT Request Submitted", "OT for ${input.otDate} (${OvertimeManagementPolicy.formatMinutes(calculation.requestedMinutes)}) submitted.", OvertimeNotificationCategory.OT_SUBMITTED)

            OvertimeApplication(
                id = reqId,
                hospitalId = hId,
                employeeId = employee.id,
                employeeUserId = uid,
                employeeCode = employee.employeeCode,
                employeeName = employee.fullName,
                departmentId = employee.departmentId,
                designationId = employee.designationId,
                policyId = policy.id,
                policyVersion = policy.version,
                otCategory = category.name,
                otDate = input.otDate.trim(),
                requestedStartTime = input.startTime.trim(),
                requestedEndTime = input.endTime.trim(),
                overnight = calculation.overnight,
                requestedMinutes = calculation.requestedMinutes,
                actualMinutes = calculation.actualMinutes,
                billableMinutes = calculation.billableMinutes,
                reason = input.reason.trim(),
                workDescription = input.workDescription.trim(),
                documentStatus = docStatus,
                evidenceStatus = calculation.evidenceStatus.name,
                requestStatus = initialStatus.name,
                approvalModeSnapshot = mode.name,
                currentApprovalStage = stage,
                calculatedAmountPaise = calculation.amountPaise,
                currency = calculation.currency,
                submittedByUid = uid,
                submittedAtIso = todayIso,
                clientOperationId = opId,
            )
        }

    override suspend fun assignOvertimeBulk(
        hospitalId: String,
        employees: List<Employee>,
        input: OvertimeAssignmentFormInput,
        shift: ShiftDefinition?,
        categoryForEmployee: (Employee) -> OvertimeCategory,
        conflictsForEmployee: (Employee) -> Triple<Boolean, Boolean, Boolean>,
        existingAssignments: List<OvertimeAssignment>,
        actorLabel: String,
    ): Result<Int> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.overtimeAssignments(hospitalId)) {
            val hId = requireHospitalId(hospitalId)
            val uid = requireUserId()
            require(employees.isNotEmpty()) { "Select at least one employee." }
            require(OvertimeManagementPolicy.isValidIsoDate(input.otDate)) { "OT date must use YYYY-MM-DD." }
            val range = OvertimeManagementPolicy.computeTimeRangeMinutes(input.startTime, input.endTime)
                ?: throw IllegalArgumentException("Valid non-equal HH:mm start and end times required.")
            require(input.reason.trim().length >= 3) { "Reason is mandatory (at least 3 characters)." }

            val batchId = if (employees.size > 1) IdGenerator.newOperationId("otb") else null
            var created = 0
            for (emp in employees) {
                if (!emp.isRecordActive()) continue
                if (OvertimeManagementPolicy.hasAssignmentOverlap(emp.id, input.otDate, input.startTime, input.endTime, existingAssignments)) {
                    continue
                }
                val aId = IdGenerator.newOperationId("ota")
                val cat = categoryForEmployee(emp)
                val (leaveWarn, offWarn, holWarn) = conflictsForEmployee(emp)
                db.document(FirestorePaths.overtimeAssignmentDoc(hId, aId)).set(
                    mapOf(
                        "hospitalId" to hId,
                        "batchId" to batchId,
                        "employeeId" to emp.id,
                        "employeeUserId" to emp.userId,
                        "employeeCode" to emp.employeeCode,
                        "employeeName" to emp.fullName,
                        "departmentId" to emp.departmentId,
                        "shiftId" to shift?.id,
                        "shiftName" to shift?.name,
                        "otDate" to input.otDate.trim(),
                        "startTime" to input.startTime.trim(),
                        "endTime" to input.endTime.trim(),
                        "overnight" to range.second,
                        "plannedMinutes" to range.first,
                        "otCategory" to cat.name,
                        "reason" to input.reason.trim().take(300),
                        "workDescription" to input.workDescription.trim().take(500),
                        "status" to "ASSIGNED",
                        "leaveConflictWarning" to leaveWarn,
                        "weeklyOffWarning" to offWarn,
                        "holidayWarning" to holWarn,
                        "assignedByUid" to uid,
                        "assignedByLabel" to actorLabel.take(120),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
                if (emp.userId.isNotBlank()) {
                    sendNotification(
                        hId, emp.userId, "Overtime Assigned",
                        "OT assigned on ${input.otDate} (${input.startTime}–${input.endTime}).",
                        OvertimeNotificationCategory.OT_ASSIGNED,
                    )
                }
                created++
            }
            require(created > 0) { "No assignments created (selected employees may be inactive or already assigned)." }
            writeAudit(
                hId, uid, "MANAGER", actorLabel,
                if (created > 1) OvertimeAuditEventType.OT_BULK_ASSIGNED.name else OvertimeAuditEventType.OT_ASSIGNED.name,
                "OT_ASSIGNMENT", batchId ?: input.otDate,
                "Assigned OT to $created employee(s) for ${input.otDate} (${input.startTime}-${input.endTime})",
            )
            created
        }

    override suspend fun hrVerifyOrApprove(
        hospitalId: String,
        request: OvertimeApplication,
        remarks: String,
        config: OvertimeHospitalConfig,
        actorLabel: String,
    ): Result<OvertimeRequestStatus> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.overtimeRequestDoc(hospitalId, request.id)) {
            val hId = requireHospitalId(hospitalId)
            val uid = requireUserId()
            val err = OvertimeManagementPolicy.canHrVerifyOrApprove(
                request = request,
                actorUid = uid,
                role = UserRole.HR_MANAGER,
                hasApprovalPermission = true,
                requireSeparationOfDuties = config.requireSeparationOfDuties,
            )
            require(err == null) { err.orEmpty() }
            val next = OvertimeManagementPolicy.nextStatusOnHrAction(request.parsedApprovalMode())
            val reqRef = db.document(FirestorePaths.overtimeRequestDoc(hId, request.id))
            val histRef = db.document(FirestorePaths.overtimeHistoryDoc(hId, IdGenerator.newOperationId("oth")))

            db.runTransaction { tx ->
                val snap = tx.get(reqRef)
                val live = OvertimeRequestStatus.fromRaw(snap.getString("requestStatus"))
                if (live != OvertimeRequestStatus.PENDING_HR_VERIFICATION) {
                    throw IllegalStateException("Concurrent update detected: request is now $live.")
                }
                val approvedMin = if (next == OvertimeRequestStatus.APPROVED) request.billableMinutes else 0
                tx.update(
                    reqRef,
                    mapOf(
                        "requestStatus" to next.name,
                        "currentApprovalStage" to if (next == OvertimeRequestStatus.APPROVED) "APPROVED" else "ADMIN_APPROVAL",
                        "approvedMinutes" to approvedMin,
                        "calculationStatus" to if (next == OvertimeRequestStatus.APPROVED) "APPROVED_SNAPSHOT" else "VERIFIED_PENDING_ADMIN",
                        "hrVerifiedByUid" to uid,
                        "hrVerifiedByLabel" to actorLabel.take(120),
                        "hrRemarks" to remarks.trim().take(300),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                tx.set(
                    histRef,
                    mapOf(
                        "hospitalId" to hId,
                        "requestId" to request.id,
                        "action" to if (next == OvertimeRequestStatus.APPROVED) "HR_APPROVED" else "HR_VERIFIED",
                        "previousStatus" to live.name,
                        "newStatus" to next.name,
                        "remarks" to remarks.trim().take(300),
                        "amountPaiseSnapshot" to request.calculatedAmountPaise,
                        "minutesSnapshot" to approvedMin,
                        "actorUid" to uid,
                        "actorLabel" to actorLabel.take(120),
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()

            val auditType = if (next == OvertimeRequestStatus.APPROVED) OvertimeAuditEventType.OT_REQUEST_APPROVED else OvertimeAuditEventType.OT_REQUEST_VERIFIED
            writeAudit(hId, uid, "HR_MANAGER", actorLabel, auditType.name, "OT_REQUEST", request.id, "${request.otDate} -> ${next.name}")
            if (request.employeeUserId.isNotBlank()) {
                sendNotification(
                    hId, request.employeeUserId,
                    if (next == OvertimeRequestStatus.APPROVED) "OT Approved" else "OT Verified by HR",
                    "Your OT request for ${request.otDate} is now ${next.label}.",
                    if (next == OvertimeRequestStatus.APPROVED) OvertimeNotificationCategory.OT_APPROVED else OvertimeNotificationCategory.OT_VERIFIED,
                )
            }
            next
        }

    override suspend fun adminApprove(
        hospitalId: String,
        request: OvertimeApplication,
        remarks: String,
        approvedMinutesOverride: Int?,
        config: OvertimeHospitalConfig,
        actorLabel: String,
    ): Result<OvertimeRequestStatus> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.overtimeRequestDoc(hospitalId, request.id)) {
            val hId = requireHospitalId(hospitalId)
            val uid = requireUserId()
            val err = OvertimeManagementPolicy.canAdminApprove(
                request = request,
                actorUid = uid,
                role = UserRole.HOSPITAL_ADMIN,
                requireSeparationOfDuties = config.requireSeparationOfDuties,
            )
            require(err == null) { err.orEmpty() }

            val periodMonth = request.otDate.take(7)
            val payrollSnap = runCatching {
                db.collection(FirestorePaths.payroll(hId))
                    .whereEqualTo("employeeId", request.employeeId)
                    .whereEqualTo("periodMonth", periodMonth)
                    .get(Source.SERVER)
                    .await()
            }.getOrNull()
            val finalizedPayroll = payrollSnap?.documents
                ?.mapNotNull { it.toObject(PayrollRecord::class.java)?.copy(id = it.id) }
                ?.let { OvertimeManagementPolicy.findFinalizedPayrollForOt(it, request.employeeId, request.otDate) }

            val approvedMin = (approvedMinutesOverride ?: request.billableMinutes).coerceAtLeast(0)
            val reqRef = db.document(FirestorePaths.overtimeRequestDoc(hId, request.id))
            val histRef = db.document(FirestorePaths.overtimeHistoryDoc(hId, IdGenerator.newOperationId("oth")))
            var payrollRefId: String? = null

            db.runTransaction { tx ->
                val snap = tx.get(reqRef)
                val live = OvertimeRequestStatus.fromRaw(snap.getString("requestStatus"))
                if (live !in setOf(OvertimeRequestStatus.PENDING_ADMIN_APPROVAL, OvertimeRequestStatus.PENDING_HR_VERIFICATION)) {
                    throw IllegalStateException("Concurrent update detected: request is now $live.")
                }
                val payrollImpact = if (finalizedPayroll != null) {
                    val refId = IdGenerator.newOperationId("par")
                    payrollRefId = refId
                    tx.set(
                        db.document(FirestorePaths.payrollAdjustmentRefDoc(hId, refId)),
                        mapOf(
                            "hospitalId" to hId,
                            "employeeId" to request.employeeId,
                            "employeeCode" to request.employeeCode,
                            "attendanceId" to (request.attendanceId ?: request.id),
                            "correctionRequestId" to request.id,
                            "periodMonth" to periodMonth,
                            "payrollId" to finalizedPayroll.id,
                            "payrollStatusSnapshot" to finalizedPayroll.status,
                            "adjustmentType" to "OT_POST_PAYROLL_REF",
                            "summary" to "Approved OT ${request.otDate} (${OvertimeManagementPolicy.formatMinutes(approvedMin)}) after payroll ${finalizedPayroll.status}",
                            "status" to "PENDING_PAYROLL_PROCESSING",
                            "validationStatus" to "PENDING_BACKEND_VALIDATION",
                            "createdByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                    "ADJUSTMENT_REFERENCE_REQUIRED"
                } else {
                    "PENDING_PAYROLL_PROCESSING"
                }

                tx.update(
                    reqRef,
                    mapOf(
                        "requestStatus" to OvertimeRequestStatus.APPROVED.name,
                        "currentApprovalStage" to "APPROVED",
                        "approvedMinutes" to approvedMin,
                        "calculationStatus" to "APPROVED_SNAPSHOT",
                        "adminReviewedByUid" to uid,
                        "adminReviewedByLabel" to actorLabel.take(120),
                        "adminRemarks" to remarks.trim().take(300),
                        "payrollImpactStatus" to payrollImpact,
                        "payrollAdjustmentRefId" to payrollRefId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                tx.set(
                    histRef,
                    mapOf(
                        "hospitalId" to hId,
                        "requestId" to request.id,
                        "action" to "ADMIN_APPROVED",
                        "previousStatus" to live.name,
                        "newStatus" to OvertimeRequestStatus.APPROVED.name,
                        "remarks" to remarks.trim().take(300),
                        "amountPaiseSnapshot" to request.calculatedAmountPaise,
                        "minutesSnapshot" to approvedMin,
                        "actorUid" to uid,
                        "actorLabel" to actorLabel.take(120),
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()

            writeAudit(
                hId, uid, "HOSPITAL_ADMIN", actorLabel,
                if (payrollRefId != null) OvertimeAuditEventType.OT_PAYROLL_REFERENCE_CREATED.name else OvertimeAuditEventType.OT_REQUEST_APPROVED.name,
                "OT_REQUEST", request.id,
                "Approved ${request.otDate} (${OvertimeManagementPolicy.formatMinutes(approvedMin)})${if (payrollRefId != null) " [PAYROLL_REF]" else ""}",
            )
            if (request.employeeUserId.isNotBlank()) {
                sendNotification(hId, request.employeeUserId, "OT Approved", "Your OT for ${request.otDate} (${OvertimeManagementPolicy.formatMinutes(approvedMin)}) is approved.", OvertimeNotificationCategory.OT_APPROVED)
            }
            OvertimeRequestStatus.APPROVED
        }

    override suspend fun rejectRequest(
        hospitalId: String,
        request: OvertimeApplication,
        remarks: String,
        actorLabel: String,
    ): Result<Unit> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.overtimeRequestDoc(hospitalId, request.id)) {
            val hId = requireHospitalId(hospitalId)
            val uid = requireUserId()
            require(remarks.trim().length >= 3) { "Rejection remarks are mandatory (at least 3 characters)." }
            require(request.employeeUserId != uid) { "Self-rejection is blocked." }
            val reqRef = db.document(FirestorePaths.overtimeRequestDoc(hId, request.id))
            val histRef = db.document(FirestorePaths.overtimeHistoryDoc(hId, IdGenerator.newOperationId("oth")))

            db.runTransaction { tx ->
                val snap = tx.get(reqRef)
                val live = OvertimeRequestStatus.fromRaw(snap.getString("requestStatus"))
                if (live.isTerminal()) throw IllegalStateException("Request is already terminal ($live).")
                tx.update(
                    reqRef,
                    mapOf(
                        "requestStatus" to OvertimeRequestStatus.REJECTED.name,
                        "currentApprovalStage" to "REJECTED",
                        "approvedMinutes" to 0,
                        "adminReviewedByUid" to uid,
                        "adminReviewedByLabel" to actorLabel.take(120),
                        "adminRemarks" to remarks.trim().take(300),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                tx.set(
                    histRef,
                    mapOf(
                        "hospitalId" to hId,
                        "requestId" to request.id,
                        "action" to "REJECTED",
                        "previousStatus" to live.name,
                        "newStatus" to OvertimeRequestStatus.REJECTED.name,
                        "remarks" to remarks.trim().take(300),
                        "actorUid" to uid,
                        "actorLabel" to actorLabel.take(120),
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()
            writeAudit(hId, uid, "MANAGER", actorLabel, OvertimeAuditEventType.OT_REQUEST_REJECTED.name, "OT_REQUEST", request.id, remarks.trim().take(120))
            if (request.employeeUserId.isNotBlank()) {
                sendNotification(hId, request.employeeUserId, "OT Rejected", "OT for ${request.otDate} rejected: ${remarks.trim().take(160)}", OvertimeNotificationCategory.OT_REJECTED)
            }
        }

    override suspend fun cancelRequest(
        hospitalId: String,
        request: OvertimeApplication,
        reason: String,
        config: OvertimeHospitalConfig,
        actorLabel: String,
        isManagerAction: Boolean,
    ): Result<Unit> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.overtimeRequestDoc(hospitalId, request.id)) {
            val hId = requireHospitalId(hospitalId)
            val uid = requireUserId()
            if (!isManagerAction) {
                val err = OvertimeManagementPolicy.canEmployeeCancel(request, uid, config.allowEmployeeCancelPending)
                require(err == null) { err.orEmpty() }
            } else {
                require(reason.trim().length >= 3) { "Cancellation reason is mandatory." }
            }
            val reqRef = db.document(FirestorePaths.overtimeRequestDoc(hId, request.id))
            val histRef = db.document(FirestorePaths.overtimeHistoryDoc(hId, IdGenerator.newOperationId("oth")))
            db.runTransaction { tx ->
                val snap = tx.get(reqRef)
                val live = OvertimeRequestStatus.fromRaw(snap.getString("requestStatus"))
                if (live.isTerminal()) throw IllegalStateException("Cannot cancel request in status $live.")
                tx.update(
                    reqRef,
                    mapOf(
                        "requestStatus" to OvertimeRequestStatus.CANCELLED.name,
                        "currentApprovalStage" to "CANCELLED",
                        "approvedMinutes" to 0,
                        "cancellationReason" to reason.trim().ifBlank { "Cancelled" }.take(300),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                tx.set(
                    histRef,
                    mapOf(
                        "hospitalId" to hId,
                        "requestId" to request.id,
                        "action" to "CANCELLED",
                        "previousStatus" to live.name,
                        "newStatus" to OvertimeRequestStatus.CANCELLED.name,
                        "remarks" to reason.trim().ifBlank { "Cancelled" }.take(300),
                        "actorUid" to uid,
                        "actorLabel" to actorLabel.take(120),
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()
            writeAudit(hId, uid, if (isManagerAction) "MANAGER" else "EMPLOYEE", actorLabel, OvertimeAuditEventType.OT_REQUEST_CANCELLED.name, "OT_REQUEST", request.id, reason.trim().take(120))
            if (request.employeeUserId.isNotBlank()) {
                sendNotification(hId, request.employeeUserId, "OT Cancelled", "OT for ${request.otDate} was cancelled.", OvertimeNotificationCategory.OT_CANCELLED)
            }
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
        val auditId = IdGenerator.newOperationId("otau")
        runCatching {
            db.document(FirestorePaths.overtimeAuditDoc(hospitalId, auditId)).set(
                mapOf(
                    "hospitalId" to hospitalId,
                    "actorUid" to actorUid,
                    "actorRole" to actorRole,
                    "actorLabel" to actorLabel.take(120),
                    "action" to action,
                    "entityType" to entityType,
                    "entityId" to entityId,
                    "summary" to summary.take(300),
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        }
    }

    private suspend fun sendNotification(
        hospitalId: String,
        userId: String,
        title: String,
        body: String,
        category: OvertimeNotificationCategory,
    ) {
        val nId = IdGenerator.newOperationId("otn")
        runCatching {
            db.collection(FirestorePaths.notifications(hospitalId)).document(nId).set(
                mapOf(
                    "hospitalId" to hospitalId,
                    "userId" to userId,
                    "title" to title.take(120),
                    "body" to body.take(500),
                    "category" to category.name,
                    "read" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        }
    }
}
