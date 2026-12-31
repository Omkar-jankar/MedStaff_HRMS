package com.example.presentation.staffing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.domain.usecase.StaffingPolicy
import com.example.models.Department
import com.example.models.Designation
import com.example.models.DutyRoster
import com.example.models.DutyRosterEntry
import com.example.models.Employee
import com.example.models.HolidayRecord
import com.example.models.HospitalStaffingConfig
import com.example.models.ReplacementCandidateEvaluation
import com.example.models.ReplacementHistoryEntry
import com.example.models.ReplacementRequest
import com.example.models.ReplacementRequestFormInput
import com.example.models.RotationPattern
import com.example.models.ShiftAssignment
import com.example.models.ShiftDefinition
import com.example.models.ShortageAlertStatus
import com.example.models.ShortageSeverity
import com.example.models.StaffShortageAlert
import com.example.models.StaffingAlertFilter
import com.example.models.StaffingDashboardSummary
import com.example.models.StaffingRequirement
import com.example.models.StaffingRequirementFormInput
import com.example.models.StaffingWorkspaceTab
import com.example.models.WeeklyOffException
import com.example.models.WeeklyOffPolicy
import com.example.repositories.CalendarOffRepository
import com.example.repositories.DutyRosterRepository
import com.example.repositories.EmployeeManagementRepository
import com.example.repositories.OrganizationRepository
import com.example.repositories.ShiftAssignmentRepository
import com.example.repositories.ShiftManagementRepository
import com.example.repositories.StaffingCallerAccess
import com.example.repositories.StaffingReplacementRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

sealed interface StaffingScreen {
    data object None : StaffingScreen
    data object Workspace : StaffingScreen
    data class RequirementForm(val editing: StaffingRequirement? = null) : StaffingScreen
    data class ReplacementForm(val alert: StaffShortageAlert? = null) : StaffingScreen
    data object EmployeeReplacements : StaffingScreen
}

sealed interface StaffingUiEvent {
    data class Message(val text: String) : StaffingUiEvent
    data class Error(val text: String) : StaffingUiEvent
}

data class StaffingUiState(
    val screen: StaffingScreen = StaffingScreen.None,
    val activeTab: StaffingWorkspaceTab = StaffingWorkspaceTab.ALERTS,
    val hospitalId: String = "",
    val access: StaffingCallerAccess = StaffingCallerAccess(),
    val employeeOnlyMode: Boolean = false,
    val saving: Boolean = false,
    val todayIso: String = "",
    val config: HospitalStaffingConfig = HospitalStaffingConfig(),
    val requirements: List<StaffingRequirement> = emptyList(),
    val alerts: List<StaffShortageAlert> = emptyList(),
    val filteredAlerts: List<StaffShortageAlert> = emptyList(),
    val alertFilter: StaffingAlertFilter = StaffingAlertFilter(),
    val dashboardSummary: StaffingDashboardSummary = StaffingDashboardSummary(),
    val requests: List<ReplacementRequest> = emptyList(),
    val myRequests: List<ReplacementRequest> = emptyList(),
    val history: List<ReplacementHistoryEntry> = emptyList(),
    val showHistoryDialog: Boolean = false,
    val historyTitle: String = "",
    val departments: List<Department> = emptyList(),
    val designations: List<Designation> = emptyList(),
    val employees: List<Employee> = emptyList(),
    val shifts: List<ShiftDefinition> = emptyList(),
    val shiftAssignments: List<ShiftAssignment> = emptyList(),
    val publishedRosters: List<DutyRoster> = emptyList(),
    val publishedRosterEntries: List<DutyRosterEntry> = emptyList(),
    val holidays: List<HolidayRecord> = emptyList(),
    val weeklyOffPolicies: List<WeeklyOffPolicy> = emptyList(),
    val rotationPatterns: List<RotationPattern> = emptyList(),
    val weeklyOffExceptions: List<WeeklyOffException> = emptyList(),
    val errorMessage: String? = null,
) {
    val activeShifts: List<ShiftDefinition> get() = shifts.filter { it.active }
    val activeEmployees: List<Employee> get() = employees.filter { it.isRecordActive() }
    val openShortageDates: Set<String> get() = alerts.filter { it.isOpen() }.map { it.dutyDateIso }.toSet()
    val canManageAny: Boolean get() = access.canManageShortage || access.canManageReplacements
}

class StaffingViewModel(
    private val hospitalId: String,
    private val actorLabel: String,
    private val employeeOnlyMode: Boolean,
    private val selfEmployeeId: String?,
    private val selfUserId: String,
    private val staffingRepository: StaffingReplacementRepository,
    private val dutyRosterRepository: DutyRosterRepository?,
    private val shiftAssignmentRepository: ShiftAssignmentRepository?,
    private val shiftManagementRepository: ShiftManagementRepository?,
    private val calendarOffRepository: CalendarOffRepository?,
    private val employeeRepository: EmployeeManagementRepository?,
    private val organizationRepository: OrganizationRepository?,
) : ViewModel() {

    private fun currentIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private val _state = MutableStateFlow(
        StaffingUiState(
            hospitalId = hospitalId,
            employeeOnlyMode = employeeOnlyMode,
            todayIso = currentIso(),
        ),
    )
    val state: StateFlow<StaffingUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<StaffingUiEvent>()
    val events: SharedFlow<StaffingUiEvent> = _events.asSharedFlow()

    private var historyJob: Job? = null
    private val rosterEntriesById = mutableMapOf<String, List<DutyRosterEntry>>()
    private val rosterEntryJobs = mutableMapOf<String, Job>()

    init {
        if (hospitalId.isNotBlank()) {
            if (employeeOnlyMode) {
                loadEmployeeData()
            } else {
                loadManagerData()
            }
        }
    }

    private fun recompute(st: StaffingUiState): StaffingUiState = st.copy(
        filteredAlerts = StaffingPolicy.filterAlerts(st.alerts, st.alertFilter),
        dashboardSummary = StaffingPolicy.summarizeDashboard(st.alerts, st.requests),
    )

    private fun loadEmployeeData() {
        viewModelScope.launch {
            staffingRepository.observeMyRequests(hospitalId, selfEmployeeId, selfUserId).collect { list ->
                _state.update { it.copy(myRequests = list) }
            }
        }
    }

    private fun loadManagerData() {
        viewModelScope.launch {
            staffingRepository.fetchCallerAccess(hospitalId).onSuccess { access ->
                _state.update { it.copy(access = access) }
            }
        }
        viewModelScope.launch {
            staffingRepository.observeConfig(hospitalId).collect { cfg ->
                _state.update { it.copy(config = cfg) }
            }
        }
        viewModelScope.launch {
            staffingRepository.observeRequirements(hospitalId).collect { list ->
                _state.update { it.copy(requirements = list) }
            }
        }
        viewModelScope.launch {
            staffingRepository.observeAlerts(hospitalId).collect { list ->
                _state.update { recompute(it.copy(alerts = list)) }
            }
        }
        viewModelScope.launch {
            staffingRepository.observeRequests(hospitalId).collect { list ->
                _state.update { recompute(it.copy(requests = list)) }
            }
        }
        dutyRosterRepository?.let { repo ->
            viewModelScope.launch {
                repo.observePublishedRosters(hospitalId).collect { published ->
                    _state.update { it.copy(publishedRosters = published) }
                    val targetIds = published.take(12).map { it.id }.toSet()
                    val stale = rosterEntryJobs.keys.filter { it !in targetIds }
                    stale.forEach { id ->
                        rosterEntryJobs.remove(id)?.cancel()
                        rosterEntriesById.remove(id)
                    }
                    published.take(12).forEach { roster ->
                        if (roster.id !in rosterEntryJobs) {
                            rosterEntryJobs[roster.id] = viewModelScope.launch {
                                repo.observeRosterEntries(hospitalId, roster.id).collect { entries ->
                                    rosterEntriesById[roster.id] = entries
                                    _state.update {
                                        it.copy(publishedRosterEntries = rosterEntriesById.values.flatten())
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        shiftAssignmentRepository?.let { repo ->
            viewModelScope.launch {
                repo.observeAssignments(hospitalId).collect { list ->
                    _state.update { it.copy(shiftAssignments = list) }
                }
            }
        }
        shiftManagementRepository?.let { repo ->
            viewModelScope.launch {
                repo.observeShifts(hospitalId).collect { list ->
                    _state.update { it.copy(shifts = list) }
                }
            }
        }
        calendarOffRepository?.let { repo ->
            viewModelScope.launch { repo.observeHolidays(hospitalId).collect { list -> _state.update { it.copy(holidays = list) } } }
            viewModelScope.launch { repo.observeWeeklyOffPolicies(hospitalId).collect { list -> _state.update { it.copy(weeklyOffPolicies = list) } } }
            viewModelScope.launch { repo.observeRotationPatterns(hospitalId).collect { list -> _state.update { it.copy(rotationPatterns = list) } } }
            viewModelScope.launch { repo.observeExceptions(hospitalId).collect { list -> _state.update { it.copy(weeklyOffExceptions = list) } } }
        }
        organizationRepository?.let { repo ->
            viewModelScope.launch { repo.observeDepartments(hospitalId).collect { list -> _state.update { it.copy(departments = list.filter { d -> d.active }) } } }
            viewModelScope.launch { repo.observeDesignations(hospitalId).collect { list -> _state.update { it.copy(designations = list.filter { d -> d.active }) } } }
        }
        employeeRepository?.let { repo ->
            viewModelScope.launch {
                repo.observeEmployees(hospitalId, 200L).collect { list ->
                    _state.update { it.copy(employees = list) }
                }
            }
        }
    }

    fun openWorkspace(initialTab: StaffingWorkspaceTab = StaffingWorkspaceTab.ALERTS) {
        if (employeeOnlyMode) return
        _state.update { it.copy(screen = StaffingScreen.Workspace, activeTab = initialTab, errorMessage = null) }
    }

    fun openEmployeeReplacements() {
        _state.update { it.copy(screen = StaffingScreen.EmployeeReplacements, errorMessage = null) }
    }

    fun closeModule() {
        _state.update { it.copy(screen = StaffingScreen.None, errorMessage = null, showHistoryDialog = false) }
    }

    fun navigateBack() {
        _state.update {
            when (it.screen) {
                is StaffingScreen.RequirementForm, is StaffingScreen.ReplacementForm ->
                    it.copy(screen = StaffingScreen.Workspace, errorMessage = null)
                else -> it.copy(screen = StaffingScreen.None, errorMessage = null)
            }
        }
    }

    fun selectTab(tab: StaffingWorkspaceTab) {
        _state.update { it.copy(activeTab = tab, errorMessage = null) }
    }

    fun updateAlertFilter(
        departmentId: String? = _state.value.alertFilter.departmentId,
        shiftId: String? = _state.value.alertFilter.shiftId,
        dateIso: String = _state.value.alertFilter.dateIso,
        severity: ShortageSeverity? = _state.value.alertFilter.severity,
        status: ShortageAlertStatus? = _state.value.alertFilter.status,
    ) {
        _state.update {
            recompute(
                it.copy(
                    alertFilter = StaffingAlertFilter(
                        departmentId = departmentId,
                        shiftId = shiftId,
                        dateIso = dateIso,
                        severity = severity,
                        status = status,
                    ),
                ),
            )
        }
    }

    fun clearAlertFilters() {
        _state.update { recompute(it.copy(alertFilter = StaffingAlertFilter())) }
    }

    fun openRequirementForm(editing: StaffingRequirement? = null) {
        _state.update { it.copy(screen = StaffingScreen.RequirementForm(editing), errorMessage = null) }
    }

    fun openReplacementForm(alert: StaffShortageAlert? = null) {
        _state.update { it.copy(screen = StaffingScreen.ReplacementForm(alert), errorMessage = null) }
    }

    fun openHistory(request: ReplacementRequest) {
        historyJob?.cancel()
        _state.update {
            it.copy(
                showHistoryDialog = true,
                historyTitle = "${request.originalEmployeeCode} → ${request.replacementEmployeeCode} (${request.dutyDateIso})",
                history = emptyList(),
            )
        }
        historyJob = viewModelScope.launch {
            staffingRepository.observeRequestHistory(hospitalId, request.id).collect { list ->
                _state.update { it.copy(history = list) }
            }
        }
    }

    fun dismissHistory() {
        historyJob?.cancel()
        _state.update { it.copy(showHistoryDialog = false, history = emptyList()) }
    }

    fun saveConfig(config: HospitalStaffingConfig) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null) }
            val res = staffingRepository.saveConfig(hospitalId, config, actorLabel)
            _state.update { it.copy(saving = false) }
            res.onSuccess {
                _events.emit(StaffingUiEvent.Message("Staffing configuration updated."))
            }.onFailure { err ->
                _state.update { it.copy(errorMessage = err.message) }
                _events.emit(StaffingUiEvent.Error(err.message ?: "Failed to save configuration."))
            }
        }
    }

    fun saveRequirement(existingId: String?, input: StaffingRequirementFormInput) {
        val st = _state.value
        val dept = st.departments.firstOrNull { it.id == input.departmentId }
        val shift = st.shifts.firstOrNull { it.id == input.shiftId }
        val desig = input.designationId?.let { id -> st.designations.firstOrNull { it.id == id } }
        if (dept == null || shift == null) {
            _state.update { it.copy(errorMessage = "Select a valid department and shift.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null) }
            val res = staffingRepository.saveRequirement(
                hospitalId = hospitalId,
                existingId = existingId,
                input = input,
                department = dept,
                designation = desig,
                shift = shift,
                actorLabel = actorLabel,
            )
            _state.update { it.copy(saving = false) }
            res.onSuccess {
                _state.update { it.copy(screen = StaffingScreen.Workspace, activeTab = StaffingWorkspaceTab.REQUIREMENTS) }
                _events.emit(StaffingUiEvent.Message("Staffing requirement saved."))
            }.onFailure { err ->
                _state.update { it.copy(errorMessage = err.message) }
                _events.emit(StaffingUiEvent.Error(err.message ?: "Failed to save requirement."))
            }
        }
    }

    fun toggleRequirementStatus(req: StaffingRequirement, active: Boolean) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            val res = staffingRepository.setRequirementStatus(hospitalId, req, active, actorLabel)
            _state.update { it.copy(saving = false) }
            res.onSuccess {
                _events.emit(StaffingUiEvent.Message(if (active) "Requirement activated." else "Requirement deactivated."))
            }.onFailure { err ->
                _events.emit(StaffingUiEvent.Error(err.message ?: "Failed to update status."))
            }
        }
    }

    fun runDetection(daysAhead: Int = 7) {
        val st = _state.value
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val cal = Calendar.getInstance()
        val dates = (0 until daysAhead.coerceIn(1, 31)).map { offset ->
            val copy = cal.clone() as Calendar
            copy.add(Calendar.DAY_OF_YEAR, offset)
            sdf.format(copy.time)
        }
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null) }
            val res = staffingRepository.runShortageDetection(
                hospitalId = hospitalId,
                dates = dates,
                requirements = st.requirements,
                employees = st.employees,
                assignments = st.shiftAssignments,
                publishedRosterEntries = st.publishedRosterEntries,
                config = st.config,
                actorLabel = actorLabel,
            )
            _state.update { it.copy(saving = false) }
            res.onSuccess { evaluated ->
                val openCount = evaluated.count { it.isOpen() }
                _events.emit(StaffingUiEvent.Message("Checked ${dates.size} days: $openCount open shortage alert(s)."))
            }.onFailure { err ->
                _state.update { it.copy(errorMessage = err.message) }
                _events.emit(StaffingUiEvent.Error(err.message ?: "Shortage detection failed."))
            }
        }
    }

    fun evaluateCandidatesFor(assignment: ShiftAssignment, shift: ShiftDefinition): List<ReplacementCandidateEvaluation> {
        val st = _state.value
        return st.employees.map { emp ->
            StaffingPolicy.evaluateReplacementCandidate(
                hospitalId = hospitalId,
                candidate = emp,
                originalEmployeeId = assignment.employeeId,
                requiredDepartmentId = assignment.departmentId,
                requiredDesignationId = null,
                shift = shift,
                dutyDateIso = assignment.startDateIso,
                existingAssignments = st.shiftAssignments,
                rosterEntries = st.publishedRosterEntries,
                holidays = st.holidays,
                policies = st.weeklyOffPolicies,
                rotations = st.rotationPatterns,
                exceptions = st.weeklyOffExceptions,
            )
        }.sortedWith(compareBy({ !it.eligible }, { it.conflictWarning != null }, { it.employee.fullName }))
    }

    fun createReplacementRequest(input: ReplacementRequestFormInput) {
        val st = _state.value
        val orig = st.shiftAssignments.firstOrNull { it.id == input.originalAssignmentId }
        val replEmp = st.employees.firstOrNull { it.id == input.replacementEmployeeId }
        val shift = orig?.let { a -> st.shifts.firstOrNull { it.id == a.shiftId } }
        if (orig == null || replEmp == null || shift == null) {
            _state.update { it.copy(errorMessage = "Select an active assignment, shift, and replacement employee.") }
            return
        }
        val linkedEntry = st.publishedRosterEntries.firstOrNull {
            it.assignmentId == orig.id && it.isScheduled()
        }
        val enriched = input.copy(
            linkedRosterId = input.linkedRosterId ?: linkedEntry?.rosterId,
            linkedRosterEntryId = input.linkedRosterEntryId ?: linkedEntry?.id,
        )
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null) }
            val res = staffingRepository.createReplacementRequest(
                hospitalId = hospitalId,
                input = enriched,
                originalAssignment = orig,
                replacementEmployee = replEmp,
                shift = shift,
                existingAssignments = st.shiftAssignments,
                rosterEntries = st.publishedRosterEntries,
                holidays = st.holidays,
                policies = st.weeklyOffPolicies,
                rotations = st.rotationPatterns,
                exceptions = st.weeklyOffExceptions,
                config = st.config,
                actorLabel = actorLabel,
            )
            _state.update { it.copy(saving = false) }
            res.onSuccess {
                _state.update { it.copy(screen = StaffingScreen.Workspace, activeTab = StaffingWorkspaceTab.REPLACEMENTS) }
                _events.emit(StaffingUiEvent.Message("Replacement request submitted for approval."))
            }.onFailure { err ->
                _state.update { it.copy(errorMessage = err.message) }
                _events.emit(StaffingUiEvent.Error(err.message ?: "Failed to create replacement request."))
            }
        }
    }

    fun approveRequest(request: ReplacementRequest, remarks: String) {
        val st = _state.value
        val replEmp = st.employees.firstOrNull { it.id == request.replacementEmployeeId }
        val shift = st.shifts.firstOrNull { it.id == request.shiftId }
        if (replEmp == null || shift == null) {
            viewModelScope.launch { _events.emit(StaffingUiEvent.Error("Employee or shift record missing.")) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            val res = staffingRepository.approveOrAdvanceRequest(
                hospitalId = hospitalId,
                request = request,
                config = st.config,
                replacementEmployee = replEmp,
                shift = shift,
                existingAssignments = st.shiftAssignments,
                rosterEntries = st.publishedRosterEntries,
                holidays = st.holidays,
                policies = st.weeklyOffPolicies,
                rotations = st.rotationPatterns,
                exceptions = st.weeklyOffExceptions,
                actorLabel = actorLabel,
                remarks = remarks,
            )
            _state.update { it.copy(saving = false) }
            res.onSuccess { updated ->
                _events.emit(StaffingUiEvent.Message("Status updated to ${updated.parsedStatus().label}."))
            }.onFailure { err ->
                _events.emit(StaffingUiEvent.Error(err.message ?: "Approval failed."))
            }
        }
    }

    fun rejectRequest(request: ReplacementRequest, reason: String) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            val res = staffingRepository.rejectRequest(hospitalId, request, reason, actorLabel)
            _state.update { it.copy(saving = false) }
            res.onSuccess {
                _events.emit(StaffingUiEvent.Message("Replacement request rejected."))
            }.onFailure { err ->
                _events.emit(StaffingUiEvent.Error(err.message ?: "Rejection failed."))
            }
        }
    }

    fun cancelRequest(request: ReplacementRequest, reason: String) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            val res = staffingRepository.cancelRequest(hospitalId, request, reason, actorLabel)
            _state.update { it.copy(saving = false) }
            res.onSuccess {
                _events.emit(StaffingUiEvent.Message("Replacement request cancelled."))
            }.onFailure { err ->
                _events.emit(StaffingUiEvent.Error(err.message ?: "Cancellation failed."))
            }
        }
    }

    fun executeReplacement(request: ReplacementRequest) {
        val st = _state.value
        val replEmp = st.employees.firstOrNull { it.id == request.replacementEmployeeId }
        val shift = st.shifts.firstOrNull { it.id == request.shiftId }
        val orig = st.shiftAssignments.firstOrNull { it.id == request.originalAssignmentId }
        val linkedRoster = request.linkedRosterId?.let { rid -> st.publishedRosters.firstOrNull { it.id == rid } }
        val linkedEntry = request.linkedRosterEntryId?.let { eid -> st.publishedRosterEntries.firstOrNull { it.id == eid } }
        if (replEmp == null || shift == null) {
            viewModelScope.launch { _events.emit(StaffingUiEvent.Error("Employee or shift record missing.")) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            val res = staffingRepository.executeReplacement(
                hospitalId = hospitalId,
                request = request,
                originalAssignment = orig,
                linkedRoster = linkedRoster,
                linkedRosterEntry = linkedEntry,
                replacementEmployee = replEmp,
                shift = shift,
                existingAssignments = st.shiftAssignments,
                rosterEntries = st.publishedRosterEntries,
                holidays = st.holidays,
                policies = st.weeklyOffPolicies,
                rotations = st.rotationPatterns,
                exceptions = st.weeklyOffExceptions,
                actorLabel = actorLabel,
            )
            _state.update { it.copy(saving = false) }
            res.onSuccess {
                _events.emit(StaffingUiEvent.Message("Replacement executed via Phase 12 assignments."))
            }.onFailure { err ->
                _events.emit(StaffingUiEvent.Error(err.message ?: "Execution failed."))
            }
        }
    }

    companion object {
        fun managerFactory(
            hospitalId: String,
            actorLabel: String,
            staffingRepository: StaffingReplacementRepository,
            dutyRosterRepository: DutyRosterRepository?,
            shiftAssignmentRepository: ShiftAssignmentRepository?,
            shiftManagementRepository: ShiftManagementRepository?,
            calendarOffRepository: CalendarOffRepository?,
            employeeRepository: EmployeeManagementRepository?,
            organizationRepository: OrganizationRepository?,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = StaffingViewModel(
                hospitalId = hospitalId,
                actorLabel = actorLabel,
                employeeOnlyMode = false,
                selfEmployeeId = null,
                selfUserId = "",
                staffingRepository = staffingRepository,
                dutyRosterRepository = dutyRosterRepository,
                shiftAssignmentRepository = shiftAssignmentRepository,
                shiftManagementRepository = shiftManagementRepository,
                calendarOffRepository = calendarOffRepository,
                employeeRepository = employeeRepository,
                organizationRepository = organizationRepository,
            ) as T
        }

        fun employeeFactory(
            hospitalId: String,
            selfEmployeeId: String?,
            selfUserId: String,
            staffingRepository: StaffingReplacementRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = StaffingViewModel(
                hospitalId = hospitalId,
                actorLabel = "EMPLOYEE",
                employeeOnlyMode = true,
                selfEmployeeId = selfEmployeeId,
                selfUserId = selfUserId,
                staffingRepository = staffingRepository,
                dutyRosterRepository = null,
                shiftAssignmentRepository = null,
                shiftManagementRepository = null,
                calendarOffRepository = null,
                employeeRepository = null,
                organizationRepository = null,
            ) as T
        }
    }
}
