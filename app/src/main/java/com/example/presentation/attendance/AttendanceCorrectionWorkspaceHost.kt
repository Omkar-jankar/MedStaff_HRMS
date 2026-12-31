package com.example.presentation.attendance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun AttendanceCorrectionWorkspaceHost(
    viewModel: AttendanceCorrectionViewModel,
    isAdmin: Boolean,
    canManageAttendance: Boolean,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    when (state.screen) {
        CorrectionScreen.None -> Unit
        CorrectionScreen.EmployeeWorkspace -> EmployeeAttendanceCorrectionScreen(
            state = state,
            onSelectTab = viewModel::selectEmployeeTab,
            onSelectAttendance = viewModel::selectAttendanceForForm,
            onUpdateForm = viewModel::updateForm,
            onSubmit = viewModel::submitRequest,
            onCancel = viewModel::cancelOwnRequest,
            onBackClicked = viewModel::closeModule,
        )
        CorrectionScreen.AdminWorkspace -> AdminAttendanceCorrectionDashboardScreen(
            state = state,
            isAdmin = isAdmin && state.access.isAdmin,
            canManageAttendance = (isAdmin || canManageAttendance) && state.access.canManageAttendance,
            onSelectTab = viewModel::selectWorkspaceTab,
            onUpdateFilter = viewModel::updateFilter,
            onSelectReportType = viewModel::selectReportType,
            onHrVerify = viewModel::hrVerifyOrApprove,
            onAdminApprove = viewModel::adminApprove,
            onReject = viewModel::rejectRequest,
            onApply = viewModel::applyCorrection,
            onOpenHistory = viewModel::openHistoryDialog,
            onDismissHistory = viewModel::dismissHistoryDialog,
            onSaveConfig = viewModel::saveConfig,
            onExportCsv = viewModel::exportCsv,
            onDismissCsv = viewModel::dismissCsv,
            onBackClicked = viewModel::closeModule,
        )
    }
}
