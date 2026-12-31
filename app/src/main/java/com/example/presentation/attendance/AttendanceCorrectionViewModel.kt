package com.example.presentation.attendance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.domain.usecase.AttendanceCorrectionPolicy
import com.example.domain.usecase.AttendancePolicy
import com.example.models.AttendanceCorrectionConfig
import com.example.models.AttendanceCorrectionFormInput
import com.example.models.AttendanceCorrectionHistoryEntry
import com.example.models.AttendanceCorrectionRequest
import com.example.models.AttendanceCorrectionStatus
import com.example.models.AttendanceCorrectionVersionRecord
import com.example.models.CorrectionDashboardFilter
import com.example.models.CorrectionDashboardMetrics
import com.example.models.CorrectionEmployeeTab
import com.example.models.CorrectionReportRow
import com.example.models.CorrectionReportType
import com.example.models.CorrectionWorkspaceTab
import com.example.models.Department
import com.example.models.Employee
import com.example.models.GpsAttendanceRecord
import com.example.models.PayrollAdjustmentRef
import com.example.models.ShiftDefinition
import com.example.models.UserRole
import com.example.repositories.AttendanceCorrectionRepository
import com.example.repositories.AttendanceRepository
import com.example.repositories.CorrectionCallerAccess
import com.example.repositories.EmployeeManagementRepository
import com.example.repositories.OrganizationRepository
import com.example.repositories.ShiftManagementRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface CorrectionScreen {
    data object None : CorrectionScreen
    data object AdminWorkspace : CorrectionScreen
    data object EmployeeWorkspace : CorrectionScreen
}

sealed interface CorrectionUiEvent {
    data class Message(val text: String) : CorrectionUiEvent
    data class Error(val text: String) : CorrectionUiEvent
}

data class CorrectionUiState(
    val screen: CorrectionScreen = CorrectionScreen.None,
    val employeeOnlyMode: Boolean = false,
    val access: CorrectionCallerAccess = CorrectionCallerAccess(),
    val loading: Boolean = false,
    val saving: Boolean = false,
    val errorMessage: String? = null,
    val todayIso: String = AttendancePolicy.resolveTodayIso("Asia/Kolkata"),
    val workspaceTab: CorrectionWorkspaceTab = CorrectionWorkspaceTab.DASHBOARD,
    val employeeTab: CorrectionEmployeeTab = CorrectionEmployeeTab.RAISE,
    val config: AttendanceCorrectionConfig = AttendanceCorrectionConfig(),
    val allRequests: List<AttendanceCorrectionRequest> = emptyList(),
    val myRequests: List<AttendanceCorrectionRequest> = emptyList(),
    val myAttendanceRecords: List<GpsAttendanceRecord> = emptyList(),
    val payrollRefs: List<PayrollAdjustmentRef> = emptyList(),
    val departments: List<Department> = emptyList(),
    val shifts: List<ShiftDefinition> = emptyList(),
    val selfEmployee: Employee? = null,
    val filter: CorrectionDashboardFilter = CorrectionDashboardFilter(),
    val selectedReportType: CorrectionReportType = CorrectionReportType.EMPLOYEE_WISE,
    val selectedRequestHistory: List<AttendanceCorrectionHistoryEntry> = emptyList(),
    val selectedAttendanceVersions: List<AttendanceCorrectionVersionRecord> = emptyList(),
    val historyDialogRequest: AttendanceCorrectionRequest? = null,
    val exportCsvPreview: String? = null,
    val form: AttendanceCorrectionFormInput = AttendanceCorrectionFormInput(),
) {
    val metrics: CorrectionDashboardMetrics
        get() = AttendanceCorrectionPolicy.buildMetrics(allRequests)

    val filteredRequests: List<AttendanceCorrectionRequest>
        get() = allRequests.filter { r ->
            val q = filter.searchQuery.trim().lowercase()
            val queryOk = q.isEmpty() ||
                r.employeeCode.lowercase().contains(q) ||
                r.employeeName.lowercase().contains(q) ||
                r.employeeId.lowercase().contains(q)
            val deptOk = filter.departmentId.isNullOrBlank() || r.departmentId == filter.departmentId
            val dateOk = filter.dateIso.isBlank() || r.attendanceDate == filter.dateIso.trim()
            val typeOk = filter.correctionType == null || r.parsedType() == filter.correctionType
            val statusOk = filter.status == null || r.parsedStatus() == filter.status
            queryOk && deptOk && dateOk && typeOk && statusOk
        }

    val reportRows: List<CorrectionReportRow>
        get() = AttendanceCorrectionPolicy.buildReport(selectedReportType, filteredRequests)
}

class AttendanceCorrectionViewModel(
    private val hospitalId: String,
    private val actorLabel: String,
    private val selfUserId: String,
    private val selfEmployeeId: String?,
    private val employeeOnlyMode: Boolean,
    private val correctionRepository: AttendanceCorrectionRepository,
    private val attendanceRepository: AttendanceRepository,
    private val organizationRepository: OrganizationRepository? = null,
    private val shiftManagementRepository: ShiftManagementRepository? = null,
    private val employeeRepository: EmployeeManagementRepository? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(CorrectionUiState(employeeOnlyMode = employeeOnlyMode))
    val state: StateFlow<CorrectionUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<CorrectionUiEvent>()
    val events: SharedFlow<CorrectionUiEvent> = _events.asSharedFlow()

    init {
        if (employeeOnlyMode) startEmployeeObservers() else startManagerObservers()
    }

    private fun startManagerObservers() {
        viewModelScope.launch {
            correctionRepository.fetchCallerAccess(hospitalId).onSuccess { acc ->
                _state.update { it.copy(access = acc) }
            }
        }
        viewModelScope.launch {
            correctionRepository.observeConfig(hospitalId).collect { cfg ->
                _state.update { it.copy(config = cfg) }
            }
        }
        viewModelScope.launch {
            correctionRepository.observeAllRequests(hospitalId).collect { list ->
                _state.update { it.copy(allRequests = list) }
                if (_state.value.access.canManageAttendance) {
                    correctionRepository.refreshAggregateStats(hospitalId, list)
                }
            }
        }
        viewModelScope.launch {
            correctionRepository.observePayrollAdjustmentRefs(hospitalId).collect { refs ->
                _state.update { it.copy(payrollRefs = refs) }
            }
        }
        organizationRepository?.let { repo ->
            viewModelScope.launch {
                repo.observeDepartments(hospitalId).collect { depts ->
                    _state.update { it.copy(departments = depts) }
                }
            }
        }
        shiftManagementRepository?.let { repo ->
            viewModelScope.launch {
                repo.observeShifts(hospitalId).collect { list ->
                    _state.update { it.copy(shifts = list) }
                }
            }
        }
    }

    private fun startEmployeeObservers() {
        viewModelScope.launch {
            correctionRepository.observeConfig(hospitalId).collect { cfg ->
                _state.update { it.copy(config = cfg) }
            }
        }
        viewModelScope.launch {
            correctionRepository.observeMyRequests(hospitalId, selfUserId).collect { list ->
                _state.update { it.copy(myRequests = list) }
            }
        }
        viewModelScope.launch {
            attendanceRepository.observeMyAttendance(hospitalId, selfUserId).collect { list ->
                _state.update { it.copy(myAttendanceRecords = list) }
            }
        }
        shiftManagementRepository?.let { repo ->
            viewModelScope.launch {
                repo.observeShifts(hospitalId).collect { list ->
                    _state.update { it.copy(shifts = list) }
                }
            }
        }
        employeeRepository?.let { repo ->
            viewModelScope.launch {
                repo.observeEmployees(hospitalId).collect { emps ->
                    val mine = emps.firstOrNull {
                        (!selfEmployeeId.isNullOrBlank() && it.id == selfEmployeeId) ||
                            (selfUserId.isNotBlank() && it.userId == selfUserId)
                    }
                    _state.update { it.copy(selfEmployee = mine) }
                }
            }
        }
    }

    fun openWorkspace() {
        _state.update {
            it.copy(
                screen = if (employeeOnlyMode) CorrectionScreen.EmployeeWorkspace else CorrectionScreen.AdminWorkspace,
                errorMessage = null,
            )
        }
    }

    fun closeModule() {
        _state.update { it.copy(screen = CorrectionScreen.None, errorMessage = null, historyDialogRequest = null) }
    }

    fun selectWorkspaceTab(tab: CorrectionWorkspaceTab) {
        _state.update { it.copy(workspaceTab = tab) }
    }

    fun selectEmployeeTab(tab: CorrectionEmployeeTab) {
        _state.update { it.copy(employeeTab = tab) }
    }

    fun updateFilter(filter: CorrectionDashboardFilter) {
        _state.update { it.copy(filter = filter) }
    }

    fun selectReportType(type: CorrectionReportType) {
        _state.update { it.copy(selectedReportType = type) }
    }

    fun updateForm(transform: (AttendanceCorrectionFormInput) -> AttendanceCorrectionFormInput) {
        _state.update { it.copy(form = transform(it.form), errorMessage = null) }
    }

    fun selectAttendanceForForm(record: GpsAttendanceRecord) {
        _state.update {
            it.copy(
                form = it.form.copy(
                    attendanceId = record.id,
                    attendanceDate = record.effectiveDateIso(),
                    requestedAttendanceDate = record.effectiveDateIso(),
                    requestedOvernight = record.shiftOvernight,
                ),
                errorMessage = null,
            )
        }
    }

    fun submitRequest() {
        val snap = _state.value
        val emp = snap.selfEmployee ?: Employee(
            id = selfEmployeeId ?: selfUserId,
            hospitalId = hospitalId,
            userId = selfUserId,
            fullName = actorLabel,
            active = true,
            employmentStatus = "ACTIVE",
        )
        val att = snap.myAttendanceRecords.firstOrNull { it.id == snap.form.attendanceId }
        if (att == null) {
            _state.update { it.copy(errorMessage = "Select an attendance record from your history first.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null) }
            val result = correctionRepository.submitCorrectionRequest(
                hospitalId = hospitalId,
                employee = emp,
                attendance = att,
                input = snap.form,
                config = snap.config,
                existingRequests = snap.myRequests,
                todayIso = snap.todayIso,
                actorLabel = actorLabel,
            )
            _state.update { it.copy(saving = false) }
            result.onSuccess {
                _state.update { st ->
                    st.copy(
                        form = AttendanceCorrectionFormInput(),
                        employeeTab = CorrectionEmployeeTab.TRACK,
                    )
                }
                _events.emit(CorrectionUiEvent.Message("Correction request submitted (${it.parsedStatus().label})."))
            }.onFailure { err ->
                _state.update { it.copy(errorMessage = err.message ?: "Failed to submit correction request.") }
            }
        }
    }

    fun cancelOwnRequest(request: AttendanceCorrectionRequest) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            val res = correctionRepository.cancelRequest(hospitalId, request, _state.value.config, actorLabel)
            _state.update { it.copy(saving = false) }
            res.onSuccess {
                _events.emit(CorrectionUiEvent.Message("Correction request cancelled."))
            }.onFailure { err ->
                _events.emit(CorrectionUiEvent.Error(err.message ?: "Could not cancel request."))
            }
        }
    }

    fun hrVerifyOrApprove(request: AttendanceCorrectionRequest, remarks: String) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            val res = correctionRepository.hrVerifyOrApprove(hospitalId, request, _state.value.config, remarks, actorLabel)
            _state.update { it.copy(saving = false) }
            res.onSuccess { status ->
                _events.emit(CorrectionUiEvent.Message("Updated to ${status.label}."))
            }.onFailure { err ->
                _events.emit(CorrectionUiEvent.Error(err.message ?: "Verification failed."))
            }
        }
    }

    fun adminApprove(request: AttendanceCorrectionRequest, remarks: String) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            val res = correctionRepository.adminApprove(hospitalId, request, _state.value.config, remarks, actorLabel)
            _state.update { it.copy(saving = false) }
            res.onSuccess {
                _events.emit(CorrectionUiEvent.Message("Request approved. Ready to apply safely."))
            }.onFailure { err ->
                _events.emit(CorrectionUiEvent.Error(err.message ?: "Approval failed."))
            }
        }
    }

    fun rejectRequest(request: AttendanceCorrectionRequest, remarks: String) {
        val acc = _state.value.access
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            val res = correctionRepository.rejectRequest(
                hospitalId = hospitalId,
                request = request,
                actorRole = acc.role,
                canManageAttendance = acc.canManageAttendance,
                remarks = remarks,
                actorLabel = actorLabel,
            )
            _state.update { it.copy(saving = false) }
            res.onSuccess {
                _events.emit(CorrectionUiEvent.Message("Correction request rejected."))
            }.onFailure { err ->
                _events.emit(CorrectionUiEvent.Error(err.message ?: "Rejection failed."))
            }
        }
    }

    fun applyCorrection(request: AttendanceCorrectionRequest) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            val res = correctionRepository.applyApprovedCorrection(hospitalId, request, actorLabel)
            _state.update { it.copy(saving = false) }
            res.onSuccess {
                _events.emit(CorrectionUiEvent.Message("Correction applied. Original GPS/selfie and version history preserved."))
            }.onFailure { err ->
                _events.emit(CorrectionUiEvent.Error(err.message ?: "Correction application failed (recoverable)."))
            }
        }
    }

    fun saveConfig(config: AttendanceCorrectionConfig) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            val res = correctionRepository.saveConfig(hospitalId, config, actorLabel)
            _state.update { it.copy(saving = false) }
            res.onSuccess {
                _events.emit(CorrectionUiEvent.Message("Correction workflow settings saved."))
            }.onFailure { err ->
                _events.emit(CorrectionUiEvent.Error(err.message ?: "Failed to save workflow settings."))
            }
        }
    }

    fun openHistoryDialog(request: AttendanceCorrectionRequest) {
        _state.update {
            it.copy(
                historyDialogRequest = request,
                selectedRequestHistory = emptyList(),
                selectedAttendanceVersions = emptyList(),
            )
        }
        viewModelScope.launch {
            correctionRepository.observeRequestHistory(hospitalId, request.id).collect { list ->
                if (_state.value.historyDialogRequest?.id == request.id) {
                    _state.update { it.copy(selectedRequestHistory = list) }
                }
            }
        }
        viewModelScope.launch {
            correctionRepository.observeAttendanceVersions(hospitalId, request.attendanceId).collect { list ->
                if (_state.value.historyDialogRequest?.id == request.id) {
                    _state.update { it.copy(selectedAttendanceVersions = list) }
                }
            }
        }
    }

    fun dismissHistoryDialog() {
        _state.update { it.copy(historyDialogRequest = null) }
    }

    fun exportCsv() {
        val csv = AttendanceCorrectionPolicy.buildCsv(_state.value.filteredRequests)
        _state.update { it.copy(exportCsvPreview = csv) }
    }

    fun dismissCsv() {
        _state.update { it.copy(exportCsvPreview = null) }
    }

    companion object {
        fun managerFactory(
            hospitalId: String,
            actorLabel: String,
            selfUserId: String,
            correctionRepository: AttendanceCorrectionRepository,
            attendanceRepository: AttendanceRepository,
            organizationRepository: OrganizationRepository,
            shiftManagementRepository: ShiftManagementRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = AttendanceCorrectionViewModel(
                hospitalId = hospitalId,
                actorLabel = actorLabel,
                selfUserId = selfUserId,
                selfEmployeeId = null,
                employeeOnlyMode = false,
                correctionRepository = correctionRepository,
                attendanceRepository = attendanceRepository,
                organizationRepository = organizationRepository,
                shiftManagementRepository = shiftManagementRepository,
            ) as T
        }

        fun employeeFactory(
            hospitalId: String,
            actorLabel: String,
            selfUserId: String,
            selfEmployeeId: String?,
            correctionRepository: AttendanceCorrectionRepository,
            attendanceRepository: AttendanceRepository,
            shiftManagementRepository: ShiftManagementRepository,
            employeeRepository: EmployeeManagementRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = AttendanceCorrectionViewModel(
                hospitalId = hospitalId,
                actorLabel = actorLabel,
                selfUserId = selfUserId,
                selfEmployeeId = selfEmployeeId,
                employeeOnlyMode = true,
                correctionRepository = correctionRepository,
                attendanceRepository = attendanceRepository,
                shiftManagementRepository = shiftManagementRepository,
                employeeRepository = employeeRepository,
            ) as T
        }
    }
}
