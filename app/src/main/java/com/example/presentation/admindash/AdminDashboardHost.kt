package com.example.presentation.admindash

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.AppContainer
import com.example.models.AdminDashboardCallerAccess
import com.example.models.AdminQuickActionKey
import com.example.models.HrPermissions
import com.example.models.UnifiedAuthSession
import com.example.models.UserRole

/**
 * Self-contained host wiring [AdminDashboardViewModel] and [AdminHrDashboardScreen]
 * so `MedStaffNavHost` remains compact for both Hospital Admin and HR Manager branches.
 */
@Composable
fun AdminDashboardHost(
    container: AppContainer,
    session: UnifiedAuthSession,
    role: UserRole,
    hrPermissions: HrPermissions,
    onQuickAction: (AdminQuickActionKey) -> Unit,
    onChangePassword: () -> Unit,
    onRevalidateSession: () -> Unit,
    onSignOut: () -> Unit,
) {
    val access = remember(session.uid, session.hospitalId, session.displayLabel, session.normalizedUserId, session.hospitalName, role, hrPermissions) {
        AdminDashboardCallerAccess(
            uid = session.uid,
            hospitalId = session.hospitalId.orEmpty(),
            role = role,
            hrPermissions = hrPermissions,
            displayLabel = session.displayLabel.ifBlank { session.normalizedUserId },
            hospitalName = session.hospitalName.orEmpty(),
        )
    }
    val vm: AdminDashboardViewModel = viewModel(
        key = "admin_dash_${role.name}_${session.uid}_${session.hospitalId}",
        factory = AdminDashboardViewModel.Factory(
            repository = container.adminDashboardRepository,
            networkMonitor = container.networkMonitor,
            initialAccess = access,
        ),
    )
    LaunchedEffect(access) {
        vm.updateAccess(access)
    }
    val uiState by vm.uiState.collectAsStateWithLifecycle()

    AdminHrDashboardScreen(
        uiState = uiState,
        access = access,
        onRefresh = { vm.refresh(isPullRefresh = true) },
        onDismissError = vm::clearError,
        onQuickAction = { key ->
            if (access.isQuickActionAllowed(key)) {
                onQuickAction(key)
            }
        },
        onChangePassword = onChangePassword,
        onRevalidateSession = onRevalidateSession,
        onSignOut = onSignOut,
    )
}
