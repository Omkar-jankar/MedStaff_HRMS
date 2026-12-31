package com.example.presentation.ess

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.NetworkMonitor
import com.example.domain.usecase.EssHelper
import com.example.models.AppNotification
import com.example.models.AttendanceCorrectionRequest
import com.example.models.Department
import com.example.models.Designation
import com.example.models.Employee
import com.example.models.EmployeeDocument
import com.example.models.EmployeeIdCard
import com.example.models.EmployeeLeaveBalance
import com.example.models.EssAuditEntry
import com.example.models.EssConstants
import com.example.models.EssDashboardConfig
import com.example.models.EssDashboardSnapshot
import com.example.models.EssModuleKey
import com.example.models.EssNotificationFilter
import com.example.models.EssNotificationItem
import com.example.models.EssProfileUpdateFormInput
import com.example.models.EssSearchItem
import com.example.models.EssSummaryCardData
import com.example.models.ExitDocumentRecord
import com.example.models.GpsAttendanceRecord
import com.example.models.HandoverTask
import com.example.models.HolidayRecord
import com.example.models.HospitalAnnouncement
import com.example.models.LeaveApplication
import com.example.models.LoanAccount
import com.example.models.ProfileUpdateRequest
import com.example.models.SalarySlipRecord
import com.example.models.ShiftAssignment
import com.example.models.SupportRequest
import com.example.repositories.AttendanceCorrectionRepository
import com.example.repositories.AttendanceRepository
import com.example.repositories.CalendarOffRepository
import com.example.repositories.DocumentIdCardRepository
import com.example.repositories.EmployeeManagementRepository
import com.example.repositories.EssCallerAccess
import com.example.repositories.EssRepository
import com.example.repositories.ExitManagementRepository
import com.example.repositories.LeaveManagementRepository
import com.example.repositories.LoanManagementRepository
import com.example.repositories.OrganizationRepository
import com.example.repositories.SalarySlipRepository
import com.example.repositories.ShiftAssignmentRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EssUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val isOnline: Boolean = true,
    val employeeMode: Boolean = true,
    val hospitalId: String = "",
    val userId: String = "",
    val employee: Employee? = null,
    val departmentName: String = "",
    val designationName: String = "",
    val departments: List<Department> = emptyList(),
    val designations: List<Designation> = emptyList(),
    val config: EssDashboardConfig = EssDashboardConfig(),
    val snapshot: EssDashboardSnapshot = EssDashboardSnapshot(),
    val summaryCards: List<EssSummaryCardData> = emptyList(),
    val searchQuery: String = "",
    val searchResults: List<EssSearchItem> = emptyList(),
    val notifications: List<EssNotificationItem> = emptyList(),
    val selectedNotificationFilter: EssNotificationFilter = EssNotificationFilter.ALL,
    val announcements: List<HospitalAnnouncement> = emptyList(),
    val profileRequests: List<ProfileUpdateRequest> = emptyList(),
    val supportRequests: List<SupportRequest> = emptyList(),
    val employeeDocuments: List<EmployeeDocument> = emptyList(),
    val idCard: EmployeeIdCard? = null,
    val finalizedSalarySlips: List<SalarySlipRecord> = emptyList(),
    val exitDocuments: List<ExitDocumentRecord> = emptyList(),
    val auditEntries: List<EssAuditEntry> = emptyList(),
    val lastSyncedEpochMs: Long = 0L,
    val isFromCache: Boolean = false,
    val isCacheStale: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
    val error: String? = null,
)

class EssViewModel(
    private val essRepo: EssRepository,
    private val employeeRepo: EmployeeManagementRepository,
    private val orgRepo: OrganizationRepository,
    private val attendanceRepo: AttendanceRepository,
    private val correctionRepo: AttendanceCorrectionRepository,
    private val leaveRepo: LeaveManagementRepository,
    private val shiftAssignmentRepo: ShiftAssignmentRepository,
    private val calendarRepo: CalendarOffRepository,
    private val salarySlipRepo: SalarySlipRepository,
    private val loanRepo: LoanManagementRepository,
    private val exitRepo: ExitManagementRepository,
    private val docRepo: DocumentIdCardRepository,
    private val networkMonitor: NetworkMonitor,
) : ViewModel() {

    private val _state = MutableStateFlow(EssUiState())
    val state: StateFlow<EssUiState> = _state.asStateFlow()

    private var callerAccess: EssCallerAccess? = null
    private var startedEmployeeId: String? = null
    private var jobs: MutableList<Job> = mutableListOf()

    // Latest raw source lists used to recompute snapshot cleanly without duplicating business engines
    private var rawEmployee: Employee? = null
    private var rawDepts: List<Department> = emptyList()
    private var rawDesigs: List<Designation> = emptyList()
    private var rawAttendance: List<GpsAttendanceRecord> = emptyList()
    private var rawCorrections: List<AttendanceCorrectionRequest> = emptyList()
    private var rawLeaveBalance: EmployeeLeaveBalance? = null
    private var rawLeaveApps: List<LeaveApplication> = emptyList()
    private var rawShifts: List<ShiftAssignment> = emptyList()
    private var rawHolidays: List<HolidayRecord> = emptyList()
    private var rawSlips: List<SalarySlipRecord> = emptyList()
    private var rawLoans: List<LoanAccount> = emptyList()
    private var rawHandovers: List<HandoverTask> = emptyList()
    private var rawNotifications: List<AppNotification> = emptyList()
    private var rawAnnouncements: List<HospitalAnnouncement> = emptyList()
    private var readAnnouncementIds: Set<String> = emptySet()
    private var allSearchItems: List<EssSearchItem> = emptyList()

    fun start(
        access: EssCallerAccess,
        employeeId: String?,
        employeeMode: Boolean,
    ) {
        if (callerAccess == access && startedEmployeeId == employeeId && _state.value.employeeMode == employeeMode && jobs.isNotEmpty()) {
            return
        }
        cancelJobs()
        callerAccess = access
        startedEmployeeId = employeeId
        _state.update {
            it.copy(
                loading = true,
                hospitalId = access.hospitalId,
                userId = access.uid,
                employeeMode = employeeMode,
                isOnline = networkMonitor.isCurrentlyOnline(),
            )
        }

        // Network state
        jobs += viewModelScope.launch {
            networkMonitor.isOnline.collect { online ->
                _state.update { st ->
                    st.copy(
                        isOnline = online,
                        isCacheStale = EssHelper.isCacheStale(st.lastSyncedEpochMs, System.currentTimeMillis()),
                    )
                }
            }
        }

        // Shared config
        jobs += viewModelScope.launch {
            essRepo.observeConfig(access.hospitalId).collect { cfg ->
                _state.update { st ->
                    st.copy(config = cfg, loading = false)
                }
                rebuildDerived(saveCache = false)
            }
        }

        // Announcements (both employee and admin)
        jobs += viewModelScope.launch {
            essRepo.observeAnnouncements(
                hospitalId = access.hospitalId,
                publishedOnly = employeeMode || !access.canManageAnnouncements,
            ).collect { list ->
                rawAnnouncements = list
                _state.update { it.copy(announcements = list) }
                rebuildDerived(saveCache = false)
            }
        }

        if (employeeMode) {
            startEmployeeStreams(access, employeeId)
        } else {
            startAdminStreams(access)
        }
    }

    private fun startEmployeeStreams(access: EssCallerAccess, employeeId: String?) {
        // Restore Room offline cache immediately before Firestore emits
        jobs += viewModelScope.launch {
            readAnnouncementIds = essRepo.getReadAnnouncementIds(access.hospitalId, access.uid)
            val cached = essRepo.loadCachedSnapshot(access.hospitalId, access.uid)
            if (cached != null) {
                val now = System.currentTimeMillis()
                _state.update {
                    it.copy(
                        snapshot = cached,
                        summaryCards = EssHelper.buildSummaryCards(cached, it.config),
                        lastSyncedEpochMs = cached.lastSyncedEpochMs,
                        isFromCache = true,
                        isCacheStale = EssHelper.isCacheStale(cached.lastSyncedEpochMs, now),
                        loading = false,
                    )
                }
            }
        }

        if (!employeeId.isNullOrBlank()) {
            jobs += viewModelScope.launch {
                employeeRepo.observeEmployee(access.hospitalId, employeeId).collect { emp ->
                    rawEmployee = emp
                    _state.update { it.copy(employee = emp) }
                    rebuildDerived(saveCache = true)
                }
            }
            jobs += viewModelScope.launch {
                leaveRepo.observeEmployeeBalance(access.hospitalId, employeeId).collect { bal ->
                    rawLeaveBalance = bal
                    rebuildDerived(saveCache = true)
                }
            }
            jobs += viewModelScope.launch {
                docRepo.observeDocumentsForEmployee(access.hospitalId, employeeId).collect { docs ->
                    _state.update { it.copy(employeeDocuments = docs) }
                }
            }
            jobs += viewModelScope.launch {
                docRepo.observeIdCard(access.hospitalId, employeeId).collect { card ->
                    _state.update { it.copy(idCard = card) }
                }
            }
        }

        jobs += viewModelScope.launch {
            orgRepo.observeDepartments(access.hospitalId).collect { list ->
                rawDepts = list
                _state.update { it.copy(departments = list) }
                rebuildDerived(saveCache = false)
            }
        }
        jobs += viewModelScope.launch {
            orgRepo.observeDesignations(access.hospitalId).collect { list ->
                rawDesigs = list
                _state.update { it.copy(designations = list) }
                rebuildDerived(saveCache = false)
            }
        }
        jobs += viewModelScope.launch {
            attendanceRepo.observeMyAttendance(access.hospitalId, access.uid).collect { list ->
                rawAttendance = list
                rebuildDerived(saveCache = true)
            }
        }
        jobs += viewModelScope.launch {
            correctionRepo.observeMyRequests(access.hospitalId, access.uid).collect { list ->
                rawCorrections = list
                rebuildDerived(saveCache = true)
            }
        }
        jobs += viewModelScope.launch {
            leaveRepo.observeMyRequests(access.hospitalId, access.uid).collect { list ->
                rawLeaveApps = list
                rebuildDerived(saveCache = true)
            }
        }
        jobs += viewModelScope.launch {
            shiftAssignmentRepo.observeMyAssignments(access.hospitalId, employeeId, access.uid).collect { list ->
                rawShifts = list
                rebuildDerived(saveCache = true)
            }
        }
        jobs += viewModelScope.launch {
            calendarRepo.observeHolidays(access.hospitalId).collect { list ->
                rawHolidays = list
                rebuildDerived(saveCache = true)
            }
        }
        jobs += viewModelScope.launch {
            salarySlipRepo.observeMySlips(access.hospitalId, access.uid).collect { list ->
                rawSlips = list
                _state.update { it.copy(finalizedSalarySlips = list.filter { s -> EssHelper.isVisibleEmployeeSalarySlip(s) }) }
                rebuildDerived(saveCache = true)
            }
        }
        jobs += viewModelScope.launch {
            loanRepo.observeMyAccounts(access.hospitalId, access.uid).collect { list ->
                rawLoans = list
                rebuildDerived(saveCache = true)
            }
        }
        jobs += viewModelScope.launch {
            exitRepo.observeMyHandovers(access.hospitalId, access.uid).collect { list ->
                rawHandovers = list
                rebuildDerived(saveCache = true)
            }
        }
        jobs += viewModelScope.launch {
            exitRepo.observeMyDocuments(access.hospitalId, access.uid).collect { list ->
                _state.update { it.copy(exitDocuments = list) }
            }
        }
        jobs += viewModelScope.launch {
            essRepo.observeMyNotifications(access.hospitalId, access.uid).collect { list ->
                rawNotifications = list
                rebuildDerived(saveCache = true)
            }
        }
        jobs += viewModelScope.launch {
            essRepo.observeMyProfileUpdateRequests(access.hospitalId, access.uid).collect { list ->
                _state.update { it.copy(profileRequests = list) }
            }
        }
        jobs += viewModelScope.launch {
            essRepo.observeMySupportRequests(access.hospitalId, access.uid).collect { list ->
                _state.update { it.copy(supportRequests = list) }
            }
        }
    }

    private fun startAdminStreams(access: EssCallerAccess) {
        if (access.canManageProfileRequests) {
            jobs += viewModelScope.launch {
                essRepo.observeAllProfileUpdateRequests(access.hospitalId).collect { list ->
                    _state.update { it.copy(profileRequests = list, loading = false) }
                }
            }
        }
        if (access.canManageSupport) {
            jobs += viewModelScope.launch {
                essRepo.observeAllSupportRequests(access.hospitalId).collect { list ->
                    _state.update { it.copy(supportRequests = list, loading = false) }
                }
            }
        }
        jobs += viewModelScope.launch {
            essRepo.observeEssAudit(access.hospitalId).collect { list ->
                _state.update { it.copy(auditEntries = list, loading = false) }
            }
        }
        _state.update { it.copy(loading = false) }
    }

    private fun rebuildDerived(saveCache: Boolean) {
        val access = callerAccess ?: return
        if (!_state.value.employeeMode) return
        val cfg = _state.value.config
        val deptName = rawDepts.firstOrNull { it.id == rawEmployee?.departmentId }?.name.orEmpty()
        val desigName = rawDesigs.firstOrNull { it.id == rawEmployee?.designationId }?.title.orEmpty()

        val notifItems = buildCombinedNotifications(cfg)
        val nowMs = System.currentTimeMillis()
        val syncedMs = if (_state.value.isOnline) nowMs else _state.value.lastSyncedEpochMs

        val snapshot = EssHelper.buildDashboardSnapshot(
            hospitalId = access.hospitalId,
            userId = access.uid,
            employee = rawEmployee,
            departmentName = deptName,
            designationName = desigName,
            todayIso = EssHelper.todayIso(),
            hour24 = EssHelper.currentHour(),
            attendanceRecords = rawAttendance,
            correctionRequests = rawCorrections,
            leaveBalance = rawLeaveBalance,
            leaveApplications = rawLeaveApps,
            shiftAssignments = rawShifts,
            holidays = rawHolidays,
            salarySlips = rawSlips,
            loanAccounts = rawLoans,
            handoverTasks = rawHandovers,
            notifications = notifItems,
            lastSyncedEpochMs = syncedMs,
        )

        val cards = EssHelper.buildSummaryCards(snapshot, cfg)
        allSearchItems = EssHelper.buildSearchItems(cfg, notifItems, rawSlips, rawHolidays)

        _state.update { st ->
            st.copy(
                departmentName = deptName,
                designationName = desigName,
                snapshot = snapshot,
                summaryCards = cards,
                notifications = notifItems,
                searchResults = EssHelper.filterSearchItems(st.searchQuery, cfg, allSearchItems),
                lastSyncedEpochMs = if (syncedMs > 0L) syncedMs else st.lastSyncedEpochMs,
                isFromCache = !st.isOnline && st.lastSyncedEpochMs > 0L,
                isCacheStale = EssHelper.isCacheStale(syncedMs, nowMs),
                loading = false,
                refreshing = false,
            )
        }

        if (saveCache && _state.value.isOnline && rawEmployee != null) {
            viewModelScope.launch { essRepo.saveCachedSnapshot(snapshot) }
        }
    }

    private fun buildCombinedNotifications(cfg: EssDashboardConfig): List<EssNotificationItem> {
        val personal = rawNotifications.map { n ->
            val catKey = n.category.uppercase()
            val target = when {
                catKey.contains("ATTENDANCE") -> EssModuleKey.ATTENDANCE
                catKey.contains("LEAVE") -> EssModuleKey.LEAVE
                catKey.contains("SHIFT") -> EssModuleKey.MY_SHIFT
                catKey.contains("OVERTIME") || catKey == "OT" -> EssModuleKey.OVERTIME
                catKey.contains("OUTDOOR") -> EssModuleKey.OUTDOOR_DUTY
                catKey.contains("PAYROLL") || catKey.contains("SALARY") -> EssModuleKey.SALARY_SLIPS
                catKey.contains("LOAN") -> EssModuleKey.LOAN_ADVANCE
                catKey.contains("RESIGN") || catKey.contains("EXIT") -> EssModuleKey.RESIGNATION_EXIT
                else -> EssModuleKey.NOTIFICATIONS
            }
            EssNotificationItem(
                id = n.id,
                title = n.title,
                body = n.body,
                categoryKey = catKey,
                categoryLabel = catKey.replace('_', ' '),
                isAnnouncement = false,
                read = n.read,
                createdAtEpochMs = n.createdAt?.toDate()?.time ?: 0L,
                targetModule = target,
            )
        }
        val ann = if (cfg.announcementsVisible) {
            rawAnnouncements.filter { it.active }.map { a ->
                EssNotificationItem(
                    id = "ann_${a.id}",
                    title = a.title,
                    body = a.body,
                    categoryKey = "HR_ANNOUNCEMENTS",
                    categoryLabel = "HR Announcements",
                    isAnnouncement = true,
                    read = a.id in readAnnouncementIds,
                    createdAtEpochMs = a.createdAt?.toDate()?.time ?: 0L,
                    targetModule = EssModuleKey.NOTIFICATIONS,
                )
            }
        } else {
            emptyList()
        }
        return (personal + ann).sortedByDescending { it.createdAtEpochMs }
    }

    fun refresh() {
        _state.update { it.copy(refreshing = true) }
        rebuildDerived(saveCache = true)
    }

    fun setSearchQuery(q: String) {
        _state.update { st ->
            st.copy(
                searchQuery = q,
                searchResults = EssHelper.filterSearchItems(q, st.config, allSearchItems),
            )
        }
    }

    fun setNotificationFilter(filter: EssNotificationFilter) {
        _state.update { it.copy(selectedNotificationFilter = filter) }
    }

    fun markNotificationRead(item: EssNotificationItem) {
        val access = callerAccess ?: return
        viewModelScope.launch {
            if (item.isAnnouncement) {
                val realId = item.id.removePrefix("ann_")
                essRepo.markAnnouncementReadLocally(access.hospitalId, access.uid, realId)
                readAnnouncementIds = readAnnouncementIds + realId
                rebuildDerived(saveCache = false)
            } else {
                essRepo.markNotificationRead(access, item.id)
                    .onFailure { e -> _state.update { it.copy(error = e.message) } }
            }
        }
    }

    fun markAllNotificationsRead() {
        val access = callerAccess ?: return
        val items = _state.value.notifications.filter { !it.read }
        viewModelScope.launch {
            val personalIds = items.filter { !it.isAnnouncement }.map { it.id }
            val annIds = items.filter { it.isAnnouncement }.map { it.id.removePrefix("ann_") }
            annIds.forEach { essRepo.markAnnouncementReadLocally(access.hospitalId, access.uid, it) }
            if (annIds.isNotEmpty()) readAnnouncementIds = readAnnouncementIds + annIds
            if (personalIds.isNotEmpty()) {
                essRepo.markAllNotificationsRead(access, personalIds)
                    .onSuccess { _state.update { it.copy(message = "All notifications marked as read.") } }
                    .onFailure { e -> _state.update { it.copy(error = e.message) } }
            } else {
                rebuildDerived(saveCache = false)
                _state.update { it.copy(message = "All announcements marked as read.") }
            }
        }
    }

    fun submitProfileUpdateRequest(input: EssProfileUpdateFormInput) {
        val access = callerAccess ?: return
        val emp = rawEmployee ?: run {
            _state.update { it.copy(error = "Employee profile is not loaded yet.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null, message = null) }
            val normMob = EssHelper.normalizeMobileOrNull(input.mobile)
            val normEm = EssHelper.normalizeEmailOrNull(input.email)
            val (dupMob, dupEm) = try {
                essRepo.checkMobileOrEmailConflict(access.hospitalId, emp.id, normMob, normEm)
            } catch (_: Exception) {
                false to false
            }
            val validation = EssHelper.validateProfileUpdateInput(
                employee = emp,
                config = _state.value.config,
                input = input,
                existingRequests = _state.value.profileRequests,
                duplicateMobileFound = dupMob,
                duplicateEmailFound = dupEm,
            )
            if (!validation.valid) {
                _state.update { it.copy(busy = false, error = validation.errorMessage) }
                return@launch
            }
            essRepo.submitProfileUpdateRequest(
                access = access,
                employee = emp,
                fieldChanges = validation.sanitizedChanges,
                previousValues = validation.previousValues,
                normalizedMobile = validation.normalizedMobile,
                normalizedEmail = validation.normalizedEmail,
                reason = input.reason,
            ).onSuccess {
                _state.update { it.copy(busy = false, message = "Profile update request submitted (${EssConstants.PENDING_BACKEND_VALIDATION}).") }
            }.onFailure { e ->
                _state.update { it.copy(busy = false, error = e.message ?: "Failed to submit profile update request.") }
            }
        }
    }

    fun cancelProfileUpdateRequest(requestId: String) {
        val access = callerAccess ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            essRepo.cancelProfileUpdateRequest(access, requestId)
                .onSuccess { _state.update { it.copy(busy = false, message = "Profile update request cancelled.") } }
                .onFailure { e -> _state.update { it.copy(busy = false, error = e.message) } }
        }
    }

    fun reviewProfileUpdateRequest(requestId: String, approve: Boolean, remarks: String) {
        val access = callerAccess ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            essRepo.reviewProfileUpdateRequest(access, requestId, approve, remarks)
                .onSuccess {
                    _state.update { it.copy(busy = false, message = if (approve) "Profile update approved." else "Profile update rejected.") }
                }
                .onFailure { e -> _state.update { it.copy(busy = false, error = e.message) } }
        }
    }

    fun submitSupportRequest(category: String, subject: String, description: String, priority: String) {
        val access = callerAccess ?: return
        val emp = rawEmployee ?: run {
            _state.update { it.copy(error = "Employee profile is not loaded yet.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            essRepo.submitSupportRequest(access, emp, category, subject, description, priority)
                .onSuccess { _state.update { it.copy(busy = false, message = "Support request submitted.") } }
                .onFailure { e -> _state.update { it.copy(busy = false, error = e.message) } }
        }
    }

    fun updateSupportRequest(requestId: String, status: String, assignedDepartment: String, remarks: String) {
        val access = callerAccess ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            essRepo.updateSupportRequest(access, requestId, status, assignedDepartment, remarks)
                .onSuccess { _state.update { it.copy(busy = false, message = "Support request updated.") } }
                .onFailure { e -> _state.update { it.copy(busy = false, error = e.message) } }
        }
    }

    fun saveDashboardConfig(config: EssDashboardConfig) {
        val access = callerAccess ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            essRepo.saveConfig(access, config)
                .onSuccess { _state.update { it.copy(busy = false, message = "ESS dashboard configuration saved.") } }
                .onFailure { e -> _state.update { it.copy(busy = false, error = e.message) } }
        }
    }

    fun createAnnouncement(title: String, body: String, priority: String) {
        val access = callerAccess ?: return
        if (title.trim().length < 3 || body.trim().length < 5) {
            _state.update { it.copy(error = "Enter a valid announcement title and message.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            essRepo.createAnnouncement(access, title, body, priority)
                .onSuccess { _state.update { it.copy(busy = false, message = "Announcement published.") } }
                .onFailure { e -> _state.update { it.copy(busy = false, error = e.message) } }
        }
    }

    fun toggleAnnouncement(id: String, active: Boolean) {
        val access = callerAccess ?: return
        viewModelScope.launch {
            essRepo.toggleAnnouncementActive(access, id, active)
                .onFailure { e -> _state.update { it.copy(error = e.message) } }
        }
    }

    fun clearMessages() {
        _state.update { it.copy(message = null, error = null) }
    }

    private fun cancelJobs() {
        jobs.forEach { it.cancel() }
        jobs.clear()
    }

    override fun onCleared() {
        cancelJobs()
        super.onCleared()
    }
}

class EssViewModelFactory(
    private val essRepo: EssRepository,
    private val employeeRepo: EmployeeManagementRepository,
    private val orgRepo: OrganizationRepository,
    private val attendanceRepo: AttendanceRepository,
    private val correctionRepo: AttendanceCorrectionRepository,
    private val leaveRepo: LeaveManagementRepository,
    private val shiftAssignmentRepo: ShiftAssignmentRepository,
    private val calendarRepo: CalendarOffRepository,
    private val salarySlipRepo: SalarySlipRepository,
    private val loanRepo: LoanManagementRepository,
    private val exitRepo: ExitManagementRepository,
    private val docRepo: DocumentIdCardRepository,
    private val networkMonitor: NetworkMonitor,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        EssViewModel(
            essRepo, employeeRepo, orgRepo, attendanceRepo, correctionRepo,
            leaveRepo, shiftAssignmentRepo, calendarRepo, salarySlipRepo,
            loanRepo, exitRepo, docRepo, networkMonitor,
        ) as T
}
