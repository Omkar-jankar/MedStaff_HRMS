package com.example.presentation.leave

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun LeaveWorkspaceHost(
    viewModel: LeaveManagementViewModel,
    isAdmin: Boolean,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    when (state.screen) {
        LeaveScreen.None -> Unit
        LeaveScreen.EmployeeWorkspace -> EmployeeLeaveScreen(
            state = state,
            onSelectTab = viewModel::selectEmployeeTab,
            onUpdateForm = viewModel::updateAppForm,
            onSubmit = viewModel::submitApplication,
            onCancel = { req, reason -> viewModel.cancelRequest(req, reason, isManagerAction = false) },
            onWithdraw = viewModel::requestWithdrawal,
            onBackClicked = viewModel::closeModule,
        )
        LeaveScreen.AdminWorkspace -> AdminLeaveDashboardScreen(
            state = state,
            isAdmin = isAdmin && state.access.isAdmin,
            onSelectTab = viewModel::selectWorkspaceTab,
            onUpdateFilter = viewModel::updateFilter,
            onSelectReportType = viewModel::selectReportType,
            onUpdateTypeForm = viewModel::updateTypeForm,
            onSaveType = viewModel::saveLeaveType,
            onUpdatePolicyForm = viewModel::updatePolicyForm,
            onSavePolicy = viewModel::saveLeavePolicy,
            onAdjustBalance = viewModel::adjustBalance,
            onRunAccrual = viewModel::runManualAccrual,
            onHrVerify = viewModel::hrVerify,
            onAdminApprove = viewModel::adminApprove,
            onReject = viewModel::rejectRequest,
            onCancel = { req, reason -> viewModel.cancelRequest(req, reason, isManagerAction = true) },
            onOpenHistory = viewModel::openHistoryDialog,
            onDismissHistory = viewModel::dismissHistoryDialog,
            onSaveConfig = viewModel::saveConfig,
            onExportCsv = viewModel::exportCsv,
            onDismissCsv = viewModel::dismissCsv,
            onBackClicked = viewModel::closeModule,
        )
    }
}
