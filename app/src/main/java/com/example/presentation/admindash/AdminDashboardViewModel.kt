package com.example.presentation.admindash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.NetworkMonitor
import com.example.models.AdminDashboardCallerAccess
import com.example.models.AdminDashboardConstants
import com.example.models.AdminDashboardSnapshot
import com.example.repositories.AdminDashboardRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

data class AdminDashboardUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val isOffline: Boolean = false,
    val isShowingCached: Boolean = false,
    val isCacheStale: Boolean = false,
    val snapshot: AdminDashboardSnapshot? = null,
    val errorMessage: String? = null,
    val lastSyncedEpochMs: Long = 0L,
)

/**
 * ViewModel for Phase 26 Hospital Admin / HR Dashboard.
 * Loads Room cache immediately for fast offline-first rendering, then fetches bounded
 * one-shot Firestore queries when online. Strictly honors [AdminDashboardCallerAccess].
 */
class AdminDashboardViewModel(
    private val repository: AdminDashboardRepository,
    private val networkMonitor: NetworkMonitor,
    initialAccess: AdminDashboardCallerAccess,
) : ViewModel() {

    private var currentAccess: AdminDashboardCallerAccess = initialAccess

    private val _uiState = MutableStateFlow(
        AdminDashboardUiState(
            loading = true,
            isOffline = !networkMonitor.isCurrentlyOnline(),
        ),
    )
    val uiState: StateFlow<AdminDashboardUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            networkMonitor.isOnline
                .distinctUntilChanged()
                .collect { online ->
                    val wasOffline = _uiState.value.isOffline
                    _uiState.update { it.copy(isOffline = !online) }
                    if (online && wasOffline && currentAccess.hospitalId.isNotBlank()) {
                        refresh(isPullRefresh = false)
                    }
                }
        }
        loadInitial()
    }

    fun updateAccess(newAccess: AdminDashboardCallerAccess) {
        val changed = newAccess.uid != currentAccess.uid ||
            newAccess.hospitalId != currentAccess.hospitalId ||
            newAccess.role != currentAccess.role ||
            newAccess.hrPermissions != currentAccess.hrPermissions ||
            newAccess.hospitalName != currentAccess.hospitalName ||
            newAccess.displayLabel != currentAccess.displayLabel
        currentAccess = newAccess
        if (changed) {
            loadInitial()
        }
    }

    fun access(): AdminDashboardCallerAccess = currentAccess

    fun loadInitial() {
        val access = currentAccess
        if (access.hospitalId.isBlank() || !access.isAuthorizedDashboardRole) {
            _uiState.update {
                it.copy(
                    loading = false,
                    refreshing = false,
                    snapshot = null,
                    errorMessage = if (!access.isAuthorizedDashboardRole) {
                        "Dashboard access is restricted to Hospital Admin and HR Manager."
                    } else null,
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(loading = it.snapshot == null, errorMessage = null) }
            val cached = runCatching {
                repository.loadCachedSnapshot(access.hospitalId, access.uid)
            }.getOrNull()

            val nowMs = System.currentTimeMillis()
            if (cached != null) {
                val stale = (nowMs - cached.lastSyncedEpochMs) > AdminDashboardConstants.CACHE_STALE_MS
                _uiState.update {
                    it.copy(
                        loading = false,
                        snapshot = cached,
                        isShowingCached = true,
                        isCacheStale = stale,
                        lastSyncedEpochMs = cached.lastSyncedEpochMs,
                    )
                }
            }

            if (networkMonitor.isCurrentlyOnline()) {
                fetchRemote(access = access, isPullRefresh = false)
            } else {
                _uiState.update {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        isOffline = true,
                    )
                }
            }
        }
    }

    fun refresh(isPullRefresh: Boolean = true) {
        val access = currentAccess
        if (access.hospitalId.isBlank() || !access.isAuthorizedDashboardRole) return
        if (!networkMonitor.isCurrentlyOnline()) {
            _uiState.update {
                it.copy(
                    loading = false,
                    refreshing = false,
                    isOffline = true,
                )
            }
            return
        }
        viewModelScope.launch {
            fetchRemote(access = access, isPullRefresh = isPullRefresh)
        }
    }

    private suspend fun fetchRemote(access: AdminDashboardCallerAccess, isPullRefresh: Boolean) {
        _uiState.update {
            it.copy(
                refreshing = isPullRefresh || it.snapshot != null,
                loading = it.snapshot == null,
                errorMessage = null,
            )
        }
        val result = repository.fetchAndCacheSnapshot(
            access = access,
            todayIso = LocalDate.now().toString(),
        )
        result.fold(
            onSuccess = { fresh ->
                _uiState.update {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        snapshot = fresh,
                        isShowingCached = false,
                        isCacheStale = false,
                        errorMessage = null,
                        lastSyncedEpochMs = fresh.lastSyncedEpochMs,
                    )
                }
            },
            onFailure = { err ->
                _uiState.update {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        errorMessage = err.message ?: "Unable to refresh dashboard data.",
                        isShowingCached = it.snapshot != null,
                    )
                }
            },
        )
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    class Factory(
        private val repository: AdminDashboardRepository,
        private val networkMonitor: NetworkMonitor,
        private val initialAccess: AdminDashboardCallerAccess,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AdminDashboardViewModel(
                repository = repository,
                networkMonitor = networkMonitor,
                initialAccess = initialAccess,
            ) as T
        }
    }
}
