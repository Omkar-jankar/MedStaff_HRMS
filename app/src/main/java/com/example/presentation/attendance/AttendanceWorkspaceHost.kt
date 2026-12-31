package com.example.presentation.attendance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun AttendanceWorkspaceHost(
    viewModel: AttendanceViewModel,
    isAdmin: Boolean,
    canManageAttendance: Boolean,
    canManageOutdoorDuty: Boolean,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    when (val screen = state.screen) {
        AttendanceScreen.None -> Unit
        AttendanceScreen.EmployeeWorkspace -> EmployeeAttendanceScreen(
            state = state,
            onSelectTab = viewModel::selectEmployeeTab,
            onStartCapture = viewModel::startEmployeeCaptureFlow,
            onSubmitPendingAction = viewModel::submitCurrentAttendanceAction,
            onUpdateOutdoorForm = viewModel::updateOutdoorForm,
            onCancelOutdoorDuty = viewModel::cancelOutdoorDuty,
            onDiscardOffline = viewModel::discardOfflineEntry,
            onBackClicked = viewModel::closeModule,
        )
        is AttendanceScreen.LiveSelfie -> LiveSelfieCaptureScreen(
            onConfirmed = viewModel::onLiveSelfieConfirmed,
            onGalleryBlocked = viewModel::onGalleryRejected,
            onBackClicked = viewModel::navigateBack,
        )
        AttendanceScreen.AdminWorkspace -> AdminAttendanceDashboardScreen(
            state = state,
            isAdmin = isAdmin && state.access.isAdmin,
            canManageAttendance = (isAdmin || canManageAttendance) && state.access.canManageAttendance,
            canManageOutdoorDuty = (isAdmin || canManageOutdoorDuty) && state.access.canManageOutdoorDuty,
            onSelectTab = viewModel::selectWorkspaceTab,
            onUpdateFilter = viewModel::updateFilter,
            onReviewRecord = viewModel::reviewAttendance,
            onReviewOutdoorDuty = viewModel::reviewOutdoorDuty,
            onAddLocation = { viewModel.openLocationForm(null) },
            onEditLocation = { viewModel.openLocationForm(it) },
            onToggleLocationStatus = viewModel::toggleLocationStatus,
            onToggleAuditDialog = viewModel::toggleAuditDialog,
            onExportCsv = viewModel::exportCsv,
            onDismissCsv = viewModel::dismissCsvPreview,
            onBackClicked = viewModel::closeModule,
        )
        is AttendanceScreen.LocationForm -> if (isAdmin && state.access.isAdmin) {
            AttendanceLocationFormScreen(
                editing = screen.editing,
                saving = state.saving,
                capturingLocation = state.capturingLocation,
                errorMessage = state.errorMessage,
                onUseCurrentGps = viewModel::captureGpsForLocationForm,
                onSubmit = { input -> viewModel.saveLocation(screen.editing?.id, input) },
                onBackClicked = viewModel::navigateBack,
            )
        }
    }
}
