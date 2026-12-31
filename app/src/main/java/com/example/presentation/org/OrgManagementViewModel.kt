package com.example.presentation.org

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.core.UiState
import com.example.domain.usecase.OrgManagementPolicy
import com.example.models.AuditLog
import com.example.models.Department
import com.example.models.DepartmentFormInput
import com.example.models.Designation
import com.example.models.DesignationFormInput
import com.example.models.HrPermissions
import com.example.models.OrgDashboardMetrics
import com.example.models.OrgFilter
import com.example.models.UnifiedAuthSession
import com.example.models.UserRole
import com.example.repositories.OrganizationRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface OrgWorkspaceScreen {
    data object None : OrgWorkspaceScreen
    data object DepartmentList : OrgWorkspaceScreen
    data class DepartmentForm(val editingDepartmentId: String? = null) : OrgWorkspaceScreen
    data class DepartmentDetail(val departmentId: String) : OrgWorkspaceScreen
    data object DesignationList : OrgWorkspaceScreen
    data class DesignationForm(val editingDesignationId: String? = null, val presetDepartmentId: String? = null) : OrgWorkspaceScreen
    data class DesignationDetail(val designationId: String) : OrgWorkspaceScreen
}

data class DepartmentFormState(
    val editingId: String? = null,
    val name: String = "",
    val code: String = "",
    val description: String = "",
    val headEmployeeId: String = "",
    val active: Boolean = true,
    val nameError: String? = null,
    val codeError: String? = null,
    val submitError: String? = null,
    val isSubmitting: Boolean = false,
)

data class DesignationFormState(
    val editingId: String? = null,
    val departmentId: String = "",
    val name: String = "",
    val code: String = "",
    val description: String = "",
    val gradeLevel: Long = 1L,
    val active: Boolean = true,
    val departmentError: String? = null,
    val nameError: String? = null,
    val codeError: String? = null,
    val submitError: String? = null,
    val isSubmitting: Boolean = false,
)

class OrgManagementViewModel(
    private val repository: OrganizationRepository,
    private val session: UnifiedAuthSession,
) : ViewModel() {

    val hospitalId: String = session.hospitalId.orEmpty()
    private val actorLabel: String = session.displayLabel.ifBlank { session.normalizedUserId }

    private val backStack = ArrayDeque<OrgWorkspaceScreen>()
    private val _currentScreen = MutableStateFlow<OrgWorkspaceScreen>(OrgWorkspaceScreen.None)
    val currentScreen: StateFlow<OrgWorkspaceScreen> = _currentScreen.asStateFlow()

    private val _callerPermissions = MutableStateFlow(
        if (session.role == UserRole.HOSPITAL_ADMIN) HrPermissions(departmentMgmt = true, designationMgmt = true)
        else HrPermissions(),
    )
    val callerPermissions: StateFlow<HrPermissions> = _callerPermissions.asStateFlow()

    private val _metricsState = MutableStateFlow<UiState<OrgDashboardMetrics>>(UiState.Loading)
    val metricsState: StateFlow<UiState<OrgDashboardMetrics>> = _metricsState.asStateFlow()

    private val _departmentsState = MutableStateFlow<UiState<List<Department>>>(UiState.Loading)
    val departmentsState: StateFlow<UiState<List<Department>>> = _departmentsState.asStateFlow()

    private val _designationsState = MutableStateFlow<UiState<List<Designation>>>(UiState.Loading)
    val designationsState: StateFlow<UiState<List<Designation>>> = _designationsState.asStateFlow()

    private val _deptSearchQuery = MutableStateFlow("")
    val deptSearchQuery: StateFlow<String> = _deptSearchQuery.asStateFlow()

    private val _deptFilter = MutableStateFlow(OrgFilter.ALL)
    val deptFilter: StateFlow<OrgFilter> = _deptFilter.asStateFlow()

    private val _deptPageLimit = MutableStateFlow(50L)
    val deptPageLimit: StateFlow<Long> = _deptPageLimit.asStateFlow()

    private val _desigSearchQuery = MutableStateFlow("")
    val desigSearchQuery: StateFlow<String> = _desigSearchQuery.asStateFlow()

    private val _desigFilter = MutableStateFlow(OrgFilter.ALL)
    val desigFilter: StateFlow<OrgFilter> = _desigFilter.asStateFlow()

    private val _desigDepartmentFilter = MutableStateFlow<String?>(null)
    val desigDepartmentFilter: StateFlow<String?> = _desigDepartmentFilter.asStateFlow()

    private val _desigPageLimit = MutableStateFlow(100L)
    val desigPageLimit: StateFlow<Long> = _desigPageLimit.asStateFlow()

    private val _selectedDepartment = MutableStateFlow<Department?>(null)
    val selectedDepartment: StateFlow<Department?> = _selectedDepartment.asStateFlow()

    private val _selectedDesignation = MutableStateFlow<Designation?>(null)
    val selectedDesignation: StateFlow<Designation?> = _selectedDesignation.asStateFlow()

    private val _detailLogsState = MutableStateFlow<UiState<List<AuditLog>>>(UiState.Success(emptyList()))
    val detailLogsState: StateFlow<UiState<List<AuditLog>>> = _detailLogsState.asStateFlow()

    private val _deptForm = MutableStateFlow(DepartmentFormState())
    val deptForm: StateFlow<DepartmentFormState> = _deptForm.asStateFlow()

    private val _desigForm = MutableStateFlow(DesignationFormState())
    val desigForm: StateFlow<DesignationFormState> = _desigForm.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    val filteredDepartments: StateFlow<List<Department>> = combine(
        _departmentsState,
        _deptSearchQuery,
        _deptFilter,
    ) { state, query, filter ->
        val items = (state as? UiState.Success)?.data.orEmpty()
        val q = query.trim().lowercase()
        items.filter { dept ->
            val matchFilter = when (filter) {
                OrgFilter.ALL -> true
                OrgFilter.ACTIVE -> dept.isActive()
                OrgFilter.INACTIVE -> !dept.isActive()
            }
            val matchQuery = q.isEmpty() ||
                dept.name.lowercase().contains(q) ||
                dept.code.lowercase().contains(q) ||
                dept.id.lowercase().contains(q)
            matchFilter && matchQuery
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredDesignations: StateFlow<List<Designation>> = combine(
        _designationsState,
        _desigSearchQuery,
        _desigFilter,
        _desigDepartmentFilter,
    ) { state, query, filter, deptFilterId ->
        val items = (state as? UiState.Success)?.data.orEmpty()
        val q = query.trim().lowercase()
        items.filter { desig ->
            val matchDept = deptFilterId.isNullOrBlank() || desig.departmentId == deptFilterId
            val matchFilter = when (filter) {
                OrgFilter.ALL -> true
                OrgFilter.ACTIVE -> desig.isActive()
                OrgFilter.INACTIVE -> !desig.isActive()
            }
            val matchQuery = q.isEmpty() ||
                desig.title.lowercase().contains(q) ||
                desig.code.lowercase().contains(q) ||
                desig.id.lowercase().contains(q)
            matchDept && matchFilter && matchQuery
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var deptsJob: Job? = null
    private var desigsJob: Job? = null
    private var detailJob: Job? = null
    private var logsJob: Job? = null

    init {
        if (hospitalId.isNotBlank()) {
            refreshPermissionsAndMetrics()
        }
    }

    fun refreshPermissionsAndMetrics() {
        if (hospitalId.isBlank()) return
        viewModelScope.launch {
            repository.fetchCurrentCallerOrgPermissions(hospitalId).onSuccess { perms ->
                _callerPermissions.value = perms
                if (perms.departmentMgmt || perms.designationMgmt) {
                    refreshMetrics()
                } else {
                    _metricsState.value = UiState.Success(OrgDashboardMetrics())
                }
            }
        }
    }

    fun refreshMetrics() {
        if (hospitalId.isBlank()) return
        _metricsState.value = UiState.Loading
        viewModelScope.launch {
            repository.fetchOrgDashboardMetrics(hospitalId)
                .onSuccess { _metricsState.value = UiState.Success(it) }
                .onFailure { _metricsState.value = UiState.Error(it.message ?: "Unable to load organization metrics.") }
        }
    }

    fun observeDepartmentsList() {
        if (hospitalId.isBlank()) return
        deptsJob?.cancel()
        _departmentsState.value = UiState.Loading
        deptsJob = viewModelScope.launch {
            repository.observeDepartments(hospitalId, _deptPageLimit.value)
                .collect { _departmentsState.value = UiState.Success(it) }
        }
    }

    fun observeDesignationsList() {
        if (hospitalId.isBlank()) return
        desigsJob?.cancel()
        _designationsState.value = UiState.Loading
        desigsJob = viewModelScope.launch {
            repository.observeDesignations(hospitalId, _desigPageLimit.value)
                .collect { _designationsState.value = UiState.Success(it) }
        }
    }

    private fun pushScreen(next: OrgWorkspaceScreen) {
        backStack.addLast(_currentScreen.value)
        _currentScreen.value = next
    }

    fun navigateBack() {
        _currentScreen.value = if (backStack.isNotEmpty()) backStack.removeLast() else OrgWorkspaceScreen.None
        if (_currentScreen.value == OrgWorkspaceScreen.None) {
            refreshMetrics()
        }
    }

    fun closeWorkspace() {
        backStack.clear()
        _currentScreen.value = OrgWorkspaceScreen.None
        refreshMetrics()
    }

    fun openDepartmentList(filter: OrgFilter = OrgFilter.ALL) {
        _deptFilter.value = filter
        if (deptsJob == null) observeDepartmentsList()
        if (desigsJob == null) observeDesignationsList()
        refreshMetrics()
        pushScreen(OrgWorkspaceScreen.DepartmentList)
    }

    fun openCreateDepartment() {
        _deptForm.value = DepartmentFormState()
        pushScreen(OrgWorkspaceScreen.DepartmentForm(editingDepartmentId = null))
    }

    fun openEditDepartment(dept: Department) {
        _deptForm.value = DepartmentFormState(
            editingId = dept.id,
            name = dept.name,
            code = dept.code,
            description = dept.description.orEmpty(),
            headEmployeeId = dept.headEmployeeId.orEmpty(),
            active = dept.isActive(),
        )
        pushScreen(OrgWorkspaceScreen.DepartmentForm(editingDepartmentId = dept.id))
    }

    fun openDepartmentDetail(departmentId: String) {
        if (desigsJob == null) observeDesignationsList()
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            repository.observeDepartment(hospitalId, departmentId).collect { _selectedDepartment.value = it }
        }
        logsJob?.cancel()
        _detailLogsState.value = UiState.Loading
        logsJob = viewModelScope.launch {
            repository.observeOrgActivityLogs(hospitalId, entityId = departmentId).collect {
                _detailLogsState.value = UiState.Success(it)
            }
        }
        refreshMetrics()
        pushScreen(OrgWorkspaceScreen.DepartmentDetail(departmentId))
    }

    fun openDesignationList(departmentId: String? = null, filter: OrgFilter = OrgFilter.ALL) {
        _desigDepartmentFilter.value = departmentId
        _desigFilter.value = filter
        if (deptsJob == null) observeDepartmentsList()
        if (desigsJob == null) observeDesignationsList()
        refreshMetrics()
        pushScreen(OrgWorkspaceScreen.DesignationList)
    }

    fun openCreateDesignation(presetDepartmentId: String? = null) {
        if (deptsJob == null) observeDepartmentsList()
        _desigForm.value = DesignationFormState(departmentId = presetDepartmentId.orEmpty())
        pushScreen(OrgWorkspaceScreen.DesignationForm(editingDesignationId = null, presetDepartmentId = presetDepartmentId))
    }

    fun openEditDesignation(desig: Designation) {
        if (deptsJob == null) observeDepartmentsList()
        _desigForm.value = DesignationFormState(
            editingId = desig.id,
            departmentId = desig.departmentId,
            name = desig.title,
            code = desig.code,
            description = desig.description.orEmpty(),
            gradeLevel = desig.gradeLevel,
            active = desig.isActive(),
        )
        pushScreen(OrgWorkspaceScreen.DesignationForm(editingDesignationId = desig.id, presetDepartmentId = desig.departmentId))
    }

    fun openDesignationDetail(designationId: String) {
        if (deptsJob == null) observeDepartmentsList()
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            repository.observeDesignation(hospitalId, designationId).collect { _selectedDesignation.value = it }
        }
        logsJob?.cancel()
        _detailLogsState.value = UiState.Loading
        logsJob = viewModelScope.launch {
            repository.observeOrgActivityLogs(hospitalId, entityId = designationId).collect {
                _detailLogsState.value = UiState.Success(it)
            }
        }
        refreshMetrics()
        pushScreen(OrgWorkspaceScreen.DesignationDetail(designationId))
    }

    fun onDeptSearchChanged(q: String) { _deptSearchQuery.value = q }
    fun onDeptFilterSelected(f: OrgFilter) { _deptFilter.value = f }
    fun loadMoreDepartments() {
        _deptPageLimit.update { (it + 50L).coerceAtMost(300L) }
        observeDepartmentsList()
    }

    fun onDesigSearchChanged(q: String) { _desigSearchQuery.value = q }
    fun onDesigFilterSelected(f: OrgFilter) { _desigFilter.value = f }
    fun onDesigDepartmentFilterSelected(id: String?) { _desigDepartmentFilter.value = id }
    fun loadMoreDesignations() {
        _desigPageLimit.update { (it + 50L).coerceAtMost(500L) }
        observeDesignationsList()
    }

    fun updateDepartmentForm(transform: (DepartmentFormState) -> DepartmentFormState) {
        _deptForm.update(transform)
    }

    fun submitDepartmentForm() {
        val current = _deptForm.value
        val input = DepartmentFormInput(
            hospitalId = hospitalId,
            name = current.name,
            code = current.code,
            description = current.description,
            headEmployeeId = current.headEmployeeId,
            active = current.active,
        )
        val validation = OrgManagementPolicy.validateDepartmentInput(input)
        if (!validation.isValid) {
            _deptForm.update {
                it.copy(
                    nameError = validation.nameError,
                    codeError = validation.codeError,
                    submitError = validation.descriptionError,
                )
            }
            return
        }
        _deptForm.update { it.copy(isSubmitting = true, nameError = null, codeError = null, submitError = null) }
        viewModelScope.launch {
            val result = if (current.editingId.isNullOrBlank()) {
                repository.createDepartment(input, actorLabel).map { Unit }
            } else {
                repository.updateDepartment(hospitalId, current.editingId, input, actorLabel)
            }
            result.onSuccess {
                _deptForm.update { it.copy(isSubmitting = false) }
                _statusMessage.value = if (current.editingId.isNullOrBlank()) {
                    "Department created."
                } else {
                    "Department updated."
                }
                refreshMetrics()
                navigateBack()
            }.onFailure { err ->
                _deptForm.update { it.copy(isSubmitting = false, submitError = err.message ?: "Operation failed.") }
            }
        }
    }

    fun toggleDepartmentActive(departmentId: String, targetActive: Boolean, reason: String) {
        _isBusy.value = true
        viewModelScope.launch {
            repository.setDepartmentActive(hospitalId, departmentId, targetActive, reason, actorLabel)
                .onSuccess {
                    _statusMessage.value = if (targetActive) "Department activated." else "Department deactivated."
                    refreshMetrics()
                }
                .onFailure { err ->
                    _statusMessage.value = err.message ?: "Unable to update department status."
                }
            _isBusy.value = false
        }
    }

    fun updateDesignationForm(transform: (DesignationFormState) -> DesignationFormState) {
        _desigForm.update(transform)
    }

    fun submitDesignationForm() {
        val current = _desigForm.value
        val input = DesignationFormInput(
            hospitalId = hospitalId,
            departmentId = current.departmentId,
            name = current.name,
            code = current.code,
            description = current.description,
            gradeLevel = current.gradeLevel,
            active = current.active,
        )
        val validation = OrgManagementPolicy.validateDesignationInput(input)
        if (!validation.isValid) {
            _desigForm.update {
                it.copy(
                    departmentError = validation.departmentError,
                    nameError = validation.nameError,
                    codeError = validation.codeError,
                    submitError = validation.descriptionError ?: validation.gradeLevelError,
                )
            }
            return
        }
        _desigForm.update {
            it.copy(isSubmitting = true, departmentError = null, nameError = null, codeError = null, submitError = null)
        }
        viewModelScope.launch {
            val result = if (current.editingId.isNullOrBlank()) {
                repository.createDesignation(input, actorLabel).map { Unit }
            } else {
                repository.updateDesignation(hospitalId, current.editingId, input, actorLabel)
            }
            result.onSuccess {
                _desigForm.update { it.copy(isSubmitting = false) }
                _statusMessage.value = if (current.editingId.isNullOrBlank()) {
                    "Designation created."
                } else {
                    "Designation updated."
                }
                refreshMetrics()
                navigateBack()
            }.onFailure { err ->
                _desigForm.update { it.copy(isSubmitting = false, submitError = err.message ?: "Operation failed.") }
            }
        }
    }

    fun toggleDesignationActive(designationId: String, targetActive: Boolean, reason: String) {
        _isBusy.value = true
        viewModelScope.launch {
            repository.setDesignationActive(hospitalId, designationId, targetActive, reason, actorLabel)
                .onSuccess {
                    _statusMessage.value = if (targetActive) "Designation activated." else "Designation deactivated."
                    refreshMetrics()
                }
                .onFailure { err ->
                    _statusMessage.value = err.message ?: "Unable to update designation status."
                }
            _isBusy.value = false
        }
    }

    fun clearStatusMessage() { _statusMessage.value = null }

    companion object {
        fun provideFactory(
            container: AppContainer,
            session: UnifiedAuthSession,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                OrgManagementViewModel(
                    repository = container.organizationRepository,
                    session = session,
                ) as T
        }
    }
}
