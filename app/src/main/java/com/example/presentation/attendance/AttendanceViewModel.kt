package com.example.presentation.attendance

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.NetworkMonitor
import com.example.data.local.PendingAttendanceEntity
import com.example.domain.usecase.AttendancePolicy
import com.example.models.AttendanceAuditEntry
import com.example.models.AttendanceCaptureAction
import com.example.models.AttendanceDashboardFilter
import com.example.models.AttendanceDashboardMetrics
import com.example.models.AttendanceEmployeeTab
import com.example.models.AttendanceLocationConfig
import com.example.models.AttendanceLocationFormInput
import com.example.models.AttendanceRecordStatus
import com.example.models.AttendanceValidationStatus
import com.example.models.AttendanceWorkspaceTab
import com.example.models.Department
import com.example.models.Employee
import com.example.models.GeofenceEvaluation
import com.example.models.GpsAttendanceRecord
import com.example.models.LocationReading
import com.example.models.OutdoorDutyFormInput
import com.example.models.OutdoorDutyRequest
import com.example.models.ShiftAssignment
import com.example.models.ShiftDefinition
import com.example.repositories.AttendanceCallerAccess
import com.example.repositories.AttendanceRepository
import com.example.repositories.EmployeeManagementRepository
import com.example.repositories.OrganizationRepository
import com.example.repositories.ShiftAssignmentRepository
import com.example.repositories.ShiftManagementRepository
import com.example.services.AttendanceLocationProvider
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface AttendanceScreen {
    data object None : AttendanceScreen
    data object AdminWorkspace : AttendanceScreen
    data class LocationForm(val editing: AttendanceLocationConfig?) : AttendanceScreen
    data object EmployeeWorkspace : AttendanceScreen
    data class LiveSelfie(val action: AttendanceCaptureAction) : AttendanceScreen
}

sealed interface AttendanceUiEvent {
    data class Message(val text: String) : AttendanceUiEvent
    data class Error(val text: String) : AttendanceUiEvent
}

data class AttendanceUiState(
    val screen: AttendanceScreen = AttendanceScreen.None,
    val employeeOnlyMode: Boolean = false,
    val access: AttendanceCallerAccess = AttendanceCallerAccess(),
    val isOnline: Boolean = true,
    val loading: Boolean = false,
    val saving: Boolean = false,
    val capturingLocation: Boolean = false,
    val errorMessage: String? = null,
    val todayIso: String = AttendancePolicy.resolveTodayIso("Asia/Kolkata"),
    val workspaceTab: AttendanceWorkspaceTab = AttendanceWorkspaceTab.DASHBOARD,
    val employeeTab: AttendanceEmployeeTab = AttendanceEmployeeTab.TODAY,
    val locations: List<AttendanceLocationConfig> = emptyList(),
    val allRecords: List<GpsAttendanceRecord> = emptyList(),
    val myRecords: List<GpsAttendanceRecord> = emptyList(),
    val outdoorDutyRequests: List<OutdoorDutyRequest> = emptyList(),
    val myOutdoorDutyRequests: List<OutdoorDutyRequest> = emptyList(),
    val auditEntries: List<AttendanceAuditEntry> = emptyList(),
    val showAuditDialog: Boolean = false,
    val exportCsvPreview: String? = null,
    val employees: List<Employee> = emptyList(),
    val selfEmployee: Employee? = null,
    val departments: List<Department> = emptyList(),
    val shifts: List<ShiftDefinition> = emptyList(),
    val shiftAssignments: List<ShiftAssignment> = emptyList(),
    val filter: AttendanceDashboardFilter = AttendanceDashboardFilter(dateIso = AttendancePolicy.resolveTodayIso("Asia/Kolkata")),
    val offlineQueue: List<PendingAttendanceEntity> = emptyList(),
    // Live capture flow state
    val pendingAction: AttendanceCaptureAction? = null,
    val currentReading: LocationReading? = null,
    val geofenceEvaluation: GeofenceEvaluation? = null,
    val capturedSelfiePreview: Bitmap? = null,
    val outdoorForm: OutdoorDutyFormInput = OutdoorDutyFormInput(dutyDateIso = AttendancePolicy.resolveTodayIso("Asia/Kolkata")),
) {
    val activeLocations: List<AttendanceLocationConfig>
        get() = locations.filter { it.isOperational() }

    val todayRecord: GpsAttendanceRecord?
        get() = myRecords.firstOrNull { it.effectiveDateIso() == todayIso }
            ?: myRecords.firstOrNull { it.shiftOvernight && it.hasCheckIn() && !it.hasCheckOut() }

    val todayShiftPair: Pair<ShiftAssignment?, ShiftDefinition?>
        get() = selfEmployee?.let { emp ->
            AttendancePolicy.resolveShiftForDate(
                assignments = shiftAssignments,
                shifts = shifts,
                employeeId = emp.id,
                dateIso = todayIso,
                timezoneId = activeLocations.firstOrNull()?.hospitalTimezone ?: "Asia/Kolkata",
            )
        } ?: (null to null)

    val filteredRecords: List<GpsAttendanceRecord>
        get() = allRecords.filter { r ->
            val dateOk = filter.dateIso.isBlank() || r.effectiveDateIso() == filter.dateIso
            val deptOk = filter.departmentId.isNullOrBlank() || r.departmentId == filter.departmentId
            val shiftOk = filter.shiftId.isNullOrBlank() || r.shiftId == filter.shiftId
            val q = filter.searchQuery.trim().lowercase()
            val queryOk = q.isEmpty() ||
                r.employeeCode.lowercase().contains(q) ||
                r.employeeName.lowercase().contains(q) ||
                r.employeeId.lowercase().contains(q)
            dateOk && deptOk && shiftOk && queryOk
        }

    val dashboardMetrics: AttendanceDashboardMetrics
        get() = AttendancePolicy.buildDashboardMetrics(
            employees = employees,
            recordsForDate = allRecords.filter { filter.dateIso.isBlank() || it.effectiveDateIso() == filter.dateIso },
            outdoorDutyRequests = outdoorDutyRequests,
        )

    val approvedOutdoorForToday: OutdoorDutyRequest?
        get() = myOutdoorDutyRequests.firstOrNull { it.isApproved() && it.dutyDateIso == todayIso }
}

class AttendanceViewModel private constructor(
    private val hospitalId: String,
    private val actorLabel: String,
    private val selfEmployeeId: String?,
    private val selfUserId: String,
    private val employeeOnlyMode: Boolean,
    private val attendanceRepository: AttendanceRepository,
    private val locationProvider: AttendanceLocationProvider,
    private val networkMonitor: NetworkMonitor,
    private val shiftAssignmentRepository: ShiftAssignmentRepository?,
    private val shiftManagementRepository: ShiftManagementRepository?,
    private val employeeRepository: EmployeeManagementRepository?,
    private val organizationRepository: OrganizationRepository?,
) : ViewModel() {

    private val _state = MutableStateFlow(
        AttendanceUiState(
            employeeOnlyMode = employeeOnlyMode,
            isOnline = networkMonitor.isCurrentlyOnline(),
        ),
    )
    val state: StateFlow<AttendanceUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<AttendanceUiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<AttendanceUiEvent> = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            networkMonitor.isOnline.collect { online ->
                _state.update { it.copy(isOnline = online) }
                if (online && selfUserId.isNotBlank()) {
                    attendanceRepository.revalidateAndFlagStaleOfflineQueue(hospitalId, selfUserId, System.currentTimeMillis())
                }
            }
        }
        viewModelScope.launch {
            val access = attendanceRepository.fetchCallerAccess(hospitalId)
                .getOrDefault(AttendanceCallerAccess(uid = selfUserId))
            _state.update { it.copy(access = access) }
        }
        if (employeeOnlyMode) {
            observeEmployeeStreams()
        } else {
            observeManagerStreams()
        }
    }

    private fun observeManagerStreams() {
        viewModelScope.launch {
            attendanceRepository.observeLocations(hospitalId, activeOnly = false).collect { locs ->
                val tz = locs.firstOrNull { it.isOperational() }?.hospitalTimezone ?: "Asia/Kolkata"
                val today = AttendancePolicy.resolveTodayIso(tz)
                _state.update { it.copy(locations = locs, todayIso = today) }
            }
        }
        viewModelScope.launch {
            attendanceRepository.observeHospitalAttendance(hospitalId).collect { list ->
                _state.update { it.copy(allRecords = list) }
            }
        }
        viewModelScope.launch {
            attendanceRepository.observeOutdoorDutyRequests(hospitalId).collect { list ->
                _state.update { it.copy(outdoorDutyRequests = list) }
            }
        }
        viewModelScope.launch {
            attendanceRepository.observeAuditEntries(hospitalId).collect { list ->
                _state.update { it.copy(auditEntries = list) }
            }
        }
        employeeRepository?.let { repo ->
            viewModelScope.launch {
                repo.observeEmployees(hospitalId).collect { emps ->
                    _state.update { it.copy(employees = emps) }
                }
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

    private fun observeEmployeeStreams() {
        viewModelScope.launch {
            attendanceRepository.observeLocations(hospitalId, activeOnly = true).collect { locs ->
                val tz = locs.firstOrNull()?.hospitalTimezone ?: "Asia/Kolkata"
                _state.update { it.copy(locations = locs, todayIso = AttendancePolicy.resolveTodayIso(tz)) }
            }
        }
        if (selfUserId.isNotBlank()) {
            viewModelScope.launch {
                attendanceRepository.observeMyAttendance(hospitalId, selfUserId).collect { list ->
                    _state.update { it.copy(myRecords = list) }
                }
            }
            viewModelScope.launch {
                attendanceRepository.observeMyOutdoorDutyRequests(hospitalId, selfUserId).collect { list ->
                    _state.update { it.copy(myOutdoorDutyRequests = list) }
                }
            }
            viewModelScope.launch {
                attendanceRepository.observeOfflineQueue(hospitalId, selfUserId).collect { q ->
                    _state.update { it.copy(offlineQueue = q) }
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
        shiftAssignmentRepository?.let { repo ->
            viewModelScope.launch {
                repo.observeMyAssignments(hospitalId, selfEmployeeId, selfUserId).collect { list ->
                    _state.update { it.copy(shiftAssignments = list) }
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

    fun openWorkspace() {
        _state.update {
            it.copy(
                screen = if (employeeOnlyMode) AttendanceScreen.EmployeeWorkspace else AttendanceScreen.AdminWorkspace,
                errorMessage = null,
            )
        }
    }

    fun closeModule() {
        _state.update {
            it.copy(
                screen = AttendanceScreen.None,
                capturedSelfiePreview = null,
                pendingAction = null,
                errorMessage = null,
            )
        }
    }

    fun navigateBack() {
        _state.update {
            val next = when (it.screen) {
                is AttendanceScreen.LocationForm -> AttendanceScreen.AdminWorkspace
                is AttendanceScreen.LiveSelfie -> AttendanceScreen.EmployeeWorkspace
                AttendanceScreen.AdminWorkspace, AttendanceScreen.EmployeeWorkspace, AttendanceScreen.None -> AttendanceScreen.None
            }
            it.copy(screen = next, errorMessage = null, capturedSelfiePreview = if (next != AttendanceScreen.EmployeeWorkspace) null else it.capturedSelfiePreview)
        }
    }

    fun selectWorkspaceTab(tab: AttendanceWorkspaceTab) {
        _state.update { it.copy(workspaceTab = tab, errorMessage = null) }
    }

    fun selectEmployeeTab(tab: AttendanceEmployeeTab) {
        _state.update { it.copy(employeeTab = tab, errorMessage = null) }
    }

    fun updateFilter(filter: AttendanceDashboardFilter) {
        _state.update { it.copy(filter = filter) }
    }

    fun openLocationForm(editing: AttendanceLocationConfig?) {
        _state.update { it.copy(screen = AttendanceScreen.LocationForm(editing), errorMessage = null) }
    }

    fun toggleAuditDialog(show: Boolean) {
        _state.update { it.copy(showAuditDialog = show) }
    }

    fun exportCsv() {
        val csv = AttendancePolicy.buildAttendanceCsv(_state.value.filteredRecords)
        _state.update { it.copy(exportCsvPreview = csv) }
    }

    fun dismissCsvPreview() {
        _state.update { it.copy(exportCsvPreview = null) }
    }

    fun updateOutdoorForm(transform: (OutdoorDutyFormInput) -> OutdoorDutyFormInput) {
        _state.update { it.copy(outdoorForm = transform(it.outdoorForm), errorMessage = null) }
    }

    fun saveLocation(existingId: String?, input: AttendanceLocationFormInput) {
        val validated = AttendancePolicy.validateLocationConfig(input)
        val config = validated.getOrElse { err ->
            _state.update { it.copy(errorMessage = err.message) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null) }
            val result = attendanceRepository.saveLocation(hospitalId, existingId, config, actorLabel)
            _state.update { it.copy(saving = false) }
            result.fold(
                onSuccess = {
                    _events.tryEmit(AttendanceUiEvent.Message("Attendance location saved."))
                    _state.update { it.copy(screen = AttendanceScreen.AdminWorkspace) }
                },
                onFailure = { err ->
                    _state.update { it.copy(errorMessage = err.message ?: "Failed to save location.") }
                },
            )
        }
    }

    fun toggleLocationStatus(location: AttendanceLocationConfig, active: Boolean) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            val result = attendanceRepository.setLocationStatus(hospitalId, location, active, actorLabel)
            _state.update { it.copy(saving = false) }
            result.fold(
                onSuccess = { _events.tryEmit(AttendanceUiEvent.Message("Location status updated.")) },
                onFailure = { err -> _events.tryEmit(AttendanceUiEvent.Error(err.message ?: "Failed to update status.")) },
            )
        }
    }

    fun captureGpsForLocationForm(onCoordinates: (Double, Double) -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(capturingLocation = true, errorMessage = null) }
            val result = locationProvider.getCurrentFreshLocation()
            _state.update { it.copy(capturingLocation = false) }
            result.fold(
                onSuccess = { reading -> onCoordinates(reading.latitude, reading.longitude) },
                onFailure = { err -> _state.update { it.copy(errorMessage = err.message ?: "GPS unavailable.") } },
            )
        }
    }

    fun startEmployeeCaptureFlow(action: AttendanceCaptureAction) {
        val st = _state.value
        val activeLocs = st.activeLocations
        val approvedOutdoor = st.approvedOutdoorForToday
        if (action != AttendanceCaptureAction.OUTDOOR_DUTY && activeLocs.isEmpty() && approvedOutdoor == null) {
            _state.update {
                it.copy(errorMessage = "Hospital attendance location is not configured. Ask Hospital Admin to configure GPS geofencing first.")
            }
            return
        }
        viewModelScope.launch {
            _state.update {
                it.copy(
                    capturingLocation = true,
                    errorMessage = null,
                    currentReading = null,
                    geofenceEvaluation = null,
                    capturedSelfiePreview = null,
                    pendingAction = action,
                )
            }
            val locResult = locationProvider.getCurrentFreshLocation()
            _state.update { it.copy(capturingLocation = false) }
            val reading = locResult.getOrElse { err ->
                _state.update { it.copy(errorMessage = err.message ?: "Unable to read GPS location.") }
                return@launch
            }
            val now = System.currentTimeMillis()
            val evaluation = when {
                action == AttendanceCaptureAction.OUTDOOR_DUTY || approvedOutdoor != null -> {
                    val cfg = activeLocs.firstOrNull()
                    AttendancePolicy.evaluateOutdoorDutyLocation(
                        reading = reading,
                        maxAccuracyMeters = cfg?.maxAccuracyMeters ?: 100,
                        maxAgeSeconds = cfg?.maxLocationAgeSeconds ?: 120,
                        blockMockLocations = cfg?.blockMockLocations ?: true,
                        nowEpochMs = now,
                    )
                }
                else -> AttendancePolicy.evaluateGeofence(reading, activeLocs, now)
            }
            _state.update { it.copy(currentReading = reading, geofenceEvaluation = evaluation) }
            if (!evaluation.isValid) {
                _state.update { it.copy(errorMessage = evaluation.failureReason) }
                return@launch
            }
            val requireSelfie = activeLocs.firstOrNull()?.requireLiveSelfie ?: true
            if (requireSelfie || action == AttendanceCaptureAction.OUTDOOR_DUTY) {
                _state.update { it.copy(screen = AttendanceScreen.LiveSelfie(action)) }
            }
        }
    }

    fun onLiveSelfieConfirmed(bitmap: Bitmap) {
        _state.update {
            it.copy(
                capturedSelfiePreview = bitmap,
                screen = AttendanceScreen.EmployeeWorkspace,
                errorMessage = null,
            )
        }
    }

    fun onGalleryRejected() {
        _events.tryEmit(AttendanceUiEvent.Error(AttendancePolicy.rejectGalleryUploadMessage()))
    }

    fun submitCurrentAttendanceAction() {
        val st = _state.value
        val action = st.pendingAction ?: return
        val reading = st.currentReading
        val evaluation = st.geofenceEvaluation
        val emp = st.selfEmployee ?: Employee(
            id = selfEmployeeId.orEmpty(),
            hospitalId = hospitalId,
            userId = selfUserId,
            employeeCode = selfEmployeeId.orEmpty(),
            fullName = actorLabel,
            active = true,
        )
        if (reading == null || evaluation == null || !evaluation.isValid) {
            _state.update { it.copy(errorMessage = "Capture a valid fresh GPS reading inside the permitted geofence first.") }
            return
        }
        val hasSelfie = st.capturedSelfiePreview != null
        val requireSelfie = st.activeLocations.firstOrNull()?.requireLiveSelfie ?: true

        if (!st.isOnline) {
            viewModelScope.launch {
                val res = attendanceRepository.enqueueOfflineAttempt(
                    hospitalId = hospitalId,
                    employeeId = emp.id,
                    userId = selfUserId,
                    actionType = action.name,
                    attendanceDateIso = st.todayIso,
                    reading = reading,
                    maxLocationAgeSeconds = evaluation.matchedLocation?.maxLocationAgeSeconds ?: 60,
                    note = if (action == AttendanceCaptureAction.OUTDOOR_DUTY) st.outdoorForm.reason else "Offline attempt",
                )
                res.fold(
                    onSuccess = { inserted ->
                        val msg = if (inserted) {
                            "Offline: saved as PENDING_ONLINE_REVALIDATION. Not marked validated or PRESENT."
                        } else {
                            "Duplicate offline request ignored (idempotency key already queued)."
                        }
                        _events.tryEmit(AttendanceUiEvent.Message(msg))
                        _state.update { it.copy(pendingAction = null, capturedSelfiePreview = null) }
                    },
                    onFailure = { err -> _state.update { it.copy(errorMessage = err.message) } },
                )
            }
            return
        }

        viewModelScope.launch {
            _state.update { it.copy(saving = true, errorMessage = null) }
            when (action) {
                AttendanceCaptureAction.CHECK_IN -> {
                    val eligErr = AttendancePolicy.validateCheckInEligibility(
                        employee = emp,
                        hospitalId = hospitalId,
                        existingRecordForDate = st.todayRecord,
                        hasLiveSelfie = hasSelfie,
                        requireLiveSelfie = requireSelfie,
                    )
                    if (eligErr != null) {
                        _state.update { it.copy(saving = false, errorMessage = eligErr) }
                        return@launch
                    }
                    val (assignment, shift) = st.todayShiftPair
                    val res = attendanceRepository.submitCheckIn(
                        hospitalId = hospitalId,
                        employee = emp,
                        attendanceDateIso = st.todayIso,
                        reading = reading,
                        evaluation = evaluation,
                        hasLiveSelfie = hasSelfie,
                        shiftAssignment = assignment,
                        shiftDefinition = shift,
                        dutyRosterId = null,
                        outdoorDutyRequestId = st.approvedOutdoorForToday?.id,
                        actorLabel = actorLabel,
                    )
                    _state.update { it.copy(saving = false) }
                    res.fold(
                        onSuccess = {
                            _events.tryEmit(AttendanceUiEvent.Message("Check In submitted (PENDING_BACKEND_VALIDATION · selfie PENDING_STORAGE)."))
                            _state.update { it.copy(pendingAction = null, capturedSelfiePreview = null) }
                        },
                        onFailure = { err -> _state.update { it.copy(errorMessage = err.message ?: "Check In failed.") } },
                    )
                }
                AttendanceCaptureAction.CHECK_OUT -> {
                    val eligErr = AttendancePolicy.validateCheckOutEligibility(
                        employee = emp,
                        hospitalId = hospitalId,
                        existingRecord = st.todayRecord,
                        hasLiveSelfie = hasSelfie,
                        requireLiveSelfie = requireSelfie,
                    )
                    if (eligErr != null) {
                        _state.update { it.copy(saving = false, errorMessage = eligErr) }
                        return@launch
                    }
                    val (assignment, shift) = st.todayShiftPair
                    val res = attendanceRepository.submitCheckOut(
                        hospitalId = hospitalId,
                        employee = emp,
                        existingRecord = st.todayRecord!!,
                        reading = reading,
                        evaluation = evaluation,
                        hasLiveSelfie = hasSelfie,
                        shiftDefinition = shift,
                        shiftAssignment = assignment,
                        actorLabel = actorLabel,
                    )
                    _state.update { it.copy(saving = false) }
                    res.fold(
                        onSuccess = {
                            _events.tryEmit(AttendanceUiEvent.Message("Check Out submitted (PENDING_BACKEND_VALIDATION · selfie PENDING_STORAGE)."))
                            _state.update { it.copy(pendingAction = null, capturedSelfiePreview = null) }
                        },
                        onFailure = { err -> _state.update { it.copy(errorMessage = err.message ?: "Check Out failed.") } },
                    )
                }
                AttendanceCaptureAction.OUTDOOR_DUTY -> {
                    val formErr = AttendancePolicy.validateOutdoorDutyForm(st.outdoorForm)
                    if (formErr != null) {
                        _state.update { it.copy(saving = false, errorMessage = formErr) }
                        return@launch
                    }
                    val res = attendanceRepository.submitOutdoorDutyRequest(
                        hospitalId = hospitalId,
                        employee = emp,
                        input = st.outdoorForm,
                        reading = reading,
                        evaluation = evaluation,
                        hasLiveSelfie = hasSelfie,
                        actorLabel = actorLabel,
                    )
                    _state.update { it.copy(saving = false) }
                    res.fold(
                        onSuccess = {
                            _events.tryEmit(AttendanceUiEvent.Message("Outdoor Duty request submitted for manager approval."))
                            _state.update {
                                it.copy(
                                    pendingAction = null,
                                    capturedSelfiePreview = null,
                                    outdoorForm = OutdoorDutyFormInput(dutyDateIso = it.todayIso),
                                )
                            }
                        },
                        onFailure = { err -> _state.update { it.copy(errorMessage = err.message ?: "Outdoor Duty request failed.") } },
                    )
                }
            }
        }
    }

    fun discardOfflineEntry(localId: Long) {
        viewModelScope.launch {
            attendanceRepository.discardOfflineEntry(localId)
        }
    }

    fun reviewAttendance(
        record: GpsAttendanceRecord,
        status: AttendanceRecordStatus,
        validationStatus: AttendanceValidationStatus,
        note: String,
    ) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            val res = attendanceRepository.adminReviewAttendance(hospitalId, record, status, validationStatus, note, actorLabel)
            _state.update { it.copy(saving = false) }
            res.fold(
                onSuccess = {
                    val st = _state.value
                    attendanceRepository.refreshAggregateStats(
                        hospitalId = hospitalId,
                        recordsToday = st.allRecords.filter { it.effectiveDateIso() == st.todayIso },
                        pendingOutdoorCount = st.outdoorDutyRequests.count { it.isPending() },
                        activeLocationsCount = st.activeLocations.size,
                    )
                    _events.tryEmit(AttendanceUiEvent.Message("Attendance review recorded."))
                },
                onFailure = { err -> _events.tryEmit(AttendanceUiEvent.Error(err.message ?: "Failed to review attendance.")) },
            )
        }
    }

    fun reviewOutdoorDuty(request: OutdoorDutyRequest, approve: Boolean, note: String) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            val res = attendanceRepository.reviewOutdoorDutyRequest(hospitalId, request, approve, note, actorLabel)
            _state.update { it.copy(saving = false) }
            res.fold(
                onSuccess = {
                    _events.tryEmit(AttendanceUiEvent.Message(if (approve) "Outdoor Duty approved." else "Outdoor Duty rejected."))
                },
                onFailure = { err -> _events.tryEmit(AttendanceUiEvent.Error(err.message ?: "Action failed.")) },
            )
        }
    }

    fun cancelOutdoorDuty(request: OutdoorDutyRequest) {
        viewModelScope.launch {
            val res = attendanceRepository.cancelOutdoorDutyRequest(hospitalId, request, actorLabel)
            res.fold(
                onSuccess = { _events.tryEmit(AttendanceUiEvent.Message("Outdoor Duty request cancelled.")) },
                onFailure = { err -> _events.tryEmit(AttendanceUiEvent.Error(err.message ?: "Cancel failed.")) },
            )
        }
    }

    fun hasLocationPermission(): Boolean = locationProvider.hasLocationPermission()

    companion object {
        fun managerFactory(
            hospitalId: String,
            actorLabel: String,
            selfUserId: String,
            attendanceRepository: AttendanceRepository,
            locationProvider: AttendanceLocationProvider,
            networkMonitor: NetworkMonitor,
            employeeRepository: EmployeeManagementRepository,
            organizationRepository: OrganizationRepository,
            shiftManagementRepository: ShiftManagementRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = AttendanceViewModel(
                hospitalId = hospitalId,
                actorLabel = actorLabel,
                selfEmployeeId = null,
                selfUserId = selfUserId,
                employeeOnlyMode = false,
                attendanceRepository = attendanceRepository,
                locationProvider = locationProvider,
                networkMonitor = networkMonitor,
                shiftAssignmentRepository = null,
                shiftManagementRepository = shiftManagementRepository,
                employeeRepository = employeeRepository,
                organizationRepository = organizationRepository,
            ) as T
        }

        fun employeeFactory(
            hospitalId: String,
            selfEmployeeId: String?,
            selfUserId: String,
            actorLabel: String,
            attendanceRepository: AttendanceRepository,
            locationProvider: AttendanceLocationProvider,
            networkMonitor: NetworkMonitor,
            shiftAssignmentRepository: ShiftAssignmentRepository,
            shiftManagementRepository: ShiftManagementRepository,
            employeeRepository: EmployeeManagementRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = AttendanceViewModel(
                hospitalId = hospitalId,
                actorLabel = actorLabel,
                selfEmployeeId = selfEmployeeId,
                selfUserId = selfUserId,
                employeeOnlyMode = true,
                attendanceRepository = attendanceRepository,
                locationProvider = locationProvider,
                networkMonitor = networkMonitor,
                shiftAssignmentRepository = shiftAssignmentRepository,
                shiftManagementRepository = shiftManagementRepository,
                employeeRepository = employeeRepository,
                organizationRepository = null,
            ) as T
        }
    }
}
