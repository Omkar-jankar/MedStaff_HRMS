package com.example.presentation.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.AppContainer
import com.example.core.UiState
import com.example.models.PlatformAuditLog
import com.example.models.PlatformMetrics
import com.example.models.SecurityAlert
import com.example.models.SuperAdminLockInfo
import com.example.repositories.SuperAdminDashboardRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SuperAdminDashboardViewModel(
    private val dashboardRepository: SuperAdminDashboardRepository,
    private val actorLabel: String,
) : ViewModel() {

    private val _metricsState = MutableStateFlow<UiState<PlatformMetrics>>(UiState.Loading)
    val metricsState: StateFlow<UiState<PlatformMetrics>> = _metricsState.asStateFlow()

    private val _lockInfo = MutableStateFlow<SuperAdminLockInfo?>(null)
    val lockInfo: StateFlow<SuperAdminLockInfo?> = _lockInfo.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    val recentActivities: StateFlow<UiState<List<PlatformAuditLog>>> =
        dashboardRepository.observeRecentAuditLogs(limitCount = 20)
            .map<List<PlatformAuditLog>, UiState<List<PlatformAuditLog>>> { UiState.Success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(UiState.Error((fsErr ?: error).message ?: "Unable to load audit activities."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading,
            )

    val securityAlerts: StateFlow<UiState<List<SecurityAlert>>> =
        dashboardRepository.observeSecurityAlerts(limitCount = 20)
            .map<List<SecurityAlert>, UiState<List<SecurityAlert>>> { UiState.Success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(UiState.Error((fsErr ?: error).message ?: "Unable to load security alerts."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading,
            )

    init {
        refreshDashboard()
    }

    fun refreshDashboard() {
        viewModelScope.launch {
            _metricsState.value = UiState.Loading
            dashboardRepository.fetchPlatformMetrics()
                .onSuccess { _metricsState.value = UiState.Success(it) }
                .onFailure { err -> _metricsState.value = UiState.Error(err.localizedMessage ?: "Failed to load metrics.") }

            dashboardRepository.fetchSuperAdminLock()
                .onSuccess { _lockInfo.value = it }
        }
    }

    fun acknowledgeAlert(alertId: String) {
        viewModelScope.launch {
            dashboardRepository.acknowledgeAlert(alertId, actorLabel)
                .onSuccess { _actionMessage.value = "Security alert acknowledged." }
                .onFailure { err -> _actionMessage.value = err.localizedMessage ?: "Failed to acknowledge alert." }
        }
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }

    companion object {
        fun provideFactory(
            container: AppContainer,
            actorLabel: String,
        ): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    SuperAdminDashboardViewModel(
                        dashboardRepository = container.superAdminDashboardRepository,
                        actorLabel = actorLabel,
                    )
                }
            }
    }
}
