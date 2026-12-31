package com.example.presentation.subscriptions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.AppContainer
import com.example.core.UiState
import com.example.domain.usecase.SubscriptionAccessPolicy
import com.example.models.AssignSubscriptionInput
import com.example.models.Hospital
import com.example.models.HospitalSubscription
import com.example.models.PlanDurationUnit
import com.example.models.PlanStatus
import com.example.models.SubscriptionConfig
import com.example.models.SubscriptionFilter
import com.example.models.SubscriptionHistoryEntry
import com.example.models.SubscriptionOverviewItem
import com.example.models.SubscriptionPlan
import com.example.models.SubscriptionPlanInput
import com.example.models.SubscriptionStatus
import com.example.repositories.SubscriptionRepository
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

data class PlanFormState(
    val isOpen: Boolean = false,
    val editingPlanId: String? = null,
    val planCode: String = "",
    val name: String = "",
    val description: String = "",
    val durationValueText: String = "",
    val durationUnit: PlanDurationUnit = PlanDurationUnit.MONTHS,
    val priceRupeesText: String = "",
    val currency: String = "INR",
    val maxEmployeesText: String = "",
    val maxDepartmentsText: String = "",
    val maxHrUsersText: String = "",
    val trialAvailable: Boolean = false,
    val trialDurationDaysText: String = "",
    val featuresCsv: String = "",
    val warningDaysCsv: String = "",
    val status: PlanStatus = PlanStatus.ACTIVE,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
)

data class AssignSubscriptionFormState(
    val hospitalId: String = "",
    val hospitalName: String = "",
    val selectedPlanId: String = "",
    val startDateIso: String = HospitalIdGenerator.todayIsoDate(),
    val expiryDateIso: String = "",
    val enableTrial: Boolean = false,
    val trialEndDateIso: String = "",
    val initialStatus: SubscriptionStatus = SubscriptionStatus.ACTIVE,
    val warningDaysCsv: String = "",
    val internalNotes: String = "",
    val allowOverlapOverride: Boolean = false,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class SubscriptionViewModel(
    private val repository: SubscriptionRepository,
    private val actorLabel: String,
) : ViewModel() {

    val isBackgroundSchedulerConfigured: Boolean get() = repository.isBackgroundSchedulerConfigured()

    private val _focusedHospitalId = MutableStateFlow<String?>(null)
    val focusedHospitalId: StateFlow<String?> = _focusedHospitalId.asStateFlow()

    private val _selectedSubscriptionId = MutableStateFlow<String?>(null)
    val selectedSubscriptionId: StateFlow<String?> = _selectedSubscriptionId.asStateFlow()

    private val _overviewState = MutableStateFlow<UiState<List<SubscriptionOverviewItem>>>(UiState.Loading)
    val overviewState: StateFlow<UiState<List<SubscriptionOverviewItem>>> = _overviewState.asStateFlow()

    private val _overviewFilter = MutableStateFlow(SubscriptionFilter.ALL)
    val overviewFilter: StateFlow<SubscriptionFilter> = _overviewFilter.asStateFlow()

    private val _planFormState = MutableStateFlow(PlanFormState())
    val planFormState: StateFlow<PlanFormState> = _planFormState.asStateFlow()

    private val _assignFormState = MutableStateFlow(AssignSubscriptionFormState())
    val assignFormState: StateFlow<AssignSubscriptionFormState> = _assignFormState.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    val plansState: StateFlow<UiState<List<SubscriptionPlan>>> =
        repository.observePlans()
            .map<List<SubscriptionPlan>, UiState<List<SubscriptionPlan>>> { UiState.Success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(UiState.Error((fsErr ?: error).message ?: "Unable to load subscription plans."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val configState: StateFlow<SubscriptionConfig?> =
        repository.observeSubscriptionConfig()
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(null)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val hospitalSubscriptionsState: StateFlow<UiState<List<HospitalSubscription>>> =
        _focusedHospitalId
            .flatMapLatest { hId ->
                if (hId.isNullOrBlank()) {
                    flowOf(UiState.Success(emptyList()))
                } else {
                    repository.observeHospitalSubscriptions(hId)
                        .map<List<HospitalSubscription>, UiState<List<HospitalSubscription>>> { UiState.Success(it) }
                        .catch { error ->
                            val fsErr = generateSequence(error) { it.cause }
                                .filterIsInstance<FirebaseFirestoreException>()
                                .firstOrNull()
                            if (fsErr == null && error is CancellationException) throw error
                            emit(UiState.Error((fsErr ?: error).message ?: "Unable to load subscriptions."))
                        }
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val hospitalHistoryState: StateFlow<UiState<List<SubscriptionHistoryEntry>>> =
        _focusedHospitalId
            .flatMapLatest { hId ->
                if (hId.isNullOrBlank()) {
                    flowOf(UiState.Success(emptyList()))
                } else {
                    repository.observeSubscriptionHistory(hId)
                        .map<List<SubscriptionHistoryEntry>, UiState<List<SubscriptionHistoryEntry>>> { UiState.Success(it) }
                        .catch { error ->
                            val fsErr = generateSequence(error) { it.cause }
                                .filterIsInstance<FirebaseFirestoreException>()
                                .firstOrNull()
                            if (fsErr == null && error is CancellationException) throw error
                            emit(UiState.Error((fsErr ?: error).message ?: "Unable to load subscription history."))
                        }
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val filteredOverviews: StateFlow<List<SubscriptionOverviewItem>> =
        combine(_overviewState, _overviewFilter) { state, filter ->
            val list = (state as? UiState.Success)?.data.orEmpty()
            when (filter) {
                SubscriptionFilter.ALL -> list
                SubscriptionFilter.ACTIVE -> list.filter { it.effectiveStatus == SubscriptionStatus.ACTIVE }
                SubscriptionFilter.TRIAL -> list.filter { it.effectiveStatus == SubscriptionStatus.TRIAL }
                SubscriptionFilter.EXPIRED -> list.filter { it.effectiveStatus == SubscriptionStatus.EXPIRED }
                SubscriptionFilter.SUSPENDED -> list.filter { it.effectiveStatus == SubscriptionStatus.SUSPENDED }
                SubscriptionFilter.CANCELLED -> list.filter { it.effectiveStatus == SubscriptionStatus.CANCELLED }
                SubscriptionFilter.PENDING -> list.filter { it.effectiveStatus == SubscriptionStatus.PENDING }
                SubscriptionFilter.EXPIRING_SOON -> list.filter { it.matchedWarningThresholdDays != null }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    fun focusHospital(hospitalId: String, subscriptionId: String? = null) {
        _focusedHospitalId.value = hospitalId
        _selectedSubscriptionId.value = subscriptionId
    }

    fun selectSubscription(subscriptionId: String) {
        _selectedSubscriptionId.value = subscriptionId
    }

    fun setOverviewFilter(filter: SubscriptionFilter) {
        _overviewFilter.value = filter
    }

    fun refreshOverviews(filter: SubscriptionFilter? = null) {
        if (filter != null) _overviewFilter.value = filter
        viewModelScope.launch {
            _overviewState.value = UiState.Loading
            repository.fetchAllSubscriptionOverviews()
                .onSuccess { _overviewState.value = UiState.Success(it) }
                .onFailure { err ->
                    _overviewState.value = UiState.Error(err.localizedMessage ?: "Failed to load subscriptions.")
                }
        }
    }

    fun runManualExpirySweep() {
        viewModelScope.launch {
            _isBusy.value = true
            repository.refreshExpiredSubscriptions(actorLabel)
                .onSuccess { count ->
                    _statusMessage.value = "Server-time refresh complete. $count subscription(s) marked EXPIRED."
                    refreshOverviews()
                }
                .onFailure { err ->
                    _statusMessage.value = err.localizedMessage ?: "Expiry refresh failed."
                }
            _isBusy.value = false
        }
    }

    fun saveWarningConfig(warningDaysCsv: String, allowDuplicateDefault: Boolean) {
        val parsed = SubscriptionAccessPolicy.parseWarningDaysList(warningDaysCsv)
        if (parsed == null) {
            _statusMessage.value = "Enter comma-separated days between 1 and 365 (max 10)."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            repository.saveSubscriptionConfig(parsed, allowDuplicateDefault, actorLabel)
                .onSuccess {
                    _statusMessage.value = "Expiry warning settings saved."
                    refreshOverviews()
                }
                .onFailure { err ->
                    _statusMessage.value = err.localizedMessage ?: "Failed to save warning config."
                }
            _isBusy.value = false
        }
    }

    // Plan form CRUD
    fun openCreatePlan() {
        val defaultWarnings = configState.value?.defaultWarningDays?.joinToString(", ").orEmpty()
        _planFormState.value = PlanFormState(
            isOpen = true,
            warningDaysCsv = defaultWarnings,
        )
    }

    fun openEditPlan(plan: SubscriptionPlan) {
        val rupees = java.math.BigDecimal.valueOf(plan.pricePaise)
            .divide(java.math.BigDecimal(100)).stripTrailingZeros().toPlainString()
        _planFormState.value = PlanFormState(
            isOpen = true,
            editingPlanId = plan.id,
            planCode = plan.planCode,
            name = plan.name,
            description = plan.description,
            durationValueText = plan.durationValue.toString(),
            durationUnit = plan.parsedDurationUnit(),
            priceRupeesText = rupees,
            currency = plan.currency,
            maxEmployeesText = plan.maxEmployees.toString(),
            maxDepartmentsText = plan.maxDepartments.toString(),
            maxHrUsersText = plan.maxHrUsers.toString(),
            trialAvailable = plan.trialAvailable,
            trialDurationDaysText = if (plan.trialDurationDays > 0L) plan.trialDurationDays.toString() else "",
            featuresCsv = plan.features.joinToString(", "),
            warningDaysCsv = plan.expiryWarningDays.joinToString(", "),
            status = plan.parsedStatus(),
        )
    }

    fun updatePlanForm(transform: (PlanFormState) -> PlanFormState) {
        _planFormState.update { transform(it).copy(errorMessage = null) }
    }

    fun dismissPlanForm() {
        _planFormState.value = PlanFormState()
    }

    fun submitPlanForm() {
        val form = _planFormState.value
        val durationVal = form.durationValueText.trim().toLongOrNull()
        val maxEmp = form.maxEmployeesText.trim().toLongOrNull()
        val maxDept = form.maxDepartmentsText.trim().toLongOrNull()
        val maxHr = form.maxHrUsersText.trim().toLongOrNull()
        val trialDays = if (form.trialAvailable) form.trialDurationDaysText.trim().toLongOrNull() else 0L
        val warningDays = SubscriptionAccessPolicy.parseWarningDaysList(form.warningDaysCsv)
        val pricePaise = SubscriptionAccessPolicy.parseRupeesToPaise(form.priceRupeesText)

        val validationError = when {
            form.planCode.trim().length < 2 -> "Plan code must be at least 2 characters."
            form.name.trim().length < 2 -> "Plan name must be at least 2 characters."
            durationVal == null || durationVal < 1L -> "Enter a valid duration value."
            pricePaise == null -> "Enter a valid non-negative INR price."
            maxEmp == null || maxEmp < 1L -> "Max employees must be at least 1."
            maxDept == null || maxDept < 1L -> "Max departments must be at least 1."
            maxHr == null || maxHr < 1L -> "Max HR users must be at least 1."
            form.trialAvailable && (trialDays == null || trialDays !in 1L..365L) ->
                "Trial duration must be 1–365 days."
            warningDays == null -> "Warning days must be comma-separated integers (1–365)."
            else -> null
        }

        if (validationError != null) {
            _planFormState.update { it.copy(errorMessage = validationError) }
            return
        }

        val input = SubscriptionPlanInput(
            planCode = form.planCode,
            name = form.name,
            description = form.description,
            durationValue = durationVal!!,
            durationUnit = form.durationUnit,
            priceRupeesInput = form.priceRupeesText,
            currency = "INR",
            maxEmployees = maxEmp!!,
            maxDepartments = maxDept!!,
            maxHrUsers = maxHr!!,
            trialAvailable = form.trialAvailable,
            trialDurationDays = trialDays ?: 0L,
            features = form.featuresCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() },
            status = form.status,
            expiryWarningDays = warningDays!!,
        )

        viewModelScope.launch {
            _planFormState.update { it.copy(isSubmitting = true, errorMessage = null) }
            val result = if (form.editingPlanId == null) {
                repository.createPlan(input, actorLabel).map { }
            } else {
                repository.updatePlan(form.editingPlanId, input, actorLabel)
            }
            result
                .onSuccess {
                    _planFormState.value = PlanFormState()
                    _statusMessage.value = if (form.editingPlanId == null) {
                        "Subscription plan created."
                    } else {
                        "Subscription plan updated."
                    }
                }
                .onFailure { err ->
                    _planFormState.update {
                        it.copy(
                            isSubmitting = false,
                            errorMessage = err.localizedMessage ?: "Failed to save plan.",
                        )
                    }
                }
        }
    }

    fun togglePlanActive(plan: SubscriptionPlan) {
        viewModelScope.launch {
            _isBusy.value = true
            val target = !plan.active
            repository.setPlanActive(plan.id, target, actorLabel)
                .onSuccess {
                    _statusMessage.value = if (target) "Plan activated." else "Plan deactivated."
                }
                .onFailure { err ->
                    _statusMessage.value = err.localizedMessage ?: "Failed to update plan status."
                }
            _isBusy.value = false
        }
    }

    // Assign subscription flow
    fun prepareAssignForm(hospital: Hospital) {
        _focusedHospitalId.value = hospital.id
        val defaultWarnings = configState.value?.defaultWarningDays?.joinToString(", ").orEmpty()
        _assignFormState.value = AssignSubscriptionFormState(
            hospitalId = hospital.id,
            hospitalName = hospital.name,
            startDateIso = HospitalIdGenerator.todayIsoDate(),
            warningDaysCsv = defaultWarnings,
            allowOverlapOverride = configState.value?.allowDuplicateActiveDefault ?: false,
        )
    }

    fun selectPlanForAssignment(plan: SubscriptionPlan) {
        _assignFormState.update { current ->
            val computedExpiry = SubscriptionAccessPolicy.addDurationToIsoDate(
                startIso = current.startDateIso,
                durationValue = plan.durationValue,
                unit = plan.parsedDurationUnit(),
            ).orEmpty()
            val computedTrialEnd = if (plan.trialAvailable && plan.trialDurationDays > 0L) {
                SubscriptionAccessPolicy.addDurationToIsoDate(
                    startIso = current.startDateIso,
                    durationValue = plan.trialDurationDays,
                    unit = PlanDurationUnit.DAYS,
                ).orEmpty()
            } else {
                ""
            }
            val planWarnings = plan.expiryWarningDays.takeIf { it.isNotEmpty() }?.joinToString(", ")
                ?: current.warningDaysCsv
            current.copy(
                selectedPlanId = plan.id,
                expiryDateIso = computedExpiry,
                enableTrial = false,
                trialEndDateIso = computedTrialEnd,
                warningDaysCsv = planWarnings,
                errorMessage = null,
            )
        }
    }

    fun updateAssignForm(transform: (AssignSubscriptionFormState) -> AssignSubscriptionFormState) {
        _assignFormState.update { transform(it).copy(errorMessage = null) }
    }

    fun submitAssignSubscription(availablePlans: List<SubscriptionPlan>, onSuccessNavigateBack: () -> Unit) {
        val form = _assignFormState.value
        val plan = availablePlans.firstOrNull { it.id == form.selectedPlanId }
        val warningDays = SubscriptionAccessPolicy.parseWarningDaysList(form.warningDaysCsv)
        val validationError = when {
            plan == null -> "Select an active subscription plan."
            SubscriptionAccessPolicy.parseIsoDateToStartOfDayUtc(form.startDateIso) == null ->
                "Enter a valid start date (YYYY-MM-DD)."
            SubscriptionAccessPolicy.parseIsoDateToEndOfDayUtc(form.expiryDateIso) == null ->
                "Enter a valid expiry date (YYYY-MM-DD)."
            form.enableTrial && !plan.trialAvailable ->
                "Selected plan does not enable trial periods."
            form.enableTrial && SubscriptionAccessPolicy.parseIsoDateToEndOfDayUtc(form.trialEndDateIso) == null ->
                "Enter a valid trial end date (YYYY-MM-DD)."
            warningDays == null -> "Warning days must be comma-separated integers (1–365)."
            else -> null
        }

        if (validationError != null) {
            _assignFormState.update { it.copy(errorMessage = validationError) }
            return
        }

        viewModelScope.launch {
            _assignFormState.update { it.copy(isSubmitting = true, errorMessage = null) }
            val input = AssignSubscriptionInput(
                hospitalId = form.hospitalId,
                plan = plan!!,
                startDateIso = form.startDateIso.trim(),
                expiryDateIso = form.expiryDateIso.trim(),
                enableTrial = form.enableTrial,
                trialEndDateIso = if (form.enableTrial) form.trialEndDateIso.trim() else null,
                initialStatus = form.initialStatus,
                internalNotes = form.internalNotes,
                warningDays = warningDays!!,
                allowOverlapOverride = form.allowOverlapOverride,
            )
            repository.assignSubscription(input, actorLabel)
                .onSuccess { sub ->
                    _selectedSubscriptionId.value = sub.id
                    _assignFormState.update { it.copy(isSubmitting = false) }
                    _statusMessage.value = "Subscription assigned (${sub.status})."
                    refreshOverviews()
                    onSuccessNavigateBack()
                }
                .onFailure { err ->
                    _assignFormState.update {
                        it.copy(
                            isSubmitting = false,
                            errorMessage = err.localizedMessage ?: "Failed to assign subscription.",
                        )
                    }
                }
        }
    }

    // Lifecycle actions
    fun changeSubscriptionStatus(
        hospitalId: String,
        subscriptionId: String,
        newStatus: SubscriptionStatus,
        cancelEffectiveIso: String? = null,
        note: String? = null,
    ) {
        val cancelTs = if (newStatus == SubscriptionStatus.CANCELLED && !cancelEffectiveIso.isNullOrBlank()) {
            SubscriptionAccessPolicy.parseIsoDateToEndOfDayUtc(cancelEffectiveIso)
        } else {
            null
        }
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateSubscriptionStatus(
                hospitalId = hospitalId,
                subscriptionId = subscriptionId,
                newStatus = newStatus,
                cancellationEffectiveAt = cancelTs,
                note = note,
                actorLabel = actorLabel,
            ).onSuccess {
                _statusMessage.value = "Subscription status updated to ${newStatus.label}."
                refreshOverviews()
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to update subscription status."
            }
            _isBusy.value = false
        }
    }

    fun renewOrExtendSubscription(
        hospitalId: String,
        subscriptionId: String,
        newExpiryIso: String,
        isRenewal: Boolean,
        note: String?,
    ) {
        val newExpiryTs = SubscriptionAccessPolicy.parseIsoDateToEndOfDayUtc(newExpiryIso)
        if (newExpiryTs == null) {
            _statusMessage.value = "Enter a valid date in YYYY-MM-DD format."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            repository.extendOrRenewSubscription(
                hospitalId = hospitalId,
                subscriptionId = subscriptionId,
                newExpiryAt = newExpiryTs,
                reactivateAsStatus = SubscriptionStatus.ACTIVE,
                note = note,
                isRenewal = isRenewal,
                actorLabel = actorLabel,
            ).onSuccess {
                _statusMessage.value = if (isRenewal) "Subscription renewed." else "Subscription extended."
                refreshOverviews()
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Operation failed."
            }
            _isBusy.value = false
        }
    }

    fun sendExpiryNotice(hospitalId: String, hospitalName: String, daysRemaining: Long) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.sendExpiryNotificationNotice(hospitalId, hospitalName, daysRemaining, actorLabel)
                .onSuccess { msg -> _statusMessage.value = msg }
                .onFailure { err -> _statusMessage.value = err.localizedMessage ?: "Failed to send notice." }
            _isBusy.value = false
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    companion object {
        fun provideFactory(
            container: AppContainer,
            actorLabel: String,
        ): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    SubscriptionViewModel(
                        repository = container.subscriptionRepository,
                        actorLabel = actorLabel,
                    )
                }
            }
    }
}
