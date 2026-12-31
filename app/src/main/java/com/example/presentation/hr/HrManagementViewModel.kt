package com.example.presentation.hr

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.core.UiState
import com.example.domain.usecase.HrAccountPolicy
import com.example.models.AuditLog
import com.example.models.CreateHrAccountInput
import com.example.models.HospitalAdminDashboardStats
import com.example.models.HrAccount
import com.example.models.HrAccountStatus
import com.example.models.HrCredentialHandoff
import com.example.models.HrFilter
import com.example.models.HrPermissionKey
import com.example.models.HrPermissions
import com.example.models.UnifiedAuthSession
import com.example.models.UpdateHrAccountInput
import com.example.repositories.HrCreateOutcome
import com.example.repositories.HrManagementRepository
import com.example.utils.HospitalIdGenerator
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface HrWorkspaceScreen {
    data object Dashboard : HrWorkspaceScreen
    data object HrList : HrWorkspaceScreen
    data object CreateHr : HrWorkspaceScreen
    data class HrProfile(val hrId: String) : HrWorkspaceScreen
    data class EditHr(val hrId: String) : HrWorkspaceScreen
    data class HrPermissionsEditor(val hrId: String) : HrWorkspaceScreen
    data class HrActivityHistory(val hrId: String) : HrWorkspaceScreen
}

data class HrCreateFormState(
    val hrUserId: String = "",
    val fullName: String = "",
    val mobile: String = "",
    val email: String = "",
    val department: String = "",
    val designation: String = "",
    val joiningDateIso: String = HospitalIdGenerator.todayIsoDate(),
    val requestedActive: Boolean = true,
    val permissions: HrPermissions = HrPermissions(),
    val fullNameError: String? = null,
    val mobileError: String? = null,
    val emailError: String? = null,
    val joiningDateError: String? = null,
    val userIdError: String? = null,
    val submitError: String? = null,
    val isSubmitting: Boolean = false,
) {
    val normalizedMobilePreview: String?
        get() = HrAccountPolicy.normalizeIndianMobile(mobile)
}

data class HrEditFormState(
    val hrId: String = "",
    val hrUserId: String = "",
    val fullName: String = "",
    val mobile: String = "",
    val email: String = "",
    val department: String = "",
    val designation: String = "",
    val joiningDateIso: String = "",
    val fullNameError: String? = null,
    val mobileError: String? = null,
    val emailError: String? = null,
    val joiningDateError: String? = null,
    val submitError: String? = null,
    val isSubmitting: Boolean = false,
)

class HrManagementViewModel(
    private val repository: HrManagementRepository,
    private val session: UnifiedAuthSession,
) : ViewModel() {

    private val hospitalId: String = session.hospitalId.orEmpty()
    val isBackendConfigured: Boolean = repository.isHrBackendConfigured()

    private val backStack = ArrayDeque<HrWorkspaceScreen>()
    private val _currentScreen = MutableStateFlow<HrWorkspaceScreen>(HrWorkspaceScreen.Dashboard)
    val currentScreen: StateFlow<HrWorkspaceScreen> = _currentScreen.asStateFlow()

    private val _dashboardStats = MutableStateFlow<UiState<HospitalAdminDashboardStats>>(UiState.Loading)
    val dashboardStats: StateFlow<UiState<HospitalAdminDashboardStats>> = _dashboardStats.asStateFlow()

    private val _hrAccounts = MutableStateFlow<UiState<List<HrAccount>>>(UiState.Loading)
    val hrAccounts: StateFlow<UiState<List<HrAccount>>> = _hrAccounts.asStateFlow()

    private val _pageLimit = MutableStateFlow(25L)
    val pageLimit: StateFlow<Long> = _pageLimit.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedFilter = MutableStateFlow(HrFilter.ALL)
    val selectedFilter: StateFlow<HrFilter> = _selectedFilter.asStateFlow()

    val filteredHrAccounts: StateFlow<List<HrAccount>> = combine(
        _hrAccounts,
        _searchQuery,
        _selectedFilter,
    ) { state, query, filter ->
        val list = (state as? UiState.Success)?.data.orEmpty()
        val q = query.trim().lowercase()
        list.filter { hr ->
            val matchesFilter = when (filter) {
                HrFilter.ALL -> true
                HrFilter.ACTIVE -> hr.active && hr.parsedStatus() == HrAccountStatus.ACTIVE
                HrFilter.INACTIVE -> !hr.active && hr.parsedStatus() == HrAccountStatus.INACTIVE
                HrFilter.PENDING_BACKEND -> hr.parsedStatus() == HrAccountStatus.PENDING_BACKEND
            }
            val matchesQuery = q.isEmpty() ||
                hr.fullName.lowercase().contains(q) ||
                hr.hrUserId.lowercase().contains(q) ||
                hr.mobileNormalized.lowercase().contains(q) ||
                hr.mobileRaw.lowercase().contains(q) ||
                hr.emailLower.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _selectedHr = MutableStateFlow<HrAccount?>(null)
    val selectedHr: StateFlow<HrAccount?> = _selectedHr.asStateFlow()

    private val _selectedHrLogs = MutableStateFlow<UiState<List<AuditLog>>>(UiState.Loading)
    val selectedHrLogs: StateFlow<UiState<List<AuditLog>>> = _selectedHrLogs.asStateFlow()

    private val _createForm = MutableStateFlow(
        HrCreateFormState(hrUserId = HrAccountPolicy.generateHrUserId(hospitalId)),
    )
    val createForm: StateFlow<HrCreateFormState> = _createForm.asStateFlow()

    private val _editForm = MutableStateFlow(HrEditFormState())
    val editForm: StateFlow<HrEditFormState> = _editForm.asStateFlow()

    private val _permissionsDraft = MutableStateFlow(HrPermissions())
    val permissionsDraft: StateFlow<HrPermissions> = _permissionsDraft.asStateFlow()

    private val _credentialHandoff = MutableStateFlow<HrCredentialHandoff?>(null)
    val credentialHandoff: StateFlow<HrCredentialHandoff?> = _credentialHandoff.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private var listJob: Job? = null
    private var detailJob: Job? = null
    private var logsJob: Job? = null

    init {
        if (hospitalId.isNotBlank()) {
            refreshDashboard()
            observeHrList()
        }
    }

    private fun pushScreen(next: HrWorkspaceScreen) {
        if (_currentScreen.value != next) {
            backStack.addLast(_currentScreen.value)
            _currentScreen.value = next
        }
    }

    fun navigateBack() {
        val prev = backStack.removeLastOrNull() ?: HrWorkspaceScreen.Dashboard
        _currentScreen.value = prev
        if (prev == HrWorkspaceScreen.Dashboard) {
            refreshDashboard()
        }
    }

    fun openDashboard() {
        backStack.clear()
        _currentScreen.value = HrWorkspaceScreen.Dashboard
        refreshDashboard()
    }

    fun openHrList(filter: HrFilter = HrFilter.ALL) {
        _selectedFilter.value = filter
        pushScreen(HrWorkspaceScreen.HrList)
        observeHrList()
    }

    fun openCreateHr() {
        _createForm.value = HrCreateFormState(
            hrUserId = HrAccountPolicy.generateHrUserId(hospitalId),
            joiningDateIso = HospitalIdGenerator.todayIsoDate(),
            permissions = HrPermissions(), // least privilege default
        )
        pushScreen(HrWorkspaceScreen.CreateHr)
    }

    fun openHrProfile(hrId: String) {
        pushScreen(HrWorkspaceScreen.HrProfile(hrId))
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            repository.observeHrAccount(hospitalId, hrId)
                .catch { _selectedHr.value = null }
                .collect { hr -> _selectedHr.value = hr }
        }
        observeLogsFor(hrId)
    }

    fun openEditHr(hr: HrAccount) {
        _editForm.value = HrEditFormState(
            hrId = hr.id,
            hrUserId = hr.hrUserId,
            fullName = hr.fullName,
            mobile = hr.mobileNormalized.ifBlank { hr.mobileRaw },
            email = hr.emailLower,
            department = hr.department.orEmpty(),
            designation = hr.designation.orEmpty(),
            joiningDateIso = hr.joiningDateIso,
        )
        pushScreen(HrWorkspaceScreen.EditHr(hr.id))
    }

    fun openPermissionsEditor(hr: HrAccount) {
        _selectedHr.value = hr
        _permissionsDraft.value = hr.parsedPermissions()
        pushScreen(HrWorkspaceScreen.HrPermissionsEditor(hr.id))
    }

    fun openActivityHistory(hrId: String) {
        observeLogsFor(hrId)
        pushScreen(HrWorkspaceScreen.HrActivityHistory(hrId))
    }

    fun refreshDashboard() {
        if (hospitalId.isBlank()) return
        viewModelScope.launch {
            _dashboardStats.value = UiState.Loading
            repository.fetchDashboardStats(hospitalId)
                .onSuccess { stats -> _dashboardStats.value = UiState.Success(stats) }
                .onFailure { err -> _dashboardStats.value = UiState.Error(err.localizedMessage ?: "Failed to load hospital metrics.") }
        }
    }

    fun observeHrList() {
        if (hospitalId.isBlank()) return
        listJob?.cancel()
        listJob = viewModelScope.launch {
            _hrAccounts.value = UiState.Loading
            repository.observeHrAccounts(hospitalId, _pageLimit.value)
                .catch { err -> _hrAccounts.value = UiState.Error(err.localizedMessage ?: "Failed to load HR accounts.") }
                .collect { items -> _hrAccounts.value = UiState.Success(items) }
        }
    }

    fun loadMoreHrAccounts() {
        _pageLimit.value = (_pageLimit.value + 25L).coerceAtMost(200L)
        observeHrList()
    }

    private fun observeLogsFor(hrId: String) {
        logsJob?.cancel()
        logsJob = viewModelScope.launch {
            _selectedHrLogs.value = UiState.Loading
            repository.observeHrActivityLogs(hospitalId, hrId, 40L)
                .catch { err -> _selectedHrLogs.value = UiState.Error(err.localizedMessage ?: "Unable to load HR activity logs.") }
                .collect { logs -> _selectedHrLogs.value = UiState.Success(logs) }
        }
    }

    fun onSearchQueryChanged(value: String) {
        _searchQuery.value = value
    }

    fun onFilterSelected(filter: HrFilter) {
        _selectedFilter.value = filter
    }

    fun updateCreateForm(transform: (HrCreateFormState) -> HrCreateFormState) {
        _createForm.update { transform(it).copy(submitError = null) }
    }

    fun regenerateHrUserId() {
        _createForm.update {
            it.copy(hrUserId = HrAccountPolicy.generateHrUserId(hospitalId), userIdError = null)
        }
    }

    fun toggleCreatePermission(key: HrPermissionKey, enabled: Boolean) {
        _createForm.update {
            it.copy(permissions = it.permissions.withPermission(key, enabled))
        }
    }

    fun submitCreateHr() {
        val state = _createForm.value
        val input = CreateHrAccountInput(
            hospitalId = hospitalId,
            hrUserId = state.hrUserId,
            fullName = state.fullName,
            mobile = state.mobile,
            email = state.email,
            department = state.department,
            designation = state.designation,
            joiningDateIso = state.joiningDateIso,
            requestedActive = state.requestedActive,
            permissions = state.permissions,
        )
        val validation = HrAccountPolicy.validateCreateInput(input)
        if (!validation.isValid) {
            _createForm.update {
                it.copy(
                    fullNameError = validation.fullNameError,
                    mobileError = validation.mobileError,
                    emailError = validation.emailError,
                    joiningDateError = validation.joiningDateError,
                    userIdError = validation.userIdError,
                )
            }
            return
        }

        viewModelScope.launch {
            _createForm.update {
                it.copy(
                    isSubmitting = true,
                    fullNameError = null,
                    mobileError = null,
                    emailError = null,
                    joiningDateError = null,
                    userIdError = null,
                    submitError = null,
                )
            }
            repository.createHrAccount(
                input = input,
                actorRole = session.role,
                actorHospitalId = session.hospitalId,
                actorLabel = session.displayLabel,
            ).onSuccess { outcome ->
                _createForm.update { it.copy(isSubmitting = false) }
                when (outcome) {
                    is HrCreateOutcome.Provisioned -> {
                        _credentialHandoff.value = outcome.handoff
                        _statusMessage.value = outcome.message
                    }
                    is HrCreateOutcome.PendingBackend -> {
                        _statusMessage.value = outcome.message
                    }
                }
                refreshDashboard()
                navigateBack()
            }.onFailure { err ->
                _createForm.update {
                    it.copy(
                        isSubmitting = false,
                        submitError = err.localizedMessage ?: "Failed to create HR account.",
                    )
                }
            }
        }
    }

    fun updateEditForm(transform: (HrEditFormState) -> HrEditFormState) {
        _editForm.update { transform(it).copy(submitError = null) }
    }

    fun submitEditHr() {
        val state = _editForm.value
        val input = UpdateHrAccountInput(
            fullName = state.fullName,
            mobile = state.mobile,
            email = state.email,
            department = state.department,
            designation = state.designation,
            joiningDateIso = state.joiningDateIso,
        )
        val validation = HrAccountPolicy.validateUpdateInput(input)
        if (!validation.isValid) {
            _editForm.update {
                it.copy(
                    fullNameError = validation.fullNameError,
                    mobileError = validation.mobileError,
                    emailError = validation.emailError,
                    joiningDateError = validation.joiningDateError,
                )
            }
            return
        }
        viewModelScope.launch {
            _editForm.update { it.copy(isSubmitting = true, submitError = null) }
            repository.updateHrAccount(
                hospitalId = hospitalId,
                hrId = state.hrId,
                input = input,
                actorRole = session.role,
                actorHospitalId = session.hospitalId,
                actorLabel = session.displayLabel,
            ).onSuccess {
                _editForm.update { it.copy(isSubmitting = false) }
                _statusMessage.value = "HR profile updated."
                navigateBack()
            }.onFailure { err ->
                _editForm.update {
                    it.copy(isSubmitting = false, submitError = err.localizedMessage ?: "Failed to update HR details.")
                }
            }
        }
    }

    fun setHrActive(hrId: String, active: Boolean, reason: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.setHrAccountActive(
                hospitalId = hospitalId,
                hrId = hrId,
                active = active,
                reason = reason,
                actorRole = session.role,
                actorHospitalId = session.hospitalId,
                actorLabel = session.displayLabel,
            ).onSuccess {
                _statusMessage.value = if (active) {
                    "HR account activated."
                } else {
                    "HR account deactivated. Operational access revoked immediately."
                }
                refreshDashboard()
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Unable to update HR account status."
            }
            _isBusy.value = false
        }
    }

    fun toggleDraftPermission(key: HrPermissionKey, enabled: Boolean) {
        _permissionsDraft.update { it.withPermission(key, enabled) }
    }

    fun savePermissions(hrId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateHrPermissions(
                hospitalId = hospitalId,
                hrId = hrId,
                updatedPermissions = _permissionsDraft.value,
                actorRole = session.role,
                actorHospitalId = session.hospitalId,
                actorLabel = session.displayLabel,
            ).onSuccess {
                _statusMessage.value = "HR permissions saved and recorded in audit trail."
                navigateBack()
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Unable to save HR permissions."
            }
            _isBusy.value = false
        }
    }

    fun requestPasswordReset(hrId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.requestHrPasswordReset(
                hospitalId = hospitalId,
                hrId = hrId,
                actorRole = session.role,
                actorHospitalId = session.hospitalId,
                actorLabel = session.displayLabel,
            ).onSuccess { msg ->
                _statusMessage.value = msg
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Unable to request HR password reset."
            }
            _isBusy.value = false
        }
    }

    fun dismissCredentialHandoff() {
        _credentialHandoff.value = null
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    companion object {
        fun provideFactory(
            container: AppContainer,
            session: UnifiedAuthSession,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                HrManagementViewModel(
                    repository = container.hrManagementRepository,
                    session = session,
                ) as T
        }
    }
}
