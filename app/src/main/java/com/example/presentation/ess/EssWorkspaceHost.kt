package com.example.presentation.ess

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.core.AppContainer
import com.example.domain.usecase.EssHelper
import com.example.models.EssModuleKey
import com.example.models.HrPermissions
import com.example.models.NotificationCallerAccess
import com.example.models.UnifiedAuthSession
import com.example.models.UserRole
import com.example.presentation.notifications.EmployeeNotificationCenterContent
import com.example.presentation.notifications.EmployeeNotificationCenterViewModel
import com.example.repositories.EssCallerAccess

@Composable
fun AdminEssWorkspaceHost(
    container: AppContainer,
    session: UnifiedAuthSession,
    hrPermissions: HrPermissions = HrPermissions(),
    hrAccountActive: Boolean = session.role == UserRole.HOSPITAL_ADMIN,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
) {
    val access = remember(session.uid, session.role, session.hospitalId, hrPermissions, hrAccountActive) {
        EssCallerAccess(
            uid = session.uid,
            role = session.role,
            hospitalId = session.hospitalId.orEmpty(),
            hrPermissions = hrPermissions,
            hrAccountActive = hrAccountActive,
        )
    }
    val essViewModel: EssViewModel = viewModel(
        key = "ess_adm_${session.uid}_${session.hospitalId}",
        factory = EssViewModelFactory(
            essRepo = container.essRepository,
            employeeRepo = container.employeeManagementRepository,
            orgRepo = container.organizationRepository,
            attendanceRepo = container.attendanceRepository,
            correctionRepo = container.attendanceCorrectionRepository,
            leaveRepo = container.leaveManagementRepository,
            shiftAssignmentRepo = container.shiftAssignmentRepository,
            calendarRepo = container.calendarOffRepository,
            salarySlipRepo = container.salarySlipRepository,
            loanRepo = container.loanManagementRepository,
            exitRepo = container.exitManagementRepository,
            docRepo = container.documentIdCardRepository,
            networkMonitor = container.networkMonitor,
        ),
    )
    val state by essViewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(access) {
        essViewModel.start(access = access, employeeId = null, employeeMode = false)
    }
    LaunchedEffect(state.message, state.error) {
        val msg = state.error ?: state.message
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            essViewModel.clearMessages()
        }
    }

    AdminEssScreen(
        access = access,
        state = state,
        onSaveConfig = essViewModel::saveDashboardConfig,
        onReviewProfileRequest = essViewModel::reviewProfileUpdateRequest,
        onUpdateSupportRequest = essViewModel::updateSupportRequest,
        onCreateAnnouncement = essViewModel::createAnnouncement,
        onToggleAnnouncement = essViewModel::toggleAnnouncement,
        onBack = onBack,
    )
}

@Composable
fun EmployeeEssWorkspaceHost(
    container: AppContainer,
    session: UnifiedAuthSession,
    snackbarHostState: SnackbarHostState,
    onOpenModule: (EssModuleKey) -> Unit,
    onOpenQuickCorrection: () -> Unit,
    onOpenQuickLeave: () -> Unit,
    onOpenQuickLoan: () -> Unit,
    onOpenIdCard: () -> Unit,
    onOpenEmploymentDocs: () -> Unit,
    onChangePasswordClicked: () -> Unit,
    onRevalidateClicked: () -> Unit,
    onLogoutClicked: () -> Unit,
    onOpenReports: (() -> Unit)? = null,
) {
    val access = remember(session.uid, session.role, session.hospitalId) {
        EssCallerAccess(
            uid = session.uid,
            role = session.role,
            hospitalId = session.hospitalId.orEmpty(),
        )
    }
    val essViewModel: EssViewModel = viewModel(
        key = "ess_emp_${session.uid}_${session.hospitalId}",
        factory = EssViewModelFactory(
            essRepo = container.essRepository,
            employeeRepo = container.employeeManagementRepository,
            orgRepo = container.organizationRepository,
            attendanceRepo = container.attendanceRepository,
            correctionRepo = container.attendanceCorrectionRepository,
            leaveRepo = container.leaveManagementRepository,
            shiftAssignmentRepo = container.shiftAssignmentRepository,
            calendarRepo = container.calendarOffRepository,
            salarySlipRepo = container.salarySlipRepository,
            loanRepo = container.loanManagementRepository,
            exitRepo = container.exitManagementRepository,
            docRepo = container.documentIdCardRepository,
            networkMonitor = container.networkMonitor,
        ),
    )
    val state by essViewModel.state.collectAsStateWithLifecycle()
    val ntfAccess = remember(
        session.uid,
        session.hospitalId,
        session.employeeId,
        session.displayLabel,
        state.employee?.id,
        state.employee?.departmentId,
        state.employee?.fullName,
    ) {
        NotificationCallerAccess(
            uid = session.uid,
            hospitalId = session.hospitalId.orEmpty(),
            role = UserRole.EMPLOYEE,
            employeeId = state.employee?.id ?: session.employeeId,
            departmentId = state.employee?.departmentId,
            displayLabel = state.employee?.fullName?.ifBlank { session.displayLabel } ?: session.displayLabel,
        )
    }
    val ntfViewModel: EmployeeNotificationCenterViewModel = viewModel(
        key = "ntf_emp_${session.uid}_${session.hospitalId}",
        factory = EmployeeNotificationCenterViewModel.Factory(
            repository = container.notificationCenterRepository,
            networkMonitor = container.networkMonitor,
            initialAccess = ntfAccess,
        ),
    )
    val ntfState by ntfViewModel.state.collectAsStateWithLifecycle()
    var activeSubPage by remember(session.uid) { mutableStateOf<String?>(null) }
    val disabledMsg = stringResource(R.string.ess_module_disabled)
    var pendingDisabledToast by remember { mutableStateOf(false) }

    LaunchedEffect(access, session.employeeId) {
        essViewModel.start(access = access, employeeId = session.employeeId, employeeMode = true)
    }
    LaunchedEffect(ntfAccess) {
        ntfViewModel.updateAccess(ntfAccess)
    }
    LaunchedEffect(state.message, state.error) {
        val msg = state.error ?: state.message
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            essViewModel.clearMessages()
        }
    }
    LaunchedEffect(ntfState.message, ntfState.error) {
        val msg = ntfState.error ?: ntfState.message
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            ntfViewModel.clearError()
            ntfViewModel.clearMessage()
        }
    }
    LaunchedEffect(pendingDisabledToast) {
        if (pendingDisabledToast) {
            snackbarHostState.showSnackbar(disabledMsg)
            pendingDisabledToast = false
        }
    }

    val dispatchModule: (EssModuleKey) -> Unit = { key ->
        if (!EssHelper.isModuleEnabled(state.config, key)) {
            pendingDisabledToast = true
        } else {
            when (key) {
                EssModuleKey.HELP_SUPPORT -> activeSubPage = "SUPPORT"
                EssModuleKey.DOCUMENTS -> activeSubPage = "DOCUMENTS"
                else -> onOpenModule(key)
            }
        }
    }

    when (activeSubPage) {
        "SUPPORT" -> EssHelpSupportScreen(
            state = state,
            onSubmitSupportRequest = essViewModel::submitSupportRequest,
            onBack = { activeSubPage = null },
        )
        "DOCUMENTS" -> EssDocumentsHubScreen(
            state = state,
            onOpenIdCard = onOpenIdCard,
            onOpenEmploymentDocs = onOpenEmploymentDocs,
            onOpenSalarySlips = { dispatchModule(EssModuleKey.SALARY_SLIPS) },
            onOpenExitDocs = { dispatchModule(EssModuleKey.RESIGNATION_EXIT) },
            onBack = { activeSubPage = null },
            onOpenReports = onOpenReports,
        )
        else -> EmployeeEssDashboardScreen(
            session = session,
            state = state,
            onRefresh = essViewModel::refresh,
            onSearchChange = essViewModel::setSearchQuery,
            onOpenModule = dispatchModule,
            onOpenQuickCorrection = {
                if (EssHelper.isModuleEnabled(state.config, EssModuleKey.ATTENDANCE)) onOpenQuickCorrection()
                else pendingDisabledToast = true
            },
            onOpenQuickLeave = {
                if (EssHelper.isModuleEnabled(state.config, EssModuleKey.LEAVE)) onOpenQuickLeave()
                else pendingDisabledToast = true
            },
            onOpenQuickLoan = {
                if (EssHelper.isModuleEnabled(state.config, EssModuleKey.LOAN_ADVANCE)) onOpenQuickLoan()
                else pendingDisabledToast = true
            },
            onOpenIdCard = onOpenIdCard,
            onOpenEmploymentDocs = onOpenEmploymentDocs,
            onSubmitProfileUpdate = essViewModel::submitProfileUpdateRequest,
            onCancelProfileUpdate = essViewModel::cancelProfileUpdateRequest,
            onSelectNotifFilter = essViewModel::setNotificationFilter,
            onMarkNotifRead = essViewModel::markNotificationRead,
            onMarkAllNotifRead = essViewModel::markAllNotificationsRead,
            onSubmitSupportRequest = essViewModel::submitSupportRequest,
            onChangePasswordClicked = onChangePasswordClicked,
            onRevalidateClicked = onRevalidateClicked,
            onLogoutClicked = onLogoutClicked,
            notificationUnreadOverride = ntfState.unreadCount,
            notificationCenterContent = {
                EmployeeNotificationCenterContent(
                    state = ntfState,
                    onRefresh = ntfViewModel::refresh,
                    onSelectCategory = ntfViewModel::selectCategory,
                    onSetUnreadOnly = ntfViewModel::setUnreadOnly,
                    onSelectSortOrder = ntfViewModel::selectSortOrder,
                    onMarkRead = ntfViewModel::markRead,
                    onMarkAllRead = ntfViewModel::markAllRead,
                    onNavigateModule = dispatchModule,
                    onDismissError = ntfViewModel::clearError,
                )
            },
        )
    }
}
