package com.example.presentation.payroll

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.domain.usecase.CalendarOffPolicy
import com.example.domain.usecase.SalaryCalculationEngine
import com.example.models.AttendanceCorrectionRequest
import com.example.models.Department
import com.example.models.Employee
import com.example.models.GpsAttendanceRecord
import com.example.models.HolidayRecord
import com.example.models.LeaveApplication
import com.example.models.OutdoorDutyRequest
import com.example.models.OvertimeApplication
import com.example.models.PayrollAdminTab
import com.example.models.PayrollAdjustmentRef
import com.example.models.PayrollAuditEntry
import com.example.models.PayrollEmployeeRecord
import com.example.models.PayrollEmployeeTab
import com.example.models.PayrollHospitalConfig
import com.example.models.PayrollKpiMetrics
import com.example.models.PayrollPeriod
import com.example.models.PayrollPeriodFormInput
import com.example.models.PayrollPeriodStatus
import com.example.models.PayrollPolicyFormInput
import com.example.models.PayrollReportRow
import com.example.models.PayrollReportType
import com.example.models.PayrollRun
import com.example.models.PayrollRunHistoryEntry
import com.example.models.PayrollWorkflowStatus
import com.example.models.RotationPattern
import com.example.models.SalaryComponent
import com.example.models.SalaryComponentFormInput
import com.example.models.SalaryHoldRecord
import com.example.models.SalaryStructure
import com.example.models.SalaryStructureFormInput
import com.example.models.SalaryStructureHistoryEntry
import com.example.models.WeeklyOffException
import com.example.models.WeeklyOffPolicy
import com.example.repositories.AttendanceCorrectionRepository
import com.example.repositories.AttendanceRepository
import com.example.repositories.CalendarOffRepository
import com.example.repositories.EmployeeManagementRepository
import com.example.repositories.LeaveManagementRepository
import com.example.repositories.OrganizationRepository
import com.example.repositories.OutdoorDutyManagementRepository
import com.example.repositories.OvertimeManagementRepository
import com.example.repositories.PayrollCallerAccess
import com.example.repositories.PayrollManagementRepository
import com.example.utils.IdGenerator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate

sealed interface PayrollScreen {
    data object None : PayrollScreen
    data object AdminWorkspace : PayrollScreen
    data object EmployeeWorkspace : PayrollScreen
}

data class PayrollUiState(
    val screen: PayrollScreen = PayrollScreen.None,
    val adminTab: PayrollAdminTab = PayrollAdminTab.DASHBOARD,
    val employeeTab: PayrollEmployeeTab = PayrollEmployeeTab.SUMMARY,
    val access: PayrollCallerAccess = PayrollCallerAccess(),
    val isBusy: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    // Config & Masters
    val policy: PayrollHospitalConfig? = null,
    val policyForm: PayrollPolicyFormInput = PayrollPolicyFormInput(),
    val components: List<SalaryComponent> = emptyList(),
    val componentForm: SalaryComponentFormInput = SalaryComponentFormInput(),
    val structures: List<SalaryStructure> = emptyList(),
    val myStructures: List<SalaryStructure> = emptyList(),
    val structureHistory: List<SalaryStructureHistoryEntry> = emptyList(),
    val structureForm: SalaryStructureFormInput = SalaryStructureFormInput(),
    val periods: List<PayrollPeriod> = emptyList(),
    val periodForm: PayrollPeriodFormInput = PayrollPeriodFormInput(),
    val selectedPeriodId: String? = null,
    // Runs & Records
    val runs: List<PayrollRun> = emptyList(),
    val selectedRunId: String? = null,
    val selectedRunEmployees: List<PayrollEmployeeRecord> = emptyList(),
    val selectedRunHistory: List<PayrollRunHistoryEntry> = emptyList(),
    val myPayrollRecords: List<PayrollEmployeeRecord> = emptyList(),
    val holds: List<SalaryHoldRecord> = emptyList(),
    val audit: List<PayrollAuditEntry> = emptyList(),
    // Filters & Preview
    val searchQuery: String = "",
    val departmentFilterId: String? = null,
    val statusFilter: PayrollWorkflowStatus? = null,
    val previewRecords: List<PayrollEmployeeRecord> = emptyList(),
    val previewFailed: List<String> = emptyList(),
    val previewWarnings: List<String> = emptyList(),
    val showPreviewDialog: Boolean = false,
    // Reference data from Phases 7–20
    val departments: List<Department> = emptyList(),
    val employees: List<Employee> = emptyList(),
    val attendanceRecords: List<GpsAttendanceRecord> = emptyList(),
    val correctionRequests: List<AttendanceCorrectionRequest> = emptyList(),
    val adjustmentRefs: List<PayrollAdjustmentRef> = emptyList(),
    val leaveApplications: List<LeaveApplication> = emptyList(),
    val overtimeApplications: List<OvertimeApplication> = emptyList(),
    val outdoorDutyRequests: List<OutdoorDutyRequest> = emptyList(),
    val holidays: List<HolidayRecord> = emptyList(),
    val weeklyOffPolicies: List<WeeklyOffPolicy> = emptyList(),
    val rotationPatterns: List<RotationPattern> = emptyList(),
    val weeklyOffExceptions: List<WeeklyOffException> = emptyList(),
    // Reports & CSV
    val reportType: PayrollReportType = PayrollReportType.EMPLOYEE_WISE_SALARY,
    val csvPreview: String? = null,
    val kpis: PayrollKpiMetrics = PayrollKpiMetrics(),
) {
    val departmentNameMap: Map<String, String>
        get() = departments.associate { it.id to it.name }

    val selectedPeriod: PayrollPeriod?
        get() = periods.firstOrNull { it.id == selectedPeriodId } ?: periods.firstOrNull()

    val selectedRun: PayrollRun?
        get() = runs.firstOrNull { it.id == selectedRunId } ?: runs.firstOrNull()

    val filteredRunEmployees: List<PayrollEmployeeRecord>
        get() = selectedRunEmployees.filter { r ->
            val q = searchQuery.trim().lowercase()
            val matchQ = q.isEmpty() || r.employeeName.lowercase().contains(q) || r.employeeCode.lowercase().contains(q)
            val matchDept = departmentFilterId.isNullOrBlank() || r.departmentId == departmentFilterId
            val matchStatus = statusFilter == null || r.parsedPaymentStatus() == statusFilter || r.parsedApprovalStatus() == statusFilter
            matchQ && matchDept && matchStatus
        }

    val reportRows: List<PayrollReportRow>
        get() = SalaryCalculationEngine.buildReport(reportType, runs, selectedRunEmployees, holds, departmentNameMap)
}

class PayrollViewModel(
    private val hospitalId: String,
    private val userId: String,
    private val actorLabel: String,
    private val isEmployeeMode: Boolean,
    private val payrollRepo: PayrollManagementRepository,
    private val orgRepo: OrganizationRepository,
    private val employeeRepo: EmployeeManagementRepository,
    private val attendanceRepo: AttendanceRepository,
    private val correctionRepo: AttendanceCorrectionRepository,
    private val leaveRepo: LeaveManagementRepository,
    private val overtimeRepo: OvertimeManagementRepository,
    private val outdoorDutyRepo: OutdoorDutyManagementRepository,
    private val calendarRepo: CalendarOffRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(PayrollUiState())
    val state: StateFlow<PayrollUiState> = _state.asStateFlow()
    private var started = false

    fun openAdminWorkspace() {
        _state.update { it.copy(screen = PayrollScreen.AdminWorkspace, error = null, message = null) }
        ensureObserving()
    }

    fun openEmployeeWorkspace() {
        _state.update { it.copy(screen = PayrollScreen.EmployeeWorkspace, error = null, message = null) }
        ensureObserving()
    }

    fun closeWorkspace() {
        _state.update { it.copy(screen = PayrollScreen.None, csvPreview = null, showPreviewDialog = false) }
    }

    private fun ensureObserving() {
        if (started || hospitalId.isBlank()) return
        started = true
        viewModelScope.launch {
            val access = payrollRepo.fetchCallerAccess(hospitalId).getOrNull() ?: PayrollCallerAccess(uid = userId)
            _state.update { it.copy(access = access) }
        }
        viewModelScope.launch {
            payrollRepo.observePolicy(hospitalId).collect { pol ->
                _state.update { s ->
                    s.copy(
                        policy = pol,
                        policyForm = if (pol != null) PayrollPolicyFormInput(
                            policyName = pol.policyName,
                            approvalMode = pol.parsedApprovalMode(),
                            roundingMode = pol.parsedRoundingMode(),
                            requireSeparationOfDuties = pol.requireSeparationOfDuties,
                            allowNegativeNet = pol.allowNegativeNet,
                            applyProRataForJoinExit = pol.applyProRataForJoinExit,
                            deductUnpaidLeave = pol.deductUnpaidLeave,
                            includeApprovedOt = pol.includeApprovedOt,
                            deductAbsentDays = pol.deductAbsentDays,
                            halfDayFactorText = pol.halfDayFactor,
                            workingDaysBasisText = pol.workingDaysBasis.toString(),
                            outdoorDutyEligibility = pol.parsedOdEligibility(),
                            otCrossPeriodPolicy = pol.parsedOtCrossPolicy(),
                        ) else s.policyForm,
                    )
                }
            }
        }
        if (isEmployeeMode) {
            viewModelScope.launch {
                payrollRepo.observeMyStructures(hospitalId, userId).collect { list ->
                    _state.update { it.copy(myStructures = list) }
                }
            }
            viewModelScope.launch {
                payrollRepo.observeRuns(hospitalId).collect { runs ->
                    val runIds = runs.map { it.id }
                    _state.update { it.copy(runs = runs) }
                    if (runIds.isNotEmpty()) {
                        payrollRepo.observeMyPayrollRecords(hospitalId, userId, runIds).collect { recs ->
                            _state.update { it.copy(myPayrollRecords = recs) }
                        }
                    }
                }
            }
            return
        }
        viewModelScope.launch { payrollRepo.observeComponents(hospitalId).collect { c -> _state.update { it.copy(components = c) } } }
        viewModelScope.launch { payrollRepo.observeStructures(hospitalId).collect { s -> _state.update { it.copy(structures = s) } } }
        viewModelScope.launch { payrollRepo.observeStructureHistory(hospitalId).collect { h -> _state.update { it.copy(structureHistory = h) } } }
        viewModelScope.launch {
            payrollRepo.observePeriods(hospitalId).collect { periods ->
                _state.update { s ->
                    val sel = s.selectedPeriodId ?: periods.firstOrNull()?.id
                    s.copy(periods = periods, selectedPeriodId = sel)
                }
            }
        }
        viewModelScope.launch {
            payrollRepo.observeRuns(hospitalId).collect { runs ->
                _state.update { s ->
                    val sel = s.selectedRunId ?: runs.firstOrNull()?.id
                    val kpis = SalaryCalculationEngine.computeKpis(s.employees.count { it.isRecordActive() }, runs, s.selectedRunEmployees)
                    s.copy(runs = runs, selectedRunId = sel, kpis = kpis)
                }
                runs.firstOrNull()?.id?.let { rid ->
                    if (_state.value.selectedRunId == rid) observeRunDetails(rid)
                }
            }
        }
        viewModelScope.launch { payrollRepo.observeHolds(hospitalId).collect { h -> _state.update { it.copy(holds = h) } } }
        viewModelScope.launch { payrollRepo.observeAudit(hospitalId).collect { a -> _state.update { it.copy(audit = a) } } }
        viewModelScope.launch { orgRepo.observeDepartments(hospitalId).collect { d -> _state.update { it.copy(departments = d) } } }
        viewModelScope.launch {
            employeeRepo.observeEmployees(hospitalId).collect { emps ->
                _state.update { s ->
                    s.copy(
                        employees = emps,
                        kpis = SalaryCalculationEngine.computeKpis(emps.count { it.isRecordActive() }, s.runs, s.selectedRunEmployees),
                    )
                }
            }
        }
        viewModelScope.launch { attendanceRepo.observeHospitalAttendance(hospitalId).collect { a -> _state.update { it.copy(attendanceRecords = a) } } }
        viewModelScope.launch { correctionRepo.observeAllRequests(hospitalId).collect { c -> _state.update { it.copy(correctionRequests = c) } } }
        viewModelScope.launch { correctionRepo.observePayrollAdjustmentRefs(hospitalId).collect { r -> _state.update { it.copy(adjustmentRefs = r) } } }
        viewModelScope.launch { leaveRepo.observeAllRequests(hospitalId).collect { l -> _state.update { it.copy(leaveApplications = l) } } }
        viewModelScope.launch { overtimeRepo.observeAllRequests(hospitalId).collect { o -> _state.update { it.copy(overtimeApplications = o) } } }
        viewModelScope.launch { outdoorDutyRepo.observeAllRequests(hospitalId).collect { od -> _state.update { it.copy(outdoorDutyRequests = od) } } }
        viewModelScope.launch { calendarRepo.observeHolidays(hospitalId).collect { h -> _state.update { it.copy(holidays = h) } } }
        viewModelScope.launch { calendarRepo.observeWeeklyOffPolicies(hospitalId).collect { w -> _state.update { it.copy(weeklyOffPolicies = w) } } }
        viewModelScope.launch { calendarRepo.observeRotationPatterns(hospitalId).collect { r -> _state.update { it.copy(rotationPatterns = r) } } }
        viewModelScope.launch { calendarRepo.observeExceptions(hospitalId).collect { e -> _state.update { it.copy(weeklyOffExceptions = e) } } }
    }

    private fun observeRunDetails(runId: String) {
        viewModelScope.launch {
            payrollRepo.observeRunEmployees(hospitalId, runId).collect { recs ->
                _state.update { s ->
                    s.copy(
                        selectedRunEmployees = recs,
                        kpis = SalaryCalculationEngine.computeKpis(s.employees.count { it.isRecordActive() }, s.runs, recs),
                    )
                }
            }
        }
        viewModelScope.launch {
            payrollRepo.observeRunHistory(hospitalId, runId).collect { h ->
                _state.update { it.copy(selectedRunHistory = h) }
            }
        }
    }

    fun selectAdminTab(tab: PayrollAdminTab) = _state.update { it.copy(adminTab = tab, error = null, message = null) }
    fun selectEmployeeTab(tab: PayrollEmployeeTab) = _state.update { it.copy(employeeTab = tab) }
    fun selectPeriod(periodId: String) = _state.update { it.copy(selectedPeriodId = periodId) }
    fun selectRun(runId: String) {
        _state.update { it.copy(selectedRunId = runId) }
        observeRunDetails(runId)
    }
    fun updateSearch(q: String) = _state.update { it.copy(searchQuery = q) }
    fun updateDepartmentFilter(deptId: String?) = _state.update { it.copy(departmentFilterId = deptId) }
    fun updateStatusFilter(status: PayrollWorkflowStatus?) = _state.update { it.copy(statusFilter = status) }
    fun updatePolicyForm(f: PayrollPolicyFormInput) = _state.update { it.copy(policyForm = f) }
    fun updateComponentForm(f: SalaryComponentFormInput) = _state.update { it.copy(componentForm = f) }
    fun updateStructureForm(f: SalaryStructureFormInput) = _state.update { it.copy(structureForm = f) }
    fun updatePeriodForm(f: PayrollPeriodFormInput) = _state.update { it.copy(periodForm = f) }
    fun selectReportType(t: PayrollReportType) = _state.update { it.copy(reportType = t) }
    fun clearMessages() = _state.update { it.copy(message = null, error = null) }
    fun dismissPreview() = _state.update { it.copy(showPreviewDialog = false) }
    fun dismissCsv() = _state.update { it.copy(csvPreview = null) }

    fun exportCsv() {
        val s = _state.value
        val csv = SalaryCalculationEngine.buildCsv(s.reportType, s.reportRows)
        _state.update { it.copy(csvPreview = csv) }
    }

    fun savePolicy() = runAction("Payroll policy saved.") {
        val s = _state.value
        payrollRepo.savePolicy(hospitalId, s.policyForm, s.policy, actorLabel).getOrThrow()
    }

    fun saveComponent() = runAction("Salary component saved.") {
        val s = _state.value
        payrollRepo.saveComponent(
            hospitalId, s.componentForm, s.components,
            if (s.access.isAdmin) "HOSPITAL_ADMIN" else "HR_MANAGER", actorLabel,
        ).getOrThrow()
        _state.update { it.copy(componentForm = SalaryComponentFormInput()) }
    }

    fun toggleComponentActive(component: SalaryComponent) = runAction(
        if (component.active) "Component deactivated." else "Component activated.",
    ) {
        val s = _state.value
        payrollRepo.setComponentActive(
            hospitalId, component, !component.active,
            if (s.access.isAdmin) "HOSPITAL_ADMIN" else "HR_MANAGER", actorLabel,
        ).getOrThrow()
    }

    fun saveStructure() = runAction("Salary structure saved.") {
        val s = _state.value
        val emp = s.employees.firstOrNull { it.id == s.structureForm.employeeId }
        payrollRepo.saveStructure(
            hospitalId, s.structureForm, emp, s.components, s.structures,
            if (s.access.isAdmin) "HOSPITAL_ADMIN" else "HR_MANAGER", actorLabel,
        ).getOrThrow()
        _state.update { it.copy(structureForm = SalaryStructureFormInput()) }
    }

    fun createPeriod() = runAction("Payroll period created.") {
        val s = _state.value
        val created = payrollRepo.createPeriod(
            hospitalId, s.periodForm, s.periods,
            if (s.access.isAdmin) "HOSPITAL_ADMIN" else "HR_MANAGER", actorLabel,
        ).getOrThrow()
        _state.update { it.copy(periodForm = PayrollPeriodFormInput(), selectedPeriodId = created.id) }
    }

    fun updatePeriodStatus(period: PayrollPeriod, newStatus: PayrollPeriodStatus, reason: String) =
        runAction("Period status updated to ${newStatus.label}.") {
            val s = _state.value
            payrollRepo.updatePeriodStatus(
                hospitalId, period, newStatus, reason,
                if (s.access.isAdmin) "HOSPITAL_ADMIN" else "HR_MANAGER", actorLabel,
            ).getOrThrow()
        }

    fun previewPayrollGeneration() {
        val s = _state.value
        val period = s.selectedPeriod
        if (period == null) {
            _state.update { it.copy(error = "Create and select a payroll period first.") }
            return
        }
        val duplicateRun = s.runs.firstOrNull {
            it.periodId == period.id && it.parsedStatus() !in setOf(PayrollWorkflowStatus.REJECTED, PayrollWorkflowStatus.CANCELLED)
        }
        if (duplicateRun != null) {
            _state.update { it.copy(error = "Payroll run already exists for ${period.periodCode} (${duplicateRun.status}). Reject or cancel before regenerating.") }
            return
        }
        val config = s.policy ?: PayrollHospitalConfig(hospitalId = hospitalId)
        val activeEmps = s.employees.filter { emp ->
            emp.isRecordActive() && (s.departmentFilterId.isNullOrBlank() || emp.departmentId == s.departmentFilterId)
        }
        val year = SalaryCalculationEngine.parseDate(period.startDateIso)?.year ?: LocalDate.now().year
        val resolvedHolidays = CalendarOffPolicy.resolveHolidaysForYear(s.holidays, year, includeInactive = false)
        val compMap = s.components.associateBy { it.id }
        val runId = IdGenerator.newOperationId("pr")

        val records = mutableListOf<PayrollEmployeeRecord>()
        val failed = mutableListOf<String>()
        val allWarnings = mutableListOf<String>()

        activeEmps.forEach { emp ->
            val structure = s.structures.firstOrNull {
                !it.isTemplate && it.isActive() && it.employeeId == emp.id &&
                    SalaryCalculationEngine.rangesOverlap(period.startDateIso, period.endDateIso, it.effectiveFromIso, it.effectiveToIso)
            }
            if (structure == null) {
                failed += "${emp.employeeCode} (${emp.fullName}): No active salary structure effective in ${period.periodCode}."
                return@forEach
            }
            val summary = SalaryCalculationEngine.summarizeEmployeePeriodInputs(
                employee = emp,
                period = period,
                config = config,
                attendanceRecords = s.attendanceRecords,
                correctionRequests = s.correctionRequests,
                leaveApplications = s.leaveApplications,
                overtimeApplications = s.overtimeApplications,
                outdoorDutyRequests = s.outdoorDutyRequests,
                holidayRecords = s.holidays,
                resolvedHolidays = resolvedHolidays,
                weeklyOffPolicies = s.weeklyOffPolicies,
                rotationPatterns = s.rotationPatterns,
                weeklyOffExceptions = s.weeklyOffExceptions,
                adjustmentRefs = s.adjustmentRefs,
            )
            val calc = SalaryCalculationEngine.calculateEmployeePayroll(
                hospitalId = hospitalId,
                payrollRunId = runId,
                employee = emp,
                structure = structure,
                period = period,
                config = config,
                summary = summary,
                activeComponentsById = compMap,
            )
            if (calc.error != null) {
                failed += "${emp.employeeCode}: ${calc.error}"
            } else {
                records += calc.record
                calc.warnings.forEach { w -> allWarnings += "${emp.employeeCode}: $w" }
            }
        }
        _state.update {
            it.copy(
                previewRecords = records,
                previewFailed = failed,
                previewWarnings = allWarnings,
                showPreviewDialog = true,
                error = null,
            )
        }
    }

    fun confirmGeneratePayroll() = runAction("Payroll run generated (PENDING_BACKEND_VALIDATION).") {
        val s = _state.value
        val period = s.selectedPeriod ?: throw IllegalStateException("Select a payroll period.")
        val recs = s.previewRecords
        require(recs.isNotEmpty()) { "No eligible employee payroll records to save." }
        val config = s.policy ?: PayrollHospitalConfig(hospitalId = hospitalId)
        val totalGross = recs.fold(BigDecimal.ZERO) { a, r -> a.add(SalaryCalculationEngine.parseDecimal(r.grossSalary)) }
        val totalDed = recs.fold(BigDecimal.ZERO) { a, r -> a.add(SalaryCalculationEngine.parseDecimal(r.totalDeductions)) }
        val totalNet = recs.fold(BigDecimal.ZERO) { a, r -> a.add(SalaryCalculationEngine.parseDecimal(r.netSalary)) }
        val run = PayrollRun(
            id = recs.first().payrollRunId,
            hospitalId = hospitalId,
            periodId = period.id,
            periodCode = period.periodCode,
            periodName = period.periodName,
            departmentFilterId = s.departmentFilterId,
            version = s.runs.count { it.periodId == period.id } + 1,
            approvalModeSnapshot = config.approvalMode,
            totalGross = SalaryCalculationEngine.formatMoney(totalGross),
            totalDeductions = SalaryCalculationEngine.formatMoney(totalDed),
            totalNet = SalaryCalculationEngine.formatMoney(totalNet),
            totalGrossPaise = SalaryCalculationEngine.toPaise(totalGross),
            totalDeductionsPaise = SalaryCalculationEngine.toPaise(totalDed),
            totalNetPaise = SalaryCalculationEngine.toPaise(totalNet),
            failedEmployees = s.previewFailed,
            warningMessages = s.previewWarnings,
            idempotencyKey = IdGenerator.buildIdempotencyKey(hospitalId, "payrollRuns", period.id, "GENERATE", "v${s.runs.count { it.periodId == period.id } + 1}"),
        )
        val saved = payrollRepo.saveGeneratedRun(
            hospitalId, run, recs,
            if (s.access.isAdmin) "HOSPITAL_ADMIN" else "HR_MANAGER", actorLabel,
        ).getOrThrow()
        _state.update { it.copy(showPreviewDialog = false, selectedRunId = saved.id, previewRecords = emptyList()) }
        observeRunDetails(saved.id)
        refreshStats()
    }

    fun submitRun(run: PayrollRun) = runAction("Payroll submitted for approval.") {
        val s = _state.value
        payrollRepo.submitRunForApproval(
            hospitalId, run, s.policy,
            if (s.access.isAdmin) "HOSPITAL_ADMIN" else "HR_MANAGER", actorLabel,
        ).getOrThrow()
    }

    fun hrVerify(run: PayrollRun, remarks: String) = runAction("Payroll verified by HR.") {
        val s = _state.value
        payrollRepo.hrVerifyRun(
            hospitalId, run, s.policy, remarks,
            if (s.access.isAdmin) "HOSPITAL_ADMIN" else "HR_MANAGER", actorLabel,
            canVerify = s.access.isAdmin || s.access.canVerify,
        ).getOrThrow()
    }

    fun approveRun(run: PayrollRun, remarks: String) = runAction("Payroll approved.") {
        val s = _state.value
        payrollRepo.approveRun(
            hospitalId, run, s.policy, remarks,
            if (s.access.isAdmin) "HOSPITAL_ADMIN" else "HR_MANAGER", actorLabel,
            isAdmin = s.access.isAdmin, hasApprovePerm = s.access.canApprove,
        ).getOrThrow()
    }

    fun rejectRun(run: PayrollRun, remarks: String) = runAction("Payroll rejected.") {
        val s = _state.value
        payrollRepo.rejectRun(
            hospitalId, run, remarks,
            if (s.access.isAdmin) "HOSPITAL_ADMIN" else "HR_MANAGER", actorLabel,
        ).getOrThrow()
    }

    fun finalizeRun(run: PayrollRun) = runAction("Payroll finalized and locked immutable.") {
        val s = _state.value
        payrollRepo.finalizeRun(
            hospitalId, run, s.selectedRunEmployees,
            s.access.isAdmin, s.access.canApprove,
            if (s.access.isAdmin) "HOSPITAL_ADMIN" else "HR_MANAGER", actorLabel,
        ).getOrThrow()
        refreshStats()
    }

    fun holdSalary(record: PayrollEmployeeRecord, reason: String, remarks: String) =
        runAction("Salary put on hold.") {
            val s = _state.value
            payrollRepo.holdEmployeeSalary(
                hospitalId, record.payrollRunId, record, reason, remarks,
                if (s.access.isAdmin) "HOSPITAL_ADMIN" else "HR_MANAGER", actorLabel,
            ).getOrThrow()
        }

    fun releaseSalary(record: PayrollEmployeeRecord, remarks: String) =
        runAction("Salary hold released.") {
            val s = _state.value
            payrollRepo.releaseEmployeeSalary(
                hospitalId, record.payrollRunId, record, remarks,
                if (s.access.isAdmin) "HOSPITAL_ADMIN" else "HR_MANAGER", actorLabel,
            ).getOrThrow()
        }

    fun markPaid(record: PayrollEmployeeRecord) = runAction("Marked PAID.") {
        val s = _state.value
        payrollRepo.markEmployeePaymentStatus(
            hospitalId, record.payrollRunId, record, PayrollWorkflowStatus.PAID,
            record.netSalary, SalaryCalculationEngine.currentDateIso(),
            if (s.access.isAdmin) "HOSPITAL_ADMIN" else "HR_MANAGER", actorLabel,
        ).getOrThrow()
    }

    private fun refreshStats() {
        viewModelScope.launch {
            val s = _state.value
            payrollRepo.refreshAggregateStats(
                hospitalId, s.periods, s.runs, s.components, s.structures,
                onHoldCount = s.selectedRunEmployees.count { it.onHold },
            )
        }
    }

    private fun runAction(successMessage: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, error = null, message = null) }
            try {
                block()
                _state.update { it.copy(isBusy = false, message = successMessage) }
            } catch (e: Exception) {
                _state.update { it.copy(isBusy = false, error = e.message ?: "Operation failed.") }
            }
        }
    }
}

class PayrollViewModelFactory(
    private val hospitalId: String,
    private val userId: String,
    private val actorLabel: String,
    private val isEmployeeMode: Boolean,
    private val payrollRepo: PayrollManagementRepository,
    private val orgRepo: OrganizationRepository,
    private val employeeRepo: EmployeeManagementRepository,
    private val attendanceRepo: AttendanceRepository,
    private val correctionRepo: AttendanceCorrectionRepository,
    private val leaveRepo: LeaveManagementRepository,
    private val overtimeRepo: OvertimeManagementRepository,
    private val outdoorDutyRepo: OutdoorDutyManagementRepository,
    private val calendarRepo: CalendarOffRepository,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        PayrollViewModel(
            hospitalId, userId, actorLabel, isEmployeeMode,
            payrollRepo, orgRepo, employeeRepo, attendanceRepo,
            correctionRepo, leaveRepo, overtimeRepo, outdoorDutyRepo, calendarRepo,
        ) as T
}
