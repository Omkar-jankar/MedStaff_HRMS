package com.example.presentation.documents

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.core.UiState
import com.example.domain.usecase.DocumentIdCardPolicy
import com.example.models.CreateDocumentInput
import com.example.models.Department
import com.example.models.Designation
import com.example.models.DocumentCategory
import com.example.models.DocumentDashboardStats
import com.example.models.DocumentFileMetadata
import com.example.models.DocumentFilter
import com.example.models.DocumentVerificationHistoryEntry
import com.example.models.DocumentVerificationStatus
import com.example.models.Employee
import com.example.models.EmployeeDocument
import com.example.models.EmployeeIdCard
import com.example.models.Hospital
import com.example.models.QrVerificationPreview
import com.example.models.UnifiedAuthSession
import com.example.models.UpdateDocumentInput
import com.example.models.UserRole
import com.example.repositories.DocumentIdCardRepository
import com.example.repositories.EmployeeManagementRepository
import com.example.repositories.OrganizationRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface DocumentWorkspaceScreen {
    data object None : DocumentWorkspaceScreen
    data object Dashboard : DocumentWorkspaceScreen
    data class EmployeeDocs(val employee: Employee) : DocumentWorkspaceScreen
    data class DocumentForm(val employee: Employee, val editingDoc: EmployeeDocument? = null) : DocumentWorkspaceScreen
    data class DocumentDetail(val document: EmployeeDocument) : DocumentWorkspaceScreen
    data class DigitalIdCard(val employee: Employee) : DocumentWorkspaceScreen
}

data class DocumentFormState(
    val editingDocId: String? = null,
    val category: DocumentCategory = DocumentCategory.AADHAAR_CARD,
    val title: String = "",
    val rawDocumentNumber: String = "",
    val existingMaskedNumber: String? = null,
    val issueDateIso: String = "",
    val expiryDateIso: String = "",
    val fileMetadata: DocumentFileMetadata? = null,
    val fileError: String? = null,
    val fieldErrors: Map<String, String> = emptyMap(),
    val submitError: String? = null,
    val isSubmitting: Boolean = false,
)

class DocumentIdCardViewModel(
    private val repository: DocumentIdCardRepository,
    private val employeeRepository: EmployeeManagementRepository,
    private val orgRepository: OrganizationRepository,
    private val session: UnifiedAuthSession,
) : ViewModel() {

    val hospitalId: String = session.hospitalId.orEmpty()
    private val actorLabel: String = session.displayLabel.ifBlank { session.normalizedUserId }

    private val backStack = ArrayDeque<DocumentWorkspaceScreen>()
    private val _currentScreen = MutableStateFlow<DocumentWorkspaceScreen>(DocumentWorkspaceScreen.None)
    val currentScreen: StateFlow<DocumentWorkspaceScreen> = _currentScreen.asStateFlow()

    private val _canManageDocuments = MutableStateFlow(session.role == UserRole.HOSPITAL_ADMIN)
    val canManageDocuments: StateFlow<Boolean> = _canManageDocuments.asStateFlow()

    private val _hospital = MutableStateFlow<Hospital?>(null)
    val hospital: StateFlow<Hospital?> = _hospital.asStateFlow()

    private val _employees = MutableStateFlow<List<Employee>>(emptyList())
    val employees: StateFlow<List<Employee>> = _employees.asStateFlow()

    private val _departments = MutableStateFlow<List<Department>>(emptyList())
    val departments: StateFlow<List<Department>> = _departments.asStateFlow()

    private val _designations = MutableStateFlow<List<Designation>>(emptyList())
    val designations: StateFlow<List<Designation>> = _designations.asStateFlow()

    private val _documentsState = MutableStateFlow<UiState<List<EmployeeDocument>>>(UiState.Loading)
    val documentsState: StateFlow<UiState<List<EmployeeDocument>>> = _documentsState.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _statusFilter = MutableStateFlow(DocumentFilter.ALL)
    val statusFilter: StateFlow<DocumentFilter> = _statusFilter.asStateFlow()

    private val _categoryFilter = MutableStateFlow<DocumentCategory?>(null)
    val categoryFilter: StateFlow<DocumentCategory?> = _categoryFilter.asStateFlow()

    private val _selectedDocument = MutableStateFlow<EmployeeDocument?>(null)
    val selectedDocument: StateFlow<EmployeeDocument?> = _selectedDocument.asStateFlow()

    private val _verificationHistory = MutableStateFlow<UiState<List<DocumentVerificationHistoryEntry>>>(UiState.Success(emptyList()))
    val verificationHistory: StateFlow<UiState<List<DocumentVerificationHistoryEntry>>> = _verificationHistory.asStateFlow()

    private val _currentIdCard = MutableStateFlow<EmployeeIdCard?>(null)
    val currentIdCard: StateFlow<EmployeeIdCard?> = _currentIdCard.asStateFlow()

    private val _formState = MutableStateFlow(DocumentFormState())
    val formState: StateFlow<DocumentFormState> = _formState.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    val stats: StateFlow<DocumentDashboardStats> = _documentsState
        .combine(_statusFilter) { state, _ ->
            DocumentDashboardStats.fromDocuments((state as? UiState.Success)?.data.orEmpty())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DocumentDashboardStats())

    val filteredDocuments: StateFlow<List<EmployeeDocument>> = combine(
        _documentsState,
        _searchQuery,
        _statusFilter,
        _categoryFilter,
    ) { state, query, statusF, catF ->
        val list = (state as? UiState.Success)?.data.orEmpty()
        val q = query.trim().lowercase()
        list.filter { doc ->
            val matchCat = catF == null || doc.parsedCategory() == catF
            val matchStatus = when (statusF) {
                DocumentFilter.ALL -> true
                DocumentFilter.PENDING -> !doc.isArchived() && doc.parsedVerificationStatus() == DocumentVerificationStatus.PENDING
                DocumentFilter.VERIFIED -> !doc.isArchived() && doc.parsedVerificationStatus() == DocumentVerificationStatus.VERIFIED
                DocumentFilter.REJECTED -> !doc.isArchived() && doc.parsedVerificationStatus() == DocumentVerificationStatus.REJECTED
                DocumentFilter.ARCHIVED -> doc.isArchived()
                DocumentFilter.PENDING_STORAGE -> doc.storageStatus == "PENDING_STORAGE"
            }
            val matchQuery = q.isEmpty() ||
                doc.title.lowercase().contains(q) ||
                doc.employeeName.lowercase().contains(q) ||
                doc.employeeCode.lowercase().contains(q) ||
                doc.parsedCategory().label.lowercase().contains(q)
            matchCat && matchStatus && matchQuery
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var docsJob: Job? = null
    private var historyJob: Job? = null
    private var idCardJob: Job? = null
    private var empJob: Job? = null
    private var orgDeptsJob: Job? = null
    private var orgDesigsJob: Job? = null

    init {
        if (hospitalId.isNotBlank()) {
            refreshCallerPermission()
            loadHospital()
        }
    }

    fun refreshCallerPermission() {
        if (hospitalId.isBlank() || session.role == UserRole.EMPLOYEE) {
            _canManageDocuments.value = false
            return
        }
        viewModelScope.launch {
            repository.fetchCallerCanManageDocuments(hospitalId).onSuccess { allowed ->
                _canManageDocuments.value = allowed
            }
        }
    }

    private fun loadHospital() {
        viewModelScope.launch {
            repository.fetchHospital(hospitalId).onSuccess { _hospital.value = it }
        }
    }

    private fun ensureOrgAndEmployees() {
        if (hospitalId.isBlank()) return
        if (orgDeptsJob == null) {
            orgDeptsJob = viewModelScope.launch {
                orgRepository.observeDepartments(hospitalId, 200L).collect { _departments.value = it }
            }
        }
        if (orgDesigsJob == null) {
            orgDesigsJob = viewModelScope.launch {
                orgRepository.observeDesignations(hospitalId, 400L).collect { _designations.value = it }
            }
        }
        if (session.role != UserRole.EMPLOYEE && empJob == null) {
            empJob = viewModelScope.launch {
                employeeRepository.observeEmployees(hospitalId, 200L).collect { _employees.value = it }
            }
        }
    }

    private fun pushScreen(next: DocumentWorkspaceScreen) {
        backStack.addLast(_currentScreen.value)
        _currentScreen.value = next
    }

    fun navigateBack() {
        _currentScreen.value = if (backStack.isNotEmpty()) backStack.removeLast() else DocumentWorkspaceScreen.None
    }

    fun openDashboard() {
        ensureOrgAndEmployees()
        refreshHospitalDocuments()
        pushScreen(DocumentWorkspaceScreen.Dashboard)
    }

    fun refreshHospitalDocuments() {
        if (hospitalId.isBlank()) return
        _documentsState.value = UiState.Loading
        viewModelScope.launch {
            repository.fetchDocumentsForHospital(hospitalId)
                .onSuccess { _documentsState.value = UiState.Success(it) }
                .onFailure { err -> _documentsState.value = UiState.Error(err.message ?: "Unable to load documents.") }
        }
    }

    fun openEmployeeDocuments(employee: Employee) {
        ensureOrgAndEmployees()
        docsJob?.cancel()
        _documentsState.value = UiState.Loading
        docsJob = viewModelScope.launch {
            repository.observeDocumentsForEmployee(hospitalId, employee.id)
                .collect { _documentsState.value = UiState.Success(it) }
        }
        pushScreen(DocumentWorkspaceScreen.EmployeeDocs(employee))
    }

    fun openMyDocumentsForSelf() {
        val empId = session.employeeId?.takeIf { it.isNotBlank() }
        if (empId == null) {
            _statusMessage.value = "No employee profile is linked to this account yet."
            return
        }
        ensureOrgAndEmployees()
        val selfEmp = Employee(
            id = empId,
            hospitalId = hospitalId,
            userId = session.uid,
            employeeCode = session.normalizedUserId,
            fullName = session.displayLabel,
        )
        openEmployeeDocuments(selfEmp)
    }

    fun openCreateDocument(employee: Employee) {
        _formState.value = DocumentFormState()
        pushScreen(DocumentWorkspaceScreen.DocumentForm(employee = employee, editingDoc = null))
    }

    fun openEditDocument(doc: EmployeeDocument) {
        val emp = _employees.value.firstOrNull { it.id == doc.employeeId } ?: Employee(
            id = doc.employeeId,
            hospitalId = doc.hospitalId,
            userId = doc.employeeUserId,
            employeeCode = doc.employeeCode,
            fullName = doc.employeeName,
        )
        _formState.value = DocumentFormState(
            editingDocId = doc.id,
            category = doc.parsedCategory(),
            title = doc.title,
            existingMaskedNumber = doc.maskedDocumentNumber,
            issueDateIso = doc.issueDateIso.orEmpty(),
            expiryDateIso = doc.expiryDateIso.orEmpty(),
        )
        pushScreen(DocumentWorkspaceScreen.DocumentForm(employee = emp, editingDoc = doc))
    }

    fun openDocumentDetail(doc: EmployeeDocument) {
        _selectedDocument.value = doc
        historyJob?.cancel()
        _verificationHistory.value = UiState.Loading
        historyJob = viewModelScope.launch {
            repository.observeVerificationHistory(doc.hospitalId, doc.employeeId, doc.id)
                .collect { _verificationHistory.value = UiState.Success(it) }
        }
        pushScreen(DocumentWorkspaceScreen.DocumentDetail(doc))
    }

    fun openDigitalIdCard(employee: Employee) {
        ensureOrgAndEmployees()
        loadHospital()
        idCardJob?.cancel()
        idCardJob = viewModelScope.launch {
            repository.observeIdCard(hospitalId, employee.id).collect { card ->
                _currentIdCard.value = card
            }
        }
        pushScreen(DocumentWorkspaceScreen.DigitalIdCard(employee))
    }

    fun openMyIdCardForSelf() {
        val empId = session.employeeId?.takeIf { it.isNotBlank() }
        if (empId == null) {
            _statusMessage.value = "No employee profile is linked to this account yet."
            return
        }
        ensureOrgAndEmployees()
        loadHospital()
        viewModelScope.launch {
            val emp = employeeRepository.observeEmployee(hospitalId, empId).firstOrNull()
            if (emp != null) {
                openDigitalIdCard(emp)
            } else {
                _statusMessage.value = "Employee profile could not be loaded."
            }
        }
    }

    fun onSearchChanged(q: String) { _searchQuery.value = q }
    fun onStatusFilterSelected(f: DocumentFilter) { _statusFilter.value = f }
    fun onCategoryFilterSelected(c: DocumentCategory?) { _categoryFilter.value = c }
    fun updateForm(transform: (DocumentFormState) -> DocumentFormState) { _formState.update(transform) }

    fun onFileSelected(fileName: String, mimeType: String?, sizeBytes: Long, localUri: String) {
        val check = DocumentIdCardPolicy.validateFileSelection(fileName, mimeType, sizeBytes)
        if (!check.isValid) {
            _formState.update { it.copy(fileMetadata = null, fileError = check.error) }
            return
        }
        _formState.update {
            it.copy(
                fileMetadata = DocumentFileMetadata(
                    fileName = fileName,
                    extension = check.normalizedExtension,
                    mimeType = check.normalizedMimeType,
                    sizeBytes = sizeBytes,
                    localUri = localUri,
                ),
                fileError = null,
            )
        }
    }

    fun submitForm(employee: Employee, editingDoc: EmployeeDocument?) {
        val f = _formState.value
        val v = DocumentIdCardPolicy.validateDocumentInput(
            f.title, f.rawDocumentNumber, f.issueDateIso, f.expiryDateIso,
        )
        if (!v.isValid) {
            val errs = buildMap {
                v.titleError?.let { put("title", it) }
                v.documentNumberError?.let { put("number", it) }
                v.issueDateError?.let { put("issueDate", it) }
                v.expiryDateError?.let { put("expiryDate", it) }
            }
            _formState.update { it.copy(fieldErrors = errs, submitError = null) }
            return
        }
        _formState.update { it.copy(isSubmitting = true, fieldErrors = emptyMap(), submitError = null) }
        viewModelScope.launch {
            if (editingDoc != null) {
                repository.updateDocument(
                    hospitalId = hospitalId,
                    employeeId = employee.id,
                    documentId = editingDoc.id,
                    existing = editingDoc,
                    input = UpdateDocumentInput(
                        category = f.category,
                        title = f.title,
                        rawDocumentNumber = f.rawDocumentNumber,
                        keepExistingMaskedNumber = true,
                        issueDateIso = f.issueDateIso,
                        expiryDateIso = f.expiryDateIso,
                        fileMetadata = f.fileMetadata,
                    ),
                    actorLabel = actorLabel,
                ).onSuccess {
                    _formState.update { it.copy(isSubmitting = false) }
                    _statusMessage.value = "Document metadata updated."
                    navigateBack()
                }.onFailure { err ->
                    _formState.update { it.copy(isSubmitting = false, submitError = err.message ?: "Update failed.") }
                }
            } else {
                repository.createDocument(
                    input = CreateDocumentInput(
                        hospitalId = hospitalId,
                        employeeId = employee.id,
                        employeeCode = employee.employeeCode,
                        employeeName = employee.fullName,
                        employeeUserId = employee.userId,
                        category = f.category,
                        title = f.title,
                        rawDocumentNumber = f.rawDocumentNumber,
                        issueDateIso = f.issueDateIso,
                        expiryDateIso = f.expiryDateIso,
                        fileMetadata = f.fileMetadata,
                    ),
                    actorLabel = actorLabel,
                ).onSuccess { created ->
                    _formState.update { it.copy(isSubmitting = false) }
                    _statusMessage.value = if (created.storageStatus == "PENDING_STORAGE") {
                        "Document saved (PENDING_STORAGE — not uploaded to remote storage)."
                    } else {
                        "Document metadata saved as PENDING verification."
                    }
                    navigateBack()
                }.onFailure { err ->
                    _formState.update { it.copy(isSubmitting = false, submitError = err.message ?: "Save failed.") }
                }
            }
        }
    }

    fun reviewDocument(doc: EmployeeDocument, targetStatus: DocumentVerificationStatus, remarks: String) {
        _isBusy.value = true
        viewModelScope.launch {
            repository.reviewDocument(
                hospitalId = doc.hospitalId,
                employeeId = doc.employeeId,
                document = doc,
                targetStatus = targetStatus,
                remarks = remarks,
                actorLabel = actorLabel,
            ).onSuccess {
                _selectedDocument.value = doc.copy(
                    verificationStatus = targetStatus.name,
                    verificationRemarks = remarks.trim().ifBlank { null },
                    archived = targetStatus == DocumentVerificationStatus.ARCHIVED,
                )
                _statusMessage.value = "Document marked as ${targetStatus.label}."
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "Status update failed."
            }
            _isBusy.value = false
        }
    }

    fun generateOrRotateIdCard(employee: Employee, validUntilIso: String?) {
        _isBusy.value = true
        viewModelScope.launch {
            repository.generateOrRotateIdCard(
                hospitalId = hospitalId,
                employeeId = employee.id,
                employeeUserId = employee.userId,
                employeeCode = employee.employeeCode,
                validUntilIso = validUntilIso,
                actorLabel = actorLabel,
            ).onSuccess { card ->
                _currentIdCard.value = card
                _statusMessage.value = "Digital ID Card QR token updated (verification backend: NOT_CONFIGURED)."
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "Unable to generate ID card token."
            }
            _isBusy.value = false
        }
    }

    fun buildQrPreview(employee: Employee): QrVerificationPreview {
        val hosp = _hospital.value
        val card = _currentIdCard.value
        val validity = when {
            card == null -> "NOT_ISSUED"
            !employee.isRecordActive() -> "INACTIVE_EMPLOYEE"
            else -> card.cardStatus
        }
        return QrVerificationPreview(
            employeeCode = employee.employeeCode,
            employeeName = employee.fullName,
            hospitalName = hosp?.name.orEmpty().ifBlank { hospitalId },
            employmentStatus = employee.employmentStatus,
            cardValidityStatus = validity,
            verificationBackendStatus = "NOT_CONFIGURED",
        )
    }

    fun postStatusMessage(msg: String) { _statusMessage.value = msg }
    fun clearStatusMessage() { _statusMessage.value = null }

    companion object {
        fun provideFactory(
            container: AppContainer,
            session: UnifiedAuthSession,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                DocumentIdCardViewModel(
                    repository = container.documentIdCardRepository,
                    employeeRepository = container.employeeManagementRepository,
                    orgRepository = container.organizationRepository,
                    session = session,
                ) as T
        }
    }
}
