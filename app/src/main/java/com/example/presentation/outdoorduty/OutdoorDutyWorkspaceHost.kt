package com.example.presentation.outdoorduty

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.presentation.attendance.LiveSelfieCaptureScreen

@Composable
fun OutdoorDutyWorkspaceHost(
    viewModel: OutdoorDutyViewModel,
    onBackClicked: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    when (state.screen) {
        OutdoorDutyScreen.None -> Unit
        OutdoorDutyScreen.SelfieCapture -> LiveSelfieCaptureScreen(
            onConfirmed = viewModel::onSelfieConfirmed,
            onGalleryBlocked = viewModel::onSelfieGalleryBlocked,
            onBackClicked = viewModel::onSelfieBack,
        )
        OutdoorDutyScreen.EmployeeWorkspace -> EmployeeOutdoorDutyScreen(
            state = state,
            onSelectTab = viewModel::selectEmployeeTab,
            onUpdateForm = viewModel::updateRequestForm,
            onCaptureGps = viewModel::captureFreshLocation,
            onCaptureSelfie = viewModel::startSelfieCapture,
            onSubmitRequest = viewModel::submitRequest,
            onStartDuty = viewModel::recordStartDuty,
            onEndDuty = viewModel::recordEndDuty,
            onCancelRequest = { req, reason -> viewModel.cancel(req, reason, isManager = false) },
            onOpenHistory = viewModel::openHistory,
            onDismissHistory = viewModel::dismissHistory,
            onBackClicked = onBackClicked,
        )
        OutdoorDutyScreen.AdminWorkspace -> AdminOutdoorDutyDashboardScreen(
            state = state,
            onSelectTab = viewModel::selectWorkspaceTab,
            onUpdateFilter = viewModel::updateFilter,
            onUpdatePolicyForm = viewModel::updatePolicyForm,
            onSavePolicy = viewModel::savePolicy,
            onSelectReportType = viewModel::selectReportType,
            onExportCsv = viewModel::exportCsv,
            onDismissCsv = viewModel::dismissCsv,
            onHrVerify = viewModel::hrVerify,
            onAdminApprove = viewModel::adminApprove,
            onReject = viewModel::reject,
            onMarkIncomplete = viewModel::markIncomplete,
            onOpenHistory = viewModel::openHistory,
            onDismissHistory = viewModel::dismissHistory,
            onBackClicked = onBackClicked,
        )
    }
}
