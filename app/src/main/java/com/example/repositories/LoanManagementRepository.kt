package com.example.repositories

import com.example.data.remote.FirestorePaths
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.domain.usecase.LoanCalculationEngine
import com.example.models.Employee
import com.example.models.LoanAccount
import com.example.models.LoanApplication
import com.example.models.LoanApplicationStatus
import com.example.models.LoanApprovalMode
import com.example.models.LoanAuditAction
import com.example.models.LoanAuditEntry
import com.example.models.LoanClosureStatus
import com.example.models.LoanConstants
import com.example.models.LoanDisbursementRecord
import com.example.models.LoanDisbursementStatus
import com.example.models.LoanHistoryEntry
import com.example.models.LoanInstallment
import com.example.models.LoanLedgerEntry
import com.example.models.LoanLedgerEntryType
import com.example.models.LoanPaymentMethod
import com.example.models.LoanPolicy
import com.example.models.LoanRecoverySource
import com.example.models.LoanRepaymentRecord
import com.example.models.LoanTransactionType
import com.example.models.PayrollEmployeeRecord
import com.example.models.PayrollRun
import com.example.models.PayrollWorkflowStatus
import com.example.utils.IdGenerator
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

data class LoanCallerAccess(
    val uid: String = "",
    val label: String = "",
    val isAdmin: Boolean = false,
    val canManagePolicies: Boolean = false,
    val canManageRequests: Boolean = false,
    val canApprove: Boolean = false,
    val canDisburse: Boolean = false,
    val canRecordRepayments: Boolean = false,
    val canViewReports: Boolean = false,
) {
    val canOpenAdminWorkspace: Boolean
        get() = isAdmin || canManagePolicies || canManageRequests || canApprove ||
            canDisburse || canRecordRepayments || canViewReports
}

interface LoanManagementRepository {
    fun observePolicies(hospitalId: String): Flow<List<LoanPolicy>>
    fun observeAllApplications(hospitalId: String): Flow<List<LoanApplication>>
    fun observeMyApplications(hospitalId: String, userId: String): Flow<List<LoanApplication>>
    fun observeAllAccounts(hospitalId: String): Flow<List<LoanAccount>>
    fun observeMyAccounts(hospitalId: String, userId: String): Flow<List<LoanAccount>>
    fun observeInstallments(hospitalId: String, loanId: String): Flow<List<LoanInstallment>>
    fun observeDisbursements(hospitalId: String, loanId: String): Flow<List<LoanDisbursementRecord>>
    fun observeRepayments(hospitalId: String, loanId: String): Flow<List<LoanRepaymentRecord>>
    fun observeLedger(hospitalId: String, loanId: String): Flow<List<LoanLedgerEntry>>
    fun observeAudit(hospitalId: String): Flow<List<LoanAuditEntry>>

    suspend fun savePolicy(hospitalId: String, policy: LoanPolicy, access: LoanCallerAccess): Result<LoanPolicy>
    suspend fun setPolicyActive(hospitalId: String, policyId: String, active: Boolean, access: LoanCallerAccess): Result<Unit>
    suspend fun submitApplication(hospitalId: String, app: LoanApplication, asDraft: Boolean): Result<LoanApplication>
    suspend fun withdrawApplication(hospitalId: String, applicationId: String, remarks: String, actorLabel: String): Result<Unit>
    suspend fun hrVerifyApplication(hospitalId: String, applicationId: String, remarks: String, access: LoanCallerAccess): Result<Unit>
    suspend fun approveApplication(
        hospitalId: String,
        applicationId: String,
        employee: Employee,
        policy: LoanPolicy,
        basicSalaryRaw: String,
        existingAccounts: List<LoanAccount>,
        remarks: String,
        access: LoanCallerAccess,
    ): Result<LoanAccount>
    suspend fun rejectApplication(hospitalId: String, applicationId: String, reason: String, access: LoanCallerAccess): Result<Unit>
    suspend fun recordDisbursement(
        hospitalId: String,
        loanId: String,
        amountRaw: String,
        dateIso: String,
        method: LoanPaymentMethod,
        reference: String,
        remarks: String,
        access: LoanCallerAccess,
    ): Result<LoanAccount>
    suspend fun recordManualRepayment(
        hospitalId: String,
        loanId: String,
        amountRaw: String,
        dateIso: String,
        method: LoanPaymentMethod,
        reference: String,
        remarks: String,
        isEarlyRepayment: Boolean,
        access: LoanCallerAccess,
    ): Result<LoanAccount>
    suspend fun postFinalizedPayrollRecoveries(
        hospitalId: String,
        run: PayrollRun,
        records: List<PayrollEmployeeRecord>,
        access: LoanCallerAccess,
    ): Result<Int>
}

class FirebaseLoanManagementRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
) : LoanManagementRepository {

    private fun uid(): String = auth.currentUser?.uid.orEmpty()

    override fun observePolicies(hospitalId: String): Flow<List<LoanPolicy>> = callbackFlow {
        val reg = db.collection(FirestorePaths.loanPolicies(hospitalId))
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, FirestorePaths.loanPolicies(hospitalId))
                    trySend(emptyList()); return@addSnapshotListener
                }
                trySend(snap?.toObjects(LoanPolicy::class.java).orEmpty())
            }
        awaitClose { reg.remove() }
    }

    override fun observeAllApplications(hospitalId: String): Flow<List<LoanApplication>> = callbackFlow {
        val reg = db.collection(FirestorePaths.loanApplications(hospitalId))
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .limit(200)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, FirestorePaths.loanApplications(hospitalId))
                    trySend(emptyList()); return@addSnapshotListener
                }
                trySend(snap?.toObjects(LoanApplication::class.java).orEmpty())
            }
        awaitClose { reg.remove() }
    }

    override fun observeMyApplications(hospitalId: String, userId: String): Flow<List<LoanApplication>> = callbackFlow {
        val reg = db.collection(FirestorePaths.loanApplications(hospitalId))
            .whereEqualTo("employeeUserId", userId)
            .limit(100)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, FirestorePaths.loanApplications(hospitalId))
                    trySend(emptyList()); return@addSnapshotListener
                }
                val sorted = snap?.toObjects(LoanApplication::class.java).orEmpty()
                    .sortedByDescending { it.requestedDateIso }
                trySend(sorted)
            }
        awaitClose { reg.remove() }
    }

    override fun observeAllAccounts(hospitalId: String): Flow<List<LoanAccount>> = callbackFlow {
        val reg = db.collection(FirestorePaths.loanAccounts(hospitalId))
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .limit(200)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, FirestorePaths.loanAccounts(hospitalId))
                    trySend(emptyList()); return@addSnapshotListener
                }
                trySend(snap?.toObjects(LoanAccount::class.java).orEmpty())
            }
        awaitClose { reg.remove() }
    }

    override fun observeMyAccounts(hospitalId: String, userId: String): Flow<List<LoanAccount>> = callbackFlow {
        val reg = db.collection(FirestorePaths.loanAccounts(hospitalId))
            .whereEqualTo("employeeUserId", userId)
            .limit(100)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, FirestorePaths.loanAccounts(hospitalId))
                    trySend(emptyList()); return@addSnapshotListener
                }
                trySend(snap?.toObjects(LoanAccount::class.java).orEmpty().sortedByDescending { it.approvedAtIso })
            }
        awaitClose { reg.remove() }
    }

    override fun observeInstallments(hospitalId: String, loanId: String): Flow<List<LoanInstallment>> = callbackFlow {
        val reg = db.collection(FirestorePaths.loanInstallments(hospitalId, loanId))
            .orderBy("installmentNumber", Query.Direction.ASCENDING)
            .limit(240)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, FirestorePaths.loanInstallments(hospitalId, loanId))
                    trySend(emptyList()); return@addSnapshotListener
                }
                trySend(snap?.toObjects(LoanInstallment::class.java).orEmpty())
            }
        awaitClose { reg.remove() }
    }

    override fun observeDisbursements(hospitalId: String, loanId: String): Flow<List<LoanDisbursementRecord>> = callbackFlow {
        val reg = db.collection(FirestorePaths.loanDisbursements(hospitalId, loanId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, FirestorePaths.loanDisbursements(hospitalId, loanId))
                    trySend(emptyList()); return@addSnapshotListener
                }
                trySend(snap?.toObjects(LoanDisbursementRecord::class.java).orEmpty())
            }
        awaitClose { reg.remove() }
    }

    override fun observeRepayments(hospitalId: String, loanId: String): Flow<List<LoanRepaymentRecord>> = callbackFlow {
        val reg = db.collection(FirestorePaths.loanRepayments(hospitalId, loanId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(200)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, FirestorePaths.loanRepayments(hospitalId, loanId))
                    trySend(emptyList()); return@addSnapshotListener
                }
                trySend(snap?.toObjects(LoanRepaymentRecord::class.java).orEmpty())
            }
        awaitClose { reg.remove() }
    }

    override fun observeLedger(hospitalId: String, loanId: String): Flow<List<LoanLedgerEntry>> = callbackFlow {
        val reg = db.collection(FirestorePaths.loanLedger(hospitalId, loanId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(250)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, FirestorePaths.loanLedger(hospitalId, loanId))
                    trySend(emptyList()); return@addSnapshotListener
                }
                trySend(snap?.toObjects(LoanLedgerEntry::class.java).orEmpty())
            }
        awaitClose { reg.remove() }
    }

    override fun observeAudit(hospitalId: String): Flow<List<LoanAuditEntry>> = callbackFlow {
        val reg = db.collection(FirestorePaths.loanAudit(hospitalId))
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(80)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, OperationType.LIST, FirestorePaths.loanAudit(hospitalId))
                    trySend(emptyList()); return@addSnapshotListener
                }
                trySend(snap?.toObjects(LoanAuditEntry::class.java).orEmpty())
            }
        awaitClose { reg.remove() }
    }

    override suspend fun savePolicy(hospitalId: String, policy: LoanPolicy, access: LoanCallerAccess): Result<LoanPolicy> = runCatching {
        require(access.isAdmin || access.canManagePolicies) { "Not authorized to manage loan policies." }
        require(policy.policyName.isNotBlank() && policy.policyCode.isNotBlank()) { "Policy code and name are required." }
        require(policy.minInstallments >= 1 && policy.maxInstallments >= policy.minInstallments) {
            "Invalid installment bounds."
        }
        val isNew = policy.id.isBlank()
        val id = if (isNew) IdGenerator.newOperationId("lnpol") else policy.id
        val nextVersion = if (isNew) 1 else policy.version + 1
        val saved = policy.copy(
            id = id,
            hospitalId = hospitalId,
            policyCode = policy.policyCode.trim().uppercase(),
            policyName = policy.policyName.trim(),
            version = nextVersion,
            updatedByUid = uid().ifBlank { access.uid },
        )
        val policyData = mutableMapOf<String, Any?>(
            "hospitalId" to saved.hospitalId,
            "policyCode" to saved.policyCode,
            "policyName" to saved.policyName,
            "transactionType" to saved.transactionType,
            "version" to saved.version,
            "enabled" to saved.enabled,
            "applicableDepartmentIds" to saved.applicableDepartmentIds,
            "applicableDesignationIds" to saved.applicableDesignationIds,
            "applicableEmploymentTypes" to saved.applicableEmploymentTypes,
            "minEmploymentMonths" to saved.minEmploymentMonths,
            "minSalaryAmount" to saved.minSalaryAmount,
            "maxLoanAmount" to saved.maxLoanAmount,
            "maxLoanToSalaryRatio" to saved.maxLoanToSalaryRatio,
            "minInstallments" to saved.minInstallments,
            "maxInstallments" to saved.maxInstallments,
            "interestEnabled" to saved.interestEnabled,
            "interestMethod" to saved.interestMethod,
            "annualInterestRate" to saved.annualInterestRate,
            "processingFeeAmount" to saved.processingFeeAmount,
            "earlyRepaymentAllowed" to saved.earlyRepaymentAllowed,
            "partialRepaymentAllowed" to saved.partialRepaymentAllowed,
            "allowPartialDisbursement" to saved.allowPartialDisbursement,
            "allowDuplicateActiveApplications" to saved.allowDuplicateActiveApplications,
            "allowAdvanceCredit" to saved.allowAdvanceCredit,
            "closureRequiresZeroBalance" to saved.closureRequiresZeroBalance,
            "monthlyPayrollRecoveryEnabled" to saved.monthlyPayrollRecoveryEnabled,
            "maxMonthlyRecoveryAmount" to saved.maxMonthlyRecoveryAmount,
            "recoveryFrequency" to saved.recoveryFrequency,
            "repaymentPriority" to saved.repaymentPriority,
            "roundingMode" to saved.roundingMode,
            "defaultDueDayOfMonth" to saved.defaultDueDayOfMonth.coerceIn(1, 31),
            "recoveryStartAfterDisbursementOnly" to saved.recoveryStartAfterDisbursementOnly,
            "approvalMode" to saved.approvalMode,
            "effectiveFromIso" to saved.effectiveFromIso,
            "effectiveToIso" to saved.effectiveToIso,
            "active" to saved.active,
            "updatedByUid" to saved.updatedByUid,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        val docRef = db.document(FirestorePaths.loanPolicyDoc(hospitalId, id))
        if (isNew) {
            policyData["createdAt"] = FieldValue.serverTimestamp()
            docRef.set(policyData).await()
        } else {
            docRef.update(policyData).await()
        }
        writeAudit(
            hospitalId,
            if (isNew) LoanAuditAction.POLICY_CREATED else LoanAuditAction.POLICY_UPDATED,
            "loanPolicy", id, "Policy ${saved.policyCode} v${saved.version} (${saved.transactionType})", access,
        )
        saved
    }

    override suspend fun setPolicyActive(hospitalId: String, policyId: String, active: Boolean, access: LoanCallerAccess): Result<Unit> = runCatching {
        require(access.isAdmin || access.canManagePolicies) { "Not authorized." }
        db.document(FirestorePaths.loanPolicyDoc(hospitalId, policyId)).update(
            mapOf(
                "active" to active,
                "enabled" to active,
                "updatedByUid" to uid().ifBlank { access.uid },
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        ).await()
        writeAudit(
            hospitalId,
            if (active) LoanAuditAction.POLICY_ACTIVATED else LoanAuditAction.POLICY_DEACTIVATED,
            "loanPolicy", policyId, "Policy active=$active", access,
        )
    }

    override suspend fun submitApplication(hospitalId: String, app: LoanApplication, asDraft: Boolean): Result<LoanApplication> = runCatching {
        val callerUid = uid()
        require(callerUid.isNotBlank() && callerUid == app.employeeUserId) {
            "Employees may only submit loan/advance applications for themselves."
        }
        val initialStatus = if (asDraft) {
            LoanApplicationStatus.DRAFT
        } else {
            when (app.parsedApprovalMode()) {
                LoanApprovalMode.ADMIN_ONLY -> LoanApplicationStatus.PENDING_ADMIN_APPROVAL
                LoanApprovalMode.HR_ONLY, LoanApprovalMode.HR_THEN_ADMIN -> LoanApplicationStatus.PENDING_HR_VERIFICATION
            }
        }
        val id = app.id.ifBlank { IdGenerator.newOperationId("lnapp") }
        val saved = app.copy(id = id, hospitalId = hospitalId, status = initialStatus.name)
        db.document(FirestorePaths.loanApplicationDoc(hospitalId, id)).set(
            mapOf(
                "hospitalId" to saved.hospitalId,
                "employeeId" to saved.employeeId,
                "employeeUserId" to saved.employeeUserId,
                "employeeCode" to saved.employeeCode,
                "employeeName" to saved.employeeName,
                "departmentId" to saved.departmentId,
                "designationId" to saved.designationId,
                "employmentType" to saved.employmentType,
                "transactionType" to saved.transactionType,
                "policyId" to saved.policyId,
                "policyName" to saved.policyName,
                "policyVersion" to saved.policyVersion,
                "policySnapshot" to saved.policySnapshot,
                "purpose" to saved.purpose.trim(),
                "requestedAmount" to saved.requestedAmount,
                "preferredInstallments" to saved.preferredInstallments,
                "preferredFirstRecoveryMonth" to saved.preferredFirstRecoveryMonth,
                "requestedDateIso" to saved.requestedDateIso.ifBlank { LocalDate.now().toString() },
                "supportingDocTitle" to saved.supportingDocTitle,
                "supportingDocRef" to saved.supportingDocRef,
                "remarks" to saved.remarks.trim(),
                "status" to saved.status,
                "approvalModeSnapshot" to saved.approvalModeSnapshot,
                "estimatedInstallment" to saved.estimatedInstallment,
                "estimatedTotalInterest" to saved.estimatedTotalInterest,
                "estimatedProcessingFee" to saved.estimatedProcessingFee,
                "estimatedTotalPayable" to saved.estimatedTotalPayable,
                "basicSalarySnapshot" to saved.basicSalarySnapshot,
                "grossSalarySnapshot" to saved.grossSalarySnapshot,
                "existingOutstandingSnapshot" to saved.existingOutstandingSnapshot,
                "eligibleAmountSnapshot" to saved.eligibleAmountSnapshot,
                "calculationVersion" to saved.calculationVersion,
                "backendValidationStatus" to LoanConstants.BACKEND_STATUS,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        ).await()
        writeHistory(
            FirestorePaths.loanApplicationHistoryDoc(hospitalId, id, IdGenerator.newOperationId("lnh")),
            hospitalId, id,
            if (asDraft) "SAVED_DRAFT" else "SUBMITTED",
            "", saved.status, saved.remarks, callerUid, "EMPLOYEE", saved.employeeName,
        )
        writeAudit(
            hospitalId,
            if (asDraft) LoanAuditAction.APPLICATION_SAVED else LoanAuditAction.APPLICATION_SUBMITTED,
            "loanApplication", id, "${saved.transactionType} application (${saved.status})",
            LoanCallerAccess(uid = callerUid, label = saved.employeeName),
        )
        saved
    }

    override suspend fun withdrawApplication(hospitalId: String, applicationId: String, remarks: String, actorLabel: String): Result<Unit> = runCatching {
        val callerUid = uid()
        val ref = db.document(FirestorePaths.loanApplicationDoc(hospitalId, applicationId))
        db.runTransaction { tx ->
            val snap = tx.get(ref)
            val app = snap.toObject(LoanApplication::class.java) ?: error("Application not found.")
            require(app.employeeUserId == callerUid) { "Cannot withdraw another employee's application." }
            require(app.parsedStatus().isOpen) { "Only open applications can be withdrawn." }
            tx.update(ref, mapOf("status" to LoanApplicationStatus.WITHDRAWN.name, "updatedAt" to FieldValue.serverTimestamp()))
        }.await()
        writeHistory(
            FirestorePaths.loanApplicationHistoryDoc(hospitalId, applicationId, IdGenerator.newOperationId("lnh")),
            hospitalId, applicationId, "WITHDRAWN", "OPEN", "WITHDRAWN", remarks, callerUid, "EMPLOYEE", actorLabel,
        )
    }

    override suspend fun hrVerifyApplication(hospitalId: String, applicationId: String, remarks: String, access: LoanCallerAccess): Result<Unit> = runCatching {
        require(access.canApprove || access.isAdmin) { "Missing loan approval permission." }
        val actorUid = uid().ifBlank { access.uid }
        val ref = db.document(FirestorePaths.loanApplicationDoc(hospitalId, applicationId))
        var fromStatus = ""
        db.runTransaction { tx ->
            val app = tx.get(ref).toObject(LoanApplication::class.java) ?: error("Application not found.")
            require(app.employeeUserId != actorUid) { "Self-verification is strictly forbidden." }
            require(app.parsedStatus() == LoanApplicationStatus.PENDING_HR_VERIFICATION || app.parsedStatus() == LoanApplicationStatus.SUBMITTED) {
                "Application is not pending HR verification."
            }
            fromStatus = app.status
            tx.update(
                ref,
                mapOf(
                    "status" to LoanApplicationStatus.PENDING_ADMIN_APPROVAL.name,
                    "hrVerifiedByUid" to actorUid,
                    "hrVerifiedByLabel" to access.label,
                    "hrVerifiedAtIso" to LocalDate.now().toString(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
        }.await()
        writeHistory(
            FirestorePaths.loanApplicationHistoryDoc(hospitalId, applicationId, IdGenerator.newOperationId("lnh")),
            hospitalId, applicationId, "HR_VERIFIED", fromStatus, "PENDING_ADMIN_APPROVAL", remarks,
            actorUid, if (access.isAdmin) "HOSPITAL_ADMIN" else "HR_MANAGER", access.label,
        )
        writeAudit(hospitalId, LoanAuditAction.APPLICATION_HR_VERIFIED, "loanApplication", applicationId, "HR verified", access)
    }

    override suspend fun approveApplication(
        hospitalId: String,
        applicationId: String,
        employee: Employee,
        policy: LoanPolicy,
        basicSalaryRaw: String,
        existingAccounts: List<LoanAccount>,
        remarks: String,
        access: LoanCallerAccess,
    ): Result<LoanAccount> = runCatching {
        val actorUid = uid().ifBlank { access.uid }
        require(access.isAdmin || access.canApprove) { "Not authorized to approve loan/advance requests." }
        val appRef = db.document(FirestorePaths.loanApplicationDoc(hospitalId, applicationId))
        val loanId = IdGenerator.newOperationId("ln")
        val loanNumPrefix = if (policy.parsedType() == LoanTransactionType.SALARY_ADVANCE) "ADV" else "LN"
        val ymNow = YearMonth.now()
        val loanNumber = "$loanNumPrefix/${ymNow}/${loanId.takeLast(5).uppercase()}"

        val createdAccount = db.runTransaction { tx ->
            val app = tx.get(appRef).toObject(LoanApplication::class.java) ?: error("Application not found.")
            require(app.employeeUserId != actorUid) { "Self-approval is strictly forbidden." }
            require(app.parsedStatus() != LoanApplicationStatus.APPROVED) { "Application is already approved." }
            val mode = app.parsedApprovalMode()
            when (mode) {
                LoanApprovalMode.ADMIN_ONLY -> require(access.isAdmin) { "Only Hospital Admin can approve this request." }
                LoanApprovalMode.HR_ONLY -> require(access.isAdmin || access.canApprove) { "HR approval permission required." }
                LoanApprovalMode.HR_THEN_ADMIN -> {
                    require(access.isAdmin) { "Final approval requires Hospital Admin." }
                    require(app.parsedStatus() == LoanApplicationStatus.PENDING_ADMIN_APPROVAL) {
                        "HR verification is required before Admin final approval."
                    }
                    require(app.hrVerifiedByUid != actorUid) { "Separation of duties: HR verifier cannot also give final approval." }
                }
            }
            // Revalidate eligibility at final approval time
            val elig = LoanCalculationEngine.evaluateEligibility(
                employee = employee,
                policy = policy,
                requestedAmountRaw = app.requestedAmount,
                requestedInstallments = app.preferredInstallments,
                basicSalaryRaw = basicSalaryRaw,
                existingAccounts = existingAccounts,
                existingApplications = emptyList(),
            )
            require(elig.eligible) { "Revalidation failed: ${elig.reasons.joinToString("; ")}" }

            val firstMonth = LoanCalculationEngine.parsePeriodMonth(app.preferredFirstRecoveryMonth) ?: ymNow.plusMonths(1)
            val calc = LoanCalculationEngine.calculateLoanAndSchedule(
                principalRaw = app.requestedAmount,
                installments = app.preferredInstallments,
                interestEnabled = policy.interestEnabled,
                interestMethod = policy.parsedInterestMethod(),
                annualRateRaw = policy.annualInterestRate,
                processingFeeRaw = policy.processingFeeAmount,
                roundingMode = policy.parsedRoundingMode(),
                firstRecoveryMonth = firstMonth,
                dueDayOfMonth = policy.defaultDueDayOfMonth,
                hospitalId = hospitalId,
                loanId = loanId,
                employeeId = app.employeeId,
                employeeUserId = app.employeeUserId,
                transactionType = app.parsedType(),
            )
            val totalOut = LoanCalculationEngine.parseDecimal(calc.principal)
                .add(LoanCalculationEngine.parseDecimal(calc.interestAmount))

            val acc = LoanAccount(
                id = loanId,
                hospitalId = hospitalId,
                loanNumber = loanNumber,
                applicationId = app.id,
                employeeId = app.employeeId,
                employeeUserId = app.employeeUserId,
                employeeCode = app.employeeCode,
                employeeName = app.employeeName,
                departmentId = app.departmentId,
                designationId = app.designationId,
                transactionType = app.transactionType,
                policyId = policy.id,
                policyName = policy.policyName,
                policyVersion = policy.version,
                policySnapshot = LoanCalculationEngine.buildPolicySnapshot(policy),
                approvedByUid = actorUid,
                approvedByLabel = access.label,
                approvedAtIso = LocalDate.now().toString(),
                interestMethod = policy.interestMethod,
                annualInterestRate = policy.annualInterestRate,
                installmentCount = app.preferredInstallments,
                monthlyInstallmentAmount = calc.installmentAmount,
                firstRecoveryMonth = firstMonth.toString(),
                dueDayOfMonth = policy.defaultDueDayOfMonth,
                repaymentPriority = policy.repaymentPriority,
                roundingMode = policy.roundingMode,
                monthlyPayrollRecoveryEnabled = policy.monthlyPayrollRecoveryEnabled,
                maxMonthlyRecoveryAmount = policy.maxMonthlyRecoveryAmount,
                allowPartialDisbursement = policy.allowPartialDisbursement,
                allowEarlyRepayment = policy.earlyRepaymentAllowed,
                allowPartialRepayment = policy.partialRepaymentAllowed,
                allowAdvanceCredit = policy.allowAdvanceCredit,
                originalPrincipal = calc.principal,
                totalInterest = calc.interestAmount,
                processingFee = calc.processingFee,
                totalPayable = calc.totalPayable,
                disbursedAmount = "0.00",
                disbursementStatus = LoanDisbursementStatus.NOT_DISBURSED.name,
                outstandingPrincipal = calc.principal,
                outstandingInterest = calc.interestAmount,
                totalOutstanding = LoanCalculationEngine.formatMoney(totalOut),
                nextDueDateIso = calc.schedule.firstOrNull()?.dueDateIso,
                closureStatus = LoanClosureStatus.OPEN.name,
                calculationVersion = LoanConstants.CALCULATION_VERSION,
            )

            tx.update(
                appRef,
                mapOf(
                    "status" to LoanApplicationStatus.APPROVED.name,
                    "approvedByUid" to actorUid,
                    "approvedByLabel" to access.label,
                    "approvedAtIso" to acc.approvedAtIso,
                    "linkedLoanId" to loanId,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            tx.set(
                db.document(FirestorePaths.loanAccountDoc(hospitalId, loanId)),
                mapOf(
                    "hospitalId" to acc.hospitalId,
                    "loanNumber" to acc.loanNumber,
                    "applicationId" to acc.applicationId,
                    "employeeId" to acc.employeeId,
                    "employeeUserId" to acc.employeeUserId,
                    "employeeCode" to acc.employeeCode,
                    "employeeName" to acc.employeeName,
                    "departmentId" to acc.departmentId,
                    "designationId" to acc.designationId,
                    "transactionType" to acc.transactionType,
                    "policyId" to acc.policyId,
                    "policyName" to acc.policyName,
                    "policyVersion" to acc.policyVersion,
                    "policySnapshot" to acc.policySnapshot,
                    "approvedByUid" to acc.approvedByUid,
                    "approvedByLabel" to acc.approvedByLabel,
                    "approvedAtIso" to acc.approvedAtIso,
                    "interestMethod" to acc.interestMethod,
                    "annualInterestRate" to acc.annualInterestRate,
                    "installmentCount" to acc.installmentCount,
                    "monthlyInstallmentAmount" to acc.monthlyInstallmentAmount,
                    "firstRecoveryMonth" to acc.firstRecoveryMonth,
                    "dueDayOfMonth" to acc.dueDayOfMonth,
                    "repaymentPriority" to acc.repaymentPriority,
                    "roundingMode" to acc.roundingMode,
                    "monthlyPayrollRecoveryEnabled" to acc.monthlyPayrollRecoveryEnabled,
                    "maxMonthlyRecoveryAmount" to acc.maxMonthlyRecoveryAmount,
                    "allowPartialDisbursement" to acc.allowPartialDisbursement,
                    "allowEarlyRepayment" to acc.allowEarlyRepayment,
                    "allowPartialRepayment" to acc.allowPartialRepayment,
                    "allowAdvanceCredit" to acc.allowAdvanceCredit,
                    "originalPrincipal" to acc.originalPrincipal,
                    "totalInterest" to acc.totalInterest,
                    "processingFee" to acc.processingFee,
                    "totalPayable" to acc.totalPayable,
                    "disbursedAmount" to "0.00",
                    "disbursementStatus" to acc.disbursementStatus,
                    "totalRepaidPayroll" to "0.00",
                    "totalRepaidManual" to "0.00",
                    "waivedAmount" to "0.00",
                    "advanceCreditAmount" to "0.00",
                    "outstandingPrincipal" to acc.outstandingPrincipal,
                    "outstandingInterest" to acc.outstandingInterest,
                    "totalOutstanding" to acc.totalOutstanding,
                    "nextDueDateIso" to acc.nextDueDateIso,
                    "closureStatus" to acc.closureStatus,
                    "calculationVersion" to acc.calculationVersion,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            calc.schedule.forEach { inst ->
                tx.set(
                    db.document(FirestorePaths.loanInstallmentDoc(hospitalId, loanId, inst.id)),
                    mapOf(
                        "hospitalId" to hospitalId,
                        "loanId" to loanId,
                        "employeeId" to inst.employeeId,
                        "employeeUserId" to inst.employeeUserId,
                        "transactionType" to inst.transactionType,
                        "installmentNumber" to inst.installmentNumber,
                        "periodCode" to inst.periodCode,
                        "dueDateIso" to inst.dueDateIso,
                        "principalAmount" to inst.principalAmount,
                        "interestAmount" to inst.interestAmount,
                        "totalInstallmentAmount" to inst.totalInstallmentAmount,
                        "paidPrincipalAmount" to "0.00",
                        "paidInterestAmount" to "0.00",
                        "paidAmount" to "0.00",
                        "remainingAmount" to inst.remainingAmount,
                        "status" to inst.status,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
            acc
        }.await()

        writeHistory(
            FirestorePaths.loanApplicationHistoryDoc(hospitalId, applicationId, IdGenerator.newOperationId("lnh")),
            hospitalId, applicationId, "APPROVED", "PENDING_APPROVAL", "APPROVED", remarks,
            actorUid, if (access.isAdmin) "HOSPITAL_ADMIN" else "HR_MANAGER", access.label,
        )
        writeAudit(hospitalId, LoanAuditAction.APPLICATION_APPROVED, "loanAccount", loanId, "Approved $loanNumber (${policy.transactionType})", access)
        createdAccount
    }

    override suspend fun rejectApplication(hospitalId: String, applicationId: String, reason: String, access: LoanCallerAccess): Result<Unit> = runCatching {
        require(access.isAdmin || access.canApprove) { "Not authorized." }
        require(reason.trim().length >= 3) { "Rejection remarks are mandatory." }
        val actorUid = uid().ifBlank { access.uid }
        val ref = db.document(FirestorePaths.loanApplicationDoc(hospitalId, applicationId))
        db.runTransaction { tx ->
            val app = tx.get(ref).toObject(LoanApplication::class.java) ?: error("Application not found.")
            require(app.parsedStatus().isOpen) { "Application is already closed." }
            tx.update(
                ref,
                mapOf(
                    "status" to LoanApplicationStatus.REJECTED.name,
                    "rejectionReason" to reason.trim(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
        }.await()
        writeHistory(
            FirestorePaths.loanApplicationHistoryDoc(hospitalId, applicationId, IdGenerator.newOperationId("lnh")),
            hospitalId, applicationId, "REJECTED", "OPEN", "REJECTED", reason.trim(),
            actorUid, if (access.isAdmin) "HOSPITAL_ADMIN" else "HR_MANAGER", access.label,
        )
        writeAudit(hospitalId, LoanAuditAction.APPLICATION_REJECTED, "loanApplication", applicationId, "Rejected request", access)
    }

    override suspend fun recordDisbursement(
        hospitalId: String,
        loanId: String,
        amountRaw: String,
        dateIso: String,
        method: LoanPaymentMethod,
        reference: String,
        remarks: String,
        access: LoanCallerAccess,
    ): Result<LoanAccount> = runCatching {
        require(access.isAdmin || access.canDisburse) { "Missing disbursement permission." }
        val amt = LoanCalculationEngine.money(LoanCalculationEngine.parseDecimal(amountRaw))
        require(amt > BigDecimal.ZERO) { "Disbursement amount must be positive." }
        val refTrim = reference.trim()
        require(refTrim.isNotBlank()) { "Payment confirmation reference is required." }
        val lockKey = LoanCalculationEngine.paymentRefLockKey("DISB", refTrim)
        val lockRef = db.document(FirestorePaths.loanRefLockDoc(hospitalId, lockKey))
        val loanRef = db.document(FirestorePaths.loanAccountDoc(hospitalId, loanId))
        val disbId = IdGenerator.newOperationId("lndisb")
        val ledgerId = IdGenerator.newOperationId("lnled")
        val actorUid = uid().ifBlank { access.uid }

        val updated = db.runTransaction { tx ->
            require(!tx.get(lockRef).exists()) { "Duplicate disbursement reference detected." }
            val acc = tx.get(loanRef).toObject(LoanAccount::class.java) ?: error("Loan account not found.")
            require(acc.parsedClosureStatus() == LoanClosureStatus.OPEN) { "Cannot disburse a closed/cancelled loan." }
            val approved = LoanCalculationEngine.parseDecimal(acc.originalPrincipal)
            val prevDisb = LoanCalculationEngine.parseDecimal(acc.disbursedAmount)
            val nextDisb = prevDisb.add(amt)
            require(nextDisb <= approved) { "Disbursement exceeds approved principal amount." }
            if (!acc.allowPartialDisbursement && nextDisb < approved) {
                error("Partial disbursement is disabled by the approved policy.")
            }
            val newStatus = LoanCalculationEngine.computeDisbursementStatus(acc.originalPrincipal, nextDisb.toPlainString())
            tx.set(lockRef, mapOf("hospitalId" to hospitalId, "kind" to "DISB", "loanId" to loanId, "createdAt" to FieldValue.serverTimestamp()))
            tx.set(
                db.document(FirestorePaths.loanDisbursementDoc(hospitalId, loanId, disbId)),
                mapOf(
                    "hospitalId" to hospitalId,
                    "loanId" to loanId,
                    "employeeId" to acc.employeeId,
                    "amount" to LoanCalculationEngine.formatMoney(amt),
                    "disbursementDateIso" to dateIso.ifBlank { LocalDate.now().toString() },
                    "paymentMethod" to method.name,
                    "paymentReference" to refTrim,
                    "remarks" to remarks.trim(),
                    "recordedByUid" to actorUid,
                    "recordedByLabel" to access.label,
                    "autoBankTransferStatus" to LoanConstants.AUTO_BANK_TRANSFER_STATUS,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            tx.set(
                db.document(FirestorePaths.loanLedgerDoc(hospitalId, loanId, ledgerId)),
                mapOf(
                    "hospitalId" to hospitalId,
                    "loanId" to loanId,
                    "employeeId" to acc.employeeId,
                    "transactionType" to acc.transactionType,
                    "entryType" to LoanLedgerEntryType.DISBURSEMENT.name,
                    "amount" to LoanCalculationEngine.formatMoney(amt),
                    "principalDelta" to "0.00",
                    "interestDelta" to "0.00",
                    "balanceAfter" to acc.totalOutstanding,
                    "sourceRef" to refTrim,
                    "entryDateIso" to dateIso.ifBlank { LocalDate.now().toString() },
                    "remarks" to remarks.trim(),
                    "actorUid" to actorUid,
                    "actorLabel" to access.label,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            tx.update(
                loanRef,
                mapOf(
                    "disbursedAmount" to LoanCalculationEngine.formatMoney(nextDisb),
                    "disbursementStatus" to newStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            acc.copy(disbursedAmount = LoanCalculationEngine.formatMoney(nextDisb), disbursementStatus = newStatus.name)
        }.await()
        writeAudit(hospitalId, LoanAuditAction.LOAN_DISBURSED, "loanAccount", loanId, "Disbursement recorded (${updated.disbursementStatus})", access)
        updated
    }

    override suspend fun recordManualRepayment(
        hospitalId: String,
        loanId: String,
        amountRaw: String,
        dateIso: String,
        method: LoanPaymentMethod,
        reference: String,
        remarks: String,
        isEarlyRepayment: Boolean,
        access: LoanCallerAccess,
    ): Result<LoanAccount> = runCatching {
        require(access.isAdmin || access.canRecordRepayments) { "Missing repayment recording permission." }
        val amt = LoanCalculationEngine.money(LoanCalculationEngine.parseDecimal(amountRaw))
        require(amt > BigDecimal.ZERO) { "Repayment amount must be positive." }
        val refTrim = reference.trim()
        val lockRef = if (refTrim.isNotBlank()) {
            db.document(FirestorePaths.loanRefLockDoc(hospitalId, LoanCalculationEngine.paymentRefLockKey("REP", refTrim)))
        } else {
            null
        }
        val loanRef = db.document(FirestorePaths.loanAccountDoc(hospitalId, loanId))
        val instSnap = db.collection(FirestorePaths.loanInstallments(hospitalId, loanId)).get().await()
        val currentInstallments = instSnap.toObjects(LoanInstallment::class.java)
        val repId = IdGenerator.newOperationId("lnrep")
        val ledgerId = IdGenerator.newOperationId("lnled")
        val actorUid = uid().ifBlank { access.uid }

        val updated = db.runTransaction { tx ->
            if (lockRef != null) {
                require(!tx.get(lockRef).exists()) { "Duplicate repayment reference detected." }
            }
            val acc = tx.get(loanRef).toObject(LoanAccount::class.java) ?: error("Loan account not found.")
            require(acc.parsedClosureStatus() == LoanClosureStatus.OPEN) { "Loan is already closed." }
            if (isEarlyRepayment && !acc.allowEarlyRepayment) error("Early repayment is disabled by policy.")
            val outBal = LoanCalculationEngine.parseDecimal(acc.totalOutstanding)
            if (!acc.allowPartialRepayment && amt < outBal && amt < LoanCalculationEngine.parseDecimal(acc.monthlyInstallmentAmount)) {
                error("Partial repayment is disabled by policy.")
            }

            val alloc = LoanCalculationEngine.allocatePayment(acc, currentInstallments, LoanCalculationEngine.formatMoney(amt))
            if (lockRef != null) {
                tx.set(lockRef, mapOf("hospitalId" to hospitalId, "kind" to "REP", "loanId" to loanId, "createdAt" to FieldValue.serverTimestamp()))
            }
            alloc.updatedInstallments.forEach { inst ->
                tx.update(
                    db.document(FirestorePaths.loanInstallmentDoc(hospitalId, loanId, inst.id)),
                    mapOf(
                        "paidPrincipalAmount" to inst.paidPrincipalAmount,
                        "paidInterestAmount" to inst.paidInterestAmount,
                        "paidAmount" to inst.paidAmount,
                        "remainingAmount" to inst.remainingAmount,
                        "status" to inst.status,
                        "recoverySource" to LoanRecoverySource.MANUAL.name,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
            val newManualTotal = LoanCalculationEngine.parseDecimal(acc.totalRepaidManual).add(amt)
            val newAdvCredit = LoanCalculationEngine.parseDecimal(acc.advanceCreditAmount)
                .add(LoanCalculationEngine.parseDecimal(alloc.advanceCreditAdded))
            val closure = when {
                alloc.shouldClose && isEarlyRepayment -> LoanClosureStatus.EARLY_CLOSED
                alloc.shouldClose -> LoanClosureStatus.CLOSED
                else -> LoanClosureStatus.OPEN
            }
            tx.set(
                db.document(FirestorePaths.loanRepaymentDoc(hospitalId, loanId, repId)),
                mapOf(
                    "hospitalId" to hospitalId,
                    "loanId" to loanId,
                    "employeeId" to acc.employeeId,
                    "amount" to LoanCalculationEngine.formatMoney(amt),
                    "principalAllocated" to alloc.principalPaid,
                    "interestAllocated" to alloc.interestPaid,
                    "paymentDateIso" to dateIso.ifBlank { LocalDate.now().toString() },
                    "paymentMethod" to method.name,
                    "transactionReference" to refTrim,
                    "recoverySource" to LoanRecoverySource.MANUAL.name,
                    "remarks" to remarks.trim(),
                    "isEarlyRepayment" to isEarlyRepayment,
                    "recordedByUid" to actorUid,
                    "recordedByLabel" to access.label,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            tx.set(
                db.document(FirestorePaths.loanLedgerDoc(hospitalId, loanId, ledgerId)),
                mapOf(
                    "hospitalId" to hospitalId,
                    "loanId" to loanId,
                    "employeeId" to acc.employeeId,
                    "transactionType" to acc.transactionType,
                    "entryType" to if (isEarlyRepayment) LoanLedgerEntryType.EARLY_REPAYMENT.name else LoanLedgerEntryType.MANUAL_REPAYMENT.name,
                    "amount" to LoanCalculationEngine.formatMoney(amt),
                    "principalDelta" to "-${alloc.principalPaid}",
                    "interestDelta" to "-${alloc.interestPaid}",
                    "balanceAfter" to alloc.newTotalOutstanding,
                    "sourceRef" to refTrim.ifBlank { repId },
                    "entryDateIso" to dateIso.ifBlank { LocalDate.now().toString() },
                    "remarks" to remarks.trim(),
                    "actorUid" to actorUid,
                    "actorLabel" to access.label,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            tx.update(
                loanRef,
                mapOf(
                    "totalRepaidManual" to LoanCalculationEngine.formatMoney(newManualTotal),
                    "advanceCreditAmount" to LoanCalculationEngine.formatMoney(newAdvCredit),
                    "outstandingPrincipal" to alloc.newOutstandingPrincipal,
                    "outstandingInterest" to alloc.newOutstandingInterest,
                    "totalOutstanding" to alloc.newTotalOutstanding,
                    "nextDueDateIso" to alloc.nextDueDateIso,
                    "closureStatus" to closure.name,
                    "closedAtIso" to if (alloc.shouldClose) LocalDate.now().toString() else null,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            acc.copy(
                totalRepaidManual = LoanCalculationEngine.formatMoney(newManualTotal),
                outstandingPrincipal = alloc.newOutstandingPrincipal,
                outstandingInterest = alloc.newOutstandingInterest,
                totalOutstanding = alloc.newTotalOutstanding,
                nextDueDateIso = alloc.nextDueDateIso,
                closureStatus = closure.name,
            )
        }.await()
        writeAudit(
            hospitalId,
            if (updated.parsedClosureStatus() != LoanClosureStatus.OPEN) LoanAuditAction.LOAN_CLOSED else LoanAuditAction.MANUAL_REPAYMENT_RECORDED,
            "loanAccount", loanId, "Manual repayment recorded (status=${updated.closureStatus})", access,
        )
        updated
    }

    override suspend fun postFinalizedPayrollRecoveries(
        hospitalId: String,
        run: PayrollRun,
        records: List<PayrollEmployeeRecord>,
        access: LoanCallerAccess,
    ): Result<Int> = runCatching {
        require(access.isAdmin || access.canRecordRepayments || access.canApprove) { "Not authorized to post payroll recoveries." }
        val status = PayrollWorkflowStatus.fromRaw(run.status)
        require(status == PayrollWorkflowStatus.FINALIZED || status == PayrollWorkflowStatus.PARTIALLY_PAID || status == PayrollWorkflowStatus.PAID) {
            "Recoveries can only be posted from FINALIZED payroll runs (current: ${run.status})."
        }
        val accountsSnap = db.collection(FirestorePaths.loanAccounts(hospitalId)).get().await()
        val openAccounts = accountsSnap.toObjects(LoanAccount::class.java)
            .filter { it.parsedClosureStatus() == LoanClosureStatus.OPEN && it.isDisbursed() && it.monthlyPayrollRecoveryEnabled }
        val actorUid = uid().ifBlank { access.uid }
        var postedCount = 0

        for (empRec in records) {
            if (empRec.onHold) continue
            val empLoans = openAccounts.filter { it.employeeId == empRec.employeeId }
            for (acc in empLoans) {
                val matchingLine = empRec.deductionsBreakdown.firstOrNull { line ->
                    line.componentId == "LOAN_${acc.id}" ||
                        line.sourceRef.startsWith("loan:${acc.id}") ||
                        line.componentName.contains(acc.loanNumber)
                } ?: continue
                val recAmt = LoanCalculationEngine.parseDecimal(matchingLine.amount)
                if (recAmt <= BigDecimal.ZERO) continue

                val instSnap = db.collection(FirestorePaths.loanInstallments(hospitalId, acc.id)).get().await()
                val installments = instSnap.toObjects(LoanInstallment::class.java)
                val targetInst = installments
                    .filter { it.periodCode <= run.periodCode && LoanCalculationEngine.parseDecimal(it.remainingAmount) > BigDecimal.ZERO }
                    .minByOrNull { it.installmentNumber } ?: continue

                val lockKey = LoanCalculationEngine.recoveryLockKey(acc.id, targetInst.id, run.periodCode)
                val lockRef = db.document(FirestorePaths.loanRecoveryLockDoc(hospitalId, lockKey))
                val loanRef = db.document(FirestorePaths.loanAccountDoc(hospitalId, acc.id))

                val didPost = db.runTransaction { tx ->
                    if (tx.get(lockRef).exists()) return@runTransaction false
                    val freshAcc = tx.get(loanRef).toObject(LoanAccount::class.java) ?: return@runTransaction false
                    val outNow = LoanCalculationEngine.parseDecimal(freshAcc.totalOutstanding)
                    val safeAmt = recAmt.min(outNow)
                    if (safeAmt <= BigDecimal.ZERO) return@runTransaction false
                    val alloc = LoanCalculationEngine.allocatePayment(
                        freshAcc, installments, LoanCalculationEngine.formatMoney(safeAmt), targetInst.id,
                    )
                    tx.set(
                        lockRef,
                        mapOf(
                            "hospitalId" to hospitalId,
                            "loanId" to acc.id,
                            "installmentId" to targetInst.id,
                            "periodCode" to run.periodCode,
                            "payrollRunId" to run.id,
                            "amount" to LoanCalculationEngine.formatMoney(safeAmt),
                            "createdAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                    alloc.updatedInstallments.forEach { inst ->
                        tx.update(
                            db.document(FirestorePaths.loanInstallmentDoc(hospitalId, acc.id, inst.id)),
                            mapOf(
                                "paidPrincipalAmount" to inst.paidPrincipalAmount,
                                "paidInterestAmount" to inst.paidInterestAmount,
                                "paidAmount" to inst.paidAmount,
                                "remainingAmount" to inst.remainingAmount,
                                "status" to inst.status,
                                "recoverySource" to LoanRecoverySource.PAYROLL.name,
                                "payrollRunIdRef" to run.id,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    }
                    val newPayTotal = LoanCalculationEngine.parseDecimal(freshAcc.totalRepaidPayroll).add(safeAmt)
                    val repId = IdGenerator.newOperationId("lnpr")
                    val ledId = IdGenerator.newOperationId("lnled")
                    tx.set(
                        db.document(FirestorePaths.loanRepaymentDoc(hospitalId, acc.id, repId)),
                        mapOf(
                            "hospitalId" to hospitalId,
                            "loanId" to acc.id,
                            "employeeId" to acc.employeeId,
                            "amount" to LoanCalculationEngine.formatMoney(safeAmt),
                            "principalAllocated" to alloc.principalPaid,
                            "interestAllocated" to alloc.interestPaid,
                            "paymentDateIso" to LocalDate.now().toString(),
                            "paymentMethod" to LoanPaymentMethod.OTHER.name,
                            "transactionReference" to "PR_${run.id}_${targetInst.id}",
                            "recoverySource" to LoanRecoverySource.PAYROLL.name,
                            "payrollRunId" to run.id,
                            "payrollPeriodCode" to run.periodCode,
                            "installmentId" to targetInst.id,
                            "recordedByUid" to actorUid,
                            "recordedByLabel" to access.label,
                            "createdAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                    tx.set(
                        db.document(FirestorePaths.loanLedgerDoc(hospitalId, acc.id, ledId)),
                        mapOf(
                            "hospitalId" to hospitalId,
                            "loanId" to acc.id,
                            "employeeId" to acc.employeeId,
                            "transactionType" to acc.transactionType,
                            "entryType" to LoanLedgerEntryType.PAYROLL_RECOVERY.name,
                            "amount" to LoanCalculationEngine.formatMoney(safeAmt),
                            "principalDelta" to "-${alloc.principalPaid}",
                            "interestDelta" to "-${alloc.interestPaid}",
                            "balanceAfter" to alloc.newTotalOutstanding,
                            "sourceRef" to "${run.periodCode}/${run.id}",
                            "entryDateIso" to LocalDate.now().toString(),
                            "actorUid" to actorUid,
                            "actorLabel" to access.label,
                            "createdAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                    tx.update(
                        loanRef,
                        mapOf(
                            "totalRepaidPayroll" to LoanCalculationEngine.formatMoney(newPayTotal),
                            "outstandingPrincipal" to alloc.newOutstandingPrincipal,
                            "outstandingInterest" to alloc.newOutstandingInterest,
                            "totalOutstanding" to alloc.newTotalOutstanding,
                            "nextDueDateIso" to alloc.nextDueDateIso,
                            "closureStatus" to if (alloc.shouldClose) LoanClosureStatus.CLOSED.name else LoanClosureStatus.OPEN.name,
                            "closedAtIso" to if (alloc.shouldClose) LocalDate.now().toString() else null,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                    true
                }.await()
                if (didPost) postedCount++
            }
        }
        if (postedCount > 0) {
            writeAudit(hospitalId, LoanAuditAction.PAYROLL_RECOVERY_POSTED, "payrollRun", run.id, "Posted $postedCount recovery entries (${run.periodCode})", access)
        }
        postedCount
    }

    private suspend fun writeHistory(
        docPath: String,
        hospitalId: String,
        entityId: String,
        action: String,
        fromStatus: String,
        toStatus: String,
        remarks: String,
        actorUid: String,
        actorRole: String,
        actorLabel: String,
    ) {
        runCatching {
            db.document(docPath).set(
                mapOf(
                    "hospitalId" to hospitalId,
                    "entityId" to entityId,
                    "action" to action,
                    "fromStatus" to fromStatus,
                    "toStatus" to toStatus,
                    "remarks" to remarks,
                    "actorUid" to actorUid,
                    "actorRole" to actorRole,
                    "actorLabel" to actorLabel,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        }
    }

    private suspend fun writeAudit(
        hospitalId: String,
        action: LoanAuditAction,
        entityType: String,
        entityId: String,
        summary: String,
        access: LoanCallerAccess,
    ) {
        runCatching {
            val id = IdGenerator.newOperationId("lnaud")
            db.document(FirestorePaths.loanAuditDoc(hospitalId, id)).set(
                mapOf(
                    "hospitalId" to hospitalId,
                    "actorUid" to uid().ifBlank { access.uid },
                    "actorRole" to if (access.isAdmin) "HOSPITAL_ADMIN" else "HR_OR_EMP",
                    "actorLabel" to access.label,
                    "action" to action.name,
                    "entityType" to entityType,
                    "entityId" to entityId,
                    "summary" to summary,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
        }
    }
}
