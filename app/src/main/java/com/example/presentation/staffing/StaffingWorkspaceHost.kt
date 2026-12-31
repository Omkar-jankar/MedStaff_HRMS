package com.example.presentation.staffing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun StaffingWorkspaceHost(
    viewModel: StaffingViewModel,
    canManageShortage: Boolean,
    canManageReplacements: Boolean,
    isAdmin: Boolean,
    selfEmployeeId: String? = null,
    selfUserId: String = "",
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val allowedShortage = (isAdmin || canManageShortage) && state.access.canManageShortage && !state.employeeOnlyMode
    val allowedReplacements = (isAdmin || canManageReplacements) && state.access.canManageReplacements && !state.employeeOnlyMode

    when (val screen = state.screen) {
        StaffingScreen.None -> Unit
        StaffingScreen.EmployeeReplacements -> EmployeeReplacementScreen(
            requests = state.myRequests,
            selfEmployeeId = selfEmployeeId,
            selfUserId = selfUserId,
            onBackClicked = viewModel::closeModule,
        )
        StaffingScreen.Workspace -> StaffingWorkspaceScreen(
            state = state,
            canManageShortage = allowedShortage,
            canManageReplacements = allowedReplacements,
            isAdmin = isAdmin && state.access.isAdmin,
            onTabSelected = viewModel::selectTab,
            onRunDetection = viewModel::runDetection,
            onUpdateFilter = viewModel::updateAlertFilter,
            onClearFilters = viewModel::clearAlertFilters,
            onCreateRequirement = { viewModel.openRequirementForm(null) },
            onEditRequirement = { viewModel.openRequirementForm(it) },
            onToggleRequirementStatus = viewModel::toggleRequirementStatus,
            onOpenReplacementForm = viewModel::openReplacementForm,
            onApproveRequest = viewModel::approveRequest,
            onRejectRequest = viewModel::rejectRequest,
            onCancelRequest = viewModel::cancelRequest,
            onExecuteReplacement = viewModel::executeReplacement,
            onOpenHistory = viewModel::openHistory,
            onDismissHistory = viewModel::dismissHistory,
            onSaveConfig = viewModel::saveConfig,
            onBackClicked = viewModel::closeModule,
        )
        is StaffingScreen.RequirementForm -> if (allowedShortage) {
            StaffingRequirementFormScreen(
                editing = screen.editing,
                departments = state.departments,
                designations = state.designations,
                activeShifts = state.activeShifts,
                defaultDateIso = state.todayIso,
                saving = state.saving,
                errorMessage = state.errorMessage,
                onSubmit = { input -> viewModel.saveRequirement(screen.editing?.id, input) },
                onBackClicked = viewModel::navigateBack,
            )
        }
        is StaffingScreen.ReplacementForm -> if (allowedReplacements) {
            ReplacementRequestFormScreen(
                alert = screen.alert,
                assignments = state.shiftAssignments,
                shifts = state.shifts,
                evaluateCandidates = viewModel::evaluateCandidatesFor,
                saving = state.saving,
                errorMessage = state.errorMessage,
                onSubmit = viewModel::createReplacementRequest,
                onBackClicked = viewModel::navigateBack,
            )
        }
    }
}
