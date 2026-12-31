package com.example.presentation.overtime

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.domain.usecase.OvertimeManagementPolicy
import com.example.models.Department
import com.example.models.Designation
import com.example.models.Employee
import com.example.models.GpsAttendanceRecord
import com.example.models.HolidayRecord
import com.example.models.LeaveApplication
import com.example.models.OvertimeApplication
import com.example.models.OvertimeApplicationFormInput
import com.example.models.OvertimeAssignment
import com.example.models.OvertimeAssignmentFormInput
import com.example.models.OvertimeCalculationResult
import com.example.models.OvertimeCategory
import com.example.models.OvertimeDashboardFilter
import com.example.models.OvertimeDashboardMetrics
import com.example.models.OvertimeEmployeeTab
import com.example.models.OvertimeHistoryEntry
import com.example.models.OvertimeHospitalConfig
import com.example.models.OvertimePolicy
import com.example.models.OvertimePolicyFormInput
import com.example.models.OvertimeRateConfig
import com.example.models.OvertimeRateFormInput
import com.example.models.OvertimeReportRow
import com.example.models.OvertimeReportType
import com.example.models.OvertimeWorkspaceTab
import com.example.models.RotationPattern
import com.example.models.ShiftDefinition
import com.example.models.WeeklyOffException
import com.example.models.WeeklyOffPolicy
import com.example.repositories.AttendanceRepository
import com.example.repositories.CalendarOffRepository
import com.example.repositories.EmployeeManagementRepository
import com.example.repositories.LeaveManagementRepository
import com.example.repositories.OrganizationRepository
import com.example.repositories.OvertimeCallerAccess
import com.example.repositories.OvertimeManagementRepository
import com.example.repositories.ShiftManagementRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

sealed interface OvertimeScreen {
    data object None : OvertimeScreen
    data object AdminWorkspace : OvertimeScreen
    data object EmployeeWorkspace : OvertimeScreen
}

data class OvertimeUiState(
    val screen: OvertimeScreen = OvertimeScreen.None,
    val employeeOnlyMode: Boolean = false,
    val loading: Boolean = false,
    val saving: Boolean = false,
    val todayIso: String = LocalDate.now(ZoneId.of("Asia/Kolkata")).toString(),
    val access: OvertimeCallerAccess = OvertimeCallerAccess(),
    val config: OvertimeHospitalConfig = OvertimeHospitalConfig(),
    val workspaceTab: OvertimeWorkspaceTab = OvertimeWorkspaceTab.REQUESTS,
    val employeeTab: OvertimeEmployeeTab = OvertimeEmployeeTab.DASHBOARD,
    val policies: List<OvertimePolicy> = emptyList(),
    val rates: List<OvertimeRateConfig> = emptyList(),
    val allRequests: List<OvertimeApplication> = emptyList(),
    val myRequests: List<OvertimeApplication> = emptyList(),
    val assignments: List<OvertimeAssignment> = emptyList(),
    val myAssignments: List<OvertimeAssignment> = emptyList(),
    val departments: List<Department> = emptyList(),
    val designations: List<Designation> = emptyList(),
    val employees: List<Employee> = emptyList(),
    val selfEmployee: Employee? = null,
    val shifts: List<ShiftDefinition> = emptyList(),
    val attendanceRecords: List<GpsAttendanceRecord> = emptyList(),
    val holidays: List<HolidayRecord> = emptyList(),
    val weeklyOffPolicies: List<WeeklyOffPolicy> = emptyList(),
    val rotations: List<RotationPattern> = emptyList(),
    val weeklyOffExceptions: List<WeeklyOffException> = emptyList(),
    val leaveRequests: List<LeaveApplication> = emptyList(),
    val filter: OvertimeDashboardFilter = OvertimeDashboardFilter(),
    val selectedReportType: OvertimeReportType = OvertimeReportType.EMPLOYEE_WISE,
    val appForm: OvertimeApplicationFormInput = OvertimeApplicationFormInput(otDate = LocalDate.now(ZoneId.of("Asia/Kolkata")).toString()),
    val policyForm: OvertimePolicyFormInput = OvertimePolicyFormInput(effectiveFrom = LocalDate.now(ZoneId.of("Asia/Kolkata")).toString()),
    val rateForm: OvertimeRateFormInput = OvertimeRateFormInput(effectiveFrom = LocalDate.now(ZoneId.of("Asia/Kolkata")).toString()),
    val assignForm: OvertimeAssignmentFormInput = OvertimeAssignmentFormInput(otDate = LocalDate.now(ZoneId.of("Asia/Kolkata")).toString()),
    val historyDialogRequest: OvertimeApplication? = null,
    val selectedRequestHistory: List<OvertimeHistoryEntry> = emptyList(),
    val exportCsvPreview: String? = null,
) {
    val monthPrefix: String get() = todayIso.take(7)

    val metrics: OvertimeDashboardMetrics
        get() = OvertimeManagementPolicy.buildMetrics(allRequests, monthPrefix)

    val filteredRequests: List<OvertimeApplication>
        get() = allRequests.filter { r ->
            val q = filter.searchQuery.trim().lowercase()
            val qOk = q.isEmpty() || r.employeeCode.lowercase().contains(q) || r.employeeName.lowercase().contains(q) || r.employeeId.lowercase().contains(q)
            val deptOk = filter.departmentId.isNullOrBlank() || r.departmentId == filter.departmentId
            val desigOk = filter.designationId.isNullOrBlank() || r.designationId == filter.designationId
            val fromOk = filter.fromDate.isBlank() || r.otDate >= filter.fromDate.trim()
            val toOk = filter.toDate.isBlank() || r.otDate <= filter.toDate.trim()
            val catOk = filter.category == null || r.parsedCategory() == filter.category
            val stOk = filter.status == null || r.parsedStatus() == filter.status
            qOk && deptOk && desigOk && fromOk && toOk && catOk && stOk
        }

    val liveDayClassification: OvertimeManagementPolicy.OtDayClassification
        get() {
            val emp = selfEmployee ?: return OvertimeManagementPolicy.OtDayClassification(OvertimeCategory.NORMAL_DAY, false, false, "Normal working day")
            if (!OvertimeManagementPolicy.isValidIsoDate(appForm.otDate)) {
                return OvertimeManagementPolicy.OtDayClassification(OvertimeCategory.NORMAL_DAY, false, false, "Enter valid YYYY-MM-DD date")
            }
            return OvertimeManagementPolicy.classifyOtDay(emp.id, emp.departmentId, appForm.otDate.trim(), holidays, weeklyOffPolicies, rotations, weeklyOffExceptions)
        }

    val liveLeaveConflict: Boolean
        get() = selfEmployee?.let { OvertimeManagementPolicy.hasApprovedLeaveOnDate(it.id, appForm.otDate.trim(), leaveRequests) } ?: false

    val liveCalculation: OvertimeCalculationResult?
        get() {
            val emp = selfEmployee ?: return null
            if (appForm.startTime.isBlank() || appForm.endTime.isBlank() || !OvertimeManagementPolicy.isValidIsoDate(appForm.otDate)) return null
            val policy = OvertimeManagementPolicy.resolveApplicablePolicy(emp, appForm.otDate.trim(), policies) ?: return null
            val cat = liveDayClassification.category
            val rate = OvertimeManagementPolicy.resolveApplicableRate(emp, cat, appForm.otDate.trim(), rates)
            val shift = shifts.firstOrNull { it.id == appForm.shiftId }
            val att = attendanceRecords.firstOrNull { it.employeeId == emp.id && it.effectiveDateIso() == appForm.otDate.trim() }
            return OvertimeManagementPolicy.calculateOvertime(
                requestedStartTime = appForm.startTime,
                requestedEndTime = appForm.endTime,
                unpaidBreakMinutes = appForm.unpaidBreakMinutes.toIntOrNull() ?: 0,
                category = cat,
                policy = policy,
                rate = rate,
                config = config,
                attendance = att,
                shift = shift,
            )
        }

    val reportRows: List<OvertimeReportRow>
        get() = OvertimeManagementPolicy.buildReport(
            type = selectedReportType,
            requests = filteredRequests,
            currency = config.currencyCode,
            showAmounts = access.canViewAmounts,
        )
}

class OvertimeManagementViewModel(
    private val hospitalId: String,
    private val actorUid: String,
    private val actorLabel: String,
    private val employeeOnly: Boolean,
    private val otRepo: OvertimeManagementRepository,
    private val orgRepo: OrganizationRepository,
    private val empRepo: EmployeeManagementRepository,
    private val shiftRepo: ShiftManagementRepository,
    private val calendarRepo: CalendarOffRepository,
    private val attendanceRepo: AttendanceRepository,
    private val leaveRepo: LeaveManagementRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(OvertimeUiState(employeeOnlyMode = employeeOnly))
    val state: StateFlow<OvertimeUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private var started = false
    private var historyJob: Job? = null

    fun openWorkspace() {
        _state.update {
            it.copy(screen = if (employeeOnly) OvertimeScreen.EmployeeWorkspace else OvertimeScreen.AdminWorkspace)
        }
        if (!started) {
            started = true
            startObservers()
        }
    }

    fun closeWorkspace() {
        _state.update { it.copy(screen = OvertimeScreen.None, exportCsvPreview = null, historyDialogRequest = null) }
    }

    private fun startObservers() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val access = otRepo.fetchCallerAccess(hospitalId).getOrDefault(OvertimeCallerAccess(uid = actorUid))
            _state.update { it.copy(access = access, loading = false) }
        }
        viewModelScope.launch { otRepo.observeConfig(hospitalId).collect { c -> _state.update { it.copy(config = c) } } }
        viewModelScope.launch { otRepo.observePolicies(hospitalId).collect { p -> _state.update { it.copy(policies = p) } } }
        viewModelScope.launch { otRepo.observeRates(hospitalId).collect { r -> _state.update { it.copy(rates = r) } } }
        viewModelScope.launch { shiftRepo.observeShifts(hospitalId).collect { s -> _state.update { it.copy(shifts = s) } } }
        viewModelScope.launch { calendarRepo.observeHolidays(hospitalId).collect { h -> _state.update { it.copy(holidays = h) } } }
        viewModelScope.launch { calendarRepo.observeWeeklyOffPolicies(hospitalId).collect { w -> _state.update { it.copy(weeklyOffPolicies = w) } } }
        viewModelScope.launch { calendarRepo.observeRotationPatterns(hospitalId).collect { r -> _state.update { it.copy(rotations = r) } } }
        viewModelScope.launch { calendarRepo.observeExceptions(hospitalId).collect { e -> _state.update { it.copy(weeklyOffExceptions = e) } } }
        viewModelScope.launch {
            empRepo.observeEmployees(hospitalId, 200).collect { list ->
                val self = list.firstOrNull { it.userId == actorUid }
                _state.update { it.copy(employees = list, selfEmployee = self ?: it.selfEmployee) }
            }
        }
        if (employeeOnly) {
            viewModelScope.launch { otRepo.observeMyRequests(hospitalId, actorUid).collect { r -> _state.update { it.copy(myRequests = r) } } }
            viewModelScope.launch { otRepo.observeMyAssignments(hospitalId, actorUid).collect { a -> _state.update { it.copy(myAssignments = a) } } }
            viewModelScope.launch { attendanceRepo.observeMyAttendance(hospitalId, actorUid).collect { a -> _state.update { it.copy(attendanceRecords = a) } } }
            viewModelScope.launch { leaveRepo.observeMyRequests(hospitalId, actorUid).collect { l -> _state.update { it.copy(leaveRequests = l) } } }
        } else {
            viewModelScope.launch { orgRepo.observeDepartments(hospitalId, 100).collect { d -> _state.update { it.copy(departments = d) } } }
            viewModelScope.launch { orgRepo.observeDesignations(hospitalId, 100).collect { d -> _state.update { it.copy(designations = d) } } }
            viewModelScope.launch { otRepo.observeAllRequests(hospitalId).collect { r -> _state.update { it.copy(allRequests = r) } } }
            viewModelScope.launch { otRepo.observeAssignments(hospitalId).collect { a -> _state.update { it.copy(assignments = a) } } }
            viewModelScope.launch { attendanceRepo.observeHospitalAttendance(hospitalId).collect { a -> _state.update { it.copy(attendanceRecords = a) } } }
            viewModelScope.launch { leaveRepo.observeAllRequests(hospitalId).collect { l -> _state.update { it.copy(leaveRequests = l) } } }
        }
    }

    fun selectWorkspaceTab(tab: OvertimeWorkspaceTab) = _state.update { it.copy(workspaceTab = tab) }
    fun selectEmployeeTab(tab: OvertimeEmployeeTab) = _state.update { it.copy(employeeTab = tab) }
    fun updateFilter(block: (OvertimeDashboardFilter) -> OvertimeDashboardFilter) = _state.update { it.copy(filter = block(it.filter)) }
    fun selectReportType(type: OvertimeReportType) = _state.update { it.copy(selectedReportType = type) }
    fun updateAppForm(block: (OvertimeApplicationFormInput) -> OvertimeApplicationFormInput) = _state.update { it.copy(appForm = block(it.appForm)) }
    fun updatePolicyForm(block: (OvertimePolicyFormInput) -> OvertimePolicyFormInput) = _state.update { it.copy(policyForm = block(it.policyForm)) }
    fun updateRateForm(block: (OvertimeRateFormInput) -> OvertimeRateFormInput) = _state.update { it.copy(rateForm = block(it.rateForm)) }
    fun updateAssignForm(block: (OvertimeAssignmentFormInput) -> OvertimeAssignmentFormInput) = _state.update { it.copy(assignForm = block(it.assignForm)) }

    fun submitOtRequest() {
        val st = _state.value
        val emp = st.selfEmployee ?: run {
            _events.tryEmit("Employee profile not linked to this account.")
            return
        }
        val policy = OvertimeManagementPolicy.resolveApplicablePolicy(emp, st.appForm.otDate.trim(), st.policies) ?: run {
            _events.tryEmit("No active OT policy applies on this date.")
            return
        }
        val dayClass = st.liveDayClassification
        val rate = OvertimeManagementPolicy.resolveApplicableRate(emp, dayClass.category, st.appForm.otDate.trim(), st.rates)
        val shift = st.shifts.firstOrNull { it.id == st.appForm.shiftId }
        val att = st.attendanceRecords.firstOrNull { it.employeeId == emp.id && it.effectiveDateIso() == st.appForm.otDate.trim() }
        val calc = st.liveCalculation ?: run {
            _events.tryEmit("Enter valid OT date and start/end times.")
            return
        }
        calc.error?.let {
            _events.tryEmit(it)
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            otRepo.submitOtRequest(
                hospitalId = hospitalId,
                employee = emp,
                policy = policy,
                rate = rate,
                shift = shift,
                input = st.appForm,
                category = dayClass.category,
                calculation = calc,
                existingRequests = st.myRequests,
                config = st.config,
                todayIso = st.todayIso,
                hasLeaveConflict = st.liveLeaveConflict,
                hasWeeklyOffConflict = dayClass.isWeeklyOff,
                hasHolidayConflict = dayClass.isHoliday,
                attendanceId = att?.id,
                dutyRosterId = att?.dutyRosterId,
                actorLabel = actorLabel,
            ).onSuccess {
                _state.update { it.copy(saving = false, appForm = OvertimeApplicationFormInput(otDate = it.todayIso), employeeTab = OvertimeEmployeeTab.HISTORY) }
                _events.tryEmit("OT request submitted (${it.requestStatus}).")
            }.onFailure { err ->
                _state.update { it.copy(saving = false) }
                _events.tryEmit(err.message ?: "Failed to submit OT request.")
            }
        }
    }

    fun assignOvertimeBulk() {
        val st = _state.value
        val targets = st.employees.filter { emp ->
            when {
                st.assignForm.selectedEmployeeIds.isNotEmpty() -> emp.id in st.assignForm.selectedEmployeeIds
                st.assignForm.departmentId.isNotBlank() -> emp.departmentId == st.assignForm.departmentId
                else -> false
            }
        }
        val shift = st.shifts.firstOrNull { it.id == st.assignForm.shiftId }
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            otRepo.assignOvertimeBulk(
                hospitalId = hospitalId,
                employees = targets,
                input = st.assignForm,
                shift = shift,
                categoryForEmployee = { emp ->
                    OvertimeManagementPolicy.classifyOtDay(emp.id, emp.departmentId, st.assignForm.otDate, st.holidays, st.weeklyOffPolicies, st.rotations, st.weeklyOffExceptions).category
                },
                conflictsForEmployee = { emp ->
                    val cls = OvertimeManagementPolicy.classifyOtDay(emp.id, emp.departmentId, st.assignForm.otDate, st.holidays, st.weeklyOffPolicies, st.rotations, st.weeklyOffExceptions)
                    Triple(
                        OvertimeManagementPolicy.hasApprovedLeaveOnDate(emp.id, st.assignForm.otDate, st.leaveRequests),
                        cls.isWeeklyOff,
                        cls.isHoliday,
                    )
                },
                existingAssignments = st.assignments,
                actorLabel = actorLabel,
            ).onSuccess { count ->
                _state.update { it.copy(saving = false, assignForm = OvertimeAssignmentFormInput(otDate = it.todayIso)) }
                _events.tryEmit("Assigned OT to $count employee(s).")
            }.onFailure { err ->
                _state.update { it.copy(saving = false) }
                _events.tryEmit(err.message ?: "Failed to assign OT.")
            }
        }
    }

    fun savePolicy() {
        val st = _state.value
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            otRepo.savePolicy(hospitalId, st.policyForm, st.policies, actorLabel)
                .onSuccess {
                    _state.update { it.copy(saving = false, policyForm = OvertimePolicyFormInput(effectiveFrom = it.todayIso)) }
                    _events.tryEmit("OT policy saved (v${it.version}).")
                }
                .onFailure { err ->
                    _state.update { it.copy(saving = false) }
                    _events.tryEmit(err.message ?: "Failed to save OT policy.")
                }
        }
    }

    fun saveRate() {
        val st = _state.value
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            otRepo.saveRate(hospitalId, st.rateForm, st.config.currencyCode, st.rates, actorLabel)
                .onSuccess {
                    _state.update { it.copy(saving = false, rateForm = OvertimeRateFormInput(effectiveFrom = it.todayIso)) }
                    _events.tryEmit("OT rate saved.")
                }
                .onFailure { err ->
                    _state.update { it.copy(saving = false) }
                    _events.tryEmit(err.message ?: "Failed to save OT rate.")
                }
        }
    }

    fun saveConfig(config: OvertimeHospitalConfig) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true) }
            otRepo.saveConfig(hospitalId, config, actorLabel)
                .onSuccess {
                    _state.update { it.copy(saving = false) }
                    _events.tryEmit("OT workflow settings saved.")
                }
                .onFailure { err ->
                    _state.update { it.copy(saving = false) }
                    _events.tryEmit(err.message ?: "Failed to save settings.")
                }
        }
    }

    fun hrVerify(req: OvertimeApplication, remarks: String) {
        val st = _state.value
        viewModelScope.launch {
            otRepo.hrVerifyOrApprove(hospitalId, req, remarks, st.config, actorLabel)
                .onSuccess { next ->
                    _events.tryEmit("OT updated to ${next.label}.")
                    otRepo.refreshAggregateStats(hospitalId, st.allRequests, st.policies, st.monthPrefix)
                }
                .onFailure { err -> _events.tryEmit(err.message ?: "HR verification failed.") }
        }
    }

    fun adminApprove(req: OvertimeApplication, remarks: String) {
        val st = _state.value
        viewModelScope.launch {
            otRepo.adminApprove(hospitalId, req, remarks, null, st.config, actorLabel)
                .onSuccess {
                    _events.tryEmit("OT approved (PENDING_PAYROLL_PROCESSING).")
                    otRepo.refreshAggregateStats(hospitalId, st.allRequests, st.policies, st.monthPrefix)
                }
                .onFailure { err -> _events.tryEmit(err.message ?: "Approval failed.") }
        }
    }

    fun reject(req: OvertimeApplication, remarks: String) {
        val st = _state.value
        viewModelScope.launch {
            otRepo.rejectRequest(hospitalId, req, remarks, actorLabel)
                .onSuccess {
                    _events.tryEmit("OT request rejected.")
                    otRepo.refreshAggregateStats(hospitalId, st.allRequests, st.policies, st.monthPrefix)
                }
                .onFailure { err -> _events.tryEmit(err.message ?: "Rejection failed.") }
        }
    }

    fun cancel(req: OvertimeApplication, reason: String, isManager: Boolean) {
        val st = _state.value
        viewModelScope.launch {
            otRepo.cancelRequest(hospitalId, req, reason, st.config, actorLabel, isManager)
                .onSuccess { _events.tryEmit("OT request cancelled.") }
                .onFailure { err -> _events.tryEmit(err.message ?: "Cancellation failed.") }
        }
    }

    fun openHistory(req: OvertimeApplication) {
        _state.update { it.copy(historyDialogRequest = req, selectedRequestHistory = emptyList()) }
        historyJob?.cancel()
        historyJob = viewModelScope.launch {
            otRepo.observeRequestHistory(hospitalId, req.id).collect { list ->
                _state.update { it.copy(selectedRequestHistory = list) }
            }
        }
    }

    fun dismissHistory() {
        historyJob?.cancel()
        _state.update { it.copy(historyDialogRequest = null, selectedRequestHistory = emptyList()) }
    }

    fun exportCsv() {
        val st = _state.value
        val csv = OvertimeManagementPolicy.buildRequestsCsv(st.filteredRequests, st.config.currencyCode, st.access.canViewAmounts)
        _state.update { it.copy(exportCsvPreview = csv) }
    }

    fun dismissCsv() = _state.update { it.copy(exportCsvPreview = null) }

    companion object {
        fun managerFactory(
            container: com.example.core.AppContainer,
            session: com.example.models.UnifiedAuthSession,
        ): androidx.lifecycle.ViewModelProvider.Factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = OvertimeManagementViewModel(
                hospitalId = session.hospitalId.orEmpty(),
                actorUid = session.uid,
                actorLabel = session.displayLabel,
                employeeOnly = false,
                otRepo = container.overtimeManagementRepository,
                orgRepo = container.organizationRepository,
                empRepo = container.employeeManagementRepository,
                shiftRepo = container.shiftManagementRepository,
                calendarRepo = container.calendarOffRepository,
                attendanceRepo = container.attendanceRepository,
                leaveRepo = container.leaveManagementRepository,
            ) as T
        }

        fun employeeFactory(
            container: com.example.core.AppContainer,
            session: com.example.models.UnifiedAuthSession,
        ): androidx.lifecycle.ViewModelProvider.Factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = OvertimeManagementViewModel(
                hospitalId = session.hospitalId.orEmpty(),
                actorUid = session.uid,
                actorLabel = session.displayLabel,
                employeeOnly = true,
                otRepo = container.overtimeManagementRepository,
                orgRepo = container.organizationRepository,
                empRepo = container.employeeManagementRepository,
                shiftRepo = container.shiftManagementRepository,
                calendarRepo = container.calendarOffRepository,
                attendanceRepo = container.attendanceRepository,
                leaveRepo = container.leaveManagementRepository,
            ) as T
        }
    }
}
