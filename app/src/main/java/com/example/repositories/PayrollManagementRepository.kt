package com.example.repositories

import com.example.data.remote.FirestorePaths
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.domain.usecase.SalaryCalculationEngine
import com.example.models.Employee
import com.example.models.HrAccount
import com.example.models.HrPermissions
import com.example.models.PayrollAggregateStats
import com.example.models.PayrollAuditEntry
import com.example.models.PayrollAuditEventType
import com.example.models.PayrollEmployeeRecord
import com.example.models.PayrollHospitalConfig
import com.example.models.PayrollNotificationCategory
import com.example.models.PayrollPeriod
import com.example.models.PayrollPeriodFormInput
import com.example.models.PayrollPeriodStatus
import com.example.models.PayrollPolicyFormInput
import com.example.models.PayrollRun
import com.example.models.PayrollRunHistoryEntry
import com.example.models.PayrollWorkflowStatus
import com.example.models.SalaryComponent
import com.example.models.SalaryComponentFormInput
import com.example.models.SalaryHoldRecord
import com.example.models.SalaryStructure
import com.example.models.SalaryStructureFormInput
import com.example.models.SalaryStructureHistoryEntry
import com.example.models.UserRole
import com.example.utils.IdGenerator
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.WriteBatch
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.math.BigDecimal

data class PayrollCallerAccess(
    val uid: String = "",
    val role: UserRole = UserRole.EMPLOYEE,
    val isAdmin: Boolean = false,
    val canManageComponents: Boolean = false,
    val canManageStructures: Boolean = false,
    val canGenerate: Boolean = false,
    val canVerify: Boolean = false,
    val canApprove: Boolean = false,
    val canViewReports: Boolean = false,
    val canManageHolds: Boolean = false,
    val legacyPayrollView: Boolean = false,
    val legacyPayrollProcess: Boolean = false,
) {
    val canOpenAdminWorkspace: Boolean
        get() = isAdmin || canManageComponents || canManageStructures || canGenerate ||
            canVerify || canApprove || canViewReports || canManageHolds ||
            legacyPayrollView || legacyPayrollProcess
    val canViewConfidentialSalaries: Boolean
        get() = isAdmin || canManageStructures || canGenerate || canVerify ||
            canApprove || canViewReports || legacyPayrollView || legacyPayrollProcess
}

interface PayrollManagementRepository {
    suspend fun fetchCallerAccess(hospitalId: String): Result<PayrollCallerAccess>

    fun observePolicy(hospitalId: String): Flow<PayrollHospitalConfig?>
    suspend fun savePolicy(
        hospitalId: String,
        input: PayrollPolicyFormInput,
        existing: PayrollHospitalConfig?,
        actorLabel: String,
    ): Result<PayrollHospitalConfig>

    fun observeComponents(hospitalId: String): Flow<List<SalaryComponent>>
    suspend fun saveComponent(
        hospitalId: String,
        input: SalaryComponentFormInput,
        existing: List<SalaryComponent>,
        actorRole: String,
        actorLabel: String,
    ): Result<SalaryComponent>
    suspend fun setComponentActive(
        hospitalId: String,
        component: SalaryComponent,
        active: Boolean,
        actorRole: String,
        actorLabel: String,
    ): Result<Unit>

    fun observeStructures(hospitalId: String): Flow<List<SalaryStructure>>
    fun observeMyStructures(hospitalId: String, userId: String): Flow<List<SalaryStructure>>
    fun observeStructureHistory(hospitalId: String): Flow<List<SalaryStructureHistoryEntry>>
    suspend fun saveStructure(
        hospitalId: String,
        input: SalaryStructureFormInput,
        employee: Employee?,
        components: List<SalaryComponent>,
        existing: List<SalaryStructure>,
        actorRole: String,
        actorLabel: String,
    ): Result<SalaryStructure>
    suspend fun bulkAssignTemplate(
        hospitalId: String,
        template: SalaryStructure,
        employees: List<Employee>,
        components: List<SalaryComponent>,
        existing: List<SalaryStructure>,
        effectiveFromIso: String,
        actorRole: String,
        actorLabel: String,
    ): Result<Pair<Int, List<String>>>

    fun observePeriods(hospitalId: String): Flow<List<PayrollPeriod>>
    suspend fun createPeriod(
        hospitalId: String,
        input: PayrollPeriodFormInput,
        existing: List<PayrollPeriod>,
        actorRole: String,
        actorLabel: String,
    ): Result<PayrollPeriod>
    suspend fun updatePeriodStatus(
        hospitalId: String,
        period: PayrollPeriod,
        newStatus: PayrollPeriodStatus,
        reason: String,
        actorRole: String,
        actorLabel: String,
    ): Result<Unit>

    fun observeRuns(hospitalId: String): Flow<List<PayrollRun>>
    fun observeRunEmployees(hospitalId: String, runId: String): Flow<List<PayrollEmployeeRecord>>
    fun observeRunHistory(hospitalId: String, runId: String): Flow<List<PayrollRunHistoryEntry>>
    fun observeMyPayrollRecords(hospitalId: String, userId: String, runIds: List<String>): Flow<List<PayrollEmployeeRecord>>
    suspend fun saveGeneratedRun(
        hospitalId: String,
        run: PayrollRun,
        records: List<PayrollEmployeeRecord>,
        actorRole: String,
        actorLabel: String,
    ): Result<PayrollRun>
    suspend fun submitRunForApproval(
        hospitalId: String,
        run: PayrollRun,
        config: PayrollHospitalConfig?,
        actorRole: String,
        actorLabel: String,
    ): Result<PayrollRun>
    suspend fun hrVerifyRun(
        hospitalId: String,
        run: PayrollRun,
        config: PayrollHospitalConfig?,
        remarks: String,
        actorRole: String,
        actorLabel: String,
        canVerify: Boolean,
    ): Result<PayrollRun>
    suspend fun approveRun(
        hospitalId: String,
        run: PayrollRun,
        config: PayrollHospitalConfig?,
        remarks: String,
        actorRole: String,
        actorLabel: String,
        isAdmin: Boolean,
        hasApprovePerm: Boolean,
    ): Result<PayrollRun>
    suspend fun rejectRun(
        hospitalId: String,
        run: PayrollRun,
        remarks: String,
        actorRole: String,
        actorLabel: String,
    ): Result<PayrollRun>
    suspend fun finalizeRun(
        hospitalId: String,
        run: PayrollRun,
        records: List<PayrollEmployeeRecord>,
        isAdmin: Boolean,
        hasApprovePerm: Boolean,
        actorRole: String,
        actorLabel: String,
    ): Result<PayrollRun>

    fun observeHolds(hospitalId: String): Flow<List<SalaryHoldRecord>>
    suspend fun holdEmployeeSalary(
        hospitalId: String,
        runId: String,
        record: PayrollEmployeeRecord,
        reason: String,
        remarks: String,
        actorRole: String,
        actorLabel: String,
    ): Result<Unit>
    suspend fun releaseEmployeeSalary(
        hospitalId: String,
        runId: String,
        record: PayrollEmployeeRecord,
        remarks: String,
        actorRole: String,
        actorLabel: String,
    ): Result<Unit>
    suspend fun markEmployeePaymentStatus(
        hospitalId: String,
        runId: String,
        record: PayrollEmployeeRecord,
        newStatus: PayrollWorkflowStatus,
        paidAmount: String,
        paidDateIso: String,
        actorRole: String,
        actorLabel: String,
    ): Result<Unit>

    fun observeAudit(hospitalId: String): Flow<List<PayrollAuditEntry>>
    fun observeAggregateStats(hospitalId: String): Flow<PayrollAggregateStats>
    suspend fun refreshAggregateStats(
        hospitalId: String,
        periods: List<PayrollPeriod>,
        runs: List<PayrollRun>,
        components: List<SalaryComponent>,
        structures: List<SalaryStructure>,
        onHoldCount: Int,
    ): Result<PayrollAggregateStats>
}

class FirebasePayrollManagementRepository(
    db: FirebaseFirestore,
    auth: FirebaseAuth,
) : BaseHospitalRepository(db, auth), PayrollManagementRepository {

    private fun currentUid(): String? = auth.currentUser?.uid?.takeIf { it.isNotBlank() }

    override suspend fun fetchCallerAccess(hospitalId: String): Result<PayrollCallerAccess> {
        val uid = currentUid() ?: return Result.failure(SecurityException("Sign in required."))
        return try {
            val hId = requireHospitalId(hospitalId)
            val userSnap = db.document(FirestorePaths.userDoc(uid)).get(Source.SERVER).await()
            val role = UserRole.fromRaw(userSnap.getString("role"))
            if (role == UserRole.HOSPITAL_ADMIN) {
                return Result.success(
                    PayrollCallerAccess(
                        uid = uid, role = role, isAdmin = true,
                        canManageComponents = true, canManageStructures = true,
                        canGenerate = true, canVerify = true, canApprove = true,
                        canViewReports = true, canManageHolds = true,
                        legacyPayrollView = true, legacyPayrollProcess = true,
                    ),
                )
            }
            if (role == UserRole.HR_MANAGER) {
                val hrSnap = db.document(FirestorePaths.hrAccountDoc(hId, uid)).get(Source.SERVER).await()
                val hr = hrSnap.toObject(HrAccount::class.java)
                val perms = if (hr != null && hr.active && hr.status == "ACTIVE") hr.parsedPermissions() else HrPermissions()
                return Result.success(
                    PayrollCallerAccess(
                        uid = uid,
                        role = role,
                        isAdmin = false,
                        canManageComponents = perms.salaryComponentMgmt,
                        canManageStructures = perms.salaryStructureMgmt,
                        canGenerate = perms.payrollGenerate || perms.payrollProcess,
                        canVerify = perms.payrollVerify,
                        canApprove = perms.payrollApprove,
                        canViewReports = perms.payrollReportView || perms.payrollView,
                        canManageHolds = perms.salaryHoldMgmt,
                        legacyPayrollView = perms.payrollView,
                        legacyPayrollProcess = perms.payrollProcess,
                    ),
                )
            }
            Result.success(PayrollCallerAccess(uid = uid, role = role))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun observePolicy(hospitalId: String): Flow<PayrollHospitalConfig?> {
        if (hospitalId.isBlank()) return flowOf(null)
        return db.document(FirestorePaths.payrollConfigDoc(hospitalId))
            .snapshots()
            .map { it.toObject(PayrollHospitalConfig::class.java) }
            .catch { emit(null) }
    }

    override suspend fun savePolicy(
        hospitalId: String,
        input: PayrollPolicyFormInput,
        existing: PayrollHospitalConfig?,
        actorLabel: String,
    ): Result<PayrollHospitalConfig> = executeFirestoreCall(OperationType.UPDATE, FirestorePaths.payrollConfigDoc(hospitalId)) {
        val hId = requireHospitalId(hospitalId)
        val uid = requireUserId()
        val errs = SalaryCalculationEngine.validatePolicyForm(input)
        require(errs.isEmpty()) { errs.first() }
        val nextVer = (existing?.version ?: 0) + 1
        val opId = IdGenerator.newOperationId("op")
        val payload = hashMapOf<String, Any?>(
            "hospitalId" to hId,
            "policyName" to input.policyName.trim().ifBlank { "Hospital Payroll Policy" },
            "currency" to "INR",
            "approvalMode" to input.approvalMode.name,
            "roundingMode" to input.roundingMode.name,
            "decimalScale" to 2,
            "requireSeparationOfDuties" to input.requireSeparationOfDuties,
            "allowNegativeNet" to input.allowNegativeNet,
            "applyProRataForJoinExit" to input.applyProRataForJoinExit,
            "deductUnpaidLeave" to input.deductUnpaidLeave,
            "includeApprovedOt" to input.includeApprovedOt,
            "outdoorDutyEligibility" to input.outdoorDutyEligibility.name,
            "otCrossPeriodPolicy" to input.otCrossPeriodPolicy.name,
            "deductAbsentDays" to input.deductAbsentDays,
            "halfDayFactor" to input.halfDayFactorText.trim(),
            "workingDaysBasis" to (input.workingDaysBasisText.trim().toIntOrNull() ?: 30),
            "requireHoldApproval" to false,
            "loanRecoveryModuleStatus" to "NOT_CONFIGURED",
            "version" to nextVer,
            "updatedByUid" to uid,
            "updatedByLabel" to actorLabel.ifBlank { uid },
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (existing == null) payload["createdAt"] = FieldValue.serverTimestamp()
        val batch = db.batch()
        batch.set(db.document(FirestorePaths.payrollConfigDoc(hId)), payload)
        writeAudit(batch, hId, uid, "HOSPITAL_ADMIN", actorLabel, PayrollAuditEventType.PAYROLL_PERIOD_CREATED, "payrollConfig", "default", "Payroll policy updated (v$nextVer, mode=${input.approvalMode.name}).", opId)
        batch.commit().await()
        PayrollHospitalConfig(
            id = "default", hospitalId = hId, policyName = input.policyName.trim().ifBlank { "Hospital Payroll Policy" },
            approvalMode = input.approvalMode.name, roundingMode = input.roundingMode.name,
            requireSeparationOfDuties = input.requireSeparationOfDuties, allowNegativeNet = input.allowNegativeNet,
            applyProRataForJoinExit = input.applyProRataForJoinExit, deductUnpaidLeave = input.deductUnpaidLeave,
            includeApprovedOt = input.includeApprovedOt, outdoorDutyEligibility = input.outdoorDutyEligibility.name,
            otCrossPeriodPolicy = input.otCrossPeriodPolicy.name, deductAbsentDays = input.deductAbsentDays,
            halfDayFactor = input.halfDayFactorText.trim(), workingDaysBasis = input.workingDaysBasisText.trim().toIntOrNull() ?: 30,
            version = nextVer, updatedByUid = uid, updatedByLabel = actorLabel,
        )
    }

    override fun observeComponents(hospitalId: String): Flow<List<SalaryComponent>> {
        if (hospitalId.isBlank()) return flowOf(emptyList())
        return db.collection(FirestorePaths.salaryComponents(hospitalId))
            .orderBy("code", Query.Direction.ASCENDING)
            .snapshots()
            .map { it.toObjects(SalaryComponent::class.java) }
            .catch { emit(emptyList()) }
    }

    override suspend fun saveComponent(
        hospitalId: String,
        input: SalaryComponentFormInput,
        existing: List<SalaryComponent>,
        actorRole: String,
        actorLabel: String,
    ): Result<SalaryComponent> = executeFirestoreCall(OperationType.CREATE, FirestorePaths.salaryComponents(hospitalId)) {
        val hId = requireHospitalId(hospitalId)
        val uid = requireUserId()
        val errs = SalaryCalculationEngine.validateComponentForm(input, existing)
        require(errs.isEmpty()) { errs.first() }
        val isEdit = !input.editingId.isNullOrBlank()
        val prev = existing.firstOrNull { it.id == input.editingId }
        val id = if (isEdit) input.editingId!! else IdGenerator.newOperationId("sc")
        val norm = SalaryCalculationEngine.normalizeCode(input.code)
        val nextVer = (prev?.version ?: 0) + 1
        val opId = IdGenerator.newOperationId("op")
        val fixedDec = SalaryCalculationEngine.formatMoney(SalaryCalculationEngine.parseDecimal(input.fixedAmountText), input.roundingMode)
        val pctDec = SalaryCalculationEngine.formatMoney(SalaryCalculationEngine.parseDecimal(input.percentageValueText), input.roundingMode)
        val payload = hashMapOf<String, Any?>(
            "hospitalId" to hId,
            "code" to input.code.trim().uppercase(),
            "normalizedCode" to norm,
            "name" to input.name.trim(),
            "description" to input.description.trim(),
            "category" to input.category.name,
            "calculationType" to input.calculationType.name,
            "fixedAmount" to fixedDec,
            "percentageValue" to pctDec,
            "formulaExpression" to input.formulaExpression.trim(),
            "applicableConditions" to input.applicableConditions.trim(),
            "taxable" to input.taxable,
            "recurring" to input.recurring,
            "roundingMode" to input.roundingMode.name,
            "effectiveFromIso" to input.effectiveFromIso.trim(),
            "effectiveToIso" to input.effectiveToIso.trim(),
            "active" to input.active,
            "referencedInFinalizedPayroll" to (prev?.referencedInFinalizedPayroll ?: false),
            "version" to nextVer,
            "statutoryNotice" to SalaryCalculationEngine.STATUTORY_NOTICE,
            "createdByUid" to (prev?.createdByUid ?: uid),
            "updatedByUid" to uid,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (!isEdit) payload["createdAt"] = FieldValue.serverTimestamp()
        val batch = db.batch()
        batch.set(db.document(FirestorePaths.salaryComponentDoc(hId, id)), payload)
        writeAudit(
            batch, hId, uid, actorRole, actorLabel,
            if (isEdit) PayrollAuditEventType.SALARY_COMPONENT_UPDATED else PayrollAuditEventType.SALARY_COMPONENT_CREATED,
            "salaryComponents", id, "Component $norm (${input.name.trim()}) saved v$nextVer.", opId,
        )
        batch.commit().await()
        SalaryComponent(
            id = id, hospitalId = hId, code = input.code.trim().uppercase(), normalizedCode = norm,
            name = input.name.trim(), description = input.description.trim(), category = input.category.name,
            calculationType = input.calculationType.name, fixedAmount = fixedDec, percentageValue = pctDec,
            formulaExpression = input.formulaExpression.trim(), applicableConditions = input.applicableConditions.trim(),
            taxable = input.taxable, recurring = input.recurring, roundingMode = input.roundingMode.name,
            effectiveFromIso = input.effectiveFromIso.trim(), effectiveToIso = input.effectiveToIso.trim(),
            active = input.active, referencedInFinalizedPayroll = prev?.referencedInFinalizedPayroll ?: false,
            version = nextVer, createdByUid = prev?.createdByUid ?: uid, updatedByUid = uid,
        )
    }

    override suspend fun setComponentActive(
        hospitalId: String,
        component: SalaryComponent,
        active: Boolean,
        actorRole: String,
        actorLabel: String,
    ): Result<Unit> = executeFirestoreCall(OperationType.UPDATE, FirestorePaths.salaryComponentDoc(hospitalId, component.id)) {
        val hId = requireHospitalId(hospitalId)
        val uid = requireUserId()
        val opId = IdGenerator.newOperationId("op")
        val batch = db.batch()
        batch.update(
            db.document(FirestorePaths.salaryComponentDoc(hId, component.id)),
            mapOf("active" to active, "updatedByUid" to uid, "updatedAt" to FieldValue.serverTimestamp()),
        )
        writeAudit(batch, hId, uid, actorRole, actorLabel, PayrollAuditEventType.SALARY_COMPONENT_UPDATED, "salaryComponents", component.id, "Component ${component.code} active=$active.", opId)
        batch.commit().await()
    }

    override fun observeStructures(hospitalId: String): Flow<List<SalaryStructure>> {
        if (hospitalId.isBlank()) return flowOf(emptyList())
        return db.collection(FirestorePaths.salaryStructures(hospitalId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { it.toObjects(SalaryStructure::class.java) }
            .catch { emit(emptyList()) }
    }

    override fun observeMyStructures(hospitalId: String, userId: String): Flow<List<SalaryStructure>> {
        if (hospitalId.isBlank() || userId.isBlank()) return flowOf(emptyList())
        return db.collection(FirestorePaths.salaryStructures(hospitalId))
            .whereEqualTo("employeeUserId", userId)
            .snapshots()
            .map { snap -> snap.toObjects(SalaryStructure::class.java).sortedByDescending { it.effectiveFromIso } }
            .catch { emit(emptyList()) }
    }

    override fun observeStructureHistory(hospitalId: String): Flow<List<SalaryStructureHistoryEntry>> {
        if (hospitalId.isBlank()) return flowOf(emptyList())
        return db.collection(FirestorePaths.salaryStructureHistory(hospitalId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .snapshots()
            .map { it.toObjects(SalaryStructureHistoryEntry::class.java) }
            .catch { emit(emptyList()) }
    }

    override suspend fun saveStructure(
        hospitalId: String,
        input: SalaryStructureFormInput,
        employee: Employee?,
        components: List<SalaryComponent>,
        existing: List<SalaryStructure>,
        actorRole: String,
        actorLabel: String,
    ): Result<SalaryStructure> = executeFirestoreCall(OperationType.CREATE, FirestorePaths.salaryStructures(hospitalId)) {
        val hId = requireHospitalId(hospitalId)
        val uid = requireUserId()
        val errs = SalaryCalculationEngine.validateStructureForm(input, existing, components)
        require(errs.isEmpty()) { errs.first() }
        val basic = SalaryCalculationEngine.roundMoney(SalaryCalculationEngine.parseDecimal(input.basicSalaryText))
        val selected = components.filter { it.id in input.selectedComponentIds && it.active }
        val est = SalaryCalculationEngine.estimateStructure(basic, selected, input.componentOverrides)
        val prev = input.previousStructureId?.let { pid -> existing.firstOrNull { it.id == pid } }
        val id = IdGenerator.newOperationId("ss")
        val opId = IdGenerator.newOperationId("op")
        val nextVer = (prev?.version ?: 0) + 1
        val isRevision = prev != null

        val payload = hashMapOf<String, Any?>(
            "hospitalId" to hId,
            "structureName" to input.structureName.trim(),
            "isTemplate" to input.isTemplate,
            "employeeId" to (if (input.isTemplate) "" else employee?.id.orEmpty()),
            "employeeUserId" to (if (input.isTemplate) "" else employee?.userId.orEmpty()),
            "employeeCode" to (if (input.isTemplate) "" else employee?.employeeCode.orEmpty()),
            "employeeName" to (if (input.isTemplate) "" else employee?.fullName.orEmpty()),
            "departmentId" to (if (input.isTemplate) "" else employee?.departmentId.orEmpty()),
            "designationId" to (if (input.isTemplate) "" else employee?.designationId.orEmpty()),
            "employmentType" to (if (input.isTemplate) "" else employee?.employmentType.orEmpty()),
            "effectiveFromIso" to input.effectiveFromIso.trim(),
            "effectiveToIso" to input.effectiveToIso.trim(),
            "basicSalary" to basic.toPlainString(),
            "earnings" to est.earnings,
            "deductions" to est.deductions,
            "grossSalary" to est.gross.toPlainString(),
            "estimatedDeductions" to est.totalDeductions.toPlainString(),
            "estimatedNetSalary" to est.net.toPlainString(),
            "grossPaise" to SalaryCalculationEngine.toPaise(est.gross),
            "deductionsPaise" to SalaryCalculationEngine.toPaise(est.totalDeductions),
            "netPaise" to SalaryCalculationEngine.toPaise(est.net),
            "currency" to "INR",
            "paymentFrequency" to input.paymentFrequency.name,
            "status" to "ACTIVE",
            "version" to nextVer,
            "previousStructureId" to prev?.id,
            "revisionReason" to input.revisionReason.trim(),
            "createdByUid" to uid,
            "updatedByUid" to uid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        val batch = db.batch()
        if (prev != null) {
            batch.update(
                db.document(FirestorePaths.salaryStructureDoc(hId, prev.id)),
                mapOf("status" to "SUPERSEDED", "updatedByUid" to uid, "updatedAt" to FieldValue.serverTimestamp()),
            )
        }
        batch.set(db.document(FirestorePaths.salaryStructureDoc(hId, id)), payload)
        val histId = IdGenerator.newOperationId("ssh")
        batch.set(
            db.document(FirestorePaths.salaryStructureHistoryDoc(hId, histId)),
            hashMapOf(
                "hospitalId" to hId,
                "structureId" to id,
                "employeeId" to (employee?.id.orEmpty()),
                "version" to nextVer,
                "action" to (if (isRevision) "SALARY_REVISED" else "STRUCTURE_CREATED"),
                "previousGrossSalary" to (prev?.grossSalary ?: "0.00"),
                "newGrossSalary" to est.gross.toPlainString(),
                "previousNetSalary" to (prev?.estimatedNetSalary ?: "0.00"),
                "newNetSalary" to est.net.toPlainString(),
                "reason" to input.revisionReason.trim().ifBlank { "Initial assignment" },
                "actorUid" to uid,
                "actorLabel" to actorLabel.ifBlank { uid },
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        writeAudit(
            batch, hId, uid, actorRole, actorLabel,
            if (isRevision) PayrollAuditEventType.SALARY_REVISION_CREATED else PayrollAuditEventType.SALARY_STRUCTURE_CREATED,
            "salaryStructures", id, "Salary structure '${input.structureName.trim()}' saved (v$nextVer).", opId,
        )
        batch.commit().await()
        SalaryStructure(
            id = id, hospitalId = hId, structureName = input.structureName.trim(), isTemplate = input.isTemplate,
            employeeId = if (input.isTemplate) "" else employee?.id.orEmpty(),
            employeeUserId = if (input.isTemplate) "" else employee?.userId.orEmpty(),
            employeeCode = if (input.isTemplate) "" else employee?.employeeCode.orEmpty(),
            employeeName = if (input.isTemplate) "" else employee?.fullName.orEmpty(),
            effectiveFromIso = input.effectiveFromIso.trim(), effectiveToIso = input.effectiveToIso.trim(),
            basicSalary = basic.toPlainString(), earnings = est.earnings, deductions = est.deductions,
            grossSalary = est.gross.toPlainString(), estimatedDeductions = est.totalDeductions.toPlainString(),
            estimatedNetSalary = est.net.toPlainString(), version = nextVer, previousStructureId = prev?.id,
        )
    }

    override suspend fun bulkAssignTemplate(
        hospitalId: String,
        template: SalaryStructure,
        employees: List<Employee>,
        components: List<SalaryComponent>,
        existing: List<SalaryStructure>,
        effectiveFromIso: String,
        actorRole: String,
        actorLabel: String,
    ): Result<Pair<Int, List<String>>> = executeFirestoreCall(OperationType.CREATE, FirestorePaths.salaryStructures(hospitalId)) {
        var success = 0
        val errors = mutableListOf<String>()
        val selectedIds = (template.earnings + template.deductions).map { it.componentId }.toSet()
        val overrides = (template.earnings + template.deductions).associate { it.componentId to it.configuredValue }
        employees.forEach { emp ->
            val form = SalaryStructureFormInput(
                structureName = "${template.structureName} - ${emp.employeeCode}",
                isTemplate = false,
                employeeId = emp.id,
                effectiveFromIso = effectiveFromIso,
                basicSalaryText = template.basicSalary,
                selectedComponentIds = selectedIds,
                componentOverrides = overrides,
                paymentFrequency = template.parsedFrequency(),
                revisionReason = "Bulk assigned from template ${template.structureName}",
            )
            val res = saveStructure(hospitalId, form, emp, components, existing, actorRole, actorLabel)
            if (res.isSuccess) success++ else errors += "${emp.employeeCode}: ${res.exceptionOrNull()?.message}"
        }
        success to errors
    }

    override fun observePeriods(hospitalId: String): Flow<List<PayrollPeriod>> {
        if (hospitalId.isBlank()) return flowOf(emptyList())
        return db.collection(FirestorePaths.payrollPeriods(hospitalId))
            .orderBy("startDateIso", Query.Direction.DESCENDING)
            .snapshots()
            .map { it.toObjects(PayrollPeriod::class.java) }
            .catch { emit(emptyList()) }
    }

    override suspend fun createPeriod(
        hospitalId: String,
        input: PayrollPeriodFormInput,
        existing: List<PayrollPeriod>,
        actorRole: String,
        actorLabel: String,
    ): Result<PayrollPeriod> = executeFirestoreCall(OperationType.CREATE, FirestorePaths.payrollPeriods(hospitalId)) {
        val hId = requireHospitalId(hospitalId)
        val uid = requireUserId()
        val errs = SalaryCalculationEngine.validatePeriodForm(input, existing)
        require(errs.isEmpty()) { errs.first() }
        val id = IdGenerator.newOperationId("pp")
        val opId = IdGenerator.newOperationId("op")
        val payload = hashMapOf<String, Any?>(
            "hospitalId" to hId,
            "periodName" to input.periodName.trim(),
            "periodCode" to input.periodCode.trim().uppercase(),
            "startDateIso" to input.startDateIso.trim(),
            "endDateIso" to input.endDateIso.trim(),
            "paymentDateIso" to input.paymentDateIso.trim(),
            "frequency" to input.frequency.name,
            "timezoneId" to input.timezoneId.trim().ifBlank { "Asia/Kolkata" },
            "status" to PayrollPeriodStatus.OPEN.name,
            "createdByUid" to uid,
            "updatedByUid" to uid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        val batch = db.batch()
        batch.set(db.document(FirestorePaths.payrollPeriodDoc(hId, id)), payload)
        writeAudit(batch, hId, uid, actorRole, actorLabel, PayrollAuditEventType.PAYROLL_PERIOD_CREATED, "payrollPeriods", id, "Period ${input.periodCode.trim()} created (${input.startDateIso}..${input.endDateIso}).", opId)
        batch.commit().await()
        PayrollPeriod(
            id = id, hospitalId = hId, periodName = input.periodName.trim(),
            periodCode = input.periodCode.trim().uppercase(),
            startDateIso = input.startDateIso.trim(), endDateIso = input.endDateIso.trim(),
            paymentDateIso = input.paymentDateIso.trim(), frequency = input.frequency.name,
            timezoneId = input.timezoneId.trim().ifBlank { "Asia/Kolkata" },
            status = PayrollPeriodStatus.OPEN.name,
        )
    }

    override suspend fun updatePeriodStatus(
        hospitalId: String,
        period: PayrollPeriod,
        newStatus: PayrollPeriodStatus,
        reason: String,
        actorRole: String,
        actorLabel: String,
    ): Result<Unit> = executeFirestoreCall(OperationType.UPDATE, FirestorePaths.payrollPeriodDoc(hospitalId, period.id)) {
        val hId = requireHospitalId(hospitalId)
        val uid = requireUserId()
        if (newStatus == PayrollPeriodStatus.REOPENED && reason.trim().length < 5) {
            throw IllegalArgumentException("Reopen reason must be at least 5 characters.")
        }
        val updates = mutableMapOf<String, Any?>(
            "status" to newStatus.name,
            "updatedByUid" to uid,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (newStatus == PayrollPeriodStatus.LOCKED) {
            updates["lockedByUid"] = uid
            updates["lockedAt"] = FieldValue.serverTimestamp()
        }
        if (newStatus == PayrollPeriodStatus.REOPENED) {
            updates["reopenReason"] = reason.trim()
            updates["reopenedByUid"] = uid
        }
        db.document(FirestorePaths.payrollPeriodDoc(hId, period.id)).update(updates).await()
    }

    override fun observeRuns(hospitalId: String): Flow<List<PayrollRun>> {
        if (hospitalId.isBlank()) return flowOf(emptyList())
        return db.collection(FirestorePaths.payrollRuns(hospitalId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { it.toObjects(PayrollRun::class.java) }
            .catch { emit(emptyList()) }
    }

    override fun observeRunEmployees(hospitalId: String, runId: String): Flow<List<PayrollEmployeeRecord>> {
        if (hospitalId.isBlank() || runId.isBlank()) return flowOf(emptyList())
        return db.collection(FirestorePaths.payrollRunEmployees(hospitalId, runId))
            .snapshots()
            .map { it.toObjects(PayrollEmployeeRecord::class.java).sortedBy { r -> r.employeeCode } }
            .catch { emit(emptyList()) }
    }

    override fun observeRunHistory(hospitalId: String, runId: String): Flow<List<PayrollRunHistoryEntry>> {
        if (hospitalId.isBlank() || runId.isBlank()) return flowOf(emptyList())
        return db.collection(FirestorePaths.payrollRunHistory(hospitalId, runId))
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .snapshots()
            .map { it.toObjects(PayrollRunHistoryEntry::class.java) }
            .catch { emit(emptyList()) }
    }

    override fun observeMyPayrollRecords(hospitalId: String, userId: String, runIds: List<String>): Flow<List<PayrollEmployeeRecord>> {
        if (hospitalId.isBlank() || userId.isBlank() || runIds.isEmpty()) return flowOf(emptyList())
        return db.collection(FirestorePaths.payrollRunEmployees(hospitalId, runIds.first()))
            .whereEqualTo("employeeUserId", userId)
            .snapshots()
            .map { it.toObjects(PayrollEmployeeRecord::class.java) }
            .catch { emit(emptyList()) }
    }

    override suspend fun saveGeneratedRun(
        hospitalId: String,
        run: PayrollRun,
        records: List<PayrollEmployeeRecord>,
        actorRole: String,
        actorLabel: String,
    ): Result<PayrollRun> = executeFirestoreCall(OperationType.CREATE, FirestorePaths.payrollRuns(hospitalId)) {
        val hId = requireHospitalId(hospitalId)
        val uid = requireUserId()
        val runId = run.id.ifBlank { IdGenerator.newOperationId("pr") }
        val opId = IdGenerator.newOperationId("op")
        val payload = hashMapOf<String, Any?>(
            "hospitalId" to hId,
            "periodId" to run.periodId,
            "periodCode" to run.periodCode,
            "periodName" to run.periodName,
            "departmentFilterId" to run.departmentFilterId,
            "version" to run.version,
            "status" to PayrollWorkflowStatus.CALCULATED.name,
            "approvalModeSnapshot" to run.approvalModeSnapshot,
            "validationStatus" to SalaryCalculationEngine.BACKEND_PENDING,
            "employeeCount" to records.size,
            "failedCount" to run.failedEmployees.size,
            "onHoldCount" to 0,
            "paidCount" to 0,
            "totalGross" to run.totalGross,
            "totalDeductions" to run.totalDeductions,
            "totalNet" to run.totalNet,
            "totalGrossPaise" to run.totalGrossPaise,
            "totalDeductionsPaise" to run.totalDeductionsPaise,
            "totalNetPaise" to run.totalNetPaise,
            "currency" to run.currency,
            "failedEmployees" to run.failedEmployees.take(50),
            "warningMessages" to run.warningMessages.take(50),
            "generatedByUid" to uid,
            "generatedByLabel" to actorLabel.ifBlank { uid },
            "idempotencyKey" to run.idempotencyKey.ifBlank { opId },
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        val batch = db.batch()
        batch.set(db.document(FirestorePaths.payrollRunDoc(hId, runId)), payload)
        records.forEach { r ->
            val empDoc = hashMapOf<String, Any?>(
                "hospitalId" to hId,
                "payrollRunId" to runId,
                "periodId" to r.periodId,
                "periodCode" to r.periodCode,
                "employeeId" to r.employeeId,
                "employeeUserId" to r.employeeUserId,
                "employeeCode" to r.employeeCode,
                "employeeName" to r.employeeName,
                "departmentId" to r.departmentId,
                "designationId" to r.designationId,
                "salaryStructureId" to r.salaryStructureId,
                "salaryStructureVersion" to r.salaryStructureVersion,
                "calculationVersion" to r.calculationVersion,
                "currency" to r.currency,
                "basicSalary" to r.basicSalary,
                "grossSalary" to r.grossSalary,
                "totalDeductions" to r.totalDeductions,
                "netSalary" to r.netSalary,
                "grossPaise" to r.grossPaise,
                "deductionsPaise" to r.deductionsPaise,
                "netPaise" to r.netPaise,
                "otEarnings" to r.otEarnings,
                "unpaidLeaveDeduction" to r.unpaidLeaveDeduction,
                "attendanceDeduction" to r.attendanceDeduction,
                "loanRecoveryAmount" to r.loanRecoveryAmount,
                "totalPeriodDays" to r.totalPeriodDays,
                "payableDays" to r.payableDays,
                "presentDays" to r.presentDays,
                "absentDays" to r.absentDays,
                "halfDays" to r.halfDays,
                "lateMarks" to r.lateMarks,
                "weeklyOffDays" to r.weeklyOffDays,
                "paidHolidays" to r.paidHolidays,
                "unpaidHolidays" to r.unpaidHolidays,
                "approvedCorrectionsCount" to r.approvedCorrectionsCount,
                "outdoorDutyDays" to r.outdoorDutyDays,
                "incompleteAttendanceCount" to r.incompleteAttendanceCount,
                "paidLeaveDays" to r.paidLeaveDays,
                "unpaidLeaveDays" to r.unpaidLeaveDays,
                "approvedOtMinutes" to r.approvedOtMinutes,
                "earningsBreakdown" to r.earningsBreakdown,
                "deductionsBreakdown" to r.deductionsBreakdown,
                "attendanceSourceRefs" to r.attendanceSourceRefs,
                "leaveSourceRefs" to r.leaveSourceRefs,
                "otSourceRefs" to r.otSourceRefs,
                "outdoorDutySourceRefs" to r.outdoorDutySourceRefs,
                "adjustmentRefs" to r.adjustmentRefs,
                "loanRecoveryRefs" to r.loanRecoveryRefs,
                "warnings" to r.warnings,
                "approvalStatus" to PayrollWorkflowStatus.CALCULATED.name,
                "paymentStatus" to PayrollWorkflowStatus.PAYMENT_PENDING.name,
                "onHold" to false,
                "paidAmount" to "0.00",
                "validationStatus" to SalaryCalculationEngine.BACKEND_PENDING,
                "calculatedAtIso" to r.calculatedAtIso,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            batch.set(db.document(FirestorePaths.payrollRunEmployeeDoc(hId, runId, r.employeeId)), empDoc)
        }
        writeHistory(batch, hId, runId, "DRAFT", "CALCULATED", "PAYROLL_GENERATED", "Generated ${records.size} employee record(s), ${run.failedEmployees.size} failed.", uid, actorRole, actorLabel)
        writeAudit(batch, hId, uid, actorRole, actorLabel, PayrollAuditEventType.PAYROLL_GENERATED, "payrollRuns", runId, "Payroll ${run.periodCode} generated for ${records.size} employee(s). Net=${run.totalNet}.", opId)
        batch.commit().await()
        run.copy(id = runId, status = PayrollWorkflowStatus.CALCULATED.name, generatedByUid = uid, generatedByLabel = actorLabel)
    }

    override suspend fun submitRunForApproval(
        hospitalId: String,
        run: PayrollRun,
        config: PayrollHospitalConfig?,
        actorRole: String,
        actorLabel: String,
    ): Result<PayrollRun> = executeFirestoreCall(OperationType.UPDATE, FirestorePaths.payrollRunDoc(hospitalId, run.id)) {
        val hId = requireHospitalId(hospitalId)
        val uid = requireUserId()
        val mode = config?.parsedApprovalMode() ?: run.parsedApprovalMode()
        val next = SalaryCalculationEngine.initialSubmittedStatus(mode)
        val opId = IdGenerator.newOperationId("op")
        val batch = db.batch()
        batch.update(
            db.document(FirestorePaths.payrollRunDoc(hId, run.id)),
            mapOf("status" to next.name, "approvalModeSnapshot" to mode.name, "updatedAt" to FieldValue.serverTimestamp()),
        )
        writeHistory(batch, hId, run.id, run.status, next.name, "SUBMITTED_FOR_APPROVAL", "Submitted under $mode workflow.", uid, actorRole, actorLabel)
        batch.commit().await()
        run.copy(status = next.name, approvalModeSnapshot = mode.name)
    }

    override suspend fun hrVerifyRun(
        hospitalId: String,
        run: PayrollRun,
        config: PayrollHospitalConfig?,
        remarks: String,
        actorRole: String,
        actorLabel: String,
        canVerify: Boolean,
    ): Result<PayrollRun> = executeFirestoreCall(OperationType.UPDATE, FirestorePaths.payrollRunDoc(hospitalId, run.id)) {
        val hId = requireHospitalId(hospitalId)
        val uid = requireUserId()
        val err = SalaryCalculationEngine.canVerifyRun(run, uid, canVerify, config)
        if (err != null) throw IllegalStateException(err)
        val isHrOnly = run.approvalModeSnapshot == "HR_ONLY"
        val next = if (isHrOnly) PayrollWorkflowStatus.APPROVED else PayrollWorkflowStatus.PENDING_ADMIN_APPROVAL
        val ref = db.document(FirestorePaths.payrollRunDoc(hId, run.id))
        db.runTransaction { tx ->
            val snap = tx.get(ref)
            if (snap.getString("status") != PayrollWorkflowStatus.PENDING_HR_VERIFICATION.name) {
                throw IllegalStateException("Payroll run status changed concurrently. Refresh and retry.")
            }
            val upd = mutableMapOf<String, Any?>(
                "status" to next.name,
                "hrVerifiedByUid" to uid,
                "hrVerifiedByLabel" to actorLabel.ifBlank { uid },
                "hrRemarks" to remarks.trim(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (isHrOnly) {
                upd["adminApprovedByUid"] = uid
                upd["adminApprovedByLabel"] = actorLabel.ifBlank { uid }
                upd["adminRemarks"] = remarks.trim()
            }
            tx.update(ref, upd)
        }.await()
        val opId = IdGenerator.newOperationId("op")
        val batch = db.batch()
        writeHistory(batch, hId, run.id, run.status, next.name, if (isHrOnly) "HR_APPROVED" else "HR_VERIFIED", remarks.trim(), uid, actorRole, actorLabel)
        writeAudit(batch, hId, uid, actorRole, actorLabel, if (isHrOnly) PayrollAuditEventType.PAYROLL_APPROVED else PayrollAuditEventType.PAYROLL_VERIFIED, "payrollRuns", run.id, "Payroll ${run.periodCode} moved to ${next.name}.", opId)
        batch.commit().await()
        run.copy(status = next.name, hrVerifiedByUid = uid, hrVerifiedByLabel = actorLabel, hrRemarks = remarks.trim())
    }

    override suspend fun approveRun(
        hospitalId: String,
        run: PayrollRun,
        config: PayrollHospitalConfig?,
        remarks: String,
        actorRole: String,
        actorLabel: String,
        isAdmin: Boolean,
        hasApprovePerm: Boolean,
    ): Result<PayrollRun> = executeFirestoreCall(OperationType.UPDATE, FirestorePaths.payrollRunDoc(hospitalId, run.id)) {
        val hId = requireHospitalId(hospitalId)
        val uid = requireUserId()
        val err = SalaryCalculationEngine.canApproveRun(run, uid, isAdmin, hasApprovePerm, config)
        if (err != null) throw IllegalStateException(err)
        val ref = db.document(FirestorePaths.payrollRunDoc(hId, run.id))
        db.runTransaction { tx ->
            val snap = tx.get(ref)
            val s = snap.getString("status").orEmpty()
            if (s !in setOf(PayrollWorkflowStatus.PENDING_HR_VERIFICATION.name, PayrollWorkflowStatus.PENDING_ADMIN_APPROVAL.name)) {
                throw IllegalStateException("Payroll run status changed to $s concurrently.")
            }
            tx.update(
                ref,
                mapOf(
                    "status" to PayrollWorkflowStatus.APPROVED.name,
                    "adminApprovedByUid" to uid,
                    "adminApprovedByLabel" to actorLabel.ifBlank { uid },
                    "adminRemarks" to remarks.trim(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
        }.await()
        val opId = IdGenerator.newOperationId("op")
        val batch = db.batch()
        writeHistory(batch, hId, run.id, run.status, "APPROVED", "ADMIN_APPROVED", remarks.trim(), uid, actorRole, actorLabel)
        writeAudit(batch, hId, uid, actorRole, actorLabel, PayrollAuditEventType.PAYROLL_APPROVED, "payrollRuns", run.id, "Payroll ${run.periodCode} approved.", opId)
        batch.commit().await()
        run.copy(status = "APPROVED", adminApprovedByUid = uid, adminApprovedByLabel = actorLabel, adminRemarks = remarks.trim())
    }

    override suspend fun rejectRun(
        hospitalId: String,
        run: PayrollRun,
        remarks: String,
        actorRole: String,
        actorLabel: String,
    ): Result<PayrollRun> = executeFirestoreCall(OperationType.UPDATE, FirestorePaths.payrollRunDoc(hospitalId, run.id)) {
        val hId = requireHospitalId(hospitalId)
        val uid = requireUserId()
        val err = SalaryCalculationEngine.validateRejection(run, remarks)
        if (err != null) throw IllegalArgumentException(err)
        val opId = IdGenerator.newOperationId("op")
        val ref = db.document(FirestorePaths.payrollRunDoc(hId, run.id))
        db.runTransaction { tx ->
            val snap = tx.get(ref)
            val cur = PayrollWorkflowStatus.fromRaw(snap.getString("status"))
            if (cur.isLockedOrFinal) throw IllegalStateException("Finalized payroll cannot be rejected.")
            tx.update(
                ref,
                mapOf(
                    "status" to PayrollWorkflowStatus.REJECTED.name,
                    "rejectionReason" to remarks.trim(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
        }.await()
        val batch = db.batch()
        writeHistory(batch, hId, run.id, run.status, "REJECTED", "REJECTED", remarks.trim(), uid, actorRole, actorLabel)
        writeAudit(batch, hId, uid, actorRole, actorLabel, PayrollAuditEventType.PAYROLL_REJECTED, "payrollRuns", run.id, "Payroll ${run.periodCode} rejected: ${remarks.trim()}", opId)
        batch.commit().await()
        run.copy(status = "REJECTED", rejectionReason = remarks.trim())
    }

    override suspend fun finalizeRun(
        hospitalId: String,
        run: PayrollRun,
        records: List<PayrollEmployeeRecord>,
        isAdmin: Boolean,
        hasApprovePerm: Boolean,
        actorRole: String,
        actorLabel: String,
    ): Result<PayrollRun> = executeFirestoreCall(OperationType.UPDATE, FirestorePaths.payrollRunDoc(hospitalId, run.id)) {
        val hId = requireHospitalId(hospitalId)
        val uid = requireUserId()
        val err = SalaryCalculationEngine.canFinalizeRun(run, isAdmin, hasApprovePerm)
        if (err != null) throw IllegalStateException(err)
        val opId = IdGenerator.newOperationId("op")
        val batch = db.batch()
        batch.update(
            db.document(FirestorePaths.payrollRunDoc(hId, run.id)),
            mapOf(
                "status" to PayrollWorkflowStatus.FINALIZED.name,
                "finalizedByUid" to uid,
                "finalizedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )
        records.forEach { r ->
            batch.update(
                db.document(FirestorePaths.payrollRunEmployeeDoc(hId, run.id, r.employeeId)),
                mapOf("approvalStatus" to PayrollWorkflowStatus.FINALIZED.name, "updatedAt" to FieldValue.serverTimestamp()),
            )
            writeNotification(batch, hId, r.employeeUserId, "Salary Finalized (${run.periodCode})", "Your payroll for ${run.periodCode} is finalized. Net: INR ${r.netSalary}.", PayrollNotificationCategory.PAYROLL_APPROVED)
        }
        writeHistory(batch, hId, run.id, "APPROVED", "FINALIZED", "FINALIZED", "Locked immutable payroll run.", uid, actorRole, actorLabel)
        writeAudit(batch, hId, uid, actorRole, actorLabel, PayrollAuditEventType.PAYROLL_FINALIZED, "payrollRuns", run.id, "Payroll ${run.periodCode} finalized (${records.size} employees).", opId)
        batch.commit().await()
        run.copy(status = "FINALIZED", finalizedByUid = uid)
    }

    override fun observeHolds(hospitalId: String): Flow<List<SalaryHoldRecord>> {
        if (hospitalId.isBlank()) return flowOf(emptyList())
        return db.collection(FirestorePaths.salaryHoldRecords(hospitalId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { it.toObjects(SalaryHoldRecord::class.java) }
            .catch { emit(emptyList()) }
    }

    override suspend fun holdEmployeeSalary(
        hospitalId: String,
        runId: String,
        record: PayrollEmployeeRecord,
        reason: String,
        remarks: String,
        actorRole: String,
        actorLabel: String,
    ): Result<Unit> = executeFirestoreCall(OperationType.UPDATE, FirestorePaths.payrollRunEmployeeDoc(hospitalId, runId, record.employeeId)) {
        val hId = requireHospitalId(hospitalId)
        val uid = requireUserId()
        val err = SalaryCalculationEngine.canHoldEmployee(record, reason)
        if (err != null) throw IllegalStateException(err)
        val holdId = IdGenerator.newOperationId("sh")
        val opId = IdGenerator.newOperationId("op")
        val batch = db.batch()
        batch.update(
            db.document(FirestorePaths.payrollRunEmployeeDoc(hId, runId, record.employeeId)),
            mapOf(
                "onHold" to true,
                "holdReason" to reason.trim(),
                "holdRecordId" to holdId,
                "paymentStatus" to PayrollWorkflowStatus.ON_HOLD.name,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.set(
            db.document(FirestorePaths.salaryHoldRecordDoc(hId, holdId)),
            hashMapOf(
                "hospitalId" to hId,
                "payrollRunId" to runId,
                "employeePayrollId" to record.employeeId,
                "employeeId" to record.employeeId,
                "employeeCode" to record.employeeCode,
                "employeeName" to record.employeeName,
                "periodCode" to record.periodCode,
                "action" to "HOLD",
                "reason" to reason.trim(),
                "remarks" to remarks.trim(),
                "originalNetSalary" to record.netSalary,
                "actorUid" to uid,
                "actorLabel" to actorLabel.ifBlank { uid },
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        writeAudit(batch, hId, uid, actorRole, actorLabel, PayrollAuditEventType.PAYROLL_PUT_ON_HOLD, "salaryHoldRecords", holdId, "Salary held for ${record.employeeCode}: ${reason.trim()}", opId)
        writeNotification(batch, hId, record.employeeUserId, "Salary On Hold (${record.periodCode})", "Your salary for ${record.periodCode} is on hold: ${reason.trim()}", PayrollNotificationCategory.PAYROLL_ON_HOLD)
        batch.commit().await()
    }

    override suspend fun releaseEmployeeSalary(
        hospitalId: String,
        runId: String,
        record: PayrollEmployeeRecord,
        remarks: String,
        actorRole: String,
        actorLabel: String,
    ): Result<Unit> = executeFirestoreCall(OperationType.UPDATE, FirestorePaths.payrollRunEmployeeDoc(hospitalId, runId, record.employeeId)) {
        val hId = requireHospitalId(hospitalId)
        val uid = requireUserId()
        require(record.onHold) { "Salary is not currently on hold." }
        val holdId = IdGenerator.newOperationId("sr")
        val opId = IdGenerator.newOperationId("op")
        val batch = db.batch()
        batch.update(
            db.document(FirestorePaths.payrollRunEmployeeDoc(hId, runId, record.employeeId)),
            mapOf(
                "onHold" to false,
                "holdReason" to null,
                "holdRecordId" to holdId,
                "paymentStatus" to PayrollWorkflowStatus.PAYMENT_PENDING.name,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.set(
            db.document(FirestorePaths.salaryHoldRecordDoc(hId, holdId)),
            hashMapOf(
                "hospitalId" to hId,
                "payrollRunId" to runId,
                "employeePayrollId" to record.employeeId,
                "employeeId" to record.employeeId,
                "employeeCode" to record.employeeCode,
                "employeeName" to record.employeeName,
                "periodCode" to record.periodCode,
                "action" to "RELEASE",
                "reason" to "Salary hold released",
                "remarks" to remarks.trim(),
                "originalNetSalary" to record.netSalary,
                "actorUid" to uid,
                "actorLabel" to actorLabel.ifBlank { uid },
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        writeAudit(batch, hId, uid, actorRole, actorLabel, PayrollAuditEventType.PAYROLL_RELEASED, "salaryHoldRecords", holdId, "Salary hold released for ${record.employeeCode}.", opId)
        writeNotification(batch, hId, record.employeeUserId, "Salary Released (${record.periodCode})", "Hold released on your ${record.periodCode} salary. Payment is now pending.", PayrollNotificationCategory.PAYROLL_RELEASED)
        batch.commit().await()
    }

    override suspend fun markEmployeePaymentStatus(
        hospitalId: String,
        runId: String,
        record: PayrollEmployeeRecord,
        newStatus: PayrollWorkflowStatus,
        paidAmount: String,
        paidDateIso: String,
        actorRole: String,
        actorLabel: String,
    ): Result<Unit> = executeFirestoreCall(OperationType.UPDATE, FirestorePaths.payrollRunEmployeeDoc(hospitalId, runId, record.employeeId)) {
        val hId = requireHospitalId(hospitalId)
        val uid = requireUserId()
        if (newStatus == PayrollWorkflowStatus.PAID) {
            SalaryCalculationEngine.canMarkPaid(record)?.let { throw IllegalStateException(it) }
        }
        val cleanAmt = SalaryCalculationEngine.formatMoney(SalaryCalculationEngine.parseDecimal(paidAmount).max(BigDecimal.ZERO))
        val opId = IdGenerator.newOperationId("op")
        val batch = db.batch()
        batch.update(
            db.document(FirestorePaths.payrollRunEmployeeDoc(hId, runId, record.employeeId)),
            mapOf(
                "paymentStatus" to newStatus.name,
                "paidAmount" to cleanAmt,
                "paidDateIso" to paidDateIso.trim(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )
        writeAudit(batch, hId, uid, actorRole, actorLabel, PayrollAuditEventType.PAYROLL_PAYMENT_UPDATED, "payrollRuns", runId, "Payment updated for ${record.employeeCode}: ${newStatus.name} (INR $cleanAmt).", opId)
        writeNotification(batch, hId, record.employeeUserId, "Salary Payment Updated", "Status for ${record.periodCode}: ${newStatus.label} (INR $cleanAmt).", PayrollNotificationCategory.PAYROLL_PAYMENT_UPDATED)
        batch.commit().await()
    }

    override fun observeAudit(hospitalId: String): Flow<List<PayrollAuditEntry>> {
        if (hospitalId.isBlank()) return flowOf(emptyList())
        return db.collection(FirestorePaths.payrollAudit(hospitalId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .snapshots()
            .map { it.toObjects(PayrollAuditEntry::class.java) }
            .catch { emit(emptyList()) }
    }

    override fun observeAggregateStats(hospitalId: String): Flow<PayrollAggregateStats> {
        if (hospitalId.isBlank()) return flowOf(PayrollAggregateStats())
        return db.document(FirestorePaths.payrollStatsDoc(hospitalId))
            .snapshots()
            .map { it.toObject(PayrollAggregateStats::class.java) ?: PayrollAggregateStats() }
            .catch { emit(PayrollAggregateStats()) }
    }

    override suspend fun refreshAggregateStats(
        hospitalId: String,
        periods: List<PayrollPeriod>,
        runs: List<PayrollRun>,
        components: List<SalaryComponent>,
        structures: List<SalaryStructure>,
        onHoldCount: Int,
    ): Result<PayrollAggregateStats> = executeFirestoreCall(OperationType.UPDATE, FirestorePaths.payrollStatsDoc(hospitalId)) {
        val hId = requireHospitalId(hospitalId)
        val stats = PayrollAggregateStats(
            totalPeriods = periods.size,
            totalRuns = runs.size,
            draftRuns = runs.count { it.parsedStatus() in setOf(PayrollWorkflowStatus.DRAFT, PayrollWorkflowStatus.CALCULATED) },
            pendingApprovalRuns = runs.count { it.parsedStatus() in setOf(PayrollWorkflowStatus.PENDING_HR_VERIFICATION, PayrollWorkflowStatus.PENDING_ADMIN_APPROVAL) },
            finalizedRuns = runs.count { it.parsedStatus().isLockedOrFinal },
            employeesOnHold = onHoldCount,
            activeComponents = components.count { it.active },
            activeStructures = structures.count { !it.isTemplate && it.isActive() },
        )
        db.document(FirestorePaths.payrollStatsDoc(hId)).set(
            hashMapOf(
                "totalPeriods" to stats.totalPeriods,
                "totalRuns" to stats.totalRuns,
                "draftRuns" to stats.draftRuns,
                "pendingApprovalRuns" to stats.pendingApprovalRuns,
                "finalizedRuns" to stats.finalizedRuns,
                "employeesOnHold" to stats.employeesOnHold,
                "activeComponents" to stats.activeComponents,
                "activeStructures" to stats.activeStructures,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        stats
    }

    private fun writeHistory(
        batch: WriteBatch,
        hospitalId: String,
        runId: String,
        fromStatus: String,
        toStatus: String,
        action: String,
        remarks: String,
        actorUid: String,
        actorRole: String,
        actorLabel: String,
    ) {
        val id = IdGenerator.newOperationId("prh")
        batch.set(
            db.document(FirestorePaths.payrollRunHistoryDoc(hospitalId, runId, id)),
            hashMapOf(
                "hospitalId" to hospitalId,
                "payrollRunId" to runId,
                "fromStatus" to fromStatus,
                "toStatus" to toStatus,
                "action" to action,
                "remarks" to remarks.take(400),
                "actorUid" to actorUid,
                "actorRole" to actorRole,
                "actorLabel" to actorLabel.ifBlank { actorUid },
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
    }

    private fun writeAudit(
        batch: WriteBatch,
        hospitalId: String,
        actorUid: String,
        actorRole: String,
        actorLabel: String,
        event: PayrollAuditEventType,
        entityType: String,
        entityId: String,
        summary: String,
        opId: String,
    ) {
        val id = IdGenerator.newOperationId("pa")
        batch.set(
            db.document(FirestorePaths.payrollAuditDoc(hospitalId, id)),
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
        batch: WriteBatch,
        hospitalId: String,
        targetUserId: String,
        title: String,
        body: String,
        category: PayrollNotificationCategory,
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
