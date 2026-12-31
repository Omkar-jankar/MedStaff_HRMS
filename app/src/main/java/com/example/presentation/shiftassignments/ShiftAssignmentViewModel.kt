package com.example.presentation.shiftassignments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.domain.usecase.ShiftAssignmentPolicy
import com.example.models.BulkAssignmentResult
import com.example.models.Department
import com.example.models.Employee
import com.example.models.EmployeeShiftScheduleSummary
import com.example.models.ShiftAssignment
import com.example.models.ShiftAssignmentFilter
import com.example.models.ShiftAssignmentFormInput
import com.example.models.ShiftAssignmentHistoryEntry
import com.example.models.ShiftAssignmentStatus
import com.example.models.ShiftAssignmentType
import com.example.models.ShiftCalendarViewMode
import com.example.models.ShiftDefinition
import com.example.models.ShiftScheduleGrouping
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
import java.util.Date
import java.util.Locale

sealed interface ShiftAssignmentScreen {
    data object None : ShiftAssignmentScreen
    data object Workspace : ShiftAssignmentScreen
    data class Form(val editingAssignment: ShiftAssignment? = null, val preselectedDateIso: String? = null) : ShiftAssignmentScreen
    data object BulkAssign : ShiftAssignmentScreen
    data object Calendar : ShiftAssignmentScreen
    data object EmployeeSchedule : ShiftAssignmentScreen
    data class History(val assignmentId: String) : ShiftAssignmentScreen
}

data class ShiftAssignmentUiState(
    val screen: ShiftAssignmentScreen = ShiftAssignmentScreen.None,
    val hospitalId: String = "",
    val canManage: Boolean = false,
    val employeeOnlyMode: Boolean = false,
    val saving: Boolean = false,
    val todayIso: String = "",
    val anchorDateIso: String = "",
    val calendarMode: ShiftCalendarViewMode = ShiftCalendarViewMode.WEEKLY,
    val calendarGrouping: ShiftScheduleGrouping = ShiftScheduleGrouping.EMPLOYEE,
    val assignments: List<ShiftAssignment> = emptyList(),
    val filteredAssignments: List<ShiftAssignment> = emptyList(),
    val filter: ShiftAssignmentFilter = ShiftAssignmentFilter(),
    val activeEmployees: List<Employee> = emptyList(),
    val activeShifts: List<ShiftDefinition> = emptyList(),
    val departments: List<Department> = emptyList(),
    val employeeSummary: EmployeeShiftScheduleSummary = EmployeeShiftScheduleSummary(),
    val selectedHistory: List<ShiftAssignmentHistoryEntry> = emptyList(),
    val bulkResult: BulkAssignmentResult? = null,
    val errorMessage: String? = null,
) {
    fun assignmentById(id: String): ShiftAssignment? = assignments.firstOrNull { it.id == id }
}

sealed interface ShiftAssignmentUiEvent {
    data class Message(val text: String) : ShiftAssignmentUiEvent
    data class Error(val text: String) : ShiftAssignmentUiEvent
}

class ShiftAssignmentViewModel(
    private val hospitalId: String,
    private val actorLabel: String,
    private val employeeOnlyMode: Boolean,
    private val selfEmployeeId: String?,
    private val selfUserId: String,
    private val assignmentRepository: ShiftAssignmentRepository,
    private val shiftRepository: ShiftManagementRepository?,
    private val employeeRepository: EmployeeManagementRepository?,
    private val organizationRepository: OrganizationRepository?,
) : ViewModel() {

    private fun currentDateIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private val _state = MutableStateFlow(
        ShiftAssignmentUiState(
            hospitalId = hospitalId,
            employeeOnlyMode = employeeOnlyMode,
            todayIso = currentDateIso(),
            anchorDateIso = currentDateIso(),
        ),
    )
    val state: StateFlow<ShiftAssignmentUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<ShiftAssignmentUiEvent>()
    val events: SharedFlow<ShiftAssignmentUiEvent> = _events.asSharedFlow()

    private var historyJob: Job? = null

    init {
        if (hospitalId.isNotBlank()) {
            if (employeeOnlyMode) {
                observeSelfSchedule()
            } else {
                loadManagerData()
            }
        }
    }

    private fun observeSelfSchedule() {
        viewModelScope.launch {
            assignmentRepository.observeMyAssignments(hospitalId, selfEmployeeId, selfUserId).collect { list ->
                val today = currentDateIso()
                _state.update { st ->
                    st.copy(
                        todayIso = today,
                        assignments = list,
                        filteredAssignments = list,
                        employeeSummary = ShiftAssignmentPolicy.buildEmployeeScheduleSummary(list, today),
                    )
                }
            }
        }
    }

    private fun loadManagerData() {
        viewModelScope.launch {
            val canManage = assignmentRepository.fetchCallerCanManage(hospitalId).getOrDefault(false)
            _state.update { it.copy(canManage = canManage) }
        }
        viewModelScope.launch {
            assignmentRepository.observeAssignments(hospitalId).collect { list ->
                _state.update { st ->
                    st.copy(
                        assignments = list,
                        filteredAssignments = ShiftAssignmentPolicy.filterAssignments(list, st.filter),
                    )
                }
            }
        }
        shiftRepository?.let { repo ->
            viewModelScope.launch {
                repo.observeShifts(hospitalId).collect { list ->
                    _state.update { it.copy(activeShifts = list.filter { s -> s.active }) }
                }
            }
        }
        employeeRepository?.let { repo ->
            viewModelScope.launch {
                repo.observeEmployees(hospitalId, 200L).collect { list ->
                    _state.update { it.copy(activeEmployees = list.filter { e -> e.isRecordActive() }) }
                }
            }
        }
        organizationRepository?.let { repo ->
            viewModelScope.launch {
                repo.observeDepartments(hospitalId, 200L).collect { list ->
                    _state.update { it.copy(departments = list) }
                }
            }
        }
    }

    fun openWorkspace() {
        if (employeeOnlyMode) {
            _state.update { it.copy(screen = ShiftAssignmentScreen.EmployeeSchedule, errorMessage = null) }
        } else {
            _state.update { it.copy(screen = ShiftAssignmentScreen.Workspace, errorMessage = null) }
        }
    }

    fun openEmployeeSchedule() {
        _state.update { it.copy(screen = ShiftAssignmentScreen.EmployeeSchedule, errorMessage = null) }
    }

    fun openCreateForm(preselectedDateIso: String? = null) {
        if (employeeOnlyMode || !_state.value.canManage) return
        _state.update { it.copy(screen = ShiftAssignmentScreen.Form(null, preselectedDateIso), errorMessage = null) }
    }

    fun openEditForm(assignment: ShiftAssignment) {
        if (employeeOnlyMode || !_state.value.canManage || !assignment.isActive()) return
        _state.update { it.copy(screen = ShiftAssignmentScreen.Form(assignment, null), errorMessage = null) }
    }

    fun openBulkAssign() {
        if (employeeOnlyMode || !_state.value.canManage) return
        _state.update { it.copy(screen = ShiftAssignmentScreen.BulkAssign, bulkResult = null, errorMessage = null) }
    }

    fun openCalendar() {
        _state.update { it.copy(screen = ShiftAssignmentScreen.Calendar, errorMessage = null) }
    }

    fun openHistory(assignmentId: String) {
        _state.update { it.copy(screen = ShiftAssignmentScreen.History(assignmentId), errorMessage = null) }
        historyJob?.cancel()
        historyJob = viewModelScope.launch {
            assignmentRepository.observeAssignmentHistory(hospitalId, assignmentId).collect { list ->
                _state.update { it.copy(selectedHistory = list) }
            }
        }
    }

    fun navigateBack() {
        val next = when (_state.value.screen) {
            is ShiftAssignmentScreen.History -> if (employeeOnlyMode) ShiftAssignmentScreen.EmployeeSchedule else ShiftAssignmentScreen.Workspace
            is ShiftAssignmentScreen.Form,
            is ShiftAssignmentScreen.BulkAssign,
            is ShiftAssignmentScreen.Calendar,
            -> if (employeeOnlyMode) ShiftAssignmentScreen.EmployeeSchedule else ShiftAssignmentScreen.Workspace
            is ShiftAssignmentScreen.Workspace,
            is ShiftAssignmentScreen.EmployeeSchedule,
            is ShiftAssignmentScreen.None,
            -> ShiftAssignmentScreen.None
        }
        _state.update { it.copy(screen = next, errorMessage = null) }
    }

    fun updateSearch(q: String) {
        _state.update { st ->
            val nf = st.filter.copy(searchQuery = q)
            st.copy(filter = nf, filteredAssignments = ShiftAssignmentPolicy.filterAssignments(st.assignments, nf))
        }
    }

    fun updateStatusFilter(status: ShiftAssignmentStatus?) {
        _state.update { st ->
            val nf = st.filter.copy(status = status)
            st.copy(filter = nf, filteredAssignments = ShiftAssignmentPolicy.filterAssignments(st.assignments, nf))
        }
    }

    fun updateDepartmentFilter(deptId: String?) {
        _state.update { st ->
            val nf = st.filter.copy(departmentId = deptId)
            st.copy(filter = nf, filteredAssignments = ShiftAssignmentPolicy.filterAssignments(st.assignments, nf))
        }
    }

    fun updateShiftFilter(shiftId: String?) {
        _state.update { st ->
            val nf = st.filter.copy(shiftId = shiftId)
            st.copy(filter = nf, filteredAssignments = ShiftAssignmentPolicy.filterAssignments(st.assignments, nf))
        }
    }

    fun updateCalendarMode(mode: ShiftCalendarViewMode) {
        _state.update { it.copy(calendarMode = mode) }
    }

    fun updateCalendarGrouping(grouping: ShiftScheduleGrouping) {
        _state.update { it.copy(calendarGrouping = grouping) }
    }

    fun shiftAnchorDate(deltaDays: Int) {
        _state.update { st ->
            val next = ShiftAssignmentPolicy.addDays(st.anchorDateIso, deltaDays) ?: st.anchorDateIso
            st.copy(anchorDateIso = next)
        }
    }

    fun saveAssignment(editing: ShiftAssignment?, input: ShiftAssignmentFormInput) {
        if (employeeOnlyMode || !_state.value.canManage) return
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null) }
            val res = if (editing == null) {
                assignmentRepository.createAssignment(hospitalId, input, actorLabel)
            } else {
                assignmentRepository.updateAssignment(hospitalId, editing.id, editing, input, actorLabel)
            }
            res.fold(
                onSuccess = { saved ->
                    _state.update { it.copy(saving = false, screen = ShiftAssignmentScreen.Workspace) }
                    _events.emit(
                        ShiftAssignmentUiEvent.Message(
                            if (editing == null) "Assigned ${saved.shiftCode} to ${saved.employeeName}."
                            else "Updated assignment for ${saved.employeeName}.",
                        ),
                    )
                },
                onFailure = { err ->
                    val msg = err.message ?: "Failed to save assignment."
                    _state.update { it.copy(saving = false, errorMessage = msg) }
                    _events.emit(ShiftAssignmentUiEvent.Error(msg))
                },
            )
        }
    }

    fun submitBulkAssignment(
        employeeIds: List<String>,
        shiftId: String,
        startDateIso: String,
        endDateIso: String,
        assignmentType: ShiftAssignmentType,
        notes: String,
    ) {
        if (employeeOnlyMode || !_state.value.canManage) return
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null, bulkResult = null) }
            assignmentRepository.bulkAssign(
                hospitalId = hospitalId,
                employeeIds = employeeIds,
                shiftId = shiftId,
                startDateIso = startDateIso,
                endDateIso = endDateIso,
                assignmentType = assignmentType,
                notes = notes,
                actorLabel = actorLabel,
            ).fold(
                onSuccess = { res ->
                    _state.update { it.copy(saving = false, bulkResult = res) }
                    _events.emit(
                        ShiftAssignmentUiEvent.Message(
                            "Bulk complete: ${res.successCount} assigned, ${res.failureCount} failed.",
                        ),
                    )
                },
                onFailure = { err ->
                    val msg = err.message ?: "Bulk assignment failed."
                    _state.update { it.copy(saving = false, errorMessage = msg) }
                    _events.emit(ShiftAssignmentUiEvent.Error(msg))
                },
            )
        }
    }

    fun cancelAssignment(assignment: ShiftAssignment, reason: String) {
        if (employeeOnlyMode || !_state.value.canManage) return
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null) }
            assignmentRepository.cancelAssignment(hospitalId, assignment.id, assignment, reason, actorLabel).fold(
                onSuccess = {
                    _state.update { it.copy(saving = false) }
                    _events.emit(ShiftAssignmentUiEvent.Message("Cancelled ${assignment.shiftCode} for ${assignment.employeeName}."))
                },
                onFailure = { err ->
                    val msg = err.message ?: "Failed to cancel assignment."
                    _state.update { it.copy(saving = false, errorMessage = msg) }
                    _events.emit(ShiftAssignmentUiEvent.Error(msg))
                },
            )
        }
    }

    companion object {
        fun provideManagerFactory(
            hospitalId: String,
            actorLabel: String,
            assignmentRepository: ShiftAssignmentRepository,
            shiftRepository: ShiftManagementRepository,
            employeeRepository: EmployeeManagementRepository,
            organizationRepository: OrganizationRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ShiftAssignmentViewModel(
                    hospitalId = hospitalId,
                    actorLabel = actorLabel,
                    employeeOnlyMode = false,
                    selfEmployeeId = null,
                    selfUserId = "",
                    assignmentRepository = assignmentRepository,
                    shiftRepository = shiftRepository,
                    employeeRepository = employeeRepository,
                    organizationRepository = organizationRepository,
                ) as T
        }

        fun provideEmployeeFactory(
            hospitalId: String,
            selfEmployeeId: String?,
            selfUserId: String,
            actorLabel: String,
            assignmentRepository: ShiftAssignmentRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ShiftAssignmentViewModel(
                    hospitalId = hospitalId,
                    actorLabel = actorLabel,
                    employeeOnlyMode = true,
                    selfEmployeeId = selfEmployeeId,
                    selfUserId = selfUserId,
                    assignmentRepository = assignmentRepository,
                    shiftRepository = null,
                    employeeRepository = null,
                    organizationRepository = null,
                ) as T
        }
    }
}
