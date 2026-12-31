package com.example.presentation.loans

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.domain.usecase.LoanCalculationEngine
import com.example.models.Department
import com.example.models.Designation
import com.example.models.Employee
import com.example.models.LoanAccount
import com.example.models.LoanAccountingSummary
import com.example.models.LoanAdminTab
import com.example.models.LoanApplication
import com.example.models.LoanApplicationFormInput
import com.example.models.LoanAuditEntry
import com.example.models.LoanCalculationSummary
import com.example.models.LoanDisbursementRecord
import com.example.models.LoanEligibilityResult
import com.example.models.LoanEmployeeTab
import com.example.models.LoanInstallment
import com.example.models.LoanLedgerEntry
import com.example.models.LoanPaymentMethod
import com.example.models.LoanPolicy
import com.example.models.LoanPolicyFormInput
import com.example.models.LoanRepaymentRecord
import com.example.models.LoanTransactionType
import com.example.models.PayrollEmployeeRecord
import com.example.models.PayrollRun
import com.example.models.SalaryStructure
import com.example.repositories.EmployeeManagementRepository
import com.example.repositories.LoanCallerAccess
import com.example.repositories.LoanManagementRepository
import com.example.repositories.OrganizationRepository
import com.example.repositories.PayrollManagementRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

data class LoanUiState(
    val isLoading: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val access: LoanCallerAccess = LoanCallerAccess(),
    val isEmployeeMode: Boolean = false,
    val adminTab: LoanAdminTab = LoanAdminTab.DASHBOARD,
    val employeeTab: LoanEmployeeTab = LoanEmployeeTab.APPLY,
    val typeFilter: LoanTransactionType? = null,
    val policies: List<LoanPolicy> = emptyList(),
    val applications: List<LoanApplication> = emptyList(),
    val accounts: List<LoanAccount> = emptyList(),
    val selectedLoanId: String = "",
    val selectedInstallments: List<LoanInstallment> = emptyList(),
    val selectedDisbursements: List<LoanDisbursementRecord> = emptyList(),
    val selectedRepayments: List<LoanRepaymentRecord> = emptyList(),
    val selectedLedger: List<LoanLedgerEntry> = emptyList(),
    val audit: List<LoanAuditEntry> = emptyList(),
    val employees: List<Employee> = emptyList(),
    val selfEmployee: Employee? = null,
    val salaryStructures: List<SalaryStructure> = emptyList(),
    val payrollRuns: List<PayrollRun> = emptyList(),
    val selectedRunRecords: List<PayrollEmployeeRecord> = emptyList(),
    val departments: List<Department> = emptyList(),
    val designations: List<Designation> = emptyList(),
    val accounting: LoanAccountingSummary = LoanAccountingSummary(),
    val policyForm: LoanPolicyFormInput = LoanPolicyFormInput(effectiveFromIso = LocalDate.now().toString()),
    val applicationForm: LoanApplicationFormInput = LoanApplicationFormInput(
        preferredFirstRecoveryMonth = YearMonth.now().plusMonths(1).toString(),
    ),
    val previewCalc: LoanCalculationSummary? = null,
    val previewEligibility: LoanEligibilityResult? = null,
    val canViewGrossSalary: Boolean = false,
)

class LoanViewModel(
    private val hospitalId: String,
    private val currentUserId: String,
    callerAccess: LoanCallerAccess,
    private val isEmployeeMode: Boolean,
    private val loanRepo: LoanManagementRepository,
    private val empRepo: EmployeeManagementRepository,
    private val orgRepo: OrganizationRepository,
    private val payrollRepo: PayrollManagementRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(LoanUiState(access = callerAccess, isEmployeeMode = isEmployeeMode))
    val state: StateFlow<LoanUiState> = _state.asStateFlow()

    init {
        startObservers()
    }

    private fun startObservers() {
        viewModelScope.launch {
            loanRepo.observePolicies(hospitalId).collect { list ->
                _state.update { it.copy(policies = list) }
                recomputeEmployeePreview()
            }
        }
        viewModelScope.launch { orgRepo.observeDepartments(hospitalId).collect { d -> _state.update { it.copy(departments = d) } } }
        viewModelScope.launch { orgRepo.observeDesignations(hospitalId).collect { d -> _state.update { it.copy(designations = d) } } }
        viewModelScope.launch {
            val structFlow = if (isEmployeeMode) {
                payrollRepo.observeMyStructures(hospitalId, currentUserId)
            } else {
                payrollRepo.observeStructures(hospitalId)
            }
            structFlow.collect { s ->
                _state.update { it.copy(salaryStructures = s) }
                recomputeEmployeePreview()
            }
        }

        if (isEmployeeMode) {
            viewModelScope.launch {
                empRepo.observeEmployees(hospitalId).collect { emps ->
                    val me = emps.firstOrNull { it.userId == currentUserId }
                    _state.update { it.copy(selfEmployee = me, employees = listOfNotNull(me)) }
                    recomputeEmployeePreview()
                }
            }
            viewModelScope.launch {
                loanRepo.observeMyApplications(hospitalId, currentUserId).collect { apps ->
                    _state.update { s ->
                        s.copy(
                            applications = apps,
                            accounting = LoanCalculationEngine.computeAccountingSummary(s.accounts, apps),
                        )
                    }
                    recomputeEmployeePreview()
                }
            }
            viewModelScope.launch {
                loanRepo.observeMyAccounts(hospitalId, currentUserId).collect { accs ->
                    _state.update { s ->
                        s.copy(
                            accounts = accs,
                            accounting = LoanCalculationEngine.computeAccountingSummary(accs, s.applications),
                        )
                    }
                    recomputeEmployeePreview()
                }
            }
        } else {
            viewModelScope.launch { empRepo.observeEmployees(hospitalId).collect { e -> _state.update { it.copy(employees = e) } } }
            viewModelScope.launch {
                loanRepo.observeAllApplications(hospitalId).collect { apps ->
                    _state.update { s ->
                        s.copy(
                            applications = apps,
                            accounting = LoanCalculationEngine.computeAccountingSummary(s.accounts, apps),
                        )
                    }
                }
            }
            viewModelScope.launch {
                loanRepo.observeAllAccounts(hospitalId).collect { accs ->
                    _state.update { s ->
                        s.copy(
                            accounts = accs,
                            accounting = LoanCalculationEngine.computeAccountingSummary(accs, s.applications),
                        )
                    }
                }
            }
            viewModelScope.launch { loanRepo.observeAudit(hospitalId).collect { a -> _state.update { it.copy(audit = a) } } }
            viewModelScope.launch { payrollRepo.observeRuns(hospitalId).collect { r -> _state.update { it.copy(payrollRuns = r) } } }
        }
    }

    fun selectAdminTab(tab: LoanAdminTab) = _state.update { it.copy(adminTab = tab, error = null, message = null) }
    fun selectEmployeeTab(tab: LoanEmployeeTab) = _state.update { it.copy(employeeTab = tab, error = null, message = null) }
    fun updateTypeFilter(t: LoanTransactionType?) = _state.update { it.copy(typeFilter = t) }
    fun clearMessages() = _state.update { it.copy(message = null, error = null) }
    fun updatePolicyForm(f: LoanPolicyFormInput) = _state.update { it.copy(policyForm = f) }

    fun updateApplicationForm(f: LoanApplicationFormInput) {
        _state.update { it.copy(applicationForm = f) }
        recomputeEmployeePreview()
    }

    fun openLoanDetail(loanId: String) {
        _state.update { it.copy(selectedLoanId = loanId) }
        viewModelScope.launch { loanRepo.observeInstallments(hospitalId, loanId).collect { l -> _state.update { it.copy(selectedInstallments = l) } } }
        viewModelScope.launch { loanRepo.observeDisbursements(hospitalId, loanId).collect { l -> _state.update { it.copy(selectedDisbursements = l) } } }
        viewModelScope.launch { loanRepo.observeRepayments(hospitalId, loanId).collect { l -> _state.update { it.copy(selectedRepayments = l) } } }
        viewModelScope.launch { loanRepo.observeLedger(hospitalId, loanId).collect { l -> _state.update { it.copy(selectedLedger = l) } } }
    }

    fun closeLoanDetail() = _state.update {
        it.copy(
            selectedLoanId = "",
            selectedInstallments = emptyList(),
            selectedDisbursements = emptyList(),
            selectedRepayments = emptyList(),
            selectedLedger = emptyList(),
        )
    }

    private fun currentSalaryForEmployee(emp: Employee?): SalaryStructure? {
        if (emp == null) return null
        return _state.value.salaryStructures.firstOrNull { it.employeeId == emp.id && it.status == "ACTIVE" }
    }

    private fun recomputeEmployeePreview() {
        val s = _state.value
        val emp = s.selfEmployee ?: return
        val form = s.applicationForm
        val policy = s.policies.firstOrNull {
            it.id == form.policyId && it.transactionType == form.transactionType.name
        } ?: s.policies.firstOrNull {
            it.active && it.enabled && it.transactionType == form.transactionType.name
        }
        val sal = currentSalaryForEmployee(emp)
        val basicStr = sal?.basicSalary ?: "0.00"
        val instCount = form.preferredInstallmentsText.toIntOrNull() ?: 1
        if (policy == null) {
            _state.update { it.copy(previewCalc = null, previewEligibility = null) }
            return
        }
        val elig = LoanCalculationEngine.evaluateEligibility(
            employee = emp,
            policy = policy,
            requestedAmountRaw = form.requestedAmountText,
            requestedInstallments = instCount,
            basicSalaryRaw = basicStr,
            existingAccounts = s.accounts,
            existingApplications = s.applications,
        )
        val amt = LoanCalculationEngine.parseDecimal(form.requestedAmountText)
        val calc = if (amt > java.math.BigDecimal.ZERO && instCount >= 1) {
            val fm = LoanCalculationEngine.parsePeriodMonth(form.preferredFirstRecoveryMonth) ?: YearMonth.now().plusMonths(1)
            runCatching {
                LoanCalculationEngine.calculateLoanAndSchedule(
                    principalRaw = form.requestedAmountText,
                    installments = instCount,
                    interestEnabled = policy.interestEnabled,
                    interestMethod = policy.parsedInterestMethod(),
                    annualRateRaw = policy.annualInterestRate,
                    processingFeeRaw = policy.processingFeeAmount,
                    roundingMode = policy.parsedRoundingMode(),
                    firstRecoveryMonth = fm,
                    dueDayOfMonth = policy.defaultDueDayOfMonth,
                    employeeId = emp.id,
                    employeeUserId = emp.userId,
                    transactionType = policy.parsedType(),
                )
            }.getOrNull()
        } else null
        _state.update { it.copy(previewEligibility = elig, previewCalc = calc) }
    }

    fun savePolicy() = runAction("Loan/Advance policy saved.") {
        val f = _state.value.policyForm
        val existing = f.editingId?.let { id -> _state.value.policies.firstOrNull { it.id == id } }
        val policy = LoanPolicy(
            id = f.editingId.orEmpty(),
            hospitalId = hospitalId,
            policyCode = f.policyCode,
            policyName = f.policyName,
            transactionType = f.transactionType.name,
            version = existing?.version ?: 0,
            enabled = f.enabled,
            minEmploymentMonths = f.minEmploymentMonthsText.toIntOrNull()?.coerceAtLeast(0) ?: 0,
            minSalaryAmount = f.minSalaryText.ifBlank { "0.00" },
            maxLoanAmount = f.maxLoanAmountText.ifBlank { "0.00" },
            maxLoanToSalaryRatio = f.maxRatioText.ifBlank { "0.00" },
            minInstallments = f.minInstallmentsText.toIntOrNull()?.coerceAtLeast(1) ?: 1,
            maxInstallments = f.maxInstallmentsText.toIntOrNull()?.coerceAtLeast(1) ?: 1,
            interestEnabled = f.interestEnabled,
            interestMethod = f.interestMethod.name,
            annualInterestRate = f.annualInterestRateText.ifBlank { "0.00" },
            processingFeeAmount = f.processingFeeText.ifBlank { "0.00" },
            earlyRepaymentAllowed = f.earlyRepaymentAllowed,
            partialRepaymentAllowed = f.partialRepaymentAllowed,
            allowPartialDisbursement = f.allowPartialDisbursement,
            allowDuplicateActiveApplications = f.allowDuplicateActive,
            allowAdvanceCredit = f.allowAdvanceCredit,
            monthlyPayrollRecoveryEnabled = f.monthlyPayrollRecoveryEnabled,
            maxMonthlyRecoveryAmount = f.maxMonthlyRecoveryText.ifBlank { "0.00" },
            repaymentPriority = f.repaymentPriority.name,
            roundingMode = f.roundingMode.name,
            defaultDueDayOfMonth = f.defaultDueDayText.toIntOrNull()?.coerceIn(1, 31) ?: 1,
            approvalMode = f.approvalMode.name,
            effectiveFromIso = f.effectiveFromIso,
            effectiveToIso = f.effectiveToIso,
            active = f.enabled,
        )
        loanRepo.savePolicy(hospitalId, policy, _state.value.access).getOrThrow()
        _state.update { it.copy(policyForm = LoanPolicyFormInput(effectiveFromIso = LocalDate.now().toString())) }
    }

    fun togglePolicyActive(policy: LoanPolicy) = runAction("Policy status updated.") {
        loanRepo.setPolicyActive(hospitalId, policy.id, !policy.active, _state.value.access).getOrThrow()
    }

    fun submitEmployeeApplication(asDraft: Boolean) = runAction(
        if (asDraft) "Draft saved." else "Application submitted (awaiting approval)."
    ) {
        val s = _state.value
        val emp = s.selfEmployee ?: error("Active employee profile not found.")
        val f = s.applicationForm
        val policy = s.policies.firstOrNull {
            it.id == f.policyId && it.transactionType == f.transactionType.name
        } ?: s.policies.firstOrNull {
            it.active && it.enabled && it.transactionType == f.transactionType.name
        } ?: error("No active ${f.transactionType.label} policy configured by Hospital Admin.")
        val sal = currentSalaryForEmployee(emp)
        val basicStr = sal?.basicSalary ?: "0.00"
        val grossStr = if (s.canViewGrossSalary) sal?.grossSalary ?: "0.00" else "0.00"
        val instCount = f.preferredInstallmentsText.toIntOrNull() ?: 1
        val elig = LoanCalculationEngine.evaluateEligibility(
            emp, policy, f.requestedAmountText, instCount, basicStr, s.accounts, s.applications,
        )
        if (!asDraft) require(elig.eligible) { elig.reasons.joinToString("\n") }
        val fm = LoanCalculationEngine.parsePeriodMonth(f.preferredFirstRecoveryMonth) ?: YearMonth.now().plusMonths(1)
        val calc = LoanCalculationEngine.calculateLoanAndSchedule(
            principalRaw = f.requestedAmountText,
            installments = instCount,
            interestEnabled = policy.interestEnabled,
            interestMethod = policy.parsedInterestMethod(),
            annualRateRaw = policy.annualInterestRate,
            processingFeeRaw = policy.processingFeeAmount,
            roundingMode = policy.parsedRoundingMode(),
            firstRecoveryMonth = fm,
            dueDayOfMonth = policy.defaultDueDayOfMonth,
        )
        val app = LoanApplication(
            hospitalId = hospitalId,
            employeeId = emp.id,
            employeeUserId = emp.userId,
            employeeCode = emp.employeeCode,
            employeeName = emp.fullName,
            departmentId = emp.departmentId,
            designationId = emp.designationId,
            employmentType = emp.employmentType.orEmpty(),
            transactionType = f.transactionType.name,
            policyId = policy.id,
            policyName = policy.policyName,
            policyVersion = policy.version,
            policySnapshot = LoanCalculationEngine.buildPolicySnapshot(policy),
            purpose = f.purpose,
            requestedAmount = calc.principal,
            preferredInstallments = instCount,
            preferredFirstRecoveryMonth = fm.toString(),
            requestedDateIso = LocalDate.now().toString(),
            supportingDocTitle = f.supportingDocTitle.takeIf { it.isNotBlank() },
            supportingDocRef = f.supportingDocRef.takeIf { it.isNotBlank() },
            remarks = f.remarks,
            approvalModeSnapshot = policy.approvalMode,
            estimatedInstallment = calc.installmentAmount,
            estimatedTotalInterest = calc.interestAmount,
            estimatedProcessingFee = calc.processingFee,
            estimatedTotalPayable = calc.totalPayable,
            basicSalarySnapshot = basicStr,
            grossSalarySnapshot = grossStr,
            existingOutstandingSnapshot = elig.existingOutstanding,
            eligibleAmountSnapshot = elig.eligibleMaxAmount,
        )
        loanRepo.submitApplication(hospitalId, app, asDraft).getOrThrow()
        _state.update {
            it.copy(
                applicationForm = LoanApplicationFormInput(
                    transactionType = f.transactionType,
                    preferredFirstRecoveryMonth = YearMonth.now().plusMonths(1).toString(),
                ),
            )
        }
    }

    fun withdrawApplication(appId: String) = runAction("Application withdrawn.") {
        loanRepo.withdrawApplication(hospitalId, appId, "Withdrawn by employee", _state.value.access.label).getOrThrow()
    }

    fun hrVerify(appId: String, remarks: String) = runAction("HR verification recorded.") {
        loanRepo.hrVerifyApplication(hospitalId, appId, remarks, _state.value.access).getOrThrow()
    }

    fun approve(app: LoanApplication, remarks: String) = runAction("Request approved & schedule generated.") {
        val s = _state.value
        val emp = s.employees.firstOrNull { it.id == app.employeeId } ?: error("Employee record not found.")
        val policy = s.policies.firstOrNull { it.id == app.policyId } ?: error("Referenced policy not found.")
        val basicStr = currentSalaryForEmployee(emp)?.basicSalary ?: app.basicSalarySnapshot
        loanRepo.approveApplication(hospitalId, app.id, emp, policy, basicStr, s.accounts, remarks, s.access).getOrThrow()
    }

    fun reject(appId: String, reason: String) = runAction("Request rejected.") {
        loanRepo.rejectApplication(hospitalId, appId, reason, _state.value.access).getOrThrow()
    }

    fun recordDisbursement(
        loanId: String,
        amountRaw: String,
        dateIso: String,
        method: LoanPaymentMethod,
        reference: String,
        remarks: String,
    ) = runAction("Disbursement recorded (manual confirmation; auto bank transfer NOT_CONFIGURED).") {
        loanRepo.recordDisbursement(hospitalId, loanId, amountRaw, dateIso, method, reference, remarks, _state.value.access).getOrThrow()
    }

    fun recordManualRepayment(
        loanId: String,
        amountRaw: String,
        dateIso: String,
        method: LoanPaymentMethod,
        reference: String,
        remarks: String,
        isEarly: Boolean,
    ) = runAction("Repayment recorded & ledger updated.") {
        loanRepo.recordManualRepayment(hospitalId, loanId, amountRaw, dateIso, method, reference, remarks, isEarly, _state.value.access).getOrThrow()
    }

    fun postPayrollRecoveries(run: PayrollRun) = runAction("Finalized payroll recoveries posted idempotently.") {
        val recs = payrollRepo.observeRunEmployees(hospitalId, run.id).first()
        val posted = loanRepo.postFinalizedPayrollRecoveries(hospitalId, run, recs, _state.value.access).getOrThrow()
        _state.update { it.copy(message = "Posted $posted payroll recovery entry(ies) for ${run.periodCode}.") }
    }

    private fun runAction(successMessage: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null, message = null) }
            try {
                block()
                _state.update { it.copy(isLoading = false, message = it.message ?: successMessage) }
            } catch (t: Throwable) {
                _state.update { it.copy(isLoading = false, error = t.message ?: "Operation failed.") }
            }
        }
    }
}

class LoanViewModelFactory(
    private val hospitalId: String,
    private val currentUserId: String,
    private val callerAccess: LoanCallerAccess,
    private val isEmployeeMode: Boolean,
    private val loanRepo: LoanManagementRepository,
    private val empRepo: EmployeeManagementRepository,
    private val orgRepo: OrganizationRepository,
    private val payrollRepo: PayrollManagementRepository,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = LoanViewModel(
        hospitalId, currentUserId, callerAccess, isEmployeeMode, loanRepo, empRepo, orgRepo, payrollRepo,
    ) as T
}
