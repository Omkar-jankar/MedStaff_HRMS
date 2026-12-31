package com.example.presentation.outdoorduty

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.domain.usecase.CalendarOffPolicy
import com.example.domain.usecase.OutdoorDutyManagementPolicy
import com.example.models.AttendanceLocationConfig
import com.example.models.Department
import com.example.models.Designation
import com.example.models.Employee
import com.example.models.GpsAttendanceRecord
import com.example.models.HolidayRecord
import com.example.models.LeaveApplication
import com.example.models.LocationReading
import com.example.models.OutdoorDutyApprovalMode
import com.example.models.OutdoorDutyAttendanceRule
import com.example.models.OutdoorDutyAuditEntry
import com.example.models.OutdoorDutyDashboardFilter
import com.example.models.OutdoorDutyEmployeeTab
import com.example.models.OutdoorDutyEvidenceRecord
import com.example.models.OutdoorDutyEvidenceType
import com.example.models.OutdoorDutyHistoryEntry
import com.example.models.OutdoorDutyMetrics
import com.example.models.OutdoorDutyOtRule
import com.example.models.OutdoorDutyPolicyConfig
import com.example.models.OutdoorDutyPolicyFormInput
import com.example.models.OutdoorDutyReportRow
import com.example.models.OutdoorDutyReportType
import com.example.models.OutdoorDutyRequest
import com.example.models.OutdoorDutyRequestFormInput
import com.example.models.OutdoorDutyWorkspaceTab
import com.example.models.ResolvedHoliday
import com.example.models.RotationPattern
import com.example.models.ShiftAssignment
import com.example.models.StaffShortageAlert
import com.example.models.WeeklyOffException
import com.example.models.WeeklyOffPolicy
import com.example.repositories.AttendanceRepository
import com.example.repositories.CalendarOffRepository
import com.example.repositories.EmployeeManagementRepository
import com.example.repositories.LeaveManagementRepository
import com.example.repositories.OrganizationRepository
import com.example.repositories.OutdoorDutyCallerAccess
import com.example.repositories.OutdoorDutyManagementRepository
import com.example.repositories.ShiftAssignmentRepository
import com.example.repositories.StaffingReplacementRepository
import com.example.services.AttendanceLocationProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class OutdoorDutyScreen {
    None,
    EmployeeWorkspace,
    AdminWorkspace,
    SelfieCapture,
}

enum class SelfieCapturePurpose {
    NONE,
    REQUEST_SUBMISSION,
    START_DUTY,
    END_DUTY,
}

data class OutdoorDutyUiState(
    val screen: OutdoorDutyScreen = OutdoorDutyScreen.None,
    val returnScreen: OutdoorDutyScreen = OutdoorDutyScreen.EmployeeWorkspace,
    val hospitalId: String = "",
    val actorLabel: String = "",
    val access: OutdoorDutyCallerAccess = OutdoorDutyCallerAccess(),
    val isLoading: Boolean = false,
    val isSubmitting: Boolean = false,
    val isCapturingGps: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val employeeTab: OutdoorDutyEmployeeTab = OutdoorDutyEmployeeTab.DASHBOARD,
    val workspaceTab: OutdoorDutyWorkspaceTab = OutdoorDutyWorkspaceTab.REQUESTS,
    val currentEmployee: Employee? = null,
    val employees: List<Employee> = emptyList(),
    val departments: List<Department> = emptyList(),
    val designations: List<Designation> = emptyList(),
    val policy: OutdoorDutyPolicyConfig? = null,
    val requests: List<OutdoorDutyRequest> = emptyList(),
    val evidence: List<OutdoorDutyEvidenceRecord> = emptyList(),
    val auditEntries: List<OutdoorDutyAuditEntry> = emptyList(),
    val hospitalLocations: List<AttendanceLocationConfig> = emptyList(),
    val attendanceRecords: List<GpsAttendanceRecord> = emptyList(),
    val shiftAssignments: List<ShiftAssignment> = emptyList(),
    val leaveApplications: List<LeaveApplication> = emptyList(),
    val holidays: List<HolidayRecord> = emptyList(),
    val weeklyOffPolicies: List<WeeklyOffPolicy> = emptyList(),
    val rotationPatterns: List<RotationPattern> = emptyList(),
    val weeklyOffExceptions: List<WeeklyOffException> = emptyList(),
    val shortageAlerts: List<StaffShortageAlert> = emptyList(),
    val requestForm: OutdoorDutyRequestFormInput = OutdoorDutyRequestFormInput(
        dutyDateIso = OutdoorDutyManagementPolicy.currentDateIso(),
        endDateIso = OutdoorDutyManagementPolicy.currentDateIso(),
    ),
    val policyForm: OutdoorDutyPolicyFormInput = OutdoorDutyPolicyFormInput(),
    val filter: OutdoorDutyDashboardFilter = OutdoorDutyDashboardFilter(),
    val selectedReportType: OutdoorDutyReportType = OutdoorDutyReportType.EMPLOYEE_WISE,
    val csvExportPreview: String? = null,
    val historyTarget: OutdoorDutyRequest? = null,
    val historyEntries: List<OutdoorDutyHistoryEntry> = emptyList(),
    // Live GPS & in-memory selfie capture state (never persisted to Firebase Storage on Spark Free)
    val capturedLocation: LocationReading? = null,
    val hasRequestSelfie: Boolean = false,
    val hasCheckpointSelfie: Boolean = false,
    val selfiePurpose: SelfieCapturePurpose = SelfieCapturePurpose.NONE,
    val activeCheckpointRequest: OutdoorDutyRequest? = null,
    val lastGpsError: String? = null,
) {
    val metrics: OutdoorDutyMetrics
        get() = OutdoorDutyManagementPolicy.computeMetrics(requests)

    val filteredRequests: List<OutdoorDutyRequest>
        get() = OutdoorDutyManagementPolicy.filterRequests(requests, filter)

    val reportRows: List<OutdoorDutyReportRow>
        get() = OutdoorDutyManagementPolicy.buildReport(selectedReportType, filteredRequests)

    val myPendingRequests: List<OutdoorDutyRequest>
        get() = requests.filter { it.isPending() }

    val myApprovedRequests: List<OutdoorDutyRequest>
        get() = requests.filter { it.isApproved() }

    val myActiveRequests: List<OutdoorDutyRequest>
        get() = requests.filter { it.isInProgress() }

    val myHistoryRequests: List<OutdoorDutyRequest>
        get() = requests.filter { !it.isPending() }
}

class OutdoorDutyViewModel(
    private val repository: OutdoorDutyManagementRepository,
    private val employeeRepository: EmployeeManagementRepository,
    private val orgRepository: OrganizationRepository,
    private val shiftAssignmentRepository: ShiftAssignmentRepository,
    private val calendarRepository: CalendarOffRepository,
    private val staffingRepository: StaffingReplacementRepository,
    private val attendanceRepository: AttendanceRepository,
    private val leaveRepository: LeaveManagementRepository,
    private val locationProvider: AttendanceLocationProvider,
) : ViewModel() {

    private val _state = MutableStateFlow(OutdoorDutyUiState())
    val state: StateFlow<OutdoorDutyUiState> = _state.asStateFlow()

    private val observerJobs = mutableListOf<Job>()
    private var historyJob: Job? = null
    // In-memory only; never written to disk or Firebase Storage on Spark Free.
    private var pendingSelfieBitmap: Bitmap? = null

    fun openEmployeeWorkspace(hospitalId: String, actorLabel: String) {
        startSession(hospitalId, actorLabel, OutdoorDutyScreen.EmployeeWorkspace, isAdminMode = false)
    }

    fun openAdminWorkspace(hospitalId: String, actorLabel: String) {
        startSession(hospitalId, actorLabel, OutdoorDutyScreen.AdminWorkspace, isAdminMode = true)
    }

    fun close() {
        cancelObservers()
        clearPendingSelfie()
        _state.update { OutdoorDutyUiState() }
    }

    private fun cancelObservers() {
        observerJobs.forEach { it.cancel() }
        observerJobs.clear()
        historyJob?.cancel()
        historyJob = null
    }

    private fun clearPendingSelfie() {
        pendingSelfieBitmap = null
    }

    private fun startSession(
        hospitalId: String,
        actorLabel: String,
        target: OutdoorDutyScreen,
        isAdminMode: Boolean,
    ) {
        cancelObservers()
        clearPendingSelfie()
        val today = OutdoorDutyManagementPolicy.currentDateIso()
        _state.update {
            OutdoorDutyUiState(
                screen = target,
                returnScreen = target,
                hospitalId = hospitalId,
                actorLabel = actorLabel,
                isLoading = true,
                requestForm = OutdoorDutyRequestFormInput(dutyDateIso = today, endDateIso = today),
            )
        }
        viewModelScope.launch {
            val accessRes = repository.fetchCallerAccess(hospitalId)
            val access = accessRes.getOrElse {
                _state.update { s -> s.copy(isLoading = false, error = it.message ?: "Unable to verify access.") }
                return@launch
            }
            if (isAdminMode && !access.canOpenAdminWorkspace) {
                _state.update { s -> s.copy(isLoading = false, error = "You do not have permission to open Outdoor Duty Admin Workspace.") }
                return@launch
            }
            _state.update { it.copy(access = access, isLoading = false) }
            attachObservers(hospitalId, access, isAdminMode)
        }
    }

    private fun attachObservers(hospitalId: String, access: OutdoorDutyCallerAccess, isAdminMode: Boolean) {
        observerJobs += viewModelScope.launch {
            repository.observePolicy(hospitalId).collect { policy ->
                _state.update { s ->
                    s.copy(
                        policy = policy,
                        policyForm = if (policy != null && s.policyForm.policyName.isBlank()) {
                            OutdoorDutyPolicyFormInput(
                                policyName = policy.policyName,
                                enabled = policy.enabled,
                                status = policy.status,
                                applicableDepartmentIds = policy.applicableDepartmentIds.toSet(),
                                applicableDesignationIds = policy.applicableDesignationIds.toSet(),
                                applicableEmploymentTypes = policy.applicableEmploymentTypes.toSet(),
                                minNoticeHoursText = policy.minNoticeHours.toString(),
                                maxDurationMinutesText = policy.maxDurationMinutes.toString(),
                                maxDaysPerMonthText = policy.maxDaysPerMonth.toString(),
                                allowAdvanceRequests = policy.allowAdvanceRequests,
                                allowEmergencyRequests = policy.allowEmergencyRequests,
                                allowBackdatedRequests = policy.allowBackdatedRequests,
                                maxBackdatedDaysText = policy.maxBackdatedDays.toString(),
                                approvalMode = policy.parsedApprovalMode(),
                                requireSeparationOfDuties = policy.requireSeparationOfDuties,
                                requireGpsValidation = policy.requireGpsValidation,
                                requireLiveSelfie = policy.requireLiveSelfie,
                                requireStartLocationValidation = policy.requireStartLocationValidation,
                                requireEndLocationValidation = policy.requireEndLocationValidation,
                                allowedDestinationDeviationMetersText = policy.allowedDestinationDeviationMeters.toString(),
                                maxAccuracyMetersText = policy.maxAccuracyMeters.toString(),
                                maxLocationAgeSecondsText = policy.maxLocationAgeSeconds.toString(),
                                blockMockLocations = policy.blockMockLocations,
                                attendanceRule = policy.parsedAttendanceRule(),
                                otEligibilityRule = policy.parsedOtRule(),
                                requireSupportingDocument = policy.requireSupportingDocument,
                                allowEmployeeCancelPending = policy.allowEmployeeCancelPending,
                                effectiveFromIso = policy.effectiveFromIso,
                                effectiveToIso = policy.effectiveToIso,
                            )
                        } else {
                            s.policyForm
                        },
                    )
                }
            }
        }
        observerJobs += viewModelScope.launch {
            val flow = if (isAdminMode) {
                repository.observeAllRequests(hospitalId)
            } else {
                repository.observeMyRequests(hospitalId, access.uid)
            }
            flow.collect { list ->
                _state.update { it.copy(requests = list) }
                if (isAdminMode && (access.isAdmin || access.canApprove || access.canManageRequests)) {
                    repository.refreshAggregateStats(hospitalId, list, _state.value.policy)
                }
            }
        }
        observerJobs += viewModelScope.launch {
            attendanceRepository.observeLocations(hospitalId, activeOnly = true).collect { locs ->
                _state.update { it.copy(hospitalLocations = locs) }
            }
        }
        observerJobs += viewModelScope.launch {
            shiftAssignmentRepository.observeAssignments(hospitalId).collect { list ->
                _state.update { it.copy(shiftAssignments = list) }
            }
        }
        observerJobs += viewModelScope.launch {
            calendarRepository.observeHolidays(hospitalId).collect { list ->
                _state.update { it.copy(holidays = list) }
            }
        }
        observerJobs += viewModelScope.launch {
            calendarRepository.observeWeeklyOffPolicies(hospitalId).collect { list ->
                _state.update { it.copy(weeklyOffPolicies = list) }
            }
        }
        observerJobs += viewModelScope.launch {
            calendarRepository.observeRotationPatterns(hospitalId).collect { list ->
                _state.update { it.copy(rotationPatterns = list) }
            }
        }
        observerJobs += viewModelScope.launch {
            calendarRepository.observeExceptions(hospitalId).collect { list ->
                _state.update { it.copy(weeklyOffExceptions = list) }
            }
        }
        observerJobs += viewModelScope.launch {
            val flow = if (isAdminMode) {
                leaveRepository.observeAllRequests(hospitalId)
            } else {
                leaveRepository.observeMyRequests(hospitalId, access.uid)
            }
            flow.collect { list -> _state.update { it.copy(leaveApplications = list) } }
        }
        observerJobs += viewModelScope.launch {
            val flow = if (isAdminMode) {
                attendanceRepository.observeHospitalAttendance(hospitalId)
            } else {
                attendanceRepository.observeMyAttendance(hospitalId, access.uid)
            }
            flow.collect { list -> _state.update { it.copy(attendanceRecords = list) } }
        }
        observerJobs += viewModelScope.launch {
            employeeRepository.observeEmployees(hospitalId, 200).collect { list ->
                val me = list.firstOrNull { it.userId == access.uid }
                _state.update { it.copy(employees = list, currentEmployee = me) }
            }
        }
        if (isAdminMode) {
            observerJobs += viewModelScope.launch {
                orgRepository.observeDepartments(hospitalId, 100).collect { list ->
                    _state.update { it.copy(departments = list) }
                }
            }
            observerJobs += viewModelScope.launch {
                orgRepository.observeDesignations(hospitalId, 150).collect { list ->
                    _state.update { it.copy(designations = list) }
                }
            }
            observerJobs += viewModelScope.launch {
                staffingRepository.observeAlerts(hospitalId).collect { list ->
                    _state.update { it.copy(shortageAlerts = list) }
                }
            }
            observerJobs += viewModelScope.launch {
                repository.observeEvidence(hospitalId).collect { list ->
                    _state.update { it.copy(evidence = list) }
                }
            }
            observerJobs += viewModelScope.launch {
                repository.observeAudit(hospitalId).collect { list ->
                    _state.update { it.copy(auditEntries = list) }
                }
            }
        }
    }

    fun clearMessages() {
        _state.update { it.copy(message = null, error = null) }
    }

    fun selectEmployeeTab(tab: OutdoorDutyEmployeeTab) {
        _state.update { it.copy(employeeTab = tab) }
    }

    fun selectWorkspaceTab(tab: OutdoorDutyWorkspaceTab) {
        _state.update { it.copy(workspaceTab = tab) }
    }

    fun updateRequestForm(transform: (OutdoorDutyRequestFormInput) -> OutdoorDutyRequestFormInput) {
        _state.update { it.copy(requestForm = transform(it.requestForm)) }
    }

    fun updatePolicyForm(transform: (OutdoorDutyPolicyFormInput) -> OutdoorDutyPolicyFormInput) {
        _state.update { it.copy(policyForm = transform(it.policyForm)) }
    }

    fun updateFilter(transform: (OutdoorDutyDashboardFilter) -> OutdoorDutyDashboardFilter) {
        _state.update { it.copy(filter = transform(it.filter)) }
    }

    fun selectReportType(type: OutdoorDutyReportType) {
        _state.update { it.copy(selectedReportType = type) }
    }

    fun exportCsv() {
        val s = _state.value
        val csv = OutdoorDutyManagementPolicy.buildCsv(s.selectedReportType, s.reportRows)
        _state.update { it.copy(csvExportPreview = csv) }
    }

    fun dismissCsv() {
        _state.update { it.copy(csvExportPreview = null) }
    }

    fun captureFreshLocation() {
        viewModelScope.launch {
            _state.update { it.copy(isCapturingGps = true, lastGpsError = null, error = null) }
            locationProvider.getCurrentFreshLocation()
                .onSuccess { reading ->
                    _state.update {
                        it.copy(
                            isCapturingGps = false,
                            capturedLocation = reading,
                            message = "Fresh GPS captured (±${reading.accuracyMeters.toInt()}m)${if (reading.isMockLocation) " [MOCK DETECTED]" else ""}.",
                        )
                    }
                }
                .onFailure { exc ->
                    _state.update {
                        it.copy(
                            isCapturingGps = false,
                            lastGpsError = exc.message ?: "GPS capture failed.",
                            error = exc.message ?: "GPS capture failed.",
                        )
                    }
                }
        }
    }

    fun startSelfieCapture(purpose: SelfieCapturePurpose, targetRequest: OutdoorDutyRequest? = null) {
        _state.update {
            it.copy(
                returnScreen = if (it.screen == OutdoorDutyScreen.SelfieCapture) it.returnScreen else it.screen,
                screen = OutdoorDutyScreen.SelfieCapture,
                selfiePurpose = purpose,
                activeCheckpointRequest = targetRequest,
            )
        }
    }

    fun onSelfieConfirmed(bitmap: Bitmap) {
        pendingSelfieBitmap = bitmap
        val purpose = _state.value.selfiePurpose
        _state.update {
            it.copy(
                screen = it.returnScreen,
                hasRequestSelfie = if (purpose == SelfieCapturePurpose.REQUEST_SUBMISSION) true else it.hasRequestSelfie,
                hasCheckpointSelfie = if (purpose == SelfieCapturePurpose.START_DUTY || purpose == SelfieCapturePurpose.END_DUTY) true else it.hasCheckpointSelfie,
                message = "Live selfie captured in memory (upload status: PENDING_STORAGE, liveness: NOT_CONFIGURED).",
            )
        }
    }

    fun onSelfieGalleryBlocked() {
        _state.update { it.copy(error = "Gallery/file uploads are disabled for live selfie verification. Use live camera only.") }
    }

    fun onSelfieBack() {
        _state.update { it.copy(screen = it.returnScreen) }
    }

    fun submitRequest() {
        val s = _state.value
        val emp = s.currentEmployee ?: run {
            _state.update { it.copy(error = "Your employee profile could not be loaded.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isSubmitting = true, error = null, message = null) }
            val resolvedHolidays = resolveHolidaysForDate(s.requestForm.dutyDateIso, s.holidays, emp.departmentId)
            val impact = OutdoorDutyManagementPolicy.assessScheduleImpacts(
                employee = emp,
                startDateIso = s.requestForm.dutyDateIso,
                endDateIso = s.requestForm.endDateIso.ifBlank { s.requestForm.dutyDateIso },
                leaveApplications = s.leaveApplications,
                resolvedHolidays = resolvedHolidays,
                holidayRecords = s.holidays,
                weeklyOffPolicies = s.weeklyOffPolicies,
                rotationPatterns = s.rotationPatterns,
                weeklyOffExceptions = s.weeklyOffExceptions,
                shiftAssignments = s.shiftAssignments,
                shortageAlerts = s.shortageAlerts,
            )
            repository.submitRequest(
                hospitalId = s.hospitalId,
                employee = emp,
                input = s.requestForm,
                policy = s.policy,
                reading = s.capturedLocation,
                hasRequestSelfie = s.hasRequestSelfie,
                impact = impact,
                existingRequests = s.requests,
                actorLabel = s.actorLabel,
            ).onSuccess {
                clearPendingSelfie()
                val today = OutdoorDutyManagementPolicy.currentDateIso()
                _state.update { cur ->
                    cur.copy(
                        isSubmitting = false,
                        hasRequestSelfie = false,
                        capturedLocation = null,
                        requestForm = OutdoorDutyRequestFormInput(dutyDateIso = today, endDateIso = today),
                        employeeTab = OutdoorDutyEmployeeTab.DASHBOARD,
                        message = "Outdoor duty request submitted (${it.status}). Status: PENDING_BACKEND_VALIDATION.",
                    )
                }
            }.onFailure { exc ->
                _state.update { cur -> cur.copy(isSubmitting = false, error = exc.message ?: "Unable to submit request.") }
            }
        }
    }

    fun recordStartDuty(request: OutdoorDutyRequest) {
        val s = _state.value
        val reading = s.capturedLocation ?: run {
            _state.update { it.copy(error = "Capture a fresh GPS location before starting outdoor duty.") }
            return
        }
        val needSelfie = s.policy?.requireLiveSelfie ?: true
        if (needSelfie && !s.hasCheckpointSelfie) {
            _state.update { it.copy(error = "Capture a live selfie before starting outdoor duty.") }
            return
        }
        val eval = OutdoorDutyManagementPolicy.evaluateDutyCheckpointLocation(
            reading = reading,
            request = request,
            policy = s.policy,
            hospitalLocations = s.hospitalLocations,
            nowEpochMs = System.currentTimeMillis(),
            isEndCheckpoint = false,
        )
        val dateIso = OutdoorDutyManagementPolicy.currentDateIso()
        val timeLocal = OutdoorDutyManagementPolicy.currentTimeLocal()
        viewModelScope.launch {
            _state.update { it.copy(isSubmitting = true, error = null) }
            if (!eval.isValid) {
                repository.logValidationFailure(
                    s.hospitalId, request, OutdoorDutyEvidenceType.START_DUTY,
                    reading, eval, dateIso, timeLocal, s.actorLabel,
                )
                _state.update { it.copy(isSubmitting = false, error = eval.failureReason ?: "Start Duty GPS validation failed.") }
                return@launch
            }
            repository.recordStartDuty(
                hospitalId = s.hospitalId,
                request = request,
                reading = reading,
                eval = eval,
                hasLiveSelfie = s.hasCheckpointSelfie,
                dateIso = dateIso,
                localTime = timeLocal,
                actorLabel = s.actorLabel,
            ).onSuccess {
                clearPendingSelfie()
                _state.update { cur ->
                    cur.copy(
                        isSubmitting = false,
                        hasCheckpointSelfie = false,
                        capturedLocation = null,
                        activeCheckpointRequest = null,
                        employeeTab = OutdoorDutyEmployeeTab.ACTIVE_DUTY,
                        message = "Start Duty recorded ($dateIso $timeLocal). Validation: PENDING_BACKEND_VALIDATION.",
                    )
                }
            }.onFailure { exc ->
                _state.update { cur -> cur.copy(isSubmitting = false, error = exc.message ?: "Unable to start duty.") }
            }
        }
    }

    fun recordEndDuty(request: OutdoorDutyRequest) {
        val s = _state.value
        val reading = s.capturedLocation ?: run {
            _state.update { it.copy(error = "Capture a fresh GPS location before ending outdoor duty.") }
            return
        }
        val needSelfie = s.policy?.requireLiveSelfie ?: true
        if (needSelfie && !s.hasCheckpointSelfie) {
            _state.update { it.copy(error = "Capture a live selfie before ending outdoor duty.") }
            return
        }
        val eval = OutdoorDutyManagementPolicy.evaluateDutyCheckpointLocation(
            reading = reading,
            request = request,
            policy = s.policy,
            hospitalLocations = s.hospitalLocations,
            nowEpochMs = System.currentTimeMillis(),
            isEndCheckpoint = true,
        )
        val dateIso = OutdoorDutyManagementPolicy.currentDateIso()
        val timeLocal = OutdoorDutyManagementPolicy.currentTimeLocal()
        val existingAtt = s.attendanceRecords.firstOrNull {
            it.employeeId == request.employeeId && it.effectiveDateIso() == request.dutyDateIso
        }
        viewModelScope.launch {
            _state.update { it.copy(isSubmitting = true, error = null) }
            if (!eval.isValid) {
                repository.logValidationFailure(
                    s.hospitalId, request, OutdoorDutyEvidenceType.END_DUTY,
                    reading, eval, dateIso, timeLocal, s.actorLabel,
                )
                _state.update { it.copy(isSubmitting = false, error = eval.failureReason ?: "End Duty GPS validation failed.") }
                return@launch
            }
            repository.recordEndDuty(
                hospitalId = s.hospitalId,
                request = request,
                reading = reading,
                eval = eval,
                hasLiveSelfie = s.hasCheckpointSelfie,
                dateIso = dateIso,
                localTime = timeLocal,
                existingAttendanceRecordId = existingAtt?.id,
                actorLabel = s.actorLabel,
            ).onSuccess { done ->
                clearPendingSelfie()
                _state.update { cur ->
                    cur.copy(
                        isSubmitting = false,
                        hasCheckpointSelfie = false,
                        capturedLocation = null,
                        activeCheckpointRequest = null,
                        employeeTab = OutdoorDutyEmployeeTab.HISTORY,
                        message = "End Duty completed (${OutdoorDutyManagementPolicy.formatMinutes(done.actualDurationMinutes)}). Attendance link-only; no auto OT.",
                    )
                }
            }.onFailure { exc ->
                _state.update { cur -> cur.copy(isSubmitting = false, error = exc.message ?: "Unable to end duty.") }
            }
        }
    }

    fun savePolicy() {
        val s = _state.value
        viewModelScope.launch {
            _state.update { it.copy(isSubmitting = true, error = null) }
            repository.savePolicy(s.hospitalId, s.policyForm, s.policy, s.actorLabel)
                .onSuccess { saved ->
                    _state.update { cur ->
                        cur.copy(
                            isSubmitting = false,
                            policy = saved,
                            message = "Outdoor Duty policy saved (v${saved.version}).",
                        )
                    }
                }
                .onFailure { exc ->
                    _state.update { cur -> cur.copy(isSubmitting = false, error = exc.message ?: "Failed to save policy.") }
                }
        }
    }

    fun hrVerify(request: OutdoorDutyRequest, remarks: String) {
        val s = _state.value
        viewModelScope.launch {
            _state.update { it.copy(isSubmitting = true, error = null) }
            repository.hrVerifyOrApprove(
                hospitalId = s.hospitalId,
                request = request,
                policy = s.policy,
                remarks = remarks,
                actorRole = if (s.access.isAdmin) "HOSPITAL_ADMIN" else "HR_MANAGER",
                actorLabel = s.actorLabel,
                isAdmin = s.access.isAdmin,
                hasApprovalPerm = s.access.canApprove,
            ).onSuccess {
                _state.update { cur -> cur.copy(isSubmitting = false, message = "Updated to ${it.status}.") }
            }.onFailure { exc ->
                _state.update { cur -> cur.copy(isSubmitting = false, error = exc.message ?: "Verification failed.") }
            }
        }
    }

    fun adminApprove(request: OutdoorDutyRequest, remarks: String) {
        val s = _state.value
        viewModelScope.launch {
            _state.update { it.copy(isSubmitting = true, error = null) }
            repository.adminApprove(s.hospitalId, request, s.policy, remarks, s.actorLabel)
                .onSuccess {
                    _state.update { cur -> cur.copy(isSubmitting = false, message = "Outdoor duty approved.") }
                }
                .onFailure { exc ->
                    _state.update { cur -> cur.copy(isSubmitting = false, error = exc.message ?: "Approval failed.") }
                }
        }
    }

    fun reject(request: OutdoorDutyRequest, remarks: String) {
        val s = _state.value
        viewModelScope.launch {
            _state.update { it.copy(isSubmitting = true, error = null) }
            repository.rejectRequest(
                s.hospitalId, request, remarks,
                if (s.access.isAdmin) "HOSPITAL_ADMIN" else "HR_MANAGER",
                s.actorLabel,
            ).onSuccess {
                _state.update { cur -> cur.copy(isSubmitting = false, message = "Outdoor duty rejected.") }
            }.onFailure { exc ->
                _state.update { cur -> cur.copy(isSubmitting = false, error = exc.message ?: "Rejection failed.") }
            }
        }
    }

    fun cancel(request: OutdoorDutyRequest, reason: String, isManager: Boolean) {
        val s = _state.value
        viewModelScope.launch {
            _state.update { it.copy(isSubmitting = true, error = null) }
            repository.cancelRequest(
                s.hospitalId, request, reason,
                if (isManager) {
                    if (s.access.isAdmin) "HOSPITAL_ADMIN" else "HR_MANAGER"
                } else {
                    "EMPLOYEE"
                },
                s.actorLabel, isManager,
            ).onSuccess {
                _state.update { cur -> cur.copy(isSubmitting = false, message = "Outdoor duty cancelled.") }
            }.onFailure { exc ->
                _state.update { cur -> cur.copy(isSubmitting = false, error = exc.message ?: "Cancellation failed.") }
            }
        }
    }

    fun markIncomplete(request: OutdoorDutyRequest) {
        val s = _state.value
        viewModelScope.launch {
            _state.update { it.copy(isSubmitting = true, error = null) }
            repository.markIncomplete(
                s.hospitalId, request,
                if (s.access.isAdmin) "HOSPITAL_ADMIN" else "HR_MANAGER",
                s.actorLabel,
            ).onSuccess {
                _state.update { cur -> cur.copy(isSubmitting = false, message = "Marked INCOMPLETE (missing End Duty).") }
            }.onFailure { exc ->
                _state.update { cur -> cur.copy(isSubmitting = false, error = exc.message ?: "Failed to update status.") }
            }
        }
    }

    fun openHistory(request: OutdoorDutyRequest) {
        historyJob?.cancel()
        _state.update { it.copy(historyTarget = request, historyEntries = emptyList()) }
        historyJob = viewModelScope.launch {
            repository.observeRequestHistory(_state.value.hospitalId, request.id).collect { entries ->
                _state.update { it.copy(historyEntries = entries) }
            }
        }
    }

    fun dismissHistory() {
        historyJob?.cancel()
        historyJob = null
        _state.update { it.copy(historyTarget = null, historyEntries = emptyList()) }
    }

    private fun resolveHolidaysForDate(
        dateIso: String,
        records: List<HolidayRecord>,
        departmentId: String?,
    ): List<ResolvedHoliday> {
        val year = dateIso.take(4).toIntOrNull() ?: return emptyList()
        return CalendarOffPolicy.resolveHolidaysForYear(records, year, includeInactive = false)
    }
}

class OutdoorDutyViewModelFactory(
    private val repository: OutdoorDutyManagementRepository,
    private val employeeRepository: EmployeeManagementRepository,
    private val orgRepository: OrganizationRepository,
    private val shiftAssignmentRepository: ShiftAssignmentRepository,
    private val calendarRepository: CalendarOffRepository,
    private val staffingRepository: StaffingReplacementRepository,
    private val attendanceRepository: AttendanceRepository,
    private val leaveRepository: LeaveManagementRepository,
    private val locationProvider: AttendanceLocationProvider,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return OutdoorDutyViewModel(
            repository = repository,
            employeeRepository = employeeRepository,
            orgRepository = orgRepository,
            shiftAssignmentRepository = shiftAssignmentRepository,
            calendarRepository = calendarRepository,
            staffingRepository = staffingRepository,
            attendanceRepository = attendanceRepository,
            leaveRepository = leaveRepository,
            locationProvider = locationProvider,
        ) as T
    }
}
