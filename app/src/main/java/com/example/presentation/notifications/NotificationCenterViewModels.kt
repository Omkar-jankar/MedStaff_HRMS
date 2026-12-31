package com.example.presentation.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.NetworkMonitor
import com.example.models.AnnouncementAudience
import com.example.models.AnnouncementFormInput
import com.example.models.AnnouncementReadReceipt
import com.example.models.AnnouncementStatus
import com.example.models.Department
import com.example.models.Employee
import com.example.models.HospitalAnnouncement
import com.example.models.NotificationCallerAccess
import com.example.models.NotificationCenterCategory
import com.example.models.NotificationSortOrder
import com.example.models.UnifiedNotificationItem
import com.example.repositories.EmployeeManagementRepository
import com.example.repositories.NotificationCenterRepository
import com.example.repositories.OrganizationRepository
import com.google.firebase.firestore.DocumentSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AdminAnnouncementTab { PUBLISHED, DRAFTS, ARCHIVED }

data class AdminAnnouncementsUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val busy: Boolean = false,
    val isOffline: Boolean = false,
    val selectedTab: AdminAnnouncementTab = AdminAnnouncementTab.PUBLISHED,
    val announcements: List<HospitalAnnouncement> = emptyList(),
    val departments: List<Department> = emptyList(),
    val employees: List<Employee> = emptyList(),
    val hasMore: Boolean = false,
    val editorOpen: Boolean = false,
    val editingAnnouncement: HospitalAnnouncement? = null,
    val readReceiptsDialogOpen: Boolean = false,
    val readReceiptsForTitle: String = "",
    val readReceipts: List<AnnouncementReadReceipt> = emptyList(),
    val readReceiptsLoading: Boolean = false,
    val message: String? = null,
    val error: String? = null,
) {
    val publishedCount: Int get() = announcements.count { AnnouncementStatus.fromRaw(it.status, it.active) == AnnouncementStatus.PUBLISHED }
    val draftCount: Int get() = announcements.count { AnnouncementStatus.fromRaw(it.status, it.active) == AnnouncementStatus.DRAFT }
    val archivedCount: Int get() = announcements.count { AnnouncementStatus.fromRaw(it.status, it.active) == AnnouncementStatus.ARCHIVED }

    fun filteredByTab(): List<HospitalAnnouncement> {
        val target = when (selectedTab) {
            AdminAnnouncementTab.PUBLISHED -> AnnouncementStatus.PUBLISHED
            AdminAnnouncementTab.DRAFTS -> AnnouncementStatus.DRAFT
            AdminAnnouncementTab.ARCHIVED -> AnnouncementStatus.ARCHIVED
        }
        return announcements.filter { AnnouncementStatus.fromRaw(it.status, it.active) == target }
    }
}

class AdminAnnouncementsViewModel(
    private val repository: NotificationCenterRepository,
    private val orgRepository: OrganizationRepository,
    private val employeeRepository: EmployeeManagementRepository,
    private val networkMonitor: NetworkMonitor,
    initialAccess: NotificationCallerAccess,
) : ViewModel() {

    private var access: NotificationCallerAccess = initialAccess
    private var lastCursor: DocumentSnapshot? = null

    private val _state = MutableStateFlow(
        AdminAnnouncementsUiState(isOffline = !networkMonitor.isCurrentlyOnline()),
    )
    val state: StateFlow<AdminAnnouncementsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            networkMonitor.isOnline.distinctUntilChanged().collect { online ->
                _state.update { it.copy(isOffline = !online) }
            }
        }
        loadInitial()
    }

    fun updateAccess(newAccess: NotificationCallerAccess) {
        val changed = newAccess.uid != access.uid ||
            newAccess.hospitalId != access.hospitalId ||
            newAccess.hrPermissions != access.hrPermissions ||
            newAccess.hrAccountActive != access.hrAccountActive ||
            newAccess.role != access.role
        access = newAccess
        if (changed) loadInitial()
    }

    fun loadInitial() {
        if (access.hospitalId.isBlank()) return
        viewModelScope.launch {
            val cached = runCatching { repository.loadCachedAnnouncements(access.hospitalId) }.getOrDefault(emptyList())
            if (cached.isNotEmpty()) {
                _state.update { it.copy(announcements = cached, loading = false) }
            }
            if (networkMonitor.isCurrentlyOnline()) {
                refresh()
                loadDirectoryForAudience()
            } else {
                _state.update { it.copy(loading = false, isOffline = true) }
            }
        }
    }

    private suspend fun loadDirectoryForAudience() {
        if (!access.canManageAnnouncements) return
        val depts = runCatching { orgRepository.observeDepartments(access.hospitalId).firstOrNull() }.getOrNull().orEmpty()
        val emps = runCatching { employeeRepository.observeEmployees(access.hospitalId).firstOrNull() }.getOrNull().orEmpty()
        _state.update { it.copy(departments = depts, employees = emps.filter { e -> e.active }) }
    }

    fun refresh() {
        if (access.hospitalId.isBlank()) return
        if (!networkMonitor.isCurrentlyOnline()) {
            _state.update { it.copy(loading = false, refreshing = false, isOffline = true) }
            return
        }
        lastCursor = null
        viewModelScope.launch {
            _state.update { it.copy(refreshing = true, error = null) }
            repository.fetchAnnouncementsPage(access, afterCursor = null)
                .onSuccess { page ->
                    lastCursor = page.lastCursor
                    _state.update {
                        it.copy(
                            loading = false,
                            refreshing = false,
                            announcements = page.items,
                            hasMore = page.hasMore,
                            error = null,
                        )
                    }
                }
                .onFailure { err ->
                    _state.update {
                        it.copy(loading = false, refreshing = false, error = err.message ?: "Unable to load announcements.")
                    }
                }
        }
    }

    fun loadMore() {
        val cursor = lastCursor ?: return
        if (_state.value.refreshing || !_state.value.hasMore || !networkMonitor.isCurrentlyOnline()) return
        viewModelScope.launch {
            _state.update { it.copy(refreshing = true) }
            repository.fetchAnnouncementsPage(access, afterCursor = cursor)
                .onSuccess { page ->
                    lastCursor = page.lastCursor
                    _state.update { st ->
                        val merged = (st.announcements + page.items).distinctBy { it.id }
                        st.copy(refreshing = false, announcements = merged, hasMore = page.hasMore)
                    }
                }
                .onFailure { err ->
                    _state.update { it.copy(refreshing = false, error = err.message) }
                }
        }
    }

    fun selectTab(tab: AdminAnnouncementTab) {
        _state.update { it.copy(selectedTab = tab) }
    }

    fun openCreateEditor() {
        _state.update { it.copy(editorOpen = true, editingAnnouncement = null, error = null) }
    }

    fun openEditEditor(announcement: HospitalAnnouncement) {
        _state.update { it.copy(editorOpen = true, editingAnnouncement = announcement, error = null) }
    }

    fun closeEditor() {
        _state.update { it.copy(editorOpen = false, editingAnnouncement = null) }
    }

    fun saveAnnouncement(input: AnnouncementFormInput) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null, message = null) }
            repository.saveAnnouncement(access, input)
                .onSuccess { saved ->
                    _state.update { st ->
                        val others = st.announcements.filterNot { it.id == saved.id }
                        val targetTab = when (AnnouncementStatus.fromRaw(saved.status, saved.active)) {
                            AnnouncementStatus.DRAFT -> AdminAnnouncementTab.DRAFTS
                            AnnouncementStatus.ARCHIVED -> AdminAnnouncementTab.ARCHIVED
                            AnnouncementStatus.PUBLISHED -> AdminAnnouncementTab.PUBLISHED
                        }
                        st.copy(
                            busy = false,
                            editorOpen = false,
                            editingAnnouncement = null,
                            announcements = listOf(saved) + others,
                            selectedTab = targetTab,
                            message = if (input.publishNow) "Announcement published." else "Saved as draft.",
                        )
                    }
                }
                .onFailure { err ->
                    _state.update { it.copy(busy = false, error = err.message ?: "Failed to save announcement.") }
                }
        }
    }

    fun changeStatus(announcement: HospitalAnnouncement, newStatus: AnnouncementStatus) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null, message = null) }
            repository.changeAnnouncementStatus(access, announcement.id, newStatus)
                .onSuccess {
                    _state.update { st ->
                        st.copy(
                            busy = false,
                            announcements = st.announcements.map { a ->
                                if (a.id == announcement.id) {
                                    a.copy(status = newStatus.name, active = newStatus == AnnouncementStatus.PUBLISHED)
                                } else a
                            },
                            message = "Status updated to ${newStatus.label}.",
                        )
                    }
                }
                .onFailure { err ->
                    _state.update { it.copy(busy = false, error = err.message ?: "Unable to update status.") }
                }
        }
    }

    fun deleteAnnouncement(announcement: HospitalAnnouncement) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null, message = null) }
            repository.deleteAnnouncement(access, announcement)
                .onSuccess {
                    _state.update { st ->
                        st.copy(
                            busy = false,
                            announcements = st.announcements.filterNot { it.id == announcement.id },
                            message = "Announcement deleted.",
                        )
                    }
                }
                .onFailure { err ->
                    _state.update { it.copy(busy = false, error = err.message ?: "Unable to delete announcement.") }
                }
        }
    }

    fun openReadReceipts(announcement: HospitalAnnouncement) {
        _state.update {
            it.copy(
                readReceiptsDialogOpen = true,
                readReceiptsForTitle = announcement.title,
                readReceipts = emptyList(),
                readReceiptsLoading = true,
            )
        }
        viewModelScope.launch {
            repository.fetchReadReceipts(access, announcement.id)
                .onSuccess { receipts ->
                    _state.update { it.copy(readReceipts = receipts, readReceiptsLoading = false) }
                }
                .onFailure { err ->
                    _state.update { it.copy(readReceiptsLoading = false, error = err.message) }
                }
        }
    }

    fun closeReadReceipts() {
        _state.update { it.copy(readReceiptsDialogOpen = false, readReceipts = emptyList()) }
    }

    fun clearMessage() = _state.update { it.copy(message = null) }
    fun clearError() = _state.update { it.copy(error = null) }

    class Factory(
        private val repository: NotificationCenterRepository,
        private val orgRepository: OrganizationRepository,
        private val employeeRepository: EmployeeManagementRepository,
        private val networkMonitor: NetworkMonitor,
        private val initialAccess: NotificationCallerAccess,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            AdminAnnouncementsViewModel(repository, orgRepository, employeeRepository, networkMonitor, initialAccess) as T
    }
}

data class EmployeeNotificationCenterState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val isOffline: Boolean = false,
    val items: List<UnifiedNotificationItem> = emptyList(),
    val selectedCategory: NotificationCenterCategory = NotificationCenterCategory.ALL,
    val unreadOnly: Boolean = false,
    val sortOrder: NotificationSortOrder = NotificationSortOrder.NEWEST_FIRST,
    val error: String? = null,
    val message: String? = null,
) {
    val unreadCount: Int get() = items.count { !it.read }
}

class EmployeeNotificationCenterViewModel(
    private val repository: NotificationCenterRepository,
    private val networkMonitor: NetworkMonitor,
    initialAccess: NotificationCallerAccess,
) : ViewModel() {

    private var access: NotificationCallerAccess = initialAccess

    private val _state = MutableStateFlow(
        EmployeeNotificationCenterState(isOffline = !networkMonitor.isCurrentlyOnline()),
    )
    val state: StateFlow<EmployeeNotificationCenterState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            networkMonitor.isOnline.distinctUntilChanged().collect { online ->
                val wasOffline = _state.value.isOffline
                _state.update { it.copy(isOffline = !online) }
                if (online && wasOffline) refresh()
            }
        }
        loadInitial()
    }

    fun updateAccess(newAccess: NotificationCallerAccess) {
        val changed = newAccess.uid != access.uid ||
            newAccess.hospitalId != access.hospitalId ||
            newAccess.departmentId != access.departmentId ||
            newAccess.employeeId != access.employeeId
        access = newAccess
        if (changed) loadInitial()
    }

    private fun loadInitial() {
        if (access.hospitalId.isBlank() || access.uid.isBlank()) return
        viewModelScope.launch {
            val cached = runCatching { repository.loadCachedNotificationsForUser(access.hospitalId, access.uid) }
                .getOrDefault(emptyList())
            if (cached.isNotEmpty()) {
                _state.update { it.copy(items = cached, loading = false) }
            }
            if (networkMonitor.isCurrentlyOnline()) {
                refresh()
            } else {
                _state.update { it.copy(loading = false, isOffline = true) }
            }
        }
    }

    fun refresh() {
        if (access.hospitalId.isBlank() || access.uid.isBlank()) return
        if (!networkMonitor.isCurrentlyOnline()) {
            _state.update { it.copy(loading = false, refreshing = false, isOffline = true) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(refreshing = true, error = null) }
            repository.syncEmployeeFeed(access)
                .onSuccess { list ->
                    _state.update { it.copy(loading = false, refreshing = false, items = list, error = null) }
                }
                .onFailure { err ->
                    _state.update { it.copy(loading = false, refreshing = false, error = err.message ?: "Unable to sync notifications.") }
                }
        }
    }

    fun selectCategory(category: NotificationCenterCategory) = _state.update { it.copy(selectedCategory = category) }
    fun setUnreadOnly(unreadOnly: Boolean) = _state.update { it.copy(unreadOnly = unreadOnly) }
    fun selectSortOrder(order: NotificationSortOrder) = _state.update { it.copy(sortOrder = order) }

    fun markRead(item: UnifiedNotificationItem) {
        if (item.read) return
        val online = networkMonitor.isCurrentlyOnline()
        _state.update { st ->
            st.copy(items = st.items.map { if (it.id == item.id) it.copy(read = true, pendingReadSync = !online) else it })
        }
        viewModelScope.launch {
            repository.markItemRead(access, item, online)
                .onFailure { err -> _state.update { it.copy(error = err.message) } }
        }
    }

    fun markAllRead() {
        val currentItems = _state.value.items
        if (currentItems.none { !it.read }) return
        val online = networkMonitor.isCurrentlyOnline()
        _state.update { st ->
            st.copy(
                items = st.items.map { it.copy(read = true, pendingReadSync = if (!it.read) !online else it.pendingReadSync) },
                message = "All notifications marked as read.",
            )
        }
        viewModelScope.launch {
            repository.markAllRead(access, currentItems, online)
                .onFailure { err -> _state.update { it.copy(error = err.message) } }
        }
    }

    fun clearMessage() = _state.update { it.copy(message = null) }
    fun clearError() = _state.update { it.copy(error = null) }

    class Factory(
        private val repository: NotificationCenterRepository,
        private val networkMonitor: NetworkMonitor,
        private val initialAccess: NotificationCallerAccess,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            EmployeeNotificationCenterViewModel(repository, networkMonitor, initialAccess) as T
    }
}
