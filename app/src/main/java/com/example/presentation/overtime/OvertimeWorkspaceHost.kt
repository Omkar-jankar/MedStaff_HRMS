package com.example.presentation.overtime

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun OvertimeWorkspaceHost(
    viewModel: OvertimeManagementViewModel,
    isAdmin: Boolean,
    onBackClicked: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    when (state.screen) {
        OvertimeScreen.None -> Unit
        OvertimeScreen.EmployeeWorkspace -> EmployeeOvertimeScreen(
            state = state,
            onSelectTab = viewModel::selectEmployeeTab,
            onUpdateForm = viewModel::updateAppForm,
            onSubmit = viewModel::submitOtRequest,
            onCancel = { req, reason -> viewModel.cancel(req, reason, isManager = false) },
            onBackClicked = onBackClicked,
        )
        OvertimeScreen.AdminWorkspace -> AdminOvertimeDashboardScreen(
            state = state,
            isAdmin = isAdmin,
            onSelectTab = viewModel::selectWorkspaceTab,
            onUpdateFilter = viewModel::updateFilter,
            onSelectReportType = viewModel::selectReportType,
            onUpdatePolicyForm = viewModel::updatePolicyForm,
            onSavePolicy = viewModel::savePolicy,
            onUpdateRateForm = viewModel::updateRateForm,
            onSaveRate = viewModel::saveRate,
            onUpdateAssignForm = viewModel::updateAssignForm,
            onAssignBulk = viewModel::assignOvertimeBulk,
            onHrVerify = viewModel::hrVerify,
            onAdminApprove = viewModel::adminApprove,
            onReject = viewModel::reject,
            onCancel = { req, reason -> viewModel.cancel(req, reason, isManager = true) },
            onOpenHistory = viewModel::openHistory,
            onDismissHistory = viewModel::dismissHistory,
            onSaveConfig = viewModel::saveConfig,
            onExportCsv = viewModel::exportCsv,
            onDismissCsv = viewModel::dismissCsv,
            onBackClicked = onBackClicked,
        )
    }
}
