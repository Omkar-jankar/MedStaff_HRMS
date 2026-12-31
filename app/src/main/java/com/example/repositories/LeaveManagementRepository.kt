package com.example.repositories

import com.example.data.remote.FirestorePaths
import com.example.data.remote.OperationType
import com.example.domain.usecase.LeaveManagementPolicy
import com.example.models.CalendarEntityStatus
import com.example.models.Employee
import com.example.models.EmployeeLeaveBalance
import com.example.models.HrAccountStatus
import com.example.models.HrPermissions
import com.example.models.LeaveAccrualFrequency
import com.example.models.LeaveAccrualRun
import com.example.models.LeaveAggregateStats
import com.example.models.LeaveApplicationFormInput
import com.example.models.LeaveApprovalMode
import com.example.models.LeaveAuditEventType
import com.example.models.LeaveBalanceTransaction
import com.example.models.LeaveBalanceTxType
import com.example.models.LeaveCalculationResult
import com.example.models.LeaveHospitalConfig
import com.example.models.LeaveNotificationCategory
import com.example.models.LeavePolicyDefinition
import com.example.models.LeavePolicyFormInput
import com.example.models.LeaveApplication
import com.example.models.LeaveRequestHistoryEntry
import com.example.models.LeaveRequestStatus
import com.example.models.LeaveTypeBalanceBucket
import com.example.models.LeaveTypeDefinition
import com.example.models.LeaveTypeFormInput
import com.example.models.PayrollRecord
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

data class LeaveCallerAccess(
    val uid: String = "",
    val role: UserRole = UserRole.EMPLOYEE,
    val isAdmin: Boolean = false,
    val canManagePolicies: Boolean = false,
    val canManageRequests: Boolean = false,
    val canManageBalances: Boolean = false,
    val canProcessAccrual: Boolean = false,
    val canViewReports: Boolean = false,
) {
    val canOpenAdminWorkspace: Boolean
        get() = isAdmin || canManagePolicies || canManageRequests || canManageBalances || canProcessAccrual || canViewReports
}

interface LeaveManagementRepository {
    suspend fun fetchCallerAccess(hospitalId: String): Result<LeaveCallerAccess>

    fun observeConfig(hospitalId: String): Flow<LeaveHospitalConfig>
    suspend fun saveConfig(hospitalId: String, config: LeaveHospitalConfig, actorLabel: String): Result<LeaveHospitalConfig>

    fun observeLeaveTypes(hospitalId: String): Flow<List<LeaveTypeDefinition>>
    suspend fun saveLeaveType(
        hospitalId: String,
        input: LeaveTypeFormInput,
        existingTypes: List<LeaveTypeDefinition>,
        actorLabel: String,
    ): Result<LeaveTypeDefinition>

    fun observeLeavePolicies(hospitalId: String): Flow<List<LeavePolicyDefinition>>
    suspend fun saveLeavePolicy(
        hospitalId: String,
        input: LeavePolicyFormInput,
        leaveTypes: List<LeaveTypeDefinition>,
        existingPolicies: List<LeavePolicyDefinition>,
        actorLabel: String,
    ): Result<LeavePolicyDefinition>

    fun observeAllBalances(hospitalId: String): Flow<List<EmployeeLeaveBalance>>
    fun observeEmployeeBalance(hospitalId: String, employeeId: String): Flow<EmployeeLeaveBalance?>
    fun observeBalanceTransactions(hospitalId: String, employeeId: String? = null): Flow<List<LeaveBalanceTransaction>>
    suspend fun adjustEmployeeBalance(
        hospitalId: String,
        employee: Employee,
        leaveType: LeaveTypeDefinition,
        deltaDays: Double,
        txType: LeaveBalanceTxType,
        reason: String,
        leaveYearLabel: String,
        allowNegative: Boolean,
        actorLabel: String,
    ): Result<EmployeeLeaveBalance>

    fun observeAccrualRuns(hospitalId: String): Flow<List<LeaveAccrualRun>>
    suspend fun runManualAccrual(
        hospitalId: String,
        policy: LeavePolicyDefinition,
        employees: List<Employee>,
        existingBalances: List<EmployeeLeaveBalance>,
        existingTransactions: List<LeaveBalanceTransaction>,
        periodKey: String,
        periodStartIso: String,
        periodEndIso: String,
        leaveYearLabel: String,
        probationEmployeeIds: Set<String>,
        actorLabel: String,
    ): Result<LeaveAccrualRun>

    fun observeAllRequests(hospitalId: String): Flow<List<LeaveApplication>>
    fun observeMyRequests(hospitalId: String, userId: String): Flow<List<LeaveApplication>>
    fun observeRequestHistory(hospitalId: String, requestId: String): Flow<List<LeaveRequestHistoryEntry>>
    fun observeAggregateStats(hospitalId: String): Flow<LeaveAggregateStats>
    suspend fun refreshAggregateStats(
        hospitalId: String,
        requests: List<LeaveApplication>,
        policies: List<LeavePolicyDefinition>,
        todayIso: String,
    ): Result<LeaveAggregateStats>

    suspend fun submitLeaveRequest(
        hospitalId: String,
        employee: Employee,
        leaveType: LeaveTypeDefinition,
        policy: LeavePolicyDefinition,
        input: LeaveApplicationFormInput,
        calculation: LeaveCalculationResult,
        balance: EmployeeLeaveBalance?,
        existingRequests: List<LeaveApplication>,
        config: LeaveHospitalConfig,
        todayIso: String,
        isOnProbation: Boolean,
        hasRosterConflict: Boolean,
        hasShortageRisk: Boolean,
        actorLabel: String,
    ): Result<LeaveApplication>

    suspend fun hrVerifyOrApprove(
        hospitalId: String,
        request: LeaveApplication,
        remarks: String,
        config: LeaveHospitalConfig,
        actorLabel: String,
    ): Result<LeaveRequestStatus>

    suspend fun adminApprove(
        hospitalId: String,
        request: LeaveApplication,
        remarks: String,
        policy: LeavePolicyDefinition?,
        config: LeaveHospitalConfig,
        actorLabel: String,
    ): Result<LeaveRequestStatus>

    suspend fun rejectRequest(
        hospitalId: String,
        request: LeaveApplication,
        remarks: String,
        actorLabel: String,
    ): Result<Unit>

    suspend fun cancelRequest(
        hospitalId: String,
        request: LeaveApplication,
        reason: String,
        config: LeaveHospitalConfig,
        actorLabel: String,
        isManagerAction: Boolean,
    ): Result<Unit>

    suspend fun requestWithdrawal(
        hospitalId: String,
        request: LeaveApplication,
        reason: String,
        todayIso: String,
        actorLabel: String,
    ): Result<Unit>
}

class FirebaseLeaveManagementRepository(
    db: FirebaseFirestore,
    auth: FirebaseAuth,
) : BaseHospitalRepository(db, auth), LeaveManagementRepository {

    override suspend fun fetchCallerAccess(hospitalId: String): Result<LeaveCallerAccess> =
        executeFirestoreCall(OperationType.GET, FirestorePaths.leaveConfigDoc(hospitalId)) {
            val hId = requireHospitalId(hospitalId)
            val uid = requireUserId()
            val userSnap = db.document(FirestorePaths.userDoc(uid)).get(Source.SERVER).await()
            val role = UserRole.fromRaw(userSnap.getString("role"))
            val userHospital = userSnap.getString("hospitalId")
            val active = userSnap.getBoolean("active") == true
            if (!active || userHospital != hId) {
                return@executeFirestoreCall LeaveCallerAccess(uid = uid, role = role)
            }
            if (role == UserRole.HOSPITAL_ADMIN) {
                return@executeFirestoreCall LeaveCallerAccess(
                    uid = uid,
                    role = role,
                    isAdmin = true,
                    canManagePolicies = true,
                    canManageRequests = true,
                    canManageBalances = true,
                    canProcessAccrual = true,
                    canViewReports = true,
                )
            }
            if (role == UserRole.HR_MANAGER) {
                val hrSnap = db.document(FirestorePaths.hrAccountDoc(hId, uid)).get(Source.SERVER).await()
                val hrActive = hrSnap.exists() &&
                    hrSnap.getBoolean("active") == true &&
                    HrAccountStatus.fromRaw(hrSnap.getString("status")) == HrAccountStatus.ACTIVE
                @Suppress("UNCHECKED_CAST")
                val rawPerms = hrSnap.get("permissions") as? Map<String, Boolean>
                val perms = HrPermissions.fromMap(rawPerms)
                return@executeFirestoreCall LeaveCallerAccess(
                    uid = uid,
                    role = role,
                    isAdmin = false,
                    canManagePolicies = hrActive && perms.leavePolicyMgmt,
                    canManageRequests = hrActive && perms.leaveRequestMgmt,
                    canManageBalances = hrActive && perms.leaveBalanceMgmt,
                    canProcessAccrual = hrActive && perms.leaveAccrualMgmt,
                    canViewReports = hrActive && perms.leaveReportView,
                )
            }
            LeaveCallerAccess(uid = uid, role = role)
        }

    override fun observeConfig(hospitalId: String): Flow<LeaveHospitalConfig> {
        val hId = hospitalId.trim()
        if (hId.isEmpty()) return flowOf(LeaveHospitalConfig())
        return db.document(FirestorePaths.leaveConfigDoc(hId))
            .snapshots()
            .map { snap -> snap.toObject(LeaveHospitalConfig::class.java)?.copy(hospitalId = hId) ?: LeaveHospitalConfig(hospitalId = hId) }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(LeaveHospitalConfig(hospitalId = hId))
            }
    }

    override suspend fun saveConfig(
        hospitalId: String,
        config: LeaveHospitalConfig,
        actorLabel: String,
    ): Result<LeaveHospitalConfig> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.leaveConfigDoc(hospitalId)) {
            val hId = requireHospitalId(hospitalId)
            val uid = requireUserId()
            val payload = mapOf(
                "hospitalId" to hId,
                "approvalMode" to config.parsedApprovalMode().name,
                "requireSeparationOfDuties" to config.requireSeparationOfDuties,
                "leaveYearType" to config.parsedLeaveYearType().name,
                "leaveYearStartMonth" to config.leaveYearStartMonth.coerceIn(1, 12),
                "timezoneId" to config.timezoneId.ifBlank { "Asia/Kolkata" },
                "allowEmployeeCancelPending" to config.allowEmployeeCancelPending,
                "allowPartialCancellation" to config.allowPartialCancellation,
                "autoAccrualSchedulingStatus" to "PENDING_BACKEND_SCHEDULING",
                "updatedByUid" to uid,
                "updatedByLabel" to actorLabel.take(120),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.document(FirestorePaths.leaveConfigDoc(hId)).set(payload).await()
            writeAudit(
                hId, uid, "HOSPITAL_ADMIN", actorLabel,
                LeaveAuditEventType.LEAVE_POLICY_UPDATED.name, "LEAVE_CONFIG", "default",
                "Workflow=${config.parsedApprovalMode().name}, year=${config.parsedLeaveYearType().name}",
            )
            config.copy(hospitalId = hId, updatedByUid = uid, updatedByLabel = actorLabel)
        }

    override fun observeLeaveTypes(hospitalId: String): Flow<List<LeaveTypeDefinition>> {
        val hId = hospitalId.trim()
        if (hId.isEmpty()) return flowOf(emptyList())
        return db.collection(FirestorePaths.leaveTypes(hId))
            .orderBy("code", Query.Direction.ASCENDING)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(LeaveTypeDefinition::class.java)?.copy(id = it.id) } }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override suspend fun saveLeaveType(
        hospitalId: String,
        input: LeaveTypeFormInput,
        existingTypes: List<LeaveTypeDefinition>,
        actorLabel: String,
    ): Result<LeaveTypeDefinition> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.leaveTypes(hospitalId)) {
            val hId = requireHospitalId(hospitalId)
            val uid = requireUserId()
            val err = LeaveManagementPolicy.validateLeaveType(input, existingTypes, input.id.ifBlank { null })
            require(err == null) { err.orEmpty() }

            val code = LeaveManagementPolicy.normalizeLeaveCode(input.code)
            val isNew = input.id.isBlank()
            val typeId = if (isNew) IdGenerator.newOperationId("lt") else input.id
            val statusStr = if (input.active) CalendarEntityStatus.ACTIVE.name else CalendarEntityStatus.INACTIVE.name
            val lockRef = db.document(FirestorePaths.leaveTypeCodeLockDoc(hId, code))
            val typeRef = db.document(FirestorePaths.leaveTypeDoc(hId, typeId))

            db.runTransaction { tx ->
                val lockSnap = tx.get(lockRef)
                if (input.active && lockSnap.exists()) {
                    val holder = lockSnap.getString("leaveTypeId")
                    val lockActive = lockSnap.getBoolean("active") == true
                    if (lockActive && holder != null && holder != typeId) {
                        throw IllegalStateException("Duplicate active leave code '$code' already exists.")
                    }
                }
                val data = mutableMapOf<String, Any?>(
                    "hospitalId" to hId,
                    "name" to input.name.trim(),
                    "code" to code,
                    "description" to input.description.trim().take(300),
                    "paid" to input.paid,
                    "applicableDepartmentIds" to input.applicableDepartmentIds.distinct(),
                    "applicableEmploymentTypes" to input.applicableEmploymentTypes.distinct(),
                    "eligibilityNotes" to input.eligibilityNotes.trim().take(240),
                    "supportingDocumentRequired" to input.supportingDocumentRequired,
                    "approvalMode" to input.approvalMode.name,
                    "active" to input.active,
                    "status" to statusStr,
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (isNew) {
                    data["createdByUid"] = uid
                    data["createdAt"] = FieldValue.serverTimestamp()
                }
                tx.set(typeRef, data.filterValues { it != null })
                tx.set(
                    lockRef,
                    mapOf(
                        "hospitalId" to hId,
                        "code" to code,
                        "leaveTypeId" to typeId,
                        "active" to input.active,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()

            writeAudit(
                hId, uid, "MANAGER", actorLabel,
                LeaveAuditEventType.LEAVE_TYPE_CREATED.name, "LEAVE_TYPE", typeId,
                "${if (isNew) "Created" else "Updated"} leave type $code (${input.name.trim()})",
            )
            LeaveTypeDefinition(
                id = typeId,
                hospitalId = hId,
                name = input.name.trim(),
                code = code,
                description = input.description.trim(),
                paid = input.paid,
                applicableDepartmentIds = input.applicableDepartmentIds,
                applicableEmploymentTypes = input.applicableEmploymentTypes,
                eligibilityNotes = input.eligibilityNotes.trim(),
                supportingDocumentRequired = input.supportingDocumentRequired,
                approvalMode = input.approvalMode.name,
                active = input.active,
                status = statusStr,
            )
        }

    override fun observeLeavePolicies(hospitalId: String): Flow<List<LeavePolicyDefinition>> {
        val hId = hospitalId.trim()
        if (hId.isEmpty()) return flowOf(emptyList())
        return db.collection(FirestorePaths.leavePolicies(hId))
            .orderBy("effectiveFromIso", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(LeavePolicyDefinition::class.java)?.copy(id = it.id) } }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override suspend fun saveLeavePolicy(
        hospitalId: String,
        input: LeavePolicyFormInput,
        leaveTypes: List<LeaveTypeDefinition>,
        existingPolicies: List<LeavePolicyDefinition>,
        actorLabel: String,
    ): Result<LeavePolicyDefinition> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.leavePolicies(hospitalId)) {
            val hId = requireHospitalId(hospitalId)
            val uid = requireUserId()
            val err = LeaveManagementPolicy.validateLeavePolicy(input, leaveTypes, existingPolicies, input.id.ifBlank { null })
            require(err == null) { err.orEmpty() }

            val lt = leaveTypes.first { it.id == input.leaveTypeId }
            val isNew = input.id.isBlank()
            val policyId = if (isNew) IdGenerator.newOperationId("lp") else input.id
            val existing = existingPolicies.firstOrNull { it.id == policyId }
            val nextVer = if (isNew) 1 else (existing?.version ?: 1) + 1
            val statusStr = if (input.active) CalendarEntityStatus.ACTIVE.name else CalendarEntityStatus.INACTIVE.name

            val payload = mutableMapOf<String, Any?>(
                "hospitalId" to hId,
                "leaveTypeId" to lt.id,
                "leaveTypeName" to lt.name,
                "leaveCode" to lt.code,
                "description" to input.description.trim().take(400),
                "annualEntitlementDays" to (input.annualEntitlementDays.toDoubleOrNull() ?: 0.0),
                "accrualFrequency" to input.accrualFrequency.name,
                "maxAccumulationDays" to (input.maxAccumulationDays.toDoubleOrNull() ?: 0.0),
                "carryForwardAllowed" to input.carryForwardAllowed,
                "carryForwardLimitDays" to (input.carryForwardLimitDays.toDoubleOrNull() ?: 0.0),
                "expiryEnabled" to input.expiryEnabled,
                "minApplicationDays" to (input.minApplicationDays.toDoubleOrNull() ?: 0.5),
                "maxConsecutiveLeaveDays" to (input.maxConsecutiveLeaveDays.toDoubleOrNull() ?: 0.0),
                "advanceApplicationNoticeDays" to (input.advanceApplicationNoticeDays.toIntOrNull() ?: 0),
                "probationEligible" to input.probationEligible,
                "eligibleEmploymentTypes" to input.eligibleEmploymentTypes.distinct(),
                "eligibleDepartmentIds" to input.eligibleDepartmentIds.distinct(),
                "genderEligibility" to input.genderEligibility.trim().ifBlank { null },
                "paid" to input.paid,
                "halfDayAllowed" to input.halfDayAllowed,
                "backdatedLeaveAllowed" to input.backdatedLeaveAllowed,
                "emergencyLeaveAllowed" to input.emergencyLeaveAllowed,
                "postFactoWindowDays" to (input.postFactoWindowDays.toIntOrNull() ?: 0),
                "supportingDocumentRequired" to input.supportingDocumentRequired,
                "allowNegativeBalance" to input.allowNegativeBalance,
                "includeHolidaysInLeaveDays" to input.includeHolidaysInLeaveDays,
                "includeWeeklyOffsInLeaveDays" to input.includeWeeklyOffsInLeaveDays,
                "maxPendingRequests" to (input.maxPendingRequests.toIntOrNull() ?: 3),
                "effectiveFromIso" to input.effectiveFromIso.trim(),
                "effectiveToIso" to input.effectiveToIso.trim(),
                "status" to statusStr,
                "version" to nextVer,
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (isNew) {
                payload["createdByUid"] = uid
                payload["createdAt"] = FieldValue.serverTimestamp()
            }
            // Note: editing a policy NEVER silently modifies existing employee leave balances.
            db.document(FirestorePaths.leavePolicyDoc(hId, policyId)).set(payload.filterValues { it != null }).await()

            val action = if (isNew) LeaveAuditEventType.LEAVE_POLICY_CREATED.name else LeaveAuditEventType.LEAVE_POLICY_UPDATED.name
            writeAudit(
                hId, uid, "MANAGER", actorLabel, action, "LEAVE_POLICY", policyId,
                "${lt.code} v$nextVer (${input.effectiveFromIso.trim()}..${input.effectiveToIso.trim().ifBlank { "open" }})",
            )
            LeavePolicyDefinition(
                id = policyId,
                hospitalId = hId,
                leaveTypeId = lt.id,
                leaveTypeName = lt.name,
                leaveCode = lt.code,
                annualEntitlementDays = input.annualEntitlementDays.toDoubleOrNull() ?: 0.0,
                accrualFrequency = input.accrualFrequency.name,
                status = statusStr,
                version = nextVer,
                effectiveFromIso = input.effectiveFromIso.trim(),
                effectiveToIso = input.effectiveToIso.trim(),
            )
        }

    override fun observeAllBalances(hospitalId: String): Flow<List<EmployeeLeaveBalance>> {
        val hId = hospitalId.trim()
        if (hId.isEmpty()) return flowOf(emptyList())
        return db.collection(FirestorePaths.leaveBalances(hId))
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(EmployeeLeaveBalance::class.java)?.copy(employeeId = it.id) } }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override fun observeEmployeeBalance(hospitalId: String, employeeId: String): Flow<EmployeeLeaveBalance?> {
        val hId = hospitalId.trim()
        val eId = employeeId.trim()
        if (hId.isEmpty() || eId.isEmpty()) return flowOf(null)
        return db.document(FirestorePaths.leaveBalanceDoc(hId, eId))
            .snapshots()
            .map { snap -> snap.toObject(EmployeeLeaveBalance::class.java)?.copy(employeeId = snap.id) }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(null)
            }
    }

    override fun observeBalanceTransactions(hospitalId: String, employeeId: String?): Flow<List<LeaveBalanceTransaction>> {
        val hId = hospitalId.trim()
        if (hId.isEmpty()) return flowOf(emptyList())
        val base = db.collection(FirestorePaths.leaveBalanceTransactions(hId))
        val query = if (!employeeId.isNullOrBlank()) {
            base.whereEqualTo("employeeId", employeeId).orderBy("createdAt", Query.Direction.DESCENDING)
        } else {
            base.orderBy("createdAt", Query.Direction.DESCENDING)
        }
        return query.limit(200).snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(LeaveBalanceTransaction::class.java)?.copy(id = it.id) } }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override suspend fun adjustEmployeeBalance(
        hospitalId: String,
        employee: Employee,
        leaveType: LeaveTypeDefinition,
        deltaDays: Double,
        txType: LeaveBalanceTxType,
        reason: String,
        leaveYearLabel: String,
        allowNegative: Boolean,
        actorLabel: String,
    ): Result<EmployeeLeaveBalance> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.leaveBalanceDoc(hospitalId, employee.id)) {
            val hId = requireHospitalId(hospitalId)
            val uid = requireUserId()
            require(employee.hospitalId == hId) { "Cross-hospital balance adjustment blocked." }
            require(reason.trim().length >= 5) { "Mandatory reason (at least 5 characters) required for balance adjustment." }
            require(deltaDays != 0.0) { "Adjustment delta cannot be 0." }

            val balRef = db.document(FirestorePaths.leaveBalanceDoc(hId, employee.id))
            val txId = IdGenerator.newOperationId("lbt")
            val txRef = db.document(FirestorePaths.leaveBalanceTransactionDoc(hId, txId))
            var updatedBal = EmployeeLeaveBalance()

            db.runTransaction { tx ->
                val snap = tx.get(balRef)
                val current = snap.toObject(EmployeeLeaveBalance::class.java)?.copy(employeeId = employee.id)
                    ?: EmployeeLeaveBalance(
                        employeeId = employee.id,
                        hospitalId = hId,
                        employeeUserId = employee.userId,
                        employeeCode = employee.employeeCode,
                        employeeName = employee.fullName,
                        departmentId = employee.departmentId,
                        leaveYearLabel = leaveYearLabel,
                    )
                val existingBucket = current.buckets[leaveType.id] ?: LeaveTypeBalanceBucket(
                    leaveTypeId = leaveType.id,
                    leaveCode = leaveType.code,
                    leaveTypeName = leaveType.name,
                    paid = leaveType.paid,
                )
                val before = existingBucket.computeAvailable()
                val nextBucket = when (txType) {
                    LeaveBalanceTxType.OPENING -> existingBucket.copy(openingBalance = existingBucket.openingBalance + deltaDays)
                    LeaveBalanceTxType.CARRY_FORWARD -> existingBucket.copy(carryForward = existingBucket.carryForward + deltaDays)
                    LeaveBalanceTxType.ACCRUAL -> existingBucket.copy(accruedLeave = existingBucket.accruedLeave + deltaDays)
                    LeaveBalanceTxType.EXPIRY -> existingBucket.copy(approvedAdjustments = existingBucket.approvedAdjustments - kotlin.math.abs(deltaDays))
                    else -> existingBucket.copy(approvedAdjustments = existingBucket.approvedAdjustments + deltaDays)
                }
                val after = nextBucket.computeAvailable()
                if (!allowNegative && leaveType.paid && after < 0.0) {
                    throw IllegalStateException("Negative balance blocked for ${leaveType.code} (would become $after).")
                }
                val finalizedBucket = nextBucket.copy(availableBalance = after)
                val nextBuckets = current.buckets.toMutableMap().apply { put(leaveType.id, finalizedBucket) }
                updatedBal = current.copy(
                    hospitalId = hId,
                    employeeUserId = employee.userId,
                    employeeCode = employee.employeeCode,
                    employeeName = employee.fullName,
                    departmentId = employee.departmentId,
                    leaveYearLabel = leaveYearLabel,
                    buckets = nextBuckets,
                    updatedByUid = uid,
                )
                tx.set(balRef, balanceToMap(updatedBal))
                tx.set(
                    txRef,
                    mapOf(
                        "hospitalId" to hId,
                        "employeeId" to employee.id,
                        "employeeUserId" to employee.userId,
                        "leaveTypeId" to leaveType.id,
                        "leaveCode" to leaveType.code,
                        "leaveYearLabel" to leaveYearLabel,
                        "txType" to txType.name,
                        "deltaDays" to deltaDays,
                        "balanceBefore" to before,
                        "balanceAfter" to after,
                        "idempotencyKey" to txId,
                        "reason" to reason.trim().take(300),
                        "actorUid" to uid,
                        "actorLabel" to actorLabel.take(120),
                        "validationStatus" to "PENDING_BACKEND_VALIDATION",
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()

            writeAudit(
                hId, uid, "MANAGER", actorLabel,
                LeaveAuditEventType.LEAVE_BALANCE_ADJUSTED.name, "LEAVE_BALANCE", employee.id,
                "${leaveType.code} ${if (deltaDays > 0) "+" else ""}$deltaDays (${txType.name}): ${reason.trim().take(120)}",
            )
            if (employee.userId.isNotBlank()) {
                sendNotification(
                    hId, employee.userId, "Leave Balance Updated",
                    "Your ${leaveType.code} balance was adjusted by $deltaDays day(s).",
                    LeaveNotificationCategory.LEAVE_BALANCE_UPDATED,
                )
            }
            updatedBal
        }

    override fun observeAccrualRuns(hospitalId: String): Flow<List<LeaveAccrualRun>> {
        val hId = hospitalId.trim()
        if (hId.isEmpty()) return flowOf(emptyList())
        return db.collection(FirestorePaths.leaveAccrualRuns(hId))
            .orderBy("processedAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(LeaveAccrualRun::class.java)?.copy(id = it.id) } }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override suspend fun runManualAccrual(
        hospitalId: String,
        policy: LeavePolicyDefinition,
        employees: List<Employee>,
        existingBalances: List<EmployeeLeaveBalance>,
        existingTransactions: List<LeaveBalanceTransaction>,
        periodKey: String,
        periodStartIso: String,
        periodEndIso: String,
        leaveYearLabel: String,
        probationEmployeeIds: Set<String>,
        actorLabel: String,
    ): Result<LeaveAccrualRun> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.leaveAccrualRuns(hospitalId)) {
            val hId = requireHospitalId(hospitalId)
            val uid = requireUserId()
            require(policy.isActive()) { "Select an active leave policy for accrual." }
            require(policy.parsedAccrualFrequency() != LeaveAccrualFrequency.NONE) {
                "Policy does not use periodic accrual."
            }
            val runId = "run_${policy.id}_$periodKey".replace(Regex("[^A-Za-z0-9_-]"), "_")
            val runRef = db.document(FirestorePaths.leaveAccrualRunDoc(hId, runId))
            val existingRun = runRef.get(Source.SERVER).await()
            require(!existingRun.exists()) { "Accrual already processed for ${policy.leaveCode} period $periodKey." }

            val existingKeys = existingTransactions.map { it.idempotencyKey }.toSet()
            val balMap = existingBalances.associateBy { it.employeeId }
            var processed = 0
            var skipped = 0
            var totalAccrued = 0.0

            val batch = db.batch()
            for (emp in employees.filter { it.hospitalId == hId && it.isRecordActive() }) {
                val bal = balMap[emp.id]
                val bucket = bal?.buckets?.get(policy.leaveTypeId)
                val idempKey = LeaveManagementPolicy.accrualIdempotencyKey(policy.id, periodKey, emp.id)
                val days = LeaveManagementPolicy.calculateAccrualDays(
                    policy = policy,
                    employee = emp,
                    periodStartIso = periodStartIso,
                    periodEndIso = periodEndIso,
                    currentBucket = bucket,
                    isOnProbation = emp.id in probationEmployeeIds,
                    existingTxKeys = existingKeys,
                    periodKey = periodKey,
                )
                if (days <= 0.0) {
                    skipped++
                    continue
                }
                val baseBal = bal ?: EmployeeLeaveBalance(
                    employeeId = emp.id,
                    hospitalId = hId,
                    employeeUserId = emp.userId,
                    employeeCode = emp.employeeCode,
                    employeeName = emp.fullName,
                    departmentId = emp.departmentId,
                    leaveYearLabel = leaveYearLabel,
                )
                val baseBucket = bucket ?: LeaveTypeBalanceBucket(
                    leaveTypeId = policy.leaveTypeId,
                    leaveCode = policy.leaveCode,
                    leaveTypeName = policy.leaveTypeName,
                    paid = policy.paid,
                    annualEntitlement = policy.annualEntitlementDays,
                )
                val before = baseBucket.computeAvailable()
                val nextBucket = baseBucket.copy(
                    annualEntitlement = policy.annualEntitlementDays,
                    accruedLeave = LeaveTypeBalanceBucket.roundHalf(baseBucket.accruedLeave + days),
                    lastAccrualKey = idempKey,
                ).let { it.copy(availableBalance = it.computeAvailable()) }
                val updated = baseBal.copy(
                    hospitalId = hId,
                    employeeUserId = emp.userId,
                    employeeCode = emp.employeeCode,
                    employeeName = emp.fullName,
                    departmentId = emp.departmentId,
                    leaveYearLabel = leaveYearLabel,
                    buckets = baseBal.buckets.toMutableMap().apply { put(policy.leaveTypeId, nextBucket) },
                    updatedByUid = uid,
                )
                batch.set(db.document(FirestorePaths.leaveBalanceDoc(hId, emp.id)), balanceToMap(updated))
                batch.set(
                    db.document(FirestorePaths.leaveBalanceTransactionDoc(hId, idempKey)),
                    mapOf(
                        "hospitalId" to hId,
                        "employeeId" to emp.id,
                        "employeeUserId" to emp.userId,
                        "leaveTypeId" to policy.leaveTypeId,
                        "leaveCode" to policy.leaveCode,
                        "leaveYearLabel" to leaveYearLabel,
                        "txType" to LeaveBalanceTxType.ACCRUAL.name,
                        "deltaDays" to days,
                        "balanceBefore" to before,
                        "balanceAfter" to nextBucket.availableBalance,
                        "idempotencyKey" to idempKey,
                        "reason" to "Manual accrual run $periodKey (${policy.accrualFrequency})",
                        "actorUid" to uid,
                        "actorLabel" to actorLabel.take(120),
                        "validationStatus" to "PENDING_BACKEND_VALIDATION",
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
                processed++
                totalAccrued += days
            }

            val run = LeaveAccrualRun(
                id = runId,
                hospitalId = hId,
                periodKey = periodKey,
                leaveYearLabel = leaveYearLabel,
                frequency = policy.accrualFrequency,
                policyId = policy.id,
                employeesProcessed = processed,
                totalDaysAccrued = LeaveTypeBalanceBucket.roundHalf(totalAccrued),
                skippedDuplicates = skipped,
                schedulingStatus = "PENDING_BACKEND_SCHEDULING",
                validationStatus = "PENDING_BACKEND_VALIDATION",
                processedByUid = uid,
                processedByLabel = actorLabel,
            )
            batch.set(
                runRef,
                mapOf(
                    "hospitalId" to hId,
                    "periodKey" to periodKey,
                    "leaveYearLabel" to leaveYearLabel,
                    "frequency" to policy.accrualFrequency,
                    "policyId" to policy.id,
                    "employeesProcessed" to processed,
                    "totalDaysAccrued" to run.totalDaysAccrued,
                    "skippedDuplicates" to skipped,
                    "schedulingStatus" to "PENDING_BACKEND_SCHEDULING",
                    "validationStatus" to "PENDING_BACKEND_VALIDATION",
                    "processedByUid" to uid,
                    "processedByLabel" to actorLabel.take(120),
                    "processedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.commit().await()
            writeAudit(
                hId, uid, "MANAGER", actorLabel,
                LeaveAuditEventType.LEAVE_ACCRUAL_PROCESSED.name, "LEAVE_ACCRUAL", runId,
                "Processed ${policy.leaveCode} $periodKey: $processed employees, ${run.totalDaysAccrued} days, $skipped skipped",
            )
            run
        }

    override fun observeAllRequests(hospitalId: String): Flow<List<LeaveApplication>> {
        val hId = hospitalId.trim()
        if (hId.isEmpty()) return flowOf(emptyList())
        return db.collection(FirestorePaths.leaveRequests(hId))
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(LeaveApplication::class.java)?.copy(id = it.id) } }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override fun observeMyRequests(hospitalId: String, userId: String): Flow<List<LeaveApplication>> {
        val hId = hospitalId.trim()
        val uId = userId.trim()
        if (hId.isEmpty() || uId.isEmpty()) return flowOf(emptyList())
        return db.collection(FirestorePaths.leaveRequests(hId))
            .whereEqualTo("employeeUserId", uId)
            .orderBy("fromDate", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(LeaveApplication::class.java)?.copy(id = it.id) } }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override fun observeRequestHistory(hospitalId: String, requestId: String): Flow<List<LeaveRequestHistoryEntry>> {
        val hId = hospitalId.trim()
        val rId = requestId.trim()
        if (hId.isEmpty() || rId.isEmpty()) return flowOf(emptyList())
        return db.collection(FirestorePaths.leaveRequestHistory(hId, rId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject(LeaveRequestHistoryEntry::class.java)?.copy(id = it.id) } }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(emptyList())
            }
    }

    override fun observeAggregateStats(hospitalId: String): Flow<LeaveAggregateStats> {
        val hId = hospitalId.trim()
        if (hId.isEmpty()) return flowOf(LeaveAggregateStats())
        return db.document(FirestorePaths.leaveStatsDoc(hId))
            .snapshots()
            .map { snap -> snap.toObject(LeaveAggregateStats::class.java) ?: LeaveAggregateStats() }
            .catch { err ->
                if (err is CancellationException) throw err
                emit(LeaveAggregateStats())
            }
    }

    override suspend fun refreshAggregateStats(
        hospitalId: String,
        requests: List<LeaveApplication>,
        policies: List<LeavePolicyDefinition>,
        todayIso: String,
    ): Result<LeaveAggregateStats> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.leaveStatsDoc(hospitalId)) {
            val hId = requireHospitalId(hospitalId)
            val m = LeaveManagementPolicy.buildMetrics(requests, todayIso)
            val stats = LeaveAggregateStats(
                onLeaveToday = m.onLeaveToday,
                pendingHrVerification = m.pendingHrVerification,
                pendingAdminApproval = m.pendingAdminApproval,
                approvedThisMonth = m.approvedThisMonth,
                rejectedRequests = m.rejectedRequests,
                emergencyRequests = m.emergencyRequests,
                unpaidRequests = m.unpaidRequests,
                activePolicies = policies.count { it.isActive() },
            )
            db.document(FirestorePaths.leaveStatsDoc(hId)).set(
                mapOf(
                    "onLeaveToday" to stats.onLeaveToday,
                    "pendingHrVerification" to stats.pendingHrVerification,
                    "pendingAdminApproval" to stats.pendingAdminApproval,
                    "approvedThisMonth" to stats.approvedThisMonth,
                    "rejectedRequests" to stats.rejectedRequests,
                    "emergencyRequests" to stats.emergencyRequests,
                    "unpaidRequests" to stats.unpaidRequests,
                    "activePolicies" to stats.activePolicies,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            stats
        }

    override suspend fun submitLeaveRequest(
        hospitalId: String,
        employee: Employee,
        leaveType: LeaveTypeDefinition,
        policy: LeavePolicyDefinition,
        input: LeaveApplicationFormInput,
        calculation: LeaveCalculationResult,
        balance: EmployeeLeaveBalance?,
        existingRequests: List<LeaveApplication>,
        config: LeaveHospitalConfig,
        todayIso: String,
        isOnProbation: Boolean,
        hasRosterConflict: Boolean,
        hasShortageRisk: Boolean,
        actorLabel: String,
    ): Result<LeaveApplication> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.leaveRequests(hospitalId)) {
            val hId = requireHospitalId(hospitalId)
            val uid = requireUserId()
            val err = LeaveManagementPolicy.validateLeaveApplication(
                employee = employee,
                callerUid = uid,
                hospitalId = hId,
                leaveType = leaveType,
                policy = policy,
                input = input,
                calculation = calculation,
                balance = balance,
                existingRequests = existingRequests,
                todayIso = todayIso,
                isOnProbation = isOnProbation,
            )
            require(err == null) { err.orEmpty() }

            val reqId = IdGenerator.newOperationId("lrq")
            val opId = IdGenerator.newOperationId("opl")
            val effectiveMode = config.parsedApprovalMode()
            val initialStatus = LeaveManagementPolicy.initialSubmittedStatus(effectiveMode)
            val isBackdated = input.fromDate < todayIso
            val postFacto = input.emergency && isBackdated
            val docStatus = if (input.supportingDocument != null) SupportingDocStatus.PENDING_STORAGE.name else SupportingDocStatus.NONE.name
            val stage = if (initialStatus == LeaveRequestStatus.PENDING_HR_VERIFICATION) "HR_VERIFICATION" else "ADMIN_APPROVAL"

            val reqRef = db.document(FirestorePaths.leaveRequestDoc(hId, reqId))
            val histRef = db.document(FirestorePaths.leaveRequestHistoryDoc(hId, reqId, IdGenerator.newOperationId("lh")))

            db.runTransaction { tx ->
                tx.set(
                    reqRef,
                    mapOf(
                        "hospitalId" to hId,
                        "employeeId" to employee.id,
                        "employeeUserId" to uid,
                        "employeeCode" to employee.employeeCode,
                        "employeeName" to employee.fullName,
                        "departmentId" to employee.departmentId,
                        "departmentName" to employee.departmentId,
                        "leaveTypeId" to leaveType.id,
                        "leaveCode" to leaveType.code,
                        "leaveTypeName" to leaveType.name,
                        "leavePolicyId" to policy.id,
                        "paid" to policy.paid,
                        "fromDate" to input.fromDate.trim(),
                        "toDate" to input.toDate.trim(),
                        "halfDayType" to input.halfDayType.name,
                        "totalCalendarDays" to calculation.totalCalendarDays,
                        "applicableLeaveDays" to calculation.applicableLeaveDays,
                        "reason" to input.reason.trim().take(500),
                        "emergency" to input.emergency,
                        "postFacto" to postFacto,
                        "backdated" to isBackdated,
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
                        "requestStatus" to initialStatus.name,
                        "approvalModeSnapshot" to effectiveMode.name,
                        "currentApprovalStage" to stage,
                        "submittedByUid" to uid,
                        "submittedAtIso" to todayIso,
                        "balanceDeducted" to false,
                        "payrollImpactStatus" to "NOT_FINALIZED",
                        "validationStatus" to "PENDING_BACKEND_VALIDATION",
                        "hasRosterConflict" to hasRosterConflict,
                        "hasShortageRisk" to hasShortageRisk,
                        "clientOperationId" to opId,
                        "submittedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                tx.set(
                    histRef,
                    mapOf(
                        "hospitalId" to hId,
                        "requestId" to reqId,
                        "action" to if (input.emergency) "EMERGENCY_SUBMITTED" else "SUBMITTED",
                        "newStatus" to initialStatus.name,
                        "remarks" to input.reason.trim().take(240),
                        "actorUid" to uid,
                        "actorLabel" to actorLabel.take(120),
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()

            writeAudit(
                hId, uid, "EMPLOYEE", actorLabel,
                LeaveAuditEventType.LEAVE_REQUEST_SUBMITTED.name, "LEAVE_REQUEST", reqId,
                "${leaveType.code} ${input.fromDate}..${input.toDate} (${calculation.applicableLeaveDays}d)${if (postFacto) " [POST-FACTO]" else ""}",
            )
            sendNotification(
                hId, uid,
                if (input.emergency) "Emergency Leave Submitted" else "Leave Request Submitted",
                "${leaveType.code} (${input.fromDate} to ${input.toDate}) sent for review.",
                if (input.emergency) LeaveNotificationCategory.LEAVE_EMERGENCY_SUBMITTED else LeaveNotificationCategory.LEAVE_SUBMITTED,
            )

            LeaveApplication(
                id = reqId,
                hospitalId = hId,
                employeeId = employee.id,
                employeeUserId = uid,
                employeeCode = employee.employeeCode,
                employeeName = employee.fullName,
                departmentId = employee.departmentId,
                leaveTypeId = leaveType.id,
                leaveCode = leaveType.code,
                leaveTypeName = leaveType.name,
                leavePolicyId = policy.id,
                paid = policy.paid,
                fromDate = input.fromDate,
                toDate = input.toDate,
                halfDayType = input.halfDayType.name,
                totalCalendarDays = calculation.totalCalendarDays,
                applicableLeaveDays = calculation.applicableLeaveDays,
                reason = input.reason.trim(),
                emergency = input.emergency,
                postFacto = postFacto,
                backdated = isBackdated,
                documentStatus = docStatus,
                requestStatus = initialStatus.name,
                approvalModeSnapshot = effectiveMode.name,
                currentApprovalStage = stage,
                submittedByUid = uid,
                submittedAtIso = todayIso,
                hasRosterConflict = hasRosterConflict,
                hasShortageRisk = hasShortageRisk,
                clientOperationId = opId,
            )
        }

    override suspend fun hrVerifyOrApprove(
        hospitalId: String,
        request: LeaveApplication,
        remarks: String,
        config: LeaveHospitalConfig,
        actorLabel: String,
    ): Result<LeaveRequestStatus> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.leaveRequestDoc(hospitalId, request.id)) {
            val hId = requireHospitalId(hospitalId)
            val uid = requireUserId()
            val err = LeaveManagementPolicy.canHrVerifyOrApprove(
                request = request,
                actorUid = uid,
                role = UserRole.HR_MANAGER,
                canManageRequests = true,
                requireSeparationOfDuties = config.requireSeparationOfDuties,
            )
            require(err == null) { err.orEmpty() }

            val next = LeaveManagementPolicy.nextStatusOnHrAction(request.parsedApprovalMode())
            val reqRef = db.document(FirestorePaths.leaveRequestDoc(hId, request.id))
            val histRef = db.document(FirestorePaths.leaveRequestHistoryDoc(hId, request.id, IdGenerator.newOperationId("lh")))

            db.runTransaction { tx ->
                val snap = tx.get(reqRef)
                val liveStatus = LeaveRequestStatus.fromRaw(snap.getString("requestStatus"))
                if (liveStatus != LeaveRequestStatus.PENDING_HR_VERIFICATION) {
                    throw IllegalStateException("Concurrent update detected: request is now $liveStatus.")
                }
                val updates = mutableMapOf<String, Any?>(
                    "requestStatus" to next.name,
                    "currentApprovalStage" to if (next == LeaveRequestStatus.APPROVED) "APPROVED" else "ADMIN_APPROVAL",
                    "hrVerifiedByUid" to uid,
                    "hrVerifiedByLabel" to actorLabel.take(120),
                    "hrVerifiedAt" to FieldValue.serverTimestamp(),
                    "hrRemarks" to remarks.trim().take(300),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (next == LeaveRequestStatus.APPROVED) {
                    debitBalanceInsideTx(tx, hId, request, uid, actorLabel, config, allowNegative = false)
                    updates["balanceDeducted"] = true
                }
                tx.update(reqRef, updates)
                tx.set(
                    histRef,
                    mapOf(
                        "hospitalId" to hId,
                        "requestId" to request.id,
                        "action" to if (next == LeaveRequestStatus.APPROVED) "HR_APPROVED" else "HR_VERIFIED",
                        "previousStatus" to liveStatus.name,
                        "newStatus" to next.name,
                        "remarks" to remarks.trim().take(300),
                        "actorUid" to uid,
                        "actorLabel" to actorLabel.take(120),
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()

            val auditType = if (next == LeaveRequestStatus.APPROVED) LeaveAuditEventType.LEAVE_REQUEST_APPROVED else LeaveAuditEventType.LEAVE_REQUEST_VERIFIED
            writeAudit(hId, uid, "HR_MANAGER", actorLabel, auditType.name, "LEAVE_REQUEST", request.id, "${request.leaveCode} -> ${next.name}")
            if (request.employeeUserId.isNotBlank()) {
                sendNotification(
                    hId, request.employeeUserId,
                    if (next == LeaveRequestStatus.APPROVED) "Leave Approved" else "HR Verification Completed",
                    "Your ${request.leaveCode} request (${request.fromDate}..${request.toDate}) is now ${next.label}.",
                    if (next == LeaveRequestStatus.APPROVED) LeaveNotificationCategory.LEAVE_APPROVED else LeaveNotificationCategory.LEAVE_VERIFIED,
                )
            }
            next
        }

    override suspend fun adminApprove(
        hospitalId: String,
        request: LeaveApplication,
        remarks: String,
        policy: LeavePolicyDefinition?,
        config: LeaveHospitalConfig,
        actorLabel: String,
    ): Result<LeaveRequestStatus> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.leaveRequestDoc(hospitalId, request.id)) {
            val hId = requireHospitalId(hospitalId)
            val uid = requireUserId()
            val err = LeaveManagementPolicy.canAdminApprove(
                request = request,
                actorUid = uid,
                role = UserRole.HOSPITAL_ADMIN,
                requireSeparationOfDuties = config.requireSeparationOfDuties,
            )
            require(err == null) { err.orEmpty() }

            // Safety check against finalized payroll (never mutates PAID/LOCKED payroll)
            val periodMonth = request.fromDate.take(7)
            val payrollSnap = runCatching {
                db.collection(FirestorePaths.payroll(hId))
                    .whereEqualTo("employeeId", request.employeeId)
                    .whereEqualTo("periodMonth", periodMonth)
                    .get(Source.SERVER)
                    .await()
            }.getOrNull()
            val finalizedPayroll = payrollSnap?.documents
                ?.mapNotNull { it.toObject(PayrollRecord::class.java)?.copy(id = it.id) }
                ?.let { LeaveManagementPolicy.findFinalizedPayrollForLeave(it, request.employeeId, request.fromDate) }

            val reqRef = db.document(FirestorePaths.leaveRequestDoc(hId, request.id))
            val histRef = db.document(FirestorePaths.leaveRequestHistoryDoc(hId, request.id, IdGenerator.newOperationId("lh")))
            val allowNeg = policy?.allowNegativeBalance == true
            var payrollRefId: String? = null

            db.runTransaction { tx ->
                val snap = tx.get(reqRef)
                val liveStatus = LeaveRequestStatus.fromRaw(snap.getString("requestStatus"))
                if (liveStatus !in setOf(LeaveRequestStatus.PENDING_ADMIN_APPROVAL, LeaveRequestStatus.PENDING_HR_VERIFICATION)) {
                    throw IllegalStateException("Concurrent update detected: request is now $liveStatus.")
                }
                val alreadyDeducted = snap.getBoolean("balanceDeducted") == true
                if (!alreadyDeducted) {
                    debitBalanceInsideTx(tx, hId, request, uid, actorLabel, config, allowNeg)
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
                            "attendanceId" to request.id,
                            "correctionRequestId" to request.id,
                            "periodMonth" to periodMonth,
                            "payrollId" to finalizedPayroll.id,
                            "payrollStatusSnapshot" to finalizedPayroll.status,
                            "adjustmentType" to "LEAVE_POST_PAYROLL_REF",
                            "summary" to "Approved leave ${request.leaveCode} (${request.fromDate}..${request.toDate}) after payroll ${finalizedPayroll.status}",
                            "status" to "PENDING_PAYROLL_PROCESSING",
                            "validationStatus" to "PENDING_BACKEND_VALIDATION",
                            "createdByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                    "ADJUSTMENT_REFERENCE_REQUIRED"
                } else "NOT_FINALIZED"

                tx.update(
                    reqRef,
                    mapOf(
                        "requestStatus" to LeaveRequestStatus.APPROVED.name,
                        "currentApprovalStage" to "APPROVED",
                        "adminReviewedByUid" to uid,
                        "adminReviewedByLabel" to actorLabel.take(120),
                        "adminReviewedAt" to FieldValue.serverTimestamp(),
                        "adminRemarks" to remarks.trim().take(300),
                        "balanceDeducted" to true,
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
                        "previousStatus" to liveStatus.name,
                        "newStatus" to LeaveRequestStatus.APPROVED.name,
                        "remarks" to remarks.trim().take(300),
                        "actorUid" to uid,
                        "actorLabel" to actorLabel.take(120),
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()

            writeAudit(
                hId, uid, "HOSPITAL_ADMIN", actorLabel,
                LeaveAuditEventType.LEAVE_REQUEST_APPROVED.name, "LEAVE_REQUEST", request.id,
                "${request.leaveCode} approved (${request.applicableLeaveDays}d)${if (payrollRefId != null) " [PAYROLL_REF]" else ""}",
            )
            if (request.employeeUserId.isNotBlank()) {
                sendNotification(
                    hId, request.employeeUserId, "Leave Approved",
                    "Your ${request.leaveCode} leave (${request.fromDate} to ${request.toDate}) has been approved.",
                    LeaveNotificationCategory.LEAVE_APPROVED,
                )
            }
            LeaveRequestStatus.APPROVED
        }

    override suspend fun rejectRequest(
        hospitalId: String,
        request: LeaveApplication,
        remarks: String,
        actorLabel: String,
    ): Result<Unit> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.leaveRequestDoc(hospitalId, request.id)) {
            val hId = requireHospitalId(hospitalId)
            val uid = requireUserId()
            require(remarks.trim().length >= 3) { "Rejection remarks are mandatory (at least 3 characters)." }
            require(request.employeeUserId != uid) { "Self-rejection is blocked." }
            val reqRef = db.document(FirestorePaths.leaveRequestDoc(hId, request.id))
            val histRef = db.document(FirestorePaths.leaveRequestHistoryDoc(hId, request.id, IdGenerator.newOperationId("lh")))

            db.runTransaction { tx ->
                val snap = tx.get(reqRef)
                val live = LeaveRequestStatus.fromRaw(snap.getString("requestStatus"))
                if (live.isTerminal()) throw IllegalStateException("Request is already terminal ($live).")
                tx.update(
                    reqRef,
                    mapOf(
                        "requestStatus" to LeaveRequestStatus.REJECTED.name,
                        "currentApprovalStage" to "REJECTED",
                        "adminReviewedByUid" to uid,
                        "adminReviewedByLabel" to actorLabel.take(120),
                        "adminReviewedAt" to FieldValue.serverTimestamp(),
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
                        "newStatus" to LeaveRequestStatus.REJECTED.name,
                        "remarks" to remarks.trim().take(300),
                        "actorUid" to uid,
                        "actorLabel" to actorLabel.take(120),
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()
            writeAudit(hId, uid, "MANAGER", actorLabel, LeaveAuditEventType.LEAVE_REQUEST_REJECTED.name, "LEAVE_REQUEST", request.id, remarks.trim().take(120))
            if (request.employeeUserId.isNotBlank()) {
                sendNotification(hId, request.employeeUserId, "Leave Rejected", "${request.leaveCode} rejected: ${remarks.trim().take(160)}", LeaveNotificationCategory.LEAVE_REJECTED)
            }
        }

    override suspend fun cancelRequest(
        hospitalId: String,
        request: LeaveApplication,
        reason: String,
        config: LeaveHospitalConfig,
        actorLabel: String,
        isManagerAction: Boolean,
    ): Result<Unit> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.leaveRequestDoc(hospitalId, request.id)) {
            val hId = requireHospitalId(hospitalId)
            val uid = requireUserId()
            if (!isManagerAction) {
                val err = LeaveManagementPolicy.canEmployeeCancel(request, uid, config.allowEmployeeCancelPending)
                require(err == null) { err.orEmpty() }
            } else {
                require(reason.trim().length >= 3) { "Cancellation reason is mandatory (at least 3 characters)." }
            }
            val reqRef = db.document(FirestorePaths.leaveRequestDoc(hId, request.id))
            val histRef = db.document(FirestorePaths.leaveRequestHistoryDoc(hId, request.id, IdGenerator.newOperationId("lh")))

            db.runTransaction { tx ->
                val snap = tx.get(reqRef)
                val live = LeaveRequestStatus.fromRaw(snap.getString("requestStatus"))
                val wasDeducted = snap.getBoolean("balanceDeducted") == true
                if (live.isTerminal()) throw IllegalStateException("Cannot cancel request in status $live.")
                if (wasDeducted && isManagerAction) {
                    reverseBalanceInsideTx(tx, hId, request, uid, actorLabel, config, LeaveBalanceTxType.LEAVE_CANCELLED_REVERSAL)
                }
                tx.update(
                    reqRef,
                    mapOf(
                        "requestStatus" to LeaveRequestStatus.CANCELLED.name,
                        "currentApprovalStage" to "CANCELLED",
                        "cancellationReason" to reason.trim().ifBlank { "Cancelled by employee" }.take(300),
                        "cancelledByUid" to uid,
                        "balanceDeducted" to false,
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
                        "newStatus" to LeaveRequestStatus.CANCELLED.name,
                        "remarks" to reason.trim().ifBlank { "Cancelled" }.take(300),
                        "actorUid" to uid,
                        "actorLabel" to actorLabel.take(120),
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()
            writeAudit(hId, uid, if (isManagerAction) "MANAGER" else "EMPLOYEE", actorLabel, LeaveAuditEventType.LEAVE_REQUEST_CANCELLED.name, "LEAVE_REQUEST", request.id, reason.trim().take(120))
            if (request.employeeUserId.isNotBlank()) {
                sendNotification(hId, request.employeeUserId, "Leave Cancelled", "${request.leaveCode} (${request.fromDate}..${request.toDate}) cancelled.", LeaveNotificationCategory.LEAVE_CANCELLED)
            }
        }

    override suspend fun requestWithdrawal(
        hospitalId: String,
        request: LeaveApplication,
        reason: String,
        todayIso: String,
        actorLabel: String,
    ): Result<Unit> =
        executeFirestoreCall(OperationType.WRITE, FirestorePaths.leaveRequestDoc(hospitalId, request.id)) {
            val hId = requireHospitalId(hospitalId)
            val uid = requireUserId()
            val err = LeaveManagementPolicy.canRequestWithdrawal(request, uid, todayIso)
            require(err == null) { err.orEmpty() }
            require(reason.trim().length >= 5) { "Enter a withdrawal reason (at least 5 characters)." }
            val reqRef = db.document(FirestorePaths.leaveRequestDoc(hId, request.id))
            val histRef = db.document(FirestorePaths.leaveRequestHistoryDoc(hId, request.id, IdGenerator.newOperationId("lh")))
            db.runTransaction { tx ->
                tx.update(
                    reqRef,
                    mapOf(
                        "requestStatus" to LeaveRequestStatus.WITHDRAWAL_REQUESTED.name,
                        "currentApprovalStage" to "WITHDRAWAL_REVIEW",
                        "withdrawalReason" to reason.trim().take(300),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                tx.set(
                    histRef,
                    mapOf(
                        "hospitalId" to hId,
                        "requestId" to request.id,
                        "action" to "WITHDRAWAL_REQUESTED",
                        "previousStatus" to LeaveRequestStatus.APPROVED.name,
                        "newStatus" to LeaveRequestStatus.WITHDRAWAL_REQUESTED.name,
                        "remarks" to reason.trim().take(300),
                        "actorUid" to uid,
                        "actorLabel" to actorLabel.take(120),
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }.await()
            writeAudit(hId, uid, "EMPLOYEE", actorLabel, LeaveAuditEventType.LEAVE_WITHDRAWAL_REQUESTED.name, "LEAVE_REQUEST", request.id, reason.trim().take(120))
        }

    // -------------------------------------------------------------------------
    // Transactional Balance Helpers
    // -------------------------------------------------------------------------

    private fun debitBalanceInsideTx(
        tx: com.google.firebase.firestore.Transaction,
        hId: String,
        request: LeaveApplication,
        actorUid: String,
        actorLabel: String,
        config: LeaveHospitalConfig,
        allowNegative: Boolean,
    ) {
        val balRef = db.document(FirestorePaths.leaveBalanceDoc(hId, request.employeeId))
        val snap = tx.get(balRef)
        val (yearLabel, _, _) = LeaveManagementPolicy.resolveLeaveYearBounds(request.fromDate, config)
        val current = snap.toObject(EmployeeLeaveBalance::class.java)?.copy(employeeId = request.employeeId)
            ?: EmployeeLeaveBalance(
                employeeId = request.employeeId,
                hospitalId = hId,
                employeeUserId = request.employeeUserId,
                employeeCode = request.employeeCode,
                employeeName = request.employeeName,
                departmentId = request.departmentId,
                leaveYearLabel = yearLabel,
            )
        val bucket = current.buckets[request.leaveTypeId] ?: LeaveTypeBalanceBucket(
            leaveTypeId = request.leaveTypeId,
            leaveCode = request.leaveCode,
            leaveTypeName = request.leaveTypeName,
            paid = request.paid,
        )
        val before = bucket.computeAvailable()
        val nextBucket = bucket.copy(
            approvedLeaveUsed = LeaveTypeBalanceBucket.roundHalf(bucket.approvedLeaveUsed + request.applicableLeaveDays),
        ).let { it.copy(availableBalance = it.computeAvailable()) }

        if (request.paid && !allowNegative && nextBucket.availableBalance < 0.0) {
            throw IllegalStateException("Insufficient ${request.leaveCode} balance at approval (available: $before, required: ${request.applicableLeaveDays}).")
        }
        val updated = current.copy(
            buckets = current.buckets.toMutableMap().apply { put(request.leaveTypeId, nextBucket) },
            updatedByUid = actorUid,
        )
        tx.set(balRef, balanceToMap(updated))
        val txId = "lbt_app_${request.id}"
        tx.set(
            db.document(FirestorePaths.leaveBalanceTransactionDoc(hId, txId)),
            mapOf(
                "hospitalId" to hId,
                "employeeId" to request.employeeId,
                "employeeUserId" to request.employeeUserId,
                "leaveTypeId" to request.leaveTypeId,
                "leaveCode" to request.leaveCode,
                "leaveYearLabel" to yearLabel,
                "txType" to LeaveBalanceTxType.LEAVE_APPROVED_DEBIT.name,
                "deltaDays" to -request.applicableLeaveDays,
                "balanceBefore" to before,
                "balanceAfter" to nextBucket.availableBalance,
                "idempotencyKey" to txId,
                "referenceRequestId" to request.id,
                "reason" to "Approved leave ${request.fromDate}..${request.toDate}",
                "actorUid" to actorUid,
                "actorLabel" to actorLabel.take(120),
                "validationStatus" to "PENDING_BACKEND_VALIDATION",
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
    }

    private fun reverseBalanceInsideTx(
        tx: com.google.firebase.firestore.Transaction,
        hId: String,
        request: LeaveApplication,
        actorUid: String,
        actorLabel: String,
        config: LeaveHospitalConfig,
        txType: LeaveBalanceTxType,
    ) {
        val balRef = db.document(FirestorePaths.leaveBalanceDoc(hId, request.employeeId))
        val snap = tx.get(balRef)
        val current = snap.toObject(EmployeeLeaveBalance::class.java)?.copy(employeeId = request.employeeId) ?: return
        val bucket = current.buckets[request.leaveTypeId] ?: return
        val before = bucket.computeAvailable()
        val nextBucket = bucket.copy(
            approvedLeaveUsed = LeaveTypeBalanceBucket.roundHalf((bucket.approvedLeaveUsed - request.applicableLeaveDays).coerceAtLeast(0.0)),
            cancelledLeave = LeaveTypeBalanceBucket.roundHalf(bucket.cancelledLeave + request.applicableLeaveDays),
        ).let { it.copy(availableBalance = it.computeAvailable()) }
        val updated = current.copy(
            buckets = current.buckets.toMutableMap().apply { put(request.leaveTypeId, nextBucket) },
            updatedByUid = actorUid,
        )
        tx.set(balRef, balanceToMap(updated))
        val (yearLabel, _, _) = LeaveManagementPolicy.resolveLeaveYearBounds(request.fromDate, config)
        val txId = IdGenerator.newOperationId("lbt_rev")
        tx.set(
            db.document(FirestorePaths.leaveBalanceTransactionDoc(hId, txId)),
            mapOf(
                "hospitalId" to hId,
                "employeeId" to request.employeeId,
                "employeeUserId" to request.employeeUserId,
                "leaveTypeId" to request.leaveTypeId,
                "leaveCode" to request.leaveCode,
                "leaveYearLabel" to yearLabel,
                "txType" to txType.name,
                "deltaDays" to request.applicableLeaveDays,
                "balanceBefore" to before,
                "balanceAfter" to nextBucket.availableBalance,
                "idempotencyKey" to txId,
                "referenceRequestId" to request.id,
                "reason" to "Reversal for cancelled/withdrawn leave ${request.fromDate}..${request.toDate}",
                "actorUid" to actorUid,
                "actorLabel" to actorLabel.take(120),
                "validationStatus" to "PENDING_BACKEND_VALIDATION",
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
    }

    private fun balanceToMap(bal: EmployeeLeaveBalance): Map<String, Any?> = mapOf(
        "hospitalId" to bal.hospitalId,
        "employeeUserId" to bal.employeeUserId,
        "employeeCode" to bal.employeeCode,
        "employeeName" to bal.employeeName,
        "departmentId" to bal.departmentId,
        "leaveYearLabel" to bal.leaveYearLabel,
        "buckets" to bal.buckets.mapValues { (_, b) ->
            mapOf(
                "leaveTypeId" to b.leaveTypeId,
                "leaveCode" to b.leaveCode,
                "leaveTypeName" to b.leaveTypeName,
                "paid" to b.paid,
                "openingBalance" to b.openingBalance,
                "annualEntitlement" to b.annualEntitlement,
                "accruedLeave" to b.accruedLeave,
                "carryForward" to b.carryForward,
                "approvedAdjustments" to b.approvedAdjustments,
                "approvedLeaveUsed" to b.approvedLeaveUsed,
                "pendingLeave" to b.pendingLeave,
                "rejectedLeave" to b.rejectedLeave,
                "cancelledLeave" to b.cancelledLeave,
                "availableBalance" to b.computeAvailable(),
                "lastAccrualKey" to b.lastAccrualKey,
            )
        },
        "updatedByUid" to bal.updatedByUid,
        "updatedAt" to FieldValue.serverTimestamp(),
    )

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
        val auditId = IdGenerator.newOperationId("laud")
        runCatching {
            db.document(FirestorePaths.leaveAuditDoc(hospitalId, auditId)).set(
                mapOf(
                    "hospitalId" to hospitalId,
                    "actorUid" to actorUid,
                    "actorRole" to actorRole,
                    "actorLabel" to actorLabel.take(120),
                    "action" to action,
                    "entityType" to entityType,
                    "entityId" to entityId,
                    "summary" to summary.take(300),
                    "clientOperationId" to auditId,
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
        category: LeaveNotificationCategory,
    ) {
        val nId = IdGenerator.newOperationId("lnt")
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
