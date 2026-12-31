package com.example.presentation.employees

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.core.UiState
import com.example.domain.usecase.EmployeeManagementPolicy
import com.example.models.AuditLog
import com.example.models.Department
import com.example.models.Designation
import com.example.models.Employee
import com.example.models.EmployeeCreateOutcome
import com.example.models.EmployeeDuplicateMatch
import com.example.models.EmployeeFilter
import com.example.models.EmployeeFormInput
import com.example.models.EmployeeRehireInput
import com.example.models.EmploymentType
import com.example.models.HrAccountStatus
import com.example.models.UnifiedAuthSession
import com.example.models.UserRole
import com.example.repositories.EmployeeManagementRepository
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

sealed interface EmployeeWorkspaceScreen {
    data object None : EmployeeWorkspaceScreen
    data object EmployeeList : EmployeeWorkspaceScreen
    data class EmployeeForm(val editingEmployeeId: String? = null) : EmployeeWorkspaceScreen
    data class EmployeeDetail(val employeeId: String) : EmployeeWorkspaceScreen
}

data class EmployeeFormState(
    val editingId: String? = null,
    val employeeCode: String = "",
    val fullName: String = "",
    val mobile: String = "",
    val email: String = "",
    val dateOfBirthIso: String = "",
    val gender: String = "",
    val address: String = "",
    val departmentId: String = "",
    val designationId: String = "",
    val joiningDateIso: String = "",
    val employmentType: EmploymentType = EmploymentType.PERMANENT,
    val profilePhotoLocalUri: String? = null,
    val salaryStructureRef: String = "",
    val active: Boolean = true,
    val fieldErrors: Map<String, String> = emptyMap(),
    val submitError: String? = null,
    val duplicateMatch: EmployeeDuplicateMatch? = null,
    val isSubmitting: Boolean = false,
)

class EmployeeManagementViewModel(
    private val repository: EmployeeManagementRepository,
    private val orgRepository: OrganizationRepository,
    private val session: UnifiedAuthSession,
) : ViewModel() {

    val hospitalId: String = session.hospitalId.orEmpty()
    private val actorLabel: String = session.displayLabel.ifBlank { session.normalizedUserId }

    private val backStack = ArrayDeque<EmployeeWorkspaceScreen>()
    private val _currentScreen = MutableStateFlow<EmployeeWorkspaceScreen>(EmployeeWorkspaceScreen.None)
    val currentScreen: StateFlow<EmployeeWorkspaceScreen> = _currentScreen.asStateFlow()

    private val _canManageEmployees = MutableStateFlow(session.role == UserRole.HOSPITAL_ADMIN)
    val canManageEmployees: StateFlow<Boolean> = _canManageEmployees.asStateFlow()

    private val _employeesState = MutableStateFlow<UiState<List<Employee>>>(UiState.Loading)
    val employeesState: StateFlow<UiState<List<Employee>>> = _employeesState.asStateFlow()

    private val _departments = MutableStateFlow<List<Department>>(emptyList())
    val departments: StateFlow<List<Department>> = _departments.asStateFlow()

    private val _designations = MutableStateFlow<List<Designation>>(emptyList())
    val designations: StateFlow<List<Designation>> = _designations.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _statusFilter = MutableStateFlow(EmployeeFilter.ALL)
    val statusFilter: StateFlow<EmployeeFilter> = _statusFilter.asStateFlow()

    private val _departmentFilter = MutableStateFlow<String?>(null)
    val departmentFilter: StateFlow<String?> = _departmentFilter.asStateFlow()

    private val _pageLimit = MutableStateFlow(25L)
    val pageLimit: StateFlow<Long> = _pageLimit.asStateFlow()

    private val _selectedEmployee = MutableStateFlow<Employee?>(null)
    val selectedEmployee: StateFlow<Employee?> = _selectedEmployee.asStateFlow()

    private val _selectedEmployeeLogs = MutableStateFlow<UiState<List<AuditLog>>>(UiState.Success(emptyList()))
    val selectedEmployeeLogs: StateFlow<UiState<List<AuditLog>>> = _selectedEmployeeLogs.asStateFlow()

    private val _formState = MutableStateFlow(EmployeeFormState())
    val formState: StateFlow<EmployeeFormState> = _formState.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    val filteredEmployees: StateFlow<List<Employee>> = combine(
        _employeesState,
        _searchQuery,
        _statusFilter,
        _departmentFilter,
    ) { state, query, statusF, deptF ->
        val list = (state as? UiState.Success)?.data.orEmpty()
        val q = query.trim().lowercase()
        list.filter { emp ->
            val matchDept = deptF.isNullOrBlank() || emp.departmentId == deptF
            val matchStatus = when (statusF) {
                EmployeeFilter.ALL -> true
                EmployeeFilter.ACTIVE -> emp.isRecordActive()
                EmployeeFilter.INACTIVE -> !emp.isRecordActive()
                EmployeeFilter.PENDING_BACKEND ->
                    emp.parsedProvisioningStatus() == HrAccountStatus.PENDING_BACKEND
            }
            val matchQuery = q.isEmpty() ||
                emp.fullName.lowercase().contains(q) ||
                emp.employeeCode.lowercase().contains(q) ||
                emp.mobileNormalized.orEmpty().lowercase().contains(q) ||
                emp.emailLower.orEmpty().lowercase().contains(q)
            matchDept && matchStatus && matchQuery
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var listJob: Job? = null
    private var orgDeptsJob: Job? = null
    private var orgDesigsJob: Job? = null
    private var detailJob: Job? = null
    private var logsJob: Job? = null

    init {
        if (hospitalId.isNotBlank()) {
            refreshCallerPermission()
        }
    }

    fun refreshCallerPermission() {
        if (hospitalId.isBlank()) return
        viewModelScope.launch {
            repository.fetchCallerEmployeePermissions(hospitalId).onSuccess { allowed ->
                _canManageEmployees.value = allowed
            }
        }
    }

    fun observeEmployeesList() {
        if (hospitalId.isBlank()) return
        listJob?.cancel()
        _employeesState.value = UiState.Loading
        listJob = viewModelScope.launch {
            repository.observeEmployees(hospitalId, _pageLimit.value)
                .collect { _employeesState.value = UiState.Success(it) }
        }
    }

    private fun ensureOrgObservers() {
        if (hospitalId.isBlank()) return
        if (orgDeptsJob == null) {
            orgDeptsJob = viewModelScope.launch {
                orgRepository.observeDepartments(hospitalId, 300L).collect { _departments.value = it }
            }
        }
        if (orgDesigsJob == null) {
            orgDesigsJob = viewModelScope.launch {
                orgRepository.observeDesignations(hospitalId, 500L).collect { _designations.value = it }
            }
        }
    }

    private fun pushScreen(next: EmployeeWorkspaceScreen) {
        backStack.addLast(_currentScreen.value)
        _currentScreen.value = next
    }

    fun navigateBack() {
        _currentScreen.value = if (backStack.isNotEmpty()) backStack.removeLast() else EmployeeWorkspaceScreen.None
    }

    fun openEmployeeList(filter: EmployeeFilter = EmployeeFilter.ALL) {
        _statusFilter.value = filter
        ensureOrgObservers()
        if (listJob == null) observeEmployeesList()
        pushScreen(EmployeeWorkspaceScreen.EmployeeList)
    }

    fun openCreateEmployee() {
        ensureOrgObservers()
        _formState.value = EmployeeFormState(
            employeeCode = EmployeeManagementPolicy.generateEmployeeId(hospitalId),
        )
        pushScreen(EmployeeWorkspaceScreen.EmployeeForm(editingEmployeeId = null))
    }

    fun openEditEmployee(emp: Employee) {
        ensureOrgObservers()
        _formState.value = EmployeeFormState(
            editingId = emp.id,
            employeeCode = emp.employeeCode,
            fullName = emp.fullName,
            mobile = emp.mobileNormalized ?: emp.phone.orEmpty(),
            email = emp.emailLower ?: emp.email.orEmpty(),
            dateOfBirthIso = emp.dateOfBirthIso.orEmpty(),
            gender = emp.gender.orEmpty(),
            address = emp.address.orEmpty(),
            departmentId = emp.departmentId,
            designationId = emp.designationId,
            joiningDateIso = emp.joiningDateIso,
            employmentType = emp.parsedEmploymentType(),
            profilePhotoLocalUri = emp.profilePhotoLocalUri,
            salaryStructureRef = emp.salaryStructureRef.orEmpty(),
            active = emp.isRecordActive(),
        )
        pushScreen(EmployeeWorkspaceScreen.EmployeeForm(editingEmployeeId = emp.id))
    }

    fun openEmployeeDetail(employeeId: String) {
        ensureOrgObservers()
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            repository.observeEmployee(hospitalId, employeeId).collect { _selectedEmployee.value = it }
        }
        logsJob?.cancel()
        _selectedEmployeeLogs.value = UiState.Loading
        logsJob = viewModelScope.launch {
            repository.observeEmployeeAuditLogs(hospitalId, employeeId).collect {
                _selectedEmployeeLogs.value = UiState.Success(it)
            }
        }
        pushScreen(EmployeeWorkspaceScreen.EmployeeDetail(employeeId))
    }

    fun regenerateEmployeeCode() {
        if (_formState.value.editingId != null) return
        _formState.update {
            it.copy(
                employeeCode = EmployeeManagementPolicy.generateEmployeeId(hospitalId),
                duplicateMatch = null,
                submitError = null,
            )
        }
    }

    fun onSearchChanged(q: String) { _searchQuery.value = q }
    fun onStatusFilterSelected(f: EmployeeFilter) { _statusFilter.value = f }
    fun onDepartmentFilterSelected(id: String?) { _departmentFilter.value = id }
    fun loadMoreEmployees() {
        _pageLimit.update { (it + 25L).coerceAtMost(300L) }
        observeEmployeesList()
    }

    fun updateForm(transform: (EmployeeFormState) -> EmployeeFormState) {
        _formState.update(transform)
    }

    fun submitForm() {
        val f = _formState.value
        val dept = _departments.value.firstOrNull { it.id == f.departmentId }
        val desig = _designations.value.firstOrNull { it.id == f.designationId }
        val input = EmployeeFormInput(
            hospitalId = hospitalId,
            employeeCode = f.employeeCode,
            fullName = f.fullName,
            mobile = f.mobile,
            email = f.email,
            dateOfBirthIso = f.dateOfBirthIso,
            gender = f.gender,
            address = f.address,
            departmentId = f.departmentId,
            designationId = f.designationId,
            joiningDateIso = f.joiningDateIso,
            employmentType = f.employmentType,
            profilePhotoLocalUri = f.profilePhotoLocalUri,
            salaryStructureRef = f.salaryStructureRef,
            active = f.active,
        )
        val isEdit = !f.editingId.isNullOrBlank()
        val existing = if (isEdit) _selectedEmployee.value else null
        val validation = EmployeeManagementPolicy.validateInput(
            input = input,
            department = dept,
            designation = desig,
            isEdit = isEdit,
            existingDepartmentId = existing?.departmentId,
            existingDesignationId = existing?.designationId,
        )
        if (!validation.isValid) {
            val errs = buildMap {
                validation.employeeCodeError?.let { put("code", it) }
                validation.fullNameError?.let { put("fullName", it) }
                validation.mobileError?.let { put("mobile", it) }
                validation.emailError?.let { put("email", it) }
                validation.dateOfBirthError?.let { put("dob", it) }
                validation.genderError?.let { put("gender", it) }
                validation.addressError?.let { put("address", it) }
                validation.departmentError?.let { put("department", it) }
                validation.designationError?.let { put("designation", it) }
                validation.joiningDateError?.let { put("joiningDate", it) }
                validation.salaryRefError?.let { put("salaryRef", it) }
            }
            _formState.update { it.copy(fieldErrors = errs, submitError = null, duplicateMatch = null) }
            return
        }

        _formState.update { it.copy(isSubmitting = true, fieldErrors = emptyMap(), submitError = null, duplicateMatch = null) }
        viewModelScope.launch {
            val editId = f.editingId
            if (editId != null) {
                repository.updateEmployee(hospitalId, editId, input, dept, desig, actorLabel)
                    .onSuccess {
                        _formState.update { it.copy(isSubmitting = false) }
                        _statusMessage.value = "Employee updated (Employee ID preserved)."
                        navigateBack()
                    }
                    .onFailure { err ->
                        _formState.update { it.copy(isSubmitting = false, submitError = err.message ?: "Update failed.") }
                    }
            } else {
                repository.createEmployee(input, dept, desig, actorLabel)
                    .onSuccess { outcome ->
                        when (outcome) {
                            is EmployeeCreateOutcome.CreatedPendingBackend -> {
                                _formState.update { it.copy(isSubmitting = false) }
                                _statusMessage.value = outcome.message
                                navigateBack()
                            }
                            is EmployeeCreateOutcome.DuplicateFound -> {
                                _formState.update {
                                    it.copy(
                                        isSubmitting = false,
                                        duplicateMatch = outcome.match,
                                        submitError = outcome.match.message,
                                    )
                                }
                            }
                        }
                    }
                    .onFailure { err ->
                        _formState.update { it.copy(isSubmitting = false, submitError = err.message ?: "Registration failed.") }
                    }
            }
        }
    }

    fun setEmployeeActive(employeeId: String, targetActive: Boolean, reason: String) {
        _isBusy.value = true
        viewModelScope.launch {
            repository.setEmployeeActive(hospitalId, employeeId, targetActive, reason, actorLabel)
                .onSuccess {
                    _statusMessage.value = if (targetActive) "Employee activated." else "Employee deactivated."
                }
                .onFailure { err ->
                    _statusMessage.value = err.message ?: "Status update failed."
                }
            _isBusy.value = false
        }
    }

    fun rehireEmployee(employeeId: String, input: EmployeeRehireInput) {
        val dept = _departments.value.firstOrNull { it.id == input.departmentId }
        val desig = _designations.value.firstOrNull { it.id == input.designationId }
        _isBusy.value = true
        viewModelScope.launch {
            repository.rehireEmployee(hospitalId, employeeId, input, dept, desig, actorLabel)
                .onSuccess {
                    _statusMessage.value = "Employee rehired and reactivated (original Employee ID preserved)."
                    openEmployeeDetail(employeeId)
                }
                .onFailure { err ->
                    _statusMessage.value = err.message ?: "Rehire failed."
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
                EmployeeManagementViewModel(
                    repository = container.employeeManagementRepository,
                    orgRepository = container.organizationRepository,
                    session = session,
                ) as T
        }
    }
}
