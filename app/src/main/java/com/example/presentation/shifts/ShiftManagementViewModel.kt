package com.example.presentation.shifts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.domain.usecase.ShiftPolicy
import com.example.models.Department
import com.example.models.ShiftDashboardStats
import com.example.models.ShiftDefinition
import com.example.models.ShiftFilter
import com.example.models.ShiftFormInput
import com.example.models.ShiftHistoryEntry
import com.example.models.ShiftStatus
import com.example.repositories.OrganizationRepository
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

sealed interface ShiftWorkspaceScreen {
    data object None : ShiftWorkspaceScreen
    data object Dashboard : ShiftWorkspaceScreen
    data class Form(val editingShift: ShiftDefinition? = null) : ShiftWorkspaceScreen
    data class Detail(val shiftId: String) : ShiftWorkspaceScreen
    data class History(val shiftId: String) : ShiftWorkspaceScreen
}

data class ShiftUiState(
    val screen: ShiftWorkspaceScreen = ShiftWorkspaceScreen.None,
    val hospitalId: String = "",
    val hospitalTimezone: String = "Asia/Kolkata",
    val canManage: Boolean = false,
    val loading: Boolean = false,
    val saving: Boolean = false,
    val shifts: List<ShiftDefinition> = emptyList(),
    val filteredShifts: List<ShiftDefinition> = emptyList(),
    val departments: List<Department> = emptyList(),
    val activeDepartments: List<Department> = emptyList(),
    val stats: ShiftDashboardStats = ShiftDashboardStats(),
    val filter: ShiftFilter = ShiftFilter(),
    val selectedHistory: List<ShiftHistoryEntry> = emptyList(),
    val errorMessage: String? = null,
) {
    fun shiftById(id: String): ShiftDefinition? = shifts.firstOrNull { it.id == id }
}

sealed interface ShiftUiEvent {
    data class Message(val text: String) : ShiftUiEvent
    data class Error(val text: String) : ShiftUiEvent
}

class ShiftManagementViewModel(
    private val hospitalId: String,
    private val actorLabel: String,
    private val shiftRepository: ShiftManagementRepository,
    private val organizationRepository: OrganizationRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ShiftUiState(hospitalId = hospitalId))
    val state: StateFlow<ShiftUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<ShiftUiEvent>()
    val events: SharedFlow<ShiftUiEvent> = _events.asSharedFlow()

    private var shiftsJob: Job? = null
    private var deptsJob: Job? = null
    private var historyJob: Job? = null

    init {
        if (hospitalId.isNotBlank()) {
            loadMetaAndObserve()
        }
    }

    private fun loadMetaAndObserve() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val canManage = shiftRepository.fetchCallerCanManage(hospitalId).getOrDefault(false)
            val tz = shiftRepository.fetchHospitalTimezone(hospitalId).getOrDefault("Asia/Kolkata")
            _state.update { it.copy(canManage = canManage, hospitalTimezone = tz, loading = false) }
        }
        shiftsJob?.cancel()
        shiftsJob = viewModelScope.launch {
            shiftRepository.observeShifts(hospitalId).collect { list ->
                _state.update { st ->
                    st.copy(
                        shifts = list,
                        filteredShifts = ShiftPolicy.filterShifts(list, st.filter),
                        stats = ShiftPolicy.computeDashboardStats(list, st.departments),
                    )
                }
            }
        }
        deptsJob?.cancel()
        deptsJob = viewModelScope.launch {
            organizationRepository.observeDepartments(hospitalId, 200L).collect { depts ->
                _state.update { st ->
                    st.copy(
                        departments = depts,
                        activeDepartments = depts.filter { it.active },
                        stats = ShiftPolicy.computeDashboardStats(st.shifts, depts),
                    )
                }
            }
        }
    }

    fun openDashboard() {
        _state.update { it.copy(screen = ShiftWorkspaceScreen.Dashboard, errorMessage = null) }
    }

    fun openCreateForm() {
        if (!_state.value.canManage) return
        _state.update { it.copy(screen = ShiftWorkspaceScreen.Form(null), errorMessage = null) }
    }

    fun openEditForm(shift: ShiftDefinition) {
        if (!_state.value.canManage) return
        _state.update { it.copy(screen = ShiftWorkspaceScreen.Form(shift), errorMessage = null) }
    }

    fun openDetail(shiftId: String) {
        _state.update { it.copy(screen = ShiftWorkspaceScreen.Detail(shiftId), errorMessage = null) }
        subscribeHistory(shiftId)
    }

    fun openHistory(shiftId: String) {
        _state.update { it.copy(screen = ShiftWorkspaceScreen.History(shiftId), errorMessage = null) }
        subscribeHistory(shiftId)
    }

    private fun subscribeHistory(shiftId: String) {
        historyJob?.cancel()
        historyJob = viewModelScope.launch {
            shiftRepository.observeShiftHistory(hospitalId, shiftId).collect { entries ->
                _state.update { it.copy(selectedHistory = entries) }
            }
        }
    }

    fun navigateBack() {
        val current = _state.value.screen
        val next = when (current) {
            is ShiftWorkspaceScreen.History -> ShiftWorkspaceScreen.Detail(current.shiftId)
            is ShiftWorkspaceScreen.Form -> current.editingShift?.let { ShiftWorkspaceScreen.Detail(it.id) }
                ?: ShiftWorkspaceScreen.Dashboard
            is ShiftWorkspaceScreen.Detail -> ShiftWorkspaceScreen.Dashboard
            is ShiftWorkspaceScreen.Dashboard -> ShiftWorkspaceScreen.None
            is ShiftWorkspaceScreen.None -> ShiftWorkspaceScreen.None
        }
        _state.update { it.copy(screen = next, errorMessage = null) }
    }

    fun closeWorkspace() {
        historyJob?.cancel()
        _state.update { it.copy(screen = ShiftWorkspaceScreen.None, errorMessage = null) }
    }

    fun updateSearch(query: String) {
        _state.update { st ->
            val newFilter = st.filter.copy(searchQuery = query)
            st.copy(filter = newFilter, filteredShifts = ShiftPolicy.filterShifts(st.shifts, newFilter))
        }
    }

    fun updateDepartmentFilter(departmentId: String?, generalOnly: Boolean = false) {
        _state.update { st ->
            val newFilter = st.filter.copy(departmentId = departmentId, generalOnly = generalOnly)
            st.copy(filter = newFilter, filteredShifts = ShiftPolicy.filterShifts(st.shifts, newFilter))
        }
    }

    fun updateStatusFilter(status: ShiftStatus?) {
        _state.update { st ->
            val newFilter = st.filter.copy(status = status)
            st.copy(filter = newFilter, filteredShifts = ShiftPolicy.filterShifts(st.shifts, newFilter))
        }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun saveShift(editing: ShiftDefinition?, input: ShiftFormInput) {
        viewModelScope.launch {
            val validation = ShiftPolicy.validateShiftForm(
                input = input,
                hospitalId = hospitalId,
                availableDepartments = _state.value.departments,
                allowInactiveExistingDeptId = editing?.departmentId,
            )
            if (!validation.isValid) {
                _state.update { it.copy(errorMessage = validation.error ?: "Invalid shift configuration.") }
                return@launch
            }
            _state.update { it.copy(saving = true, errorMessage = null) }
            val result = if (editing == null) {
                shiftRepository.createShift(hospitalId, input, actorLabel)
            } else {
                shiftRepository.updateShift(hospitalId, editing.id, editing, input, actorLabel)
            }
            result.fold(
                onSuccess = { saved ->
                    _state.update {
                        it.copy(
                            saving = false,
                            screen = ShiftWorkspaceScreen.Detail(saved.id),
                        )
                    }
                    subscribeHistory(saved.id)
                    _events.emit(
                        ShiftUiEvent.Message(
                            if (editing == null) "Shift '${saved.name}' created."
                            else "Shift '${saved.name}' updated.",
                        ),
                    )
                },
                onFailure = { err ->
                    val msg = err.message ?: "Failed to save shift."
                    _state.update { it.copy(saving = false, errorMessage = msg) }
                    _events.emit(ShiftUiEvent.Error(msg))
                },
            )
        }
    }

    fun setShiftActive(shift: ShiftDefinition, active: Boolean, reason: String) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null) }
            shiftRepository.setShiftActive(
                hospitalId = hospitalId,
                shiftId = shift.id,
                existing = shift,
                active = active,
                reason = reason,
                actorLabel = actorLabel,
            ).fold(
                onSuccess = {
                    _state.update { it.copy(saving = false) }
                    _events.emit(
                        ShiftUiEvent.Message(
                            if (active) "Shift '${shift.name}' activated."
                            else "Shift '${shift.name}' deactivated.",
                        ),
                    )
                },
                onFailure = { err ->
                    val msg = err.message ?: "Failed to update shift status."
                    _state.update { it.copy(saving = false, errorMessage = msg) }
                    _events.emit(ShiftUiEvent.Error(msg))
                },
            )
        }
    }

    companion object {
        fun provideFactory(
            hospitalId: String,
            actorLabel: String,
            shiftRepository: ShiftManagementRepository,
            organizationRepository: OrganizationRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ShiftManagementViewModel(
                    hospitalId = hospitalId,
                    actorLabel = actorLabel,
                    shiftRepository = shiftRepository,
                    organizationRepository = organizationRepository,
                ) as T
        }
    }
}
