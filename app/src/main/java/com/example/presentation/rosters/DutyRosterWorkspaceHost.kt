package com.example.presentation.rosters

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.usecase.CalendarOffPolicy

@Composable
fun DutyRosterWorkspaceHost(
    viewModel: DutyRosterViewModel,
    canManage: Boolean,
    openShortageDates: Set<String> = emptySet(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val allowedManage = canManage && state.canManage && !state.employeeOnlyMode

    when (val screen = state.screen) {
        DutyRosterScreen.None -> Unit
        DutyRosterScreen.EmployeeRoster -> {
            val year = state.todayIso.take(4).toIntOrNull() ?: 2027
            val yearHolidays = remember(state.holidays, year) {
                CalendarOffPolicy.resolveHolidaysForYear(state.holidays, year)
            }
            EmployeeDutyRosterScreen(
                summary = state.employeeSummary,
                holidays = yearHolidays,
                todayIso = state.todayIso,
                onBackClicked = viewModel::closeModule,
            )
        }
        DutyRosterScreen.Workspace -> DutyRosterWorkspaceScreen(
            state = state,
            canManage = allowedManage,
            onTabSelected = viewModel::selectTab,
            onCalendarModeSelected = viewModel::selectCalendarMode,
            onRosterSelected = viewModel::selectRoster,
            onFilterChanged = viewModel::updateFilter,
            onShiftMonth = viewModel::shiftAnchorMonth,
            onCreateRoster = { viewModel.openRosterForm(null) },
            onEditRoster = { viewModel.openRosterForm(it) },
            onScheduleEntry = { r, dateIso -> viewModel.openScheduleEntryForm(r, dateIso) },
            onBulkSchedule = { viewModel.openBulkSchedule(it) },
            onReviewConflicts = { viewModel.openConflictReview(it) },
            onPreviewPublish = { viewModel.openPublishPreview(it) },
            onReviseRoster = viewModel::reviseRoster,
            onArchiveRoster = viewModel::archiveRoster,
            onCancelEntry = viewModel::cancelEntry,
            onOpenHistory = viewModel::openHistory,
            onDismissHistory = viewModel::dismissHistory,
            onBackClicked = viewModel::closeModule,
            openShortageDates = openShortageDates,
        )
        is DutyRosterScreen.RosterForm -> if (allowedManage) {
            DutyRosterFormScreen(
                editing = screen.editing,
                departments = state.departments,
                defaultMonth = state.filter.month,
                defaultYear = state.filter.year,
                saving = state.saving,
                errorMessage = state.errorMessage,
                onSubmit = { input -> viewModel.saveRoster(screen.editing, input) },
                onBackClicked = viewModel::navigateBack,
            )
        }
        is DutyRosterScreen.ScheduleEntryForm -> if (allowedManage) {
            ScheduleDutyEntryScreen(
                roster = screen.roster,
                preselectedDateIso = screen.preselectedDateIso,
                employees = state.activeEmployees,
                departments = state.departments,
                designations = state.designations,
                activeShifts = state.activeShifts,
                existingAssignments = state.shiftAssignments,
                holidays = state.holidays,
                policies = state.weeklyOffPolicies,
                rotations = state.rotationPatterns,
                exceptions = state.weeklyOffExceptions,
                saving = state.saving,
                errorMessage = state.errorMessage,
                onSubmit = { input, revReason -> viewModel.scheduleSingleEntry(screen.roster, input, revReason) },
                onBackClicked = viewModel::navigateBack,
            )
        }
        is DutyRosterScreen.BulkSchedule -> if (allowedManage) {
            BulkDutyScheduleScreen(
                roster = screen.roster,
                employees = state.activeEmployees,
                departments = state.departments,
                activeShifts = state.activeShifts,
                previewItems = state.bulkPreview,
                executionResult = state.bulkResult,
                saving = state.saving,
                errorMessage = state.errorMessage,
                onPreview = { emps, shiftId, s, e, wds -> viewModel.previewBulk(screen.roster, emps, shiftId, s, e, wds) },
                onExecute = { emps, shiftId, s, e, wds, confirm, reason ->
                    viewModel.executeBulk(screen.roster, emps, shiftId, s, e, wds, confirm, reason)
                },
                onBackClicked = viewModel::navigateBack,
            )
        }
        is DutyRosterScreen.ConflictReview -> if (allowedManage) {
            DutyConflictReviewScreen(
                roster = screen.roster,
                entries = state.pendingConflicts,
                saving = state.saving,
                onDecision = { entry, decision, reason -> viewModel.reviewConflict(screen.roster, entry, decision, reason) },
                onBackClicked = viewModel::navigateBack,
            )
        }
        is DutyRosterScreen.PublishPreview -> if (allowedManage) {
            PublishRosterPreviewScreen(
                roster = screen.roster,
                entries = state.entries,
                readiness = state.publishSummary,
                saving = state.saving,
                errorMessage = state.errorMessage,
                onConfirmPublish = { viewModel.publishRoster(screen.roster) },
                onOpenConflicts = { viewModel.openConflictReview(screen.roster) },
                onBackClicked = viewModel::navigateBack,
            )
        }
    }
}
