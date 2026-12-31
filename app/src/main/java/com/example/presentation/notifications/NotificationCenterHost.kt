package com.example.presentation.notifications

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.AppContainer
import com.example.models.HrPermissions
import com.example.models.NotificationCallerAccess
import com.example.models.UnifiedAuthSession
import com.example.models.UserRole

@Composable
fun AdminAnnouncementsHost(
    container: AppContainer,
    session: UnifiedAuthSession,
    role: UserRole,
    hrPermissions: HrPermissions,
    hrAccountActive: Boolean,
    onBack: () -> Unit,
    onOpenEssAdmin: (() -> Unit)? = null,
) {
    val access = remember(session.uid, session.hospitalId, session.displayLabel, session.normalizedUserId, role, hrPermissions, hrAccountActive) {
        NotificationCallerAccess(
            uid = session.uid,
            hospitalId = session.hospitalId.orEmpty(),
            role = role,
            hrPermissions = hrPermissions,
            hrAccountActive = hrAccountActive,
            displayLabel = session.displayLabel.ifBlank { session.normalizedUserId },
        )
    }
    val vm: AdminAnnouncementsViewModel = viewModel(
        key = "ntf_admin_${role.name}_${session.uid}_${session.hospitalId}",
        factory = AdminAnnouncementsViewModel.Factory(
            repository = container.notificationCenterRepository,
            orgRepository = container.organizationRepository,
            employeeRepository = container.employeeManagementRepository,
            networkMonitor = container.networkMonitor,
            initialAccess = access,
        ),
    )
    LaunchedEffect(access) {
        vm.updateAccess(access)
    }
    val state by vm.state.collectAsStateWithLifecycle()

    AdminAnnouncementsScreen(
        state = state,
        access = access,
        onBack = onBack,
        onOpenEssAdmin = onOpenEssAdmin,
        onRefresh = vm::refresh,
        onLoadMore = vm::loadMore,
        onSelectTab = vm::selectTab,
        onOpenCreate = vm::openCreateEditor,
        onOpenEdit = vm::openEditEditor,
        onCloseEditor = vm::closeEditor,
        onSave = vm::saveAnnouncement,
        onChangeStatus = vm::changeStatus,
        onDelete = vm::deleteAnnouncement,
        onOpenReadReceipts = vm::openReadReceipts,
        onCloseReadReceipts = vm::closeReadReceipts,
        onDismissError = vm::clearError,
        onDismissMessage = vm::clearMessage,
    )
}
