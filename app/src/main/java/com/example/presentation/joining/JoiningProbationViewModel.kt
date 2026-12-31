package com.example.presentation.joining

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.core.UiState
import com.example.domain.usecase.JoiningProbationPolicy
import com.example.models.CreateJoiningRecordInput
import com.example.models.Department
import com.example.models.Designation
import com.example.models.Employee
import com.example.models.EmployeeDocument
import com.example.models.EmploymentType
import com.example.models.JoiningChecklistItem
import com.example.models.JoiningChecklistTemplate
import com.example.models.JoiningProbationDashboardStats
import com.example.models.JoiningRecord
import com.example.models.JoiningReportFilter
import com.example.models.JoiningStatus
import com.example.models.MonthlyJoiningProbationSummary
import com.example.models.ProbationConfirmationEntry
import com.example.models.ProbationConfirmationInput
import com.example.models.ProbationExtensionEntry
import com.example.models.ProbationExtensionInput
import com.example.models.ProbationPolicy
import com.example.models.ProbationRecord
import com.example.models.ProbationReviewEntry
import com.example.models.ProbationReviewInput
import com.example.models.ProbationStatus
import com.example.models.UnifiedAuthSession
import com.example.models.UserRole
import com.example.repositories.DocumentIdCardRepository
import com.example.repositories.EmployeeManagementRepository
import com.example.repositories.JoiningProbationRepository
import com.example.repositories.OrganizationRepository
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface JoiningProbationScreen {
    data object None : JoiningProbationScreen
    data object Dashboard : JoiningProbationScreen
    data class JoiningDetail(val recordId: String) : JoiningProbationScreen
    data class JoiningForm(val employee: Employee, val editingRecord: JoiningRecord? = null) : JoiningProbationScreen
    data object ChecklistTemplates : JoiningProbationScreen
    data object ProbationPolicyConfig : JoiningProbationScreen
    data class ProbationDetail(val employeeId: String) : JoiningProbationScreen
    data object Reports : JoiningProbationScreen
}

class JoiningProbationViewModel(
    private val repository: JoiningProbationRepository,
    private val employeeRepo: EmployeeManagementRepository,
    private val orgRepo: OrganizationRepository,
    private val documentRepo: DocumentIdCardRepository,
    private val session: UnifiedAuthSession,
) : ViewModel() {

    private val hospitalId: String = session.hospitalId.orEmpty()
    private val actorLabel: String = session.displayLabel.ifBlank { session.role.name }
    val isHospitalAdmin: Boolean = session.role == UserRole.HOSPITAL_ADMIN

    private fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private val backStack = ArrayDeque<JoiningProbationScreen>()
    private val _currentScreen = MutableStateFlow<JoiningProbationScreen>(JoiningProbationScreen.None)
    val currentScreen: StateFlow<JoiningProbationScreen> = _currentScreen.asStateFlow()

    private val _canManage = MutableStateFlow(session.role == UserRole.HOSPITAL_ADMIN)
    val canManage: StateFlow<Boolean> = _canManage.asStateFlow()

    private val _joiningRecords = MutableStateFlow<UiState<List<JoiningRecord>>>(UiState.Loading)
    val joiningRecords: StateFlow<UiState<List<JoiningRecord>>> = _joiningRecords.asStateFlow()

    private val _probationRecords = MutableStateFlow<List<ProbationRecord>>(emptyList())
    val probationRecords: StateFlow<List<ProbationRecord>> = _probationRecords.asStateFlow()

    private val _templates = MutableStateFlow<List<JoiningChecklistTemplate>>(emptyList())
    val templates: StateFlow<List<JoiningChecklistTemplate>> = _templates.asStateFlow()

    private val _policy = MutableStateFlow(ProbationPolicy(id = "default", hospitalId = hospitalId))
    val policy: StateFlow<ProbationPolicy> = _policy.asStateFlow()

    private val _employees = MutableStateFlow<List<Employee>>(emptyList())
    val employees: StateFlow<List<Employee>> = _employees.asStateFlow()

    private val _departments = MutableStateFlow<List<Department>>(emptyList())
    val departments: StateFlow<List<Department>> = _departments.asStateFlow()

    private val _designations = MutableStateFlow<List<Designation>>(emptyList())
    val designations: StateFlow<List<Designation>> = _designations.asStateFlow()

    private val _filter = MutableStateFlow(JoiningReportFilter())
    val filter: StateFlow<JoiningReportFilter> = _filter.asStateFlow()

    private val _checklistItems = MutableStateFlow<UiState<List<JoiningChecklistItem>>>(UiState.Success(emptyList()))
    val checklistItems: StateFlow<UiState<List<JoiningChecklistItem>>> = _checklistItems.asStateFlow()

    private val _employeeDocuments = MutableStateFlow<List<EmployeeDocument>>(emptyList())
    val employeeDocuments: StateFlow<List<EmployeeDocument>> = _employeeDocuments.asStateFlow()

    private val _reviews = MutableStateFlow<UiState<List<ProbationReviewEntry>>>(UiState.Success(emptyList()))
    val reviews: StateFlow<UiState<List<ProbationReviewEntry>>> = _reviews.asStateFlow()

    private val _extensions = MutableStateFlow<UiState<List<ProbationExtensionEntry>>>(UiState.Success(emptyList()))
    val extensions: StateFlow<UiState<List<ProbationExtensionEntry>>> = _extensions.asStateFlow()

    private val _confirmations = MutableStateFlow<UiState<List<ProbationConfirmationEntry>>>(UiState.Success(emptyList()))
    val confirmations: StateFlow<UiState<List<ProbationConfirmationEntry>>> = _confirmations.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private var checklistJob: Job? = null
    private var docsJob: Job? = null
    private var reviewsJob: Job? = null
    private var extensionsJob: Job? = null
    private var confirmationsJob: Job? = null

    val stats: StateFlow<JoiningProbationDashboardStats> = combine(
        _joiningRecords,
        _probationRecords,
    ) { jrState, probs ->
        val jrs = (jrState as? UiState.Success)?.data.orEmpty()
        JoiningProbationPolicy.computeDashboardStats(jrs, probs, todayIso())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), JoiningProbationDashboardStats())

    val filteredJoiningRecords: StateFlow<List<JoiningRecord>> = combine(
        _joiningRecords,
        _probationRecords,
        _filter,
    ) { jrState, probs, flt ->
        val jrs = (jrState as? UiState.Success)?.data.orEmpty()
        val probMap = probs.associateBy { it.employeeId }
        JoiningProbationPolicy.filterJoiningRecords(jrs, probMap, flt, todayIso())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val monthlySummaries: StateFlow<List<MonthlyJoiningProbationSummary>> = combine(
        _joiningRecords,
        _probationRecords,
    ) { jrState, probs ->
        val jrs = (jrState as? UiState.Success)?.data.orEmpty()
        JoiningProbationPolicy.buildMonthlySummaries(jrs, probs)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        if (hospitalId.isNotBlank()) {
            refreshPermissionsAndPolicy()
            observeCoreStreams()
        }
    }

    fun refreshPermissionsAndPolicy() {
        viewModelScope.launch {
            repository.fetchCallerCanManage(hospitalId).onSuccess { _canManage.value = it }
            repository.fetchProbationPolicy(hospitalId).onSuccess { _policy.value = it }
        }
    }

    private fun observeCoreStreams() {
        viewModelScope.launch {
            repository.observeJoiningRecords(hospitalId)
                .catch { _joiningRecords.value = UiState.Error(it.message ?: "Failed to load joining records.") }
                .collect { _joiningRecords.value = UiState.Success(it) }
        }
        viewModelScope.launch {
            repository.observeProbationRecords(hospitalId)
                .catch { _probationRecords.value = emptyList() }
                .collect { _probationRecords.value = it }
        }
        viewModelScope.launch {
            repository.observeChecklistTemplates(hospitalId)
                .catch { _templates.value = emptyList() }
                .collect { _templates.value = it }
        }
        viewModelScope.launch {
            employeeRepo.observeEmployees(hospitalId, 200L)
                .catch { _employees.value = emptyList() }
                .collect { _employees.value = it }
        }
        viewModelScope.launch {
            orgRepo.observeDepartments(hospitalId, 100L)
                .catch { _departments.value = emptyList() }
                .collect { _departments.value = it }
        }
        viewModelScope.launch {
            orgRepo.observeDesignations(hospitalId, 200L)
                .catch { _designations.value = emptyList() }
                .collect { _designations.value = it }
        }
    }

    private fun pushScreen(next: JoiningProbationScreen) {
        val current = _currentScreen.value
        if (current != JoiningProbationScreen.None && current != next) {
            backStack.addLast(current)
        }
        _currentScreen.value = next
    }

    fun navigateBack() {
        val prev = backStack.removeLastOrNull() ?: JoiningProbationScreen.None
        _currentScreen.value = prev
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun openDashboard() {
        backStack.clear()
        refreshPermissionsAndPolicy()
        _currentScreen.value = JoiningProbationScreen.Dashboard
    }

    fun openForEmployee(employee: Employee) {
        val existing = (_joiningRecords.value as? UiState.Success)?.data
            ?.firstOrNull { it.employeeId == employee.id }
        if (existing != null) {
            openJoiningDetail(existing.id)
        } else {
            pushScreen(JoiningProbationScreen.JoiningForm(employee = employee, editingRecord = null))
        }
    }

    fun openCreateJoining(employee: Employee) {
        pushScreen(JoiningProbationScreen.JoiningForm(employee = employee, editingRecord = null))
    }

    fun openEditJoining(record: JoiningRecord) {
        val emp = _employees.value.firstOrNull { it.id == record.employeeId }
            ?: Employee(
                id = record.employeeId,
                hospitalId = record.hospitalId,
                employeeCode = record.employeeCode,
                fullName = record.employeeName,
                departmentId = record.departmentId,
                designationId = record.designationId,
                joiningDateIso = record.joiningDateIso,
                employmentType = record.employmentType,
            )
        pushScreen(JoiningProbationScreen.JoiningForm(employee = emp, editingRecord = record))
    }

    fun openJoiningDetail(recordId: String) {
        _checklistItems.value = UiState.Loading
        checklistJob?.cancel()
        checklistJob = viewModelScope.launch {
            repository.observeChecklistItems(hospitalId, recordId)
                .catch { _checklistItems.value = UiState.Error(it.message ?: "Failed to load checklist.") }
                .collect { _checklistItems.value = UiState.Success(it) }
        }
        docsJob?.cancel()
        docsJob = viewModelScope.launch {
            documentRepo.observeDocumentsForEmployee(hospitalId, recordId)
                .catch { _employeeDocuments.value = emptyList() }
                .collect { _employeeDocuments.value = it }
        }
        pushScreen(JoiningProbationScreen.JoiningDetail(recordId))
    }

    fun openProbationDetail(employeeId: String) {
        _reviews.value = UiState.Loading
        _extensions.value = UiState.Loading
        _confirmations.value = UiState.Loading
        reviewsJob?.cancel()
        reviewsJob = viewModelScope.launch {
            repository.observeProbationReviews(hospitalId, employeeId)
                .catch { _reviews.value = UiState.Error(it.message ?: "Failed to load reviews.") }
                .collect { _reviews.value = UiState.Success(it) }
        }
        extensionsJob?.cancel()
        extensionsJob = viewModelScope.launch {
            repository.observeProbationExtensions(hospitalId, employeeId)
                .catch { _extensions.value = UiState.Error(it.message ?: "Failed to load extensions.") }
                .collect { _extensions.value = UiState.Success(it) }
        }
        confirmationsJob?.cancel()
        confirmationsJob = viewModelScope.launch {
            repository.observeProbationConfirmations(hospitalId, employeeId)
                .catch { _confirmations.value = UiState.Error(it.message ?: "Failed to load confirmations.") }
                .collect { _confirmations.value = UiState.Success(it) }
        }
        docsJob?.cancel()
        docsJob = viewModelScope.launch {
            documentRepo.observeDocumentsForEmployee(hospitalId, employeeId)
                .catch { _employeeDocuments.value = emptyList() }
                .collect { _employeeDocuments.value = it }
        }
        pushScreen(JoiningProbationScreen.ProbationDetail(employeeId))
    }

    fun openChecklistTemplates() = pushScreen(JoiningProbationScreen.ChecklistTemplates)
    fun openProbationPolicyConfig() = pushScreen(JoiningProbationScreen.ProbationPolicyConfig)
    fun openReports() = pushScreen(JoiningProbationScreen.Reports)

    fun updateFilter(transform: (JoiningReportFilter) -> JoiningReportFilter) {
        _filter.update(transform)
    }

    fun resetFilters() {
        _filter.value = JoiningReportFilter()
    }

    fun submitJoiningForm(
        employee: Employee,
        editingRecord: JoiningRecord?,
        joiningDateIso: String,
        departmentId: String,
        designationId: String,
        employmentType: EmploymentType,
        reportingManagerName: String,
        probationApplicable: Boolean,
        joiningStatus: JoiningStatus,
        remarks: String,
        durationMonths: Int?,
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = if (editingRecord == null) {
                repository.createJoiningRecord(
                    CreateJoiningRecordInput(
                        employee = employee,
                        joiningDateIso = joiningDateIso,
                        departmentId = departmentId,
                        designationId = designationId,
                        employmentType = employmentType,
                        reportingManagerName = reportingManagerName,
                        probationApplicable = probationApplicable,
                        joiningStatus = joiningStatus,
                        joiningRemarks = remarks,
                        probationDurationMonths = durationMonths,
                    ),
                    actorLabel = actorLabel,
                ).map { it.id }
            } else {
                repository.updateJoiningRecord(
                    hospitalId = hospitalId,
                    recordId = editingRecord.id,
                    existing = editingRecord,
                    joiningDateIso = joiningDateIso,
                    departmentId = departmentId,
                    designationId = designationId,
                    reportingManagerId = editingRecord.reportingManagerId,
                    reportingManagerName = reportingManagerName,
                    probationApplicable = probationApplicable,
                    joiningStatus = joiningStatus,
                    remarks = remarks,
                ).map { editingRecord.id }
            }
            _isBusy.value = false
            result.onSuccess { recId ->
                _statusMessage.value = if (editingRecord == null) "Joining record created." else "Joining record updated."
                openJoiningDetail(recId)
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "Failed to save joining record."
            }
        }
    }

    fun toggleChecklistItem(
        recordId: String,
        item: JoiningChecklistItem,
        completed: Boolean,
        linkedDocument: EmployeeDocument?,
        remarks: String,
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateChecklistItem(
                hospitalId = hospitalId,
                recordId = recordId,
                item = item,
                completed = completed,
                linkedDocumentId = linkedDocument?.id ?: item.linkedDocumentId,
                linkedDocumentTitle = linkedDocument?.title ?: item.linkedDocumentTitle,
                remarks = remarks,
            ).onSuccess {
                _statusMessage.value = "Checklist item updated."
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "Failed to update checklist."
            }
            _isBusy.value = false
        }
    }

    fun addCustomChecklistItem(record: JoiningRecord, title: String, required: Boolean, linkedCategory: String?) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.addChecklistItemToEmployee(hospitalId, record, title, required, linkedCategory)
                .onSuccess { _statusMessage.value = "Checklist item added." }
                .onFailure { _statusMessage.value = it.message ?: "Failed to add item." }
            _isBusy.value = false
        }
    }

    fun initializeSuggestedTemplates() {
        viewModelScope.launch {
            _isBusy.value = true
            repository.initializeSuggestedChecklistTemplates(hospitalId)
                .onSuccess { _statusMessage.value = "Suggested checklist templates initialized." }
                .onFailure { _statusMessage.value = it.message ?: "Failed to initialize templates." }
            _isBusy.value = false
        }
    }

    fun saveChecklistTemplate(title: String, description: String, required: Boolean, linkedCategory: String?, existingId: String = "") {
        viewModelScope.launch {
            _isBusy.value = true
            repository.saveChecklistTemplate(
                JoiningChecklistTemplate(
                    id = existingId,
                    hospitalId = hospitalId,
                    title = title,
                    description = description,
                    required = required,
                    linkedDocumentCategory = linkedCategory,
                    sortOrder = _templates.value.size + 1,
                    active = true,
                ),
            ).onSuccess { _statusMessage.value = "Checklist template saved." }
                .onFailure { _statusMessage.value = it.message ?: "Failed to save template." }
            _isBusy.value = false
        }
    }

    fun toggleTemplateActive(templateId: String, active: Boolean) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.toggleChecklistTemplateActive(hospitalId, templateId, active)
                .onSuccess { _statusMessage.value = "Template updated." }
                .onFailure { _statusMessage.value = it.message ?: "Update failed." }
            _isBusy.value = false
        }
    }

    fun saveProbationPolicy(updated: ProbationPolicy) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.saveProbationPolicy(updated.copy(hospitalId = hospitalId))
                .onSuccess {
                    _policy.value = updated.copy(hospitalId = hospitalId)
                    _statusMessage.value = "Probation policy saved."
                    navigateBack()
                }
                .onFailure { _statusMessage.value = it.message ?: "Failed to save policy." }
            _isBusy.value = false
        }
    }

    fun submitProbationReview(record: ProbationRecord, input: ProbationReviewInput) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.recordProbationReview(hospitalId, record, input, actorLabel)
                .onSuccess { _statusMessage.value = "Probation review recorded (in-app alert logged; remote scheduler NOT_CONFIGURED)." }
                .onFailure { _statusMessage.value = it.message ?: "Failed to record review." }
            _isBusy.value = false
        }
    }

    fun submitProbationExtension(record: ProbationRecord, input: ProbationExtensionInput) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.extendProbation(hospitalId, record, input, actorLabel)
                .onSuccess { _statusMessage.value = "Probation extended and immutable history recorded." }
                .onFailure { _statusMessage.value = it.message ?: "Extension rejected." }
            _isBusy.value = false
        }
    }

    fun submitEmployeeConfirmation(record: ProbationRecord, input: ProbationConfirmationInput) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.confirmEmployee(hospitalId, record, input, actorLabel)
                .onSuccess { _statusMessage.value = "Employee confirmed. Probation & extension history preserved." }
                .onFailure { _statusMessage.value = it.message ?: "Confirmation rejected." }
            _isBusy.value = false
        }
    }

    companion object {
        fun provideFactory(
            container: AppContainer,
            session: UnifiedAuthSession,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                JoiningProbationViewModel(
                    repository = container.joiningProbationRepository,
                    employeeRepo = container.employeeManagementRepository,
                    orgRepo = container.organizationRepository,
                    documentRepo = container.documentIdCardRepository,
                    session = session,
                ) as T
        }
    }
}
