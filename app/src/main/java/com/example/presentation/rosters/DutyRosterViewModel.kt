package com.example.presentation.rosters

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.domain.usecase.DutyRosterPolicy
import com.example.models.BulkDutyExecutionResult
import com.example.models.BulkDutyPreviewItem
import com.example.models.ConflictReviewDecision
import com.example.models.Department
import com.example.models.Designation
import com.example.models.DutyEntryFormInput
import com.example.models.DutyEntryStatus
import com.example.models.DutyPublishValidationSummary
import com.example.models.DutyRoster
import com.example.models.DutyRosterCalendarMode
import com.example.models.DutyRosterEntry
import com.example.models.DutyRosterFilter
import com.example.models.DutyRosterFormInput
import com.example.models.DutyRosterHistoryEntry
import com.example.models.DutyRosterStatsSummary
import com.example.models.DutyRosterStatus
import com.example.models.Employee
import com.example.models.EmployeeDutyRosterSummary
import com.example.models.HolidayRecord
import com.example.models.RotationPattern
import com.example.models.RosterWorkspaceTab
import com.example.models.ShiftAssignment
import com.example.models.ShiftDefinition
import com.example.models.WeekdayOption
import com.example.models.WeeklyOffException
import com.example.models.WeeklyOffPolicy
import com.example.repositories.CalendarOffRepository
import com.example.repositories.DutyRosterRepository
import com.example.repositories.EmployeeManagementRepository
import com.example.repositories.OrganizationRepository
import com.example.repositories.ShiftAssignmentRepository
import com.example.repositories.ShiftManagementRepository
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

sealed interface DutyRosterScreen {
    data object None : DutyRosterScreen
    data object Workspace : DutyRosterScreen
    data class RosterForm(val editing: DutyRoster? = null) : DutyRosterScreen
    data class ScheduleEntryForm(val roster: DutyRoster, val preselectedDateIso: String? = null) : DutyRosterScreen
    data class BulkSchedule(val roster: DutyRoster) : DutyRosterScreen
    data class ConflictReview(val roster: DutyRoster) : DutyRosterScreen
    data class PublishPreview(val roster: DutyRoster) : DutyRosterScreen
    data object EmployeeRoster : DutyRosterScreen
}

sealed interface DutyRosterUiEvent {
    data class Message(val text: String) : DutyRosterUiEvent
    data class Error(val text: String) : DutyRosterUiEvent
}

data class DutyRosterUiState(
    val screen: DutyRosterScreen = DutyRosterScreen.None,
    val activeTab: RosterWorkspaceTab = RosterWorkspaceTab.ROSTERS,
    val calendarMode: DutyRosterCalendarMode = DutyRosterCalendarMode.MONTHLY,
    val hospitalId: String = "",
    val canManage: Boolean = false,
    val employeeOnlyMode: Boolean = false,
    val saving: Boolean = false,
    val todayIso: String = "",
    val anchorDateIso: String = "",
    val filter: DutyRosterFilter = DutyRosterFilter(),
    val rosters: List<DutyRoster> = emptyList(),
    val selectedRosterId: String? = null,
    val entries: List<DutyRosterEntry> = emptyList(),
    val filteredEntries: List<DutyRosterEntry> = emptyList(),
    val history: List<DutyRosterHistoryEntry> = emptyList(),
    val showHistoryDialog: Boolean = false,
    val historyTitle: String = "",
    val departments: List<Department> = emptyList(),
    val designations: List<Designation> = emptyList(),
    val employees: List<Employee> = emptyList(),
    val shifts: List<ShiftDefinition> = emptyList(),
    val shiftAssignments: List<ShiftAssignment> = emptyList(),
    val holidays: List<HolidayRecord> = emptyList(),
    val weeklyOffPolicies: List<WeeklyOffPolicy> = emptyList(),
    val rotationPatterns: List<RotationPattern> = emptyList(),
    val weeklyOffExceptions: List<WeeklyOffException> = emptyList(),
    val stats: DutyRosterStatsSummary = DutyRosterStatsSummary(),
    val publishSummary: DutyPublishValidationSummary = DutyPublishValidationSummary(),
    val bulkPreview: List<BulkDutyPreviewItem> = emptyList(),
    val bulkResult: BulkDutyExecutionResult? = null,
    val employeeSummary: EmployeeDutyRosterSummary = EmployeeDutyRosterSummary(),
    val errorMessage: String? = null,
) {
    val selectedRoster: DutyRoster? get() = rosters.firstOrNull { it.id == selectedRosterId }
    val activeShifts: List<ShiftDefinition> get() = shifts.filter { it.active }
    val activeEmployees: List<Employee> get() = employees.filter { it.isRecordActive() }
    val pendingConflicts: List<DutyRosterEntry> get() = entries.filter { it.hasConflict() && it.isScheduled() }
}

class DutyRosterViewModel(
    private val hospitalId: String,
    private val actorLabel: String,
    private val employeeOnlyMode: Boolean,
    private val selfEmployeeId: String?,
    private val selfUserId: String,
    private val rosterRepository: DutyRosterRepository,
    private val shiftAssignmentRepository: ShiftAssignmentRepository?,
    private val shiftManagementRepository: ShiftManagementRepository?,
    private val calendarOffRepository: CalendarOffRepository?,
    private val employeeRepository: EmployeeManagementRepository?,
    private val organizationRepository: OrganizationRepository?,
) : ViewModel() {

    private fun currentIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    private fun currentCal(): Calendar = Calendar.getInstance()

    private val _state = MutableStateFlow(
        DutyRosterUiState(
            hospitalId = hospitalId,
            employeeOnlyMode = employeeOnlyMode,
            todayIso = currentIso(),
            anchorDateIso = currentIso(),
            filter = DutyRosterFilter(
                month = currentCal().get(Calendar.MONTH) + 1,
                year = currentCal().get(Calendar.YEAR),
            ),
        ),
    )
    val state: StateFlow<DutyRosterUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<DutyRosterUiEvent>()
    val events: SharedFlow<DutyRosterUiEvent> = _events.asSharedFlow()

    private var entriesJob: Job? = null
    private var historyJob: Job? = null
    private val employeeEntriesByRoster = mutableMapOf<String, List<DutyRosterEntry>>()
    private val employeeEntryJobs = mutableMapOf<String, Job>()

    init {
        if (hospitalId.isNotBlank()) {
            if (employeeOnlyMode) {
                loadEmployeeData()
            } else {
                loadManagerData()
            }
        }
    }

    private fun recompute(st: DutyRosterUiState): DutyRosterUiState {
        val filtered = DutyRosterPolicy.filterEntries(st.entries, st.filter)
        val roster = st.selectedRoster
        val activeEmpCount = if (roster?.departmentId.isNullOrBlank()) {
            st.activeEmployees.size
        } else {
            st.activeEmployees.count { it.departmentId == roster.departmentId }
        }
        val stats = DutyRosterPolicy.computeStats(
            roster = roster,
            entries = st.entries,
            activeEmployeeCount = activeEmpCount,
            year = roster?.rosterYear ?: st.filter.year,
            month = roster?.rosterMonth ?: st.filter.month,
        )
        val activeAssignmentIds = st.shiftAssignments.filter { it.isActive() }.map { it.id }.toSet()
        val readiness = if (roster != null) {
            DutyRosterPolicy.evaluatePublishReadiness(roster, st.entries, activeAssignmentIds)
        } else DutyPublishValidationSummary()
        return st.copy(
            filteredEntries = filtered,
            stats = stats,
            publishSummary = readiness,
        )
    }

    private fun loadEmployeeData() {
        viewModelScope.launch {
            rosterRepository.observePublishedRosters(hospitalId).collect { published ->
                _state.update { it.copy(rosters = published) }
                // Observe own entries for up to 12 most recent published rosters (Spark read budget).
                val targetIds = published.take(12).map { it.id }.toSet()
                val stale = employeeEntryJobs.keys.filter { it !in targetIds }
                stale.forEach { id ->
                    employeeEntryJobs.remove(id)?.cancel()
                    employeeEntriesByRoster.remove(id)
                }
                for (r in published.take(12)) {
                    if (r.id !in employeeEntryJobs) {
                        employeeEntryJobs[r.id] = viewModelScope.launch {
                            rosterRepository.observeMyRosterEntries(hospitalId, r.id, selfEmployeeId, selfUserId)
                                .collect { list ->
                                    employeeEntriesByRoster[r.id] = list
                                    val all = employeeEntriesByRoster.values.flatten()
                                    val summary = DutyRosterPolicy.buildEmployeeSummary(
                                        publishedRosters = _state.value.rosters,
                                        publishedEntries = all,
                                        todayIso = _state.value.todayIso,
                                    )
                                    _state.update { it.copy(entries = all, employeeSummary = summary) }
                                }
                        }
                    }
                }
                val all = employeeEntriesByRoster.values.flatten()
                _state.update {
                    it.copy(
                        employeeSummary = DutyRosterPolicy.buildEmployeeSummary(published, all, it.todayIso),
                    )
                }
            }
        }
        calendarOffRepository?.let { repo ->
            viewModelScope.launch { repo.observeHolidays(hospitalId).collect { list -> _state.update { it.copy(holidays = list) } } }
            viewModelScope.launch { repo.observeWeeklyOffPolicies(hospitalId).collect { list -> _state.update { it.copy(weeklyOffPolicies = list) } } }
            viewModelScope.launch { repo.observeRotationPatterns(hospitalId).collect { list -> _state.update { it.copy(rotationPatterns = list) } } }
            viewModelScope.launch { repo.observeMyExceptions(hospitalId, selfEmployeeId, selfUserId).collect { list -> _state.update { it.copy(weeklyOffExceptions = list) } } }
        }
    }

    private fun loadManagerData() {
        viewModelScope.launch {
            val allowed = rosterRepository.fetchCallerCanManage(hospitalId).getOrDefault(false)
            _state.update { it.copy(canManage = allowed) }
        }
        viewModelScope.launch {
            rosterRepository.observeRosters(hospitalId).collect { list ->
                val currentSel = _state.value.selectedRosterId
                val nextSel = currentSel?.takeIf { id -> list.any { it.id == id } } ?: list.firstOrNull()?.id
                _state.update { recompute(it.copy(rosters = list, selectedRosterId = nextSel)) }
                if (nextSel != null && nextSel != currentSel) {
                    subscribeRosterEntries(nextSel)
                } else if (nextSel == null) {
                    entriesJob?.cancel()
                    _state.update { recompute(it.copy(entries = emptyList())) }
                }
            }
        }
        shiftAssignmentRepository?.let { repo ->
            viewModelScope.launch {
                repo.observeAssignments(hospitalId).collect { list ->
                    _state.update { recompute(it.copy(shiftAssignments = list)) }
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
                    _state.update { recompute(it.copy(employees = list)) }
                }
            }
        }
    }

    private fun subscribeRosterEntries(rosterId: String) {
        entriesJob?.cancel()
        entriesJob = viewModelScope.launch {
            rosterRepository.observeRosterEntries(hospitalId, rosterId).collect { list ->
                _state.update { recompute(it.copy(entries = list)) }
            }
        }
    }

    fun openWorkspace() {
        if (employeeOnlyMode) return
        _state.update { it.copy(screen = DutyRosterScreen.Workspace, errorMessage = null) }
    }

    fun openEmployeeRoster() {
        _state.update { it.copy(screen = DutyRosterScreen.EmployeeRoster, errorMessage = null) }
    }

    fun closeModule() {
        _state.update { it.copy(screen = DutyRosterScreen.None, errorMessage = null) }
    }

    fun navigateBack() {
        val current = _state.value.screen
        if (current is DutyRosterScreen.Workspace || current is DutyRosterScreen.EmployeeRoster) {
            closeModule()
        } else {
            _state.update { it.copy(screen = DutyRosterScreen.Workspace, errorMessage = null, bulkPreview = emptyList(), bulkResult = null) }
        }
    }

    fun selectTab(tab: RosterWorkspaceTab) { _state.update { it.copy(activeTab = tab) } }
    fun selectCalendarMode(mode: DutyRosterCalendarMode) { _state.update { it.copy(calendarMode = mode) } }

    fun selectRoster(rosterId: String) {
        val r = _state.value.rosters.firstOrNull { it.id == rosterId } ?: return
        val newAnchor = String.format(Locale.US, "%04d-%02d-01", r.rosterYear, r.rosterMonth)
        _state.update {
            recompute(
                it.copy(
                    selectedRosterId = rosterId,
                    anchorDateIso = newAnchor,
                    filter = it.filter.copy(month = r.rosterMonth, year = r.rosterYear),
                ),
            )
        }
        subscribeRosterEntries(rosterId)
    }

    fun updateFilter(transform: (DutyRosterFilter) -> DutyRosterFilter) {
        _state.update { recompute(it.copy(filter = transform(it.filter))) }
    }

    fun shiftAnchorMonth(delta: Int) {
        _state.update { st ->
            val cal = Calendar.getInstance().apply {
                set(Calendar.YEAR, st.filter.year)
                set(Calendar.MONTH, st.filter.month - 1)
                set(Calendar.DAY_OF_MONTH, 1)
                add(Calendar.MONTH, delta)
            }
            val y = cal.get(Calendar.YEAR).coerceIn(2020, 2099)
            val m = cal.get(Calendar.MONTH) + 1
            recompute(
                st.copy(
                    anchorDateIso = String.format(Locale.US, "%04d-%02d-01", y, m),
                    filter = st.filter.copy(month = m, year = y),
                ),
            )
        }
    }

    fun openRosterForm(editing: DutyRoster? = null) {
        if (!_state.value.canManage) return
        _state.update { it.copy(screen = DutyRosterScreen.RosterForm(editing), errorMessage = null) }
    }

    fun openScheduleEntryForm(roster: DutyRoster, dateIso: String? = null) {
        if (!_state.value.canManage) return
        _state.update { it.copy(screen = DutyRosterScreen.ScheduleEntryForm(roster, dateIso), errorMessage = null) }
    }

    fun openBulkSchedule(roster: DutyRoster) {
        if (!_state.value.canManage) return
        _state.update {
            it.copy(
                screen = DutyRosterScreen.BulkSchedule(roster),
                bulkPreview = emptyList(),
                bulkResult = null,
                errorMessage = null,
            )
        }
    }

    fun openConflictReview(roster: DutyRoster) {
        if (!_state.value.canManage) return
        _state.update { it.copy(screen = DutyRosterScreen.ConflictReview(roster), errorMessage = null) }
    }

    fun openPublishPreview(roster: DutyRoster) {
        if (!_state.value.canManage) return
        _state.update { recompute(it.copy(screen = DutyRosterScreen.PublishPreview(roster), errorMessage = null)) }
    }

    fun openHistory(roster: DutyRoster) {
        historyJob?.cancel()
        _state.update { it.copy(showHistoryDialog = true, historyTitle = "${roster.name} (${roster.periodKey()})", history = emptyList()) }
        historyJob = viewModelScope.launch {
            rosterRepository.observeRosterHistory(hospitalId, roster.id).collect { list ->
                _state.update { it.copy(history = list) }
            }
        }
    }

    fun dismissHistory() {
        historyJob?.cancel()
        _state.update { it.copy(showHistoryDialog = false) }
    }

    fun saveRoster(editing: DutyRoster?, input: DutyRosterFormInput) {
        if (!_state.value.canManage) return
        val deptName = _state.value.departments.firstOrNull { it.id == input.departmentId }?.name ?: "All Departments"
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null) }
            val result = if (editing == null) {
                rosterRepository.createRoster(hospitalId, input, deptName, actorLabel)
            } else {
                rosterRepository.updateDraftRoster(hospitalId, editing, input, deptName, actorLabel)
            }
            result.fold(
                onSuccess = { saved ->
                    _state.update { it.copy(saving = false, selectedRosterId = saved.id, screen = DutyRosterScreen.Workspace) }
                    subscribeRosterEntries(saved.id)
                    _events.emit(DutyRosterUiEvent.Message(if (editing == null) "Draft duty roster created." else "Draft duty roster updated."))
                },
                onFailure = { e ->
                    val msg = e.message ?: "Failed to save roster."
                    _state.update { it.copy(saving = false, errorMessage = msg) }
                    _events.emit(DutyRosterUiEvent.Error(msg))
                },
            )
        }
    }

    fun scheduleSingleEntry(roster: DutyRoster, input: DutyEntryFormInput, revisionReason: String? = null) {
        if (!_state.value.canManage) return
        val st = _state.value
        val emp = st.activeEmployees.firstOrNull { it.id == input.employeeId }
        val shift = st.activeShifts.firstOrNull { it.id == input.shiftId }
        if (emp == null || shift == null) {
            _state.update { it.copy(errorMessage = "Select an active employee and active shift.") }
            return
        }
        val dept = st.departments.firstOrNull { it.id == emp.departmentId }
        val desig = st.designations.firstOrNull { it.id == emp.designationId }
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null) }
            rosterRepository.scheduleEntry(
                hospitalId = hospitalId,
                roster = roster,
                input = input,
                employee = emp,
                department = dept,
                designation = desig,
                shift = shift,
                existingAssignments = st.shiftAssignments,
                holidays = st.holidays,
                policies = st.weeklyOffPolicies,
                rotations = st.rotationPatterns,
                exceptions = st.weeklyOffExceptions,
                actorLabel = actorLabel,
                revisionReason = revisionReason,
            ).fold(
                onSuccess = {
                    _state.update { it.copy(saving = false, screen = DutyRosterScreen.Workspace) }
                    _events.emit(DutyRosterUiEvent.Message("Duty scheduled for ${emp.employeeCode}."))
                },
                onFailure = { e ->
                    val msg = e.message ?: "Failed to schedule duty."
                    _state.update { it.copy(saving = false, errorMessage = msg) }
                    _events.emit(DutyRosterUiEvent.Error(msg))
                },
            )
        }
    }

    fun previewBulk(
        roster: DutyRoster,
        employeeIds: Set<String>,
        shiftId: String,
        startDateIso: String,
        endDateIso: String,
        weekdays: Set<WeekdayOption>,
    ) {
        val st = _state.value
        val emps = st.activeEmployees.filter { it.id in employeeIds }
        val shift = st.activeShifts.firstOrNull { it.id == shiftId }
        val dates = DutyRosterPolicy.expandRecurringDates(startDateIso, endDateIso, weekdays)
        if (emps.isEmpty() || shift == null || dates.isEmpty()) {
            _state.update { it.copy(errorMessage = "Select employee(s), an active shift, and a valid date range.") }
            return
        }
        val preview = DutyRosterPolicy.buildBulkPreview(
            hospitalId = hospitalId,
            roster = roster,
            employees = emps,
            departmentsById = st.departments.associateBy { it.id },
            shift = shift,
            dates = dates,
            existingAssignments = st.shiftAssignments,
            holidays = st.holidays,
            policies = st.weeklyOffPolicies,
            rotations = st.rotationPatterns,
            exceptions = st.weeklyOffExceptions,
        )
        _state.update { it.copy(bulkPreview = preview, bulkResult = null, errorMessage = null) }
    }

    fun executeBulk(
        roster: DutyRoster,
        employeeIds: Set<String>,
        shiftId: String,
        startDateIso: String,
        endDateIso: String,
        weekdays: Set<WeekdayOption>,
        confirmConflictExceptions: Boolean,
        conflictReason: String,
    ) {
        if (!_state.value.canManage) return
        val st = _state.value
        val emps = st.activeEmployees.filter { it.id in employeeIds }
        val shift = st.activeShifts.firstOrNull { it.id == shiftId } ?: return
        val dates = DutyRosterPolicy.expandRecurringDates(startDateIso, endDateIso, weekdays)
        if (emps.isEmpty() || dates.isEmpty()) return

        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null) }
            rosterRepository.bulkScheduleEntries(
                hospitalId = hospitalId,
                roster = roster,
                employees = emps,
                departmentsById = st.departments.associateBy { it.id },
                designationsById = st.designations.associateBy { it.id },
                shift = shift,
                dates = dates,
                existingAssignments = st.shiftAssignments,
                holidays = st.holidays,
                policies = st.weeklyOffPolicies,
                rotations = st.rotationPatterns,
                exceptions = st.weeklyOffExceptions,
                confirmConflictExceptions = confirmConflictExceptions,
                conflictReason = conflictReason,
                actorLabel = actorLabel,
            ).fold(
                onSuccess = { res ->
                    _state.update { it.copy(saving = false, bulkResult = res) }
                    _events.emit(DutyRosterUiEvent.Message("Bulk complete: ${res.successCount} scheduled, ${res.failureCount} failed."))
                },
                onFailure = { e ->
                    val msg = e.message ?: "Bulk scheduling failed."
                    _state.update { it.copy(saving = false, errorMessage = msg) }
                    _events.emit(DutyRosterUiEvent.Error(msg))
                },
            )
        }
    }

    fun cancelEntry(roster: DutyRoster, entry: DutyRosterEntry, reason: String) {
        if (!_state.value.canManage) return
        val assignment = _state.value.shiftAssignments.firstOrNull { it.id == entry.assignmentId }
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null) }
            rosterRepository.cancelRosterEntry(hospitalId, roster, entry, assignment, reason, actorLabel).fold(
                onSuccess = {
                    _state.update { it.copy(saving = false) }
                    _events.emit(DutyRosterUiEvent.Message("Duty entry cancelled."))
                },
                onFailure = { e ->
                    val msg = e.message ?: "Cancel failed."
                    _state.update { it.copy(saving = false, errorMessage = msg) }
                    _events.emit(DutyRosterUiEvent.Error(msg))
                },
            )
        }
    }

    fun reviewConflict(roster: DutyRoster, entry: DutyRosterEntry, decision: ConflictReviewDecision, reason: String) {
        if (!_state.value.canManage) return
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null) }
            rosterRepository.reviewEntryConflict(hospitalId, roster, entry, decision, reason, actorLabel).fold(
                onSuccess = {
                    _state.update { it.copy(saving = false) }
                    _events.emit(DutyRosterUiEvent.Message("Conflict marked ${decision.label}."))
                },
                onFailure = { e ->
                    val msg = e.message ?: "Review failed."
                    _state.update { it.copy(saving = false, errorMessage = msg) }
                    _events.emit(DutyRosterUiEvent.Error(msg))
                },
            )
        }
    }

    fun publishRoster(roster: DutyRoster) {
        if (!_state.value.canManage) return
        val st = _state.value
        val activeAssignmentIds = st.shiftAssignments.filter { it.isActive() }.map { it.id }.toSet()
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null) }
            rosterRepository.publishRoster(hospitalId, roster, st.entries, activeAssignmentIds, actorLabel).fold(
                onSuccess = {
                    _state.update { it.copy(saving = false, screen = DutyRosterScreen.Workspace) }
                    _events.emit(DutyRosterUiEvent.Message("Roster published and employees notified."))
                },
                onFailure = { e ->
                    val msg = e.message ?: "Publish failed."
                    _state.update { it.copy(saving = false, errorMessage = msg) }
                    _events.emit(DutyRosterUiEvent.Error(msg))
                },
            )
        }
    }

    fun reviseRoster(roster: DutyRoster, reason: String) {
        if (!_state.value.canManage) return
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null) }
            rosterRepository.revisePublishedRoster(hospitalId, roster, reason, actorLabel).fold(
                onSuccess = { rev ->
                    _state.update { it.copy(saving = false) }
                    _events.emit(DutyRosterUiEvent.Message("Opened revision ${rev.revision}."))
                },
                onFailure = { e ->
                    val msg = e.message ?: "Revision failed."
                    _state.update { it.copy(saving = false, errorMessage = msg) }
                    _events.emit(DutyRosterUiEvent.Error(msg))
                },
            )
        }
    }

    fun archiveRoster(roster: DutyRoster, reason: String) {
        if (!_state.value.canManage) return
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null) }
            rosterRepository.archiveRoster(hospitalId, roster, reason, actorLabel).fold(
                onSuccess = {
                    _state.update { it.copy(saving = false) }
                    _events.emit(DutyRosterUiEvent.Message("Roster archived (history preserved)."))
                },
                onFailure = { e ->
                    val msg = e.message ?: "Archive failed."
                    _state.update { it.copy(saving = false, errorMessage = msg) }
                    _events.emit(DutyRosterUiEvent.Error(msg))
                },
            )
        }
    }

    companion object {
        fun provideManagerFactory(
            hospitalId: String,
            actorLabel: String,
            rosterRepository: DutyRosterRepository,
            shiftAssignmentRepository: ShiftAssignmentRepository,
            shiftManagementRepository: ShiftManagementRepository,
            calendarOffRepository: CalendarOffRepository,
            employeeRepository: EmployeeManagementRepository,
            organizationRepository: OrganizationRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = DutyRosterViewModel(
                hospitalId = hospitalId,
                actorLabel = actorLabel,
                employeeOnlyMode = false,
                selfEmployeeId = null,
                selfUserId = "",
                rosterRepository = rosterRepository,
                shiftAssignmentRepository = shiftAssignmentRepository,
                shiftManagementRepository = shiftManagementRepository,
                calendarOffRepository = calendarOffRepository,
                employeeRepository = employeeRepository,
                organizationRepository = organizationRepository,
            ) as T
        }

        fun provideEmployeeFactory(
            hospitalId: String,
            selfEmployeeId: String?,
            selfUserId: String,
            actorLabel: String,
            rosterRepository: DutyRosterRepository,
            calendarOffRepository: CalendarOffRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = DutyRosterViewModel(
                hospitalId = hospitalId,
                actorLabel = actorLabel,
                employeeOnlyMode = true,
                selfEmployeeId = selfEmployeeId,
                selfUserId = selfUserId,
                rosterRepository = rosterRepository,
                shiftAssignmentRepository = null,
                shiftManagementRepository = null,
                calendarOffRepository = calendarOffRepository,
                employeeRepository = null,
                organizationRepository = null,
            ) as T
        }
    }
}
