package com.example.presentation.calendar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.usecase.CalendarOffPolicy

@Composable
fun CalendarWorkspaceHost(
    viewModel: CalendarOffViewModel,
    canManage: Boolean,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val allowedManage = canManage && state.canManage && !state.employeeOnlyMode

    when (val screen = state.screen) {
        CalendarScreen.None -> Unit
        CalendarScreen.Workspace -> CalendarWorkspaceScreen(
            state = state,
            canManage = allowedManage,
            onTabSelected = viewModel::selectTab,
            onChangeYear = viewModel::changeYear,
            onChangeMonth = viewModel::changeMonth,
            onSearchChanged = viewModel::updateSearch,
            onDeptFilterChanged = viewModel::updateDeptFilter,
            onEmpFilterChanged = viewModel::updateEmpFilter,
            onTypeFilterChanged = viewModel::updateTypeFilter,
            onAddHoliday = { viewModel.openHolidayForm() },
            onEditHoliday = { viewModel.openHolidayForm(it) },
            onToggleHolidayStatus = viewModel::toggleHolidayStatus,
            onAddPolicy = { viewModel.openWeeklyOffForm() },
            onEditPolicy = { viewModel.openWeeklyOffForm(it) },
            onAddRotation = { viewModel.openRotationForm() },
            onEditRotation = { viewModel.openRotationForm(it) },
            onAddException = viewModel::openExceptionForm,
            onViewHistory = viewModel::openHistory,
            onBackClicked = {
                if (state.showHistoryDialog) viewModel.dismissHistory() else viewModel.navigateBack()
            },
        )
        is CalendarScreen.HolidayForm -> if (allowedManage) {
            HolidayFormScreen(
                editing = screen.editing,
                todayIso = state.todayIso,
                departments = state.departments,
                employees = state.employees,
                saving = state.saving,
                errorMessage = state.errorMessage,
                onSubmit = { viewModel.saveHoliday(screen.editing, it) },
                onBackClicked = viewModel::navigateBack,
            )
        }
        is CalendarScreen.WeeklyOffForm -> if (allowedManage) {
            WeeklyOffPolicyFormScreen(
                editing = screen.editing,
                todayIso = state.todayIso,
                departments = state.departments,
                employees = state.employees,
                saving = state.saving,
                errorMessage = state.errorMessage,
                onSubmit = { viewModel.saveWeeklyOffPolicy(screen.editing, it) },
                onBackClicked = viewModel::navigateBack,
            )
        }
        is CalendarScreen.RotationForm -> if (allowedManage) {
            RotationPatternFormScreen(
                editing = screen.editing,
                todayIso = state.todayIso,
                departments = state.departments,
                employees = state.employees,
                saving = state.saving,
                errorMessage = state.errorMessage,
                onSubmit = { viewModel.saveRotationPattern(screen.editing, it) },
                onBackClicked = viewModel::navigateBack,
            )
        }
        CalendarScreen.ExceptionForm -> if (allowedManage) {
            WeeklyOffExceptionFormScreen(
                todayIso = state.todayIso,
                employees = state.employees,
                saving = state.saving,
                errorMessage = state.errorMessage,
                resolveOriginalOff = { emp, dateIso ->
                    CalendarOffPolicy.resolveWeeklyOffForEmployeeOnDate(
                        employeeId = emp.id,
                        departmentId = emp.departmentId,
                        dateIso = dateIso,
                        policies = state.weeklyOffPolicies,
                        rotations = state.rotationPatterns,
                        exceptions = state.exceptions,
                    ).first
                },
                onSubmit = viewModel::saveException,
                onBackClicked = viewModel::navigateBack,
            )
        }
        CalendarScreen.EmployeeCalendar -> EmployeeCalendarScreen(
            summary = state.employeeSummary,
            todayIso = state.todayIso,
            year = state.filter.year,
            onBackClicked = viewModel::navigateBack,
        )
        is CalendarScreen.HistoryDialog -> CalendarHistoryDialog(
            title = screen.title,
            entries = state.selectedHistory,
            onDismiss = viewModel::navigateBack,
        )
    }
}
