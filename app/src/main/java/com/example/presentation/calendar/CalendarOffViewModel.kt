package com.example.presentation.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.domain.usecase.CalendarOffPolicy
import com.example.models.CalendarEntityStatus
import com.example.models.CalendarFilter
import com.example.models.CalendarHistoryEntry
import com.example.models.CalendarViewTab
import com.example.models.Department
import com.example.models.Employee
import com.example.models.EmployeeCalendarSummary
import com.example.models.HolidayFormInput
import com.example.models.HolidayRecord
import com.example.models.HolidayType
import com.example.models.ResolvedHoliday
import com.example.models.RotationPattern
import com.example.models.RotationPatternFormInput
import com.example.models.ShiftAssignment
import com.example.models.ShiftCalendarConflict
import com.example.models.WeeklyOffException
import com.example.models.WeeklyOffExceptionFormInput
import com.example.models.WeeklyOffPolicy
import com.example.models.WeeklyOffPolicyFormInput
import com.example.repositories.CalendarOffRepository
import com.example.repositories.EmployeeManagementRepository
import com.example.repositories.OrganizationRepository
import com.example.repositories.ShiftAssignmentRepository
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

sealed interface CalendarScreen {
    data object None : CalendarScreen
    data object Workspace : CalendarScreen
    data class HolidayForm(val editing: HolidayRecord? = null) : CalendarScreen
    data class WeeklyOffForm(val editing: WeeklyOffPolicy? = null) : CalendarScreen
    data class RotationForm(val editing: RotationPattern? = null) : CalendarScreen
    data object ExceptionForm : CalendarScreen
    data object EmployeeCalendar : CalendarScreen
    data class HistoryDialog(val entityType: String, val entityId: String, val title: String) : CalendarScreen
}

sealed interface CalendarUiEvent {
    data class Message(val text: String) : CalendarUiEvent
    data class Error(val text: String) : CalendarUiEvent
}

data class CalendarUiState(
    val screen: CalendarScreen = CalendarScreen.None,
    val activeTab: CalendarViewTab = CalendarViewTab.MONTHLY,
    val hospitalId: String = "",
    val canManage: Boolean = false,
    val employeeOnlyMode: Boolean = false,
    val saving: Boolean = false,
    val todayIso: String = "",
    val selectedMonthIndex: Int = 0, // 0..11
    val filter: CalendarFilter = CalendarFilter(),
    val holidays: List<HolidayRecord> = emptyList(),
    val resolvedYearHolidays: List<ResolvedHoliday> = emptyList(),
    val weeklyOffPolicies: List<WeeklyOffPolicy> = emptyList(),
    val rotationPatterns: List<RotationPattern> = emptyList(),
    val exceptions: List<WeeklyOffException> = emptyList(),
    val shiftAssignments: List<ShiftAssignment> = emptyList(),
    val shiftConflicts: List<ShiftCalendarConflict> = emptyList(),
    val departments: List<Department> = emptyList(),
    val employees: List<Employee> = emptyList(),
    val employeeSummary: EmployeeCalendarSummary = EmployeeCalendarSummary(),
    val selectedHistory: List<CalendarHistoryEntry> = emptyList(),
    val historyTitle: String = "",
    val showHistoryDialog: Boolean = false,
    val errorMessage: String? = null,
    val resolvedSelfDepartmentId: String? = null,
)

class CalendarOffViewModel(
    private val hospitalId: String,
    private val actorLabel: String,
    private val employeeOnlyMode: Boolean,
    private val selfEmployeeId: String?,
    private val selfUserId: String,
    private val selfDepartmentId: String?,
    private val calendarRepository: CalendarOffRepository,
    private val shiftAssignmentRepository: ShiftAssignmentRepository?,
    private val employeeRepository: EmployeeManagementRepository?,
    private val organizationRepository: OrganizationRepository?,
) : ViewModel() {

    private fun currentIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    private fun currentYear(): Int = Calendar.getInstance().get(Calendar.YEAR)
    private fun currentMonth(): Int = Calendar.getInstance().get(Calendar.MONTH)

    private val _state = MutableStateFlow(
        CalendarUiState(
            hospitalId = hospitalId,
            employeeOnlyMode = employeeOnlyMode,
            todayIso = currentIso(),
            selectedMonthIndex = currentMonth(),
            filter = CalendarFilter(year = currentYear()),
            resolvedSelfDepartmentId = selfDepartmentId,
        ),
    )
    val state: StateFlow<CalendarUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<CalendarUiEvent>()
    val events: SharedFlow<CalendarUiEvent> = _events.asSharedFlow()

    private var historyJob: Job? = null

    init {
        if (hospitalId.isNotBlank()) {
            if (employeeOnlyMode) {
                loadEmployeeData()
            } else {
                loadManagerData()
            }
        }
    }

    private fun recompute(st: CalendarUiState): CalendarUiState {
        val empDeptMap = st.employees.associate { it.id to it.departmentId }
        val resolved = CalendarOffPolicy.resolveHolidaysForYear(
            holidays = st.holidays,
            year = st.filter.year,
            includeInactive = !st.employeeOnlyMode,
        )
        val filtered = CalendarOffPolicy.filterResolvedHolidays(resolved, st.filter, empDeptMap)
        val conflicts = if (!st.employeeOnlyMode) {
            CalendarOffPolicy.detectShiftConflicts(
                assignments = st.shiftAssignments,
                holidays = st.holidays,
                policies = st.weeklyOffPolicies,
                rotations = st.rotationPatterns,
                exceptions = st.exceptions,
            )
        } else emptyList()
        val empSummary = if (st.employeeOnlyMode) {
            CalendarOffPolicy.buildEmployeeCalendarSummary(
                employeeId = selfEmployeeId.orEmpty(),
                departmentId = st.resolvedSelfDepartmentId ?: selfDepartmentId,
                todayIso = st.todayIso,
                year = st.filter.year,
                holidays = st.holidays,
                policies = st.weeklyOffPolicies,
                rotations = st.rotationPatterns,
                exceptions = st.exceptions,
            )
        } else st.employeeSummary
        return st.copy(
            resolvedYearHolidays = filtered,
            shiftConflicts = conflicts,
            employeeSummary = empSummary,
        )
    }

    private fun loadEmployeeData() {
        viewModelScope.launch {
            calendarRepository.observeHolidays(hospitalId).collect { list ->
                _state.update { recompute(it.copy(holidays = list)) }
            }
        }
        viewModelScope.launch {
            calendarRepository.observeWeeklyOffPolicies(hospitalId).collect { list ->
                _state.update { recompute(it.copy(weeklyOffPolicies = list)) }
            }
        }
        viewModelScope.launch {
            calendarRepository.observeRotationPatterns(hospitalId).collect { list ->
                _state.update { recompute(it.copy(rotationPatterns = list)) }
            }
        }
        viewModelScope.launch {
            calendarRepository.observeMyExceptions(hospitalId, selfEmployeeId, selfUserId).collect { list ->
                _state.update { recompute(it.copy(exceptions = list)) }
            }
        }
        val empId = selfEmployeeId?.trim().orEmpty()
        if (selfDepartmentId.isNullOrBlank() && empId.isNotBlank() && employeeRepository != null) {
            viewModelScope.launch {
                employeeRepository.observeEmployee(hospitalId, empId).collect { emp ->
                    val deptId = emp?.departmentId?.takeIf { it.isNotBlank() }
                    _state.update { recompute(it.copy(resolvedSelfDepartmentId = deptId)) }
                }
            }
        }
    }

    private fun loadManagerData() {
        viewModelScope.launch {
            val allowed = calendarRepository.fetchCallerCanManage(hospitalId).getOrDefault(false)
            _state.update { it.copy(canManage = allowed) }
        }
        viewModelScope.launch {
            calendarRepository.observeHolidays(hospitalId).collect { list ->
                _state.update { recompute(it.copy(holidays = list)) }
            }
        }
        viewModelScope.launch {
            calendarRepository.observeWeeklyOffPolicies(hospitalId).collect { list ->
                _state.update { recompute(it.copy(weeklyOffPolicies = list)) }
            }
        }
        viewModelScope.launch {
            calendarRepository.observeRotationPatterns(hospitalId).collect { list ->
                _state.update { recompute(it.copy(rotationPatterns = list)) }
            }
        }
        viewModelScope.launch {
            calendarRepository.observeExceptions(hospitalId).collect { list ->
                _state.update { recompute(it.copy(exceptions = list)) }
            }
        }
        shiftAssignmentRepository?.let { repo ->
            viewModelScope.launch {
                repo.observeAssignments(hospitalId).collect { list ->
                    _state.update { recompute(it.copy(shiftAssignments = list)) }
                }
            }
        }
        organizationRepository?.let { repo ->
            viewModelScope.launch {
                repo.observeDepartments(hospitalId).collect { list ->
                    _state.update { it.copy(departments = list.filter { d -> d.active }) }
                }
            }
        }
        employeeRepository?.let { repo ->
            viewModelScope.launch {
                repo.observeEmployees(hospitalId, 200L).collect { list ->
                    _state.update { recompute(it.copy(employees = list.filter { e -> e.isRecordActive() })) }
                }
            }
        }
    }

    fun openWorkspace() {
        if (employeeOnlyMode) return
        _state.update { it.copy(screen = CalendarScreen.Workspace, errorMessage = null) }
    }

    fun openEmployeeCalendar() {
        _state.update { it.copy(screen = CalendarScreen.EmployeeCalendar, errorMessage = null) }
    }

    fun selectTab(tab: CalendarViewTab) {
        _state.update { it.copy(activeTab = tab) }
    }

    fun changeYear(delta: Int) {
        _state.update { st ->
            val next = (st.filter.year + delta).coerceIn(2020, 2099)
            recompute(st.copy(filter = st.filter.copy(year = next)))
        }
    }

    fun changeMonth(delta: Int) {
        _state.update { st ->
            var m = st.selectedMonthIndex + delta
            var y = st.filter.year
            if (m < 0) { m = 11; y -= 1 }
            if (m > 11) { m = 0; y += 1 }
            recompute(st.copy(selectedMonthIndex = m, filter = st.filter.copy(year = y.coerceIn(2020, 2099))))
        }
    }

    fun updateSearch(q: String) { _state.update { recompute(it.copy(filter = it.filter.copy(searchQuery = q))) } }
    fun updateDeptFilter(id: String?) { _state.update { recompute(it.copy(filter = it.filter.copy(departmentId = id))) } }
    fun updateEmpFilter(id: String?) { _state.update { recompute(it.copy(filter = it.filter.copy(employeeId = id))) } }
    fun updateTypeFilter(type: HolidayType?) { _state.update { recompute(it.copy(filter = it.filter.copy(holidayType = type))) } }
    fun toggleActiveOnly() { _state.update { recompute(it.copy(filter = it.filter.copy(activeOnly = !it.filter.activeOnly))) } }

    fun openHolidayForm(editing: HolidayRecord? = null) {
        if (!_state.value.canManage) return
        _state.update { it.copy(screen = CalendarScreen.HolidayForm(editing), errorMessage = null) }
    }

    fun openWeeklyOffForm(editing: WeeklyOffPolicy? = null) {
        if (!_state.value.canManage) return
        _state.update { it.copy(screen = CalendarScreen.WeeklyOffForm(editing), errorMessage = null) }
    }

    fun openRotationForm(editing: RotationPattern? = null) {
        if (!_state.value.canManage) return
        _state.update { it.copy(screen = CalendarScreen.RotationForm(editing), errorMessage = null) }
    }

    fun openExceptionForm() {
        if (!_state.value.canManage) return
        _state.update { it.copy(screen = CalendarScreen.ExceptionForm, errorMessage = null) }
    }

    fun openHistory(entityType: String, entityId: String, title: String) {
        historyJob?.cancel()
        _state.update { it.copy(showHistoryDialog = true, historyTitle = title, selectedHistory = emptyList()) }
        historyJob = viewModelScope.launch {
            calendarRepository.observeEntityHistory(hospitalId, entityType, entityId).collect { list ->
                _state.update { it.copy(selectedHistory = list) }
            }
        }
    }

    fun dismissHistory() {
        historyJob?.cancel()
        _state.update { it.copy(showHistoryDialog = false) }
    }

    fun navigateBack() {
        _state.update { st ->
            when (st.screen) {
                CalendarScreen.None, CalendarScreen.Workspace, CalendarScreen.EmployeeCalendar ->
                    st.copy(screen = CalendarScreen.None, errorMessage = null)
                else -> st.copy(screen = CalendarScreen.Workspace, errorMessage = null)
            }
        }
    }

    fun saveHoliday(editing: HolidayRecord?, input: HolidayFormInput) {
        if (!_state.value.canManage) return
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null) }
            val res = if (editing == null) {
                calendarRepository.createHoliday(hospitalId, input, actorLabel)
            } else {
                calendarRepository.updateHoliday(hospitalId, editing, input, actorLabel)
            }
            res.fold(
                onSuccess = { h ->
                    _state.update { it.copy(saving = false, screen = CalendarScreen.Workspace) }
                    _events.emit(CalendarUiEvent.Message("Saved holiday '${h.name}'."))
                },
                onFailure = { e ->
                    val msg = e.message ?: "Failed to save holiday."
                    _state.update { it.copy(saving = false, errorMessage = msg) }
                    _events.emit(CalendarUiEvent.Error(msg))
                },
            )
        }
    }

    fun toggleHolidayStatus(holiday: HolidayRecord) {
        if (!_state.value.canManage) return
        val target = if (holiday.isActive()) CalendarEntityStatus.INACTIVE else CalendarEntityStatus.ACTIVE
        viewModelScope.launch {
            calendarRepository.setHolidayStatus(hospitalId, holiday, target, "", actorLabel).fold(
                onSuccess = { _events.emit(CalendarUiEvent.Message("${holiday.name} set to ${target.label}.")) },
                onFailure = { e -> _events.emit(CalendarUiEvent.Error(e.message ?: "Status update failed.")) },
            )
        }
    }

    fun saveWeeklyOffPolicy(editing: WeeklyOffPolicy?, input: WeeklyOffPolicyFormInput) {
        if (!_state.value.canManage) return
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null) }
            val res = if (editing == null) {
                calendarRepository.createWeeklyOffPolicy(hospitalId, input, actorLabel)
            } else {
                calendarRepository.updateWeeklyOffPolicy(hospitalId, editing, input, actorLabel)
            }
            res.fold(
                onSuccess = { p ->
                    _state.update { it.copy(saving = false, screen = CalendarScreen.Workspace, activeTab = CalendarViewTab.WEEKLY_OFF) }
                    _events.emit(CalendarUiEvent.Message("Saved weekly-off policy '${p.name}'."))
                },
                onFailure = { e ->
                    val msg = e.message ?: "Failed to save weekly-off policy."
                    _state.update { it.copy(saving = false, errorMessage = msg) }
                    _events.emit(CalendarUiEvent.Error(msg))
                },
            )
        }
    }

    fun saveRotationPattern(editing: RotationPattern?, input: RotationPatternFormInput) {
        if (!_state.value.canManage) return
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null) }
            val res = if (editing == null) {
                calendarRepository.createRotationPattern(hospitalId, input, actorLabel)
            } else {
                calendarRepository.updateRotationPattern(hospitalId, editing, input, actorLabel)
            }
            res.fold(
                onSuccess = { r ->
                    _state.update { it.copy(saving = false, screen = CalendarScreen.Workspace, activeTab = CalendarViewTab.ROTATIONS) }
                    _events.emit(CalendarUiEvent.Message("Saved rotation pattern '${r.name}'."))
                },
                onFailure = { e ->
                    val msg = e.message ?: "Failed to save rotation pattern."
                    _state.update { it.copy(saving = false, errorMessage = msg) }
                    _events.emit(CalendarUiEvent.Error(msg))
                },
            )
        }
    }

    fun saveException(input: WeeklyOffExceptionFormInput) {
        if (!_state.value.canManage) return
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null) }
            calendarRepository.createWeeklyOffException(hospitalId, input, actorLabel).fold(
                onSuccess = {
                    _state.update { it.copy(saving = false, screen = CalendarScreen.Workspace, activeTab = CalendarViewTab.EXCEPTIONS) }
                    _events.emit(CalendarUiEvent.Message("Recorded temporary weekly-off exception."))
                },
                onFailure = { e ->
                    val msg = e.message ?: "Failed to record exception."
                    _state.update { it.copy(saving = false, errorMessage = msg) }
                    _events.emit(CalendarUiEvent.Error(msg))
                },
            )
        }
    }

    companion object {
        fun provideManagerFactory(
            hospitalId: String,
            actorLabel: String,
            calendarRepository: CalendarOffRepository,
            shiftAssignmentRepository: ShiftAssignmentRepository,
            employeeRepository: EmployeeManagementRepository,
            organizationRepository: OrganizationRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = CalendarOffViewModel(
                hospitalId = hospitalId,
                actorLabel = actorLabel,
                employeeOnlyMode = false,
                selfEmployeeId = null,
                selfUserId = "",
                selfDepartmentId = null,
                calendarRepository = calendarRepository,
                shiftAssignmentRepository = shiftAssignmentRepository,
                employeeRepository = employeeRepository,
                organizationRepository = organizationRepository,
            ) as T
        }

        fun provideEmployeeFactory(
            hospitalId: String,
            selfEmployeeId: String?,
            selfUserId: String,
            selfDepartmentId: String?,
            actorLabel: String,
            calendarRepository: CalendarOffRepository,
            employeeRepository: EmployeeManagementRepository? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = CalendarOffViewModel(
                hospitalId = hospitalId,
                actorLabel = actorLabel,
                employeeOnlyMode = true,
                selfEmployeeId = selfEmployeeId,
                selfUserId = selfUserId,
                selfDepartmentId = selfDepartmentId,
                calendarRepository = calendarRepository,
                shiftAssignmentRepository = null,
                employeeRepository = employeeRepository,
                organizationRepository = null,
            ) as T
        }
    }
}
