package com.example.presentation.shifts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun ShiftWorkspaceHost(
    viewModel: ShiftManagementViewModel,
    canManage: Boolean,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    when (val screen = state.screen) {
        ShiftWorkspaceScreen.None -> Unit
        ShiftWorkspaceScreen.Dashboard -> ShiftDashboardScreen(
            stats = state.stats,
            filteredShifts = state.filteredShifts,
            departments = state.departments,
            filter = state.filter,
            canManage = canManage && state.canManage,
            errorMessage = state.errorMessage,
            onSearchChanged = viewModel::updateSearch,
            onDepartmentFilterSelected = viewModel::updateDepartmentFilter,
            onStatusFilterSelected = viewModel::updateStatusFilter,
            onCreateClicked = viewModel::openCreateForm,
            onShiftClicked = { shift -> viewModel.openDetail(shift.id) },
            onBackClicked = viewModel::navigateBack,
        )
        is ShiftWorkspaceScreen.Form -> if (canManage && state.canManage) {
            ShiftFormScreen(
                editingShift = screen.editingShift,
                hospitalTimezone = state.hospitalTimezone,
                activeDepartments = state.activeDepartments,
                allDepartments = state.departments,
                saving = state.saving,
                errorMessage = state.errorMessage,
                onSubmit = { input -> viewModel.saveShift(screen.editingShift, input) },
                onBackClicked = viewModel::navigateBack,
            )
        }
        is ShiftWorkspaceScreen.Detail -> {
            val shift = state.shiftById(screen.shiftId) ?: return
            ShiftDetailScreen(
                shift = shift,
                canManage = canManage && state.canManage,
                saving = state.saving,
                onEditClicked = { viewModel.openEditForm(shift) },
                onHistoryClicked = { viewModel.openHistory(shift.id) },
                onSetActiveConfirmed = { active, reason -> viewModel.setShiftActive(shift, active, reason) },
                onBackClicked = viewModel::navigateBack,
            )
        }
        is ShiftWorkspaceScreen.History -> {
            val shift = state.shiftById(screen.shiftId)
            ShiftHistoryScreen(
                shift = shift,
                entries = state.selectedHistory,
                onBackClicked = viewModel::navigateBack,
            )
        }
    }
}
