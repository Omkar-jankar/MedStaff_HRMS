package com.example.presentation.leave

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.domain.usecase.AttendancePolicy
import com.example.domain.usecase.LeaveManagementPolicy
import com.example.models.Department
import com.example.models.DutyRosterEntry
import com.example.models.Employee
import com.example.models.EmployeeLeaveBalance
import com.example.models.HolidayRecord
import com.example.models.LeaveAccrualRun
import com.example.models.LeaveApplicationFormInput
import com.example.models.LeaveBalanceTransaction
import com.example.models.LeaveBalanceTxType
import com.example.models.LeaveCalculationResult
import com.example.models.LeaveDashboardFilter
import com.example.models.LeaveDashboardMetrics
import com.example.models.LeaveEmployeeTab
import com.example.models.LeaveHospitalConfig
import com.example.models.LeavePolicyDefinition
import com.example.models.LeavePolicyFormInput
import com.example.models.LeaveReportRow
import com.example.models.LeaveReportType
import com.example.models.LeaveApplication
import com.example.models.LeaveRequestHistoryEntry
import com.example.models.LeaveRosterConflict
import com.example.models.LeaveTypeDefinition
import com.example.models.LeaveTypeFormInput
import com.example.models.LeaveWorkspaceTab
import com.example.models.RotationPattern
import com.example.models.ShiftAssignment
import com.example.models.StaffingRequirement
import com.example.models.WeeklyOffException
import com.example.models.WeeklyOffPolicy
import com.example.repositories.CalendarOffRepository
import com.example.repositories.EmployeeManagementRepository
import com.example.repositories.LeaveCallerAccess
import com.example.repositories.LeaveManagementRepository
import com.example.repositories.OrganizationRepository
import com.example.repositories.ShiftAssignmentRepository
import com.example.repositories.StaffingReplacementRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface LeaveScreen {
    data object None : LeaveScreen
    data object AdminWorkspace : LeaveScreen
    data object EmployeeWorkspace : LeaveScreen
}

sealed interface LeaveUiEvent {
    data class Message(val text: String) : LeaveUiEvent
    data class Error(val text: String) : LeaveUiEvent
}

data class LeaveUiState(
    val screen: LeaveScreen = LeaveScreen.None,
    val employeeOnlyMode: Boolean = false,
    val access: LeaveCallerAccess = LeaveCallerAccess(),
    val loading: Boolean = false,
    val saving: Boolean = false,
    val todayIso: String = AttendancePolicy.resolveTodayIso("Asia/Kolkata"),
    val workspaceTab: LeaveWorkspaceTab = LeaveWorkspaceTab.DASHBOARD,
    val employeeTab: LeaveEmployeeTab = LeaveEmployeeTab.DASHBOARD,
    val config: LeaveHospitalConfig = LeaveHospitalConfig(),
    val leaveTypes: List<LeaveTypeDefinition> = emptyList(),
    val leavePolicies: List<LeavePolicyDefinition> = emptyList(),
    val allBalances: List<EmployeeLeaveBalance> = emptyList(),
    val myBalance: EmployeeLeaveBalance? = null,
    val transactions: List<LeaveBalanceTransaction> = emptyList(),
    val accrualRuns: List<LeaveAccrualRun> = emptyList(),
    val allRequests: List<LeaveApplication> = emptyList(),
    val myRequests: List<LeaveApplication> = emptyList(),
    val departments: List<Department> = emptyList(),
    val employees: List<Employee> = emptyList(),
    val selfEmployee: Employee? = null,
    val holidays: List<HolidayRecord> = emptyList(),
    val weeklyOffPolicies: List<WeeklyOffPolicy> = emptyList(),
    val rotations: List<RotationPattern> = emptyList(),
    val weeklyOffExceptions: List<WeeklyOffException> = emptyList(),
    val shiftAssignments: List<ShiftAssignment> = emptyList(),
    val rosterEntries: List<DutyRosterEntry> = emptyList(),
    val staffingRequirements: List<StaffingRequirement> = emptyList(),
    val filter: LeaveDashboardFilter = LeaveDashboardFilter(),
    val selectedReportType: LeaveReportType = LeaveReportType.EMPLOYEE_WISE,
    val appForm: LeaveApplicationFormInput = LeaveApplicationFormInput(),
    val typeForm: LeaveTypeFormInput = LeaveTypeFormInput(),
    val policyForm: LeavePolicyFormInput = LeavePolicyFormInput(),
    val historyDialogRequest: LeaveApplication? = null,
    val selectedRequestHistory: List<LeaveRequestHistoryEntry> = emptyList(),
    val exportCsvPreview: String? = null,
) {
    val metrics: LeaveDashboardMetrics
        get() = LeaveManagementPolicy.buildMetrics(allRequests, todayIso)

    val filteredRequests: List<LeaveApplication>
        get() = allRequests.filter { r ->
            val q = filter.searchQuery.trim().lowercase()
            val qOk = q.isEmpty() ||
                r.employeeCode.lowercase().contains(q) ||
                r.employeeName.lowercase().contains(q) ||
                r.employeeId.lowercase().contains(q)
            val deptOk = filter.departmentId.isNullOrBlank() || r.departmentId == filter.departmentId
            val typeOk = filter.leaveTypeId.isNullOrBlank() || r.leaveTypeId == filter.leaveTypeId
            val fromOk = filter.fromDate.isBlank() || r.toDate >= filter.fromDate.trim()
            val toOk = filter.toDate.isBlank() || r.fromDate <= filter.toDate.trim()
            val statusOk = filter.status == null || r.parsedStatus() == filter.status
            qOk && deptOk && typeOk && fromOk && toOk && statusOk
        }

    val activePolicyForForm: LeavePolicyDefinition?
        get() = leavePolicies.firstOrNull {
            it.isActive() && it.leaveTypeId == appForm.leaveTypeId
        }

    val liveCalculation: LeaveCalculationResult
        get() {
            val policy = activePolicyForForm
            val emp = selfEmployee
            if (policy == null || emp == null || appForm.fromDate.isBlank() || appForm.toDate.isBlank()) {
                return LeaveCalculationResult(0, 0.0, emptyList())
            }
            return LeaveManagementPolicy.calculateLeaveDays(
                fromDateIso = appForm.fromDate.trim(),
                toDateIso = appForm.toDate.trim(),
                halfDayType = appForm.halfDayType,
                policy = policy,
                employeeId = emp.id,
                departmentId = emp.departmentId,
                holidays = holidays,
                weeklyOffPolicies = weeklyOffPolicies,
                rotations = rotations,
                weeklyOffExceptions = weeklyOffExceptions,
            )
        }

    val liveRosterConflicts: List<LeaveRosterConflict>
        get() {
            val emp = selfEmployee ?: return emptyList()
            if (appForm.fromDate.isBlank() || appForm.toDate.isBlank()) return emptyList()
            return LeaveManagementPolicy.detectRosterAndShortageConflicts(
                employeeId = emp.id,
                departmentId = emp.departmentId,
                fromDateIso = appForm.fromDate.trim(),
                toDateIso = appForm.toDate.trim(),
                shiftAssignments = shiftAssignments,
                rosterEntries = rosterEntries,
                staffingRequirements = staffingRequirements,
            )
        }

    val reportRows: List<LeaveReportRow>
        get() = LeaveManagementPolicy.buildReport(
            type = selectedReportType,
            requests = filteredRequests,
            balances = allBalances,
            accrualRuns = accrualRuns,
        )
}

class LeaveManagementViewModel(
    private val hospitalId: String,
    private val actorLabel: String,
    private val selfUserId: String,
    private val selfEmployeeId: String?,
    private val employeeOnlyMode: Boolean,
    private val leaveRepository: LeaveManagementRepository,
    private val calendarRepository: CalendarOffRepository,
    private val shiftAssignmentRepository: ShiftAssignmentRepository,
    private val staffingRepository: StaffingReplacementRepository? = null,
    private val organizationRepository: OrganizationRepository? = null,
    private val employeeRepository: EmployeeManagementRepository? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(LeaveUiState(employeeOnlyMode = employeeOnlyMode))
    val state: StateFlow<LeaveUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<LeaveUiEvent>()
    val events: SharedFlow<LeaveUiEvent> = _events.asSharedFlow()

    init {
        if (employeeOnlyMode) startEmployeeObservers() else startManagerObservers()
    }

    private fun startManagerObservers() {
        viewModelScope.launch {
            leaveRepository.fetchCallerAccess(hospitalId).onSuccess { acc ->
                _state.update { it.copy(access = acc) }
            }
        }
        viewModelScope.launch {
            leaveRepository.observeConfig(hospitalId).collect { cfg ->
                _state.update { it.copy(config = cfg, todayIso = AttendancePolicy.resolveTodayIso(cfg.timezoneId)) }
            }
        }
        viewModelScope.launch { leaveRepository.observeLeaveTypes(hospitalId).collect { list -> _state.update { it.copy(leaveTypes = list) } } }
        viewModelScope.launch { leaveRepository.observeLeavePolicies(hospitalId).collect { list -> _state.update { it.copy(leavePolicies = list) } } }
        viewModelScope.launch { leaveRepository.observeAllBalances(hospitalId).collect { list -> _state.update { it.copy(allBalances = list) } } }
        viewModelScope.launch { leaveRepository.observeBalanceTransactions(hospitalId).collect { list -> _state.update { it.copy(transactions = list) } } }
        viewModelScope.launch { leaveRepository.observeAccrualRuns(hospitalId).collect { list -> _state.update { it.copy(accrualRuns = list) } } }
        viewModelScope.launch {
            leaveRepository.observeAllRequests(hospitalId).collect { list ->
                _state.update { it.copy(allRequests = list) }
                refreshStatsQuietly(list)
            }
        }
        organizationRepository?.let { repo ->
            viewModelScope.launch { repo.observeDepartments(hospitalId).collect { d -> _state.update { it.copy(departments = d) } } }
        }
        employeeRepository?.let { repo ->
            viewModelScope.launch { repo.observeEmployees(hospitalId, 200).collect { e -> _state.update { it.copy(employees = e) } } }
        }
        viewModelScope.launch { calendarRepository.observeHolidays(hospitalId).collect { h -> _state.update { it.copy(holidays = h) } } }
        viewModelScope.launch { calendarRepository.observeWeeklyOffPolicies(hospitalId).collect { p -> _state.update { it.copy(weeklyOffPolicies = p) } } }
        viewModelScope.launch { calendarRepository.observeRotationPatterns(hospitalId).collect { r -> _state.update { it.copy(rotations = r) } } }
        viewModelScope.launch { calendarRepository.observeExceptions(hospitalId).collect { x -> _state.update { it.copy(weeklyOffExceptions = x) } } }
        viewModelScope.launch { shiftAssignmentRepository.observeAssignments(hospitalId).collect { a -> _state.update { it.copy(shiftAssignments = a) } } }
        staffingRepository?.let { repo ->
            viewModelScope.launch { repo.observeRequirements(hospitalId).collect { r -> _state.update { it.copy(staffingRequirements = r) } } }
        }
    }

    private fun startEmployeeObservers() {
        viewModelScope.launch {
            leaveRepository.observeConfig(hospitalId).collect { cfg ->
                _state.update { it.copy(config = cfg, todayIso = AttendancePolicy.resolveTodayIso(cfg.timezoneId)) }
            }
        }
        viewModelScope.launch { leaveRepository.observeLeaveTypes(hospitalId).collect { list -> _state.update { it.copy(leaveTypes = list) } } }
        viewModelScope.launch { leaveRepository.observeLeavePolicies(hospitalId).collect { list -> _state.update { it.copy(leavePolicies = list) } } }
        viewModelScope.launch { leaveRepository.observeMyRequests(hospitalId, selfUserId).collect { list -> _state.update { it.copy(myRequests = list) } } }
        val empId = selfEmployeeId.orEmpty()
        if (empId.isNotBlank()) {
            viewModelScope.launch { leaveRepository.observeEmployeeBalance(hospitalId, empId).collect { bal -> _state.update { it.copy(myBalance = bal) } } }
            viewModelScope.launch { leaveRepository.observeBalanceTransactions(hospitalId, empId).collect { list -> _state.update { it.copy(transactions = list) } } }
            employeeRepository?.let { repo ->
                viewModelScope.launch { repo.observeEmployee(hospitalId, empId).collect { emp -> _state.update { it.copy(selfEmployee = emp) } } }
            }
        }
        viewModelScope.launch { calendarRepository.observeHolidays(hospitalId).collect { h -> _state.update { it.copy(holidays = h) } } }
        viewModelScope.launch { calendarRepository.observeWeeklyOffPolicies(hospitalId).collect { p -> _state.update { it.copy(weeklyOffPolicies = p) } } }
        viewModelScope.launch { calendarRepository.observeRotationPatterns(hospitalId).collect { r -> _state.update { it.copy(rotations = r) } } }
        viewModelScope.launch { calendarRepository.observeMyExceptions(hospitalId, selfEmployeeId, selfUserId).collect { x -> _state.update { it.copy(weeklyOffExceptions = x) } } }
        viewModelScope.launch { shiftAssignmentRepository.observeMyAssignments(hospitalId, selfEmployeeId, selfUserId).collect { a -> _state.update { it.copy(shiftAssignments = a) } } }
    }

    private fun refreshStatsQuietly(requests: List<LeaveApplication>) {
        if (employeeOnlyMode) return
        viewModelScope.launch {
            runCatching {
                leaveRepository.refreshAggregateStats(hospitalId, requests, _state.value.leavePolicies, _state.value.todayIso)
            }
        }
    }

    fun openWorkspace() {
        _state.update {
            it.copy(
                screen = if (employeeOnlyMode) LeaveScreen.EmployeeWorkspace else LeaveScreen.AdminWorkspace,
                appForm = it.appForm.copy(
                    fromDate = it.appForm.fromDate.ifBlank { it.todayIso },
                    toDate = it.appForm.toDate.ifBlank { it.todayIso },
                ),
            )
        }
    }

    fun closeModule() {
        _state.update { it.copy(screen = LeaveScreen.None, historyDialogRequest = null, exportCsvPreview = null) }
    }

    fun selectWorkspaceTab(tab: LeaveWorkspaceTab) = _state.update { it.copy(workspaceTab = tab) }
    fun selectEmployeeTab(tab: LeaveEmployeeTab) = _state.update { it.copy(employeeTab = tab) }
    fun updateFilter(filter: LeaveDashboardFilter) = _state.update { it.copy(filter = filter) }
    fun selectReportType(type: LeaveReportType) = _state.update { it.copy(selectedReportType = type) }
    fun updateAppForm(transform: (LeaveApplicationFormInput) -> LeaveApplicationFormInput) = _state.update { it.copy(appForm = transform(it.appForm)) }
    fun updateTypeForm(transform: (LeaveTypeFormInput) -> LeaveTypeFormInput) = _state.update { it.copy(typeForm = transform(it.typeForm)) }
    fun updatePolicyForm(transform: (LeavePolicyFormInput) -> LeavePolicyFormInput) = _state.update { it.copy(policyForm = transform(it.policyForm)) }

    fun saveLeaveType() {
        val st = _state.value
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            leaveRepository.saveLeaveType(hospitalId, st.typeForm, st.leaveTypes, actorLabel)
                .onSuccess {
                    _state.update { s -> s.copy(saving = false, typeForm = LeaveTypeFormInput()) }
                    _events.emit(LeaveUiEvent.Message("Leave type ${it.code} saved."))
                }
                .onFailure { e ->
                    _state.update { it.copy(saving = false) }
                    _events.emit(LeaveUiEvent.Error(e.message ?: "Failed to save leave type."))
                }
        }
    }

    fun saveLeavePolicy() {
        val st = _state.value
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            leaveRepository.saveLeavePolicy(hospitalId, st.policyForm, st.leaveTypes, st.leavePolicies, actorLabel)
                .onSuccess {
                    _state.update { s -> s.copy(saving = false, policyForm = LeavePolicyFormInput()) }
                    _events.emit(LeaveUiEvent.Message("Leave policy saved (v${it.version}). Existing balances preserved."))
                }
                .onFailure { e ->
                    _state.update { it.copy(saving = false) }
                    _events.emit(LeaveUiEvent.Error(e.message ?: "Failed to save leave policy."))
                }
        }
    }

    fun saveConfig(config: LeaveHospitalConfig) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            leaveRepository.saveConfig(hospitalId, config, actorLabel)
                .onSuccess {
                    _state.update { s -> s.copy(saving = false, config = it) }
                    _events.emit(LeaveUiEvent.Message("Leave workflow settings saved."))
                }
                .onFailure { e ->
                    _state.update { it.copy(saving = false) }
                    _events.emit(LeaveUiEvent.Error(e.message ?: "Failed to save leave settings."))
                }
        }
    }

    fun adjustBalance(
        employee: Employee,
        leaveType: LeaveTypeDefinition,
        deltaDays: Double,
        txType: LeaveBalanceTxType,
        reason: String,
    ) {
        val st = _state.value
        val (yearLabel, _, _) = LeaveManagementPolicy.resolveLeaveYearBounds(st.todayIso, st.config)
        val allowNeg = st.leavePolicies.firstOrNull { it.isActive() && it.leaveTypeId == leaveType.id }?.allowNegativeBalance == true
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            leaveRepository.adjustEmployeeBalance(
                hospitalId, employee, leaveType, deltaDays, txType, reason, yearLabel, allowNeg, actorLabel,
            ).onSuccess {
                _state.update { s -> s.copy(saving = false) }
                _events.emit(LeaveUiEvent.Message("Balance updated for ${employee.employeeCode} (${leaveType.code})."))
            }.onFailure { e ->
                _state.update { it.copy(saving = false) }
                _events.emit(LeaveUiEvent.Error(e.message ?: "Failed to adjust balance."))
            }
        }
    }

    fun runManualAccrual(policy: LeavePolicyDefinition, periodKey: String, periodStartIso: String, periodEndIso: String) {
        val st = _state.value
        val (yearLabel, _, _) = LeaveManagementPolicy.resolveLeaveYearBounds(periodStartIso, st.config)
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            leaveRepository.runManualAccrual(
                hospitalId = hospitalId,
                policy = policy,
                employees = st.employees,
                existingBalances = st.allBalances,
                existingTransactions = st.transactions,
                periodKey = periodKey.trim(),
                periodStartIso = periodStartIso.trim(),
                periodEndIso = periodEndIso.trim(),
                leaveYearLabel = yearLabel,
                probationEmployeeIds = emptySet(),
                actorLabel = actorLabel,
            ).onSuccess { run ->
                _state.update { it.copy(saving = false) }
                _events.emit(LeaveUiEvent.Message("Accrual ${run.periodKey}: ${run.employeesProcessed} staff, +${run.totalDaysAccrued}d (${run.skippedDuplicates} skipped)."))
            }.onFailure { e ->
                _state.update { it.copy(saving = false) }
                _events.emit(LeaveUiEvent.Error(e.message ?: "Accrual run failed."))
            }
        }
    }

    fun submitApplication() {
        val st = _state.value
        val emp = st.selfEmployee
        val lt = st.leaveTypes.firstOrNull { it.id == st.appForm.leaveTypeId }
        val policy = st.activePolicyForForm
        if (emp == null || lt == null || policy == null) {
            viewModelScope.launch { _events.emit(LeaveUiEvent.Error("Select an active leave type with a configured policy.")) }
            return
        }
        val calc = st.liveCalculation
        val conflicts = st.liveRosterConflicts
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            leaveRepository.submitLeaveRequest(
                hospitalId = hospitalId,
                employee = emp,
                leaveType = lt,
                policy = policy,
                input = st.appForm,
                calculation = calc,
                balance = st.myBalance,
                existingRequests = st.myRequests,
                config = st.config,
                todayIso = st.todayIso,
                isOnProbation = false,
                hasRosterConflict = conflicts.isNotEmpty(),
                hasShortageRisk = conflicts.any { it.causesShortage },
                actorLabel = actorLabel,
            ).onSuccess {
                _state.update { s -> s.copy(saving = false, appForm = LeaveApplicationFormInput(fromDate = s.todayIso, toDate = s.todayIso), employeeTab = LeaveEmployeeTab.TRACK) }
                _events.emit(LeaveUiEvent.Message("Leave request submitted (PENDING_BACKEND_VALIDATION)."))
            }.onFailure { e ->
                _state.update { it.copy(saving = false) }
                _events.emit(LeaveUiEvent.Error(e.message ?: "Submission failed."))
            }
        }
    }

    fun hrVerify(req: LeaveApplication, remarks: String) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            leaveRepository.hrVerifyOrApprove(hospitalId, req, remarks, _state.value.config, actorLabel)
                .onSuccess { status ->
                    _state.update { it.copy(saving = false) }
                    _events.emit(LeaveUiEvent.Message("Updated to ${status.label}."))
                }
                .onFailure { e ->
                    _state.update { it.copy(saving = false) }
                    _events.emit(LeaveUiEvent.Error(e.message ?: "HR action failed."))
                }
        }
    }

    fun adminApprove(req: LeaveApplication, remarks: String) {
        val policy = _state.value.leavePolicies.firstOrNull { it.id == req.leavePolicyId }
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            leaveRepository.adminApprove(hospitalId, req, remarks, policy, _state.value.config, actorLabel)
                .onSuccess {
                    _state.update { s -> s.copy(saving = false) }
                    _events.emit(LeaveUiEvent.Message("Leave request approved."))
                }
                .onFailure { e ->
                    _state.update { it.copy(saving = false) }
                    _events.emit(LeaveUiEvent.Error(e.message ?: "Approval failed."))
                }
        }
    }

    fun rejectRequest(req: LeaveApplication, remarks: String) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            leaveRepository.rejectRequest(hospitalId, req, remarks, actorLabel)
                .onSuccess {
                    _state.update { it.copy(saving = false) }
                    _events.emit(LeaveUiEvent.Message("Leave request rejected."))
                }
                .onFailure { e ->
                    _state.update { it.copy(saving = false) }
                    _events.emit(LeaveUiEvent.Error(e.message ?: "Rejection failed."))
                }
        }
    }

    fun cancelRequest(req: LeaveApplication, reason: String, isManagerAction: Boolean) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            leaveRepository.cancelRequest(hospitalId, req, reason, _state.value.config, actorLabel, isManagerAction)
                .onSuccess {
                    _state.update { it.copy(saving = false) }
                    _events.emit(LeaveUiEvent.Message("Leave request cancelled."))
                }
                .onFailure { e ->
                    _state.update { it.copy(saving = false) }
                    _events.emit(LeaveUiEvent.Error(e.message ?: "Cancellation failed."))
                }
        }
    }

    fun requestWithdrawal(req: LeaveApplication, reason: String) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            leaveRepository.requestWithdrawal(hospitalId, req, reason, _state.value.todayIso, actorLabel)
                .onSuccess {
                    _state.update { it.copy(saving = false) }
                    _events.emit(LeaveUiEvent.Message("Withdrawal request submitted."))
                }
                .onFailure { e ->
                    _state.update { it.copy(saving = false) }
                    _events.emit(LeaveUiEvent.Error(e.message ?: "Withdrawal failed."))
                }
        }
    }

    fun openHistoryDialog(req: LeaveApplication) {
        _state.update { it.copy(historyDialogRequest = req, selectedRequestHistory = emptyList()) }
        viewModelScope.launch {
            leaveRepository.observeRequestHistory(hospitalId, req.id).collect { list ->
                _state.update { it.copy(selectedRequestHistory = list) }
            }
        }
    }

    fun dismissHistoryDialog() = _state.update { it.copy(historyDialogRequest = null, selectedRequestHistory = emptyList()) }
    fun exportCsv() = _state.update { it.copy(exportCsvPreview = LeaveManagementPolicy.buildRequestsCsv(it.filteredRequests)) }
    fun dismissCsv() = _state.update { it.copy(exportCsvPreview = null) }

    companion object {
        fun managerFactory(
            hospitalId: String,
            actorLabel: String,
            selfUserId: String,
            leaveRepository: LeaveManagementRepository,
            calendarRepository: CalendarOffRepository,
            shiftAssignmentRepository: ShiftAssignmentRepository,
            staffingRepository: StaffingReplacementRepository,
            organizationRepository: OrganizationRepository,
            employeeRepository: EmployeeManagementRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = LeaveManagementViewModel(
                hospitalId = hospitalId,
                actorLabel = actorLabel,
                selfUserId = selfUserId,
                selfEmployeeId = null,
                employeeOnlyMode = false,
                leaveRepository = leaveRepository,
                calendarRepository = calendarRepository,
                shiftAssignmentRepository = shiftAssignmentRepository,
                staffingRepository = staffingRepository,
                organizationRepository = organizationRepository,
                employeeRepository = employeeRepository,
            ) as T
        }

        fun employeeFactory(
            hospitalId: String,
            actorLabel: String,
            selfUserId: String,
            selfEmployeeId: String?,
            leaveRepository: LeaveManagementRepository,
            calendarRepository: CalendarOffRepository,
            shiftAssignmentRepository: ShiftAssignmentRepository,
            employeeRepository: EmployeeManagementRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = LeaveManagementViewModel(
                hospitalId = hospitalId,
                actorLabel = actorLabel,
                selfUserId = selfUserId,
                selfEmployeeId = selfEmployeeId,
                employeeOnlyMode = true,
                leaveRepository = leaveRepository,
                calendarRepository = calendarRepository,
                shiftAssignmentRepository = shiftAssignmentRepository,
                employeeRepository = employeeRepository,
            ) as T
        }
    }
}
