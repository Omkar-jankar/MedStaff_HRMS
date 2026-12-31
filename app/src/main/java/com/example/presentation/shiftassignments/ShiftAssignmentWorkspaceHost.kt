package com.example.presentation.shiftassignments

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun ShiftAssignmentWorkspaceHost(
    viewModel: ShiftAssignmentViewModel,
    canManage: Boolean,
    conflictCount: Int = 0,
    showReviewConflicts: Boolean = true,
    onReviewConflicts: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val allowedManage = canManage && state.canManage && !state.employeeOnlyMode

    when (val screen = state.screen) {
        ShiftAssignmentScreen.None -> Unit
        ShiftAssignmentScreen.Workspace -> ShiftAssignmentWorkspaceScreen(
            assignments = state.filteredAssignments,
            departments = state.departments,
            shifts = state.activeShifts,
            filter = state.filter,
            canManage = allowedManage,
            errorMessage = state.errorMessage,
            onSearchChanged = viewModel::updateSearch,
            onStatusFilterSelected = viewModel::updateStatusFilter,
            onDepartmentFilterSelected = viewModel::updateDepartmentFilter,
            onShiftFilterSelected = viewModel::updateShiftFilter,
            onAssignClicked = { viewModel.openCreateForm() },
            onBulkAssignClicked = viewModel::openBulkAssign,
            onCalendarClicked = viewModel::openCalendar,
            onEditClicked = viewModel::openEditForm,
            onHistoryClicked = { viewModel.openHistory(it.id) },
            onCancelConfirmed = viewModel::cancelAssignment,
            onBackClicked = viewModel::navigateBack,
            conflictCount = conflictCount,
            showReviewConflicts = showReviewConflicts,
            onReviewConflicts = onReviewConflicts,
        )
        is ShiftAssignmentScreen.Form -> if (allowedManage) {
            ShiftAssignmentFormScreen(
                editing = screen.editingAssignment,
                preselectedDateIso = screen.preselectedDateIso,
                todayIso = state.todayIso,
                activeEmployees = state.activeEmployees,
                activeShifts = state.activeShifts,
                saving = state.saving,
                errorMessage = state.errorMessage,
                onSubmit = { input -> viewModel.saveAssignment(screen.editingAssignment, input) },
                onBackClicked = viewModel::navigateBack,
            )
        }
        ShiftAssignmentScreen.BulkAssign -> if (allowedManage) {
            BulkShiftAssignmentScreen(
                todayIso = state.todayIso,
                activeEmployees = state.activeEmployees,
                activeShifts = state.activeShifts,
                departments = state.departments,
                saving = state.saving,
                bulkResult = state.bulkResult,
                errorMessage = state.errorMessage,
                onSubmit = viewModel::submitBulkAssignment,
                onBackClicked = viewModel::navigateBack,
            )
        }
        ShiftAssignmentScreen.Calendar -> ShiftCalendarScreen(
            assignments = state.filteredAssignments,
            anchorDateIso = state.anchorDateIso,
            mode = state.calendarMode,
            grouping = state.calendarGrouping,
            canManage = allowedManage,
            onModeChanged = viewModel::updateCalendarMode,
            onGroupingChanged = viewModel::updateCalendarGrouping,
            onShiftAnchorDate = viewModel::shiftAnchorDate,
            onAddForDate = { d -> viewModel.openCreateForm(d) },
            onEditClicked = viewModel::openEditForm,
            onHistoryClicked = { viewModel.openHistory(it.id) },
            onBackClicked = viewModel::navigateBack,
        )
        ShiftAssignmentScreen.EmployeeSchedule -> EmployeeShiftScheduleScreen(
            summary = state.employeeSummary,
            todayIso = state.todayIso,
            onViewHistory = { viewModel.openHistory(it.id) },
            onBackClicked = viewModel::navigateBack,
        )
        is ShiftAssignmentScreen.History -> ShiftAssignmentHistoryScreen(
            assignment = state.assignmentById(screen.assignmentId),
            entries = state.selectedHistory,
            onBackClicked = viewModel::navigateBack,
        )
    }
}
