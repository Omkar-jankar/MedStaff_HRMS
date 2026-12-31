package com.example.presentation.hospitals

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.AppContainer
import com.example.core.UiState
import com.example.models.AdminAccountStatus
import com.example.models.AuditLog
import com.example.models.Hospital
import com.example.models.HospitalAdminInput
import com.example.models.HospitalFilter
import com.example.models.HospitalRegistrationInput
import com.example.models.HospitalStatus
import com.example.models.HospitalType
import com.example.repositories.HospitalManagementRepository
import com.example.utils.HospitalIdGenerator
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface AdminWorkspaceScreen {
    data object Dashboard : AdminWorkspaceScreen
    data object HospitalList : AdminWorkspaceScreen
    data class HospitalForm(val editingHospitalId: String? = null) : AdminWorkspaceScreen
    data class HospitalDetail(val hospitalId: String) : AdminWorkspaceScreen
    data object SubscriptionPlans : AdminWorkspaceScreen
    data class SubscriptionOverview(val filter: com.example.models.SubscriptionFilter) : AdminWorkspaceScreen
    data class AssignSubscription(val hospitalId: String) : AdminWorkspaceScreen
    data class SubscriptionDetail(val hospitalId: String, val subscriptionId: String?) : AdminWorkspaceScreen
    data class SubscriptionHistory(val hospitalId: String) : AdminWorkspaceScreen
}

data class HospitalFormState(
    val isEditing: Boolean = false,
    val hospitalId: String = HospitalIdGenerator.generateHospitalId(),
    val name: String = "",
    val registrationNumber: String = "",
    val hospitalType: HospitalType = HospitalType.PRIVATE,
    val email: String = "",
    val officialMobile: String = "",
    val address: String = "",
    val city: String = "",
    val district: String = "",
    val state: String = "",
    val pinCode: String = "",
    val logoUri: String? = null,
    val contactPerson: String = "",
    val registrationDateIso: String = HospitalIdGenerator.todayIsoDate(),
    val status: HospitalStatus = HospitalStatus.ACTIVE,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
    val fieldErrors: Map<String, String> = emptyMap(),
)

data class HospitalAdminFormState(
    val isOpen: Boolean = false,
    val hospitalId: String = "",
    val fullName: String = "",
    val mobile: String = "",
    val email: String = "",
    val userId: String = "",
    val temporaryPassword: String = "",
    val passwordVisible: Boolean = false,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
)

data class OneTimeCredentialHandoff(
    val hospitalId: String,
    val adminName: String,
    val userId: String,
    val email: String,
    val temporaryPassword: String,
    val status: AdminAccountStatus,
    val message: String,
)

@OptIn(ExperimentalCoroutinesApi::class)
class HospitalManagementViewModel(
    private val repository: HospitalManagementRepository,
    private val actorLabel: String,
) : ViewModel() {

    private val _currentScreen = MutableStateFlow<AdminWorkspaceScreen>(AdminWorkspaceScreen.Dashboard)
    val currentScreen: StateFlow<AdminWorkspaceScreen> = _currentScreen.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedFilter = MutableStateFlow(HospitalFilter.ALL)
    val selectedFilter: StateFlow<HospitalFilter> = _selectedFilter.asStateFlow()

    private val _formState = MutableStateFlow(HospitalFormState())
    val formState: StateFlow<HospitalFormState> = _formState.asStateFlow()

    private val _adminFormState = MutableStateFlow(HospitalAdminFormState())
    val adminFormState: StateFlow<HospitalAdminFormState> = _adminFormState.asStateFlow()

    private val _credentialHandoff = MutableStateFlow<OneTimeCredentialHandoff?>(null)
    val credentialHandoff: StateFlow<OneTimeCredentialHandoff?> = _credentialHandoff.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isActionInProgress = MutableStateFlow(false)
    val isActionInProgress: StateFlow<Boolean> = _isActionInProgress.asStateFlow()

    val isAdminBackendConfigured: Boolean get() = repository.isAdminBackendConfigured()

    val hospitalsState: StateFlow<UiState<List<Hospital>>> =
        repository.observeHospitals()
            .map<List<Hospital>, UiState<List<Hospital>>> { UiState.Success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(UiState.Error((fsErr ?: error).message ?: "Unable to load hospitals."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading,
            )

    val filteredHospitals: StateFlow<List<Hospital>> =
        combine(hospitalsState, _searchQuery, _selectedFilter) { state, query, filter ->
            val all = (state as? UiState.Success)?.data.orEmpty()
            val q = query.trim().lowercase()
            all.filter { hospital ->
                val statusMatches = when (filter) {
                    HospitalFilter.ALL -> true
                    HospitalFilter.ACTIVE -> hospital.parsedStatus() == HospitalStatus.ACTIVE
                    HospitalFilter.INACTIVE -> hospital.parsedStatus() == HospitalStatus.INACTIVE
                    HospitalFilter.SUSPENDED -> hospital.parsedStatus() == HospitalStatus.SUSPENDED
                    HospitalFilter.WITH_ADMIN -> hospital.hasInitialAdmin()
                }
                val queryMatches = q.isEmpty() ||
                    hospital.name.lowercase().contains(q) ||
                    hospital.id.lowercase().contains(q) ||
                    hospital.hospitalCode.lowercase().contains(q) ||
                    hospital.city.lowercase().contains(q) ||
                    hospital.registrationNumber.orEmpty().lowercase().contains(q) ||
                    hospital.primaryAdminName.orEmpty().lowercase().contains(q) ||
                    hospital.primaryAdminUserId.orEmpty().lowercase().contains(q)
                statusMatches && queryMatches
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptyList(),
        )

    private val _activeDetailHospitalId = MutableStateFlow<String?>(null)

    val selectedHospital: StateFlow<Hospital?> =
        _activeDetailHospitalId.flatMapLatest { id ->
            if (id.isNullOrBlank()) flowOf(null) else repository.observeHospital(id)
        }.catch { error ->
            if (error is CancellationException) throw error
            emit(null)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = null,
        )

    val selectedHospitalLogs: StateFlow<UiState<List<AuditLog>>> =
        _activeDetailHospitalId.flatMapLatest { id ->
            if (id.isNullOrBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeHospitalAuditLogs(id)
                    .map<List<AuditLog>, UiState<List<AuditLog>>> { UiState.Success(it) }
                    .catch { error ->
                        val fsErr = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsErr == null && error is CancellationException) throw error
                        emit(UiState.Error((fsErr ?: error).message ?: "Unable to load activity history."))
                    }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading,
        )

    fun openDashboard() {
        _activeDetailHospitalId.value = null
        _currentScreen.value = AdminWorkspaceScreen.Dashboard
    }

    fun openHospitalList(filter: HospitalFilter = HospitalFilter.ALL) {
        _selectedFilter.value = filter
        _activeDetailHospitalId.value = null
        _currentScreen.value = AdminWorkspaceScreen.HospitalList
    }

    fun openCreateHospital() {
        _formState.value = HospitalFormState(
            isEditing = false,
            hospitalId = HospitalIdGenerator.generateHospitalId(),
            registrationDateIso = HospitalIdGenerator.todayIsoDate(),
        )
        _currentScreen.value = AdminWorkspaceScreen.HospitalForm(editingHospitalId = null)
    }

    fun openEditHospital(hospital: Hospital) {
        _formState.value = HospitalFormState(
            isEditing = true,
            hospitalId = hospital.id.ifBlank { hospital.hospitalCode },
            name = hospital.name,
            registrationNumber = hospital.registrationNumber.orEmpty(),
            hospitalType = hospital.parsedType(),
            email = hospital.email.orEmpty(),
            officialMobile = hospital.officialMobile.orEmpty(),
            address = hospital.address.orEmpty(),
            city = hospital.city,
            district = hospital.district.orEmpty(),
            state = hospital.state,
            pinCode = hospital.pinCode.orEmpty(),
            logoUri = hospital.logoUri,
            contactPerson = hospital.contactPerson.orEmpty(),
            registrationDateIso = hospital.registrationDateIso.orEmpty().ifBlank { HospitalIdGenerator.todayIsoDate() },
            status = hospital.parsedStatus(),
        )
        _currentScreen.value = AdminWorkspaceScreen.HospitalForm(editingHospitalId = hospital.id)
    }

    fun openHospitalDetail(hospitalId: String) {
        _activeDetailHospitalId.value = hospitalId
        _currentScreen.value = AdminWorkspaceScreen.HospitalDetail(hospitalId)
    }

    fun openSubscriptionPlans() {
        _currentScreen.value = AdminWorkspaceScreen.SubscriptionPlans
    }

    fun openSubscriptionOverview(filter: com.example.models.SubscriptionFilter = com.example.models.SubscriptionFilter.ALL) {
        _currentScreen.value = AdminWorkspaceScreen.SubscriptionOverview(filter)
    }

    fun openAssignSubscription(hospitalId: String) {
        _activeDetailHospitalId.value = hospitalId
        _currentScreen.value = AdminWorkspaceScreen.AssignSubscription(hospitalId)
    }

    fun openSubscriptionDetail(hospitalId: String, subscriptionId: String? = null) {
        _activeDetailHospitalId.value = hospitalId
        _currentScreen.value = AdminWorkspaceScreen.SubscriptionDetail(hospitalId, subscriptionId)
    }

    fun openSubscriptionHistory(hospitalId: String) {
        _activeDetailHospitalId.value = hospitalId
        _currentScreen.value = AdminWorkspaceScreen.SubscriptionHistory(hospitalId)
    }

    fun navigateBack() {
        when (val screen = _currentScreen.value) {
            is AdminWorkspaceScreen.Dashboard -> Unit
            is AdminWorkspaceScreen.HospitalList -> openDashboard()
            is AdminWorkspaceScreen.HospitalForm -> {
                if (screen.editingHospitalId != null) {
                    openHospitalDetail(screen.editingHospitalId)
                } else {
                    openHospitalList(_selectedFilter.value)
                }
            }
            is AdminWorkspaceScreen.HospitalDetail -> openHospitalList(_selectedFilter.value)
            is AdminWorkspaceScreen.SubscriptionPlans -> openDashboard()
            is AdminWorkspaceScreen.SubscriptionOverview -> openDashboard()
            is AdminWorkspaceScreen.AssignSubscription -> openHospitalDetail(screen.hospitalId)
            is AdminWorkspaceScreen.SubscriptionDetail -> openHospitalDetail(screen.hospitalId)
            is AdminWorkspaceScreen.SubscriptionHistory -> openSubscriptionDetail(screen.hospitalId, null)
        }
    }

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun onFilterSelected(filter: HospitalFilter) {
        _selectedFilter.value = filter
    }

    fun regenerateHospitalId() {
        if (_formState.value.isEditing) return
        _formState.update { it.copy(hospitalId = HospitalIdGenerator.generateHospitalId()) }
    }

    fun updateForm(transform: (HospitalFormState) -> HospitalFormState) {
        _formState.update { current ->
            transform(current).copy(errorMessage = null, fieldErrors = emptyMap())
        }
    }

    fun submitHospitalForm(onSaved: () -> Unit = {}) {
        val state = _formState.value
        if (state.isSubmitting) return
        val errors = validateHospitalForm(state)
        if (errors.isNotEmpty()) {
            _formState.update { it.copy(fieldErrors = errors, errorMessage = "Please fix the highlighted fields.") }
            return
        }

        val input = HospitalRegistrationInput(
            hospitalId = state.hospitalId,
            name = state.name,
            registrationNumber = state.registrationNumber,
            hospitalType = state.hospitalType,
            email = state.email,
            officialMobile = state.officialMobile,
            address = state.address,
            city = state.city,
            district = state.district,
            state = state.state,
            pinCode = state.pinCode,
            logoUri = state.logoUri,
            contactPerson = state.contactPerson,
            registrationDateIso = state.registrationDateIso,
            status = state.status,
        )

        viewModelScope.launch {
            _formState.update { it.copy(isSubmitting = true, errorMessage = null) }
            if (state.isEditing) {
                repository.updateHospital(state.hospitalId, input, actorLabel)
                    .onSuccess {
                        _formState.update { it.copy(isSubmitting = false) }
                        _statusMessage.value = "Hospital updated successfully."
                        openHospitalDetail(state.hospitalId)
                        onSaved()
                    }
                    .onFailure { err ->
                        _formState.update { it.copy(isSubmitting = false, errorMessage = err.localizedMessage ?: "Update failed.") }
                    }
            } else {
                repository.registerHospital(input, actorLabel)
                    .onSuccess { created ->
                        _formState.update { it.copy(isSubmitting = false) }
                        _statusMessage.value = "Hospital ${created.id} registered. Create its initial Hospital Admin."
                        openHospitalDetail(created.id)
                        onSaved()
                    }
                    .onFailure { err ->
                        _formState.update { it.copy(isSubmitting = false, errorMessage = err.localizedMessage ?: "Registration failed.") }
                    }
            }
        }
    }

    fun changeHospitalStatus(hospitalId: String, newStatus: HospitalStatus) {
        if (_isActionInProgress.value) return
        viewModelScope.launch {
            _isActionInProgress.value = true
            repository.updateHospitalStatus(hospitalId, newStatus, actorLabel)
                .onSuccess { _statusMessage.value = "Hospital status updated to ${newStatus.label}." }
                .onFailure { err -> _statusMessage.value = err.localizedMessage ?: "Unable to update status." }
            _isActionInProgress.value = false
        }
    }

    fun openCreateAdminDialog(hospitalId: String) {
        _adminFormState.value = HospitalAdminFormState(
            isOpen = true,
            hospitalId = hospitalId,
            userId = HospitalIdGenerator.generateAdminUserId(hospitalId),
            temporaryPassword = HospitalIdGenerator.generateTemporaryPassword(),
        )
    }

    fun dismissCreateAdminDialog() {
        // Clear temporary password from memory immediately on dismiss
        _adminFormState.value = HospitalAdminFormState()
    }

    fun updateAdminForm(transform: (HospitalAdminFormState) -> HospitalAdminFormState) {
        _adminFormState.update { transform(it).copy(errorMessage = null) }
    }

    fun regenerateAdminCredentials() {
        val hId = _adminFormState.value.hospitalId
        if (hId.isBlank()) return
        _adminFormState.update {
            it.copy(
                userId = HospitalIdGenerator.generateAdminUserId(hId),
                temporaryPassword = HospitalIdGenerator.generateTemporaryPassword(),
            )
        }
    }

    fun submitCreateHospitalAdmin() {
        val form = _adminFormState.value
        if (form.isSubmitting) return
        val emailClean = form.email.trim()
        val mobileClean = form.mobile.trim()
        when {
            form.fullName.trim().length < 2 -> {
                _adminFormState.update { it.copy(errorMessage = "Enter the Hospital Admin's full name.") }
                return
            }
            mobileClean.filter { it.isDigit() }.length !in 10..15 -> {
                _adminFormState.update { it.copy(errorMessage = "Enter a valid mobile number (10–15 digits).") }
                return
            }
            !emailClean.contains("@") || !emailClean.contains(".") -> {
                _adminFormState.update { it.copy(errorMessage = "Enter a valid official email address.") }
                return
            }
            form.userId.trim().length < 4 -> {
                _adminFormState.update { it.copy(errorMessage = "User ID must be at least 4 characters.") }
                return
            }
            form.temporaryPassword.length < 12 -> {
                _adminFormState.update { it.copy(errorMessage = "Temporary password must be at least 12 characters.") }
                return
            }
        }

        val input = HospitalAdminInput(
            hospitalId = form.hospitalId,
            fullName = form.fullName,
            mobile = mobileClean,
            email = emailClean,
            userId = form.userId.trim(),
            temporaryPassword = form.temporaryPassword,
        )

        viewModelScope.launch {
            _adminFormState.update { it.copy(isSubmitting = true, errorMessage = null) }
            repository.createInitialHospitalAdmin(input, actorLabel)
                .onSuccess { (status, message) ->
                    // Clear dialog form and reveal one-time credential handoff only in memory
                    _adminFormState.value = HospitalAdminFormState()
                    _credentialHandoff.value = OneTimeCredentialHandoff(
                        hospitalId = input.hospitalId,
                        adminName = input.fullName.trim(),
                        userId = input.userId,
                        email = input.email.lowercase(),
                        temporaryPassword = input.temporaryPassword,
                        status = status,
                        message = message,
                    )
                    _statusMessage.value = "Initial Hospital Admin ${input.userId} assigned."
                }
                .onFailure { err ->
                    _adminFormState.update {
                        it.copy(
                            isSubmitting = false,
                            errorMessage = err.localizedMessage ?: "Failed to create Hospital Admin.",
                        )
                    }
                }
        }
    }

    fun dismissCredentialHandoff() {
        // Drop one-time password from memory immediately
        _credentialHandoff.value = null
    }

    fun toggleHospitalAdminActive(hospitalId: String, active: Boolean) {
        if (_isActionInProgress.value) return
        viewModelScope.launch {
            _isActionInProgress.value = true
            repository.setHospitalAdminActive(hospitalId, active, actorLabel)
                .onSuccess {
                    _statusMessage.value = if (active) {
                        "Hospital Admin activated."
                    } else {
                        "Hospital Admin deactivated."
                    }
                }
                .onFailure { err -> _statusMessage.value = err.localizedMessage ?: "Action failed." }
            _isActionInProgress.value = false
        }
    }

    fun requestAdminReset(hospitalId: String) {
        if (_isActionInProgress.value) return
        viewModelScope.launch {
            _isActionInProgress.value = true
            repository.requestHospitalAdminReset(hospitalId, actorLabel)
                .onSuccess { msg -> _statusMessage.value = msg }
                .onFailure { err -> _statusMessage.value = err.localizedMessage ?: "Reset request failed." }
            _isActionInProgress.value = false
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    companion object {
        fun validateHospitalForm(state: HospitalFormState): Map<String, String> {
            val errors = mutableMapOf<String, String>()
            if (state.name.trim().length < 2) errors["name"] = "Hospital name is required."
            if (state.registrationNumber.trim().length < 2) errors["registrationNumber"] = "Registration number is required."
            if (!state.email.contains("@") || !state.email.contains(".")) errors["email"] = "Enter a valid email."
            if (state.officialMobile.filter { it.isDigit() }.length !in 10..15) errors["officialMobile"] = "Enter 10–15 digits."
            if (state.address.trim().length < 4) errors["address"] = "Address is required."
            if (state.city.trim().length < 2) errors["city"] = "City is required."
            if (state.district.trim().length < 2) errors["district"] = "District is required."
            if (state.state.trim().length < 2) errors["state"] = "State is required."
            if (state.pinCode.filter { it.isDigit() }.length != 6) errors["pinCode"] = "Enter a 6-digit PIN code."
            if (state.contactPerson.trim().length < 2) errors["contactPerson"] = "Contact person is required."
            if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(state.registrationDateIso.trim())) {
                errors["registrationDateIso"] = "Use YYYY-MM-DD format."
            }
            return errors
        }

        fun provideFactory(
            container: AppContainer,
            actorLabel: String,
        ): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    HospitalManagementViewModel(
                        repository = container.hospitalManagementRepository,
                        actorLabel = actorLabel,
                    )
                }
            }
    }
}
